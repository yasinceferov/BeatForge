package com.beatforge.studio.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Waves
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import com.beatforge.studio.model.TrackType

fun trackIcon(type: TrackType): ImageVector = when (type) {
    TrackType.DRUMS -> Icons.Filled.Album
    TrackType.SYNTH_LEAD -> Icons.Filled.Piano
    TrackType.SYNTH_BASS -> Icons.Filled.GraphicEq
    TrackType.PAD -> Icons.Filled.Waves
    TrackType.SAMPLER -> Icons.Filled.Mic
}

private val noteNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

fun noteName(pitch: Int): String = noteNames[((pitch % 12) + 12) % 12] + (pitch / 12 - 1)

fun isBlackKey(pitch: Int): Boolean = when (((pitch % 12) + 12) % 12) { 1, 3, 6, 8, 10 -> true; else -> false }

fun textPaint(sizePx: Float, color: Color, bold: Boolean = false): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = sizePx
    this.color = color.toArgb()
    typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
}

fun DrawScope.drawLabel(text: String, x: Float, y: Float, paint: Paint) {
    drawIntoCanvas { it.nativeCanvas.drawText(text, x, y, paint) }
}

/** Snap value label for the toolbar. */
fun snapLabel(steps: Int): String = when (steps) { 4 -> "1/4"; 2 -> "1/8"; else -> "1/16" }

/** Plain mutable holder for values read inside long-lived gesture lambdas. */
class FloatRef(var value: Float)
