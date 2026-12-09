package com.example.engine

import com.example.model.CircuitComponent
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.WireSegment

data class PinRef(val compId: String, val pinName: String)

data class CompiledNetlist(
    val pinToNode: Map<PinRef, Int>, // 0 = GND, 1..numNodes = non-ground nets
    val numNodes: Int,
    val groundNodeExists: Boolean,
    val connectedPins: Set<PinRef>,
    val nodeToPins: Map<Int, List<PinRef>>
) {
    fun nodeOf(compId: String, pinName: String): Int {
        return pinToNode[PinRef(compId, pinName)] ?: -1
    }
}

object NetlistBuilder {

    fun build(circuit: CircuitDefinition): CompiledNetlist {
        val allPins = mutableListOf<PinRef>()
        for (comp in circuit.components) {
            for (pin in comp.type.pins) {
                allPins.add(PinRef(comp.id, pin))
            }
        }

        val parent = HashMap<PinRef, PinRef>(allPins.size)
        for (pin in allPins) {
            parent[pin] = pin
        }

        fun find(x: PinRef): PinRef {
            var curr = x
            while (parent[curr] != curr) {
                val p = parent[curr] ?: curr
                parent[curr] = parent[p] ?: p
                curr = p
            }
            return curr
        }

        fun union(a: PinRef, b: PinRef) {
            if (!parent.containsKey(a) || !parent.containsKey(b)) return
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) {
                parent[rb] = ra
            }
        }

        val connectedPins = HashSet<PinRef>()
        for (wire in circuit.wires) {
            val from = PinRef(wire.fromCompId, wire.fromPin)
            val to = PinRef(wire.toCompId, wire.toPin)
            if (parent.containsKey(from) && parent.containsKey(to)) {
                union(from, to)
                connectedPins.add(from)
                connectedPins.add(to)
            }
        }

        // Identify all roots tied to any GROUND component
        val groundRoots = HashSet<PinRef>()
        var hasGroundComp = false
        for (comp in circuit.components) {
            if (comp.type == ComponentType.GROUND) {
                hasGroundComp = true
                val gPin = PinRef(comp.id, "gnd")
                groundRoots.add(find(gPin))
                connectedPins.add(gPin)
            }
        }

        val rootToNodeIndex = HashMap<PinRef, Int>()
        var nextNodeIndex = 1
        val pinToNode = HashMap<PinRef, Int>()
        val nodeToPins = HashMap<Int, MutableList<PinRef>>()

        for (pin in allPins) {
            val root = find(pin)
            val nodeIdx = if (groundRoots.contains(root)) {
                0
            } else {
                rootToNodeIndex.getOrPut(root) { nextNodeIndex++ }
            }
            pinToNode[pin] = nodeIdx
            nodeToPins.getOrPut(nodeIdx) { mutableListOf() }.add(pin)
        }

        return CompiledNetlist(
            pinToNode = pinToNode,
            numNodes = nextNodeIndex - 1,
            groundNodeExists = hasGroundComp,
            connectedPins = connectedPins,
            nodeToPins = nodeToPins
        )
    }
}
