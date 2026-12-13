package com.tutpro.baresip.router.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tutpro.baresip.router.data.RouterDetector
import com.tutpro.baresip.router.data.RouterMonitorRepository
import com.tutpro.baresip.router.domain.ProvisioningOptions
import com.tutpro.baresip.router.domain.ProvisioningUiState
import com.tutpro.baresip.router.domain.RouterDetectionResult
import com.tutpro.baresip.router.domain.RouterDevice
import com.tutpro.baresip.router.domain.RouterHealth
import com.tutpro.baresip.router.service.RouterProvisioningService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RouterHubUiState(
    val isScanning: Boolean = false,
    val detection: RouterDetectionResult = RouterDetectionResult(),
    val health: RouterHealth? = null,
    val isRefreshingHealth: Boolean = false,
    val pendingPauseIp: String? = null,
    val bannerMessage: String? = null,
    // Memory-only form state (never persisted to saved-state bundles)
    val adminUsername: String = "admin",
    val routerPassword: String = "",
    val installAdGuard: Boolean = true,
    val adminPin: String = ""
)

class RouterViewModel(application: Application) : AndroidViewModel(application) {

    private val detector = RouterDetector(application.applicationContext)
    private val monitorRepo = RouterMonitorRepository()

    private val _hubState = MutableStateFlow(RouterHubUiState())
    val hubState: StateFlow<RouterHubUiState> = _hubState.asStateFlow()

    val provisioningState: StateFlow<ProvisioningUiState> = RouterProvisioningService.uiState

    private var scanJob: Job? = null
    private var healthRefreshJob: Job? = null
    private var monitorPollingJob: Job? = null
    private var activeGatewayIp: String = "192.168.1.1"

    init {
        RouterProvisioningService.restoreSavedCheckpointIntoUi(application.applicationContext)
        scanRouter()

        // Rescan only when setup transitions from not-completed -> completed
        viewModelScope.launch {
            var previousCompleted = provisioningState.value.completed
            provisioningState
                .map { it.completed }
                .distinctUntilChanged()
                .collect { completed ->
                    if (completed && !previousCompleted) {
                        scanRouter()
                    }
                    previousCompleted = completed
                }
        }
    }

    fun updateUsername(value: String) {
        _hubState.update { it.copy(adminUsername = value) }
    }

    fun updateRouterPassword(value: String) {
        _hubState.update { it.copy(routerPassword = value) }
    }

    fun applyImportedWifiPassword(ssid: String, password: String) {
        val label = if (ssid.isNotBlank()) "Wi-Fi QR ($ssid)" else "Wi-Fi QR screenshot"
        _hubState.update {
            it.copy(
                routerPassword = password,
                bannerMessage = "Imported password from $label"
            )
        }
    }

    fun updateInstallAdGuard(enabled: Boolean) {
        _hubState.update { it.copy(installAdGuard = enabled) }
    }

    fun updateAdminPin(pin: String) {
        _hubState.update { it.copy(adminPin = pin) }
    }

    fun scanRouter(overrideGatewayIp: String? = null) {
        scanJob?.cancel()
        healthRefreshJob?.cancel()
        monitorPollingJob?.cancel()
        scanJob = viewModelScope.launch {
            _hubState.update { it.copy(isScanning = true, bannerMessage = null) }
            val result = detector.detect(overrideGatewayIp)
            activeGatewayIp = result.gatewayIp
            _hubState.update { it.copy(isScanning = false, detection = result, health = null) }
            if (result.openWrtRunning) {
                refreshHealth(result.gatewayIp)
                startMonitorPolling(result.gatewayIp)
            }
        }
    }

    fun refreshHealth(gatewayIp: String = _hubState.value.detection.gatewayIp) {
        healthRefreshJob?.cancel()
        healthRefreshJob = viewModelScope.launch {
            _hubState.update { it.copy(isRefreshingHealth = true) }
            val fetched = runCatching { monitorRepo.fetchHealth(gatewayIp) }.getOrNull()
            if (gatewayIp != activeGatewayIp) return@launch
            _hubState.update { state ->
                state.copy(
                    isRefreshingHealth = false,
                    health = fetched ?: state.health
                )
            }
        }
    }

    private fun startMonitorPolling(gatewayIp: String) {
        monitorPollingJob?.cancel()
        monitorPollingJob = viewModelScope.launch {
            while (isActive) {
                delay(10_000L)
                if (!provisioningState.value.isRunning && gatewayIp == activeGatewayIp) {
                    val fetched = runCatching { monitorRepo.fetchHealth(gatewayIp) }.getOrNull()
                    if (fetched != null && gatewayIp == activeGatewayIp) {
                        _hubState.update { it.copy(health = fetched) }
                    }
                }
            }
        }
    }

    fun startSetup(resume: Boolean = false) {
        val state = _hubState.value
        if (state.routerPassword.isBlank()) {
            _hubState.update { it.copy(bannerMessage = "Enter the router admin password printed on the router label.") }
            return
        }
        _hubState.update { it.copy(bannerMessage = null) }
        RouterProvisioningService.startSetup(
            getApplication(),
            ProvisioningOptions(
                gatewayIp = state.detection.gatewayIp,
                username = state.adminUsername.trim().ifBlank { "admin" },
                password = state.routerPassword,
                installDashboard = true,
                installAdGuard = state.installAdGuard
            ),
            resume = resume
        )
    }

    fun cancelSetup() {
        RouterProvisioningService.cancelSetup(getApplication())
    }

    fun restoreOriginalBackup(wipeApp: Boolean): String? {
        val state = _hubState.value
        if (state.routerPassword.isBlank()) {
            return "Enter the router admin password first."
        }
        RouterProvisioningService.restoreOriginalBackup(
            getApplication(),
            state.detection.gatewayIp,
            state.adminUsername.trim().ifBlank { "admin" },
            state.routerPassword,
            wipeApp
        )
        return null
    }

    suspend fun toggleDevicePause(device: RouterDevice, adminPin: String): Result<Unit> {
        val gw = activeGatewayIp
        _hubState.update { it.copy(pendingPauseIp = device.ip, bannerMessage = null, adminPin = adminPin) }
        val result = monitorRepo.setDevicePaused(gw, device.ip, device.mac, !device.paused, adminPin)
        if (gw != activeGatewayIp) return result
        _hubState.update { state ->
            state.copy(
                pendingPauseIp = null,
                bannerMessage = result.fold(
                    onSuccess = {
                        if (!device.paused) "Paused IPv4 internet for ${device.name}"
                        else "Resumed IPv4 internet for ${device.name}"
                    },
                    onFailure = { null }
                )
            )
        }
        if (result.isSuccess) {
            refreshHealth(gw)
        }
        return result
    }

    fun clearBanner() {
        _hubState.update { it.copy(bannerMessage = null) }
    }

    override fun onCleared() {
        scanJob?.cancel()
        healthRefreshJob?.cancel()
        monitorPollingJob?.cancel()
        super.onCleared()
    }
}
