package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.pico.theelectricfactory.vibelab.game.GameState
import com.pico.theelectricfactory.vibelab.game.Progress
import com.pico.theelectricfactory.vibelab.game.Shift

/** Where the stamp sits right of the stars' centre, as in the kit: PAID just past them, SHORT over the last. */
private val PAID_SHIFT = 220.dp
private val SHORT_SHIFT = 200.dp

/**
 * The till receipt printed at the end of a shift. Passed: stars, takings against the goal,
 * sandwiches served, the best takings on this shift ([bestTill], with a "New best!" when this one
 * set it: [newBest]), and Next shift / Replay (Shifts / Replay after the last one). Failed: "Shift
 * over", why, takings against the goal, and Shift menu / Retry.
 */
@Composable
fun ResultPanel(
    state: GameState,
    next: Shift?,
    bestTill: Int?,
    newBest: Boolean,
    /** Rush mode: the records after this run, and which ones it beat. */
    progress: Progress,
    rushRecords: RushRecords,
    onNext: () -> Unit,
    onReplay: () -> Unit,
    onShiftCard: () -> Unit,
) {
    val shift = state.shift
    if (shift.isRush) {
        RushResult(state, progress, rushRecords, onReplay, onShiftCard)
        return
    }
    val t = LocalUiText.current
    val kicker = t.receiptKicker(shift)
    if (state.passed) {
        DeliPanel(
            width = PanelWidth.Result,
            header = PanelHeader.RedBand(kicker, t.shiftComplete),
            receipt = true,
        ) {
            CenterColumn {
                KitText(t.thanks, KitType.Script, Tone.RED)
                StampedStars(state.stars, t.paidStamp, good = true, stampShift = PAID_SHIFT)
            }
            Lines(state)
            DashedDivider()
            SpreadRow {
                KitText(t.totalTakings, KitType.Row, caps = true)
                KitText(money(state.till), KitType.Money, Tone.GREEN)
            }
            if (bestTill != null) {
                SpreadRow {
                    GapRow {
                        KitText(t.bestTill, KitType.Body, Tone.SOFT)
                        if (newBest) Badge(t.newBest, BadgeKind.GREEN)
                    }
                    KitText(money(bestTill), KitType.Row)
                }
            }
            if (next != null) {
                GapRow {
                    DeliButton(t.replay, onReplay, share(), kind = ButtonKind.OUTLINE)
                    DeliButton(t.nextShift, onNext, share())
                }
            } else {
                GapRow {
                    DeliButton(t.replay, onReplay, share(), kind = ButtonKind.OUTLINE)
                    DeliButton(t.shiftsButton, onShiftCard, share())
                }
            }
        }
    } else {
        DeliPanel(
            width = PanelWidth.Result,
            header = PanelHeader.DarkBand(kicker, t.shiftOver),
            receipt = true,
        ) {
            CenterColumn {
                KitText(t.soClose, KitType.Script, Tone.RED)
                StampedStars(state.stars, t.shortStamp, good = false, stampShift = SHORT_SHIFT)
            }
            if (state.stars <= 0f) BadNews(t.outOfStars, t.customersUnhappy)
            else BadNews(t.shortOfGoal, t.youTook(money(state.till), money(shift.goal)))
            Lines(state)
            DashedDivider()
            SpreadRow {
                KitText(t.totalTakings, KitType.Row, caps = true)
                KitText(money(state.till), KitType.Money, Tone.RED)
            }
            GapRow {
                DeliButton(t.shiftMenu, onShiftCard, share(), kind = ButtonKind.OUTLINE)
                DeliButton(t.retry, onReplay, share())
            }
        }
    }
}

@Composable
private fun Lines(state: GameState) {
    val t = LocalUiText.current
    Line(t.ordersServed, "${state.served}")
    Line(t.walkedOut, "${state.walkedOut}")
    Line(t.shiftGoal, money(state.shift.goal))
}

@Composable
private fun Line(label: String, value: String) {
    SpreadRow {
        KitText(label, KitType.Body, Tone.SOFT)
        KitText(value, KitType.Row)
    }
}

/**
 * The receipt at the end of a Rush run (it always ends out of stars): how long it lasted, orders
 * served and walked out, the takings, then the records, each with "New best!" when this run beat it.
 */
@Composable
private fun RushResult(state: GameState, progress: Progress, records: RushRecords, onReplay: () -> Unit, onShiftCard: () -> Unit) {
    val t = LocalUiText.current
    DeliPanel(
        width = PanelWidth.Result,
        header = PanelHeader.RedBand(t.receiptKicker(state.shift), t.rushOver),
        receipt = true,
    ) {
        CenterColumn {
            KitText(if (records.any) t.newRecord else t.whatARush, KitType.Script, Tone.RED)
            KitText(clockUp(state.elapsed), KitType.Display)
            KitText(t.onTheClock, KitType.Kicker, Tone.SOFT, caps = true)
        }
        Line(t.ordersServed, "${state.served}")
        Line(t.walkedOut, "${state.walkedOut}")
        DashedDivider()
        SpreadRow {
            KitText(t.totalTakings, KitType.Row, caps = true)
            KitText(money(state.till), KitType.Money, Tone.GREEN)
        }
        DashedDivider()
        KitText(t.yourRecords, KitType.Kicker, Tone.SOFT, caps = true)
        Record(t.longest, progress.rushLongestSec?.let(::clockUp) ?: "—", records.longest)
        Record(t.bestTill, progress.rushBestTill?.let(::money) ?: "—", records.till)
        Record(t.mostOrders, progress.rushMostServed?.toString() ?: "—", records.served)
        GapRow {
            DeliButton(t.shiftMenu, onShiftCard, share(), kind = ButtonKind.OUTLINE)
            DeliButton(t.retry, onReplay, share())
        }
    }
}

@Composable
private fun Record(label: String, value: String, new: Boolean) {
    val t = LocalUiText.current
    SpreadRow {
        GapRow {
            KitText(label, KitType.Body, Tone.SOFT)
            if (new) Badge(t.newBest, BadgeKind.GREEN)
        }
        KitText(value, KitType.Row)
    }
}
