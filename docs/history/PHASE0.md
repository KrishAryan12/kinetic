# Phase 0: run the feasibility probe on your Pixel 10

The probe app (`tools/api-probe/`) is deliberately plain. It measures what the real API, band and model can do,
so the go / change / drop table in Phase 0 step 7 is built on facts, not guesses.

Built and tested on 2026-11-29: `testDebugUnitTest` passes (8 tests: stats, gaps, BLE HR parser), and `assembleDebug` succeeds.
**Not yet tested on a device or against your account.** That is what the steps below do.

## A. Google Cloud setup: DONE 2026-11-29 (project `kinetic-personal-516217`, External, Testing)

1. Open https://console.cloud.google.com → project picker → **New project** → name `kinetic-personal` → Create. Select it.
2. Enable the API: https://console.developers.google.com/apis/library/health.googleapis.com → **Enable**.
3. **Google Auth Platform → Branding**: App name `Kinetic`, your email as the support and developer contact. Save.
4. **Audience**: this is where the "Personal" question gets settled.
   - **Take a screenshot of the user-type options before choosing anything.** ⚠ This choice cannot be changed later.
   - Google's docs only describe **External**. If you see External / Internal only: pick **External**.
     Internal needs a Workspace organisation.
   - Keep the publishing status at **Testing** and add your own Google account under **Test users**.
   - Expect Testing to limit grants to 7 days. The probe measures what actually happens.
5. **Data Access → Add or remove scopes** → filter `googlehealth` → tick:
   `activity_and_fitness.readonly`, `health_metrics_and_measurements.readonly`, `sleep.readonly`,
   `irn.readonly`, `nutrition.readonly`, `activity_and_fitness.writeonly`, `nutrition.writeonly` → Save.
6. **Clients → Create client → Android**
   - Package name: `dev.kinetic.probe`
   - SHA-1: `AB:E5:59:79:F1:1B:1B:E5:EB:E9:5E:3B:89:82:B3:3E:B9:DE:F7:35` (the debug key on this PC; not a secret)
   - Create. There is **no client secret**. That is the point of Plan A.
7. On the phone, open the **Google Health app** and make sure your Fitbit Air data is linked there. The docs require this before API consent.

## B. Install on the Pixel 10

1. Phone: Settings → About phone → tap **Build number** 7×. Then Settings → System → Developer options → **USB debugging** on.
2. Connect USB, accept the prompt, then in Claude Code run:
   ```
   ! "D:\KineticDev\Android\Sdk\platform-tools\adb.exe" install -r "C:\Users\KA's Lappy\OneDrive\Desktop\AirBit\spike\app\build\outputs\apk\debug\app-debug.apk"
   ```

## C. Run the probe (in this order)

| # | Button | What it tells us |
|---|---|---|
| 1 | **Sign in (read)** | Whether Plan A accepts restricted `googlehealth` scopes. If it fails, copy the error from the log: that decides Plan B (Vercel). |
| 2 | **Identity** | The account is linked (HTTP 200 with `healthUserId`). |
| 3 | **Bg token test** → close the app, wait 3 min → reopen → **Show bg log** | Whether background sync can get a token without you. |
| 4 | **Pull 7 days** (takes 1–3 min) | Every type: method that worked, count, sampling step, gaps, newest-point age (sync delay), history depth, HR sampling inside workouts (decides the badminton rally estimate). |
| 5 | Log a badminton session in Google Health (manual entry is fine), then **Exercises 30 d** | Badminton appears; motorcycle rides show as `MOTORCYCLE`; recording method and source fields for auto-detected sessions. |
| 6 | **+ write scopes** → **Write test workout+meal+water** | Then look in Google Health for "Kinetic probe test" (walk), "Kinetic probe test meal" (1 kcal) and 1 ml of water. |
| 7 | **List own writes** → **Delete own writes** → check they're gone in Google Health | Round trip and deletes work, and we can find our own writes (no sync loops). |
| 8 | Turn on **Share heart rate** in Google Health → **Scan** → tap your band (♥ HRS if it advertises it) → wear it ~2 min, move a bit → **Disconnect** | Connection, notification rate, whether RR intervals exist, battery. |
| 9 | **Status** → (**Download model** if DOWNLOADABLE) → **Pick up to 20 meal photos** → score each correct / partly / wrong → **Save scores** | Honest Gemini Nano identification accuracy on your real meals. |

## D. Send results back

```
! "D:\KineticDev\Android\Sdk\platform-tools\adb.exe" pull /sdcard/Android/data/dev.kinetic.probe/files/probe "C:\Users\KA's Lappy\OneDrive\Desktop\AirBit\spike\probe-output"
```

`probe-output/` is git-ignored and never pushed. It holds raw health data. Before I read anything,
decide what you want to share with me. The summaries are enough: `report.md`, `exercises.md`, `write_test.md`,
`bg_token.log`, `ble.log` and `nano_results.csv`. Then I'll write the go / change / drop table.

## Toolchain notes (this PC)

- JDK: Temurin 21 at `C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot`
- Android SDK: `D:\KineticDev\Android\Sdk`. Gradle cache: `D:\KineticDev\gradle-home`.
  Both are on D: because C: was full. Your previous `%USERPROFILE%\.gradle` was moved there too.
- Build: `set GRADLE_USER_HOME=D:\KineticDev\gradle-home` then `spike\gradlew.bat -p spike testDebugUnitTest assembleDebug`
