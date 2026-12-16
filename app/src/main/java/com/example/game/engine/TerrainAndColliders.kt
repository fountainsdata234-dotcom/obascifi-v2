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

object WorldConstants {
    const val WORLD_HALF_SIZE = 260f
    const val CHUNK_GRID = 4
    const val CHUNK_SIZE = (WORLD_HALF_SIZE * 2f) / CHUNK_GRID // 130m

    const val PYRAMID_CX = 145f
    const val PYRAMID_CZ = -135f
    const val PYRAMID_HALF_BASE = 36f
}

object TerrainSampler {

    fun classifySector(x: Float, z: Float): WorldSector {
        return when {
            x > 55f && z < 35f -> WorldSector.PYRAMID
            x > 35f && z >= 35f -> WorldSector.DESERT
            x <= -35f && z >= 35f -> WorldSector.INDUSTRIAL
            else -> WorldSector.METROPOLIS
        }
    }

    fun getGroundHeight(x: Float, z: Float): Float {
        // Pyramid grand entry ramp & interior sanctum floor
        val dxP = x - WorldConstants.PYRAMID_CX
        val dzP = z - WorldConstants.PYRAMID_CZ
        // Interior chamber: x in [127..163], z in [-153..-117] -> elevated stone floor y = 3.2m
        if (abs(dxP) <= 17f && abs(dzP) <= 17f) {
            return 3.2f
        }
        // South entry corridor + monumental ramp: x in [139..151], z in [-117..-82]
        if (abs(dxP) <= 6.5f && z >= WorldConstants.PYRAMID_CZ + 17f && z <= WorldConstants.PYRAMID_CZ + 54f) {
            val t = ((WorldConstants.PYRAMID_CZ + 54f - z) / 37f).coerceIn(0f, 1f)
            return 1.2f + t * 2.0f
        }

        // Flat urban metropolis core & roads
        val cityMask = smoothBoxMask(x, z, -125f, 55f, -125f, 55f, 22f)
        // Industrial flat concrete apron
        val indMask = smoothBoxMask(x, z, -185f, -45f, 55f, 185f, 20f)
        // Pyramid plateau
        val pyrMask = smoothBoxMask(x, z, 85f, 205f, -195f, -75f, 22f)

        // Desert dunes outside flat zones
        var duneH = (
            sin(x * 0.045f + cos(z * 0.032f) * 1.4f) * 2.4f +
            cos(z * 0.052f - sin(x * 0.028f) * 1.1f) * 1.9f +
            sin((x + z) * 0.022f) * 2.2f
        ) + 2.1f
        duneH = max(0f, duneH)

        // Desert East-West highway flattening (z around 115, x >= 30)
        if (x > 25f && abs(z - 115f) < 14f) {
            val t = ((abs(z - 115f) - 5.5f) / 8.5f).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            duneH *= smooth
        }
        // Desert North-South connector corridor flattening (x around 65, z in [-86..126])
        if (z in -86f..126f && abs(x - 65f) < 14f) {
            val t = ((abs(x - 65f) - 5.5f) / 8.5f).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            duneH *= smooth
        }

        // Distant perimeter mountain ring beyond 215m
        val edgeDist = max(abs(x), abs(z))
        var mountainH = 0f
        if (edgeDist > 210f) {
            val t = ((edgeDist - 210f) / 50f).coerceIn(0f, 1.2f)
            val ridge = 0.65f + 0.35f * sin(x * 0.09f) * cos(z * 0.09f)
            mountainH = t * t * 34f * ridge
        }

        val flatten = max(cityMask, max(indMask, pyrMask))
        val baseH = duneH * (1f - flatten) + pyrMask * 1.2f + indMask * 0.2f
        return baseH + mountainH
    }

    fun getSupportSurfaceHeight(
        x: Float,
        currentY: Float,
        z: Float,
        colliders: List<BoxCollider>
    ): Float {
        var support = getGroundHeight(x, z)
        for (c in colliders) {
            if (x >= c.minX - 0.35f && x <= c.maxX + 0.35f &&
                z >= c.minZ - 0.35f && z <= c.maxZ + 0.35f &&
                c.maxY <= currentY + 0.65f && c.maxY > support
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

    fun isDesertHighway(x: Float, z: Float): Boolean {
        return (x in 52f..210f && abs(z - 115f) < 5.2f) ||
               (z in -95f..122f && abs(x - 65f) < 5.2f)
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

                // Central difference normal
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
        // Distant rocky cliffs
        if (y > 10f || ny < 0.82f) {
            return GroundMat(0.24f, 0.22f, 0.21f, 0f, 0.72f)
        }

        // Metropolis & desert highways
        if (TerrainSampler.isMetropolisRoad(x, z) || TerrainSampler.isDesertHighway(x, z)) {
            val isCenterStripe = (abs(x) < 0.35f || abs(x - 48f) < 0.35f || abs(x + 48f) < 0.35f ||
                abs(z) < 0.35f || abs(z - 48f) < 0.35f || abs(z + 48f) < 0.35f ||
                abs(z - 115f) < 0.35f || abs(x - 65f) < 0.35f)
            return if (isCenterStripe && ((x.toInt() + z.toInt()) and 3) == 0) {
                GroundMat(0.18f, 0.82f, 0.96f, 0.45f, 0.48f)
            } else {
                GroundMat(0.10f, 0.11f, 0.14f, 0f, 0.48f)
            }
        }

        val sector = TerrainSampler.classifySector(x, z)
        return when (sector) {
            WorldSector.METROPOLIS -> {
                // Park strips around x in [-36..-12], z in [-36..-12]
                val isPark = (x in -38f..-10f && z in -38f..-10f) || (x in 12f..36f && z in 12f..36f)
                if (isPark) {
                    GroundMat(0.14f, 0.34f, 0.19f, 0f, 0.95f)
                } else {
                    GroundMat(0.20f, 0.23f, 0.27f, 0f, 0.25f)
                }
            }
            WorldSector.PYRAMID -> {
                val dxP = abs(x - WorldConstants.PYRAMID_CX)
                val dzP = abs(z - WorldConstants.PYRAMID_CZ)
                if (dxP < 18f && dzP < 18f) {
                    // Sanctum slate floor with cyan circuit inlay
                    val ring = abs(max(dxP, dzP) - 9f) < 1.1f
                    if (ring) GroundMat(0.15f, 0.88f, 1.0f, 0.7f, 0.25f)
                    else GroundMat(0.14f, 0.16f, 0.21f, 0f, 0.25f)
                } else {
                    GroundMat(0.68f, 0.56f, 0.39f, 0f, 0.74f)
                }
            }
            WorldSector.DESERT -> {
                GroundMat(0.74f, 0.58f, 0.38f, 0f, 0.74f)
            }
            WorldSector.INDUSTRIAL -> {
                // Helipad & industrial concrete apron
                val inPad = x in -132f..-98f && z in 98f..132f
                if (inPad) {
                    val onCircle = abs(sqrt((x + 115f) * (x + 115f) + (z - 115f) * (z - 115f)) - 13f) < 1.1f
                    if (onCircle) GroundMat(0.96f, 0.65f, 0.14f, 0.55f, 0.25f)
                    else GroundMat(0.17f, 0.19f, 0.22f, 0f, 0.25f)
                } else {
                    GroundMat(0.26f, 0.27f, 0.28f, 0f, 0.28f)
                }
            }
        }
    }
}
