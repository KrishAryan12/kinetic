package dev.kinetic.analytics

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class FoodSource(val label: String) { SAVED("Your saved dish"), STARTER("Kinetic starter table (approximate)"), BARCODE("Open Food Facts"), MANUAL("Entered by you"), ESTIMATE("On-device AI estimate") }

/**
 * A food with nutrition per 100 g and one household portion. [spread] is the relative uncertainty of a typical
 * serving (home recipes vary): calories are always shown as a range kcal × (1 ± spread).
 */
data class Dish(
    val id: String, val name: String, val aliases: List<String>,
    val kcal100: Double, val protein100: Double, val carbs100: Double, val fat100: Double,
    val portionName: String, val portionGrams: Double, val spread: Double, val source: FoodSource,
)

/** One line on the confirmation screen. [confidence] comes from the recogniser (0–1), null when you added it. */
data class MealItem(val dish: Dish, val grams: Double, val confidence: Double?, val recognisedAs: String?) {
    val kcal get() = dish.kcal100 * grams / 100
    val kcalLow get() = kcal * (1 - dish.spread)
    val kcalHigh get() = kcal * (1 + dish.spread)
    val protein get() = dish.protein100 * grams / 100
    val carbs get() = dish.carbs100 * grams / 100
    val fat get() = dish.fat100 * grams / 100
}

data class MealTotals(val kcal: Double, val low: Double, val high: Double, val protein: Double, val carbs: Double, val fat: Double) {
    fun rangeText() = "${(low / 10).roundToInt() * 10}–${(high / 10).roundToInt() * 10} kcal"
}

/**
 * What the on-device model returns for one item: a name, the visible portion, its weight, and (v2) its own estimate
 * of calories and macros for that portion. The estimate is only used when the dish isn't in a table (see [Food.match]).
 */
data class Recognised(
    val name: String, val portion: String?, val grams: Double?, val confidence: Double,
    val kcal: Double? = null, val protein: Double? = null, val carbs: Double? = null, val fat: Double? = null,
)

object Food {
    const val VERSION = 2

    fun totals(items: List<MealItem>) = MealTotals(
        items.sumOf { it.kcal }, items.sumOf { it.kcalLow }, items.sumOf { it.kcalHigh },
        items.sumOf { it.protein }, items.sumOf { it.carbs }, items.sumOf { it.fat },
    )

    fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Word-overlap score with a bonus for exact name/alias match; 0..1. */
    fun score(query: String, d: Dish): Double {
        val q = norm(query); if (q.isEmpty()) return 0.0
        val names = (listOf(d.name) + d.aliases).map(::norm)
        if (q in names) return 1.0
        val qw = q.split(' ').toSet()
        return names.maxOf { n ->
            val nw = n.split(' ').toSet()
            val inter = qw.intersect(nw).size.toDouble()
            val jacc = inter / (qw.union(nw).size)
            val contain = if (n.contains(q) || q.contains(n)) 0.25 else 0.0
            min(0.99, jacc + contain)
        }
    }

    /** Saved dishes win ties; ranked by score. */
    fun search(query: String, db: List<Dish>, limit: Int = 8): List<Pair<Dish, Double>> =
        db.map { it to score(query, it) + if (it.source == FoodSource.SAVED) 0.05 else 0.0 }
            .filter { it.second >= 0.3 }.sortedByDescending { it.second }.take(limit)

    /**
     * Model output -> items (v2). A dish found in your saved dishes or the table uses those values (more consistent
     * than any model). Otherwise the model's own estimate becomes an item marked "On-device AI estimate", with a
     * wider range. Only items with neither a match nor a plausible estimate are returned as unknown, to ask you.
     */
    fun match(rec: List<Recognised>, db: List<Dish>): Pair<List<MealItem>, List<Recognised>> {
        val items = mutableListOf<MealItem>(); val unknown = mutableListOf<Recognised>()
        rec.forEach { r ->
            val best = search(r.name, db, 1).firstOrNull()
            val est = estimateDish(r)
            when {
                best != null && best.second >= 0.5 -> items += MealItem(best.first, portionGrams(r, best.first), (r.confidence * min(1.0, best.second)).coerceIn(0.0, 1.0), r.name)
                est != null -> items += MealItem(est, est.portionGrams, (r.confidence * 0.8).coerceIn(0.0, 1.0), r.name)
                else -> unknown += r
            }
        }
        return items to unknown
    }

    /**
     * The model's own estimate as a dish, if it's physically plausible: 20-1500 g, and an energy density between
     * 15 and 900 kcal per 100 g (water to pure fat). Macros are kept only if their energy roughly agrees (within 35 %).
     */
    fun estimateDish(r: Recognised): Dish? {
        val g = r.grams?.takeIf { it in 20.0..1500.0 } ?: return null
        val kcal = r.kcal?.takeIf { it > 0 } ?: return null
        val density = kcal / g * 100
        if (density !in 15.0..900.0) return null
        val p = r.protein ?: 0.0; val c = r.carbs ?: 0.0; val f = r.fat ?: 0.0
        val macroKcal = 4 * p + 4 * c + 9 * f
        val macrosOk = macroKcal > 0 && kotlin.math.abs(macroKcal - kcal) / kcal <= 0.35
        val scale = 100 / g
        return Dish(
            "e:" + norm(r.name).replace(' ', '_'), r.name.trim().replaceFirstChar { it.uppercase() }, emptyList(),
            density, if (macrosOk) p * scale else 0.0, if (macrosOk) c * scale else 0.0, if (macrosOk) f * scale else 0.0,
            r.portion?.let { "$it (${g.toInt()} g)" } ?: "${g.toInt()} g", g, 0.35, FoodSource.ESTIMATE,
        )
    }

    /** Model's grams if plausible (20–1500 g), else count × portion when it says "2 rotis", else one portion. */
    fun portionGrams(r: Recognised, d: Dish): Double {
        r.grams?.takeIf { it in 20.0..1500.0 }?.let { return it }
        val count = r.portion?.let { Regex("(\\d+(?:\\.\\d+)?)").find(it)?.value?.toDoubleOrNull() }?.takeIf { it in 0.25..10.0 }
        val half = r.portion?.lowercase()?.contains("half") == true
        return d.portionGrams * (count ?: if (half) 0.5 else 1.0)
    }

    /** Parses the model's reply. Accepts a JSON array/object or "name | portion | grams | confidence" lines. Never throws. */
    fun parse(reply: String): List<Recognised> {
        val out = mutableListOf<Recognised>()
        val obj = Regex("\\{[^{}]*\\}")
        obj.findAll(reply).forEach { m ->
            val t = m.value
            fun str(k: String) = Regex("\"$k\"\\s*:\\s*\"([^\"]*)\"").find(t)?.groupValues?.get(1)
            fun num(k: String) = Regex("\"$k\"\\s*:\\s*\"?([0-9.]+)").find(t)?.groupValues?.get(1)?.toDoubleOrNull()
            val name = str("name") ?: str("dish") ?: return@forEach
            out += Recognised(name.trim(), str("portion"), num("grams"), (num("confidence") ?: 0.5).let { if (it > 1) it / 100 else it }.coerceIn(0.0, 1.0),
                kcal = num("kcal") ?: num("calories"), protein = num("protein"), carbs = num("carbs"), fat = num("fat"))
        }
        if (out.isEmpty()) reply.lines().map { it.trim().trimStart('-', '*', '•', ' ') }.filter { it.contains('|') }.forEach { l ->
            val p = l.split('|').map { it.trim() }
            if (p[0].isNotEmpty() && !p[0].equals("name", true)) out += Recognised(p[0], p.getOrNull(1), p.getOrNull(2)?.filter { it.isDigit() || it == '.' }?.toDoubleOrNull(), p.getOrNull(3)?.toDoubleOrNull()?.let { if (it > 1) it / 100 else it } ?: 0.5)
        }
        return out.filter { it.name.length in 2..60 }.distinctBy { norm(it.name) }.take(8)
    }

    /**
     * v2: also asks for calories and macros of the visible portion, used only when a dish isn't in a table. Size cues
     * (a dinner plate is about 26 cm, a katori holds about 150 g, a roti weighs about 40 g) anchor the gram estimate.
     */
    const val PROMPT = "You are a careful nutritionist looking at a photo of one meal, often Indian home food. " +
        "List each distinct dish or food item you can see, and nothing you cannot see. " +
        "For each, give a common name (e.g. \"dal tadka\", \"jeera rice\", \"roti\", \"paneer butter masala\", \"grilled chicken\"), the visible portion " +
        "in household units (e.g. \"2 rotis\", \"1 katori\", \"1 plate\"), and its weight in grams. Use size cues: a dinner plate is about 26 cm across, " +
        "a katori holds about 150 g, one roti weighs about 40 g, a cupped handful of rice is about 50 g. Then estimate, for that portion only, " +
        "the calories (kcal) and grams of protein, carbs and fat, allowing for visible oil, ghee or cream. Give your confidence from 0 to 1. " +
        "Reply only with a JSON array like " +
        "[{\"name\":\"dal tadka\",\"portion\":\"1 katori\",\"grams\":150,\"kcal\":180,\"protein\":9,\"carbs\":21,\"fat\":6,\"confidence\":0.8}]. " +
        "If there is no food, reply []."
}

/** Meal timing/size features per day (Explore already has meals, kcal, last meal); this adds late-meal flags. */
object MealTiming {
    /** Minutes between the last meal and bedtime, or null. Positive = meal before bed. */
    fun gapToBed(lastMealMs: Long?, bedMs: Long?): Int? = if (lastMealMs == null || bedMs == null || bedMs < lastMealMs) null else ((bedMs - lastMealMs) / 60_000).toInt()
    fun lateMeal(gapMin: Int?) = gapMin != null && gapMin < 120
    fun clampKcal(v: Double) = max(0.0, min(v, 5000.0))
}
