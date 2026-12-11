package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CircuitJsonRegistry
import com.example.model.CircuitCategory
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.DrcReport
import com.example.model.DrcSeverity
import com.example.model.ProbeMode
import com.example.model.SimulationFrame
import com.example.ui.EngineeringFormat
import com.example.ui.theme.CoralEnd
import com.example.ui.theme.CoralStart
import com.example.ui.theme.DrcErrorRed
import com.example.ui.theme.DrcPassGreen
import com.example.ui.theme.DrcWarnAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MatteBackground
import com.example.ui.theme.MatteBorder
import com.example.ui.theme.MatteBorderSubtle
import com.example.ui.theme.MatteSurface
import com.example.ui.theme.MatteSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsAndSlidersSheet(
    circuit: CircuitDefinition,
    frame: SimulationFrame?,
    onUpdateParam: (String, String, Double) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MatteSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "Live Telemetry & Tuning",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "${circuit.name} · 500-Sample MNA Transient Buffer",
                fontSize = 12.sp,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Real-time Probe Metrics Cards
            circuit.probes.forEach { probe ->
                val m = frame?.metrics?.get(probe.channelIndex)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MatteSurfaceElevated)
                        .border(1.dp, MatteBorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(probe.color)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val spanLabel = if (probe.mode == ProbeMode.CURRENT) "Ipp" else "Vpp"
                        Column {
                            Text(probe.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "RMS ${EngineeringFormat.formatMeasurement(m?.rmsV ?: 0.0, probe.mode)} · $spanLabel ${EngineeringFormat.formatMeasurement(m?.peakToPeakV ?: 0.0, probe.mode)}",
                                color = TextSecondary,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = EngineeringFormat.formatMeasurement(m?.maxV ?: 0.0, probe.mode),
                            color = TextPrimary,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val f = m?.frequencyHz ?: 0.0
                        if (f > 0.05) {
                            Text(
                                text = EngineeringFormat.formatFrequency(f),
                                color = probe.color,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            if (circuit.sliders.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MatteBorderSubtle)
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Real-Time Component Parameters",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))

                circuit.sliders.forEach { slider ->
                    val comp = circuit.components.find { it.id == slider.compId }
                    val currentVal = (comp?.params?.get(slider.paramKey) ?: slider.min)
                        .coerceIn(slider.min, slider.max)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(slider.label, color = TextSecondary, fontSize = 12.sp)
                            Text(
                                text = EngineeringFormat.formatParamValue(slider.unit, currentVal),
                                color = CoralStart,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = currentVal.toFloat(),
                            onValueChange = { next ->
                                onUpdateParam(slider.compId, slider.paramKey, next.toDouble())
                            },
                            valueRange = slider.min.toFloat()..slider.max.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = CoralStart,
                                activeTrackColor = CoralStart,
                                inactiveTrackColor = MatteBorder
                            )
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CircuitRegistrySheet(
    circuits: List<CircuitDefinition>,
    selectedIndex: Int,
    onSelectCircuit: (Int) -> Unit,
    onCreateCustomCircuit: () -> Unit,
    onOpenJsonExport: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MatteSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Circuit Registry", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text("JSON-Driven Analog, RF & Digital Presets", fontSize = 12.sp, color = TextSecondary)
                }
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MatteSurfaceElevated)
                        .border(1.dp, MatteBorder, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenJsonExport)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Code, "Inspect JSON netlist", tint = TextPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("JSON", fontSize = 11.sp, fontFamily = JetBrainsMonoFamily, color = TextPrimary)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // New Custom Circuit CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(CoralStart, CoralEnd)))
                    .testTag("new_custom_circuit_button")
                    .clickable(onClick = onCreateCustomCircuit)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Filled.Add, "New custom circuit", tint = TextPrimary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("New Custom Circuit", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }

            Spacer(modifier = Modifier.height(16.dp))

            val grouped = circuits.withIndex().groupBy { it.value.category }
            CircuitCategory.entries.forEach { category ->
                val items = grouped[category] ?: return@forEach
                Text(
                    text = category.title,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                items.forEach { (idx, circuit) ->
                    val isSelected = idx == selectedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (isSelected) CoralStart.copy(alpha = 0.14f) else MatteSurfaceElevated)
                            .border(
                                1.dp,
                                if (isSelected) CoralStart else MatteBorderSubtle,
                                RoundedCornerShape(13.dp)
                            )
                            .testTag("registry_item_${circuit.id}")
                            .clickable { onSelectCircuit(idx) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(circuit.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(circuit.schematicSubtitle, color = TextSecondary, fontSize = 12.sp)
                        }
                        Text(
                            text = "${circuit.components.size} parts",
                            color = if (isSelected) CoralStart else TextSecondary,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrcReportSheet(
    report: DrcReport,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MatteSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("Design Rule Check (DRC)", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text(
                text = if (report.issues.isEmpty()) "All electrical rules passed cleanly."
                else "${report.errorCount} Errors · ${report.warningCount} Warnings",
                fontSize = 12.sp,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (report.issues.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(DrcPassGreen.copy(alpha = 0.14f))
                        .border(1.dp, DrcPassGreen.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CheckCircle, null, tint = DrcPassGreen)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text("DRC Verified (PASS)", color = DrcPassGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("GND present, zero floating pins, zero source shorts, probes attached.", color = TextSecondary, fontSize = 12.sp)
                    }
                }
            } else {
                report.issues.forEach { issue ->
                    val color = when (issue.severity) {
                        DrcSeverity.ERROR -> DrcErrorRed
                        DrcSeverity.WARNING -> DrcWarnAmber
                        DrcSeverity.INFO -> TextSecondary
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(color.copy(alpha = 0.12f))
                            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = if (issue.severity == DrcSeverity.ERROR) Icons.Filled.ErrorOutline else Icons.Filled.WarningAmber,
                            contentDescription = issue.severity.name,
                            tint = color,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(issue.title, color = color, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(issue.detail, color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComponentPaletteSheet(
    onPickType: (ComponentType) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MatteSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("Add SPICE Component", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text("Select a component, then tap anywhere on the schematic grid.", fontSize = 12.sp, color = TextSecondary)
            Spacer(modifier = Modifier.height(12.dp))

            ComponentType.entries.chunked(2).forEach { rowTypes ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowTypes.forEach { type ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MatteSurfaceElevated)
                                .border(1.dp, MatteBorderSubtle, RoundedCornerShape(12.dp))
                                .testTag("palette_${type.name.lowercase()}")
                                .clickable { onPickType(type) }
                                .padding(12.dp)
                        ) {
                            Text(
                                text = type.shortCode,
                                color = CoralStart,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(type.displayName, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (rowTypes.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JsonExportSheet(
    circuit: CircuitDefinition,
    onDismiss: () -> Unit
) {
    val formattedJson = CircuitJsonRegistry.toJson(circuit).toString(2)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MatteSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("Circuit Netlist JSON (org.json)", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MatteBackground)
                    .border(1.dp, MatteBorderSubtle, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = formattedJson,
                    color = TextSecondary,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComponentPropertySheet(
    component: com.example.model.CircuitComponent,
    onUpdateParam: (String, String, Double) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MatteSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "${component.label} (${component.type.displayName})",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "Grid (${component.gridX}, ${component.gridY}) · Rotation ${component.rotation}°",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(14.dp))
            if (component.params.isEmpty()) {
                Text(
                    text = "This component has no tunable scalar parameters.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            } else {
                component.params.forEach { (key, value) ->
                    val (minVal, maxVal, unit) = when (key) {
                        "resistance" -> if (value >= 100000.0) Triple(10000.0, 10000000.0, "Ω") else Triple(50.0, 100000.0, "Ω")
                        "capacitance" -> when {
                            value >= 1e-6 -> Triple(1e-6, 1000e-6, "µF")
                            value >= 1e-9 -> Triple(1e-9, 1e-6, "nF")
                            else -> Triple(10e-12, 1000e-12, "pF")
                        }
                        "inductance" -> when {
                            value >= 0.1 -> Triple(0.1, 20.0, "H")
                            value >= 1e-5 -> Triple(10e-6, 100e-3, "mH")
                            else -> Triple(10e-9, 1000e-9, "nH")
                        }
                        "frequency" -> when {
                            value <= 50.0 -> Triple(0.5, 50.0, "Hz")
                            value <= 5000.0 -> Triple(10.0, 5000.0, "Hz")
                            else -> Triple(1000.0, 200000.0, "Hz")
                        }
                        "amplitude", "voltage", "vHigh", "railPos" -> Triple(0.5, 15.0, "V")
                        "dutyCycle" -> Triple(0.1, 0.9, "")
                        "modIndex" -> Triple(0.1, 1.3, "")
                        "closed" -> Triple(0.0, 1.0, "")
                        else -> Triple(0.0, maxOf(10.0, value * 2.0), "")
                    }
                    val clamped = value.coerceIn(minVal, maxVal)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(key, color = TextSecondary, fontSize = 12.sp)
                        Text(
                            text = EngineeringFormat.formatParamValue(unit, clamped),
                            color = CoralStart,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = clamped.toFloat(),
                        onValueChange = { onUpdateParam(component.id, key, it.toDouble()) },
                        valueRange = minVal.toFloat()..maxVal.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = CoralStart,
                            activeTrackColor = CoralStart,
                            inactiveTrackColor = MatteBorder
                        )
                    )
                }
            }
        }
    }
}
