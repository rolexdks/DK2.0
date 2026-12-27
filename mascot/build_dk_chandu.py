"""
DK चंदू (नीला रोएँदार दोस्त) - Blender 4.2 Python script.

Chalana:
  python build_dk_chandu.py --out dk_chandu.glb          (bpy==4.2.0 module)
  blender -b -P build_dk_chandu.py -- --out dk_chandu.glb

Malik ki tasveer (26 Dec 2026) jaisa:
  - gol-matol, bada sir (hood), chhota shareer, gehre neele rang ki roendaar oon ki poshak
  - sir par 2 chhote gol kaan, halka cream chehra, chamakti kaali aankhein, gulaabi gaal, patli muskaan
  - chhati par chamakdaar sunehra ardhchandra, chhote gaddedar haath-pair

Roen (fur) = "shell fur": har roendaar hissa + uske 10 parat (shell, default 12), har parat normal ki disha me thoda bahar,
ek hi tileable "dhaage" wali texture (alpha = dhaage ki oonchai), har parat ka alphaCutoff alag (glTF MASK) ->
real-time me (Filament) dhaaga-dhaaga dikhta hai, silhouette par roen. Kinaare = MSAA alpha-to-coverage.

Rig: root, hips, chest, head, ear.L/R, upperarm/forearm/hand .L/.R, leg.L/R + prop_* (Zzz, ?, !!, gussa, dil, aansu,
taara, V ki ungliyan) - prop ki haddi code se badi/chhoti hoti hai (kisi animation me key nahi).
Shape keys: aankh (Blink, EyesHappy, WinkL, WinkR, EyesWide, EyesAngry, EyesSad, Look*), muh (MouthOpen, MouthWide,
MouthO, MouthFrown, MouthShout, MouthFlat), bhaunh (BrowAngry, BrowSad).
Coordinate: Blender Z-up, chehra -Y taraf. Bayaan (.L) = +X.
"""
import json
import math
import struct
import sys

import bpy  # noqa: E402
import bmesh  # noqa: F401
import numpy as np
from mathutils import Quaternion, Vector
from mathutils.bvhtree import BVHTree

from skimage.measure import marching_cubes

argv = sys.argv
argv = argv[argv.index("--") + 1:] if "--" in argv else argv[1:]
OUT = "dk_chandu.glb"
SHELLS = 12
for i, a in enumerate(argv):
    if a == "--out" and i + 1 < len(argv):
        OUT = argv[i + 1]
    if a == "--shells" and i + 1 < len(argv):
        SHELLS = int(argv[i + 1])

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.fps = 30
rng = np.random.default_rng(20261226)

# ----------------------------------------------------------------- palette (linear)
def srgb(r, g, b):
    def f(c):
        c /= 255.0
        return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4
    return (f(r), f(g), f(b))


NAVY_ROOT = srgb(16, 20, 58)
NAVY = srgb(43, 53, 120)
NAVY_TIP = srgb(70, 85, 162)
# रोएँ की परतों की चमक: जड़ (FUR_K0) से सिरे (1.0) तक; नीचे की परत FUR_BASE_K. render_chandu.py भी यही पढ़ता है
FUR_K0 = 0.66
FUR_BASE_K = 0.66
CREAM = srgb(252, 228, 200)
BLUSH = srgb(250, 168, 150)
EYE_OUT = srgb(30, 22, 24)
EYE_IN = srgb(4, 3, 4)
HILITE = (1.0, 1.0, 1.0)
MOUTH = srgb(48, 22, 20)
TONGUE = srgb(236, 92, 100)
MOUTH_IN = srgb(150, 30, 40)
BROW = srgb(55, 32, 28)
GOLD = srgb(236, 178, 60)
STAR = srgb(255, 200, 30)
ZBLUE = srgb(40, 96, 235)
QBLUE = srgb(40, 110, 240)
EXCL = srgb(245, 168, 24)
ANGER = srgb(225, 30, 40)
HEART = srgb(240, 40, 60)
PINK = srgb(245, 110, 150)
TEAR = srgb(80, 170, 250)


def lerp(a, b, t):
    return a + (b - a) * t


def smoothstep(e0, e1, x):
    t = min(max((x - e0) / (e1 - e0), 0.0), 1.0)
    return t * t * (3 - 2 * t)


# ================================================================= materials
def make_material(name, color=None, rough=0.5, metal=0.0, spec=0.5, coat=0.0, emission=None, estr=0.0,
                  vcol=False, image=None, alpha_from_image=False):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    m.use_backface_culling = True
    nt = m.node_tree
    b = nt.nodes["Principled BSDF"]
    if vcol:
        c = nt.nodes.new("ShaderNodeVertexColor")
        c.layer_name = "Col"
        nt.links.new(c.outputs["Color"], b.inputs["Base Color"])
    elif image is not None:
        t = nt.nodes.new("ShaderNodeTexImage")
        t.image = image
        nt.links.new(t.outputs["Color"], b.inputs["Base Color"])
        if alpha_from_image:
            nt.links.new(t.outputs["Alpha"], b.inputs["Alpha"])
            m.blend_method = "CLIP"
    elif color is not None:
        b.inputs["Base Color"].default_value = (*color, 1.0)
    b.inputs["Roughness"].default_value = rough
    b.inputs["Metallic"].default_value = metal
    b.inputs["Specular IOR Level"].default_value = spec
    b.inputs["Coat Weight"].default_value = coat
    b.inputs["Coat Roughness"].default_value = 0.1
    if emission is not None:
        b.inputs["Emission Color"].default_value = (*emission, 1.0)
        b.inputs["Emission Strength"].default_value = estr
    return m


def new_object(name, verts, faces, colors=None, mat=None, smooth=True):
    me = bpy.data.meshes.new(name)
    me.from_pydata([tuple(v) for v in verts], [], [tuple(f) for f in faces])
    me.validate()
    me.update()
    if smooth:
        me.polygons.foreach_set("use_smooth", [True] * len(me.polygons))
    ob = bpy.data.objects.new(name, me)
    bpy.context.collection.objects.link(ob)
    if colors is not None:
        attr = me.color_attributes.new("Col", "FLOAT_COLOR", "POINT")
        flat = []
        for c in colors:
            flat.extend((c[0], c[1], c[2], 1.0))
        attr.data.foreach_set("color", flat)
    if mat:
        me.materials.append(mat)
    return ob


def apply_modifiers(ob):
    dg = bpy.context.evaluated_depsgraph_get()
    ev = ob.evaluated_get(dg)
    me = bpy.data.meshes.new_from_object(ev)
    old = ob.data
    ob.modifiers.clear()
    ob.data = me
    bpy.data.meshes.remove(old)


# ================================================================= fur texture (tileable dhaage)
FUR_TEX = 256
FUR_TILE = 0.12          # ek tile duniya me kitni badi (unit) -> ~26 x 26 dhaage
FUR_LEN = 0.070          # roen ki lambai


def fur_image():
    """Guchchhedaar roen: har guchchha (tuft) ke andar patle dhaage - tasveer jaisa jhabraa."""
    n = FUR_TEX
    g = 14
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float32)
    alpha = np.zeros((n, n), np.float32)
    shade = np.zeros((n, n), np.float32)
    hue = np.zeros((n, n), np.float32)
    # patle dhaage (fibre) ka noise - tileable (cos ke jod)
    fib = np.zeros((n, n), np.float32)
    for _ in range(26):
        kx, ky = rng.integers(-34, 35), rng.integers(-34, 35)
        ph = rng.random() * 6.283
        fib += np.cos(6.283 * (kx * xx + ky * yy) / n + ph)
    fib = (fib - fib.min()) / (fib.max() - fib.min())
    cell = n / g
    for layer in range(3):
        for gy in range(g):
            for gx in range(g):
                cx = (gx + 0.5 + (rng.random() - 0.5) * 0.9 + layer / 3) * cell
                cy = (gy + 0.5 + (rng.random() - 0.5) * 0.9 + layer / 3) * cell
                r = cell * (0.55 + 0.30 * rng.random())
                h = 0.50 + 0.50 * rng.random()
                dx = (xx - cx + n / 2) % n - n / 2
                dy = (yy - cy + n / 2) % n - n / 2
                d = np.sqrt(dx * dx + dy * dy) / r
                a = np.where(d < 1, h * (1 - d) ** 0.55, 0)
                upd = a > alpha
                alpha = np.where(upd, a, alpha)
                shade = np.where(upd, 0.72 + 0.56 * rng.random(), shade)
                hue = np.where(upd, rng.random(), hue)
    alpha = alpha * (0.55 + 0.45 * fib)
    alpha = alpha / max(alpha.max(), 1e-6)
    base = np.array(NAVY)
    tipc = np.array(NAVY_TIP)
    purple = np.array(srgb(34, 44, 110))
    rgb = (base[None, None, :] * (1 - alpha[..., None] * 0.6) + tipc[None, None, :] * alpha[..., None] * 0.6)
    rgb = rgb * shade[..., None]
    rgb = rgb * (1 - 0.35 * hue[..., None]) + purple[None, None, :] * 0.35 * hue[..., None] * shade[..., None]
    # linear -> sRGB (image sRGB me save)
    def to_srgb(c):
        c = np.clip(c, 0, 1)
        return np.where(c <= 0.0031308, c * 12.92, 1.055 * np.power(c, 1 / 2.4) - 0.055)
    px = np.concatenate([to_srgb(rgb), alpha[..., None]], -1)
    img = bpy.data.images.new("DK_FurStrands", n, n, alpha=True)
    img.pixels.foreach_set(px[::-1].astype(np.float32).ravel())   # Blender ka origin neeche-baayen
    img.filepath_raw = "//fur_strands.png"
    img.file_format = "PNG"
    img.pack()
    return img


FUR_IMG = fur_image()
M_FUR_BASE = make_material("Fur_Base", image=FUR_IMG, rough=1.0, spec=0.1)
M_FUR = [make_material("Fur_L%02d" % (i + 1), image=FUR_IMG, rough=1.0, spec=0.15, alpha_from_image=True)
         for i in range(SHELLS)]
M_FACE = make_material("DK_Face", vcol=True, rough=0.55, spec=0.35, coat=0.05)
M_EYE = make_material("DK_Eye", vcol=True, rough=0.12, spec=0.5, coat=0.6)
M_MOUTH = make_material("DK_Mouth", vcol=True, rough=0.6, spec=0.2)
M_BROW = make_material("DK_Brow", color=BROW, rough=0.7, spec=0.2)
M_GOLD = make_material("DK_Gold", color=GOLD, rough=0.22, metal=1.0, spec=0.6, coat=0.3)
M_STAR = make_material("DK_Star", color=STAR, rough=0.3, spec=0.4, emission=STAR, estr=2.5)
M_ZZZ = make_material("DK_Zzz", color=ZBLUE, rough=0.35, spec=0.4, coat=0.4)
M_Q = make_material("DK_Q", color=QBLUE, rough=0.35, spec=0.4, coat=0.4)
M_EXCL = make_material("DK_Excl", color=EXCL, rough=0.35, spec=0.4, coat=0.4)
M_ANGER = make_material("DK_Anger", color=ANGER, rough=0.35, spec=0.4, coat=0.4)
M_HEART = make_material("DK_Heart", color=HEART, rough=0.25, spec=0.5, coat=0.6)
M_PINK = make_material("DK_Pink", color=PINK, rough=0.3, spec=0.4, coat=0.4)
M_TEAR = make_material("DK_Tear", color=TEAR, rough=0.08, spec=0.6, coat=0.8)


# ================================================================= SDF tools
def sd_ellipsoid(P, c, r, R=None):
    Q = P - np.array(c)
    if R is not None:
        Q = Q @ np.array(R)
    r = np.array(r)
    k0 = np.linalg.norm(Q / r, axis=1)
    k1 = np.linalg.norm(Q / (r * r), axis=1)
    return k0 * (k0 - 1.0) / np.maximum(k1, 1e-9)


def sd_capsule(P, a, b, ra, rb):
    a, b = np.array(a), np.array(b)
    ba = b - a
    pa = P - a
    h = np.clip((pa @ ba) / (ba @ ba), 0, 1)
    return np.linalg.norm(pa - h[:, None] * ba, axis=1) - (ra + (rb - ra) * h)


def smin(a, b, k):
    h = np.clip(0.5 + 0.5 * (b - a) / k, 0, 1)
    return b * (1 - h) + a * h - k * h * (1 - h)


def smax(a, b, k):
    return -smin(-a, -b, k)


def mesh_from_sdf(name, fn, lo, hi, res, mat, smooth_iter=4, target_tris=None):
    lo, hi = np.array(lo, float), np.array(hi, float)
    n = np.ceil((hi - lo) / res).astype(int) + 1
    xs = [np.linspace(lo[i], hi[i], n[i]) for i in range(3)]
    G = np.stack(np.meshgrid(*xs, indexing="ij"), -1).reshape(-1, 3)
    vol = fn(G).reshape(n)
    sp = tuple((hi - lo) / (n - 1))
    v, f, _, _ = marching_cubes(vol, 0.0, spacing=sp)
    v = v + lo
    # winding bahar ki taraf ho (signed volume > 0) - warna Filament backface culling me gayab + roen andar
    a, b, c = v[f[:, 0]], v[f[:, 1]], v[f[:, 2]]
    if np.einsum("ij,ij->i", a, np.cross(b, c)).sum() < 0:
        f = f[:, ::-1]
    ob = new_object(name, v, f, None, mat)
    if smooth_iter:
        m = ob.modifiers.new("sm", "SMOOTH")
        m.factor, m.iterations = 0.5, smooth_iter
    if target_tris and len(f) > target_tris:
        d = ob.modifiers.new("dec", "DECIMATE")
        d.ratio = target_tris / len(f)
    apply_modifiers(ob)
    ob.data.polygons.foreach_set("use_smooth", [True] * len(ob.data.polygons))
    return ob


# ================================================================= naap (tasveer se)
HOOD_C, HOOD_R = (0.0, 0.0, 1.32), (0.50, 0.46, 0.45)
BODY_C, BODY_R = (0.0, 0.01, 0.58), (0.40, 0.35, 0.45)
FACE_C, FACE_R = np.array((0.0, -0.17, 1.255)), np.array((0.43, 0.26, 0.31))
OPEN_RX, OPEN_RZ, OPEN_Z = 0.330, 0.218, 1.255
LEG_C, LEG_R = (0.165, -0.035, 0.11), (0.13, 0.15, 0.115)
SHOULDER = (0.34, 0.0, 0.86)
ELBOW = (0.43, -0.02, 0.665)
PAW = (0.495, -0.04, 0.50)


def sd_face(P):
    return sd_ellipsoid(P, FACE_C, FACE_R)


def hood_sdf(P):
    return sd_ellipsoid(P, HOOD_C, HOOD_R)


# kaan: hood ke upar se ray
def ear_frame(side):
    # hood ki satah par bindu (x, z se upar)
    x = side * 0.295
    # ellipsoid ke upar wala bindu (y = -0.02)
    cx, cy, cz = HOOD_C
    rx, ry, rz = HOOD_R
    y = -0.03
    t = 1 - (x / rx) ** 2 - ((y - cy) / ry) ** 2
    z = cz + rz * math.sqrt(max(t, 0))
    p = Vector((x, y, z))
    n = Vector(((x - cx) / rx ** 2, (y - cy) / ry ** 2, (z - cz) / rz ** 2)).normalized()
    c = p + n * 0.045
    zz = n
    xx = (Vector((1, 0, 0)) - zz * zz.x).normalized()
    yy = zz.cross(xx)
    R = np.array([list(xx), list(yy), list(zz)]).T
    return c, n, R


EARS = {s: ear_frame(s) for s in (1, -1)}


def suit_sdf(P):
    d = hood_sdf(P)
    d = smin(d, sd_ellipsoid(P, BODY_C, BODY_R), 0.10)
    for s in (1, -1):
        c, n, R = EARS[s]
        d = smin(d, sd_ellipsoid(P, c, (0.118, 0.092, 0.118), R), 0.045)
    # chehre ka chhed: anda-kaar (elliptic) cylinder (Y disha) ∩ chehre ke aage, chehre se 1 cm andar tak
    ell = np.sqrt((P[:, 0] / OPEN_RX) ** 2 + ((P[:, 2] - OPEN_Z) / OPEN_RZ) ** 2) - 1.0
    ell = ell * min(OPEN_RX, OPEN_RZ)
    carve = np.maximum(np.maximum(ell, -(sd_face(P) + 0.012)), P[:, 1] - FACE_C[1])
    d = smax(d, -carve, 0.035)
    return d


suit = mesh_from_sdf("DK_Suit", suit_sdf, (-0.62, -0.58, 0.05), (0.62, 0.55, 2.02), 0.0075, M_FUR_BASE,
                     smooth_iter=3, target_tris=11000)


def leg_sdf(side):
    c = (side * LEG_C[0], LEG_C[1], LEG_C[2])

    def fn(P):
        d = sd_ellipsoid(P, c, LEG_R)
        d = smin(d, sd_capsule(P, (c[0], c[1] + 0.02, c[2]), (c[0] * 0.95, 0.0, 0.32), 0.10, 0.10), 0.05)
        d = smax(d, -(P[:, 2] - 0.0), 0.03)
        return d
    return fn


legs = {}
for s in (1, -1):
    c = (s * LEG_C[0], LEG_C[1], LEG_C[2])
    legs[s] = mesh_from_sdf("DK_Leg_" + ("L" if s > 0 else "R"), leg_sdf(s),
                            (c[0] - 0.2, c[1] - 0.22, -0.02), (c[0] + 0.2, c[1] + 0.2, 0.42), 0.007, M_FUR_BASE,
                            smooth_iter=3, target_tris=1400)


def arm_sdf(side):
    S = np.array((side * SHOULDER[0], SHOULDER[1], SHOULDER[2]))
    E = np.array((side * ELBOW[0], ELBOW[1], ELBOW[2]))
    Pw = np.array((side * PAW[0], PAW[1], PAW[2]))

    def fn(P):
        d = sd_capsule(P, S, E, 0.112, 0.110)
        d = smin(d, sd_capsule(P, E, Pw, 0.110, 0.112), 0.04)
        d = smin(d, sd_ellipsoid(P, Pw + np.array((side * 0.005, -0.005, -0.015)), (0.118, 0.112, 0.125)), 0.05)
        return d
    return fn


arms = {}
for s in (1, -1):
    lo = (min(s * 0.34, s * 0.5) - 0.2, -0.25, 0.30)
    hi = (max(s * 0.34, s * 0.5) + 0.2, 0.2, 1.02)
    arms[s] = mesh_from_sdf("DK_Arm_" + ("L" if s > 0 else "R"), arm_sdf(s), lo, hi, 0.007, M_FUR_BASE,
                            smooth_iter=3, target_tris=1600)


# ================================================================= chehra (cream, ellipsoid ka aage wala hissa)
def face_point(x, z, h=0.0):
    """Saamne se ray (+Y) -> chehre ki satah + normal * h."""
    q = 1 - (x / FACE_R[0]) ** 2 - ((z - FACE_C[2]) / FACE_R[2]) ** 2
    y = FACE_C[1] - FACE_R[1] * math.sqrt(max(q, 1e-6))
    p = Vector((x, y, z))
    n = Vector(((x - FACE_C[0]) / FACE_R[0] ** 2, (y - FACE_C[1]) / FACE_R[1] ** 2,
                (z - FACE_C[2]) / FACE_R[2] ** 2)).normalized()
    return p + n * h


def disk_topology(rings, segs):
    uv = [(0.0, 0.0)]
    for r in range(1, rings + 1):
        rr = r / rings
        for s in range(segs):
            a = 2 * math.pi * s / segs
            uv.append((rr * math.cos(a), rr * math.sin(a)))
    faces = []
    for s in range(segs):
        faces.append((0, 1 + s, 1 + (s + 1) % segs))
    for r in range(1, rings):
        b0 = 1 + (r - 1) * segs
        b1 = 1 + r * segs
        for s in range(segs):
            s1 = (s + 1) % segs
            faces.append((b0 + s, b1 + s, b1 + s1, b0 + s1))
    return uv, faces


EYE_X, EYE_Z = 0.160, 1.282
EYE_RX, EYE_RZ = 0.049, 0.054
MOUTH_Z = 1.205
CHEEK_X, CHEEK_Z = 0.228, 1.185


def build_face():
    uv, faces = disk_topology(30, 110)
    verts, cols = [], []
    for (u, v) in uv:
        k = 1.18
        x = u * OPEN_RX * k
        z = OPEN_Z + v * OPEN_RZ * k
        verts.append(face_point(x, z))
        c = Vector(CREAM)
        # upar halki chhaya (hood ki), neeche garam
        c = c * (1.0 - 0.12 * smoothstep(0.1, 1.0, v) - 0.30 * smoothstep(0.80, 1.12, math.hypot(u, v)))
        for s in (1, -1):
            d2 = ((x - s * CHEEK_X) / 0.072) ** 2 + ((z - CHEEK_Z) / 0.050) ** 2
            c = c.lerp(Vector(BLUSH), 0.80 * math.exp(-d2 * 1.2))
        cols.append(c)
    return new_object("DK_Face", verts, faces, cols, M_FACE)


face = build_face()


# ----------------------------------------------------------------- aankhein
def eye_state(side, key):
    p = dict(cx=side * EYE_X, cz=EYE_Z, rx=EYE_RX, rz=EYE_RZ, curve=0.0, h=0.018, hl=1.0, hx=0.0, hz=0.0,
             thin=False, cut=None, scale=1.0)
    closed_happy = dict(rz=0.0105, curve=-0.040, h=0.004, hl=0.0, cz=EYE_Z - 0.004, thin=True, rx=EYE_RX * 1.15)
    closed_sleep = dict(rz=0.0105, curve=0.030, h=0.004, hl=0.0, cz=EYE_Z - 0.022, thin=True, rx=EYE_RX * 1.15)
    if key == "Blink":
        p.update(closed_sleep)
    elif key == "EyesHappy":
        p.update(closed_happy)
    elif key == "WinkL":
        if side > 0:
            p.update(closed_happy)
    elif key == "WinkR":
        if side < 0:
            p.update(closed_happy)
    elif key == "EyesWide":
        p.update(rx=EYE_RX * 1.28, rz=EYE_RZ * 1.30, cz=EYE_Z + 0.006)
    elif key == "EyesAngry":
        # upar ka hissa tircha kata (beech ki taraf neeche)
        p.update(cut=(side * -0.55, 0.15), rz=EYE_RZ * 0.92)
    elif key == "EyesSad":
        p.update(cut=(side * 0.45, 0.30), rx=EYE_RX * 1.12, rz=EYE_RZ * 1.10, hl=1.35)
    elif key == "LookLeft":
        p.update(hx=0.024)
    elif key == "LookRight":
        p.update(hx=-0.024)
    elif key == "LookUp":
        p.update(hz=0.020)
    elif key == "LookDown":
        p.update(hz=-0.018)
    return p


def build_eye(side):
    R1, S1 = 10, 48
    R2, S2 = 4, 20
    uv_e, f_e = disk_topology(R1, S1)
    uv_h, f_h = disk_topology(R2, S2)
    HL = [(0.30, 0.38, 0.30), (-0.34, -0.40, 0.12)]

    def positions(key):
        p = eye_state(side, key)
        out = []
        for (u, v) in uv_e:
            vv = v
            if p["cut"] is not None:
                slope, off = p["cut"]
                lim = 1.0 - off + slope * u * 0.5
                lim = min(lim, 1.0)
                if vv > lim:
                    vv = lim
            x = p["cx"] + p["hx"] + u * p["rx"]
            z = p["cz"] + p["hz"] + vv * p["rz"] + p["curve"] * (u * u)
            r2 = min(u * u + v * v, 1.0)
            h = p["h"] * math.sqrt(1 - r2) + (0.0016 if p["thin"] else -0.003)
            out.append(face_point(x, z, h))
        for (hu, hv, hs) in HL:
            for (u, v) in uv_h:
                k = p["hl"]
                if k == 0:
                    x = p["cx"]
                    z = p["cz"]
                    h = -0.03
                else:
                    x = p["cx"] + p["hx"] + (hu + u * hs) * EYE_RX * min(k, 1.0) * (p["rx"] / EYE_RX)
                    z = p["cz"] + p["hz"] + (hv + v * hs) * EYE_RZ * min(k, 1.0) * (p["rz"] / EYE_RZ)
                    r2 = min(u * u + v * v, 1.0)
                    base = p["h"] * math.sqrt(max(0.0, 1 - min(hu * hu + hv * hv, 1))) - 0.003
                    h = base + 0.0022 + 0.002 * math.sqrt(1 - r2)
                out.append(face_point(x, z, h))
        return out

    faces = list(f_e)
    off = len(uv_e)
    colors = []
    for (u, v) in uv_e:
        r = math.sqrt(u * u + v * v)
        colors.append(Vector(EYE_IN).lerp(Vector(EYE_OUT), smoothstep(0.4, 0.98, r)))
    for _ in HL:
        faces += [tuple(i + off for i in f) for f in f_h]
        colors += [Vector(HILITE)] * len(uv_h)
        off += len(uv_h)
    ob = new_object("DK_Eye_" + ("L" if side > 0 else "R"), positions("Basis"), faces, colors, M_EYE)
    ob.shape_key_add(name="Basis")
    for key in ("Blink", "EyesHappy", "WinkL", "WinkR", "EyesWide", "EyesAngry", "EyesSad",
                "LookLeft", "LookRight", "LookUp", "LookDown"):
        sk = ob.shape_key_add(name=key, from_mix=False)
        for i, co in enumerate(positions(key)):
            sk.data[i].co = co
    return ob


# ----------------------------------------------------------------- muh
NS, NT = 44, 12
TONGUE_T = 0.62


def mouth_curves(key, s):
    q = max(0.0, 1 - s * s)
    if key == "Basis":              # patli muskaan
        hw = 0.060
        c = MOUTH_Z + 0.024 * s * s
        th = 0.0058 * math.sqrt(q) + 0.0018
        return c + th, c - th, hw, False
    if key == "MouthFlat":
        hw = 0.034
        c = MOUTH_Z - 0.002 + 0.002 * s * s
        th = 0.0045 * math.sqrt(q) + 0.0015
        return c + th, c - th, hw, False
    if key == "MouthFrown":         # ︵
        hw = 0.034
        c = MOUTH_Z - 0.010 - 0.014 * s * s
        th = 0.0048 * math.sqrt(q) + 0.0015
        return c + th, c - th, hw, False
    if key == "MouthOpen":          # khulkar hansi (D)
        hw = 0.056
        up = MOUTH_Z + 0.010 + 0.012 * s * s
        lo = up - 0.062 * q ** 0.75 - 0.002
        return up, lo, hw, True
    if key == "MouthWide":          # bolte waqt
        hw = 0.044
        up = MOUTH_Z + 0.006 + 0.010 * s * s
        lo = up - 0.030 * q ** 0.7 - 0.002
        return up, lo, hw, True
    if key == "MouthO":
        hw = 0.024
        r = math.sqrt(q)
        zc = MOUTH_Z - 0.012
        return zc + 0.030 * r + 0.001, zc - 0.030 * r - 0.001, hw, True
    if key == "MouthShout":         # gusse me chillana (ulta trapezoid)
        hw = 0.050
        up = MOUTH_Z - 0.004 - 0.010 * s * s
        lo = MOUTH_Z - 0.060 * q ** 0.5 - 0.004
        return up, lo, hw, True
    raise KeyError(key)


def build_mouth():
    def positions(key):
        out = []
        for j in range(NT + 1):
            t = j / NT
            for i in range(NS + 1):
                s = -1 + 2 * i / NS
                up, lo, hw, opn = mouth_curves(key, s)
                if opn:
                    z = lerp(up, lo, t)
                    h = 0.0018 if t < TONGUE_T else 0.0012
                else:
                    tt = min(t / TONGUE_T, 1.0)
                    z = lerp(up, lo, tt)
                    h = 0.0018 if t <= TONGUE_T else -0.02
                out.append(face_point(s * hw, z, h))
        return out

    faces = []
    for j in range(NT):
        for i in range(NS):
            a = j * (NS + 1) + i
            # सामने (-Y) की ओर मुँह: x दाएँ, t नीचे -> (a, नीचे, नीचे-दाएँ, दाएँ). उलटा क्रम = सतह पीछे देखती,
            # Filament (backface culling) में मुँह ग़ायब हो जाता था
            faces.append((a, a + NS + 1, a + NS + 2, a + 1))
    colors = []
    for j in range(NT + 1):
        t = j / NT
        for i in range(NS + 1):
            s = -1 + 2 * i / NS
            c = Vector(MOUTH)
            # khula muh: beech gehra laal, neeche jeebh
            c = c.lerp(Vector(MOUTH_IN), smoothstep(0.1, 0.4, t) * (1 - abs(s)) * 0.6)
            c = c.lerp(Vector(TONGUE), smoothstep(TONGUE_T, 0.85, t))
            colors.append(c)
    ob = new_object("DK_Mouth", positions("Basis"), faces, colors, M_MOUTH)
    ob.shape_key_add(name="Basis")
    for key in ("MouthOpen", "MouthWide", "MouthO", "MouthFrown", "MouthShout", "MouthFlat"):
        sk = ob.shape_key_add(name=key, from_mix=False)
        for i, co in enumerate(positions(key)):
            sk.data[i].co = co
    return ob


# ----------------------------------------------------------------- bhaunh (aam taur par chhupi - chehre ke andar)
def build_brows():
    NSB, NTB = 16, 3
    verts_by_key = {}

    def positions(key):
        out = []
        for side in (1, -1):
            for j in range(NTB + 1):
                t = j / NTB
                for i in range(NSB + 1):
                    s = i / NSB      # 0 = beech ki taraf, 1 = bahar
                    x = side * (EYE_X - 0.040 + 0.080 * s)
                    if key == "BrowAngry":
                        z = EYE_Z + 0.050 + 0.028 * s
                        h = 0.0022
                    elif key == "BrowSad":
                        z = EYE_Z + 0.075 - 0.024 * s
                        h = 0.0022
                    else:
                        z = EYE_Z + 0.062
                        h = -0.03
                    th = 0.0062 * math.sin(math.pi * min(max(s, 0.04), 0.96))
                    z += lerp(th, -th, t)
                    out.append(face_point(x, z, h))
        return out

    faces = []
    per = (NTB + 1) * (NSB + 1)
    for side_i in range(2):
        b = side_i * per
        for j in range(NTB):
            for i in range(NSB):
                a = b + j * (NSB + 1) + i
                if side_i == 0:
                    faces.append((a, a + NSB + 1, a + NSB + 2, a + 1))
                else:
                    faces.append((a, a + 1, a + NSB + 2, a + NSB + 1))
    ob = new_object("DK_Brows", positions("Basis"), faces, None, M_BROW)
    ob.shape_key_add(name="Basis")
    for key in ("BrowAngry", "BrowSad"):
        sk = ob.shape_key_add(name=key, from_mix=False)
        for i, co in enumerate(positions(key)):
            sk.data[i].co = co
    return ob


eye_L = build_eye(+1)
eye_R = build_eye(-1)
mouth = build_mouth()
brows = build_brows()


# ================================================================= 2D SDF -> 3D (gol kinare) props
def extrude_sdf(d2, Pz, half, r):
    w = np.stack([d2, np.abs(Pz) - half], -1)
    return np.minimum(np.maximum(w[:, 0], w[:, 1]), 0) + np.linalg.norm(np.maximum(w, 0), axis=1) - r


def flat_mesh(name, sd2, center, frame, size, half, r, mat, res=0.004, tris=1600):
    """sd2(u, v) 2D SDF (unit), frame = (U, V, N) world vectors. size = unit -> world."""
    U, V, N = [np.array(a, float) for a in frame]
    C = np.array(center, float)

    def fn(P):
        Q = P - C
        u = Q @ U / size
        v = Q @ V / size
        z = Q @ N
        return extrude_sdf(sd2(u, v) * size, z, half, r)
    ext = size * 1.3 + half + r
    lo = C - ext
    hi = C + ext
    return mesh_from_sdf(name, fn, lo, hi, res, mat, smooth_iter=2, target_tris=tris)


def sd2_circle(u, v, cx, cy, r):
    return np.hypot(u - cx, v - cy) - r


def sd2_moon(u, v):
    # ardhchandra: bada gola - khiska hua gola; munh upar-daayen (tasveer jaisa)
    a = sd2_circle(u, v, 0, 0, 1.0)
    b = sd2_circle(u, v, 0.50, 0.38, 0.86)
    return np.maximum(a, -b)


def sd2_star(u, v):
    # 5 kone ka gol-kinare wala taara (tasveer jaisa phoola hua)
    th = np.arctan2(u, v)
    R = 0.50 + 0.50 * ((np.cos(5 * th) + 1) / 2) ** 1.7
    return (np.hypot(u, v) - R) * 0.75


def sd2_heart(u, v):
    # iq heart, v upar
    x = np.abs(u)
    y = v + 0.55
    a = x + y > 1.0
    d1 = np.hypot(x - 0.25, y - 0.75) - math.sqrt(2) / 4
    m = 0.5 * np.maximum(x + y, 0)
    d2 = np.sqrt(np.minimum((x - 0) ** 2 + (y - 1.0) ** 2, (x - m) ** 2 + (y - m) ** 2)) * np.sign(x - y)
    return np.where(a, d1, d2) * 1.0


def sd2_anger(u, v):
    # 💢 - 4 kone me mude hue tukde
    d = np.full_like(u, 9.0)
    for sx in (1, -1):
        for sy in (1, -1):
            cx, cy = sx * 0.95, sy * 0.95
            ring = np.abs(np.hypot(u - cx, v - cy) - 0.62) - 0.17
            box = np.maximum(np.abs(u - sx * 0.40) - 0.40, np.abs(v - sy * 0.40) - 0.40)
            d = np.minimum(d, np.maximum(ring, box))
    return d


def sd2_sparkle(u, v):
    th = np.arctan2(u, v)
    R = 0.22 + 0.78 * ((np.cos(4 * th) + 1) / 2) ** 5
    return (np.hypot(u, v) - R) * 0.6


def text_mesh(name, txt, center, size, mat, depth=0.012, rot_z=0.0, tilt=0.0):
    cu = bpy.data.curves.new(name + "_c", "FONT")
    cu.body = txt
    cu.size = size
    cu.extrude = depth
    cu.bevel_depth = depth * 0.45
    cu.bevel_resolution = 1
    cu.resolution_u = 4
    cu.align_x = "CENTER"
    cu.align_y = "CENTER"
    tob = bpy.data.objects.new(name + "_t", cu)
    bpy.context.collection.objects.link(tob)
    tob.rotation_euler = (math.radians(90), math.radians(tilt), math.radians(rot_z))
    tob.location = center
    dg = bpy.context.evaluated_depsgraph_get()
    me = bpy.data.meshes.new_from_object(tob.evaluated_get(dg))
    me.transform(tob.matrix_world)
    ob = bpy.data.objects.new(name, me)
    bpy.context.collection.objects.link(ob)
    me.materials.clear()
    me.materials.append(mat)
    bpy.data.objects.remove(tob)
    me.polygons.foreach_set("use_smooth", [False] * len(me.polygons))
    return ob


def join(name, obs):
    bpy.ops.object.select_all(action="DESELECT")
    for o in obs:
        o.select_set(True)
    bpy.context.view_layer.objects.active = obs[0]
    bpy.ops.object.join()
    obs[0].name = name
    obs[0].data.name = name
    return obs[0]


FRONT = ((1, 0, 0), (0, 0, 1), (0, -1, 0))     # U = +X, V = +Z, N = kamera ki taraf

# chhati ka chaand: chhati ke aage, roen ke upar
_bv = BVHTree.FromPolygons([v.co.copy() for v in suit.data.vertices], [tuple(p.vertices) for p in suit.data.polygons])
_hit, _n, _, _ = _bv.ray_cast(Vector((-0.02, -3, 0.60)), Vector((0, 1, 0)))
MOON_C = _hit + Vector((0, -1, 0)) * (FUR_LEN * 0.55)
moon = flat_mesh("DK_Moon", sd2_moon, MOON_C, FRONT, 0.070, 0.010, 0.008, M_GOLD, res=0.0035, tris=2200)
mv = moon.data.vertices
# chaand ko chhati ki golaai par thoda moro
for v in mv:
    dx = v.co.x - MOON_C.x
    dz = v.co.z - MOON_C.z
    v.co.y += (dx * dx + dz * dz) * 1.6

# ----- props
ZZZ_C = Vector((0.42, -0.10, 1.84))
zz = [text_mesh("z%d" % i, "Z", ZZZ_C + Vector((0.115 * i, 0, 0.13 * i)), 0.14 + 0.04 * i, M_ZZZ, rot_z=0,
                tilt=-12) for i in range(3)]
prop_zzz = join("Prop_Zzz", zz)
Q_C = Vector((0.44, -0.12, 1.88))
prop_q = text_mesh("Prop_Q", "?", Q_C, 0.36, M_Q, depth=0.026)
EX_C = Vector((0.38, -0.12, 1.88))
prop_excl = join("Prop_Excl", [text_mesh("e1", "!", EX_C + Vector((-0.05, 0, 0)), 0.34, M_EXCL, depth=0.026, tilt=-8),
                               text_mesh("e2", "!", EX_C + Vector((0.07, 0, 0.018)), 0.34, M_EXCL, depth=0.026, tilt=-16)])
ANG_C = Vector((0.37, -0.30, 1.62))
prop_anger = flat_mesh("Prop_Anger", sd2_anger, ANG_C, FRONT, 0.092, 0.011, 0.007, M_ANGER, res=0.004, tris=1500)
HE_C = Vector((0.40, -0.16, 1.74))
prop_hearts = join("Prop_Hearts", [
    flat_mesh("h1", sd2_heart, HE_C, FRONT, 0.080, 0.010, 0.008, M_PINK, res=0.004, tris=700),
    flat_mesh("h2", sd2_heart, HE_C + Vector((0.11, 0, -0.11)), FRONT, 0.058, 0.008, 0.007, M_PINK, res=0.0035, tris=500)])
hearteyes = []
for s in (1, -1):
    c = face_point(s * EYE_X, EYE_Z + 0.004, 0.022)
    hearteyes.append(flat_mesh("he%d" % s, sd2_heart, c, FRONT, 0.092, 0.008, 0.010, M_HEART, res=0.003, tris=900))
prop_hearteyes = join("Prop_HeartEyes", hearteyes)
TEAR_C = face_point(0, EYE_Z - 0.06, 0.012)
tears = []
for s in (1, -1):
    for k in range(3):
        c = face_point(s * (EYE_X + 0.006), EYE_Z - 0.050 - 0.028 * k, 0.010 + 0.002 * k)
        tears.append(flat_mesh("t%d%d" % (s, k), lambda u, v: np.hypot(u, v * 0.75) - 1.0, c, FRONT,
                               0.020 - 0.002 * k, 0.005, 0.004, M_TEAR, res=0.0025, tris=200))
prop_tears = join("Prop_Tears", tears)
STAR_C = Vector((0.0, -0.66, 0.70))
prop_star = flat_mesh("Prop_Star", sd2_star, STAR_C, FRONT, 0.16, 0.035, 0.03, M_STAR, res=0.006, tris=2400)
SPK_C = Vector((-0.30, -0.62, 0.86))
prop_sparkle = join("Prop_Sparkle", [
    flat_mesh("s1", sd2_sparkle, SPK_C, FRONT, 0.055, 0.004, 0.003, M_STAR, res=0.0028, tris=300),
    flat_mesh("s2", sd2_sparkle, SPK_C + Vector((0.085, 0, 0.075)), FRONT, 0.035, 0.004, 0.003, M_STAR, res=0.0025, tris=200)])

# ================================================================= RIG
rig = bpy.data.objects.new("DK_Rig", bpy.data.armatures.new("DK_Rig"))
bpy.context.collection.objects.link(rig)
bpy.context.view_layer.objects.active = rig
rig.select_set(True)
bpy.ops.object.mode_set(mode="EDIT")
eb = rig.data.edit_bones


def bone(name, h, t, parent=None, connect=False):
    b = eb.new(name)
    b.head, b.tail = Vector(h), Vector(t)
    if parent:
        b.parent = eb[parent]
        b.use_connect = connect
    return b


bone("root", (0, 0, 0), (0, -0.25, 0))
bone("hips", (0, 0, 0.28), (0, 0, 0.62), "root")
bone("chest", (0, 0, 0.62), (0, 0, 0.95), "hips", True)
bone("head", (0, 0, 0.95), (0, 0, 1.80), "chest", True)
for s in (1, -1):
    sfx = ".L" if s > 0 else ".R"
    c, n, R = EARS[s]
    base = c - n * 0.06
    bone("ear" + sfx, base, c + n * 0.10, "head")
    S = Vector((s * SHOULDER[0], SHOULDER[1], SHOULDER[2]))
    E = Vector((s * ELBOW[0], ELBOW[1], ELBOW[2]))
    P = Vector((s * PAW[0], PAW[1], PAW[2]))
    bone("upperarm" + sfx, S, E, "chest")
    bone("forearm" + sfx, E, P, "upperarm" + sfx, True)
    bone("hand" + sfx, P, P + (P - E).normalized() * 0.11, "forearm" + sfx, True)
    bone("leg" + sfx, (s * 0.165, -0.02, 0.30), (s * 0.165, -0.05, 0.0), "hips")
bone("prop_zzz", ZZZ_C, ZZZ_C + Vector((0, 0, 0.1)), "head")
bone("prop_q", Q_C, Q_C + Vector((0, 0, 0.1)), "head")
bone("prop_excl", EX_C, EX_C + Vector((0, 0, 0.1)), "head")
bone("prop_anger", ANG_C, ANG_C + Vector((0, 0, 0.1)), "head")
bone("prop_hearts", HE_C, HE_C + Vector((0, 0, 0.1)), "head")
bone("prop_hearteyes", (0, -0.45, EYE_Z), (0, -0.45, EYE_Z + 0.1), "head")
bone("prop_tears", TEAR_C, TEAR_C + Vector((0, 0, 0.1)), "head")
bone("prop_star", STAR_C, STAR_C + Vector((0, 0, 0.1)), "chest")
bone("prop_sparkle", SPK_C, SPK_C + Vector((0, 0, 0.1)), "chest")
hR = eb["hand.R"]
bone("prop_vsign", hR.head, hR.tail, "hand.R")
bpy.ops.object.mode_set(mode="OBJECT")
BONES = {b.name: (b.head_local.copy(), b.tail_local.copy()) for b in rig.data.bones}

# V ki do ungliyan (hand.R ki disha me) - prop_vsign se
hH, hT = BONES["hand.R"]
fdir = (hT - hH).normalized()
side_ax = fdir.cross(Vector((0, -1, 0))).normalized()


def vsign_sdf(P):
    d = np.full(len(P), 9.0)
    tip0 = hH + fdir * 0.085
    for k in (-1, 1):
        dirk = (fdir + side_ax * 0.30 * k).normalized()
        a = tip0 + side_ax * 0.030 * k - fdir * 0.02
        b = a + dirk * 0.125
        d = np.minimum(d, sd_capsule(P, a, b, 0.033, 0.028))
    return d


lo = hH - Vector((0.25, 0.25, 0.25))
hi = hH + Vector((0.25, 0.25, 0.25))
prop_vsign = mesh_from_sdf("Prop_VSign", vsign_sdf, lo, hi, 0.005, M_FUR_BASE, smooth_iter=2, target_tris=900)


def bind(ob, weight_fn):
    names = [b.name for b in rig.data.bones if b.name != "root"]
    groups = {n: ob.vertex_groups.new(name=n) for n in names}
    for v in ob.data.vertices:
        ws = weight_fn(v.co)
        tot = sum(ws.values()) or 1.0
        for n, w in ws.items():
            if w > 1e-4:
                groups[n].add([v.index], w / tot, "REPLACE")
    ob.parent = rig
    m = ob.modifiers.new("Armature", "ARMATURE")
    m.object = rig


def suit_w(co):
    z = co.z
    head = smoothstep(0.86, 1.06, z)
    hips = 1 - smoothstep(0.45, 0.78, z)
    chest = max(0.0, 1 - head - hips)
    w = {"hips": hips, "chest": chest, "head": head}
    for s in (1, -1):
        c, n, R = EARS[s]
        d = (co - c).length
        e = 1 - smoothstep(0.08, 0.16, d)
        if e > 0 and co.z > 1.6:
            sfx = ".L" if s > 0 else ".R"
            w = {k: v * (1 - e) for k, v in w.items()}
            w["ear" + sfx] = e
    return w


def arm_w(sfx):
    S, _ = BONES["upperarm" + sfx]
    E, _ = BONES["forearm" + sfx]
    P, _ = BONES["hand" + sfx]

    def proj(co, a, b):
        ab = b - a
        return (co - a).dot(ab) / ab.length_squared

    def fn(co):
        tu = proj(co, S, E)
        tf = proj(co, E, P)
        if tu < 0.0:
            return {"upperarm" + sfx: 1.0, "chest": smoothstep(0.0, -0.6, tu)}
        we = smoothstep(0.70, 1.15, tu)
        wh = smoothstep(0.55, 1.1, tf)
        return {"upperarm" + sfx: (1 - we) * (1 - wh), "forearm" + sfx: we * (1 - wh), "hand" + sfx: wh}
    return fn


bind(suit, suit_w)
for s in (1, -1):
    sfx = ".L" if s > 0 else ".R"
    bind(arms[s], arm_w(sfx))
    bind(legs[s], lambda co, sfx=sfx: {"leg" + sfx: 1 - smoothstep(0.24, 0.34, co.z),
                                         "hips": smoothstep(0.24, 0.34, co.z)})
for ob in (face, eye_L, eye_R, mouth, brows):
    bind(ob, lambda co: {"head": 1.0})
bind(moon, lambda co: {"chest": 1.0})
for ob, b in ((prop_zzz, "prop_zzz"), (prop_q, "prop_q"), (prop_excl, "prop_excl"), (prop_anger, "prop_anger"),
              (prop_hearts, "prop_hearts"), (prop_hearteyes, "prop_hearteyes"), (prop_tears, "prop_tears"),
              (prop_star, "prop_star"), (prop_sparkle, "prop_sparkle"), (prop_vsign, "prop_vsign")):
    bind(ob, lambda co, b=b: {b: 1.0})


# ================================================================= fur shells
def fur_uv(ob):
    bpy.ops.object.select_all(action="DESELECT")
    ob.select_set(True)
    bpy.context.view_layer.objects.active = ob
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.uv.smart_project(angle_limit=math.radians(60), island_margin=0.003, scale_to_bounds=False)
    bpy.ops.object.mode_set(mode="OBJECT")
    me = ob.data
    uvl = me.uv_layers.active.data
    aw = au = 0.0
    for p in me.polygons:
        aw += p.area
        idx = list(p.loop_indices)
        uv = [Vector((uvl[i].uv.x, uvl[i].uv.y, 0)) for i in idx]
        for k in range(1, len(uv) - 1):
            au += abs((uv[k] - uv[0]).cross(uv[k + 1] - uv[0]).z) * 0.5
    s = math.sqrt(aw / max(au, 1e-12)) / FUR_TILE
    for d in uvl:
        d.uv = d.uv * s


def fur_mask(co):
    """Chehre ke chhed ke paas roen chhote, chhed ke andar (chehre ke peeche wali satah) bilkul nahi."""
    if co.y > FACE_C[1] + 0.12:
        return 1.0
    e = math.sqrt((co.x / OPEN_RX) ** 2 + ((co.z - OPEN_Z) / OPEN_RZ) ** 2)
    return smoothstep(1.02, 1.30, e)


def furify(ob, length=FUR_LEN, masked=False):
    fur_uv(ob)
    me = ob.data
    me.materials.clear()
    me.materials.append(M_FUR_BASE)
    base = [(v.co.copy(), v.normal.copy(), fur_mask(v.co) if masked else 1.0) for v in me.vertices]
    out = []
    for i in range(SHELLS):
        t = (i + 1) / SHELLS
        sh = ob.copy()
        sh.data = ob.data.copy()
        sh.name = "%s_Fur%02d" % (ob.name, i + 1)
        bpy.context.collection.objects.link(sh)
        for v, (co, n, k) in zip(sh.data.vertices, base):
            L = length * k
            v.co = co + n * (L * t) + Vector((0, 0, -1)) * (L * 0.35 * t * t)
        if masked:
            import bmesh
            bm = bmesh.new()
            bm.from_mesh(sh.data)
            bm.verts.ensure_lookup_table()
            dead = [f for f in bm.faces if max(base[v.index][2] for v in f.verts) < 0.08]
            bmesh.ops.delete(bm, geom=dead, context="FACES")
            bm.to_mesh(sh.data)
            bm.free()
        sh.data.materials.clear()
        sh.data.materials.append(M_FUR[i])
        out.append(sh)
    return out


for ob in [suit] + list(arms.values()) + list(legs.values()):
    furify(ob, FUR_LEN if ob is suit else FUR_LEN * 0.85, masked=ob is suit)
# V ki ungli par roen nahi (bahut chhoti) - sirf base fur texture
fur_uv(prop_vsign)

# ================================================================= ANIMATIONS
for pb in rig.pose.bones:
    pb.rotation_mode = "QUATERNION"


def W(pbname, axis_world, deg):
    b = rig.data.bones[pbname]
    M = b.matrix_local.to_3x3()
    ax = (M.inverted() @ Vector(axis_world)).normalized()
    return Quaternion(ax, math.radians(deg))


def wloc(pbname, v):
    """World disha ka khiskaav -> bone local."""
    b = rig.data.bones[pbname]
    return b.matrix_local.to_3x3().inverted() @ Vector(v)


UP = (0, 0, 1)
PITCH = (1, 0, 0)      # +deg = aage jhukna (sir neeche, chehra -Y)... dekho neeche
ROLL = (0, 1, 0)


def fwd(b, deg):
    """Haath / pair ko aage (-Y) uthao: deg > 0 = aage."""
    return W(b, PITCH, -deg)


def out_(b, side, deg):
    """Haath bagal se bahar/upar: deg > 0 = bahar."""
    return W(b, ROLL, -side * deg)


def bend_in(b, side, deg):
    """Kohni andar ki taraf (chhati ke aage) - Z ke ird-gird."""
    return W(b, UP, -side * deg)


def lean(b, deg):
    """Shareer aage jhuke (deg > 0)."""
    return W(b, PITCH, deg)


def tilt(b, deg):
    """Sir/shareer tircha (deg > 0 = kirdaar ki baayin taraf, +X)."""
    return W(b, ROLL, deg)


def turn(b, deg):
    return W(b, UP, deg)


def breath(s):
    return Vector((1 + s * 0.6, 1 + s, 1 + s * 0.6))


def Q(*qs):
    r = Quaternion()
    for q in qs:
        r = r @ q
    return r


def make_action(name, length, frames_fn, step=2):
    """frames_fn(t in [0,1]) -> {bone: {'rot','loc','scale'}}. Har `step` frame par key, loop ka aakhri = pehla."""
    act = bpy.data.actions.new(name)
    act.use_fake_user = True
    rig.animation_data_create()
    rig.animation_data.action = act
    fr = list(range(1, length + 1, step))
    if fr[-1] != length:
        fr.append(length)
    used = set()
    samples = []
    for f in fr:
        t = (f - 1) / (length - 1)
        d = frames_fn(t)
        samples.append((f, d))
        used.update(d.keys())
    for b in used:
        pb = rig.pose.bones[b]
        for f, d in samples:
            k = d.get(b, {})
            pb.rotation_quaternion = k.get("rot", Quaternion())
            pb.location = k.get("loc", Vector())
            pb.scale = k.get("scale", Vector((1, 1, 1)))
            pb.keyframe_insert("rotation_quaternion", frame=f)
            pb.keyframe_insert("location", frame=f)
            pb.keyframe_insert("scale", frame=f)
    act.frame_range = (1, length)
    for fc in act.fcurves:
        for kp in fc.keyframe_points:
            kp.interpolation = "BEZIER"
            kp.easing = "AUTO"
    return act


TAU = 2 * math.pi


def sn(t, k=1.0, ph=0.0):
    return math.sin(TAU * (k * t + ph))


def env(t, a, b):
    """0 -> 1 (a tak) ... 1 -> 0 (b ke baad): ek baar wali harkat ka ghulna."""
    return smoothstep(0, a, t) * (1 - smoothstep(b, 1, t))


def rest_arms(sw=0.0):
    return {"upperarm.L": {"rot": out_("upperarm.L", 1, 3 + sw)}, "upperarm.R": {"rot": out_("upperarm.R", -1, 3 + sw)}}


# ---- Idle (4 s): saans, halka jhoolna, kaan
def a_idle(t):
    b = 0.5 - 0.5 * math.cos(TAU * t * 2)
    d = rest_arms(1.5 * b)
    d.update({
        "chest": {"scale": breath(0.016 * b)},
        "hips": {"rot": tilt("hips", 1.6 * sn(t))},
        "head": {"rot": Q(tilt("head", -1.4 * sn(t)), lean("head", 1.2 * b))},
        "ear.L": {"rot": tilt("ear.L", 4 * max(0, sn(t, 1, 0.1)) ** 6)},
        "ear.R": {"rot": tilt("ear.R", -4 * max(0, sn(t, 1, 0.6)) ** 6)},
    })
    return d


make_action("Idle", 120, a_idle)


# ---- Walk (1 s loop): jagah par chalna (khidki khud chalti hai)
def a_walk(t):
    ph = sn(t)
    bob = abs(math.sin(TAU * t))
    return {
        "hips": {"loc": wloc("hips", (0, 0, 0.028 * bob)), "rot": Q(tilt("hips", 5 * ph), lean("hips", 4))},
        "chest": {"rot": tilt("chest", -2 * ph)},
        "head": {"rot": Q(tilt("head", -3 * ph), lean("head", -3))},
        "leg.L": {"rot": fwd("leg.L", 28 * ph)},
        "leg.R": {"rot": fwd("leg.R", -28 * ph)},
        "upperarm.L": {"rot": Q(fwd("upperarm.L", -20 * ph), out_("upperarm.L", 1, 6))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 20 * ph), out_("upperarm.R", -1, 6))},
    }


make_action("Walk", 30, a_walk, step=1)


# ---- Sit (3 s loop): baitha, pair aage
def a_sit(t):
    b = 0.5 - 0.5 * math.cos(TAU * t)
    return {
        "hips": {"loc": wloc("hips", (0, 0.04, -0.15)), "rot": lean("hips", -10)},
        "chest": {"rot": lean("chest", 6), "scale": breath(0.014 * b)},
        "head": {"rot": Q(lean("head", 6), tilt("head", 4 * sn(t)))},
        "leg.L": {"rot": Q(fwd("leg.L", 85), out_("leg.L", 1, 10))},
        "leg.R": {"rot": Q(fwd("leg.R", 85), out_("leg.R", -1, 10))},
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 30), out_("upperarm.L", 1, -4))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 30), out_("upperarm.R", -1, -4))},
        "forearm.L": {"rot": fwd("forearm.L", 20)},
        "forearm.R": {"rot": fwd("forearm.R", 20)},
    }


make_action("Sit", 90, a_sit)

LIE_HIPS = {"loc": wloc("hips", (0, -0.05, 0.10)), "rot": lean("hips", 82)}


# ---- LieAwake (4 s): pet ke bal, sir upar, pair hilte
def a_lie_awake(t):
    k = sn(t, 2)
    return {
        "hips": LIE_HIPS,
        "chest": {"rot": lean("chest", -10), "scale": breath(0.012 * (0.5 + 0.5 * k))},
        "head": {"rot": Q(lean("head", -62), tilt("head", 6 * sn(t)))},
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 150), out_("upperarm.L", 1, 8))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 150), out_("upperarm.R", -1, 8))},
        "forearm.L": {"rot": fwd("forearm.L", 30)},
        "forearm.R": {"rot": fwd("forearm.R", 30)},
        "leg.L": {"rot": fwd("leg.L", -50 - 25 * sn(t, 2))},
        "leg.R": {"rot": fwd("leg.R", -50 + 25 * sn(t, 2))},
    }


make_action("LieAwake", 120, a_lie_awake)


# ---- Sleep (4 s): pet ke bal sota, gaal zameen par, dheemi saans
def a_sleep(t):
    b = 0.5 - 0.5 * math.cos(TAU * t)
    return {
        "hips": LIE_HIPS,
        "chest": {"rot": lean("chest", -6), "scale": breath(0.03 * b)},
        "head": {"rot": Q(lean("head", -38), tilt("head", 22), turn("head", 10))},
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 120), out_("upperarm.L", 1, 20))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 120), out_("upperarm.R", -1, 20))},
        "leg.L": {"rot": fwd("leg.L", -12)},
        "leg.R": {"rot": fwd("leg.R", -12)},
    }


make_action("Sleep", 120, a_sleep)


# ---- Wave (2 s): daayaan haath upar, hilana
def a_wave(t):
    e = env(t, 0.18, 0.82)
    w = sn(t, 3) * e
    return {
        "upperarm.R": {"rot": Q(out_("upperarm.R", -1, 150 * e), fwd("upperarm.R", 10 * e))},
        "forearm.R": {"rot": out_("forearm.R", -1, 28 * w)},
        "hand.R": {"rot": out_("hand.R", -1, 18 * w)},
        "upperarm.L": {"rot": out_("upperarm.L", 1, 4)},
        "head": {"rot": Q(tilt("head", -8 * e), lean("head", -3 * e))},
        "hips": {"rot": tilt("hips", 4 * w)},
    }


make_action("Wave", 60, a_wave, step=1)


# ---- Wink (1.4 s): sir tircha, halka jhukna (aankh = WinkL code se)
def a_wink(t):
    e = env(t, 0.25, 0.75)
    d = rest_arms()
    d.update({"head": {"rot": Q(tilt("head", 10 * e), lean("head", 4 * e))}, "hips": {"rot": tilt("hips", 4 * e)}})
    return d


make_action("Wink", 42, a_wink)


# ---- Victory (2.2 s): daayaan haath chehre ke paas, V (ungliyan = prop_vsign code se)
def a_victory(t):
    e = env(t, 0.2, 0.8)
    return {
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 70 * e), out_("upperarm.R", -1, 70 * e))},
        "forearm.R": {"rot": Q(bend_in("forearm.R", -1, 30 * e), out_("forearm.R", -1, 50 * e))},
        "hand.R": {"rot": out_("hand.R", -1, 10 * e * sn(t, 2))},
        "upperarm.L": {"rot": out_("upperarm.L", 1, 4)},
        "head": {"rot": Q(tilt("head", -9 * e), lean("head", 3 * e))},
        "hips": {"rot": tilt("hips", -3 * e)},
    }


make_action("Victory", 66, a_victory)


# ---- Peek (3 s loop): kinaare ke peeche se jhaankna. side = +1 -> kirdaar ki baayin (+X, dekhne wale ki daayin) taraf jhuke
def a_peek(side):
    sfx = ".L" if side > 0 else ".R"

    def fn(t):
        k = sn(t)
        return {
            "hips": {"rot": tilt("hips", side * 16), "loc": wloc("hips", (side * 0.04, 0, 0))},
            "chest": {"rot": tilt("chest", side * 8)},
            "head": {"rot": Q(tilt("head", side * (14 + 5 * k)), lean("head", 4))},
            "upperarm" + sfx: {"rot": Q(out_("upperarm" + sfx, side, 75), fwd("upperarm" + sfx, 25))},
            "forearm" + sfx: {"rot": out_("forearm" + sfx, side, 35)},
            "upperarm" + (".R" if side > 0 else ".L"): {"rot": out_("upperarm" + (".R" if side > 0 else ".L"), -side, 2)},
        }
    return fn


make_action("PeekL", 90, a_peek(1))
make_action("PeekR", 90, a_peek(-1))


# ---- Yawn (2.6 s): muh par haath, sir peeche (muh = MouthO code se)
def a_yawn(t):
    e = env(t, 0.25, 0.8)
    return {
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 75 * e), out_("upperarm.R", -1, 10 * e))},
        "forearm.R": {"rot": Q(bend_in("forearm.R", -1, 55 * e), fwd("forearm.R", 35 * e))},
        "upperarm.L": {"rot": Q(out_("upperarm.L", 1, 25 * e), fwd("upperarm.L", -5 * e))},
        "head": {"rot": Q(lean("head", -10 * e), tilt("head", -5 * e))},
        "chest": {"scale": breath(0.03 * e)},
    }


make_action("Yawn", 78, a_yawn)


# ---- Stretch (2.6 s): angdaai - dono haath upar, panjon par
def a_stretch(t):
    e = env(t, 0.3, 0.75)
    return {
        "upperarm.L": {"rot": out_("upperarm.L", 1, 165 * e)},
        "upperarm.R": {"rot": out_("upperarm.R", -1, 165 * e)},
        "forearm.L": {"rot": out_("forearm.L", 1, 10 * e)},
        "forearm.R": {"rot": out_("forearm.R", -1, 10 * e)},
        "hips": {"loc": wloc("hips", (0, 0, 0.04 * e)), "rot": lean("hips", -6 * e)},
        "chest": {"rot": lean("chest", -6 * e), "scale": breath(0.04 * e)},
        "head": {"rot": lean("head", -12 * e)},
        "leg.L": {"rot": fwd("leg.L", -8 * e)},
        "leg.R": {"rot": fwd("leg.R", -8 * e)},
    }


make_action("Stretch", 78, a_stretch)


# ---- Laugh (1.4 s): khilkhilaakar do baar uchhalna
def a_laugh(t):
    j = max(0.0, math.sin(TAU * t * 2)) if t < 0.92 else 0.0
    sq = max(0.0, -math.sin(TAU * t * 2)) * 0.5
    e = env(t, 0.12, 0.85)
    return {
        "hips": {"loc": wloc("hips", (0, 0, 0.16 * j)), "scale": Vector((1 + 0.06 * sq, 1 + 0.06 * sq, 1 - 0.07 * sq))},
        "upperarm.L": {"rot": out_("upperarm.L", 1, (70 + 25 * j) * e)},
        "upperarm.R": {"rot": out_("upperarm.R", -1, (70 + 25 * j) * e)},
        "forearm.L": {"rot": out_("forearm.L", 1, 20 * e)},
        "forearm.R": {"rot": out_("forearm.R", -1, 20 * e)},
        "head": {"rot": Q(lean("head", -8 * e), tilt("head", 5 * sn(t, 3) * e))},
        "leg.L": {"rot": fwd("leg.L", 18 * j)},
        "leg.R": {"rot": fwd("leg.R", 10 * j)},
    }


make_action("Laugh", 42, a_laugh, step=1)


# ---- Angry (2 s loop): haath baandhkar, munh pher, pair thapthapana
def a_angry(t):
    tap = max(0.0, math.sin(TAU * t * 2)) ** 2
    return {
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 55), bend_in("upperarm.L", 1, 25))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 50), bend_in("upperarm.R", -1, 25))},
        "forearm.L": {"rot": bend_in("forearm.L", 1, 95)},
        "forearm.R": {"rot": bend_in("forearm.R", -1, 88)},
        "head": {"rot": Q(turn("head", -14), lean("head", 7), tilt("head", 3 * sn(t)))},
        "hips": {"rot": turn("hips", -8)},
        "leg.R": {"rot": fwd("leg.R", -12 * tap)},
        "chest": {"scale": breath(0.012 * tap)},
    }


make_action("Angry", 60, a_angry)


# ---- Furious (1.6 s loop): mutthi upar, pair patakna
def a_furious(t):
    st = abs(math.sin(TAU * t * 2))
    return {
        "upperarm.L": {"rot": Q(out_("upperarm.L", 1, 85 + 12 * st), fwd("upperarm.L", 25))},
        "upperarm.R": {"rot": Q(out_("upperarm.R", -1, 85 + 12 * st), fwd("upperarm.R", 25))},
        "forearm.L": {"rot": out_("forearm.L", 1, 40 * st)},
        "forearm.R": {"rot": out_("forearm.R", -1, 40 * st)},
        "hips": {"loc": wloc("hips", (0, 0, 0.05 * st)), "rot": lean("hips", 6)},
        "head": {"rot": Q(lean("head", 4), tilt("head", 6 * sn(t, 2)))},
        "leg.L": {"rot": fwd("leg.L", 12 * st)},
    }


make_action("Furious", 48, a_furious, step=1)


# ---- Love (2.4 s loop): gaalon par haath, jhoomna (dil wali aankhein code se)
def a_love(t):
    s = sn(t)
    return {
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 62), bend_in("upperarm.L", 1, 18))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 62), bend_in("upperarm.R", -1, 18))},
        "forearm.L": {"rot": Q(bend_in("forearm.L", 1, 55), fwd("forearm.L", 40))},
        "forearm.R": {"rot": Q(bend_in("forearm.R", -1, 55), fwd("forearm.R", 40))},
        "hips": {"rot": tilt("hips", 6 * s)},
        "head": {"rot": Q(tilt("head", 9 * s), lean("head", 5))},
        "chest": {"scale": breath(0.012 * (0.5 + 0.5 * s))},
    }


make_action("Love", 72, a_love)


# ---- Shy (2.4 s loop): muh par dono haath
def a_shy(t):
    s = sn(t)
    return {
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 70), bend_in("upperarm.L", 1, 28))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 70), bend_in("upperarm.R", -1, 28))},
        "forearm.L": {"rot": Q(bend_in("forearm.L", 1, 70), fwd("forearm.L", 35))},
        "forearm.R": {"rot": Q(bend_in("forearm.R", -1, 70), fwd("forearm.R", 35))},
        "hips": {"rot": Q(tilt("hips", 4 * s), turn("hips", 6 * s))},
        "head": {"rot": Q(lean("head", 10), tilt("head", -6 * s))},
    }


make_action("Shy", 72, a_shy)


# ---- Startle (1.2 s): chaunkkar uthna - uchhal, haath upar
def a_startle(t):
    j = math.sin(math.pi * min(t / 0.45, 1.0)) if t < 0.45 else 0.0
    e = env(t, 0.1, 0.7)
    return {
        "hips": {"loc": wloc("hips", (0, 0.03 * e, 0.14 * j)), "rot": lean("hips", -8 * e)},
        "upperarm.L": {"rot": Q(out_("upperarm.L", 1, 60 * e), fwd("upperarm.L", 30 * e))},
        "upperarm.R": {"rot": Q(out_("upperarm.R", -1, 60 * e), fwd("upperarm.R", 30 * e))},
        "head": {"rot": lean("head", -10 * e)},
        "leg.L": {"rot": fwd("leg.L", 20 * j)},
        "leg.R": {"rot": fwd("leg.R", -10 * j)},
    }


make_action("Startle", 36, a_startle, step=1)


# ---- Listen (3 s): sir halka tircha, aage jhuk kar dhyaan
def a_listen(t):
    s = sn(t)
    d = rest_arms()
    d.update({
        "hips": {"rot": lean("hips", 4)},
        "head": {"rot": Q(tilt("head", 13 + 2 * s), lean("head", 6))},
        "chest": {"scale": breath(0.01 * (0.5 + 0.5 * s))},
        "ear.L": {"rot": tilt("ear.L", 6)},
        "ear.R": {"rot": tilt("ear.R", -3)},
    })
    return d


make_action("Listen", 90, a_listen)


# ---- Think (3 s): thodi par haath, upar dekhna
def a_think(t):
    s = sn(t)
    return {
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 60), bend_in("upperarm.R", -1, 25))},
        "forearm.R": {"rot": Q(bend_in("forearm.R", -1, 70), fwd("forearm.R", 45))},
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 30), bend_in("upperarm.L", 1, 20))},
        "forearm.L": {"rot": bend_in("forearm.L", 1, 70)},
        "head": {"rot": Q(lean("head", -8), tilt("head", -8 + 3 * s))},
        "hips": {"rot": tilt("hips", 2 * s)},
    }


make_action("Think", 90, a_think)


# ---- Talk (2 s loop): haath-sir hilna (muh = awaaz se code)
def a_talk(t):
    return {
        "head": {"rot": Q(tilt("head", 5 * sn(t)), lean("head", 3 * sn(t, 2)))},
        "upperarm.L": {"rot": Q(out_("upperarm.L", 1, 22 + 14 * sn(t, 1, 0.1)), fwd("upperarm.L", 22 + 10 * sn(t, 2)))},
        "upperarm.R": {"rot": Q(out_("upperarm.R", -1, 18 + 14 * sn(t, 1, 0.55)), fwd("upperarm.R", 18 + 10 * sn(t, 2, 0.3)))},
        "forearm.L": {"rot": fwd("forearm.L", 25 + 15 * sn(t, 2))},
        "forearm.R": {"rot": fwd("forearm.R", 25 + 15 * sn(t, 2, 0.4))},
        "chest": {"scale": breath(0.012 * (0.5 + 0.5 * sn(t, 2)))},
        "hips": {"rot": tilt("hips", 2 * sn(t))},
    }


make_action("Talk", 60, a_talk)


# ---- Happy (1.2 s loop): khushi me haath upar, halka uchhal
def a_happy(t):
    j = abs(math.sin(TAU * t))
    return {
        "hips": {"loc": wloc("hips", (0, 0, 0.05 * j))},
        "upperarm.L": {"rot": Q(out_("upperarm.L", 1, 110 + 15 * j), fwd("upperarm.L", 15))},
        "upperarm.R": {"rot": Q(out_("upperarm.R", -1, 110 + 15 * j), fwd("upperarm.R", 15))},
        "forearm.L": {"rot": out_("forearm.L", 1, 15)},
        "forearm.R": {"rot": out_("forearm.R", -1, 15)},
        "head": {"rot": Q(lean("head", -5), tilt("head", 5 * sn(t)))},
    }


make_action("Happy", 36, a_happy)


# ---- Sad (3 s loop): aankhon par haath, sir neeche
def a_sad(t):
    s = sn(t, 2)
    return {
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 78), bend_in("upperarm.L", 1, 22))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 78), bend_in("upperarm.R", -1, 22))},
        "forearm.L": {"rot": Q(bend_in("forearm.L", 1, 50), fwd("forearm.L", 50))},
        "forearm.R": {"rot": Q(bend_in("forearm.R", -1, 50), fwd("forearm.R", 50))},
        "head": {"rot": Q(lean("head", 12), tilt("head", 2 * s))},
        "chest": {"rot": lean("chest", 6), "scale": breath(0.015 * abs(s))},
        "hips": {"loc": wloc("hips", (0, 0, -0.01 * abs(s)))},
    }


make_action("Sad", 90, a_sad)


# ---- Surprise (1.6 s loop): peeche jhuk, haath thodi ke paas
def a_surprise(t):
    s = sn(t)
    return {
        "hips": {"rot": lean("hips", -6), "loc": wloc("hips", (0, 0, 0.02))},
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 65), bend_in("upperarm.L", 1, 15))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 65), bend_in("upperarm.R", -1, 15))},
        "forearm.L": {"rot": Q(bend_in("forearm.L", 1, 40), fwd("forearm.L", 45))},
        "forearm.R": {"rot": Q(bend_in("forearm.R", -1, 40), fwd("forearm.R", 45))},
        "head": {"rot": Q(lean("head", -8), tilt("head", 2 * s))},
    }


make_action("Surprise", 48, a_surprise)


# ---- StarHold (2 s loop): dono haath se chamakta taara chhati ke aage
def a_star(t):
    s = sn(t)
    return {
        "upperarm.L": {"rot": Q(fwd("upperarm.L", 48), bend_in("upperarm.L", 1, 22))},
        "upperarm.R": {"rot": Q(fwd("upperarm.R", 48), bend_in("upperarm.R", -1, 22))},
        "forearm.L": {"rot": Q(bend_in("forearm.L", 1, 45), fwd("forearm.L", 20))},
        "forearm.R": {"rot": Q(bend_in("forearm.R", -1, 45), fwd("forearm.R", 20))},
        "hips": {"rot": tilt("hips", 4 * s), "loc": wloc("hips", (0, 0, 0.015 * abs(s)))},
        "head": {"rot": Q(tilt("head", 6 * s), lean("head", 4))},
    }


make_action("StarHold", 60, a_star)


# ---- Held (1.2 s loop): ungli se uthaya - pair latakte, haath upar
def a_held(t):
    s = sn(t)
    return {
        "hips": {"rot": tilt("hips", 5 * s)},
        "leg.L": {"rot": fwd("leg.L", 18 * s)},
        "leg.R": {"rot": fwd("leg.R", -18 * s)},
        "upperarm.L": {"rot": out_("upperarm.L", 1, 55 + 10 * s)},
        "upperarm.R": {"rot": out_("upperarm.R", -1, 55 - 10 * s)},
        "head": {"rot": Q(lean("head", -6), tilt("head", -4 * s))},
    }


make_action("Held", 36, a_held)

rig.animation_data.action = None
for pb in rig.pose.bones:
    pb.rotation_quaternion = Quaternion()
    pb.location = Vector()
    pb.scale = Vector((1, 1, 1))

# ================================================================= सामने वाले हिस्सों की दिशा
# Filament पीछे देखती सतह नहीं बनाता (backface culling) - चेहरे के हिस्से सामने (-Y) देखें, वरना build रुके
for nm in ("DK_Face", "DK_Mouth", "DK_Eye_L", "DK_Eye_R", "DK_Brows"):
    me = bpy.data.objects[nm].data
    ny = sum(p.normal.y * p.area for p in me.polygons) / max(1e-9, sum(p.area for p in me.polygons))
    print("FRONT", nm, round(ny, 3))
    assert ny < -0.1, nm + " की सतह पीछे देख रही है (normal y=%.2f)" % ny

# ================================================================= EXPORT
bpy.ops.object.select_all(action="SELECT")
bpy.ops.export_scene.gltf(
    filepath=OUT,
    export_format="GLB",
    export_yup=True,
    export_apply=False,
    export_skins=True,
    export_morph=True,
    export_morph_normal=False,
    export_animations=True,
    export_animation_mode="ACTIONS",
    export_force_sampling=True,
    export_frame_step=1,
    export_def_bones=False,
    export_optimize_animation_size=True,
    export_vertex_color="MATERIAL",
    export_image_format="AUTO",
)
bpy.ops.wm.save_as_mainfile(filepath=OUT.replace(".glb", ".blend"))


# ================================================================= GLB post-process
def glb_read(p):
    with open(p, "rb") as f:
        data = f.read()
    _, _, _ = struct.unpack("<III", data[:12])
    off = 12
    js = bin_ = None
    while off < len(data):
        ln, ty = struct.unpack("<II", data[off:off + 8])
        chunk = data[off + 8:off + 8 + ln]
        if ty == 0x4E4F534A:
            js = json.loads(chunk.decode("utf-8"))
        elif ty == 0x004E4942:
            bin_ = chunk
        off += 8 + ln
    return js, bin_


def glb_write(p, js, bin_):
    j = json.dumps(js, separators=(",", ":")).encode("utf-8")
    j += b" " * ((4 - len(j) % 4) % 4)
    b = bin_ + b"\0" * ((4 - len(bin_) % 4) % 4)
    total = 12 + 8 + len(j) + 8 + len(b)
    with open(p, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(j), 0x4E4F534A))
        f.write(j)
        f.write(struct.pack("<II", len(b), 0x004E4942))
        f.write(b)


js, binb = glb_read(OUT)
for m in js.get("materials", []):
    nm = m.get("name", "")
    pbr = m.setdefault("pbrMetallicRoughness", {})
    if nm.startswith("Fur_L"):
        i = int(nm[5:])
        t = i / SHELLS
        m["alphaMode"] = "MASK"
        m["alphaCutoff"] = round(0.04 + 0.86 * t, 4)
        k = FUR_K0 + (1 - FUR_K0) * t          # jad gehri, sira chamakdaar
        pbr["baseColorFactor"] = [k, k, min(1.0, k * 1.04), 1.0]
        pbr["metallicFactor"] = 0.0
        pbr["roughnessFactor"] = 1.0
        m.pop("doubleSided", None)
    elif nm == "Fur_Base":
        m.pop("alphaMode", None)
        m.pop("alphaCutoff", None)
        pbr["baseColorFactor"] = [FUR_BASE_K, FUR_BASE_K, FUR_BASE_K * 1.04, 1.0]
        pbr["metallicFactor"] = 0.0
        pbr["roughnessFactor"] = 1.0
# prop_* haddiyon ki animation channels hatao (code inhe chalata hai)
prop_nodes = {i for i, n in enumerate(js["nodes"]) if n.get("name", "").startswith("prop_")}
for a in js.get("animations", []):
    keep = []
    remap = {}
    new_samp = []
    for ch in a["channels"]:
        if ch["target"].get("node") in prop_nodes:
            continue
        s = ch["sampler"]
        if s not in remap:
            remap[s] = len(new_samp)
            new_samp.append(a["samplers"][s])
        ch["sampler"] = remap[s]
        keep.append(ch)
    a["channels"] = keep
    a["samplers"] = new_samp
glb_write(OUT, js, binb)
print("EXPORTED", OUT, "shells", SHELLS)
