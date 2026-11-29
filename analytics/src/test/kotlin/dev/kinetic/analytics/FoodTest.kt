package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodTest {
    private val db = StarterFoods.all

    @Test fun starterTableIsSane() {
        assertTrue(db.size >= 80)
        assertEquals(db.size, db.map { it.id }.toSet().size)
        db.forEach { d ->
            // Atwater check: 4·P + 4·C + 9·F within 25 % of stated kcal (alcohol excepted).
            val atwater = 4 * d.protein100 + 4 * d.carbs100 + 9 * d.fat100
            if (d.id != "s:beer") assertTrue("${d.name}: $atwater vs ${d.kcal100}", kotlin.math.abs(atwater - d.kcal100) / d.kcal100 < 0.25)
            assertTrue(d.portionGrams > 0 && d.spread in 0.0..0.5)
        }
    }

    @Test fun searchFindsAliasesAndPrefersSaved() {
        assertEquals("s:roti", Food.search("chapati", db).first().first.id)
        assertEquals("s:dal", Food.search("Dal Tadka", db).first().first.id)
        assertEquals("s:paneer_butter_masala", Food.search("paneer makhani", db).first().first.id)
        val mine = Dish("u:1", "Mom's dal", listOf("dal tadka"), 120.0, 6.0, 14.0, 4.0, "1 katori", 150.0, 0.15, FoodSource.SAVED)
        assertEquals("u:1", Food.search("dal tadka", db + mine).first().first.id)
        assertTrue(Food.search("zzzz", db).isEmpty())
    }

    @Test fun parseJsonAndLines() {
        val j = Food.parse("Sure! [{\"name\":\"dal tadka\",\"portion\":\"1 katori\",\"grams\":150,\"confidence\":0.8},{\"name\":\"roti\",\"portion\":\"2 rotis\",\"grams\":\"80\",\"confidence\":90}]")
        assertEquals(2, j.size); assertEquals(150.0, j[0].grams!!, 1e-9); assertEquals(0.9, j[1].confidence, 1e-9)
        val l = Food.parse("- jeera rice | 1 plate | 200 | 0.7\n- raita | 1 katori | 120 | 0.6")
        assertEquals(listOf("jeera rice", "raita"), l.map { it.name })
        assertTrue(Food.parse("[]").isEmpty()); assertTrue(Food.parse("no food here").isEmpty())
    }

    @Test fun matchPortionsAndRanges() {
        val (items, unknown) = Food.match(listOf(Recognised("roti", "2 rotis", null, 0.9), Recognised("dal tadka", "1 katori", 150.0, 0.8), Recognised("mystery thing", null, null, 0.4)), db)
        assertEquals(2, items.size); assertEquals(1, unknown.size)
        val roti = items.first { it.dish.id == "s:roti" }
        assertEquals(80.0, roti.grams, 1e-9)
        val t = Food.totals(items)
        assertEquals(297 * 0.8 + 105 * 1.5, t.kcal, 1e-6)
        assertTrue(t.low < t.kcal && t.high > t.kcal)
        // Implausible model grams fall back to the portion.
        assertEquals(40.0, Food.portionGrams(Recognised("roti", null, 5000.0, 0.5), db.first { it.id == "s:roti" }), 1e-9)
    }
}
