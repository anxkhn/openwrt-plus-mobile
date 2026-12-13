package com.tutpro.baresip.router.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tutpro.baresip.OpenWrtQrProvision
import com.tutpro.baresip.ViewModel
import com.tutpro.baresip.router.domain.ProvisioningStep
import com.tutpro.baresip.router.domain.ProvisioningUiState
import com.tutpro.baresip.router.domain.RouterCompatibility
import com.tutpro.baresip.router.domain.RouterDetectionResult
import com.tutpro.baresip.router.domain.RouterDevice
import com.tutpro.baresip.router.domain.RouterHealth
import com.tutpro.baresip.router.domain.StepState
import kotlinx.coroutines.launch

@Composable
fun RouterHubScreen(
    baresipViewModel: ViewModel,
    onScanQr: () -> Unit,
    onDialerConnected: () -> Unit = {},
    modifier: Modifier = Modifier,
    routerViewModel: RouterViewModel = viewModel()
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hub by routerViewModel.hubState.collectAsState()
    val prov by routerViewModel.provisioningState.collectAsState()

    var passwordVisible by remember { mutableStateOf(false) }
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var showWifiQrImportSheet by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var restoreError by remember { mutableStateOf<String?>(null) }

    var pendingPinDevice by remember { mutableStateOf<RouterDevice?>(null) }
    var pinDraft by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var pinSubmitting by remember { mutableStateOf(false) }
    val pinFocusRequester = remember { FocusRequester() }

    if (showWifiQrImportSheet) {
        WifiQrImportSheet(
            onDismiss = { showWifiQrImportSheet = false },
            onPasswordImported = { parsed ->
                showWifiQrImportSheet = false
                routerViewModel.applyImportedWifiPassword(parsed.ssid, parsed.password)
            }
        )
    }

    if (showRestoreDialog) {
        val backupInfo = prov.backupTimestamp?.let { " (saved $it)" }.orEmpty()
        AlertDialog(
            onDismissRequest = {
                showRestoreDialog = false
                restoreError = null
            },
            title = { Text("Restore original router config?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "This uploads your immutable pre-unlock backup$backupInfo to ${hub.detection.gatewayIp} and reboots the router (~90s)."
                    )
                    if (restoreError != null) {
                        Text(
                            text = restoreError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        val err = routerViewModel.restoreOriginalBackup(wipeApp = false)
                        if (err != null) {
                            restoreError = err
                        } else {
                            restoreError = null
                            showRestoreDialog = false
                        }
                    }
                ) {
                    Text("Restore Backup")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRestoreDialog = false
                        restoreError = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    val targetDevice = pendingPinDevice
    if (targetDevice != null) {
        LaunchedEffect(targetDevice) {
            runCatching { pinFocusRequester.requestFocus() }
        }
        AlertDialog(
            onDismissRequest = {
                if (!pinSubmitting) {
                    pendingPinDevice = null
                    pinError = null
                }
            },
            title = {
                Text(if (targetDevice.paused) "Resume ${targetDevice.name}" else "Pause ${targetDevice.name}")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter your OpenWrt+ dashboard Admin PIN (default 1234). Controls IPv4 access.")
                    OutlinedTextField(
                        value = pinDraft,
                        onValueChange = {
                            pinDraft = it.trim()
                            pinError = null
                        },
                        label = { Text("Admin PIN") },
                        singleLine = true,
                        isError = pinError != null,
                        supportingText = pinError?.let { err -> { Text(err) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(pinFocusRequester)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !pinSubmitting,
                    onClick = {
                        if (pinDraft.isBlank()) {
                            pinError = "Enter your Admin PIN"
                            return@Button
                        }
                        pinSubmitting = true
                        scope.launch {
                            val res = routerViewModel.toggleDevicePause(targetDevice, pinDraft)
                            pinSubmitting = false
                            res.fold(
                                onSuccess = {
                                    pendingPinDevice = null
                                    pinError = null
                                },
                                onFailure = { err ->
                                    pinError = err.message ?: "Invalid Admin PIN"
                                }
                            )
                        }
                    }
                ) {
                    Text(if (targetDevice.paused) "Resume IPv4" else "Pause IPv4")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !pinSubmitting,
                    onClick = {
                        pendingPinDevice = null
                        pinError = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Router Auto-Detection Card
        item {
            RouterDetectionCard(
                detection = hub.detection,
                isScanning = hub.isScanning,
                onRescan = { routerViewModel.scanRouter() }
            )
        }

        // Optional status banner
        hub.bannerMessage?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { routerViewModel.clearBanner() }) {
                            Text("OK")
                        }
                    }
                }
            }
        }

        // 2. Free Airtel Phone Line Quick-Connect
        val health = hub.health
        val voip = health?.voip
        val hasSipCredentials = voip != null && voip.sipPass.isNotBlank()
        if (health != null || prov.extractedPhoneNumber != null) {
            item {
                FreePhoneLineCard(
                    gatewayIp = hub.detection.gatewayIp,
                    health = health,
                    extractedNumber = prov.extractedPhoneNumber,
                    canAutoConnect = hasSipCredentials && !prov.isRunning,
                    onAutoConnect = {
                        if (voip != null && voip.sipPass.isNotBlank()) {
                            val host = voip.sipHost.ifBlank { hub.detection.gatewayIp }
                            val connected = OpenWrtQrProvision.connectSipAccount(
                                ctx = ctx,
                                viewModel = baresipViewModel,
                                host = host,
                                port = voip.sipPort.toString(),
                                user = voip.sipUser.ifBlank { "phone" },
                                pass = voip.sipPass
                            )
                            if (connected) onDialerConnected()
                        }
                    },
                    onScanQr = onScanQr
                )
            }
        }

        // 3. One-Tap Setup / Live Stepper Card
        item {
            OneTapSetupCard(
                detection = hub.detection,
                prov = prov,
                username = hub.adminUsername,
                onUsernameChange = routerViewModel::updateUsername,
                password = hub.routerPassword,
                onPasswordChange = routerViewModel::updateRouterPassword,
                passwordVisible = passwordVisible,
                onTogglePasswordVisible = { passwordVisible = !passwordVisible },
                installAdGuard = hub.installAdGuard,
                onToggleAdGuard = routerViewModel::updateInstallAdGuard,
                showLogs = showLogs,
                onToggleLogs = { showLogs = !showLogs },
                onStartOrResume = { resume -> routerViewModel.startSetup(resume = resume) },
                onImportWifiQr = { showWifiQrImportSheet = true },
                onCancel = { routerViewModel.cancelSetup() },
                onRequestRestore = {
                    restoreError = null
                    showRestoreDialog = true
                }
            )
        }

        // 4. Live Router Health & Devices Monitor
        if (health != null) {
            item {
                RouterHealthCard(
                    gatewayIp = hub.detection.gatewayIp,
                    health = health,
                    isRefreshing = hub.isRefreshingHealth,
                    onRefresh = { routerViewModel.refreshHealth() },
                    onOpenUrl = { url ->
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            Toast.makeText(ctx, "Unable to open $url", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }

            if (health.devices.isNotEmpty()) {
                item {
                    Text(
                        text = "Connected Devices (${health.devices.count { it.online }})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                    )
                }
                items(health.devices.take(12), key = { "${it.ip}-${it.mac}" }) { dev ->
                    DeviceMonitorRow(
                        device = dev,
                        isPending = hub.pendingPauseIp == dev.ip,
                        onTogglePause = {
                            pinDraft = hub.adminPin
                            pinError = null
                            pendingPinDevice = dev
                        }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun RouterDetectionCard(
    detection: RouterDetectionResult,
    isScanning: Boolean,
    onRescan: () -> Unit
) {
    val badgeColor = when (detection.compatibility) {
        RouterCompatibility.OPENWRT_READY -> MaterialTheme.colorScheme.tertiaryContainer
        RouterCompatibility.COMPATIBLE_STOCK,
        RouterCompatibility.COMPATIBLE_SSH_READY -> MaterialTheme.colorScheme.primaryContainer
        RouterCompatibility.NOT_ON_WIFI,
        RouterCompatibility.UNREACHABLE,
        RouterCompatibility.UNSUPPORTED_MODEL -> MaterialTheme.colorScheme.errorContainer
        RouterCompatibility.DETECTING -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeTextColor = when (detection.compatibility) {
        RouterCompatibility.OPENWRT_READY -> MaterialTheme.colorScheme.onTertiaryContainer
        RouterCompatibility.COMPATIBLE_STOCK,
        RouterCompatibility.COMPATIBLE_SSH_READY -> MaterialTheme.colorScheme.onPrimaryContainer
        RouterCompatibility.NOT_ON_WIFI,
        RouterCompatibility.UNREACHABLE,
        RouterCompatibility.UNSUPPORTED_MODEL -> MaterialTheme.colorScheme.onErrorContainer
        RouterCompatibility.DETECTING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeLabel = when (detection.compatibility) {
        RouterCompatibility.OPENWRT_READY -> "OpenWrt+ Ready"
        RouterCompatibility.COMPATIBLE_SSH_READY -> "SSH Unlocked"
        RouterCompatibility.COMPATIBLE_STOCK -> "Compatible Airtel Router"
        RouterCompatibility.NOT_ON_WIFI -> "Not on Wi-Fi"
        RouterCompatibility.UNSUPPORTED_MODEL -> "Unsupported Model"
        RouterCompatibility.UNREACHABLE -> "Unreachable"
        RouterCompatibility.DETECTING -> "Scanning..."
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(badgeColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (detection.compatibility == RouterCompatibility.NOT_ON_WIFI)
                            Icons.Filled.WifiOff else Icons.Filled.Router,
                        contentDescription = null,
                        tint = badgeTextColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detection.supportedModel?.let { "Airtel ${it.displayName}" }
                            ?: detection.detectedModel
                            ?: "Airtel Router",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = buildString {
                            append(detection.gatewayIp)
                            detection.bssidMac?.let { append(" · $it") }
                            if (detection.isAirtelZyxelOui) append(" · Zyxel")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onRescan,
                    enabled = !isScanning,
                    modifier = Modifier.semantics {
                        contentDescription = if (isScanning) "Scanning router" else "Rescan router"
                    }
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = badgeColor
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeTextColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Text(
                text = detection.detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FreePhoneLineCard(
    gatewayIp: String,
    health: RouterHealth?,
    extractedNumber: String?,
    canAutoConnect: Boolean,
    onAutoConnect: () -> Unit,
    onScanQr: () -> Unit
) {
    val voip = health?.voip
    val displayNumber = voip?.phoneNumber ?: extractedNumber ?: "Airtel Fiber Line"
    val registered = voip?.imsRegistered == true

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Call,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayNumber,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = if (registered) "Free unlimited calling active on $gatewayIp"
                        else "Asterisk status: ${voip?.imsStatus ?: "Setting up..."}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAutoConnect,
                    enabled = canAutoConnect,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Text("Connect Dialer")
                }
                OutlinedButton(
                    onClick = onScanQr,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan QR", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun OneTapSetupCard(
    detection: RouterDetectionResult,
    prov: ProvisioningUiState,
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    passwordVisible: Boolean,
    onTogglePasswordVisible: () -> Unit,
    installAdGuard: Boolean,
    onToggleAdGuard: (Boolean) -> Unit,
    showLogs: Boolean,
    onToggleLogs: () -> Unit,
    onStartOrResume: (Boolean) -> Unit,
    onImportWifiQr: () -> Unit,
    onCancel: () -> Unit,
    onRequestRestore: () -> Unit
) {
    val isBusy = prov.isRunning || prov.isRestoring
    val compatible = detection.supportedModel != null || detection.openWrtRunning

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "1-Tap Airtel Unlock & Free Phone",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = "Every Airtel router includes a free unlimited phone number. Unlock SSH, install OpenWrt+ and set up calling straight from your phone in ~3 minutes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (prov.waitingForWifi) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = prov.statusMessage.ifBlank { "Router rebooting — auto-reconnecting Wi-Fi..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            if (!isBusy) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = onUsernameChange,
                        label = { Text("User") },
                        singleLine = true,
                        modifier = Modifier.weight(0.9f)
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = onPasswordChange,
                        label = { Text("Router Password") },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = onTogglePasswordVisible) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle password"
                                )
                            }
                        },
                        modifier = Modifier.weight(1.6f)
                    )
                }

                OutlinedButton(
                    onClick = onImportWifiQr,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import from Wi-Fi Share Screenshot")
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .toggleable(
                            value = installAdGuard,
                            role = Role.Switch,
                            onValueChange = onToggleAdGuard
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Install AdGuard Home DNS",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Network-wide ad & tracker blocking",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = installAdGuard, onCheckedChange = null)
                }
            }

            // Progress stepper (visible once started, resumed, or errored)
            val showStepper = isBusy || prov.canResume || prov.completed || prov.errorMessage != null
            AnimatedVisibility(visible = showStepper) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (prov.statusMessage.isNotBlank()) {
                        Text(
                            text = prov.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (prov.errorMessage != null)
                                MaterialTheme.colorScheme.error
                            else
                                MaterialTheme.colorScheme.primary
                        )
                    }
                    ProvisioningStep.entries.forEach { step ->
                        val state = prov.stepStates[step] ?: StepState.PENDING
                        StepProgressRow(step = step, state = state)
                    }
                }
            }

            // Action buttons
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                when {
                    prov.isRestoring -> {
                        OutlinedButton(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Restoring Backup...")
                        }
                    }
                    prov.isRunning -> {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Text("Pause Setup")
                        }
                    }
                    prov.canResume -> {
                        Button(
                            onClick = { onStartOrResume(true) },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Text("Resume Setup")
                        }
                        OutlinedButton(
                            onClick = { onStartOrResume(false) },
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Text("Restart")
                        }
                    }
                    else -> {
                        Button(
                            onClick = { onStartOrResume(false) },
                            enabled = compatible || detection.compatibility == RouterCompatibility.UNREACHABLE,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Text(if (detection.openWrtRunning) "Re-run Full Setup" else "Set Up Router & Free Phone")
                        }
                    }
                }
            }

            // Safety Backup & Logs footer
            if (prov.hasBackup || prov.logs.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (prov.hasBackup) {
                        TextButton(onClick = onRequestRestore, enabled = !isBusy) {
                            Icon(Icons.Filled.Restore, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore Backup")
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    if (prov.logs.isNotEmpty()) {
                        TextButton(onClick = onToggleLogs) {
                            Text(if (showLogs) "Hide Logs" else "View Logs (${prov.logs.size})")
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showLogs && prov.logs.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = prov.logs.takeLast(14).joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepProgressRow(step: ProvisioningStep, state: StepState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (state) {
            StepState.COMPLETED -> Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Completed",
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp)
            )
            StepState.RUNNING, StepState.WAITING_WIFI -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp
            )
            StepState.FAILED -> Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = "Failed",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            StepState.PENDING -> Box(
                modifier = Modifier
                    .size(18.dp)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = step.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (state == StepState.RUNNING) FontWeight.SemiBold else FontWeight.Normal,
                color = if (state == StepState.PENDING)
                    MaterialTheme.colorScheme.onSurfaceVariant
                else
                    MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun RouterHealthCard(
    gatewayIp: String,
    health: RouterHealth,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Router Monitor",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    modifier = Modifier.semantics {
                        contentDescription = if (isRefreshing) "Refreshing router status" else "Refresh router status"
                    }
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChip(
                    label = "Temp",
                    value = health.tempC?.let { "%.0f°C".format(it) } ?: "—",
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    label = "Free RAM",
                    value = "${health.memFreeMb} MB",
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    label = "ISP",
                    value = if (health.ispOnline) "Online" else "Down",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { onOpenUrl("http://$gatewayIp:8080/") },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Dashboard")
                }
                OutlinedButton(
                    onClick = { onOpenUrl("http://$gatewayIp:3000/") },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("AdGuard")
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DeviceMonitorRow(
    device: RouterDevice,
    isPending: Boolean,
    onTogglePause: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = buildString {
                        append(device.ip)
                        if (device.band.isNotBlank()) append(" · ${device.band}")
                        if (device.paused) append(" · IPv4 Paused")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (device.paused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isPending) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onClick = onTogglePause) {
                    Icon(
                        imageVector = if (device.paused) Icons.Filled.PlayCircleOutline else Icons.Filled.PauseCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (device.paused) "Resume" else "Pause")
                }
            }
        }
    }
}
