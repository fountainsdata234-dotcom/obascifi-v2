package com.example.game.engine

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GpuMesh(
    val vaoId: Int,
    val vboId: Int,
    val iboId: Int,
    val indexCount: Int
) {
    fun draw() {
        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
    }

    fun release() {
        GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(vboId, iboId), 0)
    }

    companion object {
        const val FLOATS_PER_VERTEX = 11
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4

        fun upload(vertices: FloatArray, indices: IntArray): GpuMesh {
            val vaos = IntArray(1)
            val vbos = IntArray(2)
            GLES30.glGenVertexArrays(1, vaos, 0)
            GLES30.glGenBuffers(2, vbos, 0)

            val vao = vaos[0]
            val vbo = vbos[0]
            val ibo = vbos[1]

            val vBuf = ByteBuffer.allocateDirect(vertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(vertices)
            vBuf.position(0)

            val iBuf = ByteBuffer.allocateDirect(indices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asIntBuffer()
                .put(indices)
            iBuf.position(0)

            GLES30.glBindVertexArray(vao)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

            // 0: position (3)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, STRIDE_BYTES, 0)
            // 1: normal (3)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, STRIDE_BYTES, 3 * 4)
            // 2: color (3)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, STRIDE_BYTES, 6 * 4)
            // 3: material (emissive, surfaceType) (2)
            GLES30.glEnableVertexAttribArray(3)
            GLES30.glVertexAttribPointer(3, 2, GLES30.GL_FLOAT, false, STRIDE_BYTES, 9 * 4)

            GLES30.glBindVertexArray(0)

            return GpuMesh(vao, vbo, ibo, indices.size)
        }
    }
}

class SkyDomeMesh(
    val vaoId: Int,
    val vboId: Int,
    val iboId: Int,
    val indexCount: Int
) {
    fun draw() {
        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
    }

    companion object {
        fun create(stacks: Int = 12, slices: Int = 24): SkyDomeMesh {
            val verts = ArrayList<Float>()
            val inds = ArrayList<Int>()

            for (i in 0..stacks) {
                val phi = Math.PI * i / stacks
                val sinPhi = kotlin.math.sin(phi).toFloat()
                val cosPhi = kotlin.math.cos(phi).toFloat()
                for (j in 0..slices) {
                    val theta = 2.0 * Math.PI * j / slices
                    val x = sinPhi * kotlin.math.cos(theta).toFloat()
                    val y = cosPhi
                    val z = sinPhi * kotlin.math.sin(theta).toFloat()
                    verts.add(x)
                    verts.add(y)
                    verts.add(z)
                }
            }

            for (i in 0 until stacks) {
                for (j in 0 until slices) {
                    val first = i * (slices + 1) + j
                    val second = first + slices + 1
                    inds.add(first)
                    inds.add(second)
                    inds.add(first + 1)
                    inds.add(second)
                    inds.add(second + 1)
                    inds.add(first + 1)
                }
            }

            val vaos = IntArray(1)
            val vbos = IntArray(2)
            GLES30.glGenVertexArrays(1, vaos, 0)
            GLES30.glGenBuffers(2, vbos, 0)

            val vArr = verts.toFloatArray()
            val iArr = inds.toIntArray()

            val vBuf = ByteBuffer.allocateDirect(vArr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(vArr)
            vBuf.position(0)
            val iBuf = ByteBuffer.allocateDirect(iArr.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().put(iArr)
            iBuf.position(0)

            GLES30.glBindVertexArray(vaos[0])
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vArr.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, vbos[1])
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, iArr.size * 4, iBuf, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)
            GLES30.glBindVertexArray(0)

            return SkyDomeMesh(vaos[0], vbos[0], vbos[1], iArr.size)
        }
    }
}
