package com.example.game.engine

import com.example.game.model.DeployTransitionPhase
import com.example.game.model.GameMode
import com.example.game.model.GameSettings
import com.example.game.model.HudState
import com.example.game.model.MatchPhase
import com.example.game.model.MatchResultSummary
import com.example.game.model.ObjectiveZoneSnapshot
import com.example.game.model.PickupType
import com.example.game.model.RadarBlip
import com.example.game.model.TeamSide
import com.example.game.model.TimePreset
import com.example.game.model.WeaponType
import com.example.game.model.WeatherMode
import com.example.game.model.WorldSector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

class PlayerInputState {
    @Volatile var moveX = 0f
    @Volatile var moveY = 0f
    @Volatile var sprint = false
    @Volatile var crouching = false
    @Volatile var firing = false
    @Volatile var aiming = false
    @Volatile var jumpPressed = false
    @Volatile var jumpHeld = false
    @Volatile var reloadRequested = false
    @Volatile var grenadeRequested = false
    @Volatile var requestedWeapon: WeaponType? = null

    private val lock = Any()
    private var lookDeltaX = 0f
    private var lookDeltaY = 0f

    fun addLookDelta(dx: Float, dy: Float) {
        synchronized(lock) {
            lookDeltaX += dx
            lookDeltaY += dy
        }
    }

    fun consumeLookDelta(): Pair<Float, Float> {
        synchronized(lock) {
            val dx = lookDeltaX
            val dy = lookDeltaY
            lookDeltaX = 0f
            lookDeltaY = 0f
            return dx to dy
        }
    }
}

class Projectile {
    var active = false
    var shooterId = -1
    var shooterTeam = TeamSide.BLUE
    var weaponType = WeaponType.PULSE_CARBINE
    var x = 0f; var y = 0f; var z = 0f
    var vx = 0f; var vy = 0f; var vz = 0f
    var yawDeg = 0f; var pitchDeg = 0f
    var damage = 20f
    var life = 0f
    var r = 0.2f; var g = 0.9f; var b = 1f
}

enum class SciFiVehicleKind {
    INTERCEPTOR_SKIMMER,
    TANK,
    ARMORED_TANKER
}

class FxParticle {
    var active = false
    var isSmoke = false
    var fxKind = 0 // 0=spark/muzzle, 1=fireball, 2=smoke plume, 3=weather, 4=jetpack flame, 5=blinding flash, 6=deep crimson flame
    var x = 0f; var y = 0f; var z = 0f
    var vx = 0f; var vy = 0f; var vz = 0f
    var size = 0.2f
    var life = 0f; var maxLife = 0.4f
    var r = 1f; var g = 0.8f; var b = 0.3f
}

class ShockwaveRing {
    var active = false
    var x = 0f; var y = 0f; var z = 0f
    var radius = 0.6f
    var maxRadius = 11.5f
    var life = 0f
    var maxLife = 0.32f
}

class BlastScorch {
    var active = false
    var x = 0f; var y = 0f; var z = 0f
    var radius = 2.6f
    var life = 0f
    var maxLife = 22f
}

class DebrisChunk {
    var active = false
    var x = 0f; var y = 0f; var z = 0f
    var vx = 0f; var vy = 0f; var vz = 0f
    var yawDeg = 0f; var pitchDeg = 0f
    var spinYaw = 0f; var spinPitch = 0f
    var size = 0.16f
    var life = 0f
    var maxLife = 1.6f
}

class SupplyPickup(
    val sector: WorldSector,
    var type: PickupType,
    var x: Float,
    var z: Float,
    var available: Boolean = true,
    var respawnTimer: Float = 0f
)

class RoadVehicle(
    val laneAxisX: Boolean,
    val fixedCoord: Float,
    var pos: Float,
    val speed: Float,
    var dir: Float,
    val tintR: Float,
    val tintG: Float,
    val tintB: Float,
    val isTank: Boolean = false,
    val isStatic: Boolean = false,
    var staticRotY: Float = 0f,
    val vehicleKind: SciFiVehicleKind = if (isTank) SciFiVehicleKind.TANK else SciFiVehicleKind.INTERCEPTOR_SKIMMER,
    var hp: Float = if (isTank || vehicleKind == SciFiVehicleKind.ARMORED_TANKER) 360f else 195f,
    val maxHp: Float = if (isTank || vehicleKind == SciFiVehicleKind.ARMORED_TANKER) 360f else 195f,
    var alive: Boolean = true,
    var respawnTimer: Float = 0f,
    var joltX: Float = 0f,
    var joltZ: Float = 0f,
    var joltTimer: Float = 0f
) {
    val halfWidth: Float get() = when (vehicleKind) {
        SciFiVehicleKind.TANK -> 1.85f
        SciFiVehicleKind.ARMORED_TANKER -> 1.75f
        SciFiVehicleKind.INTERCEPTOR_SKIMMER -> 1.55f
    }
    val halfLength: Float get() = when (vehicleKind) {
        SciFiVehicleKind.TANK -> 2.75f
        SciFiVehicleKind.ARMORED_TANKER -> 3.10f
        SciFiVehicleKind.INTERCEPTOR_SKIMMER -> 2.65f
    }
    val bodyHeight: Float get() = when (vehicleKind) {
        SciFiVehicleKind.TANK -> 2.55f
        SciFiVehicleKind.ARMORED_TANKER -> 2.65f
        SciFiVehicleKind.INTERCEPTOR_SKIMMER -> 2.15f
    }

    fun worldX(): Float = if (isStatic) fixedCoord else if (laneAxisX) pos else fixedCoord
    fun worldZ(): Float = if (isStatic) pos else if (laneAxisX) fixedCoord else pos
    fun worldHalfExtents(): Pair<Float, Float> {
        return if (isStatic) {
            val rad = Math.toRadians(staticRotY.toDouble())
            val c = abs(cos(rad)).toFloat()
            val s = abs(sin(rad)).toFloat()
            (halfWidth * c + halfLength * s) to (halfWidth * s + halfLength * c)
        } else {
            val hw = if (laneAxisX) halfLength else halfWidth
            val hl = if (laneAxisX) halfWidth else halfLength
            hw to hl
        }
    }
}

class PatrolDrone(
    val centerX: Float,
    val centerZ: Float,
    val radius: Float,
    val altitude: Float,
    val speed: Float,
    var angle: Float,
    val isHostile: Boolean = true,
    var hp: Float = 80f,
    val maxHp: Float = 80f,
    var alive: Boolean = true,
    var respawnTimer: Float = 0f,
    var hitFlash: Float = 0f,
    var fireTimer: Float = 2.6f,
    var targetYawDeg: Float = 0f
)

class GunshipHeli(
    val centerX: Float,
    val centerZ: Float,
    val radius: Float,
    val altitude: Float,
    val speed: Float,
    var angle: Float,
    var hp: Float = 260f,
    val maxHp: Float = 260f,
    var alive: Boolean = true,
    var respawnTimer: Float = 0f
)

class FlockBird(
    val centerX: Float,
    val centerZ: Float,
    val radius: Float,
    val altitude: Float,
    val speed: Float,
    var angle: Float,
    var flapPhase: Float
)

class AtmosphereState {
    var sunX = 0.5f; var sunY = 0.6f; var sunZ = 0.4f
    var sunR = 1.0f; var sunG = 0.94f; var sunB = 0.84f
    var skyAmbR = 0.32f; var skyAmbG = 0.42f; var skyAmbB = 0.58f
    var gndAmbR = 0.18f; var gndAmbG = 0.17f; var gndAmbB = 0.20f
    var zenithR = 0.10f; var zenithG = 0.25f; var zenithB = 0.50f
    var horizonR = 0.40f; var horizonG = 0.54f; var horizonB = 0.70f
    var cloudR = 0.88f; var cloudG = 0.90f; var cloudB = 0.96f
    var fogR = 0.38f; var fogG = 0.50f; var fogB = 0.62f
    var fogDensity = 0.0018f
    var nightFactor = 0.18f
    var cloudDensity = 0.42f
    var timeLabel = "DUSK"
}

class WorldSimulation {
    val input = PlayerInputState()
    val atmosphere = AtmosphereState()
    val navGraph = WorldNavGraph()
    val botAi = BotAiController()
    val matchManager = MatchManager()

    var settings = GameSettings()
    var isPaused = false

    // Lobby sci-fi lab warehouse turntable state
    @Volatile var lobbyYawDeg = 18f
    @Volatile private var lobbySpinVel = 0f
    @Volatile var garageTurntableYawDeg = 20f
    @Volatile private var garageSpinVel = 0f
    @Volatile var helipadTurntableYawDeg = 22f
    @Volatile private var helipadSpinVel = 0f
    @Volatile var armoryTurntableYawDeg = 10f
    @Volatile private var armorySpinVel = 0f
    @Volatile var lobbyFocus = com.example.game.model.LobbyZoneFocus.OPERATIVE
    @Volatile var labPadTopY = LAB_PAD_TOP_Y
    @Volatile var lobbyDoorOpenFrac = 0f
    @Volatile var deployTransitionPhase = DeployTransitionPhase.IDLE
    @Volatile var deployTransitionProgress = 0f
    private var deployTransitionTimer = 0f
    var onDeployDoorOpen: (() -> Unit)? = null
    var onDeployEyePeakClosed: (() -> Unit)? = null
    var onDeployTransitionFinished: (() -> Unit)? = null
    var playerDeathElapsedSec = 0f
    @Volatile var respawnBlinkActive = false
    @Volatile var viewFovDeg = 62f
    @Volatile var viewAspect = 16f / 9f
    @Volatile var hasAimAssistLock = false
    private var lockedBotId = -99
    private var lockedDroneIdx = -99

    // Dynamic explosion point light flash state (consumed by ObaFilamentView)
    var explosionFlashAlpha = 0f
    var explosionFlashX = 0f
    var explosionFlashY = 0f
    var explosionFlashZ = 0f

    // Procedural animation & combat stance state
    var shootStanceTimer = 0f
    var jumpAirBlend = 0f
    var crouchBlend = 0f
    var landingSquatTimer = 0f
    var muzzleWorldX = 0f
    var muzzleWorldY = 1.45f
    var muzzleWorldZ = 0f
    var barrelTipX = 0f
    var barrelTipY = 1.45f
    var barrelTipZ = 0f
    var hasBarrelTip = false

    // Player state
    var playerX = -20f
    var playerY = 0f
    var playerZ = -20f
    var playerVx = 0f
    var playerVy = 0f
    var playerVz = 0f
    var playerKnockVx = 0f
    var playerKnockVz = 0f
    var cameraShakeTrauma = 0f
    var playerYawDeg = 35f
    var cameraPitchDeg = 12f
    var walkPhase = 0f
    var isGrounded = true
    var jetFuel = 1f
    var health = 100f
    var maxHealth = 100f
    var shield = 100f
    var maxShield = 100f
    var shieldDelay = 0f
    var playerGrenades = 2
    var playerGrenadeCooldown = 0f

    var currentWeapon = WeaponType.PULSE_CARBINE
    var ammo = currentWeapon.magSize
    var reloadTimer = 0f
    var fireCooldown = 0f
    var recoilAmount = 0f
    var hitMarkerTimer = 0f
    var damageFlashTimer = 0f

    var worldTimeSec = 0f
    var cycleNorm = 0.485f
    private var footstepTimer = 0f
    private var vehicleNoiseTimer = 0f
    private var jumpHoldSec = 0f
    private var jumpHoldPropulsionArmed = false
    var jetpackBurstTimer = 0f

    // Camera computed world coords
    var camX = 0f; var camY = 4f; var camZ = 6f
    var camLookX = 0f; var camLookY = 2f; var camLookZ = 0f

    // Pools (zero-allocation per frame)
    val bots = Array(14) { idx -> BotEntity().apply { id = idx } }
    val projectiles = Array(72) { Projectile() }
    val grenades = Array(12) { GrenadeProjectile() }
    val particles = Array(96) { FxParticle() }
    val shockwaveRings = Array(8) { ShockwaveRing() }
    val debrisChunks = Array(24) { DebrisChunk() }
    val supplyPickups = buildInitialRandomizedPickups()

    private fun buildInitialRandomizedPickups(): List<SupplyPickup> {
        val list = ArrayList<SupplyPickup>(16)
        val types = arrayOf(PickupType.HEALTH, PickupType.GRENADE, PickupType.AMMO, PickupType.HEALTH)
        for (sector in WorldSector.entries) {
            for (k in 0 until 4) {
                val (rx, rz) = pickRandomWalkablePickupPos(sector, emptyList())
                list.add(SupplyPickup(sector = sector, type = types[k], x = rx, z = rz))
            }
        }
        return list
    }

    private fun pickRandomWalkablePickupPos(sector: WorldSector, activeColliders: List<BoxCollider>): Pair<Float, Float> {
        val sb = WorldConstants.boundsFor(sector)
        val margin = 11f
        for (attempt in 0 until 20) {
            val angle = Random.nextFloat() * 2f * PI.toFloat()
            val rad = (0.18f + Random.nextFloat() * 0.64f) * sb.minHalfSpan
            val cx = sb.clampX(sb.centerX + cos(angle) * rad, margin)
            val cz = sb.clampZ(sb.centerZ + sin(angle) * rad, margin)
            val gy = TerrainSampler.getGroundHeight(cx, cz)
            val blocked = activeColliders.any { c ->
                c.maxY > gy + 0.45f &&
                    cx >= c.minX - 1.5f && cx <= c.maxX + 1.5f &&
                    cz >= c.minZ - 1.5f && cz <= c.maxZ + 1.5f
            }
            if (!blocked) return cx to cz
        }
        return sb.centerX to sb.centerZ
    }

    data class InteractiveDoor(
        val x: Float,
        val z: Float,
        val rotYDeg: Float,
        val baseY: Float,
        val sector: WorldSector,
        var openFrac: Float = 0f
    )
    data class PortalLink(
        val x: Float,
        val z: Float,
        val destX: Float,
        val destZ: Float,
        val label: String,
        val sector: WorldSector
    )
    data class BoostPad(
        val x: Float,
        val z: Float,
        val boostY: Float,
        val boostFwd: Float,
        val sector: WorldSector
    )

    val interactiveDoors = ArrayList<InteractiveDoor>()
    val portalLinks = listOf(
        // Apex Mega Lab linked wing portals
        PortalLink(WorldConstants.LAB_FACILITY_CX - 15f, WorldConstants.LAB_FACILITY_CZ, WorldConstants.LAB_FACILITY_CX + 38f, WorldConstants.LAB_FACILITY_CZ + 10f, "EAST CRYO WING", WorldSector.MEGA_LAB),
        PortalLink(WorldConstants.LAB_FACILITY_CX + 38f, WorldConstants.LAB_FACILITY_CZ + 10f, WorldConstants.LAB_FACILITY_CX - 15f, WorldConstants.LAB_FACILITY_CZ, "WEST ATRIUM", WorldSector.MEGA_LAB),
        PortalLink(WorldConstants.LAB_FACILITY_CX, WorldConstants.LAB_FACILITY_CZ - 15f, WorldConstants.LAB_FACILITY_CX - 38f, WorldConstants.LAB_FACILITY_CZ - 10f, "RESEARCH BAY", WorldSector.MEGA_LAB),
        PortalLink(WorldConstants.LAB_FACILITY_CX - 38f, WorldConstants.LAB_FACILITY_CZ - 10f, WorldConstants.LAB_FACILITY_CX, WorldConstants.LAB_FACILITY_CZ - 15f, "NORTH DECK", WorldSector.MEGA_LAB)
    )
    val boostPads = listOf(
        // Metropolis vertical flanking pads
        BoostPad(-18f, -18f, 16.5f, 10f, WorldSector.METROPOLIS),
        BoostPad(18f, -50f, 16.5f, 10f, WorldSector.METROPOLIS),
        // Apex Mega Lab launch pads
        BoostPad(WorldConstants.LAB_FACILITY_CX, WorldConstants.LAB_FACILITY_CZ + 22f, 17.5f, 11f, WorldSector.MEGA_LAB),
        BoostPad(WorldConstants.LAB_FACILITY_CX + 22f, WorldConstants.LAB_FACILITY_CZ - 26f, 17.5f, 11f, WorldSector.MEGA_LAB),
        // Abandoned Industry crane jump pads
        BoostPad(WorldConstants.INDUSTRY_CX - 20f, WorldConstants.INDUSTRY_CZ + 20f, 16.5f, 11f, WorldSector.ABANDONED_INDUSTRY),
        BoostPad(WorldConstants.INDUSTRY_CX + 20f, WorldConstants.INDUSTRY_CZ - 20f, 16.5f, 11f, WorldSector.ABANDONED_INDUSTRY),
        // Timbervale Hollow ridge pads
        BoostPad(WorldConstants.VILLAGE_CX - 18f, WorldConstants.VILLAGE_CZ - 18f, 15.5f, 10f, WorldSector.WOODEN_VILLAGE),
        BoostPad(WorldConstants.VILLAGE_CX + 18f, WorldConstants.VILLAGE_CZ + 18f, 15.5f, 10f, WorldSector.WOODEN_VILLAGE)
    )
    var interactionNotice = ""
    private var interactionNoticeTimer = 0f
    private var portalCooldown = 0f
    private var boostCooldown = 0f

    val vehicles = ArrayList<RoadVehicle>()
    val drones = ArrayList<PatrolDrone>()
    val helicopters = ArrayList<GunshipHeli>()
    val birds = ArrayList<FlockBird>()

    var onMatchFinished: ((MatchResultSummary) -> Unit)? = null
    var onPlayerFired: ((WeaponType) -> Unit)? = null
    var onBotFired: ((Float) -> Unit)? = null
    var onReloadStarted: ((WeaponType) -> Unit)? = null
    var onEmptyClick: (() -> Unit)? = null
    var onWeaponSwitched: (() -> Unit)? = null
    var onGrenadeThrown: ((Float) -> Unit)? = null
    var onExplosion: ((Float, Boolean) -> Unit)? = null
    var onEnemyHit: ((Boolean) -> Unit)? = null
    var onPlayerDamaged: (() -> Unit)? = null
    var onFootstep: ((Boolean) -> Unit)? = null
    var onPlayerLanded: (() -> Unit)? = null
    var onMechStep: ((Float, Boolean) -> Unit)? = null
    var onMechServo: ((Float) -> Unit)? = null
    var onMechDestroyed: ((Float) -> Unit)? = null
    var onSurfaceImpact: ((Float) -> Unit)? = null
    private var emptyClickCooldown = 0f
    private var mechStepAudioCooldown = 0f
    private var mechServoAudioCooldown = 0f
    private var surfaceImpactAudioCooldown = 0f

    private var colliders: List<BoxCollider> = emptyList()

    val isLobbyPreview: Boolean
        get() = matchManager.phase == MatchPhase.MENU

    init {
        initLivingWorld()
        syncLobbyPreviewPosition()
        matchManager.onPlayerRespawnBlink = {
            playerDeathElapsedSec = 0f
            respawnBlinkActive = true
            deployTransitionPhase = DeployTransitionPhase.EYE_OPENING
            deployTransitionTimer = 0f
            deployTransitionProgress = 1f
        }
    }

    fun setLobbyFocusZone(focus: com.example.game.model.LobbyZoneFocus) {
        lobbyFocus = focus
        if (isLobbyPreview) updateLobbyCamera()
    }

    fun previewLobbyWeapon(weapon: WeaponType) {
        currentWeapon = weapon
        ammo = weapon.magSize
        onWeaponSwitched?.invoke()
    }

    fun rotateLobbyCharacter(deltaX: Float) {
        when (lobbyFocus) {
            com.example.game.model.LobbyZoneFocus.GARAGE -> {
                garageTurntableYawDeg = (garageTurntableYawDeg + deltaX * 0.48f) % 360f
                garageSpinVel = (deltaX * 1.05f).coerceIn(-140f, 140f)
            }
            com.example.game.model.LobbyZoneFocus.HELIPAD -> {
                helipadTurntableYawDeg = (helipadTurntableYawDeg + deltaX * 0.50f) % 360f
                helipadSpinVel = (deltaX * 1.10f).coerceIn(-150f, 150f)
            }
            com.example.game.model.LobbyZoneFocus.ARMORY -> {
                armoryTurntableYawDeg = (armoryTurntableYawDeg + deltaX * 0.50f) % 360f
                armorySpinVel = (deltaX * 1.10f).coerceIn(-150f, 150f)
            }
            com.example.game.model.LobbyZoneFocus.OPERATIVE -> {
                lobbyYawDeg = (lobbyYawDeg + deltaX * 0.42f) % 360f
                lobbySpinVel = (deltaX * 0.9f).coerceIn(-120f, 120f)
            }
        }
    }

    fun syncLobbyPreviewPosition() {
        playerX = LAB_CENTER_X
        playerZ = LAB_CENTER_Z
        playerY = labPadTopY
        playerVx = 0f; playerVy = 0f; playerVz = 0f
        lobbyYawDeg = 12f
        lobbySpinVel = 0f
        garageSpinVel = 0f
        helipadSpinVel = 0f
        armorySpinVel = 0f
        updateLobbyCamera()
    }

    fun enterLobby() {
        isPaused = false
        matchManager.phase = MatchPhase.MENU
        lobbyFocus = com.example.game.model.LobbyZoneFocus.OPERATIVE
        deployTransitionPhase = DeployTransitionPhase.IDLE
        deployTransitionProgress = 0f
        deployTransitionTimer = 0f
        lobbyDoorOpenFrac = 0f
        cameraShakeTrauma = 0f
        playerKnockVx = 0f; playerKnockVz = 0f
        for (b in bots) b.active = false
        for (p in projectiles) p.active = false
        for (g in grenades) g.active = false
        for (fx in particles) fx.active = false
        for (sr in shockwaveRings) sr.active = false
        for (dc in debrisChunks) dc.active = false
        syncLobbyPreviewPosition()
    }

    fun startDeployTransition() {
        if (deployTransitionPhase != DeployTransitionPhase.IDLE) return
        deployTransitionPhase = DeployTransitionPhase.DOOR_OPENING
        deployTransitionTimer = 0f
        deployTransitionProgress = 0f
        lobbyDoorOpenFrac = 0f
        lobbySpinVel = 0f
        onDeployDoorOpen?.invoke()
    }

    private fun updateDeployTransition(dt: Float) {
        when (deployTransitionPhase) {
            DeployTransitionPhase.IDLE -> {
                if (isLobbyPreview && lobbyDoorOpenFrac > 0.001f) {
                    lobbyDoorOpenFrac = (lobbyDoorOpenFrac - dt * 1.8f).coerceAtLeast(0f)
                }
            }
            DeployTransitionPhase.DOOR_OPENING -> {
                deployTransitionTimer += dt
                val frac = (deployTransitionTimer / 1.05f).coerceIn(0f, 1f)
                val eased = 1f - (1f - frac) * (1f - frac)
                lobbyDoorOpenFrac = eased
                deployTransitionProgress = frac
                if (deployTransitionTimer >= 1.05f) {
                    deployTransitionPhase = DeployTransitionPhase.EYE_CLOSING
                    deployTransitionTimer = 0f
                    deployTransitionProgress = 0f
                }
            }
            DeployTransitionPhase.EYE_CLOSING -> {
                deployTransitionTimer += dt
                val frac = (deployTransitionTimer / 0.46f).coerceIn(0f, 1f)
                deployTransitionProgress = frac * frac * (3f - 2f * frac)
                if (deployTransitionTimer >= 0.46f) {
                    deployTransitionPhase = DeployTransitionPhase.EYE_OPENING
                    deployTransitionTimer = 0f
                    deployTransitionProgress = 1f
                    onDeployEyePeakClosed?.invoke()
                }
            }
            DeployTransitionPhase.EYE_OPENING -> {
                deployTransitionTimer += dt
                val frac = (deployTransitionTimer / 0.68f).coerceIn(0f, 1f)
                val openEase = 1f - (1f - frac) * (1f - frac) * (1f - frac)
                deployTransitionProgress = (1f - openEase).coerceIn(0f, 1f)
                if (deployTransitionTimer >= 0.68f) {
                    deployTransitionPhase = DeployTransitionPhase.IDLE
                    deployTransitionProgress = 0f
                    deployTransitionTimer = 0f
                    lobbyDoorOpenFrac = 0f
                    if (respawnBlinkActive) {
                        respawnBlinkActive = false
                    } else {
                        onDeployTransitionFinished?.invoke()
                    }
                }
            }
        }
    }

    fun attachColliders(worldColliders: List<BoxCollider>) {
        val hadColliders = colliders.isNotEmpty()
        colliders = worldColliders
        navGraph.rebuild(worldColliders)
        if (!hadColliders && !isLobbyPreview && matchManager.phase != MatchPhase.RESULTS) {
            matchManager.setupRoundAndSpawns(
                settings = settings,
                bots = bots,
                navGraph = navGraph,
                colliders = worldColliders,
                spawnPlayerAt = ::spawnPlayerAt
            )
        }
    }

    fun deployToSector(sector: WorldSector, newSettings: GameSettings, skipCountdown: Boolean = false) {
        settings = newSettings
        isPaused = false
        botAi.resetMemory()
        cameraShakeTrauma = 0f
        playerKnockVx = 0f; playerKnockVz = 0f
        for (p in projectiles) p.active = false
        for (g in grenades) g.active = false
        for (fx in particles) fx.active = false
        for (sr in shockwaveRings) sr.active = false
        for (dc in debrisChunks) dc.active = false
        for (sp in supplyPickups) {
            val (rx, rz) = pickRandomWalkablePickupPos(sp.sector, colliders)
            sp.x = rx
            sp.z = rz
            sp.available = true
            sp.respawnTimer = 0f
        }
        playerDeathElapsedSec = 0f
        respawnBlinkActive = false

        // Keep player's Armory-selected weapon active on deploy!
        ammo = currentWeapon.magSize
        reloadTimer = 0f
        fireCooldown = 0f
        hitMarkerTimer = 0f
        damageFlashTimer = 0f
        playerGrenades = 2
        playerGrenadeCooldown = 0f
        input.crouching = false
        input.grenadeRequested = false

        matchManager.startMatch(
            selectedSector = sector,
            settings = newSettings,
            bots = bots,
            navGraph = navGraph,
            colliders = colliders,
            spawnPlayerAt = ::spawnPlayerAt,
            skipCountdown = skipCountdown
        )
        updateCameraRig()
    }

    private fun spawnPlayerAt(x: Float, z: Float, yawDeg: Float) {
        playerX = x
        playerZ = z
        playerY = getSupportSurfaceHeight(x, 10f, z)
        playerVx = 0f; playerVy = 0f; playerVz = 0f
        playerKnockVx = 0f; playerKnockVz = 0f
        cameraShakeTrauma = 0f
        playerYawDeg = yawDeg
        cameraPitchDeg = 12f
        isGrounded = true
        jetFuel = 1f
        health = maxHealth
        shield = maxShield
        shieldDelay = 0f
        ammo = currentWeapon.magSize
        reloadTimer = 0f
        playerGrenades = 2
        updateCameraRig()
    }

    private fun initLivingWorld() {
        // Expanded sci-fi ground fleet across all 4 arenas (6 Skimmers, 4 Armored Tankers, 6 Battle Tanks = 16 vehicles!)
        vehicles.add(RoadVehicle(false, 2.4f, -85f, 18f, 1f, 0.20f, 0.72f, 0.92f, vehicleKind = SciFiVehicleKind.INTERCEPTOR_SKIMMER))
        vehicles.add(RoadVehicle(false, -2.4f, 36f, 19f, -1f, 0.92f, 0.58f, 0.18f, vehicleKind = SciFiVehicleKind.INTERCEPTOR_SKIMMER))
        vehicles.add(RoadVehicle(false, 45.6f, -92f, 17f, 1f, 0.25f, 0.85f, 0.75f, vehicleKind = SciFiVehicleKind.INTERCEPTOR_SKIMMER))
        vehicles.add(RoadVehicle(true, -2.4f, 35f, 18f, -1f, 0.22f, 0.82f, 0.96f, vehicleKind = SciFiVehicleKind.INTERCEPTOR_SKIMMER))
        vehicles.add(RoadVehicle(true, WorldConstants.LAB_FACILITY_CX - 34f, WorldConstants.LAB_FACILITY_CZ + 26f, 0f, 1f, 0.18f, 0.92f, 1.0f, isStatic = true, staticRotY = -42f, vehicleKind = SciFiVehicleKind.INTERCEPTOR_SKIMMER))
        vehicles.add(RoadVehicle(false, WorldConstants.INDUSTRY_CX - 28f, WorldConstants.INDUSTRY_CZ - 34f, 0f, 1f, 1.0f, 0.54f, 0.16f, isStatic = true, staticRotY = 128f, vehicleKind = SciFiVehicleKind.INTERCEPTOR_SKIMMER))
        // 4 Heavy Armored Tankers
        vehicles.add(RoadVehicle(false, -45.6f, 20f, 11f, -1f, 0.28f, 0.72f, 0.88f, vehicleKind = SciFiVehicleKind.ARMORED_TANKER))
        vehicles.add(RoadVehicle(true, 2.4f, -72f, 11f, 1f, 0.92f, 0.45f, 0.22f, vehicleKind = SciFiVehicleKind.ARMORED_TANKER))
        vehicles.add(RoadVehicle(true, WorldConstants.LAB_FACILITY_CX + 38f, WorldConstants.LAB_FACILITY_CZ + 22f, 0f, 1f, 0.30f, 0.78f, 0.94f, isStatic = true, staticRotY = 215f, vehicleKind = SciFiVehicleKind.ARMORED_TANKER))
        vehicles.add(RoadVehicle(false, WorldConstants.VILLAGE_CX + 32f, WorldConstants.VILLAGE_CZ - 26f, 0f, 1f, 0.76f, 0.56f, 0.34f, isStatic = true, staticRotY = -125f, vehicleKind = SciFiVehicleKind.ARMORED_TANKER))
        // 6 Battle Tanks patrolling / defending all 4 arenas
        vehicles.add(RoadVehicle(true, -45.6f, -55f, 12f, 1f, 0.88f, 0.72f, 0.22f, isTank = true, vehicleKind = SciFiVehicleKind.TANK))
        vehicles.add(RoadVehicle(true, WorldConstants.INDUSTRY_CX + 30f, WorldConstants.INDUSTRY_CZ - 26f, 0f, 1f, 0.70f, 0.56f, 0.40f, isTank = true, isStatic = true, staticRotY = 35f, vehicleKind = SciFiVehicleKind.TANK))
        vehicles.add(RoadVehicle(true, WorldConstants.INDUSTRY_CX - 32f, WorldConstants.INDUSTRY_CZ + 30f, 0f, 1f, 0.65f, 0.54f, 0.42f, isTank = true, isStatic = true, staticRotY = 210f, vehicleKind = SciFiVehicleKind.TANK))
        vehicles.add(RoadVehicle(true, WorldConstants.LAB_FACILITY_CX + 36f, WorldConstants.LAB_FACILITY_CZ - 36f, 0f, 1f, 0.52f, 0.78f, 0.90f, isTank = true, isStatic = true, staticRotY = 145f, vehicleKind = SciFiVehicleKind.TANK))
        vehicles.add(RoadVehicle(true, WorldConstants.LAB_FACILITY_CX - 32f, WorldConstants.LAB_FACILITY_CZ - 28f, 0f, 1f, 0.24f, 0.62f, 0.82f, isTank = true, isStatic = true, staticRotY = 55f, vehicleKind = SciFiVehicleKind.TANK))
        vehicles.add(RoadVehicle(true, WorldConstants.VILLAGE_CX - 30f, WorldConstants.VILLAGE_CZ + 28f, 0f, 1f, 0.66f, 0.52f, 0.32f, isTank = true, isStatic = true, staticRotY = 120f, vehicleKind = SciFiVehicleKind.TANK))

        // Low-altitude city & sector patrol drones (8 hostile + 1 friendly Lab Warehouse showcase drone)
        drones.add(PatrolDrone(-20f, -32f, 14f, 7.5f, 0.52f, 0.4f))
        drones.add(PatrolDrone(-14f, -44f, 22f, 11.5f, -0.44f, 2.2f))
        drones.add(PatrolDrone(10f, -68f, 22f, 28f, -0.42f, 1.8f))
        drones.add(PatrolDrone(WorldConstants.LAB_FACILITY_CX, WorldConstants.LAB_FACILITY_CZ, 32f, 13.5f, 0.36f, 0.8f))
        drones.add(PatrolDrone(WorldConstants.LAB_FACILITY_CX - 18f, WorldConstants.LAB_FACILITY_CZ + 16f, 26f, 18.5f, -0.40f, 3.5f))
        drones.add(PatrolDrone(WorldConstants.INDUSTRY_CX, WorldConstants.INDUSTRY_CZ, 32f, 12.5f, 0.42f, 1.2f))
        drones.add(PatrolDrone(WorldConstants.INDUSTRY_CX + 22f, WorldConstants.INDUSTRY_CZ - 18f, 26f, 16.5f, -0.34f, 2.7f))
        drones.add(PatrolDrone(WorldConstants.VILLAGE_CX, WorldConstants.VILLAGE_CZ, 42f, 22f, -0.32f, 2.5f))
        // Lab Warehouse inspection drone orbiting cleanly inside the sealed showroom bay
        drones.add(PatrolDrone(LAB_CENTER_X, LAB_CENTER_Z - 3.0f, 8.2f, 5.4f, 0.48f, 1.0f, isHostile = false))

        // Expanded flying jet / gunship squadron across all 4 arenas (6 jets!)
        helicopters.add(GunshipHeli(-20f, -35f, 52f, 28f, 0.26f, 0.0f))
        helicopters.add(GunshipHeli(12f, -55f, 64f, 36f, -0.24f, 3.1f))
        helicopters.add(GunshipHeli(WorldConstants.LAB_FACILITY_CX, WorldConstants.LAB_FACILITY_CZ, 54f, 34f, -0.22f, 2.2f))
        helicopters.add(GunshipHeli(WorldConstants.LAB_FACILITY_CX + 18f, WorldConstants.LAB_FACILITY_CZ - 16f, 68f, 40f, 0.21f, 5.0f))
        helicopters.add(GunshipHeli(WorldConstants.INDUSTRY_CX, WorldConstants.INDUSTRY_CZ, 52f, 28f, 0.25f, 4.1f))
        helicopters.add(GunshipHeli(WorldConstants.VILLAGE_CX, WorldConstants.VILLAGE_CZ, 58f, 32f, -0.23f, 1.1f))

        // Flock birds soaring over Timbervale Hollow (Wooden Village) & Neo-Metropolis parks
        for (i in 0 until 10) {
            val overVillage = i >= 4
            birds.add(
                FlockBird(
                    centerX = if (overVillage) WorldConstants.VILLAGE_CX else -15f,
                    centerZ = if (overVillage) WorldConstants.VILLAGE_CZ else -15f,
                    radius = 30f + (i % 4) * 14f,
                    altitude = 24f + (i % 3) * 6f,
                    speed = 0.24f + (i % 3) * 0.05f,
                    angle = i * 0.62f,
                    flapPhase = i * 0.9f
                )
            )
        }
    }

    fun step(rawDt: Float) {
        if (isPaused || matchManager.phase == MatchPhase.RESULTS) return
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        worldTimeSec += dt
        updateDeployTransition(dt)

        if (matchManager.phase == MatchPhase.MENU) {
            stepLobbyShowcase(dt)
            return
        }

        updateAtmosphere(dt)
        updateLivingWorld(dt)
        updateParticles(dt)
        updatePickups(dt)
        updateInteractiveWorld(dt)

        matchManager.step(
            dt = dt,
            settings = settings,
            bots = bots,
            playerX = playerX,
            playerY = playerY,
            playerZ = playerZ,
            navGraph = navGraph,
            colliders = colliders,
            spawnPlayerAt = ::spawnPlayerAt,
            onBetweenWaveHeal = {
                shield = maxShield
                health = min(maxHealth, health + 35f)
            },
            onZoneDamagePlayer = { dmg ->
                if (matchManager.playerAlive) {
                    applyPlayerDamage(dmg)
                }
            },
            onMatchCompleted = { summary ->
                onMatchFinished?.invoke(summary)
            }
        )

        val inActiveCombat = matchManager.phase == MatchPhase.ACTIVE_MATCH
        updatePlayer(dt, allowCombat = inActiveCombat)

        if (matchManager.phase == MatchPhase.ACTIVE_MATCH || matchManager.phase == MatchPhase.ROUND_COMPLETED) {
            botAi.stepBots(
                dt = dt,
                bots = bots,
                playerAlive = matchManager.playerAlive,
                playerTeam = matchManager.playerTeam,
                playerX = playerX,
                playerY = playerY,
                playerZ = playerZ,
                playerCrouching = input.crouching,
                difficulty = settings.difficulty,
                nightFactor = atmosphere.nightFactor,
                weather = settings.weatherMode,
                colliders = colliders,
                vehicles = vehicles,
                navGraph = navGraph,
                objectives = matchManager.zones,
                canRespawn = matchManager.allowsMidMatchRespawn(),
                allowFire = inActiveCombat,
                onFireShot = { bot, ox, oy, oz, dx, dy, dz ->
                    val isBlue = bot.team == TeamSide.BLUE
                    val r = if (isBlue) 0.25f else 1.0f
                    val g = if (isBlue) 0.90f else 0.24f
                    val b = if (isBlue) 1.0f else 0.22f
                    val dmg = bot.weapon.damage * (0.42f + settings.difficulty.accuracy * 0.28f)
                    spawnProjectile(
                        shooterId = bot.id,
                        shooterTeam = bot.team,
                        weaponType = bot.weapon,
                        x = ox, y = oy, z = oz,
                        dx = dx, dy = dy, dz = dz,
                        speed = bot.weapon.projectileSpeed * 0.65f,
                        damage = dmg,
                        r = r, g = g, b = b
                    )
                    spawnMuzzleOrJetParticle(ox, oy, oz, r, g, b)
                    botAi.emitSound(bot.id, bot.team, SoundType.GUNSHOT, ox, oy, oz)
                    onBotFired?.invoke(distToPlayer(ox, oz))
                },
                onThrowGrenade = { bot, tx, ty, tz ->
                    throwGrenadeArc(bot.id, bot.team, bot.x, bot.y + 1.5f, bot.z, tx, ty + 0.5f, tz)
                    onGrenadeThrown?.invoke(distToPlayer(bot.x, bot.z))
                },
                onRequestRespawn = { bot ->
                    matchManager.respawnBot(bot, playerX, playerZ, bots, navGraph, colliders)
                },
                sectorBounds = WorldConstants.boundsFor(matchManager.sector),
                brZoneActive = (matchManager.mode == GameMode.BATTLE_ROYALE),
                brZoneCenterX = matchManager.zoneCenterX,
                brZoneCenterZ = matchManager.zoneCenterZ,
                brZoneRadius = matchManager.zoneRadius
            )
        }

        updateProjectiles(dt)
        updateGrenades(dt)
    }

    private fun updateAtmosphere(dt: Float) {
        val preset = settings.timePreset
        if (preset == TimePreset.AUTO) {
            cycleNorm = (cycleNorm + dt * 0.0045f) % 1.0f
        } else {
            cycleNorm = preset.normalizedTime ?: 0.68f
        }

        val sunAngle = cycleNorm * 2f * PI.toFloat()
        val sunElev = sin(sunAngle)
        val sunHoriz = cos(sunAngle)
        atmosphere.sunX = sunHoriz * 0.68f
        atmosphere.sunY = if (sunElev > -0.15f) sunElev.coerceAtLeast(0.14f) else 0.42f
        atmosphere.sunZ = 0.55f

        val night = ((-sunElev + 0.15f) / 0.55f).coerceIn(0f, 1f)
        val dusk = (1f - abs(sunElev) * 3.2f).coerceIn(0f, 1f)
        atmosphere.nightFactor = night

        atmosphere.timeLabel = when {
            night > 0.65f -> "NIGHT"
            dusk > 0.35f -> "DUSK"
            else -> "DAY"
        }

        // Genuine dark night sky so player mech torch, sci-fi lamps & moving drone spotlights dramatically light the world
        var zenR = lerp(0.10f, 0.008f, night)
        var zenG = lerp(0.32f, 0.014f, night)
        var zenB = lerp(0.62f, 0.032f, night)

        var horR = lerp(0.50f, 0.018f, night) + dusk * 0.30f * (1f - night)
        var horG = lerp(0.66f, 0.028f, night) + dusk * 0.14f * (1f - night)
        var horB = lerp(0.80f, 0.056f, night) - dusk * 0.08f * (1f - night)

        var sunR = lerp(1.0f, 0.22f, night) + dusk * 0.14f * (1f - night)
        var sunG = lerp(0.95f, 0.28f, night) - dusk * 0.16f * (1f - night)
        var sunB = lerp(0.88f, 0.46f, night) - dusk * 0.28f * (1f - night)

        var fogDensity = 0.0017f
        var cloudDensity = 0.42f

        when (settings.weatherMode) {
            WeatherMode.CLEAR -> Unit
            WeatherMode.STORM -> {
                zenR *= 0.55f; zenG *= 0.62f; zenB *= 0.78f
                horR *= 0.58f; horG *= 0.65f; horB *= 0.80f
                sunR *= 0.55f; sunG *= 0.64f; sunB *= 0.76f
                fogDensity = 0.0042f
                cloudDensity = 0.82f
                spawnWeatherParticle(isSand = false)
            }
            WeatherMode.SANDSTORM -> {
                zenR = lerp(zenR, 0.64f, 0.52f)
                zenG = lerp(zenG, 0.48f, 0.52f)
                zenB = lerp(zenB, 0.30f, 0.52f)
                horR = lerp(horR, 0.78f, 0.68f)
                horG = lerp(horG, 0.58f, 0.68f)
                horB = lerp(horB, 0.36f, 0.68f)
                fogDensity = 0.0058f
                cloudDensity = 0.62f
                spawnWeatherParticle(isSand = true)
            }
        }

        if (settings.weatherMode == WeatherMode.SANDSTORM && Random.nextFloat() < 0.30f) {
            spawnWeatherParticle(isSand = true)
        }

        // Distinct per-sector cinematic color grading & horizon haze (scaled down cleanly at night so darkness stays real!)
        val dayGrade = (1f - night * 0.85f).coerceIn(0.12f, 1f)
        when (matchManager.sector) {
            WorldSector.METROPOLIS -> {
                zenB = (zenB + 0.04f * dayGrade).coerceAtMost(0.9f)
                horR = lerp(horR, 0.28f * dayGrade, 0.24f)
                horG = lerp(horG, 0.42f * dayGrade, 0.20f)
                horB = lerp(horB, 0.62f * dayGrade, 0.28f)
                fogDensity = max(fogDensity, 0.0024f)
            }
            WorldSector.MEGA_LAB -> {
                zenR = lerp(zenR, 0.14f * dayGrade, 0.30f)
                zenG = lerp(zenG, 0.28f * dayGrade, 0.35f)
                zenB = lerp(zenB, 0.48f * dayGrade, 0.35f)
                horR = lerp(horR, 0.34f * dayGrade, 0.32f)
                horG = lerp(horG, 0.56f * dayGrade, 0.35f)
                horB = lerp(horB, 0.72f * dayGrade, 0.38f)
                sunR = lerp(sunR, 0.86f * dayGrade, 0.25f)
                sunG = lerp(sunG, 0.96f * dayGrade, 0.25f)
                sunB = lerp(sunB, 1.0f * dayGrade, 0.35f)
                fogDensity = max(fogDensity, 0.0026f)
            }
            WorldSector.ABANDONED_INDUSTRY -> {
                zenR = lerp(zenR, 0.42f * dayGrade, 0.30f)
                zenG = lerp(zenG, 0.34f * dayGrade, 0.28f)
                zenB = lerp(zenB, 0.24f * dayGrade, 0.30f)
                horR = lerp(horR, 0.66f * dayGrade, 0.38f)
                horG = lerp(horG, 0.50f * dayGrade, 0.32f)
                horB = lerp(horB, 0.34f * dayGrade, 0.34f)
                sunR = lerp(sunR, 1.0f * dayGrade, 0.22f)
                sunG = lerp(sunG, 0.82f * dayGrade, 0.22f)
                fogDensity = max(fogDensity, 0.0032f)
            }
            WorldSector.WOODEN_VILLAGE -> {
                zenR = lerp(zenR, 0.24f * dayGrade, 0.20f)
                zenG = lerp(zenG, 0.42f * dayGrade, 0.22f)
                zenB = lerp(zenB, 0.54f * dayGrade, 0.18f)
                horR = lerp(horR, 0.62f * dayGrade, 0.26f)
                horG = lerp(horG, 0.68f * dayGrade, 0.26f)
                horB = lerp(horB, 0.58f * dayGrade, 0.22f)
                fogDensity = max(fogDensity, 0.0023f)
            }
        }

        atmosphere.zenithR = zenR; atmosphere.zenithG = zenG; atmosphere.zenithB = zenB
        atmosphere.horizonR = horR; atmosphere.horizonG = horG; atmosphere.horizonB = horB
        atmosphere.fogR = horR * 0.94f; atmosphere.fogG = horG * 0.94f; atmosphere.fogB = horB * 0.94f
        atmosphere.sunR = sunR.coerceIn(0.25f, 1.2f)
        atmosphere.sunG = sunG.coerceIn(0.25f, 1.2f)
        atmosphere.sunB = sunB.coerceIn(0.30f, 1.2f)
        atmosphere.skyAmbR = lerp(0.34f, 0.16f, night)
        atmosphere.skyAmbG = lerp(0.42f, 0.24f, night)
        atmosphere.skyAmbB = lerp(0.54f, 0.38f, night)
        atmosphere.gndAmbR = lerp(0.22f, 0.10f, night)
        atmosphere.gndAmbG = lerp(0.20f, 0.12f, night)
        atmosphere.gndAmbB = lerp(0.20f, 0.16f, night)
        atmosphere.cloudR = lerp(0.92f, 0.28f, night)
        atmosphere.cloudG = lerp(0.92f, 0.36f, night)
        atmosphere.cloudB = lerp(0.96f, 0.50f, night)
        atmosphere.fogDensity = fogDensity
        atmosphere.cloudDensity = cloudDensity
    }

    private fun updatePlayer(dt: Float, allowCombat: Boolean) {
        val (dx, dy) = input.consumeLookDelta()
        val sens = settings.lookSensitivity * (if (input.aiming) 0.55f else 1.0f)
        playerYawDeg = (playerYawDeg - dx * 0.24f * sens) % 360f
        val ySign = if (settings.invertY) -1f else 1f
        // Full vertical sky elevation down to -68 deg (looking steep up at flying drones) and +52 deg downward
        cameraPitchDeg = (cameraPitchDeg + dy * 0.20f * sens * ySign).coerceIn(-68f, 52f)

        // Magnetic tactical Aim Assist for mobile touch controls (active combat only)
        if (allowCombat && matchManager.playerAlive) {
            val assistCone = if (input.aiming) 7.5f else 5.2f
            val lock = findBestAimTarget(maxConeDeg = assistCone, maxRange = 85f)
            hasAimAssistLock = (lock != null)
            lockedBotId = lock?.botId ?: -99
            lockedDroneIdx = lock?.droneIdx ?: -99
            if (lock != null && (input.firing || input.aiming || abs(dx) > 0.25f || abs(dy) > 0.25f)) {
                val pullSpeed = if (input.firing || input.aiming) 6.5f else 2.6f
                val targetYaw = atan2(lock.x - playerX, lock.z - playerZ) * 180f / PI.toFloat()
                var yawErr = (targetYaw - playerYawDeg) % 360f
                if (yawErr > 180f) yawErr -= 360f
                if (yawErr < -180f) yawErr += 360f
                playerYawDeg = (playerYawDeg + yawErr * min(1f, dt * pullSpeed)) % 360f

                val cdx = camLookX - camX
                val cdy = camLookY - camY
                val cdz = camLookZ - camZ
                val cLen = sqrt(cdx * cdx + cdy * cdy + cdz * cdz).coerceAtLeast(1e-4f)
                val curDirY = cdy / cLen
                val tdx = lock.x - camX
                val tdy = lock.y - camY
                val tdz = lock.z - camZ
                val tLen = sqrt(tdx * tdx + tdy * tdy + tdz * tdz).coerceAtLeast(1e-4f)
                val desiredDirY = tdy / tLen
                cameraPitchDeg = (cameraPitchDeg - (desiredDirY - curDirY) * 30f * min(1f, dt * pullSpeed)).coerceIn(-68f, 52f)
            }
        } else {
            hasAimAssistLock = false
            lockedBotId = -99
            lockedDroneIdx = -99
        }

        hitMarkerTimer = (hitMarkerTimer - dt).coerceAtLeast(0f)
        damageFlashTimer = (damageFlashTimer - dt).coerceAtLeast(0f)
        fireCooldown = (fireCooldown - dt).coerceAtLeast(0f)
        emptyClickCooldown = (emptyClickCooldown - dt).coerceAtLeast(0f)
        recoilAmount = (recoilAmount - dt * 5f).coerceAtLeast(0f)
        playerGrenadeCooldown = (playerGrenadeCooldown - dt).coerceAtLeast(0f)
        shootStanceTimer = if (input.firing || input.aiming) 1.25f else (shootStanceTimer - dt).coerceAtLeast(0f)
        landingSquatTimer = (landingSquatTimer - dt).coerceAtLeast(0f)

        if (!matchManager.playerAlive) {
            playerDeathElapsedSec += dt
            updateCameraRig()
            return
        }
        playerDeathElapsedSec = 0f

        // Training safety: prevent player defeat
        if (matchManager.mode == GameMode.TRAINING && health < 35f) {
            health = maxHealth
            shield = maxShield
        }

        input.requestedWeapon?.let { req ->
            if (req != currentWeapon) {
                currentWeapon = req
                ammo = req.magSize
                reloadTimer = 0f
                fireCooldown = 0.2f
                onWeaponSwitched?.invoke()
            }
            input.requestedWeapon = null
        }

        if (input.reloadRequested && reloadTimer <= 0f && ammo < currentWeapon.magSize) {
            reloadTimer = currentWeapon.reloadSec
            onReloadStarted?.invoke(currentWeapon)
        }
        input.reloadRequested = false

        if (reloadTimer > 0f) {
            reloadTimer -= dt
            if (reloadTimer <= 0f) {
                reloadTimer = 0f
                ammo = currentWeapon.magSize
            }
        }

        val yawRad = Math.toRadians(playerYawDeg.toDouble()).toFloat()
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val rightX = -cos(yawRad)
        val rightZ = sin(yawRad)

        val inX = input.moveX.coerceIn(-1f, 1f)
        val inY = input.moveY.coerceIn(-1f, 1f)
        val mag = sqrt(inX * inX + inY * inY)

        if (input.sprint && mag > 0.2f) input.crouching = false

        val moveSpeed = when {
            input.crouching -> 5.4f
            input.aiming -> 6.5f
            input.sprint && mag > 0.2f -> 15.2f
            else -> 10.4f
        }

        val wishX = fwdX * inY + rightX * inX
        val wishZ = fwdZ * inY + rightZ * inX
        val wishLen = sqrt(wishX * wishX + wishZ * wishZ)
        if (wishLen > 0.01f) {
            val scale = min(1f, wishLen) / wishLen
            playerVx = wishX * scale * moveSpeed
            playerVz = wishZ * scale * moveSpeed
            if (isGrounded) {
                walkPhase += dt * moveSpeed * 1.15f
                if (!input.crouching) {
                    footstepTimer -= dt
                    if (footstepTimer <= 0f) {
                        footstepTimer = if (input.sprint) 0.34f else 0.55f
                        botAi.emitSound(-1, matchManager.playerTeam, SoundType.FOOTSTEP, playerX, playerY, playerZ)
                        onFootstep?.invoke(input.sprint)
                    }
                }
            }
        } else {
            playerVx *= (1f - min(1f, dt * 12f))
            playerVz *= (1f - min(1f, dt * 12f))
        }

        if (input.jumpHeld) {
            jumpHoldSec += dt
        } else {
            jumpHoldSec = 0f
            jumpHoldPropulsionArmed = false
        }

        if (input.jumpPressed) {
            input.crouching = false
            if (isGrounded) {
                playerVy = 11.2f
                isGrounded = false
                input.jumpPressed = false
                jumpHoldPropulsionArmed = true
            } else if (jetFuel > 0.05f) {
                jetpackBurstTimer = max(jetpackBurstTimer, 0.22f)
                input.jumpPressed = false
            }
        }

        // Long-hold >= 0.20s on Jump opens a smooth propulsion burst (~0.24s+ minimum pulse while fueled)
        if (input.jumpHeld && jumpHoldSec >= 0.20f && jetFuel > 0.05f) {
            if (jumpHoldPropulsionArmed) {
                jetpackBurstTimer = max(jetpackBurstTimer, 0.24f)
                jumpHoldPropulsionArmed = false
            } else if (!isGrounded) {
                jetpackBurstTimer = max(jetpackBurstTimer, 0.08f)
            }
        }

        if (jetpackBurstTimer > 0f && jetFuel > 0.02f) {
            jetpackBurstTimer = (jetpackBurstTimer - dt).coerceAtLeast(0f)
            playerVy = min(11.4f, max(playerVy, 2.2f) + 32f * dt)
            jetFuel = (jetFuel - 0.52f * dt).coerceAtLeast(0f)
            val nozzleBaseY = playerY + 1.18f - crouchBlend * 0.34f
            val backX = playerX - fwdX * 0.27f
            val backZ = playerZ - fwdZ * 0.27f
            spawnJetpackCombustionFlame(backX - rightX * 0.17f, nozzleBaseY, backZ - rightZ * 0.17f)
            spawnJetpackCombustionFlame(backX + rightX * 0.17f, nozzleBaseY, backZ + rightZ * 0.17f)
        } else if (isGrounded && !input.jumpHeld) {
            jetpackBurstTimer = 0f
            jetFuel = (jetFuel + 0.44f * dt).coerceAtMost(1f)
        }

        playerVy -= 24f * dt
        val knockDecay = if (isGrounded) 7.2f else 1.75f
        val kScale = (1f - min(1f, dt * knockDecay))
        val totalVx = playerVx + playerKnockVx
        val totalVz = playerVz + playerKnockVz
        playerKnockVx *= kScale
        playerKnockVz *= kScale
        if (abs(playerKnockVx) < 0.05f) playerKnockVx = 0f
        if (abs(playerKnockVz) < 0.05f) playerKnockVz = 0f

        val sb = WorldConstants.boundsFor(matchManager.sector)
        val pMargin = 3.2f
        val nextX = sb.clampX(playerX + totalVx * dt, pMargin)
        val nextZ = sb.clampZ(playerZ + totalVz * dt, pMargin)
        val nextY = playerY + playerVy * dt

        val resolvedXZ = resolveCylinderCollision(playerX, playerZ, nextX, playerY, nextZ, 0.68f)
        playerX = sb.clampX(resolvedXZ.first, pMargin)
        playerZ = sb.clampZ(resolvedXZ.second, pMargin)

        val groundH = getSupportSurfaceHeight(playerX, playerY, playerZ)
        if (nextY <= groundH) {
            if (!isGrounded && playerVy < -4f) {
                landingSquatTimer = 0.18f
                if (playerVy < -5.5f) {
                    cameraShakeTrauma = max(cameraShakeTrauma, 0.28f)
                    onPlayerLanded?.invoke()
                }
            }
            playerY = groundH
            playerVy = 0f
            isGrounded = true
        } else {
            playerY = nextY
            isGrounded = false
        }

        val targetJumpBlend = when {
            !isGrounded -> 1f
            landingSquatTimer > 0f -> (landingSquatTimer / 0.18f) * 0.65f
            else -> 0f
        }
        jumpAirBlend += (targetJumpBlend - jumpAirBlend) * min(1f, dt * 14f)
        val targetCrouch = if (input.crouching && isGrounded) 1f else 0f
        crouchBlend += (targetCrouch - crouchBlend) * min(1f, dt * 12f)

        updateCameraRig()

        if (allowCombat) {
            if (input.firing && reloadTimer <= 0f && fireCooldown <= 0f) {
                if (ammo > 0) {
                    firePlayerWeapon()
                } else {
                    if (emptyClickCooldown <= 0f) {
                        emptyClickCooldown = 0.32f
                        onEmptyClick?.invoke()
                    }
                    reloadTimer = currentWeapon.reloadSec
                    onReloadStarted?.invoke(currentWeapon)
                }
            }
            if (input.grenadeRequested) {
                input.grenadeRequested = false
                if (playerGrenades > 0 && playerGrenadeCooldown <= 0f) {
                    playerGrenades--
                    playerGrenadeCooldown = 4.5f
                    val originY = playerY + (if (input.crouching) 1.08f else 1.48f)
                    val aimLock = findBestAimTarget(maxConeDeg = 14f, maxRange = 42f)
                    val tx: Float
                    val ty: Float
                    val tz: Float
                    if (aimLock != null) {
                        tx = aimLock.x
                        ty = (aimLock.y - 0.85f).coerceAtLeast(TerrainSampler.getGroundHeight(aimLock.x, aimLock.z))
                        tz = aimLock.z
                    } else {
                        val throwRange = (22f - cameraPitchDeg * 0.34f).coerceIn(7f, 34f)
                        tx = playerX + fwdX * throwRange
                        tz = playerZ + fwdZ * throwRange
                        ty = TerrainSampler.getSupportSurfaceHeight(tx, playerY + 4f, tz, colliders)
                    }
                    throwGrenadeArc(-1, matchManager.playerTeam, playerX, originY, playerZ, tx, ty, tz)
                    onGrenadeThrown?.invoke(0f)
                }
            }
        } else {
            input.grenadeRequested = false
        }

        if (shieldDelay > 0f) {
            shieldDelay -= dt
        } else if (shield < maxShield) {
            shield = min(maxShield, shield + 14f * dt)
        }
    }

    private fun stepLobbyShowcase(dt: Float) {
        updateAtmosphere(dt)
        updateLivingWorld(dt)
        updateParticles(dt)

        if (abs(lobbySpinVel) > 0.2f) {
            lobbyYawDeg = (lobbyYawDeg + lobbySpinVel * dt) % 360f
            lobbySpinVel *= (1f - min(1f, dt * 4.5f))
        } else {
            lobbySpinVel = 0f
        }

        if (abs(garageSpinVel) > 0.2f) {
            garageTurntableYawDeg = (garageTurntableYawDeg + garageSpinVel * dt) % 360f
            garageSpinVel *= (1f - min(1f, dt * 4.5f))
        } else {
            garageSpinVel = 0f
            garageTurntableYawDeg = (garageTurntableYawDeg + 16f * dt) % 360f
        }

        if (abs(helipadSpinVel) > 0.2f) {
            helipadTurntableYawDeg = (helipadTurntableYawDeg + helipadSpinVel * dt) % 360f
            helipadSpinVel *= (1f - min(1f, dt * 4.5f))
        } else {
            helipadSpinVel = 0f
            helipadTurntableYawDeg = (helipadTurntableYawDeg + 11f * dt) % 360f
        }

        if (abs(armorySpinVel) > 0.2f) {
            armoryTurntableYawDeg = (armoryTurntableYawDeg + armorySpinVel * dt) % 360f
            armorySpinVel *= (1f - min(1f, dt * 4.5f))
        } else {
            armorySpinVel = 0f
            armoryTurntableYawDeg = (armoryTurntableYawDeg + 20f * dt) % 360f
        }

        playerX = LAB_CENTER_X
        playerZ = LAB_CENTER_Z
        playerY = labPadTopY
        updateLobbyCamera(dt)
    }

    private fun updateLobbyCamera(dt: Float = 1f) {
        if (deployTransitionPhase == DeployTransitionPhase.DOOR_OPENING || deployTransitionPhase == DeployTransitionPhase.EYE_CLOSING) {
            val glide = (lobbyDoorOpenFrac).coerceIn(0f, 1f)
            val tx = lerp(LAB_CENTER_X + 0.55f, LAB_CENTER_X + 0.5f, glide)
            val ty = lerp(2.25f, 3.05f, glide)
            val tz = lerp(LAB_CENTER_Z + 4.95f, LAB_CENTER_Z - 16.5f, glide * glide)
            val lx = LAB_CENTER_X + 0.5f
            val ly = lerp(1.55f, 3.25f, glide)
            val lz = lerp(LAB_CENTER_Z - 4.0f, LAB_CENTER_Z - 26.0f, glide)
            val blend = min(1f, dt * 7.5f)
            camX = lerp(camX, tx, blend); camY = lerp(camY, ty, blend); camZ = lerp(camZ, tz, blend)
            camLookX = lerp(camLookX, lx, blend); camLookY = lerp(camLookY, ly, blend); camLookZ = lerp(camLookZ, lz, blend)
            return
        }
        // Automatically pull back on narrower/smaller screens so the entire operative, armory, garage & jet fit cleanly
        val aspectPull = when {
            viewAspect < 0.60f -> 1.62f
            viewAspect < 0.78f -> 1.48f
            viewAspect < 1.15f -> 1.25f
            viewAspect < 1.50f -> 1.12f
            else -> 1.0f
        }
        val baseTx: Float
        val baseTy: Float
        val baseTz: Float
        val lx: Float
        val ly: Float
        val lz: Float
        when (lobbyFocus) {
            com.example.game.model.LobbyZoneFocus.OPERATIVE -> {
                baseTx = LAB_CENTER_X + 0.55f; baseTy = 2.15f; baseTz = LAB_CENTER_Z + 5.15f
                lx = LAB_CENTER_X - 0.15f; ly = 1.38f; lz = LAB_CENTER_Z - 3.0f
            }
            com.example.game.model.LobbyZoneFocus.ARMORY -> {
                baseTx = LAB_CENTER_X - 4.6f; baseTy = 2.15f; baseTz = LAB_CENTER_Z + 4.4f
                lx = LAB_CENTER_X - 11.4f; ly = 1.65f; lz = LAB_CENTER_Z - 1.8f
            }
            com.example.game.model.LobbyZoneFocus.GARAGE -> {
                baseTx = LAB_CENTER_X + 4.3f; baseTy = 3.25f; baseTz = LAB_CENTER_Z + 7.2f
                lx = LAB_CENTER_X + 11.4f; ly = 1.45f; lz = LAB_CENTER_Z + 0.2f
            }
            com.example.game.model.LobbyZoneFocus.HELIPAD -> {
                baseTx = LAB_CENTER_X - 2.6f; baseTy = 4.65f; baseTz = LAB_CENTER_Z + 0.4f
                lx = LAB_CENTER_X + 0.5f; ly = 2.15f; lz = LAB_CENTER_Z - 12.6f
            }
        }
        val tx = lx + (baseTx - lx) * aspectPull
        val ty = ly + (baseTy - ly) * (0.94f + 0.08f * aspectPull)
        val tz = (lz + (baseTz - lz) * aspectPull).coerceAtMost(LAB_CENTER_Z + 15.8f)
        val blend = min(1f, dt * 6.5f)
        if (dt >= 0.99f) {
            camX = tx; camY = ty; camZ = tz
            camLookX = lx; camLookY = ly; camLookZ = lz
        } else {
            camX = lerp(camX, tx, blend); camY = lerp(camY, ty, blend); camZ = lerp(camZ, tz, blend)
            camLookX = lerp(camLookX, lx, blend); camLookY = lerp(camLookY, ly, blend); camLookZ = lerp(camLookZ, lz, blend)
        }
    }

    private fun updateCameraRig() {
        val yawRad = Math.toRadians(playerYawDeg.toDouble()).toFloat()
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val rightX = -cos(yawRad)
        val rightZ = sin(yawRad)

        val camDist = if (input.aiming) 3.4f else 6.1f
        val pitchRad = Math.toRadians(cameraPitchDeg.toDouble()).toFloat()
        val horizDist = camDist * cos(pitchRad)
        val crouchDrop = crouchBlend * 0.42f
        val vertOffset = (1.95f - crouchDrop) + camDist * sin(pitchRad)

        val shoulderOffsetX = rightX * (if (input.aiming) 0.95f else 0.72f)
        val shoulderOffsetZ = rightZ * (if (input.aiming) 0.95f else 0.72f)

        camX = playerX - fwdX * horizDist + shoulderOffsetX
        camZ = playerZ - fwdZ * horizDist + shoulderOffsetZ
        val minCamY = TerrainSampler.getGroundHeight(camX, camZ) + 0.55f
        camY = max(minCamY, playerY + vertOffset)

        val lookDist = 28f
        val lookHoriz = lookDist * cos(pitchRad)
        camLookX = playerX + fwdX * lookHoriz + shoulderOffsetX * 0.45f
        camLookY = playerY + (1.55f - crouchDrop) - sin(pitchRad) * lookDist
        camLookZ = playerZ + fwdZ * lookHoriz + shoulderOffsetZ * 0.45f

        if (cameraShakeTrauma > 0.005f && !isLobbyPreview) {
            val shake = cameraShakeTrauma * cameraShakeTrauma
            val ox = (sin(worldTimeSec * 47.0f) * 0.55f + cos(worldTimeSec * 71.0f) * 0.45f) * shake * 0.52f
            val oy = (cos(worldTimeSec * 53.0f) * 0.60f + sin(worldTimeSec * 83.0f) * 0.40f) * shake * 0.46f
            val oz = (sin(worldTimeSec * 61.0f) * 0.55f + cos(worldTimeSec * 37.0f) * 0.45f) * shake * 0.52f
            camX += ox; camY = max(minCamY * 0.85f, camY + oy); camZ += oz
            camLookX += ox * 1.4f; camLookY += oy * 1.4f; camLookZ += oz * 1.4f
        }
    }

    private fun firePlayerWeapon() {
        ammo--
        fireCooldown = currentWeapon.fireIntervalSec
        recoilAmount = 1f
        shootStanceTimer = 1.25f
        cameraShakeTrauma = max(cameraShakeTrauma, if (currentWeapon == WeaponType.RAIL_LANCE) 0.22f else 0.11f)
        onPlayerFired?.invoke(currentWeapon)

        val dirX = camLookX - camX
        val dirY = camLookY - camY
        val dirZ = camLookZ - camZ
        val len = sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ).coerceAtLeast(1e-4f)
        val ndx = dirX / len; val ndy = dirY / len; val ndz = dirZ / len

        val yawRad = Math.toRadians(playerYawDeg.toDouble()).toFloat()
        val fwdX = sin(yawRad); val fwdZ = cos(yawRad)
        val rightX = -cos(yawRad); val rightZ = sin(yawRad)
        val muzX = if (hasBarrelTip) barrelTipX else (playerX + fwdX * 0.92f + rightX * 0.28f)
        val muzY = if (hasBarrelTip) barrelTipY else (playerY + (if (input.crouching) 1.02f else 1.46f))
        val muzZ = if (hasBarrelTip) barrelTipZ else (playerZ + fwdZ * 0.92f + rightZ * 0.28f)
        muzzleWorldX = muzX; muzzleWorldY = muzY; muzzleWorldZ = muzZ

        // Converge rounds onto aim-assisted target inside tight crosshair cone for crisp hit registration
        val snapCone = if (input.aiming) 4.4f else 3.4f
        val aimSnap = findBestAimTarget(maxConeDeg = snapCone, maxRange = 90f)
        val targetX = aimSnap?.x ?: (camX + ndx * 65f)
        val targetY = aimSnap?.y ?: (camY + ndy * 65f)
        val targetZ = aimSnap?.z ?: (camZ + ndz * 65f)
        val bdx = targetX - muzX
        val bdy = targetY - muzY
        val bdz = targetZ - muzZ
        val bLen = sqrt(bdx * bdx + bdy * bdy + bdz * bdz).coerceAtLeast(1e-4f)
        val baseDirX = bdx / bLen; val baseDirY = bdy / bLen; val baseDirZ = bdz / bLen

        spawnMuzzleOrJetParticle(muzX, muzY, muzZ, currentWeapon.colorR, currentWeapon.colorG, currentWeapon.colorB)
        spawnMuzzleOrJetParticle(muzX + baseDirX * 0.14f, muzY + baseDirY * 0.14f, muzZ + baseDirZ * 0.14f, 1.0f, 0.88f, 0.42f)
        botAi.emitSound(-1, matchManager.playerTeam, SoundType.GUNSHOT, playerX, playerY, playerZ)

        for (p in 0 until currentWeapon.pellets) {
            val sx = baseDirX + (Random.nextFloat() - 0.5f) * currentWeapon.spreadRad * 2f
            val sy = baseDirY + (Random.nextFloat() - 0.5f) * currentWeapon.spreadRad * 2f
            val sz = baseDirZ + (Random.nextFloat() - 0.5f) * currentWeapon.spreadRad * 2f
            val sLen = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-4f)
            spawnProjectile(
                shooterId = -1,
                shooterTeam = matchManager.playerTeam,
                weaponType = currentWeapon,
                x = muzX, y = muzY, z = muzZ,
                dx = sx / sLen, dy = sy / sLen, dz = sz / sLen,
                speed = currentWeapon.projectileSpeed,
                damage = currentWeapon.damage,
                r = currentWeapon.colorR, g = currentWeapon.colorG, b = currentWeapon.colorB
            )
        }

        if (ammo == 0) {
            reloadTimer = currentWeapon.reloadSec
            onReloadStarted?.invoke(currentWeapon)
        }
    }

    private fun throwGrenadeArc(throwerId: Int, team: TeamSide, ox: Float, oy: Float, oz: Float, tx: Float, ty: Float, tz: Float) {
        val slot = grenades.firstOrNull { !it.active } ?: return
        val dx = tx - ox
        val dz = tz - oz
        val horizDist = sqrt(dx * dx + dz * dz)
        val tFlight = (horizDist / 20f).coerceIn(0.45f, 1.08f)
        slot.active = true
        slot.throwerId = throwerId
        slot.team = team
        slot.x = ox; slot.y = oy; slot.z = oz
        slot.vx = dx / tFlight
        slot.vz = dz / tFlight
        slot.vy = ((ty - oy) + 0.5f * 18f * tFlight * tFlight) / tFlight
        slot.fuseSec = (tFlight + 0.28f).coerceIn(0.95f, 1.45f)
    }

    private fun updateGrenades(dt: Float) {
        val gRad = 0.16f
        for (g in grenades) {
            if (!g.active) continue
            g.fuseSec -= dt
            g.vy -= 18f * dt

            val speed = sqrt(g.vx * g.vx + g.vy * g.vy + g.vz * g.vz)
            val substeps = max(1, ceil((speed * dt / 0.22f).toDouble()).toInt()).coerceIn(1, 8)
            val subDt = dt / substeps
            var proxTriggered = false

            for (s in 1..substeps) {
                g.x += g.vx * subDt
                g.y += g.vy * subDt
                g.z += g.vz * subDt

                // Solid terrain collision with damped roll so grenades stick near targets
                val gh = TerrainSampler.getGroundHeight(g.x, g.z)
                if (g.y < gh + gRad) {
                    g.y = gh + gRad
                    g.vx *= 0.28f
                    g.vz *= 0.28f
                    g.vy = abs(g.vy) * 0.26f
                    if (abs(g.vy) < 0.35f) g.vy = 0f
                }

                // Solid building / wall / cover collider bounce (never tunnels through buildings)
                for (c in colliders) {
                    if (g.y + gRad < c.minY || g.y - gRad > c.maxY) continue
                    val cx = g.x.coerceIn(c.minX, c.maxX)
                    val cz = g.z.coerceIn(c.minZ, c.maxZ)
                    val cy = g.y.coerceIn(c.minY, c.maxY)
                    val dx = g.x - cx
                    val dy = g.y - cy
                    val dz = g.z - cz
                    val distSq = dx * dx + dy * dy + dz * dz
                    if (distSq < gRad * gRad) {
                        if (g.y - c.maxY > -0.22f && g.vy <= 0f) {
                            g.y = c.maxY + gRad
                            g.vy = abs(g.vy) * 0.28f
                            g.vx *= 0.36f
                            g.vz *= 0.36f
                        } else {
                            val dLeft = abs(g.x - c.minX)
                            val dRight = abs(c.maxX - g.x)
                            val dBack = abs(g.z - c.minZ)
                            val dFront = abs(c.maxZ - g.z)
                            val m = min(min(dLeft, dRight), min(dBack, dFront))
                            when (m) {
                                dLeft -> {
                                    g.x = c.minX - gRad
                                    g.vx = -abs(g.vx).coerceAtLeast(1.2f) * 0.42f
                                    g.vz *= 0.65f
                                }
                                dRight -> {
                                    g.x = c.maxX + gRad
                                    g.vx = abs(g.vx).coerceAtLeast(1.2f) * 0.42f
                                    g.vz *= 0.65f
                                }
                                dBack -> {
                                    g.z = c.minZ - gRad
                                    g.vz = -abs(g.vz).coerceAtLeast(1.2f) * 0.42f
                                    g.vx *= 0.65f
                                }
                                else -> {
                                    g.z = c.maxZ + gRad
                                    g.vz = abs(g.vz).coerceAtLeast(1.2f) * 0.42f
                                    g.vx *= 0.65f
                                }
                            }
                        }
                    }
                }

                // Solid vehicle hull bounce
                for (v in vehicles) {
                    if (!v.alive) continue
                    val vx = v.worldX(); val vz = v.worldZ()
                    val vy = TerrainSampler.getGroundHeight(vx, vz)
                    if (g.y + gRad < vy || g.y - gRad > vy + v.bodyHeight) continue
                    val (hw, hl) = v.worldHalfExtents()
                    val minX = vx - hw; val maxX = vx + hw
                    val minZ = vz - hl; val maxZ = vz + hl
                    if (g.x + gRad > minX && g.x - gRad < maxX && g.z + gRad > minZ && g.z - gRad < maxZ) {
                        if (g.y > vy + v.bodyHeight - 0.35f && g.vy <= 0f) {
                            g.y = vy + v.bodyHeight + gRad
                            g.vy = abs(g.vy) * 0.32f
                        } else {
                            val dLeft = abs(g.x - minX); val dRight = abs(maxX - g.x)
                            val dBack = abs(g.z - minZ); val dFront = abs(maxZ - g.z)
                            val m = min(min(dLeft, dRight), min(dBack, dFront))
                            when (m) {
                                dLeft -> { g.x = minX - gRad; g.vx = -abs(g.vx) * 0.42f }
                                dRight -> { g.x = maxX + gRad; g.vx = abs(g.vx) * 0.42f }
                                dBack -> { g.z = minZ - gRad; g.vz = -abs(g.vz) * 0.42f }
                                else -> { g.z = maxZ + gRad; g.vz = abs(g.vz) * 0.42f }
                            }
                        }
                    }
                }

                // Proximity fuse triggers crisp detonation if grenade flies right onto an active opponent
                for (bot in bots) {
                    if (!bot.active || !bot.alive || bot.id == g.throwerId) continue
                    val isHostileToThrower = (g.team == TeamSide.NONE || bot.team != g.team)
                    if (!isHostileToThrower) continue
                    val dx = bot.x - g.x
                    val dy = (bot.y + 1.0f) - g.y
                    val dz = bot.z - g.z
                    if (dx * dx + dy * dy + dz * dz < 2.25f * 2.25f) {
                        proxTriggered = true
                        break
                    }
                }
                if (proxTriggered) break
            }

            if (g.fuseSec <= 0f || proxTriggered) {
                g.active = false
                detonateGrenade(g)
            }
        }
    }

    private fun detonateGrenade(g: GrenadeProjectile) {
        applyExplosionImpact(
            ex = g.x,
            ey = g.y,
            ez = g.z,
            radius = 12.5f,
            maxDamage = 165f,
            knockPower = 22f,
            attackerId = g.throwerId,
            attackerTeam = g.team,
            isHeavyMachine = false,
            damageFriendlyPlayer = false
        )
    }

    private fun updatePickups(dt: Float) {
        val activeSec = matchManager.sector
        for (sp in supplyPickups) {
            if (!sp.available) {
                sp.respawnTimer -= dt
                if (sp.respawnTimer <= 0f) {
                    val (rx, rz) = pickRandomWalkablePickupPos(sp.sector, colliders)
                    sp.x = rx
                    sp.z = rz
                    sp.type = PickupType.entries[Random.nextInt(PickupType.entries.size)]
                    sp.available = true
                }
                continue
            }
            if (!matchManager.playerAlive || sp.sector != activeSec) continue
            val dx = playerX - sp.x
            val dz = playerZ - sp.z
            if (dx * dx + dz * dz < 5.0f) {
                val canConsume = when (sp.type) {
                    PickupType.HEALTH -> health < maxHealth || shield < maxShield
                    PickupType.GRENADE -> playerGrenades < 4
                    PickupType.AMMO -> ammo < currentWeapon.magSize || reloadTimer > 0f
                }
                if (canConsume) {
                    when (sp.type) {
                        PickupType.HEALTH -> {
                            health = min(maxHealth, health + 45f)
                            shield = min(maxShield, shield + 50f)
                            interactionNotice = "+45 HEALTH · +50 SHIELD"
                            spawnImpactSparks(sp.x, TerrainSampler.getGroundHeight(sp.x, sp.z) + 0.8f, sp.z, 0.2f, 1.0f, 0.6f, 10)
                        }
                        PickupType.GRENADE -> {
                            playerGrenades = min(4, playerGrenades + 2)
                            interactionNotice = "+2 PLASMA GRENADES"
                            spawnImpactSparks(sp.x, TerrainSampler.getGroundHeight(sp.x, sp.z) + 0.8f, sp.z, 1.0f, 0.65f, 0.16f, 10)
                        }
                        PickupType.AMMO -> {
                            ammo = currentWeapon.magSize
                            reloadTimer = 0f
                            interactionNotice = "AMMO CELL REFILLED"
                            spawnImpactSparks(sp.x, TerrainSampler.getGroundHeight(sp.x, sp.z) + 0.8f, sp.z, 0.18f, 0.94f, 1.0f, 10)
                        }
                    }
                    interactionNoticeTimer = 2.0f
                    sp.available = false
                    sp.respawnTimer = 16f
                }
            }
        }
    }

    private fun updateInteractiveWorld(dt: Float) {
        if (interactionNoticeTimer > 0f) {
            interactionNoticeTimer -= dt
            if (interactionNoticeTimer <= 0f) interactionNotice = ""
        }
        if (portalCooldown > 0f) portalCooldown -= dt
        if (boostCooldown > 0f) boostCooldown -= dt

        val activeSec = matchManager.sector

        // 1. Automatic sliding blast doors: slide open smoothly when player or any active bot approaches within 6.8m
        for (door in interactiveDoors) {
            if (door.sector != activeSec) continue
            var nearby = false
            if (matchManager.playerAlive) {
                val dx = playerX - door.x
                val dz = playerZ - door.z
                if (dx * dx + dz * dz < 6.8f * 6.8f) nearby = true
            }
            if (!nearby) {
                for (b in bots) {
                    if (!b.active || !b.alive) continue
                    val dx = b.x - door.x
                    val dz = b.z - door.z
                    if (dx * dx + dz * dz < 6.8f * 6.8f) {
                        nearby = true
                        break
                    }
                }
            }
            val targetOpen = if (nearby) 1f else 0f
            door.openFrac = lerp(door.openFrac, targetOpen, min(1f, dt * 6.5f))
        }

        if (!matchManager.playerAlive || matchManager.phase != MatchPhase.ACTIVE_MATCH) return

        // 2. Working Apex Mega Lab Teleporter Portals
        if (portalCooldown <= 0f) {
            for (link in portalLinks) {
                if (link.sector != activeSec) continue
                val dx = playerX - link.x
                val dz = playerZ - link.z
                if (dx * dx + dz * dz < 2.25f * 2.25f) {
                    val destY = TerrainSampler.getSupportSurfaceHeight(link.destX, playerY + 4f, link.destZ, colliders)
                    spawnImpactSparks(playerX, playerY + 1.0f, playerZ, 0.14f, 0.92f, 1.0f, 14)
                    playerX = link.destX
                    playerZ = link.destZ
                    playerY = destY
                    playerVy = 0f
                    spawnImpactSparks(playerX, playerY + 1.0f, playerZ, 0.14f, 0.92f, 1.0f, 14)
                    portalCooldown = 3.2f
                    interactionNotice = "TELEPORTED · ${link.label}"
                    interactionNoticeTimer = 2.0f
                    onWeaponSwitched?.invoke()
                    break
                }
            }
        }

        // 3. Working Glowing Emerald Jump/Boost Pads across all 4 arenas
        if (boostCooldown <= 0f) {
            for (pad in boostPads) {
                if (pad.sector != activeSec) continue
                val dx = playerX - pad.x
                val dz = playerZ - pad.z
                if (dx * dx + dz * dz < 2.4f * 2.4f && playerY <= TerrainSampler.getGroundHeight(pad.x, pad.z) + 1.6f) {
                    val yr = Math.toRadians(playerYawDeg.toDouble()).toFloat()
                    playerVy = pad.boostY
                    playerVx += sin(yr) * pad.boostFwd
                    playerVz += cos(yr) * pad.boostFwd
                    isGrounded = false
                    jetpackBurstTimer = 0.28f
                    spawnImpactSparks(pad.x, playerY + 0.35f, pad.z, 0.18f, 1.0f, 0.56f, 14)
                    boostCooldown = 1.6f
                    interactionNotice = "GRAV-BOOST ACTIVATED"
                    interactionNoticeTimer = 1.4f
                    onPlayerLanded?.invoke()
                    break
                }
            }
        }
    }

    private data class AimAssistLockTarget(
        val x: Float,
        val y: Float,
        val z: Float,
        val angleDeg: Float,
        val dist: Float,
        val botId: Int = -99,
        val droneIdx: Int = -99
    )

    private fun findBestAimTarget(maxConeDeg: Float, maxRange: Float): AimAssistLockTarget? {
        val dirX = camLookX - camX
        val dirY = camLookY - camY
        val dirZ = camLookZ - camZ
        val cLen = sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ).coerceAtLeast(1e-4f)
        val ndx = dirX / cLen; val ndy = dirY / cLen; val ndz = dirZ / cLen

        var bestScore = Float.MAX_VALUE
        var best: AimAssistLockTarget? = null

        for (bot in bots) {
            if (!bot.active || !bot.alive) continue
            val isOpponent = (matchManager.playerTeam == TeamSide.NONE) || (bot.team != matchManager.playerTeam)
            if (!isOpponent) continue
            val isMech = (bot.id % 5 == 4 || bot.id % 3 == 2)
            val isDroneBot = (bot.id % 5 != 4 && bot.id % 3 == 1)
            val tx = bot.x
            val ty = bot.y + when {
                isMech -> 1.65f
                isDroneBot -> 1.55f
                else -> 1.22f
            }
            val tz = bot.z
            val vx = tx - camX; val vy = ty - camY; val vz = tz - camZ
            val dist = sqrt(vx * vx + vy * vy + vz * vz)
            if (dist < 1.5f || dist > maxRange) continue
            val dot = ((vx * ndx + vy * ndy + vz * ndz) / dist).coerceIn(-1f, 1f)
            val angleDeg = acos(dot) * 180f / PI.toFloat()
            if (angleDeg > maxConeDeg) continue
            if (!hasLineOfSight(camX, camY, camZ, tx, ty, tz, colliders)) continue
            val score = angleDeg + dist * 0.03f
            if (score < bestScore) {
                bestScore = score
                best = AimAssistLockTarget(tx, ty, tz, angleDeg, dist, botId = bot.id)
            }
        }

        for (i in drones.indices) {
            val d = drones[i]
            if (!d.alive || !d.isHostile) continue
            val tx = d.centerX + cos(d.angle) * d.radius
            val tz = d.centerZ + sin(d.angle) * d.radius
            val ty = d.altitude + sin(worldTimeSec * 2.4f + d.angle) * 0.9f + 0.75f
            val vx = tx - camX; val vy = ty - camY; val vz = tz - camZ
            val dist = sqrt(vx * vx + vy * vy + vz * vz)
            if (dist < 2.0f || dist > maxRange) continue
            val dot = ((vx * ndx + vy * ndy + vz * ndz) / dist).coerceIn(-1f, 1f)
            val angleDeg = acos(dot) * 180f / PI.toFloat()
            if (angleDeg > maxConeDeg) continue
            if (!hasLineOfSight(camX, camY, camZ, tx, ty, tz, colliders)) continue
            val score = angleDeg + dist * 0.035f
            if (score < bestScore) {
                bestScore = score
                best = AimAssistLockTarget(tx, ty, tz, angleDeg, dist, droneIdx = i)
            }
        }
        return best
    }

    private fun updateProjectiles(dt: Float) {
        for (p in projectiles) {
            if (!p.active) continue
            p.life -= dt
            if (p.life <= 0f) {
                p.active = false
                continue
            }

            // Substep fast bolts (e.g. Rail Lance 195 m/s) so rounds never tunnel through walls, drones, or mechs
            val speed = sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz)
            val steps = if (speed <= 0.1f) 1 else ceil((speed * dt / 0.85f).toDouble()).toInt().coerceIn(1, 5)
            val subDt = dt / steps

            for (stepIdx in 1..steps) {
                if (!p.active) break
                p.x += p.vx * subDt
                p.y += p.vy * subDt
                p.z += p.vz * subDt

                if (p.y <= TerrainSampler.getGroundHeight(p.x, p.z)) {
                    spawnImpactSparks(p.x, p.y + 0.08f, p.z, 1.0f, 0.76f, 0.28f, 6)
                    spawnImpactDustPuff(p.x, p.y + 0.12f, p.z)
                    triggerSurfaceImpactAudio(p.x, p.z)
                    p.active = false
                    break
                }

                var hitWall = false
                for (c in colliders) {
                    if (p.x >= c.minX && p.x <= c.maxX && p.z >= c.minZ && p.z <= c.maxZ && p.y >= c.minY && p.y <= c.maxY) {
                        hitWall = true
                        break
                    }
                }
                if (hitWall) {
                    spawnImpactSparks(p.x, p.y, p.z, 1.0f, 0.78f, 0.32f, 7)
                    spawnImpactDustPuff(p.x, p.y, p.z)
                    triggerSurfaceImpactAudio(p.x, p.z)
                    p.active = false
                    break
                }

                // Check hit against live road vehicles & parked tanks
                var hitMachine = false
                for (v in vehicles) {
                    if (!v.alive) continue
                    val vx = if (v.isStatic) v.fixedCoord else if (v.laneAxisX) v.pos else v.fixedCoord
                    val vz = if (v.isStatic) v.pos else if (v.laneAxisX) v.fixedCoord else v.pos
                    val vy = TerrainSampler.getGroundHeight(vx, vz)
                    val hw: Float
                    val hl: Float
                    if (v.isStatic) {
                        val rad = Math.toRadians(v.staticRotY.toDouble())
                        val c = abs(cos(rad)).toFloat()
                        val s = abs(sin(rad)).toFloat()
                        hw = v.halfWidth * c + v.halfLength * s
                        hl = v.halfWidth * s + v.halfLength * c
                    } else {
                        hw = if (v.laneAxisX) v.halfLength else v.halfWidth
                        hl = if (v.laneAxisX) v.halfWidth else v.halfLength
                    }
                    if (p.x >= vx - hw && p.x <= vx + hw && p.z >= vz - hl && p.z <= vz + hl && p.y >= vy && p.y <= vy + v.bodyHeight) {
                        v.hp -= p.damage
                        if (p.shooterId == -1) {
                            hitMarkerTimer = 0.14f
                            onEnemyHit?.invoke(true)
                        }
                        spawnImpactSparks(p.x, p.y, p.z, 1.0f, 0.72f, 0.22f, 9)
                        spawnExplosionFireball(p.x, p.y, p.z, count = 1, scale = 0.24f)
                        if (v.hp <= 0f) {
                            v.alive = false
                            v.respawnTimer = 26f
                            triggerMachineExplosion(vx, vy + 1.1f, vz, p.shooterId, p.shooterTeam, 8.5f)
                        }
                        hitMachine = true
                        break
                    }
                }
                if (hitMachine) {
                    p.active = false
                    break
                }

                // Check hit against flying patrol drones (destructible mid-air!)
                for (d in drones) {
                    if (!d.alive || !d.isHostile || p.shooterId == -50 || p.shooterTeam == TeamSide.RED) continue
                    val dxPos = d.centerX + cos(d.angle) * d.radius
                    val dzPos = d.centerZ + sin(d.angle) * d.radius
                    val dyPos = d.altitude + sin(worldTimeSec * 2.4f + d.angle) * 0.9f + 0.75f
                    val dx = p.x - dxPos; val dy = p.y - dyPos; val dz = p.z - dzPos
                    if (dx * dx + dy * dy + dz * dz < 3.4f) {
                        d.hp -= p.damage
                        d.hitFlash = 0.22f
                        if (p.shooterId == -1) {
                            hitMarkerTimer = 0.16f
                            onEnemyHit?.invoke(true)
                        }
                        spawnImpactSparks(p.x, p.y, p.z, 1.0f, 0.75f, 0.25f, 9)
                        spawnExplosionFireball(p.x, p.y, p.z, count = 1, scale = 0.24f)
                        if (d.hp <= 0f) {
                            d.alive = false
                            d.respawnTimer = 22f
                            triggerMachineExplosion(dxPos, dyPos, dzPos, p.shooterId, p.shooterTeam, 6.5f)
                            onMechDestroyed?.invoke(distToPlayer(dxPos, dzPos))
                            if (p.shooterId == -1) {
                                matchManager.playerEliminations++
                            }
                        }
                        hitMachine = true
                        break
                    }
                }
                if (hitMachine) {
                    p.active = false
                    break
                }

                // Check hit against patrolling helicopters / gunships
                for (h in helicopters) {
                    if (!h.alive) continue
                    val hx = h.centerX + cos(h.angle) * h.radius
                    val hz = h.centerZ + sin(h.angle) * h.radius
                    val hy = h.altitude + sin(worldTimeSec * 1.5f + h.angle) * 1.4f
                    val dx = p.x - hx; val dy = p.y - hy; val dz = p.z - hz
                    if (dx * dx + dy * dy + dz * dz < 22f) {
                        h.hp -= p.damage
                        if (p.shooterId == -1) {
                            hitMarkerTimer = 0.16f
                            onEnemyHit?.invoke(true)
                        }
                        spawnImpactSparks(p.x, p.y, p.z, 1.0f, 0.75f, 0.25f, 9)
                        if (h.hp <= 0f) {
                            h.alive = false
                            h.respawnTimer = 32f
                            triggerMachineExplosion(hx, hy, hz, p.shooterId, p.shooterTeam, 10f)
                        }
                        hitMachine = true
                        break
                    }
                }
                if (hitMachine) {
                    p.active = false
                    break
                }

                // Check hit against combat mechs & droids
                var consumed = false
                for (bot in bots) {
                    if (!bot.active || !bot.alive || bot.id == p.shooterId) continue
                    if (p.shooterTeam != TeamSide.NONE && bot.team == p.shooterTeam) continue
                    val isMech = (bot.id % 5 == 4 || bot.id % 3 == 2)
                    val hitRadSq = if (isMech) 1.55f else 1.15f
                    val hitH = if (isMech) 3.15f else 2.35f
                    val dx = p.x - bot.x
                    val dz = p.z - bot.z
                    if (dx * dx + dz * dz < hitRadSq && p.y >= bot.y && p.y <= bot.y + hitH) {
                        val shooterCoords = getCombatantPos(p.shooterId)
                        botAi.notifyBotDamaged(
                            bot = bot,
                            attackerId = p.shooterId,
                            attackerTeam = p.shooterTeam,
                            attackerX = shooterCoords.first,
                            attackerY = shooterCoords.second,
                            attackerZ = shooterCoords.third,
                            damage = p.damage,
                            colliders = colliders
                        )
                        if (p.shooterId == -1) {
                            hitMarkerTimer = 0.16f
                            onEnemyHit?.invoke(true)
                        }
                        spawnImpactSparks(p.x, p.y, p.z, p.r, p.g, p.b, 8)
                        p.active = false
                        consumed = true
                        if (bot.health <= 0f) {
                            matchManager.recordElimination(bot, p.shooterId, p.shooterTeam, victimWasPlayer = false)
                            spawnExplosionFireball(bot.x, bot.y + 1.15f, bot.z, count = 6, scale = 0.85f)
                            spawnImpactSparks(bot.x, bot.y + 1.2f, bot.z, 1.0f, 0.58f, 0.16f, 14)
                            onMechDestroyed?.invoke(distToPlayer(bot.x, bot.z))
                        }
                        break
                    }
                }
                if (consumed) break

                // Check hit against player
                if (p.shooterId != -1 && matchManager.playerAlive &&
                    (p.shooterTeam == TeamSide.NONE || p.shooterTeam != matchManager.playerTeam)
                ) {
                    val dx = p.x - playerX
                    val dz = p.z - playerZ
                    val maxH = if (input.crouching) 1.35f else 1.95f
                    if (dx * dx + dz * dz < 0.75f && p.y >= playerY && p.y <= playerY + maxH) {
                        applyPlayerDamage(p.damage)
                        spawnImpactSparks(p.x, p.y, p.z, 1f, 0.25f, 0.25f, 5)
                        p.active = false
                        break
                    }
                }
            }
        }
    }

    private fun getCombatantPos(id: Int): Triple<Float, Float, Float> {
        if (id == -1) return Triple(playerX, playerY, playerZ)
        val b = bots.getOrNull(id)
        return if (b != null) Triple(b.x, b.y, b.z) else Triple(playerX, playerY, playerZ)
    }

    private fun applyPlayerDamage(dmg: Float) {
        if (matchManager.mode == GameMode.TRAINING) return
        shieldDelay = 3.2f
        damageFlashTimer = 0.25f
        cameraShakeTrauma = max(cameraShakeTrauma, 0.34f)
        onPlayerDamaged?.invoke()
        var remaining = dmg
        if (shield > 0f) {
            val absorbed = min(shield, remaining)
            shield -= absorbed
            remaining -= absorbed
        }
        if (remaining > 0f) {
            health = (health - remaining).coerceAtLeast(0f)
            if (health <= 0f && matchManager.playerAlive) {
                matchManager.recordElimination(null, -2, TeamSide.RED, victimWasPlayer = true)
            }
        }
    }

    private fun vehicleHitsObstacleOrTraffic(v: RoadVehicle, candPos: Float): Boolean {
        val vx = if (v.laneAxisX) candPos else v.fixedCoord
        val vz = if (v.laneAxisX) v.fixedCoord else candPos
        val gy = TerrainSampler.getGroundHeight(vx, vz)
        val (hw, hl) = v.worldHalfExtents()
        val pad = 0.35f
        val minX = vx - hw - pad; val maxX = vx + hw + pad
        val minZ = vz - hl - pad; val maxZ = vz + hl + pad

        for (c in colliders) {
            if (c.maxY <= gy + 0.45f || c.minY > gy + v.bodyHeight) continue
            if (maxX > c.minX && minX < c.maxX && maxZ > c.minZ && minZ < c.maxZ) {
                return true
            }
        }
        for (other in vehicles) {
            if (other === v || !other.alive) continue
            val ox = other.worldX(); val oz = other.worldZ()
            val (ohw, ohl) = other.worldHalfExtents()
            if (maxX + 0.85f > ox - ohw && minX - 0.85f < ox + ohw &&
                maxZ + 0.85f > oz - ohl && minZ - 0.85f < oz + ohl
            ) {
                return true
            }
        }
        return false
    }

    private fun updateLivingWorld(dt: Float) {
        vehicleNoiseTimer -= dt
        val emitVeh = vehicleNoiseTimer <= 0f
        if (emitVeh) vehicleNoiseTimer = 1.4f

        for (v in vehicles) {
            if (!v.alive) {
                v.respawnTimer -= dt
                if (v.respawnTimer <= 0f) {
                    v.alive = true
                    v.hp = v.maxHp
                    v.joltX = 0f; v.joltZ = 0f; v.joltTimer = 0f
                }
                continue
            }
            if (v.joltTimer > 0f) {
                v.joltTimer = (v.joltTimer - dt).coerceAtLeast(0f)
                val decay = (1f - min(1f, dt * 10f))
                v.joltX *= decay
                v.joltZ *= decay
            } else {
                v.joltX = 0f; v.joltZ = 0f
            }

            if (!v.isStatic) {
                var candPos = v.pos + v.speed * v.dir * dt
                if (v.fixedCoord == 113f || v.fixedCoord == 117f) {
                    if (candPos > 205f) candPos = 58f
                    if (candPos < 58f) candPos = 205f
                } else {
                    if (candPos > 62f) candPos = -132f
                    if (candPos < -132f) candPos = 62f
                }

                if (!vehicleHitsObstacleOrTraffic(v, candPos)) {
                    v.pos = candPos
                } else {
                    // Check if strictly blocked by a solid wall/building -> reverse cleanly away from wall
                    val vxTest = if (v.laneAxisX) candPos else v.fixedCoord
                    val vzTest = if (v.laneAxisX) v.fixedCoord else candPos
                    val gyTest = TerrainSampler.getGroundHeight(vxTest, vzTest)
                    val (hw, hl) = v.worldHalfExtents()
                    var blockedByWall = false
                    for (c in colliders) {
                        if (c.maxY <= gyTest + 0.45f || c.minY > gyTest + v.bodyHeight) continue
                        if (vxTest + hw + 0.35f > c.minX && vxTest - hw - 0.35f < c.maxX &&
                            vzTest + hl + 0.35f > c.minZ && vzTest - hl - 0.35f < c.maxZ
                        ) {
                            blockedByWall = true
                            break
                        }
                    }
                    if (blockedByWall) {
                        v.dir = -v.dir
                        val revPos = v.pos + v.speed * v.dir * dt
                        if (!vehicleHitsObstacleOrTraffic(v, revPos)) {
                            v.pos = revPos
                        }
                    }
                }
            }

            val vx = v.worldX()
            val vz = v.worldZ()
            val gy = TerrainSampler.getGroundHeight(vx, vz)
            val (hw, hl) = v.worldHalfExtents()

            // Solid hull contact displacement on player & bots so moving vehicles never pass through combatants
            val activeBounds = WorldConstants.boundsFor(matchManager.sector)
            if (!isLobbyPreview && matchManager.playerAlive &&
                playerY + 1.85f >= gy - 0.5f && playerY <= gy + v.bodyHeight - 0.25f
            ) {
                val pPush = pushOutOfBox(playerX, playerZ, 0.72f, vx - hw, vx + hw, vz - hl, vz + hl)
                if (pPush.first != playerX || pPush.second != playerZ) {
                    val resolved = resolveCylinderCollision(playerX, playerZ, pPush.first, playerY, pPush.second, 0.68f)
                    playerX = activeBounds.clampX(resolved.first, 3.2f)
                    playerZ = activeBounds.clampZ(resolved.second, 3.2f)
                }
            }
            if (!isLobbyPreview) {
                for (b in bots) {
                    if (!b.active || !b.alive) continue
                    val bRad = if (b.id % 5 == 4) 0.85f else 0.62f
                    if (b.y + 1.85f < gy - 0.5f || b.y > gy + v.bodyHeight - 0.25f) continue
                    val bPush = pushOutOfBox(b.x, b.z, bRad, vx - hw, vx + hw, vz - hl, vz + hl)
                    if (bPush.first != b.x || bPush.second != b.z) {
                        b.x = activeBounds.clampX(bPush.first, 3.0f)
                        b.z = activeBounds.clampZ(bPush.second, 3.0f)
                    }
                }
            }

            if (emitVeh && !isLobbyPreview && !v.isStatic) {
                if ((vx - playerX) * (vx - playerX) + (vz - playerZ) * (vz - playerZ) < 60f * 60f) {
                    botAi.emitSound(-90, TeamSide.NONE, SoundType.VEHICLE, vx, 0f, vz)
                }
            }
        }
        if (surfaceImpactAudioCooldown > 0f) {
            surfaceImpactAudioCooldown = (surfaceImpactAudioCooldown - dt).coerceAtLeast(0f)
        }
        val activeCombatDrones = !isLobbyPreview && matchManager.phase == MatchPhase.ACTIVE_MATCH
        for (d in drones) {
            if (!d.alive) {
                d.respawnTimer -= dt
                if (d.respawnTimer <= 0f) {
                    d.alive = true
                    d.hp = d.maxHp
                }
            } else {
                d.angle += d.speed * dt
                if (d.hitFlash > 0f) d.hitFlash = (d.hitFlash - dt).coerceAtLeast(0f)
                d.targetYawDeg = Math.toDegrees((-d.angle).toDouble()).toFloat()

                // Hostile sky drones fire heavy, slow-cadence high-impact plasma cannon bolts!
                if (activeCombatDrones && d.isHostile) {
                    d.fireTimer -= dt
                    if (d.fireTimer <= 0f) {
                        d.fireTimer = (3.45f - settings.difficulty.accuracy * 0.85f).coerceIn(2.60f, 3.55f)
                        val dxPos = d.centerX + cos(d.angle) * d.radius
                        val dzPos = d.centerZ + sin(d.angle) * d.radius
                        val dyPos = d.altitude + sin(worldTimeSec * 2.4f + d.angle) * 0.9f + 0.5f

                        var tx = 0f; var ty = 0f; var tz = 0f
                        var bestDistSq = 78f * 78f
                        var foundTarget = false
                        if (matchManager.playerAlive && matchManager.playerTeam != TeamSide.RED) {
                            val px = playerX - dxPos; val py = (playerY + 1.25f) - dyPos; val pz = playerZ - dzPos
                            val dSq = px * px + py * py + pz * pz
                            if (dSq < bestDistSq && hasLineOfSight(dxPos, dyPos, dzPos, playerX, playerY + 1.25f, playerZ, colliders)) {
                                bestDistSq = dSq
                                tx = playerX; ty = playerY + 1.25f; tz = playerZ
                                foundTarget = true
                            }
                        }
                        for (bot in bots) {
                            if (!bot.active || !bot.alive || bot.team == TeamSide.RED) continue
                            val bx = bot.x - dxPos; val by = (bot.y + 1.3f) - dyPos; val bz = bot.z - dzPos
                            val dSq = bx * bx + by * by + bz * bz
                            if (dSq < bestDistSq && hasLineOfSight(dxPos, dyPos, dzPos, bot.x, bot.y + 1.3f, bot.z, colliders)) {
                                bestDistSq = dSq
                                tx = bot.x; ty = bot.y + 1.3f; tz = bot.z
                                foundTarget = true
                            }
                        }
                        if (foundTarget) {
                            val bdx = tx - dxPos; val bdy = ty - dyPos; val bdz = tz - dzPos
                            val bLen = sqrt(bdx * bdx + bdy * bdy + bdz * bdz).coerceAtLeast(1e-4f)
                            d.targetYawDeg = atan2(bdx, bdz) * 180f / PI.toFloat()
                            val dmg = 28f + settings.difficulty.accuracy * 8f
                            spawnProjectile(
                                shooterId = -50,
                                shooterTeam = TeamSide.RED,
                                weaponType = WeaponType.RAIL_LANCE,
                                x = dxPos, y = dyPos - 0.25f, z = dzPos,
                                dx = bdx / bLen, dy = bdy / bLen, dz = bdz / bLen,
                                speed = 74f,
                                damage = dmg,
                                r = 1.0f, g = 0.16f, b = 0.22f
                            )
                            spawnMuzzleOrJetParticle(dxPos, dyPos - 0.25f, dzPos, 1.0f, 0.30f, 0.16f)
                            onBotFired?.invoke(distToPlayer(dxPos, dzPos))
                        }
                    }
                }
            }
        }
        for (h in helicopters) {
            if (!h.alive) {
                h.respawnTimer -= dt
                if (h.respawnTimer <= 0f) {
                    h.alive = true
                    h.hp = h.maxHp
                }
            } else {
                h.angle += h.speed * dt
            }
        }
        for (b in birds) {
            b.angle += b.speed * dt
            b.flapPhase += dt * 7.5f
        }

        // Spatial mech footsteps & hydraulic servo audio during combat
        if (!isLobbyPreview && matchManager.phase == MatchPhase.ACTIVE_MATCH) {
            mechStepAudioCooldown -= dt
            mechServoAudioCooldown -= dt
            var nearestMoveDistSq = Float.MAX_VALUE
            var nearestHeavy = false
            var nearestServoDistSq = Float.MAX_VALUE
            for (bot in bots) {
                if (!bot.active || !bot.alive) continue
                val dx = bot.x - playerX
                val dz = bot.z - playerZ
                val dSq = dx * dx + dz * dz
                if (bot.isMoving && dSq < nearestMoveDistSq) {
                    nearestMoveDistSq = dSq
                    nearestHeavy = (bot.id % 5 == 4 || bot.id % 3 == 2)
                }
                if ((bot.hasVisualTarget || bot.underAttackTimer > 0f) && dSq < nearestServoDistSq) {
                    nearestServoDistSq = dSq
                }
            }
            if (mechStepAudioCooldown <= 0f && nearestMoveDistSq < 42f * 42f) {
                onMechStep?.invoke(sqrt(nearestMoveDistSq), nearestHeavy)
                mechStepAudioCooldown = if (nearestHeavy) 0.50f else 0.36f
            }
            if (mechServoAudioCooldown <= 0f && nearestServoDistSq < 32f * 32f) {
                onMechServo?.invoke(sqrt(nearestServoDistSq))
                mechServoAudioCooldown = 1.65f + Random.nextFloat() * 1.25f
            }
        }
    }

    private fun updateParticles(dt: Float) {
        if (explosionFlashAlpha > 0f) {
            explosionFlashAlpha = (explosionFlashAlpha - dt * 3.2f).coerceAtLeast(0f)
        }
        if (cameraShakeTrauma > 0f) {
            cameraShakeTrauma = (cameraShakeTrauma - dt * 1.45f).coerceAtLeast(0f)
        }
        for (fx in particles) {
            if (!fx.active) continue
            fx.life -= dt
            if (fx.life <= 0f) {
                fx.active = false
                continue
            }
            if (fx.fxKind == 0) {
                fx.vy -= 18f * dt
            }
            fx.x += fx.vx * dt
            fx.y += fx.vy * dt
            fx.z += fx.vz * dt
            if (fx.fxKind == 0) {
                val gh = TerrainSampler.getGroundHeight(fx.x, fx.z)
                if (fx.y < gh + 0.05f) {
                    fx.y = gh + 0.05f
                    fx.vy = abs(fx.vy) * 0.42f
                    fx.vx *= 0.65f
                    fx.vz *= 0.65f
                }
            }
        }
        for (sr in shockwaveRings) {
            if (!sr.active) continue
            sr.life -= dt
            if (sr.life <= 0f) {
                sr.active = false
            } else {
                val progress = 1f - (sr.life / sr.maxLife).coerceIn(0f, 1f)
                sr.radius = 0.6f + (sr.maxRadius - 0.6f) * (1f - (1f - progress) * (1f - progress))
            }
        }
        for (dc in debrisChunks) {
            if (!dc.active) continue
            dc.life -= dt
            if (dc.life <= 0f) {
                dc.active = false
                continue
            }
            dc.vy -= 22f * dt
            dc.x += dc.vx * dt
            dc.y += dc.vy * dt
            dc.z += dc.vz * dt
            dc.yawDeg = (dc.yawDeg + dc.spinYaw * dt) % 360f
            dc.pitchDeg = (dc.pitchDeg + dc.spinPitch * dt) % 360f
            val gh = TerrainSampler.getGroundHeight(dc.x, dc.z)
            if (dc.y < gh + dc.size * 0.4f) {
                dc.y = gh + dc.size * 0.4f
                dc.vy = abs(dc.vy) * 0.36f
                dc.vx *= 0.62f
                dc.vz *= 0.62f
            }
            for (c in colliders) {
                if (dc.y < c.minY || dc.y > c.maxY) continue
                if (dc.x > c.minX && dc.x < c.maxX && dc.z > c.minZ && dc.z < c.maxZ) {
                    dc.vx = -dc.vx * 0.5f
                    dc.vz = -dc.vz * 0.5f
                    break
                }
            }
        }
    }

    private fun spawnProjectile(
        shooterId: Int,
        shooterTeam: TeamSide,
        weaponType: WeaponType,
        x: Float, y: Float, z: Float,
        dx: Float, dy: Float, dz: Float,
        speed: Float, damage: Float,
        r: Float, g: Float, b: Float
    ) {
        for (p in projectiles) {
            if (!p.active) {
                p.active = true
                p.shooterId = shooterId
                p.shooterTeam = shooterTeam
                p.weaponType = weaponType
                p.x = x; p.y = y; p.z = z
                p.vx = dx * speed; p.vy = dy * speed; p.vz = dz * speed
                p.yawDeg = atan2(dx, dz) * 180f / PI.toFloat()
                p.pitchDeg = -atan2(dy, sqrt(dx * dx + dz * dz)) * 180f / PI.toFloat()
                p.damage = damage
                p.life = 1.6f
                p.r = r; p.g = g; p.b = b
                return
            }
        }
    }

    private fun triggerExplosionFlash(x: Float, y: Float, z: Float) {
        explosionFlashAlpha = 1.0f
        explosionFlashX = x
        explosionFlashY = y
        explosionFlashZ = z
    }

    private fun spawnThermalFlashCore(x: Float, y: Float, z: Float, scale: Float) {
        var spawned = 0
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = false
                fx.fxKind = 5
                fx.x = x; fx.y = y; fx.z = z
                fx.vx = 0f; fx.vy = 0.6f; fx.vz = 0f
                fx.size = 1.25f * scale
                fx.maxLife = 0.11f
                fx.life = 0.11f
                fx.r = 1.0f; fx.g = 0.94f; fx.b = 0.80f
                spawned++
                if (spawned >= 2) return
            }
        }
    }

    private fun spawnShockwaveRing(x: Float, y: Float, z: Float, maxRadius: Float) {
        var target = shockwaveRings.firstOrNull { !it.active }
        if (target == null) {
            target = shockwaveRings.minByOrNull { it.life }
        }
        target?.apply {
            active = true
            this.x = x
            this.y = y
            this.z = z
            this.radius = 0.7f
            this.maxRadius = maxRadius
            this.maxLife = 0.34f
            this.life = 0.34f
        }
    }

    private fun spawnDebrisChunks(x: Float, y: Float, z: Float, count: Int, scale: Float) {
        var spawned = 0
        for (dc in debrisChunks) {
            if (!dc.active) {
                dc.active = true
                val ang = Random.nextFloat() * 2f * PI.toFloat()
                val spd = (4.5f + Random.nextFloat() * 9.5f) * scale
                dc.x = x + (Random.nextFloat() - 0.5f) * 0.6f
                dc.y = y + 0.25f + Random.nextFloat() * 0.45f
                dc.z = z + (Random.nextFloat() - 0.5f) * 0.6f
                dc.vx = cos(ang) * spd
                dc.vy = (5.5f + Random.nextFloat() * 8.0f) * scale
                dc.vz = sin(ang) * spd
                dc.yawDeg = Random.nextFloat() * 360f
                dc.pitchDeg = Random.nextFloat() * 360f
                dc.spinYaw = (Random.nextFloat() - 0.5f) * 720f
                dc.spinPitch = (Random.nextFloat() - 0.5f) * 720f
                dc.size = (0.14f + Random.nextFloat() * 0.14f) * scale.coerceAtMost(1.4f)
                dc.maxLife = 1.4f + Random.nextFloat() * 0.6f
                dc.life = dc.maxLife
                spawned++
                if (spawned >= count) return
            }
        }
    }

    private fun spawnExplosionFireball(x: Float, y: Float, z: Float, count: Int, scale: Float) {
        var spawned = 0
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = false
                // Alternate bright fiery vermilion flames (1) and deep crimson thermal plumes (6)
                fx.fxKind = if ((spawned and 1) == 0) 1 else 6
                val ang = Random.nextFloat() * 2f * PI.toFloat()
                val spd = (1.1f + Random.nextFloat() * 3.4f) * scale
                fx.x = x + (Random.nextFloat() - 0.5f) * 0.85f * scale
                fx.y = y + Random.nextFloat() * 0.55f * scale
                fx.z = z + (Random.nextFloat() - 0.5f) * 0.85f * scale
                fx.vx = cos(ang) * spd
                fx.vy = (2.1f + Random.nextFloat() * 3.8f) * scale
                fx.vz = sin(ang) * spd
                fx.size = (0.95f + Random.nextFloat() * 1.05f) * scale
                fx.maxLife = 0.44f + Random.nextFloat() * 0.24f
                fx.life = fx.maxLife
                fx.r = 1.0f
                fx.g = if (fx.fxKind == 1) (0.28f + Random.nextFloat() * 0.22f) else (0.12f + Random.nextFloat() * 0.12f)
                fx.b = 0.04f
                spawned++
                if (spawned >= count) return
            }
        }
    }

    private fun spawnSmokeParticle(x: Float, y: Float, z: Float) {
        val density = settings.quality.particleDensity
        if (Random.nextFloat() > density + 0.25f) return
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = true
                fx.fxKind = 2
                fx.x = x; fx.y = y; fx.z = z
                fx.vx = (Random.nextFloat() - 0.5f) * 1.8f
                fx.vy = 2.0f + Random.nextFloat() * 2.1f
                fx.vz = (Random.nextFloat() - 0.5f) * 1.8f
                fx.size = 0.65f + Random.nextFloat() * 0.45f
                fx.maxLife = 0.68f
                fx.life = 0.68f
                fx.r = 0.95f; fx.g = 0.20f; fx.b = 0.05f
                return
            }
        }
    }

    private fun spawnMuzzleOrJetParticle(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float) {
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = false
                fx.fxKind = 0
                fx.x = x; fx.y = y; fx.z = z
                fx.vx = (Random.nextFloat() - 0.5f) * 1.2f
                fx.vy = (Random.nextFloat() - 0.3f) * 1.2f
                fx.vz = (Random.nextFloat() - 0.5f) * 1.2f
                fx.size = 0.28f
                fx.maxLife = 0.14f
                fx.life = 0.14f
                fx.r = r; fx.g = g; fx.b = b
                return
            }
        }
    }

    private fun spawnJetpackCombustionFlame(x: Float, y: Float, z: Float) {
        // Sleek velocity-aligned cyan-white ion thruster sparks (main plume is rendered as twin 3D shock-diamond cones)
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = false
                fx.fxKind = 0 // pointed downward ion spark streak (never spinning red spheres)
                fx.x = x + (Random.nextFloat() - 0.5f) * 0.08f
                fx.y = y - 0.10f
                fx.z = z + (Random.nextFloat() - 0.5f) * 0.08f
                fx.vx = (Random.nextFloat() - 0.5f) * 1.1f
                fx.vy = -8.5f - Random.nextFloat() * 4.5f
                fx.vz = (Random.nextFloat() - 0.5f) * 1.1f
                fx.size = 0.09f + Random.nextFloat() * 0.05f
                fx.maxLife = 0.13f
                fx.life = 0.13f
                fx.r = 0.35f; fx.g = 0.92f; fx.b = 1.0f
                return
            }
        }
    }

    private fun triggerSurfaceImpactAudio(x: Float, z: Float) {
        if (surfaceImpactAudioCooldown > 0f) return
        val dist = distToPlayer(x, z)
        if (dist <= 52f) {
            surfaceImpactAudioCooldown = 0.08f
            onSurfaceImpact?.invoke(dist)
        }
    }

    private fun triggerMachineExplosion(
        ex: Float, ey: Float, ez: Float,
        attackerId: Int, attackerTeam: TeamSide, radius: Float
    ) {
        if (attackerId == -1) {
            matchManager.playerScore += 150
        }
        applyExplosionImpact(
            ex = ex,
            ey = ey,
            ez = ez,
            radius = max(radius, 9.5f),
            maxDamage = 95f,
            knockPower = 19.5f,
            attackerId = attackerId,
            attackerTeam = attackerTeam,
            isHeavyMachine = true,
            damageFriendlyPlayer = true
        )
    }

    private fun applyExplosionImpact(
        ex: Float,
        ey: Float,
        ez: Float,
        radius: Float,
        maxDamage: Float,
        knockPower: Float,
        attackerId: Int,
        attackerTeam: TeamSide,
        isHeavyMachine: Boolean,
        damageFriendlyPlayer: Boolean
    ) {
        val gh = TerrainSampler.getGroundHeight(ex, ez)
        triggerExplosionFlash(ex, ey + 0.95f, ez)
        spawnThermalFlashCore(ex, ey + 0.45f, ez, scale = if (isHeavyMachine) 1.35f else 1.15f)
        spawnShockwaveRing(ex, max(gh + 0.16f, ey + 0.16f), ez, maxRadius = radius * 1.05f)
        spawnExplosionFireball(ex, ey + 0.38f, ez, count = if (isHeavyMachine) 14 else 12, scale = if (isHeavyMachine) 1.45f else 1.25f)
        spawnImpactSparks(ex, ey + 0.35f, ez, 1.0f, 0.36f, 0.10f, if (isHeavyMachine) 24 else 18)
        repeat(if (isHeavyMachine) 8 else 6) {
            spawnSmokeParticle(
                ex + (Random.nextFloat() - 0.5f) * 2.2f,
                ey + 0.55f + Random.nextFloat() * 1.35f,
                ez + (Random.nextFloat() - 0.5f) * 2.2f
            )
        }
        spawnDebrisChunks(ex, ey + 0.3f, ez, count = if (isHeavyMachine) 12 else 9, scale = if (isHeavyMachine) 1.2f else 1.0f)

        val distP = distToPlayer(ex, ez)
        if (distP < 42f) {
            val trauma = ((1f - distP / 42f) * if (isHeavyMachine) 1.0f else 0.92f).coerceIn(0.28f, 1.0f)
            cameraShakeTrauma = max(cameraShakeTrauma, trauma)
        }
        botAi.emitSound(attackerId, attackerTeam, SoundType.EXPLOSION, ex, ey, ez)
        onExplosion?.invoke(distP, isHeavyMachine)

        val coreRadius = 3.2f
        fun blastFalloff(dist: Float, maxR: Float): Float {
            if (dist <= coreRadius) return 1.0f
            val span = (maxR - coreRadius).coerceAtLeast(1f)
            return (1f - (dist - coreRadius) / span).coerceIn(0f, 1f)
        }

        // Shockwave impulse + blast damage on player
        if (matchManager.playerAlive) {
            val dx = playerX - ex
            val dy = (playerY + 0.8f) - ey
            val dz = playerZ - ez
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < radius) {
                val falloff = blastFalloff(d, radius)
                val horizLen = sqrt(dx * dx + dz * dz)
                val nx = if (horizLen > 0.15f) dx / horizLen else 0f
                val nz = if (horizLen > 0.15f) dz / horizLen else 1f
                val hImpulse = knockPower * (0.45f + 0.75f * falloff)
                playerKnockVx += nx * hImpulse
                playerKnockVz += nz * hImpulse
                playerVy = max(playerVy, (knockPower * 0.42f * falloff).coerceIn(2.8f, 9.2f))
                isGrounded = false

                val shouldDamagePlayer = damageFriendlyPlayer ||
                    ((attackerTeam == TeamSide.NONE || attackerTeam != matchManager.playerTeam) && attackerId != -1)
                if (shouldDamagePlayer) {
                    applyPlayerDamage(maxDamage * falloff * if (isHeavyMachine) 0.65f else 0.85f)
                }
            }
        }

        var hitHostileTarget = false

        // Shockwave knockback + blast damage on bots
        for (bot in bots) {
            if (!bot.active || !bot.alive) continue
            val dx = bot.x - ex
            val dy = (bot.y + 0.9f) - ey
            val dz = bot.z - ez
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < radius) {
                val falloff = blastFalloff(d, radius)
                val horizLen = sqrt(dx * dx + dz * dz)
                val nx = if (horizLen > 0.15f) dx / horizLen else 0f
                val nz = if (horizLen > 0.15f) dz / horizLen else 1f
                val hImpulse = knockPower * (0.45f + 0.75f * falloff)
                bot.knockVx += nx * hImpulse
                bot.knockVz += nz * hImpulse
                bot.knockVy = max(bot.knockVy, (knockPower * 0.42f * falloff).coerceIn(2.6f, 8.8f))
                bot.staggerTimer = max(bot.staggerTimer, 0.35f)

                val shouldDamageBot = bot.id != attackerId &&
                    (attackerTeam == TeamSide.NONE || bot.team != attackerTeam)
                if (shouldDamageBot) {
                    val dmg = maxDamage * falloff
                    hitHostileTarget = true
                    botAi.notifyBotDamaged(bot, attackerId, attackerTeam, ex, ey, ez, dmg, colliders)
                    if (bot.health <= 0f) {
                        matchManager.recordElimination(bot, attackerId, attackerTeam, victimWasPlayer = false)
                    }
                }
            }
        }

        // Shockwave kicks nearby unexploded grenades outward
        for (g in grenades) {
            if (!g.active) continue
            val dx = g.x - ex; val dy = g.y - ey; val dz = g.z - ez
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d > 0.15f && d < radius) {
                val falloff = blastFalloff(d, radius)
                val hLen = sqrt(dx * dx + dz * dz).coerceAtLeast(0.15f)
                g.vx += (dx / hLen) * knockPower * 0.8f * falloff
                g.vz += (dz / hLen) * knockPower * 0.8f * falloff
                g.vy = max(g.vy, 5.5f * falloff)
            }
        }

        // Shockwave jolts and damages nearby vehicles (enabling chain explosions)
        for (v in vehicles) {
            if (!v.alive) continue
            val vx = v.worldX(); val vz = v.worldZ()
            val vy = TerrainSampler.getGroundHeight(vx, vz)
            val dx = vx - ex; val dy = vy - ey; val dz = vz - ez
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < radius + 2.5f) {
                val falloff = blastFalloff(d, radius + 2.5f)
                val hLen = sqrt(dx * dx + dz * dz).coerceAtLeast(0.15f)
                v.joltX = (dx / hLen) * 0.45f * falloff
                v.joltZ = (dz / hLen) * 0.45f * falloff
                v.joltTimer = 0.28f
                v.hp -= maxDamage * 0.55f * falloff
                if (v.hp <= 0f) {
                    v.alive = false
                    v.respawnTimer = 26f
                }
            }
        }

        // Splash damage to nearby flying drones
        for (d in drones) {
            if (!d.alive || !d.isHostile) continue
            val dxPos = d.centerX + cos(d.angle) * d.radius
            val dzPos = d.centerZ + sin(d.angle) * d.radius
            val dyPos = d.altitude + sin(worldTimeSec * 2.4f + d.angle) * 0.9f + 0.75f
            val dx = dxPos - ex; val dy = dyPos - ey; val dz = dzPos - ez
            val dist = sqrt(dx * dx + dy * dy + dz * dz)
            if (dist < radius + 2.0f) {
                val falloff = blastFalloff(dist, radius + 2.0f)
                d.hp -= maxDamage * 0.85f * falloff
                d.hitFlash = 0.22f
                hitHostileTarget = true
                if (d.hp <= 0f) {
                    d.alive = false
                    d.respawnTimer = 22f
                    onMechDestroyed?.invoke(distToPlayer(dxPos, dzPos))
                    if (attackerId == -1) matchManager.playerEliminations++
                }
            }
        }

        // Splash damage to nearby low-flying gunships
        for (h in helicopters) {
            if (!h.alive) continue
            val hx = h.centerX + cos(h.angle) * h.radius
            val hz = h.centerZ + sin(h.angle) * h.radius
            val hy = h.altitude
            val dx = hx - ex; val dy = hy - ey; val dz = hz - ez
            val dist = sqrt(dx * dx + dy * dy + dz * dz)
            if (dist < radius + 4.0f) {
                val falloff = blastFalloff(dist, radius + 4.0f)
                h.hp -= maxDamage * 0.75f * falloff
                hitHostileTarget = true
                if (h.hp <= 0f) {
                    h.alive = false
                    h.respawnTimer = 30f
                    onMechDestroyed?.invoke(distToPlayer(hx, hz))
                    if (attackerId == -1) matchManager.playerEliminations++
                }
            }
        }

        if (attackerId == -1 && hitHostileTarget) {
            hitMarkerTimer = 0.28f
            onEnemyHit?.invoke(false)
        }
    }

    private fun spawnImpactDustPuff(x: Float, y: Float, z: Float) {
        var spawned = 0
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = false
                fx.fxKind = 1
                fx.x = x; fx.y = y; fx.z = z
                fx.vx = (Random.nextFloat() - 0.5f) * 1.6f
                fx.vy = 0.8f + Random.nextFloat() * 1.2f
                fx.vz = (Random.nextFloat() - 0.5f) * 1.6f
                fx.size = 0.22f
                fx.maxLife = 0.20f
                fx.life = 0.20f
                fx.r = 1.0f; fx.g = 0.56f; fx.b = 0.12f
                spawned++
                if (spawned >= 2) return
            }
        }
    }

    private fun spawnImpactSparks(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, count: Int) {
        var spawned = 0
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = false
                fx.fxKind = 0
                fx.x = x; fx.y = y; fx.z = z
                fx.vx = (Random.nextFloat() - 0.5f) * 10f
                fx.vy = Random.nextFloat() * 6f + 1.5f
                fx.vz = (Random.nextFloat() - 0.5f) * 10f
                fx.size = 0.18f
                fx.maxLife = 0.35f
                fx.life = 0.35f
                fx.r = r; fx.g = g; fx.b = b
                spawned++
                if (spawned >= count) return
            }
        }
    }

    private fun spawnWeatherParticle(isSand: Boolean) {
        val density = settings.quality.particleDensity
        if (Random.nextFloat() > density) return
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = false
                fx.fxKind = 3
                fx.x = playerX + (Random.nextFloat() - 0.5f) * 36f
                fx.z = playerZ + (Random.nextFloat() - 0.5f) * 36f
                if (isSand) {
                    fx.y = playerY + Random.nextFloat() * 6f
                    fx.vx = 14f; fx.vy = 0.4f; fx.vz = 5f
                    fx.size = 0.22f
                    fx.maxLife = 0.8f; fx.life = 0.8f
                    fx.r = 0.85f; fx.g = 0.68f; fx.b = 0.42f
                } else {
                    fx.y = playerY + 14f + Random.nextFloat() * 6f
                    fx.vx = -2f; fx.vy = -26f; fx.vz = 1.5f
                    fx.size = 0.12f
                    fx.maxLife = 0.65f; fx.life = 0.65f
                    fx.r = 0.68f; fx.g = 0.84f; fx.b = 1.0f
                }
                return
            }
        }
    }

    private fun distToPlayer(x: Float, z: Float): Float {
        val dx = x - playerX
        val dz = z - playerZ
        return sqrt(dx * dx + dz * dz)
    }

    private fun getSupportSurfaceHeight(x: Float, currentY: Float, z: Float): Float {
        return TerrainSampler.getSupportSurfaceHeight(x, currentY, z, colliders)
    }

    private fun resolveCylinderCollision(
        startX: Float, startZ: Float,
        targetX: Float, y: Float, targetZ: Float,
        radius: Float
    ): Pair<Float, Float> {
        val moveDx = targetX - startX
        val moveDz = targetZ - startZ
        val moveDist = sqrt(moveDx * moveDx + moveDz * moveDz)
        val substeps = max(1, kotlin.math.ceil((moveDist / 0.35f).toDouble()).toInt())
        var rx = startX
        var rz = startZ

        for (step in 1..substeps) {
            rx += moveDx / substeps
            rz += moveDz / substeps
            // 2 passes ensure corners between adjacent structures never push the player inside either wall,
            // while allowing smooth step-up onto curbs/low platforms (<= 0.52m)
            repeat(2) {
                for (c in colliders) {
                    if (y + 1.85f < c.minY - 0.8f || c.maxY <= y + 0.52f) continue
                    val push = pushOutOfBox(rx, rz, radius, c.minX, c.maxX, c.minZ, c.maxZ)
                    rx = push.first
                    rz = push.second
                }
                for (v in vehicles) {
                    if (!v.alive) continue
                    val vx = if (v.isStatic) v.fixedCoord else if (v.laneAxisX) v.pos else v.fixedCoord
                    val vz = if (v.isStatic) v.pos else if (v.laneAxisX) v.fixedCoord else v.pos
                    val vy = TerrainSampler.getGroundHeight(vx, vz)
                    if (y + 1.85f < vy - 0.6f || y > vy + v.bodyHeight - 0.3f) continue
                    val hw: Float
                    val hl: Float
                    if (v.isStatic) {
                        val rad = Math.toRadians(v.staticRotY.toDouble())
                        val c = abs(cos(rad)).toFloat()
                        val s = abs(sin(rad)).toFloat()
                        hw = v.halfWidth * c + v.halfLength * s
                        hl = v.halfWidth * s + v.halfLength * c
                    } else {
                        hw = if (v.laneAxisX) v.halfLength else v.halfWidth
                        hl = if (v.laneAxisX) v.halfWidth else v.halfLength
                    }
                    val push = pushOutOfBox(rx, rz, radius, vx - hw, vx + hw, vz - hl, vz + hl)
                    rx = push.first
                    rz = push.second
                }
            }
        }
        return rx to rz
    }

    private fun pushOutOfBox(
        rx: Float, rz: Float, radius: Float,
        minX: Float, maxX: Float, minZ: Float, maxZ: Float
    ): Pair<Float, Float> {
        val closestX = rx.coerceIn(minX, maxX)
        val closestZ = rz.coerceIn(minZ, maxZ)
        val dx = rx - closestX
        val dz = rz - closestZ
        val distSq = dx * dx + dz * dz
        if (distSq >= radius * radius) return rx to rz
        return if (distSq > 1e-5f) {
            val dist = sqrt(distSq)
            val push = radius - dist
            (rx + (dx / dist) * push) to (rz + (dz / dist) * push)
        } else {
            val dLeft = abs(rx - minX)
            val dRight = abs(maxX - rx)
            val dBack = abs(rz - minZ)
            val dFront = abs(maxZ - rz)
            val m = min(min(dLeft, dRight), min(dBack, dFront))
            when (m) {
                dLeft -> (minX - radius) to rz
                dRight -> (maxX + radius) to rz
                dBack -> rx to (minZ - radius)
                else -> rx to (maxZ + radius)
            }
        }
    }

    companion object {
        const val LAB_CENTER_X = 900f
        const val LAB_CENTER_Z = 0f
        const val LAB_PAD_TOP_Y = 0.55f
    }

    fun buildHudSnapshot(fps: Int): HudState {
        val blips = ArrayList<RadarBlip>(bots.size)
        val yawRad = Math.toRadians(playerYawDeg.toDouble()).toFloat()
        val cosY = cos(yawRad)
        val sinY = sin(yawRad)

        var hostileAlive = 0
        for (b in bots) {
            if (!b.active || !b.alive) continue
            val isOpponent = (matchManager.playerTeam == TeamSide.NONE) || (b.team != matchManager.playerTeam)
            if (isOpponent) {
                hostileAlive++
                // Opponents ONLY appear on radar while actively firing; once they stop, their blip leaves the radar
                if (b.radarExposeTimer <= 0f) continue
            }
            val dx = (b.x - playerX) / 95f
            val dz = (b.z - playerZ) / 95f
            val rx = (-dx * cosY + dz * sinY).coerceIn(-1f, 1f)
            val rz = (-dx * sinY - dz * cosY).coerceIn(-1f, 1f)
            blips.add(RadarBlip(rx, rz, team = b.team))
        }

        val zoneSnaps = ArrayList<ObjectiveZoneSnapshot>(3)
        for (z in matchManager.zones) {
            if (!z.active) continue
            val dx = (z.x - playerX) / 95f
            val dz = (z.z - playerZ) / 95f
            val rx = (-dx * cosY + dz * sinY).coerceIn(-1f, 1f)
            val rz = (-dx * sinY - dz * cosY).coerceIn(-1f, 1f)
            zoneSnaps.add(
                ObjectiveZoneSnapshot(
                    id = z.id,
                    label = z.label,
                    relX = rx,
                    relZ = rz,
                    owner = z.owner,
                    contested = z.contested,
                    progress = z.captureProgress
                )
            )
        }

        val targetMarkers = ArrayList<com.example.game.model.TargetMarkerBlip>(18)
        if (!isLobbyPreview && matchManager.phase == MatchPhase.ACTIVE_MATCH) {
            val fdx = camLookX - camX
            val fdy = camLookY - camY
            val fdz = camLookZ - camZ
            val fLen = sqrt(fdx * fdx + fdy * fdy + fdz * fdz).coerceAtLeast(1e-4f)
            val fx = fdx / fLen; val fy = fdy / fLen; val fz = fdz / fLen
            // Right = normalize(cross(Forward, WorldUp(0,1,0))) = (-fz, 0, fx) normalized
            val rLen = sqrt(fx * fx + fz * fz).coerceAtLeast(1e-4f)
            val rxAxis = -fz / rLen
            val rzAxis = fx / rLen
            // Camera Up = cross(Right, Forward)
            val uxAxis = -fy * rzAxis
            val uyAxis = rzAxis * fx - rxAxis * fz
            val uzAxis = fy * rxAxis

            val tanHalfY = tan(Math.toRadians((viewFovDeg * 0.5f).toDouble())).toFloat().coerceAtLeast(0.1f)
            val tanHalfX = tanHalfY * viewAspect.coerceAtLeast(0.5f)

            fun projectMarker(
                wx: Float, wy: Float, wz: Float,
                hpFrac: Float, isEnemy: Boolean, label: String,
                locked: Boolean, maxDist: Float
            ) {
                val vx = wx - camX
                val vy = wy - camY
                val vz = wz - camZ
                val depth = vx * fx + vy * fy + vz * fz
                if (depth < 1.2f || depth > maxDist) return
                val dist = sqrt(vx * vx + vy * vy + vz * vz)
                if (dist > maxDist) return
                val cx = vx * rxAxis + vz * rzAxis
                val cy = vx * uxAxis + vy * uyAxis + vz * uzAxis
                val sx = 0.5f + 0.5f * (cx / (depth * tanHalfX))
                val sy = 0.5f - 0.5f * (cy / (depth * tanHalfY))
                if (sx !in 0.04f..0.96f || sy !in 0.06f..0.88f) return
                if (!hasLineOfSight(camX, camY, camZ, wx, wy - 0.35f, wz, colliders)) return
                targetMarkers.add(
                    com.example.game.model.TargetMarkerBlip(
                        screenX = sx,
                        screenY = sy,
                        hpFraction = hpFrac.coerceIn(0f, 1f),
                        isEnemy = isEnemy,
                        label = label,
                        distanceMeters = dist.toInt(),
                        locked = locked
                    )
                )
            }

            for (b in bots) {
                if (!b.active || !b.alive) continue
                val isEnemy = (matchManager.playerTeam == TeamSide.NONE) || (b.team != matchManager.playerTeam)
                val maxD = if (isEnemy) 68f else 32f
                val isMech = (b.id % 5 == 4 || b.id % 3 == 2)
                val isDroneBot = (b.id % 5 != 4 && b.id % 3 == 1)
                val headY = b.y + when {
                    isMech -> 3.65f
                    isDroneBot -> 2.85f
                    else -> 2.38f
                }
                val label = when {
                    !isEnemy -> "ALLY"
                    isMech -> "MECH"
                    isDroneBot -> "DRONE"
                    else -> "DROID"
                }
                projectMarker(
                    wx = b.x, wy = headY, wz = b.z,
                    hpFrac = b.health / b.maxHealth.coerceAtLeast(1f),
                    isEnemy = isEnemy,
                    label = label,
                    locked = (b.id == lockedBotId),
                    maxDist = maxD
                )
            }

            for (i in drones.indices) {
                val d = drones[i]
                if (!d.alive || !d.isHostile) continue
                val dx = d.centerX + cos(d.angle) * d.radius
                val dz = d.centerZ + sin(d.angle) * d.radius
                val dy = d.altitude + sin(worldTimeSec * 2.4f + d.angle) * 0.9f + 1.95f
                projectMarker(
                    wx = dx, wy = dy, wz = dz,
                    hpFrac = d.hp / d.maxHp.coerceAtLeast(1f),
                    isEnemy = true,
                    label = "AIR DRONE",
                    locked = (i == lockedDroneIdx),
                    maxDist = 68f
                )
            }
        }

        val isBr = matchManager.mode == GameMode.BATTLE_ROYALE
        val brDx = (matchManager.zoneCenterX - playerX) / 95f
        val brDz = (matchManager.zoneCenterZ - playerZ) / 95f
        val brRelX = (-brDx * cosY + brDz * sinY)
        val brRelZ = (-brDx * sinY - brDz * cosY)

        return HudState(
            matchPhase = matchManager.phase,
            gameMode = matchManager.mode,
            countdownSec = kotlin.math.ceil(matchManager.phaseTimer.toDouble()).toInt().coerceAtLeast(0),
            matchTimeRemainingSec = matchManager.matchTimeRemainingSec.toInt(),
            roundNumber = matchManager.roundNumber,
            blueScore = matchManager.blueScore,
            redScore = matchManager.redScore,
            scoreLimit = matchManager.mode.defaultScoreLimit,
            playerLives = matchManager.playerLives,
            health = health,
            maxHealth = maxHealth,
            shield = shield,
            maxShield = maxShield,
            ammo = ammo,
            maxAmmo = currentWeapon.magSize,
            isReloading = reloadTimer > 0f,
            reloadProgress = if (reloadTimer > 0f) (1f - reloadTimer / currentWeapon.reloadSec).coerceIn(0f, 1f) else 1f,
            currentWeapon = currentWeapon,
            score = matchManager.playerScore,
            eliminations = matchManager.playerEliminations,
            deaths = matchManager.playerDeaths,
            wave = matchManager.wave,
            activeEnemiesCount = hostileAlive,
            currentSector = matchManager.sector,
            playerYawRad = yawRad,
            isAiming = input.aiming,
            isSprinting = input.sprint,
            isCrouching = input.crouching,
            jetFuel = jetFuel,
            playerRespawnTimerSec = if (!matchManager.playerAlive && matchManager.allowsMidMatchRespawn()) matchManager.playerRespawnTimer else 0f,
            hitMarkerAlpha = (hitMarkerTimer / 0.16f).coerceIn(0f, 1f),
            damageFlashAlpha = (damageFlashTimer / 0.25f).coerceIn(0f, 0.55f),
            hasAimAssistLock = hasAimAssistLock,
            radarBlips = blips,
            targetMarkers = targetMarkers,
            objectiveZones = zoneSnaps,
            timeLabel = atmosphere.timeLabel,
            fps = fps,
            grenadesRemaining = playerGrenades,
            grenadeCooldownProgress = if (playerGrenadeCooldown > 0f) (1f - playerGrenadeCooldown / 4.5f).coerceIn(0f, 1f) else 1f,
            brActive = isBr,
            brAliveCount = if (isBr) matchManager.getBattleRoyaleAliveCount(bots) else 0,
            brZonePhase = if (isBr) matchManager.zonePhase else 1,
            brOutsideZone = if (isBr) matchManager.isOutsideZone(playerX, playerZ) else false,
            brZoneRelX = brRelX,
            brZoneRelZ = brRelZ,
            brZoneRelRadius = if (isBr) (matchManager.zoneRadius / 95f) else 1f,
            interactionNotice = interactionNotice,
            deployTransitionPhase = deployTransitionPhase,
            deployTransitionProgress = deployTransitionProgress
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
