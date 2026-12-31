package com.sideband.app.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sideband.app.audio.player.LoopState
import com.sideband.app.data.db.MarkerEntity
import com.sideband.app.ui.components.HintTooltip
import kotlin.math.abs

/**
 * Zoomable amplitude waveform with playhead scrubbing, A–B loop region shading +
 * draggable A/B handles, tappable timestamped marker pins, and zoom controls
 * with a fixed-width middle slot for the reset-zoom button.
 */
@Composable
fun WaveformView(
    peaks: FloatArray,
    positionMs: Long,
    durationMs: Long,
    loop: LoopState,
    markers: List<MarkerEntity>,
    onSeek: (Long) -> Unit,
    onSetLoopA: (Long) -> Unit,
    onSetLoopB: (Long) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 148.dp,
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var scrollFrac by remember { mutableFloatStateOf(0f) }
    var draggingHandle by remember { mutableStateOf<Char?>(null) }

    val playedColor = MaterialTheme.colorScheme.primary
    val unplayedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val playheadColor = MaterialTheme.colorScheme.secondary
    val loopFill = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f)
    val loopEdge = MaterialTheme.colorScheme.tertiary
    val markerColor = MaterialTheme.colorScheme.error
    val bgColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)

    val playFrac = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val windowWidth = 1f / zoom
    LaunchedEffect(playFrac, zoom) {
        if (draggingHandle == null && zoom > 1.01f) {
            if (playFrac < scrollFrac || playFrac > scrollFrac + windowWidth) {
                scrollFrac = (playFrac - windowWidth * 0.25f).coerceIn(0f, (1f - windowWidth).coerceAtLeast(0f))
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(durationMs, zoom, scrollFrac) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        val nextZoom = (zoom * gestureZoom).coerceIn(1f, 64f)
                        val w = 1f / nextZoom
                        val maxScroll = (1f - w).coerceAtLeast(0f)
                        val panDelta = if (size.width > 0) -(pan.x / size.width) * w else 0f
                        zoom = nextZoom
                        scrollFrac = (scrollFrac + panDelta).coerceIn(0f, maxScroll)
                    }
                }
                .pointerInput(durationMs, zoom, scrollFrac, markers) {
                    detectTapGestures { offset ->
                        if (durationMs <= 0L || size.width <= 0) return@detectTapGestures
                        val w = 1f / zoom
                        val frac = (scrollFrac + (offset.x / size.width) * w).coerceIn(0f, 1f)
                        val tappedMs = (frac * durationMs).toLong()
                        val hitMarker = markers.minByOrNull { m ->
                            val mf = m.positionMs.toFloat() / durationMs
                            val mx = ((mf - scrollFrac) / w) * size.width
                            abs(mx - offset.x)
                        }
                        if (hitMarker != null) {
                            val mf = hitMarker.positionMs.toFloat() / durationMs
                            val mx = ((mf - scrollFrac) / w) * size.width
                            if (abs(mx - offset.x) < 28f) {
                                onSeek(hitMarker.positionMs)
                                return@detectTapGestures
                            }
                        }
                        onSeek(tappedMs)
                    }
                }
                .pointerInput(durationMs, zoom, scrollFrac, loop.aMs, loop.bMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (durationMs <= 0L || size.width <= 0) return@detectHorizontalDragGestures
                            val w = 1f / zoom
                            val aX = loop.aMs?.let { ((it.toFloat() / durationMs - scrollFrac) / w) * size.width }
                            val bX = loop.bMs?.let { ((it.toFloat() / durationMs - scrollFrac) / w) * size.width }
                            draggingHandle = when {
                                aX != null && abs(offset.x - aX) < 36f -> 'A'
                                bX != null && abs(offset.x - bX) < 36f -> 'B'
                                else -> 'P'
                            }
                        },
                        onDragEnd = { draggingHandle = null },
                        onDragCancel = { draggingHandle = null },
                        onHorizontalDrag = { change, _ ->
                            if (durationMs <= 0L || size.width <= 0) return@detectHorizontalDragGestures
                            change.consume()
                            val w = 1f / zoom
                            val frac = (scrollFrac + (change.position.x / size.width) * w).coerceIn(0f, 1f)
                            val ms = (frac * durationMs).toLong()
                            when (draggingHandle) {
                                'A' -> onSetLoopA(ms)
                                'B' -> onSetLoopB(ms)
                                else -> onSeek(ms)
                            }
                        },
                    )
                },
        ) {
            val w = size.width
            val h = size.height
            val centerY = h / 2f
            val visWidth = 1f / zoom

            if (durationMs > 0L && loop.aMs != null && loop.bMs != null && loop.bMs > loop.aMs) {
                val aFrac = loop.aMs.toFloat() / durationMs
                val bFrac = loop.bMs.toFloat() / durationMs
                val aX = (((aFrac - scrollFrac) / visWidth) * w).coerceIn(0f, w)
                val bX = (((bFrac - scrollFrac) / visWidth) * w).coerceIn(0f, w)
                if (bX > aX) {
                    drawRect(
                        color = loopFill,
                        topLeft = Offset(aX, 0f),
                        size = Size(bX - aX, h),
                    )
                }
            }

            val peakPairs = peaks.size / 2
            if (peakPairs > 0) {
                val barWidth = 3f
                val step = 5f
                val bars = (w / step).toInt().coerceAtLeast(1)
                val startPair = (scrollFrac * peakPairs).toInt().coerceIn(0, peakPairs - 1)
                val endPair = ((scrollFrac + visWidth) * peakPairs).toInt().coerceIn(startPair + 1, peakPairs)
                val span = (endPair - startPair).coerceAtLeast(1)

                for (b in 0 until bars) {
                    val i0 = startPair + (b.toLong() * span / bars).toInt()
                    val i1 = (startPair + ((b + 1).toLong() * span / bars).toInt()).coerceIn(i0 + 1, endPair)
                    var minV = 0f
                    var maxV = 0f
                    for (i in i0 until i1) {
                        val lo = peaks[i * 2]
                        val hi = peaks[i * 2 + 1]
                        if (lo < minV) minV = lo
                        if (hi > maxV) maxV = hi
                    }
                    val x = b * step + step / 2f
                    val barFrac = scrollFrac + (x / w) * visWidth
                    val color = if (barFrac <= playFrac) playedColor else unplayedColor
                    val topY = (centerY - maxV * centerY * 0.85f).coerceIn(4f, centerY - 2f)
                    val botY = (centerY - minV * centerY * 0.85f).coerceIn(centerY + 2f, h - 4f)
                    drawLine(
                        color = color,
                        start = Offset(x, topY),
                        end = Offset(x, botY),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round,
                    )
                }
            }

            if (durationMs > 0L) {
                for (m in markers) {
                    val mf = m.positionMs.toFloat() / durationMs
                    if (mf < scrollFrac || mf > scrollFrac + visWidth) continue
                    val x = ((mf - scrollFrac) / visWidth) * w
                    drawLine(
                        color = markerColor.copy(alpha = 0.7f),
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 2f,
                    )
                    drawCircle(
                        color = markerColor,
                        radius = 6f,
                        center = Offset(x, 10f),
                    )
                }
            }

            if (durationMs > 0L) {
                loop.aMs?.let { a ->
                    val af = a.toFloat() / durationMs
                    if (af in scrollFrac..(scrollFrac + visWidth)) {
                        val x = ((af - scrollFrac) / visWidth) * w
                        drawLine(loopEdge, Offset(x, 0f), Offset(x, h), strokeWidth = 4f)
                        drawCircle(loopEdge, radius = 8f, center = Offset(x, h - 10f))
                    }
                }
                loop.bMs?.let { b ->
                    val bf = b.toFloat() / durationMs
                    if (bf in scrollFrac..(scrollFrac + visWidth)) {
                        val x = ((bf - scrollFrac) / visWidth) * w
                        drawLine(loopEdge, Offset(x, 0f), Offset(x, h), strokeWidth = 4f)
                        drawCircle(loopEdge, radius = 8f, center = Offset(x, h - 10f))
                    }
                }
            }

            if (playFrac in scrollFrac..(scrollFrac + visWidth)) {
                val px = ((playFrac - scrollFrac) / visWidth) * w
                drawLine(
                    color = playheadColor,
                    start = Offset(px, 0f),
                    end = Offset(px, h),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round,
                )
            }
        }

        // Zoom controls with fixed-width middle slot so '-' and '+' never shift when Reset hides
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HintTooltip(hint = "Zoom out waveform") {
                FilledTonalIconButton(
                    onClick = {
                        zoom = (zoom / 2f).coerceAtLeast(1f)
                        val w = 1f / zoom
                        scrollFrac = scrollFrac.coerceIn(0f, (1f - w).coerceAtLeast(0f))
                    },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(16.dp))
                }
            }

            // Reserved fixed slot for the reset-zoom button (keeps '-' and '+' at static positions)
            Box(
                modifier = Modifier
                    .width(54.dp)
                    .height(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = zoom > 1.05f,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    HintTooltip(hint = "Reset zoom to 1×") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            onClick = {
                                zoom = 1f
                                scrollFrac = 0f
                            },
                            modifier = Modifier.height(26.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = "Reset zoom",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = "${if (zoom >= 10f) "${zoom.toInt()}" else "%.1f".format(zoom)}×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }
            }

            HintTooltip(hint = "Zoom in waveform") {
                FilledTonalIconButton(
                    onClick = {
                        val next = (zoom * 2f).coerceAtMost(64f)
                        val w = 1f / next
                        zoom = next
                        scrollFrac = (playFrac - w / 2f).coerceIn(0f, (1f - w).coerceAtLeast(0f))
                    },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
