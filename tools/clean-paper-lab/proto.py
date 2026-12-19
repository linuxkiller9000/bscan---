import numpy as np, sys
from PIL import Image

def load(path, maxw=1400):
    im = Image.open(path).convert('RGB')
    if im.width > maxw:
        im = im.resize((maxw, int(im.height*maxw/im.width)), Image.LANCZOS)
    return np.asarray(im).astype(np.int32)

def lum(a):
    a = np.asarray(a)
    return (a[...,0]*77 + a[...,1]*150 + a[...,2]*29)//256

def paper_tiles(a):
    h, w, _ = a.shape
    cols = max(1, min(32, w//16)); rows = max(1, min(32, h//16))
    L = lum(a)
    tw, th = w/cols, h/rows
    pr = np.full((rows, cols), 255.0); pg = pr.copy(); pb = pr.copy()
    for ty in range(rows):
        y0, y1 = int(ty*th), min(h, int((ty+1)*th))
        for tx in range(cols):
            x0, x1 = int(tx*tw), min(w, int((tx+1)*tw))
            t = L[y0:y1, x0:x1]
            if t.size == 0: continue
            target = np.percentile(t, 90)
            m = t >= target-6
            if m.any():
                pr[ty,tx] = a[y0:y1, x0:x1][...,0][m].mean()
                pg[ty,tx] = a[y0:y1, x0:x1][...,1][m].mean()
                pb[ty,tx] = a[y0:y1, x0:x1][...,2][m].mean()
    return pr, pg, pb, cols, rows

def bilinear(arr, cols, rows, h, w):
    fx = ((np.arange(w)+0.5)/w)*cols - 0.5
    fy = ((np.arange(h)+0.5)/h)*rows - 0.5
    x0 = np.floor(fx).astype(int); y0 = np.floor(fy).astype(int)
    tx = np.clip(fx-x0, 0, 1)[None,:]; ty = np.clip(fy-y0, 0, 1)[:,None]
    xc0 = np.clip(x0,0,cols-1); xc1 = np.clip(x0+1,0,cols-1)
    yc0 = np.clip(y0,0,rows-1); yc1 = np.clip(y0+1,0,rows-1)
    top = arr[yc0][:,xc0]*(1-tx) + arr[yc0][:,xc1]*tx
    bot = arr[yc1][:,xc0]*(1-tx) + arr[yc1][:,xc1]*tx
    return np.clip(top*(1-ty)+bot*ty, 1, 255)

def current(a, LO=0.55, HI=0.95, FLOOR=0.995, EXCESS=12, FLOOR_LUM=110, FULL_LUM=170, strength=1.0):
    h, w, _ = a.shape
    pr, pg, pb, cols, rows = paper_tiles(a)
    P = [bilinear(x, cols, rows, h, w) for x in (pr, pg, pb)]
    R, G, B = a[...,0], a[...,1], a[...,2]
    L = lum(a).astype(float)
    paperLum = (P[0]*77 + P[1]*150 + P[2]*29)/256.0
    ramp = np.clip((paperLum-FLOOR_LUM)/(FULL_LUM-FLOOR_LUM), 0, 1)
    local = strength*ramp
    ratio = L/np.maximum(paperLum, 1)
    t = np.clip((ratio-LO)/(HI-LO), 0, 1)
    stretched = t*255.0
    mixed = L + (stretched-L)*local
    lifted = np.where(ratio >= FLOOR, 255.0, mixed)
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

def variant(a, LO=0.45, HI=0.93, DEAD=0.955, EXCESS=12, FLOOR_LUM=110, FULL_LUM=170, strength=1.0):
    """Same paper estimate; a curve that does not amplify paper noise: dead zone to white, gentler window."""
    h, w, _ = a.shape
    pr, pg, pb, cols, rows = paper_tiles(a)
    P = [bilinear(x, cols, rows, h, w) for x in (pr, pg, pb)]
    R, G, B = a[...,0], a[...,1], a[...,2]
    L = lum(a).astype(float)
    paperLum = (P[0]*77 + P[1]*150 + P[2]*29)/256.0
    ramp = np.clip((paperLum-FLOOR_LUM)/(FULL_LUM-FLOOR_LUM), 0, 1)
    local = strength*ramp
    ratio = L/np.maximum(paperLum, 1)
    t = np.clip((ratio-LO)/(HI-LO), 0, 1)
    # smoothstep, so a pixel just below the paper level is not thrown to mid-grey
    t = t*t*(3-2*t)
    stretched = t*255.0
    mixed = L + (stretched-L)*local
    lifted = np.where(ratio >= DEAD, 255.0, mixed)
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

def metrics(orig, out):
    Lo, Ln = lum(orig), lum(out)
    paper = Lo >= 190
    ink = Ln < 96
    ghost = paper & (Ln >= 96) & (Ln < 240)
    return dict(ink=ink.mean()*100, ghost_of_paper=ghost.sum()/max(paper.sum(),1)*100,
                paper_white=((paper) & (Ln >= 240)).sum()/max(paper.sum(),1)*100)

if __name__ == '__main__':
    files = sys.argv[1:]
    print(f"{'photo':22s} {'orig ink%':>9s} {'cur ink%':>9s} {'var ink%':>9s} | {'cur ghost%':>10s} {'var ghost%':>10s} | {'cur white%':>10s} {'var white%':>10s}")
    tot = np.zeros(6)
    for f in files:
        a = load(f)
        c = current(a); v = variant(a)
        m0, mc, mv = metrics(a,a), metrics(a,c), metrics(a,v)
        tot += [mc['ink']-m0['ink'], mv['ink']-m0['ink'], mc['ghost_of_paper'], mv['ghost_of_paper'], mc['paper_white'], mv['paper_white']]
        print(f"{f.split('/')[-1]:22s} {m0['ink']:9.2f} {mc['ink']:9.2f} {mv['ink']:9.2f} | {mc['ghost_of_paper']:10.2f} {mv['ghost_of_paper']:10.2f} | {mc['paper_white']:10.2f} {mv['paper_white']:10.2f}")
    n=len(files)
    print(f"{'mean':22s} {'':9s} {'+%.2f'%(tot[0]/n):>9s} {'+%.2f'%(tot[1]/n):>9s} | {tot[2]/n:10.2f} {tot[3]/n:10.2f} | {tot[4]/n:10.2f} {tot[5]/n:10.2f}")
