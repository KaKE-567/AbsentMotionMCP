import argparse
import json
import math


def lens(mm, width, height, sensor=36):
    if not all(math.isfinite(n) and n > 0 for n in (mm,width,height,sensor)):
        raise ValueError("positive lens, sensor and dimensions required")
    focal = max(width,height)*mm/sensor
    def angle(size):
        return round(math.degrees(2*math.atan(size/(2*focal))),5)
    return dict(cameraFov=angle(max(width,height)), horizontalDeg=angle(width),
                verticalDeg=angle(height), fitZ=-focal, sensorLongEdgeMm=sensor)


if __name__ == "__main__":
    p = argparse.ArgumentParser(description="Fit a lens by sensor long edge to a centred AbsentMotion camera")
    p.add_argument("mm",type=float)
    p.add_argument("width",type=int)
    p.add_argument("height",type=int)
    p.add_argument("--sensor",type=float,default=36)
    a = p.parse_args()
    try:
        print(json.dumps(lens(a.mm,a.width,a.height,a.sensor),allow_nan=False))
    except ValueError as e:
        p.error(str(e))
