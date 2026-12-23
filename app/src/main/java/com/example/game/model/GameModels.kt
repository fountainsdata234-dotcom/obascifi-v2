package com.example.game.model

enum class WorldSector(
    val displayName: String,
    val subtitle: String,
    val spawnX: Float,
    val spawnZ: Float,
    val spawnYawDeg: Float
) {
    METROPOLIS("Neo-Metropolis", "Skybridges, Towers & Traffic", -96f, 0f, 90f),
    MEGA_LAB("Apex Mega Lab", "Wide Multi-Bay Research Facility", 132f, -132f, 135f),
    ABANDONED_INDUSTRY("Rustbelt Foundry", "Overgrown Abandoned Industry", -132f, 132f, 315f),
    WOODEN_VILLAGE("Timbervale Hollow", "Woodland Valley & Timber Village", 132f, 132f, 45f)
}

enum class GameMode(
    val displayName: String,
    val subtitle: String,
    val isTeamBased: Boolean,
    val defaultScoreLimit: Int,
    val defaultDurationSec: Int
) {
    TEAM_DEATHMATCH("Team Deathmatch", "Red vs Blue squad combat", true, 25, 240),
    BATTLE_ROYALE("Battle Royale", "Last operative standing · shrinking zone", false, 1, 360),
    FREE_FOR_ALL("Free-For-All", "Every unit for themselves", false, 18, 240),
    DOMINATION("Domination", "Capture & hold 3 strategic zones", true, 150, 300),
    KING_OF_THE_HILL("King of the Hill", "Occupy & defend the control zone", true, 120, 240),
    TEAM_ELIMINATION("Team Elimination", "1 life per round, best of 5", true, 3, 120),
    SURVIVAL("Survival", "Escalating hostile waves", true, 10, 0),
    TRAINING("Training", "Safe combat & movement practice", true, 0, 0)
}

enum class BotDifficulty(
    val displayName: String,
    val reactionDelaySec: Float,
    val visionRange: Float,
    val fovDeg: Float,
    val hearingRange: Float,
    val accuracy: Float,
    val decisionIntervalSec: Float,
    val coverUsageChance: Float,
    val flankFrequency: Float,
    val searchDurationSec: Float,
    val squadCommsRange: Float,
    val aggression: Float,
    val healthMultiplier: Float,
    val moveSpeed: Float
) {
    EASY(
        displayName = "Easy",
        reactionDelaySec = 0.85f,
        visionRange = 42f,
        fovDeg = 82f,
        hearingRange = 36f,
        accuracy = 0.42f,
        decisionIntervalSec = 0.68f,
        coverUsageChance = 0.22f,
        flankFrequency = 0.10f,
        searchDurationSec = 6.0f,
        squadCommsRange = 22f,
        aggression = 0.35f,
        healthMultiplier = 1.0f,
        moveSpeed = 5.8f
    ),
    NORMAL(
        displayName = "Normal",
        reactionDelaySec = 0.46f,
        visionRange = 60f,
        fovDeg = 108f,
        hearingRange = 54f,
        accuracy = 0.60f,
        decisionIntervalSec = 0.40f,
        coverUsageChance = 0.56f,
        flankFrequency = 0.32f,
        searchDurationSec = 10.0f,
        squadCommsRange = 45f,
        aggression = 0.58f,
        healthMultiplier = 1.0f,
        moveSpeed = 6.8f
    ),
    HARD(
        displayName = "Hard",
        reactionDelaySec = 0.24f,
        visionRange = 76f,
        fovDeg = 128f,
        hearingRange = 72f,
        accuracy = 0.74f,
        decisionIntervalSec = 0.24f,
        coverUsageChance = 0.82f,
        flankFrequency = 0.56f,
        searchDurationSec = 14.0f,
        squadCommsRange = 70f,
        aggression = 0.78f,
        healthMultiplier = 1.0f,
        moveSpeed = 7.6f
    ),
    EXTREME(
        displayName = "Extreme",
        reactionDelaySec = 0.12f,
        visionRange = 92f,
        fovDeg = 144f,
        hearingRange = 90f,
        accuracy = 0.84f,
        decisionIntervalSec = 0.15f,
        coverUsageChance = 0.96f,
        flankFrequency = 0.80f,
        searchDurationSec = 18.0f,
        squadCommsRange = 95f,
        aggression = 0.92f,
        healthMultiplier = 1.0f,
        moveSpeed = 8.4f
    )
}

enum class BotAiState {
    IDLE,
    PATROL,
    SUSPICIOUS,
    INVESTIGATE,
    ALERT,
    COMBAT,
    SEARCH,
    FLANK,
    RETREAT,
    REGROUP,
    DEAD
}

enum class SquadRole {
    ASSAULT,
    DEFENDER,
    SCOUT,
    SUPPORT,
    FLANKER
}

enum class TeamSide(val displayName: String) {
    BLUE("Blue"),
    RED("Red"),
    NONE("Solo")
}

enum class MatchPhase {
    MENU,
    LOADING,
    PREPARATION,
    COUNTDOWN,
    ACTIVE_MATCH,
    ROUND_COMPLETED,
    MATCH_COMPLETED,
    RESULTS
}

enum class GraphicsQuality(
    val displayName: String,
    val renderScale: Float,
    val drawDistance: Float,
    val detailDistance: Float,
    val particleDensity: Float
) {
    PERFORMANCE("Performance", 0.75f, 230f, 120f, 0.45f),
    BALANCED("Balanced", 0.90f, 310f, 175f, 0.75f),
    HIGH("High", 1.0f, 420f, 240f, 1.0f)
}

enum class WeatherMode(val displayName: String) {
    CLEAR("Clear"),
    STORM("Ion Storm"),
    SANDSTORM("Sandstorm")
}

enum class TimePreset(val displayName: String, val normalizedTime: Float?) {
    AUTO("Dynamic Cycle", null),
    DAY("Solar Noon", 0.30f),
    DUSK("Golden Dusk", 0.485f),
    NIGHT("Night Neon", 0.90f)
}

enum class WeaponType(
    val displayName: String,
    val shortCode: String,
    val damage: Float,
    val fireIntervalSec: Float,
    val magSize: Int,
    val reloadSec: Float,
    val projectileSpeed: Float,
    val pellets: Int,
    val spreadRad: Float,
    val idealMinRange: Float,
    val idealMaxRange: Float,
    val colorR: Float,
    val colorG: Float,
    val colorB: Float
) {
    PULSE_CARBINE(
        displayName = "VX-9 Pulse Carbine",
        shortCode = "PULSE",
        damage = 22f,
        fireIntervalSec = 0.12f,
        magSize = 32,
        reloadSec = 1.35f,
        projectileSpeed = 125f,
        pellets = 1,
        spreadRad = 0.014f,
        idealMinRange = 10f,
        idealMaxRange = 55f,
        colorR = 0.18f,
        colorG = 0.92f,
        colorB = 1.0f
    ),
    PLASMA_SCATTER(
        displayName = "K-4 Plasma Scatter",
        shortCode = "SCATTER",
        damage = 14f,
        fireIntervalSec = 0.55f,
        magSize = 8,
        reloadSec = 1.65f,
        projectileSpeed = 95f,
        pellets = 5,
        spreadRad = 0.075f,
        idealMinRange = 0f,
        idealMaxRange = 20f,
        colorR = 1.0f,
        colorG = 0.58f,
        colorB = 0.15f
    ),
    RAIL_LANCE(
        displayName = "LR-2 Rail Lance",
        shortCode = "RAIL",
        damage = 78f,
        fireIntervalSec = 0.85f,
        magSize = 6,
        reloadSec = 1.9f,
        projectileSpeed = 195f,
        pellets = 1,
        spreadRad = 0.002f,
        idealMinRange = 35f,
        idealMaxRange = 95f,
        colorR = 0.45f,
        colorG = 1.0f,
        colorB = 0.65f
    ),
    PHOTON_LASER(
        displayName = "PX-7 Photon Laser",
        shortCode = "LASER",
        damage = 19f,
        fireIntervalSec = 0.09f,
        magSize = 42,
        reloadSec = 1.25f,
        projectileSpeed = 235f,
        pellets = 1,
        spreadRad = 0.003f,
        idealMinRange = 18f,
        idealMaxRange = 85f,
        colorR = 1.0f,
        colorG = 0.24f,
        colorB = 0.82f
    ),
    CRYO_SMG(
        displayName = "V-6 Cryo Shredder",
        shortCode = "CRYO",
        damage = 15f,
        fireIntervalSec = 0.075f,
        magSize = 48,
        reloadSec = 1.15f,
        projectileSpeed = 135f,
        pellets = 1,
        spreadRad = 0.032f,
        idealMinRange = 4f,
        idealMaxRange = 34f,
        colorR = 0.34f,
        colorG = 0.90f,
        colorB = 1.0f
    ),
    NOVA_REPEATER(
        displayName = "S-9 Nova Beam",
        shortCode = "NOVA",
        damage = 46f,
        fireIntervalSec = 0.38f,
        magSize = 14,
        reloadSec = 1.75f,
        projectileSpeed = 175f,
        pellets = 1,
        spreadRad = 0.006f,
        idealMinRange = 16f,
        idealMaxRange = 72f,
        colorR = 1.0f,
        colorG = 0.82f,
        colorB = 0.22f
    )
}

enum class PickupType(val displayName: String) {
    HEALTH("HEALTH PACK"),
    GRENADE("PLASMA GRENADE"),
    AMMO("AMMO CELL")
}

enum class OperativeSkin(val displayName: String, val assetFile: String) {
    CYBER("Cyber Vanguard", "models/cyber_char.glb"),
    SOLDIER("Tactical Ranger", "models/soldier.glb")
}

enum class GameScreenState {
    DEPLOY,
    PLAYING,
    PAUSED,
    RESULTS
}

data class ObjectiveZoneSnapshot(
    val id: String,
    val label: String,
    val relX: Float,
    val relZ: Float,
    val owner: TeamSide,
    val contested: Boolean,
    val progress: Float
)

data class RadarBlip(
    val relX: Float,
    val relZ: Float,
    val team: TeamSide
)

data class TargetMarkerBlip(
    val screenX: Float,
    val screenY: Float,
    val hpFraction: Float,
    val isEnemy: Boolean,
    val label: String,
    val distanceMeters: Int,
    val locked: Boolean = false
)

data class MatchResultSummary(
    val mode: GameMode,
    val winnerLabel: String,
    val blueScore: Int,
    val redScore: Int,
    val playerScore: Int,
    val playerEliminations: Int,
    val playerDeaths: Int,
    val wavesCleared: Int,
    val playerVictory: Boolean
)

data class HudState(
    val matchPhase: MatchPhase = MatchPhase.MENU,
    val gameMode: GameMode = GameMode.TEAM_DEATHMATCH,
    val countdownSec: Int = 0,
    val matchTimeRemainingSec: Int = 0,
    val roundNumber: Int = 1,
    val blueScore: Int = 0,
    val redScore: Int = 0,
    val scoreLimit: Int = 25,
    val playerLives: Int = 1,
    val health: Float = 100f,
    val maxHealth: Float = 100f,
    val shield: Float = 100f,
    val maxShield: Float = 100f,
    val ammo: Int = 32,
    val maxAmmo: Int = 32,
    val isReloading: Boolean = false,
    val reloadProgress: Float = 0f,
    val currentWeapon: WeaponType = WeaponType.PULSE_CARBINE,
    val score: Int = 0,
    val eliminations: Int = 0,
    val deaths: Int = 0,
    val wave: Int = 1,
    val activeEnemiesCount: Int = 0,
    val currentSector: WorldSector = WorldSector.METROPOLIS,
    val playerYawRad: Float = 0f,
    val isAiming: Boolean = false,
    val isSprinting: Boolean = false,
    val isCrouching: Boolean = false,
    val jetFuel: Float = 1f,
    val playerRespawnTimerSec: Float = 0f,
    val hitMarkerAlpha: Float = 0f,
    val damageFlashAlpha: Float = 0f,
    val hasAimAssistLock: Boolean = false,
    val radarBlips: List<RadarBlip> = emptyList(),
    val targetMarkers: List<TargetMarkerBlip> = emptyList(),
    val objectiveZones: List<ObjectiveZoneSnapshot> = emptyList(),
    val timeLabel: String = "DUSK",
    val fps: Int = 60,
    val grenadesRemaining: Int = 2,
    val grenadeCooldownProgress: Float = 1f,
    val brActive: Boolean = false,
    val brAliveCount: Int = 0,
    val brZonePhase: Int = 1,
    val brOutsideZone: Boolean = false,
    val brZoneRelX: Float = 0f,
    val brZoneRelZ: Float = 0f,
    val brZoneRelRadius: Float = 1f,
    val interactionNotice: String = "",
    val deployTransitionPhase: DeployTransitionPhase = DeployTransitionPhase.IDLE,
    val deployTransitionProgress: Float = 0f
)

enum class DeployTransitionPhase {
    IDLE,
    DOOR_OPENING,
    EYE_CLOSING,
    EYE_OPENING
}

enum class LobbyZoneFocus(val displayName: String) {
    OPERATIVE("Operative"),
    ARMORY("Weapons Lab"),
    GARAGE("Vehicle Bay"),
    HELIPAD("Helipad")
}

enum class HudElementId(val label: String) {
    RADAR("Radar"),
    SECTOR_BADGE("Sector"),
    SCOREBOARD("Scoreboard"),
    VITALS("Health / Shield"),
    PAUSE_BUTTON("Pause"),
    JOYSTICK("Joystick"),
    WEAPON_BAR("Weapons & Ammo"),
    CROUCH_BUTTON("Crouch"),
    GRENADE_BUTTON("Grenade"),
    RELOAD_BUTTON("Reload"),
    AIM_BUTTON("Aim"),
    JUMP_BUTTON("Jump / Jet"),
    FIRE_BUTTON("Fire")
}

data class HudControlPlacement(
    val normX: Float,
    val normY: Float,
    val scale: Float = 1.0f
)

fun defaultHudLayout(): Map<HudElementId, HudControlPlacement> = mapOf(
    HudElementId.RADAR to HudControlPlacement(0.068f, 0.145f, 1.0f),
    HudElementId.SECTOR_BADGE to HudControlPlacement(0.205f, 0.105f, 1.0f),
    HudElementId.SCOREBOARD to HudControlPlacement(0.500f, 0.095f, 1.0f),
    HudElementId.VITALS to HudControlPlacement(0.815f, 0.095f, 1.0f),
    HudElementId.PAUSE_BUTTON to HudControlPlacement(0.945f, 0.095f, 1.0f),
    HudElementId.JOYSTICK to HudControlPlacement(0.125f, 0.745f, 1.0f),
    HudElementId.WEAPON_BAR to HudControlPlacement(0.440f, 0.895f, 1.0f),
    HudElementId.CROUCH_BUTTON to HudControlPlacement(0.690f, 0.875f, 1.0f),
    HudElementId.GRENADE_BUTTON to HudControlPlacement(0.720f, 0.695f, 1.0f),
    HudElementId.RELOAD_BUTTON to HudControlPlacement(0.815f, 0.610f, 1.0f),
    HudElementId.AIM_BUTTON to HudControlPlacement(0.790f, 0.820f, 1.0f),
    HudElementId.JUMP_BUTTON to HudControlPlacement(0.915f, 0.500f, 1.0f),
    HudElementId.FIRE_BUTTON to HudControlPlacement(0.905f, 0.765f, 1.0f)
)

data class GameSettings(
    val selectedSector: WorldSector = WorldSector.METROPOLIS,
    val gameMode: GameMode = GameMode.TEAM_DEATHMATCH,
    val operativeSkin: OperativeSkin = OperativeSkin.SOLDIER,
    val difficulty: BotDifficulty = BotDifficulty.NORMAL,
    val botCount: Int = 8,
    val matchDurationMin: Int = 5,
    val trainingMovingTargets: Boolean = true,
    val quality: GraphicsQuality = GraphicsQuality.BALANCED,
    val timePreset: TimePreset = TimePreset.DUSK,
    val weatherMode: WeatherMode = WeatherMode.CLEAR,
    val lookSensitivity: Float = 1.0f,
    val invertY: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val sfxVolume: Float = 0.85f,
    val bestScore: Int = 0,
    val hudLayout: Map<HudElementId, HudControlPlacement> = defaultHudLayout()
)
