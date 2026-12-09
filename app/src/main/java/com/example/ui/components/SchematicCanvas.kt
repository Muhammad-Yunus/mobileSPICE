package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.PinRef
import com.example.model.CircuitComponent
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.GridPoint
import com.example.ui.theme.CoralStart
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.MatteBorderSubtle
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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun SchematicCanvas(
    circuit: CircuitDefinition,
    isManualEditMode: Boolean,
    selectedComponentId: String?,
    pendingWireStart: PinRef?,
    isPlacingComponent: Boolean,
    onTapGridCell: (Int, Int) -> Unit,
    onTapComponent: (String) -> Unit,
    onTapPin: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Compute exact bounding box over all components, pins, and wire waypoints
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
        maxGX = (allX.maxOrNull() ?: 16) + if (circuit.id == "rlc_sine_response" || circuit.id == "rlc_square_response") 7 else 2
        minGY = (allY.minOrNull() ?: 0) - 2
        maxGY = (allY.maxOrNull() ?: 12) + 2
    }
    val spanX = max(12, maxGX - minGX)
    val spanY = max(10, maxGY - minGY)
    val useIecStyle = circuit.id in setOf(
        "zero_crossing_detector",
        "rlc_sine_response",
        "rlc_square_response",
        "voltage_multiplier"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (isManualEditMode) MatteBackground.copy(alpha = 0.55f) else Color.Transparent)
            .border(
                width = if (isManualEditMode) 1.dp else 0.dp,
                color = if (isManualEditMode) MatteBorderSubtle else Color.Transparent,
                shape = RoundedCornerShape(18.dp)
            )
            .testTag("schematic_canvas")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(circuit, isManualEditMode, isPlacingComponent) {
                    detectTapGestures { tap ->
                        val pad = 16.dp.toPx()
                        val usableW = (size.width - pad * 2).coerceAtLeast(10f)
                        val usableH = (size.height - pad * 2).coerceAtLeast(10f)
                        val cell = min(usableW / spanX, usableH / spanY)
                        val originX = (size.width - cell * spanX) / 2f - minGX * cell
                        val originY = (size.height - cell * spanY) / 2f - minGY * cell

                        if (isPlacingComponent) {
                            val gx = ((tap.x - originX) / cell).roundToInt().coerceIn(0, 24)
                            val gy = ((tap.y - originY) / cell).roundToInt().coerceIn(0, 16)
                            onTapGridCell(gx, gy)
                            return@detectTapGestures
                        }

                        // 1. Check pin hit first (within 20dp radius)
                        val pinHitRadius = 20.dp.toPx()
                        var bestPin: PinRef? = null
                        var bestPinDist = pinHitRadius
                        for (comp in circuit.components) {
                            val pins = comp.getPinGridPositions()
                            for ((pinName, gp) in pins) {
                                val px = originX + gp.x * cell
                                val py = originY + gp.y * cell
                                val d = hypot(tap.x - px, tap.y - py)
                                if (d < bestPinDist) {
                                    bestPinDist = d
                                    bestPin = PinRef(comp.id, pinName)
                                }
                            }
                        }
                        if (bestPin != null) {
                            onTapPin(bestPin.compId, bestPin.pinName)
                            return@detectTapGestures
                        }

                        // 2. Check component body hit
                        val compHitRadius = max(24.dp.toPx(), cell * 1.4f)
                        var bestCompId: String? = null
                        var bestCompDist = compHitRadius
                        for (comp in circuit.components) {
                            val cx = originX + comp.gridX * cell
                            val cy = originY + comp.gridY * cell
                            val d = hypot(tap.x - cx, tap.y - cy)
                            if (d < bestCompDist) {
                                bestCompDist = d
                                bestCompId = comp.id
                            }
                        }
                        if (bestCompId != null) {
                            onTapComponent(bestCompId)
                        }
                    }
                }
        ) {
            val pad = 16.dp.toPx()
            val usableW = (size.width - pad * 2).coerceAtLeast(10f)
            val usableH = (size.height - pad * 2).coerceAtLeast(10f)
            val cell = min(usableW / spanX, usableH / spanY)
            val originX = (size.width - cell * spanX) / 2f - minGX * cell
            val originY = (size.height - cell * spanY) / 2f - minGY * cell

            fun toScreen(gx: Int, gy: Int): Offset = Offset(originX + gx * cell, originY + gy * cell)

            // Draw faint alignment dot-grid in manual edit mode
            if (isManualEditMode) {
                for (gx in minGX..maxGX) {
                    for (gy in minGY..maxGY) {
                        drawCircle(
                            color = ScopeGridLine,
                            radius = 1.2.dp.toPx(),
                            center = toScreen(gx, gy)
                        )
                    }
                }
            }

            val pinGridLookup = HashMap<PinRef, GridPoint>()
            val pinPositions = HashMap<PinRef, Offset>()
            for (comp in circuit.components) {
                for ((pinName, gp) in comp.getPinGridPositions()) {
                    val ref = PinRef(comp.id, pinName)
                    pinGridLookup[ref] = gp
                    pinPositions[ref] = toScreen(gp.x, gp.y)
                }
            }

            // Track orthogonal conductor directions at vertices (pins, endpoints, corners) for crisp solder dots
            // Directions: 0 = +x (Right), 1 = -x (Left), 2 = +y (Down), 3 = -y (Up)
            val dirsAt = HashMap<GridPoint, MutableSet<Int>>()
            val junctionVertices = HashSet<GridPoint>()
            fun addDir(gp: GridPoint, dir: Int) {
                dirsAt.getOrPut(gp) { HashSet(4) }.add(dir)
            }
            fun dirBetween(from: GridPoint, to: GridPoint): Int? = when {
                to.x > from.x -> 0
                to.x < from.x -> 1
                to.y > from.y -> 2
                to.y < from.y -> 3
                else -> null
            }
            for (comp in circuit.components) {
                for ((pinName, gp) in comp.getPinGridPositions()) {
                    junctionVertices.add(gp)
                    val leadDir = componentPinInternalDir(comp, pinName, gp)
                    if (leadDir != null) addDir(gp, leadDir)
                }
            }

            // Draw clean orthogonal schematic wires (explicit waypoints or obstacle-avoiding L/Z route)
            val wireStroke = 1.4.dp.toPx()
            for (wire in circuit.wires) {
                val g1 = pinGridLookup[PinRef(wire.fromCompId, wire.fromPin)] ?: continue
                val g2 = pinGridLookup[PinRef(wire.toCompId, wire.toPin)] ?: continue
                if (g1 == g2) continue

                val pts: List<GridPoint> = if (wire.waypoints.isNotEmpty()) {
                    val combined = mutableListOf(g1)
                    for (wp in wire.waypoints) {
                        if (wp != combined.last()) combined.add(wp)
                    }
                    if (g2 != combined.last()) combined.add(g2)
                    combined
                } else {
                    autoRouteOrthogonal(g1, g2, circuit.components)
                }

                val expandedPts = mutableListOf<GridPoint>()
                val wireSegments = mutableListOf<Pair<GridPoint, GridPoint>>()
                pts.forEachIndexed { idx, gp ->
                    if (idx == 0) {
                        expandedPts.add(gp)
                    } else {
                        val prev = pts[idx - 1]
                        if (prev.x != gp.x && prev.y != gp.y) {
                            val corner = GridPoint(gp.x, prev.y)
                            expandedPts.add(corner)
                            wireSegments.add(prev to corner)
                            wireSegments.add(corner to gp)
                        } else {
                            wireSegments.add(prev to gp)
                        }
                        expandedPts.add(gp)
                    }
                }
                junctionVertices.addAll(expandedPts)

                for ((a, b) in wireSegments) {
                    val fwd = dirBetween(a, b) ?: continue
                    val rev = dirBetween(b, a) ?: continue
                    val dx = (b.x - a.x).coerceIn(-1, 1)
                    val dy = (b.y - a.y).coerceIn(-1, 1)
                    var cx = a.x
                    var cy = a.y
                    while (true) {
                        val p = GridPoint(cx, cy)
                        if (p != a) addDir(p, rev)
                        if (p != b) addDir(p, fwd)
                        if (cx == b.x && cy == b.y) break
                        cx += dx
                        cy += dy
                    }
                }

                val path = Path()
                expandedPts.forEachIndexed { idx, gp ->
                    val s = toScreen(gp.x, gp.y)
                    if (idx == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y)
                }
                drawPath(
                    path = path,
                    color = SchematicWireTrace,
                    style = Stroke(width = wireStroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            // Draw solder junction dots where 3+ distinct conductor directions meet at a vertex
            for (gp in junctionVertices) {
                if ((dirsAt[gp]?.size ?: 0) >= 3) {
                    drawCircle(
                        color = SchematicWire,
                        radius = 2.6.dp.toPx(),
                        center = toScreen(gp.x, gp.y)
                    )
                }
            }

            val labelPaint = android.graphics.Paint().apply {
                color = SchematicLabelText.toArgb()
                textSize = 9.sp.toPx()
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = android.graphics.Typeface.MONOSPACE
            }
            val icTextPaint = android.graphics.Paint().apply {
                color = TextPrimary.toArgb()
                textSize = 10.5.sp.toPx()
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            val pinTextPaint = android.graphics.Paint().apply {
                color = TextSecondary.toArgb()
                textSize = 7.5.sp.toPx()
                isAntiAlias = true
                typeface = android.graphics.Typeface.MONOSPACE
            }

            for (comp in circuit.components) {
                val center = toScreen(comp.gridX, comp.gridY)
                val isSelected = comp.id == selectedComponentId
                val strokeColor = if (isSelected) CoralStart else SchematicSymbolStroke

                if (isSelected) {
                    drawRoundRect(
                        color = CoralStart.copy(alpha = 0.14f),
                        topLeft = Offset(center.x - cell * 1.8f, center.y - cell * 1.5f),
                        size = Size(cell * 3.6f, cell * 3.0f),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                }

                drawComponentSymbol(
                    comp = comp,
                    center = center,
                    cell = cell,
                    color = strokeColor,
                    useIecStyle = useIecStyle,
                    labelPaint = labelPaint,
                    icTextPaint = icTextPaint,
                    pinTextPaint = pinTextPaint
                )

                if (isManualEditMode || pendingWireStart != null) {
                    for ((pinName, gp) in comp.getPinGridPositions()) {
                        val p = toScreen(gp.x, gp.y)
                        val isStart = pendingWireStart?.compId == comp.id && pendingWireStart.pinName == pinName
                        drawCircle(
                            color = if (isStart) ProbeWarmAmber else MatteBackground,
                            radius = if (isStart) 4.5.dp.toPx() else 2.8.dp.toPx(),
                            center = p
                        )
                        drawCircle(
                            color = if (isStart) ProbeWarmAmber else SchematicWireMuted,
                            radius = if (isStart) 4.5.dp.toPx() else 2.8.dp.toPx(),
                            center = p,
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                    }
                }
            }

            // Draw colored probe dots at probed component pins
            for (probe in circuit.probes) {
                val pos = pinPositions[PinRef(probe.targetCompId, probe.targetPin)] ?: continue
                drawCircle(
                    color = MatteBackground,
                    radius = 4.8.dp.toPx(),
                    center = pos
                )
                drawCircle(
                    color = probe.color,
                    radius = 3.6.dp.toPx(),
                    center = pos
                )
            }

            // Branch title callouts matching Reference Images 2 & 3 (Resistor / Inductor / Capacitor)
            if (circuit.id == "rlc_square_response" || circuit.id == "rlc_sine_response") {
                val branchPaint = android.graphics.Paint().apply {
                    textSize = 15.sp.toPx()
                    isAntiAlias = true
                    isFakeBoldText = true
                    textAlign = android.graphics.Paint.Align.LEFT
                }
                val isSquare = circuit.id == "rlc_square_response"
                val specs = listOf(
                    Triple("r1", "Resistor", ProbeSageGreen),
                    Triple("c1", "Capacitor", if (isSquare) ProbeCoralRed else ProbeWarmAmber),
                    Triple("l1", "Inductor", if (isSquare) ProbeWarmAmber else ProbeCoralRed)
                )
                for ((compId, title, col) in specs) {
                    val comp = circuit.components.find { it.id == compId } ?: continue
                    val pos = toScreen(comp.gridX, comp.gridY)
                    branchPaint.color = col.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        title,
                        pos.x + cell * 2.4f,
                        pos.y + 5.dp.toPx(),
                        branchPaint
                    )
                }
            }
        }
    }
}

private fun autoRouteOrthogonal(
    g1: GridPoint,
    g2: GridPoint,
    components: List<CircuitComponent>
): List<GridPoint> {
    if (g1.x == g2.x || g1.y == g2.y) return listOf(g1, g2)
    // Check if an L-route (g1.x, g2.y) or (g2.x, g1.y) hits any component center
    val cornerA = GridPoint(g2.x, g1.y)
    val cornerB = GridPoint(g1.x, g2.y)

    fun hitsBody(a: GridPoint, b: GridPoint): Boolean {
        val minX = min(a.x, b.x)
        val maxX = max(a.x, b.x)
        val minY = min(a.y, b.y)
        val maxY = max(a.y, b.y)
        return components.any { c ->
            c.type != ComponentType.GROUND &&
                c.gridX in minX..maxX &&
                c.gridY in minY..maxY &&
                (abs(c.gridX - g1.x) + abs(c.gridY - g1.y) > 1) &&
                (abs(c.gridX - g2.x) + abs(c.gridY - g2.y) > 1)
        }
    }

    return when {
        !hitsBody(g1, cornerA) && !hitsBody(cornerA, g2) -> listOf(g1, cornerA, g2)
        !hitsBody(g1, cornerB) && !hitsBody(cornerB, g2) -> listOf(g1, cornerB, g2)
        else -> {
            // Detour above or below midpoint
            val detourY = min(g1.y, g2.y) - 2
            listOf(g1, GridPoint(g1.x, detourY), GridPoint(g2.x, detourY), g2)
        }
    }
}

private fun DrawScope.drawComponentSymbol(
    comp: CircuitComponent,
    center: Offset,
    cell: Float,
    color: Color,
    useIecStyle: Boolean,
    labelPaint: android.graphics.Paint,
    icTextPaint: android.graphics.Paint,
    pinTextPaint: android.graphics.Paint
) {
    val strokeW = 1.4.dp.toPx()
    val rot = comp.rotation.toFloat()

    when (comp.type) {
        ComponentType.GROUND -> {
            drawLine(color, Offset(center.x, center.y), Offset(center.x, center.y + cell * 0.6f), strokeW)
            drawLine(color, Offset(center.x - cell * 0.65f, center.y + cell * 0.6f), Offset(center.x + cell * 0.65f, center.y + cell * 0.6f), strokeW)
            drawLine(color, Offset(center.x - cell * 0.42f, center.y + cell * 0.9f), Offset(center.x + cell * 0.42f, center.y + cell * 0.9f), strokeW)
            drawLine(color, Offset(center.x - cell * 0.2f, center.y + cell * 1.2f), Offset(center.x + cell * 0.2f, center.y + cell * 1.2f), strokeW)
        }

        ComponentType.RESISTOR -> {
            rotate(rot, center) {
                if (useIecStyle) {
                    val boxW = cell * 1.85f
                    val boxH = cell * 0.72f
                    drawLine(color, Offset(center.x - cell * 2f, center.y), Offset(center.x - boxW / 2f, center.y), strokeW)
                    drawLine(color, Offset(center.x + boxW / 2f, center.y), Offset(center.x + cell * 2f, center.y), strokeW)
                    drawRect(
                        color = SchematicBgMid,
                        topLeft = Offset(center.x - boxW / 2f, center.y - boxH / 2f),
                        size = Size(boxW, boxH)
                    )
                    drawRect(
                        color = color,
                        topLeft = Offset(center.x - boxW / 2f, center.y - boxH / 2f),
                        size = Size(boxW, boxH),
                        style = Stroke(strokeW)
                    )
                } else {
                    val p = Path().apply {
                        moveTo(center.x - cell * 2f, center.y)
                        lineTo(center.x - cell * 0.9f, center.y)
                        lineTo(center.x - cell * 0.65f, center.y - cell * 0.42f)
                        lineTo(center.x - cell * 0.25f, center.y + cell * 0.42f)
                        lineTo(center.x + cell * 0.15f, center.y - cell * 0.42f)
                        lineTo(center.x + cell * 0.55f, center.y + cell * 0.42f)
                        lineTo(center.x + cell * 0.9f, center.y)
                        lineTo(center.x + cell * 2f, center.y)
                    }
                    drawPath(p, color, style = Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            if (comp.rotation % 180 == 0) {
                labelPaint.textAlign = android.graphics.Paint.Align.CENTER
                drawContext.canvas.nativeCanvas.drawText(comp.label, center.x, center.y - cell * 0.75f, labelPaint)
            } else {
                labelPaint.textAlign = android.graphics.Paint.Align.LEFT
                drawContext.canvas.nativeCanvas.drawText(comp.label, center.x + cell * 0.62f, center.y + 3.dp.toPx(), labelPaint)
                labelPaint.textAlign = android.graphics.Paint.Align.CENTER
            }
        }

        ComponentType.CAPACITOR -> {
            rotate(rot, center) {
                drawLine(color, Offset(center.x - cell * 2f, center.y), Offset(center.x - cell * 0.25f, center.y), strokeW)
                drawLine(color, Offset(center.x + cell * 0.25f, center.y), Offset(center.x + cell * 2f, center.y), strokeW)
                drawLine(color, Offset(center.x - cell * 0.25f, center.y - cell * 0.65f), Offset(center.x - cell * 0.25f, center.y + cell * 0.65f), strokeW * 1.2f)
                drawLine(color, Offset(center.x + cell * 0.25f, center.y - cell * 0.65f), Offset(center.x + cell * 0.25f, center.y + cell * 0.65f), strokeW * 1.2f)
            }
            if (comp.rotation % 180 == 0) {
                labelPaint.textAlign = android.graphics.Paint.Align.CENTER
                drawContext.canvas.nativeCanvas.drawText(comp.label, center.x, center.y - cell * 0.85f, labelPaint)
            } else {
                labelPaint.textAlign = android.graphics.Paint.Align.LEFT
                drawContext.canvas.nativeCanvas.drawText(comp.label, center.x + cell * 0.85f, center.y + 3.dp.toPx(), labelPaint)
                labelPaint.textAlign = android.graphics.Paint.Align.CENTER
            }
        }

        ComponentType.INDUCTOR -> {
            rotate(rot, center) {
                drawLine(color, Offset(center.x - cell * 2f, center.y), Offset(center.x - cell * 1.0f, center.y), strokeW)
                drawLine(color, Offset(center.x + cell * 1.0f, center.y), Offset(center.x + cell * 2f, center.y), strokeW)
                val coilW = cell * 0.5f
                for (i in 0 until 4) {
                    val left = center.x - cell * 1.0f + i * coilW
                    drawArc(
                        color = color,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(left, center.y - coilW * 0.6f),
                        size = Size(coilW, coilW * 1.2f),
                        style = Stroke(strokeW)
                    )
                }
            }
            if (comp.rotation % 180 == 0) {
                labelPaint.textAlign = android.graphics.Paint.Align.CENTER
                drawContext.canvas.nativeCanvas.drawText(comp.label, center.x, center.y - cell * 0.85f, labelPaint)
            } else {
                labelPaint.textAlign = android.graphics.Paint.Align.LEFT
                drawContext.canvas.nativeCanvas.drawText(comp.label, center.x + cell * 0.65f, center.y + 3.dp.toPx(), labelPaint)
                labelPaint.textAlign = android.graphics.Paint.Align.CENTER
            }
        }

        ComponentType.VOLTAGE_DC,
        ComponentType.VOLTAGE_AC,
        ComponentType.VOLTAGE_PULSE -> {
            val r = cell * 0.88f
            rotate(rot, center) {
                drawLine(color, Offset(center.x, center.y - cell * 2f), Offset(center.x, center.y - r), strokeW)
                drawLine(color, Offset(center.x, center.y + r), Offset(center.x, center.y + cell * 2f), strokeW)
            }
            drawCircle(color = SchematicBgMid, radius = r, center = center)
            val ringColor = when (comp.type) {
                ComponentType.VOLTAGE_AC -> CoralStart
                ComponentType.VOLTAGE_PULSE -> ProbeMutedViolet
                else -> color
            }
            drawCircle(color = ringColor, radius = r, center = center, style = Stroke(strokeW))
            when (comp.type) {
                ComponentType.VOLTAGE_DC -> {
                    rotate(rot, center) {
                        drawLine(color, Offset(center.x - r * 0.25f, center.y - r * 0.35f), Offset(center.x + r * 0.25f, center.y - r * 0.35f), strokeW)
                        drawLine(color, Offset(center.x, center.y - r * 0.6f), Offset(center.x, center.y - r * 0.1f), strokeW)
                        drawLine(color, Offset(center.x - r * 0.25f, center.y + r * 0.35f), Offset(center.x + r * 0.25f, center.y + r * 0.35f), strokeW)
                    }
                }
                ComponentType.VOLTAGE_AC -> {
                    val wave = Path().apply {
                        moveTo(center.x - r * 0.5f, center.y)
                        quadraticTo(center.x - r * 0.25f, center.y - r * 0.5f, center.x, center.y)
                        quadraticTo(center.x + r * 0.25f, center.y + r * 0.5f, center.x + r * 0.5f, center.y)
                    }
                    drawPath(wave, ringColor, style = Stroke(strokeW, cap = StrokeCap.Round))
                }
                ComponentType.VOLTAGE_PULSE -> {
                    val pulse = Path().apply {
                        moveTo(center.x - r * 0.5f, center.y + r * 0.2f)
                        lineTo(center.x - r * 0.2f, center.y + r * 0.2f)
                        lineTo(center.x - r * 0.2f, center.y - r * 0.25f)
                        lineTo(center.x + r * 0.2f, center.y - r * 0.25f)
                        lineTo(center.x + r * 0.2f, center.y + r * 0.2f)
                        lineTo(center.x + r * 0.5f, center.y + r * 0.2f)
                    }
                    drawPath(pulse, ringColor, style = Stroke(strokeW))
                }
                else -> {}
            }
            if (comp.rotation % 180 != 0) {
                labelPaint.textAlign = android.graphics.Paint.Align.CENTER
                drawContext.canvas.nativeCanvas.drawText(comp.label, center.x, center.y - r - 6.dp.toPx(), labelPaint)
            } else {
                labelPaint.textAlign = android.graphics.Paint.Align.LEFT
                drawContext.canvas.nativeCanvas.drawText(comp.label, center.x + r + 5.dp.toPx(), center.y + 3.5.dp.toPx(), labelPaint)
                labelPaint.textAlign = android.graphics.Paint.Align.CENTER
            }
        }

        ComponentType.DIODE,
        ComponentType.LED -> {
            rotate(rot, center) {
                drawLine(color, Offset(center.x - cell * 2f, center.y), Offset(center.x - cell * 0.45f, center.y), strokeW)
                drawLine(color, Offset(center.x + cell * 0.45f, center.y), Offset(center.x + cell * 2f, center.y), strokeW)
                val tri = Path().apply {
                    moveTo(center.x - cell * 0.45f, center.y - cell * 0.55f)
                    lineTo(center.x - cell * 0.45f, center.y + cell * 0.55f)
                    lineTo(center.x + cell * 0.45f, center.y)
                    close()
                }
                drawPath(tri, SchematicBgMid)
                drawPath(tri, color, style = Stroke(strokeW, join = StrokeJoin.Round))
                drawLine(color, Offset(center.x + cell * 0.45f, center.y - cell * 0.55f), Offset(center.x + cell * 0.45f, center.y + cell * 0.55f), strokeW)
                if (comp.type == ComponentType.LED) {
                    val arrowColor = color.copy(alpha = 0.85f)
                    drawLine(arrowColor, Offset(center.x + cell * 0.1f, center.y - cell * 0.7f), Offset(center.x + cell * 0.6f, center.y - cell * 1.15f), strokeW * 0.85f)
                    drawLine(arrowColor, Offset(center.x + cell * 0.45f, center.y - cell * 0.55f), Offset(center.x + cell * 0.95f, center.y - cell * 1.0f), strokeW * 0.85f)
                }
            }
            if (!useIecStyle || comp.type == ComponentType.LED) {
                if (comp.rotation % 180 == 0) {
                    labelPaint.textAlign = android.graphics.Paint.Align.CENTER
                    drawContext.canvas.nativeCanvas.drawText(comp.label, center.x, center.y - cell * 0.9f, labelPaint)
                } else {
                    labelPaint.textAlign = android.graphics.Paint.Align.LEFT
                    drawContext.canvas.nativeCanvas.drawText(comp.label, center.x + cell * 0.8f, center.y + 3.dp.toPx(), labelPaint)
                    labelPaint.textAlign = android.graphics.Paint.Align.CENTER
                }
            }
        }

        ComponentType.OPAMP -> {
            rotate(rot, center) {
                val tri = Path().apply {
                    moveTo(center.x - cell * 1.3f, center.y - cell * 1.4f)
                    lineTo(center.x - cell * 1.3f, center.y + cell * 1.4f)
                    lineTo(center.x + cell * 1.3f, center.y)
                    close()
                }
                drawPath(tri, SchematicBgMid)
                drawPath(tri, color, style = Stroke(strokeW, join = StrokeJoin.Round))
                drawLine(color, Offset(center.x - cell * 2f, center.y - cell), Offset(center.x - cell * 1.3f, center.y - cell), strokeW)
                drawLine(color, Offset(center.x - cell * 2f, center.y + cell), Offset(center.x - cell * 1.3f, center.y + cell), strokeW)
                drawLine(color, Offset(center.x + cell * 1.3f, center.y), Offset(center.x + cell * 2f, center.y), strokeW)
                drawLine(color, Offset(center.x - cell * 1.05f, center.y - cell * 0.75f), Offset(center.x - cell * 0.7f, center.y - cell * 0.75f), strokeW * 0.8f)
                drawLine(color, Offset(center.x - cell * 0.875f, center.y - cell * 0.92f), Offset(center.x - cell * 0.875f, center.y - cell * 0.58f), strokeW * 0.8f)
                drawLine(color, Offset(center.x - cell * 1.05f, center.y + cell * 0.75f), Offset(center.x - cell * 0.7f, center.y + cell * 0.75f), strokeW * 0.8f)
            }
            if ((comp.params["gain"] ?: 0.0) >= 50000.0) {
                pinTextPaint.textAlign = android.graphics.Paint.Align.CENTER
                drawContext.canvas.nativeCanvas.drawText("100 kV/V", center.x - cell * 0.1f, center.y + 3.dp.toPx(), pinTextPaint)
            } else {
                drawContext.canvas.nativeCanvas.drawText(comp.label, center.x, center.y - cell * 1.6f, labelPaint)
            }
        }

        ComponentType.TIMER_555 -> {
            val w = cell * 4.4f
            val h = cell * 4.4f
            val left = center.x - w / 2f
            val top = center.y - h / 2f
            drawRoundRect(SchematicBgMid, Offset(left, top), Size(w, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
            drawRoundRect(color, Offset(left, top), Size(w, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()), style = Stroke(strokeW))
            drawLine(color, Offset(center.x, center.y - cell * 3f), Offset(center.x, top), strokeW)
            drawLine(color, Offset(center.x, top + h), Offset(center.x, center.y + cell * 3f), strokeW)
            drawLine(color, Offset(center.x - cell * 3f, center.y - cell), Offset(left, center.y - cell), strokeW)
            drawLine(color, Offset(center.x - cell * 3f, center.y), Offset(left, center.y), strokeW)
            drawLine(color, Offset(center.x - cell * 3f, center.y + cell), Offset(left - 3.dp.toPx(), center.y + cell), strokeW)
            drawCircle(color = SchematicBgMid, radius = 2.6.dp.toPx(), center = Offset(left - 2.6.dp.toPx(), center.y + cell))
            drawCircle(color = color, radius = 2.6.dp.toPx(), center = Offset(left - 2.6.dp.toPx(), center.y + cell), style = Stroke(strokeW * 0.85f))
            drawLine(color, Offset(left + w, center.y), Offset(center.x + cell * 3f, center.y), strokeW)
            drawLine(color, Offset(left + w, center.y - cell * 2f), Offset(center.x + cell * 3f, center.y - cell * 2f), strokeW)
            drawContext.canvas.nativeCanvas.drawText("555", center.x, center.y + 4.dp.toPx(), icTextPaint)
            pinTextPaint.textAlign = android.graphics.Paint.Align.CENTER
            drawContext.canvas.nativeCanvas.drawText("vcc", center.x, top + 9.dp.toPx(), pinTextPaint)
            drawContext.canvas.nativeCanvas.drawText("gnd", center.x, top + h - 4.dp.toPx(), pinTextPaint)
            pinTextPaint.textAlign = android.graphics.Paint.Align.LEFT
            drawContext.canvas.nativeCanvas.drawText("dis", left + 4.dp.toPx(), center.y - cell + 3.dp.toPx(), pinTextPaint)
            drawContext.canvas.nativeCanvas.drawText("thr", left + 4.dp.toPx(), center.y + 3.dp.toPx(), pinTextPaint)
            drawContext.canvas.nativeCanvas.drawText("trig", left + 4.dp.toPx(), center.y + cell + 3.dp.toPx(), pinTextPaint)
            pinTextPaint.textAlign = android.graphics.Paint.Align.RIGHT
            drawContext.canvas.nativeCanvas.drawText("rst", left + w - 4.dp.toPx(), center.y - cell * 1.8f, pinTextPaint)
            drawContext.canvas.nativeCanvas.drawText("out", left + w - 4.dp.toPx(), center.y + 3.dp.toPx(), pinTextPaint)
        }

        ComponentType.GILBERT_CELL -> {
            val w = cell * 3.0f
            val h = cell * 3.0f
            val left = center.x - w / 2f
            val top = center.y - h / 2f
            drawRoundRect(SchematicBgMid, Offset(left, top), Size(w, h), CornerRadius(6.dp.toPx(), 6.dp.toPx()))
            drawRoundRect(color, Offset(left, top), Size(w, h), CornerRadius(6.dp.toPx(), 6.dp.toPx()), style = Stroke(strokeW))
            drawLine(color, Offset(center.x - cell * 2f, center.y - cell), Offset(left, center.y - cell), strokeW)
            drawLine(color, Offset(center.x - cell * 2f, center.y + cell), Offset(left, center.y + cell), strokeW)
            drawLine(color, Offset(center.x, center.y - cell * 2f), Offset(center.x, top), strokeW)
            drawLine(color, Offset(center.x, top + h), Offset(center.x, center.y + cell * 2f), strokeW)
            drawLine(color, Offset(left + w, center.y), Offset(center.x + cell * 2f, center.y), strokeW)
            drawContext.canvas.nativeCanvas.drawText("×", center.x, center.y + 4.dp.toPx(), icTextPaint)
            drawContext.canvas.nativeCanvas.drawText(comp.label, center.x, top - 5.dp.toPx(), labelPaint)
        }

        ComponentType.DFF -> {
            val w = cell * 3.2f
            val h = cell * 3.2f
            val left = center.x - w / 2f
            val top = center.y - h / 2f
            drawRoundRect(SchematicBgMid, Offset(left, top), Size(w, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
            drawRoundRect(color, Offset(left, top), Size(w, h), CornerRadius(4.dp.toPx(), 4.dp.toPx()), style = Stroke(strokeW))
            drawLine(color, Offset(center.x - cell * 2f, center.y - cell), Offset(left, center.y - cell), strokeW)
            drawLine(color, Offset(center.x - cell * 2f, center.y + cell), Offset(left, center.y + cell), strokeW)
            drawLine(color, Offset(left + w, center.y - cell), Offset(center.x + cell * 2f, center.y - cell), strokeW)
            drawLine(color, Offset(left + w, center.y + cell), Offset(center.x + cell * 2f, center.y + cell), strokeW)
            val clkTri = Path().apply {
                moveTo(left, center.y + cell - cell * 0.35f)
                lineTo(left + cell * 0.45f, center.y + cell)
                lineTo(left, center.y + cell + cell * 0.35f)
            }
            drawPath(clkTri, color, style = Stroke(strokeW * 0.85f))
            pinTextPaint.textAlign = android.graphics.Paint.Align.LEFT
            drawContext.canvas.nativeCanvas.drawText("D", left + 4.dp.toPx(), center.y - cell + 3.dp.toPx(), pinTextPaint)
            drawContext.canvas.nativeCanvas.drawText("CLK", left + 8.dp.toPx(), center.y + cell + 3.dp.toPx(), pinTextPaint)
            pinTextPaint.textAlign = android.graphics.Paint.Align.RIGHT
            drawContext.canvas.nativeCanvas.drawText("Q", left + w - 4.dp.toPx(), center.y - cell + 3.dp.toPx(), pinTextPaint)
            drawContext.canvas.nativeCanvas.drawText("Q̄", left + w - 4.dp.toPx(), center.y + cell + 3.dp.toPx(), pinTextPaint)
        }

        ComponentType.NPN_BJT,
        ComponentType.NMOS -> {
            drawCircle(SchematicBgMid, cell * 1.1f, center)
            drawCircle(color, cell * 1.1f, center, style = Stroke(strokeW))
            drawLine(color, Offset(center.x - cell * 2f, center.y), Offset(center.x - cell * 0.3f, center.y), strokeW)
            drawLine(color, Offset(center.x - cell * 0.3f, center.y - cell * 0.6f), Offset(center.x - cell * 0.3f, center.y + cell * 0.6f), strokeW * 1.3f)
            drawLine(color, Offset(center.x - cell * 0.3f, center.y - cell * 0.3f), Offset(center.x + cell, center.y - cell * 2f), strokeW)
            drawLine(color, Offset(center.x - cell * 0.3f, center.y + cell * 0.3f), Offset(center.x + cell, center.y + cell * 2f), strokeW)
            drawContext.canvas.nativeCanvas.drawText(comp.label, center.x - cell * 1.4f, center.y - cell * 0.9f, labelPaint)
        }

        ComponentType.LOGIC_AND,
        ComponentType.LOGIC_OR,
        ComponentType.LOGIC_NOT,
        ComponentType.LOGIC_XOR -> {
            val w = cell * 2.6f
            val h = cell * 2.6f
            val left = center.x - w / 2f
            val top = center.y - h / 2f
            if (comp.type == ComponentType.LOGIC_AND) {
                val gatePath = Path().apply {
                    moveTo(left, top)
                    lineTo(center.x, top)
                    arcTo(
                        rect = androidx.compose.ui.geometry.Rect(center.x - h / 2f, top, left + w, top + h),
                        startAngleDegrees = -90f,
                        sweepAngleDegrees = 180f,
                        forceMoveTo = false
                    )
                    lineTo(left, top + h)
                    close()
                }
                drawPath(gatePath, MatteBackground)
                drawPath(gatePath, color, style = Stroke(strokeW, join = StrokeJoin.Round))
                drawLine(color, Offset(center.x - cell * 2f, center.y - cell), Offset(left, center.y - cell), strokeW)
                drawLine(color, Offset(center.x - cell * 2f, center.y + cell), Offset(left, center.y + cell), strokeW)
                drawLine(color, Offset(left + w, center.y), Offset(center.x + cell * 2f, center.y), strokeW)
                drawContext.canvas.nativeCanvas.drawText("&", center.x - cell * 0.1f, center.y + 4.dp.toPx(), icTextPaint)
            } else {
                drawRoundRect(MatteBackground, Offset(left, top), Size(w, h), CornerRadius(6.dp.toPx(), 6.dp.toPx()))
                drawRoundRect(color, Offset(left, top), Size(w, h), CornerRadius(6.dp.toPx(), 6.dp.toPx()), style = Stroke(strokeW))
                if (comp.type == ComponentType.LOGIC_NOT) {
                    drawLine(color, Offset(center.x - cell * 2f, center.y), Offset(left, center.y), strokeW)
                } else {
                    drawLine(color, Offset(center.x - cell * 2f, center.y - cell), Offset(left, center.y - cell), strokeW)
                    drawLine(color, Offset(center.x - cell * 2f, center.y + cell), Offset(left, center.y + cell), strokeW)
                }
                drawLine(color, Offset(left + w, center.y), Offset(center.x + cell * 2f, center.y), strokeW)
                drawContext.canvas.nativeCanvas.drawText(comp.type.shortCode, center.x, center.y + 4.dp.toPx(), icTextPaint)
            }
        }
    }
}

private fun componentPinInternalDir(comp: CircuitComponent, pinName: String, gp: GridPoint): Int? {
    val rawVec: Pair<Int, Int> = when (comp.type) {
        ComponentType.GROUND -> 0 to 1
        ComponentType.RESISTOR,
        ComponentType.CAPACITOR,
        ComponentType.INDUCTOR,
        ComponentType.DIODE,
        ComponentType.LED,
        ComponentType.VOLTAGE_DC,
        ComponentType.VOLTAGE_AC,
        ComponentType.VOLTAGE_PULSE -> {
            val dx = comp.gridX - gp.x
            val dy = comp.gridY - gp.y
            return when {
                abs(dx) >= abs(dy) && dx != 0 -> if (dx > 0) 0 else 1
                dy != 0 -> if (dy > 0) 2 else 3
                else -> null
            }
        }
        ComponentType.OPAMP,
        ComponentType.LOGIC_AND,
        ComponentType.LOGIC_OR,
        ComponentType.LOGIC_XOR,
        ComponentType.LOGIC_NOT -> if (pinName == "out") (-1 to 0) else (1 to 0)
        ComponentType.DFF -> if (pinName == "q" || pinName == "qbar") (-1 to 0) else (1 to 0)
        ComponentType.TIMER_555 -> when (pinName) {
            "vcc" -> 0 to 1
            "gnd" -> 0 to -1
            "rst", "out" -> -1 to 0
            else -> 1 to 0
        }
        ComponentType.GILBERT_CELL -> when (pinName) {
            "vcc" -> 0 to 1
            "gnd" -> 0 to -1
            "out" -> -1 to 0
            else -> 1 to 0
        }
        ComponentType.NPN_BJT,
        ComponentType.NMOS -> when (pinName) {
            "collector", "drain" -> 0 to 1
            "emitter", "source" -> 0 to -1
            else -> 1 to 0
        }
    }
    val (vx, vy) = when (((comp.rotation % 360) + 360) % 360) {
        90 -> -rawVec.second to rawVec.first
        180 -> -rawVec.first to -rawVec.second
        270 -> rawVec.second to -rawVec.first
        else -> rawVec.first to rawVec.second
    }
    return when {
        vx > 0 -> 0
        vx < 0 -> 1
        vy > 0 -> 2
        vy < 0 -> 3
        else -> null
    }
}

