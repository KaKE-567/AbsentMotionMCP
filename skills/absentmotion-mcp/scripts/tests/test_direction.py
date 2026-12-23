import math
from pathlib import Path
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT))
from generate_keyframes import load
from pursuit import plan, facing, smooth, focus_error
from contact_type import plan as words
from motion_trace import trace, report
from evaluate_edit import evaluate


class DirectionTests(unittest.TestCase):
    def setUp(self):
        folder=ROOT.parent/"examples"
        self.p=load(folder/"project.json")
        self.cam=load(folder/"pursuit-camera.json")
        self.s=load(folder/"pursuit.json")
        self.layers=[dict(self.cam,id=i+101,kind="text",opacity=.85,z=0) for i in range(2)]

    def test_pose(self):
        self.assertEqual(facing(0,0),[0,0,1])
        self.assertAlmostEqual(facing(0,30)[0],-.5)
        self.assertAlmostEqual(facing(30,0)[1],.5)
        self.assertEqual([smooth(x) for x in (0,.5,1)],[0,.5,1])

    def test_arc(self):
        r=plan(self.p,self.cam,self.s)
        self.assertLess(r["notes"]["retainedFrames"],73)
        self.assertLessEqual(r["notes"]["maxPredictedDriftPx"],.35)
        a=r["arguments"]
        self.assertTrue(a["dryRun"])
        self.assertEqual(evaluate(self.p,[self.cam],a)["issues"],[])
        self.assertEqual(len(report(a,60)),3)
        location,tilt,fov=[t["keys"][-1]["value"] for t in a["tracks"]]
        self.assertEqual(tilt,[8,24])
        self.assertGreater(fov,48)
        self.assertAlmostEqual(math.dist(location,self.s["target"]),1190)
        expected=600/math.tan(math.radians(24))/1400
        self.assertAlmostEqual(focus_error(location+tilt+[fov],self.s["target"],1200)[1],expected)

    def test_follow(self):
        for fps in (24,25,30,48,50,60,120):
            target=[[540+i,600+math.sin(i/5)*30,0] for i in range(fps+1)]
            spec=dict(self.s,start=0,end=fps,samples=target)
            r=plan(dict(self.p,fps=fps),self.cam,spec)
            self.assertLessEqual(r["notes"]["maxPredictedDriftPx"],spec["tolerance"]+1e-8)
            for t in r["arguments"]["tracks"]:
                times=[k["frame"] for k in t["keys"]]
                self.assertEqual(times,sorted(set(times)))
                self.assertEqual((times[0],times[-1]),(0,fps))

    def test_dolly_and_truck(self):
        spec=dict(self.s,yaw=0,pitch=0)
        r=plan(self.p,self.cam,spec)
        self.assertEqual([t["property"] for t in r["arguments"]["tracks"]],["location","fov"])
        r=plan(self.p,self.cam,dict(spec,distanceRatio=1,samples=[[540+i,600,0] for i in range(73)]))
        self.assertEqual(len(r["arguments"]["tracks"]),1)

    def test_bad_cameras(self):
        for change in [dict(locked=True),dict(parent=1),dict(rotation=1),dict(tilt=[0,2]),dict(keyframes=[1]),dict(kind="shape"),dict(endMs=500)]:
            with self.assertRaises(ValueError):
                plan(self.p,dict(self.cam,**change),self.s)

    def test_bad_move(self):
        for change in [dict(samples=[]),dict(depthConfirmed=False),dict(yaw=90),dict(target=[540,600,-1500]),dict(end=12),dict(tolerance=0),dict(target=[0,0,0])]:
            with self.assertRaises(ValueError):
                plan(self.p,self.cam,dict(self.s,**change))

    def test_phrase_contacts(self):
        out=words(self.p,self.layers,[30,60],accent=60)
        a,b,c,d=out["tracks"]
        self.assertTrue(out["dryRun"])
        self.assertEqual(a["keys"][-1]["frame"],30)
        self.assertEqual(c["keys"][-1]["frame"],60)
        self.assertGreater(c["keys"][0]["value"][1],a["keys"][0]["value"][1])
        self.assertEqual(d["keys"][-1]["value"],.85)
        self.assertLess(b["keys"][-1]["frame"],30)

    def test_bad_contacts(self):
        for beats in ([2,20],[40,30],[30,30],[30],[30,200]):
            with self.assertRaises(ValueError):
                words(self.p,self.layers,beats)
        with self.assertRaises(ValueError):
            words(self.p,self.layers,[30,60],accent=42)
        with self.assertRaises(ValueError):
            words(self.p,self.layers*2,[30,60,80,90])

    def test_turn(self):
        keys=[dict(frame=i,value=[x,0,0]) for i,x in enumerate([0,1,2,1,0])]
        r=trace(dict(layerId="2",property="location",keys=keys),60)
        self.assertEqual(r["review"],[dict(frame=2,reason="direction reversal")])
        self.assertEqual(r["poseGap"],0)
        self.assertEqual(r["velocityGap"],2)

    def test_easing(self):
        t=dict(layerId="2",property="rotation",keys=[dict(frame=0,value=0),dict(frame=10,value=10)])
        r=trace(t,50)
        self.assertEqual(r["peakJerkStep"],0)
        t["keys"][1]["easing"]="cubicBezier 0.4 0 0.6 1"
        self.assertGreater(trace(t,50)["peakStep"],1)
        t["keys"][1]["frame"]=0
        with self.assertRaises(ValueError):
            trace(t,50)

    def test_trailing(self):
        from trailing import follow
        layer=load(ROOT.parent/"examples/layer.json")
        spec=load(ROOT.parent/"examples/trailing.json")
        keys=follow(self.p,layer,**spec)["tracks"][0]["keys"]
        self.assertEqual(keys[1]["value"],0)
        self.assertGreater(keys[2]["value"],0)
        self.assertEqual(keys[-1]["value"],16)
        self.assertGreater(keys[-1]["frame"],74)
        with self.assertRaises(ValueError):
            follow(self.p,dict(layer,parent="34"),**spec)
        with self.assertRaises(ValueError):
            follow(self.p,dict(layer,endMs=1220),**spec)

    def test_trailing_return(self):
        from trailing import follow
        keys=follow(self.p,dict(self.layers[0],rotation=8),0,[0,10,20,10,0])["tracks"][0]["keys"]
        self.assertEqual(keys[-1]["value"],8)
        self.assertGreater(max(k["value"] for k in keys),8)
