package com.example.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Cabin
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.model.BotDifficulty
import com.example.game.model.DeployTransitionPhase
import com.example.game.model.GameMode
import com.example.game.model.GameSettings
import com.example.game.model.GraphicsQuality
import com.example.game.model.LobbyZoneFocus
import com.example.game.model.OperativeSkin
import com.example.game.model.TimePreset
import com.example.game.model.WeaponType
import com.example.game.model.WeatherMode
import com.example.game.model.WorldSector
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.SlateGlass
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.SolarAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TitaniumBorder
import kotlin.math.roundToInt

@Composable
fun DeployScreen(
    settings: GameSettings,
    lobbyFocus: LobbyZoneFocus,
    previewWeapon: WeaponType = WeaponType.PULSE_CARBINE,
    deployTransitionPhase: DeployTransitionPhase = DeployTransitionPhase.IDLE,
    onRotateCharacter: (Float) -> Unit,
    onSelectLobbyFocus: (LobbyZoneFocus) -> Unit,
    onSelectSector: (WorldSector) -> Unit,
    onSelectGameMode: (GameMode) -> Unit,
    onSelectSkin: (OperativeSkin) -> Unit,
    onSelectPreviewWeapon: (WeaponType) -> Unit = {},
    onSelectDifficulty: (BotDifficulty) -> Unit,
    onSelectBotCount: (Int) -> Unit,
    onSelectMatchDurationMin: (Int) -> Unit = {},
    onSelectQuality: (GraphicsQuality) -> Unit,
    onSelectTimePreset: (TimePreset) -> Unit,
    onSelectWeather: (WeatherMode) -> Unit,
    onSensitivityChange: (Float) -> Unit = {},
    onHapticsChange: (Boolean) -> Unit = {},
    onInvertYChange: (Boolean) -> Unit = {},
    onSoundEnabledChange: (Boolean) -> Unit = {},
    onSfxVolumeChange: (Float) -> Unit = {},
    onPlayUiClick: () -> Unit = {},
    onPlayUiBack: () -> Unit = {},
    onOpenHudEditor: () -> Unit,
    onDeploy: () -> Unit
) {
    var showMissionModal by remember { mutableStateOf(false) }
    var showSettingsModal by remember { mutableStateOf(false) }
    var showArmoryModal by remember { mutableStateOf(false) }

    BackHandler(enabled = showMissionModal || showSettingsModal || showArmoryModal) {
        onPlayUiBack()
        showMissionModal = false
        showSettingsModal = false
        showArmoryModal = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-viewport tap-bay & drag surface to inspect or spin the active hangar turntable 360 degrees
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(lobbyFocus) {
                    detectTapGestures { offset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val target = when {
                            offset.x < w * 0.28f -> LobbyZoneFocus.ARMORY
                            offset.x > w * 0.72f -> LobbyZoneFocus.GARAGE
                            offset.y < h * 0.45f -> LobbyZoneFocus.HELIPAD
                            else -> LobbyZoneFocus.OPERATIVE
                        }
                        if (target != lobbyFocus) {
                            onSelectLobbyFocus(target)
                        } else if (target == LobbyZoneFocus.HELIPAD) {
                            onRotateCharacter(55f)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        onRotateCharacter(dragAmount)
                    }
                }
        )

        // Edge vignette scrims for HUD contrast without blocking center 3D operative, smoke & drones
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to ObsidianVoid.copy(alpha = 0.70f),
                            0.22f to Color.Transparent,
                            0.74f to Color.Transparent,
                            1.0f to ObsidianVoid.copy(alpha = 0.82f)
                        )
                    )
                )
        )

        // Subtle tactical corner HUD reticles framing the live 3D hangar showcase
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(14.dp)
        ) {
            val len = 18.dp.toPx()
            val stroke = 1.5.dp.toPx()
            val bracketColor = TacticalCyan.copy(alpha = 0.38f)
            // Top-left
            drawLine(bracketColor, Offset(0f, 0f), Offset(len, 0f), stroke)
            drawLine(bracketColor, Offset(0f, 0f), Offset(0f, len), stroke)
            // Top-right
            drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke)
            drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width, len), stroke)
            // Bottom-left
            drawLine(bracketColor, Offset(0f, size.height), Offset(len, size.height), stroke)
            drawLine(bracketColor, Offset(0f, size.height), Offset(0f, size.height - len), stroke)
            // Bottom-right
            drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke)
            drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke)
        }

        // Auto-responsive HUD overlay fitting even the smallest phones, compact landscape phones, foldables, and tablets cleanly
        val showLobbyChrome = deployTransitionPhase == DeployTransitionPhase.IDLE
        AnimatedVisibility(
            visible = showLobbyChrome,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            val screenMaxW = maxWidth
            val screenMaxH = maxHeight
            val isLandscape = screenMaxW > screenMaxH
            val isCompactW = screenMaxW < 760.dp
            val isCompactH = screenMaxH < 430.dp
            val isTinyH = screenMaxH < 350.dp
            val isUltraShortBar = isLandscape && isCompactH && screenMaxW >= 540.dp
            val isNarrowPortrait = !isLandscape && screenMaxW < 560.dp
            val edgeH = when {
                screenMaxW < 380.dp -> 8.dp
                isCompactW -> 10.dp
                else -> 20.dp
            }
            val edgeV = when {
                isTinyH -> 4.dp
                isCompactH -> 6.dp
                else -> 12.dp
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = edgeH, vertical = edgeV),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // TOP BAR: Always single-row in landscape to keep >70% of the 3D hangar unobstructed
                if (isLandscape) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ObaSciFiLogo(
                                height = if (isCompactH) 24.dp else 32.dp,
                                showSubtitle = !isCompactH && screenMaxW >= 820.dp
                            )
                            if (!isCompactH && screenMaxW >= 900.dp) {
                                SectorTelemetryPill(settings = settings)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LabZoneSelectorBar(
                                lobbyFocus = lobbyFocus,
                                compact = isCompactH || isCompactW,
                                onPlayUiClick = onPlayUiClick,
                                onSelectLobbyFocus = onSelectLobbyFocus
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (settings.bestScore > 0 && screenMaxW >= 860.dp) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SolarAmber.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, SolarAmber.copy(alpha = 0.55f))
                                ) {
                                    Text(
                                        text = "BEST ${settings.bestScore}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SolarAmber,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }
                            LobbySettingsIconButton(
                                onClick = {
                                    onPlayUiClick()
                                    showSettingsModal = true
                                }
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ObaSciFiLogo(
                                    height = if (isCompactH) 28.dp else 34.dp,
                                    showSubtitle = !isNarrowPortrait
                                )
                                SectorTelemetryPill(settings = settings)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (settings.bestScore > 0 && !isNarrowPortrait) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = SolarAmber.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, SolarAmber.copy(alpha = 0.55f))
                                    ) {
                                        Text(
                                            text = "BEST ${settings.bestScore}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SolarAmber,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                                LobbySettingsIconButton(
                                    onClick = {
                                        onPlayUiClick()
                                        showSettingsModal = true
                                    }
                                )
                            }
                        }

                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            LabZoneSelectorBar(
                                lobbyFocus = lobbyFocus,
                                compact = true,
                                onPlayUiClick = onPlayUiClick,
                                onSelectLobbyFocus = onSelectLobbyFocus
                            )
                        }
                    }
                }

                // BOTTOM DOCK: Adapts cleanly across narrow portrait, compact landscape, and wide tablets
                when {
                    isNarrowPortrait -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OperativeLoadoutCard(
                                settings = settings,
                                previewWeapon = previewWeapon,
                                compact = true,
                                singleRow = false,
                                onPlayUiClick = onPlayUiClick,
                                onSelectSkin = onSelectSkin,
                                onOpenArmory = {
                                    onSelectLobbyFocus(LobbyZoneFocus.OPERATIVE)
                                    showArmoryModal = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            // Mode selector ALWAYS cleanly ON TOP of Deploy button
                            MissionBriefingPill(
                                settings = settings,
                                compact = true,
                                onClick = {
                                    onPlayUiClick()
                                    showMissionModal = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            SciFiDeployCtaButton(
                                modeLabel = settings.gameMode.displayName.uppercase(),
                                compact = true,
                                onClick = onDeploy,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    isUltraShortBar -> {
                        // Compact landscape dock: loadout left, Mode ALWAYS stacked ON TOP of Deploy right (never squishing DEPLOY text!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            OperativeLoadoutCard(
                                settings = settings,
                                previewWeapon = previewWeapon,
                                compact = true,
                                singleRow = true,
                                onPlayUiClick = onPlayUiClick,
                                onSelectSkin = onSelectSkin,
                                onOpenArmory = {
                                    onSelectLobbyFocus(LobbyZoneFocus.OPERATIVE)
                                    showArmoryModal = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.widthIn(min = 188.dp, max = 236.dp)
                            ) {
                                MissionBriefingPill(
                                    settings = settings,
                                    compact = true,
                                    onClick = {
                                        onPlayUiClick()
                                        showMissionModal = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                SciFiDeployCtaButton(
                                    modeLabel = settings.gameMode.displayName.uppercase(),
                                    compact = true,
                                    onClick = onDeploy,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            OperativeLoadoutCard(
                                settings = settings,
                                previewWeapon = previewWeapon,
                                compact = isCompactW || isCompactH,
                                singleRow = false,
                                onPlayUiClick = onPlayUiClick,
                                onSelectSkin = onSelectSkin,
                                onOpenArmory = {
                                    onSelectLobbyFocus(LobbyZoneFocus.OPERATIVE)
                                    showArmoryModal = true
                                },
                                modifier = Modifier.widthIn(
                                    min = if (isCompactW) 216.dp else 252.dp,
                                    max = if (isCompactW) 270.dp else 320.dp
                                )
                            )

                            if (screenMaxW >= 780.dp) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = ObsidianVoid.copy(alpha = 0.56f),
                                    border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.28f)),
                                    modifier = Modifier.padding(bottom = 6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Sync,
                                            contentDescription = null,
                                            tint = TacticalCyan.copy(alpha = 0.85f),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        val rotateHint = when (lobbyFocus) {
                                            LobbyZoneFocus.HELIPAD -> "TAP OR DRAG TO SPIN JET"
                                            LobbyZoneFocus.ARMORY -> "DRAG TO SPIN WEAPONS"
                                            LobbyZoneFocus.GARAGE -> "DRAG TO SPIN TANK"
                                            LobbyZoneFocus.OPERATIVE -> "TAP BAY OR DRAG TO ROTATE"
                                        }
                                        Text(
                                            text = rotateHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(if (isCompactH) 7.dp else 10.dp),
                                modifier = Modifier.widthIn(
                                    min = if (isCompactW) 215.dp else 255.dp,
                                    max = if (isCompactW) 275.dp else 330.dp
                                )
                            ) {
                                MissionBriefingPill(
                                    settings = settings,
                                    compact = isCompactW || isCompactH,
                                    onClick = {
                                        onPlayUiClick()
                                        showMissionModal = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                SciFiDeployCtaButton(
                                    modeLabel = "${settings.selectedSector.displayName.uppercase()} · ${settings.botCount} BOTS · ${settings.matchDurationMin}M",
                                    compact = isCompactH,
                                    onClick = onDeploy,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // Hidden-by-default Modal: Operation Mode & Drop Sector Selector
        AnimatedVisibility(
            visible = showMissionModal,
            enter = fadeIn() + scaleIn(initialScale = 0.96f),
            exit = fadeOut() + scaleOut(targetScale = 0.96f)
        ) {
            MissionAndSectorModal(
                settings = settings,
                onSelectGameMode = {
                    onPlayUiClick()
                    onSelectGameMode(it)
                },
                onSelectSector = {
                    onPlayUiClick()
                    onSelectSector(it)
                },
                onDismiss = {
                    onPlayUiBack()
                    showMissionModal = false
                }
            )
        }

        // Dedicated Armory Gun Locker Modal (6 sci-fi guns with live 3D preview & stat bars!)
        AnimatedVisibility(
            visible = showArmoryModal,
            enter = fadeIn() + scaleIn(initialScale = 0.96f),
            exit = fadeOut() + scaleOut(targetScale = 0.96f)
        ) {
            ArmoryWeaponModal(
                equippedWeapon = previewWeapon,
                onSelectWeapon = {
                    onPlayUiClick()
                    onSelectPreviewWeapon(it)
                },
                onDismiss = {
                    onPlayUiBack()
                    showArmoryModal = false
                }
            )
        }

        // Hidden-by-default Modal: Match Difficulty, Squad Size, Time, Weather & Quality
        AnimatedVisibility(
            visible = showSettingsModal,
            enter = fadeIn() + scaleIn(initialScale = 0.96f),
            exit = fadeOut() + scaleOut(targetScale = 0.96f)
        ) {
            LobbySettingsModal(
                settings = settings,
                onSelectDifficulty = {
                    onPlayUiClick()
                    onSelectDifficulty(it)
                },
                onSelectBotCount = {
                    onPlayUiClick()
                    onSelectBotCount(it)
                },
                onSelectMatchDurationMin = {
                    onPlayUiClick()
                    onSelectMatchDurationMin(it)
                },
                onSelectQuality = {
                    onPlayUiClick()
                    onSelectQuality(it)
                },
                onSelectTimePreset = {
                    onPlayUiClick()
                    onSelectTimePreset(it)
                },
                onSelectWeather = {
                    onPlayUiClick()
                    onSelectWeather(it)
                },
                onSensitivityChange = onSensitivityChange,
                onHapticsChange = {
                    onPlayUiClick()
                    onHapticsChange(it)
                },
                onInvertYChange = {
                    onPlayUiClick()
                    onInvertYChange(it)
                },
                onSoundEnabledChange = {
                    onPlayUiClick()
                    onSoundEnabledChange(it)
                },
                onSfxVolumeChange = onSfxVolumeChange,
                onOpenHudEditor = {
                    onPlayUiClick()
                    showSettingsModal = false
                    onOpenHudEditor()
                },
                onDismiss = {
                    onPlayUiBack()
                    showSettingsModal = false
                }
            )
        }
    }
}

@Composable
private fun SectorTelemetryPill(settings: GameSettings) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = SlateGlass.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, TitaniumBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Public,
                contentDescription = null,
                tint = ShieldEmerald,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "${settings.selectedSector.displayName.uppercase()} · ${settings.timePreset.displayName.uppercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LobbySettingsIconButton(onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SlateGlass.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, TitaniumBorder)
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.testTag("lobby_settings_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = "Match and graphics settings",
                tint = TacticalCyan,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun LabZoneSelectorBar(
    lobbyFocus: LobbyZoneFocus,
    compact: Boolean = false,
    onPlayUiClick: () -> Unit,
    onSelectLobbyFocus: (LobbyZoneFocus) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateGlass.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, TitaniumBorder)
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = if (compact) 4.dp else 5.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LobbyZoneFocus.entries.forEach { zone ->
                val active = lobbyFocus == zone
                Surface(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            onPlayUiClick()
                            onSelectLobbyFocus(zone)
                        }
                        .testTag("lab_focus_${zone.name.lowercase()}"),
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) TacticalCyan.copy(alpha = 0.22f) else Color.Transparent,
                    border = if (active) BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.78f)) else null
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = if (compact) 8.dp else 10.dp)
                    ) {
                        Text(
                            text = zone.displayName.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) TacticalCyan else TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OperativeLoadoutCard(
    settings: GameSettings,
    previewWeapon: WeaponType,
    compact: Boolean,
    singleRow: Boolean,
    onPlayUiClick: () -> Unit,
    onSelectSkin: (OperativeSkin) -> Unit,
    onOpenArmory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val weaponAccent = Color(previewWeapon.colorR, previewWeapon.colorG, previewWeapon.colorB)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateGlass.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, TitaniumBorder),
        modifier = modifier
    ) {
        if (singleRow) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                OperativeSkin.entries.forEach { skin ->
                    CompactChip(
                        label = if (skin == OperativeSkin.CYBER) "CYBER" else "RANGER",
                        selected = settings.operativeSkin == skin,
                        accent = TacticalCyan,
                        onClick = {
                            onPlayUiClick()
                            onSelectSkin(skin)
                        },
                        modifier = Modifier.testTag("skin_${skin.name.lowercase()}")
                    )
                }
                Spacer(
                    modifier = Modifier
                        .width(1.dp)
                        .height(26.dp)
                        .background(TitaniumBorder)
                )
                Surface(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            onPlayUiClick()
                            onOpenArmory()
                        }
                        .testTag("armory_locker_button"),
                    shape = RoundedCornerShape(8.dp),
                    color = weaponAccent.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, weaponAccent.copy(alpha = 0.80f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "GUNS · ${previewWeapon.shortCode}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = weaponAccent,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open Armory",
                            tint = weaponAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(
                    horizontal = if (compact) 10.dp else 12.dp,
                    vertical = if (compact) 7.dp else 10.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp)
            ) {
                if (!compact) {
                    Text(
                        text = "OPERATIVE LOADOUT",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OperativeSkin.entries.forEach { skin ->
                        OptionChip(
                            label = if (skin == OperativeSkin.CYBER) "CYBER" else "RANGER",
                            selected = settings.operativeSkin == skin,
                            accent = TacticalCyan,
                            onClick = {
                                onPlayUiClick()
                                onSelectSkin(skin)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("skin_${skin.name.lowercase()}")
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            onPlayUiClick()
                            onOpenArmory()
                        }
                        .testTag("armory_locker_button"),
                    shape = RoundedCornerShape(10.dp),
                    color = weaponAccent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, weaponAccent.copy(alpha = 0.72f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = previewWeapon.displayName.uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = weaponAccent,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "ARMORY · ${WeaponType.entries.size} SCI-FI GUNS",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = TextSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open Armory gun locker",
                            tint = weaponAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) accent.copy(alpha = 0.22f) else SlateSurface,
        border = BorderStroke(1.dp, if (selected) accent else TitaniumBorder)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MissionBriefingPill(
    settings: GameSettings,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("mission_selector_button"),
        shape = RoundedCornerShape(12.dp),
        color = SlateGlass.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 11.dp else 14.dp,
                vertical = if (compact) 8.dp else 10.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (compact) 30.dp else 34.dp)
                        .background(TacticalCyan.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Radar,
                        contentDescription = null,
                        tint = TacticalCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column {
                    Text(
                        text = settings.gameMode.displayName.uppercase(),
                        style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${settings.selectedSector.displayName} · ${settings.difficulty.displayName} · ${settings.botCount} Bots",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Change mission or sector",
                tint = TacticalCyan,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun SciFiDeployCtaButton(
    modeLabel: String,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chamferShape = remember {
        GenericShape { size, _ ->
            val cut = size.height * 0.26f
            moveTo(cut, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height - cut)
            lineTo(size.width - cut, size.height)
            lineTo(0f, size.height)
            lineTo(0f, cut)
            close()
        }
    }

    Surface(
        modifier = modifier
            .height(if (compact) 48.dp else 56.dp)
            .clip(chamferShape)
            .clickable(onClick = onClick)
            .testTag("deploy_button"),
        shape = chamferShape,
        color = Color.Transparent,
        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.55f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            TacticalCyan,
                            Color(0xFF15E6CD),
                            ShieldEmerald
                        )
                    )
                )
                .padding(horizontal = if (compact) 12.dp else 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (compact) 26.dp else 32.dp)
                            .background(ObsidianVoid.copy(alpha = 0.22f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Deploy",
                            tint = ObsidianVoid,
                            modifier = Modifier.size(if (compact) 18.dp else 22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "DEPLOY",
                            style = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge).copy(
                                letterSpacing = if (compact) 1.4.sp else 2.0.sp,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = ObsidianVoid,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!compact) {
                            Text(
                                text = modeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.6.sp),
                                color = ObsidianVoid.copy(alpha = 0.78f),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = ObsidianVoid,
                    modifier = Modifier.size(if (compact) 20.dp else 24.dp)
                )
            }
        }
    }
}

@Composable
private fun MissionAndSectorModal(
    settings: GameSettings,
    onSelectGameMode: (GameMode) -> Unit,
    onSelectSector: (WorldSector) -> Unit,
    onDismiss: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.80f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        val stacked = maxWidth < 640.dp
        Surface(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(if (stacked) 12.dp else 20.dp)
                .fillMaxWidth(if (stacked) 0.96f else 0.88f)
                .widthIn(max = 900.dp)
                .fillMaxHeight(0.90f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(16.dp),
            color = SlateSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.2.dp, TacticalCyan.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (stacked) 14.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "OPERATION BRIEFING",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Choose combat ruleset and drop sector",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_mission_modal_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close briefing",
                            tint = TextSecondary
                        )
                    }
                }

                if (stacked) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("COMBAT MODES", style = MaterialTheme.typography.labelLarge, color = TacticalCyan)
                        GameMode.entries.forEach { gm ->
                            val selected = settings.gameMode == gm
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectGameMode(gm) }
                                    .testTag("mode_${gm.name.lowercase()}"),
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) TacticalCyan.copy(alpha = 0.16f) else SlateSurfaceElevated,
                                border = BorderStroke(if (selected) 1.4.dp else 1.dp, if (selected) TacticalCyan else TitaniumBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = gm.displayName.uppercase(),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (selected) TacticalCyan else TextPrimary
                                        )
                                        Text(
                                            text = gm.subtitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(if (selected) TacticalCyan else TitaniumBorder, CircleShape)
                                    )
                                }
                            }
                        }

                        Text("DROP SECTOR", style = MaterialTheme.typography.labelLarge, color = SolarAmber)
                        SectorCard(WorldSector.METROPOLIS, Icons.Filled.Apartment, settings.selectedSector == WorldSector.METROPOLIS, onClick = { onSelectSector(WorldSector.METROPOLIS) })
                        SectorCard(WorldSector.MEGA_LAB, Icons.Filled.Science, settings.selectedSector == WorldSector.MEGA_LAB, onClick = { onSelectSector(WorldSector.MEGA_LAB) })
                        SectorCard(WorldSector.ABANDONED_INDUSTRY, Icons.Filled.Factory, settings.selectedSector == WorldSector.ABANDONED_INDUSTRY, onClick = { onSelectSector(WorldSector.ABANDONED_INDUSTRY) })
                        SectorCard(WorldSector.WOODEN_VILLAGE, Icons.Filled.Cabin, settings.selectedSector == WorldSector.WOODEN_VILLAGE, onClick = { onSelectSector(WorldSector.WOODEN_VILLAGE) })
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("confirm_mission_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TacticalCyan, contentColor = ObsidianVoid)
                    ) {
                        Text("CONFIRM SELECTION", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1.15f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "COMBAT MODES",
                                style = MaterialTheme.typography.labelLarge,
                                color = TacticalCyan
                            )
                            GameMode.entries.forEach { gm ->
                                val selected = settings.gameMode == gm
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSelectGameMode(gm) }
                                        .testTag("mode_${gm.name.lowercase()}"),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) TacticalCyan.copy(alpha = 0.16f) else SlateSurfaceElevated,
                                    border = BorderStroke(
                                        width = if (selected) 1.4.dp else 1.dp,
                                        color = if (selected) TacticalCyan else TitaniumBorder
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = gm.displayName.uppercase(),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (selected) TacticalCyan else TextPrimary
                                            )
                                            Text(
                                                text = gm.subtitle,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .background(
                                                    color = if (selected) TacticalCyan else TitaniumBorder,
                                                    shape = CircleShape
                                                )
                                        )
                                    }
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "DROP SECTOR",
                                style = MaterialTheme.typography.labelLarge,
                                color = SolarAmber
                            )
                            SectorCard(
                                sector = WorldSector.METROPOLIS,
                                icon = Icons.Filled.Apartment,
                                selected = settings.selectedSector == WorldSector.METROPOLIS,
                                onClick = { onSelectSector(WorldSector.METROPOLIS) }
                            )
                            SectorCard(
                                sector = WorldSector.MEGA_LAB,
                                icon = Icons.Filled.Science,
                                selected = settings.selectedSector == WorldSector.MEGA_LAB,
                                onClick = { onSelectSector(WorldSector.MEGA_LAB) }
                            )
                            SectorCard(
                                sector = WorldSector.ABANDONED_INDUSTRY,
                                icon = Icons.Filled.Factory,
                                selected = settings.selectedSector == WorldSector.ABANDONED_INDUSTRY,
                                onClick = { onSelectSector(WorldSector.ABANDONED_INDUSTRY) }
                            )
                            SectorCard(
                                sector = WorldSector.WOODEN_VILLAGE,
                                icon = Icons.Filled.Cabin,
                                selected = settings.selectedSector == WorldSector.WOODEN_VILLAGE,
                                onClick = { onSelectSector(WorldSector.WOODEN_VILLAGE) }
                            )

                            Spacer(modifier = Modifier.weight(1f))

                            Button(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("confirm_mission_button"),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TacticalCyan,
                                    contentColor = ObsidianVoid
                                )
                            ) {
                                Text(
                                    text = "CONFIRM SELECTION",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbySettingsModal(
    settings: GameSettings,
    onSelectDifficulty: (BotDifficulty) -> Unit,
    onSelectBotCount: (Int) -> Unit,
    onSelectMatchDurationMin: (Int) -> Unit,
    onSelectQuality: (GraphicsQuality) -> Unit,
    onSelectTimePreset: (TimePreset) -> Unit,
    onSelectWeather: (WeatherMode) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onInvertYChange: (Boolean) -> Unit,
    onSoundEnabledChange: (Boolean) -> Unit,
    onSfxVolumeChange: (Float) -> Unit,
    onOpenHudEditor: () -> Unit,
    onDismiss: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.80f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        val narrow = maxWidth < 520.dp
        Surface(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(if (narrow) 12.dp else 20.dp)
                .fillMaxWidth(if (narrow) 0.96f else 0.82f)
                .widthIn(max = 580.dp)
                .fillMaxHeight(0.88f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(16.dp),
            color = SlateSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.2.dp, TitaniumBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (narrow) 14.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TACTICAL & WORLD CONFIG",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_settings_modal_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close settings",
                            tint = TextSecondary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ParameterRow("BOT DIFFICULTY") {
                        BotDifficulty.entries.forEach { diff ->
                            OptionChip(
                                label = diff.displayName,
                                selected = settings.difficulty == diff,
                                accent = SolarAmber,
                                onClick = { onSelectDifficulty(diff) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("diff_${diff.name.lowercase()}")
                            )
                        }
                    }

                    ParameterRow("BOT SQUAD SIZE") {
                        listOf(4, 8, 12).forEach { count ->
                            OptionChip(
                                label = "$count BOTS",
                                selected = settings.botCount == count,
                                accent = TacticalCyan,
                                onClick = { onSelectBotCount(count) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("botcount_$count")
                            )
                        }
                    }

                    ParameterRow("MATCH PLAY TIME") {
                        listOf(3, 5, 8, 12, 15).forEach { mins ->
                            OptionChip(
                                label = "${mins}M",
                                selected = settings.matchDurationMin == mins,
                                accent = SolarAmber,
                                onClick = { onSelectMatchDurationMin(mins) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("duration_$mins")
                            )
                        }
                    }

                    // Pre-match Game Controls & HUD Layout Customization
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SlateSurfaceElevated,
                        border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.40f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "GAME CONTROLS & HUD",
                                style = MaterialTheme.typography.labelSmall,
                                color = TacticalCyan
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("LOOK SENSITIVITY", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Text(
                                    "${String.format("%.2f", settings.lookSensitivity)}x",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalCyan
                                )
                            }
                            Slider(
                                value = settings.lookSensitivity,
                                onValueChange = onSensitivityChange,
                                valueRange = 0.4f..2.2f,
                                colors = SliderDefaults.colors(
                                    thumbColor = TacticalCyan,
                                    activeTrackColor = TacticalCyan
                                ),
                                modifier = Modifier.testTag("lobby_sensitivity_slider")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("HAPTICS", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    Switch(
                                        checked = settings.hapticsEnabled,
                                        onCheckedChange = onHapticsChange,
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = ObsidianVoid,
                                            checkedTrackColor = TacticalCyan
                                        ),
                                        modifier = Modifier.testTag("lobby_haptics_toggle")
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("INVERT Y", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    Switch(
                                        checked = settings.invertY,
                                        onCheckedChange = onInvertYChange,
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = ObsidianVoid,
                                            checkedTrackColor = SolarAmber
                                        ),
                                        modifier = Modifier.testTag("lobby_invert_y_toggle")
                                    )
                                }
                            }
                            androidx.compose.material3.OutlinedButton(
                                onClick = onOpenHudEditor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("lobby_inline_customize_hud_button"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.2.dp, SolarAmber.copy(alpha = 0.85f))
                            ) {
                                Text(
                                    text = "CUSTOMIZE HUD CONTROLS & LAYOUT",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SolarAmber,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    ParameterRow("GRAPHICS PROFILE") {
                        GraphicsQuality.entries.forEach { q ->
                            OptionChip(
                                label = q.displayName,
                                selected = settings.quality == q,
                                accent = TacticalCyan,
                                onClick = { onSelectQuality(q) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("quality_${q.name.lowercase()}")
                            )
                        }
                    }

                    ParameterRow("LIGHTING") {
                        TimePreset.entries.forEach { preset ->
                            OptionChip(
                                label = preset.name,
                                selected = settings.timePreset == preset,
                                accent = SolarAmber,
                                onClick = { onSelectTimePreset(preset) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("time_${preset.name.lowercase()}")
                            )
                        }
                    }

                    ParameterRow("WEATHER") {
                        WeatherMode.entries.forEach { weather ->
                            OptionChip(
                                label = weather.displayName,
                                selected = settings.weatherMode == weather,
                                accent = TacticalCyan,
                                onClick = { onSelectWeather(weather) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("weather_${weather.name.lowercase()}")
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("SOUND & AUDIO", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Switch(
                                checked = settings.soundEnabled,
                                onCheckedChange = onSoundEnabledChange,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianVoid,
                                    checkedTrackColor = TacticalCyan
                                ),
                                modifier = Modifier.testTag("lobby_sfx_toggle")
                            )
                        }
                        if (settings.soundEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("SFX VOLUME", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                Text(
                                    "${(settings.sfxVolume * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TacticalCyan
                                )
                            }
                            Slider(
                                value = settings.sfxVolume,
                                onValueChange = onSfxVolumeChange,
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = TacticalCyan,
                                    activeTrackColor = TacticalCyan
                                ),
                                modifier = Modifier.testTag("lobby_sfx_volume_slider")
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = onOpenHudEditor,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("lobby_customize_hud_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SolarAmber.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = "CUSTOMIZE HUD",
                            style = MaterialTheme.typography.labelLarge,
                            color = SolarAmber
                        )
                    }

                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("done_settings_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalCyan,
                            contentColor = ObsidianVoid
                        )
                    ) {
                        Text(
                            text = "APPLY & RETURN",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ParameterRow(
    title: String,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
private fun SectorCard(
    sector: WorldSector,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("sector_${sector.name.lowercase()}"),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) TacticalCyan.copy(alpha = 0.16f) else SlateSurfaceElevated,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) TacticalCyan else TitaniumBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = sector.displayName,
                tint = if (selected) TacticalCyan else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Column(verticalArrangement = Arrangement.Center) {
                Text(
                    text = sector.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) TacticalCyan else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = sector.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) TextPrimary.copy(alpha = 0.85f) else TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun OptionChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) accent.copy(alpha = 0.20f) else SlateSurface,
        border = BorderStroke(1.dp, if (selected) accent else TitaniumBorder)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) accent else TextSecondary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ArmoryWeaponModal(
    equippedWeapon: WeaponType,
    onSelectWeapon: (WeaponType) -> Unit,
    onDismiss: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.78f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxWidth < 620.dp
        Surface(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(if (compact) 12.dp else 20.dp)
                .fillMaxWidth(if (compact) 0.96f else 0.86f)
                .widthIn(max = 860.dp)
                .fillMaxHeight(0.88f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(16.dp),
            color = SlateSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.2.dp, TacticalCyan.copy(alpha = 0.50f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 14.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ARMORY · WEAPON LOCKER",
                            style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Select any sci-fi gun to equip live on your mech",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_armory_modal_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close Armory",
                            tint = TextSecondary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WeaponType.entries.chunked(if (compact) 1 else 2).forEach { rowWeapons ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowWeapons.forEach { weapon ->
                                val selected = weapon == equippedWeapon
                                val accent = Color(weapon.colorR, weapon.colorG, weapon.colorB)
                                val dmgNorm = ((weapon.damage * weapon.pellets) / 85f).coerceIn(0.12f, 1f)
                                val rofNorm = ((1f / weapon.fireIntervalSec) / 14f).coerceIn(0.12f, 1f)
                                val rngNorm = (weapon.idealMaxRange / 95f).coerceIn(0.12f, 1f)
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectWeapon(weapon) }
                                        .testTag("armory_weapon_${weapon.name.lowercase()}"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) accent.copy(alpha = 0.16f) else SlateSurfaceElevated,
                                    border = BorderStroke(if (selected) 1.6.dp else 1.dp, if (selected) accent else TitaniumBorder)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = weapon.displayName.uppercase(),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (selected) accent else TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "MAG ${weapon.magSize} · ${weapon.shortCode}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextSecondary
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (selected) accent else accent.copy(alpha = 0.18f)
                                            ) {
                                                Text(
                                                    text = if (selected) "EQUIPPED" else "EQUIP",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (selected) ObsidianVoid else accent,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        WeaponStatRow("DMG", dmgNorm, accent)
                                        WeaponStatRow("ROF", rofNorm, accent)
                                        WeaponStatRow("RNG", rngNorm, accent)
                                    }
                                }
                            }
                            if (rowWeapons.size == 1 && !compact) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponStatRow(label: String, value: Float, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.width(30.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(ObsidianVoid.copy(alpha = 0.72f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value)
                    .fillMaxHeight()
                    .background(color)
            )
        }
    }
}
