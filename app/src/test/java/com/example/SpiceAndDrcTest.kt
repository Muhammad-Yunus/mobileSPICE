package com.example

import com.example.engine.DrcEngine
import com.example.engine.OrthogonalWireRouter
import com.example.engine.SpiceEngine
import com.example.model.CircuitCategory
import com.example.model.CircuitComponent
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.DrcSeverity
import com.example.model.GridPoint
import com.example.model.ProbeChannel
import com.example.model.ProbeMode
import com.example.model.WireSegment
import com.example.ui.components.ProbeSignalShape
import com.example.ui.components.SvgSchematicGenerator
import com.example.ui.components.classifyProbeSignalShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SpiceAndDrcTest {

    @Test
    fun allBuiltInRegistryCircuitsPassStrictDrcAndSimulateCleanly() {
        val file = File("src/main/res/raw/circuit_registry.json")
            .takeIf { it.exists() } ?: File("app/src/main/res/raw/circuit_registry.json")
        assertTrue("circuit_registry.json must exist", file.exists())

        val root = SimpleJson.parse(file.readText()) as Map<*, *>
        val rawCircuits = root["circuits"] as List<*>
        assertEquals("Expected 28 built-in circuits", 28, rawCircuits.size)

        for (raw in rawCircuits) {
            val cMap = raw as Map<*, *>
            val circuit = mapToCircuit(cMap)

            // 1. Verify every wire references valid components and pins
            for (w in circuit.wires) {
                val c1 = circuit.components.find { it.id == w.fromCompId }
                val c2 = circuit.components.find { it.id == w.toCompId }
                assertNotNull("${circuit.id}: invalid fromCompId ${w.fromCompId}", c1)
                assertNotNull("${circuit.id}: invalid toCompId ${w.toCompId}", c2)
                assertTrue("${circuit.id}: invalid fromPin ${w.fromPin} on ${c1!!.type}", w.fromPin in c1.type.pins)
                assertTrue("${circuit.id}: invalid toPin ${w.toPin} on ${c2!!.type}", w.toPin in c2.type.pins)
            }

            // 2. Verify no two different pins occupy the exact same grid coordinate unless connected by a wire
            val wirePairs = circuit.wires.map { setOf("${it.fromCompId}.${it.fromPin}", "${it.toCompId}.${it.toPin}") }
            val pinPositions = mutableListOf<Triple<String, GridPoint, ComponentType>>()
            for (comp in circuit.components) {
                for ((pin, gp) in comp.getPinGridPositions()) {
                    pinPositions.add(Triple("${comp.id}.$pin", gp, comp.type))
                }
            }
            for (i in pinPositions.indices) {
                for (j in i + 1 until pinPositions.size) {
                    val (idA, ptA, _) = pinPositions[i]
                    val (idB, ptB, _) = pinPositions[j]
                    if (ptA == ptB) {
                        val connected = wirePairs.any { idA in it && idB in it }
                        assertTrue("${circuit.id}: unintentional coordinate collision at $ptA between $idA and $idB", connected)
                    }
                }
            }

            // 3. Strict DRC check must pass with zero ERRORs
            val drc = DrcEngine.analyze(circuit)
            val errTitles = drc.issues.filter { it.severity == DrcSeverity.ERROR }.joinToString { it.title }
            assertTrue("${circuit.id} failed DRC: $errTitles", drc.isPass)

            // 3b. Orthogonal EDA wire routing & SVG generation must have 0 geometry defects
            val routed = OrthogonalWireRouter.route(circuit)
            assertTrue(
                "${circuit.id} wire geometry errors: ${routed.diagnostics}",
                routed.diagnostics.isClean
            )
            val svgDoc = SvgSchematicGenerator.generate(
                circuit = circuit,
                isManualEditMode = false,
                selectedComponentId = null,
                pendingWireStart = null,
                isPlacingComponent = false,
                sevenSegMasks = emptyMap()
            )
            assertTrue("${circuit.id} invalid SVG header", svgDoc.svgXml.startsWith("<svg "))
            assertTrue("${circuit.id} invalid SVG footer", svgDoc.svgXml.endsWith("</svg>"))

            // 4. SPICE transient solve must produce valid non-NaN waveforms on all probes
            val engine = SpiceEngine()
            val frame = engine.solveCleanWindow(circuit, circuit.defaultTimePerDivSec)
            assertNotNull("${circuit.id} returned null frame", frame)
            assertEquals(SpiceEngine.BUFFER_SIZE, frame!!.timeSamples.size)
            for (probe in circuit.probes) {
                val samples = frame.channelSamples[probe.channelIndex]
                assertNotNull("${circuit.id} missing probe samples ch${probe.channelIndex}", samples)
                assertTrue("${circuit.id} probe ch${probe.channelIndex} has NaN/Inf", samples!!.all { it.isFinite() })
            }

            when (circuit.id) {
                "led_flasher_555" -> {
                    val out = frame.metrics[1]!!
                    val cap = frame.metrics[2]!!
                    assertEquals(2, circuit.probes.size)
                    assertTrue("Basic LED Flasher frequency should be ~330-470 Hz, got ${out.frequencyHz}", out.frequencyHz in 300.0..480.0)
                    assertTrue("Basic LED Flasher out max should be ~3.7-3.8V, got ${out.maxV}", out.maxV in 3.5..3.9)
                    assertTrue("Basic LED Flasher out min should drop near 0V, got ${out.minV}", out.minV in -0.05..0.15)
                    assertTrue("Timing cap 5µF should ramp ~1.67..3.33V, got [${cap.minV}, ${cap.maxV}]", cap.minV in 1.5..1.8 && cap.maxV in 3.2..3.5)
                    assertEquals(ProbeSignalShape.SQUARE, classifyProbeSignalShape(circuit, circuit.probes[0], frame.channelSamples[1]))
                    assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, circuit.probes[1], frame.channelSamples[2]))
                }
                "am_mod_demod" -> {
                    val bb = frame.metrics[1]!!
                    val amMod = frame.metrics[3]!!
                    val demod = frame.metrics[2]!!
                    assertEquals(3, circuit.probes.size)
                    assertTrue("Baseband 7kHz should swing ±1V, got [${bb.minV}, ${bb.maxV}]", bb.maxV > 0.9 && bb.minV < -0.9)
                    assertTrue("Baseband frequency should be ~7kHz, got ${bb.frequencyHz}", bb.frequencyHz in 6000.0..8000.0)
                    assertTrue("AM modulated carrier should swing ~1.6-2.0Vpp, got ${amMod.peakToPeakV}", amMod.peakToPeakV in 1.4..2.1)
                    assertTrue("Demodulator output should recover 7kHz ~1.5-2.3Vpp, got ${demod.peakToPeakV}", demod.peakToPeakV in 1.2..2.4)
                    assertTrue("Demodulator output should stay AC-coupled near 0V, got [${demod.minV}, ${demod.maxV}]", kotlin.math.abs(demod.maxV + demod.minV) < 0.20)
                    for (p in circuit.probes) {
                        assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, p, frame.channelSamples[p.channelIndex]))
                    }
                }
                "am_gilbert_cell" -> {
                    val mod10k = frame.metrics[1]!!
                    val amOut = frame.metrics[2]!!
                    val lo200k = frame.metrics[4]!!
                    val s2 = frame.channelSamples[2]!!
                    fun halfSwing(range: IntRange): Double {
                        val mn = range.minOf { s2[it] }
                        val mx = range.maxOf { s2[it] }
                        return 0.5 * (mx - mn)
                    }
                    val troughSwing = halfSwing(85..115)
                    val midSwing = halfSwing(185..215)
                    val crestSwing = halfSwing(335..365)

                    assertTrue("Modulation 10kHz should be ±300mV @ 10kHz, got max=${mod10k.maxV}, f=${mod10k.frequencyHz}", mod10k.maxV in 0.27..0.33 && mod10k.frequencyHz in 8500.0..11500.0)
                    assertTrue("Carrier 200kHz should be ±300mV @ 200kHz, got max=${lo200k.maxV}, f=${lo200k.frequencyHz}", lo200k.maxV in 0.27..0.33 && lo200k.frequencyHz in 180e3..220e3)
                    assertTrue("Gilbert Cell AM trough swing should sit ~±0.20V, got $troughSwing", troughSwing in 0.12..0.32)
                    assertTrue("Gilbert Cell AM mid swing should sit ~±0.70V, got $midSwing", midSwing in 0.50..0.90)
                    assertTrue("Gilbert Cell AM crest swing should reach ~±1.20V, got $crestSwing", crestSwing in 1.00..1.38)
                    assertTrue("AM envelope must expand monotonically: trough=$troughSwing, mid=$midSwing, crest=$crestSwing", crestSwing > midSwing * 1.35 && midSwing > troughSwing * 1.8)
                    assertTrue("AM output should stay centered near 0V, got min=${amOut.minV}, max=${amOut.maxV}", kotlin.math.abs(amOut.maxV + amOut.minV) < 0.30)
                    for (p in circuit.probes) {
                        assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, p, frame.channelSamples[p.channelIndex]))
                    }
                    val zeroSupply = circuit.copy(
                        components = circuit.components.map {
                            if (it.id == "v_cc") it.copy(params = mapOf("voltage" to 0.0)) else it
                        }
                    )
                    val zeroFrame = engine.solveCleanWindow(zeroSupply, zeroSupply.defaultTimePerDivSec)!!
                    assertTrue("Unpowered Gilbert Cell must output 0V", zeroFrame.metrics[2]!!.peakToPeakV < 0.01)
                }
                "opamp_integrator" -> {
                    val vin = frame.metrics[1]!!
                    val out = frame.metrics[2]!!
                    assertEquals(2, circuit.probes.size)
                    assertTrue("Opamp integrator output should ramp ~0.9-1.1Vpp, got ${out.peakToPeakV} [${out.minV}, ${out.maxV}]", out.peakToPeakV in 0.85..1.15)
                    assertTrue("Opamp integrator output min should reach ~-0.96V, got ${out.minV}", out.minV in -1.10..-0.80)
                    assertTrue("Opamp integrator output max should sit near 0V (~+0.04V), got ${out.maxV}", out.maxV in -0.10..0.15)
                    assertTrue("Opamp integrator frequency should be ~500 Hz, got ${out.frequencyHz}", out.frequencyHz in 450.0..550.0)
                    assertTrue("Opamp integrator Vin should swing ±1V @ 500 Hz, got [${vin.minV}, ${vin.maxV}] f=${vin.frequencyHz}", vin.maxV > 0.9 && vin.minV < -0.9 && vin.frequencyHz in 450.0..550.0)
                    assertEquals(ProbeSignalShape.SQUARE, classifyProbeSignalShape(circuit, circuit.probes[0], frame.channelSamples[1]))
                    assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, circuit.probes[1], frame.channelSamples[2]))
                }
                "zero_crossing_detector" -> {
                    val vin = frame.metrics[1]!!
                    val pulse = frame.metrics[2]!!
                    val refAnode = frame.metrics[3]!!
                    assertTrue("ZCD Vin default freq should be ~2 Hz, got ${vin.frequencyHz}", vin.frequencyHz in 1.5..2.5)
                    assertTrue("ZCD pulse should reach ~5V, got ${pulse.maxV}", pulse.maxV > 4.5)
                    assertTrue("ZCD pulse should drop near 0V outside crossing, got ${pulse.minV}", pulse.minV < 0.5)
                    assertTrue("ZCD pulse duty should be narrow (<25%), got ${pulse.dutyCyclePercent}%", pulse.dutyCyclePercent < 25.0)
                    assertTrue("Diode window +ref should be ~0.27-0.35V, got ${refAnode.maxV}", refAnode.maxV in 0.25..0.38)
                }
                "precision_halfwave" -> {
                    val vin = frame.metrics[1]!!
                    val vout = frame.metrics[2]!!
                    assertEquals(2, circuit.probes.size)
                    assertTrue("Precision Rectifier Vin should swing ±500mV @ 1kHz, got [${vin.minV}, ${vin.maxV}] f=${vin.frequencyHz}", vin.maxV in 0.45..0.55 && vin.minV in -0.55..-0.45 && vin.frequencyHz in 900.0..1100.0)
                    assertTrue("Precision Rectifier Vout min should clamp near 0V, got ${vout.minV}", vout.minV in -0.03..0.03)
                    assertTrue("Precision Rectifier Vout max should track +500mV, got ${vout.maxV}", vout.maxV in 0.45..0.55)
                    for (p in circuit.probes) {
                        assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, p, frame.channelSamples[p.channelIndex]))
                    }
                }
                "rlc_sine_response" -> {
                    val iRes = frame.metrics[1]!!
                    val iInd = frame.metrics[2]!!
                    val iCap = frame.metrics[3]!!
                    val vIn = frame.metrics[4]!!
                    assertEquals(ProbeMode.CURRENT, iRes.mode)
                    assertEquals(ProbeMode.CURRENT, iInd.mode)
                    assertEquals(ProbeMode.CURRENT, iCap.mode)
                    assertEquals(ProbeMode.VOLTAGE, vIn.mode)
                    assertTrue("RLC Sine default freq should be ~1 kHz, got ${vIn.frequencyHz}", vIn.frequencyHz in 900.0..1100.0)
                    assertTrue("1V / 150Ω sine current peak should be ~6.67 mA, got ${iRes.maxV}", iRes.maxV in 0.0062..0.0071)
                    assertTrue("1V / 150Ω sine current RMS should be ~4.71 mA, got ${iRes.rmsV}", iRes.rmsV in 0.0044..0.0050)
                    assertTrue("Inductor branch (200Ω + 10mH @ 1kHz) peak should be ~4.77 mA, got ${iInd.maxV}", iInd.maxV in 0.0041..0.0054)
                    assertTrue("Capacitor branch (1µF @ 1kHz) peak should be ~6.28 mA, got ${iCap.maxV}", iCap.maxV in 0.0054..0.0072)
                }
                "voltage_multiplier" -> {
                    val vStage1 = frame.metrics[4]!!.maxV
                    val vStage2 = frame.metrics[1]!!.maxV
                    val vStage3 = frame.metrics[3]!!.maxV
                    val vStage4 = frame.metrics[2]!!.maxV
                    assertTrue("Stage 4 should pump > 16V, got $vStage4", vStage4 > 16.0)
                    assertTrue(
                        "Cockcroft-Walton stages must step up monotonically: s1=$vStage1 < s2=$vStage2 < s3=$vStage3 < s4=$vStage4",
                        vStage1 < vStage2 && vStage2 < vStage3 && vStage3 < vStage4
                    )
                }
                "rlc_square_response" -> {
                    val iRes = frame.metrics[1]!!
                    val iCap = frame.metrics[2]!!
                    val iInd = frame.metrics[3]!!
                    val vIn = frame.metrics[4]!!
                    assertEquals(ProbeMode.CURRENT, iRes.mode)
                    assertEquals(ProbeMode.CURRENT, iCap.mode)
                    assertEquals(ProbeMode.CURRENT, iInd.mode)
                    assertEquals(ProbeMode.VOLTAGE, vIn.mode)
                    assertTrue("RLC Square default freq should be ~1 kHz, got ${vIn.frequencyHz}", vIn.frequencyHz in 900.0..1100.0)
                    assertTrue("1V / 200Ω square current peak should be ~5 mA, got ${iRes.maxV}", iRes.maxV in 0.0044..0.0056)
                    assertTrue("100Ω + 1µF capacitor spikes should hit ±8..10.5 mA, got max=${iCap.maxV}, min=${iCap.minV}", iCap.maxV > 0.0080 && iCap.minV < -0.0080)
                    assertTrue("100Ω + 10mH inductor ramp peak should reach ~9.5..10.2 mA, got ${iInd.maxV}", iInd.maxV in 0.0088..0.0105)
                }
                "dff_divider_3stage" -> {
                    val clkFreq = frame.metrics[4]!!.frequencyHz
                    val q0Freq = frame.metrics[1]!!.frequencyHz
                    val q1Freq = frame.metrics[3]!!.frequencyHz
                    val q3Freq = frame.metrics[2]!!.frequencyHz
                    assertTrue("DFF CLK default freq should be ~2 Hz, got $clkFreq", clkFreq in 1.6..2.4)
                    assertTrue("DFF Q0 should be ~1 Hz, got $q0Freq", q0Freq in 0.8..1.25)
                    assertTrue("DFF Q1 should be ~0.5 Hz, got $q1Freq", q1Freq in 0.4..0.65)
                    assertTrue("DFF Q2/Q3 should be ~0.25 Hz, got $q3Freq", q3Freq in 0.18..0.35)
                }
                "rlc_triangle_response" -> {
                    val vCap = frame.metrics[2]!!
                    val vTri = frame.metrics[4]!!
                    val vRes = frame.metrics[1]!!
                    val vInd = frame.metrics[3]!!
                    assertTrue("Triangle Vin should swing 0..1V, got min=${vTri.minV}, max=${vTri.maxV}", vTri.minV < 0.05 && vTri.maxV > 0.95)
                    assertTrue("Triangle freq should be ~1 kHz, got ${vTri.frequencyHz}", vTri.frequencyHz in 850.0..1150.0)
                    assertTrue("V(C) should ramp to ~0.40..0.55V, got ${vCap.maxV}", vCap.maxV in 0.35..0.58)
                    assertTrue("V(R) should respond dynamically, Vpp=${vRes.peakToPeakV}", vRes.peakToPeakV > 0.4)
                    assertTrue("V(L) should respond to slope reversals, Vpp=${vInd.peakToPeakV}", vInd.peakToPeakV > 0.25)
                }
                "pcm_encoding_decoding" -> {
                    val clk = frame.metrics[4]!!
                    val analogIn = frame.metrics[1]!!
                    val dacOut = frame.metrics[2]!!
                    assertTrue("PCM clock should be ~10 kHz, got ${clk.frequencyHz}", clk.frequencyHz in 8500.0..11500.0)
                    assertTrue("Analog two-tone input should span > 6Vpp, got ${analogIn.peakToPeakV}", analogIn.peakToPeakV > 6.0)
                    assertTrue("DAC staircase output should span > 5Vpp, got ${dacOut.peakToPeakV}", dacOut.peakToPeakV > 5.0)
                    assertTrue("7-segment display mask should be populated", frame.sevenSegMasks.containsKey("u_disp"))
                }
                "ook_modulator" -> {
                    val demod = frame.metrics[1]!!
                    val carrier = frame.metrics[2]!!
                    assertTrue("OOK demodulated output should swing rail-to-rail (±5V), got Vpp=${demod.peakToPeakV}", demod.peakToPeakV > 9.0)
                    assertTrue("OOK demod frequency should be ~125 Hz, got ${demod.frequencyHz}", demod.frequencyHz in 105.0..145.0)
                    assertTrue("OOK carrier burst should swing ~±5V, got Vpp=${carrier.peakToPeakV}", carrier.peakToPeakV > 8.0)
                    val samples = frame.channelSamples[2]!!
                    val nearZeroCount = samples.count { kotlin.math.abs(it) < 0.25 }
                    assertTrue("OOK carrier must clamp near 0V during OFF key intervals, nearZeroCount=$nearZeroCount", nearZeroCount > 150)
                }
                "colpitts_oscillator" -> {
                    val rfOut = frame.metrics[4]!!
                    assertTrue("Colpitts collector should oscillate > 2.5Vpp, got Vpp=${rfOut.peakToPeakV} (min=${rfOut.minV}, max=${rfOut.maxV})", rfOut.peakToPeakV > 2.5)
                    assertTrue("Colpitts frequency should be ~45..65 MHz, got ${rfOut.frequencyHz / 1e6} MHz", rfOut.frequencyHz in 42e6..66e6)
                }
                "digital_modulation_techniques" -> {
                    val ask = frame.metrics[1]!!
                    val bpsk = frame.metrics[2]!!
                    val fsk = frame.metrics[3]!!
                    val key = frame.metrics[4]!!
                    assertTrue("Keying pulse should swing 0..4V @ ~125Hz, got Vpp=${key.peakToPeakV}, f=${key.frequencyHz}", key.peakToPeakV > 3.5 && key.frequencyHz in 105.0..145.0)
                    assertTrue("ASK output should swing ~±4.8V during mark, got Vpp=${ask.peakToPeakV}", ask.peakToPeakV > 8.5)
                    val askNearZero = frame.channelSamples[1]!!.count { kotlin.math.abs(it) < 0.25 }
                    assertTrue("ASK output must mute near 0V during space interval, nearZero=$askNearZero", askNearZero > 140)
                    assertTrue("BPSK output should reach ~±4.8V @ ~2kHz, got max=${bpsk.maxV}, min=${bpsk.minV}, rms=${bpsk.rmsV}", bpsk.maxV in 4.4..5.05 && bpsk.minV in -5.05..-4.4 && bpsk.rmsV > 3.1)
                    assertTrue("FSK output should swing ~±4.8V continuously, got Vpp=${fsk.peakToPeakV}, rms=${fsk.rmsV}", fsk.peakToPeakV > 8.8 && fsk.rmsV > 3.1)
                    assertEquals(ProbeSignalShape.SQUARE, classifyProbeSignalShape(circuit, circuit.probes.first { it.channelIndex == 4 }, frame.channelSamples[4]))
                    assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, circuit.probes.first { it.channelIndex == 1 }, frame.channelSamples[1]))
                    assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, circuit.probes.first { it.channelIndex == 2 }, frame.channelSamples[2]))
                    assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, circuit.probes.first { it.channelIndex == 3 }, frame.channelSamples[3]))
                }
                "gilbert_multiplier_bjt" -> {
                    val mod10k = frame.metrics[1]!!
                    val lo200k = frame.metrics[3]!!
                    val diffOut = frame.metrics[4]!!
                    assertTrue("Modulation 10kHz input should be ±300mV @ ~10kHz, got max=${mod10k.maxV}, f=${mod10k.frequencyHz}", mod10k.maxV in 0.27..0.33 && mod10k.frequencyHz in 8500.0..11500.0)
                    assertTrue("Carrier 200kHz input should be ±300mV @ ~200kHz, got max=${lo200k.maxV}, f=${lo200k.frequencyHz}", lo200k.maxV in 0.27..0.33 && lo200k.frequencyHz in 180e3..220e3)
                    assertTrue("Gilbert differential DSB-SC output must swing > 1.2Vpp, got Vpp=${diffOut.peakToPeakV} (min=${diffOut.minV}, max=${diffOut.maxV})", diffOut.peakToPeakV > 1.2)
                    for (p in circuit.probes) {
                        assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, p, frame.channelSamples[p.channelIndex]))
                    }
                }
                "precision_rectifier_hf" -> {
                    val vin = frame.metrics[1]!!
                    val vout = frame.metrics[2]!!
                    assertTrue("Input 1kHz 100mV should swing ±100mV, got max=${vin.maxV}, min=${vin.minV}, f=${vin.frequencyHz}", vin.maxV in 0.085..0.115 && vin.minV in -0.115..-0.085 && vin.frequencyHz in 850.0..1150.0)
                    assertTrue("Rectified output min should clamp near 0V, got ${vout.minV}", vout.minV >= -0.025)
                    assertTrue("Rectified output max should track ~100mV, got ${vout.maxV}", vout.maxV in 0.08..0.115)
                }
                "zero_crossing_window_500hz" -> {
                    val vin = frame.metrics[1]!!
                    val pulse = frame.metrics[2]!!
                    assertTrue("Input 500Hz ±3V should swing ±3V @ ~500Hz, got max=${vin.maxV}, min=${vin.minV}, f=${vin.frequencyHz}", vin.maxV > 2.8 && vin.minV < -2.8 && vin.frequencyHz in 420.0..580.0)
                    assertTrue("ZCD pulse should reach ~5V at zero crossings, got max=${pulse.maxV}", pulse.maxV > 4.5)
                    assertTrue("ZCD pulse should drop to 0V outside window, got min=${pulse.minV}", pulse.minV < 0.2)
                    assertTrue("ZCD pulse duty should be narrow (<25%), got ${pulse.dutyCyclePercent}%", pulse.dutyCyclePercent < 25.0)
                    assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, circuit.probes.first { it.channelIndex == 1 }, frame.channelSamples[1]))
                    assertEquals(ProbeSignalShape.SQUARE, classifyProbeSignalShape(circuit, circuit.probes.first { it.channelIndex == 2 }, frame.channelSamples[2]))
                }
                "rgb_led_control" -> {
                    val blue = frame.metrics[4]!!
                    val green = frame.metrics[1]!!
                    val red = frame.metrics[2]!!
                    assertTrue("RGB stacked lanes flag must be enabled", circuit.isStackedLanes)
                    assertTrue("Blue PWM should be ~1 kHz 0..5V, got f=${blue.frequencyHz}, max=${blue.maxV}", blue.frequencyHz in 850.0..1150.0 && blue.maxV > 4.8 && blue.minV < 0.2)
                    assertTrue("Green PWM should be ~500 Hz 0..5V, got f=${green.frequencyHz}, max=${green.maxV}", green.frequencyHz in 420.0..580.0 && green.maxV > 4.8)
                    assertTrue("Red PWM should be ~250 Hz 0..5V, got f=${red.frequencyHz}, max=${red.maxV}", red.frequencyHz in 200.0..300.0 && red.maxV > 4.8)
                }
                "window_comparator" -> {
                    val vRefHigh = frame.metrics[2]!!
                    val vIn = frame.metrics[4]!!
                    val outHigh = frame.metrics[1]!!
                    val outLow = frame.metrics[3]!!
                    assertFalse("Window comparator uses shared Y-axis", circuit.isStackedLanes)
                    assertTrue("Upper threshold tap should be 9.33V, got ${vRefHigh.maxV}", vRefHigh.maxV in 9.2..9.45)
                    assertTrue("Input sine should swing ±12V @ 1kHz, got [${vIn.minV}, ${vIn.maxV}]", vIn.maxV > 11.4 && vIn.minV < -11.4)
                    assertTrue("Upper comparator should pulse ~0..14V, got [${outHigh.minV}, ${outHigh.maxV}]", outHigh.maxV > 13.5 && outHigh.minV < 0.2)
                    assertTrue("Lower comparator should pulse ~0..14V, got [${outLow.minV}, ${outLow.maxV}]", outLow.maxV > 13.5 && outLow.minV < 0.2)
                }
                "sallen_key_lowpass" -> {
                    val vin = frame.metrics[1]!!
                    val vout = frame.metrics[2]!!
                    assertTrue("Noisy input should reach ~±1.1V, got [${vin.minV}, ${vin.maxV}]", vin.maxV in 1.0..1.18 && vin.minV in -1.18..-1.0)
                    assertTrue("Filtered 644 Hz output should be attenuated smoothly (<0.95V), got max=${vout.maxV}", vout.maxV in 0.65..0.95)
                }
                "summing_amplifier" -> {
                    val v50 = frame.metrics[4]!!
                    val v100 = frame.metrics[1]!!
                    val v200 = frame.metrics[3]!!
                    val vSum = frame.metrics[2]!!
                    assertTrue("Summing amp uses stacked lanes", circuit.isStackedLanes)
                    assertTrue("50 Hz channel should be ±2.2V, got ${v50.maxV}", v50.maxV in 2.05..2.35)
                    assertTrue("100 Hz channel should be ±2.2V, got ${v100.maxV}", v100.maxV in 2.05..2.35)
                    assertTrue("200 Hz channel should be ±2.2V, got ${v200.maxV}", v200.maxV in 2.05..2.35)
                    assertTrue("Summed output should peak ~4.7..5.1V, got max=${vSum.maxV}, rms=${vSum.rmsV}", vSum.maxV in 4.5..5.2 && vSum.rmsV in 2.4..3.0)
                }
                "instrumentation_amplifier" -> {
                    val v2 = frame.metrics[1]!!
                    val v1 = frame.metrics[3]!!
                    val vOut = frame.metrics[2]!!
                    assertTrue("INA V2 should be ±1V, got ${v2.maxV}", v2.maxV in 0.92..1.08)
                    assertTrue("INA V1 should be ±3V, got ${v1.maxV}", v1.maxV in 2.85..3.15)
                    assertTrue("INA differential 5x output should be ±10V, got [${vOut.minV}, ${vOut.maxV}]", vOut.maxV in 9.5..10.5 && vOut.minV in -10.5..-9.5)
                }
                "psk_mod_demod" -> {
                    val vData = frame.metrics[4]!!
                    val vDemod = frame.metrics[1]!!
                    val vSync = frame.metrics[3]!!
                    val vBpsk = frame.metrics[2]!!
                    assertTrue("PSK uses stacked lanes", circuit.isStackedLanes)
                    assertTrue("PSK data should toggle 0..10V, got [${vData.minV}, ${vData.maxV}]", vData.maxV > 9.5 && vData.minV < 0.5)
                    assertTrue("PSK carrier should swing ±5V, got Vpp=${vBpsk.peakToPeakV}", vBpsk.peakToPeakV > 8.5)
                    assertTrue("PSK sync sum must burst during mark & mute during space, Vpp=${vSync.peakToPeakV}", vSync.peakToPeakV > 12.0)
                    assertTrue("PSK demodulated output must recover positive pulse > 5V, got max=${vDemod.maxV}, min=${vDemod.minV}", vDemod.maxV > 5.0 && vDemod.minV < 0.8)
                }
                "bjt_amplifier" -> {
                    val vin = frame.metrics[1]!!
                    val vout = frame.metrics[2]!!
                    assertFalse("BJT Amplifier uses shared Y-axis", circuit.isStackedLanes)
                    assertTrue("Vin should be ±1V @ 100 Hz, got max=${vin.maxV}, min=${vin.minV}, f=${vin.frequencyHz}", vin.maxV in 0.95..1.05 && vin.minV in -1.05..-0.95 && vin.frequencyHz in 90.0..110.0)
                    assertTrue("BJT Vout should amplify to ~±2.0..2.6V centered at 0V, got [${vout.minV}, ${vout.maxV}]", vout.maxV in 1.9..2.6 && vout.minV in -2.6..-1.9 && kotlin.math.abs(vout.maxV + vout.minV) < 0.25)
                    // Verify 180-degree inverting phase between Vin and Vout
                    val s1 = frame.channelSamples[1]!!
                    val s2 = frame.channelSamples[2]!!
                    val dotProd = s1.indices.sumOf { s1[it] * s2[it] }
                    assertTrue("Common-emitter BJT output must be inverted (negative correlation), dot=$dotProd", dotProd < -50.0)
                    assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, circuit.probes[0], s1))
                    assertEquals(ProbeSignalShape.SINE, classifyProbeSignalShape(circuit, circuit.probes[1], s2))
                }
                "voltage_doubler" -> {
                    val vin = frame.metrics[1]!!
                    val vout = frame.metrics[2]!!
                    assertFalse("Voltage Doubler uses shared Y-axis", circuit.isStackedLanes)
                    assertTrue("Vin should be ±10V @ 100 Hz, got [${vin.minV}, ${vin.maxV}] f=${vin.frequencyHz}", vin.maxV in 9.5..10.5 && vin.minV in -10.5..-9.5 && vin.frequencyHz in 90.0..110.0)
                    assertTrue("Doubled Vout should ramp from ~0V to >17.5V, got min=${vout.minV}, max=${vout.maxV}", vout.minV < 1.5 && vout.maxV in 17.5..19.5)
                    assertTrue("Doubled Vout final steady DC should exceed 18.0V, got ${vout.currentV}", vout.currentV in 17.8..19.5)
                }
                "boost_converter" -> {
                    val vpwm = frame.metrics[4]!!
                    val vdc = frame.metrics[1]!!
                    val vout = frame.metrics[2]!!
                    assertFalse("Boost converter uses shared Y-axis", circuit.isStackedLanes)
                    assertTrue("PWM gate should switch 0..10V @ 50 kHz, got [${vpwm.minV}, ${vpwm.maxV}] f=${vpwm.frequencyHz}", vpwm.maxV > 9.8 && vpwm.minV < 0.2 && vpwm.frequencyHz in 47e3..53e3)
                    assertTrue("Input DC should be 5V, got [${vdc.minV}, ${vdc.maxV}]", vdc.minV in 4.95..5.05 && vdc.maxV in 4.95..5.05)
                    assertTrue("Boost Vout should start near 4.3-4.5V and step up past 11V, got min=${vout.minV}, max=${vout.maxV}", vout.minV in 4.1..4.7 && vout.maxV in 11.0..16.0)
                    assertEquals(ProbeSignalShape.SQUARE, classifyProbeSignalShape(circuit, circuit.probes.first { it.channelIndex == 4 }, frame.channelSamples[4]))
                    assertEquals(ProbeSignalShape.DC, classifyProbeSignalShape(circuit, circuit.probes.first { it.channelIndex == 1 }, frame.channelSamples[1]))
                    assertEquals(ProbeSignalShape.DC, classifyProbeSignalShape(circuit, circuit.probes.first { it.channelIndex == 2 }, frame.channelSamples[2]))
                }
                "pwm_generator" -> {
                    val vmod = frame.metrics[1]!!
                    val vpwm = frame.metrics[2]!!
                    assertFalse("PWM Generator uses shared Y-axis", circuit.isStackedLanes)
                    assertTrue("Mod sine should swing 2.5..5.0V, got min=${vmod.minV}, max=${vmod.maxV}", vmod.minV in 2.45..2.60 && vmod.maxV in 4.90..5.05)
                    assertTrue("PWM output should toggle 0..5V, got [${vpwm.minV}, ${vpwm.maxV}]", vpwm.maxV > 4.8 && vpwm.minV < 0.2)
                    val s2 = frame.channelSamples[2]!!
                    val firstQuarterHigh = (0 until 100).count { s2[it] > 2.5 }
                    val crestQuarterHigh = (250 until 350).count { s2[it] > 2.5 }
                    assertTrue("PWM duty must widen near sine crest: start=$firstQuarterHigh, crest=$crestQuarterHigh", crestQuarterHigh > firstQuarterHigh + 25)

                    fun analyzePwm(samples: DoubleArray): Pair<Int, Int> {
                        var fallingEdges = 0
                        var curHighRun = 0
                        var maxHighRun = 0
                        for (idx in samples.indices) {
                            if (samples[idx] > 2.5) {
                                curHighRun++
                                if (curHighRun > maxHighRun) maxHighRun = curHighRun
                            } else {
                                if (idx > 0 && samples[idx - 1] > 2.5) fallingEdges++
                                curHighRun = 0
                            }
                        }
                        return fallingEdges to maxHighRun
                    }

                    val (edges0, maxHigh0) = analyzePwm(s2)
                    assertTrue("PWM window should preserve narrow notches (>=15 pulses), got edges=$edges0, maxHighRun=$maxHigh0", edges0 >= 15 && maxHigh0 <= 65)

                    // Also advance live simulation to verify scrolling phase shifts don't drop narrow notches
                    var liveFrame = frame
                    repeat(5) {
                        liveFrame = engine.stepSimulation(circuit, circuit.defaultTimePerDivSec, isRunning = true)!!
                        val (liveEdges, liveMaxHigh) = analyzePwm(liveFrame.channelSamples[2]!!)
                        assertTrue("Live PWM must not collapse into wide flat HIGH plateau: edges=$liveEdges, maxHighRun=$liveMaxHigh", liveEdges >= 14 && liveMaxHigh <= 75)
                    }
                }
            }

            // 5. Disconnecting any wire from non-GND component must break DRC & halt SPICE
            val brokenCircuit = circuit.copy(wires = circuit.wires.drop(1))
            val brokenDrc = DrcEngine.analyze(brokenCircuit)
            assertFalse("${circuit.id}: dropping a wire should fail DRC", brokenDrc.isPass)
            assertEquals("${circuit.id}: SPICE must refuse invalid wiring", null, engine.solveCleanWindow(brokenCircuit, brokenCircuit.defaultTimePerDivSec))
        }
    }

    @Test
    fun led555OscillatesWithRealisticCapRamp() {
        val c555 = CircuitDefinition(
            id = "led_flasher_555",
            name = "LED Flasher",
            subtitle = "555 Timer",
            schematicSubtitle = "Circuit Schematic",
            category = CircuitCategory.TIMERS_OSCILLATORS,
            heroMetricTitle = "Output Frequency",
            heroSubLabel = "Astable",
            badgeTop = "555",
            badgeBottom = "ACTIVE",
            defaultTimePerDivSec = 0.005,
            components = listOf(
                CircuitComponent("vcc", ComponentType.VOLTAGE_DC, "5V", 1, 6, 0, mapOf("voltage" to 5.0)),
                CircuitComponent("r1", ComponentType.RESISTOR, "290Ω", 5, 2, 0, mapOf("resistance" to 290.0)),
                CircuitComponent("r2", ComponentType.RESISTOR, "290Ω", 5, 5, 90, mapOf("resistance" to 290.0)),
                CircuitComponent("c1", ComponentType.CAPACITOR, "5µF", 5, 10, 90, mapOf("capacitance" to 5e-6)),
                CircuitComponent("u1", ComponentType.TIMER_555, "555", 10, 6, 0),
                CircuitComponent("d1", ComponentType.LED, "LED1", 15, 6, 90),
                CircuitComponent("r3", ComponentType.RESISTOR, "100Ω", 15, 10, 90, mapOf("resistance" to 100.0)),
                CircuitComponent("gnd1", ComponentType.GROUND, "GND", 10, 13, 0)
            ),
            wires = listOf(
                WireSegment("w1", "vcc", "pos", "u1", "vcc"),
                WireSegment("w2", "u1", "vcc", "u1", "rst"),
                WireSegment("w3", "u1", "vcc", "r1", "p1"),
                WireSegment("w4", "r1", "p2", "u1", "dis"),
                WireSegment("w5", "u1", "dis", "r2", "p1"),
                WireSegment("w6", "r2", "p2", "u1", "thr"),
                WireSegment("w7", "u1", "thr", "u1", "trig"),
                WireSegment("w8", "u1", "trig", "c1", "p1"),
                WireSegment("w9", "u1", "out", "d1", "anode"),
                WireSegment("w10", "d1", "cathode", "r3", "p1"),
                WireSegment("w11", "vcc", "neg", "gnd1", "gnd"),
                WireSegment("w12", "c1", "p2", "gnd1", "gnd"),
                WireSegment("w13", "u1", "gnd", "gnd1", "gnd"),
                WireSegment("w14", "r3", "p2", "gnd1", "gnd")
            ),
            probes = listOf(
                ProbeChannel(1, "CH1: Out", "u1", "out"),
                ProbeChannel(2, "CH2: Cap", "c1", "p1")
            )
        )

        val drc = DrcEngine.analyze(c555)
        assertTrue("555 circuit should pass DRC", drc.isPass)

        val engine = SpiceEngine()
        val frame = engine.solveCleanWindow(c555, c555.defaultTimePerDivSec)!!
        val outMetrics = frame.metrics[1]!!
        val capMetrics = frame.metrics[2]!!

        assertTrue("555 output should oscillate, Vpp=${outMetrics.peakToPeakV}", outMetrics.peakToPeakV > 3.0)
        assertTrue("555 cap should ramp between ~1.6V and ~3.3V, Vpp=${capMetrics.peakToPeakV}", capMetrics.peakToPeakV > 1.0)
        assertTrue("555 frequency should be ~300-400 Hz, got ${outMetrics.frequencyHz}", outMetrics.frequencyHz in 220.0..480.0)
    }

    @Test
    fun dffDividerProducesDivideBy2_4_8Frequencies() {
        val dff = CircuitDefinition(
            id = "dff_divider_3stage",
            name = "DFF Divider",
            subtitle = "Digital Logic",
            schematicSubtitle = "3-Stage DFF",
            category = CircuitCategory.DIGITAL_SEQUENTIAL,
            heroMetricTitle = "Divided Output",
            heroSubLabel = "Stages 3",
            badgeTop = "f/8",
            badgeBottom = "1st",
            defaultTimePerDivSec = 0.005,
            isDigitalTimeline = true,
            components = listOf(
                CircuitComponent("v_clk", ComponentType.VOLTAGE_PULSE, "1kHz", 1, 5, 0, mapOf("frequency" to 1000.0, "dutyCycle" to 0.5, "vLow" to 0.0, "vHigh" to 4.0)),
                CircuitComponent("u1", ComponentType.DFF, "DFF1", 5, 5, 0, mapOf("vHigh" to 4.0, "vLow" to 0.0)),
                CircuitComponent("u2", ComponentType.DFF, "DFF2", 10, 5, 0, mapOf("vHigh" to 4.0, "vLow" to 0.0)),
                CircuitComponent("u3", ComponentType.DFF, "DFF3", 15, 5, 0, mapOf("vHigh" to 4.0, "vLow" to 0.0)),
                CircuitComponent("gnd1", ComponentType.GROUND, "GND", 1, 9, 0)
            ),
            wires = listOf(
                WireSegment("w1", "v_clk", "pos", "u1", "clk"),
                WireSegment("w2", "u1", "qbar", "u1", "d"),
                WireSegment("w3", "u1", "q", "u2", "clk"),
                WireSegment("w4", "u2", "qbar", "u2", "d"),
                WireSegment("w5", "u2", "q", "u3", "clk"),
                WireSegment("w6", "u3", "qbar", "u3", "d"),
                WireSegment("w7", "v_clk", "neg", "gnd1", "gnd")
            ),
            probes = listOf(
                ProbeChannel(4, "CLK", "v_clk", "pos", true),
                ProbeChannel(1, "Q0", "u1", "q", true),
                ProbeChannel(3, "Q1", "u2", "q", true),
                ProbeChannel(2, "Q3", "u3", "q", true)
            )
        )

        val engine = SpiceEngine()
        val frame = engine.solveCleanWindow(dff, dff.defaultTimePerDivSec)!!
        val clkFreq = frame.metrics[4]?.frequencyHz ?: 0.0
        val q0Freq = frame.metrics[1]?.frequencyHz ?: 0.0
        val q1Freq = frame.metrics[3]?.frequencyHz ?: 0.0
        val q3Freq = frame.metrics[2]?.frequencyHz ?: 0.0

        assertTrue("Expected CLK ~1000 Hz, got $clkFreq", clkFreq in 800.0..1200.0)
        assertTrue("Expected Q0 ~500 Hz, got $q0Freq", q0Freq in 400.0..600.0)
        assertTrue("Expected Q1 ~250 Hz, got $q1Freq", q1Freq in 180.0..320.0)
        assertTrue("Expected Q3 ~125 Hz, got $q3Freq", q3Freq in 80.0..170.0)
    }

    @Test
    fun precisionRectifierEliminatesNegativeHalfCycle() {
        val rect = CircuitDefinition(
            id = "precision_halfwave",
            name = "Precision Rectifier",
            subtitle = "Op-Amp",
            schematicSubtitle = "Halfwave",
            category = CircuitCategory.ANALOG_OPAMP,
            heroMetricTitle = "Zero-Drop",
            heroSubLabel = "Rectifier",
            badgeTop = "CH1",
            badgeBottom = "RECT",
            defaultTimePerDivSec = 0.002,
            components = listOf(
                CircuitComponent("v_in", ComponentType.VOLTAGE_AC, "500Hz", 2, 5, 0, mapOf("amplitude" to 2.0, "frequency" to 500.0)),
                CircuitComponent("r1", ComponentType.RESISTOR, "1kΩ", 5, 4, 0, mapOf("resistance" to 1000.0)),
                CircuitComponent("u1", ComponentType.OPAMP, "OPA1", 9, 5, 0, mapOf("railPos" to 6.0, "railNeg" to -6.0)),
                CircuitComponent("d1", ComponentType.DIODE, "1N4148", 13, 5, 0),
                CircuitComponent("r_load", ComponentType.RESISTOR, "4.7kΩ", 16, 8, 90, mapOf("resistance" to 4700.0)),
                CircuitComponent("gnd1", ComponentType.GROUND, "GND", 10, 11, 0)
            ),
            wires = listOf(
                WireSegment("w1", "v_in", "pos", "r1", "p1"),
                WireSegment("w2", "r1", "p2", "u1", "nonInv"),
                WireSegment("w3", "u1", "out", "d1", "anode"),
                WireSegment("w4", "d1", "cathode", "u1", "inv"),
                WireSegment("w5", "d1", "cathode", "r_load", "p1"),
                WireSegment("w6", "v_in", "neg", "gnd1", "gnd"),
                WireSegment("w7", "r_load", "p2", "gnd1", "gnd")
            ),
            probes = listOf(
                ProbeChannel(1, "CH1: Vout", "d1", "cathode"),
                ProbeChannel(2, "CH2: Vin", "v_in", "pos"),
                ProbeChannel(3, "CH3: OpOut", "u1", "out")
            )
        )

        val engine = SpiceEngine()
        val frame = engine.solveCleanWindow(rect, rect.defaultTimePerDivSec)!!
        val voutMetrics = frame.metrics[1]!!
        assertEquals(SpiceEngine.BUFFER_SIZE, frame.timeSamples.size)
        assertTrue("Rectified min should stay near 0V, got ${voutMetrics.minV}", voutMetrics.minV >= -0.15)
        assertTrue("Rectified max should reach ~2.0V, got ${voutMetrics.maxV}", voutMetrics.maxV >= 1.7)
    }

    @Test
    fun opAmpZeroCrossingDetectorSwingsRailToRail() {
        val zcd = CircuitDefinition(
            id = "zero_crossing_detector",
            name = "Zero Crossing",
            subtitle = "Analog",
            schematicSubtitle = "Comparator",
            category = CircuitCategory.ANALOG_OPAMP,
            heroMetricTitle = "Switch",
            heroSubLabel = "Comparator",
            badgeTop = "CH1",
            badgeBottom = "COMP",
            defaultTimePerDivSec = 0.002,
            components = listOf(
                CircuitComponent("v_in", ComponentType.VOLTAGE_AC, "500Hz", 2, 5, 0, mapOf("amplitude" to 2.5, "frequency" to 500.0)),
                CircuitComponent("r_in", ComponentType.RESISTOR, "1kΩ", 5, 4, 0, mapOf("resistance" to 1000.0)),
                CircuitComponent("u1", ComponentType.OPAMP, "LM358", 9, 5, 0, mapOf("railPos" to 5.0, "railNeg" to -5.0)),
                CircuitComponent("r_load", ComponentType.RESISTOR, "10kΩ", 14, 7, 90, mapOf("resistance" to 10000.0)),
                CircuitComponent("gnd1", ComponentType.GROUND, "GND", 9, 10, 0)
            ),
            wires = listOf(
                WireSegment("w1", "v_in", "pos", "r_in", "p1"),
                WireSegment("w2", "r_in", "p2", "u1", "nonInv"),
                WireSegment("w3", "u1", "inv", "gnd1", "gnd"),
                WireSegment("w4", "u1", "out", "r_load", "p1"),
                WireSegment("w5", "v_in", "neg", "gnd1", "gnd"),
                WireSegment("w6", "r_load", "p2", "gnd1", "gnd")
            ),
            probes = listOf(
                ProbeChannel(1, "CH1: Vout", "u1", "out")
            )
        )

        val drc = DrcEngine.analyze(zcd)
        assertTrue("Open-loop ZCD should report feedback warning", drc.issues.any { it.id == "drc_opamp_open_loop_u1" })

        val engine = SpiceEngine()
        val frame = engine.solveCleanWindow(zcd, zcd.defaultTimePerDivSec)!!
        val out = frame.metrics[1]!!
        assertTrue("Comparator output should swing near +-5V, got Vpp=${out.peakToPeakV}", out.peakToPeakV > 8.5)
    }

    @Test
    fun spiceRefusesToSimulateWhenWiringIsInvalid() {
        val broken = CircuitDefinition(
            id = "broken",
            name = "Broken",
            subtitle = "Test",
            schematicSubtitle = "Test",
            category = CircuitCategory.CUSTOM,
            heroMetricTitle = "Test",
            heroSubLabel = "Test",
            badgeTop = "CH1",
            badgeBottom = "ERR",
            defaultTimePerDivSec = 0.001,
            components = listOf(
                CircuitComponent("v1", ComponentType.VOLTAGE_DC, "V1", 1, 1, 0, mapOf("voltage" to 5.0)),
                CircuitComponent("r1", ComponentType.RESISTOR, "R1", 5, 1, 0, mapOf("resistance" to 1000.0)),
                CircuitComponent("u1", ComponentType.OPAMP, "U1", 8, 5, 0)
            ),
            wires = listOf(
                WireSegment("w1", "v1", "pos", "v1", "neg")
            ),
            probes = emptyList()
        )

        val report = DrcEngine.analyze(broken)
        assertFalse(report.isPass)
        assertTrue(report.issues.any { it.id == "drc_no_gnd" && it.severity == DrcSeverity.ERROR })
        assertTrue(report.issues.any { it.id == "drc_short_v1" && it.severity == DrcSeverity.ERROR })
        assertTrue(report.issues.any { it.id == "drc_no_probe" && it.severity == DrcSeverity.ERROR })
        assertTrue(report.issues.any { it.id.startsWith("drc_float_r1") && it.severity == DrcSeverity.ERROR })

        val engine = SpiceEngine()
        val blockedFrame = engine.solveCleanWindow(broken, 0.001)
        assertEquals(null, blockedFrame)
    }

    @Test
    fun unpowered555WithZeroVoltSupplyProducesZeroOutput() {
        val unpowered555 = CircuitDefinition(
            id = "unpowered_555",
            name = "555 0V",
            subtitle = "Test",
            schematicSubtitle = "Test",
            category = CircuitCategory.TIMERS_OSCILLATORS,
            heroMetricTitle = "Test",
            heroSubLabel = "Test",
            badgeTop = "555",
            badgeBottom = "OFF",
            defaultTimePerDivSec = 0.005,
            components = listOf(
                CircuitComponent("vcc", ComponentType.VOLTAGE_DC, "0V", 1, 6, 0, mapOf("voltage" to 0.0)),
                CircuitComponent("r1", ComponentType.RESISTOR, "290Ω", 4, 3, 90, mapOf("resistance" to 290.0)),
                CircuitComponent("r2", ComponentType.RESISTOR, "290Ω", 4, 7, 90, mapOf("resistance" to 290.0)),
                CircuitComponent("c1", ComponentType.CAPACITOR, "5µF", 4, 11, 90, mapOf("capacitance" to 5e-6)),
                CircuitComponent("u1", ComponentType.TIMER_555, "555", 10, 6, 0),
                CircuitComponent("gnd1", ComponentType.GROUND, "GND", 10, 14, 0)
            ),
            wires = listOf(
                WireSegment("w1", "vcc", "pos", "u1", "vcc"),
                WireSegment("w2", "u1", "vcc", "u1", "rst"),
                WireSegment("w3", "vcc", "pos", "r1", "p1"),
                WireSegment("w4", "r1", "p2", "u1", "dis"),
                WireSegment("w5", "r1", "p2", "r2", "p1"),
                WireSegment("w6", "r2", "p2", "u1", "thr"),
                WireSegment("w7", "u1", "thr", "u1", "trig"),
                WireSegment("w8", "r2", "p2", "c1", "p1"),
                WireSegment("w9", "u1", "out", "u1", "out"),
                WireSegment("w11", "vcc", "neg", "gnd1", "gnd"),
                WireSegment("w12", "c1", "p2", "gnd1", "gnd"),
                WireSegment("w13", "u1", "gnd", "gnd1", "gnd")
            ),
            probes = listOf(ProbeChannel(1, "CH1: Out", "u1", "out"))
        )

        val engine = SpiceEngine()
        val frame = engine.solveCleanWindow(unpowered555, 0.005)!!
        assertTrue("0V supplied 555 must not oscillate", frame.metrics[1]!!.peakToPeakV < 0.01)
    }

    @Suppress("UNCHECKED_CAST")
    private fun mapToCircuit(cMap: Map<*, *>): CircuitDefinition {
        val comps = (cMap["components"] as List<Map<*, *>>).map { cm ->
            val rawParams = (cm["params"] as? Map<*, *>) ?: emptyMap<Any, Any>()
            val params = rawParams.entries.associate { (k, v) -> k.toString() to (v as Number).toDouble() }
            CircuitComponent(
                id = cm["id"].toString(),
                type = ComponentType.valueOf(cm["type"].toString()),
                label = cm["label"].toString(),
                gridX = (cm["gridX"] as Number).toInt(),
                gridY = (cm["gridY"] as Number).toInt(),
                rotation = (cm["rotation"] as? Number)?.toInt() ?: 0,
                params = params
            )
        }
        val wires = (cMap["wires"] as List<Map<*, *>>).map { wm ->
            val wps = (wm["waypoints"] as? List<Map<*, *>>)?.map {
                GridPoint((it["x"] as Number).toInt(), (it["y"] as Number).toInt())
            } ?: emptyList()
            WireSegment(
                id = wm["id"].toString(),
                fromCompId = wm["fromCompId"].toString(),
                fromPin = wm["fromPin"].toString(),
                toCompId = wm["toCompId"].toString(),
                toPin = wm["toPin"].toString(),
                waypoints = wps
            )
        }
        val probes = (cMap["probes"] as List<Map<*, *>>).map { pm ->
            val modeStr = pm["mode"]?.toString() ?: "VOLTAGE"
            ProbeChannel(
                channelIndex = (pm["channelIndex"] as Number).toInt(),
                name = pm["name"].toString(),
                targetCompId = pm["targetCompId"].toString(),
                targetPin = pm["targetPin"].toString(),
                isDigitalLane = (pm["isDigitalLane"] as? Boolean) ?: false,
                mode = ProbeMode.valueOf(modeStr)
            )
        }
        return CircuitDefinition(
            id = cMap["id"].toString(),
            name = cMap["name"].toString(),
            subtitle = cMap["subtitle"].toString(),
            schematicSubtitle = cMap["schematicSubtitle"].toString(),
            category = CircuitCategory.valueOf(cMap["category"].toString()),
            heroMetricTitle = cMap["heroMetricTitle"].toString(),
            heroSubLabel = cMap["heroSubLabel"].toString(),
            badgeTop = cMap["badgeTop"].toString(),
            badgeBottom = cMap["badgeBottom"].toString(),
            defaultTimePerDivSec = (cMap["defaultTimePerDivSec"] as Number).toDouble(),
            isDigitalTimeline = (cMap["isDigitalTimeline"] as? Boolean) ?: false,
            isStackedLanes = (cMap["isStackedLanes"] as? Boolean) ?: false,
            components = comps,
            wires = wires,
            probes = probes
        )
    }

    /** Minimal dependency-free JSON parser for pure JVM testing without Android org.json stubs. */
    private object SimpleJson {
        fun parse(src: String): Any? {
            val state = Parser(src)
            return state.readValue()
        }

        private class Parser(private val s: String) {
            private var i = 0
            private fun skipWs() {
                while (i < s.length && s[i].isWhitespace()) i++
            }
            fun readValue(): Any? {
                skipWs()
                return when (s[i]) {
                    '{' -> readObject()
                    '[' -> readArray()
                    '"' -> readString()
                    't', 'f' -> readBool()
                    'n' -> { i += 4; null }
                    else -> readNumber()
                }
            }
            private fun readObject(): Map<String, Any?> {
                i++ // '{'
                val map = LinkedHashMap<String, Any?>()
                skipWs()
                if (s[i] == '}') { i++; return map }
                while (i < s.length) {
                    skipWs()
                    val key = readString()
                    skipWs()
                    i++ // ':'
                    val valObj = readValue()
                    map[key] = valObj
                    skipWs()
                    if (s[i] == ',') i++ else if (s[i] == '}') { i++; break }
                }
                return map
            }
            private fun readArray(): List<Any?> {
                i++ // '['
                val list = ArrayList<Any?>()
                skipWs()
                if (s[i] == ']') { i++; return list }
                while (i < s.length) {
                    list.add(readValue())
                    skipWs()
                    if (s[i] == ',') i++ else if (s[i] == ']') { i++; break }
                }
                return list
            }
            private fun readString(): String {
                i++ // '"'
                val sb = StringBuilder()
                while (i < s.length && s[i] != '"') {
                    if (s[i] == '\\') {
                        i++
                        when (s[i]) {
                            'u' -> { sb.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                            'n' -> sb.append('\n')
                            else -> sb.append(s[i])
                        }
                    } else sb.append(s[i])
                    i++
                }
                i++ // '"'
                return sb.toString()
            }
            private fun readBool(): Boolean = if (s.startsWith("true", i)) { i += 4; true } else { i += 5; false }
            private fun readNumber(): Number {
                val start = i
                while (i < s.length && s[i] in "-0123456789.eE+") i++
                val str = s.substring(start, i)
                return if ('.' in str || 'e' in str || 'E' in str) str.toDouble() else str.toLong()
            }
        }
    }
}
