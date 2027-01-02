// Virtualizer is deprecated on Android 16 in favour of the system Spatializer, but it is still the only surround
// effect an app can put on its own audio session on Android 8 to 15, so it stays, guarded like the other effects.
@file:Suppress("DEPRECATION")

package com.mrfilefixit.feature.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One equalizer band as the sliders show it. Levels are in millibels. */
data class EqBand(val index: Short, val centerHz: Int, val level: Short)

/**
 * The phone's own audio effects on the player's audio session: a multi-band equalizer with its presets, bass boost
 * and virtualizer. Every call is guarded, because effects are optional hardware features: some phones have none,
 * some lack bass boost or virtualizer, and an effect can be taken by another app. When one is missing, [available]
 * or the matching flag is false and the dialog says so instead of crashing.
 *
 * Settings are kept here and put back when the player gets a new audio session.
 */
class AudioEffects {
    private var equalizer: Equalizer? = null
    private var bass: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    var enabled by mutableStateOf(false)
        private set
    var bands by mutableStateOf<List<EqBand>>(emptyList())
        private set
    var presets by mutableStateOf<List<String>>(emptyList())
        private set
    var preset by mutableStateOf<Int?>(null)
        private set
    var levelRange by mutableStateOf(DEFAULT_MIN_LEVEL to DEFAULT_MAX_LEVEL)
        private set
    var bassStrength by mutableStateOf(0)
        private set
    var virtualizerStrength by mutableStateOf(0)
        private set
    var hasBassBoost by mutableStateOf(false)
        private set
    var hasVirtualizer by mutableStateOf(false)
        private set

    /** False when the phone offers no equalizer for this session. */
    val available: Boolean get() = equalizer != null

    fun attach(audioSessionId: Int) {
        release()
        if (audioSessionId <= 0) return
        equalizer = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
        bass = runCatching { BassBoost(0, audioSessionId).takeIf { it.strengthSupported } }.getOrNull()
        virtualizer = runCatching { Virtualizer(0, audioSessionId).takeIf { it.strengthSupported } }.getOrNull()
        hasBassBoost = bass != null
        hasVirtualizer = virtualizer != null
        val eq = equalizer ?: return
        runCatching {
            val range = eq.bandLevelRange
            levelRange = range[0] to range[1]
            presets = (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }
            // Put back the user's levels (or preset) from before the new session.
            val saved = bands
            preset?.let { eq.usePreset(it.toShort()) }
            if (preset == null) saved.forEach { eq.setBandLevel(it.index, it.level) }
            readBands()
            bass?.setStrength(bassStrength.toShort())
            virtualizer?.setStrength(virtualizerStrength.toShort())
            applyEnabled()
        }
    }

    fun turnOn(on: Boolean) {
        enabled = on
        applyEnabled()
    }

    fun usePreset(index: Int) {
        val eq = equalizer ?: return
        runCatching {
            eq.usePreset(index.toShort())
            preset = index
            readBands()
        }
        if (!enabled) turnOn(true)
    }

    fun setBandLevel(index: Short, level: Short) {
        val eq = equalizer ?: return
        runCatching {
            eq.setBandLevel(index, level)
            preset = null
            readBands()
        }
        if (!enabled) turnOn(true)
    }

    /** Strength 0..1000, as Android's BassBoost and Virtualizer use. */
    fun setBass(strength: Int) {
        bassStrength = strength.coerceIn(0, MAX_STRENGTH)
        runCatching { bass?.setStrength(bassStrength.toShort()) }
        if (!enabled) turnOn(true)
    }

    fun setVirtualizer(strength: Int) {
        virtualizerStrength = strength.coerceIn(0, MAX_STRENGTH)
        runCatching { virtualizer?.setStrength(virtualizerStrength.toShort()) }
        if (!enabled) turnOn(true)
    }

    fun reset() {
        val eq = equalizer
        runCatching { eq?.let { e -> for (band in 0 until e.numberOfBands) e.setBandLevel(band.toShort(), 0) } }
        preset = null
        setBass(0)
        setVirtualizer(0)
        runCatching { readBands() }
    }

    private fun readBands() {
        val eq = equalizer ?: return
        bands = (0 until eq.numberOfBands).map { i ->
            val band = i.toShort()
            EqBand(band, eq.getCenterFreq(band) / MILLIHERTZ, eq.getBandLevel(band))
        }
    }

    private fun applyEnabled() {
        runCatching { equalizer?.enabled = enabled }
        runCatching { bass?.enabled = enabled }
        runCatching { virtualizer?.enabled = enabled }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bass?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bass = null
        virtualizer = null
    }

    companion object {
        const val MAX_STRENGTH = 1000
        private const val MILLIHERTZ = 1000
        private const val DEFAULT_MIN_LEVEL: Short = -1500
        private const val DEFAULT_MAX_LEVEL: Short = 1500
    }
}
