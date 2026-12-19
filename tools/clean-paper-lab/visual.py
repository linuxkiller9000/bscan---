import sys, numpy as np
from PIL import Image
sys.path.insert(0,'/tmp/cp')
import proto

def crop(path, box=None):
    a = proto.load(path)
    h, w, _ = a.shape
    if box is None:
        box = (int(w*0.10), int(h*0.10), int(w*0.55), int(h*0.55))
    x0,y0,x1,y1 = box
    return a[y0:y1, x0:x1]

def save(imgs, out):
    h = max(i.shape[0] for i in imgs)
    imgs = [np.pad(i, ((0,h-i.shape[0]),(0,0),(0,0)), constant_values=255) for i in imgs]
    gap = np.full((h, 12, 3), 60, dtype=np.int32)
    row = imgs[0]
    for i in imgs[1:]:
        row = np.concatenate([row, gap, i], axis=1)
    Image.fromarray(row.astype(np.uint8)).save(out)
    print(out, row.shape)

path = sys.argv[1]; out = sys.argv[2]
a = proto.load(path)
c = proto.current(a); v = proto.variant(a)
h,w,_ = a.shape
box = (int(w*0.12), int(h*0.12), int(w*0.52), int(h*0.52))
x0,y0,x1,y1 = box
def cut(z): return np.asarray(z)[y0:y1, x0:x1]
save([cut(a), cut(c), cut(v)], out)
Lo = proto.lum(a); faint = (Lo>=96)&(Lo<170)
for name, z in (('current',c),('variant',v)):
    Ln = proto.lum(z)
    wiped = (faint & (Ln>=240)).sum()/max(faint.sum(),1)*100
    darker = (faint & (Ln<96)).sum()/max(faint.sum(),1)*100
    print(f"{name}: faint marks wiped to white {wiped:.2f}%  pushed to ink {darker:.2f}%")
