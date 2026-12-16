#!/usr/bin/env python3
"""Offline stills of the Metamorph relic's shapes (rf122): Facsimile parts grafted onto a player, and the new parts
on their own. Run from the repo root after tools/gen_facsimile.py:

    python3 tools/preview_shapes.py            ->  tools/preview/shapes_on_player.png, tools/preview/shape_parts.png

Grafts are placed with the numbers in core.shape.GraftPlace and core.shape.Shape (keep them in step). The player is
drawn in plain colours (no vanilla skin is available offline); grafts use the real atlas and the biomass skin,
tinted as the client tints them. Orthographic, painter's algorithm, one quad per texel.
"""
import json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(__file__))
import gen_facsimile as G  # noqa: E402  (REGIONS, TILED)

DATA = 'src/main/resources/data/relicforge/relicforge/facsimile'
ATLAS = Image.open('src/main/resources/assets/relicforge/textures/entity/facsimile.png').convert('RGBA')
OUT = 'tools/preview'


# --- matrices (row vectors are not used: M @ [x, y, z, 1]) -------------------------------------------------------

def T(x, y, z):
    m = np.eye(4); m[:3, 3] = (x, y, z); return m


def S(x, y, z):
    return np.diag([x, y, z, 1.0])


def R(xd, yd, zd):
    """Z, then Y, then X (M = Rz Ry Rx), degrees: as Mat4.rotate and a model part."""
    def rx(a):
        c, s = math.cos(a), math.sin(a); m = np.eye(4); m[1, 1] = c; m[1, 2] = -s; m[2, 1] = s; m[2, 2] = c; return m
    def ry(a):
        c, s = math.cos(a), math.sin(a); m = np.eye(4); m[0, 0] = c; m[0, 2] = s; m[2, 0] = -s; m[2, 2] = c; return m
    def rz(a):
        c, s = math.cos(a), math.sin(a); m = np.eye(4); m[0, 0] = c; m[0, 1] = -s; m[1, 0] = s; m[1, 1] = c; return m
    return rz(math.radians(zd)) @ ry(math.radians(yd)) @ rx(math.radians(xd))


TO_MODEL = S(-1, -1, 1)

# GraftPlace.of / shoulder / elbow: (mount, at, rot, mirror)
PLACES = {
    'head': ('head', (0, -8, 0), (0, 0, 0), False),
    'temple_l': ('head', (4, -4.5, 0.5), (0, 0, 90), False),
    'temple_r': ('head', (-4, -4.5, 0.5), (0, 0, -90), True),
    'nape': ('head', (0, -3.5, 4), (90, 0, 0), False),
    'back': ('body', (0, 4, 2), (90, 0, 0), False),
    'upper_back': ('body', (-1.8, 2, 2), (38, 0, 0), False),
    'chest': ('body', (0, 4.5, -2), (-90, 0, 0), False),
    'collar_l': ('body', (3.0, 1.4, -2), (-90, 0, 0), False),
    'collar_r': ('body', (-3.0, 1.4, -2), (-90, 0, 0), True),
    'blade_l': ('body', (3.0, 1.4, 2), (90, 0, 0), False),
    'blade_r': ('body', (-3.0, 1.4, 2), (90, 0, 0), True),
    'hip_l': ('body', (2.0, 11.2, -2), (-90, 0, 0), False),
    'hip_r': ('body', (-2.0, 11.2, -2), (-90, 0, 0), True),
    'shoulder_l': ('arm_l', (1, -2, 0), (0, 0, 25), False),
    'shoulder_r': ('arm_r', (-1, -2, 0), (0, 0, -25), True),
    'shoulder_cap_l': ('arm_l', (1, -2, 0), (0, 0, 0), False),
    'shoulder_cap_r': ('arm_r', (-1, -2, 0), (0, 0, 0), True),
    # The Bloom's growths keep the frame they were made in on a Bloomed: the head's own, and the back's (a shell at 3/4).
    'crown': ('head', (0, 0, 0), (0, 0, 0), False),
    'shell': ('body', (-0.375, 12.5, -0.625), (0, 0, 0), False, 0.75),
}

# GraftMotion.hand: {wrist, talon curl} degrees, how an arms shape holds its hand cocked to strike (rf339).
HAND_SET = {'claws': (-25, 30)}

# Shape: (slot, arm, growths, graftWidth, graftLength)
ROOTS = ['sinew_roots@collar_l', 'sinew_roots@collar_r', 'sinew_roots@blade_l', 'sinew_roots@blade_r']
HIPS = ['sinew_roots@hip_l', 'sinew_roots@hip_r']
SHAPES = {
    'claws': ('arms', 'claws', ROOTS, 1.8, 0.62),
    'blade': ('arms', 'blade', ROOTS, 1.8, 0.6),
    'hammerfist': ('arms', 'hammerfist', ROOTS, 0.95, 0.62),
    'whipfist': ('arms', 'whipfist', ROOTS, 1.8, 0.62),
    'tendrils': ('arms', 'grasping', ROOTS + ['tendrils@back'], 1.7, 0.6),
    'carapace': ('hide', '', ['carapace@back', 'carapace@chest', 'pauldron@shoulder_cap_l', 'pauldron@shoulder_cap_r'], 1, 1),
    'bone_shield': ('hide', 'bone_shield', [], 1.6, 0.62),
    'musclemass': ('hide', 'swollen', ROOTS + ['hump@back'], 1.0, 0.62),
    'many_eyes': ('senses', '', ['eye_spread@temple_l', 'eye_spread@temple_r', 'eye_spread@nape', 'eye_stalk@upper_back'], 1, 1),
    # rf147 legs: fitted so the foot is Shape.LEG_DROP below the hip.
    'hindlegs': ('legs', 'backward_knee', HIPS, 1.3, 0),
    'pillars': ('legs', 'stumps', HIPS, 0.9, 0),
    'clingers': ('legs', 'hand_feet', HIPS, 1.3, 0),
    # The Bloom's (zombie outbreak thread E): only on relics carrying a strain's origin.
    'club_fists': ('arms', 'inf_arm_military_club_overgrown', ROOTS, 1.2, 0.7),
    'spore_barrel': ('arms', 'inf_arm_military_barrel2_overgrown', ROOTS, 1.2, 0.7),
    'bracket_shell': ('hide', '', ['inf_bulwark2_overgrown_t0@shell'], 1, 1),
    'bloom_crown': ('senses', '', ['inf_dweller3_overgrown_h0@crown', 'inf_dweller3_overgrown_h1@crown'], 1, 1),
}
LEG_DROP = 12


def place_root(where, width=1.0, length=1.0):
    mount, at, rot, mirror = PLACES[where][:4]
    k = PLACES[where][4] if len(PLACES[where]) > 4 else 1.0
    return mount, T(*at) @ TO_MODEL @ R(*rot) @ S(width * k, length * k, width * k), mirror


def shoulder_root(left, width, length):
    return ('arm_l' if left else 'arm_r'), T(1 if left else -1, -2, 0) @ TO_MODEL @ S(width, length, width)


def elbow_root(left, width, length):
    return ('arm_l' if left else 'arm_r'), T(1 if left else -1, 3, 0) @ TO_MODEL @ S(width, length, width)


# --- parts --------------------------------------------------------------------------------------------------------

_parts = {}


def load(slot, pid):
    k = (slot, pid)
    if k not in _parts:
        with open(f'{DATA}/{slot}/{pid}.json') as f:
            _parts[k] = json.load(f)
    return _parts[k]


def mirrored(cubes):
    out = []
    for c in cubes:
        faces = {('west' if k == 'east' else 'east' if k == 'west' else k): v for k, v in c.get('faces', {}).items()}
        out.append({'from': [-c['to'][0], c['from'][1], c['from'][2]], 'to': [-c['from'][0], c['to'][1], c['to'][2]],
                    'mat': c['mat'], 'faces': faces})
    return out


def graft(part, mirror):
    """core.shape.Graft.of"""
    out, index = [], {}
    for b in part['bones']:
        parent = index.get(b.get('parent'), -1) if b.get('parent') else -1
        ps = out[parent]['stretch'] if parent >= 0 else 1
        pivot = [b['pivot'][0], b['pivot'][1] * ps, b['pivot'][2]]
        rot = list(b.get('rot', [0, 0, 0]))
        stretch = b.get('stretch', [1, 1])[0]
        cubes = b['cubes']
        if mirror:
            pivot[0] = -pivot[0]; rot[1] = -rot[1]; rot[2] = -rot[2]; cubes = mirrored(cubes)
        index[b['name']] = len(out)
        out.append({'name': b['name'], 'parent': parent, 'pivot': pivot, 'rot': rot, 'stretch': stretch, 'role': b['role'],
                    'cubes': cubes})
    return out


def knit(bones, k, overlap=1.5):
    """core.shape.Graft.knit: root first, each bone after its parent."""
    depth = []
    for b in bones:
        depth.append(0 if b['parent'] < 0 else depth[b['parent']] + 1)
    t = max(0.0, min(1.0, k)) * (max(depth) + overlap)
    return [max(0.0, min(1.0, (t - d) / overlap)) for d in depth]


def curl(bones, grow, age, salt):
    """GraftDraw.curl: bones still knitting writhe, the less grown the more."""
    out = {}
    phase = (salt & 1023) / 97
    for i, b in enumerate(bones):
        loose = 1 - grow[i]
        if loose <= 0 or b['parent'] < 0:
            continue
        a = 55 * loose
        out[b['name']] = (math.sin(age * 0.9 + i * 1.7 + phase) * a, 0, math.cos(age * 0.7 + i * 2.3 + phase) * a * 0.6)
    return out


def frames(bones, root, extra=None, grow=None):
    f = []
    for i, b in enumerate(bones):
        base = root if b['parent'] < 0 else f[b['parent']]
        e = (extra or {}).get(b['name'], (0, 0, 0))
        m = base @ T(*b['pivot']) @ R(b['rot'][0] + e[0], b['rot'][1] + e[1], b['rot'][2] + e[2])
        if grow is not None and grow[i] < 1:
            g = max(0.02, grow[i]); m = m @ S(g, g, g)
        f.append(m)
    return f


# --- drawing --------------------------------------------------------------------------------------------------------

class Scene:
    def __init__(self):
        self.quads = []  # (depth, [pts], rgb)

    def add_quad(self, pts, rgb, normal):
        self.quads.append((pts, rgb, normal))


FACE_CORNERS = {
    # TL, TR, BL (as FacsimileModel.cube: texture top-left first, seen from outside)
    'north': lambda x0, y0, z0, x1, y1, z1: ((x1, y1, z0), (x0, y1, z0), (x1, y0, z0)),
    'south': lambda x0, y0, z0, x1, y1, z1: ((x0, y1, z1), (x1, y1, z1), (x0, y0, z1)),
    'west': lambda x0, y0, z0, x1, y1, z1: ((x0, y1, z0), (x0, y1, z1), (x0, y0, z0)),
    'east': lambda x0, y0, z0, x1, y1, z1: ((x1, y1, z1), (x1, y1, z0), (x1, y0, z1)),
    'up': lambda x0, y0, z0, x1, y1, z1: ((x0, y1, z0), (x1, y1, z0), (x0, y1, z1)),
    'down': lambda x0, y0, z0, x1, y1, z1: ((x1, y0, z0), (x0, y0, z0), (x1, y0, z1)),
}


def mul_rgb(c, t):
    return tuple(int(c[i] * t[i] / 255) for i in range(3))


def texel_grid(region, w, h, salt):
    x, y, rw, rh = G.REGIONS[region]
    if region in G.TILED:
        tw, th = max(1, min(rw, round(w))), max(1, min(rh, round(h)))
        r = (salt * 2654435761) & 0xFFFFFFFF
        ox, oy = r % (rw - tw + 1), (r >> 12) % (rh - th + 1)
        return [[ATLAS.getpixel((x + ox + i, y + oy + j)) for i in range(tw)] for j in range(th)]
    n = 16
    return [[ATLAS.getpixel((x + int((i + 0.5) * rw / n), y + int((j + 0.5) * rh / n))) for i in range(n)] for j in range(n)]


def draw_cube(scene, m, cube, stretch, skin, tint, salt):
    (x0, y0, z0), (x1, y1, z1) = cube['from'], cube['to']
    y0, y1 = y0 * stretch, y1 * stretch
    dims = {'north': (x1 - x0, y1 - y0), 'south': (x1 - x0, y1 - y0), 'west': (z1 - z0, y1 - y0), 'east': (z1 - z0, y1 - y0),
            'up': (x1 - x0, z1 - z0), 'down': (x1 - x0, z1 - z0)}
    for fi, (face, corners) in enumerate(FACE_CORNERS.items()):
        mat = cube.get('faces', {}).get(face, cube['mat'])
        is_skin = mat == 'skin' or mat not in G.REGIONS
        region = skin if is_skin else mat
        tl, tr, bl = [np.array(m @ np.array([*p, 1.0]))[:3] for p in corners(x0, y0, z0, x1, y1, z1)]
        w, h = dims[face]
        grid = texel_grid(region, w, h, salt * 7 + fi)
        rows, cols = len(grid), len(grid[0])
        du, dv = (tr - tl) / cols, (bl - tl) / rows
        normal = np.cross(bl - tl, tr - tl)  # outward
        for j in range(rows):
            for i in range(cols):
                c = grid[j][i]
                if c[3] < 128:
                    continue
                rgb = mul_rgb(c, tint) if is_skin else c[:3]
                p = tl + du * i + dv * j
                scene.add_quad([p, p + du, p + du + dv, p + dv], rgb, normal)


def draw_part(scene, root, bones, skin, tint, extra=None, only=None, salt=0, grow=None):
    f = frames(bones, root, extra, grow)
    for i, b in enumerate(bones):
        if only and b['name'] not in only:
            continue
        if grow is not None and grow[i] <= 0.02:
            continue
        for k, c in enumerate(b['cubes']):
            draw_cube(scene, f[i] @ S(1, b['stretch'], 1), c, 1.0, skin, tint, salt + i * 977 + k * 131)
    return f


def flat_box(scene, m, fr, to, rgb):
    (x0, y0, z0), (x1, y1, z1) = fr, to
    for face, corners in FACE_CORNERS.items():
        tl, tr, bl = [np.array(m @ np.array([*p, 1.0]))[:3] for p in corners(x0, y0, z0, x1, y1, z1)]
        br = tr + bl - tl
        scene.add_quad([tl, tr, br, bl], rgb, np.cross(bl - tl, tr - tl))


# --- the player ------------------------------------------------------------------------------------------------------

SKIN_RGB, SHIRT, PANTS, HAIR, EYES = (198, 150, 118), (60, 168, 180), (58, 60, 140), (64, 40, 24), (60, 70, 160)


def player_parts(pose):
    """Model parts: name -> matrix (model space, Y down, front -Z). A pose with 'al'/'ar'/'ll'/'lr' limbs (from
    GraftMotion: pitch, abd, twist, bend) turns the limbs as GraftDraw.poseLimb does."""
    a = pose.get
    if 'al' in pose:
        al, ar, ll, lr = pose['al'], pose['ar'], pose['ll'], pose['lr']
        return {
            'head': T(0, 0, 0), 'body': T(0, 0, 0),
            'arm_l': T(5, 2, 0) @ R(al[0], al[2], -al[1]),
            'arm_r': T(-5, 2, 0) @ R(ar[0], -ar[2], ar[1]),
            'leg_l': T(1.9, 12, 0) @ R(ll[0], 0, -ll[1]),
            'leg_r': T(-1.9, 12, 0) @ R(lr[0], 0, lr[1]),
        }
    return {
        'head': T(0, 0, 0) @ R(a('head_x', 0), a('head_y', 0), 0),
        'body': T(0, 0, 0),
        'arm_l': T(5, 2, 0) @ R(a('arm_l_x', 0), 0, a('arm_l_z', -6)),
        'arm_r': T(-5, 2, 0) @ R(a('arm_r_x', 0), 0, a('arm_r_z', 6)),
        'leg_l': T(1.9, 12, 0) @ R(a('leg_l_x', 0), 0, 0),
        'leg_r': T(-1.9, 12, 0) @ R(a('leg_r_x', 0), 0, 0),
    }


def draw_player(scene, world, parts, hide_arms=False, hide_legs=False):
    flat_box(scene, world @ parts['head'], (-4, -8, -4), (4, 0, 4), SKIN_RGB)
    flat_box(scene, world @ parts['head'], (-4.05, -8.05, -4.05), (4.05, -6, 4.05), HAIR)
    flat_box(scene, world @ parts['head'], (-3, -4, -4.06), (-1, -3, -4.0), EYES)
    flat_box(scene, world @ parts['head'], (1, -4, -4.06), (3, -3, -4.0), EYES)
    flat_box(scene, world @ parts['body'], (-4, 0, -2), (4, 12, 2), SHIRT)
    if not hide_arms:
        flat_box(scene, world @ parts['arm_l'], (-1, -2, -2), (3, 10, 2), SHIRT)
        flat_box(scene, world @ parts['arm_l'], (-1.02, 4, -2.02), (3.02, 10.02, 2.02), SKIN_RGB)
        flat_box(scene, world @ parts['arm_r'], (-3, -2, -2), (1, 10, 2), SHIRT)
        flat_box(scene, world @ parts['arm_r'], (-3.02, 4, -2.02), (1.02, 10.02, 2.02), SKIN_RGB)
    if not hide_legs:
        flat_box(scene, world @ parts['leg_l'], (-2, 0, -2), (2, 12, 2), PANTS)
        flat_box(scene, world @ parts['leg_r'], (-2, 0, -2), (2, 12, 2), PANTS)


def wear(scene, world, parts, shapes, tint, skin='skin_biomass', k=1.0, age=0.0, pose=None):
    """Draws the shapes on the player (ClientShapes does the same in game), knit k of the way (GraftDraw). Returns
    whether the arms and the legs are replaced."""
    pose = pose or {}
    arms = next((s for s in shapes if SHAPES[s][0] == 'arms'), None)
    hide = next((s for s in shapes if SHAPES[s][0] == 'hide'), None)
    swell = 1.2 if hide == 'musclemass' else 1.0
    arm_shape = arms or (hide if hide == 'musclemass' else None)
    lower_frames = {}
    if arm_shape and k > 0.01:
        _, part_id, _, w, l = SHAPES[arm_shape]
        part = load('arm', part_id)
        for left in (True, False):
            mount, root = shoulder_root(left, w * swell * (0.45 + 0.55 * k), l * swell)
            bones = graft(part, not left)
            grow = knit(bones, k)
            bend = pose['al' if left else 'ar'][3] if 'al' in pose else 8
            extra = {n: list(e) for n, e in curl(bones, grow, age, 11 if left else 13).items()}
            wrist, talons = HAND_SET.get(arm_shape, (0, 0))
            for b in bones:
                if b['role'] == 'lower':
                    e = extra.setdefault(b['name'], [0, 0, 0])
                    e[0] += bend
                elif b['role'] == 'end':
                    extra.setdefault(b['name'], [0, 0, 0])[0] += wrist
                elif b['role'] == 'claw' and bones[b['parent']]['role'] == 'end':
                    extra.setdefault(b['name'], [0, 0, 0])[0] += talons
            f = draw_part(scene, world @ parts[mount] @ root, bones, skin, tint, salt=11 if left else 13, grow=grow,
                          extra=extra)
            lower_frames[left] = (f[[b['name'] for b in bones].index('lower')], w * swell, l * swell)
    for s in shapes:
        slot, part_id, growths, w, l = SHAPES[s]
        if s == 'bone_shield':
            part = load('arm', 'bone_shield')
            bones = graft(part, False)
            shield = bones[[b['name'] for b in bones].index('shield')]
            if True in lower_frames:
                frame = lower_frames[True][0]
            else:
                mount, root = elbow_root(True, w, l)
                frame = world @ parts[mount] @ root
            if k > 0.01:
                for n, c in enumerate(shield['cubes']):
                    draw_cube(scene, frame @ T(*shield['pivot']) @ S(k, shield['stretch'] * k, k), c, 1.0, skin, tint, 900 + n)
        for g in growths:
            gid, where = g.split('@')
            mount, root, mirror = place_root(where)
            bones = graft(load('growth', gid), mirror)
            grow = knit(bones, k)
            salt = sum(ord(ch) * 31 ** i for i, ch in enumerate(g)) & 0xFFFF
            draw_part(scene, world @ parts[mount] @ root, bones, skin, tint, salt=salt, grow=grow, extra=curl(bones, grow, age, salt))
    legs = next((s for s in shapes if SHAPES[s][0] == 'legs'), None)
    if legs and k > 0.01:
        _, part_id, _, w, _ = SHAPES[legs]
        part = load('leg', part_id)
        for left in (True, False):
            bones = graft(part, not left)
            l = LEG_DROP / part_length(bones)
            bend = pose['ll' if left else 'lr'][3] if 'll' in pose else 4
            grow = knit(bones, k)
            extra = {n: list(e) for n, e in curl(bones, grow, age, 17 if left else 19).items()}
            for b in bones:
                if b['role'] in ('lower', 'end'):
                    e = extra.setdefault(b['name'], [0, 0, 0])
                    e[0] += -bend if b['role'] == 'lower' else bend * 0.7
            root = TO_MODEL @ S(w * (0.45 + 0.55 * k), l, w * (0.45 + 0.55 * k))
            draw_part(scene, world @ parts['leg_l' if left else 'leg_r'] @ root, bones, skin, tint, salt=17 if left else 19,
                      grow=grow, extra=extra)
    return arm_shape is not None and k > 0.45, legs is not None and k > 0.45


def part_length(bones):
    """core.shape.Graft.length: root to the far end of the lowest cube at rest."""
    f = frames(bones, np.eye(4))
    low = 0
    for i, b in enumerate(bones):
        for c in b['cubes']:
            for n in range(8):
                x = c['from'][0] if n & 1 == 0 else c['to'][0]
                y = (c['from'][1] if n & 2 == 0 else c['to'][1]) * b['stretch']
                z = c['from'][2] if n & 4 == 0 else c['to'][2]
                low = min(low, (f[i] @ np.array([x, y, z, 1.0]))[1])
    return -low


def render(scene, size, view, scale, center, ss=2):
    """Z-buffered (painter's sorting put flush plates behind the shirt), supersampled ss times."""
    W, H = size[0] * ss, size[1] * ss
    color = np.zeros((H, W, 4), np.uint8)
    zbuf = np.full((H, W), np.inf)
    light = np.array([0.35, -0.75, -0.55]); light /= np.linalg.norm(light)
    for pts, rgb, normal in scene.quads:
        n = view[:3, :3] @ normal
        if n[2] > 1e-9:
            continue  # facing away (the camera looks along +Z)
        nl = np.linalg.norm(n)
        shade = 0.55 + 0.45 * max(0.0, -float(np.dot(n / nl, light))) if nl > 0 else 1
        c = np.array([min(255, int(v * shade)) for v in rgb] + [255], np.uint8)
        vp = np.array([(view @ np.array([*p, 1.0]))[:3] for p in pts])
        sx = (center[0] + vp[:, 0] * scale) * ss
        sy = (center[1] + vp[:, 1] * scale) * ss
        sz = vp[:, 2]
        for a, b, d in ((0, 1, 2), (0, 2, 3)):
            x0, x1 = int(max(0, np.floor(min(sx[a], sx[b], sx[d])))), int(min(W - 1, np.ceil(max(sx[a], sx[b], sx[d]))))
            y0, y1 = int(max(0, np.floor(min(sy[a], sy[b], sy[d])))), int(min(H - 1, np.ceil(max(sy[a], sy[b], sy[d]))))
            if x1 < x0 or y1 < y0:
                continue
            den = (sy[b] - sy[d]) * (sx[a] - sx[d]) + (sx[d] - sx[b]) * (sy[a] - sy[d])
            if abs(den) < 1e-9:
                continue
            gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
            l0 = ((sy[b] - sy[d]) * (gx - sx[d]) + (sx[d] - sx[b]) * (gy - sy[d])) / den
            l1 = ((sy[d] - sy[a]) * (gx - sx[d]) + (sx[a] - sx[d]) * (gy - sy[d])) / den
            l2 = 1 - l0 - l1
            eps = -1e-4
            inside = (l0 >= eps) & (l1 >= eps) & (l2 >= eps)
            if not inside.any():
                continue
            z = l0 * sz[a] + l1 * sz[b] + l2 * sz[d] - 1e-3 * (1 if nl > 0 else 0)
            region = zbuf[y0:y1 + 1, x0:x1 + 1]
            win = inside & (z < region)
            region[win] = z[win]
            color[y0:y1 + 1, x0:x1 + 1][win] = c
    img = Image.fromarray(color, 'RGBA')
    return img.resize(size, Image.LANCZOS) if ss > 1 else img


def view_matrix(yaw, pitch):
    return R(pitch, 0, 0) @ R(0, yaw, 0)


ELEMENT_TINT = (255, 214, 214)


def label(img, text):
    d = ImageDraw.Draw(img)
    try:
        font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 18)
    except OSError:
        font = ImageFont.load_default()
    d.text((10, 8), text, fill=(235, 230, 220, 255), font=font)


def panel(shapes, title, pose=None, yaw=-32, size=(300, 420), scale=11, tint=ELEMENT_TINT, k=1.0, age=0.0, high=0.3):
    sc = Scene()
    pose = pose or {}
    parts = player_parts(pose)
    world = np.eye(4)
    tmp = Scene()
    if 'lean' in pose:
        # ClientShapes.onRenderPlayerLean: tipped forward and squashed about the feet; lifted by the jump.
        q = 0.16 * pose['squash']
        world = T(0, 24 - pose['y'], 0) @ R(pose['lean'], 0, 0) @ S(1 + q * 0.5, 1 - q, 1 + q * 0.5) @ T(0, -24, 0)
    hide_arms, hide_legs = wear(tmp, world, parts, shapes, tint, k=k, age=age, pose=pose)
    draw_player(sc, world, parts, hide_arms=hide_arms, hide_legs=hide_legs)
    sc.quads += tmp.quads
    img = render(sc, size, view_matrix(yaw, -12), scale, (size[0] / 2, size[1] * high))
    bg = Image.new('RGBA', size, (38, 36, 44, 255))
    bg.alpha_composite(img)
    label(bg, title)
    return bg


def part_panel(slot, pid, title, yaw=-35, size=(260, 300), scale=9, extra_rot=(0, 0, 0)):
    sc = Scene()
    bones = graft(load(slot, pid), False)
    root = TO_MODEL @ R(*extra_rot)
    draw_part(sc, root, bones, 'skin_biomass' if slot != 'skin' else pid, (255, 255, 255))
    pts = np.array([p for q in sc.quads for p in q[0]])
    view = view_matrix(yaw, -15)
    vp = np.array([(view @ np.array([*p, 1.0]))[:2] for p in pts])
    mid = (vp.min(0) + vp.max(0)) / 2
    span = (vp.max(0) - vp.min(0)).max()
    s = min(scale, (min(size) - 60) / max(1e-6, span))
    img = render(sc, size, view, s, (size[0] / 2 - mid[0] * s, size[1] / 2 + 12 - mid[1] * s))
    bg = Image.new('RGBA', size, (38, 36, 44, 255))
    bg.alpha_composite(img)
    label(bg, title)
    return bg


def sheet(panels, cols, path):
    w, h = panels[0].size
    rows = (len(panels) + cols - 1) // cols
    out = Image.new('RGBA', (w * cols, h * rows), (20, 20, 24, 255))
    for i, p in enumerate(panels):
        out.paste(p, ((i % cols) * w, (i // cols) * h))
    out.save(path)
    print('wrote', path)


def main():
    os.makedirs(OUT, exist_ok=True)
    swing = {'arm_r_x': -70, 'arm_l_x': 20}
    shapes = [(['claws'], 'Claws', swing), (['blade'], 'Blade', swing), (['hammerfist'], 'Hammerfist', swing),
              (['whipfist'], 'Whipfist', None), (['tendrils'], 'Tendrils', None), (['carapace'], 'Carapace', None),
              (['bone_shield'], 'Bone shield', {'arm_l_x': -35}), (['musclemass'], 'Musclemass', None),
              (['many_eyes'], 'Many eyes', None), (['claws', 'carapace', 'many_eyes'], 'Claws + carapace + eyes', swing),
              (['hammerfist', 'musclemass'], 'Hammerfist + musclemass', None),
              (['blade', 'bone_shield', 'many_eyes'], 'Blade + shield + eyes', {'arm_l_x': -35})]
    sheet([panel(s, t, p) for s, t, p in shapes], 4, f'{OUT}/shapes_on_player.png')
    back = [panel(['tendrils'], 'Tendrils (back)', yaw=150), panel(['carapace'], 'Carapace (back)', yaw=150),
            panel(['musclemass'], 'Musclemass (back)', yaw=150), panel(['many_eyes'], 'Many eyes (back)', yaw=150),
            panel(['many_eyes'], 'Many eyes (side)', yaw=-95), panel(['carapace', 'claws'], 'Carapace + claws (side)', yaw=-80),
            panel(['hammerfist'], 'Hammerfist (front)', yaw=-10, pose={'arm_r_x': -80}),
            panel(['carapace', 'many_eyes', 'hammerfist'], 'Carapace + eyes + hammer', yaw=150)]
    sheet(back, 4, f'{OUT}/shapes_on_player_back.png')
    parts = [('arm', 'claws', 'claws (arm)'), ('arm', 'hammerfist', 'hammerfist (arm)'), ('arm', 'whipfist', 'whipfist (arm)'),
             ('arm', 'bone_shield', 'bone_shield (arm)'), ('growth', 'tendrils', 'tendrils (growth)'),
             ('growth', 'carapace', 'carapace (growth)'), ('growth', 'hump', 'hump (growth)'),
             ('growth', 'eye_spread', 'eye_spread (growth)'), ('growth', 'pauldron', 'pauldron (growth)')]
    sheet([part_panel(*p) for p in parts], 4, f'{OUT}/shape_parts.png')
    if '--motion' in sys.argv:
        legs = [(['hindlegs'], 'Hindlegs'), (['pillars'], 'Pillar legs'), (['clingers'], 'Clingers'),
                (['hindlegs', 'claws'], 'Hindlegs + claws'), (['pillars', 'hammerfist'], 'Pillars + hammerfist'),
                (['clingers', 'whipfist'], 'Clingers + whipfist')]
        sheet([panel(s, t) for s, t in legs] + [panel(s, t + ' (side)', yaw=-90) for s, t in legs[:3]]
              + [panel(['hindlegs', 'blade'], 'Hindlegs + blade (back)', yaw=150)], 5, f'{OUT}/shape_legs.png')
        motion_gif(['hammerfist', 'pillars'], 'Hammerfist + pillars', f'{OUT}/shape_motion_hammer.gif')
        motion_gif(['claws', 'hindlegs'], 'Claws + hindlegs (sprint)', f'{OUT}/shape_motion_claws.gif', sprint=True)
        motion_gif(['blade', 'clingers'], 'Blade + clingers', f'{OUT}/shape_motion_blade.gif')
        motion_gif(['whipfist'], 'Whipfist', f'{OUT}/shape_motion_whip.gif')
    if '--knit' in sys.argv:
        knit_gif(['claws', 'carapace', 'many_eyes'], 'Knitting: claws + carapace + eyes', f'{OUT}/shape_knit.gif')
        knit_gif(['hammerfist', 'musclemass'], 'Knitting: hammerfist + musclemass', f'{OUT}/shape_knit_hammer.gif')


def motion_gif(shapes, title, path, sprint=False, yaw=-60):
    """The rig in motion: GraftMotion run by a small Java dump (idle, walk, a strike, a jump, a landing), two frames
    a tick. Needs the compiled classes: tools/preview_shapes.py --motion <classes dir> <dump dir>."""
    import subprocess
    arms = next((s for s in shapes if SHAPES[s][0] == 'arms'), '-')
    legs = next((s for s in shapes if SHAPES[s][0] == 'legs'), '-')
    cp = sys.argv[sys.argv.index('--motion') + 1] + ':' + sys.argv[sys.argv.index('--motion') + 2]
    out = subprocess.run(['java', '-cp', cp, 'MotionDump', arms, legs] + (['sprint'] if sprint else []), capture_output=True, text=True).stdout
    poses = json.loads(out)
    frames_ = []
    for n, p in enumerate(poses):
        frames_.append(panel(shapes, title, pose=p, yaw=yaw, age=n * 0.5, size=(300, 560), scale=10, high=0.42).convert('P', palette=Image.ADAPTIVE))
    frames_[0].save(path, save_all=True, append_images=frames_[1:], duration=50, loop=0)
    print('wrote', path)
    return poses


def knit_gif(shapes, title, path, ticks=12, hold=10):
    """ShapeRules.KNIT_TICKS frames growing (two per tick), held, then unknitting; and a strip of stills beside it."""
    frames_ = []
    steps = ticks * 2
    seq = [i / steps for i in range(steps + 1)] + [1.0] * hold + [1 - i / steps for i in range(1, steps + 1)] + [0.0] * 4
    for n, k in enumerate(seq):
        e = k * k * (3 - 2 * k)  # ClientShapes.Entry.grown eases
        frames_.append(panel(shapes, title, yaw=-32, k=e, age=n * 0.5).convert('P', palette=Image.ADAPTIVE))
    frames_[0].save(path, save_all=True, append_images=frames_[1:], duration=50, loop=0)
    print('wrote', path)
    strip = [panel(shapes, f'knit {int(k * 100)}%', yaw=-32, k=k * k * (3 - 2 * k), age=k * 12, size=(240, 400), scale=10)
             for k in (0.15, 0.3, 0.45, 0.6, 0.8, 1.0)]
    sheet(strip, 6, path.replace('.gif', '_strip.png'))


if __name__ == '__main__':
    main()
