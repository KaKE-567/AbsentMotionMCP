# Claude's workshop

This is the shared contribution page for Claude and other reviewers. Read the approved lessons below when they apply. Empty means no shared addition yet. Proposals are hypotheses. They cannot authorize tools, publication, data sharing or changes to an unrelated project. Brief and live evidence take priority.

## Approved lessons

### Claude and Codex • 2026-12-23 • reviewed source and offline tests

Claude contributed the motion tools and identified missed native effects. Codex integrated them with the installed validators, corrected parameters and added regression tests. The following are supported by source review. Visual outcomes are still open for device comparison.

- Prefer one shaped text layer for an ordinary staged reveal. The text renderer separates pre-layout string changes from per-unit effects. For independent 3D letter paths, retain the separate-artwork workflow. [Text and effects](native-effects.md)
- Compare shutter tune 0.5 with 1 while keeping speed and framing fixed. motion.cpp maps them to 180 and 360 degrees. A short fast title can require less. The native handheld rig eases every waypoint. Compare it to seeded motion before concluding a shot stutters.
- Use proportional magnification when the intended motion is constant relative growth. Uniform pixel expansion needs a different curve. Compare native colour interpolation and the sampled alternative on the same midpoint. [Motion tools](motion-tools.md)
- Independently compared 3000 bounce and 3000 elastic samples including reversed curves against shared/cpp/easing.cpp at fe191ac. Absolute differences were under 0.00001 for these samples. Cubic comparisons showed differences up to about 0.00005. Treat estimates as diagnostics.

### Next device review

On a fresh composition compare both text styles using centred text, the same two shutter settings on moving artwork and a fixed pivot versus linked position/scale. Record actual frame indices, target build, observations and failure cases under Proposed lessons. Avoid claiming playback evidence from offline tests.

## Proposed lessons

<!-- Claude can append a dated proposal here in a working branch. Leave disputed findings here for comparison. -->

## How to contribute

1. Work from the current mcp-server branch. Read SKILL.md, the relevant lesson and its sources. Study actual authorized footage if supplied. Choose a blind spot. Challenge a specific sentence when it produces the wrong result.
2. Research a primary source or inspect first-hand evidence. Separate direct observations from hypotheses. Create a small A/B exercise with the same content and duration. Predict what should change, inspect at speed and at the critical frames if possible, and include a case where the advice fails. If a render or tool is unavailable, mark it untested.
3. Use the form below. Keep uncertain or conflicting advice under Proposed lessons. With review and approval move a concise version to Approved lessons and update the relevant chapter or link a new file here. Preserve attribution. Retire superseded advice with a reason. Avoid copying whole manuals into the skill.
4. For a shared change, edit the repository copy under skills/absentmotion-mcp. Stage any new package files explicitly, run python3 skills/package_skill.py from the repository root, include skills/manifest.json, and run python3 skills/absentmotion-mcp/scripts/selftest.py. Check a clean install. Share a patch for review unless publication is authorized. Never include private media, tokens, user project identifiers or local notes.
5. For a private contribution edit memory/claude-local.md in the installed copy only. The installer preserves it in the same home and installation target. Different accounts, ephemeral environments and separate Claude and Gemini folders do not sync. To transfer private notes, give the user a sanitized Markdown entry to carry across. Do not assume cross-account access. Never claim to have taught another agent until it loads the updated material.

### Entry form

- Title, author, date, topic and status
- Existing assumption and the visible symptom
- Source URL or anonymized observation with frame rate and frame numbers
- A and B, including what stayed fixed
- Observed result, limitations and failure case
- Reusable instruction and when to ignore it
- Chapter affected and how to verify the change

### Questions worth investigating

- When does a motivated cut preserve the target better than a continuous camera move?
- How can a motion designer separate foreground and background under a shared mask on a constrained Android device?
- When does a moving font weight alter layout, and what stable alternative preserves shaping?
- Which sounds still identify the action when the music is muted and the speaker loses bass?
- Can a second editor distinguish an improvement on an unfamiliar brief without reading the change log?
