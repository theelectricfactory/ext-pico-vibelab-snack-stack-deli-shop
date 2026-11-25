package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.game.Tip

/**
 * A tutorial tip on the big panel over the counter. Time stands still while it is up: a tip that
 * asks for an action closes itself once it is done; the others wait for "Got it".
 */
@Composable
fun TipPanel(tip: Tip?, onGotIt: () -> Unit) {
    if (tip == null) return
    val t = LocalUiText.current
    DeliPanel(width = PanelWidth.Tip, header = PanelHeader.DarkBand(t.howToPlay, t.tipTitle(tip))) {
        KitText(t.tipText(tip), KitType.Tip, Tone.INK, FullWidth, center = true, maxLines = Int.MAX_VALUE)
        if (tip.gotIt) DeliButton(t.tipButton(tip), onGotIt, FullWidth)
        else KitText(t.timePaused, KitType.Semi, Tone.SOFT, FullWidth, center = true)
    }
}

/**
 * A tutorial tip as a small callout beside what it is about ([pointer]: which side that is on),
 * which breathes meanwhile. An action tip has no button: doing it closes the tip.
 */
@Composable
internal fun TipCallout(tip: Tip?, pointer: PointerSide, onGotIt: () -> Unit) {
    if (tip == null) return
    val t = LocalUiText.current
    Callout(t.tipTitle(tip), pointer) {
        KitText(t.tipText(tip), KitType.Tip, Tone.INK, FullWidth, center = true, maxLines = Int.MAX_VALUE)
        if (tip.gotIt) DeliButton(t.tipButton(tip), onGotIt, FullWidth)
    }
}
