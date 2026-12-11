"""
11 दिसंबर 2026 (मालिक: "धातु असली लगे, फोटो जैसा हूबहू"): धातु वाले हिस्से सीधे reference फोटो (ref.jpg) से निकालो.
- 26 अक्षर-बटनों को एक बिंदु पर मिलाकर औसत -> असली क्रोम अँगूठी (अक्षर गायब), क्रीम चेहरा
- स्पेसबार -> अंडाकार अँगूठी + चेहरा (3-slice), Backspace -> लाल (चिह्न मिटाकर, चिह्न कोड से)
- रॉड का एक टुकड़ा (कॉलर समेत), चपटी टाइपबार, पेंच, स्पेसबार के रोलर
चलाएँ: python3 tools/tw_assets/extract.py  (gen.py के बाद)
"""
import os
import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage as nd

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "..", "app", "src", "main", "assets", "kb", "tw")
REF = np.asarray(Image.open(os.path.join(HERE, "ref.jpg")).convert("RGB")).astype(np.float64) / 255.0
PREV = os.environ.get("TW_PREV")


def save(name, rgba, q=90):
    rgba = np.clip(rgba, 0, 1)
    im = Image.fromarray((rgba * 255 + 0.5).astype(np.uint8), "RGBA")
    im.save(os.path.join(OUT, name), "WEBP", quality=q, method=6)
    if PREV:
        im.save(os.path.join(PREV, name.replace(".webp", ".png")))


def sample(cx, cy, half_w, half_h, W, H):
    """ref का (cx±half_w, cy±half_h) हिस्सा W x H पर (bicubic, subpixel)"""
    u = (np.arange(W) + 0.5) / W * 2 - 1
    v = (np.arange(H) + 0.5) / H * 2 - 1
    xx = cx + u[None, :] * half_w
    yy = cy + v[:, None] * half_h
    xx = np.broadcast_to(xx, (H, W)); yy = np.broadcast_to(yy, (H, W))
    return np.stack([nd.map_coordinates(REF[..., c], [yy - 0.5, xx - 0.5], order=3, mode="nearest") for c in range(3)], -1)


def sharpen(rgb, amt=0.6, sig=1.2):
    bl = np.stack([nd.gaussian_filter(rgb[..., c], sig) for c in range(3)], -1)
    return np.clip(rgb + amt * (rgb - bl), 0, 1)


def centers():
    L = REF.mean(2) * 255; sat = (REF.max(2) - REF.min(2)) * 255
    lab, n = nd.label((L > 195) & (sat < 45))
    out = []
    for i, o in enumerate(nd.find_objects(lab)):
        m = nd.binary_fill_holes(lab[o] == i + 1)
        a = m.sum()
        h = o[0].stop - o[0].start; w = o[1].stop - o[1].start
        if 1500 < a < 1800 and abs(h - w) <= 2 and o[0].start > 100:
            cy, cx = nd.center_of_mass(m)
            out.append((o[1].start + cx + 0.5, o[0].start + cy + 0.5))
    return out


R_OUT = 31.0     # फोटो: अँगूठी का बाहरी व्यास ~62px
FACE = 0.745     # चेहरा / बाहरी त्रिज्या


def keys(S=256):
    cs = [c for c in centers() if not (150 < c[0] < 185 and c[1] > 380)]   # 😊 नहीं
    win = R_OUT * 1.0
    stack = np.stack([sample(cx, cy, win, win, S, S) for cx, cy in cs])   # N,S,S,3
    u = (np.arange(S) + 0.5) / S * 2 - 1
    X, Y = np.meshgrid(u, u)
    r = np.sqrt(X ** 2 + Y ** 2)
    L = stack.mean(-1)
    # चेहरा: स्याही (अक्षर) छोड़कर माध्यिका
    ink = nd.binary_dilation(L < 0.86, structure=np.ones((1, 13, 13), bool))
    face_px = np.where(ink[..., None], np.nan, stack)
    face = np.nanmedian(face_px, 0)
    # खाली जगह: त्रिज्या x कोण के खानों की माध्यिका से भरो
    th = np.arctan2(Y, X)
    rb = np.clip((r / FACE * 24).astype(int), 0, 40); tb = ((th + np.pi) / (2 * np.pi) * 12).astype(int) % 12
    fill = np.zeros_like(face)
    for i in range(41):
        for j in range(12):
            m = (rb == i) & (tb == j)
            if not m.any(): continue
            vals = face[m]; vals = vals[~np.isnan(vals).any(-1)]
            if len(vals) == 0:
                m2 = rb == i; vals = face[m2]; vals = vals[~np.isnan(vals).any(-1)]
            if len(vals): fill[m] = np.median(vals, 0)
    face = fill   # सिर्फ़ त्रिज्या x कोण वाली चिकनी सतह: अक्षर की परछाईं बिल्कुल नहीं
    face = np.stack([nd.gaussian_filter(face[..., c], 2.5) for c in range(3)], -1)
    ring = sharpen(np.median(stack, 0), 0.5)
    px = 1.0 / (S / 2)
    a_out = np.clip((0.985 - r) / (1.5 * px), 0, 1)
    a_face = np.clip((FACE + 0.01 - r) / (1.5 * px), 0, 1)
    a_ring = a_out * (1 - np.clip((FACE - 0.012 - r) / (1.5 * px), 0, 1))
    save("key_face.webp", np.concatenate([face, a_face[..., None]], -1))
    save("key_ring.webp", np.concatenate([ring, a_ring[..., None]], -1))


def capsule_alpha(W, H, inset_frac, px):
    c = H / 2
    x = np.arange(W) + 0.5; y = np.arange(H) + 0.5
    X, Y = np.meshgrid(x, y)
    qx = np.clip(X, c, W - c)
    d = np.sqrt((X - qx) ** 2 + (Y - c) ** 2) / c
    return d


def pill_from(cx, cy, w, h, name_face, name_ring, red=False, H=160):
    """फोटो का अंडाकार बटन -> 3H x H (बाएँ सिरा | बीच का साफ़ हिस्सा | दायाँ सिरा)"""
    sc = H / h
    capw = h / 2
    left = sample(cx - w / 2 + capw / 2, cy, capw / 2, h / 2, int(H / 2), H)
    right = sample(cx + w / 2 - capw / 2, cy, capw / 2, h / 2, int(H / 2), H)
    if red:
        # बीच में चिह्न है: पूरे बटन की हर पंक्ति का लाल रंग (चिह्न के सफ़ेद / काले हिस्से छोड़कर) -> चिकनी लाल सतह
        full = sample(cx, cy, w / 2, h / 2, int(3 * H * w / (3 * h)), H)
        Lf = full.mean(-1); sf = full.max(-1) - full.min(-1)
        redpx = (full[..., 0] > 0.35) & (full[..., 1] < 0.22) & (full[..., 2] < 0.28)
        prof = np.array([np.median(full[i][redpx[i]], 0) if redpx[i].sum() > 3 else np.array([0.75, 0.05, 0.07]) for i in range(H)])
        prof = np.stack([nd.gaussian_filter1d(prof[:, c], 1.5) for c in range(3)], -1)
        mid = np.broadcast_to(prof[:, None, :], (H, 2 * H, 3)).copy()
        left = np.broadcast_to(prof[:, None, :], left.shape).copy()
        right = np.broadcast_to(prof[:, None, :], right.shape).copy()
    else:
        mid = sample(cx, cy, h, h / 2, 2 * H, H)
        # बीच का हिस्सा बराबर (कोई धब्बा नहीं): हर पंक्ति का औसत + हल्की असली बनावट
        rowm = mid.mean(1, keepdims=True)
        mid = rowm + 0.25 * (mid - rowm)
    img = np.concatenate([left, mid, right], 1)
    img = sharpen(img, 0.45)
    W = img.shape[1]
    d = capsule_alpha(W, H, 0, 1)
    px = 2.0 / H
    a_out = np.clip((0.985 - d) / (1.5 * px), 0, 1)
    if red:
        # लाल चेहरा (किनारे पर हल्का गहरा) + स्पेसबार वाली साफ़ क्रोम अँगूठी ऊपर
        fi = FACE + 0.005
        a_face = np.clip((fi + 0.03 - d) / (1.5 * px), 0, 1)
        edge = np.clip((d - (fi - 0.25)) / 0.25, 0, 1)
        face = img * (1 - 0.35 * edge[..., None] ** 2)
        # फोटो: ऊपर चमकदार काँच जैसी पट्टी
        yy = (np.arange(H) + 0.5)[:, None] / H
        gloss = np.clip(1 - np.abs(yy - 0.30) / 0.14, 0, 1) ** 1.5 * (d < fi - 0.12)
        face = face + (1 - face) * 0.45 * gloss[..., None]
        ring = np.asarray(Image.open(os.path.join(OUT, "pill_ring.webp")).convert("RGBA")).astype(np.float64) / 255
        out = np.concatenate([face, a_face[..., None]], -1)
        ra = ring[..., 3:4]
        out[..., :3] = out[..., :3] * (1 - ra) + ring[..., :3] * ra
        out[..., 3:4] = np.maximum(out[..., 3:4], ra)
        save(name_face, out)
        return
    fi = FACE + 0.005
    a_face = np.clip((fi + 0.01 - d) / (1.5 * px), 0, 1)
    a_ring = a_out * (1 - np.clip((fi - 0.012 - d) / (1.5 * px), 0, 1))
    save(name_face, np.concatenate([img, a_face[..., None]], -1))
    save(name_ring, np.concatenate([img, a_ring[..., None]], -1))


def rod_tile():
    """रॉड का एक टुकड़ा = आधा खाना (एक कॉलर बीच में). फोटो: A की टाइपबार x=95.3, रॉड केंद्र y~93.5"""
    pitch = 71.65
    cx, cy = 95.6, 95.0
    hw, hh = pitch / 4, 17.0
    S = 4
    W, H = int(round(hw * 2 * S)), int(round(hh * 2 * S))
    img = sharpen(sample(cx, cy, hw, hh, W, H), 0.5)
    # कोई पारदर्शिता नहीं - रॉड, कॉलर, नीचे की बेज कंघी और पीछे की काली जगह सब फोटो जैसी
    a = np.ones(img.shape[:2])
    save("rod.webp", np.concatenate([img, a[..., None]], -1))


def typebar():
    """चपटी टाइपबार: A की छड़ (x~95.5), रॉड के नीचे से A तक साफ़ हिस्सा"""
    cx = 95.6
    S = 4
    hw = 5.0
    y0, y1 = 118.0, 200.0
    W, H = int(hw * 2 * S), int((y1 - y0) * S)
    img = sample(cx, (y0 + y1) / 2, hw, (y1 - y0) / 2, W, H)
    # ऊपर-नीचे एक जैसी: हर कॉलम का माध्यिका + हल्की असली बनावट (घिसाव)
    # फोटो जैसी: ऊपर चमकीली, नीचे (बटनों की छाया में) थोड़ी गहरी. हर पंक्ति को चिकना करके (JPEG के धब्बे हटें)
    img = np.stack([nd.gaussian_filter1d(img[..., c], 6.0, axis=0) for c in range(3)], -1)
    yy = np.linspace(0, 1, H)[:, None, None]
    img = np.clip(img * (1.25 - 0.15 * yy), 0, 1)
    img = sharpen(img, 0.4)
    L = img.mean(-1)
    x = (np.arange(W) + 0.5) / W * 2 - 1
    core = np.clip((0.78 - np.abs(x)) / 0.08, 0, 1)[None, :] * np.ones((H, 1))
    a = np.maximum(core, np.clip((L - 0.12) / 0.2, 0, 1) * (np.abs(x)[None, :] < 0.95))
    a = np.maximum(a, 0.55 * (np.abs(x)[None, :] < 0.92))   # गहरी किनारी (फोटो जैसी)
    save("typebar.webp", np.concatenate([img, a[..., None]], -1))


def screw():
    cx, cy, rr = 37.6, 94.6, 11.5
    S = 96
    img = sharpen(sample(cx, cy, rr, rr, S, S), 0.4)
    u = (np.arange(S) + 0.5) / S * 2 - 1
    X, Y = np.meshgrid(u, u); r = np.sqrt(X ** 2 + Y ** 2)
    a = np.clip((0.97 - r) / (2.0 / S * 1.5), 0, 1)
    save("screw.webp", np.concatenate([img, a[..., None]], -1))


def roller():
    """स्पेसबार के नीचे का रोलर (फोटो x~273, y 437-473); बेज ज़मीन हटाकर"""
    x0, x1, y0, y1 = 257.0, 289.0, 435.0, 476.0
    S = 4
    W, H = int((x1 - x0) * S), int((y1 - y0) * S)
    img = sample((x0 + x1) / 2, (y0 + y1) / 2, (x1 - x0) / 2, (y1 - y0) / 2, W, H)
    bgL = img[:, :6].mean(1); bgR = img[:, -6:].mean(1)
    t = np.linspace(0, 1, W)[None, :, None]
    bg = bgL[:, None, :] * (1 - t) + bgR[:, None, :] * t
    diff = np.sqrt(((img - bg) ** 2).sum(-1))
    sat = img.max(-1) - img.min(-1); bsat = bg.max(-1) - bg.min(-1)
    a = np.clip((diff - 0.05) / 0.12, 0, 1)
    a = np.maximum(a, np.clip((bsat - sat - 0.02) / 0.05, 0, 1))
    a = nd.binary_opening(a > 0.5, iterations=2).astype(float) * a + 0
    a = nd.gaussian_filter(np.maximum(a, nd.binary_fill_holes(a > 0.5)), 0.8)
    a = np.clip(a, 0, 1)
    lab, n = nd.label(a > 0.4)
    if n > 1:
        big = 1 + int(np.argmax(nd.sum(np.ones_like(a), lab, range(1, n + 1))))
        keep = nd.binary_dilation(lab == big, iterations=3)
        a = a * keep
    img = sharpen(img, 0.4)
    save("roller.webp", np.concatenate([img, a[..., None]], -1))


def main():
    keys()
    # स्पेसबार (फोटो: चेहरा 324x45, बाहरी ~340x61)
    pill_from(377.5, 404.3, 337.0, 61.0, "pill_face.webp", "pill_ring.webp")
    # Backspace (फोटो x 642-731, y 293-354)
    pill_from(686.0, 323.6, 88.0, 61.0, "pill_red.webp", None, red=True)
    rod_tile()
    typebar()
    screw()
    roller()


if __name__ == "__main__":
    main()
