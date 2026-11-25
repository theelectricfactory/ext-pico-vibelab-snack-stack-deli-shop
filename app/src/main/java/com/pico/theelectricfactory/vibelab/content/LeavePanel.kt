package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable

/** Confirms leaving the app, from the shift menu. */
@Composable
fun LeavePanel(onLeave: () -> Unit, onStay: () -> Unit) {
    val t = LocalUiText.current
    DeliPanel(width = PanelWidth.Pause) {
        CenterColumn {
            KitText(t.leaveDeli, KitType.Heading, Tone.INK, FullWidth, center = true)
            KitText(t.progressSaved, KitType.Body, Tone.SOFT, FullWidth, center = true)
        }
        DeliButton(t.leave, onLeave, FullWidth)
        DeliButton(t.stay, onStay, FullWidth, kind = ButtonKind.OUTLINE)
    }
}
