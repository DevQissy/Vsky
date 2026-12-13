package com.devqissy.vsky.ui

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.devqissy.vsky.R
import com.devqissy.vsky.VSkyApp
import com.devqissy.vsky.core.cdn.CleanIpResult
import com.devqissy.vsky.core.cdn.CleanIpScanner
import com.devqissy.vsky.core.dns.DnsAuditReport
import com.devqissy.vsky.core.dns.PoisonedDnsDetector
import com.devqissy.vsky.core.free.FreeConfigPoolManager
import com.devqissy.vsky.core.ping.RealPingEngine
import com.devqissy.vsky.core.protocol.ConfigParser
import com.devqissy.vsky.core.subscription.SubscriptionManager
import com.devqissy.vsky.core.switcher.SmartConfigEngine
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.ConnectionMode
import com.devqissy.vsky.model.Subscription
import com.devqissy.vsky.model.VpnProfile
import com.devqissy.vsky.service.VSkyVpnService
import com.devqissy.vsky.service.VpnConnectionState
import com.devqissy.vsky.service.VpnStateHolder
import com.devqissy.vsky.util.LocaleHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class QuickPingUiState(
    val isTesting: Boolean = false,
    val displayText: String? = null,
    val pingMs: Long = VpnProfile.PING_UNTESTED
)

class VSkyViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = VSkyApp.instance.repository

    val profiles = repo.profiles
    val subscriptions = repo.subscriptions
    val settings = repo.settings
    val selectedProfileId = repo.selectedProfileId
    val logs = repo.logs
    val vpnState = VpnStateHolder.state

    private val _dnsReport = MutableStateFlow<DnsAuditReport?>(null)
    val dnsReport: StateFlow<DnsAuditReport?> = _dnsReport.asStateFlow()

    private val _isScanningDns = MutableStateFlow(false)
    val isScanningDns: StateFlow<Boolean> = _isScanningDns.asStateFlow()

    private val _isBatchPinging = MutableStateFlow(false)
    val isBatchPinging: StateFlow<Boolean> = _isBatchPinging.asStateFlow()

    private val _pingProgress = MutableStateFlow(0 to 0)
    val pingProgress: StateFlow<Pair<Int, Int>> = _pingProgress.asStateFlow()

    private val _isUpdatingSub = MutableStateFlow(false)
    val isUpdatingSub: StateFlow<Boolean> = _isUpdatingSub.asStateFlow()

    private val _cleanIpResults = MutableStateFlow<List<CleanIpResult>>(emptyList())
    val cleanIpResults: StateFlow<List<CleanIpResult>> = _cleanIpResults.asStateFlow()

    private val _isScanningCleanIps = MutableStateFlow(false)
    val isScanningCleanIps: StateFlow<Boolean> = _isScanningCleanIps.asStateFlow()

    private val _cleanIpProgress = MutableStateFlow(0 to 0)
    val cleanIpProgress: StateFlow<Pair<Int, Int>> = _cleanIpProgress.asStateFlow()

    private val _quickPingState = MutableStateFlow(QuickPingUiState())
    val quickPingState: StateFlow<QuickPingUiState> = _quickPingState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _showIspNotice = MutableStateFlow(!repo.isIspNoticeHidden())
    val showIspNotice: StateFlow<Boolean> = _showIspNotice.asStateFlow()

    private var batchPingJob: Job? = null
    private var quickPingJob: Job? = null

    fun consumeMessage() {
        _message.value = null
    }

    fun dismissIspNotice(dontShowAgain: Boolean) {
        if (dontShowAgain) {
            repo.setIspNoticeHidden(true)
        }
        _showIspNotice.value = false
    }

    private fun str(@StringRes id: Int, vararg args: Any): String {
        val localized = LocaleHelper.applyLocale(getApplication())
        return if (args.isEmpty()) localized.getString(id) else localized.getString(id, *args)
    }

    private fun postMessage(msg: String) {
        _message.value = msg
    }

    private fun postMessage(@StringRes id: Int, vararg args: Any) {
        _message.value = str(id, *args)
    }

    fun selectProfile(id: String) {
        repo.selectProfile(id)
    }

    fun toggleConnectionMode(context: Context) {
        val currentMode = settings.value.connectionMode
        val nextMode = if (currentMode == ConnectionMode.EXCLUSIVE) ConnectionMode.FREE else ConnectionMode.EXCLUSIVE
        repo.updateSettings { it.copy(connectionMode = nextMode) }
        repo.log("Mode", "Connection mode switched to ${nextMode.name}")

        // Do not auto-connect on mode switch; if a tunnel from the previous mode is active, disconnect cleanly
        val currentStatus = vpnState.value.status
        if (currentStatus == VpnConnectionState.CONNECTED ||
            currentStatus == VpnConnectionState.CONNECTING ||
            currentStatus == VpnConnectionState.SWITCHING
        ) {
            VSkyVpnService.disconnect(context)
        }
    }

    fun importFromText(rawText: String) {
        val parsed = ConfigParser.parseBatch(rawText)
        if (parsed.isEmpty()) {
            postMessage(R.string.msg_no_valid_config)
            return
        }
        val added = repo.addProfiles(parsed, deduplicate = true)
        repo.log("Import", "Imported $added new configs (parsed ${parsed.size})")
        postMessage(R.string.msg_configs_added, added)
    }

    fun deleteProfile(id: String) {
        repo.deleteProfile(id)
    }

    fun testAndRemoveInvalidProfiles() {
        if (_isBatchPinging.value) {
            batchPingJob?.cancel()
            repo.clearStuckTestingStates()
            _isBatchPinging.value = false
            return
        }
        val list = repo.getExclusiveProfiles()
        if (list.isEmpty()) {
            postMessage(R.string.msg_no_configs_to_check)
            return
        }

        batchPingJob = viewModelScope.launch {
            _isBatchPinging.value = true
            _pingProgress.value = 0 to list.size
            repo.markAllTesting()
            repo.log("Configs", "Testing and pruning invalid configs (${list.size} total)...")

            try {
                val results = RealPingEngine.measureBatch(
                    profiles = list,
                    settings = settings.value,
                    concurrency = 14
                ) { res, done, total ->
                    repo.updateProfilePing(
                        profileId = res.profileId,
                        realPingMs = res.realDelayMs,
                        tcpPingMs = res.tcpPingMs,
                        jitterMs = res.jitterMs,
                        qualityScore = res.qualityScore,
                        detectedFragmentPreset = res.winningFragmentPreset
                    )
                    _pingProgress.value = done to total
                }

                val removedDead = repo.deleteDeadProfiles()
                val removedDup = repo.deduplicateProfiles()
                val totalRemoved = removedDead + removedDup
                val alive = results.count { it.realDelayMs >= 0L }

                val best = results.filter { it.realDelayMs >= 0L }.minByOrNull { it.realDelayMs }
                if (best != null) {
                    repo.selectProfile(best.profileId)
                }

                repo.log("Configs", "Cleanup finished: removed $totalRemoved invalid, kept $alive alive")
                if (totalRemoved > 0) {
                    postMessage(R.string.msg_invalid_removed, totalRemoved, alive)
                } else {
                    postMessage(R.string.msg_all_configs_valid, alive)
                }
            } finally {
                repo.clearStuckTestingStates()
                _isBatchPinging.value = false
            }
        }
    }

    fun deleteDeadProfiles() {
        val count = repo.deleteDeadProfiles()
        repo.log("Configs", "Removed $count dead configs")
        if (count > 0) postMessage(R.string.msg_dead_removed, count) else postMessage(R.string.msg_no_dead_configs)
    }

    fun deduplicateProfiles() {
        val count = repo.deduplicateProfiles()
        if (count > 0) postMessage(R.string.msg_dup_removed, count) else postMessage(R.string.msg_no_dup_configs)
    }

    fun addSubscription(name: String, url: String) {
        if (url.isBlank()) {
            postMessage(R.string.msg_enter_sub_url)
            return
        }
        val sub = Subscription(
            name = name.ifBlank { str(R.string.sub_default_name) },
            url = url.trim()
        )
        repo.upsertSubscription(sub)
        refreshSubscription(sub)
    }

    fun refreshSubscription(sub: Subscription) {
        if (_isUpdatingSub.value) return
        viewModelScope.launch {
            _isUpdatingSub.value = true
            repo.log("Sub", "Updating subscription: ${sub.name}")
            val result = SubscriptionManager.fetchSubscription(sub, settings.value)
            if (result.error == null) {
                repo.upsertSubscription(result.subscription)
                repo.replaceSubscriptionProfiles(sub.id, result.profiles)
                repo.log("Sub", "Fetched ${result.profiles.size} configs from ${sub.name}")
                postMessage(R.string.msg_sub_updated, result.profiles.size, sub.name)
            } else {
                repo.log("Sub", "Subscription error (${sub.name}): ${result.error}", isError = true)
                postMessage(R.string.msg_sub_error, result.error)
            }
            _isUpdatingSub.value = false
        }
    }

    fun refreshAllSubscriptions() {
        val subs = subscriptions.value
        if (subs.isEmpty()) {
            postMessage(R.string.msg_no_subs)
            return
        }
        viewModelScope.launch {
            _isUpdatingSub.value = true
            var totalImported = 0
            for (sub in subs) {
                val res = SubscriptionManager.fetchSubscription(sub, settings.value)
                if (res.error == null) {
                    repo.upsertSubscription(res.subscription)
                    repo.replaceSubscriptionProfiles(sub.id, res.profiles)
                    totalImported += res.profiles.size
                } else {
                    repo.log("Sub", "Subscription error (${sub.name}): ${res.error}", isError = true)
                }
            }
            _isUpdatingSub.value = false
            postMessage(R.string.msg_all_subs_updated, totalImported)
        }
    }

    fun deleteSubscription(subId: String) {
        repo.deleteSubscription(subId, deleteItsProfiles = true)
        postMessage(R.string.msg_sub_deleted)
    }

    fun pingSingle(profile: VpnProfile) {
        viewModelScope.launch {
            repo.updateProfilePing(profile.id, VpnProfile.PING_TESTING)
            val result = RealPingEngine.measureRealDelay(profile, settings.value, multiSample = false)
            repo.updateProfilePing(
                profileId = result.profileId,
                realPingMs = result.realDelayMs,
                tcpPingMs = result.tcpPingMs,
                jitterMs = result.jitterMs,
                qualityScore = result.qualityScore,
                detectedFragmentPreset = result.winningFragmentPreset
            )
            val txt = if (result.realDelayMs >= 0) "${result.realDelayMs}ms" else "failed"
            repo.log("Ping", "Real delay ${profile.name}: $txt")
        }
    }

    fun pingAllProfiles() {
        if (_isBatchPinging.value) {
            batchPingJob?.cancel()
            repo.clearStuckTestingStates()
            _isBatchPinging.value = false
            return
        }
        val list = repo.getExclusiveProfiles()
        if (list.isEmpty()) {
            postMessage(R.string.msg_no_configs_to_test)
            return
        }

        batchPingJob = viewModelScope.launch {
            _isBatchPinging.value = true
            _pingProgress.value = 0 to list.size
            repo.markAllTesting()
            repo.log("Ping", "Starting batch real ping for ${list.size} configs...")

            try {
                val results = RealPingEngine.measureBatch(
                    profiles = list,
                    settings = settings.value,
                    concurrency = 14
                ) { res, done, total ->
                    repo.updateProfilePing(
                        profileId = res.profileId,
                        realPingMs = res.realDelayMs,
                        tcpPingMs = res.tcpPingMs,
                        jitterMs = res.jitterMs,
                        qualityScore = res.qualityScore,
                        detectedFragmentPreset = res.winningFragmentPreset
                    )
                    _pingProgress.value = done to total
                }

                val alive = results.count { it.realDelayMs >= 0 }
                val best = results.filter { it.realDelayMs >= 0 }.minByOrNull { it.realDelayMs }
                if (best != null) {
                    repo.selectProfile(best.profileId)
                }
                repo.log("Ping", "Batch ping done: $alive/${list.size} alive")
                postMessage(R.string.msg_ping_done, alive)
            } finally {
                repo.clearStuckTestingStates()
                _isBatchPinging.value = false
            }
        }
    }

    fun scanCleanIps() {
        if (_isScanningCleanIps.value) return
        viewModelScope.launch {
            _isScanningCleanIps.value = true
            _cleanIpProgress.value = 0 to 28
            repo.log("CDN", "Scanning Cloudflare Clean IPs on current network...")
            val results = CleanIpScanner.scanCleanIps(sampleCount = 28, concurrency = 12) { done, total ->
                _cleanIpProgress.value = done to total
            }
            _cleanIpResults.value = results.take(10)
            val best = results.firstOrNull()
            if (best != null) {
                repo.updateSettings {
                    it.copy(
                        preferredCleanIp = best.ip,
                        useCleanIpForCdn = true
                    )
                }
                repo.log("CDN", "Found ${results.size} clean IPs — fastest: ${best.ip} (${best.latencyMs}ms)")
                postMessage(R.string.msg_clean_ip_selected, best.ip, best.latencyMs)
            } else {
                repo.log("CDN", "No reachable Cloudflare Clean IP found", isError = true)
                postMessage(R.string.msg_no_clean_ip)
            }
            _isScanningCleanIps.value = false
        }
    }

    fun selectCleanIp(ip: String) {
        repo.updateSettings { it.copy(preferredCleanIp = ip.trim(), useCleanIpForCdn = ip.isNotBlank()) }
        postMessage(R.string.msg_clean_ip_saved, ip)
    }

    fun runQuickRealPing() {
        if (_quickPingState.value.isTesting) return
        val currentSettings = settings.value
        val isConnected = vpnState.value.status == VpnConnectionState.CONNECTED

        if (!isConnected && currentSettings.connectionMode == ConnectionMode.EXCLUSIVE && repo.getSelectedExclusiveProfile() == null) {
            postMessage(R.string.msg_select_config_first)
            return
        }

        quickPingJob?.cancel()
        quickPingJob = viewModelScope.launch {
            _quickPingState.value = QuickPingUiState(isTesting = true, displayText = null)

            val measuredMs: Long = if (isConnected) {
                val activeMs = VSkyVpnService.measureActiveTunnelDelay(currentSettings.realPingUrl)
                if (activeMs != null && activeMs >= 0L) {
                    VpnStateHolder.update { it.copy(activeRealPingMs = activeMs) }
                    if (!vpnState.value.isFreeConnection) {
                        repo.getSelectedExclusiveProfile()?.let { sel ->
                            val score = RealPingEngine.computeQualityScore(sel, activeMs, 0L, 0)
                            repo.updateProfilePing(sel.id, activeMs, qualityScore = score)
                        }
                    }
                    activeMs
                } else {
                    VpnProfile.PING_FAILED
                }
            } else if (currentSettings.connectionMode == ConnectionMode.FREE) {
                val verified = FreeConfigPoolManager.findFirstWorkingFreeServer(
                    settings = currentSettings,
                    concurrency = 14,
                    onLog = { repo.log("Free", it) }
                )
                verified?.pingMs ?: VpnProfile.PING_FAILED
            } else {
                val sel = repo.getSelectedExclusiveProfile()
                if (sel != null) {
                    val res = RealPingEngine.measureRealDelay(sel, currentSettings, multiSample = false)
                    repo.updateProfilePing(
                        profileId = res.profileId,
                        realPingMs = res.realDelayMs,
                        tcpPingMs = res.tcpPingMs,
                        jitterMs = res.jitterMs,
                        qualityScore = res.qualityScore,
                        detectedFragmentPreset = res.winningFragmentPreset
                    )
                    res.realDelayMs
                } else {
                    VpnProfile.PING_FAILED
                }
            }

            val label = if (measuredMs >= 0L) str(R.string.ping_ms_format, measuredMs) else str(R.string.ping_err)
            val logLabel = if (measuredMs >= 0L) "${measuredMs}ms" else "ERR"
            repo.log("Ping", "Quick real ping: $logLabel", isError = measuredMs < 0L)

            _quickPingState.value = QuickPingUiState(
                isTesting = false,
                displayText = label,
                pingMs = measuredMs
            )

            delay(2800L)
            _quickPingState.value = QuickPingUiState(isTesting = false, displayText = null, pingMs = measuredMs)
        }
    }

    fun runDnsScan(context: Context) {
        if (_isScanningDns.value) return
        viewModelScope.launch {
            _isScanningDns.value = true
            val report = PoisonedDnsDetector.runFullAudit(context) { line ->
                repo.log("DNS", line)
            }
            _dnsReport.value = report
            _isScanningDns.value = false
            postMessage(report.overallStatus.labelRes)
        }
    }

    fun autoFixPoisonedDns() {
        val current = settings.value
        val fixed = PoisonedDnsDetector.applyAutoFix(current, _dnsReport.value)
        repo.updateSettings { fixed }
        repo.log("DNS", "Anti-poisoning Auto-Fix applied: DoH=${fixed.primaryDnsUrl} + FakeDNS + Bootstrap=${fixed.bootstrapDnsIp}")
        postMessage(R.string.msg_dns_autofix_applied)
    }

    fun toggleExclusiveAutoSwitch() {
        if (settings.value.connectionMode != ConnectionMode.EXCLUSIVE) return
        val next = !settings.value.autoSwitchEnabled
        repo.updateSettings { it.copy(autoSwitchEnabled = next) }
        repo.log("Switcher", "Exclusive auto-switch: ${if (next) "enabled" else "disabled"}")
        postMessage(if (next) R.string.msg_autoswitch_enabled else R.string.msg_autoswitch_disabled)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        repo.updateSettings(transform)
    }

    fun toggleHotspotSharing(context: Context, enabled: Boolean) {
        repo.updateSettings { it.copy(hotspotShareEnabled = enabled) }
        repo.log("Hotspot", "Hotspot VPN sharing ${if (enabled) "enabled" else "disabled"}")
        postMessage(if (enabled) R.string.msg_hotspot_enabled else R.string.msg_hotspot_disabled)
        if (vpnState.value.status == VpnConnectionState.CONNECTED) {
            VSkyVpnService.reloadActive(context)
        }
    }

    fun notifyHotspotCopied() {
        postMessage(R.string.msg_hotspot_copied)
    }

    fun clearLogs() {
        repo.clearLogs()
        postMessage(R.string.msg_logs_cleared)
    }

    fun notifyLogsCopied() {
        postMessage(R.string.msg_logs_copied)
    }

    fun connectForCurrentMode(context: Context, onNeedVpnPermission: () -> Unit) {
        val currentStatus = vpnState.value.status
        if (currentStatus == VpnConnectionState.CONNECTED ||
            currentStatus == VpnConnectionState.CONNECTING ||
            currentStatus == VpnConnectionState.SWITCHING
        ) {
            VSkyVpnService.disconnect(context)
            return
        }
        if (settings.value.connectionMode == ConnectionMode.EXCLUSIVE && repo.getSelectedExclusiveProfile() == null) {
            postMessage(R.string.msg_select_or_free)
            return
        }
        onNeedVpnPermission()
    }

    fun startVpnForCurrentMode(context: Context) {
        if (settings.value.connectionMode == ConnectionMode.FREE) {
            VSkyVpnService.connectFree(context)
        } else {
            val selected = repo.getSelectedExclusiveProfile() ?: return
            VSkyVpnService.connect(context, selected.id)
        }
    }

    fun switchFastest(context: Context, onNeedVpnPermission: () -> Unit) {
        val currentStatus = vpnState.value.status
        if (settings.value.connectionMode == ConnectionMode.FREE) {
            if (currentStatus == VpnConnectionState.CONNECTED) {
                VSkyVpnService.switchFastest(context)
            } else {
                onNeedVpnPermission()
            }
            return
        }

        val exclusive = repo.getExclusiveProfiles()
        if (exclusive.isEmpty()) {
            postMessage(R.string.msg_no_exclusive_configs)
            return
        }
        if (currentStatus == VpnConnectionState.CONNECTED) {
            VSkyVpnService.switchFastest(context)
        } else {
            viewModelScope.launch {
                _isBatchPinging.value = true
                repo.log("Switcher", "Selecting fastest exclusive config...")
                val winner = SmartConfigEngine.raceAndSelectBest(
                    profiles = exclusive,
                    settings = settings.value,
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
                _isBatchPinging.value = false
                if (winner != null) {
                    repo.selectProfile(winner.profile.id)
                    postMessage(R.string.msg_best_server, winner.profile.name, winner.pingResult.realDelayMs)
                    onNeedVpnPermission()
                } else {
                    postMessage(R.string.msg_no_healthy_config)
                }
            }
        }
    }
}
