---
name: absentmotion-mcp
description: >-
  Edit videos and motion graphics in AbsentMotion (the open-source CapCut/Alight
  Motion alternative) through its built-in MCP server. Use when a user asks to
  make an AMV, edit clips to music, build kinetic typography, title cards,
  motion graphics, add effects/transitions/keyframes/3D objects, speed ramps,
  beat-synced cuts, or export video — via the AbsentMotion MCP HTTP endpoint.
  Covers connecting, the full tool reference, recipes, fonts, effects and the
  look-check loop.
license: Apache-2.0
metadata:
  author: claude-code
  version: 1.0.0
  category: content
  tags: "absentmotion, mcp, video-editing, amv, motion-graphics, android"
---

# AbsentMotion MCP Editing

AbsentMotion is a free open-source motion-graphics/video editor (Android + desktop).
This skill drives it remotely through its built-in **MCP server** (HTTP JSON-RPC 2.0,
Streamable HTTP). The same model as After Effects scripting, but for AbsentMotion's
own scene model (layers, keyframes, effects, transitions, beats, export).

## Step 1: Connect

The user enables it in the app: **Settings › Advanced › MCP server** (off by default).
They tap **Connection details** and send you a JSON config like:

```json
{ "mcpServers": { "absentmotion": {
    "type": "http",
    "url": "http://192.168.29.177:8615/mcp",
    "headers": { "Authorization": "Bearer <token>" } } } }
```

- Endpoint: `POST /mcp` (also accepts `GET /` for a plain info page).
- Auth: `Authorization: Bearer <token>` header.
- JSON-RPC 2.0: `initialize`, `tools/list`, `tools/call`, `ping`.
- If the server runs on the same phone as your shell, use `http://127.0.0.1:8615/mcp`.
- **Keep the app in the foreground.** A foreground service keeps the server alive in
  the background in newer builds, but the safest is leaving AbsentMotion Test open.
- Token changes when the app is reinstalled. Always use the config the user pasted last.
- A tiny Python client you can drop in a scratch dir:

```python
import json, urllib.request
AUTH = 'Bearer <token>'; URL = 'http://127.0.0.1:8615/mcp'
def call(name, args=None):
    body = json.dumps({"jsonrpc":"2.0","id":1,"method":"tools/call",
                       "params":{"name":name,"arguments":args or {}}}).encode()
    req = urllib.request.Request(URL, data=body,
        headers={'Authorization':AUTH,'Content-Type':'application/json'})
    d = json.load(urllib.request.urlopen(req, timeout=120))['result']
    if d.get('isError'): return {'error': d['content'][0]['text']}
    out = {}
    for b in d['content']:
        if b['type'] == 'image': out['b64'] = b['data']; out['mime'] = b['mimeType']
        elif b['type'] == 'text':
            try: out.update(json.loads(b['text']))
            except Exception: out['text'] = b['text']
    return out
```

## Step 2: The edit loop (MUST follow)

1. **See what's there**: `projects_list` → `project_info` → `layers_list` → `media_list`
   → `device_media_list`.
2. **Create/open the project**: `project_create` (opens it) or `project_open`.
3. **Set the canvas/duration**: `project_update` (`width, height, fps, durationMs, bgColor`).
   Portrait AMV: 1080×1920 @ 30 fps. `durationMs` sets the scene length.
4. **Add layers**: `shape_add`, `text_add`, `media_import` (device uris), `camera_add`.
5. **Animate**: `keyframes_set`, `effect_add`/`effect_update`, `animation_add`,
   `transition_add`, `speed_curve`, `beats_analyze`/`beats_mark`.
6. **LOOK at the result** — `frame_preview {atMs}` returns the rendered PNG as an
   MCP **image content block** plus summary JSON. Save `b64` to a `.png` and Read it
   (it is an image you can see). Check 3–4 timestamps: start, each reveal, mid, end.
7. **Fix what you see** (overlaps, wrapping, too small/large, off-centre), re-render,
   repeat until clean. This loop is the whole job — never ship without looking.
8. **Save + export**: `project_save`, then `project_export {kind:"video", shortSide:1080,
   fps:30, quality:0.65, name:"..."}`. It lands in `Movies/AbsentMotion/` (frames in
   `Pictures/AbsentMotion/`). Return the `where` and `uris` to the user.

`frame_preview` is cheap (≈1 s) and returns a 405×720 PNG by default (long side 720).
Pass `width`/`height` for a bigger look if needed.

## Step 3: Tool reference (45 tools)

### Projects & inspection
| Tool | Args | Notes |
|---|---|---|
| `projects_list` | — | `{projects:[{id,title,width,height,fps,durationMs,modified}], open}` |
| `project_info` | — | open project: title, size, fps, durationMs, playheadMs, layerCount, bookmarks, media |
| `project_open` | `id` | opens (closes the current one first) |
| `project_create` | `title,width,height,fps,bgColor,open` | creates + opens by default |
| `project_update` | `title,width,height,fps,bgColor,durationMs` | `durationMs` never shrinks below the longest layer |
| `project_save` | — | flushes edits to disk |
| `project_export` | `kind: video\|audio\|gif\|frame, shortSide, fps, quality, codec, container, name` | saves to the gallery |

### Layers
| Tool | Args | Notes |
|---|---|---|
| `layers_list` | `kind?, includeHidden?` | each: id, kind, label, startMs, endMs, x, y, rotation, scaleX/Y, opacity, text, mediaUri, effects |
| `layer_info` | `id` | detail: color, shape, size `{width,height}`, keyframes per property, effect params |
| `layer_update` | `id, label, startMs, endMs, x, y, rotation, scaleX, scaleY, opacity, color, text, font, textSize, locked, hidden` | transforms write plain values (they replace keyframes) |
| `layer_delete` | `ids: [id]` | |
| `layer_duplicate` | `ids: [id]` | returns new `ids` |
| `layer_reorder` | `id, index` | index 0 = bottom |
| `layer_blend` | `ids, mode` | normal, multiply, screen, overlay, soft-light, hard-light, color-dodge, diff, exclusion, subtract, hue, saturation, color, luminance, mask, exclude … |
| `layer_mask` | `id, on` | clipping mask: clips to the layer directly below |
| `layer_parent` | `ids, parent` | children follow the parent's transforms |
| `layer_color` | `layerId, color` | solid fill colour `#AARRGGBB` or `#RRGGBB` |
| `layer_trim` | `layerId, startMs, endMs` | trims layer + media in/out points |
| `layer_split` | `layerId, atMs` | splits into two layers |
| `layer_speed` | `layerId, speed` | simple speed (0.05–100) |
| `speed_curve` | `layerId, points:[{u:0..1,speed}]` | speed ramp (2–10 points, speed 0.1–10); `[]` resets |

### Shapes & text
| Tool | Args | Notes |
|---|---|---|
| `shapes_list` | — | parametric ids: `.rect .roundrect .circle .triangle .star .line .poly .arrow .pie .heart .moon .plus .arc …` |
| `shape_add` | `shape, x, y, width, height, color, startMs, endMs, rotation, label` | **`width`/`height` are FULL sizes in px** (the tool halves them internally). `x,y` is the layer centre. |
| `text_add` | `text, x, y, size, color, font, align, wrapWidth, startMs, endMs, rotation, stroke, bold` | `size` ≈ px (18 is the app default and looks small). `wrapWidth` defaults to `width-80`; text WRAPS at that width. |
| `text_update` | `id, text, font, size, color` | font string like `googlefonts?name=Bangers&weight=400` |

### Keyframes & animation
`keyframes_set {layerId, property, keys:[{ms, value, easing?}], effectIndex?}`
- `property`: `location` → `[x,y]`, `scale` → `[x,y]`, `rotation` → degrees (screen-space,
  the tool negates internally), `opacity` → 0..1.
- `effectIndex` (0-based, the index returned by `effect_add`) + `property` = an effect
  parameter name (e.g. `rotY`, `strength`) → keyframe an effect parameter.
- `value` for a single number is a number; for vectors an array `[a,b]`.
- `easing` is stored on the key that STARTS the segment (first key's easing is ignored).
  - `cubicBezier 0.42 0 0.58 1` (ease in-out), `cubicBezier 0.22 1 0.36 1` (ease out),
    `cubicBezier 0.34 1.56 0.64 1` (overshoot/pop), `linear`, `bounce 0.3 0.8`,
    `elastic 0.25 1 0.5 1`, `step 0.25 0`, `cyclic …`, `random …`.
- Key `ms` is project time; it clamps into the layer's start..end.
- Pass `keys: []` to clear keyframes.
- **Changing the layer transform via `layer_update` replaces the plain value but keeps
  keyframes**; prefer `keyframes_set` when animating.

`animation_add {ids, slot: in|out|loop, animation, durationMs}`
- in/out: `fade slide-left slide-right slide-up slide-down zoom-in zoom-out pop bounce spin blur x-shake y-shake twitch hard-impact flash-pop elastic-bounce skew-bounce whip-zoom impact-flash gamma-punch blur-zoom focus blur-slide-left …` (call `animations_list` for the full list)
- loop: `pulse wobble float rotate camera-shake heartbeat flicker jitter sway`
- `durationMs` 100..2000 (loops 200..4000).

`transition_add {firstId, secondId, kind, durationMs}` between two clip layers that share a cut.
Kinds: `cross-dissolve dip-black dip-white slide-left/right/up/down push-left/right/up/down
wipe-right/left/up/down clock-wipe zoom-in zoom-out spin blur glow swirl whip-pan glitch
flash shake pixelate noise-dissolve whip-pan-shake zoom-punch spin-whip glitch-snap flash-cut slide-bounce`.

### Effects
- `effects_list {query?, category?, limit?}` → ids like `absent.glow`, `absent.exposure`,
  `absent.rgbsplit`, `absent.vignette`, `absent.blur`, `absent.glitch`, `absent.autoshake`,
  `absent.radialblur`, `absent.beatflash`, `absent.beatzoom`, `absent.beatglitch`,
  `absent.beatshake`, `absent.beatrgbsplit`, `absent.film grain` (`absent.filmgrain`),
  `absent.saturationvibrance`, `absent.brightnesscontrast`, `absent.sharpen`, `absent.deepglow`,
  `absent.softglow`, `absent.lightglow`, `absent.huesaturation`, `absent.exposure`,
  3D: `absent.cube box cylinder ellipsoid torus pyramid octahedron hexprism starprism
  starpolyhedron heart cross ring hollowbox spherize flip tunnel rasterextrude scatter3d
  fracture3d pagecurl`.
- `effect_add {layerId, effectId, params?, preset?}` → `{layerId, effectId, index}`.
  `effectId` accepts with or without `absent.` prefix, or the effect's display name.
  `params` keys are the param ids from `effects_list` (numbers, colours `#RRGGBB`,
  choice index or option text, booleans).
- `effect_update {layerId, index|effectId, params}` — change params later.
- `effect_remove {layerId, index}`.

Useful effect params (defaults):
- `absent.exposure`: stops 0.7, offset 0, gamma 1
- `absent.glow`: radius 100, alpha 0.75, color #ffffaa
- `absent.rgbsplit`: strength 0.15, angle 0
- `absent.vignette`: extent 0.95, feather 0.5, strength 0.8
- `absent.blur`: strength 10
- `absent.glitch`: intensity 0.5, blockHeight 20
- `absent.autoshake`: magnitude 50, frequency 2
- `absent.radialblur`: zoom 0.15 (zoom blur)
- `absent.beatflash`: strength 0.8, color #ffffff, decay 0.4 (reads the beat bookmarks!)
- `absent.beatzoom`: strength 0.15, decay 0.4
- `absent.filmgrain`: amount 0.5, grainSize 4
- `absent.saturationvibrance`: saturation 0, vibrance 1
- 3D shapes: `rotX rotY rotZ radius thickness perspective shading light` (torus),
  `points radius inner depth shading rotX rotY` (starprism), `rotX rotY rotZ width height depth` (box/cube).

### Audio & beats
- `beats_analyze {layerId?, sensitivity?, band?, mode?}` → `{bpm, beatMs:[...], strength:[...]}`
  (uses the layer's sound or the project's first audio layer).
- `beats_mark {layerId?, sensitivity?, band?, mode?, replace?}` → adds beat bookmarks
  (these drive `absent.beat*` effects). Also `bookmarks_list` / `bookmarks_set {times:[ms]}`.

### Media
- `device_media_list {kind: video|image|audio, limit, query}` → `{uri, name, kind, durationMs, album}`.
  **Requires the app to have storage permission** — if empty, tell the user to grant
  Storage/Files permission in AbsentMotion Test (Android Settings › Apps › Permissions).
- `media_import {uri, kind?, startMs?, fromMs?, toMs?, durationMs?, label?}` → new layer id.
  Images default 2000 ms duration.
- `media_list` / `media_remove {uri}`.

### Camera
`camera_add {fov, parentIds, startMs, endMs}` → camera layer id. Parent scene layers to it
(`parentIds`) then keyframe the camera layer's `location`/`rotation`/`scale` via
`keyframes_set` for push-ins, orbits, pans.

### Playhead / preview / export
- `playhead_set {atMs}`
- `frame_preview {atMs, width?, height?}` → **image block** + `{atMs,width,height}`
- `project_export {kind, shortSide, fps, quality, codec, container, name}`

## Step 4: Recipes

### Kinetic typography (verified)
```
project_create {title, width:1080, height:1920, fps:30, bgColor:"#ff101018"}
project_update {durationMs:4000}
shape_add {shape:".rect", x:540, y:960, width:1080, height:1920, color:"#ff101018", startMs:0, endMs:4000, label:"BG"}
effect_add {layerId:BG, effectId:"absent.vignette", params:{strength:0.45, feather:0.6}}
# accent bars staggered with overshoot
for i in 0..4: shape_add {shape:".roundrect", x:300+i*120, y:1250, width:56, height:220, color:"#ff7c5cff", startMs:0, endMs:4000}
  keyframes_set {layerId:bar, property:"scale", keys:[{ms:150+i*110, value:[1,0.04], easing:"cubicBezier 0.34 1.56 0.64 1"},{ms:150+i*110+520, value:[1,1]}]}
# title + subtitle
text_add {text:"MOTION", x:540, y:690, size:84, color:"#ffffffff", font:"googlefonts?name=Bangers&weight=400", stroke:"#ff7c5cff", startMs:0, endMs:4000}
text_add {text:"GRAPHICS", x:540, y:880, size:46, color:"#ff7c5cff", font:"googlefonts?name=Bebas Neue&weight=400", startMs:0, endMs:4000}
keyframes_set title location: [{ms:150, value:[540,830], easing:"cubicBezier 0.22 1 0.36 1"},{ms:650, value:[540,690]}]
keyframes_set title opacity:  [{ms:150, value:0},{ms:400, value:1}]
keyframes_set sub   location: [{ms:450, value:[540,960], easing:"cubicBezier 0.22 1 0.36 1"},{ms:900, value:[540,880]}]
keyframes_set sub   opacity:  [{ms:450, value:0},{ms:700, value:1}]
frame_preview → LOOK → fix overlaps/sizes → project_save → project_export
```

### 3D object spin
```
shape_add {shape:".circle", x:540, y:860, width:620, height:620, color:"#ff7b61ff", startMs:0, endMs:5000}
effect_add {layerId, effectId:"absent.torus", params:{radius:0.62, thickness:0.28, perspective:0.6, shading:0.75}}
keyframes_set {layerId, effectIndex:0, property:"rotY", keys:[{ms:0,value:-20},{ms:5000,value:340}]}
keyframes_set {layerId, effectIndex:0, property:"rotX", keys:[{ms:0,value:-35},{ms:5000,value:-395}]}
```
The effect is applied to a layer; the layer's own fill colour is what gets shaded.

### Beat-synced AMV (when footage + song are available)
```
project_create/open → project_update {durationMs: song length}
media_import {uri: musicUri, kind:"audio"}           # audio layer
beats_mark {sensitivity:0.5}                          # bookmarks drive absent.beatflash etc.
media_import {uri: clipUri, kind:"video", startMs:0}  # or loop segments with layer_duplicate/layer_trim
beats_analyze → get beatMs list
for each cut time: layer_split / layer_trim, transition_add {firstId, secondId, kind, durationMs}
speed_curve on each clip: slow-mo into the cut then snap back, e.g.
  points [{u:0,speed:0.3},{u:0.6,speed:0.3},{u:0.62,speed:1.6},{u:1,speed:1.6}]
per-clip effects: absent.exposure (stops 0.15), absent.vignette (strength 0.45),
  absent.beatflash on the first clip (reads bookmarks), absent.rgbsplit on impact,
  absent.filmgrain (amount 0.35), absent.saturationvibrance (vibrance 1)
animations: animation_add in "zoom-in"/"whip-zoom"/"pop", out "fade"/"blur"
title: text_add with Bangers/Bebas + animation_add pop, fade out
frame_preview at several cut points → fix → project_save → project_export {kind:"video"}
```

## Step 5: Fonts (bundled, offline; `googlefonts?name=<Family>&weight=<w>`)

- Display/pop: **Bangers** (comic bold), **Alfa Slab One**, **Abril Fatface**, **Anton**, **Bebas Neue** (condensed caps), **Black Ops One**, **Bungee**, **Permanent Marker**, **Press Start 2P** (pixel), **Righteous**
- Serif/cinematic: **Cinzel** (700), **Playfair Display**, **DM Serif Display**, **Lora**, **Bitter**, **Roboto Slab**
- Script: **Lobster**, **Pacifico**, **Kaushan Script**, **Great Vibes**, **Satisfy**, **Dancing Script**, **Caveat**
- Sans/tech: **Orbitron** (400/700), **Montserrat**, **Poppins**, **Inter**, **Oswald**, **Raleway**, **Rubik**, **Manrope**, **Space Mono**, **JetBrains Mono**
- Check weights: most are 400-only; Cinzel 400/700, Orbitron 400/700, Montserrat/Poppins/Roboto etc. variable.

**Font sizing gotcha:** wider display fonts (Bangers, Alfa Slab One, Anton) at large sizes
wrap onto two lines and overlap the next element. If text wraps, lower `size` or raise
`wrapWidth`; ALWAYS confirm with `frame_preview`.

## Step 6: Pitfalls & rules (learned the hard way)

- **Always look at frames before claiming done.** The `frame_preview` image block is the
  only way to catch wrapping, overlap, tiny text, off-centre elements.
- `shape_add` `width/height` = full pixel size (internally halved). `text_add` `size` is
  text size in project units (18 default is small; titles 60–120 for 1080-wide).
- The title's `wrapWidth` defaults to `width - 80`; keep `size * 0.6 * characters` under it
  or wrap. Text is centred at `x,y`.
- `keyframes_set` `rotation` is in screen degrees (positive = clockwise); for 3D effects
  use `effectIndex` + `rotX/rotY/rotZ` (degrees, negative values fine).
- `keyframes_set` on a property that already has a plain value: fine, it converts to kf.
- `effect_add` returns `index`; use that index for `keyframes_set {effectIndex}` and
  `effect_update`/`effect_remove`.
- `effect_update` with `params` only changes listed params.
- Transitions need two layers that actually touch at a cut (use `layer_split` to create
  the two halves, or two clips placed back-to-back with the same cut time).
- Beat effects (`absent.beatflash/zoom/glitch/shake/rgbsplit`) read the **beat bookmarks**
  — call `beats_mark` first or they do nothing.
- `device_media_list` returns empty when the app lacks storage permission → ask the user
  to grant it (Settings › Apps › AbsentMotion Test › Permissions › Storage).
- `project_export` is slow (encodes on device). Check `ExportRun.running` is false — if a
  previous export is running it errors "another export is running"; wait and retry.
- `frame_preview` is fast; render it at multiple times (start, each reveal, mid, end).
- `durationMs` in `project_update` never shrinks below the longest layer end.
- Keep the app in the foreground; if `curl` gets connection refused, ask the user to
  reopen AbsentMotion Test.
- Never print the full Bearer token in chat output; it's a secret the user shared.
- Token/port: port defaults 8615 (changeable in the dialog). The token regenerates on
  reinstall — always use the latest config the user pasted.
- Export defaults: `project_export {kind:"video", shortSide:1080, fps:30, quality:0.65}`
  → `Movies/AbsentMotion/<name>.mp4`. Frames → `Pictures/AbsentMotion/`.
- Don't leave test shapes/notes in the project: delete with `layer_delete {ids}`.
- When finishing, `project_save` then `project_export`, and tell the user the exact
  `where` path + what layers/effects were built.

## Step 7: Style vocabulary (what makes edits look pro)

- **Beat grammar**: cut on the kick, add a flash on downbeats, zoom punch on the snare,
  RGB split + glitch on a transition, slow-mo into the next cut (`speed_curve`),
  impact shake (`absent.autoshake` or `beatshake`).
- **Grade stack**: `absent.exposure` (+0.15 stops) → `absent.saturationvibrance`
  (vibrance 1) → `absent.vignette` (0.45) → `absent.filmgrain` (0.35) → `absent.sharpen`.
- **Glow stack**: `absent.deepglow` or `absent.glow` on bright elements; `absent.lightglow`
  for warm highlights.
- **Transitions**: `flash`/`flash-cut`/`zoom-punch`/`whip-pan`/`glitch-snap` on beats;
  `cross-dissolve`/`dip-black` for calm sections.
- **Title**: Bangers/Bebas/Cinzel + stroke + glow + pop-in + fade-out; keep it on screen
  for 2–3 beats max.
- **3D**: torus/starprism/cube with keyframed `rotX/rotY/rotZ` + `perspective 0.5–0.6`,
  `shading 0.7–0.8`; `camera_add` + parent layers for push-in/orbit.
- **Layout**: keep 80px margins, centre the hero, stack title (larger) over subtitle
  (smaller), verify at 405×720 preview resolution.

## Guidelines

- Read the project state before editing; ids are strings of numbers (e.g. `"90077444"`).
- Build in small steps and `frame_preview` after each major layout change.
- Prefer `keyframes_set` with explicit easings; overshoot bezier `0.34 1.56 0.64 1` for pop.
- Everything is undoable in-app; but save (`project_save`) before exporting.
- One tool call = one JSON-RPC POST; use the Python helper above for multi-step scripts.
