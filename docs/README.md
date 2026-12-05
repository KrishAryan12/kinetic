# Kinetic docs

| Document | What's in it |
|---|---|
| [METRICS.md](METRICS.md) | Every formula Kinetic computes, versioned: baselines, recovery, sleep, load, links, live zones |
| [DECISIONS.md](DECISIONS.md) | A dated log of design and engineering decisions, with the reason for each |
| [DESIGN.md](DESIGN.md) | The Noir visual language: tokens, type, components, motion |
| [ASSUMPTIONS.md](ASSUMPTIONS.md) | What Kinetic assumes about the API, the band and the phone, and how each was checked |
| [map/](map/CONTEXT.md) | What else to change when you change something: database, metrics, sync, routes, releases |

## History

Kinetic was built in phases. Each phase has a write-up of what shipped and what still needed checking on a real phone.

| Phase | Document | What it added |
|---|---|---|
| — | [PROMPT.md](history/PROMPT.md) | The original brief |
| — | [PLAN.md](history/PLAN.md) | The original architecture plan and its blocking findings |
| 0 | [PHASE0.md](history/PHASE0.md) | API probe ([`tools/api-probe`](../tools/api-probe)) |
| 1 | [PHASE1.md](history/PHASE1.md) | Data layer and Data health |
| 2 | [PHASE2.md](history/PHASE2.md) | Design system, Today, Timeline, metric detail and sleep |
| 3 | [PHASE3.md](history/PHASE3.md) | Logging, tags, activities, badminton and write-back |
| 4 | [PHASE4.md](history/PHASE4.md) | Explore and deeper activity detail |
| 5 | [PHASE5.md](history/PHASE5.md) | Calendar context and the morning brief |
| 6 | [PHASE6.md](history/PHASE6.md) | Food: photo, barcode and text |
| 7 | [PHASE7.md](history/PHASE7.md) | N-of-1 experiments |
| 8 | [PHASE8.md](history/PHASE8.md) | Live HR, reports, backup, widget and tile |
| 0.8 | [CHECKLIST-0.8.md](history/CHECKLIST-0.8.md) | On-phone test checklist for 0.8.0 |
| 0.9 | [DESIGN.md](DESIGN.md) | **Noir** redesign, icon, guide and tour |

## Media

[`media/`](media) holds the launch film (`kinetic-film.mp4`), its silent inline preview (`kinetic-film.webp`) and the
poster frame. The film's source is in [`tools/launch-film`](../tools/launch-film).
