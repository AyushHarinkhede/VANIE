package com.vanie.ai.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import java.io.File
import com.vanie.ai.ui.theme.VanieAuroraIndigo
import com.vanie.ai.ui.theme.VanieAuroraRoyalBlue
import com.vanie.ai.ui.theme.VanieLavenderBeam
import com.vanie.ai.ui.theme.VanieNeonViolet
import com.vanie.ai.ui.theme.VaniePeriwinkleMid
import com.vanie.ai.ui.theme.VaniePeriwinkleStart
import com.vanie.ai.ui.theme.VanieSoftLavender
import com.vanie.ai.ui.theme.VanieVioletCore
import com.vanie.ai.ui.theme.VanieVoidBlack
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Builds the 6 interlocking organic rosette lobe paths from Image 4 in normalized 0..100 space.
 */
private fun buildVanieLogoPaths(): List<Path> {
    val p1 = Path().apply {
        moveTo(32.5f, 29.0f)
        cubicTo(28.5f, 23.5f, 32.0f, 16.5f, 40.5f, 15.8f)
        cubicTo(46.2f, 15.3f, 49.0f, 19.2f, 45.8f, 22.4f)
        cubicTo(43.2f, 25.0f, 38.2f, 22.8f, 38.0f, 26.2f)
        cubicTo(37.8f, 29.5f, 46.8f, 30.8f, 47.4f, 37.2f)
        cubicTo(48.0f, 42.4f, 42.0f, 45.0f, 38.4f, 40.6f)
        cubicTo(36.2f, 37.8f, 36.4f, 34.4f, 32.5f, 29.0f)
        close()
    }
    val p2 = Path().apply {
        moveTo(51.8f, 14.0f)
        cubicTo(59.8f, 13.0f, 68.8f, 15.8f, 70.6f, 20.4f)
        cubicTo(72.2f, 24.4f, 67.2f, 26.8f, 63.0f, 25.0f)
        cubicTo(59.8f, 23.6f, 58.0f, 28.5f, 56.2f, 35.0f)
        cubicTo(54.8f, 40.2f, 53.6f, 45.2f, 50.0f, 45.0f)
        cubicTo(46.8f, 44.8f, 47.6f, 39.2f, 49.8f, 33.2f)
        cubicTo(51.6f, 28.2f, 53.6f, 23.8f, 51.4f, 20.8f)
        cubicTo(49.4f, 18.0f, 46.5f, 14.6f, 51.8f, 14.0f)
        close()
    }
    val p3 = Path().apply {
        moveTo(74.5f, 25.2f)
        cubicTo(79.4f, 23.8f, 84.0f, 28.5f, 85.4f, 37.5f)
        cubicTo(86.8f, 46.8f, 84.4f, 55.2f, 77.0f, 56.8f)
        cubicTo(69.5f, 58.4f, 58.2f, 56.5f, 57.2f, 51.4f)
        cubicTo(56.4f, 46.8f, 62.6f, 46.4f, 67.8f, 47.2f)
        cubicTo(72.8f, 48.0f, 74.2f, 44.2f, 72.0f, 38.2f)
        cubicTo(70.0f, 32.5f, 69.8f, 26.6f, 74.5f, 25.2f)
        close()
    }
    val p4 = Path().apply {
        moveTo(59.2f, 61.8f)
        cubicTo(63.2f, 59.8f, 73.2f, 61.8f, 78.2f, 66.8f)
        cubicTo(82.8f, 71.4f, 77.2f, 78.2f, 72.0f, 82.2f)
        cubicTo(67.0f, 86.0f, 62.0f, 84.6f, 62.2f, 79.2f)
        cubicTo(62.4f, 74.4f, 67.0f, 72.0f, 65.4f, 69.4f)
        cubicTo(63.8f, 66.8f, 55.6f, 63.6f, 59.2f, 61.8f)
        close()
    }
    val p5 = Path().apply {
        moveTo(54.8f, 84.0f)
        cubicTo(51.2f, 86.2f, 46.0f, 84.2f, 44.6f, 79.4f)
        cubicTo(43.2f, 74.8f, 39.8f, 74.8f, 38.4f, 79.6f)
        cubicTo(37.0f, 84.2f, 30.8f, 84.0f, 28.4f, 78.8f)
        cubicTo(26.6f, 74.8f, 28.2f, 72.0f, 25.0f, 70.4f)
        cubicTo(21.4f, 68.6f, 19.8f, 65.6f, 21.2f, 62.2f)
        cubicTo(22.8f, 58.4f, 28.4f, 58.4f, 33.6f, 60.4f)
        cubicTo(38.4f, 62.4f, 41.2f, 63.2f, 45.2f, 62.2f)
        cubicTo(49.8f, 61.0f, 52.8f, 65.4f, 54.4f, 71.8f)
        cubicTo(56.0f, 77.8f, 57.8f, 82.2f, 54.8f, 84.0f)
        close()
    }
    val p6 = Path().apply {
        moveTo(24.4f, 33.4f)
        cubicTo(28.2f, 31.8f, 30.2f, 36.2f, 32.8f, 39.2f)
        cubicTo(35.6f, 42.4f, 42.2f, 42.0f, 44.6f, 45.8f)
        cubicTo(46.8f, 49.4f, 43.8f, 54.6f, 39.2f, 54.2f)
        cubicTo(34.4f, 53.8f, 30.8f, 54.2f, 26.4f, 56.0f)
        cubicTo(21.6f, 58.0f, 17.6f, 55.2f, 18.8f, 50.2f)
        cubicTo(20.0f, 45.6f, 21.8f, 44.2f, 19.6f, 40.4f)
        cubicTo(17.6f, 36.8f, 20.6f, 35.0f, 24.4f, 33.4f)
        close()
    }
    return listOf(p1, p2, p3, p4, p5, p6)
}

/**
 * Redesigned VANIE brand mark inspired by Image 4, rendered cleanly at any size.
 */
@Composable
fun VanieEmblemLogo(
    modifier: Modifier = Modifier,
    strokeScale: Float = 3.6f,
    showHalo: Boolean = true,
    pulseGlow: Boolean = false
) {
    val paths = remember { buildVanieLogoPaths() }
    val pulseAlpha = if (pulseGlow) {
        val infiniteTransition = rememberInfiniteTransition(label = "logoPulse")
        val anim by infiniteTransition.animateFloat(
            initialValue = 0.22f,
            targetValue = 0.50f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "haloAlpha"
        )
        anim
    } else {
        0.28f
    }

    Canvas(modifier = modifier) {
        val minDim = min(size.width, size.height)
        val scaleFactor = minDim / 100f
        val dx = (size.width - minDim) / 2f
        val dy = (size.height - minDim) / 2f

        if (showHalo) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VanieNeonViolet.copy(alpha = pulseAlpha),
                        VanieVioletCore.copy(alpha = pulseAlpha * 0.45f),
                        Color.Transparent
                    ),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = minDim * 0.62f
                ),
                radius = minDim * 0.62f,
                center = Offset(size.width / 2f, size.height / 2f)
            )
        }

        val strokeBrush = Brush.linearGradient(
            colors = listOf(
                VaniePeriwinkleStart,
                VaniePeriwinkleMid,
                VanieNeonViolet
            ),
            start = Offset(14f, 14f),
            end = Offset(86f, 86f)
        )

        withTransform({
            translate(dx, dy)
            scale(scaleFactor, scaleFactor, pivot = Offset.Zero)
        }) {
            val outerGlowStyle = Stroke(
                width = strokeScale * 2.0f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            val mainStrokeStyle = Stroke(
                width = strokeScale,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            for (path in paths) {
                drawPath(
                    path = path,
                    color = VanieNeonViolet.copy(alpha = 0.24f),
                    style = outerGlowStyle
                )
                drawPath(
                    path = path,
                    color = VanieVoidBlack
                )
                drawPath(
                    path = path,
                    brush = strokeBrush,
                    style = mainStrokeStyle
                )
            }
        }
    }
}

/**
 * Custom smooth rounded boomerang/delta Send Icon directly matching Image 3.
 */
@Composable
fun VanieSendIcon(
    modifier: Modifier = Modifier,
    tint: Color = Color.White
) {
    val sendPath = remember {
        Path().apply {
            moveTo(31.0f, 24.5f)
            cubicTo(29.0f, 17.8f, 35.2f, 15.8f, 42.5f, 19.8f)
            lineTo(72.5f, 39.8f)
            cubicTo(80.5f, 45.0f, 80.5f, 55.0f, 72.5f, 60.2f)
            lineTo(42.5f, 80.2f)
            cubicTo(35.2f, 84.2f, 29.0f, 82.2f, 31.0f, 75.5f)
            cubicTo(36.8f, 59.5f, 36.8f, 40.5f, 31.0f, 24.5f)
            close()
        }
    }

    Canvas(modifier = modifier) {
        val minDim = min(size.width, size.height)
        val scaleFactor = minDim / 100f
        val dx = (size.width - minDim) / 2f
        val dy = (size.height - minDim) / 2f

        withTransform({
            translate(dx, dy)
            scale(scaleFactor, scaleFactor, pivot = Offset.Zero)
        }) {
            drawPath(path = sendPath, color = tint)
        }
    }
}

/** Minimal wordmark that complements the emblem without competing with it. */
@Composable
fun VanieBrandWordmark(
    modifier: Modifier = Modifier
) {
    Text(
        text = "VANIE",
        modifier = modifier,
        color = Color(0xFFE9EAF2),
        fontSize = 14.sp,
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        letterSpacing = 2.6.sp,
        maxLines = 1
    )
}

/** Deep midnight backdrop with a few softly drifting waves along the bottom edge. */
@Composable
fun VanieNeuralGridBackground(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "softBackgroundWaves")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(22000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "softWavePhase"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF030409),
                        Color(0xFF04050B),
                        Color(0xFF020307)
                    )
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VanieAuroraRoyalBlue.copy(alpha = 0.13f),
                        VanieAuroraIndigo.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.52f, size.height * 1.02f),
                    radius = size.width * 0.92f
                )
            )

            val drift = sin(wavePhase) * size.height * 0.012f
            val counterDrift = cos(wavePhase * 0.72f) * size.height * 0.009f
            val waves = listOf(
                Path().apply {
                    moveTo(-size.width * 0.08f, size.height * 0.91f + drift)
                    cubicTo(
                        size.width * 0.24f, size.height * 0.84f - drift,
                        size.width * 0.66f, size.height * 0.98f + drift,
                        size.width * 1.08f, size.height * 0.88f - drift
                    )
                },
                Path().apply {
                    moveTo(-size.width * 0.08f, size.height * 0.96f - counterDrift)
                    cubicTo(
                        size.width * 0.30f, size.height * 0.88f + counterDrift,
                        size.width * 0.70f, size.height * 1.01f - counterDrift,
                        size.width * 1.08f, size.height * 0.92f + counterDrift
                    )
                },
                Path().apply {
                    moveTo(-size.width * 0.06f, size.height * 0.86f + counterDrift)
                    cubicTo(
                        size.width * 0.34f, size.height * 0.82f - counterDrift,
                        size.width * 0.72f, size.height * 0.91f + counterDrift,
                        size.width * 1.06f, size.height * 0.84f - counterDrift
                    )
                }
            )

            waves.forEachIndexed { index, path ->
                drawPath(
                    path = path,
                    color = VaniePeriwinkleStart.copy(alpha = 0.025f - index * 0.004f),
                    style = Stroke(width = 20.dp.toPx(), cap = StrokeCap.Round)
                )
                drawPath(
                    path = path,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            VaniePeriwinkleMid.copy(alpha = 0.10f - index * 0.015f),
                            VanieSoftLavender.copy(alpha = 0.08f - index * 0.012f),
                            Color.Transparent
                        )
                    ),
                    style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .blur(24.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
        ) {
            val drift = sin(wavePhase) * size.height * 0.012f
            val counterDrift = cos(wavePhase * 0.72f) * size.height * 0.009f
            val softWaves = listOf(
                Path().apply {
                    moveTo(-size.width * 0.08f, size.height * 0.95f + drift * 0.35f)
                    cubicTo(
                        size.width * 0.24f, size.height * 0.90f - drift,
                        size.width * 0.68f, size.height * 1.01f + drift,
                        size.width * 1.08f, size.height * 0.93f - drift * 0.35f
                    )
                },
                Path().apply {
                    moveTo(-size.width * 0.08f, size.height * 0.90f - counterDrift * 0.4f)
                    cubicTo(
                        size.width * 0.30f, size.height * 0.86f + counterDrift,
                        size.width * 0.70f, size.height * 0.97f - counterDrift,
                        size.width * 1.08f, size.height * 0.89f + counterDrift * 0.4f
                    )
                }
            )

            softWaves.forEachIndexed { index, path ->
                drawPath(
                    path = path,
                    brush = Brush.horizontalGradient(
                        colors = if (index == 0) {
                            listOf(
                                Color.Transparent,
                                VanieAuroraRoyalBlue.copy(alpha = 0.13f),
                                VaniePeriwinkleMid.copy(alpha = 0.10f),
                                VanieSoftLavender.copy(alpha = 0.06f),
                                Color.Transparent
                            )
                        } else {
                            listOf(
                                Color.Transparent,
                                VanieAuroraIndigo.copy(alpha = 0.11f),
                                VaniePeriwinkleStart.copy(alpha = 0.08f),
                                Color.Transparent
                            )
                        }
                    ),
                    style = Stroke(
                        width = if (index == 0) 24.dp.toPx() else 18.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                )
            }
        }
    }
}

/**
 * Diagonal specular bevel rim matching `.glass::before` from Liquid_Glass.html:
 * bright catchlight at top-left, transparent band through the middle (32%–66%),
 * and a softer specular catch at bottom-right.
 */
fun liquidGlassRimBrush(
    specStart: Color = Color.White.copy(alpha = 0.60f),
    specMid: Color = Color.Transparent,
    specEnd: Color = Color.White.copy(alpha = 0.22f)
): Brush = Brush.linearGradient(
    colorStops = arrayOf(
        0.00f to specStart,
        0.32f to specMid,
        0.66f to specMid,
        1.00f to specEnd
    )
)

/**
 * Isolated Liquid Glass surface layer adapted directly from Liquid_Glass.html
 * (glass surface only — zero scene background or font overrides):
 * - Diagonal translucent glass lift (preserving caller tints for User vs VANIE chat bubbles)
 * - Soft RenderEffect blur (14dp) + caustic depth glow
 * - `::after` top-left radial lens glow at (12%, 0%)
 * - Crisp inset top/bottom specular bevel highlights (`inset 0 1px 1px` / `inset 0 -1px 1px`)
 * - Optional arrival shimmer sweep
 */
@Composable
fun BoxScope.DarkBlurredGlassLayer(
    topTint: Color,
    bottomTint: Color,
    glowTint: Color,
    glowSecondaryTint: Color = VanieAuroraRoyalBlue.copy(alpha = 0.14f),
    glowCenterFraction: Offset = Offset(0.12f, 0.0f),
    blurRadius: Dp = 14.dp,
    showTopSheen: Boolean = true,
    liquidFrostAlpha: Float = 0.0f,
    shimmerSweepProgress: Float = -1f,
    ambientGlowAlpha: Float = 0.10f
) {
    // 1. Blurred frosted liquid depth + 135deg translucent glass lift + caustic glow
    Box(
        modifier = Modifier
            .matchParentSize()
            .zIndex(-1f)
            .blur(blurRadius, edgeTreatment = BlurredEdgeTreatment.Rectangle)
            .drawWithCache {
                onDrawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(topTint, bottomTint)
                        )
                    )
                    // 135deg liquid-glass surface lift (--t1 -> --t2)
                    val t1Alpha = (0.14f + liquidFrostAlpha * 0.65f).coerceIn(0f, 0.28f)
                    val t2Alpha = (0.04f + liquidFrostAlpha * 0.25f).coerceIn(0f, 0.14f)
                    drawRect(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(alpha = t1Alpha),
                                0.55f to Color.White.copy(alpha = (t1Alpha + t2Alpha) * 0.45f),
                                1.0f to Color.White.copy(alpha = t2Alpha)
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                    )
                    val cx = size.width * glowCenterFraction.x
                    val cy = size.height * glowCenterFraction.y
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowTint,
                                glowSecondaryTint,
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = size.maxDimension * 0.96f
                        ),
                        radius = size.maxDimension * 0.96f,
                        center = Offset(cx, cy)
                    )
                }
            }
    )

    // 2. Crisp unblurred `::after` top-left lens glow + inset specular bevel lines + shimmer
    Box(
        modifier = Modifier
            .matchParentSize()
            .zIndex(-0.5f)
            .drawWithCache {
                onDrawBehind {
                    // `::after` radial-gradient(120% 70% at 12% 0, var(--glow), transparent 60%)
                    if (showTopSheen) {
                        val lensCenter = Offset(size.width * 0.12f, 0f)
                        val lensRadius = (size.width * 0.95f).coerceAtLeast(size.height * 0.72f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.White.copy(alpha = ambientGlowAlpha.coerceIn(0f, 0.26f)),
                                    0.60f to Color.White.copy(alpha = (ambientGlowAlpha * 0.22f).coerceIn(0f, 0.08f)),
                                    1.00f to Color.Transparent
                                ),
                                center = lensCenter,
                                radius = lensRadius
                            ),
                            radius = lensRadius,
                            center = lensCenter
                        )
                        // inset 0 1px 1px var(--spec)
                        val topHighlightH = 1.6.dp.toPx().coerceAtLeast(1f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.White.copy(alpha = 0.06f),
                                    0.18f to Color.White.copy(alpha = 0.52f),
                                    0.55f to Color.White.copy(alpha = 0.22f),
                                    1.00f to Color.White.copy(alpha = 0.04f)
                                )
                            ),
                            topLeft = Offset.Zero,
                            size = Size(size.width, topHighlightH)
                        )
                    }
                    // inset 0 -1px 1px var(--spec2)
                    val bottomHighlightH = 1.4.dp.toPx().coerceAtLeast(1f)
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.White.copy(alpha = 0.03f),
                                0.65f to Color.White.copy(alpha = 0.18f),
                                1.00f to Color.White.copy(alpha = 0.08f)
                            )
                        ),
                        topLeft = Offset(0f, (size.height - bottomHighlightH).coerceAtLeast(0f)),
                        size = Size(size.width, bottomHighlightH)
                    )
                    // Subtle lower meniscus depth
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.18f)
                            ),
                            startY = size.height * 0.66f,
                            endY = size.height
                        )
                    )
                    if (shimmerSweepProgress in 0f..1f) {
                        val bandWidth = size.width * 0.52f
                        val startX = -bandWidth + (size.width + bandWidth * 2f) * shimmerSweepProgress
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.15f),
                                    Color.Transparent
                                ),
                                start = Offset(startX, 0f),
                                end = Offset(startX + bandWidth, size.height)
                            )
                        )
                    }
                }
            }
    )
}

/**
 * Shared Liquid Glass container adapted from Liquid_Glass.html:
 * translucent glass gradient fill, 14dp blur, top-left radial lens glow,
 * 1.5dp diagonal specular bevel rim (`::before`), and soft outer shadow.
 */
@Composable
fun LiquidGlassContainer(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    topTint: Color = Color(0xFF10152B).copy(alpha = 0.72f),
    bottomTint: Color = Color(0xFF050712).copy(alpha = 0.84f),
    glowTint: Color = VanieNeonViolet.copy(alpha = 0.16f),
    glowSecondaryTint: Color = VanieAuroraRoyalBlue.copy(alpha = 0.12f),
    borderStart: Color = Color.White.copy(alpha = 0.60f),
    borderMid: Color = Color.Transparent,
    borderEnd: Color = Color.White.copy(alpha = 0.22f),
    blurRadius: Dp = 14.dp,
    showTopSheen: Boolean = true,
    shadowElevation: Dp = 10.dp,
    ambientGlowAlpha: Float = 0.10f,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .then(
                if (shadowElevation > 0.dp) {
                    Modifier.shadow(
                        elevation = shadowElevation,
                        shape = shape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.50f),
                        spotColor = Color.Black.copy(alpha = 0.55f)
                    )
                } else Modifier
            )
            .clip(shape)
            .border(
                width = 1.5.dp,
                brush = liquidGlassRimBrush(
                    specStart = borderStart,
                    specMid = borderMid,
                    specEnd = borderEnd
                ),
                shape = shape
            ),
        contentAlignment = contentAlignment
    ) {
        DarkBlurredGlassLayer(
            topTint = topTint,
            bottomTint = bottomTint,
            glowTint = glowTint,
            glowSecondaryTint = glowSecondaryTint,
            blurRadius = blurRadius,
            showTopSheen = showTopSheen,
            ambientGlowAlpha = ambientGlowAlpha
        )
        content()
    }
}

/**
 * Displays the user's uploaded profile photo when available, or otherwise displays
 * an independent larger VANIE emblem directly with zero enclosing circle or border.
 */
@Composable
fun VanieAvatarGraphic(
    avatarPath: String,
    modifier: Modifier = Modifier,
    avatarSize: Dp = 42.dp,
    independentLogoSize: Dp = 46.dp,
    pulseGlow: Boolean = false
) {
    val avatarBitmap: ImageBitmap? = remember(avatarPath) {
        if (avatarPath.isBlank()) null
        else try {
            val file = File(avatarPath)
            if (file.exists() && file.length() > 0L) {
                BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    if (avatarBitmap != null) {
        Image(
            bitmap = avatarBitmap,
            contentDescription = "User Profile Photo",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(avatarSize)
                .clip(CircleShape)
                .border(
                    width = 1.4.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(Color.White.copy(alpha = 0.65f), VaniePeriwinkleStart)
                    ),
                    shape = CircleShape
                )
        )
    } else {
        VanieEmblemLogo(
            modifier = modifier.size(independentLogoSize),
            strokeScale = 4.0f,
            showHalo = true,
            pulseGlow = pulseGlow
        )
    }
}

/**
 * Crisp multi-color Google "G" vector logo rendered directly from official Google SVG path coordinates.
 */
@Composable
fun VanieGoogleLogoIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(20.dp)) {
        val scale = min(size.width, size.height) / 24f
        val dx = (size.width - 24f * scale) / 2f
        val dy = (size.height - 24f * scale) / 2f

        val bluePath = Path().apply {
            moveTo(23.49f, 12.27f)
            cubicTo(23.49f, 11.48f, 23.42f, 10.73f, 23.30f, 10.00f)
            lineTo(12.00f, 10.00f)
            lineTo(12.00f, 14.51f)
            lineTo(18.47f, 14.51f)
            cubicTo(18.18f, 15.99f, 17.33f, 17.24f, 16.07f, 18.09f)
            lineTo(16.07f, 21.09f)
            lineTo(19.93f, 21.09f)
            cubicTo(22.19f, 19.01f, 23.49f, 15.92f, 23.49f, 12.27f)
            close()
        }
        val greenPath = Path().apply {
            moveTo(12.00f, 24.00f)
            cubicTo(15.24f, 24.00f, 17.95f, 22.92f, 19.93f, 21.09f)
            lineTo(16.07f, 18.09f)
            cubicTo(14.99f, 18.81f, 13.62f, 19.25f, 12.00f, 19.25f)
            cubicTo(8.87f, 19.25f, 6.22f, 17.14f, 5.27f, 14.29f)
            lineTo(1.29f, 14.29f)
            lineTo(1.29f, 17.38f)
            cubicTo(3.26f, 21.30f, 7.31f, 24.00f, 12.00f, 24.00f)
            close()
        }
        val yellowPath = Path().apply {
            moveTo(5.27f, 14.29f)
            cubicTo(5.02f, 13.57f, 4.89f, 12.80f, 4.89f, 12.00f)
            cubicTo(4.89f, 11.20f, 5.03f, 10.43f, 5.27f, 9.71f)
            lineTo(5.27f, 6.62f)
            lineTo(1.29f, 6.62f)
            cubicTo(0.47f, 8.24f, 0.00f, 10.06f, 0.00f, 12.00f)
            cubicTo(0.00f, 13.94f, 0.47f, 15.76f, 1.29f, 17.38f)
            lineTo(5.27f, 14.29f)
            close()
        }
        val redPath = Path().apply {
            moveTo(12.00f, 4.75f)
            cubicTo(13.77f, 4.75f, 15.35f, 5.36f, 16.60f, 6.55f)
            lineTo(20.02f, 3.13f)
            cubicTo(17.95f, 1.19f, 15.24f, 0.00f, 12.00f, 0.00f)
            cubicTo(7.31f, 0.00f, 3.26f, 2.70f, 1.29f, 6.62f)
            lineTo(5.27f, 9.71f)
            cubicTo(6.22f, 6.86f, 8.87f, 4.75f, 12.00f, 4.75f)
            close()
        }

        withTransform({
            translate(dx, dy)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            drawPath(path = bluePath, color = Color(0xFF4285F4))
            drawPath(path = greenPath, color = Color(0xFF34A853))
            drawPath(path = yellowPath, color = Color(0xFFFBBC05))
            drawPath(path = redPath, color = Color(0xFFEA4335))
        }
    }
}
