package com.pico.theelectricfactory.vibelab.game

/**
 * Rush mode: an endless shift that gets harder every [STAGE_SEC] played. It opens like shift 1 and
 * takes on each shift's dynamics and pace in turn — shift 4's (third row, VIPs) and shift 5's (two
 * boards) only if the player has unlocked them — then, with nothing left to add, keeps speeding up:
 * customers come [ARRIVAL_STEP_SEC] sooner and have [PATIENCE_STEP_SEC] less per filling each stage,
 * down to a floor. Its clock counts up and it ends only when the stars run out. It never passes,
 * unlocks nothing and keeps no rating: its records are the longest run, best takings and most orders
 * ([Progress.recordRush]).
 */
object Rush {
    /** Its [Shift.number]: no career shift has it. */
    const val NUMBER = 0

    /** Unlocked once shift 2 has been passed (shift 3 is open). */
    const val UNLOCKED_FROM = 3

    const val STAGE_SEC = 60f
    const val ARRIVAL_STEP_SEC = 0.6f
    const val MIN_ARRIVAL_MIN_SEC = 4f
    const val MIN_ARRIVAL_MAX_SEC = 6f
    const val PATIENCE_STEP_SEC = 0.25f
    const val MIN_PATIENCE_PER_FILLING = 3.5f

    /**
     * How long the next customer takes (min to max, s) at each shift's stage: Rush keeps a pace of
     * its own, quicker than the career shifts from shift 2 on.
     */
    private val ARRIVALS = listOf(12f to 15f, 11f to 14f, 10f to 13f, 9f to 12f, 8f to 11f)

    fun isUnlocked(unlocked: Int): Boolean = unlocked >= UNLOCKED_FROM

    fun stageAt(elapsed: Float): Int = (elapsed / STAGE_SEC).toInt()

    /** The shift at [stage] for a player who has unlocked up to shift [cap]. */
    fun shift(stage: Int, cap: Int): Shift {
        val top = cap.coerceIn(1, Shifts.count)
        val level = minOf(stage + 1, top)
        val base = Shifts.byNumber(level)
        // Stages past the last dynamic it can take only speed it up.
        val extra = (stage - (level - 1)).coerceAtLeast(0)
        val (arrivalMin, arrivalMax) = ARRIVALS.getOrElse(level - 1) { base.arrivalMinSec to base.arrivalMaxSec }
        return base.copy(
            number = NUMBER,
            durationSec = 0f,
            goal = 0,
            arrivalMinSec = (arrivalMin - ARRIVAL_STEP_SEC * extra).coerceAtLeast(MIN_ARRIVAL_MIN_SEC),
            arrivalMaxSec = (arrivalMax - ARRIVAL_STEP_SEC * extra).coerceAtLeast(MIN_ARRIVAL_MAX_SEC),
            patiencePerFilling = (base.patiencePerFilling - PATIENCE_STEP_SEC * extra).coerceAtLeast(MIN_PATIENCE_PER_FILLING),
            rushCap = top,
            rushStage = stage,
            pool = level,
        )
    }
}
