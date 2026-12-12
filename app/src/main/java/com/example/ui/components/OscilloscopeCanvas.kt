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
    isStackedLanes: Boolean = false,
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
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val stackedMode = !isDigitalTimeline && isStackedLanes && probes.isNotEmpty()
        val labelMarginPx = when {
            isDigitalTimeline -> with(density) { 54.dp.toPx() }
            stackedMode -> with(density) { 42.dp.toPx() }
            else -> 0f
        }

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
        val vPad = if (hasVoltage && hasCurrent) vSpan * 0.06 else vSpan * 0.18
        val vMin = rawVMin - vPad
        val vMax = rawVMax + vPad

        val iSpan = max(1e-3, rawIMax - rawIMin)
        val iPad = vPad.let { iSpan * 0.18 }
        val iMin = rawIMin - iPad
        val iMax = rawIMax + iPad

        val focusedIsCurrent = focusedProbe?.mode == ProbeMode.CURRENT
        val yMin = if (focusedIsCurrent) iMin else vMin
        val yMax = if (focusedIsCurrent) iMax else vMax

        data class StackedLaneBounds(
            val plotMin: Double,
            val plotMax: Double,
            val topLabel: String,
            val botLabel: String,
            val isBipolar: Boolean
        )

        val stackedBounds: List<StackedLaneBounds> = if (stackedMode) {
            val globalBipolarV = hasVoltage && rawVMin < -0.05
            val globalAbsV = max(kotlin.math.abs(rawVMin), kotlin.math.abs(rawVMax)).coerceAtLeast(0.5)
            val globalScaleV = niceTickLimit(globalAbsV)

            probes.map { probe ->
                val arr = frame?.channelSamples?.get(probe.channelIndex)
                var pMin = Double.POSITIVE_INFINITY
                var pMax = Double.NEGATIVE_INFINITY
                if (arr != null) {
                    for (v in arr) {
                        if (!v.isFinite()) continue
                        if (v < pMin) pMin = v
                        if (v > pMax) pMax = v
                    }
                }
                if (!pMin.isFinite() || !pMax.isFinite()) {
                    pMin = -1.0
                    pMax = 5.0
                }
                if (probe.mode == ProbeMode.CURRENT) {
                    val absMax = max(kotlin.math.abs(pMin), kotlin.math.abs(pMax)).coerceAtLeast(1e-3)
                    StackedLaneBounds(
                        plotMin = -absMax * 1.12,
                        plotMax = absMax * 1.12,
                        topLabel = formatAxisTick(absMax, ProbeMode.CURRENT),
                        botLabel = formatAxisTick(-absMax, ProbeMode.CURRENT),
                        isBipolar = true
                    )
                } else if (globalBipolarV) {
                    val laneAbs = max(kotlin.math.abs(pMin), kotlin.math.abs(pMax)).coerceAtLeast(0.1)
                    val tickVal = if (globalScaleV / laneAbs > 6.0) niceTickLimit(laneAbs) else globalScaleV
                    StackedLaneBounds(
                        plotMin = -tickVal,
                        plotMax = tickVal,
                        topLabel = formatAxisTick(tickVal, ProbeMode.VOLTAGE),
                        botLabel = formatAxisTick(-tickVal, ProbeMode.VOLTAGE),
                        isBipolar = true
                    )
                } else {
                    val topTick = niceTickLimit(pMax.coerceAtLeast(0.5))
                    val plotTop = max(topTick, pMax * 1.04)
                    StackedLaneBounds(
                        plotMin = 0.0,
                        plotMax = plotTop,
                        topLabel = formatAxisTick(topTick, ProbeMode.VOLTAGE),
                        botLabel = "0 V",
                        isBipolar = false
                    )
                }
            }
        } else emptyList()

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val plotLeft = labelMarginPx
            val plotW = (w - plotLeft).coerceAtLeast(10f)
            val cols = 8
            val rows = when {
                isDigitalTimeline -> max(4, probes.size)
                stackedMode -> max(1, probes.size)
                else -> 5
            }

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
                    color = if (stackedMode && r in 1 until rows) ScopeGridAxis.copy(alpha = 0.7f) else ScopeGridLine,
                    start = Offset(plotLeft, y),
                    end = Offset(w, y),
                    strokeWidth = if (stackedMode && r in 1 until rows) 1.dp.toPx() else 0.8.dp.toPx()
                )
            }

            // 0V / 0A reference dashed line
            if (stackedMode) {
                val laneH = h / max(1, probes.size)
                stackedBounds.forEachIndexed { idx, lb ->
                    if (lb.isBipolar) {
                        val zeroY = idx * laneH + laneH * 0.5f
                        drawLine(
                            color = ScopeGridAxis.copy(alpha = 0.55f),
                            start = Offset(plotLeft, zeroY),
                            end = Offset(w, zeroY),
                            strokeWidth = 0.9.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                        )
                    }
                }
            } else if (!isDigitalTimeline && yMin < 0.0 && yMax > 0.0) {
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

            // Draw Waveforms (crisp matte curves, zero neon glow)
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
                } else if (stackedMode) {
                    val laneCount = max(1, probes.size)
                    val laneHeight = h / laneCount
                    val padFrac = 0.13f
                    probes.forEachIndexed { laneIdx, probe ->
                        val arr = frame.channelSamples[probe.channelIndex] ?: return@forEachIndexed
                        if (arr.size < 2) return@forEachIndexed
                        val lb = stackedBounds[laneIdx]
                        val laneTop = laneIdx * laneHeight + laneHeight * padFrac
                        val laneBottom = (laneIdx + 1) * laneHeight - laneHeight * padFrac
                        val laneSpanY = (laneBottom - laneTop).coerceAtLeast(4f)
                        val spanV = (lb.plotMax - lb.plotMin).coerceAtLeast(1e-6)

                        val path = Path()
                        for (i in arr.indices) {
                            val x = plotLeft + (i.toFloat() / (arr.size - 1)) * plotW
                            val normY = ((lb.plotMax - arr[i]) / spanV).toFloat().coerceIn(-0.08f, 1.08f)
                            val y = laneTop + normY * laneSpanY
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val isFocused = probe.channelIndex == focusedChannelIndex
                        drawPath(
                            path = path,
                            color = probe.color.copy(alpha = if (isFocused) 1f else 0.90f),
                            style = Stroke(
                                width = 1.65.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                        if (isFocused && cursorIdx < arr.size) {
                            val normY = ((lb.plotMax - arr[cursorIdx]) / spanV).toFloat().coerceIn(0f, 1f)
                            val dotY = laneTop + normY * laneSpanY
                            drawCircle(
                                color = TextPrimary.copy(alpha = 0.85f),
                                radius = 4.4.dp.toPx(),
                                center = Offset(cursorScreenX, dotY)
                            )
                            drawCircle(
                                color = probe.color,
                                radius = 3.0.dp.toPx(),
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

        // Stacked analog lane left-margin Y-tick labels (e.g., 10 V / -10 V, 4 V / 0 V, 1 V / -1 V)
        if (stackedMode) {
            val laneHeightDp = maxHeight / probes.size
            stackedBounds.forEachIndexed { idx, lb ->
                val probe = probes[idx]
                val labelColor = if (probe.channelIndex == focusedChannelIndex) TextPrimary else TextSecondary
                val laneTopDp = laneHeightDp * idx
                val padDp = laneHeightDp * 0.10f
                val botOffsetDp = (laneTopDp + laneHeightDp - padDp - 11.dp).coerceAtLeast(laneTopDp + 12.dp)
                Text(
                    text = lb.topLabel,
                    color = labelColor,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.offset(x = 4.dp, y = laneTopDp + padDp)
                )
                Text(
                    text = lb.botLabel,
                    color = labelColor,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.offset(x = 4.dp, y = botOffsetDp)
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
            val estWidthPx = with(density) { 176.dp.toPx() }.roundToInt()
            val clampedX = (targetX - estWidthPx / 2).coerceIn(8, (widthPx.roundToInt() - estWidthPx - 8).coerceAtLeast(8))

            val dotPxY = if (stackedMode && focusedSamples != null && cursorIdx < focusedSamples.size) {
                val laneIdx = probes.indexOfFirst { it.channelIndex == focusedProbe.channelIndex }.coerceAtLeast(0)
                val laneH = heightPx / max(1, probes.size)
                val lb = stackedBounds.getOrNull(laneIdx)
                if (lb != null) {
                    val laneTop = laneIdx * laneH + laneH * 0.13f
                    val laneSpan = (laneH * 0.74f).coerceAtLeast(4f)
                    val normY = ((lb.plotMax - focusedSamples[cursorIdx]) / (lb.plotMax - lb.plotMin).coerceAtLeast(1e-6))
                        .toFloat().coerceIn(0f, 1f)
                    laneTop + normY * laneSpan
                } else heightPx * 0.35f
            } else if (!isDigitalTimeline && focusedSamples != null && cursorIdx < focusedSamples.size) {
                val dotNormY = ((yMax - focusedSamples[cursorIdx]) / (yMax - yMin)).toFloat().coerceIn(0.15f, 0.9f)
                dotNormY * heightPx
            } else heightPx * 0.35f
            val targetY = (dotPxY - with(density) { 42.dp.toPx() })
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

private fun niceTickLimit(rawAbs: Double): Double {
    return when {
        rawAbs <= 0.52 -> 0.5
        rawAbs <= 1.15 -> 1.0
        rawAbs <= 2.2 -> 2.0
        rawAbs <= 4.2 -> 4.0
        rawAbs <= 5.5 -> 5.0
        rawAbs <= 11.0 -> 10.0
        rawAbs <= 15.0 -> 15.0
        else -> kotlin.math.ceil(rawAbs)
    }
}

private fun formatAxisTick(value: Double, mode: ProbeMode): String {
    if (mode == ProbeMode.CURRENT) {
        return EngineeringFormat.formatCurrentSigned(value)
    }
    val absV = kotlin.math.abs(value)
    return when {
        absV < 1e-6 -> "0 V"
        absV < 1.0 -> String.format(java.util.Locale.US, "%.0f mV", value * 1000.0)
        kotlin.math.abs(value - kotlin.math.round(value)) < 0.05 ->
            String.format(java.util.Locale.US, "%.0f V", kotlin.math.round(value))
        else -> String.format(java.util.Locale.US, "%.1f V", value)
    }
}
