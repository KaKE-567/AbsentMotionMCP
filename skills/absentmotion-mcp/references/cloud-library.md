# Direct assets and reusable motion

Inspect tools/list each session. The APK must expose these tools. Updating the skill alone cannot add them. On a phone use the built-in tunnel, Full Control and a host-specific Bearer network secret. No Termux process is needed. Single-project cloud mode deliberately excludes the asset library. Use it for motion plans if assets are already available.

## Bring the file to the editor

Use only authorized files for the requested project. Check licenses before obtaining fonts or sound. Keep all local paths and payloads private. Read project_info and verify the actual ID. Never ask for keys in chat. From the installed skill directory in Antigravity run these examples with the real host, file paths and project ID.

```sh
python3 scripts/transfer_asset.py "$HOST" "$work/logo.png" --project "$PROJECT" --start 0 --duration 4000
python3 scripts/transfer_asset.py "$HOST" "$work/track.wav" --project "$PROJECT" --start 0
python3 scripts/transfer_asset.py "$HOST" "$work/display.ttf" --project "$PROJECT"
```

The proxy must inject the Bearer header for this exact host. For an existing authenticated Python adapter use the same helpers with its call_json(name, args) returning decoded tool JSON. No host is needed in that case.

```python
from transfer_asset import transfer, place
staged = transfer(am.call_json, logo_path)
result = place(am.call_json, staged["assetId"], expected_project_id, start=0, duration=4000, label="Brand mark")
```

- asset_upload stages binary data as base64 in ordered chunks of up to 512 KiB. The assetId is lowercase SHA-256 of all bytes plus a lowercase extension. Supply size and offset in raw bytes. Interrupted staging is resumable by repeating the transfer with the same file. Validate ready and nextOffset. There is no URL downloader or caller-selected phone path. Omit --project for staging only.
- asset_library lists completed staged files and installed custom font references. The staging cache may be evicted. Limits are 64 MiB per file, 256 MiB total, 256 entries including partials. Unfinished uploads older than a day are cleaned on subsequent uploads. Use asset_discard only for the intended staged ID when cleanup is appropriate.
- asset_import accepts assetId. Images support PNG, JPG/JPEG and WebP. Audio supports WAV, MP3, AAC, M4A, OGG and FLAC subject to the device decoder. Images accept durationMs. Use fromMs/toMs for audio trimming. Both accept startMs and label. Use the returned layerId and check layer_info. Imported media uses the editor's project copy flow. Save and verify before clearing temporary assets.
- For TTF or OTF, use the returned font string with text_add or text_update. Check asset_library before importing a duplicate. Font installation is app-wide. Compare the actual glyphs with the default face. A file passing the header check may still fail the editor decoder.
- Only staging is retryable without duplicating layers. If import times out, inspect layers_list, media_list and asset_library before adding anything else. Avoid switching projects during transfer. Check alpha and framing, listen to the result and confirm project_save. Report what could not be verified.

## Plan an animation

Call motion_presets to see the installed catalogue. Use motion_plan on paused, visible, unlocked, unparented layers with free target tracks. All targets must cover the full interval. Supply IDs as strings from fresh layer_info. Work at the scene root with isolated shot layers. The planner reads the current pose and returns a validated dry-run batch. It makes no edits.

```json
{"preset":"type-cascade","ids":["101","102","103"],"startFrame":30,"endFrame":66,"intensity":0.7,"staggerFrames":4,"mirror":false}
```

Inspect tracks and linked effects, call keyframes_batch with the returned dryRun true, then refresh the project and layer state. Apply once with dryRun false only when authorized and unchanged. A single batch is one undo step. Preserve the dry plan and compare readback. First and last values hold beyond their keys. Trim or isolate shots first. Preview entry, maximum travel, critical contact, landing and the following frame. Test a simpler cut too.

| Family | How to stage it |
| --- | --- |
| camera-bank, camera-crane, camera-drift, camera-dolly | One dedicated perspective camera. Bank adds roll on a curved XY move. Crane rises, drift returns to base, dolly changes relative distance to Z zero. The dolly expects a front-facing negative-Z camera. Inspect near-plane crossings. Camera spans are at most 900 intervals. |
| cut-slide, cut-lift | Two fitted, aligned, overlapping full-frame layers in outgoing then incoming order. Travel is exactly one canvas dimension. Use mirror to reverse. Check the seam with a neutral camera. |
| cut-crossfade, cut-iris | Opaque incoming material under the outgoing layer. The upper layer fades or scales down and fades. Iris is a graphic shrink, not a circular matte. |
| type-rise, type-cascade, type-punch | One to 24 text layers in reading order, each at the intended resting pose. Stagger leaves at least six intervals per entrance. For a single shaped text run, consult native-effects.md. |
| fx-contact, fx-focus | One active layer with exactly one visible absent.exposure and absent.motionblur, both on neutral unanimated controls. Inspect live definitions first. Contact peaks at the midpoint. Focus clears both effects by the end. Check actual blur on moving artwork and preserve existing grades. |

Intensity ranges from 0.1 to 2 for displacement, roll, scale or effect strength. Full-canvas pushes and pure opacity fades keep their endpoints. Mirror changes direction only where meaningful. These presets do not create a world, fit artwork, place the camera or decide what matters. Use the editable tracks as starting points. Never treat a catalogue as a shot list.
