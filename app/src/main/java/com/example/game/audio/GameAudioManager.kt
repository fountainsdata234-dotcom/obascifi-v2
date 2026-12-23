package com.example.game.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.R
import com.example.game.model.WeaponType
import kotlin.random.Random

/**
 * Plays real imported CC0 firearm, explosion, foley, and tactical UI audio assets via SoundPool.
 */
class GameAudioManager(context: Context) {

    @Volatile var enabled: Boolean = true
    @Volatile var masterVolume: Float = 0.85f

    private val loadedIds = HashSet<Int>()
    private var released = false

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(16)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
        .apply {
            setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    synchronized(loadedIds) { loadedIds.add(sampleId) }
                }
            }
        }

    private val idCarbine = soundPool.load(context, R.raw.sfx_carbine, 1)
    private val idScatter = soundPool.load(context, R.raw.sfx_scatter, 1)
    private val idRail = soundPool.load(context, R.raw.sfx_rail, 1)
    private val idBotShot = soundPool.load(context, R.raw.sfx_bot_shot, 1)
    private val idReload = soundPool.load(context, R.raw.sfx_reload, 1)
    private val idRailReload = soundPool.load(context, R.raw.sfx_rail_reload, 1)
    private val idClick = soundPool.load(context, R.raw.sfx_click, 1)
    private val idExplosion = soundPool.load(context, R.raw.sfx_explosion, 1)
    private val idFlashbang = soundPool.load(context, R.raw.sfx_flashbang, 1)
    private val idGrenadeThrow = soundPool.load(context, R.raw.sfx_grenade_throw, 1)
    private val idHitTick = soundPool.load(context, R.raw.sfx_hit_tick, 1)
    private val idHitMetal = soundPool.load(context, R.raw.sfx_hit_metal, 1)
    private val idFootstep = soundPool.load(context, R.raw.sfx_footstep, 1)
    private val idUiClick = soundPool.load(context, R.raw.sfx_ui_click, 1)
    private val idUiConfirm = soundPool.load(context, R.raw.sfx_ui_confirm, 1)
    private val idUiBack = soundPool.load(context, R.raw.sfx_ui_back, 1)
    private val idUiSwitch = soundPool.load(context, R.raw.sfx_ui_switch, 1)

    fun playWeaponShot(weapon: WeaponType) {
        val (id, baseVol, jitter) = when (weapon) {
            WeaponType.PULSE_CARBINE -> Triple(idCarbine, 0.88f, 0.05f)
            WeaponType.PLASMA_SCATTER -> Triple(idScatter, 0.96f, 0.04f)
            WeaponType.RAIL_LANCE -> Triple(idRail, 1.0f, 0.03f)
        }
        playRaw(id, baseVol, baseVol, rateJitter = jitter, priority = 2)
    }

    fun playBotShot(distanceMeters: Float) {
        val att = (1f - (distanceMeters / 85f)).coerceIn(0f, 1f)
        if (att <= 0.04f) return
        val vol = att * att * 0.62f
        playRaw(idBotShot, vol, vol, rateJitter = 0.07f, priority = 0)
    }

    fun playReload(weapon: WeaponType) {
        val id = if (weapon == WeaponType.RAIL_LANCE) idRailReload else idReload
        playRaw(id, 0.78f, 0.78f, rateJitter = 0.02f, priority = 1)
    }

    fun playEmptyClick() {
        playRaw(idClick, 0.65f, 0.65f, rateJitter = 0.02f, priority = 1)
    }

    fun playWeaponSwitch() {
        playRaw(idUiSwitch, 0.72f, 0.72f, rateJitter = 0.03f, priority = 1)
    }

    fun playGrenadeThrow(distanceMeters: Float = 0f) {
        val att = (1f - (distanceMeters / 55f)).coerceIn(0.15f, 1f)
        playRaw(idGrenadeThrow, 0.75f * att, 0.75f * att, rateJitter = 0.04f, priority = 1)
    }

    fun playExplosion(distanceMeters: Float, isHeavy: Boolean = false) {
        val att = (1f - (distanceMeters / 120f)).coerceIn(0.10f, 1f)
        val vol = (att * (if (isHeavy) 1.0f else 0.94f)).coerceIn(0f, 1f)
        val id = if (isHeavy) idFlashbang else idExplosion
        playRaw(id, vol, vol, rateJitter = 0.06f, priority = 3)
        if (isHeavy) {
            playRaw(idExplosion, (vol * 0.85f).coerceIn(0f, 1f), (vol * 0.85f).coerceIn(0f, 1f), rateJitter = 0.05f, priority = 3)
        }
    }

    fun playBulletImpact(distanceMeters: Float) {
        val att = (1f - (distanceMeters / 55f)).coerceIn(0f, 1f)
        if (att <= 0.06f) return
        val vol = att * att * 0.42f
        playRaw(idHitMetal, vol, vol, baseRate = 1.18f, rateJitter = 0.10f, priority = 0)
    }

    fun playHitConfirm(isArmorOrVehicle: Boolean) {
        val id = if (isArmorOrVehicle) idHitMetal else idHitTick
        val vol = if (isArmorOrVehicle) 0.72f else 0.58f
        playRaw(id, vol, vol, rateJitter = 0.05f, priority = 1)
    }

    fun playPlayerDamaged() {
        playRaw(idHitMetal, 0.55f, 0.55f, baseRate = 0.82f, rateJitter = 0.04f, priority = 1)
    }

    fun playFootstep(isSprint: Boolean) {
        val vol = if (isSprint) 0.40f else 0.28f
        playRaw(idFootstep, vol, vol, baseRate = if (isSprint) 1.08f else 0.94f, rateJitter = 0.06f, priority = 0)
    }

    fun playMechStep(distanceMeters: Float, isHeavyMech: Boolean) {
        val maxRange = if (isHeavyMech) 46f else 32f
        val att = (1f - (distanceMeters / maxRange)).coerceIn(0f, 1f)
        if (att <= 0.06f) return
        val vol = att * att * (if (isHeavyMech) 0.56f else 0.36f)
        playRaw(idFootstep, vol, vol, baseRate = if (isHeavyMech) 0.62f else 0.78f, rateJitter = 0.04f, priority = 0)
        if (isHeavyMech) {
            playRaw(idHitMetal, vol * 0.42f, vol * 0.42f, baseRate = 0.65f, rateJitter = 0.04f, priority = 0)
        }
    }

    fun playMechServo(distanceMeters: Float) {
        val att = (1f - (distanceMeters / 36f)).coerceIn(0f, 1f)
        if (att <= 0.08f) return
        val vol = att * att * 0.38f
        playRaw(idRailReload, vol, vol, baseRate = 0.72f, rateJitter = 0.05f, priority = 0)
    }

    fun playMechDestruction(distanceMeters: Float) {
        val att = (1f - (distanceMeters / 85f)).coerceIn(0.08f, 1f)
        val vol = att * 0.78f
        playRaw(idHitMetal, vol, vol, baseRate = 0.68f, rateJitter = 0.06f, priority = 1)
        playRaw(idExplosion, vol * 0.65f, vol * 0.65f, baseRate = 0.88f, rateJitter = 0.05f, priority = 1)
    }

    fun playUiClick() {
        playRaw(idUiClick, 0.65f, 0.65f, rateJitter = 0.02f, priority = 1)
    }

    fun playUiConfirm() {
        playRaw(idUiConfirm, 0.78f, 0.78f, rateJitter = 0f, priority = 1)
    }

    fun playUiBack() {
        playRaw(idUiBack, 0.65f, 0.65f, rateJitter = 0f, priority = 1)
    }

    private fun playRaw(
        soundId: Int,
        leftVol: Float,
        rightVol: Float,
        baseRate: Float = 1f,
        rateJitter: Float = 0.03f,
        priority: Int = 0
    ) {
        if (released || !enabled || masterVolume <= 0.01f) return
        val ready = synchronized(loadedIds) { loadedIds.contains(soundId) }
        if (!ready) return
        val l = (leftVol * masterVolume).coerceIn(0f, 1f)
        val r = (rightVol * masterVolume).coerceIn(0f, 1f)
        val rate = (baseRate + (Random.nextFloat() - 0.5f) * 2f * rateJitter).coerceIn(0.6f, 1.6f)
        soundPool.play(soundId, l, r, priority, 0, rate)
    }

    fun release() {
        released = true
        soundPool.release()
    }
}
