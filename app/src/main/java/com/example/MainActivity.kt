package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.WaveCraftViewModel
import com.example.ui.screens.CircuitRegistrySheet
import com.example.ui.screens.ComponentPaletteSheet
import com.example.ui.screens.ComponentPropertySheet
import com.example.ui.screens.DrcReportSheet
import com.example.ui.screens.JsonExportSheet
import com.example.ui.screens.StatsAndSlidersSheet
import com.example.ui.screens.UnifiedLabScreen
import com.example.ui.theme.MatteBackground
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

    BackHandler(enabled = state.isManualEditMode) {
        viewModel.toggleManualEditMode()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MatteBackground)
    ) {
        UnifiedLabScreen(
            state = state,
            onOpenRegistry = { viewModel.setShowRegistrySheet(true) },
            onCycleFocusChannel = viewModel::cycleFocusedChannel,
            onSelectFocusChannel = viewModel::setFocusedChannel,
            onOpenStats = { viewModel.setShowStatsSheet(true) },
            onToggleSimulate = viewModel::toggleSimulation,
            onCursorChange = viewModel::updateCursorNormX,
            onPreviousPreset = viewModel::previousCircuit,
            onNextPreset = viewModel::nextCircuit,
            onCycleTimebase = viewModel::cycleTimebase,
            onCycleSplitMode = viewModel::cycleSplitLayoutMode,
            onFixWiringInSchematic = viewModel::openSchematicForFix,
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
            onOpenDrcSheet = { viewModel.setShowDrcSheet(true) }
        )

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
