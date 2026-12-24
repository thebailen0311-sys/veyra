"""The 3D part of the thumbnail: a voxel sword going through a bursting crystal. blender -b -P tools/trailer/thumb3d.py -- out.png [samples] [scale]"""
import bpy, math, random, sys
from mathutils import Vector, Matrix, Euler
a = sys.argv[sys.argv.index("--") + 1:]
out, samples, scale = a[0], int(a[1]) if len(a) > 1 else 24, int(a[2]) if len(a) > 2 else 50
bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene
R = random.Random(5)

def mat(name, colour, rough=.3, metal=0, glow=0, glass=0):
    m = bpy.data.materials.new(name); m.use_nodes = True
    n = m.node_tree.nodes.get("Principled BSDF")
    n.inputs["Base Color"].default_value = (*colour, 1)
    n.inputs["Roughness"].default_value = rough
    n.inputs["Metallic"].default_value = metal
    n.inputs["Transmission Weight"].default_value = glass
    n.inputs["Emission Color"].default_value = (*colour, 1)
    n.inputs["Emission Strength"].default_value = glow
    return m

def boxes(name, places, m, bevel=0.0, matrix=Matrix()):
    v, f = [], []
    for c, s in places:
        b = len(v)
        for x in (-1, 1):
            for y in (-1, 1):
                for z in (-1, 1): v.append((c[0] + x * s[0] / 2, c[1] + y * s[1] / 2, c[2] + z * s[2] / 2))
        f += [tuple(b + i for i in q) for q in ((0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3))]
    me = bpy.data.meshes.new(name); me.from_pydata(v, [], f)
    o = bpy.data.objects.new(name, me); sc.collection.objects.link(o)
    me.materials.append(m); o.matrix_world = matrix
    if bevel:
        k = o.modifiers.new("b", "BEVEL"); k.width = bevel; k.segments = 2
    return o

def frame(name, size, bar, m, matrix):
    h, p = size / 2, []
    for i in (-1, 1):
        for j in (-1, 1):
            p += [((0, i * h, j * h), (size + bar, bar, bar)), ((i * h, 0, j * h), (bar, size - bar, bar)), ((i * h, j * h, 0), (bar, bar, size - bar))]
    return boxes(name, p, m, bar * .12, matrix)

core = mat("core", (1, .06, .42), .4, glow=3.2)
hot = mat("hot", (1, .55, .85), .4, glow=6)
glass = mat("glass", (.86, .72, 1), .04, glass=.92)
rim = mat("rim", (.62, .22, 1), .18, .7, glow=.22)
steel = mat("steel", (.16, .13, .22), .22, 1)
edge = mat("edge", (.5, .93, 1), .2, .1, glow=.75)
mid = mat("mid", (.03, .42, .78), .2, .35, glow=.22)
cyan = mat("cyan", (.05, .85, 1), .3, glow=5)
grip = mat("grip", (.09, .04, .12), .5)

C = Vector((1.78, 0, .02))
tilt = Euler((math.radians(35), math.radians(12), math.radians(40))).to_matrix().to_4x4()
turn = Euler((math.radians(-28), math.radians(38), math.radians(12))).to_matrix().to_4x4()
at = Matrix.Translation(C)
boxes("core", [((0, 0, 0), (.62, .62, .62))], core, .03, at @ turn)
boxes("spark", [((0, 0, 0), (.36, .36, .66))], hot, 0, at @ turn)
frame("inner", 1.0, .12, rim, at @ turn)
frame("outer", 1.5, .13, glass, at @ tilt)
# What broke off flies away from the middle.
for i in range(64):
    d = Vector((R.gauss(0, 1), R.gauss(-.25, .8), R.gauss(0, 1))).normalized()
    r = 1.2 + 1.7 * R.random() ** 1.5
    s = R.choice((.05, .07, .1, .14, .2)) * (1.15 - .2 * r)
    e = Euler([R.uniform(0, 6) for _ in "xyz"]).to_matrix().to_4x4()
    boxes("s%d" % i, [((0, 0, 0), (s, s, s))], R.choice((core, glass, rim, rim, hot, steel)), s * .06, Matrix.Translation(C + d * r) @ e)

# The sword, one cube for every pixel.
px, dark, light, guard, hand = .152, [], [], [], []
for i in range(6, 17):
    light.append((i, i)); dark += [(i, i - 1), (i - 1, i)]
for k in (-3, -2, -1, 0, 1, 2, 3): guard.append((5 + k, 5 - k))
guard += [(5, 4), (4, 5), (6, 5), (5, 6)]
hand += [(4, 4), (3, 3), (2, 2), (4, 3), (3, 4), (3, 2), (2, 3)]
S = Matrix.Translation(C + Vector((.0, -1.75, -.02))) @ Euler((math.radians(6), math.radians(-6), math.radians(-18))).to_matrix().to_4x4()
def pix(cells, deep=1.15): return [(((x - 8.6) * px, 0, (y - 8.6) * px), (px * .995, px * deep, px * .995)) for x, y in cells]
boxes("dark", pix(set(dark) - set(light)), mid, .012, S)
boxes("light", pix(light, 1.5), edge, .012, S)
boxes("guard", pix(set(guard), 1.9), steel, .014, S)
boxes("hand", pix(set(hand) - set(guard), 1.1), grip, .012, S)
boxes("knob", pix([(1, 1), (1, 2), (2, 1)], 1.7), cyan, .014, S)

def lamp(where, colour, power, size):
    l = bpy.data.lights.new("l", "AREA"); l.color, l.energy, l.size = colour, power, size
    o = bpy.data.objects.new("l", l); sc.collection.objects.link(o); o.location = where
    o.rotation_euler = (C - Vector(where)).to_track_quat("-Z", "Y").to_euler()
lamp((-2.5, -4, 3.2), (1, .86, 1), 330, 2)
lamp((5.2, -1.5, 1.5), (.1, .75, 1), 420, 1.6)
lamp((1, 3.2, 2.8), (1, .12, .6), 700, 2.5)
lamp((0, -2, -3.5), (.35, .1, 1), 260, 3)
w = bpy.data.worlds.new("w"); sc.world = w; w.use_nodes = True
w.node_tree.nodes["Background"].inputs[0].default_value = (.16, .03, .3, 1)
w.node_tree.nodes["Background"].inputs[1].default_value = .8

cam = bpy.data.cameras.new("c"); cam.lens = 44
o = bpy.data.objects.new("c", cam); sc.collection.objects.link(o)
o.location = (0.12, -7.4, -.35); o.rotation_euler = (math.radians(92.8), math.radians(-3), 0); sc.camera = o
sc.render.engine = "CYCLES"; sc.cycles.device = "CPU"; sc.cycles.samples = samples; sc.cycles.use_denoising = True
sc.cycles.max_bounces = 8
sc.render.threads_mode = "FIXED"; sc.render.threads = 6
sc.render.film_transparent = True; sc.cycles.film_transparent_glass = True
sc.render.resolution_x, sc.render.resolution_y, sc.render.resolution_percentage = 1920, 1080, scale
sc.view_settings.view_transform = "Standard"
sc.render.image_settings.file_format = "PNG"; sc.render.image_settings.color_mode = "RGBA"
sc.render.filepath = out
bpy.ops.render.render(write_still=True)
