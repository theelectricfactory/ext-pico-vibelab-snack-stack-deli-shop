package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.game.Ingredient
import com.pico.theelectricfactory.vibelab.game.Order

/**
 * The 1st order's ticket, hanging left of the board: the recipe's fillings bottom to top, ticking
 * as each one lands. Repeats in a row share a line ("x2"); bread in the middle has its own line;
 * the bread at both ends is required but not listed. [wrongFlash] marks the next row red for a
 * moment after a wrong filling bounced; [hint] (a bread mistake) replaces the footer for a moment.
 * [beckon]: the tutorial is waiting on the next row, which breathes and blinks.
 */
@Composable
fun RecipeTicketPanel(
    order: Order?,
    stack: List<Ingredient>,
    wrongFlash: Boolean,
    hint: String? = null,
    beckon: Boolean = false,
    /** With two boards: which one this ticket is for (0 right, 1 left), shown on it. Null: one board. */
    board: Int? = null,
) {
    val t = LocalUiText.current
    val side = when (board) {
        0 -> t.boardRight
        1 -> t.boardLeft
        else -> ""
    }
    if (order == null) {
        DeliPanel(width = PanelWidth.Ticket, header = PanelHeader.RedBand(t.order + side, t.waitingDots), receipt = true) {
            KitText(t.nextCustomer, KitType.Body, Tone.SOFT, FullWidth, center = true)
        }
        return
    }
    val recipe = order.recipe
    // The ticket lists fillings only: the bread at both ends goes on the board but not on the ticket.
    val breadDown = stack.isNotEmpty()
    val fillingsDone = (stack.size - 1).coerceIn(0, recipe.size)
    val rows = recipe.rows
    // Long tickets get slimmer rows so the panel stays a sensible height.
    val compact = rows.size > COMPACT_ABOVE_ROWS
    // A VIP's ticket is gold where the others are red.
    val title = t.orderNumber(order.id) + side
    val name = t.recipe(recipe.name)
    DeliPanel(
        width = PanelWidth.Ticket,
        header = if (order.vip) PanelHeader.GoldBand(title, name) else PanelHeader.RedBand(title, name),
        receipt = true,
        gold = order.vip,
    ) {
        SpreadRow {
            Badge("$fillingsDone / ${recipe.size}", BadgeKind.INK)
            if (order.vip) {
                GapRow {
                    Badge(t.vip, BadgeKind.GOLD)
                    Badge(money(order.price), BadgeKind.MUSTARD)
                }
            } else Badge(money(order.price), BadgeKind.MUSTARD)
        }
        var start = 0
        rows.forEachIndexed { i, row ->
            val done = (fillingsDone - start).coerceIn(0, row.count)
            val current = fillingsDone in start until start + row.count
            val state =
                when {
                    done == row.count -> RowState.DONE
                    // Nothing is "next" on the ticket until the bottom slice of bread is down.
                    current && breadDown && wrongFlash -> RowState.WRONG
                    current && breadDown -> RowState.NEXT
                    else -> RowState.PENDING
                }
            TicketRow(
                index = i + 1,
                ingredient = row.ingredient,
                state = state,
                nextLabel = t.addNext,
                count = row.count,
                done = done,
                compact = compact,
                beckon = beckon && state == RowState.NEXT,
                gold = order.vip,
            )
            start += row.count
        }
        DashedDivider()
        when {
            hint != null -> KitText(hint, KitType.Semi, Tone.RED)
            else -> KitText(t.topItFooter, KitType.Semi, Tone.INK)
        }
    }
}

/** More ticket rows than this and they get slim. */
private const val COMPACT_ABOVE_ROWS = 5
