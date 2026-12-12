package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.BuilderTool
import com.example.ui.SplitLayoutMode
import com.example.ui.WaveCraftUiState
import com.example.ui.components.OscilloscopeCanvas
import com.example.ui.components.SchematicCanvas
import com.example.ui.theme.CoralEnd
import com.example.ui.theme.CoralStart
import com.example.ui.theme.DrcErrorRed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.SchematicBgBottom
import com.example.ui.theme.SchematicBgMid
import com.example.ui.theme.SchematicBgTop
import com.example.ui.theme.TextPrimary

@Composable
fun UnifiedLabScreen(
    state: WaveCraftUiState,
    onOpenRegistry: () -> Unit,
    onCycleFocusChannel: () -> Unit,
    onSelectFocusChannel: (Int) -> Unit,
    onOpenStats: () -> Unit,
    onToggleSimulate: () -> Unit,
    onCursorChange: (Float) -> Unit,
    onPreviousPreset: () -> Unit,
    onNextPreset: () -> Unit,
    onCycleTimebase: () -> Unit,
    onCycleSplitMode: () -> Unit,
    onFixWiringInSchematic: () -> Unit,
    onToggleManualEdit: () -> Unit,
    onSetBuilderTool: (BuilderTool) -> Unit,
    onOpenComponentPalette: () -> Unit,
    onTapGridCell: (Int, Int) -> Unit,
    onTapComponent: (String) -> Unit,
    onTapPin: (String, String) -> Unit,
    onRotateSelected: () -> Unit,
    onUnwireSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onOpenDrcSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val circuit = state.activeCircuit ?: return
    val drc = state.drcReport
    val isBlocked = !drc.isPass
    val frame = if (drc.isPass) state.simulationFrame else null
    val focusedProbe = circuit.probes.find { it.channelIndex == state.focusedChannelIndex }
        ?: circuit.probes.firstOrNull()
    val focusedMetrics = focusedProbe?.let { frame?.metrics?.get(it.channelIndex) }

    val targetScopeWeight = when (state.splitLayoutMode) {
        SplitLayoutMode.BALANCED -> 0.42f
        SplitLayoutMode.WAVEFORM_FOCUS -> 0.62f
        SplitLayoutMode.SCHEMATIC_FOCUS -> 0.26f
    }
    val scopeWeight by animateFloatAsState(
        targetValue = targetScopeWeight,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "ScopeWeight"
    )
    val schematicWeight = (1f - scopeWeight).coerceAtLeast(0.24f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MatteBackground)
    ) {
        // 1. Compact Header Bar
        LabHeaderBar(
            circuit = circuit,
            focusedProbe = focusedProbe,
            focusedMetrics = focusedMetrics,
            isRunning = state.isRunning,
            isBlocked = isBlocked,
            onOpenRegistry = onOpenRegistry,
            onCycleFocusChannel = onCycleFocusChannel,
            onToggleSimulate = onToggleSimulate
        )

        // 2. TOP PANE: Live Oscilloscope Waveform
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(scopeWeight)
                .background(MatteBackground)
        ) {
            OscilloscopeCanvas(
                frame = frame,
                probes = circuit.probes,
                focusedChannelIndex = state.focusedChannelIndex,
                isDigitalTimeline = circuit.isDigitalTimeline,
                isStackedLanes = circuit.isStackedLanes,
                cursorNormX = state.cursorNormX,
                onCursorChange = onCursorChange,
                modifier = Modifier.fillMaxSize()
            )

            if (isBlocked) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                        .background(MatteBackground.copy(alpha = 0.92f), RoundedCornerShape(14.dp))
                        .border(1.dp, DrcErrorRed.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = "Simulation blocked due to wiring errors",
                            tint = DrcErrorRed,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Simulation Blocked (Invalid Wiring)",
                            fontFamily = PlusJakartaSansFamily,
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        val topErr = drc.issues.firstOrNull()?.title ?: "Check electrical connections"
                        Text(
                            text = "$topErr (${drc.errorCount} error)",
                            color = DrcErrorRed,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Brush.horizontalGradient(listOf(CoralStart, CoralEnd)))
                                .testTag("fix_wiring_button")
                                .clickable(onClick = onFixWiringInSchematic)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Fix Wiring Below",
                                fontFamily = PlusJakartaSansFamily,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 3. MIDDLE DIVIDER: Live Telemetry Readouts + Channel Selectors + Timebase & Split Toggle
        TelemetryReadoutStrip(
            probes = circuit.probes,
            focusedProbe = focusedProbe,
            focusedMetrics = focusedMetrics,
            isBlocked = isBlocked,
            timePerDivSec = state.timePerDivSec,
            splitLayoutMode = state.splitLayoutMode,
            onSelectChannel = onSelectFocusChannel,
            onCycleTimebase = onCycleTimebase,
            onCycleSplitMode = onCycleSplitMode
        )

        // 4. BOTTOM PANE: Interactive Vector Schematic
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(schematicWeight)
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
            SchematicPaneHeader(
                schematicSubtitle = circuit.schematicSubtitle,
                drc = drc,
                isManualEditMode = state.isManualEditMode,
                onToggleManualEdit = onToggleManualEdit,
                onOpenDrcSheet = onOpenDrcSheet
            )

            AnimatedVisibility(visible = state.isManualEditMode) {
                CompactManualBuilderToolbar(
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

            SchematicCanvas(
                circuit = circuit,
                isManualEditMode = state.isManualEditMode,
                selectedComponentId = state.selectedComponentId,
                pendingWireStart = state.pendingWireStart,
                isPlacingComponent = state.pendingAddType != null,
                onTapGridCell = onTapGridCell,
                onTapComponent = onTapComponent,
                onTapPin = onTapPin,
                sevenSegMasks = frame?.sevenSegMasks ?: emptyMap(),
                simulationFrame = frame,
                isRunning = state.isRunning,
                isDrcPass = drc.isPass,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // 5. Bottom Navigation / Preset Bar
        UnifiedBottomBar(
            circuitIndex = state.selectedCircuitIndex,
            totalCircuits = state.circuits.size,
            onPreviousPreset = onPreviousPreset,
            onNextPreset = onNextPreset,
            onOpenRegistry = onOpenRegistry,
            onOpenStats = onOpenStats
        )
    }
}
