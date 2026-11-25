package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable

@Composable
fun PausePanel(
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onQuit: () -> Unit,
) {
    val t = LocalUiText.current
    DeliPanel(width = PanelWidth.Pause) {
        CenterColumn {
            GapRow {
                PauseGlyph()
                KitText(t.paused, KitType.Heading)
            }
            KitText(t.pausedBody, KitType.Body, Tone.SOFT)
        }
        DeliButton(t.resume, onResume, FullWidth)
        DeliButton(t.restartShift, onRestart, FullWidth, kind = ButtonKind.OUTLINE)
        DeliButton(t.shiftMenu, onQuit, FullWidth, kind = ButtonKind.OUTLINE)
    }
}
