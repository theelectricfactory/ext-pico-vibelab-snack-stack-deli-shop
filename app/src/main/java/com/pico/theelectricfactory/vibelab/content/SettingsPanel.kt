package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable

/**
 * Settings, from the shift menu: the music on or off and its level, the sound effects' level,
 * the language (English or Chinese), "Reset tutorial" (it plays at the start of the next shift; off
 * while it is already pending) and "Change table" (back to the table choice: real table or virtual
 * counter).
 */
@Composable
internal fun SettingsPanel(
    settings: AudioSettings,
    onChange: (AudioSettings) -> Unit,
    language: Language,
    onLanguage: (Language) -> Unit,
    tutorialPending: Boolean,
    onResetTutorial: () -> Unit,
    onChangeTable: () -> Unit,
    onDone: () -> Unit,
) {
    val t = LocalUiText.current
    DeliPanel(width = PanelWidth.Pause) {
        KitText(t.settings, KitType.Heading, Tone.INK, FullWidth, center = true)
        SpreadRow {
            KitText(t.music, KitType.Title)
            OnOffSwitch(settings.musicOn) { onChange(settings.copy(musicOn = it)) }
        }
        VolumeStepper(
            level = settings.musicLevel,
            steps = AudioSettings.STEPS,
            bars = AudioSettings.BARS,
            min = AudioSettings.MIN_MUSIC_LEVEL,
            enabled = settings.musicOn,
            onChange = { onChange(settings.copy(musicLevel = it)) },
        )
        DashedDivider()
        KitText(t.soundEffects, KitType.Title)
        VolumeStepper(
            level = settings.sfxLevel,
            steps = AudioSettings.STEPS,
            bars = AudioSettings.BARS,
            onChange = { onChange(settings.copy(sfxLevel = it)) },
        )
        DashedDivider()
        KitText(t.language, KitType.Title)
        ChoiceSwitch(
            labels = Language.entries.map { it.nativeName },
            selected = language.ordinal,
            onSelect = { onLanguage(Language.entries[it]) },
            fill = true,
        )
        DashedDivider()
        DeliButton(t.resetTutorial, onResetTutorial, FullWidth, kind = ButtonKind.OUTLINE, enabled = !tutorialPending)
        if (tutorialPending) {
            KitText(t.tutorialNext, KitType.Body, Tone.SOFT, FullWidth, center = true)
        }
        DeliButton(t.changeTable, onChangeTable, FullWidth, kind = ButtonKind.OUTLINE)
        DeliButton(t.done, onDone, FullWidth)
    }
}
