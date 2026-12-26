"""DK mascot ke review renders (Cycles).  python render_views.py <blend> <outdir> [samples] [views...]"""
import math
import sys

import bpy
from mathutils import Vector

blend, outdir = sys.argv[1], sys.argv[2]
samples = int(sys.argv[3]) if len(sys.argv) > 3 else 96
only = sys.argv[4:]
bpy.ops.wm.open_mainfile(filepath=blend)
sc = bpy.context.scene
sc.render.engine = "CYCLES"
sc.cycles.device = "CPU"
sc.cycles.samples = samples
sc.cycles.use_denoising = True
sc.render.film_transparent = True
sc.render.resolution_x, sc.render.resolution_y = 900, 1100
sc.view_settings.view_transform = "Standard"
sc.view_settings.look = "None"
sc.view_settings.exposure = -1.2

# world: halki lavender roshni (chhaya bangni dikhe)
w = bpy.data.worlds.new("W")
sc.world = w
w.use_nodes = True
bg = w.node_tree.nodes["Background"]
bg.inputs["Color"].default_value = (0.50, 0.40, 1.0, 1)
bg.inputs["Strength"].default_value = 0.75


def area(name, loc, energy, size, color, target=(0, 0, 1.0)):
    l = bpy.data.lights.new(name, "AREA")
    l.energy, l.size, l.color = energy, size, color
    o = bpy.data.objects.new(name, l)
    sc.collection.objects.link(o)
    o.location = loc
    d = Vector(target) - Vector(loc)
    o.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()
    return o


rig = bpy.data.objects["DK_Rig"]
# lights rig ke saath ghoomein -> har view me ek jaisi roshni (camera-relative)
pivot = bpy.data.objects.new("pivot", None)
sc.collection.objects.link(pivot)
for L in (area("key", (-1.6, -3.2, 3.4), 360, 3.0, (1.0, 0.97, 0.94)),
          area("fill", (2.6, -2.4, 1.4), 90, 3.5, (0.78, 0.72, 1.0)),
          area("rim", (1.6, 2.6, 2.2), 520, 2.0, (0.70, 0.60, 1.0)),
          area("rim2", (-2.0, 2.4, 1.2), 200, 2.0, (0.82, 0.78, 1.0)),
          area("bounce", (0, -1.5, -1.2), 60, 3.0, (0.85, 0.82, 1.0))):
    L.parent = pivot

cam_d = bpy.data.cameras.new("cam")
cam_d.lens = 85
cam = bpy.data.objects.new("cam", cam_d)
sc.collection.objects.link(cam)
cam.parent = pivot
sc.camera = cam


def set_view(yaw_deg, dist=8.2, z=1.0, tz=0.98, lens=85):
    cam_d.lens = lens
    pivot.rotation_euler = (0, 0, math.radians(yaw_deg))
    cam.location = (0, -dist, z)
    d = Vector((0, 0, tz)) - Vector((0, -dist, z))
    cam.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()


def set_keys(vals):
    for ob in bpy.data.objects:
        if ob.type == "MESH" and ob.data.shape_keys:
            for kb in ob.data.shape_keys.key_blocks[1:]:
                kb.value = vals.get(kb.name, 0.0)


def pose(action=None, frame=1):
    rig.animation_data_create()
    rig.animation_data.action = bpy.data.actions.get(action) if action else None
    if not action:
        for pb in rig.pose.bones:
            pb.rotation_quaternion = (1, 0, 0, 0)
            pb.location = (0, 0, 0)
            pb.scale = (1, 1, 1)
    sc.frame_set(frame)


VIEWS = {
    "front": dict(yaw=0), "side": dict(yaw=90), "back": dict(yaw=180),
    "threequarter": dict(yaw=35), "side_left": dict(yaw=-90),
}
EXPR = {
    "expr_happy_laugh": dict(keys={"EyesHappy": 1, "MouthOpen": 1}, action="Laugh", frame=10),
    "expr_talk": dict(keys={"MouthWide": 0.9}, action="Talk", frame=12),
    "expr_blink": dict(keys={"Blink": 1}),
    "expr_listen": dict(keys={"LookUp": 0.3}, action="Listen", frame=45),
    "expr_sulk": dict(keys={"MouthPout": 1, "LookRight": 1}, action="Sulk", frame=60),
    "expr_o": dict(keys={"MouthO": 1}),
}

for name, v in VIEWS.items():
    if only and name not in only:
        continue
    pose()
    set_keys({})
    set_view(v["yaw"])
    sc.render.filepath = f"{outdir}/{name}.png"
    bpy.ops.render.render(write_still=True)
for name, e in EXPR.items():
    if only and name not in only:
        continue
    pose(e.get("action"), e.get("frame", 1))
    set_keys(e["keys"])
    set_view(0)
    sc.render.filepath = f"{outdir}/{name}.png"
    bpy.ops.render.render(write_still=True)
print("DONE")
