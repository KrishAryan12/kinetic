package dev.kinetic.analytics

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class FoodSource(val label: String) { SAVED("Your saved dish"), STARTER("Kinetic starter table (approximate)"), BARCODE("Open Food Facts"), MANUAL("Entered by you") }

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

/** What the on-device model may return: a dish name and a portion, never calories. */
data class Recognised(val name: String, val portion: String?, val grams: Double?, val confidence: Double)

object Food {
    const val VERSION = 1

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

    /** Model output → items. Unknown dishes are returned separately so the screen can ask you. */
    fun match(rec: List<Recognised>, db: List<Dish>): Pair<List<MealItem>, List<Recognised>> {
        val items = mutableListOf<MealItem>(); val unknown = mutableListOf<Recognised>()
        rec.forEach { r ->
            val best = search(r.name, db, 1).firstOrNull()
            if (best == null || best.second < 0.5) unknown += r
            else items += MealItem(best.first, portionGrams(r, best.first), (r.confidence * min(1.0, best.second)).coerceIn(0.0, 1.0), r.name)
        }
        return items to unknown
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
            out += Recognised(name.trim(), str("portion"), num("grams"), (num("confidence") ?: 0.5).let { if (it > 1) it / 100 else it }.coerceIn(0.0, 1.0))
        }
        if (out.isEmpty()) reply.lines().map { it.trim().trimStart('-', '*', '•', ' ') }.filter { it.contains('|') }.forEach { l ->
            val p = l.split('|').map { it.trim() }
            if (p[0].isNotEmpty() && !p[0].equals("name", true)) out += Recognised(p[0], p.getOrNull(1), p.getOrNull(2)?.filter { it.isDigit() || it == '.' }?.toDoubleOrNull(), p.getOrNull(3)?.toDoubleOrNull()?.let { if (it > 1) it / 100 else it } ?: 0.5)
        }
        return out.filter { it.name.length in 2..60 }.distinctBy { norm(it.name) }.take(8)
    }

    const val PROMPT = "You are looking at a photo of a meal, probably Indian. List each distinct dish or food item you can see. " +
        "For each, give a common name (e.g. \"dal tadka\", \"jeera rice\", \"roti\", \"paneer butter masala\"), the visible portion in household units " +
        "(e.g. \"2 rotis\", \"1 katori\", \"1 plate\"), your estimate of the weight in grams, and your confidence from 0 to 1. " +
        "Do not estimate calories. Reply only with a JSON array like " +
        "[{\"name\":\"dal tadka\",\"portion\":\"1 katori\",\"grams\":150,\"confidence\":0.8}]. If there is no food, reply []."
}

/** Meal timing/size features per day (Explore already has meals, kcal, last meal); this adds late-meal flags. */
object MealTiming {
    /** Minutes between the last meal and bedtime, or null. Positive = meal before bed. */
    fun gapToBed(lastMealMs: Long?, bedMs: Long?): Int? = if (lastMealMs == null || bedMs == null || bedMs < lastMealMs) null else ((bedMs - lastMealMs) / 60_000).toInt()
    fun lateMeal(gapMin: Int?) = gapMin != null && gapMin < 120
    fun clampKcal(v: Double) = max(0.0, min(v, 5000.0))
}
