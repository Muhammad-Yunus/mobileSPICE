package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ProbeChannel
import com.example.model.ProbeMode
import com.example.model.SimulationFrame
import com.example.ui.EngineeringFormat
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.MatteBorder
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.ScopeGridAxis
import com.example.ui.theme.ScopeGridLine
import com.example.ui.theme.ScopeTooltipBg
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun OscilloscopeCanvas(
    frame: SimulationFrame?,
    probes: List<ProbeChannel>,
    focusedChannelIndex: Int,
    isDigitalTimeline: Boolean,
    cursorNormX: Float,
    onCursorChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .background(MatteBackground)
            .testTag("oscilloscope_canvas")
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val norm = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onCursorChange(norm)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val norm = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onCursorChange(norm)
                }
            }
    ) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }
        val labelMarginPx = if (isDigitalTimeline) with(LocalDensity.current) { 54.dp.toPx() } else 0f

        val timeSamples = frame?.timeSamples
        val sampleCount = timeSamples?.size ?: 0
        val cursorIdx = if (sampleCount > 1) {
            (cursorNormX * (sampleCount - 1)).roundToInt().coerceIn(0, sampleCount - 1)
        } else 0

        val cursorTime = if (timeSamples != null && cursorIdx < timeSamples.size) {
            timeSamples[cursorIdx]
        } else 0.0

        val focusedProbe = probes.find { it.channelIndex == focusedChannelIndex } ?: probes.firstOrNull()
        val focusedSamples = if (focusedProbe != null) frame?.channelSamples?.get(focusedProbe.channelIndex) else null
        val cursorVoltage = if (focusedSamples != null && cursorIdx < focusedSamples.size) {
            focusedSamples[cursorIdx]
        } else 0.0

        // Compute independent Y ranges for VOLTAGE and CURRENT probes so mA traces never flatten next to Volt traces
        var rawVMin = Double.POSITIVE_INFINITY
        var rawVMax = Double.NEGATIVE_INFINITY
        var rawIMin = Double.POSITIVE_INFINITY
        var rawIMax = Double.NEGATIVE_INFINITY
        if (!isDigitalTimeline && frame != null) {
            for (probe in probes) {
                val arr = frame.channelSamples[probe.channelIndex] ?: continue
                for (v in arr) {
                    if (!v.isFinite()) continue
                    if (probe.mode == ProbeMode.CURRENT) {
                        if (v < rawIMin) rawIMin = v
                        if (v > rawIMax) rawIMax = v
                    } else {
                        if (v < rawVMin) rawVMin = v
                        if (v > rawVMax) rawVMax = v
                    }
                }
            }
        }
        val hasVoltage = rawVMin.isFinite() && rawVMax.isFinite()
        val hasCurrent = rawIMin.isFinite() && rawIMax.isFinite()

        if (hasVoltage && hasCurrent && rawVMin >= -0.02 && rawIMin < -0.0005 && rawVMax > 0.0) {
            // Align unipolar source 0V baseline with bipolar ±mA 0A centerline
            rawVMin = -rawVMax
        }
        if (!hasVoltage) {
            rawVMin = -1.0
            rawVMax = 5.0
        }
        if (!hasCurrent) {
            rawIMin = -0.01
            rawIMax = 0.01
        }
        val vSpan = max(0.05, rawVMax - rawVMin)
        val vPad = vSpan * 0.18
        val vMin = rawVMin - vPad
        val vMax = rawVMax + vPad

        val iSpan = max(1e-3, rawIMax - rawIMin)
        val iPad = iSpan * 0.18
        val iMin = rawIMin - iPad
        val iMax = rawIMax + iPad

        val focusedIsCurrent = focusedProbe?.mode == ProbeMode.CURRENT
        val yMin = if (focusedIsCurrent) iMin else vMin
        val yMax = if (focusedIsCurrent) iMax else vMax

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val plotLeft = labelMarginPx
            val plotW = (w - plotLeft).coerceAtLeast(10f)
            val cols = 8
            val rows = if (isDigitalTimeline) max(4, probes.size) else 5

            // Matte grid lines
            for (c in 0..cols) {
                val x = plotLeft + (plotW * c / cols)
                val isCenter = c == cols / 2
                drawLine(
                    color = if (isCenter) ScopeGridAxis else ScopeGridLine,
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = if (isCenter) 1.2.dp.toPx() else 0.8.dp.toPx()
                )
            }
            for (r in 0..rows) {
                val y = h * r / rows
                drawLine(
                    color = ScopeGridLine,
                    start = Offset(plotLeft, y),
                    end = Offset(w, y),
                    strokeWidth = 0.8.dp.toPx()
                )
            }

            // 0V / 0A reference dashed line in analog mode if 0 is within focused range
            if (!isDigitalTimeline && yMin < 0.0 && yMax > 0.0) {
                val zeroNorm = ((yMax - 0.0) / (yMax - yMin)).toFloat().coerceIn(0f, 1f)
                val zeroY = zeroNorm * h
                drawLine(
                    color = ScopeGridAxis,
                    start = Offset(plotLeft, zeroY),
                    end = Offset(w, zeroY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                )
            }

            // Cursor vertical crosshair line
            val cursorScreenX = plotLeft + (cursorNormX * plotW)
            drawLine(
                color = MatteBorder,
                start = Offset(cursorScreenX, 0f),
                end = Offset(cursorScreenX, h),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            )

            // Draw Waveforms (crisp 1.5dp matte curves, zero neon glow)
            if (frame != null && sampleCount > 1) {
                if (isDigitalTimeline) {
                    val laneCount = max(1, probes.size)
                    val laneHeight = h / laneCount
                    probes.forEachIndexed { laneIdx, probe ->
                        val arr = frame.channelSamples[probe.channelIndex] ?: return@forEachIndexed
                        val laneTop = laneIdx * laneHeight + laneHeight * 0.18f
                        val laneBottom = (laneIdx + 1) * laneHeight - laneHeight * 0.18f
                        var laneMin = Double.POSITIVE_INFINITY
                        var laneMax = Double.NEGATIVE_INFINITY
                        for (v in arr) {
                            if (v < laneMin) laneMin = v
                            if (v > laneMax) laneMax = v
                        }
                        val threshold = if (laneMax - laneMin > 0.4) 0.5 * (laneMax + laneMin) else 1.5
                        val path = Path()
                        for (i in arr.indices) {
                            val x = plotLeft + (i.toFloat() / (arr.size - 1)) * plotW
                            val isHigh = arr[i] >= threshold
                            val y = if (isHigh) laneTop else laneBottom
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = probe.color,
                            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Miter)
                        )
                        if (probe.channelIndex == focusedChannelIndex && cursorIdx < arr.size) {
                            val dotY = if (arr[cursorIdx] >= threshold) laneTop else laneBottom
                            drawCircle(
                                color = MatteBackground,
                                radius = 5.dp.toPx(),
                                center = Offset(cursorScreenX, dotY)
                            )
                            drawCircle(
                                color = probe.color,
                                radius = 3.5.dp.toPx(),
                                center = Offset(cursorScreenX, dotY)
                            )
                        }
                    }
                } else {
                    // Draw unfocused probes first, focused probe on top
                    val orderedProbes = probes.sortedBy { if (it.channelIndex == focusedChannelIndex) 1 else 0 }
                    for (probe in orderedProbes) {
                        val arr = frame.channelSamples[probe.channelIndex] ?: continue
                        if (arr.size < 2) continue
                        val pMin = if (probe.mode == ProbeMode.CURRENT) iMin else vMin
                        val pMax = if (probe.mode == ProbeMode.CURRENT) iMax else vMax
                        val path = Path()
                        for (i in arr.indices) {
                            val x = plotLeft + (i.toFloat() / (arr.size - 1)) * plotW
                            val normY = ((pMax - arr[i]) / (pMax - pMin)).toFloat().coerceIn(0f, 1f)
                            val y = normY * h
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val isFocused = probe.channelIndex == focusedChannelIndex
                        drawPath(
                            path = path,
                            color = probe.color.copy(alpha = if (isFocused) 1f else 0.88f),
                            style = Stroke(
                                width = 1.7.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    // Cursor dot on focused waveform with crisp thin outer ring
                    if (focusedProbe != null && focusedSamples != null && cursorIdx < focusedSamples.size) {
                        val normY = ((yMax - focusedSamples[cursorIdx]) / (yMax - yMin)).toFloat().coerceIn(0f, 1f)
                        val dotY = normY * h
                        drawCircle(
                            color = TextPrimary.copy(alpha = 0.85f),
                            radius = 4.6.dp.toPx(),
                            center = Offset(cursorScreenX, dotY)
                        )
                        drawCircle(
                            color = focusedProbe.color,
                            radius = 3.2.dp.toPx(),
                            center = Offset(cursorScreenX, dotY)
                        )
                    }
                }
            }
        }

        // Digital lane left-margin labels (CLK, Q0, Q1, Q2/Q3)
        if (isDigitalTimeline && probes.isNotEmpty()) {
            val laneHeightDp = maxHeight / probes.size
            probes.forEachIndexed { idx, probe ->
                val shortLabel = probe.name.substringBefore(" ")
                Text(
                    text = shortLabel,
                    color = if (probe.channelIndex == focusedChannelIndex) TextPrimary else TextSecondary,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .offset(x = 6.dp, y = laneHeightDp * idx + laneHeightDp / 2 - 8.dp)
                )
            }
        }

        // Floating Dark Pill Tooltip following cursor
        if (focusedProbe != null && frame != null) {
            val tooltipText = if (isDigitalTimeline) {
                val stateStr = if (cursorVoltage >= 1.5) "HIGH" else "LOW"
                val shortName = focusedProbe.name.substringBefore(" ")
                "t = ${EngineeringFormat.formatTime(cursorTime)}  |  $shortName = $stateStr"
            } else if (focusedProbe.mode == ProbeMode.CURRENT) {
                "t = ${EngineeringFormat.formatTime(cursorTime)}  |  I = ${EngineeringFormat.formatCurrentSigned(cursorVoltage)}"
            } else {
                "t = ${EngineeringFormat.formatTime(cursorTime)}  |  V = ${EngineeringFormat.formatVoltageSigned(cursorVoltage)}"
            }

            val plotLeft = labelMarginPx
            val plotW = (widthPx - plotLeft).coerceAtLeast(10f)
            val targetX = (plotLeft + cursorNormX * plotW).roundToInt()
            val estWidthPx = with(LocalDensity.current) { 176.dp.toPx() }.roundToInt()
            val clampedX = (targetX - estWidthPx / 2).coerceIn(8, (widthPx.roundToInt() - estWidthPx - 8).coerceAtLeast(8))

            val dotNormY = if (!isDigitalTimeline && focusedSamples != null && cursorIdx < focusedSamples.size) {
                ((yMax - focusedSamples[cursorIdx]) / (yMax - yMin)).toFloat().coerceIn(0.15f, 0.9f)
            } else 0.35f
            val targetY = ((dotNormY * heightPx) - with(LocalDensity.current) { 42.dp.toPx() })
                .roundToInt()
                .coerceIn(6, (heightPx * 0.65f).roundToInt().coerceAtLeast(10))

            Box(
                modifier = Modifier
                    .offset { IntOffset(clampedX, targetY) }
                    .background(ScopeTooltipBg, RoundedCornerShape(8.dp))
                    .border(1.dp, MatteBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = tooltipText,
                    color = TextPrimary,
                    fontFamily = PlusJakartaSansFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
