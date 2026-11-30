# Hyperframes Composition Brief: Kinetic

## Objective
Create a short launch-style brag video for Kinetic, to sit at the top of the README.

## Output
- Composition: `brag-output/composition/`
- Render: `brag-output/brag.mp4`, landscape 1920×1080, 22.5 s

## Source material
- **Project root:** this repo.
- **Files read:**
  - `designsystem/Theme.kt` and `Components.kt` (Noir tokens, ArcGauge)
  - `designsystem/Brand.kt` (mark)
  - `feature-today/TodayScreen.kt`
  - `feature-explore`
  - `feature-log/FoodScreen.kt`, `LiveScreen.kt`
  - `README.md`, `PHASE*.md`
- **Product name:** Kinetic.
- **Tagline:** "Your body, read closely." (from the onboarding screen in `GuideScreen.kt`).
- **UI to recreate:** the Today recovery ring with stat cards, an Explore finding card with a scatter plot, the meal
  confirm list, and Live HR.
- **Verbatim copy:**
  - "Your body, read closely."
  - "Everything stays on this phone." (adapted to "your phone")
  - "Above your baseline"

## Creative direction
- **Tone:** polished, leaning cinematic. An invite-only luxury product film.
- **Hook:** the champagne ring and heartbeat draw on black.
- **Outro:** "Everything stays on your phone." Then the mark, the wordmark and "Private by design."
- **Avoid:** generic SaaS language, abstract filler, visualiser graphics.

## Visual identity
See `brag-plan.md`: Noir tokens, with champagne as the only accent and jewel tones for data.

## Storyboard
See `brag-plan.md`, scenes 1–6.

## Audio
- Music: vol-12, volume 0.32, fade in and out.
- Cue preset: the bundled `vol-12 .music-cues.json`. Strong-cue locks at 8.74, 13.11 and 18.56 s; stat cards on
  alternate beats from 5.34 s.
- Audio-reactive: RMS drives the background champagne glow and the phone's rim light, subtly.
- SFX: impactSoft_medium on the hook, drop_001/002 on the meal items, impactBell_heavy_000 on the logo.

## Hyperframes instructions
Standalone composition with one paused GSAP timeline. Hyperframes conventions win where they conflict with this brief.
Run `hyperframes check` before rendering.
