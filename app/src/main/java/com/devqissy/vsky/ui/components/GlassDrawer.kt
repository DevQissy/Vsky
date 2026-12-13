package com.devqissy.vsky.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devqissy.vsky.R
import com.devqissy.vsky.core.dns.DnsAuditReport
import com.devqissy.vsky.core.dns.DnsHealthStatus
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.ui.theme.ChangaOneFontFamily
import com.devqissy.vsky.ui.theme.GlassRimDim
import com.devqissy.vsky.ui.theme.GlassRimLight
import com.devqissy.vsky.ui.theme.LunarWhite
import com.devqissy.vsky.ui.theme.SkyAmber
import com.devqissy.vsky.ui.theme.SkyPrimary
import com.devqissy.vsky.ui.theme.SkyRed
import com.devqissy.vsky.ui.theme.SkySecondary
import com.devqissy.vsky.ui.theme.SkyTextPrimary
import com.devqissy.vsky.ui.theme.SkyTextSecondary
import com.devqissy.vsky.util.LocaleHelper

private const val DEV_GITHUB_URL = "https://github.com/DevQissy"

data class DrawerDestination(
    val index: Int,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val checkColor: Color? = null
)

@Composable
fun GlassMenuButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.size(44.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = stringResource(R.string.cd_menu),
                tint = SkyTextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun VSkyGlassDrawerSheet(
    currentTab: Int,
    settings: AppSettings,
    dnsReport: DnsAuditReport?,
    coreVersion: String,
    onSelectTab: (Int) -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val langCode = LocalConfiguration.current.locales[0]?.language
    val dnsCheckColor = when {
        dnsReport?.overallStatus == DnsHealthStatus.POISONED -> SkyRed
        settings.dnsGuardEnabled -> SkyPrimary
        else -> SkyAmber.copy(alpha = 0.65f)
    }

    val destinations = listOf(
        DrawerDestination(0, R.string.nav_connect, Icons.Rounded.PowerSettingsNew),
        DrawerDestination(1, R.string.nav_configs, Icons.Rounded.Hub),
        DrawerDestination(2, R.string.nav_dns_guard, Icons.Rounded.Dns, checkColor = dnsCheckColor),
        DrawerDestination(3, R.string.nav_settings, Icons.Rounded.Settings),
        DrawerDestination(4, R.string.nav_system_logs, Icons.Rounded.Terminal)
    )

    val sheetShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)

    ModalDrawerSheet(
        drawerContainerColor = Color.Transparent,
        drawerShape = sheetShape,
        modifier = Modifier
            .width(292.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .clip(sheetShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xEC0B0D24),
                            Color(0xEE1A143A),
                            Color(0xF2080A1C)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(GlassRimLight, GlassRimDim)
                    ),
                    shape = sheetShape
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = stringResource(R.string.brand_name),
                        style = TextStyle(
                            fontFamily = ChangaOneFontFamily,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 1.6.sp,
                            color = Color.White,
                            shadow = Shadow(
                                color = Color.White.copy(alpha = 0.28f),
                                blurRadius = 16f
                            )
                        ),
                        maxLines = 1
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = GlassRimDim)
            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                destinations.forEach { dest ->
                    val label = stringResource(dest.labelRes)
                    val selected = currentTab == dest.index
                    val itemShape = RoundedCornerShape(16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(itemShape)
                            .background(
                                if (selected) {
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            SkyPrimary.copy(alpha = 0.24f),
                                            SkySecondary.copy(alpha = 0.14f)
                                        )
                                    )
                                } else {
                                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                                }
                            )
                            .then(
                                if (selected) {
                                    Modifier.border(1.dp, SkyPrimary.copy(alpha = 0.45f), itemShape)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { onSelectTab(dest.index) }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = label,
                            tint = if (selected) SkyPrimary else SkyTextSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) SkyTextPrimary else SkyTextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        if (dest.checkColor != null) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.cd_dns_guard_status),
                                tint = dest.checkColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            val telemetrySummary = stringResource(
                R.string.drawer_telemetry_format,
                settings.dpiBypassMode.name,
                settings.tunMtu
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = if (coreVersion.isNotBlank()) "$telemetrySummary\n$coreVersion" else telemetrySummary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = SkyTextSecondary.copy(alpha = 0.68f),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = GlassRimDim)
            Spacer(Modifier.height(8.dp))

            val creditPrefix = stringResource(R.string.drawer_credit_prefix)
            val creditAuthor = stringResource(R.string.drawer_credit_author)
            val creditGithub = stringResource(R.string.drawer_credit_github)

            val creditText = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        color = SkyTextSecondary.copy(alpha = 0.85f),
                        textDecoration = TextDecoration.Underline
                    )
                ) {
                    append(creditPrefix)
                }
                withStyle(
                    SpanStyle(
                        color = LunarWhite,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline
                    )
                ) {
                    append(creditAuthor)
                }
                withStyle(
                    SpanStyle(
                        color = SkyTextSecondary.copy(alpha = 0.75f),
                        textDecoration = TextDecoration.Underline
                    )
                ) {
                    append(" - ")
                }
                withStyle(
                    SpanStyle(
                        color = SkyPrimary,
                        fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline
                    )
                ) {
                    append(creditGithub)
                }
            }
            Text(
                text = creditText,
                fontFamily = LocaleHelper.uiLabelFont(langCode),
                fontSize = 11.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        runCatching { uriHandler.openUri(DEV_GITHUB_URL) }
                    }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            )
        }
    }
}
