package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.withSave
import com.caverock.androidsvg.SVG
import com.example.engine.PinRef
import com.example.model.CircuitDefinition
import com.example.model.SimulationFrame
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.MatteBorder
import com.example.ui.theme.MatteBorderSubtle
import com.example.ui.theme.MatteSurfaceElevated
import com.example.ui.theme.TextPrimary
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
    sevenSegMasks: Map<String, Int> = emptyMap(),
    simulationFrame: SimulationFrame? = null,
    isRunning: Boolean = true,
    isDrcPass: Boolean = true,
    modifier: Modifier = Modifier
) {
    val doc = remember(
        circuit,
        isManualEditMode,
        selectedComponentId,
        pendingWireStart,
        isPlacingComponent,
        sevenSegMasks
    ) {
        SvgSchematicGenerator.generate(
            circuit = circuit,
            isManualEditMode = isManualEditMode,
            selectedComponentId = selectedComponentId,
            pendingWireStart = pendingWireStart,
            isPlacingComponent = isPlacingComponent,
            sevenSegMasks = sevenSegMasks
        )
    }

    val parsedSvg = remember(doc.svgXml) {
        runCatching {
            SVG.getFromString(doc.svgXml).apply {
                setDocumentWidth(doc.viewWidth)
                setDocumentHeight(doc.viewHeight)
                setDocumentViewBox(0f, 0f, doc.viewWidth, doc.viewHeight)
            }
        }.getOrNull()
    }

    var zoomScale by remember(circuit.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(circuit.id) { mutableStateOf(Offset.Zero) }
    var flowPhase by remember(circuit.id) { mutableFloatStateOf(0f) }

    LaunchedEffect(circuit.id, isRunning, isDrcPass) {
        if (!isRunning || !isDrcPass) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dtSec = ((frameNs - lastNs).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
                    flowPhase = (flowPhase + dtSec * 0.48f) % 1f
                }
                lastNs = frameNs
            }
        }
    }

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
                // Pinch-to-zoom & zoomed-pan gesture layer
                .pointerInput(circuit.id, isPlacingComponent) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val isMultiTouch = activePointers >= 2
                            val shouldPan = isMultiTouch || (zoomScale > 1.02f && panChange != Offset.Zero)
                            if (isMultiTouch || shouldPan) {
                                val oldZoom = zoomScale
                                val newZoom = (oldZoom * zoomChange).coerceIn(1f, 4.5f)
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val canvasCenter = Offset(size.width / 2f, size.height / 2f)
                                if (newZoom <= 1.01f) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    val factor = newZoom / oldZoom
                                    val nextPan = (panOffset + canvasCenter - centroid) * factor - (canvasCenter - centroid) + panChange
                                    val maxPanX = size.width * (newZoom - 1f) * 0.65f
                                    val maxPanY = size.height * (newZoom - 1f) * 0.65f
                                    zoomScale = newZoom
                                    panOffset = Offset(
                                        x = nextPan.x.coerceIn(-maxPanX, maxPanX),
                                        y = nextPan.y.coerceIn(-maxPanY, maxPanY)
                                    )
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                // Tap & double-tap interaction layer (exact 1:1 coordinate inverse mapping)
                .pointerInput(circuit, doc.bounds, isManualEditMode, isPlacingComponent) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (!isPlacingComponent && (zoomScale > 1.02f || panOffset != Offset.Zero)) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            }
                        },
                        onTap = { tap ->
                            val pad = 16.dp.toPx()
                            val usableW = (size.width - pad * 2).coerceAtLeast(10f)
                            val usableH = (size.height - pad * 2).coerceAtLeast(10f)
                            val baseCell = min(usableW / doc.bounds.spanX, usableH / doc.bounds.spanY)
                            val baseOriginX = (size.width - baseCell * doc.bounds.spanX) / 2f - doc.bounds.minGX * baseCell
                            val baseOriginY = (size.height - baseCell * doc.bounds.spanY) / 2f - doc.bounds.minGY * baseCell

                            val cell = baseCell * zoomScale
                            val originX = size.width / 2f + (baseOriginX - size.width / 2f) * zoomScale + panOffset.x
                            val originY = size.height / 2f + (baseOriginY - size.height / 2f) * zoomScale + panOffset.y

                            if (isPlacingComponent) {
                                val gx = ((tap.x - originX) / cell).roundToInt().coerceIn(0, 34)
                                val gy = ((tap.y - originY) / cell).roundToInt().coerceIn(0, 26)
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
                    )
                }
        ) {
            val pad = 16.dp.toPx()
            val usableW = (size.width - pad * 2).coerceAtLeast(10f)
            val usableH = (size.height - pad * 2).coerceAtLeast(10f)
            val baseCell = min(usableW / doc.bounds.spanX, usableH / doc.bounds.spanY)
            val baseOriginX = (size.width - baseCell * doc.bounds.spanX) / 2f - doc.bounds.minGX * baseCell
            val baseOriginY = (size.height - baseCell * doc.bounds.spanY) / 2f - doc.bounds.minGY * baseCell

            val cell = baseCell * zoomScale
            val originX = size.width / 2f + (baseOriginX - size.width / 2f) * zoomScale + panOffset.x
            val originY = size.height / 2f + (baseOriginY - size.height / 2f) * zoomScale + panOffset.y

            val svg = parsedSvg ?: return@Canvas
            val screenLeft = originX + doc.bounds.minGX * cell
            val screenTop = originY + doc.bounds.minGY * cell
            val scale = cell / SvgSchematicGenerator.CELL

            drawContext.canvas.nativeCanvas.withSave {
                translate(screenLeft, screenTop)
                scale(scale, scale)
                svg.renderToCanvas(this)
            }

            if (!isPlacingComponent) {
                drawSignalFlowAndProbeWaves(
                    circuit = circuit,
                    routed = doc.routed,
                    frame = simulationFrame,
                    isRunning = isRunning,
                    isDrcPass = isDrcPass,
                    flowPhase = flowPhase,
                    originX = originX,
                    originY = originY,
                    cell = cell
                )
            }
        }

        if (zoomScale > 1.05f || panOffset != Offset.Zero) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MatteSurfaceElevated.copy(alpha = 0.9f))
                    .border(1.dp, MatteBorder, RoundedCornerShape(10.dp))
                    .clickable {
                        zoomScale = 1f
                        panOffset = Offset.Zero
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "${"%.1f".format(zoomScale)}× Reset",
                    color = TextPrimary,
                    fontSize = 11.sp
                )
            }
        }
    }
}
