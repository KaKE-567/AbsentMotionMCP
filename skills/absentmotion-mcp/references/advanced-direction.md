# Directing motion · V8 Preview 2

Use this when an edit follows the instructions but feels mechanical. Work from the package root. Keep notes out of the film. Each exercise has a failure condition. Change the earliest failed decision before adding polish.

## Before creating layers

Describe what the viewer will discover in the first two seconds. Write the opening silhouette, the action, the consequence and the sound that makes the moment land. Remove the copy. If only the headline communicates the idea, stage an action that demonstrates it. If the job is typography itself, let the words perform the action.

Example from a five-second software study: a command, a token counter and a dashboard all moved vertically together. The empty result panel was visible long before it had content. The camera changed the crop while the story stayed the same. A stronger test uses the insertion caret as the only landmark. It branches into three active edits which reunite as a working control. Press that control and let the visible scene change. Leave the efficiency statistic for a separate beat with verified wording. Ten units becoming six demonstrates exactly 40%, so an “over 40%” headline needs different evidence.

Try two thumbnails of the turning point. In one let the camera witness the action. In the other attach the view to the moving detail. Compare the meaning on mute. Choose based on what the viewer learns. A brand brief does not require a dashboard, an orbit or a reel full of effects.

## A worked shot · the last stitch

Fictional 4 s, 60 fps, vertical. The idea is that tightening one thread turns loose fabric into a wordmark. Adapt the mechanics to the brief. Avoid carrying this fabric look into unrelated work.

| Frames inclusive | What the viewer sees | What to inspect |
| --- | --- | --- |
| 0–23 | A taut coloured thread disappears into a dark fold. A loose tip catches light. | Read the direction of tension at phone size without a title. |
| 24–71 | The tip slips behind a raised seam. Travel sideways to see it emerge through the next opening. | Use one near ridge, the thread and a distant weave. Compare against fixed framing. If a flat patch slides, rebuild the overlap. |
| 72–95 | The thread pulls a loose letter stroke into alignment on frame 90. | Make the hole and tip meet before the dry click. Inspect 89, 90 and 91. A rigid needle stops. The loose fibre should keep moving. |
| 96–155 | The stitched stroke completes a word. Two remaining phrase units land at 108 and 138. | Preserve the baseline. Check the longest phrase and remove any bounce that makes a glyph look misspelled. |
| 156–209 | The word stays still as a quiet light shift reveals the fibre direction. | Take out the light shift if the word reads better without it. |
| 210–239 | Pull the loose end toward the edge, carrying the gaze into the next scene. | Match the incoming line there or end cleanly on the held word. |

If editable paths are unavailable use short overlapping strokes, with their joins concealed beneath fabric edges. Test one join first. Never draw a replacement brand symbol from guessed geometry when approved artwork is required.

## Camera · reveal, pursue or change perspective

Use [camera blocking](camera-blocking.md) for a simple truck or pedestal. Use pursuit.py when the pivot must hold centre while depth changes. On a disposable perspective scene confirm that the intended camera is active, depth changes alter overlaps, and a small yaw exposes an actual side surface. A layer named camera and a successful dry run cannot establish those facts.

```sh
work=$(mktemp -d)
python3 scripts/pursuit.py examples/project.json examples/pursuit-camera.json examples/pursuit.json > "$work/arc.json"
python3 scripts/evaluate_edit.py examples/project.json "$work/arc.json" examples/pursuit-camera.json
python3 scripts/motion_trace.py "$work/arc.json" --fps 60
```

The example is an offline fixture. For use in the editor replace the project and camera with fresh project_info and detailed layer_info snapshots. Supply the world position of the visible landmark. Start with a clean, unparented, forward-facing camera, no tilt or roll, directly behind the point. Only set depthConfirmed after the preview test. Use absolute inclusive frame indices. All movement outside that interval holds at the endpoints. Isolate the shot.

- **Partial orbit.** Start with 12–24 degrees of yaw and a small pitch. Leave distanceRatio at 1. A real overlap change should expose a new surface. A flat mark turning edge-on usually loses clarity. If an oblique angle hides the product, reduce yaw or move a foreground object instead.
- **Tracking.** Add samples, one absolute [x,y,z] per frame from start through end, beginning at target. Use world coordinates of a specific landmark, including parent transforms. Zero angles and distanceRatio 1 give a centred follow. Avoid feeding screen coordinates, noisy detections or unverified local keys. A perfectly attached camera can make the moving subject appear stationary. Leave a background landmark visible, then compare with delayed pickup.
- **Dolly zoom.** Zero yaw and pitch, distanceRatio 0.8 and lockScale true maintain predicted magnification at one depth while the background changes. Use a clear foreground edge to judge whether it helps. With lockScale false the point grows in proportion to inverse distance. A tilted broad face may still foreshorten.

The planner uses CameraRig.kt facing signs and the longer canvas dimension. The camera sits one chosen distance behind the target along the viewing ray. A fifth-degree timing polynomial brings angular and log-distance rates and accelerations to zero at the ends. Target motion remains independent. For scale lock, divide the tangent of half the original FOV by the distance ratio, then recover the angle. The planner keeps synchronized keys where linear reconstruction exceeds tolerance in centre pixels, projected half-frame scale change or world-position units. Default 0.35. These are discrete estimates at frame-centre milliseconds. The test does not bound motion blur samples, occlusion, every corner of a subject or Android floating-point error.

Check frame zero of the move, peakTravelFrame, worstDriftFrame, the largest overlap change and the landing. Inspect adjacent frames. If a landmark slips, check active camera, initial pose, world coordinates and depth first. Compare a lower tolerance only after those checks. Never add a second camera to compensate for an inactive first one.

## Weight · drive one part and let another respond

For a hinged tag, the hard fastener follows the product. The soft tip rotates around the same attachment later. Use a real pivot. If the base moves, align its translation separately. Use an independent fresh layer for this rotation model. Avoid doubling inherited motion.

```sh
python3 scripts/trailing.py examples/project.json examples/layer.json examples/trailing.json > "$work/tail.json"
python3 scripts/motion_trace.py "$work/tail.json" --fps 60
```

Supply one unwrapped angular offset in degrees per frame relative to the driver's initial angle, beginning at zero. A turn from 359° to 1° can be a +2° offset. Each driver increment starts a damped step response. The follower begins from its own rest angle. Gain sets the eventual fraction, period_ms sets the undamped period, and bounce controls the isolated step overshoot. Several impulses can interfere. Check the rendered maximum, the attachment point and the settling tail. Shorten the period for a stiffer response. Reduce bounce for less ringing. Do not trail rigid logos, body text or a pinned UI edge.

## Graphs · repair the junction

Use motion_trace.py on the original numeric frame plan, then inspect [graph review](easing-graphs.md) and real readback. It samples destination easing at frame-centre milliseconds. Step, velocity change and third difference use property units per frame, per frame squared and per frame cubed. Compare like units at the same fps. Very small millisecond rounding differences can produce measurable higher differences.

- If a travel shot brakes at every waypoint, compare through handles from motion_curves.py against independently eased segments. Match vector direction as well as speed. A scalar speed match cannot remove a right-angle corner.
- If a graph is smooth but the render jumps, isolate parent motion, pivot and camera projection one at a time. Disable temporal effects on a copy to reveal the underlying positions.
- If the edit should loop, include a virtual closing pose at the next cycle boundary in an offline plan. Inspect poseGap and velocityGap. Matching positions with opposite velocities produces a cusp. In the export inspect last−1, last, first and first+1. Never append a duplicated still merely to make endpoint values match.
- An intentional impact can reverse quickly. The detector uses relative thresholds for sharp changes. It cannot identify intent, detect every defect or prove continuity between samples. Never smooth an impact solely to clear a warning.

## Type, rhythm and effects

Choose phrase units that belong together. Use [native text effects](native-effects.md) for a shaped run. Use contact_type.py for separate editable phrases positioned at their final baselines. Set one explicit contact frame per layer, in reading order. Only use clean root text layers. The entrance begins lead-ms earlier. Opacity arrives first, then position. The accent travels 1.5 times as far. Check that the early fade does not expose the next word too soon.

```sh
python3 scripts/contact_type.py project.json line1.json line2.json --contacts 108 138 --accent 138 --lead-ms 240 --distance .045 > "$work/words.json"
python3 scripts/ramp_solver.py examples/ramp-contact.json
python3 scripts/audio_onsets.py export.mp4 --fps 60 --contacts 90 108 138
python3 scripts/shot_strip.py export.mp4 "$work/contact.png" 87 88 89 90 91 92 93 94
```

Use the actual filenames and rate. Pick musical accents by ear before analyzing onsets. A low sustain can lack a sharp onset. A busy hi-hat can steal every automatic match. For a retimed clip locate the source action, solve for the desired project frame and check the frames on either side. Recheck every later cut when total duration changes. See [motion tools](motion-tools.md) for the immediate-write speed_curve workflow.

Three effect studies to audition independently:

1. **Match cut through a seam.** Align one outgoing edge and the incoming stroke at the same screen position with matching travel. Try the bare cut first. If the silhouette breaks, let the near fabric ridge conceal only that seam. Blur the moving foreground and keep the destination type sharp.
2. **Contact.** Confirm exposure and motion blur controls in effects_list. Use fx-contact from [the preset guide](cloud-library.md) on a dedicated moving layer with neutral controls. Align its midpoint with the event. Compare with the unprocessed hit and remove it if the small contact point disappears. Review flashing on playback.
3. **Focus handoff.** Keep the coming subject readable by silhouette while the front edge is sharp. Trade a small blur between the planes as the thread passes behind. Use a real blur available in the live catalogue. The fx-focus preset animates exposure and motion blur, so it cannot establish optical focus on stationary art.

## Complete the edit

All three generators emit dryRun keyframes_batch arguments. Review existing tracks, dry-run live, refresh state, apply once only when authorized, then verify readback and preview the result. Follow [the live procedure](scripts.md). Do not paste diagnostics into MCP. Before delivery, name the weakest half-second, change one cause, and compare the same interval. If preview stills are the only evidence, leave playback and sound sync unverified. Update private lessons only after confirming an improvement.

Further reading: Adobe’s [keyframe interpolation](https://helpx.adobe.com/after-effects/desktop/animate-in-after-effects/animation-keyframes/keyframe-interpolation.html) and [camera points of interest](https://helpx.adobe.com/mena_en/after-effects/desktop/work-with-layers/camera-layer/cameras-lights-points-interest.html). Engine-specific conventions come from this repository’s CameraRig.kt, MotionTools.kt and ProjectTools.kt. The training scene is a proposed exercise.
