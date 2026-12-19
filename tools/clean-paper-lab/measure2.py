"""The defect is mottling, not paper tint: measure how much grey noise appears in areas that were flat paper."""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto, confident

def flat_paper_mask(a):
    L = proto.lum(a).astype(np.float64)
    mean = confident.box_blur(L, 5)
    var = np.maximum(confident.box_blur(L*L, 5) - mean*mean, 0)
    return (np.sqrt(var) < 3.0) & (L >= 190), L

def report(name, a, out):
    mask, Lo = flat_paper_mask(a)
    Ln = proto.lum(out).astype(np.float64)
    if mask.sum() < 500:
        return None
    mottle = Ln[mask].std()
    white = (Ln[mask] >= 240).mean()*100
    faint = (Lo >= 96) & (Lo < 170)
    preserved = (Ln[faint] < 200).mean()*100 if faint.sum() else 0
    mx, mn = a.max(axis=-1), a.min(axis=-1)
    colourful = (mx-mn) > 25
    sat_o = ((mx-mn)/np.maximum(mx,1))[colourful].mean()*100 if colourful.any() else 0
    mx2, mn2 = out.max(axis=-1), out.min(axis=-1)
    sat_n = ((mx2-mn2)/np.maximum(mx2,1))[colourful].mean()*100 if colourful.any() else 0
    return dict(mottle=mottle, white=white, preserved=preserved, sat=sat_n, sat_o=sat_o)

files = sys.argv[1:]
rows = {'shipped': [], 'deadzone': [], 'classifier': []}
for f in files:
    a = proto.load(f)
    outs = {
        'shipped': proto.current(a),
        'deadzone': proto.variant(a),
        'classifier': confident.classify(a)[0],
    }
    for k, o in outs.items():
        r = report(k, a, o)
        if r: rows[k].append(r)
print(f"{'method':12s} {'mottle (std of flat paper)':>27s} {'paper->white%':>14s} {'faint marks kept%':>18s} {'colour kept%':>13s}")
for k, rs in rows.items():
    if not rs: continue
    n = len(rs)
    print(f"{k:12s} {sum(r['mottle'] for r in rs)/n:27.2f} {sum(r['white'] for r in rs)/n:14.1f} {sum(r['preserved'] for r in rs)/n:18.1f} {sum(r['sat'] for r in rs)/n:13.1f}")
