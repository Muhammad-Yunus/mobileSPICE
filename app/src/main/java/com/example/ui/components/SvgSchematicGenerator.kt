package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.engine.OrthogonalWireRouter
import com.example.engine.PinRef
import com.example.engine.RoutedSchematic
import com.example.engine.SubGridPoint
import com.example.engine.WireBridge
import com.example.model.CircuitComponent
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.ProbeMode
import com.example.ui.theme.CoralStart
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.ProbeCoralRed
import com.example.ui.theme.ProbeMutedViolet
import com.example.ui.theme.ProbeSageGreen
import com.example.ui.theme.ProbeWarmAmber
import com.example.ui.theme.SchematicBgMid
import com.example.ui.theme.SchematicLabelText
import com.example.ui.theme.SchematicSymbolStroke
import com.example.ui.theme.SchematicWire
import com.example.ui.theme.SchematicWireMuted
import com.example.ui.theme.SchematicWireTrace
import com.example.ui.theme.ScopeGridLine
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class SchematicBounds(
    val minGX: Int,
    val maxGX: Int,
    val minGY: Int,
    val maxGY: Int
) {
    val spanX: Int get() = max(12, maxGX - minGX)
    val spanY: Int get() = max(10, maxGY - minGY)
}

data class SvgSchematicDocument(
    val svgXml: String,
    val bounds: SchematicBounds,
    val routed: RoutedSchematic,
    val viewWidth: Float,
    val viewHeight: Float
)

/**
 * Compiles a [CircuitDefinition] and its [RoutedSchematic] into a clean, standards-compliant
 * SVG 1.1 vector document rendered at runtime by `com.caverock.androidsvg.SVG`.
 */
object SvgSchematicGenerator {

    const val CELL: Float = 24f

    fun computeBounds(circuit: CircuitDefinition, isPlacingComponent: Boolean): SchematicBounds {
        var minGX = 0
        var maxGX = 17
        var minGY = 0
        var maxGY = 13
        if (circuit.components.isNotEmpty() && !isPlacingComponent) {
            val allX = mutableListOf<Int>()
            val allY = mutableListOf<Int>()
            for (c in circuit.components) {
                allX.add(c.gridX)
                allY.add(c.gridY)
                for ((_, gp) in c.getPinGridPositions()) {
                    allX.add(gp.x)
                    allY.add(gp.y)
                }
            }
            for (w in circuit.wires) {
                for (wp in w.waypoints) {
                    allX.add(wp.x)
                    allY.add(wp.y)
                }
            }
            minGX = (allX.minOrNull() ?: 0) - 2
            maxGX = (allX.maxOrNull() ?: 16) +
                if (circuit.id == "rlc_sine_response" || circuit.id == "rlc_square_response") 7 else 2
            minGY = (allY.minOrNull() ?: 0) - 2
            maxGY = (allY.maxOrNull() ?: 12) + 2
        }
        return SchematicBounds(minGX, maxGX, minGY, maxGY)
    }

    fun generate(
        circuit: CircuitDefinition,
        isManualEditMode: Boolean,
        selectedComponentId: String?,
        pendingWireStart: PinRef?,
        isPlacingComponent: Boolean,
        sevenSegMasks: Map<String, Int>
    ): SvgSchematicDocument {
        val routed = OrthogonalWireRouter.route(circuit)
        val bounds = computeBounds(circuit, isPlacingComponent)
        val viewW = bounds.spanX * CELL
        val viewH = bounds.spanY * CELL

        fun sx(gx: Float): Float = (gx - bounds.minGX) * CELL
        fun sy(gy: Float): Float = (gy - bounds.minGY) * CELL
        fun sx(gx: Int): Float = (gx - bounds.minGX) * CELL
        fun sy(gy: Int): Float = (gy - bounds.minGY) * CELL

        val useIecStyle = circuit.id in setOf(
            "led_flasher_555",
            "am_mod_demod",
            "opamp_integrator",
            "precision_halfwave",
            "zero_crossing_detector",
            "zero_crossing_window_500hz",
            "precision_rectifier_hf",
            "digital_modulation_techniques",
            "am_gilbert_cell",
            "gilbert_multiplier_bjt",
            "rlc_sine_response",
            "rlc_square_response",
            "voltage_multiplier",
            "rlc_triangle_response",
            "pcm_encoding_decoding",
            "ook_modulator",
            "colpitts_oscillator",
            "rgb_led_control",
            "window_comparator",
            "sallen_key_lowpass",
            "summing_amplifier",
            "instrumentation_amplifier",
            "psk_mod_demod",
            "bjt_amplifier",
            "voltage_doubler",
            "boost_converter",
            "pwm_generator"
        )

        // Map non-GND netId -> probe color (VOLTAGE probes color voltage wires; CURRENT probes tint components & flow)
        val netColorHex = HashMap<Int, String>()
        for (probe in circuit.probes) {
            if (probe.mode == ProbeMode.VOLTAGE) {
                val netId = routed.netlist.nodeOf(probe.targetCompId, probe.targetPin)
                if (netId > 0 && !netColorHex.containsKey(netId)) {
                    netColorHex[netId] = probe.color.toHex()
                }
            }
        }
        if (circuit.id == "rlc_sine_response" || circuit.id == "rlc_square_response") {
            val violetNetHex = ProbeMutedViolet.toHex()
            val srcIds = if (circuit.id == "rlc_sine_response") {
                listOf("v_ac", "v_ac_c", "v_ac_l")
            } else {
                listOf("v_sq", "v_sq_l", "v_sq_c")
            }
            for (srcId in srcIds) {
                val netId = routed.netlist.nodeOf(srcId, "pos")
                if (netId > 0) {
                    netColorHex[netId] = violetNetHex
                }
            }
        }

        val wireHexDefault = SchematicWireTrace.toHex()
        val gndWireHex = SchematicWireMuted.copy(alpha = 1f).let { "#868D99" }
        val solderHexDefault = SchematicWire.toHex()
        val symbolHexDefault = SchematicSymbolStroke.toHex()
        val selectedHex = CoralStart.toHex()
        val labelHex = SchematicLabelText.toHex()
        val bgMidHex = SchematicBgMid.toHex()
        val bgDarkHex = MatteBackground.toHex()
        val primaryTextHex = TextPrimary.toHex()
        val secondaryTextHex = TextSecondary.toHex()
        val gridHex = ScopeGridLine.toHex()
        val coralHex = ProbeCoralRed.toHex()
        val violetHex = ProbeMutedViolet.toHex()
        val greenHex = ProbeSageGreen.toHex()
        val amberHex = ProbeWarmAmber.toHex()

        val wireW = 1.65f
        val symW = 1.65f
        val sb = StringBuilder(16384)
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" ")
        sb.append("width=\"${f(viewW)}\" height=\"${f(viewH)}\" ")
        sb.append("viewBox=\"0 0 ${f(viewW)} ${f(viewH)}\">\n")

        // 1. Alignment dot grid in manual edit mode
        if (isManualEditMode) {
            sb.append("  <g fill=\"$gridHex\">\n")
            for (gx in bounds.minGX..bounds.maxGX) {
                val px = sx(gx)
                for (gy in bounds.minGY..bounds.maxGY) {
                    val py = sy(gy)
                    sb.append("    <circle cx=\"${f(px)}\" cy=\"${f(py)}\" r=\"1.35\"/>\n")
                }
            }
            sb.append("  </g>\n")
        }

        // Group bridges by horizontal segment y2 for clean arc cutting
        val bridgesByY2 = HashMap<Int, MutableList<WireBridge>>()
        for (br in routed.bridges) {
            if (br.isHorizontal) {
                bridgesByY2.getOrPut(br.center.y2) { mutableListOf() }.add(br)
            }
        }

        // 2. Render vertical segments first, then horizontal segments (with bridge jump arcs on top)
        val verticalSegs = routed.segments.filter { it.isVertical }
        val horizontalSegs = routed.segments.filter { it.isHorizontal }

        sb.append("  <g fill=\"none\" stroke-linecap=\"round\" stroke-linejoin=\"round\">\n")
        for (seg in verticalSegs) {
            val col = netColorHex[seg.netId] ?: if (seg.netId == 0) gndWireHex else wireHexDefault
            val x = sx(seg.a.gx)
            val y1 = sy(seg.a.gy)
            val y2 = sy(seg.b.gy)
            sb.append("    <line x1=\"${f(x)}\" y1=\"${f(y1)}\" x2=\"${f(x)}\" y2=\"${f(y2)}\" stroke=\"$col\" stroke-width=\"${f(wireW)}\"/>\n")
        }

        for (seg in horizontalSegs) {
            val col = netColorHex[seg.netId] ?: if (seg.netId == 0) gndWireHex else wireHexDefault
            val segY = sy(seg.a.gy)
            val xMin2 = seg.minX2
            val xMax2 = seg.maxX2
            val bridgesOnRow = bridgesByY2[seg.a.y2]
                ?.filter { it.netId == seg.netId && it.center.x2 in (xMin2 + 1) until xMax2 }
                ?.sortedBy { it.center.x2 }
                ?: emptyList()

            if (bridgesOnRow.isEmpty()) {
                sb.append("    <line x1=\"${f(sx(seg.a.gx))}\" y1=\"${f(segY)}\" x2=\"${f(sx(seg.b.gx))}\" y2=\"${f(segY)}\" stroke=\"$col\" stroke-width=\"${f(wireW)}\"/>\n")
            } else {
                val startX = sx(xMin2 * 0.5f)
                val endX = sx(xMax2 * 0.5f)
                val arcR = CELL * 0.25f

                // Halo under bridge arcs so underlying vertical wire cleanly breaks visually
                for (br in bridgesOnRow) {
                    val cx = sx(br.center.gx)
                    sb.append(
                        "    <path d=\"M ${f(cx - arcR)} ${f(segY)} A ${f(arcR)} ${f(arcR)} 0 0 1 ${f(cx + arcR)} ${f(segY)}\" " +
                            "stroke=\"$bgDarkHex\" stroke-width=\"${f(wireW * 2.5f)}\"/>\n"
                    )
                }

                val pathD = StringBuilder()
                pathD.append("M ${f(startX)} ${f(segY)}")
                var cursorX = startX
                for (br in bridgesOnRow) {
                    val cx = sx(br.center.gx)
                    val leftX = max(cursorX, cx - arcR)
                    val rightX = min(endX, cx + arcR)
                    if (leftX > cursorX) {
                        pathD.append(" L ${f(leftX)} ${f(segY)}")
                    }
                    val actualR = (rightX - leftX) * 0.5f
                    if (actualR > 1f) {
                        pathD.append(" A ${f(actualR)} ${f(actualR)} 0 0 1 ${f(rightX)} ${f(segY)}")
                    } else {
                        pathD.append(" L ${f(rightX)} ${f(segY)}")
                    }
                    cursorX = rightX
                }
                if (endX > cursorX) {
                    pathD.append(" L ${f(endX)} ${f(segY)}")
                }
                sb.append("    <path d=\"$pathD\" stroke=\"$col\" stroke-width=\"${f(wireW)}\"/>\n")
            }
        }
        sb.append("  </g>\n")

        // 3. Same-net T-junction solder dots (never drawn at cross-net crossings)
        if (routed.solderDots.isNotEmpty()) {
            sb.append("  <g>\n")
            for ((pt, netId) in routed.solderDots) {
                val col = netColorHex[netId] ?: solderHexDefault
                sb.append("    <circle cx=\"${f(sx(pt.gx))}\" cy=\"${f(sy(pt.gy))}\" r=\"${f(CELL * 0.115f)}\" fill=\"$col\"/>\n")
            }
            sb.append("  </g>\n")
        }

        // 4. Components
        for (comp in circuit.components) {
            val cx = sx(comp.gridX)
            val cy = sy(comp.gridY)
            val isSelected = comp.id == selectedComponentId
            val strokeHex = if (isSelected) selectedHex else symbolHexDefault
            val probeAccent = circuit.probes.find { it.targetCompId == comp.id }?.color?.toHex()
            val currentProbeHex = circuit.probes.find {
                it.targetCompId == comp.id && it.mode == ProbeMode.CURRENT
            }?.color?.toHex()

            if (isSelected) {
                sb.append(
                    "  <rect x=\"${f(cx - CELL * 1.8f)}\" y=\"${f(cy - CELL * 1.5f)}\" " +
                        "width=\"${f(CELL * 3.6f)}\" height=\"${f(CELL * 3.0f)}\" rx=\"8\" " +
                        "fill=\"$selectedHex\" fill-opacity=\"0.14\"/>\n"
                )
            }

            appendComponentSvg(
                sb = sb,
                comp = comp,
                cx = cx,
                cy = cy,
                strokeHex = strokeHex,
                useIecStyle = useIecStyle,
                probeAccentHex = probeAccent,
                currentProbeHex = if (isSelected) null else currentProbeHex,
                sevenSegMask = sevenSegMasks[comp.id],
                symW = symW,
                bgMidHex = bgMidHex,
                bgDarkHex = bgDarkHex,
                labelHex = labelHex,
                primaryTextHex = primaryTextHex,
                secondaryTextHex = secondaryTextHex,
                coralHex = coralHex,
                violetHex = violetHex,
                greenHex = greenHex
            )

            if (isManualEditMode || pendingWireStart != null) {
                for ((pinName, gp) in comp.getPinGridPositions()) {
                    val px = sx(gp.x)
                    val py = sy(gp.y)
                    val isStart = pendingWireStart?.compId == comp.id && pendingWireStart.pinName == pinName
                    val fill = if (isStart) amberHex else bgDarkHex
                    val stroke = if (isStart) amberHex else SchematicWireMuted.toHex()
                    val r = if (isStart) CELL * 0.22f else CELL * 0.14f
                    sb.append("  <circle cx=\"${f(px)}\" cy=\"${f(py)}\" r=\"${f(r)}\" fill=\"$fill\" stroke=\"$stroke\" stroke-width=\"1.4\"/>\n")
                }
            }
        }

        // 5. Colored probe pin indicators
        val pinLookup = HashMap<PinRef, Pair<Float, Float>>()
        for (comp in circuit.components) {
            for ((pinName, gp) in comp.getPinGridPositions()) {
                pinLookup[PinRef(comp.id, pinName)] = sx(gp.x) to sy(gp.y)
            }
        }
        for (probe in circuit.probes) {
            if (probe.mode == ProbeMode.CURRENT) continue
            val (px, py) = pinLookup[PinRef(probe.targetCompId, probe.targetPin)] ?: continue
            val pHex = probe.color.toHex()
            sb.append("  <circle cx=\"${f(px)}\" cy=\"${f(py)}\" r=\"${f(CELL * 0.22f)}\" fill=\"$bgDarkHex\"/>\n")
            sb.append("  <circle cx=\"${f(px)}\" cy=\"${f(py)}\" r=\"${f(CELL * 0.16f)}\" fill=\"$pHex\"/>\n")
        }
        if (circuit.id == "rlc_sine_response" || circuit.id == "rlc_square_response") {
            val extraSrcs = if (circuit.id == "rlc_sine_response") {
                listOf("v_ac_c", "v_ac_l")
            } else {
                listOf("v_sq_l", "v_sq_c")
            }
            for (srcId in extraSrcs) {
                val (px, py) = pinLookup[PinRef(srcId, "pos")] ?: continue
                sb.append("  <circle cx=\"${f(px)}\" cy=\"${f(py)}\" r=\"${f(CELL * 0.22f)}\" fill=\"$bgDarkHex\"/>\n")
                sb.append("  <circle cx=\"${f(px)}\" cy=\"${f(py)}\" r=\"${f(CELL * 0.16f)}\" fill=\"$violetHex\"/>\n")
            }
        }

        // 6. RLC branch callouts matching reference screenshots
        if (circuit.id == "rlc_square_response" || circuit.id == "rlc_sine_response") {
            val isSquare = circuit.id == "rlc_square_response"
            val specs = listOf(
                Triple("r1", "Resistor", greenHex),
                Triple("c1", "Capacitor", if (isSquare) coralHex else amberHex),
                Triple("l1", "Inductor", if (isSquare) amberHex else coralHex)
            )
            for ((compId, title, colHex) in specs) {
                val comp = circuit.components.find { it.id == compId } ?: continue
                val px = sx(comp.gridX) + CELL * 2.4f
                val py = sy(comp.gridY) + 5f
                sb.append(
                    "  <text x=\"${f(px)}\" y=\"${f(py)}\" fill=\"$colHex\" " +
                        "font-family=\"sans-serif\" font-size=\"15\" font-weight=\"bold\" text-anchor=\"start\">${esc(title)}</text>\n"
                )
            }
        }

        sb.append("</svg>")
        return SvgSchematicDocument(
            svgXml = sb.toString(),
            bounds = bounds,
            routed = routed,
            viewWidth = viewW,
            viewHeight = viewH
        )
    }

    private fun appendComponentSvg(
        sb: StringBuilder,
        comp: CircuitComponent,
        cx: Float,
        cy: Float,
        strokeHex: String,
        useIecStyle: Boolean,
        probeAccentHex: String?,
        currentProbeHex: String?,
        sevenSegMask: Int?,
        symW: Float,
        bgMidHex: String,
        bgDarkHex: String,
        labelHex: String,
        primaryTextHex: String,
        secondaryTextHex: String,
        coralHex: String,
        violetHex: String,
        greenHex: String
    ) {
        val rot = comp.rotation
        val mirrored = (comp.params["mirror"] ?: 0.0) >= 0.5
        val labelFont = 9.2f
        val pinFont = 7.5f
        val icFont = 10.5f

        when (comp.type) {
            ComponentType.GROUND -> {
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\">\n")
                sb.append("    <line x1=\"0\" y1=\"0\" x2=\"0\" y2=\"${f(CELL * 0.6f)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.65f)}\" y1=\"${f(CELL * 0.6f)}\" x2=\"${f(CELL * 0.65f)}\" y2=\"${f(CELL * 0.6f)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.42f)}\" y1=\"${f(CELL * 0.9f)}\" x2=\"${f(CELL * 0.42f)}\" y2=\"${f(CELL * 0.9f)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.2f)}\" y1=\"${f(CELL * 1.2f)}\" x2=\"${f(CELL * 0.2f)}\" y2=\"${f(CELL * 1.2f)}\"/>\n")
                sb.append("  </g>\n")
            }

            ComponentType.RESISTOR -> {
                val rStroke = currentProbeHex ?: strokeHex
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$rStroke\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\" fill=\"none\">\n")
                if (useIecStyle) {
                    val boxW = CELL * 1.85f
                    val boxH = CELL * 0.72f
                    sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"0\" x2=\"${f(-boxW / 2f)}\" y2=\"0\"/>\n")
                    sb.append("    <line x1=\"${f(boxW / 2f)}\" y1=\"0\" x2=\"${f(CELL * 2f)}\" y2=\"0\"/>\n")
                    sb.append("    <rect x=\"${f(-boxW / 2f)}\" y=\"${f(-boxH / 2f)}\" width=\"${f(boxW)}\" height=\"${f(boxH)}\" fill=\"$bgMidHex\" stroke=\"$rStroke\"/>\n")
                } else {
                    sb.append(
                        "    <path d=\"M ${f(-CELL * 2f)} 0 L ${f(-CELL * 0.9f)} 0 " +
                            "L ${f(-CELL * 0.65f)} ${f(-CELL * 0.42f)} L ${f(-CELL * 0.25f)} ${f(CELL * 0.42f)} " +
                            "L ${f(CELL * 0.15f)} ${f(-CELL * 0.42f)} L ${f(CELL * 0.55f)} ${f(CELL * 0.42f)} " +
                            "L ${f(CELL * 0.9f)} 0 L ${f(CELL * 2f)} 0\"/>\n"
                    )
                }
                sb.append("  </g>\n")
                if (comp.label.isNotBlank()) {
                    if (rot % 180 == 0) {
                        sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy - CELL * 0.72f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                    } else {
                        sb.append("  <text x=\"${f(cx + CELL * 0.65f)}\" y=\"${f(cy + 3f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"start\">${esc(comp.label)}</text>\n")
                    }
                }
            }

            ComponentType.CAPACITOR -> {
                val cStroke = currentProbeHex ?: strokeHex
                val polarized = (comp.params["polarized"] ?: 0.0) >= 0.5
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke-linecap=\"round\">\n")
                if (polarized) {
                    val pCx = -CELL * 0.72f
                    val nCx = CELL * 0.72f
                    val capR = CELL * 0.42f
                    sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"0\" x2=\"${f(-CELL * 1.14f)}\" y2=\"0\" stroke=\"$cStroke\" stroke-width=\"${f(symW)}\"/>\n")
                    sb.append("    <line x1=\"${f(CELL * 1.14f)}\" y1=\"0\" x2=\"${f(CELL * 2f)}\" y2=\"0\" stroke=\"$cStroke\" stroke-width=\"${f(symW)}\"/>\n")
                    sb.append("    <circle cx=\"${f(pCx)}\" cy=\"0\" r=\"${f(capR)}\" fill=\"$coralHex\" fill-opacity=\"0.85\"/>\n")
                    sb.append("    <circle cx=\"${f(nCx)}\" cy=\"0\" r=\"${f(capR)}\" fill=\"$violetHex\" fill-opacity=\"0.85\"/>\n")
                    sb.append("    <line x1=\"${f(pCx - capR * 0.45f)}\" y1=\"0\" x2=\"${f(pCx + capR * 0.45f)}\" y2=\"0\" stroke=\"$bgDarkHex\" stroke-width=\"${f(symW * 1.1f)}\"/>\n")
                    sb.append("    <line x1=\"${f(pCx)}\" y1=\"${f(-capR * 0.45f)}\" x2=\"${f(pCx)}\" y2=\"${f(capR * 0.45f)}\" stroke=\"$bgDarkHex\" stroke-width=\"${f(symW * 1.1f)}\"/>\n")
                    if (rot % 180 == 0) {
                        sb.append("    <line x1=\"${f(nCx - capR * 0.45f)}\" y1=\"0\" x2=\"${f(nCx + capR * 0.45f)}\" y2=\"0\" stroke=\"$bgDarkHex\" stroke-width=\"${f(symW * 1.1f)}\"/>\n")
                    } else {
                        sb.append("    <line x1=\"${f(nCx)}\" y1=\"${f(-capR * 0.45f)}\" x2=\"${f(nCx)}\" y2=\"${f(capR * 0.45f)}\" stroke=\"$bgDarkHex\" stroke-width=\"${f(symW * 1.1f)}\"/>\n")
                    }
                    sb.append("    <line x1=\"${f(-CELL * 0.16f)}\" y1=\"${f(-CELL * 0.55f)}\" x2=\"${f(-CELL * 0.16f)}\" y2=\"${f(CELL * 0.55f)}\" stroke=\"$cStroke\" stroke-width=\"${f(symW * 1.2f)}\"/>\n")
                    sb.append("    <line x1=\"${f(CELL * 0.16f)}\" y1=\"${f(-CELL * 0.55f)}\" x2=\"${f(CELL * 0.16f)}\" y2=\"${f(CELL * 0.55f)}\" stroke=\"$cStroke\" stroke-width=\"${f(symW * 1.2f)}\"/>\n")
                } else {
                    sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"0\" x2=\"${f(-CELL * 0.25f)}\" y2=\"0\" stroke=\"$cStroke\" stroke-width=\"${f(symW)}\"/>\n")
                    sb.append("    <line x1=\"${f(CELL * 0.25f)}\" y1=\"0\" x2=\"${f(CELL * 2f)}\" y2=\"0\" stroke=\"$cStroke\" stroke-width=\"${f(symW)}\"/>\n")
                    sb.append("    <line x1=\"${f(-CELL * 0.25f)}\" y1=\"${f(-CELL * 0.65f)}\" x2=\"${f(-CELL * 0.25f)}\" y2=\"${f(CELL * 0.65f)}\" stroke=\"$cStroke\" stroke-width=\"${f(symW * 1.2f)}\"/>\n")
                    sb.append("    <line x1=\"${f(CELL * 0.25f)}\" y1=\"${f(-CELL * 0.65f)}\" x2=\"${f(CELL * 0.25f)}\" y2=\"${f(CELL * 0.65f)}\" stroke=\"$cStroke\" stroke-width=\"${f(symW * 1.2f)}\"/>\n")
                }
                sb.append("  </g>\n")
                if (comp.label.isNotBlank()) {
                    if (rot % 180 == 0) {
                        sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy - CELL * 0.85f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                    } else {
                        sb.append("  <text x=\"${f(cx + CELL * 0.85f)}\" y=\"${f(cy + 3f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"start\">${esc(comp.label)}</text>\n")
                    }
                }
            }

            ComponentType.INDUCTOR -> {
                val lStroke = currentProbeHex ?: strokeHex
                val coilW = CELL * 0.5f
                val rx = coilW * 0.5f
                val ry = coilW * 0.6f
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$lStroke\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\" fill=\"none\">\n")
                sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"0\" x2=\"${f(-CELL)}\" y2=\"0\"/>\n")
                sb.append("    <line x1=\"${f(CELL)}\" y1=\"0\" x2=\"${f(CELL * 2f)}\" y2=\"0\"/>\n")
                val d = StringBuilder("M ${f(-CELL)} 0")
                for (i in 0 until 4) {
                    val xEnd = -CELL + (i + 1) * coilW
                    d.append(" A ${f(rx)} ${f(ry)} 0 0 1 ${f(xEnd)} 0")
                }
                sb.append("    <path d=\"$d\"/>\n")
                sb.append("  </g>\n")
                if (comp.label.isNotBlank()) {
                    if (rot % 180 == 0) {
                        sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy - CELL * 0.85f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                    } else {
                        sb.append("  <text x=\"${f(cx + CELL * 0.65f)}\" y=\"${f(cy + 3f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"start\">${esc(comp.label)}</text>\n")
                    }
                }
            }

            ComponentType.VOLTAGE_DC,
            ComponentType.VOLTAGE_AC,
            ComponentType.VOLTAGE_PULSE -> {
                val r = CELL * 0.88f
                val ringHex = when (comp.type) {
                    ComponentType.VOLTAGE_AC -> CoralStart.toHex()
                    ComponentType.VOLTAGE_PULSE -> violetHex
                    else -> strokeHex
                }
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\">\n")
                sb.append("    <line x1=\"0\" y1=\"${f(-CELL * 2f)}\" x2=\"0\" y2=\"${f(-r)}\"/>\n")
                sb.append("    <line x1=\"0\" y1=\"${f(r)}\" x2=\"0\" y2=\"${f(CELL * 2f)}\"/>\n")
                sb.append("  </g>\n")
                sb.append("  <circle cx=\"${f(cx)}\" cy=\"${f(cy)}\" r=\"${f(r)}\" fill=\"$bgMidHex\" stroke=\"$ringHex\" stroke-width=\"${f(symW)}\"/>\n")
                when (comp.type) {
                    ComponentType.VOLTAGE_DC -> {
                        sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\">\n")
                        sb.append("    <line x1=\"${f(-r * 0.25f)}\" y1=\"${f(-r * 0.35f)}\" x2=\"${f(r * 0.25f)}\" y2=\"${f(-r * 0.35f)}\"/>\n")
                        sb.append("    <line x1=\"0\" y1=\"${f(-r * 0.6f)}\" x2=\"0\" y2=\"${f(-r * 0.1f)}\"/>\n")
                        sb.append("    <line x1=\"${f(-r * 0.25f)}\" y1=\"${f(r * 0.35f)}\" x2=\"${f(r * 0.25f)}\" y2=\"${f(r * 0.35f)}\"/>\n")
                        sb.append("  </g>\n")
                    }
                    ComponentType.VOLTAGE_AC -> {
                        sb.append(
                            "  <path d=\"M ${f(cx - r * 0.5f)} ${f(cy)} " +
                                "Q ${f(cx - r * 0.25f)} ${f(cy - r * 0.5f)} ${f(cx)} ${f(cy)} " +
                                "Q ${f(cx + r * 0.25f)} ${f(cy + r * 0.5f)} ${f(cx + r * 0.5f)} ${f(cy)}\" " +
                                "fill=\"none\" stroke=\"$ringHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\"/>\n"
                        )
                    }
                    ComponentType.VOLTAGE_PULSE -> {
                        val isCurrentSymbol = (comp.params["isCurrentSymbol"] ?: 0.0) >= 0.5
                        val isTri = (comp.params["isTriangle"] ?: 0.0) >= 0.5
                        if (isCurrentSymbol) {
                            sb.append("  <circle cx=\"${f(cx)}\" cy=\"${f(cy)}\" r=\"${f(r)}\" fill=\"$coralHex\" fill-opacity=\"0.24\" stroke=\"$coralHex\" stroke-width=\"${f(symW)}\"/>\n")
                            sb.append("  <line x1=\"${f(cx)}\" y1=\"${f(cy - r * 0.42f)}\" x2=\"${f(cx)}\" y2=\"${f(cy + r * 0.42f)}\" stroke=\"$primaryTextHex\" stroke-width=\"${f(symW * 1.55f)}\" stroke-linecap=\"round\"/>\n")
                        } else if (isTri) {
                            sb.append(
                                "  <polyline points=\"${f(cx - r * 0.5f)},${f(cy + r * 0.22f)} " +
                                    "${f(cx - r * 0.25f)},${f(cy + r * 0.22f)} ${f(cx)},${f(cy - r * 0.28f)} " +
                                    "${f(cx + r * 0.25f)},${f(cy + r * 0.22f)} ${f(cx + r * 0.5f)},${f(cy + r * 0.22f)}\" " +
                                    "fill=\"none\" stroke=\"$ringHex\" stroke-width=\"${f(symW)}\"/>\n"
                            )
                        } else {
                            sb.append(
                                "  <polyline points=\"${f(cx - r * 0.5f)},${f(cy + r * 0.2f)} " +
                                    "${f(cx - r * 0.2f)},${f(cy + r * 0.2f)} ${f(cx - r * 0.2f)},${f(cy - r * 0.25f)} " +
                                    "${f(cx + r * 0.2f)},${f(cy - r * 0.25f)} ${f(cx + r * 0.2f)},${f(cy + r * 0.2f)} " +
                                    "${f(cx + r * 0.5f)},${f(cy + r * 0.2f)}\" " +
                                    "fill=\"none\" stroke=\"$ringHex\" stroke-width=\"${f(symW)}\"/>\n"
                            )
                        }
                    }
                    ComponentType.GROUND,
                    ComponentType.RESISTOR,
                    ComponentType.CAPACITOR,
                    ComponentType.INDUCTOR,
                    ComponentType.VOLTMETER,
                    ComponentType.DIODE,
                    ComponentType.LED,
                    ComponentType.RGB_LED,
                    ComponentType.OPAMP,
                    ComponentType.TIMER_555,
                    ComponentType.GILBERT_CELL,
                    ComponentType.DFF,
                    ComponentType.NPN_BJT,
                    ComponentType.NMOS,
                    ComponentType.LOGIC_AND,
                    ComponentType.LOGIC_OR,
                    ComponentType.LOGIC_NOT,
                    ComponentType.LOGIC_XOR,
                    ComponentType.ADC_4BIT,
                    ComponentType.DAC_4BIT,
                    ComponentType.SEVEN_SEG_DECODER,
                    ComponentType.SEVEN_SEG_DISPLAY,
                    ComponentType.SPDT_RELAY,
                    ComponentType.TRANSFORMER,
                    ComponentType.SWITCH_SPST -> {}
                }
                if (comp.label.isNotBlank()) {
                    if (rot % 180 != 0) {
                        sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy - r - 6f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                    } else {
                        sb.append("  <text x=\"${f(cx + r + 5f)}\" y=\"${f(cy + 3.5f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"start\">${esc(comp.label)}</text>\n")
                    }
                }
            }

            ComponentType.VOLTMETER -> {
                val r = CELL * 0.92f
                val accent = probeAccentHex ?: greenHex
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\">\n")
                sb.append("    <line x1=\"0\" y1=\"${f(-CELL * 2f)}\" x2=\"0\" y2=\"${f(-r)}\"/>\n")
                sb.append("    <line x1=\"0\" y1=\"${f(r)}\" x2=\"0\" y2=\"${f(CELL * 2f)}\"/>\n")
                sb.append("  </g>\n")
                sb.append("  <circle cx=\"${f(cx)}\" cy=\"${f(cy)}\" r=\"${f(r)}\" fill=\"$bgMidHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                sb.append(
                    "  <path d=\"M ${f(cx - r * 0.65f)} ${f(cy + r * 0.1f)} " +
                        "C ${f(cx - r * 0.25f)} ${f(cy - r * 0.65f)}, ${f(cx + r * 0.15f)} ${f(cy + r * 0.65f)}, ${f(cx + r * 0.55f)} ${f(cy + r * 0.15f)}\" " +
                        "fill=\"none\" stroke=\"$accent\" stroke-width=\"${f(symW * 1.15f)}\" stroke-linecap=\"round\"/>\n"
                )
                sb.append("  <circle cx=\"${f(cx + r * 0.55f)}\" cy=\"${f(cy + r * 0.15f)}\" r=\"2.6\" fill=\"$accent\"/>\n")
                val normRot = ((rot % 360) + 360) % 360
                when (normRot) {
                    270 -> {
                        sb.append("  <text x=\"${f(cx - r - 6f)}\" y=\"${f(cy - 4f)}\" fill=\"$accent\" font-family=\"monospace\" font-size=\"11\" font-weight=\"bold\" text-anchor=\"middle\">+</text>\n")
                        sb.append("  <text x=\"${f(cx + r + 6f)}\" y=\"${f(cy - 4f)}\" fill=\"$accent\" font-family=\"monospace\" font-size=\"11\" font-weight=\"bold\" text-anchor=\"middle\">−</text>\n")
                    }
                    90 -> {
                        sb.append("  <text x=\"${f(cx - r - 6f)}\" y=\"${f(cy - 4f)}\" fill=\"$accent\" font-family=\"monospace\" font-size=\"11\" font-weight=\"bold\" text-anchor=\"middle\">−</text>\n")
                        sb.append("  <text x=\"${f(cx + r + 6f)}\" y=\"${f(cy - 4f)}\" fill=\"$accent\" font-family=\"monospace\" font-size=\"11\" font-weight=\"bold\" text-anchor=\"middle\">+</text>\n")
                    }
                    else -> {
                        sb.append("  <text x=\"${f(cx - r * 0.55f)}\" y=\"${f(cy - r - 3f)}\" fill=\"$accent\" font-family=\"monospace\" font-size=\"11\" font-weight=\"bold\" text-anchor=\"end\">+</text>\n")
                        sb.append("  <text x=\"${f(cx - r * 0.55f)}\" y=\"${f(cy + r + 11f)}\" fill=\"$accent\" font-family=\"monospace\" font-size=\"11\" font-weight=\"bold\" text-anchor=\"end\">−</text>\n")
                    }
                }
            }

            ComponentType.DIODE,
            ComponentType.LED -> {
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\">\n")
                sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"0\" x2=\"${f(-CELL * 0.45f)}\" y2=\"0\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.45f)}\" y1=\"0\" x2=\"${f(CELL * 2f)}\" y2=\"0\"/>\n")
                sb.append("    <polygon points=\"${f(-CELL * 0.45f)},${f(-CELL * 0.55f)} ${f(-CELL * 0.45f)},${f(CELL * 0.55f)} ${f(CELL * 0.45f)},0\" fill=\"$bgMidHex\" stroke=\"$strokeHex\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.45f)}\" y1=\"${f(-CELL * 0.55f)}\" x2=\"${f(CELL * 0.45f)}\" y2=\"${f(CELL * 0.55f)}\"/>\n")
                if (comp.type == ComponentType.LED) {
                    sb.append("    <line x1=\"${f(CELL * 0.1f)}\" y1=\"${f(-CELL * 0.7f)}\" x2=\"${f(CELL * 0.6f)}\" y2=\"${f(-CELL * 1.15f)}\" stroke-width=\"${f(symW * 0.85f)}\"/>\n")
                    sb.append("    <line x1=\"${f(CELL * 0.45f)}\" y1=\"${f(-CELL * 0.55f)}\" x2=\"${f(CELL * 0.95f)}\" y2=\"${f(-CELL * 1.0f)}\" stroke-width=\"${f(symW * 0.85f)}\"/>\n")
                }
                sb.append("  </g>\n")
                if (!useIecStyle && comp.label.isNotBlank()) {
                    if (rot % 180 == 0) {
                        sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy - CELL * 0.9f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                    } else {
                        sb.append("  <text x=\"${f(cx + CELL * 0.8f)}\" y=\"${f(cy + 3f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"start\">${esc(comp.label)}</text>\n")
                    }
                }
            }

            ComponentType.RGB_LED -> {
                val redHex = "#E57373"
                val greenPinHex = "#79C267"
                val violetHex = "#9B7EF5"
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\">\n")
                sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"0\" x2=\"${f(-CELL * 0.45f)}\" y2=\"0\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.45f)}\" y1=\"${f(-CELL * 0.65f)}\" x2=\"${f(-CELL * 0.45f)}\" y2=\"${f(CELL * 0.65f)}\"/>\n")
                sb.append("    <polygon points=\"${f(CELL * 0.4f)},${f(-CELL * 0.65f)} ${f(CELL * 0.4f)},${f(CELL * 0.65f)} ${f(-CELL * 0.45f)},0\" fill=\"$bgMidHex\" stroke=\"$strokeHex\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.1f)}\" y1=\"${f(CELL * 0.65f)}\" x2=\"${f(-CELL * 0.55f)}\" y2=\"${f(CELL * 1.15f)}\" stroke-width=\"${f(symW * 0.85f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.25f)}\" y1=\"${f(CELL * 0.65f)}\" x2=\"${f(-CELL * 0.2f)}\" y2=\"${f(CELL * 1.15f)}\" stroke-width=\"${f(symW * 0.85f)}\"/>\n")
                sb.append("    <polyline points=\"${f(CELL * 0.4f)},${f(-CELL * 0.35f)} ${f(CELL * 1.0f)},${f(-CELL * 0.35f)} ${f(CELL * 1.0f)},${f(-CELL)} ${f(CELL * 2f)},${f(-CELL)}\" fill=\"none\" stroke=\"$redHex\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.4f)}\" y1=\"0\" x2=\"${f(CELL * 2f)}\" y2=\"0\" stroke=\"$greenPinHex\"/>\n")
                sb.append("    <polyline points=\"${f(CELL * 0.4f)},${f(CELL * 0.35f)} ${f(CELL * 1.0f)},${f(CELL * 0.35f)} ${f(CELL * 1.0f)},${f(CELL)} ${f(CELL * 2f)},${f(CELL)}\" fill=\"none\" stroke=\"$violetHex\"/>\n")
                sb.append("  </g>\n")
            }

            ComponentType.OPAMP -> {
                val flipped = (comp.params["flipInputs"] ?: 0.0) >= 0.5
                val plusY = if (flipped) CELL * 0.75f else -CELL * 0.75f
                val minusY = if (flipped) -CELL * 0.75f else CELL * 0.75f
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\">\n")
                sb.append("    <polygon points=\"${f(-CELL * 1.3f)},${f(-CELL * 1.4f)} ${f(-CELL * 1.3f)},${f(CELL * 1.4f)} ${f(CELL * 1.3f)},0\" fill=\"$bgMidHex\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"${f(-CELL)}\" x2=\"${f(-CELL * 1.3f)}\" y2=\"${f(-CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"${f(CELL)}\" x2=\"${f(-CELL * 1.3f)}\" y2=\"${f(CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 1.3f)}\" y1=\"0\" x2=\"${f(CELL * 2f)}\" y2=\"0\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 1.05f)}\" y1=\"${f(plusY)}\" x2=\"${f(-CELL * 0.7f)}\" y2=\"${f(plusY)}\" stroke-width=\"${f(symW * 0.8f)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.875f)}\" y1=\"${f(plusY - CELL * 0.17f)}\" x2=\"${f(-CELL * 0.875f)}\" y2=\"${f(plusY + CELL * 0.17f)}\" stroke-width=\"${f(symW * 0.8f)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 1.05f)}\" y1=\"${f(minusY)}\" x2=\"${f(-CELL * 0.7f)}\" y2=\"${f(minusY)}\" stroke-width=\"${f(symW * 0.8f)}\"/>\n")
                sb.append("  </g>\n")
                if ((comp.params["gain"] ?: 0.0) >= 50000.0) {
                    val normRot = ((rot % 360) + 360) % 360
                    val gx = if (normRot == 270 || normRot == 90) cx else cx - CELL * 0.1f
                    val gy = when (normRot) {
                        270 -> cy + CELL * 0.45f
                        90 -> cy - CELL * 0.25f
                        else -> cy + 3f
                    }
                    sb.append("  <text x=\"${f(gx)}\" y=\"${f(gy)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"middle\">100 kV/V</text>\n")
                } else if (comp.label.isNotBlank()) {
                    sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy - CELL * 1.6f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                }
            }

            ComponentType.TIMER_555 -> {
                val w = CELL * 4.4f
                val h = CELL * 4.4f
                val left = cx - w / 2f
                val top = cy - h / 2f
                sb.append("  <rect x=\"${f(left)}\" y=\"${f(top)}\" width=\"${f(w)}\" height=\"${f(h)}\" rx=\"4\" fill=\"$bgMidHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                sb.append("  <g stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\">\n")
                sb.append("    <line x1=\"${f(cx - CELL)}\" y1=\"${f(cy - CELL * 3f)}\" x2=\"${f(cx - CELL)}\" y2=\"${f(top)}\"/>\n")
                sb.append("    <line x1=\"${f(cx + CELL)}\" y1=\"${f(cy - CELL * 3f)}\" x2=\"${f(cx + CELL)}\" y2=\"${f(top)}\"/>\n")
                sb.append("    <line x1=\"${f(cx)}\" y1=\"${f(top + h)}\" x2=\"${f(cx)}\" y2=\"${f(cy + CELL * 3f)}\"/>\n")
                sb.append("    <line x1=\"${f(cx - CELL * 3f)}\" y1=\"${f(cy - CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy - CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(cx - CELL * 3f)}\" y1=\"${f(cy)}\" x2=\"${f(left)}\" y2=\"${f(cy)}\"/>\n")
                sb.append("    <line x1=\"${f(cx - CELL * 3f)}\" y1=\"${f(cy + CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy + CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(left + w)}\" y1=\"${f(cy)}\" x2=\"${f(cx + CELL * 3f)}\" y2=\"${f(cy)}\"/>\n")
                sb.append("    <line x1=\"${f(left + w)}\" y1=\"${f(cy + CELL)}\" x2=\"${f(cx + CELL * 3f)}\" y2=\"${f(cy + CELL)}\"/>\n")
                sb.append("  </g>\n")
                sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy + 4f)}\" fill=\"$primaryTextHex\" font-family=\"sans-serif\" font-size=\"${f(icFont)}\" font-weight=\"bold\" text-anchor=\"middle\">555</text>\n")
                sb.append("  <text x=\"${f(cx - CELL)}\" y=\"${f(top + 9f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"middle\">res</text>\n")
                sb.append("  <text x=\"${f(cx + CELL)}\" y=\"${f(top + 9f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"middle\">vcc</text>\n")
                sb.append("  <text x=\"${f(cx)}\" y=\"${f(top + h - 4f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"middle\">gnd</text>\n")
                sb.append("  <text x=\"${f(left + 4f)}\" y=\"${f(cy - CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">dis</text>\n")
                sb.append("  <text x=\"${f(left + 4f)}\" y=\"${f(cy + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">thr</text>\n")
                sb.append("  <text x=\"${f(left + 4f)}\" y=\"${f(cy + CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">trig</text>\n")
                sb.append("  <text x=\"${f(left + w - 4f)}\" y=\"${f(cy + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"end\">out</text>\n")
                sb.append("  <text x=\"${f(left + w - 4f)}\" y=\"${f(cy + CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"end\">ctrl</text>\n")
            }

            ComponentType.GILBERT_CELL -> {
                val w = CELL * 3.0f
                val h = CELL * 3.0f
                val left = cx - w / 2f
                val top = cy - h / 2f
                sb.append("  <rect x=\"${f(left)}\" y=\"${f(top)}\" width=\"${f(w)}\" height=\"${f(h)}\" rx=\"6\" fill=\"$bgMidHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                sb.append("  <g stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\">\n")
                sb.append("    <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy - CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy - CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy + CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy + CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(cx)}\" y1=\"${f(cy - CELL * 2f)}\" x2=\"${f(cx)}\" y2=\"${f(top)}\"/>\n")
                sb.append("    <line x1=\"${f(cx)}\" y1=\"${f(top + h)}\" x2=\"${f(cx)}\" y2=\"${f(cy + CELL * 2f)}\"/>\n")
                sb.append("    <line x1=\"${f(left + w)}\" y1=\"${f(cy)}\" x2=\"${f(cx + CELL * 2f)}\" y2=\"${f(cy)}\"/>\n")
                sb.append("  </g>\n")
                sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy + 4f)}\" fill=\"$primaryTextHex\" font-family=\"sans-serif\" font-size=\"${f(icFont)}\" font-weight=\"bold\" text-anchor=\"middle\">×</text>\n")
                if (comp.label.isNotBlank()) {
                    sb.append("  <text x=\"${f(cx)}\" y=\"${f(top - 5f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                }
            }

            ComponentType.DFF -> {
                val w = CELL * 3.2f
                val h = CELL * 3.2f
                val left = cx - w / 2f
                val top = cy - h / 2f
                sb.append("  <rect x=\"${f(left)}\" y=\"${f(top)}\" width=\"${f(w)}\" height=\"${f(h)}\" rx=\"4\" fill=\"$bgMidHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                sb.append("  <g stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\">\n")
                sb.append("    <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy - CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy - CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy + CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy + CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(left + w)}\" y1=\"${f(cy - CELL)}\" x2=\"${f(cx + CELL * 2f)}\" y2=\"${f(cy - CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(left + w)}\" y1=\"${f(cy + CELL)}\" x2=\"${f(cx + CELL * 2f)}\" y2=\"${f(cy + CELL)}\"/>\n")
                sb.append("    <polyline points=\"${f(left)},${f(cy + CELL - CELL * 0.35f)} ${f(left + CELL * 0.45f)},${f(cy + CELL)} ${f(left)},${f(cy + CELL + CELL * 0.35f)}\" fill=\"none\" stroke-width=\"${f(symW * 0.85f)}\"/>\n")
                sb.append("  </g>\n")
                sb.append("  <text x=\"${f(left + 4f)}\" y=\"${f(cy - CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">D</text>\n")
                sb.append("  <text x=\"${f(left + 8f)}\" y=\"${f(cy + CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">CLK</text>\n")
                sb.append("  <text x=\"${f(left + w - 4f)}\" y=\"${f(cy - CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"end\">Q</text>\n")
                sb.append("  <text x=\"${f(left + w - 4f)}\" y=\"${f(cy + CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"end\">Q̄</text>\n")
            }

            ComponentType.NPN_BJT -> {
                val sxMir = if (mirrored) -1 else 1
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot) scale($sxMir,1)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\" stroke-linejoin=\"round\">\n")
                sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"0\" x2=\"${f(-CELL * 0.35f)}\" y2=\"0\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.35f)}\" y1=\"${f(-CELL * 0.85f)}\" x2=\"${f(-CELL * 0.35f)}\" y2=\"${f(CELL * 0.85f)}\" stroke-width=\"${f(symW * 1.3f)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.35f)}\" y1=\"${f(-CELL * 0.42f)}\" x2=\"${f(CELL)}\" y2=\"${f(-CELL * 1.55f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL)}\" y1=\"${f(-CELL * 1.55f)}\" x2=\"${f(CELL)}\" y2=\"${f(-CELL * 2f)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.35f)}\" y1=\"${f(CELL * 0.42f)}\" x2=\"${f(CELL)}\" y2=\"${f(CELL * 1.55f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL)}\" y1=\"${f(CELL * 1.55f)}\" x2=\"${f(CELL)}\" y2=\"${f(CELL * 2f)}\"/>\n")
                sb.append("    <polygon points=\"${f(CELL * 0.92f)},${f(CELL * 1.48f)} ${f(CELL * 0.40f)},${f(CELL * 1.32f)} ${f(CELL * 0.68f)},${f(CELL * 0.96f)}\" fill=\"$strokeHex\" stroke=\"none\"/>\n")
                sb.append("  </g>\n")
            }

            ComponentType.NMOS -> {
                val sxMir = if (mirrored) -1 else 1
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot) scale($sxMir,1)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\">\n")
                sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"${f(CELL * 0.55f)}\" x2=\"${f(-CELL * 2f)}\" y2=\"0\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 2f)}\" y1=\"${f(CELL * 0.55f)}\" x2=\"${f(-CELL * 0.35f)}\" y2=\"${f(CELL * 0.55f)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.35f)}\" y1=\"${f(-CELL * 0.7f)}\" x2=\"${f(-CELL * 0.35f)}\" y2=\"${f(CELL * 0.7f)}\" stroke-width=\"${f(symW * 1.15f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.08f)}\" y1=\"${f(-CELL * 0.72f)}\" x2=\"${f(CELL * 0.08f)}\" y2=\"${f(-CELL * 0.32f)}\" stroke-width=\"${f(symW * 1.1f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.08f)}\" y1=\"${f(-CELL * 0.18f)}\" x2=\"${f(CELL * 0.08f)}\" y2=\"${f(CELL * 0.22f)}\" stroke-width=\"${f(symW * 1.1f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.08f)}\" y1=\"${f(CELL * 0.36f)}\" x2=\"${f(CELL * 0.08f)}\" y2=\"${f(CELL * 0.76f)}\" stroke-width=\"${f(symW * 1.1f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.08f)}\" y1=\"${f(-CELL * 0.52f)}\" x2=\"${f(CELL)}\" y2=\"${f(-CELL * 0.52f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL)}\" y1=\"${f(-CELL * 0.52f)}\" x2=\"${f(CELL)}\" y2=\"${f(-CELL * 2f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.08f)}\" y1=\"${f(CELL * 0.02f)}\" x2=\"${f(CELL)}\" y2=\"${f(CELL * 0.02f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.08f)}\" y1=\"${f(CELL * 0.56f)}\" x2=\"${f(CELL)}\" y2=\"${f(CELL * 0.56f)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL)}\" y1=\"${f(CELL * 0.02f)}\" x2=\"${f(CELL)}\" y2=\"${f(CELL * 2f)}\"/>\n")
                sb.append("  </g>\n")
                if (comp.label.isNotBlank()) {
                    val normRot = ((rot % 360) + 360) % 360
                    when (normRot) {
                        270 -> sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy - CELL * 1.65f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                        90 -> sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy + CELL * 2.15f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                        else -> sb.append("  <text x=\"${f(cx - CELL * 1.55f)}\" y=\"${f(cy - CELL * 0.85f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                    }
                }
            }

            ComponentType.LOGIC_AND,
            ComponentType.LOGIC_OR,
            ComponentType.LOGIC_NOT,
            ComponentType.LOGIC_XOR -> {
                val w = CELL * 2.6f
                val h = CELL * 2.6f
                val left = cx - w / 2f
                val top = cy - h / 2f
                if (comp.type == ComponentType.LOGIC_AND) {
                    val r = h / 2f
                    sb.append(
                        "  <path d=\"M ${f(left)} ${f(top)} L ${f(cx)} ${f(top)} " +
                            "A ${f(r)} ${f(r)} 0 0 1 ${f(cx)} ${f(top + h)} L ${f(left)} ${f(top + h)} Z\" " +
                            "fill=\"$bgDarkHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linejoin=\"round\"/>\n"
                    )
                    sb.append("  <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy - CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy - CELL)}\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                    sb.append("  <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy + CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy + CELL)}\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                    sb.append("  <line x1=\"${f(cx + r)}\" y1=\"${f(cy)}\" x2=\"${f(cx + CELL * 2f)}\" y2=\"${f(cy)}\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                    sb.append("  <text x=\"${f(cx - CELL * 0.1f)}\" y=\"${f(cy + 4f)}\" fill=\"$primaryTextHex\" font-family=\"sans-serif\" font-size=\"${f(icFont)}\" font-weight=\"bold\" text-anchor=\"middle\">&amp;</text>\n")
                } else {
                    sb.append("  <rect x=\"${f(left)}\" y=\"${f(top)}\" width=\"${f(w)}\" height=\"${f(h)}\" rx=\"6\" fill=\"$bgDarkHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                    if (comp.type == ComponentType.LOGIC_NOT) {
                        sb.append("  <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy)}\" x2=\"${f(left)}\" y2=\"${f(cy)}\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                    } else {
                        sb.append("  <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy - CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy - CELL)}\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                        sb.append("  <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy + CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy + CELL)}\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                    }
                    sb.append("  <line x1=\"${f(left + w)}\" y1=\"${f(cy)}\" x2=\"${f(cx + CELL * 2f)}\" y2=\"${f(cy)}\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                    sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy + 4f)}\" fill=\"$primaryTextHex\" font-family=\"sans-serif\" font-size=\"${f(icFont)}\" font-weight=\"bold\" text-anchor=\"middle\">${esc(comp.type.shortCode)}</text>\n")
                }
            }

            ComponentType.ADC_4BIT -> {
                val w = CELL * 3.2f
                val h = CELL * 4.4f
                val left = cx - w / 2f
                val top = cy - CELL * 1.8f
                sb.append("  <rect x=\"${f(left)}\" y=\"${f(top)}\" width=\"${f(w)}\" height=\"${f(h)}\" fill=\"$bgMidHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                sb.append("  <g stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\">\n")
                sb.append("    <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy - CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy - CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy + CELL * 2f)}\" x2=\"${f(left)}\" y2=\"${f(cy + CELL * 2f)}\"/>\n")
                for (dy in -1..2) {
                    sb.append("    <line x1=\"${f(left + w)}\" y1=\"${f(cy + dy * CELL)}\" x2=\"${f(cx + CELL * 2f)}\" y2=\"${f(cy + dy * CELL)}\"/>\n")
                }
                sb.append("  </g>\n")
                sb.append("  <text x=\"${f(left + 3f)}\" y=\"${f(cy - CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">in</text>\n")
                sb.append("  <text x=\"${f(left + 3f)}\" y=\"${f(cy + CELL * 2f + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">clock</text>\n")
                listOf("A", "B", "C", "D").forEachIndexed { i, lbl ->
                    sb.append("  <text x=\"${f(left + w - 3f)}\" y=\"${f(cy + (i - 1) * CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"end\">$lbl</text>\n")
                }
            }

            ComponentType.DAC_4BIT -> {
                val w = CELL * 3.2f
                val h = CELL * 4.4f
                val left = cx - w / 2f
                val top = cy - CELL * 1.8f
                sb.append("  <rect x=\"${f(left)}\" y=\"${f(top)}\" width=\"${f(w)}\" height=\"${f(h)}\" fill=\"$bgMidHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                sb.append("  <g stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\">\n")
                for (dy in -1..2) {
                    sb.append("    <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy + dy * CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy + dy * CELL)}\"/>\n")
                }
                sb.append("    <line x1=\"${f(left + w)}\" y1=\"${f(cy - CELL)}\" x2=\"${f(cx + CELL * 2f)}\" y2=\"${f(cy - CELL)}\"/>\n")
                sb.append("  </g>\n")
                listOf("A", "B", "C", "D").forEachIndexed { i, lbl ->
                    sb.append("  <text x=\"${f(left + 3f)}\" y=\"${f(cy + (i - 1) * CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">$lbl</text>\n")
                }
                sb.append("  <text x=\"${f(left + w - 3f)}\" y=\"${f(cy - CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"end\">out</text>\n")
            }

            ComponentType.SEVEN_SEG_DECODER -> {
                val w = CELL * 3.2f
                val h = CELL * 7.2f
                val left = cx - w / 2f
                val top = cy - h / 2f
                sb.append("  <rect x=\"${f(left)}\" y=\"${f(top)}\" width=\"${f(w)}\" height=\"${f(h)}\" fill=\"$bgMidHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                sb.append("  <g stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\">\n")
                for (dy in -3..0) {
                    sb.append("    <line x1=\"${f(cx - CELL * 2f)}\" y1=\"${f(cy + dy * CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy + dy * CELL)}\"/>\n")
                }
                for (dy in -3..3) {
                    sb.append("    <line x1=\"${f(left + w)}\" y1=\"${f(cy + dy * CELL)}\" x2=\"${f(cx + CELL * 2f)}\" y2=\"${f(cy + dy * CELL)}\"/>\n")
                }
                sb.append("  </g>\n")
                listOf("A", "B", "C", "D").forEachIndexed { i, lbl ->
                    sb.append("  <text x=\"${f(left + 3f)}\" y=\"${f(cy + (i - 3) * CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">$lbl</text>\n")
                }
                listOf("a", "b", "c", "d", "e", "f", "g").forEachIndexed { i, lbl ->
                    sb.append("  <text x=\"${f(left + w - 3f)}\" y=\"${f(cy + (i - 3) * CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"end\">$lbl</text>\n")
                }
            }

            ComponentType.SEVEN_SEG_DISPLAY -> {
                val w = CELL * 5.2f
                val h = CELL * 7.2f
                val left = cx - w / 2f
                val top = cy - h / 2f
                sb.append("  <rect x=\"${f(left)}\" y=\"${f(top)}\" width=\"${f(w)}\" height=\"${f(h)}\" fill=\"$bgMidHex\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\"/>\n")
                sb.append("  <g stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\">\n")
                for (dy in -3..3) {
                    sb.append("    <line x1=\"${f(cx - CELL * 3f)}\" y1=\"${f(cy + dy * CELL)}\" x2=\"${f(left)}\" y2=\"${f(cy + dy * CELL)}\"/>\n")
                }
                sb.append("    <line x1=\"${f(left + w)}\" y1=\"${f(cy)}\" x2=\"${f(cx + CELL * 3f)}\" y2=\"${f(cy)}\"/>\n")
                sb.append("  </g>\n")
                listOf("a", "b", "c", "d", "e", "f", "g").forEachIndexed { i, lbl ->
                    sb.append("  <text x=\"${f(left + 3f)}\" y=\"${f(cy + (i - 3) * CELL + 3f)}\" fill=\"$secondaryTextHex\" font-family=\"monospace\" font-size=\"${f(pinFont)}\" text-anchor=\"start\">$lbl</text>\n")
                }

                val mask = sevenSegMask ?: 0b1101101
                val segOn = "#4BFF1A"
                val segOff = "#1E291E"
                val dx = cx + CELL * 0.25f
                val segW = CELL * 1.45f
                val segH = CELL * 1.55f
                val skew = CELL * 0.16f
                val segThick = (CELL * 0.34f).coerceAtLeast(3.5f)
                val topX1 = dx - segW * 0.5f + skew
                val topX2 = dx + segW * 0.5f + skew
                val midX1 = dx - segW * 0.5f
                val midX2 = dx + segW * 0.5f
                val botX1 = dx - segW * 0.5f - skew
                val botX2 = dx + segW * 0.5f - skew

                fun segLine(x1: Float, y1: Float, x2: Float, y2: Float, on: Boolean) {
                    val c = if (on) segOn else segOff
                    sb.append("  <line x1=\"${f(x1)}\" y1=\"${f(y1)}\" x2=\"${f(x2)}\" y2=\"${f(y2)}\" stroke=\"$c\" stroke-width=\"${f(segThick)}\" stroke-linecap=\"round\"/>\n")
                }
                segLine(topX1, cy - segH, topX2, cy - segH, (mask and (1 shl 0)) != 0)
                segLine(topX2, cy - segH, midX2, cy, (mask and (1 shl 1)) != 0)
                segLine(midX2, cy, botX2, cy + segH, (mask and (1 shl 2)) != 0)
                segLine(botX1, cy + segH, botX2, cy + segH, (mask and (1 shl 3)) != 0)
                segLine(midX1, cy, botX1, cy + segH, (mask and (1 shl 4)) != 0)
                segLine(topX1, cy - segH, midX1, cy, (mask and (1 shl 5)) != 0)
                segLine(midX1, cy, midX2, cy, (mask and (1 shl 6)) != 0)
                sb.append("  <circle cx=\"${f(botX2 + CELL * 0.45f)}\" cy=\"${f(cy + segH)}\" r=\"${f(segThick * 0.55f)}\" fill=\"$segOff\"/>\n")
            }

            ComponentType.SPDT_RELAY -> {
                val sxMir = if (mirrored) -1 else 1
                val coilX = -CELL * 2f
                val loopH = CELL * 0.5f
                val comY = -CELL * 0.8f
                val contactY = CELL * 0.8f
                val comX = CELL * 2f
                val noX = CELL * 1f
                val ncX = CELL * 3f
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot) scale($sxMir,1)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\" fill=\"none\">\n")
                sb.append("    <line x1=\"${f(coilX)}\" y1=\"${f(-CELL * 2f)}\" x2=\"${f(coilX)}\" y2=\"${f(-CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(coilX)}\" y1=\"${f(CELL)}\" x2=\"${f(coilX)}\" y2=\"${f(CELL * 2f)}\"/>\n")
                val coilD = StringBuilder("M ${f(coilX)} ${f(-CELL)}")
                for (i in 0 until 4) {
                    val yNext = -CELL + (i + 1) * loopH
                    coilD.append(" A ${f(loopH * 0.55f)} ${f(loopH * 0.5f)} 0 0 1 ${f(coilX)} ${f(yNext)}")
                }
                sb.append("    <path d=\"$coilD\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 1.15f)}\" y1=\"${f(-CELL * 0.95f)}\" x2=\"${f(-CELL * 1.15f)}\" y2=\"${f(CELL * 0.95f)}\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.78f)}\" y1=\"${f(-CELL * 0.95f)}\" x2=\"${f(-CELL * 0.78f)}\" y2=\"${f(CELL * 0.95f)}\"/>\n")
                sb.append("    <line x1=\"${f(comX)}\" y1=\"${f(-CELL * 2f)}\" x2=\"${f(comX)}\" y2=\"${f(comY)}\"/>\n")
                sb.append("    <line x1=\"${f(noX)}\" y1=\"${f(contactY)}\" x2=\"${f(noX)}\" y2=\"${f(CELL * 2f)}\"/>\n")
                sb.append("    <line x1=\"${f(ncX)}\" y1=\"${f(contactY)}\" x2=\"${f(ncX)}\" y2=\"${f(CELL * 2f)}\"/>\n")
                sb.append("    <circle cx=\"${f(comX)}\" cy=\"${f(comY)}\" r=\"2.2\" fill=\"$strokeHex\" stroke=\"none\"/>\n")
                sb.append("    <circle cx=\"${f(noX)}\" cy=\"${f(contactY)}\" r=\"2.2\" fill=\"$strokeHex\" stroke=\"none\"/>\n")
                sb.append("    <circle cx=\"${f(ncX)}\" cy=\"${f(contactY)}\" r=\"2.2\" fill=\"$strokeHex\" stroke=\"none\"/>\n")
                sb.append("    <line x1=\"${f(comX)}\" y1=\"${f(comY)}\" x2=\"${f(noX + CELL * 0.12f)}\" y2=\"${f(contactY - CELL * 0.08f)}\" stroke-width=\"${f(symW * 1.15f)}\"/>\n")
                sb.append("  </g>\n")
            }

            ComponentType.TRANSFORMER -> {
                val priX = -CELL
                val secX = CELL
                val loopH = CELL * 0.5f
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\" fill=\"none\">\n")
                sb.append("    <line x1=\"${f(priX)}\" y1=\"${f(-CELL * 2f)}\" x2=\"${f(priX)}\" y2=\"${f(-CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(priX)}\" y1=\"${f(CELL)}\" x2=\"${f(priX)}\" y2=\"${f(CELL * 2f)}\"/>\n")
                sb.append("    <line x1=\"${f(secX)}\" y1=\"${f(-CELL * 2f)}\" x2=\"${f(secX)}\" y2=\"${f(-CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(secX)}\" y1=\"${f(CELL)}\" x2=\"${f(secX)}\" y2=\"${f(CELL * 2f)}\"/>\n")
                val priD = StringBuilder("M ${f(priX)} ${f(-CELL)}")
                val secD = StringBuilder("M ${f(secX)} ${f(-CELL)}")
                for (i in 0 until 4) {
                    val yNext = -CELL + (i + 1) * loopH
                    priD.append(" A ${f(loopH * 0.55f)} ${f(loopH * 0.5f)} 0 0 1 ${f(priX)} ${f(yNext)}")
                    secD.append(" A ${f(loopH * 0.55f)} ${f(loopH * 0.5f)} 0 0 0 ${f(secX)} ${f(yNext)}")
                }
                sb.append("    <path d=\"$priD\"/>\n")
                sb.append("    <path d=\"$secD\"/>\n")
                sb.append("    <line x1=\"${f(-CELL * 0.16f)}\" y1=\"${f(-CELL)}\" x2=\"${f(-CELL * 0.16f)}\" y2=\"${f(CELL)}\"/>\n")
                sb.append("    <line x1=\"${f(CELL * 0.16f)}\" y1=\"${f(-CELL)}\" x2=\"${f(CELL * 0.16f)}\" y2=\"${f(CELL)}\"/>\n")
                sb.append("  </g>\n")
                if (comp.label.isNotBlank()) {
                    sb.append("  <text x=\"${f(cx)}\" y=\"${f(cy - CELL * 1.45f)}\" fill=\"$labelHex\" font-family=\"monospace\" font-size=\"${f(labelFont)}\" text-anchor=\"middle\">${esc(comp.label)}</text>\n")
                }
            }

            ComponentType.SWITCH_SPST -> {
                val closed = (comp.params["closed"] ?: 0.0) >= 0.5
                val pinR = 2.4f
                val gapHalf = CELL * 0.48f
                sb.append("  <g transform=\"translate(${f(cx)},${f(cy)}) rotate($rot)\" stroke=\"$strokeHex\" stroke-width=\"${f(symW)}\" stroke-linecap=\"round\">\n")
                sb.append("    <line x1=\"${f(-CELL)}\" y1=\"0\" x2=\"${f(-gapHalf - pinR)}\" y2=\"0\"/>\n")
                sb.append("    <line x1=\"${f(gapHalf + pinR)}\" y1=\"0\" x2=\"${f(CELL)}\" y2=\"0\"/>\n")
                if (closed) {
                    sb.append("    <line x1=\"${f(-gapHalf)}\" y1=\"0\" x2=\"${f(gapHalf)}\" y2=\"0\"/>\n")
                } else {
                    sb.append("    <line x1=\"${f(-gapHalf)}\" y1=\"0\" x2=\"${f(gapHalf * 0.85f)}\" y2=\"${f(CELL * 0.45f)}\"/>\n")
                }
                sb.append("    <circle cx=\"${f(-gapHalf)}\" cy=\"0\" r=\"${f(pinR)}\" fill=\"$bgMidHex\" stroke=\"$strokeHex\"/>\n")
                sb.append("    <circle cx=\"${f(gapHalf)}\" cy=\"0\" r=\"${f(pinR)}\" fill=\"$bgMidHex\" stroke=\"$strokeHex\"/>\n")
                sb.append("  </g>\n")
            }
        }
    }

    private fun Color.toHex(): String {
        val rgb = toArgb() and 0x00FFFFFF
        return String.format(Locale.US, "#%06X", rgb)
    }

    private fun f(v: Float): String = String.format(Locale.US, "%.2f", v)

    private fun esc(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
}
