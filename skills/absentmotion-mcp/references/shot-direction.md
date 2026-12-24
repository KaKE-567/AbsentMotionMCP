# Direct the viewer's eye

Start with one sentence. “As ___ moves, it causes ___, so the viewer discovers ___.” If removing the headline leaves no visible change, redesign the action. For a type-led film, let the letters cause the change. A quiet portrait or a deliberate hard cut can be the right answer. Match the brief.

## From an experiment to a shot

Keep one property from the study, then change its job. Stripes can hide a cut, a gap can become a letter counter, a projected shadow can reveal the next subject. Lay out the landing first. Trace one point from the outgoing frame into the next. For a continuous move, match its position, direction, projected size and speed. For a deliberate jump, decide where the eye will land and why. Avoid lab labels and sample grids unless the subject is the lab.

Only read the recipe relevant to the shot. These are untested starting designs. Frame counts assume 60 fps. Scale by project fps / 60 and resolve rounded collisions. Positions below are projected screen coordinates on a 1080 × 1920 canvas. Check the actual parent transform, camera and time units before authoring.

### A. Shape becomes type

In UNBOUND the opening settles around 0.4 s and stays almost unchanged to 2.4 s. Keep the folding edge as the lead actor. At frame 0 place its tip just inside the frame. Pull back slightly by 5, release through the first letter by 14 and clear the word by 24. Tie the mask edge to the same moving tip. Uncover the letters only where the panel has passed. At 24–48 let the word read. At 48 extend one existing vertical stroke to start the next action. Keep a longer hold if reading demands it.

Try textprogress for a word reveal, or use one matte for an exact diagonal edge. For an uncluttered overshoot let a flexible underline travel another 2–4% after contact and settle within 8 frames. Keep the baseline fixed. If the type warps or wraps, correct the source box before moving the camera.

### B. Bars become a wheel

Pick one bar, preserve its colour and put its centre on the wheel's topmost point. Start with the other bars offset horizontally. Fan them around the hub in order. For N bars and radius r use angle = −π/2 + 2πi/N and final centres (cx + r cos(angle), cy + r sin(angle)). Orient each long axis along its radius. Preview one quarter-turn first to check rotation sign. Keep the lead bar present only once.

Use radialrepeat with a changing sweep if the bars can start stacked. For a straight row turning into a ring, animate individual bars for the short changeover. Swap to a matched repeater only after the positions line up. Inspect adjacent frames for one-frame doubling. Carry the wheel's opening into the next shot as a lens. Cut any unrelated demonstration between the two.

### C. Lens reveals depth

In the striped shot, fine text competes with alternating dark and light bands. Put the message on one opaque field, remove incidental labels and keep stripes outside the reading area. Check the smallest phone preview at the busiest moment. Read the actual words without zooming. Thin italic lettering may need more weight or a quieter field.

Place the lens rim near camera, one object behind it and the pattern farther back. Lock object rotation and move the camera sideways until the rim reveals a previously hidden face. Track the rim and background separately. If they translate together, inspect their depth and parentage. A torus shader can mimic a volume on a flat layer. Verify occlusion before claiming a camera orbit. If depth fails, animate the foreground matte independently and describe it as a layered reveal.

For a glass look, test liquidglass on a duplicate with a high contrast stripe behind it. Compare refraction at two values while keeping blur fixed. If the stripe never bends, confirm sampling and layer order or drop the effect. Never distort the final word during its reading hold.

### D. Impact reveals the ending

Carry the incoming object's contact point into fracture3d. Keep seed fixed, test progress 0, 0.35 and 1, and place the clean title underneath. Start fragments at contact, then clear the letters before the reading hold. Delete an unrelated crack sample left at the bottom. If the phone struggles, reduce pieces and test one short interval. A steady final logo is useful. Leave it alone if it reads.

## Inspect a moving cut

For example, a marker moves right 18 px per frame. On frames −2, −1, 0, +1 its x positions should be 504, 522, 540, 558 for a constant-speed handoff. Repeating 522 on frame 0 adds a hitch. Sample the rendered point. A smooth graph on each side can still produce a pause. Start with linear travel across the seam, then ease the larger action at its outer endpoints. Try a cubic (0.35,0,0.65,1) for a complete rest-to-rest move. Avoid applying it to every subsegment. If changing parents or perspective, measure the screen result again. For quantitative review see [rendered motion](rendered-motion.md).

## Spend fewer calls

Run from the skill folder. The bundled index comes from Helium's 253-effect snapshot. Query one category, then one ID and only the fields needed.

    python3 scripts/shot_review.py fx repeat
    python3 scripts/shot_review.py fx radialrepeat radius sweep
    python3 scripts/shot_review.py fx fracture3d progress seed

Cached definitions establish possible controls. Confirm live availability, parameter units and animation support for the chosen effect. A default effects_list response previously returned only 40 entries. Use targeted query or category and supported pagination before concluding a control is missing. Keep separate records for listed, applied, and visually checked. Only promote a result after comparing the same rendered frame with the effect off and on. Record the build, control, values, time, visible consequence and limitation. Never cache credentials.

    python3 scripts/shot_review.py holds "export.mp4"

Optional local FFmpeg scan. Samples at 10 Hz, using mean absolute grayscale change at 90 × 160. Default threshold 0.8 on a 0–255 scale for at least 0.6 s. Small objects, changing hues, grain and brief cuts can fool it. Inspect flagged spans and adjacent frames. Keep intentional pauses. For a busy background, manually follow the hero even when nothing is flagged. Without an export, request only the necessary frame previews from the connected editor. Never export without permission.

For a revision, preserve the source, inspect the weakest interval first, change one cause and compare the same timestamps. Give the viewer one clear result and any remaining issue. If only stills were available, mark playback and sync unverified.
