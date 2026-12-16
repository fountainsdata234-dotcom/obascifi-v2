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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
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
import com.example.game.model.BotDifficulty
import com.example.game.model.GameMode
import com.example.game.model.GameSettings
import com.example.game.model.GraphicsQuality
import com.example.game.model.LobbyZoneFocus
import com.example.game.model.OperativeSkin
import com.example.game.model.TimePreset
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
    onRotateCharacter: (Float) -> Unit,
    onSelectLobbyFocus: (LobbyZoneFocus) -> Unit,
    onSelectSector: (WorldSector) -> Unit,
    onSelectGameMode: (GameMode) -> Unit,
    onSelectSkin: (OperativeSkin) -> Unit,
    onSelectDifficulty: (BotDifficulty) -> Unit,
    onSelectBotCount: (Int) -> Unit,
    onSelectQuality: (GraphicsQuality) -> Unit,
    onSelectTimePreset: (TimePreset) -> Unit,
    onSelectWeather: (WeatherMode) -> Unit,
    onSoundEnabledChange: (Boolean) -> Unit = {},
    onSfxVolumeChange: (Float) -> Unit = {},
    onPlayUiClick: () -> Unit = {},
    onPlayUiBack: () -> Unit = {},
    onOpenHudEditor: () -> Unit,
    onDeploy: () -> Unit
) {
    var showMissionModal by remember { mutableStateOf(false) }
    var showSettingsModal by remember { mutableStateOf(false) }

    BackHandler(enabled = showMissionModal || showSettingsModal) {
        onPlayUiBack()
        showMissionModal = false
        showSettingsModal = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-viewport drag surface to spin the 3D operative 360 degrees
        Box(
            modifier = Modifier
                .fillMaxSize()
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

        // Main sleek HUD overlay
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // TOP HEADER: Custom OBΛ V2 sci-fi wordmark + Sector Telemetry & Settings icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObaSciFiLogo(height = 36.dp, showSubtitle = true)

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SlateGlass.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, TitaniumBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Public,
                                contentDescription = null,
                                tint = ShieldEmerald,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${settings.selectedSector.displayName.uppercase()}  ·  ${settings.timePreset.displayName.uppercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (settings.bestScore > 0) {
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

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SlateGlass.copy(alpha = 0.84f),
                        border = BorderStroke(1.dp, TitaniumBorder)
                    ) {
                        IconButton(
                            onClick = {
                                onPlayUiClick()
                                showSettingsModal = true
                            },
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
            }

            // BOTTOM BAR: Operative toggle (left) + Turntable hint (center) + Compact Mission Pill & Deploy CTA (right)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                // Bottom-left: Operative selection card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SlateGlass.copy(alpha = 0.84f),
                    border = BorderStroke(1.dp, TitaniumBorder),
                    modifier = Modifier.widthIn(min = 240.dp, max = 300.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "OPERATIVE LOADOUT",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                        Text(
                            text = if (settings.operativeSkin == OperativeSkin.CYBER) {
                                "Cyber Vanguard · Plasma & Carbine"
                            } else {
                                "Tactical Ranger · Combat Ops"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TacticalCyan.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Bottom-center: Sci-Fi Lab bay camera tour + turntable cue
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SlateGlass.copy(alpha = 0.80f),
                        border = BorderStroke(1.dp, TitaniumBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                                    border = if (active) BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.7f)) else null
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 10.dp)
                                    ) {
                                        Text(
                                            text = zone.displayName.uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) TacticalCyan else TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = ObsidianVoid.copy(alpha = 0.52f),
                        border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.25f))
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
                            Text(
                                text = "DRAG TO ROTATE",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                // Bottom-right: Compact active mission pill (opens modal) + primary DEPLOY CTA
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.widthIn(min = 250.dp, max = 320.dp)
                ) {
                    // Single compact mission badge — full mode list hidden inside modal
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onPlayUiClick()
                                showMissionModal = true
                            }
                            .testTag("mission_selector_button"),
                        shape = RoundedCornerShape(12.dp),
                        color = SlateGlass.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(TacticalCyan.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Radar,
                                        contentDescription = null,
                                        tint = TacticalCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = settings.gameMode.displayName.uppercase(),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${settings.selectedSector.displayName} · ${settings.difficulty.displayName} · ${settings.botCount} Bots",
                                        style = MaterialTheme.typography.bodyMedium,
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

                    Button(
                        onClick = onDeploy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("deploy_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalCyan,
                            contentColor = ObsidianVoid
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Deploy",
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "DEPLOY",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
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
private fun MissionAndSectorModal(
    settings: GameSettings,
    onSelectGameMode: (GameMode) -> Unit,
    onSelectSector: (WorldSector) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.78f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(20.dp)
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.88f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(16.dp),
            color = SlateSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.2.dp, TacticalCyan.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "OPERATION BRIEFING",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Choose combat ruleset and drop sector",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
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

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Left: 7 Game Modes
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

                    // Right: 4 Drop Sectors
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
                            sector = WorldSector.PYRAMID,
                            icon = Icons.Filled.ChangeHistory,
                            selected = settings.selectedSector == WorldSector.PYRAMID,
                            onClick = { onSelectSector(WorldSector.PYRAMID) }
                        )
                        SectorCard(
                            sector = WorldSector.DESERT,
                            icon = Icons.Filled.Landscape,
                            selected = settings.selectedSector == WorldSector.DESERT,
                            onClick = { onSelectSector(WorldSector.DESERT) }
                        )
                        SectorCard(
                            sector = WorldSector.INDUSTRIAL,
                            icon = Icons.Filled.Factory,
                            selected = settings.selectedSector == WorldSector.INDUSTRIAL,
                            onClick = { onSelectSector(WorldSector.INDUSTRIAL) }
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

@Composable
private fun LobbySettingsModal(
    settings: GameSettings,
    onSelectDifficulty: (BotDifficulty) -> Unit,
    onSelectBotCount: (Int) -> Unit,
    onSelectQuality: (GraphicsQuality) -> Unit,
    onSelectTimePreset: (TimePreset) -> Unit,
    onSelectWeather: (WeatherMode) -> Unit,
    onSoundEnabledChange: (Boolean) -> Unit,
    onSfxVolumeChange: (Float) -> Unit,
    onOpenHudEditor: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.78f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(20.dp)
                .widthIn(min = 380.dp, max = 560.dp)
                .fillMaxHeight(0.86f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(16.dp),
            color = SlateSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.2.dp, TitaniumBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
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
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
