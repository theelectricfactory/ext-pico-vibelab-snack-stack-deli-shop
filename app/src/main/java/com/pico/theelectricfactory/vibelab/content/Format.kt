package com.pico.theelectricfactory.vibelab.content

import kotlin.math.ceil

/** 1250 → "£12.50". */
internal fun money(pence: Int): String = "£%d.%02d".format(pence / 100, pence % 100)

/** 1500 → "£15", 1250 → "£12.50": goals read better without ".00". */
internal fun shortMoney(pence: Int): String = if (pence % 100 == 0) "£${pence / 100}" else money(pence)

/** Seconds left → "1:24", rounding up so the clock shows 0:00 only at the very end. */
internal fun clock(seconds: Float): String {
    val s = ceil(seconds.coerceAtLeast(0f)).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/** Seconds played → "1:24", rounding down: a clock counting up (Rush mode). */
internal fun clockUp(seconds: Float): String {
    val s = seconds.coerceAtLeast(0f).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}
