package com.tutpro.baresip.router.data

import com.tutpro.baresip.router.domain.VoipCredentials
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.StringWriter
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

object ZyxelXmlPatcher {

    fun patchXmlForSsh(
        xmlInput: String,
        username: String = "admin",
        sshPort: Int = 22
    ): String {
        val doc = parseXml(xmlInput)
        val root = doc.documentElement

        val ext = findDirectChild(root, "X_5067F0_Ext")
        val privMgmt = ext?.let { findDirectChild(it, "LoginPrivilegeMgmt") }
        val account = privMgmt?.let { parent ->
            childElements(parent).firstOrNull { entry ->
                findDirectChild(entry, "UserName")?.textContent?.trim() == username
            }
        }
        val remote = findDirectChild(root, "X_5067F0_RemoteMGMT")
        val ssh = remote?.let { findDirectChild(it, "SSH") }

        if (account == null || remote == null || ssh == null) {
            throw IllegalArgumentException(
                "Required LoginPrivilegeMgmt or X_5067F0_RemoteMGMT/SSH XML nodes not found"
            )
        }

        setXmlValue(doc, account, "UserLevel", "0", mapOf("TYPE" to "uint8", "MIN" to "0", "MAX" to "2"))
        setXmlValue(doc, remote, "Enable", "1", mapOf("TYPE" to "boolean"))
        setXmlValue(doc, ssh, "Interface", "LAN", mapOf("TYPE" to "string", "LENGTH" to "64"))
        setXmlValue(
            doc,
            ssh,
            "Port",
            sshPort.toString(),
            mapOf("TYPE" to "uint32", "MIN" to "0", "MAX" to "4294967295")
        )

        return serializeXml(doc)
    }

    fun extractVoipCredentials(
        xmlInput: String,
        localSipPass: String = "HomePhone2026"
    ): VoipCredentials? {
        val doc = parseXml(xmlInput)
        val authUser = findFirstTagValue(doc, "AuthUserName").orEmpty()
        val authPass = findFirstTagValue(doc, "AuthPassword").orEmpty()
        val registrar = findFirstTagValue(doc, "RegistrarServer")
            ?: authUser.substringAfter("@", "").takeIf { it.isNotBlank() }
            ?: ""
        val outboundProxy = findFirstTagValue(doc, "OutboundProxy")
            ?: findFirstTagValue(doc, "ProxyServer")
            ?: ""
        val standbyProxy = findFirstTagValue(doc, "X_5067F0_StandbyOutboundProxy")
            ?: findFirstTagValue(doc, "X_5067F0_StandbyProxyServer")
            ?: ""
        val directoryNumber = findFirstTagValue(doc, "DirectoryNumber")
            ?.takeIf { it.isNotBlank() }
            ?: authUser.substringBefore("@").takeIf { it.isNotBlank() }
            ?: ""

        if (authUser.isBlank() || authPass.isBlank() || outboundProxy.isBlank()) {
            return null
        }

        val imsSubnet = deriveImsSlash16(outboundProxy)
        val cleanDomain = registrar.ifBlank { "mu.ims.airtel.in" }

        return VoipCredentials(
            phoneNumber = directoryNumber,
            authUserName = authUser,
            authPassword = authPass,
            registrarServer = cleanDomain,
            outboundProxy = outboundProxy,
            standbyOutboundProxy = standbyProxy,
            imsSubnet = imsSubnet,
            localSipUser = "phone",
            localSipPass = localSipPass,
            localSipPort = 5068
        )
    }

    internal fun deriveImsSlash16(proxyIp: String): String {
        val parts = proxyIp.trim().split(".")
        return if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            "${parts[0]}.${parts[1]}.0.0/16"
        } else {
            "10.5.0.0/16"
        }
    }

    private fun parseXml(xml: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        return factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
    }

    private fun serializeXml(doc: Document): String {
        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
        }
        val writer = StringWriter()
        transformer.transform(DOMSource(doc), StreamResult(writer))
        return writer.toString()
    }

    private fun findDirectChild(parent: Element, name: String): Element? {
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && n.nodeName == name) {
                return n as Element
            }
        }
        return null
    }

    private fun childElements(parent: Element): List<Element> {
        val out = mutableListOf<Element>()
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) out.add(n as Element)
        }
        return out
    }

    private fun findFirstTagValue(doc: Document, tagName: String): String? {
        val list = doc.getElementsByTagName(tagName)
        for (i in 0 until list.length) {
            val text = list.item(i)?.textContent?.trim()
            if (!text.isNullOrEmpty()) return text
        }
        return null
    }

    private fun setXmlValue(
        doc: Document,
        parent: Element,
        name: String,
        value: String,
        attrs: Map<String, String>
    ) {
        val node = findDirectChild(parent, name) ?: doc.createElement(name).also { elem ->
            elem.setAttribute("PARAMETER", "configured")
            attrs.forEach { (k, v) -> elem.setAttribute(k, v) }
            parent.appendChild(elem)
        }
        node.textContent = value
    }
}
