"""Never make a mark lighter than the camera saw it: the shipped lift may darken, but not lighten, anything
that is not paper. That keeps faint dots faint-but-present instead of pushing them to white."""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto, confident, labelled

def no_lighten(a, paper_ratio=0.965):
    sh = proto.current(a)
    h, w, _ = a.shape
    pr, pg, pb, cols, rows = proto.paper_tiles(a)
    P = [proto.bilinear(x, cols, rows, h, w) for x in (pr, pg, pb)]
    paperLum = np.maximum((P[0]*77+P[1]*150+P[2]*29)/256.0, 1)
    L = proto.lum(a).astype(float)
    ratio = L/paperLum
    not_paper = ratio < paper_ratio
    out = sh.copy()
    out[not_paper] = np.minimum(sh[not_paper], a[not_paper].astype(float))
    return out

if __name__ == '__main__':
    path = sys.argv[1]
    a = proto.load(path)
    sh = proto.current(a); nl = no_lighten(a)
    scale = a.shape[1]/928.0
    print(f"{'region':20s} {'marks in':>9s} {'shipped':>9s} {'no-lighten':>11s} {'paper in':>9s} {'shipped':>9s} {'no-lighten':>11s}")
    for k,(x0,y0,x1,y1) in labelled.BOXES.items():
        x0,y0,x1,y1 = [int(v*scale) for v in (x0,y0,x1,y1)]
        o = a[y0:y1, x0:x1]
        Lo = proto.lum(o).astype(float)
        thr = np.percentile(Lo, 20); marks = Lo <= thr
        paper = Lo >= np.percentile(Lo, 50)
        vals = []
        for z in (sh, nl):
            Lz = proto.lum(np.asarray(z)[y0:y1, x0:x1]).astype(float)
            vals.append((Lz[marks].mean(), Lz[paper].mean()))
        print(f"{k:20s} {Lo[marks].mean():9.1f} {vals[0][0]:9.1f} {vals[1][0]:11.1f} {Lo[paper].mean():9.1f} {vals[0][1]:9.1f} {vals[1][1]:11.1f}")
