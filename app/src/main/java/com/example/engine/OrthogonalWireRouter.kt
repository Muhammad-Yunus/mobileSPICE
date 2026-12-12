package com.example.engine

import com.example.model.CircuitComponent
import com.example.model.CircuitDefinition
import com.example.model.ComponentType
import com.example.model.GridPoint
import com.example.model.WireSegment
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Subgrid coordinate in 0.5-cell increments (subgrid = grid * 2). */
data class SubGridPoint(val x2: Int, val y2: Int) {
    val gx: Float get() = x2 * 0.5f
    val gy: Float get() = y2 * 0.5f
}

data class OrthogonalSeg2(
    val wireId: String,
    val netId: Int,
    val a: SubGridPoint,
    val b: SubGridPoint
) {
    val isHorizontal: Boolean get() = a.y2 == b.y2
    val isVertical: Boolean get() = a.x2 == b.x2
    val minX2: Int get() = min(a.x2, b.x2)
    val maxX2: Int get() = max(a.x2, b.x2)
    val minY2: Int get() = min(a.y2, b.y2)
    val maxY2: Int get() = max(a.y2, b.y2)
}

data class RoutedWire(
    val wireId: String,
    val netId: Int,
    val points: List<SubGridPoint>
)

data class WireBridge(
    val center: SubGridPoint,
    val netId: Int,
    val isHorizontal: Boolean
)

data class RouterDiagnostics(
    val diagonalSegments: Int,
    val bodyCollisions: Int,
    val foreignPinCollisions: Int,
    val crossNetOverlaps: Int,
    val violationDetails: List<String> = emptyList()
) {
    val isClean: Boolean
        get() = diagonalSegments == 0 && bodyCollisions == 0 && foreignPinCollisions == 0 && crossNetOverlaps == 0
}

data class RoutedSchematic(
    val netlist: CompiledNetlist,
    val wires: List<RoutedWire>,
    val segments: List<OrthogonalSeg2>,
    val bridges: List<WireBridge>,
    val solderDots: List<Pair<SubGridPoint, Int>>,
    val diagnostics: RouterDiagnostics
)

/**
 * EDA-grade half-grid Manhattan A* wire router with component keep-out bounding boxes,
 * foreign-pin avoidance, cross-net collinear prevention, T-junction detection, and
 * perpendicular crossing bridge-arc extraction.
 */
object OrthogonalWireRouter {

    private const val STEP_COST = 10
    private const val HALF_GRID_PENALTY = 8
    private const val BEND_PENALTY = 18
    private const val CROSSING_PENALTY = 22
    private const val SAME_NET_BONUS = -3

    fun route(circuit: CircuitDefinition): RoutedSchematic {
        val netlist = NetlistBuilder.build(circuit)
        val pinGridMap = HashMap<PinRef, GridPoint>()
        val pinNetBySub = HashMap<SubGridPoint, MutableSet<Int>>()
        val bodyCells = HashSet<SubGridPoint>()
        val componentOwnedPinStems = HashSet<SubGridPoint>()

        var minX2 = Int.MAX_VALUE
        var maxX2 = Int.MIN_VALUE
        var minY2 = Int.MAX_VALUE
        var maxY2 = Int.MIN_VALUE

        fun expandBounds(pt: SubGridPoint) {
            if (pt.x2 < minX2) minX2 = pt.x2
            if (pt.x2 > maxX2) maxX2 = pt.x2
            if (pt.y2 < minY2) minY2 = pt.y2
            if (pt.y2 > maxY2) maxY2 = pt.y2
        }

        for (comp in circuit.components) {
            val pins = comp.getPinGridPositions()
            for ((pinName, gp) in pins) {
                val ref = PinRef(comp.id, pinName)
                pinGridMap[ref] = gp
                val sp = SubGridPoint(gp.x * 2, gp.y * 2)
                expandBounds(sp)
                val netId = netlist.pinToNode[ref] ?: -1
                if (netId >= 0) {
                    pinNetBySub.getOrPut(sp) { HashSet() }.add(netId)
                }
            }
            val footprint = componentKeepOutCells(comp)
            bodyCells.addAll(footprint.interiorBody)
            componentOwnedPinStems.addAll(footprint.pinStems)
            expandBounds(SubGridPoint(comp.gridX * 2, comp.gridY * 2))
        }
        for (w in circuit.wires) {
            for (wp in w.waypoints) {
                expandBounds(SubGridPoint(wp.x * 2, wp.y * 2))
            }
        }

        if (minX2 == Int.MAX_VALUE) {
            minX2 = 0; maxX2 = 32; minY2 = 0; maxY2 = 24
        }
        // Generous margin around schematic for detour tracks
        minX2 -= 6
        maxX2 += 6
        minY2 -= 6
        maxY2 += 6

        val routedWires = mutableListOf<RoutedWire>()
        val committedSegments = mutableListOf<OrthogonalSeg2>()

        // Track edge usage by netId: packed edge key -> netIds
        val hSegsByNet = mutableListOf<OrthogonalSeg2>()
        val vSegsByNet = mutableListOf<OrthogonalSeg2>()

        for (wire in circuit.wires) {
            val g1 = pinGridMap[PinRef(wire.fromCompId, wire.fromPin)] ?: continue
            val g2 = pinGridMap[PinRef(wire.toCompId, wire.toPin)] ?: continue
            val s1 = SubGridPoint(g1.x * 2, g1.y * 2)
            val s2 = SubGridPoint(g2.x * 2, g2.y * 2)
            val netId = netlist.pinToNode[PinRef(wire.fromCompId, wire.fromPin)] ?: -1

            if (s1 == s2) {
                routedWires.add(RoutedWire(wire.id, netId, listOf(s1)))
                continue
            }

            // Build candidate path from explicit waypoints first (if provided)
            val explicitPts: List<SubGridPoint>? = if (wire.waypoints.isNotEmpty()) {
                val list = mutableListOf(s1)
                for (wp in wire.waypoints) {
                    val sp = SubGridPoint(wp.x * 2, wp.y * 2)
                    if (sp != list.last()) list.add(sp)
                }
                if (s2 != list.last()) list.add(s2)
                simplifyCollinear(list)
            } else {
                null
            }

            val finalPoints: List<SubGridPoint> = if (
                explicitPts != null &&
                isExplicitPathClean(
                    points = explicitPts,
                    netId = netId,
                    startPin = s1,
                    endPin = s2,
                    bodyCells = bodyCells,
                    pinNetBySub = pinNetBySub,
                    otherSegments = committedSegments
                )
            ) {
                explicitPts
            } else {
                // Use A* Manhattan router (with guided waypoint hints if explicit path was partially broken)
                routeWithAStar(
                    start = s1,
                    goal = s2,
                    netId = netId,
                    minX2 = minX2,
                    maxX2 = maxX2,
                    minY2 = minY2,
                    maxY2 = maxY2,
                    bodyCells = bodyCells,
                    pinNetBySub = pinNetBySub,
                    committedSegments = committedSegments
                ) ?: fallbackDetour(s1, s2, netId, bodyCells, pinNetBySub, committedSegments)
            }

            val simplified = simplifyCollinear(finalPoints)
            routedWires.add(RoutedWire(wire.id, netId, simplified))
            for (i in 0 until simplified.size - 1) {
                val seg = OrthogonalSeg2(wire.id, netId, simplified[i], simplified[i + 1])
                committedSegments.add(seg)
                if (seg.isHorizontal) hSegsByNet.add(seg) else if (seg.isVertical) vSegsByNet.add(seg)
            }
        }

        // Compute perpendicular cross-net bridges
        val bridges = computeBridges(hSegsByNet, vSegsByNet)

        // Compute T-junction solder dots (strictly same-net 3+ orthogonal directions)
        val solderDots = computeSolderDots(circuit, netlist, routedWires)

        // Compute geometry quality diagnostics across ALL routed segments
        val diagnostics = validateRoutedGeometry(
            segments = committedSegments,
            bodyCells = bodyCells,
            pinNetBySub = pinNetBySub
        )

        return RoutedSchematic(
            netlist = netlist,
            wires = routedWires,
            segments = committedSegments,
            bridges = bridges,
            solderDots = solderDots,
            diagnostics = diagnostics
        )
    }

    private fun isExplicitPathClean(
        points: List<SubGridPoint>,
        netId: Int,
        startPin: SubGridPoint,
        endPin: SubGridPoint,
        bodyCells: Set<SubGridPoint>,
        pinNetBySub: Map<SubGridPoint, Set<Int>>,
        otherSegments: List<OrthogonalSeg2>
    ): Boolean {
        if (points.size < 2) return false
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            if (a.x2 != b.x2 && a.y2 != b.y2) return false
            if (!isSegmentClean(a, b, netId, startPin, endPin, bodyCells, pinNetBySub, otherSegments)) {
                return false
            }
        }
        return true
    }

    private fun isSegmentClean(
        a: SubGridPoint,
        b: SubGridPoint,
        netId: Int,
        startPin: SubGridPoint,
        endPin: SubGridPoint,
        bodyCells: Set<SubGridPoint>,
        pinNetBySub: Map<SubGridPoint, Set<Int>>,
        otherSegments: List<OrthogonalSeg2>
    ): Boolean {
        val dx = (b.x2 - a.x2).coerceIn(-1, 1)
        val dy = (b.y2 - a.y2).coerceIn(-1, 1)
        var cx = a.x2
        var cy = a.y2
        while (true) {
            val pt = SubGridPoint(cx, cy)
            if (pt != startPin && pt != endPin) {
                if (pt in bodyCells) return false
                val pinNets = pinNetBySub[pt]
                if (pinNets != null && pinNets.any { it != netId }) return false
            }
            if (cx == b.x2 && cy == b.y2) break
            cx += dx
            cy += dy
        }

        // Check collinear overlap and corner-touch against different nets
        val minX = min(a.x2, b.x2)
        val maxX = max(a.x2, b.x2)
        val minY = min(a.y2, b.y2)
        val maxY = max(a.y2, b.y2)
        val isHoriz = a.y2 == b.y2

        for (other in otherSegments) {
            if (other.netId == netId) continue
            if (isHoriz && other.isHorizontal && a.y2 == other.a.y2) {
                if (max(minX, other.minX2) <= min(maxX, other.maxX2)) return false
            } else if (!isHoriz && other.isVertical && a.x2 == other.a.x2) {
                if (max(minY, other.minY2) <= min(maxY, other.maxY2)) return false
            } else if (isHoriz && other.isVertical) {
                // Corner touch (endpoint of either segment lies on the other)
                val ix = other.a.x2
                val iy = a.y2
                if (ix in minX..maxX && iy in other.minY2..other.maxY2) {
                    val isEndpointOnThis = ix == minX || ix == maxX
                    val isEndpointOnOther = iy == other.minY2 || iy == other.maxY2
                    if (isEndpointOnThis || isEndpointOnOther) return false
                }
            } else if (!isHoriz && other.isHorizontal) {
                val ix = a.x2
                val iy = other.a.y2
                if (ix in other.minX2..other.maxX2 && iy in minY..maxY) {
                    val isEndpointOnThis = iy == minY || iy == maxY
                    val isEndpointOnOther = ix == other.minX2 || ix == other.maxX2
                    if (isEndpointOnThis || isEndpointOnOther) return false
                }
            }
        }
        return true
    }

    private data class AStarNode(
        val x2: Int,
        val y2: Int,
        val dir: Int, // -1=start, 0=+x, 1=-x, 2=+y, 3=-y
        val g: Int,
        val f: Int,
        val parent: AStarNode?
    ) : Comparable<AStarNode> {
        override fun compareTo(other: AStarNode): Int = gPlusHCompare(f, other.f, g, other.g)
    }

    private fun gPlusHCompare(f1: Int, f2: Int, g1: Int, g2: Int): Int {
        val c = f1.compareTo(f2)
        return if (c != 0) c else g1.compareTo(g2)
    }

    private fun routeWithAStar(
        start: SubGridPoint,
        goal: SubGridPoint,
        netId: Int,
        minX2: Int,
        maxX2: Int,
        minY2: Int,
        maxY2: Int,
        bodyCells: Set<SubGridPoint>,
        pinNetBySub: Map<SubGridPoint, Set<Int>>,
        committedSegments: List<OrthogonalSeg2>
    ): List<SubGridPoint>? {
        // Fast spatial lookup for committed segments
        val otherVertexPts = HashSet<SubGridPoint>()
        val otherHorizByY = HashMap<Int, MutableList<Pair<Int, Int>>>()
        val otherVertByX = HashMap<Int, MutableList<Pair<Int, Int>>>()
        val sameHorizByY = HashMap<Int, MutableList<Pair<Int, Int>>>()
        val sameVertByX = HashMap<Int, MutableList<Pair<Int, Int>>>()

        for (seg in committedSegments) {
            if (seg.netId == netId) {
                if (seg.isHorizontal) {
                    sameHorizByY.getOrPut(seg.a.y2) { mutableListOf() }.add(seg.minX2 to seg.maxX2)
                } else {
                    sameVertByX.getOrPut(seg.a.x2) { mutableListOf() }.add(seg.minY2 to seg.maxY2)
                }
            } else {
                otherVertexPts.add(seg.a)
                otherVertexPts.add(seg.b)
                if (seg.isHorizontal) {
                    otherHorizByY.getOrPut(seg.a.y2) { mutableListOf() }.add(seg.minX2 to seg.maxX2)
                } else {
                    otherVertByX.getOrPut(seg.a.x2) { mutableListOf() }.add(seg.minY2 to seg.maxY2)
                }
            }
        }

        fun onOtherH(x2: Int, y2: Int): Boolean =
            otherHorizByY[y2]?.any { x2 in it.first..it.second } == true

        fun onOtherV(x2: Int, y2: Int): Boolean =
            otherVertByX[x2]?.any { y2 in it.first..it.second } == true

        fun onSameH(x2: Int, y2: Int): Boolean =
            sameHorizByY[y2]?.any { x2 in it.first..it.second } == true

        fun onSameV(x2: Int, y2: Int): Boolean =
            sameVertByX[x2]?.any { y2 in it.first..it.second } == true

        fun isBlockedVertex(pt: SubGridPoint): Boolean {
            if (pt == start || pt == goal) return false
            if (pt in bodyCells) return true
            val pinNets = pinNetBySub[pt]
            if (pinNets != null && pinNets.any { it != netId }) return true
            if (pt in otherVertexPts) return true
            return false
        }

        val dxArr = intArrayOf(1, -1, 0, 0)
        val dyArr = intArrayOf(0, 0, 1, -1)

        val open = PriorityQueue<AStarNode>()
        val bestCost = HashMap<Long, Int>()

        fun stateKey(x2: Int, y2: Int, dir: Int): Long {
            val ox = (x2 - minX2).toLong() and 0xFFFFL
            val oy = (y2 - minY2).toLong() and 0xFFFFL
            val od = (dir + 1).toLong() and 0x7L
            return (ox shl 20) or (oy shl 4) or od
        }

        fun heuristic(x2: Int, y2: Int): Int =
            (abs(goal.x2 - x2) + abs(goal.y2 - y2)) * STEP_COST

        val root = AStarNode(start.x2, start.y2, -1, 0, heuristic(start.x2, start.y2), null)
        open.add(root)
        bestCost[stateKey(start.x2, start.y2, -1)] = 0

        var expansions = 0
        val maxExpansions = 60000

        while (open.isNotEmpty() && expansions < maxExpansions) {
            val cur = open.poll() ?: break
            expansions++

            if (cur.x2 == goal.x2 && cur.y2 == goal.y2) {
                val out = mutableListOf<SubGridPoint>()
                var p: AStarNode? = cur
                while (p != null) {
                    out.add(SubGridPoint(p.x2, p.y2))
                    p = p.parent
                }
                out.reverse()
                return out
            }

            val curKey = stateKey(cur.x2, cur.y2, cur.dir)
            if (cur.g > (bestCost[curKey] ?: Int.MAX_VALUE)) continue

            for (ndir in 0 until 4) {
                // Prevent immediate 180-degree reversal
                if (cur.dir != -1 && (cur.dir xor 1) == ndir) continue

                val nx2 = cur.x2 + dxArr[ndir]
                val ny2 = cur.y2 + dyArr[ndir]
                if (nx2 !in minX2..maxX2 || ny2 !in minY2..maxY2) continue

                val nextPt = SubGridPoint(nx2, ny2)
                if (isBlockedVertex(nextPt)) continue

                val isHorizMove = ndir <= 1
                // Cannot travel collinearly along another net's segment
                if (isHorizMove) {
                    if (onOtherH(cur.x2, cur.y2) && onOtherH(nx2, ny2)) continue
                    // Also cannot turn at an interior point on an existing vertical foreign segment
                    if (cur.dir != -1 && cur.dir != ndir && onOtherV(cur.x2, cur.y2)) continue
                } else {
                    if (onOtherV(cur.x2, cur.y2) && onOtherV(nx2, ny2)) continue
                    if (cur.dir != -1 && cur.dir != ndir && onOtherH(cur.x2, cur.y2)) continue
                }

                // Prevent turning at nextPt if nextPt lands on a foreign perpendicular segment (unless nextPt == goal)
                if (nextPt != goal) {
                    if (isHorizMove && onOtherH(nx2, ny2)) continue
                    if (!isHorizMove && onOtherV(nx2, ny2)) continue
                }

                var stepCost = STEP_COST
                if ((nx2 and 1) != 0 || (ny2 and 1) != 0) {
                    stepCost += HALF_GRID_PENALTY
                }
                if (cur.dir != -1 && cur.dir != ndir) {
                    stepCost += BEND_PENALTY
                }
                // Perpendicular crossing cost
                if (isHorizMove && onOtherV(nx2, ny2) && nextPt != goal) {
                    stepCost += CROSSING_PENALTY
                } else if (!isHorizMove && onOtherH(nx2, ny2) && nextPt != goal) {
                    stepCost += CROSSING_PENALTY
                }
                // Encourage sharing same-net trunks cleanly
                if (isHorizMove && onSameH(cur.x2, cur.y2) && onSameH(nx2, ny2)) {
                    stepCost = (stepCost + SAME_NET_BONUS).coerceAtLeast(2)
                } else if (!isHorizMove && onSameV(cur.x2, cur.y2) && onSameV(nx2, ny2)) {
                    stepCost = (stepCost + SAME_NET_BONUS).coerceAtLeast(2)
                }

                val ng = cur.g + stepCost
                val nKey = stateKey(nx2, ny2, ndir)
                if (ng < (bestCost[nKey] ?: Int.MAX_VALUE)) {
                    bestCost[nKey] = ng
                    val nf = ng + heuristic(nx2, ny2)
                    open.add(AStarNode(nx2, ny2, ndir, ng, nf, cur))
                }
            }
        }
        return null
    }

    private fun fallbackDetour(
        start: SubGridPoint,
        goal: SubGridPoint,
        netId: Int,
        bodyCells: Set<SubGridPoint>,
        pinNetBySub: Map<SubGridPoint, Set<Int>>,
        committedSegments: List<OrthogonalSeg2>
    ): List<SubGridPoint> {
        val c1 = SubGridPoint(goal.x2, start.y2)
        val c2 = SubGridPoint(start.x2, goal.y2)
        val p1 = listOf(start, c1, goal)
        if (isExplicitPathClean(p1, netId, start, goal, bodyCells, pinNetBySub, committedSegments)) return p1
        val p2 = listOf(start, c2, goal)
        if (isExplicitPathClean(p2, netId, start, goal, bodyCells, pinNetBySub, committedSegments)) return p2
        val offsets = (-24..24 step 1).sortedBy { abs(it) }
        for (dy in offsets) {
            val midY = min(start.y2, goal.y2) + dy
            val cand = listOf(start, SubGridPoint(start.x2, midY), SubGridPoint(goal.x2, midY), goal)
            if (isExplicitPathClean(cand, netId, start, goal, bodyCells, pinNetBySub, committedSegments)) return cand
        }
        for (dx in offsets) {
            val midX = min(start.x2, goal.x2) + dx
            val cand = listOf(start, SubGridPoint(midX, start.y2), SubGridPoint(midX, goal.y2), goal)
            if (isExplicitPathClean(cand, netId, start, goal, bodyCells, pinNetBySub, committedSegments)) return cand
        }
        return p1
    }

    private fun simplifyCollinear(pts: List<SubGridPoint>): List<SubGridPoint> {
        if (pts.size <= 2) return pts
        val result = mutableListOf(pts.first())
        for (i in 1 until pts.size - 1) {
            val prev = result.last()
            val cur = pts[i]
            val next = pts[i + 1]
            if (cur == prev) continue
            val colX = prev.x2 == cur.x2 && cur.x2 == next.x2
            val colY = prev.y2 == cur.y2 && cur.y2 == next.y2
            if (!colX && !colY) {
                result.add(cur)
            }
        }
        if (pts.last() != result.last()) result.add(pts.last())
        return result
    }

    private fun computeBridges(
        hSegs: List<OrthogonalSeg2>,
        vSegs: List<OrthogonalSeg2>
    ): List<WireBridge> {
        val bridges = mutableListOf<WireBridge>()
        val seen = HashSet<Pair<SubGridPoint, Int>>()
        for (h in hSegs) {
            val y = h.a.y2
            for (v in vSegs) {
                if (h.netId == v.netId) continue
                val x = v.a.x2
                // Strict interior crossing on BOTH segments
                if (x in (h.minX2 + 1) until h.maxX2 && y in (v.minY2 + 1) until v.maxY2) {
                    val pt = SubGridPoint(x, y)
                    if (seen.add(pt to h.netId)) {
                        bridges.add(WireBridge(center = pt, netId = h.netId, isHorizontal = true))
                    }
                }
            }
        }
        return bridges
    }

    private fun computeSolderDots(
        circuit: CircuitDefinition,
        netlist: CompiledNetlist,
        routedWires: List<RoutedWire>
    ): List<Pair<SubGridPoint, Int>> {
        // Key: (SubGridPoint, netId) -> bitmask of orthogonal dirs (0:+x, 1:-x, 2:+y, 3:-y)
        val dirsMap = HashMap<Pair<SubGridPoint, Int>, Int>()

        fun addDir(pt: SubGridPoint, netId: Int, dir: Int) {
            val k = pt to netId
            dirsMap[k] = (dirsMap[k] ?: 0) or (1 shl dir)
        }

        // Seed component lead stems into their pin's netId
        for (comp in circuit.components) {
            for ((pinName, gp) in comp.getPinGridPositions()) {
                val ref = PinRef(comp.id, pinName)
                val netId = netlist.pinToNode[ref] ?: continue
                val sp = SubGridPoint(gp.x * 2, gp.y * 2)
                val leadDir = componentPinInternalDir(comp, pinName, gp)
                if (leadDir != null) addDir(sp, netId, leadDir)
            }
        }

        for (rw in routedWires) {
            val pts = rw.points
            for (i in 0 until pts.size - 1) {
                val a = pts[i]
                val b = pts[i + 1]
                val fwd = when {
                    b.x2 > a.x2 -> 0
                    b.x2 < a.x2 -> 1
                    b.y2 > a.y2 -> 2
                    b.y2 < a.y2 -> 3
                    else -> continue
                }
                val rev = fwd xor 1
                val dx = (b.x2 - a.x2).coerceIn(-1, 1)
                val dy = (b.y2 - a.y2).coerceIn(-1, 1)
                var cx = a.x2
                var cy = a.y2
                while (true) {
                    val p = SubGridPoint(cx, cy)
                    if (p != a) addDir(p, rw.netId, rev)
                    if (p != b) addDir(p, rw.netId, fwd)
                    if (cx == b.x2 && cy == b.y2) break
                    cx += dx
                    cy += dy
                }
            }
        }

        val dots = mutableListOf<Pair<SubGridPoint, Int>>()
        for ((key, mask) in dirsMap) {
            if (Integer.bitCount(mask) >= 3) {
                dots.add(key)
            }
        }
        return dots
    }

    private fun validateRoutedGeometry(
        segments: List<OrthogonalSeg2>,
        bodyCells: Set<SubGridPoint>,
        pinNetBySub: Map<SubGridPoint, Set<Int>>
    ): RouterDiagnostics {
        var diag = 0
        var bodyHits = 0
        var foreignPinHits = 0
        var crossOverlaps = 0
        val details = mutableListOf<String>()

        for (seg in segments) {
            if (!seg.isHorizontal && !seg.isVertical) {
                diag++
                details.add("diag:${seg.wireId} (${seg.a.gx},${seg.a.gy})->(${seg.b.gx},${seg.b.gy})")
                continue
            }
            val dx = (seg.b.x2 - seg.a.x2).coerceIn(-1, 1)
            val dy = (seg.b.y2 - seg.a.y2).coerceIn(-1, 1)
            var cx = seg.a.x2
            var cy = seg.a.y2
            while (true) {
                val p = SubGridPoint(cx, cy)
                if (p != seg.a && p != seg.b) {
                    if (p in bodyCells) {
                        bodyHits++
                        if (details.size < 20) {
                            details.add("body:${seg.wireId}[net=${seg.netId}] at (${p.gx},${p.gy}) seg (${seg.a.gx},${seg.a.gy})->(${seg.b.gx},${seg.b.gy})")
                        }
                    }
                    val pinNets = pinNetBySub[p]
                    if (pinNets != null && pinNets.any { it != seg.netId }) {
                        foreignPinHits++
                        if (details.size < 20) {
                            details.add("pin:${seg.wireId}[net=${seg.netId}] at (${p.gx},${p.gy}) seg (${seg.a.gx},${seg.a.gy})->(${seg.b.gx},${seg.b.gy})")
                        }
                    }
                }
                if (cx == seg.b.x2 && cy == seg.b.y2) break
                cx += dx
                cy += dy
            }
        }

        for (i in segments.indices) {
            val s1 = segments[i]
            for (j in i + 1 until segments.size) {
                val s2 = segments[j]
                if (s1.netId == s2.netId) continue
                if (s1.isHorizontal && s2.isHorizontal && s1.a.y2 == s2.a.y2) {
                    if (max(s1.minX2, s2.minX2) <= min(s1.maxX2, s2.maxX2)) {
                        crossOverlaps++
                        if (details.size < 20) {
                            details.add("h-overlap:${s1.wireId}&${s2.wireId} y=${s1.a.gy}")
                        }
                    }
                } else if (s1.isVertical && s2.isVertical && s1.a.x2 == s2.a.x2) {
                    if (max(s1.minY2, s2.minY2) <= min(s1.maxY2, s2.maxY2)) {
                        crossOverlaps++
                        if (details.size < 20) {
                            details.add("v-overlap:${s1.wireId}&${s2.wireId} x=${s1.a.gx}")
                        }
                    }
                }
            }
        }

        return RouterDiagnostics(
            diagonalSegments = diag,
            bodyCollisions = bodyHits,
            foreignPinCollisions = foreignPinHits,
            crossNetOverlaps = crossOverlaps,
            violationDetails = details
        )
    }

    private data class ComponentFootprint(
        val interiorBody: Set<SubGridPoint>,
        val pinStems: Set<SubGridPoint>
    )

    private fun componentKeepOutCells(comp: CircuitComponent): ComponentFootprint {
        val cx2 = comp.gridX * 2
        val cy2 = comp.gridY * 2
        val mirrored = (comp.params["mirror"] ?: 0.0) >= 0.5
        val rot = ((comp.rotation % 360) + 360) % 360

        fun transform(lx2: Int, ly2: Int): SubGridPoint {
            val mx = if (mirrored && (comp.type == ComponentType.NPN_BJT || comp.type == ComponentType.NMOS || comp.type == ComponentType.SPDT_RELAY)) -lx2 else lx2
            val (rx, ry) = when (rot) {
                90 -> -ly2 to mx
                180 -> -mx to -ly2
                270 -> ly2 to -mx
                else -> mx to ly2
            }
            return SubGridPoint(cx2 + rx, cy2 + ry)
        }

        val interior = HashSet<SubGridPoint>()
        val stems = HashSet<SubGridPoint>()
        fun addRect(x1: Int, x2: Int, y1: Int, y2: Int) {
            for (x in x1..x2) for (y in y1..y2) interior.add(transform(x, y))
        }

        when (comp.type) {
            ComponentType.GROUND -> {
                addRect(-1, 1, 1, 2)
            }
            ComponentType.RESISTOR,
            ComponentType.CAPACITOR,
            ComponentType.INDUCTOR,
            ComponentType.DIODE,
            ComponentType.LED -> {
                addRect(-2, 2, -1, 1)
                interior.add(transform(-3, 0))
                interior.add(transform(3, 0))
            }
            ComponentType.RGB_LED -> {
                addRect(-1, 1, -1, 1)
            }
            ComponentType.VOLTAGE_DC,
            ComponentType.VOLTAGE_AC,
            ComponentType.VOLTAGE_PULSE,
            ComponentType.VOLTMETER -> {
                addRect(-1, 1, -1, 1)
                interior.add(transform(0, -3))
                interior.add(transform(0, -2))
                interior.add(transform(0, 2))
                interior.add(transform(0, 3))
            }
            ComponentType.NPN_BJT,
            ComponentType.NMOS -> {
                addRect(-1, 2, -2, 2)
                interior.add(transform(-3, 0))
                interior.add(transform(-2, 0))
                interior.add(transform(2, -3))
                interior.add(transform(2, 3))
            }
            ComponentType.OPAMP -> {
                addRect(-2, 2, -2, 2)
                interior.add(transform(-3, -2))
                interior.add(transform(-3, 2))
                interior.add(transform(3, 0))
            }
            ComponentType.LOGIC_AND,
            ComponentType.LOGIC_OR,
            ComponentType.LOGIC_XOR -> {
                addRect(-2, 2, -2, 2)
                interior.add(transform(-3, -2))
                interior.add(transform(-3, 2))
                interior.add(transform(3, 0))
            }
            ComponentType.LOGIC_NOT -> {
                addRect(-2, 2, -2, 2)
                interior.add(transform(-3, 0))
                interior.add(transform(3, 0))
            }
            ComponentType.TIMER_555 -> {
                addRect(-4, 4, -4, 4)
                interior.add(transform(-2, -5))
                interior.add(transform(2, -5))
                interior.add(transform(0, 5))
                interior.add(transform(-5, -2))
                interior.add(transform(-5, 0))
                interior.add(transform(-5, 2))
                interior.add(transform(5, 0))
                interior.add(transform(5, 2))
            }
            ComponentType.GILBERT_CELL,
            ComponentType.DFF -> {
                addRect(-3, 3, -3, 3)
            }
            ComponentType.ADC_4BIT,
            ComponentType.DAC_4BIT -> {
                addRect(-3, 3, -3, 5)
            }
            ComponentType.SEVEN_SEG_DECODER -> {
                addRect(-3, 3, -7, 7)
            }
            ComponentType.SEVEN_SEG_DISPLAY -> {
                addRect(-5, 5, -7, 7)
            }
            ComponentType.SPDT_RELAY -> {
                addRect(-4, 6, -3, 3)
                interior.add(transform(-4, -3))
                interior.add(transform(-4, 3))
                interior.add(transform(4, -3))
                interior.add(transform(2, 3))
                interior.add(transform(6, 3))
            }
            ComponentType.TRANSFORMER -> {
                addRect(-3, 3, -3, 3)
            }
            ComponentType.SWITCH_SPST -> {
                addRect(-1, 1, -1, 1)
            }
        }

        // Never block the component's own pin coordinates
        for ((_, gp) in comp.getPinGridPositions()) {
            val sp = SubGridPoint(gp.x * 2, gp.y * 2)
            interior.remove(sp)
            stems.add(sp)
        }
        return ComponentFootprint(interior, stems)
    }

    fun componentPinInternalDir(comp: CircuitComponent, pinName: String, gp: GridPoint): Int? {
        val rawVec: Pair<Int, Int> = when (comp.type) {
            ComponentType.GROUND -> 0 to 1
            ComponentType.RESISTOR,
            ComponentType.CAPACITOR,
            ComponentType.INDUCTOR,
            ComponentType.DIODE,
            ComponentType.LED,
            ComponentType.SWITCH_SPST,
            ComponentType.VOLTAGE_DC,
            ComponentType.VOLTAGE_AC,
            ComponentType.VOLTAGE_PULSE,
            ComponentType.VOLTMETER -> {
                val dx = comp.gridX - gp.x
                val dy = comp.gridY - gp.y
                return when {
                    abs(dx) >= abs(dy) && dx != 0 -> if (dx > 0) 0 else 1
                    dy != 0 -> if (dy > 0) 2 else 3
                    else -> null
                }
            }
            ComponentType.OPAMP,
            ComponentType.LOGIC_AND,
            ComponentType.LOGIC_OR,
            ComponentType.LOGIC_XOR,
            ComponentType.LOGIC_NOT -> if (pinName == "out") (-1 to 0) else (1 to 0)
            ComponentType.RGB_LED -> if (pinName == "cathode") (1 to 0) else (-1 to 0)
            ComponentType.DFF -> if (pinName == "q" || pinName == "qbar") (-1 to 0) else (1 to 0)
            ComponentType.ADC_4BIT -> if (pinName == "in" || pinName == "clock") (1 to 0) else (-1 to 0)
            ComponentType.DAC_4BIT -> if (pinName == "out") (-1 to 0) else (1 to 0)
            ComponentType.SEVEN_SEG_DECODER -> if (pinName in setOf("a", "b", "c", "d")) (1 to 0) else (-1 to 0)
            ComponentType.SEVEN_SEG_DISPLAY -> if (pinName == "gnd") (-1 to 0) else (1 to 0)
            ComponentType.TIMER_555 -> when (pinName) {
                "vcc", "rst" -> 0 to 1
                "gnd" -> 0 to -1
                "out", "ctrl" -> -1 to 0
                else -> 1 to 0
            }
            ComponentType.GILBERT_CELL -> when (pinName) {
                "vcc" -> 0 to 1
                "gnd" -> 0 to -1
                "out" -> -1 to 0
                else -> 1 to 0
            }
            ComponentType.NPN_BJT,
            ComponentType.NMOS -> {
                val mirrored = (comp.params["mirror"] ?: 0.0) >= 0.5
                when (pinName) {
                    "collector", "drain" -> 0 to 1
                    "emitter", "source" -> 0 to -1
                    else -> if (mirrored) (-1 to 0) else (1 to 0)
                }
            }
            ComponentType.SPDT_RELAY -> when (pinName) {
                "coilP", "com" -> 0 to 1
                else -> 0 to -1
            }
            ComponentType.TRANSFORMER -> when (pinName) {
                "p1", "s1" -> 0 to 1
                else -> 0 to -1
            }
        }
        val (vx, vy) = when (((comp.rotation % 360) + 360) % 360) {
            90 -> -rawVec.second to rawVec.first
            180 -> -rawVec.first to -rawVec.second
            270 -> rawVec.second to -rawVec.first
            else -> rawVec.first to rawVec.second
        }
        return when {
            vx > 0 -> 0
            vx < 0 -> 1
            vy > 0 -> 2
            vy < 0 -> 3
            else -> null
        }
    }
}
