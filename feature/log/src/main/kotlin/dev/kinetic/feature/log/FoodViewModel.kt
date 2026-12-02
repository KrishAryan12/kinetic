package dev.kinetic.feature.log

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kinetic.analytics.Dish
import dev.kinetic.analytics.Food
import dev.kinetic.analytics.FoodSource
import dev.kinetic.analytics.MealItem
import dev.kinetic.analytics.Recognised
import dev.kinetic.food.FoodRecognizer
import dev.kinetic.food.ModelState
import dev.kinetic.food.OpenFoodFacts
import dev.kinetic.food.Recognition
import dev.kinetic.local.FoodRepository
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.SavedMeal
import dev.kinetic.local.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

sealed interface FoodStage {
    data object Pick : FoodStage
    data class Working(val text: String, val photo: File? = null) : FoodStage
    /** Editable confirmation. Nothing is saved until [FoodViewModel.confirm]. */
    data class Confirm(
        val items: List<MealItem>, val unknown: List<Recognised>, val photo: File?, val note: String?,
        val atMs: Long, val title: String = "",
    ) : FoodStage
    data class Saved(val logId: String, val kcal: Double) : FoodStage
}

@HiltViewModel
class FoodViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val food: FoodRepository,
    private val repo: HealthRepository,
    private val settings: Settings,
    private val recognizer: FoodRecognizer,
    private val off: OpenFoodFacts,
    private val actions: LogActions,
) : ViewModel() {
    val stage = MutableStateFlow<FoodStage>(FoodStage.Pick)
    val model = MutableStateFlow<ModelState>(ModelState.Checking)
    val dishes: StateFlow<List<Dish>> = food.dishes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val saved: StateFlow<List<Dish>> = food.savedDishes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val barcodeOn: StateFlow<Boolean> = settings.barcodeLookup.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val yesterday: StateFlow<List<SavedMeal>> = run {
        val y = repo.today().minusDays(1)
        food.meals(repo.dayStartMs(y), repo.dayStartMs(y.plusDays(1))).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    }
    val message = MutableStateFlow<String?>(null)

    /** The last two weeks of meals, newest first, for the "Your meals" strip (tap to log again). */
    val recent: StateFlow<List<SavedMeal>> = run {
        val t = repo.today()
        food.meals(repo.dayStartMs(t.minusDays(13)), repo.dayStartMs(t.plusDays(1)))
            .map { l -> l.filter { it.items.isNotEmpty() }.sortedByDescending { it.startMs }.take(16) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    }
    fun photo(logId: String) = food.photo(logId)

    init { viewModelScope.launch { model.value = recognizer.state() } }

    fun downloadModel() = viewModelScope.launch { recognizer.download().collect { model.value = it } }

    fun newPhotoFile(): File = food.newPhotoFile()

    /** Camera wrote into [file] (already in app storage). */
    fun onCameraPhoto(file: File) = viewModelScope.launch { if (file.length() > 0) recognise(file) else stage.value = FoodStage.Pick }

    /** Picked from the gallery: copy into app storage first, so the meal keeps its own deletable copy. */
    fun onPickedPhoto(uri: Uri) = viewModelScope.launch {
        val f = food.newPhotoFile()
        val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } } }.isSuccess }
        if (ok) recognise(f) else message.value = "Couldn't open that photo."
    }

    private suspend fun recognise(f: File) {
        stage.value = FoodStage.Working("Reading your plate", f)
        val bmp: Bitmap? = withContext(Dispatchers.IO) {
            runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ ->
                val m = maxOf(info.size.width, info.size.height); if (m > 1600) d.setTargetSampleSize(m / 1024)
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            } }.getOrNull()
        }
        val now = System.currentTimeMillis()
        if (bmp == null) { stage.value = FoodStage.Confirm(emptyList(), emptyList(), f, "Couldn't read the image. Add the items yourself.", now); return }
        if (model.value !is ModelState.Ready) model.value = recognizer.state()
        if (model.value !is ModelState.Ready) {
            stage.value = FoodStage.Confirm(emptyList(), emptyList(), f, "Gemini Nano isn't ready on this phone, so add the items yourself. The photo is kept with the meal.", now); return
        }
        when (val r = recognizer.recognise(bmp)) {
            is Recognition.Ok -> {
                val (items, unknown) = Food.match(r.items, dishes.value)
                val note = when {
                    r.items.isEmpty() -> "Gemini Nano didn't see any food. Add items yourself."
                    else -> "Found ${r.items.size} item${if (r.items.size == 1) "" else "s"} in ${"%.1f".format(r.ms / 1000.0)} s on device" + (r.modelName?.let { " ($it)" } ?: "") +
                        ". Adjust portions if they look off; the photo model can be wrong."
                }
                stage.value = FoodStage.Confirm(items, unknown, f, note, now)
            }
            is Recognition.Failed -> stage.value = FoodStage.Confirm(emptyList(), emptyList(), f, r.reason, now)
        }
    }

    fun manual() { stage.value = FoodStage.Confirm(emptyList(), emptyList(), null, null, System.currentTimeMillis()) }

    private fun edit(f: (FoodStage.Confirm) -> FoodStage.Confirm) { (stage.value as? FoodStage.Confirm)?.let { stage.value = f(it) } }

    fun add(d: Dish, recognisedAs: String? = null) = edit { c ->
        c.copy(items = c.items + MealItem(d, d.portionGrams, null, recognisedAs), unknown = c.unknown.filterNot { it.name == recognisedAs })
    }
    /** Scale an item to a multiple of what the photo showed (½×, 1×, 1½×, 2×). */
    fun setMultiple(i: Int, base: Double, k: Double) = setGrams(i, base * k)
    fun setGrams(i: Int, g: Double) = edit { c -> c.copy(items = c.items.mapIndexed { k, it -> if (k == i) it.copy(grams = g.coerceIn(1.0, 3000.0)) else it }) }
    fun remove(i: Int) = edit { c -> c.copy(items = c.items.filterIndexed { k, _ -> k != i }) }
    fun dropUnknown(r: Recognised) = edit { c -> c.copy(unknown = c.unknown - r) }
    fun replace(i: Int, d: Dish) = edit { c -> c.copy(items = c.items.mapIndexed { k, it -> if (k == i) MealItem(d, d.portionGrams * (it.grams / it.dish.portionGrams), it.confidence, it.recognisedAs) else it }) }
    fun setTitle(t: String) = edit { it.copy(title = t) }
    fun setTime(ms: Long) = edit { it.copy(atMs = ms) }

    fun search(q: String): List<Dish> = if (q.isBlank()) saved.value.take(8) else Food.search(q, dishes.value, 10).map { it.first }

    /** Manual dish: kcal for the portion you name; macros optional. Saved as your dish so it's there next time. */
    fun createDish(name: String, portionGrams: Double, kcalPortion: Double, protein: Double?, carbs: Double?, fat: Double?, recognisedAs: String?) = viewModelScope.launch {
        val f = 100.0 / portionGrams
        val d = Dish("tmp", name.trim(), listOfNotNull(recognisedAs), kcalPortion * f, (protein ?: 0.0) * f, (carbs ?: 0.0) * f, (fat ?: 0.0) * f, "${portionGrams.toInt()} g", portionGrams, 0.1, FoodSource.MANUAL)
        val id = food.saveDish(d)
        add(d.copy(id = id, source = FoodSource.SAVED), recognisedAs)
    }

    fun setBarcode(on: Boolean) = viewModelScope.launch { settings.setBarcodeLookup(on) }

    fun barcode(code: String) = viewModelScope.launch {
        if (!barcodeOn.value) { message.value = "Turn on barcode lookup first."; return@launch }
        val before = stage.value
        if (before !is FoodStage.Confirm) manual()
        message.value = "Looking up $code in Open Food Facts…"
        when (val r = off.lookup(code)) {
            is OpenFoodFacts.Result.Found -> { val id = food.saveDish(r.dish); add(r.dish.copy(id = id, source = FoodSource.SAVED)); message.value = "Added ${r.dish.name}. Data from Open Food Facts (ODbL)." }
            OpenFoodFacts.Result.NotFound -> message.value = "Open Food Facts doesn't know barcode $code. Add it by hand and it'll be saved as your dish."
            is OpenFoodFacts.Result.Error -> message.value = r.reason
        }
    }

    fun confirm() = viewModelScope.launch {
        val c = stage.value as? FoodStage.Confirm ?: return@launch
        if (c.items.isEmpty()) return@launch
        // Teach Kinetic: if you swapped a recognised item for another dish, remember the model's name as an alias.
        c.items.filter { it.recognisedAs != null && Food.score(it.recognisedAs!!, it.dish) < 1.0 && it.dish.source == FoodSource.SAVED }.forEach {
            food.saveDish(it.dish, aliases = it.dish.aliases + it.recognisedAs!!)
        }
        val id = food.saveMeal(null, c.title, c.atMs, c.items, c.photo)
        actions.pushWrites()
        stage.value = FoodStage.Saved(id, Food.totals(c.items).kcal)
    }

    fun repeat(m: SavedMeal) = viewModelScope.launch {
        val zone = java.time.ZoneId.systemDefault()
        val t = java.time.Instant.ofEpochMilli(m.startMs).atZone(zone).toLocalTime()
        val at = repo.today().atTime(t).atZone(zone).toInstant().toEpochMilli().coerceAtMost(System.currentTimeMillis())
        food.repeat(m, at, dishes.first())?.let { actions.pushWrites(); stage.value = FoodStage.Saved(it, m.kcal) }
    }

    fun discardPhoto() = edit { c -> c.photo?.delete(); c.copy(photo = null) }
    fun reset() { (stage.value as? FoodStage.Confirm)?.photo?.takeIf { stage.value !is FoodStage.Saved }?.delete(); stage.value = FoodStage.Pick }
}
