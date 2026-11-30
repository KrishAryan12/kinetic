# Kinetic design system v4: "Noir", calmer

The aim is quiet luxury. The data leads and the chrome recedes.

**v4 changes.** v3 gave every metric its own saturated hue, and screens with several metrics looked busy. v4 keeps
one accent and makes everything else tonal:
- Data colours sit close to the champagne and to neutral ink: recovery `#E6CF9F`, sleep `#AEB3CC`, strain
  `#C9A27E`, food `#D9C8A2`, heart `#CF9590`. Sleep stages run from `#DCD6CB` (awake) to `#4C5372` (deep).
- States are muted: ok `#A9C4AE`, warn `#D9BC82`, bad `#D49186`.
- Quick actions, Live zones, the live spark and Explore effects use the accent or ink, not a colour per thing.
- **Transitions** (`Transitions.kt`): pushing a screen scales the old one back to 97 % and fades it while the new one
  grows in from 92 % (depth, 420 ms emphasized easing); back reverses it, and predictive back is on. Switching tabs
  fades through (out 90 ms, in 210 ms with a slight scale). Reduced motion turns all of it into plain fades.
- **Entry:** on a cold start the mark draws itself (ring, then heartbeat, 760 ms), the wordmark rises, and the app
  scales up from 94 % underneath as the mark lifts away. Skipped with reduced motion or when opened from a shortcut.

The v3 tables below still describe surfaces, type and motion; the signal colours in them are superseded.

| Token | Value | Use |
|---|---|---|
| Canvas | `#060607` | Screen background |
| Surface / raised / high | `#0E0E10` / `#141417` / `#1C1C20` | Cards, buttons, pressed states |
| Hairline / strong | 7 % / 13 % white | Every edge; there are no drop-shadow cards |
| Ink | `#F6F2EA` / `#A8A49C` / `#77746E` | Text, secondary text, faint text |
| Champagne | `#F7EBCF` → `#E6CF9F` → `#B8955A` | Primary button, selected tab, focus, brand. Never used for data. |
| Signals | recovery `#6ED9B4`, sleep `#9DA6F5`, strain `#F59A72`, food `#E9C878`, heart `#F27A8A` | Data only |

**Type.** Google Sans Flex.
- Display figures: ExtraLight or Light with negative tracking.
- Titles: Normal weight at 34 sp.
- Eyebrows: 11 sp Medium with 1.8 sp tracking, in capitals.
- Body: 15 sp.

**Surfaces.** A card is flat, with a hairline edge and a 1 px highlight across the top. Tinted cards add a faint glow
from the top-left corner instead of a colour wash.

**Motion.**
- Presses spring to 97 % with a slight dim.
- Reveals are 320 ms with a stagger of 35 ms or less.
- Segmented controls slide.
- Detail screens grow a compact title bar once you scroll.
- Everything is off when system animations are off.

**Icon.** An open champagne ring (the recovery gauge) with a heartbeat through it, on a warm black field. It is
adaptive and has a monochrome layer for themed icons.
