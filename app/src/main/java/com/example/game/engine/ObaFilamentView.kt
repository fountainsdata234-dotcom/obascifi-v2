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
import com.google.android.filament.utils.IBLPrefilterContext
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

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
    private var accentLightAEntity: Int
    private var accentLightBEntity: Int
    private var muzzleFlashLightEntity: Int
    private var explosionLightEntity: Int
    private var skybox: Skybox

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
        filamentView.camera = camera
        filamentView.scene = scene

        // ACES Filmic Tone Mapping + HDR Bloom for glowing weapon bolts, fireballs & holographic trim
        val colorGrading = ColorGrading.Builder()
            .toneMapping(ColorGrading.ToneMapping.ACES)
            .build(engine)
        filamentView.colorGrading = colorGrading
        filamentView.bloomOptions = filamentView.bloomOptions.apply {
            enabled = true
            strength = 0.22f
            threshold = true
            highlight = 110f
        }

        skybox = Skybox.Builder().color(0.32f, 0.46f, 0.68f, 1.0f).build(engine)
        scene.skybox = skybox

        // Build real HDR specular reflection cubemaps so metallic armor, guns, vehicles & floors reflect crisply
        val prefilterCtx = IBLPrefilterContext(engine)
        val eqToCube = IBLPrefilterContext.EquirectangularToCubemap(prefilterCtx)
        val specFilter = IBLPrefilterContext.SpecularFilter(prefilterCtx)

        val outEq = createProceduralEquirectTexture(isLab = false)
        val outCube = eqToCube.run(outEq)
        outdoorReflTex = specFilter.run(outCube)
        engine.destroyTexture(outEq)
        engine.destroyTexture(outCube)

        val labEq = createProceduralEquirectTexture(isLab = true)
        val labCube = eqToCube.run(labEq)
        labReflTex = specFilter.run(labCube)
        engine.destroyTexture(labEq)
        engine.destroyTexture(labCube)

        specFilter.destroy()
        eqToCube.destroy()
        prefilterCtx.destroy()

        val outdoorShBands = floatArrayOf(
            0.78f, 0.84f, 0.94f,
            0.22f, 0.28f, 0.38f,
            0.10f, 0.11f, 0.13f,
            -0.05f, -0.05f, -0.06f,
            0.03f, 0.03f, 0.03f,
            0.02f, 0.02f, 0.02f,
            0.05f, 0.05f, 0.06f,
            -0.01f, -0.01f, -0.01f,
            0.03f, 0.03f, 0.03f
        )
        outdoorIndirectLight = IndirectLight.Builder()
            .irradiance(3, outdoorShBands)
            .reflections(outdoorReflTex)
            .intensity(72000f)
            .build(engine)

        val labShBands = floatArrayOf(
            0.88f, 0.94f, 1.02f,
            0.26f, 0.34f, 0.44f,
            0.12f, 0.14f, 0.18f,
            -0.04f, -0.04f, -0.05f,
            0.04f, 0.04f, 0.05f,
            0.03f, 0.03f, 0.04f,
            0.05f, 0.06f, 0.07f,
            -0.02f, -0.02f, -0.02f,
            0.03f, 0.03f, 0.04f
        )
        labIndirectLight = IndirectLight.Builder()
            .irradiance(3, labShBands)
            .reflections(labReflTex)
            .intensity(96000f)
            .build(engine)
        scene.indirectLight = labIndirectLight

        sunEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.SUN)
            .color(1.0f, 0.96f, 0.90f)
            .intensity(125000f)
            .direction(-0.45f, -0.78f, -0.42f)
            .castShadows(true)
            .sunAngularRadius(2.0f)
            .build(engine, sunEntity)
        scene.addEntity(sunEntity)

        playerFillLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.92f, 0.97f, 1.0f)
            .intensity(14_000_000f)
            .falloff(54f)
            .position(0f, 6f, 0f)
            .castShadows(false)
            .build(engine, playerFillLightEntity)
        scene.addEntity(playerFillLightEntity)

        accentLightAEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.62f, 0.94f, 1.0f)
            .intensity(12_000_000f)
            .falloff(48f)
            .position(WorldSimulation.LAB_CENTER_X - 9f, 7f, -2f)
            .castShadows(false)
            .build(engine, accentLightAEntity)
        scene.addEntity(accentLightAEntity)

        accentLightBEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.88f, 0.68f)
            .intensity(12_000_000f)
            .falloff(48f)
            .position(WorldSimulation.LAB_CENTER_X + 9f, 7f, -6f)
            .castShadows(false)
            .build(engine, accentLightBEntity)
        scene.addEntity(accentLightBEntity)

        muzzleFlashLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.78f, 0.38f)
            .intensity(0f)
            .falloff(16f)
            .position(0f, -500f, 0f)
            .castShadows(false)
            .build(engine, muzzleFlashLightEntity)
        scene.addEntity(muzzleFlashLightEntity)

        explosionLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.56f, 0.16f)
            .intensity(0f)
            .falloff(34f)
            .position(0f, -500f, 0f)
            .castShadows(false)
            .build(engine, explosionLightEntity)
        scene.addEntity(explosionLightEntity)

        worldScene = FilamentWorldScene(context, engine, scene, simulation)

        applyQuality(GraphicsQuality.BALANCED)
        setupSurfaceCallbacks()

        isFocusable = true
        isFocusableInTouchMode = true
    }

    private fun createProceduralEquirectTexture(isLab: Boolean): Texture {
        val w = 64
        val h = 32
        val tex = Texture.Builder()
            .width(w)
            .height(h)
            .levels(1)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.RGBA16F)
            .build(engine)

        val buf = ByteBuffer.allocateDirect(w * h * 4 * 2).order(ByteOrder.nativeOrder())
        val sb = buf.asShortBuffer()
        for (y in 0 until h) {
            val v = (y + 0.5f) / h.toFloat()
            val theta = v * PI.toFloat() // 0 = zenith, PI = nadir
            val dirY = cos(theta)
            val horiz = sin(theta)
            for (x in 0 until w) {
                val u = (x + 0.5f) / w.toFloat()
                val phi = u * 2f * PI.toFloat()
                val dirX = horiz * cos(phi)
                val dirZ = horiz * sin(phi)

                val r: Float
                val g: Float
                val b: Float
                if (isLab) {
                    // Hangar ceiling studio light panels + titanium walls + reflective deck bounce
                    val up = max(0f, dirY)
                    val down = max(0f, -dirY)
                    val lightStrip = if (up > 0.35f && abs(sin(dirX * 7f)) > 0.72f) 1.0f else 0f
                    r = 0.48f + up * 0.45f + lightStrip * 3.8f + down * 0.18f
                    g = 0.58f + up * 0.55f + lightStrip * 4.4f + down * 0.22f
                    b = 0.72f + up * 0.75f + lightStrip * 5.0f + down * 0.28f
                } else {
                    val up = max(0f, dirY)
                    val down = max(0f, -dirY)
                    // Bright sky gradient + sunlit horizon + specular sun disc
                    val sunDot = max(0f, dirX * 0.45f + dirY * 0.78f + dirZ * 0.42f)
                    val sunDisc = sunDot.pow(36f) * 14f + sunDot.pow(6f) * 1.4f
                    val skyR = 0.32f + (1f - up) * 0.36f + sunDisc * 1.0f
                    val skyG = 0.50f + (1f - up) * 0.28f + sunDisc * 0.94f
                    val skyB = 0.78f + (1f - up) * 0.12f + sunDisc * 0.82f
                    val groundR = 0.34f; val groundG = 0.31f; val groundB = 0.28f
                    val skyMask = (dirY * 4f + 0.5f).coerceIn(0f, 1f)
                    r = groundR * (1f - skyMask) + skyR * skyMask + down * 0.05f
                    g = groundG * (1f - skyMask) + skyG * skyMask + down * 0.05f
                    b = groundB * (1f - skyMask) + skyB * skyMask + down * 0.05f
                }
                sb.put(floatToHalfBits(r))
                sb.put(floatToHalfBits(g))
                sb.put(floatToHalfBits(b))
                sb.put(floatToHalfBits(1f))
            }
        }
        buf.rewind()
        val pbd = Texture.PixelBufferDescriptor(buf, Texture.Format.RGBA, Texture.Type.HALF)
        tex.setImage(engine, 0, pbd)
        return tex
    }

    private fun floatToHalfBits(value: Float): Short {
        val fbits = java.lang.Float.floatToIntBits(value)
        val sign = (fbits ushr 16) and 0x8000
        var valBits = (fbits and 0x7fffffff) + 0x1000
        if (valBits >= 0x47800000) {
            return if ((fbits and 0x7fffffff) >= 0x47800000) {
                if (valBits < 0x7f800000) (sign or 0x7c00).toShort()
                else (sign or 0x7c00 or ((fbits and 0x007fffff) ushr 13)).toShort()
            } else {
                (sign or 0x7bff).toShort()
            }
        }
        if (valBits >= 0x38800000) {
            return (sign or ((valBits - 0x38000000) ushr 13)).toShort()
        }
        if (valBits < 0x33000000) {
            return sign.toShort()
        }
        valBits = (fbits and 0x7fffffff) ushr 23
        return (sign or (((fbits and 0x007fffff) or 0x00800000) + (0x800000 ushr (valBits - 102)) ushr (126 - valBits))).toShort()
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
                camera.setProjection(currentFov, aspect, 0.35, 520.0, Camera.Fov.VERTICAL)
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
            enabled = true
            minScale = when (quality) {
                GraphicsQuality.PERFORMANCE -> 0.65f
                GraphicsQuality.BALANCED -> 0.78f
                GraphicsQuality.HIGH -> 0.88f
            }
            maxScale = 1.0f
            sharpness = 0.85f
        }
        filamentView.setShadowingEnabled(quality == GraphicsQuality.HIGH)
        filamentView.antiAliasing = if (quality == GraphicsQuality.PERFORMANCE) View.AntiAliasing.NONE else View.AntiAliasing.FXAA
        filamentView.dithering = if (quality == GraphicsQuality.HIGH) View.Dithering.TEMPORAL else View.Dithering.NONE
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
        for (ent in intArrayOf(
            explosionLightEntity,
            muzzleFlashLightEntity,
            accentLightBEntity,
            accentLightAEntity,
            playerFillLightEntity,
            sunEntity,
            cameraEntity
        )) {
            engine.destroyEntity(ent)
            EntityManager.get().destroy(ent)
        }
        engine.destroySkybox(skybox)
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

        simulation.step(dt)
        worldScene.syncFrame(dt)
        syncAtmosphereAndCamera(dt)

        val sc = swapChain
        if (sc != null && renderer.beginFrame(sc, frameTimeNanos)) {
            renderer.render(filamentView)
            renderer.endFrame()
        }

        hudAccumSec += dt
        if (hudAccumSec >= 0.05f) {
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

        val targetFov = if (isLobby) 56.0 else if (simulation.input.aiming) 44.0 else 62.0
        if (abs(targetFov - currentFov) > 0.25) {
            currentFov += (targetFov - currentFov) * (dt * 12.0).coerceAtMost(1.0)
            val vp = filamentView.viewport
            if (vp.width > 0 && vp.height > 0) {
                camera.setProjection(currentFov, vp.width.toDouble() / vp.height.toDouble(), 0.35, 520.0, Camera.Fov.VERTICAL)
            }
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
                lm.setDirection(li, 0.15f, -0.94f, -0.28f)
                lm.setColor(li, 0.92f, 0.96f, 1.0f)
                lm.setIntensity(li, 48000f)
            } else {
                lm.setDirection(li, -atm.sunX, -atm.sunY, -atm.sunZ)
                lm.setColor(li, atm.sunR.coerceIn(0.42f, 1f), atm.sunG.coerceIn(0.42f, 1f), atm.sunB.coerceIn(0.48f, 1f))
                lm.setIntensity(li, 82000f + (1f - atm.nightFactor) * 68000f)
            }
        }

        val pLight = lm.getInstance(playerFillLightEntity)
        if (pLight != 0) {
            if (isLobby) {
                lm.setPosition(pLight, WorldSimulation.LAB_CENTER_X + 1.2f, 6.8f, WorldSimulation.LAB_CENTER_Z + 4.2f)
                lm.setIntensity(pLight, 16_000_000f)
            } else {
                lm.setPosition(pLight, simulation.playerX, simulation.playerY + 5.2f, simulation.playerZ)
                lm.setIntensity(pLight, 2_200_000f + atm.nightFactor * 4_200_000f)
            }
        }

        val aLight = lm.getInstance(accentLightAEntity)
        val bLight = lm.getInstance(accentLightBEntity)
        if (isLobby) {
            if (aLight != 0) {
                lm.setPosition(aLight, WorldSimulation.LAB_CENTER_X - 9.5f, 6.2f, WorldSimulation.LAB_CENTER_Z - 2.0f)
                lm.setIntensity(aLight, 13_500_000f)
            }
            if (bLight != 0) {
                lm.setPosition(bLight, WorldSimulation.LAB_CENTER_X + 9.0f, 6.4f, WorldSimulation.LAB_CENTER_Z - 6.5f)
                lm.setIntensity(bLight, 13_500_000f)
            }
        } else {
            val lamps = worldScene.streetLampLightPositions
            var best1: FloatArray? = null
            var best2: FloatArray? = null
            var d1 = Float.MAX_VALUE
            var d2 = Float.MAX_VALUE
            val px = simulation.playerX
            val pz = simulation.playerZ
            for (lp in lamps) {
                val dx = lp[0] - px; val dz = lp[2] - pz
                val dSq = dx * dx + dz * dz
                if (dSq < d1) {
                    d2 = d1; best2 = best1
                    d1 = dSq; best1 = lp
                } else if (dSq < d2) {
                    d2 = dSq; best2 = lp
                }
            }
            val lampInt = 1_800_000f + atm.nightFactor * 4_500_000f
            if (aLight != 0 && best1 != null) {
                lm.setPosition(aLight, best1[0], best1[1], best1[2])
                lm.setIntensity(aLight, lampInt)
            }
            if (bLight != 0 && best2 != null) {
                lm.setPosition(bLight, best2[0], best2[1], best2[2])
                lm.setIntensity(bLight, lampInt)
            }
        }

        val mLight = lm.getInstance(muzzleFlashLightEntity)
        if (mLight != 0) {
            if (!isLobby && simulation.recoilAmount > 0.12f) {
                lm.setPosition(mLight, simulation.muzzleWorldX, simulation.muzzleWorldY, simulation.muzzleWorldZ)
                lm.setIntensity(mLight, simulation.recoilAmount * 5_500_000f)
            } else {
                lm.setIntensity(mLight, 0f)
            }
        }

        val eLight = lm.getInstance(explosionLightEntity)
        if (eLight != 0) {
            val expA = simulation.explosionFlashAlpha
            if (!isLobby && expA > 0.02f) {
                lm.setPosition(eLight, simulation.explosionFlashX, simulation.explosionFlashY + 1.2f, simulation.explosionFlashZ)
                lm.setIntensity(eLight, expA * 24_000_000f)
            } else {
                lm.setIntensity(eLight, 0f)
            }
        }

        val skyR = if (isLobby) 0.16f else atm.horizonR
        val skyG = if (isLobby) 0.22f else atm.horizonG
        val skyB = if (isLobby) 0.31f else atm.horizonB
        if (abs(skyR - lastSkyR) > 0.004f || abs(skyG - lastSkyG) > 0.004f || abs(skyB - lastSkyB) > 0.004f) {
            lastSkyR = skyR; lastSkyG = skyG; lastSkyB = skyB
            skybox.setColor(skyR, skyG, skyB, 1.0f)
        }

        val activeIbl = if (isLobby) labIndirectLight else outdoorIndirectLight
        val targetIbl = if (isLobby) 96000f else (46000f + (1f - atm.nightFactor) * 34000f)
        if (abs(targetIbl - lastIblIntensity) > 120f) {
            lastIblIntensity = targetIbl
            activeIbl.intensity = targetIbl
        }

        val fogEnabled = !isLobby
        val fogDensity = atm.fogDensity * 3.8f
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
                distance = 125f
                density = fogDensity
                height = 0f
                heightFalloff = 0.004f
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
            KeyEvent.KEYCODE_SPACE -> { simulation.input.jumpPressed = true; return true }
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
            KeyEvent.KEYCODE_SPACE -> { simulation.input.jumpPressed = false; return true }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun syncKeyboardMove() {
        simulation.input.moveX = (if (keyD) 1f else 0f) - (if (keyA) 1f else 0f)
        simulation.input.moveY = (if (keyW) 1f else 0f) - (if (keyS) 1f else 0f)
    }
}
