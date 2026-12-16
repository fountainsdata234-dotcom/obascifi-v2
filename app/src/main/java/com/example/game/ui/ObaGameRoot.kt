package com.example.game.ui

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.game.engine.ObaFilamentView
import com.example.game.model.GameScreenState

@Composable
fun ObaGameRoot(viewModel: ObaViewModel = viewModel()) {
    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val matchResult by viewModel.matchResult.collectAsStateWithLifecycle()
    val lobbyFocus by viewModel.lobbyFocus.collectAsStateWithLifecycle()
    var editingHudLayout by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val filamentView = remember {
        ObaFilamentView(
            context = context,
            simulation = viewModel.simulation,
            onHudSnapshot = viewModel::onHudSnapshot
        ).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
    }

    LaunchedEffect(settings.quality, filamentView) {
        filamentView.applyQuality(settings.quality)
    }

    val render3dActive = screenState == GameScreenState.DEPLOY ||
        screenState == GameScreenState.PLAYING ||
        screenState == GameScreenState.PAUSED

    LaunchedEffect(screenState, filamentView) {
        if (render3dActive) {
            filamentView.onResumeView()
        } else {
            filamentView.onPauseView()
        }
    }

    DisposableEffect(lifecycleOwner, filamentView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val cur = viewModel.screenState.value
                    if (cur == GameScreenState.DEPLOY || cur == GameScreenState.PLAYING || cur == GameScreenState.PAUSED) {
                        filamentView.onResumeView()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    filamentView.onPauseView()
                    viewModel.pauseGame()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            filamentView.destroyView()
        }
    }

    BackHandler(enabled = editingHudLayout || screenState != GameScreenState.DEPLOY) {
        if (editingHudLayout) {
            editingHudLayout = false
        } else {
            when (screenState) {
                GameScreenState.PLAYING -> viewModel.pauseGame()
                GameScreenState.PAUSED -> viewModel.resumeGame()
                GameScreenState.RESULTS -> viewModel.returnToSectorSelect()
                GameScreenState.DEPLOY -> Unit
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (render3dActive) {
            AndroidView(
                factory = { filamentView },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (editingHudLayout) {
            HudLayoutEditorOverlay(
                initialLayout = settings.hudLayout,
                onSave = { updated ->
                    viewModel.playUiConfirm()
                    viewModel.saveHudLayout(updated)
                    editingHudLayout = false
                },
                onCancel = {
                    viewModel.playUiBack()
                    editingHudLayout = false
                }
            )
        } else {
            when (screenState) {
                GameScreenState.DEPLOY -> {
                    DeployScreen(
                        settings = settings,
                        lobbyFocus = lobbyFocus,
                        onRotateCharacter = viewModel::rotateLobbyCharacter,
                        onSelectLobbyFocus = viewModel::selectLobbyFocus,
                        onSelectSector = viewModel::selectSector,
                        onSelectGameMode = viewModel::selectGameMode,
                        onSelectSkin = viewModel::selectOperativeSkin,
                        onSelectDifficulty = viewModel::selectDifficulty,
                        onSelectBotCount = viewModel::selectBotCount,
                        onSelectQuality = viewModel::selectQuality,
                        onSelectTimePreset = viewModel::selectTimePreset,
                        onSelectWeather = viewModel::selectWeather,
                        onSoundEnabledChange = viewModel::setSoundEnabled,
                        onSfxVolumeChange = viewModel::setSfxVolume,
                        onPlayUiClick = viewModel::playUiClick,
                        onPlayUiBack = viewModel::playUiBack,
                        onOpenHudEditor = { editingHudLayout = true },
                        onDeploy = viewModel::deploy
                    )
                }
                GameScreenState.PLAYING -> {
                    CombatHudSection(
                        viewModel = viewModel,
                        hudLayout = settings.hudLayout,
                        hapticsEnabled = settings.hapticsEnabled,
                        onPause = viewModel::pauseGame
                    )
                }
                GameScreenState.PAUSED -> {
                    CombatHudSection(
                        viewModel = viewModel,
                        hudLayout = settings.hudLayout,
                        hapticsEnabled = settings.hapticsEnabled,
                        onPause = viewModel::pauseGame
                    )
                    PauseSettingsModal(
                        settings = settings,
                        onSelectQuality = viewModel::selectQuality,
                        onSelectTimePreset = viewModel::selectTimePreset,
                        onSelectWeather = viewModel::selectWeather,
                        onSensitivityChange = viewModel::setLookSensitivity,
                        onHapticsChange = viewModel::setHapticsEnabled,
                        onSoundEnabledChange = viewModel::setSoundEnabled,
                        onSfxVolumeChange = viewModel::setSfxVolume,
                        onTrainingMovingChange = viewModel::setTrainingMovingTargets,
                        onOpenHudEditor = { editingHudLayout = true },
                        onResume = viewModel::resumeGame,
                        onRedeploy = viewModel::deploy,
                        onSectorSelect = viewModel::returnToSectorSelect
                    )
                }
                GameScreenState.RESULTS -> {
                    val summary = matchResult ?: viewModel.simulation.matchManager.buildResultSummary()
                    MatchResultsModal(
                        result = summary,
                        bestScore = settings.bestScore,
                        onRestartMatch = viewModel::deploy,
                        onReturnToMenu = viewModel::returnToSectorSelect
                    )
                }
            }
        }
    }
}

@Composable
private fun CombatHudSection(
    viewModel: ObaViewModel,
    hudLayout: Map<com.example.game.model.HudElementId, com.example.game.model.HudControlPlacement>,
    hapticsEnabled: Boolean,
    onPause: () -> Unit
) {
    val hudState by viewModel.hudState.collectAsStateWithLifecycle()
    CombatHudOverlay(
        hud = hudState,
        hudLayout = hudLayout,
        inputState = viewModel.simulation.input,
        hapticsEnabled = hapticsEnabled,
        onPause = onPause,
        onSwitchWeapon = viewModel::switchWeapon,
        onReload = viewModel::requestReload,
        onToggleAim = viewModel::toggleAim,
        onToggleCrouch = viewModel::toggleCrouch,
        onThrowGrenade = viewModel::throwGrenade
    )
}
