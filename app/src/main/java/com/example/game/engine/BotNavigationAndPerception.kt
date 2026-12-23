package com.example.game.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class WorldNavGraph {
    companion object {
        const val GRID_SIZE = 30
        const val CELL_SIZE = 19.6f
        const val ORIGIN = -294.0f // 30 * 19.6 = 588m (-294..+294)
        const val TOTAL_NODES = GRID_SIZE * GRID_SIZE
    }

    private val walkable = BooleanArray(TOTAL_NODES) { true }

    // Pre-allocated A* scratch buffers (zero GC allocation during gameplay)
    private val gScore = FloatArray(TOTAL_NODES)
    private val fScore = FloatArray(TOTAL_NODES)
    private val cameFrom = IntArray(TOTAL_NODES)
    private val closed = BooleanArray(TOTAL_NODES)
    private val inOpen = BooleanArray(TOTAL_NODES)
    private val openList = IntArray(TOTAL_NODES)
    private val rawPath = IntArray(TOTAL_NODES)

    fun rebuild(colliders: List<BoxCollider>) {
        val margin = 3.25f
        for (gx in 0 until GRID_SIZE) {
            val wx = cellCenter(gx)
            for (gz in 0 until GRID_SIZE) {
                val wz = cellCenter(gz)
                val idx = gx * GRID_SIZE + gz
                val gy = TerrainSampler.getGroundHeight(wx, wz)
                var blocked = gy > 9.5f // Steep boundary mountains unwalkable
                if (!blocked) {
                    for (c in colliders) {
                        if (gy + 1.85f >= c.minY && c.maxY > gy + 0.45f) {
                            if (wx + margin >= c.minX && wx - margin <= c.maxX &&
                                wz + margin >= c.minZ && wz - margin <= c.maxZ
                            ) {
                                blocked = true
                                break
                            }
                        }
                    }
                }
                walkable[idx] = !blocked
            }
        }
    }

    fun isWalkableWorld(x: Float, z: Float): Boolean {
        val gx = worldToGrid(x)
        val gz = worldToGrid(z)
        return walkable[gx * GRID_SIZE + gz]
    }

    fun findPath(
        startX: Float, startZ: Float,
        goalX: Float, goalZ: Float,
        outX: FloatArray, outZ: FloatArray
    ): Int {
        val startNode = findNearestWalkableNode(worldToGrid(startX), worldToGrid(startZ))
        val goalNode = findNearestWalkableNode(worldToGrid(goalX), worldToGrid(goalZ))
        if (startNode < 0 || goalNode < 0) return 0
        if (startNode == goalNode) {
            outX[0] = goalX
            outZ[0] = goalZ
            return 1
        }

        for (i in 0 until TOTAL_NODES) {
            gScore[i] = 1e9f
            fScore[i] = 1e9f
            cameFrom[i] = -1
            closed[i] = false
            inOpen[i] = false
        }

        val goalGx = goalNode / GRID_SIZE
        val goalGz = goalNode % GRID_SIZE

        gScore[startNode] = 0f
        fScore[startNode] = heuristic(startNode / GRID_SIZE, startNode % GRID_SIZE, goalGx, goalGz)
        var openCount = 1
        openList[0] = startNode
        inOpen[startNode] = true

        var found = false
        var expansions = 0
        while (openCount > 0 && expansions < 360) {
            expansions++
            var bestPos = 0
            var bestF = fScore[openList[0]]
            for (k in 1 until openCount) {
                val f = fScore[openList[k]]
                if (f < bestF) {
                    bestF = f
                    bestPos = k
                }
            }
            val current = openList[bestPos]
            openList[bestPos] = openList[--openCount]
            inOpen[current] = false

            if (current == goalNode) {
                found = true
                break
            }
            closed[current] = true

            val cx = current / GRID_SIZE
            val cz = current % GRID_SIZE
            for (dx in -1..1) {
                val nx = cx + dx
                if (nx !in 0 until GRID_SIZE) continue
                for (dz in -1..1) {
                    if (dx == 0 && dz == 0) continue
                    val nz = cz + dz
                    if (nz !in 0 until GRID_SIZE) continue
                    val nIdx = nx * GRID_SIZE + nz
                    if (!walkable[nIdx] || closed[nIdx]) continue
                    // Prevent diagonal corner cutting through walls
                    if (dx != 0 && dz != 0) {
                        if (!walkable[(cx + dx) * GRID_SIZE + cz] || !walkable[cx * GRID_SIZE + (cz + dz)]) continue
                    }
                    val stepCost = if (dx != 0 && dz != 0) 1.414f else 1.0f
                    val tentativeG = gScore[current] + stepCost
                    if (tentativeG < gScore[nIdx]) {
                        cameFrom[nIdx] = current
                        gScore[nIdx] = tentativeG
                        fScore[nIdx] = tentativeG + heuristic(nx, nz, goalGx, goalGz)
                        if (!inOpen[nIdx]) {
                            openList[openCount++] = nIdx
                            inOpen[nIdx] = true
                        }
                    }
                }
            }
        }

        if (!found) {
            outX[0] = cellCenter(goalGx)
            outZ[0] = cellCenter(goalGz)
            return 1
        }

        var len = 0
        var cur = goalNode
        while (cur != -1 && cur != startNode && len < TOTAL_NODES) {
            rawPath[len++] = cur
            cur = cameFrom[cur]
        }

        val maxOut = min(len, outX.size)
        for (i in 0 until maxOut) {
            val node = rawPath[len - 1 - i]
            outX[i] = cellCenter(node / GRID_SIZE)
            outZ[i] = cellCenter(node % GRID_SIZE)
        }
        return maxOut
    }

    fun findNearestCover(
        botX: Float, botZ: Float,
        threatX: Float, threatZ: Float,
        colliders: List<BoxCollider>,
        sectorBounds: SectorBounds? = null
    ): Pair<Float, Float>? {
        var bestScore = 1e9f
        var bestX = botX
        var bestZ = botZ
        var found = false

        val botY = TerrainSampler.getGroundHeight(botX, botZ) + 1.3f
        val threatY = TerrainSampler.getGroundHeight(threatX, threatZ) + 1.3f

        for (c in colliders) {
            val cx = (c.minX + c.maxX) * 0.5f
            val cz = (c.minZ + c.maxZ) * 0.5f
            val dxB = cx - botX
            val dzB = cz - botZ
            val distSq = dxB * dxB + dzB * dzB
            if (distSq > 48f * 48f || distSq < 4f) continue
            if (c.maxY - c.minY < 1.3f) continue

            // Test 4 offsets around collider
            val halfX = (c.maxX - c.minX) * 0.5f + 1.4f
            val halfZ = (c.maxZ - c.minZ) * 0.5f + 1.4f
            val candidatesX = floatArrayOf(cx + halfX, cx - halfX, cx, cx)
            val candidatesZ = floatArrayOf(cz, cz, cz + halfZ, cz - halfZ)

            for (k in 0 until 4) {
                val px = candidatesX[k]
                val pz = candidatesZ[k]
                val inside = if (sectorBounds != null) {
                    sectorBounds.contains(px, pz, margin = 2.5f)
                } else {
                    val bound = WorldConstants.PLAYABLE_HALF_SIZE
                    abs(px) <= bound && abs(pz) <= bound
                }
                if (!inside) continue
                val py = TerrainSampler.getGroundHeight(px, pz) + 1.3f
                // Good cover blocks LOS to threat!
                if (!hasLineOfSight(px, py, pz, threatX, threatY, threatZ, colliders)) {
                    val d = sqrt((px - botX) * (px - botX) + (pz - botZ) * (pz - botZ))
                    if (d < bestScore) {
                        bestScore = d
                        bestX = px
                        bestZ = pz
                        found = true
                    }
                }
            }
        }
        return if (found) bestX to bestZ else null
    }

    private fun findNearestWalkableNode(gx: Int, gz: Int): Int {
        if (walkable[gx * GRID_SIZE + gz]) return gx * GRID_SIZE + gz
        for (rad in 1..4) {
            for (dx in -rad..rad) {
                val nx = gx + dx
                if (nx !in 0 until GRID_SIZE) continue
                for (dz in -rad..rad) {
                    val nz = gz + dz
                    if (nz !in 0 until GRID_SIZE) continue
                    val idx = nx * GRID_SIZE + nz
                    if (walkable[idx]) return idx
                }
            }
        }
        return -1
    }

    private fun worldToGrid(v: Float): Int =
        ((v - ORIGIN) / CELL_SIZE).toInt().coerceIn(0, GRID_SIZE - 1)

    private fun cellCenter(g: Int): Float = ORIGIN + (g + 0.5f) * CELL_SIZE

    private fun heuristic(x1: Int, z1: Int, x2: Int, z2: Int): Float {
        val dx = abs(x1 - x2).toFloat()
        val dz = abs(z1 - z2).toFloat()
        return max(dx, dz) + 0.414f * min(dx, dz)
    }
}

fun hasLineOfSight(
    x1: Float, y1: Float, z1: Float,
    x2: Float, y2: Float, z2: Float,
    colliders: List<BoxCollider>
): Boolean {
    val dx = x2 - x1
    val dy = y2 - y1
    val dz = z2 - z1
    val distSq = dx * dx + dy * dy + dz * dz
    if (distSq < 0.04f) return true

    // 1. Check solid building/pyramid/rock AABBs via slab intersection
    for (c in colliders) {
        if (segmentIntersectsAabb(x1, y1, z1, dx, dy, dz, c)) {
            return false
        }
    }

    // 2. Check terrain hill occlusion at coarse samples for performance
    val dist = sqrt(distSq)
    if (dist > 14f) {
        val samples = (dist / 12f).toInt().coerceIn(1, 7)
        for (s in 1..samples) {
            val t = s.toFloat() / (samples + 1)
            val sx = x1 + dx * t
            val sy = y1 + dy * t
            val sz = z1 + dz * t
            if (TerrainSampler.getGroundHeight(sx, sz) > sy + 0.35f) {
                return false
            }
        }
    }
    return true
}

private fun segmentIntersectsAabb(
    ox: Float, oy: Float, oz: Float,
    dx: Float, dy: Float, dz: Float,
    box: BoxCollider
): Boolean {
    var tMin = 0.0f
    var tMax = 1.0f

    // X slab
    if (abs(dx) < 1e-6f) {
        if (ox < box.minX || ox > box.maxX) return false
    } else {
        val inv = 1f / dx
        var t1 = (box.minX - ox) * inv
        var t2 = (box.maxX - ox) * inv
        if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
        tMin = max(tMin, t1)
        tMax = min(tMax, t2)
        if (tMin > tMax) return false
    }

    // Y slab
    if (abs(dy) < 1e-6f) {
        if (oy < box.minY || oy > box.maxY) return false
    } else {
        val inv = 1f / dy
        var t1 = (box.minY - oy) * inv
        var t2 = (box.maxY - oy) * inv
        if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
        tMin = max(tMin, t1)
        tMax = min(tMax, t2)
        if (tMin > tMax) return false
    }

    // Z slab
    if (abs(dz) < 1e-6f) {
        if (oz < box.minZ || oz > box.maxZ) return false
    } else {
        val inv = 1f / dz
        var t1 = (box.minZ - oz) * inv
        var t2 = (box.maxZ - oz) * inv
        if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
        tMin = max(tMin, t1)
        tMax = min(tMax, t2)
        if (tMin > tMax) return false
    }

    return tMax > tMin && tMin < 0.99f && tMax > 0.01f
}
