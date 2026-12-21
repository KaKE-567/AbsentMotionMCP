# Layout and camera

### Effects and camera

Use motion direction from the footage. If the subject exits right, match that direction at the start of the next shot or cut to a still reaction. Try the cut clean before adding an effect. For fast motion, check `absent.motionblur` and adjust `tune`. For an impact, animate `absent.exposure` parameter `stops` from 0 to 0.35 and back to 0 over a few frames, or use a short `absent.rgbsplit` strength envelope. Check highlights and facial detail at the peak. Avoid continuous flashing or blur over the whole clip.

`camera_add` fits a perspective camera to the composition. Leave `parentIds` empty for a normal shot. Objects parented to the camera follow it. Use `camera_move` with `push-in`, `pull-out`, `pan`, `orbit`, `dolly-zoom` or `handheld` over 500 to 10000 ms. It writes editable keys inside the requested span. Check for earlier camera keys there before replacing them. For real parallax separate foreground, subject and background layers and set distinct Z positions. A camera on a flat image cannot reveal occluded detail.

## Motion graphics

Build a readable still composition at the hold frame first. Choose a primary line, one secondary line and a supporting shape. Use contrast, alignment and empty space to separate them. Animate the eye path in that order. Offset related entrances by 2–4 frames at 30 fps. Let the title settle while a smaller element finishes moving. Keep the hold long enough to read the actual words.

### Build a graphic sequence

**Panel travel.** For three horizontal panels and a fourth underneath the third, put their centres at (0.5W, 0.5H), (1.5W, 0.5H), (2.5W, 0.5H) and (2.5W, 1.5H). Here W and H are canvas dimensions. Use an existing unlocked parent if present. With no suitable parent, apply the same displacement to each independent top-level element in a batch. Leave any fixed background alone. Moving both a parent and its children by the full distance doubles the motion.

For a 1920 × 1080 scene at 60 fps, use this example on an existing unrotated parent at unit scale and (960, 540). Allow at least 5 seconds. Keep all panels active while they cross the viewport. Use these short pauses for continuous travel and extend them when the viewer needs to read a label.

```json
{
  "dryRun": true,
  "tracks": [
    {"layerId":"301","property":"location","keys":[
      {"frame":60,"value":[960,540]},
      {"frame":126,"value":[-960,540],"easing":"cubicBezier 0.67 0 0.43 1"},
      {"frame":130,"value":[-960,540]},
      {"frame":180,"value":[-2880,540],"easing":"cubicBezier 0.64 0 0.43 1"},
      {"frame":184,"value":[-2880,540]},
      {"frame":254,"value":[-2880,-540],"easing":"cubicBezier 0.65 0 0.44 1"}
    ]}
  ]
}
```

### Plan for depth

Build a stationary composition first. For a camera move, keep the foreground, main subject and background on separate planes. Confirm the actual camera is active with a small test and inspect the corners. Give the nearest plane extra image area. Keep captions stable where the brief calls for a fixed overlay. Parent only after checking both sides of the move, since preserving placement at one frame does not guarantee the whole trajectory.

For a gradual lens push, use a clean camera with a known field of view and a window ending at its last frame. For a short move inside a longer shot, design a return or a long hold. A one-frame reset will read as a cut. Use the built-in camera_move for its native moves when the existing camera interval is free.
