package com.example.game.engine

import android.content.Context
import com.example.game.model.GameMode
import com.example.game.model.OperativeSkin
import com.example.game.model.PickupType
import com.example.game.model.TeamSide
import com.example.game.model.WeaponType
import com.example.game.model.WorldSector
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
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

    // Real 3D equipped weapons in player's hand (6 sci-fi guns!)
    private lateinit var gunCarbineHand: Pair<LoadedModelTemplate, FilamentInstance>
    private lateinit var gunSmgHand: Pair<LoadedModelTemplate, FilamentInstance>
    private lateinit var gunRailHand: Pair<LoadedModelTemplate, FilamentInstance>
    private lateinit var gunLaserHand: Pair<LoadedModelTemplate, FilamentInstance>
    private lateinit var gunCryoHand: Pair<LoadedModelTemplate, FilamentInstance>
    private lateinit var gunNovaHand: Pair<LoadedModelTemplate, FilamentInstance>

    // Bot instances mapped directly to simulation.bots[0..13]
    private val botHandles = arrayOfNulls<AnimatedModelHandle>(14)
    private val blueTeamMarkers = IntArray(14)
    private val redTeamMarkers = IntArray(14)
    private val botNightHeadlampOrbs = IntArray(14)
    private var playerNightHeadlampOrb = 0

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
    private val sparkEntities = IntArray(96)
    private val smokeParticleEntities = IntArray(96)
    private val shockwaveEntities = IntArray(8)
    private val debrisEntities = IntArray(24)
    private val prevProjActive = BooleanArray(72)
    private val prevGrenActive = BooleanArray(12)
    private val prevPartActive = BooleanArray(96)
    private val prevSparkActive = BooleanArray(96)
    private val prevSmokeActive = BooleanArray(96)
    private val prevShockActive = BooleanArray(8)
    private val prevDebrisActive = BooleanArray(24)
    private val projMatKind = IntArray(72) { -1 }
    private val partMatKind = IntArray(96) { -1 }
    private val prevBotVisible = BooleanArray(14) { true }
    private val botInitialized = BooleanArray(14)
    private var wasLobbyMode: Boolean? = null

    private lateinit var boltMatCarbine: MaterialInstance
    private lateinit var boltMatScatter: MaterialInstance
    private lateinit var boltMatRail: MaterialInstance
    private lateinit var boltMatLaser: MaterialInstance
    private lateinit var boltMatCryo: MaterialInstance
    private lateinit var boltMatNova: MaterialInstance
    private lateinit var boltMatEnemy: MaterialInstance
    private lateinit var fxMatFireFlash: MaterialInstance
    private lateinit var fxMatFireCore: MaterialInstance
    private lateinit var fxMatFireBurst: MaterialInstance
    private lateinit var fxMatFireDeep: MaterialInstance
    private lateinit var fxMatSpark: MaterialInstance
    private lateinit var fxMatJetFlame: MaterialInstance
    private lateinit var fxMatWeather: MaterialInstance

    private var labHeliStandTopY = 0.88f
    private var labVehiclePadTopY = 0.44f
    private var metropolisHeliPadHeight = 0.47f
    private val worldCollidersRef = ArrayList<BoxCollider>()
    private val stagedColliders = ArrayList<BoxCollider>()
    private var parkedMetropolisGunship: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var parkedLabJet: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labVehicleTurntableBase: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labShowcaseRover: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labShowcaseSkimmer: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labShowcaseJet: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labArmoryCarbine: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labArmorySmg: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labArmoryRail: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labAnimatedTurret: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labAnimatedRadarA: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labAnimatedRadarB: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private var labCoreVessel: Pair<LoadedModelTemplate, FilamentInstance>? = null
    private val botTeamTinted = arrayOfNulls<TeamSide>(14)
    private val sectorEntities: Map<WorldSector, ArrayList<Int>> = WorldSector.entries.associateWith { ArrayList<Int>() }
    private val sectorVisibleState: MutableMap<WorldSector, Boolean> = WorldSector.entries.associateWith { false }.toMutableMap()
    private val lobbyOnlyEntities = ArrayList<Int>()
    private var lobbyVisible = true
    private var lastVisibilityKey: String? = null

    // Twin shoulder-mounted integrated armored dorsal jetpack + ion plasma shock-diamond plumes
    private var jetpackHousingEntity = 0
    private var thrusterNozzleL = 0
    private var thrusterNozzleR = 0
    private var thrusterOuterL = 0
    private var thrusterOuterR = 0
    private var thrusterCoreL = 0
    private var thrusterCoreR = 0

    // Animated Lobby Launch Blast Door + Glowing Tunnel + Tank Turntable Base + Lively Holograms
    private var lobbyDoorLeftEntity = 0
    private var lobbyDoorRightEntity = 0
    private var labTankPedestalEntity = 0
    private var lobbyHoloGlobeEntity = 0
    private var lobbyHoloRingAEntity = 0
    private var lobbyHoloRingBEntity = 0
    private val lobbyDataBarEntities = ArrayList<Int>()
    private var lobbyTankScanRingEntity = 0
    private var lobbyJetScanRingEntity = 0
    private var lobbySkimmerGlowEntity = 0
    private var lobbySkimmerPlumeL = 0
    private var lobbySkimmerPlumeR = 0
    private var lobbyJetPlumeL = 0
    private var lobbyJetPlumeR = 0

    // Live rear thruster exhaust plumes for combat vehicles (skimmers/tankers) and flying jets
    private val vehThrusterEntities = ArrayList<Int>()
    private val aircraftThrusterEntities = ArrayList<Int>()

    // Hovering Medkit Repair Bot + pulsing scan cone/ring + player torch beam + pickup glow rings
    private var medkitBotEntity = 0
    private var medkitScanConeEntity = 0
    private var medkitScanRingEntity = 0
    private var playerTorchBeamEntity = 0
    private val pickupGlowRings = ArrayList<Int>()
    private lateinit var pickupMatHealth: MaterialInstance
    private lateinit var pickupMatGrenade: MaterialInstance
    private lateinit var pickupMatAmmo: MaterialInstance

    // Battle Royale 3D shrinking safe-zone storm barrier
    private var brZoneWallEntity = 0

    // Interactive sliding blast doors & glowing emerald jump/boost pads
    private val doorLeftEntities = ArrayList<Int>()
    private val doorRightEntities = ArrayList<Int>()
    private val boostPadHandles = ArrayList<Pair<LoadedModelTemplate, FilamentInstance>>()
    private val boostPadRingEntities = ArrayList<Int>()

    private var arenaLoadStep = 0
    val isArenaLoaded: Boolean get() = arenaLoadStep >= 5

    private var frameParity = 0

    init {
        buildSciFiLabWarehouse()

        // Load Player Characters (hide sword node on cyber_char so weapons fire from tactical guns only)
        val (cyberTpl, cyberInst) = store.loadInstanced(
            "models/cyber_char.glb", 1,
            targetHeightMeters = 1.9f,
            hideNodeKeywords = listOf("Sword"),
            centerFootOrigin = true,
            palette = AssetPalette.HERO_CYBER
        )
        val cInst = cyberInst[0] ?: throw IllegalStateException("Missing cyber_char instance")
        cyberPlayer = store.buildAnimatedHandle(cyberTpl, cInst, scene, isMixamoRig = false)

        val (solTpl, solInst) = store.loadInstanced(
            "models/soldier.glb", 1,
            targetHeightMeters = 1.9f,
            centerFootOrigin = true,
            palette = AssetPalette.HERO_SOLDIER
        )
        val sInst = solInst[0] ?: throw IllegalStateException("Missing soldier instance")
        soldierPlayer = store.buildAnimatedHandle(solTpl, sInst, scene, isMixamoRig = true)

        // Load 6 Real 3D Sci-Fi Equipped Guns (+ Interactive Rotating Weapons Lab Pedestal Displays)
        val (carbTpl, carbInsts) = store.loadInstanced("models/gun_carbine.glb", 2, targetLengthMeters = 0.88f, castShadows = false, palette = AssetPalette.WEAPON_CARBINE)
        val (smgTpl, smgInsts) = store.loadInstanced("models/gun_smg.glb", 2, targetLengthMeters = 0.76f, castShadows = false, palette = AssetPalette.WEAPON_SCATTER)
        val (railTpl, railInsts) = store.loadInstanced("models/gun_rail.glb", 2, targetLengthMeters = 1.05f, castShadows = false, palette = AssetPalette.WEAPON_RAIL)
        val (laserTpl, laserInsts) = store.loadInstanced("models/gun_carbine.glb", 1, targetLengthMeters = 0.96f, castShadows = false, palette = AssetPalette.WEAPON_LASER)
        val (cryoTpl, cryoInsts) = store.loadInstanced("models/gun_smg.glb", 1, targetLengthMeters = 0.82f, castShadows = false, palette = AssetPalette.WEAPON_CRYO)
        val (novaTpl, novaInsts) = store.loadInstanced("models/gun_rail.glb", 1, targetLengthMeters = 1.12f, castShadows = false, palette = AssetPalette.WEAPON_NOVA)

        carbInsts[0]?.let { scene.addEntities(it.entities); gunCarbineHand = carbTpl to it }
        smgInsts[0]?.let { scene.addEntities(it.entities); gunSmgHand = smgTpl to it }
        railInsts[0]?.let { scene.addEntities(it.entities); gunRailHand = railTpl to it }
        laserInsts[0]?.let { scene.addEntities(it.entities); gunLaserHand = laserTpl to it }
        cryoInsts[0]?.let { scene.addEntities(it.entities); gunCryoHand = cryoTpl to it }
        novaInsts[0]?.let { scene.addEntities(it.entities); gunNovaHand = novaTpl to it }

        carbInsts[1]?.let { store.addVisibleEntities(carbTpl, it, scene); labArmoryCarbine = carbTpl to it }
        smgInsts[1]?.let { store.addVisibleEntities(smgTpl, it, scene); labArmorySmg = smgTpl to it }
        railInsts[1]?.let { store.addVisibleEntities(railTpl, it, scene); labArmoryRail = railTpl to it }

        // Load Objective Zone Beacons (+ Lab back-left beacon)
        val lx = WorldSimulation.LAB_CENTER_X
        val lz = WorldSimulation.LAB_CENTER_Z
        val (beaconTpl, beaconInsts) = store.loadInstanced("models/scifi_teleporter.glb", 4, targetHeightMeters = 4.2f, castShadows = false, palette = AssetPalette.TELEPORTER)
        for (i in 0 until 3) {
            beaconInsts[i]?.let {
                scene.addEntities(it.entities)
                objectiveBeaconHandles.add(beaconTpl to it)
            }
        }
        beaconInsts[3]?.let {
            store.placeStaticInstance(beaconTpl, it, scene, lx - 15.8f, 0f, lz - 15.5f, extraScale = 1.0f)
        }

        // Expanded Sci-Fi Ground Fleet mapped 1:1 with simulation.vehicles:
        // indices 0..5 = 6 Interceptor Skimmers, 6..9 = 4 Heavy Armored Tankers, 10..15 = 6 Battle Tanks
        val (fighterTpl, fighterInsts) = store.loadInstanced("models/spaceship_fighter.glb", 16, targetLengthMeters = 11.2f)
        val (tankerTpl, tankerInsts) = store.loadInstanced("models/spaceship_heavy.glb", 4, targetLengthMeters = 6.2f)
        val (roverTpl, roverInsts) = store.loadInstanced("models/tank.glb", 7, targetLengthMeters = 5.4f, palette = AssetPalette.TANK_BAY)

        for (i in 0 until 6) {
            fighterInsts[i]?.let {
                scene.addEntities(it.entities)
                vehicleHandles.add(fighterTpl to it)
            }
        }
        for (i in 0 until 4) {
            tankerInsts[i]?.let {
                scene.addEntities(it.entities)
                vehicleHandles.add(tankerTpl to it)
            }
        }
        for (i in 0 until 6) {
            roverInsts[i]?.let {
                scene.addEntities(it.entities)
                vehicleHandles.add(roverTpl to it)
            }
        }
        roverInsts[6]?.let {
            store.addVisibleEntities(roverTpl, it, scene)
            labShowcaseRover = roverTpl to it
        }
        fighterInsts[6]?.let {
            store.addVisibleEntities(fighterTpl, it, scene)
            labShowcaseSkimmer = fighterTpl to it
        }

        // Flying patrol drones (last drone patrols the Lab hangar)
        val (patrolDroneTpl, patrolDroneInsts) = store.loadInstanced("models/enemy_drone.glb", 9, targetHeightMeters = 1.8f, castShadows = false)
        for (inst in patrolDroneInsts) {
            inst?.let {
                if (droneHandles.size < 8) store.tintBotTeamMaterials(it, isAlly = false)
                else store.tintBotTeamMaterials(it, isAlly = true)
                droneHandles.add(store.buildAnimatedHandle(patrolDroneTpl, it, scene))
            }
        }

        // Expanded overhead sci-fi jet squadron (6 flying + 1 rotatable Jet on Lab Helipad + 2 parked)
        for (i in 7 until 13) {
            fighterInsts[i]?.let {
                scene.addEntities(it.entities)
                aircraftHandles.add(fighterTpl to it)
            }
        }
        fighterInsts[13]?.let {
            store.addVisibleEntities(fighterTpl, it, scene)
            labShowcaseJet = fighterTpl to it
        }
        fighterInsts[14]?.let {
            parkedMetropolisGunship = fighterTpl to it
        }
        fighterInsts[15]?.let {
            parkedLabJet = fighterTpl to it
        }

        buildProjectileGrenadeAndMarkerMeshes()
    }

    fun stepArenaLoad() {
        when (arenaLoadStep) {
            0 -> buildTerrainChunks()
            1 -> loadCombatEntities()
            2 -> buildCityBuildingsAndCover(stagedColliders)
            3 -> buildCityRoadsAndLights(stagedColliders)
            4 -> buildBiomesNatureAndFinalize(stagedColliders)
            else -> return
        }
        arenaLoadStep++
    }

    fun ensureArenaLoaded() {
        while (!isArenaLoaded) {
            stepArenaLoad()
        }
    }

    private fun loadCombatEntities() {
        // Deploy humanoid mechs (cyber_char + soldier), heavy mechs, drones & droids across BOTH Blue & Red squads!
        var heavyCount = 0; var droneCount = 0; var cyberCount = 0; var soldierCount = 0; var droidCount = 0
        for (i in 0 until 14) {
            when {
                i % 5 == 4 -> heavyCount++
                i % 3 == 1 -> droneCount++
                i % 4 == 0 -> cyberCount++
                i % 4 == 2 -> soldierCount++
                else -> droidCount++
            }
        }
        val (droidTpl, droidInsts) = store.loadInstanced("models/enemy_droid.glb", droidCount.coerceAtLeast(1), targetHeightMeters = 2.05f)
        val (droneBotTpl, droneBotInsts) = store.loadInstanced("models/enemy_drone.glb", droneCount.coerceAtLeast(1), targetHeightMeters = 1.65f)
        val (mechTpl, mechInsts) = store.loadInstanced("models/enemy_mech.glb", heavyCount.coerceAtLeast(1), targetHeightMeters = 3.25f)
        val (cyberBotTpl, cyberBotInsts) = store.loadInstanced(
            "models/cyber_char.glb", cyberCount.coerceAtLeast(1),
            targetHeightMeters = 1.98f,
            hideNodeKeywords = listOf("Sword"),
            centerFootOrigin = true,
            palette = AssetPalette.HERO_CYBER
        )
        val (soldierBotTpl, soldierBotInsts) = store.loadInstanced(
            "models/soldier.glb", soldierCount.coerceAtLeast(1),
            targetHeightMeters = 1.95f,
            centerFootOrigin = true,
            palette = AssetPalette.HERO_SOLDIER
        )

        var dIdx = 0; var drIdx = 0; var mIdx = 0; var cIdx = 0; var sIdx = 0
        for (i in 0 until 14) {
            val handle = when {
                i % 5 == 4 && mIdx < mechInsts.size -> mechInsts[mIdx++]?.let { store.buildAnimatedHandle(mechTpl, it, scene) }
                i % 3 == 1 && drIdx < droneBotInsts.size -> droneBotInsts[drIdx++]?.let { store.buildAnimatedHandle(droneBotTpl, it, scene) }
                i % 4 == 0 && cIdx < cyberBotInsts.size -> cyberBotInsts[cIdx++]?.let { store.buildAnimatedHandle(cyberBotTpl, it, scene, isMixamoRig = false) }
                i % 4 == 2 && sIdx < soldierBotInsts.size -> soldierBotInsts[sIdx++]?.let { store.buildAnimatedHandle(soldierBotTpl, it, scene, isMixamoRig = true) }
                dIdx < droidInsts.size -> droidInsts[dIdx++]?.let { store.buildAnimatedHandle(droidTpl, it, scene) }
                else -> null
            }
            botHandles[i] = handle
            if (handle != null && simulation.isLobbyPreview) {
                prevBotVisible[i] = false
                store.setEntityTransform(handle.rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
            }
        }

        val (pickTpl, pickInsts) = store.loadInstanced("models/pickup_health.glb", simulation.supplyPickups.size, targetHeightMeters = 1.05f, castShadows = false)
        for (inst in pickInsts) {
            inst?.let {
                scene.addEntities(it.entities)
                pickupHandles.add(pickTpl to it)
                if (simulation.isLobbyPreview) store.setEntityTransform(it.root, 0f, -500f, 0f, 0f, scale = 0.001f)
            }
        }

        val (storkTpl, storkInsts) = store.loadInstanced("models/stork.glb", 10, targetLengthMeters = 2.4f, castShadows = false)
        for (inst in storkInsts) {
            inst?.let {
                val h = store.buildAnimatedHandle(storkTpl, it, scene)
                birdHandles.add(h)
                if (simulation.isLobbyPreview) store.setEntityTransform(h.rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
            }
        }
    }

    private fun buildSciFiLabWarehouse() {
        val lx = WorldSimulation.LAB_CENTER_X
        val lz = WorldSimulation.LAB_CENTER_Z

        // 1. Sealed Sci-Fi Tactical Hangar, Armored Deck Floor & Recessed Vehicle Basement Bay
        val labBuilder = MeshBuilder(4200)
        val labEmissiveBuilder = MeshBuilder(1400)

        // Deep anodized obsidian-titanium foundation slab
        labBuilder.addBox(lx, -0.62f, lz - 2f, 47.0f, 0.60f, 41.0f, 0.08f, 0.11f, 0.16f)

        // Segmented beveled gunmetal deck plates across main Hangar & Central Walkway
        for (ix in -3..3) {
            for (iz in -3..2) {
                val tx = lx + ix * 6.2f
                val tz = lz - 2.0f + iz * 6.2f
                val inGaragePit = (ix in 1..2 && iz in -1..1)
                if (inGaragePit) continue
                val checker = ((ix + iz) and 1) == 0
                val tr = if (checker) 0.16f else 0.12f
                val tg = if (checker) 0.21f else 0.16f
                val tb = if (checker) 0.28f else 0.22f
                labBuilder.addTaperedBox(tx, -0.02f, tz, 5.95f, 5.95f, 5.75f, 5.75f, 0.032f, tr, tg, tb)
            }
        }

        // Illuminated sub-floor cyan & amber telemetry conduit tracks connecting Operative -> Armory -> Basement Garage -> Helipad
        labEmissiveBuilder.addBox(lx, 0.008f, lz - 2.0f, 34.0f, 0.022f, 0.24f, 0.18f, 0.92f, 1.0f)
        labEmissiveBuilder.addBox(lx, 0.008f, lz - 6.8f, 0.24f, 0.022f, 21.0f, 0.18f, 0.92f, 1.0f)
        labEmissiveBuilder.addBox(lx - 4.2f, 0.008f, lz - 2.0f, 0.12f, 0.018f, 16.5f, 0.18f, 0.92f, 1.0f)
        labEmissiveBuilder.addBox(lx + 4.2f, 0.008f, lz - 2.0f, 0.12f, 0.018f, 16.5f, 1.0f, 0.68f, 0.18f)

        // Recessed Basement Vehicle Maintenance Bay (Right Bay: Tank Turntable at +11.4,+0.2 & Skimmer Dock at +12.2,-6.4)
        // Stepped armored coaming & industrial amber/slate hazard apron framing the basement pit
        labBuilder.addTaperedBox(lx + 12.2f, -0.02f, lz - 2.2f, 12.8f, 16.4f, 12.3f, 15.9f, 0.06f, 0.18f, 0.21f, 0.26f)
        // Hydraulic floor deck ribs inside the Basement Garage Pit
        for (gzOff in listOf(-7.6f, -4.4f, -1.2f, 2.0f, 4.6f)) {
            labBuilder.addBox(lx + 12.2f, 0.02f, lz + gzOff, 11.4f, 0.04f, 0.36f, 0.30f, 0.34f, 0.42f)
            labEmissiveBuilder.addBox(lx + 12.2f, 0.055f, lz + gzOff, 9.6f, 0.016f, 0.10f, 1.0f, 0.68f, 0.18f)
        }
        // Hazard yellow-amber edge curbing along Left/Front/Back of Garage Basement Bay
        labEmissiveBuilder.addBox(lx + 6.0f, 0.04f, lz - 2.2f, 0.22f, 0.04f, 15.6f, 1.0f, 0.72f, 0.16f)
        labEmissiveBuilder.addBox(lx + 12.2f, 0.04f, lz - 10.1f, 12.2f, 0.04f, 0.22f, 1.0f, 0.72f, 0.16f)
        labEmissiveBuilder.addBox(lx + 12.2f, 0.04f, lz + 5.7f, 12.2f, 0.04f, 0.22f, 1.0f, 0.72f, 0.16f)
        // Tapered docking/jacking pylons flanking Tank turntable & Hover Skimmer bay
        for (pz in listOf(-8.8f, -4.0f, 3.6f)) {
            labBuilder.addTaperedBox(lx + 16.8f, 0.0f, lz + pz, 1.05f, 1.05f, 0.65f, 0.65f, 2.3f, 0.30f, 0.35f, 0.44f)
            labEmissiveBuilder.addBox(lx + 16.45f, 0.4f, lz + pz, 0.08f, 1.55f, 0.18f, 1.0f, 0.70f, 0.18f)
        }
        // Hover Skimmer docking cradle rails
        labBuilder.addBox(lx + 12.2f, 0.04f, lz - 8.2f, 4.6f, 0.12f, 0.42f, 0.32f, 0.38f, 0.46f)
        labBuilder.addBox(lx + 12.2f, 0.04f, lz - 4.6f, 4.6f, 0.12f, 0.42f, 0.32f, 0.38f, 0.46f)
        labEmissiveBuilder.addBox(lx + 12.2f, 0.12f, lz - 6.4f, 3.2f, 0.02f, 3.2f, 0.18f, 0.90f, 1.0f)

        // Helipad illuminated launch apron & chevron guides at rear bay (z = lz - 12.6)
        labBuilder.addTaperedBox(lx + 0.5f, 0.0f, lz - 12.6f, 13.6f, 13.6f, 13.0f, 13.0f, 0.05f, 0.24f, 0.28f, 0.34f)
        labEmissiveBuilder.addBox(lx + 0.5f, 0.045f, lz - 12.6f, 11.8f, 0.02f, 0.26f, 1.0f, 0.70f, 0.18f)
        labEmissiveBuilder.addBox(lx + 0.5f, 0.045f, lz - 12.6f, 0.26f, 0.02f, 11.8f, 1.0f, 0.70f, 0.18f)
        labEmissiveBuilder.addTorusRing(lx + 0.5f, 0.055f, lz - 12.6f, 5.4f, 0.09f, 40, 8, 1.0f, 0.68f, 0.16f)

        // Center Operative Pad + Vehicle Bay Turntable Glow Rings
        labEmissiveBuilder.addTorusRing(lx + 11.4f, 0.06f, lz + 0.2f, 3.75f, 0.09f, 36, 8, 1.0f, 0.72f, 0.20f)
        labEmissiveBuilder.addTorusRing(lx, 0.04f, lz, 2.75f, 0.08f, 36, 8, 0.20f, 0.94f, 1.0f)

        // Outer Hangar Envelope Walls + Angled Sci-Fi Armor Bulkhead Architecture
        labBuilder.addBox(lx, -0.5f, lz - 22.2f, 47.4f, 13.6f, 1.2f, 0.19f, 0.23f, 0.30f) // Rear outer bulkhead
        labBuilder.addBox(lx, -0.5f, lz + 18.2f, 47.4f, 13.6f, 1.2f, 0.19f, 0.23f, 0.30f) // Front camera-side bulkhead
        labBuilder.addBox(lx - 23.2f, -0.5f, lz - 2f, 1.2f, 13.6f, 41.4f, 0.20f, 0.24f, 0.31f) // Left Armory bulkhead
        labBuilder.addBox(lx + 23.2f, -0.5f, lz - 2f, 1.2f, 13.6f, 41.4f, 0.20f, 0.24f, 0.31f) // Right Garage bulkhead
        labBuilder.addBox(lx, 12.2f, lz - 2f, 47.6f, 0.95f, 41.6f, 0.16f, 0.20f, 0.27f) // Ceiling Deck

        // Multi-tier horizontal armored wall belt bands (lower wainscoting + mid mezzanine catwalk fascia + upper cornice)
        labBuilder.addTaperedBox(lx, 0.0f, lz - 21.3f, 45.2f, 0.95f, 45.2f, 0.45f, 2.1f, 0.27f, 0.32f, 0.40f)
        labBuilder.addBox(lx, 6.2f, lz - 21.45f, 45.2f, 0.55f, 0.65f, 0.33f, 0.38f, 0.46f)
        labEmissiveBuilder.addBox(lx, 6.12f, lz - 21.10f, 43.0f, 0.11f, 0.10f, 0.22f, 0.92f, 1.0f)

        labBuilder.addTaperedBox(lx - 22.3f, 0.0f, lz - 2f, 0.95f, 39.2f, 0.45f, 39.2f, 2.1f, 0.27f, 0.32f, 0.40f)
        labBuilder.addBox(lx - 22.45f, 6.2f, lz - 2f, 0.65f, 0.55f, 39.2f, 0.33f, 0.38f, 0.46f)
        labEmissiveBuilder.addBox(lx - 22.10f, 6.12f, lz - 2f, 0.10f, 0.11f, 37.5f, 0.22f, 0.92f, 1.0f)

        labBuilder.addTaperedBox(lx + 22.3f, 0.0f, lz - 2f, 0.95f, 39.2f, 0.45f, 39.2f, 2.1f, 0.27f, 0.32f, 0.40f)
        labBuilder.addBox(lx + 22.45f, 6.2f, lz - 2f, 0.65f, 0.55f, 39.2f, 0.33f, 0.38f, 0.46f)
        labEmissiveBuilder.addBox(lx + 22.10f, 6.12f, lz - 2f, 0.10f, 0.11f, 37.5f, 1.0f, 0.70f, 0.22f)

        // Heavy angled structural buttress ribs + recessed armored technical bays along Rear Wall
        for (px in listOf(-18f, -11.5f, 11.5f, 18f)) {
            labBuilder.addTaperedBox(lx + px, 0.0f, lz - 21.15f, 1.45f, 1.35f, 0.95f, 0.72f, 12.2f, 0.32f, 0.37f, 0.46f)
            labEmissiveBuilder.addBox(lx + px, 2.6f, lz - 20.58f, 0.22f, 6.4f, 0.12f, 0.24f, 0.94f, 1.0f)
        }
        // Recessed ventilation & telemetry alcoves between rear buttresses
        for (rx in listOf(-14.75f, 14.75f)) {
            labBuilder.addBox(lx + rx, 2.3f, lz - 21.35f, 4.4f, 3.6f, 0.32f, 0.14f, 0.17f, 0.23f)
            for (slat in 0..3) {
                labBuilder.addBox(lx + rx, 2.75f + slat * 0.75f, lz - 21.12f, 4.0f, 0.20f, 0.24f, 0.34f, 0.39f, 0.48f)
            }
            labEmissiveBuilder.addBox(lx + rx, 5.72f, lz - 21.12f, 4.1f, 0.12f, 0.12f, 0.22f, 0.94f, 1.0f)
        }

        // Angled Side-Wall Buttress Ribs, Recessed Maintenance Louvers & Bay Light Columns (Cyan = Armory, Amber = Garage)
        for (tz in listOf(-16f, -9.5f, -3f, 3.5f, 10f, 15.5f)) {
            labBuilder.addTaperedBox(lx - 22.15f, 0.0f, lz + tz, 1.35f, 1.35f, 0.72f, 0.95f, 12.2f, 0.32f, 0.37f, 0.46f)
            labEmissiveBuilder.addBox(lx - 21.56f, 2.6f, lz + tz, 0.12f, 6.2f, 0.22f, 0.22f, 0.94f, 1.0f)

            labBuilder.addTaperedBox(lx + 22.15f, 0.0f, lz + tz, 1.35f, 1.35f, 0.72f, 0.95f, 12.2f, 0.32f, 0.37f, 0.46f)
            labEmissiveBuilder.addBox(lx + 21.56f, 2.6f, lz + tz, 0.12f, 6.2f, 0.22f, 1.0f, 0.70f, 0.20f)
        }
        // Right Garage Wall Heavy Vehicle Elevator Shutters + Telemetry Frame (visible directly behind Tank/Skimmer in Garage Focus)
        labBuilder.addBox(lx + 21.35f, 0.0f, lz - 2.0f, 0.48f, 6.0f, 11.4f, 0.22f, 0.26f, 0.34f)
        labBuilder.addBox(lx + 21.05f, 0.0f, lz - 7.9f, 0.85f, 6.4f, 0.95f, 0.35f, 0.40f, 0.50f)
        labBuilder.addBox(lx + 21.05f, 0.0f, lz + 3.9f, 0.85f, 6.4f, 0.95f, 0.35f, 0.40f, 0.50f)
        labBuilder.addBox(lx + 21.05f, 5.75f, lz - 2.0f, 0.85f, 0.75f, 12.8f, 0.35f, 0.40f, 0.50f)
        labEmissiveBuilder.addBox(lx + 20.62f, 5.55f, lz - 2.0f, 0.12f, 0.18f, 10.6f, 1.0f, 0.72f, 0.20f)
        for (bayPanelZ in listOf(-5.6f, -2.0f, 1.6f)) {
            labBuilder.addBox(lx + 21.12f, 2.4f, lz + bayPanelZ, 0.26f, 2.6f, 2.8f, 0.15f, 0.18f, 0.24f)
            labEmissiveBuilder.addBox(lx + 20.96f, 4.95f, lz + bayPanelZ, 0.08f, 0.12f, 2.4f, 1.0f, 0.68f, 0.18f)
        }

        // Overhead dark titanium ceiling trusses & dual cyan/amber tactical bay strips (zero plain white glare!)
        for ((idx, tz) in listOf(-15f, -7.5f, 0f, 7.5f, 14f).withIndex()) {
            labBuilder.addTaperedBox(lx, 11.2f, lz + tz, 44.6f, 0.95f, 44.6f, 0.65f, 0.95f, 0.18f, 0.23f, 0.31f)
            labEmissiveBuilder.addBox(lx - 8.5f, 11.08f, lz + tz, 14f, 0.18f, 0.38f, 0.12f, 0.88f, 1.0f)
            if (idx and 1 == 0) {
                labEmissiveBuilder.addBox(lx + 8.5f, 11.08f, lz + tz, 14f, 0.18f, 0.38f, 1.0f, 0.56f, 0.12f)
            } else {
                labEmissiveBuilder.addBox(lx + 8.5f, 11.08f, lz + tz, 14f, 0.18f, 0.38f, 0.14f, 0.86f, 1.0f)
            }
        }

        // Illuminated Weapons Armory Hangar Rack (Left Bay, armored backing plate, cradle hooks & rack spotlighting)
        labBuilder.addBox(lx - 12.65f, 0.0f, lz - 1.8f, 0.55f, 3.65f, 6.8f, 0.26f, 0.31f, 0.40f)
        labBuilder.addBox(lx - 12.15f, 0.0f, lz - 1.8f, 0.95f, 0.48f, 6.2f, 0.32f, 0.37f, 0.46f)
        for (rz in listOf(-2.55f, -1.05f)) {
            labBuilder.addBox(lx - 12.22f, 0.48f, lz + rz, 0.32f, 2.85f, 0.24f, 0.40f, 0.45f, 0.54f)
        }
        for (tierY in listOf(1.06f, 1.76f, 2.46f)) {
            labBuilder.addBox(lx - 11.95f, tierY, lz - 2.55f, 0.56f, 0.09f, 0.14f, 0.46f, 0.52f, 0.60f)
            labBuilder.addBox(lx - 11.95f, tierY, lz - 1.05f, 0.56f, 0.09f, 0.14f, 0.46f, 0.52f, 0.60f)
            labEmissiveBuilder.addBox(lx - 12.34f, tierY + 0.08f, lz - 1.8f, 0.08f, 0.14f, 3.2f, 0.22f, 0.96f, 1.0f)
        }
        labEmissiveBuilder.addBox(lx - 12.20f, 3.38f, lz - 1.8f, 0.28f, 0.16f, 6.2f, 0.35f, 0.96f, 1.0f)

        // Heavy Reinforced Launch Gate Frame + Bright Illuminated Launch Tunnel behind Sliding Blast Doors
        labBuilder.addTaperedBox(lx - 6.8f, 0.0f, lz - 20.75f, 1.4f, 1.4f, 0.95f, 0.95f, 8.8f, 0.24f, 0.30f, 0.40f)
        labBuilder.addTaperedBox(lx + 7.8f, 0.0f, lz - 20.75f, 1.4f, 1.4f, 0.95f, 0.95f, 8.8f, 0.24f, 0.30f, 0.40f)
        labBuilder.addBox(lx + 0.5f, 8.0f, lz - 20.75f, 16.0f, 0.95f, 1.05f, 0.24f, 0.30f, 0.40f)
        labEmissiveBuilder.addBox(lx + 0.5f, 7.75f, lz - 20.22f, 12.6f, 0.22f, 0.14f, 1.0f, 0.68f, 0.16f)
        labEmissiveBuilder.addBox(lx - 5.9f, 1.2f, lz - 20.38f, 0.18f, 5.8f, 0.12f, 0.16f, 0.90f, 1.0f)
        labEmissiveBuilder.addBox(lx + 6.9f, 1.2f, lz - 20.38f, 0.18f, 5.8f, 0.12f, 0.16f, 0.90f, 1.0f)
        // Bright cyan-white launch corridor glowing behind the blast doors when they slide open
        labEmissiveBuilder.addBox(lx + 0.5f, 0.2f, lz - 21.48f, 12.6f, 7.7f, 0.16f, 0.24f, 0.92f, 1.0f)

        val labMat = store.createPbrMaterial(metallic = 0.48f, roughness = 0.36f)
        val (lVerts, lInds) = labBuilder.exportPosNormColor()
        val labEntity = store.createMeshEntity(
            lVerts, lInds, labMat,
            floatArrayOf(lx, 6.2f, lz - 2f),
            floatArrayOf(25f, 8f, 22f),
            castShadow = false, receiveShadow = true
        )
        scene.addEntity(labEntity)
        lobbyOnlyEntities.add(labEntity)

        val labEmissiveMat = store.createEmissiveMaterial(1.0f, 1.0f, 1.0f, hdrMult = 1.45f)
        val (leVerts, leInds) = labEmissiveBuilder.exportPosNormColor()
        val labEmissiveEntity = store.createMeshEntity(
            leVerts, leInds, labEmissiveMat,
            floatArrayOf(lx, 6.2f, lz - 2f),
            floatArrayOf(25f, 8f, 22f),
            castShadow = false, receiveShadow = false
        )
        scene.addEntity(labEmissiveEntity)
        lobbyOnlyEntities.add(labEmissiveEntity)

        // Animated Lobby Launch Blast Door Leaves (slide apart smoothly during DEPLOY transition)
        val doorLeafMat = store.createPbrMaterial(metallic = 0.62f, roughness = 0.30f)
        val lbDoorLeafBuilder = MeshBuilder(360).apply {
            addBox(0f, 0f, 0f, 6.45f, 7.85f, 0.46f, 0.14f, 0.19f, 0.27f)
            addBox(0f, 0.35f, 0.24f, 5.8f, 1.15f, 0.12f, 0.22f, 0.29f, 0.38f)
            addBox(0f, 3.30f, 0.24f, 5.8f, 1.30f, 0.12f, 0.18f, 0.24f, 0.33f)
            addBox(0f, 6.15f, 0.24f, 5.8f, 1.15f, 0.12f, 0.22f, 0.29f, 0.38f)
            // Amber/cyan armored seam chevrons
            addBox(-2.65f, 0.55f, 0.28f, 0.32f, 6.8f, 0.10f, 0.12f, 0.88f, 1.0f, emissive = 1.0f)
            addBox(2.65f, 0.55f, 0.28f, 0.32f, 6.8f, 0.10f, 1.0f, 0.62f, 0.12f, emissive = 1.0f)
        }
        val (ldlV, ldlI) = lbDoorLeafBuilder.exportPosNormColor()
        lobbyDoorLeftEntity = store.createMeshEntity(ldlV, ldlI, doorLeafMat, floatArrayOf(0f, 3.9f, 0f), floatArrayOf(3.5f, 4.1f, 0.6f), castShadow = false, receiveShadow = true)
        lobbyDoorRightEntity = store.createMeshEntity(ldlV, ldlI, doorLeafMat, floatArrayOf(0f, 3.9f, 0f), floatArrayOf(3.5f, 4.1f, 0.6f), castShadow = false, receiveShadow = true)
        scene.addEntity(lobbyDoorLeftEntity)
        scene.addEntity(lobbyDoorRightEntity)
        lobbyOnlyEntities.add(lobbyDoorLeftEntity)
        lobbyOnlyEntities.add(lobbyDoorRightEntity)

        // Remade Multi-Tier Armored Hydraulic Tank Turntable Pedestal (rotates with garageTurntableYawDeg!)
        val tankBaseBuilder = MeshBuilder(960).apply {
            // Outer beveled armored ring base
            addCylinder(0f, 0.0f, 0f, 4.05f, 3.82f, 0.28f, 16, 0.13f, 0.17f, 0.23f)
            // Inner elevated turntable deck
            addCylinder(0f, 0.28f, 0f, 3.45f, 3.30f, 0.28f, 12, 0.18f, 0.24f, 0.32f)
            // Glowing recessed cyan & amber perimeter energy rings
            addTorusRing(0f, 0.29f, 0f, 3.62f, 0.065f, 24, 6, 0.14f, 0.90f, 1.0f, emissive = 1.0f)
            addTorusRing(0f, 0.56f, 0f, 3.12f, 0.048f, 24, 6, 1.0f, 0.60f, 0.12f, emissive = 1.0f)
            // 4 corner hydraulic stabilizer wheel-chock arms & amber beacon caps
            for (k in 0 until 4) {
                val ang = k * Math.PI.toFloat() * 0.5f + Math.PI.toFloat() * 0.25f
                val px = cos(ang) * 3.45f
                val pz = sin(ang) * 3.45f
                addTaperedBox(px, 0.0f, pz, 0.72f, 0.72f, 0.44f, 0.44f, 0.95f, 0.20f, 0.26f, 0.34f)
                addBox(px, 0.95f, pz, 0.28f, 0.16f, 0.28f, 1.0f, 0.64f, 0.14f, emissive = 1.0f)
            }
        }
        val (tbV, tbI) = tankBaseBuilder.exportPosNormColor()
        labTankPedestalEntity = store.createMeshEntity(tbV, tbI, labMat, floatArrayOf(0f, 0.4f, 0f), floatArrayOf(4.2f, 1.2f, 4.2f), castShadow = false, receiveShadow = true)
        scene.addEntity(labTankPedestalEntity)
        lobbyOnlyEntities.add(labTankPedestalEntity)
        labVehiclePadTopY = 0.56f

        // Lively Animated Holograms for the Lobby Computers & Showcase Bays
        val holoCyanMat = store.createEmissiveMaterial(0.14f, 0.92f, 1.0f, hdrMult = 1.55f)
        val holoAmberMat = store.createEmissiveMaterial(1.0f, 0.62f, 0.14f, hdrMult = 1.55f)

        val holoGlobeBuilder = MeshBuilder(360).apply {
            addTorusRing(0f, 0f, 0f, 0.52f, 0.022f, 20, 6, 0.16f, 0.96f, 1.0f, emissive = 1.0f)
            addSphere(0f, 0f, 0f, 0.20f, 8, 10, 0.28f, 0.98f, 1.0f, emissive = 1.0f)
        }
        val (hgV, hgI) = holoGlobeBuilder.exportPosNormColor()
        lobbyHoloGlobeEntity = store.createMeshEntity(hgV, hgI, holoCyanMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.6f, 0.6f, 0.6f), castShadow = false, receiveShadow = false)
        scene.addEntity(lobbyHoloGlobeEntity)
        lobbyOnlyEntities.add(lobbyHoloGlobeEntity)

        val holoRingBuilder = MeshBuilder(180).apply {
            addTorusRing(0f, 0f, 0f, 0.78f, 0.020f, 24, 6, 0.14f, 0.94f, 1.0f, emissive = 1.0f)
        }
        val (hrV, hrI) = holoRingBuilder.exportPosNormColor()
        lobbyHoloRingAEntity = store.createMeshEntity(hrV, hrI, holoCyanMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.9f, 0.2f, 0.9f), castShadow = false, receiveShadow = false)
        lobbyHoloRingBEntity = store.createMeshEntity(hrV, hrI, holoAmberMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.9f, 0.2f, 0.9f), castShadow = false, receiveShadow = false)
        scene.addEntity(lobbyHoloRingAEntity)
        scene.addEntity(lobbyHoloRingBEntity)
        lobbyOnlyEntities.add(lobbyHoloRingAEntity)
        lobbyOnlyEntities.add(lobbyHoloRingBEntity)

        // Pulsing vertical equalizer telemetry bars above left & right sci-fi computers
        val barBuilder = MeshBuilder(48).apply { addBox(0f, 0.5f, 0f, 0.11f, 1.0f, 0.08f, 1f, 1f, 1f, emissive = 1.0f) }
        val (brV, brI) = barBuilder.exportPosNormColor()
        for (i in 0 until 8) {
            val mat = if (i < 4) holoCyanMat else holoAmberMat
            val e = store.createMeshEntity(brV, brI, mat, floatArrayOf(0f, 0.5f, 0f), floatArrayOf(0.15f, 1.0f, 0.15f), castShadow = false, receiveShadow = false)
            scene.addEntity(e)
            lobbyOnlyEntities.add(e)
            lobbyDataBarEntities.add(e)
        }

        // Rotating diagnostic scan rings sweeping gently over Tank Turntable & Helipad Jet
        val scanRingBuilder = MeshBuilder(240).apply {
            addTorusRing(0f, 0f, 0f, 3.05f, 0.042f, 32, 6, 1.0f, 1.0f, 1.0f, emissive = 1.0f)
        }
        val (srV, srI) = scanRingBuilder.exportPosNormColor()
        lobbyTankScanRingEntity = store.createMeshEntity(srV, srI, holoAmberMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(3.2f, 0.2f, 3.2f), castShadow = false, receiveShadow = false)
        lobbyJetScanRingEntity = store.createMeshEntity(srV, srI, holoCyanMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(3.2f, 0.2f, 3.2f), castShadow = false, receiveShadow = false)
        scene.addEntity(lobbyTankScanRingEntity)
        scene.addEntity(lobbyJetScanRingEntity)
        lobbyOnlyEntities.add(lobbyTankScanRingEntity)
        lobbyOnlyEntities.add(lobbyJetScanRingEntity)

        // Hover Skimmer Downwash Glow Ring & Ship Engine Thruster Plumes
        val downwashBuilder = MeshBuilder(180).apply { addTorusRing(0f, 0f, 0f, 1.85f, 0.09f, 24, 6, 0.16f, 0.94f, 1.0f, emissive = 1.0f) }
        val (dwV, dwI) = downwashBuilder.exportPosNormColor()
        lobbySkimmerGlowEntity = store.createMeshEntity(dwV, dwI, holoCyanMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(2.0f, 0.2f, 2.0f), castShadow = false, receiveShadow = false)
        scene.addEntity(lobbySkimmerGlowEntity)
        lobbyOnlyEntities.add(lobbySkimmerGlowEntity)

        val shipPlumeBuilder = MeshBuilder(180).apply { addThrusterPlumeCone(topRadius = 0.26f, length = 1.8f, segments = 10) }
        val (spV, spI) = shipPlumeBuilder.exportPosNormColor()
        val shipPlumeMat = store.createEmissiveMaterial(0.18f, 0.88f, 2.2f, hdrMult = 1.35f)
        lobbySkimmerPlumeL = store.createMeshEntity(spV, spI, shipPlumeMat, floatArrayOf(0f, -0.9f, 0f), floatArrayOf(0.5f, 2.0f, 0.5f), castShadow = false, receiveShadow = false)
        lobbySkimmerPlumeR = store.createMeshEntity(spV, spI, shipPlumeMat, floatArrayOf(0f, -0.9f, 0f), floatArrayOf(0.5f, 2.0f, 0.5f), castShadow = false, receiveShadow = false)
        lobbyJetPlumeL = store.createMeshEntity(spV, spI, shipPlumeMat, floatArrayOf(0f, -0.9f, 0f), floatArrayOf(0.5f, 2.0f, 0.5f), castShadow = false, receiveShadow = false)
        lobbyJetPlumeR = store.createMeshEntity(spV, spI, shipPlumeMat, floatArrayOf(0f, -0.9f, 0f), floatArrayOf(0.5f, 2.0f, 0.5f), castShadow = false, receiveShadow = false)
        for (e in intArrayOf(lobbySkimmerPlumeL, lobbySkimmerPlumeR, lobbyJetPlumeL, lobbyJetPlumeR)) {
            scene.addEntity(e)
            lobbyOnlyEntities.add(e)
        }

        // 2. Real Imported Hangar Props inside the Sealed Sci-Fi Lab Warehouse (rich sci-fi palettes, ZERO overlaps!)
        val (labPlatTpl, labPlatInsts) = store.loadInstanced(
            "models/cyber_platform.glb", 4,
            targetLengthMeters = 5.4f,
            targetHeightMeters = 0.44f,
            castShadows = false,
            palette = AssetPalette.CYBER_PLATFORM
        )
        labPlatInsts[0]?.let { store.placeStaticInstance(labPlatTpl, it, scene, lx, 0f, lz, extraScale = 0.85f) }
        simulation.labPadTopY = labPlatTpl.rawHeight * labPlatTpl.baseScaleY * 0.85f
        simulation.syncLobbyPreviewPosition()

        labPlatInsts[1]?.let { store.placeStaticInstance(labPlatTpl, it, scene, lx + 0.5f, 0f, lz - 12.6f, extraScale = 1.85f) }
        labHeliStandTopY = (labPlatTpl.rawHeight * labPlatTpl.baseScaleY * 1.85f).coerceAtLeast(0.45f)

        // Park unused cyber_platform[2] below floor (Tank now uses our custom armored hydraulic pedestal above!)
        labPlatInsts[2]?.let {
            store.setEntityTransform(it.root, 0f, -500f, 0f, 0f, scale = 0.001f)
            labVehicleTurntableBase = null
        }

        labPlatInsts[3]?.let { store.placeStaticInstance(labPlatTpl, it, scene, lx - 10.8f, 0f, lz - 1.8f, extraScale = 0.78f) }

        val (labPodTpl, labPodInsts) = store.loadInstanced("models/scifi_pod.glb", 3, targetHeightMeters = 3.8f, castShadows = false, palette = AssetPalette.SCI_FI_POD)
        labPodInsts[0]?.let { store.placeStaticInstance(labPodTpl, it, scene, lx - 17.5f, 0f, lz - 8.5f, rotYDeg = 35f) }
        labPodInsts[1]?.let { store.placeStaticInstance(labPodTpl, it, scene, lx - 17.5f, 0f, lz + 5.5f, rotYDeg = 120f) }
        labPodInsts[2]?.let { store.placeStaticInstance(labPodTpl, it, scene, lx + 17.6f, 0f, lz - 16.5f, rotYDeg = -35f) }

        // Upgraded Sci-Fi Hologram Display Wall (5 screens!)
        val (tvTpl, tvInsts) = store.loadInstanced("models/cyber_tv.glb", 5, targetHeightMeters = 2.1f, castShadows = false, palette = AssetPalette.CYBER_SCREEN)
        tvInsts[0]?.let { store.placeStaticInstance(tvTpl, it, scene, lx - 8.8f, 1.8f, lz - 17.8f, rotYDeg = 22f) }
        tvInsts[1]?.let { store.placeStaticInstance(tvTpl, it, scene, lx + 9.4f, 1.8f, lz - 17.8f, rotYDeg = -22f) }
        tvInsts[2]?.let { store.placeStaticInstance(tvTpl, it, scene, lx - 12.1f, 2.3f, lz - 1.8f, rotYDeg = 90f) }
        tvInsts[3]?.let { store.placeStaticInstance(tvTpl, it, scene, lx + 19.6f, 2.6f, lz - 1.8f, rotYDeg = -90f) }
        tvInsts[4]?.let { store.placeStaticInstance(tvTpl, it, scene, lx - 6.8f, 2.4f, lz + 4.8f, rotYDeg = 135f) }

        val (lCrateTpl, lCrateInsts) = store.loadInstanced("models/lootbox.glb", 4, targetHeightMeters = 1.25f, castShadows = false, palette = AssetPalette.LOOTBOX)
        lCrateInsts[0]?.let { store.placeStaticInstance(lCrateTpl, it, scene, lx - 8.2f, 0f, lz + 3.6f, rotYDeg = 18f) }
        lCrateInsts[1]?.let { store.placeStaticInstance(lCrateTpl, it, scene, lx + 6.8f, 0f, lz + 6.4f, rotYDeg = -22f) }
        lCrateInsts[2]?.let { store.placeStaticInstance(lCrateTpl, it, scene, lx + 17.8f, 0f, lz + 7.2f, rotYDeg = 45f) }
        lCrateInsts[3]?.let { store.placeStaticInstance(lCrateTpl, it, scene, lx - 16.5f, 0f, lz - 2.5f, rotYDeg = 15f) }

        val (lTurTpl, lTurInsts) = store.loadInstanced("models/turret_cannon.glb", 1, targetHeightMeters = 2.9f, castShadows = false, palette = AssetPalette.TURRET)
        lTurInsts[0]?.let { store.addVisibleEntities(lTurTpl, it, scene); labAnimatedTurret = lTurTpl to it }

        // Shifted radar antennas cleanly out of every pod/pylon/wall collision zone + applied RADAR_DISH sci-fi palette!
        val (lAntTpl, lAntInsts) = store.loadInstanced("models/cyber_antenna.glb", 2, targetHeightMeters = 3.9f, castShadows = false, palette = AssetPalette.RADAR_DISH)
        lAntInsts[0]?.let { store.addVisibleEntities(lAntTpl, it, scene); labAnimatedRadarA = lAntTpl to it }
        lAntInsts[1]?.let { store.addVisibleEntities(lAntTpl, it, scene); labAnimatedRadarB = lAntTpl to it }

        val (lReacTpl, lReacInsts) = store.loadInstanced("models/reactor_vessel.glb", 1, targetHeightMeters = 5.8f, castShadows = false, palette = AssetPalette.REACTOR)
        lReacInsts[0]?.let { store.addVisibleEntities(lReacTpl, it, scene); labCoreVessel = lReacTpl to it }

        // 3. Quaternius Sci-Fi Kit architectural upgrades inside the Lobby Hangar (LOBBY_HANGAR palette -> dark titanium + cyan/amber!)
        val (lbDoorTpl, lbDoorInst) = store.loadInstanced("models/scifi_kit/door_frame_tall.glb", 1, uniformScale = 1.65f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbDoorInst[0]?.let { store.placeStaticInstance(lbDoorTpl, it, scene, lx + 0.5f, 0f, lz - 20.6f, rotYDeg = 0f) }

        val (lbColLrgTpl, lbColLrgInst) = store.loadInstanced("models/scifi_kit/column_large.glb", 4, uniformScale = 1.15f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbColLrgInst[0]?.let { store.placeStaticInstance(lbColLrgTpl, it, scene, lx - 6.8f, 0f, lz - 20.4f, rotYDeg = 0f) }
        lbColLrgInst[1]?.let { store.placeStaticInstance(lbColLrgTpl, it, scene, lx + 7.8f, 0f, lz - 20.4f, rotYDeg = 0f) }
        lbColLrgInst[2]?.let { store.placeStaticInstance(lbColLrgTpl, it, scene, lx - 14.5f, 0f, lz - 19.6f, rotYDeg = 90f) }
        lbColLrgInst[3]?.let { store.placeStaticInstance(lbColLrgTpl, it, scene, lx + 14.5f, 0f, lz - 19.6f, rotYDeg = 270f) }

        val (lbPipeTpl, lbPipeInst) = store.loadInstanced("models/scifi_kit/column_pipes.glb", 4, uniformScale = 1.25f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbPipeInst[0]?.let { store.placeStaticInstance(lbPipeTpl, it, scene, lx + 20.6f, 0f, lz - 10.5f, rotYDeg = 90f) }
        lbPipeInst[1]?.let { store.placeStaticInstance(lbPipeTpl, it, scene, lx + 20.6f, 0f, lz + 6.5f, rotYDeg = 90f) }
        lbPipeInst[2]?.let { store.placeStaticInstance(lbPipeTpl, it, scene, lx - 20.6f, 0f, lz - 10.5f, rotYDeg = 270f) }
        lbPipeInst[3]?.let { store.placeStaticInstance(lbPipeTpl, it, scene, lx - 20.6f, 0f, lz + 6.5f, rotYDeg = 270f) }

        val (lbLabWinTpl, lbLabWinInst) = store.loadInstanced("models/scifi_kit/wall_lab_window.glb", 2, uniformScale = 1.15f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbLabWinInst[0]?.let { store.placeStaticInstance(lbLabWinTpl, it, scene, lx - 14.5f, 6.4f, lz - 21.1f, rotYDeg = 90f) }
        lbLabWinInst[1]?.let { store.placeStaticInstance(lbLabWinTpl, it, scene, lx + 14.5f, 6.4f, lz - 21.1f, rotYDeg = 90f) }

        val (lbAstWinTpl, lbAstWinInst) = store.loadInstanced("models/scifi_kit/wall_astra_window.glb", 2, uniformScale = 1.2f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbAstWinInst[0]?.let { store.placeStaticInstance(lbAstWinTpl, it, scene, lx - 21.7f, 6.4f, lz - 2.0f, rotYDeg = 0f) }
        lbAstWinInst[1]?.let { store.placeStaticInstance(lbAstWinTpl, it, scene, lx + 21.7f, 6.4f, lz - 2.0f, rotYDeg = 180f) }

        val (lbBandTpl, lbBandInst) = store.loadInstanced("models/scifi_kit/wall_band.glb", 2, uniformScale = 1.2f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbBandInst[0]?.let { store.placeStaticInstance(lbBandTpl, it, scene, lx - 14.5f, 0f, lz - 20.9f, rotYDeg = 90f) }
        lbBandInst[1]?.let { store.placeStaticInstance(lbBandTpl, it, scene, lx + 14.5f, 0f, lz - 20.9f, rotYDeg = 90f) }

        val (lbRampTpl, lbRampInst) = store.loadInstanced("models/scifi_kit/platform_ramp.glb", 1, uniformScale = 1.0f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbRampInst[0]?.let { store.placeStaticInstance(lbRampTpl, it, scene, lx + 4.4f, -0.02f, lz + 0.2f, rotYDeg = 90f, extraScaleY = 0.25f) }

        // Remade Sleek Holographic Sci-Fi Command Workstations (curved triple-monitor canopies + glowing emitter rings!)
        val wsBuilder = MeshBuilder(960).apply {
            // Angled armored pedestal base
            addTaperedBox(0f, 0f, 0f, 2.25f, 0.92f, 1.85f, 0.72f, 0.88f, 0.08f, 0.11f, 0.16f)
            // Brushed titanium console top lip
            addTaperedBox(0f, 0.88f, 0.04f, 2.38f, 0.98f, 2.30f, 0.90f, 0.12f, 0.16f, 0.22f, 0.30f)
            // Illuminated cyan holo-keyboard deck
            addBox(0f, 1.01f, 0.18f, 1.18f, 0.025f, 0.42f, 0.14f, 0.92f, 1.0f, emissive = 1.0f)
            // Center curved glowing holographic display canopy
            addBox(0f, 1.38f, -0.26f, 1.08f, 0.62f, 0.04f, 0.08f, 0.76f, 0.98f, emissive = 1.0f)
            // Angled side telemetry displays (left & right wing monitors)
            addTaperedBox(-0.82f, 1.10f, -0.10f, 0.62f, 0.05f, 0.62f, 0.05f, 0.56f, 0.12f, 0.88f, 1.0f, emissive = 1.0f)
            addTaperedBox(0.82f, 1.10f, -0.10f, 0.62f, 0.05f, 0.62f, 0.05f, 0.56f, 1.0f, 0.62f, 0.14f, emissive = 1.0f)
            // Glowing pedestal trim strips & front status light
            addBox(0f, 0.46f, 0.43f, 1.56f, 0.055f, 0.03f, 0.16f, 0.94f, 1.0f, emissive = 1.0f)
            addTorusRing(0f, 1.03f, -0.05f, 0.44f, 0.024f, 20, 6, 0.18f, 0.96f, 1.0f, emissive = 1.0f)
            // Support struts
            addBox(-0.46f, 1.0f, -0.24f, 0.09f, 0.18f, 0.09f, 0.22f, 0.28f, 0.36f)
            addBox(0.46f, 1.0f, -0.24f, 0.09f, 0.18f, 0.09f, 0.22f, 0.28f, 0.36f)
        }
        val (wsV, wsI) = wsBuilder.exportPosNormColor()
        val wsMat = store.createPbrMaterial(metallic = 0.72f, roughness = 0.24f, emissiveR = 0.14f, emissiveG = 0.82f, emissiveB = 1.0f, emissiveStrengthNits = 1.15f)
        val wsCoords = arrayOf(
            floatArrayOf(lx - 5.2f, 0f, lz - 3.6f, 42f),   // Main Operative Command Desk
            floatArrayOf(lx + 5.8f, 0f, lz + 4.6f, -135f), // Vehicle Bay Diagnostics Console
            floatArrayOf(lx - 10.6f, 0f, lz + 2.8f, 55f),  // Armory Terminal
            floatArrayOf(lx - 8.2f, 0f, lz - 16.5f, 18f),  // Flight-Control Left
            floatArrayOf(lx + 9.0f, 0f, lz - 16.5f, -18f)  // Flight-Control Right
        )
        for (c in wsCoords) {
            val e = store.createMeshEntity(wsV, wsI, wsMat, floatArrayOf(0f, 0.8f, 0f), floatArrayOf(1.3f, 1.0f, 0.7f), castShadow = false, receiveShadow = true)
            store.setEntityTransform(e, c[0], c[1], c[2], rotYDeg = c[3])
            scene.addEntity(e)
            lobbyOnlyEntities.add(e)
        }

        val (lbAccTpl, lbAccInst) = store.loadInstanced("models/scifi_kit/prop_access_point.glb", 2, uniformScale = 1.15f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbAccInst[0]?.let { store.placeStaticInstance(lbAccTpl, it, scene, lx - 4.4f, 0f, lz + 2.6f, rotYDeg = 35f) }
        lbAccInst[1]?.let { store.placeStaticInstance(lbAccTpl, it, scene, lx + 4.4f, 0f, lz + 2.6f, rotYDeg = -35f) }

        val (lbBrlTpl, lbBrlInst) = store.loadInstanced("models/scifi_kit/prop_barrel.glb", 3, uniformScale = 1.1f, castShadows = false, palette = AssetPalette.INDUSTRY)
        lbBrlInst[0]?.let { store.placeStaticInstance(lbBrlTpl, it, scene, lx + 19.6f, 0f, lz + 2.4f, rotYDeg = 12f) }
        lbBrlInst[1]?.let { store.placeStaticInstance(lbBrlTpl, it, scene, lx + 19.6f, 0f, lz + 4.1f, rotYDeg = 60f) }
        lbBrlInst[2]?.let { store.placeStaticInstance(lbBrlTpl, it, scene, lx + 19.6f, 0f, lz + 5.8f, rotYDeg = 135f) }

        val (lbCrtTpl, lbCrtInst) = store.loadInstanced("models/scifi_kit/prop_crate.glb", 2, uniformScale = 1.15f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbCrtInst[0]?.let { store.placeStaticInstance(lbCrtTpl, it, scene, lx - 14.2f, 0f, lz + 2.2f, rotYDeg = 18f) }
        lbCrtInst[1]?.let { store.placeStaticInstance(lbCrtTpl, it, scene, lx - 13.4f, 0f, lz + 3.4f, rotYDeg = -14f) }

        val (lbChTpl, lbChInst) = store.loadInstanced("models/scifi_kit/prop_chest.glb", 2, uniformScale = 1.15f, castShadows = false, palette = AssetPalette.LOBBY_HANGAR)
        lbChInst[0]?.let { store.placeStaticInstance(lbChTpl, it, scene, lx + 15.2f, 0f, lz + 6.0f, rotYDeg = -25f) }
        lbChInst[1]?.let { store.placeStaticInstance(lbChTpl, it, scene, lx - 11.2f, 0f, lz - 6.8f, rotYDeg = 22f) }
    }

    private fun buildCityBuildingsAndCover(colliders: MutableList<BoxCollider>) {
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
            listOf(floatArrayOf(-74f, -146f, 0f), floatArrayOf(74f, -74f, 90f), floatArrayOf(-118f, -118f, 0f)),
            colliders
        )
        // Utilize building_4.glb for extra Metropolis skyline silhouette
        tryPlaceOptionalGlb(
            "models/building_4.glb", 32f,
            listOf(floatArrayOf(-26f, 52f, 0f), floatArrayOf(52f, 26f, 90f), floatArrayOf(-98f, -26f, 180f)),
            colliders
        )

        // 2. Real Imported Tactical Cover Barriers & Supply Crates across all 4 arenas (exact solid colliders)
        val lx = WorldConstants.LAB_FACILITY_CX
        val lz = WorldConstants.LAB_FACILITY_CZ
        val ix = WorldConstants.INDUSTRY_CX
        val iz = WorldConstants.INDUSTRY_CZ
        val vx = WorldConstants.VILLAGE_CX
        val vz = WorldConstants.VILLAGE_CZ

        val coverCoords = listOf(
            // Metropolis street cover
            floatArrayOf(-12f, -18f, 0f), floatArrayOf(-28f, -12f, 90f), floatArrayOf(-8f, -38f, 0f),
            floatArrayOf(12f, -44f, 90f), floatArrayOf(14f, -12f, 0f), floatArrayOf(-36f, -38f, 45f),
            // Apex Mega Lab bay cover
            floatArrayOf(lx - 14f, lz + 22f, 0f), floatArrayOf(lx + 14f, lz - 22f, 0f),
            floatArrayOf(lx - 26f, lz - 8f, 90f), floatArrayOf(lx + 26f, lz + 8f, 90f),
            floatArrayOf(lx - 10f, lz - 36f, 45f), floatArrayOf(lx + 10f, lz + 36f, 135f),
            // Abandoned Industry foundry barricades
            floatArrayOf(ix - 16f, iz - 18f, 45f), floatArrayOf(ix + 16f, iz + 18f, 135f),
            floatArrayOf(ix - 24f, iz + 14f, 90f), floatArrayOf(ix + 24f, iz - 14f, 0f),
            // Timbervale Hollow village square barricades
            floatArrayOf(vx - 14f, vz - 10f, 35f), floatArrayOf(vx + 14f, vz + 10f, 215f),
            floatArrayOf(vx - 12f, vz + 22f, 90f), floatArrayOf(vx + 12f, vz - 22f, 90f)
        )
        val (covTpl, covInsts) = store.loadInstanced("models/cover_barrier.glb", coverCoords.size, targetLengthMeters = 4.0f, palette = AssetPalette.COVER_BARRIER)
        coverCoords.forEachIndexed { idx, c ->
            val gy = TerrainSampler.getGroundHeight(c[0], c[1])
            covInsts[idx]?.let { placeSectorStatic(covTpl, it, c[0], gy, c[1], rotYDeg = c[2]) }
            colliders.add(covTpl.buildWorldCollider(c[0], gy, c[1], rotYDeg = c[2], shrinkXZ = 1.0f))
        }

        val crateCoords = listOf(
            floatArrayOf(-15f, -20f, 15f), floatArrayOf(16f, -46f, 40f),
            floatArrayOf(lx - 18f, lz - 18f, 0f), floatArrayOf(lx + 18f, lz + 18f, 90f),
            floatArrayOf(ix - 12f, iz + 16f, 25f), floatArrayOf(ix + 18f, iz - 12f, -20f),
            floatArrayOf(vx - 8f, vz + 8f, 12f), floatArrayOf(vx + 10f, vz - 9f, -15f)
        )
        val (crateTpl, crateInsts) = store.loadInstanced("models/lootbox.glb", crateCoords.size, targetHeightMeters = 1.45f, palette = AssetPalette.LOOTBOX)
        crateCoords.forEachIndexed { idx, c ->
            val gy = TerrainSampler.getGroundHeight(c[0], c[1])
            crateInsts[idx]?.let { placeSectorStatic(crateTpl, it, c[0], gy, c[1], rotYDeg = c[2]) }
            colliders.add(crateTpl.buildWorldCollider(c[0], gy, c[1], rotYDeg = c[2], shrinkXZ = 1.0f))
        }
    }

    private fun buildCityRoadsAndLights(colliders: MutableList<BoxCollider>) {
        // 3. Metropolis Real Road Network (untouched core urban district)
        val roadIntersections = ArrayList<FloatArray>()
        val roadGridCoords = listOf(-48f, 0f, 48f)
        for (rx in roadGridCoords) {
            for (rz in roadGridCoords) {
                roadIntersections.add(floatArrayOf(rx, rz))
            }
        }

        val (r4Tpl, r4Inst) = store.loadInstanced(
            "models/street_4way.glb", roadIntersections.size,
            targetLengthMeters = 12f,
            targetHeightMeters = 0.085f,
            castShadows = false
        )
        roadIntersections.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            r4Inst[idx]?.let { placeSectorStatic(r4Tpl, it, p[0], gy + 0.008f, p[1], sector = WorldSector.METROPOLIS) }
        }

        val straightRoads = ArrayList<FloatArray>() // (x, z, rotY)
        for (ax in listOf(-48f, 0f, 48f)) {
            for (z in listOf(-120f, -108f, -96f, -84f, -72f, -60f, -36f, -24f, -12f, 12f, 24f, 36f, 60f)) {
                straightRoads.add(floatArrayOf(ax, z, 0f))
            }
        }
        for (az in listOf(-48f, 0f, 48f)) {
            for (x in listOf(-120f, -108f, -96f, -84f, -72f, -60f, -36f, -24f, -12f, 12f, 24f, 36f, 60f)) {
                straightRoads.add(floatArrayOf(x, az, 90f))
            }
        }
        val (rStrTpl, rStrInst) = store.loadInstanced(
            "models/street_straight.glb", straightRoads.size,
            targetLengthMeters = 12f,
            targetHeightMeters = 0.085f,
            castShadows = false
        )
        straightRoads.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            rStrInst[idx]?.let { placeSectorStatic(rStrTpl, it, p[0], gy + 0.008f, p[1], rotYDeg = p[2], sector = WorldSector.METROPOLIS) }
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
            brInst[idx]?.let { placeSectorStatic(brTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.METROPOLIS) }
        }

        // Illuminated Street Lamps lining Metropolis avenues, Mega Lab campus & Abandoned Industry yard
        val lx = WorldConstants.LAB_FACILITY_CX
        val lz = WorldConstants.LAB_FACILITY_CZ
        val ix = WorldConstants.INDUSTRY_CX
        val iz = WorldConstants.INDUSTRY_CZ
        val lampCoords = listOf(
            floatArrayOf(7.2f, -34f, 180f), floatArrayOf(-7.2f, -34f, 0f),
            floatArrayOf(7.2f, -62f, 180f), floatArrayOf(-7.2f, -62f, 0f),
            floatArrayOf(7.2f, -14f, 180f), floatArrayOf(-7.2f, -14f, 0f),
            floatArrayOf(7.2f, 14f, 180f), floatArrayOf(-7.2f, 14f, 0f),
            floatArrayOf(-34f, 7.2f, 270f), floatArrayOf(-34f, -7.2f, 90f),
            floatArrayOf(34f, 7.2f, 270f), floatArrayOf(34f, -7.2f, 90f),
            floatArrayOf(7.2f, -90f, 180f), floatArrayOf(-7.2f, -90f, 0f),
            // Apex Mega Lab research perimeter floodlights
            floatArrayOf(lx - 22f, lz + 22f, 45f), floatArrayOf(lx + 22f, lz + 22f, 315f),
            floatArrayOf(lx - 22f, lz - 22f, 135f), floatArrayOf(lx + 22f, lz - 22f, 225f),
            // Abandoned Industry floodlight towers
            floatArrayOf(ix - 24f, iz - 24f, 135f), floatArrayOf(ix + 24f, iz + 24f, 315f)
        )
        val (lampTpl, lampInst) = store.loadInstanced("models/street_light.glb", lampCoords.size, targetHeightMeters = 6.5f, castShadows = false, palette = AssetPalette.STREET_LIGHT)
        val bulbBuilders = WorldSector.entries.associateWith { MeshBuilder(256) }
        lampCoords.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            val sec = TerrainSampler.classifySector(p[0], p[1])
            lampInst[idx]?.let { placeSectorStatic(lampTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = sec) }
            colliders.add(BoxCollider(p[0] - 0.55f, p[0] + 0.55f, p[1] - 0.55f, p[1] + 0.55f, gy - 0.8f, gy + 6.5f))
            bulbBuilders.getValue(sec).addSphere(p[0], gy + 5.95f, p[1], 0.34f, 5, 8, 0.22f, 0.90f, 1.0f)
            streetLampLightPositions.add(floatArrayOf(p[0], gy + 5.6f, p[1]))
        }
        val bulbMat = store.createEmissiveMaterial(0.28f, 0.92f, 1.0f, hdrMult = 1.55f)
        for ((sec, b) in bulbBuilders) {
            if (b.vertexCount == 0) continue
            val (bulbV, bulbI) = b.exportPosNormColor()
            val bounds = WorldConstants.boundsFor(sec)
            val bulbsEnt = store.createMeshEntity(
                bulbV, bulbI, bulbMat,
                floatArrayOf(bounds.centerX, 5f, bounds.centerZ),
                floatArrayOf(bounds.halfSpanX + 10f, 15f, bounds.halfSpanZ + 10f),
                castShadow = false, receiveShadow = false
            )
            registerSectorEntities(sec, intArrayOf(bulbsEnt))
        }

        val signCoords = listOf(
            floatArrayOf(-16f, -63f, 0f), floatArrayOf(16f, -63f, 0f),
            floatArrayOf(-63f, -16f, 90f), floatArrayOf(16f, -16f, 180f),
            floatArrayOf(-16f, 16f, 0f), floatArrayOf(-63f, 16f, 90f)
        )
        val (signTpl, signInst) = store.loadInstanced("models/cyber_sign.glb", signCoords.size, targetHeightMeters = 4.5f, castShadows = false, palette = AssetPalette.CYBER_SCREEN)
        signCoords.forEachIndexed { idx, p ->
            signInst[idx]?.let {
                placeSectorStatic(signTpl, it, p[0], TerrainSampler.getGroundHeight(p[0], p[1]) + 4f, p[1], rotYDeg = p[2], sector = WorldSector.METROPOLIS)
            }
        }
    }

    private fun buildBiomesNatureAndFinalize(colliders: MutableList<BoxCollider>) {
        val lx = WorldConstants.LAB_FACILITY_CX
        val lz = WorldConstants.LAB_FACILITY_CZ
        val ix = WorldConstants.INDUSTRY_CX
        val iz = WorldConstants.INDUSTRY_CZ
        val vx = WorldConstants.VILLAGE_CX
        val vz = WorldConstants.VILLAGE_CZ

        // 4A. Metropolis Helipad Stand + Walkable Sector Platforms
        val (heliPadTpl, heliPadInst) = store.loadInstanced(
            "models/cyber_platform.glb", 1,
            targetLengthMeters = 14f,
            targetHeightMeters = 0.48f,
            castShadows = false,
            palette = AssetPalette.CYBER_PLATFORM
        )
        metropolisHeliPadHeight = (heliPadTpl.rawHeight * heliPadTpl.baseScaleY - 0.02f).coerceAtLeast(0.4f)
        val mGy = TerrainSampler.getGroundHeight(36f, -36f)
        heliPadInst[0]?.let { placeSectorStatic(heliPadTpl, it, 36f, mGy, -36f, sector = WorldSector.METROPOLIS) }
        colliders.add(heliPadTpl.buildWorldCollider(36f, mGy, -36f, shrinkXZ = 0.96f))

        parkedMetropolisGunship?.let { (fighterTpl, inst) ->
            val gy = mGy + metropolisHeliPadHeight
            placeSectorStatic(fighterTpl, inst, 36f, gy, -36f, rotYDeg = -45f, extraScale = 0.88f, sector = WorldSector.METROPOLIS)
            colliders.add(fighterTpl.buildWorldCollider(36f, gy, -36f, rotYDeg = -45f, extraScale = 0.88f, shrinkXZ = 0.88f))
            parkedMetropolisGunship = null
        }

        // Wide Mega Lab wing decks (4) + Abandoned Industry loading docks (3)
        val deckSpecs = listOf(
            floatArrayOf(lx, lz, 0f, 1.15f),
            floatArrayOf(lx - 38f, lz - 26f, 0f, 0.95f),
            floatArrayOf(lx + 38f, lz + 26f, 0f, 0.95f),
            floatArrayOf(lx, lz - 46f, 0f, 0.80f),
            floatArrayOf(ix, iz, 0f, 1.0f),
            floatArrayOf(ix - 34f, iz - 28f, 90f, 0.82f),
            floatArrayOf(ix + 34f, iz + 28f, 0f, 0.82f)
        )
        val (deckTpl, deckInst) = store.loadInstanced(
            "models/cyber_platform.glb", deckSpecs.size,
            targetLengthMeters = 28f,
            targetHeightMeters = 0.44f,
            castShadows = false,
            palette = AssetPalette.CYBER_PLATFORM
        )
        val deckTopH = (deckTpl.rawHeight * deckTpl.baseScaleY).coerceAtLeast(0.38f)
        deckSpecs.forEachIndexed { idx, s ->
            val gy = TerrainSampler.getGroundHeight(s[0], s[1])
            deckInst[idx]?.let { placeSectorStatic(deckTpl, it, s[0], gy, s[1], rotYDeg = s[2], extraScale = s[3]) }
            colliders.add(deckTpl.buildWorldCollider(s[0], gy, s[1], rotYDeg = s[2], extraScale = s[3], shrinkXZ = 0.96f))
        }

        // Parked experimental interceptor on Mega Lab North Flight Pad
        parkedLabJet?.let { (fighterTpl, inst) ->
            val gy = TerrainSampler.getGroundHeight(lx, lz - 46f) + deckTopH * 0.80f
            placeSectorStatic(fighterTpl, inst, lx, gy, lz - 46f, rotYDeg = 180f, extraScale = 0.90f, sector = WorldSector.MEGA_LAB)
            colliders.add(fighterTpl.buildWorldCollider(lx, gy, lz - 46f, rotYDeg = 180f, extraScale = 0.90f, shrinkXZ = 0.88f))
            parkedLabJet = null
        }

        // 4B. Apex Mega Lab: 8 Enterable Research Portal Doorways (open passages with side-frame colliders only!)
        val labPortals = listOf(
            floatArrayOf(lx, lz + 15f, 0f),
            floatArrayOf(lx, lz - 15f, 180f),
            floatArrayOf(lx - 15f, lz, 90f),
            floatArrayOf(lx + 15f, lz, 270f),
            floatArrayOf(lx - 38f, lz - 10f, 0f),
            floatArrayOf(lx - 52f, lz - 26f, 90f),
            floatArrayOf(lx + 38f, lz + 10f, 180f),
            floatArrayOf(lx + 52f, lz + 26f, 270f)
        )
        val (teleTpl, teleInst) = store.loadInstanced("models/scifi_teleporter.glb", labPortals.size, targetHeightMeters = 5.6f, palette = AssetPalette.TELEPORTER)
        labPortals.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getSupportSurfaceHeight(p[0], 10f, p[1], colliders)
            teleInst[idx]?.let { placeSectorStatic(teleTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            addPortalFrameColliders(p[0], gy, p[1], rotYDeg = p[2], portalWidth = 4.6f, height = 5.6f, colliders = colliders)
        }

        // Containment Reactors across Mega Lab (4) & Abandoned Industry (4)
        val reactorCoords = listOf(
            floatArrayOf(lx - 44f, lz - 34f), floatArrayOf(lx + 44f, lz + 34f),
            floatArrayOf(lx + 44f, lz - 34f), floatArrayOf(lx - 44f, lz + 34f),
            floatArrayOf(ix - 42f, iz - 10f), floatArrayOf(ix - 42f, iz + 16f),
            floatArrayOf(ix + 10f, iz - 42f), floatArrayOf(ix - 18f, iz - 42f)
        )
        val (reacTpl, reacInst) = store.loadInstanced("models/reactor_vessel.glb", reactorCoords.size, targetHeightMeters = 16.5f, palette = AssetPalette.REACTOR)
        reactorCoords.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            reacInst[idx]?.let { placeSectorStatic(reacTpl, it, p[0], gy, p[1]) }
            colliders.add(reacTpl.buildWorldCollider(p[0], gy, p[1], shrinkXZ = 0.94f))
        }

        // Stasis Pods, Holographic Terminals & Comm Towers inside Apex Mega Lab bays
        val labPodPts = listOf(
            floatArrayOf(lx - 7f, lz - 7f, 35f), floatArrayOf(lx + 7f, lz - 7f, -35f),
            floatArrayOf(lx - 7f, lz + 7f, 145f), floatArrayOf(lx + 7f, lz + 7f, -145f),
            floatArrayOf(lx - 42f, lz - 22f, 0f), floatArrayOf(lx - 34f, lz - 30f, 90f),
            floatArrayOf(lx + 42f, lz + 22f, 180f), floatArrayOf(lx + 34f, lz + 30f, 270f)
        )
        val (podTpl, podInst) = store.loadInstanced("models/scifi_pod.glb", labPodPts.size, targetHeightMeters = 4.4f, palette = AssetPalette.SCI_FI_POD)
        labPodPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getSupportSurfaceHeight(p[0], 10f, p[1], colliders)
            podInst[idx]?.let { placeSectorStatic(podTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            colliders.add(podTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.94f))
        }

        val labTvPts = listOf(
            floatArrayOf(lx - 11f, lz - 11f, 45f), floatArrayOf(lx + 11f, lz + 11f, 225f),
            floatArrayOf(lx - 31f, lz - 19f, 135f), floatArrayOf(lx + 31f, lz + 19f, 315f)
        )
        val (tvTpl, tvInst) = store.loadInstanced("models/cyber_tv.glb", labTvPts.size, targetHeightMeters = 2.6f, palette = AssetPalette.CYBER_SCREEN)
        labTvPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getSupportSurfaceHeight(p[0], 10f, p[1], colliders)
            tvInst[idx]?.let { placeSectorStatic(tvTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            colliders.add(tvTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.90f))
        }

        val labAntPts = listOf(
            floatArrayOf(lx - 58f, lz - 54f, 0f), floatArrayOf(lx + 58f, lz + 54f, 90f),
            floatArrayOf(lx + 58f, lz - 54f, 180f), floatArrayOf(lx - 58f, lz + 54f, 270f)
        )
        val (antTpl, antInst) = store.loadInstanced("models/cyber_antenna.glb", labAntPts.size, targetHeightMeters = 8.5f, palette = AssetPalette.COVER_BARRIER)
        labAntPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            antInst[idx]?.let { placeSectorStatic(antTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            colliders.add(antTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.85f))
        }

        val turretCoords = listOf(
            floatArrayOf(lx - 28f, lz + 28f, 45f),
            floatArrayOf(lx + 28f, lz - 28f, 225f),
            floatArrayOf(lx - 52f, lz - 46f, 135f),
            floatArrayOf(ix - 26f, iz - 26f, 135f),
            floatArrayOf(ix + 26f, iz - 26f, 225f)
        )
        val (turTpl, turInst) = store.loadInstanced("models/turret_cannon.glb", turretCoords.size, targetHeightMeters = 4.2f, palette = AssetPalette.TURRET)
        turretCoords.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            turInst[idx]?.let { placeSectorStatic(turTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(turTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.96f))
        }

        // 4C. Abandoned Industry Props: Skewed Derelict Cargo Trucks + Grounded Heavy Salvage Hull
        val truckCoords = listOf(
            floatArrayOf(ix - 18f, iz + 6f, 22f),
            floatArrayOf(ix + 12f, iz - 18f, 118f),
            floatArrayOf(ix - 26f, iz - 24f, 64f),
            floatArrayOf(ix + 22f, iz + 14f, 195f),
            floatArrayOf(ix + 2f, iz + 34f, 305f)
        )
        val (truckTpl, truckInst) = store.loadInstanced("models/milk_truck.glb", truckCoords.size, targetLengthMeters = 7.0f)
        truckCoords.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getSupportSurfaceHeight(p[0], 10f, p[1], colliders)
            truckInst[idx]?.let { placeSectorStatic(truckTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.ABANDONED_INDUSTRY) }
            colliders.add(truckTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.94f))
        }

        val (dropTpl, dropInst) = store.loadInstanced("models/spaceship_heavy.glb", 1, targetLengthMeters = 18f)
        dropInst[0]?.let {
            val gy = TerrainSampler.getSupportSurfaceHeight(ix + 30f, 10f, iz + 28f, colliders)
            placeSectorStatic(dropTpl, it, ix + 30f, gy, iz + 28f, rotYDeg = -40f, rotXDeg = 6f, sector = WorldSector.ABANDONED_INDUSTRY)
            colliders.add(dropTpl.buildWorldCollider(ix + 30f, gy, iz + 28f, rotYDeg = -40f, shrinkXZ = 0.90f))
        }

        // 4D. Quaternius Modular Sci-Fi Kit (strict uniformScale snapping: Z-walls 4m×2=8m, X-doors 4.85m×1.65=8m!)
        // West Research Wing: exact 16m×16m box [lx-44..lx-28] × [lz+8..lz+24]
        // East Cryo Wing:     exact 16m×16m box [lx+28..lx+44] × [lz-24..lz-8]
        val doorTallPts = listOf(
            // West Wing: North X-door + East Z-door (rotated 90°)
            floatArrayOf(lx - 40f, lz + 8f, 0f),
            floatArrayOf(lx - 28f, lz + 20f, 90f),
            // East Wing: West Z-door (rotated 90°) + South X-door
            floatArrayOf(lx + 28f, lz - 20f, 90f),
            floatArrayOf(lx + 40f, lz - 8f, 0f)
        )
        val (dfTallTpl, dfTallInst) = store.loadInstanced("models/scifi_kit/door_frame_tall.glb", doorTallPts.size, uniformScale = 1.65f, palette = AssetPalette.MEGA_LAB)
        val dfTallH = (dfTallTpl.rawHeight * dfTallTpl.baseScaleY).coerceAtLeast(6.0f)
        simulation.interactiveDoors.clear()
        val doorLeafBuilder = MeshBuilder(96).apply {
            addBox(0f, 0f, 0f, 1.85f, 4.6f, 0.24f, 0.14f, 0.22f, 0.30f)
            addBox(0f, 1.8f, 0.13f, 1.45f, 0.18f, 0.06f, 0.12f, 0.94f, 0.98f)
            addBox(0f, 1.8f, -0.13f, 1.45f, 0.18f, 0.06f, 0.12f, 0.94f, 0.98f)
        }
        val (dlV, dlI) = doorLeafBuilder.exportPosNormColor()
        val doorLeafMat = store.createPbrMaterial(metallic = 0.58f, roughness = 0.30f, emissiveR = 0.08f, emissiveG = 0.42f, emissiveB = 0.54f, emissiveStrengthNits = 1.0f)
        doorTallPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            dfTallInst[idx]?.let { placeSectorStatic(dfTallTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            addPortalFrameColliders(p[0], gy, p[1], rotYDeg = p[2], portalWidth = 4.6f, height = dfTallH, colliders = colliders)
            simulation.interactiveDoors.add(WorldSimulation.InteractiveDoor(p[0], p[1], p[2], gy, WorldSector.MEGA_LAB))
            val entL = store.createMeshEntity(dlV, dlI, doorLeafMat, floatArrayOf(0f, 2.3f, 0f), floatArrayOf(1.1f, 2.5f, 0.3f), castShadow = true, receiveShadow = true)
            val entR = store.createMeshEntity(dlV, dlI, doorLeafMat, floatArrayOf(0f, 2.3f, 0f), floatArrayOf(1.1f, 2.5f, 0.3f), castShadow = true, receiveShadow = true)
            scene.addEntity(entL); scene.addEntity(entR)
            store.setEntityTransform(entL, 0f, -500f, 0f, 0f)
            store.setEntityTransform(entR, 0f, -500f, 0f, 0f)
            doorLeftEntities.add(entL); doorRightEntities.add(entR)
        }

        val doorArchPts = listOf(
            // West Wing South X-door, East Wing North X-door, + Metropolis tactical checkpoint gate
            floatArrayOf(lx - 32f, lz + 24f, 0f),
            floatArrayOf(lx + 32f, lz - 24f, 0f),
            floatArrayOf(0f, -34f, 0f)
        )
        val (dfArchTpl, dfArchInst) = store.loadInstanced("models/scifi_kit/door_frame_arch.glb", doorArchPts.size, uniformScale = 1.64f, palette = AssetPalette.MEGA_LAB)
        val dfArchH = (dfArchTpl.rawHeight * dfArchTpl.baseScaleY).coerceAtLeast(6.0f)
        doorArchPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            val sec = TerrainSampler.classifySector(p[0], p[1])
            dfArchInst[idx]?.let { placeSectorStatic(dfArchTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = sec) }
            addPortalFrameColliders(p[0], gy, p[1], rotYDeg = p[2], portalWidth = 4.8f, height = dfArchH, colliders = colliders)
            simulation.interactiveDoors.add(WorldSimulation.InteractiveDoor(p[0], p[1], p[2], gy, sec))
            val entL = store.createMeshEntity(dlV, dlI, doorLeafMat, floatArrayOf(0f, 2.3f, 0f), floatArrayOf(1.1f, 2.5f, 0.3f), castShadow = true, receiveShadow = true)
            val entR = store.createMeshEntity(dlV, dlI, doorLeafMat, floatArrayOf(0f, 2.3f, 0f), floatArrayOf(1.1f, 2.5f, 0.3f), castShadow = true, receiveShadow = true)
            scene.addEntity(entL); scene.addEntity(entR)
            store.setEntityTransform(entL, 0f, -500f, 0f, 0f)
            store.setEntityTransform(entR, 0f, -500f, 0f, 0f)
            doorLeftEntities.add(entL); doorRightEntities.add(entR)
        }

        // Lab Window Walls (native span along Z = 4.0m -> uniformScale 2.0f = exact 8.0m span, ~6.0m tall!)
        val wallLabWinPts = listOf(
            floatArrayOf(lx - 44f, lz + 12f, 0f),
            floatArrayOf(lx - 44f, lz + 20f, 0f),
            floatArrayOf(lx + 28f, lz - 12f, 0f),
            floatArrayOf(lx - 4f, lz - 32f, 90f)
        )
        val (wLabTpl, wLabInst) = store.loadInstanced("models/scifi_kit/wall_lab_window.glb", wallLabWinPts.size, uniformScale = 2.0f, palette = AssetPalette.MEGA_LAB)
        wallLabWinPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            wLabInst[idx]?.let { placeSectorStatic(wLabTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            colliders.add(wLabTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.96f))
        }

        val wallAstraWinPts = listOf(
            floatArrayOf(lx - 28f, lz + 12f, 180f),
            floatArrayOf(lx + 44f, lz - 20f, 180f),
            floatArrayOf(lx + 44f, lz - 12f, 180f),
            floatArrayOf(lx + 4f, lz - 32f, 90f)
        )
        val (wAstWinTpl, wAstWinInst) = store.loadInstanced("models/scifi_kit/wall_astra_window.glb", wallAstraWinPts.size, uniformScale = 2.0f, palette = AssetPalette.MEGA_LAB)
        wallAstraWinPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            wAstWinInst[idx]?.let { placeSectorStatic(wAstWinTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            colliders.add(wAstWinTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.96f))
        }

        val wallAstraPts = listOf(
            floatArrayOf(lx - 32f, lz + 8f, 90f),
            floatArrayOf(lx - 40f, lz + 24f, 90f),
            floatArrayOf(lx + 40f, lz - 24f, 90f),
            floatArrayOf(lx + 32f, lz - 8f, 90f),
            floatArrayOf(lx - 12f, lz - 32f, 90f)
        )
        val (wAstTpl, wAstInst) = store.loadInstanced("models/scifi_kit/wall_astra.glb", wallAstraPts.size, uniformScale = 2.0f, palette = AssetPalette.MEGA_LAB)
        wallAstraPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            wAstInst[idx]?.let { placeSectorStatic(wAstTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            colliders.add(wAstTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.96f))
        }

        val wallBandPts = listOf(
            floatArrayOf(-8f, -34f, 90f),
            floatArrayOf(8f, -34f, 90f),
            floatArrayOf(lx + 12f, lz - 32f, 90f),
            floatArrayOf(ix - 8f, iz + 28f, 90f)
        )
        val (wBandTpl, wBandInst) = store.loadInstanced("models/scifi_kit/wall_band.glb", wallBandPts.size, uniformScale = 2.0f, palette = AssetPalette.MEGA_LAB)
        wallBandPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            val sec = TerrainSampler.classifySector(p[0], p[1])
            wBandInst[idx]?.let {
                if (sec == WorldSector.ABANDONED_INDUSTRY) store.applyInstancePalette(it, AssetPalette.INDUSTRY)
                else if (sec == WorldSector.METROPOLIS) store.applyInstancePalette(it, AssetPalette.METROPOLIS)
                placeSectorStatic(wBandTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = sec)
            }
            colliders.add(wBandTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.96f))
        }

        val brokenWallPts = listOf(
            floatArrayOf(ix - 14f, iz - 28f, 12f),
            floatArrayOf(ix + 16f, iz - 26f, 88f),
            floatArrayOf(ix - 20f, iz + 26f, 95f),
            floatArrayOf(ix + 14f, iz + 28f, 165f),
            floatArrayOf(-38f, -18f, 20f),
            floatArrayOf(38f, -14f, 110f)
        )
        val (wBrkTpl, wBrkInst) = store.loadInstanced("models/scifi_kit/wall_astra_broken.glb", brokenWallPts.size, uniformScale = 2.0f, palette = AssetPalette.INDUSTRY)
        brokenWallPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            val sec = TerrainSampler.classifySector(p[0], p[1])
            wBrkInst[idx]?.let {
                if (sec == WorldSector.METROPOLIS) store.applyInstancePalette(it, AssetPalette.METROPOLIS)
                placeSectorStatic(wBrkTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = sec)
            }
            colliders.add(wBrkTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.92f))
        }

        // Flat Dark Roof Slabs crowning West & East Lab Wings (MEGA_LAB palette -> deep anodized slate!)
        val roofPts = listOf(
            floatArrayOf(lx - 40f, lz + 12f), floatArrayOf(lx - 32f, lz + 12f),
            floatArrayOf(lx - 40f, lz + 20f), floatArrayOf(lx - 32f, lz + 20f),
            floatArrayOf(lx + 32f, lz - 20f), floatArrayOf(lx + 40f, lz - 20f),
            floatArrayOf(lx + 32f, lz - 12f), floatArrayOf(lx + 40f, lz - 12f)
        )
        val (roofTpl, roofInst) = store.loadInstanced("models/scifi_kit/platform_dark.glb", roofPts.size, uniformScale = 2.0f, castShadows = true, palette = AssetPalette.MEGA_LAB)
        roofPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1]) + 6.02f
            roofInst[idx]?.let { placeSectorStatic(roofTpl, it, p[0], gy, p[1], extraScaleY = 0.25f, sector = WorldSector.MEGA_LAB) }
        }

        val rampPts = listOf(
            floatArrayOf(lx - 18f, lz + 16f, 90f),
            floatArrayOf(lx + 18f, lz - 16f, 270f),
            floatArrayOf(18f, -34f, 0f),
            floatArrayOf(ix - 20f, iz + 6f, 90f)
        )
        val (rampTpl, rampInst) = store.loadInstanced("models/scifi_kit/platform_ramp.glb", rampPts.size, uniformScale = 1.6f, palette = AssetPalette.MEGA_LAB)
        rampPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            rampInst[idx]?.let { placeSectorStatic(rampTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(rampTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.92f))
        }

        val colAstraPts = listOf(
            floatArrayOf(lx - 44f, lz + 8f, 0f), floatArrayOf(lx - 28f, lz + 8f, 0f),
            floatArrayOf(lx - 44f, lz + 24f, 0f), floatArrayOf(lx - 28f, lz + 24f, 0f),
            floatArrayOf(lx + 28f, lz - 24f, 0f), floatArrayOf(lx + 44f, lz - 24f, 0f),
            floatArrayOf(lx + 28f, lz - 8f, 0f), floatArrayOf(lx + 44f, lz - 8f, 0f)
        )
        val (cAstTpl, cAstInst) = store.loadInstanced("models/scifi_kit/column_astra.glb", colAstraPts.size, uniformScale = 2.0f, palette = AssetPalette.MEGA_LAB)
        colAstraPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            cAstInst[idx]?.let { placeSectorStatic(cAstTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            colliders.add(cAstTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.90f))
        }

        val colLargePts = listOf(
            floatArrayOf(lx - 20f, lz - 28f, 0f), floatArrayOf(lx + 20f, lz - 28f, 90f),
            floatArrayOf(lx - 20f, lz + 28f, 180f), floatArrayOf(lx + 20f, lz + 28f, 270f)
        )
        val (cLrgTpl, cLrgInst) = store.loadInstanced("models/scifi_kit/column_large.glb", colLargePts.size, uniformScale = 1.15f, palette = AssetPalette.MEGA_LAB)
        colLargePts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            cLrgInst[idx]?.let { placeSectorStatic(cLrgTpl, it, p[0], gy, p[1], rotYDeg = p[2], sector = WorldSector.MEGA_LAB) }
            colliders.add(cLrgTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.92f))
        }

        val pipeColPts = listOf(
            floatArrayOf(ix - 30f, iz - 6f, 0f), floatArrayOf(ix - 30f, iz + 8f, 90f),
            floatArrayOf(ix + 28f, iz - 10f, 180f), floatArrayOf(ix + 28f, iz + 8f, 270f),
            floatArrayOf(ix - 8f, iz - 36f, 45f), floatArrayOf(ix + 10f, iz + 38f, 135f),
            floatArrayOf(-12f, -34f, 0f), floatArrayOf(12f, -34f, 180f)
        )
        val (cPipeTpl, cPipeInst) = store.loadInstanced("models/scifi_kit/column_pipes.glb", pipeColPts.size, uniformScale = 1.75f, palette = AssetPalette.INDUSTRY)
        pipeColPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            cPipeInst[idx]?.let { placeSectorStatic(cPipeTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(cPipeTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.92f))
        }

        val compPts = listOf(
            floatArrayOf(lx - 39f, lz + 16f, 90f),
            floatArrayOf(lx + 39f, lz - 16f, 270f),
            floatArrayOf(lx - 4f, lz - 11f, 0f),
            floatArrayOf(lx + 4f, lz + 11f, 180f),
            floatArrayOf(-8f, -30f, 0f),
            floatArrayOf(8f, -30f, 180f)
        )
        val (compTpl, compInst) = store.loadInstanced("models/scifi_kit/prop_computer.glb", compPts.size, uniformScale = 1.25f, palette = AssetPalette.MEGA_LAB)
        compPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getSupportSurfaceHeight(p[0], 10f, p[1], colliders)
            compInst[idx]?.let { placeSectorStatic(compTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(compTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.90f))
        }

        val accessPts = listOf(
            floatArrayOf(lx - 33f, lz + 19f, 225f),
            floatArrayOf(lx + 33f, lz - 19f, 45f),
            floatArrayOf(lx - 11f, lz + 4f, 90f),
            floatArrayOf(lx + 11f, lz - 4f, 270f),
            floatArrayOf(-14f, -14f, 0f),
            floatArrayOf(14f, -14f, 180f)
        )
        val (accTpl, accInst) = store.loadInstanced("models/scifi_kit/prop_access_point.glb", accessPts.size, uniformScale = 1.45f, palette = AssetPalette.MEGA_LAB)
        accessPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getSupportSurfaceHeight(p[0], 10f, p[1], colliders)
            accInst[idx]?.let { placeSectorStatic(accTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(accTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.90f))
        }

        val barrelPts = listOf(
            floatArrayOf(ix - 8f, iz - 6f, 0f), floatArrayOf(ix - 9.2f, iz - 5.2f, 45f),
            floatArrayOf(ix + 10f, iz + 6f, 90f), floatArrayOf(ix + 11.4f, iz + 5.2f, 15f),
            floatArrayOf(ix - 22f, iz - 14f, 30f), floatArrayOf(ix + 20f, iz - 22f, 110f),
            floatArrayOf(ix - 18f, iz + 20f, 65f), floatArrayOf(ix + 6f, iz - 16f, 200f),
            floatArrayOf(-16f, -38f, 25f), floatArrayOf(16f, -38f, 140f)
        )
        val (brlTpl, brlInst) = store.loadInstanced("models/scifi_kit/prop_barrel.glb", barrelPts.size, uniformScale = 1.35f, palette = AssetPalette.INDUSTRY)
        barrelPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getSupportSurfaceHeight(p[0], 10f, p[1], colliders)
            brlInst[idx]?.let { placeSectorStatic(brlTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(brlTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.95f))
        }

        val kitCratePts = listOf(
            floatArrayOf(ix - 4f, iz + 12f, 18f), floatArrayOf(ix + 14f, iz - 4f, 72f),
            floatArrayOf(ix - 28f, iz + 22f, 140f), floatArrayOf(ix + 26f, iz + 22f, 25f),
            floatArrayOf(lx - 34f, lz + 13f, 0f), floatArrayOf(lx + 34f, lz - 13f, 90f),
            floatArrayOf(-18f, -26f, 35f), floatArrayOf(18f, -26f, -25f)
        )
        val (kCrtTpl, kCrtInst) = store.loadInstanced("models/scifi_kit/prop_crate.glb", kitCratePts.size, uniformScale = 1.4f, palette = AssetPalette.INDUSTRY)
        kitCratePts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getSupportSurfaceHeight(p[0], 10f, p[1], colliders)
            kCrtInst[idx]?.let { placeSectorStatic(kCrtTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(kCrtTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.95f))
        }

        val chestPts = listOf(
            floatArrayOf(lx - 38f, lz + 21f, 0f),
            floatArrayOf(lx + 38f, lz - 21f, 180f),
            floatArrayOf(ix - 15f, iz - 22f, 45f),
            floatArrayOf(ix + 18f, iz + 20f, 225f),
            floatArrayOf(-20f, -12f, 90f),
            floatArrayOf(20f, -12f, 270f)
        )
        val (chTpl, chInst) = store.loadInstanced("models/scifi_kit/prop_chest.glb", chestPts.size, uniformScale = 1.55f, palette = AssetPalette.MEGA_LAB)
        chestPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getSupportSurfaceHeight(p[0], 10f, p[1], colliders)
            chInst[idx]?.let { placeSectorStatic(chTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
            colliders.add(chTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = p[2], shrinkXZ = 0.95f))
        }

        // Interactive Glowing Emerald Jump/Boost Pads across all 4 arenas
        val (bpTpl, bpInst) = store.loadInstanced("models/cyber_platform.glb", simulation.boostPads.size, targetLengthMeters = 3.8f, targetHeightMeters = 0.24f, castShadows = false, palette = AssetPalette.BOOST_PAD)
        val bpRingBuilder = MeshBuilder(240).apply { addTorusRing(0f, 0.22f, 0f, 1.55f, 0.08f, 24, 6, 0.16f, 1.0f, 0.58f) }
        val (bprV, bprI) = bpRingBuilder.exportPosNormColor()
        val bpRingMat = store.createEmissiveMaterial(0.16f, 1.55f, 0.72f, hdrMult = 1.0f)
        simulation.boostPads.forEachIndexed { idx, pad ->
            bpInst[idx]?.let {
                store.addVisibleEntities(bpTpl, it, scene)
                boostPadHandles.add(bpTpl to it)
                store.setEntityTransform(it.root, 0f, -500f, 0f, 0f, scale = 0.001f)
            }
            val ringEnt = store.createMeshEntity(bprV, bprI, bpRingMat, floatArrayOf(0f, 0.2f, 0f), floatArrayOf(2.0f, 0.8f, 2.0f), castShadow = false, receiveShadow = false)
            scene.addEntity(ringEnt)
            store.setEntityTransform(ringEnt, 0f, -500f, 0f, 0f)
            boostPadRingEntities.add(ringEnt)
        }

        // Pre-wired Optional Imported GLB Slots
        tryPlaceOptionalGlb("models/lab_building.glb", 14f, listOf(floatArrayOf(lx, lz - 30f, 0f)), colliders)
        tryPlaceOptionalGlb("models/village_house_1.glb", 7.5f, listOf(floatArrayOf(vx - 22f, vz - 18f, 15f), floatArrayOf(vx + 24f, vz + 20f, 195f)), colliders)
        tryPlaceOptionalGlb("models/village_house_2.glb", 7.8f, listOf(floatArrayOf(vx + 22f, vz - 20f, -20f), floatArrayOf(vx - 24f, vz + 22f, 160f)), colliders)
        tryPlaceOptionalGlb("models/village_tavern.glb", 9.5f, listOf(floatArrayOf(vx - 38f, vz - 8f, 90f)), colliders)
        tryPlaceOptionalGlb("models/village_barn.glb", 9.2f, listOf(floatArrayOf(vx + 40f, vz + 8f, 270f)), colliders)

        // 4E. Nature: Metropolis Parks + Encroaching Industrial Trees + Timbervale Hollow + Palm/Cactus accents
        val treeCoords = listOf(
            floatArrayOf(-16f, -16f), floatArrayOf(-34f, -14f), floatArrayOf(-14f, -34f),
            floatArrayOf(-26f, -26f), floatArrayOf(14f, 14f), floatArrayOf(34f, 18f),
            floatArrayOf(18f, 34f), floatArrayOf(-36f, 14f), floatArrayOf(-14f, 36f),
            floatArrayOf(28f, -14f),
            floatArrayOf(ix - 52f, iz - 48f), floatArrayOf(ix + 48f, iz - 52f),
            floatArrayOf(ix - 54f, iz + 46f), floatArrayOf(ix + 52f, iz + 52f),
            floatArrayOf(ix - 18f, iz + 54f), floatArrayOf(ix + 16f, iz - 56f),
            floatArrayOf(ix - 58f, iz + 6f), floatArrayOf(ix + 56f, iz - 8f),
            floatArrayOf(ix - 10f, iz - 10f), floatArrayOf(ix + 14f, iz + 8f),
            floatArrayOf(vx - 16f, vz - 14f), floatArrayOf(vx + 16f, vz - 14f),
            floatArrayOf(vx - 16f, vz + 14f), floatArrayOf(vx + 16f, vz + 14f),
            floatArrayOf(vx - 30f, vz - 28f), floatArrayOf(vx + 30f, vz - 28f),
            floatArrayOf(vx - 30f, vz + 28f), floatArrayOf(vx + 30f, vz + 28f),
            floatArrayOf(vx - 46f, vz - 18f), floatArrayOf(vx + 46f, vz - 18f),
            floatArrayOf(vx - 46f, vz + 18f), floatArrayOf(vx + 46f, vz + 18f),
            floatArrayOf(vx - 18f, vz - 46f), floatArrayOf(vx + 18f, vz - 46f),
            floatArrayOf(vx - 18f, vz + 46f), floatArrayOf(vx + 18f, vz + 46f),
            floatArrayOf(vx - 58f, vz - 42f), floatArrayOf(vx + 58f, vz - 42f),
            floatArrayOf(vx - 58f, vz + 42f), floatArrayOf(vx + 58f, vz + 42f),
            floatArrayOf(vx - 38f, vz - 56f), floatArrayOf(vx + 38f, vz + 56f)
        )
        val (treeTpl, treeInst) = store.loadInstanced("models/tree_common.glb", treeCoords.size, targetHeightMeters = 8.2f, castShadows = false)
        treeCoords.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1])
            treeInst[idx]?.let { placeSectorStatic(treeTpl, it, p[0], gy, p[1], rotYDeg = idx * 41f) }
            colliders.add(BoxCollider(p[0] - 0.95f, p[0] + 0.95f, p[1] - 0.95f, p[1] + 0.95f, gy, gy + 8.2f))
        }

        // Utilize palm_tree.glb (Metropolis plaza & Village) & cactus.glb (Industry & Village outer dry edges)
        if (store.assetExists("models/palm_tree.glb")) {
            val palmPts = listOf(
                floatArrayOf(-14f, -44f, 20f), floatArrayOf(14f, -44f, 110f),
                floatArrayOf(22f, 14f, 210f), floatArrayOf(-22f, 44f, 300f),
                floatArrayOf(vx - 26f, vz - 26f, 45f), floatArrayOf(vx + 26f, vz - 26f, 185f)
            )
            val (palmTpl, palmInst) = store.loadInstanced("models/palm_tree.glb", palmPts.size, targetHeightMeters = 7.6f, castShadows = false)
            palmPts.forEachIndexed { idx, p ->
                val gy = TerrainSampler.getGroundHeight(p[0], p[1])
                palmInst[idx]?.let { placeSectorStatic(palmTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
                colliders.add(BoxCollider(p[0] - 0.6f, p[0] + 0.6f, p[1] - 0.6f, p[1] + 0.6f, gy, gy + 7.6f))
            }
        }
        if (store.assetExists("models/cactus.glb")) {
            val cactusPts = listOf(
                floatArrayOf(ix - 48f, iz + 32f, 15f), floatArrayOf(ix + 46f, iz - 36f, 95f),
                floatArrayOf(ix - 38f, iz - 48f, 215f), floatArrayOf(ix + 38f, iz + 48f, 280f)
            )
            val (cacTpl, cacInst) = store.loadInstanced("models/cactus.glb", cactusPts.size, targetHeightMeters = 2.6f, castShadows = false)
            cactusPts.forEachIndexed { idx, p ->
                val gy = TerrainSampler.getGroundHeight(p[0], p[1])
                cacInst[idx]?.let { placeSectorStatic(cacTpl, it, p[0], gy, p[1], rotYDeg = p[2]) }
                colliders.add(BoxCollider(p[0] - 0.5f, p[0] + 0.5f, p[1] - 0.5f, p[1] + 0.5f, gy, gy + 2.6f))
            }
        }

        val rockPts = listOf(
            floatArrayOf(vx - 26f, vz - 8f, 1.5f), floatArrayOf(vx + 28f, vz + 10f, 1.8f),
            floatArrayOf(vx - 10f, vz + 32f, 1.6f), floatArrayOf(vx + 10f, vz - 32f, 1.7f),
            floatArrayOf(vx - 52f, vz + 52f, 2.2f), floatArrayOf(vx + 52f, vz - 52f, 2.0f),
            floatArrayOf(vx - 48f, vz - 48f, 1.9f), floatArrayOf(vx + 48f, vz + 48f, 2.1f),
            floatArrayOf(ix - 56f, iz - 28f, 1.8f), floatArrayOf(ix + 54f, iz + 40f, 2.0f),
            floatArrayOf(ix - 48f, iz + 52f, 1.7f), floatArrayOf(lx - 64f, lz - 18f, 1.8f),
            floatArrayOf(lx + 62f, lz + 20f, 1.9f), floatArrayOf(lx + 18f, lz - 64f, 1.6f)
        )
        val (rockTpl, rockInst) = store.loadInstanced("models/rock.glb", rockPts.size, targetHeightMeters = 4.5f, castShadows = false)
        rockPts.forEachIndexed { idx, p ->
            val gy = TerrainSampler.getGroundHeight(p[0], p[1]) - 0.25f
            rockInst[idx]?.let { placeSectorStatic(rockTpl, it, p[0], gy, p[1], rotYDeg = idx * 65f, extraScale = p[2]) }
            colliders.add(rockTpl.buildWorldCollider(p[0], gy, p[1], rotYDeg = idx * 65f, extraScale = p[2], shrinkXZ = 0.80f))
        }

        // Distant Horizon Perimeter Mountains (shared exterior backdrop, always visible outdoors)
        val mtnPts = listOf(
            floatArrayOf(315f, 0f, 0f), floatArrayOf(315f, 195f, 45f), floatArrayOf(315f, -195f, 90f),
            floatArrayOf(-315f, 0f, 180f), floatArrayOf(-315f, 195f, 220f), floatArrayOf(-315f, -195f, 140f),
            floatArrayOf(0f, 315f, 90f), floatArrayOf(195f, 315f, 130f), floatArrayOf(-195f, 315f, 250f),
            floatArrayOf(0f, -315f, 0f), floatArrayOf(195f, -315f, 270f), floatArrayOf(-195f, -315f, 35f),
            floatArrayOf(98f, -135f, 75f), floatArrayOf(98f, 145f, 110f),
            floatArrayOf(-135f, 88f, 15f), floatArrayOf(36f, 175f, 60f)
        )
        val (mtnTpl, mtnInst) = store.loadInstanced("models/mountain_group.glb", mtnPts.size, targetHeightMeters = 48f, castShadows = false, palette = AssetPalette.MOUNTAIN)
        mtnPts.forEachIndexed { idx, p ->
            val scaleM = if (idx >= 12) 0.56f else 1.55f
            val baseY = if (idx >= 12) TerrainSampler.getGroundHeight(p[0], p[1]) - 0.5f else -0.5f
            mtnInst[idx]?.let { store.placeStaticInstance(mtnTpl, it, scene, p[0], baseY, p[1], rotYDeg = p[2], extraScale = scaleM) }
            colliders.add(mtnTpl.buildWorldCollider(p[0], baseY, p[1], rotYDeg = p[2], extraScale = scaleM, shrinkXZ = 0.85f))
        }

        // Solid Sci-Fi Arena Perimeter Boundary Walls enclosing all 4 sectors (zero open voids!)
        buildArenaPerimeterWalls(colliders)

        worldCollidersRef.clear()
        worldCollidersRef.addAll(colliders)
        simulation.attachColliders(worldCollidersRef)

        // Immediately sync sector visibility so inactive arenas stay culled from the very first combat frame
        updateSectorVisibility(if (simulation.isLobbyPreview) null else simulation.matchManager.sector)
    }

    private fun buildArenaPerimeterWalls(colliders: MutableList<BoxCollider>) {
        val wallMat = store.createPbrMaterial(metallic = 0.30f, roughness = 0.55f)
        val trimMat = store.createEmissiveMaterial(1.0f, 1.0f, 1.0f, hdrMult = 1.45f)

        for (sector in WorldSector.entries) {
            val b = WorldConstants.boundsFor(sector)
            val wallH = 14.5f
            val thick = 2.6f
            val spanX = (b.maxX - b.minX) + thick * 2f
            val spanZ = (b.maxZ - b.minZ) + thick * 2f

            val (wr, wg, wb) = when (sector) {
                WorldSector.METROPOLIS -> Triple(0.20f, 0.24f, 0.31f)
                WorldSector.MEGA_LAB -> Triple(0.26f, 0.32f, 0.38f)
                WorldSector.ABANDONED_INDUSTRY -> Triple(0.28f, 0.24f, 0.20f)
                WorldSector.WOODEN_VILLAGE -> Triple(0.26f, 0.21f, 0.16f)
            }
            val (tr, tg, tb) = when (sector) {
                WorldSector.METROPOLIS -> Triple(0.18f, 0.88f, 1.0f)
                WorldSector.MEGA_LAB -> Triple(0.24f, 0.96f, 0.94f)
                WorldSector.ABANDONED_INDUSTRY -> Triple(1.0f, 0.62f, 0.16f)
                WorldSector.WOODEN_VILLAGE -> Triple(1.0f, 0.72f, 0.28f)
            }

            val mb = MeshBuilder(1200)
            val tbMesh = MeshBuilder(320)
            val baseY = -1.2f

            // North / South / West / East enclosing walls
            mb.addBox(b.centerX, baseY, b.minZ - thick * 0.5f, spanX, wallH, thick, wr, wg, wb)
            mb.addBox(b.centerX, baseY, b.maxZ + thick * 0.5f, spanX, wallH, thick, wr, wg, wb)
            mb.addBox(b.minX - thick * 0.5f, baseY, b.centerZ, thick, wallH, spanZ, wr, wg, wb)
            mb.addBox(b.maxX + thick * 0.5f, baseY, b.centerZ, thick, wallH, spanZ, wr, wg, wb)

            // Sloped armor bastions at the 4 arena corners
            for (cx in floatArrayOf(b.minX - 0.8f, b.maxX + 0.8f)) {
                for (cz in floatArrayOf(b.minZ - 0.8f, b.maxZ + 0.8f)) {
                    mb.addTaperedBox(cx, baseY, cz, 7.2f, 7.2f, 4.4f, 4.4f, wallH + 4.5f, wr * 1.15f, wg * 1.15f, wb * 1.15f)
                }
            }

            // Glowing upper containment beacon strips
            tbMesh.addBox(b.centerX, wallH - 2.6f, b.minZ + 0.08f, spanX - 4f, 0.42f, 0.16f, tr, tg, tb)
            tbMesh.addBox(b.centerX, wallH - 2.6f, b.maxZ - 0.08f, spanX - 4f, 0.42f, 0.16f, tr, tg, tb)
            tbMesh.addBox(b.minX + 0.08f, wallH - 2.6f, b.centerZ, 0.16f, 0.42f, spanZ - 4f, tr, tg, tb)
            tbMesh.addBox(b.maxX - 0.08f, wallH - 2.6f, b.centerZ, 0.16f, 0.42f, spanZ - 4f, tr, tg, tb)

            // Matching solid BoxColliders along all 4 boundaries
            colliders.add(BoxCollider(b.minX - thick, b.maxX + thick, b.minZ - thick, b.minZ, -4f, wallH + 4f))
            colliders.add(BoxCollider(b.minX - thick, b.maxX + thick, b.maxZ, b.maxZ + thick, -4f, wallH + 4f))
            colliders.add(BoxCollider(b.minX - thick, b.minX, b.minZ - thick, b.maxZ + thick, -4f, wallH + 4f))
            colliders.add(BoxCollider(b.maxX, b.maxX + thick, b.minZ - thick, b.maxZ + thick, -4f, wallH + 4f))

            val (wv, wi) = mb.exportPosNormColor()
            val wallEnt = store.createMeshEntity(
                wv, wi, wallMat,
                floatArrayOf(b.centerX, wallH * 0.5f, b.centerZ),
                floatArrayOf(b.halfSpanX + 6f, wallH + 4f, b.halfSpanZ + 6f),
                castShadow = true, receiveShadow = true
            )
            val (tv, ti) = tbMesh.exportPosNormColor()
            val trimEnt = store.createMeshEntity(
                tv, ti, trimMat,
                floatArrayOf(b.centerX, wallH * 0.5f, b.centerZ),
                floatArrayOf(b.halfSpanX + 6f, wallH + 4f, b.halfSpanZ + 6f),
                castShadow = false, receiveShadow = false
            )
            registerSectorEntities(sector, intArrayOf(wallEnt, trimEnt))
        }
    }

    private fun registerSectorEntities(sector: WorldSector, entities: IntArray) {
        if (entities.isEmpty()) return
        val list = sectorEntities.getValue(sector)
        for (e in entities) list.add(e)
        if (sectorVisibleState[sector] == true) {
            scene.addEntities(entities)
        }
    }

    private fun placeSectorStatic(
        template: LoadedModelTemplate,
        instance: FilamentInstance,
        x: Float,
        y: Float,
        z: Float,
        rotYDeg: Float = 0f,
        rotXDeg: Float = 0f,
        extraScale: Float = 1f,
        extraScaleY: Float = extraScale,
        sector: WorldSector = TerrainSampler.classifySector(x, z)
    ) {
        store.placeStaticInstance(
            template = template,
            instance = instance,
            scene = scene,
            x = x,
            y = y,
            z = z,
            rotYDeg = rotYDeg,
            rotXDeg = rotXDeg,
            extraScale = extraScale,
            extraScaleY = extraScaleY,
            onEntities = { ints -> registerSectorEntities(sector, ints) }
        )
    }

    private fun updateSectorVisibility(targetSector: WorldSector?) {
        val wantLobby = (targetSector == null)
        if (wantLobby != lobbyVisible) {
            lobbyVisible = wantLobby
            if (lobbyOnlyEntities.isNotEmpty()) {
                val arr = lobbyOnlyEntities.toIntArray()
                if (wantLobby) scene.addEntities(arr) else scene.removeEntities(arr)
            }
        }
        for (sec in WorldSector.entries) {
            val shouldShow = (sec == targetSector)
            if (sectorVisibleState[sec] != shouldShow) {
                sectorVisibleState[sec] = shouldShow
                val list = sectorEntities.getValue(sec)
                if (list.isNotEmpty()) {
                    val arr = list.toIntArray()
                    if (shouldShow) scene.addEntities(arr) else scene.removeEntities(arr)
                }
            }
        }
    }

    private fun tryPlaceOptionalGlb(
        assetPath: String,
        heightMeters: Float,
        coords: List<FloatArray>,
        colliders: MutableList<BoxCollider>
    ) {
        if (coords.isEmpty() || !store.assetExists(assetPath)) return
        placeBuildingGrid(assetPath, heightMeters, coords, colliders)
    }

    private fun addPortalFrameColliders(
        cx: Float,
        baseY: Float,
        cz: Float,
        rotYDeg: Float,
        portalWidth: Float,
        height: Float,
        colliders: MutableList<BoxCollider>
    ) {
        val rad = Math.toRadians(rotYDeg.toDouble())
        val rightX = cos(rad).toFloat()
        val rightZ = -sin(rad).toFloat()
        val postOffset = (portalWidth * 0.5f) - 0.35f
        val halfThick = 0.45f
        for (sign in floatArrayOf(-1f, 1f)) {
            val px = cx + rightX * (postOffset * sign)
            val pz = cz + rightZ * (postOffset * sign)
            colliders.add(BoxCollider(px - halfThick, px + halfThick, pz - halfThick, pz + halfThick, baseY - 0.6f, baseY + height))
        }
    }

    private fun placeBuildingGrid(
        assetPath: String,
        heightMeters: Float,
        coords: List<FloatArray>,
        colliders: MutableList<BoxCollider>
    ) {
        val pal = if (assetPath.contains("building_")) AssetPalette.METROPOLIS else null
        val (tpl, insts) = store.loadInstanced(assetPath, coords.size, targetHeightMeters = heightMeters, castShadows = true, palette = pal)
        coords.forEachIndexed { idx, c ->
            val gy = TerrainSampler.getGroundHeight(c[0], c[1])
            insts[idx]?.let { placeSectorStatic(tpl, it, c[0], gy, c[1], rotYDeg = c[2]) }
            colliders.add(tpl.buildWorldCollider(c[0], gy, c[1], rotYDeg = c[2], shrinkXZ = 1.0f))
        }
    }

    private fun buildTerrainChunks() {
        // Strictly matte terrain (metallic = 0f, roughness = 0.96f) -> ZERO silver floor sheen!
        val terrainMat = store.createPbrMaterial(metallic = 0.0f, roughness = 0.96f)
        val start = -WorldConstants.WORLD_HALF_SIZE
        val chunkSize = WorldConstants.CHUNK_SIZE
        val steps = 40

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
    }

    private fun buildProjectileGrenadeAndMarkerMeshes() {
        val boltBuilder = MeshBuilder(160).apply {
            addSleekProjectileRound(10)
        }
        val (bVerts, bInds) = boltBuilder.exportPosNormColor()
        boltMatCarbine = store.createEmissiveMaterial(0.22f, 1.45f, 1.95f, hdrMult = 1.0f)
        boltMatScatter = store.createEmissiveMaterial(1.90f, 0.42f, 0.10f, hdrMult = 1.0f)
        boltMatRail = store.createEmissiveMaterial(0.24f, 1.95f, 0.65f, hdrMult = 1.0f)
        boltMatLaser = store.createEmissiveMaterial(2.20f, 0.22f, 1.65f, hdrMult = 1.0f)
        boltMatCryo = store.createEmissiveMaterial(0.38f, 1.65f, 2.35f, hdrMult = 1.0f)
        boltMatNova = store.createEmissiveMaterial(2.35f, 1.72f, 0.26f, hdrMult = 1.0f)
        boltMatEnemy = store.createEmissiveMaterial(1.95f, 0.16f, 0.14f, hdrMult = 1.0f)
        for (i in projectileEntities.indices) {
            projectileEntities[i] = store.createMeshEntity(
                bVerts, bInds, boltMatCarbine,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(1.2f, 1.2f, 1.6f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(projectileEntities[i])
            store.setEntityTransform(projectileEntities[i], 0f, -500f, 0f, 0f)
        }

        // Compact faceted sci-fi plasma frag grenade (~0.55x scale) with glowing energy core band
        val grenBuilder = MeshBuilder(200).apply {
            addCylinder(0f, -0.10f, 0f, 0.095f, 0.125f, 0.21f, 8, 0.22f, 0.26f, 0.32f)
            addTorusRing(0f, 0.01f, 0f, 0.132f, 0.026f, 10, 5, 1.0f, 0.28f, 0.12f)
            addBox(0f, 0.11f, 0f, 0.075f, 0.055f, 0.095f, 0.45f, 0.52f, 0.60f)
        }
        val (gVerts, gInds) = grenBuilder.exportPosNormColor()
        val grenMat = store.createPbrMaterial(
            metallic = 0.48f,
            roughness = 0.36f,
            emissiveR = 1.45f,
            emissiveG = 0.22f,
            emissiveB = 0.08f,
            emissiveStrengthNits = 1.0f,
            baseR = 0.85f,
            baseG = 0.88f,
            baseB = 0.94f
        )
        for (i in grenadeEntities.indices) {
            grenadeEntities[i] = store.createMeshEntity(
                gVerts, gInds, grenMat,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(0.4f, 0.4f, 0.4f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(grenadeEntities[i])
            store.setEntityTransform(grenadeEntities[i], 0f, -500f, 0f, 0f)
        }

        // Multi-lobed ragged combustion fireball cluster (zero smooth rubber spheres)
        val fxBuilder = MeshBuilder(320).apply {
            addFlameCluster()
        }
        val (fVerts, fInds) = fxBuilder.exportPosNormColor()
        // Realistic ACES thermal detonation spectrum:
        // blinding white-hot flash -> incandescent golden-amber ignition -> fiery vermilion flame -> deep crimson inferno
        fxMatFireFlash = store.createEmissiveMaterial(2.85f, 2.55f, 2.05f, hdrMult = 1.0f)
        fxMatFireCore = store.createEmissiveMaterial(2.20f, 0.92f, 0.16f, hdrMult = 1.0f)
        fxMatFireBurst = store.createEmissiveMaterial(1.62f, 0.24f, 0.03f, hdrMult = 1.0f)
        fxMatFireDeep = store.createEmissiveMaterial(1.25f, 0.09f, 0.015f, hdrMult = 1.0f)
        fxMatSpark = store.createEmissiveMaterial(2.20f, 0.56f, 0.10f, hdrMult = 1.0f)
        fxMatJetFlame = store.createEmissiveMaterial(1.75f, 0.36f, 0.04f, hdrMult = 1.0f)
        fxMatWeather = store.createEmissiveMaterial(0.76f, 0.86f, 1.0f, hdrMult = 1.15f)
        for (i in particleEntities.indices) {
            particleEntities[i] = store.createMeshEntity(
                fVerts, fInds, fxMatFireBurst,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(1.6f, 1.6f, 1.6f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(particleEntities[i])
            store.setEntityTransform(particleEntities[i], 0f, -500f, 0f, 0f)
        }

        // Velocity-oriented pointed shrapnel / spark needles
        val sparkBuilder = MeshBuilder(96).apply {
            addSparkStreak()
        }
        val (spVerts, spInds) = sparkBuilder.exportPosNormColor()
        for (i in sparkEntities.indices) {
            sparkEntities[i] = store.createMeshEntity(
                spVerts, spInds, fxMatSpark,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(1.0f, 1.0f, 1.0f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(sparkEntities[i])
            store.setEntityTransform(sparkEntities[i], 0f, -500f, 0f, 0f)
        }

        // Volumetric lit PBR charcoal-ash billowing smoke clusters with faint ember underglow
        val smokeBuilder = MeshBuilder(280).apply {
            addSmokeCluster()
        }
        val (sVerts, sInds) = smokeBuilder.exportPosNormColor()
        val smokeMat = store.createPbrMaterial(
            metallic = 0.0f,
            roughness = 0.94f,
            emissiveR = 0.24f,
            emissiveG = 0.05f,
            emissiveB = 0.01f,
            emissiveStrengthNits = 1.0f,
            baseR = 0.24f,
            baseG = 0.21f,
            baseB = 0.20f
        )
        for (i in smokeParticleEntities.indices) {
            smokeParticleEntities[i] = store.createMeshEntity(
                sVerts, sInds, smokeMat,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(1.6f, 1.6f, 1.6f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(smokeParticleEntities[i])
            store.setEntityTransform(smokeParticleEntities[i], 0f, -500f, 0f, 0f)
        }

        // Expanding 3D blast shockwave ring pool
        val shockBuilder = MeshBuilder(420).apply {
            addTorusRing(0f, 0f, 0f, 1.0f, 0.065f, 28, 6, 1.0f, 0.65f, 0.35f)
        }
        val (swV, swI) = shockBuilder.exportPosNormColor()
        val shockMat = store.createEmissiveMaterial(1.75f, 0.55f, 0.18f, hdrMult = 1.0f)
        for (i in shockwaveEntities.indices) {
            shockwaveEntities[i] = store.createMeshEntity(
                swV, swI, shockMat,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(14f, 1.5f, 14f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(shockwaveEntities[i])
            store.setEntityTransform(shockwaveEntities[i], 0f, -500f, 0f, 0f)
        }

        // Physical tumbling explosion debris shards (fake flat floor scorch discs intentionally omitted)
        val debrisBuilder = MeshBuilder(48).apply {
            addBox(0f, -0.32f, 0f, 1.0f, 0.65f, 1.35f, 0.36f, 0.32f, 0.29f)
        }
        val (dbV, dbI) = debrisBuilder.exportPosNormColor()
        val debrisMat = store.createPbrMaterial(metallic = 0.35f, roughness = 0.68f)
        for (i in debrisEntities.indices) {
            debrisEntities[i] = store.createMeshEntity(
                dbV, dbI, debrisMat,
                floatArrayOf(0f, 0f, 0f), floatArrayOf(1.2f, 1.2f, 1.2f),
                castShadow = false, receiveShadow = false
            )
            scene.addEntity(debrisEntities[i])
            store.setEntityTransform(debrisEntities[i], 0f, -500f, 0f, 0f)
        }

        val blueBuilder = MeshBuilder(48).apply { addSphere(0f, 0f, 0f, 0.14f, 4, 6, 1.0f, 1.0f, 1.0f) }
        val (blV, blI) = blueBuilder.exportPosNormColor()
        val blueMat = store.createEmissiveMaterial(0.20f, 1.45f, 2.20f, hdrMult = 1.0f)

        val redBuilder = MeshBuilder(48).apply { addSphere(0f, 0f, 0f, 0.14f, 4, 6, 1.0f, 1.0f, 1.0f) }
        val (rdV, rdI) = redBuilder.exportPosNormColor()
        val redMat = store.createEmissiveMaterial(2.35f, 0.25f, 0.14f, hdrMult = 1.0f)

        val lampOrbBuilder = MeshBuilder(48).apply { addSphere(0f, 0f, 0f, 0.11f, 4, 6, 1.0f, 1.0f, 1.0f) }
        val (loV, loI) = lampOrbBuilder.exportPosNormColor()
        val lampOrbMat = store.createEmissiveMaterial(2.15f, 2.10f, 1.65f, hdrMult = 1.0f)
        playerNightHeadlampOrb = store.createMeshEntity(loV, loI, lampOrbMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.2f, 0.2f, 0.2f))
        scene.addEntity(playerNightHeadlampOrb)
        store.setEntityTransform(playerNightHeadlampOrb, 0f, -500f, 0f, 0f)

        for (i in 0 until 14) {
            blueTeamMarkers[i] = store.createMeshEntity(blV, blI, blueMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.3f, 0.3f, 0.3f))
            redTeamMarkers[i] = store.createMeshEntity(rdV, rdI, redMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.3f, 0.3f, 0.3f))
            botNightHeadlampOrbs[i] = store.createMeshEntity(loV, loI, lampOrbMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.2f, 0.2f, 0.2f))
            scene.addEntity(blueTeamMarkers[i])
            scene.addEntity(redTeamMarkers[i])
            scene.addEntity(botNightHeadlampOrbs[i])
            store.setEntityTransform(blueTeamMarkers[i], 0f, -500f, 0f, 0f)
            store.setEntityTransform(redTeamMarkers[i], 0f, -500f, 0f, 0f)
            store.setEntityTransform(botNightHeadlampOrbs[i], 0f, -500f, 0f, 0f)
        }

        // Remade Sleek V-Wing Tactical Aero-Jetpack matching Obsidian-Titanium / Cyan / Gold Cyber Mech palette
        val packBuilder = MeshBuilder(640).apply {
            // Streamlined tapered obsidian-titanium central spine hugging the upper back tightly
            addTaperedBox(0f, -0.20f, -0.02f, 0.22f, 0.10f, 0.30f, 0.13f, 0.38f, 0.08f, 0.12f, 0.20f)
            // Sculpted collar fairing with gold elite trim crest
            addTaperedBox(0f, 0.18f, 0.01f, 0.30f, 0.12f, 0.18f, 0.08f, 0.09f, 0.12f, 0.17f, 0.26f)
            addBox(0f, 0.21f, -0.045f, 0.14f, 0.025f, 0.02f, 0.94f, 0.64f, 0.14f, emissive = 1.0f)
            // Swept-back V-wing left & right aero-pods tightly flanking the spine
            addTaperedBox(-0.18f, -0.08f, -0.04f, 0.13f, 0.11f, 0.22f, 0.09f, 0.30f, 0.10f, 0.14f, 0.22f)
            addTaperedBox(0.18f, -0.08f, -0.04f, 0.13f, 0.11f, 0.22f, 0.09f, 0.30f, 0.10f, 0.14f, 0.22f)
            // Sharp angled upper aero-fins sweeping outward like a fighter wing
            addTaperedBox(-0.27f, 0.08f, -0.08f, 0.12f, 0.045f, 0.04f, 0.03f, 0.24f, 0.14f, 0.20f, 0.30f)
            addTaperedBox(0.27f, 0.08f, -0.08f, 0.12f, 0.045f, 0.04f, 0.03f, 0.24f, 0.14f, 0.20f, 0.30f)
            // Glowing electric cyan fusion reactor core + wing intake slits + gold accent chevrons
            addCylinder(0f, -0.06f, -0.085f, 0.048f, 0.048f, 0.14f, 10, 0.12f, 0.96f, 1.0f, emissive = 1.0f)
            addTorusRing(0f, 0.01f, -0.09f, 0.056f, 0.012f, 12, 4, 0.18f, 0.98f, 1.0f, emissive = 1.0f)
            addBox(-0.18f, 0.10f, -0.095f, 0.10f, 0.025f, 0.02f, 0.14f, 0.96f, 1.0f, emissive = 1.0f)
            addBox(0.18f, 0.10f, -0.095f, 0.10f, 0.025f, 0.02f, 0.14f, 0.96f, 1.0f, emissive = 1.0f)
            addBox(-0.18f, -0.06f, -0.095f, 0.08f, 0.02f, 0.02f, 0.96f, 0.66f, 0.14f, emissive = 1.0f)
            addBox(0.18f, -0.06f, -0.095f, 0.08f, 0.02f, 0.02f, 0.96f, 0.66f, 0.14f, emissive = 1.0f)
            // Lower waist stabilizer latch
            addTaperedBox(0f, -0.24f, 0.0f, 0.16f, 0.08f, 0.22f, 0.09f, 0.06f, 0.06f, 0.09f, 0.14f)
        }
        val (pkV, pkI) = packBuilder.exportPosNormColor()
        val packMat = store.createPbrMaterial(metallic = 0.84f, roughness = 0.20f, emissiveR = 0.14f, emissiveG = 0.86f, emissiveB = 1.0f, emissiveStrengthNits = 1.25f)
        jetpackHousingEntity = store.createMeshEntity(pkV, pkI, packMat, floatArrayOf(0f, 0f, -0.03f), floatArrayOf(0.36f, 0.34f, 0.18f))

        val nozzleBuilder = MeshBuilder(96).apply {
            addCylinder(0f, -0.07f, 0f, 0.056f, 0.044f, 0.13f, 10, 0.12f, 0.16f, 0.24f)
            addTorusRing(0f, -0.07f, 0f, 0.054f, 0.013f, 10, 4, 0.14f, 0.94f, 1.0f, emissive = 1.0f)
        }
        val (nzV, nzI) = nozzleBuilder.exportPosNormColor()
        val nozzleMat = store.createPbrMaterial(metallic = 0.84f, roughness = 0.20f, emissiveR = 0.14f, emissiveG = 0.86f, emissiveB = 1.0f, emissiveStrengthNits = 1.2f)
        thrusterNozzleL = store.createMeshEntity(nzV, nzI, nozzleMat, floatArrayOf(0f, -0.07f, 0f), floatArrayOf(0.14f, 0.14f, 0.14f))
        thrusterNozzleR = store.createMeshEntity(nzV, nzI, nozzleMat, floatArrayOf(0f, -0.07f, 0f), floatArrayOf(0.14f, 0.14f, 0.14f))

        val outerPlumeBuilder = MeshBuilder(240).apply { addThrusterPlumeCone(topRadius = 0.088f, length = 1.0f, segments = 12) }
        val (opV, opI) = outerPlumeBuilder.exportPosNormColor()
        val outerPlumeMat = store.createEmissiveMaterial(0.14f, 0.72f, 2.25f, hdrMult = 1.0f)
        thrusterOuterL = store.createMeshEntity(opV, opI, outerPlumeMat, floatArrayOf(0f, -0.5f, 0f), floatArrayOf(0.3f, 1.2f, 0.3f))
        thrusterOuterR = store.createMeshEntity(opV, opI, outerPlumeMat, floatArrayOf(0f, -0.5f, 0f), floatArrayOf(0.3f, 1.2f, 0.3f))

        val corePlumeBuilder = MeshBuilder(240).apply { addThrusterPlumeCone(topRadius = 0.044f, length = 0.72f, segments = 10) }
        val (cpV, cpI) = corePlumeBuilder.exportPosNormColor()
        val corePlumeMat = store.createEmissiveMaterial(1.95f, 2.35f, 2.65f, hdrMult = 1.0f)
        thrusterCoreL = store.createMeshEntity(cpV, cpI, corePlumeMat, floatArrayOf(0f, -0.4f, 0f), floatArrayOf(0.2f, 0.9f, 0.2f))
        thrusterCoreR = store.createMeshEntity(cpV, cpI, corePlumeMat, floatArrayOf(0f, -0.4f, 0f), floatArrayOf(0.2f, 0.9f, 0.2f))

        for (ent in intArrayOf(jetpackHousingEntity, thrusterNozzleL, thrusterNozzleR, thrusterOuterL, thrusterOuterR, thrusterCoreL, thrusterCoreR)) {
            scene.addEntity(ent)
            store.setEntityTransform(ent, 0f, -500f, 0f, 0f)
        }

        // Hovering Medkit Repair Bot + pulsing emerald scanning cone & ground ring (active during player respawn recovery!)
        val medBotBuilder = MeshBuilder(360).apply {
            addSphere(0f, 0f, 0f, 0.24f, 8, 12, 0.88f, 0.96f, 0.94f)
            addTorusRing(0f, 0f, 0f, 0.32f, 0.036f, 18, 6, 0.14f, 1.0f, 0.56f, emissive = 1.0f)
            addBox(0f, 0f, 0.23f, 0.18f, 0.055f, 0.03f, 0.12f, 1.0f, 0.52f, emissive = 1.0f)
            addBox(0f, 0f, 0.23f, 0.055f, 0.18f, 0.03f, 0.12f, 1.0f, 0.52f, emissive = 1.0f)
            addCylinder(0f, -0.18f, 0f, 0.06f, 0.11f, 0.08f, 8, 0.10f, 0.18f, 0.16f)
        }
        val (mbV, mbI) = medBotBuilder.exportPosNormColor()
        val medBotMat = store.createPbrMaterial(metallic = 0.55f, roughness = 0.26f, emissiveR = 0.12f, emissiveG = 1.0f, emissiveB = 0.54f, emissiveStrengthNits = 1.3f)
        medkitBotEntity = store.createMeshEntity(mbV, mbI, medBotMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.4f, 0.4f, 0.4f), castShadow = false, receiveShadow = false)
        scene.addEntity(medkitBotEntity)
        store.setEntityTransform(medkitBotEntity, 0f, -500f, 0f, 0f)

        val scanConeBuilder = MeshBuilder(140).apply { addThrusterPlumeCone(topRadius = 0.12f, length = 1.85f, segments = 12) }
        val (scV, scI) = scanConeBuilder.exportPosNormColor()
        val scanConeMat = store.createEmissiveMaterial(0.14f, 1.25f, 0.62f, hdrMult = 0.9f)
        medkitScanConeEntity = store.createMeshEntity(scV, scI, scanConeMat, floatArrayOf(0f, -0.9f, 0f), floatArrayOf(0.8f, 2.0f, 0.8f), castShadow = false, receiveShadow = false)
        scene.addEntity(medkitScanConeEntity)
        store.setEntityTransform(medkitScanConeEntity, 0f, -500f, 0f, 0f)

        val medRingBuilder = MeshBuilder(180).apply { addTorusRing(0f, 0f, 0f, 1.05f, 0.045f, 24, 6, 0.14f, 1.0f, 0.56f, emissive = 1.0f) }
        val (mrV, mrI) = medRingBuilder.exportPosNormColor()
        val medRingMat = store.createEmissiveMaterial(0.14f, 1.55f, 0.72f, hdrMult = 1.15f)
        medkitScanRingEntity = store.createMeshEntity(mrV, mrI, medRingMat, floatArrayOf(0f, 0f, 0f), floatArrayOf(1.2f, 0.2f, 1.2f), castShadow = false, receiveShadow = false)
        scene.addEntity(medkitScanRingEntity)
        store.setEntityTransform(medkitScanRingEntity, 0f, -500f, 0f, 0f)

        // Subtle visible glowing torch beam cone extending from player mech headlamp at night
        val torchBeamBuilder = MeshBuilder(120).apply { addThrusterPlumeCone(topRadius = 0.12f, length = 5.5f, segments = 10) }
        val (tbV, tbI) = torchBeamBuilder.exportPosNormColor()
        val torchBeamMat = store.createEmissiveMaterial(0.32f, 0.52f, 0.68f, hdrMult = 0.65f)
        playerTorchBeamEntity = store.createMeshEntity(tbV, tbI, torchBeamMat, floatArrayOf(0f, -2.7f, 0f), floatArrayOf(1.2f, 5.5f, 1.2f), castShadow = false, receiveShadow = false)
        scene.addEntity(playerTorchBeamEntity)
        store.setEntityTransform(playerTorchBeamEntity, 0f, -500f, 0f, 0f)

        // Distinct glowing ground rings under randomized Health (emerald), Grenade (amber), and Ammo (cyan) pickups
        pickupMatHealth = store.createEmissiveMaterial(0.14f, 1.65f, 0.68f, hdrMult = 1.2f)
        pickupMatGrenade = store.createEmissiveMaterial(1.85f, 0.72f, 0.14f, hdrMult = 1.2f)
        pickupMatAmmo = store.createEmissiveMaterial(0.16f, 1.45f, 2.0f, hdrMult = 1.2f)
        val pRingBuilder = MeshBuilder(180).apply { addTorusRing(0f, 0f, 0f, 0.72f, 0.048f, 20, 6, 1f, 1f, 1f, emissive = 1.0f) }
        val (prV, prI) = pRingBuilder.exportPosNormColor()
        for (i in simulation.supplyPickups.indices) {
            val mat = when (simulation.supplyPickups[i].type) {
                PickupType.HEALTH -> pickupMatHealth
                PickupType.GRENADE -> pickupMatGrenade
                PickupType.AMMO -> pickupMatAmmo
            }
            val e = store.createMeshEntity(prV, prI, mat, floatArrayOf(0f, 0f, 0f), floatArrayOf(0.9f, 0.2f, 0.9f), castShadow = false, receiveShadow = false)
            scene.addEntity(e)
            store.setEntityTransform(e, 0f, -500f, 0f, 0f)
            pickupGlowRings.add(e)
        }

        // Expanded live glowing exhaust plumes for all combat skimmers/tankers (10) & flying jets (6)
        val combatPlumeBuilder = MeshBuilder(140).apply { addThrusterPlumeCone(topRadius = 0.34f, length = 2.2f, segments = 10) }
        val (cmV, cmI) = combatPlumeBuilder.exportPosNormColor()
        val combatPlumeMat = store.createEmissiveMaterial(0.18f, 0.88f, 2.2f, hdrMult = 1.4f)
        for (i in 0 until 10) {
            val e = store.createMeshEntity(cmV, cmI, combatPlumeMat, floatArrayOf(0f, -1.1f, 0f), floatArrayOf(0.6f, 2.4f, 0.6f), castShadow = false, receiveShadow = false)
            scene.addEntity(e)
            store.setEntityTransform(e, 0f, -500f, 0f, 0f)
            vehThrusterEntities.add(e)
        }
        for (i in 0 until 6) {
            val e = store.createMeshEntity(cmV, cmI, combatPlumeMat, floatArrayOf(0f, -1.1f, 0f), floatArrayOf(0.8f, 3.0f, 0.8f), castShadow = false, receiveShadow = false)
            scene.addEntity(e)
            store.setEntityTransform(e, 0f, -500f, 0f, 0f)
            aircraftThrusterEntities.add(e)
        }

        // Battle Royale 3D glowing safe-zone storm barrier ring (unit radius scaled by matchManager.zoneRadius)
        val zoneBuilder = MeshBuilder(1400).apply { addZoneWallRing(radius = 1.0f, height = 38f, segments = 48) }
        val (zwV, zwI) = zoneBuilder.exportPosNormColor()
        val zoneMat = store.createEmissiveMaterial(0.16f, 0.92f, 2.15f, hdrMult = 1.0f)
        brZoneWallEntity = store.createMeshEntity(zwV, zwI, zoneMat, floatArrayOf(0f, 18f, 0f), floatArrayOf(1.2f, 22f, 1.2f), castShadow = false, receiveShadow = false)
        scene.addEntity(brZoneWallEntity)
        store.setEntityTransform(brZoneWallEntity, 0f, -500f, 0f, 0f)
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

        // 1. Update Active Player Character, True Knee-Bend Squat, Shooting Pitch & Real 3D Weapon Grip
        val playerHandle = if (activeSkin == OperativeSkin.CYBER) cyberPlayer else soldierPlayer
        val isLobby = simulation.isLobbyPreview
        val showNightBeacons = !isLobby && simulation.atmosphere.nightFactor > 0.28f
        val activeSector = simulation.matchManager.sector
        if (isArenaLoaded) {
            val visKey = if (isLobby) "LOBBY" else activeSector.name
            if (visKey != lastVisibilityKey) {
                lastVisibilityKey = visKey
                updateSectorVisibility(if (isLobby) null else activeSector)
            }
        }

        if (!isLobby && !simulation.matchManager.playerAlive) {
            val fallT = (simulation.playerDeathElapsedSec / 0.65f).coerceIn(0f, 1f)
            val fallEase = fallT * fallT * (3f - 2f * fallT)
            val modelYawOffset = if (activeSkin == OperativeSkin.SOLDIER) 180f else 0f
            store.setEntityTransform(
                rootEntity = playerHandle.rootEntity,
                x = simulation.playerX,
                y = simulation.playerY + playerHandle.groundOffsetY * (1f - fallEase * 0.85f) - fallEase * 0.68f,
                z = simulation.playerZ,
                rotYDeg = simulation.playerYawDeg + modelYawOffset,
                rotXDeg = fallEase * 82f,
                scale = playerHandle.baseScale,
                centerOffsetX = playerHandle.centerOffsetX,
                centerOffsetZ = playerHandle.centerOffsetZ
            )
            playerHandle.updateAnimation(
                clipKeywords = listOf("Death", "Dead", "Die", "Idle"),
                dt = dt,
                playbackMode = AnimPlaybackMode.CLAMP_ONCE
            )
            store.setEntityTransform(playerNightHeadlampOrb, 0f, -500f, 0f, 0f)
            store.setEntityTransform(playerTorchBeamEntity, 0f, -500f, 0f, 0f)
            hideAllEquippedGuns()
            hideThrusters()

            // Hovering Medkit Repair Bot orbits & scans fallen mech in respawn modes until blink redeployment!
            if (simulation.matchManager.allowsMidMatchRespawn()) {
                val orbitAng = t * 2.4f
                val bx = simulation.playerX + cos(orbitAng) * 0.72f
                val bz = simulation.playerZ + sin(orbitAng) * 0.72f
                val by = simulation.playerY + 1.95f + sin(t * 4.2f) * 0.14f
                store.setEntityTransform(medkitBotEntity, bx, by, bz, rotYDeg = (-t * 110f) % 360f, scale = 1.0f)
                store.setEntityTransform(medkitScanConeEntity, bx, by - 0.12f, bz, rotYDeg = (t * 90f) % 360f, scale = 1.0f, scaleY = 1.05f, scaleZ = 1.0f)
                val ringPulse = 0.88f + 0.16f * sin(t * 5.6f)
                val scanLift = ((t * 1.35f) % 1.0f) * 0.95f
                store.setEntityTransform(medkitScanRingEntity, simulation.playerX, simulation.playerY + 0.14f + scanLift, simulation.playerZ, 0f, scale = ringPulse, scaleY = 1f, scaleZ = ringPulse)
            } else {
                store.setEntityTransform(medkitBotEntity, 0f, -500f, 0f, 0f)
                store.setEntityTransform(medkitScanConeEntity, 0f, -500f, 0f, 0f)
                store.setEntityTransform(medkitScanRingEntity, 0f, -500f, 0f, 0f)
            }
        } else {
            store.setEntityTransform(medkitBotEntity, 0f, -500f, 0f, 0f)
            store.setEntityTransform(medkitScanConeEntity, 0f, -500f, 0f, 0f)
            store.setEntityTransform(medkitScanRingEntity, 0f, -500f, 0f, 0f)
            val speedSq = simulation.playerVx * simulation.playerVx + simulation.playerVz * simulation.playerVz
            val isMovingNow = !isLobby && speedSq > 0.45f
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
                    speedSq > 0.8f -> listOf("Walk", "Run")
                    else -> listOf("Idle_Gun_Pointing", "Idle_Neutral", "Idle")
                }
                else -> when {
                    speedSq > 95f -> listOf("Run", "Walk")
                    speedSq > 0.8f -> listOf("Walk", "Run")
                    else -> listOf("Idle")
                }
            }
            val modelYawOffset = if (activeSkin == OperativeSkin.SOLDIER) 180f else 0f
            val crouchW = if (isLobby) 0f else simulation.crouchBlend
            val yawToRender = if (isLobby) simulation.lobbyYawDeg else simulation.playerYawDeg

            val isStill = isLobby || (speedSq < 0.8f && simulation.isGrounded)
            val breathAmt = if (isStill) 1.0f else 0.15f
            val aimWeight = when {
                isLobby -> if (activeSkin == OperativeSkin.SOLDIER) 0.78f else 0.35f
                isShootingOrAiming -> (simulation.shootStanceTimer / 0.35f).coerceIn(0f, 1f).coerceAtLeast(if (simulation.input.aiming) 1f else 0.82f)
                else -> if (activeSkin == OperativeSkin.SOLDIER) 0.78f else 0.48f
            }
            val jumpKnee = if (isLobby) 0f else simulation.jumpAirBlend
            val speedMult = when {
                isLobby -> 0.85f
                speedSq > 95f -> 1.24f
                crouchW > 0.3f && speedSq > 0.4f -> 0.68f
                speedSq > 0.4f -> 0.96f
                else -> 0.85f
            }

            // Set rootEntity transform BEFORE updateAnimation so sagittal crouch leg solver reads current-frame rootWorldMat!
            val footClearance = if (playerHandle.isMixamoRig) (0.05f - crouchW * 0.28f) else 0.05f
            store.setEntityTransform(
                rootEntity = playerHandle.rootEntity,
                x = simulation.playerX,
                y = simulation.playerY + playerHandle.groundOffsetY + footClearance,
                z = simulation.playerZ,
                rotYDeg = yawToRender + modelYawOffset,
                scale = playerHandle.baseScale,
                centerOffsetX = playerHandle.centerOffsetX,
                centerOffsetZ = playerHandle.centerOffsetZ
            )

            playerHandle.updateAnimation(
                clipKeywords = animClips,
                dt = dt,
                speedMultiplier = speedMult,
                breathPhase = t * 2.3f,
                breathAmount = breathAmt,
                aimStanceWeight = aimWeight,
                recoilAmount = if (isLobby) 0f else simulation.recoilAmount,
                jumpKneeWeight = jumpKnee,
                crouchWeight = crouchW,
                aimPitchDeg = if (isLobby) 0f else simulation.cameraPitchDeg,
                isMoving = isMovingNow
            )

            if (showNightBeacons) {
                val yr = Math.toRadians(yawToRender.toDouble()).toFloat()
                val fx = sin(yr); val fz = cos(yr)
                val lampY = simulation.playerY + 1.66f - crouchW * 0.36f
                val lampX = simulation.playerX + fx * 0.24f
                val lampZ = simulation.playerZ + fz * 0.24f
                store.setEntityTransform(playerNightHeadlampOrb, lampX, lampY, lampZ, 0f)
                store.setEntityTransform(
                    playerTorchBeamEntity,
                    lampX + fx * 0.2f, lampY - 0.04f, lampZ + fz * 0.2f,
                    yawToRender,
                    rotXDeg = (90f + simulation.cameraPitchDeg * 0.65f).coerceIn(45f, 130f),
                    scale = 1.0f,
                    scaleY = 1.0f,
                    scaleZ = 1.0f
                )
            } else {
                store.setEntityTransform(playerNightHeadlampOrb, 0f, -500f, 0f, 0f)
                store.setEntityTransform(playerTorchBeamEntity, 0f, -500f, 0f, 0f)
            }

            syncEquippedGunToHand(playerHandle, yawToRender, aimWeight, crouchW)
            syncJetpackThrusters(playerHandle, yawToRender, crouchW, speedSq, isLobby, t)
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
                for (e in pickupGlowRings) store.setEntityTransform(e, 0f, -500f, 0f, 0f)
                store.setEntityTransform(medkitBotEntity, 0f, -500f, 0f, 0f)
                store.setEntityTransform(medkitScanConeEntity, 0f, -500f, 0f, 0f)
                store.setEntityTransform(medkitScanRingEntity, 0f, -500f, 0f, 0f)
                store.setEntityTransform(playerTorchBeamEntity, 0f, -500f, 0f, 0f)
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
                for (i in sparkEntities.indices) {
                    if (prevSparkActive[i]) {
                        prevSparkActive[i] = false
                        store.setEntityTransform(sparkEntities[i], 0f, -500f, 0f, 0f)
                    }
                }
                for (i in shockwaveEntities.indices) {
                    if (prevShockActive[i]) {
                        prevShockActive[i] = false
                        store.setEntityTransform(shockwaveEntities[i], 0f, -500f, 0f, 0f)
                    }
                }
                for (i in debrisEntities.indices) {
                    if (prevDebrisActive[i]) {
                        prevDebrisActive[i] = false
                        store.setEntityTransform(debrisEntities[i], 0f, -500f, 0f, 0f)
                    }
                }
                store.setEntityTransform(brZoneWallEntity, 0f, -500f, 0f, 0f)
                for (i in doorLeftEntities.indices) {
                    store.setEntityTransform(doorLeftEntities[i], 0f, -500f, 0f, 0f)
                    store.setEntityTransform(doorRightEntities[i], 0f, -500f, 0f, 0f)
                }
                for (i in boostPadHandles.indices) {
                    store.setEntityTransform(boostPadHandles[i].second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                    store.setEntityTransform(boostPadRingEntities[i], 0f, -500f, 0f, 0f)
                }
                for (e in vehThrusterEntities) store.setEntityTransform(e, 0f, -500f, 0f, 0f)
                for (e in aircraftThrusterEntities) store.setEntityTransform(e, 0f, -500f, 0f, 0f)
                hideThrusters()
            } else {
                // Hide the Lab inspection drone once when deploying out to the combat arena
                if (droneHandles.isNotEmpty()) {
                    store.setEntityTransform(droneHandles.last().rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
                }
            }
        }

        if (isLobby) {
            // Animate interactive hangar stations: Vehicle Bay tank/skimmer, Armory guns, Helipad Jet, Radar & Turret
            val lx = WorldSimulation.LAB_CENTER_X
            val lz = WorldSimulation.LAB_CENTER_Z
            val turnYaw = simulation.garageTurntableYawDeg
            val armoryYaw = simulation.armoryTurntableYawDeg
            val helipadYaw = simulation.helipadTurntableYawDeg

            // Animate armored hydraulic Tank Turntable Base + tank + scan ring
            if (labTankPedestalEntity != 0) {
                store.setEntityTransform(labTankPedestalEntity, lx + 11.4f, 0f, lz + 0.2f, rotYDeg = turnYaw)
            }
            if (lobbyTankScanRingEntity != 0) {
                val scanY = 0.85f + (sin(t * 1.45f) * 0.5f + 0.5f) * 2.15f
                store.setEntityTransform(lobbyTankScanRingEntity, lx + 11.4f, scanY, lz + 0.2f, rotYDeg = (t * 48f) % 360f, scale = 1.04f, scaleY = 1f, scaleZ = 1.04f)
            }
            labShowcaseRover?.let { (tpl, inst) ->
                store.setEntityTransform(
                    rootEntity = inst.root,
                    x = lx + 11.4f,
                    y = labVehiclePadTopY + tpl.groundOffsetY,
                    z = lz + 0.2f,
                    rotYDeg = turnYaw - 45f,
                    scale = tpl.baseScale,
                    centerOffsetX = tpl.centerOffsetX,
                    centerOffsetZ = tpl.centerOffsetZ
                )
            }

            // Hover Skimmer with animated hover bob, glowing downwash ring & live twin rear thruster plumes!
            val skimmerX = lx + 12.2f
            val skimmerZ = lz - 6.4f
            val skimmerHover = sin(t * 2.1f) * 0.14f
            val skimmerY = 0.92f + skimmerHover
            val skimmerYaw = -132f + sin(t * 0.7f) * 6f
            labShowcaseSkimmer?.let { (tpl, inst) ->
                store.setEntityTransform(
                    rootEntity = inst.root,
                    x = skimmerX,
                    y = skimmerY,
                    z = skimmerZ,
                    rotYDeg = skimmerYaw,
                    rotXDeg = sin(t * 1.4f) * 2.2f,
                    scale = tpl.baseScale * 0.45f,
                    centerOffsetX = tpl.centerOffsetX * 0.45f,
                    centerOffsetZ = tpl.centerOffsetZ * 0.45f
                )
            }
            if (lobbySkimmerGlowEntity != 0) {
                val pScale = 0.94f + sin(t * 4.5f) * 0.08f
                store.setEntityTransform(lobbySkimmerGlowEntity, skimmerX, 0.22f, skimmerZ, 0f, scale = pScale, scaleY = 1f, scaleZ = pScale)
            }
            val skRad = Math.toRadians(skimmerYaw.toDouble()).toFloat()
            val skBackX = -sin(skRad); val skBackZ = -cos(skRad)
            val skRightX = -cos(skRad); val skRightZ = sin(skRad)
            val skFlicker = 0.72f + 0.18f * sin(t * 36f)
            if (lobbySkimmerPlumeL != 0) {
                store.setEntityTransform(lobbySkimmerPlumeL, skimmerX + skBackX * 2.2f - skRightX * 0.48f, skimmerY + 0.35f, skimmerZ + skBackZ * 2.2f - skRightZ * 0.48f, skimmerYaw, rotXDeg = 90f, scale = 0.65f, scaleY = skFlicker * 0.75f, scaleZ = 0.65f)
                store.setEntityTransform(lobbySkimmerPlumeR, skimmerX + skBackX * 2.2f + skRightX * 0.48f, skimmerY + 0.35f, skimmerZ + skBackZ * 2.2f + skRightZ * 0.48f, skimmerYaw, rotXDeg = 90f, scale = 0.65f, scaleY = skFlicker * 0.75f, scaleZ = 0.65f)
            }

            // Helipad Jet with pre-flight cyan scan ring & live twin rear afterburner idle plumes!
            val jetX = lx + 0.5f
            val jetZ = lz - 12.6f
            labShowcaseJet?.let { (tpl, inst) ->
                store.setEntityTransform(
                    rootEntity = inst.root,
                    x = jetX,
                    y = labHeliStandTopY + tpl.groundOffsetY * 0.85f + 0.04f,
                    z = jetZ,
                    rotYDeg = helipadYaw,
                    scale = tpl.baseScale * 0.85f,
                    scaleY = tpl.baseScaleY * 0.85f,
                    centerOffsetX = tpl.centerOffsetX * 0.85f,
                    centerOffsetZ = tpl.centerOffsetZ * 0.85f
                )
            }
            if (lobbyJetScanRingEntity != 0) {
                val jScanY = labHeliStandTopY + 0.45f + (sin(t * 1.15f + 1.2f) * 0.5f + 0.5f) * 2.4f
                store.setEntityTransform(lobbyJetScanRingEntity, jetX, jScanY, jetZ, rotYDeg = (-t * 34f) % 360f, scale = 1.52f, scaleY = 1f, scaleZ = 1.52f)
            }
            val jRad = Math.toRadians(helipadYaw.toDouble()).toFloat()
            val jBackX = -sin(jRad); val jBackZ = -cos(jRad)
            val jRightX = -cos(jRad); val jRightZ = sin(jRad)
            val jFlicker = 0.58f + 0.16f * sin(t * 42f)
            if (lobbyJetPlumeL != 0) {
                store.setEntityTransform(lobbyJetPlumeL, jetX + jBackX * 4.35f - jRightX * 0.88f, labHeliStandTopY + 1.05f, jetZ + jBackZ * 4.35f - jRightZ * 0.88f, helipadYaw, rotXDeg = 90f, scale = 0.85f, scaleY = jFlicker, scaleZ = 0.85f)
                store.setEntityTransform(lobbyJetPlumeR, jetX + jBackX * 4.35f + jRightX * 0.88f, labHeliStandTopY + 1.05f, jetZ + jBackZ * 4.35f + jRightZ * 0.88f, helipadYaw, rotXDeg = 90f, scale = 0.85f, scaleY = jFlicker, scaleZ = 0.85f)
            }

            // Sliding Lobby Launch Blast Door leaves (open smoothly when player taps DEPLOY)
            if (lobbyDoorLeftEntity != 0) {
                val slide = simulation.lobbyDoorOpenFrac * 5.8f
                store.setEntityTransform(lobbyDoorLeftEntity, lx + 0.5f - 3.22f - slide, 0f, lz - 20.6f, 0f)
                store.setEntityTransform(lobbyDoorRightEntity, lx + 0.5f + 3.22f + slide, 0f, lz - 20.6f, 0f)
            }

            // Lively Holographic Globe, Orbiting Rings & Pulsing Telemetry Bars above the sci-fi computers
            if (lobbyHoloGlobeEntity != 0) {
                store.setEntityTransform(lobbyHoloGlobeEntity, lx - 5.2f, 2.25f + sin(t * 2.1f) * 0.08f, lz - 3.6f, rotYDeg = (t * 36f) % 360f, rotXDeg = 18f)
                store.setEntityTransform(lobbyHoloRingAEntity, lx - 5.2f, 2.25f + sin(t * 2.1f) * 0.08f, lz - 3.6f, rotYDeg = (-t * 48f) % 360f, rotXDeg = 35f)
                store.setEntityTransform(lobbyHoloRingBEntity, lx + 5.8f, 2.15f + sin(t * 1.9f + 0.8f) * 0.08f, lz + 4.6f, rotYDeg = (t * 42f) % 360f, rotXDeg = 22f)
            }
            for (i in lobbyDataBarEntities.indices) {
                val isLeft = i < 4
                val bx = if (isLeft) (lx - 10.6f + (i - 1.5f) * 0.22f) else (lx + 5.8f + ((i - 4) - 1.5f) * 0.22f)
                val bz = if (isLeft) (lz + 2.8f) else (lz + 4.6f)
                val barH = 0.28f + (sin(t * 4.2f + i * 1.15f) * 0.5f + 0.5f) * 0.65f
                store.setEntityTransform(lobbyDataBarEntities[i], bx, 1.55f, bz, 0f, scale = 1f, scaleY = barH, scaleZ = 1f)
            }

            labArmoryCarbine?.let { (tpl, inst) ->
                store.setEntityTransform(inst.root, lx - 11.35f, 2.38f + sin(t * 2.2f) * 0.04f, lz - 1.8f, rotYDeg = armoryYaw, scale = tpl.baseScale * 1.55f)
            }
            labArmorySmg?.let { (tpl, inst) ->
                store.setEntityTransform(inst.root, lx - 11.35f, 1.68f + sin(t * 2.2f + 1.1f) * 0.04f, lz - 1.8f, rotYDeg = armoryYaw + 35f, scale = tpl.baseScale * 1.55f)
            }
            labArmoryRail?.let { (tpl, inst) ->
                store.setEntityTransform(inst.root, lx - 11.35f, 0.98f + sin(t * 2.2f + 2.2f) * 0.04f, lz - 1.8f, rotYDeg = armoryYaw - 35f, scale = tpl.baseScale * 1.55f)
            }
            // Moved turret cleanly clear of pylon0 (was at lx+17.5, lz-8.2 overlapping pylon at lx+16.8, lz-8.8)
            labAnimatedTurret?.let { (tpl, inst) ->
                store.setEntityTransform(inst.root, lx + 18.2f, tpl.groundOffsetY, lz - 12.6f, rotYDeg = -135f + sin(t * 1.25f) * 38f, scale = tpl.baseScale)
            }
            // Shifted radar antennas cleanly out into clear corners with zero collisions!
            labAnimatedRadarA?.let { (tpl, inst) ->
                store.setEntityTransform(inst.root, lx - 18.8f, tpl.groundOffsetY, lz - 16.0f, rotYDeg = (t * 42f) % 360f, scale = tpl.baseScale * 0.85f)
            }
            labAnimatedRadarB?.let { (tpl, inst) ->
                store.setEntityTransform(inst.root, lx + 18.8f, tpl.groundOffsetY, lz + 13.0f, rotYDeg = (-t * 42f) % 360f, scale = tpl.baseScale * 0.85f)
            }
            labCoreVessel?.let { (tpl, inst) ->
                store.setEntityTransform(inst.root, lx - 14.5f, tpl.groundOffsetY, lz + 9.5f, rotYDeg = (t * 16f) % 360f, scale = tpl.baseScale)
            }

            // In Lobby, animate the Lab inspection drone + active particles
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

        // 2. Update Bots + Distinct Team Coloring + Humanoid & Mech Motion + Night Headlamps
        val camX = simulation.camX
        val camZ = simulation.camZ
        val myTeam = simulation.matchManager.playerTeam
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
                    store.setEntityTransform(botNightHeadlampOrbs[i], 0f, -500f, 0f, 0f)
                }
                continue
            }
            prevBotVisible[i] = true
            if (botTeamTinted[i] != bot.team) {
                botTeamTinted[i] = bot.team
                val isAlly = (myTeam != TeamSide.NONE && bot.team == myTeam)
                store.tintBotTeamMaterials(handle.instance, isAlly = isAlly)
            }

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
                val bFall = (bot.deathTimer / 0.65f).coerceIn(0f, 1f)
                val bEase = bFall * bFall * (3f - 2f * bFall)
                store.setEntityTransform(
                    rootEntity = handle.rootEntity,
                    x = bot.x,
                    y = bot.y + handle.groundOffsetY * (1f - bEase * 0.85f) - bEase * 0.55f,
                    z = bot.z,
                    rotYDeg = bot.yawDeg,
                    rotXDeg = bEase * 76f,
                    scale = handle.baseScale,
                    centerOffsetX = handle.centerOffsetX,
                    centerOffsetZ = handle.centerOffsetZ
                )
                store.setEntityTransform(blueTeamMarkers[i], 0f, -500f, 0f, 0f)
                store.setEntityTransform(redTeamMarkers[i], 0f, -500f, 0f, 0f)
                store.setEntityTransform(botNightHeadlampOrbs[i], 0f, -500f, 0f, 0f)
                continue
            }

            val isHumanoidBot = (i % 5 != 4 && i % 3 != 1 && (i % 4 == 0 || i % 4 == 2))
            val isShooting = bot.fireTimer < 0.28f && bot.hasVisualTarget
            if (animateThisFrame) {
                val (clips, mode) = when {
                    i % 4 == 0 && isHumanoidBot && bot.isMoving -> listOf("Run_Shoot", "Run", "Walk") to AnimPlaybackMode.LOOP
                    i % 4 == 0 && isHumanoidBot && isShooting -> listOf("Idle_Gun_Shoot", "Idle_Gun_Pointing", "Idle") to AnimPlaybackMode.LOOP
                    isShooting -> listOf("Shoot", "Attack", "Idle") to AnimPlaybackMode.PING_PONG_HALF
                    !bot.isMoving -> listOf("Idle_Gun_Pointing", "Idle", "Walk") to AnimPlaybackMode.PING_PONG_HALF
                    else -> listOf("Walk", "Run", "Idle") to AnimPlaybackMode.LOOP
                }
                val dtStep = if (distSq < 56f * 56f) dt else dt * 2f
                handle.updateAnimation(
                    clipKeywords = clips,
                    dt = dtStep,
                    speedMultiplier = if (bot.isMoving) 1.04f else 0.85f,
                    playbackMode = mode,
                    aimStanceWeight = if (isHumanoidBot) (if (isShooting) 0.92f else 0.65f) else 0f,
                    recoilAmount = if (isShooting) 0.45f else 0f,
                    isMoving = bot.isMoving
                )
            }
            val droneHoverY = if (i % 5 != 4 && i % 3 == 1) 1.15f else 0f
            val footClearance = when {
                i % 5 == 4 -> 0.13f
                i % 3 != 1 -> 0.08f
                else -> 0.05f
            }
            val botYawOffset = if (handle.isMixamoRig) 180f else 0f
            store.setEntityTransform(
                rootEntity = handle.rootEntity,
                x = bot.x,
                y = bot.y + handle.groundOffsetY + footClearance + droneHoverY,
                z = bot.z,
                rotYDeg = bot.yawDeg + botYawOffset,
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
            if (showNightBeacons) {
                val yr = Math.toRadians(bot.yawDeg.toDouble()).toFloat()
                val lampY = bot.y + droneHoverY + if (bot.archetype == BotArchetype.HEAVY) 2.55f else 1.62f
                store.setEntityTransform(botNightHeadlampOrbs[i], bot.x + sin(yr) * 0.35f, lampY, bot.z + cos(yr) * 0.35f, 0f)
            } else {
                store.setEntityTransform(botNightHeadlampOrbs[i], 0f, -500f, 0f, 0f)
            }
        }

        // 3. Randomized Pickups (Health = Emerald, Grenade = Amber, Ammo = Cyan) & Objective Zone Beacons
        val pickupRm = engine.renderableManager
        for (i in pickupHandles.indices) {
            val sp = simulation.supplyPickups[i]
            val (tpl, inst) = pickupHandles[i]
            val ringE = pickupGlowRings.getOrNull(i) ?: 0
            if (!sp.available || sp.sector != activeSector) {
                store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                if (ringE != 0) store.setEntityTransform(ringE, 0f, -500f, 0f, 0f)
            } else {
                val gy = TerrainSampler.getGroundHeight(sp.x, sp.z)
                val bobY = gy + 0.42f + sin(t * 2.8f + i) * 0.14f
                store.setEntityTransform(inst.root, sp.x, bobY + tpl.groundOffsetY, sp.z, rotYDeg = (t * 72f) % 360f, scale = tpl.baseScale)
                if (ringE != 0) {
                    val ri = pickupRm.getInstance(ringE)
                    if (ri != 0) {
                        val mat = when (sp.type) {
                            PickupType.HEALTH -> pickupMatHealth
                            PickupType.GRENADE -> pickupMatGrenade
                            PickupType.AMMO -> pickupMatAmmo
                        }
                        pickupRm.setMaterialInstanceAt(ri, 0, mat)
                    }
                    val pulse = 0.90f + 0.15f * sin(t * 4.2f + i)
                    store.setEntityTransform(ringE, sp.x, gy + 0.18f, sp.z, 0f, scale = pulse, scaleY = 1f, scaleZ = pulse)
                }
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

        // Battle Royale 3D shrinking safe-zone storm barrier ring
        if (simulation.matchManager.mode == GameMode.BATTLE_ROYALE) {
            val zcx = simulation.matchManager.zoneCenterX
            val zcz = simulation.matchManager.zoneCenterZ
            val zRad = simulation.matchManager.zoneRadius.coerceAtLeast(1.5f)
            val zGy = TerrainSampler.getGroundHeight(zcx, zcz)
            store.setEntityTransform(brZoneWallEntity, zcx, zGy, zcz, 0f, scale = zRad, scaleY = 1.0f, scaleZ = zRad)
        } else {
            store.setEntityTransform(brZoneWallEntity, 0f, -500f, 0f, 0f)
        }

        // Sync Interactive Automatic Sliding Blast Doors & Glowing Jump/Boost Pads
        for (i in simulation.interactiveDoors.indices) {
            if (i >= doorLeftEntities.size) break
            val door = simulation.interactiveDoors[i]
            if (door.sector != activeSector) {
                store.setEntityTransform(doorLeftEntities[i], 0f, -500f, 0f, 0f)
                store.setEntityTransform(doorRightEntities[i], 0f, -500f, 0f, 0f)
                continue
            }
            val rad = Math.toRadians(door.rotYDeg.toDouble())
            val rightX = cos(rad).toFloat()
            val rightZ = -sin(rad).toFloat()
            val halfOffset = 0.94f + door.openFrac * 1.48f
            store.setEntityTransform(doorLeftEntities[i], door.x - rightX * halfOffset, door.baseY, door.z - rightZ * halfOffset, door.rotYDeg)
            store.setEntityTransform(doorRightEntities[i], door.x + rightX * halfOffset, door.baseY, door.z + rightZ * halfOffset, door.rotYDeg)
        }
        for (i in simulation.boostPads.indices) {
            if (i >= boostPadHandles.size) break
            val pad = simulation.boostPads[i]
            val (tpl, inst) = boostPadHandles[i]
            if (pad.sector != activeSector) {
                store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                store.setEntityTransform(boostPadRingEntities[i], 0f, -500f, 0f, 0f)
            } else {
                val gy = TerrainSampler.getGroundHeight(pad.x, pad.z)
                store.setEntityTransform(inst.root, pad.x, gy + tpl.groundOffsetY, pad.z, rotYDeg = (t * 36f) % 360f, scale = tpl.baseScale)
                val pulse = 0.92f + 0.14f * sin(t * 5.2f + i)
                val liftY = ((t * 1.6f + i * 0.3f) % 1.0f) * 1.35f
                store.setEntityTransform(boostPadRingEntities[i], pad.x, gy + liftY, pad.z, 0f, scale = pulse, scaleY = 1.0f, scaleZ = pulse)
            }
        }

        // 4. Living World: Vehicles, Patrol Drones, Jets & Birds (culled strictly to active sector)
        for (i in vehicleHandles.indices) {
            if (i >= simulation.vehicles.size) break
            val v = simulation.vehicles[i]
            val (tpl, inst) = vehicleHandles[i]
            val vx = v.worldX() + v.joltX
            val vz = v.worldZ() + v.joltZ
            if (!v.alive || TerrainSampler.classifySector(vx, vz) != activeSector) {
                store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                if (i < vehThrusterEntities.size) store.setEntityTransform(vehThrusterEntities[i], 0f, -500f, 0f, 0f)
                continue
            }
            val gy = TerrainSampler.getGroundHeight(vx, vz)
            val rotY = if (v.isStatic) v.staticRotY else if (v.laneAxisX) (if (v.dir > 0) 90f else 270f) else (if (v.dir > 0) 0f else 180f)
            val vehScale = if (v.vehicleKind == SciFiVehicleKind.INTERCEPTOR_SKIMMER) 0.45f else 1.0f
            val hoverY = when (v.vehicleKind) {
                SciFiVehicleKind.INTERCEPTOR_SKIMMER -> 0.62f + sin(t * 2.6f + i) * 0.09f
                SciFiVehicleKind.ARMORED_TANKER -> 0.42f + sin(t * 1.9f + i) * 0.05f
                SciFiVehicleKind.TANK -> 0.02f
            }
            val blastTilt = (v.joltZ * 9f).coerceIn(-6f, 6f)
            store.setEntityTransform(
                inst.root,
                vx, gy + hoverY + tpl.groundOffsetY * vehScale, vz,
                rotY,
                rotXDeg = blastTilt,
                scale = tpl.baseScale * vehScale,
                scaleY = tpl.baseScaleY * vehScale,
                centerOffsetX = tpl.centerOffsetX * vehScale,
                centerOffsetZ = tpl.centerOffsetZ * vehScale
            )
            // Live rear ion thruster plume on moving hover skimmers & heavy armored tankers!
            if (i < vehThrusterEntities.size) {
                if (v.vehicleKind == SciFiVehicleKind.INTERCEPTOR_SKIMMER || v.vehicleKind == SciFiVehicleKind.ARMORED_TANKER) {
                    val vRad = Math.toRadians(rotY.toDouble()).toFloat()
                    val backDist = if (v.vehicleKind == SciFiVehicleKind.INTERCEPTOR_SKIMMER) 2.5f else 3.25f
                    val pY = gy + hoverY + (if (v.vehicleKind == SciFiVehicleKind.INTERCEPTOR_SKIMMER) 0.38f else 0.72f)
                    val fl = 0.75f + 0.25f * sin(t * 40f + i)
                    store.setEntityTransform(
                        vehThrusterEntities[i],
                        vx - sin(vRad) * backDist, pY, vz - cos(vRad) * backDist,
                        rotY, rotXDeg = 90f, scale = 0.72f, scaleY = fl, scaleZ = 0.72f
                    )
                } else {
                    store.setEntityTransform(vehThrusterEntities[i], 0f, -500f, 0f, 0f)
                }
            }
        }

        val outdoorDroneLimit = (droneHandles.size - 1).coerceAtLeast(0)
        for (i in 0 until outdoorDroneLimit) {
            if (i >= simulation.drones.size) break
            val d = simulation.drones[i]
            val handle = droneHandles[i]
            val x = d.centerX + cos(d.angle) * d.radius
            val z = d.centerZ + sin(d.angle) * d.radius
            if (!d.alive || TerrainSampler.classifySector(x, z) != activeSector) {
                store.setEntityTransform(handle.rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
                continue
            }
            val y = d.altitude + sin(t * 2.4f + d.angle) * 0.9f
            val yaw = d.targetYawDeg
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
            val x = h.centerX + cos(h.angle) * h.radius
            val z = h.centerZ + sin(h.angle) * h.radius
            if (!h.alive || TerrainSampler.classifySector(x, z) != activeSector) {
                store.setEntityTransform(inst.root, 0f, -500f, 0f, 0f, scale = 0.001f)
                if (i < aircraftThrusterEntities.size) store.setEntityTransform(aircraftThrusterEntities[i], 0f, -500f, 0f, 0f)
                continue
            }
            val y = h.altitude + sin(t * 1.5f + h.angle) * 1.4f
            val yaw = Math.toDegrees((-h.angle + if (h.speed > 0) 0.0 else Math.PI)).toFloat()
            store.setEntityTransform(inst.root, x, y, z, yaw, rotXDeg = 4f, scale = tpl.baseScale)
            if (i < aircraftThrusterEntities.size) {
                val aRad = Math.toRadians(yaw.toDouble()).toFloat()
                val fl = 1.05f + 0.35f * sin(t * 48f + i * 2f)
                store.setEntityTransform(
                    aircraftThrusterEntities[i],
                    x - sin(aRad) * 5.3f, y + 0.35f, z - cos(aRad) * 5.3f,
                    yaw, rotXDeg = 94f, scale = 1.15f, scaleY = fl, scaleZ = 1.15f
                )
            }
        }

        for (i in birdHandles.indices) {
            if (i >= simulation.birds.size) break
            val b = simulation.birds[i]
            val handle = birdHandles[i]
            val x = b.centerX + cos(b.angle) * b.radius
            val z = b.centerZ + sin(b.angle) * b.radius
            if (TerrainSampler.classifySector(x, z) != activeSector) {
                store.setEntityTransform(handle.rootEntity, 0f, -500f, 0f, 0f, scale = 0.001f)
                continue
            }
            val y = b.altitude + sin(b.flapPhase * 0.35f) * 1.2f
            val yaw = Math.toDegrees((-b.angle).toDouble()).toFloat()
            val dxC = x - camX; val dzC = z - camZ
            if (dxC * dxC + dzC * dzC < 75f * 75f && frameParity == (i and 1)) {
                handle.updateAnimation(listOf("storkFly", "Fly"), dt * 2f, speedMultiplier = 1.2f)
            }
            store.setEntityTransform(handle.rootEntity, x, y, z, yaw, scale = handle.baseScale)
        }

        // 5. Sleek Projectiles, Compact Sci-Fi Grenades & Multi-Stage Blast VFX
        val rm = engine.renderableManager
        for (i in simulation.projectiles.indices) {
            val p = simulation.projectiles[i]
            if (p.active) {
                prevProjActive[i] = true
                val targetKind = when {
                    p.shooterId != -1 && p.shooterTeam != TeamSide.BLUE -> 6
                    p.weaponType == WeaponType.PLASMA_SCATTER -> 1
                    p.weaponType == WeaponType.RAIL_LANCE -> 2
                    p.weaponType == WeaponType.PHOTON_LASER -> 3
                    p.weaponType == WeaponType.CRYO_SMG -> 4
                    p.weaponType == WeaponType.NOVA_REPEATER -> 5
                    else -> 0
                }
                if (projMatKind[i] != targetKind) {
                    projMatKind[i] = targetKind
                    val ri = rm.getInstance(projectileEntities[i])
                    if (ri != 0) {
                        val mat = when (targetKind) {
                            1 -> boltMatScatter
                            2 -> boltMatRail
                            3 -> boltMatLaser
                            4 -> boltMatCryo
                            5 -> boltMatNova
                            6 -> boltMatEnemy
                            else -> boltMatCarbine
                        }
                        rm.setMaterialInstanceAt(ri, 0, mat)
                    }
                }
                val (radScale, lenScale) = when {
                    p.shooterId == -50 -> 1.45f to 1.85f
                    p.weaponType == WeaponType.RAIL_LANCE -> 1.15f to 2.20f
                    p.weaponType == WeaponType.PHOTON_LASER -> 0.85f to 2.45f
                    p.weaponType == WeaponType.NOVA_REPEATER -> 1.35f to 1.85f
                    p.weaponType == WeaponType.CRYO_SMG -> 0.90f to 1.05f
                    p.weaponType == WeaponType.PLASMA_SCATTER -> 1.10f to 0.85f
                    else -> 1.0f to 1.25f
                }
                store.setEntityTransform(
                    projectileEntities[i],
                    p.x, p.y, p.z,
                    p.yawDeg, p.pitchDeg,
                    scale = radScale,
                    scaleZ = lenScale
                )
            } else if (prevProjActive[i]) {
                prevProjActive[i] = false
                store.setEntityTransform(projectileEntities[i], 0f, -500f, 0f, 0f)
            }
        }
        for (i in simulation.grenades.indices) {
            val g = simulation.grenades[i]
            if (g.active) {
                prevGrenActive[i] = true
                store.setEntityTransform(grenadeEntities[i], g.x, g.y, g.z, (t * 280f + i * 45f) % 360f, (t * 210f) % 360f)
            } else if (prevGrenActive[i]) {
                prevGrenActive[i] = false
                store.setEntityTransform(grenadeEntities[i], 0f, -500f, 0f, 0f)
            }
        }
        syncParticlePools()
    }

    private fun syncParticlePools() {
        val rm = engine.renderableManager
        val t = simulation.worldTimeSec
        for (i in simulation.particles.indices) {
            val fx = simulation.particles[i]
            if (!fx.active) {
                if (prevPartActive[i]) {
                    prevPartActive[i] = false
                    store.setEntityTransform(particleEntities[i], 0f, -500f, 0f, 0f)
                }
                if (prevSparkActive[i]) {
                    prevSparkActive[i] = false
                    store.setEntityTransform(sparkEntities[i], 0f, -500f, 0f, 0f)
                }
                if (prevSmokeActive[i]) {
                    prevSmokeActive[i] = false
                    store.setEntityTransform(smokeParticleEntities[i], 0f, -500f, 0f, 0f)
                }
            } else if (fx.isSmoke || fx.fxKind == 2) {
                val progress = 1f - (fx.life / fx.maxLife).coerceIn(0f, 1f)
                val s = fx.size * (0.75f + progress * 0.95f) * (1f - progress * 0.55f)
                prevSmokeActive[i] = true
                store.setEntityTransform(
                    smokeParticleEntities[i],
                    fx.x, fx.y, fx.z,
                    (t * 24f + i * 53f) % 360f,
                    scale = s
                )
                if (prevPartActive[i]) {
                    prevPartActive[i] = false
                    store.setEntityTransform(particleEntities[i], 0f, -500f, 0f, 0f)
                }
                if (prevSparkActive[i]) {
                    prevSparkActive[i] = false
                    store.setEntityTransform(sparkEntities[i], 0f, -500f, 0f, 0f)
                }
            } else if (fx.fxKind == 0) {
                val lifeFrac = (fx.life / fx.maxLife).coerceIn(0.25f, 1f)
                val spdHoriz = sqrt(fx.vx * fx.vx + fx.vz * fx.vz).coerceAtLeast(0.05f)
                val yaw = Math.toDegrees(atan2(fx.vx.toDouble(), fx.vz.toDouble())).toFloat()
                val pitch = -Math.toDegrees(atan2(fx.vy.toDouble(), spdHoriz.toDouble())).toFloat()
                prevSparkActive[i] = true
                store.setEntityTransform(
                    sparkEntities[i],
                    fx.x, fx.y, fx.z,
                    yaw, pitch,
                    scale = (fx.size * 3.2f) * lifeFrac,
                    scaleZ = (fx.size * 4.5f) * lifeFrac
                )
                if (prevPartActive[i]) {
                    prevPartActive[i] = false
                    store.setEntityTransform(particleEntities[i], 0f, -500f, 0f, 0f)
                }
                if (prevSmokeActive[i]) {
                    prevSmokeActive[i] = false
                    store.setEntityTransform(smokeParticleEntities[i], 0f, -500f, 0f, 0f)
                }
            } else {
                val progress = 1f - (fx.life / fx.maxLife).coerceIn(0f, 1f)
                val targetKind: Int
                val s: Float
                when (fx.fxKind) {
                    5 -> { // Blinding thermal white-hot ignition core
                        targetKind = 5
                        s = fx.size * (0.75f + progress * 1.65f) * (1f - progress * 0.45f)
                    }
                    1 -> { // Multi-stage detonation core -> fiery vermilion flame tongues -> crimson aftermath
                        targetKind = when {
                            progress < 0.24f -> 0
                            progress < 0.62f -> 1
                            else -> 6
                        }
                        s = fx.size * (0.65f + progress * 1.35f) * (1f - progress * 0.32f)
                    }
                    6 -> { // Deep crimson scarlet turbulent fireball
                        targetKind = if (progress < 0.28f) 1 else 6
                        s = fx.size * (0.72f + progress * 1.45f) * (1f - progress * 0.30f)
                    }
                    3 -> { // Weather streak
                        targetKind = 3
                        s = fx.size
                    }
                    4 -> { // Blazing thruster combustion
                        targetKind = if (progress < 0.35f) 0 else 4
                        s = fx.size * (1.05f - progress * 0.55f)
                    }
                    else -> {
                        targetKind = 2
                        s = fx.size * (fx.life / fx.maxLife).coerceIn(0.25f, 1f)
                    }
                }
                if (partMatKind[i] != targetKind) {
                    partMatKind[i] = targetKind
                    val ri = rm.getInstance(particleEntities[i])
                    if (ri != 0) {
                        val mat = when (targetKind) {
                            5 -> fxMatFireFlash
                            0 -> fxMatFireCore
                            1 -> fxMatFireBurst
                            6 -> fxMatFireDeep
                            3 -> fxMatWeather
                            4 -> fxMatJetFlame
                            else -> fxMatSpark
                        }
                        rm.setMaterialInstanceAt(ri, 0, mat)
                    }
                }
                prevPartActive[i] = true
                store.setEntityTransform(
                    particleEntities[i],
                    fx.x, fx.y, fx.z,
                    (t * 95f + i * 67f) % 360f,
                    scale = s
                )
                if (prevSparkActive[i]) {
                    prevSparkActive[i] = false
                    store.setEntityTransform(sparkEntities[i], 0f, -500f, 0f, 0f)
                }
                if (prevSmokeActive[i]) {
                    prevSmokeActive[i] = false
                    store.setEntityTransform(smokeParticleEntities[i], 0f, -500f, 0f, 0f)
                }
            }
        }

        // Sync expanding 3D shockwave rings
        for (i in simulation.shockwaveRings.indices) {
            val sr = simulation.shockwaveRings[i]
            if (sr.active) {
                prevShockActive[i] = true
                val lifeFrac = (sr.life / sr.maxLife).coerceIn(0.05f, 1f)
                store.setEntityTransform(
                    shockwaveEntities[i],
                    sr.x, sr.y, sr.z,
                    0f,
                    scale = sr.radius,
                    scaleY = 0.7f + (1f - lifeFrac) * 1.4f
                )
            } else if (prevShockActive[i]) {
                prevShockActive[i] = false
                store.setEntityTransform(shockwaveEntities[i], 0f, -500f, 0f, 0f)
            }
        }

        // Sync tumbling physical blast debris chunks
        for (i in simulation.debrisChunks.indices) {
            val dc = simulation.debrisChunks[i]
            if (dc.active) {
                prevDebrisActive[i] = true
                val fade = (dc.life / 0.35f).coerceIn(0.15f, 1f)
                store.setEntityTransform(
                    debrisEntities[i],
                    dc.x, dc.y, dc.z,
                    dc.yawDeg, dc.pitchDeg,
                    scale = dc.size * fade
                )
            } else if (prevDebrisActive[i]) {
                prevDebrisActive[i] = false
                store.setEntityTransform(debrisEntities[i], 0f, -500f, 0f, 0f)
            }
        }
    }

    private fun hideAllEquippedGuns() {
        store.setEntityTransform(gunCarbineHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        store.setEntityTransform(gunSmgHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        store.setEntityTransform(gunRailHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        store.setEntityTransform(gunLaserHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        store.setEntityTransform(gunCryoHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        store.setEntityTransform(gunNovaHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
    }

    private fun hideThrusters() {
        for (ent in intArrayOf(jetpackHousingEntity, thrusterNozzleL, thrusterNozzleR, thrusterOuterL, thrusterOuterR, thrusterCoreL, thrusterCoreR)) {
            store.setEntityTransform(ent, 0f, -500f, 0f, 0f)
        }
    }

    private fun syncJetpackThrusters(
        playerHandle: AnimatedModelHandle,
        yawDeg: Float,
        crouchW: Float,
        speedSq: Float,
        isLobby: Boolean,
        t: Float
    ) {
        val yr = Math.toRadians(yawDeg.toDouble()).toFloat()
        val fwdX = sin(yr); val fwdZ = cos(yr)
        val rightX = -cos(yr); val rightZ = sin(yr)

        // Track actual chest/spine bone so the armored dorsal jetpack hugs the mech smoothly during breathing, crouch & sprint!
        val chestPos = playerHandle.getChestWorldPosition()
        val backOffset = if (activeSkin == OperativeSkin.CYBER) -0.15f else -0.17f
        val packCenterX: Float
        val packCenterY: Float
        val packCenterZ: Float
        if (chestPos != null) {
            packCenterX = chestPos.first + fwdX * backOffset
            packCenterY = chestPos.second + (if (activeSkin == OperativeSkin.CYBER) 0.03f else 0.05f)
            packCenterZ = chestPos.third + fwdZ * backOffset
        } else {
            packCenterX = simulation.playerX + fwdX * (backOffset - 0.05f)
            packCenterY = simulation.playerY + 1.28f - crouchW * 0.34f
            packCenterZ = simulation.playerZ + fwdZ * (backOffset - 0.05f)
        }

        val moveLean = if (isLobby) 0f else (sqrt(speedSq) * 1.1f).coerceIn(0f, 15f)
        val crouchLean = crouchW * 12f
        val packTiltX = -4f - moveLean * 0.55f - crouchLean * 0.45f
        val packScale = if (activeSkin == OperativeSkin.CYBER) 0.96f else 1.02f

        store.setEntityTransform(
            jetpackHousingEntity,
            packCenterX, packCenterY, packCenterZ,
            yawDeg, rotXDeg = packTiltX, scale = packScale
        )

        val lxPos = packCenterX - rightX * (0.18f * packScale) + fwdX * (-0.05f)
        val lzPos = packCenterZ - rightZ * (0.18f * packScale) + fwdZ * (-0.05f)
        val rxPos = packCenterX + rightX * (0.18f * packScale) + fwdX * (-0.05f)
        val rzPos = packCenterZ + rightZ * (0.18f * packScale) + fwdZ * (-0.05f)
        val nozzleY = packCenterY - 0.16f * packScale
        val nozzleTiltX = -8f - moveLean * 0.65f - crouchLean * 0.40f

        store.setEntityTransform(thrusterNozzleL, lxPos, nozzleY, lzPos, yawDeg, rotXDeg = nozzleTiltX, scale = packScale)
        store.setEntityTransform(thrusterNozzleR, rxPos, nozzleY, rzPos, yawDeg, rotXDeg = nozzleTiltX, scale = packScale)

        if (isLobby) {
            store.setEntityTransform(thrusterOuterL, 0f, -500f, 0f, 0f)
            store.setEntityTransform(thrusterOuterR, 0f, -500f, 0f, 0f)
            store.setEntityTransform(thrusterCoreL, 0f, -500f, 0f, 0f)
            store.setEntityTransform(thrusterCoreR, 0f, -500f, 0f, 0f)
            return
        }

        val burst = simulation.jetpackBurstTimer
        if (burst > 0.01f) {
            val burstFrac = (burst / 0.24f).coerceIn(0.25f, 1.0f)
            val flicker = 0.85f + 0.20f * sin(t * 58f)
            val outerLen = (1.12f + 0.65f * burstFrac) * flicker
            val coreLen = (0.82f + 0.48f * burstFrac) * flicker
            val radScale = (0.84f + 0.24f * burstFrac) * packScale
            val plumeTiltX = -10f - moveLean

            store.setEntityTransform(thrusterOuterL, lxPos, nozzleY - 0.08f, lzPos, yawDeg, rotXDeg = plumeTiltX, scale = radScale, scaleY = outerLen, scaleZ = radScale)
            store.setEntityTransform(thrusterOuterR, rxPos, nozzleY - 0.08f, rzPos, yawDeg, rotXDeg = plumeTiltX, scale = radScale, scaleY = outerLen, scaleZ = radScale)
            store.setEntityTransform(thrusterCoreL, lxPos, nozzleY - 0.06f, lzPos, yawDeg, rotXDeg = plumeTiltX, scale = radScale, scaleY = coreLen, scaleZ = radScale)
            store.setEntityTransform(thrusterCoreR, rxPos, nozzleY - 0.06f, rzPos, yawDeg, rotXDeg = plumeTiltX, scale = radScale, scaleY = coreLen, scaleZ = radScale)
        } else {
            store.setEntityTransform(thrusterOuterL, 0f, -500f, 0f, 0f)
            store.setEntityTransform(thrusterOuterR, 0f, -500f, 0f, 0f)
            store.setEntityTransform(thrusterCoreL, 0f, -500f, 0f, 0f)
            store.setEntityTransform(thrusterCoreR, 0f, -500f, 0f, 0f)
        }
    }

    private fun syncEquippedGunToHand(
        playerHandle: AnimatedModelHandle,
        yawDeg: Float,
        aimWeight: Float,
        crouchW: Float
    ) {
        val activeGun = when (simulation.currentWeapon) {
            WeaponType.PULSE_CARBINE -> gunCarbineHand
            WeaponType.PLASMA_SCATTER -> gunSmgHand
            WeaponType.RAIL_LANCE -> gunRailHand
            WeaponType.PHOTON_LASER -> gunLaserHand
            WeaponType.CRYO_SMG -> gunCryoHand
            WeaponType.NOVA_REPEATER -> gunNovaHand
        }
        if (activeGun !== gunCarbineHand) store.setEntityTransform(gunCarbineHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        if (activeGun !== gunSmgHand) store.setEntityTransform(gunSmgHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        if (activeGun !== gunRailHand) store.setEntityTransform(gunRailHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        if (activeGun !== gunLaserHand) store.setEntityTransform(gunLaserHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        if (activeGun !== gunCryoHand) store.setEntityTransform(gunCryoHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)
        if (activeGun !== gunNovaHand) store.setEntityTransform(gunNovaHand.second.root, 0f, -500f, 0f, 0f, scale = 0.001f)

        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val fwdX = sin(yawRad); val fwdZ = cos(yawRad)
        val rightX = -cos(yawRad); val rightZ = sin(yawRad)

        val handPos = playerHandle.getHandWorldPosition()
        val leftHandPos = if (playerHandle.isMixamoRig) playerHandle.getLeftHandWorldPosition() else null
        val shoulderDrop = crouchW * 0.38f
        val (tpl, inst) = activeGun
        val barrelLen = when (simulation.currentWeapon) {
            WeaponType.RAIL_LANCE -> 0.72f
            WeaponType.NOVA_REPEATER -> 0.78f
            WeaponType.PHOTON_LASER -> 0.66f
            WeaponType.PLASMA_SCATTER -> 0.52f
            WeaponType.CRYO_SMG -> 0.56f
            WeaponType.PULSE_CARBINE -> 0.58f
        }
        val skyAimDeg = if (simulation.isLobbyPreview) 0f else -simulation.cameraPitchDeg * 0.72f
        val camPitchUpDeg = (simulation.recoilAmount * 10f + skyAimDeg).coerceIn(-40f, 64f)
        val camPitchRad = Math.toRadians(camPitchUpDeg.toDouble()).toFloat()

        if (playerHandle.isMixamoRig && handPos != null) {
            // Lock pistol grip origin 100% directly inside Ranger's closed right hand bone (no pocket offset!)
            val gx = handPos.first
            val gy = handPos.second + 0.015f
            val gz = handPos.third

            val camBarrelFwd = cos(camPitchRad)
            val camDirX = fwdX * camBarrelFwd
            val camDirY = sin(camPitchRad)
            val camDirZ = fwdZ * camBarrelFwd

            val bx: Float
            val by: Float
            val bz: Float
            if (leftHandPos != null) {
                val dx = leftHandPos.first - gx
                val dy = (leftHandPos.second + 0.012f) - gy
                val dz = leftHandPos.third - gz
                val span = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
                val hx = dx / span
                val hy = dy / span
                val hz = dz / span
                // Blend 72% actual bone-to-bone two-hand span + 28% tactical camera aim so both hands grip the rifle seamlessly
                val rx = hx * 0.72f + camDirX * 0.28f
                val ry = hy * 0.72f + camDirY * 0.28f
                val rz = hz * 0.72f + camDirZ * 0.28f
                val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-4f)
                bx = rx / rLen
                by = ry / rLen
                bz = rz / rLen
            } else {
                bx = camDirX
                by = camDirY
                bz = camDirZ
            }

            val gunYawDeg = Math.toDegrees(kotlin.math.atan2(bx.toDouble(), bz.toDouble())).toFloat()
            val gunPitchUpDeg = Math.toDegrees(kotlin.math.asin(by.coerceIn(-0.98f, 0.98f).toDouble())).toFloat()

            store.setEntityTransform(
                rootEntity = inst.root,
                x = gx,
                y = gy,
                z = gz,
                rotYDeg = gunYawDeg - 90f,
                rotZDeg = gunPitchUpDeg,
                scale = tpl.baseScale
            )

            simulation.barrelTipX = gx + bx * barrelLen
            simulation.barrelTipY = gy + 0.02f + by * barrelLen
            simulation.barrelTipZ = gz + bz * barrelLen
            simulation.hasBarrelTip = true
            return
        }

        val gx: Float
        val gy: Float
        val gz: Float
        if (handPos != null) {
            gx = handPos.first
            gy = handPos.second
            gz = handPos.third
        } else {
            gx = simulation.playerX + rightX * 0.26f + fwdX * (0.28f + aimWeight * 0.16f)
            gy = simulation.playerY + 1.24f - shoulderDrop
            gz = simulation.playerZ + rightZ * 0.26f + fwdZ * (0.28f + aimWeight * 0.16f)
        }

        // Guns are authored with muzzle along +X: rotating Y by (yawDeg - 90f) points +X forward;
        // rotating Z pitches the +X barrel steeply UP toward sky drones when cameraPitchDeg is negative!
        val barrelUp = sin(camPitchRad)
        val barrelFwd = cos(camPitchRad)
        store.setEntityTransform(
            rootEntity = inst.root,
            x = gx + fwdX * 0.14f * barrelFwd,
            y = gy + 0.03f + 0.08f * barrelUp,
            z = gz + fwdZ * 0.14f * barrelFwd,
            rotYDeg = yawDeg - 90f,
            rotZDeg = camPitchUpDeg,
            scale = tpl.baseScale
        )

        simulation.barrelTipX = gx + fwdX * barrelLen * barrelFwd
        simulation.barrelTipY = gy + 0.05f + barrelLen * barrelUp
        simulation.barrelTipZ = gz + fwdZ * barrelLen * barrelFwd
        simulation.hasBarrelTip = true
    }

    private fun sampleTerrainColor(x: Float, z: Float, y: Float, ny: Float): Triple<Float, Float, Float> {
        if (y > 9.5f || ny < 0.82f) return Triple(0.24f, 0.22f, 0.21f)
        if (TerrainSampler.isMetropolisRoad(x, z)) {
            val stripe = (abs(x) < 0.35f || abs(x - 48f) < 0.35f || abs(x + 48f) < 0.35f ||
                abs(z) < 0.35f || abs(z - 48f) < 0.35f || abs(z + 48f) < 0.35f)
            return if (stripe && ((x.toInt() + z.toInt()) and 3) == 0) {
                Triple(0.18f, 0.82f, 0.96f)
            } else {
                Triple(0.10f, 0.11f, 0.14f)
            }
        }
        return when (TerrainSampler.classifySector(x, z)) {
            WorldSector.METROPOLIS -> {
                val isPark = (x in -42f..-8f && z in -42f..-8f) ||
                    (x in 8f..42f && z in 8f..42f) ||
                    (x in -42f..-8f && z in 8f..42f) ||
                    (x in 8f..42f && z in -42f..-8f)
                if (isPark) Triple(0.11f, 0.34f, 0.15f) else Triple(0.11f, 0.14f, 0.19f)
            }
            WorldSector.MEGA_LAB -> {
                val dxL = abs(x - WorldConstants.LAB_FACILITY_CX)
                val dzL = abs(z - WorldConstants.LAB_FACILITY_CZ)
                val onConduit = (dxL < 1.2f && dzL < 64f) || (dzL < 1.2f && dxL < 64f) ||
                    abs(max(dxL, dzL) - 24f) < 0.9f
                when {
                    onConduit -> Triple(0.10f, 0.86f, 0.92f)
                    dxL < 68f && dzL < 68f -> Triple(0.10f, 0.16f, 0.22f)
                    else -> Triple(0.12f, 0.20f, 0.18f)
                }
            }
            WorldSector.ABANDONED_INDUSTRY -> {
                val mossNoise = sin(x * 0.14f) * cos(z * 0.13f)
                val dxI = abs(x - WorldConstants.INDUSTRY_CX)
                val dzI = abs(z - WorldConstants.INDUSTRY_CZ)
                when {
                    mossNoise > 0.36f -> Triple(0.16f, 0.28f, 0.12f)
                    dxI < 58f && dzI < 58f -> Triple(0.20f, 0.15f, 0.12f)
                    else -> Triple(0.24f, 0.17f, 0.12f)
                }
            }
            WorldSector.WOODEN_VILLAGE -> {
                if (TerrainSampler.isVillageDirtRoad(x, z)) {
                    Triple(0.38f, 0.26f, 0.14f)
                } else {
                    Triple(0.14f, 0.39f, 0.12f)
                }
            }
        }
    }

    fun destroy() {
        store.destroy()
    }
}
