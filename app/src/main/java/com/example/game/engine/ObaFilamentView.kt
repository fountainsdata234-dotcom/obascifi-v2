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
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.utils.Utils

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
    private var skybox: Skybox
    private var indirectLight: IndirectLight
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

        // ACES Filmic Tone Mapping for rich, crisp sci-fi readability in day, dusk, and night
        val colorGrading = ColorGrading.Builder()
            .toneMapping(ColorGrading.ToneMapping.ACES)
            .build(engine)
        filamentView.colorGrading = colorGrading

        skybox = Skybox.Builder().color(0.24f, 0.36f, 0.54f, 1.0f).build(engine)
        scene.skybox = skybox

        val shBands = floatArrayOf(
            0.55f, 0.62f, 0.72f,
            0.18f, 0.24f, 0.34f,
            0.08f, 0.09f, 0.11f,
            -0.05f, -0.05f, -0.06f,
            0.02f, 0.02f, 0.02f,
            0.02f, 0.02f, 0.02f,
            0.04f, 0.04f, 0.05f,
            -0.01f, -0.01f, -0.01f,
            0.02f, 0.02f, 0.02f
        )
        indirectLight = IndirectLight.Builder()
            .irradiance(3, shBands)
            .intensity(48000f)
            .build(engine)
        scene.indirectLight = indirectLight

        sunEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.SUN)
            .color(1.0f, 0.95f, 0.88f)
            .intensity(120000f)
            .direction(-0.45f, -0.78f, -0.42f)
            .castShadows(true)
            .sunAngularRadius(2.0f)
            .build(engine, sunEntity)
        scene.addEntity(sunEntity)

        playerFillLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.86f, 0.95f, 1.0f)
            .intensity(82000f)
            .falloff(45f)
            .position(0f, 5f, 0f)
            .castShadows(false)
            .build(engine, playerFillLightEntity)
        scene.addEntity(playerFillLightEntity)

        accentLightAEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.45f, 0.92f, 1.0f)
            .intensity(95000f)
            .falloff(32f)
            .position(WorldSimulation.LAB_CENTER_X - 8f, 6f, -3f)
            .castShadows(false)
            .build(engine, accentLightAEntity)
        scene.addEntity(accentLightAEntity)

        accentLightBEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.84f, 0.56f)
            .intensity(95000f)
            .falloff(32f)
            .position(WorldSimulation.LAB_CENTER_X + 8f, 6f, -5f)
            .castShadows(false)
            .build(engine, accentLightBEntity)
        scene.addEntity(accentLightBEntity)

        muzzleFlashLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.72f, 0.30f)
            .intensity(0f)
            .falloff(12f)
            .position(0f, -500f, 0f)
            .castShadows(false)
            .build(engine, muzzleFlashLightEntity)
        scene.addEntity(muzzleFlashLightEntity)

        worldScene = FilamentWorldScene(context, engine, scene, simulation)

        applyQuality(GraphicsQuality.BALANCED)
        setupSurfaceCallbacks()

        isFocusable = true
        isFocusableInTouchMode = true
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
        for (ent in intArrayOf(muzzleFlashLightEntity, accentLightBEntity, accentLightAEntity, playerFillLightEntity, sunEntity, cameraEntity)) {
            engine.destroyEntity(ent)
            EntityManager.get().destroy(ent)
        }
        engine.destroySkybox(skybox)
        engine.destroyIndirectLight(indirectLight)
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
        val targetFov = if (simulation.isLobbyPreview) 56.0 else if (simulation.input.aiming) 44.0 else 62.0
        if (kotlin.math.abs(targetFov - currentFov) > 0.25) {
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
            lm.setDirection(li, -atm.sunX, -atm.sunY, -atm.sunZ)
            lm.setColor(li, atm.sunR.coerceIn(0.30f, 1f), atm.sunG.coerceIn(0.30f, 1f), atm.sunB.coerceIn(0.35f, 1f))
            lm.setIntensity(li, 78000f + (1f - atm.nightFactor) * 62000f)
        }

        val pLight = lm.getInstance(playerFillLightEntity)
        if (pLight != 0) {
            if (simulation.isLobbyPreview) {
                lm.setPosition(pLight, WorldSimulation.LAB_CENTER_X, 6.5f, WorldSimulation.LAB_CENTER_Z + 2.5f)
                lm.setIntensity(pLight, 115000f)
            } else {
                lm.setPosition(pLight, simulation.playerX, simulation.playerY + 4.4f, simulation.playerZ)
                lm.setIntensity(pLight, 40000f + atm.nightFactor * 68000f)
            }
        }

        // Dynamic Hangar Bay Lighting in Lobby OR Nearest Street Lamps during Combat!
        val aLight = lm.getInstance(accentLightAEntity)
        val bLight = lm.getInstance(accentLightBEntity)
        if (simulation.isLobbyPreview) {
            if (aLight != 0) {
                lm.setPosition(aLight, WorldSimulation.LAB_CENTER_X - 9.5f, 5.5f, WorldSimulation.LAB_CENTER_Z - 2.5f)
                lm.setIntensity(aLight, 105000f)
            }
            if (bLight != 0) {
                lm.setPosition(bLight, WorldSimulation.LAB_CENTER_X + 9.5f, 5.5f, WorldSimulation.LAB_CENTER_Z - 6.5f)
                lm.setIntensity(bLight, 105000f)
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
            val lampInt = 32000f + atm.nightFactor * 55000f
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
            if (!simulation.isLobbyPreview && simulation.recoilAmount > 0.15f) {
                lm.setPosition(mLight, simulation.muzzleWorldX, simulation.muzzleWorldY, simulation.muzzleWorldZ)
                lm.setIntensity(mLight, simulation.recoilAmount * 65000f)
            } else {
                lm.setIntensity(mLight, 0f)
            }
        }

        val skyR = if (simulation.isLobbyPreview) 0.08f else atm.horizonR
        val skyG = if (simulation.isLobbyPreview) 0.11f else atm.horizonG
        val skyB = if (simulation.isLobbyPreview) 0.16f else atm.horizonB
        if (kotlin.math.abs(skyR - lastSkyR) > 0.004f || kotlin.math.abs(skyG - lastSkyG) > 0.004f || kotlin.math.abs(skyB - lastSkyB) > 0.004f) {
            lastSkyR = skyR; lastSkyG = skyG; lastSkyB = skyB
            skybox.setColor(skyR, skyG, skyB, 1.0f)
        }

        val targetIbl = if (simulation.isLobbyPreview) 62000f else (38000f + (1f - atm.nightFactor) * 28000f)
        if (kotlin.math.abs(targetIbl - lastIblIntensity) > 120f) {
            lastIblIntensity = targetIbl
            indirectLight.intensity = targetIbl
        }

        val fogEnabled = !simulation.isLobbyPreview
        val fogDensity = atm.fogDensity * 4.5f
        if (lastFogEnabled != fogEnabled ||
            kotlin.math.abs(atm.fogR - lastFogR) > 0.004f ||
            kotlin.math.abs(atm.fogG - lastFogG) > 0.004f ||
            kotlin.math.abs(atm.fogB - lastFogB) > 0.004f ||
            kotlin.math.abs(fogDensity - lastFogDensity) > 0.0002f
        ) {
            lastFogEnabled = fogEnabled
            lastFogR = atm.fogR; lastFogG = atm.fogG; lastFogB = atm.fogB
            lastFogDensity = fogDensity
            filamentView.fogOptions = filamentView.fogOptions.apply {
                enabled = fogEnabled
                color = floatArrayOf(atm.fogR, atm.fogG, atm.fogB)
                distance = 115f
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
