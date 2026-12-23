# Motion tools and screening

Work from the installed folder. All tools operate locally. Motion generators use absolute project frame numbers and durations in intervals. A 12-interval move includes both endpoints, 13 keys at stride one. Use real project and layer snapshots. Commands below are independent exercises. Never stack examples on an occupied track.

## Estimate the actual curve

```sh
python3 scripts/engine_ease.py "bounce 0.3 0.6" 36 --distance 240
python3 scripts/engine_ease.py "elastic 0.25 1 0.5 1" 36 --distance 240
```

Check first arrival, peak overshoot, largest step and when progress remains within 2% of the destination. A null settledFrame means it did not stay inside that band. Bounce is useful for an object returning to a floor. Elastic can cross a destination repeatedly. For a rigid UI control compare a single cubic first. The second elastic parameter is unused by this renderer but required by the MCP parser. The preview also accepts step, elasticStep, linear, cubicBezier and reverse/local prefixes. Cyclic and random need native sampling. Numeric approximations do not prove the rendered trajectory under parenting or camera motion.

## Build a reversible move

```sh
work=$(mktemp -d)
python3 scripts/motion_math.py spring 201 60 30 rotation --from 0 --to 10 > "$work/plan.json"
python3 scripts/evaluate_edit.py examples/project.json "$work/plan.json" examples/layer.json
python3 scripts/review_graphs.py "$work/plan.json"
```

For motion commands stdout is the dry-run argument object. Notes go to stderr. In Python use result["arguments"]. Follow [the snapshot workflow](scripts.md) on real data including live dry-run, verification and previews. The sampled generators have no snapshot access. Their first and last keys hold outside the requested span. Use dedicated layers or plan adjoining keys explicitly. The validator flags existing animation. Do not erase it. Limit a batch to 2048 keys and 128 tracks. At short distances try a simpler native curve and compare.

- **Spring.** Set --bounce 0 for a critical response, or try 0.12 for roughly 12% overshoot. --period is the undamped period in frames. If it cannot settle, give it more time or reduce the period. For scale use two values at each end. Keep bounded properties such as opacity out of this generator.
- **Zoom.** Run `python3 scripts/motion_math.py zoom 201 60 24 1 4 --ease linear`. A 1× to 4× exponential zoom passes 2× halfway. Linear scale passes 2.5× and its proportional rate falls. The default ease reshapes log scale to start and settle gently. For a flat unparented layer with fixed pivot and rotation and no camera distortion, supply --location 540 960 0 --focus 320 650 to keep that point fixed. Verify the actual point at mid-move.
- **Dolly.** Run `python3 scripts/motion_math.py dolly 501 60 24 --position 540 960 -2000 --subject-z 0 --magnification 2 --ease linear`. This halves distance to the zero plane. Use an unrotated frontal camera at fixed lens settings. Check every near plane for crossing, crop and unexpectedly fast displacement.
- **Handheld.** Run `python3 scripts/motion_math.py handheld 501 0 120 --fps 60 --position 540 960 -2000 --pixels 4 --degrees 0.12 --seed 7`. CameraRig.kt generates about one native waypoint every 160 ms with easing into each, which can create repeated braking. Try this continuous seeded alternative on a free static base pose. It returns to the base and does not add to existing animation. At low fps reduce --hertz if the sampling guard rejects the move. Judge both at normal speed.
- **Colour.** Run `python3 scripts/motion_math.py colour 201 60 24 '#84b9ec' '#20244c'`. The renderer interpolates packed channels independently. This tool samples an OKLab route between opaque solid fills, clips out-of-gamut RGB and leaves linear interpolation between samples. Compare the midpoint with the native fade. A deliberately art-directed sunset may still need a distinct intermediate hue. Preserve transparent fills separately.
- **Text.** See [native effects](native-effects.md) for stagger worksheets, pivots, blur, paths and repeats.

## Solve a contact

```sh
python3 scripts/ramp_solver.py examples/ramp-contact.json
```

Copy the example into a private work directory. Use a trimmed constant-speed media layer without remapping or looping. Supply its fps, project startFrame, optional exact startMs which takes precedence, current durationMs, source inMs and current speed. Use linear or cubicBezier for destination easing. Give solve.point as a zero-based speed point index, sourceMs as an absolute media time, and targetFrame as an absolute project frame. Include an optional top-level sourceMs array to inspect other moments.

The example predicts 5000 ms of source at project frame 204. The solver samples eased segments, integrates travel and searches for a speed between 0.1 and 10. With keepDuration true, editing one speed can move other contacts. A failed search means try another point or trim. It cannot prove that every possible solution was excluded. Only speedCurve plus the actual layerId belongs in speed_curve. That tool edits immediately. Protect the original, inspect the returned timings, recheck downstream cuts and preview the target plus both neighbors. Quantization, timing locks and the real input can change the result.

## Screen a local export

```sh
python3 scripts/viewer_checks.py reading "Add dusk mode" 54 60
python3 scripts/viewer_checks.py safe 120 400 960 700 --size 1080 1920
python3 scripts/viewer_checks.py flash "$work/cut.mp4" --fps 60
python3 scripts/audio_onsets.py "$work/cut.mp4" --fps 60 --contacts 45 102
```

- Count fully readable frames only. Default 17 characters/s and 5/6 s minimum are working assumptions. Adjust --cps for the audience. Read the line aloud. Measure the rendered bounding box in left, top, right, bottom order. The reels-ad and title-5 profiles are rough layout guides. Check the actual delivery overlay, especially right-side controls.
- The last two commands need FFmpeg. Use a local constant-rate MP4/MOV and its actual fps. Flash screening downsamples and counts broad opposing luminance changes. It can miss saturated red, localized patterns, timing changes and other hazards. It cannot establish safety or compliance. Reduce concerning effects and use a dedicated assessment where relevant.
- Audio analysis measures the first stream. Positive offset means late. Default comparison allows one frame early through two late. Five-millisecond RMS windows and an 80 ms minimum gap favour sharp cues. Music may mask a click or produce a false match. Neighboring contacts can select the same onset. Check stream offsets and listen to the final render. A missing audio stream is a failed check. Loudness and peak fields can be unavailable on some builds. Avoid very long inputs as decoding uses memory.
