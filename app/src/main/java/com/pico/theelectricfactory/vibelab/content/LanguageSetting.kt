package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import java.util.Locale

/**
 * The panels' language. Chinese is Simplified, whatever the device's Chinese region. [nativeName]
 * is how Settings names it, in itself, so either can be found whichever is on.
 */
internal enum class Language(val code: String, val nativeName: String) {
    EN("en", "English"),
    ZH("zh", "中文");

    // A getter, not a constructor value: UiText must not be built while this enum initialises.
    val text: UiText
        get() = when (this) {
            EN -> UiText.English
            ZH -> UiText.Chinese
        }
}

/**
 * Which language the panels speak: the player's choice from Settings once they have made one
 * (saved with the other settings), otherwise the device's — Chinese for any Chinese locale, English
 * for everything else. Until the player picks, nothing is saved, so the device is followed on every
 * launch.
 */
internal object LanguageSetting {
    private const val PREFS = "snack_stack_settings"
    private const val KEY = "language"

    fun load(context: Context): Language {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        return Language.entries.firstOrNull { it.code == saved } ?: fromDevice()
    }

    fun save(context: Context, language: Language) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language.code).apply()
    }

    /** Chinese when the device's language is Chinese (zh-CN, zh-TW, zh-HK…), English otherwise. */
    fun fromDevice(locale: Locale = Locale.getDefault()): Language = if (locale.language == "zh") Language.ZH else Language.EN
}
