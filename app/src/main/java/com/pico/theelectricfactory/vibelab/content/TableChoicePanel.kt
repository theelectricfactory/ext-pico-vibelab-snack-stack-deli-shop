package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable

/** How the counter is set up: still choosing, looking for a real table, or settled. */
internal enum class TableMode {
    CHOOSING,
    SEARCHING,
    REAL,
    VIRTUAL,
}

/**
 * Before the first shift, or from the shift menu's "Change table": play on a real table (found with
 * plane detection; the counter's front edge goes on the table's edge facing the player) or on the
 * virtual counter. [onKeep] (when a table is already set) goes back to it unchanged.
 */
@Composable
internal fun TableChoicePanel(
    mode: TableMode,
    fit: TableFit?,
    searchingLong: Boolean,
    onRealTable: () -> Unit,
    onVirtual: () -> Unit,
    onPlaceHere: () -> Unit,
    onKeep: (() -> Unit)? = null,
) {
    val t = LocalUiText.current
    val (title, subtitle) =
        when {
            mode != TableMode.SEARCHING ->
                t.whereCooking to t.whereCookingBody
            fit == null && searchingLong ->
                t.lookingForTable to t.noTableYet
            fit == null -> t.lookingForTable to t.lookAtTable
            fit.smallerThanCounter ->
                t.tableFound to t.tableFoundSmall
            else -> t.tableFound to t.tableFoundBody
        }
    DeliPanel(width = PanelWidth.ShiftCard, header = PanelHeader.Awning) {
        CenterColumn {
            KitText(t.brand, KitType.Script, Tone.RED, center = true)
            KitText(title, KitType.Heading, Tone.INK, FullWidth, center = true)
        }
        KitText(subtitle, KitType.Body, Tone.SOFT, FullWidth, center = true)
        if (mode == TableMode.SEARCHING) {
            DeliButton(t.playOnThisTable, onPlaceHere, FullWidth, enabled = fit != null)
            DeliButton(t.useVirtualInstead, onVirtual, FullWidth, kind = ButtonKind.OUTLINE)
        } else {
            DeliButton(t.useRealTable, onRealTable, FullWidth)
            DeliButton(t.useVirtual, onVirtual, FullWidth, kind = ButtonKind.OUTLINE)
        }
        if (onKeep != null) DeliButton(t.keepTable, onKeep, FullWidth, kind = ButtonKind.OUTLINE)
    }
}
