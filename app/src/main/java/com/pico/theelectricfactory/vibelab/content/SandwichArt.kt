package com.pico.theelectricfactory.vibelab.content

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.pico.theelectricfactory.vibelab.game.Ingredient
import com.pico.theelectricfactory.vibelab.game.Recipe
import kotlin.math.min

/**
 * The order card's sandwich, after the kit's Sandwich Art: a bun, a few of the
 * recipe's fillings ([sandwichLook]), the sauce as drips, the top bun. It comes in three heights
 * ([SandwichSize]) and the fillings stretch or squeeze a little to fill theirs.
 *
 * Drawn in the kit's art frame — 320 × 300 units, bottom bun on y 246…286 — scaled to fit the canvas
 * and stood on its bottom edge; measures below are the kit's, in those units.
 */
@Composable
internal fun SandwichArt(recipe: Recipe, modifier: Modifier = Modifier, grumpy: Boolean = false) {
    val look = remember(recipe) { sandwichLook(recipe) }
    Canvas(modifier = modifier.clipToBounds()) {
        val scale = min(size.width / ArtFrame.WIDTH, size.height / (ArtFrame.HEIGHT - ArtFrame.VIEW_TOP))
        withTransform({
            translate((size.width - ArtFrame.WIDTH * scale) / 2, size.height - ArtFrame.HEIGHT * scale)
            scale(scale, scale, Offset.Zero)
        }) {
            drawSandwich(look, grumpy)
        }
    }
}

private object ArtFrame {
    const val WIDTH = 320f
    const val HEIGHT = 300f
    /** The tallest sandwich's top bun starts just below this: the canvas shows the frame from here down. */
    const val VIEW_TOP = 94f
    /** Where the first filling rests: the bottom bun's top edge, a touch into it. */
    const val BASE = 248f
    /** How far a filling sinks into the one below. */
    const val OVERLAP = 3f
    /** The top bun's lip covers this much of the last filling. */
    const val BUN_LIP = 7f
    /** A sauce lifts the top bun this much: its band shows under the lip, its drips below. */
    const val SAUCE_RISE = 5f
    const val TOP_BUN = 62f
    const val INK = 3.5f
}

/**
 * Height of the fillings (and sauce), from [ArtFrame.BASE] to what the top bun rests on, per size.
 * The kit's art spans about 60 (BLT) to 86 (Big Breakfast); spread a little wider so the three
 * sizes read apart.
 */
private fun SandwichSize.fillingHeight(): Float =
    when (this) {
        SandwichSize.SMALL -> 56f
        SandwichSize.MEDIUM -> 74f
        SandwichSize.LARGE -> 92f
    }

private object Art {
    val Ink = Kit.Ink
    val Crust = Color(0xFFE39A4C)
    val Crumb = Color(0xFFF8D99A)
    val Tomato = Color(0xFFE8382E)
    val TomatoShine = Color(0xFFF7897B)
    val Lettuce = Color(0xFF7BC95A)
    val LettuceVein = Color(0xFFA8DD86)
    val Bacon = Color(0xFFE0574F)
    val BaconFat = Color(0xFFF8C0AE)
    val Chicken = Color(0xFFE9B06A)
    val Grill = Color(0xFFA8662E)
    val Patty = Color(0xFF7A4325)
    val PattySpot = Color(0xFFA5653F)
    val Cheese = Color(0xFFFFD34D)
    val Pickle = Color(0xFF7DBB4A)
    val PickleShine = Color(0xFFB9DD7E)
    val Onion = Color(0xFFF6E6F7)
    val OnionRing = Color(0xFFB05BB5)
    val Salami = Color(0xFFC23B3B)
    val SalamiFat = Color(0xFFF4C1B2)
    val Cucumber = Color(0xFFD3E78E)
    val CucumberSkin = Color(0xFF4E8F32)
    val Yolk = Color(0xFFFFB833)
    val Ham = Color(0xFFF59AA3)
    val HamFat = Color(0xFFFBC6CA)
    // Not in the kit's art: drawn in its manner.
    val Pepper = Color(0xFFE8382E)
    val PepperFlesh = Color(0xFFFFE3D6)
    val Pineapple = Color(0xFFFFC93C)
    val PineappleCore = Color(0xFFFFF0A8)
    val PineappleFibre = Color(0xFFE8A417)
    val Anchovy = Color(0xFF8D9AA6)
    val AnchovyBelly = Color(0xFFD3DCE4)
    val MushroomCap = Color(0xFFC8946A)
    val MushroomFlesh = Color(0xFFF3E3C8)
    val Kiwi = Color(0xFF8BC34A)
    val KiwiSkin = Color(0xFF7A5230)
    val KiwiCore = Color(0xFFF4F1C8)
    val AvocadoSkin = Color(0xFF5E8F2E)
    val Avocado = Color(0xFFD6EA8F)
    val Ketchup = Color(0xFFE5281E)
    val Mayo = Color(0xFFFFF3C4)
    val Mustard = Color(0xFFF5B700)
    val Bbq = Color(0xFF7A2E17)
}

/** Each filling's natural height in the kit's art (its top to where it rests). */
private fun Ingredient.artHeight(): Float =
    when (this) {
        Ingredient.TOMATO -> 22f
        Ingredient.LETTUCE -> 18f
        Ingredient.BACON -> 20f
        Ingredient.CHICKEN -> 28f
        Ingredient.PATTY -> 36f
        Ingredient.CHEESE -> 16f
        Ingredient.PICKLES -> 16f
        Ingredient.ONION -> 16f
        Ingredient.SALAMI -> 22f
        Ingredient.CUCUMBER -> 18f
        Ingredient.EGG -> 22f
        Ingredient.HAM -> 18f
        Ingredient.BREAD -> 24f
        Ingredient.PEPPER -> 16f
        Ingredient.PINEAPPLE -> 22f
        Ingredient.ANCHOVIES -> 14f
        Ingredient.MUSHROOM -> 20f
        Ingredient.KIWI -> 18f
        Ingredient.AVOCADO -> 20f
        Ingredient.KETCHUP, Ingredient.MAYO, Ingredient.MUSTARD, Ingredient.BBQ -> 9f
    }

private fun Ingredient.sauceColor(): Color =
    when (this) {
        Ingredient.KETCHUP -> Art.Ketchup
        Ingredient.MAYO -> Art.Mayo
        Ingredient.MUSTARD -> Art.Mustard
        else -> Art.Bbq
    }

private fun DrawScope.drawSandwich(look: SandwichLook, grumpy: Boolean) {
    // Shadow and bottom bun.
    drawOval(Art.Ink.copy(alpha = 0.16f), Offset(10f, 281f), Size(300f, 18f))
    slab(34f, 246f, 252f, 40f, Art.Crust, radius = 18f)
    drawRoundRect(Art.Crumb, Offset(46f, 253f), Size(228f, 14f), CornerRadius(7f))

    // Fillings, scaled together so the stack (sauce included) is exactly its size's height.
    val natural = look.layers.sumOf { it.artHeight().toDouble() }.toFloat()
    val gaps = ArtFrame.OVERLAP * (look.layers.size - 1)
    val sauceRise = if (look.sauce != null) ArtFrame.SAUCE_RISE else 0f
    val stretch = (look.size.fillingHeight() - sauceRise + gaps) / natural
    var rest = ArtFrame.BASE
    var top = rest
    for (layer in look.layers) {
        val h = layer.artHeight() * stretch
        top = rest - h
        drawFilling(layer, top, h)
        rest = top + ArtFrame.OVERLAP
    }

    look.sauce?.let { drawSauce(it.sauceColor(), top - ArtFrame.SAUCE_RISE) }
    drawTopBun(top - sauceRise + ArtFrame.BUN_LIP - ArtFrame.TOP_BUN, grumpy)
}

private fun DrawScope.drawFilling(ingredient: Ingredient, t: Float, h: Float) {
    when (ingredient) {
        Ingredient.TOMATO -> pills(t, h, Art.Tomato, Art.TomatoShine)
        Ingredient.LETTUCE -> lettuce(t, h)
        Ingredient.BACON -> bacon(t, h)
        Ingredient.CHICKEN -> {
            slab(38f, t, 244f, h, Art.Chicken)
            for (x in listOf(70f, 114f, 158f, 202f, 246f)) {
                drawLine(Art.Grill, Offset(x, t + h * 0.22f), Offset(x + 10f, t + h * 0.78f), 5f, StrokeCap.Round)
            }
        }
        Ingredient.PATTY -> {
            slab(30f, t, 260f, h, Art.Patty)
            drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(54f, t + h * 0.2f), Size(90f, 6f), CornerRadius(3f))
            drawCircle(Art.PattySpot, 3f, Offset(190f, t + h * 0.61f))
            drawCircle(Art.PattySpot, 3f, Offset(230f, t + h * 0.39f))
            drawCircle(Art.PattySpot, 3f, Offset(100f, t + h * 0.67f))
        }
        Ingredient.CHEESE -> drippingBand(28f, 292f, t, h, Art.Cheese, listOf(232f to 214f, 110f to 90f), 14.7f)
        Ingredient.PICKLES ->
            for (i in 0 until 5) {
                val cx = 58f + 51f * i
                oval(cx, t, 25f, h, Art.Pickle)
                drawOval(Art.PickleShine, Offset(cx - 14f, t + h * 0.44f - 3f), Size(28f, 6f))
            }
        Ingredient.ONION -> for (i in 0 until 4) oval(68f + 62f * i, t, 30f, h, Art.Onion, Art.OnionRing, 5f)
        Ingredient.SALAMI ->
            for (i in 0 until 4) {
                val cx = 64f + 64f * i
                oval(cx, t, 38f, h, Art.Salami)
                drawCircle(Art.SalamiFat, 3f, Offset(cx - 10f, t + h * 0.45f))
                drawCircle(Art.SalamiFat, 2.5f, Offset(cx + 10f, t + h * 0.59f))
            }
        Ingredient.CUCUMBER -> for (i in 0 until 4) oval(66f + 62f * i, t, 33f, h, Art.Cucumber, Art.CucumberSkin, 5f)
        Ingredient.EGG -> egg(t, h)
        Ingredient.HAM -> ham(t, h)
        Ingredient.BREAD -> {
            slab(34f, t, 252f, h, Art.Crust)
            drawRoundRect(Art.Crumb, Offset(46f, t + h * 0.3f), Size(228f, h * 0.36f), CornerRadius(h * 0.18f))
        }
        Ingredient.PEPPER ->
            for (i in 0 until 4) {
                val cx = 68f + 62f * i
                oval(cx, t, 30f, h, Art.Pepper)
                val ry = (h / 2 - 4.5f).coerceAtLeast(2f)
                drawOval(Art.PepperFlesh, Offset(cx - 19f, t + h / 2 - ry), Size(38f, ry * 2))
            }
        Ingredient.PINEAPPLE ->
            for (cx in listOf(76f, 160f, 244f)) {
                oval(cx, t, 42f, h, Art.Pineapple)
                val cy = t + h / 2
                for ((dx, dy) in listOf(-24f to 0f, 24f to 0f, -13f to -0.28f, 13f to -0.28f, -13f to 0.28f, 13f to 0.28f)) {
                    val end = Offset(cx + dx, cy + dy * h)
                    val start = Offset(cx + dx * 0.55f, cy + dy * h * 0.55f)
                    drawLine(Art.PineappleFibre, start, end, 3f, StrokeCap.Round)
                }
                drawOval(Art.PineappleCore, Offset(cx - 9f, cy - 3.5f), Size(18f, 7f))
            }
        Ingredient.ANCHOVIES ->
            for (x in listOf(36f, 120f, 204f)) {
                slab(x, t, 80f, h, Art.Anchovy)
                drawLine(Art.AnchovyBelly, Offset(x + 16f, t + h * 0.64f), Offset(x + 66f, t + h * 0.64f), 3f, StrokeCap.Round)
                drawCircle(Art.Ink, 2f, Offset(x + 10f, t + h * 0.4f))
            }
        Ingredient.MUSHROOM ->
            for (i in 0 until 4) {
                val cx = 66f + 62f * i
                val cap = h * 0.62f
                slab(cx - 9f, t + cap - 3f, 18f, h - cap + 3f, Art.MushroomFlesh, radius = 4f)
                val dome =
                    Path().apply {
                        moveTo(cx - 28f, t + cap)
                        cubicTo(cx - 28f, t - cap / 3, cx + 28f, t - cap / 3, cx + 28f, t + cap)
                        close()
                    }
                ink(dome, Art.MushroomCap)
            }
        Ingredient.KIWI ->
            for (i in 0 until 4) {
                val cx = 66f + 62f * i
                val cy = t + h / 2
                oval(cx, t, 33f, h, Art.Kiwi, Art.KiwiSkin, 5f)
                drawOval(Art.KiwiCore, Offset(cx - 11f, cy - 3f), Size(22f, 6f))
                for ((dx, dy) in listOf(-17f to 0f, 17f to 0f, -9f to -0.24f, 9f to -0.24f, -9f to 0.24f, 9f to 0.24f)) {
                    drawCircle(Art.Ink, 1.6f, Offset(cx + dx, cy + dy * h))
                }
            }
        Ingredient.AVOCADO ->
            for (x in listOf(34f, 120f, 206f)) {
                slab(x, t, 80f, h, Art.AvocadoSkin)
                drawRoundRect(Art.Avocado, Offset(x + 6f, t + 3.5f), Size(68f, h - 10f), CornerRadius((h - 10f) / 2))
            }
        Ingredient.KETCHUP, Ingredient.MAYO, Ingredient.MUSTARD, Ingredient.BBQ -> Unit
    }
}

// ---------------------------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------------------------

private val inkStroke = Stroke(ArtFrame.INK, join = StrokeJoin.Round)

private fun DrawScope.ink(path: Path, fill: Color) {
    drawPath(path, fill)
    drawPath(path, Art.Ink, style = inkStroke)
}

/** A rounded slab with the ink outline; fully round ends unless [radius] says otherwise. */
private fun DrawScope.slab(x: Float, y: Float, w: Float, h: Float, fill: Color, radius: Float = h / 2) {
    val r = CornerRadius(min(radius, h / 2))
    drawRoundRect(fill, Offset(x, y), Size(w, h), r)
    drawRoundRect(Art.Ink, Offset(x, y), Size(w, h), r, style = inkStroke)
}

/** A flat oval [h] tall from [t]; its rim is the ink outline, or [rim] at [rimWidth] (rings, skins). */
private fun DrawScope.oval(cx: Float, t: Float, rx: Float, h: Float, fill: Color, rim: Color = Art.Ink, rimWidth: Float = ArtFrame.INK) {
    drawOval(fill, Offset(cx - rx, t), Size(rx * 2, h))
    drawOval(rim, Offset(cx - rx, t), Size(rx * 2, h), style = Stroke(rimWidth))
}

/** Three slices side by side with a shine, like the kit's tomato. */
private fun DrawScope.pills(t: Float, h: Float, fill: Color, shine: Color) {
    for (x in listOf(34f, 120f, 206f)) {
        slab(x, t, 80f, h, fill)
        drawRoundRect(shine, Offset(x + 12f, t + h * 0.27f), Size(56f, 7f), CornerRadius(3.5f))
    }
}

/** A band with drips hanging off its bottom edge: each drip spans `start to end` (x, right to left). */
private fun DrawScope.drippingBand(left: Float, right: Float, t: Float, h: Float, fill: Color, drips: List<Pair<Float, Float>>, depth: Float) {
    val b = t + h
    val path =
        Path().apply {
            moveTo(left, t)
            lineTo(right, t)
            lineTo(right, b)
            for ((from, to) in drips) {
                lineTo(from, b)
                val third = (to - from) / 3
                cubicTo(from + third, b + depth, to - third, b + depth, to, b)
            }
            lineTo(left, b)
            close()
        }
    ink(path, fill)
}

/** A band from [x0] to [x1] whose top edge humps up and bottom edge dips, [waves] times. */
private fun Path.wavyEdge(x0: Float, x1: Float, y: Float, waves: Int, bulge: Float) {
    val step = (x1 - x0) / waves
    var x = x0
    repeat(waves) {
        cubicTo(x + step / 3, y + bulge, x + step * 2 / 3, y + bulge, x + step, y)
        x += step
    }
}

private fun DrawScope.lettuce(t: Float, h: Float) {
    val band = h * 10f / 18f
    val scallop = (h - band) / 0.75f
    val path =
        Path().apply {
            moveTo(24f, t)
            lineTo(296f, t)
            lineTo(296f, t + band)
            wavyEdge(296f, 24f, t + band, 8, scallop)
            close()
        }
    ink(path, Art.Lettuce)
    drawLine(Art.LettuceVein, Offset(40f, t + band / 2), Offset(280f, t + band / 2), 4f, StrokeCap.Round)
}

private fun DrawScope.bacon(t: Float, h: Float) {
    val crest = h * 5f / 20f
    val bulge = crest / 0.75f
    val top = t + crest
    val bottom = t + h
    val path =
        Path().apply {
            moveTo(22f, top)
            wavyEdge(22f, 298f, top, 6, -bulge)
            lineTo(298f, bottom)
            wavyEdge(298f, 22f, bottom, 6, -bulge)
            close()
        }
    ink(path, Art.Bacon)
    val fat = Path().apply {
        moveTo(32f, (top + bottom) / 2)
        wavyEdge(32f, 288f, (top + bottom) / 2, 6, -bulge * 0.8f)
    }
    drawPath(fat, Art.BaconFat, style = Stroke(4f, cap = StrokeCap.Round))
}

private fun DrawScope.egg(t: Float, h: Float) {
    val crest = h * 4f / 22f
    val bulge = crest / 0.75f
    val path =
        Path().apply {
            moveTo(44f, t + crest)
            wavyEdge(44f, 276f, t + crest, 4, -bulge)
            lineTo(276f, t + h - crest)
            wavyEdge(276f, 44f, t + h - crest, 4, bulge)
            close()
        }
    ink(path, Color.White)
    val cy = t + h * 8f / 22f
    val yolk = Path().apply { addOval(Rect(122f, cy - 11f, 198f, cy + 11f)) }
    ink(yolk, Art.Yolk)
    drawOval(Color.White.copy(alpha = 0.8f), Offset(139f, cy - 6f), Size(18f, 6f))
}

private fun DrawScope.ham(t: Float, h: Float) {
    val band = h * 14f / 18f
    val bulge = (h - band) / 0.75f
    val path =
        Path().apply {
            moveTo(24f, t)
            lineTo(296f, t)
            lineTo(296f, t + band)
            wavyEdge(296f, 24f, t + band, 4, bulge)
            close()
        }
    ink(path, Art.Ham)
    drawLine(Art.HamFat, Offset(40f, t + h / 3), Offset(260f, t + h / 3), 4f, StrokeCap.Round)
}

/** The sauce from [top]: a thin band under the top bun's lip, its drips running down the last filling. */
private fun DrawScope.drawSauce(color: Color, top: Float) {
    drippingBand(42f, 278f, top, 9f, color, listOf(220f to 206f, 140f to 128f), 11.3f)
}

private fun DrawScope.drawTopBun(top: Float, grumpy: Boolean) {
    val b = top + ArtFrame.TOP_BUN
    val crust =
        Path().apply {
            moveTo(32f, b)
            lineTo(32f, top + 26f)
            cubicTo(32f, top + 8.7f, 48f, top, 80f, top)
            lineTo(240f, top)
            cubicTo(272f, top, 288f, top + 8.7f, 288f, top + 26f)
            lineTo(288f, b)
            cubicTo(288f, b + 1.3f, 285.3f, b + 1.3f, 280f, b)
            lineTo(40f, b)
            cubicTo(34.7f, b + 1.3f, 32f, b + 1.3f, 32f, b)
            close()
        }
    ink(crust, Art.Crust)
    val crumb =
        Path().apply {
            moveTo(48f, top + 50f)
            lineTo(48f, top + 30f)
            cubicTo(48f, top + 18f, 60f, top + 12f, 84f, top + 12f)
            lineTo(236f, top + 12f)
            cubicTo(260f, top + 12f, 272f, top + 18f, 272f, top + 30f)
            lineTo(272f, top + 50f)
            close()
        }
    drawPath(crumb, Art.Crumb)
    val shine = Color.White.copy(alpha = 0.7f)
    drawRoundRect(shine, Offset(66f, top + 20f), Size(80f, 7f), CornerRadius(3.5f))
    drawRoundRect(shine, Offset(156f, top + 20f), Size(14f, 7f), CornerRadius(3.5f))
    if (grumpy) {
        drawCircle(Art.Ink, 4.5f, Offset(132f, top + 35f))
        drawCircle(Art.Ink, 4.5f, Offset(188f, top + 35f))
        val mouth =
            Path().apply {
                moveTo(146f, top + 47f)
                quadraticTo(160f, top + 39f, 174f, top + 47f)
            }
        drawPath(mouth, Art.Ink, style = Stroke(ArtFrame.INK, cap = StrokeCap.Round))
    }
}
