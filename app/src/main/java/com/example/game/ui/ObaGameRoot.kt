package com.example.game.ui

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.game.engine.ObaFilamentView
import com.example.game.model.DeployTransitionPhase
import com.example.game.model.GameScreenState
import com.example.ui.theme.CrimsonThreat
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ObaGameRoot(viewModel: ObaViewModel = viewModel()) {
    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val matchResult by viewModel.matchResult.collectAsStateWithLifecycle()
    val lobbyFocus by viewModel.lobbyFocus.collectAsStateWithLifecycle()
    val lobbyPreviewWeapon by viewModel.lobbyPreviewWeapon.collectAsStateWithLifecycle()
    val liveHud by viewModel.hudState.collectAsStateWithLifecycle()
    var editingHudLayout by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var filamentView by remember { mutableStateOf<ObaFilamentView?>(null) }
    var engineInitError by remember { mutableStateOf<String?>(null) }
    var initAttempt by remember { mutableStateOf(0) }

    LaunchedEffect(initAttempt) {
        if (filamentView == null) {
            kotlinx.coroutines.delay(32L)
            try {
                filamentView = ObaFilamentView(
                    context = context,
                    simulation = viewModel.simulation,
                    onHudSnapshot = viewModel::onHudSnapshot
                ).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                engineInitError = null
            } catch (t: Throwable) {
                engineInitError = t.message ?: t.javaClass.simpleName
            }
        }
    }

    LaunchedEffect(settings.quality, filamentView) {
        filamentView?.applyQuality(settings.quality)
    }

    val render3dActive = screenState == GameScreenState.DEPLOY ||
        screenState == GameScreenState.PLAYING ||
        screenState == GameScreenState.PAUSED

    LaunchedEffect(screenState, filamentView) {
        val view = filamentView ?: return@LaunchedEffect
        if (render3dActive) {
            view.onResumeView()
        } else {
            view.onPauseView()
        }
    }

    DisposableEffect(lifecycleOwner, filamentView) {
        val view = filamentView
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val cur = viewModel.screenState.value
                    if (cur == GameScreenState.DEPLOY || cur == GameScreenState.PLAYING || cur == GameScreenState.PAUSED) {
                        view?.onResumeView()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    view?.onPauseView()
                    viewModel.pauseGame()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            view?.destroyView()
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
        val activeView = filamentView
        if (render3dActive && activeView != null) {
            AndroidView(
                factory = { activeView },
                modifier = Modifier.fillMaxSize()
            )
        } else if (render3dActive) {
            ObaBootOverlay(
                errorMessage = null,
                onRetry = {}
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
                        previewWeapon = lobbyPreviewWeapon,
                        deployTransitionPhase = liveHud.deployTransitionPhase,
                        onRotateCharacter = viewModel::rotateLobbyCharacter,
                        onSelectLobbyFocus = viewModel::selectLobbyFocus,
                        onSelectSector = viewModel::selectSector,
                        onSelectGameMode = viewModel::selectGameMode,
                        onSelectSkin = viewModel::selectOperativeSkin,
                        onSelectPreviewWeapon = viewModel::selectLobbyPreviewWeapon,
                        onSelectDifficulty = viewModel::selectDifficulty,
                        onSelectBotCount = viewModel::selectBotCount,
                        onSelectMatchDurationMin = viewModel::selectMatchDurationMin,
                        onSelectQuality = viewModel::selectQuality,
                        onSelectTimePreset = viewModel::selectTimePreset,
                        onSelectWeather = viewModel::selectWeather,
                        onSensitivityChange = viewModel::setLookSensitivity,
                        onHapticsChange = viewModel::setHapticsEnabled,
                        onInvertYChange = viewModel::setInvertY,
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

        val initErr = engineInitError
        if (render3dActive && activeView == null && initErr != null) {
            ObaBootOverlay(
                errorMessage = initErr,
                onRetry = {
                    engineInitError = null
                    initAttempt++
                }
            )
        }

        if (liveHud.deployTransitionPhase != DeployTransitionPhase.IDLE) {
            EyelidTransitionOverlay(
                phase = liveHud.deployTransitionPhase,
                progress = liveHud.deployTransitionProgress
            )
        }
    }
}

@Composable
private fun EyelidTransitionOverlay(
    phase: DeployTransitionPhase,
    progress: Float
) {
    Box(modifier = Modifier.fillMaxSize()) {
        when (phase) {
            DeployTransitionPhase.DOOR_OPENING -> {
                val p = progress.coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    TacticalCyan.copy(alpha = 0.08f + p * 0.22f),
                                    Color.Transparent,
                                    ObsidianVoid.copy(alpha = 0.25f + p * 0.25f)
                                )
                            )
                        )
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianVoid.copy(alpha = 0.72f),
                    border = BorderStroke(1.2.dp, TacticalCyan.copy(alpha = 0.85f))
                ) {
                    Text(
                        text = "LAUNCH BAY UNSEALED · DEPLOYING",
                        style = MaterialTheme.typography.labelLarge,
                        color = TacticalCyan,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }
            DeployTransitionPhase.EYE_CLOSING,
            DeployTransitionPhase.EYE_OPENING -> {
                val closedFrac = progress.coerceIn(0f, 1f)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val midY = h * 0.5f
                    // Curved upper and lower eyelids sweeping shut like blinking an eye
                    val arch = (1f - closedFrac) * h * 0.22f
                    val topEdgeY = midY * closedFrac
                    val botEdgeY = h - midY * closedFrac

                    val upperLid = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(w, 0f)
                        lineTo(w, (topEdgeY + arch * 0.35f).coerceAtMost(midY + 8f))
                        quadraticTo(
                            w * 0.5f,
                            (topEdgeY - arch).coerceAtLeast(0f).coerceAtMost(midY + 8f),
                            0f,
                            (topEdgeY + arch * 0.35f).coerceAtMost(midY + 8f)
                        )
                        close()
                    }
                    val lowerLid = Path().apply {
                        moveTo(0f, h)
                        lineTo(w, h)
                        lineTo(w, (botEdgeY - arch * 0.35f).coerceAtLeast(midY - 8f))
                        quadraticTo(
                            w * 0.5f,
                            (botEdgeY + arch).coerceAtMost(h).coerceAtLeast(midY - 8f),
                            0f,
                            (botEdgeY - arch * 0.35f).coerceAtLeast(midY - 8f)
                        )
                        close()
                    }
                    drawPath(upperLid, color = Color(0xFF020408))
                    drawPath(lowerLid, color = Color(0xFF020408))

                    // Soft cyan visor/optic slit flash near full closure
                    if (closedFrac > 0.72f) {
                        val slitAlpha = ((closedFrac - 0.72f) / 0.28f).coerceIn(0f, 1f) * 0.75f
                        val slitPath = Path().apply {
                            moveTo(0f, midY)
                            quadraticTo(w * 0.5f, midY, w, midY)
                        }
                        drawPath(
                            slitPath,
                            color = TacticalCyan.copy(alpha = slitAlpha),
                            style = Stroke(width = (1f - slitAlpha * 0.5f) * 4.dp.toPx())
                        )
                    }
                }
            }
            DeployTransitionPhase.IDLE -> Unit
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

@Composable
private fun ObaBootOverlay(
    errorMessage: String?,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid),
        contentAlignment = Alignment.Center
    ) {
        if (errorMessage == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    color = TacticalCyan,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = "INITIALIZING TACTICAL HANGAR...",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SlateSurface,
                border = BorderStroke(1.2.dp, CrimsonThreat.copy(alpha = 0.7f)),
                modifier = Modifier.padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "3D RENDERER INITIALIZATION FAILED",
                        style = MaterialTheme.typography.titleMedium,
                        color = CrimsonThreat
                    )
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalCyan,
                            contentColor = ObsidianVoid
                        )
                    ) {
                        Text(
                            text = "RETRY",
                            style = MaterialTheme.typography.labelLarge,
                            color = ObsidianVoid
                        )
                    }
                }
            }
        }
    }
}
