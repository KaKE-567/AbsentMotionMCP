import copy
import json
from pathlib import Path
import tempfile
import unittest
from analyze_xml import analyze
from evaluate_edit import evaluate
from review_motion import review
from generate_keyframes import PRESETS, ROOT, frame_ms, generate, load


class StudyTests(unittest.TestCase):
    def setUp(self):
        self.project = load(ROOT / "examples/project.json")
        self.layer = load(ROOT / "examples/layer.json")

    def test_all_presets(self):
        self.assertEqual(len(PRESETS), 9)
        for fps in (24, 25, 30, 48, 50, 60, 120):
            project = dict(self.project, fps=fps, durationMs=4999)
            for name, spec in PRESETS.items():
                with self.subTest(name=name, fps=fps):
                    l = dict(self.layer, startMs=0, endMs=4999)
                    if spec.get("camera"):
                        l.update(kind="camera", fov=60, z=-1200)
                    plan = generate(name, project, l, fps)
                    json.dumps(plan, allow_nan=False)
                    self.assertFalse(evaluate(project, [l], plan)["issues"])
                    after = copy.deepcopy(l)
                    after["keyframes"] = copy.deepcopy(plan["tracks"])
                    for track in after["keyframes"]:
                        for k in track["keys"]:
                            k["ms"] = frame_ms(k.pop("frame"), fps)
                    self.assertFalse(evaluate(project, [after], plan, True)["issues"])
                    after["keyframes"][0]["keys"].pop()
                    self.assertTrue(evaluate(project, [after], plan, True)["issues"])

    def test_known_timing(self):
        plan = generate("push-return", self.project, self.layer, 60)
        self.assertEqual([k["frame"] for k in plan["tracks"][0]["keys"]], [60,79,95])
        self.assertEqual(next(t for t in plan["tracks"] if t["property"]=="location")["keys"][1]["value"], [540,666,0])
        result = evaluate(self.project, [self.layer], plan, beats={"beatFrames":[60,79]}, contact=80)
        self.assertEqual(result["lateByFrames"], 1)
        self.assertIn(1325, result["previewRequests"][0]["timesMs"])

    def test_guards(self):
        for changes in (dict(hidden=True), dict(locked=True), dict(parent="22"),
                        dict(keyframes=[dict(property="scale",keys=[{}])])):
            with self.assertRaises(ValueError):
                generate("push-return", self.project, dict(self.layer,**changes), 60)
        with self.assertRaises(ValueError):
            generate("recoil", self.project, self.layer, 60, 2)
        with self.assertRaises(ValueError):
            generate("recoil", self.project, self.layer, 59)
        with self.assertRaises(ValueError):
            generate("exposure-tail", self.project, dict(self.layer, effects=[]), 60)
        l = dict(self.layer,startMs=0,endMs=1999)
        keys = next(t["keys"] for t in generate("push-return",self.project,l,60)["tracks"] if t["property"]=="scale")
        self.assertEqual([keys[0]["frame"],keys[-1]["frame"]],[59,96])
        self.assertEqual(keys[-1]["value"], [1,1])

    def test_motion(self):
        still = [bytes(100)] * 6
        moving = [bytes([i * 20]) * 100 for i in range(1, 7)]
        self.assertEqual(review(still + moving)["lowChangeSeconds"], [[0, 1]])
        self.assertEqual(review(moving + still)["lowChangeSeconds"], [[1.2, 2.2]])
        self.assertEqual(review(moving)["lowChangeSeconds"], [])
        with self.assertRaises(ValueError):
            review([])

    def test_xml(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "tiny.xml"
            path.write_text('<scene width="20" height="30" fps="60"><shape label="secret" startTime="0" endTime="80"><transform><scale><kf t="1" v="2,2"/><kf t="0" v="1,1"/></scale></transform></shape></scene>')
            report = analyze(path, True)
            self.assertEqual(report["unsorted"], 1)
            self.assertNotIn("secret", json.dumps(report))
            self.assertEqual(report["localLayers"][0]["tracks"][0]["keys"][0]["t"], 0)
            path.write_text('<!DOCTYPE scene><scene/>')
            with self.assertRaises(ValueError):
                analyze(path)


if __name__ == "__main__":
    unittest.main()
