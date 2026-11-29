# Decisions

| Date | Decision | Why |
|---|---|---|
| 2026-11-29 | Plan before code; Phase 0 spike before architecture is final | PROMPT.md §10, OAuth flow uncertainty |
| 2026-11-29 | Repo is private | Personal health project |
| 2026-11-29 | Per-data-type method table in sync engine | Docs: methods differ (e.g. total-calories rollUp only, floors has no list) |
| 2026-11-29 | Sign-in Plan A: Android AuthorizationClient (no secret, no backend). Plan B: stateless Vercel token broker | Docs: custom-URI/loopback blocked for Android; authorize() re-issues tokens silently |
| 2026-11-29 | If Plan B: refresh token kept on device (Keystore), broker stores nothing | Avoid a server-side database holding health-data credentials; single user |
| 2026-11-29 | Food DB not served from Vercel; IFCT user-imported | Hosting is still redistribution; lookups would leave the phone |
| 2026-11-29 | No badminton scoring; format tag + HR metrics | User: "not a badminton scoring app" |
| 2026-11-29 | Add opt-in on-device location trail ("Places & movement") in Phase 5 | User request; tiles opt-in via MapLibre |
| 2026-11-29 | Phase 0 probe is a standalone Gradle project in `spike/` (no Hilt/Room) | Throwaway measurement tool; real modules start in Phase 1 |
| 2026-11-29 | Toolchain: AGP 9.5.3, Gradle 9.9.3, Kotlin 2.4.21, compileSdk 37.2, minSdk 31 | Latest stable; androidx 1.19/Compose BOM 2026.11 require compileSdk 37.1+ |
| 2026-11-29 | Records written by Kinetic identified via `dataSourceFamily=self-sources` | Documented in list(); basis for loop prevention |
| 2026-11-29 | Cloud project `kinetic-personal`: audience **External**, status Testing, 1 test user, 7 googlehealth scopes, Android client for `dev.kinetic.probe` (debug SHA-1) | Console offered only Internal/External; no "Personal" option. Internal needs a Workspace org |
