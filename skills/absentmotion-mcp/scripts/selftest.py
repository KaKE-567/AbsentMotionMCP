import copy
import json
from pathlib import Path
import tempfile
import unittest
from test_motion_tools import WorkshopTests
from tests.test_v8_utils import DeckTests
from tests.test_direction import DirectionTests
from analyze_xml import analyze
from evaluate_edit import evaluate
from review_motion import review
from generate_keyframes import PRESETS, ROOT, frame_ms, generate, load


class StudyTests(unittest.TestCase):
    def test_lens_orientation(self):
        from fov_lens import lens
        p = lens(50,1080,1920)
        self.assertEqual(p["cameraFov"],p["verticalDeg"])
        self.assertAlmostEqual(p["horizontalDeg"],22.89519,4)
        self.assertAlmostEqual(p["fitZ"],-1920*50/36)
        self.assertEqual(lens(50,1920,1080)["horizontalDeg"],p["cameraFov"])
        with self.assertRaises(ValueError):
            lens(0,1080,1920)

    def test_type_roles(self):
        from type_scale import scale
        t = scale(14,1.25,"Add dusk mode",60)
        self.assertEqual(t["editorSize"]["headline"],27.344)
        self.assertEqual(t["suggestedSettledFrames"],50)
        self.assertGreater(scale(14,1.25,"Long phrase " * 8,60)["suggestedSettledFrames"],50)
        with self.assertRaises(ValueError):
            scale(14,1,"Title",60)

    def test_velocity_join(self):
        from velocity_match import match
        x,y = match(100,10,240,12,.7,.7)["firstHandle"]
        self.assertAlmostEqual(y/x*240/12,10)
        self.assertLess(match(100,10,-240,12,.7,.7)["entrySlope"],0)
        with self.assertRaises(ValueError):
            match(100,10,240,12,1,1)

    def test_spring_damping(self):
        from spring_keys import plan
        args = ("201","scale",28,14,[.92,.92],[1,1])
        p = plan(*args,.85,14)
        self.assertTrue(p["arguments"]["dryRun"])
        self.assertAlmostEqual(p["notes"]["analyticOvershootPercent"],.629,3)
        self.assertLessEqual(p["notes"]["overshootPercent"],.63)
        self.assertEqual(plan(*args,1,14)["notes"]["analyticOvershootPercent"],0)
        with self.assertRaises(ValueError):
            plan(*args,.7,80)

    def test_value_matte(self):
        try:
            from PIL import Image
        except ImportError:
            self.skipTest("Pillow required")
        from value_check import inspect
        with tempfile.TemporaryDirectory() as d:
            src,gray = Path(d)/"input.png",Path(d)/"gray.png"
            im = Image.new("RGBA",(2,1))
            im.putpixel((0,0),(0,0,0,255))
            im.save(src)
            self.assertEqual(inspect(src,gray=gray)["darkToLightPercent"],[50,0,0,50])
            self.assertEqual(inspect(src,matte="#000000")["nearBlackPercent"],100)
            with self.assertRaises(FileExistsError):
                inspect(src,gray=gray)

    def test_asset_transfer(self):
        import base64, hashlib
        from transfer_asset import CHUNK, transfer, place
        calls = []
        data = b"abc" * (CHUNK // 2)
        def send(tool, args):
            calls.append(tool)
            self.assertEqual(tool, "asset_upload")
            start = args["offset"]
            self.assertEqual(base64.b64decode(args["data"]), data[start:start+CHUNK])
            end = min(len(data), start+CHUNK)
            return dict(assetId=args["assetId"], nextOffset=end, ready=end==len(data))
        with tempfile.TemporaryDirectory() as d:
            p = Path(d)/"asset.wav"
            p.write_bytes(data)
            key = transfer(send, p)["assetId"]
            self.assertEqual(key,hashlib.sha256(data).hexdigest()+".wav")
            self.assertEqual(len(calls),2)
            self.assertTrue(transfer(lambda *a:dict(assetId=key,nextOffset=len(data),ready=True),p)["ready"])
            with self.assertRaises(ValueError):
                transfer(lambda *a:dict(assetId=key,nextOffset=0,ready=False),p)
            with self.assertRaises(ValueError):
                place(lambda *a:dict(id="other"),key,"expected")
            result = place(lambda name,a:dict(id="expected") if name=="project_info" else a,key,"expected",350)
            self.assertEqual(result,dict(assetId=key,startMs=350))

    def test_asset_host(self):
        from transfer_asset import antigravity
        for bad in ("https://host.trycloudflare.com","other.com","host.trycloudflare.com.example","host.trycloudflare.com/path"):
            with self.assertRaises(ValueError):
                antigravity(bad)

    def test_spacing(self):
        from spacing import sample
        self.assertEqual(sample(-120, 6, [0,0,1,1])['stepPx'], [-20]*6)
        move = sample(240, 12, [.32,0,.22,1])
        self.assertEqual(move['peakIntervalEnd'], 4)
        self.assertAlmostEqual(sum(move['stepPx']), 240, delta=.01)
        self.assertGreater(max(sample(1, 24, [.2,1.6,.5,1])['positionPx']), 1)

    def test_spacing_bad_input(self):
        from spacing import sample
        for args in [(20,0,[0]*4),(20,5,[1.1,0,1,1]),(20,5,[0,float('nan'),1,1])]:
            with self.assertRaises(ValueError):
                sample(*args)

    def test_strip_indices(self):
        from shot_strip import strip
        for seq in [[2],[3,3],[2,1],[-1,0],[0,.5],list(range(25))]:
            with self.assertRaises(ValueError):
                strip(None, None, seq)

    def test_strip_video(self):
        import shutil, subprocess, struct
        from shot_strip import strip
        if not shutil.which("ffmpeg"):
            self.skipTest("FFmpeg unavailable")
        with tempfile.TemporaryDirectory() as folder:
            src = Path(folder)/"test.mp4"
            dest = Path(folder)/"strip.png"
            subprocess.run(["ffmpeg","-v","error","-f","lavfi","-i","testsrc2=s=90x160:r=12:d=1",
                            "-c:v","mpeg4",str(src)],check=True)
            self.assertEqual(strip(src,dest,[0,4,11],2)["decodedFramesByRow"], [[0,4],[11]])
            self.assertEqual(struct.unpack(">II",dest.read_bytes()[16:24]),(643,643))
            with self.assertRaises(FileExistsError):
                strip(src,dest,[0,1])
            with self.assertRaises(ValueError):
                strip(src,Path(folder)/"bad.png",[0,12])

    def test_sound_cues(self):
        import wave
        from sound_cues import render, RATE, VOICES
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "mix.wav"
            plan = dict(fps=60, frames=12, cues=[[3, v, 440, .25] for v in VOICES])
            render(plan, path)
            with wave.open(str(path)) as w:
                self.assertEqual(w.getnframes(), RATE // 5)
                self.assertFalse(any(w.readframes(RATE // 20)))
                self.assertTrue(any(w.readframes(RATE)))
            with self.assertRaises(FileExistsError):
                render(plan, path)
            with self.assertRaises(ValueError):
                render(dict(plan, frames=3), path)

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

    def test_camera_paths(self):
        from camera_path import plan, PATHS, TIMING
        cam = dict(self.layer, kind="camera", startMs=0, z=-1200, endMs=1999)
        for fps in (24, 25, 30, 48, 50, 60, 120):
            project = dict(self.project, fps=fps)
            for name, path in PATHS.items():
                for timing in TIMING:
                    with self.subTest(fps=fps, path=name, timing=timing):
                        result = plan(project, cam, 2, fps, path, timing)
                        self.assertFalse(evaluate(project, [cam], result)["issues"])
                        keys = result["tracks"][0]["keys"]
                        self.assertEqual(keys[0]["value"], [540, 600, -1200])
                        self.assertEqual(keys[-1]["frame"], fps)
                        self.assertEqual(keys[-1]["value"], [540+1080*path[2][0], 600+1200*path[2][1], -1200])
                        self.assertTrue(all(k["value"][2] == -1200 for k in keys))
                        self.assertTrue(all(a["value"][0] <= b["value"][0] for a,b in zip(keys, keys[1:])))
                        if name == "arc":
                            self.assertLess(min(k["value"][1] for k in keys), 450)
                        if name == "truck":
                            self.assertEqual(len(keys), 2)
                            self.assertEqual(keys[-1]["easing"] == "linear", timing == "travel")

    def test_camera_hold_and_guards(self):
        from camera_path import plan, PATHS
        cam = dict(self.layer, kind="camera", startMs=0, z=-1200, fov=60, endMs=1999)
        for name in ("camera-drift", "lens-push"):
            keys = generate(name, self.project, cam, 10, 30)["tracks"][0]["keys"]
            self.assertEqual(keys[-1]["frame"], 39)
        for change in (dict(parent="33"), dict(locked=True), dict(keyframes=[dict(keys=[{}])]),
                       dict(hidden=True), dict(endMs=55), dict(kind="text")):
            with self.assertRaises(ValueError):
                plan(self.project, dict(cam, **change), 0, 50, PATHS["follow"])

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

    def test_graphics_audit(self):
        from audit_graphics import audit
        p = dict(self.project, width=1920, height=1080, durationMs=14999)
        layers = [dict(self.layer,id=str(i),effects=[dict(id="absent.softglow")],
                       keyframes=[dict(property="location",keys=[
                           dict(ms=0,value=[i,0,0]),dict(ms=600,value=[540,960,0])])])
                  for i in range(6)]
        report = audit(p,1080,1920,60,15000,layers,True)
        self.assertEqual(len(report["issues"]),2)
        self.assertEqual(len(report["review"]),3)
        self.assertIn("600 ms",report["review"][-1])
        layers.append(dict(kind="camera"))
        layers[0]["z"] = 100
        ok = audit(p,1920,1080,60,15000,layers,True)
        self.assertFalse(ok["issues"])
        self.assertEqual(len(ok["review"]),2)
        self.assertTrue(audit(p,1920,1080,60,14000)["issues"])

    def test_choreography(self):
        from choreograph import plan
        for fps in (24,25,30,48,50,60,120):
            p = dict(self.project,fps=fps,durationMs=4999)
            layers = [dict(self.layer,id=str(i),sampleMs=0,startMs=0,endMs=4999,
                           x=300+15*i,opacity=.7) for i in range(32)]
            for mode in ("gather","assemble"):
                result = plan(mode,p,layers,0,fps,160)
                self.assertFalse(evaluate(p,layers,result)["issues"])
                loc = [t["keys"] for t in result["tracks"] if t["property"]=="location"]
                self.assertEqual(len(loc),32)
                self.assertGreater(len(set(k[-1]["frame"] for k in loc)),1)
                self.assertEqual(max(k[-1]["frame"] for k in loc),fps)
                self.assertLess(loc[0][0]["value"][2]*loc[1][0]["value"][2],0)
                after = copy.deepcopy(layers)
                for layer, keys in zip(after,loc):
                    self.assertEqual(keys[-1]["value"],[layer["x"],layer["y"],0])
                    layer["keyframes"] = copy.deepcopy([t for t in result["tracks"]
                                                        if t["layerId"]==layer["id"]])
                    for t in layer["keyframes"]:
                        for k in t["keys"]:
                            k["ms"] = frame_ms(k["frame"],fps)
                self.assertFalse(evaluate(p,after,result,True)["issues"])

    def test_choreography_guards(self):
        from choreograph import plan
        a = dict(self.layer,sampleMs=1100)
        b = dict(a,id="202")
        for changes in (dict(parent="1"),dict(hidden=True),dict(locked=True),dict(mediaUri="x"),
                        dict(keyframes=[dict(keys=[{}])]),dict(id=a["id"]),dict(endMs=1100)):
            with self.assertRaises(ValueError):
                plan("assemble",self.project,[a,dict(b,**changes)],60,80)
        with self.assertRaises(ValueError):
            plan("gather",self.project,[a,b],60,70)
        with self.assertRaises(ValueError):
            plan("gather",self.project,[self.layer,b],60,80)

    def test_title_edges(self):
        from check_titles import inspect_rows
        for x, expected in [(0,["left edge contact"]),(4,["left small margin"]),
                            (15,[]),(80,["right edge contact"])]:
            row = bytes(x)+bytes([245])*20+bytes(80-x)
            self.assertEqual(inspect_rows([row]*8)["review"],expected)
            self.assertEqual(inspect_rows([bytes(255-p for p in row)]*8,light=False)["review"],expected)
        self.assertTrue(inspect_rows([bytes(100)]*10)["review"])

    def test_title_schedule(self):
        from check_titles import schedule
        p = dict(self.project,durationMs=14999)
        title = dict(kind="text",startMs=7040,endMs=8090,keyframes=[
            dict(property="opacity",keys=[dict(ms=7180,value=1),dict(ms=7920,value=1)])])
        cam = dict(kind="camera",startMs=0,endMs=14999,keyframes=[
            dict(property="location",keys=[dict(ms=7450)])])
        result = schedule(p,[title,title,cam])
        self.assertEqual(len(result),1)
        self.assertIn(7458,result[0]["timesMs"])
        self.assertIn(7925,result[0]["timesMs"])
        self.assertEqual(schedule(p,[dict(title,hidden=True)]),[])

    def test_campaign(self):
        from check_campaign import check
        p = load(ROOT/"examples/campaign.json")
        self.assertFalse(check(p)["issues"])
        self.assertIn("use a text-only fallback and report missing mark",check(p)["review"])
        self.assertEqual(sum("reuse prior" in v for v in check(p,p)["review"]),4)
        p["shots"][1].update(scope="",source="local",comparator="",startMs=500)
        self.assertEqual(len(check(p)["issues"]),4)

    def test_brand_motion(self):
        from brand_motion import build
        for fps in (24,25,30,48,50,60,120):
            p = dict(self.project,fps=fps,durationMs=5000)
            layers = [dict(self.layer,id=str(i+1),sampleMs=0,startMs=0,endMs=4999,
                           opacity=1,tilt=[0,0],y=300+i*130) for i in range(5)]
            for mode,targets in (("mark",[dict(layers[0],mediaUri="content://example")]),
                                 ("parallel",layers)):
                result = build(mode,p,targets,0,fps)
                self.assertFalse(evaluate(p,targets,result)["issues"])
                if mode=="mark":
                    self.assertEqual(result["tracks"][0]["keys"][-1]["value"],[0,0])
                after=copy.deepcopy(targets)
                for layer in after:
                    layer["keyframes"]=copy.deepcopy([t for t in result["tracks"] if t["layerId"]==layer["id"]])
                    for t in layer["keyframes"]:
                        for k in t["keys"]:
                            k["ms"]=frame_ms(k["frame"],fps)
                self.assertFalse(evaluate(p,after,result,True)["issues"])

    def test_brand_guards(self):
        from brand_motion import build
        l=dict(self.layer,sampleMs=1000,opacity=1,mediaUri="content://example")
        for changes in (dict(mediaUri=None),dict(inTime=0),dict(locked=True),dict(parent="45"),
                        dict(keyframes=[{}]),dict(tilt=[1,1]),dict(hidden=True)):
            with self.assertRaises(ValueError):
                build("mark",self.project,[dict(l,**changes)],60,90)
        with self.assertRaises(ValueError):
            build("parallel",self.project,[l,l],60,90)

    def test_delivery(self):
        from delivery import inspect, scan
        layers=[dict(kind="text",text="LOGO  SLOT"),dict(kind="shape",label="placeholder art")]
        self.assertEqual(len(inspect(layers)["issues"]),1)
        self.assertEqual(len(inspect(layers)["review"]),1)
        layers[0]["hidden"]=True
        self.assertFalse(inspect(layers)["issues"])
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/"scene.xml"
            path.write_text('<scene><text startTime="0"><content>Replace with secret</content></text></scene>')
            report=scan(str(path))
            self.assertTrue(report["issues"])
            self.assertNotIn("secret",json.dumps(report))

    def test_progress(self):
        from brand_motion import build
        for fps in (24,30,60,120):
            p=dict(self.project,fps=fps,durationMs=5000)
            bars=[dict(self.layer,id=str(i+1),startMs=0,endMs=4999,opacity=1,sampleMs=0,
                       shape=".roundrect",size=dict(width=350),pivot=[0,0,0]) for i in range(5)]
            plan=build("progress",p,bars,0,fps)
            self.assertFalse(evaluate(p,bars,plan)["issues"])
            for loc,scale in zip(plan["tracks"][::3],plan["tracks"][1::3]):
                for a,b in zip(loc["keys"],scale["keys"]):
                    self.assertEqual(a["frame"],b["frame"])
                    self.assertAlmostEqual(a["value"][0]-175*b["value"][0],bars[0]["x"]-175)
            bars[0]["pivot"]=[12,0,0]
            with self.assertRaises(ValueError):
                build("progress",p,bars,0,fps)

    def test_through(self):
        from motion_curves import through
        from review_graphs import progress
        keys=through([0,12,36,48,60],[0,10,16,16,-4])
        self.assertEqual(keys[3]["easing"],"linear")
        left,right=keys[1]["easing"],keys[2]["easing"]
        a=(1-progress(left,.9999))*10/.0012
        b=progress(right,.0001)*6/.0024
        self.assertGreater(a,0)
        self.assertAlmostEqual(a,b,delta=.001)
        for k in keys:
            samples=[progress(k["easing"],u/100) for u in range(101)]
            self.assertEqual(samples,sorted(samples))
        with self.assertRaises(ValueError):
            through([0,0],[1,2])

    def test_graph_review(self):
        from review_graphs import anchor, measure, progress
        from motion_curves import curve
        flags=[]
        a=[(0,[0],None),(96,[420],"cubicBezier 0.16 1 0.3 1")]
        b=[(0,[0],None),(96,[1],"cubicBezier 0.32 0.1 0.55 1")]
        anchor(a,b,420,1,flags)
        self.assertGreater(flags[0]["localUnits"],240)
        b[1]=(96,[1],a[1][2])
        anchor(a,b,420,1,flags)
        self.assertEqual(len(flags),1)
        measure([(0,[0],None),(12,[1],"cubicBezier 0.55 0 1 0.35")],"scale",1,flags)
        self.assertEqual(flags[-1]["review"],"large closing step")
        for n in (6,12,24,60):
            self.assertAlmostEqual(progress(curve("enter",n),.25),1-progress(curve("exit",n),.75))
        self.assertAlmostEqual(progress("cubicBezier 0.1 0.1 0.7 0.7",.3),.3)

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
