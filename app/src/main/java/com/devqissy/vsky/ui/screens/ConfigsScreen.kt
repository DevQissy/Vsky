package com.devqissy.vsky.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devqissy.vsky.R
import com.devqissy.vsky.core.protocol.ConfigParser
import com.devqissy.vsky.model.ConnectionMode
import com.devqissy.vsky.model.Protocol
import com.devqissy.vsky.model.Subscription
import com.devqissy.vsky.model.VpnProfile
import com.devqissy.vsky.service.VSkyVpnService
import com.devqissy.vsky.ui.components.GlassCard
import com.devqissy.vsky.ui.components.GlassMenuButton
import com.devqissy.vsky.ui.components.GlassSurface
import com.devqissy.vsky.ui.theme.GlassDialogBg
import com.devqissy.vsky.ui.theme.SkyAmber
import com.devqissy.vsky.ui.theme.SkyGreen
import com.devqissy.vsky.ui.theme.SkyPrimary
import com.devqissy.vsky.ui.theme.SkyRed
import com.devqissy.vsky.ui.theme.SkySecondary
import com.devqissy.vsky.ui.theme.SkyTextPrimary
import com.devqissy.vsky.ui.theme.SkyTextSecondary
import com.devqissy.vsky.ui.theme.SunsetAccent
import com.devqissy.vsky.util.LocaleHelper

@Composable
fun ConfigsScreen(
    profiles: List<VpnProfile>,
    subscriptions: List<Subscription>,
    selectedProfileId: String?,
    isBatchPinging: Boolean,
    pingProgress: Pair<Int, Int>,
    isUpdatingSub: Boolean,
    connectionMode: ConnectionMode,
    autoSwitchEnabled: Boolean,
    onToggleAutoSwitch: () -> Unit,
    onOpenDrawer: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onImportText: (String) -> Unit,
    onAddSubscription: (String, String) -> Unit,
    onRefreshSubscription: (Subscription) -> Unit,
    onRefreshAllSubscriptions: () -> Unit,
    onDeleteSubscription: (String) -> Unit,
    onPingSingle: (VpnProfile) -> Unit,
    onPingAll: () -> Unit,
    onTestAndDeleteInvalid: () -> Unit,
    onDeleteProfile: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val langCode = LocalConfiguration.current.locales[0]?.language
    val compactSpacing = LocaleHelper.usesCompactLetterSpacing(langCode)
    var selectedProtocol by remember { mutableStateOf<Protocol?>(null) }

    // Unified Add Dialog state (Config URI/JSON + Clipboard Paste + Subscription toggle)
    var showAddDialog by remember { mutableStateOf(false) }
    var isSubscriptionMode by remember { mutableStateOf(false) }
    var configInput by remember { mutableStateOf("") }
    var subNameInput by remember { mutableStateOf("") }
    var subUrlInput by remember { mutableStateOf("") }

    // Unified Ping Confirmation Dialog state (Ping All + Delete Invalid checkbox)
    var showPingDialog by remember { mutableStateOf(false) }
    var deleteInvalidAfterTest by remember { mutableStateOf(false) }

    val exclusiveProfiles = remember(profiles) {
        profiles.filterNot { it.isFreePool }
    }

    // Always sorted strictly by real ping ascending (lowest latency first)
    val filtered = remember(exclusiveProfiles, selectedProtocol) {
        exclusiveProfiles
            .filter { p -> selectedProtocol == null || p.protocol == selectedProtocol }
            .sortedWith(
                compareBy<VpnProfile> {
                    when {
                        it.pingMs >= 0L -> it.pingMs
                        it.pingMs == VpnProfile.PING_UNTESTED -> Long.MAX_VALUE - 2
                        it.pingMs == VpnProfile.PING_TESTING -> Long.MAX_VALUE - 1
                        else -> Long.MAX_VALUE
                    }
                }.thenBy { it.name.lowercase() }
            )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // Reversed Header — Right: [Menu] [Ping] [Auto-Switch] [+] | Left: Configs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                GlassMenuButton(onClick = onOpenDrawer)

                GlassSurface(
                    onClick = {
                        if (isBatchPinging) {
                            onPingAll()
                        } else {
                            showPingDialog = true
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    tint = if (isBatchPinging) SkyAmber else null,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isBatchPinging) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(19.dp),
                                strokeWidth = 2.dp,
                                color = SkyAmber,
                                trackColor = Color.White.copy(alpha = 0.2f)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = stringResource(R.string.cd_ping_test),
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                // Auto-Switch button placed between Ping Test and Add (+)
                val isExclusiveMode = connectionMode == ConnectionMode.EXCLUSIVE
                val autoSwitchActive = if (isExclusiveMode) autoSwitchEnabled else true
                GlassSurface(
                    onClick = if (isExclusiveMode) onToggleAutoSwitch else null,
                    shape = RoundedCornerShape(14.dp),
                    tint = if (autoSwitchActive) SkyPrimary else null,
                    modifier = Modifier
                        .size(44.dp)
                        .alpha(if (isExclusiveMode) 1f else 0.42f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoMode,
                            contentDescription = stringResource(R.string.cd_auto_switch),
                            tint = if (autoSwitchActive) SkyPrimary else Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                GlassSurface(
                    onClick = {
                        isSubscriptionMode = false
                        showAddDialog = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.cd_add),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.header_configs),
                fontFamily = LocaleHelper.uiLabelFont(langCode),
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = if (compactSpacing) 0.sp else 1.sp,
                color = Color.White
            )
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedProtocol == null,
                onClick = { selectedProtocol = null },
                label = { Text(stringResource(R.string.filter_all), fontSize = 12.sp) }
            )
            Protocol.entries.forEach { proto ->
                val count = exclusiveProfiles.count { it.protocol == proto }
                if (count > 0) {
                    FilterChip(
                        selected = selectedProtocol == proto,
                        onClick = { selectedProtocol = if (selectedProtocol == proto) null else proto },
                        label = { Text(stringResource(R.string.filter_protocol_count, proto.label, count), fontSize = 12.sp) }
                    )
                }
            }
        }

        if (isBatchPinging && pingProgress.second > 0) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { pingProgress.first.toFloat() / pingProgress.second.toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = SkyPrimary
            )
            Text(
                text = stringResource(R.string.ping_batch_progress, pingProgress.first, pingProgress.second),
                style = MaterialTheme.typography.labelSmall,
                color = SkyTextSecondary,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        // Subscriptions strip
        if (subscriptions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                subscriptions.forEach { sub ->
                    GlassSurface(shape = RoundedCornerShape(14.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(sub.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                if (sub.totalBytes > 0 && sub.usedBytes >= 0) {
                                    Text(
                                        text = stringResource(
                                            R.string.sub_usage_format,
                                            VSkyVpnService.formatBytes(sub.usedBytes),
                                            VSkyVpnService.formatBytes(sub.totalBytes)
                                        ),
                                        fontSize = 10.sp,
                                        color = SkyTextSecondary
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRefreshSubscription(sub) },
                                enabled = !isUpdatingSub,
                                modifier = Modifier.size(28.dp)
                            ) {
                                if (isUpdatingSub) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.cd_refresh), modifier = Modifier.size(16.dp))
                                }
                            }
                            IconButton(
                                onClick = { onDeleteSubscription(sub.id) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.cd_delete_sub), modifier = Modifier.size(15.dp), tint = SkyRed)
                            }
                        }
                    }
                }
                if (subscriptions.size > 1) {
                    OutlinedButton(onClick = onRefreshAllSubscriptions, enabled = !isUpdatingSub) {
                        Text(stringResource(R.string.action_refresh_all), fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.configs_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = SkyTextSecondary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.configs_empty_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = SkyTextSecondary
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = {
                    isSubscriptionMode = false
                    showAddDialog = true
                }) {
                    Text(stringResource(R.string.action_add_config))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.id }) { profile ->
                    ProfileCard(
                        profile = profile,
                        selected = profile.id == selectedProfileId,
                        onSelect = { onSelectProfile(profile.id) },
                        onPing = { onPingSingle(profile) },
                        onCopy = {
                            clipboard.setText(AnnotatedString(ConfigParser.toUri(profile)))
                        },
                        onDelete = { onDeleteProfile(profile.id) }
                    )
                }
            }
        }
    }

    // Unified Add Dialog: Manual Config + Paste from Clipboard + Switch to Subscription (2 fields)
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = GlassDialogBg,
            title = {
                Text(
                    stringResource(
                        if (isSubscriptionMode) R.string.dialog_add_sub_title else R.string.dialog_add_config_title
                    )
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !isSubscriptionMode,
                            onClick = { isSubscriptionMode = false },
                            label = { Text(stringResource(R.string.chip_config_json), fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = isSubscriptionMode,
                            onClick = { isSubscriptionMode = true },
                            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text(stringResource(R.string.chip_subscription_link), fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (!isSubscriptionMode) {
                        OutlinedTextField(
                            value = configInput,
                            onValueChange = { configInput = it },
                            placeholder = { Text(stringResource(R.string.hint_config_input), fontSize = 12.sp) },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        OutlinedTextField(
                            value = subNameInput,
                            onValueChange = { subNameInput = it },
                            label = { Text(stringResource(R.string.label_sub_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = subUrlInput,
                            onValueChange = { subUrlInput = it },
                            label = { Text(stringResource(R.string.label_sub_url)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showAddDialog = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    TextButton(
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty().trim()
                            if (clip.isNotBlank()) {
                                if (isSubscriptionMode) {
                                    onAddSubscription(subNameInput, clip)
                                    subNameInput = ""
                                    subUrlInput = ""
                                } else {
                                    onImportText(clip)
                                    configInput = ""
                                }
                                showAddDialog = false
                            }
                        }
                    ) {
                        Text(stringResource(R.string.action_from_clipboard), color = SkyPrimary)
                    }
                    Button(onClick = {
                        if (isSubscriptionMode) {
                            onAddSubscription(subNameInput, subUrlInput)
                            subNameInput = ""
                            subUrlInput = ""
                        } else {
                            onImportText(configInput)
                            configInput = ""
                        }
                        showAddDialog = false
                    }) {
                        Text(stringResource(if (isSubscriptionMode) R.string.action_fetch else R.string.action_add))
                    }
                }
            }
        )
    }

    // Unified Ping Test Confirmation Dialog (Yes/No + Delete Invalid Checkbox)
    if (showPingDialog) {
        AlertDialog(
            onDismissRequest = { showPingDialog = false },
            containerColor = GlassDialogBg,
            title = { Text(stringResource(R.string.dialog_ping_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.dialog_ping_confirm),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SkyTextPrimary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { deleteInvalidAfterTest = !deleteInvalidAfterTest }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = deleteInvalidAfterTest,
                            onCheckedChange = { deleteInvalidAfterTest = it }
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.checkbox_delete_invalid),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (deleteInvalidAfterTest) SkyRed else SkyTextSecondary
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showPingDialog = false
                    if (deleteInvalidAfterTest) {
                        onTestAndDeleteInvalid()
                    } else {
                        onPingAll()
                    }
                }) {
                    Text(stringResource(R.string.action_yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPingDialog = false }) {
                    Text(stringResource(R.string.action_no))
                }
            }
        )
    }
}

@Composable
private fun ProfileCard(
    profile: VpnProfile,
    selected: Boolean,
    onSelect: () -> Unit,
    onPing: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    val pingColor = when {
        profile.pingMs == VpnProfile.PING_TESTING -> SkyAmber
        profile.pingMs in 0..350 -> SkyGreen
        profile.pingMs in 351..900 -> SkyAmber
        profile.pingMs > 900 || profile.pingMs == VpnProfile.PING_FAILED -> SkyRed
        else -> SkyTextSecondary
    }
    val pingText = when {
        profile.pingMs == VpnProfile.PING_TESTING -> stringResource(R.string.ping_testing_short)
        profile.pingMs >= 0 -> stringResource(R.string.ping_ms_format, profile.pingMs)
        profile.pingMs == VpnProfile.PING_FAILED -> stringResource(R.string.ping_failed_short)
        else -> stringResource(R.string.ping_unknown)
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        tint = if (selected) SkyPrimary else null,
        borderTint = if (selected) SkyPrimary else null,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        onClick = onSelect
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = SkySecondary.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = profile.protocol.label,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            color = SkySecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (profile.security != "none" && profile.security.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = SkyPrimary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = profile.security.uppercase(),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                color = SkyPrimary,
                                fontSize = 10.sp
                            )
                        }
                    }
                    if (profile.network != "tcp" && profile.network.isNotBlank()) {
                        Text(
                            text = profile.network.uppercase(),
                            fontSize = 10.sp,
                            color = SkyTextSecondary
                        )
                    }
                    if (profile.detectedFragmentPreset.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = SkyAmber.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = stringResource(R.string.badge_dpi),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                color = SkyAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (profile.qualityScore > 0) {
                        Text(
                            text = "★${profile.qualityScore}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (profile.qualityScore >= 70) SunsetAccent else SkyAmber
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${profile.address}:${profile.port}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SkyTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Surface(
                    onClick = onPing,
                    shape = RoundedCornerShape(8.dp),
                    color = pingColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = pingText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        color = pingColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                val jitterText = if (profile.jitterMs >= 0) stringResource(R.string.meta_jitter_format, profile.jitterMs) else null
                val tcpText = if (profile.tcpPingMs >= 0) stringResource(R.string.meta_tcp_format, profile.tcpPingMs) else null
                val metaText = listOfNotNull(jitterText, tcpText).joinToString(" • ")
                if (metaText.isNotBlank()) {
                    Text(
                        text = metaText,
                        fontSize = 10.sp,
                        color = SkyTextSecondary
                    )
                }
                Row {
                    IconButton(onClick = onCopy, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.cd_copy), modifier = Modifier.size(15.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.cd_delete), modifier = Modifier.size(15.dp), tint = SkyRed)
                    }
                }
            }
        }
    }
}
