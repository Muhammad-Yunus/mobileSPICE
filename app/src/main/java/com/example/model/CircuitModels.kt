package com.example.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.ProbeCoralRed
import com.example.ui.theme.ProbeMutedViolet
import com.example.ui.theme.ProbeSageGreen
import com.example.ui.theme.ProbeWarmAmber

enum class ComponentType(
    val displayName: String,
    val shortCode: String,
    val defaultPrefix: String,
    val pins: List<String>
) {
    GROUND("Ground (GND)", "GND", "GND", listOf("gnd")),
    RESISTOR("Resistor", "R", "R", listOf("p1", "p2")),
    CAPACITOR("Capacitor", "C", "C", listOf("p1", "p2")),
    INDUCTOR("Inductor", "L", "L", listOf("p1", "p2")),
    VOLTAGE_DC("DC Source", "VDC", "V", listOf("pos", "neg")),
    VOLTAGE_AC("AC Sine Source", "VAC", "V", listOf("pos", "neg")),
    VOLTAGE_PULSE("Clock / Pulse", "CLK", "V", listOf("pos", "neg")),
    DIODE("Diode (1N4148)", "D", "D", listOf("anode", "cathode")),
    LED("LED", "LED", "D", listOf("anode", "cathode")),
    NPN_BJT("NPN Transistor", "NPN", "Q", listOf("collector", "base", "emitter")),
    NMOS("NMOS FET", "NMOS", "M", listOf("drain", "gate", "source")),
    OPAMP("Op-Amp", "OPA", "U", listOf("nonInv", "inv", "out")),
    TIMER_555("555 Timer IC", "555", "U", listOf("vcc", "rst", "dis", "thr", "trig", "out", "gnd")),
    GILBERT_CELL("Gilbert Cell", "MX", "U", listOf("rf", "lo", "vcc", "gnd", "out")),
    DFF("D Flip-Flop", "DFF", "U", listOf("d", "clk", "q", "qbar")),
    LOGIC_AND("AND Gate", "AND", "U", listOf("a", "b", "out")),
    LOGIC_OR("OR Gate", "OR", "U", listOf("a", "b", "out")),
    LOGIC_NOT("NOT Inverter", "INV", "U", listOf("a", "out")),
    LOGIC_XOR("XOR Gate", "XOR", "U", listOf("a", "b", "out"))
}

enum class CircuitCategory(val title: String, val badge: String) {
    TIMERS_OSCILLATORS("Timers & Oscillators", "TIMERS"),
    RF_MODULATION("RF & Modulation", "RF"),
    ANALOG_OPAMP("Analog & Op-Amp", "ANALOG"),
    PASSIVE_RLC("Passive, RLC & Power", "RLC"),
    DIGITAL_SEQUENTIAL("Digital & Sequential", "DIGITAL"),
    CUSTOM("Custom Circuits", "CUSTOM")
}

enum class ProbeMode { VOLTAGE, CURRENT }

data class GridPoint(val x: Int, val y: Int)

data class CircuitComponent(
    val id: String,
    val type: ComponentType,
    val label: String,
    val gridX: Int,
    val gridY: Int,
    val rotation: Int = 0, // 0, 90, 180, 270 degrees
    val params: Map<String, Double> = emptyMap()
) {
    fun getPinGridPositions(): Map<String, GridPoint> {
        val raw: Map<String, Pair<Int, Int>> = when (type) {
            ComponentType.GROUND -> mapOf("gnd" to (0 to 0))
            ComponentType.RESISTOR,
            ComponentType.CAPACITOR,
            ComponentType.INDUCTOR,
            ComponentType.DIODE,
            ComponentType.LED -> mapOf(
                type.pins[0] to (-2 to 0),
                type.pins[1] to (2 to 0)
            )
            ComponentType.VOLTAGE_DC,
            ComponentType.VOLTAGE_AC,
            ComponentType.VOLTAGE_PULSE -> mapOf(
                "pos" to (0 to -2),
                "neg" to (0 to 2)
            )
            ComponentType.NPN_BJT,
            ComponentType.NMOS -> mapOf(
                type.pins[0] to (1 to -2),
                type.pins[1] to (-2 to 0),
                type.pins[2] to (1 to 2)
            )
            ComponentType.OPAMP -> mapOf(
                "nonInv" to (-2 to -1),
                "inv" to (-2 to 1),
                "out" to (2 to 0)
            )
            ComponentType.TIMER_555 -> mapOf(
                "vcc" to (0 to -3),
                "rst" to (3 to -2),
                "dis" to (-3 to -1),
                "thr" to (-3 to 0),
                "trig" to (-3 to 1),
                "out" to (3 to 0),
                "gnd" to (0 to 3)
            )
            ComponentType.GILBERT_CELL -> mapOf(
                "rf" to (-2 to -1),
                "lo" to (-2 to 1),
                "vcc" to (0 to -2),
                "gnd" to (0 to 2),
                "out" to (2 to 0)
            )
            ComponentType.DFF -> mapOf(
                "d" to (-2 to -1),
                "clk" to (-2 to 1),
                "q" to (2 to -1),
                "qbar" to (2 to 1)
            )
            ComponentType.LOGIC_AND,
            ComponentType.LOGIC_OR,
            ComponentType.LOGIC_XOR -> mapOf(
                "a" to (-2 to -1),
                "b" to (-2 to 1),
                "out" to (2 to 0)
            )
            ComponentType.LOGIC_NOT -> mapOf(
                "a" to (-2 to 0),
                "out" to (2 to 0)
            )
        }
        return raw.mapValues { (_, offset) ->
            val (dx, dy) = rotateOffset(offset.first, offset.second, rotation)
            GridPoint(gridX + dx, gridY + dy)
        }
    }

    private fun rotateOffset(dx: Int, dy: Int, rot: Int): Pair<Int, Int> {
        return when (((rot % 360) + 360) % 360) {
            90 -> -dy to dx
            180 -> -dx to -dy
            270 -> dy to -dx
            else -> dx to dy
        }
    }
}

data class WireSegment(
    val id: String,
    val fromCompId: String,
    val fromPin: String,
    val toCompId: String,
    val toPin: String,
    val waypoints: List<GridPoint> = emptyList()
)

data class ProbeChannel(
    val channelIndex: Int, // 1..4
    val name: String,
    val targetCompId: String,
    val targetPin: String,
    val isDigitalLane: Boolean = false,
    val mode: ProbeMode = ProbeMode.VOLTAGE
) {
    val color: Color
        get() = when (channelIndex) {
            1 -> ProbeSageGreen
            2 -> ProbeCoralRed
            3 -> ProbeWarmAmber
            else -> ProbeMutedViolet
        }
}

data class SliderSpec(
    val id: String,
    val compId: String,
    val paramKey: String,
    val label: String,
    val unit: String,
    val min: Double,
    val max: Double,
    val isLogarithmic: Boolean = false
)

data class CircuitDefinition(
    val id: String,
    val name: String,
    val subtitle: String,
    val schematicSubtitle: String,
    val category: CircuitCategory,
    val heroMetricTitle: String,
    val heroSubLabel: String,
    val badgeTop: String,
    val badgeBottom: String,
    val defaultTimePerDivSec: Double,
    val isDigitalTimeline: Boolean = false,
    val components: List<CircuitComponent>,
    val wires: List<WireSegment>,
    val probes: List<ProbeChannel>,
    val sliders: List<SliderSpec> = emptyList()
)

enum class DrcSeverity { ERROR, WARNING, INFO }

data class DrcIssue(
    val id: String,
    val severity: DrcSeverity,
    val title: String,
    val detail: String,
    val compId: String? = null
)

data class DrcReport(
    val issues: List<DrcIssue>,
    val isPass: Boolean,
    val errorCount: Int,
    val warningCount: Int
)

data class ProbeMetrics(
    val channelIndex: Int,
    val name: String,
    val currentV: Double,
    val rmsV: Double,
    val maxV: Double,
    val minV: Double,
    val peakToPeakV: Double,
    val frequencyHz: Double,
    val dutyCyclePercent: Double,
    val pulseWidthSec: Double,
    val mode: ProbeMode = ProbeMode.VOLTAGE
)

data class SimulationFrame(
    val timeSamples: DoubleArray,
    val channelSamples: Map<Int, DoubleArray>,
    val metrics: Map<Int, ProbeMetrics>,
    val timePerDivSec: Double,
    val totalSimTimeSec: Double,
    val solverIterationsAvg: Double
)
