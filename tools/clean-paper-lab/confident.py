"""Classify each pixel from local cues: paper, mark, or unsure. Unsure keeps the original pixel.

The idea is the one the scroll ink-detection pipeline uses: predict ink from a small local patch and do not
invent contrast where the evidence is thin. Here the cues are the pixel's ratio to its tile's paper level and
the local texture, and anything in between is left exactly as the camera saw it.
"""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto
from PIL import Image

def box_blur(a, k):
    p = k//2
    ap = np.pad(a, p, mode='edge')
    out = np.zeros_like(a, dtype=np.float64)
    for dy in range(k):
        for dx in range(k):
            out += ap[dy:dy+a.shape[0], dx:dx+a.shape[1]]
    return out/(k*k)

def classify(a, paper_low=0.965, mark_high=0.90, flat=0.020):
    h, w, _ = a.shape
    pr, pg, pb, cols, rows = proto.paper_tiles(a)
    P = [proto.bilinear(x, cols, rows, h, w) for x in (pr, pg, pb)]
    L = proto.lum(a).astype(np.float64)
    paperLum = np.maximum((P[0]*77 + P[1]*150 + P[2]*29)/256.0, 1)
    ratio = L/paperLum
    mean = box_blur(L, 5)
    var = np.maximum(box_blur(L*L, 5) - mean*mean, 0)
    texture = np.sqrt(var)/paperLum
    ramp = np.clip((paperLum-110)/60.0, 0, 1)

    paper = (ratio >= paper_low) & (texture < flat)
    mark = ratio <= mark_high
    out = a.astype(np.float64).copy()
    # confident paper goes white; everything else, including the unsure band, stays as photographed
    white = paper & (ramp > 0.5)
    out[white] = 255.0
    return out, paper, mark, ramp

def metrics(orig, out):
    Lo, Ln = proto.lum(orig), proto.lum(out)
    paper = Lo >= 190
    faint = (Lo >= 96) & (Lo < 170)
    ghost = (paper & (Ln >= 96) & (Ln < 240)).sum()/max(paper.sum(), 1)*100
    wiped = (faint & (Ln >= 240)).sum()/max(faint.sum(), 1)*100
    ink = (Ln < 96).mean()*100 - (Lo < 96).mean()*100
    # colour kept: mean saturation of the pixels that had colour in the original
    mx = orig.max(axis=-1); mn = orig.min(axis=-1)
    colourful = (mx-mn) > 25
    sat_o = ((mx-mn)/np.maximum(mx,1))[colourful].mean() if colourful.any() else 0
    mx2 = out.max(axis=-1); mn2 = out.min(axis=-1)
    sat_n = ((mx2-mn2)/np.maximum(mx2,1))[colourful].mean() if colourful.any() else 0
    return ghost, wiped, ink, sat_o*100, sat_n*100

if __name__ == '__main__':
    files = sys.argv[1:]
    print(f"{'photo':22s} {'ghost%':>7s} {'faint wiped%':>13s} {'ink delta':>10s} {'colour before':>14s} {'after':>7s}")
    tot = np.zeros(5)
    for f in files:
        a = proto.load(f)
        out, _, _, _ = classify(a)
        m = metrics(a, out)
        tot += m
        print(f"{f.split('/')[-1]:22s} {m[0]:7.2f} {m[1]:13.2f} {m[2]:10.2f} {m[3]:14.1f} {m[4]:7.1f}")
    n = len(files)
    print(f"{'mean':22s} {tot[0]/n:7.2f} {tot[1]/n:13.2f} {tot[2]/n:10.2f} {tot[3]/n:14.1f} {tot[4]/n:7.1f}")
