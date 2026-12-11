package com.example.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.engine.RoutedSchematic
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.ProbeChannel
import com.example.model.SimulationFrame
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.SchematicWire
import com.example.ui.theme.SchematicWireMuted
import com.example.ui.theme.TextPrimary
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

enum class ProbeSignalShape {
    SINE,
    SQUARE
}

/**
 * Classifies whether a probe point carries an analog continuous waveform (SINE)
 * or a digital/switching pulse waveform (SQUARE) using both circuit topology and live samples.
 */
fun classifyProbeSignalShape(
    circuit: CircuitDefinition,
    probe: ProbeChannel,
    samples: DoubleArray?
): ProbeSignalShape {
    if (circuit.isDigitalTimeline || probe.isDigitalLane) {
        return ProbeSignalShape.SQUARE
    }

    val comp = circuit.components.find { it.id == probe.targetCompId }
    if (comp != null) {
        when (comp.type) {
            ComponentType.VOLTAGE_PULSE -> {
                val isTri = (comp.params["isTriangle"] ?: 0.0) >= 0.5
                return if (isTri) ProbeSignalShape.SINE else ProbeSignalShape.SQUARE
            }
            ComponentType.DFF -> {
                if (probe.targetPin == "q" || probe.targetPin == "qbar" || probe.targetPin == "clk") {
                    return ProbeSignalShape.SQUARE
                }
            }
            ComponentType.LOGIC_AND,
            ComponentType.LOGIC_OR,
            ComponentType.LOGIC_NOT,
            ComponentType.LOGIC_XOR -> return ProbeSignalShape.SQUARE
            ComponentType.TIMER_555 -> {
                if (probe.targetPin == "out") return ProbeSignalShape.SQUARE
            }
            ComponentType.VOLTAGE_AC -> return ProbeSignalShape.SINE
            ComponentType.CAPACITOR,
            ComponentType.INDUCTOR -> {
                // Reactive branch currents/voltages (unless explicitly square resistor load)
                if (comp.type == ComponentType.CAPACITOR || comp.type == ComponentType.INDUCTOR) {
                    if (circuit.id != "rlc_square_response") return ProbeSignalShape.SINE
                }
            }
            else -> {}
        }
    }

    if (samples != null && samples.size >= 16) {
        var minV = Double.POSITIVE_INFINITY
        var maxV = Double.NEGATIVE_INFINITY
        for (v in samples) {
            if (!v.isFinite()) continue
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        val span = maxV - minV
        if (minV.isFinite() && maxV.isFinite() && span > 0.25) {
            val lowCut = minV + 0.14 * span
            val highCut = maxV - 0.14 * span
            var middleCount = 0
            var validCount = 0
            var steepJumps = 0
            var prev = samples[0]
            for (i in samples.indices) {
                val v = samples[i]
                if (!v.isFinite()) continue
                validCount++
                if (v > lowCut && v < highCut) {
                    middleCount++
                }
                if (i > 0 && prev.isFinite() && abs(v - prev) > 0.28 * span) {
                    steepJumps++
                }
                prev = v
            }
            if (validCount > 0) {
                val middleFraction = middleCount.toDouble() / validCount.toDouble()
                if (middleFraction < 0.18 && steepJumps >= 1) {
                    return ProbeSignalShape.SQUARE
                }
            }
        }
    }

    return ProbeSignalShape.SINE
}

/**
 * Draws animated current/signal flow dots along active routed wires and renders a crisp
 * 1-cycle Sine (analog) or Square (digital) wave indicator above each probe point.
 */
fun DrawScope.drawSignalFlowAndProbeWaves(
    circuit: CircuitDefinition,
    routed: RoutedSchematic,
    frame: SimulationFrame?,
    isRunning: Boolean,
    isDrcPass: Boolean,
    flowPhase: Float,
    originX: Float,
    originY: Float,
    cell: Float
) {
    // 1. Determine net colors and live activity
    val netProbeColor = HashMap<Int, Color>()
    val netProbeActive = HashMap<Int, Boolean>()
    for (probe in circuit.probes) {
        val netId = routed.netlist.nodeOf(probe.targetCompId, probe.targetPin)
        if (netId > 0) {
            if (!netProbeColor.containsKey(netId)) {
                netProbeColor[netId] = probe.color
            }
            val m = frame?.metrics?.get(probe.channelIndex)
            if (m != null && (m.peakToPeakV > 0.02 || abs(m.maxV) > 0.02 || abs(m.minV) > 0.02)) {
                netProbeActive[netId] = true
            }
        }
    }

    val hasAnyActivity = isDrcPass && frame != null && (
        frame.nodeVoltages.values.any { abs(it) > 0.02 } ||
            frame.metrics.values.any { it.peakToPeakV > 0.02 || abs(it.maxV) > 0.02 || abs(it.minV) > 0.02 }
        )

    // 2. Animated flow dots along routed wire polylines
    if (frame != null && hasAnyActivity) {
        val dotSpacing = (cell * 1.1f).coerceIn(14.dp.toPx(), 26.dp.toPx())
        val bridgeSkipR = cell * 0.30f
        val placedDotBuckets = HashSet<Long>(256)

        val bridgeCenters = routed.bridges.map { br ->
            Offset(originX + br.center.gx * cell, originY + br.center.gy * cell)
        }

        for (rw in routed.wires) {
            if (rw.points.size < 2) continue
            val netId = rw.netId
            val nodeV = frame.nodeVoltages[netId] ?: 0.0
            val netActive = if (netId == 0) true else (abs(nodeV) > 0.02 || netProbeActive[netId] == true)
            if (!netActive) continue

            val probeCol = netProbeColor[netId]
            val dotColor: Color
            val dotRadius: Float
            val haloAlpha: Float
            when {
                probeCol != null -> {
                    dotColor = probeCol
                    dotRadius = (cell * 0.095f).coerceIn(1.7.dp.toPx(), 2.8.dp.toPx())
                    haloAlpha = 0.28f
                }
                netId == 0 -> {
                    dotColor = SchematicWireMuted
                    dotRadius = (cell * 0.068f).coerceIn(1.2.dp.toPx(), 2.0.dp.toPx())
                    haloAlpha = 0.14f
                }
                else -> {
                    dotColor = SchematicWire
                    dotRadius = (cell * 0.080f).coerceIn(1.4.dp.toPx(), 2.3.dp.toPx())
                    haloAlpha = 0.20f
                }
            }

            // Walk polyline continuously with global phase offset (source -> load)
            var distCursor = flowPhase * dotSpacing
            for (i in 0 until rw.points.size - 1) {
                val p1 = Offset(originX + rw.points[i].gx * cell, originY + rw.points[i].gy * cell)
                val p2 = Offset(originX + rw.points[i + 1].gx * cell, originY + rw.points[i + 1].gy * cell)
                val dx = p2.x - p1.x
                val dy = p2.y - p1.y
                val segLen = hypot(dx, dy)
                if (segLen < 1f) continue

                val ux = dx / segLen
                val uy = dy / segLen
                var along = distCursor
                while (along <= segLen) {
                    val px = p1.x + ux * along
                    val py = p1.y + uy * along

                    // Skip dots right inside component endpoints or bridge arc halos
                    val nearEndpoint = (i == 0 && along < dotRadius * 2.5f) ||
                        (i == rw.points.size - 2 && segLen - along < dotRadius * 2.5f)
                    val nearBridge = bridgeCenters.any { b ->
                        hypot(px - b.x, py - b.y) < bridgeSkipR
                    }

                    if (!nearEndpoint && !nearBridge) {
                        val bx = (px / 5f).toInt().toLong()
                        val by = (py / 5f).toInt().toLong()
                        val bucketKey = (bx shl 20) xor (by and 0xFFFFFL)
                        if (placedDotBuckets.add(bucketKey)) {
                            drawCircle(
                                color = dotColor.copy(alpha = haloAlpha),
                                radius = dotRadius * 1.95f,
                                center = Offset(px, py)
                            )
                            drawCircle(
                                color = dotColor.copy(alpha = if (isRunning) 0.95f else 0.6f),
                                radius = dotRadius,
                                center = Offset(px, py)
                            )
                        }
                    }
                    along += dotSpacing
                }
                distCursor = along - segLen
            }
        }
    }

    // 3. Draw 1-cycle Sine (analog) or Square (digital) wave glyph above each probe point
    val pinLookup = HashMap<Pair<String, String>, Offset>()
    for (comp in circuit.components) {
        for ((pinName, gp) in comp.getPinGridPositions()) {
            pinLookup[comp.id to pinName] = Offset(originX + gp.x * cell, originY + gp.y * cell)
        }
    }

    val waveW = (cell * 1.15f).coerceIn(22.dp.toPx(), 34.dp.toPx())
    val waveH = (cell * 0.48f).coerceIn(10.dp.toPx(), 15.dp.toPx())
    val padX = 4.dp.toPx()
    val padY = 3.dp.toPx()
    val pillW = waveW + padX * 2f
    val pillH = waveH + padY * 2f
    val placedBadgeCenters = mutableListOf<Offset>()

    for (probe in circuit.probes) {
        val anchor = pinLookup[probe.targetCompId to probe.targetPin] ?: continue
        val samples = frame?.channelSamples?.get(probe.channelIndex)
        val signalShape = classifyProbeSignalShape(circuit, probe, samples)

        var badgeCx = anchor.x.coerceIn(pillW * 0.5f + 4f, size.width - pillW * 0.5f - 4f)
        var badgeCy = (anchor.y - cell * 0.68f - pillH * 0.5f)
            .coerceIn(pillH * 0.5f + 4f, size.height - pillH * 0.5f - 4f)

        // Avoid overlapping two probe wave pills if probes sit close together
        var attempts = 0
        while (attempts < 3 && placedBadgeCenters.any {
                abs(it.x - badgeCx) < pillW * 0.92f && abs(it.y - badgeCy) < pillH * 0.92f
            }
        ) {
            badgeCy = (badgeCy - pillH - 3.dp.toPx()).coerceAtLeast(pillH * 0.5f + 4f)
            if (badgeCy <= pillH * 0.5f + 6f) {
                badgeCx = (badgeCx + pillW * 0.85f).coerceIn(pillW * 0.5f + 4f, size.width - pillW * 0.5f - 4f)
            }
            attempts++
        }
        placedBadgeCenters.add(Offset(badgeCx, badgeCy))

        val pillLeft = badgeCx - pillW * 0.5f
        val pillTop = badgeCy - pillH * 0.5f

        // Subtle stem anchoring the 1-cycle wave pill directly to the probe dot
        drawLine(
            color = probe.color.copy(alpha = 0.55f),
            start = Offset(anchor.x, anchor.y),
            end = Offset(badgeCx, pillTop + pillH),
            strokeWidth = 1.dp.toPx()
        )

        // Matte backdrop pill
        drawRoundRect(
            color = MatteBackground.copy(alpha = 0.88f),
            topLeft = Offset(pillLeft, pillTop),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
        )
        drawRoundRect(
            color = probe.color.copy(alpha = 0.45f),
            topLeft = Offset(pillLeft, pillTop),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
            style = Stroke(width = 0.9.dp.toPx())
        )

        val wLeft = pillLeft + padX
        val wRight = wLeft + waveW
        val wTop = pillTop + padY
        val wBot = wTop + waveH
        val wMidY = (wTop + wBot) * 0.5f
        val wAmp = waveH * 0.44f
        val strokePx = 1.65.dp.toPx()

        val tracerOffset: Offset
        if (signalShape == ProbeSignalShape.SINE) {
            // Draw 1 clean analog sine cycle (0..2π)
            val path = Path()
            val steps = 28
            for (s in 0..steps) {
                val u = s.toFloat() / steps.toFloat()
                val x = wLeft + u * waveW
                val y = wMidY - sin(u * 2.0 * PI).toFloat() * wAmp
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = probe.color,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            val uDot = if (isRunning && hasAnyActivity) flowPhase else 1f
            tracerOffset = Offset(
                wLeft + uDot * waveW,
                wMidY - sin(uDot * 2.0 * PI).toFloat() * wAmp
            )
        } else {
            // Draw 1 clean digital square cycle (_|‾|_)
            val x1 = wLeft + waveW * 0.14f
            val x2 = wLeft + waveW * 0.57f
            val path = Path().apply {
                moveTo(wLeft, wBot)
                lineTo(x1, wBot)
                lineTo(x1, wTop)
                lineTo(x2, wTop)
                lineTo(x2, wBot)
                lineTo(wRight, wBot)
            }
            drawPath(
                path = path,
                color = probe.color,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Miter)
            )
            val uDot = if (isRunning && hasAnyActivity) flowPhase else 1f
            val dotX = wLeft + uDot * waveW
            val dotY = if (dotX in x1..x2) wTop else wBot
            tracerOffset = Offset(dotX, dotY)
        }

        // Tiny glowing tracer dot riding the 1-cycle wave (analog/digital live visual cue)
        drawCircle(
            color = probe.color.copy(alpha = 0.35f),
            radius = 3.2.dp.toPx(),
            center = tracerOffset
        )
        drawCircle(
            color = TextPrimary,
            radius = 1.6.dp.toPx(),
            center = tracerOffset
        )
    }
}
