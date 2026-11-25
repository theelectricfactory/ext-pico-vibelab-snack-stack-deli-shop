package com.pico.theelectricfactory.vibelab.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Typography
import com.pico.theelectricfactory.vibelab.R

/*
 * The four Google Fonts of the Snack Stack UI kit (all OFL / Apache, bundled in res/font):
 * Titan One for headings and numbers, Fredoka for UI text, Yellowtail for script accents and
 * Bagel Fat One for stickers only.
 */

val TitanOne = FontFamily(Font(R.font.titan_one))
val Yellowtail = FontFamily(Font(R.font.yellowtail))
val BagelFatOne = FontFamily(Font(R.font.bagel_fat_one))

/** Fredoka ships as one variable font; each weight is a variation of the same file. */
val Fredoka =
    FontFamily(
        fredoka(FontWeight.Normal, 400),
        fredoka(FontWeight.Medium, 500),
        fredoka(FontWeight.SemiBold, 600),
        fredoka(FontWeight.Bold, 700),
    )

@OptIn(ExperimentalTextApi::class)
private fun fredoka(weight: FontWeight, wght: Int): Font =
    Font(
        resId = R.font.fredoka,
        weight = weight,
        variationSettings = FontVariation.Settings(FontVariation.weight(wght)),
    )

/** Ink — the kit's text colour on cream paper. */
private val Ink = Color(0xFF4A2416)
private val InkSoft = Color(0xFF8A5A44)

@Composable
fun SnackStackTheme(content: @Composable () -> Unit) {
    PicoTheme(
        colorScheme =
            PicoTheme.colorScheme.copy(labelPrimary = Ink, labelSecondary = InkSoft),
        typography = PicoTheme.typography.withKitFonts(),
        content = content,
    )
}

/** Titan One for display, headline and title roles; Fredoka for body and label roles. */
private fun Typography.withKitFonts(): Typography =
    copy(
        displayLarge = displayLarge.copy(fontFamily = TitanOne),
        displayMedium = displayMedium.copy(fontFamily = TitanOne),
        displaySmall = displaySmall.copy(fontFamily = TitanOne),
        headlineLarge = headlineLarge.copy(fontFamily = TitanOne),
        headlineMedium = headlineMedium.copy(fontFamily = TitanOne),
        headlineSmall = headlineSmall.copy(fontFamily = TitanOne),
        titleLarge = titleLarge.copy(fontFamily = TitanOne),
        titleMedium = titleMedium.copy(fontFamily = TitanOne),
        titleSmall = titleSmall.copy(fontFamily = TitanOne),
        bodyLarge = bodyLarge.copy(fontFamily = Fredoka),
        bodyLargeMultiline = bodyLargeMultiline.copy(fontFamily = Fredoka),
        bodyMedium = bodyMedium.copy(fontFamily = Fredoka),
        bodyMediumMultiline = bodyMediumMultiline.copy(fontFamily = Fredoka),
        bodySmall = bodySmall.copy(fontFamily = Fredoka),
        bodyTiny = bodyTiny.copy(fontFamily = Fredoka),
        labelLarge = labelLarge.copy(fontFamily = Fredoka),
        labelMedium = labelMedium.copy(fontFamily = Fredoka),
        labelSmall = labelSmall.copy(fontFamily = Fredoka),
    )
