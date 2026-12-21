# Direct a short sequence

## Make a decision before calling the editor

For a vague brief, look at available assets, existing composition and requested mood. Choose two possible actions internally and pick the one that best fits the material and tools. Proceed when a reversible choice is enough. State the chosen idea in one sentence. Keep unrelated gallery items private.

Use the subject as a verb. A magnet pulls letters out of alignment. A blade cuts a word and the halves become a wipe. A runner leaves the frame and the camera catches up on the next shot. For a title without footage, build the action with separate text, shapes and masks. For an anime clip, preserve the character's own motion and plan the cut around the gesture.

Remove decorative copy such as export settings, fake studio names, generic slogans or technical badges unless the user wants them. Match the supplied copy. If a word is unreadable at phone size, simplify the background under it. Keep important type clear of interface overlays.

## Six-second example with editable layers

Try a magnetic title on a portrait canvas. Use one small disc, two independent words, a solid background and a narrow line. Pick a verified shape and font from the connected app. Measure actual word bounds with previews. Positions below are centres in fractions of width and height. Use the actual fps and layer IDs.

| Seconds | Viewer sees | How to build it |
| --- | --- | --- |
| 0–0.6 | A disc recoils and fires up | Start visible at (.5,.73), dip to .77 then accelerate to .32. Stretch a line behind it, anchored visually by moving its centre half the change in length. |
| 0.6–1.5 | Words snap together | Move the first from the left and the second from the right. Land at (.5,.46) and (.5,.58) 0.12 s apart. Overshoot by .025 width, then settle over .18 s. |
| 1.5–2.7 | Both words read | Hold baseline and contrast. Let the line retract while the disc slows to a stop above the first word. |
| 2.7–4.5 | The force reverses | Sweep the disc down one side. Bend the nearer word toward it by shifting .06 width and tilting 4 degrees. Delay the far word by .15 s. Return level before the exit. |
| 4.5–6 | The disc carries the title away | Collapse the gap, then carry both words through the same edge. For a loop, restore the disc's initial placement and velocity by the seam. |

Adapt the timing to the music. Test the movement with plain shapes first. Check [batch arguments and interpolation](motion-graphics.md) before applying. If importing a rendered background, use a clean version and create editable foreground text separately. Do not claim a baked effect is editable.

## Review the weakest interval

For a 6 s scene, request frame_preview with timesMs [50,550,1400,2150,3000,3900,4800,5850]. Rescale these times for other lengths. Compare the opening, middle and exit at thumbnail size. Describe what the primary subject does in the middle. When the only change is a spinning border, drifting particles or a tiny zoom, shorten the hold or give the subject a second action. Keep deliberate reading time and intentional stillness. Review title collisions and both sides of the fastest move in a second batch. Check sound against playback when possible.

For an available local MP4 or MOV, optionally install FFmpeg (Termux uses `pkg install ffmpeg`) and run from the installed directory.

```sh
python3 scripts/review_motion.py "/path/to/render.mp4"
```

This reads a local video and prints intervals in seconds. It samples grayscale frames at 5 fps, scaled to 96 × 96. It flags at least one second of consecutive comparisons where fewer than 5% of pixels changed by 12 or more levels. A small subject can trigger a warning. Camera shake, animated textures and cuts can hide a static subject. This check cannot judge design, audio or readability. Use the same sampling before and after the revision. Never add noise just to clear a warning. If FFmpeg or a render is unavailable, use the preview method above.
