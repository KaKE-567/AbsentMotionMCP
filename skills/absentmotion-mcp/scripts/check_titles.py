"""Schedule title checks or inspect rendered PNGs for high-contrast edge risks."""
import argparse
import json
from xml.etree.ElementTree import ParseError
from analyze_xml import analyze
from generate_keyframes import frame_ms, load, require


def schedule(project, layers):
    fps = project["fps"]
    require(type(fps) is int and 1 <= fps <= 240, "invalid fps")
    require(not project.get("groupPath"), "inspect the root scene")
    spans, camera = {}, set()
    for layer in layers:
        if layer.get("hidden") or layer.get("scene",1)!=1 or layer["kind"] not in ("camera","text"):
            continue
        start, end = layer["startMs"], layer["endMs"]
        visible = []
        for t in layer.get("keyframes",layer.get("tracks",[])):
            if t.get("effectIndex") is not None:
                continue
            for key in t["keys"]:
                ms = key["ms"] if "ms" in key else round(start+(end-start)*key["t"])
                if layer["kind"]=="camera":
                    camera.add(ms)
                elif t["property"]=="opacity":
                    v = key["value"]
                    if isinstance(v,list):
                        v = v[0]
                    if v is not None and float(v)>=.75:
                        visible.append(ms)
        if layer["kind"]=="text":
            interval = (start,end)
            if len(visible)>=2:
                start,end = min(visible),max(visible)
            # Glyphs with the same trim often enter one by one.
            old = spans.get(interval,(start,end))
            spans[interval] = (min(old[0],start),max(old[1],end))
    times = set()
    for a,b in sorted(spans.values()):
        samples = {a+(b-a)*i/4 for i in range(5)}
        samples.update(t for t in camera if a<=t<=b)
        for t in samples:
            ms = frame_ms(int(t*fps/1000),fps)
            if 0<=ms<=project["durationMs"] and ms>=a-1000/fps and ms<=b+1000/fps:
                times.add(ms)
    ordered = sorted(times)
    return [{"timesMs":ordered[i:i+8]} for i in range(0,len(ordered),8)]


def inspect_rows(rows, margin=.06, light=True):
    require(0<=margin<.5 and rows and len(rows[0])>=10, "invalid band or margin")
    w = len(rows[0])
    columns = [0]*w
    for row in rows:
        require(len(row)==w, "unequal row widths")
        for i,p in enumerate(row):
            if (p if light else 255-p)>=160:
                columns[i]+=1
    hits = [i for i,n in enumerate(columns) if n>=max(2,len(rows)*.025)]
    if not hits:
        return dict(review=["no clear foreground in band, inspect opacity, colour and placement"])
    gaps = [hits[0]/w,(w-1-hits[-1])/w]
    notes = [side+" edge contact" if gap==0 else side+" small margin"
             for side,gap in zip(("left","right"),gaps) if gap==0 or gap<margin]
    return dict(leftFraction=round(gaps[0],4),rightFraction=round(gaps[1],4),review=notes)


def inspect_png(path, band, margin, light):
    from PIL import Image
    with Image.open(path,formats=["PNG"]) as im:
        w,h = im.size
        require(w*h<=2500000 and 0<=band[0]<band[1]<=1, "check PNG dimensions and band")
        crop = im.crop((0,int(h*band[0]),w,int(h*band[1]))).convert("L")
        pixels = crop.tobytes()
        return inspect_rows([pixels[i:i+w] for i in range(0,len(pixels),w)],margin,light)


if __name__=="__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("files",nargs="+")
    p.add_argument("--band",type=float,nargs=2,metavar=("TOP","BOTTOM"))
    p.add_argument("--margin",type=float,default=.06)
    p.add_argument("--dark-text",action="store_true")
    a = p.parse_args()
    try:
        if a.band:
            results = [inspect_png(f,a.band,a.margin,not a.dark_text) for f in a.files]
            print(json.dumps(dict(frames=results,visualReview="pending"),indent=2))
            if any(r["review"] for r in results):
                raise SystemExit(1)
        else:
            if a.files[0].lower().endswith(".xml"):
                require(len(a.files)==1,"supply one XML")
                project = analyze(a.files[0],True)
                layers = project["localLayers"]
            else:
                require(len(a.files)>1,"supply project_info then layer_info files")
                project = load(a.files[0])
                layers = [load(f) for f in a.files[1:]]
            print(json.dumps(dict(previewRequests=schedule(project,layers)),indent=2))
    except ImportError:
        p.error("PNG mode requires Pillow. Inspect the returned images manually if unavailable.")
    except (OSError,ValueError,KeyError,TypeError,ParseError,ArithmeticError) as exc:
        p.error(str(exc))
