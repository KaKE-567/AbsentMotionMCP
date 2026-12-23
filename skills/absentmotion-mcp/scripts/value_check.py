import argparse
import json
from pathlib import Path


def inspect(path, bins=4, matte="#ffffff", gray=None):
    from PIL import Image, ImageColor
    if bins not in (2,3,4,5,6,7,8):
        raise ValueError("use 2 to 8 bins")
    with Image.open(path,formats=["PNG"]) as src:
        if src.width*src.height>16777216:
            raise ValueError("use a smaller preview")
        canvas=Image.new("RGB",src.size,ImageColor.getrgb(matte))
        rgba=src.convert("RGBA")
        canvas.paste(rgba,mask=rgba.getchannel("A"))
        image=canvas.convert("L")
    hist=image.histogram()
    n=image.width*image.height
    areas=[0]*bins
    for i,count in enumerate(hist):
        areas[i*bins//256]+=count
    if gray:
        with Path(gray).open("xb") as f:
            image.save(f,format="PNG")
    return dict(size=list(image.size),matte=matte,grayRange=list(image.getextrema()),
                darkToLightPercent=[round(v*100/n,2) for v in areas],
                nearBlackPercent=round(sum(hist[:5])*100/n,2),
                nearWhitePercent=round(sum(hist[-5:])*100/n,2))


if __name__ == "__main__":
    p=argparse.ArgumentParser(description="Inspect grayscale coverage in a PNG preview using Pillow")
    p.add_argument("preview")
    p.add_argument("--bins",type=int,default=4)
    p.add_argument("--matte",default="#ffffff")
    p.add_argument("--gray",help="write a new grayscale PNG for visual review")
    a=p.parse_args()
    try:
        print(json.dumps(inspect(a.preview,a.bins,a.matte,a.gray)))
    except (ImportError,ValueError,OSError) as e:
        p.error(str(e))
