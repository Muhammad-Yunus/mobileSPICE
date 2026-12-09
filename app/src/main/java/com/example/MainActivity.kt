package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppScreen
import com.example.ui.WaveCraftViewModel
import com.example.ui.screens.CircuitRegistrySheet
import com.example.ui.screens.ComponentPaletteSheet
import com.example.ui.screens.ComponentPropertySheet
import com.example.ui.screens.DrcReportSheet
import com.example.ui.screens.JsonExportSheet
import com.example.ui.screens.SchematicScreen
import com.example.ui.screens.ScopeScreen
import com.example.ui.screens.StatsAndSlidersSheet
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.MatteBorderSubtle
import com.example.ui.theme.WaveCraftTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            WaveCraftTheme {
                WaveCraftApp()
            }
        }
    }
}

@Composable
fun WaveCraftApp(
    viewModel: WaveCraftViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activeCircuit = state.activeCircuit
    var showSelectedCompSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = state.activeScreen == AppScreen.SCHEMATIC) {
        viewModel.switchScreen(AppScreen.SCOPE)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MatteBackground)
    ) {
        val isExpandedTablet = maxWidth >= 840.dp

        if (isExpandedTablet) {
            // Canonical Dual-Pane Tablet/Foldable View matching the dual-screen layout
            Row(modifier = Modifier.fillMaxSize()) {
                ScopeScreen(
                    state = state,
                    onOpenRegistry = { viewModel.setShowRegistrySheet(true) },
                    onCycleFocusChannel = viewModel::cycleFocusedChannel,
                    onOpenStats = { viewModel.setShowStatsSheet(true) },
                    onToggleSimulate = viewModel::toggleSimulation,
                    onCursorChange = viewModel::updateCursorNormX,
                    onPreviousPreset = viewModel::previousCircuit,
                    onNextPreset = viewModel::nextCircuit,
                    onCycleTimebase = viewModel::cycleTimebase,
                    onSwitchToSchematic = { viewModel.toggleManualEditMode() },
                    onFixWiringInSchematic = viewModel::openSchematicForFix,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MatteBorderSubtle)
                )
                SchematicScreen(
                    state = state,
                    onSwitchToScope = { viewModel.switchScreen(AppScreen.SCOPE) },
                    onToggleManualEdit = viewModel::toggleManualEditMode,
                    onSetBuilderTool = viewModel::setBuilderTool,
                    onOpenComponentPalette = { viewModel.setShowComponentPalette(true) },
                    onTapGridCell = viewModel::placeComponentAt,
                    onTapComponent = { compId ->
                        if (state.isManualEditMode) {
                            if (state.selectedComponentId == compId) {
                                showSelectedCompSheet = true
                            } else {
                                viewModel.selectComponent(compId)
                            }
                        } else {
                            viewModel.selectComponent(compId)
                            showSelectedCompSheet = true
                        }
                    },
                    onTapPin = viewModel::onPinTapped,
                    onRotateSelected = viewModel::rotateSelectedComponent,
                    onUnwireSelected = viewModel::unwireSelectedComponent,
                    onDeleteSelected = viewModel::deleteSelectedComponent,
                    onSelectProbeSlot = viewModel::setFocusedChannel,
                    onOpenDrcSheet = { viewModel.setShowDrcSheet(true) },
                    onOpenStatsSheet = { viewModel.setShowStatsSheet(true) },
                    onOpenRegistrySheet = { viewModel.setShowRegistrySheet(true) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        } else {
            // Handheld Dual-View Screen Switcher
            AnimatedContent(
                targetState = state.activeScreen,
                transitionSpec = {
                    fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                },
                label = "ScreenTransition"
            ) { screen ->
                when (screen) {
                    AppScreen.SCOPE -> ScopeScreen(
                        state = state,
                        onOpenRegistry = { viewModel.setShowRegistrySheet(true) },
                        onCycleFocusChannel = viewModel::cycleFocusedChannel,
                        onOpenStats = { viewModel.setShowStatsSheet(true) },
                        onToggleSimulate = viewModel::toggleSimulation,
                        onCursorChange = viewModel::updateCursorNormX,
                        onPreviousPreset = viewModel::previousCircuit,
                        onNextPreset = viewModel::nextCircuit,
                        onCycleTimebase = viewModel::cycleTimebase,
                        onSwitchToSchematic = { viewModel.switchScreen(AppScreen.SCHEMATIC) },
                        onFixWiringInSchematic = viewModel::openSchematicForFix
                    )

                    AppScreen.SCHEMATIC -> SchematicScreen(
                        state = state,
                        onSwitchToScope = { viewModel.switchScreen(AppScreen.SCOPE) },
                        onToggleManualEdit = viewModel::toggleManualEditMode,
                        onSetBuilderTool = viewModel::setBuilderTool,
                        onOpenComponentPalette = { viewModel.setShowComponentPalette(true) },
                        onTapGridCell = viewModel::placeComponentAt,
                        onTapComponent = { compId ->
                            if (state.isManualEditMode) {
                                if (state.selectedComponentId == compId) {
                                    showSelectedCompSheet = true
                                } else {
                                    viewModel.selectComponent(compId)
                                }
                            } else {
                                viewModel.selectComponent(compId)
                                showSelectedCompSheet = true
                            }
                        },
                        onTapPin = viewModel::onPinTapped,
                        onRotateSelected = viewModel::rotateSelectedComponent,
                        onUnwireSelected = viewModel::unwireSelectedComponent,
                        onDeleteSelected = viewModel::deleteSelectedComponent,
                        onSelectProbeSlot = viewModel::setFocusedChannel,
                        onOpenDrcSheet = { viewModel.setShowDrcSheet(true) },
                        onOpenStatsSheet = { viewModel.setShowStatsSheet(true) },
                        onOpenRegistrySheet = { viewModel.setShowRegistrySheet(true) }
                    )
                }
            }
        }

        // Bottom Sheets
        if (state.showStatsSheet && activeCircuit != null) {
            StatsAndSlidersSheet(
                circuit = activeCircuit,
                frame = state.simulationFrame,
                onUpdateParam = viewModel::updateComponentParam,
                onDismiss = { viewModel.setShowStatsSheet(false) }
            )
        }

        if (state.showRegistrySheet) {
            CircuitRegistrySheet(
                circuits = state.circuits,
                selectedIndex = state.selectedCircuitIndex,
                onSelectCircuit = viewModel::selectCircuit,
                onCreateCustomCircuit = viewModel::createNewCustomCircuit,
                onOpenJsonExport = {
                    viewModel.setShowRegistrySheet(false)
                    viewModel.setShowJsonExportSheet(true)
                },
                onDismiss = { viewModel.setShowRegistrySheet(false) }
            )
        }

        if (state.showDrcSheet) {
            DrcReportSheet(
                report = state.drcReport,
                onDismiss = { viewModel.setShowDrcSheet(false) }
            )
        }

        if (state.showComponentPalette) {
            ComponentPaletteSheet(
                onPickType = viewModel::startPlacingComponent,
                onDismiss = { viewModel.setShowComponentPalette(false) }
            )
        }

        if (state.showJsonExportSheet && activeCircuit != null) {
            JsonExportSheet(
                circuit = activeCircuit,
                onDismiss = { viewModel.setShowJsonExportSheet(false) }
            )
        }

        val selectedComp = activeCircuit?.components?.find { it.id == state.selectedComponentId }
        if (showSelectedCompSheet && selectedComp != null) {
            ComponentPropertySheet(
                component = selectedComp,
                onUpdateParam = viewModel::updateComponentParam,
                onDismiss = { showSelectedCompSheet = false }
            )
        }
    }
}
