package com.example.game.engine

import android.content.res.AssetManager
import android.opengl.Matrix
import android.util.Log
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer
import com.google.android.filament.gltfio.Animator
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class AnimPlaybackMode {
    LOOP,
    PING_PONG_HALF,
    CLAMP_ONCE
}

class LoadedModelTemplate(
    val asset: FilamentAsset,
    val baseScale: Float,
    val baseScaleY: Float,
    val groundOffsetY: Float,
    val centerOffsetX: Float,
    val centerOffsetZ: Float,
    val rawWidth: Float,
    val rawHeight: Float,
    val rawDepth: Float,
    val hiddenEntities: Set<Int> = emptySet()
) {
    fun buildWorldCollider(
        x: Float,
        y: Float,
        z: Float,
        rotYDeg: Float = 0f,
        extraScale: Float = 1f,
        shrinkXZ: Float = 1.0f
    ): BoxCollider {
        val sx = rawWidth * baseScale * extraScale * 0.5f * shrinkXZ
        val sz = rawDepth * baseScale * extraScale * 0.5f * shrinkXZ
        val rad = Math.toRadians(rotYDeg.toDouble())
        val c = abs(cos(rad)).toFloat()
        val s = abs(sin(rad)).toFloat()
        val halfX = sx * c + sz * s
        val halfZ = sx * s + sz * c
        val height = rawHeight * baseScaleY * extraScale
        return BoxCollider(
            minX = x - halfX,
            maxX = x + halfX,
            minZ = z - halfZ,
            maxZ = z + halfZ,
            minY = y - 0.9f,
            maxY = y + height
        )
    }
}

class AnimatedModelHandle(
    private val engine: Engine,
    val instance: FilamentInstance,
    val rootEntity: Int,
    val animator: Animator?,
    val baseScale: Float,
    val baseScaleY: Float,
    val groundOffsetY: Float,
    val centerOffsetX: Float,
    val centerOffsetZ: Float,
    private val clipIndexMap: Map<String, Int>,
    val isMixamoRig: Boolean
) {
    private var animTimeSec = 0f
    private var lastClipIndex = -1
    private var pingPongDir = 1f
    private val localMat = FloatArray(16)
    private val worldMat = FloatArray(16)

    private val spineEntity = findEntity("Spine1", "Spine", "Torso", "Chest")
    private val chestEntity = findEntity("Spine2", "Chest", "Spine1")
    private val upperArmREntity = findEntity("RightArm", "UpperArm.R")
    private val foreArmREntity = findEntity("RightForeArm", "LowerArm.R")
    private val handREntity = findEntity("Weapon", "RightHand", "Hand.R")
    private val upperArmLEntity = findEntity("LeftArm", "UpperArm.L")
    private val foreArmLEntity = findEntity("LeftForeArm", "LowerArm.L")
    private val upperLegLEntity = findEntity("LeftUpLeg", "UpperLeg.L")
    private val lowerLegLEntity = findEntity("LeftLeg", "LowerLeg.L")
    private val upperLegREntity = findEntity("RightUpLeg", "UpperLeg.R")
    private val lowerLegREntity = findEntity("RightLeg", "LowerLeg.R")

    private fun findEntity(vararg keywords: String): Int {
        val asset = instance.asset
        for (kw in keywords) {
            for (ent in instance.entities) {
                val nm = asset.getName(ent) ?: continue
                if (nm.endsWith(kw, ignoreCase = true) || nm.contains(kw, ignoreCase = true)) {
                    return ent
                }
            }
        }
        return 0
    }

    fun updateAnimation(
        clipKeywords: List<String>,
        dt: Float,
        speedMultiplier: Float = 1f,
        playbackMode: AnimPlaybackMode = AnimPlaybackMode.LOOP,
        breathPhase: Float = 0f,
        breathAmount: Float = 0f,
        aimStanceWeight: Float = 0f,
        recoilAmount: Float = 0f,
        jumpKneeWeight: Float = 0f
    ) {
        val anim = animator
        if (anim != null && anim.animationCount > 0) {
            var idx = -1
            for (kw in clipKeywords) {
                for ((name, i) in clipIndexMap) {
                    if (name.contains(kw, ignoreCase = true)) {
                        idx = i
                        break
                    }
                }
                if (idx >= 0) break
            }
            if (idx < 0) idx = 0

            val duration = anim.getAnimationDuration(idx).coerceAtLeast(0.05f)
            if (idx != lastClipIndex) {
                lastClipIndex = idx
                animTimeSec = 0f
                pingPongDir = 1f
            }

            when (playbackMode) {
                AnimPlaybackMode.LOOP -> {
                    animTimeSec = (animTimeSec + dt * speedMultiplier) % duration
                }
                AnimPlaybackMode.PING_PONG_HALF -> {
                    // Keeps robot Idle within [0.02..0.42*duration] so it stands upright and never bends over at t~75%
                    val maxT = (duration * 0.42f).coerceAtLeast(0.06f)
                    animTimeSec += dt * speedMultiplier * pingPongDir
                    if (animTimeSec >= maxT) {
                        animTimeSec = maxT
                        pingPongDir = -1f
                    } else if (animTimeSec <= 0.02f) {
                        animTimeSec = 0.02f
                        pingPongDir = 1f
                    }
                }
                AnimPlaybackMode.CLAMP_ONCE -> {
                    animTimeSec = (animTimeSec + dt * speedMultiplier).coerceAtMost((duration - 0.03f).coerceAtLeast(0.01f))
                }
            }
            anim.applyAnimation(idx, animTimeSec)
        }

        applyProceduralBoneOverlays(
            breathPhase = breathPhase,
            breathAmount = breathAmount,
            aimStanceWeight = aimStanceWeight,
            recoilAmount = recoilAmount,
            jumpKneeWeight = jumpKneeWeight
        )

        anim?.updateBoneMatrices()
    }

    private fun applyProceduralBoneOverlays(
        breathPhase: Float,
        breathAmount: Float,
        aimStanceWeight: Float,
        recoilAmount: Float,
        jumpKneeWeight: Float
    ) {
        val tm = engine.transformManager
        val breathSin = sin(breathPhase)

        // 1. Subtle Idle Chest Breathing Motion
        if (breathAmount > 0.01f && chestEntity != 0) {
            rotateBoneLocal(tm, chestEntity, rx = breathSin * 2.2f * breathAmount, ry = 0f, rz = 0f)
        }

        // 2. Shooting / Aiming Stance & Recoil Kick (calibrated separately for Mixamo vs Cyber rig)
        if (aimStanceWeight > 0.02f || recoilAmount > 0.02f) {
            val w = aimStanceWeight.coerceIn(0f, 1f)
            val kick = recoilAmount.coerceIn(0f, 1f)
            if (isMixamoRig) {
                // Mixamo bone +Y points down the limb; rotating +Z swings right arm forward, -X raises arm forward
                if (spineEntity != 0) {
                    rotateBoneLocal(tm, spineEntity, rx = -kick * 5f, ry = -12f * w, rz = 0f)
                }
                if (upperArmREntity != 0) {
                    rotateBoneLocal(tm, upperArmREntity, rx = -34f * w - kick * 10f, ry = 10f * w, rz = 18f * w)
                }
                if (foreArmREntity != 0) {
                    rotateBoneLocal(tm, foreArmREntity, rx = -38f * w - kick * 8f, ry = 14f * w, rz = 8f * w)
                }
                if (upperArmLEntity != 0) {
                    rotateBoneLocal(tm, upperArmLEntity, rx = -24f * w + kick * 6f, ry = -18f * w, rz = -22f * w)
                }
                if (foreArmLEntity != 0) {
                    rotateBoneLocal(tm, foreArmLEntity, rx = -44f * w, ry = -18f * w, rz = -12f * w)
                }
            } else {
                // Cyber Vanguard uses native Idle_Gun_Pointing / Idle_Gun_Shoot / Run_Shoot clips
                if (chestEntity != 0) {
                    rotateBoneLocal(tm, chestEntity, rx = -kick * 5f, ry = 0f, rz = 0f)
                }
                if (upperArmREntity != 0) {
                    rotateBoneLocal(tm, upperArmREntity, rx = -kick * 10f - 4f * w, ry = 0f, rz = 0f)
                }
            }
        }

        // 3. Jump Knee-Bend & Mid-Air Tuck
        if (jumpKneeWeight > 0.02f) {
            val j = jumpKneeWeight.coerceIn(0f, 1f)
            if (isMixamoRig) {
                if (upperLegLEntity != 0) rotateBoneLocal(tm, upperLegLEntity, rx = -42f * j, ry = 0f, rz = 0f)
                if (lowerLegLEntity != 0) rotateBoneLocal(tm, lowerLegLEntity, rx = 72f * j, ry = 0f, rz = 0f)
                if (upperLegREntity != 0) rotateBoneLocal(tm, upperLegREntity, rx = -26f * j, ry = 0f, rz = 0f)
                if (lowerLegREntity != 0) rotateBoneLocal(tm, lowerLegREntity, rx = 52f * j, ry = 0f, rz = 0f)
                if (spineEntity != 0) rotateBoneLocal(tm, spineEntity, rx = 10f * j, ry = 0f, rz = 0f)
            } else {
                if (upperLegLEntity != 0) rotateBoneLocal(tm, upperLegLEntity, rx = 38f * j, ry = 0f, rz = 0f)
                if (lowerLegLEntity != 0) rotateBoneLocal(tm, lowerLegLEntity, rx = -62f * j, ry = 0f, rz = 0f)
                if (upperLegREntity != 0) rotateBoneLocal(tm, upperLegREntity, rx = 22f * j, ry = 0f, rz = 0f)
                if (lowerLegREntity != 0) rotateBoneLocal(tm, lowerLegREntity, rx = -44f * j, ry = 0f, rz = 0f)
            }
        }
    }

    private fun rotateBoneLocal(
        tm: com.google.android.filament.TransformManager,
        entity: Int,
        rx: Float,
        ry: Float,
        rz: Float
    ) {
        val ti = tm.getInstance(entity)
        if (ti == 0) return
        tm.getTransform(ti, localMat)
        if (rx != 0f) Matrix.rotateM(localMat, 0, rx, 1f, 0f, 0f)
        if (ry != 0f) Matrix.rotateM(localMat, 0, ry, 0f, 1f, 0f)
        if (rz != 0f) Matrix.rotateM(localMat, 0, rz, 0f, 0f, 1f)
        tm.setTransform(ti, localMat)
    }

    /**
     * Reads world position of the right-hand / weapon bone for attaching 3D guns & muzzle flashes.
     */
    fun getHandWorldPosition(): Triple<Float, Float, Float>? {
        if (handREntity == 0) return null
        val tm = engine.transformManager
        val ti = tm.getInstance(handREntity)
        if (ti == 0) return null
        tm.getWorldTransform(ti, worldMat)
        return Triple(worldMat[12], worldMat[13], worldMat[14])
    }
}

class FilamentAssetStore(
    private val engine: Engine,
    private val assetManager: AssetManager
) {
    val materialProvider: MaterialProvider = UbershaderProvider(engine)
    private val assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
    private val resourceLoader = ResourceLoader(engine, true)

    private val loadedAssets = ArrayList<FilamentAsset>()
    private val createdEntities = ArrayList<Int>()
    private val createdVertexBuffers = ArrayList<VertexBuffer>()
    private val createdIndexBuffers = ArrayList<IndexBuffer>()
    private val createdMaterials = ArrayList<MaterialInstance>()

    private val scratchTransform = FloatArray(16)

    fun loadInstanced(
        assetPath: String,
        instanceCount: Int,
        targetHeightMeters: Float? = null,
        targetLengthMeters: Float? = null,
        castShadows: Boolean = true,
        receiveShadows: Boolean = true,
        hideNodeKeywords: List<String> = emptyList(),
        centerFootOrigin: Boolean = false
    ): Pair<LoadedModelTemplate, Array<FilamentInstance?>> {
        val buffer = readAssetBytes(assetPath)
        val instances = arrayOfNulls<FilamentInstance>(instanceCount)
        val asset = assetLoader.createInstancedAsset(buffer, instances)
            ?: throw IllegalStateException("Failed to load instanced GLB: $assetPath")

        resourceLoader.loadResources(asset)
        asset.releaseSourceData()
        loadedAssets.add(asset)

        val box = asset.boundingBox
        val w = (box.halfExtent[0] * 2f).coerceAtLeast(0.001f)
        val h = (box.halfExtent[1] * 2f).coerceAtLeast(0.001f)
        val d = (box.halfExtent[2] * 2f).coerceAtLeast(0.001f)

        val scaleXZ = when {
            targetLengthMeters != null -> targetLengthMeters / maxOf(w, d)
            targetHeightMeters != null -> targetHeightMeters / h
            else -> 1f
        }.coerceIn(0.001f, 1500f)

        val scaleY = when {
            targetHeightMeters != null -> targetHeightMeters / h
            else -> scaleXZ
        }.coerceIn(0.001f, 1500f)

        val minY = box.center[1] - box.halfExtent[1]
        val groundOffset = (-minY * scaleY).coerceIn(-30f, 60f)
        val cx = if (centerFootOrigin) 0f else (-box.center[0] * scaleXZ).coerceIn(-30f, 30f)
        val cz = if (centerFootOrigin) 0f else (-box.center[2] * scaleXZ).coerceIn(-30f, 30f)

        val rm = engine.renderableManager
        val hiddenSet = HashSet<Int>()
        for (inst in instances) {
            if (inst == null) continue
            for (ent in inst.entities) {
                val nm = asset.getName(ent) ?: ""
                val shouldHide = hideNodeKeywords.any { nm.contains(it, ignoreCase = true) }
                val ri = rm.getInstance(ent)
                if (ri != 0) {
                    if (shouldHide) {
                        rm.setLayerMask(ri, 0xFF, 0x00)
                        rm.setCastShadows(ri, false)
                        hiddenSet.add(ent)
                    } else {
                        rm.setCastShadows(ri, castShadows)
                        rm.setReceiveShadows(ri, receiveShadows)
                    }
                }
            }
        }

        Log.d("ObaAssets", "Loaded $assetPath ($instanceCount inst): scaleXZ=$scaleXZ scaleY=$scaleY raw=(${w}x${h}x${d}) groundOff=$groundOffset")

        val template = LoadedModelTemplate(
            asset = asset,
            baseScale = scaleXZ,
            baseScaleY = scaleY,
            groundOffsetY = groundOffset,
            centerOffsetX = cx,
            centerOffsetZ = cz,
            rawWidth = w,
            rawHeight = h,
            rawDepth = d,
            hiddenEntities = hiddenSet
        )
        return template to instances
    }

    fun buildAnimatedHandle(
        template: LoadedModelTemplate,
        instance: FilamentInstance,
        scene: Scene,
        isMixamoRig: Boolean = false
    ): AnimatedModelHandle {
        addVisibleEntities(template, instance, scene)
        val anim = instance.animator
        val map = LinkedHashMap<String, Int>()
        if (anim != null) {
            for (i in 0 until anim.animationCount) {
                map[anim.getAnimationName(i)] = i
            }
        }
        return AnimatedModelHandle(
            engine = engine,
            instance = instance,
            rootEntity = instance.root,
            animator = anim,
            baseScale = template.baseScale,
            baseScaleY = template.baseScaleY,
            groundOffsetY = template.groundOffsetY,
            centerOffsetX = template.centerOffsetX,
            centerOffsetZ = template.centerOffsetZ,
            clipIndexMap = map,
            isMixamoRig = isMixamoRig
        )
    }

    fun placeStaticInstance(
        template: LoadedModelTemplate,
        instance: FilamentInstance,
        scene: Scene,
        x: Float,
        y: Float,
        z: Float,
        rotYDeg: Float = 0f,
        rotXDeg: Float = 0f,
        extraScale: Float = 1f
    ) {
        addVisibleEntities(template, instance, scene)
        setEntityTransform(
            rootEntity = instance.root,
            x = x,
            y = y + template.groundOffsetY * extraScale,
            z = z,
            rotYDeg = rotYDeg,
            rotXDeg = rotXDeg,
            scale = template.baseScale * extraScale,
            scaleY = template.baseScaleY * extraScale,
            centerOffsetX = template.centerOffsetX * extraScale,
            centerOffsetZ = template.centerOffsetZ * extraScale
        )
    }

    fun addVisibleEntities(template: LoadedModelTemplate, instance: FilamentInstance, scene: Scene) {
        if (template.hiddenEntities.isEmpty()) {
            scene.addEntities(instance.entities)
        } else {
            val visible = instance.entities.filter { !template.hiddenEntities.contains(it) }.toIntArray()
            if (visible.isNotEmpty()) scene.addEntities(visible)
        }
    }

    fun setEntityTransform(
        rootEntity: Int,
        x: Float,
        y: Float,
        z: Float,
        rotYDeg: Float,
        rotXDeg: Float = 0f,
        rotZDeg: Float = 0f,
        scale: Float = 1f,
        scaleY: Float = scale,
        centerOffsetX: Float = 0f,
        centerOffsetZ: Float = 0f
    ) {
        val tm = engine.transformManager
        val ti = tm.getInstance(rootEntity)
        if (ti == 0) return
        Matrix.setIdentityM(scratchTransform, 0)
        Matrix.translateM(scratchTransform, 0, x, y, z)
        if (rotYDeg != 0f) Matrix.rotateM(scratchTransform, 0, rotYDeg, 0f, 1f, 0f)
        if (rotXDeg != 0f) Matrix.rotateM(scratchTransform, 0, rotXDeg, 1f, 0f, 0f)
        if (rotZDeg != 0f) Matrix.rotateM(scratchTransform, 0, rotZDeg, 0f, 0f, 1f)
        if (centerOffsetX != 0f || centerOffsetZ != 0f) {
            Matrix.translateM(scratchTransform, 0, centerOffsetX, 0f, centerOffsetZ)
        }
        if (scale != 1f || scaleY != 1f) Matrix.scaleM(scratchTransform, 0, scale, scaleY, scale)
        tm.setTransform(ti, scratchTransform)
    }

    fun createPbrMaterial(
        metallic: Float = 0.05f,
        roughness: Float = 0.85f,
        emissiveR: Float = 0f,
        emissiveG: Float = 0f,
        emissiveB: Float = 0f,
        emissiveStrengthNits: Float = 0f,
        unlit: Boolean = false,
        baseR: Float = 1f,
        baseG: Float = 1f,
        baseB: Float = 1f
    ): MaterialInstance {
        val key = MaterialProvider.MaterialKey().apply {
            hasVertexColors = true
            doubleSided = false
            this.unlit = unlit
        }
        val uvMap = IntArray(8) { -1 }
        val baseMat = materialProvider.getMaterial(key, uvMap, null)
            ?: throw IllegalStateException("UbershaderProvider failed to provide vertex-color PBR material")
        val mi = baseMat.createInstance()
        if (baseMat.hasParameter("baseColorFactor")) {
            mi.setParameter("baseColorFactor", baseR, baseG, baseB, 1f)
        }
        if (!unlit) {
            if (baseMat.hasParameter("metallicFactor")) {
                mi.setParameter("metallicFactor", metallic)
            }
            if (baseMat.hasParameter("roughnessFactor")) {
                mi.setParameter("roughnessFactor", roughness)
            }
            val emParam = baseMat.parameters.firstOrNull { it.name == "emissiveFactor" }
            if (emParam != null) {
                if (emParam.type == Material.Parameter.Type.FLOAT4) {
                    mi.setParameter("emissiveFactor", emissiveR, emissiveG, emissiveB, 1f)
                } else {
                    mi.setParameter("emissiveFactor", emissiveR, emissiveG, emissiveB)
                }
            }
            if (emissiveStrengthNits > 0f && baseMat.hasParameter("emissiveStrength")) {
                mi.setParameter("emissiveStrength", emissiveStrengthNits)
            }
        }
        createdMaterials.add(mi)
        return mi
    }

    fun createMeshEntity(
        verticesPosNormColor: FloatArray,
        indices: IntArray,
        material: MaterialInstance,
        boundsCenter: FloatArray,
        boundsHalf: FloatArray,
        castShadow: Boolean = false,
        receiveShadow: Boolean = true
    ): Int {
        val vertCount = verticesPosNormColor.size / 9
        val vBuf = ByteBuffer.allocateDirect(vertCount * 44).order(ByteOrder.nativeOrder())
        for (i in 0 until vertCount) {
            val base = i * 9
            val px = verticesPosNormColor[base]
            val py = verticesPosNormColor[base + 1]
            val pz = verticesPosNormColor[base + 2]
            val nx = verticesPosNormColor[base + 3]
            val ny = verticesPosNormColor[base + 4]
            val nz = verticesPosNormColor[base + 5]
            val cr = verticesPosNormColor[base + 6]
            val cg = verticesPosNormColor[base + 7]
            val cb = verticesPosNormColor[base + 8]

            vBuf.putFloat(px).putFloat(py).putFloat(pz)
            val q = normalToTangentQuat(nx, ny, nz)
            vBuf.putFloat(q[0]).putFloat(q[1]).putFloat(q[2]).putFloat(q[3])
            vBuf.putFloat(cr).putFloat(cg).putFloat(cb).putFloat(1f)
        }
        vBuf.flip()

        val iBuf = ByteBuffer.allocateDirect(indices.size * 4).order(ByteOrder.nativeOrder())
        for (idx in indices) iBuf.putInt(idx)
        iBuf.flip()

        val vb = VertexBuffer.Builder()
            .vertexCount(vertCount)
            .bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 44)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.FLOAT4, 12, 44)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.FLOAT4, 28, 44)
            .build(engine)
        vb.setBufferAt(engine, 0, vBuf)
        createdVertexBuffers.add(vb)

        val ib = IndexBuffer.Builder()
            .indexCount(indices.size)
            .bufferType(IndexBuffer.Builder.IndexType.UINT)
            .build(engine)
        ib.setBuffer(engine, iBuf)
        createdIndexBuffers.add(ib)

        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(Box(boundsCenter, boundsHalf))
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, indices.size)
            .material(0, material)
            .castShadows(castShadow)
            .receiveShadows(receiveShadow)
            .culling(true)
            .build(engine, entity)

        engine.transformManager.create(entity)
        createdEntities.add(entity)
        return entity
    }

    private fun normalToTangentQuat(nx: Float, ny: Float, nz: Float): FloatArray {
        val lenN = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        val n0 = nx / lenN; val n1 = ny / lenN; val n2 = nz / lenN
        val tx0 = if (abs(n1) < 0.99f) 0f else 1f
        val ty0 = if (abs(n1) < 0.99f) 1f else 0f
        val tz0 = 0f
        val cx = ty0 * n2 - tz0 * n1
        val cy = tz0 * n0 - tx0 * n2
        val cz = tx0 * n1 - ty0 * n0
        val cl = kotlin.math.sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1e-5f)
        val tx = cx / cl; val ty = cy / cl; val tz = cz / cl
        val bx = n1 * tz - n2 * ty
        val by = n2 * tx - n0 * tz
        val bz = n0 * ty - n1 * tx

        val trace = tx + by + n2
        return if (trace > 0f) {
            val s = 0.5f / kotlin.math.sqrt(trace + 1f)
            floatArrayOf((bz - n1) * s, (n0 - tz) * s, (ty - bx) * s, 0.25f / s)
        } else if (tx > by && tx > n2) {
            val s = 2f * kotlin.math.sqrt(1f + tx - by - n2)
            floatArrayOf(0.25f * s, (bx + ty) / s, (n0 + tz) / s, (bz - n1) * s)
        } else if (by > n2) {
            val s = 2f * kotlin.math.sqrt(1f + by - tx - n2)
            floatArrayOf((bx + ty) / s, 0.25f * s, (n1 + bz) / s, (n0 - tz) / s)
        } else {
            val s = 2f * kotlin.math.sqrt(1f + n2 - tx - by)
            floatArrayOf((n0 + tz) / s, (n1 + bz) / s, 0.25f * s, (ty - bx) / s)
        }
    }

    private fun readAssetBytes(assetPath: String): ByteBuffer {
        assetManager.open(assetPath).use { stream ->
            val bytes = stream.readBytes()
            return ByteBuffer.allocateDirect(bytes.size)
                .order(ByteOrder.nativeOrder())
                .put(bytes)
                .apply { flip() }
        }
    }

    fun destroy() {
        for (e in createdEntities) {
            engine.destroyEntity(e)
            EntityManager.get().destroy(e)
        }
        for (vb in createdVertexBuffers) engine.destroyVertexBuffer(vb)
        for (ib in createdIndexBuffers) engine.destroyIndexBuffer(ib)
        for (m in createdMaterials) engine.destroyMaterialInstance(m)
        for (a in loadedAssets) assetLoader.destroyAsset(a)
        materialProvider.destroyMaterials()
        assetLoader.destroy()
        resourceLoader.destroy()
    }
}
