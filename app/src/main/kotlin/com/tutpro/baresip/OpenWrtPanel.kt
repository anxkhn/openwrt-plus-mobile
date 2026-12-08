package com.tutpro.baresip

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Router
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

data class GuardStatus(
    val batteryUnrestricted: Boolean,
    val fullScreenAllowed: Boolean,
    val notificationsAllowed: Boolean,
    val micAllowed: Boolean,
    val contactsAllowed: Boolean,
    val callLogAllowed: Boolean,
    val smsAllowed: Boolean
) {
    val allGreen: Boolean
        get() = batteryUnrestricted && fullScreenAllowed && notificationsAllowed &&
            micAllowed && contactsAllowed && callLogAllowed && smsAllowed
}

fun hasPerm(ctx: Context, perm: String): Boolean =
    ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

fun checkGuardStatus(ctx: Context): GuardStatus {
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
    val batteryOk = pm.isIgnoringBatteryOptimizations(ctx.packageName)

    val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val fullScreenOk = if (Build.VERSION.SDK_INT >= 34) {
        nm.canUseFullScreenIntent()
    } else {
        true
    }

    val notifOk = if (Build.VERSION.SDK_INT >= 33) {
        hasPerm(ctx, Manifest.permission.POST_NOTIFICATIONS)
    } else {
        true
    }

    return GuardStatus(
        batteryUnrestricted = batteryOk,
        fullScreenAllowed = fullScreenOk,
        notificationsAllowed = notifOk,
        micAllowed = hasPerm(ctx, Manifest.permission.RECORD_AUDIO),
        contactsAllowed = hasPerm(ctx, Manifest.permission.READ_CONTACTS),
        callLogAllowed = hasPerm(ctx, Manifest.permission.READ_CALL_LOG) &&
            hasPerm(ctx, Manifest.permission.READ_PHONE_STATE),
        smsAllowed = hasPerm(ctx, Manifest.permission.READ_SMS) &&
            hasPerm(ctx, Manifest.permission.SEND_SMS)
    )
}

fun enableAndroidContactsIfGranted(ctx: Context) {
    if (!hasPerm(ctx, Manifest.permission.READ_CONTACTS)) return
    if (BaresipService.contactsMode == "baresip") {
        BaresipService.contactsMode = "both"
        Config.replaceVariable("contacts_mode", "both")
        Config.save()
    }
    Contact.loadAndroidContacts(ctx)
    Contact.contactsUpdate()
}

@SuppressLint("BatteryLife")
private fun requestBatteryExemption(ctx: Context) {
    try {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${ctx.packageName}")
        }
        ctx.startActivity(intent)
    } catch (_: Exception) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Exception) {}
    }
}

private fun openFullScreenIntentSettings(ctx: Context) {
    if (Build.VERSION.SDK_INT >= 34) {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = Uri.parse("package:${ctx.packageName}")
            }
            ctx.startActivity(intent)
            return
        } catch (_: Exception) {}
    }
    openAppDetails(ctx)
}

private fun openAppDetails(ctx: Context) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${ctx.packageName}")
        }
        ctx.startActivity(intent)
    } catch (_: Exception) {}
}

private fun openOemAutoStart(ctx: Context) {
    val candidates = listOf(
        ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        ComponentName("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"),
        ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")
    )
    for (cn in candidates) {
        try {
            val intent = Intent().setComponent(cn)
            if (ctx.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                ctx.startActivity(intent)
                return
            }
        } catch (_: Exception) {}
    }
    openAppDetails(ctx)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenWrtGuardSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                enableAndroidContactsIfGranted(ctx)
                tick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        enableAndroidContactsIfGranted(ctx)
        tick++
    }

    val status = remember(tick) { checkGuardStatus(ctx) }
    val missingRuntime = buildList {
        if (!status.micAllowed) add(Manifest.permission.RECORD_AUDIO)
        if (!status.notificationsAllowed && Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        if (!status.contactsAllowed) {
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.WRITE_CONTACTS)
        }
        if (!status.callLogAllowed) {
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.WRITE_CALL_LOG)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.CALL_PHONE)
        }
        if (!status.smsAllowed) {
            add(Manifest.permission.READ_SMS)
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.RECEIVE_SMS)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = if (status.allGreen) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (status.allGreen) "All Phone & Background Guards Active" else "Phone & Background Permissions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (missingRuntime.isNotEmpty()) {
                Button(
                    onClick = { permLauncher.launch(missingRuntime.toTypedArray()) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Allow All Phone Permissions (${missingRuntime.size})")
                }
            }

            GuardRow(
                icon = Icons.Filled.Contacts,
                title = "Google & Device Contacts",
                granted = status.contactsAllowed,
                onClick = {
                    permLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
                }
            )
            GuardRow(
                icon = Icons.Filled.History,
                title = "Call Log & Phone State",
                granted = status.callLogAllowed,
                onClick = {
                    permLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_CALL_LOG,
                            Manifest.permission.WRITE_CALL_LOG,
                            Manifest.permission.READ_PHONE_STATE,
                            Manifest.permission.CALL_PHONE
                        )
                    )
                }
            )
            GuardRow(
                icon = Icons.Filled.Sms,
                title = "SMS Messaging",
                granted = status.smsAllowed,
                onClick = {
                    permLauncher.launch(
                        arrayOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS)
                    )
                }
            )
            GuardRow(
                icon = Icons.Filled.Mic,
                title = "Microphone & Notifications",
                granted = status.micAllowed && status.notificationsAllowed,
                onClick = {
                    val req = buildList {
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    permLauncher.launch(req.toTypedArray())
                }
            )
            GuardRow(
                icon = Icons.Filled.BatteryChargingFull,
                title = "Unrestricted Background Battery",
                granted = status.batteryUnrestricted,
                onClick = { requestBatteryExemption(ctx) }
            )
            GuardRow(
                icon = Icons.Filled.LockOpen,
                title = "Full-Screen Lock-Screen Ringing",
                granted = status.fullScreenAllowed,
                onClick = { openFullScreenIntentSettings(ctx) }
            )

            OutlinedButton(
                onClick = { openOemAutoStart(ctx) },
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(22.dp)
            ) {
                Icon(Icons.Filled.Security, null, Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open OEM Auto-Start Settings")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun GuardRow(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (granted) "Active" else "Enable",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (granted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun OpenWrtQuickConnectCard(
    viewModel: ViewModel,
    onScanQr: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    var routerIp by remember { mutableStateOf("192.168.1.1") }
    var sipPort by remember { mutableStateOf("5068") }
    var sipUser by remember { mutableStateOf("phone") }
    var sipPass by remember { mutableStateOf("HomePhone2026") }

    Card(
        modifier = modifier.fillMaxWidth().padding(bottom = 16.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Router,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Connect to OpenWrt+ Router",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Uses persistent LAN UDP with zero cloud push overhead.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = routerIp,
                    onValueChange = { routerIp = it.trim() },
                    label = { Text("Router IP") },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f)
                )
                OutlinedTextField(
                    value = sipPort,
                    onValueChange = { sipPort = it.trim() },
                    label = { Text("Port") },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sipUser,
                    onValueChange = { sipUser = it.trim() },
                    label = { Text("User") },
                    singleLine = true,
                    modifier = Modifier.weight(0.75f)
                )
                OutlinedTextField(
                    value = sipPass,
                    onValueChange = { sipPass = it.trim() },
                    label = { Text("Password") },
                    singleLine = true,
                    modifier = Modifier.weight(1.45f)
                )
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    OpenWrtQrProvision.connectSipAccount(ctx, viewModel, routerIp, sipPort, sipUser, sipPass)
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Connect", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onScanQr,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(23.dp)
            ) {
                Text("Scan OpenWrt+ QR Code", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun OpenWrtSettingsCard(
    onOpenAccounts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    var showGuard by remember { mutableStateOf(false) }
    var showManual by remember { mutableStateOf(false) }
    var routerIp by remember { mutableStateOf("192.168.1.1") }
    var sipPort by remember { mutableStateOf("5068") }
    var sipUser by remember { mutableStateOf("phone") }
    var sipPass by remember { mutableStateOf("HomePhone2026") }

    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            // Apply QR directly via Baresip UserAgent (no ViewModel dependency needed)
            val raw = contents.trim()
            if (raw.startsWith("http://") || raw.startsWith("https://") || raw.startsWith("sip:", ignoreCase = true)) {
                Toast.makeText(ctx, "Applying OpenWrt+ QR config...", Toast.LENGTH_SHORT).show()
                applyQrWithoutViewModel(ctx, raw)
            } else {
                Toast.makeText(ctx, "Unrecognized QR format", Toast.LENGTH_LONG).show()
            }
        }
    }

    if (showGuard) {
        OpenWrtGuardSheet(onDismiss = { showGuard = false })
    }

    val activeUa = BaresipService.uas.value.firstOrNull { !it.account.isMobile }
    val statusText = if (activeUa != null) {
        val reg = BaresipService.uasStatus.value[activeUa.account.aor] == R.drawable.circle_green
        val cleanAor = activeUa.account.aor.removePrefix("sip:")
        if (reg) "Connected · $cleanAor" else "Connecting · $cleanAor"
    } else {
        "Not connected to OpenWrt+ router"
    }

    Card(
        modifier = modifier.fillMaxWidth().padding(end = 12.dp, bottom = 8.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Router,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OpenWrt+ Router Connection",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val opts = ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt("Scan OpenWrt+ Router QR Code")
                            setBeepEnabled(false)
                            setOrientationLocked(true)
                        }
                        qrLauncher.launch(opts)
                    },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Icon(Icons.Filled.QrCodeScanner, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan QR", fontSize = 14.sp)
                }
                OutlinedButton(
                    onClick = { showManual = !showManual },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Text(if (showManual) "Hide Form" else "Router Setup", fontSize = 14.sp)
                }
            }

            if (showManual) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = routerIp,
                        onValueChange = { routerIp = it.trim() },
                        label = { Text("Router IP") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = sipPort,
                        onValueChange = { sipPort = it.trim() },
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sipUser,
                        onValueChange = { sipUser = it.trim() },
                        label = { Text("User") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                    OutlinedTextField(
                        value = sipPass,
                        onValueChange = { sipPass = it.trim() },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                }
                Button(
                    onClick = {
                        connectDirectFromSettings(ctx, routerIp, sipPort, sipUser, sipPass)
                        showManual = false
                    },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Text("Save & Connect")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showGuard = true },
                    modifier = Modifier.weight(1f).height(42.dp),
                    shape = RoundedCornerShape(21.dp)
                ) {
                    Icon(Icons.Filled.Shield, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Permissions", fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = onOpenAccounts,
                    modifier = Modifier.weight(1f).height(42.dp),
                    shape = RoundedCornerShape(21.dp)
                ) {
                    Text("SIP Accounts", fontSize = 13.sp)
                }
            }
        }
    }
}

private fun connectDirectFromSettings(
    ctx: Context,
    host: String,
    port: String,
    user: String,
    pass: String
) {
    val aor = "sip:$user@$host"
    val existing = UserAgent.ofAor(aor)
    if (existing != null) {
        Api.ua_register(existing.uap)
        Toast.makeText(ctx, "Re-registering $aor", Toast.LENGTH_SHORT).show()
        return
    }
    val uri = "<$aor>;outbound=\"sip:$host:$port;transport=udp\";" +
        "auth_user=\"$user\";auth_pass=\"$pass\";" +
        "regint=180;pubint=0;mwi=no;check_origin=no;audio_codecs=PCMA/8000/1,PCMU/8000/1"
    val uap = UserAgent.uaAlloc(uri)
    if (uap == 0L) {
        Toast.makeText(ctx, "Failed to allocate account", Toast.LENGTH_LONG).show()
        return
    }
    Account.saveAccounts()
    Api.ua_register(uap)
    Toast.makeText(ctx, "Connected to OpenWrt+ ($host:$port)", Toast.LENGTH_SHORT).show()
}

private fun applyQrWithoutViewModel(ctx: Context, raw: String) {
    if (raw.startsWith("http://") || raw.startsWith("https://")) {
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor()
        exec.execute {
            try {
                val conn = (java.net.URL(raw).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val xml = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val user = Regex("""<entry\s+name="username"[^>]*>([^<]*)</entry>""").find(xml)?.groupValues?.get(1)?.trim() ?: "phone"
                val pass = Regex("""<entry\s+name="passwd"[^>]*>([^<]*)</entry>""").find(xml)?.groupValues?.get(1)?.trim() ?: ""
                val domain = Regex("""<entry\s+name="domain"[^>]*>([^<]*)</entry>""").find(xml)?.groupValues?.get(1)?.trim() ?: "192.168.1.1"
                val proxyRaw = Regex("""<entry\s+name="reg_proxy"[^>]*>([^<]*)</entry>""").find(xml)?.groupValues?.get(1)
                    ?.replace("&lt;", "<")?.replace("&gt;", ">") ?: "sip:$domain:5068;transport=udp"
                val hostPort = Regex("sip:([^;>]+)").find(proxyRaw)?.groupValues?.get(1) ?: "$domain:5068"
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    connectDirectFromSettings(ctx, hostPort.substringBefore(":"), hostPort.substringAfter(":", "5068"), user, pass)
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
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
        connectDirectFromSettings(
            ctx,
            hostPort.substringBefore(":"),
            hostPort.substringAfter(":", "5068"),
            creds.substringBefore(":"),
            creds.substringAfter(":", "")
        )
    }
}
