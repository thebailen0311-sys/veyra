"""Builds the rigged character and all emotes in Blender, saves tools/emotes.blend, exports the bones for the game.
blender -b -P tools/emotes.py -- [preview <folder> [emote ...]]
One unit is one pixel of the player model. The character looks along -Y, its right hand is at -X, up is +Z."""
import bpy, json, math, os, sys
from mathutils import Matrix, Vector, Quaternion, Euler
FPS = 30
sin, cos, pi = math.sin, math.cos, math.pi
V = Vector

# ---- curves ----
def K(t, period, *keys):
    """Keys (time, value or tuple) around a loop; passes every key, stops at turning points, never overshoots."""
    t %= period
    n = len(keys)
    many = isinstance(keys[0][1], (tuple, list))
    get = (lambda i, c: keys[i % n][1][c]) if many else (lambda i, c: keys[i % n][1])
    at = lambda i: keys[i % n][0] + (i // n) * period
    i = max((j for j in range(-1, n) if at(j) <= t), key=at)
    h = at(i + 1) - at(i)
    u = (t - at(i)) / h
    out = []
    for c in range(len(keys[0][1]) if many else 1):
        def slope(j):
            a, b = (get(j, c) - get(j - 1, c)) / (at(j) - at(j - 1)), (get(j + 1, c) - get(j, c)) / (at(j + 1) - at(j))
            return 0 if a * b <= 0 else 2 * a * b / (a + b)
        p0, p1, m0, m1 = get(i, c), get(i + 1, c), slope(i) * h, slope(i + 1) * h
        out.append((2*u**3 - 3*u*u + 1) * p0 + (u**3 - 2*u*u + u) * m0 + (3*u*u - 2*u**3) * p1 + (u**3 - u*u) * m1)
    return tuple(out) if many else out[0]
def mir(p): return (-p[0],) + tuple(p[1:])
def wave(t, period, shift=0): return sin(2 * pi * (t / period + shift))

# ---- the dances: t in seconds; hips and feet in the world, hands in the space of chest, head or world ----
def take_the_l(t):
    P = .76
    foot = lambda u: K(u, P, (0, (2, 0, 0)), (.10, (4.5, -1, 2.5)), (.20, (10, -3, 6)), (.30, (5, -1, 2.2)), (.38, (1.2, 0, 0)), (.50, (.2, .4, 0)), (.58, (.2, .4, 1.1)), (.68, (.8, .2, 0)))
    side = wave(t, P)                       # +1 while the left leg is out
    hop = abs(side) ** 1.3
    return dict(len=P * 4, hips=(-1.7 * side, 0, -1.3 + 1.9 * hop), hipr=(0, 7 * side, -9 * side), chest=(5 - 4 * hop, -5 * side + 6 * wave(t, P * 4), -5 * side),
        head=(-6 + 7 * hop, 4 * side, 11 * side), footL=foot(t), footR=mir(foot(t + P / 2)), kneeL=35, kneeR=35,
        handR=('head', (-1.2, -5.6, 29.6)), elbowR=(-1, -.35, -.25),
        handL=('chest', (9.5 + 2.2 * hop, -2.5 - 1.5 * side, 14.5 + 2.6 * hop)), elbowL=(1, .8, -.2))

def griddy(t):
    P, L = .84, 3.36
    foot = lambda u: K(u, P, (0, (2, 1.6, 0)), (.12, (2.1, -2, 3.4)), (.21, (2.4, -7.2, .4)), (.28, (2.4, -5.4, 2)), (.35, (2.6, -7.4, .4)), (.46, (2.1, -2, 1.9)), (.55, (2, 1.2, 0)), (.70, (1.8, 2.2, 0)))
    swing, step = wave(t, P / 2, .05), wave(t, P)
    eyes = K(t, L, (0, 0.), (1.95, 0.), (2.18, 1.), (3.10, 1.))
    low = lambda s: V((s * 7.2, -1.5 - 6.2 * swing, 14.6 + 1.6 * abs(swing) + 1.4 * max(0, swing)))
    up = lambda s: V((s * 3.1, -5.6, 28.4))
    hand = lambda s: tuple(low(s).lerp(up(s), eyes) + V((s * 2.5, -2.5, 0)) * (4 * eyes * (1 - eyes)))
    e = lambda s: tuple(V((s * .5, 1, -.3)).lerp(V((s * 1, -.1, -.5)), eyes))
    return dict(len=L, hips=(1.1 * step, .5, -1.5 + 1.1 * abs(wave(t, P, .06))), hipr=(-4, 9 * step, 5 * step), chest=(13 + 5 * swing * (1 - eyes) - 17 * eyes, -14 * step, -5 * step),
        head=(-7 - 4 * swing * (1 - eyes) + 4 * eyes, 7 * step, 6 * step + 6 * eyes * step), footL=foot(t), footR=mir(foot(t + P / 2)), kneeL=8, kneeR=8,
        handR=('chest', hand(-1)), handL=('chest', hand(1)), elbowR=e(-1), elbowL=e(1))

def twerk(t):
    L, B = 3.36, .28
    slow = K(t, L, (0, 0.), (2.05, 0.), (2.30, 1.), (3.15, 1.))
    pop = (.5 + .5 * wave(t, B)) * (1 - slow) + (.5 + .5 * wave(t, B * 2)) * slow
    sway = wave(t, L / 2) * (1 - slow) + 1.9 * wave(t, B * 4) * slow
    look = K(t, L, (0, 0.), (.5, 0.), (.95, 1.), (2.1, 1.), (2.6, 0.))
    return dict(len=L, waist=(1.5 * sway, -.8, 13.2 - 1.0 * pop), hipr=(58 - 52 * pop, 0, 5 * sway), chest_world=(57 + 3 * pop, 3 * sway, 2 * sway),
        head=(-46 + 4 * pop, 38 * look, 10 * look), footL=(5.2, 1.2, 0), footR=(-5.2, 1.2, 0), kneeL=48, kneeR=48,
        handL=('world', (5.9 + .3 * sway, -5.2, 8.4)), handR=('world', (-5.9 + .3 * sway, -5.2, 8.4)), elbowL=(1, .5, .3), elbowR=(-1, .5, .3))

def scuba(t):
    L, B = 4.0, 1.0
    down = K(t, L, (0, 0.), (.3, 0.), (2.5, 1.), (2.9, 1.), (3.7, 0.))
    s = wave(t, B)
    lag = wave(t - .12, B)
    return dict(len=L, hips=(1.7 * s, .6 * down, -.7 - 5.6 * down - .5 * abs(s)), hipr=(4 * down, 15 * s, 6 * s), chest=(7 + 5 * down, -22 * s, -11 * lag),
        head=(4 - 9 * down, 10 * s, 9 * lag), footL=(3.4 + 1.2 * down, .3, 0), footR=(-3.4 - 1.2 * down, .3, 0), kneeL=20 + 32 * down, kneeR=20 + 32 * down,
        handR=('head', (-.3, -5.7, 26.8)), elbowR=(-1, -.15, -.7),
        handL=('chest', (7.6 + 3.8 * lag, -1.2, 31.2 - .5 * abs(lag))), elbowL=(1, .3, .1))

def floss(t):
    B, L = .27, 1.08
    out, through = 8.0, 0
    def arm(side):
        # Both arms go to the same side together; the inner one crosses in front, then behind.
        keys = []
        for b, (s, y) in enumerate([(1, -1), (-1, 1), (1, 1), (-1, -1)]):
            outer = s == side
            keys.append((b * B, (s * 12.3, -.5, 15.4) if outer else (s * 5.4, 5.3 * y, 14.6)))
            ny = [(1, -1), (-1, 1), (1, 1), (-1, -1)][(b + 1) % 4]
            cross = y if not outer else ny[1]
            keys.append((b * B + B / 2, (side * 5.2, 4.9 * cross, 12.4)))
        return K(t, L, *keys)
    s = cos(pi * t / B)
    return dict(len=L * 2, hips=(-2.3 * s, 0, -.9 - .5 * (1 - abs(s))), hipr=(0, 0, 10 * s), chest=(2, 5 * s, -14 * s), head=(0, 0, 5 * s),
        footL=(3.3, 0, 0), footR=(-3.3, 0, 0), kneeL=10, kneeR=10, handR=('chest', arm(-1)), handL=('chest', arm(1)), elbowR=(-.4, 1, 0), elbowL=(.4, 1, 0))

def dab(t):
    H, L = 1.5, 3.0
    side = 1 if t % L < H else -1            # which way the straight arm points
    u = t % H
    k = K(u, H, (0, 0.), (.18, -.16), (.36, 1.08), (.46, .97), (.56, 1.), (1.08, 1.), (1.36, 0.))
    c = max(0, min(1, k))
    beat = abs(wave(t, .75))
    rest = lambda s: V((s * 7.8, -2.4, 14.6 + .8 * beat))
    fold, reach = -side, side
    hands = {fold: rest(fold).lerp(V((fold * -.6 + 0, -7.4, 27.4)), k), reach: rest(reach).lerp(V((reach * 13.4, 1.4, 27.6)), k)}
    poles = {fold: V((fold * .5, 1, -.3)).lerp(V((fold * 1, -1.0, .75)), c), reach: V((reach * .5, 1, -.3))}
    return dict(len=L, hips=(-1.5 * side * k, .2, -.7 - .6 * beat * (1 - c) - 1.7 * k), hipr=(0, 8 * side * k, 4 * side * k), chest=(4 + 7 * k, 7 * side * k, 11 * side * k),
        head=(24 * k + 3 * beat * (1 - c), -30 * side * k, 14 * side * k), footL=(3.4 + .8 * c, 0, 0), footR=(-3.4 - .8 * c, 0, 0), kneeL=22, kneeR=22,
        handL=('chest', tuple(hands[1])), handR=('chest', tuple(hands[-1])), elbowL=tuple(poles[1]), elbowR=tuple(poles[-1]))

def hello(t):
    L = 2.4
    s, sway = wave(t, .6), wave(t, L)
    lag = wave(t - .07, .6)
    return dict(len=L, hips=(1.4 + .5 * sway, 0, -.5 + .25 * wave(t, .6, .25)), hipr=(0, -5, 5 + 2 * sway), chest=(1, 6, -9 - 2 * s), head=(-3 + 2 * wave(t, 1.2), -5, 9 + 5 * sway),
        footL=(2.4, 0, 0), footR=(-3.6, -1.4, 0), kneeL=10, kneeR=24, handR=('chest', (-10.6 + 3.1 * lag, -2.2, 28.6 - .35 * abs(lag))), elbowR=(-.75, .25, -1),
        handL=('chest', (6.4, -2.4, 13.9)), elbowL=(1, .55, .1))

def sit(t):
    L = 4.8
    a, tap = wave(t, L), max(0, wave(t, .6)) ** 1.5
    turn = K(t, L, (0, 0.), (1.1, 0.), (1.6, 1.), (2.5, 1.), (3.1, -.7), (4.0, -.7))
    return dict(len=L, hips=(0, 0, -9.9), hipr=(-14, 0, 0), chest=(-9 + 1.6 * a, 0, 2 * turn), head=(16 + 3 * a - 3 * tap, 32 * turn, -5 * turn),
        footL=(3.1, -9.2, 0), footR=(-3.4, -10.2, 1.6 * tap), kneeL=16, kneeR=18, handL=('world', (7.2, 7.2, 1.4)), handR=('world', (-7.2, 7.2, 1.4)), elbowL=(.4, 1, .2), elbowR=(-.4, 1, .2))

EMOTES = [('take_the_l', take_the_l), ('griddy', griddy), ('twerk', twerk), ('scuba', scuba), ('floss', floss), ('dab', dab), ('wave', hello), ('sit', sit)]

# ---- from a pose to the eleven bones ----
def rot(d):
    """Pitch forward, yaw to the character's left, roll to its left; degrees."""
    x, z, y = (math.radians(a) for a in d)
    return Matrix.Rotation(z, 3, 'Z') @ Matrix.Rotation(y, 3, 'Y') @ Matrix.Rotation(x, 3, 'X')

def limb(root, goal, a, b, pole, back):
    """Two bones from root to goal, the joint pushed towards pole. Returns both turns, the joint and the end."""
    to = goal - root
    d = max(abs(a - b) + .05, min(a + b - .02, to.length))
    way = to.normalized()
    pole = (pole - way * pole.dot(way))
    pole = pole.normalized() if pole.length > 1e-4 else V((0, 1, 0))
    c = (a * a + d * d - b * b) / (2 * a * d)
    joint = root + way * (a * c) + pole * (a * math.sqrt(max(0, 1 - c * c)))
    end = root + way * d
    out = []
    side = None
    for u in ((joint - root).normalized(), (end - joint).normalized()):
        z = -u
        f = pole * (-1 if back else 1)       # where the front of the limb looks
        if side is None:
            y = -(f - u * f.dot(u)).normalized()
            side = y.cross(z).normalized()
        y = z.cross(side).normalized()
        out.append(Matrix((side, y, z)).transposed())
    return out[0], out[1], joint, end

def solve(p):
    r = {}
    Rh = rot(p['hipr'])
    H = V(p['waist']) - Rh @ V((0, 0, 6)) if 'waist' in p else V((0, 0, 12)) + V(p['hips'])
    Rc = rot(p['chest_world']) if 'chest_world' in p else Rh @ rot(p['chest'])
    W = H + Rh @ V((0, 0, 6))
    N = W + Rc @ V((0, 0, 6))
    Rk = Rc @ rot(p['head'])
    r['hips'], r['chest'], r['head'] = (Rh, H), (Rc, W), (Rk, N)
    for s, n in ((-1, 'R'), (1, 'L')):
        S = W + Rc @ V((s * 5, 0, 4))
        space, at = p['hand' + n]
        at = V(at)
        goal = at if space == 'world' else N + Rk @ (at - V((0, 0, 24))) if space == 'head' else W + Rc @ (at - V((0, 0, 18)))
        u, l, j, e = limb(S, goal, 4, 6, Rc @ V(p['elbow' + n]), True)
        r['arm' + n], r['fore' + n] = (u, S), (l, j)
        T = H + Rh @ V((s * 1.9, 0, 0))
        out = math.radians(p['knee' + n]) * s
        pole = rot((0, p['hipr'][1] * .5, 0)) @ V((sin(out), -cos(out), .12))
        foot = V(p['foot' + n])
        aim = foot.copy()
        for _ in range(4):                    # the lowest corner of the sole touches the ground, not its middle
            u, l, j, e = limb(T, aim, 6, 6, pole, False)
            low = min((e + l @ V((x, y, 0))).z for x in (-2, 2) for y in (-2, 2))
            aim.z += foot.z - low
        r['leg' + n], r['shin' + n] = (u, T), (l, j)
    return r

REST = dict(hips=(0, 0, 12), chest=(0, 0, 18), head=(0, 0, 24), armR=(-5, 0, 22), foreR=(-5, 0, 18), armL=(5, 0, 22), foreL=(5, 0, 18), legR=(-1.9, 0, 12), shinR=(-1.9, 0, 6), legL=(1.9, 0, 12), shinL=(1.9, 0, 6))
PARENT = dict(chest='hips', head='chest', armR='chest', armL='chest', foreR='armR', foreL='armL', legR='hips', legL='hips', shinR='legR', shinL='legL')
TIP = dict(hips=(0, 0, 18), chest=(0, 0, 24), head=(0, 0, 32), armR=(-5, 0, 18), foreR=(-5, 0, 12), armL=(5, 0, 18), foreL=(5, 0, 12), legR=(-1.9, 0, 6), shinR=(-1.9, 0, 0), legL=(1.9, 0, 6), shinL=(1.9, 0, 0))

# ---- game: x stays, y runs down from the neck, z runs to the back ----
C = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))
def game(r):
    pos = lambda v: (v.x, 24 - v.z, v.y)
    q = lambda m: tuple((lambda k: (k.x, k.y, k.z, k.w))((C @ m @ C.transposed()).to_quaternion()))
    out = []
    parts = [('head', None, r['head'][1]), ('chest', 'hips', r['chest'][1] + r['chest'][0] @ V((0, 0, 6)))] + [(a + s, b + s, r[a + s][1]) for a, b in (('arm', 'fore'), ('leg', 'shin')) for s in 'RL']
    for up, low, at in parts:
        out += [*pos(at), *q(r[up][0]), *(q(r[up][0].transposed() @ r[low][0]) if low else (0, 0, 0, 1))]
    return out

def build():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.fps = FPS
    arm = bpy.data.objects.new('Veyra rig', bpy.data.armatures.new('Veyra rig'))
    sc.collection.objects.link(arm)
    bpy.context.view_layer.objects.active = arm
    bpy.ops.object.mode_set(mode='EDIT')
    for n in REST:
        b = arm.data.edit_bones.new(n)
        b.head, b.tail = REST[n], TIP[n]
        b.roll = 0
        if n in PARENT: b.parent = arm.data.edit_bones[PARENT[n]]
    bpy.ops.object.mode_set(mode='OBJECT')
    arm.show_in_front = True
    colours = dict(skin=(.80, .56, .43), shirt=(.10, .62, .66), trousers=(.20, .20, .62), shoe=(.22, .22, .24), hair=(.16, .09, .05), white=(.95, .95, .95), eye=(.18, .16, .55))
    mats = {}
    for n, c in colours.items():
        mats[n] = m = bpy.data.materials.new(n)
        m.diffuse_color = (*c, 1)
    def box(name, x0, x1, y0, y1, z0, z1, bones, joint, paint):
        n, verts, faces, mat = 12 if joint else 1, [], [], []
        for i in range(n + 1):
            z = z0 + (z1 - z0) * i / n
            verts += [(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)]
        faces.append((3, 2, 1, 0)); mat.append(paint(z0))
        for i in range(n):
            for k in range(4): faces.append((i*4+k, i*4+(k+1)%4, i*4+4+(k+1)%4, i*4+4+k)); mat.append(paint(z0 + (z1 - z0) * (i + .5) / n))
        faces.append((n*4, n*4+1, n*4+2, n*4+3)); mat.append(paint(z1))
        me = bpy.data.meshes.new(name); me.from_pydata(verts, [], faces)
        ob = bpy.data.objects.new(name, me); sc.collection.objects.link(ob)
        used = list(dict.fromkeys(mat))
        for u in used: me.materials.append(mats[u])
        for f, u in zip(me.polygons, mat): f.material_index = used.index(u)
        gs = [ob.vertex_groups.new(name=b) for b in bones]
        for i, v in enumerate(verts):
            k = 1 if not joint else max(0, min(1, (v[2] - joint + 2) / 4))
            gs[0].add([i], k, 'REPLACE')
            if joint: gs[1].add([i], 1 - k, 'REPLACE')
        mod = ob.modifiers.new('rig', 'ARMATURE'); mod.object = arm; mod.use_deform_preserve_volume = True
        ob.parent = arm
    box('body', -4, 4, -2, 2, 12, 24, ('chest', 'hips'), 18, lambda z: 'shirt')
    box('head', -4, 4, -4, 4, 24, 32, ('head',), 0, lambda z: 'skin')
    box('hair', -4.2, 4.2, -4.2, 4.2, 30, 32.3, ('head',), 0, lambda z: 'hair')
    box('hair back', -4.2, 4.2, 1, 4.2, 25, 30, ('head',), 0, lambda z: 'hair')
    for s in (-1, 1):
        box('eye', s*2-1, s*2+1, -4.1, -3.9, 27, 28, ('head',), 0, lambda z: 'white')
        box('pupil', s*1.5-.5, s*1.5+.5, -4.2, -4, 27, 28, ('head',), 0, lambda z: 'eye')
        n = 'L' if s > 0 else 'R'
        box('arm' + n, s*6-2, s*6+2, -2, 2, 12, 24, ('arm' + n, 'fore' + n), 18, lambda z: 'shirt' if z > 19.5 else 'skin')
        box('leg' + n, s*2-2, s*2+2, -2, 2, 0, 12, ('leg' + n, 'shin' + n), 6, lambda z: 'shoe' if z < 2 else 'trousers')
    return arm

def main():
    args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    arm = build()
    arm.animation_data_create()
    folder = 'src/client/resources/assets/halcyon/emotes/'
    os.makedirs(folder, exist_ok=True)
    acts = {}
    for name, dance in EMOTES:
        frames = round(dance(0)['len'] * FPS)
        act = acts[name] = bpy.data.actions.new(name)
        act.use_fake_user = True
        arm.animation_data.action = act
        rows, last = [], {}
        for f in range(frames + 1):
            r = solve(dance((f % frames) / FPS))
            pose = {}
            for n, (R, at) in r.items():
                pose[n] = Matrix.Translation(at) @ R.to_4x4() @ Matrix.Translation(-V(REST[n])) @ arm.data.bones[n].matrix_local
            for n in REST:
                b, pb, up = arm.data.bones[n], arm.pose.bones[n], PARENT.get(n)
                m = b.convert_local_to_pose(pose[n], b.matrix_local, parent_matrix=pose[up] if up else Matrix(), parent_matrix_local=arm.data.bones[up].matrix_local if up else Matrix(), invert=True)
                loc, q, _ = m.decompose()
                if n in last and last[n].dot(q) < 0: q.negate()
                last[n] = q
                pb.rotation_mode = 'QUATERNION'
                pb.location, pb.rotation_quaternion = loc, q
                pb.keyframe_insert('location', frame=f + 1)
                pb.keyframe_insert('rotation_quaternion', frame=f + 1)
            if f < frames: rows.append([round(v * 1000) for v in game(r)])
        with open(folder + name + '.json', 'w', newline='\n') as o: json.dump({'fps': FPS, 'frames': rows}, o, separators=(',', ':'))
        print('EMOTE', name, frames, 'frames')
    arm.animation_data.action = acts['take_the_l']
    bpy.ops.wm.save_as_mainfile(filepath=os.path.abspath('tools/emotes.blend'), compress=True)
    if args[:1] == ['preview']:
        sc = bpy.context.scene
        cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam')); sc.collection.objects.link(cam); sc.camera = cam
        cam.data.type, cam.data.ortho_scale = 'ORTHO', 44
        cam.location = (-38, -90, 34)
        cam.rotation_euler = (V((0, 0, 16)) - cam.location).to_track_quat('-Z', 'Y').to_euler()
        me = bpy.data.meshes.new('floor'); me.from_pydata([(-20, -20, 0), (20, -20, 0), (20, 20, 0), (-20, 20, 0)], [], [(0, 1, 2, 3)]); fl = bpy.data.objects.new('floor', me); sc.collection.objects.link(fl)
        fm = bpy.data.materials.new('floor'); fm.diffuse_color = (.10, .10, .11, 1); me.materials.append(fm)
        sc.render.engine = 'BLENDER_WORKBENCH'
        sh = sc.display.shading; sh.light, sh.color_type, sh.show_shadows, sh.show_cavity = 'STUDIO', 'MATERIAL', True, True
        sc.render.resolution_x = sc.render.resolution_y = 230
        sc.render.image_settings.file_format = 'PNG'
        for name, act in acts.items():
            if args[2:] and name not in args[2:]: continue
            arm.animation_data.action = act
            n = int(act.frame_range[1]) - 1
            span = min(n, 40) if name in ('take_the_l', 'floss') else n
            for i in range(9):
                sc.frame_set(1 + round(span * i / 9))
                sc.render.filepath = os.path.abspath(f'{args[1]}/{name}_{i}.png')
                bpy.ops.render.render(write_still=True)
main()
