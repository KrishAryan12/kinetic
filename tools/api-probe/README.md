# API probe (Phase 0)

A standalone, throwaway Android app that measured what the Google Health API, the Fitbit Air and Gemini Nano can
actually do before Kinetic's architecture was fixed. It is its own Gradle build and is not part of the app.

```bash
cd tools/api-probe
./gradlew :app:assembleDebug testDebugUnitTest
```

How to run it, and what it found, is in [docs/history/PHASE0.md](../../docs/history/PHASE0.md).
