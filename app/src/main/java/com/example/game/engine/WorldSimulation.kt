package com.example.game.engine

import com.example.game.model.GameMode
import com.example.game.model.GameSettings
import com.example.game.model.HudState
import com.example.game.model.MatchPhase
import com.example.game.model.MatchResultSummary
import com.example.game.model.ObjectiveZoneSnapshot
import com.example.game.model.RadarBlip
import com.example.game.model.TeamSide
import com.example.game.model.TimePreset
import com.example.game.model.WeaponType
import com.example.game.model.WeatherMode
import com.example.game.model.WorldSector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class PlayerInputState {
    @Volatile var moveX = 0f
    @Volatile var moveY = 0f
    @Volatile var sprint = false
    @Volatile var crouching = false
    @Volatile var firing = false
    @Volatile var aiming = false
    @Volatile var jumpPressed = false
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

class FxParticle {
    var active = false
    var isSmoke = false
    var fxKind = 0 // 0=spark/muzzle, 1=fireball, 2=warm smoke, 3=weather
    var x = 0f; var y = 0f; var z = 0f
    var vx = 0f; var vy = 0f; var vz = 0f
    var size = 0.2f
    var life = 0f; var maxLife = 0.4f
    var r = 1f; var g = 0.8f; var b = 0.3f
}

class SupplyPickup(
    val x: Float,
    val z: Float,
    var available: Boolean = true,
    var respawnTimer: Float = 0f
)

class RoadVehicle(
    val laneAxisX: Boolean,
    val fixedCoord: Float,
    var pos: Float,
    val speed: Float,
    val dir: Float,
    val tintR: Float,
    val tintG: Float,
    val tintB: Float,
    val isTank: Boolean = false,
    val isStatic: Boolean = false,
    var staticRotY: Float = 0f,
    var hp: Float = if (isTank) 360f else 180f,
    val maxHp: Float = if (isTank) 360f else 180f,
    var alive: Boolean = true,
    var respawnTimer: Float = 0f
) {
    val halfWidth: Float get() = if (isTank) 1.85f else 1.35f
    val halfLength: Float get() = if (isTank) 2.75f else 2.35f
    val bodyHeight: Float get() = if (isTank) 2.55f else 2.45f
}

class PatrolDrone(
    val centerX: Float,
    val centerZ: Float,
    val radius: Float,
    val altitude: Float,
    val speed: Float,
    var angle: Float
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
    @Volatile var lobbyFocus = com.example.game.model.LobbyZoneFocus.OPERATIVE
    @Volatile var labPadTopY = LAB_PAD_TOP_Y

    // Dynamic explosion point light flash state (consumed by ObaFilamentView)
    var explosionFlashAlpha = 0f
    var explosionFlashX = 0f
    var explosionFlashY = 0f
    var explosionFlashZ = 0f

    // Procedural animation & combat stance state
    var shootStanceTimer = 0f
    var jumpAirBlend = 0f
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
    var cycleNorm = 0.66f
    private var footstepTimer = 0f
    private var vehicleNoiseTimer = 0f

    // Camera computed world coords
    var camX = 0f; var camY = 4f; var camZ = 6f
    var camLookX = 0f; var camLookY = 2f; var camLookZ = 0f

    // Pools (zero-allocation per frame)
    val bots = Array(14) { idx -> BotEntity().apply { id = idx } }
    val projectiles = Array(72) { Projectile() }
    val grenades = Array(12) { GrenadeProjectile() }
    val particles = Array(96) { FxParticle() }
    val supplyPickups = listOf(
        SupplyPickup(-10f, -12f),
        SupplyPickup(18f, -52f),
        SupplyPickup(-115f, 96f),
        SupplyPickup(115f, 118f),
        SupplyPickup(145f, -104f)
    )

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
    private var emptyClickCooldown = 0f

    private var colliders: List<BoxCollider> = emptyList()

    val isLobbyPreview: Boolean
        get() = matchManager.phase == MatchPhase.MENU

    init {
        initLivingWorld()
        syncLobbyPreviewPosition()
    }

    fun setLobbyFocusZone(focus: com.example.game.model.LobbyZoneFocus) {
        lobbyFocus = focus
        if (isLobbyPreview) updateLobbyCamera()
    }

    fun rotateLobbyCharacter(deltaX: Float) {
        lobbyYawDeg = (lobbyYawDeg + deltaX * 0.42f) % 360f
        lobbySpinVel = (deltaX * 0.9f).coerceIn(-120f, 120f)
    }

    fun syncLobbyPreviewPosition() {
        playerX = LAB_CENTER_X
        playerZ = LAB_CENTER_Z
        playerY = labPadTopY
        playerVx = 0f; playerVy = 0f; playerVz = 0f
        lobbyYawDeg = 12f
        lobbySpinVel = 0f
        updateLobbyCamera()
    }

    fun enterLobby() {
        isPaused = false
        matchManager.phase = MatchPhase.MENU
        lobbyFocus = com.example.game.model.LobbyZoneFocus.OPERATIVE
        for (b in bots) b.active = false
        for (p in projectiles) p.active = false
        for (g in grenades) g.active = false
        syncLobbyPreviewPosition()
    }

    fun attachColliders(worldColliders: List<BoxCollider>) {
        colliders = worldColliders
        navGraph.rebuild(worldColliders)
        if (matchManager.phase == MatchPhase.PREPARATION ||
            matchManager.phase == MatchPhase.COUNTDOWN ||
            (matchManager.phase == MatchPhase.ACTIVE_MATCH && worldTimeSec < 0.2f)
        ) {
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
        for (p in projectiles) p.active = false
        for (g in grenades) g.active = false
        for (fx in particles) fx.active = false
        for (sp in supplyPickups) {
            sp.available = true
            sp.respawnTimer = 0f
        }

        currentWeapon = WeaponType.PULSE_CARBINE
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
        // Real road-bound traffic strictly inside right/left road lanes (x = +-2.4, +-48+-2.4; z = +-2.4, -48+-2.4; desert z = 113/117, x = 65)
        vehicles.add(RoadVehicle(false, 2.4f, -85f, 15f, 1f, 0.20f, 0.72f, 0.92f))
        vehicles.add(RoadVehicle(false, -2.4f, 36f, 17f, -1f, 0.92f, 0.58f, 0.18f))
        vehicles.add(RoadVehicle(false, 45.6f, -92f, 14f, 1f, 0.25f, 0.85f, 0.75f))
        vehicles.add(RoadVehicle(false, -45.6f, 20f, 16f, -1f, 0.75f, 0.80f, 0.90f))
        vehicles.add(RoadVehicle(true, 2.4f, -72f, 16f, 1f, 0.95f, 0.35f, 0.25f))
        vehicles.add(RoadVehicle(true, -2.4f, 35f, 15f, -1f, 0.22f, 0.82f, 0.96f))
        // Armored Tanks patrolling main boulevards & desert highway
        vehicles.add(RoadVehicle(true, -45.6f, -55f, 12f, 1f, 0.88f, 0.72f, 0.22f, isTank = true))
        vehicles.add(RoadVehicle(true, 113f, 70f, 18f, 1f, 0.82f, 0.56f, 0.28f, isTank = true))
        // Static parked solid tanks at Industrial & Desert outposts
        vehicles.add(RoadVehicle(true, -102f, 102f, 0f, 1f, 0.6f, 0.7f, 0.8f, isTank = true, isStatic = true, staticRotY = 35f))
        vehicles.add(RoadVehicle(true, 112f, 142f, 0f, 1f, 0.6f, 0.7f, 0.8f, isTank = true, isStatic = true, staticRotY = 210f))

        // Low-altitude city & landmark patrol drones
        drones.add(PatrolDrone(-20f, -32f, 14f, 7.5f, 0.52f, 0.4f))
        drones.add(PatrolDrone(-14f, -44f, 22f, 11.5f, -0.44f, 2.2f))
        drones.add(PatrolDrone(10f, -68f, 22f, 28f, -0.42f, 1.8f))
        drones.add(PatrolDrone(-68f, -24f, 24f, 24f, 0.39f, 3.1f))
        drones.add(PatrolDrone(132f, -118f, 36f, 14f, 0.34f, 0.6f))
        drones.add(PatrolDrone(145f, -135f, 28f, 26f, -0.38f, 3.7f))
        drones.add(PatrolDrone(-105f, 112f, 28f, 12f, 0.42f, 1.2f))
        drones.add(PatrolDrone(115f, 145f, 30f, 13f, -0.36f, 2.5f))
        // Lab Warehouse inspection drone orbiting cleanly inside the sealed showroom bay
        drones.add(PatrolDrone(LAB_CENTER_X, LAB_CENTER_Z - 3.0f, 8.2f, 5.4f, 0.48f, 1.0f))

        // Low-to-mid altitude gunships / VTOL helicopters (destructible!)
        helicopters.add(GunshipHeli(-20f, -35f, 52f, 28f, 0.26f, 0.0f))
        helicopters.add(GunshipHeli(125f, -100f, 58f, 34f, -0.22f, 2.2f))
        helicopters.add(GunshipHeli(-105f, 110f, 54f, 26f, 0.25f, 4.1f))

        for (i in 0 until 12) {
            birds.add(
                FlockBird(
                    centerX = if (i % 2 == 0) -15f else 55f,
                    centerZ = if (i % 2 == 0) -15f else 30f,
                    radius = 35f + (i % 4) * 14f,
                    altitude = 32f + (i % 3) * 7f,
                    speed = 0.24f + (i % 3) * 0.05f,
                    angle = i * 0.52f,
                    flapPhase = i * 0.9f
                )
            )
        }
    }

    fun step(rawDt: Float) {
        if (isPaused || matchManager.phase == MatchPhase.RESULTS) return
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        worldTimeSec += dt

        if (matchManager.phase == MatchPhase.MENU) {
            stepLobbyShowcase(dt)
            return
        }

        updateAtmosphere(dt)
        updateLivingWorld(dt)
        updateParticles(dt)
        updatePickups(dt)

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
                }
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

        // Brightened atmospheric curve: keeps dramatic night neon contrast without crushing visibility
        var zenR = lerp(0.10f, 0.05f, night)
        var zenG = lerp(0.32f, 0.11f, night)
        var zenB = lerp(0.62f, 0.22f, night)

        var horR = lerp(0.50f, 0.12f, night) + dusk * 0.32f
        var horG = lerp(0.66f, 0.19f, night) + dusk * 0.14f
        var horB = lerp(0.80f, 0.34f, night) - dusk * 0.10f

        var sunR = lerp(1.0f, 0.56f, night) + dusk * 0.14f
        var sunG = lerp(0.95f, 0.68f, night) - dusk * 0.20f
        var sunB = lerp(0.88f, 0.94f, night) - dusk * 0.35f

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

        if (TerrainSampler.classifySector(playerX, playerZ) == WorldSector.DESERT && Random.nextFloat() < 0.30f) {
            spawnWeatherParticle(isSand = true)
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
        cameraPitchDeg = (cameraPitchDeg + dy * 0.18f * sens * ySign).coerceIn(-25f, 52f)

        hitMarkerTimer = (hitMarkerTimer - dt).coerceAtLeast(0f)
        damageFlashTimer = (damageFlashTimer - dt).coerceAtLeast(0f)
        fireCooldown = (fireCooldown - dt).coerceAtLeast(0f)
        emptyClickCooldown = (emptyClickCooldown - dt).coerceAtLeast(0f)
        recoilAmount = (recoilAmount - dt * 5f).coerceAtLeast(0f)
        playerGrenadeCooldown = (playerGrenadeCooldown - dt).coerceAtLeast(0f)
        shootStanceTimer = if (input.firing || input.aiming) 1.25f else (shootStanceTimer - dt).coerceAtLeast(0f)
        landingSquatTimer = (landingSquatTimer - dt).coerceAtLeast(0f)

        if (!matchManager.playerAlive) {
            updateCameraRig()
            return
        }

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

        if (input.jumpPressed) {
            input.crouching = false
            if (isGrounded) {
                playerVy = 11.2f
                isGrounded = false
                input.jumpPressed = false
            } else if (jetFuel > 0.05f) {
                playerVy = min(10.5f, playerVy + 28f * dt)
                jetFuel = (jetFuel - 0.55f * dt).coerceAtLeast(0f)
                spawnMuzzleOrJetParticle(playerX, playerY + 1.1f, playerZ, 0.20f, 0.90f, 1.0f)
            }
        } else if (isGrounded) {
            jetFuel = (jetFuel + 0.42f * dt).coerceAtMost(1f)
        }

        playerVy -= 24f * dt
        val nextX = (playerX + playerVx * dt).coerceIn(-212f, 212f)
        val nextZ = (playerZ + playerVz * dt).coerceIn(-212f, 212f)
        val nextY = playerY + playerVy * dt

        val resolvedXZ = resolveCylinderCollision(playerX, playerZ, nextX, playerY, nextZ, 0.68f)
        playerX = resolvedXZ.first.coerceIn(-212f, 212f)
        playerZ = resolvedXZ.second.coerceIn(-212f, 212f)

        val groundH = getSupportSurfaceHeight(playerX, playerY, playerZ)
        if (nextY <= groundH) {
            if (!isGrounded && playerVy < -4f) landingSquatTimer = 0.18f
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
                    val tx = playerX + fwdX * 22f
                    val tz = playerZ + fwdZ * 22f
                    val ty = TerrainSampler.getGroundHeight(tx, tz)
                    throwGrenadeArc(-1, matchManager.playerTeam, playerX, playerY + 1.5f, playerZ, tx, ty, tz)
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

        playerX = LAB_CENTER_X
        playerZ = LAB_CENTER_Z
        playerY = labPadTopY
        updateLobbyCamera(dt)
    }

    private fun updateLobbyCamera(dt: Float = 1f) {
        val tx: Float
        val ty: Float
        val tz: Float
        val lx: Float
        val ly: Float
        val lz: Float
        when (lobbyFocus) {
            com.example.game.model.LobbyZoneFocus.OPERATIVE -> {
                tx = LAB_CENTER_X + 0.6f; ty = 2.05f; tz = LAB_CENTER_Z + 4.35f
                lx = LAB_CENTER_X - 0.4f; ly = 1.48f; lz = LAB_CENTER_Z - 4.0f
            }
            com.example.game.model.LobbyZoneFocus.ARMORY -> {
                tx = LAB_CENTER_X - 4.8f; ty = 2.35f; tz = LAB_CENTER_Z + 4.8f
                lx = LAB_CENTER_X - 11.2f; ly = 1.65f; lz = LAB_CENTER_Z - 1.8f
            }
            com.example.game.model.LobbyZoneFocus.GARAGE -> {
                tx = LAB_CENTER_X + 5.2f; ty = 3.05f; tz = LAB_CENTER_Z + 6.2f
                lx = LAB_CENTER_X + 11.2f; ly = 1.45f; lz = LAB_CENTER_Z - 1.5f
            }
            com.example.game.model.LobbyZoneFocus.HELIPAD -> {
                tx = LAB_CENTER_X - 2.0f; ty = 4.35f; tz = LAB_CENTER_Z - 0.5f
                lx = LAB_CENTER_X + 0.5f; ly = 2.25f; lz = LAB_CENTER_Z - 12.6f
            }
        }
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

        val camDist = if (input.aiming) 3.4f else 6.2f
        val pitchRad = Math.toRadians(cameraPitchDeg.toDouble()).toFloat()
        val horizDist = camDist * cos(pitchRad)
        val crouchDrop = if (input.crouching) 0.45f else 0f
        val vertOffset = (2.0f - crouchDrop) + camDist * sin(pitchRad)

        val shoulderOffsetX = rightX * (if (input.aiming) 0.95f else 0.72f)
        val shoulderOffsetZ = rightZ * (if (input.aiming) 0.95f else 0.72f)

        camX = playerX - fwdX * horizDist + shoulderOffsetX
        camZ = playerZ - fwdZ * horizDist + shoulderOffsetZ
        val minCamY = TerrainSampler.getGroundHeight(camX, camZ) + 0.85f
        camY = max(minCamY, playerY + vertOffset)

        camLookX = playerX + fwdX * 16f + shoulderOffsetX * 0.45f
        camLookY = playerY + (1.55f - crouchDrop) - sin(pitchRad) * 9.5f
        camLookZ = playerZ + fwdZ * 16f + shoulderOffsetZ * 0.45f
    }

    private fun firePlayerWeapon() {
        ammo--
        fireCooldown = currentWeapon.fireIntervalSec
        recoilAmount = 1f
        shootStanceTimer = 1.25f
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

        val targetX = camX + ndx * 65f
        val targetY = camY + ndy * 65f
        val targetZ = camZ + ndz * 65f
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
        val tFlight = 1.15f
        slot.active = true
        slot.throwerId = throwerId
        slot.team = team
        slot.x = ox; slot.y = oy; slot.z = oz
        slot.vx = dx / tFlight
        slot.vz = dz / tFlight
        slot.vy = ((ty - oy) + 0.5f * 18f * tFlight * tFlight) / tFlight
        slot.fuseSec = 1.45f
    }

    private fun updateGrenades(dt: Float) {
        for (g in grenades) {
            if (!g.active) continue
            g.fuseSec -= dt
            g.vy -= 18f * dt
            g.x += g.vx * dt
            g.y += g.vy * dt
            g.z += g.vz * dt
            val gh = TerrainSampler.getGroundHeight(g.x, g.z)
            if (g.y < gh + 0.15f) {
                g.y = gh + 0.15f
                g.vx *= 0.45f
                g.vz *= 0.45f
                g.vy = abs(g.vy) * 0.25f
            }
            if (g.fuseSec <= 0f) {
                g.active = false
                detonateGrenade(g)
            }
        }
    }

    private fun detonateGrenade(g: GrenadeProjectile) {
        triggerExplosionFlash(g.x, g.y + 0.85f, g.z)
        spawnExplosionFireball(g.x, g.y + 0.45f, g.z, count = 10, scale = 1.15f)
        spawnImpactSparks(g.x, g.y + 0.4f, g.z, 1.0f, 0.58f, 0.15f, 16)
        repeat(6) {
            spawnSmokeParticle(
                g.x + (Random.nextFloat() - 0.5f) * 1.8f,
                g.y + 0.5f + Random.nextFloat() * 1.2f,
                g.z + (Random.nextFloat() - 0.5f) * 1.8f
            )
        }
        botAi.emitSound(g.throwerId, g.team, SoundType.EXPLOSION, g.x, g.y, g.z)
        onExplosion?.invoke(distToPlayer(g.x, g.z), false)

        val blastRadius = 7.5f
        if (matchManager.playerAlive && (g.team == TeamSide.NONE || g.team != matchManager.playerTeam) && g.throwerId != -1) {
            val dx = playerX - g.x
            val dz = playerZ - g.z
            val d = sqrt(dx * dx + dz * dz)
            if (d < blastRadius) {
                val falloff = (1f - d / blastRadius) * 62f
                applyPlayerDamage(falloff)
            }
        }
        for (bot in bots) {
            if (!bot.active || !bot.alive || bot.id == g.throwerId) continue
            if (g.team != TeamSide.NONE && bot.team == g.team) continue
            val dx = bot.x - g.x
            val dz = bot.z - g.z
            val d = sqrt(dx * dx + dz * dz)
            if (d < blastRadius) {
                val dmg = (1f - d / blastRadius) * 75f
                botAi.notifyBotDamaged(bot, g.throwerId, g.team, g.x, g.y, g.z, dmg, colliders)
                if (bot.health <= 0f) {
                    matchManager.recordElimination(bot, g.throwerId, g.team, victimWasPlayer = false)
                }
            }
        }
    }

    private fun updatePickups(dt: Float) {
        for (sp in supplyPickups) {
            if (!sp.available) {
                sp.respawnTimer -= dt
                if (sp.respawnTimer <= 0f) sp.available = true
                continue
            }
            if (matchManager.playerAlive && (health < maxHealth || shield < maxShield || playerGrenades < 2)) {
                val dx = playerX - sp.x
                val dz = playerZ - sp.z
                if (dx * dx + dz * dz < 4.5f) {
                    health = min(maxHealth, health + 40f)
                    shield = min(maxShield, shield + 50f)
                    playerGrenades = min(2, playerGrenades + 1)
                    sp.available = false
                    sp.respawnTimer = 18f
                    spawnImpactSparks(sp.x, TerrainSampler.getGroundHeight(sp.x, sp.z) + 0.8f, sp.z, 0.2f, 1.0f, 0.6f, 8)
                }
            }
        }
    }

    private fun updateProjectiles(dt: Float) {
        for (p in projectiles) {
            if (!p.active) continue
            p.life -= dt
            if (p.life <= 0f) {
                p.active = false
                continue
            }

            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt

            if (p.y <= TerrainSampler.getGroundHeight(p.x, p.z)) {
                spawnImpactSparks(p.x, p.y + 0.08f, p.z, p.r, p.g, p.b, 6)
                spawnImpactDustPuff(p.x, p.y + 0.12f, p.z)
                p.active = false
                continue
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
                p.active = false
                continue
            }

            // Check hit against live road vehicles & parked tanks -> sparks + vehicle explosions!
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
                    spawnImpactSparks(p.x, p.y, p.z, 1.0f, 0.72f, 0.22f, 8)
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
                continue
            }

            // Check hit against patrolling helicopters / gunships -> aerial explosion!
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
                continue
            }

            // Check hit against bots
            var consumed = false
            for (bot in bots) {
                if (!bot.active || !bot.alive || bot.id == p.shooterId) continue
                if (p.shooterTeam != TeamSide.NONE && bot.team == p.shooterTeam) continue
                val dx = p.x - bot.x
                val dz = p.z - bot.z
                if (dx * dx + dz * dz < 1.15f && p.y >= bot.y && p.y <= bot.y + 2.2f) {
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
                    spawnImpactSparks(p.x, p.y, p.z, p.r, p.g, p.b, 7)
                    p.active = false
                    consumed = true
                    if (bot.health <= 0f) {
                        matchManager.recordElimination(bot, p.shooterId, p.shooterTeam, victimWasPlayer = false)
                        spawnExplosionFireball(bot.x, bot.y + 1.05f, bot.z, count = 4, scale = 0.65f)
                        spawnImpactSparks(bot.x, bot.y + 1.1f, bot.z, 1.0f, 0.55f, 0.15f, 12)
                    }
                    break
                }
            }
            if (consumed) continue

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
                }
                continue
            }
            if (v.isStatic) continue
            v.pos += v.speed * v.dir * dt
            if (v.fixedCoord == 113f || v.fixedCoord == 117f) {
                if (v.pos > 205f) v.pos = 58f
                if (v.pos < 58f) v.pos = 205f
            } else {
                if (v.pos > 62f) v.pos = -132f
                if (v.pos < -132f) v.pos = 62f
            }
            if (emitVeh && !isLobbyPreview) {
                val vx = if (v.laneAxisX) v.pos else v.fixedCoord
                val vz = if (v.laneAxisX) v.fixedCoord else v.pos
                if ((vx - playerX) * (vx - playerX) + (vz - playerZ) * (vz - playerZ) < 60f * 60f) {
                    botAi.emitSound(-90, TeamSide.NONE, SoundType.VEHICLE, vx, 0f, vz)
                }
            }
        }
        for (d in drones) d.angle += d.speed * dt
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
    }

    private fun updateParticles(dt: Float) {
        if (explosionFlashAlpha > 0f) {
            explosionFlashAlpha = (explosionFlashAlpha - dt * 3.2f).coerceAtLeast(0f)
        }
        for (fx in particles) {
            if (!fx.active) continue
            fx.life -= dt
            if (fx.life <= 0f) {
                fx.active = false
                continue
            }
            fx.x += fx.vx * dt
            fx.y += fx.vy * dt
            fx.z += fx.vz * dt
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

    private fun spawnExplosionFireball(x: Float, y: Float, z: Float, count: Int, scale: Float) {
        var spawned = 0
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = false
                fx.fxKind = 1
                val ang = Random.nextFloat() * 2f * PI.toFloat()
                val spd = (0.8f + Random.nextFloat() * 2.8f) * scale
                fx.x = x + (Random.nextFloat() - 0.5f) * 0.65f * scale
                fx.y = y + Random.nextFloat() * 0.45f * scale
                fx.z = z + (Random.nextFloat() - 0.5f) * 0.65f * scale
                fx.vx = cos(ang) * spd
                fx.vy = (1.6f + Random.nextFloat() * 3.0f) * scale
                fx.vz = sin(ang) * spd
                fx.size = (0.85f + Random.nextFloat() * 0.95f) * scale
                fx.maxLife = 0.42f + Random.nextFloat() * 0.24f
                fx.life = fx.maxLife
                fx.r = 1.0f
                fx.g = 0.48f + Random.nextFloat() * 0.35f
                fx.b = 0.08f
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
                fx.vx = (Random.nextFloat() - 0.5f) * 1.1f
                fx.vy = 1.3f + Random.nextFloat() * 1.3f
                fx.vz = (Random.nextFloat() - 0.5f) * 1.1f
                fx.size = 0.65f + Random.nextFloat() * 0.55f
                fx.maxLife = 2.0f
                fx.life = 2.0f
                fx.r = 0.42f; fx.g = 0.40f; fx.b = 0.38f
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
                fx.size = 0.26f
                fx.maxLife = 0.14f
                fx.life = 0.14f
                fx.r = r; fx.g = g; fx.b = b
                return
            }
        }
    }

    private fun triggerMachineExplosion(
        ex: Float, ey: Float, ez: Float,
        attackerId: Int, attackerTeam: TeamSide, radius: Float
    ) {
        triggerExplosionFlash(ex, ey + 1.0f, ez)
        spawnExplosionFireball(ex, ey + 0.4f, ez, count = 14, scale = 1.45f)
        spawnImpactSparks(ex, ey, ez, 1.0f, 0.58f, 0.12f, 24)
        repeat(8) {
            spawnSmokeParticle(
                ex + (Random.nextFloat() - 0.5f) * 2.4f,
                ey + Random.nextFloat() * 1.4f,
                ez + (Random.nextFloat() - 0.5f) * 2.4f
            )
        }
        botAi.emitSound(attackerId, attackerTeam, SoundType.EXPLOSION, ex, ey, ez)
        onExplosion?.invoke(distToPlayer(ex, ez), true)
        if (attackerId == -1) {
            matchManager.playerScore += 150
        }
        for (bot in bots) {
            if (!bot.active || !bot.alive) continue
            val dx = bot.x - ex; val dz = bot.z - ez; val dy = bot.y - ey
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < radius) {
                val dmg = (1f - d / radius) * 85f
                botAi.notifyBotDamaged(bot, attackerId, attackerTeam, ex, ey, ez, dmg, colliders)
                if (bot.health <= 0f) {
                    matchManager.recordElimination(bot, attackerId, attackerTeam, victimWasPlayer = false)
                }
            }
        }
        if (matchManager.playerAlive) {
            val dx = playerX - ex; val dz = playerZ - ez; val dy = playerY - ey
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < radius) {
                applyPlayerDamage((1f - d / radius) * 50f)
            }
        }
    }

    private fun spawnImpactDustPuff(x: Float, y: Float, z: Float) {
        var spawned = 0
        for (fx in particles) {
            if (!fx.active) {
                fx.active = true
                fx.isSmoke = true
                fx.fxKind = 2
                fx.x = x; fx.y = y; fx.z = z
                fx.vx = (Random.nextFloat() - 0.5f) * 1.4f
                fx.vy = 0.6f + Random.nextFloat() * 1.2f
                fx.vz = (Random.nextFloat() - 0.5f) * 1.4f
                fx.size = 0.34f
                fx.maxLife = 0.75f
                fx.life = 0.75f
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
            // 2 passes ensure corners between adjacent structures never push the player inside either wall
            repeat(2) {
                for (c in colliders) {
                    if (y + 1.85f < c.minY - 0.8f || y > c.maxY - 0.35f) continue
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
            currentSector = TerrainSampler.classifySector(playerX, playerZ),
            playerYawRad = yawRad,
            isAiming = input.aiming,
            isSprinting = input.sprint,
            isCrouching = input.crouching,
            jetFuel = jetFuel,
            playerRespawnTimerSec = if (!matchManager.playerAlive && matchManager.allowsMidMatchRespawn()) matchManager.playerRespawnTimer else 0f,
            hitMarkerAlpha = (hitMarkerTimer / 0.16f).coerceIn(0f, 1f),
            damageFlashAlpha = (damageFlashTimer / 0.25f).coerceIn(0f, 0.55f),
            radarBlips = blips,
            objectiveZones = zoneSnaps,
            timeLabel = atmosphere.timeLabel,
            fps = fps,
            grenadesRemaining = playerGrenades,
            grenadeCooldownProgress = if (playerGrenadeCooldown > 0f) (1f - playerGrenadeCooldown / 4.5f).coerceIn(0f, 1f) else 1f
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
