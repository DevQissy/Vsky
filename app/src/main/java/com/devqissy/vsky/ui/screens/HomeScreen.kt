package com.devqissy.vsky.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devqissy.vsky.R
import com.devqissy.vsky.model.ConnectionMode
import com.devqissy.vsky.model.VpnProfile
import com.devqissy.vsky.service.VSkyVpnService
import com.devqissy.vsky.service.VpnConnectionState
import com.devqissy.vsky.service.VpnRuntimeState
import com.devqissy.vsky.ui.QuickPingUiState
import com.devqissy.vsky.ui.components.CosmicSlideSwitch
import com.devqissy.vsky.ui.components.GlassMenuButton
import com.devqissy.vsky.ui.components.GlassSurface
import com.devqissy.vsky.ui.theme.ChangaOneFontFamily
import com.devqissy.vsky.ui.theme.GlassDialogBg
import com.devqissy.vsky.ui.theme.LunarWhite
import com.devqissy.vsky.ui.theme.SkyAmber
import com.devqissy.vsky.ui.theme.SkyGreen
import com.devqissy.vsky.ui.theme.SkyPrimary
import com.devqissy.vsky.ui.theme.SkyRed
import com.devqissy.vsky.ui.theme.SkySecondary
import com.devqissy.vsky.ui.theme.SkyTextPrimary
import com.devqissy.vsky.ui.theme.SkyTextSecondary
import com.devqissy.vsky.ui.theme.SunsetAccent
import com.devqissy.vsky.ui.theme.VazirmatnFontFamily
import com.devqissy.vsky.util.LocaleHelper
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun HomeScreen(
    vpnState: VpnRuntimeState,
    selectedProfile: VpnProfile?,
    connectionMode: ConnectionMode,
    quickPingState: QuickPingUiState,
    showIspNotice: Boolean,
    onDismissIspNotice: (dontShowAgain: Boolean) -> Unit,
    onSlideToConnect: () -> Unit,
    onSlideToDisconnect: () -> Unit,
    onQuickRealPing: () -> Unit,
    onToggleConnectionMode: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenConfigs: () -> Unit
) {
    val isConnected = vpnState.status == VpnConnectionState.CONNECTED
    val langCode = LocalConfiguration.current.locales[0]?.language
    val compactSpacing = LocaleHelper.usesCompactLetterSpacing(langCode)
    val uiLabelFont = LocaleHelper.uiLabelFont(langCode)
    var elapsedSec by remember(vpnState.connectedSinceMs, isConnected) { mutableLongStateOf(0L) }

    LaunchedEffect(vpnState.connectedSinceMs, isConnected) {
        if (isConnected && vpnState.connectedSinceMs > 0L) {
            while (true) {
                elapsedSec = ((System.currentTimeMillis() - vpnState.connectedSinceMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedSec = 0L
        }
    }

    val statusColor = when (vpnState.status) {
        VpnConnectionState.CONNECTED -> LunarWhite
        VpnConnectionState.CONNECTING, VpnConnectionState.SWITCHING -> SkyAmber
        VpnConnectionState.ERROR -> SkyRed
        VpnConnectionState.DISCONNECTED -> SunsetAccent
    }

    val shownPing = if (isConnected && vpnState.activeRealPingMs >= 0) {
        vpnState.activeRealPingMs
    } else if (connectionMode == ConnectionMode.EXCLUSIVE) {
        selectedProfile?.pingMs ?: -1L
    } else {
        -1L
    }

    // Minimal config name rules:
    // - Exclusive (off/connecting/connected): show only the config name
    // - Free (off/connecting): show nothing; Free (connected): show only active config name
    val displayConfigName: String = when {
        connectionMode == ConnectionMode.FREE -> {
            if (isConnected && vpnState.isFreeConnection) vpnState.activeProfileName else ""
        }
        else -> {
            if (isConnected && vpnState.activeProfileName.isNotBlank()) {
                vpnState.activeProfileName
            } else {
                selectedProfile?.name.orEmpty()
            }
        }
    }

    val configNameAlpha by animateFloatAsState(
        targetValue = if (displayConfigName.isNotBlank()) 1f else 0f,
        animationSpec = tween(260),
        label = "configNameAlpha"
    )
    val errorAlpha by animateFloatAsState(
        targetValue = if (!vpnState.errorMessage.isNullOrBlank()) 1f else 0f,
        animationSpec = tween(250),
        label = "errorAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Fixed Slot 1: Reversed Header — Right: [Menu] [Exclusive/Free] [Ping] | Left: Connection
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassMenuButton(onClick = onOpenDrawer)
                GlassModeToggleBox(
                    mode = connectionMode,
                    onClick = onToggleConnectionMode
                )
                GlassPingPill(
                    state = quickPingState,
                    onClick = onQuickRealPing
                )
            }

            Spacer(Modifier.width(8.dp))

            Text(
                text = stringResource(R.string.header_connection),
                fontFamily = uiLabelFont,
                fontSize = if (compactSpacing) 20.sp else 18.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = if (compactSpacing) 0.sp else 0.6.sp,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }

        Spacer(Modifier.weight(0.55f))

        // Fixed Slot 2: Brand Hero ("V sky" in Changa One + Tagline) above the Moon button
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = stringResource(R.string.brand_name),
                    style = TextStyle(
                        fontFamily = ChangaOneFontFamily,
                        fontSize = 58.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 2.sp,
                        color = Color.White,
                        shadow = Shadow(
                            color = Color.White.copy(alpha = 0.30f),
                            blurRadius = 22f
                        )
                    ),
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.brand_tagline),
                fontFamily = VazirmatnFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = if (compactSpacing) 0.3.sp else 1.6.sp,
                color = LunarWhite.copy(alpha = 0.80f),
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }

        Spacer(Modifier.height(18.dp))

        // Fixed Slot 3: Vertical Rising-Moon Glass Slide Switch (Slide OR Tap to toggle)
        CosmicSlideSwitch(
            status = vpnState.status,
            onSlideToConnect = onSlideToConnect,
            onSlideToDisconnect = onSlideToDisconnect
        )

        Spacer(Modifier.height(18.dp))

        // Fixed Slot 3: Status Report below the button and above config name (no circle dot)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when (vpnState.status) {
                    VpnConnectionState.CONNECTED -> stringResource(R.string.status_connected_format, formatDuration(elapsedSec))
                    VpnConnectionState.CONNECTING -> stringResource(R.string.status_connecting)
                    VpnConnectionState.SWITCHING -> stringResource(R.string.status_switching)
                    VpnConnectionState.ERROR -> stringResource(R.string.status_error)
                    VpnConnectionState.DISCONNECTED -> stringResource(R.string.status_standby)
                },
                fontFamily = uiLabelFont,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = if (compactSpacing) 0.sp else 1.sp,
                color = statusColor,
                maxLines = 1
            )
        }

        Spacer(Modifier.height(8.dp))

        // Fixed Slot 4: Boxless Config Name Only (zero extra lines, zero shift)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(
                    enabled = connectionMode == ConnectionMode.EXCLUSIVE,
                    onClick = onOpenConfigs
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = displayConfigName,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = SkyTextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .alpha(configNameAlpha)
            )
        }

        // Fixed Slot 5: Pre-allocated Error Banner Slot (22dp, zero shift)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = vpnState.errorMessage.orEmpty(),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = SkyRed,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .alpha(errorAlpha)
            )
        }

        Spacer(Modifier.weight(0.65f))

        // Fixed Slot 6: Boxless Monospace Telemetry Strip
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.14f))
        )
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CodeTelemetryItem(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.telemetry_down),
                labelFont = uiLabelFont,
                value = VSkyVpnService.formatSpeed(vpnState.downlinkBps),
                sub = VSkyVpnService.formatBytes(vpnState.totalDownBytes),
                accent = LunarWhite
            )

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(38.dp)
                    .background(Color.White.copy(alpha = 0.14f))
            )

            CodeTelemetryItem(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.telemetry_up),
                labelFont = uiLabelFont,
                value = VSkyVpnService.formatSpeed(vpnState.uplinkBps),
                sub = VSkyVpnService.formatBytes(vpnState.totalUpBytes),
                accent = SkyPrimary
            )

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(38.dp)
                    .background(Color.White.copy(alpha = 0.14f))
            )

            CodeTelemetryItem(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.telemetry_ping),
                labelFont = uiLabelFont,
                value = when {
                    shownPing >= 0 -> stringResource(R.string.ping_ms_format, shownPing)
                    shownPing == VpnProfile.PING_FAILED -> stringResource(R.string.ping_err)
                    else -> stringResource(R.string.ping_unknown)
                },
                sub = if (connectionMode == ConnectionMode.FREE && isConnected) {
                    stringResource(R.string.telemetry_standby_format, vpnState.freeStandbyCount)
                } else {
                    stringResource(R.string.telemetry_url_test)
                },
                accent = when {
                    shownPing in 0..350 -> SkyGreen
                    shownPing in 351..900 -> SkyAmber
                    shownPing > 900 -> SkyRed
                    else -> SkySecondary
                }
            )
        }

        Spacer(Modifier.height(20.dp))
    }

    if (showIspNotice) {
        IspRealityNoticeDialog(onDismiss = onDismissIspNotice)
    }
}

@Composable
private fun IspRealityNoticeDialog(
    onDismiss: (dontShowAgain: Boolean) -> Unit
) {
    var dontShowAgain by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { onDismiss(false) },
        containerColor = GlassDialogBg,
        title = {
            Text(
                text = stringResource(R.string.dialog_isp_notice_title),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium.copy(
                    textDirection = TextDirection.Content
                ),
                fontWeight = FontWeight.Bold,
                color = LunarWhite
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.dialog_isp_notice_message),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDirection = TextDirection.Content
                    ),
                    color = SkyTextPrimary,
                    lineHeight = 22.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { dontShowAgain = !dontShowAgain }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = dontShowAgain,
                        onCheckedChange = { dontShowAgain = it }
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.checkbox_dont_show_again),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (dontShowAgain) SkyPrimary else SkyTextSecondary
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onDismiss(dontShowAgain) }) {
                Text(stringResource(R.string.action_got_it))
            }
        }
    )
}

/**
 * Fixed-width glass toggle box between Ping Pill and Hamburger Menu so switching
 * between "Exclusive" and "Free" never changes the frame width.
 */
@Composable
private fun GlassModeToggleBox(
    mode: ConnectionMode,
    onClick: () -> Unit
) {
    val isFree = mode == ConnectionMode.FREE
    val langCode = LocalConfiguration.current.locales[0]?.language
    val accent = if (isFree) SkyPrimary else Color.White

    GlassSurface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        tint = if (isFree) SkyPrimary else null,
        modifier = Modifier
            .width(96.dp)
            .height(44.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically { it / 3 }) togetherWith
                        (fadeOut(tween(180)) + slideOutVertically { -it / 3 })
                },
                label = "modeSwitchText"
            ) { target ->
                Text(
                    text = stringResource(target.labelRes),
                    fontFamily = LocaleHelper.uiLabelFont(langCode),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun GlassPingPill(
    state: QuickPingUiState,
    onClick: () -> Unit
) {
    val showResult = !state.isTesting && !state.displayText.isNullOrBlank()
    val resultColor = when {
        state.pingMs in 0..350 -> SkyGreen
        state.pingMs in 351..900 -> SkyAmber
        state.pingMs > 900 || state.pingMs == VpnProfile.PING_FAILED -> SkyRed
        else -> Color.White
    }

    GlassSurface(
        onClick = { if (!state.isTesting) onClick() },
        shape = RoundedCornerShape(14.dp),
        tint = if (showResult) resultColor else null,
        modifier = Modifier
            .height(44.dp)
            .widthIn(min = 44.dp)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (showResult) 12.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (state.isTesting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(19.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = stringResource(R.string.cd_real_ping_test),
                    tint = if (showResult) resultColor else Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = showResult,
                enter = fadeIn(tween(260)),
                exit = fadeOut(tween(240))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = state.displayText.orEmpty(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = resultColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeTelemetryItem(
    modifier: Modifier,
    label: String,
    labelFont: FontFamily,
    value: String,
    sub: String,
    accent: Color
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontFamily = labelFont,
            fontSize = 10.sp,
            letterSpacing = if (labelFont == FontFamily.Monospace) 0.8.sp else 0.sp,
            color = SkyTextSecondary.copy(alpha = 0.78f),
            maxLines = 1
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = sub,
            fontFamily = labelFont,
            fontSize = 10.sp,
            color = SkyTextSecondary.copy(alpha = 0.72f),
            maxLines = 1
        )
    }
}

private fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}
