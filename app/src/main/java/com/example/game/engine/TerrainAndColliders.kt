package com.example.game.engine

import com.example.game.model.WorldSector
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class BoxCollider(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
    val minY: Float,
    val maxY: Float
)

data class TerrainChunk(
    val centerX: Float,
    val centerZ: Float,
    val mesh: GpuMesh
)

data class SectorBounds(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float
) {
    val centerX: Float get() = (minX + maxX) * 0.5f
    val centerZ: Float get() = (minZ + maxZ) * 0.5f
    val halfSpanX: Float get() = (maxX - minX) * 0.5f
    val halfSpanZ: Float get() = (maxZ - minZ) * 0.5f
    val minHalfSpan: Float get() = min(halfSpanX, halfSpanZ)

    fun clampX(x: Float, margin: Float = 0f): Float = x.coerceIn(minX + margin, maxX - margin)
    fun clampZ(z: Float, margin: Float = 0f): Float = z.coerceIn(minZ + margin, maxZ - margin)
    fun contains(x: Float, z: Float, margin: Float = 0f): Boolean =
        x in (minX + margin)..(maxX - margin) && z in (minZ + margin)..(maxZ - margin)
}

object WorldConstants {
    const val WORLD_HALF_SIZE = 340f
    const val PLAYABLE_HALF_SIZE = 286f
    const val CHUNK_GRID = 4
    const val CHUNK_SIZE = (WORLD_HALF_SIZE * 2f) / CHUNK_GRID // 170m

    const val LAB_FACILITY_CX = 195f
    const val LAB_FACILITY_CZ = -195f

    const val INDUSTRY_CX = -195f
    const val INDUSTRY_CZ = 195f

    const val VILLAGE_CX = 195f
    const val VILLAGE_CZ = 195f

    val METROPOLIS_BOUNDS = SectorBounds(minX = -132f, maxX = 68f, minZ = -132f, maxZ = 68f)
    val MEGA_LAB_BOUNDS = SectorBounds(minX = 124f, maxX = 266f, minZ = -266f, maxZ = -124f)
    val INDUSTRY_BOUNDS = SectorBounds(minX = -266f, maxX = -124f, minZ = 124f, maxZ = 266f)
    val VILLAGE_BOUNDS = SectorBounds(minX = 124f, maxX = 266f, minZ = 124f, maxZ = 266f)

    fun boundsFor(sector: WorldSector): SectorBounds = when (sector) {
        WorldSector.METROPOLIS -> METROPOLIS_BOUNDS
        WorldSector.MEGA_LAB -> MEGA_LAB_BOUNDS
        WorldSector.ABANDONED_INDUSTRY -> INDUSTRY_BOUNDS
        WorldSector.WOODEN_VILLAGE -> VILLAGE_BOUNDS
    }
}

object TerrainSampler {

    fun classifySector(x: Float, z: Float): WorldSector {
        return when {
            x >= 100f && z < 80f -> WorldSector.MEGA_LAB
            x >= 95f && z >= 80f -> WorldSector.WOODEN_VILLAGE
            x <= -95f && z >= 85f -> WorldSector.ABANDONED_INDUSTRY
            else -> WorldSector.METROPOLIS
        }
    }

    fun getGroundHeight(x: Float, z: Float): Float {
        // 1. Flat Metropolis urban district & avenues (sealed inside [-132, 68])
        val cityMask = smoothBoxMask(x, z, -142f, 78f, -142f, 78f, 16f)

        // 2. Wide flat titanium campus for Apex Mega Lab (Northeast sealed inside [124, 266] x [-266, -124])
        val labMask = smoothBoxMask(x, z, 120f, 270f, -270f, -120f, 14f)

        // 3. Weathered concrete apron for Abandoned Industry (Southwest sealed inside [-266, -124] x [124, 266])
        val indMask = smoothBoxMask(x, z, -270f, -120f, 120f, 270f, 14f)

        // 4. Gently leveled Village Commons & dirt crossroads inside rolling woodland valley (Southeast)
        val villageCommonsMask = smoothBoxMask(x, z, 145f, 245f, 145f, 245f, 26f)
        val villageLaneH = smoothBoxMask(x, z, 128f, 262f, 189f, 201f, 8f)
        val villageLaneV = smoothBoxMask(x, z, 189f, 201f, 128f, 262f, 8f)
        val villageFlat = max(villageCommonsMask * 0.85f, max(villageLaneH, villageLaneV))

        // Natural rolling terrain relief outside flat complexes
        var rollingH = (
            sin(x * 0.038f + cos(z * 0.029f) * 1.2f) * 1.9f +
            cos(z * 0.044f - sin(x * 0.026f) * 1.1f) * 1.6f +
            sin((x + z) * 0.019f) * 1.7f
        ) + 1.8f
        rollingH = max(0f, rollingH)

        // Towering cliff barriers completely separating all 4 arenas so sightlines never leak between biomes
        var dividerRidge = 0f
        if (x in 76f..118f && z in -290f..290f) {
            val t = (1f - abs(x - 97f) / 21f).coerceIn(0f, 1f)
            val jag = 0.84f + 0.16f * sin(z * 0.07f)
            dividerRidge = max(dividerRidge, t * t * 52f * jag)
        }
        if (z in 76f..118f && x in -290f..290f) {
            val t = (1f - abs(z - 97f) / 21f).coerceIn(0f, 1f)
            val jag = 0.84f + 0.16f * cos(x * 0.07f)
            dividerRidge = max(dividerRidge, t * t * 52f * jag)
        }
        if (x in -118f..118f && z > 88f) {
            val t = (1f - abs(x - 0f) / 118f).coerceIn(0f, 1f)
            dividerRidge = max(dividerRidge, t * t * 44f)
        }

        // Tall perimeter mountain ring enclosing every sector's outer edge
        val edgeDist = max(abs(x), abs(z))
        var mountainH = 0f
        if (edgeDist > 274f) {
            val t = ((edgeDist - 274f) / 48f).coerceIn(0f, 1.35f)
            val ridge = 0.72f + 0.28f * sin(x * 0.08f) * cos(z * 0.08f)
            mountainH = t * t * 54f * ridge
        }

        val flatten = max(max(cityMask, labMask), max(indMask, villageFlat))
        val baseH = rollingH * (1f - flatten) + labMask * 0.8f + indMask * 0.25f + villageFlat * 0.4f
        return baseH + dividerRidge + mountainH
    }

    fun getSupportSurfaceHeight(
        x: Float,
        currentY: Float,
        z: Float,
        colliders: List<BoxCollider>
    ): Float {
        var support = getGroundHeight(x, z)
        for (c in colliders) {
            if (x >= c.minX - 0.15f && x <= c.maxX + 0.15f &&
                z >= c.minZ - 0.15f && z <= c.maxZ + 0.15f &&
                c.maxY <= currentY + 0.45f && c.maxY > support
            ) {
                support = c.maxY
            }
        }
        return support
    }

    fun isMetropolisRoad(x: Float, z: Float): Boolean {
        if (x > 65f || z > 65f || x < -145f || z < -145f) return false
        val onXRoad = abs(x) < 5.5f || abs(x - 48f) < 4.8f || abs(x + 48f) < 4.8f
        val onZRoad = abs(z) < 5.5f || abs(z - 48f) < 4.8f || abs(z + 48f) < 4.8f
        return onXRoad || onZRoad
    }

    fun isVillageDirtRoad(x: Float, z: Float): Boolean {
        if (x !in 124f..266f || z !in 124f..266f) return false
        val onNS = abs(x - WorldConstants.VILLAGE_CX) < 4.4f && z in 128f..262f
        val onEW = abs(z - WorldConstants.VILLAGE_CZ) < 4.4f && x in 128f..262f
        val inSquare = abs(x - WorldConstants.VILLAGE_CX) < 12f && abs(z - WorldConstants.VILLAGE_CZ) < 12f
        return onNS || onEW || inSquare
    }

    private fun smoothBoxMask(
        x: Float, z: Float,
        minX: Float, maxX: Float,
        minZ: Float, maxZ: Float,
        feather: Float
    ): Float {
        val dx = max(minX - x, x - maxX).coerceAtLeast(0f)
        val dz = max(minZ - z, z - maxZ).coerceAtLeast(0f)
        val dist = sqrt(dx * dx + dz * dz)
        val t = (1f - dist / feather).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

object TerrainChunkGenerator {
    fun buildAllChunks(): List<TerrainChunk> {
        val chunks = ArrayList<TerrainChunk>(WorldConstants.CHUNK_GRID * WorldConstants.CHUNK_GRID)
        val start = -WorldConstants.WORLD_HALF_SIZE
        val size = WorldConstants.CHUNK_SIZE
        val steps = 30

        for (gx in 0 until WorldConstants.CHUNK_GRID) {
            for (gz in 0 until WorldConstants.CHUNK_GRID) {
                val minX = start + gx * size
                val minZ = start + gz * size
                val mesh = buildChunkMesh(minX, minZ, size, steps)
                chunks.add(TerrainChunk(minX + size * 0.5f, minZ + size * 0.5f, mesh))
            }
        }
        return chunks
    }

    private fun buildChunkMesh(minX: Float, minZ: Float, size: Float, steps: Int): GpuMesh {
        val builder = MeshBuilder((steps + 1) * (steps + 1))
        val stepSize = size / steps
        val eps = 0.8f

        val indicesGrid = Array(steps + 1) { IntArray(steps + 1) }

        for (ix in 0..steps) {
            val x = minX + ix * stepSize
            for (iz in 0..steps) {
                val z = minZ + iz * stepSize
                val y = TerrainSampler.getGroundHeight(x, z)

                val hL = TerrainSampler.getGroundHeight(x - eps, z)
                val hR = TerrainSampler.getGroundHeight(x + eps, z)
                val hD = TerrainSampler.getGroundHeight(x, z - eps)
                val hU = TerrainSampler.getGroundHeight(x, z + eps)
                var nx = hL - hR
                var ny = 2f * eps
                var nz = hD - hU
                val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
                nx /= len; ny /= len; nz /= len

                val (r, g, b, emissive, surfType) = sampleGroundMaterial(x, z, y, ny)
                indicesGrid[ix][iz] = builder.addVertex(x, y, z, nx, ny, nz, r, g, b, emissive, surfType)
            }
        }

        for (ix in 0 until steps) {
            for (iz in 0 until steps) {
                val a = indicesGrid[ix][iz]
                val b = indicesGrid[ix][iz + 1]
                val c = indicesGrid[ix + 1][iz + 1]
                val d = indicesGrid[ix + 1][iz]
                builder.addTriangle(a, b, c)
                builder.addTriangle(a, c, d)
            }
        }

        return builder.buildGpuMesh()
    }

    private data class GroundMat(
        val r: Float, val g: Float, val b: Float,
        val emissive: Float, val surfType: Float
    )

    private fun sampleGroundMaterial(x: Float, z: Float, y: Float, ny: Float): GroundMat {
        if (y > 9.5f || ny < 0.82f) {
            return GroundMat(0.24f, 0.22f, 0.21f, 0f, 0.72f)
        }

        if (TerrainSampler.isMetropolisRoad(x, z)) {
            val isCenterStripe = (abs(x) < 0.35f || abs(x - 48f) < 0.35f || abs(x + 48f) < 0.35f ||
                abs(z) < 0.35f || abs(z - 48f) < 0.35f || abs(z + 48f) < 0.35f)
            return if (isCenterStripe && ((x.toInt() + z.toInt()) and 3) == 0) {
                GroundMat(0.18f, 0.82f, 0.96f, 0.45f, 0.48f)
            } else {
                GroundMat(0.10f, 0.11f, 0.14f, 0f, 0.48f)
            }
        }

        val sector = TerrainSampler.classifySector(x, z)
        return when (sector) {
            WorldSector.METROPOLIS -> {
                val isPark = (x in -42f..-8f && z in -42f..-8f) ||
                    (x in 8f..42f && z in 8f..42f) ||
                    (x in -42f..-8f && z in 8f..42f) ||
                    (x in 8f..42f && z in -42f..-8f)
                if (isPark) {
                    GroundMat(0.15f, 0.39f, 0.16f, 0f, 0.95f)
                } else {
                    GroundMat(0.18f, 0.21f, 0.24f, 0f, 0.45f)
                }
            }
            WorldSector.MEGA_LAB -> {
                val dxL = abs(x - WorldConstants.LAB_FACILITY_CX)
                val dzL = abs(z - WorldConstants.LAB_FACILITY_CZ)
                val onConduit = (dxL < 1.2f && dzL < 64f) || (dzL < 1.2f && dxL < 64f) ||
                    abs(max(dxL, dzL) - 24f) < 0.9f
                when {
                    onConduit -> GroundMat(0.18f, 0.88f, 0.98f, 0.65f, 0.35f)
                    dxL < 68f && dzL < 68f -> GroundMat(0.24f, 0.27f, 0.31f, 0f, 0.38f)
                    else -> GroundMat(0.21f, 0.26f, 0.24f, 0f, 0.78f)
                }
            }
            WorldSector.ABANDONED_INDUSTRY -> {
                val mossNoise = sin(x * 0.14f) * cos(z * 0.13f)
                val dxI = abs(x - WorldConstants.INDUSTRY_CX)
                val dzI = abs(z - WorldConstants.INDUSTRY_CZ)
                when {
                    mossNoise > 0.36f -> GroundMat(0.19f, 0.31f, 0.16f, 0f, 0.90f)
                    dxI < 58f && dzI < 58f -> GroundMat(0.21f, 0.21f, 0.20f, 0f, 0.56f)
                    else -> GroundMat(0.26f, 0.22f, 0.18f, 0f, 0.68f)
                }
            }
            WorldSector.WOODEN_VILLAGE -> {
                if (TerrainSampler.isVillageDirtRoad(x, z)) {
                    GroundMat(0.45f, 0.33f, 0.20f, 0f, 0.88f)
                } else {
                    GroundMat(0.19f, 0.45f, 0.16f, 0f, 0.95f)
                }
            }
        }
    }
}
