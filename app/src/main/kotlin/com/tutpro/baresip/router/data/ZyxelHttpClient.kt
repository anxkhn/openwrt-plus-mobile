package com.tutpro.baresip.router.data

import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

data class ZyxelProbeResult(
    val reachable: Boolean,
    val loginPageHtml: String = "",
    val sid: String? = null,
    val detectedModel: String? = null
)

class ZyxelHttpClient(private val routerIp: String = "192.168.1.1") {

    private val cookieManager = CookieManager(null, CookiePolicy.ACCEPT_ALL)

    fun probeLoginPage(timeoutMs: Int = 5_000): ZyxelProbeResult {
        return try {
            val html = requestBytes(
                url = "http://$routerIp/cgi-bin/login_advance.cgi",
                timeoutMs = timeoutMs
            ).toString(Charsets.UTF_8)
            val sid = SID_REGEX.find(html)?.groupValues?.getOrNull(1)
            val model = extractModelFromHtml(html)
            ZyxelProbeResult(
                reachable = html.isNotBlank(),
                loginPageHtml = html,
                sid = sid,
                detectedModel = model
            )
        } catch (_: Exception) {
            // Fallback to root page to check if any HTTP router responds
            try {
                val rootHtml = requestBytes(
                    url = "http://$routerIp/",
                    timeoutMs = timeoutMs
                ).toString(Charsets.UTF_8)
                ZyxelProbeResult(
                    reachable = rootHtml.isNotBlank(),
                    loginPageHtml = rootHtml,
                    sid = null,
                    detectedModel = extractModelFromHtml(rootHtml)
                )
            } catch (_: Exception) {
                ZyxelProbeResult(reachable = false)
            }
        }
    }

    fun login(username: String, password: String): Boolean {
        val url = "http://$routerIp/cgi-bin/login_advance.cgi"
        val page = requestBytes(url, timeoutMs = 15_000).toString(Charsets.UTF_8)
        val sid = SID_REGEX.find(page)?.groupValues?.getOrNull(1) ?: return false

        val encodedPw = encodePasswordForZyxel(password)
        val pwHash = md5Hex("$encodedPw:$sid")

        val form = mapOf(
            "Loginuser" to username,
            "LoginPasswordValue" to pwHash,
            "LoginSidValue" to sid,
            "submitValue" to "1",
            "Prestige_Login" to "Login",
            "fake_username" to "",
            "fake_pass" to ""
        )
        requestBytes(url, formData = form, timeoutMs = 15_000)

        return cookieManager.cookieStore.cookies.any { it.name == "COOKIE_SESSION_KEY" }
    }

    suspend fun downloadBackup(): ByteArray {
        val backupUrl = "http://$routerIp/cgi-bin/backupRestore.cgi"
        val headers = mapOf("Referer" to backupUrl)
        requestBytes(backupUrl, formData = mapOf("configFilter" to "1"), headers = headers, timeoutMs = 20_000)
        delay(3_000L)
        val raw = requestBytes("http://$routerIp/romfile.cfg", headers = headers, timeoutMs = 20_000)
        if (!ZyxelCrypto.isEncryptedConfig(raw)) {
            throw IllegalStateException("Router did not return an encrypted romfile.cfg")
        }
        return raw
    }

    fun restoreBackup(encryptedCfg: ByteArray) {
        require(ZyxelCrypto.isEncryptedConfig(encryptedCfg)) {
            "Backup file must be OpenSSL-encrypted (Salted__)"
        }
        val backupUrl = "http://$routerIp/cgi-bin/backupRestore.cgi"
        val randomBytes = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val boundary = "----OpenAOTBoundary" + randomBytes.joinToString("") { "%02x".format(it) }

        val out = ByteArrayOutputStream()
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))

        writeAscii("--$boundary\r\n")
        writeAscii("Content-Disposition: form-data; name=\"tools_FW_UploadFile\"; filename=\"config.cfg\"\r\n")
        writeAscii("Content-Type: application/octet-stream\r\n\r\n")
        out.write(encryptedCfg)
        writeAscii("\r\n--$boundary\r\n")
        writeAscii("Content-Disposition: form-data; name=\"postflag\"\r\n\r\n")
        writeAscii("1\r\n")
        writeAscii("--$boundary--\r\n")

        val body = out.toByteArray()
        val conn = openConnection(backupUrl, timeoutMs = 30_000)
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        conn.setRequestProperty("Referer", backupUrl)
        conn.setRequestProperty("Content-Length", body.size.toString())
        try {
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..399) {
                throw IllegalStateException("Config restore rejected with HTTP $code")
            }
            runCatching { conn.inputStream.use { it.readBytes() } }
        } finally {
            conn.disconnect()
        }
    }

    private fun requestBytes(
        url: String,
        formData: Map<String, String>? = null,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = 15_000
    ): ByteArray {
        val conn = openConnection(url, timeoutMs)
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        if (formData != null) {
            val encoded = formData.entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }.toByteArray(Charsets.UTF_8)
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.setRequestProperty("Content-Length", encoded.size.toString())
            conn.outputStream.use { it.write(encoded) }
        } else {
            conn.requestMethod = "GET"
        }

        return try {
            val stream = if (conn.responseCode in 200..399) conn.inputStream else conn.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            storeCookies(conn)
            bytes
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnection(urlStr: String, timeoutMs: Int): HttpURLConnection {
        val url = URL(urlStr)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            useCaches = false
        }
        val cookies = cookieManager.cookieStore.get(url.toURI())
        if (cookies.isNotEmpty()) {
            conn.setRequestProperty("Cookie", cookies.joinToString("; ") { "${it.name}=${it.value}" })
        }
        return conn
    }

    private fun storeCookies(conn: HttpURLConnection) {
        val headerFields = conn.headerFields ?: return
        runCatching {
            cookieManager.put(conn.url.toURI(), headerFields)
        }
    }

    companion object {
        private val SID_REGEX = Regex("""var\s+sid\s*=\s*'([^']+)'""")
        private val WELCOME_MODEL_REGEX = Regex(
            """id=['"]WelcomeTo_Login['"][^>]*>[^<]*</span>\s*([A-Za-z0-9_-]{4,32})""",
            RegexOption.IGNORE_CASE
        )
        private val KNOWN_MODEL_REGEX = Regex(
            """\b(AOT5222ZY|AOT5221ZY|PMG5617-R20B|PX5311-R1|PX5311-R0)\b""",
            RegexOption.IGNORE_CASE
        )

        fun extractModelFromHtml(html: String): String? {
            KNOWN_MODEL_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { return it.uppercase() }
            WELCOME_MODEL_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()?.let {
                if (it.isNotBlank()) return it.uppercase()
            }
            return null
        }

        internal fun encodePasswordForZyxel(password: String): String {
            // Match Python urllib.parse.quote(password, safe="") with lowercase hex escapes
            val sb = StringBuilder()
            for (b in password.toByteArray(Charsets.UTF_8)) {
                val c = b.toInt() and 0xFF
                val isUnreserved = (c in 'A'.code..'Z'.code) ||
                    (c in 'a'.code..'z'.code) ||
                    (c in '0'.code..'9'.code) ||
                    c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
                if (isUnreserved) {
                    sb.append(c.toChar())
                } else {
                    sb.append("%%%02x".format(c))
                }
            }
            return sb.toString()
        }

        internal fun md5Hex(input: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.ISO_8859_1))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
