package dev.kinetic.feature.system

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.Body
import dev.kinetic.analytics.Profile
import dev.kinetic.analytics.Sex
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Eyebrow
import dev.kinetic.designsystem.KIcons
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.ScreenHeader
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.SoftField
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.reveal
import dev.kinetic.health.AuthManager
import dev.kinetic.health.AuthState
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.Settings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.roundToInt

data class ProfileUi(
    val profile: Profile = Profile(),
    val auth: AuthState = AuthState.Unknown,
    val consentMs: Long? = null,
    val fake: Boolean = false,
    /** What the app uses now: your overrides, else measured/estimated. */
    val restHr: Double? = null,
    val maxHr: Double? = null,
    val loaded: Boolean = false,
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val settings: Settings,
    private val auth: AuthManager,
    repo: HealthRepository,
) : ViewModel() {
    val ui: StateFlow<ProfileUi> = combine(settings.profile, auth.state, settings.lastConsentMs, settings.fakeMode, repo.loadBaselines()) { p, a, c, f, b ->
        ProfileUi(p, a, c, f, b.first, b.second, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUi())

    fun save(p: Profile) = viewModelScope.launch { settings.setProfile(p) }
    fun connect() = viewModelScope.launch { runCatching { auth.token() } }
}

@Composable
fun ProfileRoute(onBack: () -> Unit, vm: ProfileViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (!ui.loaded) return Box(Modifier.fillMaxSize().background(Kinetic.colors.base))
    ProfileScreen(ui, onBack, vm::save, { vm.connect() })
}

private fun Double?.str(): String = this?.let { if (it % 1.0 == 0.0) it.toInt().toString() else "%.1f".format(it) } ?: ""

@Composable
fun ProfileScreen(ui: ProfileUi, onBack: () -> Unit, onSave: (Profile) -> Unit, onConnect: () -> Unit) {
    val c = Kinetic.colors
    val haptic = LocalHapticFeedback.current
    val p0 = ui.profile
    var name by rememberSaveable { mutableStateOf(p0.name.orEmpty()) }
    var birth by rememberSaveable { mutableStateOf(p0.birthYear?.toString().orEmpty()) }
    var sex by rememberSaveable { mutableStateOf(p0.sex) }
    var height by rememberSaveable { mutableStateOf(p0.heightCm.str()) }
    var weight by rememberSaveable { mutableStateOf(p0.weightKg.str()) }
    var goal by rememberSaveable { mutableStateOf(p0.goalWeightKg.str()) }
    var maxO by rememberSaveable { mutableStateOf(p0.maxHrOverride?.toString().orEmpty()) }
    var restO by rememberSaveable { mutableStateOf(p0.restHrOverride?.toString().orEmpty()) }
    var saved by remember { mutableStateOf(false) }
    LaunchedEffect(saved) { if (saved) { kotlinx.coroutines.delay(1_800); saved = false } }

    fun num(s: String) = s.replace(',', '.').trim().toDoubleOrNull()
    // The draft drives the estimates live, before you save.
    val draft = Profile(
        name = name.ifBlank { null }, birthYear = birth.trim().toIntOrNull(), sex = sex, heightCm = num(height), weightKg = num(weight),
        goalWeightKg = num(goal), maxHrOverride = maxO.trim().toIntOrNull(), restHrOverride = restO.trim().toIntOrNull(),
    )
    val dirty = draft != p0

    Box(Modifier.fillMaxSize().background(c.base)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
            ScreenHeader("Profile", onBack, eyebrow = "You · account")
            Spacer(Modifier.height(Space.l))
            Identity(draft, ui, onConnect, Modifier.reveal(0))

            SectionLabel("About you", Modifier.reveal(1), trailing = "Kept on this phone only")
            Card(Modifier.fillMaxWidth().reveal(1)) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    Field("Name", name, { name = it }, "What should Kinetic call you?")
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        Field("Born", birth, { birth = it.filter(Char::isDigit).take(4) }, "e.g. 2001", Modifier.weight(1f), number = true)
                        Field("Height · cm", height, { height = it.take(5) }, "e.g. 176", Modifier.weight(1f), number = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        Field("Weight · kg", weight, { weight = it.take(5) }, "e.g. 70", Modifier.weight(1f), number = true)
                        Field("Goal · kg", goal, { goal = it.take(5) }, "optional", Modifier.weight(1f), number = true)
                    }
                    Text("Sex (for resting energy and fitness norms)", style = KineticType.micro, color = c.textDim)
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                        Sex.entries.forEach { s -> SelectChip(s.label, sex == s, { sex = if (sex == s) null else s }) }
                    }
                }
            }

            SectionLabel("Heart rate", Modifier.reveal(2), trailing = "Leave blank to let Kinetic work it out")
            Card(Modifier.fillMaxWidth().reveal(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Field("Max · bpm", maxO, { maxO = it.filter(Char::isDigit).take(3) },
                        ui.maxHr?.let { "auto ${it.roundToInt()}" } ?: "auto", Modifier.weight(1f), number = true)
                    Field("Resting · bpm", restO, { restO = it.filter(Char::isDigit).take(3) },
                        ui.restHr?.let { "auto ${it.roundToInt()}" } ?: "auto", Modifier.weight(1f), number = true)
                }
            }

            Spacer(Modifier.height(Space.m))
            PrimaryButton(if (saved) "Saved" else if (dirty) "Save profile" else "Up to date", {
                onSave(draft); saved = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }, Modifier.fillMaxWidth().reveal(3), enabled = dirty)

            SectionLabel("What Kinetic works out", Modifier.reveal(3), trailing = "Estimates, not medical advice")
            Insights(draft, ui, Modifier.reveal(3))

            Spacer(Modifier.height(Space.l))
            Text("Your profile never leaves this phone. It is not sent to Google or anywhere else; it only changes the maths here.",
                style = KineticType.micro, color = c.textFaint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(Space.xxl))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, number: Boolean = false) {
    Column(modifier) {
        Text(label.uppercase(), style = KineticType.eyebrow, color = Kinetic.colors.textFaint)
        Spacer(Modifier.height(4.dp))
        SoftField(value, onChange, placeholder, Modifier.fillMaxWidth(), number = number)
    }
}

@Composable
private fun Identity(p: Profile, ui: ProfileUi, onConnect: () -> Unit, modifier: Modifier) {
    val c = Kinetic.colors
    val initials = p.name?.split(' ')?.filter { it.isNotBlank() }?.take(2)?.joinToString("") { it.first().uppercase() }
    val connected = ui.auth is AuthState.SignedIn
    val needs = ui.auth is AuthState.NeedsConsent || ui.auth is AuthState.Error
    Card(modifier.fillMaxWidth(), tint = c.accent) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(Radius.pill).background(Brush.linearGradient(listOf(c.accentHi, c.accent, c.accentDeep))), contentAlignment = Alignment.Center) {
                    if (initials.isNullOrEmpty()) Icon(KIcons.Person, null, tint = Color(0xFF1A1610), modifier = Modifier.size(30.dp))
                    else Text(initials, style = KineticType.headline, color = Color(0xFF1A1610))
                }
                Spacer(Modifier.width(Space.m))
                Column(Modifier.weight(1f)) {
                    Text(p.name ?: "You", style = KineticType.headline, color = c.text)
                    val year = LocalDate.now().year
                    val bits = listOfNotNull(p.age(year)?.let { "$it" }, p.heightCm?.let { "${it.roundToInt()} cm" }, p.weightKg?.let { "${"%.1f".format(it).removeSuffix(".0")} kg" })
                    Text(if (bits.isEmpty()) "Add a few details below" else bits.joinToString(" · "), style = KineticType.label, color = c.textDim)
                }
            }
            Spacer(Modifier.height(Space.m))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(Radius.pill).background(c.surfaceHigh).padding(horizontal = 14.dp, vertical = 10.dp)) {
                Box(Modifier.size(8.dp).clip(Radius.pill).background(when { ui.fake -> c.warn; connected -> c.ok; needs -> c.bad; else -> c.textFaint }))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(when { ui.fake -> "Sample data mode"; connected -> "Google Health connected"; needs -> "Google Health needs you to sign in"; else -> "Connecting to Google Health…" },
                        style = KineticType.label, color = c.text)
                    val since = ui.consentMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM yyyy")) }
                    val scopes = (ui.auth as? AuthState.SignedIn)?.grantedScopes?.size
                    Text(listOfNotNull(since?.let { "Signed in since $it" }, scopes?.let { "$it data permissions" }).joinToString(" · ").ifEmpty { "Your Google account, read on this phone" },
                        style = KineticType.micro, color = c.textDim)
                }
                if (!connected && !ui.fake) SecondaryButton("Sign in", onConnect)
            }
        }
    }
}

@Composable
private fun Insights(p: Profile, ui: ProfileUi, modifier: Modifier) {
    val c = Kinetic.colors
    val year = LocalDate.now().year
    val age = p.age(year)
    // Max/rest the app will use with this draft: overrides first, else age estimate vs what you've reached.
    val rest = p.restHrOverride?.toDouble() ?: ui.restHr
    val max = if (p.maxHrOverride != null || p.birthYear != null) Body.maxHr(p, year, ui.maxHr) else ui.maxHr
    Column(modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            val bmi = Body.bmi(p)
            Tile("BMI", bmi?.let { "%.1f".format(it) }, bmi?.let { Body.bmiBand(it) } ?: "needs height and weight", Modifier.weight(1f), c.recovery,
                bar = bmi?.let { ((it - 15) / 20).toFloat() })
            val bmr = Body.bmr(p, year)
            Tile("Resting energy", bmr?.let { "${it.roundToInt()}" }, if (bmr != null) "kcal a day at rest" else "needs age, height, weight", Modifier.weight(1f), c.food)
        }
        Body.healthyWeight(p)?.let { r ->
            val w = p.weightKg
            Card(Modifier.fillMaxWidth(), padding = Space.m) {
                Column {
                    Text("HEALTHY WEIGHT FOR YOUR HEIGHT", style = KineticType.eyebrow, color = c.textFaint)
                    Spacer(Modifier.height(6.dp))
                    Text("${r.start.roundToInt()}–${r.endInclusive.roundToInt()} kg", style = KineticType.headline, color = c.text)
                    Spacer(Modifier.height(10.dp))
                    WeightScale(r, w, p.goalWeightKg)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Tile("Max heart rate", max?.let { "${it.roundToInt()}" },
                when { p.maxHrOverride != null -> "bpm · your figure"; max != null && age != null -> "bpm · age estimate or your highest"; max != null -> "bpm · highest you've reached"; else -> "needs your birth year" },
                Modifier.weight(1f), c.heart)
            val vo2 = Body.vo2max(max, rest)
            Tile("VO₂max", vo2?.let { "${it.roundToInt()}" }, vo2?.let { "ml/kg/min · " + Body.vo2Band(it, age, p.sex) } ?: "needs max and resting heart rate",
                Modifier.weight(1f), c.strain)
        }
        Body.fitnessAge(Body.vo2max(max, rest), p.sex)?.let { fa ->
            Card(Modifier.fillMaxWidth(), tint = c.ok, padding = Space.m) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("FITNESS AGE", style = KineticType.eyebrow, color = c.textFaint)
                        Text(if (fa <= 18) "18 or under" else "$fa", style = KineticType.figure, color = c.text)
                    }
                    Text(age?.let { if (fa < it) (if (fa <= 18) "at least " else "") + "${it - fa} years younger than you are" else if (fa > it) "${fa - it} years older than you are — it moves with training" else "the same as your age" }
                        ?: "Add your birth year to compare", style = KineticType.label, color = c.textDim, textAlign = TextAlign.End, modifier = Modifier.weight(1.3f))
                }
            }
        }
        if (max != null && rest != null) Zones(Body.zones(max, rest))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            val water = Body.waterMl(p)
            Tile("Water", water?.let { "%.1f".format(it / 1000.0) }, if (water != null) "litres a day, more when you train" else "needs weight", Modifier.weight(1f), c.sleep)
            val protein = Body.proteinG(p)
            Tile("Protein", protein?.let { "${it.first}–${it.last}" }, if (protein != null) "g a day if you train" else "needs weight", Modifier.weight(1f), c.food)
        }
        val sleep = Body.sleepHours(age)
        Tile("Sleep need", "${sleep.start.roundToInt()}–${sleep.endInclusive.roundToInt()}", "hours a night for ${if (age != null) "your age" else "adults"} · used by Sleep", Modifier.fillMaxWidth(), c.sleep)
    }
}

@Composable
private fun Tile(label: String, value: String?, sub: String, modifier: Modifier, color: Color, bar: Float? = null) {
    val c = Kinetic.colors
    Card(modifier, padding = Space.m) {
        Column {
            Text(label.uppercase(), style = KineticType.eyebrow, color = c.textFaint)
            Spacer(Modifier.height(4.dp))
            Text(value ?: "—", style = KineticType.figure, color = if (value == null) c.textFaint else c.text)
            Text(sub, style = KineticType.micro, color = c.textDim, minLines = 2, maxLines = 2)
            if (bar != null) {
                val f by animateFloatAsState(bar.coerceIn(0f, 1f), tween(700), label = "bar")
                Spacer(Modifier.height(8.dp))
                Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                    val cr = CornerRadius(size.height / 2)
                    drawRoundRect(c.line, cornerRadius = cr)
                    // Healthy band 18.5–25 on a 15–35 scale.
                    drawRoundRect(c.ok.copy(alpha = 0.35f), Offset(size.width * 0.175f, 0f), Size(size.width * 0.325f, size.height), cr)
                    drawCircle(color, size.height * 0.9f, Offset(size.width * f, size.height / 2))
                }
            }
        }
    }
}

@Composable
private fun WeightScale(r: ClosedFloatingPointRange<Double>, w: Double?, goal: Double?) {
    val c = Kinetic.colors
    val lo = r.start - 15; val hi = r.endInclusive + 20
    fun x(v: Double) = ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
    Canvas(Modifier.fillMaxWidth().height(22.dp)) {
        val y = size.height / 2; val h = 8.dp.toPx(); val cr = CornerRadius(h / 2)
        drawRoundRect(c.line, Offset(0f, y - h / 2), Size(size.width, h), cr)
        drawRoundRect(c.ok.copy(alpha = 0.45f), Offset(size.width * x(r.start), y - h / 2), Size(size.width * (x(r.endInclusive) - x(r.start)), h), cr)
        goal?.let { drawCircle(c.accent, 6.dp.toPx(), Offset(size.width * x(it), y), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())) }
        w?.let { drawCircle(c.text, 6.dp.toPx(), Offset(size.width * x(it), y)) }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(if (w != null) "● you" else "", style = KineticType.micro, color = c.text)
        if (goal != null) Text("   ○ goal ${goal.roundToInt()} kg", style = KineticType.micro, color = c.accent)
    }
}

@Composable
private fun Zones(z: List<IntRange>) {
    val c = Kinetic.colors
    val names = listOf("Easy", "Fat burn", "Aerobic", "Threshold", "Max")
    val colors = listOf(c.sleep, c.ok, c.warn, c.strain, c.heart)
    Card(Modifier.fillMaxWidth(), padding = Space.m) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("YOUR HEART-RATE ZONES", style = KineticType.eyebrow, color = c.textFaint)
            z.forEachIndexed { i, r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Z${i + 1}", style = KineticType.label, color = colors[i], modifier = Modifier.width(28.dp))
                    Text(names[i], style = KineticType.label, color = c.text, modifier = Modifier.width(86.dp))
                    Box(Modifier.weight(1f).height(8.dp)) {
                        Box(Modifier.fillMaxWidth(0.4f + 0.15f * i).height(8.dp).clip(Radius.pill).background(Brush.horizontalGradient(listOf(colors[i].copy(alpha = 0.25f), colors[i]))))
                    }
                    Text("${r.first}–${r.last + 1}", style = KineticType.label, color = c.textDim, textAlign = TextAlign.End, modifier = Modifier.width(72.dp))
                }
            }
            Text("By heart-rate reserve (Karvonen). Live heart rate, Record and activity details use these.", style = KineticType.micro, color = c.textFaint)
        }
    }
}
