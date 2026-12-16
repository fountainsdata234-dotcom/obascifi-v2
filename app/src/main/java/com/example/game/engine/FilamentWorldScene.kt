package com.example.game.engine

import android.content.Context
import com.example.game.model.OperativeSkin
import com.example.game.model.TeamSide
import com.example.game.model.WeaponType
import com.example.game.model.WorldSector
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class FilamentWorldScene(
    context: Context,
    private val engine: Engine,
    private val scene: Scene,
    private val simulation: WorldSimulation
) {
    private val store = FilamentAssetStore(engine, context.assets)

    // Player characters (real rigged GLBs)
    private val cyberPlayer: AnimatedModelHandle
    private val soldierPlayer: AnimatedModelHandle
    private var activeSkin = OperativeSkin.SOLDIER

    // Real 3D equipped weapons in player's hand
    private lateinit var gunCarbineHand: Pair<LoadedModelTemplate, FilamentInstance>
    private lateinit var gunSmgHand: Pair<LoadedModelTemplate, FilamentInstance>
    private lateinit var gunRailHand: Pair<LoadedModelTemplate, FilamentInstance>

    // Bot instances mapped directly to simulation.bots[0..13]
    private val botHandles = arrayOfNulls<AnimatedModelHandle>(14)
    private val blueTeamMarkers = IntArray(14)
    private val redTeamMarkers = IntArray(14)

    // Living world & interactive props
    private val vehicleHandles = ArrayList<Pair<LoadedModelTemplate, FilamentInstance>>()
    private val droneHandles = ArrayList<AnimatedModelHandle>()
    private val aircraftHandles = ArrayList<Pair<LoadedModelTemplate, FilamentInstance>>()
    private val birdHandles = ArrayList<AnimatedModelHandle>()
    private val pickupHandles = ArrayList<Pair<LoadedModelTemplate, FilamentInstance>>()
    private val objectiveBeaconHandles = ArrayList<Pair<LoadedModelTemplate, FilamentInstance>>()

    // Street lamp emitter globe coordinates for dynamic pooled Filament lights
    val streetLampLightPositions = ArrayList<FloatArray>()

    // Projectile, Grenade & FX pools + state tracking to skip redundant per-frame JNI matrix writes
    private val projectileEntities = IntArray(72)
    private val grenadeEntities = IntArray(12)
    private val particleEntities = IntArray(96)
    private val smokeParticleEntities = IntArray(96)
    private val prevProjActive = BooleanArray(72)
    private val prevGrenActive = BooleanArray(12)
    private val prevPartActive = BooleanArray(96)
    private val prevSmokeActive = BooleanArray(96)
    private val projMatKind = IntArray(72) { -1 }
    private val partMatKind = IntArray(96) { -1 }
    private val prevBotVisible = BooleanArray(14) { true }
    private val botInitialized = BooleanArray(14)
    private var wasLobbyMode: Boolean? = null

    private lateinit var boltMatCarbine: MaterialInstance
    private lateinit var boltMatScatter: MaterialInstance
    private lateinit var boltMatRail: MaterialInstance
    private lateinit var boltMatEnemy: MaterialInstance
    private lateinit var fxMatFireCore: MaterialInstance
    private lateinit var fxMatFireBurst: MaterialInstance
    private lateinit var fxMatSpark: MaterialInstance
    private lateinit var fxMatWeather: MaterialInstance

    private var labHeliStandTopY = 0.88f
    private var metropolisHeliPadHeight = 0.47f
    private val worldCollidersRef = ArrayList<BoxCollider>()

    private var frameParity = 0

    init {
        buildTerrainAndPyramid()
        buildCityAndBiomes()
        buildSciFiLabWarehouse()

        // Load Player Characters (hide sword node on cyber_char so weapons fire from tactical guns only)
        val (cyberTpl, cyberInst) = store.loadInstanced(
            "models/cyber_char.glb", 1,
            targetHeightMeters = 1.9f,
            hideNodeKeywords = listOf("Sword"),
            centerFootOrigin = true
        )
        cyberPlayer = store.buildAnimatedHandle(cyberTpl, cyberInst[0]!!, scene, isMixamoRig = false)

        val (solTpl, solInst) = store.loadInstanced(
            "models/soldier.glb", 1,
            targetHeightMeters = 1.9f,
            centerFootOrigin = true
        )
        soldierPlayer = store.buildAnimatedHandle(solTpl, solInst[0]!!, scene, isMixamoRig = true)

        // Load Real 3D Equipped Guns (+ Armory Showcase Copies)
        val (carbTpl, carbInsts) = store.loadInstanced("models/gun_carbine.glb", 2, targetLengthMeters = 0.85f, castShadows = false)
        val (smgTpl, smgInsts) = store.loadInstanced("models/gun_smg.glb", 2, targetLengthMeters = 0.72f, castShadows = false)
        val (railTpl, railInsts) = store.loadInstanced("models/gun_rail.glb", 2, targetLengthMeters = 1.02f, castShadows = false)

        carbInsts[0]?.let { scene.addEntities(it.entities); gunCarbineHand = carbTpl to it }
        smgInsts[0]?.let { scene.addEntities(it.entities); gunSmgHand = smgTpl to it }
        railInsts[0]?.let { scene.addEntities(it.entities); gunRailHand = railTpl to it }

        // Display extra 3D weapons cleanly on top of the Lab Armory Workbench
        val lx = WorldSimulation.LAB_CENTER_X
        val lz = WorldSimulation.LAB_CENTER_Z
        carbInsts[1]?.let { store.placeStaticInstance(carbTpl, it, scene, lx - 11.2f, 1.48f, lz - 3.6f, rotYDeg = 90f, extraScale = 1.55f) }
        smgInsts[1]?.let { store.placeStaticInstance(smgTpl, it, scene, lx - 11.2f, 1.48f, lz - 1.8f, rotYDeg = 90f, extraScale = 1.55f) }
        railInsts[1]?.let { store.placeStaticInstance(railTpl, it, scene, lx - 11.2f, 1.48f, lz + 0.1f, rotYDeg = 90f, extraScale = 1.55f) }

        // Load 14 Bot instances across 3 real rigged GLB bot classes
        var mechCount = 0; var droneCount = 0; var droidCount = 0
        for (i in 0 until 14) {
            when {
                i % 5 == 4 -> mechCount++
                i % 3 == 1 -> droneCount++
                else -> droidCount++
            }
        }
        val (droidTpl, droidInsts) = store.loadInstanced("models/enemy_droid.glb", droidCount, targetHeightMeters = 2.05f)
        val (droneBotTpl, droneBotInsts) = store.loadInstanced("models/enemy_drone.glb", droneCount, targetHeightMeters = 1.65f)
        val (mechTpl, mechInsts) = store.loadInstanced("models/enemy_mech.glb", mechCount, targetHeightMeters = 3.25f)

        var dIdx = 0; var drIdx = 0; var mIdx = 0
        for (i in 0 until 14) {
            val handle = when {
                i % 5 == 4 && mIdx < mechInsts.size -> store.buildAnimatedHandle(mechTpl, mechInsts[mIdx++]!!, scene)
                i % 3 == 1 && drIdx < droneBotInsts.size -> store.buildAnimatedHandle(droneBotTpl, droneBotInsts[drIdx++]!!, scene)
                dIdx < droidInsts.size -> store.buildAnimatedHandle(droidTpl, droidInsts[dIdx++]!!, scene)
                else -> null
            }
            botHandles[i] = handle
        }

        // Load Tactical Supply Pickups (real GLB health/shield pods)
        val (pickTpl, pickInsts) = store.loadInstanced("models/pickup_health.glb", simulation.supplyPickups.size, targetHeightMeters = 1.05f, castShadows = false)
        for (inst in pickInsts) {
            inst?.let {
                scene.addEntities(it.entities)
                pickupHandles.add(pickTpl to it)
            }
        }

        // Load Objective Zone Beacons
        val (beaconTpl, beaconInsts) = store.loadInstanced("models/scifi_teleporter.glb", 4, targetHeightMeters = 4.2f, castShadows = false)
        for (i in 0 until 3) {
            beaconInsts[i]?.let {
                scene.addEntities(it.entities)
                objectiveBeaconHandles.add(beaconTpl to it)
            }
        }
        // Beacon #4 sits cleanly in the Lab back-left bay, completely clear of the Helipad Gunship
        beaconInsts[3]?.let {
            store.placeStaticInstance(beaconTpl, it, scene, lx - 15.8f, 0f, lz - 15.5f, extraScale = 1.0f)
        }

        // Load Living World vehicles mapped 1:1 with simulation.vehicles (plus 2 extra copies for the Lab Vehicle Garage!)
        val (truckTpl, truckInsts) = store.loadInstanced("models/milk_truck.glb", 7, targetLengthMeters = 4.6f)
        val (roverTpl, roverInsts) = store.loadInstanced("models/tank.glb", 5, targetLengthMeters = 5.4f)
        for (i in 0 until 6) {
            truckInsts[i]?.let {
                scene.addEntities(it.entities)
                vehicleHandles.add(truckTpl to it)
            }
        }
        for (i in 0 until 4) {
            roverInsts[i]?.let {
                scene.addEntities(it.entities)
                vehicleHandles.add(roverTpl to it)
            }
        }
        // Lab Vehicle Garage Showcase Units (cleanly inside right garage bay)
        truckInsts[6]?.let { store.placeStaticInstance(truckTpl, it, scene, lx + 11.4f, 0f, lz - 4.4f, rotYDeg = -125f) }
        roverInsts[4]?.let { store.placeStaticInstance(roverTpl, it, scene, lx + 11.2f, 0f, lz + 1.8f, rotYDeg = -65f) }

        // Flying patrol drones
        val (patrolDroneTpl, patrolDroneInsts) = store.loadInstanced("models/enemy_drone.glb", 9, targetHeightMeters = 1.8f, castShadows = false)
        for (inst in patrolDroneInsts) {
            inst?.let { droneHandles.add(store.buildAnimatedHandle(patrolDroneTpl, it, scene)) }
        }

        // Overhead sci-fi spaceships / gunships (3 flying + 1 parked on Lab Helipad + 1 parked on Metropolis Plaza Helipad)
        val (fighterTpl, fighterInsts) = store.loadInstanced("models/spaceship_fighter.glb", 5, targetLengthMeters = 11.5f)
        for (i in 0 until 3) {
            fighterInsts[i]?.let {
                scene.addEntities(it.entities)
                aircraftHandles.add(fighterTpl to it)
            }
        }
        // Helicopter / Gunship on Lab Rear Helipad Stand (resting cleanly on platform top)
        fighterInsts[3]?.let {
            store.placeStaticInstance(fighterTpl, it, scene, lx + 0.5f, labHeliStandTopY, lz - 12.6f, rotYDeg = 22f, extraScale = 0.85f)
        }
        // Parked Gunship on Metropolis Plaza Helipad Stand (solid collider added at buildCityAndBiomes)
        fighterInsts[4]?.let {
            val gy = TerrainSampler.getGroundHeight(36f, -36f) + metropolisHeliPadHeight
            store.placeStaticInstance(fighterTpl, it, scene, 36f, gy, -36f, rotYDeg = -45f, extraScale = 0.88f)
            worldCollidersRef.add(fighterTpl.buildWorldCollider(36f, gy, -36f, rotYDeg = -45f, extraScale = 0.88f, shrinkXZ = 0.88f))
            simulation.attachColliders(worldCollidersRef)
        }

        // Soaring animated birds
        val (storkTpl, storkInsts) = store.loadInstanced("models/stork.glb", 10, targetLengthMeters = 2.4f, castShadows = false)
        for (inst in storkInsts) {
            inst?.let { birdHandles.add(store.buildAnimatedHandle(storkTpl, it, scene)) }
        }

        buildProjectileGrenadeAndMarkerMeshes()
    }

    private fun buildSciFiLabWarehouse() {
        val lx = WorldSimulation.LAB_CENTER_X
        val lz = WorldSimulation.LAB_CENTER_Z

        // 1. Sealed Sci-Fi Tactical Lab & Hangar Warehouse (MeshBuilder.addBox takes baseY and FULL sx, sy, sz)
        val labBuilder = MeshBuilder(2200)
        val labEmissiveBuilder = MeshBuilder(600)

        // Brighter brushed titanium hangar floor (46.4m x 40.4m, top flush at y = 0.0)
        labBuilder.addBox(lx, -0.5f, lz - 2f, 46.4f, 0.5f, 40.4f, 0.35f, 0.39f, 0.46f)
        // Emissive cyan tech lane markers connecting Armory <- Operative Pad -> Vehicle Bay & Helipad
        labEmissiveBuilder.addBox(lx, 0.006f, lz - 2f, 32f, 0.02f, 0.36f, 0.20f, 0.92f, 1.0f)
        labEmissiveBuilder.addBox(lx, 0.006f, lz - 6.5f, 0.36f, 0.02f, 20f, 0.20f, 0.92f, 1.0f)
        // Helipad amber safety cross at rear bay (z = lz - 12.6)
        labEmissiveBuilder.addBox(lx + 0.5f, 0.01f, lz - 12.6f, 11.5f, 0.02f, 0.28f, 1.0f, 0.68f, 0.18f)
        labEmissiveBuilder.addBox(lx + 0.5f, 0.01f, lz - 12.6f, 0.28f, 0.02f, 11.5f, 1.0f, 0.68f, 0.18f)

        // Full-height overlapping Hangar Walls with clean metallic steel contrast
        labBuilder.addBox(lx, -0.5f, lz - 22.0f, 47.0f, 13.5f, 1.2f, 0.26f, 0.30f, 0.38f) // Rear wall
        labBuilder.addBox(lx, -0.5f, lz + 18.0f, 47.0f, 13.5f, 1.2f, 0.26f, 0.30f, 0.38f) // Front wall behind camera
        labBuilder.addBox(lx - 23.0f, -0.5f, lz - 2f, 1.2f, 13.5f, 41.2f, 0.27f, 0.32f, 0.40f) // Left Armory Wall
        labBuilder.addBox(lx + 23.0f, -0.5f, lz - 2f, 1.2f, 13.5f, 41.2f, 0.27f, 0.32f, 0.40f) // Right Garage Wall
        labBuilder.addBox(lx, 12.2f, lz - 2f, 47.4f, 0.9f, 41.4f, 0.22f, 0.26f, 0.34f) // Sealed Ceiling Canopy

        // Lower armored wainscoting panels along all 4 walls
        labBuilder.addBox(lx, 0.0f, lz - 21.2f, 44.8f, 1.8f, 0.45f, 0.32f, 0.37f, 0.46f)
        labBuilder.addBox(lx - 22.2f, 0.0f, lz - 2f, 0.45f, 1.8f, 38.8f, 0.32f, 0.37f, 0.46f)
        labBuilder.addBox(lx + 22.2f, 0.0f, lz - 2f, 0.45f, 1.8f, 38.8f, 0.32f, 0.37f, 0.46f)

        // Structural pillars & glowing cyan wall light strips along rear wall
        for (px in listOf(-16f, -8f, 0f, 8f, 16f)) {
            labBuilder.addBox(lx + px, 0.0f, lz - 21.1f, 0.95f, 12.2f, 0.65f, 0.36f, 0.40f, 0.48f)
            labEmissiveBuilder.addBox(lx + px, 3.0f, lz - 20.72f, 0.24f, 5.4f, 0.14f, 0.26f, 0.94f, 1.0f)
        }
        // Side wall structural ribs & bay-coded glowing light strips (Cyan = Armory, Amber = Garage)
        for (tz in listOf(-16f, -8f, 0f, 8f, 14f)) {
            labBuilder.addBox(lx - 22.1f, 0.0f, lz + tz, 0.65f, 12.2f, 0.95f, 0.36f, 0.40f, 0.48f)
            labEmissiveBuilder.addBox(lx - 21.72f, 3.2f, lz + tz, 0.14f, 4.8f, 0.24f, 0.24f, 0.92f, 1.0f)
            labBuilder.addBox(lx + 22.1f, 0.0f, lz + tz, 0.65f, 12.2f, 0.95f, 0.36f, 0.40f, 0.48f)
            labEmissiveBuilder.addBox(lx + 21.72f, 3.2f, lz + tz, 0.14f, 4.8f, 0.24f, 1.0f, 0.70f, 0.24f)
        }
        // Overhead steel ceiling trusses & bright light panels
        for (tz in listOf(-14f, -6f, 2f, 10f)) {
            labBuilder.addBox(lx, 11.4f, lz + tz, 44.5f, 0.55f, 0.7f, 0.40f, 0.44f, 0.52f)
            labEmissiveBuilder.addBox(lx, 11.20f, lz + tz, 30f, 0.20f, 0.46f, 0.85f, 0.97f, 1.0f)
        }
        // Weapons Armory Workbench & Rack Frame (Left Bay, flush with floor y = 0)
        labBuilder.addBox(lx - 11.4f, 0.0f, lz - 1.8f, 1.9f, 1.25f, 6.4f, 0.34f, 0.38f, 0.46f)
        labBuilder.addBox(lx - 12.45f, 0.0f, lz - 1.8f, 0.36f, 3.5f, 6.4f, 0.28f, 0.32f, 0.40f)
        labEmissiveBuilder.addBox(lx - 12.22f, 3.15f, lz - 1.8f, 0.18f, 0.18f, 6.0f, 0.22f, 0.94f, 1.0f)

        val labMat = store.createPbrMaterial(metallic = 0.22f, roughness = 0.48f)
        val (lVerts, lInds) = labBuilder.exportPosNormColor()
        val labEntity = store.createMeshEntity(
            lVerts, lInds, labMat,
            floatArrayOf(lx, 6.2f, lz - 2f),
            floatArrayOf(25f, 8f, 22f),
            castShadow = false, receiveShadow = true
        )
        scene.addEntity(labEntity)

        val labEmissiveMat = store.createPbrMaterial(unlit = true)
        val (leVerts, leInds) = labEmissiveBuilder.exportPosNormColor()
        val labEmissiveEntity = store.createMeshEntity(
            leVerts, leInds, labEmissiveMat,
            floatArrayOf(lx, 6.2f, lz - 2f),
            floatArrayOf(25f, 8f, 22f),
            castShadow = false, receiveShadow = false
        )
        scene.addEntity(labEmissiveEntity)

        // 2. Real Imported Hangar Props inside the Sealed Sci-Fi Lab Warehouse (explicit height stops distortion!)
        val (labPlatTpl, labPlatInsts) = store.loadInstanced(
            "models/cyber_platform.glb", 2,
            targetLengthMeters = 5.4f,
            targetHeightMeters = 0.50f,
            castShadows = false
        )
        // Center operative turntable platform
        labPlatInsts[0]?.let { store.placeStaticInstance(labPlatTpl, it, scene, lx, 0f, lz, extraScale = 0.85f) }
        simulation.labPadTopY = labPlatTpl.rawHeight * labPlatTpl.baseScaleY * 0.85f
        simulation.syncLobbyPreviewPosition()

        // Rear Helicopter Landing Pad Stand (clear at lz - 12.6)
        labPlatInsts[1]?.let { store.placeStaticInstance(labPlatTpl, it, scene, lx + 0.5f, 0f, lz - 12.6f, extraScale = 1.80f) }
        labHeliStandTopY = (labPlatTpl.rawHeight * labPlatTpl.baseScaleY * 1.80f - 0.02f).coerceAtLeast(0.45f)

        val (labPodTpl, labPodInsts) = store.loadInstanced("models/scifi_pod.glb", 3, targetHeightMeters = 3.8f, castShadows = false)
        labPodInsts[0]?.let { store.placeStaticInstance(labPodTpl, it, scene, lx - 17.5f, 0f, lz - 8.5f, rotYDeg = 35f) }
        labPodInsts[1]?.let { store.placeStaticInstance(labPodTpl, it, scene, lx - 17.5f, 0f, lz + 5.5f, rotYDeg = 120f) }
        labPodInsts[2]?.let { store.placeStaticInstance(labPodTpl, it, scene, lx + 17.5f, 0f, lz - 14.5f, rotYDeg = -35f) }

        val (tvTpl, tvInsts) = store.loadInstanced("models/cyber_tv.glb", 3, targetHeightMeters = 2.1f, castShadows = false)
        tvInsts[0]?.let { store.placeStaticInstance(tvTpl, it, scene, lx - 8.5f, 1.5f, lz - 17.5f, rotYDeg = 24f) }
        tvInsts[1]?.let { store.placeStaticInstance(tvTpl, it, scene, lx + 8.5f, 1.5f, lz - 17.5f, rotYDeg = -24f) }
        tvInsts[2]?.let { store.placeStaticInstance(tvTpl, it, scene, lx - 12.1f, 2.3f, lz - 1.8f, rotYDeg = 90f) }

        val (lCrateTpl, lCrateInsts) = store.loadInstanced("models/lootbox.glb", 4, targetHeightMeters = 1.25f, castShadows = false)
        lCrateInsts[0]?.let { store.placeStaticInstance(lCrateTpl, it, scene, lx - 7.2f, 0f, lz + 2.8f, rotYDeg = 18f) }
        lCrateInsts[1]?.let { store.placeStaticInstance(lCrateTpl, it, scene, lx + 6.8f, 0f, lz + 4.8f, rotYDeg = -22f) }
        lCrateInsts[2]?.let { store.placeStaticInstance(lCrateTpl, it, scene, lx + 17.5f, 0f, lz + 6.5f, rotYDeg = 45f) }
        lCrateInsts[3]?.let { store.placeStaticInstance(lCrateTpl, it, scene, lx - 16.5f, 0f, lz - 2.5f, rotYDeg = 15f) }

        val (lTurTpl, lTurInsts) = store.loadInstanced("models/turret_cannon.glb", 1, targetHeightMeters = 2.9f, castShadows = false)
        lTurInsts[0]?.let { store.placeStaticInstance(lTurTpl, it, scene, lx + 17.5f, 0f, lz - 8.2f, rotYDeg = -135f) }
    }

    private fun buildCityAndBiomes() {
        val colliders = ArrayList<BoxCollider>()

        // 1. Real Detailed Skyscrapers & Commercial Towers with EXACT GLB-scaled Solid Colliders
        placeBuildingGrid(
            "models/building_1.glb", 44f,
            listOf(floatArrayOf(-26f, -74f, 0f), floatArrayOf(-74f, -74f, 90f), floatArrayOf(26f, -118f, 180f), floatArrayOf(-118f, -26f, 270f)),
            colliders
        )
        placeBuildingGrid(
            "models/building_2.glb", 38f,
            listOf(floatArrayOf(26f, -74f, 90f), floatArrayOf(26f, -26f, 0f), floatArrayOf(-26f, -118f, 180f), floatArrayOf(-74f, 26f, 270f)),
            colliders
        )
        placeBuildingGrid(
            "models/building_3.glb", 34f,
            listOf(floatArrayOf(-74f, -26f, 0f), floatArrayOf(-26f, 26f, 90f), floatArrayOf(-118f, -74f, 180f), floatArrayOf(74f, -26f, 270f)),
            colliders
        )
        placeBuildingGrid(
            "models/building_6story.glb", 28f,
            listOf(floatArrayOf(-26f, -26f, 0f), floatArrayOf(26f, 26f, 90f), floatArrayOf(-74f, -118f, 180f), floatArrayOf(-118f, 26f, 270f)),
            colliders
        )
        placeBuildingGrid(
            "models/building_4story.glb", 20f,
            listOf(floatArrayOf(-50f, -118f, 0f), floatArrayOf(56f, -74f, 90f), floatArrayOf(-118f, -118f, 0f)),
            colliders
        )

        // 2. Real Imported Tactical Cover Barriers & Sci-Fi Lootboxes (exact solid colliders)
        val coverCoords = listOf(
            floatArrayOf(-12f, -18f, 0f), floatArrayOf(-28f, -12f, 90f), floatArrayOf(-8f, -38f, 0f),
            floatArrayOf(12f, -44f, 90f), floatArrayOf(14f, -12f, 0f), floatArrayOf(-44f, -40f, 45f),
            floatArrayOf(-102f, 115f, 90f), floatArrayOf(-128f, 102f, 0f), floatArrayOf(-98f, 134f, 45f),
            floatArrayOf(-132f, 132f, 135f),
            floatArrayOf(98f, 125f, 90f), floatArrayOf(124f, 118f, 0f), floatArrayOf(138f, 134f, 45f),
            floatArrayOf(134f, -94f, 0f), floatArrayOf(156f, -94f, 0f), floatArrayOf(145f, -122f, 0f)
        )
        val (covTpl, covInsts) = store.loadInstanced("models/cover_barrier.glb", coverCoords.size, targetLengthMeters = 4.0f)
        coverCoords.forEachIndexed { idx, c ->
            val gy = TerrainSampler.getGroundHeight(c[0], c[1])
            covInsts[idx]?.let { store.placeStaticInstance(covTpl, it, scene, c[0], gy, c[1], rotYDeg = c[2]) }
            colliders.add(covTpl.buildWorldCollider(c[0], gy, c[1], rotYDeg = c[2], shrinkXZ = 1.0f))
        }

        val crateCoords = listOf(
            floatArrayOf(-15f, -20f, 15f), floatArrayOf(16f, -46f, 40f),
            floatArrayOf(-104f, 112f, 0f), floatArrayOf(100f, 128f, 25f),
            floatArrayOf(136f, -96f, 10f), floatArrayOf(154f, -96f, -15f)
        )
        val (crateTpl, crateInsts) = store.loadInstanced("models/lootbox.glb", crateCoords.size, targetHeightMeters = 1.45f)
        crateCoords.forEachIndexed { idx, c ->
            val gy = TerrainSampler.getGroundHeight(c[0], c[1])
            crateInsts[idx]?.let { store.placeStaticInstance(crateTpl, it, scene, c[0], gy, c[1], rotYDeg = c[2]) }
            colliders.add(crateTpl.buildWorldCollider(c[0], gy, c[1], rotYDeg = c[2], shrinkXZ = 1.0f))
        }

        // 3. Continuous Real Road Network: 4-Way Intersections + Straight Road Tiles across City & Desert Highway
        val roadIntersections = ArrayList<FloatArray>()
        val roadGridCoords = listOf(-48f, 0f, 48f)
        for (rx in roadGridCoords) {
            for (rz in roadGridCoords) {
                roadIntersections.add(floatArrayOf(rx, rz))
            }
        }
        // Desert highway junction at (65, 115)
        roadIntersections.add(floatArrayOf(65f, 115f))

        val (r4Tpl, r4Inst) = store.loadInstanced(
            "models/street_4way.glb", roadIntersections.size,
            targetLengthMeters = 12f,
            targetHeightMeters = 0.045f,
            castShadows = false
        )
        roadIntersections.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            r4Inst[idx]?.let { store.placeStaticInstance(r4Tpl, it, scene, p[0], gy - 0.005f, p[1]) }
        }

        val straightRoads = ArrayList<FloatArray>() // (x, z, rotY)
        // North-South Avenues along x = -48, 0, 48
        for (ax in listOf(-48f, 0f, 48f)) {
            for (z in listOf(-120f, -108f, -96f, -84f, -72f, -60f, -36f, -24f, -12f, 12f, 24f, 36f, 60f)) {
                straightRoads.add(floatArrayOf(ax, z, 0f))
            }
        }
        // East-West Avenues along z = -48, 0, 48
        for (az in listOf(-48f, 0f, 48f)) {
            for (x in listOf(-120f, -108f, -96f, -84f, -72f, -60f, -36f, -24f, -12f, 12f, 24f, 36f, 60f)) {
                straightRoads.add(floatArrayOf(x, az, 90f))
            }
        }
        // Desert Highway East-West (z = 115, x = 77..197)
        var hx = 77f
        while (hx <= 197f) {
            straightRoads.add(floatArrayOf(hx, 115f, 90f))
            hx += 12f
        }
        // Desert Connector North-South (x = 65, z = -72..103)
        var hz = -72f
        while (hz <= 103f) {
            straightRoads.add(floatArrayOf(65f, hz, 0f))
            hz += 12f
        }
        val (rStrTpl, rStrInst) = store.loadInstanced(
            "models/street_straight.glb", straightRoads.size,
            targetLengthMeters = 12f,
            targetHeightMeters = 0.045f,
            castShadows = false
        )
        straightRoads.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            rStrInst[idx]?.let { store.placeStaticInstance(rStrTpl, it, scene, p[0], gy - 0.005f, p[1], rotYDeg = p[2]) }
        }

        val bridgePts = listOf(floatArrayOf(0f, -74f, 0f), floatArrayOf(-74f, -48f, 90f), floatArrayOf(-26f, -96f, 90f))
        val (brTpl, brInst) = store.loadInstanced(
            "models/street_bridge.glb", bridgePts.size,
            targetLengthMeters = 18f,
            targetHeightMeters = 4.6f,
            castShadows = false
        )
        bridgePts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            brInst[idx]?.let { store.placeStaticInstance(brTpl, it, scene, p[0], gy, p[1], rotYDeg = p[2]) }
        }

        // Illuminated Street Lamps lining avenues, Desert Highway & Industrial Helipad (solid pole colliders + dynamic lighting)
        val lampCoords = listOf(
            floatArrayOf(7.2f, -34f, 180f), floatArrayOf(-7.2f, -34f, 0f),
            floatArrayOf(7.2f, -62f, 180f), floatArrayOf(-7.2f, -62f, 0f),
            floatArrayOf(7.2f, -14f, 180f), floatArrayOf(-7.2f, -14f, 0f),
            floatArrayOf(7.2f, 14f, 180f), floatArrayOf(-7.2f, 14f, 0f),
            floatArrayOf(-34f, 7.2f, 270f), floatArrayOf(-34f, -7.2f, 90f),
            floatArrayOf(34f, 7.2f, 270f), floatArrayOf(34f, -7.2f, 90f),
            floatArrayOf(7.2f, -90f, 180f), floatArrayOf(-7.2f, -90f, 0f),
            floatArrayOf(92f, 108f, 90f), floatArrayOf(128f, 108f, 90f), floatArrayOf(164f, 108f, 90f),
            floatArrayOf(-98f, 98f, 225f), floatArrayOf(-132f, 98f, 135f), floatArrayOf(-132f, 132f, 45f)
        )
        val (lampTpl, lampInst) = store.loadInstanced("models/street_light.glb", lampCoords.size, targetHeightMeters = 6.5f, castShadows = false)
        // Batch all 20 streetlamp emitter globes into ONE single draw-call mesh!
        val bulbBuilder = MeshBuilder(lampCoords.size * 38)
        lampCoords.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            lampInst[idx]?.let { store.placeStaticInstance(lampTpl, it, scene, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(BoxCollider(p[0] - 0.55f, p[0] + 0.55f, p[1] - 0.55f, p[1] + 0.55f, gy - 0.8f, gy + 6.5f))
            bulbBuilder.addSphere(p[0], gy + 5.95f, p[1], 0.28f, 4, 6, 0.72f, 0.94f, 1.0f)
            streetLampLightPositions.add(floatArrayOf(p[0], gy + 5.6f, p[1]))
        }
        val (bulbV, bulbI) = bulbBuilder.exportPosNormColor()
        val bulbMat = store.createPbrMaterial(unlit = true, baseR = 0.85f, baseG = 0.96f, baseB = 1.0f)
        val mergedBulbsEnt = store.createMeshEntity(
            bulbV, bulbI, bulbMat,
            floatArrayOf(0f, 5f, 0f), floatArrayOf(220f, 25f, 220f),
            castShadow = false, receiveShadow = false
        )
        scene.addEntity(mergedBulbsEnt)

        val signCoords = listOf(
            floatArrayOf(-16f, -63f, 0f), floatArrayOf(16f, -63f, 0f),
            floatArrayOf(-63f, -16f, 90f), floatArrayOf(16f, -16f, 180f),
            floatArrayOf(-16f, 16f, 0f), floatArrayOf(-63f, 16f, 90f)
        )
        val (signTpl, signInst) = store.loadInstanced("models/cyber_sign.glb", signCoords.size, targetHeightMeters = 4.5f, castShadows = false)
        signCoords.forEachIndexed { idx, p ->
            signInst[idx]?.let { store.placeStaticInstance(signTpl, it, scene, p[0], TerrainSampler.getGroundHeight(p[0], p[1]) + 4f, p[1], rotYDeg = p[2]) }
        }

        // 4. Industrial & Military Reactor Complex + Metropolis Plaza Helicopter Landing Stand (ALL platforms solid!)
        val platCoords = listOf(
            floatArrayOf(-115f, 115f, 0f), floatArrayOf(-85f, 82f, 0f),
            floatArrayOf(-85f, 146f, 0f), floatArrayOf(-148f, 115f, 0f),
            floatArrayOf(36f, -36f, 0f) // Metropolis Helicopter Landing Stand
        )
        val (platTpl, platInst) = store.loadInstanced(
            "models/cyber_platform.glb", platCoords.size,
            targetLengthMeters = 24f,
            targetHeightMeters = 0.85f,
            castShadows = false
        )
        metropolisHeliPadHeight = (platTpl.rawHeight * platTpl.baseScaleY * 0.58f - 0.02f).coerceAtLeast(0.4f)
        platCoords.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            val exScale = if (idx == 4) 0.58f else 1.0f
            platInst[idx]?.let { store.placeStaticInstance(platTpl, it, scene, p[0], gy, p[1], rotYDeg = p[2], extraScale = exScale) }
            colliders.add(platTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], extraScale = exScale, shrinkXZ = 0.96f))
        }

        val reactorCoords = listOf(
            floatArrayOf(-148f, 82f), floatArrayOf(-148f, 146f),
            floatArrayOf(-158f, 115f), floatArrayOf(-138f, 115f)
        )
        val (reacTpl, reacInst) = store.loadInstanced("models/reactor_vessel.glb", reactorCoords.size, targetHeightMeters = 18f)
        reactorCoords.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            reacInst[idx]?.let { store.placeStaticInstance(reacTpl, it, scene, p[0], gy, p[1]) }
            colliders.add(reacTpl.buildWorldCollider(p[0], gy, p[1], shrinkXZ = 0.96f))
        }

        val turretCoords = listOf(
            floatArrayOf(-65f, 70f, 45f), floatArrayOf(-65f, 158f, 135f),
            floatArrayOf(-165f, 70f, 315f), floatArrayOf(102f, 152f, 200f),
            floatArrayOf(134f, -86f, 180f), floatArrayOf(156f, -86f, 180f)
        )
        val (turTpl, turInst) = store.loadInstanced("models/turret_cannon.glb", turretCoords.size, targetHeightMeters = 4.2f)
        turretCoords.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            turInst[idx]?.let { store.placeStaticInstance(turTpl, it, scene, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(turTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.96f))
        }

        // Heavy sci-fi dropships
        val (dropTpl, dropInst) = store.loadInstanced("models/spaceship_heavy.glb", 2, targetLengthMeters = 18f)
        dropInst[0]?.let {
            val gy = TerrainSampler.getGroundHeight(-115f, 115f) + 1.2f
            store.placeStaticInstance(dropTpl, it, scene, -115f, gy, 115f, rotYDeg = 35f)
            colliders.add(dropTpl.buildWorldCollider(-115f, gy, 115f, rotYDeg = 35f, shrinkXZ = 0.90f))
        }
        dropInst[1]?.let {
            val gy = TerrainSampler.getGroundHeight(158f, 110f) - 0.5f
            store.placeStaticInstance(dropTpl, it, scene, 158f, gy, 110f, rotYDeg = -40f, rotXDeg = 16f)
            colliders.add(dropTpl.buildWorldCollider(158f, gy, 110f, rotYDeg = -40f, shrinkXZ = 0.90f))
        }

        // 5. Pyramid Sanctum Interior Sci-Fi Teleporter & Pods + Desert Outpost
        val (teleTpl, teleInst) = store.loadInstanced("models/scifi_teleporter.glb", 2, targetHeightMeters = 5.5f)
        teleInst[0]?.let {
            store.placeStaticInstance(teleTpl, it, scene, WorldConstants.PYRAMID_CX, 3.2f, WorldConstants.PYRAMID_CZ)
            colliders.add(teleTpl.buildWorldCollider(WorldConstants.PYRAMID_CX, 3.2f, WorldConstants.PYRAMID_CZ, shrinkXZ = 0.96f))
        }
        teleInst[1]?.let {
            val gy = TerrainSampler.getGroundHeight(95f, 156f)
            store.placeStaticInstance(teleTpl, it, scene, 95f, gy, 156f)
            colliders.add(teleTpl.buildWorldCollider(95f, gy, 156f, shrinkXZ = 0.96f))
        }

        val (podTpl, podInst) = store.loadInstanced("models/scifi_pod.glb", 4, targetHeightMeters = 4.5f)
        val podPts = listOf(
            floatArrayOf(WorldConstants.PYRAMID_CX - 10f, WorldConstants.PYRAMID_CZ - 10f),
            floatArrayOf(WorldConstants.PYRAMID_CX + 10f, WorldConstants.PYRAMID_CZ - 10f),
            floatArrayOf(102f, 140f),
            floatArrayOf(114f, 146f)
        )
        podPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            podInst[idx]?.let { store.placeStaticInstance(podTpl, it, scene, p[0], gy, p[1]) }
            colliders.add(podTpl.buildWorldCollider(p[0], gy, p[1], shrinkXZ = 0.96f))
        }

        // Pyramid perimeter walls
        val px = WorldConstants.PYRAMID_CX
        val pz = WorldConstants.PYRAMID_CZ
        colliders.add(BoxCollider(px - 36f, px + 36f, pz - 36f, pz - 17f, 1.2f, 48f))
        colliders.add(BoxCollider(px - 36f, px - 17f, pz - 36f, pz + 36f, 1.2f, 48f))
        colliders.add(BoxCollider(px + 17f, px + 36f, pz - 36f, pz + 36f, 1.2f, 48f))
        colliders.add(BoxCollider(px - 36f, px - 6.8f, pz + 17f, pz + 36f, 1.2f, 48f))
        colliders.add(BoxCollider(px + 6.8f, px + 36f, pz + 17f, pz + 36f, 1.2f, 48f))

        // 6. Real Nature: Metropolis Park Trees, Desert Palms, Cacti, Rocks (ALL with solid trunk/body colliders!)
        val parkTrees = listOf(
            floatArrayOf(-16f, -16f), floatArrayOf(-34f, -14f), floatArrayOf(-14f, -34f),
            floatArrayOf(14f, 14f), floatArrayOf(34f, 18f), floatArrayOf(18f, 34f),
            floatArrayOf(-36f, 14f), floatArrayOf(-14f, 36f)
        )
        val (treeTpl, treeInst) = store.loadInstanced("models/tree_common.glb", parkTrees.size, targetHeightMeters = 7.5f, castShadows = false)
        parkTrees.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            treeInst[idx]?.let { store.placeStaticInstance(treeTpl, it, scene, p[0], gy, p[1], rotYDeg = idx * 45f) }
            colliders.add(BoxCollider(p[0] - 0.95f, p[0] + 0.95f, p[1] - 0.95f, p[1] + 0.95f, gy, gy + 7.5f))
        }

        val palmPts = listOf(
            floatArrayOf(92f, -72f), floatArrayOf(115f, -76f), floatArrayOf(175f, -74f),
            floatArrayOf(192f, -108f), floatArrayOf(82f, 75f), floatArrayOf(96f, 134f),
            floatArrayOf(132f, 138f), floatArrayOf(168f, 165f)
        )
        val (palmTpl, palmInst) = store.loadInstanced("models/palm_tree.glb", palmPts.size, targetHeightMeters = 9.0f, castShadows = false)
        palmPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            palmInst[idx]?.let { store.placeStaticInstance(palmTpl, it, scene, p[0], gy, p[1], rotYDeg = idx * 52f) }
            colliders.add(BoxCollider(p[0] - 0.85f, p[0] + 0.85f, p[1] - 0.85f, p[1] + 0.85f, gy, gy + 9.0f))
        }

        val cactusPts = listOf(
            floatArrayOf(68f, 88f), floatArrayOf(112f, 78f), floatArrayOf(142f, 94f),
            floatArrayOf(185f, 82f), floatArrayOf(162f, 142f), floatArrayOf(74f, 162f),
            floatArrayOf(128f, 178f), floatArrayOf(196f, 136f), floatArrayOf(148f, -66f),
            floatArrayOf(194f, -155f)
        )
        val (cacTpl, cacInst) = store.loadInstanced("models/cactus.glb", cactusPts.size, targetHeightMeters = 3.8f, castShadows = false)
        cactusPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            cacInst[idx]?.let { store.placeStaticInstance(cacTpl, it, scene, p[0], gy, p[1], rotYDeg = idx * 37f) }
            colliders.add(BoxCollider(p[0] - 0.65f, p[0] + 0.65f, p[1] - 0.65f, p[1] + 0.65f, gy, gy + 3.8f))
        }

        val rockPts = listOf(
            floatArrayOf(75f, 75f, 1.4f), floatArrayOf(155f, 65f, 2.0f), floatArrayOf(175f, 145f, 1.8f),
            floatArrayOf(82f, 175f, 1.6f), floatArrayOf(135f, 192f, 2.2f), floatArrayOf(192f, 95f, 1.9f),
            floatArrayOf(88f, -110f, 1.5f), floatArrayOf(198f, -120f, 2.0f)
        )
        val (rockTpl, rockInst) = store.loadInstanced("models/rock.glb", rockPts.size, targetHeightMeters = 4.5f, castShadows = false)
        rockPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1]) - 0.4f
            rockInst[idx]?.let { store.placeStaticInstance(rockTpl, it, scene, p[0], gy, p[1], rotYDeg = idx * 65f, extraScale = p[2]) }
            colliders.add(rockTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = idx * 65f, extraScale = p[2], shrinkXZ = 0.80f))
        }

        // Distant Horizon Mountains framing the world (with solid border colliders)
        val mtnPts = listOf(
            floatArrayOf(225f, 0f, 0f), floatArrayOf(225f, 145f, 45f), floatArrayOf(225f, -145f, 90f),
            floatArrayOf(-225f, 0f, 180f), floatArrayOf(-225f, 145f, 220f), floatArrayOf(0f, 225f, 90f),
            floatArrayOf(145f, 225f, 130f), floatArrayOf(-145f, -225f, 35f), floatArrayOf(145f, -225f, 270f)
        )
        val (mtnTpl, mtnInst) = store.loadInstanced("models/mountain_group.glb", mtnPts.size, targetHeightMeters = 44f, castShadows = false)
        mtnPts.forEachIndexed { idx, p ->
            mtnInst[idx]?.let { store.placeStaticInstance(mtnTpl, it, scene, p[0], -1f, p[1], rotYDeg = p[2], extraScale = 1.35f) }
            colliders.add(mtnTpl.buildWorldCollider(p[0], -1f, p[1], rotYDeg = p[2], extraScale = 1.35f, shrinkXZ = 0.90f))
        }

        worldCollidersRef.clear()
        worldCollidersRef.addAll(colliders)
        simulation.attachColliders(worldCollidersRef)
    }

    private fun placeBuildingGrid(
        assetPath: String,
        heightMeters: Float,
        coords: List<FloatArray>,
        colliders: MutableList<BoxCollider>
    ) {
        val (tpl, insts) = store.loadInstanced(assetPath, coords.size, targetHeightMeters = heightMeters, castShadows = true)
        coords.forEachIndexed { idx, c ->
            val gy = TerrainSampler.getGroundHeight(c[0], c[1])
            insts[idx]?.let { store.placeStaticInstance(tpl, it, scene, c[0], gy, c[1], rotYDeg = c[2]) }
            colliders.add(tpl.buildWorldCollider(c[0], gy, c[1], rotYDeg = c[2], shrinkXZ = 1.0f))
        }
    }

    private fun buildTerrainAndPyramid() {
        val terrainMat = store.createPbrMaterial(metallic = 0.04f, roughness = 0.85f)
        val start = -WorldConstants.WORLD_HALF_SIZE
        val chunkSize = WorldConstants.CHUNK_SIZE
        val steps = 24

        for (gx in 0 until WorldConstants.CHUNK_GRID) {
            for (gz in 0 until WorldConstants.CHUNK_GRID) {
                val minX = start + gx * chunkSize
                val minZ = start + gz * chunkSize
                val step = chunkSize / steps
                val verts = FloatArray((steps + 1) * (steps + 1) * 9)
                val inds = IntArray(steps * steps * 6)
                var vPtr = 0
                var minY = 999f; var maxY = -999f

                for (ix in 0..steps) {
                    val x = minX + ix * step
                    for (iz in 0..steps) {
                        val z = minZ + iz * step
                        val y = TerrainSampler.getGroundHeight(x, z)
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y

                        val eps = 0.8f
                        val hL = TerrainSampler.getGroundHeight(x - eps, z)
                        val hR = TerrainSampler.getGroundHeight(x + eps, z)
                        val hD = TerrainSampler.getGroundHeight(x, z - eps)
                        val hU = TerrainSampler.getGroundHeight(x, z + eps)
                        var nx = hL - hR; var ny = 2f * eps; var nz = hD - hU
                        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
                        nx /= len; ny /= len; nz /= len

                        val (r, g, b) = sampleTerrainColor(x, z, y, ny)
                        verts[vPtr++] = x; verts[vPtr++] = y; verts[vPtr++] = z
                        verts[vPtr++] = nx; verts[vPtr++] = ny; verts[vPtr++] = nz
                        verts[vPtr++] = r; verts[vPtr++] = g; verts[vPtr++] = b
                    }
                }

                var iPtr = 0
                for (ix in 0 until steps) {
                    for (iz in 0 until steps) {
                        val a = ix * (steps + 1) + iz
                        val b = a + 1
                        val c = (ix + 1) * (steps + 1) + iz + 1
                        val d = (ix + 1) * (steps + 1) + iz
                        inds[iPtr++] = a; inds[iPtr++] = b; inds[iPtr++] = c
                        inds[iPtr++] = a; inds[iPtr++] = c; inds[iPtr++] = d
                    }
                }

                val cx = minX + chunkSize * 0.5f
                val cz = minZ + chunkSize * 0.5f
                val entity = store.createMeshEntity(
                    verticesPosNormColor = verts,
                    indices = inds,
                    material = terrainMat,
                    boundsCenter = floatArrayOf(cx, (minY + maxY) * 0.5f, cz),
                    boundsHalf = floatArrayOf(chunkSize * 0.5f, ((maxY - minY) * 0.5f).coerceAtLeast(1f), chunkSize * 0.5f),
                    castShadow = false,
                    receiveShadow = true
                )
                scene.addEntity(entity)
            }
        }

        // Monumental Enterable Sci-Fi Pyramid (Heliopolis Vault)
        val pyrBuilder = MeshBuilder(1200)
        val b = 36f; val top = 4.2f; val h = 48f
        val px = WorldConstants.PYRAMID_CX; val py = 1.2f; val pz = WorldConstants.PYRAMID_CZ
        pyrBuilder.addQuad(px + b, py, pz - b, px - b, py, pz - b, px - top, py + h, pz - top, px + top, py + h, pz - top, 0.36f, 0.34f, 0.40f)
        pyrBuilder.addQuad(px + b, py, pz + b, px + b, py, pz - b, px + top, py + h, pz - top, px + top, py + h, pz + top, 0.38f, 0.36f, 0.42f)
        pyrBuilder.addQuad(px - b, py, pz - b, px - b, py, pz + b, px - top, py + h, pz + top, px - top, py + h, pz - top, 0.34f, 0.32f, 0.38f)
        pyrBuilder.addQuad(px - 27f, py + 11f, pz + 27.7f, px + 27f, py + 11f, pz + 27.7f, px + top, py + h, pz + top, px - top, py + h, pz + top, 0.37f, 0.35f, 0.41f)
        pyrBuilder.addQuad(px - b, py, pz + b, px - 6.8f, py, pz + b, px - 6.8f, py + 11f, pz + 27.7f, px - 27f, py + 11f, pz + 27.7f, 0.37f, 0.35f, 0.41f)
        pyrBuilder.addQuad(px + 6.8f, py, pz + b, px + b, py, pz + b, px + 27f, py + 11f, pz + 27.7f, px + 6.8f, py + 11f, pz + 27.7f, 0.37f, 0.35f, 0.41f)

        val pyrMat = store.createPbrMaterial(metallic = 0.42f, roughness = 0.52f)
        val (pVerts, pInds) = pyrBuilder.exportPosNormColor()
        val pyrEntity = store.createMeshEntity(
            verticesPosNormColor = pVerts,
            indices = pInds,
            material = pyrMat,
            boundsCenter = floatArrayOf(px, py + h * 0.5f, pz),
            boundsHalf = floatArrayOf(40f, 26f, 40f),
            castShadow = true,
            receiveShadow = true
        )
        scene.addEntity(pyrEntity)
    }

    private fun buildProjectileGrenadeAndMarkerMeshes() {
        val boltBuilder = MeshBuilder(48).apply {
            addBox(0f, 0f, 0f, 0.18f, 0.18f, 1.25f, 1.0f, 1.0f, 1.0f)
        }
        val (bVerts, bInds) = boltBuilder.exportPosNormColor()
        boltMatCarbine = store.createPbrMaterial(unlit = true, baseR = 0.22f, baseG = 0.94f, baseB = 1.0f)
        boltMatScatter = store.createPbrMaterial(unlit = true, baseR = 1.0f, baseG = 0.60f, baseB = 0.14f)
        boltMatRail = store.createPbrMaterial(unlit = true, baseR = 0.36f, baseG = 1.0f, baseB = 0.62f)
        boltMatEnemy = store.createPbrMaterial(unlit = true, baseR = 1.0f, baseG = 0.22f, baseB = 0.20f)
        for (i in projectileEntities.indices) {
            projectileEntities[i] = store.createMeshEntity(
                bVerts, bInds, boltMatCarbine,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(0.8f, 0.8f, 0.8f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(projectileEntities[i])
            store.setEntityTransform(projectileEntities[i], 0f, -500f, 0f, 0f)
        }

        val grenBuilder = MeshBuilder(48).apply {
            addSphere(0f, 0f, 0f, 0.28f, 6, 8, 1.0f, 1.0f, 1.0f)
        }
        val (gVerts, gInds) = grenBuilder.exportPosNormColor()
        val grenMat = store.createPbrMaterial(unlit = true, baseR = 1.0f, baseG = 0.56f, baseB = 0.14f)
        for (i in grenadeEntities.indices) {
            grenadeEntities[i] = store.createMeshEntity(
                gVerts, gInds, grenMat,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(0.5f, 0.5f, 0.5f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(grenadeEntities[i])
            store.setEntityTransform(grenadeEntities[i], 0f, -500f, 0f, 0f)
        }

        val fxBuilder = MeshBuilder(48).apply {
            addSphere(0f, 0f, 0f, 1f, 6, 8, 1.0f, 1.0f, 1.0f)
        }
        val (fVerts, fInds) = fxBuilder.exportPosNormColor()
        fxMatFireCore = store.createPbrMaterial(unlit = true, baseR = 1.0f, baseG = 0.94f, baseB = 0.52f)
        fxMatFireBurst = store.createPbrMaterial(unlit = true, baseR = 1.0f, baseG = 0.44f, baseB = 0.08f)
        fxMatSpark = store.createPbrMaterial(unlit = true, baseR = 1.0f, baseG = 0.82f, baseB = 0.28f)
        fxMatWeather = store.createPbrMaterial(unlit = true, baseR = 0.80f, baseG = 0.88f, baseB = 0.98f)
        for (i in particleEntities.indices) {
            particleEntities[i] = store.createMeshEntity(
                fVerts, fInds, fxMatFireBurst,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(1.2f, 1.2f, 1.2f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(particleEntities[i])
            store.setEntityTransform(particleEntities[i], 0f, -500f, 0f, 0f)
        }

        // Warm fire-illuminated explosion smoke / dust puffs (never pitch black!)
        val smokeBuilder = MeshBuilder(48).apply {
            addSphere(0f, 0f, 0f, 1f, 5, 7, 1.0f, 1.0f, 1.0f)
        }
        val (sVerts, sInds) = smokeBuilder.exportPosNormColor()
        val smokeMat = store.createPbrMaterial(unlit = true, baseR = 0.52f, baseG = 0.46f, baseB = 0.42f)
        for (i in smokeParticleEntities.indices) {
            smokeParticleEntities[i] = store.createMeshEntity(
                sVerts, sInds, smokeMat,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(1.2f, 1.2f, 1.2f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(smokeParticleEntities[i])
            store.setEntityTransform(smokeParticleEntities[i], 0f, -500f, 0f, 0f)
        }

        val blueBuilder = MeshBuilder(48).apply { addSphere(0f, 0f, 0f, 0.16f, 4, 6, 1.0f, 1.0f, 1.0f) }
        val (blV, blI) = blueBuilder.exportPosNormColor()
        val blueMat = store.createPbrMaterial(unlit = true, baseR = 0.18f, baseG = 0.92f, baseB = 1.0f)

        val redBuilder = MeshBuilder(48).apply { addSphere(0f, 0f, 0f, 0.16f, 4, 6, 1.0f, 1.0f, 1.0f) }
        val (rdV, rdI) = redBuilder.exportPosNormColor()
        val redMat = store.createPbrMaterial(unlit = true, baseR = 1.0f, baseG = 0.25f, baseB = 0.28f)

        for (i in 0 until 14) {
            blueTeamMarkers[i] = store.createMeshEntity(blV, blI, blueMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.3f, 0.3f, 0.3f))
            redTeamMarkers[i] = store.createMeshEntity(rdV, rdI, redMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.3f, 0.3f, 0.3f))
            scene.addEntity(blueTeamMarkers[i])
            scene.addEntity(redTeamMarkers[i])
            store.setEntityTransform(blueTeamMarkers[i], 0f, -500f, 0f, 0f)
            store.setEntityTransform(redTeamMarkers[i], 0f, -500f, 0f, 0f)
        }
    }

    fun syncFrame(dt: Float) {
        frameParity = (frameParity + 1) and 1
        val t = simulation.worldTimeSec
        val desiredSkin = simulation.settings.operativeSkin
        if (desiredSkin != activeSkin) {
            activeSkin = desiredSkin
            val hiddenHandle = if (activeSkin == OperativeSkin.CYBER) soldierPlayer else cyberPlayer
            store.setEntityTransform(hiddenHandle.rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
        }

        // 1. Update Active Player Character, Procedural Shooting/Jump/Breathing & Real 3D Weapon Socket
        val playerHandle = if (activeSkin == OperativeSkin.CYBER) cyberPlayer else soldierPlayer
        val isLobby = simulation.isLobbyPreview
        if (!isLobby && !simulation.matchManager.playerAlive) {
            store.setEntityTransform(playerHandle.rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
            hideAllEquippedGuns()
        } else {
            val speedSq = simulation.playerVx * simulation.playerVx + simulation.playerVz * simulation.playerVz
            val isShootingOrAiming = !isLobby && (simulation.input.firing || simulation.shootStanceTimer > 0f || simulation.input.aiming)
            val animClips = when {
                isLobby -> if (activeSkin == OperativeSkin.CYBER) {
                    listOf("Idle_Gun_Pointing", "Idle_Neutral", "Idle")
                } else {
                    listOf("Idle")
                }
                activeSkin == OperativeSkin.CYBER -> when {
                    isShootingOrAiming && speedSq > 2f -> listOf("Run_Shoot", "Run")
                    simulation.input.firing -> listOf("Idle_Gun_Shoot", "Gun_Shoot", "Idle_Gun_Pointing")
                    isShootingOrAiming -> listOf("Idle_Gun_Pointing", "Idle_Neutral")
                    speedSq > 95f -> listOf("Run", "Walk")
                    speedSq > 1.5f -> listOf("Walk", "Run")
                    else -> listOf("Idle_Gun_Pointing", "Idle_Neutral", "Idle")
                }
                else -> when {
                    speedSq > 95f -> listOf("Run", "Walk")
                    speedSq > 1.5f -> listOf("Walk", "Run")
                    else -> listOf("Idle")
                }
            }
            val modelYawOffset = if (activeSkin == OperativeSkin.SOLDIER) 180f else 0f
            val crouchScale = if (!isLobby && simulation.input.crouching) 0.78f else 1.0f
            val yawToRender = if (isLobby) simulation.lobbyYawDeg else simulation.playerYawDeg

            val isStill = isLobby || (speedSq < 1.2f && simulation.isGrounded)
            val breathAmt = if (isStill) 1.0f else 0.15f
            val aimWeight = when {
                isLobby -> 0f
                isShootingOrAiming -> (simulation.shootStanceTimer / 0.35f).coerceIn(0f, 1f).coerceAtLeast(if (simulation.input.aiming) 1f else 0f)
                else -> 0f
            }
            val jumpKnee = if (isLobby) 0f else simulation.jumpAirBlend

            playerHandle.updateAnimation(
                clipKeywords = animClips,
                dt = dt,
                speedMultiplier = if (!isLobby && speedSq > 95f) 1.25f else 1.0f,
                breathPhase = t * 2.3f,
                breathAmount = breathAmt,
                aimStanceWeight = aimWeight,
                recoilAmount = if (isLobby) 0f else simulation.recoilAmount,
                jumpKneeWeight = jumpKnee
            )
            store.setEntityTransform(
                rootEntity = playerHandle.rootEntity,
                x = simulation.playerX,
                y = simulation.playerY + playerHandle.groundOffsetY * crouchScale,
                z = simulation.playerZ,
                rotYDeg = yawToRender + modelYawOffset,
                scale = playerHandle.baseScale * crouchScale,
                centerOffsetX = playerHandle.centerOffsetX * crouchScale,
                centerOffsetZ = playerHandle.centerOffsetZ * crouchScale
            )

            syncEquippedGunToHand(playerHandle, yawToRender, aimWeight, crouchScale)
        }

        // Mode transition cleanup: park unused outdoor or lab dynamic entities ONCE instead of every frame
        if (wasLobbyMode != isLobby) {
            wasLobbyMode = isLobby
            if (isLobby) {
                for (i in simulation.bots.indices) {
                    val h = botHandles[i] ?: continue
                    if (prevBotVisible[i]) {
                        prevBotVisible[i] = false
                        store.setEntityTransform(h.rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
                        store.setEntityTransform(blueTeamMarkers[i], 0f, -500f, 0f, 0f)
                        store.setEntityTransform(redTeamMarkers[i], 0f, -500f, 0f, 0f)
                    }
                }
                for ((_, inst) in pickupHandles) store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                for ((_, inst) in objectiveBeaconHandles) store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                for ((_, inst) in vehicleHandles) store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                for (i in 0 until (droneHandles.size - 1).coerceAtLeast(0)) {
                    store.setEntityTransform(droneHandles[i].rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
                }
                for ((_, inst) in aircraftHandles) store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                for (h in birdHandles) store.setEntityTransform(h.rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
                for (i in projectileEntities.indices) {
                    if (prevProjActive[i]) {
                        prevProjActive[i] = false
                        store.setEntityTransform(projectileEntities[i], 0f, -500f, 0f, 0f)
                    }
                }
                for (i in grenadeEntities.indices) {
                    if (prevGrenActive[i]) {
                        prevGrenActive[i] = false
                        store.setEntityTransform(grenadeEntities[i], 0f, -500f, 0f, 0f)
                    }
                }
            } else {
                // Hide the Lab inspection drone once when deploying out to the combat arena
                if (droneHandles.isNotEmpty()) {
                    store.setEntityTransform(droneHandles.last().rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
                }
            }
        }

        if (isLobby) {
            // In Lobby, only animate the Lab inspection drone + active particles (zero outdoor world matrix overhead)
            val labDroneIdx = (droneHandles.size - 1).coerceAtLeast(0)
            if (labDroneIdx < droneHandles.size && labDroneIdx < simulation.drones.size) {
                val d = simulation.drones[labDroneIdx]
                val handle = droneHandles[labDroneIdx]
                val x = d.centerX + cos(d.angle) * d.radius
                val z = d.centerZ + sin(d.angle) * d.radius
                val y = d.altitude + sin(t * 2.4f + d.angle) * 0.6f
                val yaw = Math.toDegrees((-d.angle).toDouble()).toFloat()
                handle.updateAnimation(listOf("Walk", "Idle", "Run"), dt)
                store.setEntityTransform(handle.rootEntity, x, y + handle.groundOffsetY, z, yaw, scale = handle.baseScale)
            }
            syncParticlePools()
            return
        }

        // 2. Update Bots + Upright Idle Animation + Distance-Culled Updates + Team Indicators
        val camX = simulation.camX
        val camZ = simulation.camZ
        for (i in simulation.bots.indices) {
            val bot = simulation.bots[i]
            val handle = botHandles[i] ?: continue
            val visible = bot.active && (bot.alive || bot.deathTimer <= 1.5f)
            if (!visible) {
                if (prevBotVisible[i]) {
                    prevBotVisible[i] = false
                    botInitialized[i] = false
                    store.setEntityTransform(handle.rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
                    store.setEntityTransform(blueTeamMarkers[i], 0f, -500f, 0f, 0f)
                    store.setEntityTransform(redTeamMarkers[i], 0f, -500f, 0f, 0f)
                }
                continue
            }
            prevBotVisible[i] = true

            val dxC = bot.x - camX
            val dzC = bot.z - camZ
            val distSq = dxC * dxC + dzC * dzC
            val animateThisFrame = !botInitialized[i] || distSq < 56f * 56f || (distSq < 110f * 110f && frameParity == 0)
            botInitialized[i] = true

            if (!bot.alive) {
                if (animateThisFrame) {
                    handle.updateAnimation(
                        clipKeywords = listOf("Death", "Dead", "Die", "Idle"),
                        dt = dt,
                        playbackMode = AnimPlaybackMode.CLAMP_ONCE
                    )
                }
                store.setEntityTransform(
                    rootEntity = handle.rootEntity,
                    x = bot.x,
                    y = bot.y + handle.groundOffsetY * 0.08f,
                    z = bot.z,
                    rotYDeg = bot.yawDeg,
                    scale = handle.baseScale,
                    centerOffsetX = handle.centerOffsetX,
                    centerOffsetZ = handle.centerOffsetZ
                )
                store.setEntityTransform(blueTeamMarkers[i], 0f, -500f, 0f, 0f)
                store.setEntityTransform(redTeamMarkers[i], 0f, -500f, 0f, 0f)
                continue
            }

            if (animateThisFrame) {
                val isShooting = bot.fireTimer < 0.28f && bot.hasVisualTarget
                val (clips, mode) = when {
                    isShooting -> listOf("Shoot", "Attack", "Idle") to AnimPlaybackMode.PING_PONG_HALF
                    !bot.isMoving -> listOf("Idle", "Walk") to AnimPlaybackMode.PING_PONG_HALF
                    else -> listOf("Walk", "Run", "Idle") to AnimPlaybackMode.LOOP
                }
                handle.updateAnimation(
                    clipKeywords = clips,
                    dt = if (distSq < 56f * 56f) dt else dt * 2f,
                    playbackMode = mode
                )
            }
            val droneHoverY = if (i % 5 != 4 && i % 3 == 1) 1.15f else 0f
            store.setEntityTransform(
                rootEntity = handle.rootEntity,
                x = bot.x,
                y = bot.y + handle.groundOffsetY + droneHoverY,
                z = bot.z,
                rotYDeg = bot.yawDeg,
                scale = handle.baseScale,
                centerOffsetX = handle.centerOffsetX,
                centerOffsetZ = handle.centerOffsetZ
            )

            val markerY = bot.y + droneHoverY + if (bot.archetype == BotArchetype.HEAVY) 3.7f else 2.45f
            if (bot.team == TeamSide.BLUE) {
                store.setEntityTransform(blueTeamMarkers[i], bot.x, markerY, bot.z, 0f)
                store.setEntityTransform(redTeamMarkers[i], 0f, -500f, 0f, 0f)
            } else {
                store.setEntityTransform(redTeamMarkers[i], bot.x, markerY, bot.z, 0f)
                store.setEntityTransform(blueTeamMarkers[i], 0f, -500f, 0f, 0f)
            }
        }

        // 3. Pickups & Objective Zone Beacons
        for (i in pickupHandles.indices) {
            val sp = simulation.supplyPickups[i]
            val (tpl, inst) = pickupHandles[i]
            if (!sp.available) {
                store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
            } else {
                val gy = TerrainSampler.getGroundHeight(sp.x, sp.z) + 0.35f + sin(t * 2.5f + i) * 0.14f
                store.setEntityTransform(inst.root, sp.x, gy + tpl.groundOffsetY, sp.z, rotYDeg = (t * 65f) % 360f, scale = tpl.baseScale)
            }
        }

        for (i in objectiveBeaconHandles.indices) {
            val z = simulation.matchManager.zones.getOrNull(i)
            val (tpl, inst) = objectiveBeaconHandles[i]
            if (z == null || !z.active) {
                store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
            } else {
                val gy = TerrainSampler.getGroundHeight(z.x, z.z)
                store.setEntityTransform(inst.root, z.x, gy + tpl.groundOffsetY, z.z, rotYDeg = (t * 22f) % 360f, scale = tpl.baseScale)
            }
        }

        // 4. Living World: Destructible Solid Vehicles, Outdoor Drones, Gunships & Soaring Birds
        for (i in vehicleHandles.indices) {
            if (i >= simulation.vehicles.size) break
            val v = simulation.vehicles[i]
            val (tpl, inst) = vehicleHandles[i]
            if (!v.alive) {
                store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                continue
            }
            val vx = if (v.isStatic) v.fixedCoord else if (v.laneAxisX) v.pos else v.fixedCoord
            val vz = if (v.isStatic) v.pos else if (v.laneAxisX) v.fixedCoord else v.pos
            val vy = TerrainSampler.getGroundHeight(vx, vz)
            val rotY = if (v.isStatic) v.staticRotY else if (v.laneAxisX) (if (v.dir > 0) 90f else 270f) else (if (v.dir > 0) 0f else 180f)
            store.setEntityTransform(inst.root, vx, vy + tpl.groundOffsetY, vz, rotY, scale = tpl.baseScale, centerOffsetX = tpl.centerOffsetX, centerOffsetZ = tpl.centerOffsetZ)
        }

        val outdoorDroneLimit = (droneHandles.size - 1).coerceAtLeast(0)
        for (i in 0 until outdoorDroneLimit) {
            if (i >= simulation.drones.size) break
            val d = simulation.drones[i]
            val handle = droneHandles[i]
            val x = d.centerX + cos(d.angle) * d.radius
            val z = d.centerZ + sin(d.angle) * d.radius
            val y = d.altitude + sin(t * 2.4f + d.angle) * 0.9f
            val yaw = Math.toDegrees((-d.angle).toDouble()).toFloat()
            val dxC = x - camX; val dzC = z - camZ
            if (dxC * dxC + dzC * dzC < 75f * 75f && frameParity == (i and 1)) {
                handle.updateAnimation(listOf("Walk", "Idle", "Run"), dt * 2f)
            }
            store.setEntityTransform(handle.rootEntity, x, y + handle.groundOffsetY, z, yaw, scale = handle.baseScale)
        }

        for (i in aircraftHandles.indices) {
            if (i >= simulation.helicopters.size) break
            val h = simulation.helicopters[i]
            val (tpl, inst) = aircraftHandles[i]
            if (!h.alive) {
                store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                continue
            }
            val x = h.centerX + cos(h.angle) * h.radius
            val z = h.centerZ + sin(h.angle) * h.radius
            val y = h.altitude + sin(t * 1.5f + h.angle) * 1.4f
            val yaw = Math.toDegrees((-h.angle + if (h.speed > 0) 0.0 else Math.PI)).toFloat()
            store.setEntityTransform(inst.root, x, y, z, yaw, rotXDeg = 4f, scale = tpl.baseScale)
        }

        for (i in birdHandles.indices) {
            if (i >= simulation.birds.size) break
            val b = simulation.birds[i]
            val handle = birdHandles[i]
            val x = b.centerX + cos(b.angle) * b.radius
            val z = b.centerZ + sin(b.angle) * b.radius
            val y = b.altitude + sin(b.flapPhase * 0.35f) * 1.2f
            val yaw = Math.toDegrees((-b.angle).toDouble()).toFloat()
            val dxC = x - camX; val dzC = z - camZ
            if (dxC * dxC + dzC * dzC < 75f * 75f && frameParity == (i and 1)) {
                handle.updateAnimation(listOf("storkFly", "Fly"), dt * 2f, speedMultiplier = 1.2f)
            }
            store.setEntityTransform(handle.rootEntity, x, y, z, yaw, scale = handle.baseScale)
        }

        // 5. Glowing Projectiles, Grenades & Fiery FX Particles
        val rm = engine.renderableManager
        for (i in simulation.projectiles.indices) {
            val p = simulation.projectiles[i]
            if (p.active) {
                prevProjActive[i] = true
                val targetKind = when {
                    p.shooterId != -1 && p.shooterTeam != TeamSide.BLUE -> 3
                    p.weaponType == WeaponType.PLASMA_SCATTER -> 1
                    p.weaponType == WeaponType.RAIL_LANCE -> 2
                    else -> 0
                }
                if (projMatKind[i] != targetKind) {
                    projMatKind[i] = targetKind
                    val ri = rm.getInstance(projectileEntities[i])
                    if (ri != 0) {
                        val mat = when (targetKind) {
                            1 -> boltMatScatter
                            2 -> boltMatRail
                            3 -> boltMatEnemy
                            else -> boltMatCarbine
                        }
                        rm.setMaterialInstanceAt(ri, 0, mat)
                    }
                }
                store.setEntityTransform(projectileEntities[i], p.x, p.y, p.z, p.yawDeg, p.pitchDeg)
            } else if (prevProjActive[i]) {
                prevProjActive[i] = false
                store.setEntityTransform(projectileEntities[i], 0f, -500f, 0f, 0f)
            }
        }
        for (i in simulation.grenades.indices) {
            val g = simulation.grenades[i]
            if (g.active) {
                prevGrenActive[i] = true
                store.setEntityTransform(grenadeEntities[i], g.x, g.y, g.z, (t * 240f) % 360f, (t * 180f) % 360f)
            } else if (prevGrenActive[i]) {
                prevGrenActive[i] = false
                store.setEntityTransform(grenadeEntities[i], 0f, -500f, 0f, 0f)
            }
        }
        syncParticlePools()
    }

    private fun syncParticlePools() {
        val rm = engine.renderableManager
        for (i in simulation.particles.indices) {
            val fx = simulation.particles[i]
            if (!fx.active) {
                if (prevPartActive[i]) {
                    prevPartActive[i] = false
                    store.setEntityTransform(particleEntities[i], 0f, -500f, 0f, 0f)
                }
                if (prevSmokeActive[i]) {
                    prevSmokeActive[i] = false
                    store.setEntityTransform(smokeParticleEntities[i], 0f, -500f, 0f, 0f)
                }
            } else if (fx.isSmoke || fx.fxKind == 2) {
                val progress = 1f - (fx.life / fx.maxLife).coerceIn(0f, 1f)
                val s = fx.size * (0.65f + progress * 1.45f) * (1f - progress * 0.45f)
                prevSmokeActive[i] = true
                store.setEntityTransform(smokeParticleEntities[i], fx.x, fx.y, fx.z, 0f, scale = s)
                if (prevPartActive[i]) {
                    prevPartActive[i] = false
                    store.setEntityTransform(particleEntities[i], 0f, -500f, 0f, 0f)
                }
            } else {
                val progress = 1f - (fx.life / fx.maxLife).coerceIn(0f, 1f)
                val targetKind: Int
                val s: Float
                when (fx.fxKind) {
                    1 -> { // Fiery Explosion Core -> Blazing Orange Flame Plume
                        targetKind = if (progress < 0.36f) 0 else 1
                        s = fx.size * (0.55f + progress * 1.45f) * (1f - progress * 0.35f)
                    }
                    3 -> { // Weather streak
                        targetKind = 3
                        s = fx.size
                    }
                    else -> { // Muzzle flash / spark
                        targetKind = 2
                        s = fx.size * (fx.life / fx.maxLife).coerceIn(0.25f, 1f)
                    }
                }
                if (partMatKind[i] != targetKind) {
                    partMatKind[i] = targetKind
                    val ri = rm.getInstance(particleEntities[i])
                    if (ri != 0) {
                        val mat = when (targetKind) {
                            0 -> fxMatFireCore
                            1 -> fxMatFireBurst
                            3 -> fxMatWeather
                            else -> fxMatSpark
                        }
                        rm.setMaterialInstanceAt(ri, 0, mat)
                    }
                }
                prevPartActive[i] = true
                store.setEntityTransform(particleEntities[i], fx.x, fx.y, fx.z, 0f, scale = s)
                if (prevSmokeActive[i]) {
                    prevSmokeActive[i] = false
                    store.setEntityTransform(smokeParticleEntities[i], 0f, -500f, 0f, 0f)
                }
            }
        }
    }

    private fun hideAllEquippedGuns() {
        store.setEntityTransform(gunCarbineHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        store.setEntityTransform(gunSmgHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        store.setEntityTransform(gunRailHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
    }

    private fun syncEquippedGunToHand(
        playerHandle: AnimatedModelHandle,
        yawDeg: Float,
        aimWeight: Float,
        crouchScale: Float
    ) {
        val activeGun = when (simulation.currentWeapon) {
            WeaponType.PULSE_CARBINE -> gunCarbineHand
            WeaponType.PLASMA_SCATTER -> gunSmgHand
            WeaponType.RAIL_LANCE -> gunRailHand
        }
        if (activeGun !== gunCarbineHand) store.setEntityTransform(gunCarbineHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        if (activeGun !== gunSmgHand) store.setEntityTransform(gunSmgHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        if (activeGun !== gunRailHand) store.setEntityTransform(gunRailHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)

        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val fwdX = sin(yawRad); val fwdZ = cos(yawRad)
        val rightX = -cos(yawRad); val rightZ = sin(yawRad)

        val handPos = playerHandle.getHandWorldPosition()
        val gx = handPos?.first ?: (simulation.playerX + rightX * 0.28f + fwdX * (0.24f + aimWeight * 0.22f))
        val gy = handPos?.second ?: (simulation.playerY + (1.05f + aimWeight * 0.34f) * crouchScale)
        val gz = handPos?.third ?: (simulation.playerZ + rightZ * 0.28f + fwdZ * (0.24f + aimWeight * 0.22f))

        val pitchKick = -simulation.recoilAmount * 14f - (if (aimWeight > 0.2f) simulation.cameraPitchDeg * 0.35f else 0f)
        val (tpl, inst) = activeGun
        store.setEntityTransform(
            rootEntity = inst.root,
            x = gx + fwdX * 0.18f,
            y = gy + 0.03f,
            z = gz + fwdZ * 0.18f,
            rotYDeg = yawDeg + 90f,
            rotXDeg = pitchKick,
            scale = tpl.baseScale
        )

        // Exact gun barrel tip in world space so bullets & muzzle fire originate straight out of the 3D weapon
        val barrelLen = when (simulation.currentWeapon) {
            WeaponType.RAIL_LANCE -> 0.72f
            WeaponType.PLASMA_SCATTER -> 0.50f
            WeaponType.PULSE_CARBINE -> 0.58f
        }
        simulation.barrelTipX = gx + fwdX * barrelLen
        simulation.barrelTipY = gy + 0.06f
        simulation.barrelTipZ = gz + fwdZ * barrelLen
        simulation.hasBarrelTip = true
    }

    private fun sampleTerrainColor(x: Float, z: Float, y: Float, ny: Float): Triple<Float, Float, Float> {
        if (y > 10f || ny < 0.82f) return Triple(0.42f, 0.39f, 0.36f)
        if (TerrainSampler.isMetropolisRoad(x, z) || TerrainSampler.isDesertHighway(x, z)) {
            val stripe = (abs(x) < 0.35f || abs(x - 48f) < 0.35f || abs(x + 48f) < 0.35f ||
                abs(z) < 0.35f || abs(z - 48f) < 0.35f || abs(z + 48f) < 0.35f ||
                abs(z - 115f) < 0.35f || abs(x - 65f) < 0.35f)
            return if (stripe && ((x.toInt() + z.toInt()) and 3) == 0) {
                Triple(0.32f, 0.90f, 1.0f)
            } else {
                Triple(0.24f, 0.27f, 0.33f)
            }
        }
        return when (TerrainSampler.classifySector(x, z)) {
            WorldSector.METROPOLIS -> {
                val isPark = (x in -38f..-10f && z in -38f..-10f) || (x in 12f..36f && z in 12f..36f)
                if (isPark) Triple(0.26f, 0.56f, 0.32f) else Triple(0.38f, 0.42f, 0.48f)
            }
            WorldSector.PYRAMID -> {
                val dxP = abs(x - WorldConstants.PYRAMID_CX)
                val dzP = abs(z - WorldConstants.PYRAMID_CZ)
                if (dxP < 18f && dzP < 18f) {
                    if (abs(max(dxP, dzP) - 9f) < 1.1f) Triple(0.25f, 0.92f, 1.0f)
                    else Triple(0.32f, 0.35f, 0.42f)
                } else Triple(0.84f, 0.69f, 0.49f)
            }
            WorldSector.DESERT -> Triple(0.85f, 0.70f, 0.50f)
            WorldSector.INDUSTRIAL -> {
                val inPad = x in -132f..-98f && z in 98f..132f
                if (inPad && abs(sqrt((x + 115f) * (x + 115f) + (z - 115f) * (z - 115f)) - 13f) < 1.1f) {
                    Triple(0.98f, 0.72f, 0.22f)
                } else Triple(0.40f, 0.43f, 0.48f)
            }
        }
    }

    fun destroy() {
        store.destroy()
    }
}
