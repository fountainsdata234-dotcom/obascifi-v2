package com.example.game.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class MeshBuilder(initialVertexCapacity: Int = 2048) {
    private val vertices = ArrayList<Float>(initialVertexCapacity * GpuMesh.FLOATS_PER_VERTEX)
    private val indices = ArrayList<Int>(initialVertexCapacity * 2)
    private var vertexCount = 0

    fun addVertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        surfaceType: Float = 0.25f
    ): Int {
        vertices.add(x)
        vertices.add(y)
        vertices.add(z)
        vertices.add(nx)
        vertices.add(ny)
        vertices.add(nz)
        vertices.add(r)
        vertices.add(g)
        vertices.add(b)
        vertices.add(emissive)
        vertices.add(surfaceType)
        return vertexCount++
    }

    fun addTriangle(i0: Int, i1: Int, i2: Int) {
        indices.add(i0)
        indices.add(i1)
        indices.add(i2)
    }

    fun addQuad(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        surfaceType: Float = 0.25f
    ) {
        val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
        val vx = x3 - x0; val vy = y3 - y0; val vz = z3 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len

        val i0 = addVertex(x0, y0, z0, nx, ny, nz, r, g, b, emissive, surfaceType)
        val i1 = addVertex(x1, y1, z1, nx, ny, nz, r, g, b, emissive, surfaceType)
        val i2 = addVertex(x2, y2, z2, nx, ny, nz, r, g, b, emissive, surfaceType)
        val i3 = addVertex(x3, y3, z3, nx, ny, nz, r, g, b, emissive, surfaceType)
        addTriangle(i0, i1, i2)
        addTriangle(i0, i2, i3)
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        surfaceType: Float = 0.25f
    ) {
        addTaperedBox(cx, cy, cz, sx, sz, sx, sz, sy, r, g, b, emissive, surfaceType)
    }

    fun addTaperedBox(
        cx: Float, baseY: Float, cz: Float,
        botSx: Float, botSz: Float,
        topSx: Float, topSz: Float,
        height: Float,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        surfaceType: Float = 0.25f
    ) {
        val bx = botSx * 0.5f; val bz = botSz * 0.5f
        val tx = topSx * 0.5f; val tz = topSz * 0.5f
        val y0 = baseY
        val y1 = baseY + height

        // Front (+Z)
        addQuad(cx - bx, y0, cz + bz, cx + bx, y0, cz + bz, cx + tx, y1, cz + tz, cx - tx, y1, cz + tz, r, g, b, emissive, surfaceType)
        // Back (-Z)
        addQuad(cx + bx, y0, cz - bz, cx - bx, y0, cz - bz, cx - tx, y1, cz - tz, cx + tx, y1, cz - tz, r, g, b, emissive, surfaceType)
        // Right (+X)
        addQuad(cx + bx, y0, cz + bz, cx + bx, y0, cz - bz, cx + tx, y1, cz - tz, cx + tx, y1, cz + tz, r, g, b, emissive, surfaceType)
        // Left (-X)
        addQuad(cx - bx, y0, cz - bz, cx - bx, y0, cz + bz, cx - tx, y1, cz + tz, cx - tx, y1, cz - tz, r, g, b, emissive, surfaceType)
        // Top (+Y)
        addQuad(cx - tx, y1, cz + tz, cx + tx, y1, cz + tz, cx + tx, y1, cz - tz, cx - tx, y1, cz - tz, r, g, b, emissive, surfaceType)
        // Bottom (-Y)
        addQuad(cx - bx, y0, cz - bz, cx + bx, y0, cz - bz, cx + bx, y0, cz + bz, cx - bx, y0, cz + bz, r, g, b, emissive, surfaceType)
    }

    fun addCylinder(
        cx: Float, baseY: Float, cz: Float,
        radiusBottom: Float, radiusTop: Float, height: Float,
        segments: Int,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        surfaceType: Float = 0.1f,
        capTop: Boolean = true
    ) {
        val y0 = baseY
        val y1 = baseY + height
        val step = (2.0 * PI / segments).toFloat()

        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)

            val x00 = cx + c0 * radiusBottom; val z00 = cz + s0 * radiusBottom
            val x10 = cx + c1 * radiusBottom; val z10 = cz + s1 * radiusBottom
            val x11 = cx + c1 * radiusTop; val z11 = cz + s1 * radiusTop
            val x01 = cx + c0 * radiusTop; val z01 = cz + s0 * radiusTop

            val i0 = addVertex(x00, y0, z00, c0, 0.15f, s0, r, g, b, emissive, surfaceType)
            val i1 = addVertex(x10, y0, z10, c1, 0.15f, s1, r, g, b, emissive, surfaceType)
            val i2 = addVertex(x11, y1, z11, c1, 0.15f, s1, r, g, b, emissive, surfaceType)
            val i3 = addVertex(x01, y1, z01, c0, 0.15f, s0, r, g, b, emissive, surfaceType)
            addTriangle(i0, i1, i2)
            addTriangle(i0, i2, i3)

            if (capTop && radiusTop > 0.01f) {
                val topCenter = addVertex(cx, y1, cz, 0f, 1f, 0f, r, g, b, emissive, surfaceType)
                val t0 = addVertex(x01, y1, z01, 0f, 1f, 0f, r, g, b, emissive, surfaceType)
                val t1 = addVertex(x11, y1, z11, 0f, 1f, 0f, r, g, b, emissive, surfaceType)
                addTriangle(topCenter, t1, t0)
            }
        }
    }

    fun addTorusRing(
        cx: Float, cy: Float, cz: Float,
        majorRadius: Float, minorRadius: Float,
        majorSegs: Int, minorSegs: Int,
        r: Float, g: Float, b: Float,
        emissive: Float = 0.85f,
        surfaceType: Float = 0.05f
    ) {
        val baseIdx = vertexCount
        for (i in 0..majorSegs) {
            val u = (2.0 * PI * i / majorSegs).toFloat()
            val cu = cos(u); val su = sin(u)
            for (j in 0..minorSegs) {
                val v = (2.0 * PI * j / minorSegs).toFloat()
                val cv = cos(v); val sv = sin(v)
                val rad = majorRadius + minorRadius * cv
                val x = cx + rad * cu
                val y = cy + minorRadius * sv
                val z = cz + rad * su
                addVertex(x, y, z, cv * cu, sv, cv * su, r, g, b, emissive, surfaceType)
            }
        }
        val stride = minorSegs + 1
        for (i in 0 until majorSegs) {
            for (j in 0 until minorSegs) {
                val a = baseIdx + i * stride + j
                val bIdx = baseIdx + (i + 1) * stride + j
                val c = baseIdx + (i + 1) * stride + (j + 1)
                val d = baseIdx + i * stride + (j + 1)
                addTriangle(a, bIdx, c)
                addTriangle(a, c, d)
            }
        }
    }

    fun addSphere(
        cx: Float, cy: Float, cz: Float,
        radius: Float,
        stacks: Int, slices: Int,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        surfaceType: Float = 0.08f
    ) {
        val baseIdx = vertexCount
        for (i in 0..stacks) {
            val phi = (PI * i / stacks).toFloat()
            val sp = sin(phi); val cp = cos(phi)
            for (j in 0..slices) {
                val theta = (2.0 * PI * j / slices).toFloat()
                val nx = sp * cos(theta)
                val ny = cp
                val nz = sp * sin(theta)
                addVertex(cx + nx * radius, cy + ny * radius, cz + nz * radius, nx, ny, nz, r, g, b, emissive, surfaceType)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = baseIdx + i * stride + j
                val bIdx = a + stride
                addTriangle(a, bIdx, a + 1)
                addTriangle(bIdx, bIdx + 1, a + 1)
            }
        }
    }

    fun buildGpuMesh(): GpuMesh {
        return GpuMesh.upload(vertices.toFloatArray(), indices.toIntArray())
    }

    fun exportPosNormColor(): Pair<FloatArray, IntArray> {
        val posNormColor = FloatArray(vertexCount * 9)
        var out = 0
        var src = 0
        for (i in 0 until vertexCount) {
            for (k in 0 until 9) {
                posNormColor[out++] = vertices[src + k]
            }
            src += GpuMesh.FLOATS_PER_VERTEX
        }
        return posNormColor to indices.toIntArray()
    }
}
