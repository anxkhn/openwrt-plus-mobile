package com.tutpro.baresip.router.data

import android.content.Context
import com.tutpro.baresip.router.domain.ProvisioningStep
import com.tutpro.baresip.router.domain.VoipCredentials
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class ProvisioningCheckpoint(
    val routerId: String = "",
    val gatewayIp: String = "192.168.1.1",
    val completedSteps: List<String> = emptyList(),
    val originalBackupPath: String? = null,
    val backupTimestamp: String? = null,
    val voipCredentials: VoipCredentials? = null,
    val inProgress: Boolean = false
)

class ProvisioningStateStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("openwrt_router_setup", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun loadCheckpoint(): ProvisioningCheckpoint {
        val raw = prefs.getString(KEY_CHECKPOINT, null) ?: return ProvisioningCheckpoint()
        return runCatching { json.decodeFromString<ProvisioningCheckpoint>(raw) }
            .getOrDefault(ProvisioningCheckpoint())
    }

    fun saveCheckpoint(checkpoint: ProvisioningCheckpoint) {
        prefs.edit().putString(KEY_CHECKPOINT, json.encodeToString(checkpoint)).apply()
    }

    fun markStepCompleted(step: ProvisioningStep) {
        val cp = loadCheckpoint()
        if (step.name !in cp.completedSteps) {
            saveCheckpoint(cp.copy(completedSteps = cp.completedSteps + step.name))
        }
    }

    fun clearProgressForRouter(routerId: String, gatewayIp: String) {
        val cp = loadCheckpoint()
        val sameRouter = cp.routerId == routerId && routerId.isNotBlank()
        saveCheckpoint(
            ProvisioningCheckpoint(
                routerId = routerId,
                gatewayIp = gatewayIp,
                completedSteps = emptyList(),
                originalBackupPath = if (sameRouter) cp.originalBackupPath else getOriginalBackupFile(routerId)?.absolutePath,
                backupTimestamp = if (sameRouter) cp.backupTimestamp else null,
                voipCredentials = if (sameRouter) cp.voipCredentials else null,
                inProgress = false
            )
        )
    }

    /**
     * Preserves the very first pre-change backup per router as an immutable `original.cfg`.
     * Subsequent runs save timestamped snapshots without overwriting the factory rollback target.
     */
    fun saveBackupFiles(
        routerId: String,
        encryptedCfg: ByteArray,
        decryptedXml: String
    ): Pair<File, String> {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val routerDir = File(context.filesDir, "router_backups/${sanitizeRouterId(routerId)}").apply { mkdirs() }
        val immutableCfg = File(routerDir, "original.cfg")
        val immutableXml = File(routerDir, "original.xml")

        if (!immutableCfg.exists() || immutableCfg.length() <= 16) {
            immutableCfg.writeBytes(encryptedCfg)
            immutableXml.writeText(decryptedXml, Charsets.UTF_8)
        } else {
            File(routerDir, "snapshot-$stamp.cfg").writeBytes(encryptedCfg)
        }

        val cp = loadCheckpoint()
        saveCheckpoint(
            cp.copy(
                routerId = routerId,
                originalBackupPath = immutableCfg.absolutePath,
                backupTimestamp = cp.backupTimestamp ?: stamp
            )
        )
        return immutableCfg to (cp.backupTimestamp ?: stamp)
    }

    fun getOriginalBackupFile(routerId: String): File? {
        if (routerId.isBlank()) return null
        val routerDir = File(context.filesDir, "router_backups/${sanitizeRouterId(routerId)}")
        val immutableCfg = File(routerDir, "original.cfg")
        return if (immutableCfg.exists() && immutableCfg.length() > 16) immutableCfg else null
    }

    companion object {
        private const val KEY_CHECKPOINT = "checkpoint_json"

        fun buildRouterId(model: String?, bssidMac: String?, gatewayIp: String): String {
            val cleanModel = model?.uppercase()?.trim().orEmpty().ifBlank { "AIRTEL" }
            val identity = bssidMac?.uppercase()?.trim()?.takeIf { it.isNotBlank() } ?: gatewayIp.trim()
            return "$cleanModel@$identity"
        }

        private fun sanitizeRouterId(routerId: String): String =
            routerId.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }
    }
}
