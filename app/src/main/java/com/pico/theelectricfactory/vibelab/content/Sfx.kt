package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import android.util.Log
import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import com.pico.theelectricfactory.vibelab.R
import java.util.concurrent.Executors
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * Every sound effect (`res/raw/sfx_*.ogg`). A sound with a pitch is
 * in the key of the music playing when it happens, on that music's instruments: F major and the
 * bossa's instruments during a shift, C major and the diner's on the menus.
 *
 * [spatial] cues come from things on the counter ([SpatialSfx], mono); the rest are interface and
 * musical cues, head-locked like the music ([UiSfx], stereo). Several files are variants: picked
 * at random, by an index ([LAND]) or by the music playing ([CLICK]: menu, shift).
 */
internal enum class Cue(val spatial: Boolean, @RawRes vararg val res: Int) {
    // The counter
    /** By the layer's index: up the F major pentatonic as the sandwich grows (the top bread too). */
    LAND(
        true, R.raw.sfx_land_0, R.raw.sfx_land_1, R.raw.sfx_land_2, R.raw.sfx_land_3, R.raw.sfx_land_4,
        R.raw.sfx_land_5, R.raw.sfx_land_6, R.raw.sfx_land_7, R.raw.sfx_land_8, R.raw.sfx_land_9,
    ),
    SEND_BACK(true, R.raw.sfx_send_back),
    WRONG(true, R.raw.sfx_wrong),
    SQUEEZE(true, R.raw.sfx_squeeze_1, R.raw.sfx_squeeze_2),
    BELL(true, R.raw.sfx_bell),
    TOSS(true, R.raw.sfx_toss),
    REGISTER(true, R.raw.sfx_register),
    TIP_JAR(true, R.raw.sfx_tip_jar),
    POOF(true, R.raw.sfx_poof),
    IMPLODE(true, R.raw.sfx_implode),
    RATTLE(true, R.raw.sfx_rattle),
    SWAP_OUT(true, R.raw.sfx_swap_out),
    SWAP_BACK(true, R.raw.sfx_swap_back),
    POPPER(true, R.raw.sfx_popper),
    /** The left sandwich sliding over to the right board (two boards): a wooden scrape. */
    SLIDE(true, R.raw.sfx_slide),

    // The interface
    /** [0] on the menus (C, the diner's), [1] during a shift (F, the bossa's). */
    CLICK(false, R.raw.sfx_click_menu, R.raw.sfx_click_shift),
    DOOR(false, R.raw.sfx_door),
    /** A VIP walks in, instead of [DOOR]: a flute fanfare, no chimes. */
    VIP(false, R.raw.sfx_vip),
    PATIENCE(false, R.raw.sfx_patience),
    TICK(false, R.raw.sfx_tick),
    SERVE_DELIVERED(false, R.raw.sfx_serve_delivered),
    SERVE_YUMMY(false, R.raw.sfx_serve_yummy),
    SERVE_WOW(false, R.raw.sfx_serve_wow),
    SERVE_DREAM(false, R.raw.sfx_serve_dream),
    /**
     * A customer's grumble (gibberish voice, one at random): the bell rung on an unfinished
     * sandwich, and a walk-out (over its puff).
     */
    COMPLAIN(
        false, R.raw.sfx_complain_1, R.raw.sfx_complain_2, R.raw.sfx_complain_3, R.raw.sfx_complain_4,
        R.raw.sfx_complain_5, R.raw.sfx_complain_6, R.raw.sfx_complain_7, R.raw.sfx_complain_8,
    ),
    TIP(false, R.raw.sfx_tip),
    GO(false, R.raw.sfx_go),
    /** The till reaches the shift's goal: a marimba run and a "ta-da", the flute on top. */
    GOAL(false, R.raw.sfx_goal),
    CARD_SWISH(false, R.raw.sfx_card_swish),
    TABLE_FOUND(false, R.raw.sfx_table_found),
    TABLE_SET(false, R.raw.sfx_table_set),
    RESULT_PASS(false, R.raw.sfx_result_pass),
    RESULT_FAIL(false, R.raw.sfx_result_fail);

    /** The file for [variant] (clamped), or a random one. */
    @RawRes
    fun pick(variant: Int?): Int = if (variant != null) res[variant.coerceIn(0, res.lastIndex)] else res[Random.nextInt(res.size)]
}

/**
 * Interface and musical cues through a [SoundPool] (PICO's audio guide: the lowest latency for
 * short non-spatial effects). [CLICK] follows the music playing ([MusicPlayer.inShift]).
 */
internal class UiSfx(context: Context, private val music: MusicPlayer) {
    private val pool =
        SoundPool.Builder()
            .setMaxStreams(MAX_STREAMS)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()

    /** Raw resource → SoundPool id (loaded in the background; a cue not loaded yet stays silent). */
    private val ids: Map<Int, Int> =
        Cue.entries.filter { !it.spatial }.flatMap { it.res.toList() }.associateWith { pool.load(context, it, 1) }

    /** The player's effects level from Settings (0..1), on top of [VOLUME]. */
    var volume = 1f

    fun play(cue: Cue, variant: Int? = null) {
        if (volume <= 0f) return
        val v = if (cue == Cue.CLICK) (if (music.inShift) 1 else 0) else variant
        val id = ids[cue.pick(v)] ?: return
        pool.play(id, VOLUME * volume, VOLUME * volume, 1, 0, 1f)

    }

    fun pause() = pool.autoPause()

    fun resume() = pool.autoResume()

    fun release() = pool.release()

    private companion object {
        const val MAX_STREAMS = 8

        /** Full: the level is the player's ([AudioSettings], 75 % by default). */
        const val VOLUME = 1f
    }
}

/**
 * Counter cues from where they happen, through PICO's object audio (mono, positioned, attenuated
 * with distance): one emitter entity per sound file, its [AudioPlayerController] prepared once,
 * while the scene loads — there are [Cue] files enough for 26 of the app's 40 object-audio
 * controllers. A play moves that sound's emitter to the spot and starts it.
 *
 * Nothing slow runs on the main thread during play: `prepareAudio` (it must run on the main
 * thread) runs only at load, one sound per frame, and the controller's `stop`, `setVolume` and
 * `play` — which block until the SDK's own schedule thread takes them (`runBlocking`) — go through
 * [player], a thread of our own (in order, so a stop never overtakes the play before it).
 *
 * Positions are in [root]'s space (the scene's, like everything [CounterScene] moves).
 */
internal class SpatialSfx(private val root: Entity, private val context: Context, scope: CoroutineScope) {
    /** Raw resource → its emitter and controller, once prepared. */
    private val voices = HashMap<Int, Voice>()
    private val resources = mutableListOf<AudioResource>()
    private val player = Executors.newSingleThreadExecutor { r -> Thread(r, "SpatialSfx") }
    @Volatile private var released = false

    private class Voice(val emitter: Entity, val controller: AudioPlayerController)

    init {
        // One by one, giving the frame back between them: a sound not in yet stays silent.
        scope.launch {
            for (res in Cue.entries.filter { it.spatial }.flatMap { it.res.toList() }.distinct()) {
                if (released) return@launch
                val uri = Uri.parse("android.resource://${context.packageName}/$res")
                val resource = runCatching { AudioResource.load("sfx_$res", uri, context) }
                    .onFailure { Log.w(TAG, "Could not load sound $res", it) }
                    .getOrNull() ?: continue
                resources += resource
                yield()
                val emitter = Entity().apply {
                    components.set(TransformComponent())
                    components.set(ObjectAudioComponent(volume = VOLUME, distanceAttenuationMode = ATTENUATION, reverbVolume = REVERB))
                    root.addChild(this)
                }
                val controller = emitter.prepareAudio(resource)
                if (controller.valid) voices[res] = Voice(emitter, controller)
                else {
                    Log.w(TAG, "No controller for sound $res")
                    emitter.destroy()
                }
                yield()
            }
        }
    }

    /** The player's effects level from Settings (0..1): every counter sound is played at it. */
    @Volatile var volume = 1f

    fun play(cue: Cue, at: Vector3, variant: Int? = null) {
        if (released || volume <= 0f) return
        val voice = voices[cue.pick(variant)] ?: return
        voice.emitter.components[TransformComponent::class.java]?.setPosition(at)
        val level = volume.coerceIn(0f, 1f)
        player.execute {
            if (released) return@execute
            runCatching {
                voice.controller.stop()
                voice.controller.setVolume(level)
                voice.controller.play()
            }.onFailure { Log.w(TAG, "Could not play $cue", it) }
        }
    }

    fun release() {
        released = true
        val all = voices.values.toList()
        voices.clear()
        // Closed on the player thread, after any play still queued there.
        player.execute { all.forEach { runCatching { it.controller.close() } } }
        player.shutdown()
        all.forEach { it.emitter.destroy() }
        resources.forEach { it.close() }
        resources.clear()
    }

    private companion object {
        const val TAG = "Sfx"

        /** Full: the level is the player's ([AudioSettings], 75 % by default), set per play. */
        const val VOLUME = 1f

        /** The room the spatial engine adds (only with the passthrough on, per the SDK). */
        const val REVERB = 0.4f

        /** Closer is louder. FIXED keeps every distance at one level, if this turns out uneven. */
        val ATTENUATION = DistanceAttenuationMode.INVERSE_SQUARED
    }
}

/** A [UiSfx] that pauses with the Stage and is released with it. */
@Composable
internal fun rememberUiSfx(music: MusicPlayer): UiSfx {
    val context = LocalContext.current.applicationContext
    val sfx = remember { UiSfx(context, music) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> sfx.resume()
                Lifecycle.Event.ON_PAUSE -> sfx.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            sfx.release()
        }
    }
    return sfx
}
