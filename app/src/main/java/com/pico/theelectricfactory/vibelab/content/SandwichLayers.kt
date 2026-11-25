package com.pico.theelectricfactory.vibelab.content

import com.pico.theelectricfactory.vibelab.game.Ingredient
import com.pico.theelectricfactory.vibelab.game.Recipe

/**
 * The order card's sandwich comes in three heights only, whatever the recipe's real size, each
 * drawing at most [layers] fillings.
 */
internal enum class SandwichSize(val layers: Int) {
    SMALL(3),
    MEDIUM(4),
    LARGE(5);

    companion object {
        fun of(fillings: Int): SandwichSize =
            when {
                fillings <= 4 -> SMALL
                fillings <= 6 -> MEDIUM
                else -> LARGE
            }
    }
}

/**
 * What the card draws of a recipe: [layers], bottom to top (the end slices of bread are not in it),
 * and the recipe's first [sauce], drawn as drips under the top bun rather than as a layer.
 */
internal data class SandwichLook(val size: SandwichSize, val layers: List<Ingredient>, val sauce: Ingredient?)

/**
 * Picks the fillings that say which sandwich it is. Sauces never take a layer. While there are more
 * fillings than the size draws, repeats go first (the last one first), then the least telling
 * fillings ([SIGNATURE] order, the later one on a tie). What is kept stays in the recipe's order, so
 * the art never contradicts the ticket — and a short recipe keeps its repeats (two patties).
 */
internal fun sandwichLook(recipe: Recipe): SandwichLook {
    val size = SandwichSize.of(recipe.size)
    val kept = recipe.fillings.filterNot { it.isSauce }.toMutableList()
    while (kept.size > size.layers) {
        val repeat = kept.indices.lastOrNull { i -> kept.subList(0, i).contains(kept[i]) }
        val drop = repeat ?: kept.indices.maxWith(compareBy<Int> { SIGNATURE.indexOf(kept[it]) }.thenBy { it })
        kept.removeAt(drop)
    }
    return SandwichLook(size, kept, recipe.fillings.firstOrNull { it.isSauce })
}

/** Most telling first: what a customer would name the sandwich after. */
private val SIGNATURE: List<Ingredient> =
    listOf(
        Ingredient.PATTY,
        Ingredient.CHICKEN,
        Ingredient.HAM,
        Ingredient.SALAMI,
        Ingredient.BACON,
        Ingredient.EGG,
        Ingredient.ANCHOVIES,
        Ingredient.BREAD,
        Ingredient.CHEESE,
        Ingredient.PINEAPPLE,
        Ingredient.KIWI,
        Ingredient.MUSHROOM,
        Ingredient.AVOCADO,
        Ingredient.PEPPER,
        Ingredient.PICKLES,
        Ingredient.CUCUMBER,
        Ingredient.TOMATO,
        Ingredient.ONION,
        Ingredient.LETTUCE,
    )
