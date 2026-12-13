package com.devqissy.vsky.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devqissy.vsky.R
import com.devqissy.vsky.service.VpnConnectionState
import com.devqissy.vsky.util.LocaleHelper
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-white Vertical Rising-Moon Glass Slide Switch:
 * - Rests at the bottom when disconnected; drag UP to connect.
 * - Emits expanding circular white waves from the moon while connecting.
 * - Radiates a soft luminous full-moon corona glow when connected.
 */
@Composable
fun CosmicSlideSwitch(
    status: VpnConnectionState,
    onSlideToConnect: () -> Unit,
    onSlideToDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = status == VpnConnectionState.CONNECTED
    val isBusy = status == VpnConnectionState.CONNECTING || status == VpnConnectionState.SWITCHING
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val langCode = LocalConfiguration.current.locales[0]?.language
    val compactSpacing = LocaleHelper.usesCompactLetterSpacing(langCode)
    val cueFont = LocaleHelper.uiLabelFont(langCode)

    val pureWhite = Color.White
    val moonlightTint = Color(0xFFEAF2FF)

    val infinite = rememberInfiniteTransition(label = "moonMotion")
    // Full 2*pi periodic angle so cos/sin wave loops seamlessly with zero abrupt jump at cycle boundaries
    val chevronAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "chevronAngle"
    )
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )
    val lunarBreath by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lunarBreath"
    )

    val connectedGlowStrength by animateFloatAsState(
        targetValue = if (isConnected) 1f else 0f,
        animationSpec = tween(durationMillis = 650),
        label = "connectedGlow"
    )

    // Progress: 0f = bottom (disconnected), 1f = top (connected)
    val progress = remember { Animatable(if (isConnected) 1f else 0f) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(status) {
        if (!isDragging) {
            val target = when (status) {
                VpnConnectionState.CONNECTED -> 1f
                VpnConnectionState.CONNECTING, VpnConnectionState.SWITCHING -> 0.92f
                else -> 0f
            }
            progress.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    val trackWidth = 164.dp
    val trackHeight = 248.dp
    val thumbPadding = 8.dp
    val thumbSize = 148.dp
    val trackShape = RoundedCornerShape(82.dp)

    val maxTravelPx = with(density) { (trackHeight - thumbSize - thumbPadding * 2).toPx().coerceAtLeast(1f) }
    val thumbSizePx = with(density) { thumbSize.toPx() }
    val thumbPaddingPx = with(density) { thumbPadding.toPx() }

    val currentProgress = progress.value.coerceIn(0f, 1f)
    val thumbOffsetY = ((1f - currentProgress) * maxTravelPx).roundToInt()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(trackWidth)
            .height(trackHeight)
            .drawBehind {
                // Unclipped cosmic waves & lunar glow radiating freely beyond the capsule bounds
                val moonCenter = Offset(
                    x = size.width / 2f,
                    y = thumbPaddingPx + thumbOffsetY + thumbSizePx / 2f
                )
                val moonRadius = thumbSizePx / 2f

                // Slow, delicate, long-wavelength circular waves while connecting (2 gentle rings)
                if (isBusy) {
                    for (i in 0 until 2) {
                        val t = (wavePhase + i * 0.5f) % 1f
                        val waveRadius = moonRadius * (1.02f + t * 1.95f)
                        val fade = (1f - t) * (1f - t)
                        drawCircle(
                            color = pureWhite.copy(alpha = fade * 0.48f),
                            radius = waveRadius,
                            center = moonCenter,
                            style = Stroke(width = (1.5f - t * 0.95f).coerceAtLeast(0.55f) * density.density)
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    pureWhite.copy(alpha = fade * 0.08f),
                                    Color.Transparent
                                ),
                                center = moonCenter,
                                radius = waveRadius
                            ),
                            radius = waveRadius,
                            center = moonCenter
                        )
                    }
                }

                // Radiant full-moon glow when connected
                if (connectedGlowStrength > 0.01f) {
                    val outerCoronaR = moonRadius * 2.25f * lunarBreath
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                pureWhite.copy(alpha = 0.42f * connectedGlowStrength),
                                moonlightTint.copy(alpha = 0.22f * connectedGlowStrength),
                                moonlightTint.copy(alpha = 0.07f * connectedGlowStrength),
                                Color.Transparent
                            ),
                            center = moonCenter,
                            radius = outerCoronaR
                        ),
                        radius = outerCoronaR,
                        center = moonCenter
                    )

                    val innerLimbR = moonRadius * 1.40f * (0.98f + (lunarBreath - 0.94f) * 0.35f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                pureWhite.copy(alpha = 0.85f * connectedGlowStrength),
                                pureWhite.copy(alpha = 0.36f * connectedGlowStrength),
                                Color.Transparent
                            ),
                            center = moonCenter,
                            radius = innerLimbR
                        ),
                        radius = innerLimbR,
                        center = moonCenter
                    )
                } else if (!isBusy) {
                    val softR = moonRadius * 1.45f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                pureWhite.copy(alpha = 0.14f),
                                Color.Transparent
                            ),
                            center = moonCenter,
                            radius = softR
                        ),
                        radius = softR,
                        center = moonCenter
                    )
                }
            }
    ) {
        // Pure-white Frosted Glass Vertical Track
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(trackShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            pureWhite.copy(alpha = 0.18f),
                            pureWhite.copy(alpha = 0.08f),
                            Color(0xFF0A0F24).copy(alpha = 0.48f)
                        )
                    )
                )
                .border(
                    width = 1.4.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            pureWhite.copy(alpha = if (isConnected) 0.90f else 0.56f),
                            pureWhite.copy(alpha = 0.28f),
                            pureWhite.copy(alpha = 0.16f)
                        )
                    ),
                    shape = trackShape
                )
        ) {
            // Soft luminous white trail lifting from bottom behind the moon
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(thumbSize + with(density) { (currentProgress * maxTravelPx).toDp() } + thumbPadding * 2)
                    .align(Alignment.BottomCenter)
                    .clip(trackShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                pureWhite.copy(alpha = 0.12f + currentProgress * 0.22f),
                                pureWhite.copy(alpha = 0.05f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // Upward silky periodic wave chevrons when moon rests at bottom
            val upAlpha = ((0.55f - currentProgress) * 2.2f).coerceIn(0f, 1f)
            if (upAlpha > 0.02f) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy((-8).dp)
                ) {
                    // idx 0 = bottom chevron -> wave flows smoothly upward toward idx 2 (top chevron)
                    for (idx in 2 downTo 0) {
                        val phase = chevronAngle - idx * 0.95f
                        val wave = (0.5f + 0.5f * cos(phase)).toDouble().pow(1.6).toFloat()
                        val cAlpha = (0.16f + 0.80f * wave) * upAlpha
                        val floatY = -2.2f * sin(phase)
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = null,
                            tint = pureWhite.copy(alpha = cAlpha),
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer { translationY = floatY * density.density }
                        )
                    }
                    val labelGlow = 0.55f + 0.30f * (0.5f + 0.5f * cos(chevronAngle))
                    Text(
                        text = stringResource(
                            if (status == VpnConnectionState.ERROR) R.string.switch_cue_retry else R.string.switch_cue_up
                        ),
                        fontFamily = cueFont,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = if (compactSpacing) 0.sp else 1.2.sp,
                        color = pureWhite.copy(alpha = labelGlow * upAlpha),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            // Downward silky periodic wave chevrons when moon is risen at top
            val downAlpha = ((currentProgress - 0.45f) * 2.2f).coerceIn(0f, 1f)
            if (downAlpha > 0.02f) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy((-8).dp)
                ) {
                    val labelGlow = 0.62f + 0.32f * (0.5f + 0.5f * cos(chevronAngle))
                    Text(
                        text = stringResource(if (isBusy) R.string.switch_cue_sync else R.string.switch_cue_on),
                        fontFamily = cueFont,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = if (compactSpacing) 0.sp else 1.2.sp,
                        color = pureWhite.copy(alpha = labelGlow * downAlpha),
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    // idx 0 = top chevron -> wave flows smoothly downward toward idx 2 (bottom chevron)
                    for (idx in 0..2) {
                        val phase = chevronAngle - idx * 0.95f
                        val wave = (0.5f + 0.5f * cos(phase)).toDouble().pow(1.6).toFloat()
                        val cAlpha = (0.16f + 0.80f * wave) * downAlpha
                        val floatY = 2.2f * sin(phase)
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = pureWhite.copy(alpha = cAlpha),
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer { translationY = floatY * density.density }
                        )
                    }
                }
            }

            // Large Draggable Moon Thumb
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(vertical = thumbPadding)
                    .offset { IntOffset(x = 0, y = thumbOffsetY) }
                    .size(thumbSize)
                    .shadow(
                        elevation = if (isConnected) 24.dp else 10.dp,
                        shape = CircleShape,
                        ambientColor = pureWhite,
                        spotColor = pureWhite
                    )
                    .clip(CircleShape)
                    .border(
                        width = if (isConnected) 2.5.dp else 1.8.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                pureWhite.copy(alpha = if (isConnected) 0.98f else 0.78f),
                                moonlightTint.copy(alpha = if (isConnected) 0.85f else 0.45f),
                                pureWhite.copy(alpha = if (isConnected) 0.70f else 0.25f)
                            )
                        ),
                        shape = CircleShape
                    )
                    .pointerInput(status) {
                        detectTapGestures(
                            onTap = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    if (!isConnected && !isBusy) {
                                        progress.animateTo(
                                            1f,
                                            spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)
                                        )
                                        onSlideToConnect()
                                    } else {
                                        progress.animateTo(
                                            0f,
                                            spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)
                                        )
                                        onSlideToDisconnect()
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(status, maxTravelPx) {
                        detectVerticalDragGestures(
                            onDragStart = { isDragging = true },
                            onDragEnd = {
                                isDragging = false
                                scope.launch {
                                    val p = progress.value
                                    if (!isConnected && !isBusy) {
                                        if (p >= 0.48f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            progress.animateTo(
                                                1f,
                                                spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)
                                            )
                                            onSlideToConnect()
                                        } else {
                                            progress.animateTo(
                                                0f,
                                                spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)
                                            )
                                        }
                                    } else {
                                        if (p <= 0.52f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            progress.animateTo(
                                                0f,
                                                spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)
                                            )
                                            onSlideToDisconnect()
                                        } else {
                                            progress.animateTo(
                                                1f,
                                                spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)
                                            )
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                scope.launch {
                                    progress.animateTo(if (isConnected) 1f else 0f, spring())
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val next = (progress.value - dragAmount / maxTravelPx).coerceIn(0f, 1f)
                                scope.launch { progress.snapTo(next) }
                            }
                        )
                    }
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_moon_thumb),
                    contentDescription = stringResource(R.string.cd_moon_switch),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = currentProgress * 16f
                            val scale = 1.02f + currentProgress * 0.03f
                            scaleX = scale
                            scaleY = scale
                        }
                )

                // Soft radiant white moonlight sheen on the moon surface when connected
                if (connectedGlowStrength > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        pureWhite.copy(alpha = 0.22f * connectedGlowStrength),
                                        pureWhite.copy(alpha = 0.08f * connectedGlowStrength),
                                        pureWhite.copy(alpha = 0.28f * connectedGlowStrength)
                                    )
                                )
                            )
                    )
                }
            }
        }
    }
}
