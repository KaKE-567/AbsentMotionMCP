# Map source time to project time

See [the contact solver](motion-tools.md#solve-a-contact) to target a frame with a speed ramp.

### Timing a contact

Suppose a sword hits a shield at source time 2840 ms. The music accent is at project time 2000 ms and the shot starts at 1500 ms. At normal speed select `fromMs = 2840 - (2000 - 1500) = 2340`. After import, inspect the actual start and check the two frames either side of the hit. If the source in-point would be negative, move the shot start or choose a different take. A speed ramp changes the contact time even when its endpoints stay fixed.

For a frame number `f` and project frame rate `fps`, the editor samples at `floor((2*f+1)*500/fps)` ms. Frame 30 at 30 fps samples at 1016 ms. The cut starting that frame is at 1000 ms. Use the frame centre to judge motion and the boundary for splitting. Read returned timings after every trim, transition or speed change.

## Music edits

Use `beats_analyze` with `band` set to `all`, `bass`, `mid` or `high`. Try `mode: "hits"` for transients and `mode: "beats"` for the pulse. Match `strength[i]` with `beatMs[i]`, `beatFrames[i]` and `snappedMs[i]`. Pick the useful indices after checking the shot. At 60 fps double the frame counts in a 30 fps recipe to preserve the duration.

- For one continuous take, send selected `snappedMs` to `layer_split_many`. Two times return three clips in timeline order. Cuts on the same frame, at an unusable edge or outside the layer fail. Splitting alone leaves playback continuous. Change framing, timing or shot content when a visible cut is intended.
- For different shots, trim each to the useful action with `media_import` and place the second on the first frame after the previous clip. Leave head and tail room if planning an overlapping transition. Check returned layer IDs and inspect timing again after `transition_add`.
- For a controlled velocity edit use `speed_curve`. The positions `u` are normalized source positions. Use 2 to 10 unique points including both ends, with speeds 0.1 to 10. `keepDuration` scales the speeds to preserve the project cut. Read the returned `curve` and recheck the contact. For a reset pass `points: []` and omit `keepDuration`.

```json
{
  "layerId": "101",
  "keepDuration": true,
  "points": [
    {"u": 0, "speed": 1},
    {"u": 0.40, "speed": 0.45, "ease": "cubicBezier 0.42 0 0.58 1"},
    {"u": 0.64, "speed": 0.45},
    {"u": 0.87, "speed": 2.1, "ease": "cubicBezier 0.42 0 1 1"},
    {"u": 1, "speed": 1}
  ]
}
```

### Correct a miss

A shot starting at 1500 ms needs contact 500 ms later. At constant 2× it consumes 1000 ms of source by contact. For source contact at 2840 ms, the in-point becomes 1840 ms. Recheck that the source tail is long enough. For varying speed, sample both sides of contact and move one control point at a time. A positive lateByFrames means the contact follows the nearest detected beat, which may differ from the intended beat.

If the subject moves on twos at 24 fps, a slow section may show repeated drawings. Check adjacent samples. Shorten the ramp or place the slowdown on a deliberate pose. Keep the song untouched. If the clip has time remapping, avoid speed_curve and report the conflict.
