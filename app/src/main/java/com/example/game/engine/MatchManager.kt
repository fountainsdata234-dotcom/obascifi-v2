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
    var label: String,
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
    private var configuredDurationSec = 240
    var matchTimeRemainingSec = 240f
    var wave = 1

    var playerTeam = TeamSide.BLUE
    var playerScore = 0
    var playerEliminations = 0
    var playerDeaths = 0
    var playerAlive = true
    var playerLives = 1
    var playerRespawnTimer = 0f
    var onPlayerRespawnBlink: (() -> Unit)? = null

    private var domTickAccum = 0f
    private var kothRotateTimer = 45f
    private var kothSiteIdx = 0
    private var nextWaveTimer = 0f
    private val ffaBotScores = IntArray(14)

    // Battle Royale shrinking safe-zone state
    var zoneCenterX = 0f
    var zoneCenterZ = 0f
    var zoneRadius = 90f
    var zoneTargetRadius = 60f
    var zoneInitialRadius = 90f
    var zonePhase = 1
    var zonePhaseTimer = 0f
    private var zoneDamageAccum = 0f

    fun isOutsideZone(x: Float, z: Float): Boolean {
        if (mode != GameMode.BATTLE_ROYALE) return false
        val dx = x - zoneCenterX
        val dz = z - zoneCenterZ
        return dx * dx + dz * dz > zoneRadius * zoneRadius
    }

    fun getBattleRoyaleAliveCount(bots: Array<BotEntity>): Int {
        val botsAlive = bots.count { it.active && it.alive }
        return botsAlive + if (playerAlive) 1 else 0
    }

    val zones = listOf(
        ObjectiveZone("A", "Zone A · Plaza", -20f, -20f, 13.5f),
        ObjectiveZone("B", "Zone B · Civic Ave", 48f, -48f, 13.5f),
        ObjectiveZone("C", "Zone C · South Junction", -48f, 48f, 13.5f)
    )

    private fun kothSitesForSector(s: WorldSector): List<Triple<String, Float, Float>> = when (s) {
        WorldSector.METROPOLIS -> listOf(
            Triple("Control · Plaza", -20f, -20f),
            Triple("Control · North Ave", 0f, -48f),
            Triple("Control · West Cross", -48f, 0f)
        )
        WorldSector.MEGA_LAB -> listOf(
            Triple("Control · Core Atrium", WorldConstants.LAB_FACILITY_CX, WorldConstants.LAB_FACILITY_CZ),
            Triple("Control · West Bio-Wing", WorldConstants.LAB_FACILITY_CX - 34f, WorldConstants.LAB_FACILITY_CZ),
            Triple("Control · East Reactor Wing", WorldConstants.LAB_FACILITY_CX + 34f, WorldConstants.LAB_FACILITY_CZ)
        )
        WorldSector.ABANDONED_INDUSTRY -> listOf(
            Triple("Control · Foundry Yard", WorldConstants.INDUSTRY_CX, WorldConstants.INDUSTRY_CZ),
            Triple("Control · West Loading Bay", WorldConstants.INDUSTRY_CX - 34f, WorldConstants.INDUSTRY_CZ),
            Triple("Control · East Convoy Yard", WorldConstants.INDUSTRY_CX + 34f, WorldConstants.INDUSTRY_CZ)
        )
        WorldSector.WOODEN_VILLAGE -> listOf(
            Triple("Control · Village Commons", WorldConstants.VILLAGE_CX, WorldConstants.VILLAGE_CZ),
            Triple("Control · North Lane", WorldConstants.VILLAGE_CX, WorldConstants.VILLAGE_CZ - 34f),
            Triple("Control · South Orchard", WorldConstants.VILLAGE_CX, WorldConstants.VILLAGE_CZ + 34f)
        )
    }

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
        playerLives = if (mode == GameMode.TEAM_ELIMINATION || mode == GameMode.BATTLE_ROYALE) 1 else 999
        playerTeam = if (mode == GameMode.FREE_FOR_ALL || mode == GameMode.BATTLE_ROYALE) TeamSide.NONE else TeamSide.BLUE
        configuredDurationSec = when {
            mode.defaultDurationSec <= 0 -> 0
            mode == GameMode.TEAM_ELIMINATION -> (settings.matchDurationMin * 30).coerceIn(90, 600)
            else -> (settings.matchDurationMin * 60).coerceIn(120, 1200)
        }
        matchTimeRemainingSec = configuredDurationSec.toFloat()
        domTickAccum = 0f
        kothRotateTimer = 45f
        kothSiteIdx = 0
        nextWaveTimer = 0f
        for (i in ffaBotScores.indices) ffaBotScores[i] = 0

        val b = WorldConstants.boundsFor(sector)
        zoneCenterX = b.centerX
        zoneCenterZ = b.centerZ
        zoneInitialRadius = b.minHalfSpan * 0.96f
        zoneRadius = zoneInitialRadius
        zoneTargetRadius = zoneInitialRadius * 0.65f
        zonePhase = 1
        zonePhaseTimer = 18f
        zoneDamageAccum = 0f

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
                when (sector) {
                    WorldSector.METROPOLIS -> {
                        zones[0].label = "Zone A · Plaza"; zones[0].x = -20f; zones[0].z = -20f
                        zones[1].label = "Zone B · Civic Ave"; zones[1].x = 48f; zones[1].z = -48f
                        zones[2].label = "Zone C · South Junction"; zones[2].x = -48f; zones[2].z = 48f
                    }
                    WorldSector.MEGA_LAB -> {
                        val lx = WorldConstants.LAB_FACILITY_CX
                        val lz = WorldConstants.LAB_FACILITY_CZ
                        zones[0].label = "Zone A · Core Atrium"; zones[0].x = lx; zones[0].z = lz
                        zones[1].label = "Zone B · West Containment"; zones[1].x = lx - 38f; zones[1].z = lz - 28f
                        zones[2].label = "Zone C · East Cryo Wing"; zones[2].x = lx + 38f; zones[2].z = lz + 28f
                    }
                    WorldSector.ABANDONED_INDUSTRY -> {
                        val ix = WorldConstants.INDUSTRY_CX
                        val iz = WorldConstants.INDUSTRY_CZ
                        zones[0].label = "Zone A · Foundry Yard"; zones[0].x = ix; zones[0].z = iz
                        zones[1].label = "Zone B · North Silo Row"; zones[1].x = ix - 36f; zones[1].z = iz - 32f
                        zones[2].label = "Zone C · Cargo Apron"; zones[2].x = ix + 36f; zones[2].z = iz + 32f
                    }
                    WorldSector.WOODEN_VILLAGE -> {
                        val vx = WorldConstants.VILLAGE_CX
                        val vz = WorldConstants.VILLAGE_CZ
                        zones[0].label = "Zone A · Crossroads"; zones[0].x = vx; zones[0].z = vz
                        zones[1].label = "Zone B · West Mill"; zones[1].x = vx - 34f; zones[1].z = vz + 26f
                        zones[2].label = "Zone C · East Timber"; zones[2].x = vx + 34f; zones[2].z = vz - 26f
                    }
                }
                zones.forEach { it.active = true }
            }
            GameMode.KING_OF_THE_HILL -> {
                val sites = kothSitesForSector(sector)
                val site = sites[kothSiteIdx % sites.size]
                zones[0].label = site.first
                zones[0].x = site.second
                zones[0].z = site.third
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

        val requestedBots = if (mode == GameMode.BATTLE_ROYALE) {
            bots.size.coerceAtMost(maxOf(settings.botCount, 12))
        } else {
            settings.botCount.coerceIn(4, bots.size)
        }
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
                GameMode.FREE_FOR_ALL, GameMode.BATTLE_ROYALE -> TeamSide.NONE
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
            b.knockVx = 0f
            b.knockVy = 0f
            b.knockVz = 0f
            b.staggerTimer = 0f
            b.idleTimer = 0f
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
        onZoneDamagePlayer: (Float) -> Unit = {},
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
                        matchTimeRemainingSec = configuredDurationSec.toFloat()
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

        // Player respawn handling: recover after medkit scan completes, blink, and deploy at a RANDOMIZED safe spot
        if (!playerAlive && mode.allowsMidMatchRespawn()) {
            playerRespawnTimer -= dt
            if (playerRespawnTimer <= 0f) {
                playerAlive = true
                val (px, pz, pyaw) = findRandomSafePlayerRespawn(bots, colliders)
                spawnPlayerAt(px, pz, pyaw)
                onPlayerRespawnBlink?.invoke()
            }
        }

        // Match clock
        if (configuredDurationSec > 0) {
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
            GameMode.BATTLE_ROYALE -> {
                stepBattleRoyaleZone(dt, bots, playerX, playerZ, onZoneDamagePlayer)
                val opponentsAlive = bots.count { it.active && it.alive }
                if (!playerAlive || opponentsAlive == 0) {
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
                    val sites = kothSitesForSector(sector)
                    kothSiteIdx = (kothSiteIdx + 1) % sites.size
                    val nextSite = sites[kothSiteIdx]
                    zones[0].label = nextSite.first
                    zones[0].x = nextSite.second
                    zones[0].z = nextSite.third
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
                playerRespawnTimer = 3.6f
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
        bot.knockVx = 0f
        bot.knockVy = 0f
        bot.knockVz = 0f
        bot.staggerTimer = 0f
        bot.idleTimer = 0f
    }

    fun allowsMidMatchRespawn(): Boolean = mode.allowsMidMatchRespawn()

    private fun stepBattleRoyaleZone(
        dt: Float,
        bots: Array<BotEntity>,
        playerX: Float,
        playerZ: Float,
        onZoneDamagePlayer: (Float) -> Unit
    ) {
        val b = WorldConstants.boundsFor(sector)
        if (zonePhaseTimer > 0f) {
            zonePhaseTimer -= dt
        } else {
            val shrinkRate = (2.4f + zonePhase * 0.65f) * dt
            if (zoneRadius > zoneTargetRadius) {
                zoneRadius = (zoneRadius - shrinkRate).coerceAtLeast(zoneTargetRadius)
            } else if (zonePhase < 4) {
                zonePhase++
                val nextFrac = when (zonePhase) {
                    2 -> 0.42f
                    3 -> 0.24f
                    else -> 0.14f
                }
                zoneTargetRadius = (b.minHalfSpan * nextFrac).coerceAtLeast(11f)
                zonePhaseTimer = 14f
            }
        }

        // Apply escalating storm damage every 0.75s to units outside the glowing energy wall
        zoneDamageAccum += dt
        if (zoneDamageAccum >= 0.75f) {
            zoneDamageAccum -= 0.75f
            val stormDmg = 2.8f + zonePhase * 1.6f
            if (playerAlive && isOutsideZone(playerX, playerZ)) {
                onZoneDamagePlayer(stormDmg)
            }
            for (bot in bots) {
                if (!bot.active || !bot.alive) continue
                if (isOutsideZone(bot.x, bot.z)) {
                    bot.health = (bot.health - stormDmg * 0.85f).coerceAtLeast(0f)
                    bot.hitFlash = 0.6f
                    if (bot.health <= 0f) {
                        recordElimination(bot, killerId = -99, killerTeam = TeamSide.NONE, victimWasPlayer = false)
                    }
                }
            }
        }
    }

    private fun GameMode.allowsMidMatchRespawn(): Boolean =
        this != GameMode.TEAM_ELIMINATION && this != GameMode.SURVIVAL && this != GameMode.BATTLE_ROYALE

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
        when {
            blueAlive > redAlive -> blueScore++
            redAlive > blueAlive -> redScore++
            else -> {
                val blueHp = bots.filter { it.active && it.alive && it.team == TeamSide.BLUE }.sumOf { it.health.toDouble() } +
                    if (playerAlive) 100.0 else 0.0
                val redHp = bots.filter { it.active && it.alive && it.team == TeamSide.RED }.sumOf { it.health.toDouble() }
                if (blueHp >= redHp) blueScore++ else redScore++
            }
        }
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
            GameMode.BATTLE_ROYALE -> {
                if (playerAlive) "VICTORY ROYALE" to true
                else "ELIMINATED IN ZONE" to false
            }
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

    private fun findRandomSafePlayerRespawn(
        bots: Array<BotEntity>,
        colliders: List<BoxCollider>
    ): Triple<Float, Float, Float> {
        val sb = WorldConstants.boundsFor(sector)
        val margin = 10f
        var bestX = sector.spawnX
        var bestZ = sector.spawnZ
        var bestScore = -1f
        for (attempt in 0 until 24) {
            val angle = kotlin.random.Random.nextFloat() * 2f * PI.toFloat()
            val rad = (0.28f + kotlin.random.Random.nextFloat() * 0.56f) * sb.minHalfSpan
            val cx = sb.clampX(sb.centerX + cos(angle) * rad, margin)
            val cz = sb.clampZ(sb.centerZ + sin(angle) * rad, margin)
            val groundY = TerrainSampler.getSupportSurfaceHeight(cx, 12f, cz, colliders)
            if (groundY < -20f) continue
            val blocked = colliders.any { c ->
                c.maxY > groundY + 0.5f &&
                    cx >= c.minX - 1.4f && cx <= c.maxX + 1.4f &&
                    cz >= c.minZ - 1.4f && cz <= c.maxZ + 1.4f
            }
            if (blocked) continue
            var minEnemyDistSq = Float.MAX_VALUE
            for (b in bots) {
                if (!b.active || !b.alive) continue
                if (playerTeam != TeamSide.NONE && b.team == playerTeam) continue
                val dx = b.x - cx
                val dz = b.z - cz
                val d2 = dx * dx + dz * dz
                if (d2 < minEnemyDistSq) minEnemyDistSq = d2
            }
            val score = if (minEnemyDistSq == Float.MAX_VALUE) 9999f else minEnemyDistSq
            if (score > bestScore) {
                bestScore = score
                bestX = cx
                bestZ = cz
            }
            if (minEnemyDistSq >= 42f * 42f) break
        }
        val yaw = atan2(sb.centerX - bestX, sb.centerZ - bestZ) * 180f / PI.toFloat()
        return Triple(bestX, bestZ, yaw)
    }

    private fun computeTeamBaseSpawn(team: TeamSide, sector: WorldSector): Triple<Float, Float, Float> {
        return when (team) {
            TeamSide.BLUE, TeamSide.NONE -> Triple(sector.spawnX, sector.spawnZ, sector.spawnYawDeg)
            TeamSide.RED -> {
                val (rx, rz) = when (sector) {
                    WorldSector.METROPOLIS -> 48f to -104f
                    WorldSector.MEGA_LAB -> 252f to -252f
                    WorldSector.ABANDONED_INDUSTRY -> -252f to 252f
                    WorldSector.WOODEN_VILLAGE -> 252f to 252f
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
        val sb = WorldConstants.boundsFor(sector)
        val margin = 7f
        val base = computeTeamBaseSpawn(if (team == TeamSide.NONE) TeamSide.RED else team, sector)
        val minEnemyDistSq = when {
            mode == GameMode.TRAINING -> 45f * 45f
            mode == GameMode.BATTLE_ROYALE -> 48f * 48f
            team == TeamSide.NONE -> 62f * 62f
            else -> 72f * 72f
        }
        val minPeerDistSq = if (team == TeamSide.NONE) 18f * 18f else 5f * 5f

        for (attempt in 0 until 16) {
            val angle = if (mode == GameMode.BATTLE_ROYALE) {
                (slotIndex * 2.39996f + attempt * 0.45f) // Golden-angle spread around entire arena!
            } else {
                (slotIndex * 1.25f + attempt * 0.78f)
            }
            val cx: Float
            val cz: Float
            if (mode == GameMode.BATTLE_ROYALE) {
                val rad = (sb.minHalfSpan * 0.78f) * (0.45f + 0.55f * ((slotIndex % 3) / 2f))
                cx = sb.clampX(sb.centerX + cos(angle) * rad, margin)
                cz = sb.clampZ(sb.centerZ + sin(angle) * rad, margin)
            } else {
                val rad = if (team == TeamSide.NONE) {
                    18f + (slotIndex % 5) * 9f + attempt * 2.5f
                } else {
                    8f + (slotIndex % 4) * 5.5f + attempt * 2.0f
                }
                cx = sb.clampX(base.first + cos(angle) * rad, margin)
                cz = sb.clampZ(base.second + sin(angle) * rad, margin)
            }
            if (!navGraph.isWalkableWorld(cx, cz)) continue

            // Keep enemies far on the opposite side of the active sector so matches start with hunting & positioning
            var valid = true
            if (team != TeamSide.BLUE) {
                val dSq = (cx - playerX) * (cx - playerX) + (cz - playerZ) * (cz - playerZ)
                if (dSq < minEnemyDistSq) valid = false
            }
            if (valid) {
                for (other in bots) {
                    if (!other.active || !other.alive) continue
                    val dSq = (cx - other.x) * (cx - other.x) + (cz - other.z) * (cz - other.z)
                    if (team == TeamSide.NONE || other.team != team) {
                        val reqSq = if (team == TeamSide.NONE) minPeerDistSq else minEnemyDistSq
                        if (dSq < reqSq) {
                            valid = false
                            break
                        }
                    }
                }
            }
            if (valid || attempt >= 13) {
                return nudgeOutOfColliders(cx, cz, colliders)
            }
        }
        return nudgeOutOfColliders(sb.clampX(base.first, margin), sb.clampZ(base.second, margin), colliders)
    }

    private fun nudgeOutOfColliders(x: Float, z: Float, colliders: List<BoxCollider>): Pair<Float, Float> {
        var rx = x
        var rz = z
        val gy = TerrainSampler.getGroundHeight(rx, rz)
        val radius = 1.05f
        repeat(3) {
            for (c in colliders) {
                if (gy + 1.85f < c.minY || c.maxY <= gy + 0.45f) continue
                val cx = rx.coerceIn(c.minX, c.maxX)
                val cz = rz.coerceIn(c.minZ, c.maxZ)
                val dx = rx - cx
                val dz = rz - cz
                val dSq = dx * dx + dz * dz
                if (dSq < radius * radius) {
                    if (dSq > 1e-5f) {
                        val d = sqrt(dSq)
                        val push = radius - d
                        rx += (dx / d) * push
                        rz += (dz / d) * push
                    } else {
                        val dL = kotlin.math.abs(rx - c.minX)
                        val dR = kotlin.math.abs(c.maxX - rx)
                        val dB = kotlin.math.abs(rz - c.minZ)
                        val dF = kotlin.math.abs(c.maxZ - rz)
                        val m = kotlin.math.min(kotlin.math.min(dL, dR), kotlin.math.min(dB, dF))
                        when (m) {
                            dL -> rx = c.minX - radius
                            dR -> rx = c.maxX + radius
                            dB -> rz = c.minZ - radius
                            else -> rz = c.maxZ + radius
                        }
                    }
                }
            }
        }
        val sb = WorldConstants.boundsFor(sector)
        return sb.clampX(rx, 4f) to sb.clampZ(rz, 4f)
    }
}
