"""A bounded structure experiment: is there a column band where the page's own text stops, and is it
consistent down the page? Text lines produce vertical edge energy; a gutter is a band with almost none,
flanked by bands that have plenty. Brightness is not used at all."""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto

def column_energy(a):
    L = proto.lum(a).astype(np.float64)
    h, w = L.shape
    # vertical structure: horizontal gradient, because a text line's strokes are vertical edges
    gx = np.abs(np.diff(L, axis=1))
    # only the middle of the page vertically, so the desk and the frame edges do not vote
    band = gx[int(h*0.15):int(h*0.85), :]
    return band.mean(axis=0), w, h

def analyse(path, lo=0.25, hi=0.88, band_frac=0.03):
    a = proto.load(path)
    energy, w, h = column_energy(a)
    bw = max(3, int(w*band_frac))
    best = None
    for x in range(int(w*lo), int(w*hi)-bw):
        band = energy[x:x+bw].mean()
        left = energy[max(0,x-bw*3):x].mean()
        right = energy[x+bw:x+bw*4].mean()
        flank = min(left, right)
        if flank <= 0: continue
        ratio = band/flank
        # a gutter is empty *and* has text on both sides
        score = (1-ratio) * min(left, right)
        if best is None or score > best[0]:
            best = (score, x+bw/2, ratio, left, right, band)
    score, xc, ratio, left, right, band = best
    # how much of the page height the empty band actually covers
    L = proto.lum(a).astype(np.float64)
    gx = np.abs(np.diff(L, axis=1))
    col = gx[:, max(0,int(xc)-bw//2):int(xc)+bw//2+1].mean(axis=1)
    rows_empty = (col < np.percentile(gx.mean(axis=1), 35)).mean()
    return dict(x=xc/w, ratio=ratio, left=left, right=right, band=band, empty_rows=rows_empty, score=score)

if __name__ == '__main__':
    print(f"{'photo':22s} {'band x':>7s} {'band/flank':>11s} {'empty rows':>11s} {'left':>6s} {'right':>6s}")
    for f in sys.argv[1:]:
        r = analyse(f)
        print(f"{f.split('/')[-1]:22s} {r['x']:7.3f} {r['ratio']:11.2f} {r['empty_rows']:11.2f} {r['left']:6.1f} {r['right']:6.1f}")
