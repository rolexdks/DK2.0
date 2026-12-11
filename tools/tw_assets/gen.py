#!/usr/bin/env python3
"""
DK Typewriter keyboard - cream/ivory skin assets (Dec 2026).

Generates the small WebP pieces that TwArt.kt stitches together at run time
(9-slice / 3-slice), so the keyboard stays sharp at every Resize size and the
APK grows only ~150 KB. Letters, icons, shadows and animation are drawn in code.

Run:  python3 tools/tw_assets/gen.py   (needs numpy, scipy, Pillow)
Out:  app/src/main/assets/kb/tw/*.webp
"""
import os
import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "assets", "kb", "tw")
SS = 3  # supersampling
rng = np.random.default_rng(91226)


def save(name, rgba, size=None, q=88):
    """rgba float array HxWx4 (0..1) at SS scale -> downsample -> webp"""
    a = np.clip(rgba, 0, 1)
    # premultiply for correct downsampling
    pm = a.copy()
    pm[..., :3] *= pm[..., 3:4]
    h, w = a.shape[:2]
    img = Image.fromarray((pm * 255 + 0.5).astype(np.uint8), "RGBA")
    tw, th = size or (w // SS, h // SS)
    img = img.resize((tw, th), Image.LANCZOS)
    arr = np.asarray(img).astype(np.float32) / 255
    al = arr[..., 3:4]
    rgb = np.where(al > 1e-4, arr[..., :3] / np.maximum(al, 1e-4), 0)
    out = np.concatenate([np.clip(rgb, 0, 1), al], -1)
    Image.fromarray((out * 255 + 0.5).astype(np.uint8), "RGBA").save(os.path.join(OUT, name), "WEBP", quality=q, method=6)
    Image.fromarray((out * 255 + 0.5).astype(np.uint8), "RGBA").save(os.path.join("/tmp/twprev", name.replace(".webp", ".png")))


def smoothstep(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def chrome_env(ny, streak=None):
    """polished aluminium / nickel reflection by normal y (-1 = facing up, +1 = facing down)"""
    pts = [(-1.0, 1.00), (-0.55, 0.97), (-0.30, 0.86), (-0.08, 0.70), (0.05, 0.52), (0.18, 0.30),
           (0.32, 0.24), (0.50, 0.40), (0.72, 0.58), (1.0, 0.70)]
    xs = np.array([p[0] for p in pts]); ys = np.array([p[1] for p in pts])
    v = np.interp(ny, xs, ys)
    if streak is not None:
        v = v + streak
    return v


def metal_rgb(v, warm=0.0):
    """grey value -> slightly cool aluminium colour (warm>0 = nickel/brass hint)"""
    v = np.clip(v, 0, 1.05)
    r = v * (0.97 + 0.04 * warm)
    g = v * (0.98 + 0.01 * warm)
    b = v * (1.00 - 0.05 * warm)
    return np.stack([r, g, b], -1)


def grid(w, h):
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    return x + 0.5, y + 0.5


def aa(d, px=1.0):
    """signed distance (negative inside) -> coverage"""
    return np.clip(0.5 - d / px, 0, 1)


CREAM = np.array([0.965, 0.945, 0.885])
CREAM_FACE = np.array([0.975, 0.958, 0.905])


# ------------------------------------------------------------------ keys (round)
R_RING_IN = 0.835   # face radius / outer radius
def key_round():
    S = 256 * SS
    x, y = grid(S, S)
    c = S / 2
    dx, dy = (x - c) / c, (y - c) / c
    r = np.sqrt(dx * dx + dy * dy)
    th = np.arctan2(dy, dx)
    px = 1.0 / c

    # ---- ring (torus cross-section between R_RING_IN and 1)
    ri, ro = R_RING_IN, 0.985
    u = (r - (ri + ro) / 2) / ((ro - ri) / 2)          # -1 inner .. 1 outer
    uc = np.clip(u, -1, 1)
    # flattened torus profile: mostly flat top with rolled edges
    prof = np.sign(uc) * np.clip(np.abs(uc) ** 1.6, 0, 1)
    nz = np.sqrt(np.clip(1 - prof ** 2, 0, 1))
    ny = np.sin(th) * prof * 0.95 - 0.10 * nz          # tilt a bit to the light
    streak = 0.06 * np.sin(th * 9 + 1.3) * (1 - np.abs(uc)) + 0.04 * np.sin(th * 23)
    v = chrome_env(ny, streak)
    # sharp white highlight on the upper part, darker lower part
    up = smoothstep(0.1, -0.9, np.sin(th))
    v = v + 0.22 * up * np.exp(-((uc + 0.15) / 0.35) ** 2)
    v = v - 0.18 * smoothstep(0.2, 0.95, np.sin(th)) * (1 - np.abs(uc) * 0.3)
    ring_rgb = metal_rgb(v, 0.25)
    # thin dark lines on outer and inner edge
    line_o = np.exp(-((r - ro + 0.012) / 0.011) ** 2)
    line_i = np.exp(-((r - ri - 0.006) / 0.010) ** 2)
    ring_rgb = ring_rgb * (1 - 0.75 * line_o[..., None]) * (1 - 0.7 * line_i[..., None])
    ring_a = aa((r - ro) / px, 1.2) * aa((ri - r) / px, 1.0)
    ring = np.concatenate([ring_rgb, ring_a[..., None]], -1)
    save("key_ring.webp", ring)

    # ---- face (slightly domed cream, with rim shadow at the top under the ring lip)
    fr = ri + 0.004
    q = r / fr
    nz = np.sqrt(np.clip(1 - (q * 0.55) ** 2, 0, 1))
    nx, nyf = dx / fr * 0.55, dy / fr * 0.55
    L = np.array([-0.25, -0.55, 0.80]); L = L / np.linalg.norm(L)
    lam = np.clip(nx * L[0] + nyf * L[1] + nz * L[2], 0, 1)
    shade = 0.80 + 0.22 * lam
    # ambient occlusion at the rim (stronger at top: ring lip casts onto face)
    rim = smoothstep(0.78, 1.0, q)
    shade *= 1 - 0.20 * rim * (0.55 + 0.45 * smoothstep(0.4, -0.9, np.sin(th)))
    # glossy soft highlight upper-left
    hl = np.exp(-(((dx + 0.22) / 0.42) ** 2 + ((dy + 0.38) / 0.26) ** 2))
    col = CREAM_FACE[None, None, :] * shade[..., None] + 0.10 * hl[..., None]
    # very fine ivory grain
    n = gaussian_filter(rng.standard_normal((S, S)), 1.5 * SS) * 0.012
    col = col + n[..., None]
    face_a = aa((r - fr) / px, 1.0)
    save("key_face.webp", np.concatenate([col, face_a[..., None]], -1))

    # ---- base: side wall of the raised key (cylinder swept downward) - drawn under ring
    WALL = 0.16   # wall height / radius
    H = int(S * (1 + WALL / 2))
    x, y = grid(S, H)
    dx = (x - c) / c
    dyt = (y - c) / c
    cyl = np.clip(dyt, 0, WALL)
    d2 = np.sqrt(dx ** 2 + (dyt - cyl) ** 2)
    a = aa((d2 - 0.99) / px, 1.2)
    # cylinder side shading (horizontal), darker toward bottom
    sx = np.clip(dx, -1, 1)
    v = 0.30 + 0.40 * np.exp(-((sx + 0.25) / 0.45) ** 2) - 0.12 * np.abs(sx) ** 3
    v = v * (0.92 - 0.25 * smoothstep(0, WALL, cyl))
    rgb = metal_rgb(v, 0.3)
    # thin bright lip right under the ring
    lip = np.exp(-((dyt - np.sqrt(np.clip(1 - dx ** 2, 0, 1)) - 0.03) / 0.02) ** 2) * (dyt > 0)
    rgb = rgb + 0.15 * lip[..., None]
    save("key_base.webp", np.concatenate([rgb, a[..., None]], -1))


# ------------------------------------------------------------------ pills (3-slice: caps = h/2 each)
def pill(name, face_col=None, red=False, base=False, ring_only=False):
    Hh = 160 * SS
    W = Hh * 3
    x, y = grid(W, Hh)
    c = Hh / 2
    px = 1.0 / c
    # distance to the capsule centre line (in units of half-height)
    xl, xr = c, W - c
    qx = np.clip(x, xl, xr)
    dx = (x - qx) / c
    dy = (y - c) / c
    r = np.sqrt(dx ** 2 + dy ** 2)
    th = np.arctan2(dy, dx)
    # for the straight middle, direction is pure vertical
    ry = np.where(np.abs(dx) < 1e-6, np.sign(dy), np.sin(th))
    if base:
        WALL = 0.18
        Hb = int(Hh * (1 + WALL / 2))
        x, y = grid(W, Hb)
        qx = np.clip(x, xl, xr)
        dx = (x - qx) / c
        dyt = (y - c) / c
        cyl = np.clip(dyt, 0, WALL)
        d2 = np.sqrt(dx ** 2 + (dyt - cyl) ** 2)
        a = aa((d2 - 0.99) / px, 1.2)
        v = 0.34 - 0.06 * np.abs(np.clip(dx, -1, 1))
        v = v * (0.95 - 0.30 * smoothstep(0, WALL, cyl))
        rgb = metal_rgb(v, 0.3)
        save(name, np.concatenate([rgb, a[..., None]], -1), size=(W // SS, Hb // SS))
        return
    ri, ro = 0.80, 0.985
    if not ring_only:
        fr = ri + 0.004
        q = r / fr
        # face: flat-ish pill with soft cylindrical dome (vertical), rim AO
        ny = np.clip(dy / fr, -1, 1)
        lam = 0.86 + 0.16 * (1 - (ny + 0.35) ** 2 * 0.6)
        rim = smoothstep(0.80, 1.0, q)
        lam *= 1 - 0.20 * rim * (0.5 + 0.5 * smoothstep(0.4, -0.9, ry))
        if red:
            base_c = np.array([0.86, 0.07, 0.09])
            col = base_c[None, None, :] * (0.55 + 0.55 * lam[..., None])
            # glassy highlight band on top + inner glow at bottom
            hl = smoothstep(0.05, -0.75, dy) * smoothstep(-0.98, -0.6, dy) * smoothstep(0.98, 0.5, np.abs(dx) + 0.0)
            col = col + 0.42 * hl[..., None] * np.array([1.0, 0.75, 0.75])[None, None, :]
            glow = np.exp(-((dy - 0.55) / 0.22) ** 2) * (q < 1)
            col = col + 0.12 * glow[..., None] * np.array([1, 0.4, 0.35])[None, None, :]
        else:
            col = (face_col if face_col is not None else CREAM_FACE)[None, None, :] * lam[..., None]
            hl = np.exp(-(((dy + 0.45) / 0.28) ** 2)) * smoothstep(1.0, 0.3, np.abs(dx))
            col = col + 0.07 * hl[..., None]
            n = gaussian_filter(rng.standard_normal(col.shape[:2]), 1.5 * SS) * 0.010
            col = col + n[..., None]
        a = aa((r - fr) / px, 1.0)
        save(name, np.concatenate([col, a[..., None]], -1))
        return
    # ring
    u = (r - (ri + ro) / 2) / ((ro - ri) / 2)
    uc = np.clip(u, -1, 1)
    prof = np.sign(uc) * np.abs(uc) ** 1.6
    nz = np.sqrt(np.clip(1 - prof ** 2, 0, 1))
    ny = ry * prof * 0.95 - 0.10 * nz
    v = chrome_env(ny, 0.04 * np.sin(x / (Hh * 0.09)) * (1 - np.abs(uc)))
    up = smoothstep(0.1, -0.9, ry)
    v = v + 0.22 * up * np.exp(-((uc + 0.15) / 0.35) ** 2)
    v = v - 0.18 * smoothstep(0.2, 0.95, ry)
    rgb = metal_rgb(v, 0.25)
    line_o = np.exp(-((r - ro + 0.012) / 0.012) ** 2)
    line_i = np.exp(-((r - ri - 0.006) / 0.011) ** 2)
    rgb = rgb * (1 - 0.75 * line_o[..., None]) * (1 - 0.7 * line_i[..., None])
    a = aa((r - ro) / px, 1.2) * aa((ri - r) / px, 1.0)
    save(name, np.concatenate([rgb, a[..., None]], -1))


# ------------------------------------------------------------------ typebar (vertical 3-slice)
def typebar():
    W = 40 * SS
    H = 400 * SS
    x, y = grid(W, H)
    cx = W / 2
    bw = W * 0.30          # bar half... full width = 0.6W? keep bar narrow
    half = W * 0.17
    # flat bar with beveled edges
    u = (x - cx) / half
    bar_a = aa((np.abs(x - cx) - half), 1.0 * SS)
    v = 0.62 + 0.30 * np.exp(-((u + 0.25) / 0.45) ** 2) - 0.30 * smoothstep(0.55, 1.0, u) - 0.12 * smoothstep(-0.55, -1.0, u)
    # soft gloss top -> bottom
    yy = y / H
    v = v * (1.02 - 0.12 * yy)
    rgb = metal_rgb(v, 0.1)
    a = bar_a.copy()
    # top collar: clamp around the rod (y 0..60)
    ct, cb = 6 * SS, 58 * SS
    ch = W * 0.46
    in_c = (y > ct) & (y < cb)
    cu = (x - cx) / ch
    cy_ = (y - (ct + cb) / 2) / ((cb - ct) / 2)
    ca = aa(np.abs(x - cx) - ch, SS) * aa(np.abs(y - (ct + cb) / 2) - (cb - ct) / 2, SS)
    # collar is a short cylinder (horizontal axis) -> shade by y
    cv = chrome_env(np.clip(cy_, -1, 1) * 0.95 - 0.05) - 0.18 * np.abs(cu) ** 4
    crgb = metal_rgb(cv, 0.2)
    # dark seam lines
    seam = np.exp(-((np.abs(cy_) - 0.92) / 0.06) ** 2)
    crgb = crgb * (1 - 0.6 * seam[..., None])
    rgb = np.where(ca[..., None] > 0, crgb * ca[..., None] + rgb * (1 - ca[..., None]), rgb)
    a = np.maximum(a, ca)
    # bottom knuckle: round joint (y H-70 .. H)
    ky = H - 34 * SS
    kr = W * 0.42
    d = np.sqrt((x - cx) ** 2 + (y - ky) ** 2)
    ka = aa(d - kr, SS)
    kdx, kdy = (x - cx) / kr, (y - ky) / kr
    knz = np.sqrt(np.clip(1 - kdx ** 2 - kdy ** 2, 0, 1))
    kv = chrome_env(kdy * 0.9 - 0.15 * knz) + 0.25 * np.exp(-(((kdx + 0.3) / 0.3) ** 2 + ((kdy + 0.4) / 0.25) ** 2))
    krgb = metal_rgb(kv, 0.2)
    ring = np.exp(-((d / kr - 0.92) / 0.07) ** 2)
    krgb = krgb * (1 - 0.55 * ring[..., None])
    pin = np.exp(-((d / kr) / 0.22) ** 2)
    krgb = krgb * (1 - 0.35 * pin[..., None])
    rgb = np.where(ka[..., None] > 0, krgb * ka[..., None] + rgb * (1 - ka[..., None]), rgb)
    a = np.maximum(a, ka)
    # stop the plain bar under the knuckle bottom
    a = np.where(y > ky, np.maximum(ka, 0), a)
    save("typebar.webp", np.concatenate([rgb, a[..., None]], -1))


# ------------------------------------------------------------------ rod (horizontal 3-slice), screw
def rod():
    H = 40 * SS
    W = 320 * SS
    x, y = grid(W, H)
    cy = H / 2
    half = H * 0.42
    u = (y - cy) / half
    end = H * 0.5
    # rounded ends
    qx = np.clip(x, end, W - end)
    d = np.sqrt(((x - qx) * 0.9) ** 2 + (y - cy) ** 2)
    a = aa(d - half, SS)
    uc = np.clip(u, -1, 1)
    # bright white band along top, mid-grey middle, dark lower edge
    streak = 0.05 * np.sin(x / (W * 0.013) + 0.7 * np.sin(x / (W * 0.07))) * (1 - uc ** 2)
    streak += gaussian_filter(rng.standard_normal((H, W)), (0.4 * SS, 12 * SS)) * 0.35
    v = chrome_env(uc * 0.98, streak)
    v = v + 0.25 * np.exp(-((uc + 0.48) / 0.13) ** 2)
    v = v - 0.10 * smoothstep(0.6, 1.0, uc)
    rgb = metal_rgb(v, 0.05)
    edge = np.exp(-((np.abs(uc) - 0.97) / 0.05) ** 2)
    rgb = rgb * (1 - 0.5 * edge[..., None])
    save("rod.webp", np.concatenate([rgb, a[..., None]], -1))


def screw():
    S = 96 * SS
    x, y = grid(S, S)
    c = S / 2
    dx, dy = (x - c) / c, (y - c) / c
    r = np.sqrt(dx ** 2 + dy ** 2)
    a = aa((r - 0.96) * c, SS)
    nz = np.sqrt(np.clip(1 - (r * 0.75) ** 2, 0, 1))
    v = chrome_env(dy * 0.75 - 0.2 * nz)
    v = v + 0.30 * np.exp(-(((dx + 0.3) / 0.35) ** 2 + ((dy + 0.45) / 0.25) ** 2))
    rim = np.exp(-((r - 0.9) / 0.06) ** 2)
    v = v * (1 - 0.45 * rim)
    rgb = metal_rgb(v, 0.15)
    # slot (slightly tilted)
    ang = np.deg2rad(-8)
    sx = dx * np.cos(ang) + dy * np.sin(ang)
    sy = -dx * np.sin(ang) + dy * np.cos(ang)
    slot = aa((np.abs(sy) - 0.09) * c, SS) * aa((np.abs(sx) - 0.72) * c, SS)
    slot_rgb = metal_rgb(0.16 + 0.25 * smoothstep(-0.09, 0.09, sy), 0.1)
    rgb = rgb * (1 - slot[..., None]) + slot_rgb * slot[..., None]
    save("screw.webp", np.concatenate([rgb, a[..., None]], -1))


def roller():
    """small bracket + spool roller under the spacebar (W 64 x H 76)"""
    W, H = 64 * SS, 76 * SS
    x, y = grid(W, H)
    cx = W / 2
    rgb = np.zeros((H, W, 3)); a = np.zeros((H, W))

    def put(mask, col):
        nonlocal rgb, a
        rgb = rgb * (1 - mask[..., None]) + col * mask[..., None]
        a = np.maximum(a, mask)

    # mounting plate (top)
    pt, pb, pw = 0, 16 * SS, W * 0.30
    m = aa(np.abs(x - cx) - pw, SS) * aa(np.abs(y - (pt + pb) / 2) - (pb - pt) / 2, SS)
    u = (y - (pt + pb) / 2) / ((pb - pt) / 2)
    put(m, metal_rgb(chrome_env(np.clip(u, -1, 1) * 0.9) * 0.9 - 0.1 * np.abs((x - cx) / pw) ** 4, 0.2))
    # stem
    sw = W * 0.10
    m = aa(np.abs(x - cx) - sw, SS) * aa(np.abs(y - 24 * SS) - 10 * SS, SS)
    su = (x - cx) / sw
    put(m, metal_rgb(0.55 + 0.35 * np.exp(-((su + 0.3) / 0.5) ** 2) - 0.25 * smoothstep(0.4, 1, su), 0.1))
    # spool roller: horizontal axis cylinder with ridges
    rt, rb = 30 * SS, 74 * SS
    rw = W * 0.42
    yy = (y - (rt + rb) / 2) / ((rb - rt) / 2)
    xx = (x - cx) / rw
    m = aa(np.abs(x - cx) - rw, SS) * aa(np.abs(y - (rt + rb) / 2) - (rb - rt) / 2, SS)
    # cylinder along vertical axis? (photo: spool seen from front, vertical axis) -> shade by x
    v = chrome_env(np.clip(xx, -1, 1) * 0.6 - 0.25) + 0.25 * np.exp(-((xx + 0.35) / 0.25) ** 2) - 0.35 * smoothstep(0.5, 1, np.abs(xx))
    ridges = 0.5 + 0.5 * np.cos(yy * np.pi * 3.5)
    v = v * (0.75 + 0.25 * ridges)
    groove = np.exp(-((np.abs(yy) - 0.45) / 0.06) ** 2) + np.exp(-((yy) / 0.05) ** 2)
    v = v * (1 - 0.5 * groove)
    # flanges a bit wider at the ends
    put(m, metal_rgb(v, 0.15))
    save("roller.webp", np.concatenate([rgb, a[..., None]], -1))


# ------------------------------------------------------------------ textures / panels
def leather():
    S = 256 * SS // 2   # tile 128px -> enough
    S = 256
    n1 = rng.standard_normal((S, S))
    def wrap_blur(n, s):
        return gaussian_filter(n, s, mode="wrap")
    cells = wrap_blur(n1, 2.2)
    cells = (cells - cells.min()) / (cells.max() - cells.min())
    grain = wrap_blur(rng.standard_normal((S, S)), 0.7)
    # pebbled leather: creases where cells ~ mid
    crease = np.exp(-((cells - 0.5) / 0.05) ** 2)
    v = 0.085 + 0.035 * cells - 0.03 * crease + 0.012 * grain
    rgb = np.stack([v * 1.0, v * 1.0, v * 1.02], -1)
    img = Image.fromarray((np.clip(rgb, 0, 1) * 255 + 0.5).astype(np.uint8), "RGB")
    img.save(os.path.join(OUT, "leather.webp"), "WEBP", quality=80, method=6)
    img.save("/tmp/twprev/leather.png")


def panel(name, W, H, R, top, bot, edge_hi=0.0, edge_dark=0.0, side_strip=None, grain=0.0, bottom_band=None):
    """rounded panel (9-slice source). R = corner radius px (final)."""
    W, H, R = W * SS, H * SS, R * SS
    x, y = grid(W, H)
    qx = np.clip(x, R, W - R); qy = np.clip(y, R, H - R)
    d = np.sqrt((x - qx) ** 2 + (y - qy) ** 2) - R
    a = aa(d, SS)
    t = (y / H)[..., None]
    rgb = np.array(top)[None, None, :] * (1 - t) + np.array(bot)[None, None, :] * t
    # bevel: edge highlight on top / left, shade at bottom / right
    inside = np.clip(-d / (R * 0.9), 0, 1)
    bevel = 1 - inside
    up = smoothstep(H * 0.5, 0, y) * 1.0
    rgb = rgb + edge_hi * (bevel ** 3 * up)[..., None]
    rgb = rgb - edge_dark * (bevel ** 3 * (1 - up))[..., None]
    # thin light highlight line just inside the edge + thin dark outline
    hl = np.exp(-((d + 2.2 * SS) / (0.9 * SS)) ** 2)
    rgb = rgb + 0.28 * edge_hi / max(edge_hi, 1e-6) * 0.5 * hl[..., None] * (0.4 + 0.6 * up)[..., None] if edge_hi else rgb
    ol = np.exp(-((d + 0.5 * SS) / (0.8 * SS)) ** 2)
    rgb = rgb * (1 - 0.35 * ol[..., None])
    if side_strip:
        sw, col = side_strip
        sw *= SS
        for side in (x < sw, x > W - sw):
            m = side.astype(np.float32)
            xs = np.where(x < sw, x / sw, (W - x) / sw)
            v = np.array(col)[None, None, :] * (0.85 + 0.3 * np.exp(-((xs - 0.55) / 0.3) ** 2))[..., None]
            rgb = rgb * (1 - m[..., None]) + v * m[..., None]
        # seam line
        for xx in (sw, W - sw):
            seam = np.exp(-((x - xx) / (0.8 * SS)) ** 2)
            rgb = rgb * (1 - 0.5 * seam[..., None])
    if bottom_band:
        bh, col = bottom_band
        bh *= SS
        m = smoothstep(H - bh - 2 * SS, H - bh, y)
        v = np.array(col)[None, None, :] * (1.0 + 0.25 * smoothstep(H - bh, H, y))[..., None]
        rgb = rgb * (1 - m[..., None]) + v * m[..., None]
    if grain:
        n = gaussian_filter(rng.standard_normal((H, W)), (0.6 * SS, 6 * SS)) * grain
        rgb = rgb + n[..., None]
    save(name, np.concatenate([np.clip(rgb, 0, 1), a[..., None]], -1))


def main():
    os.makedirs(OUT, exist_ok=True)
    os.makedirs("/tmp/twprev", exist_ok=True)
    key_round()
    pill("pill_ring.webp", ring_only=True)
    pill("pill_face.webp")
    pill("pill_red.webp", red=True)
    pill("pill_base.webp", base=True)
    typebar()
    rod()
    screw()
    roller()
    leather()
    # outer cream frame (polished, glossy; corners 56px)
    panel("frame.webp", 256, 256, 56, (0.975, 0.958, 0.905), (0.86, 0.83, 0.76), edge_hi=0.10, edge_dark=0.10, grain=0.006)
    # single top bar (cream strip)
    panel("strip.webp", 256, 96, 22, (0.985, 0.972, 0.935), (0.925, 0.905, 0.85), edge_hi=0.06, edge_dark=0.05, grain=0.004)
    # sloped beige base plate with dark grey side strips + soft dark recess at the bottom edge
    panel("base.webp", 384, 192, 20, (0.80, 0.745, 0.65), (0.62, 0.555, 0.46), edge_hi=0.10, edge_dark=0.08,
          side_strip=(16, (0.30, 0.30, 0.31)), grain=0.010)


if __name__ == "__main__":
    main()
