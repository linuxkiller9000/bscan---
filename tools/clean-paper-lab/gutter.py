"""Can a plausible gutter be found on his photos, and does the guard refuse a single landscape page?

This mirrors QuadDetector.splitSpread: bright mask, largest region, darkest column band in the middle 56% of the
body, and the guard that refuses the split unless that band is clearly darker than the columns beside it.
"""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto

def largest_region(mask):
    h, w = mask.shape
    from collections import deque
    seen = np.zeros_like(mask, dtype=bool)
    best = None
    for y in range(0, h, 4):
        for x in range(0, w, 4):
            if mask[y, x] and not seen[y, x]:
                q = deque([(y, x)]); seen[y, x] = True; pix = []
                while q:
                    cy, cx = q.popleft(); pix.append((cy, cx))
                    for dy, dx in ((1,0),(-1,0),(0,1),(0,-1)):
                        ny, nx2 = cy+dy, cx+dx
                        if 0 <= ny < h and 0 <= nx2 < w and mask[ny, nx2] and not seen[ny, nx2]:
                            seen[ny, nx2] = True; q.append((ny, nx2))
                if best is None or len(pix) > len(best): best = pix
    return best

def analyse(path):
    a = proto.load(path)
    h, w, _ = a.shape
    L = proto.lum(a)
    thr = np.percentile(L, 60)
    mask = L > thr
    pix = largest_region(mask)
    if not pix: return None
    ys = np.array([p[0] for p in pix]); xs = np.array([p[1] for p in pix])
    bw = xs.max()-xs.min()+1; bh = ys.max()-ys.min()+1
    aspect = bw/bh
    areaFrac = len(pix)/(w*h)
    col = np.bincount(xs, minlength=w)
    leftEdge = xs.min() + round(0.22*bw); rightEdge = xs.max() - round(0.22*bw)
    if rightEdge-leftEdge < 4: return None
    band = col[leftEdge:rightEdge+1]
    spine = leftEdge + int(np.argmin(band))
    pad = max(1, bw//10)
    lx = min(w-1, leftEdge-pad); rx = min(w-1, rightEdge+pad)
    sideAvg = max(1, (col[lx]+col[rx])//2)
    ratio = col[spine]/sideAvg
    ys_spine = ys[np.abs(xs-spine) <= 2]
    span = (ys_spine.max()-ys_spine.min()+1)/h if len(ys_spine) else 0
    return dict(w=w, h=h, bw=bw, bh=bh, aspect=aspect, area=areaFrac, spine=spine/w,
                ratio=ratio, span=span, splits=(ratio <= 0.7 and 1.15 <= aspect <= 3.6 and areaFrac >= 0.18 and span >= 0.5))

if __name__ == '__main__':
    print(f"{'photo':22s} {'aspect':>7s} {'area':>6s} {'spine x':>8s} {'gutter/side':>12s} {'span':>6s} {'splits':>7s}")
    for f in sys.argv[1:]:
        r = analyse(f)
        if not r:
            print(f"{f.split('/')[-1]:22s} no region"); continue
        print(f"{f.split('/')[-1]:22s} {r['aspect']:7.2f} {r['area']:6.2f} {r['spine']:8.2f} {r['ratio']:12.2f} {r['span']:6.2f} {str(r['splits']):>7s}")
