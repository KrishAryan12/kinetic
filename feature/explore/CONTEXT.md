# feature/explore: relations and experiments

**Owns:** the Explore tab (what goes with what across your days), relation detail, and N-of-1 experiments.

**May depend on:** `:analytics`, `:data-local`, `:designsystem`, `:feature-today`.

**Rules:** the Explore engine is heavy; never start it from another screen.

**Check:** builds with the app; logic is tested in `:analytics` (`ExploreTest`, `RelationsV2Test`).
