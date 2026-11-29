package com.beatforge.studio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatforge.studio.ui.theme.Studio
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Studio knob drawn on Canvas. Vertical drag (or horizontal) changes the value,
 * double tap resets to [default]. The value is shown highlighted while turning.
 */
@Composable
fun Knob(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    steps: Int = 0,
    default: Float = range.start,
    color: Color = Studio.Accent,
    onStart: () -> Unit = {},
    format: (Float) -> String = { String.format("%.2f", it) }
) {
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onChange)
    val currentOnStart by rememberUpdatedState(onStart)
    var dragging by remember { mutableStateOf(false) }
    var acc by remember { mutableFloatStateOf(0f) }
    val span = range.endInclusive - range.start
    val norm = if (span == 0f) 0f else ((value - range.start) / span).coerceIn(0f, 1f)

    fun quantize(v: Float): Float {
        val c = v.coerceIn(range.start, range.endInclusive)
        if (steps <= 0) return c
        val stepSize = span / steps
        return range.start + ((c - range.start) / stepSize).roundToInt() * stepSize
    }

    Column(modifier = modifier.width(size + 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .pointerInput(range, steps) {
                    detectDragGestures(
                        onDragStart = { dragging = true; acc = currentValue; currentOnStart() },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false }
                    ) { change, drag ->
                        change.consume()
                        acc = (acc + (-drag.y + drag.x * 0.5f) / 220f * span).coerceIn(range.start, range.endInclusive)
                        val q = quantize(acc)
                        if (q != currentValue) currentOnChange(q)
                    }
                }
                .pointerInput(default) {
                    detectTapGestures(onDoubleTap = { currentOnStart(); currentOnChange(default) })
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(size)) {
                val stroke = this.size.minDimension * 0.09f
                val r = this.size.minDimension / 2f - stroke
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val topLeft = Offset(center.x - r, center.y - r)
                val arcSize = Size(r * 2, r * 2)
                drawArc(Studio.Divider, 135f, 270f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                drawArc(color, 135f, 270f * norm, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                val bodyR = r - stroke * 1.2f
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFF3A414D), Color(0xFF1E2229)), center, bodyR),
                    bodyR, center
                )
                drawCircle(Color(0xFF0E1013), bodyR, center, style = Stroke(1.5f))
                val angle = Math.toRadians((135f + 270f * norm).toDouble())
                val p1 = Offset(center.x + cos(angle).toFloat() * bodyR * 0.25f, center.y + sin(angle).toFloat() * bodyR * 0.25f)
                val p2 = Offset(center.x + cos(angle).toFloat() * bodyR * 0.85f, center.y + sin(angle).toFloat() * bodyR * 0.85f)
                drawLine(if (dragging) color else Studio.Text, p1, p2, strokeWidth = stroke * 0.7f, cap = StrokeCap.Round)
            }
        }
        Text(
            text = format(value),
            color = if (dragging) color else Studio.Text,
            fontSize = if (dragging) 12.sp else 11.sp,
            fontWeight = if (dragging) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
        Text(label, color = Studio.TextDim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Segmented stereo VU meter: green -> yellow -> red. */
@Composable
fun VuMeter(left: Float, right: Float, modifier: Modifier = Modifier, segments: Int = 18, vertical: Boolean = true) {
    Canvas(modifier) {
        val channels = floatArrayOf(left, right)
        val gap = 2f
        if (vertical) {
            val colW = (size.width - gap) / 2f
            val segH = (size.height - gap * (segments - 1)) / segments
            for (c in 0..1) {
                val lit = (channels[c].coerceIn(0f, 1f) * segments).roundToInt()
                for (s in 0 until segments) {
                    val frac = s / (segments - 1f)
                    val col = segColor(frac)
                    val y = size.height - (s + 1) * segH - s * gap
                    drawRect(
                        if (s < lit) col else col.copy(alpha = 0.12f),
                        Offset(c * (colW + gap), y), Size(colW, segH)
                    )
                }
            }
        } else {
            val rowH = (size.height - gap) / 2f
            val segW = (size.width - gap * (segments - 1)) / segments
            for (c in 0..1) {
                val lit = (channels[c].coerceIn(0f, 1f) * segments).roundToInt()
                for (s in 0 until segments) {
                    val col = segColor(s / (segments - 1f))
                    drawRect(
                        if (s < lit) col else col.copy(alpha = 0.12f),
                        Offset(s * (segW + gap), c * (rowH + gap)), Size(segW, rowH)
                    )
                }
            }
        }
    }
}

private fun segColor(frac: Float): Color = when {
    frac < 0.65f -> Studio.Green
    frac < 0.87f -> Studio.Yellow
    else -> Studio.Red
}

/** Waveform from a peak envelope with optional start/end region shading. */
@Composable
fun WaveformView(
    peaks: FloatArray?,
    modifier: Modifier = Modifier,
    color: Color = Studio.Accent,
    start: Float = 0f,
    end: Float = 1f,
    reverse: Boolean = false
) {
    Canvas(modifier.background(Studio.Background)) {
        val mid = size.height / 2f
        drawLine(Studio.Divider, Offset(0f, mid), Offset(size.width, mid), 1f)
        val p = peaks ?: return@Canvas
        if (p.isEmpty()) return@Canvas
        val n = p.size
        val w = size.width / n
        for (i in 0 until n) {
            val idx = if (reverse) n - 1 - i else i
            val h = p[idx] * mid * 0.95f
            val x = i * w
            val frac = i / n.toFloat()
            val inside = frac >= start && frac <= end
            drawLine(
                if (inside) color else color.copy(alpha = 0.25f),
                Offset(x, mid - h), Offset(x, mid + h), strokeWidth = maxOf(1f, w * 0.8f)
            )
        }
        if (start > 0f) drawRect(Color.Black.copy(alpha = 0.45f), Offset.Zero, Size(size.width * start, size.height))
        if (end < 1f) drawRect(Color.Black.copy(alpha = 0.45f), Offset(size.width * end, 0f), Size(size.width * (1 - end), size.height))
    }
}

/** Small square studio button (M / S / tools). */
@Composable
fun StudioToggle(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = Studio.Accent,
    width: Dp = 26.dp,
    height: Dp = 22.dp
) {
    Box(
        modifier
            .size(width, height)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) activeColor else Studio.Card)
            .border(1.dp, if (active) activeColor else Studio.Divider, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (active) Color.Black else Studio.Text, maxLines = 1)
    }
}

/** Module card used in the rack. */
@Composable
fun ModuleCard(title: String, modifier: Modifier = Modifier, accent: Color = Studio.Accent, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Studio.Card)
            .border(1.dp, Studio.Divider, RoundedCornerShape(8.dp))
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(accent))
            Spacer(Modifier.width(6.dp))
            Text(title.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Studio.TextDim, letterSpacing = 1.sp)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

/** Horizontal thin slider drawn on Canvas (used for track volume and velocity). */
@Composable
fun MiniSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Studio.Accent,
    onStart: () -> Unit = {}
) {
    val currentOnChange by rememberUpdatedState(onChange)
    val currentOnStart by rememberUpdatedState(onStart)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(14.dp)
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    currentOnStart()
                    currentOnChange((o.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { o ->
                    currentOnStart()
                    currentOnChange((o.x / size.width).coerceIn(0f, 1f))
                }) { change, _ ->
                    change.consume()
                    currentOnChange((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
    ) {
        val h = size.height
        drawRoundRect(Studio.Background, Offset(0f, h * 0.3f), Size(size.width, h * 0.4f), androidx.compose.ui.geometry.CornerRadius(h * 0.2f))
        drawRoundRect(color, Offset(0f, h * 0.3f), Size(size.width * value.coerceIn(0f, 1f), h * 0.4f), androidx.compose.ui.geometry.CornerRadius(h * 0.2f))
        drawCircle(Studio.Text, h * 0.38f, Offset(size.width * value.coerceIn(0f, 1f), h / 2f))
    }
}
