# Designing the shot and reviewing the result

Adapted from Kimi’s independent craft notes, 23 December 2026. Use with [camera blocking](camera-blocking.md), [easing graphs](easing-graphs.md) and [motion lab](motion-lab.md). These are experiments to run on rendered footage. The numbers are starting points.

## Decide what the viewer should see

Write one sentence describing the visible change. For example, the cursor switches the city to dusk and the windows answer. Freeze before, during and after. If the viewer looks at a spinning ornament during the switch, pause or remove the ornament. Start with one subject and one responding motion. Add a third only when it helps explain the action.

For an A/B test use identical colour, geometry, camera, start, end and duration except for the variable under test. With two scale curves, give both discs the same fill and show their shared start, midpoint and end. A fixed ruler makes a spring measurable. Measure overshoot as excess distance divided by actual travel from the initial edge to the target. A page of simultaneous experiments is useful for debugging. For a reel, take one result and make it cause the next event. Keep labels and guides in the diagnostic copy.

Compare a centred composition with an offset one. Centre a balanced lockup or mirror comparison. For a moving subject, leave room ahead and test both ends. Check where the eye lands immediately after a cut. Match a landmark, shape or direction when that makes the next action easier to follow. Rhythm comes before eye trace in [Murch’s ordering](https://www.tlu.ee/~rajaleid/Basic_Editing_MA_2022/Editing_Theory_Fall_2022.pdf#page=40).

## Value, palette and light

Reduce a phone-sized preview to grey. Can you still pick out the subject, its contact point and the next reading position? Try grouping into a few large light and dark masses. A small sharp edge can win attention even in a middle value. With Pillow installed, run from the package root using an unused output path.

```sh
python3 scripts/value_check.py preview.png --matte '#ffffff' --gray study.png
```

Use the real background under transparency. The histogram counts grayscale pixels. Two compositions with identical histograms can direct attention differently. Compare the pictures. Sample the source or brand first. Try a 60/30/10 split of base, support and accent if everything shouts. Preserve multicolour brand marks. Reduce surrounding saturation before recolouring a product.

Draw a light arrow. Put a broad radial highlight toward the source and a tighter reflection on glossy material. Cast the shadow away from the source. Start tight at contact and soften with distance. For haze, lift the distant plane a little and lower its contrast. Check that type remains legible. A foreground crossing should reveal something. Compare with that layer disabled. Keep clean vector work clean when texture adds nothing.

A vertical gradient overlay tints by position. A [gradient map](https://helpx.adobe.com/ee/photoshop/using/applying-special-color-effects-images.html) maps tonal values to colours. Copy Background alone does not perform that lookup. Test each treatment against an untreated frame for clipped highlights, changed logos and skin. Check the actual tools/list, effects_list and parameter ranges before using gradients, paths, light layers, fog, noise, repeaters or masks. Document any simulated lighting. Test the slowest interval on the phone.

## Type and physical response

```sh
python3 scripts/type_scale.py 14 'Add dusk mode' --ratio 1.25 --fps 60
```

Lay out body, supporting line and headline on shared baselines. Try a wider ratio for drama. Check actual glyphs, descenders and whitespace at final size. Small text often benefits from open counters, a larger x-height and sturdier strokes. Try slightly looser capitals. Protect joining scripts from arbitrary tracking. Use asset_library for installed custom references when available and render a distinctive glyph probe to detect fallback. Sizes and settled reading frames are estimates. Exclude moments obscured by blur, motion and clipping. Recheck at the fastest camera interval.

Choose a word cascade, one emphasized keyword or a path that lands on a common baseline. Test native text progress and transform first. Compare the first partial word with the completed line for unintended recentering. Anchor bars at their fixed edge. For a deformable object with height factor 0.85 use width factor 1/0.85, about 1.1765, to preserve rectangular area. Keep UI text rigid.

## Camera and timing

```sh
python3 scripts/fov_lens.py 50 1080 1920
python3 scripts/velocity_match.py 100 10 240 12 .7 .7
python3 scripts/spring_keys.py 201 scale 28 14 --from .92 .92 --to 1 1 --zeta .85 --period 14
```

CameraRig uses the longer canvas dimension. With a 36 mm long edge, a 50 mm lens gives about 39.60 degrees vertically and 22.90 horizontally on this portrait canvas. fitZ assumes a centred neutral camera looking at Z zero. At a fixed position FOV changes framing. Move the viewpoint to change perspective. Truck past the front edge of a card to uncover the next control, pedestal with an ascending subject, or follow a curved path around real depth. Test a locked shot too. Check the silhouette at peak roll and avoid orbiting a flat logo edge-on. Use one seeded handheld trajectory if the story calls for it.

For continuous motion match signed screen speed and direction. The example leaves at 10 pixels/frame and enters with first handle (0.3, 0.15). Check both axes after camera projection. If direction reverses, show the brake or cut. Try a match cut before a whip. For a whip align direction and peak blur near the seam, then recover sharpness. Repeat a transition deliberately when it signifies a recurring action.

At 30 fps try these timings and scale frame counts with fps. Action and settle may overlap. Measure first peak and final error separately.

| Subject | Anticipation frames | Main travel frames | Settle frames | Trial damping ratio |
|---|---:|---:|---:|---:|
| Icon | 0–2 | 8–14 | 6–10 | 0.70 |
| Panel | 2–4 | 12–20 | 8–14 | 0.85 |
| Heavy product | 4–8 | 16–30 | 12–20 | 0.95–1 |

The [second-order step response](https://ctms.engin.umich.edu/CTMS/index.php?example=Introduction&section=SystemAnalysis) gives about 4.6%, 0.63% and 0.007% overshoot of travel at damping ratios 0.70, 0.85 and 0.95. Half-amplitude decay per complete cycle would require about 0.11, outside this helper’s allowed bounce. Period is the undamped period in frames. The helper emits dry-run JSON and separate diagnostics. Replace the example ID, confirm the live scale and available time, check sampled peaks, then inspect readback. Delay a flexible child a few frames and let it settle after the root. Skip delay on rigid attachments.

## Five-second product loop study

At 30 fps render frames 0 through 149. Frame 150 is the next cycle’s zero.

- 0–9. Hold a product just right of centre. Reserve space for one short callout.
- 10–39. Dolly about 6% of the camera-to-product distance. Let a soft near edge clear the detail by frame 30. Check the move with and without the edge.
- 28–42. Start the panel spring above. Place the transient on the visible contact. If contact is late, move the sound. Check the tail and music together on a phone speaker.
- 43–104. Hold the phrase through its reading window. Only then consider one small accent pulse. Remove it if the viewer misses the detail.
- 105–139. Withdraw the panel and return camera, focus, shadows and product to the opening pose. Ease into rest.
- 140–149. Hold cleanly. Play two cycles to check position, velocity and the audio seam.

Inspect frames 0, 24, 35, 56, 120 and 149 at 270×480 (777,600 pixels total). Keep each preview request within eight images and 2.5 million pixels. Check the actual peak separately. Watch at normal speed, half speed, muted, then audio alone when available. Name the weakest half-second. Change one cause and compare identical timestamps. Record symptom, change, evidence and remaining uncertainty. Never infer playback or audio from stills.
