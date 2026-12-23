package com.example.game.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class MeshBuilder(initialVertexCapacity: Int = 2048) {
    private val vertices = ArrayList<Float>(initialVertexCapacity * GpuMesh.FLOATS_PER_VERTEX)
    private val indices = ArrayList<Int>(initialVertexCapacity * 2)
    var vertexCount = 0
        private set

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
            addTriangle(i0, i2, i1)
            addTriangle(i0, i3, i2)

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
                addTriangle(a, c, bIdx)
                addTriangle(a, d, c)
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

    private fun addRevolvedZRingSegment(
        z0: Float, r0: Float, cr0: Float, cg0: Float, cb0: Float,
        z1: Float, r1: Float, cr1: Float, cg1: Float, cb1: Float,
        segments: Int,
        surfaceType: Float = 0.05f
    ) {
        val step = (2.0 * PI / segments).toFloat()
        val dz = (z1 - z0).coerceAtLeast(1e-4f)
        val dr = r0 - r1
        val normLen = sqrt(dz * dz + dr * dr).coerceAtLeast(1e-4f)
        val radialScale = dz / normLen
        val nzSlope = dr / normLen

        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)

            val nx0 = c0 * radialScale; val ny0 = s0 * radialScale
            val nx1 = c1 * radialScale; val ny1 = s1 * radialScale

            val i00 = addVertex(c0 * r0, s0 * r0, z0, nx0, ny0, nzSlope, cr0, cg0, cb0, 0f, surfaceType)
            val i10 = addVertex(c1 * r0, s1 * r0, z0, nx1, ny1, nzSlope, cr0, cg0, cb0, 0f, surfaceType)
            val i11 = addVertex(c1 * r1, s1 * r1, z1, nx1, ny1, nzSlope, cr1, cg1, cb1, 0f, surfaceType)
            val i01 = addVertex(c0 * r1, s0 * r1, z1, nx0, ny0, nzSlope, cr1, cg1, cb1, 0f, surfaceType)

            if (r0 > 0.001f) addTriangle(i00, i10, i11)
            if (r1 > 0.001f) addTriangle(i00, i11, i01)
        }
    }

    /**
     * Sleek revolved aerodynamic plasma/tracer bullet oriented along +Z:
     * needle/ogive tip -> streamlined jacket -> smooth tapered wake cone (zero boxy rectangles).
     */
    fun addSleekProjectileRound(segments: Int = 10) {
        // Tapered energy wake tail (-0.82 -> -0.18)
        addRevolvedZRingSegment(-0.82f, 0.002f, 0.55f, 0.48f, 0.46f, -0.45f, 0.044f, 0.78f, 0.72f, 0.70f, segments)
        addRevolvedZRingSegment(-0.45f, 0.044f, 0.78f, 0.72f, 0.70f, -0.16f, 0.072f, 0.94f, 0.92f, 0.90f, segments)
        // Streamlined cylindrical core body (-0.16 -> +0.24)
        addRevolvedZRingSegment(-0.16f, 0.072f, 0.94f, 0.92f, 0.90f, 0.24f, 0.072f, 1.0f, 0.98f, 0.96f, segments)
        // Ogive ballistic nose cone (+0.24 -> +0.58)
        addRevolvedZRingSegment(0.24f, 0.072f, 1.0f, 0.98f, 0.96f, 0.42f, 0.046f, 1.0f, 1.0f, 0.98f, segments)
        addRevolvedZRingSegment(0.42f, 0.046f, 1.0f, 1.0f, 0.98f, 0.58f, 0.002f, 1.0f, 1.0f, 1.0f, segments)
    }

    /**
     * Sharp turbulent combustion fireball core with tight thermal falloff
     * (incandescent core -> fiery vermilion tongues, avoiding puffy cartoon balls).
     */
    fun addFlameCluster() {
        addSphere(0f, 0f, 0f, 0.50f, 5, 7, 1.0f, 0.92f, 0.65f)
        addSphere(0.28f, 0.24f, 0.12f, 0.38f, 4, 6, 0.98f, 0.42f, 0.10f)
        addSphere(-0.26f, 0.20f, -0.16f, 0.36f, 4, 6, 0.95f, 0.32f, 0.06f)
        addSphere(0.10f, -0.16f, -0.26f, 0.34f, 4, 6, 0.88f, 0.22f, 0.05f)
        addSphere(-0.14f, 0.42f, 0.20f, 0.30f, 4, 6, 0.82f, 0.16f, 0.04f)
    }

    /**
     * Sleek downward-oriented (-Y) jetpack ion plasma thruster plume with shock-diamond contour.
     * Origin (0,0,0) sits directly at the thruster nozzle mouth.
     */
    fun addThrusterPlumeCone(
        topRadius: Float = 0.09f,
        length: Float = 1.0f,
        segments: Int = 12
    ) {
        val rings = listOf(
            0.00f to (topRadius * 0.78f),
            0.14f to (topRadius * 1.15f),
            0.32f to (topRadius * 0.62f), // shock diamond pinch 1
            0.50f to (topRadius * 0.92f),
            0.70f to (topRadius * 0.44f), // shock diamond pinch 2
            0.88f to (topRadius * 0.22f),
            1.00f to 0.004f
        )
        val step = (2.0 * PI / segments).toFloat()
        for (k in 0 until rings.size - 1) {
            val y0 = -rings[k].first * length
            val r0 = rings[k].second
            val y1 = -rings[k + 1].first * length
            val r1 = rings[k + 1].second
            val heat0 = (1f - rings[k].first * 0.55f).coerceIn(0.35f, 1f)
            val heat1 = (1f - rings[k + 1].first * 0.55f).coerceIn(0.25f, 1f)
            for (i in 0 until segments) {
                val a0 = i * step
                val a1 = (i + 1) * step
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                val i00 = addVertex(c0 * r0, y0, s0 * r0, c0, 0.2f, s0, heat0, heat0, 1f, 0f, 0.05f)
                val i10 = addVertex(c1 * r0, y0, s1 * r0, c1, 0.2f, s1, heat0, heat0, 1f, 0f, 0.05f)
                val i11 = addVertex(c1 * r1, y1, s1 * r1, c1, 0.2f, s1, heat1, heat1, 1f, 0f, 0.05f)
                val i01 = addVertex(c0 * r1, y1, s0 * r1, c0, 0.2f, s0, heat1, heat1, 1f, 0f, 0.05f)
                addTriangle(i00, i11, i10)
                addTriangle(i00, i01, i11)
            }
        }
    }

    /**
     * Multi-band glowing Battle Royale safe-zone storm barrier (unit radius 1.0, height ~38m).
     * Built from crisp horizontal energy bands + vertical pylons for reliable GLES 3.0 sorting.
     */
    fun addZoneWallRing(radius: Float = 1.0f, height: Float = 38f, segments: Int = 48) {
        for (bandY in listOf(0.55f, 3.2f, 7.5f, 14f, 22f, 32f)) {
            val tube = if (bandY < 1.0f) 0.024f else 0.012f
            addTorusRing(0f, bandY, 0f, radius, tube, segments, 4, 0.35f, 0.88f, 1.0f)
        }
        val step = (2.0 * PI / 16).toFloat()
        for (i in 0 until 16) {
            val a = i * step
            val px = cos(a) * radius
            val pz = sin(a) * radius
            addCylinder(px, 0f, pz, 0.010f, 0.008f, height, 4, 0.28f, 0.85f, 1.0f, capTop = false)
        }
    }

    /**
     * Multi-puff volumetric charcoal-ash smoke cluster (lit PBR with warm ember undersides).
     */
    fun addSmokeCluster() {
        addSphere(0f, 0f, 0f, 0.68f, 5, 7, 0.86f, 0.78f, 0.74f)
        addSphere(0.34f, 0.24f, 0.12f, 0.54f, 4, 6, 0.96f, 0.92f, 0.90f)
        addSphere(-0.32f, 0.16f, -0.22f, 0.52f, 4, 6, 0.90f, 0.85f, 0.82f)
        addSphere(0.08f, -0.22f, 0.28f, 0.48f, 4, 6, 1.0f, 0.68f, 0.45f)
    }

    /**
     * Pointed hot shrapnel / spark streak aligned along +Z velocity direction.
     */
    fun addSparkStreak() {
        addRevolvedZRingSegment(-0.55f, 0.002f, 0.75f, 0.28f, 0.08f, 0.05f, 0.055f, 1.0f, 0.76f, 0.26f, 6)
        addRevolvedZRingSegment(0.05f, 0.055f, 1.0f, 0.76f, 0.26f, 0.42f, 0.002f, 1.0f, 0.96f, 0.78f, 6)
    }

    /**
     * Low-profile ground blast scorch / crater pad with dark charred soot core & glowing ember rim.
     */
    fun addBlastScorchDisc() {
        addCylinder(0f, 0.0f, 0f, 1.0f, 0.92f, 0.035f, 16, 0.11f, 0.09f, 0.08f, surfaceType = 0.92f)
        addCylinder(0f, 0.02f, 0f, 0.62f, 0.56f, 0.035f, 14, 0.06f, 0.05f, 0.05f, surfaceType = 0.95f)
        addTorusRing(0f, 0.04f, 0f, 0.68f, 0.035f, 18, 5, 0.85f, 0.20f, 0.04f, surfaceType = 0.80f)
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
