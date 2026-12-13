package com.tutpro.baresip.router.data

import com.tutpro.baresip.router.domain.RouterDevice
import com.tutpro.baresip.router.domain.RouterHealth
import com.tutpro.baresip.router.domain.RouterVoipStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL

class RouterMonitorRepository {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchHealth(gatewayIp: String, timeoutMs: Int = 5_000): RouterHealth = withContext(Dispatchers.IO) {
        val statusRaw = httpGet("http://$gatewayIp:8080/api/status", timeoutMs)
        val statusObj = json.parseToJsonElement(statusRaw).jsonObject

        val voipObj = runCatching {
            val voipRaw = httpGet("http://$gatewayIp:8080/api/voip", timeoutMs)
            json.parseToJsonElement(voipRaw).jsonObject
        }.getOrNull()

        val mem = statusObj["memory"]?.jsonObject
        val storage = statusObj["storage"]?.jsonObject
        val isp = statusObj["isp"]?.jsonObject

        val devices = statusObj["devices"]?.jsonArray?.mapNotNull { elem ->
            val d = elem.jsonObject
            val ip = d["ip"]?.jsonPrimitive?.content ?: return@mapNotNull null
            RouterDevice(
                ip = ip,
                mac = d["mac"]?.jsonPrimitive?.content.orEmpty(),
                name = d["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: ip,
                online = d["online"]?.jsonPrimitive?.booleanOrNull ?: true,
                band = d["band"]?.jsonPrimitive?.content.orEmpty(),
                signal = d["signal"]?.jsonPrimitive?.intOrNull,
                paused = d["paused"]?.jsonPrimitive?.booleanOrNull ?: false,
                vendor = d["vendor"]?.jsonPrimitive?.content.orEmpty()
            )
        } ?: emptyList()

        val voipStatus = parseVoipStatus(gatewayIp, voipObj)

        RouterHealth(
            hostname = statusObj["hostname"]?.jsonPrimitive?.content.orEmpty(),
            alpineVersion = statusObj["alpine"]?.jsonPrimitive?.content.orEmpty(),
            uptimeSec = statusObj["uptime_sec"]?.jsonPrimitive?.longOrNull ?: 0L,
            tempC = statusObj["temp_c"]?.jsonPrimitive?.doubleOrNull,
            memFreeMb = (mem?.get("available_kb")?.jsonPrimitive?.intOrNull
                ?: mem?.get("free_kb")?.jsonPrimitive?.intOrNull ?: 0) / 1024,
            memTotalMb = (mem?.get("total_kb")?.jsonPrimitive?.intOrNull ?: 0) / 1024,
            storageFreeMb = (storage?.get("free_kb")?.jsonPrimitive?.intOrNull ?: 0) / 1024,
            storageTotalMb = (storage?.get("total_kb")?.jsonPrimitive?.intOrNull ?: 0) / 1024,
            ispOnline = isp?.get("online")?.jsonPrimitive?.booleanOrNull ?: true,
            devices = devices,
            voip = voipStatus
        )
    }

    suspend fun setDevicePaused(
        gatewayIp: String,
        ip: String,
        mac: String,
        paused: Boolean,
        adminPin: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = """{"ip":"$ip","mac":"$mac","paused":$paused}"""
            val conn = (URL("http://$gatewayIp:8080/api/admin/pause").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("X-Admin-Pin", adminPin)
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code == 401) throw SecurityException("Invalid Admin PIN")
                if (code !in 200..299) throw IllegalStateException("Pause request failed (HTTP $code)")
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun parseVoipStatus(gatewayIp: String, voipObj: JsonObject?): RouterVoipStatus {
        if (voipObj == null) return RouterVoipStatus(sipHost = gatewayIp)
        val sipObj = voipObj["sip"]?.jsonObject
        val imsDetail = voipObj["ims_detail"]?.jsonPrimitive?.content.orEmpty()
        val extractedNum = Regex("""(\+?91\d{10}|0\d{10})""").find(imsDetail)?.value

        return RouterVoipStatus(
            asteriskRunning = voipObj["asterisk_running"]?.jsonPrimitive?.booleanOrNull ?: false,
            imsRegistered = voipObj["ims_registered"]?.jsonPrimitive?.booleanOrNull ?: false,
            imsStatus = voipObj["ims_status"]?.jsonPrimitive?.content ?: "Unknown",
            connectedPhones = voipObj["connected_phones"]?.jsonPrimitive?.intOrNull ?: 0,
            sipHost = sipObj?.get("host")?.jsonPrimitive?.content ?: gatewayIp,
            sipPort = sipObj?.get("port")?.jsonPrimitive?.intOrNull ?: 5068,
            sipUser = sipObj?.get("user")?.jsonPrimitive?.content ?: "phone",
            sipPass = sipObj?.get("pass")?.jsonPrimitive?.content.orEmpty(),
            phoneNumber = extractedNum
        )
    }

    private fun httpGet(urlStr: String, timeoutMs: Int): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
        }
        return try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${conn.responseCode} from $urlStr")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
