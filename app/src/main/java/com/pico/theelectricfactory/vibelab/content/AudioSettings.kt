package com.pico.theelectricfactory.vibelab.content

import android.content.Context

/**
 * The player's sound settings, from the shift menu's Settings: music on or off, and the levels of
 * the music and of the sound effects in [STEPS] steps of 5 % (shown as [BARS] bars, half a bar a
 * step). The top step is full volume; a fresh install starts at music 40 %, effects 75 %.
 */
internal data class AudioSettings(
    val musicOn: Boolean = true,
    val musicLevel: Int = DEFAULT_MUSIC_LEVEL,
    val sfxLevel: Int = DEFAULT_SFX_LEVEL,
) {
    /** What the music is multiplied by: 0 while it is off. */
    val musicVolume: Float
        get() = if (musicOn) musicLevel.toFloat() / STEPS else 0f

    /** What every sound effect (interface and counter) is multiplied by. */
    val sfxVolume: Float
        get() = sfxLevel.toFloat() / STEPS

    companion object {
        const val STEPS = 20

        /** How many bars the steps are drawn as (two steps a bar). */
        const val BARS = 10

        /** 40 %. */
        const val DEFAULT_MUSIC_LEVEL = 8

        /** 75 %. */
        const val DEFAULT_SFX_LEVEL = 15

        /** The music has its on/off switch, so its level never goes below one step. */
        const val MIN_MUSIC_LEVEL = 1

        private const val PREFS = "snack_stack_settings"
        private const val MUSIC_ON = "music_on"
        // Stored in percent (the old keys held 1..5 steps and are ignored).
        private const val MUSIC_LEVEL = "music_percent"
        private const val SFX_LEVEL = "sfx_percent"
        private const val PERCENT_PER_STEP = 100 / STEPS

        fun load(context: Context): AudioSettings {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return AudioSettings(
                musicOn = prefs.getBoolean(MUSIC_ON, true),
                musicLevel = (prefs.getInt(MUSIC_LEVEL, DEFAULT_MUSIC_LEVEL * PERCENT_PER_STEP) / PERCENT_PER_STEP)
                    .coerceIn(MIN_MUSIC_LEVEL, STEPS),
                sfxLevel = (prefs.getInt(SFX_LEVEL, DEFAULT_SFX_LEVEL * PERCENT_PER_STEP) / PERCENT_PER_STEP)
                    .coerceIn(0, STEPS),
            )
        }

        fun save(context: Context, settings: AudioSettings) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(MUSIC_ON, settings.musicOn)
                .putInt(MUSIC_LEVEL, settings.musicLevel * PERCENT_PER_STEP)
                .putInt(SFX_LEVEL, settings.sfxLevel * PERCENT_PER_STEP)
                .apply()
        }
    }
}
