"""Minecraft scene for the thumbnail. blender -b -P tools/trailer/thumb_mc.py -- texturefolder out.png [samples] [percent]"""
import bpy, math, random, sys
from mathutils import Vector, Matrix, Euler
a = sys.argv[sys.argv.index("--") + 1:]
TEX, out, samples, scale = a[0], a[1], int(a[2]), int(a[3])
bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene; R = random.Random(11); P = 1 / 16
T = Matrix.Translation
def rot(x=0, y=0, z=0): return Euler([math.radians(v) for v in (x, y, z)]).to_matrix().to_4x4()

def tex(name, file, glow=0, tint=None, rough=.6, metal=0, glint=0, alpha=True):
    m = bpy.data.materials.new(name); m.use_nodes = True; t = m.node_tree; n = t.nodes["Principled BSDF"]; l = t.links.new
    i = t.nodes.new("ShaderNodeTexImage"); i.image = bpy.data.images.load(TEX + "/" + file, check_existing=True); i.interpolation = "Closest"
    l(i.outputs[0], n.inputs["Base Color"])
    if alpha: l(i.outputs[1], n.inputs["Alpha"])
    n.inputs["Roughness"].default_value = rough; n.inputs["Metallic"].default_value = metal
    if glow: l(i.outputs[0], n.inputs["Emission Color"]); n.inputs["Emission Strength"].default_value = glow
    if glint: shine(t, n, glint)
    return m
def shine(t, n, k):
    w = t.nodes.new("ShaderNodeTexWave"); w.inputs["Scale"].default_value = 1.1; w.inputs["Distortion"].default_value = 5
    g = t.nodes.new("ShaderNodeTexCoord"); t.links.new(g.outputs["Object"], w.inputs["Vector"])
    r = t.nodes.new("ShaderNodeValToRGB"); r.color_ramp.elements[0].position = .45; r.color_ramp.elements[0].color = (.02, 0, .04, 1); r.color_ramp.elements[1].color = (.55, .1, 1, 1)
    t.links.new(w.outputs["Color"], r.inputs[0]); t.links.new(r.outputs[0], n.inputs["Emission Color"]); n.inputs["Emission Strength"].default_value = k
def flat(name, c, glow=0, rough=.6):
    m = bpy.data.materials.new(name); m.use_nodes = True; n = m.node_tree.nodes["Principled BSDF"]
    n.inputs["Base Color"].default_value = n.inputs["Emission Color"].default_value = (*c, 1); n.inputs["Emission Strength"].default_value = glow; n.inputs["Roughness"].default_value = rough
    return m

def box(m, M, at, size, uv=None, px=None, sheet=(64, 64), grow=0, full=False):
    """A box with corner at, sizes in pixels. uv = corner of its unfolded skin."""
    w, d, h = px or size; x0, y0, z0 = [v - grow for v in at]; x1, y1, z1 = [at[i] + size[i] + grow for i in range(3)]
    q = [((x0,y0),(x1,y0),0,(d,d,w,h)), ((x1,y0),(x1,y1),0,(d+w,d,d,h)), ((x1,y1),(x0,y1),0,(2*d+w,d,w,h)), ((x0,y1),(x0,y0),0,(0,d,d,h))]
    v, f, u = [], [], []
    def put(cs, r):
        b = len(v); v.extend([(c[0]*P, c[1]*P, c[2]*P) for c in cs]); f.append((b, b+1, b+2, b+3))
        if full: u.extend([(0,0),(1,0),(1,1),(0,1)]); return
        U, V = uv[0] + r[0], uv[1] + r[1]; W, H = sheet; e = .02
        u.extend([((U+e)/W, 1-(V+r[3]-e)/H), ((U+r[2]-e)/W, 1-(V+r[3]-e)/H), ((U+r[2]-e)/W, 1-(V+e)/H), ((U+e)/W, 1-(V+e)/H)])
    for p, s, _, r in q: put([(p[0],p[1],z0),(s[0],s[1],z0),(s[0],s[1],z1),(p[0],p[1],z1)], r)
    put([(x0,y0,z1),(x1,y0,z1),(x1,y1,z1),(x0,y1,z1)], (d,0,w,d))
    put([(x0,y1,z0),(x1,y1,z0),(x1,y0,z0),(x0,y0,z0)], (d+w,0,w,d))
    me = bpy.data.meshes.new("b"); me.from_pydata(v, [], f); l = me.uv_layers.new()
    for i, c in enumerate(u): l.data[i].uv = c
    me.materials.append(m); o = bpy.data.objects.new("b", me); sc.collection.objects.link(o); o.matrix_world = M; return o

def item(file, M, size=1.0, deep=1.0, glint=0, glow=0):
    """An item picture made thick, one cube for every pixel; its grip (pixel 2.5, 2.5) is the origin, tip up."""
    im = bpy.data.images.load(TEX + "/" + file, check_existing=True); W, H = im.size; p = im.pixels[:]; v, f, c = [], [], []
    for y in range(H):
        for x in range(W):
            i = (y * W + x) * 4
            if p[i + 3] < .5: continue
            b = len(v); v += [((x+i1-3)*P*size, (j-.5)*P*deep*size, (y+k-3)*P*size) for i1 in (0,1) for j in (0,1) for k in (0,1)]
            q = ((0,4,5,1),(2,3,7,6),(0,1,3,2),(4,6,7,5),(0,2,6,4),(1,5,7,3)); f += [tuple(b+n for n in s) for s in q]; c += [tuple(p[i:i+3])] * 24
    me = bpy.data.meshes.new("i"); me.from_pydata(v, [], f); l = me.color_attributes.new("c", "BYTE_COLOR", "CORNER")
    for i, k in enumerate(c): l.data[i].color_srgb = (*k, 1)
    m = bpy.data.materials.new("i"); m.use_nodes = True; t = m.node_tree; n = t.nodes["Principled BSDF"]; at = t.nodes.new("ShaderNodeVertexColor"); at.layer_name = "c"
    t.links.new(at.outputs[0], n.inputs["Base Color"]); n.inputs["Roughness"].default_value = .25; n.inputs["Metallic"].default_value = .35
    if glow: t.links.new(at.outputs[0], n.inputs["Emission Color"]); n.inputs["Emission Strength"].default_value = glow
    if glint: shine(t, n, glint)
    me.materials.append(m); o = bpy.data.objects.new("i", me); sc.collection.objects.link(o); o.matrix_world = M

skin = tex("skin", "entity_player_wide_efe.png", rough=.75)
plate = tex("plate", "entity_equipment_humanoid_netherite.png", rough=.38, metal=.3, glint=.13)
legs = tex("legs", "entity_equipment_humanoid_leggings_netherite.png", rough=.4, metal=.3, glint=.13)
obs = tex("obs", "block_obsidian.png", rough=.3); cry = tex("cry", "block_crying_obsidian.png", rough=.4, glow=2.2); stone = tex("stone", "block_end_stone.png")
glass = tex("glass", "entity_end_crystal_end_crystal.png", glow=.32, rough=.9)
hot = [flat("h%d" % i, c, g) for i, (c, g) in enumerate((((1,.93,.7),9), ((1,.55,.08),6), ((1,.2,.02),4), ((1,.05,.25),3)))]
smoke = [flat("s%d" % i, (k, k*.8, k*1.1), 0, .9) for i, k in enumerate((.02, .05, .1))]

# --- the player, in full swing ---
M = T((.98, -.6, .12)) @ rot(6, 5, -14)
def part(M, at, size, uv, over, arm=None, sheet=None, grow=1.0):
    box(skin, M, at, size, uv); box(skin, M, at, size, over, grow=.28)
    if arm: box(sheet or plate, M, at, size, arm, sheet=(64, 32), grow=grow)
part(M, (-4,-2,12), (8,4,12), (16,16), (16,32), (16,16), grow=1.0)
H = M @ T((0,0,24*P)) @ rot(4, -7, 4)
box(skin, H, (-4,-4,0), (8,8,8), (0,0)); box(skin, H, (-4,-4,0), (8,8,8), (32,0), grow=.5)
RA = M @ T((-5*P,0,22*P)) @ rot(-14, 62, 0)
part(RA, (-3,-2,-10), (4,4,12), (40,16), (40,32), (40,16))
LA = M @ T((5*P,0,22*P)) @ rot(-58, 0, -14)
part(LA, (-1,-2,-10), (4,4,12), (32,48), (48,48), (40,16))
for x, r, uv, over in ((-2, 52, (0,16), (0,32)), (2, -48, (16,48), (0,48))):
    L = M @ T((x*P,0,12*P)) @ rot(r)
    part(L, (-2,-2,-12), (4,4,12), uv, over, (0,16), legs, .5); box(plate, L, (-2,-2,-12), (4,4,12), (0,16), sheet=(64,32), grow=1.0)
# Sword in the raised right hand, crystal in the other.
item("item_netherite_sword.png", RA @ T((-1*P,0,-9*P)) @ rot(6, -62 - 14, 0) @ rot(0, -45, 0), 1.12, 1.2, glint=.5)
C2 = LA @ T((1*P, 0, -14*P))
cored = flat("cored", (1, .08, .55), 2.2)
def crystal(M, k):
    box(glass, M @ rot(35, 20, 45) @ Matrix.Scale(k, 4), (-4,-4,-4), (8,8,8), (0,0), sheet=(64,32), grow=3)
    box(glass, M @ rot(60, 45, 10) @ Matrix.Scale(k, 4), (-4,-4,-4), (8,8,8), (0,0), sheet=(64,32), grow=1)
    box(glass, M @ rot(20, 10, 60) @ Matrix.Scale(k, 4), (-4,-4,-4), (8,8,8), (32,0), sheet=(64,32), grow=-.5)
    box(cored, M @ rot(20, 10, 60) @ Matrix.Scale(k, 4), (-3,-3,-3), (6,6,6), full=True)

# --- ground, a pit where the blast was, and a real crystal still standing ---
B = Vector((1.35, 3.9, 1.1))
for x in range(-9, 11):
    for y in range(-4, 13):
        d = math.hypot(x + .5 - B.x, y + .5 - B.y)
        if d < 1.7: continue
        up = R.choice((0, 0, 0, 0, 1)) if d > 4.5 and y > 3 else 0
        box(cry if R.random() < .09 else obs, T((x, y, -1 + up)), (0,0,0), (16,16,16), full=True)
for x, y, h in ((-6, 9, 8), (5, 10, 9), (8, 8, 6)):
    for z in range(h): 
        for i in range(2): box(obs, T((x + i, y, z)), (0,0,0), (16,16,16), full=True)
    crystal(T((x + 1, y + .3, h + .9)), 1.3)
crystal(C2, .42)
# --- the blast, in blocks: white in the middle, then yellow, red, smoke ---
for i in range(420):
    d = Vector((R.gauss(0,1), R.gauss(0,1), abs(R.gauss(.25,1)))).normalized(); q = R.random() ** .6; r = 2.5 * q
    s = R.uniform(.25, .62) * (1.1 - .5 * q)
    m = hot[0] if q < .45 else hot[1] if q < .68 else hot[2] if q < .85 else R.choice((hot[3], smoke[0], smoke[1], smoke[2]))
    o = box(m, T(B + d * r) @ rot(*[R.uniform(0, 90) for _ in "xyz"]) @ Matrix.Scale(s, 4), (-8,-8,-8), (16,16,16), full=True)
for i in range(60):
    d = Vector((R.gauss(0,1), R.gauss(-.3,.8), abs(R.gauss(.3,.8)))).normalized(); r = R.uniform(2.7, 5.4)
    if (B + d * r).y < 1.2: continue
    box(R.choice((obs, obs, cry, stone, hot[1], hot[2])), T(B + d * r) @ rot(*[R.uniform(0, 360) for _ in "xyz"]) @ Matrix.Scale(R.choice((.08,.12,.2,.34,.5)), 4), (-8,-8,-8), (16,16,16), full=True)

def lamp(where, to, colour, power, size):
    l = bpy.data.lights.new("l", "AREA"); l.color, l.energy, l.size = colour, power, size
    o = bpy.data.objects.new("l", l); sc.collection.objects.link(o); o.location = where; o.rotation_euler = (Vector(to) - Vector(where)).to_track_quat("-Z", "Y").to_euler()
me = (.9, -.5, 1.5)
lamp((-1.6, -4.4, 2.8), me, (1, .93, .88), 330, 1.6)
lamp((4.2, .6, 2.6), me, (1, .35, .08), 520, 1.4)
lamp((-2.6, 1.4, 2.8), me, (.75, .15, 1), 480, 1.4)
w = bpy.data.worlds.new("w"); sc.world = w; w.use_nodes = True; w.node_tree.nodes["Background"].inputs[0].default_value = (.10, .03, .26, 1); w.node_tree.nodes["Background"].inputs[1].default_value = .7
cam = bpy.data.cameras.new("c"); cam.lens = 27; o = bpy.data.objects.new("c", cam); sc.collection.objects.link(o)
o.location = (.0, -3.5, 1.25); o.rotation_euler = (Vector((.0, 0, 1.62)) - o.location).to_track_quat("-Z", "Y").to_euler(); sc.camera = o
sc.render.engine = "CYCLES"; sc.cycles.samples = samples; sc.cycles.use_denoising = True; sc.cycles.max_bounces = 5; sc.cycles.transparent_max_bounces = 12
sc.render.threads_mode = "FIXED"; sc.render.threads = 6; sc.render.film_transparent = True
sc.render.resolution_x, sc.render.resolution_y, sc.render.resolution_percentage = 1920, 1080, scale
sc.view_settings.view_transform = "Standard"; sc.render.image_settings.file_format = "PNG"; sc.render.image_settings.color_mode = "RGBA"
sc.render.filepath = out; bpy.ops.render.render(write_still=True)
