# Launch film

The 24-second film at the top of the main README, made in HTML with [HyperFrames](https://www.npmjs.com/package/hyperframes)
and GSAP. Nothing here is part of the app build.

| File | What |
|---|---|
| `index.html` | The composition: one paused GSAP timeline, 1920×1080, 24 s |
| `rms.js` | Per-frame loudness of the music, used to make the background glow and phone rim breathe |
| `assets/` | Music bed and four sound effects |
| `brag-plan.md`, `composition-brief.md` | Storyboard and creative brief (written for a 22.5 s cut; the final is 24 s) |
| `share-copy.txt` | A caption for sharing the film |

## Rendering

Needs Node.js 22+ and FFmpeg.

```bash
cd tools/launch-film
npx hyperframes check                     # lint, layout and contrast audit
npx hyperframes preview                   # scrub it in the browser
npx hyperframes render --quality delivery --output ../../docs/media/kinetic-film.mp4
```

Then refresh the inline preview the README shows:

```bash
ffmpeg -i docs/media/kinetic-film.mp4 -vf "fps=15,scale=960:-1:flags=lanczos" \
  -c:v libwebp -q:v 70 -compression_level 6 -loop 0 -an docs/media/kinetic-film.webp
```
