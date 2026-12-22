# Finish the commercial

## Show work happening

Plan a trigger, readable activity and an outcome. A result that appears at the start spoils the demonstration. Keep the destination empty until the streams arrive. During a long hold keep the labels stable and show a state change inside each active card. Example actions include lines resolving in a diff, a test changing to a check and a page outline filling in. Use illustrative graphics unless actual data is supplied. Avoid implying a real measured completion time.

For the parallel preset, plan separate background cards, matching labels and progress strips. Use fresh, independent layer_info snapshots in the same numeric order for all three sets. Put each label at its card centre. Put a centred plain rectangle just inside the lower edge of each resting card, above the card in stacking order. Set its width to the intended full length, with a default zero pivot. Use the same frames for all batches. The progress mode compensates for scaling about the centre so the left edge stays put. It expects 2–5 strips, the same count as the cards.

```sh
python3 scripts/brand_motion.py parallel "$work/project.json" "$work"/card-*.json --start 462 --end 708 > "$work/cards.json"
python3 scripts/brand_motion.py parallel "$work/project.json" "$work"/label-*.json --start 462 --end 708 > "$work/labels.json"
python3 scripts/brand_motion.py progress "$work/project.json" "$work"/strip-*.json --start 462 --end 708 > "$work/strips.json"
```

Combine the distinct tracks in one dryRun batch when possible. Recheck timing and targets, verify readback and inspect the overlap at phone size. Keep text from colliding on convergence by fading the label before its card if needed. Reveal the output near 96% of the move, with enough time to read before the next cut. For timing comparisons use equal distances, a common start and a linear clock. For amount comparisons use a shared unit. Never confuse the two.

## Asset fallback and delivery

Use the supplied or authorized logo when available. If missing, design a complete final frame around the typeset product name. Make a visual element from the demo resolve into the final baseline. Reserve a replacement position in private notes. Keep asset filenames, instructions and empty boxes off the canvas. If an official mark is required, deliver this as a clearly identified draft in chat. Never describe the type-only ending as a logo render.

Run the following with the decoded layers_list object or the XML. Layer numbers in the report are one-based positions in the input, not editor IDs.

```sh
python3 scripts/delivery.py "$work/layers.json"
```

Exit 1 flags possible production copy. Check each flag against the brief and remove unintended notes before delivery. Inspect label warnings separately. A hidden reference can be legitimate. The check cannot see embedded pixels, truncation, group visibility or occlusion. The root list is capped at 600 layers. Review the rendered first frame, every handoff, every full hold and the last frame. Check audio separately.

## Resume after a quota interruption

Keep a short private checkpoint after each saved shot with project ID, last completed action, layer IDs, unresolved assets and next preview times. Exclude credentials and connection details. On resume verify the project and read back the affected layers before retrying anything. Reuse the installed version and verified work. Read only the relevant guide and inspect changed intervals before the final review.
