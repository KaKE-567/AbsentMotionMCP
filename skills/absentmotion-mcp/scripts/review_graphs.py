"""Measure timing curves on an XML project or a generated frame plan."""
import argparse
import json
import math
from xml.etree.ElementTree import ParseError
from analyze_xml import read_scene, numeric, vector
from generate_keyframes import load, require


def progress(ease, u):
    if ease in (None, "linear", ""):
        return u
    parts = ease.split()
    if len(parts) != 5 or parts[0] != "cubicBezier":
        return None
    x1,y1,x2,y2 = map(numeric,parts[1:])
    require(0<=x1<=1 and 0<=x2<=1, "invalid time handles")
    if u==0 or u==1:
        return u
    def bez(a,b,t):
        return 3*t*(1-t)*((1-t)*a+t*b)+t**3
    lo,hi=0.,1.
    for _ in range(28):
        t=(lo+hi)/2
        if bez(x1,x2,t)<u:
            lo=t
        else:
            hi=t
    return bez(y1,y2,(lo+hi)/2)


def measure(keys, name, layer, flags):
    for a,b in zip(keys,keys[1:]):
        start,v,_=a
        end,w,e=b
        if end<=start or not v or not w or len(v)!=len(w):
            flags.append(dict(layer=layer,property=name,review="check timing or value"))
            continue
        if v==w:
            continue
        n=end-start
        if progress(e,.5) is None:
            flags.append(dict(layer=layer,property=name,review="unsupported curve"))
            continue
        if n<6:
            continue
        first=abs(progress(e,1/n))
        last=abs(1-progress(e,1-1/n))
        if max(first,last)>.30:
            flags.append(dict(layer=layer,property=name,frame=round(start if first>last else end),
                              review="large opening step" if first>last else "large closing step",
                              fraction=round(max(first,last),3)))


def anchor(loc,scale,half,layer,flags):
    # Test only simultaneous two-key X growth with matching left-edge endpoints.
    if len(loc)!=2 or len(scale)!=2 or not half:
        return
    if any(a[0]!=b[0] or not a[1] or not b[1] for a,b in zip(loc,scale)):
        return
    x0,x1=[a[1][0] for a in loc]
    r0,r1=[half*a[1][0] for a in scale]
    if abs((x1-r1)-(x0-r0))>1 or abs(r1-r0)<2:
        return
    if loc[1][2]==scale[1][2]:
        return
    offsets=[]
    for i in range(101):
        u=i/100
        p=progress(loc[1][2],u)
        q=progress(scale[1][2],u)
        if p is None or q is None:
            return
        offsets.append(abs((x1-x0)*p-(r1-r0)*q))
    if max(offsets)>1:
        flags.append(dict(layer=layer,review="possible left edge drift",localUnits=round(max(offsets),2)))


def review(path):
    flags=[]
    if path.lower().endswith(".xml"):
        root=read_scene(path)
        fps=numeric(root.get("fps"))
        require(0<fps<=240,"invalid fps")
        for i,l in enumerate(root,1):
            t=l.find("transform")
            if t is None or l.get("hidden")=="true":
                continue
            a,b=numeric(l.get("startTime")),numeric(l.get("endTime"))
            tracks={}
            for p in t:
                if p.tag not in ("location","rotation","scale","tilt","opacity"):
                    continue
                keys=sorted([((a+(b-a)*numeric(k.get("t")))*fps/1000,
                              vector(k.get("v","")),k.get("e")) for k in p.findall("kf")],key=lambda k:k[0])
                tracks[p.tag]=keys
                measure(keys,p.tag,i,flags)
            size=l.find("property[@name='size']")
            if l.get("s") in (".rect",".roundrect") and size is not None and t.find("pivot") is None:
                values=vector(size.get("value",""))
                if values:
                    anchor(tracks.get("location",[]),tracks.get("scale",[]),values[0],i,flags)
    else:
        for t in load(path)["tracks"]:
            keys=[]
            for k in t["keys"]:
                val=k["value"]
                keys.append((k["frame"],val if isinstance(val,list) else [val],k.get("easing")))
            measure(keys,t["property"],t["layerId"],flags)
    return dict(review=flags,visualReview="pending")


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("source")
    a=p.parse_args()
    try:
        print(json.dumps(review(a.source),indent=2,allow_nan=False))
    except (TypeError,KeyError,ValueError,AttributeError,ArithmeticError,OSError,ParseError) as e:
        p.error(str(e))
