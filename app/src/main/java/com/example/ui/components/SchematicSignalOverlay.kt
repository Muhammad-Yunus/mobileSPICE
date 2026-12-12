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
import com.example.model.ProbeMode
import com.example.model.SimulationFrame
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.ProbeMutedViolet
import com.example.ui.theme.SchematicWire
import com.example.ui.theme.SchematicWireMuted
import com.example.ui.theme.TextPrimary
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ProbeSignalShape {
    SINE,
    SQUARE,
    DC
}

/**
 * Classifies whether a probe point carries an analog continuous waveform (SINE),
 * a digital/switching pulse waveform (SQUARE), or a steady/monotonic DC signal (DC)
 * using both circuit topology and live samples.
 */
fun classifyProbeSignalShape(
    circuit: CircuitDefinition,
    probe: ProbeChannel,
    samples: DoubleArray?
): ProbeSignalShape {
    if (circuit.isDigitalTimeline || probe.isDigitalLane) {
        return ProbeSignalShape.SQUARE
    }

    if (circuit.id == "boost_converter" && (probe.targetCompId == "v_dc" || probe.targetCompId == "c_out")) {
        return ProbeSignalShape.DC
    }

    val comp = circuit.components.find { it.id == probe.targetCompId }
    if (comp != null) {
        when (comp.type) {
            ComponentType.VOLTAGE_DC -> return ProbeSignalShape.DC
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
                if (circuit.id == "rlc_sine_response" || circuit.id == "rlc_triangle_response") {
                    return ProbeSignalShape.SINE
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
        if (minV.isFinite() && maxV.isFinite()) {
            val refLevel = max(1.0, max(abs(minV), abs(maxV)))
            if (span < 0.02 * refLevel) {
                return ProbeSignalShape.DC
            }

            if (span > 0.25) {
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

                // Monotonic unipolar charging/boost ramp without periodic oscillation -> DC
                if (minV >= -0.05 && maxV > 0.5) {
                    val revThreshold = 0.25 * span
                    var dir = 0
                    var extremum = samples.firstOrNull { it.isFinite() } ?: 0.0
                    var reversals = 0
                    for (v in samples) {
                        if (!v.isFinite()) continue
                        if (dir == 0) {
                            if (v - extremum > revThreshold) {
                                dir = 1
                                extremum = v
                            } else if (extremum - v > revThreshold) {
                                dir = -1
                                extremum = v
                            }
                        } else if (dir > 0) {
                            if (v > extremum) {
                                extremum = v
                            } else if (extremum - v > revThreshold) {
                                reversals++
                                dir = -1
                                extremum = v
                            }
                        } else {
                            if (v < extremum) {
                                extremum = v
                            } else if (v - extremum > revThreshold) {
                                reversals++
                                dir = 1
                                extremum = v
                            }
                        }
                    }
                    if (reversals == 0) {
                        return ProbeSignalShape.DC
                    }
                }
            }
        }
    }

    return ProbeSignalShape.SINE
}

private data class CurrentMotionState(
    val isBidirectional: Boolean,
    val instNorm: Float, // -1f..+1f (positive = pin[0] -> pin[1], negative = reversed)
    val oscShift: Float, // -1f..+1f periodic back-and-forth displacement for AC
    val dcShift: Float // 0f..1f cumulative forward/backward displacement for DC/pulsed
)

private fun findReferenceCycleWindow(
    refSamples: DoubleArray?,
    timeSamples: DoubleArray?,
    freqHz: Double,
    sampleCount: Int
): Pair<Int, Int> {
    if (sampleCount < 8) return 0 to (sampleCount - 1).coerceAtLeast(0)
    val totalSpan = if (timeSamples != null && timeSamples.size >= 2) {
        timeSamples.last() - timeSamples.first()
    } else 0.0

    val cycleSamples = if (freqHz > 0.05 && totalSpan > 0.0) {
        val periodFrac = (1.0 / freqHz) / totalSpan
        if (periodFrac in 0.08..0.90) {
            ((sampleCount - 1) * periodFrac).roundToInt().coerceIn(8, sampleCount - 1)
        } else {
            sampleCount - 1
        }
    } else {
        sampleCount - 1
    }

    if (refSamples != null && refSamples.size == sampleCount && cycleSamples < sampleCount - 2) {
        var minV = Double.POSITIVE_INFINITY
        var maxV = Double.NEGATIVE_INFINITY
        for (v in refSamples) {
            if (!v.isFinite()) continue
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        if (minV.isFinite() && maxV.isFinite() && maxV - minV > 1e-4) {
            val mid = 0.5 * (minV + maxV)
            val maxStart = (sampleCount - 1 - cycleSamples).coerceAtLeast(1)
            for (k in 1..maxStart) {
                val prev = refSamples[k - 1]
                val curr = refSamples[k]
                if (prev.isFinite() && curr.isFinite() && prev < mid && curr >= mid) {
                    return k to cycleSamples
                }
            }
        }
    }

    return 0 to cycleSamples
}

private fun computeCurrentMotionState(
    samples: DoubleArray?,
    refSamples: DoubleArray?,
    timeSamples: DoubleArray?,
    freqHz: Double,
    flowPhase: Float
): CurrentMotionState {
    if (samples == null || samples.size < 8) {
        return CurrentMotionState(isBidirectional = false, instNorm = 0.5f, oscShift = 0f, dcShift = flowPhase)
    }
    val (startIdx, cycleSamples) = findReferenceCycleWindow(
        refSamples = refSamples,
        timeSamples = timeSamples,
        freqHz = freqHz,
        sampleCount = samples.size
    )
    val endIdx = (startIdx + cycleSamples).coerceAtMost(samples.size - 1)
    val spanLen = (endIdx - startIdx).coerceAtLeast(1)

    var minI = Double.POSITIVE_INFINITY
    var maxI = Double.NEGATIVE_INFINITY
    for (k in startIdx..endIdx) {
        val v = samples[k]
        if (!v.isFinite()) continue
        if (v < minI) minI = v
        if (v > maxI) maxI = v
    }
    if (!minI.isFinite() || !maxI.isFinite()) {
        return CurrentMotionState(isBidirectional = false, instNorm = 0f, oscShift = 0f, dcShift = 0f)
    }
    val maxAbs = max(abs(minI), abs(maxI))
    if (maxAbs < 1e-6) {
        return CurrentMotionState(isBidirectional = false, instNorm = 0f, oscShift = 0f, dcShift = 0f)
    }

    val fOffset = flowPhase.coerceIn(0f, 1f) * spanLen
    val i0 = (startIdx + fOffset.toInt()).coerceIn(startIdx, endIdx)
    val i1 = (i0 + 1).coerceAtMost(endIdx)
    val frac = (fOffset - fOffset.toInt()).coerceIn(0f, 1f)
    val rawInst = samples[i0] * (1f - frac) + samples[i1] * frac
    val instNorm = (rawInst / maxAbs).toFloat().coerceIn(-1f, 1f)

    val isBidirectional = minI < -0.06 * maxAbs && maxI > 0.06 * maxAbs
    if (!isBidirectional) {
        val dcDir = if (minI + maxI >= 0.0) 1f else -1f
        // Integrate instantaneous current over the cycle so pulsed DC dots move when current flows and pause at 0
        val cum = DoubleArray(spanLen + 1)
        var acc = 0.0
        for (j in 1..spanLen) {
            acc += abs(samples[startIdx + j]) / maxAbs
            cum[j] = acc
        }
        val totalArea = cum[spanLen]
        val dcShift = if (totalArea > 1e-6) {
            val j0 = (i0 - startIdx).coerceIn(0, spanLen)
            val j1 = (i1 - startIdx).coerceIn(0, spanLen)
            val cInterp = cum[j0] * (1f - frac) + cum[j1] * frac
            ((cInterp / totalArea) * dcDir).toFloat()
        } else {
            flowPhase * dcDir
        }
        return CurrentMotionState(
            isBidirectional = false,
            instNorm = dcDir * abs(instNorm).coerceAtLeast(0.20f),
            oscShift = 0f,
            dcShift = dcShift
        )
    }

    // Integrate zero-mean current over 1 cycle so AC dots physically slosh back and forth with true RLC phase
    var sumNorm = 0.0
    for (k in startIdx..endIdx) {
        sumNorm += samples[k] / maxAbs
    }
    val meanNorm = sumNorm / (spanLen + 1)

    val disp = DoubleArray(spanLen + 1)
    var acc = 0.0
    var dispMin = 0.0
    var dispMax = 0.0
    for (j in 1..spanLen) {
        acc += (samples[startIdx + j] / maxAbs) - meanNorm
        disp[j] = acc
        if (acc < dispMin) dispMin = acc
        if (acc > dispMax) dispMax = acc
    }
    val dispMid = 0.5 * (dispMin + dispMax)
    val dispHalf = max(1e-6, 0.5 * (dispMax - dispMin))
    val j0 = (i0 - startIdx).coerceIn(0, spanLen)
    val j1 = (i1 - startIdx).coerceIn(0, spanLen)
    val dInterp = disp[j0] * (1f - frac) + disp[j1] * frac
    val oscShift = ((dInterp - dispMid) / dispHalf).toFloat().coerceIn(-1f, 1f)

    return CurrentMotionState(
        isBidirectional = true,
        instNorm = instNorm,
        oscShift = oscShift,
        dcShift = flowPhase
    )
}

/**
 * Draws animated voltage/signal flow along routed wires, bidirectional oscillating current dots
 * with reversing directional arrows on CURRENT-probed components, and 1-cycle Sine/Square wave
 * indicators exclusively on VOLTAGE probe points.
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
    // 1. Determine net colors (VOLTAGE probes color voltage wires; CURRENT probes animate components)
    val netProbeColor = HashMap<Int, Color>()
    val netProbeActive = HashMap<Int, Boolean>()
    for (probe in circuit.probes) {
        if (probe.mode == ProbeMode.VOLTAGE) {
            val netId = routed.netlist.nodeOf(probe.targetCompId, probe.targetPin)
            if (netId > 0 && !netProbeColor.containsKey(netId)) {
                netProbeColor[netId] = probe.color
            }
        }
    }
    if (circuit.id == "rlc_sine_response" || circuit.id == "rlc_square_response") {
        val srcIds = if (circuit.id == "rlc_sine_response") {
            listOf("v_ac", "v_ac_c", "v_ac_l")
        } else {
            listOf("v_sq", "v_sq_l", "v_sq_c")
        }
        for (srcId in srcIds) {
            val netId = routed.netlist.nodeOf(srcId, "pos")
            if (netId > 0) {
                netProbeColor[netId] = ProbeMutedViolet
            }
        }
    }
    for (probe in circuit.probes) {
        val netId = routed.netlist.nodeOf(probe.targetCompId, probe.targetPin)
        if (netId > 0) {
            val m = frame?.metrics?.get(probe.channelIndex)
            val activeThresh = if (probe.mode == ProbeMode.CURRENT) 1e-4 else 0.02
            if (m != null && (m.peakToPeakV > activeThresh || abs(m.maxV) > activeThresh || abs(m.minV) > activeThresh)) {
                netProbeActive[netId] = true
            }
        }
    }

    val hasAnyActivity = isDrcPass && frame != null && (
        frame.nodeVoltages.values.any { abs(it) > 0.02 } ||
            frame.metrics.values.any {
                val thresh = if (it.mode == ProbeMode.CURRENT) 1e-4 else 0.02
                it.peakToPeakV > thresh || abs(it.maxV) > thresh || abs(it.minV) > thresh
            }
        )

    // 2. Animated signal flow dots along routed voltage/reference wire polylines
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

    // Lookup component pin coordinates
    val pinLookup = HashMap<Pair<String, String>, Offset>()
    for (comp in circuit.components) {
        for ((pinName, gp) in comp.getPinGridPositions()) {
            pinLookup[comp.id to pinName] = Offset(originX + gp.x * cell, originY + gp.y * cell)
        }
    }

    // 2b. Bidirectional oscillating current flow dots + live reversing directional arrows on CURRENT-probed components
    if (isDrcPass) {
        val curDotRadius = (cell * 0.135f).coerceIn(2.6.dp.toPx(), 4.2.dp.toPx())
        val refVoltageProbe = circuit.probes.firstOrNull { it.mode == ProbeMode.VOLTAGE }
        val refVoltageSamples = refVoltageProbe?.let { frame?.channelSamples?.get(it.channelIndex) }
        val refVoltageFreq = refVoltageProbe?.let { frame?.metrics?.get(it.channelIndex)?.frequencyHz } ?: 0.0

        for (probe in circuit.probes) {
            if (probe.mode != ProbeMode.CURRENT) continue
            val comp = circuit.components.find { it.id == probe.targetCompId } ?: continue
            if (comp.type.pins.size < 2) continue
            val start = pinLookup[comp.id to comp.type.pins[0]] ?: continue
            val end = pinLookup[comp.id to comp.type.pins[1]] ?: continue
            val dx = end.x - start.x
            val dy = end.y - start.y
            val segLen = hypot(dx, dy)
            if (segLen < 4f) continue

            val ux = dx / segLen
            val uy = dy / segLen
            val samples = frame?.channelSamples?.get(probe.channelIndex)
            val freqHz = if (refVoltageFreq > 0.05) {
                refVoltageFreq
            } else {
                frame?.metrics?.get(probe.channelIndex)?.frequencyHz ?: 0.0
            }
            val motion = computeCurrentMotionState(
                samples = samples,
                refSamples = refVoltageSamples ?: samples,
                timeSamples = frame?.timeSamples,
                freqHz = freqHz,
                flowPhase = flowPhase
            )

            // Draw 5 glowing current carrier dots along the component branch (sloshing back & forth for AC)
            val dotCount = 5
            val stepT = 0.80f / (dotCount - 1)
            for (dIdx in 0 until dotCount) {
                val t = if (motion.isBidirectional) {
                    (0.10f + dIdx * stepT + motion.oscShift * 0.095f).coerceIn(0.01f, 0.99f)
                } else {
                    val raw = dIdx.toFloat() / dotCount + motion.dcShift
                    ((raw % 1f) + 1f) % 1f
                }
                val dotPos = Offset(start.x + dx * t, start.y + dy * t)
                drawCircle(
                    color = probe.color.copy(alpha = 0.30f),
                    radius = curDotRadius * 1.85f,
                    center = dotPos
                )
                drawCircle(
                    color = probe.color.copy(alpha = if (isRunning) 0.98f else 0.78f),
                    radius = curDotRadius,
                    center = dotPos
                )
            }

            // Draw crisp directional arrow beside the component pointing in instantaneous current direction
            val compCenter = Offset((start.x + end.x) * 0.5f, (start.y + end.y) * 0.5f)
            val isVertical = abs(dy) >= abs(dx)
            val bobOffset = if (motion.isBidirectional) motion.oscShift * 2.5.dp.toPx() else 0f
            val arrowCenter = if (isVertical) {
                compCenter + Offset(-cell * 0.95f, bobOffset * uy)
            } else {
                compCenter + Offset(bobOffset * ux, cell * 0.85f)
            }
            val dirSign = if (motion.instNorm >= 0f) 1f else -1f
            val dirX = ux * dirSign
            val dirY = uy * dirSign
            val perpX = -dirY
            val perpY = dirX

            val arrowLen = (cell * 0.78f).coerceIn(13.dp.toPx(), 22.dp.toPx())
            val shaftStart = Offset(arrowCenter.x - dirX * (arrowLen * 0.45f), arrowCenter.y - dirY * (arrowLen * 0.45f))
            val shaftEnd = Offset(arrowCenter.x + dirX * (arrowLen * 0.14f), arrowCenter.y + dirY * (arrowLen * 0.14f))
            val tip = Offset(arrowCenter.x + dirX * (arrowLen * 0.52f), arrowCenter.y + dirY * (arrowLen * 0.52f))
            val headBase = Offset(arrowCenter.x + dirX * (arrowLen * 0.04f), arrowCenter.y + dirY * (arrowLen * 0.04f))
            val wingSpan = arrowLen * 0.28f
            val leftWing = Offset(headBase.x + perpX * wingSpan, headBase.y + perpY * wingSpan)
            val rightWing = Offset(headBase.x - perpX * wingSpan, headBase.y - perpY * wingSpan)

            val arrowAlpha = if (!isRunning) 0.88f else (0.55f + 0.45f * abs(motion.instNorm)).coerceIn(0.55f, 1f)
            val arrowColor = probe.color.copy(alpha = arrowAlpha)
            drawLine(
                color = arrowColor,
                start = shaftStart,
                end = shaftEnd,
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round
            )
            val headPath = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(leftWing.x, leftWing.y)
                lineTo(rightWing.x, rightWing.y)
                close()
            }
            drawPath(path = headPath, color = arrowColor)
        }
    }

    // 3. Draw 1-cycle Sine (analog) or Square (digital) wave glyph ONLY for VOLTAGE probes
    val waveW = (cell * 1.15f).coerceIn(22.dp.toPx(), 34.dp.toPx())
    val waveH = (cell * 0.48f).coerceIn(10.dp.toPx(), 15.dp.toPx())
    val padX = 4.dp.toPx()
    val padY = 3.dp.toPx()
    val pillW = waveW + padX * 2f
    val pillH = waveH + padY * 2f
    val placedBadgeCenters = mutableListOf<Offset>()

    data class VoltageWaveAnchor(
        val anchor: Offset,
        val color: Color,
        val shape: ProbeSignalShape,
        val xShiftCells: Float = 0f
    )

    val voltageAnchors = mutableListOf<VoltageWaveAnchor>()
    val isRlcDemo = circuit.id == "rlc_sine_response" || circuit.id == "rlc_square_response"
    for (probe in circuit.probes) {
        if (probe.mode == ProbeMode.CURRENT) continue
        val anchor = pinLookup[probe.targetCompId to probe.targetPin] ?: continue
        val samples = frame?.channelSamples?.get(probe.channelIndex)
        val signalShape = classifyProbeSignalShape(circuit, probe, samples)
        val xShift = if (isRlcDemo) 1.35f else 0f
        voltageAnchors.add(VoltageWaveAnchor(anchor, probe.color, signalShape, xShift))
    }
    if (isRlcDemo) {
        val vProbe = circuit.probes.firstOrNull { it.mode == ProbeMode.VOLTAGE }
        val vColor = vProbe?.color ?: ProbeMutedViolet
        val shape = if (circuit.id == "rlc_square_response") ProbeSignalShape.SQUARE else ProbeSignalShape.SINE
        val extraSources = if (circuit.id == "rlc_sine_response") {
            listOf("v_ac_c" to 1.35f, "v_ac_l" to 1.0f)
        } else {
            listOf("v_sq_l" to 1.0f, "v_sq_c" to 1.35f)
        }
        for ((srcId, shift) in extraSources) {
            val anchor = pinLookup[srcId to "pos"] ?: continue
            voltageAnchors.add(VoltageWaveAnchor(anchor, vColor, shape, shift))
        }
    }

    for (va in voltageAnchors) {
        val anchor = Offset(va.anchor.x + va.xShiftCells * cell, va.anchor.y)
        var badgeCx = anchor.x.coerceIn(pillW * 0.5f + 4f, size.width - pillW * 0.5f - 4f)
        var badgeCy = (anchor.y - cell * 0.60f - pillH * 0.5f)
            .coerceIn(pillH * 0.5f + 4f, size.height - pillH * 0.5f - 4f)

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

        drawLine(
            color = va.color.copy(alpha = 0.55f),
            start = Offset(anchor.x, anchor.y),
            end = Offset(badgeCx, pillTop + pillH),
            strokeWidth = 1.dp.toPx()
        )

        drawRoundRect(
            color = MatteBackground.copy(alpha = 0.88f),
            topLeft = Offset(pillLeft, pillTop),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
        )
        drawRoundRect(
            color = va.color.copy(alpha = 0.45f),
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
        when (va.shape) {
            ProbeSignalShape.SINE -> {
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
                    color = va.color,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                val uDot = if (isRunning && hasAnyActivity) flowPhase else 1f
                tracerOffset = Offset(
                    wLeft + uDot * waveW,
                    wMidY - sin(uDot * 2.0 * PI).toFloat() * wAmp
                )
            }
            ProbeSignalShape.SQUARE -> {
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
                    color = va.color,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Miter)
                )
                val uDot = if (isRunning && hasAnyActivity) flowPhase else 1f
                val dotX = wLeft + uDot * waveW
                val dotY = if (dotX in x1..x2) wTop else wBot
                tracerOffset = Offset(dotX, dotY)
            }
            ProbeSignalShape.DC -> {
                drawLine(
                    color = va.color,
                    start = Offset(wLeft, wMidY),
                    end = Offset(wRight, wMidY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                tracerOffset = Offset(wRight, wMidY)
            }
        }

        if (va.shape == ProbeSignalShape.DC) {
            drawCircle(
                color = va.color.copy(alpha = 0.38f),
                radius = 3.8.dp.toPx(),
                center = tracerOffset
            )
            drawCircle(
                color = va.color,
                radius = 2.4.dp.toPx(),
                center = tracerOffset
            )
        } else {
            drawCircle(
                color = va.color.copy(alpha = 0.35f),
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
}
