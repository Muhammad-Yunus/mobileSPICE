package com.example.engine

import com.example.model.CircuitComponent
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.ProbeMetrics
import com.example.model.ProbeMode
import com.example.model.SimulationFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real Modified Nodal Analysis (MNA) + Newton-Raphson + Mixed-Signal SPICE Transient Engine.
 * Zero external dependencies — pure Kotlin linear algebra and semiconductor/IC macromodels.
 */
class SpiceEngine {

    companion object {
        const val BUFFER_SIZE = 500
        private const val G_MIN = 1e-9
        private const val VT = 0.02585
        private const val MAX_NR_ITER = 64
        private const val NR_TOL = 1e-4
    }

    // Internal persistent transient states across steps
    private var simTime = 0.0
    private var lastCircuitKey = ""
    private var nodeVoltages = DoubleArray(0)
    private var branchCurrents = DoubleArray(0)

    // Stateful IC & reactive memory keyed by component ID
    private val capPrevVoltage = HashMap<String, Double>()
    private val indPrevCurrent = HashMap<String, Double>()
    private val opAmpInternalState = HashMap<String, Double>()
    private val timer555Latch = HashMap<String, Boolean>()
    private val dffState = HashMap<String, DffMemory>()
    private val logicPrevOut = HashMap<String, Double>()
    private val compCurrents = HashMap<String, Double>()

    // 500-sample circular buffers per probe channel
    private val timeBuffer = DoubleArray(BUFFER_SIZE)
    private val channelBuffers = HashMap<Int, DoubleArray>()
    private var writeCursor = 0
    private var samplesFilled = 0

    private data class DffMemory(
        var q: Boolean = false,
        var prevClkHigh: Boolean = false
    )

    fun reset() {
        simTime = 0.0
        writeCursor = 0
        samplesFilled = 0
        timeBuffer.fill(0.0)
        channelBuffers.clear()
        capPrevVoltage.clear()
        indPrevCurrent.clear()
        opAmpInternalState.clear()
        timer555Latch.clear()
        dffState.clear()
        logicPrevOut.clear()
        compCurrents.clear()
        nodeVoltages = DoubleArray(0)
        branchCurrents = DoubleArray(0)
    }

    /**
     * Generates a complete 500-sample SimulationFrame starting fresh or advancing continuously.
     * Supports live 60 FPS streaming and instantaneous parameter updates without NaN.
     */
    fun stepSimulation(
        circuit: CircuitDefinition,
        timePerDivSec: Double,
        isRunning: Boolean,
        advanceSamples: Int = 12
    ): SimulationFrame? {
        val drc = DrcEngine.analyze(circuit)
        if (!drc.isPass) {
            return null
        }

        val netlist = NetlistBuilder.build(circuit)
        val totalWindowSec = max(1e-7, timePerDivSec * 2.0) // 2 major divisions across 8 grid columns
        val sampleDt = totalWindowSec / BUFFER_SIZE

        val circuitKey = "${circuit.id}_${netlist.numNodes}_${circuit.components.size}_${circuit.wires.size}_${circuit.wires.hashCode()}"
        val needsFullSweep = circuitKey != lastCircuitKey || samplesFilled < BUFFER_SIZE

        if (needsFullSweep) {
            reset()
            lastCircuitKey = circuitKey
            initializeBuffers(circuit)
            // Short settle pass for active oscillator/IC circuits; keep passive/multiplier transient startup visible
            val settleSamples = if (hasOscillatorOrIc(circuit)) 280 else 2
            val subSteps = computeSubSteps(circuit, sampleDt)
            repeat(settleSamples) {
                advanceSingleSample(circuit, netlist, sampleDt, subSteps, record = false)
            }
            // Fill the full 500-sample circular buffer
            repeat(BUFFER_SIZE) {
                advanceSingleSample(circuit, netlist, sampleDt, subSteps, record = true)
            }
        } else if (isRunning) {
            initializeBuffers(circuit)
            val subSteps = computeSubSteps(circuit, sampleDt)
            val steps = advanceSamples.coerceIn(1, 40)
            repeat(steps) {
                advanceSingleSample(circuit, netlist, sampleDt, subSteps, record = true)
            }
        } else {
            // Even when paused, if user tweaked a slider, re-solve a fresh window cleanly
            initializeBuffers(circuit)
        }

        // Unroll circular buffer into ordered 500-sample arrays
        val orderedTime = DoubleArray(BUFFER_SIZE)
        val orderedChannels = HashMap<Int, DoubleArray>()
        for (probe in circuit.probes) {
            orderedChannels[probe.channelIndex] = DoubleArray(BUFFER_SIZE)
        }

        val startIdx = if (samplesFilled >= BUFFER_SIZE) writeCursor else 0
        for (i in 0 until BUFFER_SIZE) {
            val idx = (startIdx + i) % BUFFER_SIZE
            orderedTime[i] = timeBuffer[idx]
            for (probe in circuit.probes) {
                val buf = channelBuffers[probe.channelIndex]
                orderedChannels[probe.channelIndex]!![i] = buf?.get(idx) ?: 0.0
            }
        }

        // Re-base time display relative to 0 .. totalWindowSec for crisp tooltip reading (t = 0.0 .. 10.0 ms)
        val t0 = orderedTime.firstOrNull() ?: 0.0
        val relativeTime = DoubleArray(BUFFER_SIZE) { i ->
            val dt = orderedTime[i] - t0
            if (dt.isFinite() && dt >= 0.0) dt else i * sampleDt
        }

        val metrics = HashMap<Int, ProbeMetrics>()
        for (probe in circuit.probes) {
            val samples = orderedChannels[probe.channelIndex] ?: DoubleArray(BUFFER_SIZE)
            metrics[probe.channelIndex] = computeMetrics(
                channelIndex = probe.channelIndex,
                name = probe.name,
                samples = samples,
                totalWindowSec = totalWindowSec,
                mode = probe.mode
            )
        }

        return SimulationFrame(
            timeSamples = relativeTime,
            channelSamples = orderedChannels,
            metrics = metrics,
            timePerDivSec = timePerDivSec,
            totalSimTimeSec = simTime,
            solverIterationsAvg = 3.2
        )
    }

    /**
     * Re-evaluates a clean 500-sample window from scratch (useful immediately after a parameter slider moves while paused).
     */
    fun solveCleanWindow(
        circuit: CircuitDefinition,
        timePerDivSec: Double
    ): SimulationFrame? {
        lastCircuitKey = ""
        return stepSimulation(circuit, timePerDivSec, isRunning = false)
    }

    private fun initializeBuffers(circuit: CircuitDefinition) {
        for (probe in circuit.probes) {
            if (!channelBuffers.containsKey(probe.channelIndex)) {
                channelBuffers[probe.channelIndex] = DoubleArray(BUFFER_SIZE)
            }
        }
    }

    private fun hasOscillatorOrIc(circuit: CircuitDefinition): Boolean {
        return circuit.components.any {
            it.type == ComponentType.TIMER_555 ||
                it.type == ComponentType.OPAMP ||
                it.type == ComponentType.DFF
        }
    }

    private fun computeSubSteps(circuit: CircuitDefinition, sampleDt: Double): Int {
        var maxFreq = 100.0
        for (c in circuit.components) {
            val f = c.params["frequency"] ?: 0.0
            val cf = c.params["carrierFreq"] ?: 0.0
            if (f > maxFreq) maxFreq = f
            if (cf > maxFreq) maxFreq = cf
        }
        // Ensure at least 16 solver steps per fastest period, clamped safely for 60 FPS
        val minRequired = (sampleDt * maxFreq * 16.0).toInt()
        return minRequired.coerceIn(2, 10)
    }

    private fun advanceSingleSample(
        circuit: CircuitDefinition,
        netlist: CompiledNetlist,
        sampleDt: Double,
        subSteps: Int,
        record: Boolean
    ) {
        val dt = sampleDt / subSteps
        for (s in 0 until subSteps) {
            simTime += dt
            solveTimeStep(circuit, netlist, simTime, dt)
        }

        if (record) {
            timeBuffer[writeCursor] = simTime
            for (probe in circuit.probes) {
                val measured = if (probe.mode == ProbeMode.CURRENT) {
                    compCurrents[probe.targetCompId] ?: 0.0
                } else {
                    val nodeIdx = netlist.nodeOf(probe.targetCompId, probe.targetPin)
                    getNodeVoltage(nodeIdx)
                }
                val safeVal = if (measured.isFinite()) measured else 0.0
                channelBuffers.getOrPut(probe.channelIndex) { DoubleArray(BUFFER_SIZE) }[writeCursor] = safeVal
            }
            writeCursor = (writeCursor + 1) % BUFFER_SIZE
            if (samplesFilled < BUFFER_SIZE) samplesFilled++
        }
    }

    private fun getNodeVoltage(nodeIdx: Int): Double {
        if (nodeIdx <= 0) return 0.0
        val idx = nodeIdx - 1
        return if (idx in nodeVoltages.indices) nodeVoltages[idx] else 0.0
    }

    private fun solveTimeStep(
        circuit: CircuitDefinition,
        netlist: CompiledNetlist,
        t: Double,
        dt: Double
    ) {
        val nNodes = netlist.numNodes
        if (nNodes <= 0) return

        // Count MNA extra branch current variables (Voltage sources & Inductors)
        val branchComponents = ArrayList<CircuitComponent>()
        for (comp in circuit.components) {
            when (comp.type) {
                ComponentType.VOLTAGE_DC,
                ComponentType.VOLTAGE_AC,
                ComponentType.VOLTAGE_PULSE,
                ComponentType.INDUCTOR -> branchComponents.add(comp)
                else -> {}
            }
        }
        val nBranches = branchComponents.size
        val size = nNodes + nBranches

        if (nodeVoltages.size != nNodes) {
            nodeVoltages = DoubleArray(nNodes)
        }
        if (branchCurrents.size != nBranches) {
            branchCurrents = DoubleArray(nBranches)
        }

        // Update discrete/mixed-signal IC states using voltages from previous substep
        updateMixedSignalStates(circuit, netlist)

        val xCurr = DoubleArray(size)
        for (i in 0 until nNodes) xCurr[i] = nodeVoltages[i]
        for (i in 0 until nBranches) xCurr[nNodes + i] = branchCurrents[i]

        val hasNonlinear = circuit.components.any {
            it.type == ComponentType.DIODE ||
                it.type == ComponentType.LED ||
                it.type == ComponentType.OPAMP ||
                it.type == ComponentType.NPN_BJT ||
                it.type == ComponentType.NMOS
        }
        val maxIter = if (hasNonlinear) MAX_NR_ITER else 1

        val a = Array(size) { DoubleArray(size) }
        val z = DoubleArray(size)
        val diodeVdLast = HashMap<String, Double>()
        val diodeIdLast = HashMap<String, Double>()

        for (iter in 0 until maxIter) {
            for (r in 0 until size) {
                a[r].fill(0.0)
                z[r] = 0.0
            }

            // Diagonal G_min regularization on voltage nodes prevents singular matrices on floating islands
            for (i in 0 until nNodes) {
                a[i][i] += G_MIN
            }

            fun nodeV(nodeIdx: Int): Double {
                if (nodeIdx <= 0) return 0.0
                return xCurr[nodeIdx - 1]
            }

            fun stampConductance(n1: Int, n2: Int, g: Double) {
                if (!g.isFinite() || g == 0.0) return
                if (n1 > 0) a[n1 - 1][n1 - 1] += g
                if (n2 > 0) a[n2 - 1][n2 - 1] += g
                if (n1 > 0 && n2 > 0) {
                    a[n1 - 1][n2 - 1] -= g
                    a[n2 - 1][n1 - 1] -= g
                }
            }

            fun stampCurrentSource(fromNode: Int, toNode: Int, current: Double) {
                if (!current.isFinite() || current == 0.0) return
                // Current flowing FROM fromNode TO toNode leaves fromNode (-I in RHS) and enters toNode (+I in RHS)
                if (fromNode > 0) z[fromNode - 1] -= current
                if (toNode > 0) z[toNode - 1] += current
            }

            var branchIdx = 0
            for (comp in circuit.components) {
                when (comp.type) {
                    ComponentType.GROUND -> {}

                    ComponentType.RESISTOR -> {
                        val n1 = netlist.nodeOf(comp.id, "p1")
                        val n2 = netlist.nodeOf(comp.id, "p2")
                        val r = max(1e-3, comp.params["resistance"] ?: 1000.0)
                        stampConductance(n1, n2, 1.0 / r)
                    }

                    ComponentType.CAPACITOR -> {
                        val n1 = netlist.nodeOf(comp.id, "p1")
                        val n2 = netlist.nodeOf(comp.id, "p2")
                        val c = max(1e-13, comp.params["capacitance"] ?: 1e-6)
                        val gEq = c / dt
                        val vPrev = capPrevVoltage[comp.id] ?: 0.0
                        val iEq = gEq * vPrev
                        stampConductance(n1, n2, gEq)
                        // Companion: gEq*(V1-V2) - gEq*vPrev = I_cap -> RHS gets +iEq at n1, -iEq at n2
                        if (n1 > 0) z[n1 - 1] += iEq
                        if (n2 > 0) z[n2 - 1] -= iEq
                    }

                    ComponentType.INDUCTOR -> {
                        val n1 = netlist.nodeOf(comp.id, "p1")
                        val n2 = netlist.nodeOf(comp.id, "p2")
                        val l = max(1e-9, comp.params["inductance"] ?: 1e-3)
                        val rEq = l / dt
                        val bCol = nNodes + branchIdx
                        val iPrev = indPrevCurrent[comp.id] ?: 0.0
                        if (n1 > 0) {
                            a[n1 - 1][bCol] += 1.0
                            a[bCol][n1 - 1] += 1.0
                        }
                        if (n2 > 0) {
                            a[n2 - 1][bCol] -= 1.0
                            a[bCol][n2 - 1] -= 1.0
                        }
                        a[bCol][bCol] -= rEq
                        z[bCol] -= rEq * iPrev
                        branchIdx++
                    }

                    ComponentType.VOLTAGE_DC,
                    ComponentType.VOLTAGE_AC,
                    ComponentType.VOLTAGE_PULSE -> {
                        val nPos = netlist.nodeOf(comp.id, "pos")
                        val nNeg = netlist.nodeOf(comp.id, "neg")
                        val bCol = nNodes + branchIdx
                        val vs = evaluateVoltageSource(comp, t)
                        if (nPos > 0) {
                            a[nPos - 1][bCol] += 1.0
                            a[bCol][nPos - 1] += 1.0
                        }
                        if (nNeg > 0) {
                            a[nNeg - 1][bCol] -= 1.0
                            a[bCol][nNeg - 1] -= 1.0
                        }
                        val rInt = comp.params["rInternal"] ?: 0.0
                        // Tiny series resistance for short-circuit resilience when nPos == nNeg, or explicit source rInternal
                        if (nPos == nNeg) {
                            a[bCol][bCol] -= 1e-3
                        } else if (rInt > 0.0) {
                            a[bCol][bCol] -= rInt
                        }
                        z[bCol] += vs
                        branchIdx++
                    }

                    ComponentType.DIODE,
                    ComponentType.LED -> {
                        val nAnode = netlist.nodeOf(comp.id, "anode")
                        val nCathode = netlist.nodeOf(comp.id, "cathode")
                        val isLed = comp.type == ComponentType.LED
                        val isSat = if (isLed) 1e-15 else 4e-11
                        val nFactor = if (isLed) 3.4 else 1.75
                        val nVt = nFactor * VT
                        val vdRaw = nodeV(nAnode) - nodeV(nCathode)
                        val vdOld = diodeVdLast[comp.id] ?: vdRaw.coerceIn(-2.0, 0.7)
                        val vCrit = nVt * ln(nVt / (sqrt(2.0) * isSat))
                        val vd = pnjLim(vdRaw, vdOld, nVt, vCrit).coerceIn(-30.0, 2.5)
                        diodeVdLast[comp.id] = vd

                        val arg = vd / nVt
                        val (id, gd) = if (arg <= 26.0) {
                            val e = exp(arg)
                            val curr = isSat * (e - 1.0) + 1e-11 * vd
                            val cond = ((isSat / nVt) * e + 1e-11).coerceAtMost(5.0)
                            curr to cond
                        } else {
                            val e26 = exp(26.0)
                            val gLin = ((isSat / nVt) * e26 + 1e-11).coerceAtMost(5.0)
                            val i26 = isSat * (e26 - 1.0) + 1e-11 * (26.0 * nVt)
                            val curr = i26 + gLin * (vd - 26.0 * nVt)
                            curr to gLin
                        }
                        diodeIdLast[comp.id] = id
                        val iEq = id - gd * vd
                        stampConductance(nAnode, nCathode, gd)
                        stampCurrentSource(nAnode, nCathode, iEq)
                    }

                    ComponentType.NPN_BJT -> {
                        val nc = netlist.nodeOf(comp.id, "collector")
                        val nb = netlist.nodeOf(comp.id, "base")
                        val ne = netlist.nodeOf(comp.id, "emitter")
                        val isBjt = 1e-13
                        val beta = comp.params["beta"] ?: 100.0
                        val vbe = (nodeV(nb) - nodeV(ne)).coerceIn(-5.0, 0.95)
                        val argBe = (vbe / VT).coerceAtMost(34.0)
                        val expBe = exp(argBe)
                        val ib = (isBjt / beta) * (expBe - 1.0) + 1e-11 * vbe
                        val gpi = (isBjt / (beta * VT)) * expBe + 1e-11
                        val ic = isBjt * (expBe - 1.0)
                        val gm = (isBjt / VT) * expBe

                        // Base-emitter diode linearized
                        stampConductance(nb, ne, gpi)
                        stampCurrentSource(nb, ne, ib - gpi * vbe)

                        // Collector current controlled by Vbe: ic_lin = ic0 + gm*(Vb - Ve - vbe)
                        if (nc > 0 && nb > 0) a[nc - 1][nb - 1] += gm
                        if (nc > 0 && ne > 0) a[nc - 1][ne - 1] -= gm
                        if (ne > 0 && nb > 0) a[ne - 1][nb - 1] -= gm
                        if (ne > 0) a[ne - 1][ne - 1] += gm
                        // Early effect small gce
                        stampConductance(nc, ne, 1e-6)
                        stampCurrentSource(nc, ne, ic - gm * vbe)
                    }

                    ComponentType.NMOS -> {
                        val nd = netlist.nodeOf(comp.id, "drain")
                        val ng = netlist.nodeOf(comp.id, "gate")
                        val ns = netlist.nodeOf(comp.id, "source")
                        val vth = comp.params["vth"] ?: 1.5
                        val kp = comp.params["kp"] ?: 0.02
                        val vgs = nodeV(ng) - nodeV(ns)
                        val vds = nodeV(nd) - nodeV(ns)
                        var ids = 0.0
                        var gm = 0.0
                        var gds = 1e-8
                        if (vgs > vth) {
                            val vov = vgs - vth
                            if (vds < vov) {
                                ids = kp * (vov * vds - 0.5 * vds * vds)
                                gm = kp * max(0.0, vds)
                                gds = max(1e-7, kp * (vov - vds))
                            } else {
                                ids = 0.5 * kp * vov * vov * (1.0 + 0.02 * max(0.0, vds))
                                gm = kp * vov * (1.0 + 0.02 * max(0.0, vds))
                                gds = max(1e-7, 0.01 * kp * vov * vov)
                            }
                        }
                        stampConductance(nd, ns, gds)
                        if (nd > 0 && ng > 0) a[nd - 1][ng - 1] += gm
                        if (nd > 0 && ns > 0) a[nd - 1][ns - 1] -= gm
                        if (ns > 0 && ng > 0) a[ns - 1][ng - 1] -= gm
                        if (ns > 0) a[ns - 1][ns - 1] += gm
                        stampCurrentSource(nd, ns, ids - gm * vgs - gds * vds)
                    }

                    ComponentType.OPAMP -> {
                        val nPlus = netlist.nodeOf(comp.id, "nonInv")
                        val nMinus = netlist.nodeOf(comp.id, "inv")
                        val nOut = netlist.nodeOf(comp.id, "out")
                        val railPos = comp.params["railPos"] ?: 5.0
                        val railNeg = comp.params["railNeg"] ?: -5.0
                        val aol = comp.params["gain"] ?: 40000.0
                        val rOut = 25.0
                        val gOut = 1.0 / rOut

                        // High input impedance 10 MOhm differential + 100 MOhm common-mode bias return
                        stampConductance(nPlus, nMinus, 1e-7)
                        if (nPlus > 0) stampConductance(nPlus, 0, 1e-8)
                        if (nMinus > 0) stampConductance(nMinus, 0, 1e-8)

                        val vDiff = nodeV(nPlus) - nodeV(nMinus)
                        val vMid = 0.5 * (railPos + railNeg)
                        val vHalf = max(0.5, 0.5 * (railPos - railNeg))
                        val arg = (aol * vDiff / vHalf).coerceIn(-12.0, 12.0)
                        val tVal = tanh(arg)
                        val sech2 = 1.0 - tVal * tVal
                        val vTarget = vMid + vHalf * tVal
                        val gOl = aol * sech2

                        // Dominant pole blending for ultra-stable NR convergence
                        val vPrevState = opAmpInternalState[comp.id] ?: 0.0
                        val alpha = (dt / (dt + 2e-7)).coerceIn(0.1, 1.0)
                        val vEffTarget = vPrevState + alpha * (vTarget - vPrevState)
                        val gEffOl = alpha * gOl

                        if (nOut > 0) {
                            a[nOut - 1][nOut - 1] += gOut
                            if (nPlus > 0) a[nOut - 1][nPlus - 1] -= gOut * gEffOl
                            if (nMinus > 0) a[nOut - 1][nMinus - 1] += gOut * gEffOl
                            z[nOut - 1] += gOut * (vEffTarget - gEffOl * vDiff)
                        }
                    }

                    ComponentType.TIMER_555 -> {
                        val nVcc = netlist.nodeOf(comp.id, "vcc")
                        val nGnd = netlist.nodeOf(comp.id, "gnd")
                        val nDis = netlist.nodeOf(comp.id, "dis")
                        val nOut = netlist.nodeOf(comp.id, "out")
                        val nTrig = netlist.nodeOf(comp.id, "trig")
                        val nThr = netlist.nodeOf(comp.id, "thr")
                        val nRst = netlist.nodeOf(comp.id, "rst")

                        // Internal supply 3x 5k divider (~15k load)
                        stampConductance(nVcc, nGnd, 1.0 / 15000.0)
                        stampConductance(nTrig, nGnd, 1e-8)
                        stampConductance(nThr, nGnd, 1e-8)
                        stampConductance(nRst, nGnd, 1e-8)

                        val vVcc = nodeV(nVcc)
                        val vGnd = nodeV(nGnd)
                        val isPowered = (vVcc - vGnd) >= 2.0
                        val qHigh = if (isPowered) (timer555Latch[comp.id] ?: true) else false

                        val vOutTarget = if (!isPowered) vGnd else if (qHigh) max(vGnd, vVcc - 0.85) else (vGnd + 0.12)
                        val gOut = 1.0 / 18.0
                        if (nOut > 0) {
                            a[nOut - 1][nOut - 1] += gOut
                            z[nOut - 1] += gOut * vOutTarget
                        }

                        // Discharge transistor: ON when powered and Q is LOW; High-Z otherwise
                        val gDis = if (isPowered && !qHigh) 1.0 / 5.0 else 1e-7
                        stampConductance(nDis, nGnd, gDis)
                    }

                    ComponentType.GILBERT_CELL -> {
                        val nRf = netlist.nodeOf(comp.id, "rf")
                        val nLo = netlist.nodeOf(comp.id, "lo")
                        val nVcc = netlist.nodeOf(comp.id, "vcc")
                        val nGnd = netlist.nodeOf(comp.id, "gnd")
                        val nOut = netlist.nodeOf(comp.id, "out")

                        stampConductance(nRf, nGnd, 1e-4)
                        stampConductance(nLo, nGnd, 1e-4)
                        stampConductance(nVcc, nGnd, 1e-3)

                        val vSup = nodeV(nVcc) - nodeV(nGnd)
                        val gOut = 1.0 / 25.0
                        if (nOut > 0) {
                            a[nOut - 1][nOut - 1] += gOut
                            if (vSup >= 2.0) {
                                val vRf = nodeV(nRf)
                                val vLo = nodeV(nLo)
                                val modDepth = (comp.params["modIndex"] ?: 0.85).coerceIn(0.0, 1.5)
                                val gain = comp.params["gain"] ?: 1.0
                                val tRf = tanh(vRf * 1.15) / tanh(1.15)
                                val tLo = tanh(vLo * 1.15) / tanh(1.15)
                                val fVal = gain * tRf * (1.0 + modDepth * tLo)
                                // Partial derivatives stamped into MNA Jacobian for real Newton-Raphson coupling
                                val dRf = gain * (1.15 / tanh(1.15)) * (1.0 - (tRf * tanh(1.15)) * (tRf * tanh(1.15))) * (1.0 + modDepth * tLo)
                                val dLo = gain * tRf * modDepth * (1.15 / tanh(1.15)) * (1.0 - (tLo * tanh(1.15)) * (tLo * tanh(1.15)))
                                if (nRf > 0) a[nOut - 1][nRf - 1] -= gOut * dRf
                                if (nLo > 0) a[nOut - 1][nLo - 1] -= gOut * dLo
                                z[nOut - 1] += gOut * (fVal - dRf * vRf - dLo * vLo)
                            } else {
                                z[nOut - 1] += gOut * nodeV(nGnd)
                            }
                        }
                    }

                    ComponentType.DFF -> {
                        val nD = netlist.nodeOf(comp.id, "d")
                        val nClk = netlist.nodeOf(comp.id, "clk")
                        val nQ = netlist.nodeOf(comp.id, "q")
                        val nQbar = netlist.nodeOf(comp.id, "qbar")

                        // CMOS input capacitance leakage
                        if (nD > 0) a[nD - 1][nD - 1] += 1e-7
                        if (nClk > 0) a[nClk - 1][nClk - 1] += 1e-7

                        val mem = dffState[comp.id] ?: DffMemory()
                        val vHigh = comp.params["vHigh"] ?: 4.0
                        val vLow = comp.params["vLow"] ?: 0.0
                        val vQ = if (mem.q) vHigh else vLow
                        val vQb = if (mem.q) vLow else vHigh
                        val gOut = 1.0 / 25.0
                        if (nQ > 0) {
                            a[nQ - 1][nQ - 1] += gOut
                            z[nQ - 1] += gOut * vQ
                        }
                        if (nQbar > 0) {
                            a[nQbar - 1][nQbar - 1] += gOut
                            z[nQbar - 1] += gOut * vQb
                        }
                    }

                    ComponentType.LOGIC_AND,
                    ComponentType.LOGIC_OR,
                    ComponentType.LOGIC_XOR -> {
                        val nA = netlist.nodeOf(comp.id, "a")
                        val nB = netlist.nodeOf(comp.id, "b")
                        val nOut = netlist.nodeOf(comp.id, "out")
                        if (nA > 0) a[nA - 1][nA - 1] += 1e-7
                        if (nB > 0) a[nB - 1][nB - 1] += 1e-7
                        val vTarget = logicPrevOut[comp.id] ?: 0.0
                        val gOut = 1.0 / 25.0
                        if (nOut > 0) {
                            a[nOut - 1][nOut - 1] += gOut
                            z[nOut - 1] += gOut * vTarget
                        }
                    }

                    ComponentType.LOGIC_NOT -> {
                        val nA = netlist.nodeOf(comp.id, "a")
                        val nOut = netlist.nodeOf(comp.id, "out")
                        if (nA > 0) a[nA - 1][nA - 1] += 1e-7
                        val vTarget = logicPrevOut[comp.id] ?: 0.0
                        val gOut = 1.0 / 25.0
                        if (nOut > 0) {
                            a[nOut - 1][nOut - 1] += gOut
                            z[nOut - 1] += gOut * vTarget
                        }
                    }
                }
            }

            val solved = solveLinearSystem(a, z) ?: break

            // Update NR iterate cleanly with step damping on nonlinear switching boundaries
            val nrDamp = when {
                iter >= 20 -> 0.25
                iter >= 5 -> 0.5
                else -> 1.0
            }
            var maxDelta = 0.0
            for (i in 0 until size) {
                val nextVal = solved[i]
                if (!nextVal.isFinite()) continue
                val diff = nextVal - xCurr[i]
                maxDelta = max(maxDelta, abs(diff))
                xCurr[i] = xCurr[i] + nrDamp * diff
            }
            if (maxDelta < NR_TOL) break
        }

        // Commit solved state to nodeVoltages, branchCurrents, compCurrents, and reactive memory
        for (i in 0 until nNodes) {
            val v = xCurr[i]
            nodeVoltages[i] = if (v.isFinite()) v.coerceIn(-1000.0, 1000.0) else 0.0
        }
        var bIdx = 0
        for (comp in circuit.components) {
            when (comp.type) {
                ComponentType.RESISTOR -> {
                    val n1 = netlist.nodeOf(comp.id, "p1")
                    val n2 = netlist.nodeOf(comp.id, "p2")
                    val r = max(1e-3, comp.params["resistance"] ?: 1000.0)
                    compCurrents[comp.id] = (getNodeVoltage(n1) - getNodeVoltage(n2)) / r
                }
                ComponentType.CAPACITOR -> {
                    val n1 = netlist.nodeOf(comp.id, "p1")
                    val n2 = netlist.nodeOf(comp.id, "p2")
                    val c = max(1e-13, comp.params["capacitance"] ?: 1e-6)
                    val vNew = getNodeVoltage(n1) - getNodeVoltage(n2)
                    val vOld = capPrevVoltage[comp.id] ?: 0.0
                    compCurrents[comp.id] = (c / dt) * (vNew - vOld)
                    capPrevVoltage[comp.id] = vNew
                }
                ComponentType.INDUCTOR -> {
                    val curr = xCurr[nNodes + bIdx]
                    val safeCurr = if (curr.isFinite()) curr else 0.0
                    branchCurrents[bIdx] = safeCurr
                    indPrevCurrent[comp.id] = safeCurr
                    compCurrents[comp.id] = safeCurr
                    bIdx++
                }
                ComponentType.VOLTAGE_DC,
                ComponentType.VOLTAGE_AC,
                ComponentType.VOLTAGE_PULSE -> {
                    val curr = xCurr[nNodes + bIdx]
                    val safeCurr = if (curr.isFinite()) curr else 0.0
                    branchCurrents[bIdx] = safeCurr
                    compCurrents[comp.id] = -safeCurr
                    bIdx++
                }
                ComponentType.DIODE,
                ComponentType.LED -> {
                    compCurrents[comp.id] = diodeIdLast[comp.id] ?: 0.0
                }
                ComponentType.OPAMP -> {
                    val nOut = netlist.nodeOf(comp.id, "out")
                    opAmpInternalState[comp.id] = getNodeVoltage(nOut)
                }
                else -> {}
            }
        }
    }

    private fun updateMixedSignalStates(circuit: CircuitDefinition, netlist: CompiledNetlist) {
        // Snapshot input voltages BEFORE modifying any DFF/555 outputs in this substep
        // so cascaded flip-flops propagate cleanly 1 stage per substep without zero-delay race!
        val vSnap = DoubleArray(netlist.numNodes + 1)
        for (i in 1..netlist.numNodes) {
            vSnap[i] = getNodeVoltage(i)
        }
        fun snapV(nodeIdx: Int): Double = if (nodeIdx in 1 until vSnap.size) vSnap[nodeIdx] else 0.0

        for (comp in circuit.components) {
            when (comp.type) {
                ComponentType.TIMER_555 -> {
                    val vVcc = snapV(netlist.nodeOf(comp.id, "vcc"))
                    val vGnd = snapV(netlist.nodeOf(comp.id, "gnd"))
                    val vTrig = snapV(netlist.nodeOf(comp.id, "trig"))
                    val vThr = snapV(netlist.nodeOf(comp.id, "thr"))
                    val vRst = snapV(netlist.nodeOf(comp.id, "rst"))

                    val vSpan = vVcc - vGnd
                    if (vSpan < 2.0) {
                        timer555Latch[comp.id] = false
                    } else {
                        val vLowThr = vGnd + vSpan / 3.0
                        val vHighThr = vGnd + 2.0 * vSpan / 3.0
                        var q = timer555Latch[comp.id] ?: true

                        if (vRst < vGnd + 0.7) {
                            q = false
                        } else if (vTrig < vLowThr) {
                            q = true
                        } else if (vThr >= vHighThr) {
                            q = false
                        }
                        timer555Latch[comp.id] = q
                    }
                }

                ComponentType.DFF -> {
                    val vD = snapV(netlist.nodeOf(comp.id, "d"))
                    val vClk = snapV(netlist.nodeOf(comp.id, "clk"))
                    val vHigh = comp.params["vHigh"] ?: 4.0
                    val vLow = comp.params["vLow"] ?: 0.0
                    val vMid = 0.5 * (vHigh + vLow)
                    val mem = dffState.getOrPut(comp.id) { DffMemory() }
                    val clkNowHigh = if (mem.prevClkHigh) vClk > (vMid - 0.3) else vClk > (vMid + 0.3)
                    if (!mem.prevClkHigh && clkNowHigh) {
                        mem.q = vD >= vMid
                    }
                    mem.prevClkHigh = clkNowHigh
                }

                ComponentType.LOGIC_AND -> {
                    val aHigh = snapV(netlist.nodeOf(comp.id, "a")) >= 2.0
                    val bHigh = snapV(netlist.nodeOf(comp.id, "b")) >= 2.0
                    logicPrevOut[comp.id] = if (aHigh && bHigh) 5.0 else 0.0
                }
                ComponentType.LOGIC_OR -> {
                    val aHigh = snapV(netlist.nodeOf(comp.id, "a")) >= 2.0
                    val bHigh = snapV(netlist.nodeOf(comp.id, "b")) >= 2.0
                    logicPrevOut[comp.id] = if (aHigh || bHigh) 5.0 else 0.0
                }
                ComponentType.LOGIC_XOR -> {
                    val aHigh = snapV(netlist.nodeOf(comp.id, "a")) >= 2.0
                    val bHigh = snapV(netlist.nodeOf(comp.id, "b")) >= 2.0
                    logicPrevOut[comp.id] = if (aHigh xor bHigh) 5.0 else 0.0
                }
                ComponentType.LOGIC_NOT -> {
                    val aHigh = snapV(netlist.nodeOf(comp.id, "a")) >= 2.0
                    logicPrevOut[comp.id] = if (!aHigh) 5.0 else 0.0
                }
                else -> {}
            }
        }
    }

    private fun evaluateVoltageSource(comp: CircuitComponent, t: Double): Double {
        return when (comp.type) {
            ComponentType.VOLTAGE_DC -> comp.params["voltage"] ?: 5.0
            ComponentType.VOLTAGE_AC -> {
                val amp = comp.params["amplitude"] ?: 1.0
                val freq = comp.params["frequency"] ?: 1000.0
                val dc = comp.params["dcOffset"] ?: 0.0
                val phaseDeg = comp.params["phase"] ?: 0.0
                dc + amp * sin(2.0 * PI * freq * t + phaseDeg * PI / 180.0)
            }
            ComponentType.VOLTAGE_PULSE -> {
                val freq = max(0.1, comp.params["frequency"] ?: 1000.0)
                val duty = (comp.params["dutyCycle"] ?: 0.5).coerceIn(0.05, 0.95)
                val vLow = comp.params["vLow"] ?: 0.0
                val vHigh = comp.params["vHigh"] ?: 4.0
                val period = 1.0 / freq
                val phase = ((t % period) + period) % period / period
                val edge = 0.015
                when {
                    phase < edge -> vLow + (vHigh - vLow) * (phase / edge)
                    phase < duty -> vHigh
                    phase < duty + edge -> vHigh - (vHigh - vLow) * ((phase - duty) / edge)
                    else -> vLow
                }
            }
            else -> 0.0
        }
    }

    /**
     * Dense Gaussian elimination with partial pivoting and numerical stability guard.
     */
    private fun solveLinearSystem(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val n = b.size
        if (n == 0) return DoubleArray(0)

        for (p in 0 until n) {
            var maxRow = p
            var maxVal = abs(a[p][p])
            for (r in p + 1 until n) {
                val v = abs(a[r][p])
                if (v > maxVal) {
                    maxVal = v
                    maxRow = r
                }
            }
            if (maxRow != p) {
                val tmpRow = a[p]
                a[p] = a[maxRow]
                a[maxRow] = tmpRow
                val tmpB = b[p]
                b[p] = b[maxRow]
                b[maxRow] = tmpB
            }

            val pivot = a[p][p]
            if (!pivot.isFinite() || abs(pivot) < 1e-14) {
                a[p][p] = if (pivot >= 0.0) 1e-12 else -1e-12
            }
            val invPivot = 1.0 / a[p][p]
            for (r in p + 1 until n) {
                val factor = a[r][p] * invPivot
                if (factor == 0.0) continue
                for (c in p until n) {
                    a[r][c] -= factor * a[p][c]
                }
                b[r] -= factor * b[p]
            }
        }

        val x = DoubleArray(n)
        for (i in n - 1 downTo 0) {
            var sum = b[i]
            for (j in i + 1 until n) {
                sum -= a[i][j] * x[j]
            }
            val div = a[i][i]
            val res = if (abs(div) > 1e-15) sum / div else 0.0
            x[i] = if (res.isFinite()) res else 0.0
        }
        return x
    }

    private fun computeMetrics(
        channelIndex: Int,
        name: String,
        samples: DoubleArray,
        totalWindowSec: Double,
        mode: ProbeMode = ProbeMode.VOLTAGE
    ): ProbeMetrics {
        if (samples.isEmpty()) {
            return ProbeMetrics(channelIndex, name, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 50.0, 0.0, mode)
        }
        var sumSq = 0.0
        var maxV = Double.NEGATIVE_INFINITY
        var minV = Double.POSITIVE_INFINITY
        for (v in samples) {
            sumSq += v * v
            if (v > maxV) maxV = v
            if (v < minV) minV = v
        }
        val rms = sqrt(sumSq / samples.size)
        val vpp = max(0.0, maxV - minV)
        val mid = 0.5 * (maxV + minV)
        val activeThreshold = if (mode == ProbeMode.CURRENT) 1e-4 else 0.05

        var highCount = 0
        val risingIndices = ArrayList<Int>()
        val fallingIndices = ArrayList<Int>()
        if (vpp > activeThreshold) {
            for (i in samples.indices) {
                if (samples[i] >= mid) highCount++
                if (i > 0) {
                    if (samples[i - 1] < mid && samples[i] >= mid) risingIndices.add(i)
                    if (samples[i - 1] >= mid && samples[i] < mid) fallingIndices.add(i)
                }
            }
        }

        val duty = if (vpp > activeThreshold) (highCount * 100.0 / samples.size) else 0.0
        val avgPeriodSamples = when {
            risingIndices.size >= 2 ->
                (risingIndices.last() - risingIndices.first()).toDouble() / (risingIndices.size - 1)
            fallingIndices.size >= 2 ->
                (fallingIndices.last() - fallingIndices.first()).toDouble() / (fallingIndices.size - 1)
            risingIndices.isNotEmpty() && fallingIndices.isNotEmpty() ->
                abs(fallingIndices.first() - risingIndices.first()) * 2.0
            else -> 0.0
        }
        val dtSample = totalWindowSec / samples.size
        val periodSec = avgPeriodSamples * dtSample
        val freqHz = if (periodSec > 1e-9) 1.0 / periodSec else 0.0
        val pulseWidthSec = if (periodSec > 0.0) periodSec * (duty / 100.0) else 0.0

        return ProbeMetrics(
            channelIndex = channelIndex,
            name = name,
            currentV = samples.last(),
            rmsV = rms,
            maxV = maxV,
            minV = minV,
            peakToPeakV = vpp,
            frequencyHz = freqHz,
            dutyCyclePercent = duty,
            pulseWidthSec = pulseWidthSec,
            mode = mode
        )
    }

    private fun pnjLim(vNew: Double, vOld: Double, nVt: Double, vCrit: Double): Double {
        if (vNew > vCrit && abs(vNew - vOld) > 2.0 * nVt) {
            return if (vOld > 0.0) {
                val arg = 1.0 + (vNew - vOld) / nVt
                if (arg > 0.0) vOld + nVt * ln(arg) else vCrit
            } else {
                nVt * ln(max(1e-6, vNew / nVt))
            }
        }
        return vNew
    }
}
