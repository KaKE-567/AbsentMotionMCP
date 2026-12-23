# Native animation and effects

Start with the action. Use effects_list to find the installed definition and confirm IDs, defaults, choices and ranges. Some builds expose a subset. Inspect existing effects with layer_info. For a new effect use effect_add on a working layer. Re-read the index after changing the stack. Set fixed parameters with effect_update. Animate a numeric parameter using keyframes_batch with layerId, effectIndex and the exact parameter ID as property. Use merge, dryRun and free tracks. Check the returned state and intermediate PNGs before extending. A listed effect alone does not demonstrate working playback.

## Keep a text run together

For a prompt, type as a single editable text layer. In the renderer, absent.textprogress with style 0 (Classic, the renderer fallback) reveals units in the existing layout. Set start to 0 and run progress 0 to 1. The initial and final layout should share a baseline. Style 1 (Standard) changes the string before layout. That permits a literal typewriter reveal but can shift a centred line or change wrapping. Try left alignment with enough wrapWidth and compare the first glyph at quarter, half and full reveal. Check the actual style on the added effect. Do not infer the preset from the renderer fallback.

For an entrance by character, word or line, try absent.texttransform with unit 0, 1 or 2 respectively. Use version 1 for the overlap model below. Verify shaping on ligatures, spaces and combining marks. Count actual animated units. Use separate layers when the letters need individual depths, masks, artwork or trajectories unavailable in a single run.

From the installed folder run

```sh
python3 scripts/motion_math.py stagger 5 2 6
python3 scripts/motion_math.py stagger 5 2 6 --method texttransform
```

Five units start two frames apart. Each takes six frames. The last begins at frame 8 and finishes at 14. For Classic progress, softness is 6/2 − 1 = 2. Use a linear progress sweep over 14 intervals. For transform use version 1, Square curve 0, offset 0, end 1 and overlap 2. Animate start from 0 to 1 over 20 intervals, keeping alpha at −1 and adding a small position offset if desired. The square selector releases the last unit before the end of the sweep. Reverse order, other shapes, offsets and changed versions alter this schedule. The command prints a worksheet with descriptive strings. Never submit that worksheet as a batch.

For a typed command, hold the complete line until the press can be read. Check the leftmost character while the camera travels. Keep the pointer visible and reveal a created feature before using it. Avoid moving the entire sentence every time a letter appears.

## Fix an edge with a pivot

For an unrotated 600 px rectangle centred in its local geometry, put pivot at [-300,0,0] and set location to the desired left endpoint, for example [180,960,0]. Keep those constant. Animate scale from [0.001,1] to [1,1]. In this simple case screen X = location X + scale X × (local X − pivot X), so the left edge stays at 180. Moving the pivot without adjusting location shifts the artwork. Test a fresh layer at start, middle and end. On a parented, already animated or optically offset layer, first measure the local bounds. Use matched position and scale tracks if the existing pivot must remain unchanged.

## Choose the right kind of blur

- Motion blur integrates movement. In shared/cpp/motion.cpp, absent.motionblur and absent.shutterblur use an angle of 360 × tune degrees. The renderer fallback of 1 means 360°. Compare 0, 0.25 and 0.5 on the fastest frame. At 60 fps, 0.5 is a nominal half-frame exposure of 1/120 s. Check the position, scale and rotation switches. Zero disables this pass. A fast small word can need less blur than the background.
- Lens blur suggests focus. Query absent.lensblur for the available controls. Place a near element over a far one. Start the far object soft, hold the near silhouette, then exchange focus when the viewer has a reason to look beyond it. Check for cutout halos against a contrasting edge. Preserve a readable interval for copy. If unavailable, isolate a plane for a soft blur and describe the approximation.
- Echo repeats earlier or later poses. With absent.echo inspect count, seconds, alpha and mode. Start with two faint copies on a moving accent. Verify actual time direction by checking a recognisable position. Watch the tail across the cut. Shorten its interval or trim the dedicated accent when it obscures the next pose.

## Draw, repeat and follow

1. **Stroke reveal.** Start with a clean open stroked path and no competing fill. Query absent.drawingprogress. Identify the range controls, hold the beginning and animate the endpoint from empty to full. Compare quarter, half and full length. A backward reveal may come from path direction. For a traveling dash, advance both boundaries while preserving their separation. Check the cap and corner joins.
2. **Repeaters.** Build one tick at its final size. Try absent.radialrepeat with count, radius, angle and sweep for a dial. Watch for a doubled seam on a full turn. For a row use absent.linearrepeat, for a lattice try absent.gridrepeat. Animate the shared geometry, then isolate a unique hero if it must break rhythm. Check preview cost at the largest count. A repeater cannot replace independently edited content.
3. **Along a path.** Query absent.movealongpath and verify that the available editor can supply the path. Animate progress 0 to 1. With rotate enabled, inspect the tangent at bends and correct orientation. Keep labels upright by disabling rotation. Check offset and coordinate mode before moving a parent. If path selection is unavailable, sample the route as location keys with equal arc-length steps for steady travel. Use time easing only once.
4. **Combine selectively.** Draw a route, follow its visible tip with a marker and leave a brief echo only at the turn. Match the two positions at 25%, 50% and 75%. Matching progress values alone cannot guarantee alignment on different path parameterizations. Remove any pass that conceals the contact.

## Source trail

Reviewed against the [renderer](https://github.com/KaKE-567/AbsentMotionMCP/tree/fe191ac42c3127622ff3a01ee1b6ba5f8231d641/shared/cpp) in text.cpp, textanim.cpp, motion.cpp, effects.cpp and model.cpp, plus the MCP MotionTools.kt schema. Examples are exercises to preview on device. No on-device rendering is implied.
