package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CircuitJsonRegistry
import com.example.engine.DrcEngine
import com.example.engine.PinRef
import com.example.engine.SpiceEngine
import com.example.model.CircuitComponent
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.DrcReport
import com.example.model.ProbeChannel
import com.example.model.SimulationFrame
import com.example.model.WireSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class BuilderTool { SELECT_MOVE, WIRE, PROBE }

enum class SplitLayoutMode { BALANCED, WAVEFORM_FOCUS, SCHEMATIC_FOCUS }

data class WaveCraftUiState(
    val circuits: List<CircuitDefinition> = emptyList(),
    val selectedCircuitIndex: Int = 0,
    val splitLayoutMode: SplitLayoutMode = SplitLayoutMode.BALANCED,
    val isRunning: Boolean = true,
    val timePerDivSec: Double = 0.0001,
    val cursorNormX: Float = 0.50f,
    val focusedChannelIndex: Int = 1,
    val simulationFrame: SimulationFrame? = null,
    val drcReport: DrcReport = DrcReport(emptyList(), isPass = true, errorCount = 0, warningCount = 0),
    val isManualEditMode: Boolean = false,
    val builderTool: BuilderTool = BuilderTool.SELECT_MOVE,
    val pendingAddType: ComponentType? = null,
    val pendingWireStart: PinRef? = null,
    val selectedComponentId: String? = null,
    val activeProbeSlot: Int = 1,
    val showStatsSheet: Boolean = false,
    val showRegistrySheet: Boolean = false,
    val showDrcSheet: Boolean = false,
    val showComponentPalette: Boolean = false,
    val showJsonExportSheet: Boolean = false,
    val statusToast: String? = null
) {
    val activeCircuit: CircuitDefinition?
        get() = circuits.getOrNull(selectedCircuitIndex)
}

class WaveCraftViewModel(application: Application) : AndroidViewModel(application) {

    private val spiceEngine = SpiceEngine()
    private val solverMutex = Mutex()

    private val timebaseOptions = listOf(
        100e-9, 500e-9, 1e-6, 10e-6, 50e-6, 100e-6, 250e-6, 500e-6, 1e-3, 2e-3, 5e-3, 10e-3, 50e-3, 100e-3, 250e-3, 500e-3, 1.0, 2.0, 5.0
    )

    private val _uiState = MutableStateFlow(WaveCraftUiState())
    val uiState: StateFlow<WaveCraftUiState> = _uiState.asStateFlow()

    init {
        val loaded = CircuitJsonRegistry.loadBuiltInCircuits(application)
        val first = loaded.firstOrNull()
        val initialDrc = if (first != null) DrcEngine.analyze(first) else DrcReport(emptyList(), true, 0, 0)
        _uiState.value = WaveCraftUiState(
            circuits = loaded,
            selectedCircuitIndex = 0,
            isRunning = initialDrc.isPass,
            timePerDivSec = first?.defaultTimePerDivSec ?: 0.5,
            focusedChannelIndex = first?.probes?.firstOrNull()?.channelIndex ?: 1,
            drcReport = initialDrc
        )
        startSimulationLoop()
    }

    private fun startSimulationLoop() {
        viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                val state = _uiState.value
                val circuit = state.activeCircuit
                if (circuit != null) {
                    if (!state.drcReport.isPass) {
                        if (state.simulationFrame != null || state.isRunning) {
                            _uiState.update { it.copy(isRunning = false, simulationFrame = null) }
                        }
                    } else {
                        val frame = solverMutex.withLock {
                            spiceEngine.stepSimulation(
                                circuit = circuit,
                                timePerDivSec = state.timePerDivSec,
                                isRunning = state.isRunning,
                                advanceSamples = if (state.isRunning) 8 else 0
                            )
                        }
                        _uiState.update { it.copy(simulationFrame = frame) }
                    }
                }
                delay(16L) // ~60 FPS cadence
            }
        }
    }

    fun selectCircuit(index: Int) {
        val list = _uiState.value.circuits
        if (index !in list.indices) return
        val target = list[index]
        val drc = DrcEngine.analyze(target)
        viewModelScope.launch(Dispatchers.Default) {
            solverMutex.withLock { spiceEngine.reset() }
        }
        _uiState.update {
            it.copy(
                selectedCircuitIndex = index,
                isRunning = drc.isPass,
                timePerDivSec = target.defaultTimePerDivSec,
                focusedChannelIndex = target.probes.firstOrNull()?.channelIndex ?: 1,
                simulationFrame = null,
                drcReport = drc,
                pendingWireStart = null,
                pendingAddType = null,
                selectedComponentId = null,
                showRegistrySheet = false
            )
        }
    }

    fun nextCircuit() {
        val count = _uiState.value.circuits.size
        if (count == 0) return
        selectCircuit((_uiState.value.selectedCircuitIndex + 1) % count)
    }

    fun previousCircuit() {
        val count = _uiState.value.circuits.size
        if (count == 0) return
        val prev = (_uiState.value.selectedCircuitIndex - 1 + count) % count
        selectCircuit(prev)
    }

    fun cycleSplitLayoutMode() {
        _uiState.update {
            val next = when (it.splitLayoutMode) {
                SplitLayoutMode.BALANCED -> SplitLayoutMode.WAVEFORM_FOCUS
                SplitLayoutMode.WAVEFORM_FOCUS -> SplitLayoutMode.SCHEMATIC_FOCUS
                SplitLayoutMode.SCHEMATIC_FOCUS -> SplitLayoutMode.BALANCED
            }
            it.copy(splitLayoutMode = next)
        }
    }

    fun toggleSimulation() {
        val state = _uiState.value
        if (!state.isRunning && !state.drcReport.isPass) {
            _uiState.update {
                it.copy(
                    isRunning = false,
                    showDrcSheet = true,
                    statusToast = "Simulation blocked: fix DRC wiring errors first"
                )
            }
            return
        }
        _uiState.update { it.copy(isRunning = !it.isRunning) }
    }

    fun cycleTimebase() {
        val current = _uiState.value.timePerDivSec
        val idx = timebaseOptions.indexOfFirst { kotlin.math.abs(it - current) <= current * 0.05 }
        val next = if (idx >= 0) timebaseOptions[(idx + 1) % timebaseOptions.size] else 0.002
        viewModelScope.launch(Dispatchers.Default) {
            val circuit = _uiState.value.activeCircuit ?: return@launch
            val frame = solverMutex.withLock {
                spiceEngine.solveCleanWindow(circuit, next)
            }
            _uiState.update { it.copy(timePerDivSec = next, simulationFrame = frame) }
        }
    }

    fun updateCursorNormX(normX: Float) {
        _uiState.update { it.copy(cursorNormX = normX.coerceIn(0f, 1f)) }
    }

    fun cycleFocusedChannel() {
        val probes = _uiState.value.activeCircuit?.probes ?: return
        if (probes.isEmpty()) return
        val idx = probes.indexOfFirst { it.channelIndex == _uiState.value.focusedChannelIndex }
        val next = probes[(idx + 1) % probes.size].channelIndex
        _uiState.update { it.copy(focusedChannelIndex = next) }
    }

    fun setFocusedChannel(channelIndex: Int) {
        _uiState.update { it.copy(focusedChannelIndex = channelIndex, activeProbeSlot = channelIndex) }
    }

    fun updateComponentParam(compId: String, paramKey: String, newValue: Double) {
        updateActiveCircuit { circuit ->
            val syncAllSourcesFreq = paramKey == "frequency" &&
                (circuit.id == "rlc_sine_response" || circuit.id == "rlc_square_response")
            val syncZcdBias = (circuit.id == "zero_crossing_detector" || circuit.id == "zero_crossing_window_500hz") &&
                compId == "v_p" && paramKey == "voltage"
            val updatedComps = circuit.components.map { c ->
                val shouldUpdate = c.id == compId ||
                    (syncAllSourcesFreq && (c.type == ComponentType.VOLTAGE_AC || c.type == ComponentType.VOLTAGE_PULSE)) ||
                    (syncZcdBias && c.id == "v_n")
                if (shouldUpdate) {
                    val newParams = c.params.toMutableMap()
                    newParams[paramKey] = newValue
                    c.copy(params = newParams)
                } else c
            }
            circuit.copy(components = updatedComps)
        }
    }

    fun toggleManualEditMode() {
        _uiState.update {
            it.copy(
                isManualEditMode = !it.isManualEditMode,
                pendingWireStart = null,
                pendingAddType = null,
                builderTool = BuilderTool.SELECT_MOVE
            )
        }
    }

    fun openSchematicForFix() {
        _uiState.update {
            it.copy(
                splitLayoutMode = if (it.splitLayoutMode == SplitLayoutMode.WAVEFORM_FOCUS) SplitLayoutMode.BALANCED else it.splitLayoutMode,
                isManualEditMode = true,
                builderTool = BuilderTool.WIRE,
                pendingWireStart = null,
                pendingAddType = null,
                statusToast = "Connect open pins or add GND to pass DRC"
            )
        }
    }

    fun setBuilderTool(tool: BuilderTool) {
        _uiState.update {
            it.copy(
                builderTool = tool,
                pendingWireStart = null,
                pendingAddType = if (tool != BuilderTool.SELECT_MOVE) null else it.pendingAddType
            )
        }
    }

    fun startPlacingComponent(type: ComponentType) {
        _uiState.update {
            it.copy(
                isManualEditMode = true,
                pendingAddType = type,
                pendingWireStart = null,
                showComponentPalette = false,
                statusToast = "Tap schematic grid to place ${type.displayName}"
            )
        }
    }

    fun placeComponentAt(gridX: Int, gridY: Int) {
        val type = _uiState.value.pendingAddType ?: return
        updateActiveCircuit { circuit ->
            val count = circuit.components.count { it.type == type } + 1
            val newId = "${type.shortCode.lowercase()}_${System.currentTimeMillis() % 100000}"
            val defaultParams = defaultParamsFor(type)
            val label = defaultLabelFor(type, count)
            val comp = CircuitComponent(
                id = newId,
                type = type,
                label = label,
                gridX = gridX,
                gridY = gridY,
                rotation = 0,
                params = defaultParams
            )
            circuit.copy(components = circuit.components + comp)
        }
        _uiState.update {
            it.copy(
                pendingAddType = null,
                statusToast = null
            )
        }
    }

    fun selectComponent(compId: String?) {
        _uiState.update { it.copy(selectedComponentId = compId) }
    }

    fun moveSelectedComponent(dx: Int, dy: Int) {
        val selId = _uiState.value.selectedComponentId ?: return
        updateActiveCircuit { circuit ->
            circuit.copy(
                components = circuit.components.map { c ->
                    if (c.id == selId) {
                        c.copy(
                            gridX = (c.gridX + dx).coerceIn(0, 22),
                            gridY = (c.gridY + dy).coerceIn(0, 15)
                        )
                    } else c
                }
            )
        }
    }

    fun rotateSelectedComponent() {
        val selId = _uiState.value.selectedComponentId ?: return
        updateActiveCircuit { circuit ->
            circuit.copy(
                components = circuit.components.map { c ->
                    if (c.id == selId) c.copy(rotation = (c.rotation + 90) % 360) else c
                }
            )
        }
    }

    fun deleteSelectedComponent() {
        val selId = _uiState.value.selectedComponentId ?: return
        updateActiveCircuit { circuit ->
            circuit.copy(
                components = circuit.components.filterNot { it.id == selId },
                wires = circuit.wires.filterNot { it.fromCompId == selId || it.toCompId == selId },
                probes = circuit.probes.filterNot { it.targetCompId == selId }
            )
        }
        _uiState.update { it.copy(selectedComponentId = null) }
    }

    fun unwireSelectedComponent() {
        val selId = _uiState.value.selectedComponentId ?: return
        updateActiveCircuit { circuit ->
            circuit.copy(
                wires = circuit.wires.filterNot { it.fromCompId == selId || it.toCompId == selId }
            )
        }
        _uiState.update { it.copy(statusToast = "Cleared wires on selected component") }
    }

    fun onPinTapped(compId: String, pinName: String) {
        val state = _uiState.value
        when {
            state.builderTool == BuilderTool.PROBE -> {
                attachProbeToPin(state.activeProbeSlot, compId, pinName)
            }
            state.builderTool == BuilderTool.WIRE -> {
                val start = state.pendingWireStart
                if (start == null) {
                    _uiState.update {
                        it.copy(
                            pendingWireStart = PinRef(compId, pinName),
                            statusToast = "Tap destination pin to complete wire"
                        )
                    }
                } else if (start.compId == compId && start.pinName == pinName) {
                    _uiState.update { it.copy(pendingWireStart = null, statusToast = null) }
                } else {
                    addWire(start.compId, start.pinName, compId, pinName)
                    _uiState.update { it.copy(pendingWireStart = null, statusToast = null) }
                }
            }
            else -> {
                // Quick probe attach if in inspect mode and not editing
                if (!state.isManualEditMode) {
                    attachProbeToPin(state.activeProbeSlot, compId, pinName)
                } else {
                    _uiState.update { it.copy(selectedComponentId = compId) }
                }
            }
        }
    }

    private fun addWire(fromCompId: String, fromPin: String, toCompId: String, toPin: String) {
        updateActiveCircuit { circuit ->
            val exists = circuit.wires.any {
                (it.fromCompId == fromCompId && it.fromPin == fromPin && it.toCompId == toCompId && it.toPin == toPin) ||
                    (it.fromCompId == toCompId && it.fromPin == toPin && it.toCompId == fromCompId && it.toPin == fromPin)
            }
            if (exists) circuit
            else circuit.copy(
                wires = circuit.wires + WireSegment(
                    id = "w_${System.currentTimeMillis() % 100000}",
                    fromCompId = fromCompId,
                    fromPin = fromPin,
                    toCompId = toCompId,
                    toPin = toPin
                )
            )
        }
    }

    fun attachProbeToPin(channelIndex: Int, compId: String, pinName: String) {
        updateActiveCircuit { circuit ->
            val compLabel = circuit.components.find { it.id == compId }?.label ?: compId
            val probeName = "CH$channelIndex: $compLabel.$pinName"
            val updated = circuit.probes.filterNot { it.channelIndex == channelIndex } +
                ProbeChannel(
                    channelIndex = channelIndex,
                    name = probeName,
                    targetCompId = compId,
                    targetPin = pinName,
                    isDigitalLane = circuit.isDigitalTimeline
                )
            circuit.copy(probes = updated.sortedBy { it.channelIndex })
        }
        _uiState.update {
            it.copy(
                focusedChannelIndex = channelIndex,
                statusToast = "Attached CH$channelIndex to $pinName"
            )
        }
    }

    fun createNewCustomCircuit() {
        val custom = CircuitJsonRegistry.createNewBlankCustomCircuit()
        val drc = DrcEngine.analyze(custom)
        viewModelScope.launch(Dispatchers.Default) {
            solverMutex.withLock { spiceEngine.reset() }
        }
        _uiState.update {
            val updatedList = it.circuits + custom
            it.copy(
                circuits = updatedList,
                selectedCircuitIndex = updatedList.lastIndex,
                timePerDivSec = custom.defaultTimePerDivSec,
                focusedChannelIndex = 1,
                drcReport = drc,
                isManualEditMode = true,
                showRegistrySheet = false
            )
        }
    }

    fun setShowStatsSheet(show: Boolean) = _uiState.update { it.copy(showStatsSheet = show) }
    fun setShowRegistrySheet(show: Boolean) = _uiState.update { it.copy(showRegistrySheet = show) }
    fun setShowDrcSheet(show: Boolean) = _uiState.update { it.copy(showDrcSheet = show) }
    fun setShowComponentPalette(show: Boolean) = _uiState.update { it.copy(showComponentPalette = show) }
    fun setShowJsonExportSheet(show: Boolean) = _uiState.update { it.copy(showJsonExportSheet = show) }
    fun clearToast() = _uiState.update { it.copy(statusToast = null) }

    private fun updateActiveCircuit(transform: (CircuitDefinition) -> CircuitDefinition) {
        val state = _uiState.value
        val curr = state.activeCircuit ?: return
        val updated = transform(curr)
        val newList = state.circuits.toMutableList()
        newList[state.selectedCircuitIndex] = updated
        val drc = DrcEngine.analyze(updated)
        val canRun = drc.isPass && state.isRunning
        _uiState.update {
            it.copy(
                circuits = newList,
                drcReport = drc,
                isRunning = canRun,
                simulationFrame = if (drc.isPass) it.simulationFrame else null
            )
        }

        if (drc.isPass && !canRun) {
            viewModelScope.launch(Dispatchers.Default) {
                val frame = solverMutex.withLock {
                    spiceEngine.solveCleanWindow(updated, state.timePerDivSec)
                }
                _uiState.update { it.copy(simulationFrame = frame) }
            }
        }
    }

    private fun defaultParamsFor(type: ComponentType): Map<String, Double> = when (type) {
        ComponentType.RESISTOR -> mapOf("resistance" to 1000.0)
        ComponentType.CAPACITOR -> mapOf("capacitance" to 100e-9)
        ComponentType.INDUCTOR -> mapOf("inductance" to 1e-3)
        ComponentType.VOLTAGE_DC -> mapOf("voltage" to 5.0)
        ComponentType.VOLTAGE_AC -> mapOf("amplitude" to 2.5, "frequency" to 2.0)
        ComponentType.VOLTAGE_PULSE -> mapOf("frequency" to 2.0, "dutyCycle" to 0.5, "vLow" to 0.0, "vHigh" to 4.0)
        ComponentType.OPAMP -> mapOf("railPos" to 5.0, "railNeg" to -5.0, "gain" to 40000.0)
        ComponentType.GILBERT_CELL -> mapOf("modIndex" to 0.85, "gain" to 1.0, "loAmp" to 1.0)
        ComponentType.DFF -> mapOf("vHigh" to 4.0, "vLow" to 0.0)
        ComponentType.ADC_4BIT -> mapOf("vRef" to 10.0, "vLogicHigh" to 5.0)
        ComponentType.DAC_4BIT -> mapOf("vRef" to 10.0)
        ComponentType.SEVEN_SEG_DECODER -> mapOf("vLogicHigh" to 5.0)
        ComponentType.SPDT_RELAY -> mapOf("vPullIn" to 2.0, "rOn" to 30.0, "rCoil" to 100.0)
        ComponentType.TRANSFORMER -> mapOf("ratio" to 1.0, "rWind" to 5.0)
        ComponentType.SWITCH_SPST -> mapOf("closed" to 0.0)
        else -> emptyMap()
    }

    private fun defaultLabelFor(type: ComponentType, index: Int): String = when (type) {
        ComponentType.RESISTOR -> "1kΩ"
        ComponentType.CAPACITOR -> "100nF"
        ComponentType.INDUCTOR -> "1mH"
        ComponentType.VOLTAGE_DC -> "5V"
        ComponentType.VOLTAGE_AC -> "AC$index"
        ComponentType.VOLTAGE_PULSE -> "CLK$index"
        ComponentType.VOLTMETER -> "VM$index"
        ComponentType.ADC_4BIT -> "ADC$index"
        ComponentType.DAC_4BIT -> "DAC$index"
        ComponentType.SEVEN_SEG_DECODER -> "DEC$index"
        ComponentType.SEVEN_SEG_DISPLAY -> "7SEG$index"
        ComponentType.SPDT_RELAY -> "K$index"
        ComponentType.TRANSFORMER -> "1:1"
        ComponentType.SWITCH_SPST -> "SW$index"
        else -> "${type.defaultPrefix}$index"
    }
}
