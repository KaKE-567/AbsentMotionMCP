# Tool map and recovery

[Cloud uploads, font import and 13 reusable motion plans](cloud-library.md)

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
