---
name: absentmotion-mcp
description: >-
  Edit video, motion graphics, kinetic titles and music-synced anime edits in
  AbsentMotion through its built-in MCP server. Use for local or LAN projects,
  beat cuts, frame timing, camera moves, speed ramps, effects, review and export.
license: Apache-2.0
metadata:
  author: claude-code
  version: "2.0.0"
  category: content
  tags: "absentmotion, mcp, video-editing, amv, motion-graphics, android"
---

# Editing in AbsentMotion

Use the connected AbsentMotion MCP tools to edit an actual project. The app runs on the device with the media. Use its layer IDs and media URIs. If the connection is missing, see [setup](https://github.com/KaKE-567/AbsentMotionMCP/blob/mcp-server/docs/MCP_SETUP.md). Keep the token private. A connection check needs only `initialize`, `notifications/initialized` and `tools/list`.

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

## Final review

1. Request 1–8 ordered PNGs from one scene with `frame_preview`. The text block gives actual times. Default long sides are 720 px for one frame and 480 px for a sequence. Stay under 2.5 million total pixels per request. Specify one dimension to preserve aspect ratio.
2. Check the first visible frame, contact, recovery and last visible frame. Look for exposed edges, hidden text, unintended wraps and isolated blank frames. Inspect `layer_info` to confirm timing and effect values. Use `history_step` only when you know the latest change is yours since the app and MCP share history.
3. Save and report the project ID. If exporting, return the actual `where` and `uris`. A sequence of stills can establish framing but cannot prove smooth playback or audible sync. Distinguish a saved project, exported file, reviewed stills and watched playback.
