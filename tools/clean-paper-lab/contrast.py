"""The number that matters is contrast against the local paper, not absolute darkness."""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto, confident, measure2, nolight, coherent

def contrast(orig, out):
    Lo = proto.lum(orig).astype(float); Ln = proto.lum(out).astype(float)
    paper = Lo >= np.percentile(Lo, 60)
    marks = Lo <= np.percentile(Lo, 15)
    c_in = Lo[paper].mean() - Lo[marks].mean()
    c_out = Ln[paper].mean() - Ln[marks].mean()
    return c_in, c_out

files = sys.argv[1:]
methods = {
    'shipped': proto.current,
    'deadzone': proto.variant,
    'classifier': lambda a: confident.classify(a)[0],
    'no-lighten': nolight.no_lighten,
    'coherent': coherent.coherent,
}
print(f"{'method':12s} {'contrast in':>12s} {'contrast out':>13s} {'white%':>8s} {'mottle':>8s}")
for name, fn in methods.items():
    ci = co = w = m = 0; n = 0
    for f in files:
        a = proto.load(f); o = fn(a)
        x, y = contrast(a, o); ci += x; co += y
        r = measure2.report(name, a, o)
        if r: w += r['white']; m += r['mottle']; n += 1
    k = len(files)
    print(f"{name:12s} {ci/k:12.1f} {co/k:13.1f} {w/n:8.1f} {m/n:8.2f}")
