# Kinetic type

## Motion graphics

Build a readable still composition at the hold frame first. Choose a primary line, one secondary line and a supporting shape. Use contrast, alignment and empty space to separate them. Animate the eye path in that order. Offset related entrances by 2–4 frames at 30 fps. Let the title settle while a smaller element finishes moving. Keep the hold long enough to read the actual words.

- Shapes use full pixel dimensions. The centre of a 1080 × 1920 composition is `[540,960]`.
- Text size uses project units. The renderer sets the font size to three times `size`. A value of 32 gives a 96 px font before scaling, with visible height depending on the face. `wrapWidth` is in pixels. Check where lines break, especially with long words.
- Set font explicitly on each text layer. The default is heavy Roboto. Test against a default control in frame_preview as described in [Creative research](creative-research.md). The examples below are syntax examples, never a shortlist for a new campaign.
- Examples of bundled fonts are `googlefonts?name=Anton&weight=400`, `googlefonts?name=Inter&weight=700`, `googlefonts?name=Space Mono&weight=700` and `googlefonts?name=Roboto&weight=900`. Use a face that contains the requested script. Check the actual rendered glyphs.
- The [Termux demo](https://github.com/KaKE-567/AbsentMotionMCP/blob/mcp-server/examples/mcp_motion.py) animates two lines of type, a falling dot and delayed accents in one batch. It creates a new project only with `--demo`.

**Type and line reveal.** First test [native progress and transform](native-effects.md) on one shaped text run. When two words need independent squash and stretch, use separate text layers. Starting at each word's entrance, try scale [0.90,1.14], [1.08,0.87], [1,1] at offsets 0, 3, 8 frames at 60 fps. Keep the resting baseline aligned. Start the layer at the entrance or hide it before the first key. The first keyed value can otherwise appear early.

Try a [fixed edge pivot](native-effects.md#fix-an-edge-with-a-pivot) for a new underline. For a centred-pivot fallback of width L starting at x, animate a centred rectangle's horizontal scale from 0.001 to 1 over 41 frames. At each endpoint place its centre at `x + L × scaleX / 2`. Give position and scale the same destination easing `cubicBezier 0.42 0 0.58 1`. With L = 600 and x = 180, the centre goes from 180.3 to 480. Check the left end at the midpoint. This assumes an unrotated rectangle with a centred pivot in the same coordinate space.

### Check the hold

Test the longest line with the actual font and language. Check that marks above and below letters remain intact. Keep complex-script words together. Split by phrase instead of individual code points. For an opening line and supporting line, try a 133 ms offset and give the first line a stable baseline while the second lands. Read the complete title aloud at playback speed. Extend the hold if the exit begins before you finish.

For a shorter label using the same underline style, measure the new line first and recompute both position endpoints. A smaller scale alone moves the left edge when the pivot is centred.
