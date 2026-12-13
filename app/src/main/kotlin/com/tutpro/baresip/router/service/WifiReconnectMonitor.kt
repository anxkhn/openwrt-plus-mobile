package com.tutpro.baresip.router.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.tutpro.baresip.router.data.RouterDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

class WifiReconnectMonitor(private val context: Context) {

    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiNetworkRef = AtomicReference<Network?>(findCurrentWifiNetwork())
    private val _wifiConnected = MutableStateFlow(wifiNetworkRef.get() != null)
    val wifiConnected: StateFlow<Boolean> = _wifiConnected.asStateFlow()

    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            wifiNetworkRef.set(network)
            _wifiConnected.value = true
        }

        override fun onLost(network: Network) {
            if (wifiNetworkRef.get() == network) {
                val fallback = findCurrentWifiNetwork()
                wifiNetworkRef.set(fallback)
                _wifiConnected.value = fallback != null
            }
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                wifiNetworkRef.set(network)
                _wifiConnected.value = true
            }
        }
    }

    fun start() {
        if (registered) return
        val current = findCurrentWifiNetwork()
        wifiNetworkRef.set(current)
        _wifiConnected.value = current != null
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        runCatching {
            cm.registerNetworkCallback(req, callback)
            registered = true
        }
    }

    fun stop() {
        if (!registered) return
        runCatching { cm.unregisterNetworkCallback(callback) }
        registered = false
    }

    fun checkWifiNow(): Boolean {
        val net = wifiNetworkRef.get() ?: findCurrentWifiNetwork()
        if (net != null) {
            val caps = cm.getNetworkCapabilities(net)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                wifiNetworkRef.set(net)
                return true
            }
        }
        val fallback = findCurrentWifiNetwork()
        wifiNetworkRef.set(fallback)
        return fallback != null
    }

    suspend fun awaitWifi(timeoutMs: Long = 240_000L): Boolean {
        if (checkWifiNow()) {
            _wifiConnected.value = true
            return true
        }
        return withTimeoutOrNull(timeoutMs) {
            wifiConnected.first { it }
            true
        } ?: false
    }

    /**
     * Probes the router gateway directly over the Wi-Fi Network's SocketFactory so it still
     * succeeds when the router LAN comes back before GPON internet (when Android keeps cellular default).
     */
    suspend fun awaitGatewayPort(
        gatewayIp: String,
        port: Int,
        timeoutMs: Long = 240_000L,
        pollIntervalMs: Long = 3_000L,
        onStatus: (wifiUp: Boolean, elapsedSec: Int) -> Unit = { _, _ -> }
    ): Boolean = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        while (System.currentTimeMillis() - startMs < timeoutMs) {
            val wifiUp = checkWifiNow()
            _wifiConnected.value = wifiUp
            val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
            onStatus(wifiUp, elapsedSec)

            if (wifiUp && isGatewayPortReachableOverWifi(gatewayIp, port)) {
                return@withContext true
            }
            delay(pollIntervalMs)
        }
        false
    }

    private fun isGatewayPortReachableOverWifi(gatewayIp: String, port: Int): Boolean {
        val wifiNet = wifiNetworkRef.get()
        if (wifiNet != null) {
            try {
                wifiNet.socketFactory.createSocket().use { socket ->
                    socket.connect(InetSocketAddress(gatewayIp, port), 2_000)
                    return true
                }
            } catch (_: Exception) {
                // Fall through to default socket probe
            }
        }
        return RouterDetector.isTcpPortOpen(gatewayIp, port, timeoutMs = 2_000)
    }

    @Suppress("DEPRECATION")
    private fun findCurrentWifiNetwork(): Network? {
        val active = cm.activeNetwork
        if (active != null && cm.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
            return active
        }
        return cm.allNetworks.firstOrNull { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }
}
