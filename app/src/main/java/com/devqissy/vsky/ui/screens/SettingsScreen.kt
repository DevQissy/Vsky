package com.devqissy.vsky.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devqissy.vsky.R
import com.devqissy.vsky.core.cdn.CleanIpResult
import com.devqissy.vsky.model.AppLanguage
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.DpiBypassMode
import com.devqissy.vsky.model.SplitTunnelMode
import com.devqissy.vsky.ui.components.GlassCard
import com.devqissy.vsky.ui.components.GlassMenuButton
import com.devqissy.vsky.ui.components.GlassSurface
import com.devqissy.vsky.ui.theme.LunarWhite
import com.devqissy.vsky.ui.theme.SkyPrimary
import com.devqissy.vsky.ui.theme.SkyTextSecondary
import com.devqissy.vsky.ui.theme.SunsetAccent
import com.devqissy.vsky.util.HotspotHelper
import com.devqissy.vsky.util.LocaleHelper

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    cleanIpResults: List<CleanIpResult>,
    isScanningCleanIps: Boolean,
    cleanIpProgress: Pair<Int, Int>,
    onOpenDrawer: () -> Unit,
    onScanCleanIps: () -> Unit,
    onSelectCleanIp: (String) -> Unit,
    onChangeLanguage: (AppLanguage) -> Unit,
    onToggleHotspotSharing: (Boolean) -> Unit,
    onHotspotAddressCopied: () -> Unit,
    onOpenAppPicker: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val langCode = LocalConfiguration.current.locales[0]?.language
    val compactSpacing = LocaleHelper.usesCompactLetterSpacing(langCode)

    var pingUrlInput by remember(settings.realPingUrl) { mutableStateOf(settings.realPingUrl) }
    var fragLenInput by remember(settings.fragmentLength) { mutableStateOf(settings.fragmentLength) }
    var fragIntInput by remember(settings.fragmentInterval) { mutableStateOf(settings.fragmentInterval) }
    var customCleanIp by remember(settings.preferredCleanIp) { mutableStateOf(settings.preferredCleanIp) }
    var hotspotInfo by remember(settings.hotspotShareEnabled) { mutableStateOf(HotspotHelper.detectHotspotInfo()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassMenuButton(onClick = onOpenDrawer)
            Text(
                text = stringResource(R.string.header_settings),
                fontFamily = LocaleHelper.uiLabelFont(langCode),
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = if (compactSpacing) 0.sp else 1.sp,
                color = Color.White
            )
        }

        // App Language Switcher (English default / Persian second language)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = SkyPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_language_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = SkyPrimary
                    )
                }
                Text(
                    text = stringResource(R.string.settings_language_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = SkyTextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = settings.appLanguage == lang,
                            onClick = { onChangeLanguage(lang) },
                            label = {
                                Text(
                                    text = stringResource(lang.labelRes),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        )
                    }
                }
            }
        }

        // Hotspot VPN Sharing (disabled by default)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = SunsetAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_hotspot_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = SunsetAccent
                    )
                }

                SettingToggle(
                    title = stringResource(R.string.settings_hotspot_toggle_title),
                    subtitle = stringResource(R.string.settings_hotspot_toggle_sub),
                    checked = settings.hotspotShareEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            hotspotInfo = HotspotHelper.detectHotspotInfo()
                        }
                        onToggleHotspotSharing(enabled)
                    }
                )

                if (settings.hotspotShareEnabled) {
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        tint = SkyPrimary
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.settings_hotspot_http_format,
                                            hotspotInfo.ip,
                                            settings.hotspotHttpPort
                                        ),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = LunarWhite
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.settings_hotspot_socks_format,
                                            hotspotInfo.ip,
                                            settings.hotspotSocksPort
                                        ),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = SkyPrimary
                                    )
                                }
                                IconButton(
                                    onClick = { hotspotInfo = HotspotHelper.detectHotspotInfo() },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.cd_refresh),
                                        tint = LunarWhite,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString("${hotspotInfo.ip}:${settings.hotspotHttpPort}"))
                                        onHotspotAddressCopied()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = stringResource(R.string.cd_copy),
                                        tint = SkyPrimary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.settings_hotspot_guide),
                                style = MaterialTheme.typography.labelSmall,
                                color = SkyTextSecondary
                            )
                        }
                    }
                }
            }
        }

        // High-Speed & Restricted Network Engine
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.settings_network_engine_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = SkyPrimary
                )

                SettingToggle(
                    title = stringResource(R.string.settings_speed_opt_title),
                    subtitle = stringResource(R.string.settings_speed_opt_sub),
                    checked = settings.networkOptimizeEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(networkOptimizeEnabled = v) } }
                )

                SettingToggle(
                    title = stringResource(R.string.settings_quic_title),
                    subtitle = stringResource(R.string.settings_quic_sub),
                    checked = settings.blockQuicUdp443,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(blockQuicUdp443 = v) } }
                )

                SettingToggle(
                    title = stringResource(R.string.settings_udp_noise_title),
                    subtitle = stringResource(R.string.settings_udp_noise_sub),
                    checked = settings.udpNoiseEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(udpNoiseEnabled = v) } }
                )

                SettingToggle(
                    title = stringResource(R.string.settings_network_failover_title),
                    subtitle = stringResource(R.string.settings_network_failover_sub),
                    checked = settings.autoNetworkSwitchFailover,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autoNetworkSwitchFailover = v) } }
                )

                SettingToggle(
                    title = stringResource(R.string.settings_double_ping_title),
                    subtitle = stringResource(R.string.settings_double_ping_sub),
                    checked = settings.doubleSamplePing,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(doubleSamplePing = v) } }
                )

                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.settings_fragment_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = SkyTextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DpiBypassMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.dpiBypassMode == mode,
                            onClick = {
                                onUpdateSettings {
                                    it.copy(
                                        dpiBypassMode = mode,
                                        fragmentEnabled = mode != DpiBypassMode.OFF && mode != DpiBypassMode.AUTO
                                    )
                                }
                            },
                            label = { Text(stringResource(mode.labelRes), fontSize = 11.sp) }
                        )
                    }
                }

                if (settings.dpiBypassMode == DpiBypassMode.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = fragLenInput,
                            onValueChange = {
                                fragLenInput = it
                                onUpdateSettings { s -> s.copy(fragmentLength = it) }
                            },
                            label = { Text(stringResource(R.string.settings_fragment_length)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = fragIntInput,
                            onValueChange = {
                                fragIntInput = it
                                onUpdateSettings { s -> s.copy(fragmentInterval = it) }
                            },
                            label = { Text(stringResource(R.string.settings_fragment_interval)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.settings_mtu_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = SkyTextSecondary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        1280 to R.string.settings_mtu_1280,
                        1400 to R.string.settings_mtu_1400,
                        1500 to R.string.settings_mtu_1500
                    ).forEach { (mtuVal, labelRes) ->
                        FilterChip(
                            selected = settings.tunMtu == mtuVal,
                            onClick = { onUpdateSettings { it.copy(tunMtu = mtuVal) } },
                            label = { Text(stringResource(labelRes), fontSize = 12.sp) }
                        )
                    }
                }

                SettingToggle(
                    title = stringResource(R.string.settings_mux_title),
                    subtitle = stringResource(R.string.settings_mux_sub),
                    checked = settings.muxEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(muxEnabled = v) } }
                )

                SettingToggle(
                    title = stringResource(R.string.settings_allow_insecure_title),
                    subtitle = stringResource(R.string.settings_allow_insecure_sub),
                    checked = settings.allowInsecureGlobal,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(allowInsecureGlobal = v) } }
                )
            }
        }

        // Cloudflare Clean IP Scanner
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.settings_cdn_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = SunsetAccent
                )

                SettingToggle(
                    title = stringResource(R.string.settings_cdn_toggle_title),
                    subtitle = stringResource(R.string.settings_cdn_toggle_sub),
                    checked = settings.useCleanIpForCdn,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(useCleanIpForCdn = v) } }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customCleanIp,
                        onValueChange = { customCleanIp = it },
                        label = { Text(stringResource(R.string.settings_cdn_active_ip)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onSelectCleanIp(customCleanIp) },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                }

                Button(
                    onClick = onScanCleanIps,
                    enabled = !isScanningCleanIps,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SkyPrimary)
                ) {
                    if (isScanningCleanIps) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (isScanningCleanIps) {
                            stringResource(R.string.settings_cdn_scanning, cleanIpProgress.first, cleanIpProgress.second)
                        } else {
                            stringResource(R.string.settings_cdn_scan_btn)
                        },
                        fontWeight = FontWeight.Bold
                    )
                }

                if (isScanningCleanIps && cleanIpProgress.second > 0) {
                    LinearProgressIndicator(
                        progress = { cleanIpProgress.first.toFloat() / cleanIpProgress.second.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                        color = SunsetAccent
                    )
                }

                if (cleanIpResults.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        cleanIpResults.forEach { res ->
                            FilterChip(
                                selected = settings.preferredCleanIp == res.ip,
                                onClick = {
                                    customCleanIp = res.ip
                                    onSelectCleanIp(res.ip)
                                },
                                label = {
                                    Text(
                                        "${res.ip} (${stringResource(R.string.ping_ms_format, res.latencyMs)})",
                                        fontSize = 11.sp
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // Routing & Split Tunneling
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.settings_routing_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                SettingToggle(
                    title = stringResource(R.string.settings_bypass_lan_title),
                    subtitle = stringResource(R.string.settings_bypass_lan_sub),
                    checked = settings.bypassLan,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(bypassLan = v) } }
                )
                SettingToggle(
                    title = stringResource(R.string.settings_bypass_domestic_title),
                    subtitle = stringResource(R.string.settings_bypass_domestic_sub),
                    checked = settings.bypassDomestic,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(bypassDomestic = v) } }
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SplitTunnelMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.splitTunnelMode == mode,
                            onClick = { onUpdateSettings { it.copy(splitTunnelMode = mode) } },
                            label = { Text(stringResource(mode.labelRes), fontSize = 12.sp) }
                        )
                    }
                }

                if (settings.splitTunnelMode != SplitTunnelMode.ALL_APPS) {
                    OutlinedButton(
                        onClick = onOpenAppPicker,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_select_apps, settings.selectedPackages.size))
                    }
                }
            }
        }

        // Real Ping URL setting
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.settings_ping_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = pingUrlInput,
                    onValueChange = {
                        pingUrlInput = it
                        if (it.startsWith("http")) {
                            onUpdateSettings { s -> s.copy(realPingUrl = it.trim()) }
                        }
                    },
                    label = { Text(stringResource(R.string.settings_ping_url_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SettingToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SkyTextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
