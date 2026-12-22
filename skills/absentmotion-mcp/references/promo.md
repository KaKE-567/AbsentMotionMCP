# Build and revise a promo

## 1. Lock the delivery format

Extract the requested width, height, fps, duration, exact copy, sound, loop and export instructions. Keep unspecified constraints open. Read project_info, layers_list and the server's current tools. Compare the format before adding layers. From the skill directory, using decoded JSON in a private work directory:

```sh
python3 scripts/audit_graphics.py "$work/project.json" --format 1080 1920 60
```

Replace the example numbers with the brief. Exit 1 means a mismatch, exit 2 means invalid input. For a blank project authorized for this edit, correct the settings with project_update if available and read back. For an existing composition preserve the original. When a new version is authorized, create a separate project at delivery size and verify its ID. If restricted to an incompatible canvas, report the exact constraint before building. Never stretch a landscape layout to fill portrait. Use the duration check after establishing a full-length base.

## 2. Prove the idea in one transition

Sketch each shot as **subject, action, landing, handoff**. Choose a physical rule that explains how the next shot comes out of the last. Block the hardest transition with flat colours, real copy and a single accent. Preview at phone size. If two consecutive holds are the same centred word with different decorations, change the framing or interaction before polishing. Keep a centred end card when it earns the hold.

- For a lens move, place a foreground edge crossing the frame, a readable subject and a far field. Use camera_add at root with empty parentIds. Read the fitted camera Z and verify the camera is active. Use location [x,y,z] keys for depth. Start small relative to camera distance, keep objects in front of the lens, and check near and far edges move at different rates. Test camera_move on a free interval. Check the following frame for a snap back. See [camera setup](motion-graphics.md).
- For a graphic match, track one contour and its direction across the cut. For example, extend a crossbar to the screen edge, use it as the wipe, then retract the same line as a cursor. Inspect the midpoint where a jump is easiest to hide. Use a real mask only after testing the layer order.
- For type, first set the full word as a temporary spacing reference. Align individual glyphs by optical gaps and baseline, then hide the guide. Test the widest pose at phone size. Seat the syllable carrying the accent first or last. Let a secondary motion finish after the main word is readable. Keep the final brand spelling exact.
- For light, separate the crisp silhouette from its spill. Animate the spill on a softer duplicate behind the source. Compare with spill off at peak brightness. If the silhouette closes up, reduce the spill or remove the duplicate. Sample the peak and recovery. Reserve the brightest frame for the main event.
- For audio, inspect the requested source, use beats_analyze if available and listen for phrase changes. Put the contact on the selected transient, then time anticipation backwards. Leave quieter space before the strongest hit. Never assume a sound asset exists. For a silent brief use visual rhythm. Report missing requested audio and any unverified sync.

## 3. Build coordinated editable motion

Read [the Python workflow](scripts.md). The examples below use fresh root shape or text layers only. Create them at their final coordinates with positive visible opacity. Read detailed layer_info for each, including sampleMs. Each layer must cover the full move. First and last values hold outside the keyed interval. Reserve dedicated layers for the effect. Use the current project snapshot after creating them.

```sh
python3 scripts/choreograph.py gather "$work/project.json" "$work"/dot-*.json --start 8 --contact 106 --depth 120 > "$work/gather.json"
python3 scripts/evaluate_edit.py "$work/project.json" "$work/gather.json" "$work"/dot-*.json
python3 scripts/choreograph.py assemble "$work/project.json" "$work"/glyph-*.json --start 252 --contact 326 --depth 160 > "$work/letters.json"
python3 scripts/evaluate_edit.py "$work/project.json" "$work/letters.json" "$work"/glyph-*.json
```

Use zero-padded filenames in reveal order, 2–32 per batch. Frames are zero-based at actual fps. Allow at least 16 frames between start and contact. Adjust depth in canvas units for the actual camera, or omit it for 2D. Mirror with --mirror. For a restrained result, reduce displacement and check the curve into each key.

- **gather** bends paths into the base positions, staggering starts and arrivals. Particles disappear at landing. Put a separate solid core underneath. Target different points on a contour to draw a shape. Vary dot size and opacity by plane. Linear samples trace a curved path with increasing speed. Inspect for facets on long moves.
- **assemble** reveals each layer from alternating sides of the baseline, with staggered rotation, stretch and a short correction. The last letter settles at contact. For a sharp musical accent align the first overshoot instead if that reads as contact. Avoid using the same entrance again on the next line.

Inspect the JSON and send it to keyframes_batch as a dry run. Check project ID, layer state, warnings and available history before applying once with dryRun false. Re-read each affected layer into fresh files, then run evaluate_edit.py with the original plan, fresh files and --verify. Inspect actual PNGs even when validation passes. If Python is unavailable, author a small batch by hand using the same timing principles.

## 4. Worked revision of a 15-second launch

A reviewed 60 fps render and matching XML had 717 keys, 42 glow instances across 85 effects, a landscape canvas, one Z plane and no camera. The opening and climax both sent six blurred bars to centre. The letters already had stagger and overshoot. Keep that spacing work. Give the surrounding motion a purpose. The following is an unrendered redesign for a vertical brief, adaptable to other copy.

| Seconds | Build | What to inspect |
| --- | --- | --- |
| 0–2 | A seed near the lower third pulls fine points up into four curved lobes. Put the nearest streak partly outside frame. Move through the gap. | A clear moving silhouette appears in the first half second. At convergence the negative space still defines the mark. |
| 2–4 | Resolve into a four-point sparkle with concave sides. Test the actual outline before lighting. Extend its lower tip into the first title baseline. | At thumbnail size the mark reads as a sparkle. Look for a second stray centre during the handoff. |
| 4–7 | Push through the brightest tip. Let the first letter edge fill the screen, then reveal the remaining glyphs at different depths. | Near and far objects separate. All letters settle to one baseline with optically even gaps. |
| 7–10 | THINK lights a short branching path. A selected branch draws the outline of CREATE. Its corners release into an expanding lattice for EVOLVE. | Scrub without reading the words. Each verb should still be distinguishable. Remove empty UI cards. |
| 10–13 | Fold that lattice inward in waves. Hold the tiny core briefly, then release a single expanding edge that uncovers the brand. | Compare with the opening. The climax should have a different silhouette, direction change and larger scale range. |
| 13–15 | Hold the brand and tagline while the edge recedes. Let a point escape toward the opening seed. | Compare the last two frames with the first two for position, brightness and direction. Play twice when possible. |

## 5. Revise before delivery

1. Request frame_preview in groups of at most eight. For each transition inspect the approach, last clear outgoing frame, midpoint, first clear incoming frame and settle. For a 60 fps 15-second loop include 8, 25, 14975 and 14991 ms. Check returned times. Compare the sequence at small size and check fine edges at full size.
2. Pick the weakest interval. Name the visible defect, save its before samples, change one cause, and compare the same times. Keep the stronger version. Repeat for remaining visible defects. If a change regresses, restore it. Stop repeating an ineffective fix and identify the missing capability. For limited clients, report unavailable previews and use readback without claiming visual approval.
3. Run the final audit on the XML or on fresh project_info plus all root layer_info files. Use --depth only when perspective travel is intended. A review hint is a question to inspect. A deliberate simultaneous impact or a graphic 2D style can be correct.

```sh
python3 scripts/audit_graphics.py "$work/project.json" --format 1080 1920 60 --duration-ms 15000 --depth --layers "$work"/root-*.json
python3 scripts/audit_graphics.py "$work/project.xml" --format 1080 1920 60 --duration-ms 15000 --depth
```

The audit checks available format fields and root layer patterns. It skips nested scene motion and parented positions. Distinct Z values alone cannot prove visible parallax. Review actual playback if available, using [motion sampling](creative-direction.md) to find suspicious holds. Verify delivered file dimensions and audio separately when exporting. Report the saved project, one concrete before/after observation and what remains unverified. Never award a quality score from layer counts or tests.

## 6. Check type through the camera move

A vertical promo passed the format audit and used real depth, yet a left-aligned headline lost its first letter as the camera panned across its hold. Position keys stayed constant while the word slipped off screen. A tiny ring against a dark field was also the only visible subject between two titles. These failures need rendered checks.

1. Schedule previews from the actual scene. Supply project_info followed by detailed layer_info for the root text and cameras, or one exported XML. The helper samples each hold at five positions and includes camera keys inside it. It groups letters sharing a trim and uses bright opacity keys as a timing estimate. Manually add frames for nested text, overshoots, masked reveals, low-opacity copy and the gaps between holds.

```sh
python3 scripts/check_titles.py "$work/project.json" "$work"/title-*.json "$work"/camera-*.json
python3 scripts/check_titles.py "$work/project.xml"
```

2. Submit each previewRequests entry to frame_preview. Read the full word on the first, middle and **last** clear frame. Check punctuation and the first and last glyph against all four edges. Verify again after changing camera, wrap width, font or Z. With local PNGs and Pillow, choose the vertical band containing the word and excluding other bright objects. Top is 0, bottom is 1. For a light title around the upper third try the following.

```sh
python3 scripts/check_titles.py --band 0.28 0.43 --margin 0.06 "$work"/hold-*.png
```

Results follow input order. Exit 1 flags missing high-contrast pixels, edge contact or a narrow horizontal margin. For dark letters on light use --dark-text. The detector counts foreground columns, cannot read words, and can miss a fully cropped glyph. A clean margin around the remaining letters can still conceal a missing letter. Compare the actual spelling to the brief. When Pillow is unavailable inspect each PNG directly. Never infer framing from a successful audit.

3. Repair the worst frame first. For a left-aligned headline, inspect the whole wrap box. Move the text inward or reduce the camera sweep. If the whole word fits at one instant only, compensate its motion through the hold. Preserve the layout relationship to any drawn lines. On a copy, offset all relevant location keys together while retaining their timing, easing, Y and Z. Use dryRun, read back and compare before/after with the same preview times. Check the opposite edge too.
4. For a transition that feels empty, sample every 2–3 frames around the handoff. Follow one visible contour. Keep the outgoing shape alive through the first incoming stroke, or have a travelling glint draw it. For a sparse field, give a few leading points tapered followers delayed by 2, 4 and 6 frames at 60 fps. Compare against the plain version. Remove followers if they distract or overload playback. For a grid collapse, rotate the outer nodes during the hold, then pull them into the core in waves. Match the brightest moment to the release. Use a deliberate pause only when the next action reads more clearly because of it.
