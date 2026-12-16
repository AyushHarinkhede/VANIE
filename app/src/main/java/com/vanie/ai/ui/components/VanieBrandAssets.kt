package com.vanie.ai.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.io.File
import com.vanie.ai.ui.theme.VanieAuroraBlueHighlight
import com.vanie.ai.ui.theme.VanieAuroraIndigo
import com.vanie.ai.ui.theme.VanieAuroraRoyalBlue
import com.vanie.ai.ui.theme.VanieAuroraVioletGlow
import com.vanie.ai.ui.theme.VanieElectricPurple
import com.vanie.ai.ui.theme.VanieGridLine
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

/**
 * Bespoke futuristic architectural geometric VANIE wordmark with crossbar-less delta 'A',
 * orbital-node 'I', and chamfered floating-bar 'E' under a luminous aurora gradient.
 */
@Composable
fun VanieBrandWordmark(
    modifier: Modifier = Modifier
) {
    val paths = remember {
        val letterV = Path().apply {
            moveTo(6f, 8f)
            lineTo(22f, 36f)
            lineTo(38f, 8f)
        }
        val letterA = Path().apply {
            moveTo(50f, 36f)
            lineTo(66f, 8f)
            lineTo(82f, 36f)
        }
        val letterACore = Path().apply {
            moveTo(59.5f, 25.5f)
            lineTo(72.5f, 25.5f)
        }
        val letterN = Path().apply {
            moveTo(96f, 36f)
            lineTo(96f, 8f)
            lineTo(124f, 36f)
            lineTo(124f, 8f)
        }
        val letterI = Path().apply {
            moveTo(142f, 16.5f)
            lineTo(142f, 36f)
        }
        val letterEOuter = Path().apply {
            moveTo(188f, 8f)
            lineTo(166f, 8f)
            quadraticBezierTo(160f, 8f, 160f, 14f)
            lineTo(160f, 30f)
            quadraticBezierTo(160f, 36f, 166f, 36f)
            lineTo(188f, 36f)
        }
        val letterEMid = Path().apply {
            moveTo(169f, 22f)
            lineTo(184f, 22f)
        }
        listOf(letterV, letterA, letterACore, letterN, letterI, letterEOuter, letterEMid)
    }

    Canvas(modifier = modifier) {
        val scale = min(size.width / 196f, size.height / 44f)
        val dx = 0f
        val dy = (size.height - 44f * scale) / 2f

        val wordmarkBrush = Brush.horizontalGradient(
            colors = listOf(
                Color.White,
                VanieSoftLavender,
                VaniePeriwinkleStart,
                VanieLavenderBeam
            ),
            startX = 0f,
            endX = 196f
        )

        withTransform({
            translate(dx, dy)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            val glowStroke = Stroke(
                width = 6.2f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            val mainStroke = Stroke(
                width = 3.7f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            paths.forEachIndexed { idx, p ->
                drawPath(
                    path = p,
                    color = VanieNeonViolet.copy(alpha = if (idx == 2 || idx == 6) 0.42f else 0.24f),
                    style = glowStroke
                )
                drawPath(
                    path = p,
                    brush = if (idx == 2 || idx == 6) {
                        Brush.horizontalGradient(
                            colors = listOf(VaniePeriwinkleStart, VanieNeonViolet),
                            startX = 50f,
                            endX = 190f
                        )
                    } else {
                        wordmarkBrush
                    },
                    style = mainStroke
                )
            }
            // Floating neural orb crowning the 'I'
            drawCircle(
                color = VanieNeonViolet.copy(alpha = 0.42f),
                radius = 5.4f,
                center = Offset(142f, 8.2f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, VaniePeriwinkleStart),
                    center = Offset(142f, 8.2f),
                    radius = 3.4f
                ),
                radius = 3.2f,
                center = Offset(142f, 8.2f)
            )
        }
    }
}

/**
 * Full-screen deep dark liquid-aurora obsidian backdrop with blurred floating orbs,
 * subtle architectural grid, and softly pulsing intersection nodes for rich glassmorphism.
 */
@Composable
fun VanieNeuralGridBackground(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "liquidAurora")
    // Seamless 24s master clock so all integer-harmonic wave flows and star orbits wrap cleanly
    val gridClock by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(24000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "gridClock"
    )
    val liquidDriftA by infiniteTransition.animateFloat(
        initialValue = -0.05f,
        targetValue = 0.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(14000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "liquidDriftA"
    )
    val liquidDriftB by infiniteTransition.animateFloat(
        initialValue = 0.05f,
        targetValue = -0.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(17000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "liquidDriftB"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // Layer 1: Deep dark base + heavier blurred drifting liquid aurora orbs
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .blur(64.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
        ) {
            drawRect(color = VanieVoidBlack)

            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0xFF050714),
                        0.32f to Color(0xFF04050E),
                        0.68f to Color(0xFF030308),
                        1.00f to VanieVoidBlack
                    )
                )
            )

            // Liquid orb 1: deep sapphire-indigo top-right
            val orb1Center = Offset(
                size.width * (0.76f + liquidDriftA),
                size.height * (0.18f - liquidDriftB * 0.6f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VanieAuroraBlueHighlight.copy(alpha = 0.34f),
                        VanieAuroraRoyalBlue.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = orb1Center,
                    radius = size.width * 0.78f
                ),
                radius = size.width * 0.78f,
                center = orb1Center
            )

            // Liquid orb 2: deep royal plum-violet mid-left
            val orb2Center = Offset(
                size.width * (0.16f + liquidDriftB),
                size.height * (0.44f + liquidDriftA * 0.8f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VanieAuroraVioletGlow.copy(alpha = 0.32f),
                        VanieAuroraIndigo.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = orb2Center,
                    radius = size.width * 0.74f
                ),
                radius = size.width * 0.74f,
                center = orb2Center
            )

            // Liquid orb 3: deep midnight indigo-violet bottom-right
            val orb3Center = Offset(
                size.width * (0.82f - liquidDriftA * 0.7f),
                size.height * (0.82f + liquidDriftB * 0.5f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VanieAuroraIndigo.copy(alpha = 0.28f),
                        VanieVioletCore.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = orb3Center,
                    radius = size.width * 0.68f
                ),
                radius = size.width * 0.68f,
                center = orb3Center
            )
        }

        // Layer 2: Crisp dark architectural grid, subtle neural strands, and faint glowing nodes
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 46.dp.toPx()
            val lineStroke = 0.65.dp.toPx()
            val gridAlpha = 0.055f

            var x = step
            val vLines = mutableListOf<Float>()
            while (x < size.width) {
                vLines.add(x)
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.015f),
                            VanieGridLine.copy(alpha = gridAlpha),
                            VanieGridLine.copy(alpha = gridAlpha * 0.85f),
                            VanieGridLine.copy(alpha = 0.015f)
                        )
                    ),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = lineStroke
                )
                x += step
            }

            var y = step
            val hLines = mutableListOf<Float>()
            while (y < size.height) {
                hLines.add(y)
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.015f),
                            VanieGridLine.copy(alpha = gridAlpha),
                            VanieGridLine.copy(alpha = gridAlpha),
                            Color.White.copy(alpha = 0.015f)
                        )
                    ),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = lineStroke
                )
                y += step
            }

            // Live flowing organic neural wave curves along the grid + traveling glow pulse
            val anchorX = vLines.firstOrNull() ?: step
            val strandStroke = 0.9.dp.toPx()
            val tau = (2.0 * PI).toFloat()
            val sway1 = sin(tau * gridClock * 2f) * size.width * 0.045f
            val sway2 = cos(tau * gridClock * 2f) * size.width * 0.040f
            val vertWave = sin(tau * gridClock * 3f) * size.height * 0.024f

            val curve1 = Path().apply {
                moveTo(-20f, size.height * 0.26f + vertWave)
                cubicTo(
                    size.width * 0.22f + sway1, size.height * 0.24f - vertWave,
                    size.width * 0.28f - sway2, size.height * 0.39f + vertWave * 0.8f,
                    anchorX + sway1 * 0.55f, size.height * 0.46f
                )
                cubicTo(
                    -10f + sway2 * 0.6f, size.height * 0.52f - vertWave,
                    size.width * 0.24f + sway1, size.height * 0.62f + vertWave,
                    anchorX - sway2 * 0.4f, size.height * 0.72f
                )
            }
            val curve2 = Path().apply {
                moveTo(-30f, size.height * 0.35f - vertWave)
                cubicTo(
                    size.width * 0.26f - sway2, size.height * 0.31f + vertWave,
                    size.width * 0.30f + sway1, size.height * 0.48f - vertWave * 0.6f,
                    anchorX - sway1 * 0.5f, size.height * 0.54f
                )
                cubicTo(
                    sway1 * 0.7f, size.height * 0.60f + vertWave,
                    size.width * 0.22f - sway2, size.height * 0.69f - vertWave,
                    anchorX + sway2 * 0.45f, size.height * 0.79f
                )
            }
            drawPath(path = curve1, color = Color.White.copy(alpha = 0.055f), style = Stroke(width = strandStroke))
            drawPath(path = curve2, color = VanieSoftLavender.copy(alpha = 0.065f), style = Stroke(width = strandStroke))

            // Traveling luminous energy pulse gliding along the live wave strands
            val curveMeasure = PathMeasure()
            val pulseSegment = Path()
            curveMeasure.setPath(curve1, false)
            if (curveMeasure.length > 0f) {
                val head = ((gridClock * 3f) % 1f) * curveMeasure.length
                val segLen = curveMeasure.length * 0.24f
                pulseSegment.reset()
                if (curveMeasure.getSegment((head - segLen).coerceAtLeast(0f), head, pulseSegment, true)) {
                    drawPath(
                        path = pulseSegment,
                        color = VaniePeriwinkleStart.copy(alpha = 0.24f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
            curveMeasure.setPath(curve2, false)
            if (curveMeasure.length > 0f) {
                val head2 = (1f - ((gridClock * 2f + 0.35f) % 1f)) * curveMeasure.length
                val segLen2 = curveMeasure.length * 0.22f
                pulseSegment.reset()
                if (curveMeasure.getSegment(head2, (head2 + segLen2).coerceAtMost(curveMeasure.length), pulseSegment, true)) {
                    drawPath(
                        path = pulseSegment,
                        color = VanieNeonViolet.copy(alpha = 0.20f),
                        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Live sweeping horizontal wave ribbon drifting gracefully across the grid
            val waveMidY = size.height * (0.42f + 0.08f * sin(tau * gridClock))
            val ribbonPath = Path()
            val ribbonPulse = Path()
            val segments = 36
            for (s in 0..segments) {
                val frac = s.toFloat() / segments
                val px = size.width * frac
                val py = waveMidY +
                    sin(tau * (frac * 1.8f - gridClock * 3f)) * 22.dp.toPx() +
                    cos(tau * (frac * 0.9f + gridClock * 2f)) * 10.dp.toPx()
                if (s == 0) ribbonPath.moveTo(px, py) else ribbonPath.lineTo(px, py)
            }
            drawPath(
                path = ribbonPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        VaniePeriwinkleMid.copy(alpha = 0.09f),
                        VanieNeonViolet.copy(alpha = 0.11f),
                        Color.Transparent
                    )
                ),
                style = Stroke(width = 1.dp.toPx())
            )
            curveMeasure.setPath(ribbonPath, false)
            if (curveMeasure.length > 0f) {
                val rHead = ((gridClock * 4f) % 1f) * curveMeasure.length
                val rTail = (rHead - curveMeasure.length * 0.28f).coerceAtLeast(0f)
                ribbonPulse.reset()
                if (curveMeasure.getSegment(rTail, rHead, ribbonPulse, true)) {
                    drawPath(
                        path = ribbonPulse,
                        color = VaniePeriwinkleStart.copy(alpha = 0.20f),
                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Live grid-traveling twinkling stars moving back-and-forth along H & V grid lines
            if (vLines.isNotEmpty() && hLines.isNotEmpty()) {
                data class GridStarSpec(
                    val isHorizontal: Boolean,
                    val lineIndex: Int,
                    val travelCycles: Int,
                    val travelPhaseOffset: Float,
                    val twinkleCycles: Int,
                    val twinkleOffset: Float,
                    val minSpan: Float,
                    val maxSpan: Float,
                    val tint: Color
                )
                val starSpecs = listOf(
                    GridStarSpec(true, 3.coerceAtMost(hLines.lastIndex), 1, 0.05f, 7, 0.10f, 0.08f, 0.92f, VaniePeriwinkleStart),
                    GridStarSpec(false, (vLines.size - 1).coerceAtLeast(0), 1, 0.32f, 9, 0.35f, 0.10f, 0.88f, VanieNeonViolet),
                    GridStarSpec(true, 6.coerceAtMost(hLines.lastIndex), 2, 0.48f, 6, 0.55f, 0.12f, 0.90f, Color.White),
                    GridStarSpec(false, 1.coerceAtMost(vLines.lastIndex), 1, 0.72f, 8, 0.22f, 0.14f, 0.85f, VanieSoftLavender),
                    GridStarSpec(true, 9.coerceAtMost(hLines.lastIndex), 1, 0.19f, 10, 0.70f, 0.06f, 0.94f, VanieNeonViolet),
                    GridStarSpec(false, (vLines.size / 2).coerceAtLeast(0), 2, 0.61f, 7, 0.84f, 0.12f, 0.90f, VaniePeriwinkleStart),
                    GridStarSpec(true, 12.coerceAtMost(hLines.lastIndex), 1, 0.85f, 9, 0.42f, 0.10f, 0.88f, Color.White),
                    GridStarSpec(false, (vLines.size - 2).coerceAtLeast(0), 1, 0.14f, 11, 0.60f, 0.18f, 0.86f, VanieElectricPurple)
                )

                val glowRadius = 11.dp.toPx()
                val coreRadius = 1.4.dp.toPx()

                for (spec in starSpecs) {
                    val travelWave = 0.5f + 0.5f * sin(tau * (spec.travelCycles * gridClock + spec.travelPhaseOffset))
                    val spanPos = spec.minSpan + (spec.maxSpan - spec.minSpan) * travelWave
                    val cx = if (spec.isHorizontal) size.width * spanPos else vLines[spec.lineIndex]
                    val cy = if (spec.isHorizontal) hLines[spec.lineIndex] else size.height * spanPos

                    val twinkleRaw = 0.5f + 0.5f * sin(tau * (spec.twinkleCycles * gridClock + spec.twinkleOffset))
                    val twinkle = 0.22f + 0.78f * (twinkleRaw * twinkleRaw)
                    val flareLen = (4.5f + 5.5f * twinkle).dp.toPx()

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.42f * twinkle),
                                spec.tint.copy(alpha = 0.30f * twinkle),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = glowRadius * (0.75f + 0.45f * twinkle)
                        ),
                        radius = glowRadius * (0.75f + 0.45f * twinkle),
                        center = Offset(cx, cy)
                    )

                    // Crisp 4-point star glint beams
                    drawLine(
                        color = Color.White.copy(alpha = 0.55f * twinkle),
                        start = Offset(cx - flareLen, cy),
                        end = Offset(cx + flareLen, cy),
                        strokeWidth = 0.8.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.55f * twinkle),
                        start = Offset(cx, cy - flareLen),
                        end = Offset(cx, cy + flareLen),
                        strokeWidth = 0.8.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f * twinkle),
                        radius = coreRadius * (0.85f + 0.35f * twinkle),
                        center = Offset(cx, cy)
                    )
                }
            }
        }
    }
}

/**
 * Isolated dark-blurred frosted liquid caustic backdrop layer.
 * Applies RenderEffect blur to the internal translucent gradient & caustic glow layers
 * while keeping crisp specular refraction highlights and foreground text razor-sharp.
 */
@Composable
fun BoxScope.DarkBlurredGlassLayer(
    topTint: Color,
    bottomTint: Color,
    glowTint: Color,
    glowSecondaryTint: Color = VanieAuroraRoyalBlue.copy(alpha = 0.14f),
    glowCenterFraction: Offset = Offset(0.20f, 0.18f),
    blurRadius: Dp = 18.dp,
    showTopSheen: Boolean = true,
    liquidFrostAlpha: Float = 0.0f,
    shimmerSweepProgress: Float = -1f
) {
    // 1. Blurred frosted liquid depth + caustic plasma orbs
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
                    if (liquidFrostAlpha > 0f) {
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = liquidFrostAlpha),
                                    Color.White.copy(alpha = liquidFrostAlpha * 0.35f),
                                    Color.White.copy(alpha = liquidFrostAlpha * 0.65f)
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height)
                            )
                        )
                    }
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

    // 2. Crisp unblurred specular liquid meniscus + optional arrival glass sheen
    Box(
        modifier = Modifier
            .matchParentSize()
            .zIndex(-0.5f)
            .drawWithCache {
                onDrawBehind {
                    if (showTopSheen) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.03f),
                                    Color.Transparent
                                ),
                                endY = (size.height * 0.38f).coerceAtMost(32.dp.toPx())
                            )
                        )
                    }
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.22f)
                            ),
                            startY = size.height * 0.62f,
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
                                    Color.White.copy(alpha = 0.13f),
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
 * Shared dark-blurred frosted Liquid Glass container with internal blurred caustic depth,
 * smoked obsidian frosting, top specular sheen, and luminous gradient rim.
 */
@Composable
fun LiquidGlassContainer(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    topTint: Color = Color(0xFF0E1328).copy(alpha = 0.84f),
    bottomTint: Color = Color(0xFF04050C).copy(alpha = 0.93f),
    glowTint: Color = VanieNeonViolet.copy(alpha = 0.18f),
    glowSecondaryTint: Color = VanieAuroraRoyalBlue.copy(alpha = 0.14f),
    borderStart: Color = Color.White.copy(alpha = 0.34f),
    borderMid: Color = VaniePeriwinkleStart.copy(alpha = 0.30f),
    borderEnd: Color = Color.White.copy(alpha = 0.10f),
    blurRadius: Dp = 18.dp,
    showTopSheen: Boolean = true,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(shape)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        borderStart,
                        borderMid,
                        borderEnd
                    )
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
            showTopSheen = showTopSheen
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
