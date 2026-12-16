package com.example.game.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.game.engine.PlayerInputState
import com.example.game.model.GameMode
import com.example.game.model.HudControlPlacement
import com.example.game.model.HudElementId
import com.example.game.model.HudState
import com.example.game.model.MatchPhase
import com.example.game.model.TeamSide
import com.example.game.model.WeaponType
import com.example.game.model.defaultHudLayout
import com.example.ui.theme.CrimsonThreat
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.SlateGlass
import com.example.ui.theme.SolarAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TitaniumBorder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
fun CombatHudOverlay(
    hud: HudState,
    hudLayout: Map<HudElementId, HudControlPlacement>,
    inputState: PlayerInputState,
    hapticsEnabled: Boolean,
    onPause: () -> Unit,
    onSwitchWeapon: (WeaponType) -> Unit,
    onReload: () -> Unit,
    onToggleAim: () -> Unit,
    onToggleCrouch: () -> Unit,
    onThrowGrenade: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val defaults = remember { defaultHudLayout() }
    fun placement(id: HudElementId): HudControlPlacement = hudLayout[id] ?: defaults.getValue(id)
    val joyPlacement = placement(HudElementId.JOYSTICK)

    Box(modifier = Modifier.fillMaxSize()) {
        // Touch-look surface (dynamically avoids the customized joystick zone)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(joyPlacement) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val joyCx = joyPlacement.normX * size.width
                        val joyCy = joyPlacement.normY * size.height
                        val joyExclusion = (size.height * 0.22f * joyPlacement.scale).coerceAtLeast(110f)
                        if (abs(down.position.x - joyCx) < joyExclusion && abs(down.position.y - joyCy) < joyExclusion) {
                            return@awaitEachGesture
                        }
                        val activeId = down.id
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == activeId } ?: break
                            if (!change.pressed) break
                            if (!change.isConsumed) {
                                val delta = change.positionChange()
                                if (delta != Offset.Zero) {
                                    inputState.addLookDelta(delta.x, delta.y)
                                    change.consume()
                                }
                            }
                        }
                    }
                }
        )

        if (hud.damageFlashAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, CrimsonThreat.copy(alpha = hud.damageFlashAlpha))
                        )
                    )
            )
        }

        if (hud.matchPhase == MatchPhase.ACTIVE_MATCH && hud.playerRespawnTimerSec <= 0f) {
            CrosshairReticle(hud = hud, modifier = Modifier.align(Alignment.Center))
        }

        // Phase / Respawn / Spectator Center Banner
        PhaseOverlayBanner(hud = hud, modifier = Modifier.align(Alignment.Center))

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val orderedIds = HudElementId.entries
            val placements = orderedIds.map { placement(it) }

            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    // 1. RADAR
                    val radarScale = placement(HudElementId.RADAR).scale
                    TacticalRadar(
                        hud = hud,
                        sizeDp = (94.dp * radarScale).coerceAtLeast(56.dp)
                    )

                    // 2. SECTOR_BADGE
                    val sectorScale = placement(HudElementId.SECTOR_BADGE).scale
                    Surface(
                        modifier = Modifier.graphicsLayer(scaleX = sectorScale, scaleY = sectorScale),
                        shape = RoundedCornerShape(8.dp),
                        color = SlateGlass,
                        border = BorderStroke(1.dp, TitaniumBorder)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(
                                text = hud.currentSector.displayName.uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = TacticalCyan
                            )
                            Text(
                                text = "${hud.timeLabel} · ${hud.fps} FPS",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }

                    // 3. SCOREBOARD
                    val boardScale = placement(HudElementId.SCOREBOARD).scale
                    Column(
                        modifier = Modifier.graphicsLayer(scaleX = boardScale, scaleY = boardScale),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ModeScoreboardCard(hud = hud)
                        if (hud.objectiveZones.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                hud.objectiveZones.forEach { z ->
                                    val color = when {
                                        z.contested -> SolarAmber
                                        z.owner == TeamSide.BLUE -> TacticalCyan
                                        z.owner == TeamSide.RED -> CrimsonThreat
                                        else -> TextSecondary
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = SlateGlass,
                                        border = BorderStroke(1.dp, color)
                                    ) {
                                        Text(
                                            text = if (z.contested) "${z.id}!" else z.id,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = color,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4. VITALS
                    val vitalsScale = placement(HudElementId.VITALS).scale
                    Surface(
                        modifier = Modifier.graphicsLayer(scaleX = vitalsScale, scaleY = vitalsScale),
                        shape = RoundedCornerShape(8.dp),
                        color = SlateGlass,
                        border = BorderStroke(1.dp, TitaniumBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .width(154.dp)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            VitalsBar("SHD", hud.shield, hud.maxShield, TacticalCyan)
                            VitalsBar(
                                "HP",
                                hud.health,
                                hud.maxHealth,
                                if (hud.health > 35f) ShieldEmerald else CrimsonThreat
                            )
                        }
                    }

                    // 5. PAUSE_BUTTON
                    val pauseSize = (48.dp * placement(HudElementId.PAUSE_BUTTON).scale).coerceAtLeast(48.dp)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SlateGlass,
                        border = BorderStroke(1.dp, TitaniumBorder)
                    ) {
                        IconButton(
                            onClick = onPause,
                            modifier = Modifier
                                .size(pauseSize)
                                .testTag("pause_button")
                        ) {
                            Icon(Icons.Filled.Pause, contentDescription = "Pause mission", tint = TextPrimary)
                        }
                    }

                    // 6. JOYSTICK
                    val joySize = (134.dp * joyPlacement.scale).coerceAtLeast(88.dp)
                    VirtualJoystick(
                        inputState = inputState,
                        isSprinting = hud.isSprinting,
                        sizeDp = joySize
                    )

                    // 7. WEAPON_BAR
                    val weaponScale = placement(HudElementId.WEAPON_BAR).scale
                    Row(
                        modifier = Modifier.graphicsLayer(scaleX = weaponScale, scaleY = weaponScale),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WeaponType.entries.forEach { w ->
                            val active = hud.currentWeapon == w
                            Surface(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSwitchWeapon(w) }
                                    .testTag("weapon_${w.shortCode.lowercase()}"),
                                shape = RoundedCornerShape(8.dp),
                                color = if (active) TacticalCyan.copy(alpha = 0.22f) else SlateGlass,
                                border = BorderStroke(1.dp, if (active) TacticalCyan else TitaniumBorder)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                    Text(
                                        text = w.shortCode,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (active) TacticalCyan else TextSecondary
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SlateGlass,
                            border = BorderStroke(1.dp, TitaniumBorder)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = hud.currentWeapon.displayName.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalCyan
                                )
                                Text(
                                    text = if (hud.isReloading) "RELOAD" else "${hud.ammo}/${hud.maxAmmo}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (hud.ammo <= 4 && !hud.isReloading) SolarAmber else TextPrimary
                                )
                            }
                        }
                    }

                    // 8. CROUCH_BUTTON
                    val crouchSize = (48.dp * placement(HudElementId.CROUCH_BUTTON).scale).coerceAtLeast(48.dp)
                    Surface(
                        modifier = Modifier
                            .size(crouchSize)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleCrouch)
                            .testTag("crouch_button"),
                        shape = CircleShape,
                        color = if (hud.isCrouching) SolarAmber.copy(alpha = 0.25f) else SlateGlass,
                        border = BorderStroke(1.dp, if (hud.isCrouching) SolarAmber else TitaniumBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Toggle crouch",
                                tint = if (hud.isCrouching) SolarAmber else TextPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // 9. GRENADE_BUTTON
                    val grenadeSize = (48.dp * placement(HudElementId.GRENADE_BUTTON).scale).coerceAtLeast(48.dp)
                    val hasGrenade = hud.grenadesRemaining > 0
                    val grenadeReady = hasGrenade && hud.grenadeCooldownProgress >= 0.99f
                    Box(
                        modifier = Modifier
                            .size(grenadeSize)
                            .clip(CircleShape)
                            .background(SlateGlass)
                            .clickable(onClick = onThrowGrenade)
                            .testTag("grenade_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = if (grenadeReady) SolarAmber.copy(alpha = 0.65f) else TitaniumBorder,
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                            if (hasGrenade && hud.grenadeCooldownProgress < 0.99f) {
                                drawArc(
                                    color = SolarAmber,
                                    startAngle = -90f,
                                    sweepAngle = 360f * hud.grenadeCooldownProgress.coerceIn(0f, 1f),
                                    useCenter = false,
                                    style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Filled.Whatshot,
                            contentDescription = "Throw grenade",
                            tint = if (hasGrenade) SolarAmber else TextSecondary.copy(alpha = 0.55f),
                            modifier = Modifier.size(22.dp)
                        )
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(2.dp),
                            shape = CircleShape,
                            color = ObsidianVoid.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, if (hasGrenade) SolarAmber else TitaniumBorder)
                        ) {
                            Text(
                                text = hud.grenadesRemaining.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (hasGrenade) SolarAmber else TextSecondary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }

                    // 10. RELOAD_BUTTON
                    val reloadSize = (48.dp * placement(HudElementId.RELOAD_BUTTON).scale).coerceAtLeast(48.dp)
                    Surface(
                        modifier = Modifier
                            .size(reloadSize)
                            .clip(CircleShape)
                            .clickable(onClick = onReload)
                            .testTag("reload_button"),
                        shape = CircleShape,
                        color = SlateGlass,
                        border = BorderStroke(1.dp, TitaniumBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload weapon",
                                tint = TextPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // 11. AIM_BUTTON
                    val aimSize = (54.dp * placement(HudElementId.AIM_BUTTON).scale).coerceAtLeast(48.dp)
                    Surface(
                        modifier = Modifier
                            .size(aimSize)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleAim)
                            .testTag("aim_button"),
                        shape = CircleShape,
                        color = if (hud.isAiming) TacticalCyan.copy(alpha = 0.26f) else SlateGlass,
                        border = BorderStroke(1.5.dp, if (hud.isAiming) TacticalCyan else TitaniumBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.CenterFocusStrong,
                                contentDescription = "Aim down sights",
                                tint = if (hud.isAiming) TacticalCyan else TextPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // 12. JUMP_BUTTON
                    val jumpSize = (58.dp * placement(HudElementId.JUMP_BUTTON).scale).coerceAtLeast(48.dp)
                    Box(
                        modifier = Modifier
                            .size(jumpSize)
                            .clip(CircleShape)
                            .background(SlateGlass)
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    inputState.jumpPressed = true
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.all { !it.pressed }) break
                                    }
                                    inputState.jumpPressed = false
                                }
                            }
                            .testTag("jet_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(color = TitaniumBorder, style = Stroke(width = 2.dp.toPx()))
                            drawArc(
                                color = SolarAmber,
                                startAngle = -90f,
                                sweepAngle = 360f * hud.jetFuel,
                                useCenter = false,
                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.FlightTakeoff,
                            contentDescription = "Jump and jet boost",
                            tint = SolarAmber,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // 13. FIRE_BUTTON
                    val fireScale = placement(HudElementId.FIRE_BUTTON).scale
                    val fireSize = (76.dp * fireScale).coerceAtLeast(48.dp)
                    var firingPressed by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(fireSize)
                            .clip(CircleShape)
                            .background(
                                if (firingPressed) CrimsonThreat.copy(alpha = 0.42f)
                                else TacticalCyan.copy(alpha = 0.22f)
                            )
                            .pointerInput(hapticsEnabled) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    firingPressed = true
                                    inputState.firing = true
                                    if (hapticsEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        ev.changes.forEach { it.consume() }
                                        if (ev.changes.all { !it.pressed }) break
                                    }
                                    firingPressed = false
                                    inputState.firing = false
                                }
                            }
                            .testTag("fire_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = if (firingPressed) CrimsonThreat else TacticalCyan,
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.GpsFixed,
                            contentDescription = "Fire weapon",
                            tint = if (firingPressed) CrimsonThreat else TextPrimary,
                            modifier = Modifier.size((34.dp * fireScale).coerceAtLeast(24.dp))
                        )
                    }
                }
            ) { measurables, constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val placeables = measurables.map { it.measure(loose) }
                val w = constraints.maxWidth
                val h = constraints.maxHeight
                layout(w, h) {
                    placeables.forEachIndexed { idx, p ->
                        val pl = placements[idx]
                        val cx = (pl.normX * w).roundToInt()
                        val cy = (pl.normY * h).roundToInt()
                        val x = (cx - p.width / 2).coerceIn(0, (w - p.width).coerceAtLeast(0))
                        val y = (cy - p.height / 2).coerceIn(0, (h - p.height).coerceAtLeast(0))
                        p.placeRelative(x, y)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeScoreboardCard(hud: HudState) {
    val timeStr = if (hud.gameMode.defaultDurationSec > 0) {
        val m = hud.matchTimeRemainingSec / 60
        val s = hud.matchTimeRemainingSec % 60
        "${m}:${s.toString().padStart(2, '0')}"
    } else "∞"

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = SlateGlass,
        border = BorderStroke(1.dp, TitaniumBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (hud.gameMode) {
                GameMode.TEAM_DEATHMATCH, GameMode.DOMINATION, GameMode.KING_OF_THE_HILL -> {
                    StatCell("BLUE", hud.blueScore.toString(), TacticalCyan)
                    StatCell("TIME", timeStr, TextPrimary)
                    StatCell("RED", hud.redScore.toString(), CrimsonThreat)
                    StatCell("ELIMS", hud.eliminations.toString(), SolarAmber)
                }
                GameMode.TEAM_ELIMINATION -> {
                    StatCell("RD", "${hud.roundNumber}", TextPrimary)
                    StatCell("BLUE", hud.blueScore.toString(), TacticalCyan)
                    StatCell("RED", hud.redScore.toString(), CrimsonThreat)
                    StatCell("TIME", timeStr, SolarAmber)
                }
                GameMode.FREE_FOR_ALL -> {
                    StatCell("FFA", "${hud.eliminations}/${hud.scoreLimit}", TacticalCyan)
                    StatCell("HOSTILES", hud.activeEnemiesCount.toString(), CrimsonThreat)
                    StatCell("TIME", timeStr, TextPrimary)
                    StatCell("SCORE", hud.score.toString(), SolarAmber)
                }
                GameMode.SURVIVAL -> {
                    StatCell("WAVE", hud.wave.toString().padStart(2, '0'), TacticalCyan)
                    StatCell("HOSTILES", hud.activeEnemiesCount.toString(), CrimsonThreat)
                    StatCell("ELIMS", hud.eliminations.toString(), TextPrimary)
                    StatCell("SCORE", hud.score.toString(), SolarAmber)
                }
                GameMode.TRAINING -> {
                    StatCell("MODE", "TRAIN", TacticalCyan)
                    StatCell("TARGETS", hud.activeEnemiesCount.toString(), CrimsonThreat)
                    StatCell("ELIMS", hud.eliminations.toString(), SolarAmber)
                }
            }
        }
    }
}

@Composable
private fun PhaseOverlayBanner(hud: HudState, modifier: Modifier = Modifier) {
    val message: String? = when {
        hud.matchPhase == MatchPhase.PREPARATION -> "DEPLOYING · ${hud.gameMode.displayName.uppercase()}"
        hud.matchPhase == MatchPhase.COUNTDOWN -> "MATCH STARTS IN ${hud.countdownSec.coerceAtLeast(1)}"
        hud.matchPhase == MatchPhase.ROUND_COMPLETED -> "ROUND ${hud.roundNumber} COMPLETE"
        hud.matchPhase == MatchPhase.MATCH_COMPLETED -> "MATCH COMPLETE"
        hud.playerRespawnTimerSec > 0.05f -> "RESPAWNING IN ${String.format("%.1f", hud.playerRespawnTimerSec)}S"
        hud.gameMode == GameMode.TEAM_ELIMINATION && hud.playerLives == 0 -> "ELIMINATED · ROUND IN PROGRESS"
        else -> null
    }
    if (message != null) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(10.dp),
            color = SlateGlass,
            border = BorderStroke(1.dp, TacticalCyan)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = TacticalCyan,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun VirtualJoystick(
    inputState: PlayerInputState,
    isSprinting: Boolean,
    sizeDp: Dp = 134.dp,
    modifier: Modifier = Modifier
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .size(sizeDp)
            .pointerInput(Unit) {
                val maxR = size.width * 0.38f
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val pointerId = down.id

                    fun updateFromPos(pos: Offset) {
                        val dx = pos.x - center.x
                        val dy = pos.y - center.y
                        val dist = sqrt(dx * dx + dy * dy)
                        val clamped = min(dist, maxR)
                        val nx = if (dist > 1f) dx / dist else 0f
                        val ny = if (dist > 1f) dy / dist else 0f
                        val normMag = (clamped / maxR).coerceIn(0f, 1f)
                        knobOffset = Offset(nx * clamped, ny * clamped)
                        inputState.moveX = nx * normMag
                        inputState.moveY = -ny * normMag
                        inputState.sprint = normMag > 0.84f
                    }

                    updateFromPos(down.position)
                    while (true) {
                        val event = awaitPointerEvent()
                        val ch = event.changes.firstOrNull { it.id == pointerId } ?: break
                        ch.consume()
                        if (!ch.pressed) break
                        updateFromPos(ch.position)
                    }
                    knobOffset = Offset.Zero
                    inputState.moveX = 0f
                    inputState.moveY = 0f
                    inputState.sprint = false
                }
            }
            .testTag("movement_joystick"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.46f
            drawCircle(color = SlateGlass, radius = r)
            drawCircle(
                color = if (isSprinting) SolarAmber else TitaniumBorder,
                radius = r,
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = TacticalCyan.copy(alpha = 0.16f),
                radius = r * 0.78f,
                style = Stroke(width = 1.dp.toPx())
            )
            val puckCenter = Offset(size.width * 0.5f + knobOffset.x, size.height * 0.5f + knobOffset.y)
            val puckRadius = (size.minDimension * 0.165f)
            drawCircle(
                color = if (isSprinting) SolarAmber else TacticalCyan,
                radius = puckRadius,
                center = puckCenter
            )
            drawCircle(color = ObsidianVoid, radius = puckRadius * 0.45f, center = puckCenter)
        }
    }
}

@Composable
private fun TacticalRadar(hud: HudState, sizeDp: Dp = 94.dp) {
    Surface(
        modifier = Modifier.size(sizeDp),
        shape = CircleShape,
        color = SlateGlass,
        border = BorderStroke(1.5.dp, TitaniumBorder)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val rad = size.minDimension * 0.45f
            drawCircle(color = TacticalCyan.copy(alpha = 0.22f), radius = rad * 0.5f, style = Stroke(1.dp.toPx()))
            drawLine(TacticalCyan.copy(alpha = 0.30f), c, Offset(c.x - rad * 0.55f, c.y - rad * 0.78f), 1.dp.toPx())
            drawLine(TacticalCyan.copy(alpha = 0.30f), c, Offset(c.x + rad * 0.55f, c.y - rad * 0.78f), 1.dp.toPx())

            // Objective markers
            for (z in hud.objectiveZones) {
                val zx = c.x + z.relX * rad
                val zy = c.y + z.relZ * rad
                val zColor = when {
                    z.contested -> SolarAmber
                    z.owner == TeamSide.BLUE -> TacticalCyan
                    z.owner == TeamSide.RED -> CrimsonThreat
                    else -> TextPrimary
                }
                drawCircle(color = zColor, radius = 4.5.dp.toPx(), center = Offset(zx, zy), style = Stroke(1.6.dp.toPx()))
            }

            // Player dot
            drawCircle(color = TacticalCyan, radius = 3.5.dp.toPx(), center = c)

            // Team-colored bot blips
            val myTeam = if (hud.gameMode == GameMode.FREE_FOR_ALL) TeamSide.NONE else TeamSide.BLUE
            for (blip in hud.radarBlips) {
                val bx = c.x + blip.relX * rad
                val by = c.y + blip.relZ * rad
                val blipColor = if (myTeam != TeamSide.NONE && blip.team == myTeam) TacticalCyan else CrimsonThreat
                drawCircle(color = blipColor, radius = 2.8.dp.toPx(), center = Offset(bx, by))
            }
        }
    }
}

@Composable
private fun CrosshairReticle(hud: HudState, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(56.dp)) {
        val c = Offset(size.width * 0.5f, size.height * 0.5f)
        val gap = if (hud.isAiming) 5.dp.toPx() else if (hud.isCrouching) 6.5.dp.toPx() else 9.dp.toPx()
        val len = 6.dp.toPx()
        val color = if (hud.isAiming) TacticalCyan else TextPrimary.copy(alpha = 0.85f)
        val stroke = 1.8.dp.toPx()

        drawCircle(color = color, radius = 1.8.dp.toPx(), center = c)
        drawLine(color, Offset(c.x - gap - len, c.y), Offset(c.x - gap, c.y), stroke)
        drawLine(color, Offset(c.x + gap, c.y), Offset(c.x + gap + len, c.y), stroke)
        drawLine(color, Offset(c.x, c.y - gap - len), Offset(c.x, c.y - gap), stroke)
        drawLine(color, Offset(c.x, c.y + gap), Offset(c.x, c.y + gap + len), stroke)

        if (hud.hitMarkerAlpha > 0.05f) {
            val hmColor = if (hud.hitMarkerAlpha > 0.65f) {
                CrimsonThreat.copy(alpha = hud.hitMarkerAlpha)
            } else {
                SolarAmber.copy(alpha = hud.hitMarkerAlpha)
            }
            val d1 = 4.dp.toPx(); val d2 = (10f + 3f * hud.hitMarkerAlpha).dp.toPx()
            drawLine(hmColor, Offset(c.x - d2, c.y - d2), Offset(c.x - d1, c.y - d1), 2.4.dp.toPx())
            drawLine(hmColor, Offset(c.x + d1, c.y - d1), Offset(c.x + d2, c.y - d2), 2.4.dp.toPx())
            drawLine(hmColor, Offset(c.x - d2, c.y + d2), Offset(c.x - d1, c.y + d1), 2.4.dp.toPx())
            drawLine(hmColor, Offset(c.x + d1, c.y + d1), Offset(c.x + d2, c.y + d2), 2.4.dp.toPx())
        }

        if (hud.isReloading) {
            drawArc(
                color = SolarAmber,
                startAngle = -90f,
                sweepAngle = 360f * hud.reloadProgress,
                useCenter = false,
                topLeft = Offset(c.x - 18.dp.toPx(), c.y - 18.dp.toPx()),
                size = Size(36.dp.toPx(), 36.dp.toPx()),
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = accent
        )
    }
}

@Composable
private fun VitalsBar(label: String, value: Float, max: Float, color: Color) {
    val pct = (value / max.coerceAtLeast(1f)).coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary, modifier = Modifier.width(26.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(ObsidianVoid)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(pct)
                    .background(color, RoundedCornerShape(4.dp))
            )
        }
        Text(value.toInt().toString(), style = MaterialTheme.typography.labelSmall, color = TextPrimary, modifier = Modifier.width(26.dp))
    }
}
