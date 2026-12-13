package com.tutpro.baresip

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object OpenWrtQrProvision {

    fun normalizeDialNumber(raw: String): String {
        val trimmed = raw.trim()
        val isSip = trimmed.startsWith("sip:", ignoreCase = true)
        val userPart = if (isSip) {
            trimmed.removePrefix("sip:").removePrefix("SIP:").substringBefore("@")
        } else {
            trimmed.removePrefix("tel:").removePrefix("TEL:")
        }
        val domainPart = if (isSip) trimmed.substringAfter("@", "") else ""

        // Keep only digits, *, #, and a leading +
        val sb = StringBuilder()
        userPart.forEachIndexed { idx, ch ->
            if (ch.isDigit() || ch == '*' || ch == '#') sb.append(ch)
            else if (ch == '+' && sb.isEmpty() && idx == 0) sb.append(ch)
        }
        val cleaned = sb.toString()
        if (cleaned.isEmpty()) return trimmed

        // Convert E.164 +91 / international +XX to clean digits for Airtel IMS & Asterisk
        val dialable = when {
            cleaned.startsWith("+91") && cleaned.length >= 11 -> "0" + cleaned.removePrefix("+91")
            cleaned.startsWith("+") && cleaned.length >= 8 -> "00" + cleaned.removePrefix("+")
            cleaned.length == 10 && cleaned[0] in '6'..'9' -> "0$cleaned"
            cleaned.length == 12 && cleaned.startsWith("91") && cleaned[2] in '6'..'9' -> "0" + cleaned.removePrefix("91")
            else -> cleaned
        }

        return if (isSip && domainPart.isNotEmpty()) {
            "sip:$dialable@$domainPart"
        } else {
            dialable
        }
    }

    fun applyScannedQr(ctx: Context, viewModel: ViewModel, content: String) {
        val raw = content.trim()
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            val parsedUrl = runCatching { URL(raw) }.getOrNull()
            if (raw.startsWith("http://") && !isPrivateLanHost(parsedUrl?.host.orEmpty())) {
                Toast.makeText(ctx, "Refusing insecure non-LAN QR URL", Toast.LENGTH_LONG).show()
                return
            }
            Toast.makeText(ctx, "Fetching OpenWrt+ config...", Toast.LENGTH_SHORT).show()
            val exec = Executors.newSingleThreadExecutor()
            exec.execute {
                try {
                    val conn = (URL(raw).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }
                    val xml = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    val user = extractXmlEntry(xml, "username") ?: "phone"
                    val pass = extractXmlEntry(xml, "passwd") ?: ""
                    val domain = extractXmlEntry(xml, "domain") ?: "192.168.1.1"
                    val proxyRaw = extractXmlEntry(xml, "reg_proxy")
                        ?.replace("&lt;", "<")
                        ?.replace("&gt;", ">")
                        ?: "sip:$domain:5068;transport=udp"
                    val hostPort = Regex("sip:([^;>]+)").find(proxyRaw)?.groupValues?.get(1) ?: "$domain:5068"
                    val host = hostPort.substringBefore(":")
                    val port = hostPort.substringAfter(":", "5068")
                    Handler(Looper.getMainLooper()).post {
                        connectSipAccount(ctx, viewModel, host, port, user, pass)
                    }
                } catch (e: Exception) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(ctx, "QR fetch failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                } finally {
                    exec.shutdown()
                }
            }
            return
        }

        if (raw.startsWith("sip:", ignoreCase = true)) {
            val body = raw.removePrefix("sip:").removePrefix("SIP:")
            val creds = body.substringBefore("@")
            val hostPort = body.substringAfter("@", "192.168.1.1:5068").substringBefore(";")
            val user = creds.substringBefore(":")
            val pass = creds.substringAfter(":", "")
            val host = hostPort.substringBefore(":")
            val port = hostPort.substringAfter(":", "5068")
            connectSipAccount(ctx, viewModel, host, port, user, pass)
            return
        }

        Toast.makeText(ctx, "Unrecognized QR format", Toast.LENGTH_LONG).show()
    }

    private fun extractXmlEntry(xml: String, name: String): String? {
        val m = Regex("""<entry\s+name="$name"[^>]*>([^<]*)</entry>""").find(xml)
        return m?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun isPrivateLanHost(host: String): Boolean {
        val parts = host.split(".")
        if (parts.size != 4) return host == "localhost"
        val nums = parts.map { it.toIntOrNull() ?: return false }
        return nums[0] == 10 ||
            nums[0] == 127 ||
            (nums[0] == 192 && nums[1] == 168) ||
            (nums[0] == 172 && nums[1] in 16..31)
    }

    fun connectSipAccount(
        ctx: Context,
        viewModel: ViewModel,
        host: String,
        port: String,
        user: String,
        pass: String
    ): Boolean {
        val aor = "sip:$user@$host"
        val existing = UserAgent.ofAor(aor)
        if (existing != null) {
            Api.ua_register(existing.uap)
            viewModel.updateSelectedAor(aor)
            viewModel.triggerAccountUpdate()
            Toast.makeText(ctx, "Re-registering $aor", Toast.LENGTH_SHORT).show()
            return true
        }
        val uri = "<$aor>;outbound=\"sip:$host:$port;transport=udp\";" +
            "auth_user=\"$user\";auth_pass=\"$pass\";" +
            "regint=180;pubint=0;mwi=no;check_origin=no;audio_codecs=PCMA/8000/1,PCMU/8000/1"
        val uap = UserAgent.uaAlloc(uri)
        if (uap == 0L) {
            Toast.makeText(ctx, "Failed to allocate OpenWrt+ account", Toast.LENGTH_LONG).show()
            return false
        }
        Account.saveAccounts()
        Api.ua_register(uap)
        viewModel.updateSelectedAor(aor)
        viewModel.triggerAccountUpdate()
        Toast.makeText(ctx, "Connected to OpenWrt+ ($host:$port)", Toast.LENGTH_SHORT).show()
        return true
    }
}
