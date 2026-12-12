package com.example.ui

import java.util.Locale
import kotlin.math.abs

object EngineeringFormat {

    fun formatVoltage(v: Double): String {
        val absV = abs(v)
        return when {
            absV < 1.0 && absV >= 1e-3 -> String.format(Locale.US, "%.0f mV", v * 1000.0)
            absV < 1e-3 -> String.format(Locale.US, "%.2f mV", v * 1000.0)
            else -> String.format(Locale.US, "%.2f V", v)
        }
    }

    fun formatVoltageSigned(v: Double): String {
        val absV = abs(v)
        return when {
            absV < 0.5 && absV >= 1e-3 -> String.format(Locale.US, "%.0f mV", v * 1000.0)
            else -> String.format(Locale.US, "%.2f V", v)
        }
    }

    fun formatCurrent(amps: Double): String {
        val absA = abs(amps)
        return when {
            absA < 1e-3 -> String.format(Locale.US, "%.1f µA", amps * 1e6)
            absA < 1.0 -> String.format(Locale.US, "%.2f mA", amps * 1000.0)
            else -> String.format(Locale.US, "%.2f A", amps)
        }
    }

    fun formatCurrentSigned(amps: Double): String {
        val absA = abs(amps)
        return when {
            absA < 1e-3 -> String.format(Locale.US, "%.1f µA", amps * 1e6)
            absA < 1.0 -> String.format(Locale.US, "%.2f mA", amps * 1000.0)
            else -> String.format(Locale.US, "%.2f A", amps)
        }
    }

    fun formatMeasurement(value: Double, mode: com.example.model.ProbeMode): String =
        if (mode == com.example.model.ProbeMode.CURRENT) formatCurrent(value) else formatVoltage(value)

    fun formatMeasurementSigned(value: Double, mode: com.example.model.ProbeMode): String =
        if (mode == com.example.model.ProbeMode.CURRENT) formatCurrentSigned(value) else formatVoltageSigned(value)

    fun formatFrequency(hz: Double): String {
        return when {
            hz >= 1_000_000.0 -> String.format(Locale.US, "%.2f MHz", hz / 1_000_000.0)
            hz >= 1_000.0 -> {
                val khz = hz / 1_000.0
                if (abs(khz - khz.toInt()) < 0.05) {
                    String.format(Locale.US, "%.0f kHz", khz)
                } else {
                    String.format(Locale.US, "%.2f kHz", khz)
                }
            }
            hz >= 10.0 -> String.format(Locale.US, "%.0f Hz", hz)
            hz >= 0.05 -> {
                if (abs(hz - kotlin.math.round(hz)) < 0.06) {
                    String.format(Locale.US, "%.0f Hz", kotlin.math.round(hz))
                } else {
                    String.format(Locale.US, "%.2f Hz", hz)
                }
            }
            else -> "0 Hz"
        }
    }

    fun formatTime(sec: Double): String {
        val absS = abs(sec)
        return when {
            absS < 1e-6 -> String.format(Locale.US, "%.0f ns", sec * 1e9)
            absS < 1e-3 -> String.format(Locale.US, "%.0f µs", sec * 1e6)
            absS < 1.0 -> String.format(Locale.US, "%.1f ms", sec * 1000.0)
            else -> String.format(Locale.US, "%.2f s", sec)
        }
    }

    fun formatTimePeriod(sec: Double): String {
        val absS = abs(sec)
        return when {
            absS <= 0.0 -> "--"
            absS < 1e-6 -> String.format(Locale.US, "%.1f ns", sec * 1e9)
            absS < 1e-3 -> String.format(Locale.US, "%.1f µs", sec * 1e6)
            absS < 1.0 -> String.format(Locale.US, "%.2f ms", sec * 1000.0)
            else -> String.format(Locale.US, "%.2f s", sec)
        }
    }

    fun formatTimePerDiv(sec: Double): String {
        return when {
            sec < 1e-6 -> String.format(Locale.US, "%.0f ns/div", sec * 1e9)
            sec < 1e-3 -> String.format(Locale.US, "%.0f µs/div", sec * 1e6)
            sec < 1.0 -> {
                val ms = sec * 1000.0
                if (ms < 10.0 && abs(ms - kotlin.math.round(ms)) >= 0.05) {
                    String.format(Locale.US, "%.1f ms/div", ms)
                } else {
                    String.format(Locale.US, "%.0f ms/div", ms)
                }
            }
            else -> String.format(Locale.US, "%.1f s/div", sec).replace(".0 s/div", " s/div")
        }
    }

    fun formatParamValue(unit: String, rawValue: Double): String {
        return when (unit) {
            "µF" -> {
                val uf = rawValue * 1e6
                if (uf >= 50.0) String.format(Locale.US, "%.0f µF", uf)
                else String.format(Locale.US, "%.2f µF", uf)
            }
            "nF" -> String.format(Locale.US, "%.1f nF", rawValue * 1e9)
            "pF" -> String.format(Locale.US, "%.0f pF", rawValue * 1e12)
            "nH" -> String.format(Locale.US, "%.0f nH", rawValue * 1e9)
            "mH" -> String.format(Locale.US, "%.1f mH", rawValue * 1e3)
            "H" -> String.format(Locale.US, "%.2f H", rawValue)
            "kHz" -> String.format(Locale.US, "%.1f kHz", rawValue / 1e3)
            "Ω" -> if (rawValue >= 1_000_000.0) String.format(Locale.US, "%.2f MΩ", rawValue / 1_000_000.0)
                   else if (rawValue >= 1000.0) String.format(Locale.US, "%.2f kΩ", rawValue / 1000.0)
                   else String.format(Locale.US, "%.0f Ω", rawValue)
            "Hz" -> if (rawValue < 10.0 && abs(rawValue - kotlin.math.round(rawValue)) >= 0.05) {
                String.format(Locale.US, "%.1f Hz", rawValue)
            } else {
                String.format(Locale.US, "%.0f Hz", rawValue)
            }
            "V" -> String.format(Locale.US, "%.2f V", rawValue)
            "x" -> String.format(Locale.US, "%.2f x", rawValue)
            else -> String.format(Locale.US, "%.2f", rawValue)
        }
    }
}
