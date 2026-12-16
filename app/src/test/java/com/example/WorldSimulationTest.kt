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
        assertEquals(WorldSector.PYRAMID, TerrainSampler.classifySector(145f, -135f))
        assertEquals(WorldSector.DESERT, TerrainSampler.classifySector(120f, 130f))
        assertEquals(WorldSector.INDUSTRIAL, TerrainSampler.classifySector(-115f, 115f))
    }

    @Test
    fun pyramidSanctum_hasElevatedInteriorFloorAndMountainHorizon() {
        val sanctumY = TerrainSampler.getGroundHeight(WorldConstants.PYRAMID_CX, WorldConstants.PYRAMID_CZ)
        assertEquals(3.2f, sanctumY, 0.01f)

        val outerMountainY = TerrainSampler.getGroundHeight(250f, 250f)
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

        sim.deployToSector(WorldSector.PYRAMID, GameSettings(botCount = 6), skipCountdown = true)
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
}
