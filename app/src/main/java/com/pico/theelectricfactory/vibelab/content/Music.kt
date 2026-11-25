package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.theelectricfactory.vibelab.R

/**
 * The background music, in plain stereo (it does not follow the head, so Android's [MediaPlayer] is
 * enough — PICO's audio guide recommends it for app-wide music).
 *
 * Two tracks: the [MENU] music (Diner Shuffle) while the table is set up and on the shift menu; the
 * [SHIFT] music (Bossa Lunch) during a shift, paused or not, and on its result. The change crossfades.
 *
 * The tracks are `res/raw/music_*.ogg`. Ogg Vorbis because
 * [MediaPlayer] loops it with no gap; each file is exactly one loop long.
 */
internal class MusicPlayer(private val context: Context) {
    data class Track(val title: String, @RawRes val res: Int)

    private var foreground = false

    /** The shift music is playing (or about to): sounds that exist in both keys follow it. */
    var inShift = false
        private set

    /** One loaded track; [level] is its fade (0..1), on top of [VOLUME]. */
    private class Voice(val track: Track, val player: MediaPlayer) {
        var prepared = false
        var level = 0f
    }

    /** The player's music level from Settings (0..1, 0 while the music is off), on top of [VOLUME]. */
    var level = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            current?.takeIf { it.prepared }?.let { it.player.setVolume(gain(it), gain(it)) }
            leaving.forEach { it.player.setVolume(gain(it), gain(it)) }
        }

    private fun gain(v: Voice) = VOLUME * level * v.level

    private var current: Voice? = null
    private val leaving = mutableListOf<Voice>()
    private val main = Handler(Looper.getMainLooper())

    // --- what plays --------------------------------------------------------------------------

    /** The shift music during a shift, the menu music otherwise. */
    fun follow(inShift: Boolean) {
        this.inShift = inShift
        play(if (inShift) SHIFT else MENU)
    }

    // --- the Stage's lifecycle ---------------------------------------------------------------

    fun resume() {
        foreground = true
        current?.takeIf { it.prepared && !it.player.isPlaying }?.player?.start()
        kickFade()
    }

    fun pause() {
        foreground = false
        leaving.forEach { it.player.release() }
        leaving.clear()
        current?.takeIf { it.prepared && it.player.isPlaying }?.player?.pause()
    }

    fun release() {
        main.removeCallbacks(fade)
        leaving.forEach { it.player.release() }
        leaving.clear()
        current?.player?.release()
        current = null
    }

    // --- playback ----------------------------------------------------------------------------

    private fun play(track: Track) {
        val old = current
        if (old?.track == track) return
        if (old != null) {
            // Never heard yet: drop it; otherwise it fades out while the new one fades in.
            if (old.prepared && old.level > 0f && foreground) leaving += old else old.player.release()
        }
        current = open(track)
        kickFade()
    }

    private fun open(track: Track): Voice? {
        val p = MediaPlayer()
        return try {
            p.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            context.resources.openRawResourceFd(track.res).use { p.setDataSource(it) }
            p.isLooping = true
            p.setVolume(0f, 0f)
            val voice = Voice(track, p)
            // Prepared off the main thread; starts only if it is still the one wanted.
            p.setOnPreparedListener {
                if (current !== voice) return@setOnPreparedListener
                voice.prepared = true
                if (foreground) it.start()
                kickFade()
            }
            p.prepareAsync()
            voice
        } catch (e: Exception) {
            Log.w(TAG, "Could not play ${track.title}", e)
            p.release()
            null
        }
    }

    private fun kickFade() {
        main.removeCallbacks(fade)
        main.post(fade)
    }

    /** Steps the fades; reposts itself until nothing is fading. */
    private val fade = object : Runnable {
        override fun run() {
            if (!foreground) return
            var busy = false
            current?.takeIf { it.prepared && it.level < 1f }?.let { v ->
                v.level = (v.level + FADE_STEP_MS / FADE_IN_MS).coerceAtMost(1f)
                v.player.setVolume(gain(v), gain(v))
                busy = busy || v.level < 1f
            }
            val it = leaving.iterator()
            while (it.hasNext()) {
                val v = it.next()
                v.level -= FADE_STEP_MS / FADE_OUT_MS
                if (v.level <= 0f) {
                    v.player.release()
                    it.remove()
                } else {
                    v.player.setVolume(gain(v), gain(v))
                    busy = true
                }
            }
            if (busy) main.postDelayed(this, FADE_STEP_MS.toLong())
        }
    }

    companion object {
        private const val TAG = "Music"

        /**
         * The music's ceiling against the sound effects: 30 % under them, whatever the player's
         * level ([AudioSettings], 40 % by default), which scales it from here.
         */
        const val VOLUME = 0.7f

        private const val FADE_IN_MS = 500f
        private const val FADE_OUT_MS = 350f
        private const val FADE_STEP_MS = 30f

        /** Table setup, shift menu and result. */
        val MENU = Track("Diner Shuffle", R.raw.music_diner_shuffle)

        /** During a shift. */
        val SHIFT = Track("Bossa Lunch", R.raw.music_bossa_lunch)
    }
}

/**
 * A [MusicPlayer] that plays while the Stage is in the foreground and is released with it. The
 * caller picks the track with [MusicPlayer.follow] (`DeliStage`: the menu music on the shift menu,
 * the shift music from the shift's start through its result). The result's jingle plays over the
 * shift music, which never stops for it.
 */
@Composable
internal fun rememberMusicPlayer(): MusicPlayer {
    val context = LocalContext.current.applicationContext
    val music = remember { MusicPlayer(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> music.resume()
                Lifecycle.Event.ON_PAUSE -> music.pause()
                else -> Unit
            }
        }
        // Adding the observer replays the events up to the current state, so an already
        // resumed Stage is marked as in the foreground straight away.
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            music.release()
        }
    }
    return music
}
