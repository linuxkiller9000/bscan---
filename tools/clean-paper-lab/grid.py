import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto

files = sys.argv[1:]
def measure(f, **kw):
    a = proto.load(f)
    z = proto.variant(a, **kw)
    Lo, Ln = proto.lum(a), proto.lum(z)
    paper = Lo >= 190
    faint = (Lo>=96)&(Lo<170)
    ghost = (paper & (Ln>=96) & (Ln<240)).sum()/max(paper.sum(),1)*100
    wiped = (faint & (Ln>=240)).sum()/max(faint.sum(),1)*100
    ink = (Ln<96).mean()*100 - (Lo<96).mean()*100
    return ghost, wiped, ink

configs = [
    dict(DEAD=0.955, HI=0.93),
    dict(DEAD=0.975, HI=0.93),
    dict(DEAD=0.985, HI=0.93),
    dict(DEAD=0.985, HI=0.90),
    dict(DEAD=0.99, HI=0.90),
]
print(f"{'config':32s} {'ghost%':>8s} {'faint wiped%':>13s} {'ink delta':>10s}")
for cfg in configs:
    g=w=i=0
    for f in files:
        a,b,c = measure(f, **cfg); g+=a; w+=b; i+=c
    n=len(files)
    print(f"{str(cfg):32s} {g/n:8.2f} {w/n:13.2f} {i/n:10.2f}")
# current algorithm for reference
g=w=i=0
for f in files:
    a = proto.load(f); z = proto.current(a)
    Lo, Ln = proto.lum(a), proto.lum(z)
    paper = Lo>=190; faint=(Lo>=96)&(Lo<170)
    g += (paper&(Ln>=96)&(Ln<240)).sum()/max(paper.sum(),1)*100
    w += (faint&(Ln>=240)).sum()/max(faint.sum(),1)*100
    i += (Ln<96).mean()*100-(Lo<96).mean()*100
print(f"{'current (LO .55 HI .95)':32s} {g/len(files):8.2f} {w/len(files):13.2f} {i/len(files):10.2f}")
