import sys, numpy as np
sys.path.insert(0,'/tmp/cp')
import proto, confident
from PIL import Image

def save(imgs, out):
    h = max(i.shape[0] for i in imgs)
    imgs = [np.pad(i, ((0,h-i.shape[0]),(0,0),(0,0)), constant_values=255) for i in imgs]
    gap = np.full((h, 10, 3), 70)
    row = imgs[0]
    for i in imgs[1:]: row = np.concatenate([row, gap, i], axis=1)
    Image.fromarray(row.astype(np.uint8)).save(out)
    print(out, row.shape)

path, out = sys.argv[1], sys.argv[2]
a = proto.load(path)
sh = proto.current(a)
cl = confident.classify(a)[0]
h, w, _ = a.shape
x0, y0, x1, y1 = int(w*0.08), int(h*0.28), int(w*0.60), int(h*0.44)
cut = lambda z: np.asarray(z)[y0:y1, x0:x1]
save([cut(a), cut(sh), cut(cl)], out)
