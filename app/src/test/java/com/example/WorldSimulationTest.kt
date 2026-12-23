package com.example

import com.example.game.engine.BoxCollider
import com.example.game.engine.SoundType
import com.example.game.engine.TerrainSampler
import com.example.game.engine.WorldConstants
import com.example.game.engine.WorldNavGraph
import com.example.game.engine.WorldSimulation
import com.example.game.engine.hasLineOfSight
import com.example.game.model.BotAiState
import com.example.game.model.BotDifficulty
import com.example.game.model.GameMode
import com.example.game.model.GameSettings
import com.example.game.model.MatchPhase
import com.example.game.model.TeamSide
import com.example.game.model.WeaponType
import com.example.game.model.WorldSector
import com.example.game.data.SettingsRepository
import com.example.game.model.HudControlPlacement
import com.example.game.model.HudElementId
import com.example.game.model.LobbyZoneFocus
import com.example.game.model.defaultHudLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldSimulationTest {

    @Test
    fun sectors_classifyDistinctWorldRegions() {
        assertEquals(WorldSector.METROPOLIS, TerrainSampler.classifySector(-20f, -20f))
        assertEquals(WorldSector.MEGA_LAB, TerrainSampler.classifySector(195f, -195f))
        assertEquals(WorldSector.ABANDONED_INDUSTRY, TerrainSampler.classifySector(-195f, 195f))
        assertEquals(WorldSector.WOODEN_VILLAGE, TerrainSampler.classifySector(195f, 195f))
    }

    @Test
    fun rebuiltArenas_haveDistinctTerrainElevationsAndMountainHorizon() {
        val labY = TerrainSampler.getGroundHeight(WorldConstants.LAB_FACILITY_CX, WorldConstants.LAB_FACILITY_CZ)
        assertEquals(0.8f, labY, 0.02f)

        val industryY = TerrainSampler.getGroundHeight(WorldConstants.INDUSTRY_CX, WorldConstants.INDUSTRY_CZ)
        assertEquals(0.25f, industryY, 0.02f)

        val villageY = TerrainSampler.getGroundHeight(WorldConstants.VILLAGE_CX, WorldConstants.VILLAGE_CZ)
        assertEquals(0.4f, villageY, 0.02f)
        assertTrue(TerrainSampler.isVillageDirtRoad(WorldConstants.VILLAGE_CX, WorldConstants.VILLAGE_CZ))

        val outerMountainY = TerrainSampler.getGroundHeight(330f, 330f)
        assertTrue("Expected perimeter mountains above 15m, got $outerMountainY", outerMountainY > 15f)
    }

    @Test
    fun lineOfSight_andNavGraph_blockVisionAndRouteAroundWalls() {
        val wall = BoxCollider(-5f, 5f, -12f, -8f, 0f, 20f)
        val colliders = listOf(wall)

        assertFalse(
            "Building wall must block bot LOS",
            hasLineOfSight(0f, 1.5f, 0f, 0f, 1.5f, -25f, colliders)
        )
        assertTrue(
            "Open corridor must permit LOS",
            hasLineOfSight(12f, 1.5f, 0f, 12f, 1.5f, -25f, colliders)
        )

        val nav = WorldNavGraph()
        nav.rebuild(colliders)
        val px = FloatArray(32)
        val pz = FloatArray(32)
        val len = nav.findPath(0f, 0f, 0f, -25f, px, pz)
        assertTrue("A* path should find waypoints around obstacle", len >= 1)
    }

    @Test
    fun botAi_hasNoOmniscience_respectsWalls_reactsToSoundAndLkp() {
        val wall = BoxCollider(-10f, 10f, -28f, -22f, 0f, 18f)
        val sim = WorldSimulation()
        sim.attachColliders(listOf(wall))
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.NORMAL, botCount = 4),
            skipCountdown = true
        )

        for (i in sim.bots.indices) sim.bots[i].active = (i == 0)
        val bot = sim.bots[0]
        bot.team = TeamSide.RED
        bot.alive = true
        bot.x = 0f; bot.z = -35f; bot.y = TerrainSampler.getGroundHeight(0f, -35f)
        bot.yawDeg = 180f
        bot.hasVisualTarget = false
        bot.aiState = BotAiState.PATROL
        bot.decisionTimer = 0f

        sim.playerX = 0f; sim.playerZ = -10f; sim.playerY = TerrainSampler.getGroundHeight(0f, -10f)
        sim.step(0.05f)
        assertFalse("Bot behind solid wall & facing away must NOT detect player", bot.hasVisualTarget)

        bot.x = 0f; bot.z = -18f; bot.yawDeg = 0f
        bot.decisionTimer = 0f
        repeat(6) { sim.step(0.05f) }
        assertTrue("Bot with unobstructed FOV must acquire visual target", bot.hasVisualTarget)
        assertTrue("Bot should enter combat/flank state", bot.aiState == BotAiState.COMBAT || bot.aiState == BotAiState.FLANK)

        sim.playerX = 0f; sim.playerZ = -35f
        bot.decisionTimer = 0f
        repeat(10) { sim.step(0.05f) }
        assertFalse("Bot must lose visual target once wall blocks LOS", bot.hasVisualTarget)
        assertEquals(BotAiState.SEARCH, bot.aiState)
    }

    @Test
    fun botAi_reactsToGunshotSoundAndDamageWithoutCheating() {
        val wall = BoxCollider(-10f, 10f, -28f, -22f, 0f, 18f)
        val sim = WorldSimulation()
        sim.attachColliders(listOf(wall))
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.HARD, botCount = 4),
            skipCountdown = true
        )
        for (i in sim.bots.indices) sim.bots[i].active = (i == 0)
        val bot = sim.bots[0]
        bot.team = TeamSide.RED; bot.alive = true
        bot.x = 0f; bot.z = -35f; bot.yawDeg = 180f
        bot.aiState = BotAiState.IDLE
        bot.decisionTimer = 0f

        sim.botAi.emitSound(-1, TeamSide.BLUE, SoundType.GUNSHOT, 0f, 0f, -15f)
        sim.step(0.05f)
        assertFalse(bot.hasVisualTarget)
        assertTrue(bot.aiState == BotAiState.SUSPICIOUS || bot.aiState == BotAiState.INVESTIGATE)

        sim.botAi.notifyBotDamaged(bot, -1, TeamSide.BLUE, 0f, 0f, -15f, 15f, listOf(wall))
        assertFalse(bot.hasVisualTarget)
        assertEquals(BotAiState.ALERT, bot.aiState)
    }

    @Test
    fun difficultyLevels_scaleAiParametersProgressively() {
        val tiers = listOf(BotDifficulty.EASY, BotDifficulty.NORMAL, BotDifficulty.HARD, BotDifficulty.EXTREME)
        for (i in 0 until tiers.size - 1) {
            assertTrue(tiers[i].visionRange < tiers[i + 1].visionRange)
            assertTrue(tiers[i].accuracy < tiers[i + 1].accuracy)
            assertTrue(tiers[i].reactionDelaySec > tiers[i + 1].reactionDelaySec)
            assertTrue(tiers[i].coverUsageChance < tiers[i + 1].coverUsageChance)
            assertTrue(tiers[i].squadCommsRange < tiers[i + 1].squadCommsRange)
        }
    }

    @Test
    fun allSevenGameModes_rulesAndTransitionsWork() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())

        sim.deployToSector(WorldSector.METROPOLIS, GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, botCount = 6))
        assertEquals(MatchPhase.PREPARATION, sim.matchManager.phase)
        repeat(90) { sim.step(0.05f) }
        assertEquals(MatchPhase.ACTIVE_MATCH, sim.matchManager.phase)

        sim.deployToSector(WorldSector.METROPOLIS, GameSettings(gameMode = GameMode.FREE_FOR_ALL, botCount = 6), skipCountdown = true)
        assertEquals(TeamSide.NONE, sim.matchManager.playerTeam)
        assertTrue(sim.bots.filter { it.active }.all { it.team == TeamSide.NONE })

        sim.deployToSector(WorldSector.METROPOLIS, GameSettings(gameMode = GameMode.DOMINATION, botCount = 4), skipCountdown = true)
        val zoneA = sim.matchManager.zones[0]
        assertTrue(zoneA.active)
        for (b in sim.bots) b.active = false
        sim.playerX = zoneA.x; sim.playerZ = zoneA.z
        repeat(120) { sim.step(0.05f) }
        assertEquals(TeamSide.BLUE, zoneA.owner)
        assertTrue("Domination should award Blue score for held zone", sim.matchManager.blueScore > 0)

        sim.deployToSector(WorldSector.METROPOLIS, GameSettings(gameMode = GameMode.KING_OF_THE_HILL, botCount = 4), skipCountdown = true)
        val hill = sim.matchManager.zones[0]
        for (b in sim.bots) b.active = false
        sim.playerX = hill.x; sim.playerZ = hill.z
        repeat(100) { sim.step(0.05f) }
        assertEquals(TeamSide.BLUE, hill.owner)
        assertTrue(sim.matchManager.blueScore > 0)

        sim.deployToSector(WorldSector.METROPOLIS, GameSettings(gameMode = GameMode.TEAM_ELIMINATION, botCount = 6), skipCountdown = true)
        assertFalse(sim.matchManager.allowsMidMatchRespawn())
        for (b in sim.bots) {
            if (b.active && b.team == TeamSide.RED) b.alive = false
        }
        sim.step(0.05f)
        assertEquals(1, sim.matchManager.blueScore)
        assertEquals(MatchPhase.ROUND_COMPLETED, sim.matchManager.phase)

        sim.deployToSector(WorldSector.METROPOLIS, GameSettings(gameMode = GameMode.SURVIVAL, botCount = 6), skipCountdown = true)
        for (b in sim.bots) {
            if (b.active && b.team == TeamSide.RED) b.alive = false
        }
        repeat(55) { sim.step(0.05f) }
        assertEquals(2, sim.matchManager.wave)

        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TRAINING, botCount = 4, trainingMovingTargets = false),
            skipCountdown = true
        )
        assertTrue(sim.bots.filter { it.active }.all { it.stationaryTarget })
        val initialAmmo = sim.ammo
        sim.input.firing = true
        sim.step(0.016f)
        assertEquals(initialAmmo - 1, sim.ammo)
        assertTrue("Firing must engage raised weapon shoot stance timer", sim.shootStanceTimer > 0.5f)
        sim.input.firing = false
        sim.input.requestedWeapon = WeaponType.RAIL_LANCE
        sim.step(0.016f)
        assertEquals(WeaponType.RAIL_LANCE, sim.currentWeapon)
    }

    @Test
    fun liveLobbyShowcase_spinsOperative_toursLabZones_andMovesDrones() {
        val sim = WorldSimulation()
        assertTrue(sim.isLobbyPreview)

        val initialYaw = sim.lobbyYawDeg
        val droneStartAngle = sim.drones[0].angle
        val initCamX = sim.camX
        sim.rotateLobbyCharacter(120f)
        repeat(20) { sim.step(0.05f) }

        assertTrue("Lobby turntable should spin character when dragged", sim.lobbyYawDeg != initialYaw)
        assertFalse("Lobby must NOT emit black floor smoke bubbles", sim.particles.any { it.active })
        assertTrue("Lobby drones should patrol continuously", sim.drones[0].angle != droneStartAngle)

        sim.setLobbyFocusZone(LobbyZoneFocus.ARMORY)
        assertNotEquals("Armory camera focus must shift view", initCamX, sim.camX, 0.05f)
        sim.setLobbyFocusZone(LobbyZoneFocus.GARAGE)
        assertTrue("Vehicle bay camera must face right bay", sim.camLookX > sim.playerX)
        sim.setLobbyFocusZone(LobbyZoneFocus.HELIPAD)
        assertTrue("Helipad camera must look toward rear helipad", sim.camLookZ < sim.playerZ)

        sim.deployToSector(WorldSector.MEGA_LAB, GameSettings(botCount = 6), skipCountdown = true)
        assertFalse(sim.isLobbyPreview)
        sim.enterLobby()
        assertTrue(sim.isLobbyPreview)
        assertTrue(sim.bots.none { it.active })
    }

    @Test
    fun solidStructuresAndVehicles_blockPlayer_andVehiclesHelisExplodeWhenDestroyed() {
        val sim = WorldSimulation()
        val solidBuilding = BoxCollider(-4f, 4f, -14f, -6f, 0f, 16f)
        sim.attachColliders(listOf(solidBuilding))
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TRAINING, botCount = 4, trainingMovingTargets = false),
            skipCountdown = true
        )
        for (b in sim.bots) b.active = false

        // Walk player directly into the solid building collider
        sim.playerX = 0f; sim.playerZ = -4f; sim.playerYawDeg = 180f
        sim.input.moveY = 1f
        repeat(30) { sim.step(0.04f) }
        assertTrue("Player must NOT pass inside solid structure collider", sim.playerZ >= -6f - 0.1f)
        sim.input.moveY = 0f

        // Jump should elevate player and blend airborne knee bend
        sim.input.jumpPressed = true
        repeat(5) { sim.step(0.03f) }
        assertTrue("Jumping should activate airborne leg knee-bend blend", sim.jumpAirBlend > 0.1f)
        sim.input.jumpPressed = false

        // Shoot parked tank repeatedly until it explodes
        val tank = sim.vehicles.first { it.isStatic && it.isTank }
        val tx = tank.fixedCoord
        val tz = tank.pos
        val ty = TerrainSampler.getGroundHeight(tx, tz) + 1.1f
        sim.projectiles[0].apply {
            active = true
            shooterId = -1
            shooterTeam = TeamSide.BLUE
            x = tx; y = ty; z = tz
            vx = 0f; vy = 0f; vz = 0f
            damage = 500f
            life = 1f
        }
        val scoreBefore = sim.matchManager.playerScore
        sim.step(0.02f)
        assertFalse("Tank should be destroyed after lethal projectile impact", tank.alive)
        assertTrue("Destroying armored tank should award tactical score", sim.matchManager.playerScore > scoreBefore)
        assertTrue("Explosion must spawn blast smoke & spark particles", sim.particles.count { it.active } >= 10)
        assertTrue("Explosion should trigger dynamic flash illumination", sim.explosionFlashAlpha > 0f)

        // Shoot helicopter in flight until it explodes
        val heli = sim.helicopters.first()
        val hx = heli.centerX + kotlin.math.cos(heli.angle) * heli.radius
        val hz = heli.centerZ + kotlin.math.sin(heli.angle) * heli.radius
        val hy = heli.altitude + kotlin.math.sin(sim.worldTimeSec * 1.5f + heli.angle) * 1.4f
        sim.projectiles[1].apply {
            active = true
            shooterId = -1
            shooterTeam = TeamSide.BLUE
            x = hx; y = hy; z = hz
            vx = 0f; vy = 0f; vz = 0f
            damage = 400f
            life = 1f
        }
        sim.step(0.02f)
        assertFalse("Gunship helicopter should explode when HP reaches 0", heli.alive)
    }

    @Test
    fun hudLayoutEncoding_roundTripsCustomPositionsAndScales() {
        val custom = defaultHudLayout().toMutableMap()
        custom[HudElementId.FIRE_BUTTON] = HudControlPlacement(0.84f, 0.72f, 1.35f)
        custom[HudElementId.JOYSTICK] = HudControlPlacement(0.18f, 0.68f, 0.85f)

        val encoded = SettingsRepository.encodeHudLayout(custom)
        val decoded = SettingsRepository.decodeHudLayout(encoded)

        assertEquals(0.84f, decoded.getValue(HudElementId.FIRE_BUTTON).normX, 0.001f)
        assertEquals(0.72f, decoded.getValue(HudElementId.FIRE_BUTTON).normY, 0.001f)
        assertEquals(1.35f, decoded.getValue(HudElementId.FIRE_BUTTON).scale, 0.001f)
        assertEquals(0.18f, decoded.getValue(HudElementId.JOYSTICK).normX, 0.001f)
        assertEquals(0.85f, decoded.getValue(HudElementId.JOYSTICK).scale, 0.001f)
    }

    @Test
    fun radar_exposesOpponentsOnlyWhileShooting_andHidesWhenSilent() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.NORMAL, botCount = 4),
            skipCountdown = true
        )
        for (i in sim.bots.indices) sim.bots[i].active = (i < 2)
        val enemy = sim.bots[0].apply {
            team = TeamSide.RED
            alive = true
            x = 12f; z = -20f; y = TerrainSampler.getGroundHeight(12f, -20f)
            yawDeg = 180f
            hasVisualTarget = false
            radarExposeTimer = 0f
            aiState = BotAiState.PATROL
        }
        val ally = sim.bots[1].apply {
            team = TeamSide.BLUE
            alive = true
            x = -12f; z = -20f; y = TerrainSampler.getGroundHeight(-12f, -20f)
            radarExposeTimer = 0f
        }

        // Silent enemy must NOT show on radar; ally stays visible
        val silentHud = sim.buildHudSnapshot(60)
        assertTrue("Allies should remain visible on team radar", silentHud.radarBlips.any { it.team == TeamSide.BLUE })
        assertFalse("Silent opponent must NOT appear on radar", silentHud.radarBlips.any { it.team == TeamSide.RED })

        // Force enemy to actively fire -> radar exposes opponent
        sim.playerX = 12f; sim.playerZ = -5f; sim.playerY = TerrainSampler.getGroundHeight(12f, -5f)
        enemy.yawDeg = 0f
        enemy.hasVisualTarget = true
        enemy.targetId = -1
        enemy.reactionTimer = 0f
        enemy.fireTimer = 0f
        enemy.decisionTimer = 0f
        enemy.aiState = BotAiState.COMBAT
        sim.step(0.05f)

        assertTrue("Shooting bot should trigger radarExposeTimer", enemy.radarExposeTimer > 0f)
        val shootingHud = sim.buildHudSnapshot(60)
        assertTrue("Opponent must appear on radar while shooting", shootingHud.radarBlips.any { it.team == TeamSide.RED })

        // Stop firing (enemy loses target / alive = true but not firing) -> timer decays and blip leaves radar
        enemy.hasVisualTarget = false
        enemy.aiState = BotAiState.PATROL
        enemy.fireTimer = 5f
        repeat(15) { sim.step(0.05f) } // 0.75s > 0.55s expose window
        assertEquals(0f, enemy.radarExposeTimer, 0.001f)
        val stoppedHud = sim.buildHudSnapshot(60)
        assertFalse("Opponent must leave radar after stopping fire", stoppedHud.radarBlips.any { it.team == TeamSide.RED })
        assertTrue(ally.alive)
    }

    @Test
    fun labWarehouse_keepsAllCameraZonesStrictlyInsideSealedWalls() {
        val sim = WorldSimulation()
        val lx = WorldSimulation.LAB_CENTER_X
        val lz = WorldSimulation.LAB_CENTER_Z
        assertTrue("Lab must be isolated well outside combat arena far clip", lx >= 800f)

        for (focus in LobbyZoneFocus.entries) {
            sim.setLobbyFocusZone(focus)
            assertTrue("Camera X for $focus inside lab walls", sim.camX in (lx - 22f)..(lx + 22f))
            assertTrue("Camera Z for $focus inside lab walls", sim.camZ in (lz - 21f)..(lz + 17f))
            assertTrue("Camera Y for $focus inside lab floor/ceiling", sim.camY in 0.5f..11.8f)
            assertTrue("Look target X for $focus inside lab walls", sim.camLookX in (lx - 22f)..(lx + 22f))
            assertTrue("Look target Z for $focus inside lab walls", sim.camLookZ in (lz - 21f)..(lz + 17f))
        }
    }

    @Test
    fun hostilePatrolDrones_canBeShotDownMidAir_andAwardEliminationScore() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.NORMAL, botCount = 4),
            skipCountdown = true
        )
        for (b in sim.bots) b.active = false

        val hostileDrone = sim.drones.first { it.isHostile }
        assertTrue(hostileDrone.alive)
        val dx = hostileDrone.centerX + kotlin.math.cos(hostileDrone.angle) * hostileDrone.radius
        val dz = hostileDrone.centerZ + kotlin.math.sin(hostileDrone.angle) * hostileDrone.radius
        val dy = hostileDrone.altitude + kotlin.math.sin(sim.worldTimeSec * 2.4f + hostileDrone.angle) * 0.9f

        sim.projectiles[0].apply {
            active = true
            shooterId = -1
            shooterTeam = TeamSide.BLUE
            x = dx; y = dy; z = dz
            vx = 0f; vy = 0f; vz = 0f
            damage = hostileDrone.maxHp + 40f
            life = 1f
        }
        val scoreBefore = sim.matchManager.playerScore
        sim.step(0.02f)

        assertFalse("Hostile patrol drone should be destroyed mid-air when HP reaches 0", hostileDrone.alive)
        assertTrue("Destroying patrol drone should award player score", sim.matchManager.playerScore > scoreBefore)
        assertTrue("Destroyed drone should emit fire/smoke explosion particles", sim.particles.any { it.active })
        assertTrue("Lab display drone should remain non-hostile", sim.drones.any { !it.isHostile })
    }

    @Test
    fun aimAssistAndTargetMarkers_lockOntoVisibleEnemy_andProjectHeadBar() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.NORMAL, botCount = 4),
            skipCountdown = true
        )
        for (i in sim.bots.indices) sim.bots[i].active = (i == 0)

        sim.playerX = 0f
        sim.playerZ = 0f
        sim.playerY = TerrainSampler.getGroundHeight(0f, 0f)
        sim.playerYawDeg = 0f // facing +Z (sin 0 = 0, cos 0 = 1 -> forward = (0, 0, +1))
        sim.cameraPitchDeg = 0f

        val enemy = sim.bots[0].apply {
            team = TeamSide.RED
            alive = true
            x = 0.0f
            z = 18f
            y = TerrainSampler.getGroundHeight(0.0f, 18f)
            health = 60f
            maxHealth = 100f
            aiState = BotAiState.IDLE
        }

        sim.viewFovDeg = 62f
        sim.viewAspect = 16f / 9f
        repeat(6) { sim.step(0.03f) }

        val hud = sim.buildHudSnapshot(60)
        assertTrue("Aim assist should lock onto enemy near reticle", hud.hasAimAssistLock)
        val marker = hud.targetMarkers.firstOrNull { it.isEnemy }
        assertTrue("Visible enemy must emit an overhead head-bar marker", marker != null)
        assertEquals(0.6f, marker!!.hpFraction, 0.02f)
        assertTrue("Marker X must lie inside viewport", marker.screenX in 0.05f..0.95f)
        assertTrue("Marker Y must lie inside viewport", marker.screenY in 0.05f..0.88f)
        assertTrue(enemy.alive)
    }

    @Test
    fun garageTurntable_autoRotatesAndRespondsToDrag() {
        val sim = WorldSimulation()
        assertTrue(sim.isLobbyPreview)

        val autoBefore = sim.garageTurntableYawDeg
        repeat(10) { sim.step(0.05f) }
        assertNotEquals("Garage tank turntable should rotate automatically in lobby", autoBefore, sim.garageTurntableYawDeg, 0.5f)

        sim.setLobbyFocusZone(LobbyZoneFocus.GARAGE)
        val opYawBefore = sim.lobbyYawDeg
        val tankYawBefore = sim.garageTurntableYawDeg
        sim.rotateLobbyCharacter(100f)
        assertNotEquals("Dragging in GARAGE focus must spin the tank turntable", tankYawBefore, sim.garageTurntableYawDeg, 1f)
        assertEquals("Dragging in GARAGE focus should leave operative turntable yaw unchanged", opYawBefore, sim.lobbyYawDeg, 0.001f)
    }

    @Test
    fun skyAim_crouchBlend_andJetpackCombustionFlameWork() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TRAINING, botCount = 4),
            skipCountdown = true
        )
        for (b in sim.bots) b.active = false

        // Steep upward pitch (-65 deg) must elevate camLookY well above camY for shooting sky drones
        sim.cameraPitchDeg = -65f
        sim.step(0.02f)
        assertTrue("Steep negative pitch should aim high above camera (${sim.camLookY} vs ${sim.camY})", sim.camLookY > sim.camY + 18f)

        // Grounded crouch toggles smooth crouchBlend toward 1.0
        sim.input.crouching = true
        repeat(12) { sim.step(0.05f) }
        assertTrue("Grounded crouch must blend crouchBlend near 1.0, got ${sim.crouchBlend}", sim.crouchBlend > 0.85f)
        sim.input.crouching = false

        // Initial jump launches upward; holding jump mid-air opens jetpack thrust with sleek ion sparks (zero fxKind == 4 red spheres)
        sim.input.jumpPressed = true
        sim.step(0.03f)
        sim.input.jumpPressed = true
        repeat(4) { sim.step(0.03f) }
        assertTrue("Mid-air jetpack thrust must activate thruster burst timer", sim.jetpackBurstTimer > 0f)
        assertTrue(
            "Mid-air jetpack thrust must emit velocity-aligned cyan-white ion sparks (fxKind == 0)",
            sim.particles.any { it.active && it.fxKind == 0 }
        )
        assertFalse(
            "Jetpack thrust must NOT spawn legacy red sphere meatballs (fxKind == 4)",
            sim.particles.any { it.active && it.fxKind == 4 }
        )
    }

    @Test
    fun hostilePatrolDrones_activelyFirePlasmaBoltsAtPlayerInMatch() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.NORMAL, botCount = 4),
            skipCountdown = true
        )
        for (b in sim.bots) b.active = false

        val drone = sim.drones.first { it.isHostile }
        drone.alive = true
        drone.fireTimer = 0f
        val dx = drone.centerX + kotlin.math.cos(drone.angle) * drone.radius
        val dz = drone.centerZ + kotlin.math.sin(drone.angle) * drone.radius
        sim.playerX = dx + 10f
        sim.playerZ = dz
        sim.playerY = TerrainSampler.getGroundHeight(sim.playerX, sim.playerZ)

        sim.step(0.03f)
        assertTrue(
            "Hostile patrol drone should fire downward plasma projectiles at unobstructed player",
            sim.projectiles.any { it.active && it.shooterId == -50 && it.shooterTeam == TeamSide.RED && it.vy < 0f }
        )
    }

    @Test
    fun helipadAndArmoryTurntables_autoRotateAndRespondToFocusDrag() {
        val sim = WorldSimulation()
        assertTrue(sim.isLobbyPreview)

        val jetBefore = sim.helipadTurntableYawDeg
        val armoryBefore = sim.armoryTurntableYawDeg
        repeat(8) { sim.step(0.05f) }
        assertNotEquals("Helipad jet turntable should auto-rotate in lobby", jetBefore, sim.helipadTurntableYawDeg, 0.5f)
        assertNotEquals("Armory weapon turntable should auto-rotate in lobby", armoryBefore, sim.armoryTurntableYawDeg, 0.5f)

        val opBefore = sim.lobbyYawDeg
        sim.setLobbyFocusZone(LobbyZoneFocus.HELIPAD)
        val jetDragStart = sim.helipadTurntableYawDeg
        sim.rotateLobbyCharacter(90f)
        assertNotEquals("Dragging in HELIPAD focus should spin jet turntable", jetDragStart, sim.helipadTurntableYawDeg, 1f)
        assertEquals("Dragging in HELIPAD focus must not spin operative", opBefore, sim.lobbyYawDeg, 0.001f)

        sim.setLobbyFocusZone(LobbyZoneFocus.ARMORY)
        val armoryDragStart = sim.armoryTurntableYawDeg
        sim.rotateLobbyCharacter(-90f)
        assertNotEquals("Dragging in ARMORY focus should spin weapon rack turntable", armoryDragStart, sim.armoryTurntableYawDeg, 1f)
        assertEquals("Dragging in ARMORY focus must not spin operative", opBefore, sim.lobbyYawDeg, 0.001f)
    }

    @Test
    fun teamEliminationClockTiebreaker_usesRemainingTeamHealth() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_ELIMINATION, botCount = 4),
            skipCountdown = true
        )
        // Leave 1 injured Blue (player alive, 0 blue bots) vs 1 injured Red bot with lower HP
        for (i in sim.bots.indices) {
            val b = sim.bots[i]
            if (!b.active) continue
            if (b.team == TeamSide.BLUE) {
                b.alive = false
            } else if (i == 1) {
                b.alive = true
                b.health = 25f
            } else {
                b.alive = false
            }
        }
        sim.matchManager.matchTimeRemainingSec = 0.01f
        sim.step(0.05f)
        assertEquals(MatchPhase.ROUND_COMPLETED, sim.matchManager.phase)
        assertEquals("Blue (100 HP) should win equal-survivor clock tiebreak over Red (25 HP)", 1, sim.matchManager.blueScore)
    }

    @Test
    fun botCoverFlag_resetsAfterCoverDurationSoBotCanReposition() {
        val wall = BoxCollider(-8f, 8f, -20f, -14f, 0f, 12f)
        val sim = WorldSimulation()
        sim.attachColliders(listOf(wall))
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.HARD, botCount = 4),
            skipCountdown = true
        )
        for (i in sim.bots.indices) sim.bots[i].active = (i == 0)
        val bot = sim.bots[0].apply {
            team = TeamSide.RED
            alive = true
            x = 0f; z = -26f; y = TerrainSampler.getGroundHeight(0f, -26f)
            hasCover = true
            inCoverTimer = 0.05f
            pathLen = 1
            pathIdx = 1
            hasVisualTarget = false
            searchTimer = 0f
            decisionTimer = 0f
        }
        repeat(4) { sim.step(0.05f) }
        assertFalse("Stale hasCover flag should clear once cover maneuver ends", bot.hasCover)
    }

    @Test
    fun explosionsAndBulletCollisions_spawnFieryColorsWithoutBlackSmoke() {
        val wall = BoxCollider(-5f, 5f, -5f, -2f, 0f, 16f)
        val sim = WorldSimulation()
        sim.attachColliders(listOf(wall))
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TRAINING, botCount = 4),
            skipCountdown = true
        )
        for (b in sim.bots) b.active = false

        // Trigger a bullet wall collision (wall is 2m ahead at z = -5..-2)
        sim.playerX = 0f; sim.playerZ = 0f; sim.playerYawDeg = 180f; sim.cameraPitchDeg = 0f
        sim.input.firing = true
        repeat(3) { sim.step(0.05f) }
        sim.input.firing = false

        val wallHitParticles = sim.particles.filter { it.active && it.fxKind != 3 }
        assertTrue("Bullet impact must spawn collision sparks and fiery flash", wallHitParticles.isNotEmpty())
        assertTrue("Bullet collisions must NEVER spawn smoke puffs", wallHitParticles.none { it.isSmoke })
        assertTrue(
            "Bullet wall collision must emit fiery orange flash (fxKind == 1)",
            wallHitParticles.any { it.fxKind == 1 && it.r >= 0.9f }
        )

        // Trigger a grenade explosion (fuse = 1.45s -> step 1.50s to inspect active blast)
        for (fx in sim.particles) fx.active = false
        sim.input.grenadeRequested = true
        repeat(30) { sim.step(0.05f) }

        val blastParticles = sim.particles.filter { it.active && it.fxKind != 3 }
        assertTrue("Grenade detonation must spawn active fireball/ember particles", blastParticles.isNotEmpty())
        assertTrue(
            "All explosion fireballs and ember plumes must have warm fiery red/orange channel and short ember lifetime",
            blastParticles.all { it.r >= 0.9f && it.maxLife <= 0.75f }
        )
    }

    @Test
    fun jumpButton_shortTapJumpsNormally_andLongHoldAtLeast020SecOpensPropulsion() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TRAINING, botCount = 4),
            skipCountdown = true
        )
        for (b in sim.bots) b.active = false
        for (fx in sim.particles) fx.active = false

        // 1. Short tap (< 0.20s): jumps normally, zero jetpack combustion flames, zero fuel spent
        sim.input.jumpHeld = true
        sim.input.jumpPressed = true
        repeat(3) { sim.step(0.03f) } // 0.09s < 0.20s
        sim.input.jumpHeld = false
        sim.input.jumpPressed = false
        sim.step(0.03f)
        assertFalse("Player should be airborne from normal tap jump", sim.isGrounded)
        assertEquals("Short tap must not spend jetpack fuel", 1.0f, sim.jetFuel, 0.001f)
        assertFalse(
            "Short tap (< 0.20s) must NOT ignite jetpack propulsion flames",
            sim.particles.any { it.active && it.fxKind == 4 }
        )

        // Land cleanly
        repeat(45) { sim.step(0.04f) }
        assertTrue(sim.isGrounded)
        for (fx in sim.particles) fx.active = false

        // 2. Long hold (>= 0.20s): opens ~0.20s+ ion propulsion burst with fxKind == 0 sparks and thruster timer
        sim.input.jumpHeld = true
        sim.input.jumpPressed = true
        repeat(9) { sim.step(0.03f) } // 0.27s >= 0.20s
        assertTrue("Long hold (>= 0.20s) on Jump must engage jetpackBurstTimer", sim.jetpackBurstTimer > 0f)
        assertTrue(
            "Long hold (>= 0.20s) on Jump must emit cyan-white ion spark streaks (fxKind == 0)",
            sim.particles.any { it.active && it.fxKind == 0 }
        )
        assertFalse(
            "Long hold must NOT spawn legacy red sphere meatballs (fxKind == 4)",
            sim.particles.any { it.active && it.fxKind == 4 }
        )
        assertTrue("Long-hold propulsion burst must consume jetpack fuel", sim.jetFuel < 1.0f)
        sim.input.jumpHeld = false
        sim.input.jumpPressed = false
    }

    @Test
    fun duskPreset_producesDuskLabelAndLowNightFactor() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TRAINING, botCount = 4, timePreset = com.example.game.model.TimePreset.DUSK),
            skipCountdown = true
        )
        sim.step(0.02f)
        assertEquals("DUSK", sim.atmosphere.timeLabel)
        assertTrue("DUSK nightFactor should stay low (< 0.30f), got ${sim.atmosphere.nightFactor}", sim.atmosphere.nightFactor < 0.30f)
    }

    @Test
    fun explosionShockwave_shakesCamera_throwsPlayerAndBots_andSpawnsBlastVfx() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.NORMAL, botCount = 4),
            skipCountdown = true
        )
        for (i in sim.bots.indices) sim.bots[i].active = (i == 0)

        sim.playerX = 0f; sim.playerZ = 0f
        sim.playerY = TerrainSampler.getGroundHeight(0f, 0f)
        sim.playerYawDeg = 0f // facing +Z

        val bot = sim.bots[0].apply {
            team = TeamSide.RED
            alive = true
            x = 0f; z = 8f
            y = TerrainSampler.getGroundHeight(0f, 8f)
            aiState = BotAiState.PATROL
        }

        // Plant grenade directly between player (0, 0) and bot (0, 8) at (0, 4) about to detonate
        sim.grenades[0].apply {
            active = true
            throwerId = -1
            team = TeamSide.BLUE
            x = 0f; y = TerrainSampler.getGroundHeight(0f, 4f) + 0.3f; z = 4f
            vx = 0f; vy = 0f; vz = 0f
            fuseSec = 0.01f
        }

        sim.step(0.03f)
        assertTrue("Explosion must trigger trauma camera shake", sim.cameraShakeTrauma > 0.5f)
        assertTrue("Shockwave must throw player backward away from blast", sim.playerKnockVz < -4f)
        assertTrue("Shockwave must throw bot backward away from blast", bot.knockVz > 4f)
        assertTrue("Shockwave ring pool must spawn active expanding wave", sim.shockwaveRings.any { it.active })
        assertTrue("Explosion must launch physical blast debris shards", sim.debrisChunks.any { it.active })
        assertTrue("Enemy bot within high-power blast should take heavy damage", bot.health < bot.maxHealth - 60f)
        assertTrue("Player grenade blast damaging an opponent must trigger hit marker", sim.hitMarkerTimer > 0f)
    }

    @Test
    fun grenadeAndVehicles_collideSolidlyWithWallsWithoutPassingThrough() {
        val wall = BoxCollider(-6f, 6f, -10f, -6f, 0f, 20f)
        val sim = WorldSimulation()
        sim.attachColliders(listOf(wall))
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TRAINING, botCount = 4),
            skipCountdown = true
        )
        for (b in sim.bots) b.active = false

        // Launch grenade directly into solid wall at z = -6
        sim.grenades[0].apply {
            active = true
            throwerId = -1
            team = TeamSide.BLUE
            x = 0f; y = 1.6f; z = -4.5f
            vx = 0f; vy = 0.5f; vz = -18f
            fuseSec = 2.0f
        }
        repeat(6) { sim.step(0.03f) }
        assertTrue("Grenade must bounce back off wall (z >= -6.0f), got ${sim.grenades[0].z}", sim.grenades[0].z >= -6.0f)

        // Place vehicle moving toward wall -> vehicle must never penetrate into solid collider
        val testVeh = sim.vehicles.first { !it.isStatic && !it.laneAxisX }
        testVeh.alive = true
        testVeh.pos = -1.5f
        testVeh.dir = -1f
        // Shift wall onto testVeh's lane x = testVeh.fixedCoord
        val laneWall = BoxCollider(testVeh.fixedCoord - 4f, testVeh.fixedCoord + 4f, -10f, -6f, 0f, 20f)
        sim.attachColliders(listOf(laneWall))
        repeat(20) { sim.step(0.05f) }
        assertTrue(
            "Moving vehicle must stop/reverse cleanly before building wall, pos=${testVeh.pos}",
            testVeh.pos > -6f + testVeh.halfLength - 0.1f
        )
    }

    @Test
    fun botDifficulty_keepsEqualHealth_tracksGunfireShooter_andDronesFireSlowHeavyShots() {
        for (tier in BotDifficulty.entries) {
            assertEquals("Increasing bot difficulty must NOT inflate health", 1.0f, tier.healthMultiplier, 0.001f)
        }

        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.HARD, botCount = 4),
            skipCountdown = true
        )
        for (i in sim.bots.indices) sim.bots[i].active = (i == 0)
        val bot = sim.bots[0].apply {
            team = TeamSide.RED; alive = true
            x = 0f; z = -40f; y = TerrainSampler.getGroundHeight(0f, -40f)
            yawDeg = 180f
            aiState = BotAiState.PATROL
        }

        // Player fires weapon -> gunfire sound emits and draws nearby bot cleanly toward shooter
        sim.playerX = 0f; sim.playerZ = -5f; sim.playerY = TerrainSampler.getGroundHeight(0f, -5f)
        sim.botAi.emitSound(-1, TeamSide.BLUE, SoundType.GUNSHOT, sim.playerX, sim.playerY, sim.playerZ)
        repeat(8) { sim.step(0.05f) }
        assertTrue(
            "Bot hearing gunfire should lock investigation onto shooter and advance",
            bot.suspicionLevel >= 0.7f && (bot.investigateZ > -10f || bot.hasVisualTarget)
        )

        // Patrol Drone fires slow cadence (>= 2.5s) but stronger damage (>= 26)
        for (b in sim.bots) b.active = false
        for (p in sim.projectiles) p.active = false
        val drone = sim.drones.first { it.isHostile }.apply {
            alive = true
            fireTimer = 0f
        }
        val dx = drone.centerX + kotlin.math.cos(drone.angle) * drone.radius
        val dz = drone.centerZ + kotlin.math.sin(drone.angle) * drone.radius
        sim.playerX = dx + 8f; sim.playerZ = dz
        sim.playerY = TerrainSampler.getGroundHeight(sim.playerX, sim.playerZ)
        sim.step(0.03f)

        val droneShot = sim.projectiles.firstOrNull { it.active && it.shooterId == -50 }
        assertTrue("Hostile drone should fire plasma shot", droneShot != null)
        assertTrue("Drone shot should deal stronger damage (>= 25), got ${droneShot!!.damage}", droneShot.damage >= 25f)
        assertTrue("Drone fire rate should be slow (>= 2.5s cooldown), got ${drone.fireTimer}", drone.fireTimer >= 2.5f)
    }

    @Test
    fun rebuiltSectors_spawnZonesAndNavGraphSupportCombatInAllArenas() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        val nav = WorldNavGraph()
        nav.rebuild(emptyList())
        val px = FloatArray(32)
        val pz = FloatArray(32)

        val rebuiltArenas = listOf(
            Triple(WorldSector.MEGA_LAB, WorldConstants.LAB_FACILITY_CX, WorldConstants.LAB_FACILITY_CZ),
            Triple(WorldSector.ABANDONED_INDUSTRY, WorldConstants.INDUSTRY_CX, WorldConstants.INDUSTRY_CZ),
            Triple(WorldSector.WOODEN_VILLAGE, WorldConstants.VILLAGE_CX, WorldConstants.VILLAGE_CZ)
        )

        for ((sector, cx, cz) in rebuiltArenas) {
            sim.deployToSector(
                sector,
                GameSettings(gameMode = GameMode.DOMINATION, botCount = 6),
                skipCountdown = true
            )
            assertEquals("Player should spawn inside $sector", sector, TerrainSampler.classifySector(sim.playerX, sim.playerZ))
            val zoneA = sim.matchManager.zones[0]
            assertTrue("Domination Zone A must be active in $sector", zoneA.active)
            assertEquals("Zone A should reside inside $sector", sector, TerrainSampler.classifySector(zoneA.x, zoneA.z))

            sim.deployToSector(
                sector,
                GameSettings(gameMode = GameMode.KING_OF_THE_HILL, botCount = 6),
                skipCountdown = true
            )
            val hill = sim.matchManager.zones[0]
            assertTrue("KOTH hill must be active in $sector", hill.active)
            assertEquals("KOTH hill should reside inside $sector", sector, TerrainSampler.classifySector(hill.x, hill.z))

            val pathLen = nav.findPath(cx - 24f, cz - 24f, cx + 24f, cz + 24f, px, pz)
            assertTrue("NavGraph must connect opposing corners in $sector", pathLen >= 1)
        }
    }

    @Test
    fun playerGrenadeThrow_tracksTargetAndReliablyDamagesOpponents() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, difficulty = BotDifficulty.NORMAL, botCount = 4),
            skipCountdown = true
        )
        for (i in sim.bots.indices) sim.bots[i].active = (i == 0)

        sim.playerX = 0f; sim.playerZ = 0f
        sim.playerY = TerrainSampler.getGroundHeight(0f, 0f)
        sim.playerYawDeg = 0f // facing +Z
        sim.cameraPitchDeg = 6f

        val targetBot = sim.bots[0].apply {
            team = TeamSide.RED
            alive = true
            maxHealth = 120f
            health = 120f
            x = 1.2f; z = 14.5f
            y = TerrainSampler.getGroundHeight(1.2f, 14.5f)
            aiState = BotAiState.IDLE
        }

        sim.input.grenadeRequested = true
        repeat(60) {
            sim.step(0.03f)
        }

        assertTrue(
            "Thrown player grenade should reliably damage aimed opponent (hp=${targetBot.health})",
            targetBot.health < 45f || !targetBot.alive
        )
        assertTrue(
            "Player grenade blast must trigger hit confirmation feedback",
            sim.hitMarkerTimer > 0f || !targetBot.alive
        )
    }

    @Test
    fun oppositeEndSpawnsAndMatchDuration_keepEnemiesDistantAndApplyMinutes() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())

        for (sector in listOf(WorldSector.METROPOLIS, WorldSector.MEGA_LAB, WorldSector.ABANDONED_INDUSTRY, WorldSector.WOODEN_VILLAGE)) {
            sim.deployToSector(
                sector,
                GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, botCount = 8, matchDurationMin = 12),
                skipCountdown = true
            )
            assertEquals("Match duration setting (12 min) must initialize 720s clock", 720f, sim.matchManager.matchTimeRemainingSec, 1f)

            val enemyBots = sim.bots.filter { it.active && it.team == TeamSide.RED }
            assertTrue("Should spawn opposing Red squad in $sector", enemyBots.isNotEmpty())
            for (enemy in enemyBots) {
                val dx = enemy.x - sim.playerX
                val dz = enemy.z - sim.playerZ
                val dist = kotlin.math.sqrt(dx * dx + dz * dz)
                assertTrue(
                    "Opponent in $sector must spawn far on opposite side (>= 75m), got ${dist}m",
                    dist >= 75f
                )
            }
        }

        // Verify Free-For-All also spaces bots far from player
        sim.deployToSector(
            WorldSector.MEGA_LAB,
            GameSettings(gameMode = GameMode.FREE_FOR_ALL, botCount = 8, matchDurationMin = 15),
            skipCountdown = true
        )
        assertEquals("Match duration setting (15 min) must initialize 900s clock", 900f, sim.matchManager.matchTimeRemainingSec, 1f)
        for (bot in sim.bots.filter { it.active }) {
            val dist = kotlin.math.hypot((bot.x - sim.playerX).toDouble(), (bot.z - sim.playerZ).toDouble())
            assertTrue("FFA opponent must not spawn next to player (>= 65m), got ${dist}m", dist >= 65.0)
        }
    }

    @Test
    fun sectorBounds_andBattleRoyaleZone_keepCombatSealedAndEnforceStormDamage() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())

        // 1. Player & bots stay strictly clamped inside active sector bounds even when pushing hard past edge
        for (sector in listOf(WorldSector.METROPOLIS, WorldSector.MEGA_LAB, WorldSector.ABANDONED_INDUSTRY, WorldSector.WOODEN_VILLAGE)) {
            sim.deployToSector(sector, GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, botCount = 6), skipCountdown = true)
            val bounds = WorldConstants.boundsFor(sector)
            assertTrue("Player must spawn inside $sector bounds", bounds.contains(sim.playerX, sim.playerZ))
            for (b in sim.bots.filter { it.active }) {
                assertTrue("Bot must spawn inside $sector bounds", bounds.contains(b.x, b.z))
            }
            sim.playerX = bounds.maxX + 40f
            sim.playerZ = bounds.minZ - 40f
            sim.step(0.05f)
            assertTrue("Player must be clamped inside $sector bounds after step", bounds.contains(sim.playerX, sim.playerZ))
        }

        // 2. Battle Royale initializes solo last-man-standing, shrinks zone, damages out-of-zone units, and tracks alive count
        sim.deployToSector(WorldSector.METROPOLIS, GameSettings(gameMode = GameMode.BATTLE_ROYALE, botCount = 12), skipCountdown = true)
        assertEquals(TeamSide.NONE, sim.matchManager.playerTeam)
        assertFalse(sim.matchManager.allowsMidMatchRespawn())
        val initialAlive = sim.matchManager.getBattleRoyaleAliveCount(sim.bots)
        assertTrue("Battle Royale should start with >= 13 total combatants, got $initialAlive", initialAlive >= 13)
        val startRadius = sim.matchManager.zoneRadius
        repeat(480) {
            sim.health = sim.maxHealth
            sim.shield = sim.maxShield
            sim.step(0.05f)
        }
        assertTrue(
            "Battle Royale safe zone must shrink over time ($startRadius -> ${sim.matchManager.zoneRadius}, phase=${sim.matchManager.phase})",
            sim.matchManager.zoneRadius < startRadius
        )

        // Move player outside safe zone (inside arena bounds) -> storm damages shield/health and HUD flags brOutsideZone
        val brBounds = WorldConstants.boundsFor(WorldSector.METROPOLIS)
        sim.health = sim.maxHealth
        sim.shield = sim.maxShield
        sim.playerX = (sim.matchManager.zoneCenterX + sim.matchManager.zoneRadius + 12f).coerceAtMost(brBounds.maxX - 2f)
        sim.playerZ = sim.matchManager.zoneCenterZ
        val startVital = sim.shield + sim.health
        repeat(40) { sim.step(0.05f) }
        val brHud = sim.buildHudSnapshot(60)
        val endVital = sim.shield + sim.health
        assertTrue("HUD should report brActive", brHud.brActive)
        assertTrue(
            "HUD should flag brOutsideZone when outside ring (r=${sim.matchManager.zoneRadius}, px=${sim.playerX}, cx=${sim.matchManager.zoneCenterX})",
            brHud.brOutsideZone
        )
        assertTrue(
            "Out-of-zone storm must damage player vitals (start=$startVital, end=$endVital, alive=${sim.matchManager.playerAlive}, phase=${sim.matchManager.phase})",
            endVital < startVital
        )
    }

    @Test
    fun interactiveWorld_andLobbyWeaponPreview_workProperly() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())

        // 1. Live lobby weapon preview switches held weapon immediately
        assertTrue(sim.isLobbyPreview)
        sim.previewLobbyWeapon(WeaponType.RAIL_LANCE)
        assertEquals(WeaponType.RAIL_LANCE, sim.currentWeapon)
        sim.previewLobbyWeapon(WeaponType.PLASMA_SCATTER)
        assertEquals(WeaponType.PLASMA_SCATTER, sim.currentWeapon)

        // 2. Interactive blast doors animate open when player approaches Mega Lab doorway
        sim.deployToSector(
            WorldSector.MEGA_LAB,
            GameSettings(gameMode = GameMode.TRAINING, botCount = 4),
            skipCountdown = true
        )
        for (b in sim.bots) b.active = false
        val door = WorldSimulation.InteractiveDoor(
            x = WorldConstants.LAB_FACILITY_CX,
            z = WorldConstants.LAB_FACILITY_CZ,
            rotYDeg = 0f,
            baseY = 0f,
            sector = WorldSector.MEGA_LAB,
            openFrac = 0f
        )
        sim.interactiveDoors.add(door)
        sim.playerX = door.x
        sim.playerZ = door.z + 1.5f
        sim.playerY = TerrainSampler.getGroundHeight(sim.playerX, sim.playerZ)
        repeat(18) { sim.step(0.05f) }
        assertTrue("Approaching blast door should slide open (got ${door.openFrac})", door.openFrac > 0.7f)

        // 3. Linked Mega Lab teleporter portal warps player to destination wing & shows notice
        assertTrue("Mega Lab portal links should be populated", sim.portalLinks.isNotEmpty())
        val portal = sim.portalLinks.first()
        sim.playerX = portal.x
        sim.playerZ = portal.z
        sim.playerY = TerrainSampler.getGroundHeight(portal.x, portal.z)
        sim.step(0.03f)
        val distToDest = kotlin.math.hypot((sim.playerX - portal.destX).toDouble(), (sim.playerZ - portal.destZ).toDouble())
        assertTrue("Stepping on portal must warp player to destination (dist=$distToDest)", distToDest < 1.5)
        assertTrue("Portal warp must trigger HUD interaction notice", sim.interactionNotice.isNotBlank())

        // 4. Emerald boost pad launches player upward
        val pad = sim.boostPads.first { it.sector == WorldSector.MEGA_LAB }
        sim.playerX = pad.x
        sim.playerZ = pad.z
        sim.playerY = TerrainSampler.getGroundHeight(pad.x, pad.z)
        sim.playerVy = 0f
        sim.step(0.03f)
        assertTrue("Stepping on boost pad must launch player upward (vy=${sim.playerVy})", sim.playerVy >= 10f)
    }

    @Test
    fun deployTransition_opensDoorClosesEyesSwapsAndOpensEyes() {
        val sim = WorldSimulation()
        var doorOpened = false
        var peakClosed = false
        var finished = false
        sim.onDeployDoorOpen = { doorOpened = true }
        sim.onDeployEyePeakClosed = {
            peakClosed = true
            sim.deployToSector(WorldSector.MEGA_LAB, GameSettings(gameMode = GameMode.TRAINING, botCount = 4), skipCountdown = true)
        }
        sim.onDeployTransitionFinished = { finished = true }

        sim.startDeployTransition()
        assertTrue("Door open callback must fire immediately", doorOpened)
        assertEquals(com.example.game.model.DeployTransitionPhase.DOOR_OPENING, sim.deployTransitionPhase)

        // Step through DOOR_OPENING (1.05s)
        repeat(24) { sim.step(0.05f) }
        assertTrue("Lobby blast door should slide open (got ${sim.lobbyDoorOpenFrac})", sim.lobbyDoorOpenFrac > 0.9f)
        assertEquals(com.example.game.model.DeployTransitionPhase.EYE_CLOSING, sim.deployTransitionPhase)

        // Step through EYE_CLOSING (0.46s) -> fires peakClosed & enters EYE_OPENING
        repeat(12) { sim.step(0.05f) }
        assertTrue("Peak closed callback must fire to swap into the arena", peakClosed)
        assertEquals(WorldSector.MEGA_LAB, sim.matchManager.sector)
        assertEquals(com.example.game.model.DeployTransitionPhase.EYE_OPENING, sim.deployTransitionPhase)

        // Step through EYE_OPENING (0.68s) -> completes to IDLE
        repeat(18) { sim.step(0.05f) }
        assertTrue("Transition finished callback must fire", finished)
        assertEquals(com.example.game.model.DeployTransitionPhase.IDLE, sim.deployTransitionPhase)
        assertEquals(0f, sim.deployTransitionProgress, 0.01f)
    }

    @Test
    fun sixWeapons_randomPickups_respawnBlink_darkNight_andExpandedFleet() {
        val sim = WorldSimulation()
        sim.attachColliders(emptyList())

        // 1. All 6 sci-fi weapons exist and Armory selection carries into match deploy
        assertEquals(6, WeaponType.entries.size)
        sim.previewLobbyWeapon(WeaponType.PHOTON_LASER)
        sim.deployToSector(
            WorldSector.METROPOLIS,
            GameSettings(gameMode = GameMode.TEAM_DEATHMATCH, botCount = 4, timePreset = com.example.game.model.TimePreset.NIGHT),
            skipCountdown = true
        )
        assertEquals(WeaponType.PHOTON_LASER, sim.currentWeapon)
        assertEquals(WeaponType.PHOTON_LASER.magSize, sim.ammo)

        // 2. Expanded fleet of vehicles & jets
        assertTrue("Should have at least 16 ground vehicles (got ${sim.vehicles.size})", sim.vehicles.size >= 16)
        assertTrue("Should have at least 6 flying jets (got ${sim.helicopters.size})", sim.helicopters.size >= 6)

        // 3. Truly dark night atmosphere
        sim.step(0.05f)
        assertTrue("Night preset must reach high nightFactor", sim.atmosphere.nightFactor > 0.8f)
        assertTrue("Night horizon must be genuinely dark (got ${sim.atmosphere.horizonB})", sim.atmosphere.horizonB < 0.14f)

        // 4. Randomized Health, Grenade, and Ammo pickups
        val metroPickups = sim.supplyPickups.filter { it.sector == WorldSector.METROPOLIS }
        assertTrue("Should have pickups in Metropolis", metroPickups.size >= 4)
        val grenadePick = metroPickups.first { it.type == com.example.game.model.PickupType.GRENADE }
        sim.playerGrenades = 1
        sim.playerX = grenadePick.x
        sim.playerZ = grenadePick.z
        sim.step(0.05f)
        assertFalse("Grenade pickup should be consumed", grenadePick.available)
        assertEquals(3, sim.playerGrenades)

        val ammoPick = metroPickups.first { it.type == com.example.game.model.PickupType.AMMO }
        sim.ammo = 2
        sim.playerX = ammoPick.x
        sim.playerZ = ammoPick.z
        sim.step(0.05f)
        assertFalse("Ammo pickup should be consumed", ammoPick.available)
        assertEquals(sim.currentWeapon.magSize, sim.ammo)

        // 5. Player death fall timer + Medkit repair wait -> respawn blink (EYE_OPENING)
        for (b in sim.bots) b.active = false
        sim.matchManager.recordElimination(null, -2, TeamSide.RED, victimWasPlayer = true)
        assertFalse(sim.matchManager.playerAlive)
        repeat(10) { sim.step(0.05f) }
        assertTrue("Death fall elapsed timer should advance while dead", sim.playerDeathElapsedSec > 0.4f)
        repeat(72) { sim.step(0.05f) }
        assertTrue("Player should respawn alive after Medkit recovery", sim.matchManager.playerAlive)
        assertTrue("Respawn should trigger eyelid blink opening phase", sim.respawnBlinkActive || sim.deployTransitionPhase == com.example.game.model.DeployTransitionPhase.IDLE)
    }
}
