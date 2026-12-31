package com.sideband.app.ui.player

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sideband.app.R
import com.sideband.app.audio.piano.PianoSynth
import com.sideband.app.ui.components.HintTooltip

private val WHITE_SEMITONES = intArrayOf(0, 2, 4, 5, 7, 9, 11)
private val WHITE_NAMES = arrayOf("C", "D", "E", "F", "G", "A", "B")
private val BLACK_INFO = listOf(
    Triple(1, 0, "C#"),
    Triple(3, 1, "D#"),
    Triple(6, 3, "F#"),
    Triple(8, 4, "G#"),
    Triple(10, 5, "A#"),
)

/**
 * Collapsible 1-octave multi-touch reference piano keyboard (12 keys: C to B)
 * driven directly by [PianoSynth] with zero audio focus stealing.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PianoKeyboardCard(
    synth: PianoSynth,
    octave: Int,
    showLabels: Boolean,
    volume: Float,
    a4Hz: Int,
    onOctaveChange: (Int) -> Unit,
    onToggleLabels: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activePointers = remember { mutableStateMapOf<Int, Int>() } // pointerId -> midi
    var canvasWidth by remember { mutableFloatStateOf(1f) }
    var canvasHeight by remember { mutableFloatStateOf(1f) }
    val baseMidi = (octave + 1) * 12 // C4 = 60

    val pressedWhite = MaterialTheme.colorScheme.primaryContainer
    val pressedBlack = MaterialTheme.colorScheme.primary
    val borderColor = MaterialTheme.colorScheme.outlineVariant

    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 4.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${stringResource(R.string.player_piano_title)} · A=$a4Hz Hz",
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HintTooltip(hint = "Lower octave") {
                        IconButton(
                            onClick = { onOctaveChange(octave - 1) },
                            enabled = octave > 1,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Octave down", modifier = Modifier.size(18.dp))
                        }
                    }
                    Text("C$octave", style = MaterialTheme.typography.labelLarge)
                    HintTooltip(hint = "Higher octave") {
                        IconButton(
                            onClick = { onOctaveChange(octave + 1) },
                            enabled = octave < 7,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Octave up", modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    FilterChip(
                        selected = showLabels,
                        onClick = onToggleLabels,
                        label = { Text(stringResource(R.string.player_piano_labels), style = MaterialTheme.typography.labelSmall) },
                    )
                    HintTooltip(hint = "Hide piano keyboard") {
                        IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close piano", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            val pressedMidis = activePointers.values.toSet()
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .pointerInteropFilter { event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN,
                            MotionEvent.ACTION_POINTER_DOWN,
                            -> {
                                val idx = event.actionIndex
                                val id = event.getPointerId(idx)
                                val x = event.getX(idx)
                                val y = event.getY(idx)
                                val midi = hitTestKey(x, y, canvasWidth, canvasHeight, baseMidi)
                                activePointers[id] = midi
                                synth.noteOn(midi)
                            }
                            MotionEvent.ACTION_MOVE -> {
                                for (i in 0 until event.pointerCount) {
                                    val id = event.getPointerId(i)
                                    val midi = hitTestKey(event.getX(i), event.getY(i), canvasWidth, canvasHeight, baseMidi)
                                    val prev = activePointers[id]
                                    if (prev != midi) {
                                        if (prev != null) synth.noteOff(prev)
                                        activePointers[id] = midi
                                        synth.noteOn(midi)
                                    }
                                }
                            }
                            MotionEvent.ACTION_POINTER_UP -> {
                                val idx = event.actionIndex
                                val id = event.getPointerId(idx)
                                val prev = activePointers.remove(id)
                                if (prev != null && !activePointers.containsValue(prev)) {
                                    synth.noteOff(prev)
                                }
                            }
                            MotionEvent.ACTION_UP,
                            MotionEvent.ACTION_CANCEL,
                            -> {
                                activePointers.clear()
                                synth.allNotesOff()
                            }
                        }
                        true
                    },
            ) {
                canvasWidth = size.width
                canvasHeight = size.height

                val whiteW = size.width / 7f
                val h = size.height

                val labelPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    textSize = 26f
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = android.graphics.Color.DKGRAY
                }
                val blackLabelPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    textSize = 20f
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = android.graphics.Color.WHITE
                }

                // Draw white keys
                for (i in 0 until 7) {
                    val midi = baseMidi + WHITE_SEMITONES[i]
                    val x = i * whiteW
                    val isDown = midi in pressedMidis
                    drawRoundRect(
                        color = if (isDown) pressedWhite else Color.White,
                        topLeft = Offset(x + 1f, 0f),
                        size = Size(whiteW - 2f, h),
                        cornerRadius = CornerRadius(8f, 8f),
                    )
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(x + 1f, 0f),
                        size = Size(whiteW - 2f, h),
                        cornerRadius = CornerRadius(8f, 8f),
                        style = Stroke(width = 2f),
                    )
                    if (showLabels) {
                        drawContext.canvas.nativeCanvas.drawText(
                            "${WHITE_NAMES[i]}$octave",
                            x + whiteW / 2f,
                            h - 18f,
                            labelPaint,
                        )
                    }
                }

                // Draw black keys
                val blackW = whiteW * 0.62f
                val blackH = h * 0.58f
                for ((semi, afterWhiteIdx, name) in BLACK_INFO) {
                    val midi = baseMidi + semi
                    val x = (afterWhiteIdx + 1) * whiteW - blackW / 2f
                    val isDown = midi in pressedMidis
                    drawRoundRect(
                        color = if (isDown) pressedBlack else Color(0xFF1A1D24),
                        topLeft = Offset(x, 0f),
                        size = Size(blackW, blackH),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                    if (showLabels) {
                        drawContext.canvas.nativeCanvas.drawText(
                            "$name$octave",
                            x + blackW / 2f,
                            blackH - 14f,
                            blackLabelPaint,
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.player_piano_volume),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Slider(
                    value = volume,
                    onValueChange = onVolumeChange,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun hitTestKey(x: Float, y: Float, width: Float, height: Float, baseMidi: Int): Int {
    val whiteW = (width / 7f).coerceAtLeast(1f)
    val blackW = whiteW * 0.62f
    val blackH = height * 0.58f

    if (y <= blackH) {
        for ((semi, afterWhiteIdx, _) in BLACK_INFO) {
            val bx = (afterWhiteIdx + 1) * whiteW - blackW / 2f
            if (x in bx..(bx + blackW)) {
                return baseMidi + semi
            }
        }
    }
    val whiteIdx = (x / whiteW).toInt().coerceIn(0, 6)
    return baseMidi + WHITE_SEMITONES[whiteIdx]
}
