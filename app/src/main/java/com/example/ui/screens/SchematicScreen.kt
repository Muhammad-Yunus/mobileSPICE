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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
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
import com.example.ui.theme.DrcErrorRed
import com.example.ui.theme.DrcPassGreen
import com.example.ui.theme.DrcWarnAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.MatteBorder
import com.example.ui.theme.MatteBorderSubtle
import com.example.ui.theme.MatteSurface
import com.example.ui.theme.MatteSurfaceElevated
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
            .background(MatteBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Top Row with Left Edit Tab + Header + Top-Right Coral Squircle Badge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 88.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left-edge vertical Edit/Probe pill tab
                    Box(
                        modifier = Modifier
                            .width(30.dp)
                            .height(58.dp)
                            .clip(RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
                            .background(if (state.isManualEditMode) CoralStart.copy(alpha = 0.2f) else MatteSurface)
                            .border(
                                1.dp,
                                if (state.isManualEditMode) CoralStart else MatteBorderSubtle,
                                RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
                            )
                            .testTag("toggle_manual_edit_tab")
                            .clickable(onClick = onToggleManualEdit),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Toggle manual schematic edit mode",
                            tint = if (state.isManualEditMode) CoralStart else TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = circuit.name,
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = circuit.schematicSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Floating Coral-Orange Squircle Badge in Top-Right Corner
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 16.dp)
                        .size(56.dp)
                        .shadow(10.dp, RoundedCornerShape(16.dp), ambientColor = CoralStart, spotColor = CoralEnd)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(CoralStart, CoralEnd)))
                        .testTag("floating_scope_badge")
                        .clickable(onClick = onSwitchToScope),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.ShowChart,
                        contentDescription = "Switch to Oscilloscope View",
                        tint = TextPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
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

            // Vertical Channel Probe Cards (CH1, CH2, CH3)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val visibleProbes = circuit.probes.take(4)
                visibleProbes.forEach { probe ->
                    val isSelected = state.activeProbeSlot == probe.channelIndex
                    val readingText = if (!drc.isPass) "BLOCKED" else formatProbeCardReading(circuit, probe, frame)
                    ProbeChannelCard(
                        probe = probe,
                        reading = readingText,
                        isSelected = isSelected,
                        onClick = { onSelectProbeSlot(probe.channelIndex) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // DRC & Pulse Footer above Curved Dock
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left summary metric (strictly derived from live SPICE frame; never hardcoded when blocked)
                val primaryMetric = if (drc.isPass) frame?.metrics?.get(circuit.probes.firstOrNull()?.channelIndex ?: 1) else null
                Column {
                    val label = when (circuit.id) {
                        "led_flasher_555" -> "Duty Cycle / Pulse Width"
                        "am_mod_demod", "am_gilbert_cell" -> "Modulation Depth"
                        "dff_divider_3stage" -> "Pulse frequency"
                        else -> "Signal Peak-to-Peak"
                    }
                    val valStr = if (!drc.isPass || primaryMetric == null) {
                        if (!drc.isPass) "Halted" else "--"
                    } else when (circuit.id) {
                        "led_flasher_555" -> {
                            val d = primaryMetric.dutyCyclePercent
                            val pw = primaryMetric.pulseWidthSec
                            "${String.format(java.util.Locale.US, "%.1f%%", d)}  ·  ${EngineeringFormat.formatTimePeriod(pw)}"
                        }
                        "am_mod_demod", "am_gilbert_cell" -> {
                            val mod = circuit.components.find { it.id == "u3" || it.id == "u1" }
                                ?.params?.get("modIndex") ?: 0.0
                            "${(mod * 100).toInt()}% m"
                        }
                        "dff_divider_3stage" -> {
                            val q3 = frame?.metrics?.get(2)?.frequencyHz ?: 0.0
                            if (q3 > 1.0) "${EngineeringFormat.formatFrequency(q3)}  f/8" else "--"
                        }
                        else -> EngineeringFormat.formatMeasurement(primaryMetric.peakToPeakV, primaryMetric.mode)
                    }
                    Text(text = label, color = TextSecondary, fontSize = 11.sp)
                    Text(
                        text = valStr,
                        color = if (!drc.isPass) DrcErrorRed else TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JetBrainsMonoFamily
                    )
                }

                // Real-time DRC Status Pill
                val drcColor = when {
                    drc.errorCount > 0 -> DrcErrorRed
                    drc.warningCount > 0 -> DrcWarnAmber
                    else -> DrcPassGreen
                }
                val drcLabel = when {
                    drc.errorCount > 0 -> "DRC: ${drc.errorCount} ERR"
                    drc.warningCount > 0 -> "DRC: ${drc.warningCount} WARN"
                    else -> "DRC: PASS"
                }
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(drcColor.copy(alpha = 0.14f))
                        .border(1.dp, drcColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .testTag("drc_status_pill")
                        .clickable(onClick = onOpenDrcSheet)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when {
                            drc.errorCount > 0 -> Icons.Filled.ErrorOutline
                            drc.warningCount > 0 -> Icons.Filled.WarningAmber
                            else -> Icons.Filled.CheckCircle
                        },
                        contentDescription = "Open DRC diagnostic report",
                        tint = drcColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = drcLabel,
                        color = drcColor,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Curved Bottom Navigation Dock
            CurvedBottomDock(
                onLeftSettings = onOpenStatsSheet,
                onCenterSwitchToScope = onSwitchToScope,
                onRightDrcOrLibrary = onOpenRegistrySheet
            )
        }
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
                    Icon(Icons.Filled.RotateRight, "Rotate selected part", tint = TextPrimary, modifier = Modifier.size(16.dp))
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
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(MatteSurface)
            .border(
                width = 1.dp,
                color = if (isSelected) probe.color.copy(alpha = 0.7f) else MatteBorderSubtle,
                shape = RoundedCornerShape(13.dp)
            )
            .testTag("probe_card_ch${probe.channelIndex}")
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.MoreVert,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(probe.color)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = probe.name,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Text(
            text = reading,
            color = TextPrimary,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun CurvedBottomDock(
    onLeftSettings: () -> Unit,
    onCenterSwitchToScope: () -> Unit,
    onRightDrcOrLibrary: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val domePath = Path().apply {
                moveTo(0f, h)
                lineTo(0f, h * 0.35f)
                quadraticTo(w * 0.25f, h * 0.35f, w * 0.35f, h * 0.12f)
                quadraticTo(w * 0.5f, -h * 0.08f, w * 0.65f, h * 0.12f)
                quadraticTo(w * 0.75f, h * 0.35f, w, h * 0.35f)
                lineTo(w, h)
                close()
            }
            drawPath(domePath, Color(0xFF191B1F))
            val arcLine = Path().apply {
                moveTo(0f, h * 0.35f)
                quadraticTo(w * 0.25f, h * 0.35f, w * 0.35f, h * 0.12f)
                quadraticTo(w * 0.5f, -h * 0.08f, w * 0.65f, h * 0.12f)
                quadraticTo(w * 0.75f, h * 0.35f, w, h * 0.35f)
            }
            drawPath(arcLine, MatteBorderSubtle, style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round))
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 34.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .testTag("dock_settings_button")
                    .clickable(onClick = onLeftSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "Circuit parameters and settings",
                    tint = TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }

            // Center Mode Switch Dome Button
            Box(
                modifier = Modifier
                    .offset(y = (-4).dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(TextPrimary)
                    .testTag("dock_mode_switch_button")
                    .clickable(onClick = onCenterSwitchToScope),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Return to Oscilloscope View",
                    tint = MatteBackground,
                    modifier = Modifier.size(26.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .testTag("dock_library_button")
                    .clickable(onClick = onRightDrcOrLibrary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.FolderOpen,
                    contentDescription = "Open Circuit Registry Library",
                    tint = TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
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
        if (metrics.frequencyHz > 1.0) EngineeringFormat.formatFrequency(metrics.frequencyHz)
        else magStr
    } else {
        if (metrics.frequencyHz > 5000.0) {
            "${EngineeringFormat.formatFrequency(metrics.frequencyHz)} · $magStr"
        } else {
            magStr
        }
    }
}
