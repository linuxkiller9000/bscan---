"""Measure the shipped algorithm per class of region, on hand-labelled crops."""
import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto, confident
from PIL import Image, ImageDraw

# boxes in pixels on image-85eae986.jpg (928x1238), chosen by looking at a gridded copy
BOXES = {
    'blank paper':      (100, 1040, 500, 1080),
    'pale printed dots':(100, 175, 500, 215),
    'coloured fill':    (100, 290, 400, 330),
    'strong text':      (100, 340, 600, 400),
}

def crops(a):
    out = {}
    for k,(x0,y0,x1,y1) in BOXES.items():
        out[k] = a[y0:y1, x0:x1]
    return out

def stats(orig, proc):
    Lo = proto.lum(orig).astype(float); Ln = proto.lum(proc).astype(float)
    hp = Ln - confident.box_blur(Ln, 5)
    # the marks in a region are its darkest fifth; the paper is its brightest half
    thr = np.percentile(Lo, 20)
    marks = Lo <= thr
    paper = Lo >= np.percentile(Lo, 50)
    return dict(mean_in=Lo.mean(), mean_out=Ln.mean(), hp_std=hp.std(),
                white=(Ln[paper]>=240).mean()*100,
                mark_in=Lo[marks].mean(), mark_out=Ln[marks].mean())

if __name__ == '__main__':
    path = sys.argv[1]
    a = proto.load(path)
    if a.shape[1] != 928:
        scale = a.shape[1]/928.0
    else:
        scale = 1.0
    sh = proto.current(a); cl = confident.classify(a)[0]
    sheet = []
    print(f"{'region':20s} {'paper in':>9s} {'paper out':>10s} {'white%':>7s} {'marks in':>9s} {'marks out':>10s} {'hp std':>7s}")
    for k,(x0,y0,x1,y1) in BOXES.items():
        x0,y0,x1,y1 = [int(v*scale) for v in (x0,y0,x1,y1)]
        o = a[y0:y1, x0:x1]; s = np.asarray(sh)[y0:y1, x0:x1]; c = np.asarray(cl)[y0:y1, x0:x1]
        ms, mc = stats(o, s), stats(o, c)
        print(f"{k:20s} {ms['mean_in']:9.1f} {ms['mean_out']:10.1f} {ms['white']:7.1f} {ms['mark_in']:9.1f} {ms['mark_out']:10.1f} {ms['hp_std']:7.2f}")
        print(f"{'  classifier':20s} {'':9s} {mc['mean_out']:10.1f} {mc['white']:7.1f} {'':9s} {mc['mark_out']:10.1f} {mc['hp_std']:7.2f}")
    # contact sheet of the labelled crops, each shown as original | shipped
    rows = []
    for k,(x0,y0,x1,y1) in BOXES.items():
        x0,y0,x1,y1 = [int(v*scale) for v in (x0,y0,x1,y1)]
        o = np.asarray(a)[y0:y1, x0:x1]; s = np.asarray(sh)[y0:y1, x0:x1]
        w = max(o.shape[1], s.shape[1])
        pad = lambda z: np.pad(z, ((0,0),(0,w-z.shape[1]),(0,0)), constant_values=255)
        row = np.concatenate([pad(o), np.full((o.shape[0],8,3),70), pad(s)], axis=1)
        rows.append((k,row))
    W = max(r.shape[1] for _,r in rows)
    img = Image.new('RGB', (W+150, sum(r.shape[0]+18 for _,r in rows)), (255,255,255))
    d = ImageDraw.Draw(img)
    y = 0
    for k, r in rows:
        d.text((2, y+2), k, fill=(0,0,0))
        img.paste(Image.fromarray(r.astype(np.uint8)), (150, y))
        y += r.shape[0]+18
    out = sys.argv[2]
    img.save(out)
    print(out, img.size)
