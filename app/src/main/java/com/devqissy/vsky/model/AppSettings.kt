package com.devqissy.vsky.model

import androidx.annotation.StringRes
import com.devqissy.vsky.R

enum class AppLanguage(val code: String, @StringRes val labelRes: Int) {
    ENGLISH("en", R.string.language_english),
    PERSIAN("fa", R.string.language_persian),
    SPANISH("es", R.string.language_spanish),
    CHINESE_SIMPLIFIED("zh-CN", R.string.language_chinese),
    HINDI("hi", R.string.language_hindi),
    ARABIC("ar", R.string.language_arabic),
    RUSSIAN("ru", R.string.language_russian);

    companion object {
        fun fromCode(code: String?): AppLanguage {
            val normalized = code.orEmpty().trim().replace('_', '-').lowercase()
            if (normalized.isEmpty()) return ENGLISH
            return entries.firstOrNull { it.code.lowercase() == normalized }
                ?: when {
                    normalized.startsWith("fa") -> PERSIAN
                    normalized.startsWith("es") -> SPANISH
                    normalized.startsWith("zh") -> CHINESE_SIMPLIFIED
                    normalized.startsWith("hi") -> HINDI
                    normalized.startsWith("ar") -> ARABIC
                    normalized.startsWith("ru") -> RUSSIAN
                    else -> ENGLISH
                }
        }
    }
}

enum class DnsMode(@StringRes val labelRes: Int) {
    DOH(R.string.dns_mode_doh),
    DOT(R.string.dns_mode_dot),
    PLAIN_CLEAN(R.string.dns_mode_plain_clean),
    SYSTEM(R.string.dns_mode_system)
}

enum class SplitTunnelMode(@StringRes val labelRes: Int) {
    ALL_APPS(R.string.split_mode_all),
    BYPASS_SELECTED(R.string.split_mode_bypass),
    ONLY_SELECTED(R.string.split_mode_only)
}

enum class ConnectionMode(@StringRes val labelRes: Int) {
    EXCLUSIVE(R.string.mode_exclusive),
    FREE(R.string.mode_free)
}

enum class DpiBypassMode(
    @StringRes val labelRes: Int,
    val packets: String,
    val length: String,
    val interval: String
) {
    AUTO(R.string.dpi_mode_auto, "tlshello", "50-100", "10-20"),
    OFF(R.string.dpi_mode_off, "", "", ""),
    BALANCED(R.string.dpi_mode_balanced, "tlshello", "50-100", "10-20"),
    AGGRESSIVE(R.string.dpi_mode_aggressive, "tlshello", "10-20", "10-20"),
    EXTREME_SNI(R.string.dpi_mode_extreme, "1-3", "10-20", "5-10"),
    CUSTOM(R.string.dpi_mode_custom, "tlshello", "10-20", "10-20")
}

data class DnsPreset(
    val id: String,
    val name: String,
    val dohUrl: String,
    val dotHost: String,
    val bootstrapIp: String,
    @StringRes val descriptionRes: Int
)

object DnsPresets {
    val ALL = listOf(
        DnsPreset(
            id = "cloudflare",
            name = "Cloudflare (1.1.1.1)",
            dohUrl = "https://1.1.1.1/dns-query",
            dotHost = "tls://1.1.1.1",
            bootstrapIp = "1.1.1.1",
            descriptionRes = R.string.dns_preset_desc_cloudflare
        ),
        DnsPreset(
            id = "google",
            name = "Google (8.8.8.8)",
            dohUrl = "https://8.8.8.8/dns-query",
            dotHost = "tls://8.8.8.8",
            bootstrapIp = "8.8.8.8",
            descriptionRes = R.string.dns_preset_desc_google
        ),
        DnsPreset(
            id = "quad9",
            name = "Quad9 (9.9.9.9)",
            dohUrl = "https://9.9.9.9/dns-query",
            dotHost = "tls://9.9.9.9",
            bootstrapIp = "9.9.9.9",
            descriptionRes = R.string.dns_preset_desc_quad9
        ),
        DnsPreset(
            id = "adguard",
            name = "AdGuard DNS",
            dohUrl = "https://dns.adguard-dns.com/dns-query",
            dotHost = "tls://dns.adguard-dns.com",
            bootstrapIp = "94.140.14.14",
            descriptionRes = R.string.dns_preset_desc_adguard
        ),
        DnsPreset(
            id = "cloudflare_sec",
            name = "Cloudflare Security (1.1.1.2)",
            dohUrl = "https://1.1.1.2/dns-query",
            dotHost = "tls://1.1.1.2",
            bootstrapIp = "1.1.1.2",
            descriptionRes = R.string.dns_preset_desc_cloudflare_sec
        ),
        DnsPreset(
            id = "alidns",
            name = "AliDNS (223.5.5.5)",
            dohUrl = "https://223.5.5.5/dns-query",
            dotHost = "tls://223.5.5.5",
            bootstrapIp = "223.5.5.5",
            descriptionRes = R.string.dns_preset_desc_alidns
        )
    )
}

data class AppSettings(
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val dnsGuardEnabled: Boolean = true,
    val dnsMode: DnsMode = DnsMode.DOH,
    val primaryDnsUrl: String = "https://1.1.1.1/dns-query",
    val secondaryDnsUrl: String = "https://8.8.8.8/dns-query",
    val bootstrapDnsIp: String = "1.1.1.1",
    val fakeDnsEnabled: Boolean = true,
    val preResolveServerViaDoh: Boolean = true,
    val blockUdp53Leaks: Boolean = true,
    val preferIpv4: Boolean = true,
    val networkOptimizeEnabled: Boolean = true,
    val blockQuicUdp443: Boolean = true,
    val udpNoiseEnabled: Boolean = true,
    val dpiBypassMode: DpiBypassMode = DpiBypassMode.AUTO,
    val fragmentEnabled: Boolean = false,
    val fragmentPackets: String = "tlshello",
    val fragmentLength: String = "50-100",
    val fragmentInterval: String = "10-20",
    val tunMtu: Int = 1280,
    val useCleanIpForCdn: Boolean = false,
    val preferredCleanIp: String = "",
    val muxEnabled: Boolean = false,
    val muxConcurrency: Int = 8,
    val bypassLan: Boolean = true,
    val bypassDomestic: Boolean = true,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.BYPASS_SELECTED,
    val selectedPackages: Set<String> = emptySet(),
    val realPingUrl: String = "https://www.gstatic.com/generate_204",
    val autoSwitchEnabled: Boolean = true,
    val autoNetworkSwitchFailover: Boolean = true,
    val doubleSamplePing: Boolean = true,
    val autoSwitchThresholdMs: Long = 2200L,
    val healthCheckIntervalSec: Int = 35,
    val allowInsecureGlobal: Boolean = false,
    val hotspotShareEnabled: Boolean = false,
    val hotspotHttpPort: Int = 10809,
    val hotspotSocksPort: Int = 10808,
    val connectionMode: ConnectionMode = ConnectionMode.EXCLUSIVE
)
