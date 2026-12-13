package com.devqissy.vsky.data

import android.content.Context
import com.devqissy.vsky.model.AppLanguage
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.ConnectionMode
import com.devqissy.vsky.model.DnsMode
import com.devqissy.vsky.model.DpiBypassMode
import com.devqissy.vsky.model.SplitTunnelMode
import com.devqissy.vsky.model.Subscription
import com.devqissy.vsky.model.VpnProfile
import com.devqissy.vsky.util.LocaleHelper
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LogEntry(
    val timestamp: String,
    val tag: String,
    val message: String,
    val isError: Boolean = false
)

class VSkyRepository(context: Context) {
    private val appContext = context.applicationContext
    private val gson = Gson()
    private val dir = context.filesDir
    private val profilesFile = File(dir, "vsky_profiles.json")
    private val subsFile = File(dir, "vsky_subs.json")
    private val settingsFile = File(dir, "vsky_settings.json")
    private val prefs = context.getSharedPreferences("vsky_prefs", Context.MODE_PRIVATE)
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _profiles = MutableStateFlow(loadProfiles())
    val profiles: StateFlow<List<VpnProfile>> = _profiles.asStateFlow()

    private val _subscriptions = MutableStateFlow(loadSubscriptions())
    val subscriptions: StateFlow<List<Subscription>> = _subscriptions.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _selectedProfileId = MutableStateFlow(prefs.getString("selected_profile_id", null))
    val selectedProfileId: StateFlow<String?> = _selectedProfileId.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    fun log(tag: String, message: String, isError: Boolean = false) {
        val entry = LogEntry(
            timestamp = timeFmt.format(Date()),
            tag = tag,
            message = message,
            isError = isError
        )
        _logs.update { current ->
            (current + entry).takeLast(300)
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun selectProfile(id: String?) {
        _selectedProfileId.value = id
        prefs.edit().putString("selected_profile_id", id).apply()
    }

    fun isIspNoticeHidden(): Boolean = prefs.getBoolean("hide_isp_notice", false)

    fun setIspNoticeHidden(hidden: Boolean) {
        prefs.edit().putBoolean("hide_isp_notice", hidden).apply()
    }

    fun getSelectedProfile(): VpnProfile? {
        val id = _selectedProfileId.value
        val list = _profiles.value
        return list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }

    fun getExclusiveProfiles(): List<VpnProfile> =
        _profiles.value.filterNot { it.isFreePool }

    fun getSelectedExclusiveProfile(): VpnProfile? {
        val list = getExclusiveProfiles()
        val id = _selectedProfileId.value
        return list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }

    fun addProfiles(newProfiles: List<VpnProfile>, deduplicate: Boolean = true): Int {
        if (newProfiles.isEmpty()) return 0
        var addedCount = 0
        _profiles.update { current ->
            val existingKeys = current.map { it.fingerprintKey() }.toMutableSet()
            val toAdd = mutableListOf<VpnProfile>()
            for (p in newProfiles) {
                val key = p.fingerprintKey()
                if (!deduplicate || key !in existingKeys) {
                    existingKeys.add(key)
                    toAdd.add(p)
                }
            }
            addedCount = toAdd.size
            val updated = current + toAdd
            saveProfiles(updated)
            updated
        }
        if (_selectedProfileId.value == null && _profiles.value.isNotEmpty()) {
            selectProfile(_profiles.value.first().id)
        }
        return addedCount
    }

    fun replaceSubscriptionProfiles(subscriptionId: String, newProfiles: List<VpnProfile>) {
        _profiles.update { current ->
            val kept = current.filter { it.subscriptionId != subscriptionId }
            val updated = kept + newProfiles
            saveProfiles(updated)
            updated
        }
        if (_selectedProfileId.value == null && _profiles.value.isNotEmpty()) {
            selectProfile(_profiles.value.first().id)
        }
    }

    fun upsertVerifiedFreeProfile(profile: VpnProfile) {
        val fpKey = profile.fingerprintKey()
        _profiles.update { current ->
            val existingIdx = current.indexOfFirst { it.isFreePool && it.fingerprintKey() == fpKey }
            val updated = if (existingIdx >= 0) {
                current.mapIndexed { idx, old ->
                    if (idx == existingIdx) profile.copy(id = old.id) else old
                }
            } else {
                current + profile
            }
            saveProfiles(updated)
            updated
        }
        if (_selectedProfileId.value == null) {
            selectProfile(profile.id)
        }
    }

    fun pruneFreePoolExcept(validIds: Set<String>, keepConnectedId: String? = null) {
        _profiles.update { current ->
            val updated = current.filter { p ->
                !p.isFreePool || p.id in validIds || (keepConnectedId != null && p.id == keepConnectedId)
            }
            saveProfiles(updated)
            updated
        }
    }

    fun upsertProfile(profile: VpnProfile) {
        _profiles.update { current ->
            val exists = current.any { it.id == profile.id }
            val updated = if (exists) {
                current.map { if (it.id == profile.id) profile else it }
            } else {
                current + profile
            }
            saveProfiles(updated)
            updated
        }
        if (_selectedProfileId.value == null) {
            selectProfile(profile.id)
        }
    }

    fun deleteProfile(id: String) {
        _profiles.update { current ->
            val updated = current.filterNot { it.id == id }
            saveProfiles(updated)
            updated
        }
        if (_selectedProfileId.value == id) {
            selectProfile(_profiles.value.firstOrNull()?.id)
        }
    }

    fun deleteDeadProfiles(): Int {
        var removed = 0
        _profiles.update { current ->
            val kept = current.filterNot { it.pingMs == VpnProfile.PING_FAILED }
            removed = current.size - kept.size
            saveProfiles(kept)
            kept
        }
        return removed
    }

    fun deduplicateProfiles(): Int {
        var removed = 0
        _profiles.update { current ->
            val seen = HashSet<String>()
            val kept = current.filter { seen.add(it.fingerprintKey()) }
            removed = current.size - kept.size
            saveProfiles(kept)
            kept
        }
        return removed
    }

    fun updateProfilePing(
        profileId: String,
        realPingMs: Long,
        tcpPingMs: Long = VpnProfile.PING_UNTESTED,
        jitterMs: Long = VpnProfile.PING_UNTESTED,
        qualityScore: Int = -1,
        detectedFragmentPreset: String = ""
    ) {
        _profiles.update { current ->
            val updated = current.map { p ->
                if (p.id == profileId) {
                    p.copy(
                        pingMs = realPingMs,
                        tcpPingMs = if (tcpPingMs != VpnProfile.PING_UNTESTED) tcpPingMs else p.tcpPingMs,
                        jitterMs = if (jitterMs != VpnProfile.PING_UNTESTED) jitterMs else p.jitterMs,
                        qualityScore = if (qualityScore >= 0) qualityScore else p.qualityScore,
                        detectedFragmentPreset = if (detectedFragmentPreset.isNotBlank()) detectedFragmentPreset else p.detectedFragmentPreset,
                        failCount = if (realPingMs >= 0L) 0 else p.failCount,
                        cooldownUntilMs = if (realPingMs >= 0L) 0L else p.cooldownUntilMs,
                        lastTestedAt = System.currentTimeMillis()
                    )
                } else p
            }
            saveProfiles(updated)
            updated
        }
    }

    fun recordProfileFailure(profileId: String, cooldownDurationMs: Long) {
        val now = System.currentTimeMillis()
        _profiles.update { current ->
            val updated = current.map { p ->
                if (p.id == profileId) {
                    p.copy(
                        failCount = p.failCount + 1,
                        cooldownUntilMs = now + cooldownDurationMs,
                        qualityScore = (p.qualityScore - 20).coerceAtLeast(0)
                    )
                } else p
            }
            saveProfiles(updated)
            updated
        }
    }

    fun clearProfileCooldown(profileId: String) {
        _profiles.update { current ->
            val updated = current.map { p ->
                if (p.id == profileId) p.copy(failCount = 0, cooldownUntilMs = 0L) else p
            }
            saveProfiles(updated)
            updated
        }
    }

    fun markAllTesting() {
        _profiles.update { current ->
            current.map { it.copy(pingMs = VpnProfile.PING_TESTING) }
        }
    }

    fun clearStuckTestingStates() {
        _profiles.update { current ->
            current.map { p ->
                if (p.pingMs == VpnProfile.PING_TESTING) p.copy(pingMs = VpnProfile.PING_UNTESTED) else p
            }
        }
    }

    fun upsertSubscription(sub: Subscription) {
        _subscriptions.update { current ->
            val exists = current.any { it.id == sub.id }
            val updated = if (exists) {
                current.map { if (it.id == sub.id) sub else it }
            } else {
                current + sub
            }
            saveSubscriptions(updated)
            updated
        }
    }

    fun deleteSubscription(subId: String, deleteItsProfiles: Boolean = true) {
        _subscriptions.update { current ->
            val updated = current.filterNot { it.id == subId }
            saveSubscriptions(updated)
            updated
        }
        if (deleteItsProfiles) {
            _profiles.update { current ->
                val updated = current.filterNot { it.subscriptionId == subId }
                saveProfiles(updated)
                updated
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _settings.update { current ->
            val updated = transform(current)
            saveSettings(updated)
            updated
        }
    }

    private fun loadProfiles(): List<VpnProfile> = runCatching {
        if (!profilesFile.exists()) return emptyList()
        val type = object : TypeToken<List<VpnProfile>>() {}.type
        (gson.fromJson<List<VpnProfile>>(profilesFile.readText(), type) ?: emptyList())
            .filterNot { it.isFreePool }
    }.getOrDefault(emptyList())

    private fun saveProfiles(list: List<VpnProfile>) {
        runCatching { profilesFile.writeText(gson.toJson(list)) }
    }

    private fun loadSubscriptions(): List<Subscription> = runCatching {
        if (!subsFile.exists()) return emptyList()
        val type = object : TypeToken<List<Subscription>>() {}.type
        gson.fromJson<List<Subscription>>(subsFile.readText(), type) ?: emptyList()
    }.getOrDefault(emptyList())

    private fun saveSubscriptions(list: List<Subscription>) {
        runCatching { subsFile.writeText(gson.toJson(list)) }
    }

    @Suppress("USELESS_ELVIS")
    private fun loadSettings(): AppSettings = runCatching {
        val savedLang = LocaleHelper.getSavedLanguage(appContext)
        if (!settingsFile.exists()) return AppSettings(appLanguage = savedLang)
        val parsed = gson.fromJson(settingsFile.readText(), AppSettings::class.java)
            ?: return AppSettings(appLanguage = savedLang)
        // Guard against null enum fields created by Gson when loading older JSON schemas
        parsed.copy(
            appLanguage = savedLang,
            dnsMode = parsed.dnsMode ?: DnsMode.DOH,
            dpiBypassMode = parsed.dpiBypassMode ?: DpiBypassMode.AUTO,
            splitTunnelMode = parsed.splitTunnelMode ?: SplitTunnelMode.BYPASS_SELECTED,
            connectionMode = parsed.connectionMode ?: ConnectionMode.EXCLUSIVE,
            selectedPackages = parsed.selectedPackages ?: emptySet(),
            hotspotHttpPort = parsed.hotspotHttpPort.takeIf { it in 1024..65535 } ?: 10809,
            hotspotSocksPort = parsed.hotspotSocksPort.takeIf { it in 1024..65535 } ?: 10808
        )
    }.getOrDefault(AppSettings(appLanguage = LocaleHelper.getSavedLanguage(appContext)))

    private fun saveSettings(settings: AppSettings) {
        runCatching { settingsFile.writeText(gson.toJson(settings)) }
    }
}
