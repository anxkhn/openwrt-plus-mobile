package com.tutpro.baresip.router.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.tutpro.baresip.Account
import com.tutpro.baresip.Api
import com.tutpro.baresip.MainActivity
import com.tutpro.baresip.R
import com.tutpro.baresip.UserAgent
import com.tutpro.baresip.router.data.ProvisioningStateStore
import com.tutpro.baresip.router.data.RouterDetector
import com.tutpro.baresip.router.data.RouterScriptBuilder
import com.tutpro.baresip.router.data.RouterSshClient
import com.tutpro.baresip.router.data.ZyxelCrypto
import com.tutpro.baresip.router.data.ZyxelHttpClient
import com.tutpro.baresip.router.data.ZyxelXmlPatcher
import com.tutpro.baresip.router.domain.ProvisioningOptions
import com.tutpro.baresip.router.domain.ProvisioningStep
import com.tutpro.baresip.router.domain.ProvisioningUiState
import com.tutpro.baresip.router.domain.RetryConfig
import com.tutpro.baresip.router.domain.RouterCompatibility
import com.tutpro.baresip.router.domain.StepState
import com.tutpro.baresip.router.domain.VoipCredentials
import com.tutpro.baresip.router.domain.retryWithBackoff
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

class RouterProvisioningService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runCounter = AtomicLong(0L)
    private var activeJob: Job? = null
    private lateinit var stateStore: ProvisioningStateStore
    private lateinit var wifiMonitor: WifiReconnectMonitor
    private lateinit var nm: NotificationManager

    override fun onCreate() {
        super.onCreate()
        stateStore = ProvisioningStateStore(applicationContext)
        wifiMonitor = WifiReconnectMonitor(applicationContext).apply { start() }
        nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()
        restoreSavedCheckpointIntoUi(applicationContext)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SETUP -> {
                if (activeJob?.isActive == true) {
                    appendLog("Setup is already running; ignoring duplicate start request.")
                    return START_NOT_STICKY
                }
                val opts = ProvisioningOptions(
                    gatewayIp = intent.getStringExtra(EXTRA_GATEWAY) ?: "192.168.1.1",
                    username = intent.getStringExtra(EXTRA_USERNAME) ?: "admin",
                    password = intent.getStringExtra(EXTRA_PASSWORD).orEmpty(),
                    installDashboard = intent.getBooleanExtra(EXTRA_INSTALL_DASHBOARD, true),
                    installAdGuard = intent.getBooleanExtra(EXTRA_INSTALL_ADGUARD, true),
                    lanSipPass = intent.getStringExtra(EXTRA_LAN_SIP_PASS) ?: "HomePhone2026",
                    adminPin = intent.getStringExtra(EXTRA_ADMIN_PIN) ?: "1234"
                )
                val resume = intent.getBooleanExtra(EXTRA_RESUME, false)
                promoteToForeground("Preparing OpenWrt+ router setup...")
                launchSetupJob(opts, resume, startId)
            }
            ACTION_RESTORE_BACKUP -> {
                if (activeJob?.isActive == true) {
                    appendLog("An operation is already running; pause it before restoring backup.")
                    return START_NOT_STICKY
                }
                val gatewayIp = intent.getStringExtra(EXTRA_GATEWAY) ?: "192.168.1.1"
                val username = intent.getStringExtra(EXTRA_USERNAME) ?: "admin"
                val password = intent.getStringExtra(EXTRA_PASSWORD).orEmpty()
                val wipeApp = intent.getBooleanExtra(EXTRA_WIPE_APP, false)
                promoteToForeground("Restoring original router configuration...")
                launchRestoreJob(gatewayIp, username, password, wipeApp, startId)
            }
            ACTION_CANCEL -> {
                runCounter.incrementAndGet()
                activeJob?.cancel()
                activeJob = null
                _uiState.update {
                    it.copy(
                        isRunning = false,
                        isRestoring = false,
                        waitingForWifi = false,
                        statusMessage = "Setup paused. You can resume anytime.",
                        canResume = true
                    )
                }
                stopForegroundCompat()
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        runCounter.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        _uiState.update {
            it.copy(
                isRunning = false,
                isRestoring = false,
                waitingForWifi = false,
                canResume = true,
                statusMessage = "Background time limit reached. Open the app and tap Resume to continue."
            )
        }
        stopForegroundCompat()
        stopSelf(startId)
    }

    override fun onDestroy() {
        runCounter.incrementAndGet()
        activeJob?.cancel()
        wifiMonitor.stop()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun launchSetupJob(opts: ProvisioningOptions, resume: Boolean, startId: Int) {
        val myRunId = runCounter.incrementAndGet()
        activeJob = serviceScope.launch {
            try {
                // Always detect the currently connected router FIRST to bind identity
                ensureWifiReady("Waiting for Airtel Wi-Fi connection...")
                val detector = RouterDetector(applicationContext)
                val initialDetection = retryWithBackoff(
                    config = RetryConfig(maxAttempts = 3, initialDelayMs = 1_500L),
                    onRetry = { attempt, _, _ -> appendLog("Retrying router detection ($attempt/3)...") }
                ) {
                    val det = detector.detect(opts.gatewayIp)
                    if (det.compatibility == RouterCompatibility.UNREACHABLE || det.compatibility == RouterCompatibility.NOT_ON_WIFI) {
                        throw IOException(det.detail)
                    }
                    det
                }
                if (initialDetection.supportedModel == null && !initialDetection.openWrtRunning) {
                    throw IllegalStateException(initialDetection.detail)
                }

                val currentRouterId = ProvisioningStateStore.buildRouterId(
                    model = initialDetection.supportedModel?.displayName ?: initialDetection.detectedModel,
                    bssidMac = initialDetection.bssidMac,
                    gatewayIp = opts.gatewayIp
                )

                val savedCp = stateStore.loadCheckpoint()
                if (resume && savedCp.routerId.isNotBlank() && savedCp.routerId != currentRouterId) {
                    throw IllegalStateException(
                        "Connected router ($currentRouterId) does not match saved setup (${savedCp.routerId}). Tap Restart to set up this router."
                    )
                }

                if (!resume) {
                    stateStore.clearProgressForRouter(currentRouterId, opts.gatewayIp)
                }

                val cp = stateStore.loadCheckpoint()
                val completed = cp.completedSteps.mapNotNull { name ->
                    runCatching { ProvisioningStep.valueOf(name) }.getOrNull()
                }.toMutableSet()

                val sshClient = RouterSshClient(
                    host = opts.gatewayIp,
                    port = 22,
                    username = opts.username,
                    password = opts.password
                )

                // On resume, verify key router outputs so volatile state or partial reboots aren't blindly skipped
                if (resume && completed.isNotEmpty()) {
                    if (ProvisioningStep.INSTALL_ALPINE_OS in completed && sshClient.testConnection(5_000)) {
                        val alpineCheck = runCatching {
                            sshClient.exec("test -f /tmp/app/alpine/etc/alpine-release && test -x /tmp/app/bin/pi", 10_000)
                        }.getOrNull()
                        if (alpineCheck?.exitCode != 0) {
                            completed.remove(ProvisioningStep.INSTALL_ALPINE_OS)
                            completed.remove(ProvisioningStep.SETUP_AIRTEL_PHONE)
                            completed.remove(ProvisioningStep.SETUP_SERVICES_AND_CONNECT)
                        }
                    }
                }

                val initialSteps = ProvisioningStep.entries.associateWith { step ->
                    if (step in completed) StepState.COMPLETED else StepState.PENDING
                }

                _uiState.value = ProvisioningUiState(
                    isRunning = true,
                    stepStates = initialSteps,
                    statusMessage = "Starting OpenWrt+ setup on $currentRouterId...",
                    wifiConnected = wifiMonitor.checkWifiNow(),
                    extractedPhoneNumber = cp.voipCredentials?.phoneNumber,
                    hasBackup = stateStore.getOriginalBackupFile(currentRouterId) != null,
                    backupTimestamp = cp.backupTimestamp,
                    canResume = false,
                    logs = listOf("Bound setup to router $currentRouterId (resume=$resume)")
                )
                stateStore.saveCheckpoint(cp.copy(routerId = currentRouterId, gatewayIp = opts.gatewayIp, inProgress = true))

                var voipCreds: VoipCredentials? = cp.voipCredentials
                val httpClient = ZyxelHttpClient(opts.gatewayIp)

                // Step 1: Verify Router
                runStep(ProvisioningStep.VERIFY_ROUTER, completed) {
                    appendLog("Verified ${initialDetection.detectedModel ?: "router"} at ${opts.gatewayIp}, SSH=${initialDetection.sshOpen}")
                }

                // Step 2: Immutable Safety Backup & VoIP Credential Extraction
                var decryptedXml: String? = null
                runStep(ProvisioningStep.BACKUP_CONFIG, completed) {
                    ensureWifiReady("Waiting for Wi-Fi before downloading router backup...")
                    val rawCfg = retryWithBackoff(
                        config = RetryConfig(maxAttempts = 4, initialDelayMs = 2_000L),
                        onRetry = { attempt, err, _ ->
                            appendLog("Backup attempt $attempt failed (${err.message}); retrying...")
                            ensureWifiReady("Wi-Fi dropped during backup; waiting to reconnect...")
                        }
                    ) {
                        if (!httpClient.login(opts.username, opts.password)) {
                            throw SecurityException("Router web login failed. Check the admin password on the router sticker.")
                        }
                        httpClient.downloadBackup()
                    }
                    val xml = ZyxelCrypto.decryptConfig(rawCfg)
                    decryptedXml = xml
                    val (cfgFile, stamp) = stateStore.saveBackupFiles(currentRouterId, rawCfg, xml)
                    appendLog("Protected immutable pre-change backup (${cfgFile.length()} bytes, $stamp)")

                    voipCreds = ZyxelXmlPatcher.extractVoipCredentials(xml, opts.lanSipPass)
                    if (voipCreds != null) {
                        val updatedCp = stateStore.loadCheckpoint().copy(voipCredentials = voipCreds)
                        stateStore.saveCheckpoint(updatedCp)
                        _uiState.update {
                            it.copy(
                                extractedPhoneNumber = voipCreds!!.phoneNumber,
                                hasBackup = true,
                                backupTimestamp = stamp
                            )
                        }
                        appendLog("Extracted Airtel VoIP line: ${voipCreds!!.phoneNumber} (${voipCreds!!.registrarServer})")
                    } else {
                        _uiState.update { it.copy(hasBackup = true, backupTimestamp = stamp) }
                        appendLog("No VoIP credentials found in XML; continuing with OpenWrt+ core setup.")
                    }
                }

                // Step 3: Unlock SSH (ALWAYS probe authenticated SSH first so we never re-upload unnecessarily)
                var rebootTriggered = false
                runStep(ProvisioningStep.UNLOCK_SSH, completed) {
                    ensureWifiReady("Waiting for Wi-Fi before unlocking SSH...")
                    if (sshClient.testConnection(timeoutMs = 5_000)) {
                        appendLog("Authenticated SSH already active on ${opts.gatewayIp}:22; skipping config upload.")
                    } else {
                        val xml = decryptedXml ?: run {
                            val backupFile = stateStore.getOriginalBackupFile(currentRouterId)
                                ?: throw IllegalStateException("Missing router backup XML for $currentRouterId")
                            ZyxelCrypto.decryptConfig(backupFile.readBytes())
                        }
                        val patchedXml = ZyxelXmlPatcher.patchXmlForSsh(xml, username = opts.username, sshPort = 22)
                        val patchedCfg = ZyxelCrypto.encryptConfig(patchedXml)

                        if (!httpClient.login(opts.username, opts.password)) {
                            throw SecurityException("Router login failed before config upload")
                        }
                        // Once restoreBackup transmits the payload, the router may drop the TCP socket immediately to reboot.
                        try {
                            httpClient.restoreBackup(patchedCfg)
                        } catch (io: IOException) {
                            appendLog("Connection closed during config upload (${io.message}) — router likely rebooting; will verify SSH.")
                        }
                        rebootTriggered = true
                        appendLog("SSH-enabled config sent. Waiting for router reboot (~90s)...")
                    }
                }

                // Step 4: Wait for Router Reboot & Auto-Reconnect Wi-Fi
                runStep(ProvisioningStep.WAIT_FOR_REBOOT, completed) {
                    if (rebootTriggered) {
                        updateStatus("Router is rebooting (~90s). Auto-reconnecting Wi-Fi...")
                        delay(15_000L)
                    }
                    val sshReady = wifiMonitor.awaitGatewayPort(
                        gatewayIp = opts.gatewayIp,
                        port = 22,
                        timeoutMs = 240_000L,
                        pollIntervalMs = 3_000L
                    ) { wifiUp, elapsedSec ->
                        _uiState.update {
                            it.copy(
                                waitingForWifi = !wifiUp,
                                wifiConnected = wifiUp,
                                statusMessage = if (!wifiUp) {
                                    "Router Wi-Fi restarting... waiting to reconnect (${elapsedSec}s)"
                                } else {
                                    "Wi-Fi connected. Waiting for SSH on ${opts.gatewayIp}:22 (${elapsedSec}s)..."
                                }
                            )
                        }
                        updateNotification(_uiState.value.statusMessage)
                    }
                    if (!sshReady) {
                        throw IllegalStateException("Timed out waiting for SSH on ${opts.gatewayIp}:22. Reconnect to Airtel Wi-Fi and tap Resume.")
                    }
                    retryWithBackoff(
                        config = RetryConfig(maxAttempts = 5, initialDelayMs = 3_000L),
                        onRetry = { attempt, _, _ -> appendLog("Waiting for SSH daemon login ($attempt/5)...") }
                    ) {
                        if (!sshClient.testConnection(timeoutMs = 8_000)) {
                            throw IllegalStateException("SSH port open but authentication not ready yet")
                        }
                    }
                    appendLog("SSH superadmin access verified on ${opts.gatewayIp}:22")
                }

                // Step 5: Unlock Web UI & Debloat Airtel TR-069
                runStep(ProvisioningStep.UNLOCK_UI_AND_DEBLOAT, completed) {
                    execSshWithRetry(sshClient, RouterScriptBuilder.unlockUiAndDebloatScript(), "Unlock UI & Debloat", 45_000)
                }

                // Step 6: Install Alpine Linux Compute OS on /tmp/app/alpine
                runStep(ProvisioningStep.INSTALL_ALPINE_OS, completed) {
                    execSshWithRetry(sshClient, RouterScriptBuilder.installAlpineOsScript(), "Install Alpine OS", 240_000)
                }

                // Step 7: Configure Free Airtel Phone (Asterisk PBX + nas0_660 Bridge)
                runStep(ProvisioningStep.SETUP_AIRTEL_PHONE, completed) {
                    val creds = voipCreds ?: stateStore.loadCheckpoint().voipCredentials
                    if (creds == null) {
                        appendLog("Skipping Asterisk IMS config (no Airtel VoIP credentials in romfile).")
                    } else {
                        execSshWithRetry(
                            sshClient,
                            RouterScriptBuilder.setupAirtelPhoneScript(creds, opts.gatewayIp),
                            "Configure Airtel Phone PBX",
                            240_000
                        )
                    }
                }

                // Step 8: Install AdGuard / Dashboard, Boot Persistence & Auto-Connect Built-in Dialer
                var dialerAllocated = false
                runStep(ProvisioningStep.SETUP_SERVICES_AND_CONNECT, completed) {
                    if (opts.installAdGuard) {
                        execSshWithRetry(sshClient, RouterScriptBuilder.setupAdGuardScript(), "Install AdGuard Home", 180_000)
                    }
                    if (opts.installDashboard) {
                        execSshWithRetry(sshClient, RouterScriptBuilder.setupDashboardScript(), "Install HomeGuard Dashboard", 90_000)
                    }
                    execSshWithRetry(
                        sshClient,
                        RouterScriptBuilder.setupBootPersistenceScript(opts.installAdGuard, opts.installDashboard),
                        "Configure boot persistence",
                        45_000
                    )

                    val creds = voipCreds ?: stateStore.loadCheckpoint().voipCredentials
                    val sipUser = creds?.localSipUser ?: "phone"
                    val sipPass = creds?.localSipPass ?: opts.lanSipPass
                    val sipPort = creds?.localSipPort ?: 5068
                    dialerAllocated = autoProvisionBuiltInDialer(opts.gatewayIp, sipPort.toString(), sipUser, sipPass)
                    if (dialerAllocated) {
                        appendLog("Provisioned built-in dialer account $sipUser@${opts.gatewayIp}:$sipPort (registration initiated)")
                    } else {
                        appendLog("Router setup finished, but local dialer account could not be allocated yet. Tap Connect Dialer.")
                    }
                }

                val finalCp = stateStore.loadCheckpoint().copy(inProgress = false)
                stateStore.saveCheckpoint(finalCp)

                _uiState.update {
                    it.copy(
                        isRunning = false,
                        waitingForWifi = false,
                        currentStep = null,
                        completed = true,
                        canResume = false,
                        errorMessage = null,
                        statusMessage = if (dialerAllocated) {
                            "Setup complete! Dialer configured for ${opts.gatewayIp}:5068 and OpenWrt+ services are live."
                        } else {
                            "Router setup complete! Tap Connect Dialer to link this phone."
                        }
                    )
                }
                updateNotification("OpenWrt+ setup complete! Free phone line is ready.")
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message ?: "Unexpected error during router setup"
                appendLog("ERROR: $msg")
                val failedStep = _uiState.value.currentStep
                _uiState.update { state ->
                    val updatedSteps = state.stepStates.toMutableMap()
                    if (failedStep != null) updatedSteps[failedStep] = StepState.FAILED
                    state.copy(
                        isRunning = false,
                        waitingForWifi = false,
                        stepStates = updatedSteps,
                        errorMessage = msg,
                        canResume = true,
                        statusMessage = "Paused at ${failedStep?.title ?: "setup"}: $msg"
                    )
                }
                updateNotification("Setup paused — tap to resume safely")
            } finally {
                if (runCounter.get() == myRunId) {
                    stopForegroundCompat()
                    stopSelf(startId)
                }
            }
        }
    }

    private fun launchRestoreJob(
        gatewayIp: String,
        username: String,
        password: String,
        wipeApp: Boolean,
        startId: Int
    ) {
        val myRunId = runCounter.incrementAndGet()
        activeJob = serviceScope.launch {
            _uiState.update {
                it.copy(
                    isRestoring = true,
                    errorMessage = null,
                    statusMessage = "Verifying router identity and saved backup..."
                )
            }
            try {
                ensureWifiReady("Waiting for Wi-Fi to restore router backup...")
                val detector = RouterDetector(applicationContext)
                val detection = detector.detect(gatewayIp)
                val currentRouterId = ProvisioningStateStore.buildRouterId(
                    model = detection.supportedModel?.displayName ?: detection.detectedModel,
                    bssidMac = detection.bssidMac,
                    gatewayIp = gatewayIp
                )
                val backupFile = stateStore.getOriginalBackupFile(currentRouterId)
                    ?: throw IllegalStateException("No original backup found for connected router ($currentRouterId). Refusing to restore.")

                if (wipeApp) {
                    val ssh = RouterSshClient(gatewayIp, 22, username, password)
                    try {
                        execSshWithRetry(ssh, RouterScriptBuilder.rollbackScript(wipeApp = true), "Clean /tmp/app", 60_000)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        appendLog("SSH cleanup skipped (${t.message}); proceeding with original romfile restore.")
                    }
                }

                val client = ZyxelHttpClient(gatewayIp)
                if (!client.login(username, password)) {
                    throw SecurityException("Router login failed during backup restore")
                }
                try {
                    client.restoreBackup(backupFile.readBytes())
                } catch (io: IOException) {
                    appendLog("Connection closed during backup upload (${io.message}) — router rebooting to restored config.")
                }
                appendLog("Uploaded original backup (${backupFile.name}) for $currentRouterId. Router is rebooting.")
                stateStore.clearProgressForRouter(currentRouterId, gatewayIp)
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        completed = false,
                        canResume = false,
                        statusMessage = "Original router backup restored for $currentRouterId. Router is rebooting (~90s)."
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message ?: "Restore failed"
                appendLog("RESTORE ERROR: $msg")
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        errorMessage = msg,
                        statusMessage = "Restore failed: $msg"
                    )
                }
            } finally {
                if (runCounter.get() == myRunId) {
                    stopForegroundCompat()
                    stopSelf(startId)
                }
            }
        }
    }

    private suspend fun runStep(
        step: ProvisioningStep,
        completed: MutableSet<ProvisioningStep>,
        block: suspend () -> Unit
    ) {
        if (step in completed) {
            appendLog("Skipping already completed step: ${step.title}")
            return
        }
        _uiState.update { state ->
            state.copy(
                currentStep = step,
                stepStates = state.stepStates + (step to StepState.RUNNING),
                statusMessage = "${step.title}: ${step.subtitle}",
                errorMessage = null
            )
        }
        updateNotification("${step.title} — ${step.subtitle}")
        block()
        completed.add(step)
        stateStore.markStepCompleted(step)
        _uiState.update { state ->
            state.copy(stepStates = state.stepStates + (step to StepState.COMPLETED))
        }
    }

    private suspend fun execSshWithRetry(
        ssh: RouterSshClient,
        script: String,
        label: String,
        timeoutMs: Int
    ) {
        retryWithBackoff(
            config = RetryConfig(maxAttempts = 4, initialDelayMs = 2_500L, maxDelayMs = 12_000L),
            onRetry = { attempt, err, _ ->
                appendLog("$label attempt $attempt failed (${err.message}); checking Wi-Fi and retrying...")
                ensureWifiReady("Wi-Fi disconnected during $label — waiting to reconnect...")
            }
        ) {
            ensureWifiReady("Waiting for Wi-Fi before $label...")
            val res = ssh.exec(script, timeoutMs = timeoutMs)
            if (res.exitCode != 0) {
                val tail = (res.stderr.ifBlank { res.stdout }).trim().takeLast(240)
                throw IllegalStateException("$label exited ${res.exitCode}: $tail")
            }
            appendLog("$label succeeded.")
        }
    }

    private suspend fun ensureWifiReady(message: String) {
        if (wifiMonitor.checkWifiNow()) {
            _uiState.update { it.copy(waitingForWifi = false, wifiConnected = true) }
            return
        }
        _uiState.update { it.copy(waitingForWifi = true, wifiConnected = false, statusMessage = message) }
        updateNotification(message)
        val reconnected = wifiMonitor.awaitWifi(timeoutMs = 240_000L)
        _uiState.update { it.copy(waitingForWifi = false, wifiConnected = reconnected) }
        if (!reconnected) {
            throw IllegalStateException("Wi-Fi did not reconnect within 4 minutes. Connect to Airtel Wi-Fi and tap Resume.")
        }
        delay(2_000L)
    }

    private suspend fun autoProvisionBuiltInDialer(
        host: String,
        port: String,
        user: String,
        pass: String
    ): Boolean = withContext(Dispatchers.Main) {
        runCatching {
            val aor = "sip:$user@$host"
            val existing = UserAgent.ofAor(aor)
            if (existing != null) {
                Api.ua_register(existing.uap)
                true
            } else {
                val uri = "<$aor>;outbound=\"sip:$host:$port;transport=udp\";" +
                    "auth_user=\"$user\";auth_pass=\"$pass\";" +
                    "regint=180;pubint=0;mwi=no;check_origin=no;audio_codecs=PCMA/8000/1,PCMU/8000/1"
                val uap = UserAgent.uaAlloc(uri)
                if (uap == 0L) {
                    false
                } else {
                    Account.saveAccounts()
                    Api.ua_register(uap)
                    true
                }
            }
        }.getOrDefault(false)
    }

    private fun updateStatus(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
        updateNotification(msg)
    }

    private fun appendLog(line: String) {
        _uiState.update { it.copy(logs = (it.logs + line).takeLast(40)) }
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "OpenWrt+ Router Setup",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows progress while unlocking and configuring your Airtel router"
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_call)
            .setContentTitle("OpenWrt+ Router Setup")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .build()
    }

    private fun promoteToForeground(text: String) {
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(text: String) {
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(text)) }
    }

    private fun stopForegroundCompat() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    companion object {
        private const val CHANNEL_ID = "openwrt_router_setup"
        private const val NOTIFICATION_ID = 4201

        private const val ACTION_START_SETUP = "com.tutpro.baresip.router.START_SETUP"
        private const val ACTION_RESTORE_BACKUP = "com.tutpro.baresip.router.RESTORE_BACKUP"
        private const val ACTION_CANCEL = "com.tutpro.baresip.router.CANCEL"

        private const val EXTRA_GATEWAY = "gateway"
        private const val EXTRA_USERNAME = "username"
        private const val EXTRA_PASSWORD = "password"
        private const val EXTRA_INSTALL_DASHBOARD = "install_dashboard"
        private const val EXTRA_INSTALL_ADGUARD = "install_adguard"
        private const val EXTRA_LAN_SIP_PASS = "lan_sip_pass"
        private const val EXTRA_ADMIN_PIN = "admin_pin"
        private const val EXTRA_RESUME = "resume"
        private const val EXTRA_WIPE_APP = "wipe_app"

        private val _uiState = MutableStateFlow(ProvisioningUiState())
        val uiState: StateFlow<ProvisioningUiState> = _uiState.asStateFlow()

        fun restoreSavedCheckpointIntoUi(ctx: Context) {
            if (_uiState.value.isRunning || _uiState.value.isRestoring) return
            val store = ProvisioningStateStore(ctx.applicationContext)
            val cp = store.loadCheckpoint()
            val completed = cp.completedSteps.mapNotNull { name ->
                runCatching { ProvisioningStep.valueOf(name) }.getOrNull()
            }.toSet()
            val stepStates = ProvisioningStep.entries.associateWith { step ->
                if (step in completed) StepState.COMPLETED else StepState.PENDING
            }
            _uiState.update {
                it.copy(
                    stepStates = stepStates,
                    extractedPhoneNumber = cp.voipCredentials?.phoneNumber,
                    hasBackup = store.getOriginalBackupFile(cp.routerId) != null,
                    backupTimestamp = cp.backupTimestamp,
                    canResume = cp.inProgress && completed.size < ProvisioningStep.entries.size,
                    completed = completed.size == ProvisioningStep.entries.size
                )
            }
        }

        fun startSetup(ctx: Context, options: ProvisioningOptions, resume: Boolean = false) {
            val intent = Intent(ctx, RouterProvisioningService::class.java).apply {
                action = ACTION_START_SETUP
                putExtra(EXTRA_GATEWAY, options.gatewayIp)
                putExtra(EXTRA_USERNAME, options.username)
                putExtra(EXTRA_PASSWORD, options.password)
                putExtra(EXTRA_INSTALL_DASHBOARD, options.installDashboard)
                putExtra(EXTRA_INSTALL_ADGUARD, options.installAdGuard)
                putExtra(EXTRA_LAN_SIP_PASS, options.lanSipPass)
                putExtra(EXTRA_ADMIN_PIN, options.adminPin)
                putExtra(EXTRA_RESUME, resume)
            }
            ctx.startForegroundService(intent)
        }

        fun restoreOriginalBackup(
            ctx: Context,
            gatewayIp: String,
            username: String,
            password: String,
            wipeApp: Boolean = false
        ) {
            val intent = Intent(ctx, RouterProvisioningService::class.java).apply {
                action = ACTION_RESTORE_BACKUP
                putExtra(EXTRA_GATEWAY, gatewayIp)
                putExtra(EXTRA_USERNAME, username)
                putExtra(EXTRA_PASSWORD, password)
                putExtra(EXTRA_WIPE_APP, wipeApp)
            }
            ctx.startForegroundService(intent)
        }

        fun cancelSetup(ctx: Context) {
            val intent = Intent(ctx, RouterProvisioningService::class.java).apply {
                action = ACTION_CANCEL
            }
            ctx.startService(intent)
        }
    }
}
