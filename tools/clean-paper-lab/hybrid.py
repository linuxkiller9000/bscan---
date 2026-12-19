import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto, confident, measure2

def hybrid(a):
    """Confident paper goes white; the unsure band gets the shipped lift; confident marks keep their colour."""
    shipped = proto.current(a)
    out, paper, mark, ramp = confident.classify(a)
    L = proto.lum(a).astype(np.float64)
    h, w, _ = a.shape
    pr, pg, pb, cols, rows = proto.paper_tiles(a)
    P = [proto.bilinear(x, cols, rows, h, w) for x in (pr, pg, pb)]
    paperLum = np.maximum((P[0]*77+P[1]*150+P[2]*29)/256.0, 1)
    ratio = L/paperLum
    confident_paper = (ratio >= 0.965) & (confident.box_blur(L,5) > 0)  # texture test below
    mean = confident.box_blur(L,5); var = np.maximum(confident.box_blur(L*L,5)-mean*mean,0)
    texture = np.sqrt(var)/paperLum
    confident_paper = (ratio >= 0.965) & (texture < 0.020)
    confident_mark = ratio <= 0.90
    out2 = shipped.copy()
    out2[confident_paper] = 255.0
    # marks keep the camera's own colour: no colour channel rewriting where the evidence is strong
    out2[confident_mark] = a[confident_mark].astype(np.float64)
    return out2

files = sys.argv[1:]
rows = {'shipped': [], 'deadzone': [], 'classifier': [], 'hybrid': []}
for f in files:
    a = proto.load(f)
    outs = {'shipped': proto.current(a), 'deadzone': proto.variant(a),
            'classifier': confident.classify(a)[0], 'hybrid': hybrid(a)}
    for k, o in outs.items():
        r = measure2.report(k, a, o)
        if r: rows[k].append(r)
print(f"{'method':12s} {'mottle':>8s} {'paper->white%':>14s} {'faint kept%':>12s} {'colour kept%':>13s}")
for k, rs in rows.items():
    if not rs: continue
    n=len(rs)
    print(f"{k:12s} {sum(r['mottle'] for r in rs)/n:8.2f} {sum(r['white'] for r in rs)/n:14.1f} {sum(r['preserved'] for r in rs)/n:12.1f} {sum(r['sat'] for r in rs)/n:13.1f}")
