# Direct a music edit

## Start with the footage

1. Call `projects_list`. If the intended project is open, inspect `project_info`, `layers_list` and `media_list`. Otherwise use `project_open` or `project_create` first. Confirm project ID, canvas, fps, duration, group path and locked layers. A focused group has its own clock.
2. For a new edit, create a separate project unless the user intends to modify the current one. Preserve the source aspect ratio unless a delivery format is given. Use `device_media_list` with a targeted query for the requested assets. Avoid unrelated gallery searches.
3. Import the requested footage. Sample a few frames across each candidate section with `frame_preview`. Then sample densely near interesting action. Identify the last still pose, the start of movement, the contact frame and the recovery. Check the subject's screen position, eye line and direction of travel. A cut between two nearly identical poses can read as a jump.
4. For music, call `beats_analyze` on the soundtrack. Compare the strength peaks to the pictures. Choose a few anchors, decide which shot should own each hit, then choose source in-points. Keep some beats uncut. A sound peak alone gives no evidence of visual contact.
5. Make the rough cut first. Fit the framing and resolve gaps before retiming. Animate only after the cut points work. Inspect the result, refine in place, then save. Export only when requested.

### Timing a contact

Suppose a sword hits a shield at source time 2840 ms. The music accent is at project time 2000 ms and the shot starts at 1500 ms. At normal speed select `fromMs = 2840 - (2000 - 1500) = 2340`. After import, inspect the actual start and check the two frames either side of the hit. If the source in-point would be negative, move the shot start or choose a different take. A speed ramp changes the contact time even when its endpoints stay fixed.

For a frame number `f` and project frame rate `fps`, the editor samples at `floor((2*f+1)*500/fps)` ms. Frame 30 at 30 fps samples at 1016 ms. The cut starting that frame is at 1000 ms. Use the frame centre to judge motion and the boundary for splitting. Read returned timings after every trim, transition or speed change.

## Choose a movement from the footage

Before touching keys, name the visual event, where the eye should land, and which frame must read clearly. If the source already carries the movement, try the cut alone first. Choose one of these approaches for each phrase. The timing below comes from seven 60 fps XML studies. The example values are adapted starting points.

| What the shot needs | Timing observed in the projects | How to adapt it |
| --- | --- | --- |
| A face emerging from a fast cut | Oscillation magnitude reached zero at 27% of the layer. Zoom blur reached zero around 52%. | Remove the shake first. Keep the framing moving until the face reads clearly. Omit blur entirely if the drawing is already smeared. |
| A strong accent at both ends | A second exposure track stayed at zero from 21% to 79% on 20 layers in one edit. | Give the viewer a quiet middle. Use a single controlled exposure track. Drop the outgoing peak when the next shot starts bright. |
| A continuous move across cuts | Streaks cleared at 31%, blur at 36%, then both returned after 73%. The parent continued moving. | Keep the motion through the readable section. Bring back only the treatment justified by the outgoing direction. |
| Alternating close and wide shots | Adjacent parent scales peaked and dipped around 54%. In one shot colour separation cleared at 45%. | Push toward the subject, then open the next shot out. Match the position of the eyes across the cut. Keep colour separation away from the settled pose. |
| A brief afterimage | Ten blurred layers each lasted about 183 ms, with opacity falling from 1 to 0. | On one selected accent, fade a short, aligned copy above the clean image. Use a still or silent source to avoid doubling audio. Check the following cut for spill. |
| A two-part title | Paired text entrances started 83–84 ms apart, later pairs 133 ms apart. The camera paused between moves. | Give the more important word the first entrance. Offset the second by 5 or 8 frames at 60 fps. Settle both before moving the camera. |
| A sequence of graphic panels | A shared parent travelled left twice, then up. Two pauses each lasted about 66 ms. Two child reveals ran together over about 680 ms. | Lay out the panels first. Use equal position keys at each stop, then switch axes. Keep a separate longer hold for reading. |

### Make a 600 ms anime cut

For a shot with aligned first and last visible project frames A and B, put a relative phase p at `A + round(p × (B − A))`. Verify each frame centre is inside the layer. Combine coincident keys on short clips, prioritizing the contact and settled pose. Preserve a fixed millisecond delay for a typographic stagger. Use relative phases for a movement that must fit a changing shot length.

Example for frames 60–95 inclusive at 60 fps, 1080 × 1200, a clean unparented clip centred at (540, 600) with unit scale filling the frame. Frame 79 is the focal pose. For existing layers, adapt scale to the measured base and adjust position to keep the subject framed. First try the two transform tracks alone.

For the optional third track, search `effects_list` for `exposure`. Check availability, parameter ID and range. In this editor Exposure / Gamma uses `stops`. If needed call `effect_add` with the returned effect ID and `params` set to `{"stops":0}`. Confirm the returned index via `layer_info`. That addition is a separate edit outside the batch dry run. Substitute the real layer ID and index in this `keyframes_batch` request.

```json
{
  "dryRun": true,
  "tracks": [
    {"layerId":"201","property":"scale","keys":[
      {"frame":60,"value":1.07},
      {"frame":79,"value":1.32,"easing":"cubicBezier 0 0.48 0.38 1"},
      {"frame":95,"value":1.06,"easing":"cubicBezier 0.62 0 1 0.52"}
    ]},
    {"layerId":"201","property":"location","keys":[
      {"frame":60,"value":[540,600]},
      {"frame":79,"value":[540,666],"easing":"cubicBezier 0 0.48 0.38 1"},
      {"frame":95,"value":[540,600],"easing":"cubicBezier 0.62 0 1 0.52"}
    ]},
    {"layerId":"201","effectIndex":0,"property":"stops","keys":[
      {"frame":60,"value":0.25},
      {"frame":67,"value":0,"easing":"cubicBezier 0.01 0.76 0.16 1"},
      {"frame":88,"value":0},
      {"frame":95,"value":0.16,"easing":"cubicBezier 0.84 0 0.99 0.24"}
    ]}
  ]
}
```

Check the report, apply once with `dryRun` false and request `frame_preview` with `{"timesMs":[991,1008,1125,1158,1325,1475,1591,1608]}` when neighbouring footage exists. Check the seam, highlight detail, face position and exposed edges. The two location and scale segments share curves to coordinate reframing. If the head drifts, adjust the vertical position at 79 first.

For a stronger recoil on a rightward strike, try horizontal offsets of −18, +9, −4 and 0 px at offsets 0, 3, 6 and 10 frames at 60 fps. Reverse for leftward motion. Add each offset to the underlying path sampled at that frame and combine all location keys into one track. Recheck the path after inserting keys, since splitting a Bézier segment changes its interpolation. Reduce the distance on close-ups. Avoid adding a second shake to footage that already recoils.

### Decide how hard to hit

Use the first clean drawing as the anchor. With a three-frame smear, track the silhouette through the smear and land on the following readable pose. When the supplied clip already shakes, leave position alone. For a quiet beat after a hit, hold the reaction and remove outgoing exposure. In a three-shot phrase, try a still setup, a moving contact and a wider release before adding another transition.

The [recoil presets](../presets/shakes.json) start on impact. The [contact preset](../presets/impacts.json) starts earlier. To align contact to frame H over N frames, start at H minus floor(0.33 × (N − 1) + 0.5). Leave room for that anticipation. If it would start before the shot, shorten the approach or use recoil alone. Review the accent at playback speed.
