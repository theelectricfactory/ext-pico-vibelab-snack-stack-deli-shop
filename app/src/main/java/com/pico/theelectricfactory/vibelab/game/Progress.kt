package com.pico.theelectricfactory.vibelab.game

/**
 * The career so far: best rating per shift, best takings per shift, how far the player has
 * unlocked, and the tips already shown.
 */
data class Progress(
    val bestStars: Map<Int, Float> = emptyMap(),
    /** The most ever in the till at a shift's end (pence), passed or not. */
    val bestTill: Map<Int, Int> = emptyMap(),
    /** Rush mode's records: the longest run (s), the best takings (pence), the most orders served. */
    val rushLongestSec: Float? = null,
    val rushBestTill: Int? = null,
    val rushMostServed: Int? = null,
    val unlocked: Int = 1,
    val tipsSeen: Set<Tip> = emptySet(),
) {
    fun withTipSeen(tip: Tip): Progress = copy(tipsSeen = tipsSeen + tip)

    /** An unfinished tutorial starts over from its first tip (see [Tutorial.restartIfUnfinished]). */
    fun withTutorialRestartedIfUnfinished(): Progress = copy(tipsSeen = Tutorial.restartIfUnfinished(tipsSeen))

    /**
     * The tutorial plays again at the start of the next shift and every first-time tip shows again
     * (see [Tutorial.reset]); stars, takings, unlocks and records are kept.
     */
    fun withTutorialReset(): Progress = copy(tipsSeen = Tutorial.reset())

    val tutorialPending: Boolean
        get() = Tutorial.isPending(tipsSeen)

    fun best(shift: Int): Float? = bestStars[shift]

    fun bestTill(shift: Int): Int? = bestTill[shift]

    fun isUnlocked(shift: Int): Boolean = shift <= unlocked

    val rushUnlocked: Boolean
        get() = Rush.isUnlocked(unlocked)

    val chillUnlocked: Boolean
        get() = Chill.isUnlocked(unlocked)

    /** Records a Rush run: each record kept if beaten. Nothing is unlocked, no rating kept. */
    fun recordRush(seconds: Float, till: Int, served: Int): Progress =
        copy(
            rushLongestSec = maxOf(rushLongestSec ?: 0f, seconds),
            rushBestTill = maxOf(rushBestTill ?: 0, till),
            rushMostServed = maxOf(rushMostServed ?: 0, served),
        )

    /**
     * Records a finished shift: keeps the best takings (passed or not), and on a pass the best
     * rating, unlocking the next shift.
     */
    fun record(shift: Int, stars: Float, passed: Boolean, till: Int = 0): Progress {
        val withTill = if (till > (bestTill[shift] ?: 0)) copy(bestTill = bestTill + (shift to till)) else this
        if (!passed) return withTill
        val best = maxOf(bestStars[shift] ?: 0f, stars)
        return withTill.copy(
            bestStars = bestStars + (shift to best),
            unlocked = maxOf(unlocked, minOf(shift + 1, Shifts.count)),
        )
    }
}

/** Where [Progress] lives between sessions. Kept as an interface so the rules stay Android-free. */
interface ProgressStore {
    fun load(): Progress

    fun save(progress: Progress)
}
