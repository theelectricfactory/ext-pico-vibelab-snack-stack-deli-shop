package com.pico.theelectricfactory.vibelab.content

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.pico.theelectricfactory.vibelab.game.GameState

/** The clock turns red in the last seconds of a shift. */
private const val URGENT_BELOW_SEC = 10f

/**
 * The till, right of the board, as in the kit's takings panel: takings against the goal, stars left
 * and the shift clock. In Rush mode there is no goal: the bar runs toward the best takings so far
 * ([rushBest]), and the clock counts up. In Chill mode: the takings, orders served and the clock
 * counting up — no goal, no stars.
 *
 * [onEndShift]: once the goal is met, "End shift early" pulses at the bottom (null: no button).
 */
@Composable
fun CashPanel(state: GameState, rushBest: Int? = null, onEndShift: (() -> Unit)? = null) {
    val rush = state.shift.isRush
    val t = LocalUiText.current
    if (state.shift.chill) {
        DeliPanel(width = PanelWidth.Cash) {
            GapRow(gap = Kit.Gap) {
                Coin(72.dp)
                Column {
                    KitText(t.takings, KitType.Kicker, Tone.SOFT, caps = true)
                    KitText(money(state.till), KitType.Money)
                }
            }
            SpreadRow {
                KitText(t.servedCount(state.served), KitType.Row)
                ClockPill(clockUp(state.elapsed), urgent = false)
            }
        }
        return
    }
    DeliPanel(width = PanelWidth.Cash) {
        GapRow(gap = Kit.Gap) {
            Coin(72.dp)
            Column {
                KitText(t.takings, KitType.Kicker, Tone.SOFT, caps = true)
                KitText(money(state.till), KitType.Money)
            }
        }
        if (rush) {
            val best = rushBest?.takeIf { it > 0 }
            val beaten = best == null || state.till > best
            GoalBar(if (best == null) 0f else state.till.toFloat() / best)
            SpreadRow {
                KitText(best?.let { t.bestAmount(shortMoney(it)) } ?: t.noRecordYet, KitType.Row)
                KitText(
                    when {
                        best == null -> t.setOne
                        beaten -> t.newBest
                        else -> t.toBeat(money(best - state.till))
                    },
                    KitType.Semi,
                    if (beaten && best != null) Tone.GREEN else Tone.SOFT,
                )
            }
        } else {
            val goal = state.shift.goal
            val toGo = (goal - state.till).coerceAtLeast(0)
            GoalBar(state.till.toFloat() / goal)
            SpreadRow {
                KitText(t.goalAmount(shortMoney(goal)), KitType.Row)
                KitText(if (toGo == 0) t.goalReached else t.toGo(money(toGo)), KitType.Semi, if (toGo == 0) Tone.GREEN else Tone.SOFT)
            }
        }
        SpreadRow {
            StarRating(state.stars, starSize = StarSize.Cash)
            if (rush) ClockPill(clockUp(state.elapsed), urgent = false)
            else ClockPill(clock(state.timeLeft), urgent = state.timeLeft <= URGENT_BELOW_SEC)
        }
        if (!rush && onEndShift != null) PulsingButton(t.endShiftEarly, onEndShift)
    }
}
