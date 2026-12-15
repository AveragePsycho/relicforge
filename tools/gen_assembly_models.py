#!/usr/bin/env python3
"""Assemblies (2026-12-10): blocky models for every component and frame, and the anchors that put them together.
Run from the repo root:  python3 tools/gen_assembly_models.py

The same box layout as the in-game look mockups (assemblies/mockups/tools/lockwork.py), split into parts. Each part's
model is drawn about its own attach point, which sits at model (8, 8, 8), so a part's item icon and the part on an
assembled piece are one model. LayoutData.java (core.assembly, generated) holds where each attach point sits on the
frame for every frame size (and, for muzzles, under-mounts and tube feeds, for every barrel), so the composed renderer
and the Assembly Bench place parts exactly as here.

Units: "gun units", half a model pixel each (a standard rifle is about 52 units, 26 pixels long). x points out of the
muzzle, y up, z to the gun's left. Textures are the artifact model set (textures/item/artifact/model): metal and dark
take the part's material colour (tints 0 and 2), trim and gem tint 1 (gem is full-bright: lenses, coils).

Writes:
  models/item/assembly/<kind>_<variant>_<mount>.json   one per part a mold or station can make
  models/item/assembly/frame_<family>_<size>.json      the forged frames
  models/item/component.json                           the component item, overrides by relicforge:part
  core/assembly/LayoutData.java                        anchors + the override index
"""
import json, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from zfight import resolve

ROOT = 'src/main/resources/assets/relicforge'
MOD = f'{ROOT}/models/item'
OUT = f'{MOD}/assembly'
JAVA = 'src/main/java/com/jams/relicforge/core/assembly/LayoutData.java'
os.makedirs(OUT, exist_ok=True)

K = 0.5  # model pixels per gun unit
TINT = {'metal': 0, 'dark': 2, 'trim': 1, 'gem': 1}
GLOWING = {'gem'}

RECV = {'light': (9, 4.5, 1.4), 'standard': (13, 5.0, 1.6), 'heavy': (17, 7.5, 2.6)}
SIZE_OF = {'light': 'compact', 'standard': 'standard', 'heavy': 'heavy'}
BARREL_LEN = {'snub': 4, 'short': 8, 'standard': 15, 'long': 23, 'bull': 23, 'wide': 16, 'cluster': 20}
BARREL_R = {'bull': 1.25, 'wide': 1.4, 'cluster': 2.6}
UNDER_AT = {'foregrip': (0.4, 7), 'handguard': (0.04, 1), 'bipod': (0.6, 14), 'bayonet': (1.0, 99)}

def dims(mount):
    L, H, W = RECV[mount]
    return L, H, W, H * 0.55, -H * 0.45, H * 0.55 * 0.45  # L H W top bot cy

def B(a, b, mat):
    return (tuple(a), tuple(b), mat)

def _rot(rx, ry, rz):
    """Minecraft's item transform turn (JOML rotationXYZ: X outermost), degrees."""
    import math
    rx, ry, rz = map(math.radians, (rx, ry, rz))
    cx, sx, cy_, sy, cz, sz = math.cos(rx), math.sin(rx), math.cos(ry), math.sin(ry), math.cos(rz), math.sin(rz)
    X = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    Y = [[cy_, 0, sy], [0, 1, 0], [-sy, 0, cy_]]
    Z = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]
    mul = lambda A, B: [[sum(A[i][k] * B[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
    return mul(mul(X, Y), Z)

def gui_fit(els, rot=None):
    """The inventory view (Jams 2026-12-12: kept 3D at the gui angle): each part scaled to fill its slot, a long part
    (barrel, tube, rail) turned side on and laid corner to corner, muzzle up and right, as vanilla's swords lie."""
    lo = [min(e['from'][i] for e in els) for i in range(3)]
    hi = [max(e['to'][i] for e in els) for i in range(3)]
    lx, ly = hi[0] - lo[0], hi[1] - lo[1]
    if rot is None: rot = [20, 200, -35] if lx > 2.2 * max(ly, 0.5) else [25, 140, 0]
    R = _rot(*rot)
    pts = []
    for e in els:
        a = [e['from'][i] / 16 - 0.5 for i in range(3)]
        b = [e['to'][i] / 16 - 0.5 for i in range(3)]
        for k in range(8):
            v = [a[0] if k & 1 else b[0], a[1] if k & 2 else b[1], a[2] if k & 4 else b[2]]
            pts.append([sum(R[i][j] * v[j] for j in range(3)) for i in range(3)])
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    ext = max(max(xs) - min(xs), max(ys) - min(ys), 1e-3)
    s = min(4.0, 0.94 / ext)
    cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
    t = [max(-80, min(80, -cx * s * 16)), max(-80, min(80, -cy * s * 16)), 0]
    return {'rotation': rot, 'translation': [round(t[0], 3), round(t[1], 3), 0], 'scale': [round(s, 4)] * 3}

class Part:
    def __init__(self, boxes, ref, grooves=()):
        self.boxes, self.ref, self.grooves = boxes, ref, list(grooves)

    def model(self, gui_rot=None):
        els, used = [], set()
        rx, ry, rz = self.ref
        for (a, b, mat) in self.boxes:
            frm = [round(8 + (a[0] - rx) * K, 3), round(8 + (a[1] - ry) * K, 3), round(8 + (a[2] - rz) * K, 3)]
            to = [round(8 + (b[0] - rx) * K, 3), round(8 + (b[1] - ry) * K, 3), round(8 + (b[2] - rz) * K, 3)]
            for i in range(3):
                if to[i] < frm[i]: frm[i], to[i] = to[i], frm[i]
                if to[i] - frm[i] < 0.05: to[i] = frm[i] + 0.05
                assert -16 <= frm[i] and to[i] <= 32, (frm, to)
            used.add(mat)
            el = {'from': frm, 'to': to, 'faces': {}}
            dx, dy, dz = (to[i] - frm[i] for i in range(3))
            sizes = {'north': (dx, dy), 'south': (dx, dy), 'east': (dz, dy), 'west': (dz, dy), 'up': (dx, dz), 'down': (dx, dz)}
            for face, (w, h) in sizes.items():
                w, h = max(0.5, min(16, w)), max(0.5, min(16, h))
                u0 = (frm[0] * 3 + frm[2] * 5) % max(0.01, 16 - w)
                v0 = (frm[1] * 7) % max(0.01, 16 - h)
                f = {'uv': [round(u0, 2), round(v0, 2), round(u0 + w, 2), round(v0 + h, 2)], 'texture': '#' + mat}
                if mat in TINT: f['tintindex'] = TINT[mat]
                el['faces'][face] = f
            if mat in GLOWING:
                el['shade'] = False
                el['forge_data'] = {'block_light': 15, 'sky_light': 15}
            els.append(el)
        resolve(els)
        lo = [min(e['from'][i] for e in els) for i in range(3)]
        hi = [max(e['to'][i] for e in els) for i in range(3)]
        c = [(lo[i] + hi[i]) / 2 for i in range(3)]
        ext = max(hi[i] - lo[i] for i in range(3))
        s = min(1.6, 12.0 / max(1, ext))
        gui = gui_fit(els, gui_rot)
        return {
            'credit': 'Relic Forge, generated by tools/gen_assembly_models.py',
            'textures': {m: f'relicforge:item/artifact/model/{m}' for m in sorted(used)} | {'particle': 'relicforge:item/artifact/model/metal'},
            'elements': els,
            'display': {
                'gui': gui,
                'ground': {'translation': [0, 2, 0], 'scale': [round(s * 0.5, 3)] * 3},
                'fixed': {'rotation': [0, 90, 0], 'scale': [round(s * 0.8, 3)] * 3},
                'thirdperson_righthand': {'rotation': [0, 90, 0], 'translation': [0, 2, 1], 'scale': [round(s * 0.45, 3)] * 3},
                'firstperson_righthand': {'rotation': [0, 90, 0], 'translation': [1, 3, 0], 'scale': [round(s * 0.5, 3)] * 3},
            },
        }

# ---- frames (the forged part; trim on its back face) -------------------------------------------------------------

def frame_lockwork(m):
    L, H, W, top, bot, cy = dims(m)
    x0 = -L
    return Part([B((x0, bot, -W), (0, top, W), 'dark'),
                 B((x0 + 0.5, -H * 0.3, -W - 0.15), (-0.5, H * 0.4, W + 0.15), 'brass'),
                 B((x0 - 0.3, bot - 0.2, -W - 0.2), (x0 + 0.8, top + 0.2, W + 0.2), 'trim'),
                 B((x0 + L * 0.35, bot - 1.6, -0.4), (x0 + L * 0.35 + 3, bot - 1.1, 0.4), 'dark'),
                 B((x0 + L * 0.35 + 2.5, bot - 1.6, -0.4), (x0 + L * 0.35 + 3, bot, 0.4), 'dark'),
                 B((x0 + L * 0.35 + 1.2, bot - 1.2, -0.2), (x0 + L * 0.35 + 1.7, bot, 0.2), 'brass')], (0, 0, 0))

def frame_bellows():
    return Part([B((-10, -2, -2), (2, 2, 2), 'dark'), B((-9.5, -1.6, -2.2), (1.5, 1.6, 2.2), 'brass'),
                 B((-10.4, -2.3, -2.3), (-9.2, 2.3, 2.3), 'trim'), B((-6, -2, -0.4), (-3, -3.4, 0.4), 'dark')], (0, 0, 0))

def frame_drive():
    return Part([B((-12, -2.2, -1.8), (0, 2.2, 1.8), 'dark'), B((-11.5, -1.8, -2.0), (-0.5, 1.8, 2.0), 'brass'),
                 B((-12.4, -2.5, -2.1), (-11.2, 2.5, 2.1), 'trim'), B((-2, -3, -1.2), (0, 3, 1.2), 'metal')], (0, 0, 0))

def frame_tool():
    return Part([B((-16, -0.9, -0.9), (0, 0.9, 0.9), 'wood'), B((-1.5, -1.3, -1.3), (0, 1.3, 1.3), 'dark'),
                 B((-16.4, -1.2, -1.2), (-15, 1.2, 1.2), 'trim'), B((-9, -1.05, -1.05), (-8, 1.05, 1.05), 'brass')], (0, 0, 0))

# ---- detail pass (Jams 2026-12-12, mockups/detail/ via mockups/tools/parts_v2.py): box lists for the detailed parts;
# None keeps the older shape. The part functions below call these and keep their rune groove spots.

def rnd(x, y, z, ln=2.0, r=0.3, axis='x'):
    """A round lying along `axis` from (x, y, z): a brass case and a metal tip."""
    if axis == 'x':
        return [B((x, y - r, z - r), (x + ln, y + r, z + r), 'brass'), B((x + ln, y - r * 0.75, z - r * 0.75), (x + ln + 0.55, y + r * 0.75, z + r * 0.75), 'metal')]
    return [B((x - r, y - r, z), (x + r, y + r, z + ln), 'brass'), B((x - r * 0.75, y - r * 0.75, z + ln), (x + r * 0.75, y + r * 0.75, z + ln + 0.5), 'metal')]


# --- magazines and feeds (attach point: the top of the feed well; the body hangs down -y) ---------------------------


def feed2(m, v):
    L, H, W, top, bot, cy = dims(m)
    t = W * 0.72  # half thickness
    b = []
    if v == 'box':
        # a curved rifle box: three stepped sections running forward as they drop, side ribs, witness holes, lips + a round
        # smooth sides (Jams 2026-12-12: no ribs); six short sections so the forward curve reads as one sweep
        seg = 6.8 / 6
        for k in range(6):
            x0 = k * 0.2
            b.append(B((x0, -(k + 1) * seg, -t), (x0 + 2.7, -k * seg + (0.3 if k else 0), t), 'dark'))
        for k in range(3):
            b.append(B((0.45 + k * 0.62, -1.15, t), (0.8 + k * 0.62, -0.75, t + 0.02), 'port'))  # witness holes
        x2 = 0.9
        b.append(B((x2 + 0.1, -6 * seg - 0.55, -t - 0.15), (x2 + 3.0, -6 * seg, t + 0.15), 'brass'))  # floorplate
        b.append(B((x2 + 2.6, -6 * seg - 0.75, -t - 0.15), (x2 + 3.0, -6 * seg - 0.4, t + 0.15), 'brass'))
        b += [B((0.1, 0, -t), (2.6, 0.3, -t + 0.3), 'metal'), B((0.1, 0, t - 0.3), (2.6, 0.3, t), 'metal')]  # feed lips
        b += rnd(0.2, 0.35, 0, 1.8, 0.32)
        return b
    if v == 'stick':
        # a straight stick: a long ribbed body, a witness slot showing the rounds, a base pad with a pull loop
        n, d = 8.6, 1.9
        b.append(B((0, -n, -t * 0.85), (d, 0, t * 0.85), 'dark'))
        b.append(B((d - 0.35, -n + 0.6, -t * 0.85 - 0.06), (d - 0.05, -0.4, t * 0.85 + 0.06), 'metal'))  # front spine
        b.append(B((0.45, -n + 1.4, t * 0.85), (0.95, -0.8, t * 0.85 + 0.02), 'port'))  # witness slot
        for k in range(6):
            y = -1.3 - k * 1.05
            b.append(B((0.52, y - 0.3, t * 0.85 + 0.01), (0.88, y + 0.3, t * 0.85 + 0.04), 'brass'))
        b.append(B((-0.2, -n - 0.6, -t), (d + 0.2, -n, t), 'brass'))  # base pad
        b.append(B((d * 0.2, -n - 1.3, -0.12), (d * 0.8, -n - 0.6, 0.12), 'leather'))  # pull loop
        b += [B((0.1, 0, -t * 0.85), (1.8, 0.3, -t * 0.85 + 0.25), 'metal'), B((0.1, 0, t * 0.85 - 0.25), (1.8, 0.3, t * 0.85), 'metal')]
        b += rnd(0.15, 0.35, 0, 1.3, 0.28)
        return b
    if v == 'drum':
        # a drum: an octagonal body on a feed neck, raised faces, a hub and winding key on the outer face
        cx, cyy, r, th = 2.5, -3.9, 3.1, 2.3
        rr = r * 0.42
        for (ax, ay) in ((r, rr), (rr, r), (r * 0.72, r * 0.72)):
            b.append(B((cx - ax, cyy - ay, -th), (cx + ax, cyy + ay, th), 'dark'))
        for s in (-1, 1):
            z0, z1 = (th, th + 0.18) if s > 0 else (-th - 0.18, -th)
            for (ax, ay) in ((r * 0.8, rr * 0.8), (rr * 0.8, r * 0.8), (r * 0.58, r * 0.58)):
                b.append(B((cx - ax, cyy - ay, z0), (cx + ax, cyy + ay, z1), 'metal'))
        b.append(B((cx - 0.7, cyy - 0.7, -th - 0.35), (cx + 0.7, cyy + 0.7, th + 0.35), 'brass'))  # hub
        b.append(B((cx - 0.2, cyy - 0.2, th + 0.35), (cx + 0.2, cyy + 0.2, th + 0.95), 'metal'))  # key stem
        b.append(B((cx - 1.1, cyy - 0.25, th + 0.95), (cx + 1.1, cyy + 0.25, th + 1.25), 'metal'))  # key bar
        b.append(B((1.5, cyy + r - 0.2, -t), (3.5, 0, t), 'dark'))  # neck
        b.append(B((1.4, -0.9, -t - 0.1), (3.6, -0.5, t + 0.1), 'brass'))  # neck collar
        return b
    if v == 'clip':
        # a stripper clip of five rounds stood in the action's top: a spring-steel spine, rounds stacked nose forward
        for k in range(5):
            b += rnd(0.1, 0.3 + k * 0.62, 0, 1.9, 0.29)
        b.append(B((-0.2, 0, -0.42), (0.12, 3.2, 0.42), 'dark'))
        b.append(B((-0.2, 3.15, -0.42), (0.6, 3.35, 0.42), 'dark'))
        return b
    if v == 'tube':
        # under-barrel tube: the tube, a knurled cap, a band clamping it to the barrel
        b.append(B((1.2, -2.2, -0.8), (12.6, -0.6, 0.8), 'metal'))
        b.append(B((12.6, -2.35, -0.95), (13.6, -0.45, 0.95), 'dark'))
        for k in range(3):
            b.append(B((12.75 + k * 0.3, -2.42, -1.0), (12.9 + k * 0.3, -0.38, 1.0), 'brass'))
        b.append(B((13.6, -1.7, -0.4), (13.8, -1.1, 0.4), 'brass'))  # cap screw
        b.append(B((9.0, -2.35, -0.95), (9.8, 0.6, 0.95), 'dark'))  # barrel band
        return b
    if v == 'belt':
        # an ammunition can with a lid, latch and handle, the linked belt rising from it into the action
        b.append(B((0, -7.6, 0.4), (8, -1.4, 4.6), 'dark'))
        b.append(B((-0.2, -1.6, 0.2), (8.2, -0.9, 4.8), 'metal'))  # lid
        b.append(B((7.9, -3.2, 2.0), (8.35, -1.3, 3.0), 'brass'))  # latch
        b.append(B((2.5, -0.9, 2.3), (5.5, -0.5, 2.7), 'leather'))  # handle
        b.append(B((0.8, -6.6, 4.6), (7.2, -2.6, 4.65), 'metal'))  # stencil panel
        for i in range(7):
            x = L * 0.4 - 0.2 - i * 0.28
            y = -0.9 + i * 0.13
            z = 0.3 + max(0, 3.0 - i * 0.55)
            b += [B((x, y - 0.25 + i * 0.0, z - 0.9), (x + 0.5, y + 0.25, z + 0.9), 'brass'),
                  B((x + 0.05, y - 0.18, z + 0.9), (x + 0.45, y + 0.18, z + 1.3), 'metal'),
                  B((x - 0.05, y - 0.3, z - 0.3), (x + 0.55, y + 0.3, z + 0.3), 'dark')]
        return b
    if v == 'coil':
        # a Mana cell: dark casing, three glowing window bands, ribbed metal end caps and brass contacts
        b.append(B((0, -4.6, -1.4), (3, -0.3, 1.4), 'dark'))
        for k in range(3):
            y = -1.2 - k * 1.15
            b.append(B((0.35, y - 0.3, -1.5), (2.65, y + 0.3, 1.5), 'gem'))
        b.append(B((-0.15, -5.1, -1.55), (3.15, -4.5, 1.55), 'metal'))
        b.append(B((-0.15, -0.45, -1.55), (3.15, 0, 1.55), 'metal'))
        b.append(B((0.6, 0, -0.4), (1.1, 0.35, 0.4), 'brass'))
        b.append(B((1.9, 0, -0.4), (2.4, 0.35, 0.4), 'brass'))
        return b
    # 'grip': a pistol magazine in the grip; only its base shows: an extended baseplate with a finger hook
    b.append(B((0, -6.0, -W * 0.8), (2.6, -5.5, W * 0.8), 'dark'))
    b.append(B((-0.15, -6.5, -W * 0.85), (2.75, -6.0, W * 0.85), 'brass'))
    b.append(B((2.2, -6.8, -W * 0.5), (2.75, -6.4, W * 0.5), 'brass'))
    return b


# --- other parts --------------------------------------------------------------------------------------------------


def barrel2(m, v, bare=False):
    bl = BARREL_LEN[v]
    r = BARREL_R.get(v, 0.8)
    b = []
    if v == 'cluster':
        return None
    if v == 'snub':
        b += [B((0, -r, -r), (bl, r, r), 'metal'), B((0.2, -r - 0.35, -r - 0.35), (bl - 0.3, r + 0.35, r + 0.35), 'dark')]
        for k in range(3):
            b.append(B((0.7 + k * 0.9, -0.3, r + 0.35), (1.1 + k * 0.9, 0.3, r + 0.37), 'port'))  # shroud vents
        b.append(B((bl - 0.3, -r - 0.1, -r - 0.1), (bl, r + 0.1, r + 0.1), 'brass'))
        return b
    if v == 'bull':
        b += [B((0, -r, -r), (bl - 3, r, r), 'metal'), B((bl - 3, -r * 0.75, -r * 0.75), (bl, r * 0.75, r * 0.75), 'metal')]
        b.append(B((bl - 0.35, -r * 0.8, -r * 0.8), (bl, r * 0.8, r * 0.8), 'dark'))  # crown
        for k in range(4):
            b.append(B((3 + k * 4, r - 0.02, -0.18), (5.5 + k * 4, r + 0.02, 0.18), 'dark'))  # top flutes
            b.append(B((3 + k * 4, -0.18, r - 0.02), (5.5 + k * 4, 0.18, r + 0.02), 'dark'))
        b.append(B((0, -r - 0.3, -r - 0.3), (1.2, r + 0.3, r + 0.3), 'brass'))
        return b
    if v == 'wide':
        # a shotgun bore: wide, a vented rib on posts along its top, a brass bead
        b += [B((0, -r, -r), (bl, r, r), 'metal'), B((0, -r - 0.3, -r - 0.3), (1.2, r + 0.3, r + 0.3), 'brass')]
        for k in range(7):
            x = 1.6 + k * (bl - 2.6) / 6
            b.append(B((x, r, -0.3), (x + 0.4, r + 0.5, 0.3), 'dark'))
        b.append(B((1.4, r + 0.5, -0.4), (bl - 0.4, r + 0.7, 0.4), 'dark'))
        if not bare: b.append(B((bl - 0.8, r + 0.7, -0.22), (bl - 0.35, r + 1.1, 0.22), 'brass'))  # bead
        b.append(B((bl - 0.3, -r - 0.05, -r - 0.05), (bl, r + 0.05, r + 0.05), 'dark'))
        return b
    # standard, short, long: crown, gas block on a gas tube, a long barrel fluted
    b += [B((0, -r, -r), (bl, r, r), 'metal'), B((0, -r - 0.3, -r - 0.3), (1.2, r + 0.3, r + 0.3), 'brass')]
    b.append(B((bl - 0.35, -r - 0.08, -r - 0.08), (bl, r + 0.08, r + 0.08), 'dark'))
    if bl > 6:
        gx = bl * 0.55
        b.append(B((gx, -r - 0.25, -r - 0.25), (gx + 1.2, r + 0.55, r + 0.25), 'dark'))  # gas block
        b.append(B((2, -r - 0.4, -0.4), (bl - 2, -r, 0.4), 'dark'))
    if v == 'long':
        for k in range(3):
            b.append(B((gx + 2 + k * 2.5, -0.15, r - 0.02), (gx + 4 + k * 2.5, 0.15, r + 0.02), 'dark'))
    if not bare: b.append(B((bl - 1.4, r, -0.25), (bl - 0.8, r + 0.9, 0.25), 'dark'))  # front post
    return b


def muzzle2(m, v):
    if v == 'brake':
        # a ported brake: three side ports each side, a top port pair, a crown
        b = [B((0, -1.25, -1.25), (3.0, 1.25, 1.25), 'dark'), B((0, -1.4, -1.4), (0.5, 1.4, 1.4), 'brass'),
             B((0.6, 1.25, -0.3), (1.6, 1.35, 0.3), 'gem')]  # its rune groove, as now
        for k in range(3):
            x = 0.8 + k * 0.7
            b += [B((x, -0.8, 1.25), (x + 0.4, 0.8, 1.27), 'port'), B((x, -0.8, -1.27), (x + 0.4, 0.8, -1.25), 'port')]
        b += [B((2.0, 1.25, -0.6), (2.4, 1.27, -0.2), 'port'), B((2.0, 1.25, 0.2), (2.4, 1.27, 0.6), 'port')]
        b.append(B((2.95, -0.3, -0.3), (3.0, 0.3, 0.3), 'port'))
        return b
    if v == 'hush':
        # a can: octagonal, ring grooves, end caps, a bore in its face
        b = []
        for (ay, az) in ((1.55, 0.65), (0.65, 1.55), (1.15, 1.15)):
            b.append(B((0.6, -ay, -az), (6.6, ay, az), 'dark'))
        for x in (0.6, 6.0):
            for (ay, az) in ((1.7, 0.7), (0.7, 1.7), (1.25, 1.25)):
                b.append(B((x, -ay, -az), (x + 0.6, ay, az), 'metal'))
        for k in range(4):
            x = 1.8 + k * 1.0
            b.append(B((x, -1.57, -0.67), (x + 0.12, 1.57, 0.67), 'port'))
            b.append(B((x, -0.67, -1.57), (x + 0.12, 0.67, 1.57), 'port'))
        b.append(B((0, -0.9, -0.9), (0.6, 0.9, 0.9), 'brass'))
        b.append(B((6.6, -0.25, -0.25), (6.62, 0.25, 0.25), 'port'))
        return b
    if v == 'choke':
        # a stepped choke with a knurled brass ring
        return [B((0, -1.0, -1.0), (1.6, 1.0, 1.0), 'metal'), B((0.4, -1.15, -1.15), (1.2, 1.15, 1.15), 'brass'),
                B((1.6, -1.2, -1.2), (2.4, 1.2, 1.2), 'dark'), B((2.4, -1.45, -1.45), (3.0, 1.45, 1.45), 'dark'),
                B((2.98, -0.55, -0.55), (3.0, 0.55, 0.55), 'port')]
    return None  # hider stays


def stock2(m, v):
    L, H, W, top, bot, cy = dims(m)
    if v == 'full':
        # a wooden stock: a thin wrist widening to the butt, a raised comb, a rubber pad, a sling swivel
        b = [B((-4, bot + 0.6, -1.0), (0, top - 0.7, 1.0), 'wood'),
             B((-7.5, bot - 0.6, -1.15), (-4, top - 0.4, 1.15), 'wood'),
             B((-11, bot - 2.6, -1.3), (-7.5, top, 1.3), 'wood'),
             B((-9.6, top, -1.0), (-5, top + 0.55, 1.0), 'wood'),  # comb
             B((-11.6, bot - 2.9, -1.35), (-11, top + 0.2, 1.35), 'leather'),  # pad
             B((-11.05, bot - 2.75, -1.4), (-10.85, top + 0.05, 1.4), 'dark'),
             B((-8.6, bot - 3.0, -0.2), (-7.8, bot - 2.6, 0.2), 'metal')]  # swivel
        b.append(B((-10.6, -0.4, 1.3), (-10.2, 0.0, 1.32), 'brass'))  # screw
        return b
    if v == 'folding':
        # a skeleton: two rails off a hinge block, a hooked butt plate with a pad
        b = [B((-1.0, bot + 0.3, -0.7), (0, top - 0.3, 0.7), 'dark'),
             B((-7, top - 1.1, -0.28), (-1, top - 0.6, 0.28), 'metal'), B((-7, bot + 0.4, -0.28), (-1, bot + 0.9, 0.28), 'metal'),
             B((-4.6, bot + 0.5, -0.22), (-4.1, top - 0.7, 0.22), 'metal'),  # cross strut
             B((-7.6, bot - 0.3, -1.1), (-7, top - 0.3, 1.1), 'dark'), B((-7.9, bot - 0.2, -1.15), (-7.55, top - 0.4, 1.15), 'leather'),
             B((-0.8, -0.2, 0.7), (-0.2, 0.4, 0.95), 'brass')]  # hinge pin
        return b
    if v == 'brace':
        b = [B((-4.4, bot + 0.6, -0.4), (0, bot + 1.4, 0.4), 'metal'), B((-0.8, bot + 0.3, -0.6), (0, bot + 1.7, 0.6), 'dark'),
             B((-5.0, bot - 1.8, -1.2), (-4.4, bot + 2.2, 1.2), 'leather'),
             B((-5.1, bot - 0.2, -1.25), (-4.3, bot + 0.3, 1.25), 'brass'),  # strap buckle
             B((-4.9, bot - 2.6, -0.6), (-4.5, bot - 1.8, 0.6), 'leather')]
        return b
    return None  # spade stays


def under2(m, v):
    if v == 'foregrip':
        b = [B((-1.0, -0.6, -1.0), (1.0, 0, 1.0), 'dark'), B((-0.85, -4.6, -0.8), (0.85, -0.6, 0.8), 'wood')]
        for k in range(3):
            y = -1.6 - k * 1.0
            b.append(B((-0.9, y - 0.12, -0.85), (0.9, y + 0.12, 0.85), 'dark'))
        b.append(B((-1.0, -4.95, -0.95), (1.0, -4.5, 0.95), 'brass'))
        return b
    if v == 'handguard':
        b = [B((0, -0.6, -1.5), (10, 2.0, 1.5), 'wood'), B((0, -0.8, -1.6), (0.6, 2.1, 1.6), 'brass'),
             B((9.4, -0.8, -1.6), (10, 2.1, 1.6), 'brass')]
        for k in range(6):
            x = 1.4 + k * 1.3
            b.append(B((x, 0.4, 1.5), (x + 0.6, 1.1, 1.52), 'port'))
            b.append(B((x, 0.4, -1.52), (x + 0.6, 1.1, -1.5), 'port'))
        return b
    return None




# ---- Lockwork parts ----------------------------------------------------------------------------------------------

def chamber(m, v):
    L, H, W, top, bot, cy = dims(m)
    return Part([B((-2.4, cy - 1.7, -W - 0.3), (0, cy + 1.7, W + 0.3), 'metal'),
                 B((-2.6, cy - 1.9, -W - 0.4), (-2.0, cy + 1.9, W + 0.4), 'brass'),
                 B((-0.5, cy - 1.9, -W - 0.4), (0.1, cy + 1.9, W + 0.4), 'brass')], (0, 0, 0),
                [(-1.2, cy, W + 0.3), (-1.2, cy + 1.7, 0), (-1.2, cy, -W - 0.3)])

def lock(m, v, bare=False):
    L, H, W, top, bot, cy = dims(m)
    x0 = -L
    b = [B((-L * 0.45, top, -W * 0.8), (-2.6, top + 0.8, W * 0.8), 'metal'),
         B((x0 + 1.5, top - 0.2, -0.5), (x0 + 3, top + (0.5 if bare else 1.6), 0.5), 'dark')]  # hammer / rear (low under an optic)
    if v == 'bolt':
        # the slot the bolt runs in (the bolt and its handle are moving parts: act_bolt / act_handle)
        b += [B((-L * 0.66, top - 1.2, W + 0.1), (-2.8, top - 0.1, W + 0.24), 'port')]
    elif v == 'pump':
        pass  # the forend and its action bar are a moving part (act_forend)
    elif v in ('auto', 'burst'):
        b += [B((x0 + 1, 0, W), (x0 + 3.2, 0.7, W + 0.3), 'brass')]
        if v == 'auto': b += [B((x0 + 1.4, -0.9, W), (x0 + 2.8, -0.3, W + 0.3), 'brass')]
    elif v == 'rotary':
        b += [B((-4.6, -H * 0.3, -W - 0.3), (-2.4, H * 0.4, W + 0.3), 'metal'),
              B((-4.4, -H * 0.35, -W - 0.5), (-3.8, H * 0.45, W + 0.5), 'brass'),
              B((-3.2, -H * 0.35, -W - 0.5), (-2.6, H * 0.45, W + 0.5), 'brass')]
    elif v == 'valve':
        b = [B((-4, 1.2, -1), (-1, 2.4, 1), 'brass'), B((-3, 2.4, -0.3), (-2, 3.6, 0.3), 'dark'), B((-4, 3.6, -1.2), (-1, 4.0, 1.2), 'dark')]
    return Part(b, (0, 0, 0))

def barrel_old(m, v, bare=False):
    L, H, W, top, bot, cy = dims(m)
    bl = BARREL_LEN[v]
    r = BARREL_R.get(v, 0.8)
    b = []
    g = []
    if v == 'cluster':
        import math
        for k in range(6):
            a = k * math.pi / 3
            dy, dz = 1.7 * math.cos(a), 1.7 * math.sin(a)
            b.append(B((0, dy - 0.55, dz - 0.55), (bl, dy + 0.55, dz + 0.55), 'metal'))
        for xb in (1, bl * 0.5, bl - 1.5):
            b.append(B((xb, -2.6, -2.6), (xb + 1, 2.6, 2.6), 'brass'))
        b.append(B((0, -0.5, -0.5), (bl - 0.5, 0.5, 0.5), 'dark'))
        g = [(bl * 0.3, 2.6, 0), (bl * 0.7, 2.6, 0), (bl * 0.5, 0, 2.6)]
    else:
        b.append(B((0, -r, -r), (bl, r, r), 'metal'))
        b.append(B((0, -r - 0.3, -r - 0.3), (1.2, r + 0.3, r + 0.3), 'brass'))
        if bl > 10: b.append(B((bl * 0.55, -r - 0.2, -r - 0.2), (bl * 0.55 + 0.8, r + 0.2, r + 0.2), 'brass'))
        if not bare: b.append(B((bl - 1.4, r, -0.25), (bl - 0.8, r + 0.9, 0.25), 'dark'))  # front sight post
        if bl > 6: b.append(B((2, -r - 0.4, -0.4), (bl - 2, -r, 0.4), 'dark'))  # under rib
        g = [(bl * 0.3, r, 0), (bl * 0.5, 0, r), (bl * 0.7, r, 0)]
    return Part(b, (0, 0, 0), g)

def muzzle_old(m, v):
    if v == 'brake':
        return Part([B((0, -1.3, -1.3), (2.4, 1.3, 1.3), 'dark'), B((0.6, 1.3, -0.3), (1.6, 1.4, 0.3), 'gem'),
                     B((0.6, -1.4, -0.3), (1.6, -1.3, 0.3), 'dark')], (0, 0, 0), [(1.2, 1.3, 0)])
    if v == 'hush':
        return Part([B((0, -1.5, -1.5), (6, 1.5, 1.5), 'dark'), B((0, -1.7, -1.7), (0.8, 1.7, 1.7), 'brass'),
                     B((5.2, -1.7, -1.7), (6, 1.7, 1.7), 'brass')], (0, 0, 0), [(3, 1.5, 0), (3, 0, 1.5)])
    if v == 'hider':  # a birdcage: a collar, then four prongs with slots between them that split the flash
        b = [B((0, -1.3, -1.3), (1.4, 1.3, 1.3), 'dark'), B((0.2, -1.45, -1.45), (0.8, 1.45, 1.45), 'brass')]
        for (y0, y1, z0, z1) in [(0.9, 1.3, -1.3, -0.35), (0.9, 1.3, 0.35, 1.3), (-1.3, -0.9, -1.3, -0.35), (-1.3, -0.9, 0.35, 1.3)]:
            b.append(B((1.4, y0, z0), (4.4, y1, z1), 'metal'))
        b.append(B((1.4, -0.9, 0.9), (4.4, 0.9, 1.3), 'metal')); b.append(B((1.4, -0.9, -1.3), (4.4, 0.9, -0.9), 'metal'))
        return Part(b, (0, 0, 0), [(0.7, 1.3, 0)])
    return Part([B((0, -1.0, -1.0), (2.2, 1.0, 1.0), 'metal'), B((2.2, -1.4, -1.4), (3.0, 1.4, 1.4), 'dark')],
                (0, 0, 0), [(1.1, 1.0, 0)])  # choke

def under_old(m, v):
    if v == 'foregrip':
        return Part([B((-0.9, -4.5, -0.8), (0.9, 0, 0.8), 'wood'), B((-1.0, -4.8, -0.9), (1.0, -4.3, 0.9), 'brass')], (0, 0, 0))
    if v == 'handguard':
        return Part([B((0, -0.6, -1.5), (10, 2.0, 1.5), 'wood'), B((0, -0.8, -1.6), (0.6, 2.1, 1.6), 'brass'),
                     B((9.4, -0.8, -1.6), (10, 2.1, 1.6), 'brass')], (0, 0, 0))
    if v == 'bipod':
        # a clamp under the barrel and two legs folded forward along it, feet at their tips
        return Part([B((-0.8, -0.7, -1.0), (0.8, 0, 1.0), 'dark'), B((-0.5, -1.2, -1.1), (0.5, -0.7, 1.1), 'brass'),
                     B((0.2, -1.4, -1.0), (5.2, -0.9, -0.45), 'metal'), B((0.2, -1.4, 0.45), (5.2, -0.9, 1.0), 'metal'),
                     B((4.6, -1.6, -1.1), (5.6, -0.8, -0.35), 'dark'), B((4.6, -1.6, 0.35), (5.6, -0.8, 1.1), 'dark')], (0, 0, 0))
    return Part([B((-1.5, -0.8, -0.4), (0, 0, 0.4), 'dark'), B((0, -0.6, -0.15), (5, -0.1, 0.15), 'metal'),
                 B((4, -0.5, -0.12), (6, -0.2, 0.12), 'metal')], (0, 0, 0))  # bayonet

def feed_old(m, v):
    L, H, W, top, bot, cy = dims(m)
    if v == 'grip':
        return Part([B((-0.1, -6.1, -W * 0.85), (2.7, -5.5, W * 0.85), 'brass')], (0, 0, 0))
    if v in ('box', 'stick', 'clip_box'):
        n = {'box': 6, 'stick': 8.5}[v]
        w = 2.4 if v == 'box' else 1.8
        b = [B((0, -n, -W * 0.75), (w, 0, W * 0.75), 'brass'), B((-0.2, -n - 0.5, -W * 0.8), (w + 0.2, -n, W * 0.8), 'dark')]
        if v == 'box': b.append(B((0.8, -n - 2.0, -W * 0.75), (w + 0.6, -n, W * 0.75), 'brass'))
        return Part(b, (0, 0, 0))
    if v == 'clip':
        return Part([B((0, 0, -0.5), (2.4, 0.5, 0.5), 'brass'), B((0.2, 0.5, -0.35), (2.2, 0.9, 0.35), 'metal')], (0, 0, 0))
    if v == 'drum':
        return Part([B((0, -5.5, -2.6), (5, -0.5, 2.6), 'brass'), B((0.5, -5, -2.8), (4.5, -1, 2.8), 'metal'),
                     B((1.6, -0.5, -0.8), (3.4, 0, 0.8), 'dark')], (0, 0, 0))
    if v == 'tube':
        return Part([B((1.2, -2.2, -0.8), (13, -0.6, 0.8), 'metal'), B((13, -2.3, -0.9), (13.5, -0.5, 0.9), 'brass')], (0, 0, 0))
    if v == 'belt':
        b = [B((0, -7.5, 0.5), (8, -1, 4.5), 'dark'), B((-0.2, -1.6, 0.3), (8.2, -1, 4.7), 'brass'),
             B((2, -1, 4.5), (6, -0.4, 4.9), 'leather')]
        for i in range(7):
            yy = -1 + i * 0.95
            zz = max(0, 2.5 - i * 0.6)
            b.append(B((L * 0.4 - i * 0.25, yy, 0.2 + zz - 0.6), (L * 0.4 + 1.4 - i * 0.25, yy + 0.8, 0.9 + zz - 0.6), 'metal'))
        return Part(b, (0, 0, 0))
    return Part([B((0, -4.5, -1.4), (3, 0, 1.4), 'dark'), B((0.4, -4.0, -1.55), (2.6, -0.5, 1.55), 'gem'),
                 B((-0.2, -4.8, -1.6), (3.2, -4.3, 1.6), 'brass')], (0, 0, 0))  # coil

def stock_old(m, v):
    L, H, W, top, bot, cy = dims(m)
    if v == 'full':
        return Part([B((-7, bot + 0.5, -1.2), (0, top - 0.6, 1.2), 'wood'), B((-11, bot - 3, -1.3), (-7, top, 1.3), 'wood'),
                     B((-11.4, bot - 3.4, -1.4), (-10.6, top + 0.3, 1.4), 'leather'), B((-9, top - 0.2, -1.3), (-4, top + 0.5, 1.3), 'leather')], (0, 0, 0))
    if v == 'folding':
        return Part([B((-7, top - 1.2, -0.3), (0, top - 0.6, 0.3), 'metal'), B((-7, bot + 0.4, -0.3), (0, bot + 1.0, 0.3), 'metal'),
                     B((-7.6, bot, -1.2), (-7, top - 0.4, 1.2), 'leather')], (0, 0, 0))
    if v == 'brace':
        return Part([B((-4, bot + 0.6, -0.4), (0, bot + 1.4, 0.4), 'metal'), B((-4.6, bot - 1.6, -1.2), (-4, bot + 2, 1.2), 'leather')], (0, 0, 0))
    # spade grips for heavy frames
    b = [B((-1.2, bot, -W - 1.6), (0, top, -W - 0.8), 'dark'), B((-1.2, bot, W + 0.8), (0, top, W + 1.6), 'dark')]
    for zz in (-W - 1.2, W + 1.2):
        b += [B((-4, -1.2, zz - 0.6), (-1.2, 1.2, zz + 0.6), 'wood')]
    b += [B((-4.3, -1.5, -W - 1.9), (-3.6, 1.5, W + 1.9), 'dark')]
    return Part(b, (0, 0, 0))

def grip(m, v):
    L, H, W, top, bot, cy = dims(m) if m in RECV else dims('standard')
    b = [B((0, -5.5, -W * 0.8), (2.6, 0, W * 0.8), 'wood')]
    if v == 'wrapped': b.append(B((-0.15, -4.2, -W * 0.8 - 0.1), (2.75, -2.2, W * 0.8 + 0.1), 'leather'))
    else: b.append(B((-0.1, -5.9, -W * 0.8), (2.7, -5.5, W * 0.8), 'brass'))
    return Part(b, (0, 0, 0))

def sight(m, v):
    if v == 'irons':
        # a rear notch: two ears either side of the eye line, the barrel's front post seen between them
        return Part([B((-0.4, 0, -1.4), (0.4, 0.8, 1.4), 'dark'),
                     B((-0.4, 0.8, -1.4), (0.4, 1.8, -0.55), 'dark'), B((-0.4, 0.8, 0.55), (0.4, 1.8, 1.4), 'dark'),
                     B((-0.45, 1.6, -1.45), (0.45, 1.85, -0.55), 'brass'), B((-0.45, 1.6, 0.55), (0.45, 1.85, 1.45), 'brass')], (0, 0, 0))
    if v == 'bead':
        # a raised rib with a bead at each end, both tops level, so the eye looks along it clear of the receiver
        return Part([B((-0.4, 0, -0.5), (6.2, 1.0, 0.5), 'dark'), B((-0.3, 1.0, -0.3), (0.3, 1.3, 0.3), 'brass'),
                     B((5.6, 1.0, -0.3), (6.1, 1.5, 0.3), 'brass')], (0, 0, 0))
    if v == 'reflex':
        # a mini reflex (Jams 2026-12-11, "thinner, like an MRS"): slim riser, a low body whose side walls step up to a thin
        # open front frame (two posts and a top bar round a coated lens edge); the dot itself is drawn on screen
        yb, yt, zi, zo = 1.5, 3.25, 1.0, 1.2
        return Part([B((0, 0, -0.8), (3.2, 0.35, 0.8), 'dark'), B((1.0, 0.0, 0.8), (1.9, 0.5, 1.1), 'metal'),
                     B((0.4, 0.35, -0.55), (2.8, 1.1, 0.55), 'dark'),
                     B((0.1, 1.1, -zo), (2.9, yb, zo), 'dark'),
                     B((0.1, yb, -zo), (1.1, 1.95, -zi), 'dark'), B((0.1, yb, zi), (1.1, 1.95, zo), 'dark'),
                     B((1.1, yb, -zo), (2.1, 2.7, -zi), 'dark'), B((1.1, yb, zi), (2.1, 2.7, zo), 'dark'),
                     B((2.1, yb, -zo), (2.5, yt + 0.25, -zi), 'dark'), B((2.1, yb, zi), (2.5, yt + 0.25, zo), 'dark'),
                     B((2.1, yt, -zi), (2.5, yt + 0.25, zi), 'dark'),
                     B((0.5, 1.5, zo), (0.9, 1.75, zo + 0.15), 'metal'), B((0.5, 1.5, -zo - 0.15), (0.9, 1.75, -zo), 'metal'),
                     B((2.3, yt - 0.06, -zi), (2.4, yt, zi), 'gem'), B((2.3, yb, -zi), (2.4, yb + 0.06, zi), 'gem')],
                    (0, 0, 0), [(1.6, 0.8, 0.55)])
    if v == 'scope2':
        # a low-power prism: a short squared body on its own mount, a wide ocular and a hooded objective
        return Part([B((0.6, 0, -0.9), (4.4, 0.6, 0.9), 'dark'), B((0.2, 0.6, -1.1), (4.8, 3.2, 1.1), 'dark'),
                     B((-0.5, 0.9, -1.2), (0.2, 3.1, 1.2), 'brass'), B((4.8, 0.9, -1.2), (5.6, 3.3, 1.2), 'dark'),
                     B((5.4, 1.2, -0.9), (5.5, 2.9, 0.9), 'gem'), B((1.8, 3.2, -0.5), (3.2, 3.6, 0.5), 'metal'),
                     B((2.1, 3.6, -0.25), (2.9, 3.75, 0.25), 'gem')], (0, 0, 0),
                    [(2.5, 3.2, 0), (2.5, 1.9, 1.1)])
    ln = 7 if v == 'scope4' else 10
    return Part([B((0, 1.2, -0.9), (ln, 2.8, 0.9), 'dark'), B((-0.6, 1.0, -1.2), (1.4, 3.1, 1.2), 'brass'),
                 B((ln - 1.4, 0.9, -1.3), (ln + 0.6, 3.2, 1.3), 'brass'), B((ln + 0.6, 1.2, -0.9), (ln + 0.7, 2.9, 0.9), 'gem'),
                 B((2, 0, -0.4), (2.6, 1.2, 0.4), 'dark'), B((ln - 2.6, 0, -0.4), (ln - 2, 1.2, 0.4), 'dark')], (0, 0, 0),
                [(ln * 0.4, 2.8, 0), (ln * 0.6, 2.0, 0.9)])


def _detailed(old, new):
    """The detailed shape where there is one, with the older part's rune groove spots."""
    if new is None: return old
    return Part(new, old.ref, old.grooves)

def barrel(m, v, bare=False): return _detailed(barrel_old(m, v, bare), barrel2(m, v, bare))
def muzzle(m, v): return _detailed(muzzle_old(m, v), muzzle2(m, v))
def under(m, v): return _detailed(under_old(m, v), under2(m, v))
def feed(m, v): return _detailed(feed_old(m, v), feed2(m, v))
def stock(m, v): return _detailed(stock_old(m, v), stock2(m, v))

# ---- Bellows parts -----------------------------------------------------------------------------------------------

def tank(m, v):
    h = {'small': 7, 'standard': 10, 'large': 13}[v]
    w = {'small': 2.6, 'standard': 3.2, 'large': 3.8}[v]
    return Part([B((-w, 0, -w), (w, h, w), 'metal'), B((-w - 0.4, h, -w - 0.4), (w + 0.4, h + 1, w + 0.4), 'brass'),
                 B((-1, h + 1, -1), (1, h + 2.5, 1), 'dark'), B((-w - 0.4, 0, -w - 0.4), (w + 0.4, 0.8, w + 0.4), 'brass'),
                 B((-1.6, 2, w), (1.6, h - 1.5, w + 0.1), 'gem')], (0, 0, 0),
                [(0, h * 0.5, -w), (w, h * 0.5, 0), (-w, h * 0.5, 0)])

def pump(m, v):
    if v == 'bellows':
        return Part([B((-4, -1.5, -2.4), (0, 1.5, 2.4), 'leather'), B((-4.3, -1.8, -2.5), (-3.8, 1.8, 2.5), 'wood'),
                     B((-0.3, -1.8, -2.5), (0.2, 1.8, 2.5), 'wood'), B((0.2, -0.5, -0.5), (1.5, 0.5, 0.5), 'brass')], (0, 0, 0))
    return Part([B((-3, -1, -1), (0, 1, 1), 'metal'), B((-4.5, -0.3, -0.3), (-3, 0.3, 0.3), 'metal'),
                 B((-5, -1.2, -0.5), (-4.5, 1.2, 0.5), 'dark')], (0, 0, 0))

def hose(m, v):
    n = 4 if v == 'short' else 7
    return Part([B((-0.5 + i * 1.6, -0.6 - 0.2 * (i % 2), -0.6), (1.1 + i * 1.6, 0.6 - 0.2 * (i % 2), 0.6), 'leather') for i in range(n)]
                + [B((-0.8, -0.8, -0.8), (-0.2, 0.8, 0.8), 'brass')], (0, 0, 0))

def nozzle(m, v):
    if v == 'cone':
        return Part([B((0, -1, -1), (3, 1, 1), 'metal'), B((3, -1.6, -1.6), (5, 1.6, 1.6), 'dark'), B((5, -2.2, -2.2), (5.6, 2.2, 2.2), 'brass')],
                    (0, 0, 0), [(1.5, 1, 0), (4, 1.6, 0)])
    if v == 'jet':
        return Part([B((0, -1, -1), (6, 1, 1), 'metal'), B((6, -0.5, -0.5), (8, 0.5, 0.5), 'dark'), B((2, -1.2, -1.2), (2.6, 1.2, 1.2), 'brass')],
                    (0, 0, 0), [(3, 1, 0), (5, 1, 0)])
    if v == 'mist':
        return Part([B((0, -1, -1), (2.4, 1, 1), 'metal'), B((2.4, -2.4, -2.4), (3.2, 2.4, 2.4), 'brass'),
                     B((3.2, -2, -2), (3.4, 2, 2), 'dark')], (0, 0, 0), [(1.2, 1, 0)])
    return Part([B((0, -1.4, -1.4), (4, 1.4, 1.4), 'metal'), B((4, -1.8, -1.8), (4.6, 1.8, 1.8), 'brass')], (0, 0, 0), [(2, 1.4, 0)])  # glob

# ---- Drive and Tool parts ----------------------------------------------------------------------------------------

def drive_part(m, v):
    if v == 'chain':
        b = [B((0, -0.6, -0.8), (20, 0.6, 0.8), 'dark')]
        b += [B((1 + i * 2.4, 0.6, -0.6), (2.4 + i * 2.4, 1.4, 0.6), 'metal') for i in range(8)]
        b += [B((1 + i * 2.4, -1.4, -0.6), (2.4 + i * 2.4, -0.6, 0.6), 'metal') for i in range(8)]
        return Part(b, (0, 0, 0), [(4, 1.4, 0), (10, 1.4, 0), (16, 1.4, 0)])
    if v == 'piston':
        return Part([B((-6, -1.6, -1.6), (0, 1.6, 1.6), 'metal'), B((0, -0.8, -0.8), (3, 0.8, 0.8), 'dark'),
                     B((-6.4, -1.8, -1.8), (-5.8, 1.8, 1.8), 'brass')], (0, 0, 0), [(-3, 1.6, 0), (-3, 0, 1.6)])
    if v == 'flywheel':
        return Part([B((-5, -3.5, 1.8), (-1, 0.5, 2.6), 'metal'), B((-4, -2.5, 2.6), (-2, -0.5, 3.0), 'brass'),
                     B((-3.4, -1.9, 1.2), (-2.6, -1.1, 1.8), 'dark')], (0, 0, 0), [(-3, 0.5, 2.2), (-5, -1.5, 2.2)])
    return Part([B((-6, -1.2, -1.2), (-1, 1.2, 1.2), 'metal')] + [B((-5.6 + i * 1.2, -1.5, -1.5), (-5.1 + i * 1.2, 1.5, 1.5), 'brass') for i in range(4)],
                (0, 0, 0), [(-3.5, 1.2, 0), (-3.5, 0, 1.2)])  # arc coil

def reservoir(m, v):
    if v == 'coil':
        return Part([B((-1.2, 0, -1.2), (1.2, 4, 1.2), 'dark'), B((-0.9, 0.4, -1.3), (0.9, 3.6, 1.3), 'gem'),
                     B((-1.4, 4, -1.4), (1.4, 4.5, 1.4), 'brass')], (0, 0, 0), [(0, 2, 1.2)])
    return Part([B((-1, 0, -1), (1, 3.5, 1), 'metal'), B((-0.7, 3.5, -0.7), (0.7, 4.2, 0.7), 'brass'),
                 B((-0.6, 0.6, -1.05), (0.6, 2.8, -1.0), 'gem')], (0, 0, 0), [(0, 1.8, 1)])  # vial

def seat(m, v):
    return Part([B((-2.2, 0, -2.2), (2.2, 0.6, 2.2), 'brass'), B((-2.2, 0.6, -2.2), (-1.6, 2.0, 2.2), 'brass'),
                 B((1.6, 0.6, -2.2), (2.2, 2.0, 2.2), 'brass'), B((-1.4, 0.6, -1.6), (1.4, 1.4, 1.6), 'gem')], (0, 0, 0),
                [(-1.9, 1.3, 2.2), (1.9, 1.3, 2.2), (0, 0.3, 2.2)])

# ---- moving parts (Jams 2026-12-12 mockups, mockups/actions/): drawn apart in first person and moved ---------------
# Frame coordinates like the lock (attach point the frame origin), except the forend, whose origin is its top rear edge
# (the composer sets it under whatever barrel is fitted).

def port_span(m):
    L = RECV[m][0]
    x1 = -2.6
    return x1 - max(2.4, L * 0.2), x1

def actions(m):
    L, H, W, top, bot, cy = dims(m)
    x0 = -L
    px0, px1 = port_span(m)
    out = {}
    # the ejection port on the right side, and the bolt carrier filling it (it closes up toward the port's back edge)
    out['port'] = Part([B((px0, cy - 0.9, W + 0.1), (px1, cy + 1.1, W + 0.22), 'port')], (0, 0, 0))
    out['carrier'] = Part([B((px0, cy - 0.75, W + 0.12), (px1, cy + 0.95, W + 0.3), 'metal'),
                           B((px1 - 1.0, cy - 0.2, W + 0.3), (px1 - 0.3, cy + 0.4, W + 0.38), 'dark')], (0, 0, 0))
    # a spent case caught upright in the port (a stovepipe jam)
    cx = px0 + 1.4
    out['case'] = Part([B((cx - 0.35, cy + 0.2, W + 0.2), (cx + 0.35, cy + 1.7, W + 0.9), 'brass'),
                        B((cx - 0.4, cy + 1.6, W + 0.15), (cx + 0.4, cy + 1.8, W + 0.95), 'dark')], (0, 0, 0))
    # the bolt in its slot, and its handle (turns up about the bolt's line, then rides back with it)
    bx0, bx1 = -L * 0.66, -2.8
    out['bolt'] = Part([B((bx0, top - 1.05, W + 0.12), (bx1, top - 0.25, W + 0.45), 'metal'),
                        B((bx0 + 0.8, top - 0.95, W + 0.45), (bx0 + 1.6, top - 0.35, W + 0.52), 'dark')], (0, 0, 0))
    hx = bx0 + 0.6
    out['handle'] = Part([B((hx, top - 0.75, W + 0.2), (hx + 0.9, top - 0.45, W + 2.4), 'metal'),
                          B((hx - 0.3, top - 1.0, W + 2.1), (hx + 1.2, top - 0.2, W + 2.9), 'brass')], (0, 0, 0))
    # the charging handle: a T at the frame's top rear on a rod long enough to stay in the frame when drawn back
    out['charger'] = Part([B((x0 - 0.2, top - 0.1, -0.35), (x0 + 5.0, top + 0.35, 0.35), 'dark'),
                           B((x0 - 0.9, top - 0.1, -1.7), (x0 - 0.2, top + 0.55, 1.7), 'metal')], (0, 0, 0))
    # the pump's forend: a grooved wooden slide round the tube on an action bar into the frame; origin its top rear
    fl = 6.5
    fore = [B((0, -2.6, -1.5), (fl, 0, 1.5), 'wood')]
    for k in range(4):
        gx = 0.9 + k * 1.5
        fore.append(B((gx, -2.65, -1.55), (gx + 0.5, -2.2, 1.55), 'dark'))
    fore.append(B((-0.2, -2.7, -1.6), (0.3, 0.1, 1.6), 'brass'))
    fore.append(B((-6.0, -0.6, 1.45), (0.5, -0.2, 1.7), 'metal'))
    out['forend'] = Part(fore, (0, 0, 0))
    return out

# ---- rounds (Jams 2026-12-15, mockups/rounds/models.png approved): the case a gun throws (was a gold nugget) and the
# live round the hand carries in when loading singles. Drawn along +x, rim at x=0, in model px; centred in the model.
# Kinds follow the gun's report class: compact -> pistol, rifle/marksman -> rifle, heavy, shotgun -> shell (coil: none).
# copper.png and hull.png are the brass and wood textures put onto a copper and a red ramp.

def _sq(x0, x1, r, mat):
    return ((x0, -r, -r), (x1, r, r), mat)

def round_rifle(live, k=1.0):
    b = [_sq(0, 0.5, 1.2, 'brass'), _sq(0.5, 0.8, 0.95, 'brass'), _sq(0.8, 5.0, 1.2, 'brass'), _sq(5.0, 5.6, 0.9, 'brass'),
         _sq(5.6, 6.8, 0.65, 'brass'), _sq(-0.05, 0, 0.45, 'metal' if live else 'dark')]
    if live: b += [_sq(6.8, 8.0, 0.6, 'copper'), _sq(8.0, 8.8, 0.4, 'copper'), _sq(8.8, 9.2, 0.2, 'copper')]
    else: b += [_sq(6.8, 6.85, 0.4, 'port')]
    return [((a[0] * k, a[1] * k, a[2] * k), (c[0] * k, c[1] * k, c[2] * k), m) for a, c, m in b]

def round_pistol(live):
    b = [_sq(0, 0.5, 1.1, 'brass'), _sq(0.5, 0.8, 0.9, 'brass'), _sq(0.8, 3.6, 1.05, 'brass'),
         _sq(-0.05, 0, 0.45, 'metal' if live else 'dark')]
    b += [_sq(3.6, 4.8, 0.95, 'copper'), _sq(4.8, 5.5, 0.6, 'copper')] if live else [_sq(3.6, 3.65, 0.75, 'port')]
    return b

def round_shell(live):
    b = [_sq(0, 0.4, 1.75, 'brass'), _sq(0.4, 1.8, 1.6, 'brass'), _sq(1.8, 6.6, 1.5, 'hull'),
         _sq(-0.05, 0, 0.5, 'metal' if live else 'dark')]
    if live: b += [_sq(6.6, 7.0, 1.3, 'hull'), _sq(7.0, 7.05, 0.5, 'port')]   # folded crimp, its star centre
    else: b += [_sq(6.6, 7.2, 1.55, 'hull'), _sq(7.2, 7.25, 1.2, 'port')]    # fired: crimp opened, mouth flared
    return b

ROUNDS = {'pistol': round_pistol, 'rifle': round_rifle, 'heavy': lambda live: round_rifle(live, 1.35), 'shell': round_shell}

def round_part(kind, live):
    px = ROUNDS[kind](live)
    xs = [a[0] for a, c, m in px] + [c[0] for a, c, m in px]
    mid = (min(xs) + max(xs)) / 2
    return Part([((a[0] / K, a[1] / K, a[2] / K), (c[0] / K, c[1] / K, c[2] / K), m) for a, c, m in px], (mid / K, 0, 0))

# ---- touch points (Jams 2026-12-13): where a hand's upper corner meets a part meant to be held -------------------
# (point, into): where the tip of the fist meets the part (part-local gun units) and the way from the hand into the
# part. The client sets each fist's tip there along its arm's own line, so no part needs a hand posed for it. Main hand on the grip, from the gun's right; off hand on the foregrip, handguard,
# pump forend or barrel, from the gun's left.

def touch(kind, m, v):
    # Jams 2026-12-15: the hand's touch point is the tip of the fist (the arm's far end); it meets the part here, on the
    # underside the hand comes up to, centred across the gun
    # Jams 2026-12-15 (later): grip and front points sit a little lower; the pump forend stays as it is. A vertical
    # foregrip is held round its middle, so its point is part way down the stick, just ahead of it, and the fist closes on it.
    if kind == 'grip':
        return (1.3, -1.2, 0), (0.35, 1, 0)
    if kind == 'under' and v == 'foregrip':
        return (1.1, -2.6, 0), (0, 1, 0)
    if kind == 'under' and v == 'handguard':
        return (4, -1.4, 0), (0, 1, 0)
    if kind == 'barrel' and v != 'cluster':
        bl, r = BARREL_LEN[v], BARREL_R.get(v, 0.8)
        return (bl * 0.35, -r - 0.8 - (0.4 if bl > 6 else 0), 0), (0, 1, 0)
    if kind == 'forend':
        return (3.25, -2.6, 0), (0, 1, 0)
    return None

def touch_entry(t):
    import math
    (px, py, pz), (ix, iy, iz) = t
    n = math.sqrt(ix * ix + iy * iy + iz * iz)
    return (round(px * K, 4), round(py * K, 4), round(pz * K, 4), round(ix / n, 4), round(iy / n, 4), round(iz / n, 4))

# ---- what exists ---------------------------------------------------------------------------------------------------

def mounts(any_, light=True, std=True, heavy=True):
    return [m for m, ok in (('light', light), ('standard', std), ('heavy', heavy)) if ok]

ALL = ['light', 'standard', 'heavy']
NOT_HEAVY = ['light', 'standard']
NOT_LIGHT = ['standard', 'heavy']
HEAVY = ['heavy']
LIGHT = ['light']

# Bellows, Drive and Tool frames come in one size, so their own parts are only made standard.
STANDARD_ONLY = {'tank', 'pump', 'hose', 'nozzle', 'drive', 'reservoir', 'seat'}

# kind -> [(variant, mounts, fn)]; kept in step with PartKind's variant tables (AssemblyModelsTest checks)
PARTS = {
    'chamber': [('plain', ALL, chamber)],
    'lock': [('semi', ALL, lock), ('bolt', NOT_HEAVY, lock), ('pump', NOT_HEAVY, lock), ('burst', ALL, lock),
             ('auto', ALL, lock), ('rotary', HEAVY, lock), ('valve', ALL, lock)],
    'barrel': [('standard', ALL, barrel), ('snub', NOT_HEAVY, barrel), ('short', NOT_HEAVY, barrel), ('long', NOT_LIGHT, barrel),
               ('bull', NOT_LIGHT, barrel), ('wide', NOT_LIGHT, barrel), ('cluster', HEAVY, barrel)],
    'feed': [('box', ALL, feed), ('grip', LIGHT, feed), ('clip', NOT_HEAVY, feed), ('stick', NOT_HEAVY, feed),
             ('drum', ALL, feed), ('tube', NOT_HEAVY, feed), ('belt', HEAVY, feed), ('coil', ALL, feed)],
    'muzzle': [('brake', ALL, muzzle), ('hush', ALL, muzzle), ('choke', ALL, muzzle), ('hider', ALL, muzzle)],
    'under': [('foregrip', ALL, under), ('handguard', ALL, under), ('bipod', NOT_LIGHT, under), ('bayonet', ALL, under)],
    'stock': [('full', NOT_HEAVY, stock), ('brace', ALL, stock), ('folding', NOT_HEAVY, stock), ('spade', HEAVY, stock)],
    'grip': [('plain', ALL, grip), ('wrapped', ALL, grip)],
    'sight': [('irons', ALL, sight), ('bead', ALL, sight), ('reflex', ALL, sight), ('scope2', ALL, sight), ('scope4', ALL, sight), ('scope8', ALL, sight)],
    'tank': [('standard', ALL, tank), ('small', ALL, tank), ('large', NOT_LIGHT, tank)],
    'pump': [('hand', ALL, pump), ('bellows', ALL, pump)],
    'hose': [('short', ALL, hose), ('long', ALL, hose)],
    'nozzle': [('cone', ALL, nozzle), ('jet', ALL, nozzle), ('mist', ALL, nozzle), ('glob', ALL, nozzle)],
    'drive': [('chain', ALL, drive_part), ('piston', ALL, drive_part), ('flywheel', ALL, drive_part), ('arc_coil', ALL, drive_part)],
    'reservoir': [('vial', ALL, reservoir), ('coil', ALL, reservoir)],
    'seat': [('enchant', ALL, seat)],
}

# ---- anchors: where each part's attach point sits on its frame (gun units) -----------------------------------------

def anchors():
    """key -> (x, y, z) in model pixels relative to the frame origin. Keys:
       'lockwork|<mount>|<slot>|<variant>' and for barrel-relative parts 'lockwork|<mount>|<slot>|<variant>|<barrel>';
       'bellows|<slot>', 'drive|<slot>', 'tool|<slot>'."""
    a = {}
    for m in ALL:
        L, H, W, top, bot, cy = dims(m)
        x0 = -L
        gx = x0 + L * 0.2
        a[f'lockwork|{m}|chamber'] = (0, 0, 0)
        a[f'lockwork|{m}|lock'] = (0, 0, 0)
        a[f'lockwork|{m}|barrel'] = (0, cy, 0)
        a[f'lockwork|{m}|grip'] = (gx, bot, 0)
        a[f'lockwork|{m}|stock'] = (x0, 0, 0)
        a[f'lockwork|{m}|sight'] = (-L * 0.75, top, 0)
        fx = -2.6 if m == 'light' else -L * 0.42
        for (v, ms, _) in PARTS['feed']:
            if v == 'grip': a[f'lockwork|{m}|feed|grip'] = (gx, bot, 0)
            elif v == 'clip': a[f'lockwork|{m}|feed|clip'] = (-L * 0.5, top + 0.8, 0)
            elif v == 'belt': a[f'lockwork|{m}|feed|belt'] = (-L * 0.75, bot, W)
            elif v == 'tube': continue
            else: a[f'lockwork|{m}|feed|{v}'] = (fx, bot, 0)
        for (bv, _, _) in PARTS['barrel']:
            bl = BARREL_LEN[bv]; r = BARREL_R.get(bv, 0.8)
            a[f'lockwork|{m}|muzzle||{bv}'] = (bl, cy, 0)
            a[f'lockwork|{m}|feed|tube|{bv}'] = (0, cy - r + 0.6, 0)
            for (uv, (f, cap)) in UNDER_AT.items():
                ux = min(bl * f, cap) if uv != 'bayonet' else bl - 1.5
                uy = cy - r if uv != 'handguard' else cy - r * 0.5
                a[f'lockwork|{m}|under|{uv}|{bv}'] = (ux, uy, 0)
    a['bellows|tank'] = (-6, 2, 0)
    a['bellows|pump'] = (-10, 0, 2.4)
    a['bellows|hose'] = (-3, 2.5, 2.6)
    a['bellows|lock'] = (0, 0, 0)
    a['bellows|grip'] = (-5, -2, 0)
    a['bellows|sight'] = (-4, 2, -2.5)
    a['bellows|nozzle'] = (2, 0, 0)
    a['drive|drive'] = (0, 0, 0)
    a['drive|reservoir'] = (-9, 2.2, 0)
    a['drive|grip'] = (-11, -2.2, 0)
    a['drive|head'] = (0, 0, 0)
    a['tool|head'] = (0, 0, 0)
    a['tool|reservoir'] = (-10, 0.9, 0)
    a['tool|seat'] = (-1, 1.3, 0)
    return {k: tuple(round(c * K, 4) for c in v) for k, v in a.items()}

def write(name, model):
    with open(f'{OUT}/{name}.json', 'w') as f:
        f.write(json.dumps(model, indent=1) + '\n')

def main():
    index = []      # override index -> model name
    grooves = {}    # model name -> groove spots (model pixels, relative to the attach point)
    touches = {}    # model name -> touch point and into (model pixels / unit, relative to the attach point)
    for kind, variants in PARTS.items():
        for (v, ms, fn) in variants:
            if kind in STANDARD_ONLY or (kind, v) == ('lock', 'valve'): ms = ['standard']
            for m in ms:
                p = fn(m, v)
                name = f'{kind}_{v}_{m}'
                write(name, p.model())
                index.append(name)
                t = touch(kind, m, v)
                if t: touches[name] = touch_entry(t)
                if p.grooves:
                    rx, ry, rz = p.ref
                    grooves[name] = [tuple(round((g[i] - p.ref[i]) * K, 3) for i in range(3)) for g in p.grooves]
    # bare twins, drawn when a sight is fitted (Jams 2026-12-11): the barrel's front post and the raised rear come off
    bare = []
    for kind, fn in (('barrel', barrel), ('lock', lock)):
        for (v, ms, _) in PARTS[kind]:
            if (kind, v) in (('barrel', 'cluster'), ('lock', 'valve')): continue
            for m in ms:
                name = f'{kind}_{v}_{m}_bare'
                write(name, fn(m, v, True).model())
                bare.append(name)
                t = touch(kind, m, v)
                if t: touches[name] = touch_entry(t)
    moving = []
    for m in ALL:
        for role, p in actions(m).items():
            name = f'act_{role}_{m}'
            write(name, p.model())
            moving.append(name)
            if role == 'forend': touches[name] = touch_entry(touch('forend', m, ''))
    rounds = []
    for kind in ROUNDS:
        for live in (False, True):
            name = f'round_{kind}_{"live" if live else "spent"}'
            write(name, round_part(kind, live).model())
            rounds.append(name)
    frames = {}
    for m in ALL:
        frames[f'frame_lockwork_{SIZE_OF[m]}'] = frame_lockwork(m)
    frames['frame_bellows_standard'] = frame_bellows()
    frames['frame_drive_standard'] = frame_drive()
    frames['frame_tool_standard'] = frame_tool()
    for name, p in frames.items():
        write(name, p.model())
    # Inventory icons for locks (Jams 2026-12-12: parts hard to tell apart): a lock alone is a few scattered bits, so its
    # icon sets them on a plain receiver block with the moving parts that lock has (port and carrier, charging handle,
    # bolt and handle), which is what tells one lock from another at a glance.
    icons = {}
    for (v, ms, _) in PARTS['lock']:
        if v == 'valve': continue
        for m in ms:
            L, H, W, top, bot, cy = dims(m)
            act = actions(m)
            bx = [B((-L, bot, -W), (0, top, W), 'dark')] + list(lock(m, v).boxes)
            if v in ('semi', 'burst', 'auto', 'pump'): bx += act['port'].boxes + act['carrier'].boxes
            if v in ('semi', 'burst', 'auto'): bx += act['charger'].boxes
            if v == 'bolt': bx += act['bolt'].boxes + act['handle'].boxes
            if v == 'pump':
                fx, fy = 0.5, cy - 0.8
                bx += [B((a[0] + fx, a[1] + fy, a[2]), (b[0] + fx, b[1] + fy, b[2]), mt) for a, b, mt in act['forend'].boxes]
            name = f'icon_lock_{v}_{m}'
            write(name, Part(bx, (0, 0, 0)).model([25, -40, 0]))  # the right side, where the action is
            icons[f'lock_{v}_{m}'] = name
    # The component item: a plain cog of a model with one override a part.
    base = {
        'parent': 'relicforge:item/assembly/chamber_plain_standard',
        'overrides': [{'predicate': {'relicforge:part': round((i + 1) / 1000, 4)}, 'model': f'relicforge:item/assembly/{icons.get(n, n)}'}
                      for i, n in enumerate(index)],
    }
    with open(f'{MOD}/component.json', 'w') as f:
        f.write(json.dumps(base, indent=1) + '\n')
    # Java: anchors, groove spots and the override index.
    an = anchors()
    lines = ['package com.jams.relicforge.core.assembly;', '',
             'import java.util.List;', 'import java.util.Map;', '',
             '/**',
             ' * Assemblies: generated by tools/gen_assembly_models.py; do not edit. Where each part\'s attach point sits on its',
             ' * frame (model pixels, frame origin at the receiver\'s front face), the groove spots on each part model (relative to its',
             ' * attach point), and the component item\'s model override index (predicate relicforge:part = (i + 1) / 1000).',
             ' */',
             'public final class LayoutData {',
             '    private LayoutData() {}', '',
             '    public static final Map<String, double[]> ANCHORS = Map.ofEntries(']
    items = sorted(an.items())
    for i, (k, v) in enumerate(items):
        lines.append(f'            Map.entry("{k}", new double[]{{{v[0]}, {v[1]}, {v[2]}}}){"," if i < len(items) - 1 else ");"}')
    lines.append('')
    lines.append('    public static final Map<String, double[][]> GROOVES = Map.ofEntries(')
    gi = sorted(grooves.items())
    for i, (k, gs) in enumerate(gi):
        arr = ', '.join('{' + ', '.join(str(c) for c in g) + '}' for g in gs)
        lines.append(f'            Map.entry("{k}", new double[][]{{{arr}}}){"," if i < len(gi) - 1 else ");"}')
    lines.append('')
    lines.append('    /** Where a hand holds a part: {x, y, z} on it (model pixels from its attach point), then the way into it. */')
    lines.append('    public static final Map<String, double[]> TOUCH = Map.ofEntries(')
    ti = sorted(touches.items())
    for i, (k, t) in enumerate(ti):
        lines.append(f'            Map.entry("{k}", new double[]{{{", ".join(str(c) for c in t)}}}){"," if i < len(ti) - 1 else ");"}')
    lines.append('')
    lines.append('    public static final List<String> MODELS = List.of(')
    for i, n in enumerate(index):
        lines.append(f'            "{n}"{"," if i < len(index) - 1 else ");"}')
    lines.append('')
    lines.append('    /** Barrel and lock models without their sights, drawn when a sight part is fitted. */')
    lines.append('    public static final List<String> BARE = List.of(')
    for i, n in enumerate(bare):
        lines.append(f'            "{n}"{"," if i < len(bare) - 1 else ");"}')
    lines.append('')
    lines.append('    /** A Lockwork gun\'s moving parts (port, carrier, case, bolt, handle, charger, forend), per frame size. */')
    lines.append('    public static final List<String> ACTIONS = List.of(')
    for i, n in enumerate(moving):
        lines.append(f'            "{n}"{"," if i < len(moving) - 1 else ");"}')
    lines.append('')
    lines.append('    /** Spent cases thrown from the port and live rounds carried in by the hand: round_<kind>_<spent|live>. */')
    lines.append('    public static final List<String> ROUNDS = List.of(')
    for i, n in enumerate(rounds):
        lines.append(f'            "{n}"{"," if i < len(rounds) - 1 else ");"}')
    lines.append('}')
    with open(JAVA, 'w') as f:
        f.write('\n'.join(lines) + '\n')
    print(len(index), 'part models,', len(frames), 'frames,', len(an), 'anchors')

if __name__ == '__main__':
    main()
