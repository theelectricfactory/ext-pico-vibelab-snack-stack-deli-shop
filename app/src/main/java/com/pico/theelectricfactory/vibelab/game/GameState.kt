package com.pico.theelectricfactory.vibelab.game

/** Patience bar colour band. Green above 50%, yellow from 50% to 20%, red below 20%. */
enum class Mood {
    HAPPY,
    UNEASY,
    GRUMPY;

    companion object {
        fun of(fraction: Float): Mood =
            when {
                fraction > 0.5f -> HAPPY
                fraction >= 0.2f -> UNEASY
                else -> GRUMPY
            }
    }
}

/** How an order left the queue. It lingers on its card for [EXIT_LINGER_SEC] before it goes. */
sealed interface OrderExit {
    /** [fast]: the customer was still happy (patience green) — the tip jar celebrates. */
    data class Served(val amount: Int, val fast: Boolean = false) : OrderExit

    data object WalkedOut : OrderExit

    /** The bell was rung with the sandwich unfinished: the ticket is lost. */
    data object Lost : OrderExit
}

data class Order(
    val id: Int,
    val recipe: Recipe,
    val patienceTotal: Float,
    val patienceLeft: Float,
    val mistakes: Int = 0,
    val exit: OrderExit? = null,
    val exitAge: Float = 0f,
    /** [GameEvent.PatienceLow] has gone out for this order (its patience is red). */
    val lowWarned: Boolean = false,
    /** A VIP: less patience ([VIP_PATIENCE]), pays [VIP_PRICE_FACTOR] times the price, gold card. */
    val vip: Boolean = false,
    /** What is on its board, bottom to top (only while it is on a board: see [GameState.boardOrders]). */
    val built: List<Ingredient> = emptyList(),
) {
    /** The next step it needs (bread included), or null when its sandwich is complete. */
    val nextNeeded: Ingredient?
        get() = recipe.steps.getOrNull(built.size)

    /** Its sandwich is complete, top bread included: the bell serves it. */
    val complete: Boolean
        get() = built.size >= recipe.steps.size

    /** What serving it adds to the till. */
    val price: Int
        get() = if (vip) recipe.price * VIP_PRICE_FACTOR else recipe.price

    val patienceFraction: Float
        get() = (patienceLeft / patienceTotal).coerceIn(0f, 1f)

    val mood: Mood
        get() = Mood.of(patienceFraction)

    val isActive: Boolean
        get() = exit == null
}

enum class Phase {
    /** The shift card, with the shift picker. */
    SHIFT_CARD,
    PLAYING,
    PAUSED,
    RESULT,
}

/** Reaction tiers for a served order, best first. */
enum class ServeTier {
    DREAM,
    WOW,
    YUMMY,
    DELIVERED,
}

/** Why an ingredient bounced: the bread rules get their own message. */
enum class WrongReason {
    /** The board was empty: every sandwich starts with bread. */
    BREAD_FIRST,
    /** All the fillings were on: it needed its top slice of bread. */
    BREAD_ON_TOP,
    /** Anything else: not the ticket's next filling. */
    ORDER,
}

/** One-shot things that happened, for the UI now and for sound and 3D later. */
sealed interface GameEvent {
    data class OrderArrived(val orderId: Int, val vip: Boolean = false) : GameEvent

    /** [orderId]: the order whose board it landed on. */
    data class Added(val ingredient: Ingredient, val complete: Boolean, val orderId: Int) : GameEvent

    /** [orderId]: the order whose board it was offered to (it pays the penalty). */
    data class Wrong(val ingredient: Ingredient, val reason: WrongReason, val orderId: Int) : GameEvent

    /** [fast]: served while the customer was still happy (patience green) — the tip jar celebrates. */
    data class Served(val orderId: Int, val tier: ServeTier, val amount: Int, val fast: Boolean) :
        GameEvent

    /**
     * The bell rang with no sandwich finished: [orderId] (the 1st) is lost. [missingTopBread] when
     * only its top slice was missing.
     */
    data class NotQuite(val missingTopBread: Boolean, val orderId: Int) : GameEvent

    data class WalkedOut(val orderId: Int) : GameEvent

    /** Chill mode: the bell rang on [orderId]'s unfinished sandwich. Nothing is lost; finish it first. */
    data class NotReady(val orderId: Int) : GameEvent
    /** An order's patience turned red ([Mood.GRUMPY]): once per order, however it got there. */
    data class PatienceLow(val orderId: Int) : GameEvent

    data class ShiftEnded(val passed: Boolean) : GameEvent
    /** Rush mode has reached [stage]: it gets harder from here. */
    data class RushFaster(val stage: Int) : GameEvent
    /** A shuffle starts in [SHUFFLE_WARN_SEC]; [seed] is the one it will start with. */
    data class ShuffleWarned(val seed: Int) : GameEvent
    /** The trays swap places for [SHUFFLE_SEC]; [seed] picks who goes where. */
    data class ShuffleStarted(val seed: Int) : GameEvent
    data object ShuffleEnded : GameEvent
}

data class GameState(
    val phase: Phase = Phase.SHIFT_CARD,
    /** The shift on the card, or being played. */
    val shift: Shift = Shifts.byNumber(1),
    /** In arrival order: index 0 is the oldest. Includes cards still lingering after they left. */
    val orders: List<Order> = emptyList(),
    val stars: Float = MAX_STARS,
    /** Takings so far: every sandwich served adds its price. */
    val till: Int = 0,
    val served: Int = 0,
    val walkedOut: Int = 0,
    val timeLeft: Float = 0f,
    val nextOrderIn: Float = FIRST_ORDER_DELAY_SEC,
    val nextOrderId: Int = 1,
    val passed: Boolean = false,
    /** A tutorial tip is up: time stands still (no patience, clock, arrivals or shuffle) but the board works. */
    val tipHold: Boolean = false,
    /**
     * The tutorial is on: the shift clock, patience and shuffles stand still the whole time (customers
     * still walk in, when no tip holds time), so the shift starts in full once it is over.
     */
    val clockHold: Boolean = false,
    /** Seconds of the shift played so far (stands still with the clock). */
    val elapsed: Float = 0f,
    /** Seconds left of the current shuffle; 0 when the trays are in their places. */
    val shuffleLeft: Float = 0f,
    /** Seconds until the announced shuffle starts; 0 when none is coming. */
    val shuffleWarn: Float = 0f,
    /** Picks the current (or announced) shuffle's arrangement. */
    val shuffleSeed: Int = 0,
    /** When ([elapsed]) each shuffle of this shift started. */
    val shuffleStarts: List<Float> = emptyList(),
) {
    val shuffling: Boolean
        get() = shuffleLeft > 0f

    /** A shuffle has been announced and starts in [shuffleWarn]. */
    val shuffleComing: Boolean
        get() = shuffleWarn > 0f

    val activeOrders: List<Order>
        get() = orders.filter { it.isActive }

    /**
     * The till has reached the shift's goal: the shift can be ended early ([Action.EndShiftEarly]).
     * Never in Rush or Chill mode, which have no goal.
     */
    val goalMet: Boolean
        get() = !shift.endless && till >= shift.goal

    /**
     * The orders on the boards, right board first: the oldest [Shift.boards] still waiting. When the
     * right one leaves, the left one is the 1st, its sandwich slides over, and the next order takes
     * the left board.
     */
    val boardOrders: List<Order>
        get() = activeOrders.take(shift.boards)

    /** The order being made: always the oldest one still waiting. */
    val first: Order?
        get() = orders.firstOrNull { it.isActive }

    /** What is on the 1st order's board (the right one), bottom to top. */
    val stack: List<Ingredient>
        get() = first?.built ?: emptyList()

    /** The next step the 1st order needs (bread included), or null when its stack is complete. */
    val nextNeeded: Ingredient?
        get() = first?.nextNeeded

    /** The next step the order on [board] needs (0 = right, the 1st; 1 = left), or null. */
    fun nextNeeded(board: Int): Ingredient? = boardOrders.getOrNull(board)?.nextNeeded
}

const val MAX_STARS = 3f
const val FIRST_ORDER_DELAY_SEC = 1f
const val EXIT_LINGER_SEC = 1.2f
const val WRONG_PENALTY_SEC = 2f
const val WALKOUT_STAR_COST = 0.5f
const val EARLY_BELL_STAR_COST = 0.5f

/** How long the trays stay swapped. */
const val SHUFFLE_SEC = 10f
/** How long ahead a shuffle is announced (the trays shake). */
const val SHUFFLE_WARN_SEC = 1.2f
/** No shuffle before this many seconds into the shift. */
const val SHUFFLE_FROM_SEC = 30f
/** At most [SHUFFLE_MAX_PER_WINDOW] shuffles start within any [SHUFFLE_WINDOW_SEC]. */
const val SHUFFLE_WINDOW_SEC = 60f
const val SHUFFLE_MAX_PER_WINDOW = 2
/** Chance per second that a shuffle starts, once allowed (≈ one every 25 s on average). */
const val SHUFFLE_CHANCE_PER_SEC = 1f / 25f

/** In shifts with [Shift.vips]: chance that a new customer is a VIP (never two VIPs waiting at once). */
const val VIP_CHANCE = 0.2f
/** A VIP's patience, as a share of an ordinary customer's for the same recipe. */
const val VIP_PATIENCE = 0.6f
/** A VIP pays this many times the recipe's price. */
const val VIP_PRICE_FACTOR = 2

/** When the queue is empty, the next customer never takes longer than this. */
const val EMPTY_QUEUE_MAX_WAIT_SEC = 3f
