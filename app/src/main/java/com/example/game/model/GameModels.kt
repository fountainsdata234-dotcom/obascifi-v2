package com.example.game.model

enum class WorldSector(
    val displayName: String,
    val subtitle: String,
    val spawnX: Float,
    val spawnZ: Float,
    val spawnYawDeg: Float
) {
    METROPOLIS("Neo-Metropolis", "Skybridges & Commercial Towers", -20f, -20f, 35f),
    PYRAMID("Heliopolis Vault", "Enterable Mega-Pyramid", 105f, -90f, 225f),
    DESERT("Arid Sector", "Dunes, Outpost & Crash Site", 110f, 125f, 180f),
    INDUSTRIAL("Reactor Complex", "Hangars, Power Cores & Radar", -95f, 100f, 45f)
}

enum class GameMode(
    val displayName: String,
    val subtitle: String,
    val isTeamBased: Boolean,
    val defaultScoreLimit: Int,
    val defaultDurationSec: Int
) {
    TEAM_DEATHMATCH("Team Deathmatch", "Red vs Blue squad combat", true, 25, 240),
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
        reactionDelaySec = 0.72f,
        visionRange = 42f,
        fovDeg = 85f,
        hearingRange = 28f,
        accuracy = 0.42f,
        decisionIntervalSec = 0.65f,
        coverUsageChance = 0.28f,
        flankFrequency = 0.12f,
        searchDurationSec = 6.0f,
        squadCommsRange = 22f,
        aggression = 0.35f,
        healthMultiplier = 0.85f,
        moveSpeed = 5.2f
    ),
    NORMAL(
        displayName = "Normal",
        reactionDelaySec = 0.45f,
        visionRange = 58f,
        fovDeg = 105f,
        hearingRange = 42f,
        accuracy = 0.62f,
        decisionIntervalSec = 0.42f,
        coverUsageChance = 0.55f,
        flankFrequency = 0.28f,
        searchDurationSec = 9.0f,
        squadCommsRange = 40f,
        aggression = 0.55f,
        healthMultiplier = 1.0f,
        moveSpeed = 6.2f
    ),
    HARD(
        displayName = "Hard",
        reactionDelaySec = 0.28f,
        visionRange = 74f,
        fovDeg = 122f,
        hearingRange = 56f,
        accuracy = 0.78f,
        decisionIntervalSec = 0.28f,
        coverUsageChance = 0.78f,
        flankFrequency = 0.48f,
        searchDurationSec = 13.0f,
        squadCommsRange = 62f,
        aggression = 0.74f,
        healthMultiplier = 1.15f,
        moveSpeed = 7.0f
    ),
    EXTREME(
        displayName = "Extreme",
        reactionDelaySec = 0.16f,
        visionRange = 88f,
        fovDeg = 138f,
        hearingRange = 70f,
        accuracy = 0.88f,
        decisionIntervalSec = 0.18f,
        coverUsageChance = 0.92f,
        flankFrequency = 0.68f,
        searchDurationSec = 17.0f,
        squadCommsRange = 85f,
        aggression = 0.88f,
        healthMultiplier = 1.25f,
        moveSpeed = 7.8f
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
    DUSK("Golden Dusk", 0.68f),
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
    )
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
    val radarBlips: List<RadarBlip> = emptyList(),
    val objectiveZones: List<ObjectiveZoneSnapshot> = emptyList(),
    val timeLabel: String = "DUSK",
    val fps: Int = 60,
    val grenadesRemaining: Int = 2,
    val grenadeCooldownProgress: Float = 1f
)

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
    HudElementId.RADAR to HudControlPlacement(0.065f, 0.145f, 1.0f),
    HudElementId.SECTOR_BADGE to HudControlPlacement(0.185f, 0.105f, 1.0f),
    HudElementId.SCOREBOARD to HudControlPlacement(0.500f, 0.095f, 1.0f),
    HudElementId.VITALS to HudControlPlacement(0.825f, 0.095f, 1.0f),
    HudElementId.PAUSE_BUTTON to HudControlPlacement(0.945f, 0.095f, 1.0f),
    HudElementId.JOYSTICK to HudControlPlacement(0.115f, 0.775f, 1.0f),
    HudElementId.WEAPON_BAR to HudControlPlacement(0.810f, 0.610f, 1.0f),
    HudElementId.CROUCH_BUTTON to HudControlPlacement(0.585f, 0.855f, 1.0f),
    HudElementId.GRENADE_BUTTON to HudControlPlacement(0.655f, 0.855f, 1.0f),
    HudElementId.RELOAD_BUTTON to HudControlPlacement(0.725f, 0.855f, 1.0f),
    HudElementId.AIM_BUTTON to HudControlPlacement(0.798f, 0.840f, 1.0f),
    HudElementId.JUMP_BUTTON to HudControlPlacement(0.872f, 0.735f, 1.0f),
    HudElementId.FIRE_BUTTON to HudControlPlacement(0.922f, 0.825f, 1.0f)
)

data class GameSettings(
    val selectedSector: WorldSector = WorldSector.METROPOLIS,
    val gameMode: GameMode = GameMode.TEAM_DEATHMATCH,
    val operativeSkin: OperativeSkin = OperativeSkin.SOLDIER,
    val difficulty: BotDifficulty = BotDifficulty.NORMAL,
    val botCount: Int = 8,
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
