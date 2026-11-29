package dev.kinetic.local

import dev.kinetic.analytics.Dish
import dev.kinetic.analytics.Food
import dev.kinetic.analytics.FoodSource
import dev.kinetic.analytics.MealItem
import dev.kinetic.analytics.StarterFoods
import dev.kinetic.health.LogKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID

data class SavedMeal(val logId: String, val title: String, val startMs: Long, val items: List<MealItemEntity>) {
    val kcal get() = items.sumOf { it.kcal }
}

/**
 * Food: the dish database (your saved dishes first, then the starter table), confirmed meals with their items,
 * meal photos in app storage, and quick actions (repeat yesterday, water). Nothing is saved until you confirm.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FoodRepository(private val holder: DatabaseHolder, private val logs: LogRepository, private val photoDir: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = holder.db.filterNotNull().map { it.dao() }
    private suspend fun d() = dao.first()

    val savedDishes: Flow<List<Dish>> = dao.flatMapLatest { it.observeSavedDishes() }.map { l -> l.map(::toDish) }
    val dishes: Flow<List<Dish>> = savedDishes.map { it + StarterFoods.all }

    private fun toDish(e: SavedDishEntity) = Dish(e.id, e.name, e.aliases.split('|').filter { it.isNotBlank() }, e.kcal100, e.protein100, e.carbs100, e.fat100, e.portionName, e.portionGrams, 0.1, FoodSource.SAVED)

    /** Saves a dish as yours (from a barcode product, a corrected item or manual entry). Returns its id. */
    suspend fun saveDish(d: Dish, name: String = d.name, aliases: List<String> = d.aliases): String {
        val id = if (d.source == FoodSource.SAVED) d.id else "u:" + UUID.randomUUID().toString().take(8)
        d().upsertSavedDish(SavedDishEntity(id, name.trim(), (aliases + listOf(d.name)).distinct().filter { it != name }.joinToString("|"),
            d.kcal100, d.protein100, d.carbs100, d.fat100, d.portionName, d.portionGrams))
        return id
    }
    suspend fun deleteDish(id: String) = d().deleteSavedDish(id)

    /** Confirmed meal → MEAL log (kcal = sum of items) + items + optional photo. Replaces items when editing. */
    suspend fun saveMeal(existingId: String?, title: String?, startMs: Long, items: List<MealItem>, photo: File? = null, mealType: String? = null): String {
        require(items.isNotEmpty())
        val totals = Food.totals(items)
        val name = title?.takeIf { it.isNotBlank() } ?: items.joinToString(", ") { it.dish.name }.take(80)
        val id = logs.save(existingId, LogKind.MEAL, null, name, startMs, startMs + 15 * 60_000L, kcal = totals.kcal, mealType = mealType)
        val db = d()
        db.deleteMealItems(id)
        db.insertMealItems(items.map { i ->
            MealItemEntity(0, id, i.dish.name, i.dish.id, i.grams, i.kcal, i.kcalLow, i.kcalHigh, i.protein, i.carbs, i.fat, i.dish.source.name, i.confidence, i.recognisedAs)
        })
        items.filter { it.dish.source == FoodSource.SAVED }.forEach { db.useSavedDish(it.dish.id, clock()) }
        photo?.let { db.upsertMealPhoto(MealPhotoEntity(id, it.absolutePath, clock())) }
        return id
    }

    fun items(logId: String): Flow<List<MealItemEntity>> = dao.flatMapLatest { it.observeMealItems(logId) }
    fun photo(logId: String): Flow<MealPhotoEntity?> = dao.flatMapLatest { it.observeMealPhoto(logId) }

    suspend fun deletePhoto(logId: String) {
        val db = d(); db.mealPhotos().firstOrNull { it.logId == logId }?.let { File(it.path).delete() }; db.deleteMealPhoto(logId)
    }

    /** Deletes every stored meal photo (meals and their numbers stay). Returns how many files were removed. */
    suspend fun deleteAllPhotos(): Int {
        val db = d(); val all = db.mealPhotos()
        all.forEach { File(it.path).delete(); db.deleteMealPhoto(it.logId) }
        photoDir.listFiles()?.forEach { it.delete() }
        return all.size
    }

    fun newPhotoFile(): File { photoDir.mkdirs(); return File(photoDir, "meal-${clock()}.jpg") }

    /** Meals in a window, with their items. */
    fun meals(fromMs: Long, toMs: Long): Flow<List<SavedMeal>> = logs.logs(fromMs, toMs).map { l ->
        val meals = l.filter { it.kind == LogKind.MEAL.name && !it.deleted }
        val items = if (meals.isEmpty()) emptyList() else d().mealItems(meals.map { it.id })
        meals.map { m -> SavedMeal(m.id, m.title ?: "Meal", m.startMs, items.filter { it.logId == m.id }) }.sortedBy { it.startMs }
    }

    /** Copies a past meal's items to a new meal at [atMs] (same time of day). */
    suspend fun repeat(meal: SavedMeal, atMs: Long, dishes: List<Dish>): String? {
        if (meal.items.isEmpty()) return null
        val byId = dishes.associateBy { it.id }
        val items = meal.items.map { e ->
            val dish = byId[e.dishId] ?: Dish(e.dishId, e.name, emptyList(), e.kcal / e.grams * 100, e.protein / e.grams * 100, e.carbs / e.grams * 100, e.fat / e.grams * 100,
                "${e.grams.toInt()} g", e.grams, if (e.kcal > 0) (e.kcalHigh - e.kcal) / e.kcal else 0.25, runCatching { FoodSource.valueOf(e.source) }.getOrDefault(FoodSource.MANUAL))
            MealItem(dish, e.grams, null, null)
        }
        return saveMeal(null, meal.title, atMs, items)
    }

    suspend fun water(ml: Double, atMs: Long = clock()) = logs.save(null, LogKind.WATER, null, "Water", atMs, atMs, ml = ml)
}
