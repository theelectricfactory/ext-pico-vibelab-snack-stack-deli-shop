package com.pico.theelectricfactory.vibelab.game

/**
 * Chill mode: free play, no pressure. No patience (no one walks out, no stars are lost, its bars are
 * not shown), no clock running out (it counts up) and no end: the player leaves from the pause
 * panel. It serves every recipe of the shifts unlocked, mixed, with their dynamics — shuffles, the
 * third row, two boards — but no VIPs (a hurry makes no sense here). The bell on an unfinished
 * sandwich loses nothing ([GameEvent.NotReady]). No records are kept.
 */
object Chill {
    /** Its [Shift.number]: no career shift has it. */
    const val NUMBER = -1

    /** Unlocked once shift 1 has been passed (shift 2 is open). */
    const val UNLOCKED_FROM = 2

    fun isUnlocked(unlocked: Int): Boolean = unlocked >= UNLOCKED_FROM

    /** Chill mode for a player who has unlocked up to shift [cap]. */
    fun shift(cap: Int): Shift {
        val top = cap.coerceIn(1, Shifts.count)
        val base = Shifts.byNumber(top)
        return base.copy(
            number = NUMBER,
            durationSec = 0f,
            goal = 0,
            maxOrders = 3,
            arrivalMinSec = ARRIVAL_MIN_SEC,
            arrivalMaxSec = ARRIVAL_MAX_SEC,
            vips = false,
            rushCap = 0,
            rushStage = 0,
            pool = top,
            chill = true,
        )
    }

    /** Customers still come along, but there is no hurry: the queue holds three at most. */
    private const val ARRIVAL_MIN_SEC = 10f
    private const val ARRIVAL_MAX_SEC = 14f
}
