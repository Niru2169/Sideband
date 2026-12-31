package com.sideband.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * Animated progress bar whose played segment squiggles smoothly like a sound wave
 * while audio is playing and settles flat when paused.
 *
 * When [onSeekFraction] is provided, renders a thumb and supports tap/drag scrubbing
 * plus optional shaded A–B loop markers.
 */
@Composable
fun SquigglyProgressBar(
    progress: Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
    loopColor: Color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f),
    amplitudeDp: Dp = 3.dp,
    wavelengthDp: Dp = 20.dp,
    strokeWidthDp: Dp = 3.dp,
    loopStartFrac: Float? = null,
    loopEndFrac: Float? = null,
    onSeekFraction: ((Float) -> Unit)? = null,
) {
    val safeProgress = progress.coerceIn(0f, 1f)

    val ampFactor by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "squigglyAmp",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "squigglyPhase")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "squigglyPhaseVal",
    )

    val interactive = onSeekFraction != null
    val baseHeight = if (interactive) 32.dp else (amplitudeDp * 2 + strokeWidthDp + 2.dp)

    val inputModifier = if (onSeekFraction != null) {
        Modifier
            .pointerInput(onSeekFraction) {
                detectTapGestures { offset ->
                    if (size.width > 0) {
                        onSeekFraction((offset.x / size.width).coerceIn(0f, 1f))
                    }
                }
            }
            .pointerInput(onSeekFraction) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) {
                        onSeekFraction((change.position.x / size.width).coerceIn(0f, 1f))
                    }
                }
            }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(baseHeight)
            .then(inputModifier),
    ) {
        val w = size.width
        val centerY = size.height / 2f
        val strokePx = strokeWidthDp.toPx()
        val thumbRadius = if (interactive) (strokePx * 2.2f).coerceAtLeast(6.dp.toPx()) else 0f
        val startX = thumbRadius
        val endX = (w - thumbRadius).coerceAtLeast(startX + 1f)
        val trackW = endX - startX
        val activeX = startX + safeProgress * trackW

        // Optional A-B loop band
        if (loopStartFrac != null && loopEndFrac != null && loopEndFrac > loopStartFrac) {
            val lx = startX + loopStartFrac.coerceIn(0f, 1f) * trackW
            val rx = startX + loopEndFrac.coerceIn(0f, 1f) * trackW
            drawRect(
                color = loopColor,
                topLeft = Offset(lx, 4f),
                size = Size((rx - lx).coerceAtLeast(2f), (size.height - 8f).coerceAtLeast(4f)),
            )
        }

        // Straight inactive track
        if (activeX < endX) {
            drawLine(
                color = inactiveColor,
                start = Offset(activeX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }

        // Squiggly active segment
        if (activeX > startX + 0.5f) {
            val ampPx = amplitudeDp.toPx() * ampFactor
            if (ampPx <= 0.15f) {
                drawLine(
                    color = activeColor,
                    start = Offset(startX, centerY),
                    end = Offset(activeX, centerY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
            } else {
                val wavelengthPx = wavelengthDp.toPx().coerceAtLeast(8f)
                val step = 3f
                val path = Path()
                var x = startX
                val k = (2.0 * PI) / wavelengthPx
                val y0 = centerY + ampPx * sin(k * (x - startX) - phase).toFloat()
                path.moveTo(x, y0)
                while (x < activeX) {
                    x = (x + step).coerceAtMost(activeX)
                    // Gently taper wave near the thumb for a clean connection
                    val distToEnd = activeX - x
                    val taper = (distToEnd / (wavelengthPx * 0.35f)).coerceIn(0f, 1f)
                    val y = centerY + ampPx * taper * sin(k * (x - startX) - phase).toFloat()
                    path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = activeColor,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        // Playhead thumb for interactive bars
        if (interactive) {
            drawCircle(
                color = activeColor,
                radius = thumbRadius,
                center = Offset(activeX, centerY),
            )
        }
    }
}
