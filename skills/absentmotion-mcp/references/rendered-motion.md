# Measure the rendered move

Use this when a reveal feels like a flat pan or the subject slides through a landing. Start with the intended reading order. For this exercise a foreground panel clears a lens, the lens lands on the click, then a spring-mounted tab catches up. The lens must stay readable during the tab movement.

## Direct the shot

1. Block the final frame first. Place the lens centre at (540,500) on a 1080-wide canvas. Hide the tab and lock the camera. Check that the opening panel actually reveals something.
2. At 60 fps try frames 0–11 for anticipation, 12–24 for the traverse and 24–48 for the hold. Keep the lens stationary in the world during the traverse. Move the camera sideways, separating the panel and distant wall in depth. Check both edges. Reduce travel if a plane runs out of image.
3. Start with a cubic timing curve (0.32,0,0.65,1) across the whole traverse. If the midpoint pauses, remove the unintended ease to zero at an intermediate key. If the lens coasts past contact, inspect both the camera and its parents. End the camera move at 24 and compare frames 23–26. A moving foreground can finish uncovering the lens independently.
4. Let only a flexible detail continue in the direction of travel after the stop. Try a small displacement at 25 and settle by 30. Extend the decay if it flashes. A rigid screw stays attached. Cut on the next action after the viewer has identified the lens. Check the outgoing and incoming focal positions at playback speed.

## Collect evidence

Use constant-rate rendered frames at identical resolution, crop and frame numbers. Start at frame zero. Mark a distinct corner or feature on the near panel (n), hero lens (h), far wall (f) and attached detail (d). Use x right and y down in pixels. Keep the same physical points. Inspect tracking drift manually, especially during blur. If occluded, split the interval or report missing evidence. Never fill gaps with planned key values. See [Adobe on tracking features and attachment points](https://helpx.adobe.com/in_hi/after-effects/desktop/animate-in-after-effects/track-motion/tracking-stabilizing-motion-cs5.html).

Copy the CSV header from the examples. Sample every frame near contact. Run from the skill directory.

    python3 scripts/rendered_motion.py examples/reveal-before.csv examples/reveal-after.csv --fps 60

These synthetic examples illustrate a combined redesign. For real revisions change one cause per pass. All vectors are mean pixels per frame over the reported gap. Hero screen speed is pixels per second. Larger gaps can hide reversals.

| Frames | Before | After | What to inspect |
| --- | --- | --- | --- |
| 23–24 | Near minus far x is 0 | −22 | Does the panel clear the lens too early? |
| 24–25 | Lens travels 600 px/s | 0 px/s | Does the click coincide with the stop? |
| 24–25 | Detail minus lens x is 0 | −3 | Is the tab visible without distracting from the lens? |
| 25–26 | Lens keeps drifting | Tab returns 3 px | Does the rebound look like a flicker? |

Subtracting common translation cannot isolate zoom, rotation, perspective or independent object movement. A flat pan can be intentional. Verify depth with a camera-only pass. Watch at normal speed muted and with sound. Report the weakest interval, the single change, the measured difference and what still looks wrong. If no render is available label the review pending.
