package com.example.game.engine

import com.example.game.model.GameMode
import com.example.game.model.GameSettings
import com.example.game.model.MatchPhase
import com.example.game.model.MatchResultSummary
import com.example.game.model.SquadRole
import com.example.game.model.TeamSide
import com.example.game.model.WeaponType
import com.example.game.model.WorldSector
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class ObjectiveZone(
    val id: String,
    val label: String,
    var x: Float,
    var z: Float,
    val radius: Float = 13f
) {
    var active = false
    var owner = TeamSide.NONE
    var captureTeam = TeamSide.NONE
    var captureProgress = 0f // 0..1
    var contested = false
}

class MatchManager {
    var phase = MatchPhase.MENU
    var mode = GameMode.TEAM_DEATHMATCH
    var sector = WorldSector.METROPOLIS
    var phaseTimer = 0f

    var blueScore = 0
    var redScore = 0
    var roundNumber = 1
    var matchTimeRemainingSec = 240f
    var wave = 1

    var playerTeam = TeamSide.BLUE
    var playerScore = 0
    var playerEliminations = 0
    var playerDeaths = 0
    var playerAlive = true
    var playerLives = 1
    var playerRespawnTimer = 0f

    private var domTickAccum = 0f
    private var kothRotateTimer = 45f
    private var kothSiteIdx = 0
    private var nextWaveTimer = 0f
    private val ffaBotScores = IntArray(14)

    val zones = listOf(
        ObjectiveZone("A", "Zone A · Plaza", -20f, -20f, 13.5f),
        ObjectiveZone("B", "Zone B · Reactor", -115f, 115f, 13.5f),
        ObjectiveZone("C", "Zone C · Pyramid", 145f, -90f, 13.5f)
    )

    private val kothSites = listOf(
        Triple("KOTH", "Control · Plaza", -20f to -20f),
        Triple("KOTH", "Control · Pyramid Gate", 145f to -90f),
        Triple("KOTH", "Control · Desert Outpost", 110f to 125f)
    )

    fun startMatch(
        selectedSector: WorldSector,
        settings: GameSettings,
        bots: Array<BotEntity>,
        navGraph: WorldNavGraph,
        colliders: List<BoxCollider>,
        spawnPlayerAt: (Float, Float, Float) -> Unit,
        skipCountdown: Boolean = false
    ) {
        sector = selectedSector
        mode = settings.gameMode
        blueScore = 0
        redScore = 0
        roundNumber = 1
        wave = 1
        playerScore = 0
        playerEliminations = 0
        playerDeaths = 0
        playerAlive = true
        playerRespawnTimer = 0f
        playerLives = if (mode == GameMode.TEAM_ELIMINATION) 1 else 999
        playerTeam = if (mode == GameMode.FREE_FOR_ALL) TeamSide.NONE else TeamSide.BLUE
        matchTimeRemainingSec = mode.defaultDurationSec.toFloat()
        domTickAccum = 0f
        kothRotateTimer = 45f
        kothSiteIdx = 0
        nextWaveTimer = 0f
        for (i in ffaBotScores.indices) ffaBotScores[i] = 0

        configureZonesForMode()
        setupRoundAndSpawns(settings, bots, navGraph, colliders, spawnPlayerAt)

        if (skipCountdown || mode == GameMode.TRAINING) {
            phase = MatchPhase.ACTIVE_MATCH
            phaseTimer = 0f
        } else {
            phase = MatchPhase.PREPARATION
            phaseTimer = 1.2f
        }
    }

    private fun configureZonesForMode() {
        for (z in zones) {
            z.active = false
            z.owner = TeamSide.NONE
            z.captureTeam = TeamSide.NONE
            z.captureProgress = 0f
            z.contested = false
        }
        when (mode) {
            GameMode.DOMINATION -> {
                zones[0].x = -20f; zones[0].z = -20f; zones[0].active = true
                zones[1].x = -115f; zones[1].z = 115f; zones[1].active = true
                zones[2].x = 145f; zones[2].z = -90f; zones[2].active = true
            }
            GameMode.KING_OF_THE_HILL -> {
                val site = kothSites[kothSiteIdx % kothSites.size]
                zones[0].x = site.third.first
                zones[0].z = site.third.second
                zones[0].active = true
            }
            else -> Unit
        }
    }

    fun setupRoundAndSpawns(
        settings: GameSettings,
        bots: Array<BotEntity>,
        navGraph: WorldNavGraph,
        colliders: List<BoxCollider>,
        spawnPlayerAt: (Float, Float, Float) -> Unit
    ) {
        playerAlive = true
        playerLives = if (mode == GameMode.TEAM_ELIMINATION) 1 else 999
        playerRespawnTimer = 0f

        val (px, pz, pyaw) = computeTeamBaseSpawn(TeamSide.BLUE, sector)
        spawnPlayerAt(px, pz, pyaw)

        val requestedBots = settings.botCount.coerceIn(4, bots.size)
        val diff = settings.difficulty
        val waveCount = if (mode == GameMode.SURVIVAL) min(bots.size, 4 + wave * 2) else requestedBots

        for (i in bots.indices) {
            val b = bots[i]
            b.id = i
            if (i >= waveCount) {
                b.active = false
                b.alive = false
                continue
            }

            b.active = true
            b.alive = true
            b.deathTimer = 0f
            b.respawnTimer = 0f
            b.hasVisualTarget = false
            b.targetId = -2
            b.lkpConfidence = 0f
            b.detectionProgress = 0f
            b.suspicionLevel = 0f
            b.searchTimer = 0f
            b.underAttackTimer = 0f
            b.hasCover = false
            b.pathLen = 0
            b.pathIdx = 0
            b.stationaryTarget = (mode == GameMode.TRAINING && !settings.trainingMovingTargets)

            // Assign team & squad role based on GameMode
            b.team = when (mode) {
                GameMode.FREE_FOR_ALL -> TeamSide.NONE
                GameMode.SURVIVAL -> if (i == 0 && waveCount >= 6) TeamSide.BLUE else TeamSide.RED
                GameMode.TRAINING -> TeamSide.RED
                else -> {
                    // Balanced teams: player is Blue, so slightly fewer Blue bots + full Red squad
                    val blueBotCount = ((waveCount - 1) / 2).coerceAtLeast(1)
                    if (i < blueBotCount) TeamSide.BLUE else TeamSide.RED
                }
            }

            b.role = SquadRole.entries[i % SquadRole.entries.size]
            b.archetype = when {
                mode == GameMode.SURVIVAL && wave >= 3 && i % 4 == 3 -> BotArchetype.HEAVY
                i % 5 == 4 -> BotArchetype.HEAVY
                i % 3 == 1 -> BotArchetype.VANGUARD
                else -> BotArchetype.SCOUT
            }
            b.weapon = when (b.archetype) {
                BotArchetype.SCOUT -> WeaponType.PULSE_CARBINE
                BotArchetype.VANGUARD -> if (i % 2 == 0) WeaponType.PULSE_CARBINE else WeaponType.PLASMA_SCATTER
                BotArchetype.HEAVY -> if (i % 2 == 0) WeaponType.RAIL_LANCE else WeaponType.PULSE_CARBINE
            }

            val baseHp = when (b.archetype) {
                BotArchetype.SCOUT -> 72f
                BotArchetype.VANGUARD -> 105f
                BotArchetype.HEAVY -> 155f
            }
            b.maxHealth = baseHp * diff.healthMultiplier
            b.health = b.maxHealth
            b.ammo = b.weapon.magSize
            b.reloadTimer = 0f
            b.grenadesRemaining = if (diff.aggression > 0.5f) 2 else 1
            b.grenadeCooldown = 4f + (i % 3) * 2.5f

            val (sx, sz) = findSafeSpawn(
                team = b.team,
                slotIndex = i,
                playerX = px,
                playerZ = pz,
                bots = bots,
                navGraph = navGraph,
                colliders = colliders
            )
            b.x = sx
            b.z = sz
            b.y = TerrainSampler.getSupportSurfaceHeight(sx, 10f, sz, colliders)
            b.patrolAnchorX = sx
            b.patrolAnchorZ = sz
            b.patrolTargetX = sx
            b.patrolTargetZ = sz
            b.yawDeg = (atan2(px - sx, pz - sz) * 180f / PI.toFloat())
            b.hitFlash = 0f
            b.decisionTimer = (i % 4) * 0.08f
        }
    }

    fun step(
        dt: Float,
        settings: GameSettings,
        bots: Array<BotEntity>,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        navGraph: WorldNavGraph,
        colliders: List<BoxCollider>,
        spawnPlayerAt: (Float, Float, Float) -> Unit,
        onBetweenWaveHeal: () -> Unit,
        onMatchCompleted: (MatchResultSummary) -> Unit
    ) {
        when (phase) {
            MatchPhase.MENU, MatchPhase.LOADING, MatchPhase.RESULTS -> return
            MatchPhase.PREPARATION -> {
                phaseTimer -= dt
                if (phaseTimer <= 0f) {
                    phase = MatchPhase.COUNTDOWN
                    phaseTimer = 3.0f
                }
                return
            }
            MatchPhase.COUNTDOWN -> {
                phaseTimer -= dt
                if (phaseTimer <= 0f) {
                    phase = MatchPhase.ACTIVE_MATCH
                }
                return
            }
            MatchPhase.ROUND_COMPLETED -> {
                phaseTimer -= dt
                if (phaseTimer <= 0f) {
                    if (blueScore >= mode.defaultScoreLimit || redScore >= mode.defaultScoreLimit) {
                        finishMatch(onMatchCompleted)
                    } else {
                        roundNumber++
                        matchTimeRemainingSec = mode.defaultDurationSec.toFloat()
                        setupRoundAndSpawns(settings, bots, navGraph, colliders, spawnPlayerAt)
                        phase = MatchPhase.PREPARATION
                        phaseTimer = 1.2f
                    }
                }
                return
            }
            MatchPhase.MATCH_COMPLETED -> {
                phaseTimer -= dt
                if (phaseTimer <= 0f) {
                    phase = MatchPhase.RESULTS
                    onMatchCompleted(buildResultSummary())
                }
                return
            }
            MatchPhase.ACTIVE_MATCH -> Unit
        }

        // Player respawn handling
        if (!playerAlive && mode.allowsMidMatchRespawn()) {
            playerRespawnTimer -= dt
            if (playerRespawnTimer <= 0f) {
                playerAlive = true
                val (px, pz, pyaw) = computeTeamBaseSpawn(playerTeam, sector)
                spawnPlayerAt(px, pz, pyaw)
            }
        }

        // Match clock
        if (mode.defaultDurationSec > 0) {
            matchTimeRemainingSec = (matchTimeRemainingSec - dt).coerceAtLeast(0f)
            if (matchTimeRemainingSec <= 0f) {
                if (mode == GameMode.TEAM_ELIMINATION) {
                    resolveEliminationRoundByClock(bots)
                } else {
                    finishMatch(onMatchCompleted)
                }
                return
            }
        }

        // Mode-specific scoring & progression
        when (mode) {
            GameMode.TEAM_DEATHMATCH -> {
                if (blueScore >= mode.defaultScoreLimit || redScore >= mode.defaultScoreLimit) {
                    finishMatch(onMatchCompleted)
                }
            }
            GameMode.FREE_FOR_ALL -> {
                val topBot = ffaBotScores.maxOrNull() ?: 0
                if (playerEliminations >= mode.defaultScoreLimit || topBot >= mode.defaultScoreLimit) {
                    finishMatch(onMatchCompleted)
                }
            }
            GameMode.DOMINATION -> {
                updateObjectiveCaptures(dt, bots, playerX, playerZ)
                domTickAccum += dt
                if (domTickAccum >= 1.8f) {
                    domTickAccum -= 1.8f
                    for (z in zones) {
                        if (!z.active) continue
                        if (z.owner == TeamSide.BLUE) blueScore++
                        else if (z.owner == TeamSide.RED) redScore++
                    }
                    if (blueScore >= mode.defaultScoreLimit || redScore >= mode.defaultScoreLimit) {
                        finishMatch(onMatchCompleted)
                    }
                }
            }
            GameMode.KING_OF_THE_HILL -> {
                updateObjectiveCaptures(dt, bots, playerX, playerZ)
                kothRotateTimer -= dt
                if (kothRotateTimer <= 0f) {
                    kothRotateTimer = 45f
                    kothSiteIdx = (kothSiteIdx + 1) % kothSites.size
                    val nextSite = kothSites[kothSiteIdx]
                    zones[0].x = nextSite.third.first
                    zones[0].z = nextSite.third.second
                    zones[0].owner = TeamSide.NONE
                    zones[0].captureProgress = 0f
                }
                domTickAccum += dt
                if (domTickAccum >= 1.0f) {
                    domTickAccum -= 1.0f
                    val z = zones[0]
                    if (z.active && !z.contested) {
                        if (z.owner == TeamSide.BLUE) blueScore++
                        else if (z.owner == TeamSide.RED) redScore++
                    }
                    if (blueScore >= mode.defaultScoreLimit || redScore >= mode.defaultScoreLimit) {
                        finishMatch(onMatchCompleted)
                    }
                }
            }
            GameMode.TEAM_ELIMINATION -> {
                val blueAlive = (if (playerAlive) 1 else 0) + bots.count { it.active && it.alive && it.team == TeamSide.BLUE }
                val redAlive = bots.count { it.active && it.alive && it.team == TeamSide.RED }
                if (blueAlive == 0 || redAlive == 0) {
                    if (redAlive == 0) blueScore++ else redScore++
                    phase = MatchPhase.ROUND_COMPLETED
                    phaseTimer = 2.4f
                }
            }
            GameMode.SURVIVAL -> {
                if (!playerAlive) {
                    finishMatch(onMatchCompleted)
                    return
                }
                val hostilesAlive = bots.count { it.active && it.alive && it.team == TeamSide.RED }
                if (hostilesAlive == 0) {
                    nextWaveTimer += dt
                    if (nextWaveTimer >= 2.2f) {
                        nextWaveTimer = 0f
                        wave++
                        onBetweenWaveHeal()
                        val count = min(bots.size, 4 + wave * 2)
                        for (i in 0 until count) {
                            val b = bots[i]
                            if (i == 0 && count >= 6) {
                                // Keep allied wingman alive or heal
                                b.team = TeamSide.BLUE
                                b.health = b.maxHealth
                                if (!b.alive) respawnBot(b, playerX, playerZ, bots, navGraph, colliders)
                            } else {
                                b.team = TeamSide.RED
                                b.maxHealth = (75f + (i % 3) * 30f + wave * 8f) * settings.difficulty.healthMultiplier
                                respawnBot(b, playerX, playerZ, bots, navGraph, colliders)
                            }
                        }
                    }
                }
            }
            GameMode.TRAINING -> Unit
        }
    }

    fun recordElimination(victimBot: BotEntity?, killerId: Int, killerTeam: TeamSide, victimWasPlayer: Boolean) {
        if (victimWasPlayer) {
            playerDeaths++
            playerAlive = false
            playerLives = (playerLives - 1).coerceAtLeast(0)
            if (mode == GameMode.TEAM_DEATHMATCH || mode == GameMode.DOMINATION || mode == GameMode.KING_OF_THE_HILL) {
                redScore++
            }
            if (mode.allowsMidMatchRespawn()) {
                playerRespawnTimer = 3.2f
            }
        } else if (victimBot != null) {
            victimBot.alive = false
            victimBot.deathTimer = 0f
            victimBot.respawnTimer = 3.6f

            if (killerId == -1) {
                playerEliminations++
                playerScore += when (victimBot.archetype) {
                    BotArchetype.SCOUT -> 100
                    BotArchetype.VANGUARD -> 150
                    BotArchetype.HEAVY -> 250
                }
            } else if (killerId in ffaBotScores.indices) {
                ffaBotScores[killerId]++
            }

            if (mode == GameMode.TEAM_DEATHMATCH || mode == GameMode.DOMINATION || mode == GameMode.KING_OF_THE_HILL) {
                if (killerTeam == TeamSide.BLUE) blueScore++
                else if (killerTeam == TeamSide.RED) redScore++
            }
        }
    }

    fun respawnBot(
        bot: BotEntity,
        playerX: Float,
        playerZ: Float,
        bots: Array<BotEntity>,
        navGraph: WorldNavGraph,
        colliders: List<BoxCollider>
    ) {
        val (sx, sz) = findSafeSpawn(bot.team, bot.id, playerX, playerZ, bots, navGraph, colliders)
        bot.alive = true
        bot.x = sx
        bot.z = sz
        bot.y = TerrainSampler.getSupportSurfaceHeight(sx, 10f, sz, colliders)
        bot.isMoving = false
        bot.health = bot.maxHealth
        bot.ammo = bot.weapon.magSize
        bot.reloadTimer = 0f
        bot.hasVisualTarget = false
        bot.targetId = -2
        bot.lkpConfidence = 0f
        bot.detectionProgress = 0f
        bot.suspicionLevel = 0f
        bot.searchTimer = 0f
        bot.underAttackTimer = 0f
        bot.pathLen = 0
        bot.pathIdx = 0
        bot.deathTimer = 0f
    }

    fun allowsMidMatchRespawn(): Boolean = mode.allowsMidMatchRespawn()

    private fun GameMode.allowsMidMatchRespawn(): Boolean =
        this != GameMode.TEAM_ELIMINATION && this != GameMode.SURVIVAL

    private fun updateObjectiveCaptures(dt: Float, bots: Array<BotEntity>, playerX: Float, playerZ: Float) {
        for (z in zones) {
            if (!z.active) continue
            val rSq = z.radius * z.radius
            var blueIn = 0
            var redIn = 0
            if (playerAlive) {
                val dx = playerX - z.x
                val dz = playerZ - z.z
                if (dx * dx + dz * dz <= rSq) blueIn++
            }
            for (b in bots) {
                if (!b.active || !b.alive) continue
                val dx = b.x - z.x
                val dz = b.z - z.z
                if (dx * dx + dz * dz <= rSq) {
                    if (b.team == TeamSide.BLUE) blueIn++
                    else if (b.team == TeamSide.RED) redIn++
                }
            }

            z.contested = blueIn > 0 && redIn > 0
            if (z.contested || (blueIn == 0 && redIn == 0)) continue

            val dominant = if (blueIn > redIn) TeamSide.BLUE else TeamSide.RED
            val strength = kotlin.math.abs(blueIn - redIn).coerceIn(1, 3)
            if (z.owner == dominant) {
                z.captureProgress = 1f
            } else {
                z.captureTeam = dominant
                z.captureProgress += dt * (0.28f + strength * 0.12f)
                if (z.captureProgress >= 1f) {
                    z.owner = dominant
                    z.captureProgress = 1f
                }
            }
        }
    }

    private fun resolveEliminationRoundByClock(bots: Array<BotEntity>) {
        val blueAlive = (if (playerAlive) 1 else 0) + bots.count { it.active && it.alive && it.team == TeamSide.BLUE }
        val redAlive = bots.count { it.active && it.alive && it.team == TeamSide.RED }
        if (blueAlive >= redAlive) blueScore++ else redScore++
        phase = MatchPhase.ROUND_COMPLETED
        phaseTimer = 2.4f
    }

    private fun finishMatch(onMatchCompleted: (MatchResultSummary) -> Unit) {
        phase = MatchPhase.MATCH_COMPLETED
        phaseTimer = 1.0f
        onMatchCompleted(buildResultSummary())
    }

    fun buildResultSummary(): MatchResultSummary {
        val (winner, victory) = when (mode) {
            GameMode.FREE_FOR_ALL -> {
                val topBot = ffaBotScores.maxOrNull() ?: 0
                if (playerEliminations >= topBot) "OPERATIVE VICTORY" to true
                else "HOSTILE UNIT LEADS" to false
            }
            GameMode.SURVIVAL -> {
                val cleared = (wave - 1).coerceAtLeast(0)
                "SURVIVED $cleared WAVES" to (wave >= 3)
            }
            GameMode.TRAINING -> "TRAINING COMPLETE" to true
            else -> {
                when {
                    blueScore > redScore -> "BLUE SQUAD VICTORY" to true
                    redScore > blueScore -> "RED SQUAD VICTORY" to false
                    else -> "TACTICAL DRAW" to (playerEliminations >= playerDeaths)
                }
            }
        }
        return MatchResultSummary(
            mode = mode,
            winnerLabel = winner,
            blueScore = blueScore,
            redScore = redScore,
            playerScore = playerScore,
            playerEliminations = playerEliminations,
            playerDeaths = playerDeaths,
            wavesCleared = (wave - 1).coerceAtLeast(0),
            playerVictory = victory
        )
    }

    private fun computeTeamBaseSpawn(team: TeamSide, sector: WorldSector): Triple<Float, Float, Float> {
        return when (team) {
            TeamSide.BLUE, TeamSide.NONE -> Triple(sector.spawnX, sector.spawnZ, sector.spawnYawDeg)
            TeamSide.RED -> {
                val (rx, rz) = when (sector) {
                    WorldSector.METROPOLIS -> 34f to -54f
                    WorldSector.PYRAMID -> 158f to -142f
                    WorldSector.DESERT -> 165f to 165f
                    WorldSector.INDUSTRIAL -> -162f to 158f
                }
                val yaw = atan2(sector.spawnX - rx, sector.spawnZ - rz) * 180f / PI.toFloat()
                Triple(rx, rz, yaw)
            }
        }
    }

    private fun findSafeSpawn(
        team: TeamSide,
        slotIndex: Int,
        playerX: Float,
        playerZ: Float,
        bots: Array<BotEntity>,
        navGraph: WorldNavGraph,
        colliders: List<BoxCollider>
    ): Pair<Float, Float> {
        val base = computeTeamBaseSpawn(if (team == TeamSide.NONE) TeamSide.RED else team, sector)
        for (attempt in 0 until 10) {
            val angle = (slotIndex * 1.15f + attempt * 0.72f)
            val rad = if (team == TeamSide.NONE) (42f + (slotIndex % 4) * 16f) else (12f + (slotIndex % 4) * 7f + attempt * 3f)
            val cx = (base.first + cos(angle) * rad).coerceIn(-195f, 195f)
            val cz = (base.second + sin(angle) * rad).coerceIn(-195f, 195f)
            if (!navGraph.isWalkableWorld(cx, cz)) continue

            // Keep safe clearance from hostiles
            var minHostileDistSq = 1e9f
            if (team != TeamSide.BLUE) {
                val dSq = (cx - playerX) * (cx - playerX) + (cz - playerZ) * (cz - playerZ)
                minHostileDistSq = min(minHostileDistSq, dSq)
            }
            for (other in bots) {
                if (!other.active || !other.alive) continue
                if (team == TeamSide.NONE || other.team != team) {
                    val dSq = (cx - other.x) * (cx - other.x) + (cz - other.z) * (cz - other.z)
                    minHostileDistSq = min(minHostileDistSq, dSq)
                }
            }
            if (minHostileDistSq > 26f * 26f || attempt >= 7) {
                return nudgeOutOfColliders(cx, cz, colliders)
            }
        }
        return nudgeOutOfColliders(base.first, base.second, colliders)
    }

    private fun nudgeOutOfColliders(x: Float, z: Float, colliders: List<BoxCollider>): Pair<Float, Float> {
        var rx = x; var rz = z
        val gy = TerrainSampler.getGroundHeight(rx, rz)
        for (c in colliders) {
            if (gy + 1.8f < c.minY || gy > c.maxY - 0.3f) continue
            if (rx in (c.minX - 1f)..(c.maxX + 1f) && rz in (c.minZ - 1f)..(c.maxZ + 1f)) {
                rx = c.maxX + 1.8f
                rz = c.maxZ + 1.8f
            }
        }
        return rx.coerceIn(-205f, 205f) to rz.coerceIn(-205f, 205f)
    }
}
