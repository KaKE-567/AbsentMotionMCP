# Camera blocking

Before laying out a shot, say what becomes visible, what the eye follows, what passes in front and where the eye lands. If the move communicates nothing, lock the camera. Look at adjacent shots together. When two shots just enlarge or shrink a centred subject, restage the weaker shot. For a brief asking for camera variety, first block the whole sequence at fixed focal length and fixed camera Z.

## Stage the world before moving

- Build beyond the canvas. Arrange the next subject along the travel direction. Give backgrounds enough overscan at both endpoints and at the apex. Put an occluder closer to the lens than the hero, with a reference edge farther away. Check the actual active root camera, depth ordering and group boundaries. Keep world layers independent of the camera.
- Plan screen direction. A rightward camera move sends static scenery left. To follow a moving subject, measure its projected centre at the start, middle and end and adjust travel so it stays in the intended part of frame. Leave room ahead. Do not assume a generic path tracks a layer.
- For example, start beside a prompt cursor. Truck right as the cursor runs into a fork. Keep the cursor near the leading third. Let a near panel pass across the lens faster than the far grid. Cut under full coverage, keep the outgoing screen direction, then rise alongside the work lanes until their outputs meet. Brake before the headline. Hold still as the supplied mark resolves. Use the layout and timing of this edit rather than repeating this sequence on future briefs.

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
