package com.example.game.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.game.model.GameMode
import com.example.game.model.GameSettings
import com.example.game.model.GraphicsQuality
import com.example.game.model.MatchResultSummary
import com.example.game.model.TimePreset
import com.example.game.model.WeatherMode
import com.example.ui.theme.CrimsonThreat
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SolarAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TitaniumBorder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PauseSettingsModal(
    settings: GameSettings,
    onSelectQuality: (GraphicsQuality) -> Unit,
    onSelectTimePreset: (TimePreset) -> Unit,
    onSelectWeather: (WeatherMode) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onSoundEnabledChange: (Boolean) -> Unit = {},
    onSfxVolumeChange: (Float) -> Unit = {},
    onTrainingMovingChange: (Boolean) -> Unit,
    onOpenHudEditor: () -> Unit,
    onResume: () -> Unit,
    onRedeploy: () -> Unit,
    onSectorSelect: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.80f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxWidth < 560.dp
        Surface(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth(if (compact) 0.96f else 0.90f),
            shape = RoundedCornerShape(16.dp),
            color = SlateSurface,
            border = BorderStroke(1.2.dp, TitaniumBorder)
        ) {
            Column(
                modifier = Modifier
                    .padding(if (compact) 14.dp else 20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "TACTICAL SETTINGS",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (settings.gameMode == GameMode.TRAINING) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("MOVING BOTS", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Switch(
                                    checked = settings.trainingMovingTargets,
                                    onCheckedChange = onTrainingMovingChange,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = ObsidianVoid,
                                        checkedTrackColor = SolarAmber
                                    )
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("SFX", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Switch(
                                checked = settings.soundEnabled,
                                onCheckedChange = onSoundEnabledChange,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianVoid,
                                    checkedTrackColor = ShieldEmerald
                                )
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("HAPTICS", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Switch(
                                checked = settings.hapticsEnabled,
                                onCheckedChange = onHapticsChange,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianVoid,
                                    checkedTrackColor = TacticalCyan
                                )
                            )
                        }
                    }
                }

                SettingChipRow(
                    title = "GRAPHICS PROFILE",
                    items = GraphicsQuality.entries.map { it.displayName to (settings.quality == it) },
                    accent = TacticalCyan,
                    onClickIndex = { onSelectQuality(GraphicsQuality.entries[it]) }
                )

                SettingChipRow(
                    title = "TIME OF DAY",
                    items = TimePreset.entries.map { it.displayName to (settings.timePreset == it) },
                    accent = SolarAmber,
                    onClickIndex = { onSelectTimePreset(TimePreset.entries[it]) }
                )

                SettingChipRow(
                    title = "ATMOSPHERIC WEATHER",
                    items = WeatherMode.entries.map { it.displayName to (settings.weatherMode == it) },
                    accent = TacticalCyan,
                    onClickIndex = { onSelectWeather(WeatherMode.entries[it]) }
                )

                if (compact) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SensitivitySliderBlock(settings.lookSensitivity, onSensitivityChange, Modifier.fillMaxWidth())
                        VolumeSliderBlock(settings.sfxVolume, settings.soundEnabled, onSfxVolumeChange, Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        SensitivitySliderBlock(settings.lookSensitivity, onSensitivityChange, Modifier.weight(1f))
                        VolumeSliderBlock(settings.sfxVolume, settings.soundEnabled, onSfxVolumeChange, Modifier.weight(1f))
                    }
                }

                if (compact) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenHudEditor,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pause_customize_hud_button"),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.7f))
                            ) {
                                Text("EDIT HUD", style = MaterialTheme.typography.labelLarge, color = TacticalCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onSectorSelect,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("change_sector_button"),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, TitaniumBorder)
                            ) {
                                Text("MENU", style = MaterialTheme.typography.labelLarge, color = TextSecondary, maxLines = 1)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRedeploy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("redeploy_button"),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, SolarAmber)
                            ) {
                                Text("RESTART", style = MaterialTheme.typography.labelLarge, color = SolarAmber, maxLines = 1)
                            }
                            Button(
                                onClick = onResume,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("resume_button"),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TacticalCyan,
                                    contentColor = ObsidianVoid
                                )
                            ) {
                                Text("RESUME", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenHudEditor,
                            modifier = Modifier
                                .weight(1.1f)
                                .height(48.dp)
                                .testTag("pause_customize_hud_button"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.7f))
                        ) {
                            Text("EDIT HUD", style = MaterialTheme.typography.labelLarge, color = TacticalCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onSectorSelect,
                            modifier = Modifier
                                .weight(0.9f)
                                .height(48.dp)
                                .testTag("change_sector_button"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, TitaniumBorder)
                        ) {
                            Text("MENU", style = MaterialTheme.typography.labelLarge, color = TextSecondary, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onRedeploy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("redeploy_button"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, SolarAmber)
                        ) {
                            Text("RESTART", style = MaterialTheme.typography.labelLarge, color = SolarAmber, maxLines = 1)
                        }
                        Button(
                            onClick = onResume,
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp)
                                .testTag("resume_button"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TacticalCyan,
                                contentColor = ObsidianVoid
                            )
                        ) {
                            Text("RESUME", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SensitivitySliderBlock(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("LOOK SENSITIVITY", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Text(
                text = "${String.format("%.1f", value)}x",
                style = MaterialTheme.typography.labelSmall,
                color = TacticalCyan
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0.4f..2.2f,
            colors = SliderDefaults.colors(
                thumbColor = TacticalCyan,
                activeTrackColor = TacticalCyan
            )
        )
    }
}

@Composable
private fun VolumeSliderBlock(
    value: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("SFX VOLUME", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Text(
                text = "${(value * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = ShieldEmerald
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            enabled = enabled,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = ShieldEmerald,
                activeTrackColor = ShieldEmerald
            )
        )
    }
}

@Composable
fun MatchResultsModal(
    result: MatchResultSummary,
    bestScore: Int,
    onRestartMatch: () -> Unit,
    onReturnToMenu: () -> Unit
) {
    val accent = if (result.playerVictory) ShieldEmerald else CrimsonThreat
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.86f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = SlateSurface,
            border = BorderStroke(1.5.dp, accent.copy(alpha = 0.7f))
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = result.mode.displayName.uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = TacticalCyan
                )
                Text(
                    text = result.winnerLabel,
                    style = MaterialTheme.typography.headlineMedium,
                    color = accent
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    if (result.mode.isTeamBased && result.mode != GameMode.SURVIVAL && result.mode != GameMode.TRAINING) {
                        SummaryMetric("BLUE", result.blueScore.toString())
                        SummaryMetric("RED", result.redScore.toString())
                    } else if (result.mode == GameMode.SURVIVAL) {
                        SummaryMetric("WAVES", result.wavesCleared.toString())
                    }
                    SummaryMetric("ELIMS", result.playerEliminations.toString())
                    SummaryMetric("DEATHS", result.playerDeaths.toString())
                    SummaryMetric("SCORE", result.playerScore.toString())
                    SummaryMetric("BEST", maxOf(bestScore, result.playerScore).toString())
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onReturnToMenu,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("results_menu_button"),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, TitaniumBorder)
                    ) {
                        Text("MAIN MENU", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    }
                    Button(
                        onClick = onRestartMatch,
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("respawn_button"),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalCyan,
                            contentColor = ObsidianVoid
                        )
                    ) {
                        Text("PLAY AGAIN", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingChipRow(
    title: String,
    items: List<Pair<String, Boolean>>,
    accent: Color,
    onClickIndex: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEachIndexed { idx, (label, selected) ->
                OptionChip(
                    label = label,
                    selected = selected,
                    accent = accent,
                    onClick = { onClickIndex(idx) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
    }
}
