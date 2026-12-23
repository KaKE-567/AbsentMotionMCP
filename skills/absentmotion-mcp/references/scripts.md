# Run the local helpers

Use Python 3.9+ from the installed package directory. These programs use the standard library. They do not connect to the app, execute edits or send files anywhere. Use a private temporary directory for snapshots, which may contain media URIs. Do not commit them. The example IDs below are synthetic.

See [motion tools](motion-tools.md) for sampled transforms, colour, timing and export analysis. See [native effects](native-effects.md) before splitting text. The snapshot guards below apply to preset generation. Run evaluate_edit separately for motion_math plans.

## Try without a phone

```bash
cd "$HOME/.agents/skills/absentmotion-mcp"
work=$(mktemp -d)
python3 scripts/generate_keyframes.py push-return examples/project.json examples/layer.json --start 60 > "$work/plan.json"
python3 scripts/evaluate_edit.py examples/project.json "$work/plan.json" examples/layer.json --beats examples/beats.json --contact 79
```

Expect two targets, zero issues and zero frames late. The visual check stays pending. To inspect new XMLs run `python3 scripts/analyze_xml.py --tracks "path/to/project.xml"`. See [XML analysis](xml.md).

## Use actual snapshots

1. Decode the text block of `project_info` and `layer_info` to separate JSON objects. Use the detail result for one visible, unlocked layer. Do not save the RPC envelope. Verify the intended group, project ID, layer ID and existing effects. Capture the matching before frames.
2. Replace the example filenames above. Choose a zero-based project start frame. `--frames` counts visible frames including the first. `--amount` scales deviations from the base pose or neutral effect, from above 0 to 2. `--mirror` reverses horizontal displacement and rotation. Offsets are fractions of project width and height. A short duration that merges two keys is rejected.
3. Review the generated values and evaluate them against fresh snapshots. Only the original plan with dryRun true is accepted. Resolve existing key conflicts manually. The generator refuses occupied properties. Camera moves hold the landing through the end of the camera layer. For other layers it guards non-neutral endpoints with a neighbouring base key when space permits. This can cause a one-frame reset. For a held type entrance, align the appropriate edge to the layer boundary or author a custom return.
4. Submit the generated JSON to `keyframes_batch` for live validation. Inspect the report. To apply an authorized edit, submit a copy with dryRun false. Keep the original plan unchanged. If another layer or project changed, replan.
5. Save fresh `layer_info` to a separate file. Run `python3 scripts/evaluate_edit.py project.json plan.json after.json --verify`. It checks generated tracks at exact millisecond times with small numeric tolerance and compares curve strings. Very long layers can round times during serialization. Inspect discrepancies rather than retrying blindly. Use the returned previewRequests with `frame_preview`. Additional layer files are supported for combined plans. No score is assigned for unseen footage.
6. Optional `--beats beats.json --contact 79` compares a manually identified contact frame to the nearest beatFrames entry. Positive means late. Check the chosen musical accent separately. A nonzero exit indicates a problem or invalid input.

## Presets

| File | Names | Use |
| --- | --- | --- |
| [Shakes](../presets/shakes.json) | recoil, vertical-hit | Start on the accent. Leave room around the canvas edges. |
| [Impacts](../presets/impacts.json) | contact, push-return, type-pop | Anticipation, a two-way zoom, or a text entrance. |
| [Camera](../presets/camera.json) | camera-drift, lens-push | Requires a camera. Drift keeps Z, lens-push reduces the field of view. |
| [Effect stacks](../presets/effect-stacks.json) | clean-centre, exposure-tail | Use fresh neutral effects. Check available controls first. |

For clean-centre use exactly one motionblur with tune 0 and one exposure with stops 0. Exposure-tail needs just the latter. Resolve the actual IDs with effects_list. Confirm additions with layer_info. These are separate edits even before a batch dry run. Do not add effects for an analysis-only request. The script accepts IDs ending with those exact dot-separated names. Preset points use fractional window position, value and optional incoming curve name. The Python helper translates them into MCP arguments.
