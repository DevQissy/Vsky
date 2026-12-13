package com.devqissy.vsky.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devqissy.vsky.R
import com.devqissy.vsky.data.LogEntry
import com.devqissy.vsky.ui.components.GlassCard
import com.devqissy.vsky.ui.components.GlassMenuButton
import com.devqissy.vsky.ui.components.GlassSurface
import com.devqissy.vsky.ui.theme.LunarWhite
import com.devqissy.vsky.ui.theme.SkyRed
import com.devqissy.vsky.ui.theme.SkyTextPrimary
import com.devqissy.vsky.ui.theme.SkyTextSecondary
import com.devqissy.vsky.util.LocaleHelper

@Composable
fun LogsScreen(
    logs: List<LogEntry>,
    onOpenDrawer: () -> Unit,
    onClearLogs: () -> Unit,
    onLogsCopied: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val langCode = LocalConfiguration.current.locales[0]?.language
    val compactSpacing = LocaleHelper.usesCompactLetterSpacing(langCode)
    val labelFont = LocaleHelper.uiLabelFont(langCode)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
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
                text = stringResource(R.string.header_logs),
                fontFamily = labelFont,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = if (compactSpacing) 0.sp else 0.8.sp,
                color = Color.White
            )
        }

        Spacer(Modifier.height(10.dp))

        // Full-height LTR Monospace Log Console
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(18.dp),
            contentPadding = PaddingValues(12.dp)
        ) {
            if (logs.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.logs_empty),
                        fontFamily = labelFont,
                        fontSize = 12.sp,
                        color = SkyTextSecondary
                    )
                }
            } else {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(logs.asReversed()) { entry ->
                            Text(
                                text = "[${entry.timestamp}] [${entry.tag}] ${entry.message}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = if (entry.isError) SkyRed else LunarWhite.copy(alpha = 0.90f)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Bottom Text-Only Action Buttons (no icons): Copy & Clear
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassSurface(
                onClick = {
                    if (logs.isNotEmpty()) {
                        val text = logs.joinToString("\n") { "[${it.timestamp}] [${it.tag}] ${it.message}" }
                        clipboard.setText(AnnotatedString(text))
                        onLogsCopied()
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.action_copy),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = SkyTextPrimary
                    )
                }
            }

            GlassSurface(
                onClick = onClearLogs,
                shape = RoundedCornerShape(14.dp),
                tint = SkyRed,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.action_clear),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}
