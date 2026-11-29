# Kinetic design system v1

**Direction:** C "Trace" (calm, time-first), with A "Slab" tactile controls. Chosen 2026-11-30.
**Source of truth:** `designsystem/` (`Theme.kt` tokens, `Components.kt`, `Charts.kt`).

## Principles
1. **Calm canvas, loud signal.** The background is near-black and text is off-white. Each domain (recovery, sleep,
   strain, food) gets exactly one colour.
2. **Depth means "press me".** Only pressable things get the slab edge. Pressing collapses the edge with a haptic
   tick; releasing confirms. Panels stay flat with hairline borders.
3. **Figures are monospace.** Columns line up and numbers never jitter while they update.
4. **One glow per screen.** It sits under the recovery arc and nowhere else.
5. **Missing is designed.** Missing values show "—" plus a reason. Lines break over gaps. A baseline still filling
   says "n/14". Nothing missing is ever drawn as 0.
6. **Never colour alone.** Every status pairs a word with a glyph (● ▲ ■ ○). Deltas carry their sign.
7. **Two reading depths.** Today is the glance. Tapping any figure opens a dense detail view with a chart, the
   baseline, the sample size and "How is this calculated?".
8. **Motion with purpose.** Animations are 120 / 220 / 360 ms. All of them are off when Android's "Remove
   animations" setting is on.

## Tokens
| Token | Value |
|---|---|
| base / surface / raised | #09090A / #121214 / #1A1A1D |
| line / lineStrong | #26262B / #3A3A41 |
| text / textDim / textFaint | #EDEBE6 / #A19F99 / #7C7A75 (16.9 / 7.5 / 4.6 : 1 on base) |
| recovery / sleep / strain / food | #5EE6B0 / #8C97FF / #FF8A4C / #F2C94C |
| stages awake / rem / light / deep | #FF8A80 / #6FD3FF / #8C97FF / #4A4FC4 |
| ok / warn / bad | #5EE6B0 / #F2C94C / #FF5F57 |
| spacing | 2 4 8 12 16 24 32 48 dp; 16 dp gutter |
| radius | 2 / 4 / 8 dp (crisp) |
| tactile depth | button 5 dp, card 7 dp |
| type | display 56 mono, hero 40 mono, figureLarge 24 mono, figure 13 mono, micro 10 mono, title 22 sans bold, body 15 sans, label 11 sans caps +1.1 tracking, button 13 sans black |
| touch target | ≥ 44 dp on tactile controls |

## Components
- **Controls:** Tactile, TactileButton (primary, light face), TactileGhost (dark face, outlined).
- **Layout and text:** Panel, SectionLabel, Chip, Figure (with a built-in missing state).
- **Charts:**
  - Sparkline, with gaps for missing days.
  - TimeSeriesChart:
    - baseline band;
    - scrub with a haptic tick per point;
    - pinch to zoom 1–6×, then pan;
    - a bars mode.
  - Hypnogram, TraceLane, HrStrip (breaks the line over gaps longer than 15 minutes).
  - ArcGauge (dashed when not computable), ZBar.
- **Not built yet:** brush-to-select ranges and overlay/compare. These arrive with Explore in Phase 4.
