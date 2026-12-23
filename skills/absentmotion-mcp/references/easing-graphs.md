# Shape the movement

For a frame number `f` and project frame rate `fps`, the editor samples at `floor((2*f+1)*500/fps)` ms. Frame 30 at 30 fps samples at 1016 ms. The cut starting that frame is at 1000 ms. Use the frame centre to judge motion and the boundary for splitting. Read returned timings after every trim, transition or speed change.

## Coordinate a motion sequence

`keyframes_batch` takes one distinct track per layer/property/effect index. It supports 128 tracks and 2048 input keys per call. Run `dryRun: true` first on a complex edit, then repeat the same request with `dryRun: false` after checking the report. The latter creates one editor history entry if the scene changes. Pause playback first. When planning fails, fix the indicated track and retry the whole batch.

**The easing belongs to the destination key.** A curve on the first key has no incoming segment. A fast hit usually benefits from a short approach, a clear contact pose and a longer recovery. A few identical keys can hold a transform still. They do not freeze the underlying footage.

Here is a 30 fps impact on a full-frame clip with unit base scale and zero rotation. Replace the illustrative ID with the one returned by the editor. Frame 30 is the accent. Frames 30 through 32 hold the enlarged framing. Rotation finishes two frames after scale to avoid a mechanical simultaneous stop.

```json
{
  "dryRun": true,
  "tracks": [
    {"layerId": "101", "property": "scale", "keys": [
      {"frame": 23, "value": 1.04},
      {"frame": 28, "value": 1.01, "easing": "cubicBezier 0.42 0 1 1"},
      {"frame": 30, "value": 1.18},
      {"frame": 32, "value": 1.18},
      {"frame": 43, "value": 1.04, "easing": "cubicBezier 0.16 1 0.3 1"}
    ]},
    {"layerId": "101", "property": "rotation", "keys": [
      {"frame": 28, "value": 0},
      {"frame": 30, "value": -2.4},
      {"frame": 32, "value": -2.4},
      {"frame": 36, "value": 0.7, "easing": "cubicBezier 0.22 1 0.36 1"},
      {"frame": 45, "value": 0, "easing": "cubicBezier 0.42 0 0.58 1"}
    ]}
  ]
}
```

Use `frame_preview` with `{"timesMs":[816,950,983,1016,1083,1216,1450,1516]}` to check this example. Ensure the subject stays legible, the cut has no accidental blank or repeated frame and rotation doesn't reveal an edge. If the base layer is already cropped, multiply its current scale values by the factors above. Preview both axes. Keep existing composition and camera motion in mind before adding another zoom.

### Track rules

- `keyframes_set` accepts a single track and defaults to `replace`. `keyframes_batch` defaults to `merge`. Merge retains other times. A frame key replaces keys on that frame. A millisecond key replaces a matching project millisecond. Specify exactly one of `frame` or `ms` per key. Use the layer's actual start and end. Out-of-range keys fail.
- `mode: "replace"` with `keys: []` freezes a keyed property at the sampled playhead value. Do this only when deliberately clearing a track. Inspect `layer_info` first. Existing in, out or loop animations may already drive that property.
- `location` and `pivot` take `[x,y]` or `[x,y,z]`. Two components retain the sampled depth. `scale` takes a factor or `[sx,sy]`. `rotation` is screen degrees. `tilt` and `skew` take two angles in degrees. `opacity` is 0 to 1. `fillColor` needs a solid fill. `fov` is for a camera.
- For an effect, add `effectIndex` and use its parameter ID as `property`. Get parameter types, options, units, bounds and preset slugs from `effects_list`. Query a specific effect with a small limit. Keep numeric parameters numeric. Use `#RRGGBB` or `#AARRGGBB` for colours.
- Start with `linear` for constant velocity. Try `cubicBezier 0.42 0 1 1` to accelerate, `cubicBezier 0.22 1 0.36 1` to decelerate, or `cubicBezier 0.42 0 0.58 1` for a longer camera move. For scale overshoot use `cubicBezier 0.34 1.35 0.64 1`. Never overshoot opacity. Other families include `bounce 0.3 0.8`, `elastic 0.25 1 0.5 1` and `step 0.25 0`.

### Read the graph

A cubic Bézier maps elapsed time on the horizontal axis to progress on the vertical axis. At ordinary nonzero handle distances, the opening slope is y1/x1 and the closing slope is (1−y2)/(1−x2). A horizontal final handle lands softly. To carry velocity through a cut, compare screen distance per frame on either side. Equal handles alone do not ensure equal speed if distance or duration changes.

For a crisp push that softens early, try `cubicBezier 0 0.48 0.38 1`. Pair it with `cubicBezier 0.62 0 1 0.52` on the return. If the first frame leaps too far, move the first x handle right. Preserve hold keys with identical values. When joining an existing curve, inspect the neighbouring segments before and after the edit.

## Check motion between keys

Use the graph tools before applying a batch. Inspect actual rendered movement after readback. For XML, supply the full local file. For live plans, supply keyframes_batch JSON with frame keys. Run from the installed folder.

```sh
python3 scripts/review_graphs.py "$work/plan.json"
python3 scripts/review_graphs.py "$work/project.xml"
python3 scripts/motion_curves.py --frames 0 12 36 48 --values 0 10 16 16
```

The last command prints a scalar key array. It fits monotone cubic segments, matching velocity through intermediate values while stopping on holds and reversals. Use on a fresh scalar property such as rotation. Keep one common transform curve on a vector track. Never replace existing animation with this output blindly. For a constant-rate comparison use linear on both the position and scale of each growing bar. Keep matching times and shape pivots. When the left edge must stay fixed, set centre X to left plus half the current width. Check the midpoint as well as both endpoints.

- For a continuous camera move, distinguish passing through a waypoint from deliberately landing. A horizontal tangent on every waypoint makes the lens repeatedly brake. Choose fewer control poses. At a direction reversal arrive and leave at zero speed unless contact motivates a cut.
- Give title entrances enough time to read the approach. The new generators choose handles by frame count, separate fades from travel and keep linked card movements in sync. For an intentional impact, preserve the sharp step and inspect the frame either side. Avoid adding a bounce to every property.
- The reviewer inverts cubic time before evaluating progress. It flags segments lasting at least six frames when the first or last frame interval covers over 30% of the value change. It estimates fractions from the segment boundary, not exact rendered screen positions. A short fade can exceed the threshold by design. XML layer numbers are one-based root child positions. Frame plans report target IDs. Review notices are hints, never a quality score.
- XML mode also samples possible local left-edge drift on simple two-key rectangles with coincident time ranges and no explicit pivot. It cannot evaluate camera projection, parent transforms, curves inside groups or final projection. For bounce and elastic inspect the [engine preview](motion-tools.md) and rendered poses. A clean report still requires previewing the fastest part of each move and watching the export at normal speed when available.
