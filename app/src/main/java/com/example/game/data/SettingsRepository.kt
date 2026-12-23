package com.example.game.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.game.model.BotDifficulty
import com.example.game.model.GameMode
import com.example.game.model.GameSettings
import com.example.game.model.GraphicsQuality
import com.example.game.model.HudControlPlacement
import com.example.game.model.HudElementId
import com.example.game.model.OperativeSkin
import com.example.game.model.TimePreset
import com.example.game.model.WeatherMode
import com.example.game.model.WorldSector
import com.example.game.model.defaultHudLayout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.obaDataStore: DataStore<Preferences> by preferencesDataStore(name = "oba_v2_prefs")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SECTOR = stringPreferencesKey("sector")
        val GAME_MODE = stringPreferencesKey("game_mode")
        val SKIN = stringPreferencesKey("operative_skin")
        val DIFFICULTY = stringPreferencesKey("difficulty")
        val BOT_COUNT = intPreferencesKey("bot_count")
        val MATCH_DURATION_MIN = intPreferencesKey("match_duration_min")
        val TRAINING_MOVING = booleanPreferencesKey("training_moving")
        val QUALITY = stringPreferencesKey("quality")
        val TIME_PRESET = stringPreferencesKey("time_preset")
        val WEATHER = stringPreferencesKey("weather")
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val INVERT_Y = booleanPreferencesKey("invert_y")
        val HAPTICS = booleanPreferencesKey("haptics")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val SFX_VOLUME = floatPreferencesKey("sfx_volume")
        val BEST_SCORE = intPreferencesKey("best_score")
        val HUD_LAYOUT = stringPreferencesKey("hud_layout")
    }

    val settingsFlow: Flow<GameSettings> = context.obaDataStore.data.map { prefs ->
        mapPrefs(prefs)
    }

    suspend fun updateSettings(transform: (GameSettings) -> GameSettings) {
        context.obaDataStore.edit { prefs ->
            val current = mapPrefs(prefs)
            val updated = transform(current)
            prefs[Keys.SECTOR] = updated.selectedSector.name
            prefs[Keys.GAME_MODE] = updated.gameMode.name
            prefs[Keys.SKIN] = updated.operativeSkin.name
            prefs[Keys.DIFFICULTY] = updated.difficulty.name
            prefs[Keys.BOT_COUNT] = updated.botCount.coerceIn(4, 14)
            prefs[Keys.MATCH_DURATION_MIN] = updated.matchDurationMin.coerceIn(2, 20)
            prefs[Keys.TRAINING_MOVING] = updated.trainingMovingTargets
            prefs[Keys.QUALITY] = updated.quality.name
            prefs[Keys.TIME_PRESET] = updated.timePreset.name
            prefs[Keys.WEATHER] = updated.weatherMode.name
            prefs[Keys.SENSITIVITY] = updated.lookSensitivity
            prefs[Keys.INVERT_Y] = updated.invertY
            prefs[Keys.HAPTICS] = updated.hapticsEnabled
            prefs[Keys.SOUND_ENABLED] = updated.soundEnabled
            prefs[Keys.SFX_VOLUME] = updated.sfxVolume.coerceIn(0f, 1f)
            prefs[Keys.BEST_SCORE] = updated.bestScore
            prefs[Keys.HUD_LAYOUT] = encodeHudLayout(updated.hudLayout)
        }
    }

    suspend fun recordBestScore(score: Int) {
        context.obaDataStore.edit { prefs ->
            val prev = prefs[Keys.BEST_SCORE] ?: 0
            if (score > prev) {
                prefs[Keys.BEST_SCORE] = score
            }
        }
    }

    private fun mapPrefs(prefs: Preferences): GameSettings = GameSettings(
        selectedSector = enumOrDefault(prefs[Keys.SECTOR], WorldSector.METROPOLIS),
        gameMode = enumOrDefault(prefs[Keys.GAME_MODE], GameMode.TEAM_DEATHMATCH),
        operativeSkin = enumOrDefault(prefs[Keys.SKIN], OperativeSkin.SOLDIER),
        difficulty = enumOrDefault(prefs[Keys.DIFFICULTY], BotDifficulty.NORMAL),
        botCount = (prefs[Keys.BOT_COUNT] ?: 8).coerceIn(4, 14),
        matchDurationMin = (prefs[Keys.MATCH_DURATION_MIN] ?: 5).coerceIn(2, 20),
        trainingMovingTargets = prefs[Keys.TRAINING_MOVING] ?: true,
        quality = enumOrDefault(prefs[Keys.QUALITY], GraphicsQuality.BALANCED),
        timePreset = enumOrDefault(prefs[Keys.TIME_PRESET], TimePreset.DUSK),
        weatherMode = enumOrDefault(prefs[Keys.WEATHER], WeatherMode.CLEAR),
        lookSensitivity = (prefs[Keys.SENSITIVITY] ?: 1.0f).coerceIn(0.4f, 2.2f),
        invertY = prefs[Keys.INVERT_Y] ?: false,
        hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
        soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
        sfxVolume = (prefs[Keys.SFX_VOLUME] ?: 0.85f).coerceIn(0f, 1f),
        bestScore = prefs[Keys.BEST_SCORE] ?: 0,
        hudLayout = decodeHudLayout(prefs[Keys.HUD_LAYOUT])
    )

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }

    companion object {
        fun encodeHudLayout(layout: Map<HudElementId, HudControlPlacement>): String {
            return layout.entries.joinToString(";") { (id, p) ->
                "${id.name}:${p.normX},${p.normY},${p.scale}"
            }
        }

        fun decodeHudLayout(raw: String?): Map<HudElementId, HudControlPlacement> {
            val base = defaultHudLayout().toMutableMap()
            if (raw.isNullOrBlank()) return base
            for (entry in raw.split(";")) {
                val kv = entry.split(":")
                if (kv.size != 2) continue
                val id = runCatching { HudElementId.valueOf(kv[0]) }.getOrNull() ?: continue
                val parts = kv[1].split(",")
                if (parts.size != 3) continue
                val x = parts[0].toFloatOrNull()?.coerceIn(0.04f, 0.96f) ?: continue
                val y = parts[1].toFloatOrNull()?.coerceIn(0.05f, 0.95f) ?: continue
                val s = parts[2].toFloatOrNull()?.coerceIn(0.65f, 1.65f) ?: continue
                base[id] = HudControlPlacement(x, y, s)
            }
            return base
        }
    }
}
