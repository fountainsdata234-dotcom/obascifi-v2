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
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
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
import kotlin.math.sqrt

enum class AnimPlaybackMode {
    LOOP,
    PING_PONG_HALF,
    CLAMP_ONCE
}

enum class AssetPalette {
    LOBBY_HANGAR,
    MEGA_LAB,
    INDUSTRY,
    METROPOLIS,
    HERO_CYBER,
    HERO_SOLDIER,
    WEAPON_CARBINE,
    WEAPON_SCATTER,
    WEAPON_RAIL,
    WEAPON_LASER,
    WEAPON_CRYO,
    WEAPON_NOVA,
    SCI_FI_POD,
    TELEPORTER,
    REACTOR,
    CYBER_SCREEN,
    CYBER_PLATFORM,
    LOOTBOX,
    TURRET,
    STREET_LIGHT,
    MOUNTAIN,
    COVER_BARRIER,
    BOOST_PAD,
    TANK_BAY,
    VILLAGE,
    RADAR_DISH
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
    private val rootWorldMat = FloatArray(16)

    private val bodyEntity = findExactSuffixEntity("Body")
    private val bodyBaseLocalY: Float
    private val hipsEntity = findEntity("Hips")
    private val spineZeroEntity = findExactSuffixEntity("Spine")
    private val spineEntity = findEntity("Spine1", "Spine", "Torso", "Chest")
    private val chestEntity = findEntity("Spine2", "Chest", "Spine1")
    private val rightShoulderEntity = findEntity("RightShoulder", "Shoulder.R")
    private val leftShoulderEntity = findEntity("LeftShoulder", "Shoulder.L")
    private val upperArmREntity = findEntity("RightArm", "UpperArm.R")
    private val foreArmREntity = findEntity("RightForeArm", "LowerArm.R")
    private val rightWristEntity = findExactSuffixEntity("RightHand")
    private val handREntity = findEntity("Weapon", "RightHandMiddle1", "RightHandIndex1", "RightHand", "Hand.R")
    private val upperArmLEntity = findEntity("LeftArm", "UpperArm.L")
    private val foreArmLEntity = findEntity("LeftForeArm", "LowerArm.L")
    private val leftWristEntity = findExactSuffixEntity("LeftHand")
    private val handLEntity = findEntity("LeftHandMiddle1", "LeftHandIndex1", "LeftHand", "Hand.L")
    private val rightFingerProximal = intArrayOf(
        findExactSuffixEntity("RightHandIndex1"),
        findExactSuffixEntity("RightHandMiddle1"),
        findExactSuffixEntity("RightHandRing1"),
        findExactSuffixEntity("RightHandPinky1")
    )
    private val rightFingerMiddle = intArrayOf(
        findExactSuffixEntity("RightHandIndex2"),
        findExactSuffixEntity("RightHandMiddle2"),
        findExactSuffixEntity("RightHandRing2"),
        findExactSuffixEntity("RightHandPinky2")
    )
    private val rightFingerDistal = intArrayOf(
        findExactSuffixEntity("RightHandIndex3"),
        findExactSuffixEntity("RightHandMiddle3"),
        findExactSuffixEntity("RightHandRing3"),
        findExactSuffixEntity("RightHandPinky3")
    )
    private val leftFingerProximal = intArrayOf(
        findExactSuffixEntity("LeftHandIndex1"),
        findExactSuffixEntity("LeftHandMiddle1"),
        findExactSuffixEntity("LeftHandRing1"),
        findExactSuffixEntity("LeftHandPinky1")
    )
    private val leftFingerMiddle = intArrayOf(
        findExactSuffixEntity("LeftHandIndex2"),
        findExactSuffixEntity("LeftHandMiddle2"),
        findExactSuffixEntity("LeftHandRing2"),
        findExactSuffixEntity("LeftHandPinky2")
    )
    private val leftFingerDistal = intArrayOf(
        findExactSuffixEntity("LeftHandIndex3"),
        findExactSuffixEntity("LeftHandMiddle3"),
        findExactSuffixEntity("LeftHandRing3"),
        findExactSuffixEntity("LeftHandPinky3")
    )
    private val upperLegLEntity = findEntity("LeftUpLeg", "UpperLeg.L")
    private val lowerLegLEntity = findEntity("LeftLeg", "LowerLeg.L")
    private val footLEntity = findEntity("LeftFoot", "Foot.L")
    private val upperLegREntity = findEntity("RightUpLeg", "UpperLeg.R")
    private val lowerLegREntity = findEntity("RightLeg", "LowerLeg.R")
    private val footREntity = findEntity("RightFoot", "Foot.R")

    init {
        if (bodyEntity != 0) {
            val tm = engine.transformManager
            val bti = tm.getInstance(bodyEntity)
            if (bti != 0) {
                tm.getTransform(bti, localMat)
                bodyBaseLocalY = localMat[13]
            } else {
                bodyBaseLocalY = 0.006f
            }
        } else {
            bodyBaseLocalY = 0f
        }
    }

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

    private fun findExactSuffixEntity(suffix: String): Int {
        val asset = instance.asset
        for (ent in instance.entities) {
            val nm = asset.getName(ent) ?: continue
            if (nm.equals(suffix, ignoreCase = true) || nm.endsWith(":$suffix", ignoreCase = true)) {
                return ent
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
        jumpKneeWeight: Float = 0f,
        crouchWeight: Float = 0f,
        aimPitchDeg: Float = 0f,
        isMoving: Boolean = false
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
            jumpKneeWeight = jumpKneeWeight,
            crouchWeight = crouchWeight,
            aimPitchDeg = aimPitchDeg,
            isMoving = isMoving
        )

        anim?.updateBoneMatrices()
    }

    private fun applyProceduralBoneOverlays(
        breathPhase: Float,
        breathAmount: Float,
        aimStanceWeight: Float,
        recoilAmount: Float,
        jumpKneeWeight: Float,
        crouchWeight: Float,
        aimPitchDeg: Float,
        isMoving: Boolean
    ) {
        val tm = engine.transformManager
        val breathSin = sin(breathPhase)
        val clampedPitch = aimPitchDeg.coerceIn(-62f, 44f)

        // 1. Subtle Idle Chest Breathing Motion
        if (!isMixamoRig && breathAmount > 0.01f && chestEntity != 0) {
            rotateBoneLocal(tm, chestEntity, rx = breathSin * 2.0f * breathAmount, ry = 0f, rz = 0f)
        }

        // 1b. Widen Mixamo hip/thigh stance when moving so feet track on parallel rails (eliminates crossover catwalk sway)
        if (isMixamoRig && isMoving) {
            if (upperLegLEntity != 0) rotateBoneLocal(tm, upperLegLEntity, rx = 0f, ry = 0f, rz = 6.5f)
            if (upperLegREntity != 0) rotateBoneLocal(tm, upperLegREntity, rx = 0f, ry = 0f, rz = -6.5f)
            if (hipsEntity != 0) rotateBoneLocal(tm, hipsEntity, rx = 0f, ry = 0f, rz = 0f)
        }

        // 2. Shooting / Aiming Stance, Two-Handed Rifle Grip, Sky Pitch Tracking & Recoil Kick
        val w = aimStanceWeight.coerceIn(0f, 1f)
        val kick = recoilAmount.coerceIn(0f, 1f)
        if (isMixamoRig) {
            // Square Mixamo torso toward +Z (Idle clip blades Hips ~42 deg) and lock two-handed rifle grip cleanly
            val idleYawComp = if (isMoving) 2.0f else 42.0f
            val crouchPitch = crouchWeight.coerceIn(0f, 1f) * 10.0f
            val jumpPitch = jumpKneeWeight.coerceIn(0f, 1f) * 8.0f
            val breathChest = if (breathAmount > 0.01f) breathSin * 1.4f * breathAmount else 0f
            // Negative cameraPitchDeg = looking UP into the sky -> positive chest rx tilts upper torso UPWARD
            val skyPitchChest = clampedPitch * 0.68f - kick * 4.5f
            val readyPull = (1f - w) * 3.5f

            if (spineZeroEntity != 0) {
                setBoneLocalEuler(tm, spineZeroEntity, rx = 4.0f + crouchPitch * 0.4f + jumpPitch, ry = idleYawComp, rz = 0f)
            }
            if (spineEntity != 0) {
                setBoneLocalEuler(tm, spineEntity, rx = 4.0f + crouchPitch * 0.3f, ry = 0f, rz = 0f)
            }
            if (chestEntity != 0) {
                setBoneLocalEuler(tm, chestEntity, rx = 4.0f + skyPitchChest + breathChest, ry = -8.0f + w * 3.0f, rz = 0f)
            }
            if (rightShoulderEntity != 0) {
                setBoneLocalEuler(tm, rightShoulderEntity, rx = 0f, ry = 0f, rz = 90f)
            }
            if (leftShoulderEntity != 0) {
                setBoneLocalEuler(tm, leftShoulderEntity, rx = 180f, ry = 0f, rz = -90f)
            }
            if (upperArmREntity != 0) {
                setBoneLocalEuler(tm, upperArmREntity, rx = 22.5f + clampedPitch * 0.14f - kick * 5.0f + readyPull, ry = 36.0f, rz = 44.5f)
            }
            if (foreArmREntity != 0) {
                setBoneLocalEuler(tm, foreArmREntity, rx = 57.0f - kick * 3.0f, ry = 26.5f, rz = 28.5f)
            }
            if (rightWristEntity != 0) {
                setBoneLocalEuler(tm, rightWristEntity, rx = 19.5f, ry = 19.0f, rz = 49.0f)
            }
            if (upperArmLEntity != 0) {
                setBoneLocalEuler(tm, upperArmLEntity, rx = -48.5f + clampedPitch * 0.12f, ry = 108.5f, rz = -59.0f)
            }
            if (foreArmLEntity != 0) {
                setBoneLocalEuler(tm, foreArmLEntity, rx = 22.0f, ry = 25.0f, rz = -6.0f)
            }
            if (leftWristEntity != 0) {
                setBoneLocalEuler(tm, leftWristEntity, rx = 20.0f, ry = 24.0f, rz = 2.0f)
            }
            // Curl fingers around rifle pistol grip (Right) and handguard/forend (Left)
            for (k in 0 until 4) {
                if (rightFingerProximal[k] != 0) setBoneLocalEuler(tm, rightFingerProximal[k], 0f, 0f, 26f)
                if (rightFingerMiddle[k] != 0) setBoneLocalEuler(tm, rightFingerMiddle[k], 0f, 0f, 60f)
                if (rightFingerDistal[k] != 0) setBoneLocalEuler(tm, rightFingerDistal[k], 0f, 0f, 44f)
                if (leftFingerProximal[k] != 0) setBoneLocalEuler(tm, leftFingerProximal[k], 0f, 0f, 24f)
                if (leftFingerMiddle[k] != 0) setBoneLocalEuler(tm, leftFingerMiddle[k], 0f, 0f, 56f)
                if (leftFingerDistal[k] != 0) setBoneLocalEuler(tm, leftFingerDistal[k], 0f, 0f, 40f)
            }
        } else if (aimStanceWeight > 0.02f || recoilAmount > 0.02f || abs(clampedPitch) > 2f) {
            val pitchTrack = clampedPitch * (0.48f + 0.34f * w)
            // Cyber Vanguard uses native Idle_Gun_Pointing / Idle_Gun_Shoot / Run_Shoot clips + sky pitch tracking
            if (chestEntity != 0) {
                rotateBoneLocal(tm, chestEntity, rx = pitchTrack * 0.65f - kick * 4.5f, ry = 0f, rz = 0f)
            }
            if (upperArmREntity != 0) {
                rotateBoneLocal(tm, upperArmREntity, rx = pitchTrack * 0.40f - kick * 9f - 4f * w, ry = 0f, rz = 0f)
            }
            if (upperArmLEntity != 0) {
                rotateBoneLocal(tm, upperArmLEntity, rx = pitchTrack * 0.32f, ry = 0f, rz = 0f)
            }
        }

        // 3. True Sagittal Knee-Bending Squat (crouchWeight) OR Mid-Air Jump Tuck (jumpKneeWeight)
        // Rotates around character's horizontal root +X axis (projected into each bone's world basis)
        // so legs ALWAYS bend cleanly forward/back regardless of Blender/Mixamo bone roll!
        val c = crouchWeight.coerceIn(0f, 1f)
        if (!isMixamoRig && bodyEntity != 0) {
            val bti = tm.getInstance(bodyEntity)
            if (bti != 0) {
                tm.getTransform(bti, localMat)
                localMat[13] = bodyBaseLocalY - 0.00175f * c
                tm.setTransform(bti, localMat)
            }
        }

        if (c > 0.02f) {
            val moveSpread = if (isMoving) 4f else 0f
            if (isMixamoRig) {
                // soldier.glb faces -Z in model space -> +angle bends thighs forward (-Z), -angle bends knees back (+Z)
                if (hipsEntity != 0) rotateBoneAroundRootRightAxis(tm, hipsEntity, 6f * c)
                if (spineEntity != 0) rotateBoneAroundRootRightAxis(tm, spineEntity, 6f * c)
                if (upperLegLEntity != 0) rotateBoneAroundRootRightAxis(tm, upperLegLEntity, (36f - moveSpread) * c)
                if (lowerLegLEntity != 0) rotateBoneAroundRootRightAxis(tm, lowerLegLEntity, (-76f + moveSpread) * c)
                if (footLEntity != 0) rotateBoneAroundRootRightAxis(tm, footLEntity, 28f * c)
                if (upperLegREntity != 0) rotateBoneAroundRootRightAxis(tm, upperLegREntity, (52f - moveSpread) * c)
                if (lowerLegREntity != 0) rotateBoneAroundRootRightAxis(tm, lowerLegREntity, (-84f + moveSpread) * c)
                if (footREntity != 0) rotateBoneAroundRootRightAxis(tm, footREntity, 24f * c)
            } else {
                // cyber_char.glb faces +Z in model space -> -angle bends thighs forward (+Z), +angle bends knees back (-Z)
                if (chestEntity != 0) rotateBoneAroundRootRightAxis(tm, chestEntity, 10f * c)
                if (upperLegLEntity != 0) rotateBoneAroundRootRightAxis(tm, upperLegLEntity, (-56f + moveSpread) * c)
                if (lowerLegLEntity != 0) rotateBoneAroundRootRightAxis(tm, lowerLegLEntity, (80f - moveSpread) * c)
                if (upperLegREntity != 0) rotateBoneAroundRootRightAxis(tm, upperLegREntity, (-36f + moveSpread) * c)
                if (lowerLegREntity != 0) rotateBoneAroundRootRightAxis(tm, lowerLegREntity, (68f - moveSpread) * c)
            }
        } else if (jumpKneeWeight > 0.02f) {
            val j = jumpKneeWeight.coerceIn(0f, 1f)
            if (isMixamoRig) {
                if (upperLegLEntity != 0) rotateBoneAroundRootRightAxis(tm, upperLegLEntity, 38f * j)
                if (lowerLegLEntity != 0) rotateBoneAroundRootRightAxis(tm, lowerLegLEntity, -68f * j)
                if (upperLegREntity != 0) rotateBoneAroundRootRightAxis(tm, upperLegREntity, 24f * j)
                if (lowerLegREntity != 0) rotateBoneAroundRootRightAxis(tm, lowerLegREntity, -50f * j)
            } else {
                if (upperLegLEntity != 0) rotateBoneAroundRootRightAxis(tm, upperLegLEntity, -40f * j)
                if (lowerLegLEntity != 0) rotateBoneAroundRootRightAxis(tm, lowerLegLEntity, 66f * j)
                if (upperLegREntity != 0) rotateBoneAroundRootRightAxis(tm, upperLegREntity, -26f * j)
                if (lowerLegREntity != 0) rotateBoneAroundRootRightAxis(tm, lowerLegREntity, 48f * j)
            }
        }
    }

    private fun rotateBoneAroundRootRightAxis(
        tm: com.google.android.filament.TransformManager,
        entity: Int,
        angleDeg: Float
    ) {
        if (abs(angleDeg) < 0.01f) return
        val ti = tm.getInstance(entity)
        val rti = tm.getInstance(rootEntity)
        if (ti == 0 || rti == 0) return

        tm.getWorldTransform(rti, rootWorldMat)
        var rxx = rootWorldMat[0]
        var rxy = rootWorldMat[1]
        var rxz = rootWorldMat[2]
        val rLen = sqrt(rxx * rxx + rxy * rxy + rxz * rxz).coerceAtLeast(1e-5f)
        rxx /= rLen; rxy /= rLen; rxz /= rLen

        tm.getWorldTransform(ti, worldMat)
        val c0Len = sqrt(worldMat[0] * worldMat[0] + worldMat[1] * worldMat[1] + worldMat[2] * worldMat[2]).coerceAtLeast(1e-5f)
        val c1Len = sqrt(worldMat[4] * worldMat[4] + worldMat[5] * worldMat[5] + worldMat[6] * worldMat[6]).coerceAtLeast(1e-5f)
        val c2Len = sqrt(worldMat[8] * worldMat[8] + worldMat[9] * worldMat[9] + worldMat[10] * worldMat[10]).coerceAtLeast(1e-5f)

        var ax = (worldMat[0] * rxx + worldMat[1] * rxy + worldMat[2] * rxz) / c0Len
        var ay = (worldMat[4] * rxx + worldMat[5] * rxy + worldMat[6] * rxz) / c1Len
        var az = (worldMat[8] * rxx + worldMat[9] * rxy + worldMat[10] * rxz) / c2Len
        val aLen = sqrt(ax * ax + ay * ay + az * az).coerceAtLeast(1e-5f)
        ax /= aLen; ay /= aLen; az /= aLen

        tm.getTransform(ti, localMat)
        Matrix.rotateM(localMat, 0, angleDeg, ax, ay, az)
        tm.setTransform(ti, localMat)
    }

    private fun setBoneLocalEuler(
        tm: com.google.android.filament.TransformManager,
        entity: Int,
        rx: Float,
        ry: Float,
        rz: Float
    ) {
        val ti = tm.getInstance(entity)
        if (ti == 0) return
        tm.getTransform(ti, localMat)
        val tx = localMat[12]
        val ty = localMat[13]
        val tz = localMat[14]
        Matrix.setIdentityM(localMat, 0)
        if (rx != 0f) Matrix.rotateM(localMat, 0, rx, 1f, 0f, 0f)
        if (ry != 0f) Matrix.rotateM(localMat, 0, ry, 0f, 1f, 0f)
        if (rz != 0f) Matrix.rotateM(localMat, 0, rz, 0f, 0f, 1f)
        localMat[12] = tx
        localMat[13] = ty
        localMat[14] = tz
        tm.setTransform(ti, localMat)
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

    /**
     * Reads world position of the left support hand bone for aligning two-handed rifles cleanly.
     */
    fun getLeftHandWorldPosition(): Triple<Float, Float, Float>? {
        if (handLEntity == 0) return null
        val tm = engine.transformManager
        val ti = tm.getInstance(handLEntity)
        if (ti == 0) return null
        tm.getWorldTransform(ti, worldMat)
        return Triple(worldMat[12], worldMat[13], worldMat[14])
    }

    /**
     * Reads world position of the upper chest/spine bone so the dorsal jetpack tracks breathing, crouch, and lean seamlessly.
     */
    fun getChestWorldPosition(): Triple<Float, Float, Float>? {
        val bone = when {
            chestEntity != 0 -> chestEntity
            spineEntity != 0 -> spineEntity
            else -> return null
        }
        val tm = engine.transformManager
        val ti = tm.getInstance(bone)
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
    private val defaultSampler = TextureSampler()
    private val dummyWhiteTex: Texture = createSolid1x1Texture(255, 255, 255, 255)
    private val dummyNormalTex: Texture = createSolid1x1Texture(128, 128, 255, 255)

    private val scratchTransform = FloatArray(16)

    private fun createSolid1x1Texture(r: Int, g: Int, b: Int, a: Int): Texture {
        val tex = Texture.Builder()
            .width(1)
            .height(1)
            .levels(1)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.RGBA8)
            .build(engine)
        val buf = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        buf.put(r.toByte()).put(g.toByte()).put(b.toByte()).put(a.toByte())
        buf.flip()
        val pbd = Texture.PixelBufferDescriptor(buf, Texture.Format.RGBA, Texture.Type.UBYTE)
        tex.setImage(engine, 0, pbd)
        return tex
    }

    fun assetExists(assetPath: String): Boolean {
        return try {
            assetManager.open(assetPath).use { true }
        } catch (_: Exception) {
            false
        }
    }

    fun loadInstanced(
        assetPath: String,
        instanceCount: Int,
        targetHeightMeters: Float? = null,
        targetLengthMeters: Float? = null,
        uniformScale: Float? = null,
        castShadows: Boolean = true,
        receiveShadows: Boolean = true,
        hideNodeKeywords: List<String> = emptyList(),
        centerFootOrigin: Boolean = false,
        palette: AssetPalette? = null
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
            uniformScale != null -> uniformScale
            targetLengthMeters != null -> targetLengthMeters / maxOf(w, d)
            targetHeightMeters != null -> targetHeightMeters / h
            else -> 1f
        }.coerceIn(0.001f, 1500f)

        val scaleY = when {
            uniformScale != null -> uniformScale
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

        if (palette != null) {
            for (inst in instances) {
                if (inst != null) applyInstancePalette(inst, palette)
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
        extraScale: Float = 1f,
        extraScaleY: Float = extraScale,
        onEntities: ((IntArray) -> Unit)? = null
    ) {
        val visible = getVisibleEntities(template, instance)
        if (onEntities != null) {
            onEntities(visible)
        } else if (visible.isNotEmpty()) {
            scene.addEntities(visible)
        }
        setEntityTransform(
            rootEntity = instance.root,
            x = x,
            y = y + template.groundOffsetY * extraScaleY,
            z = z,
            rotYDeg = rotYDeg,
            rotXDeg = rotXDeg,
            scale = template.baseScale * extraScale,
            scaleY = template.baseScaleY * extraScaleY,
            centerOffsetX = template.centerOffsetX * extraScale,
            centerOffsetZ = template.centerOffsetZ * extraScale
        )
    }

    fun getVisibleEntities(template: LoadedModelTemplate, instance: FilamentInstance): IntArray {
        return if (template.hiddenEntities.isEmpty()) {
            instance.entities
        } else {
            instance.entities.filter { !template.hiddenEntities.contains(it) }.toIntArray()
        }
    }

    fun addVisibleEntities(template: LoadedModelTemplate, instance: FilamentInstance, scene: Scene) {
        val visible = getVisibleEntities(template, instance)
        if (visible.isNotEmpty()) scene.addEntities(visible)
    }

    fun applyInstancePalette(instance: FilamentInstance, palette: AssetPalette) {
        for (mi in instance.materialInstances) {
            val nm = mi.name
            when (palette) {
                AssetPalette.LOBBY_HANGAR -> when {
                    nm.equals("MI_Trim_01", true) -> setMatColor(mi, 0.22f, 0.27f, 0.35f, metallic = 0.52f, roughness = 0.38f)
                    nm.equals("MI_Trim_02", true) -> setMatColor(mi, 0.13f, 0.17f, 0.23f, metallic = 0.62f, roughness = 0.34f)
                    nm.equals("MI_Trim_03", true) -> setMatColor(mi, 0.17f, 0.29f, 0.42f, metallic = 0.56f, roughness = 0.35f)
                    nm.equals("MI_Trim_03_Dark", true) || nm.equals("M_Black", true) -> setMatColor(mi, 0.08f, 0.10f, 0.14f, metallic = 0.55f, roughness = 0.40f)
                    nm.equals("MI_PaddedWall", true) -> setMatColor(mi, 0.16f, 0.22f, 0.30f, metallic = 0.28f, roughness = 0.52f)
                    nm.equals("MI_Trim_01_Floor", true) || nm.equals("MI_Decal_Grey", true) -> setMatColor(mi, 0.15f, 0.19f, 0.26f, metallic = 0.45f, roughness = 0.42f)
                    nm.equals("M_Decal_White", true) -> setMatColor(mi, 0.18f, 0.86f, 1.0f, metallic = 0.2f, roughness = 0.25f, emR = 0.14f, emG = 0.88f, emB = 1.15f)
                    nm.equals("MI_Decal_Red", true) || nm.equals("M_LightFade_Red", true) -> setMatColor(mi, 1.0f, 0.48f, 0.10f, metallic = 0.15f, roughness = 0.25f, emR = 1.25f, emG = 0.52f, emB = 0.08f)
                    nm.equals("M_Decal_Screen", true) -> setMatColor(mi, 0.08f, 0.88f, 1.0f, metallic = 0.1f, roughness = 0.15f, emR = 0.16f, emG = 1.15f, emB = 1.45f)
                    nm.equals("M_Glass", true) -> setMatColor(mi, 0.06f, 0.42f, 0.68f, metallic = 0.72f, roughness = 0.12f, emR = 0.05f, emG = 0.36f, emB = 0.62f)
                }
                AssetPalette.MEGA_LAB -> when {
                    nm.equals("MI_Trim_01", true) -> setMatColor(mi, 0.15f, 0.24f, 0.33f, metallic = 0.50f, roughness = 0.36f)
                    nm.equals("MI_Trim_02", true) -> setMatColor(mi, 0.09f, 0.14f, 0.20f, metallic = 0.60f, roughness = 0.32f)
                    nm.equals("MI_Trim_03", true) -> setMatColor(mi, 0.12f, 0.34f, 0.44f, metallic = 0.55f, roughness = 0.34f)
                    nm.equals("MI_Trim_03_Dark", true) || nm.equals("M_Black", true) -> setMatColor(mi, 0.06f, 0.09f, 0.13f, metallic = 0.52f, roughness = 0.42f)
                    nm.equals("MI_PaddedWall", true) -> setMatColor(mi, 0.13f, 0.28f, 0.34f, metallic = 0.22f, roughness = 0.50f)
                    nm.equals("MI_Trim_01_Floor", true) || nm.equals("MI_Decal_Grey", true) -> setMatColor(mi, 0.12f, 0.18f, 0.24f, metallic = 0.42f, roughness = 0.42f)
                    nm.equals("M_Decal_White", true) -> setMatColor(mi, 0.14f, 0.96f, 0.84f, metallic = 0.15f, roughness = 0.22f, emR = 0.12f, emG = 1.05f, emB = 0.92f)
                    nm.equals("MI_Decal_Red", true) || nm.equals("M_LightFade_Red", true) -> setMatColor(mi, 0.98f, 0.20f, 0.14f, metallic = 0.15f, roughness = 0.22f, emR = 1.15f, emG = 0.18f, emB = 0.10f)
                    nm.equals("M_Decal_Screen", true) -> setMatColor(mi, 0.08f, 0.95f, 0.88f, metallic = 0.1f, roughness = 0.14f, emR = 0.12f, emG = 1.25f, emB = 1.15f)
                    nm.equals("M_Glass", true) -> setMatColor(mi, 0.05f, 0.52f, 0.66f, metallic = 0.72f, roughness = 0.10f, emR = 0.06f, emG = 0.46f, emB = 0.62f)
                }
                AssetPalette.INDUSTRY -> when {
                    nm.equals("MI_Trim_01", true) -> setMatColor(mi, 0.34f, 0.20f, 0.14f, metallic = 0.46f, roughness = 0.58f)
                    nm.equals("MI_Trim_02", true) -> setMatColor(mi, 0.16f, 0.15f, 0.15f, metallic = 0.58f, roughness = 0.52f)
                    nm.equals("MI_Trim_03", true) -> setMatColor(mi, 0.30f, 0.24f, 0.15f, metallic = 0.48f, roughness = 0.56f)
                    nm.equals("MI_Trim_03_Dark", true) || nm.equals("M_Black", true) -> setMatColor(mi, 0.10f, 0.09f, 0.09f, metallic = 0.50f, roughness = 0.60f)
                    nm.equals("MI_PaddedWall", true) -> setMatColor(mi, 0.28f, 0.22f, 0.16f, metallic = 0.30f, roughness = 0.65f)
                    nm.equals("MI_Trim_01_Floor", true) || nm.equals("MI_Decal_Grey", true) -> setMatColor(mi, 0.22f, 0.18f, 0.15f, metallic = 0.35f, roughness = 0.62f)
                    nm.equals("M_Decal_White", true) || nm.equals("MI_Decal_Red", true) || nm.equals("M_LightFade_Red", true) -> setMatColor(mi, 1.0f, 0.48f, 0.08f, metallic = 0.2f, roughness = 0.28f, emR = 1.25f, emG = 0.50f, emB = 0.06f)
                    nm.equals("M_Decal_Screen", true) -> setMatColor(mi, 1.0f, 0.58f, 0.12f, metallic = 0.1f, roughness = 0.18f, emR = 1.25f, emG = 0.62f, emB = 0.10f)
                    nm.equals("M_Glass", true) -> setMatColor(mi, 0.46f, 0.26f, 0.08f, metallic = 0.6f, roughness = 0.20f, emR = 0.38f, emG = 0.18f, emB = 0.04f)
                }
                AssetPalette.METROPOLIS -> when {
                    nm.equals("White", true) || nm.equals("WhiteBlue", true) -> setMatColor(mi, 0.20f, 0.26f, 0.36f, metallic = 0.38f, roughness = 0.44f)
                    nm.equals("Beige", true) || nm.equals("LightYellow", true) -> setMatColor(mi, 0.24f, 0.22f, 0.28f, metallic = 0.30f, roughness = 0.50f)
                    nm.equals("LightBlue", true) || nm.equals("GreyBlue", true) -> setMatColor(mi, 0.14f, 0.24f, 0.38f, metallic = 0.52f, roughness = 0.36f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.15f, 0.18f, 0.24f, metallic = 0.42f, roughness = 0.46f)
                    nm.equals("DarkGrey", true) || nm.equals("Dark", true) -> setMatColor(mi, 0.08f, 0.10f, 0.14f, metallic = 0.50f, roughness = 0.40f)
                    nm.equals("Windows", true) || nm.equals("Glass", true) -> setMatColor(mi, 0.14f, 0.56f, 0.88f, metallic = 0.78f, roughness = 0.12f, emR = 0.16f, emG = 0.52f, emB = 0.88f)
                    nm.equals("Light", true) -> setMatColor(mi, 1.0f, 0.72f, 0.24f, metallic = 0.1f, roughness = 0.2f, emR = 1.2f, emG = 0.78f, emB = 0.22f)
                    nm.equals("BrickRed", true) || nm.equals("DarkRed", true) -> setMatColor(mi, 0.36f, 0.14f, 0.16f, metallic = 0.18f, roughness = 0.62f)
                    nm.equals("Bricks", true) || nm.equals("Main", true) -> setMatColor(mi, 0.14f, 0.26f, 0.32f, metallic = 0.35f, roughness = 0.48f)
                    nm.equals("MI_Trim_01", true) -> setMatColor(mi, 0.18f, 0.24f, 0.34f, metallic = 0.50f, roughness = 0.38f)
                    nm.equals("MI_Trim_02", true) -> setMatColor(mi, 0.11f, 0.15f, 0.22f, metallic = 0.58f, roughness = 0.36f)
                    nm.equals("M_Decal_White", true) -> setMatColor(mi, 0.18f, 0.86f, 1.0f, emR = 0.18f, emG = 0.90f, emB = 1.15f)
                }
                AssetPalette.HERO_CYBER -> when {
                    nm.equals("Main", true) -> setMatColor(mi, 0.09f, 0.13f, 0.21f, metallic = 0.82f, roughness = 0.22f)
                    nm.equals("Black", true) -> setMatColor(mi, 0.03f, 0.04f, 0.06f, metallic = 0.66f, roughness = 0.34f)
                    nm.equals("Accent", true) -> setMatColor(mi, 0.08f, 0.96f, 1.0f, metallic = 0.55f, roughness = 0.16f, emR = 0.22f, emG = 1.65f, emB = 1.95f)
                    nm.equals("Accent_Dark", true) -> setMatColor(mi, 0.94f, 0.64f, 0.14f, metallic = 0.78f, roughness = 0.24f, emR = 0.42f, emG = 0.22f, emB = 0.04f)
                    nm.equals("Material", true) -> setMatColor(mi, 0.16f, 0.98f, 1.0f, metallic = 0.25f, roughness = 0.12f, emR = 0.36f, emG = 1.75f, emB = 2.05f)
                    nm.equals("Blade", true) || nm.equals("Blade_Edge", true) -> setMatColor(mi, 0.12f, 0.90f, 1.0f, emR = 0.28f, emG = 1.35f, emB = 1.85f)
                }
                AssetPalette.HERO_SOLDIER -> when {
                    nm.contains("Visor", true) -> setMatColor(mi, 0.20f, 0.92f, 1.0f, metallic = 0.78f, roughness = 0.10f, emR = 0.18f, emG = 0.95f, emB = 1.25f)
                    else -> setMatColor(mi, 0.72f, 0.82f, 0.94f, metallic = 0.38f, roughness = 0.42f)
                }
                AssetPalette.WEAPON_CARBINE -> when {
                    nm.equals("Main", true) -> setMatColor(mi, 0.12f, 0.72f, 0.96f, metallic = 0.62f, roughness = 0.26f, emR = 0.10f, emG = 0.88f, emB = 1.25f)
                    nm.equals("White", true) -> setMatColor(mi, 0.26f, 0.32f, 0.40f, metallic = 0.65f, roughness = 0.32f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.13f, 0.16f, 0.22f, metallic = 0.72f, roughness = 0.30f)
                    else -> setMatColor(mi, 0.05f, 0.06f, 0.09f, metallic = 0.68f, roughness = 0.34f)
                }
                AssetPalette.WEAPON_SCATTER -> when {
                    nm.equals("Main", true) -> setMatColor(mi, 1.0f, 0.48f, 0.10f, metallic = 0.62f, roughness = 0.26f, emR = 1.25f, emG = 0.50f, emB = 0.08f)
                    nm.equals("White", true) -> setMatColor(mi, 0.28f, 0.26f, 0.28f, metallic = 0.65f, roughness = 0.32f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.15f, 0.14f, 0.16f, metallic = 0.72f, roughness = 0.30f)
                    else -> setMatColor(mi, 0.06f, 0.05f, 0.06f, metallic = 0.68f, roughness = 0.34f)
                }
                AssetPalette.WEAPON_RAIL -> when {
                    nm.equals("Main", true) -> setMatColor(mi, 0.16f, 0.96f, 0.52f, metallic = 0.62f, roughness = 0.24f, emR = 0.18f, emG = 1.25f, emB = 0.58f)
                    nm.equals("White", true) -> setMatColor(mi, 0.22f, 0.30f, 0.28f, metallic = 0.68f, roughness = 0.28f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.11f, 0.15f, 0.16f, metallic = 0.74f, roughness = 0.28f)
                    else -> setMatColor(mi, 0.05f, 0.07f, 0.07f, metallic = 0.70f, roughness = 0.32f)
                }
                AssetPalette.WEAPON_LASER -> when {
                    nm.equals("Main", true) -> setMatColor(mi, 1.0f, 0.18f, 0.76f, metallic = 0.72f, roughness = 0.18f, emR = 1.55f, emG = 0.20f, emB = 1.15f)
                    nm.equals("White", true) -> setMatColor(mi, 0.20f, 0.18f, 0.28f, metallic = 0.74f, roughness = 0.26f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.10f, 0.10f, 0.16f, metallic = 0.76f, roughness = 0.28f)
                    else -> setMatColor(mi, 0.05f, 0.04f, 0.08f, metallic = 0.74f, roughness = 0.30f)
                }
                AssetPalette.WEAPON_CRYO -> when {
                    nm.equals("Main", true) -> setMatColor(mi, 0.30f, 0.88f, 1.0f, metallic = 0.68f, roughness = 0.20f, emR = 0.36f, emG = 1.35f, emB = 1.75f)
                    nm.equals("White", true) -> setMatColor(mi, 0.62f, 0.74f, 0.84f, metallic = 0.56f, roughness = 0.24f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.16f, 0.26f, 0.36f, metallic = 0.70f, roughness = 0.28f)
                    else -> setMatColor(mi, 0.06f, 0.10f, 0.16f, metallic = 0.70f, roughness = 0.30f)
                }
                AssetPalette.WEAPON_NOVA -> when {
                    nm.equals("Main", true) -> setMatColor(mi, 1.0f, 0.78f, 0.18f, metallic = 0.76f, roughness = 0.18f, emR = 1.65f, emG = 1.15f, emB = 0.18f)
                    nm.equals("White", true) -> setMatColor(mi, 0.24f, 0.22f, 0.20f, metallic = 0.74f, roughness = 0.26f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.14f, 0.12f, 0.12f, metallic = 0.76f, roughness = 0.28f)
                    else -> setMatColor(mi, 0.06f, 0.05f, 0.05f, metallic = 0.76f, roughness = 0.30f)
                }
                AssetPalette.SCI_FI_POD -> when {
                    nm.equals("Glass", true) -> setMatColor(mi, 0.08f, 0.78f, 0.95f, metallic = 0.65f, roughness = 0.10f, emR = 0.10f, emG = 0.85f, emB = 1.10f)
                    nm.equals("Accent", true) -> setMatColor(mi, 0.14f, 0.92f, 0.88f, emR = 0.12f, emG = 0.95f, emB = 0.92f)
                    nm.equals("DarkAccent", true) -> setMatColor(mi, 0.08f, 0.28f, 0.36f, metallic = 0.58f, roughness = 0.36f)
                    nm.equals("Main", true) -> setMatColor(mi, 0.18f, 0.24f, 0.32f, metallic = 0.62f, roughness = 0.34f)
                    else -> setMatColor(mi, 0.09f, 0.12f, 0.16f, metallic = 0.65f, roughness = 0.38f)
                }
                AssetPalette.TELEPORTER -> when {
                    nm.equals("Accent", true) -> setMatColor(mi, 0.12f, 0.92f, 1.0f, emR = 0.18f, emG = 1.25f, emB = 1.55f)
                    nm.equals("Main", true) -> setMatColor(mi, 0.18f, 0.26f, 0.36f, metallic = 0.66f, roughness = 0.30f)
                    else -> setMatColor(mi, 0.08f, 0.11f, 0.16f, metallic = 0.68f, roughness = 0.34f)
                }
                AssetPalette.REACTOR -> when {
                    nm.equals("Accent", true) -> setMatColor(mi, 0.14f, 0.98f, 0.72f, emR = 0.16f, emG = 1.25f, emB = 0.88f)
                    nm.equals("Main", true) -> setMatColor(mi, 0.20f, 0.27f, 0.36f, metallic = 0.68f, roughness = 0.28f)
                    else -> setMatColor(mi, 0.09f, 0.12f, 0.16f, metallic = 0.64f, roughness = 0.36f)
                }
                AssetPalette.CYBER_SCREEN -> when {
                    nm.equals("Texture_Signs", true) -> setMatColor(mi, 0.08f, 0.88f, 1.0f, metallic = 0.20f, roughness = 0.14f, emR = 0.14f, emG = 1.15f, emB = 1.48f)
                    nm.equals("LightGrey", true) -> setMatColor(mi, 0.18f, 0.24f, 0.33f, metallic = 0.60f, roughness = 0.36f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.12f, 0.15f, 0.22f, metallic = 0.64f, roughness = 0.38f)
                    else -> setMatColor(mi, 0.06f, 0.08f, 0.12f, metallic = 0.62f, roughness = 0.40f)
                }
                AssetPalette.CYBER_PLATFORM -> when {
                    nm.equals("Texture_Signs", true) || nm.equals("Orange", true) -> setMatColor(mi, 0.12f, 0.86f, 1.0f, metallic = 0.30f, roughness = 0.24f, emR = 0.14f, emG = 0.88f, emB = 1.18f)
                    nm.equals("LightGrey", true) -> setMatColor(mi, 0.20f, 0.25f, 0.34f, metallic = 0.56f, roughness = 0.36f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.13f, 0.17f, 0.24f, metallic = 0.60f, roughness = 0.38f)
                    else -> setMatColor(mi, 0.07f, 0.09f, 0.13f, metallic = 0.62f, roughness = 0.40f)
                }
                AssetPalette.BOOST_PAD -> when {
                    nm.equals("Texture_Signs", true) || nm.equals("Orange", true) -> setMatColor(mi, 0.18f, 1.0f, 0.58f, metallic = 0.22f, roughness = 0.20f, emR = 0.22f, emG = 1.45f, emB = 0.72f)
                    nm.equals("LightGrey", true) -> setMatColor(mi, 0.14f, 0.28f, 0.24f, metallic = 0.62f, roughness = 0.32f)
                    else -> setMatColor(mi, 0.07f, 0.14f, 0.12f, metallic = 0.62f, roughness = 0.36f)
                }
                AssetPalette.LOOTBOX -> when {
                    nm.equals("Orange", true) -> setMatColor(mi, 1.0f, 0.64f, 0.12f, metallic = 0.45f, roughness = 0.28f, emR = 0.95f, emG = 0.52f, emB = 0.08f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.18f, 0.22f, 0.28f, metallic = 0.58f, roughness = 0.36f)
                    else -> setMatColor(mi, 0.08f, 0.10f, 0.14f, metallic = 0.62f, roughness = 0.40f)
                }
                AssetPalette.TURRET -> when {
                    nm.equals("Orange", true) -> setMatColor(mi, 1.0f, 0.46f, 0.10f, metallic = 0.52f, roughness = 0.28f, emR = 0.90f, emG = 0.38f, emB = 0.06f)
                    nm.equals("LightGrey", true) -> setMatColor(mi, 0.24f, 0.29f, 0.36f, metallic = 0.68f, roughness = 0.30f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.14f, 0.18f, 0.24f, metallic = 0.68f, roughness = 0.34f)
                    else -> setMatColor(mi, 0.06f, 0.08f, 0.10f, metallic = 0.72f, roughness = 0.36f)
                }
                AssetPalette.STREET_LIGHT -> when {
                    nm.equals("Light", true) -> setMatColor(mi, 0.36f, 0.92f, 1.0f, emR = 0.48f, emG = 1.25f, emB = 1.55f)
                    nm.equals("LightGrey", true) -> setMatColor(mi, 0.18f, 0.22f, 0.28f, metallic = 0.62f, roughness = 0.34f)
                    else -> setMatColor(mi, 0.10f, 0.12f, 0.16f, metallic = 0.64f, roughness = 0.38f)
                }
                AssetPalette.MOUNTAIN -> when {
                    nm.equals("Snow", true) -> setMatColor(mi, 0.22f, 0.25f, 0.30f, metallic = 0.0f, roughness = 0.92f)
                    nm.equals("Stone", true) -> setMatColor(mi, 0.16f, 0.18f, 0.21f, metallic = 0.0f, roughness = 0.95f)
                    nm.equals("Dirt", true) -> setMatColor(mi, 0.14f, 0.11f, 0.08f, metallic = 0.0f, roughness = 0.96f)
                }
                AssetPalette.COVER_BARRIER -> when {
                    nm.equals("Grey", true) -> setMatColor(mi, 0.18f, 0.24f, 0.32f, metallic = 0.56f, roughness = 0.40f)
                    else -> setMatColor(mi, 0.09f, 0.12f, 0.16f, metallic = 0.58f, roughness = 0.44f)
                }
                AssetPalette.TANK_BAY -> when {
                    nm.contains("Main_Light", true) -> setMatColor(mi, 0.24f, 0.36f, 0.48f, metallic = 0.70f, roughness = 0.28f)
                    nm.contains("Main_Details", true) -> setMatColor(mi, 1.0f, 0.62f, 0.12f, metallic = 0.56f, roughness = 0.24f, emR = 0.75f, emG = 0.40f, emB = 0.06f)
                    nm.contains("Main_Dark", true) -> setMatColor(mi, 0.08f, 0.11f, 0.16f, metallic = 0.72f, roughness = 0.32f)
                    nm.contains("Wheels", true) -> setMatColor(mi, 0.10f, 0.12f, 0.15f, metallic = 0.52f, roughness = 0.56f)
                    else -> setMatColor(mi, 0.14f, 0.26f, 0.36f, metallic = 0.68f, roughness = 0.28f)
                }
                AssetPalette.VILLAGE -> when {
                    nm.equals("MI_Trim_01", true) -> setMatColor(mi, 0.36f, 0.24f, 0.14f, metallic = 0.05f, roughness = 0.78f)
                    nm.equals("MI_Trim_02", true) -> setMatColor(mi, 0.22f, 0.14f, 0.09f, metallic = 0.05f, roughness = 0.82f)
                    else -> setMatColor(mi, 0.28f, 0.19f, 0.12f, metallic = 0.05f, roughness = 0.80f)
                }
                AssetPalette.RADAR_DISH -> when {
                    nm.equals("LightGrey", true) -> setMatColor(mi, 0.22f, 0.30f, 0.40f, metallic = 0.64f, roughness = 0.30f)
                    nm.equals("Grey", true) -> setMatColor(mi, 0.14f, 0.20f, 0.28f, metallic = 0.66f, roughness = 0.34f, emR = 0.06f, emG = 0.44f, emB = 0.62f)
                    else -> setMatColor(mi, 0.08f, 0.11f, 0.16f, metallic = 0.70f, roughness = 0.36f)
                }
            }
        }
    }

    private fun setMatColor(
        mi: MaterialInstance,
        r: Float,
        g: Float,
        b: Float,
        metallic: Float? = null,
        roughness: Float? = null,
        emR: Float? = null,
        emG: Float? = null,
        emB: Float? = null
    ) {
        val mat = mi.material
        if (mat.hasParameter("baseColorFactor")) {
            mi.setParameter("baseColorFactor", r, g, b, 1.0f)
        }
        if (metallic != null && mat.hasParameter("metallicFactor")) {
            mi.setParameter("metallicFactor", metallic)
        }
        if (roughness != null && mat.hasParameter("roughnessFactor")) {
            mi.setParameter("roughnessFactor", roughness)
        }
        if (emR != null && emG != null && emB != null) {
            val emParam = mat.parameters.firstOrNull { it.name == "emissiveFactor" }
            if (emParam != null) {
                if (emParam.type == Material.Parameter.Type.FLOAT4) {
                    mi.setParameter("emissiveFactor", emR, emG, emB, 1.0f)
                } else {
                    mi.setParameter("emissiveFactor", emR, emG, emB)
                }
            }
        }
    }

    fun tintBotTeamMaterials(instance: FilamentInstance, isAlly: Boolean) {
        val armorR = if (isAlly) 0.10f else 0.86f
        val armorG = if (isAlly) 0.58f else 0.12f
        val armorB = if (isAlly) 0.96f else 0.14f

        val trimR = if (isAlly) 0.18f else 0.16f
        val trimG = if (isAlly) 0.26f else 0.15f
        val trimB = if (isAlly) 0.36f else 0.18f

        val visorR = if (isAlly) 0.18f else 1.0f
        val visorG = if (isAlly) 0.96f else 0.22f
        val visorB = if (isAlly) 1.0f else 0.08f

        var matchedAny = false
        for (mi in instance.materialInstances) {
            val name = mi.name
            when {
                name.equals("Main", ignoreCase = true) ||
                    name.equals("Orange", ignoreCase = true) ||
                    name.equals("Material.001", ignoreCase = true) ||
                    name.contains("Armor", ignoreCase = true) -> {
                    matchedAny = true
                    setMatColor(mi, armorR, armorG, armorB, metallic = 0.64f, roughness = 0.32f)
                }
                name.equals("Main2", ignoreCase = true) ||
                    name.equals("Material.002", ignoreCase = true) ||
                    name.equals("LightGrey", ignoreCase = true) ||
                    name.equals("Edge", ignoreCase = true) ||
                    name.equals("Material.004", ignoreCase = true) -> {
                    matchedAny = true
                    setMatColor(mi, trimR, trimG, trimB, metallic = 0.72f, roughness = 0.30f)
                }
                name.equals("Grey", ignoreCase = true) ||
                    name.equals("Dark", ignoreCase = true) ||
                    name.equals("Material.003", ignoreCase = true) ||
                    name.equals("Black", ignoreCase = true) -> {
                    matchedAny = true
                    setMatColor(mi, 0.07f, 0.09f, 0.12f, metallic = 0.66f, roughness = 0.36f)
                }
                name.equals("Eye", ignoreCase = true) ||
                    name.equals("LightGreen", ignoreCase = true) ||
                    name.equals("Material", ignoreCase = true) ||
                    name.equals("Accent", ignoreCase = true) -> {
                    matchedAny = true
                    setMatColor(
                        mi, visorR, visorG, visorB,
                        metallic = 0.20f, roughness = 0.15f,
                        emR = visorR * 2.1f, emG = visorG * 2.1f, emB = visorB * 2.1f
                    )
                }
            }
        }
        // Fallback for Soldier / textured armor rigs so Blue vs Red humanoid mechs stay visually distinct
        if (!matchedAny) {
            val tintR = if (isAlly) 0.42f else 1.0f
            val tintG = if (isAlly) 0.82f else 0.38f
            val tintB = if (isAlly) 1.0f else 0.34f
            for (mi in instance.materialInstances) {
                if (mi.name.contains("Visor", true)) {
                    setMatColor(
                        mi, visorR, visorG, visorB,
                        metallic = 0.72f, roughness = 0.12f,
                        emR = visorR * 1.8f, emG = visorG * 1.8f, emB = visorB * 1.8f
                    )
                } else {
                    setMatColor(mi, tintR, tintG, tintB, metallic = 0.42f, roughness = 0.40f)
                }
            }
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
        scaleZ: Float = scale,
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
        if (scale != 1f || scaleY != 1f || scaleZ != 1f) Matrix.scaleM(scratchTransform, 0, scale, scaleY, scaleZ)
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
        baseB: Float = 1f,
        doubleSided: Boolean = false
    ): MaterialInstance {
        val key = MaterialProvider.MaterialKey().apply {
            hasVertexColors = true
            this.doubleSided = doubleSided
            this.unlit = unlit
        }
        val uvMap = IntArray(8) { -1 }
        val baseMat = materialProvider.getMaterial(key, uvMap, null)
            ?: throw IllegalStateException("UbershaderProvider failed to provide vertex-color PBR material")
        val mi = materialProvider.createMaterialInstance(key, uvMap, null, null) ?: baseMat.createInstance()
        val mat = mi.material
        if (mat.hasParameter("baseColorIndex")) mi.setParameter("baseColorIndex", -1)
        if (mat.hasParameter("emissiveIndex")) mi.setParameter("emissiveIndex", -1)
        if (mat.hasParameter("metallicRoughnessIndex")) mi.setParameter("metallicRoughnessIndex", -1)
        if (mat.hasParameter("normalIndex")) mi.setParameter("normalIndex", -1)
        if (mat.hasParameter("aoIndex")) mi.setParameter("aoIndex", -1)
        if (mat.hasParameter("baseColorMap")) mi.setParameter("baseColorMap", dummyWhiteTex, defaultSampler)
        if (mat.hasParameter("emissiveMap")) mi.setParameter("emissiveMap", dummyWhiteTex, defaultSampler)
        if (mat.hasParameter("metallicRoughnessMap")) mi.setParameter("metallicRoughnessMap", dummyWhiteTex, defaultSampler)
        if (mat.hasParameter("occlusionMap")) mi.setParameter("occlusionMap", dummyWhiteTex, defaultSampler)
        if (mat.hasParameter("normalMap")) mi.setParameter("normalMap", dummyNormalTex, defaultSampler)

        if (mat.hasParameter("baseColorFactor")) {
            mi.setParameter("baseColorFactor", baseR, baseG, baseB, 1f)
        }
        if (!unlit) {
            if (mat.hasParameter("metallicFactor")) {
                mi.setParameter("metallicFactor", metallic)
            }
            if (mat.hasParameter("roughnessFactor")) {
                mi.setParameter("roughnessFactor", roughness)
            }
            val emParam = mat.parameters.firstOrNull { it.name == "emissiveFactor" }
            if (emParam != null) {
                if (emParam.type == Material.Parameter.Type.FLOAT4) {
                    mi.setParameter("emissiveFactor", emissiveR, emissiveG, emissiveB, 1f)
                } else {
                    mi.setParameter("emissiveFactor", emissiveR, emissiveG, emissiveB)
                }
            }
            if (emissiveStrengthNits > 0f && mat.hasParameter("emissiveStrength")) {
                mi.setParameter("emissiveStrength", emissiveStrengthNits)
            }
        }
        createdMaterials.add(mi)
        return mi
    }

    /**
     * Unlit HDR emissive material calibrated for Filament's ACES tone mapper + bloom.
     * Bypasses directional shadows and sky-cubemap specular reflections so fireballs,
     * collision flashes, plasma bolts, and lamps stay pure saturated fire/glow with zero black or silver/alloy shading.
     */
    fun createEmissiveMaterial(
        r: Float,
        g: Float,
        b: Float,
        hdrMult: Float = 1.0f,
        doubleSided: Boolean = true
    ): MaterialInstance {
        return createPbrMaterial(
            unlit = true,
            baseR = (r * hdrMult).coerceIn(0f, 3.6f),
            baseG = (g * hdrMult).coerceIn(0f, 3.6f),
            baseB = (b * hdrMult).coerceIn(0f, 3.6f),
            doubleSided = doubleSided
        )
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
        val strideBytes = 60
        val vBuf = ByteBuffer.allocateDirect(vertCount * strideBytes).order(ByteOrder.nativeOrder())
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
            vBuf.putFloat(0f).putFloat(0f) // UV0
            vBuf.putFloat(0f).putFloat(0f) // UV1
        }
        vBuf.flip()

        val iBuf = ByteBuffer.allocateDirect(indices.size * 4).order(ByteOrder.nativeOrder())
        for (idx in indices) iBuf.putInt(idx)
        iBuf.flip()

        val vb = VertexBuffer.Builder()
            .vertexCount(vertCount)
            .bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, strideBytes)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.FLOAT4, 12, strideBytes)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.FLOAT4, 28, strideBytes)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 44, strideBytes)
            .attribute(VertexBuffer.VertexAttribute.UV1, 0, VertexBuffer.AttributeType.FLOAT2, 52, strideBytes)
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
        engine.destroyTexture(dummyWhiteTex)
        engine.destroyTexture(dummyNormalTex)
        for (a in loadedAssets) assetLoader.destroyAsset(a)
        materialProvider.destroyMaterials()
        assetLoader.destroy()
        resourceLoader.destroy()
    }
}
