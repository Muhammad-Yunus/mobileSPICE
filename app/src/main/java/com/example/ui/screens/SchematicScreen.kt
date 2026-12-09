package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CircuitDefinition
import com.example.model.ProbeChannel
import com.example.ui.BuilderTool
import com.example.ui.EngineeringFormat
import com.example.ui.WaveCraftUiState
import com.example.ui.components.SchematicCanvas
import com.example.ui.theme.CoralEnd
import com.example.ui.theme.CoralStart
import com.example.ui.theme.DockContour
import com.example.ui.theme.DockDomeTop
import com.example.ui.theme.DockIconMuted
import com.example.ui.theme.DockSurface
import com.example.ui.theme.DockSurfaceTop
import com.example.ui.theme.DrcErrorRed
import com.example.ui.theme.DrcPassGreen
import com.example.ui.theme.DrcWarnAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MatteBorder
import com.example.ui.theme.MatteBorderSubtle
import com.example.ui.theme.MatteControlBg
import com.example.ui.theme.MatteControlBorder
import com.example.ui.theme.MatteSurface
import com.example.ui.theme.MatteSurfaceElevated
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.ProbeCardBorderBottom
import com.example.ui.theme.ProbeCardBorderTop
import com.example.ui.theme.ProbeCardBottom
import com.example.ui.theme.ProbeCardText
import com.example.ui.theme.ProbeCardTop
import com.example.ui.theme.ProbeReferenceDot
import com.example.ui.theme.SchematicBgBottom
import com.example.ui.theme.SchematicBgMid
import com.example.ui.theme.SchematicBgTop
import com.example.ui.theme.SchematicWireMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SchematicScreen(
    state: WaveCraftUiState,
    onSwitchToScope: () -> Unit,
    onToggleManualEdit: () -> Unit,
    onSetBuilderTool: (BuilderTool) -> Unit,
    onOpenComponentPalette: () -> Unit,
    onTapGridCell: (Int, Int) -> Unit,
    onTapComponent: (String) -> Unit,
    onTapPin: (String, String) -> Unit,
    onRotateSelected: () -> Unit,
    onUnwireSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onSelectProbeSlot: (Int) -> Unit,
    onOpenDrcSheet: () -> Unit,
    onOpenStatsSheet: () -> Unit,
    onOpenRegistrySheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val circuit = state.activeCircuit ?: return
    val frame = state.simulationFrame
    val drc = state.drcReport

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        SchematicBgTop,
                        SchematicBgMid,
                        SchematicBgMid,
                        SchematicBgBottom
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Clean Header aligned cleanly alongside the Top-Right Coral Corner Tab
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 24.dp, start = 24.dp, end = 82.dp)
            ) {
                Text(
                    text = circuit.name,
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    letterSpacing = (-0.5).sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = circuit.schematicSubtitle,
                    fontFamily = PlusJakartaSansFamily,
                    fontSize = 13.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Optional Manual Builder Toolbar when Edit Mode is active
            AnimatedVisibility(visible = state.isManualEditMode) {
                ManualBuilderToolbar(
                    activeTool = state.builderTool,
                    hasSelectedComponent = state.selectedComponentId != null,
                    statusToast = state.statusToast,
                    onOpenPalette = onOpenComponentPalette,
                    onSetTool = onSetBuilderTool,
                    onRotate = onRotateSelected,
                    onUnwire = onUnwireSelected,
                    onDelete = onDeleteSelected
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Interactive Schematic Canvas
            SchematicCanvas(
                circuit = circuit,
                isManualEditMode = state.isManualEditMode,
                selectedComponentId = state.selectedComponentId,
                pendingWireStart = state.pendingWireStart,
                isPlacingComponent = state.pendingAddType != null,
                onTapGridCell = onTapGridCell,
                onTapComponent = onTapComponent,
                onTapPin = onTapPin,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 14.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Clean Matte Probe Channel Cards matching reference mockup
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val visibleProbes = circuit.probes.take(4)
                visibleProbes.forEach { probe ->
                    val isSelected = state.isManualEditMode &&
                        state.builderTool == BuilderTool.PROBE &&
                        state.activeProbeSlot == probe.channelIndex
                    val readingText = if (!drc.isPass) "BLOCKED" else formatProbeCardReading(circuit, probe, frame)
                    val isReferenceRail = probe.targetCompId in setOf("vcc", "v_sup", "v_cc")
                    ProbeChannelCard(
                        probe = probe,
                        reading = readingText,
                        isSelected = isSelected,
                        isReferenceDot = isReferenceRail,
                        onClick = { onSelectProbeSlot(probe.channelIndex) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Telemetry + Low-Glare Edit & DRC Footer Row above Curved Bottom Dock
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val primaryMetric = if (drc.isPass) frame?.metrics?.get(circuit.probes.firstOrNull()?.channelIndex ?: 1) else null

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Square-wave pulse icon matching mockup
                    Canvas(modifier = Modifier.size(width = 22.dp, height = 16.dp)) {
                        val p = Path().apply {
                            moveTo(0f, size.height * 0.85f)
                            lineTo(size.width * 0.25f, size.height * 0.85f)
                            lineTo(size.width * 0.25f, size.height * 0.15f)
                            lineTo(size.width * 0.72f, size.height * 0.15f)
                            lineTo(size.width * 0.72f, size.height * 0.85f)
                            lineTo(size.width, size.height * 0.85f)
                        }
                        drawPath(
                            path = p,
                            color = SchematicWireMuted,
                            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))

                    when {
                        !drc.isPass || primaryMetric == null -> {
                            FooterMetricColumn(
                                label = "DRC Gate",
                                value = if (!drc.isPass) "Halted" else "--",
                                valueColor = if (!drc.isPass) DrcErrorRed else TextPrimary
                            )
                        }
                        circuit.id == "led_flasher_555" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                                FooterMetricColumn(
                                    label = "Duty Cycle",
                                    value = String.format(java.util.Locale.US, "%.1f%%", primaryMetric.dutyCyclePercent)
                                )
                                FooterMetricColumn(
                                    label = "Pulse Width",
                                    value = EngineeringFormat.formatTimePeriod(primaryMetric.pulseWidthSec)
                                )
                            }
                        }
                        circuit.id == "am_mod_demod" || circuit.id == "am_gilbert_cell" -> {
                            val mod = circuit.components.find { it.id == "u3" || it.id == "u1" }
                                ?.params?.get("modIndex") ?: 0.0
                            val carrierFreq = circuit.components.find { it.id == "v_car" || it.id == "v_rf" }
                                ?.params?.get("frequency") ?: 0.0
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                FooterMetricColumn(
                                    label = "Mod Depth",
                                    value = "${(mod * 100).toInt()}% m"
                                )
                                if (carrierFreq > 0.0) {
                                    FooterMetricColumn(
                                        label = "Carrier",
                                        value = EngineeringFormat.formatFrequency(carrierFreq)
                                    )
                                }
                            }
                        }
                        circuit.id == "dff_divider_3stage" -> {
                            val q3 = frame?.metrics?.get(2)?.frequencyHz ?: 0.0
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                FooterMetricColumn(label = "Div Ratio", value = "f / 8")
                                FooterMetricColumn(
                                    label = "Out Freq",
                                    value = if (q3 > 0.05) EngineeringFormat.formatFrequency(q3) else "--"
                                )
                            }
                        }
                        else -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                FooterMetricColumn(
                                    label = "Signal Span",
                                    value = EngineeringFormat.formatMeasurement(primaryMetric.peakToPeakV, primaryMetric.mode)
                                )
                                if (primaryMetric.frequencyHz > 0.05 && circuit.id != "voltage_multiplier") {
                                    FooterMetricColumn(
                                        label = "Frequency",
                                        value = EngineeringFormat.formatFrequency(primaryMetric.frequencyHz)
                                    )
                                } else {
                                    FooterMetricColumn(
                                        label = "Peak Out",
                                        value = EngineeringFormat.formatMeasurement(primaryMetric.maxV, primaryMetric.mode)
                                    )
                                }
                            }
                        }
                    }
                }

                // Refined Matte Edit Icon + Discreet DRC Status Pill
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (state.isManualEditMode) CoralStart.copy(alpha = 0.2f) else MatteControlBg)
                            .border(
                                1.dp,
                                if (state.isManualEditMode) CoralStart else MatteControlBorder,
                                RoundedCornerShape(9.dp)
                            )
                            .testTag("toggle_manual_edit_tab")
                            .clickable(onClick = onToggleManualEdit),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Toggle manual schematic edit mode",
                            tint = if (state.isManualEditMode) CoralStart else DockIconMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    val hasIssues = drc.errorCount > 0 || drc.warningCount > 0
                    val drcAccent = when {
                        drc.errorCount > 0 -> DrcErrorRed
                        drc.warningCount > 0 -> DrcWarnAmber
                        else -> DrcPassGreen
                    }
                    val drcLabel = when {
                        drc.errorCount > 0 -> "DRC ${drc.errorCount}E"
                        drc.warningCount > 0 -> "DRC ${drc.warningCount}W"
                        else -> "DRC"
                    }
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (hasIssues) drcAccent.copy(alpha = 0.14f) else MatteControlBg)
                            .border(
                                1.dp,
                                if (hasIssues) drcAccent.copy(alpha = 0.45f) else MatteControlBorder,
                                RoundedCornerShape(9.dp)
                            )
                            .testTag("drc_status_pill")
                            .clickable(onClick = onOpenDrcSheet)
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when {
                                drc.errorCount > 0 -> Icons.Filled.ErrorOutline
                                drc.warningCount > 0 -> Icons.Filled.WarningAmber
                                else -> Icons.Filled.CheckCircle
                            },
                            contentDescription = "Open DRC diagnostic report",
                            tint = drcAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = drcLabel,
                            color = if (hasIssues) drcAccent else TextSecondary,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Full-Bleed Sculpted Curved Bottom Navigation Dock matching mockup 100%
            CurvedBottomDock(
                onLeftSettings = onOpenStatsSheet,
                onCenterSwitchToScope = onSwitchToScope,
                onRightLibrary = onOpenRegistrySheet
            )
        }

        // Flush Top-Right Coral-Orange Corner Tab matching mockup 100%
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .shadow(
                    elevation = 16.dp,
                    shape = RoundedCornerShape(bottomStart = 24.dp),
                    ambientColor = CoralEnd,
                    spotColor = CoralEnd
                )
                .clip(RoundedCornerShape(bottomStart = 24.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(CoralStart, CoralEnd),
                        start = Offset.Zero,
                        end = Offset(160f, 200f)
                    )
                )
                .width(64.dp)
                .testTag("floating_scope_badge")
                .clickable(onClick = onSwitchToScope)
                .statusBarsPadding()
                .height(58.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(28.dp)
                    .semantics { contentDescription = "Switch to Oscilloscope View" }
            ) {
                val w = size.width
                val h = size.height
                // Stylized sweeping signal crest glyph matching reference mockup
                val wing = Path().apply {
                    moveTo(w * 0.14f, h * 0.16f)
                    cubicTo(w * 0.42f, h * 0.24f, w * 0.56f, h * 0.40f, w * 0.62f, h * 0.56f)
                    cubicTo(w * 0.72f, h * 0.48f, w * 0.84f, h * 0.48f, w * 0.94f, h * 0.54f)
                    cubicTo(w * 0.74f, h * 0.56f, w * 0.60f, h * 0.68f, w * 0.44f, h * 0.88f)
                    cubicTo(w * 0.44f, h * 0.66f, w * 0.36f, h * 0.42f, w * 0.14f, h * 0.16f)
                    close()
                }
                drawPath(wing, color = TextPrimary)
            }
        }
    }
}

@Composable
private fun FooterMetricColumn(
    label: String,
    value: String,
    valueColor: Color = TextPrimary
) {
    Column {
        Text(
            text = label,
            fontFamily = PlusJakartaSansFamily,
            color = TextSecondary,
            fontSize = 11.sp
        )
        Text(
            text = value,
            fontFamily = PlusJakartaSansFamily,
            color = valueColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ManualBuilderToolbar(
    activeTool: BuilderTool,
    hasSelectedComponent: Boolean,
    statusToast: String?,
    onOpenPalette: () -> Unit,
    onSetTool: (BuilderTool) -> Unit,
    onRotate: () -> Unit,
    onUnwire: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MatteSurface)
            .border(1.dp, MatteBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolChip(
                label = "+ Part",
                selected = false,
                icon = Icons.Filled.Add,
                onClick = onOpenPalette,
                tag = "builder_add_part"
            )
            ToolChip(
                label = "Select",
                selected = activeTool == BuilderTool.SELECT_MOVE,
                icon = Icons.Filled.Edit,
                onClick = { onSetTool(BuilderTool.SELECT_MOVE) },
                tag = "builder_select_tool"
            )
            ToolChip(
                label = "Wire",
                selected = activeTool == BuilderTool.WIRE,
                icon = Icons.Filled.Timeline,
                onClick = { onSetTool(BuilderTool.WIRE) },
                tag = "builder_wire_tool"
            )
            ToolChip(
                label = "Probe",
                selected = activeTool == BuilderTool.PROBE,
                icon = Icons.Filled.Tune,
                onClick = { onSetTool(BuilderTool.PROBE) },
                tag = "builder_probe_tool"
            )
            if (hasSelectedComponent) {
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MatteSurfaceElevated)
                        .clickable(onClick = onRotate),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.RotateRight, "Rotate selected part", tint = TextPrimary, modifier = Modifier.size(16.dp))
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(DrcWarnAmber.copy(alpha = 0.2f))
                        .clickable(onClick = onUnwire),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.LinkOff, "Disconnect wires on selected part", tint = DrcWarnAmber, modifier = Modifier.size(16.dp))
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(DrcErrorRed.copy(alpha = 0.2f))
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Delete, "Delete selected part", tint = DrcErrorRed, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (statusToast != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = statusToast,
                color = CoralStart,
                fontSize = 11.sp,
                fontFamily = JetBrainsMonoFamily
            )
        }
    }
}

@Composable
private fun ToolChip(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) CoralStart.copy(alpha = 0.22f) else MatteSurfaceElevated)
            .border(1.dp, if (selected) CoralStart else MatteBorderSubtle, RoundedCornerShape(9.dp))
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) CoralStart else TextPrimary,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = if (selected) CoralStart else TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ProbeChannelCard(
    probe: ProbeChannel,
    reading: String,
    isSelected: Boolean,
    isReferenceDot: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(13.dp),
                ambientColor = Color.Black,
                spotColor = Color.Black
            )
            .clip(RoundedCornerShape(13.dp))
            .background(
                Brush.verticalGradient(
                    listOf(ProbeCardTop, ProbeCardBottom)
                )
            )
            .border(
                width = 1.dp,
                brush = if (isSelected) {
                    Brush.verticalGradient(listOf(probe.color.copy(alpha = 0.7f), probe.color.copy(alpha = 0.35f)))
                } else {
                    Brush.verticalGradient(listOf(ProbeCardBorderTop, ProbeCardBorderBottom))
                },
                shape = RoundedCornerShape(13.dp)
            )
            .testTag("probe_card_ch${probe.channelIndex}")
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isReferenceDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ProbeReferenceDot)
                )
                Spacer(modifier = Modifier.width(12.dp))
            } else {
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(probe.color)
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            Text(
                text = probe.name,
                fontFamily = PlusJakartaSansFamily,
                color = ProbeCardText,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Text(
            text = reading,
            fontFamily = PlusJakartaSansFamily,
            color = TextPrimary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun CurvedBottomDock(
    onLeftSettings: () -> Unit,
    onCenterSwitchToScope: () -> Unit,
    onRightLibrary: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxWidth()
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
        ) {
            val w = size.width
            val h = size.height
            val dockTopH = 74.dp.toPx().coerceAtMost(h)
            val wingY = dockTopH * 0.42f
            val peakY = 4.dp.toPx()
            val cx = w * 0.5f
            val domeHalfW = minOf(w * 0.21f, 82.dp.toPx())

            val dockPath = Path().apply {
                moveTo(0f, h)
                lineTo(0f, wingY)
                lineTo(cx - domeHalfW, wingY)
                cubicTo(
                    cx - domeHalfW * 0.56f, wingY,
                    cx - domeHalfW * 0.46f, peakY,
                    cx, peakY
                )
                cubicTo(
                    cx + domeHalfW * 0.46f, peakY,
                    cx + domeHalfW * 0.56f, wingY,
                    cx + domeHalfW, wingY
                )
                lineTo(w, wingY)
                lineTo(w, h)
                close()
            }

            drawPath(
                path = dockPath,
                brush = Brush.verticalGradient(
                    colors = listOf(DockSurfaceTop, DockSurface, DockSurface),
                    startY = peakY,
                    endY = dockTopH
                )
            )

            // Clip inner dome disc & rim arc strictly inside the dock silhouette
            clipPath(dockPath) {
                val discRadius = domeHalfW * 0.78f
                val discCenter = Offset(cx, peakY + discRadius * 0.72f)
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(DockDomeTop.copy(alpha = 0.75f), DockSurface),
                        startY = discCenter.y - discRadius,
                        endY = discCenter.y + discRadius
                    ),
                    radius = discRadius,
                    center = discCenter
                )
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(DockContour.copy(alpha = 0.55f), Color.Transparent),
                        startY = discCenter.y - discRadius,
                        endY = discCenter.y + discRadius * 0.45f
                    ),
                    radius = discRadius,
                    center = discCenter,
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }

            // Whisper-soft top rim highlight over the center dome curve only
            val domeRim = Path().apply {
                moveTo(cx - domeHalfW, wingY)
                cubicTo(
                    cx - domeHalfW * 0.56f, wingY,
                    cx - domeHalfW * 0.46f, peakY,
                    cx, peakY
                )
                cubicTo(
                    cx + domeHalfW * 0.46f, peakY,
                    cx + domeHalfW * 0.56f, wingY,
                    cx + domeHalfW, wingY
                )
            }
            drawPath(
                path = domeRim,
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, DockContour.copy(alpha = 0.48f), Color.Transparent),
                    startX = cx - domeHalfW,
                    endX = cx + domeHalfW
                ),
                style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .padding(horizontal = 36.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .offset(y = 14.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .testTag("dock_settings_button")
                        .clickable(onClick = onLeftSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Circuit parameters and settings",
                        tint = DockIconMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Center white circle with dark downward chevron cutout matching mockup
                Box(
                    modifier = Modifier
                        .offset(y = 1.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .testTag("dock_mode_switch_button")
                        .clickable(onClick = onCenterSwitchToScope),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(27.dp)
                            .clip(CircleShape)
                            .background(TextPrimary),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(13.dp)) {
                            val chevron = Path().apply {
                                moveTo(size.width * 0.10f, size.height * 0.28f)
                                lineTo(size.width * 0.50f, size.height * 0.72f)
                                lineTo(size.width * 0.90f, size.height * 0.28f)
                            }
                            drawPath(
                                path = chevron,
                                color = DockSurface,
                                style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                }

                // Right bold side-by-side opposing up/down arrows matching mockup
                Box(
                    modifier = Modifier
                        .offset(y = 14.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .testTag("dock_library_button")
                        .clickable(onClick = onRightLibrary)
                        .semantics { contentDescription = "Open Circuit Registry Library" },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(20.dp)) {
                        val w = size.width
                        val h = size.height
                        val sw = 2.3.dp.toPx()
                        // Left arrow pointing UP
                        val lx = w * 0.30f
                        val upPath = Path().apply {
                            moveTo(lx, h * 0.80f)
                            lineTo(lx, h * 0.20f)
                            moveTo(lx - w * 0.16f, h * 0.38f)
                            lineTo(lx, h * 0.18f)
                            lineTo(lx + w * 0.16f, h * 0.38f)
                        }
                        drawPath(
                            path = upPath,
                            color = DockIconMuted,
                            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        // Right arrow pointing DOWN
                        val rx = w * 0.70f
                        val downPath = Path().apply {
                            moveTo(rx, h * 0.20f)
                            lineTo(rx, h * 0.80f)
                            moveTo(rx - w * 0.16f, h * 0.62f)
                            lineTo(rx, h * 0.82f)
                            lineTo(rx + w * 0.16f, h * 0.62f)
                        }
                        drawPath(
                            path = downPath,
                            color = DockIconMuted,
                            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

private fun formatProbeCardReading(
    circuit: CircuitDefinition,
    probe: ProbeChannel,
    frame: com.example.model.SimulationFrame?
): String {
    val metrics = frame?.metrics?.get(probe.channelIndex) ?: return "--"
    val magStr = EngineeringFormat.formatMeasurement(metrics.maxV, metrics.mode)
    return if (circuit.isDigitalTimeline) {
        if (metrics.frequencyHz > 0.05) EngineeringFormat.formatFrequency(metrics.frequencyHz)
        else magStr
    } else {
        if (metrics.frequencyHz > 5000.0) {
            "${EngineeringFormat.formatFrequency(metrics.frequencyHz)} · $magStr"
        } else {
            magStr
        }
    }
}
