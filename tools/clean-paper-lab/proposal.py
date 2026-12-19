"""Compare the outline the detector could suggest (largest bright region, 2% inset) with hand-marked page corners."""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto
from PIL import Image, ImageDraw

def otsu(L):
    hist = np.bincount(L.ravel(), minlength=256).astype(float)
    total = hist.sum(); sum_all = np.dot(np.arange(256), hist)
    best_t, best_v = 128, -1
    wB = 0.0; sumB = 0.0
    for t in range(256):
        wB += hist[t]
        if wB == 0: continue
        wF = total - wB
        if wF == 0: break
        sumB += t*hist[t]
        mB = sumB/wB; mF = (sum_all-sumB)/wF
        v = wB*wF*(mB-mF)**2
        if v > best_v: best_v, best_t = v, t
    return best_t

def region_corners(mask):
    ys, xs = np.nonzero(mask)
    if len(xs) == 0: return None
    s = xs + ys; d = xs - ys
    tl = (xs[np.argmin(s)], ys[np.argmin(s)])
    br = (xs[np.argmax(s)], ys[np.argmax(s)])
    tr = (xs[np.argmax(d)], ys[np.argmax(d)])
    bl = (xs[np.argmin(d)], ys[np.argmin(d)])
    return [tl, tr, br, bl]

def inset(corners, frac):
    cx = sum(p[0] for p in corners)/4; cy = sum(p[1] for p in corners)/4
    return [(cx + (x-cx)*(1-frac), cy + (y-cy)*(1-frac)) for x, y in corners]

def draw(path, hand, out):
    im = Image.open(path).convert('RGB')
    w, h = im.size
    d = ImageDraw.Draw(im)
    for quad, colour, label in hand:
        pts = [(x*w, y*h) for x, y in quad]
        d.line(pts + [pts[0]], fill=colour, width=5)
        for p in pts:
            d.ellipse([p[0]-8, p[1]-8, p[0]+8, p[1]+8], fill=colour)
        d.text((pts[0][0]+10, pts[0][1]+6), label, fill=colour)
    im.save(out)
    print(out, im.size)

if __name__ == '__main__':
    path = sys.argv[1]; out = sys.argv[2]
    hand = eval(sys.argv[3])
    a = proto.load(path)
    L = proto.lum(a).astype(np.uint8)
    thr = otsu(L)
    mask = L > thr
    c = region_corners(mask)
    h, w = L.shape
    frac = sum(1 for y in range(0,h,7) for x in range(0,w,7) if mask[y,x]) / len(range(0,h,7)) / len(range(0,w,7))
    print(f"otsu={thr} bright fraction={frac:.2f}")
    quads = [(hand, (0,255,0), 'hand-marked page')]
    if c:
        prop = inset(c, 0.02)
        quads.append(([(x/w, y/h) for x, y in prop], (0,180,255), 'bright region -2%'))
        print('proposal corners (fractions):', [(round(x/w,3), round(y/h,3)) for x, y in prop])
    draw(path, quads, out)
