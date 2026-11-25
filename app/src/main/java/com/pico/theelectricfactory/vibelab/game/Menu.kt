package com.pico.theelectricfactory.vibelab.game

import com.pico.theelectricfactory.vibelab.game.Ingredient.*

/**
 * What goes on the board: the fillings, the four sauces, and the bread every sandwich starts and
 * ends with. [thirdRow] ingredients live in the back row of the large tray, used from shift 4.
 */
enum class Ingredient(val isSauce: Boolean = false, val thirdRow: Boolean = false) {
    BREAD,
    HAM,
    SALAMI,
    BACON,
    CHICKEN,
    PATTY,
    EGG,
    CHEESE,
    LETTUCE,
    TOMATO,
    ONION,
    PICKLES,
    AVOCADO,
    PEPPER(thirdRow = true),
    PINEAPPLE(thirdRow = true),
    ANCHOVIES(thirdRow = true),
    MUSHROOM(thirdRow = true),
    KIWI(thirdRow = true),
    CUCUMBER(thirdRow = true),
    KETCHUP(isSauce = true),
    MAYO(isSauce = true),
    MUSTARD(isSauce = true),
    BBQ(isSauce = true),
}

/** One ticket line: an ingredient and how many go on in a row ("x2 Egg"). */
data class RecipeRow(val ingredient: Ingredient, val count: Int)

/**
 * A recipe, fillings listed bottom to top. [name] is its id (English); the text shown is the UI's.
 * Sauces count as fillings. Fillings may repeat — in a row
 * (shown as "x2") or later on — and big recipes (6+ fillings) may have bread in the middle; the
 * bread at both ends is never listed here. [from] is the first shift that serves it.
 */
data class Recipe(val name: String, val fillings: List<Ingredient>, val from: Int = 1) {
    /** Number of fillings: sets the price and the patience. */
    val size: Int
        get() = fillings.size

    /** What actually goes on the board, bottom to top: a slice of bread, the fillings, a slice of bread. */
    val steps: List<Ingredient>
        get() = listOf(Ingredient.BREAD) + fillings + Ingredient.BREAD

    /** The fillings with repeats in a row grouped, for the ticket. */
    val rows: List<RecipeRow>
        get() {
            val out = mutableListOf<RecipeRow>()
            for (f in fillings) {
                val last = out.lastOrNull()
                if (last != null && last.ingredient == f) out[out.lastIndex] = last.copy(count = last.count + 1)
                else out += RecipeRow(f, 1)
            }
            return out
        }

    /** Some filling goes on twice or more in a row. */
    val hasRunOfTwo: Boolean
        get() = rows.any { it.count > 1 }

    /** Some filling comes back later, after something else. */
    val hasRepeatLater: Boolean
        get() = rows.groupingBy { it.ingredient }.eachCount().values.any { it > 1 }

    /** Bread somewhere in the middle. */
    val hasMiddleBread: Boolean
        get() = Ingredient.BREAD in fillings

    val usesThirdRow: Boolean
        get() = fillings.any { it.thirdRow }

    /** Price in pence, set by the number of fillings alone. */
    val price: Int
        get() = priceFor(size)
}

fun priceFor(fillings: Int): Int =
    when (fillings) {
        3 -> 400
        4 -> 550
        5 -> 700
        6 -> 900
        7 -> 1100
        8 -> 1300
        else -> error("No price for $fillings fillings")
    }

object Recipes {
    private fun r(from: Int, name: String, vararg f: Ingredient) = Recipe(name, f.toList(), from)

    val all: List<Recipe> =
        listOf(
            // Shift 1: four fillings, nothing repeats.
            r(1, "BLT Deluxe", BACON, LETTUCE, TOMATO, MAYO),
            r(1, "Ham & Cheese", HAM, CHEESE, PICKLES, MUSTARD),
            r(1, "Egg Mayo", EGG, LETTUCE, TOMATO, MAYO),
            r(1, "Bacon & Egg", EGG, BACON, CHEESE, KETCHUP),
            r(1, "Ploughman's", CHEESE, PICKLES, ONION, LETTUCE),
            r(1, "Chicken Mayo", CHICKEN, LETTUCE, TOMATO, MAYO),
            r(1, "Italian", SALAMI, CHEESE, TOMATO, LETTUCE),
            r(1, "Burger", PATTY, CHEESE, ONION, KETCHUP),
            // Shift 2: five fillings, doubles in a row.
            r(2, "Double Burger", PATTY, PATTY, CHEESE, PICKLES, KETCHUP),
            r(2, "Egg-stra Breakfast", EGG, EGG, BACON, TOMATO, KETCHUP),
            r(2, "Chicken Club", CHICKEN, BACON, LETTUCE, TOMATO, MAYO),
            r(2, "Garden Stack", AVOCADO, TOMATO, ONION, LETTUCE, CHEESE),
            r(2, "Deli Classic", HAM, HAM, CHEESE, PICKLES, MUSTARD),
            r(2, "Salami Double", SALAMI, SALAMI, CHEESE, LETTUCE, MUSTARD),
            r(2, "Avo Toastie", AVOCADO, AVOCADO, EGG, TOMATO, MAYO),
            // Shift 3: five or six; fillings come back later, bread in the middle.
            r(3, "Cheese Lover", CHEESE, HAM, CHEESE, TOMATO, MUSTARD),
            r(3, "Big Breakfast", EGG, BACON, HAM, CHEESE, TOMATO, KETCHUP),
            r(3, "Triple Club", CHICKEN, LETTUCE, MAYO, BREAD, BACON, TOMATO),
            r(3, "BBQ Chicken Deluxe", CHICKEN, BACON, CHEESE, ONION, LETTUCE, BBQ),
            r(3, "The Works", PATTY, BACON, EGG, CHEESE, ONION, BBQ),
            r(3, "Pickle Party", PICKLES, PICKLES, HAM, CHEESE, PICKLES, MUSTARD),
            r(3, "Bacon Lover", BACON, BACON, EGG, CHEESE, BACON),
            r(3, "Super Deli", HAM, SALAMI, CHEESE, AVOCADO, LETTUCE, MUSTARD),
            r(3, "Double Decker", PATTY, CHEESE, BREAD, PATTY, CHEESE, KETCHUP),
            // Shift 4: six or seven, with the third row.
            r(4, "Hawaiian", HAM, PINEAPPLE, CHEESE, PINEAPPLE, TOMATO, MAYO),
            r(4, "Garden Party", CUCUMBER, CUCUMBER, LETTUCE, TOMATO, AVOCADO, PEPPER),
            r(4, "Mushroom Melt", MUSHROOM, CHEESE, ONION, MUSHROOM, PATTY, BBQ),
            r(4, "Sailor's Stack", ANCHOVIES, EGG, LETTUCE, TOMATO, ONION, MAYO),
            r(4, "Tropical Chicken", CHICKEN, PINEAPPLE, PEPPER, LETTUCE, KIWI, MAYO),
            r(4, "Spicy Deli", SALAMI, PEPPER, PEPPER, CHEESE, ONION, PICKLES, MUSTARD),
            r(4, "Veggie Tower", CUCUMBER, TOMATO, BREAD, MUSHROOM, PEPPER, AVOCADO, LETTUCE),
            r(4, "Fruit Stack", KIWI, KIWI, PINEAPPLE, CHEESE, KIWI, MAYO),
            // Shift 5: seven or eight, triples too.
            r(5, "Mega Club", CHICKEN, BACON, LETTUCE, BREAD, HAM, CHEESE, TOMATO, MAYO),
            r(5, "Mediterranean", ANCHOVIES, PEPPER, CUCUMBER, TOMATO, ONION, CHEESE, LETTUCE),
            r(5, "Breakfast Tower", EGG, EGG, BACON, MUSHROOM, BREAD, EGG, PATTY, KETCHUP),
            r(5, "Hawaiian Deluxe", PATTY, PINEAPPLE, CHEESE, BACON, PINEAPPLE, ONION, BBQ),
            r(5, "Kitchen Sink", HAM, SALAMI, PEPPER, MUSHROOM, CHEESE, BREAD, CUCUMBER, MUSTARD),
            r(5, "Triple Mushroom", MUSHROOM, MUSHROOM, MUSHROOM, CHEESE, ONION, PATTY, BBQ),
        )

    /**
     * What a shift serves: its own recipes and the previous shift's, so each shift keeps a little of
     * the last one. Shifts with the third row only serve recipes that use it.
     */
    fun forShift(number: Int, thirdRow: Boolean): List<Recipe> =
        all.filter { it.from == number || it.from == number - 1 }
            .filter { !thirdRow || it.usesThirdRow }

    /** Every recipe of shifts 1 to [number], mixed: Chill mode's menu. */
    fun upTo(number: Int): List<Recipe> = all.filter { it.from <= number }
}

/**
 * One shift of the career. Money is in pence, times in seconds.
 *
 * Patience for an order is [basePatience] + [patiencePerFilling] × its number of fillings.
 * [shuffles]: the trays now and then swap places for a while. [thirdRow]: the large tray, with the
 * back row of extra ingredients, is on the counter. [vips]: now and then a VIP comes in (see
 * [VIP_CHANCE]). [boards]: how many sandwiches are built at once.
 *
 * Rush mode ([Rush]) is a shift too, rebuilt every stage: [rushCap] > 0 marks it (the highest shift
 * unlocked when it started, which caps its dynamics), [rushStage] is how far it has got, and [pool]
 * is the shift whose recipes it serves. Chill mode ([Chill]) is one too: [chill] marks it, and its
 * [pool] is the highest shift unlocked — it serves every recipe up to it.
 */
data class Shift(
    val number: Int,
    val durationSec: Float,
    val goal: Int,
    val maxOrders: Int,
    val arrivalMinSec: Float,
    val arrivalMaxSec: Float,
    val patiencePerFilling: Float,
    val shuffles: Boolean = false,
    val thirdRow: Boolean = false,
    val vips: Boolean = false,
    val boards: Int = 1,
    val basePatience: Float = 10f,
    val rushCap: Int = 0,
    val rushStage: Int = 0,
    val pool: Int = number,
    val chill: Boolean = false,
) {
    val recipePool: List<Recipe>
        get() = if (chill) Recipes.upTo(pool) else Recipes.forShift(pool, thirdRow)

    /** Rush mode: endless, its clock counts up, it ends only when the stars run out. */
    val isRush: Boolean
        get() = rushCap > 0

    /** Rush or Chill mode: no time limit, the clock counts up. */
    val endless: Boolean
        get() = isRush || chill

    fun patienceFor(recipe: Recipe): Float = basePatience + patiencePerFilling * recipe.size
}

object Shifts {
    // Longer recipes take longer to build. Goals are the till alone (there are no tips).
    val all: List<Shift> =
        listOf(
            Shift(1, 90f, 1700, 2, 12f, 15f, 7f),
            Shift(2, 120f, 3500, 3, 11.5f, 14.5f, 6.5f),
            Shift(3, 180f, 6000, 3, 11f, 14f, 6f, shuffles = true),
            Shift(4, 240f, 9500, 3, 10.5f, 13.5f, 6f, shuffles = true, thirdRow = true, vips = true),
            Shift(5, 300f, 12500, 3, 10f, 13f, 5.5f, shuffles = true, thirdRow = true, vips = true, boards = 2),
        )

    fun byNumber(n: Int): Shift = all.first { it.number == n }

    val count: Int
        get() = all.size
}
