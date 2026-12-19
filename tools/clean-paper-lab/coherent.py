"""Never lighten a mark, but do lighten grain.

A mark is spatially coherent - it agrees with its neighbours; camera grain is isolated and does not. So the
no-lighten rule is applied only where the pixel agrees with the 3x3 median of its neighbourhood.
"""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto, confident, measure2

def median3(L):
    ap = np.pad(L, 1, mode='edge')
    stack = np.stack([ap[dy:dy+L.shape[0], dx:dx+L.shape[1]] for dy in range(3) for dx in range(3)], axis=0)
    return np.median(stack, axis=0)

def coherent(a, paper_ratio=0.965, tol=6.0):
    sh = proto.current(a)
    h, w, _ = a.shape
    pr, pg, pb, cols, rows = proto.paper_tiles(a)
    P = [proto.bilinear(x, cols, rows, h, w) for x in (pr, pg, pb)]
    paperLum = np.maximum((P[0]*77+P[1]*150+P[2]*29)/256.0, 1)
    L = proto.lum(a).astype(float)
    ratio = L/paperLum
    coherent_px = np.abs(L - median3(L)) <= tol
    protect = (ratio < paper_ratio) & coherent_px
    out = sh.copy()
    out[protect] = np.minimum(sh[protect], a[protect].astype(float))
    return out

if __name__ == '__main__':
    files = sys.argv[1:]
    rows = {'shipped': [], 'coherent': []}
    for f in files:
        a = proto.load(f)
        for k, o in (('shipped', proto.current(a)), ('coherent', coherent(a))):
            r = measure2.report(k, a, o)
            if r: rows[k].append(r)
    print(f"{'method':12s} {'mottle':>8s} {'white%':>8s} {'faint kept%':>12s} {'colour kept%':>13s}")
    for k, rs in rows.items():
        n=len(rs)
        print(f"{k:12s} {sum(r['mottle'] for r in rs)/n:8.2f} {sum(r['white'] for r in rs)/n:8.1f} {sum(r['preserved'] for r in rs)/n:12.1f} {sum(r['sat'] for r in rs)/n:13.1f}")
