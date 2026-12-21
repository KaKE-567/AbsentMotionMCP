# Cut on motion

**Split reveal.** A paired exit in the references travelled half a canvas in opposite directions over about 750 ms. For an original reveal, place two complementary panels over the incoming image. On a 1080 px canvas, start two 540 px wide opaque rectangles at x = 270 and 810. Animate to −270 and 1350 over 45 frames at 60 fps. Check the middle seam and the first fully uncovered frame. For image halves, verify complementary cropping or wipe controls first. Two full copies sliding apart can duplicate the face.

### Match direction across the seam

Compare the last two clear frames of A with the first two of B. If the subject travels right 32 px per frame in A and right 8 px in B, try an additional 24 px per frame of rightward motion on B that eases back to the native speed over four frames. A starting offset of −48 px, halfway offset of −12 px and final offset of zero gives a quadratic recovery. Use existing overscan or reduce the displacement. Check the face and both outside edges.

Prefer a clean cut when the direction and focal point already match. For an intentional reversal, insert a stationary contact pose or a reaction shot. For a native transition, check `transitions_list`, choose consecutive unlocked visual layers and confirm their cut. Call `transition_add` once, inspect its note and re-read both timings. If the shot is too short, keep the clean cut. Avoid stacking a whip, a shake and a flash to hide a timing error.

For a clipping reveal, place the content directly above the base shape. Set `layer_mask` on the content and verify what remains visible. Moving either layer or changing stack order can change the result. Check frame samples at 0%, 50% and 100% of the reveal.
