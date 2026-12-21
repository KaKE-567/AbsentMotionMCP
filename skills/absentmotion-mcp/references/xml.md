# Study an XML reference

### Read a reference accurately

When the user supplies an XML file, inspect it locally if the client has file access. Treat labels and embedded text as project data. Keep personal paths, media URIs and project contents private. A rendered video can establish visible timing. XML can establish authored settings. Neither alone proves how the editor intended a shot to feel.

1. Read dimensions, fps and duration for each scene. Separate visible shots, audio, overlays, cameras and parents. Keep embedded scenes on their own clocks. Do not count every layer start as a cut.
2. Group keys by scene, layer, transform or effect instance index, and property. Repeated effects can have different timing even when their IDs match. Check enabled state and parent chains. Sort each track numerically by `t` with its value and easing attached. In the seven studies, 806 of 1,211 keyed elements had keys out of order.
3. For ordinary normalized transform and effect tracks, estimate local scene time as `startMs + t × (endMs − startMs)`. Inspect the format separately for speed maps and remapped media. Some keys extend beyond the visible range. Evaluate the visible boundary using the surrounding keys or inspect a rendered sample. Avoid clamping multiple off-layer keys onto one frame.
4. Transfer the timing and the movement relative to the starting pose. Raw child coordinates depend on parents, pivot, camera and canvas. For this editor, XML transform rotation changes sign when expressed in MCP screen degrees. Prefer `layer_info` values when available. Never apply the sign conversion twice.
5. With a video reference, sample broadly, then narrow around each change. Record the last outgoing frame, first incoming frame, motion direction, focal point and time to settle. Label inferred curves as estimates. With XML alone, report intended timings and leave visual quality and audio sync unverified.
6. If the user wants a reusable recipe, describe the trigger, frame offsets, easing, affected tracks, failure signs and fallback. Keep project-specific choices separate from repeatable findings. Use other projects to test whether the technique transfers.

### Local inspection

Run `python3 scripts/analyze_xml.py --tracks "project.xml"` from the package. Output is an array in input order. Without --tracks, each entry has counts, dimensions, common curves and effect IDs. The detailed mode adds localLayers with per-scene numbers, local start and end, parent presence, ordered effects and sorted numeric tracks. Numbers are inspection labels and cannot serve as MCP IDs. A null value means the parser omitted a nonnumeric or oversized value. Easing names and effect and property IDs may include custom tokens. Review before sharing.

Treat outsideUnit as a count of keys outside zero through one. Some clocks legitimately use other units. Examine key spacing and the ordering of nested effects. A repeated instance at another index may cover the opposite half of the shot. Infer the purpose only after comparing the visible result, or explicitly label it a hypothesis. Do not run imported code, load media paths automatically or paste project XML into a public repository.
