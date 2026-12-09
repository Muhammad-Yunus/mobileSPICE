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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ProbeMode
import com.example.ui.EngineeringFormat
import com.example.ui.WaveCraftUiState
import com.example.ui.components.OscilloscopeCanvas
import com.example.ui.theme.BackTabBorder
import com.example.ui.theme.BackTabEnd
import com.example.ui.theme.BackTabStart
import com.example.ui.theme.CoralEnd
import com.example.ui.theme.CoralStart
import com.example.ui.theme.DrcErrorRed
import com.example.ui.theme.FrostedBorderEnd
import com.example.ui.theme.FrostedBorderStart
import com.example.ui.theme.FrostedCardBottom
import com.example.ui.theme.FrostedCardTop
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.MatteButtonBorder
import com.example.ui.theme.MatteButtonBottom
import com.example.ui.theme.MatteButtonTop
import com.example.ui.theme.MatteControlBg
import com.example.ui.theme.MatteControlBorder
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.ProbeCoralRed
import com.example.ui.theme.ProbeSageGreen
import com.example.ui.theme.RibbonBorder
import com.example.ui.theme.RibbonBottom
import com.example.ui.theme.RibbonDivider
import com.example.ui.theme.RibbonRingBg
import com.example.ui.theme.RibbonTop
import com.example.ui.theme.SchematicWire
import com.example.ui.theme.TextMutedLight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextSubtleLight

private val SwallowtailRibbonShape = GenericShape { size, _ ->
    val r = size.width * 0.28f
    val notchH = size.width * 0.19f
    moveTo(0f, r)
    arcTo(Rect(0f, 0f, r * 2f, r * 2f), 180f, 90f, false)
    lineTo(size.width - r, 0f)
    arcTo(Rect(size.width - r * 2f, 0f, size.width, r * 2f), 270f, 90f, false)
    lineTo(size.width, size.height)
    lineTo(size.width * 0.5f, size.height - notchH)
    lineTo(0f, size.height)
    close()
}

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

    val heroBigText = when {
        isBlocked -> "DRC ERR"
        frame == null -> "--"
        focusedMetrics != null && focusedMetrics.frequencyHz > 0.05 && circuit.id != "voltage_multiplier" ->
            EngineeringFormat.formatFrequency(focusedMetrics.frequencyHz)
        focusedMetrics != null ->
            EngineeringFormat.formatMeasurement(focusedMetrics.maxV, focusedMetrics.mode)
        else -> "--"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MatteBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header + Left "back" pill + Overlapping Swallowtail Ribbon Badge + Frosted Hero Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 82.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left-edge vertical "back" pill tab
                    Box(
                        modifier = Modifier
                            .width(30.dp)
                            .height(74.dp)
                            .clip(RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(BackTabStart, BackTabEnd)
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = BackTabBorder,
                                shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
                            )
                            .testTag("back_registry_tab")
                            .clickable(onClick = onOpenRegistry),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "back",
                            color = SchematicWire,
                            fontFamily = PlusJakartaSansFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.rotate(-90f),
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = circuit.name,
                            fontFamily = PlusJakartaSansFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            lineHeight = 30.sp,
                            letterSpacing = (-0.4).sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = circuit.subtitle,
                            fontFamily = PlusJakartaSansFamily,
                            fontSize = 12.5.sp,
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
                        .shadow(
                            elevation = 16.dp,
                            shape = RoundedCornerShape(24.dp),
                            ambientColor = Color.Black,
                            spotColor = Color.Black
                        )
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    FrostedCardTop.copy(alpha = 0.94f),
                                    FrostedCardBottom.copy(alpha = 0.98f)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                listOf(FrostedBorderStart, FrostedBorderEnd)
                            ),
                            shape = RoundedCornerShape(24.dp)
                        )
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Column {
                        Column(modifier = Modifier.padding(end = 62.dp)) {
                            Text(
                                text = heroBigText,
                                fontFamily = PlusJakartaSansFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 36.sp,
                                lineHeight = 40.sp,
                                letterSpacing = (-0.5).sp,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = circuit.heroMetricTitle,
                                fontFamily = PlusJakartaSansFamily,
                                fontSize = 13.sp,
                                color = TextSubtleLight
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        when {
                            isBlocked -> {
                                Text(
                                    text = "${state.drcReport.errorCount} electrical wiring error(s) — simulation halted",
                                    fontFamily = PlusJakartaSansFamily,
                                    fontSize = 12.sp,
                                    color = DrcErrorRed
                                )
                            }
                            circuit.id == "led_flasher_555" && focusedMetrics != null -> {
                                val dutyStr = String.format(java.util.Locale.US, "%.1f%%", focusedMetrics.dutyCyclePercent)
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(SpanStyle(color = TextSecondary, fontWeight = FontWeight.Normal)) {
                                            append("Duty Cycle: ")
                                        }
                                        withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.SemiBold)) {
                                            append(dutyStr)
                                        }
                                    },
                                    fontFamily = PlusJakartaSansFamily,
                                    fontSize = 12.sp
                                )
                            }
                            else -> {
                                Text(
                                    text = circuit.heroSubLabel,
                                    fontFamily = PlusJakartaSansFamily,
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Two equal buttons: Stats & Simulate/Pause
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Dark frosted "Stats" button
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(MatteButtonTop, MatteButtonBottom)
                                        )
                                    )
                                    .border(1.dp, MatteButtonBorder, RoundedCornerShape(13.dp))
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
                                    fontFamily = PlusJakartaSansFamily,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }

                            // Coral-Orange gradient "Simulate" / "Pause" CTA with warm drop shadow
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .shadow(
                                        elevation = 10.dp,
                                        shape = RoundedCornerShape(13.dp),
                                        ambientColor = CoralStart,
                                        spotColor = CoralEnd
                                    )
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(
                                        Brush.linearGradient(listOf(CoralStart, CoralEnd))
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
                                    fontFamily = PlusJakartaSansFamily,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }

            // Overlapping Top-Right Vertical Swallowtail Ribbon Badge
            VerticalStatusRibbonBadge(
                topLabel = focusedProbe?.let { "CH${it.channelIndex}" } ?: circuit.badgeTop,
                middleLabel = circuit.badgeBottom,
                bottomStatus = if (state.isRunning) "Run" else "Idle",
                ringColor = focusedProbe?.color ?: ProbeCoralRed,
                onClick = onCycleFocusChannel,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 24.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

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
                .padding(horizontal = 24.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Full-Width Interactive Matte Oscilloscope Waveform Area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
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
                        .padding(horizontal = 16.dp)
                        .background(MatteBackground.copy(alpha = 0.9f), RoundedCornerShape(14.dp))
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
                            fontFamily = PlusJakartaSansFamily,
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
                                fontFamily = PlusJakartaSansFamily,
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

        // Compact Summary Metrics Row matching mockup baseline
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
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
                        val periodSec = if (f > 0.05) 1.0 / f else 0.0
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
                        MetricReadoutPair("Clock In:", if (clkFreq > 0.05) EngineeringFormat.formatFrequency(clkFreq) else "--")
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

        Spacer(modifier = Modifier.height(12.dp))

        // Bottom Controls Bar: [<] [>] [Schematic] [500 ms/div]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallTriangleButton(
                    isLeft = true,
                    onClick = onPreviousPreset,
                    tag = "prev_preset_button"
                )
                SmallTriangleButton(
                    isLeft = false,
                    onClick = onNextPreset,
                    tag = "next_preset_button"
                )
            }

            // Sleek Schematic mode switch button
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MatteControlBg)
                    .border(1.dp, MatteControlBorder, RoundedCornerShape(11.dp))
                    .testTag("switch_to_schematic_button")
                    .clickable(onClick = onSwitchToSchematic)
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.AccountTree,
                    contentDescription = "Switch to schematic builder",
                    tint = CoralStart,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Schematic",
                    fontFamily = PlusJakartaSansFamily,
                    color = SchematicWire,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }

            // Timebase Pill Selector
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MatteControlBg)
                    .border(1.dp, MatteControlBorder, RoundedCornerShape(11.dp))
                    .testTag("timebase_pill_button")
                    .clickable(onClick = onCycleTimebase)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = EngineeringFormat.formatTimePerDiv(state.timePerDivSec),
                    fontFamily = PlusJakartaSansFamily,
                    color = SchematicWire,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun VerticalStatusRibbonBadge(
    topLabel: String,
    middleLabel: String,
    bottomStatus: String,
    ringColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(54.dp)
            .shadow(14.dp, SwallowtailRibbonShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(SwallowtailRibbonShape)
            .background(
                Brush.verticalGradient(
                    listOf(RibbonTop, RibbonBottom)
                )
            )
            .border(1.dp, RibbonBorder, SwallowtailRibbonShape)
            .testTag("channel_badge")
            .clickable(onClick = onClick)
            .padding(top = 10.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(RibbonRingBg),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = MatteButtonTop,
                    style = Stroke(width = 2.dp.toPx())
                )
                drawArc(
                    color = ringColor,
                    startAngle = -75f,
                    sweepAngle = 215f,
                    useCenter = false,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Text(
                text = topLabel,
                fontFamily = PlusJakartaSansFamily,
                color = TextPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = middleLabel,
            fontFamily = PlusJakartaSansFamily,
            color = TextSecondary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 8.dp),
            thickness = 1.dp,
            color = RibbonDivider
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = bottomStatus,
            fontFamily = PlusJakartaSansFamily,
            color = TextPrimary,
            fontSize = 11.sp,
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
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Vertical 3-dot probe selector pill matching mockup
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MatteButtonBottom)
                    .border(1.dp, MatteControlBorder, RoundedCornerShape(12.dp))
                    .testTag("cycle_probe_dots")
                    .clickable(onClick = onCycleChannel),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .size(3.5.dp)
                                .clip(CircleShape)
                                .background(TextMutedLight)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            if (isBlocked || focusedMetrics == null) {
                Column {
                    Text(
                        text = "--",
                        fontFamily = PlusJakartaSansFamily,
                        color = if (isBlocked) DrcErrorRed else TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isBlocked) "Wiring Fault ($probeName)" else "Standby ($probeName)",
                        fontFamily = PlusJakartaSansFamily,
                        color = TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            } else if (modIndex != null && (circuitId == "am_mod_demod" || circuitId == "am_gilbert_cell")) {
                Text(
                    text = "Mod Index: ${String.format(java.util.Locale.US, "%.2f", modIndex)}",
                    fontFamily = PlusJakartaSansFamily,
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                val isCur = focusedMetrics.mode == ProbeMode.CURRENT
                Column {
                    Text(
                        text = EngineeringFormat.formatMeasurement(focusedMetrics.maxV, focusedMetrics.mode),
                        fontFamily = PlusJakartaSansFamily,
                        color = TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            isDigital -> "Logic HIGH ($probeName)"
                            isCur -> "Peak Current ($probeName)"
                            else -> "Max Voltage ($probeName)"
                        },
                        fontFamily = PlusJakartaSansFamily,
                        color = TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 2.dp)
        ) {
            val dotColor = if (isBlocked) DrcErrorRed else ProbeSageGreen
            Canvas(modifier = Modifier.size(width = 8.dp, height = 6.dp)) {
                val tri = Path().apply {
                    moveTo(size.width / 2f, 0f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(tri, color = dotColor)
            }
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
                fontFamily = PlusJakartaSansFamily,
                color = dotColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun MetricReadoutPair(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontFamily = PlusJakartaSansFamily,
            color = TextSecondary,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = value,
            fontFamily = PlusJakartaSansFamily,
            color = TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SmallTriangleButton(
    isLeft: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Box(
        modifier = Modifier
            .size(width = 42.dp, height = 40.dp)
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
