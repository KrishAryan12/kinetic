# Brag Plan: Kinetic

## What is this app?
A private Android app for a Pixel 10 and a Fitbit Air. It reads your health data, explains every score it shows,
and finds what actually moves your sleep and HRV. Nothing ever leaves the phone.

## The angle
A quiet-luxury product film, like an invite-only club. Black, champagne and hairlines, with very little copy. The app
reads you closely, and the video moves the same way: one idea per beat, the real interface doing the talking.

## Hook (first 2–3 seconds)
On pure black, the champagne gauge ring draws itself and a single heartbeat traces through it (the app's actual icon).
Then: **"Your body, read closely."**

## Key moments
- **Recovery:** the ring counts up to 78, "ABOVE YOUR BASELINE", and Sleep / HRV / Resting cards land one after another.
- **Links:** a real Explore finding, "Badminton after 21:00 → HRV next morning, −8 ms". Scatter dots fall into a trend.
- **Meal photo:** a plate is scanned, the on-device model lists dishes one by one, then "Confirmed · 630 kcal".
- **Live HR:** a huge light "142", zone 4 colour, from the band over Bluetooth.

## Outro / punchline
"Everything stays on your phone." Then the brand mark, the KINETIC wordmark and "Private by design."

## User flow worth showing
Open the app → see recovery with its reasons → see what drives it → log a meal from a photo → stream live heart rate.

## Tone
- Preset: polished (leaning cinematic)
- Creative direction: an invite-only luxury product film
- Interpretation: few words, long confident holds, soft crossfades and slides. A single champagne accent. Restrained
  sound.

## Format: landscape — 1920x1080
## Duration: 22.5 s

## Visual identity (from `designsystem/Theme.kt`)
- Background: #060607 · surface #0E0E10 · hairline rgba(255,255,255,0.07)
- Accent: champagne #E6CF9F (sheen #F7EBCF, deep #B8955A)
- Text: #F6F2EA, dim #A8A49C
- Signals: recovery #6ED9B4, sleep #9DA6F5, strain #F59A72, food #E9C878, heart #F27A8A
- Display font: Google Sans Flex in the app. The video uses the system sans in light weights, with wide-tracked
  capitals for eyebrows.
- Strongest visual element: the tick-ring recovery gauge and the champagne brand mark.

## Share copy (draft)
Kinetic: a health app that explains itself, finds what moves your HRV, and never sends a byte of your body anywhere.

## Audio direction
- Role: cinematic support. A steady, clean bed.
- Music: `happy-beats-business-moves-vol-12-by-ende-dot-app.mp3` (about 110 BPM).
- Music treatment: 0.32 volume, short fade-in, fades out under the final logo.
- Music cue guidance (preset `cues/...vol-12...music-cues.json`):
  - Strong cues at 8.74 s (Links scene), 13.11 s (Meal scene) and 18.56 s (outro).
  - Beat grid from 5.34 s (0.546 s spacing) for the stat cards. Because they are text, reveal on every other beat.
- Audio-reactive treatment: subtle. Music RMS makes the champagne background glow and the phone's edge light breathe.
  No visualiser graphics.
- SFX posture: sparse, three or four cues: a soft hit when the ring completes, a soft drop as each meal item lands, a
  bell on the logo.
- Restraint rule: no clicks on every element, nothing harsh or high-pitched.

## Storyboard

### Scene 1: Hook (0–3.27 s)
Black. The champagne ring draws in, then the heartbeat. "Your body, read closely." fades up at 1.64 s and holds.
- Sequential: ring, then heartbeat, then line.
- Audio: the bed fades in; a soft impact as the heartbeat completes.
- Transition: soft crossfade.

### Scene 2: Recovery (3.27–8.74 s)
The phone slides in on the right showing Today. The ring counts 0 → 78 and "ABOVE YOUR BASELINE" appears. Left
headline: "Recovery, explained." with "Every score shows its working." beneath.
- Sequential: three stat cards (Sleep 7:42 h, HRV 52 ms, Resting 54 bpm) on every other beat from 5.34 s, then the
  full set holds.
- Audio: warm.
- Transition: the screen inside the phone crossfades. Beat-locked at 8.74 s.

### Scene 3: Links (8.74–13.11 s)
The phone shows an Explore finding card. Scatter dots appear and the trend line draws. Text: "Badminton after 21:00 →
HRV next morning", "−8 ms", "ρ −0.52 · 41 days". Left headline: "It finds what moves you."
- Sequential: dots arrive in a quick stagger (not text).
- Transition: crossfade, beat-locked at 13.11 s.

### Scene 4: Meal (13.11–16.40 s)
The phone shows a plate photo with a champagne scan line. Then items land: Dal tadka 180, Jeera rice 240, Roti ×2 210,
then "Confirmed · 630 kcal". Left headline: "Snap a meal. On-device AI."
- Sequential: three item rows with a soft drop each, then the total holds.

### Scene 5: Live HR (16.40–18.56 s)
The phone shows a big "142", "BPM · ZONE 4" and a trace line. Left headline: "Live heart rate, from your band."

### Scene 6: Outro (18.56–22.5 s)
The phone glides away. "Everything stays on your phone." holds, then the brand mark, the wordmark and "Private by
design." The music fades and a bell rings on the logo.

**Music mood:** cinematic, steady.
**Audio summary:** a clean bed that rises under the reveals, with a few soft accents, ending on a single bell over the
logo.
