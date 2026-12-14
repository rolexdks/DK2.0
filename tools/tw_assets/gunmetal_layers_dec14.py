"""New gunmetal chassis -> tw_chassis_base(.webp), tw_chassis_rods(.webp) + dark versions (1240x719)."""
import cv2, numpy as np

W, H = 1240, 719
BAR_X = [268, 312, 355, 399, 444, 487, 532, 574, 616, 657, 699, 743, 787, 832, 873, 918, 961]
BAR_HALF, BAR_TOP, BAR_BOTTOM = 18, 14, 352
SPR_L, SPR_R, SPR_TOP, SPR_BOTTOM = 362, 884, 500, 712
OUT = '/home/user/workspace/dk2/app/src/main/res/drawable-xxhdpi/'

img = cv2.imread('chassis_light.png').astype(np.float32)  # BGR
lum = cv2.cvtColor(img.astype(np.uint8), cv2.COLOR_BGR2GRAY).astype(np.float32)

# --- clean background (smooth fit on pixels far from metal / shadows)
metal = (lum < 165).astype(np.uint8)
far = cv2.dilate(metal, np.ones((61, 61), np.uint8)) == 0
ys, xs = np.nonzero(far)
sel = np.random.default_rng(0).choice(len(ys), min(40000, len(ys)), replace=False)
ys, xs = ys[sel], xs[sel]
def feats(x, y):
    x = x / W; y = y / H
    return np.stack([np.ones_like(x), x, y, x * x, x * y, y * y, x ** 3, y ** 3, x * x * y, x * y * y], 1)
A = feats(xs.astype(np.float32), ys.astype(np.float32))
gy, gx = np.mgrid[0:H, 0:W].astype(np.float32)
F = feats(gx.ravel(), gy.ravel())
clean = np.zeros_like(img)
for c in range(3):
    coef, *_ = np.linalg.lstsq(A, img[ys, xs, c], rcond=None)
    clean[..., c] = (F @ coef).reshape(H, W)
clean_l = cv2.cvtColor(np.clip(clean, 0, 255).astype(np.uint8), cv2.COLOR_BGR2GRAY).astype(np.float32)

# --- regions that move
region = np.zeros((H, W), bool)
for bx in BAR_X:
    region[BAR_TOP:BAR_BOTTOM, bx - BAR_HALF:bx + BAR_HALF] = True
region[SPR_TOP:SPR_BOTTOM, SPR_L:SPR_R] = True

# --- slot interiors (stay in base, dark). dark pixels near top of each bar
slot = np.zeros((H, W), np.uint8)
dark = (lum < 55).astype(np.uint8)
for bx in BAR_X:
    sub = np.zeros_like(slot)
    sub[10:100, bx - 14:bx + 24] = dark[10:100, bx - 14:bx + 24]
    pts = cv2.findNonZero(sub)
    if pts is not None:
        hull = cv2.convexHull(pts)
        cv2.fillConvexPoly(slot, hull, 1)
# slot hull also covers the hook part that crosses it -> slot pixels under hook need dark fill
slot = slot.astype(bool)
slot_col = np.median(img[slot & (lum < 45)], axis=0)

# --- alpha for rods layer: metal opaque, shadows as black w/ alpha
ratio = np.clip(lum / np.maximum(clean_l, 1), 0, 1)
core = cv2.morphologyEx((lum < 112).astype(np.uint8), cv2.MORPH_CLOSE, np.ones((5, 5), np.uint8))
hc = cv2.morphologyEx(core, cv2.MORPH_CLOSE, np.ones((9, 9), np.uint8))
n, lab, st, _ = cv2.connectedComponentsWithStats((1 - hc).astype(np.uint8), connectivity=4)
br = img[..., 0] - img[..., 2]
sums = np.bincount(lab.ravel(), weights=br.ravel(), minlength=n)
lsum = np.bincount(lab.ravel(), weights=lum.ravel(), minlength=n)
cnt = np.maximum(np.bincount(lab.ravel(), minlength=n), 1)
mbr, ml = sums / cnt, lsum / cnt
border = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]])))
fill = [i for i in range(1, n) if i not in border and st[i, cv2.CC_STAT_AREA] < 2500 and mbr[i] < 2.5]
is_metal = (core > 0) | np.isin(lab, fill) | ((hc > 0) & (lum < 140))
cs = cv2.HoughCircles(cv2.medianBlur(lum.astype(np.uint8), 5), cv2.HOUGH_GRADIENT, 1, 28, param1=80, param2=26, minRadius=12, maxRadius=30)
cm = np.zeros((H, W), np.uint8)
for x, y, r in np.round(cs[0]).astype(int):
    cv2.circle(cm, (x, y), r + 1, 1, -1)
print('caps', len(cs[0]))
is_metal = is_metal | (cm > 0)
msoft = cv2.GaussianBlur(is_metal.astype(np.float32), (0, 0), 0.8)
alpha = np.where(is_metal, 1.0, 1.0 - ratio)
rgb = np.where(is_metal[..., None], img, 0.0)
# inside slot: only the hook (brighter than slot interior) belongs to rods
in_slot_metal = slot & (lum >= 50)
alpha = np.where(slot, np.where(in_slot_metal, np.clip((lum - 40) / 30, 0, 1), 0.0), alpha)
rgb = np.where(slot[..., None], img, rgb)
alpha = np.where(region, alpha, 0.0)

base = img.copy()
base_fill = np.where(slot[..., None], slot_col[None, None, :], clean)
base[region] = base_fill[region]

# check: composite == original
comp = base * (1 - alpha[..., None]) + rgb * alpha[..., None]
err = np.abs(comp - img)[region].mean()
print('composite err in region', err)

def save(name, bgr, a=None):
    bgr = np.clip(bgr, 0, 255).astype(np.uint8)
    if a is not None:
        bgra = np.dstack([bgr, np.clip(a * 255, 0, 255).astype(np.uint8)])
        bgra[bgra[..., 3] == 0, :3] = 0
        cv2.imwrite(OUT + name, bgra, [cv2.IMWRITE_WEBP_QUALITY, 92])
    else:
        cv2.imwrite(OUT + name, bgr, [cv2.IMWRITE_WEBP_QUALITY, 90])

save('tw_chassis_base.webp', base)
save('tw_chassis_rods.webp', rgb, alpha)

# --- dark: background -> near-black (keeps shadows), metal brighter gunmetal
DARK_BG = np.array([30, 30, 33], np.float32)  # BGR
GAIN = 1.45
def to_dark(x, xl):
    r = np.clip(xl / np.maximum(clean_l, 1), 0, 1)[..., None]
    bg = DARK_BG[None, None, :] * (0.55 + 0.45 * r)
    m = np.clip(x * GAIN + 10, 0, 255)
    t = msoft[..., None]
    return bg * (1 - t) + m * t
full_dark = to_dark(img, lum)
slot_dark = np.array([8, 8, 9], np.float32)
full_dark[slot & (lum < 50)] = slot_dark
base_d = full_dark.copy()
fill_d = np.where(slot[..., None], slot_dark[None, None, :], DARK_BG[None, None, :])
base_d[region] = fill_d[region]
rgb_d = np.clip(np.where(is_metal[..., None] | slot[..., None], img * GAIN + 10, 0), 0, 255)
alpha_d = np.where(region, np.where(slot, alpha, np.where(is_metal, 1.0, (1 - ratio) * 0.6)), 0.0)
save('tw_chassis_base_dark.webp', base_d)
save('tw_chassis_rods_dark.webp', rgb_d, alpha_d)

for n in ['tw_chassis_base.webp', 'tw_chassis_base_dark.webp']:
    print(n, cv2.imread(OUT + n).shape)
cv2.imwrite('prev_base.png', np.clip(base, 0, 255).astype(np.uint8))
cv2.imwrite('prev_comp_dark.png', np.clip(base_d * (1 - alpha_d[..., None]) + rgb_d * alpha_d[..., None], 0, 255).astype(np.uint8))
