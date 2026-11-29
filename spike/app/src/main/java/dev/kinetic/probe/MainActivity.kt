package dev.kinetic.probe

import android.Manifest
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Phase 0 feasibility probe. Deliberately plain UI: this app is for measurement, not for show. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val outDir = File(getExternalFilesDir(null), "probe").apply { mkdirs() }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) { ProbeScreen(this, outDir) }
        }
    }
}

data class NanoRow(val uri: Uri, val output: String, val ms: Long, var verdict: String = "")

@Composable
private fun ProbeScreen(activity: ComponentActivity, outDir: File) {
    val scope = rememberCoroutineScope()
    val logs = remember { mutableStateListOf<String>() }
    val ts = DateTimeFormatter.ofPattern("HH:mm:ss")
    val logFile = File(outDir, "log.txt")
    val log: (String) -> Unit = { msg ->
        val line = "${LocalTime.now().format(ts)}  $msg"
        synchronized(logFile) { runCatching { logFile.appendText(line + "\n") } }
        activity.runOnUiThread { logs.add(0, line) }
    }

    var token by remember { mutableStateOf<String?>(null) }
    var pendingScopes by remember { mutableStateOf(Auth.READ) }
    val client = remember { HealthClient { token ?: error("not signed in") } }
    val probe = remember { Probe(client, outDir, log) }
    val ble = remember { BleProbe(activity, File(outDir, "ble.log"), log) }
    val nano = remember { NanoProbe(activity, log) }
    val bleSeen = remember { mutableStateListOf<BleSeen>() }
    val nanoRows = remember { mutableStateListOf<NanoRow>() }

    fun handle(o: Auth.Outcome, launch: (IntentSenderRequest) -> Unit) = when (o) {
        is Auth.Outcome.Token -> { token = o.accessToken; log("Signed in. Granted ${o.granted.size} scopes:\n" + o.granted.joinToString("\n") { "  $it" }) }
        is Auth.Outcome.NeedsUser -> launch(IntentSenderRequest.Builder(o.intent.intentSender).build())
        is Auth.Outcome.Failed -> log("Auth failed: ${o.message}")
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        when (val o = Auth.fromIntent(activity, res.data)) {
            is Auth.Outcome.Token -> handle(o) {}
            is Auth.Outcome.NeedsUser -> log("Still needs user after consent?")
            is Auth.Outcome.Failed -> log("Consent result: ${o.message}")
        }
    }
    fun signIn(scopes: List<String>) {
        pendingScopes = scopes
        scope.launch { handle(Auth.authorize(activity, scopes)) { consent.launch(it) } }
    }

    val blePerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { g ->
        if (g.values.all { it }) { bleSeen.clear(); ble.scan { s -> activity.runOnUiThread { if (bleSeen.none { it.device.address == s.device.address }) bleSeen.add(s) } } }
        else log("Bluetooth permissions denied")
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        scope.launch {
            for ((i, u) in uris.withIndex()) {
                log("Nano: photo ${i + 1}/${uris.size}…")
                val row = runCatching { nano.identify(u) }.fold(
                    { (text, ms) -> NanoRow(u, text, ms) },
                    { NanoRow(u, "ERROR ${it.javaClass.simpleName}: ${it.message}", 0) },
                )
                nanoRows.add(row)
            }
            log("Nano: done. Score each result below.")
        }
    }

    fun run(label: String, block: suspend () -> String) {
        if (token == null && label != "Nano status") { log("Sign in first"); return }
        scope.launch { log("$label…"); log(runCatching { block() }.getOrElse { "$label crashed: ${it.javaClass.simpleName}: ${it.message}" }) }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Color(0xFF0B0B0C)).safeDrawingPadding().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item { Text("Kinetic Phase 0 probe", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White) }
        item { Text("Files: ${outDir.absolutePath}", fontSize = 11.sp, color = Color.Gray, fontFamily = FontFamily.Monospace) }

        item { Section("1 · Sign in (Plan A: AuthorizationClient)") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button({ signIn(Auth.READ) }) { Text("Sign in (read)") }
                OutlinedButton({ signIn(Auth.READ + Auth.WRITE) }) { Text("+ write scopes") }
                OutlinedButton({ run("Identity") { client.identity().let { "identity → ${it.code}: ${it.body}" } } }) { Text("Identity") }
                OutlinedButton({
                    WorkManager.getInstance(activity).enqueue(OneTimeWorkRequestBuilder<BgTokenWorker>().setInitialDelay(2, TimeUnit.MINUTES).build())
                    log("Background token test scheduled in 2 min. Close the app; result → bg_token.log")
                }) { Text("Bg token test") }
                OutlinedButton({ log(File(outDir, "bg_token.log").takeIf { it.exists() }?.readText() ?: "no bg_token.log yet") }) { Text("Show bg log") }
            }
        }

        item { Section("2 · Pull every type (7 days) + report") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button({ run("Pull 7 days") { probe.pullAll(7) } }) { Text("Pull 7 days") }
                OutlinedButton({ run("Exercises 30 d") { probe.inspectExercises(30) } }) { Text("Exercises 30 d") }
            }
        }

        item { Section("3 · Round trip (needs write scopes)") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button({ run("Write test records") { probe.writeTestRecords() } }) { Text("Write test workout+meal+water") }
                OutlinedButton({ run("List own writes") { probe.listOwnWrites().toString() } }) { Text("List own writes") }
                OutlinedButton({ run("Delete own writes") { probe.deleteOwnWrites() } }) { Text("Delete own writes") }
            }
        }

        item { Section("4 · Bluetooth heart rate") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button({ blePerms.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)) }) { Text("Scan") }
                OutlinedButton({ ble.stopScan(); log("Scan stopped") }) { Text("Stop scan") }
                OutlinedButton({ ble.disconnect() }) { Text("Disconnect") }
            }
        }
        items(bleSeen.sortedByDescending { it.rssi }.take(15), key = { it.device.address }) { s ->
            Text(
                "${if (s.advertisesHrs) "♥ HRS " else ""}${s.name ?: "(no name)"}  ${s.device.address}  ${s.rssi} dBm",
                Modifier.fillMaxWidth().clickable { ble.connect(s.device) }.padding(vertical = 4.dp),
                color = if (s.advertisesHrs) Color(0xFFFF6B6B) else Color.LightGray, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
            )
        }

        item { Section("5 · Gemini Nano food test") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton({ run("Nano status") { nano.status() } }) { Text("Status") }
                OutlinedButton({ scope.launch { runCatching { nano.download() }.onFailure { log("Download error: ${it.message}") } } }) { Text("Download model") }
                Button({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Pick up to 20 meal photos") }
                OutlinedButton({
                    val csv = File(outDir, "nano_results.csv")
                    csv.writeText("photo,verdict,latency_ms,output\n" + nanoRows.joinToString("\n") {
                        "\"${it.uri.lastPathSegment}\",${it.verdict},${it.ms},\"${it.output.replace("\"", "'").replace("\n", " / ")}\""
                    })
                    val scored = nanoRows.filter { it.verdict.isNotEmpty() }
                    log("Saved $csv. Scored ${scored.size}/${nanoRows.size}: " + scored.groupingBy { it.verdict }.eachCount())
                }) { Text("Save scores") }
            }
        }
        items(nanoRows.size) { i ->
            val r = nanoRows[i]
            var verdict by remember(r.uri) { mutableStateOf(r.verdict) }
            Column(Modifier.fillMaxWidth().background(Color(0xFF17171A)).padding(8.dp)) {
                Text("#${i + 1}  ${r.ms} ms", color = Color.Gray, fontSize = 11.sp)
                Text(r.output, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (v in listOf("correct", "partly", "wrong")) {
                        val chosen = verdict == v
                        if (chosen) Button({}) { Text(v) } else OutlinedButton({ verdict = v; nanoRows[i] = r.copy(verdict = v) }) { Text(v) }
                    }
                }
            }
        }

        item { Section("Log") }
        items(logs) { Text(it, color = Color(0xFFCFCFCF), fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(color = Color(0xFF2A2A2E))
    Text(title, color = Color(0xFF7CE0C3), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
}
