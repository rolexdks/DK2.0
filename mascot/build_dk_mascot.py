"""
DK Mascot (safed gol-matol bhaalu) - Blender 4.2 Python script.

Chalana:
  blender -b -P build_dk_mascot.py -- --out dk_mascot.glb
  (ya bpy module ke saath:  python build_dk_mascot.py --out dk_mascot.glb)

Banta hai:
  - Body (naashpaati jaisa, quad-mesh, vertex-color me gulaabi gaal)
  - 2 kaan, 2 aankhein (chamakdaar, highlight ke saath), muskaan wala muh
  - 2 haath (4 ungli + angootha), 2 pair  (SDF + marching cubes -> chikna)
  - Rig: root, hips, chest, head, upperarm/forearm/hand .L/.R, foot .L/.R
  - Shape keys:
      aankh:  Blink, EyesHappy, LookLeft, LookRight, LookUp, LookDown
      muh:    MouthOpen, MouthO, MouthWide, MouthPout
  - Animations (bone): Idle, Walk, Talk, Listen, Laugh, Sulk
  - GLB export (Filament gltfio ke liye; Y-up, skin + morph targets)

Coordinate: Blender Z-up, character ka chehra -Y taraf. Bayaan (.L) = +X.
"""
import math
import sys

import bpy  # noqa: E402  (bpy pehle, phir bmesh)
import bmesh
import numpy as np
from mathutils import Matrix, Quaternion, Vector
from mathutils.bvhtree import BVHTree

try:
    from skimage.measure import marching_cubes
except ImportError:  # pragma: no cover
    marching_cubes = None

# ----------------------------------------------------------------- args
argv = sys.argv
argv = argv[argv.index("--") + 1:] if "--" in argv else argv[1:]
OUT = "dk_mascot.glb"
for i, a in enumerate(argv):
    if a == "--out" and i + 1 < len(argv):
        OUT = argv[i + 1]

# ----------------------------------------------------------------- reset
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.fps = 30

# ----------------------------------------------------------------- palette
WHITE = (0.955, 0.940, 0.955)
CREAM = (0.955, 0.905, 0.840)
BLUSH = (0.985, 0.470, 0.560)
EYE_OUT = (0.040, 0.016, 0.009)
EYE_IN = (0.002, 0.0015, 0.0015)
HILITE = (1.0, 1.0, 1.0)
MOUTH = (0.110, 0.030, 0.022)
TONGUE = (0.930, 0.420, 0.470)


# ================================================================= helpers
def lerp(a, b, t):
    return a + (b - a) * t


def smoothstep(e0, e1, x):
    t = min(max((x - e0) / (e1 - e0), 0.0), 1.0)
    return t * t * (3 - 2 * t)


def sgnpow(v, p):
    return math.copysign(abs(v) ** p, v)


def make_material(name, rough=0.5, coat=0.0, sss=0.0, emission=0.0, spec=0.5, solid=None):
    """Principled BSDF. solid=None -> vertex color (Col) base color; warna ek rang."""
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    m.use_backface_culling = True   # glTF: doubleSided=false (Filament me aadha fill-rate)
    nt = m.node_tree
    bsdf = nt.nodes["Principled BSDF"]
    if solid is not None:
        bsdf.inputs["Base Color"].default_value = (*solid, 1.0)
    else:
        col = nt.nodes.new("ShaderNodeVertexColor")
        col.layer_name = "Col"
        nt.links.new(col.outputs["Color"], bsdf.inputs["Base Color"])
    bsdf.inputs["Roughness"].default_value = rough
    bsdf.inputs["Coat Weight"].default_value = coat
    bsdf.inputs["Coat Roughness"].default_value = 0.08
    bsdf.inputs["Specular IOR Level"].default_value = spec
    if sss > 0:
        bsdf.inputs["Subsurface Weight"].default_value = sss
        bsdf.inputs["Subsurface Radius"].default_value = (0.9, 0.75, 1.0)
        bsdf.inputs["Subsurface Scale"].default_value = 0.04
    if emission > 0 and solid is None:
        nt.links.new(col.outputs["Color"], bsdf.inputs["Emission Color"])
        bsdf.inputs["Emission Strength"].default_value = emission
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


# ================================================================= BODY
def smooth_interp(x, xs, ys):
    """Catmull-Rom (C1) interpolation - linear interp ke kinks se bachne ke liye."""
    n = len(xs)
    x = min(max(x, xs[0]), xs[-1])
    i = max(0, min(n - 2, int(np.searchsorted(xs, x) - 1)))
    t = (x - xs[i]) / (xs[i + 1] - xs[i])
    def m(k):
        k0, k1 = max(k - 1, 0), min(k + 1, n - 1)
        return (ys[k1] - ys[k0]) / (xs[k1] - xs[k0])
    h = xs[i + 1] - xs[i]
    t2, t3 = t * t, t * t * t
    return ((2 * t3 - 3 * t2 + 1) * ys[i] + (t3 - 2 * t2 + t) * h * m(i)
            + (-2 * t3 + 3 * t2) * ys[i + 1] + (t3 - t2) * h * m(i + 1))


def body_map(d):
    """Unit-sphere direction -> naashpaati shareer (pear)."""
    x, y, z = d
    zc, hh = 0.985, 0.865
    Z = zc + hh * sgnpow(z, 0.78 if z > 0 else 0.55)
    rw = smooth_interp(z, [-1, -0.7, -0.35, 0.0, 0.3, 0.6, 1.0],
                       [0.640, 0.665, 0.650, 0.592, 0.550, 0.536, 0.530])
    rd = rw * 0.86
    if y < 0:  # pet thoda aage
        rd *= 1.0 + 0.07 * math.exp(-((z + 0.30) / 0.42) ** 2)
    else:      # peeth thodi seedhi/gol
        rd *= 0.97
    return Vector((x * rw, y * rd, Z))


def build_body():
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=2.0)
    bmesh.ops.subdivide_edges(bm, edges=bm.edges[:], cuts=20, use_grid_fill=True)
    for v in bm.verts:
        # tan-warp -> grid sphere par barabar faile
        c = v.co
        w = Vector((math.tan(c.x * math.pi / 4), math.tan(c.y * math.pi / 4),
                    math.tan(c.z * math.pi / 4))).normalized()
        v.co = body_map(w)
    me = bpy.data.meshes.new("DK_Body")
    bm.to_mesh(me)
    bm.free()
    ob = bpy.data.objects.new("DK_Body", me)
    bpy.context.collection.objects.link(ob)
    sub = ob.modifiers.new("sub", "SUBSURF")
    sub.levels = sub.render_levels = 1
    apply_modifiers(ob)
    ob.data.polygons.foreach_set("use_smooth", [True] * len(ob.data.polygons))
    return ob


body = build_body()
bverts = [v.co.copy() for v in body.data.vertices]
bvh = BVHTree.FromPolygons(bverts, [tuple(p.vertices) for p in body.data.polygons])


def surf_front(x, z):
    """Saamne se ray -> body surface point + normal."""
    hit, n, _, _ = bvh.ray_cast(Vector((x, -3.0, z)), Vector((0, 1, 0)))
    if hit is None:
        raise RuntimeError(f"front ray miss {x},{z}")
    return hit, n


def surf_ray(o, d):
    hit, n, _, _ = bvh.ray_cast(Vector(o), Vector(d).normalized())
    return hit, n


# cheek centers
CHEEK = [surf_front(s * 0.345, 1.300)[0] for s in (1, -1)]

cols = []
for v in bverts:
    c = Vector(WHITE)
    # neeche halki lavender chhaya, upar halka ivory
    t = smoothstep(0.25, 1.6, v.z)
    c = c.lerp(Vector((0.935, 0.925, 0.985)), (1 - t) * 0.6)
    for ck in CHEEK:
        d = (v - ck).length
        w = math.exp(-(d * d) / (2 * 0.066 ** 2)) * 1.0
        c = c.lerp(Vector(BLUSH), w)
    cols.append(c)
attr = body.data.color_attributes.new("Col", "FLOAT_COLOR", "POINT")
flat = []
for c in cols:
    flat.extend((c.x, c.y, c.z, 1.0))
attr.data.foreach_set("color", flat)
M_BODY = make_material("DK_Skin", rough=0.48, coat=0.12, sss=0.15, spec=0.45)
M_LIMB = make_material("DK_SkinSolid", rough=0.48, coat=0.12, sss=0.15, spec=0.45, solid=WHITE)
M_EAR = make_material("DK_Ear", rough=0.48, coat=0.12, sss=0.15, spec=0.45, solid=CREAM)
body.data.materials.append(M_BODY)


# ================================================================= SDF tools
def sd_capsule(P, a, b, ra, rb):
    a, b = np.array(a), np.array(b)
    ba = b - a
    pa = P - a
    h = np.clip((pa @ ba) / (ba @ ba), 0, 1)
    r = ra + (rb - ra) * h
    return np.linalg.norm(pa - h[:, None] * ba, axis=1) - r


def sd_ellipsoid(P, c, r, R=None):
    Q = P - np.array(c)
    if R is not None:
        Q = Q @ np.array(R)  # world->local (R columns = local axes)
    r = np.array(r)
    k0 = np.linalg.norm(Q / r, axis=1)
    k1 = np.linalg.norm(Q / (r * r), axis=1)
    return k0 * (k0 - 1.0) / np.maximum(k1, 1e-9)


def smin(a, b, k):
    h = np.clip(0.5 + 0.5 * (b - a) / k, 0, 1)
    return b * (1 - h) + a * h - k * h * (1 - h)


def smax(a, b, k):
    return -smin(-a, -b, k)


def mesh_from_sdf(name, fn, lo, hi, res, color, mat, smooth_iter=6, decimate=0.4):
    lo, hi = np.array(lo, float), np.array(hi, float)
    n = np.ceil((hi - lo) / res).astype(int) + 1
    xs = [np.linspace(lo[i], hi[i], n[i]) for i in range(3)]
    G = np.stack(np.meshgrid(*xs, indexing="ij"), -1).reshape(-1, 3)
    vol = fn(G).reshape(n)
    sp = tuple((hi - lo) / (n - 1))
    v, f, _, _ = marching_cubes(vol, 0.0, spacing=sp)
    v = v + lo
    f = f[:, ::-1]  # outward winding
    ob = new_object(name, v, f, None, mat)
    if smooth_iter:
        m = ob.modifiers.new("sm", "SMOOTH")
        m.factor, m.iterations = 0.5, smooth_iter
    if decimate and decimate < 1:
        d = ob.modifiers.new("dec", "DECIMATE")
        d.ratio = decimate
    apply_modifiers(ob)
    ob.data.polygons.foreach_set("use_smooth", [True] * len(ob.data.polygons))
    return ob


# ================================================================= ARMS + HANDS
def arm_points(side):
    s = side
    def on(x, z, off, yhint=-1):
        hit, nrm = surf_ray((x, yhint * 3.0, z), (0, -yhint, 0))
        return hit + nrm * off
    S = on(s * 0.47, 1.17, 0.0) + Vector((s * 0.0, 0.10, 0.0))
    E = on(s * 0.50, 0.93, 0.040)
    H = on(s * 0.135, 1.07, 0.065)
    W = H + (E - H).normalized() * 0.075
    return S, E, W, H


def build_arm(side):
    S, E, W, H = arm_points(side)
    fwd = (H - W).normalized()                 # haath ki disha
    nrm = surf_front(H.x, H.z)[1]              # body se bahar
    up = fwd.cross(nrm).normalized()
    if up.z < 0:
        up = -up
    out = up.cross(fwd).normalized()
    R = np.array([list(fwd), list(out), list(up)]).T  # local axes as columns

    def fn(P):
        d = sd_capsule(P, S, E, 0.106, 0.101)
        d = smin(d, sd_capsule(P, E, W, 0.101, 0.092), 0.055)
        d = smin(d, sd_ellipsoid(P, H - fwd * 0.005, (0.101, 0.083, 0.106), R), 0.05)
        # 4 ungliyan - haath ke sire par, upar se neeche
        for i, dz in enumerate((0.060, 0.021, -0.018, -0.057)):
            base = H + fwd * 0.063 + up * dz - nrm * 0.004
            tip = base + fwd * 0.032 - nrm * 0.020
            rr = 0.031 if i in (1, 2) else 0.028
            d = smin(d, sd_capsule(P, base, tip, rr, rr * 0.92), 0.010)
        # angootha (upar)
        tb = H + up * 0.086 + fwd * 0.01 + out * 0.014
        d = smin(d, sd_capsule(P, H + up * 0.034, tb, 0.034, 0.030), 0.02)
        return d

    pts = [S, E, W, H]
    lo = [min(p[i] for p in pts) - 0.19 for i in range(3)]
    hi = [max(p[i] for p in pts) + 0.19 for i in range(3)]
    ob = mesh_from_sdf("DK_Arm_" + ("L" if side > 0 else "R"), fn, lo, hi, 0.0055,
                       WHITE, M_LIMB, smooth_iter=4, decimate=0.09)
    return ob, (S, E, W, H)


# ================================================================= FEET
def build_foot(side):
    c = Vector((side * 0.225, -0.10, 0.105))

    def fn(P):
        d = sd_ellipsoid(P, c, (0.165, 0.200, 0.125))
        d = smax(d, -(P[:, 2] - 0.0), 0.035)  # neeche se sapaat, gol kinara
        return d

    lo = c - Vector((0.22, 0.25, 0.2))
    hi = c + Vector((0.22, 0.25, 0.2))
    return mesh_from_sdf("DK_Foot_" + ("L" if side > 0 else "R"), fn, lo, hi, 0.006,
                         WHITE, M_LIMB, smooth_iter=4, decimate=0.14)


# ================================================================= EARS
def build_ear(side):
    hit, n = surf_ray((side * 0.335, 0.0, 4.0), (0, 0, -1))
    c = hit + n * 0.048
    z = n.normalized()
    x = Vector((1, 0, 0)) - z * z.x
    x.normalize()
    y = z.cross(x)
    R = np.array([list(x), list(y), list(z)]).T

    def fn(P):
        return sd_ellipsoid(P, c, (0.154, 0.116, 0.142), R)

    lo, hi = c - Vector((0.21,) * 3), c + Vector((0.21,) * 3)
    M = M_EAR
    return mesh_from_sdf("DK_Ear_" + ("L" if side > 0 else "R"), fn, lo, hi, 0.005,
                         CREAM, M, smooth_iter=3, decimate=0.13), c


# ================================================================= FACE decals
def decal_point(x, z, h):
    p, n = surf_front(x, z)
    return p + n * h


def disk_topology(rings, segs):
    """Centre vertex + rings. Return (uv list, faces)."""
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


EYE_Z = 1.400
EYE_X = 0.205
EYE_RX, EYE_RZ = 0.079, 0.089


def eye_state(side, key):
    """Return params for one eye in a given shape-key state."""
    p = dict(cx=side * EYE_X, cz=EYE_Z, rx=EYE_RX, rz=EYE_RZ, curve=0.0,
             h=0.026, hl=1.0, hx=0.0, hz=0.0, thin=False)
    if key == "Blink":
        p.update(rz=0.0120, curve=0.022, h=0.005, hl=0.0, cz=EYE_Z - 0.03, thin=True)
    elif key == "EyesHappy":
        p.update(rz=0.0130, curve=-0.036, h=0.005, hl=0.0, cz=EYE_Z + 0.005, thin=True)
    elif key == "LookLeft":   # character ki baayin taraf (+X)
        p.update(hx=0.020)
    elif key == "LookRight":
        p.update(hx=-0.020)
    elif key == "LookUp":
        p.update(hz=0.018)
    elif key == "LookDown":
        p.update(hz=-0.016)
    return p


def build_eye(side):
    R1, S1 = 10, 48       # eye disk
    R2, S2 = 4, 20        # highlight disks
    uv_e, f_e = disk_topology(R1, S1)
    uv_h, f_h = disk_topology(R2, S2)
    HL = [(0.28, 0.36, 0.34), (-0.34, -0.40, 0.14)]  # (u,v,size) relative to eye

    def positions(key):
        p = eye_state(side, key)
        out = []
        for (u, v) in uv_e:
            x = p["cx"] + p["hx"] + u * p["rx"]
            z = p["cz"] + p["hz"] + v * p["rz"] + p["curve"] * (u * u)
            r2 = min(u * u + v * v, 1.0)
            h = p["h"] * math.sqrt(1 - r2) + (0.0015 if p["thin"] else -0.004)
            out.append(decal_point(x, z, h))
        for (hu, hv, hs) in HL:
            for (u, v) in uv_h:
                k = p["hl"]
                x = p["cx"] + p["hx"] + (hu + u * hs) * p["rx"] * k
                z = p["cz"] + p["hz"] + (hv + v * hs) * p["rz"] * k
                if k == 0:
                    x = p["cx"]
                    z = p["cz"] + p["curve"] * 0.2
                r2 = min(u * u + v * v, 1.0)
                # aankh ki gumbad ke upar
                eu, ev = hu, hv
                base = p["h"] * math.sqrt(max(0.0, 1 - min(eu * eu + ev * ev, 1))) - 0.004
                h = (base + 0.0022 + 0.003 * math.sqrt(1 - r2)) if k > 0 else -0.02
                out.append(decal_point(x, z, h))
        return out

    faces = list(f_e)
    off = len(uv_e)
    colors = []
    for (u, v) in uv_e:
        r = math.sqrt(u * u + v * v)
        t = smoothstep(0.45, 0.98, r)
        colors.append(Vector(EYE_IN).lerp(Vector(EYE_OUT), t * 0.9))
    for _ in HL:
        faces += [tuple(i + off for i in f) for f in f_h]
        colors += [Vector(HILITE)] * len(uv_h)
        off += len(uv_h)
    ob = new_object("DK_Eye_" + ("L" if side > 0 else "R"), positions("Basis"), faces,
                    colors, M_EYE)
    ob.shape_key_add(name="Basis")
    for key in ("Blink", "EyesHappy", "LookLeft", "LookRight", "LookUp", "LookDown"):
        sk = ob.shape_key_add(name=key, from_mix=False)
        for i, co in enumerate(positions(key)):
            sk.data[i].co = co
    return ob


MOUTH_Z = 1.292
NS, NT = 44, 12
TONGUE_T = 0.62


def mouth_curves(key, s):
    """Return (upper z, lower z, half-width scale) at param s in [-1,1]."""
    if key == "Basis":
        hw = 0.064
        c = MOUTH_Z + 0.022 * s * s
        th = 0.0068 * math.sqrt(max(0.0, 1 - s * s)) + 0.0018
        return c + th, c - th, hw, False
    if key == "MouthOpen":   # khul ke hansi (D shape)
        hw = 0.070
        up = MOUTH_Z + 0.012 + 0.016 * s * s
        lo = up - 0.075 * max(0.0, 1 - s * s) ** 0.75 - 0.002
        return up, lo, hw, True
    if key == "MouthWide":   # bolte waqt chhota khula
        hw = 0.060
        up = MOUTH_Z + 0.006 + 0.016 * s * s
        lo = up - 0.034 * max(0.0, 1 - s * s) ** 0.7 - 0.002
        return up, lo, hw, True
    if key == "MouthO":
        hw = 0.030
        q = math.sqrt(max(0.0, 1 - s * s))
        zc = MOUTH_Z - 0.010
        return zc + 0.036 * q + 0.001, zc - 0.036 * q - 0.001, hw, True
    if key == "MouthPout":   # rootha: ulti chhoti line
        hw = 0.034
        c = MOUTH_Z - 0.006 - 0.012 * s * s
        th = 0.0058 * math.sqrt(max(0.0, 1 - s * s)) + 0.0016
        return c + th, c - th, hw, False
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
                    h = 0.0016 if t < TONGUE_T else 0.0010
                else:
                    tt = min(t / TONGUE_T, 1.0)
                    z = lerp(up, lo, tt)
                    h = 0.0016 if t <= TONGUE_T else -0.015
                out.append(decal_point(s * hw, z, h))
        return out

    faces = []
    for j in range(NT):
        for i in range(NS):
            a = j * (NS + 1) + i
            faces.append((a, a + 1, a + NS + 2, a + NS + 1))
    colors = []
    for j in range(NT + 1):
        t = j / NT
        for i in range(NS + 1):
            colors.append(Vector(MOUTH).lerp(Vector(TONGUE), smoothstep(TONGUE_T, 0.85, t)))
    ob = new_object("DK_Mouth", positions("Basis"), faces, colors, M_MOUTH)
    ob.shape_key_add(name="Basis")
    for key in ("MouthOpen", "MouthO", "MouthWide", "MouthPout"):
        sk = ob.shape_key_add(name=key, from_mix=False)
        for i, co in enumerate(positions(key)):
            sk.data[i].co = co
    return ob


# glTF emissive vertex-colour nahi padhta -> poori aankh chamakti. Isliye emission 0; chamak = safed vertex rang + kam roughness
M_EYE = make_material("DK_Eye", rough=0.18, coat=0.2, spec=0.3, emission=0.0)
M_MOUTH = make_material("DK_Mouth", rough=0.7, spec=0.15)

arm_L, ptsL = build_arm(+1)
arm_R, ptsR = build_arm(-1)
foot_L = build_foot(+1)
foot_R = build_foot(-1)
ear_L, earcL = build_ear(+1)
ear_R, earcR = build_ear(-1)
eye_L = build_eye(+1)
eye_R = build_eye(-1)
mouth = build_mouth()

# ================================================================= RIG
arm_ob = bpy.data.objects.new("DK_Rig", bpy.data.armatures.new("DK_Rig"))
bpy.context.collection.objects.link(arm_ob)
bpy.context.view_layer.objects.active = arm_ob
arm_ob.select_set(True)
bpy.ops.object.mode_set(mode="EDIT")
eb = arm_ob.data.edit_bones


def bone(name, h, t, parent=None, connect=False, roll=0.0):
    b = eb.new(name)
    b.head, b.tail = Vector(h), Vector(t)
    b.roll = roll
    if parent:
        b.parent = eb[parent]
        b.use_connect = connect
    return b


bone("root", (0, 0, 0), (0, -0.25, 0))
bone("hips", (0, 0, 0.32), (0, 0, 0.82), "root")
bone("chest", (0, 0, 0.82), (0, 0, 1.18), "hips", True)
bone("head", (0, 0, 1.18), (0, 0, 1.85), "chest", True)
for side, pts in ((1, ptsL), (-1, ptsR)):
    sfx = ".L" if side > 0 else ".R"
    S, E, W, H = pts
    bone("upperarm" + sfx, S, E, "chest")
    bone("forearm" + sfx, E, W, "upperarm" + sfx, True)
    bone("hand" + sfx, W, H + (H - W).normalized() * 0.06, "forearm" + sfx, True)
    bone("foot" + sfx, (side * 0.235, -0.02, 0.30), (side * 0.235, -0.06, 0.02), "hips")
bpy.ops.object.mode_set(mode="OBJECT")
BONES = {b.name: (b.head_local.copy(), b.tail_local.copy()) for b in arm_ob.data.bones}


def bind(ob, weight_fn):
    names = [b.name for b in arm_ob.data.bones if b.name != "root"]
    groups = {n: ob.vertex_groups.new(name=n) for n in names}
    for v in ob.data.vertices:
        ws = weight_fn(v.co)
        tot = sum(ws.values()) or 1.0
        for n, w in ws.items():
            if w > 1e-4:
                groups[n].add([v.index], w / tot, "REPLACE")
    ob.parent = arm_ob
    m = ob.modifiers.new("Armature", "ARMATURE")
    m.object = arm_ob


def body_w(co):
    z = co.z
    head = smoothstep(1.08, 1.32, z)
    hips = 1 - smoothstep(0.62, 0.98, z)
    chest = max(0.0, 1 - head - hips)
    return {"hips": hips, "chest": chest, "head": head}


bind(body, body_w)
for ob in (ear_L, ear_R, eye_L, eye_R, mouth):
    bind(ob, lambda co: {"head": 1.0})
bind(foot_L, lambda co: {"foot.L": 1.0})
bind(foot_R, lambda co: {"foot.R": 1.0})


def arm_w(sfx, pts):
    S, E, W, H = pts

    def proj(co, a, b):
        ab = b - a
        return (co - a).dot(ab) / ab.length_squared

    def fn(co):
        tu = proj(co, S, E)
        tf = proj(co, E, W)
        if tu < 0.15:
            return {"upperarm" + sfx: 1.0 - smoothstep(-0.1, 0.15, tu) * 0.0, "chest": smoothstep(0.15, -0.2, tu)}
        we = smoothstep(0.75, 1.15, tu)       # elbow blend
        wh = smoothstep(0.55, 1.2, tf)        # wrist blend
        hand = wh
        fore = we * (1 - wh)
        upper = (1 - we) * (1 - wh)
        return {"upperarm" + sfx: upper, "forearm" + sfx: fore, "hand" + sfx: hand}

    return fn


bind(arm_L, arm_w(".L", ptsL))
bind(arm_R, arm_w(".R", ptsR))

# ================================================================= ANIMATIONS
for pb in arm_ob.pose.bones:
    pb.rotation_mode = "QUATERNION"


def q(axis, deg):
    return Quaternion(Vector(axis), math.radians(deg))


def euler_q(x=0, y=0, z=0):
    """Bone-local XYZ degrees -> quaternion."""
    return q((1, 0, 0), x) @ q((0, 1, 0), y) @ q((0, 0, 1), z)


def world_rot_to_bone(pbname, axis_world, deg):
    """World-axis rotation ko bone-local quaternion me badlo (rest pose ke hisaab se)."""
    b = arm_ob.data.bones[pbname]
    M = b.matrix_local.to_3x3()
    ax = (M.inverted() @ Vector(axis_world)).normalized()
    return Quaternion(ax, math.radians(deg))


def make_action(name, length, keys):
    """keys: {bone: [(frame, {'rot':Quat,'loc':Vec,'scale':Vec}), ...]}"""
    act = bpy.data.actions.new(name)
    act.use_fake_user = True
    arm_ob.animation_data_create()
    arm_ob.animation_data.action = act
    for pb in arm_ob.pose.bones:
        pb.rotation_quaternion = Quaternion()
        pb.location = Vector()
        pb.scale = Vector((1, 1, 1))
    for bname, frames in keys.items():
        pb = arm_ob.pose.bones[bname]
        for f, d in frames:
            pb.rotation_quaternion = d.get("rot", Quaternion())
            pb.location = d.get("loc", Vector())
            pb.scale = d.get("scale", Vector((1, 1, 1)))
            pb.keyframe_insert("rotation_quaternion", frame=f)
            pb.keyframe_insert("location", frame=f)
            pb.keyframe_insert("scale", frame=f)
    act.frame_range = (1, length)
    for fc in act.fcurves:
        for kp in fc.keyframe_points:
            kp.interpolation = "BEZIER"
            kp.easing = "AUTO"
    return act


W = world_rot_to_bone
UP = (0, 0, 1)
FWD = (1, 0, 0)    # x-axis world: aage/peeche jhukna (pitch)
SIDE = (0, 1, 0)   # y-axis world: dayen/bayen jhukna (roll)


def breath(scale):
    return {"scale": Vector((1 + scale * 0.6, 1 + scale, 1 + scale * 0.6))}


# ---- Idle (4 s): saans, idhar-udhar dekhna, halka jhoolna
idle = {
    "chest": [(1, breath(0)), (30, breath(0.018)), (60, breath(0)), (90, breath(0.018)), (120, breath(0))],
    "head": [(1, {}), (22, {"rot": W("head", UP, 22) @ W("head", FWD, -4)}),
             (45, {"rot": W("head", UP, 22) @ W("head", FWD, -4)}),
             (60, {}),
             (78, {"rot": W("head", UP, -20) @ W("head", SIDE, 6)}),
             (100, {"rot": W("head", UP, -20) @ W("head", SIDE, 6)}),
             (120, {})],
    "hips": [(1, {}), (60, {"rot": W("hips", SIDE, 2.0)}), (120, {})],
    "upperarm.L": [(1, {}), (60, {"rot": W("upperarm.L", FWD, -3)}), (120, {})],
    "upperarm.R": [(1, {}), (60, {"rot": W("upperarm.R", FWD, -3)}), (120, {})],
}
make_action("Idle", 120, idle)

# ---- Walk (4 s): aage chalna, ghoomkar wapas
walk = {"root": [], "hips": [], "foot.L": [], "foot.R": [], "upperarm.L": [], "upperarm.R": []}
for f in range(1, 121, 5):
    t = (f - 1) / 120.0
    if t < 0.4:
        y, yaw = -0.35 * (t / 0.4), 0.0
    elif t < 0.5:
        y, yaw = -0.35, 180 * smoothstep(0.4, 0.5, t)
    elif t < 0.9:
        y, yaw = -0.35 * (1 - (t - 0.5) / 0.4), 180.0
    else:
        y, yaw = 0.0, 180 + 180 * smoothstep(0.9, 1.0, t)
    ph = math.sin(t * 2 * math.pi * 8)
    walking = 0.0 if (0.4 <= t < 0.5 or t >= 0.9) else 1.0
    # root bone ka local frame: bone -Y world disha me hai, isliye world loc ko bone loc me badlo
    rb = arm_ob.data.bones["root"].matrix_local.to_3x3().inverted()
    walk["root"].append((f, {"loc": rb @ Vector((0, y, 0)), "rot": W("root", UP, yaw)}))
    walk["hips"].append((f, {"rot": W("hips", SIDE, 6 * ph * walking),
                             "loc": Vector((0, abs(ph) * 0.025 * walking, 0))}))
    walk["foot.L"].append((f, {"rot": W("foot.L", FWD, 18 * ph * walking)}))
    walk["foot.R"].append((f, {"rot": W("foot.R", FWD, -18 * ph * walking)}))
    walk["upperarm.L"].append((f, {"rot": W("upperarm.L", FWD, -10 * ph * walking)}))
    walk["upperarm.R"].append((f, {"rot": W("upperarm.R", FWD, 10 * ph * walking)}))
make_action("Walk", 120, walk)

# ---- Talk (2 s loop): haath chalna, sir hilna (muh = runtime morph, awaaz se)
talk = {
    "head": [(1, {}), (15, {"rot": W("head", SIDE, 5) @ W("head", FWD, -3)}), (30, {}),
             (45, {"rot": W("head", SIDE, -5)}), (60, {})],
    "upperarm.L": [(1, {}), (12, {"rot": W("upperarm.L", SIDE, -28) @ W("upperarm.L", FWD, -15)}),
                   (30, {"rot": W("upperarm.L", SIDE, -8)}), (45, {"rot": W("upperarm.L", SIDE, -22)}), (60, {})],
    "upperarm.R": [(1, {}), (20, {"rot": W("upperarm.R", SIDE, 18)}),
                   (38, {"rot": W("upperarm.R", SIDE, 30) @ W("upperarm.R", FWD, -12)}), (60, {})],
    "forearm.L": [(1, {}), (12, {"rot": W("forearm.L", UP, -25)}), (45, {"rot": W("forearm.L", UP, -15)}), (60, {})],
    "forearm.R": [(1, {}), (38, {"rot": W("forearm.R", UP, 25)}), (60, {})],
    "chest": [(1, {}), (30, breath(0.012)), (60, {})],
}
make_action("Talk", 60, talk)

# ---- Listen (3 s): saamne ruk kar dhyaan se, halka aage jhuk kar sir tircha
lean = W("hips", FWD, 5)
tilt = W("head", SIDE, 9) @ W("head", FWD, 5)
listen = {
    "hips": [(1, {"rot": lean}), (90, {"rot": lean})],
    "head": [(1, {"rot": tilt}), (45, {"rot": W("head", SIDE, 11) @ W("head", FWD, 6)}), (90, {"rot": tilt})],
    "chest": [(1, {}), (45, breath(0.01)), (90, {})],
}
make_action("Listen", 90, listen)

# ---- Laugh (1.5 s): uchhalna, haath upar (aankh/muh = EyesHappy + MouthOpen)
laugh = {
    "hips": [], "head": [], "upperarm.L": [], "upperarm.R": [], "chest": [],
}
for i, f in enumerate(range(1, 46, 5)):
    b = abs(math.sin(i * math.pi / 3))
    laugh["hips"].append((f, {"loc": Vector((0, 0.04 * b, 0)), "rot": W("hips", SIDE, 4 * math.sin(i * 1.3))}))
    laugh["head"].append((f, {"rot": W("head", FWD, -4 * b)}))
    laugh["chest"].append((f, {"scale": Vector((1 + 0.02 * b, 1 - 0.02 * b, 1 + 0.02 * b))}))
    laugh["upperarm.L"].append((f, {"rot": W("upperarm.L", SIDE, 50 + 10 * b) @ W("upperarm.L", UP, 55)}))
    laugh["upperarm.R"].append((f, {"rot": W("upperarm.R", SIDE, -50 - 10 * b) @ W("upperarm.R", UP, -55)}))
make_action("Laugh", 45, laugh)

# ---- Sulk (3 s): muh ghuma lena (aankh = LookRight + MouthPout)
away = W("hips", UP, -35)
hd = W("head", UP, -30) @ W("head", FWD, 6)
sulk = {
    "hips": [(1, {}), (15, {"rot": away}), (90, {"rot": away})],
    "head": [(1, {}), (18, {"rot": hd}), (60, {"rot": hd @ W("head", SIDE, -4)}), (90, {"rot": hd})],
    "upperarm.L": [(1, {}), (15, {"rot": W("upperarm.L", FWD, 8)}), (90, {"rot": W("upperarm.L", FWD, 8)})],
    "upperarm.R": [(1, {}), (15, {"rot": W("upperarm.R", FWD, 8)}), (90, {"rot": W("upperarm.R", FWD, 8)})],
}
make_action("Sulk", 90, sulk)

# rest pose wapas
arm_ob.animation_data.action = None
for pb in arm_ob.pose.bones:
    pb.rotation_quaternion = Quaternion()
    pb.location = Vector()
    pb.scale = Vector((1, 1, 1))

# ================================================================= EXPORT
bpy.ops.object.select_all(action="SELECT")
bpy.ops.export_scene.gltf(
    filepath=OUT,
    export_format="GLB",
    export_yup=True,
    export_apply=False,
    export_skins=True,
    export_morph=True,
    export_morph_normal=True,
    export_animations=True,
    export_animation_mode="ACTIONS",
    export_force_sampling=True,
    export_frame_step=1,
    export_def_bones=False,
    export_vertex_color="MATERIAL",
)
bpy.ops.wm.save_as_mainfile(filepath=OUT.replace(".glb", ".blend"))
print("EXPORTED", OUT)
