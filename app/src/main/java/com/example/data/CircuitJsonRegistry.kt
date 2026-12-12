package com.example.data

import android.content.Context
import com.example.R
import com.example.model.CircuitCategory
import com.example.model.CircuitComponent
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.GridPoint
import com.example.model.ProbeChannel
import com.example.model.ProbeMode
import com.example.model.SliderSpec
import com.example.model.WireSegment
import org.json.JSONArray
import org.json.JSONObject

/**
 * Flexible JSON-backed circuit registry using built-in Android org.json.
 */
object CircuitJsonRegistry {

    fun loadBuiltInCircuits(context: Context): List<CircuitDefinition> {
        val rawText = context.resources.openRawResource(R.raw.circuit_registry)
            .bufferedReader()
            .use { it.readText() }
        return parseRegistryJson(rawText)
    }

    fun parseRegistryJson(jsonString: String): List<CircuitDefinition> {
        val root = JSONObject(jsonString)
        val arr = root.getJSONArray("circuits")
        val list = ArrayList<CircuitDefinition>(arr.length())
        for (i in 0 until arr.length()) {
            list.add(parseCircuit(arr.getJSONObject(i)))
        }
        return list
    }

    fun parseCircuit(obj: JSONObject): CircuitDefinition {
        val compsArr = obj.getJSONArray("components")
        val components = ArrayList<CircuitComponent>(compsArr.length())
        for (i in 0 until compsArr.length()) {
            val c = compsArr.getJSONObject(i)
            val paramsObj = c.optJSONObject("params")
            val params = HashMap<String, Double>()
            if (paramsObj != null) {
                val keys = paramsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    params[k] = paramsObj.getDouble(k)
                }
            }
            components.add(
                CircuitComponent(
                    id = c.getString("id"),
                    type = ComponentType.valueOf(c.getString("type")),
                    label = c.getString("label"),
                    gridX = c.getInt("gridX"),
                    gridY = c.getInt("gridY"),
                    rotation = c.optInt("rotation", 0),
                    params = params
                )
            )
        }

        val wiresArr = obj.getJSONArray("wires")
        val wires = ArrayList<WireSegment>(wiresArr.length())
        for (i in 0 until wiresArr.length()) {
            val w = wiresArr.getJSONObject(i)
            val wpArr = w.optJSONArray("waypoints")
            val waypoints = if (wpArr != null) {
                List(wpArr.length()) { idx ->
                    val pt = wpArr.getJSONObject(idx)
                    GridPoint(pt.getInt("x"), pt.getInt("y"))
                }
            } else emptyList()
            wires.add(
                WireSegment(
                    id = w.optString("id", "w_$i"),
                    fromCompId = w.getString("fromCompId"),
                    fromPin = w.getString("fromPin"),
                    toCompId = w.getString("toCompId"),
                    toPin = w.getString("toPin"),
                    waypoints = waypoints
                )
            )
        }

        val probesArr = obj.getJSONArray("probes")
        val probes = ArrayList<ProbeChannel>(probesArr.length())
        for (i in 0 until probesArr.length()) {
            val p = probesArr.getJSONObject(i)
            val modeStr = p.optString("mode", "VOLTAGE")
            val mode = runCatching { ProbeMode.valueOf(modeStr) }.getOrDefault(ProbeMode.VOLTAGE)
            probes.add(
                ProbeChannel(
                    channelIndex = p.getInt("channelIndex"),
                    name = p.getString("name"),
                    targetCompId = p.getString("targetCompId"),
                    targetPin = p.getString("targetPin"),
                    isDigitalLane = p.optBoolean("isDigitalLane", false),
                    mode = mode
                )
            )
        }

        val slidersArr = obj.optJSONArray("sliders") ?: JSONArray()
        val sliders = ArrayList<SliderSpec>(slidersArr.length())
        for (i in 0 until slidersArr.length()) {
            val s = slidersArr.getJSONObject(i)
            sliders.add(
                SliderSpec(
                    id = s.getString("id"),
                    compId = s.getString("compId"),
                    paramKey = s.getString("paramKey"),
                    label = s.getString("label"),
                    unit = s.getString("unit"),
                    min = s.getDouble("min"),
                    max = s.getDouble("max"),
                    isLogarithmic = s.optBoolean("isLogarithmic", false)
                )
            )
        }

        return CircuitDefinition(
            id = obj.getString("id"),
            name = obj.getString("name"),
            subtitle = obj.getString("subtitle"),
            schematicSubtitle = obj.optString("schematicSubtitle", "Circuit Schematic"),
            category = CircuitCategory.valueOf(obj.getString("category")),
            heroMetricTitle = obj.optString("heroMetricTitle", "Signal"),
            heroSubLabel = obj.optString("heroSubLabel", "Active Simulation"),
            badgeTop = obj.optString("badgeTop", "CH1"),
            badgeBottom = obj.optString("badgeBottom", "ACTIVE"),
            defaultTimePerDivSec = obj.optDouble("defaultTimePerDivSec", 0.005),
            isDigitalTimeline = obj.optBoolean("isDigitalTimeline", false),
            isStackedLanes = obj.optBoolean("isStackedLanes", false),
            components = components,
            wires = wires,
            probes = probes,
            sliders = sliders
        )
    }

    fun toJson(circuit: CircuitDefinition): JSONObject {
        val obj = JSONObject()
        obj.put("id", circuit.id)
        obj.put("name", circuit.name)
        obj.put("subtitle", circuit.subtitle)
        obj.put("schematicSubtitle", circuit.schematicSubtitle)
        obj.put("category", circuit.category.name)
        obj.put("heroMetricTitle", circuit.heroMetricTitle)
        obj.put("heroSubLabel", circuit.heroSubLabel)
        obj.put("badgeTop", circuit.badgeTop)
        obj.put("badgeBottom", circuit.badgeBottom)
        obj.put("defaultTimePerDivSec", circuit.defaultTimePerDivSec)
        obj.put("isDigitalTimeline", circuit.isDigitalTimeline)
        obj.put("isStackedLanes", circuit.isStackedLanes)

        val comps = JSONArray()
        for (c in circuit.components) {
            val co = JSONObject()
            co.put("id", c.id)
            co.put("type", c.type.name)
            co.put("label", c.label)
            co.put("gridX", c.gridX)
            co.put("gridY", c.gridY)
            co.put("rotation", c.rotation)
            val po = JSONObject()
            for ((k, v) in c.params) po.put(k, v)
            co.put("params", po)
            comps.put(co)
        }
        obj.put("components", comps)

        val wires = JSONArray()
        for (w in circuit.wires) {
            val wo = JSONObject()
            wo.put("id", w.id)
            wo.put("fromCompId", w.fromCompId)
            wo.put("fromPin", w.fromPin)
            wo.put("toCompId", w.toCompId)
            wo.put("toPin", w.toPin)
            if (w.waypoints.isNotEmpty()) {
                val wpArr = JSONArray()
                for (pt in w.waypoints) {
                    val pObj = JSONObject()
                    pObj.put("x", pt.x)
                    pObj.put("y", pt.y)
                    wpArr.put(pObj)
                }
                wo.put("waypoints", wpArr)
            }
            wires.put(wo)
        }
        obj.put("wires", wires)

        val probes = JSONArray()
        for (p in circuit.probes) {
            val po = JSONObject()
            po.put("channelIndex", p.channelIndex)
            po.put("name", p.name)
            po.put("targetCompId", p.targetCompId)
            po.put("targetPin", p.targetPin)
            po.put("isDigitalLane", p.isDigitalLane)
            if (p.mode != ProbeMode.VOLTAGE) {
                po.put("mode", p.mode.name)
            }
            probes.put(po)
        }
        obj.put("probes", probes)

        return obj
    }

    fun createNewBlankCustomCircuit(): CircuitDefinition {
        return CircuitDefinition(
            id = "custom_${System.currentTimeMillis()}",
            name = "Custom Circuit",
            subtitle = "Manual Builder",
            schematicSubtitle = "Interactive SPICE Sandbox",
            category = CircuitCategory.CUSTOM,
            heroMetricTitle = "Custom Node",
            heroSubLabel = "Real-time MNA Solver",
            badgeTop = "CH1",
            badgeBottom = "LAB",
            defaultTimePerDivSec = 0.5,
            isDigitalTimeline = false,
            components = listOf(
                CircuitComponent("v1", ComponentType.VOLTAGE_AC, "2Hz", 2, 5, 0, mapOf("amplitude" to 3.3, "frequency" to 2.0)),
                CircuitComponent("r1", ComponentType.RESISTOR, "10kΩ", 6, 3, 0, mapOf("resistance" to 10000.0)),
                CircuitComponent("c1", ComponentType.CAPACITOR, "10µF", 9, 5, 90, mapOf("capacitance" to 10e-6)),
                CircuitComponent("gnd1", ComponentType.GROUND, "GND", 6, 9, 0)
            ),
            wires = listOf(
                WireSegment("w1", "v1", "pos", "r1", "p1"),
                WireSegment("w2", "r1", "p2", "c1", "p1"),
                WireSegment("w3", "v1", "neg", "gnd1", "gnd"),
                WireSegment("w4", "c1", "p2", "gnd1", "gnd")
            ),
            probes = listOf(
                ProbeChannel(1, "CH1: Vout", "c1", "p1"),
                ProbeChannel(2, "CH2: Vin", "v1", "pos")
            ),
            sliders = listOf(
                SliderSpec("s_r1", "r1", "resistance", "Resistance R1", "Ω", 1000.0, 50000.0, false),
                SliderSpec("s_c1", "c1", "capacitance", "Capacitance C1", "µF", 1e-6, 50e-6, false),
                SliderSpec("s_f1", "v1", "frequency", "Source Freq", "Hz", 0.5, 20.0, false)
            )
        )
    }
}
