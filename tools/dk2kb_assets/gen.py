#!/usr/bin/env python3
"""DK कीबोर्ड 2 की छोटी WebP तस्वीरें (procedural, numpy + PIL).

चलाओ:  python3 tools/dk2kb_assets/gen.py   ->  app/src/main/assets/kb2/*.webp
अक्षर, एनिमेशन, आवाज़, कंपन, सुझाव और घोस्ट की लहर कोड में हैं; यहाँ सिर्फ़ बॉडी, टाइप-बार मैकेनिज़्म,
चाबी की धातु-रिंग, स्पेसबार की स्प्रिंग वाली जगह और लाल बैकस्पेस.
"""
import os
import numpy as np
from PIL import Image, ImageFilter

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "assets", "kb2")
RNG = np.random.default_rng(7)
SS = 3  # supersampling


def save(img, name, q=82, lossless=False):
    os.makedirs(OUT, exist_ok=True)
    p = os.path.join(OUT, name)
    img.save(p, "WEBP", quality=q, method=6, lossless=lossless)
    print(name, img.size, os.path.getsize(p), "bytes")


def grid(w, h):
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    return x + 0.5, y + 0.5


def down(arr, w, h):
    """supersampled RGBA float (0..1) -> PIL, premultiplied सही औसत"""
    a = arr[..., 3:4]
    pm = np.concatenate([arr[..., :3] * a, a], axis=-1)
    pm = pm.reshape(h, SS, w, SS, 4).mean(axis=(1, 3))
    al = pm[..., 3:4]
    rgb = np.where(al > 1e-4, pm[..., :3] / np.maximum(al, 1e-4), 0)
    out = np.concatenate([rgb, al], axis=-1)
    return Image.fromarray((np.clip(out, 0, 1) * 255 + 0.5).astype(np.uint8), "RGBA")


def smooth(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def pill_sdf(x, y, w, h, r):
    """गोली (pill) का signed distance: अंदर < 0"""
    cx = np.clip(x, r, w - r)
    cy = h / 2
    return np.hypot(x - cx, y - cy) - r


def brushed(h, w, strength=0.04, seed=1):
    r = np.random.default_rng(seed)
    n = r.normal(0, 1, (h, 1)).astype(np.float32)
    n = np.repeat(n, w, axis=1)
    n += r.normal(0, 0.35, (h, w)).astype(np.float32)
    img = Image.fromarray(((n - n.min()) / (np.ptp(n) + 1e-6) * 255).astype(np.uint8)).filter(ImageFilter.BoxBlur(1))
    a = np.asarray(img).astype(np.float32) / 255 - 0.5
    return a * strength * 2


def scratches(h, w, count, seed):
    """घिसाव के बारीक निशान (0..1 mask)"""
    r = np.random.default_rng(seed)
    m = Image.new("L", (w, h), 0)
    from PIL import ImageDraw
    d = ImageDraw.Draw(m)
    for _ in range(count):
        x0, y0 = r.uniform(0, w), r.uniform(0, h)
        ang = r.normal(0, 0.25)
        ln = r.uniform(w * 0.02, w * 0.09)
        d.line([(x0, y0), (x0 + np.cos(ang) * ln, y0 + np.sin(ang) * ln)], fill=int(r.uniform(60, 160)), width=1)
    return np.asarray(m.filter(ImageFilter.GaussianBlur(0.6))).astype(np.float32) / 255


# ------------------------------------------------------------------ बॉडी
def body():
    w, h = 270, 200
    x, y = grid(w, h)
    top = np.array([0xF4, 0xF4, 0xF6], np.float32) / 255
    bot = np.array([0xE9, 0xEA, 0xEE], np.float32) / 255
    t = (y / h)[..., None]
    rgb = top * (1 - t) + bot * t
    # बहुत हल्का मैट दाना + किनारों पर ज़रा गहरा (vignette)
    rgb += RNG.normal(0, 0.006, (h, w, 1)).astype(np.float32)
    vig = (((x / w - 0.5) ** 2) * 0.05)[..., None]
    rgb -= vig
    img = Image.fromarray((np.clip(rgb, 0, 1) * 255).astype(np.uint8), "RGB")
    save(img, "body.webp", q=70)


# ------------------------------------------------------------------ धातु की रिंग (pill 2:1; गोल चाबी = दोनों आधे सिरे)
def ring():
    w, h = 256, 128
    W, H = w * SS, h * SS
    x, y = grid(W, H)
    R = H / 2 - 1.5 * SS
    d = pill_sdf(x, y, W, H, R)  # बाहरी किनारा
    thick = H * 0.135
    inner = d + thick           # अंदरूनी किनारा = 0
    a_out = smooth(0.8 * SS, -0.8 * SS, d)
    a_in = smooth(-0.8 * SS, 0.8 * SS, inner)
    alpha = a_out * a_in
    # रिंग की गोलाई: 0 (अंदर) .. 1 (बाहर)
    u = np.clip(-d / thick, 0, 1)        # 0 बाहर, 1 अंदर
    bevel = np.sin(u * np.pi)            # बीच में उठी
    # रोशनी ऊपर-बाएँ से: सतह-नॉर्मल का अंदाज़ा (pill के केंद्र-रेखा से दिशा)
    cx = np.clip(x, R, W - R)
    nx, ny = (x - cx), (y - H / 2)
    ln = np.hypot(nx, ny) + 1e-6
    nx, ny = nx / ln, ny / ln
    side = np.where(u < 0.5, 1.0, -1.0)  # बाहरी आधा बाहर झुका, अंदरूनी आधा अंदर
    lx, ly = -0.45, -0.89
    lam = (nx * lx + ny * ly) * side * (1 - bevel) * 0.9
    base = 0.62 + 0.30 * lam + 0.10 * bevel
    # क्रोम: तेज़ चमकीली पट्टियाँ (environment bands)
    ang = np.arctan2(ny, nx)
    env = 0.5 + 0.5 * np.cos(ang * 2 + 0.9)
    spec = np.exp(-((u - 0.38) ** 2) / 0.012) * np.clip(-ny * 0.8 + 0.4, 0, 1) * 0.55
    spec2 = np.exp(-((u - 0.62) ** 2) / 0.008) * np.clip(ny * 0.9, 0, 1) * 0.25
    v = base * (0.85 + 0.15 * env) + spec + spec2
    v -= np.exp(-((u - 0.97) ** 2) / 0.003) * 0.35  # अंदरूनी किनारे की गहरी लकीर
    v -= np.exp(-((u - 0.02) ** 2) / 0.003) * 0.25  # बाहरी किनारा
    v = np.clip(v, 0, 1.2)
    rgb = np.stack([v * 0.985, v * 0.99, v * 1.02], axis=-1)
    # घिसाव
    sc = np.asarray(Image.fromarray((scratches(h, w, 70, 3) * 255).astype(np.uint8)).resize((W, H), Image.BILINEAR)).astype(np.float32) / 255
    rgb -= sc[..., None] * 0.10
    arr = np.concatenate([np.clip(rgb, 0, 1), alpha[..., None]], axis=-1)
    save(down(arr, w, h), "ring.webp", q=88)


# ------------------------------------------------------------------ लाल बैकस्पेस (pill 2:1 का चमकदार लाल गुंबद)
def red():
    w, h = 192, 96
    W, H = w * SS, h * SS
    x, y = grid(W, H)
    R = H / 2
    d = pill_sdf(x, y, W, H, R)
    alpha = smooth(0.8 * SS, -0.8 * SS, d)
    u = np.clip(-d / R, 0, 1)  # 0 किनारा, 1 बीच
    dome = np.sqrt(1 - (1 - u) ** 2)
    base = np.array([0.80, 0.07, 0.06], np.float32)
    dark = np.array([0.42, 0.02, 0.02], np.float32)
    t = (y / H)
    col = base[None, None] * (0.55 + 0.45 * dome[..., None]) * (1.06 - 0.18 * t[..., None]) + dark * (1 - dome[..., None]) * 0.3
    # ऊपर की चमकदार लकीर (glossy highlight)
    hl = np.exp(-(((y - H * 0.27) / (H * 0.11)) ** 2)) * smooth(-R * 0.55, -R * 0.85, d) * 0.75
    hl *= smooth(0.0, 0.25, u)
    col = col + hl[..., None] * np.array([1.0, 0.9, 0.88])
    # नीचे की परावर्तित हल्की रोशनी
    lo = np.exp(-(((y - H * 0.82) / (H * 0.07)) ** 2)) * smooth(-R * 0.35, -R * 0.75, d) * 0.18
    col = col + lo[..., None] * np.array([1.0, 0.5, 0.45])
    arr = np.concatenate([np.clip(col, 0, 1), alpha[..., None]], axis=-1)
    save(down(arr, w, h), "red.webp", q=86)


# ------------------------------------------------------------------ टाइप-बार (एक छड़, ऊपर बाईं तरफ़ मुड़ा हुक)
def typebar():
    w, h = 48, 168
    W, H = w * SS, h * SS
    x, y = grid(W, H)
    bx = W * 0.70          # खड़ी छड़ का बीच
    bw = W * 0.17          # आधी चौड़ाई
    hook_r = W * 0.30      # हुक की गोलाई
    hcx, hcy = bx - hook_r, H * 0.14
    # खड़ी छड़
    dist_bar = np.where(y > hcy, np.abs(x - bx) - bw, 1e9)
    # ऊपर का मोड़ (आधा वृत्त, ऊपर की तरफ़)
    rr = np.hypot(x - hcx, y - hcy)
    dist_arc = np.where(y <= hcy, np.abs(rr - hook_r) - bw * 0.92, 1e9)
    # हुक की नोक (बाईं तरफ़ नीचे थोड़ा)
    tipx = hcx - hook_r
    dist_tip = np.where((y > hcy) & (y < hcy + H * 0.07), np.abs(x - tipx) - bw * 0.85, 1e9)
    dist = np.minimum(np.minimum(dist_bar, dist_arc), dist_tip)
    alpha = smooth(0.8 * SS, -0.8 * SS, dist)
    # धातु: बीच में चमक, किनारे गहरे (बेलनाकार)
    # local cross coordinate
    cross_bar = (x - bx) / bw
    cross_arc = (rr - hook_r) / bw
    cross_tip = (x - tipx) / bw
    cross = np.where(y > hcy, np.where(np.abs(x - tipx) < np.abs(x - bx), cross_tip, cross_bar), cross_arc)
    cross = np.clip(cross, -1, 1)
    v = 0.50 + 0.40 * np.cos(cross * 1.45) - 0.14 * cross + 0.22 * np.exp(-((cross + 0.35) ** 2) / 0.05)
    v *= (1.0 - 0.10 * (y / H))
    rgb = np.stack([v * 0.97, v * 0.985, v * 1.02], axis=-1)
    # टाइप-बार पर छोटा अक्षर-ब्लॉक (हुक की नोक पर)
    arr = np.concatenate([np.clip(rgb, 0, 1), alpha[..., None]], axis=-1)
    save(down(arr, w, h), "typebar.webp", q=88)


# ------------------------------------------------------------------ मैकेनिज़्म प्लेट (16 काली खाँचें + पीछे की पट्टी)
def mech():
    w, h = 960, 120
    W, H = w * SS, h * SS
    x, y = grid(W, H)
    rgb = np.zeros((H, W, 3), np.float32)
    alpha = np.zeros((H, W), np.float32)
    # ऊपर गहरी धातु की खाँचे वाली पट्टी (segment) - हल्की स्टील
    top, bot = H * 0.04, H * 0.42
    band = smooth(top - SS, top + SS, y) * smooth(bot + SS, bot - SS, y)
    t = (y - top) / (bot - top)
    steel = 0.70 + 0.16 * np.cos(np.clip(t, 0, 1) * np.pi) - 0.05
    br = np.asarray(Image.fromarray(((brushed(h, w, 0.05, 5) + 0.5) * 255).astype(np.uint8)).resize((W, H), Image.BILINEAR)).astype(np.float32) / 255 - 0.5
    steel = steel + br * 0.6
    edge_hi = np.exp(-((y - (top + 1.5 * SS)) ** 2) / (1.2 * SS) ** 2) * 0.25
    edge_lo = np.exp(-((y - (bot - 1.5 * SS)) ** 2) / (1.5 * SS) ** 2) * 0.30
    sv = steel + edge_hi - edge_lo
    rgb += band[..., None] * np.stack([sv * 0.97, sv * 0.98, sv * 1.01], -1)
    alpha = np.maximum(alpha, band)
    # 16 काली खाँचें (हुक इनमें जाते हैं) - हर छड़ के बीच से थोड़ा बाएँ
    slot = np.zeros((H, W), np.float32)
    for i in range(16):
        cx = (i + 0.5) / 16 * W - W / 16 * 0.16
        sw, sh = W / 16 * 0.36, H * 0.24
        cy = H * 0.22
        dd = np.maximum(np.abs(x - cx) - sw / 2, np.abs(y - cy) - sh / 2)
        rr = sw * 0.35
        dd2 = np.hypot(np.maximum(np.abs(x - cx) - (sw / 2 - rr), 0), np.maximum(np.abs(y - cy) - (sh / 2 - rr), 0)) - rr
        slot = np.maximum(slot, smooth(0.8 * SS, -0.8 * SS, dd2))
    # खाँचे के अंदर: लगभग काला, ऊपर किनारे पर हल्की परछाईं, नीचे किनारे पर पतली चमक
    sv2 = 0.05 + 0.05 * smooth(H * 0.12, H * 0.32, y)
    rgb = rgb * (1 - slot[..., None]) + slot[..., None] * np.stack([sv2, sv2, sv2 * 1.1], -1)
    # पीछे की आड़ी छड़ (pivot rail) - नीचे
    ry = H * 0.80
    rail = smooth(2.2 * SS, 0.8 * SS, np.abs(y - ry) - 2.4 * SS)
    rv = 0.75 + 0.25 * np.cos((y - ry) / (3.2 * SS) * 1.4) - 0.2 * ((y - ry) / (3.2 * SS))
    rgb = rgb * (1 - rail[..., None]) + rail[..., None] * np.stack([rv, rv, rv * 1.02], -1)
    alpha = np.maximum(alpha, rail)
    # पट्टी के नीचे की नरम परछाईं
    sh = np.exp(-((y - bot - 2.5 * SS) ** 2) / (3 * SS) ** 2) * (1 - band) * 0.22
    rgb = rgb * (1 - sh[..., None] * 0) + 0
    shadow_a = sh
    out_a = np.maximum(alpha, shadow_a)
    rgb = np.where(alpha[..., None] > 1e-3, rgb / np.maximum(alpha[..., None], 1e-3) * np.minimum(alpha[..., None], 1) / np.maximum(out_a[..., None], 1e-3), rgb)
    rgb = np.where((alpha[..., None] <= 1e-3), 0.25, rgb)
    sc = np.asarray(Image.fromarray((scratches(h, w, 140, 9) * 255).astype(np.uint8)).resize((W, H), Image.BILINEAR)).astype(np.float32) / 255
    rgb -= sc[..., None] * 0.08 * band[..., None]
    arr = np.concatenate([np.clip(rgb, 0, 1), np.clip(out_a, 0, 1)[..., None]], axis=-1)
    save(down(arr, w, h), "mech.webp", q=80)


# ------------------------------------------------------------------ स्प्रिंग वाली जगह (2 स्प्रिंग, 2 ब्रैकेट, बीच में खड़ी छड़)
def spring():
    from PIL import ImageDraw
    w, h = 420, 72
    K = 4
    W, H = w * K, h * K
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    def metal_bar_h(x0, y0, x1, y1):
        # आड़ी धातु पट्टी: ऊपर चमक, नीचे गहरा
        hh = y1 - y0
        for i in range(hh):
            t = i / max(hh - 1, 1)
            v = 0.92 - 0.55 * t + 0.25 * np.exp(-((t - 0.25) ** 2) / 0.02)
            c = int(np.clip(v, 0, 1) * 235)
            d.line([(x0, y0 + i), (x1, y0 + i)], fill=(c, c, min(255, c + 4), 255))

    def metal_bar_v(x0, y0, x1, y1):
        ww = x1 - x0
        for i in range(ww):
            t = i / max(ww - 1, 1)
            v = 0.55 + 0.42 * np.cos((t - 0.38) * 2.6) - 0.1 * t
            c = int(np.clip(v, 0, 1) * 240)
            d.line([(x0 + i, y0), (x0 + i, y1)], fill=(c, c, min(255, c + 4), 255))

    # नीचे की आधार-पट्टी
    metal_bar_h(int(W * 0.06), int(H * 0.78), int(W * 0.94), int(H * 0.90))
    # बीच की खड़ी छड़
    metal_bar_v(int(W * 0.5 - W * 0.011), int(H * 0.02), int(W * 0.5 + W * 0.011), int(H * 0.80))
    for side in (-1, 1):
        cx = W * 0.5 + side * W * 0.25
        sw = W * 0.055   # स्प्रिंग की आधी चौड़ाई
        top, bot = H * 0.20, H * 0.76
        n = 7
        lw = int(H * 0.045)
        # पीछे के आधे छल्ले (गहरे)
        for i in range(n):
            yy = top + (bot - top) * (i + 0.5) / n
            box = [cx - sw, yy - H * 0.05, cx + sw, yy + H * 0.05]
            d.arc(box, 180, 360, fill=(92, 96, 102, 255), width=lw)
        # आगे के आधे छल्ले (चमकदार, थोड़े तिरछे)
        for i in range(n):
            yy = top + (bot - top) * (i + 0.5) / n + H * 0.012
            box = [cx - sw, yy - H * 0.05, cx + sw, yy + H * 0.05]
            d.arc(box, 0, 180, fill=(208, 212, 218, 255), width=lw)
            d.arc([box[0] + lw * 0.3, box[1] + lw * 0.6, box[2] - lw * 0.3, box[3] - lw * 0.1], 20, 160, fill=(250, 251, 252, 255), width=max(1, lw // 3))
        # ऊपर का ब्रैकेट (स्पेसबार इसी पर टिकी) - चौड़ी प्लेट + दोनों तरफ़ मुड़े कान
        bw = W * 0.085
        metal_bar_h(int(cx - bw), int(H * 0.08), int(cx + bw), int(H * 0.20))
        metal_bar_v(int(cx - bw), int(H * 0.08), int(cx - bw + W * 0.012), int(H * 0.34))
        metal_bar_v(int(cx + bw - W * 0.012), int(H * 0.08), int(cx + bw), int(H * 0.34))
        # नीचे का पैर-ब्रैकेट (trapezoid) + रिवेट
        foot = [(cx - bw * 0.9, H * 0.90), (cx - bw * 0.55, H * 0.70), (cx + bw * 0.55, H * 0.70), (cx + bw * 0.9, H * 0.90)]
        d.polygon(foot, fill=(170, 174, 180, 255))
        d.line([foot[1], foot[2]], fill=(236, 238, 241, 255), width=int(H * 0.02))
        for rx in (cx - bw * 0.55, cx + bw * 0.55):
            r = H * 0.04
            d.ellipse([rx - r, H * 0.80 - r, rx + r, H * 0.80 + r], fill=(120, 124, 130, 255))
            d.ellipse([rx - r * 0.6, H * 0.80 - r * 0.8, rx + r * 0.4, H * 0.80 + r * 0.2], fill=(235, 237, 240, 255))
    img = img.resize((w, h), Image.LANCZOS)
    save(img, "spring.webp", q=84)


if __name__ == "__main__":
    body()
    ring()
    red()
    typebar()
    mech()
    spring()
    tot = sum(os.path.getsize(os.path.join(OUT, f)) for f in os.listdir(OUT))
    print("total", tot)
