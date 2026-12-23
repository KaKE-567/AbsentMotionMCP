# Motion lab

Run examples from the installed package root. Frame numbers below are zero-based. These are experiments. Derive new numbers from actual action, fps and framing.

## Read spacing, then edit the graph

A path answers where the point goes. Timing determines when it arrives. Spacing is how far it travels on each displayed frame. Trace a corner or the cursor tip in screen space. A parent and a camera can change the result even on a linear track.

Compare two moves over the same 12 intervals. At 60 fps that is 200 ms.

```sh
python3 scripts/spacing.py 240 12 0 0 1 1
python3 scripts/spacing.py 240 12 .32 0 .22 1
```

The first covers 20 px per interval. The second travels roughly 6.5, 24.3, 44.3, 48 px in its first four intervals and under 1 px in the last. The helper solves cubic time before measuring displacement. A vertical change on the graph corresponds to progress, its slope to speed. A separate speed graph plots that speed directly. The distance is the area under a signed velocity curve.

- If the first interval looks like a cut, give the launch more time or flatten the start. If the subject creeps after it seems settled, shorten the tail or move the peak later. Compare the last visible displacement, not just the last key.
- If a cursor stops halfway, inspect the adjoining velocities. A 100 px move over 10 frames followed by 240 px over 12 has mean speeds 10 and 20. For continuity, an outgoing normalized slope of 1 on the first needs an incoming slope of .5 on the second. Also match direction. Use a curved corner or slow for a real turn.
- A long ease can be wrong for a decisive click. Have the pointer arrive, compress the target on contact and release with a smaller response. Let a ripple fade while still expanding. Kill it before it competes with the new target. A mechanical latch stops sharply. A suspended sign can overshoot and settle with diminishing amplitude.
- Use anticipation to show intent, such as a control brightening just before contact. Avoid a routine backwards twitch. Use follow-through on a flexible or trailing part. Preserve apparent volume on soft compression by widening as height decreases. Keep rigid UI text undistorted.
- For a normalized path with overshoot, the end position can be approached from beyond the target. Confirm overshoot support on that property. Keep opacity in bounds. Distinguish a repeated-value hold from a constant-speed segment. Re-read affected keys and inspect the render.

The helper assumes a straight unparented scalar move in pixels. Negative distance reverses direction. stepPx[0] is frame 0 to 1. peakIntervalEnd is the first interval end with the largest absolute step. Use it to compare plausible curves. For a tracked camera move, measure projected positions on actual frames instead.

## Stage depth deliberately

Lock the lens. Establish the hero plane from the fitted camera. In a frontal pinhole approximation, apparent width equals focal length in pixels times world width divided by positive camera distance. For a horizontal truck of 60 world units with a focal length of 1000 px, a point 1000 units away shifts 60 px opposite travel. A point 2000 away shifts 30 px. If both shift equally, inspect their depth, parent and the active camera. A pure zoom changes framing without changing viewpoint.

To move a card from distance 1000 to 1500 while retaining initial projected size and position, multiply its dimensions and offset from the optical axis by 1.5. Test the start, middle and end. This assumes parallel planes, centred projection and no rotation. For tilted geometry measure the actual result. Never treat a Z coordinate as the distance without considering the camera.

Choose a lens move by its reveal. Truck past a mullion to reveal a room. Crane up as a tower extends. Arc around a dimensional object to show a second face. Counter-move the camera against a moving subject for a compressed encounter. Lock off to compare two interface states. Avoid an orbit of a flat logo. Check depth ordering and masking in [camera blocking](camera-blocking.md).

Keep text and the surface it belongs to registered. Put independent depth inside the illustration, with the UI attached to the window. If the mask breaks across Z planes, fake the separation with unequal XY travel inside the clipped group. Describe that as simulated parallax. A little movement of a clearly overlapping edge can convey more depth than a huge move across empty space.

## Inspect actual samples

For live editing, request frame_preview in ordered batches of at most eight. Use frame_ms from generate_keyframes.py for centres at supported fps. Record returned times. For constant fps, the frame containing a time in ms is floor(ms × fps / 1000). At 60 fps the centre near 33.5 frames can round into the following frame. Preserve fractional times when comparing raw key timing. Never discard duplicate reported indices until the original timestamps are checked.

For a local MP4 or MOV with FFmpeg, choose the actual interval. Use fresh output paths.

```sh
python3 scripts/shot_strip.py "$work/cut.mp4" "$work/contact.png" 56 57 58 59 60 61 62 63
python3 scripts/shot_strip.py "$work/cut.mp4" "$work/story.png" 0 30 60 90 120 150 180 210 239 --columns 3
```

Open the PNG. Match cells to decodedFramesByRow in the printed JSON. Gray padding belongs to the sheet. The tool selects decoded indices without fps conversion. Supply 2–24 increasing unique frames. For variable-rate files use presentation timestamps for sync. A sheet cannot verify playback or audio. Use the full frame for small text. If FFmpeg is missing, use editor previews and disclose the limitation.

Review three ways. First watch at speed without sound to judge visual causality. Then inspect consecutive frames around maximum travel, contact and the first new state for cropping, detached pointers and accidental pops. Finally listen and watch together. Keep a short note on the one change that mattered most.

## Direct sound

Spot sound against the action. Describe the implied material, mass, distance and environment. For a soft switch use a short dry contact and a quieter release. For a heavy door, combine a latch, moving weight and a room tail. Offset secondary sounds by ear. Leave space for the most informative transient. Avoid a whoosh on every move.

Mark the first audible transient, not the file boundary. Work backwards from the intended frame. At 60 fps and 48 kHz one frame spans 800 samples. A click 2400 samples into a file needs a three-frame lead. Recheck actual playback after export for trim or codec offsets. Pull music down under important detail or voice. Check mono and a quiet phone speaker. A sub-only hit can vanish. Add an audible midrange component if appropriate. Check for clipping, repeated loop clicks, cut tails and distracting background hiss. A plan cannot verify a soundtrack.

## Practice without turning the exercise into a template

1. Animate one rigid block as a sliding tile, then as a heavy stop. Use identical start and end poses. Compare where the peak occurs and which version benefits from a sound tail.
2. Show a feature appearing without moving the camera. Add a camera move only after recording what new clue it reveals. Drop it if the fixed view wins.
3. Recut an action once on the beat and once with the visual preparation leading it. Compare contact and recovery at normal speed. Pick the clearer result.
4. Recreate a difficult lighting change with five flat colours. If the event reads, add detail selectively. If it fails, change the value design first.
