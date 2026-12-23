package com.example.game.engine

import com.example.game.model.BotAiState
import com.example.game.model.BotDifficulty
import com.example.game.model.SquadRole
import com.example.game.model.TeamSide
import com.example.game.model.WeaponType
import com.example.game.model.WeatherMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class BotArchetype { SCOUT, VANGUARD, HEAVY }

enum class SoundType(val rangeMultiplier: Float, val scatterRadius: Float) {
    GUNSHOT(1.50f, 5.0f),
    EXPLOSION(1.95f, 8.0f),
    FOOTSTEP(0.42f, 4.0f),
    VEHICLE(0.65f, 7.5f)
}

class SoundEvent {
    var active = false
    var sourceId = -99
    var team = TeamSide.NONE
    var type = SoundType.GUNSHOT
    var x = 0f
    var y = 0f
    var z = 0f
    var ageSec = 0f
}

class SquadCommsReport {
    var valid = false
    var targetId = -2
    var x = 0f
    var y = 0f
    var z = 0f
    var callerX = 0f
    var callerZ = 0f
    var ageSec = 99f
}

class CombatantSnapshot(
    var id: Int = -1,
    var team: TeamSide = TeamSide.BLUE,
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var alive: Boolean = false,
    var crouching: Boolean = false
)

class BotEntity {
    var id = 0
    var active = false
    var alive = false
    var team = TeamSide.RED
    var archetype = BotArchetype.SCOUT
    var role = SquadRole.ASSAULT
    var weapon = WeaponType.PULSE_CARBINE
    var aiState = BotAiState.PATROL

    var x = 0f
    var y = 0f
    var z = 0f
    var yawDeg = 0f
    var health = 100f
    var maxHealth = 100f
    var ammo = 32
    var reloadTimer = 0f
    var fireTimer = 1f
    var burstRemaining = 0

    var grenadesRemaining = 1
    var grenadeCooldown = 6f

    var strafeDir = 1f
    var strafeTimer = 2f
    var walkPhase = 0f
    var hitFlash = 0f
    var deathTimer = 0f
    var respawnTimer = 0f
    var radarExposeTimer = 0f

    // Perception & memory (no omniscience)
    var hasVisualTarget = false
    var targetId = -2
    var lastKnownX = 0f
    var lastKnownY = 0f
    var lastKnownZ = 0f
    var lkpConfidence = 0f
    var detectionProgress = 0f
    var suspicionLevel = 0f
    var reactionTimer = 0f
    var searchTimer = 0f

    var investigateX = 0f
    var investigateZ = 0f
    var underAttackTimer = 0f
    var damageDirYaw = 0f

    // Cover & A* pathing
    var coverX = 0f
    var coverZ = 0f
    var hasCover = false
    var inCoverTimer = 0f
    var patrolAnchorX = 0f
    var patrolAnchorZ = 0f
    var patrolTargetX = 0f
    var patrolTargetZ = 0f
    var decisionTimer = 0f
    var stationaryTarget = false

    val pathX = FloatArray(32)
    val pathZ = FloatArray(32)
    var pathLen = 0
    var pathIdx = 0
    var repathTimer = 0f
    var isMoving = false

    // Shockwave knockback & anti-stall navigation state
    var knockVx = 0f
    var knockVy = 0f
    var knockVz = 0f
    var staggerTimer = 0f
    var idleTimer = 0f
    var lastProgressX = 0f
    var lastProgressZ = 0f
    var stuckTimer = 0f
}

class GrenadeProjectile {
    var active = false
    var throwerId = -1
    var team = TeamSide.BLUE
    var x = 0f; var y = 0f; var z = 0f
    var vx = 0f; var vy = 0f; var vz = 0f
    var fuseSec = 1.6f
}

class BotAiController {
    val soundEvents = Array(24) { SoundEvent() }
    val blueComms = SquadCommsReport()
    val redComms = SquadCommsReport()

    private val combatants = Array(15) { CombatantSnapshot() }

    fun resetMemory() {
        for (s in soundEvents) s.active = false
        blueComms.valid = false
        redComms.valid = false
    }

    fun emitSound(sourceId: Int, team: TeamSide, type: SoundType, x: Float, y: Float, z: Float) {
        var slot = soundEvents.firstOrNull { !it.active }
        if (slot == null) {
            slot = soundEvents.maxByOrNull { it.ageSec } ?: soundEvents[0]
        }
        slot.active = true
        slot.sourceId = sourceId
        slot.team = team
        slot.type = type
        slot.x = x
        slot.y = y
        slot.z = z
        slot.ageSec = 0f
    }

    fun notifyBotDamaged(
        bot: BotEntity,
        attackerId: Int,
        attackerTeam: TeamSide,
        attackerX: Float,
        attackerY: Float,
        attackerZ: Float,
        damage: Float,
        colliders: List<BoxCollider>
    ) {
        if (!bot.active || !bot.alive) return
        bot.health = (bot.health - damage).coerceAtLeast(0f)
        bot.hitFlash = 1f
        if (bot.team != TeamSide.NONE && bot.team == attackerTeam) return

        bot.underAttackTimer = 4.0f
        // Approximate direction with slight human-like angular error unless directly visible
        val dx = attackerX - bot.x
        val dz = attackerZ - bot.z
        val exactYaw = atan2(dx, dz) * 180f / PI.toFloat()
        val errorDeg = (Random.nextFloat() - 0.5f) * 32f
        bot.damageDirYaw = exactYaw + errorDeg

        val botEyeY = bot.y + 1.55f
        val attEyeY = attackerY + 1.45f
        val canSee = hasLineOfSight(bot.x, botEyeY, bot.z, attackerX, attEyeY, attackerZ, colliders)
        if (canSee) {
            bot.hasVisualTarget = true
            bot.targetId = attackerId
            bot.lastKnownX = attackerX
            bot.lastKnownY = attackerY
            bot.lastKnownZ = attackerZ
            bot.lkpConfidence = 1.0f
            bot.detectionProgress = 1.0f
            if (bot.aiState != BotAiState.RETREAT && bot.aiState != BotAiState.FLANK) {
                bot.aiState = BotAiState.COMBAT
            }
        } else if (!bot.hasVisualTarget) {
            // Bot does NOT magically know exact attacker coordinates behind cover — investigates approximate sector
            val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(8f)
            val rad = Math.toRadians(bot.damageDirYaw.toDouble()).toFloat()
            val approxDist = min(dist, 34f)
            val bClamp = WorldConstants.PLAYABLE_HALF_SIZE
            bot.investigateX = (bot.x + sin(rad) * approxDist).coerceIn(-bClamp, bClamp)
            bot.investigateZ = (bot.z + cos(rad) * approxDist).coerceIn(-bClamp, bClamp)
            bot.lastKnownX = bot.investigateX
            bot.lastKnownY = TerrainSampler.getGroundHeight(bot.investigateX, bot.investigateZ)
            bot.lastKnownZ = bot.investigateZ
            bot.lkpConfidence = 0.45f
            if (bot.aiState == BotAiState.IDLE ||
                bot.aiState == BotAiState.PATROL ||
                bot.aiState == BotAiState.SUSPICIOUS ||
                bot.aiState == BotAiState.INVESTIGATE
            ) {
                bot.aiState = BotAiState.ALERT
                bot.searchTimer = 6f
            }
        }
    }

    fun stepBots(
        dt: Float,
        bots: Array<BotEntity>,
        playerAlive: Boolean,
        playerTeam: TeamSide,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerCrouching: Boolean,
        difficulty: BotDifficulty,
        nightFactor: Float,
        weather: WeatherMode,
        colliders: List<BoxCollider>,
        navGraph: WorldNavGraph,
        objectives: List<ObjectiveZone>,
        canRespawn: Boolean,
        allowFire: Boolean,
        onFireShot: (BotEntity, Float, Float, Float, Float, Float, Float) -> Unit,
        onThrowGrenade: (BotEntity, Float, Float, Float) -> Unit,
        onRequestRespawn: (BotEntity) -> Unit,
        vehicles: List<RoadVehicle> = emptyList(),
        sectorBounds: SectorBounds? = null,
        brZoneActive: Boolean = false,
        brZoneCenterX: Float = 0f,
        brZoneCenterZ: Float = 0f,
        brZoneRadius: Float = 999f
    ) {
        // Age sound events & squad comms
        for (s in soundEvents) {
            if (!s.active) continue
            s.ageSec += dt
            if (s.ageSec > 3.2f) s.active = false
        }
        if (blueComms.valid) {
            blueComms.ageSec += dt
            if (blueComms.ageSec > 9.0f) blueComms.valid = false
        }
        if (redComms.valid) {
            redComms.ageSec += dt
            if (redComms.ageSec > 9.0f) redComms.valid = false
        }

        // Snapshot all combatants for team-agnostic & FFA targeting
        val playerSnap = combatants[0].apply {
            id = -1
            team = playerTeam
            x = playerX; y = playerY; z = playerZ
            alive = playerAlive
            crouching = playerCrouching
        }
        for (i in bots.indices) {
            val b = bots[i]
            combatants[i + 1].apply {
                id = b.id
                team = b.team
                x = b.x; y = b.y; z = b.z
                alive = b.active && b.alive
                crouching = false
            }
        }

        val weatherVisFactor = when (weather) {
            WeatherMode.CLEAR -> 1.0f
            WeatherMode.STORM -> 0.80f
            WeatherMode.SANDSTORM -> 0.66f
        }
        val nightVisFactor = 1.0f - nightFactor * 0.24f
        val envVisMult = (weatherVisFactor * nightVisFactor).coerceIn(0.45f, 1.0f)

        for (bot in bots) {
            if (!bot.active) continue
            bot.hitFlash = (bot.hitFlash - dt * 5f).coerceAtLeast(0f)
            bot.isMoving = false

            if (!bot.alive) {
                bot.aiState = BotAiState.DEAD
                bot.radarExposeTimer = 0f
                bot.deathTimer += dt
                if (canRespawn) {
                    bot.respawnTimer -= dt
                    if (bot.respawnTimer <= 0f) {
                        onRequestRespawn(bot)
                    }
                }
                continue
            }

            // Stationary training dummy mode
            if (bot.stationaryTarget) {
                bot.aiState = BotAiState.IDLE
                bot.radarExposeTimer = (bot.radarExposeTimer - dt).coerceAtLeast(0f)
                bot.y = TerrainSampler.getSupportSurfaceHeight(bot.x, bot.y, bot.z, colliders)
                continue
            }

            // Timers
            bot.radarExposeTimer = (bot.radarExposeTimer - dt).coerceAtLeast(0f)
            bot.repathTimer = (bot.repathTimer - dt).coerceAtLeast(0f)
            bot.underAttackTimer = (bot.underAttackTimer - dt).coerceAtLeast(0f)
            bot.grenadeCooldown = (bot.grenadeCooldown - dt).coerceAtLeast(0f)
            bot.inCoverTimer = (bot.inCoverTimer - dt).coerceAtLeast(0f)
            bot.fireTimer = (bot.fireTimer - dt).coerceAtLeast(0f)
            bot.staggerTimer = (bot.staggerTimer - dt).coerceAtLeast(0f)
            if (bot.idleTimer > 0f) {
                bot.idleTimer = (bot.idleTimer - dt).coerceAtLeast(0f)
            }
            if (bot.reloadTimer > 0f) {
                bot.reloadTimer -= dt
                if (bot.reloadTimer <= 0f) {
                    bot.reloadTimer = 0f
                    bot.ammo = bot.weapon.magSize
                }
            }
            if (bot.reactionTimer > 0f) {
                bot.reactionTimer = (bot.reactionTimer - dt).coerceAtLeast(0f)
            }

            // Distance-based optimization: bots > 95m from player think at slower cadence
            val distPlayerSq = (bot.x - playerX) * (bot.x - playerX) + (bot.z - playerZ) * (bot.z - playerZ)
            val tickScale = if (distPlayerSq > 95f * 95f) 2.0f else 1.0f

            bot.decisionTimer -= dt
            if (bot.decisionTimer <= 0f) {
                bot.decisionTimer = difficulty.decisionIntervalSec * tickScale + Random.nextFloat() * 0.08f
                evaluatePerception(bot, difficulty, envVisMult, colliders, sectorBounds)
                evaluateSquadComms(bot, difficulty)
                updateFsmDecisions(
                    bot, bots, difficulty, colliders, navGraph, objectives,
                    sectorBounds, brZoneActive, brZoneCenterX, brZoneCenterZ, brZoneRadius
                )
            }

            executeBotMotionAndCombat(
                dt = dt,
                bot = bot,
                bots = bots,
                difficulty = difficulty,
                colliders = colliders,
                vehicles = vehicles,
                navGraph = navGraph,
                allowFire = allowFire,
                onFireShot = onFireShot,
                onThrowGrenade = onThrowGrenade,
                sectorBounds = sectorBounds
            )
        }
    }

    private fun evaluatePerception(
        bot: BotEntity,
        diff: BotDifficulty,
        envVisMult: Float,
        colliders: List<BoxCollider>,
        sectorBounds: SectorBounds?
    ) {
        val botEyeY = bot.y + 1.55f
        val yawRad = Math.toRadians(bot.yawDeg.toDouble()).toFloat()
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val cosHalfFov = cos(Math.toRadians((diff.fovDeg * 0.5f).toDouble())).toFloat()

        var bestTarget: CombatantSnapshot? = null
        var bestScore = -1f

        for (c in combatants) {
            if (!c.alive || c.id == bot.id) continue
            // Hostility check: in team modes, only fight opposite team; in FFA (TeamSide.NONE), fight everyone!
            if (bot.team != TeamSide.NONE && c.team == bot.team) continue

            val dx = c.x - bot.x
            val dz = c.z - bot.z
            val distSq = dx * dx + dz * dz
            val crouchMult = if (c.crouching) 0.68f else 1.0f
            val maxRange = diff.visionRange * envVisMult * crouchMult
            if (distSq > maxRange * maxRange || distSq < 0.01f) continue

            val dist = sqrt(distSq)
            val dirX = dx / dist
            val dirZ = dz / dist
            val dot = fwdX * dirX + fwdZ * dirZ

            // Peripheral / close awareness if already in ALERT/COMBAT, otherwise strictly inside FOV
            val effectiveCosFov = if (bot.aiState == BotAiState.COMBAT || bot.aiState == BotAiState.ALERT) {
                min(cosHalfFov, 0.1f)
            } else {
                cosHalfFov
            }
            if (dot < effectiveCosFov && dist > 6.5f) continue

            val targetEyeY = c.y + (if (c.crouching) 0.95f else 1.45f)
            if (!hasLineOfSight(bot.x, botEyeY, bot.z, c.x, targetEyeY, c.z, colliders)) continue

            // Score closer & centered targets higher
            val clarity = (1f - dist / maxRange) * 0.7f + max(0f, dot) * 0.3f
            if (clarity > bestScore) {
                bestScore = clarity
                bestTarget = c
            }
        }

        if (bestTarget != null) {
            val dx = bestTarget.x - bot.x
            val dz = bestTarget.z - bot.z
            val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(1f)
            val crouchGain = if (bestTarget.crouching) 0.65f else 1.0f
            // Close targets detected nearly immediately, distant targets ramp up
            val detectionGain = (1.6f * (1.15f - dist / (diff.visionRange * 1.1f))).coerceIn(0.38f, 1.8f) * crouchGain
            val wasVisual = bot.hasVisualTarget
            bot.detectionProgress = (bot.detectionProgress + detectionGain * diff.decisionIntervalSec * 2.2f).coerceIn(0f, 1f)

            if (bot.detectionProgress >= 0.45f || bot.underAttackTimer > 0f || dist < 14f) {
                bot.hasVisualTarget = true
                bot.targetId = bestTarget.id
                bot.lastKnownX = bestTarget.x
                bot.lastKnownY = bestTarget.y
                bot.lastKnownZ = bestTarget.z
                bot.lkpConfidence = 1.0f
                if (!wasVisual) {
                    bot.reactionTimer = diff.reactionDelaySec
                }
                broadcastSpotting(bot, bestTarget)
            } else {
                // Glimpsed at distance -> becomes suspicious and looks/moves closer
                bot.suspicionLevel = (bot.suspicionLevel + 0.45f).coerceAtMost(1f)
                bot.investigateX = bestTarget.x + (Random.nextFloat() - 0.5f) * 6f
                bot.investigateZ = bestTarget.z + (Random.nextFloat() - 0.5f) * 6f
            }
            return
        }

        // Visual target lost
        if (bot.hasVisualTarget) {
            bot.hasVisualTarget = false
            bot.searchTimer = diff.searchDurationSec
        }
        bot.detectionProgress = (bot.detectionProgress - 0.25f).coerceAtLeast(0f)
        bot.lkpConfidence = (bot.lkpConfidence - 0.06f).coerceAtLeast(0f)

        // Check sound events if not actively fighting visible target — bots aggressively track gunfire & blasts!
        var loudestX = 0f
        var loudestZ = 0f
        var bestSoundScore = 0f
        var bestSoundType = SoundType.FOOTSTEP
        for (s in soundEvents) {
            if (!s.active || s.sourceId == bot.id) continue
            if (bot.team != TeamSide.NONE && s.team == bot.team) continue
            val maxHear = diff.hearingRange * s.type.rangeMultiplier
            val dx = s.x - bot.x
            val dz = s.z - bot.z
            val dSq = dx * dx + dz * dz
            if (dSq > maxHear * maxHear) continue
            val d = sqrt(dSq)
            val loudness = (1f - d / maxHear) * s.type.rangeMultiplier
            if (loudness > bestSoundScore) {
                bestSoundScore = loudness
                bestSoundType = s.type
                // Sound gives APPROXIMATE area, not exact coordinates!
                val scatter = s.type.scatterRadius * (0.35f + (d / maxHear) * 0.65f)
                val rawX = s.x + (Random.nextFloat() - 0.5f) * scatter * 2f
                val rawZ = s.z + (Random.nextFloat() - 0.5f) * scatter * 2f
                loudestX = sectorBounds?.clampX(rawX, 3f) ?: rawX.coerceIn(-210f, 210f)
                loudestZ = sectorBounds?.clampZ(rawZ, 3f) ?: rawZ.coerceIn(-210f, 210f)
            }
        }

        if (bestSoundScore > 0.10f) {
            val movedDistSq = (loudestX - bot.investigateX) * (loudestX - bot.investigateX) +
                (loudestZ - bot.investigateZ) * (loudestZ - bot.investigateZ)
            bot.investigateX = loudestX
            bot.investigateZ = loudestZ
            if (bestSoundType == SoundType.GUNSHOT || bestSoundType == SoundType.EXPLOSION) {
                bot.suspicionLevel = max(bot.suspicionLevel + bestSoundScore * 1.35f, 0.72f).coerceAtMost(1f)
                bot.lastKnownX = loudestX
                bot.lastKnownZ = loudestZ
                bot.lastKnownY = TerrainSampler.getGroundHeight(loudestX, loudestZ)
                bot.lkpConfidence = max(bot.lkpConfidence, 0.55f)
                if (movedDistSq > 25f) bot.repathTimer = 0f
            } else {
                bot.suspicionLevel = (bot.suspicionLevel + bestSoundScore).coerceAtMost(1f)
            }
        } else {
            bot.suspicionLevel = (bot.suspicionLevel - 0.06f).coerceAtLeast(0f)
        }
    }

    private fun broadcastSpotting(bot: BotEntity, target: CombatantSnapshot) {
        if (bot.team == TeamSide.NONE) return
        val board = if (bot.team == TeamSide.BLUE) blueComms else redComms
        board.valid = true
        board.targetId = target.id
        board.x = target.x
        board.y = target.y
        board.z = target.z
        board.callerX = bot.x
        board.callerZ = bot.z
        board.ageSec = 0f
    }

    private fun evaluateSquadComms(bot: BotEntity, diff: BotDifficulty) {
        if (bot.team == TeamSide.NONE || bot.hasVisualTarget) return
        val board = if (bot.team == TeamSide.BLUE) blueComms else redComms
        if (!board.valid || board.ageSec > 5.0f) return
        val dx = board.callerX - bot.x
        val dz = board.callerZ - bot.z
        if (dx * dx + dz * dz <= diff.squadCommsRange * diff.squadCommsRange) {
            // Adopt approximate shared callout if currently idle/patrolling/suspicious
            if (bot.aiState == BotAiState.IDLE || bot.aiState == BotAiState.PATROL || bot.aiState == BotAiState.SUSPICIOUS) {
                bot.lastKnownX = board.x
                bot.lastKnownY = board.y
                bot.lastKnownZ = board.z
                bot.lkpConfidence = (1f - board.ageSec / 8f).coerceIn(0.25f, 0.9f)
                bot.investigateX = board.x
                bot.investigateZ = board.z
                bot.aiState = BotAiState.ALERT
                bot.searchTimer = diff.searchDurationSec * 0.8f
            }
        }
    }

    private fun updateFsmDecisions(
        bot: BotEntity,
        bots: Array<BotEntity>,
        diff: BotDifficulty,
        colliders: List<BoxCollider>,
        navGraph: WorldNavGraph,
        objectives: List<ObjectiveZone>,
        sectorBounds: SectorBounds?,
        brZoneActive: Boolean,
        brZoneCenterX: Float,
        brZoneCenterZ: Float,
        brZoneRadius: Float
    ) {
        val hpRatio = bot.health / bot.maxHealth.coerceAtLeast(1f)
        fun clampX(v: Float, m: Float = 3f): Float = sectorBounds?.clampX(v, m) ?: v.coerceIn(-WorldConstants.PLAYABLE_HALF_SIZE, WorldConstants.PLAYABLE_HALF_SIZE)
        fun clampZ(v: Float, m: Float = 3f): Float = sectorBounds?.clampZ(v, m) ?: v.coerceIn(-WorldConstants.PLAYABLE_HALF_SIZE, WorldConstants.PLAYABLE_HALF_SIZE)

        // 0. Battle Royale zone rotation priority: move inward when outside or hugging the storm edge
        if (brZoneActive) {
            val dzx = bot.x - brZoneCenterX
            val dzz = bot.z - brZoneCenterZ
            val distSq = dzx * dzx + dzz * dzz
            val safeR = (brZoneRadius - 4f).coerceAtLeast(6f)
            if (distSq > safeR * safeR) {
                bot.aiState = BotAiState.ALERT
                if (bot.repathTimer <= 0f || bot.pathIdx >= bot.pathLen) {
                    val tx = clampX(brZoneCenterX + (Random.nextFloat() - 0.5f) * safeR * 0.5f)
                    val tz = clampZ(brZoneCenterZ + (Random.nextFloat() - 0.5f) * safeR * 0.5f)
                    setPathTo(bot, tx, tz, navGraph)
                    bot.repathTimer = 1.6f
                }
                return
            }
        }

        // 1. Retreat / Regroup when badly wounded
        if (hpRatio < 0.28f && (bot.hasVisualTarget || bot.underAttackTimer > 0f)) {
            val ally = findNearestAlly(bot, bots, diff.squadCommsRange)
            if (ally != null && bot.role != SquadRole.ASSAULT && Random.nextFloat() < 0.45f) {
                bot.aiState = BotAiState.REGROUP
                setPathTo(bot, ally.x, ally.z, navGraph)
                return
            }
            bot.aiState = BotAiState.RETREAT
            val cover = navGraph.findNearestCover(bot.x, bot.z, bot.lastKnownX, bot.lastKnownZ, colliders, sectorBounds)
            if (cover != null) {
                bot.coverX = cover.first; bot.coverZ = cover.second; bot.hasCover = true
                setPathTo(bot, cover.first, cover.second, navGraph)
            } else {
                // Step back away from LKP
                val awayX = clampX(bot.x + (bot.x - bot.lastKnownX) * 0.4f)
                val awayZ = clampZ(bot.z + (bot.z - bot.lastKnownZ) * 0.4f)
                setPathTo(bot, awayX, awayZ, navGraph)
            }
            return
        }

        // 2. Active Visual Engagement -> COMBAT / FLANK
        if (bot.hasVisualTarget) {
            val dx = bot.lastKnownX - bot.x
            val dz = bot.lastKnownZ - bot.z
            val dist = sqrt(dx * dx + dz * dz)

            // Dynamic weapon selection appropriate to range/archetype if Vanguard/Assault
            if (bot.archetype == BotArchetype.VANGUARD) {
                bot.weapon = when {
                    dist < 17f -> WeaponType.PLASMA_SCATTER
                    dist > 46f -> WeaponType.RAIL_LANCE
                    else -> WeaponType.PULSE_CARBINE
                }
            }

            // Clear stale cover flag once cover maneuver finishes so bot can reposition to fresh cover later
            if (bot.hasCover && bot.inCoverTimer <= 0f && bot.pathIdx >= bot.pathLen) {
                bot.hasCover = false
            }

            // Cover decision when reloading or taking hits
            if ((bot.reloadTimer > 0f || (bot.underAttackTimer > 2.5f && Random.nextFloat() < diff.coverUsageChance)) && !bot.hasCover) {
                val cover = navGraph.findNearestCover(bot.x, bot.z, bot.lastKnownX, bot.lastKnownZ, colliders, sectorBounds)
                if (cover != null) {
                    bot.coverX = cover.first; bot.coverZ = cover.second; bot.hasCover = true
                    bot.inCoverTimer = 2.6f
                    setPathTo(bot, cover.first, cover.second, navGraph)
                }
            }

            // Flank decision for FLANKER role or difficulty frequency
            val shouldFlank = (bot.role == SquadRole.FLANKER && Random.nextFloat() < diff.flankFrequency * 1.4f) ||
                (Random.nextFloat() < diff.flankFrequency * 0.45f)
            if (shouldFlank && dist in 14f..65f && bot.inCoverTimer <= 0f) {
                bot.aiState = BotAiState.FLANK
                val dirX = dx / dist.coerceAtLeast(1f)
                val dirZ = dz / dist.coerceAtLeast(1f)
                val flankX = clampX(bot.lastKnownX - dirZ * 18f * bot.strafeDir)
                val flankZ = clampZ(bot.lastKnownZ + dirX * 18f * bot.strafeDir)
                setPathTo(bot, flankX, flankZ, navGraph)
            } else {
                bot.aiState = BotAiState.COMBAT
            }
            return
        }

        if (bot.hasCover && bot.inCoverTimer <= 0f && bot.pathIdx >= bot.pathLen) {
            bot.hasCover = false
        }

        // 3. Lost sight of engaged enemy -> SEARCH around LKP (or duck behind cover while reloading)
        if (bot.searchTimer > 0f && bot.lkpConfidence > 0.12f) {
            bot.searchTimer = (bot.searchTimer - diff.decisionIntervalSec).coerceAtLeast(0f)
            bot.aiState = BotAiState.SEARCH
            if (bot.reloadTimer > 0f && !bot.hasCover) {
                val cover = navGraph.findNearestCover(bot.x, bot.z, bot.lastKnownX, bot.lastKnownZ, colliders, sectorBounds)
                if (cover != null) {
                    bot.coverX = cover.first; bot.coverZ = cover.second; bot.hasCover = true
                    bot.inCoverTimer = 2.4f
                    setPathTo(bot, cover.first, cover.second, navGraph)
                    bot.repathTimer = 2.2f
                    return
                }
            }
            if (bot.repathTimer <= 0f || bot.pathIdx >= bot.pathLen) {
                val sx = clampX(bot.lastKnownX + (Random.nextFloat() - 0.5f) * 14f)
                val sz = clampZ(bot.lastKnownZ + (Random.nextFloat() - 0.5f) * 14f)
                setPathTo(bot, sx, sz, navGraph)
                bot.repathTimer = 2.4f
            }
            return
        }

        // 4. Direct Damage -> ALERT; Heard Gunfire/Explosion/Footsteps -> rapid INVESTIGATE / SUSPICIOUS toward source
        if (bot.underAttackTimer > 0f) {
            bot.aiState = BotAiState.ALERT
            if (bot.repathTimer <= 0f || bot.pathIdx >= bot.pathLen) {
                setPathTo(bot, bot.investigateX, bot.investigateZ, navGraph)
                bot.repathTimer = 1.4f
            }
            return
        }
        if (bot.suspicionLevel >= 0.22f) {
            bot.aiState = if (bot.suspicionLevel >= 0.45f) BotAiState.INVESTIGATE else BotAiState.SUSPICIOUS
            if (bot.repathTimer <= 0f || bot.pathIdx >= bot.pathLen) {
                setPathTo(bot, bot.investigateX, bot.investigateZ, navGraph)
                bot.repathTimer = 1.4f
            }
            return
        }

        // 5. Dynamic Patrol (or Objective Capture in Domination / KotH) — never stay stuck in IDLE
        val objectiveTarget = pickObjectiveForBot(bot, objectives)
        if (objectiveTarget != null) {
            bot.aiState = BotAiState.PATROL
            if (bot.repathTimer <= 0f || bot.pathIdx >= bot.pathLen) {
                val ox = objectiveTarget.x + (Random.nextFloat() - 0.5f) * 8f
                val oz = objectiveTarget.z + (Random.nextFloat() - 0.5f) * 8f
                setPathTo(bot, ox, oz, navGraph)
                bot.repathTimer = 2.6f
            }
            return
        }

        if (bot.aiState == BotAiState.IDLE && bot.idleTimer > 0f) {
            return
        }

        val dPatrolSq = (bot.patrolTargetX - bot.x) * (bot.patrolTargetX - bot.x) +
            (bot.patrolTargetZ - bot.z) * (bot.patrolTargetZ - bot.z)
        if (dPatrolSq < 12f || bot.pathIdx >= bot.pathLen || (bot.aiState != BotAiState.PATROL)) {
            if (bot.aiState == BotAiState.PATROL && Random.nextFloat() < 0.12f) {
                bot.aiState = BotAiState.IDLE
                bot.idleTimer = 1.0f
            } else {
                bot.aiState = BotAiState.PATROL
                var foundPatrol = false
                for (attempt in 0 until 6) {
                    val angle = Random.nextFloat() * 2f * PI.toFloat()
                    val rad = 18f + Random.nextFloat() * 32f
                    val candX = clampX(bot.x + cos(angle) * rad, 5f)
                    val candZ = clampZ(bot.z + sin(angle) * rad, 5f)
                    if (navGraph.isWalkableWorld(candX, candZ)) {
                        bot.patrolTargetX = candX
                        bot.patrolTargetZ = candZ
                        foundPatrol = true
                        break
                    }
                }
                if (!foundPatrol) {
                    val angle = Random.nextFloat() * 2f * PI.toFloat()
                    bot.patrolTargetX = clampX(bot.patrolAnchorX + cos(angle) * 20f, 5f)
                    bot.patrolTargetZ = clampZ(bot.patrolAnchorZ + sin(angle) * 20f, 5f)
                }
                setPathTo(bot, bot.patrolTargetX, bot.patrolTargetZ, navGraph)
            }
        }
    }

    private fun executeBotMotionAndCombat(
        dt: Float,
        bot: BotEntity,
        bots: Array<BotEntity>,
        difficulty: BotDifficulty,
        colliders: List<BoxCollider>,
        vehicles: List<RoadVehicle>,
        navGraph: WorldNavGraph,
        allowFire: Boolean,
        onFireShot: (BotEntity, Float, Float, Float, Float, Float, Float) -> Unit,
        onThrowGrenade: (BotEntity, Float, Float, Float) -> Unit,
        sectorBounds: SectorBounds? = null
    ) {
        val archetypeSpeed = when (bot.archetype) {
            BotArchetype.SCOUT -> 1.12f
            BotArchetype.VANGUARD -> 1.00f
            BotArchetype.HEAVY -> 0.84f
        }
        val stateSpeed = when (bot.aiState) {
            BotAiState.IDLE -> 0f
            BotAiState.PATROL -> 0.78f
            BotAiState.SUSPICIOUS -> 0.72f
            BotAiState.INVESTIGATE, BotAiState.SEARCH -> if (bot.suspicionLevel >= 0.70f) 1.08f else 0.98f
            BotAiState.ALERT, BotAiState.FLANK, BotAiState.RETREAT, BotAiState.REGROUP -> 1.14f
            BotAiState.COMBAT -> if (bot.inCoverTimer > 0f) 0.58f else 0.95f
            BotAiState.DEAD -> 0f
        }
        val moveSpeed = difficulty.moveSpeed * archetypeSpeed * stateSpeed

        bot.strafeTimer -= dt
        if (bot.strafeTimer <= 0f) {
            bot.strafeTimer = 1.4f + Random.nextFloat() * 1.4f
            bot.strafeDir = -bot.strafeDir
        }

        // Steering direction
        var desiredDirX = 0f
        var desiredDirZ = 0f
        var lookTargetX = bot.x + sin(Math.toRadians(bot.yawDeg.toDouble()).toFloat()) * 10f
        var lookTargetZ = bot.z + cos(Math.toRadians(bot.yawDeg.toDouble()).toFloat()) * 10f

        when (bot.aiState) {
            BotAiState.IDLE -> {
                // Slow scan while briefly pausing
                bot.yawDeg = (bot.yawDeg + dt * 24f * bot.strafeDir) % 360f
            }
            BotAiState.SUSPICIOUS -> {
                lookTargetX = bot.investigateX
                lookTargetZ = bot.investigateZ
                val dir = followPathDirection(bot)
                desiredDirX = dir.first; desiredDirZ = dir.second
            }
            BotAiState.PATROL, BotAiState.INVESTIGATE, BotAiState.ALERT, BotAiState.SEARCH,
            BotAiState.FLANK, BotAiState.RETREAT, BotAiState.REGROUP -> {
                val dir = followPathDirection(bot)
                desiredDirX = dir.first; desiredDirZ = dir.second
                if (bot.aiState == BotAiState.FLANK || bot.aiState == BotAiState.ALERT ||
                    bot.aiState == BotAiState.SEARCH || bot.aiState == BotAiState.INVESTIGATE
                ) {
                    lookTargetX = if (bot.aiState == BotAiState.INVESTIGATE || bot.aiState == BotAiState.ALERT) bot.investigateX else bot.lastKnownX
                    lookTargetZ = if (bot.aiState == BotAiState.INVESTIGATE || bot.aiState == BotAiState.ALERT) bot.investigateZ else bot.lastKnownZ
                } else if (abs(desiredDirX) + abs(desiredDirZ) > 0.01f) {
                    lookTargetX = bot.x + desiredDirX * 10f
                    lookTargetZ = bot.z + desiredDirZ * 10f
                }
            }
            BotAiState.COMBAT -> {
                lookTargetX = bot.lastKnownX
                lookTargetZ = bot.lastKnownZ
                if (bot.hasCover && bot.inCoverTimer > 0f && bot.pathIdx < bot.pathLen) {
                    val dir = followPathDirection(bot)
                    desiredDirX = dir.first; desiredDirZ = dir.second
                } else {
                    val dx = bot.lastKnownX - bot.x
                    val dz = bot.lastKnownZ - bot.z
                    val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.1f)
                    val nx = dx / dist
                    val nz = dz / dist
                    val perpX = -nz
                    val perpZ = nx
                    val minR = max(12f, bot.weapon.idealMinRange)
                    val maxR = min(44f, bot.weapon.idealMaxRange)
                    val radial = when {
                        dist > maxR -> 0.85f
                        dist < minR -> -0.65f
                        else -> 0.15f
                    }
                    desiredDirX = nx * radial + perpX * bot.strafeDir * 0.78f
                    desiredDirZ = nz * radial + perpZ * bot.strafeDir * 0.78f
                }
            }
            BotAiState.DEAD -> Unit
        }

        // Smooth yaw turn
        if (bot.aiState != BotAiState.IDLE && bot.staggerTimer <= 0f) {
            val ldx = lookTargetX - bot.x
            val ldz = lookTargetZ - bot.z
            if (ldx * ldx + ldz * ldz > 0.05f) {
                val targetYaw = atan2(ldx, ldz) * 180f / PI.toFloat()
                bot.yawDeg = approachAngleDeg(bot.yawDeg, targetYaw, dt * 300f)
            }
        }

        // Apply movement + shockwave knockback + friendly separation + substepped obstacle/vehicle sliding
        val dLen = sqrt(desiredDirX * desiredDirX + desiredDirZ * desiredDirZ)
        var stepDx = bot.knockVx * dt
        var stepDz = bot.knockVz * dt
        val isGroundedOnSurface = bot.knockVy <= 0.05f &&
            bot.y <= TerrainSampler.getSupportSurfaceHeight(bot.x, bot.y, bot.z, colliders) + 0.12f

        if (bot.staggerTimer <= 0f && isGroundedOnSurface && moveSpeed > 0.1f && dLen > 0.01f) {
            stepDx += (desiredDirX / dLen) * moveSpeed * dt
            stepDz += (desiredDirZ / dLen) * moveSpeed * dt
            // Light separation between active bots to prevent clumping
            for (other in bots) {
                if (other.id == bot.id || !other.active || !other.alive) continue
                val ox = bot.x - other.x
                val oz = bot.z - other.z
                val oSq = ox * ox + oz * oz
                if (oSq in 0.01f..5.5f) {
                    val od = sqrt(oSq)
                    stepDx += (ox / od) * 2.2f * dt
                    stepDz += (oz / od) * 2.2f * dt
                }
            }
            bot.walkPhase += dt * moveSpeed * 1.15f
            bot.isMoving = true
        }

        val resolved = resolveBotCollision(
            startX = bot.x,
            startZ = bot.z,
            targetX = bot.x + stepDx,
            y = bot.y,
            targetZ = bot.z + stepDz,
            radius = 0.70f,
            colliders = colliders,
            vehicles = vehicles
        )
        if (sectorBounds != null) {
            bot.x = sectorBounds.clampX(resolved.first, 3.0f)
            bot.z = sectorBounds.clampZ(resolved.second, 3.0f)
        } else {
            val bLimit = WorldConstants.PLAYABLE_HALF_SIZE
            bot.x = resolved.first.coerceIn(-bLimit, bLimit)
            bot.z = resolved.second.coerceIn(-bLimit, bLimit)
        }

        // Vertical shockwave launch & gravity integration
        val supportY = TerrainSampler.getSupportSurfaceHeight(bot.x, bot.y, bot.z, colliders)
        if (bot.knockVy != 0f || bot.y > supportY + 0.02f) {
            bot.knockVy -= 24f * dt
            val nextY = bot.y + bot.knockVy * dt
            if (nextY <= supportY) {
                bot.y = supportY
                bot.knockVy = 0f
            } else {
                bot.y = nextY
            }
        } else {
            bot.y = supportY
        }

        // Decay horizontal shockwave velocity
        val knockDecay = if (bot.y <= supportY + 0.05f) 6.5f else 1.5f
        bot.knockVx *= (1f - min(1f, dt * knockDecay))
        bot.knockVz *= (1f - min(1f, dt * knockDecay))
        if (abs(bot.knockVx) < 0.05f) bot.knockVx = 0f
        if (abs(bot.knockVz) < 0.05f) bot.knockVz = 0f

        // Anti-stuck detector: if intending to move but pinned against cover/corner, pick alternate open node
        if (bot.isMoving) {
            bot.stuckTimer += dt
            if (bot.stuckTimer >= 0.95f) {
                val movedSq = (bot.x - bot.lastProgressX) * (bot.x - bot.lastProgressX) +
                    (bot.z - bot.lastProgressZ) * (bot.z - bot.lastProgressZ)
                bot.lastProgressX = bot.x
                bot.lastProgressZ = bot.z
                bot.stuckTimer = 0f
                if (movedSq < 0.25f) {
                    bot.strafeDir = -bot.strafeDir
                    val ang = Random.nextFloat() * 2f * PI.toFloat()
                    val altX = sectorBounds?.clampX(bot.x + cos(ang) * 18f, 5f)
                        ?: (bot.x + cos(ang) * 20f).coerceIn(-(WorldConstants.PLAYABLE_HALF_SIZE - 4f), WorldConstants.PLAYABLE_HALF_SIZE - 4f)
                    val altZ = sectorBounds?.clampZ(bot.z + sin(ang) * 18f, 5f)
                        ?: (bot.z + sin(ang) * 20f).coerceIn(-(WorldConstants.PLAYABLE_HALF_SIZE - 4f), WorldConstants.PLAYABLE_HALF_SIZE - 4f)
                    if (navGraph.isWalkableWorld(altX, altZ)) {
                        setPathTo(bot, altX, altZ, navGraph)
                    } else {
                        bot.pathLen = 0
                        bot.pathIdx = 0
                    }
                }
            }
        } else {
            bot.stuckTimer = 0f
            bot.lastProgressX = bot.x
            bot.lastProgressZ = bot.z
        }

        // Combat Firing & Limited Grenade Throw
        if (!allowFire || bot.staggerTimer > 0f) return

        // Throw grenade occasionally if target lost behind cover near LKP or grouped
        if ((bot.aiState == BotAiState.SEARCH || bot.aiState == BotAiState.COMBAT) &&
            bot.grenadesRemaining > 0 && bot.grenadeCooldown <= 0f && bot.lkpConfidence > 0.65f
        ) {
            val dx = bot.lastKnownX - bot.x
            val dz = bot.lastKnownZ - bot.z
            val d = sqrt(dx * dx + dz * dz)
            if (d in 14f..38f && (!bot.hasVisualTarget || difficulty.aggression > 0.65f)) {
                bot.grenadesRemaining--
                bot.grenadeCooldown = 14f
                onThrowGrenade(bot, bot.lastKnownX, bot.lastKnownY, bot.lastKnownZ)
            }
        }

        // Fire weapon ONLY when visual LOS target is confirmed & reaction delay has elapsed!
        val canEngage = bot.hasVisualTarget &&
            bot.reactionTimer <= 0f &&
            bot.reloadTimer <= 0f &&
            (bot.aiState == BotAiState.COMBAT || bot.aiState == BotAiState.FLANK || bot.aiState == BotAiState.RETREAT)

        if (canEngage && bot.fireTimer <= 0f) {
            if (bot.ammo <= 0) {
                bot.reloadTimer = bot.weapon.reloadSec * 1.15f
                return
            }

            val targetSnap = combatants.firstOrNull { it.id == bot.targetId && it.alive } ?: return
            val dx = targetSnap.x - bot.x
            val dz = targetSnap.z - bot.z
            val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(1f)
            if (dist > difficulty.visionRange * 1.05f) return

            bot.ammo--
            if (bot.ammo == 0) {
                bot.reloadTimer = bot.weapon.reloadSec * 1.15f
            }

            val intervalBase = when (bot.archetype) {
                BotArchetype.SCOUT -> 0.58f
                BotArchetype.VANGUARD -> 0.42f
                BotArchetype.HEAVY -> 0.34f
            }
            bot.fireTimer = intervalBase * (1.35f - difficulty.aggression * 0.45f)

            // Imperfect human-like aim spread scaled by distance & difficulty accuracy
            val inaccuracy = (1f - difficulty.accuracy) * 0.16f
            val aimYTarget = targetSnap.y + (if (targetSnap.crouching) 0.9f else 1.3f)
            val aimDx = dx + (Random.nextFloat() - 0.5f) * inaccuracy * dist
            val aimDy = (aimYTarget - (bot.y + 1.45f)) + (Random.nextFloat() - 0.5f) * inaccuracy * dist * 0.45f
            val aimDz = dz + (Random.nextFloat() - 0.5f) * inaccuracy * dist
            val len = sqrt(aimDx * aimDx + aimDy * aimDy + aimDz * aimDz).coerceAtLeast(1e-4f)

            bot.radarExposeTimer = 0.55f
            onFireShot(bot, bot.x, bot.y + 1.45f, bot.z, aimDx / len, aimDy / len, aimDz / len)
        }
    }

    private fun pickObjectiveForBot(bot: BotEntity, objectives: List<ObjectiveZone>): ObjectiveZone? {
        if (objectives.isEmpty()) return null
        var best: ObjectiveZone? = null
        var bestScore = -1e9f
        for (obj in objectives) {
            if (!obj.active) continue
            val dx = obj.x - bot.x
            val dz = obj.z - bot.z
            val dist = sqrt(dx * dx + dz * dz)
            val needPriority = when {
                obj.owner != bot.team -> 65f
                obj.contested -> 45f
                bot.role == SquadRole.DEFENDER -> 25f
                else -> -20f
            }
            val score = needPriority - dist * 0.35f
            if (score > bestScore) {
                bestScore = score
                best = obj
            }
        }
        return best
    }

    private fun findNearestAlly(bot: BotEntity, bots: Array<BotEntity>, maxDist: Float): BotEntity? {
        if (bot.team == TeamSide.NONE) return null
        var best: BotEntity? = null
        var bestSq = maxDist * maxDist
        for (other in bots) {
            if (other.id == bot.id || !other.active || !other.alive || other.team != bot.team) continue
            val dx = other.x - bot.x
            val dz = other.z - bot.z
            val dSq = dx * dx + dz * dz
            if (dSq < bestSq) {
                bestSq = dSq
                best = other
            }
        }
        return best
    }

    private fun setPathTo(bot: BotEntity, gx: Float, gz: Float, navGraph: WorldNavGraph) {
        val len = navGraph.findPath(bot.x, bot.z, gx, gz, bot.pathX, bot.pathZ)
        bot.pathLen = len
        bot.pathIdx = 0
    }

    private fun followPathDirection(bot: BotEntity): Pair<Float, Float> {
        if (bot.pathLen <= 0 || bot.pathIdx >= bot.pathLen) {
            return 0f to 0f
        }
        val tx = bot.pathX[bot.pathIdx]
        val tz = bot.pathZ[bot.pathIdx]
        val dx = tx - bot.x
        val dz = tz - bot.z
        val dSq = dx * dx + dz * dz
        if (dSq < 4.5f && bot.pathIdx < bot.pathLen - 1) {
            bot.pathIdx++
            val ntx = bot.pathX[bot.pathIdx]
            val ntz = bot.pathZ[bot.pathIdx]
            return (ntx - bot.x) to (ntz - bot.z)
        }
        return dx to dz
    }

    private fun approachAngleDeg(current: Float, target: Float, maxDelta: Float): Float {
        var diff = (target - current) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return if (abs(diff) <= maxDelta) target else current + diff.coerceIn(-maxDelta, maxDelta)
    }

    private fun resolveBotCollision(
        startX: Float,
        startZ: Float,
        targetX: Float,
        y: Float,
        targetZ: Float,
        radius: Float,
        colliders: List<BoxCollider>,
        vehicles: List<RoadVehicle>
    ): Pair<Float, Float> {
        val moveDx = targetX - startX
        val moveDz = targetZ - startZ
        val moveDist = sqrt(moveDx * moveDx + moveDz * moveDz)
        val substeps = max(1, kotlin.math.ceil((moveDist / 0.20f).toDouble()).toInt().coerceAtMost(8))
        var rx = startX
        var rz = startZ

        for (step in 1..substeps) {
            rx += moveDx / substeps
            rz += moveDz / substeps
            repeat(3) {
                for (c in colliders) {
                    if (y + 1.95f < c.minY - 0.5f || c.maxY <= y + 0.45f) continue
                    val push = pushBotOutOfBox(rx, rz, radius, c.minX, c.maxX, c.minZ, c.maxZ)
                    rx = push.first
                    rz = push.second
                }
                for (v in vehicles) {
                    if (!v.alive) continue
                    val vx = if (v.isStatic) v.fixedCoord else if (v.laneAxisX) v.pos else v.fixedCoord
                    val vz = if (v.isStatic) v.pos else if (v.laneAxisX) v.fixedCoord else v.pos
                    val vy = TerrainSampler.getGroundHeight(vx, vz)
                    if (y + 1.95f < vy - 0.5f || y > vy + v.bodyHeight - 0.2f) continue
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
                    val push = pushBotOutOfBox(rx, rz, radius, vx - hw, vx + hw, vz - hl, vz + hl)
                    rx = push.first
                    rz = push.second
                }
            }
        }
        return rx to rz
    }

    private fun pushBotOutOfBox(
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
            val dL = abs(rx - minX)
            val dR = abs(maxX - rx)
            val dB = abs(rz - minZ)
            val dF = abs(maxZ - rz)
            val m = min(min(dL, dR), min(dB, dF))
            when (m) {
                dL -> (minX - radius) to rz
                dR -> (maxX + radius) to rz
                dB -> rx to (minZ - radius)
                else -> rx to (maxZ + radius)
            }
        }
    }
}
