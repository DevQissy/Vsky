package com.devqissy.vsky.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devqissy.vsky.R
import com.devqissy.vsky.core.dns.DnsAuditReport
import com.devqissy.vsky.core.dns.DnsHealthStatus
import com.devqissy.vsky.core.dns.DomainDnsCheck
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.DnsMode
import com.devqissy.vsky.model.DnsPresets
import com.devqissy.vsky.ui.components.GlassCard
import com.devqissy.vsky.ui.components.GlassMenuButton
import com.devqissy.vsky.ui.components.GlassSurface
import com.devqissy.vsky.ui.theme.SkyAmber
import com.devqissy.vsky.ui.theme.SkyGreen
import com.devqissy.vsky.ui.theme.SkyPrimary
import com.devqissy.vsky.ui.theme.SkyRed
import com.devqissy.vsky.ui.theme.SkyTextSecondary
import com.devqissy.vsky.ui.theme.SunsetAccent

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DnsGuardScreen(
    settings: AppSettings,
    report: DnsAuditReport?,
    isScanning: Boolean,
    onOpenDrawer: () -> Unit,
    onRunScan: () -> Unit,
    onAutoFix: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit
) {
    var customDoh by remember(settings.primaryDnsUrl) { mutableStateOf(settings.primaryDnsUrl) }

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
                text = stringResource(R.string.header_dns),
                fontFamily = FontFamily.Monospace,
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp,
                color = Color.White
            )
        }

        // Status Banner Card
        val status = report?.overallStatus ?: DnsHealthStatus.UNKNOWN
        val statusColor = when (status) {
            DnsHealthStatus.CLEAN -> SkyGreen
            DnsHealthStatus.POISONED -> SkyRed
            DnsHealthStatus.HIJACKED, DnsHealthStatus.BLOCKED -> SkyAmber
            DnsHealthStatus.UNKNOWN -> SkyPrimary
        }

        val summaryText = when {
            report == null -> stringResource(R.string.dns_summary_default)
            report.overallStatus == DnsHealthStatus.POISONED -> stringResource(R.string.dns_summary_poisoned, report.poisonedCount)
            report.overallStatus == DnsHealthStatus.HIJACKED -> stringResource(R.string.dns_summary_hijacked, report.hijackedCount)
            report.overallStatus == DnsHealthStatus.BLOCKED -> stringResource(R.string.dns_summary_blocked)
            report.overallStatus == DnsHealthStatus.CLEAN -> stringResource(R.string.dns_summary_clean)
            else -> stringResource(R.string.dns_summary_unknown)
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            tint = statusColor,
            borderTint = statusColor
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = when (status) {
                        DnsHealthStatus.CLEAN -> Icons.Rounded.CheckCircle
                        DnsHealthStatus.POISONED -> Icons.Rounded.GppBad
                        DnsHealthStatus.HIJACKED, DnsHealthStatus.BLOCKED -> Icons.Rounded.Warning
                        DnsHealthStatus.UNKNOWN -> Icons.Rounded.Dns
                    },
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(status.labelRes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = SkyTextSecondary
                    )
                }
            }

            if (report != null && report.activeSystemDns.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.dns_active_system, report.activeSystemDns.joinToString(" , ")),
                    style = MaterialTheme.typography.labelSmall,
                    color = SkyTextSecondary
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRunScan,
                    enabled = !isScanning,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SkyPrimary)
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(if (isScanning) R.string.dns_scanning else R.string.dns_action_scan),
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onAutoFix,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SunsetAccent)
                ) {
                    Icon(
                        Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = SunsetAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.dns_action_auto_fix), color = SunsetAccent, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Per-Domain Diagnostic Results
        if (report != null && report.checks.isNotEmpty()) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.dns_domain_results_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    report.checks.forEach { check ->
                        DomainCheckRow(check)
                    }
                }
            }
        }

        // Anti-Poisoning Engine Switches
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.dns_engine_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                DnsToggleRow(
                    title = stringResource(R.string.dns_toggle_guard_title),
                    subtitle = stringResource(R.string.dns_toggle_guard_sub),
                    checked = settings.dnsGuardEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(dnsGuardEnabled = v) } }
                )
                DnsToggleRow(
                    title = stringResource(R.string.dns_toggle_fakedns_title),
                    subtitle = stringResource(R.string.dns_toggle_fakedns_sub),
                    checked = settings.fakeDnsEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(fakeDnsEnabled = v) } }
                )
                DnsToggleRow(
                    title = stringResource(R.string.dns_toggle_preresolve_title),
                    subtitle = stringResource(R.string.dns_toggle_preresolve_sub),
                    checked = settings.preResolveServerViaDoh,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(preResolveServerViaDoh = v) } }
                )
                DnsToggleRow(
                    title = stringResource(R.string.dns_toggle_udp53_title),
                    subtitle = stringResource(R.string.dns_toggle_udp53_sub),
                    checked = settings.blockUdp53Leaks,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(blockUdp53Leaks = v) } }
                )

                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.dns_mode_label), style = MaterialTheme.typography.labelMedium, color = SkyTextSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DnsMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.dnsMode == mode,
                            onClick = { onUpdateSettings { it.copy(dnsMode = mode) } },
                            label = { Text(stringResource(mode.labelRes), fontSize = 12.sp) }
                        )
                    }
                }
            }
        }

        // Clean DoH Presets + Benchmarks
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.dns_presets_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DnsPresets.ALL.forEach { preset ->
                        val bench = report?.benchmarks?.firstOrNull { it.preset.id == preset.id }
                        val latencyTag = when {
                            bench == null -> ""
                            bench.reachable -> stringResource(R.string.dns_preset_latency, bench.latencyMs)
                            else -> stringResource(R.string.dns_preset_offline)
                        }
                        FilterChip(
                            selected = settings.primaryDnsUrl == preset.dohUrl,
                            onClick = {
                                customDoh = preset.dohUrl
                                onUpdateSettings {
                                    it.copy(
                                        primaryDnsUrl = preset.dohUrl,
                                        bootstrapDnsIp = preset.bootstrapIp
                                    )
                                }
                            },
                            label = { Text("${preset.name}$latencyTag", fontSize = 12.sp) }
                        )
                    }
                }

                OutlinedTextField(
                    value = customDoh,
                    onValueChange = { customDoh = it },
                    label = { Text(stringResource(R.string.dns_custom_doh_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        if (customDoh.startsWith("https://")) {
                            onUpdateSettings { it.copy(primaryDnsUrl = customDoh.trim()) }
                        }
                    },
                    modifier = Modifier.align(Alignment.End),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.dns_save_custom_doh))
                }
            }
        }
    }
}

@Composable
private fun DomainCheckRow(check: DomainDnsCheck) {
    val color = when (check.status) {
        DnsHealthStatus.CLEAN -> SkyGreen
        DnsHealthStatus.POISONED -> SkyRed
        DnsHealthStatus.HIJACKED, DnsHealthStatus.BLOCKED -> SkyAmber
        DnsHealthStatus.UNKNOWN -> SkyTextSecondary
    }
    val noResp = stringResource(R.string.dns_no_response)
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        tint = if (check.status == DnsHealthStatus.POISONED) SkyRed else null
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(check.domain, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = color.copy(alpha = 0.18f)
                ) {
                    Text(
                        text = stringResource(check.status.labelRes),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        color = color,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.dns_system_row,
                    check.systemLatencyMs,
                    check.systemIps.ifEmpty { listOf(noResp) }.joinToString(", ")
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (check.status == DnsHealthStatus.POISONED) SkyRed else SkyTextSecondary
            )
            Text(
                text = stringResource(
                    R.string.dns_doh_row,
                    check.dohLatencyMs,
                    check.cleanDohIps.ifEmpty { listOf(noResp) }.joinToString(", ")
                ),
                style = MaterialTheme.typography.labelSmall,
                color = SkyPrimary
            )
        }
    }
}

@Composable
private fun DnsToggleRow(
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
