package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CircuitDefinition
import com.example.model.DrcReport
import com.example.model.ProbeChannel
import com.example.model.ProbeMetrics
import com.example.model.ProbeMode
import com.example.ui.BuilderTool
import com.example.ui.EngineeringFormat
import com.example.ui.SplitLayoutMode
import com.example.ui.theme.BackTabBorder
import com.example.ui.theme.BackTabEnd
import com.example.ui.theme.BackTabStart
import com.example.ui.theme.CoralEnd
import com.example.ui.theme.CoralStart
import com.example.ui.theme.DockSurface
import com.example.ui.theme.DockSurfaceTop
import com.example.ui.theme.DrcErrorRed
import com.example.ui.theme.DrcPassGreen
import com.example.ui.theme.DrcWarnAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.MatteBorder
import com.example.ui.theme.MatteBorderSubtle
import com.example.ui.theme.MatteButtonBorder
import com.example.ui.theme.MatteButtonBottom
import com.example.ui.theme.MatteButtonTop
import com.example.ui.theme.MatteControlBg
import com.example.ui.theme.MatteControlBorder
import com.example.ui.theme.MatteSurface
import com.example.ui.theme.MatteSurfaceElevated
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.ProbeCoralRed
import com.example.ui.theme.SchematicWire
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun LabHeaderBar(
    circuit: CircuitDefinition,
    focusedProbe: ProbeChannel?,
    focusedMetrics: ProbeMetrics?,
    isRunning: Boolean,
    isBlocked: Boolean,
    onOpenRegistry: () -> Unit,
    onCycleFocusChannel: () -> Unit,
    onToggleSimulate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MatteBackground)
            .statusBarsPadding()
            .padding(top = 6.dp, bottom = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left-edge vertical "back" tab opening the Circuit Registry
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp))
                .background(Brush.horizontalGradient(listOf(BackTabStart, BackTabEnd)))
                .border(1.dp, BackTabBorder, RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp))
                .testTag("back_registry_tab")
                .clickable(onClick = onOpenRegistry),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "list",
                color = SchematicWire,
                fontFamily = PlusJakartaSansFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.rotate(-90f),
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = circuit.name,
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                lineHeight = 20.sp,
                letterSpacing = (-0.3).sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val heroSummary = when {
                isBlocked -> "DRC Error · Simulation Halted"
                focusedMetrics != null && focusedMetrics.frequencyHz > 0.05 && circuit.id != "voltage_multiplier" ->
                    "${circuit.subtitle} · ${EngineeringFormat.formatFrequency(focusedMetrics.frequencyHz)}"
                focusedMetrics != null ->
                    "${circuit.subtitle} · ${EngineeringFormat.formatMeasurement(focusedMetrics.maxV, focusedMetrics.mode)}"
                else -> circuit.subtitle
            }
            Text(
                text = heroSummary,
                fontFamily = PlusJakartaSansFamily,
                fontSize = 11.sp,
                color = if (isBlocked) DrcErrorRed else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Channel / Status Pill
        val probeColor = focusedProbe?.color ?: ProbeCoralRed
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MatteControlBg)
                .border(1.dp, MatteControlBorder, RoundedCornerShape(10.dp))
                .testTag("channel_badge")
                .clickable(onClick = onCycleFocusChannel)
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(probeColor)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = focusedProbe?.let { "CH${it.channelIndex}" } ?: circuit.badgeTop,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = TextPrimary
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Coral-Orange Play / Pause CTA
        Row(
            modifier = Modifier
                .height(36.dp)
                .shadow(
                    elevation = 8.dp,
                    shape = RoundedCornerShape(10.dp),
                    ambientColor = CoralStart,
                    spotColor = CoralEnd
                )
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(CoralStart, CoralEnd)))
                .testTag("simulate_button")
                .clickable(onClick = onToggleSimulate)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isRunning) "Pause simulation" else "Run simulation",
                tint = TextPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isRunning) "Pause" else "Run",
                fontFamily = PlusJakartaSansFamily,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun TelemetryReadoutStrip(
    probes: List<ProbeChannel>,
    focusedProbe: ProbeChannel?,
    focusedMetrics: ProbeMetrics?,
    isBlocked: Boolean,
    timePerDivSec: Double,
    splitLayoutMode: SplitLayoutMode,
    onSelectChannel: (Int) -> Unit,
    onCycleTimebase: () -> Unit,
    onCycleSplitMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MatteSurface)
            .border(width = 1.dp, color = MatteBorderSubtle)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left & Center: Scrollable channel selector dots + live Max/Min/Freq/RMS metrics
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Probe channel dot selector pills
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MatteControlBg)
                    .border(1.dp, MatteControlBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("cycle_probe_dots"),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                probes.forEach { probe ->
                    val isFocused = probe.channelIndex == focusedProbe?.channelIndex
                    Box(
                        modifier = Modifier
                            .size(if (isFocused) 12.dp else 9.dp)
                            .clip(CircleShape)
                            .background(probe.color.copy(alpha = if (isFocused) 1f else 0.42f))
                            .border(
                                width = if (isFocused) 1.5.dp else 0.dp,
                                color = if (isFocused) TextPrimary else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { onSelectChannel(probe.channelIndex) }
                    )
                }
            }

            if (isBlocked || focusedMetrics == null) {
                Text(
                    text = if (isBlocked) "DRC Halted" else "Standby",
                    fontFamily = JetBrainsMonoFamily,
                    color = if (isBlocked) DrcErrorRed else TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            } else {
                val mode = focusedMetrics.mode
                val isCur = mode == ProbeMode.CURRENT
                val maxLabel = if (isCur) "Imax" else "Max"
                val minLabel = if (isCur) "Imin" else "Min"
                val maxStr = EngineeringFormat.formatMeasurement(focusedMetrics.maxV, mode)
                val minStr = EngineeringFormat.formatMeasurement(focusedMetrics.minV, mode)
                val rmsStr = EngineeringFormat.formatMeasurement(focusedMetrics.rmsV, mode)
                val freqStr = if (focusedMetrics.frequencyHz > 0.05) {
                    EngineeringFormat.formatFrequency(focusedMetrics.frequencyHz)
                } else null

                InlineMetricChip(maxLabel, maxStr)
                InlineMetricChip(minLabel, minStr)
                if (freqStr != null) {
                    InlineMetricChip("Freq", freqStr)
                }
                InlineMetricChip("RMS", rmsStr)
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Right: Timebase selector & Split ratio toggle
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MatteControlBg)
                    .border(1.dp, MatteControlBorder, RoundedCornerShape(8.dp))
                    .testTag("timebase_pill_button")
                    .clickable(onClick = onCycleTimebase)
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = EngineeringFormat.formatTimePerDiv(timePerDivSec),
                    fontFamily = JetBrainsMonoFamily,
                    color = SchematicWire,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            val splitLabel = when (splitLayoutMode) {
                SplitLayoutMode.BALANCED -> "50/50"
                SplitLayoutMode.WAVEFORM_FOCUS -> "Wave+"
                SplitLayoutMode.SCHEMATIC_FOCUS -> "Sch+"
            }
            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MatteControlBg)
                    .border(1.dp, MatteControlBorder, RoundedCornerShape(8.dp))
                    .testTag("split_mode_button")
                    .clickable(onClick = onCycleSplitMode)
                    .padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.UnfoldMore,
                    contentDescription = "Cycle waveform and schematic split height",
                    tint = CoralStart,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = splitLabel,
                    fontFamily = JetBrainsMonoFamily,
                    color = TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun InlineMetricChip(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$label ",
            fontFamily = PlusJakartaSansFamily,
            color = TextSecondary,
            fontSize = 10.5.sp
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SchematicPaneHeader(
    schematicSubtitle: String,
    drc: DrcReport,
    isManualEditMode: Boolean,
    onToggleManualEdit: () -> Unit,
    onOpenDrcSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = schematicSubtitle,
            fontFamily = PlusJakartaSansFamily,
            color = TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isManualEditMode) CoralStart.copy(alpha = 0.2f) else MatteControlBg)
                    .border(
                        1.dp,
                        if (isManualEditMode) CoralStart else MatteControlBorder,
                        RoundedCornerShape(8.dp)
                    )
                    .testTag("toggle_manual_edit_tab")
                    .clickable(onClick = onToggleManualEdit)
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "Toggle manual schematic edit mode",
                    tint = if (isManualEditMode) CoralStart else SchematicWire,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isManualEditMode) "Done" else "Edit",
                    fontFamily = PlusJakartaSansFamily,
                    color = if (isManualEditMode) CoralStart else TextSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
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
                else -> "DRC OK"
            }
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (hasIssues) drcAccent.copy(alpha = 0.14f) else MatteControlBg)
                    .border(
                        1.dp,
                        if (hasIssues) drcAccent.copy(alpha = 0.45f) else MatteControlBorder,
                        RoundedCornerShape(8.dp)
                    )
                    .testTag("drc_status_pill")
                    .clickable(onClick = onOpenDrcSheet)
                    .padding(horizontal = 8.dp),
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
}

@Composable
fun CompactManualBuilderToolbar(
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
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MatteSurface)
            .border(1.dp, MatteBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BuilderToolChip(
                label = "+ Part",
                selected = false,
                icon = Icons.Filled.Add,
                onClick = onOpenPalette,
                tag = "builder_add_part"
            )
            BuilderToolChip(
                label = "Select",
                selected = activeTool == BuilderTool.SELECT_MOVE,
                icon = Icons.Filled.Edit,
                onClick = { onSetTool(BuilderTool.SELECT_MOVE) },
                tag = "builder_select_tool"
            )
            BuilderToolChip(
                label = "Wire",
                selected = activeTool == BuilderTool.WIRE,
                icon = Icons.Filled.Timeline,
                onClick = { onSetTool(BuilderTool.WIRE) },
                tag = "builder_wire_tool"
            )
            BuilderToolChip(
                label = "Probe",
                selected = activeTool == BuilderTool.PROBE,
                icon = Icons.Filled.Tune,
                onClick = { onSetTool(BuilderTool.PROBE) },
                tag = "builder_probe_tool"
            )
            if (hasSelectedComponent) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MatteSurfaceElevated)
                        .clickable(onClick = onRotate),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.RotateRight,
                        contentDescription = "Rotate selected part",
                        tint = TextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(DrcWarnAmber.copy(alpha = 0.2f))
                        .clickable(onClick = onUnwire),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.LinkOff,
                        contentDescription = "Disconnect wires on selected part",
                        tint = DrcWarnAmber,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(DrcErrorRed.copy(alpha = 0.2f))
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete selected part",
                        tint = DrcErrorRed,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
        if (statusToast != null) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = statusToast,
                color = CoralStart,
                fontSize = 10.5.sp,
                fontFamily = JetBrainsMonoFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BuilderToolChip(
    label: String,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) CoralStart.copy(alpha = 0.22f) else MatteSurfaceElevated)
            .border(1.dp, if (selected) CoralStart else MatteBorderSubtle, RoundedCornerShape(8.dp))
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) CoralStart else TextPrimary,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = if (selected) CoralStart else TextPrimary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun UnifiedBottomBar(
    circuitIndex: Int,
    totalCircuits: Int,
    onPreviousPreset: () -> Unit,
    onNextPreset: () -> Unit,
    onOpenRegistry: () -> Unit,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(DockSurfaceTop, DockSurface)))
            .border(width = 1.dp, color = MatteBorderSubtle)
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PresetNavTriangleButton(
                isLeft = true,
                onClick = onPreviousPreset,
                tag = "prev_preset_button"
            )
            PresetNavTriangleButton(
                isLeft = false,
                onClick = onNextPreset,
                tag = "next_preset_button"
            )
        }

        // Center Circuit Library Selector Pill
        Row(
            modifier = Modifier
                .height(40.dp)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(11.dp))
                .background(MatteControlBg)
                .border(1.dp, MatteControlBorder, RoundedCornerShape(11.dp))
                .testTag("dock_library_button")
                .clickable(onClick = onOpenRegistry)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Layers,
                contentDescription = "Open circuit registry",
                tint = CoralStart,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Circuits (${circuitIndex + 1}/$totalCircuits)",
                fontFamily = PlusJakartaSansFamily,
                color = SchematicWire,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }

        // Right Stats & Parameter Sliders Pill
        Row(
            modifier = Modifier
                .height(40.dp)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(11.dp))
                .background(Brush.verticalGradient(listOf(MatteButtonTop, MatteButtonBottom)))
                .border(1.dp, MatteButtonBorder, RoundedCornerShape(11.dp))
                .testTag("stats_button")
                .clickable(onClick = onOpenStats)
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.BarChart,
                contentDescription = "Open probe telemetry and sliders",
                tint = TextPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Stats",
                fontFamily = PlusJakartaSansFamily,
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PresetNavTriangleButton(
    isLeft: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 40.dp)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(11.dp))
            .background(MatteControlBg)
            .border(1.dp, MatteControlBorder, RoundedCornerShape(11.dp))
            .testTag(tag)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(9.dp)) {
            val path = Path().apply {
                if (isLeft) {
                    moveTo(0f, size.height / 2f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                } else {
                    moveTo(size.width, size.height / 2f)
                    lineTo(0f, 0f)
                    lineTo(0f, size.height)
                }
                close()
            }
            drawPath(path, color = if (isLeft) TextPrimary else TextSecondary)
        }
    }
}
