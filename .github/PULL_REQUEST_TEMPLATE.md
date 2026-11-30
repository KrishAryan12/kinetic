## What and why

<!-- One or two sentences. Link the issue: Closes #123 -->

## How it was tested

- [ ] `./gradlew testDebugUnitTest :analytics:test :core-model:test`
- [ ] Tried on a device or emulator (say which screens)

## Checklist

- [ ] No health data leaves the phone; no new network calls or SDKs that phone home
- [ ] Missing data is shown as missing, never as zero
- [ ] Metric or formula changes are versioned in `docs/METRICS.md`
- [ ] Non-obvious choices are recorded in `docs/DECISIONS.md`
- [ ] UI uses Noir tokens and components from `core/designsystem`
- [ ] `CHANGELOG.md` updated under Unreleased
