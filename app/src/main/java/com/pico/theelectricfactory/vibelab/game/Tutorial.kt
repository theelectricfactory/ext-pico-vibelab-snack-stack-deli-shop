package com.pico.theelectricfactory.vibelab.game

/**
 * The tutorial: a guided first sandwich at the start of the first shift played while it is pending
 * (shift 1 for a new player; any shift after [Tutorial.reset]), then a tip the first time each new dynamic
 * shows up. While a tip is up, time stands still ([GameState.tipHold]); a [Tip.gotIt] tip waits for
 * its button, the others wait for the player to do what they say. Time also stands still for the
 * whole guided sandwich ([Tutorial.guiding]), even between its tips.
 *
 * Pure rules, like [GameEngine]: [Tutorial.next] picks what to show, [Tutorial.isDone] says when it
 * is done. Where a tip stands and what it points at is the content side's business.
 */
enum class Tip(
    val gotIt: Boolean,
    val guided: Boolean = false,
) {
    // Their title, text and button label are the UI's (UiText).
    // The guided first sandwich (shift 1), in this order.
    WELCOME(gotIt = true, guided = true),
    ORDERS(gotIt = true, guided = true),
    BREAD_FIRST(gotIt = false, guided = true),
    FILLINGS(gotIt = false, guided = true),
    BREAD_ON_TOP(gotIt = false, guided = true),
    BELL(gotIt = false, guided = true),
    // The last step: the clock starts once it is closed.
    PATIENCE(gotIt = true, guided = true),

    // The first time each dynamic shows up, in any shift.
    SAUCE(gotIt = false),
    RUN(gotIt = true),
    MIDDLE_BREAD(gotIt = true),
    THIRD_ROW(gotIt = true),
    SHUFFLE(gotIt = true),
    BREAD_RULE(gotIt = true),
    DOUBLE_BOARD(gotIt = true),
    VIP(gotIt = true),
    /** The goal is met: the shift can be ended early from the takings panel, or played on. */
    GOAL(gotIt = true),

    // The first time something goes wrong with an order.
    NOT_QUITE(gotIt = true),
    WALKED_OUT(gotIt = true),
}

object Tutorial {
    /**
     * The tip to show now, or null. [events] are the ones just dispatched (for mistakes); [seen]
     * the tips already shown, ever.
     */
    fun next(state: GameState, events: List<GameEvent>, seen: Set<Tip>): Tip? {
        if (state.phase != Phase.PLAYING) return null
        fun wants(tip: Tip) = tip !in seen
        // An order that just went wrong comes first: it explains what the player just saw.
        mistake(events, seen)?.let { return it }
        val sauce = state.nextNeeded?.isSauce == true && wants(Tip.SAUCE)
        // Guided first sandwich, step by step, while the tutorial is pending (whatever the shift).
        run {
            val step = Tip.entries.filter { it.guided }.firstOrNull(::wants)
            if (step != null) {
                // The welcome comes before anyone: time stands still, so the first customer only
                // walks in once it is closed.
                if (step == Tip.WELCOME) return Tip.WELCOME
                val first = state.first ?: return null // wait for the first customer
                val ready =
                    when (step) {
                        Tip.ORDERS, Tip.BREAD_FIRST -> true
                        Tip.FILLINGS -> state.stack.isNotEmpty()
                        Tip.BREAD_ON_TOP -> state.nextNeeded == Ingredient.BREAD && state.stack.size == first.recipe.steps.size - 1
                        Tip.BELL -> state.nextNeeded == null && state.stack.isNotEmpty()
                        Tip.PATIENCE -> state.served > 0
                        else -> false
                    }
                // Until the guided sandwich is done, nothing else interrupts it — but its sauce.
                return when {
                    ready -> step
                    sauce && Tip.FILLINGS in seen -> Tip.SAUCE
                    else -> null
                }
            }
        }
        if (state.goalMet && wants(Tip.GOAL)) return Tip.GOAL
        if (events.any { it is GameEvent.ShuffleStarted } || state.shuffling) if (wants(Tip.SHUFFLE)) return Tip.SHUFFLE
        val breadMistake =
            events.any {
                (it is GameEvent.Wrong && it.reason != WrongReason.ORDER) || (it is GameEvent.NotQuite && it.missingTopBread)
            }
        if (breadMistake && wants(Tip.BREAD_RULE)) return Tip.BREAD_RULE
        if (state.shift.thirdRow && wants(Tip.THIRD_ROW)) return Tip.THIRD_ROW
        if (state.shift.boards > 1 && wants(Tip.DOUBLE_BOARD)) return Tip.DOUBLE_BOARD
        val first = state.first ?: return null
        if (first.vip && wants(Tip.VIP)) return Tip.VIP
        val recipe = first.recipe
        return when {
            recipe.hasRunOfTwo && wants(Tip.RUN) -> Tip.RUN
            recipe.hasMiddleBread && wants(Tip.MIDDLE_BREAD) -> Tip.MIDDLE_BREAD
            sauce -> Tip.SAUCE
            else -> null
        }
    }

    /** The tip for an order that just went wrong ([events]), the first time it happens. */
    fun mistake(events: List<GameEvent>, seen: Set<Tip>): Tip? =
        when {
            events.any { it is GameEvent.NotQuite } && Tip.NOT_QUITE !in seen -> Tip.NOT_QUITE
            events.any { it is GameEvent.WalkedOut } && Tip.WALKED_OUT !in seen -> Tip.WALKED_OUT
            else -> null
        }

    /**
     * The tutorial is under way: time stands still from its first tip until the last one ("Ready?")
     * is closed, also between tips (while the player stacks the fillings, say) — except while there
     * is no order to make, so the next customer can walk in.
     */
    fun guiding(state: GameState, seen: Set<Tip>): Boolean =
        (state.phase == Phase.PLAYING || state.phase == Phase.PAUSED) &&
            state.first != null &&
            Tip.WELCOME in seen &&
            Tip.PATIENCE !in seen

    /**
     * The tips that make up the tutorial: the guided sandwich and its sauce. The tutorial counts as
     * done only once its last tip ("Ready?", "Go!") is closed; until then [restartIfUnfinished]
     * forgets them, so a shift started again goes through it from the top. Tips for later dynamics
     * and mistakes are not part of it: once shown, they stay shown.
     */
    val tutorialTips: Set<Tip> = Tip.entries.filter { it.guided }.toSet() + Tip.SAUCE

    /**
     * "Reset tutorial" in Settings: every tip forgotten — the guided sandwich plays again at the
     * start of the next shift, whichever one, and each first-time tip (a dynamic, a bread mistake,
     * an order gone wrong) shows again the next time it is due.
     */
    fun reset(): Set<Tip> = emptySet()

    /** Whether the tutorial has still to be played through ("Go!" not pressed yet). */
    fun isPending(seen: Set<Tip>): Boolean = Tip.PATIENCE !in seen

    /** [seen], with the tutorial's tips forgotten if it was left before "Go!". */
    fun restartIfUnfinished(seen: Set<Tip>): Set<Tip> = if (Tip.PATIENCE in seen) seen else seen - tutorialTips

    /**
     * The tutorial is on: in whatever shift is being played, until its last tip ("Ready?") is closed. The shift clock and
     * patience stand still all along ([GameState.clockHold]), so the shift starts in full after it.
     */
    fun inTutorial(state: GameState, seen: Set<Tip>): Boolean =
        (state.phase == Phase.PLAYING || state.phase == Phase.PAUSED) && Tip.PATIENCE !in seen

    /** Whether a tip that waits for an action ([Tip.gotIt] false) has seen it done. */
    fun isDone(tip: Tip, state: GameState, events: List<GameEvent>): Boolean {
        if (tip.gotIt) return false
        return when (tip) {
            Tip.BREAD_FIRST -> state.stack.isNotEmpty()
            // The first filling is on: the rest follow without a tip (time still stands still).
            Tip.FILLINGS -> state.stack.size >= 2
            Tip.BREAD_ON_TOP -> state.nextNeeded == null
            Tip.BELL -> events.any { it is GameEvent.Served || it is GameEvent.NotQuite } || state.served > 0
            Tip.SAUCE -> events.any { it is GameEvent.Added && it.ingredient.isSauce } || state.nextNeeded?.isSauce != true
            else -> true
        }
    }

    /**
     * The order an action tip was about is gone (bell rung early, walked out): the tip goes without
     * counting as seen, and shows again when it is due.
     */
    fun isInterrupted(tip: Tip, events: List<GameEvent>): Boolean =
        !tip.gotIt && tip != Tip.BELL && events.any { it is GameEvent.NotQuite || it is GameEvent.WalkedOut }
}
