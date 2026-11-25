package com.pico.theelectricfactory.vibelab.content

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import com.pico.theelectricfactory.vibelab.game.Mood
import com.pico.theelectricfactory.vibelab.game.Order
import com.pico.theelectricfactory.vibelab.game.OrderExit

/** Seconds of patience left when a card starts to shake. */
private const val SHAKE_BELOW_SEC = 5f

/** How long the cards take to slide along to their new place. */
private const val CARD_SLIDE_MS = 350

/**
 * The queue above the counter. New orders come in from the left and the 1st order — the one being
 * made — sits on the right, so the queue reads 3rd · 2nd · 1st. Cards that just left (served, walked
 * out, ticket lost) linger briefly with a stamp before the others slide along.
 *
 * [onCardPlaced] reports where each card's centre sits, in kit px from the panel's top centre (+y
 * down), so a served card can fly on from there in its own panel. Cards in [holes] are drawn as an
 * empty space of their size — the card is flying in or away — so the others wait before sliding
 * along; every card is the same size, so an empty place is too. When a card's place
 * changes, it slides there. [beckonFirst]: the tutorial points at the 1st order.
 */
@Composable
fun OrdersPanel(
    orders: List<Order>,
    holes: Set<Int> = emptySet(),
    beckonFirst: Boolean = false,
    /** Chill mode has no patience: no bars on the cards. */
    patience: Boolean = true,
    onCardPlaced: (orderId: Int, centre: Offset) -> Unit = { _, _ -> },
) {
    val active = orders.filter { it.isActive }
    val t = LocalUiText.current
    val density = LocalDensity.current
    DeliPanel(
        width = PanelWidth.Orders,
        header = PanelHeader.Awning,
        contentPadding = Kit.OrdersPanelPadding,
    ) {
        SpreadRow {
            KitText(t.orders, KitType.Heading)
            val waiting = (active.size - 1).coerceAtLeast(0)
            Badge(if (active.isEmpty()) t.noCustomers else t.waiting(waiting), BadgeKind.MUSTARD)
        }
        OrdersShelf {
            // Oldest last, so it lands on the right.
            for (order in orders.asReversed()) {
                key(order.id) {
                    val position = active.indexOfFirst { it.id == order.id }
                    Box(
                        // Reported before the slide's offset: where the card is headed.
                        Modifier.onGloballyPositioned { c ->
                                val root = c.findRootCoordinates().size
                                val centre = c.positionInRoot() + Offset(c.size.width / 2f, c.size.height / 2f)
                                onCardPlaced(
                                    order.id,
                                    Offset((centre.x - root.width / 2f) / density.density, centre.y / density.density),
                                )
                            }
                            // Slide from the old place to the new one when the queue moves along.
                            .slideToPlace(CARD_SLIDE_MS)
                    ) {
                        if (order.id in holes) OrderCardSpace() else OrderCard(order, position, beckon = beckonFirst && position == 0, patience = patience)
                    }
                }
            }
        }
    }
}

/**
 * [position] is 0 for the 1st order, or -1 once the order has left the queue. [beckon]: the tutorial
 * points at it. [patience] false (Chill mode): "No rush" where the patience bar would be.
 */
@Composable
internal fun OrderCard(order: Order, position: Int, beckon: Boolean = false, patience: Boolean = true) {
    val exit = order.exit
    val t = LocalUiText.current
    val isFirst = position == 0
    val outline =
        when {
            exit is OrderExit.Served -> CardOutline.SERVED
            exit != null -> CardOutline.FADED
            isFirst -> CardOutline.ACTIVE
            order.mood == Mood.GRUMPY -> CardOutline.DANGER
            else -> CardOutline.NORMAL
        }
    Shake(active = exit == null && order.patienceLeft < SHAKE_BELOW_SEC) {
        OrderCardFrame(outline, beckon = beckon, gold = order.vip) {
            SpreadRow {
                GapRow {
                    KitText("#${order.id}", KitType.Semi, Tone.SOFT)
                    if (order.vip) Badge(t.vip, BadgeKind.GOLD)
                }
                KitText(money(order.price), KitType.Title, Tone.RED)
            }
            // One line, so every card is the same height and hugs its content.
            KitText(t.recipe(order.recipe.name), KitType.CardTitle, if (exit != null && exit !is OrderExit.Served) Tone.SOFT else Tone.INK, maxLines = 1)
            InsetTile(SandwichWindowModifier) {
                Box {
                    SandwichArt(
                        recipe = order.recipe,
                        modifier = SandwichWindowModifier,
                        grumpy = exit == OrderExit.WalkedOut,
                    )
                    when (exit) {
                        is OrderExit.Served -> CenteredStamp(t.servedStamp, good = true, seed = order.id)
                        OrderExit.WalkedOut -> CenteredStamp(t.walkedOutStamp, good = false, seed = order.id)
                        OrderExit.Lost -> CenteredStamp(t.ticketLostStamp, good = false, seed = order.id)
                        null -> Unit
                    }
                }
            }
            // The cards are all one height: the bar (or the till line) sits at the bottom.
            PushDown()
            if (exit is OrderExit.Served) {
                GapRow {
                    KitText("+${money(exit.amount)}", KitType.Row, Tone.GREEN)
                    KitText(t.addedToTill, KitType.Body, Tone.SOFT)
                }
            } else if (patience) {
                PatienceBar(order.patienceFraction, if (exit == null) order.mood else Mood.GRUMPY)
            } else {
                KitText(t.noRush, KitType.Body, Tone.SOFT)
            }
        }
    }
}
