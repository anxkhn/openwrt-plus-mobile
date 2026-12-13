package com.tutpro.baresip.router.domain

import kotlinx.serialization.Serializable

enum class SupportedRouterModel(
    val displayName: String,
    val oemCode: String,
    val matchTokens: List<String>
) {
    AOT5222ZY(
        displayName = "AOT5222ZY",
        oemCode = "PX5311-R1",
        matchTokens = listOf("AOT5222ZY", "PX5311-R1")
    ),
    AOT5221ZY(
        displayName = "AOT5221ZY",
        oemCode = "PX5311-R0",
        matchTokens = listOf("AOT5221ZY", "PX5311-R0")
    ),
    PMG5617_R20B(
        displayName = "PMG5617-R20B",
        oemCode = "PMG5617-R20B",
        matchTokens = listOf("PMG5617-R20B", "PMG5617")
    );

    companion object {
        fun match(text: String): SupportedRouterModel? {
            val upper = text.uppercase()
            return entries.firstOrNull { model ->
                model.matchTokens.any { token -> upper.contains(token) }
            }
        }
    }
}

enum class RouterCompatibility {
    DETECTING,
    NOT_ON_WIFI,
    COMPATIBLE_STOCK,
    COMPATIBLE_SSH_READY,
    OPENWRT_READY,
    UNSUPPORTED_MODEL,
    UNREACHABLE
}

data class RouterDetectionResult(
    val gatewayIp: String = "192.168.1.1",
    val bssidMac: String? = null,
    val isAirtelZyxelOui: Boolean = false,
    val detectedModel: String? = null,
    val supportedModel: SupportedRouterModel? = null,
    val sshOpen: Boolean = false,
    val openWrtRunning: Boolean = false,
    val imsRegistered: Boolean = false,
    val phoneNumber: String? = null,
    val compatibility: RouterCompatibility = RouterCompatibility.DETECTING,
    val detail: String = "Checking connected Wi-Fi router..."
)

@Serializable
data class VoipCredentials(
    val phoneNumber: String,
    val authUserName: String,
    val authPassword: String,
    val registrarServer: String,
    val outboundProxy: String,
    val standbyOutboundProxy: String = "",
    val imsSubnet: String = "10.5.0.0/16",
    val localSipUser: String = "phone",
    val localSipPass: String = "HomePhone2026",
    val localSipPort: Int = 5068
)

enum class ProvisioningStep(
    val title: String,
    val subtitle: String
) {
    VERIFY_ROUTER("Verify router", "Confirm compatible Airtel Zyxel gateway"),
    BACKUP_CONFIG("Safety backup", "Save encrypted romfile and extract free phone credentials"),
    UNLOCK_SSH("Unlock SSH", "Patch admin UserLevel=0 and enable LAN SSH"),
    WAIT_FOR_REBOOT("Wait for reboot", "Auto-reconnect Wi-Fi and wait for SSH on port 22"),
    UNLOCK_UI_AND_DEBLOAT("Unlock UI & debloat", "Enable full Web UI and block Airtel TR-069"),
    INSTALL_ALPINE_OS("Install Alpine OS", "Provision persistent Alpine Linux on /tmp/app"),
    SETUP_AIRTEL_PHONE("Set up free phone", "Install Asterisk PBX and Airtel IMS VLAN 660 bridge"),
    SETUP_SERVICES_AND_CONNECT("Launch & connect", "Start OpenWrt+ services and connect this dialer")
}

enum class StepState {
    PENDING,
    RUNNING,
    WAITING_WIFI,
    COMPLETED,
    FAILED
}

data class ProvisioningOptions(
    val gatewayIp: String = "192.168.1.1",
    val username: String = "admin",
    val password: String = "",
    val installDashboard: Boolean = true,
    val installAdGuard: Boolean = true,
    val lanSipPass: String = "HomePhone2026",
    val adminPin: String = "1234"
)

data class ProvisioningUiState(
    val isRunning: Boolean = false,
    val isRestoring: Boolean = false,
    val currentStep: ProvisioningStep? = null,
    val stepStates: Map<ProvisioningStep, StepState> = ProvisioningStep.entries.associateWith { StepState.PENDING },
    val statusMessage: String = "",
    val waitingForWifi: Boolean = false,
    val wifiConnected: Boolean = true,
    val extractedPhoneNumber: String? = null,
    val hasBackup: Boolean = false,
    val backupTimestamp: String? = null,
    val canResume: Boolean = false,
    val completed: Boolean = false,
    val errorMessage: String? = null,
    val logs: List<String> = emptyList()
)

data class RouterDevice(
    val ip: String,
    val mac: String,
    val name: String,
    val online: Boolean,
    val band: String = "",
    val signal: Int? = null,
    val paused: Boolean = false,
    val vendor: String = ""
)

data class RouterVoipStatus(
    val asteriskRunning: Boolean = false,
    val imsRegistered: Boolean = false,
    val imsStatus: String = "Unknown",
    val connectedPhones: Int = 0,
    val sipHost: String = "192.168.1.1",
    val sipPort: Int = 5068,
    val sipUser: String = "phone",
    val sipPass: String = "",
    val phoneNumber: String? = null
)

data class RouterHealth(
    val hostname: String = "",
    val alpineVersion: String = "",
    val uptimeSec: Long = 0,
    val tempC: Double? = null,
    val memFreeMb: Int = 0,
    val memTotalMb: Int = 0,
    val storageFreeMb: Int = 0,
    val storageTotalMb: Int = 0,
    val ispOnline: Boolean = true,
    val devices: List<RouterDevice> = emptyList(),
    val voip: RouterVoipStatus = RouterVoipStatus()
)
