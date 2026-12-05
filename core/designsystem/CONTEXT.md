# core/designsystem: Noir

**Owns:** theme tokens (`Theme.kt`: colours, type, spacing, radius, motion), shared components (`Components.kt`,
`Inputs.kt`), charts (`Charts.kt`, `HeartTrace.kt`), the route canvas (`RouteCanvas.kt`, drawn without map tiles),
pull to refresh, screen transitions, icons and the brand mark.

**May depend on:** Compose only.

**Rules:**
- Screens use these tokens and components: no hard-coded colours or one-off components.
- Infinite animations are created only while active and their values are read in draw or `graphicsLayer`, never in
  composition (a per-frame recomposition caused an ANR; see DECISIONS 2026-12-06).
- The visual language is specified in [docs/DESIGN.md](../../docs/DESIGN.md).

**Check:** builds with the app; render tests live in `feature/today` and `feature/system`.
