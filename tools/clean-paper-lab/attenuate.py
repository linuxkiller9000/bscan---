"""Smooth confidence: damp the lift where the paper is textured (noise), keep it where the paper is smooth.

No hard mask anywhere: the attenuation is a continuous field, so nothing snaps between white and untouched.
"""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto, confident, measure2

def attenuated(a, T0=0.020, LO=0.55, HI=0.95, EXCESS=12, FLOOR_LUM=110, FULL_LUM=170):
    h, w, _ = a.shape
    pr, pg, pb, cols, rows = proto.paper_tiles(a)
    P = [proto.bilinear(x, cols, rows, h, w) for x in (pr, pg, pb)]
    R, G, B = a[...,0].astype(np.float64), a[...,1].astype(np.float64), a[...,2].astype(np.float64)
    L = proto.lum(a).astype(np.float64)
    paperLum = np.maximum((P[0]*77+P[1]*150+P[2]*29)/256.0, 1)
    mean = confident.box_blur(L, 5)
    var = np.maximum(confident.box_blur(L*L, 5) - mean*mean, 0)
    texture = np.sqrt(var)/paperLum
    # continuous: 1 where the paper is smooth, falling to 0 as the local texture grows
    confidence = np.clip(1.0 - texture/T0, 0, 1)
    confidence = confidence*confidence*(3-2*confidence)
    ramp = np.clip((paperLum-FLOOR_LUM)/(FULL_LUM-FLOOR_LUM), 0, 1)
    local = ramp*confidence
    ratio = L/paperLum
    t = np.clip((ratio-LO)/(HI-LO), 0, 1)
    stretched = t*255.0
    mixed = L + (stretched-L)*local
    lifted = np.where(ratio >= 0.995, 255.0, mixed)
    pLum = paperLum
    dr, dg, db = R-L, G-L, B-L
    pr2, pg2, pb2 = P[0]-pLum, P[1]-pLum, P[2]-pLum
    excess = np.abs(dr-pr2)+np.abs(dg-pg2)+np.abs(db-pb2)
    keep = (excess > EXCESS).astype(float)
    out = np.stack([np.clip(lifted+(dr-pr2)*keep,0,255),
                    np.clip(lifted+(dg-pg2)*keep,0,255),
                    np.clip(lifted+(db-pb2)*keep,0,255)], axis=-1)
    out[local <= 0] = a[local <= 0]
    return out

files = sys.argv[1:]
rows = {}
for T0 in (0.015, 0.020, 0.030):
    rows[f'atten T0={T0}'] = []
rows['shipped'] = []
for f in files:
    a = proto.load(f)
    for T0 in (0.015, 0.020, 0.030):
        r = measure2.report('x', a, attenuated(a, T0=T0))
        if r: rows[f'atten T0={T0}'].append(r)
    r = measure2.report('x', a, proto.current(a))
    if r: rows['shipped'].append(r)
print(f"{'method':16s} {'mottle':>8s} {'white%':>8s} {'faint kept%':>12s} {'colour kept%':>13s}")
for k, rs in rows.items():
    n=len(rs)
    print(f"{k:16s} {sum(r['mottle'] for r in rs)/n:8.2f} {sum(r['white'] for r in rs)/n:8.1f} {sum(r['preserved'] for r in rs)/n:12.1f} {sum(r['sat'] for r in rs)/n:13.1f}")
