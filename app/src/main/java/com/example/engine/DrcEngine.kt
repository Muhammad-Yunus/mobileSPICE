package com.example.engine

import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.DrcIssue
import com.example.model.DrcReport
import com.example.model.DrcSeverity
import java.util.ArrayDeque

/**
 * Strict Electrical Design Rule Check (DRC) engine.
 * Blocks simulation whenever electrical connectivity is invalid (missing GND, floating pins,
 * isolated subcircuits, short circuits, unpowered ICs, or missing probes).
 */
object DrcEngine {

    fun analyze(circuit: CircuitDefinition): DrcReport {
        val issues = mutableListOf<DrcIssue>()
        val netlist = NetlistBuilder.build(circuit)

        // 1. Ground reference check (ERROR)
        if (!netlist.groundNodeExists) {
            issues.add(
                DrcIssue(
                    id = "drc_no_gnd",
                    severity = DrcSeverity.ERROR,
                    title = "Missing Ground Reference (GND)",
                    detail = "Add a GND symbol and connect your return path to establish a 0V SPICE reference."
                )
            )
        }

        // 2. Floating / Open-Circuit Pins check (ERROR — open terminals break KCL/circuit continuity)
        val optionalPins = mapOf(
            ComponentType.TIMER_555 to setOf("ctrl"),
            ComponentType.DFF to setOf("qbar"),
            ComponentType.SPDT_RELAY to setOf("nc", "no")
        )
        val icOutputPins = mapOf(
            ComponentType.DFF to setOf("q", "qbar"),
            ComponentType.LOGIC_AND to setOf("out"),
            ComponentType.LOGIC_OR to setOf("out"),
            ComponentType.LOGIC_XOR to setOf("out"),
            ComponentType.LOGIC_NOT to setOf("out"),
            ComponentType.OPAMP to setOf("out"),
            ComponentType.TIMER_555 to setOf("out", "dis"),
            ComponentType.GILBERT_CELL to setOf("out"),
            ComponentType.ADC_4BIT to setOf("a", "b", "c", "d"),
            ComponentType.DAC_4BIT to setOf("out"),
            ComponentType.SEVEN_SEG_DECODER to setOf("sa", "sb", "sc", "sd", "se", "sf", "sg")
        )
        val probedPins = circuit.probes.map { PinRef(it.targetCompId, it.targetPin) }.toSet()

        for (comp in circuit.components) {
            if (comp.type == ComponentType.GROUND) continue
            val opt = optionalPins[comp.type] ?: emptySet()
            val outSet = icOutputPins[comp.type] ?: emptySet()
            for (pin in comp.type.pins) {
                if (pin in opt) continue
                val ref = PinRef(comp.id, pin)
                val isWired = netlist.connectedPins.contains(ref)
                // An active IC/digital output driving an oscilloscope probe is validly terminated (10 MOhm scope)
                val isProbedOutput = pin in outSet && ref in probedPins
                if (!isWired && !isProbedOutput) {
                    issues.add(
                        DrcIssue(
                            id = "drc_float_${comp.id}_$pin",
                            severity = DrcSeverity.ERROR,
                            title = "Open Circuit: ${comp.label}.$pin",
                            detail = "${comp.type.displayName} (${comp.label}) terminal '$pin' is floating / unwired.",
                            compId = comp.id
                        )
                    )
                }
            }
            if (comp.type == ComponentType.SPDT_RELAY) {
                val noWired = netlist.connectedPins.contains(PinRef(comp.id, "no"))
                val ncWired = netlist.connectedPins.contains(PinRef(comp.id, "nc"))
                if (!noWired && !ncWired) {
                    issues.add(
                        DrcIssue(
                            id = "drc_float_${comp.id}_throw",
                            severity = DrcSeverity.ERROR,
                            title = "Open Circuit: ${comp.label} Contacts",
                            detail = "Relay ${comp.label} must connect at least one switched contact ('no' or 'nc').",
                            compId = comp.id
                        )
                    )
                }
            }
        }

        // 3. Voltage Source Short-Circuit check (ERROR)
        for (comp in circuit.components) {
            if (comp.type == ComponentType.VOLTAGE_DC ||
                comp.type == ComponentType.VOLTAGE_AC ||
                comp.type == ComponentType.VOLTAGE_PULSE
            ) {
                val nPos = netlist.nodeOf(comp.id, "pos")
                val nNeg = netlist.nodeOf(comp.id, "neg")
                if (nPos >= 0 && nPos == nNeg) {
                    issues.add(
                        DrcIssue(
                            id = "drc_short_${comp.id}",
                            severity = DrcSeverity.ERROR,
                            title = "Short Circuit on ${comp.label}",
                            detail = "Positive and negative terminals of ${comp.label} are shorted to the same node.",
                            compId = comp.id
                        )
                    )
                }
            }
        }

        // 4. Isolated Subcircuit / No Path to GND check (ERROR)
        if (netlist.groundNodeExists && netlist.numNodes > 0) {
            val reachableNodes = findNodesConnectedToGround(circuit, netlist)
            for (comp in circuit.components) {
                if (comp.type == ComponentType.GROUND) continue
                val checkPins = when (comp.type) {
                    ComponentType.SPDT_RELAY -> listOf("coilP", "com")
                    ComponentType.TRANSFORMER -> listOf("p1", "s1")
                    else -> listOfNotNull(comp.type.pins.firstOrNull())
                }
                val allWired = comp.type.pins.all {
                    val ref = PinRef(comp.id, it)
                    it in (optionalPins[comp.type] ?: emptySet()) ||
                        netlist.connectedPins.contains(ref) ||
                        (it in (icOutputPins[comp.type] ?: emptySet()) && ref in probedPins)
                }
                if (allWired && checkPins.any { pin ->
                        val n = netlist.nodeOf(comp.id, pin)
                        n > 0 && !reachableNodes.contains(n)
                    }
                ) {
                    issues.add(
                        DrcIssue(
                            id = "drc_isolated_${comp.id}",
                            severity = DrcSeverity.ERROR,
                            title = "Isolated Subcircuit (${comp.label})",
                            detail = "${comp.label} has no electrical return path to GND.",
                            compId = comp.id
                        )
                    )
                }
            }
        }

        // 5. IC Power Supply check (ERROR — VCC must connect to a voltage source rail and GND to 0V)
        val energizedNodes = findEnergizedNodes(circuit, netlist)
        for (comp in circuit.components) {
            when (comp.type) {
                ComponentType.TIMER_555,
                ComponentType.GILBERT_CELL -> {
                    val nVcc = netlist.nodeOf(comp.id, "vcc")
                    val nGnd = netlist.nodeOf(comp.id, "gnd")
                    if (nVcc <= 0 || nGnd != 0 || nVcc == nGnd || nVcc !in energizedNodes) {
                        issues.add(
                            DrcIssue(
                                id = "drc_ic_pwr_${comp.id}",
                                severity = DrcSeverity.ERROR,
                                title = "Unpowered IC (${comp.label})",
                                detail = "${comp.label} requires VCC connected to an energized supply rail and GND connected to 0V.",
                                compId = comp.id
                            )
                        )
                    }
                }
                else -> {}
            }
        }

        // 6. Missing Oscilloscope Probe check (ERROR — no probe attached)
        val validProbes = circuit.probes.filter { probe ->
            val targetComp = circuit.components.find { it.id == probe.targetCompId }
            targetComp != null &&
                probe.targetPin in targetComp.type.pins &&
                netlist.connectedPins.contains(PinRef(probe.targetCompId, probe.targetPin))
        }
        if (validProbes.isEmpty()) {
            issues.add(
                DrcIssue(
                    id = "drc_no_probe",
                    severity = DrcSeverity.ERROR,
                    title = "No Connected Probe",
                    detail = "Attach at least one probe (CH1–CH3) to a wired circuit node."
                )
            )
        }

        // 7. Op-Amp Negative Feedback Loop check (WARNING — open-loop comparator is valid but flagged)
        for (comp in circuit.components) {
            if (comp.type == ComponentType.OPAMP) {
                val nOut = netlist.nodeOf(comp.id, "out")
                val nInv = netlist.nodeOf(comp.id, "inv")
                val outWired = netlist.connectedPins.contains(PinRef(comp.id, "out"))
                val invWired = netlist.connectedPins.contains(PinRef(comp.id, "inv"))
                if (outWired && invWired && nOut > 0 && (nInv == 0 || !hasFeedbackPath(circuit, netlist, nOut, nInv))) {
                    issues.add(
                        DrcIssue(
                            id = "drc_opamp_open_loop_${comp.id}",
                            severity = DrcSeverity.WARNING,
                            title = "Open-Loop Op-Amp (${comp.label})",
                            detail = "No negative feedback from ${comp.label}.out to ${comp.label}.inv — operating as comparator.",
                            compId = comp.id
                        )
                    )
                }
            }
        }

        val errCount = issues.count { it.severity == DrcSeverity.ERROR }
        val warnCount = issues.count { it.severity == DrcSeverity.WARNING }
        return DrcReport(
            issues = issues,
            isPass = errCount == 0,
            errorCount = errCount,
            warningCount = warnCount
        )
    }

    private fun findNodesConnectedToGround(
        circuit: CircuitDefinition,
        netlist: CompiledNetlist
    ): Set<Int> {
        val adj = HashMap<Int, MutableSet<Int>>()
        fun link(a: Int, b: Int) {
            if (a >= 0 && b >= 0 && a != b) {
                adj.getOrPut(a) { HashSet() }.add(b)
                adj.getOrPut(b) { HashSet() }.add(a)
            }
        }

        for (comp in circuit.components) {
            val nodes = comp.type.pins.map { netlist.nodeOf(comp.id, it) }.filter { it >= 0 }
            when (comp.type) {
                ComponentType.GROUND -> {}
                ComponentType.OPAMP -> {
                    // Output drives relative to internal supply/GND; inputs sense voltage
                    val nPlus = netlist.nodeOf(comp.id, "nonInv")
                    val nMinus = netlist.nodeOf(comp.id, "inv")
                    val nOut = netlist.nodeOf(comp.id, "out")
                    link(nPlus, nMinus)
                    link(0, nOut)
                }
                ComponentType.TIMER_555 -> {
                    val nGnd = netlist.nodeOf(comp.id, "gnd")
                    val nVcc = netlist.nodeOf(comp.id, "vcc")
                    val nOut = netlist.nodeOf(comp.id, "out")
                    val nDis = netlist.nodeOf(comp.id, "dis")
                    val nThr = netlist.nodeOf(comp.id, "thr")
                    val nTrig = netlist.nodeOf(comp.id, "trig")
                    val nRst = netlist.nodeOf(comp.id, "rst")
                    val nCtrl = netlist.nodeOf(comp.id, "ctrl")
                    link(nGnd, nOut)
                    link(nGnd, nDis)
                    link(nGnd, nVcc)
                    if (nCtrl >= 0) link(nGnd, nCtrl)
                    link(nThr, nTrig)
                    link(nVcc, nRst)
                }
                ComponentType.GILBERT_CELL -> {
                    val nGnd = netlist.nodeOf(comp.id, "gnd")
                    val nVcc = netlist.nodeOf(comp.id, "vcc")
                    val nOut = netlist.nodeOf(comp.id, "out")
                    val nRf = netlist.nodeOf(comp.id, "rf")
                    val nLo = netlist.nodeOf(comp.id, "lo")
                    link(nGnd, nOut)
                    link(nGnd, nVcc)
                    link(nGnd, nRf)
                    link(nGnd, nLo)
                }
                ComponentType.DFF -> {
                    val nD = netlist.nodeOf(comp.id, "d")
                    val nClk = netlist.nodeOf(comp.id, "clk")
                    val nQ = netlist.nodeOf(comp.id, "q")
                    val nQb = netlist.nodeOf(comp.id, "qbar")
                    link(0, nQ)
                    link(0, nQb)
                    link(nD, nClk)
                }
                ComponentType.LOGIC_AND,
                ComponentType.LOGIC_OR,
                ComponentType.LOGIC_XOR,
                ComponentType.LOGIC_NOT -> {
                    val nOut = netlist.nodeOf(comp.id, "out")
                    link(0, nOut)
                }
                ComponentType.VOLTMETER -> {
                    val nPos = netlist.nodeOf(comp.id, "pos")
                    val nNeg = netlist.nodeOf(comp.id, "neg")
                    link(nPos, nNeg)
                }
                ComponentType.ADC_4BIT -> {
                    val nIn = netlist.nodeOf(comp.id, "in")
                    val nClk = netlist.nodeOf(comp.id, "clock")
                    link(nIn, nClk)
                    for (bitPin in listOf("a", "b", "c", "d")) {
                        link(0, netlist.nodeOf(comp.id, bitPin))
                    }
                }
                ComponentType.DAC_4BIT -> {
                    link(0, netlist.nodeOf(comp.id, "out"))
                    val bits = listOf("a", "b", "c", "d").map { netlist.nodeOf(comp.id, it) }
                    for (i in 0 until bits.size - 1) link(bits[i], bits[i + 1])
                }
                ComponentType.SEVEN_SEG_DECODER -> {
                    val inPins = listOf("a", "b", "c", "d").map { netlist.nodeOf(comp.id, it) }
                    for (i in 0 until inPins.size - 1) link(inPins[i], inPins[i + 1])
                    for (seg in listOf("sa", "sb", "sc", "sd", "se", "sf", "sg")) {
                        link(0, netlist.nodeOf(comp.id, seg))
                    }
                }
                ComponentType.SEVEN_SEG_DISPLAY -> {
                    val nGnd = netlist.nodeOf(comp.id, "gnd")
                    for (seg in listOf("sa", "sb", "sc", "sd", "se", "sf", "sg")) {
                        link(nGnd, netlist.nodeOf(comp.id, seg))
                    }
                }
                ComponentType.SPDT_RELAY -> {
                    link(netlist.nodeOf(comp.id, "coilP"), netlist.nodeOf(comp.id, "coilN"))
                    val nCom = netlist.nodeOf(comp.id, "com")
                    link(nCom, netlist.nodeOf(comp.id, "no"))
                    link(nCom, netlist.nodeOf(comp.id, "nc"))
                }
                ComponentType.TRANSFORMER -> {
                    link(netlist.nodeOf(comp.id, "p1"), netlist.nodeOf(comp.id, "p2"))
                    link(netlist.nodeOf(comp.id, "s1"), netlist.nodeOf(comp.id, "s2"))
                }
                else -> {
                    for (i in 0 until nodes.size - 1) {
                        link(nodes[i], nodes[i + 1])
                    }
                }
            }
        }

        val visited = HashSet<Int>()
        val queue = ArrayDeque<Int>()
        visited.add(0)
        queue.add(0)
        while (queue.isNotEmpty()) {
            val curr = queue.removeFirst()
            for (next in adj[curr].orEmpty()) {
                if (visited.add(next)) {
                    queue.add(next)
                }
            }
        }
        return visited
    }

    private fun findEnergizedNodes(
        circuit: CircuitDefinition,
        netlist: CompiledNetlist
    ): Set<Int> {
        val seeds = HashSet<Int>()
        for (comp in circuit.components) {
            if (comp.type == ComponentType.VOLTAGE_DC ||
                comp.type == ComponentType.VOLTAGE_AC ||
                comp.type == ComponentType.VOLTAGE_PULSE
            ) {
                val nPos = netlist.nodeOf(comp.id, "pos")
                if (nPos > 0) seeds.add(nPos)
            }
        }
        if (seeds.isEmpty()) return emptySet()

        val adj = HashMap<Int, MutableList<Int>>()
        for (comp in circuit.components) {
            if (comp.type == ComponentType.RESISTOR || comp.type == ComponentType.INDUCTOR) {
                val p0 = netlist.nodeOf(comp.id, "p1")
                val p1 = netlist.nodeOf(comp.id, "p2")
                if (p0 > 0 && p1 > 0 && p0 != p1) {
                    adj.getOrPut(p0) { mutableListOf() }.add(p1)
                    adj.getOrPut(p1) { mutableListOf() }.add(p0)
                }
            }
        }

        val visited = HashSet<Int>(seeds)
        val queue = ArrayDeque<Int>(seeds)
        while (queue.isNotEmpty()) {
            val curr = queue.removeFirst()
            for (next in adj[curr].orEmpty()) {
                if (visited.add(next)) {
                    queue.add(next)
                }
            }
        }
        return visited
    }

    private fun hasFeedbackPath(
        circuit: CircuitDefinition,
        netlist: CompiledNetlist,
        startNode: Int,
        targetNode: Int
    ): Boolean {
        if (startNode == targetNode) return true
        val adj = HashMap<Int, MutableList<Int>>()
        for (comp in circuit.components) {
            if (comp.type == ComponentType.RESISTOR ||
                comp.type == ComponentType.CAPACITOR ||
                comp.type == ComponentType.INDUCTOR ||
                comp.type == ComponentType.DIODE
            ) {
                val p0 = netlist.nodeOf(comp.id, comp.type.pins[0])
                val p1 = netlist.nodeOf(comp.id, comp.type.pins[1])
                if (p0 > 0 && p1 > 0 && p0 != p1) {
                    adj.getOrPut(p0) { mutableListOf() }.add(p1)
                    adj.getOrPut(p1) { mutableListOf() }.add(p0)
                }
            }
        }

        val visited = HashSet<Int>()
        val queue = ArrayDeque<Int>()
        queue.add(startNode)
        visited.add(startNode)
        while (queue.isNotEmpty()) {
            val curr = queue.removeFirst()
            if (curr == targetNode) return true
            for (next in adj[curr].orEmpty()) {
                if (visited.add(next)) {
                    queue.add(next)
                }
            }
        }
        return false
    }
}
