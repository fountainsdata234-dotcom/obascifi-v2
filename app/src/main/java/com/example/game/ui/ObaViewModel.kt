package com.example.game.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.game.data.SettingsRepository
import com.example.game.engine.WorldSimulation
import com.example.game.model.BotDifficulty
import com.example.game.model.GameMode
import com.example.game.model.GameScreenState
import com.example.game.model.GameSettings
import com.example.game.model.GraphicsQuality
import com.example.game.model.HudControlPlacement
import com.example.game.model.HudElementId
import com.example.game.model.HudState
import com.example.game.model.LobbyZoneFocus
import com.example.game.model.MatchPhase
import com.example.game.model.MatchResultSummary
import com.example.game.model.OperativeSkin
import com.example.game.model.TimePreset
import com.example.game.model.WeaponType
import com.example.game.model.WeatherMode
import com.example.game.model.WorldSector
import com.example.game.model.defaultHudLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ObaViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SettingsRepository(application)
    val simulation = WorldSimulation()

    private val _screenState = MutableStateFlow(GameScreenState.DEPLOY)
    val screenState: StateFlow<GameScreenState> = _screenState.asStateFlow()

    private val _settings = MutableStateFlow(GameSettings())
    val settings: StateFlow<GameSettings> = _settings.asStateFlow()

    private val _hudState = MutableStateFlow(HudState())
    val hudState: StateFlow<HudState> = _hudState.asStateFlow()

    private val _matchResult = MutableStateFlow<MatchResultSummary?>(null)
    val matchResult: StateFlow<MatchResultSummary?> = _matchResult.asStateFlow()

    private val _lobbyFocus = MutableStateFlow(LobbyZoneFocus.OPERATIVE)
    val lobbyFocus: StateFlow<LobbyZoneFocus> = _lobbyFocus.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = repository.settingsFlow.first()
            _settings.value = saved
            simulation.settings = saved
            if (_screenState.value == GameScreenState.DEPLOY) {
                simulation.syncLobbyPreviewPosition()
            }
        }
        viewModelScope.launch {
            repository.settingsFlow.collect { updated ->
                _settings.value = updated
                simulation.settings = updated
            }
        }
        simulation.onMatchFinished = { summary ->
            viewModelScope.launch {
                repository.recordBestScore(summary.playerScore)
                _matchResult.value = summary
                _screenState.value = GameScreenState.RESULTS
            }
        }
    }

    fun onHudSnapshot(snapshot: HudState) {
        _hudState.value = snapshot
    }

    fun selectLobbyFocus(focus: LobbyZoneFocus) {
        _lobbyFocus.value = focus
        simulation.setLobbyFocusZone(focus)
    }

    fun selectSector(sector: WorldSector) {
        updateSettings { it.copy(selectedSector = sector) }
        if (_screenState.value == GameScreenState.DEPLOY) {
            simulation.syncLobbyPreviewPosition()
        }
    }

    fun selectGameMode(mode: GameMode) {
        updateSettings { it.copy(gameMode = mode) }
    }

    fun selectBotCount(count: Int) {
        updateSettings { it.copy(botCount = count.coerceIn(4, 14)) }
    }

    fun setTrainingMovingTargets(moving: Boolean) {
        updateSettings { updated ->
            val next = updated.copy(trainingMovingTargets = moving)
            for (b in simulation.bots) {
                b.stationaryTarget = (simulation.matchManager.mode == GameMode.TRAINING && !moving)
            }
            next
        }
    }

    fun selectOperativeSkin(skin: OperativeSkin) {
        updateSettings { it.copy(operativeSkin = skin) }
    }

    fun selectDifficulty(difficulty: BotDifficulty) {
        updateSettings { it.copy(difficulty = difficulty) }
    }

    fun selectQuality(quality: GraphicsQuality) {
        updateSettings { it.copy(quality = quality) }
    }

    fun selectTimePreset(preset: TimePreset) {
        updateSettings { it.copy(timePreset = preset) }
    }

    fun selectWeather(weather: WeatherMode) {
        updateSettings { it.copy(weatherMode = weather) }
    }

    fun setLookSensitivity(value: Float) {
        updateSettings { it.copy(lookSensitivity = value.coerceIn(0.4f, 2.2f)) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        updateSettings { it.copy(hapticsEnabled = enabled) }
    }

    fun setInvertY(invert: Boolean) {
        updateSettings { it.copy(invertY = invert) }
    }

    fun saveHudLayout(layout: Map<HudElementId, HudControlPlacement>) {
        updateSettings { it.copy(hudLayout = layout.toMap()) }
    }

    fun resetHudLayout() {
        updateSettings { it.copy(hudLayout = defaultHudLayout()) }
    }

    fun deploy() {
        val current = _settings.value
        _matchResult.value = null
        simulation.deployToSector(current.selectedSector, current)
        _screenState.value = GameScreenState.PLAYING
    }

    fun pauseGame() {
        if (_screenState.value == GameScreenState.PLAYING) {
            simulation.isPaused = true
            _screenState.value = GameScreenState.PAUSED
        }
    }

    fun resumeGame() {
        if (_screenState.value == GameScreenState.PAUSED) {
            simulation.isPaused = false
            _screenState.value = GameScreenState.PLAYING
        }
    }

    fun rotateLobbyCharacter(deltaX: Float) {
        simulation.rotateLobbyCharacter(deltaX)
    }

    fun returnToSectorSelect() {
        simulation.enterLobby()
        _lobbyFocus.value = LobbyZoneFocus.OPERATIVE
        _screenState.value = GameScreenState.DEPLOY
    }

    fun switchWeapon(weapon: WeaponType) {
        simulation.input.requestedWeapon = weapon
    }

    fun requestReload() {
        simulation.input.reloadRequested = true
    }

    fun toggleAim() {
        simulation.input.aiming = !simulation.input.aiming
    }

    fun toggleCrouch() {
        simulation.input.crouching = !simulation.input.crouching
    }

    fun throwGrenade() {
        simulation.input.grenadeRequested = true
    }

    private fun updateSettings(transform: (GameSettings) -> GameSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        simulation.settings = next
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }
}
