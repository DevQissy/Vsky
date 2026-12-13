package com.devqissy.vsky.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import java.net.InetAddress
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import com.devqissy.vsky.MainActivity
import com.devqissy.vsky.R
import com.devqissy.vsky.VSkyApp
import com.devqissy.vsky.util.LocaleHelper
import com.devqissy.vsky.core.cdn.CleanIpScanner
import com.devqissy.vsky.core.dns.PoisonedDnsDetector
import com.devqissy.vsky.core.free.FreeConfigPoolManager
import com.devqissy.vsky.core.ping.RealPingEngine
import com.devqissy.vsky.core.protocol.XrayConfigBuilder
import com.devqissy.vsky.core.switcher.SmartConfigEngine
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.ConnectionMode
import com.devqissy.vsky.model.DpiBypassMode
import com.devqissy.vsky.model.Protocol
import com.devqissy.vsky.model.SplitTunnelMode
import com.devqissy.vsky.model.VpnProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class VSkyVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionMutex = Mutex()
    private var tunInterface: ParcelFileDescriptor? = null
    private var coreController: CoreController? = null
    private var statsJob: Job? = null
    private var healthJob: Job? = null
    private var standbyJob: Job? = null
    private var freeConnectJob: Job? = null
    private var connectJob: Job? = null
    private var switchJob: Job? = null
    private var currentProfile: VpnProfile? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastNetworkHandle: Long = -1L
    private val isSwitching = AtomicBoolean(false)
    private val isDisconnecting = AtomicBoolean(false)

    private val openAppPendingIntent: PendingIntent by lazy {
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private val disconnectPendingIntent: PendingIntent by lazy {
        PendingIntent.getService(
            this,
            1,
            Intent(this, VSkyVpnService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private val switchPendingIntent: PendingIntent by lazy {
        PendingIntent.getService(
            this,
            2,
            Intent(this, VSkyVpnService::class.java).apply { action = ACTION_SWITCH_FASTEST },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private val repo get() = VSkyApp.instance.repository

    private fun str(@StringRes id: Int, vararg args: Any): String {
        val localized = LocaleHelper.applyLocale(this)
        return if (args.isEmpty()) localized.getString(id) else localized.getString(id, *args)
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                stopVpnSession()
                return START_NOT_STICKY
            }
            ACTION_SWITCH_FASTEST -> {
                isDisconnecting.set(false)
                switchJob?.cancel()
                switchJob = scope.launch { switchToFastestWorking(excludeCurrent = true, markCurrentFailed = false) }
                return START_STICKY
            }
            ACTION_RELOAD_ACTIVE -> {
                isDisconnecting.set(false)
                val active = currentProfile
                if (active != null && coreController?.getIsRunning() == true) {
                    connectJob?.cancel()
                    connectJob = scope.launch { startVpnSession(active, isSwitch = true) }
                }
                return START_STICKY
            }
            ACTION_CONNECT_FREE -> {
                isDisconnecting.set(false)
                connectJob?.cancel()
                switchJob?.cancel()
                freeConnectJob?.cancel()
                freeConnectJob = scope.launch { connectFreeMode() }
                return START_STICKY
            }
            ACTION_CONNECT -> {
                isDisconnecting.set(false)
                freeConnectJob?.cancel()
                switchJob?.cancel()
                connectJob?.cancel()
                val profileId = intent.getStringExtra(EXTRA_PROFILE_ID)
                connectJob = scope.launch {
                    val exclusiveProfiles = repo.getExclusiveProfiles()
                    val profile = exclusiveProfiles.firstOrNull { it.id == profileId }
                        ?: repo.getSelectedExclusiveProfile()
                    if (profile != null) {
                        startVpnSession(profile)
                    } else {
                        repo.log("VPN", "No exclusive config selected", isError = true)
                        VpnStateHolder.resetDisconnected(str(R.string.vpn_err_no_exclusive))
                        VSkyTileService.requestUpdate(this@VSkyVpnService)
                        stopSelf()
                    }
                }
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        repo.log("VPN", "VPN permission revoked by system", isError = true)
        stopVpnSession()
        super.onRevoke()
    }

    override fun onDestroy() {
        isDisconnecting.set(true)
        unregisterNetworkMonitor()
        stopCoreAndTun()
        if (VpnStateHolder.state.value.status != VpnConnectionState.DISCONNECTED &&
            VpnStateHolder.state.value.status != VpnConnectionState.ERROR
        ) {
            VpnStateHolder.resetDisconnected(null)
            VSkyTileService.requestUpdate(this)
        }
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun connectFreeMode() {
        val settings = repo.settings.value
        VpnStateHolder.update {
            it.copy(
                status = VpnConnectionState.CONNECTING,
                isFreeConnection = true,
                activeProfileName = "TESTING FREE NODES...",
                activeProtocol = "FREE",
                activeNetwork = "",
                activeSecurity = "",
                activeServerAddress = "",
                activeServerPort = 0,
                errorMessage = null
            )
        }
        startForegroundCompat(buildNotification(str(R.string.notif_testing_free), 0, 0))
        VSkyTileService.requestUpdate(this)

        val verifiedFree = FreeConfigPoolManager.findFirstWorkingFreeServer(
            settings = settings,
            concurrency = 14,
            onLog = { line -> repo.log("Free", line) }
        )

        if (verifiedFree != null) {
            val frag = runCatching {
                if (verifiedFree.detectedFragmentPreset.isNotBlank()) {
                    DpiBypassMode.valueOf(verifiedFree.detectedFragmentPreset)
                } else null
            }.getOrNull()
            startVpnSession(verifiedFree, isSwitch = false, fragmentOverride = frag)
        } else {
            repo.log("Free", "No verified free server available", isError = true)
            stopCoreAndTun()
            VpnStateHolder.resetDisconnected(str(R.string.vpn_err_no_free_server))
            VSkyTileService.requestUpdate(this)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun startVpnSession(
        profile: VpnProfile,
        isSwitch: Boolean = false,
        fragmentOverride: DpiBypassMode? = null
    ): Unit = sessionMutex.withLock {
        if (isDisconnecting.get()) return@withLock
        stopCoreAndTun()
        currentProfile = profile
        if (!profile.isFreePool) {
            repo.selectProfile(profile.id)
        }

        val settings = repo.settings.value
        val activeFragMode = XrayConfigBuilder.resolveEffectiveFragmentMode(profile, settings, fragmentOverride)

        VpnStateHolder.update {
            it.copy(
                status = if (isSwitch) VpnConnectionState.SWITCHING else VpnConnectionState.CONNECTING,
                activeProfileId = profile.id,
                activeProfileName = profile.name,
                activeProtocol = profile.protocol.label,
                activeNetwork = profile.network,
                activeSecurity = profile.security,
                activeServerAddress = profile.address,
                activeServerPort = profile.port,
                isFreeConnection = profile.isFreePool,
                freeStandbyCount = if (profile.isFreePool) FreeConfigPoolManager.getStandbyCount() else 0,
                activeDpiMode = activeFragMode.name,
                lastSpeedMbps = -1.0,
                errorMessage = null
            )
        }

        startForegroundCompat(buildNotification(profile.name, 0, 0))
        VSkyTileService.requestUpdate(this)
        repo.log("VPN", "Connecting: ${profile.name} (${profile.protocol.label} | DPI=${activeFragMode.name})")

        try {
            val dohIp = PoisonedDnsDetector.resolveCleanServerIp(profile.address, settings)
            if (isDisconnecting.get()) return@withLock
            val (effectiveAddress, usedCleanIp) = CleanIpScanner.resolveEffectiveAddress(profile, settings, dohIp)
            if (usedCleanIp) {
                repo.log("CDN", "Injected Cloudflare Clean IP for ${profile.address} -> $effectiveAddress")
            } else if (dohIp != null && dohIp != profile.address) {
                repo.log("DNS", "Clean bootstrap resolve ${profile.address} -> $dohIp (DoH/DoT Race)")
            }

            val configJson = XrayConfigBuilder.build(
                profile = profile,
                settings = settings,
                resolvedServerIp = effectiveAddress,
                forPingOnly = false,
                fragmentOverride = activeFragMode
            )

            val tun = buildTunInterface(settings)
                ?: throw IllegalStateException(str(R.string.vpn_err_tun_failed))
            tunInterface = tun

            val callback = object : CoreCallbackHandler {
                override fun onEmitStatus(code: Long, msg: String?): Long {
                    if (!msg.isNullOrBlank()) {
                        repo.log("Xray", msg)
                    }
                    return 0L
                }

                override fun shutdown(): Long {
                    repo.log("Xray", "Core stopped")
                    return 0L
                }

                override fun startup(): Long {
                    repo.log("Xray", "Core started")
                    return 0L
                }
            }

            val controller = Libv2ray.newCoreController(callback)
            coreController = controller
            activeControllerRef = controller
            controller.startLoop(configJson, tun.fd)

            val version = runCatching { Libv2ray.checkVersionX() }.getOrDefault("Xray")
            VpnStateHolder.update {
                it.copy(
                    status = VpnConnectionState.CONNECTED,
                    activeProfileId = profile.id,
                    activeProfileName = profile.name,
                    activeProtocol = profile.protocol.label,
                    activeNetwork = profile.network,
                    activeSecurity = profile.security,
                    activeServerAddress = profile.address,
                    activeServerPort = profile.port,
                    isFreeConnection = profile.isFreePool,
                    freeStandbyCount = if (profile.isFreePool) FreeConfigPoolManager.getStandbyCount() else 0,
                    resolvedServerIp = effectiveAddress,
                    usedCleanIp = usedCleanIp,
                    activeDpiMode = activeFragMode.name,
                    connectedSinceMs = System.currentTimeMillis(),
                    totalUpBytes = 0L,
                    totalDownBytes = 0L,
                    activeRealPingMs = if (profile.pingMs >= 0L) profile.pingMs else -1L,
                    coreVersion = version,
                    errorMessage = null
                )
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(profile.name, 0, 0))
            VSkyTileService.requestUpdate(this)
            if (settings.hotspotShareEnabled) {
                repo.log("Hotspot", "LAN proxy sharing active on 0.0.0.0 (HTTP:${settings.hotspotHttpPort}, SOCKS5:${settings.hotspotSocksPort})")
            }

            // Live initial verification through active tunnel
            val initialDelay = withTimeoutOrNull(4_500L) {
                runCatching { controller.measureDelay(settings.realPingUrl) }.getOrDefault(-1L)
            } ?: -1L

            if (initialDelay >= 0L) {
                if (!profile.isFreePool) {
                    repo.clearProfileCooldown(profile.id)
                    val score = RealPingEngine.computeQualityScore(profile, initialDelay, 0L, 0)
                    repo.updateProfilePing(
                        profileId = profile.id,
                        realPingMs = initialDelay,
                        qualityScore = score,
                        detectedFragmentPreset = if (activeFragMode != DpiBypassMode.OFF) activeFragMode.name else ""
                    )
                }
                VpnStateHolder.update { it.copy(activeRealPingMs = initialDelay) }
                repo.log("Ping", "Connection verified — real delay: ${initialDelay}ms")
            } else if (
                !isDisconnecting.get() &&
                fragmentOverride == null &&
                settings.dpiBypassMode == DpiBypassMode.AUTO &&
                activeFragMode == DpiBypassMode.OFF &&
                profile.protocol in setOf(Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN) &&
                profile.security.equals("tls", ignoreCase = true)
            ) {
                repo.log("DPI", "Direct TLS handshake timed out — auto-enabling TLS Fragment...")
                connectJob = scope.launch {
                    startVpnSession(profile, isSwitch = true, fragmentOverride = DpiBypassMode.BALANCED)
                }
                return@withLock
            }

            // If connected to a Free server, quietly verify 3 backup Free servers in background for instant failover
            if (profile.isFreePool) {
                launchFreeStandbyWarmup(profile, settings)
            }

            registerNetworkMonitor()
            startStatsPolling(profile)
            startHealthMonitor()
        } catch (e: Exception) {
            val msg = e.message ?: str(R.string.vpn_err_unknown)
            repo.log("VPN", "Connection failed: $msg", isError = true)
            stopCoreAndTun()
            VpnStateHolder.resetDisconnected(msg)
            VSkyTileService.requestUpdate(this)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun launchFreeStandbyWarmup(activeFreeProfile: VpnProfile, settings: AppSettings) {
        standbyJob?.cancel()
        standbyJob = scope.launch {
            FreeConfigPoolManager.warmUpStandbyBackups(
                settings = settings,
                activeServerKey = activeFreeProfile.fingerprintKey(),
                targetCount = FreeConfigPoolManager.STANDBY_TARGET_COUNT,
                concurrency = 6,
                onStandbyUpdated = { readyCount ->
                    VpnStateHolder.update { it.copy(freeStandbyCount = readyCount) }
                },
                onLog = { line -> repo.log("FreeStandby", line) }
            )
        }
    }

    private fun buildTunInterface(settings: AppSettings): ParcelFileDescriptor? {
        val mtu = settings.tunMtu.coerceIn(1200, 1500)
        val builder = Builder()
            .setSession("V sky")
            .setMtu(mtu)
            .addAddress("10.0.0.2", 30)
            .addRoute("0.0.0.0", 0)
            .addAddress("fd00:10:0::2", 126)
            .addRoute("::", 0)
            .addDnsServer(
                if (settings.dnsGuardEnabled && settings.bootstrapDnsIp.isNotBlank()) {
                    settings.bootstrapDnsIp
                } else {
                    "1.1.1.1"
                }
            )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        if (settings.hotspotShareEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                builder.excludeRoute(IpPrefix(InetAddress.getByName("192.168.0.0"), 16))
                builder.excludeRoute(IpPrefix(InetAddress.getByName("172.16.0.0"), 12))
                builder.excludeRoute(IpPrefix(InetAddress.getByName("fe80::"), 10))
                builder.excludeRoute(IpPrefix(InetAddress.getByName("fc00::"), 7))
            }
        }

        // Android VpnService forbids mixing addAllowedApplication and addDisallowedApplication
        val useOnlySelected = settings.splitTunnelMode == SplitTunnelMode.ONLY_SELECTED &&
            settings.selectedPackages.any { it != packageName }

        if (useOnlySelected) {
            settings.selectedPackages.forEach { pkg ->
                if (pkg != packageName) runCatching { builder.addAllowedApplication(pkg) }
            }
        } else {
            runCatching { builder.addDisallowedApplication(packageName) }
            if (settings.splitTunnelMode == SplitTunnelMode.BYPASS_SELECTED) {
                settings.selectedPackages.forEach { pkg ->
                    if (pkg != packageName) runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
        }

        return builder.establish()
    }

    private fun registerNetworkMonitor() {
        unregisterNetworkMonitor()
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val handle = network.networkHandle
                if (lastNetworkHandle != -1L && lastNetworkHandle != handle) {
                    val settings = repo.settings.value
                    PoisonedDnsDetector.clearCache()
                    repo.log("Net", "Network change detected (Wi-Fi/Cellular) — DNS cache cleared")
                    if (settings.autoNetworkSwitchFailover && coreController?.getIsRunning() == true) {
                        scope.launch {
                            delay(1_600L)
                            val ctrl = coreController ?: return@launch
                            if (!ctrl.getIsRunning()) return@launch
                            val check = withTimeoutOrNull(4_000L) {
                                runCatching { ctrl.measureDelay(settings.realPingUrl) }.getOrDefault(-1L)
                            } ?: -1L
                            if (check < 0L || check > settings.autoSwitchThresholdMs) {
                                repo.log("Net", "Current node unstable on new network — auto-switching...", isError = true)
                                switchToFastestWorking(excludeCurrent = true, markCurrentFailed = false)
                            } else {
                                VpnStateHolder.update { it.copy(activeRealPingMs = check) }
                            }
                        }
                    }
                }
                lastNetworkHandle = handle
            }
        }
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching {
            cm.registerNetworkCallback(req, cb)
            networkCallback = cb
        }
    }

    private fun unregisterNetworkMonitor() {
        val cb = networkCallback ?: return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { cm?.unregisterNetworkCallback(cb) }
        networkCallback = null
        lastNetworkHandle = -1L
    }

    private fun startStatsPolling(profile: VpnProfile) {
        statsJob?.cancel()
        statsJob = scope.launch {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            var lastNotifiedUp = -1L
            var lastNotifiedDown = -1L
            while (isActive) {
                delay(1000L)
                val controller = coreController ?: break
                if (!controller.getIsRunning()) {
                    if (!isDisconnecting.get() && coreController === controller) {
                        repo.log("Xray", "Core stopped unexpectedly — triggering recovery", isError = true)
                        switchJob?.cancel()
                        switchJob = scope.launch { switchToFastestWorking(excludeCurrent = true, markCurrentFailed = true) }
                    }
                    break
                }

                val rawStats = runCatching { controller.queryAllOutboundTrafficStats() }.getOrDefault("")
                var upDelta = 0L
                var downDelta = 0L

                if (rawStats.isNotBlank()) {
                    for (entry in rawStats.split(';')) {
                        val parts = entry.split(',')
                        if (parts.size == 3) {
                            val dir = parts[1].lowercase()
                            val value = parts[2].toLongOrNull() ?: 0L
                            when (dir) {
                                "uplink" -> upDelta += value
                                "downlink" -> downDelta += value
                            }
                        }
                    }
                }

                VpnStateHolder.update { s ->
                    s.copy(
                        uplinkBps = upDelta,
                        downlinkBps = downDelta,
                        totalUpBytes = s.totalUpBytes + upDelta,
                        totalDownBytes = s.totalDownBytes + downDelta
                    )
                }

                // Skip redundant notification IPC updates when speed stays idle at 0 B/s
                if (upDelta != lastNotifiedUp || downDelta != lastNotifiedDown) {
                    lastNotifiedUp = upDelta
                    lastNotifiedDown = downDelta
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        buildNotification(profile.name, upDelta, downDelta)
                    )
                }
            }
        }
    }

    private fun startHealthMonitor() {
        healthJob?.cancel()
        healthJob = scope.launch {
            var consecutiveFailures = 0
            while (isActive) {
                val activeSettings = repo.settings.value
                val isFreeActive = currentProfile?.isFreePool == true
                // Free mode monitors health faster (every 20s) to trigger instant 3-standby failover
                val intervalMs = if (isFreeActive) 20_000L else activeSettings.healthCheckIntervalSec.coerceAtLeast(15) * 1000L
                delay(intervalMs)

                val controller = coreController ?: break
                if (!controller.getIsRunning()) break
                if (!isFreeActive && !activeSettings.autoSwitchEnabled) continue

                val delayMs = withTimeoutOrNull(5_000L) {
                    runCatching { controller.measureDelay(activeSettings.realPingUrl) }.getOrDefault(-1L)
                } ?: -1L

                VpnStateHolder.update { it.copy(activeRealPingMs = delayMs) }

                if (delayMs in 0..activeSettings.autoSwitchThresholdMs) {
                    consecutiveFailures = 0
                    currentProfile?.let { p ->
                        if (!p.isFreePool) {
                            val score = RealPingEngine.computeQualityScore(p, delayMs, p.jitterMs.coerceAtLeast(0L), 0)
                            repo.updateProfilePing(p.id, delayMs, qualityScore = score)
                        }
                    }
                } else {
                    consecutiveFailures++
                    repo.log(
                        "Switcher",
                        "Health check failed (${if (delayMs < 0) "timeout" else "${delayMs}ms"}) — fast recheck...",
                        isError = true
                    )
                    if (consecutiveFailures == 1) {
                        delay(2_500L)
                        val recheck = withTimeoutOrNull(4_000L) {
                            runCatching { controller.measureDelay(activeSettings.realPingUrl) }.getOrDefault(-1L)
                        } ?: -1L
                        if (recheck in 0..activeSettings.autoSwitchThresholdMs) {
                            consecutiveFailures = 0
                            VpnStateHolder.update { it.copy(activeRealPingMs = recheck) }
                            continue
                        }
                        consecutiveFailures++
                    }

                    if (consecutiveFailures >= 2) {
                        consecutiveFailures = 0
                        switchToFastestWorking(excludeCurrent = true, markCurrentFailed = true)
                        break
                    }
                }
            }
        }
    }

    private suspend fun switchToFastestWorking(excludeCurrent: Boolean, markCurrentFailed: Boolean) {
        if (isDisconnecting.get() || !isSwitching.compareAndSet(false, true)) return
        try {
            val settings = repo.settings.value
            val failingProfile = currentProfile
            val useFreeMode = settings.connectionMode == ConnectionMode.FREE || failingProfile?.isFreePool == true

            if (useFreeMode) {
                VpnStateHolder.update { it.copy(status = VpnConnectionState.SWITCHING) }
                VSkyTileService.requestUpdate(this)
                val excludeKey = failingProfile?.fingerprintKey()
                val excludeSet = if (excludeKey != null) setOf(excludeKey) else emptySet()
                // 1. Instant switch from pre-verified 3-node Hot Standby Queue
                val instantStandby = FreeConfigPoolManager.popFastestStandby(excludeSet)
                if (instantStandby != null) {
                    repo.log("FreeStandby", "Instant failover to standby node: ${instantStandby.name} (${instantStandby.pingMs}ms)")
                    val frag = runCatching {
                        if (instantStandby.detectedFragmentPreset.isNotBlank()) {
                            DpiBypassMode.valueOf(instantStandby.detectedFragmentPreset)
                        } else null
                    }.getOrNull()
                    startVpnSession(instantStandby, isSwitch = true, fragmentOverride = frag)
                    return
                }

                // 2. If standby pool was empty, race fresh Free pool
                repo.log("Free", "Standby pool empty — racing fresh free nodes...")
                val replacement = FreeConfigPoolManager.findFirstWorkingFreeServer(
                    settings = settings,
                    excludeKeys = excludeSet,
                    concurrency = 14,
                    onLog = { line -> repo.log("Free", line) }
                )
                if (isDisconnecting.get()) return
                if (replacement != null) {
                    startVpnSession(replacement, isSwitch = true)
                } else {
                    repo.log("Free", "No fallback free server found", isError = true)
                    if (coreController?.getIsRunning() != true) {
                        VpnStateHolder.resetDisconnected(str(R.string.vpn_err_no_fallback_free))
                        VSkyTileService.requestUpdate(this)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        VpnStateHolder.update { it.copy(status = VpnConnectionState.CONNECTED) }
                        VSkyTileService.requestUpdate(this)
                    }
                }
                return
            }

            // Exclusive Mode: switch strictly among user's manual/subscription configs
            if (markCurrentFailed && failingProfile != null && !failingProfile.isFreePool) {
                val cooldown = SmartConfigEngine.nextCooldownDurationMs(failingProfile.failCount + 1)
                repo.recordProfileFailure(failingProfile.id, cooldown)
                repo.log("Switcher", "Cooldown applied to ${failingProfile.name} for ${cooldown / 1000}s")
            }

            val exclusiveProfiles = repo.getExclusiveProfiles()
            if (exclusiveProfiles.isEmpty()) {
                repo.log("Switcher", "No exclusive configs available for auto-switch", isError = true)
                return
            }

            VpnStateHolder.update { it.copy(status = VpnConnectionState.SWITCHING) }
            VSkyTileService.requestUpdate(this)
            repo.log("Switcher", "Racing top exclusive configs in parallel...")

            val winner = SmartConfigEngine.raceAndSelectBest(
                profiles = exclusiveProfiles,
                settings = settings,
                excludeId = if (excludeCurrent) failingProfile?.id else null,
                maxCandidates = 12,
                concurrency = 12
            ) { res ->
                repo.updateProfilePing(
                    profileId = res.profileId,
                    realPingMs = res.realDelayMs,
                    tcpPingMs = res.tcpPingMs,
                    jitterMs = res.jitterMs,
                    qualityScore = res.qualityScore,
                    detectedFragmentPreset = res.winningFragmentPreset
                )
            }

            if (isDisconnecting.get()) return
            if (winner != null) {
                val freshProfile = repo.getExclusiveProfiles().firstOrNull { it.id == winner.profile.id } ?: winner.profile
                val frag = runCatching {
                    if (winner.pingResult.winningFragmentPreset.isNotBlank()) {
                        DpiBypassMode.valueOf(winner.pingResult.winningFragmentPreset)
                    } else null
                }.getOrNull()

                repo.log(
                    "Switcher",
                    "Selected fastest exclusive node: ${freshProfile.name} (${winner.pingResult.realDelayMs}ms)"
                )
                startVpnSession(freshProfile, isSwitch = true, fragmentOverride = frag)
            } else {
                repo.log("Switcher", "No reachable exclusive config found", isError = true)
                if (coreController?.getIsRunning() != true) {
                    VpnStateHolder.resetDisconnected(str(R.string.vpn_err_no_healthy))
                    VSkyTileService.requestUpdate(this)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    VpnStateHolder.update { it.copy(status = VpnConnectionState.CONNECTED) }
                    VSkyTileService.requestUpdate(this)
                }
            }
        } finally {
            isSwitching.set(false)
        }
    }

    private fun stopVpnSession() {
        isDisconnecting.set(true)
        connectJob?.cancel()
        switchJob?.cancel()
        freeConnectJob?.cancel()
        standbyJob?.cancel()
        connectJob = null
        switchJob = null
        freeConnectJob = null
        unregisterNetworkMonitor()
        stopCoreAndTun()
        VpnStateHolder.resetDisconnected(null)
        VSkyTileService.requestUpdate(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopCoreAndTun() {
        statsJob?.cancel()
        healthJob?.cancel()
        standbyJob?.cancel()
        statsJob = null
        healthJob = null
        standbyJob = null

        runCatching {
            if (coreController?.getIsRunning() == true) {
                coreController?.stopLoop()
            }
        }
        if (activeControllerRef === coreController) {
            activeControllerRef = null
        }
        coreController = null

        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(title: String, upBps: Long, downBps: Long): Notification {
        val speedText = "↓ ${formatSpeed(downBps)}   ↑ ${formatSpeed(upBps)}"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_key)
            .setContentTitle(title)
            .setContentText(speedText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPendingIntent)
            .addAction(0, str(R.string.notif_action_switch), switchPendingIntent)
            .addAction(0, str(R.string.notif_action_disconnect), disconnectPendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                str(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = str(R.string.notif_channel_desc)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        @Volatile
        private var activeControllerRef: CoreController? = null

        suspend fun measureActiveTunnelDelay(url: String): Long? = withTimeoutOrNull(4_500L) {
            val ctrl = activeControllerRef ?: return@withTimeoutOrNull null
            if (!ctrl.getIsRunning()) return@withTimeoutOrNull null
            runCatching { ctrl.measureDelay(url) }.getOrNull()
        }

        const val ACTION_CONNECT = "com.devqissy.vsky.ACTION_CONNECT"
        const val ACTION_CONNECT_FREE = "com.devqissy.vsky.ACTION_CONNECT_FREE"
        const val ACTION_DISCONNECT = "com.devqissy.vsky.ACTION_DISCONNECT"
        const val ACTION_SWITCH_FASTEST = "com.devqissy.vsky.ACTION_SWITCH_FASTEST"
        const val ACTION_RELOAD_ACTIVE = "com.devqissy.vsky.ACTION_RELOAD_ACTIVE"
        const val EXTRA_PROFILE_ID = "extra_profile_id"
        private const val CHANNEL_ID = "vsky_vpn_channel"
        private const val NOTIFICATION_ID = 1042

        fun connect(context: Context, profileId: String) {
            val intent = Intent(context, VSkyVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_PROFILE_ID, profileId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun connectFree(context: Context) {
            val intent = Intent(context, VSkyVpnService::class.java).apply {
                action = ACTION_CONNECT_FREE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun disconnect(context: Context) {
            val intent = Intent(context, VSkyVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            context.startService(intent)
        }

        fun switchFastest(context: Context) {
            val intent = Intent(context, VSkyVpnService::class.java).apply {
                action = ACTION_SWITCH_FASTEST
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun reloadActive(context: Context) {
            val intent = Intent(context, VSkyVpnService::class.java).apply {
                action = ACTION_RELOAD_ACTIVE
            }
            context.startService(intent)
        }

        fun formatSpeed(bytesPerSec: Long): String = when {
            bytesPerSec < 1024 -> "$bytesPerSec B/s"
            bytesPerSec < 1024 * 1024 -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0)
            else -> String.format(Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0))
        }

        fun formatBytes(bytes: Long): String = when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
