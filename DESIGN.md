# Kinetic design system v2 — "Soft"

v2 was written on 2026-11-30 after you tried v1 (Trace + Slab) and found it too nerdy and sharp, with buggy animations.
**Source of truth:** `designsystem/` (`Theme.kt`, `Components.kt`, `Charts.kt`, `Icons.kt`).

## Principles
1. **Premium and calm.**
   - Deep warm-black canvas, soft tonal cards (24 dp radius) with a faint top highlight.
   - Generous spacing (20 dp gutter).
   - Sentence-case labels; no capitals or monospace anywhere.
2. **One typeface:** the Pixel's own Google Sans Flex, loaded from the system (no download, no network). Numbers use
   tabular figures so they line up and don't jitter. Large numbers are light weight.
3. **One gentle signal colour per domain:** mint recovery, periwinkle sleep, apricot strain, gold food, rose heart.
   Each screen has one soft ambient light at the top, tinted by that screen's signal.
4. **Motion is physics, never layout.**
   - **Press:** a spring scale-down on every tappable thing, with a light haptic on click.
   - **Layout:** nothing changes size while animating.
   - **Scroll:** a press that turns into a scroll cancels cleanly.
   - **Ripples:** no rectangular Material ripples.
   - **Entrance:** sections fade and float in, staggered 60 ms apart. Screens fade and settle; detail screens rise in.
   - **Accessibility:** all of it is off when Android's "Remove animations" setting is on.
5. **Tactile, refined.** The primary button keeps direction A's lower "lip", which compresses on press with a spring.
6. **Charts are quiet.**
   - **Drawing:** smooth curves with a gradient fill, rounded bars, rounded sleep-stage and timeline bars, and the
     line draws in once when the chart appears.
   - **Gestures:**
     - Slide sideways to scrub, with a haptic tick per day.
     - Use two fingers to zoom.
     - Swiping up or down always scrolls the page.
7. **Unchanged rules:** missing data shows "—" with a reason and breaks the line; colour is never the only signal;
   detail screens stay a tap away.

## Tokens
| Token | Value |
|---|---|
| base / surface / raised / high | #0A0A0D / #15151A / #1D1D24 / #26262F |
| line / lineStrong | white 8% / 14% |
| text / textDim / textFaint | #F4F2EE / #A9A7B0 / #7A7882 |
| recovery (→ deep) / sleep / strain / food / heart | #7BE0B5 (→ #2FB8A0) / #9AA3FF / #FF9E6E / #F5CF6A / #FF7A8A |
| stages deep / rem / light / awake | #5B55D6 / #7FD6FF / #9AA3FF / #FFB199 |
| radius | 12 / 18 (tiles) / 24 (cards) / pill |
| spacing | 2 4 8 12 16 24 32 48 dp; gutter 20 dp |
| type (Google Sans Flex) | display 64 Light · hero 44 · title 30 SemiBold · headline 20 SemiBold · body 16 · label 13 Medium · micro 12 · button 15 SemiBold |
| motion | press spring (damping 0.62, stiffness medium-low); 160 / 280 / 520 ms; emphasized-decelerate easing |
| touch targets | ≥ 44 dp; buttons 52 dp |

## Components
- **Interaction:** `Modifier.pressable`, `Modifier.reveal`.
- **Surfaces:** Card (and Panel).
- **Controls:** PrimaryButton, SecondaryButton, RoundButton, Segmented.
- **Text:** SectionLabel, Chip, Figure, AnimatedNumber.
- **Charts:** ArcGauge (gradient sweep that animates in), ZBar, Sparkline, TimeSeriesChart, Hypnogram, TraceLane, HrStrip.
- **Icons:** `KIcons`, Kinetic's own line icons.
- **Navigation:** a floating pill nav bar, hidden on detail screens.
