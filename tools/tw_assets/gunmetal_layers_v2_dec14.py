"""DK KB2 chassis v2 (14 Dec 2026): metal objects lying ON a plain plate.
Layers (1240x719):
  tw_chassis_base(.webp/_dark)  plate only: plain light (or dark) background + 17 slot openings
  tw_chassis_rods(.webp/_dark)  RGBA: 17 typebars (full rods, hidden parts rebuilt) + Space shaft assembly, own soft shadows
  tw_chassis_top(.webp/_dark)   RGBA: every other metal part (caps, links, side levers), own soft shadows, drawn above rods
"""
import cv2, numpy as np, json

W, H = 1240, 719
OUT = '/home/user/workspace/dk2/app/src/main/res/drawable-xxhdpi/'
SHIFT = 10  # rows -> ROW_Y (182/312/444/575)

def fit(path, shift):
    im = cv2.imread(path).astype(np.float32)
    im = cv2.resize(im[:, 27:1645], (1240, 721), interpolation=cv2.INTER_AREA)
    out = np.empty((H, W, 3), np.float32)
    out[shift:] = im[:H - shift]
    out[:shift] = im[0:1]
    return out

mag = fit('magenta.png', SHIFT)
pho = fit('hires.png', 9)
M = np.array([250, 3, 251], np.float32)  # BGR magenta

# ---- alpha by chroma (metal is neutral grey)
s = (mag[..., 0] + mag[..., 2]) / 2 - mag[..., 1]
a = np.clip(1 - (s - 6) / (247 - 6 - 30), 0, 1)
a[s < 14] = 1
a = cv2.GaussianBlur(a, (0, 0), 0.5) * (a > 0.02)
a = np.where(a > 0.97, 1.0, a)
col = (mag - (1 - a[..., None]) * M) / np.maximum(a[..., None], 1e-3)
g = col.mean(axis=2, keepdims=True)
col = np.clip(g + (col - g) * 0.15, 0, 255)  # kill magenta spill, keep neutral gunmetal
# a tiny bit crisper
blur = cv2.GaussianBlur(col, (0, 0), 1.0)
col = np.clip(col + 0.35 * (col - blur), 0, 255)
metal = a > 0.5

# ---- typebars: rod band per bar
lum = col.mean(axis=2)
BAR = []
rows = list(range(110, 150))
for x0 in range(250, 990):
    pass
# find rod centers at y 110..150: runs of metal
prof = metal[110:150].mean(axis=0)
cand = np.where(prof > 0.9)[0]
runs = []
s0 = p = cand[0]
for x in cand[1:]:
    if x != p + 1:
        runs.append((s0, p)); s0 = x
    p = x
runs.append((s0, p))
runs = [r for r in runs if 250 < (r[0] + r[1]) / 2 < 990 and 6 <= r[1] - r[0] <= 22]
print('runs', len(runs), runs)
assert len(runs) == 17, runs
info = []
rods_a = np.zeros((H, W), np.float32); rods_c = np.zeros((H, W, 3), np.float32)
owned = np.zeros((H, W), bool)  # pixels taken out of top layer
for (l, r) in runs:
    bx = (l + r) // 2
    L, R = l - 1, r + 2
    # hook top: first metal row in band
    top = int(np.argmax(metal[:, L:R].any(axis=1)))
    # occlusion rows: run through bx wider than band (cap / joint / link on top)
    occl = np.zeros(H, bool); end = H
    for y in range(top, H):
        row = metal[y]
        if not row[bx]:
            if y > 100:
                end = y; break
            continue
        xl = bx
        while xl > 0 and row[xl - 1]: xl -= 1
        xr = bx
        while xr < W - 1 and row[xr + 1]: xr += 1
        occl[y] = (xl < L - 2) or (xr > R + 2)
        if y > 100 and not occl[y] and (abs((xl + xr) / 2 - (L + R - 1) / 2) > 2.0 or xr - xl < (R - L) - 6):
            end = y; break
        if y > 250 and occl[y] and occl[max(y - 1, 0)]:
            end = y + 6; break
    hook_bottom = top + 70
    # rod pixels (copy rows; rebuild occluded rows from last clean row)
    last = None
    for y in range(top, min(end, H)):
        if y < hook_bottom:
            seg = slice(bx - 12, bx + 22)
            rods_a[y, seg] = a[y, seg]; rods_c[y, seg] = col[y, seg]
            owned[y, seg] = True
            if not occl[y]: last = y
            continue
        if not occl[y]:
            rods_a[y, L:R] = a[y, L:R]; rods_c[y, L:R] = col[y, L:R]
            owned[y, L:R] |= True
            last = y
        else:
            src = last if last is not None else y
            rods_a[y, L:R] = a[src, L:R]; rods_c[y, L:R] = col[src, L:R]
    # rounded tip at the hidden end (if it slides out from under a cap it looks like a real rod end)
    e = min(end, H) - 1; hw = (R - L) / 2; cx = (L + R - 1) / 2
    for k in range(8):
        y = e - 7 + k
        f = np.sqrt(max(0.0, 1 - (k / 8) ** 2))
        xs_ = np.arange(L, R)
        keep = np.clip((hw * f + 0.5 - np.abs(xs_ - cx)), 0, 1)
        rods_a[y, L:R] *= keep
    owned[max(e - 9, 0):e + 1, L:R] = False
    info.append(dict(bx=int(bx), L=int(L), R=int(R), top=int(top), end=int(end)))
print(json.dumps(info))

# ---- Space shaft assembly -> rods layer (moves together)
SPR = dict(L=362, R=884, T=500, M=554, B=712)
sh = np.zeros((H, W), bool); sh[SPR['T']:SPR['B'], SPR['L']:SPR['R']] = True
sh &= ~owned
rods_a[sh] = a[sh]; rods_c[sh] = col[sh]; owned |= sh

top_a = np.where(owned, 0.0, a).astype(np.float32)
top_c = col

# ---- plate: plain background like the photo (smooth fit of photo background)
pl = cv2.cvtColor(pho.astype(np.uint8), cv2.COLOR_BGR2GRAY).astype(np.float32)
far = cv2.dilate((pl < 205).astype(np.uint8), np.ones((71, 71), np.uint8)) == 0
far[:, :] &= True
ys, xs = np.nonzero(far)
sel = np.random.default_rng(0).choice(len(ys), min(30000, len(ys)), replace=False)
ys, xs = ys[sel], xs[sel]
def feats(x, y):
    x = x / W; y = y / H
    return np.stack([np.ones_like(x), x, y, x * x, x * y, y * y], 1)
A = feats(xs.astype(np.float32), ys.astype(np.float32))
gy, gx = np.mgrid[0:H, 0:W].astype(np.float32)
F = feats(gx.ravel(), gy.ravel())
plate = np.zeros((H, W, 3), np.float32)
for c in range(3):
    coef, *_ = np.linalg.lstsq(A, pho[ys, xs, c], rcond=None)
    plate[..., c] = (F @ coef).reshape(H, W)
rng = np.random.default_rng(1)
plate += rng.normal(0, 0.6, (H, W, 1)).astype(np.float32)  # very fine paper-like grain, no banding

# slot openings (from the photo's dark slots), drawn as clean stadium holes with inner shadow
def slot_mask(dark_bgr, thr):
    l = cv2.cvtColor(dark_bgr.astype(np.uint8), cv2.COLOR_BGR2GRAY)
    return l < thr
dk = slot_mask(pho, 50)
slots = []
for d in info:
    bx = d['bx']
    sub = dk[8:110, bx - 16:bx + 26]
    yy, xx = np.nonzero(sub)
    x0, x1 = xx.min() + bx - 16, xx.max() + bx - 16
    y0, y1 = yy.min() + 8, yy.max() + 8
    slots.append((int(x0), int(y0), int(x1), 86))
print('slots', slots)
def draw_slots(img, inner, rim_hi, rim_lo):
    m = np.zeros((H, W), np.float32)
    for x0, y0, x1, y1 in slots:
        w = x1 - x0 + 1; r = w / 2
        cv2.rectangle(m, (x0, int(y0 + r)), (x1, y1 - int(r * 0.6)), 1, -1)
        cv2.ellipse(m, (int((x0 + x1) / 2), int(y0 + r)), (int(r), int(r)), 0, 180, 360, 1, -1)
        cv2.ellipse(m, (int((x0 + x1) / 2), int(y1 - r * 0.6)), (int(r), int(r * 0.6)), 0, 0, 180, 1, -1)
    big = cv2.GaussianBlur(m, (0, 0), 0.7)
    # inner: darker at top (depth)
    depth = np.clip((gy - 0) / 90, 0, 1)[..., None]
    hole = inner[None, None, :] * (0.75 + 0.5 * depth)
    out = img * (1 - big[..., None]) + hole * big[..., None]
    # rim: light lip under the hole, soft dark lip above
    lip_lo = np.clip(cv2.GaussianBlur(np.roll(m, 2, 0) - m, (0, 0), 1.0), 0, 1)
    lip_hi = np.clip(cv2.GaussianBlur(np.roll(m, -2, 0) - m, (0, 0), 1.2), 0, 1)
    out = out * (1 - lip_lo[..., None] * 0.6) + rim_hi[None, None, :] * lip_lo[..., None] * 0.6
    out = out * (1 - lip_hi[..., None] * 0.35) + rim_lo[None, None, :] * lip_hi[..., None] * 0.35
    return out
base_l = draw_slots(plate, np.array([14, 14, 16], np.float32), np.array([240, 238, 236], np.float32), np.array([120, 118, 118], np.float32))
DARK = np.array([33, 31, 30], np.float32)
plate_d = DARK[None, None, :] * (plate / plate.mean(axis=(0, 1), keepdims=True)) * 1.0
base_d = draw_slots(plate_d, np.array([6, 6, 7], np.float32), np.array([62, 60, 60], np.float32), np.array([8, 8, 8], np.float32))

# ---- soft shadows (objects lying on the plate, light from top-left)
def with_shadow(alpha, color, strength):
    s1 = cv2.GaussianBlur(np.roll(np.roll(alpha, 5, 0), 3, 1), (0, 0), 4.5) * 0.30 * strength
    s2 = cv2.GaussianBlur(np.roll(np.roll(alpha, 2, 0), 1, 1), (0, 0), 1.3) * 0.28 * strength
    sa = np.clip(1 - (1 - s1) * (1 - s2), 0, 0.85)
    sc = np.array([22, 18, 16], np.float32)
    out_a = alpha + sa * (1 - alpha)
    out_c = (color * alpha[..., None] + sc * (sa * (1 - alpha))[..., None]) / np.maximum(out_a[..., None], 1e-4)
    return out_a, out_c

def save(name, bgr, al=None):
    bgr = np.clip(bgr, 0, 255).astype(np.uint8)
    if al is not None:
        a8 = np.clip(al * 255 + 0.5, 0, 255).astype(np.uint8)
        bgra = np.dstack([bgr, a8]); bgra[a8 == 0, :3] = 0
        cv2.imwrite(OUT + name, bgra, [cv2.IMWRITE_WEBP_QUALITY, 95])
    else:
        cv2.imwrite(OUT + name, bgr, [cv2.IMWRITE_WEBP_QUALITY, 92])

GAIN = 1.32
for sfx, base, gain, st in [('', base_l, 1.0, 1.0), ('_dark', base_d, GAIN, 1.9)]:
    rc = np.clip(rods_c * gain + (8 if gain > 1 else 0), 0, 255)
    tc = np.clip(top_c * gain + (8 if gain > 1 else 0), 0, 255)
    ra, rcc = with_shadow(rods_a, rc, st)
    ta, tcc = with_shadow(top_a, tc, st)
    save(f'tw_chassis_base{sfx}.webp', base)
    save(f'tw_chassis_rods{sfx}.webp', rcc, ra)
    save(f'tw_chassis_top{sfx}.webp', tcc, ta)
json.dump(dict(info=info, spr=SPR, slots=slots), open('layout2.json', 'w'))
