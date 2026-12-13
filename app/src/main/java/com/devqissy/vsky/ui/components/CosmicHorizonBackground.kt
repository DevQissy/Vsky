package com.devqissy.vsky.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import com.devqissy.vsky.service.VpnConnectionState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private data class StarSpec(
    val xFrac: Float,
    val yFrac: Float,
    val radius: Float,
    val baseAlpha: Float,
    val phase: Float,
    val speed: Float,
    val color: Color,
    val isSparkle: Boolean,
    val nightOnly: Boolean
)

private data class MeteorSpec(
    val startXFrac: Float,
    val startYFrac: Float,
    val dirX: Float,
    val dirY: Float,
    val travelFrac: Float,
    val tailFrac: Float
)

/**
 * Seamless dynamic sky canvas (no bottom waves/ridges):
 * - Disconnected: Warm twilight sunset horizon with soft early evening stars.
 * - Connecting: Deepening blue-hour dusk.
 * - Connected: Full deep-space cosmic night sky with vibrant nebula glow and rich twinkling stars.
 */
@Composable
fun CosmicHorizonBackground(
    status: VpnConnectionState = VpnConnectionState.DISCONNECTED,
    modifier: Modifier = Modifier
) {
    val targetNight = when (status) {
        VpnConnectionState.CONNECTED -> 1f
        VpnConnectionState.CONNECTING, VpnConnectionState.SWITCHING -> 0.42f
        VpnConnectionState.DISCONNECTED, VpnConnectionState.ERROR -> 0f
    }

    val nightProgress by animateFloatAsState(
        targetValue = targetNight,
        animationSpec = tween(durationMillis = 1650, easing = FastOutSlowInEasing),
        label = "sunsetToCosmicNight"
    )

    val stars = remember {
        val rng = Random(4207)
        val palette = listOf(
            Color(0xFFFFFFFF),
            Color(0xFFE0F2FE),
            Color(0xFFFEF3C7),
            Color(0xFFE9D5FF),
            Color(0xFFBAE6FD)
        )
        List(140) { idx ->
            val nightOnly = idx >= 58
            val yFrac = if (nightOnly) {
                0.02f + rng.nextFloat() * 0.94f
            } else {
                rng.nextFloat().let { it * it * 0.52f + 0.015f }
            }
            val isHero = (idx < 7) || (idx in 58..66)
            // Integer harmonic speeds (1, 2, 3) ensure sin(2*pi*k + phase) == sin(0 + phase) for a seamless infinite loop
            val harmonicSpeed = if (isHero) rng.nextInt(1, 3).toFloat() else rng.nextInt(1, 4).toFloat()
            StarSpec(
                xFrac = rng.nextFloat(),
                yFrac = yFrac,
                radius = if (isHero) rng.nextFloat() * 1.4f + 1.9f else rng.nextFloat() * 1.35f + 0.55f,
                baseAlpha = if (isHero) 0.94f else 0.36f + rng.nextFloat() * 0.56f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                speed = harmonicSpeed,
                color = palette[rng.nextInt(palette.size)],
                isSparkle = isHero,
                nightOnly = nightOnly
            )
        }
    }

    val dust = remember {
        val rng = Random(9913)
        List(95) {
            // Diagonal Milky Way dust cluster across the sky
            val t = rng.nextFloat()
            val spread = (rng.nextFloat() - 0.5f) * 0.42f
            val x = (t * 0.95f + spread * 0.45f).coerceIn(0.01f, 0.99f)
            val y = ((1f - t) * 0.85f + spread * 0.55f).coerceIn(0.02f, 0.96f)
            Triple(x, y, 0.12f + rng.nextFloat() * 0.22f)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "cosmicTwinkle")
    val phaseClock by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "starPhase"
    )

    // Random shooting star every 7 seconds launching across the entire right side toward bottom-left
    var activeMeteor by remember { mutableStateOf<MeteorSpec?>(null) }
    val meteorProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        val meteorRng = Random(System.currentTimeMillis())
        delay(2500L)
        while (true) {
            val angleDeg = 136.0 + meteorRng.nextDouble() * 20.0 // 136°..156° => straight diagonal down-left
            val angleRad = Math.toRadians(angleDeg)
            // Spawn anywhere along the full right vertical side of the screen (top-right down to lower-right)
            activeMeteor = MeteorSpec(
                startXFrac = 0.94f + meteorRng.nextFloat() * 0.10f,
                startYFrac = 0.03f + meteorRng.nextFloat() * 0.72f,
                dirX = cos(angleRad).toFloat(),
                dirY = sin(angleRad).toFloat(),
                travelFrac = 0.45f + meteorRng.nextFloat() * 0.30f,
                tailFrac = 0.14f + meteorRng.nextFloat() * 0.08f
            )
            meteorProgress.snapTo(0f)
            meteorProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 920, easing = LinearOutSlowInEasing)
            )
            activeMeteor = null
            delay(7000L)
        }
    }

    // Top-to-bottom descending night curtain smoothstep: darkness sweeps from y=0 down to y=1
    fun localNight(yFrac: Float, globalNight: Float): Float {
        val band = 0.55f
        val raw = ((globalNight * (1f + band) - yFrac) / band).coerceIn(0f, 1f)
        return raw * raw * (3f - 2f * raw)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val n = nightProgress.coerceIn(0f, 1f)

        // 1. Sky gradient where cosmic night descends smoothly from TOP (y=0) to BOTTOM (y=1)
        val stop0 = lerp(Color(0xFF0A102B), Color(0xFF02030A), localNight(0.00f, n))
        val stop1 = lerp(Color(0xFF1D1844), Color(0xFF040818), localNight(0.20f, n))
        val stop2 = lerp(Color(0xFF472056), Color(0xFF08102B), localNight(0.42f, n))
        val stop3 = lerp(Color(0xFF8B335E), Color(0xFF0D1436), localNight(0.62f, n))
        val stop4 = lerp(Color(0xFFD65E58), Color(0xFF09132E), localNight(0.78f, n))
        val stop5 = lerp(Color(0xFFF29959), Color(0xFF050A1B), localNight(0.90f, n))
        val stop6 = lerp(Color(0xFF3E1C3D), Color(0xFF02040D), localNight(1.00f, n))

        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to stop0,
                    0.20f to stop1,
                    0.42f to stop2,
                    0.62f to stop3,
                    0.78f to stop4,
                    0.90f to stop5,
                    1.00f to stop6
                )
            )
        )

        // 2. Warm Sunset Horizon Radiance lingers at bottom until the descending night curtain reaches it
        val sunsetBottomAlpha = (1f - localNight(0.90f, n)).coerceIn(0f, 1f)
        if (sunsetBottomAlpha > 0.01f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFD9A0).copy(alpha = 0.56f * sunsetBottomAlpha),
                        Color(0xFFED8249).copy(alpha = 0.36f * sunsetBottomAlpha),
                        Color(0xFFC24365).copy(alpha = 0.18f * sunsetBottomAlpha),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.50f, h * 0.90f),
                    radius = w * 1.08f
                ),
                radius = w * 1.08f,
                center = Offset(w * 0.50f, h * 0.90f)
            )
        }

        // 3. Deep-Space Cosmic Nebula Clouds awaken top-down with the descending night
        val upperNebula = 0.25f + 0.75f * localNight(0.26f, n)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF6D28D9).copy(alpha = 0.28f * upperNebula),
                    Color(0xFF312E81).copy(alpha = 0.14f * upperNebula),
                    Color.Transparent
                ),
                center = Offset(w * 0.80f, h * 0.26f),
                radius = w * 0.92f
            ),
            radius = w * 0.92f,
            center = Offset(w * 0.80f, h * 0.26f)
        )

        val midNebula = 0.25f + 0.75f * localNight(0.48f, n)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0284C7).copy(alpha = 0.24f * midNebula),
                    Color(0xFF1E3A8A).copy(alpha = 0.12f * midNebula),
                    Color.Transparent
                ),
                center = Offset(w * 0.20f, h * 0.48f),
                radius = w * 0.88f
            ),
            radius = w * 0.88f,
            center = Offset(w * 0.20f, h * 0.48f)
        )

        val lowNebula = localNight(0.78f, n)
        if (lowNebula > 0.05f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF4F46E5).copy(alpha = 0.20f * lowNebula),
                        Color(0xFF0F172A).copy(alpha = 0.08f * lowNebula),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.62f, h * 0.78f),
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = Offset(w * 0.62f, h * 0.78f)
            )
        }

        // 4. Milky Way Cosmic Stardust reveals sequentially from top to bottom
        for ((xf, yf, baseA) in dust) {
            val ln = localNight(yf, n)
            val dustFactor = 0.25f + 0.95f * ln
            val a = (baseA * dustFactor * (if (yf > 0.55f) ln else 1f)).coerceIn(0f, 0.55f)
            if (a > 0.02f) {
                drawCircle(
                    color = Color(0xFFE2E8F0).copy(alpha = a),
                    radius = 1.25f,
                    center = Offset(xf * w, yf * h)
                )
            }
        }

        // 5. Twinkling Stars & Shining 4-Point Cosmic Stars ignite top-to-bottom as night descends
        for (star in stars) {
            val ln = localNight(star.yFrac, n)
            val visibility = if (star.nightOnly) {
                ln
            } else {
                0.48f + 0.52f * ln
            }
            if (visibility <= 0.02f) continue

            val twinkle = 0.55f + 0.45f * sin(phaseClock * star.speed + star.phase)
            val alpha = (star.baseAlpha * twinkle * visibility).coerceIn(0f, 1f)
            if (alpha <= 0.03f) continue

            val center = Offset(star.xFrac * w, star.yFrac * h)

            if (star.isSparkle) {
                val glowR = star.radius * (4.4f + 1.6f * n)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(star.color.copy(alpha = alpha * 0.60f), Color.Transparent),
                        center = center,
                        radius = glowR
                    ),
                    radius = glowR,
                    center = center
                )
                val rayLen = star.radius * (2.6f + 1.2f * twinkle)
                drawLine(
                    color = star.color.copy(alpha = alpha * 0.96f),
                    start = Offset(center.x - rayLen, center.y),
                    end = Offset(center.x + rayLen, center.y),
                    strokeWidth = 1.35f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = star.color.copy(alpha = alpha * 0.96f),
                    start = Offset(center.x, center.y - rayLen),
                    end = Offset(center.x, center.y + rayLen),
                    strokeWidth = 1.35f,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = star.radius * 0.82f,
                    center = center
                )
            } else {
                drawCircle(
                    color = star.color.copy(alpha = alpha),
                    radius = star.radius,
                    center = center
                )
            }
        }

        // 6. Shooting Star (Meteor) streaking straight from top-right to bottom-left every 5s
        val meteor = activeMeteor
        if (meteor != null) {
            val p = meteorProgress.value.coerceIn(0f, 1f)
            val envAlpha = when {
                p < 0.14f -> p / 0.14f
                p > 0.68f -> (1f - p) / 0.32f
                else -> 1f
            }.coerceIn(0f, 1f)

            if (envAlpha > 0.01f) {
                val diag = hypot(w.toDouble(), h.toDouble()).toFloat()
                val totalDist = diag * meteor.travelFrac
                val tailLen = diag * meteor.tailFrac * (0.55f + 0.45f * envAlpha)

                val startPt = Offset(meteor.startXFrac * w, meteor.startYFrac * h)
                val headDist = totalDist * p
                val head = Offset(
                    x = startPt.x + meteor.dirX * headDist,
                    y = startPt.y + meteor.dirY * headDist
                )
                val tailDist = (headDist - tailLen).coerceAtLeast(0f)
                val tail = Offset(
                    x = startPt.x + meteor.dirX * tailDist,
                    y = startPt.y + meteor.dirY * tailDist
                )

                // Soft glowing meteor trail
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.92f * envAlpha),
                            Color(0xFFBAE6FD).copy(alpha = 0.46f * envAlpha),
                            Color.Transparent
                        ),
                        start = head,
                        end = tail
                    ),
                    start = head,
                    end = tail,
                    strokeWidth = 2.6f,
                    cap = StrokeCap.Round
                )

                // Luminous meteor head bloom
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f * envAlpha),
                            Color(0xFFE0F2FE).copy(alpha = 0.40f * envAlpha),
                            Color.Transparent
                        ),
                        center = head,
                        radius = 16f
                    ),
                    radius = 16f,
                    center = head
                )
                drawCircle(
                    color = Color.White.copy(alpha = envAlpha),
                    radius = 2.6f,
                    center = head
                )
            }
        }
    }
}
