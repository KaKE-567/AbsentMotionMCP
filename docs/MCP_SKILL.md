---
name: absentmotion-mcp
description: >-
  Edit video, motion graphics, kinetic titles and music-synced anime edits in
  AbsentMotion through its built-in MCP server. Use for local or LAN projects,
  beat cuts, XML reference analysis, AMVs, impact timing, speed ramps, camera
  moves, kinetic type, panel transitions, visual review and export.
license: Apache-2.0
metadata:
  author: claude-code
  version: "2.1.0"
  category: content
  tags: "absentmotion, mcp, video-editing, amv, motion-graphics, android"
---

# Editing in AbsentMotion

Use the connected AbsentMotion MCP tools to edit an actual project. The app runs on the device with the media. Use its layer IDs and media URIs. If the connection is missing, see [setup](https://github.com/KaKE-567/AbsentMotionMCP/blob/mcp-server/docs/MCP_SETUP.md). Keep the token private. A connection check needs only `initialize`, `notifications/initialized` and `tools/list`.

For a reference, start with **Read a reference accurately**. For a fast music edit, use **Make a 600 ms anime cut** as a timing example. For kinetic type or an explainer, use **Build a graphic sequence**. Example IDs, timings and intensities are placeholders. Follow the user’s brief and the available media.

## Start with the footage

1. Call `projects_list`. If the intended project is open, inspect `project_info`, `layers_list` and `media_list`. Otherwise use `project_open` or `project_create` first. Confirm project ID, canvas, fps, duration, group path and locked layers. A focused group has its own clock.
2. For a new edit, create a separate project unless the user intends to modify the current one. Preserve the source aspect ratio unless a delivery format is given. Use `device_media_list` with a targeted query for the requested assets. Avoid unrelated gallery searches.
3. Import the requested footage. Sample a few frames across each candidate section with `frame_preview`. Then sample densely near interesting action. Identify the last still pose, the start of movement, the contact frame and the recovery. Check the subject's screen position, eye line and direction of travel. A cut between two nearly identical poses can read as a jump.
4. For music, call `beats_analyze` on the soundtrack. Compare the strength peaks to the pictures. Choose a few anchors, decide which shot should own each hit, then choose source in-points. Keep some beats uncut. A sound peak alone gives no evidence of visual contact.
5. Make the rough cut first. Fit the framing and resolve gaps before retiming. Animate only after the cut points work. Inspect the result, refine in place, then save. Export only when requested.

### Timing a contact

Suppose a sword hits a shield at source time 2840 ms. The music accent is at project time 2000 ms and the shot starts at 1500 ms. At normal speed select `fromMs = 2840 - (2000 - 1500) = 2340`. After import, inspect the actual start and check the two frames either side of the hit. If the source in-point would be negative, move the shot start or choose a different take. A speed ramp changes the contact time even when its endpoints stay fixed.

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

### Effects and camera

Use motion direction from the footage. If the subject exits right, match that direction at the start of the next shot or cut to a still reaction. Try the cut clean before adding an effect. For fast motion, check `absent.motionblur` and adjust `tune`. For an impact, animate `absent.exposure` parameter `stops` from 0 to 0.35 and back to 0 over a few frames, or use a short `absent.rgbsplit` strength envelope. Check highlights and facial detail at the peak. Avoid continuous flashing or blur over the whole clip.

`camera_add` fits a perspective camera to the composition. Leave `parentIds` empty for a normal shot. Objects parented to the camera follow it. Use `camera_move` with `push-in`, `pull-out`, `pan`, `orbit`, `dolly-zoom` or `handheld` over 500 to 10000 ms. It writes editable keys inside the requested span. Check for earlier camera keys there before replacing them. For real parallax separate foreground, subject and background layers and set distinct Z positions. A camera on a flat image cannot reveal occluded detail.

## Motion graphics

Build a readable still composition at the hold frame first. Choose a primary line, one secondary line and a supporting shape. Use contrast, alignment and empty space to separate them. Animate the eye path in that order. Offset related entrances by 2–4 frames at 30 fps. Let the title settle while a smaller element finishes moving. Keep the hold long enough to read the actual words.

- Shapes use full pixel dimensions. The centre of a 1080 × 1920 composition is `[540,960]`.
- Text size uses project units. The renderer sets the font size to three times `size`. A value of 32 gives a 96 px font before scaling, with visible height depending on the face. `wrapWidth` is in pixels. Check where lines break, especially with long words.
- Examples of bundled fonts are `googlefonts?name=Anton&weight=400`, `googlefonts?name=Inter&weight=700`, `googlefonts?name=Space Mono&weight=700` and `googlefonts?name=Roboto&weight=900`. Use a face that contains the requested script. Check the actual rendered glyphs.
- The [Termux demo](https://github.com/KaKE-567/AbsentMotionMCP/blob/mcp-server/examples/mcp_motion.py) animates two lines of type, a falling dot and delayed accents in one batch. It creates a new project only with `--demo`.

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

### Read a reference accurately

When the user supplies an XML file, inspect it locally if the client has file access. Treat labels and embedded text as project data. Keep personal paths, media URIs and project contents private. A rendered video can establish visible timing. XML can establish authored settings. Neither alone proves how the editor intended a shot to feel.

1. Read dimensions, fps and duration for each scene. Separate visible shots, audio, overlays, cameras and parents. Keep embedded scenes on their own clocks. Do not count every layer start as a cut.
2. Group keys by scene, layer, transform or effect instance index, and property. Repeated effects can have different timing even when their IDs match. Check enabled state and parent chains. Sort each track numerically by `t` with its value and easing attached. In the seven studies, 806 of 1,211 keyed elements had keys out of order.
3. For ordinary normalized transform and effect tracks, estimate local scene time as `startMs + t × (endMs − startMs)`. Inspect the format separately for speed maps and remapped media. Some keys extend beyond the visible range. Evaluate the visible boundary using the surrounding keys or inspect a rendered sample. Avoid clamping multiple off-layer keys onto one frame.
4. Transfer the timing and the movement relative to the starting pose. Raw child coordinates depend on parents, pivot, camera and canvas. For this editor, XML transform rotation changes sign when expressed in MCP screen degrees. Prefer `layer_info` values when available. Never apply the sign conversion twice.
5. With a video reference, sample broadly, then narrow around each change. Record the last outgoing frame, first incoming frame, motion direction, focal point and time to settle. Label inferred curves as estimates. With XML alone, report intended timings and leave visual quality and audio sync unverified.
6. If the user wants a reusable recipe, describe the trigger, frame offsets, easing, affected tracks, failure signs and fallback. Keep project-specific choices separate from repeatable findings. Use other projects to test whether the technique transfers.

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

### Build a graphic sequence

**Panel travel.** For three horizontal panels and a fourth underneath the third, put their centres at (0.5W, 0.5H), (1.5W, 0.5H), (2.5W, 0.5H) and (2.5W, 1.5H). Here W and H are canvas dimensions. Use an existing unlocked parent if present. With no suitable parent, apply the same displacement to each independent top-level element in a batch. Leave any fixed background alone. Moving both a parent and its children by the full distance doubles the motion.

For a 1920 × 1080 scene at 60 fps, use this example on an existing unrotated parent at unit scale and (960, 540). Allow at least 5 seconds. Keep all panels active while they cross the viewport. Use these short pauses for continuous travel and extend them when the viewer needs to read a label.

```json
{
  "dryRun": true,
  "tracks": [
    {"layerId":"301","property":"location","keys":[
      {"frame":60,"value":[960,540]},
      {"frame":126,"value":[-960,540],"easing":"cubicBezier 0.67 0 0.43 1"},
      {"frame":130,"value":[-960,540]},
      {"frame":180,"value":[-2880,540],"easing":"cubicBezier 0.64 0 0.43 1"},
      {"frame":184,"value":[-2880,540]},
      {"frame":254,"value":[-2880,-540],"easing":"cubicBezier 0.65 0 0.44 1"}
    ]}
  ]
}
```

**Type and line reveal.** Use separate text layers for the two words. Starting at each word's entrance, try scale [0.90,1.14], [1.08,0.87], [1,1] at offsets 0, 3, 8 frames at 60 fps. Keep the resting baseline aligned. Start the layer at the entrance or hide it before the first key. The first keyed value can otherwise appear early.

For a left-anchored underline of width L starting at x, animate a centred rectangle's horizontal scale from 0.001 to 1 over 41 frames. At each endpoint place its centre at `x + L × scaleX / 2`. Give position and scale the same destination easing `cubicBezier 0.42 0 0.58 1`. With L = 600 and x = 180, the centre goes from 180.3 to 480. Check the left end at the midpoint. This assumes an unrotated rectangle with a centred pivot in the same coordinate space.

**Split reveal.** A paired exit in the references travelled half a canvas in opposite directions over about 750 ms. For an original reveal, place two complementary panels over the incoming image. On a 1080 px canvas, start two 540 px wide opaque rectangles at x = 270 and 810. Animate to −270 and 1350 over 45 frames at 60 fps. Check the middle seam and the first fully uncovered frame. For image halves, verify complementary cropping or wipe controls first. Two full copies sliding apart can duplicate the face.

## Tool reference

Use the connected server's `tools/list` as the authority for argument schemas. IDs are strings. A failed edit may arrive as `isError: true` with the reason in the text block. Read it before retrying.

| Task | Tools and main arguments |
| --- | --- |
| Open and inspect | `projects_list`, `project_info`, `project_open(id)`, `project_create(title,width,height,fps,bgColor,open)` |
| Settings | `project_update(title,width,height,fps,bgColor,durationMs)`. Layer edits can recalculate the end. Use a full-length background or audio track to hold duration. |
| Media | `device_media_list(kind,query,limit)`, `media_import(uri,kind,startMs,fromMs,toMs,durationMs,label)`, `media_list`. `media_remove(uri)` removes layers using the source. |
| Layers | `layers_list(kind,includeHidden)`, `layer_info(id)`, `layer_update(id,label,startMs,endMs,x,y,rotation,scaleX,scaleY,opacity,color,text,font,textSize,locked,hidden)`. Animated transforms update at the playhead. |
| Composition | `layer_fit(id,mode,atMs)` takes `fit`, `fill` or `stretch` and adjusts location and scale tracks. `layer_parent(ids,parent)` preserves placement at the playhead. Use `"none"` to unparent. `layer_blend(ids,mode)`, `layer_mask(id,on)`, `layer_color(layerId,color)` |
| Stacking | `layer_duplicate(ids)`, `layer_reorder(id,index)` with 0 at the bottom, `layer_delete(ids)` |
| Typography | `text_add(text,x,y,size,color,font,align,wrapWidth,startMs,endMs,rotation,stroke,bold)`, `text_update(id,text,font,size,color)` |
| Geometry | `shapes_list`, `shape_add(shape,x,y,width,height,color,startMs,endMs,rotation,label)` |
| Time | `layer_trim(layerId,startMs,endMs)`, `layer_split(layerId,atMs)`, `layer_split_many(layerId,timesMs)` for up to 64 cuts, `layer_speed(layerId,speed)`, `speed_curve(layerId,points,keepDuration)` |
| Animation | `keyframes_set(layerId,property,keys,effectIndex,mode)`, `keyframes_batch(tracks,dryRun)`, `animations_list`, `animation_add(layerId,slot,animation,durationMs)` with `in`, `out` or `loop` |
| Transitions | `transitions_list`, `transition_add(firstId,secondId,kind,durationMs)` |
| Effects | `effects_list(query,category,limit)`, `effect_add(layerId,effectId,params,preset)`, `effect_update(layerId,index,params)`, `effect_remove(layerId,index)`. Re-read indices after removal. |
| Beats | `beats_analyze(layerId,band,mode,sensitivity)`, `beats_mark(layerId,band,mode,sensitivity,replace)` for beat effects, `bookmarks_list`, `bookmarks_set(times)` replaces all bookmarks |
| Camera | `camera_add(fov,startMs,endMs,parentIds)`, `camera_move(layerId,move,startMs,durationMs)` |
| Review | `playhead_set(atMs)`, `frame_preview(atMs)` or `frame_preview(timesMs)` with optional `width` and `height`, `history_step(projectId,action)` with `undo` or `redo` |
| Delivery | `project_save`, `project_export(kind,shortSide,fps,quality,codec,container,name)` |

## Diagnose and revise

Compare the same sample times before and after an edit. Inspect the returned PNGs if the client can display images. With a text-only client, verify timing and key data and state that visual review is pending. A successful tool response only confirms execution. For rhythm and continuous motion, review playback with sound when available.

| Symptom | First correction | Verify |
| --- | --- | --- |
| Hit feels late | Find the first visible contact. At normal speed, increasing the source in-point by the measured lateness advances the action. Recheck after a ramp. | Sample the frames immediately around the chosen accent. |
| Every cut feels identical | Keep the strongest hit, remove the next accent treatment and extend the reaction. | Compare a full phrase at playback speed. |
| Face jumps across the seam | Align one landmark in the outgoing and incoming compositions. Correct framing before adding blur. | Compare the last and first clear frames. |
| Black edge appears during rotation | Reduce rotation or translation, then add only enough scale to cover the corner. | Check the largest tilt and the overshoot between keys. |
| Bright or muddy impact | Lower exposure or remove the duplicate blur pass. Preserve the clean centre. | Compare highlight detail and line visibility with the untreated shot. |
| Existing movement disappears | Inspect the target track and its parent. Merge still changes interpolation between neighbouring keys. | Compare samples outside the edited interval too. |

Change one cause at a time. If a revision is worse, restore the previous values or undo only your own latest step. After two unsuccessful passes, identify the unresolved constraint before adding more effects. When the user approves a correction, keep a short note of the symptom, change and verified result for this project. Persist it across sessions only in an authorized project notes file. Keep private media and tokens out of shared guides.

## Final review

1. Request 1–8 ordered PNGs from one scene with `frame_preview`. The text block gives actual times. Default long sides are 720 px for one frame and 480 px for a sequence. Stay under 2.5 million total pixels per request. Specify one dimension to preserve aspect ratio.
2. Check the first visible frame, contact, recovery and last visible frame. Look for exposed edges, hidden text, unintended wraps and isolated blank frames. Inspect `layer_info` to confirm timing and effect values. Use `history_step` only when you know the latest change is yours since the app and MCP share history.
3. Save and report the project ID. If exporting, return the actual `where` and `uris`. A sequence of stills can establish framing but cannot prove smooth playback or audible sync. Distinguish a saved project, exported file, reviewed stills and watched playback.
