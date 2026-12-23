# The Veyra mark in Blender: blender -b -P tools/mark.py -- <folder> <first frame> <last frame> [step]
# 0-89 opening (the mark turns in, light runs over it), 100-219 closing with the name under it.
import bpy, sys, os, math
from mathutils import Vector

out, first, last, step = (sys.argv[sys.argv.index("--") + 1:] + ["1"])[:4]
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
res = os.path.join(root, "src/client/resources/assets/halcyon")
bpy.ops.wm.read_factory_settings(use_empty=True)
s = bpy.context.scene
s.render.engine = "CYCLES"
s.cycles.samples = int(os.environ.get("SAMPLES", "24"))
s.cycles.use_denoising = True
try:
    p = bpy.context.preferences.addons["cycles"].preferences
    for kind in ("OPTIX", "ONEAPI", "HIP", "CUDA"):
        try:
            p.compute_device_type = kind
            p.get_devices()
            if any(d.type == kind for d in p.devices):
                for d in p.devices: d.use = True
                s.cycles.device = "GPU"
                break
        except Exception:
            pass
except Exception:
    pass
if os.environ.get("ENGINE") != "cycles":
    # Quick enough for a whole film on a laptop.
    s.render.engine = "BLENDER_EEVEE"
    s.eevee.taa_render_samples = 32
    s.eevee.use_raytracing = True
    s.eevee.use_shadows = True
s.render.resolution_x, s.render.resolution_y = 1920, 1080
s.render.fps = 30
s.view_settings.look = "AgX - Medium High Contrast"
w = bpy.data.worlds.new("w")
s.world = w
w.use_nodes = True
w.node_tree.nodes["Background"].inputs[0].default_value = (0.004, 0.004, 0.005, 1)


def material(name, color, rough, metal, glow=0):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*color, 1)
    b.inputs["Roughness"].default_value = rough
    b.inputs["Metallic"].default_value = metal
    if glow:
        b.inputs["Emission Color"].default_value = (*color, 1)
        b.inputs["Emission Strength"].default_value = glow
    return m


dark = material("body", (0.10, 0.10, 0.115), 0.22, 1)
white = material("white", (0.9, 0.9, 0.93), 0.25, 0.2, 0.6)
star = material("star", (1, 1, 1), 0.2, 0, 5)
floor = material("floor", (0.012, 0.012, 0.014), 0.16, 0.0)

parts = [[(1.2, 4), (7.6, 4), (12.9, 16.6), (11.6, 22.2)], [(22.8, 4), (17.4, 4), (13.9, 12.4), (15.3, 15.8)]]
c = [(12.5, 1.6), (12.8, 4.7), (13.7, 5.6), (16.4, 6), (13.7, 6.4), (12.8, 7.3), (12.5, 10.4), (12.2, 7.3), (11.3, 6.4), (8.6, 6), (11.3, 5.6), (12.2, 4.7), (12.5, 1.6)]
spark = []
for k in range(4):
    a, b, d, e = c[k * 3:k * 3 + 4]
    for i in range(12):
        t = i / 12
        spark.append(tuple((1 - t) ** 3 * a[j] + 3 * (1 - t) ** 2 * t * b[j] + 3 * (1 - t) * t * t * d[j] + t ** 3 * e[j] for j in (0, 1)))
parts.append(spark)
hub = bpy.data.objects.new("hub", None)
s.collection.objects.link(hub)
for n, points in enumerate(parts):
    cu = bpy.data.curves.new("p%d" % n, "CURVE")
    cu.dimensions = "2D"
    cu.fill_mode = "BOTH"
    cu.extrude = 0.16 if n < 2 else 0.12
    cu.bevel_depth = 0.035
    cu.bevel_resolution = 4
    sp = cu.splines.new("POLY")
    sp.points.add(len(points) - 1)
    for q, (x, y) in zip(sp.points, points): q.co = ((x - 12) / 6, (12 - y) / 6, 0, 1)
    sp.use_cyclic_u = True
    o = bpy.data.objects.new("p%d" % n, cu)
    o.data.materials.append(star if n == 2 else dark)
    s.collection.objects.link(o)
    o.parent = hub
    o.rotation_euler = (math.pi / 2, 0, 0)
    # The pieces fly together.
    away = [(-3.2, 2.5, 1.5), (3.4, 2.0, 1.2), (0, -2, 4.5)][n]
    for f, k in ((0, 1.0), (34 + n * 7, 0)):
        o.location = [a * k for a in away]
        o.keyframe_insert("location", frame=f)
for f, z in ((99, 2.15), (100, 2.75)):
    hub.location = (0, 0, z)
    hub.keyframe_insert("location", frame=f)
for f, a in ((0, -75), (60, 0), (99, 6)):
    hub.rotation_euler = (0, 0, math.radians(a))
    hub.keyframe_insert("rotation_euler", frame=f)
for f, a in ((100, 28), (165, 0), (219, -7)):
    hub.rotation_euler = (0, 0, math.radians(a))
    hub.keyframe_insert("rotation_euler", frame=f)

bpy.ops.mesh.primitive_plane_add(size=80)
bpy.context.object.data.materials.append(floor)


def light(name, at, size, power, to=(0, 0, 2), color=(1, 1, 1)):
    l = bpy.data.lights.new(name, "AREA")
    l.size = size[0]
    l.shape = "RECTANGLE"
    l.size_y = size[1]
    l.energy = power
    l.color = color
    o = bpy.data.objects.new(name, l)
    s.collection.objects.link(o)
    o.location = at
    o.rotation_euler = (Vector(to) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
    return o


light("left", (-5, -3, 4), (0.4, 6), 260)
light("right", (5, -2, 3), (0.4, 6), 190, color=(0.8, 0.88, 1))
light("top", (0, 1.5, 7), (7, 0.5), 330)
light("back", (0, 5, 2.5), (9, 1.2), 60, color=(0.75, 0.85, 1))
sweep = light("sweep", (-7, -5, 3.5), (0.7, 5), 520)
for f, x in ((20, -8), (80, 8), (100, -8), (170, 8)):
    sweep.location.x = x
    sweep.keyframe_insert("location", frame=f)

# Flat faces mirror what is behind the camera, so the band of light that runs over them has to be there.
band = light("band", (0, -17, 3), (1.6, 9), 1500)
for f, x in ((25, -14), (89, 13), (100, -14), (175, 12), (219, 14)):
    band.location.x = x
    band.keyframe_insert("location", frame=f)
haze = light("haze", (0, -19, 9), (16, 3.5), 1700, color=(0.8, 0.88, 1))
font = bpy.data.fonts.load(os.path.join(res, "font/veyra-display.ttf"))
t = bpy.data.curves.new("name", "FONT")
t.body = "VEYRA"
t.font = font
t.align_x = "CENTER"
t.size = 0.86
t.extrude = 0.05
t.bevel_depth = 0.008
o = bpy.data.objects.new("name", t)
o.data.materials.append(white)
s.collection.objects.link(o)
o.rotation_euler = (math.pi / 2, 0, 0)
# Only in the closing.
for f, z in ((0, -3), (99, -3), (100, -1.1), (128, 0.06)):
    o.location = (0, -0.7, z)
    o.keyframe_insert("location", frame=f)

cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
s.collection.objects.link(cam)
s.camera = cam
cam.data.lens = 50
cam.rotation_mode = "QUATERNION"
for f, at, to in ((0, (1.6, -7.5, 1.2), (0, 0, 2.2)), (89, (0, -12.5, 2.0), (0, 0, 2.3)), (100, (-0.9, -14.8, 1.8), (0, 0, 2.2)), (219, (0, -13.8, 1.9), (0, 0, 2.2))):
    cam.location = at
    cam.rotation_quaternion = (Vector(to) - Vector(at)).to_track_quat("-Z", "Y")
    cam.keyframe_insert("location", frame=f)
    cam.keyframe_insert("rotation_quaternion", frame=f)

s.render.image_settings.file_format = "PNG"
s.render.filepath = os.path.join(os.path.abspath(out), "m")
s.frame_start, s.frame_end, s.frame_step = int(first), int(last), int(step)
bpy.ops.render.render(animation=True)
