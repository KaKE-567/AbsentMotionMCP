# Camera blocking

Before laying out a shot, say what becomes visible, what the eye follows, what stays visible and where the eye lands. If the move communicates nothing, lock the camera. Look at adjacent shots together. When two shots just enlarge or shrink a centred subject, restage the weaker shot. Compare a locked view, a cut and a motivated move at the same instant. Pick the simplest view that makes the action legible. Fixed Z is a property of the XY helper. Change distance, focal length or angle when it reveals a relationship that the flat view misses.

## Check what travels

Scrub a sequence with all decorative wipes disabled. If each move reveals another independent centred poster, rebuild the action before restoring the camera. Changing axis, easing or stripe colour cannot solve this. A connected world needs a landmark or subject the viewer can recognise during travel. A cut can skip uninteresting distance.

For a tracking shot, choose a visible detail on the moving object. At pickup, peak speed and landing, check its screen position and the scenery moving behind it. Start the object moving before the camera catches up. Let the camera settle as the result appears. For an orbit, compare overlaps and side surfaces across views. An XY arc between panels will still read as a slide. For a push, decide which detail becomes newly visible. Keep the camera still when the viewer needs to compare states.

Review consecutive frames through the fastest part at delivery fps where possible. Check for a vanishing subject, a blank middle, accidental text fragments or a one-frame jump. Compare the cut with the wipe removed. Keep foreground coverage only when the object belongs in the scene and improves the handoff. A passing graph report cannot judge continuity.

## Stage the world before moving

- Build beyond the canvas. Arrange the next subject along the travel direction. Give backgrounds enough overscan at both endpoints and at the apex. For parallax, place a recognisable reference edge at a different depth from the hero. It can stay at the edge of frame. Check the actual active root camera, depth ordering and group boundaries. Keep world layers independent of the camera.
- Plan screen direction. A rightward camera move sends static scenery left. To follow a moving subject, measure its projected centre at the start, middle and end and adjust travel so it stays in the intended part of frame. Leave room ahead. Do not assume a generic path tracks a layer.

## Choose the move by purpose

| Purpose | Starting path | Check |
| --- | --- | --- |
| Reveal a second subject beside the first | truck | Both subjects have an intentional moment in frame |
| Follow a vertical chain of results | pedestal | Stage the destination above the start, reverse with negative amount if needed |
| Skirt a foreground obstacle | arc | Camera translates in XY with fixed orientation, check clearance at the apex |
| Follow a turning subject | follow | Fit both controls to its action and retime the subject if it slips |
| Hide a cut behind passing artwork | wipe | Cut during coverage, match speed on both sides, leave type off the crossing |
| Inspect a dimensional object | native orbit | With depth order enabled this swings about a look point. Otherwise the native rig traces a flat loop. Check the silhouette. A PNG has no back surface. |
| Change perspective while a subject stays readable | native dolly-zoom | Check subject size and background displacement separately. Use only when the perspective change matters. |

Use native camera_move only on a free interval. It replaces affected keys. Never stack it over a generated path. Use a clean, unparented root camera for each planned shot. Check adjacent cameras for gaps and overlaps.

## Generate an editable dry run

Save decoded project_info and detailed layer_info. Run from the skill directory. Example for frames 24 through 90 of a sufficiently long camera:

```sh
python3 scripts/camera_path.py project.json camera.json follow 24 90 --timing land --controls .12 0 .31 -.16 .44 -.16 > plan.json
python3 scripts/evaluate_edit.py project.json plan.json camera.json
```

Omit --controls for the named path. Custom controls are two handles and a destination, all offsets from the starting camera XY in fractions of canvas width and height. For a fitted forward-facing camera and a destination on the zero plane, start with the difference between subject centres divided by canvas dimensions. Adjust against rendered previews for depth. --mirror reverses X. --amount scales both axes. Preserve Z and FOV. The last pose holds until the camera ends.

Choose land for a rest at each end, catch for a fast pickup that settles, launch for accelerating into a cut or travel for linear time. Spatial curves can vary in speed even with linear time. Straight runs use editable timing handles. Curved travel samples one continuous timing graph into linear intervals to avoid a stop at every key. Edit the controls and regenerate before applying. Never ease each sample separately.

Run keyframes_batch dryRun first, review, apply once after refreshing state and verify readback. Inspect opening, peak speed, apex, occlusion, landing and the frame after landing. Sample both sides of every cut. Compare near and far displacement against a locked-camera preview. If only size changes, check active camera, parenting, Z and world layout. Inspect the complete title and all four corners. Fix any accidental reset, empty edge, clipped word or drifting anchor. Report what the previews actually showed.
