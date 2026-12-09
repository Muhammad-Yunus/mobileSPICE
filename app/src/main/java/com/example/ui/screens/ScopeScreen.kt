package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ProbeMode
import com.example.ui.EngineeringFormat
import com.example.ui.WaveCraftUiState
import com.example.ui.components.OscilloscopeCanvas
import com.example.ui.theme.CoralEnd
import com.example.ui.theme.CoralStart
import com.example.ui.theme.DrcErrorRed
import com.example.ui.theme.FrostedCardBottom
import com.example.ui.theme.FrostedCardTop
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.MatteBorder
import com.example.ui.theme.MatteBorderSubtle
import com.example.ui.theme.MatteSurface
import com.example.ui.theme.MatteSurfaceElevated
import com.example.ui.theme.ProbeCoralRed
import com.example.ui.theme.ProbeSageGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ScopeScreen(
    state: WaveCraftUiState,
    onOpenRegistry: () -> Unit,
    onCycleFocusChannel: () -> Unit,
    onOpenStats: () -> Unit,
    onToggleSimulate: () -> Unit,
    onCursorChange: (Float) -> Unit,
    onPreviousPreset: () -> Unit,
    onNextPreset: () -> Unit,
    onCycleTimebase: () -> Unit,
    onSwitchToSchematic: () -> Unit,
    onFixWiringInSchematic: () -> Unit = onSwitchToSchematic,
    modifier: Modifier = Modifier
) {
    val circuit = state.activeCircuit ?: return
    val frame = if (state.drcReport.isPass) state.simulationFrame else null
    val isBlocked = !state.drcReport.isPass
    val focusedProbe = circuit.probes.find { it.channelIndex == state.focusedChannelIndex }
        ?: circuit.probes.firstOrNull()
    val focusedMetrics = focusedProbe?.let { frame?.metrics?.get(it.channelIndex) }

    // Derive Hero Primary Value strictly from live SPICE SimulationFrame (no hardcoded dummy values)
    val heroBigText = when {
        isBlocked -> "DRC ERR"
        frame == null -> "--"
        focusedMetrics != null && focusedMetrics.frequencyHz > 0.05 && circuit.id != "voltage_multiplier" ->
            EngineeringFormat.formatFrequency(focusedMetrics.frequencyHz)
        focusedMetrics != null ->
            EngineeringFormat.formatMeasurement(focusedMetrics.maxV, focusedMetrics.mode)
        else -> "--"
    }

    val heroSubText = when {
        isBlocked -> "${state.drcReport.errorCount} electrical wiring error(s) — simulation halted"
        circuit.id == "led_flasher_555" && focusedMetrics != null -> {
            "Duty Cycle: ${String.format(java.util.Locale.US, "%.1f", focusedMetrics.dutyCyclePercent)}%"
        }
        else -> circuit.heroSubLabel
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MatteBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header + Left "back" pill + Right Vertical Badge + Hero Card overlapping block
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 76.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left-edge vertical "back" pill tab
                    Box(
                        modifier = Modifier
                            .width(30.dp)
                            .height(68.dp)
                            .clip(RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
                            .background(MatteSurface)
                            .border(
                                width = 1.dp,
                                color = MatteBorderSubtle,
                                shape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
                            )
                            .testTag("back_registry_tab")
                            .clickable(onClick = onOpenRegistry),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "back",
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.rotate(-90f),
                            maxLines = 1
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
                            text = circuit.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Frosted-Glass Hero Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(FrostedCardTop.copy(alpha = 0.92f), FrostedCardBottom.copy(alpha = 0.96f))
                            )
                        )
                        .border(1.dp, MatteBorder, RoundedCornerShape(22.dp))
                        .padding(18.dp)
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 56.dp)
                        ) {
                            Text(
                                text = heroBigText,
                                style = MaterialTheme.typography.displayLarge,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = circuit.heroMetricTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                lineHeight = 16.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = heroSubText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // Two equal buttons: Stats & Simulate/Pause
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Dark "Stats" button
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MatteSurfaceElevated)
                                    .border(1.dp, MatteBorder, RoundedCornerShape(14.dp))
                                    .testTag("stats_button")
                                    .clickable(onClick = onOpenStats),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BarChart,
                                    contentDescription = "Open circuit stats and sliders",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Stats",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }

                            // Coral-Orange gradient "Simulate" / "Pause" CTA
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.horizontalGradient(listOf(CoralStart, CoralEnd))
                                    )
                                    .testTag("simulate_button")
                                    .clickable(onClick = onToggleSimulate),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (state.isRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (state.isRunning) "Pause simulation" else "Run simulation",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (state.isRunning) "Pause" else "Simulate",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }

            // Overlapping Top-Right Vertical Channel/Status Badge
            VerticalStatusBadge(
                topLabel = focusedProbe?.let { "CH${it.channelIndex}" } ?: circuit.badgeTop,
                bottomLabel = circuit.badgeBottom,
                ringColor = focusedProbe?.color ?: ProbeCoralRed,
                onClick = onCycleFocusChannel,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 24.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Live Probe Readout Row
        LiveProbeReadoutRow(
            circuitId = circuit.id,
            probeName = focusedProbe?.name ?: "CH1",
            focusedMetrics = focusedMetrics,
            isBlocked = isBlocked,
            basebandFreqHz = circuit.components.find { it.id == "v_bb" || it.id == "v_lo" }
                ?.params?.get("frequency"),
            modIndex = circuit.components.find { it.id == "u3" || it.id == "u1" }
                ?.params?.get("modIndex"),
            isDigital = circuit.isDigitalTimeline,
            onCycleChannel = onCycleFocusChannel,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Interactive Matte Oscilloscope Waveform Area (or Blocked Wiring Fault Overlay)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            OscilloscopeCanvas(
                frame = frame,
                probes = circuit.probes,
                focusedChannelIndex = state.focusedChannelIndex,
                isDigitalTimeline = circuit.isDigitalTimeline,
                cursorNormX = state.cursorNormX,
                onCursorChange = onCursorChange,
                modifier = Modifier.fillMaxSize()
            )

            if (isBlocked) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MatteBackground.copy(alpha = 0.88f))
                        .border(1.dp, DrcErrorRed.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = "Simulation blocked due to wiring errors",
                            tint = DrcErrorRed,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Simulation Blocked (Invalid Wiring)",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val topErr = state.drcReport.issues.firstOrNull()?.title ?: "Check electrical connections"
                        Text(
                            text = "$topErr (${state.drcReport.errorCount} error)",
                            color = DrcErrorRed,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.horizontalGradient(listOf(CoralStart, CoralEnd)))
                                .testTag("fix_wiring_button")
                                .clickable(onClick = onFixWiringInSchematic)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Fix Wiring in Schematic",
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Compact Summary Metrics Row strictly from live SimulationFrame
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isBlocked || focusedMetrics == null) {
                MetricReadoutPair("Status:", if (isBlocked) "Blocked" else "Ready")
                MetricReadoutPair("Signal:", "--")
            } else {
                when (circuit.id) {
                    "led_flasher_555" -> {
                        val f = focusedMetrics.frequencyHz
                        val periodSec = if (f > 0.1) 1.0 / f else 0.0
                        val duty = focusedMetrics.dutyCyclePercent
                        MetricReadoutPair("Period:", if (periodSec > 0.0) EngineeringFormat.formatTimePeriod(periodSec) else "--")
                        MetricReadoutPair("Duty:", String.format(java.util.Locale.US, "%.1f%%", duty))
                    }
                    "dff_divider_3stage" -> {
                        val clkMetrics = frame?.metrics?.get(4)
                        val clkFreq = clkMetrics?.frequencyHz ?: 0.0
                        val outFreq = focusedMetrics.frequencyHz
                        val ratioStr = if (clkFreq > 0.05 && outFreq > 0.05) {
                            val ratio = kotlin.math.round(clkFreq / outFreq).toInt().coerceAtLeast(1)
                            "f / $ratio"
                        } else "--"
                        Column {
                            Text("Clock In:", color = TextSecondary, fontSize = 11.sp)
                            Text(
                                if (clkFreq > 0.05) EngineeringFormat.formatFrequency(clkFreq) else "--",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = JetBrainsMonoFamily
                            )
                        }
                        MetricReadoutPair("Div Ratio:", ratioStr)
                    }
                    else -> {
                        val isCur = focusedMetrics.mode == ProbeMode.CURRENT
                        MetricReadoutPair("RMS:", EngineeringFormat.formatMeasurement(focusedMetrics.rmsV, focusedMetrics.mode))
                        MetricReadoutPair(if (isCur) "Imax:" else "Vmax:", EngineeringFormat.formatMeasurement(focusedMetrics.maxV, focusedMetrics.mode))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Bottom Controls Bar: [<] [>] [Schematic] [100 µs/div]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallSquareButton(
                    onClick = onPreviousPreset,
                    tag = "prev_preset_button"
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous circuit preset",
                        tint = TextPrimary
                    )
                }
                SmallSquareButton(
                    onClick = onNextPreset,
                    tag = "next_preset_button"
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next circuit preset",
                        tint = TextPrimary
                    )
                }
            }

            // Direct mode switch button to Screen 2 (Schematic & Manual Builder)
            Row(
                modifier = Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MatteSurface)
                    .border(1.dp, MatteBorder, RoundedCornerShape(12.dp))
                    .testTag("switch_to_schematic_button")
                    .clickable(onClick = onSwitchToSchematic)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.AccountTree,
                    contentDescription = "Switch to schematic builder",
                    tint = CoralStart,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Schematic",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // Timebase Pill Selector
            Box(
                modifier = Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MatteSurface)
                    .border(1.dp, MatteBorder, RoundedCornerShape(12.dp))
                    .testTag("timebase_pill_button")
                    .clickable(onClick = onCycleTimebase)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = EngineeringFormat.formatTimePerDiv(state.timePerDivSec),
                    color = TextPrimary,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun VerticalStatusBadge(
    topLabel: String,
    bottomLabel: String,
    ringColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF202329))
            .border(1.dp, MatteBorder, RoundedCornerShape(14.dp))
            .testTag("channel_badge")
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = Color(0xFF2E323A),
                    style = Stroke(width = 2.dp.toPx())
                )
                drawArc(
                    color = ringColor,
                    startAngle = -60f,
                    sweepAngle = 220f,
                    useCenter = false,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Text(
                text = topLabel,
                color = TextPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = bottomLabel,
            color = TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun LiveProbeReadoutRow(
    circuitId: String,
    probeName: String,
    focusedMetrics: com.example.model.ProbeMetrics?,
    isBlocked: Boolean,
    basebandFreqHz: Double?,
    modIndex: Double?,
    isDigital: Boolean,
    onCycleChannel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Vertical 3-dot probe selector pill
            Box(
                modifier = Modifier
                    .width(26.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MatteSurface)
                    .border(1.dp, MatteBorderSubtle, RoundedCornerShape(8.dp))
                    .testTag("cycle_probe_dots")
                    .clickable(onClick = onCycleChannel),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Cycle focused probe channel",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            if (isBlocked || focusedMetrics == null) {
                Column {
                    Text(
                        text = "--",
                        color = if (isBlocked) DrcErrorRed else TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JetBrainsMonoFamily
                    )
                    Text(
                        text = if (isBlocked) "Wiring Fault ($probeName)" else "Standby ($probeName)",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            } else if (modIndex != null && (circuitId == "am_mod_demod" || circuitId == "am_gilbert_cell")) {
                Text(
                    text = "Mod Index: ${String.format(java.util.Locale.US, "%.2f", modIndex)}",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                val isCur = focusedMetrics.mode == ProbeMode.CURRENT
                Column {
                    Text(
                        text = EngineeringFormat.formatMeasurement(focusedMetrics.maxV, focusedMetrics.mode),
                        color = TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JetBrainsMonoFamily
                    )
                    Text(
                        text = when {
                            isDigital -> "Logic HIGH ($probeName)"
                            isCur -> "Peak Current ($probeName)"
                            else -> "Max Voltage ($probeName)"
                        },
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            val dotColor = if (isBlocked) DrcErrorRed else ProbeSageGreen
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            val rightText = when {
                isBlocked -> "DRC Halted"
                focusedMetrics == null -> "--"
                basebandFreqHz != null -> "${EngineeringFormat.formatFrequency(basebandFreqHz)} (Baseband)"
                else -> {
                    val spanPrefix = if (focusedMetrics.mode == ProbeMode.CURRENT) "Ipp" else "Vpp"
                    "$spanPrefix ${EngineeringFormat.formatMeasurement(focusedMetrics.peakToPeakV, focusedMetrics.mode)}"
                }
            }
            Text(
                text = rightText,
                color = dotColor,
                fontSize = 12.sp,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun MetricReadoutPair(label: String, value: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = label,
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = value,
            color = TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = JetBrainsMonoFamily
        )
    }
}

@Composable
private fun SmallSquareButton(
    onClick: () -> Unit,
    tag: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(width = 46.dp, height = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MatteSurface)
            .border(1.dp, MatteBorder, RoundedCornerShape(12.dp))
            .testTag(tag)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
