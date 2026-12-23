"""Regression tests for the motion workshop. No live editor required."""
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
import wave

import audio_onsets as audio
import engine_ease as ease
import motion_math as motion
import ramp_solver as ramp
import viewer_checks as viewer
from evaluate_edit import evaluate
from generate_keyframes import ROOT, frame_ms, load


class WorkshopTests(unittest.TestCase):
    def test_native_samples(self):
        # Sampled with shared/cpp/easing.cpp from fe191ac at u=.37.
        for name, v in [('bounce 0.3 0.6', .6641975641), ('elastic 0.25 1 0.5 1', 1.006994605),
                        ('elasticStep 0.25 0.6', .249283433), ('reverse step 0.25 0.6', .4740000069)]:
            self.assertAlmostEqual(ease.progress(name,.37), v, places=5)
            self.assertAlmostEqual(ease.progress('reverse local '+name,.63), 1-v, places=5)

    def test_curve_guards(self):
        for name in ('bogus','elastic 1 2','cubicBezier 2 0 1 1','bounce nan 1','random 1 2 3'):
            with self.assertRaises(ValueError):
                ease.study(name, 12)
        self.assertIsNone(ease.study('step 0.3 0', 30)['settledFrame'])
        self.assertEqual(ease.study('linear',10)['firstArrivalFrame'],10)

    def test_spring(self):
        result = motion.spring('201','rotation',60,30,[0],[10])
        keys = result['arguments']['tracks'][0]['keys']
        self.assertEqual((keys[0]['value'],keys[-1]['value']), (0,10))
        self.assertAlmostEqual(result['notes']['overshootPercent'],12,delta=.05)
        with self.assertRaises(ValueError):
            motion.spring('201','rotation',0,30,[0],[90],period=200)

    def test_zoom_and_focus(self):
        a,b = motion.zoom('201',60,12,1,4,'linear',[5,8,0],[6,10])['arguments']['tracks']
        self.assertEqual(a['keys'][6]['value'],[2,2])
        self.assertEqual(b['keys'][6]['value'],[4,6,0])
        for k,l in zip(a['keys'],b['keys']):
            self.assertAlmostEqual(l['value'][0]+k['value'][0],6)

    def test_dolly(self):
        keys = motion.dolly('5',0,12,[0,0,-800],0,4,'linear')['arguments']['tracks'][0]['keys']
        self.assertEqual([k['value'][2] for k in keys[::6]],[-800,-400,-200])
        with self.assertRaises(ValueError):
            motion.dolly('5',0,12,[0,0,1],0,4)

    def test_handheld(self):
        for fps in (24,30,60,120):
            a = motion.handheld('1',0,fps,fps,[2,5,10],hertz=1)
            self.assertEqual(a,motion.handheld('1',0,fps,fps,[2,5,10],hertz=1))
            keys = a['arguments']['tracks'][0]['keys']
            self.assertEqual(keys[0]['value'],keys[-1]['value'])
            self.assertNotEqual(keys[1]['value'],keys[0]['value'])
        with self.assertRaises(ValueError):
            motion.handheld('1',0,60,30,[0,0,0],hertz=5)

    def test_colour_and_readback(self):
        p,l = load(ROOT/'examples/project.json'), load(ROOT/'examples/layer.json')
        plan = motion.colour('201',60,12,'#000000','#ffffff','linear')['arguments']
        track = plan['tracks'][0]
        self.assertEqual(track['keys'][2]['value'],'#636363')
        self.assertFalse(evaluate(p,[l],plan)['issues'])
        l['keyframes'] = [dict(property='fillColor',keys=[
            dict(ms=frame_ms(k['frame'],60),value='#FF'+k['value'][1:].upper()) for k in track['keys']])]
        self.assertFalse(evaluate(p,[l],plan,verify=True)['issues'])
        l['keyframes'][0]['keys'][1]['value'] = '#000000'
        self.assertTrue(evaluate(p,[l],plan,verify=True)['issues'])

    def test_cli_plan(self):
        raw = subprocess.run([sys.executable,str(ROOT/'scripts/motion_math.py'),'zoom','201','60','12','1','2'],
                             check=True,capture_output=True)
        plan = json.loads(raw.stdout)
        self.assertTrue(plan['dryRun'])
        self.assertFalse(evaluate(load(ROOT/'examples/project.json'),[load(ROOT/'examples/layer.json')],plan)['issues'])

    def test_text_windows(self):
        a = motion.stagger(5,2,6)
        b = motion.stagger(5,2,6,'texttransform')
        self.assertEqual(a['trackFrames'],14)
        self.assertEqual(b['trackFrames'],20)
        self.assertEqual(b['params']['version'],1)
        self.assertEqual(b['unitWindows'][-1],[8,14])
        with self.assertRaises(ValueError):
            motion.stagger(2,1,52)

    def test_ramp_contact(self):
        spec = load(ROOT/'examples/ramp-contact.json')
        self.assertEqual(ramp.plan(spec)['landings'][0]['frame'],204)
        spec['solve']['targetFrame'] = 50
        with self.assertRaises(ValueError):
            ramp.plan(spec)

    def test_ramp_bounds(self):
        pts = [dict(u=0,speed=1),dict(u=1,speed=1)]
        self.assertEqual(ramp.solve(pts,0,500,500,0,1000),pts)
        target = ramp.locate([dict(u=0,speed=10),pts[1]],500,0,1000,keep=False)[0]
        self.assertEqual(ramp.solve(pts,0,500,target,0,1000,keep=False)[0]['speed'],10)
        self.assertEqual(ramp.locate(pts,1200,200,1000,2,True),(500,1000))
        with self.assertRaises(ValueError):
            ramp.locate(pts,1001,0,1000)

    def test_layout(self):
        self.assertTrue(viewer.reading('Hello',50,60)['ok'])
        self.assertFalse(viewer.reading('Hello',49,60)['ok'])
        self.assertTrue(viewer.safe_box([100,200,800,500],1000,1000)['ok'])
        self.assertEqual(viewer.safe_box([100,200,800,700],1000,1000)['intrusionPx'],{'bottom':50})

    def test_luminance(self):
        bw = [bytes([n]*3) for n in (0,255)]
        self.assertEqual(viewer.flashes(bw*5,10,1,1)['maxFlashesInOneSecond'],4)
        self.assertEqual(viewer.flashes(bw*5,4,1,1)['maxFlashesInOneSecond'],2)
        self.assertEqual(viewer.flashes([bw[0]]*10,10,1,1)['transitionFrames'],[])
        for frames in ([],[b'0']):
            with self.assertRaises(ValueError):
                viewer.flashes(frames,10,1,1)

    def test_audio(self):
        self.assertFalse(audio.compare([], [10],60)[0]['ok'])
        found = audio.onsets([0]*4800 + [16000]*480)
        self.assertEqual(audio.compare(found,[5],60)[0]['offsetFrames'],1)
        self.assertFalse(audio.compare(found,[0],60)[0]['ok'])

    @unittest.skipUnless(shutil.which('ffmpeg'), 'FFmpeg unavailable')
    def test_local_media(self):
        with tempfile.TemporaryDirectory() as d:
            wav = Path(d)/'tone.wav'
            with wave.open(str(wav),'wb') as f:
                f.setparams((1,2,48000,0,'NONE','NONE'))
                f.writeframes(bytes(9600)+b'\\x00\\x20\\x00\\xe0'*12000)
            self.assertEqual(audio.onsets(audio.decode(wav))[0]['seconds'],.1)
            self.assertIsNotNone(audio.loudness(wav)['truePeakDbtp'])
            video = Path(d)/'test.mp4'
            subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','color=black:s=64x114:r=12:d=1',
                            '-c:v','mpeg4',str(video)],check=True)
            self.assertEqual(viewer.flashes(viewer.video_frames(video,fps=12),12,64,114)['transitionFrames'],[])
