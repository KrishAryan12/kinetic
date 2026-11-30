package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodV2Test {
    private val db = StarterFoods.all

    @Test fun `unknown dish with a plausible estimate becomes an AI-estimate item`() {
        val r = Recognised("khao suey", "1 bowl", 350.0, 0.7, kcal = 420.0, protein = 18.0, carbs = 45.0, fat = 18.0)
        val (items, unknown) = Food.match(listOf(r), db)
        assertTrue(unknown.isEmpty())
        val it = items.single()
        assertEquals(FoodSource.ESTIMATE, it.dish.source)
        assertEquals(420.0, it.kcal, 1e-6)
        assertEquals(18.0, it.protein, 1e-6)
        assertTrue(it.kcalHigh > it.kcal * 1.3) // wide range for an estimate
    }

    @Test fun `known dish uses the table, not the model`() {
        val r = Recognised("roti", "2 rotis", 80.0, 0.9, kcal = 400.0)
        val it = Food.match(listOf(r), db).first.single()
        assertEquals(FoodSource.STARTER, it.dish.source)
        assertEquals(297.0 * 80 / 100, it.kcal, 1e-6)
    }

    @Test fun `implausible estimates are rejected`() {
        assertNull(Food.estimateDish(Recognised("x", null, 100.0, 0.5, kcal = 2000.0))) // 2000 kcal/100 g
        assertNull(Food.estimateDish(Recognised("x", null, 5.0, 0.5, kcal = 20.0)))      // 5 g
        assertNull(Food.estimateDish(Recognised("x", null, 100.0, 0.5)))                // no kcal
    }

    @Test fun `macros that disagree with calories are dropped`() {
        val d = Food.estimateDish(Recognised("x", null, 100.0, 0.5, kcal = 300.0, protein = 1.0, carbs = 1.0, fat = 1.0))!!
        assertEquals(0.0, d.protein100, 1e-9); assertEquals(300.0, d.kcal100, 1e-9)
    }

    @Test fun `parse reads calories and macros`() {
        val r = Food.parse("[{\"name\":\"dal tadka\",\"portion\":\"1 katori\",\"grams\":150,\"kcal\":180,\"protein\":9,\"carbs\":21,\"fat\":6,\"confidence\":0.8}]").single()
        assertEquals(180.0, r.kcal!!, 1e-9); assertEquals(9.0, r.protein!!, 1e-9); assertEquals(6.0, r.fat!!, 1e-9)
    }

    @Test fun `table ids are unique`() {
        assertEquals(db.size, db.map { it.id }.toSet().size)
    }
}
