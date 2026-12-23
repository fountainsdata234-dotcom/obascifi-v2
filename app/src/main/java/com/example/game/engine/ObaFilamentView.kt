package com.example.game.engine

import android.content.Context
import android.view.Choreographer
import android.view.KeyEvent
import android.view.Surface
import android.view.SurfaceView
import com.example.game.model.GraphicsQuality
import com.example.game.model.HudState
import com.example.game.model.WeaponType
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class ObaFilamentView(
    context: Context,
    val simulation: WorldSimulation,
    private val onHudSnapshot: (HudState) -> Unit
) : SurfaceView(context), Choreographer.FrameCallback {

    companion object {
        @Volatile private var libsInitialized = false

        fun ensureInit() {
            if (!libsInitialized) {
                synchronized(this) {
                    if (!libsInitialized) {
                        Filament.init()
                        Gltfio.init()
                        Utils.init()
                        libsInitialized = true
                    }
                }
            }
        }
    }

    private val choreographer = Choreographer.getInstance()
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val displayHelper = DisplayHelper(context)

    private var engine: Engine
    private var renderer: Renderer
    private var scene: Scene
    private var filamentView: View
    private var camera: Camera
    private var cameraEntity: Int
    private var sunEntity: Int
    private var playerFillLightEntity: Int
    private var playerHeadlampEntity: Int
    private val botHeadlampEntities = IntArray(4)
    private var accentLightAEntity: Int
    private var accentLightBEntity: Int
    private var muzzleFlashLightEntity: Int
    private var explosionLightEntity: Int
    private var thrusterLightEntity: Int
    private var skybox: Skybox
    private var colorGrading: ColorGrading

    private var outdoorReflTex: Texture
    private var labReflTex: Texture
    private var outdoorIndirectLight: IndirectLight
    private var labIndirectLight: IndirectLight
    private var activeLobbyLighting: Boolean? = null

    private var swapChain: SwapChain? = null
    private var worldScene: FilamentWorldScene

    private var currentQuality: GraphicsQuality? = null
    private var nativeViewWidth = 0
    private var nativeViewHeight = 0
    private var lastFrameNs = 0L
    private var hudAccumSec = 0f
    private var fpsAccumSec = 0f
    private var frameCounter = 0
    private var currentFps = 60
    private var currentFov = 62.0
    private var isResumed = false

    // Cached view/atmosphere state to avoid 60Hz native state dirtying & allocations
    private var lastFogEnabled: Boolean? = null
    private var lastFogR = -1f
    private var lastFogG = -1f
    private var lastFogB = -1f
    private var lastFogDensity = -1f
    private var lastSkyR = -1f
    private var lastSkyG = -1f
    private var lastSkyB = -1f
    private var lastIblIntensity = -1f
    private var lastIsLobbyProj: Boolean? = null

    private var keyW = false; private var keyS = false
    private var keyA = false; private var keyD = false

    init {
        ensureInit()
        engine = Engine.create()
        renderer = engine.createRenderer()
        scene = engine.createScene()
        filamentView = engine.createView()

        cameraEntity = EntityManager.get().create()
        camera = engine.createCamera(cameraEntity)
        // Standard linear SDR/HDR exposure so unlit projectiles, fireballs, explosions & neon strips glow instead of crushing to black
        camera.setExposure(1.0f, 1.0f, 100.0f)
        filamentView.camera = camera
        filamentView.scene = scene

        // ACES Filmic Tone Mapping (keep bloom off on mobile GLES so bright bolts/lamps never cause rolling light waves)
        colorGrading = ColorGrading.Builder()
            .toneMapping(ColorGrading.ToneMapping.ACES)
            .build(engine)
        filamentView.colorGrading = colorGrading
        filamentView.bloomOptions = filamentView.bloomOptions.apply {
            enabled = false
        }

        skybox = Skybox.Builder().color(0.32f, 0.46f, 0.68f, 1.0f).build(engine)
        scene.skybox = skybox

        // Pure-CPU multi-mip reflection cubemaps: zero offscreen RGBA16F FBO/compute risk on GLES 3.0 emulators
        outdoorReflTex = createCpuPrefilteredCubemap(isLab = false)
        labReflTex = createCpuPrefilteredCubemap(isLab = true)

        val outdoorShBands = floatArrayOf(
            0.52f, 0.58f, 0.68f,
            0.16f, 0.21f, 0.30f,
            0.08f, 0.09f, 0.12f,
            -0.04f, -0.04f, -0.05f,
            0.03f, 0.03f, 0.03f,
            0.02f, 0.02f, 0.02f,
            0.04f, 0.04f, 0.05f,
            -0.01f, -0.01f, -0.01f,
            0.03f, 0.03f, 0.03f
        )
        outdoorIndirectLight = IndirectLight.Builder()
            .irradiance(3, outdoorShBands)
            .reflections(outdoorReflTex)
            .intensity(1.42f)
            .build(engine)

        val labShBands = floatArrayOf(
            0.28f, 0.38f, 0.52f,
            0.10f, 0.18f, 0.28f,
            0.06f, 0.10f, 0.16f,
            -0.03f, -0.04f, -0.05f,
            0.04f, 0.05f, 0.06f,
            0.03f, 0.04f, 0.05f,
            0.04f, 0.05f, 0.07f,
            -0.02f, -0.02f, -0.03f,
            0.03f, 0.04f, 0.05f
        )
        labIndirectLight = IndirectLight.Builder()
            .irradiance(3, labShBands)
            .reflections(labReflTex)
            .intensity(1.22f)
            .build(engine)
        scene.indirectLight = labIndirectLight

        sunEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.SUN)
            .color(1.0f, 0.96f, 0.90f)
            .intensity(3.8f)
            .direction(-0.45f, -0.78f, -0.42f)
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = 1024
                    shadowCascades = 2
                    cascadeSplitPositions = floatArrayOf(0.24f)
                    shadowFar = 140f
                    constantBias = 0.004f
                    normalBias = 0.65f
                    stable = true
                }
            )
            .sunAngularRadius(2.0f)
            .build(engine, sunEntity)
        scene.addEntity(sunEntity)

        playerFillLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.70f, 0.88f, 1.0f)
            .intensity(250f)
            .falloff(32f)
            .position(WorldSimulation.LAB_CENTER_X + 1.2f, 6.2f, WorldSimulation.LAB_CENTER_Z + 4.2f)
            .castShadows(false)
            .build(engine, playerFillLightEntity)
        scene.addEntity(playerFillLightEntity)

        playerHeadlampEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.SPOT)
            .color(0.86f, 0.96f, 1.0f)
            .intensity(0f)
            .falloff(48f)
            .spotLightCone(0.28f, 0.62f)
            .position(0f, -500f, 0f)
            .direction(0f, -0.15f, 1f)
            .castShadows(false)
            .build(engine, playerHeadlampEntity)
        scene.addEntity(playerHeadlampEntity)

        for (i in botHeadlampEntities.indices) {
            val e = EntityManager.get().create()
            val isCyan = (i % 2 == 0)
            LightManager.Builder(LightManager.Type.SPOT)
                .color(if (isCyan) 0.36f else 1.0f, if (isCyan) 0.90f else 0.72f, if (isCyan) 1.0f else 0.38f)
                .intensity(0f)
                .falloff(42f)
                .spotLightCone(0.24f, 0.56f)
                .position(0f, -500f, 0f)
                .direction(0f, -0.82f, 0.56f)
                .castShadows(false)
                .build(engine, e)
            scene.addEntity(e)
            botHeadlampEntities[i] = e
        }

        accentLightAEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.12f, 0.84f, 1.0f)
            .intensity(380f)
            .falloff(32f)
            .position(WorldSimulation.LAB_CENTER_X - 9.5f, 5.8f, WorldSimulation.LAB_CENTER_Z - 2.0f)
            .castShadows(false)
            .build(engine, accentLightAEntity)
        scene.addEntity(accentLightAEntity)

        accentLightBEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.56f, 0.14f)
            .intensity(380f)
            .falloff(32f)
            .position(WorldSimulation.LAB_CENTER_X + 9.5f, 5.8f, WorldSimulation.LAB_CENTER_Z - 4.5f)
            .castShadows(false)
            .build(engine, accentLightBEntity)
        scene.addEntity(accentLightBEntity)

        muzzleFlashLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.72f, 0.28f)
            .intensity(0f)
            .falloff(14f)
            .position(0f, -500f, 0f)
            .castShadows(false)
            .build(engine, muzzleFlashLightEntity)
        scene.addEntity(muzzleFlashLightEntity)

        explosionLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.52f, 0.14f)
            .intensity(0f)
            .falloff(30f)
            .position(0f, -500f, 0f)
            .castShadows(false)
            .build(engine, explosionLightEntity)
        scene.addEntity(explosionLightEntity)

        thrusterLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.22f, 0.85f, 1.0f)
            .intensity(0f)
            .falloff(9.5f)
            .position(0f, -500f, 0f)
            .castShadows(false)
            .build(engine, thrusterLightEntity)
        scene.addEntity(thrusterLightEntity)

        worldScene = FilamentWorldScene(context, engine, scene, simulation)

        applyQuality(GraphicsQuality.BALANCED)
        setupSurfaceCallbacks()

        isFocusable = true
        isFocusableInTouchMode = true
    }

    private fun createCpuPrefilteredCubemap(isLab: Boolean): Texture {
        val baseSize = 32
        val levels = 6 // 32, 16, 8, 4, 2, 1
        val tex = Texture.Builder()
            .width(baseSize)
            .height(baseSize)
            .levels(levels)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.RGBA8)
            .build(engine)

        val ambR = if (isLab) 0.56f else 0.46f
        val ambG = if (isLab) 0.68f else 0.56f
        val ambB = if (isLab) 0.82f else 0.68f

        for (lvl in 0 until levels) {
            val dim = (baseSize shr lvl).coerceAtLeast(1)
            val faceBytes = dim * dim * 4
            val buf = ByteBuffer.allocateDirect(faceBytes * 6).order(ByteOrder.nativeOrder())
            val faceOffsets = IntArray(6) { it * faceBytes }
            val roughBlur = (lvl / (levels - 1).toFloat()).coerceIn(0f, 1f)

            for (face in 0 until 6) {
                for (py in 0 until dim) {
                    val v = ((py + 0.5f) / dim.toFloat()) * 2f - 1f
                    for (px in 0 until dim) {
                        val u = ((px + 0.5f) / dim.toFloat()) * 2f - 1f
                        var dx: Float; var dy: Float; var dz: Float
                        when (face) {
                            0 -> { dx = 1f; dy = -v; dz = -u }
                            1 -> { dx = -1f; dy = -v; dz = u }
                            2 -> { dx = u; dy = 1f; dz = v }
                            3 -> { dx = u; dy = -1f; dz = -v }
                            4 -> { dx = u; dy = -v; dz = 1f }
                            else -> { dx = -u; dy = -v; dz = -1f }
                        }
                        val invLen = 1f / sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
                        dx *= invLen; dy *= invLen; dz *= invLen

                        val rawR: Float; val rawG: Float; val rawB: Float
                        if (isLab) {
                            val up = max(0f, dy)
                            val down = max(0f, -dy)
                            rawR = 0.14f + up * 0.18f + down * 0.08f
                            rawG = 0.24f + up * 0.26f + down * 0.12f
                            rawB = 0.36f + up * 0.36f + down * 0.18f
                        } else {
                            val up = max(0f, dy)
                            val sunDot = max(0f, dx * 0.45f + dy * 0.78f + dz * 0.42f)
                            val sunGlow = sunDot.pow(24f) * 0.80f + sunDot.pow(5f) * 0.30f
                            val skyR = 0.30f + (1f - up) * 0.30f + sunGlow
                            val skyG = 0.46f + (1f - up) * 0.24f + sunGlow * 0.94f
                            val skyB = 0.72f + (1f - up) * 0.12f + sunGlow * 0.82f
                            val skyMask = (dy * 4f + 0.5f).coerceIn(0f, 1f)
                            rawR = 0.28f * (1f - skyMask) + skyR * skyMask
                            rawG = 0.26f * (1f - skyMask) + skyG * skyMask
                            rawB = 0.22f * (1f - skyMask) + skyB * skyMask
                        }

                        val r = (rawR * (1f - roughBlur) + ambR * roughBlur).coerceIn(0f, 1f)
                        val g = (rawG * (1f - roughBlur) + ambG * roughBlur).coerceIn(0f, 1f)
                        val b = (rawB * (1f - roughBlur) + ambB * roughBlur).coerceIn(0f, 1f)

                        buf.put((r * 255f).toInt().toByte())
                        buf.put((g * 255f).toInt().toByte())
                        buf.put((b * 255f).toInt().toByte())
                        buf.put(255.toByte())
                    }
                }
            }
            buf.flip()
            val pbd = Texture.PixelBufferDescriptor(buf, Texture.Format.RGBA, Texture.Type.UBYTE)
            tex.setImage(engine, lvl, pbd, faceOffsets)
        }
        return tex
    }

    private fun setupSurfaceCallbacks() {
        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface)
                display?.let { displayHelper.attach(renderer, it) }
            }

            override fun onDetachedFromSurface() {
                displayHelper.detach()
                swapChain?.let {
                    engine.destroySwapChain(it)
                    engine.flushAndWait()
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                if (width <= 0 || height <= 0) return
                filamentView.viewport = Viewport(0, 0, width, height)
                val aspect = width.toDouble() / height.toDouble()
                val nearP = if (simulation.isLobbyPreview) 0.35 else 0.55
                val farP = if (simulation.isLobbyPreview) 180.0 else 260.0
                camera.setProjection(currentFov, aspect, nearP, farP, Camera.Fov.VERTICAL)
            }
        }
        uiHelper.attachTo(this)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            nativeViewWidth = w
            nativeViewHeight = h
            updateDesiredRenderSize(currentQuality ?: GraphicsQuality.BALANCED)
        }
    }

    private fun updateDesiredRenderSize(quality: GraphicsQuality) {
        if (nativeViewWidth <= 0 || nativeViewHeight <= 0) return
        val maxH = when (quality) {
            GraphicsQuality.PERFORMANCE -> 600
            GraphicsQuality.BALANCED -> 760
            GraphicsQuality.HIGH -> 1080
        }
        if (nativeViewHeight > maxH) {
            val scaledW = ((nativeViewWidth.toLong() * maxH) / nativeViewHeight).toInt().coerceAtLeast(16)
            uiHelper.setDesiredSize(scaledW, maxH)
        } else {
            uiHelper.setDesiredSize(nativeViewWidth, nativeViewHeight)
        }
    }

    fun applyQuality(quality: GraphicsQuality) {
        if (currentQuality == quality) return
        currentQuality = quality
        updateDesiredRenderSize(quality)
        filamentView.dynamicResolutionOptions = filamentView.dynamicResolutionOptions.apply {
            enabled = false
        }
        filamentView.setShadowingEnabled(quality != GraphicsQuality.PERFORMANCE)
        filamentView.antiAliasing = if (quality == GraphicsQuality.PERFORMANCE) View.AntiAliasing.NONE else View.AntiAliasing.FXAA
        filamentView.dithering = View.Dithering.NONE
    }

    fun onResumeView() {
        if (!isResumed) {
            isResumed = true
            lastFrameNs = System.nanoTime()
            choreographer.postFrameCallback(this)
        }
    }

    fun onPauseView() {
        if (isResumed) {
            isResumed = false
            choreographer.removeFrameCallback(this)
        }
    }

    fun destroyView() {
        onPauseView()
        uiHelper.detach()
        worldScene.destroy()
        for (ent in botHeadlampEntities) {
            engine.destroyEntity(ent)
            EntityManager.get().destroy(ent)
        }
        for (ent in intArrayOf(
            thrusterLightEntity,
            explosionLightEntity,
            muzzleFlashLightEntity,
            accentLightBEntity,
            accentLightAEntity,
            playerHeadlampEntity,
            playerFillLightEntity,
            sunEntity,
            cameraEntity
        )) {
            engine.destroyEntity(ent)
            EntityManager.get().destroy(ent)
        }
        engine.destroySkybox(skybox)
        engine.destroyColorGrading(colorGrading)
        engine.destroyIndirectLight(outdoorIndirectLight)
        engine.destroyIndirectLight(labIndirectLight)
        engine.destroyTexture(outdoorReflTex)
        engine.destroyTexture(labReflTex)
        engine.destroyView(filamentView)
        engine.destroyScene(scene)
        engine.destroyRenderer(renderer)
        engine.destroy()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!isResumed) return
        choreographer.postFrameCallback(this)

        val dt = if (lastFrameNs == 0L) 0.016f else ((frameTimeNanos - lastFrameNs) / 1_000_000_000.0f).coerceIn(0.001f, 0.05f)
        lastFrameNs = frameTimeNanos

        frameCounter++
        fpsAccumSec += dt
        if (fpsAccumSec >= 0.5f) {
            currentFps = (frameCounter / fpsAccumSec).toInt().coerceIn(1, 120)
            frameCounter = 0
            fpsAccumSec = 0f
        }

        if (!worldScene.isArenaLoaded) {
            if (simulation.isLobbyPreview) {
                worldScene.stepArenaLoad()
            } else {
                worldScene.ensureArenaLoaded()
            }
        }

        simulation.step(dt)
        worldScene.syncFrame(dt)
        syncAtmosphereAndCamera(dt)

        val sc = swapChain
        val vp = filamentView.viewport
        if (sc != null && vp.width > 0 && vp.height > 0 && renderer.beginFrame(sc, frameTimeNanos)) {
            renderer.render(filamentView)
            renderer.endFrame()
        }

        hudAccumSec += dt
        val hudInterval = if (simulation.deployTransitionPhase != com.example.game.model.DeployTransitionPhase.IDLE) 0.016f else 0.05f
        if (hudAccumSec >= hudInterval) {
            hudAccumSec = 0f
            onHudSnapshot(simulation.buildHudSnapshot(currentFps))
        }
    }

    private fun syncAtmosphereAndCamera(dt: Float) {
        val atm = simulation.atmosphere
        val isLobby = simulation.isLobbyPreview

        if (activeLobbyLighting != isLobby) {
            activeLobbyLighting = isLobby
            scene.indirectLight = if (isLobby) labIndirectLight else outdoorIndirectLight
            lastIblIntensity = -1f
        }

        val vpForFov = filamentView.viewport
        val viewAspect = if (vpForFov.width > 0 && vpForFov.height > 0) {
            (vpForFov.width.toDouble() / vpForFov.height.toDouble()).coerceAtLeast(0.45)
        } else {
            16.0 / 9.0
        }
        // Preserve horizontal lobby framing (~86 deg hFov) across portrait, compact landscape, tablets & ultrawides
        val targetFov = if (isLobby) {
            val halfHFovRad = Math.toRadians(43.0)
            val vFovRad = 2.0 * kotlin.math.atan(kotlin.math.tan(halfHFovRad) / viewAspect)
            Math.toDegrees(vFovRad).coerceIn(50.0, 86.0)
        } else if (simulation.input.aiming) {
            44.0
        } else {
            62.0
        }
        val projChanged = lastIsLobbyProj != isLobby || abs(targetFov - currentFov) > 0.25
        if (abs(targetFov - currentFov) > 0.25) {
            currentFov += (targetFov - currentFov) * (dt * 12.0).coerceAtMost(1.0)
        }
        if (projChanged) {
            lastIsLobbyProj = isLobby
            if (vpForFov.width > 0 && vpForFov.height > 0) {
                val nearP = if (isLobby) 0.35 else 0.55
                val farP = if (isLobby) 180.0 else 260.0
                camera.setProjection(currentFov, viewAspect, nearP, farP, Camera.Fov.VERTICAL)
            }
        }
        val vpForSim = filamentView.viewport
        if (vpForSim.width > 0 && vpForSim.height > 0) {
            simulation.viewFovDeg = currentFov.toFloat()
            simulation.viewAspect = (vpForSim.width.toFloat() / vpForSim.height.toFloat()).coerceAtLeast(0.5f)
        }

        camera.lookAt(
            simulation.camX.toDouble(), simulation.camY.toDouble(), simulation.camZ.toDouble(),
            simulation.camLookX.toDouble(), simulation.camLookY.toDouble(), simulation.camLookZ.toDouble(),
            0.0, 1.0, 0.0
        )

        val lm = engine.lightManager
        val li = lm.getInstance(sunEntity)
        if (li != 0) {
            if (isLobby) {
                lm.setDirection(li, 0.18f, -0.92f, -0.32f)
                lm.setColor(li, 0.72f, 0.86f, 1.0f)
                lm.setIntensity(li, 0.92f)
            } else {
                lm.setDirection(li, -atm.sunX, -atm.sunY, -atm.sunZ)
                lm.setColor(li, atm.sunR.coerceIn(0.18f, 1f), atm.sunG.coerceIn(0.22f, 1f), atm.sunB.coerceIn(0.32f, 1f))
                lm.setIntensity(li, 0.22f + (1f - atm.nightFactor) * 3.15f)
            }
        }

        // Fixed Hangar Bay lighting ONLY in Lobby (electric cyan Armory, forge amber Garage, crisp ice-blue Hero key)
        val pLight = lm.getInstance(playerFillLightEntity)
        if (pLight != 0) {
            if (isLobby) {
                lm.setPosition(pLight, WorldSimulation.LAB_CENTER_X + 1.2f, 6.2f, WorldSimulation.LAB_CENTER_Z + 4.2f)
                lm.setIntensity(pLight, 260f)
            } else {
                lm.setIntensity(pLight, 0f)
            }
        }

        val aLight = lm.getInstance(accentLightAEntity)
        val bLight = lm.getInstance(accentLightBEntity)
        if (isLobby) {
            if (aLight != 0) {
                lm.setPosition(aLight, WorldSimulation.LAB_CENTER_X - 9.5f, 5.8f, WorldSimulation.LAB_CENTER_Z - 2.0f)
                lm.setIntensity(aLight, 380f)
            }
            if (bLight != 0) {
                lm.setPosition(bLight, WorldSimulation.LAB_CENTER_X + 9.5f, 5.8f, WorldSimulation.LAB_CENTER_Z - 4.5f)
                lm.setIntensity(bLight, 380f)
            }
        } else {
            if (aLight != 0) lm.setIntensity(aLight, 0f)
            if (bLight != 0) lm.setIntensity(bLight, 0f)
        }

        // Night Tactical Headlamps: directional Spotlight on player + 4 nearest active mechs/bots at Night/Dusk
        val nightWeight = atm.nightFactor
        val hLight = lm.getInstance(playerHeadlampEntity)
        if (hLight != 0) {
            if (!isLobby && nightWeight > 0.18f && simulation.matchManager.playerAlive) {
                val yawRad = Math.toRadians(simulation.playerYawDeg.toDouble()).toFloat()
                val fx = sin(yawRad); val fz = cos(yawRad)
                val ldx = simulation.camLookX - simulation.camX
                val ldy = simulation.camLookY - simulation.camY
                val ldz = simulation.camLookZ - simulation.camZ
                val lLen = sqrt(ldx * ldx + ldy * ldy + ldz * ldz).coerceAtLeast(1e-4f)
                lm.setPosition(hLight, simulation.playerX + fx * 0.45f, simulation.playerY + 1.66f - simulation.crouchBlend * 0.34f, simulation.playerZ + fz * 0.45f)
                lm.setDirection(hLight, ldx / lLen, (ldy / lLen).coerceIn(-0.65f, 0.85f), ldz / lLen)
                lm.setIntensity(hLight, 1450f * nightWeight)
            } else {
                lm.setIntensity(hLight, 0f)
            }
        }

        // Smooth moving searchlights on active patrol drones scanning random ground spots at night
        val activeSec = simulation.matchManager.sector
        var usedDroneLights = 0
        if (!isLobby && nightWeight > 0.22f) {
            val tNow = simulation.worldTimeSec
            for (dIdx in 0 until (simulation.drones.size - 1).coerceAtLeast(0)) {
                if (usedDroneLights >= botHeadlampEntities.size) break
                val d = simulation.drones[dIdx]
                if (!d.alive) continue
                val dx = d.centerX + cos(d.angle) * d.radius
                val dz = d.centerZ + sin(d.angle) * d.radius
                if (TerrainSampler.classifySector(dx, dz) != activeSec) continue
                val bl = lm.getInstance(botHeadlampEntities[usedDroneLights])
                if (bl != 0) {
                    val dy = d.altitude + sin(tNow * 2.4f + d.angle) * 0.9f
                    val sweepYaw = d.angle + sin(tNow * 0.72f + dIdx * 1.9f) * 1.15f
                    val sdx = cos(sweepYaw) * 0.56f
                    val sdz = sin(sweepYaw) * 0.56f
                    val sdy = -0.83f
                    lm.setPosition(bl, dx, dy - 0.55f, dz)
                    lm.setDirection(bl, sdx, sdy, sdz)
                    lm.setIntensity(bl, 920f * nightWeight)
                }
                usedDroneLights++
            }
        }
        for (i in usedDroneLights until botHeadlampEntities.size) {
            val bl = lm.getInstance(botHeadlampEntities[i])
            if (bl != 0) lm.setIntensity(bl, 0f)
        }

        val mLight = lm.getInstance(muzzleFlashLightEntity)
        if (mLight != 0) {
            if (!isLobby && simulation.recoilAmount > 0.12f) {
                lm.setPosition(mLight, simulation.muzzleWorldX, simulation.muzzleWorldY, simulation.muzzleWorldZ)
                lm.setIntensity(mLight, simulation.recoilAmount * 185f)
            } else {
                lm.setIntensity(mLight, 0f)
            }
        }

        val eLight = lm.getInstance(explosionLightEntity)
        if (eLight != 0) {
            val expA = simulation.explosionFlashAlpha
            if (!isLobby && expA > 0.02f) {
                lm.setPosition(eLight, simulation.explosionFlashX, simulation.explosionFlashY + 1.2f, simulation.explosionFlashZ)
                lm.setIntensity(eLight, expA * 850f)
            } else {
                lm.setIntensity(eLight, 0f)
            }
        }

        val tLight = lm.getInstance(thrusterLightEntity)
        if (tLight != 0) {
            val burst = simulation.jetpackBurstTimer
            if (!isLobby && burst > 0.01f && simulation.matchManager.playerAlive) {
                val yr = Math.toRadians(simulation.playerYawDeg.toDouble()).toFloat()
                val fx = sin(yr); val fz = cos(yr)
                val frac = (burst / 0.24f).coerceIn(0f, 1f)
                lm.setPosition(
                    tLight,
                    simulation.playerX - fx * 0.34f,
                    simulation.playerY + 0.85f - simulation.crouchBlend * 0.30f,
                    simulation.playerZ - fz * 0.34f
                )
                lm.setIntensity(tLight, frac * 240f)
            } else {
                lm.setIntensity(tLight, 0f)
            }
        }

        val skyR = if (isLobby) 0.06f else atm.horizonR
        val skyG = if (isLobby) 0.10f else atm.horizonG
        val skyB = if (isLobby) 0.16f else atm.horizonB
        if (abs(skyR - lastSkyR) > 0.004f || abs(skyG - lastSkyG) > 0.004f || abs(skyB - lastSkyB) > 0.004f) {
            lastSkyR = skyR; lastSkyG = skyG; lastSkyB = skyB
            skybox.setColor(skyR, skyG, skyB, 1.0f)
        }

        val activeIbl = if (isLobby) labIndirectLight else outdoorIndirectLight
        val targetIbl = if (isLobby) 1.22f else (0.14f + (1f - atm.nightFactor) * 1.46f)
        if (abs(targetIbl - lastIblIntensity) > 0.02f) {
            lastIblIntensity = targetIbl
            activeIbl.intensity = targetIbl
        }

        val fogEnabled = !isLobby
        val fogDensity = atm.fogDensity * 3.4f
        if (lastFogEnabled != fogEnabled ||
            abs(atm.fogR - lastFogR) > 0.004f ||
            abs(atm.fogG - lastFogG) > 0.004f ||
            abs(atm.fogB - lastFogB) > 0.004f ||
            abs(fogDensity - lastFogDensity) > 0.0002f
        ) {
            lastFogEnabled = fogEnabled
            lastFogR = atm.fogR; lastFogG = atm.fogG; lastFogB = atm.fogB
            lastFogDensity = fogDensity
            filamentView.fogOptions = filamentView.fogOptions.apply {
                enabled = fogEnabled
                color = floatArrayOf(atm.fogR, atm.fogG, atm.fogB)
                distance = 64f
                density = fogDensity
                height = 0f
                heightFalloff = 0.006f
                skyColor = null
                inScatteringStart = 0f
                inScatteringSize = -1f
                fogColorFromIbl = false
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_W -> { keyW = true; syncKeyboardMove(); return true }
            KeyEvent.KEYCODE_S -> { keyS = true; syncKeyboardMove(); return true }
            KeyEvent.KEYCODE_A -> { keyA = true; syncKeyboardMove(); return true }
            KeyEvent.KEYCODE_D -> { keyD = true; syncKeyboardMove(); return true }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> { simulation.input.sprint = true; return true }
            KeyEvent.KEYCODE_C -> { simulation.input.crouching = !simulation.input.crouching; return true }
            KeyEvent.KEYCODE_G -> { simulation.input.grenadeRequested = true; return true }
            KeyEvent.KEYCODE_SPACE -> {
                simulation.input.jumpHeld = true
                if (event?.repeatCount == 0) simulation.input.jumpPressed = true
                return true
            }
            KeyEvent.KEYCODE_R -> { simulation.input.reloadRequested = true; return true }
            KeyEvent.KEYCODE_1 -> { simulation.input.requestedWeapon = WeaponType.PULSE_CARBINE; return true }
            KeyEvent.KEYCODE_2 -> { simulation.input.requestedWeapon = WeaponType.PLASMA_SCATTER; return true }
            KeyEvent.KEYCODE_3 -> { simulation.input.requestedWeapon = WeaponType.RAIL_LANCE; return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_W -> { keyW = false; syncKeyboardMove(); return true }
            KeyEvent.KEYCODE_S -> { keyS = false; syncKeyboardMove(); return true }
            KeyEvent.KEYCODE_A -> { keyA = false; syncKeyboardMove(); return true }
            KeyEvent.KEYCODE_D -> { keyD = false; syncKeyboardMove(); return true }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> { simulation.input.sprint = false; return true }
            KeyEvent.KEYCODE_SPACE -> {
                simulation.input.jumpHeld = false
                simulation.input.jumpPressed = false
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun syncKeyboardMove() {
        simulation.input.moveX = (if (keyD) 1f else 0f) - (if (keyA) 1f else 0f)
        simulation.input.moveY = (if (keyW) 1f else 0f) - (if (keyS) 1f else 0f)
    }
}
