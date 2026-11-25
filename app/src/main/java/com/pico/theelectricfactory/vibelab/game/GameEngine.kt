package com.pico.theelectricfactory.vibelab.game

import kotlin.random.Random

/** Everything the player can do. */
sealed interface Action {
    data class SelectShift(val number: Int) : Action

    /** Rush mode on the card; [unlocked] (the highest shift open) caps its dynamics. */
    data class SelectRush(val unlocked: Int) : Action

    /** Chill mode on the card, with everything up to shift [unlocked]. */
    data class SelectChill(val unlocked: Int) : Action

    data object StartShift : Action

    data object Pause : Action

    data object Resume : Action

    data object RestartShift : Action

    data object QuitToShiftCard : Action

    data class Tick(val dt: Float) : Action

    /** [board]: 0 = the right board (the 1st order), 1 = the left one (shifts with two boards). */
    data class AddIngredient(val ingredient: Ingredient, val board: Int = 0) : Action

    data object RingBell : Action

    /**
     * "End shift early" on the takings panel: once the goal is met ([GameState.goalMet]) the shift
     * can end there and then, passed, as if its clock had run out. Ignored before that.
     */
    data object EndShiftEarly : Action

    /** A tutorial tip goes up (time stands still) or away. */
    data class HoldForTip(val on: Boolean) : Action
    /** The tutorial starts or ends: the clock and patience stand still meanwhile ([GameState.clockHold]). */
    data class HoldClock(val on: Boolean) : Action
}

/** The new state, plus what happened on the way there. */
data class Step(val state: GameState, val events: List<GameEvent> = emptyList())

/**
 * The rules of the deli, as pure functions of [GameState]. No Android, no clock: time comes in
 * through [Action.Tick], randomness through [random], so every rule is unit-testable.
 */
class GameEngine(private val random: Random = Random.Default) {

    fun reduce(state: GameState, action: Action): Step =
        when (action) {
            is Action.SelectShift ->
                if (state.phase == Phase.SHIFT_CARD || state.phase == Phase.RESULT) {
                    Step(GameState(shift = Shifts.byNumber(action.number)))
                } else Step(state)
            is Action.SelectRush ->
                if ((state.phase == Phase.SHIFT_CARD || state.phase == Phase.RESULT) && Rush.isUnlocked(action.unlocked)) {
                    Step(GameState(shift = Rush.shift(0, action.unlocked)))
                } else Step(state)
            is Action.SelectChill ->
                if ((state.phase == Phase.SHIFT_CARD || state.phase == Phase.RESULT) && Chill.isUnlocked(action.unlocked)) {
                    Step(GameState(shift = Chill.shift(action.unlocked)))
                } else Step(state)
            Action.StartShift -> Step(freshShift(state))
            Action.Pause -> if (state.phase == Phase.PLAYING) Step(state.copy(phase = Phase.PAUSED)) else Step(state)
            Action.Resume -> if (state.phase == Phase.PAUSED) Step(state.copy(phase = Phase.PLAYING)) else Step(state)
            Action.RestartShift -> Step(freshShift(state))
            Action.QuitToShiftCard -> Step(GameState(shift = startOf(state.shift)))
            is Action.HoldForTip -> Step(state.copy(tipHold = action.on))
            is Action.HoldClock -> Step(state.copy(clockHold = action.on))
            is Action.Tick -> playing(state) { tick(it, action.dt) }
            is Action.AddIngredient -> playing(state) { add(it, action.ingredient, action.board) }
            Action.RingBell -> playing(state) { ringBell(it) }
            Action.EndShiftEarly ->
                playing(state) { s ->
                    if (!s.goalMet) return@playing Step(s)
                    val events = mutableListOf<GameEvent>()
                    Step(endShift(s, events), events)
                }
        }

    private inline fun playing(state: GameState, block: (GameState) -> Step): Step =
        if (state.phase == Phase.PLAYING) block(state) else Step(state)

    private fun freshShift(state: GameState): GameState {
        val shift = startOf(state.shift)
        return GameState(phase = Phase.PLAYING, shift = shift, timeLeft = shift.durationSec)
    }

    /** A shift as it starts: Rush mode back at its first stage, any other as it is. */
    private fun startOf(shift: Shift): Shift = if (shift.isRush) Rush.shift(0, shift.rushCap) else shift


    // -----------------------------------------------------------------------------------------
    // Time
    // -----------------------------------------------------------------------------------------

    private fun tick(state: GameState, dt: Float): Step {
        val events = mutableListOf<GameEvent>()
        if (state.tipHold) return Step(linger(state, dt))
        var s = state
        // The tutorial stops the clock and patience, not arrivals.
        val frozen = s.clockHold

        // Cards that already left linger briefly, then go; the others slide along.
        s = s.copy(
            orders =
                s.orders.mapNotNull { o ->
                    when {
                        // Chill mode: patience never runs down.
                        o.isActive -> if (frozen || s.shift.chill) o else o.copy(patienceLeft = o.patienceLeft - dt)
                        o.exitAge + dt >= EXIT_LINGER_SEC -> null
                        else -> o.copy(exitAge = o.exitAge + dt)
                    }
                }
        )

        // Customers whose patience ran out walk out.
        for (o in s.orders) {
            if (o.isActive && o.patienceLeft <= 0f) {
                // Its sandwich, if it had one on a board, goes with it.
                s = s.copy(
                    orders = s.orders.map { if (it.id == o.id) it.copy(patienceLeft = 0f, exit = OrderExit.WalkedOut, built = emptyList()) else it },
                    stars = s.stars - WALKOUT_STAR_COST,
                    walkedOut = s.walkedOut + 1,
                )
                events += GameEvent.WalkedOut(o.id)
            }
        }
        s = checkStars(s, events)
        if (s.phase != Phase.PLAYING) return Step(s, events)

        // Patience just turned red (by the clock or a mistake's penalty): one warning per order.
        val low = s.orders.filter { it.isActive && !it.lowWarned && it.mood == Mood.GRUMPY }
        if (low.isNotEmpty()) {
            val ids = low.map { it.id }.toSet()
            s = s.copy(orders = s.orders.map { if (it.id in ids) it.copy(lowWarned = true) else it })
            low.forEach { events += GameEvent.PatienceLow(it.id) }
        }

        // New customers only queue up while there is room; the wait only counts down then.
        if (s.activeOrders.size < s.shift.maxOrders) {
            val wait =
                if (s.activeOrders.isEmpty()) minOf(s.nextOrderIn, EMPTY_QUEUE_MAX_WAIT_SEC)
                else s.nextOrderIn
            s = s.copy(nextOrderIn = wait - dt)
            if (s.nextOrderIn <= 0f) {
                val step = spawn(s, events)
                s = step.state
            }
        }

        // The clock (Rush and Chill mode's count up: [GameState.elapsed]; they never run out).
        if (!frozen) s = s.copy(timeLeft = (s.timeLeft - dt).coerceAtLeast(0f), elapsed = s.elapsed + dt)
        if (s.shift.isRush) s = advanceRush(s, events)
        s = shuffleTick(s, dt, events)
        if (!s.shift.endless && s.timeLeft <= 0f) s = endShift(s, events)
        return Step(s, events)
    }

    /**
     * Rush mode takes its next stage once [Rush.STAGE_SEC] more have been played. A second board or
     * the third row only come in at a safe moment — nothing being built, no shuffle on — so no
     * sandwich moves under the player's hands; until then the stage waits.
     */
    private fun advanceRush(state: GameState, events: MutableList<GameEvent>): GameState {
        val stage = Rush.stageAt(state.elapsed)
        if (stage <= state.shift.rushStage) return state
        val next = Rush.shift(stage, state.shift.rushCap)
        val boardsWait = next.boards != state.shift.boards && state.boardOrders.any { it.built.isNotEmpty() }
        val trayWait = next.thirdRow != state.shift.thirdRow && (state.shuffling || state.shuffleComing)
        if (boardsWait || trayWait) return state
        events += GameEvent.RushFaster(stage)
        return state.copy(shift = next)
    }

    /** Only the cards that already left move on (they linger, then go): used while a tip holds time. */
    private fun linger(state: GameState, dt: Float): GameState =
        state.copy(
            orders =
                state.orders.mapNotNull { o ->
                    when {
                        o.isActive -> o
                        o.exitAge + dt >= EXIT_LINGER_SEC -> null
                        else -> o.copy(exitAge = o.exitAge + dt)
                    }
                }
        )

    /**
     * Shuffles: in shifts that have them, from [SHUFFLE_FROM_SEC] on, one is announced now and then
     * at random — never more than [SHUFFLE_MAX_PER_WINDOW] within [SHUFFLE_WINDOW_SEC] — starts
     * [SHUFFLE_WARN_SEC] later, and lasts [SHUFFLE_SEC].
     */
    private fun shuffleTick(state: GameState, dt: Float, events: MutableList<GameEvent>): GameState {
        if (state.clockHold) return state
        if (state.shuffleComing) {
            val left = state.shuffleWarn - dt
            if (left > 0f) return state.copy(shuffleWarn = left)
            return startShuffle(state.copy(shuffleWarn = 0f), events)
        }
        if (state.shuffling) {
            val left = state.shuffleLeft - dt
            if (left > 0f) return state.copy(shuffleLeft = left)
            events += GameEvent.ShuffleEnded
            return state.copy(shuffleLeft = 0f)
        }
        if (!state.shift.shuffles || state.elapsed < SHUFFLE_FROM_SEC) return state
        val recent = state.shuffleStarts.count { state.elapsed - it < SHUFFLE_WINDOW_SEC }
        if (recent >= SHUFFLE_MAX_PER_WINDOW) return state
        if (random.nextFloat() >= SHUFFLE_CHANCE_PER_SEC * dt) return state
        return warnShuffle(state, events)
    }

    /** A shuffle is coming: its arrangement is picked now, so the trays can show it ahead. */
    private fun warnShuffle(state: GameState, events: MutableList<GameEvent>): GameState {
        val seed = random.nextInt()
        events += GameEvent.ShuffleWarned(seed)
        return state.copy(shuffleWarn = SHUFFLE_WARN_SEC, shuffleSeed = seed)
    }

    private fun startShuffle(state: GameState, events: MutableList<GameEvent>): GameState {
        events += GameEvent.ShuffleStarted(state.shuffleSeed)
        return state.copy(shuffleLeft = SHUFFLE_SEC, shuffleStarts = state.shuffleStarts + state.elapsed)
    }

    private fun spawn(state: GameState, events: MutableList<GameEvent>): Step {
        val shift = state.shift
        val previous = state.orders.lastOrNull()?.recipe
        val pool = shift.recipePool.filter { it != previous }.ifEmpty { shift.recipePool }
        val recipe = pool.random(random)
        // The VIP roll only happens in shifts that have VIPs, so the other shifts draw as before.
        val vip =
            shift.vips && state.activeOrders.none { it.vip } && random.nextFloat() < VIP_CHANCE
        val patience = shift.patienceFor(recipe) * (if (vip) VIP_PATIENCE else 1f)
        val order = Order(id = state.nextOrderId, recipe = recipe, patienceTotal = patience, patienceLeft = patience, vip = vip)
        events += GameEvent.OrderArrived(order.id, vip)
        val s =
            state.copy(
                orders = state.orders + order,
                nextOrderId = state.nextOrderId + 1,
                nextOrderIn = shift.arrivalMinSec + random.nextFloat() * (shift.arrivalMaxSec - shift.arrivalMinSec),
            )
        return Step(s, events)
    }

    // -----------------------------------------------------------------------------------------
    // Building and serving
    // -----------------------------------------------------------------------------------------

    private fun add(state: GameState, ingredient: Ingredient, board: Int): Step {
        val order = state.boardOrders.getOrNull(board) ?: return Step(state)
        val needed = order.nextNeeded ?: return Step(state) // complete: ring the bell
        return if (ingredient == needed) {
            val built = order.built + ingredient
            Step(
                state.withOrder(order.id) { it.copy(built = built) },
                listOf(GameEvent.Added(ingredient, complete = built.size == order.recipe.steps.size, orderId = order.id)),
            )
        } else {
            // A wrong ingredient never lands; it costs the order a little patience.
            val reason =
                when {
                    order.built.isEmpty() -> WrongReason.BREAD_FIRST
                    order.built.size == order.recipe.steps.size - 1 -> WrongReason.BREAD_ON_TOP
                    else -> WrongReason.ORDER
                }
            // (Chill mode: no patience to lose.)
            val penalty = if (state.shift.chill) 0f else WRONG_PENALTY_SEC
            Step(
                state.withOrder(order.id) { it.copy(patienceLeft = it.patienceLeft - penalty, mistakes = it.mistakes + 1) },
                listOf(GameEvent.Wrong(ingredient, reason, order.id)),
            )
        }
    }

    /**
     * The bell serves every finished sandwich on the boards; the unfinished ones stay (a left one
     * becomes the 1st and slides right). With none finished, the sandwich being made is lost — the
     * 1st order's, or the left one's if only that board has something on it. With nothing on any
     * board, nothing happens.
     */
    private fun ringBell(state: GameState): Step {
        val events = mutableListOf<GameEvent>()
        val done = state.boardOrders.filter { it.complete }
        if (done.isEmpty()) {
            // Not making anything yet: the bell just rings.
            val started = state.boardOrders.firstOrNull { it.built.isNotEmpty() } ?: return Step(state)
            // Chill mode: nothing is lost, the sandwich just is not done yet.
            if (state.shift.chill) return Step(state, listOf(GameEvent.NotReady(started.id)))
            // Not quite: the ticket is lost and it costs half a star.
            events += GameEvent.NotQuite(missingTopBread = started.built.size == started.recipe.steps.size - 1, orderId = started.id)
            val s =
                state.withOrder(started.id) { it.copy(exit = OrderExit.Lost, built = emptyList()) }
                    .copy(stars = state.stars - EARLY_BELL_STAR_COST)
            return Step(checkStars(s, events), events)
        }

        var s = state
        for (order in done) {
            val mood = order.mood
            val amount = order.price
            val tier =
                when {
                    order.mistakes == 0 && mood == Mood.HAPPY -> ServeTier.DREAM
                    order.mistakes == 0 -> ServeTier.WOW
                    mood != Mood.GRUMPY -> ServeTier.YUMMY
                    else -> ServeTier.DELIVERED
                }
            val fast = mood == Mood.HAPPY
            events += GameEvent.Served(order.id, tier, amount, fast)
            s = s.withOrder(order.id) { it.copy(exit = OrderExit.Served(amount, fast), built = emptyList()) }
                .copy(till = s.till + amount, served = s.served + 1)
        }
        return Step(s, events)
    }

    private inline fun GameState.withOrder(id: Int, change: (Order) -> Order): GameState =
        copy(orders = orders.map { if (it.id == id) change(it) else it })

    // -----------------------------------------------------------------------------------------
    // Ending
    // -----------------------------------------------------------------------------------------

    private fun checkStars(state: GameState, events: MutableList<GameEvent>): GameState {
        val s = state.copy(stars = state.stars.coerceAtLeast(0f))
        return if (s.stars <= 0f && s.phase == Phase.PLAYING && !s.shift.chill) endShift(s, events) else s
    }

    private fun endShift(state: GameState, events: MutableList<GameEvent>): GameState {
        // Rush mode never passes: it only ends when the stars run out.
        val passed = !state.shift.isRush && state.stars > 0f && state.till >= state.shift.goal
        events += GameEvent.ShiftEnded(passed)
        return state.copy(phase = Phase.RESULT, passed = passed)
    }
}
