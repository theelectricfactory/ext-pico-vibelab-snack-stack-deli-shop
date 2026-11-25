package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.pico.theelectricfactory.vibelab.game.Action
import com.pico.theelectricfactory.vibelab.game.GameEngine
import com.pico.theelectricfactory.vibelab.game.GameEvent
import com.pico.theelectricfactory.vibelab.game.GameState
import com.pico.theelectricfactory.vibelab.game.Phase
import com.pico.theelectricfactory.vibelab.game.Progress
import com.pico.theelectricfactory.vibelab.game.ProgressStore
import com.pico.theelectricfactory.vibelab.game.Shifts
import com.pico.theelectricfactory.vibelab.game.Tip
import com.pico.theelectricfactory.vibelab.game.Tutorial
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Holds the game as Compose state and feeds actions through [GameEngine].
 *
 * This is 2D UI state — panels read it, buttons write it. The 3D counter ([CounterScene]) reacts to
 * [events] and [state] from its own ECS side rather than being driven by recomposition.
 */
class GameController(private val engine: GameEngine, private val store: ProgressStore) {
    var progress by mutableStateOf(store.load())
        private set

    /** The shift just ended beat the best takings saved for it (the result panel says so). */
    var newBestTill by mutableStateOf(false)
        private set

    /** The Rush run just ended: which of its records it beat. */
    var rushRecords by mutableStateOf(RushRecords())
        private set

    var state by
        mutableStateOf(GameState(shift = Shifts.byNumber(progress.unlocked)))
        private set

    private val _events = MutableSharedFlow<GameEvent>(extraBufferCapacity = 64)

    /** One-shot events, for stickers now and sound / 3D later. */
    val events: SharedFlow<GameEvent> = _events

    /** The tutorial tip on show, if any: time stands still while it is up. */
    var tip by mutableStateOf<Tip?>(null)
        private set

    /** A mistake tip ([Tutorial.mistake]) that came up while another tip was on show: it is next. */
    private var queued: Tip? = null

    /** The guided first sandwich is under way: time stands still, and its next step is pointed at. */
    val guiding: Boolean
        get() = Tutorial.guiding(state, progress.tipsSeen)

    /** Applies [action] and returns what happened, so a caller (the 3D counter) can react at once. */
    fun dispatch(action: Action): List<GameEvent> {
        if (action is Action.SelectShift && !progress.isUnlocked(action.number)) return emptyList()
        if (action == Action.StartShift || action == Action.RestartShift) {
            // A fresh shift: no tip carries over, and a tutorial left before "Go!" starts over.
            tip = null
            queued = null
            val restarted = progress.withTutorialRestartedIfUnfinished()
            if (restarted != progress) {
                progress = restarted
                store.save(progress)
            }
        }
        // "End shift early" is what the goal tip is about: pressing it counts as having read it.
        if (action == Action.EndShiftEarly && tip == Tip.GOAL && state.goalMet) finishTip(Tip.GOAL)
        val step = engine.reduce(state, action)
        state = step.state
        for (event in step.events) {
            if (event is GameEvent.ShiftEnded) {
                if (state.shift.isRush) {
                    rushRecords =
                        RushRecords(
                            longest = state.elapsed > (progress.rushLongestSec ?: 0f),
                            till = state.till > (progress.rushBestTill ?: 0),
                            served = state.served > (progress.rushMostServed ?: 0),
                        )
                    progress = progress.recordRush(state.elapsed, state.till, state.served)
                } else {
                    newBestTill = state.till > (progress.bestTill(state.shift.number) ?: 0)
                    progress = progress.record(state.shift.number, state.stars, event.passed, state.till)
                }
                store.save(progress)
            }
            _events.tryEmit(event)
        }
        if (action !is Action.HoldForTip && action !is Action.HoldClock) updateTip(step.events)
        return step.events
    }

    /** "Got it" on the tip on show. */
    fun dismissTip() {
        val current = tip ?: return
        finishTip(current)
        updateTip(emptyList())
    }

    /** Closes a tip that is done, puts up the next one if it is due, and holds time while needed. */
    private fun updateTip(events: List<GameEvent>) {
        // The shift ended or was left: the tip goes, and shows again next time.
        if (state.phase != Phase.PLAYING && state.phase != Phase.PAUSED) {
            tip = null
            queued = null
            hold(false)
            holdClock(false)
            return
        }
        val current = tip
        if (current != null) {
            when {
                Tutorial.isDone(current, state, events) -> finishTip(current)
                Tutorial.isInterrupted(current, events) -> tip = null
                else -> {
                    // A mistake while a tip is up gets its own tip right after.
                    Tutorial.mistake(events, progress.tipsSeen)?.let { if (it != current) queued = it }
                    hold(true)
                    return
                }
            }
        }
        val waiting = queued?.takeIf { it !in progress.tipsSeen }
        queued = null
        tip = waiting ?: Tutorial.next(state, events, progress.tipsSeen)
        hold(tip != null || guiding)
        holdClock(Tutorial.inTutorial(state, progress.tipsSeen))
    }

    private fun hold(on: Boolean) {
        if (state.tipHold != on) dispatch(Action.HoldForTip(on))
    }

    private fun holdClock(on: Boolean) {
        if (state.clockHold != on) dispatch(Action.HoldClock(on))
    }

    /** "Reset tutorial" (Settings): the guided sandwich plays at the start of the next shift. */
    fun resetTutorial() {
        progress = progress.withTutorialReset()
        store.save(progress)
    }

    private fun finishTip(current: Tip) {
        progress = progress.withTipSeen(current)
        store.save(progress)
        tip = null
    }
}

/** Ticks the clock while a shift is being played; pausing simply stops the ticks. */
@Composable
fun rememberGameController(): GameController {
    val context = LocalContext.current.applicationContext
    val controller = remember { GameController(GameEngine(), PrefsProgressStore(context)) }
    val playing = controller.state.phase == Phase.PLAYING
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = System.nanoTime()
        while (true) {
            delay(TICK_MS)
            val now = System.nanoTime()
            // Clamp so a stall (or the app going to the background) never skips a whole order.
            val dt = ((now - last) / 1e9f).coerceAtMost(0.25f)
            last = now
            controller.dispatch(Action.Tick(dt))
        }
    }
    return controller
}

/** 20 Hz is plenty for bars and a clock, and keeps recomposition cheap. */
private const val TICK_MS = 50L

/** [Progress] in SharedPreferences: per shift its best rating and best takings, plus the unlock level and tips seen. */
private class PrefsProgressStore(context: Context) : ProgressStore {
    private val prefs = context.getSharedPreferences("snack_stack_progress", Context.MODE_PRIVATE)

    override fun load(): Progress {
        val best =
            Shifts.all
                .mapNotNull { s -> if (prefs.contains(key(s.number))) s.number to prefs.getFloat(key(s.number), 0f) else null }
                .toMap()
        val till =
            Shifts.all
                .mapNotNull { s -> if (prefs.contains(tillKey(s.number))) s.number to prefs.getInt(tillKey(s.number), 0) else null }
                .toMap()
        val tips = prefs.getStringSet(TIPS_SEEN, emptySet()).orEmpty().mapNotNull { name -> Tip.entries.firstOrNull { it.name == name } }
        return Progress(
            bestStars = best,
            bestTill = till,
            rushLongestSec = if (prefs.contains(RUSH_LONGEST)) prefs.getFloat(RUSH_LONGEST, 0f) else null,
            rushBestTill = if (prefs.contains(RUSH_TILL)) prefs.getInt(RUSH_TILL, 0) else null,
            rushMostServed = if (prefs.contains(RUSH_SERVED)) prefs.getInt(RUSH_SERVED, 0) else null,
            unlocked = prefs.getInt(UNLOCKED, 1).coerceIn(1, Shifts.count), tipsSeen = tips.toSet())
    }

    override fun save(progress: Progress) {
        prefs.edit().apply {
            clear()
            progress.bestStars.forEach { (shift, stars) -> putFloat(key(shift), stars) }
            progress.bestTill.forEach { (shift, till) -> putInt(tillKey(shift), till) }
            progress.rushLongestSec?.let { putFloat(RUSH_LONGEST, it) }
            progress.rushBestTill?.let { putInt(RUSH_TILL, it) }
            progress.rushMostServed?.let { putInt(RUSH_SERVED, it) }
            putInt(UNLOCKED, progress.unlocked)
            putStringSet(TIPS_SEEN, progress.tipsSeen.map { it.name }.toSet())
        }.apply()
    }

    private fun key(shift: Int) = "best_$shift"

    private fun tillKey(shift: Int) = "best_till_$shift"

    private companion object {
        const val UNLOCKED = "unlocked"
        const val TIPS_SEEN = "tips_seen"
        const val RUSH_LONGEST = "rush_longest_sec"
        const val RUSH_TILL = "rush_best_till"
        const val RUSH_SERVED = "rush_most_served"
    }
}

/** Which of Rush mode's records the run just ended beat. */
data class RushRecords(val longest: Boolean = false, val till: Boolean = false, val served: Boolean = false) {
    val any: Boolean
        get() = longest || till || served
}
