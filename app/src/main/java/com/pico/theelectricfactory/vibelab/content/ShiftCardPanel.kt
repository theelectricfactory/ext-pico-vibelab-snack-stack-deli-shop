package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.game.Progress
import com.pico.theelectricfactory.vibelab.game.Shift
import com.pico.theelectricfactory.vibelab.game.Shifts

/**
 * The shift card: the selected shift's number, goal, length, best rating and best takings, Start,
 * and the shift picker — one tile per shift with its stars, so any unlocked shift can be replayed —
 * with Chill mode and Rush mode under it (open once shift 1 / shift 2 is passed). Rush mode on the
 * card shows its records instead: the longest run, the best takings and the most orders; it has no
 * stars. Chill mode says what it is (no patience, no clock, no end).
 */
@Composable
fun ShiftCardPanel(
    shift: Shift,
    progress: Progress,
    onSelect: (Int) -> Unit,
    onSelectRush: () -> Unit,
    onSelectChill: () -> Unit,
    onStart: () -> Unit,
    /** Asks to leave the app (a confirmation follows). Null hides the button. */
    onLeave: (() -> Unit)? = null,
    /** Opens Settings (music and sound effects). Null hides the button. */
    onSettings: (() -> Unit)? = null,
) {
    val t = LocalUiText.current
    DeliPanel(width = PanelWidth.ShiftCard, header = PanelHeader.Awning) {
        when {
            shift.isRush -> RushCard(progress, onStart)
            shift.chill -> ChillCard(onStart)
            else -> CareerCard(shift, progress, onStart)
        }
        DashedDivider()
        KitText(t.shifts, KitType.Kicker, Tone.SOFT, caps = true)
        GapRow {
            for (s in Shifts.all) {
                val unlocked = progress.isUnlocked(s.number)
                PickerTile(
                    selected = s.number == shift.number,
                    enabled = unlocked,
                    onClick = { onSelect(s.number) },
                    modifier = share(),
                ) {
                    KitText("${s.number}", KitType.Title, if (unlocked) Tone.INK else Tone.SOFT)
                    if (unlocked) StarRating(progress.best(s.number) ?: 0f, starSize = StarSize.Picker)
                    else KitText(t.locked, KitType.Kicker, Tone.SOFT, caps = true)
                }
            }
        }
        // The two modes, under the shifts: Chill (open once shift 1 is passed) and Rush (shift 2).
        GapRow(FullWidth) {
            ModeTile(t.chillMode, t.chillTag, t.chillLocked, shift.chill, progress.chillUnlocked, onSelectChill)
            ModeTile(t.rushMode, t.rushTag, t.rushLocked, shift.isRush, progress.rushUnlocked, onSelectRush)
        }
        // Settings, then Leave game under it, each the panel's whole width.
        if (onSettings != null) DeliButton(t.settings, onSettings, FullWidth, kind = ButtonKind.OUTLINE)
        if (onLeave != null) DeliButton(t.leaveGame, onLeave, FullWidth, kind = ButtonKind.OUTLINE)
    }
}

/** One of the two modes under the shift tiles. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.ModeTile(
    title: String,
    open: String,
    locked: String,
    selected: Boolean,
    unlocked: Boolean,
    onClick: () -> Unit,
) {
    PickerTile(selected = selected, enabled = unlocked, onClick = onClick, modifier = share()) {
        KitText(title, KitType.Title, if (unlocked) Tone.INK else Tone.SOFT)
        KitText(if (unlocked) open else locked, KitType.Kicker, Tone.SOFT, caps = true)
    }
}

/** A career shift: what it asks (goal, time), then the player's records on it (rating, takings). */
@Composable
private fun CareerCard(shift: Shift, progress: Progress, onStart: () -> Unit) {
    val t = LocalUiText.current
    CenterColumn {
        KitText(t.todaysShift, KitType.Script, Tone.RED)
        KitText(t.shift(shift.number), KitType.Display)
        Badge(t.shiftTitle(shift), BadgeKind.MUSTARD)
    }
    GapRow(FullWidth) {
        InsetTile(share()) {
            Coin()
            KitText(shortMoney(shift.goal), KitType.Title)
            KitText(t.goal, KitType.Kicker, Tone.SOFT, caps = true)
        }
        InsetTile(share()) {
            ClockPill(clock(shift.durationSec), urgent = false)
            KitText(t.time, KitType.Kicker, Tone.SOFT, caps = true)
        }
    }
    GapRow(FullWidth) {
        InsetTile(share()) {
            StarRating(progress.best(shift.number) ?: 0f, starSize = StarSize.Tile)
            KitText(t.bestRating, KitType.Kicker, Tone.SOFT, caps = true)
        }
        InsetTile(share()) {
            KitText(progress.bestTill(shift.number)?.let(::shortMoney) ?: "—", KitType.Title)
            KitText(t.bestTill, KitType.Kicker, Tone.SOFT, caps = true)
        }
    }
    KitText(
        t.customersAtOnce(shift.maxOrders),
        KitType.Body,
        Tone.SOFT,
        FullWidth,
        center = true,
    )
    DeliButton(t.startShift, onStart, FullWidth)
}

/** Rush mode: its records (no stars: it never passes), how it goes, and Start. */
@Composable
private fun RushCard(progress: Progress, onStart: () -> Unit) {
    val t = LocalUiText.current
    CenterColumn {
        KitText(t.howLong, KitType.Script, Tone.RED)
        KitText(t.rushMode, KitType.Display)
        Badge(t.endless, BadgeKind.MUSTARD)
    }
    GapRow(FullWidth) {
        InsetTile(share()) {
            val longest = progress.rushLongestSec
            if (longest != null) ClockPill(clockUp(longest), urgent = false) else KitText("—", KitType.Title)
            KitText(t.longest, KitType.Kicker, Tone.SOFT, caps = true)
        }
        InsetTile(share()) {
            KitText(progress.rushBestTill?.let(::shortMoney) ?: "—", KitType.Title)
            KitText(t.bestTill, KitType.Kicker, Tone.SOFT, caps = true)
        }
        InsetTile(share()) {
            KitText(progress.rushMostServed?.toString() ?: "—", KitType.Title)
            KitText(t.mostOrders, KitType.Kicker, Tone.SOFT, caps = true)
        }
    }
    KitText(
        t.rushBody,
        KitType.Body,
        Tone.SOFT,
        FullWidth,
        center = true,
    )
    DeliButton(t.startRush, onStart, FullWidth)
}

/** Chill mode: free play, no records to show — just what it is, and Start. */
@Composable
private fun ChillCard(onStart: () -> Unit) {
    val t = LocalUiText.current
    CenterColumn {
        KitText(t.takeYourTime, KitType.Script, Tone.RED)
        KitText(t.chillMode, KitType.Display)
        Badge(t.freePlay, BadgeKind.MUSTARD)
    }
    KitText(
        t.chillBody,
        KitType.Body,
        Tone.SOFT,
        FullWidth,
        center = true,
    )
    DeliButton(t.startChill, onStart, FullWidth)
}
