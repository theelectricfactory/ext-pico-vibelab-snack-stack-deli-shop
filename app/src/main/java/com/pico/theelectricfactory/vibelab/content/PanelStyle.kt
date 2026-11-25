package com.pico.theelectricfactory.vibelab.content

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import android.util.Log
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.composed
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.haptic.controllerHapticFeedback
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.layout.offset
import androidx.compose.foundation.layout.offset as offsetXY
import com.pico.spatial.ui.foundation.layout.zOffset
import com.pico.theelectricfactory.vibelab.R
import com.pico.theelectricfactory.vibelab.game.Ingredient
import com.pico.theelectricfactory.vibelab.game.Mood
import com.pico.theelectricfactory.vibelab.theme.BagelFatOne
import com.pico.theelectricfactory.vibelab.theme.Fredoka
import com.pico.theelectricfactory.vibelab.theme.TitanOne
import com.pico.theelectricfactory.vibelab.theme.Yellowtail
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/*
 * The single place the panels' look is defined — the Snack Stack UI kit (Foundations + Components).
 *
 * Kit rules: every panel is flat — cream fill, red outline, one hard offset shadow; no blur, no
 * transparency. Panels are authored at the kit's own scale, 1 dp per kit px, and rendered through
 * [KitScale] so that 1 kit px = [Kit.METERS_PER_PX] in the room. Minimum text 22 px, body 26+, hit targets
 * ≥ 96 px tall.
 *
 * Panel files hold content and nothing else: every colour, size, font and modifier chain lives here.
 */

// ---------------------------------------------------------------------------------------------
// Tokens
// ---------------------------------------------------------------------------------------------

internal object Kit {
    val Red = Color(0xFFEC3A2F)
    val RedDark = Color(0xFFB3231C)
    val Cream = Color(0xFFFFF6E8)
    val CreamDeep = Color(0xFFF7E6CB)
    val PaperLine = Color(0xFFE6CFA9)
    val Ink = Color(0xFF4A2416)
    val InkSoft = Color(0xFF8A5A44)
    val Mustard = Color(0xFFFFB833)
    /** The coin's edge and inner ring. */
    val MustardDeep = Color(0xFFE08A1E)
    /** A VIP's order card: a gold rim and a pale gold fill. */
    val Gold = Color(0xFFE5A800)
    val GoldDeep = Color(0xFFB57F00)
    val GoldCream = Color(0xFFFFF1C4)
    /** The cash register's display: bright LCD green. */
    val TillGreen = Color(0xFF5CFF6E)
    val Pickle = Color(0xFF4DB352)
    /** The shine along the goal bar's fill. */
    val PickleLight = Color(0xFF8FD889)
    val Blue = Color(0xFF2C7BE5)
    val Pink = Color(0xFFFF9EBB)
    val White = Color(0xFFFFFFFF)
    val ErrorTint = Color(0xFFFDE3E1)

    /**
     * Room scale of the kit: meters per kit px. The kit suggests ~1 mm, which reads far too large at
     * counter distance and overflows the attachment panel's size cap, so the panels are rendered at
     * less than half that. Every panel's size follows it. See [KitScale].
     */
    const val METERS_PER_PX = 0.00043f

    val PanelRadius = 28.dp
    val CardRadius = 20.dp
    val PanelBorder = 6.dp
    val CardBorder = 3.dp
    val ActiveCardBorder = 7.dp
    val HardShadow = 10.dp
    val ButtonShadow = 6.dp

    val ButtonHeight = 96.dp
    val PanelPadding = 36.dp
    val Gap = 20.dp
    val SmallGap = 10.dp
    val AwningHeight = 88.dp
    val ReceiptTeeth = 22.dp

    /** The orders panel hugs its cards: a tighter top and bottom than other panels. */
    val OrdersPanelPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 24.dp, bottom = 24.dp)

    /**
     * Every order card is this tall, whatever it shows (the patience bar or the till line once
     * served), so the orders panel keeps one size: a card that changed height would make the panel
     * grow or shrink. It hugs the content — id and price, a one-line name, the sandwich window and
     * the bar — as the kit's 400 px cards do.
     */
    val OrderCardHeight = 404.dp

    /** The shelf keeps a card's height when the queue is empty, so the panel never shrinks. */
    val OrdersShelfMinHeight = OrderCardHeight

    /** The round pause button, a touch bigger than a regular hit target. */
    val PauseButtonSize = 128.dp

    /** Settings: the − and + buttons around a volume, the On / Off tiles, the volume bars' height. */
    val StepButtonWidth = 112.dp
    val SwitchTileWidth = 140.dp
    val LevelBarsHeight = 72.dp
}

/**
 * Real depth: how far each layer floats toward the player, in kit px (× [Kit.METERS_PER_PX], so
 * 2 px = 1 mm). This departs from the kit's "every panel is flat" on purpose. Only whole blocks
 * float — a card with its contents, a badge with its text — never loose text off its own
 * background, which swims at an angle. Offsets nest: a badge on a card floats [Badge] above the card.
 */
internal object Depth {
    /** Buttons, picker tiles, the pause button: ~8 mm. */
    val Button = 16.dp

    /** A button while pressed: it sinks to ~2 mm. Disabled buttons sit flat. */
    val ButtonPressed = 4.dp

    /** Order cards: ~6 mm. */
    val Card = 12.dp

    /** Inset tiles, the sandwich window, the ticket row to add next: ~3 mm. */
    val Inset = 6.dp

    /** Badges, clock pill, coin, stamps: ~2 mm above whatever holds them. */
    val Badge = 4.dp

    /** Header titles on a coloured band: ~2 mm. */
    val Title = 4.dp
}

/** Panel widths, straight from the kit's Panels frame. */
internal object PanelWidth {
    /** Three order cards, two gaps and the side padding: 3 × 400 + 2 × 20 + 2 × 36. */
    val Orders = 1312.dp
    /**
     * Just wide enough for the widest ticket row on one line: a run of Mushroom while it is the
     * next row ("x2", "1/2", "Add ↓"), 506 px, plus the panel's padding. Longer ingredient names or
     * new row marks need it widened.
     */
    val Ticket = 580.dp
    val Cash = 540.dp
    val ShiftCard = 760.dp
    val Pause = 620.dp
    val Result = 680.dp
    val Tip = 640.dp
    /** A tutorial callout beside what it is about: a touch smaller than the tip panel. */
    val Callout = 560.dp
    /**
     * Just wide enough for the longest recipe name on one line ("Egg-stra Breakfast" in
     * [KitType.CardTitle], 355 px) plus the card's padding (2 × 20). The orders panel is three of
     * these. Longer names need it widened.
     */
    val OrderCard = 400.dp
}

/**
 * The room each attachment panel reserves (kit px), for the panel's whole life: an attachment panel
 * without a fixed size follows its content, and every resize of its window drops a frame or two
 * (the panel blinks) and can lose its anchor (a top-anchored panel jumps). Each box holds the
 * panel's largest content; [PanelFrame] lays the content out inside it and logs if it ever spills
 * over (it would be clipped). The transparent rest of a box still catches the pointer, so keep them
 * tight.
 */
internal object PanelBox {
    val Orders = DpSize(PanelWidth.Orders, 650.dp)
    /** The longest ticket: 8 rows (compact) and a two-line recipe name. */
    val Ticket = DpSize(PanelWidth.Ticket, 1100.dp)
    /** With room at the bottom for "End shift early" and its pulse, which come once the goal is met. */
    val Cash = DpSize(PanelWidth.Cash, 600.dp)
    /** Shift menu, pause, result, leave or settings: the largest of them. */
    val Center = DpSize(PanelWidth.ShiftCard, 1500.dp)
    val Tip = DpSize(PanelWidth.Tip, 700.dp)
    /** A callout, its pointer and its nudge toward what it points at. */
    val Callout = DpSize(PanelWidth.Callout + CalloutMotion.POINTER + CalloutMotion.NUDGE * 2 + 24.dp, 640.dp)
    val TableChoice = DpSize(760.dp, 900.dp)
    /** The sticker with room for its pop overshoot. */
    val Sticker = DpSize(760.dp, 280.dp)
    val PauseButton = DpSize(Kit.PauseButtonSize + 24.dp, Kit.PauseButtonSize + 24.dp)
    /** One order card, flying in or away. */
    val OrderCard = DpSize(PanelWidth.OrderCard + 16.dp, Kit.OrderCardHeight + 30.dp)
    val TillScreen = DpSize(220.dp, 48.dp)
    /** The tutorial's arrow, with room for its bob. */
    val Arrow = DpSize(CalloutMotion.ARROW_WIDTH + 24.dp, CalloutMotion.ARROW_HEIGHT + CalloutMotion.ARROW_BOB + 24.dp)
}

/** The kit's type scale (Foundations › Type). */
internal object KitType {
    val Display = TextStyle(fontFamily = TitanOne, fontSize = 96.sp, lineHeight = 100.sp)
    val Heading = TextStyle(fontFamily = TitanOne, fontSize = 56.sp, lineHeight = 62.sp)
    val Money = TextStyle(fontFamily = TitanOne, fontSize = 64.sp, lineHeight = 68.sp)
    val Title = TextStyle(fontFamily = TitanOne, fontSize = 40.sp, lineHeight = 46.sp)
    val CardTitle = TextStyle(fontFamily = TitanOne, fontSize = 34.sp, lineHeight = 40.sp)
    val Button = TextStyle(fontFamily = TitanOne, fontSize = 32.sp, letterSpacing = 1.sp)
    val Script = TextStyle(fontFamily = Yellowtail, fontSize = 48.sp, lineHeight = 54.sp)
    val Row = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.Bold, fontSize = 30.sp)
    val Semi = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
    val Body = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.Medium, fontSize = 26.sp)
    /** Tutorial tips: a size up from [Body], so they read at a glance. */
    val Tip = TextStyle(fontFamily = Fredoka, fontWeight = FontWeight.Medium, fontSize = 32.sp, lineHeight = 40.sp)
    val Kicker =
        TextStyle(
            fontFamily = Fredoka,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            letterSpacing = 1.5.sp,
        )
    val Sticker = TextStyle(fontFamily = BagelFatOne, fontSize = 64.sp, lineHeight = 70.sp)
}

// ---------------------------------------------------------------------------------------------
// Text
// ---------------------------------------------------------------------------------------------

internal enum class Tone {
    INK,
    SOFT,
    RED,
    GREEN,
    WHITE,
    MUSTARD;

    val color: Color
        get() =
            when (this) {
                INK -> Kit.Ink
                SOFT -> Kit.InkSoft
                RED -> Kit.Red
                GREEN -> Kit.Pickle
                WHITE -> Kit.White
                MUSTARD -> Kit.Mustard
            }
}

@Composable
internal fun KitText(
    text: String,
    style: TextStyle,
    tone: Tone = Tone.INK,
    modifier: Modifier = Modifier,
    caps: Boolean = false,
    center: Boolean = false,
    maxLines: Int = 2,
) {
    Text(
        text = if (caps) text.uppercase() else text,
        modifier = modifier,
        color = tone.color,
        style = style,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

// ---------------------------------------------------------------------------------------------
// Panels
// ---------------------------------------------------------------------------------------------

/** What sits on top of a [DeliPanel]. */
internal sealed interface PanelHeader {
    /** No header: plain paper. */
    data object None : PanelHeader

    /** The red-and-white deli awning. */
    data object Awning : PanelHeader

    /** A red band with a small kicker line and a title (receipts: "Shift complete!"). */
    data class RedBand(val kicker: String, val title: String) : PanelHeader

    /** The same band in ink brown ("Shift over"). */
    data class DarkBand(val kicker: String, val title: String) : PanelHeader

    /** The same band in gold: a VIP's ticket. */
    data class GoldBand(val kicker: String, val title: String) : PanelHeader
}

/**
 * The paper surface every panel is built on: cream fill, red outline and one hard offset shadow.
 * A [receipt] panel trades its bottom edge for torn teeth instead. [gold]: a VIP's paper — gold
 * cream, gold outline and shadow (pair it with [PanelHeader.GoldBand]).
 */
@Composable
internal fun DeliPanel(
    width: Dp,
    header: PanelHeader = PanelHeader.None,
    receipt: Boolean = false,
    gold: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(Kit.PanelPadding),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape =
        if (receipt) RoundedCornerShape(topStart = Kit.PanelRadius, topEnd = Kit.PanelRadius)
        else RoundedCornerShape(Kit.PanelRadius)
    Column(modifier = Modifier.width(width).padding(bottom = Kit.HardShadow)) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .hardShadow(
                        when {
                            gold -> Kit.GoldDeep
                            receipt -> Kit.PaperLine
                            else -> Kit.RedDark
                        },
                        Kit.HardShadow,
                        Kit.PanelRadius,
                    )
                    .clip(shape)
                    .background(if (gold) Kit.GoldCream else Kit.Cream)
                    .then(if (receipt) Modifier else Modifier.border(Kit.PanelBorder, if (gold) Kit.Gold else Kit.Red, shape))
        ) {
            when (header) {
                PanelHeader.None -> Unit
                PanelHeader.Awning -> Awning()
                is PanelHeader.RedBand -> Band(header.kicker, header.title, Kit.Red)
                is PanelHeader.DarkBand -> Band(header.kicker, header.title, Kit.Ink)
                is PanelHeader.GoldBand -> Band(header.kicker, header.title, Kit.GoldDeep)
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(Kit.Gap),
                content = content,
            )
        }
        if (receipt) ReceiptTeeth(if (gold) Kit.GoldCream else Kit.Cream)
    }
}

private fun Modifier.hardShadow(color: Color, offset: Dp, radius: Dp) = drawBehind {
    drawRoundRect(
        color = color,
        topLeft = Offset(0f, offset.toPx()),
        size = size,
        cornerRadius = CornerRadius(radius.toPx()),
    )
}

/** Red-and-white stripes with a scalloped bottom edge. */
@Composable
private fun Awning() {
    Canvas(modifier = Modifier.fillMaxWidth().height(Kit.AwningHeight)) {
        val stripes = (size.width / 60.dp.toPx()).toInt().coerceAtLeast(6)
        val w = size.width / stripes
        val r = w / 2f
        val body = size.height - r
        for (i in 0 until stripes) {
            val c = if (i % 2 == 0) Kit.Red else Kit.White
            drawRect(c, topLeft = Offset(i * w, 0f), size = Size(w, body))
            drawCircle(c, radius = r, center = Offset(i * w + r, body))
        }
    }
}

@Composable
private fun Band(kicker: String, title: String, color: Color) {
    Column(
        // The panel's own side padding, so a long title wraps before it reaches the edge.
        modifier = Modifier.fillMaxWidth().background(color).padding(horizontal = Kit.PanelPadding, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.offset(z = Depth.Title),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Centred even when a long title wraps onto two lines.
            KitText(kicker, KitType.Kicker, Tone.WHITE, caps = true, center = true)
            KitText(title, KitType.Heading, Tone.WHITE, center = true)
        }
    }
}

/** The torn edge of a till receipt. */
@Composable
private fun ReceiptTeeth(paper: Color) {
    Canvas(modifier = Modifier.fillMaxWidth().height(Kit.ReceiptTeeth)) {
        val teeth = (size.width / 28.dp.toPx()).toInt().coerceAtLeast(8)
        val w = size.width / teeth
        val path = Path().apply {
            moveTo(0f, 0f)
            for (i in 0 until teeth) {
                lineTo(i * w + w / 2f, size.height)
                lineTo((i + 1) * w, 0f)
            }
            close()
        }
        drawPath(path, paper)
    }
}

/** A thin dashed rule between receipt lines. */
@Composable
internal fun DashedDivider() {
    Canvas(modifier = Modifier.fillMaxWidth().height(4.dp)) {
        drawLine(
            color = Kit.PaperLine,
            start = Offset(0f, size.height / 2),
            end = Offset(size.width, size.height / 2),
            strokeWidth = 3.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
        )
    }
}

/** A sunken tile on the paper: shift card stats, sandwich windows. */
@Composable
internal fun InsetTile(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .offset(z = Depth.Inset)
                .clip(RoundedCornerShape(Kit.CardRadius))
                .background(Kit.CreamDeep)
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

// ---------------------------------------------------------------------------------------------
// Order card
// ---------------------------------------------------------------------------------------------

/** Outline of an order card, per the kit's Order Card states. */
internal enum class CardOutline {
    NORMAL,
    ACTIVE,
    DANGER,
    FADED,
    SERVED,
}

/**
 * [gold]: a VIP's card — pale gold where the card is cream, a gold rim where it is the plain paper
 * line, and a gold shadow; the outline's state (1st, danger, served) still shows on top.
 */
@Composable
internal fun OrderCardFrame(
    outline: CardOutline,
    modifier: Modifier = Modifier,
    beckon: Boolean = false,
    gold: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Kit.CardRadius)
    val cream = if (gold) Kit.GoldCream else Kit.Cream
    val line = if (gold) Kit.Gold else Kit.PaperLine
    val (border, width, fill) =
        when (outline) {
            CardOutline.NORMAL -> Triple(line, if (gold) Kit.ActiveCardBorder else Kit.CardBorder, cream)
            CardOutline.ACTIVE -> Triple(Kit.Red, Kit.ActiveCardBorder, cream)
            CardOutline.DANGER -> Triple(Kit.Red, Kit.CardBorder, Kit.ErrorTint)
            CardOutline.FADED -> Triple(Kit.PaperLine, Kit.CardBorder, Kit.Cream)
            CardOutline.SERVED -> Triple(Kit.Pickle, Kit.ActiveCardBorder, cream)
        }
    Column(
        modifier =
            modifier
                .beckon(beckon, Kit.CardRadius)
                .width(PanelWidth.OrderCard)
                .height(Kit.OrderCardHeight)
                .offset(z = Depth.Card)
                .hardShadow(if (gold) Kit.GoldDeep else Kit.PaperLine, 6.dp, Kit.CardRadius)
                .clip(shape)
                .background(fill)
                .border(width, border, shape)
                .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** The empty place of a card that is flying in or away: exactly a card's size. */
@Composable
internal fun OrderCardSpace() {
    Spacer(Modifier.size(PanelWidth.OrderCard, Kit.OrderCardHeight))
}

/** Pushes what follows to the bottom of a fixed-height card ([Kit.OrderCardHeight]). */
@Composable
internal fun ColumnScope.PushDown() {
    Spacer(Modifier.weight(1f))
}

internal enum class BadgeKind {
    RED,
    MUSTARD,
    INK,
    GREEN,
    /** A VIP's mark. */
    GOLD,
}

@Composable
internal fun Badge(text: String, kind: BadgeKind) {
    when (kind) {
        BadgeKind.GOLD -> Pill(text, Kit.GoldDeep, Tone.WHITE)
        BadgeKind.RED -> Pill(text, Kit.Red, Tone.WHITE)
        BadgeKind.MUSTARD -> Pill(text, Kit.Mustard, Tone.INK)
        BadgeKind.INK -> Pill(text, Kit.Ink, Tone.WHITE)
        BadgeKind.GREEN -> Pill(text, Kit.Pickle, Tone.WHITE)
    }
}

@Composable
private fun Pill(text: String, fill: Color, tone: Tone) {
    Box(
        modifier =
            Modifier.offset(z = Depth.Badge)
                .clip(RoundedCornerShape(50))
                .background(fill)
                .padding(horizontal = 14.dp, vertical = 4.dp)
    ) {
        KitText(text, KitType.Kicker, tone, caps = true)
    }
}

/** Stamps slap on at a random angle within ±this, like the stickers. */
private const val STAMP_TILT_DEG = 15f

/**
 * The 'Walked out!' / 'Served!' stamp across an order card's sandwich, tilted by a random angle that
 * is fixed per [seed] (the order id), so it does not change on every recomposition.
 *
 * Same rule as the stickers: the stamp floats in z, so it is composed as its own layer sized to the
 * *unrotated* stamp — rotating the content inside that layer clips its corners. The tilt therefore
 * comes first in the chain and turns the layer itself; the stamp inside stays straight.
 */
@Composable
internal fun Stamp(text: String, good: Boolean, seed: Int) {
    val tilt = remember(seed) { Random(seed).nextFloat() * 2f * STAMP_TILT_DEG - STAMP_TILT_DEG }
    Box(
        modifier =
            Modifier.rotate(tilt)
                .offset(z = Depth.Badge)
                .clip(RoundedCornerShape(50))
                .background(if (good) Kit.Pickle else Kit.Red)
                .border(4.dp, Kit.White, RoundedCornerShape(50))
                .padding(horizontal = 24.dp, vertical = 8.dp)
    ) {
        KitText(text, KitType.Title, Tone.WHITE)
    }
}

/** The end-of-shift rubber stamp's tilt (the kit's "PAID" / "SHORT"). */
private const val RUBBER_STAMP_TILT_DEG = -12f

/**
 * The kit's end-of-shift rubber stamp ("PAID" / "SHORT"): no fill, a thick rounded outline and the
 * word in the same ink, tilted, slapped over the end of the star rating. Tilt first in the chain,
 * as for [Stamp].
 */
@Composable
internal fun RubberStamp(text: String, good: Boolean) {
    val color = if (good) Kit.Pickle else Kit.Red
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier =
            Modifier.rotate(RUBBER_STAMP_TILT_DEG)
                .offset(z = Depth.Badge)
                .border(6.dp, color, shape)
                .padding(horizontal = 24.dp, vertical = 8.dp)
    ) {
        KitText(text, KitType.Title, if (good) Tone.GREEN else Tone.RED, caps = true)
    }
}

/**
 * The star rating with the end-of-shift [RubberStamp] over its right end, centred across the
 * panel. [stampShift] is how far right of the stars' centre the stamp's centre sits (kit px).
 */
@Composable
internal fun StampedStars(stars: Float, stamp: String, good: Boolean, stampShift: Dp) {
    Box(modifier = FullWidth, contentAlignment = Alignment.Center) {
        StarRating(stars, starSize = StarSize.Result)
        Box(modifier = Modifier.align(Alignment.Center).offsetXY(x = stampShift, y = (-6).dp)) {
            RubberStamp(stamp, good)
        }
    }
}

/** The kit's pink "Short of the goal" notice: a frowning face, a bold line and a detail line. */
@Composable
internal fun BadNews(title: String, detail: String) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier =
            FullWidth.clip(shape)
                .background(Kit.ErrorTint)
                .border(3.dp, Kit.Red, shape)
                .padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MoodFace(Mood.GRUMPY, 56.dp)
        Column {
            KitText(title, KitType.Row, Tone.RED)
            KitText(detail, KitType.Body)
        }
    }
}

/** A [Stamp] centred over whatever it shares a Box with. */
@Composable
internal fun BoxScope.CenteredStamp(text: String, good: Boolean, seed: Int) {
    Box(modifier = Modifier.align(Alignment.Center)) { Stamp(text, good, seed) }
}

// ---------------------------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------------------------

internal enum class ButtonKind {
    PRIMARY,
    OUTLINE,
}

/**
 * The real depth of a tappable thing: it floats [Depth.Button] off the panel and sinks toward it
 * while pressed. Read inside `zOffset { }`, so the animation never recomposes the button.
 */
@Composable
private fun rememberPressLift(interaction: MutableInteractionSource, enabled: Boolean): State<Dp> {
    val pressed by interaction.collectIsPressedAsState()
    return animateDpAsState(
        targetValue =
            when {
                !enabled -> 0.dp
                pressed -> Depth.ButtonPressed
                else -> Depth.Button
            },
        animationSpec = tween(120),
        label = "lift",
    )
}

/**
 * Every tappable thing on a panel. It floats off the paper in z and sinks while pressed (see
 * [rememberPressLift]); the hard shadow moves with it as its bottom edge. Hover is the system's
 * [spatialHoverEffect] (composited outside the app, so every interactor triggers it); the controller
 * rumbles on press.
 */
/** What every button plays when tapped (the click sound, which follows the music); DeliStage provides it. */
internal val LocalClickSound = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun DeliButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PRIMARY,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val click = LocalClickSound.current
    val lift = rememberPressLift(interaction, enabled)
    val shape = RoundedCornerShape(50)
    val (fill, shadow, label) =
        when {
            !enabled -> Triple(Kit.PaperLine, Kit.PaperLine, Tone.SOFT)
            kind == ButtonKind.PRIMARY -> Triple(Kit.Red, Kit.RedDark, Tone.WHITE)
            else -> Triple(Kit.Cream, Kit.RedDark, Tone.RED)
        }
    Box(
        modifier =
            modifier
                .heightIn(min = Kit.ButtonHeight)
                .padding(bottom = Kit.ButtonShadow)
                .zOffset { lift.value.toPx() }
                .hardShadow(shadow, Kit.ButtonShadow, 999.dp)
                .clip(shape)
                .background(fill)
                .then(if (kind == ButtonKind.OUTLINE && enabled) Modifier.border(4.dp, Kit.Red, shape) else Modifier)
                .spatialHoverEffect()
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = { click(); onClick() },
                )
                .controllerHapticFeedback(interactionSource = interaction)
                .padding(horizontal = 32.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        KitText(text, KitType.Button, label, caps = true, center = true)
    }
}

/**
 * A primary button, the panel's whole width, that calls for attention: it breathes and blinks a
 * mustard ring, like what the tutorial waits on ([beckon]). The takings panel's "End shift early".
 */
@Composable
internal fun PulsingButton(text: String, onClick: () -> Unit) {
    DeliButton(text, onClick, FullWidth.beckon(active = true, radius = Kit.ButtonHeight / 2))
}

/** A compact selectable tile: the shift picker's buttons. */
@Composable
internal fun PickerTile(
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val click = LocalClickSound.current
    val lift = rememberPressLift(interaction, enabled)
    val shape = RoundedCornerShape(Kit.CardRadius)
    Column(
        modifier =
            modifier
                .heightIn(min = Kit.ButtonHeight)
                .zOffset { lift.value.toPx() }
                .clip(shape)
                .background(if (selected) Kit.Cream else Kit.CreamDeep)
                .border(if (selected) 5.dp else 2.dp, if (selected) Kit.Red else Kit.PaperLine, shape)
                .spatialHoverEffect()
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = { click(); onClick() },
                )
                .controllerHapticFeedback(interactionSource = interaction)
                .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        content = content,
    )
}

/**
 * An on/off choice (Settings' music): two picker tiles side by side, the chosen one raised in
 * cream with the red rim.
 */
@Composable
internal fun OnOffSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalUiText.current
    ChoiceSwitch(listOf(t.on, t.off), selected = if (on) 0 else 1, onSelect = { onChange(it == 0) })
}

/**
 * One of a few [labels] (Settings' on/off, language): picker tiles side by side, the chosen one
 * raised in cream with the red rim. [fill]: the tiles share the row's whole width instead of
 * each being [Kit.SwitchTileWidth] wide.
 */
@Composable
internal fun ChoiceSwitch(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, fill: Boolean = false) {
    GapRow(if (fill) FullWidth else Modifier) {
        labels.forEachIndexed { i, label ->
            PickerTile(
                selected = i == selected,
                enabled = true,
                onClick = { onSelect(i) },
                modifier = if (fill) share() else Modifier.width(Kit.SwitchTileWidth),
            ) {
                KitText(label, KitType.Title, if (i == selected) Tone.INK else Tone.SOFT)
            }
        }
    }
}

/**
 * A level in [steps] steps (Settings' volumes): a minus and a plus button around a row of bars
 * that grow taller toward loud, the ones up to [level] filled in red. Disabled, it greys out.
 */
@Composable
internal fun VolumeStepper(
    level: Int,
    steps: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    min: Int = 0,
    enabled: Boolean = true,
    bars: Int = steps,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Kit.Gap), verticalAlignment = Alignment.CenterVertically) {
        DeliButton("-", { onChange(level - 1) }, Modifier.width(Kit.StepButtonWidth), kind = ButtonKind.OUTLINE, enabled = enabled && level > min)
        Canvas(modifier = Modifier.weight(1f).height(Kit.LevelBarsHeight)) {
            val gap = Kit.SmallGap.toPx()
            val w = (size.width - gap * (bars - 1)) / bars
            val r = CornerRadius(w * 0.25f)
            val rim = 3.dp.toPx()
            val on = if (enabled) Kit.Red else Kit.PaperLine
            for (i in 0 until bars) {
                val h = size.height * (0.35f + 0.65f * (i + 1) / bars)
                val topLeft = Offset(i * (w + gap), size.height - h)
                // How much of this bar is filled: more steps than bars fill a bar in parts.
                val fill = (level.toFloat() * bars / steps - i).coerceIn(0f, 1f)
                if (fill < 1f) {
                    drawRoundRect(Kit.CreamDeep, topLeft, Size(w, h), r)
                    drawRoundRect(Kit.PaperLine, topLeft, Size(w, h), r, style = Stroke(rim))
                }
                if (fill > 0f) {
                    clipRect(topLeft.x, topLeft.y, topLeft.x + w * fill, size.height) {
                        drawRoundRect(on, topLeft, Size(w, h), r)
                    }
                }
            }
        }
        DeliButton("+", { onChange(level + 1) }, Modifier.width(Kit.StepButtonWidth), kind = ButtonKind.OUTLINE, enabled = enabled && level < steps)
    }
}

/** The round pause button that sits on the counter. */
@Composable
internal fun PauseButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val click = LocalClickSound.current
    val lift = rememberPressLift(interaction, enabled = true)
    Box(
        modifier =
            Modifier.padding(bottom = Kit.ButtonShadow)
                .size(Kit.PauseButtonSize)
                .zOffset { lift.value.toPx() }
                .hardShadow(Kit.RedDark, Kit.ButtonShadow, 999.dp)
                .clip(CircleShape)
                .background(Kit.Cream)
                .border(5.dp, Kit.Red, CircleShape)
                .spatialHoverEffect()
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = { click(); onClick() },
                )
                .controllerHapticFeedback(interactionSource = interaction),
        contentAlignment = Alignment.Center,
    ) {
        PauseGlyph(Kit.Red, 54.dp)
    }
}

/** Two bars inside a ring — the Paused panel's heading icon. */
@Composable
internal fun PauseGlyph(color: Color = Kit.Red, size: Dp = 64.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val bar = this.size.width * 0.14f
        val h = this.size.height * 0.42f
        val top = (this.size.height - h) / 2
        drawRoundRect(color, Offset(this.size.width * 0.32f, top), Size(bar, h), CornerRadius(bar / 2))
        drawRoundRect(color, Offset(this.size.width * 0.54f, top), Size(bar, h), CornerRadius(bar / 2))
        drawCircle(color, radius = this.size.minDimension / 2 - 3.dp.toPx(), style = Stroke(4.dp.toPx()))
    }
}

// ---------------------------------------------------------------------------------------------
// Bars, faces, stars, clock
// ---------------------------------------------------------------------------------------------

private fun Mood.color() =
    when (this) {
        Mood.HAPPY -> Kit.Pickle
        Mood.UNEASY -> Kit.Mustard
        Mood.GRUMPY -> Kit.Red
    }

/** A little face in the bar's colour: smile, flat, frown. */
@Composable
internal fun MoodFace(mood: Mood, size: Dp = 32.dp) {
    Canvas(modifier = Modifier.size(size)) { drawFace(mood) }
}

private fun DrawScope.drawFace(mood: Mood) {
    val r = size.minDimension / 2
    val stroke = r * 0.16f
    drawCircle(mood.color(), r)
    drawCircle(Kit.Ink, r - stroke / 2, style = Stroke(stroke))
    val eyeY = r * 0.8f
    drawCircle(Kit.Ink, r * 0.12f, Offset(r * 0.68f, eyeY))
    drawCircle(Kit.Ink, r * 0.12f, Offset(r * 1.32f, eyeY))
    val y = r * 1.3f
    val bend =
        when (mood) {
            Mood.HAPPY -> r * 0.25f
            Mood.UNEASY -> 0f
            Mood.GRUMPY -> -r * 0.25f
        }
    val mouth = Path().apply {
        moveTo(r * 0.6f, y)
        quadraticTo(r, y + bend * 2, r * 1.4f, y)
    }
    drawPath(mouth, Kit.Ink, style = Stroke(stroke, cap = StrokeCap.Round))
}

/** An order's patience: face plus a draining track. */
@Composable
internal fun PatienceBar(fraction: Float, mood: Mood, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MoodFace(mood)
        Spacer(Modifier.width(10.dp))
        Track(fraction, mood.color(), Modifier.weight(1f))
    }
}

/**
 * The till's goal bar, as in the kit's takings panel: a tall cream track with a paper-line rim, the
 * green fill with a lighter shine along its top.
 */
@Composable
internal fun GoalBar(fraction: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxWidth().height(30.dp)) {
        val r = CornerRadius(size.height / 2)
        val rim = 3.dp.toPx()
        drawRoundRect(Kit.CreamDeep, cornerRadius = r)
        val w = size.width * fraction.coerceIn(0f, 1f)
        if (w > 0f) {
            val fill = Size(maxOf(w, size.height), size.height)
            drawRoundRect(Kit.Pickle, size = fill, cornerRadius = r)
            // The shine: a lighter band along the top of the fill.
            val inset = size.height * 0.22f
            drawRoundRect(
                Kit.PickleLight,
                topLeft = Offset(inset, size.height * 0.16f),
                size = Size((fill.width - 2 * inset).coerceAtLeast(0f), size.height * 0.24f),
                cornerRadius = CornerRadius(size.height * 0.12f),
            )
        }
        drawRoundRect(Kit.PaperLine, cornerRadius = r, style = Stroke(rim))
    }
}

@Composable
private fun Track(fraction: Float, color: Color, modifier: Modifier) {
    Canvas(modifier = modifier.height(18.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(Kit.CreamDeep, cornerRadius = r)
        val w = size.width * fraction.coerceIn(0f, 1f)
        if (w > 0f) drawRoundRect(color, size = Size(maxOf(w, size.height), size.height), cornerRadius = r)
    }
}

internal object StarSize {
    val Picker = 22.dp
    val Tile = 40.dp
    val Cash = 52.dp
    val Result = 80.dp
}

/** How a lost (half) star leaves: it drops a little and fades out. */
private object StarLossMotion {
    const val MS = 550
    /** Drop, as a fraction of the star's size. */
    const val DROP = 0.8f
}

/**
 * Three stars, filled in halves: [value] in 0…3. When [value] goes down, the part that was lost
 * drops a little and fades away.
 */
@Composable
internal fun StarRating(value: Float, starSize: Dp = 44.dp) {
    // The value before the last loss, and the loss animation's progress.
    var lostFrom by remember { mutableFloatStateOf(value) }
    var previous by remember { mutableFloatStateOf(value) }
    val loss = remember { Animatable(1f) }
    if (value < previous) lostFrom = previous
    previous = value
    LaunchedEffect(lostFrom) {
        if (lostFrom <= value) return@LaunchedEffect
        loss.snapTo(0f)
        loss.animateTo(1f, tween(StarLossMotion.MS))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(starSize / 6)) {
        for (i in 0 until 3) {
            val fill = (value - i).coerceIn(0f, 1f)
            val was = (lostFrom - i).coerceIn(0f, 1f)
            Canvas(modifier = Modifier.size(starSize)) {
                drawStar(fill)
                val k = loss.value
                if (was > fill && k < 1f) {
                    translate(top = size.height * StarLossMotion.DROP * k) { drawStarPiece(fill, was, 1f - k) }
                }
            }
        }
    }
}

/** The filled part of a star between [from] and [to] (0…1, left to right), at [alpha]. */
private fun DrawScope.drawStarPiece(from: Float, to: Float, alpha: Float) {
    val path = starPath()
    clipRect(left = size.width * from, right = size.width * to) {
        drawPath(path, Kit.Mustard, alpha = alpha)
        drawPath(path, Kit.Ink, alpha = alpha, style = Stroke(size.minDimension * 0.06f))
    }
}

private fun DrawScope.starPath(): Path {
    val c = Offset(size.width / 2, size.height / 2 + size.height * 0.04f)
    val outer = size.minDimension / 2
    val inner = outer * 0.48f
    return Path().apply {
        for (k in 0 until 10) {
            val r = if (k % 2 == 0) outer else inner
            val a = -PI / 2 + k * PI / 5
            val p = Offset(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat())
            if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }
}

private fun DrawScope.drawStar(fill: Float) {
    val path = starPath()
    drawPath(path, Kit.CreamDeep)
    if (fill > 0f) clipRect(right = size.width * fill) { drawPath(path, Kit.Mustard) }
    drawPath(path, if (fill > 0f) Kit.Ink else Kit.PaperLine, style = Stroke(size.minDimension * 0.06f))
}

/** The dark clock pill; it turns red in the last seconds. */
@Composable
internal fun ClockPill(text: String, urgent: Boolean) {
    Row(
        modifier =
            Modifier.offset(z = Depth.Badge)
                .clip(RoundedCornerShape(50))
                .background(if (urgent) Kit.Red else Kit.Ink)
                .padding(start = 20.dp, end = 26.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Stopwatch(if (urgent) Kit.Red else Kit.Ink)
        Spacer(Modifier.width(12.dp))
        KitText(text, KitType.Title, Tone.WHITE)
    }
}

/** A white stopwatch (button on top, hands in [hands]' colour): the clock pill's icon. */
@Composable
private fun Stopwatch(hands: Color) {
    Canvas(modifier = Modifier.size(32.dp)) {
        val w = size.width
        val c = Offset(w / 2, w * 0.56f)
        val r = w * 0.42f
        // The crown and its stem.
        drawRoundRect(Kit.White, topLeft = Offset(w * 0.36f, 0f), size = Size(w * 0.28f, w * 0.12f), cornerRadius = CornerRadius(w * 0.05f))
        drawRect(Kit.White, topLeft = Offset(w * 0.45f, w * 0.08f), size = Size(w * 0.1f, w * 0.1f))
        drawCircle(Kit.White, r, c)
        val stroke = w * 0.09f
        drawLine(hands, c, Offset(c.x, c.y - r * 0.62f), stroke, StrokeCap.Round)
        drawLine(hands, c, Offset(c.x + r * 0.45f, c.y + r * 0.2f), stroke, StrokeCap.Round)
    }
}

/**
 * The gold £ coin beside the till total and the shift goal, as in the kit: a gold face with an
 * inner ring and a shine, an ink rim, and a darker edge showing underneath.
 */
@Composable
internal fun Coin(size: Dp = 48.dp) {
    Box(modifier = Modifier.offset(z = Depth.Badge).size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val d = this.size.minDimension
            val rim = d * 0.05f
            val r = d * 0.43f
            val face = Offset(d / 2, d * 0.46f)
            // The coin's edge, a little lower: its thickness.
            drawCircle(Kit.MustardDeep, r, face + Offset(0f, d * 0.07f))
            drawCircle(Kit.Ink, r, face + Offset(0f, d * 0.07f), style = Stroke(rim))
            drawCircle(Kit.Mustard, r, face)
            drawCircle(Kit.MustardDeep, r * 0.68f, face, style = Stroke(rim * 0.9f))
            drawCircle(Kit.Ink, r, face, style = Stroke(rim))
            // The shine: a short white arc up and to the left.
            drawArc(
                Kit.White,
                startAngle = 200f,
                sweepAngle = 50f,
                useCenter = false,
                topLeft = Offset(face.x - r * 0.8f, face.y - r * 0.8f),
                size = Size(r * 1.6f, r * 1.6f),
                style = Stroke(rim * 1.1f, cap = StrokeCap.Round),
            )
        }
        Box(modifier = Modifier.padding(bottom = size * 0.08f)) {
            KitText("£", if (size >= 64.dp) KitType.Title else KitType.Row, Tone.INK)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Ingredients and sandwiches
// ---------------------------------------------------------------------------------------------

/** The kit's ingredient icons, cut from Components › Ingredient Icon. Full colour, never tinted. */
@Composable
internal fun IngredientIcon(ingredient: Ingredient, size: Dp = 48.dp, dimmed: Boolean = false) {
    val res = ingredient.iconRes()
    if (res == null) {
        BreadIcon(size, dimmed)
        return
    }
    Icon(
        painter = painterResource(res),
        contentDescription = LocalUiText.current.ingredient(ingredient),
        modifier = Modifier.size(size),
        tint = if (dimmed) Kit.White.copy(alpha = 0.55f) else Color.Unspecified,
    )
}

/**
 * A slice of bread in the kit's icon style (flat fill, ink outline). The kit has no bread icon, so
 * it is drawn here.
 */
@Composable
private fun BreadIcon(size: Dp, dimmed: Boolean) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = size.toPx() * 0.06f
        val w = this.size.width * 0.78f
        val h = this.size.height * 0.74f
        val left = (this.size.width - w) / 2
        val top = (this.size.height - h) / 2 + h * 0.04f
        val crown = h * 0.34f
        // A loaf slice: a rounded crown over a squarer body.
        val slice =
            Path().apply {
                moveTo(left + w * 0.1f, top + h)
                lineTo(left + w * 0.1f, top + crown)
                cubicTo(left - w * 0.06f, top + crown * 0.2f, left + w * 0.18f, top, left + w / 2, top)
                cubicTo(left + w * 0.82f, top, left + w * 1.06f, top + crown * 0.2f, left + w * 0.9f, top + crown)
                lineTo(left + w * 0.9f, top + h)
                close()
            }
        val crust = if (dimmed) Color(0xFFE9C9A0) else Color(0xFFD08A3E)
        val crumb = if (dimmed) Color(0xFFFBF1E2) else Color(0xFFF7DDAA)
        drawPath(slice, crust)
        val inset = stroke * 1.6f
        val inner =
            Path().apply {
                moveTo(left + w * 0.1f + inset, top + h - inset)
                lineTo(left + w * 0.1f + inset, top + crown + inset * 0.3f)
                cubicTo(
                    left + w * 0.02f + inset, top + crown * 0.3f + inset,
                    left + w * 0.22f, top + inset,
                    left + w / 2, top + inset,
                )
                cubicTo(
                    left + w * 0.78f, top + inset,
                    left + w * 0.98f - inset, top + crown * 0.3f + inset,
                    left + w * 0.9f - inset, top + crown + inset * 0.3f,
                )
                lineTo(left + w * 0.9f - inset, top + h - inset)
                close()
            }
        drawPath(inner, crumb)
        drawPath(slice, Kit.Ink, style = Stroke(stroke, join = StrokeJoin.Round))
    }
}

/**
 * Null for bread (drawn by [BreadIcon]). The third-row ingredients, missing from the kit, are vector
 * drawables drawn in its icons' style (`res/drawable/ing_*.xml`).
 */
private fun Ingredient.iconRes(): Int? =
    when (this) {
        Ingredient.BREAD -> null
        Ingredient.PEPPER -> R.drawable.ing_pepper
        Ingredient.PINEAPPLE -> R.drawable.ing_pineapple
        Ingredient.ANCHOVIES -> R.drawable.ing_anchovies
        Ingredient.MUSHROOM -> R.drawable.ing_mushroom
        Ingredient.KIWI -> R.drawable.ing_kiwi
        Ingredient.CUCUMBER -> R.drawable.ing_cucumber
        Ingredient.HAM -> R.drawable.ing_ham
        Ingredient.SALAMI -> R.drawable.ing_salami
        Ingredient.BACON -> R.drawable.ing_bacon
        Ingredient.CHICKEN -> R.drawable.ing_chicken
        Ingredient.PATTY -> R.drawable.ing_patty
        Ingredient.EGG -> R.drawable.ing_egg
        Ingredient.CHEESE -> R.drawable.ing_cheese
        Ingredient.LETTUCE -> R.drawable.ing_lettuce
        Ingredient.TOMATO -> R.drawable.ing_tomato
        Ingredient.ONION -> R.drawable.ing_onion
        Ingredient.PICKLES -> R.drawable.ing_pickles
        Ingredient.AVOCADO -> R.drawable.ing_avocado
        Ingredient.MAYO -> R.drawable.ing_mayo
        Ingredient.MUSTARD -> R.drawable.ing_mustard
        Ingredient.KETCHUP -> R.drawable.ing_ketchup
        Ingredient.BBQ -> R.drawable.ing_bbq
    }

// ---------------------------------------------------------------------------------------------
// Ticket rows
// ---------------------------------------------------------------------------------------------

internal enum class RowState {
    DONE,
    NEXT,
    PENDING,
    WRONG,
}

/**
 * One line of the recipe ticket: number, icon, name and its state mark. [count] > 1 is a run of
 * the same filling ("x2"); [done] of them are on. [compact] slims the row for long tickets.
 * [gold]: a VIP's ticket — its red marks (number, "x2", the next-row label) turn gold; a wrong
 * filling still shows red.
 */
@Composable
internal fun TicketRow(
    index: Int,
    ingredient: Ingredient,
    state: RowState,
    nextLabel: String,
    count: Int = 1,
    done: Int = 0,
    compact: Boolean = false,
    beckon: Boolean = false,
    gold: Boolean = false,
) {
    val shape = RoundedCornerShape(16.dp)
    val mark = if (gold) Kit.GoldDeep else Kit.Red
    val markBadge = if (gold) BadgeKind.GOLD else BadgeKind.RED
    val (fill, border) =
        when (state) {
            RowState.NEXT -> Kit.Mustard.copy(alpha = 0.22f) to Kit.Mustard
            RowState.WRONG -> Kit.ErrorTint to Kit.Red
            else -> Color.Transparent to Color.Transparent
        }
    // Only the row with its own background floats: the one to add next lifts off the ticket.
    val lift by
        animateDpAsState(
            if (state == RowState.NEXT || state == RowState.WRONG) Depth.Inset else 0.dp,
            animationSpec = tween(200),
            label = "rowLift",
        )
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .zOffset { lift.toPx() }
                .beckon(beckon, 16.dp)
                .clip(shape)
                .background(fill)
                .border(3.dp, border, shape)
                .padding(horizontal = 14.dp, vertical = if (compact) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val numberFill =
            when (state) {
                RowState.DONE -> Kit.Pickle
                RowState.NEXT -> mark
                RowState.WRONG -> Kit.Red
                RowState.PENDING -> Kit.CreamDeep
            }
        Box(
            modifier = Modifier.size(if (compact) 32.dp else 40.dp).clip(CircleShape).background(numberFill),
            contentAlignment = Alignment.Center,
        ) {
            KitText("$index", KitType.Kicker, if (state == RowState.PENDING) Tone.SOFT else Tone.WHITE)
        }
        Spacer(Modifier.width(14.dp))
        IngredientIcon(ingredient, if (compact) 38.dp else 48.dp)
        Spacer(Modifier.width(14.dp))
        if (count > 1) {
            Badge("x$count", markBadge)
            Spacer(Modifier.width(10.dp))
        }
        KitText(
            LocalUiText.current.ingredient(ingredient),
            KitType.Row,
            if (state == RowState.PENDING) Tone.SOFT else if (state == RowState.WRONG) Tone.RED else Tone.INK,
            Modifier.weight(1f),
        )
        // A run in progress shows how many are on.
        if (count > 1 && done in 1 until count) {
            KitText("$done/$count", KitType.Semi, Tone.SOFT)
            Spacer(Modifier.width(10.dp))
        }
        when (state) {
            RowState.DONE -> CheckMark(Kit.Pickle, cross = false)
            RowState.WRONG -> CheckMark(Kit.Red, cross = true)
            RowState.NEXT -> Badge(nextLabel, markBadge)
            RowState.PENDING ->
                Canvas(modifier = Modifier.size(36.dp)) {
                    drawCircle(
                        Kit.PaperLine,
                        style = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))),
                    )
                }
        }
    }
}

@Composable
private fun CheckMark(color: Color, cross: Boolean) {
    Canvas(modifier = Modifier.size(36.dp)) {
        drawCircle(color)
        val s = 3.5.dp.toPx()
        val w = size.width
        if (cross) {
            drawLine(Kit.White, Offset(w * 0.33f, w * 0.33f), Offset(w * 0.67f, w * 0.67f), s, StrokeCap.Round)
            drawLine(Kit.White, Offset(w * 0.67f, w * 0.33f), Offset(w * 0.33f, w * 0.67f), s, StrokeCap.Round)
        } else {
            val p = Path().apply {
                moveTo(w * 0.28f, w * 0.52f)
                lineTo(w * 0.44f, w * 0.68f)
                lineTo(w * 0.72f, w * 0.36f)
            }
            drawPath(p, Kit.White, style = Stroke(s, cap = StrokeCap.Round))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Stickers
// ---------------------------------------------------------------------------------------------

internal enum class StickerKind {
    /** Dream sandwich! — mustard burst. */
    BEST,

    /** Wow! / Yummy! / Delivered! — red badge. */
    GOOD,

    /** Not quite! / Wrong ingredient! / Too slow! — ink badge. */
    BAD,
}

/**
 * A flat sticker card, per the kit's Reactions & Signs. Drawn straight: its tilt is applied to the
 * sticker panel itself, so rotated corners are never clipped by the panel bounds.
 */
@Composable
internal fun Sticker(text: String, kind: StickerKind, modifier: Modifier = Modifier) {
    val (fill, tone) =
        when (kind) {
            StickerKind.BEST -> Kit.Mustard to Tone.RED
            StickerKind.GOOD -> Kit.Red to Tone.WHITE
            StickerKind.BAD -> Kit.Ink to Tone.WHITE
        }
    val shape = RoundedCornerShape(50)
    Box(
        modifier =
            modifier
                .padding(bottom = Kit.ButtonShadow)
                .hardShadow(Kit.Ink.copy(alpha = 0.35f), Kit.ButtonShadow, 999.dp)
                .clip(shape)
                .background(fill)
                .border(6.dp, Kit.White, shape)
                .padding(horizontal = 40.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        KitText(text, KitType.Sticker, tone, center = true)
    }
}

// ---------------------------------------------------------------------------------------------
// Layout helpers so panel files never need raw values
// ---------------------------------------------------------------------------------------------

@Composable
internal fun SpreadRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun GapRow(
    modifier: Modifier = Modifier,
    gap: Dp = Kit.SmallGap,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun CenterColumn(
    modifier: Modifier = Modifier,
    gap: Dp = Kit.SmallGap,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

/** The sandwich window on an order card. */
internal val SandwichWindowModifier: Modifier
    get() = Modifier.fillMaxWidth().height(200.dp)

/** A tall sandwich beside the result card. */
internal val TrophySandwichModifier: Modifier
    get() = Modifier.width(260.dp).height(360.dp)

/** Equal shares of a row. */
internal fun RowScope.share(): Modifier = Modifier.weight(1f)

/**
 * Renders a panel authored at kit scale (1 dp per kit px) at [Kit.METERS_PER_PX] in the room, by
 * scaling Compose's density rather than the panel entity: the panel stays crisp (no texture
 * upscaling) and its real size stays inside the attachment panel's wrap-content cap (~1280 × 720
 * dp), which silently clips taller content.
 */
@Composable
internal fun KitScale(metersPerDp: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val k = Kit.METERS_PER_PX / metersPerDp
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * k, density.fontScale),
        content = content,
    )
}

private val StickerRoom = 56.dp

internal val FullWidth: Modifier
    get() = Modifier.fillMaxWidth()

/**
 * The orders shelf: a row packed to the right, so the 1st order sits on the right and new orders
 * come in from the left. Three cards fill it edge to edge.
 */
@Composable
internal fun OrdersShelf(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = Kit.OrdersShelfMinHeight),
        horizontalArrangement = Arrangement.spacedBy(Kit.Gap, Alignment.End),
        verticalAlignment = Alignment.Top,
        content = content,
    )
}

/**
 * A panel's content inside its fixed [box] (see [PanelBox]), placed at [alignment] — top-centred for
 * top-anchored panels, so they still grow downward. The content is measured at its natural size; if
 * it is ever larger than the box it is logged as [name] (and clipped by the panel).
 */
@Composable
internal fun PanelFrame(box: DpSize, alignment: Alignment, name: String, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    Box(Modifier.size(box), contentAlignment = alignment) {
        Box(
            Modifier.wrapContentSize(alignment, unbounded = true).onSizeChanged { px ->
                val w = px.width / density.density
                val h = px.height / density.density
                val seen = PanelSizeLog.largest[name]
                if (seen == null || w > seen.first || h > seen.second) {
                    PanelSizeLog.largest[name] = maxOf(w, seen?.first ?: 0f) to maxOf(h, seen?.second ?: 0f)
                    val over = w > box.width.value + 0.5f || h > box.height.value + 0.5f
                    val text = "$name content ${w.roundToInt()}×${h.roundToInt()} (box ${box.width.value.roundToInt()}×${box.height.value.roundToInt()})"
                    if (over) Log.w(PanelSizeLog.TAG, "$text: does not fit, it is clipped")
                }
            }
        ) {
            content()
        }
    }
}

/** The largest content seen per panel, logged as it grows (to size [PanelBox]). */
private object PanelSizeLog {
    const val TAG = "PanelSize"
    val largest = mutableMapOf<String, Pair<Float, Float>>()
}

/**
 * Slides an element from its old place to its new one whenever the layout moves it (a card moving
 * along the orders shelf). The offset is applied when the element is placed, so the very frame the
 * layout moves it still draws it at its old place — never a frame at the new place first.
 */
internal fun Modifier.slideToPlace(durationMs: Int): Modifier = composed {
    val scope = rememberCoroutineScope()
    val slide = remember { SlideState() }
    this.onPlaced { slide.target = it.positionInParent().x }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                val target = slide.target
                val anim = slide.anim ?: Animatable(target).also { slide.anim = it }
                if (anim.targetValue != target) {
                    scope.launch { anim.animateTo(target, tween(durationMs, easing = FastOutSlowInEasing)) }
                }
                placeable.place((anim.value - target).roundToInt(), 0)
            }
        }
}

private class SlideState {
    var target = 0f
    var anim: Animatable<Float, AnimationVector1D>? = null
}

/** A gentle shake, for an order in its last seconds of patience. */
@Composable
internal fun Shake(active: Boolean, content: @Composable () -> Unit) {
    val angle =
        if (active) {
            val t = rememberInfiniteTransition(label = "shake")
            t.animateFloat(
                    initialValue = -1.5f,
                    targetValue = 1.5f,
                    animationSpec = infiniteRepeatable(tween(90, easing = LinearEasing), RepeatMode.Reverse),
                    label = "angle",
                )
                .value
        } else 0f
    Box(modifier = Modifier.graphicsLayer { rotationZ = angle }) { content() }
}

/**
 * The kit's one sticker motion, shared by the sticker and the panel that carries it: pop in
 * 0 → 1.15 → 1, hold, then drift up and fade; errors shake twice instead of drifting. Scale and fade
 * happen on the sticker ([StickerPop]); every movement — drift and shake — happens on the sticker
 * **panel entity** (DeliStage), because translating the sticker inside its panel clips it at the
 * panel's edge.
 */
internal object StickerMotion {
    const val POP_UP_MS = 170
    const val POP_SETTLE_MS = 80
    const val POP_MS = POP_UP_MS + POP_SETTLE_MS

    /** Hold before a good sticker drifts away. */
    const val HOLD_MS = 800L

    /** One shake: left, right, back to centre. Errors shake twice. */
    const val SHAKE_STEP_MS = 60
    const val SHAKES = 2

    /** Hold after an error's shake, before it fades. */
    const val ERROR_HOLD_MS = 500L

    const val LEAVE_MS = 300

    /** How far the panel drifts up while a good sticker leaves (the kit: ~10 cm). */
    const val DRIFT_M = 0.1f

    /** Shake amplitude of the panel, sideways. */
    const val SHAKE_M = 0.008f

    /** After the panel's own motion, how long until the sticker has surely faded (errors hold, then fade). */
    const val FADE_TAIL_MS = ERROR_HOLD_MS + LEAVE_MS + 100L
}

/** Scale and fade of a sticker. Its movement is the panel's job — see [StickerMotion]. */
@Composable
internal fun StickerPop(key: Any, error: Boolean, content: @Composable () -> Unit) {
    val scale = remember(key) { Animatable(0f) }
    val fade = remember(key) { Animatable(1f) }
    LaunchedEffect(key) {
        scale.animateTo(1.15f, tween(StickerMotion.POP_UP_MS, easing = FastOutSlowInEasing))
        scale.animateTo(1f, tween(StickerMotion.POP_SETTLE_MS))
        if (error) {
            delay(StickerMotion.SHAKES * 4L * StickerMotion.SHAKE_STEP_MS + StickerMotion.ERROR_HOLD_MS)
        } else {
            delay(StickerMotion.HOLD_MS)
        }
        fade.animateTo(0f, tween(StickerMotion.LEAVE_MS))
    }
    // Room around the sticker for the 1.15× overshoot, inside the panel's bounds.
    Box(
        modifier =
            Modifier.padding(StickerRoom).graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                alpha = fade.value
            }
    ) {
        content()
    }
}

/**
 * The takings on the cash register's own little screen: LCD-green figures on a see-through panel
 * that sits on the screen of the 3D till.
 */
@Composable
internal fun TillDisplay(text: String) {
    Text(
        text = text,
        color = Kit.TillGreen,
        style = TextStyle(fontFamily = TitanOne, fontSize = 34.sp, lineHeight = 36.sp, letterSpacing = 1.sp),
        maxLines = 1,
    )
}

// ---------------------------------------------------------------------------------------------
// Tutorial: callouts and what they point at
// ---------------------------------------------------------------------------------------------

/** How a tutorial callout and the thing it waits on move. */
internal object CalloutMotion {
    /** The callout's pointer: how far it sticks out, and how wide its base is. */
    val POINTER = 30.dp
    val POINTER_BASE = 56.dp
    /** The callout nudges this far toward what it points at, and back, every [NUDGE_MS]. */
    val NUDGE = 12.dp
    const val NUDGE_MS = 650

    /** What the tutorial waits on breathes: it swells by [SWELL] and a mustard ring blinks round it. */
    const val BECKON_MS = 550
    const val SWELL = 0.035f
    val RING = 8.dp
    val RING_OUTSET = 7.dp

    /** The red arrow over the first filling: its size, and how far it bobs down toward it every [ARROW_BOB_MS]. */
    val ARROW_WIDTH = 120.dp
    val ARROW_HEIGHT = 80.dp
    val ARROW_BOB = 28.dp
    const val ARROW_BOB_MS = 500
}

/** The tutorial's red arrow (just its head, wide), pointing down at what to take and bobbing toward it. */
@Composable
internal fun PointerArrow() {
    val bob by
        rememberInfiniteTransition(label = "arrow")
            .animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(CalloutMotion.ARROW_BOB_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "bob",
            )
    Canvas(
        Modifier.size(CalloutMotion.ARROW_WIDTH, CalloutMotion.ARROW_HEIGHT).graphicsLayer {
            translationY = (bob - 0.5f) * CalloutMotion.ARROW_BOB.toPx()
        }
    ) {
        val w = size.width
        val h = size.height
        // Only the head: a wide triangle pointing down.
        val arrow =
            Path().apply {
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w / 2f, h)
                close()
            }
        // The kit's hard shadow, then the arrow with a cream rim so it reads over any tray.
        translate(left = 0f, top = 6.dp.toPx()) { drawPath(arrow, Kit.RedDark) }
        drawPath(arrow, Kit.Red)
        drawPath(arrow, Kit.Cream, style = Stroke(4.dp.toPx(), join = StrokeJoin.Round))
    }
}

/** Which way a callout points, at what it is about (beside it, or under it). */
internal enum class PointerSide {
    LEFT,
    RIGHT,
    DOWN,
}

/**
 * A tutorial callout: a small panel standing beside what it is about, with a pointer toward it on
 * [pointer]'s side, nudging that way as if to say "this one".
 */
@Composable
internal fun Callout(title: String, pointer: PointerSide, content: @Composable ColumnScope.() -> Unit) {
    val nudge by
        rememberInfiniteTransition(label = "callout")
            .animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(CalloutMotion.NUDGE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "nudge",
            )
    val body: @Composable () -> Unit = {
        DeliPanel(width = PanelWidth.Callout, contentPadding = PaddingValues(28.dp)) {
            KitText(title, KitType.Title, Tone.RED, FullWidth, center = true)
            content()
        }
    }
    Box(
        Modifier.graphicsLayer {
            val d = nudge * CalloutMotion.NUDGE.toPx()
            when (pointer) {
                PointerSide.LEFT -> translationX = -d
                PointerSide.RIGHT -> translationX = d
                PointerSide.DOWN -> translationY = d
            }
        }
    ) {
        when (pointer) {
            PointerSide.LEFT ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CalloutPointer(pointer, Modifier.offsetXY(x = Kit.PanelBorder))
                    body()
                }
            PointerSide.RIGHT ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    body()
                    CalloutPointer(pointer, Modifier.offsetXY(x = -Kit.PanelBorder))
                }
            PointerSide.DOWN ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    body()
                    // Over the panel's hard shadow, so it grows out of the panel's edge.
                    CalloutPointer(pointer, Modifier.offsetXY(y = -Kit.HardShadow - Kit.PanelBorder))
                }
        }
    }
}

@Composable
private fun CalloutPointer(side: PointerSide, modifier: Modifier) {
    val size =
        if (side == PointerSide.DOWN) Modifier.size(CalloutMotion.POINTER_BASE, CalloutMotion.POINTER)
        else Modifier.size(CalloutMotion.POINTER, CalloutMotion.POINTER_BASE)
    Canvas(modifier.then(size)) {
        val w = this.size.width
        val h = this.size.height
        val path =
            Path().apply {
                when (side) {
                    PointerSide.LEFT -> { moveTo(w, 0f); lineTo(0f, h / 2f); lineTo(w, h) }
                    PointerSide.RIGHT -> { moveTo(0f, 0f); lineTo(w, h / 2f); lineTo(0f, h) }
                    PointerSide.DOWN -> { moveTo(0f, 0f); lineTo(w / 2f, h); lineTo(w, 0f) }
                }
                close()
            }
        drawPath(path, Kit.Red)
    }
}

/**
 * What the tutorial is waiting on (the 1st order, the ticket's next row) breathes and blinks a
 * mustard ring round itself. [radius] is the corner radius of what it rings.
 */
internal fun Modifier.beckon(active: Boolean, radius: Dp): Modifier =
    if (!active) this
    else composed {
        val pulse by
            rememberInfiniteTransition(label = "beckon")
                .animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(CalloutMotion.BECKON_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                    label = "pulse",
                )
        this.graphicsLayer {
                val k = 1f + CalloutMotion.SWELL * pulse
                scaleX = k
                scaleY = k
            }
            .drawWithContent {
                drawContent()
                val o = CalloutMotion.RING_OUTSET.toPx()
                val ring = CalloutMotion.RING.toPx()
                drawRoundRect(
                    Kit.Mustard,
                    topLeft = Offset(-o, -o),
                    size = Size(size.width + 2 * o, size.height + 2 * o),
                    cornerRadius = CornerRadius(radius.toPx() + o),
                    style = Stroke(ring),
                    alpha = 0.15f + 0.85f * pulse,
                )
            }
    }
