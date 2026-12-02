package dev.kinetic.feature.log

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dev.kinetic.analytics.Dish
import dev.kinetic.analytics.Food
import dev.kinetic.analytics.FoodSource
import dev.kinetic.analytics.MealItem
import dev.kinetic.analytics.Recognised
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.SoftField
import dev.kinetic.designsystem.SoftSwitch
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import dev.kinetic.feature.today.DetailScaffold
import dev.kinetic.food.ModelState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val hhmm = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun FoodRoute(onBack: () -> Unit, onDone: () -> Unit, vm: FoodViewModel = hiltViewModel()) {
    val stage by vm.stage.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> pending?.let { p -> if (ok) vm.onCameraPhoto(File(p)) else File(p).delete() }; pending = null }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> uri?.let(vm::onPickedPhoto) }
    val takePhoto = {
        val f = vm.newPhotoFile(); pending = f.absolutePath
        camera.launch(FileProvider.getUriForFile(ctx, ctx.packageName + ".photos", f))
    }
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val scan: () -> Unit = {
        scope.launch {
            runCatching { GmsBarcodeScanning.getClient(ctx).startScan().await() }.getOrNull()?.rawValue?.let(vm::barcode)
        }
    }

    DetailScaffold(when (stage) { is FoodStage.Confirm -> "Check your meal"; is FoodStage.Saved -> "Saved"; else -> "Add a meal" }, { if (stage is FoodStage.Confirm) vm.reset() else onBack() }, c.food) {
        msg?.let {
            Card(Modifier.fillMaxWidth().padding(bottom = Space.m), tint = c.food) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it, style = KineticType.label, color = c.text, modifier = Modifier.weight(1f))
                    Text("OK", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable({ vm.message.value = null }, "Dismiss").padding(8.dp))
                }
            }
        }
        when (val s = stage) {
            FoodStage.Pick -> PickStage(vm, takePhoto, pick, scan)
            is FoodStage.Working -> ScanningStage(s)
            is FoodStage.Confirm -> ConfirmStage(s, vm, scan)
            is FoodStage.Saved -> Column {
                Text("Meal saved: about ${s.kcal.roundToInt()} kcal.", style = KineticType.headline, color = c.text)
                Spacer(Modifier.height(Space.l))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    PrimaryButton("Done", onDone, Modifier.weight(1f))
                    SecondaryButton("Add another", { vm.reset() }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PickStage(vm: FoodViewModel, takePhoto: () -> Unit, pick: () -> Unit, scan: () -> Unit) {
    val c = Kinetic.colors
    val model by vm.model.collectAsStateWithLifecycle()
    val yesterday by vm.yesterday.collectAsStateWithLifecycle()
    val barcodeOn by vm.barcodeOn.collectAsStateWithLifecycle()
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        PrimaryButton("Take photo", takePhoto, Modifier.weight(1f))
        SecondaryButton("From gallery", pick, Modifier.weight(1f))
    }
    Spacer(Modifier.height(Space.s))
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        SecondaryButton("Type it in", { vm.manual() }, Modifier.weight(1f))
        SecondaryButton("Scan barcode", { if (barcodeOn) scan() else vm.message.value = "Turn on barcode lookup below first." }, Modifier.weight(1f))
    }
    Spacer(Modifier.height(Space.m))
    Text(when (val m = model) {
        ModelState.Checking -> "Checking Gemini Nano…"
        is ModelState.Ready -> "Photos are read on this phone by Gemini Nano" + (m.modelName?.let { " ($it)" } ?: "") + ". It names each dish, weighs the portion and estimates calories and macros; known dishes use Kinetic's food table instead."
        ModelState.Downloadable -> "Gemini Nano needs a one-time download before it can read photos."
        is ModelState.Downloading -> "Downloading Gemini Nano… ${m.bytes / 1_000_000} MB"
        is ModelState.Unavailable -> "Photo reading is unavailable: ${m.reason} You can still add meals by hand."
    }, style = KineticType.micro, color = c.textDim)
    if (model is ModelState.Downloadable) SecondaryButton("Download Gemini Nano", { vm.downloadModel() }, Modifier.fillMaxWidth().padding(top = Space.s))

    MealHistory(vm)

    if (yesterday.isNotEmpty()) {
        SectionLabel("Repeat from yesterday")
        yesterday.filter { it.items.isNotEmpty() }.forEach { m ->
            Card(Modifier.fillMaxWidth().padding(bottom = Space.s), onClick = { vm.repeat(m) }, label = "Repeat ${m.title}", padding = Space.m) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.title, style = KineticType.label, color = c.text, maxLines = 1)
                        Text(Instant.ofEpochMilli(m.startMs).atZone(ZoneId.systemDefault()).format(hhmm) + " · ${m.items.size} items", style = KineticType.micro, color = c.textDim)
                    }
                    Text("${m.kcal.roundToInt()} kcal", style = KineticType.label, color = c.text)
                }
            }
        }
    }

    SectionLabel("Barcode lookup")
    Card(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Look up packaged food in Open Food Facts", style = KineticType.label, color = c.text)
                Text("Off by default. Only the barcode number is sent, never a photo or your data. Product data © Open Food Facts contributors, ODbL.",
                    style = KineticType.micro, color = c.textDim)
            }
            SoftSwitch(barcodeOn, { vm.setBarcode(it) })
        }
    }
    SectionLabel("About the numbers")
    Text("Calories come from your saved dishes first, then Kinetic's food table of typical home-style values (about 130 dishes), then the on-device model's own estimate for anything else, marked as an AI estimate with a wider range. " +
        "None of it is lab-measured, so calories always show as a range. When you correct a dish or enter one, it's saved as yours and used from then on.", style = KineticType.micro, color = c.textFaint)
}

@Composable
private fun ConfirmStage(s: FoodStage.Confirm, vm: FoodViewModel, scan: () -> Unit) {
    val c = Kinetic.colors
    var adding by remember { mutableStateOf<String?>(null) } // null = closed, "" = add, else recognised name being resolved
    var replacing by remember { mutableStateOf<Int?>(null) }
    s.photo?.let { f ->
        val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, f) {
            value = withContext(Dispatchers.IO) { runCatching { android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f)) { d, info, _ -> d.setTargetSampleSize(maxOf(1, info.size.width / 800)) }.asImageBitmap() }.getOrNull() }
        }
        bmp?.let { Image(it, "Meal photo", Modifier.fillMaxWidth().height(180.dp).clip(Radius.card), contentScale = ContentScale.Crop) }
        Row(Modifier.padding(top = 4.dp)) {
            Text("Stored only in Kinetic's private storage.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.weight(1f))
            Text("Remove photo", style = KineticType.micro, color = c.textDim, modifier = Modifier.pressable({ vm.discardPhoto() }, "Remove photo"))
        }
        Spacer(Modifier.height(Space.m))
    }
    s.note?.let { Text(it, style = KineticType.label, color = c.textDim); Spacer(Modifier.height(Space.m)) }

    s.items.forEachIndexed { i, item -> ItemCard(item, i, vm, onReplace = { replacing = i }) }
    s.unknown.forEach { r ->
        Card(Modifier.fillMaxWidth().padding(bottom = Space.s), tint = c.warn, padding = Space.m) {
            Column {
                Text("Saw \"${r.name}\"" + (r.portion?.let { " · $it" } ?: ""), style = KineticType.label, color = c.text)
                Text("Not in your food table yet. Pick what it is, or skip it.", style = KineticType.micro, color = c.textDim)
                Row(horizontalArrangement = Arrangement.spacedBy(Space.l), modifier = Modifier.padding(top = Space.s)) {
                    Text("Choose", style = KineticType.label, color = c.text, modifier = Modifier.pressable({ adding = r.name }, "Choose dish for ${r.name}"))
                    Text("Skip", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable({ vm.dropUnknown(r) }, "Skip ${r.name}"))
                }
            }
        }
    }
    if (adding != null || replacing != null) {
        DishPicker(
            initial = adding?.takeIf { it.isNotEmpty() } ?: replacing?.let { s.items[it].dish.name }.orEmpty(),
            vm = vm, recognisedAs = adding?.takeIf { it.isNotEmpty() },
            onPick = { d -> val r = replacing; if (r != null) vm.replace(r, d) else vm.add(d, adding?.takeIf { it.isNotEmpty() }); adding = null; replacing = null },
            onClose = { adding = null; replacing = null },
        )
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(top = Space.s)) {
            SecondaryButton("Add item", { adding = "" }, Modifier.weight(1f))
            SecondaryButton("Scan barcode", scan, Modifier.weight(1f))
        }
    }

    if (s.items.isNotEmpty()) {
        val t = Food.totals(s.items)
        SectionLabel("Total")
        Card(Modifier.fillMaxWidth()) {
            Column {
                Text(t.rangeText(), style = KineticType.hero, color = c.text)
                Text("Best guess ${t.kcal.roundToInt()} kcal · protein ${t.protein.roundToInt()} g · carbs ${t.carbs.roundToInt()} g · fat ${t.fat.roundToInt()} g", style = KineticType.label, color = c.textDim)
                Spacer(Modifier.height(Space.m))
                SoftField(s.title, vm::setTitle, "Name (optional), e.g. Lunch")
                Spacer(Modifier.height(Space.s))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Time " + Instant.ofEpochMilli(s.atMs).atZone(ZoneId.systemDefault()).format(hhmm), style = KineticType.label, color = c.text, modifier = Modifier.weight(1f))
                    listOf(-60, -30, -15).forEach { m -> Text("${m}m", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable({ vm.setTime(s.atMs + m * 60_000L) }, "$m minutes").padding(horizontal = 8.dp, vertical = 6.dp)) }
                }
            }
        }
        Spacer(Modifier.height(Space.l))
        PrimaryButton("Save meal", { vm.confirm() }, Modifier.fillMaxWidth())
        Text("Nothing is saved until you tap Save.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s).fillMaxWidth(), textAlign = TextAlign.Center)
    }
}

@Composable
private fun ItemCard(item: MealItem, i: Int, vm: FoodViewModel, onReplace: () -> Unit) {
    val c = Kinetic.colors
    Card(Modifier.fillMaxWidth().padding(bottom = Space.s), padding = Space.m) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.dish.name, style = KineticType.bodyStrong, color = c.text)
                    Text(listOfNotNull(
                        item.recognisedAs?.takeIf { Food.norm(it) != Food.norm(item.dish.name) }?.let { "seen as \"$it\"" },
                        item.confidence?.let { "confidence ${(it * 100).roundToInt()}%" },
                    ).joinToString(" · ").ifEmpty { " " }, style = KineticType.micro, color = c.textDim)
                    Text(item.dish.source.label, style = KineticType.micro, color = if (item.dish.source == dev.kinetic.analytics.FoodSource.ESTIMATE) c.accent else c.textFaint)
                    if (item.protein + item.carbs + item.fat > 0) Text("P ${item.protein.roundToInt()} · C ${item.carbs.roundToInt()} · F ${item.fat.roundToInt()} g", style = KineticType.micro, color = c.textFaint)
                }
                Text("${item.kcalLow.roundToInt()}–${item.kcalHigh.roundToInt()}", style = KineticType.label.copy(fontFeatureSettings = "tnum"), color = c.text)
                Text(" kcal", style = KineticType.micro, color = c.textDim)
            }
            Spacer(Modifier.height(Space.s))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Stepper("−") { vm.setGrams(i, item.grams - item.dish.portionGrams / 4) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${item.grams.roundToInt()} g", style = KineticType.bodyStrong, color = c.text)
                    Text("${"%.2g".format(item.grams / item.dish.portionGrams)} × ${item.dish.portionName}", style = KineticType.micro, color = c.textFaint, maxLines = 1)
                }
                Stepper("+") { vm.setGrams(i, item.grams + item.dish.portionGrams / 4) }
            }
            // One-tap portion multiples of what the photo showed.
            val base = remember(item.dish.id) { item.grams }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), modifier = Modifier.padding(top = Space.s)) {
                listOf(0.5 to "½×", 1.0 to "1×", 1.5 to "1½×", 2.0 to "2×").forEach { (k, label) ->
                    val on = kotlin.math.abs(item.grams - base * k) < 0.5
                    Box(Modifier.weight(1f).clip(Radius.pill).background(if (on) c.accent.copy(alpha = 0.14f) else c.surfaceHigh)
                        .pressable({ vm.setMultiple(i, base, k) }, "$label portion").padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(label, style = KineticType.label, color = if (on) c.accent else c.textDim)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.l), modifier = Modifier.padding(top = Space.s)) {
                Text("Not this", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable(onReplace, "Change dish"))
                Text("Remove", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable({ vm.remove(i) }, "Remove ${item.dish.name}"))
            }
        }
    }
}

/** Your meals from the last two weeks as photo cards; tap one to log it again for now. */
@Composable
private fun MealHistory(vm: FoodViewModel) {
    val c = Kinetic.colors
    val meals by vm.recent.collectAsStateWithLifecycle()
    if (meals.isEmpty()) return
    SectionLabel("Your meals", trailing = "tap to log again")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        meals.forEach { m ->
            val ph by vm.photo(m.logId).collectAsStateWithLifecycle(null)
            val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, ph?.path) {
                value = ph?.path?.let { path -> withContext(Dispatchers.IO) { runCatching {
                    android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(File(path))) { d, info, _ -> d.setTargetSampleSize(maxOf(1, info.size.width / 300)) }.asImageBitmap()
                }.getOrNull() } }
            }
            Column(Modifier.width(140.dp).clip(Radius.card).background(c.surface).pressable({ vm.repeat(m) }, "Log ${m.title} again")) {
                Box(Modifier.fillMaxWidth().height(96.dp).background(c.surfaceHigh), contentAlignment = Alignment.Center) {
                    bmp?.let { Image(it, null, Modifier.fillMaxWidth().height(96.dp), contentScale = ContentScale.Crop) }
                        ?: Text(m.title.take(1).uppercase(), style = KineticType.headline, color = c.textFaint)
                }
                Column(Modifier.padding(Space.s)) {
                    Text(m.title, style = KineticType.label, color = c.text, maxLines = 1)
                    Text("${m.kcal.roundToInt()} kcal · " + Instant.ofEpochMilli(m.startMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE HH:mm")),
                        style = KineticType.micro, color = c.textDim, maxLines = 1)
                }
            }
        }
    }
}

/** The photo with a champagne scan line sweeping over it while Gemini Nano reads the plate on device. */
@Composable
private fun ScanningStage(s: FoodStage.Working) {
    val c = Kinetic.colors
    val reduced = Kinetic.reducedMotion
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "scan")
    val k by t.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "k")
    val dots by t.animateFloat(0f, 3.99f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1200, easing = androidx.compose.animation.core.LinearEasing)), label = "dots")
    Column(Modifier.fillMaxWidth().padding(vertical = Space.l), horizontalAlignment = Alignment.CenterHorizontally) {
        s.photo?.let { f ->
            val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, f) {
                value = withContext(Dispatchers.IO) { runCatching { android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f)) { d, info, _ -> d.setTargetSampleSize(maxOf(1, info.size.width / 800)) }.asImageBitmap() }.getOrNull() }
            }
            Box(Modifier.fillMaxWidth().height(260.dp).clip(Radius.card).background(c.surface)) {
                bmp?.let { Image(it, "Meal photo", Modifier.fillMaxWidth().height(260.dp), contentScale = ContentScale.Crop) }
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(260.dp)) {
                    drawRect(Color.Black.copy(alpha = 0.35f))
                    val y = size.height * (if (reduced) 0.5f else k)
                    drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, c.accent.copy(alpha = 0.28f), Color.Transparent), startY = y - 60f, endY = y + 60f), topLeft = androidx.compose.ui.geometry.Offset(0f, y - 60f), size = androidx.compose.ui.geometry.Size(size.width, 120f))
                    drawLine(c.accentHi, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 2.dp.toPx())
                }
            }
            Spacer(Modifier.height(Space.l))
        }
        Text(s.text + ".".repeat(if (reduced) 3 else dots.toInt()), style = KineticType.headline, color = c.text)
        Text("Naming dishes, weighing portions, estimating calories. Nothing leaves your phone.", style = KineticType.label, color = c.textDim,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = Space.s))
    }
}

@Composable
private fun Stepper(t: String, onClick: () -> Unit) {
    val c = Kinetic.colors
    Box(Modifier.size(44.dp).pressable(onClick, if (t == "+") "More" else "Less", scale = 0.9f).clip(Radius.pill).background(c.surfaceHigh), contentAlignment = Alignment.Center) {
        Text(t, style = KineticType.headline, color = c.text)
    }
}

@Composable
private fun DishPicker(initial: String, vm: FoodViewModel, recognisedAs: String?, onPick: (Dish) -> Unit, onClose: () -> Unit) {
    val c = Kinetic.colors
    var q by remember { mutableStateOf(initial) }
    var creating by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(top = Space.s), tint = c.food) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (recognisedAs != null) "What is \"$recognisedAs\"?" else "Find a food", style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f))
                Text("Close", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable(onClose, "Close").padding(6.dp))
            }
            Spacer(Modifier.height(Space.s))
            if (!creating) {
                SoftField(q, { q = it }, "Search, e.g. dal, roti, poha")
                val results = vm.search(q)
                results.forEach { d ->
                    Row(Modifier.fillMaxWidth().pressable({ onPick(d) }, d.name).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.name, style = KineticType.label, color = c.text)
                            Text(d.portionName + if (d.source == FoodSource.SAVED) " · yours" else "", style = KineticType.micro, color = c.textFaint)
                        }
                        Text("${(d.kcal100 * d.portionGrams / 100).roundToInt()} kcal", style = KineticType.micro, color = c.textDim)
                    }
                }
                if (q.isNotBlank() && results.isEmpty()) Text("Nothing matches \"$q\".", style = KineticType.micro, color = c.textDim, modifier = Modifier.padding(vertical = Space.s))
                SecondaryButton("Enter it myself", { creating = true }, Modifier.fillMaxWidth().padding(top = Space.s))
            } else {
                var name by remember { mutableStateOf(q) }
                var grams by remember { mutableStateOf("") }
                var kcal by remember { mutableStateOf("") }
                var p by remember { mutableStateOf("") }; var cb by remember { mutableStateOf("") }; var f by remember { mutableStateOf("") }
                SoftField(name, { name = it }, "Name")
                Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    SoftField(grams, { grams = it }, "Portion g", Modifier.weight(1f), number = true)
                    SoftField(kcal, { kcal = it }, "kcal per portion", Modifier.weight(1f), number = true)
                }
                Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    SoftField(p, { p = it }, "Protein g", Modifier.weight(1f), number = true)
                    SoftField(cb, { cb = it }, "Carbs g", Modifier.weight(1f), number = true)
                    SoftField(f, { f = it }, "Fat g", Modifier.weight(1f), number = true)
                }
                val g = grams.toDoubleOrNull()?.takeIf { it > 0 } ?: 100.0; val k = kcal.toDoubleOrNull()
                PrimaryButton("Save as my dish", {
                    if (k != null && name.isNotBlank()) { vm.createDish(name, g, k, p.toDoubleOrNull(), cb.toDoubleOrNull(), f.toDoubleOrNull(), recognisedAs); onClose() }
                }, Modifier.fillMaxWidth().padding(top = Space.m), enabled = k != null && name.isNotBlank())
                Text("Use the label, a recipe app or your best estimate. It's saved as yours and used from then on.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
            }
        }
    }
}
