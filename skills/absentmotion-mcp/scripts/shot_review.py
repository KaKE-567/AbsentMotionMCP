"""Look up cached effects or locate low-change passages in a local render."""
import argparse
import json
import subprocess
from pathlib import Path

INDEX = Path(__file__).resolve().parents[1] / 'references/effect-index.json'

def lookup(query, fields=()):
    data = json.loads(INDEX.read_text(encoding='utf8'))
    q = query.lower().removeprefix('absent.')
    if q not in data:
        if fields:
            raise ValueError('Specify one exact effect ID before parameter names')
        matches = [k for k,v in data.items() if q in k or q in v['name'].lower() or q == v['category']]
        if not matches:
            matches = [k for k,v in data.items() if q in (v['description'] or '').lower()]
        return ' '.join(matches) or 'No cached match. Query the live editor.'
    v = data[q]
    params = {p['id']:p for p in v['params']}
    missing = set(fields)-params.keys()
    if missing:
        raise ValueError('Unknown parameter(s) '+', '.join(sorted(missing)))
    details = json.dumps([params[f] for f in fields],ensure_ascii=False) if fields else ' '.join(params)
    return f"absent.{q} [{v['category']}] {v['description']}\n{details}"

def holds(frames, rate=10, threshold=0.8, minimum=0.6):
    last = next(frames, None)
    if not last:
        raise ValueError('No video frames')
    start = end = 0
    for end, frame in enumerate(frames,1):
        if len(frame)!=len(last):
            raise ValueError('Incomplete frame')
        change = sum(abs(x-y) for x,y in zip(frame,last))/len(last)
        if change > threshold:
            if (end-1-start)/rate >= minimum:
                yield start/rate,(end-1)/rate
            start = end
        last = frame
    if (end-start)/rate >= minimum:
        yield start/rate,end/rate

def scan(path,threshold,minimum):
    cmd=['ffmpeg','-nostdin','-v','error','-i',str(Path(path).resolve()),'-an','-vf',
         'fps=10,scale=90:160,format=gray','-f','rawvideo','-']
    with subprocess.Popen(cmd,stdout=subprocess.PIPE) as proc:
        try:
            result=list(holds(iter(lambda:proc.stdout.read(14400),b''),10,threshold,minimum))
        except BaseException:
            proc.kill()
            raise
        if proc.wait():
            raise ValueError('Decode failed')
    return result

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    modes=parser.add_subparsers(dest='mode',required=True)
    fx=modes.add_parser('fx')
    fx.add_argument('query')
    fx.add_argument('fields',nargs='*')
    video=modes.add_parser('holds')
    video.add_argument('file')
    video.add_argument('--threshold',type=float,default=.8)
    video.add_argument('--minimum',type=float,default=.6)
    args=parser.parse_args()
    try:
        if args.mode=='fx':
            print(lookup(args.query,args.fields))
        else:
            if not (0<=args.threshold<=255 and 0<args.minimum<float('inf')):
                raise ValueError('Use threshold 0–255 and positive minimum seconds')
            spans=scan(args.file,args.threshold,args.minimum)
            print('Low-change samples (seconds):', ' '.join(f'{a:.1f}–{b:.1f}' for a,b in spans) or 'none')
    except (OSError,ValueError) as exc:
        parser.error(str(exc))
