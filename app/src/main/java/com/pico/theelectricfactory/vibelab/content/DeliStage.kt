package com.pico.theelectricfactory.vibelab.content

import android.app.Activity
import android.content.pm.PackageManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.DpSize
import com.pico.spatial.ui.foundation.content.AttachmentPanelBuilder
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.AttachmentPanelComponent.Alignment
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.CollisionComponent
import kotlin.math.PI
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import androidx.compose.ui.input.pointer.PointerId
import com.pico.spatial.ui.geometry.Offset3D
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.theelectricfactory.vibelab.game.Action
import com.pico.theelectricfactory.vibelab.game.GameEvent
import com.pico.theelectricfactory.vibelab.game.Ingredient
import com.pico.theelectricfactory.vibelab.game.Order
import com.pico.theelectricfactory.vibelab.game.OrderExit
import com.pico.theelectricfactory.vibelab.game.Phase
import com.pico.theelectricfactory.vibelab.game.ServeTier
import com.pico.theelectricfactory.vibelab.game.Shifts
import com.pico.theelectricfactory.vibelab.game.Tip
import com.pico.theelectricfactory.vibelab.game.WrongReason
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first


/**
 * What a panel hangs from. All positions are meters in the **table frame**: origin at the middle of
 * the counter's front edge, on its top; +Y up, −Z across the table away from the player, +Z toward
 * them. The whole frame sits on the real table, or wherever the virtual one was put.
 */
private enum class PanelGroup {
    /** The orders, ticket and takings block (and its flying cards), at [PanelLayout.BOARD]. */
    BOARD,
    /** Relative to the table. */
    TABLE,
    /** Follows the player, with a delay ([PlayerFollow]): the table choice. */
    PLAYER,
    /** On a part of the 3D scene (the till's screen), placed once the scene is loaded. */
    SCENE,
}

/**
 * Where each panel stands, relative to its [group] (see [PanelGroup]). [facesUser] panels turn
 * about Y to face the player's usual spot ([PanelLayout.PLAYER]). [anchor] is the panel point that
 * sits at [position]: top-anchored panels keep their top edge fixed and grow downward as their
 * content grows (more fillings on the ticket, cards arriving).
 */
private enum class Slot(
    val id: String,
    val group: PanelGroup,
    val position: Vector3,
    /** The room the panel reserves for its content (kit px): fixed, so the panel never resizes. */
    val box: DpSize,
    val facesUser: Boolean = false,
    val anchor: Alignment = Alignment.UNSPECIFIED,
    /**
     * Its size in the room relative to the kit's scale ([Kit.METERS_PER_PX]): below 1 the panel is
     * rendered smaller (a smaller window at a lower density), never by scaling the entity, so it
     * stays crisp.
     */
    val scale: Float = 1f,
) {
    // The board block: positions from its own origin (the orders panel's top centre).
    ORDERS("orders", PanelGroup.BOARD, Vector3(0f, 0f, 0f), PanelBox.Orders, anchor = Alignment.TOP_CENTER),
    // The side panels hang from the same height as the orders panel (top edges aligned).
    TICKET("ticket", PanelGroup.BOARD, Vector3(-0.47f, 0f, 0.08f), PanelBox.Ticket, facesUser = true, anchor = Alignment.TOP_CENTER),
    // With two boards: the left board's order (the 2nd), beside the 1st's ticket, a touch behind it.
    TICKET_LEFT("ticket_left", PanelGroup.BOARD, Vector3(-0.72f, 0f, 0.2f), PanelBox.Ticket, facesUser = true, anchor = Alignment.TOP_CENTER),
    CASH("cash", PanelGroup.BOARD, Vector3(0.47f, 0f, 0.08f), PanelBox.Cash, facesUser = true, anchor = Alignment.TOP_CENTER),
    // A served order's card, flying from its place on the orders panel to the till. Moved per flight.
    FLYING_CARD("flying_card", PanelGroup.BOARD, Vector3(0f, -0.2f, 0.01f), PanelBox.OrderCard),
    // A new order's card, flying in from the upper left to its place on the orders panel.
    ARRIVING_CARD("arriving_card", PanelGroup.BOARD, Vector3(-0.6f, -0.05f, 0.01f), PanelBox.OrderCard),

    // Around the table.
    CENTER("center", PanelGroup.TABLE, Vector3(0f, 0.4f, -0.44f), PanelBox.Center, scale = 0.8f),
    // High enough that the ray from a hand to the trays behind passes under it: a panel catches
    // the ray even where it is transparent, and nothing in the SDK lets it pass through.
    STICKER("sticker", PanelGroup.TABLE, Vector3(0f, 0.32f, -0.14f), PanelBox.Sticker),
    // Tutorial tips that need the room (welcome, keep them happy…): over the counter.
    TIP("tip", PanelGroup.TABLE, Vector3(0f, 0.4f, -0.39f), PanelBox.Tip, facesUser = true, anchor = Alignment.TOP_CENTER, scale = 0.8f),
    // Tutorial callouts: small, beside what they are about. Moved per tip ([calloutPlace]).
    CALLOUT("callout", PanelGroup.TABLE, Vector3(0f, 0.4f, -0.31f), PanelBox.Callout, facesUser = true),
    // The tutorial's red arrow over the first filling to take. Moved per filling.
    ARROW("arrow", PanelGroup.TABLE, Vector3(0f, 0.2f, -0.3f), PanelBox.Arrow, facesUser = true),
    // Just under the orders panel, centred, a touch in front of it (the orders panel is ~0.28 m tall).
    PAUSE_BUTTON("pause_button", PanelGroup.BOARD, Vector3(0f, -0.33f, 0.02f), PanelBox.PauseButton),

    // The takings, on the cash register's screen (pose from [CounterScene.tillScreenPose]).
    TILL_SCREEN("till_screen", PanelGroup.SCENE, Vector3.ZERO, PanelBox.TillScreen),

    // Before the table is set: follows the player (position from [PlayerFollow]).
    TABLE_CHOICE("table_choice", PanelGroup.PLAYER, Vector3.ZERO, PanelBox.TableChoice, scale = 0.65f),
    ;

    /** Where the content sits in [box]: at the top for top-anchored panels (they grow downward). */
    val contentAlignment: androidx.compose.ui.Alignment
        get() = if (anchor == Alignment.TOP_CENTER) androidx.compose.ui.Alignment.TopCenter else androidx.compose.ui.Alignment.Center

    /** Where it stands in the table frame (rig at rest). */
    fun inTable(): Vector3 = if (group == PanelGroup.BOARD) PanelLayout.BOARD + position else position
}

/** Where the panel groups and the table's own pieces sit in the table frame (meters). */
private object PanelLayout {
    /** The board block's origin: the orders panel's top centre. Move this to move orders, ticket and takings together. */
    val BOARD = Vector3(0f, 0.55f, -0.7f)
    /** Where the player usually stands, for [Slot.facesUser] panels to turn to. */
    val PLAYER = Vector3(0f, 1.6f, 0.8f)
    /** The bar to move the virtual table: in front of the front edge, below the top. */
    val MOVE_BAR = Vector3(0f, -0.08f, 0.03f)
}

/** The Editor scene's origin (the table's centre, on its top) in the table frame. */
private val SCENE_IN_TABLE = Vector3(0f, 0f, -CounterFrame.DEPTH_M / 2f)

/**
 * Where the virtual table goes when chosen: its front edge this far ahead of the player, its top this
 * far below their eyes (so it suits them standing or sitting), never lower than [VIRTUAL_TABLE_MIN_HEIGHT_M]
 * off the floor.
 */
/** How long the result's jingle (`sfx_result_pass` / `_fail`, ~3.4 s) plays over the shift music before the menu music comes back. */
private const val RESULT_JINGLE_MS = 3000L

private const val VIRTUAL_TABLE_AHEAD_M = 0.75f
private const val VIRTUAL_TABLE_BELOW_EYES_M = 0.5f
private const val VIRTUAL_TABLE_MIN_HEIGHT_M = 0.4f

/** The table-choice panel trails the player: this far ahead, this far below the eyes, catching up at [RATE] (1/s). */
/** How far ahead of the player the shader warm-up's specks are drawn: behind the table choice ([PlayerFollow.AHEAD_M]). */
private const val SHADER_WARM_UP_AHEAD_M = 1f

private object PlayerFollow {
    const val AHEAD_M = 0.52f
    const val BELOW_EYES_M = 0f
    /** How fast it catches up sideways and up/down (1/s). */
    const val RATE = 2.5f
    /** How fast it keeps its distance (1/s): a soft ease, so walking never makes it jump. */
    const val DEPTH_RATE = 5f
    /** How much the head pose is smoothed before the panel follows it (1/s; higher = less smoothing). */
    const val HEAD_RATE = 8f
    /** The player's movement (m/s, walking plus turning) is smoothed at this rate (1/s)… */
    const val SPEED_RATE = 6f
    /** …and the panel starts fading at [FADE_FROM_SPEED], fully faded to [MIN_OPACITY] at [FADE_TO_SPEED]. */
    const val FADE_FROM_SPEED = 0.12f
    const val FADE_TO_SPEED = 0.45f
    /** How quickly it fades out when the player moves, and back in when they stop (1/s). */
    const val FADE_OUT_RATE = 8f
    const val FADE_IN_RATE = 2.5f
    const val MIN_OPACITY = 0.15f
}

/** Yaw that turns a panel's front (+Z) toward the player's usual spot. */
private fun Slot.yawTowardUser(): Quat = if (!facesUser) Quat.identity() else yawTowardUser(inTable())

/** Yaw that turns a panel at [p] (table frame) toward the player's usual spot. */
private fun yawTowardUser(p: Vector3): Quat = Quat(Vector3(0f, 1f, 0f), atan2(PanelLayout.PLAYER.x - p.x, PanelLayout.PLAYER.z - p.z))

/** Where a tutorial tip stands: on the big panel over the counter, or as a callout beside what it is about. */
private enum class TipSpot {
    PANEL,
    ORDERS,
    TICKET,
    BREAD,
    BELL,
    SAUCE,
    /** Right of the takings panel, pointing at its "End shift early" button. */
    CASH,
}

private val Tip.spot: TipSpot
    get() =
        when (this) {
            Tip.ORDERS, Tip.VIP -> TipSpot.ORDERS
            Tip.FILLINGS -> TipSpot.TICKET
            Tip.BREAD_FIRST, Tip.BREAD_ON_TOP -> TipSpot.BREAD
            Tip.BELL -> TipSpot.BELL
            Tip.SAUCE -> TipSpot.SAUCE
            Tip.GOAL -> TipSpot.CASH
            // x2 and the middle bread use the big panel: it stands in front of the counter and
            // blocks it until "Got it", so the player reads it before building that sandwich.
            Tip.WELCOME, Tip.PATIENCE, Tip.THIRD_ROW, Tip.SHUFFLE, Tip.BREAD_RULE, Tip.NOT_QUITE, Tip.WALKED_OUT, Tip.DOUBLE_BOARD,
            Tip.RUN, Tip.MIDDLE_BREAD ->
                TipSpot.PANEL
        }

/** The tutorial's arrow: its middle stands this far above the top of the filling's tray piece. */
private object ArrowLayout {
    val ABOVE_M = 0.015f + PanelBox.Arrow.height.value * Kit.METERS_PER_PX / 2f
    /** The room the arrow takes over what it points at: a callout over the same thing stands this much higher. */
    val STACK_M = 0.015f + PanelBox.Arrow.height.value * Kit.METERS_PER_PX
}

/** Where a callout stands (its centre, table frame) and which way it points ([rotation]: else it faces the player). */
private data class CalloutPlace(val position: Vector3, val pointer: PointerSide, val rotation: Quat? = null)

/** Where the callouts go, in the table frame (meters). */
private object CalloutLayout {
    /** Above the 1st order (the right-hand card), pointing down at it. */
    val ORDERS = CalloutPlace(PanelLayout.BOARD + Vector3(0.2f, 0.14f, 0.03f), PointerSide.DOWN)
    /**
     * Left of the ticket, in the ticket's own plane (it turns toward the player too): its top level
     * with the ticket's, pointing at the first rows.
     */
    val TICKET: CalloutPlace
        get() {
            val turn = Slot.TICKET.yawTowardUser()
            val ticketHalf = PanelWidth.Ticket.value * Kit.METERS_PER_PX / 2f
            val calloutHalf = (PanelWidth.Callout + CalloutMotion.POINTER).value * Kit.METERS_PER_PX / 2f
            val offset = Vector3(-(ticketHalf + TICKET_GAP_M + calloutHalf), -HALF_HEIGHT_M, 0.005f)
            return CalloutPlace(Slot.TICKET.inTable() + turn.rotateVector(offset), PointerSide.RIGHT, turn)
        }
    const val TICKET_GAP_M = 0.015f

    /**
     * Right of the takings panel (on its left it would cover the orders), in its plane (it turns
     * toward the player too), pointing left at "End shift early" at its bottom. [cashHeightM]: the
     * takings panel's height, button included.
     */
    fun cash(cashHeightM: Float): CalloutPlace {
        val turn = Slot.CASH.yawTowardUser()
        val cashHalf = PanelWidth.Cash.value * Kit.METERS_PER_PX / 2f
        val calloutHalf = (PanelWidth.Callout + CalloutMotion.POINTER).value * Kit.METERS_PER_PX / 2f
        val buttonY = -(cashHeightM - CASH_BUTTON_FROM_BOTTOM.value * Kit.METERS_PER_PX)
        val offset = Vector3(cashHalf + TICKET_GAP_M + calloutHalf, buttonY, 0.005f)
        return CalloutPlace(Slot.CASH.inTable() + turn.rotateVector(offset), PointerSide.LEFT, turn)
    }

    /** The middle of "End shift early" above the takings panel's bottom edge: its padding, half the button, the shadows. */
    private val CASH_BUTTON_FROM_BOTTOM = Kit.HardShadow + Kit.PanelPadding + (Kit.ButtonHeight + Kit.ButtonShadow) / 2
    /** Half the callout's height (panel and pointer), and the gap between its pointer and a 3D thing's top. */
    const val HALF_HEIGHT_M = 0.11f
    const val GAP_M = 0.03f
}

/**
 * Where [tip]'s callout stands: by the orders or the ticket, or right above the 3D thing it is about
 * ([focus]: its bounds in the table frame), pointing down at it.
 */
private fun calloutPlace(tip: Tip, focus: Pair<Vector3, Vector3>?, cashHeightM: Float): CalloutPlace =
    when (tip.spot) {
        TipSpot.ORDERS -> CalloutLayout.ORDERS
        TipSpot.TICKET -> CalloutLayout.TICKET
        TipSpot.CASH -> CalloutLayout.cash(cashHeightM)
        else -> {
            if (focus == null) CalloutPlace(Slot.TIP.position, PointerSide.DOWN)
            else {
                val (min, max) = focus
                val centre = (min + max) * 0.5f
                // Over the bell the pointer arrow bobs too: the callout stands above it.
                val arrow = if (tip == Tip.BELL) ArrowLayout.STACK_M else 0f
                CalloutPlace(Vector3(centre.x, max.y + arrow + CalloutLayout.GAP_M + CalloutLayout.HALF_HEIGHT_M, centre.z), PointerSide.DOWN)
            }
        }
    }

/** The slot's facing, plus an in-plane tilt (about its own Z) of [rollDegrees]. */
private fun Slot.rotation(rollDegrees: Float = 0f): Quat =
    yawTowardUser() * Quat(Vector3(0f, 0f, 1f), Math.toRadians(rollDegrees.toDouble()).toFloat())

private fun Entity.rotate(q: Quat) {
    components[TransformComponent::class.java]?.setQuaternion(q)
}

/** Real table search: how often the nearest table is fitted again, and when to add a hint. */
private const val TABLE_REFIT_MS = 500L
private const val TABLE_SEARCH_HINT_MS = 20_000L

/** Access to the room's spatial data (plane detection). */
private const val SPATIAL_DATA = "com.picovr.permission.SPATIAL_DATA"
private const val SPATIAL_DATA_REQUEST = 42
/** While spatial data is not granted yet, how often the table search checks again (ms). */
private const val PERMISSION_POLL_MS = 300L

/** How long a bread mistake stays on the ticket's footer. */
private const val TICKET_HINT_MS = 2500L

/** The goal jingle waits this long after the sandwich lands, so it follows the till's drawer. */
private const val GOAL_CUE_DELAY_MS = 350L

/** Stickers slap on at a random angle; the tilt lives on the panel so the sticker is never clipped. */
private const val STICKER_TILT_DEG = 10f

private fun randomTilt(max: Float) = Random.nextFloat() * 2f * max - max

private fun Entity.moveTo(position: Vector3) {
    components[TransformComponent::class.java]?.setPosition(position)
}

private fun Entity.scaleTo(scale: Float) {
    components[TransformComponent::class.java]?.setScaleVector(Vector3(scale))
}

/**
 * A panel window keeps what it last drew while it is off, and shows that for a moment when it comes
 * back on, before its new content is drawn. So a panel comes on at [HIDDEN_SCALE] (too small to
 * see) and is grown to full size after [FRAMES] frames and [MS] more.
 */
private object PanelReveal {
    const val HIDDEN_SCALE = 0.001f
    const val FRAMES = 2
    const val MS = 120L
}

/**
 * The sticker panel's half of [StickerMotion]: it shakes sideways for an error, or drifts up as a
 * good sticker leaves, then returns home for the next one. A short one-shot tween on a 2D panel, so
 * it runs here rather than in an ECS system.
 */
private suspend fun animateStickerPanel(panel: Entity, home: Vector3, error: Boolean) {
    panel.moveTo(home)
    delay(StickerMotion.POP_MS.toLong())
    val t = Animatable(0f)
    if (error) {
        val sideways = { v: Float -> panel.moveTo(Vector3(home.x + v * StickerMotion.SHAKE_M, home.y, home.z)) }
        repeat(StickerMotion.SHAKES) {
            t.animateTo(-1f, tween(StickerMotion.SHAKE_STEP_MS)) { sideways(value) }
            t.animateTo(1f, tween(2 * StickerMotion.SHAKE_STEP_MS)) { sideways(value) }
            t.animateTo(0f, tween(StickerMotion.SHAKE_STEP_MS)) { sideways(value) }
        }
    } else {
        delay(StickerMotion.HOLD_MS)
        t.animateTo(1f, tween(StickerMotion.LEAVE_MS)) {
            panel.moveTo(Vector3(home.x, home.y + value * StickerMotion.DRIFT_M, home.z))
        }
    }
}

/** [tableSet]: the player has chosen a table; until then only the table choice shows. [boards]: the shift's. */
private fun Slot.visibleIn(phase: Phase, tableSet: Boolean, boards: Int): Boolean =
    if (this == Slot.TABLE_CHOICE) !tableSet
    else tableSet && when (this) {
        Slot.ORDERS -> phase == Phase.PLAYING
        Slot.TICKET, Slot.CASH -> phase == Phase.PLAYING
        Slot.TICKET_LEFT -> phase == Phase.PLAYING && boards > 1
        Slot.PAUSE_BUTTON -> phase == Phase.PLAYING
        Slot.CENTER -> phase != Phase.PLAYING
        Slot.STICKER -> phase == Phase.PLAYING
        Slot.TIP, Slot.CALLOUT, Slot.ARROW -> phase == Phase.PLAYING
        Slot.FLYING_CARD, Slot.ARRIVING_CARD -> false // shown only for the length of a flight
        Slot.TABLE_CHOICE -> false
        Slot.TILL_SCREEN -> true
    }

/** The clock ticks from here (it turns red at the same time, CashPanel). */
private const val TICK_FROM_SEC = 10

private data class StickerShot(val text: String, val kind: StickerKind, val key: Long)

/**
 * A leaving order's card in flight: [from] is where it sat on the orders panel, [to] where it goes
 * (the till when served, down and away to the left when the customer walked out).
 */
private data class CardFlight(val order: Order, val from: Vector3, val to: Vector3, val key: Long)

/** A served card's flight: a little arc to the right, shrinking, after the stamp has had its moment. */
private object CardFlightMotion {
    /** How long the served card shows its stamp before it takes off (it is gone at [EXIT_LINGER_SEC]). */
    const val LEAVE_AFTER_SEC = 0.6f
    /** A lost ticket (bell rung too early) leaves sooner, just behind its sandwich. */
    const val LOST_LEAVE_AFTER_SEC = 0.3f
    /**
     * Where a lost ticket's sandwich and card both fly off to — up and away to the left, past the ticket — in
     * the table frame, so they meet there.
     */
    val LOST_MEET = Vector3(-0.4f, 0.6f, -0.4f)
    /** A walked-out card shows its stamp, then drops away (its sandwich falls apart). */
    const val WALKOUT_LEAVE_AFTER_SEC = 0.5f
    /** Where a walked-out card falls to, from its place. */
    val WALKOUT_FALL = Vector3(0f, -0.35f, 0.03f)

    /** How long a leaving card shows its stamp before it goes. */
    fun leaveAfterSec(exit: OrderExit?): Float? =
        when (exit) {
            is OrderExit.Served -> LEAVE_AFTER_SEC
            OrderExit.WalkedOut -> WALKOUT_LEAVE_AFTER_SEC
            OrderExit.Lost -> LOST_LEAVE_AFTER_SEC
            null -> null
        }

    /** The longest of them: how long the result waits, at most, for the last card to take off. */
    val LONGEST_LEAVE_AFTER_SEC = maxOf(LEAVE_AFTER_SEC, WALKOUT_LEAVE_AFTER_SEC, LOST_LEAVE_AFTER_SEC)
    const val FLIGHT_MS = 650
    const val ARC_M = 0.06f
    const val END_SCALE = 0.2f
    /** The card floats in z above the orders panel; the flying copy starts there too. */
    const val LIFT_Z_M = 0.008f
}

/** Frames the arriving card's copy stays after the real card is back on the panel. */
private const val HANDOFF_FRAMES = 4
/** …and this long more, for the orders panel's window to show it (the copy sits right on top). */
private const val HANDOFF_MS = 300L

/** Out of stars: extra wait for the leaving card's flight to start before checking it has landed. */
private const val RESULT_WAIT_TAKEOFF_MS = 150L

/**
 * A new order's card: from the upper left it drops first, then swings right into its place — a
 * curve bowed down-left — scaling in.
 */
private object CardArrivalMotion {
    /**
     * Where every arriving card starts, whichever place (1st, 2nd, 3rd) it lands in: relative to
     * the orders panel's anchor, its top centre (meters; the panel is 0.72 m wide).
     */
    val FROM = Vector3(-0.6f, -0.03f, 0.008f)
    const val FLIGHT_MS = 650
    /**
     * How much sooner the drop happens than the move right: the height follows an ease-out of this
     * power, the move right an ease-in-out. Higher = drops more steeply first.
     */
    const val DROP_FIRST = 3f
    const val START_SCALE = 0.2f
    /** Give up waiting for the card's place to be laid out after this many frames (then it just appears). */
    const val MAX_WAIT_FRAMES = 30
}

/**
 * Flies the arriving card panel into its place: it drops first and then swings right (height eases
 * out early, the move right eases in and out), growing from [CardArrivalMotion.START_SCALE] to full
 * size.
 */
private suspend fun flyCardIn(panel: Entity, to: Vector3) {
    val transform = panel.components[TransformComponent::class.java]
    val from = Slot.ORDERS.position + CardArrivalMotion.FROM
    val scale = { k: Float -> CardArrivalMotion.START_SCALE + (1f - CardArrivalMotion.START_SCALE) * k }
    panel.moveTo(from)
    transform?.setScaleVector(Vector3(scale(0f)))
    panel.enabled = true
    val t = Animatable(0f)
    t.animateTo(1f, tween(CardArrivalMotion.FLIGHT_MS, easing = androidx.compose.animation.core.LinearEasing)) {
        val k = value
        val down = 1f - Math.pow((1f - k).toDouble(), CardArrivalMotion.DROP_FIRST.toDouble()).toFloat()
        val across = if (k < 0.5f) 4f * k * k * k else 1f - Math.pow((-2f * k + 2f).toDouble(), 3.0).toFloat() / 2f
        panel.moveTo(Vector3(from.x + (to.x - from.x) * across, from.y + (to.y - from.y) * down, from.z + (to.z - from.z) * k))
        transform?.setScaleVector(Vector3(scale(down)))
    }
    // It stays on, full size in its place, until the real card has been drawn there (the caller's
    // hand-over switches it off).
    transform?.setScaleVector(Vector3(1f))
}

/** The takings panel's pop when a sandwich lands on it: a quick grow and settle. */
private object CashPopMotion {
    const val SCALE = 1.1f
    const val UP_MS = 110
    const val DOWN_MS = 260
}

private suspend fun popPanel(panel: Entity) {
    val transform = panel.components[TransformComponent::class.java] ?: return
    val s = Animatable(1f)
    s.animateTo(CashPopMotion.SCALE, tween(CashPopMotion.UP_MS)) { transform.setScaleVector(Vector3(value)) }
    s.animateTo(1f, tween(CashPopMotion.DOWN_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing)) {
        transform.setScaleVector(Vector3(value))
    }
}

/**
 * Flies the card panel from [from] to [to], shrinking on the way, then hides it. Like the sticker,
 * it moves the panel entity, so the card is never clipped.
 *
 * Normally it goes steadily across with a small parabola in height. With [dropFirst] (a walked-out
 * card) it drops first and then moves sideways — the arrival's curve, in reverse direction.
 */
private suspend fun flyCardPanel(panel: Entity, from: Vector3, to: Vector3, dropFirst: Boolean = false) {
    val transform = panel.components[TransformComponent::class.java]
    panel.moveTo(from)
    transform?.setScaleVector(Vector3(1f))
    panel.enabled = true
    val t = Animatable(0f)
    val easing = if (dropFirst) androidx.compose.animation.core.LinearEasing else androidx.compose.animation.core.FastOutSlowInEasing
    t.animateTo(1f, tween(CardFlightMotion.FLIGHT_MS, easing = easing)) {
        val k = value
        val position =
            if (dropFirst) {
                val down = 1f - Math.pow((1f - k).toDouble(), CardArrivalMotion.DROP_FIRST.toDouble()).toFloat()
                val across = if (k < 0.5f) 4f * k * k * k else 1f - Math.pow((-2f * k + 2f).toDouble(), 3.0).toFloat() / 2f
                Vector3(from.x + (to.x - from.x) * across, from.y + (to.y - from.y) * down, from.z + (to.z - from.z) * k)
            } else {
                val arc = CardFlightMotion.ARC_M * 4f * k * (1f - k)
                Vector3(from.x + (to.x - from.x) * k, from.y + (to.y - from.y) * k + arc, from.z + (to.z - from.z) * k)
            }
        panel.moveTo(position)
        transform?.setScaleVector(Vector3(1f + (CardFlightMotion.END_SCALE - 1f) * k))
    }
    panel.enabled = false
    transform?.setScaleVector(Vector3(1f))
}

/**
 * The whole game in full space: one Stage holding every panel as an [AttachmentPanel][
 * com.pico.spatial.ui.foundation.content.AttachmentPanelBuilder], placed around a virtual counter
 * in front of the player, around the 3D counter ([CounterScene], loaded from the Editor scene).
 *
 * Panels are authored at the UI kit's scale (1 dp per kit px) and rendered through [KitScale] so
 * that 1 kit px ≈ [Kit.METERS_PER_PX] in the room. Visibility follows the game phase via
 * [Entity.enabled].
 */
@Composable
fun DeliStage() {
    val game = rememberGameController()
    val state = game.state
    // The menu music outside a shift, the shift music during one (it follows shownPhase, below).
    val music = rememberMusicPlayer()
    // Interface sounds (head-locked); the counter's own come from the counter (SpatialSfx).
    val sfx = rememberUiSfx(music)
    val click = remember(sfx) { { sfx.play(Cue.CLICK) } }
    var spatialSfx by remember { mutableStateOf<SpatialSfx?>(null) }
    DisposableEffect(Unit) { onDispose { spatialSfx?.release() } }
    // Leaving the app (minimised, or the system in front) pauses a shift: back in, the pause panel is up.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, game) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && game.state.phase == Phase.PLAYING) game.dispatch(Action.Pause)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Settings (shift menu): music on/off and level, sound effects level. Saved as they change.
    val appContext = LocalContext.current.applicationContext
    var audio by remember { mutableStateOf(AudioSettings.load(appContext)) }
    var showSettings by remember { mutableStateOf(false) }
    // The panels' language: the player's choice, or the device's until they make one (Settings).
    var language by remember { mutableStateOf(LanguageSetting.load(appContext)) }
    // Stickers and ticket hints are worded when their event comes in, in the language of that moment.
    val text by rememberUpdatedState(language.text)
    LaunchedEffect(audio, spatialSfx) {
        music.level = audio.musicVolume
        sfx.volume = audio.sfxVolume
        spatialSfx?.volume = audio.sfxVolume
    }
    val entities = remember { mutableStateMapOf<Slot, Entity>() }

    var sticker by remember { mutableStateOf<StickerShot?>(null) }
    // A bread mistake also shows on the ticket's footer for a moment: that order's ticket (null: the
    // right-hand one, for an order that has just been lost).
    var ticketHint by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var hintOrder by remember { mutableStateOf<Int?>(null) }
    val breadHint = { ticket: String, stickerText: String, order: Int? ->
        ticketHint = ticket to System.nanoTime()
        hintOrder = order
        stickerText to StickerKind.BAD
    }
    LaunchedEffect(ticketHint?.second) {
        if (ticketHint == null) return@LaunchedEffect
        delay(TICKET_HINT_MS)
        ticketHint = null
    }
    var wrongFlash by remember { mutableStateOf(0L) }
    // The order whose ticket flashes red (two boards: only that one).
    var flashOrder by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(game) {
        game.events.collect { event ->
            when (event) {
                is GameEvent.OrderArrived -> sfx.play(if (event.vip) Cue.VIP else Cue.DOOR)
                is GameEvent.PatienceLow -> sfx.play(Cue.PATIENCE)
                is GameEvent.Served -> sfx.play(
                    when (event.tier) {
                        ServeTier.DREAM -> Cue.SERVE_DREAM
                        ServeTier.WOW -> Cue.SERVE_WOW
                        ServeTier.YUMMY -> Cue.SERVE_YUMMY
                        ServeTier.DELIVERED -> Cue.SERVE_DELIVERED
                    }
                )
                is GameEvent.NotQuite, is GameEvent.WalkedOut -> sfx.play(Cue.COMPLAIN)
                else -> Unit
            }
            val shot =
                when (event) {
                    is GameEvent.Served ->
                        when (event.tier) {
                            ServeTier.DREAM -> text.dreamSandwich to StickerKind.BEST
                            ServeTier.WOW -> text.wow to StickerKind.GOOD
                            ServeTier.YUMMY -> text.yummy to StickerKind.GOOD
                            ServeTier.DELIVERED -> text.delivered to StickerKind.GOOD
                        }
                    is GameEvent.Wrong -> {
                        wrongFlash = System.nanoTime()
                        flashOrder = event.orderId
                        when (event.reason) {
                            WrongReason.BREAD_FIRST -> breadHint(text.startWithBread, text.breadFirst, event.orderId)
                            WrongReason.BREAD_ON_TOP -> breadHint(text.finishWithBread, text.topItWithBread, event.orderId)
                            WrongReason.ORDER -> text.wrongIngredient to StickerKind.BAD
                        }
                    }
                    is GameEvent.NotQuite ->
                        if (event.missingTopBread) breadHint(text.neededBreadOnTop, text.topItWithBread, null)
                        else text.notQuite to StickerKind.BAD
                    is GameEvent.WalkedOut -> text.tooSlow to StickerKind.BAD
                    is GameEvent.ShuffleStarted -> text.shuffle to StickerKind.GOOD
                    is GameEvent.RushFaster -> text.faster to StickerKind.GOOD
                    is GameEvent.NotReady -> text.notFinishedYet to StickerKind.BAD
                    else -> null
                }
            if (shot != null) sticker = StickerShot(shot.first, shot.second, System.nanoTime())
        }
    }
    var flashing by remember { mutableStateOf(false) }
    LaunchedEffect(wrongFlash) {
        if (wrongFlash == 0L) return@LaunchedEffect
        flashing = true
        delay(600)
        flashing = false
    }

    // Measured from the converter instead of assuming a dp size; KitScale turns it into density.
    val converter = LocalPhysicalLengthConverter.current
    val metersPerDp = converter.dpToLength(1000.dp, LengthUnit.Meters) / 1000f

    // The 3D counter: created once the scene is loaded, then fed the game's state and events.
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var counter by remember { mutableStateOf<CounterScene?>(null) }
    LaunchedEffect(counter) {
        val c = counter ?: return@LaunchedEffect
        snapshotFlow { game.state }.collect { c.sync(it) }
    }
    LaunchedEffect(counter) {
        val c = counter ?: return@LaunchedEffect
        snapshotFlow { Triple(game.tip, game.guiding, game.state.nextNeeded) }.collect { (tip, guiding, next) ->
            c.highlight(tip, guiding, next)
        }
    }
    LaunchedEffect(counter) {
        val c = counter ?: return@LaunchedEffect
        game.events.collect { c.onEvent(it) }
    }
    val pxToMeters = { px: Float -> with(density) { converter.dpToLength(px.toDp(), LengthUnit.Meters) } }
    // A panel window's pixels per kit px: the density [KitScale] renders the panels at.
    val pxPerKitPx = density.density * Kit.METERS_PER_PX / metersPerDp

    // The cash panel hangs from its top edge: cards and sandwiches aim at its centre.
    var cashHalfHeightM by remember { mutableStateOf(0f) }
    val cashCentre = { Slot.CASH.position - Vector3(0f, cashHalfHeightM, 0f) }

    // Leaving cards: once a served (or walked-out) card's stamp has shown for a moment, the card
    // leaves the orders panel and a copy takes off from the same spot — to the till, or away.
    val cardSpots = remember { mutableMapOf<Int, Offset>() }
    val flownCards = remember { mutableStateListOf<Int>() }
    var cardFlight by remember { mutableStateOf<CardFlight?>(null) }
    // The flying card's empty place on the panel (its index in the queue, and the order), kept until
    // the flight is over — even after the game drops the order — so the next card waits to move up.
    var cardHole by remember { mutableStateOf<Pair<Int, Order>?>(null) }
    // A shift lost to its last star ends at once and the clock stops, so the card that cost it
    // (walked out, or lost to an early bell) never ages: it leaves when its stamp time has passed in
    // real time instead.
    val outOfStars = state.phase == Phase.RESULT && state.stars <= 0f
    LaunchedEffect(state.orders, outOfStars, cardFlight == null) {
        flownCards.retainAll { id -> id == cardHole?.second?.id || state.orders.any { it.id == id } }
        if (cardFlight != null) return@LaunchedEffect // one leaving card at a time
        val leaving =
            state.orders.firstOrNull {
                val after = CardFlightMotion.leaveAfterSec(it.exit)
                it.id !in flownCards && after != null && (outOfStars || it.exitAge >= after)
            } ?: return@LaunchedEffect
        if (outOfStars) delay(((CardFlightMotion.leaveAfterSec(leaving.exit) ?: 0f) * 1000).toLong())
        // Without its place on the panel it could not fly from there: try again on the next change
        // (marking it flown now would just make it vanish).
        val spot = cardSpots[leaving.id] ?: return@LaunchedEffect
        val from =
            Slot.ORDERS.position +
                Vector3(spot.x * Kit.METERS_PER_PX, -spot.y * Kit.METERS_PER_PX, CardFlightMotion.LIFT_Z_M)
        val to =
            when (leaving.exit) {
                is OrderExit.Served -> cashCentre()
                // Up and to the left, to where its sandwich goes (board block's space).
                OrderExit.Lost -> CardFlightMotion.LOST_MEET - PanelLayout.BOARD
                // Walked out: it drops away while its sandwich falls apart.
                else -> from + CardFlightMotion.WALKOUT_FALL
            }
        cardFlight = CardFlight(leaving, from, to, System.nanoTime())
    }

    // New orders: the card flies in from the upper left; its place on the panel stays empty until
    // it lands. One at a time — an order arriving during another's flight simply appears.
    val seenOrders = remember { mutableSetOf<Int>() }
    var arriving by remember { mutableStateOf<Int?>(null) }
    // The flying copy's order: outlives [arriving] by a few frames, for the hand-over.
    var arrivingCopyId by remember { mutableStateOf<Int?>(null) }
    var arrivingKey by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.orders) {
        seenOrders.retainAll { id -> state.orders.any { it.id == id } }
        val fresh = state.orders.filter { it.isActive && it.id !in seenOrders }
        seenOrders += fresh.map { it.id }
        val incoming = fresh.lastOrNull() ?: return@LaunchedEffect
        if (arriving != null || state.phase != Phase.PLAYING) return@LaunchedEffect
        cardSpots.remove(incoming.id)
        arriving = incoming.id
        arrivingCopyId = incoming.id
        arrivingKey = System.nanoTime()
    }
    val arrivingEntity = entities[Slot.ARRIVING_CARD]
    LaunchedEffect(arrivingKey, arrivingEntity) {
        val id = arriving ?: return@LaunchedEffect
        val panel = arrivingEntity
        if (panel != null) {
            // Show the copy tiny near where it will start, so it composes and gets measured; then
            // wait for its empty place on the panel to be laid out at that size: that is the target.
            // Too small to see while it waits: its window first shows the last card it drew.
            panel.moveTo(Slot.ORDERS.position + CardArrivalMotion.FROM)
            panel.scaleTo(PanelReveal.HIDDEN_SCALE)
            panel.enabled = true
            var frames = 0
            while (cardSpots[id] == null && frames++ < CardArrivalMotion.MAX_WAIT_FRAMES) {
                withFrameNanos {}
            }
            // Two more frames for the place to be re-laid out at the measured size, and a moment for
            // the copy's window to draw it.
            withFrameNanos {}
            withFrameNanos {}
            delay(PanelReveal.MS)
            cardSpots[id]?.let { spot ->
                val to =
                    Slot.ORDERS.position +
                        Vector3(spot.x * Kit.METERS_PER_PX, -spot.y * Kit.METERS_PER_PX, CardFlightMotion.LIFT_Z_M)
                sfx.play(Cue.CARD_SWISH)
                flyCardIn(panel, to)
            }
        }
        // Hand over: the real card takes its place first, and the flying copy goes only once that
        // has been drawn, so there is never a frame with neither.
        arriving = null
        repeat(HANDOFF_FRAMES) { withFrameNanos {} }
        // The orders panel is its own window and redraws a little later: keep the copy until then.
        delay(HANDOFF_MS)
        panel?.enabled = false
        arrivingCopyId = null
    }
    val arrivingOrder = arrivingCopyId?.let { id -> state.orders.firstOrNull { it.id == id } }

    // Takings only go up when the served sandwich lands on the till; the panel pops as it does.
    // Two can be in the air at once (two boards): each adds its own amount as it lands.
    var arrivedServes by remember { mutableIntStateOf(0) }
    var shownTill by remember { mutableIntStateOf(0) }
    if (state.served < arrivedServes) arrivedServes = state.served // a new or restarted shift
    val sandwichInFlight = state.phase == Phase.PLAYING && state.served > arrivedServes
    SideEffect {
        if (!sandwichInFlight) shownTill = state.till
    }
    val cashState = if (sandwichInFlight) state.copy(till = shownTill) else state
    val cashEntity = entities[Slot.CASH]
    var cashPop by remember { mutableLongStateOf(0L) }
    // Read through game.state: the counter keeps the first copy of this lambda.
    val onServedArrived = { amount: Int ->
        arrivedServes = minOf(arrivedServes + 1, game.state.served)
        shownTill = minOf(shownTill + amount, game.state.till)
        cashPop = System.nanoTime()
    }
    LaunchedEffect(cashPop, cashEntity) {
        val panel = cashEntity ?: return@LaunchedEffect
        if (cashPop == 0L) return@LaunchedEffect
        popPanel(panel)
    }
    // The goal is met once the till on show reaches it (the sandwich that did it has landed): a
    // jingle just after the till's drawer, a sticker, and "End shift early" pulses on the panel.
    val goalShown = (state.phase == Phase.PLAYING || state.phase == Phase.PAUSED) && cashState.goalMet
    LaunchedEffect(goalShown) {
        if (!goalShown) return@LaunchedEffect
        delay(GOAL_CUE_DELAY_MS)
        sfx.play(Cue.GOAL)
        sticker = StickerShot(text.goalReached, StickerKind.BEST, System.nanoTime())
    }
    val flyingCardEntity = entities[Slot.FLYING_CARD]
    LaunchedEffect(cardFlight?.key, flyingCardEntity) {
        val panel = flyingCardEntity ?: return@LaunchedEffect
        val flight = cardFlight ?: return@LaunchedEffect
        // Hand over: the copy comes on too small to see (its window first shows whatever it drew
        // last) and is drawn; then it covers the card on the panel at full size, and only then does
        // the card leave its place — never a frame with neither, or with the wrong card.
        panel.moveTo(flight.from)
        panel.scaleTo(PanelReveal.HIDDEN_SCALE)
        panel.enabled = true
        repeat(HANDOFF_FRAMES) { withFrameNanos {} }
        delay(HANDOFF_MS)
        panel.scaleTo(1f)
        withFrameNanos {}
        val id = flight.order.id
        flownCards += id
        val index = game.state.orders.indexOfFirst { it.id == id }
        if (index >= 0) cardHole = index to flight.order
        sfx.play(Cue.CARD_SWISH)
        flyCardPanel(panel, flight.from, flight.to)
        cardSpots.remove(id)
        // Off first, then its content goes.
        withFrameNanos {}
        cardFlight = null
        cardHole = null
    }
    val hole = cardHole
    // Empty places on the orders panel: the card flying away (and, after its flight, any card that
    // has flown but whose order the game still keeps for a moment, so it never shows again), and
    // the card flying in.
    // A new order is an empty place from the very first frame it exists: [arriving] is only set by
    // the effect above, a frame or more later, and until then the card would be drawn in its place
    // before flying in.
    val unseenOrders = state.orders.filter { it.isActive && it.id !in seenOrders }.map { it.id }
    val orderHoles =
        flownCards.filter { id -> state.orders.any { it.id == id } }.toSet() + setOfNotNull(hole?.second?.id, arriving) + unseenOrders
    // The ticket waits for the card: an order whose card is still flying in (or about to) is not
    // on the ticket yet, which says "Waiting…" until the card has landed in its place.
    val ticketOrder = ticketView(state.first?.takeIf { it.id != arriving && it.id !in unseenOrders })
    val leftTicketOrder = ticketView(state.boardOrders.getOrNull(1)?.takeIf { it.id != arriving && it.id !in unseenOrders })
    val panelOrders =
        if (hole == null || state.orders.any { it.id == hole.second.id }) state.orders
        else state.orders.toMutableList().apply { add(hole.first.coerceAtMost(size), hole.second) }

    // Real or virtual table: chosen at launch (and from the shift card's "Change table").
    var tableMode by remember { mutableStateOf(TableMode.CHOOSING) }
    // The table in use when the shift menu's "Change table" opened the choice again: kept to go back to.
    var tableBeforeChoice by remember { mutableStateOf<TableMode?>(null) }
    val tableSet = tableMode == TableMode.REAL || tableMode == TableMode.VIRTUAL

    // Out of stars: the result waits until the last card has flown off; meanwhile the play panels stay.
    // Held from the very frame the shift ends (not from when the effect below first runs): a single
    // frame of RESULT before the hold would show the panel and play its jingle twice.
    var resultReleased by remember { mutableStateOf(false) }
    LaunchedEffect(outOfStars) {
        resultReleased = false
        if (!outOfStars) return@LaunchedEffect
        // Let the leaving card take off, then wait for it to land.
        delay((CardFlightMotion.LONGEST_LEAVE_AFTER_SEC * 1000).toLong() + RESULT_WAIT_TAKEOFF_MS)
        snapshotFlow { cardFlight == null }.first { it }
        resultReleased = true
    }
    val resultHeld = outOfStars && !resultReleased
    val shownPhase = if (resultHeld) Phase.PLAYING else state.phase
    // The result's jingle as its panel comes up, over the shift music (it is in the shift music's
    // key); once it has played, the menu music comes back.
    val resultShowing = shownPhase == Phase.RESULT
    var resultJinglePlayed by remember { mutableStateOf(false) }
    LaunchedEffect(resultShowing) {
        resultJinglePlayed = false
        if (!resultShowing) return@LaunchedEffect
        // Rush mode never passes: a run that beat a record gets the happy jingle.
        val good = if (game.state.shift.isRush) game.rushRecords.any else game.state.passed
        sfx.play(if (good) Cue.RESULT_PASS else Cue.RESULT_FAIL)
        delay(RESULT_JINGLE_MS)
        resultJinglePlayed = true
    }
    // The shift music while the shift is played (paused or not) and under the result's jingle; the
    // menu music everywhere else (table setup, shift menu, the result after its jingle).
    val musicInShift = shownPhase == Phase.PLAYING || shownPhase == Phase.PAUSED || (resultShowing && !resultJinglePlayed)
    LaunchedEffect(musicInShift) { music.follow(musicInShift) }
    // A tip comes up: a little chime; the tutorial's "Go!" starts the shift with a flourish.
    var previousTip by remember { mutableStateOf<Tip?>(null) }
    LaunchedEffect(game.tip) {
        val tip = game.tip
        if (tip != null && tip != previousTip) sfx.play(Cue.TIP)
        // Tip.PATIENCE is the tutorial's last ("Ready?"), closed with "Go!".
        if (previousTip == Tip.PATIENCE && tip != Tip.PATIENCE) sfx.play(Cue.GO)
        previousTip = tip
    }
    // The last seconds of a shift tick, all alike.
    val secondsLeft = ceil(state.timeLeft).toInt()
    LaunchedEffect(secondsLeft) {
        if (game.state.phase == Phase.PLAYING && secondsLeft in 1..TICK_FROM_SEC) sfx.play(Cue.TICK)
    }
    // The sticker and tip panels are only on while they show something: an empty panel still
    // catches the pointer, and both sit between the player and the tray.
    val stickerUp = sticker != null
    val tipUp = game.tip?.spot == TipSpot.PANEL
    // What the centre panel shows: held through PLAYING, when it is off, so it never empties while
    // still on. Likewise the tip panel keeps its last tip while it switches off.
    var centerPhase by remember { mutableStateOf(if (state.phase == Phase.PLAYING) Phase.SHIFT_CARD else state.phase) }
    if (shownPhase != Phase.PLAYING && centerPhase != shownPhase) centerPhase = shownPhase
    var lastTip by remember { mutableStateOf<Tip?>(null) }
    game.tip?.takeIf { it.spot == TipSpot.PANEL }?.let { if (it != lastTip) lastTip = it }
    // Panels switched on but not yet revealed (see below).
    val unrevealed = remember { mutableSetOf<Slot>() }
    val boards = state.shift.boards
    LaunchedEffect(shownPhase, entities.size, tableSet, stickerUp, tipUp, boards) {
        val reveal = mutableListOf<Pair<Slot, Entity>>()
        entities.forEach { (slot, entity) ->
            // The flying cards switch themselves on and off for their flights; the callout per tip.
            if (slot == Slot.FLYING_CARD || slot == Slot.ARRIVING_CARD || slot == Slot.CALLOUT || slot == Slot.ARROW) return@forEach
            val on =
                slot.visibleIn(shownPhase, tableSet, boards) &&
                    (slot != Slot.STICKER || stickerUp) &&
                    (slot != Slot.TIP || tipUp)
            when {
                !on -> {
                    // Only real changes: re-setting a shown panel can make it blink.
                    if (entity.enabled) entity.enabled = false
                    unrevealed -= slot
                }
                // A sticker that went off had faded out: what its window last drew is invisible.
                slot == Slot.STICKER -> if (!entity.enabled) entity.enabled = true
                !entity.enabled || slot in unrevealed -> {
                    // A panel coming back on would first show what its window drew before it went
                    // off (the last pause menu, the last shift's ticket): it comes on too small to
                    // see, and grows to full size once its new content has been drawn.
                    if (!entity.enabled) {
                        entity.scaleTo(PanelReveal.HIDDEN_SCALE)
                        entity.enabled = true
                        unrevealed += slot
                    }
                    reveal += slot to entity
                }
            }
        }
        if (reveal.isEmpty()) return@LaunchedEffect
        repeat(PanelReveal.FRAMES) { withFrameNanos {} }
        delay(PanelReveal.MS)
        reveal.forEach { (slot, entity) ->
            entity.scaleTo(1f)
            unrevealed -= slot
        }
    }

    // The counter only takes the pointer while it is played on: a menu (shift, pause, result) or a
    // big tip stands over it, and the trays' and bottles' hover areas would catch the ray meant for
    // that panel's lower buttons.
    val counterInteractive = shownPhase == Phase.PLAYING && !tipUp
    LaunchedEffect(counter, counterInteractive) { counter?.setInteractive(counterInteractive) }

    // The tutorial callout: moved beside what each tip is about. It is off, or too small to see,
    // while it moves and draws its new tip, then grows to full size; it keeps its last tip while off.
    val calloutTip = game.tip?.takeIf { it.spot != TipSpot.PANEL }
    var calloutShown by remember { mutableStateOf<Pair<Tip, PointerSide>?>(null) }
    val calloutEntity = entities[Slot.CALLOUT]
    val calloutOn = Slot.CALLOUT.visibleIn(shownPhase, tableSet, state.shift.boards)
    // The orders tip waits for the first card to land on the orders panel.
    val cardLanding = arrivingCopyId != null
    // The goal tip waits for the till on show to reach the goal, and moves with the panel's height.
    val calloutCashHeight = if (calloutTip == Tip.GOAL) cashHalfHeightM * 2f else 0f
    LaunchedEffect(calloutTip, calloutEntity, calloutOn, cardLanding, goalShown, calloutCashHeight) {
        val panel = calloutEntity ?: return@LaunchedEffect
        val tip = calloutTip
        if (tip == null || !calloutOn || (tip == Tip.ORDERS && cardLanding) || (tip == Tip.GOAL && !goalShown)) {
            if (panel.enabled) panel.enabled = false
            return@LaunchedEffect
        }
        val focus = counter?.focusBounds(tip, game.state.nextNeeded)?.let { (min, max) -> (min + SCENE_IN_TABLE) to (max + SCENE_IN_TABLE) }
        val place = calloutPlace(tip, focus, calloutCashHeight)
        panel.scaleTo(PanelReveal.HIDDEN_SCALE)
        panel.moveTo(place.position)
        panel.rotate(place.rotation ?: yawTowardUser(place.position))
        calloutShown = tip to place.pointer
        if (!panel.enabled) panel.enabled = true
        repeat(PanelReveal.FRAMES) { withFrameNanos {} }
        delay(PanelReveal.MS)
        panel.scaleTo(1f)
    }
    // What the tutorial is waiting on in the panels: the 1st order, or the ticket's next row.
    // "Stack it up": a red arrow bobs over the first filling's tray (only for that first one).
    // While "Ring the bell" is up, it bobs over the bell: nothing else says a finished sandwich is
    // served with it. Keyed by what it points at (an ingredient, or the bell).
    val arrowFor: Any? =
        when (game.tip) {
            Tip.FILLINGS -> game.state.nextNeeded
            Tip.BELL -> Tip.BELL
            else -> null
        }
    val arrowEntity = entities[Slot.ARROW]
    LaunchedEffect(arrowFor, arrowEntity, calloutOn, counter) {
        val panel = arrowEntity ?: return@LaunchedEffect
        val bounds =
            when (arrowFor) {
                is Ingredient -> counter?.focusBounds(Tip.FILLINGS, arrowFor)
                Tip.BELL -> counter?.focusBounds(Tip.BELL, null)
                else -> null
            }
        if (bounds == null || !calloutOn) {
            if (panel.enabled) panel.enabled = false
            return@LaunchedEffect
        }
        val (min, max) = bounds
        val centre = (min + max) * 0.5f + SCENE_IN_TABLE
        val at = Vector3(centre.x, max.y + SCENE_IN_TABLE.y + ArrowLayout.ABOVE_M, centre.z)
        panel.scaleTo(PanelReveal.HIDDEN_SCALE)
        panel.moveTo(at)
        panel.rotate(yawTowardUser(at))
        if (!panel.enabled) panel.enabled = true
        repeat(PanelReveal.FRAMES) { withFrameNanos {} }
        delay(PanelReveal.MS)
        panel.scaleTo(1f)
    }
    val beckonOrders = game.tip == Tip.ORDERS && !cardLanding
    val beckonTicket = game.tip == Tip.FILLINGS || game.tip == Tip.SAUCE || (game.tip == null && game.guiding)

    // A random in-plane tilt per sticker.
    val stickerEntity = entities[Slot.STICKER]
    LaunchedEffect(sticker?.key, stickerEntity) {
        val panel = stickerEntity ?: return@LaunchedEffect
        val shot = sticker ?: return@LaunchedEffect
        panel.rotate(Slot.STICKER.rotation(randomTilt(STICKER_TILT_DEG)))
        animateStickerPanel(panel, Slot.STICKER.position, error = shot.kind == StickerKind.BAD)
        // Gone: the panel switches off so it no longer stands in the way.
        delay(StickerMotion.FADE_TAIL_MS)
        if (sticker?.key == shot.key) sticker = null
    }

    // The panel rig (the TABLE and BOARD panels), the layout root, the scene and the virtual table's bar.
    var rig by remember { mutableStateOf<Entity?>(null) }
    var layoutRoot by remember { mutableStateOf<Entity?>(null) }
    var sceneEntity by remember { mutableStateOf<Entity?>(null) }
    var moveBar by remember { mutableStateOf<Entity?>(null) }
    // The virtual table's surroundings (a gradient sphere), shown with it.
    var backdrop by remember { mutableStateOf<Entity?>(null) }
    val hmd = remember { HMDTrackingProvider() }
    DisposableEffect(hmd) {
        hmd.start()
        onDispose { hmd.stop() }
    }
    // The player's head in Stage space (the layout root's parent), or null until tracked.
    val headInStage = {
        hmd.latestData?.hmdPose?.position?.let { world -> layoutRoot?.getParent()?.convertPositionFrom(world, null) ?: world }
    }
    // The head and the level direction it faces, in Stage space.
    val headAndAhead = headAndAhead@{
        val pose = hmd.latestData?.hmdPose ?: return@headAndAhead null
        val stage = layoutRoot?.getParent()
        val toStage = { v: Vector3 -> stage?.convertPositionFrom(v, null) ?: v }
        val head = toStage(pose.position)
        val forward = toStage(pose.position + pose.rotation.rotateVector(Vector3(0f, 0f, -1f))) - head
        val level = hypot(forward.x, forward.z)
        if (level < 1e-3f) null else head to Vector3(forward.x / level, 0f, forward.z / level)
    }

    // The shift menu's "Leave experience" asks first.
    var confirmLeave by remember { mutableStateOf(false) }
    var searchingLong by remember { mutableStateOf(false) }
    val finder = remember { TableFinder(scope, stage = { layoutRoot?.getParent() }, head = headInStage) }
    val activity = LocalContext.current as? Activity
    LaunchedEffect(tableMode, sceneEntity, moveBar, backdrop) {
        // No counter until a table is chosen; the bar to move it, and the backdrop, only on the virtual one.
        sceneEntity?.enabled = tableSet
        moveBar?.enabled = tableMode == TableMode.VIRTUAL
        backdrop?.enabled = tableMode == TableMode.VIRTUAL
        if (tableMode != TableMode.SEARCHING) return@LaunchedEffect
        searchingLong = false
        val started = System.nanoTime()
        // Plane data only comes once the player has granted spatial data (asked for when they chose
        // a real table): tracking started before that gets nothing, so it starts once granted.
        while (activity != null && activity.checkSelfPermission(SPATIAL_DATA) != PackageManager.PERMISSION_GRANTED) {
            delay(PERMISSION_POLL_MS)
            if (System.nanoTime() - started > TABLE_SEARCH_HINT_MS * 1_000_000L) searchingLong = true
        }
        finder.start()
        while (true) {
            delay(TABLE_REFIT_MS)
            finder.refit()
            if (System.nanoTime() - started > TABLE_SEARCH_HINT_MS * 1_000_000L) searchingLong = true
        }
    }
    DisposableEffect(tableMode == TableMode.SEARCHING) {
        onDispose { if (tableMode != TableMode.SEARCHING) finder.stop() }
    }
    // Leaving the stage mid-search ends plane tracking too.
    DisposableEffect(finder) { onDispose { finder.stop() } }
    val placeLayout = { translation: Vector3, rotation: Quat ->
        layoutRoot?.components?.get(TransformComponent::class.java)?.apply {
            setPosition(translation)
            setQuaternion(rotation)
        }
    }
    // Look for a real table (asking for spatial data first, if needed).
    val searchRealTable = {
        activity?.let { a ->
            if (a.checkSelfPermission(SPATIAL_DATA) != PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(arrayOf(SPATIAL_DATA), SPATIAL_DATA_REQUEST)
            }
        }
        tableMode = TableMode.SEARCHING
    }
    // The virtual table, in front of the player and facing them.
    val useVirtualTable = {
        val (head, ahead) = headAndAhead() ?: (Vector3(0f, 1.6f, 0f) to Vector3(0f, 0f, -1f))
        val front = head + ahead * VIRTUAL_TABLE_AHEAD_M
        placeLayout(
            Vector3(front.x, (head.y - VIRTUAL_TABLE_BELOW_EYES_M).coerceAtLeast(VIRTUAL_TABLE_MIN_HEIGHT_M), front.z),
            Quat(Vector3(0f, 1f, 0f), atan2(-ahead.x, -ahead.z)),
        )
        counter?.setVirtualTable(true)
        tableBeforeChoice = null
        tableMode = TableMode.VIRTUAL
        sfx.play(Cue.TABLE_SET)
    }
    // The shift menu's "Change table": back to the table choice, with the current table kept to return to.
    val chooseTableAgain = {
        tableBeforeChoice = tableMode
        tableMode = TableMode.CHOOSING
    }
    // A table found while looking: a soft ping.
    LaunchedEffect(finder.fit?.uuid) {
        if (finder.fit != null && tableMode == TableMode.SEARCHING) sfx.play(Cue.TABLE_FOUND)
    }
    val tableChoice: @Composable () -> Unit = {
                TableChoicePanel(
                    mode = tableMode,
                    fit = finder.fit,
                    searchingLong = searchingLong,
                    onRealTable = searchRealTable,
                    onVirtual = useVirtualTable,
                    onKeep = tableBeforeChoice?.let { previous -> { tableBeforeChoice = null; tableMode = previous } },
                    onPlaceHere = {
                        finder.fit?.let { fit ->
                            placeLayout(fit.translation, fit.rotation)
                            counter?.setVirtualTable(false)
                            tableBeforeChoice = null
                            tableMode = TableMode.REAL
                            sfx.play(Cue.TABLE_SET)
                        }
                    },
                )
    }

    // The table choice trails the player (position and facing), a little behind their moves.
    val choiceEntity = entities[Slot.TABLE_CHOICE]
    var choiceAlpha by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(choiceEntity, tableSet) {
        val panel = choiceEntity ?: return@LaunchedEffect
        if (tableSet) return@LaunchedEffect
        var at: Vector3? = null
        var smoothHead: Vector3? = null
        var smoothAngle = 0f
        var lastHead: Vector3? = null
        var lastAngle = 0f
        var speed = 0f
        var shownAlpha = 1f
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                val (rawHead, rawAhead) = headAndAhead() ?: return@withFrameNanos
                // The head pose trembles a little every frame: smooth it before anything follows it.
                val kHead = 1f - exp(-PlayerFollow.HEAD_RATE * dt)
                val head = smoothHead?.let { it + (rawHead - it) * kHead } ?: rawHead
                val rawAngle = atan2(rawAhead.x, rawAhead.z)
                smoothAngle = if (smoothHead == null) rawAngle else smoothAngle + wrapAngle(rawAngle - smoothAngle) * kHead
                smoothHead = head
                val ahead = Vector3(sin(smoothAngle), 0f, cos(smoothAngle))
                val target = head + ahead * PlayerFollow.AHEAD_M - Vector3(0f, PlayerFollow.BELOW_EYES_M, 0f)
                val current = at ?: target
                // In the player's view: the distance (depth) keeps up quickly, sideways and up/down
                // catch up with a delay.
                val delta = target - current
                val depth = ahead * (delta.x * ahead.x + delta.z * ahead.z)
                val lag = delta - depth
                val next = current + depth * (1f - exp(-PlayerFollow.DEPTH_RATE * dt)) + lag * (1f - exp(-PlayerFollow.RATE * dt))
                at = next
                // While the player moves (walks or turns), it fades well back; then it comes back.
                val prev = lastHead
                lastHead = rawHead
                val walked = if (prev == null || dt <= 0f) 0f else hypot(hypot(rawHead.x - prev.x, rawHead.z - prev.z), rawHead.y - prev.y) / dt
                val turned = if (dt <= 0f) 0f else abs(wrapAngle(rawAngle - lastAngle)) / dt * PlayerFollow.AHEAD_M
                lastAngle = rawAngle
                val moving = walked + turned
                speed += (moving - speed) * (1f - exp(-PlayerFollow.SPEED_RATE * dt))
                val fade = ((speed - PlayerFollow.FADE_FROM_SPEED) / (PlayerFollow.FADE_TO_SPEED - PlayerFollow.FADE_FROM_SPEED)).coerceIn(0f, 1f)
                val wanted = 1f - (1f - PlayerFollow.MIN_OPACITY) * fade
                // Fades out quickly, comes back gently.
                val alphaRate = if (wanted < shownAlpha) PlayerFollow.FADE_OUT_RATE else PlayerFollow.FADE_IN_RATE
                shownAlpha += (wanted - shownAlpha) * (1f - exp(-alphaRate * dt))
                if (abs(shownAlpha - choiceAlpha) > 0.02f || (shownAlpha > 0.99f && choiceAlpha != 1f)) choiceAlpha = if (shownAlpha > 0.99f) 1f else shownAlpha
                panel.components[TransformComponent::class.java]?.apply {
                    setPosition(next)
                    setQuaternion(Quat(Vector3(0f, 1f, 0f), atan2(head.x - next.x, head.z - next.z)))
                }
            }
        }
    }

    // Moving the virtual table by its bar: it follows the hand and keeps facing the player. Pointer
    // events come faster than frames, and moving the layout root moves every panel, the scene and
    // all their colliders: the hand's moves are summed here (gesture px) and applied once a frame.
    var movingTable by remember { mutableStateOf(false) }
    val tableMove = remember { floatArrayOf(0f, 0f, 0f) }
    val moveTable = { dx: Float, dy: Float, dz: Float ->
        tableMove[0] += dx
        tableMove[1] += dy
        tableMove[2] += dz
    }
    LaunchedEffect(movingTable) {
        if (!movingTable) return@LaunchedEffect
        while (true) {
            withFrameNanos {
                val (dx, dy, dz) = tableMove
                if (dx == 0f && dy == 0f && dz == 0f) return@withFrameNanos
                tableMove.fill(0f)
                val layout = layoutRoot
                val stage = layout?.getParent()
                val t = layout?.components?.get(TransformComponent::class.java) ?: return@withFrameNanos
                // Gesture space: +Y down; X and Z follow the room.
                val inRoom = Vector3(pxToMeters(dx), -pxToMeters(dy), pxToMeters(dz))
                val delta = if (stage == null) inRoom else stage.convertPositionFrom(inRoom, null) - stage.convertPositionFrom(Vector3.ZERO, null)
                val p = t.position + delta
                t.setPosition(p)
                headInStage()?.let { head -> t.setQuaternion(Quat(Vector3(0f, 1f, 0f), atan2(head.x - p.x, head.z - p.z))) }
            }
        }
    }

    SpatialView(
        // One detector for every hand on the counter. The SDK's drag gesture follows a single pointer
        // per gesture (a second hand is ignored until the first lets go), and a second detector
        // never sees that hand either: its first down must come with every pointer going down. So
        // each pointer is followed here on its own: either hand can hold a piece, the bar or the bell.
        modifier =
            Modifier.pointerInput(counter, moveBar) {
                val c = counter ?: return@pointerInput
                val bar = moveBar
                val isBar = { e: Entity? -> bar != null && generateSequence(e) { it.getParent() }.any { it == bar } }
                // What each pointer is doing, and where it was at its last event (gesture px).
                val grabbing = mutableMapOf<PointerId, InteractionKind>()
                var barPointer: PointerId? = null
                val bellPinch = mutableSetOf<PointerId>()
                // A fingertip touching a tray: not a grab. Nothing is taken until the hand pinches.
                val touching = mutableMapOf<PointerId, Entity>()
                val last = mutableMapOf<PointerId, Offset3D>()
                fun startGrab(id: PointerId, e: Entity, kind: InteractionKind, at: Offset3D): Boolean {
                    if (!c.onDragStart(id.value, e, kind)) return false
                    grabbing[id] = kind
                    last[id] = at
                    return true
                }
                try {
                    detectSpatialPointerEvent(context) { pointers ->
                        var mine = false
                        for (p in pointers) {
                            val id = p.pointerId
                            val poke = p.kind == InteractionKind.Poke
                            if (p.isDownEvent()) {
                                val e = p.targetedEntity ?: continue
                                when {
                                    // A pinch rings it when let go, like a tap; a real touch the moment the
                                    // fingertip reaches it (the SDK's tap rejects a finger pushing on through).
                                    c.isBell(e) -> {
                                        mine = true
                                        if (poke) c.onTapBell() else bellPinch += id
                                    }
                                    isBar(e) -> if (!poke && barPointer == null) {
                                        barPointer = id
                                        tableMove.fill(0f)
                                        movingTable = true
                                        last[id] = p.position3D
                                        mine = true
                                    }
                                    c.isGrabbable(e) ->
                                        if (poke) touching[id] = e
                                        else if (startGrab(id, e, p.kind, p.position3D)) mine = true
                                }
                            } else if (p.isUpEvent()) {
                                if (bellPinch.remove(id)) {
                                    c.onTapBell()
                                    mine = true
                                }
                                if (barPointer == id) {
                                    barPointer = null
                                    movingTable = false
                                    mine = true
                                }
                                if (grabbing.remove(id) != null) {
                                    c.onDragEnd(id.value)
                                    mine = true
                                }
                                touching.remove(id)
                                last.remove(id)
                            } else {
                                // A touch that turns into a pinch on the same tray takes the piece then.
                                val touched = touching[id]
                                if (touched != null && !poke) {
                                    touching.remove(id)
                                    if (startGrab(id, touched, p.kind, p.position3D)) mine = true
                                    continue
                                }
                                val from = last[id] ?: continue
                                val d = p.position3D - from
                                last[id] = p.position3D
                                if (barPointer == id) {
                                    moveTable(d.x, d.y, d.z)
                                    mine = true
                                }
                                grabbing[id]?.let { kind ->
                                    c.onDrag(id.value, d.x, d.y, d.z, far = kind != InteractionKind.DirectPinch)
                                    mine = true
                                }
                                if (id in bellPinch) mine = true
                            }
                        }
                        mine
                    }
                } finally {
                    // The detector stopped (the counter or the bar changed): nothing stays in a hand.
                    c.cancelDrags()
                    movingTable = false
                }
            },
        initial = { content, attachments ->
            // Everything of the game hangs from one layout root: moved as a whole onto a real table.
            val layout = Entity().apply {
                if (components[TransformComponent::class.java] == null) components.set(TransformComponent())
                content.addEntity(this)
            }
            layoutRoot = layout
            val panelRig = Entity().apply {
                if (components[TransformComponent::class.java] == null) components.set(TransformComponent())
                layout.addChild(this)
            }
            val board = Entity().apply {
                if (components[TransformComponent::class.java] == null) components.set(TransformComponent())
                components[TransformComponent::class.java]?.setPosition(PanelLayout.BOARD)
                panelRig.addChild(this)
            }
            for (slot in Slot.entries) {
                attachments.entity(id = slot.id)?.apply {
                    components[TransformComponent::class.java]?.apply {
                        setPosition(slot.position)
                        setQuaternion(slot.rotation())
                    }
                    enabled = slot.visibleIn(state.phase, tableSet, state.shift.boards)
                    when (slot.group) {
                        PanelGroup.BOARD -> board.addChild(this)
                        PanelGroup.TABLE -> panelRig.addChild(this)
                        PanelGroup.PLAYER -> content.addEntity(this)
                        PanelGroup.SCENE -> Unit // attached to the scene once it is loaded
                    }
                    entities[slot] = this
                }
            }
            rig = panelRig
            moveBar = createMoveBar().also { bar ->
                bar.components[TransformComponent::class.java]?.setPosition(PanelLayout.MOVE_BAR)
                bar.enabled = false
                layout.addChild(bar)
            }
            // The authored 3D scene, loaded after the panels so the UI never waits on it.
            // The effects' meshes are built off the main thread meanwhile (MeshBank: each one is
            // blocking I/O, ~0.5 s); the counter waits for them.
            val meshes = scope.async { MeshBank.prepare() }
            val loaded = loadEditorScene()
            meshes.await()
            backdrop = VirtualBackdrop.create()?.also { layout.addChild(it) }
            // The real table's overlay is among the effect materials.
            finder.fx = loaded.fx
            val scene = loaded.root.apply {
                components[TransformComponent::class.java]?.setPosition(SCENE_IN_TABLE)
                layout.addChild(this)
            }
            sceneEntity = scene
            // Bounds are only valid once the scene is in the tree, so the counter is built after.
            // The served sandwich flies to the takings panel; in the scene's space.
            counter =
                CounterScene(
                    scene,
                    scope,
                    game::dispatch,
                    pxToMeters,
                    // Takings centre, from the board block's space to the scene's (both in the table frame).
                    servedTarget = { PanelLayout.BOARD + cashCentre() - SCENE_IN_TABLE },
                    lostTarget = { CardFlightMotion.LOST_MEET - SCENE_IN_TABLE },
                    onServedArrived = { amount -> onServedArrived(amount) },
                    fx = loaded.fx,
                    extraHalo = loaded.extraHalo,
                    // The player's eyes, from the world into the scene's space.
                    viewer = { hmd.latestData?.hmdPose?.position?.let { world -> scene.convertPositionFrom(world, null) } },
                    sfx = SpatialSfx(scene, context.applicationContext, scope).also { spatialSfx = it },
                )
            // Every shader graph drawn once now, during the table choice, so its GPU pipeline is not
            // built the first time it shows mid-shift: a speck straight ahead, behind the choice panel.
            counter?.shaderGraphs?.let { graphs ->
                val stage = layout.getParent() ?: layout
                val (head, ahead) = headAndAhead() ?: (Vector3(0f, 1.6f, 0f) to Vector3(0f, 0f, -1f))
                scope.launch { ShaderWarmUp.run(stage, head + ahead * SHADER_WARM_UP_AHEAD_M, graphs) }
            }
            // The takings on the till's screen ride with the scene.
            entities[Slot.TILL_SCREEN]?.let { panel ->
                val pose = counter?.tillScreenPose()
                if (pose == null) {
                    content.addEntity(panel)
                    panel.enabled = false
                } else {
                    panel.components[TransformComponent::class.java]?.apply {
                        setPosition(pose.first)
                        setQuaternion(pose.second)
                    }
                    scene.addChild(panel)
                }
            }
            // Measured while shown; hidden until a table is chosen.
            scene.enabled = tableSet
        },
        attachments = {
            fun panel(slot: Slot, content: @Composable () -> Unit) =
                kitPanel(slot, metersPerDp, pxPerKitPx) {
                    CompositionLocalProvider(LocalClickSound provides click, LocalUiText provides language.text) { content() }
                }
            panel(Slot.ORDERS) {
                // A card that took off leaves an empty space until it has gone.
                OrdersPanel(panelOrders, holes = orderHoles, beckonFirst = beckonOrders, patience = !state.shift.chill) { id, centre ->
                    cardSpots[id] = centre
                }
            }
            // One ticket per board: the right board's (the 1st order) and, with two, the left's.
            @Composable
            fun ticket(order: Order?, board: Int) {
                val mine = { id: Int? -> if (id == null) board == 0 else id == order?.id }
                RecipeTicketPanel(
                    order,
                    order?.built.orEmpty(),
                    wrongFlash = flashing && mine(flashOrder),
                    hint = ticketHint?.first?.takeIf { mine(hintOrder) },
                    beckon = beckonTicket && board == 0,
                    board = if (state.shift.boards > 1) board else null,
                )
            }
            panel(Slot.TICKET) { ticket(ticketOrder, 0) }
            panel(Slot.TICKET_LEFT) { ticket(leftTicketOrder, 1) }
            panel(Slot.CASH) {
                val kit = LocalDensity.current
                Box(Modifier.onSizeChanged { cashHalfHeightM = it.height / kit.density / 2f * Kit.METERS_PER_PX }) {
                    CashPanel(
                        cashState,
                        rushBest = game.progress.rushBestTill,
                        onEndShift = if (goalShown) { { game.dispatch(Action.EndShiftEarly) } } else null,
                    )
                }
            }
            panel(Slot.PAUSE_BUTTON) { PauseButton(onClick = { game.dispatch(Action.Pause) }) }
            panel(Slot.CENTER) {
                CenterPanel(
                    game = game,
                    // Hidden while playing: it keeps what it last showed until it is off.
                    phase = centerPhase,
                    // From Settings: the shift menu (not Settings) is what comes back once a table is chosen.
                    onChangeTable = {
                        showSettings = false
                        chooseTableAgain()
                    },
                    confirmLeave = confirmLeave,
                    onAskLeave = { confirmLeave = true },
                    onLeave = { activity?.finishAndRemoveTask() },
                    onStay = { confirmLeave = false },
                    settings = if (showSettings) audio else null,
                    onOpenSettings = { showSettings = true },
                    onSettingsChange = {
                        audio = it
                        AudioSettings.save(appContext, it)
                    },
                    onSettingsDone = { showSettings = false },
                    language = language,
                    onLanguage = {
                        language = it
                        LanguageSetting.save(appContext, it)
                    },
                )
            }
            panel(Slot.TILL_SCREEN) { TillDisplay(money(cashState.till)) }
            panel(Slot.TABLE_CHOICE) {
                // Fades while it trails far behind the player.
                Box(Modifier.graphicsLayer { alpha = choiceAlpha }) { if (!tableSet) tableChoice() }
            }
            panel(Slot.FLYING_CARD) { cardFlight?.let { OrderCard(it.order, position = -1, patience = !state.shift.chill) } }
            panel(Slot.ARRIVING_CARD) {
                arrivingOrder?.let { order ->
                    OrderCard(order, position = state.activeOrders.indexOfFirst { it.id == order.id }, patience = !state.shift.chill)
                }
            }
            // The last tip stays on it while it switches off.
            panel(Slot.TIP) { TipPanel(game.tip?.takeIf { it.spot == TipSpot.PANEL } ?: lastTip, game::dismissTip) }
            panel(Slot.ARROW) { PointerArrow() }
            panel(Slot.CALLOUT) {
                calloutShown?.let { (tip, pointer) -> TipCallout(tip, pointer, game::dismissTip) }
            }
            panel(Slot.STICKER) {
                sticker?.let { shot ->
                    StickerPop(key = shot.key, error = shot.kind == StickerKind.BAD) {
                        Sticker(shot.text, shot.kind)
                    }
                }
            }
        },
    )
}

/**
 * The attachment panel of [slot], authored at kit scale ([KitScale]) and given the fixed size of its
 * [Slot.box] — `size` is in the panel window's pixels, [pxPerKitPx] of them per kit px — so the
 * panel never resizes with its content (a resize blinks, and can move a top-anchored panel).
 */
private fun AttachmentPanelBuilder.kitPanel(slot: Slot, metersPerDp: Float, pxPerKitPx: Float, content: @Composable () -> Unit) {
    AttachmentPanel(
        id = slot.id,
        size = IntSize((slot.box.width.value * pxPerKitPx * slot.scale).roundToInt(), (slot.box.height.value * pxPerKitPx * slot.scale).roundToInt()),
        alignment = slot.anchor,
    ) {
        KitScale(metersPerDp / slot.scale) { PanelFrame(slot.box, slot.contentAlignment, slot.id, content) }
    }
}

/** Shift menu, pause or result — whichever the phase calls for, in one spot in front of the player. */
@Composable
private fun CenterPanel(
    game: GameController,
    phase: Phase,
    onChangeTable: () -> Unit,
    confirmLeave: Boolean,
    onAskLeave: () -> Unit,
    onLeave: () -> Unit,
    onStay: () -> Unit,
    /** The settings while they are open over the shift menu, or null. */
    settings: AudioSettings?,
    onOpenSettings: () -> Unit,
    onSettingsChange: (AudioSettings) -> Unit,
    onSettingsDone: () -> Unit,
    language: Language,
    onLanguage: (Language) -> Unit,
) {
    val state = game.state
                when (phase) {
                    Phase.SHIFT_CARD ->
                        if (confirmLeave) LeavePanel(onLeave, onStay)
                        else if (settings != null) SettingsPanel(
                            settings,
                            onSettingsChange,
                            language = language,
                            onLanguage = onLanguage,
                            tutorialPending = game.progress.tutorialPending,
                            onResetTutorial = game::resetTutorial,
                            onChangeTable = onChangeTable,
                            onDone = onSettingsDone,
                        )
                        else ShiftCardPanel(
                            shift = state.shift,
                            progress = game.progress,
                            onSelect = { game.dispatch(Action.SelectShift(it)) },
                            onSelectRush = { game.dispatch(Action.SelectRush(game.progress.unlocked)) },
                            onSelectChill = { game.dispatch(Action.SelectChill(game.progress.unlocked)) },
                            onStart = { game.dispatch(Action.StartShift) },
                            onLeave = onAskLeave,
                            onSettings = onOpenSettings,
                        )
                    Phase.PAUSED ->
                        PausePanel(
                            onResume = { game.dispatch(Action.Resume) },
                            onRestart = { game.dispatch(Action.RestartShift) },
                            onQuit = { game.dispatch(Action.QuitToShiftCard) },
                        )
                    Phase.RESULT -> {
                        val next = Shifts.all.firstOrNull { it.number == state.shift.number + 1 }.takeIf { !state.shift.isRush }
                        ResultPanel(
                            state = state,
                            next = next,
                            bestTill = game.progress.bestTill(state.shift.number),
                            newBest = game.newBestTill,
                            progress = game.progress,
                            rushRecords = game.rushRecords,
                            onNext = { next?.let { game.dispatch(Action.SelectShift(it.number)) } },
                            onReplay = { game.dispatch(Action.RestartShift) },
                            onShiftCard = { game.dispatch(Action.QuitToShiftCard) },
                        )
                    }
                    Phase.PLAYING -> Unit
                }
}

/**
 * The grab bar under the virtual table's front edge, in the panels' look: a cream pill with a red
 * rim that is thicker underneath (the panels' hard offset shadow). The rim is a slightly bigger red
 * pill just behind and a little lower. Pinch-and-drag it to move the table (and every panel with it).
 */
private fun createMoveBar(): Entity {
    // Kit colours are sRGB (what the 2D panels draw); the 3D material wants linear values, or the
    // same colour comes out lighter and washed out next to the panels.
    fun flat(c: Color) =
        UnlitMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(Color4(srgbToLinear(c.red), srgbToLinear(c.green), srgbToLinear(c.blue), 1f)) }
    // Capsules stand along Y: lay them along X.
    val lying = Quat(Vector3(0f, 0f, 1f), (PI / 2).toFloat())
    fun pill(length: Float, radius: Float, color: Color, at: Vector3) =
        Entity().apply {
            components.set(ModelComponent(MeshResource.createCapsule(length, radius), flat(color)))
            if (components[TransformComponent::class.java] == null) components.set(TransformComponent())
            components[TransformComponent::class.java]?.apply {
                setPosition(at)
                setQuaternion(lying)
            }
        }
    val rim = MOVE_BAR_RIM_M
    val face = pill(MOVE_BAR_LENGTH_M, MOVE_BAR_RADIUS_M, Kit.Cream, Vector3.ZERO)
    // Behind the face, a rim's width bigger all round and pushed down: thicker at the bottom.
    val border =
        pill(MOVE_BAR_LENGTH_M + 2 * rim, MOVE_BAR_RADIUS_M + rim, Kit.Red, Vector3(0f, -MOVE_BAR_SHADOW_M, -MOVE_BAR_RADIUS_M * 0.6f))
    val holder = Entity().apply {
        if (components[TransformComponent::class.java] == null) components.set(TransformComponent())
        addChild(border)
        addChild(face)
    }
    // One hover area for the whole bar, on the holder, so face and rim light up together.
    val size = Vector3(MOVE_BAR_LENGTH_M + 2 * (MOVE_BAR_RADIUS_M + rim), 2 * (MOVE_BAR_RADIUS_M + rim) + MOVE_BAR_SHADOW_M, 2 * (MOVE_BAR_RADIUS_M + rim))
    holder.components.set(CollisionComponent(listOf(ShapeResource.createBox(size * 1.3f)), PhysicsMaterialResource()))
    holder.components.set(InteractableComponent())
    holder.components.set(HoverEffectComponent())
    return holder
}

private const val MOVE_BAR_LENGTH_M = 0.15f
private const val MOVE_BAR_RADIUS_M = 0.008f
/** The red rim's width around the cream face. */
private const val MOVE_BAR_RIM_M = 0.0022f
/** How much lower the rim sits: its bottom edge shows thicker, like the panels' shadow. */
private const val MOVE_BAR_SHADOW_M = 0.0025f

/** [a] brought into −π..π. */
private fun wrapAngle(a: Float): Float {
    var x = a
    while (x > PI) x -= (2 * PI).toFloat()
    while (x < -PI) x += (2 * PI).toFloat()
    return x
}

/** One sRGB channel (0..1) as linear light. */
private fun srgbToLinear(c: Float): Float =
    if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()

/**
 * The order as the ticket shows it. Its patience changes on every tick, but the ticket does not
 * show it: the same instance is handed over until something the ticket shows changes, so the
 * ticket panel skips recomposing (and redrawing) 20 times a second.
 */
@Composable
private fun ticketView(order: Order?): Order? =
    remember(order?.id, order?.built, order?.vip, order?.mistakes, order?.exit) { order }
