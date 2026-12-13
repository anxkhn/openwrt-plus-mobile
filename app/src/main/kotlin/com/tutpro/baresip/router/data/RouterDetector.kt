package com.tutpro.baresip.router.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.tutpro.baresip.router.domain.RouterCompatibility
import com.tutpro.baresip.router.domain.RouterDetectionResult
import com.tutpro.baresip.router.domain.SupportedRouterModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket

class RouterDetector(private val context: Context) {

    suspend fun detect(overrideGatewayIp: String? = null): RouterDetectionResult = withContext(Dispatchers.IO) {
        val onWifi = isWifiConnected()
        if (!onWifi && overrideGatewayIp.isNullOrBlank()) {
            return@withContext RouterDetectionResult(
                compatibility = RouterCompatibility.NOT_ON_WIFI,
                detail = "Connect your phone to your Airtel router Wi-Fi to start."
            )
        }

        val gatewayIp = overrideGatewayIp?.takeIf { it.isNotBlank() } ?: discoverGatewayIp()
        val mac = discoverRouterMac(gatewayIp)
        val isZyxelOui = mac != null && isKnownAirtelZyxelOui(mac)

        val httpClient = ZyxelHttpClient(gatewayIp)
        val probe = httpClient.probeLoginPage(timeoutMs = 4_000)
        val sshOpen = isTcpPortOpen(gatewayIp, 22, timeoutMs = 1_500)

        val monitorRepo = RouterMonitorRepository()
        val health = runCatching { monitorRepo.fetchHealth(gatewayIp, timeoutMs = 2_500) }.getOrNull()
        val openWrtRunning = health != null
        val imsRegistered = health?.voip?.imsRegistered == true
        val phoneNumber = health?.voip?.phoneNumber

        val supportedModel = probe.detectedModel?.let { SupportedRouterModel.match(it) }
            ?: SupportedRouterModel.match(probe.loginPageHtml)

        val compatibility = when {
            openWrtRunning -> RouterCompatibility.OPENWRT_READY
            supportedModel != null && sshOpen -> RouterCompatibility.COMPATIBLE_SSH_READY
            supportedModel != null -> RouterCompatibility.COMPATIBLE_STOCK
            probe.reachable -> RouterCompatibility.UNSUPPORTED_MODEL
            else -> RouterCompatibility.UNREACHABLE
        }

        val detail = when (compatibility) {
            RouterCompatibility.OPENWRT_READY -> {
                val modelLabel = supportedModel?.displayName ?: probe.detectedModel ?: "OpenWrt+"
                if (imsRegistered) "$modelLabel ready with free Airtel phone active"
                else "$modelLabel running OpenWrt+ on $gatewayIp"
            }
            RouterCompatibility.COMPATIBLE_SSH_READY ->
                "${supportedModel!!.displayName} detected with SSH open — ready for fast OpenWrt+ setup"
            RouterCompatibility.COMPATIBLE_STOCK ->
                "Compatible Airtel ${supportedModel!!.displayName} (${supportedModel.oemCode}) detected"
            RouterCompatibility.UNSUPPORTED_MODEL ->
                "Router at $gatewayIp (${probe.detectedModel ?: "unknown model"}) is not in the supported AOT5222ZY / AOT5221ZY / PMG5617-R20B list"
            RouterCompatibility.UNREACHABLE ->
                "Could not reach router admin page at $gatewayIp"
            RouterCompatibility.NOT_ON_WIFI ->
                "Connect to Airtel Wi-Fi first"
            RouterCompatibility.DETECTING ->
                "Scanning..."
        }

        RouterDetectionResult(
            gatewayIp = gatewayIp,
            bssidMac = mac,
            isAirtelZyxelOui = isZyxelOui,
            detectedModel = probe.detectedModel ?: supportedModel?.displayName,
            supportedModel = supportedModel,
            sshOpen = sshOpen,
            openWrtRunning = openWrtRunning,
            imsRegistered = imsRegistered,
            phoneNumber = phoneNumber,
            compatibility = compatibility,
            detail = detail
        )
    }

    fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun discoverGatewayIp(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val active = cm?.activeNetwork
        val linkProps = active?.let { cm.getLinkProperties(it) }
        val routeGw = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway
            ?.hostAddress
        if (!routeGw.isNullOrBlank() && routeGw != "0.0.0.0") {
            return routeGw
        }
        return "192.168.1.1"
    }

    @Suppress("DEPRECATION")
    private fun discoverRouterMac(gatewayIp: String): String? {
        // 1. Try ARP table for exact gateway MAC (works on Android <= 10 or rooted)
        readArpMac(gatewayIp)?.let { return it }

        // 2. Try Wi-Fi BSSID (requires fine location on Android 10+; safely ignored if unavailable)
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val bssid = wm?.connectionInfo?.bssid
            if (!bssid.isNullOrBlank() && bssid != "02:00:00:00:00:00" && bssid != "00:00:00:00:00:00") {
                bssid.uppercase()
            } else {
                null
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun readArpMac(gatewayIp: String): String? {
        return try {
            val arpFile = File("/proc/net/arp")
            if (!arpFile.canRead()) return null
            arpFile.readLines().drop(1).firstNotNullOfOrNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 4 && parts[0] == gatewayIp && parts[3] != "00:00:00:00:00:00") {
                    parts[3].uppercase()
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        // Known Zyxel Communications / Airtel Zyxel ONT OUI prefixes (24-bit)
        val ZYXEL_AIRTEL_OUIS = setOf(
            "3C:F7:5D", // Zyxel AOT5222ZY / PX5311
            "50:67:F0", // Zyxel Communications (enterprise ID X_5067F0)
            "00:13:49",
            "00:19:CB",
            "00:23:F8",
            "10:7B:EF",
            "14:49:E0",
            "28:28:5D",
            "34:19:4D",
            "40:4A:03",
            "4C:9E:FF",
            "54:64:D9",
            "5C:F4:AB",
            "60:31:97",
            "6C:B0:CE",
            "70:72:3C",
            "8C:68:C8",
            "90:EF:68",
            "98:0D:67",
            "A0:E4:CB",
            "B0:B2:DC",
            "B8:EC:A3",
            "BC:CF:4F",
            "C8:6C:87",
            "CC:5D:4E",
            "D8:EC:E5",
            "E4:18:6B",
            "EC:43:F6",
            "F4:09:D8",
            "FC:F5:28"
        )

        fun normalizeMac(mac: String): String {
            val hex = mac.uppercase().replace("-", ":").trim()
            return hex
        }

        fun isKnownAirtelZyxelOui(mac: String): Boolean {
            val normalized = normalizeMac(mac)
            if (normalized.length < 8) return false
            val prefix = normalized.substring(0, 8)
            return prefix in ZYXEL_AIRTEL_OUIS
        }

        fun isTcpPortOpen(host: String, port: Int, timeoutMs: Int = 1_500): Boolean {
            return try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                    true
                }
            } catch (_: Exception) {
                false
            }
        }
    }
}
