# Kinetic design system v3: "Noir"

The aim is quiet luxury. The data leads and the chrome recedes.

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
