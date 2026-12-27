"""DK चंदू ke review renders (Cycles).
python render_chandu.py <blend> <out.png> [samples] [--expr]
Fur parat ka alphaCutoff (GLB jaisa) yahan Math node se - taaki render = phone (Filament) jaisa.
"""
import math
import sys

import bpy
from mathutils import Vector

blend, out = sys.argv[1], sys.argv[2]
samples = int(sys.argv[3]) if len(sys.argv) > 3 and sys.argv[3].isdigit() else 48
EXPR = "--expr" in sys.argv
POSES = "--poses" in sys.argv
FACE = "--face" in sys.argv
SPRITES = "--sprites" in sys.argv   # island के छोटे frame (पारदर्शी), out = फ़ोल्डर
bpy.ops.wm.open_mainfile(filepath=blend)
sc = bpy.context.scene
sc.render.engine = "CYCLES"
sc.cycles.device = "CPU"
sc.cycles.samples = samples
sc.cycles.use_denoising = True
sc.cycles.transparent_max_bounces = 24
sc.render.film_transparent = False
# फ़ोन (Filament, Linear tone mapper) जैसा: Standard = रंग जैसा है वैसा
sc.view_settings.view_transform = "Standard"
sc.view_settings.look = "None"
sc.view_settings.exposure = 0.0

import os, re  # noqa: E401
_src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "build_dk_chandu.py")).read()
FUR_K0 = float(re.search(r"^FUR_K0 = ([0-9.]+)", _src, re.M).group(1))
FUR_BASE_K = float(re.search(r"^FUR_BASE_K = ([0-9.]+)", _src, re.M).group(1))
SHELLS = len([m for m in bpy.data.materials if m.name.startswith("Fur_L")])
for m in bpy.data.materials:
    if not m.name.startswith("Fur_"):
        continue
    nt = m.node_tree
    b = nt.nodes["Principled BSDF"]
    tex = [n for n in nt.nodes if n.type == "TEX_IMAGE"][0]
    if m.name == "Fur_Base":
        k = FUR_BASE_K
    else:
        i = int(m.name[5:])
        t = i / SHELLS
        k = FUR_K0 + (1 - FUR_K0) * t
        cut = 0.04 + 0.86 * t
        g = nt.nodes.new("ShaderNodeMath")
        g.operation = "GREATER_THAN"
        g.inputs[1].default_value = cut
        nt.links.new(tex.outputs["Alpha"], g.inputs[0])
        nt.links.new(g.outputs[0], b.inputs["Alpha"])
    mul = nt.nodes.new("ShaderNodeMix")
    mul.data_type = "RGBA"
    mul.blend_type = "MULTIPLY"
    mul.inputs["Factor"].default_value = 1.0
    mul.inputs["B"].default_value = (k, k, min(1, k * 1.04), 1)
    nt.links.new(tex.outputs["Color"], mul.inputs["A"])
    nt.links.new(mul.outputs["Result"], b.inputs["Base Color"])

w = bpy.data.worlds.new("W")
sc.world = w
w.use_nodes = True
# BuddyLight.kt वाली रोशनी (Filament exposure f/16 1/125 ISO100): sun strength = lux × exposure
EXPO = 1.0 / (1.2 * 2 ** math.log2(16 * 16 * 125))
w.node_tree.nodes["Background"].inputs["Color"].default_value = (1, 1, 1, 1)
w.node_tree.nodes["Background"].inputs["Strength"].default_value = 0.95 * 20700 * EXPO

pivot = bpy.data.objects.new("pivot", None)
sc.collection.objects.link(pivot)


def sun(name, fdir, lux, color):
    l = bpy.data.lights.new(name, "SUN")
    l.energy, l.color, l.angle = lux * EXPO, color, math.radians(8)
    o = bpy.data.objects.new(name, l)
    sc.collection.objects.link(o)
    d = Vector((fdir[0], -fdir[2], fdir[1]))        # Filament (y ऊपर, +z सामने) -> Blender (z ऊपर, -y सामने)
    o.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()
    o.parent = pivot
    return o


sun("key", (0.30, -0.50, -0.80), 58500, (1.0, 0.98, 0.95))
sun("fill", (-0.70, -0.20, -0.65), 19300, (0.92, 0.94, 1.0))
sun("rim", (-0.35, -0.35, 0.87), 41000, (0.82, 0.87, 1.0))

cam_d = bpy.data.cameras.new("cam")
cam = bpy.data.objects.new("cam", cam_d)
sc.collection.objects.link(cam)
cam.parent = pivot
sc.camera = cam
rig = bpy.data.objects["DK_Rig"]


def set_view(yaw, pitch=4.0, dist=8.0, tz=0.98, lens=75):
    cam_d.lens = lens
    pivot.rotation_euler = (0, 0, math.radians(yaw))
    p = math.radians(pitch)
    cam.location = (0, -dist * math.cos(p), tz + dist * math.sin(p))
    d = Vector((0, 0, tz)) - cam.location
    cam.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()


def keys(vals):
    for ob in bpy.data.objects:
        if ob.type == "MESH" and ob.data.shape_keys:
            for kb in ob.data.shape_keys.key_blocks[1:]:
                kb.value = vals.get(kb.name, 0.0)


def props(on):
    for pb in rig.pose.bones:
        if pb.name.startswith("prop_"):
            s = 1.0 if pb.name in on else 0.0001
            pb.scale = (s, s, s)


def pose(action=None, frame=1):
    rig.animation_data_create()
    rig.animation_data.action = bpy.data.actions.get(action) if action else None
    if not action:
        for pb in rig.pose.bones:
            if not pb.name.startswith("prop_"):
                pb.rotation_quaternion = (1, 0, 0, 0)
                pb.location = (0, 0, 0)
                pb.scale = (1, 1, 1)
    sc.frame_set(frame)


tiles = []
if EXPR:
    sc.render.resolution_x, sc.render.resolution_y = 420, 470
    E = [
        ("Normal", {}, [], None, 1),
        ("Hansi", {"EyesHappy": 1, "MouthOpen": 1}, [], "Happy", 10),
        ("Aankh maarna", {"WinkL": 1}, [], "Wink", 20),
        ("Taara", {"EyesHappy": 1}, ["prop_star", "prop_sparkle"], "StarHold", 15),
        ("Pyaar", {"MouthOpen": 0.7}, ["prop_hearteyes"], "Love", 18),
        ("Gussa", {"EyesAngry": 1, "BrowAngry": 1, "MouthFrown": 1}, ["prop_anger"], "Angry", 15),
        ("Bahut gussa", {"EyesAngry": 1, "BrowAngry": 1, "MouthShout": 1}, ["prop_anger"], "Furious", 12),
        ("Rona", {"EyesSad": 1, "BrowSad": 1, "MouthO": 0.6}, ["prop_tears"], "Sad", 20),
        ("Jamhaai", {"Blink": 1, "MouthO": 1}, ["prop_zzz"], "Yawn", 40),
        ("Hairaani", {"EyesWide": 1, "MouthO": 1}, ["prop_excl"], "Surprise", 10),
        ("Sochna", {"LookUp": 1, "MouthFlat": 1}, ["prop_q"], "Think", 20),
        ("Sharmana", {"EyesHappy": 1}, ["prop_hearts"], "Shy", 20),
        ("Haath hilana", {}, [], "Wave", 28),
        ("V", {"WinkL": 1}, ["prop_vsign"], "Victory", 33),
        ("Baithna", {"EyesHappy": 1}, [], "Sit", 1),
        ("Sona", {"Blink": 1}, ["prop_zzz"], "Sleep", 1),
        ("Letna", {}, [], "LieAwake", 1),
        ("Jhaankna", {"LookRight": 0.6}, [], "PeekR", 20),
    ]
    for i, (lab, k, pr, act, fr) in enumerate(E):
        pose(act, fr)
        keys(k)
        props(pr)
        yaw = 0
        if act == "Sleep":
            yaw = -35
        if act == "LieAwake":
            yaw = -25
        set_view(yaw, 6, 8.4, 1.05 if act not in ("Sleep", "LieAwake", "Sit") else 0.6, 120 if act not in ("Sleep", "LieAwake") else 95)
        p = "/tmp/ex_%02d.png" % i
        sc.render.filepath = p
        bpy.ops.render.render(write_still=True)
        tiles.append((p, lab))
elif SPRITES:
    # 27 दिसंबर 2026: island का चंदू - हर हालत के 12 frame (ChanduIconPlan.kt), ऊपर का धड़ + सिर + चिह्न
    import os as _os
    _os.makedirs(out, exist_ok=True)
    sc.render.film_transparent = True
    sc.render.resolution_x = sc.render.resolution_y = 240
    LV = [0.2, 0.7, 1.0, 0.5, 0.1, 0.6, 0.9, 0.4, 0.15, 0.8, 0.5, 0.1]
    S = {
        "idle": ("Idle", lambda i: {"Blink": 1.0} if i == 7 else {}, []),
        "listen": ("Listen", lambda i: {"LookUp": 0.15}, []),
        "think": ("Think", lambda i: {"LookUp": 0.8, "LookRight": 0.3, "MouthFlat": 1.0}, ["prop_q"]),
        "speak": ("Talk", lambda i: {"MouthWide": min(1.0, LV[i] * 1.6), "MouthOpen": max(0.0, min(1.0, (LV[i] - 0.45) * 1.8))}, []),
        "work": ("Walk", lambda i: {"EyesHappy": 1.0} if i in (5, 6) else {}, []),
        "star": ("StarHold", lambda i: {"EyesHappy": 1.0, "MouthOpen": 0.5}, ["prop_star", "prop_sparkle"]),
    }
    for nm, (act, kf, pr) in S.items():
        a_ = bpy.data.actions[act]
        f0, f1 = a_.frame_range
        for i in range(12):
            pose(act, int(round(f0 + (f1 - f0) * i / 12.0)))
            keys(kf(i))
            props(pr)
            set_view(0, 4, 8.0, 1.42, 165)
            p = _os.path.join(out, "%s_%02d.png" % (nm, i))
            sc.render.filepath = p
            bpy.ops.render.render(write_still=True)
    print("SPRITES", out)
    sys.exit(0)
elif FACE:
    sc.render.resolution_x, sc.render.resolution_y = 700, 600
    pose(); keys({}); props([])
    set_view(0, 2, 8.0, 1.24, 220)
    sc.render.filepath = "/tmp/face.png"
    bpy.ops.render.render(write_still=True)
    tiles.append(("/tmp/face.png", "face"))
else:
    sc.render.resolution_x, sc.render.resolution_y = 520, 600
    pose()
    keys({})
    props([])
    for i, (lab, yaw, pitch) in enumerate([("Saamne", 0, 4), ("Tirchha", 30, 4), ("Bagal", 90, 4),
                                           ("Peeche", 180, 4), ("Tirchha peeche", 225, 4), ("Upar", 0, 72)]):
        set_view(yaw, pitch, 8.0, 1.0)
        p = "/tmp/tv_%02d.png" % i
        sc.render.filepath = p
        bpy.ops.render.render(write_still=True)
        tiles.append((p, lab))

import numpy as np  # noqa: E402
imgs = []
for p, lab in tiles:
    im = bpy.data.images.load(p)
    w_, h_ = im.size
    a = np.array(im.pixels[:]).reshape(h_, w_, 4)
    imgs.append(a)
cols = 6
rows = math.ceil(len(imgs) / cols)
h_, w_ = imgs[0].shape[:2]
sheet = np.ones((rows * h_, cols * w_, 4))
for i, a in enumerate(imgs):
    r, c = divmod(i, cols)
    sheet[(rows - 1 - r) * h_:(rows - r) * h_, c * w_:(c + 1) * w_] = a
o = bpy.data.images.new("sheet", cols * w_, rows * h_, alpha=True)
o.pixels.foreach_set(sheet.astype(np.float32).ravel())
o.filepath_raw = out
o.file_format = "PNG"
o.save()
print("SHEET", out, [t[1] for t in tiles])
