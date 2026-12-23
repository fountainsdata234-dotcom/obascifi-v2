package com.example.game.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.game.audio.GameAudioManager
import com.example.game.audio.TactileFeedbackManager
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
    private val audioManager = GameAudioManager(application)
    private val tactileManager = TactileFeedbackManager(application)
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

    private val _lobbyPreviewWeapon = MutableStateFlow(WeaponType.PULSE_CARBINE)
    val lobbyPreviewWeapon: StateFlow<WeaponType> = _lobbyPreviewWeapon.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = repository.settingsFlow.first()
            applySettingsState(saved)
            if (_screenState.value == GameScreenState.DEPLOY) {
                simulation.syncLobbyPreviewPosition()
            }
        }
        viewModelScope.launch {
            repository.settingsFlow.collect { updated ->
                applySettingsState(updated)
            }
        }
        simulation.onMatchFinished = { summary ->
            viewModelScope.launch {
                repository.recordBestScore(summary.playerScore)
                _matchResult.value = summary
                _screenState.value = GameScreenState.RESULTS
                audioManager.playUiConfirm()
            }
        }
        simulation.onPlayerFired = { weapon ->
            audioManager.playWeaponShot(weapon)
            tactileManager.vibrateWeaponShot(weapon)
        }
        simulation.onBotFired = { dist -> audioManager.playBotShot(dist) }
        simulation.onReloadStarted = { weapon -> audioManager.playReload(weapon) }
        simulation.onEmptyClick = { audioManager.playEmptyClick() }
        simulation.onWeaponSwitched = { audioManager.playWeaponSwitch() }
        simulation.onGrenadeThrown = { dist -> audioManager.playGrenadeThrow(dist) }
        simulation.onExplosion = { dist, heavy ->
            audioManager.playExplosion(dist, heavy)
            tactileManager.vibrateExplosion(dist, heavy)
        }
        simulation.onEnemyHit = { isArmor ->
            audioManager.playHitConfirm(isArmor)
            tactileManager.vibrateHitConfirm(isArmor)
        }
        simulation.onPlayerDamaged = {
            audioManager.playPlayerDamaged()
            tactileManager.vibratePlayerDamaged()
        }
        simulation.onFootstep = { isSprint ->
            audioManager.playFootstep(isSprint)
            tactileManager.vibrateFootstep(isSprint)
        }
        simulation.onPlayerLanded = {
            audioManager.playFootstep(isSprint = true)
            tactileManager.vibrateLanding()
        }
        simulation.onMechStep = { dist, heavy -> audioManager.playMechStep(dist, heavy) }
        simulation.onMechServo = { dist -> audioManager.playMechServo(dist) }
        simulation.onMechDestroyed = { dist -> audioManager.playMechDestruction(dist) }
        simulation.onSurfaceImpact = { dist -> audioManager.playBulletImpact(dist) }
        simulation.onDeployDoorOpen = {
            audioManager.playMechServo(0f)
        }
        simulation.onDeployEyePeakClosed = {
            viewModelScope.launch {
                val current = _settings.value
                _matchResult.value = null
                simulation.deployToSector(current.selectedSector, current)
                _screenState.value = GameScreenState.PLAYING
                audioManager.playUiConfirm()
            }
        }
    }

    private fun applySettingsState(next: GameSettings) {
        _settings.value = next
        simulation.settings = next
        audioManager.enabled = next.soundEnabled
        audioManager.masterVolume = next.sfxVolume
        tactileManager.enabled = next.hapticsEnabled
    }

    fun playUiClick() = audioManager.playUiClick()
    fun playUiConfirm() = audioManager.playUiConfirm()
    fun playUiBack() = audioManager.playUiBack()

    fun onHudSnapshot(snapshot: HudState) {
        _hudState.value = snapshot
    }

    fun selectLobbyFocus(focus: LobbyZoneFocus) {
        audioManager.playUiClick()
        _lobbyFocus.value = focus
        simulation.setLobbyFocusZone(focus)
    }

    fun selectSector(sector: WorldSector) {
        audioManager.playUiClick()
        updateSettings { it.copy(selectedSector = sector) }
        if (_screenState.value == GameScreenState.DEPLOY) {
            simulation.syncLobbyPreviewPosition()
        }
    }

    fun selectGameMode(mode: GameMode) {
        audioManager.playUiClick()
        updateSettings { it.copy(gameMode = mode) }
    }

    fun selectBotCount(count: Int) {
        audioManager.playUiClick()
        updateSettings { it.copy(botCount = count.coerceIn(4, 14)) }
    }

    fun selectMatchDurationMin(minutes: Int) {
        audioManager.playUiClick()
        updateSettings { it.copy(matchDurationMin = minutes.coerceIn(2, 20)) }
    }

    fun setTrainingMovingTargets(moving: Boolean) {
        audioManager.playUiClick()
        updateSettings { updated ->
            val next = updated.copy(trainingMovingTargets = moving)
            for (b in simulation.bots) {
                b.stationaryTarget = (simulation.matchManager.mode == GameMode.TRAINING && !moving)
            }
            next
        }
    }

    fun selectOperativeSkin(skin: OperativeSkin) {
        audioManager.playWeaponSwitch()
        updateSettings { it.copy(operativeSkin = skin) }
    }

    fun selectLobbyPreviewWeapon(weapon: WeaponType) {
        audioManager.playWeaponSwitch()
        _lobbyPreviewWeapon.value = weapon
        simulation.previewLobbyWeapon(weapon)
    }

    fun selectDifficulty(difficulty: BotDifficulty) {
        audioManager.playUiClick()
        updateSettings { it.copy(difficulty = difficulty) }
    }

    fun selectQuality(quality: GraphicsQuality) {
        audioManager.playUiClick()
        updateSettings { it.copy(quality = quality) }
    }

    fun selectTimePreset(preset: TimePreset) {
        audioManager.playUiClick()
        updateSettings { it.copy(timePreset = preset) }
    }

    fun selectWeather(weather: WeatherMode) {
        audioManager.playUiClick()
        updateSettings { it.copy(weatherMode = weather) }
    }

    fun setLookSensitivity(value: Float) {
        updateSettings { it.copy(lookSensitivity = value.coerceIn(0.4f, 2.2f)) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        audioManager.playUiClick()
        updateSettings { it.copy(hapticsEnabled = enabled) }
    }

    fun setSoundEnabled(enabled: Boolean) {
        updateSettings { it.copy(soundEnabled = enabled) }
        if (enabled) audioManager.playUiConfirm()
    }

    fun setSfxVolume(volume: Float) {
        updateSettings { it.copy(sfxVolume = volume.coerceIn(0f, 1f)) }
    }

    fun setInvertY(invert: Boolean) {
        audioManager.playUiClick()
        updateSettings { it.copy(invertY = invert) }
    }

    fun saveHudLayout(layout: Map<HudElementId, HudControlPlacement>) {
        audioManager.playUiConfirm()
        updateSettings { it.copy(hudLayout = layout.toMap()) }
    }

    fun resetHudLayout() {
        audioManager.playUiBack()
        updateSettings { it.copy(hudLayout = defaultHudLayout()) }
    }

    fun deploy() {
        audioManager.playUiConfirm()
        simulation.startDeployTransition()
    }

    fun pauseGame() {
        if (_screenState.value == GameScreenState.PLAYING) {
            audioManager.playUiBack()
            simulation.isPaused = true
            _screenState.value = GameScreenState.PAUSED
        }
    }

    fun resumeGame() {
        if (_screenState.value == GameScreenState.PAUSED) {
            audioManager.playUiConfirm()
            simulation.isPaused = false
            _screenState.value = GameScreenState.PLAYING
        }
    }

    fun rotateLobbyCharacter(deltaX: Float) {
        simulation.rotateLobbyCharacter(deltaX)
    }

    fun returnToSectorSelect() {
        audioManager.playUiBack()
        simulation.enterLobby()
        _lobbyFocus.value = LobbyZoneFocus.OPERATIVE
        _lobbyPreviewWeapon.value = simulation.currentWeapon
        _screenState.value = GameScreenState.DEPLOY
    }

    fun switchWeapon(weapon: WeaponType) {
        simulation.input.requestedWeapon = weapon
    }

    fun requestReload() {
        simulation.input.reloadRequested = true
    }

    fun toggleAim() {
        audioManager.playUiClick()
        simulation.input.aiming = !simulation.input.aiming
    }

    fun toggleCrouch() {
        audioManager.playUiClick()
        simulation.input.crouching = !simulation.input.crouching
    }

    fun throwGrenade() {
        simulation.input.grenadeRequested = true
    }

    private fun updateSettings(transform: (GameSettings) -> GameSettings) {
        val next = transform(_settings.value)
        applySettingsState(next)
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }

    override fun onCleared() {
        audioManager.release()
        super.onCleared()
    }
}
