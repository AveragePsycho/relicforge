"""
The infected (zombie outbreak, thread A): the city strains' bodies as Facsimile parts, and their materials on the
Facsimile atlas. Shapes come straight from the approved mockups (zombie-outbreak/infected-mockups, round 4): each
growth is built from voxels the way the mockup built it, then merged into as few cubes as cover it.

Writes (on its own, or called by gen_facsimile.py so a full rerun keeps them):
  src/main/resources/data/relicforge/relicforge/facsimile/<slot>/inf_*.json   parts (weight 0: never rolled by chance)
  the free corner of textures/entity/facsimile.png (x 256-512, y 0-256)        the infected materials
  FacsimileAtlas.java                                                            their regions (via gen_facsimile)

Frames. A mockup box (vox.py) had its corner at the origin and faced +Z; a Facsimile part faces -Z with its left on
-X. Every mockup transform is carried over by C = T(centre) . Ry(180), so a growth sits on the body exactly where it
sat in the approved picture.

Body: a person's proportions (legs 12, torso 12, head 8: two blocks tall), built of 4-wide boxes like the mockups.
  torso  inf_torso_<outfit>                       pelvis + chest; sockets neck, shoulder_l, hip_l, inf_t0..inf_t23
  head   inf_head (eyes dark) / inf_head_cloud    one bone (jaw shut); sockets crown, inf_h0..inf_h7
         inf_head_blind<stage>_<biome>            skull above the jaw replaced by the bloom (Blind strain)
  arm    inf_arm_<cut>[_<variant>_<biome>]       upper / lower / hand (cut: sleeve, tools/infected_wardrobe.py)
  leg    inf_leg_<cut>[_plated_<biome>]          upper / lower / foot (cut: trousers, shorts, skirt...)
  wear   inf_wear_<name>                          hair volume, hats, glasses, mask, bag, badge, tags (growth slot)
  growth inf_<strain><stage>_<biome>_<t|h><n>     one per mockup group, on socket inf_t<n> / inf_h<n>
  plan   inf_plan_<1|2|3|low>   skin inf_skin_<stage>_<biome>

Run from the mod root:  python3 tools/gen_infected.py
"""
import json
import math
import os
import random

import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import infected_wardrobe as W  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "src/main/resources/data/relicforge/relicforge/facsimile")
TEXTURE = os.path.join(ROOT, "src/main/resources/assets/relicforge/textures/entity/facsimile.png")

BIOMES = ("overgrown", "ashen")

# ---------------------------------------------------------------------------------------------------------------------
# materials

FUNGUS = ("mould", "mould2", "cap", "cap2", "gill", "fibre", "fibre2", "plate", "plate2", "sac", "strand", "spot")
# Clothes are dyed (tools/infected_wardrobe.py): the dye_* materials are light grey cloth the renderer multiplies by the
# body's own colour for that slot; *2 are the same colour's darker shade (seams, buttons, camo).
CLOTH = ("dye_top", "dye_top2", "dye_low", "dye_low2", "dye_shoe", "dye_hair", "dye_hat", "dye_acc",
         "white", "vest", "helmet", "stripe", "eye_cloud", "mask", "metal")

REGIONS = {}
TILED = set()
for st in (1, 2, 3):
    REGIONS[f"skin_infected_{st}"] = (256 + (st - 1) * 64, 0, 64, 64)
    TILED.add(f"skin_infected_{st}")
for i, name in enumerate(CLOTH):
    REGIONS["inf_" + name] = (256 + (i % 8) * 32, 64 + (i // 8) * 32, 32, 32)
    TILED.add("inf_" + name)
# Patterned cloth (horde round 2 R6: patterns that were 1 px voxel strips), on the free row at y 224.
PATTERNS = ("dye_top_camo", "dye_top_stripes", "dye_top_gown", "dye_low_camo")
for i, name in enumerate(PATTERNS):
    REGIONS["inf_" + name] = (256 + i * 32, 224, 32, 32)
    TILED.add("inf_" + name)
# Mould tiles (R6 mould pass, core/infected/BloomMould): six film levels a biome, 16 px, cut from the block film
# field (tools/gen_bloom_film.py) so the bodies wear the same particulate mould as the city's walls. Clear texels show
# the body through.
MOULD_LEVELS = 6
for b, biome in enumerate(BIOMES):
    for lv in range(MOULD_LEVELS):
        REGIONS[f"inf_film_{biome}_{lv}"] = (384 + lv * 16, 224 + b * 16, 16, 16)
# Crowd wound caps (gore thread, R5 crowd wounds): a 4x4 flesh ring round a bone centre, a 2x2 dark rim. x480-512 y224-256
# is otherwise free for later decals.
REGIONS["inf_wound_cap"] = (480, 224, 4, 4)
REGIONS["inf_wound_rim"] = (484, 224, 2, 2)
for b, biome in enumerate(BIOMES):
    for i, name in enumerate(FUNGUS):
        k = b * len(FUNGUS) + i
        REGIONS[f"inf_{name}_{biome}"] = (256 + (k % 8) * 32, 128 + (k // 8) * 32, 32, 32)
        TILED.add(f"inf_{name}_{biome}")
assert all(x + w <= 512 and y + h <= 256 for x, y, w, h in REGIONS.values())

PAL = {
    "overgrown": dict(mould=0x9DAA6A, mould2=0x6F8A3A, cap=0xA8492F, cap2=0xC98A43, gill=0xE6D8B0, fibre=0xD8CFB0,
                      fibre2=0xB8925A, plate=0x7C5A36, plate2=0x9B7446, sac=0xCFC98E, strand=0x3E6A28, spot=0xEDE6C8),
    # Ashen mould darker (Jams 2026-12-20, with the block film: tools/gen_bloom_film.py).
    "ashen": dict(mould=0x3B3734, mould2=0x2B2826, cap=0x433D3B, cap2=0x5E5650, gill=0xE0783A, fibre=0x67615B,
                  fibre2=0x45403C, plate=0x35302E, plate2=0x4E4744, sac=0xB89488, strand=0x6A625C, spot=0xF2A050),
}
CLOTH_RGB = dict(dye_top=0xEEEEEE, dye_top2=0xB8B8B8, dye_low=0xEEEEEE, dye_low2=0xB8B8B8, dye_shoe=0xEAEAEA,
                 dye_hair=0xEEEEEE, dye_hat=0xEEEEEE, dye_acc=0xEEEEEE, white=0xE2E0D8, vest=0x3E4228, helmet=0x4E5634,
                 stripe=0xB07A2A, eye_cloud=0xD8D4C0, mask=0xB0D8E8, metal=0xA8A8A8)
# The skin is painted light and neutral and takes the body's tint: the biome's flesh colour (FacsimileModel multiplies it).
SKIN_TINT = {"overgrown": "#b4b898", "ashen": "#cac4ba"}


# the gore atlas mats a body-horror growth may use (lod colours)
FLESH_RGB = {"muscle": 0x8E2A2A, "gum": 0xB25A5A, "teeth": 0xD8D0B0, "bone": 0xDCD4C0, "pustule": 0xC8B060, "membrane": 0xB07870}


def key_rgb(key, biome):
    if key == "dark":
        return 0x1C1614
    if key == "skin":
        return int(SKIN_TINT[biome][1:], 16)
    if key in CLOTH_RGB:
        return CLOTH_RGB[key]
    if key in PATTERNS:
        return 0xD4D4D4
    if key in FLESH_RGB:
        return FLESH_RGB[key]
    return PAL[biome]["mould2" if key == "vein" else key]


def lod_box(host, pts, G, biome):
    """One flat box round a growth for the horde's far bodies: (host, x0, y0, z0, x1, y1, z1, rgb) in its part's frame."""
    lo, hi = [1e9] * 3, [-1e9] * 3
    counts = {}
    for p, m in pts.items():
        counts[m] = counts.get(m, 0) + 1
        for c in range(8):
            q = G @ np.array([p[0] + (c & 1), p[1] + ((c >> 1) & 1), p[2] + ((c >> 2) & 1), 1.0])
            for i in range(3):
                lo[i] = min(lo[i], q[i]); hi[i] = max(hi[i], q[i])
    main = max(counts, key=lambda k: (counts[k], k != "gill" and k != "fibre2"))
    return [host] + [round(v, 2) for v in lo + hi] + [key_rgb(main, biome)]


def _h(*parts):
    """A seed that stays the same from run to run (str hashes don't)."""
    import zlib
    return zlib.crc32("/".join(map(str, parts)).encode())


def rgb(h):
    return (h >> 16) & 255, (h >> 8) & 255, h & 255


def _noise(seed, w, h, cell):
    r = random.Random(seed)
    gw, gh = w // cell + 2, h // cell + 2
    g = [[r.random() for _ in range(gw)] for _ in range(gh)]

    def at(x, y):
        fx, fy = x / cell, y / cell
        x0, y0 = int(fx), int(fy)
        tx, ty = fx - x0, fy - y0
        tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
        a = g[y0 % gh][x0 % gw] * (1 - tx) + g[y0 % gh][(x0 + 1) % gw] * tx
        b = g[(y0 + 1) % gh][x0 % gw] * (1 - tx) + g[(y0 + 1) % gh][(x0 + 1) % gw] * tx
        return a * (1 - ty) + b * ty
    return at


def _clamp(v):
    return max(0, min(255, int(v)))


def _shade(c, f):
    return tuple(_clamp(v * f) for v in c)


def _mix(a, b, t):
    return tuple(_clamp(a[i] + (b[i] - a[i]) * t) for i in range(3))


def paint(img):
    """Paints the infected materials into the atlas (only their own regions are touched)."""
    px = img.load()

    def fill(name, fn):
        x0, y0, w, h = REGIONS[name]
        for y in range(h):
            for x in range(w):
                px[x0 + x, y0 + y] = tuple(fn(x, y)) + (255,)

    # Skins: neutral light flesh with mould in clumps (more each stage); the tint colours it per biome.
    for st in (1, 2, 3):
        n, n2 = _noise(10 + st, 64, 64, 6), _noise(20 + st, 64, 64, 2)
        r = random.Random(30 + st)
        seeds = [(r.randrange(64), r.randrange(64), r.uniform(2.5, 4 + st)) for _ in range({1: 5, 2: 11, 3: 20}[st])]

        def skin(x, y, n=n, n2=n2, seeds=seeds, st=st, r=r):
            base = _shade((200, 198, 190), 0.92 + 0.12 * n(x, y) + 0.05 * n2(x, y))
            near = min(math.hypot(min(abs(x - sx), 64 - abs(x - sx)), min(abs(y - sy), 64 - abs(y - sy))) / sr for sx, sy, sr in seeds)
            if near < 1:
                c = (236, 236, 222) if near < 0.55 else (150, 156, 132)
                return _mix(base, c, 0.75 if r.random() < 0.85 else 0.4)
            if near < 1.35 and r.random() < 0.3:
                return _mix(base, (150, 156, 132), 0.5)
            return base
        fill(f"skin_infected_{st}", skin)

    def cloth(name, base, weave=0.07, stain=0.25):
        n, n2 = _noise(_h(name) & 0xffff, 32, 32, 5), _noise((_h(name) >> 8) & 0xffff, 32, 32, 2)
        c = rgb(base)

        def f(x, y):
            v = _shade(c, 0.86 + 0.18 * n(x, y) + weave * (((x + y) % 3 == 0) - 0.3) + 0.05 * n2(x, y))
            if n(x * 0.7 + 9, y * 0.7 + 4) > 0.78:   # grime
                v = _mix(v, (60, 52, 40), stain)
            return v
        fill("inf_" + name, f)

    for name in CLOTH:
        cloth(name, CLOTH_RGB[name], weave=0.0 if name in ("helmet", "dye_hair", "eye_cloud", "dye_shoe", "metal", "mask") else 0.07)

    # Patterned cloth: light and dark of the same grey, so the slot's tint gives the colour and its darker shade.
    for name in PATTERNS:
        n, n2 = _noise(_h(name) & 0xffff, 32, 32, 5), _noise((_h(name) >> 8) & 0xffff, 32, 32, 3)

        def pat(x, y, name=name, n=n, n2=n2):
            if name.endswith("camo"):
                dark = n2(x, y) > 0.55 or (n(x * 1.3 + 7, y * 1.3) > 0.68)
            elif name.endswith("stripes"):
                dark = x % 6 < 2
            else:
                dark = (x + y) % 8 < 2
            v = _shade(rgb(0xB8B8B8 if dark else 0xEEEEEE), 0.88 + 0.16 * n(x, y) + 0.05 * (((x + y) % 3 == 0) - 0.3))
            return v
        fill("inf_" + name, pat)

    # Wound cap and rim.
    cap = {(1, 1): (226, 214, 190), (2, 1): (214, 202, 178), (1, 2): (204, 192, 168), (2, 2): (190, 178, 156)}
    x0, y0, _, _ = REGIONS["inf_wound_cap"]
    for j in range(4):
        for i in range(4):
            c = cap.get((i, j))
            if c is None:
                c = (122, 30, 30) if (i + j) % 3 else (150, 44, 40)
            px[x0 + i, y0 + j] = c + (255,)
    x0, y0, _, _ = REGIONS["inf_wound_rim"]
    for j in range(2):
        for i in range(2):
            px[x0 + i, y0 + j] = ((58, 14, 16) if (i + j) % 2 else (44, 10, 12)) + (255,)

    # Mould tiles: the 16 px crop of each film level whose cover is nearest the level's own (alpha kept).
    from PIL import Image as _Image
    film = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "relicforge",
                        "textures", "block", "bloom", "film_field")
    for biome in BIOMES:
        for lv in range(MOULD_LEVELS):
            a = _Image.open(os.path.join(film, f"{biome}_{lv}.png")).convert("RGBA")
            ap = a.load()
            cover = sum(ap[x, y][3] > 128 for y in range(a.size[1]) for x in range(a.size[0])) / (a.size[0] * a.size[1])
            best, bd = (0, 0), 9.0
            for cy in range(0, a.size[1] - 16, 16):
                for cx in range(0, a.size[0] - 16, 16):
                    c = sum(ap[cx + i, cy + j][3] > 128 for j in range(16) for i in range(16)) / 256
                    if abs(c - cover) < bd:
                        best, bd = (cx, cy), abs(c - cover)
            x0, y0, _, _ = REGIONS[f"inf_film_{biome}_{lv}"]
            for j in range(16):
                for i in range(16):
                    r, g, bb, al = ap[best[0] + i, best[1] + j]
                    px[x0 + i, y0 + j] = (r, g, bb, 255) if al > 128 else (0, 0, 0, 0)

    for biome in BIOMES:
        P = {k: rgb(v) for k, v in PAL[biome].items()}
        for name in FUNGUS:
            c = P[name]
            n, n2 = _noise(_h(biome, name) & 0xffff, 32, 32, 4), _noise(_h(name, biome) & 0xffff, 32, 32, 2)

            def f(x, y, c=c, n=n, n2=n2, name=name):
                v = _shade(c, 0.84 + 0.22 * n(x, y) + 0.06 * n2(x, y))
                if name in ("cap", "cap2", "plate", "plate2") and y % 4 == 0:       # growth rings / plate seams
                    v = _shade(v, 0.82)
                if name == "gill" and x % 2 == 0:                                   # gill lamellae
                    v = _shade(v, 0.86)
                if name in ("cap", "cap2") and n2(x + 7, y + 3) > 0.86:             # pale flecks
                    v = _mix(v, P["spot"], 0.6)
                if name == "sac" and n2(x * 1.3, y * 1.3) > 0.8:                    # veins
                    v = _mix(v, P["mould2"], 0.5)
                return v
            fill(f"inf_{name}_{biome}", f)
    return img


# ---------------------------------------------------------------------------------------------------------------------
# matrices (same conventions as Mat4: rotate = Z, then Y, then X)

def T(x, y, z):
    m = np.eye(4); m[:3, 3] = (x, y, z); return m


def Rx(d):
    a = math.radians(d); c, s = math.cos(a), math.sin(a); m = np.eye(4); m[1, 1] = c; m[1, 2] = -s; m[2, 1] = s; m[2, 2] = c; return m


def Ry(d):
    a = math.radians(d); c, s = math.cos(a), math.sin(a); m = np.eye(4); m[0, 0] = c; m[0, 2] = s; m[2, 0] = -s; m[2, 2] = c; return m


def Rz(d):
    a = math.radians(d); c, s = math.cos(a), math.sin(a); m = np.eye(4); m[0, 0] = c; m[0, 1] = -s; m[1, 0] = s; m[1, 1] = c; return m


def euler(m):
    """Mat4.euler: X, Y, Z degrees so that rotate(x, y, z) gives m back."""
    sy = max(-1.0, min(1.0, -m[2, 0]))
    y = math.asin(sy)
    if abs(sy) < 0.999999:
        x = math.atan2(m[2, 1], m[2, 2]); z = math.atan2(m[1, 0], m[0, 0])
    else:
        x = 0.0; z = math.atan2(-m[0, 1], m[1, 1])
    return [round(math.degrees(v), 3) for v in (x, y, z)]


# mockup box -> Facsimile part frame
C_BODY = T(0, 0, 0) @ T(4, 0, 2) @ Ry(180)          # torso root (hips centre)
C_HEAD = T(4, 0, 4) @ Ry(180)                       # head bone (neck socket)
C_ARM = Ry(180) @ T(-2, -10, -2)                    # arm socket (shoulder pivot); lower bone pivot at y -5
C_LEG = Ry(180) @ T(-2, -12, -2)                    # leg socket (hip)


# ---------------------------------------------------------------------------------------------------------------------
# voxels -> cubes

def greedy(vox):
    """{(x, y, z): mat} -> [(from, to, mat)] boxes that exactly cover it, as few as a greedy sweep finds."""
    left = dict(vox)
    out = []
    for p in sorted(vox, key=lambda q: (q[1], q[2], q[0])):
        if p not in left:
            continue
        m = left[p]
        x0, y0, z0 = p
        x1 = x0
        while (x1 + 1, y0, z0) in left and left[(x1 + 1, y0, z0)] == m:
            x1 += 1
        z1 = z0
        while all((x, y0, z1 + 1) in left and left[(x, y0, z1 + 1)] == m for x in range(x0, x1 + 1)):
            z1 += 1
        y1 = y0
        while all((x, y1 + 1, z) in left and left[(x, y1 + 1, z)] == m for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)):
            y1 += 1
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    del left[(x, y, z)]
        out.append(((x0, y0, z0), (x1 + 1, y1 + 1, z1 + 1), m))
    return out


def cube(fr, to, mat):
    return {"from": [round(v, 3) for v in fr], "to": [round(v, 3) for v in to], "mat": mat}


# The Dweller's head (Jams 2026-12-17, v2 approved): G = jaw forced open, feelers from the throat, the city film's
# particulate mould (tools/dweller_heads.py). The other letters are the rejected mockups, kept to compare against.
DWELLER_OPT = os.environ.get("DWELLER_OPT", "G")
# Horde round 2 R6 (2026-12-19): bodies for the baked crowd. Growths are coarsened to 2 px forms (chunky), speckle and
# veins move to the textures and the mould pass (core/infected/BloomMould), and 1 px strips go.
R6 = W.R6


def chunky(pts, cell=2, need=2):
    """A growth's voxels coarsened to cell-px blocks: a block is kept when at least need voxels of it were filled, in the
    commonest material among them. Thin things come out cell px thick; nothing finer than a cell survives."""
    if not R6 or not pts:
        return pts
    cells = {}
    for (x, y, z), m in pts.items():
        k = (math.floor(x / cell), math.floor(y / cell), math.floor(z / cell))
        cells.setdefault(k, []).append(m)
    out = {}
    for (cx, cy, cz), ms in cells.items():
        if len(ms) < need:
            continue
        m = max(set(ms), key=lambda q: (ms.count(q), q != "gill"))
        for dx in range(cell):
            for dy in range(cell):
                for dz in range(cell):
                    out[(cx * cell + dx, cy * cell + dy, cz * cell + dz)] = m
    return out


def mat_of(key, biome):
    if key in ("dark", "muscle", "gum", "teeth", "bone", "pustule", "membrane"):
        return key
    if key == "skin":
        return "skin"
    if key in CLOTH or key in PATTERNS:
        return "inf_" + key
    if key == "vein":
        key = "mould2"
    return f"inf_{key}_{biome}"


def vox_bone(name, vox, G, biome, role="rooted", parent=None, origin=None):
    """A bone for a voxel group placed by G (group -> part frame); origin: the parent's pivot in the part frame."""
    if origin is not None:
        G = T(*(-np.asarray(origin))) @ G
    cubes = [cube(a, b, mat_of(m, biome)) for a, b, m in greedy(vox)]
    b = {"name": name}
    if parent:
        b["parent"] = parent
    b["pivot"] = [round(float(v), 3) for v in G[:3, 3]]
    r = euler(G)
    if any(abs(v) > 1e-3 for v in r):
        b["rot"] = r
    b["role"] = role
    b["cubes"] = cubes
    return b


# ---------------------------------------------------------------------------------------------------------------------
# growth shapes (ported from the mockup scripts; colours are material keys)

def shelf_pts(w, d, layers, top="cap", under="gill"):
    pts = {}
    for L in range(layers):
        for i in range(L, w - L):
            for k in range(d - L):
                pts[(i, -L, k)] = under if L else top
    return pts


def cap_pts(r, top, under, spots, rng, thick=2):
    pts = {}
    for x in range(-r, r + 1):
        for z in range(-r, r + 1):
            dd = x * x + z * z
            if dd <= r * r + r * 0.6:
                pts[(x, 0, z)] = under
                if dd <= (r - 0.5) ** 2 + 1:
                    pts[(x, 1, z)] = spots if (spots and rng.random() < 0.12 and not R6) else top
                if thick > 2 and dd <= (r - 1.5) ** 2:
                    pts[(x, 2, z)] = top
    return pts


def blob_pts(rx, ry, rz, c, vein, rng):
    pts = {}
    for x in range(-rx, rx + 1):
        for y in range(-ry, ry + 1):
            for z in range(-rz, rz + 1):
                if (x / (rx + .5)) ** 2 + (y / (ry + .5)) ** 2 + (z / (rz + .5)) ** 2 <= 1:
                    pts[(x, y, z)] = vein if (rng.random() < 0.09 and not R6) else c
    return pts


def stalk_pts(h, w, c1="plate", c2="plate2"):
    return {(x, y, z): (c1 if (y // 2) % 2 else c2) for y in range(h) for x in range(w) for z in range(w)}


def strand_pts(n, c, rng, maxlen=6, spread=8):
    pts = {}
    for _ in range(n):
        x = rng.randrange(spread); z = rng.choice([0, 1])
        for y in range(rng.randint(2, maxlen)):
            pts[(x, -y, z)] = c
    return pts


def plate_pts(w, h, d, c="plate", edge="plate2"):
    return {(x, y, z): (edge if (x in (0, w - 1) or y in (0, h - 1)) and z == d - 1 else c)
            for x in range(w) for y in range(h) for z in range(d)}


def line_pts(a, b, c, w=1, c2=None, seg=3):
    a = np.array(a, float); b = np.array(b, float)
    n = int(max(abs(b - a))) + 1
    pts = {}
    for i in range(n + 1):
        p = a + (b - a) * i / max(n, 1)
        for dx in range(w):
            for dz in range(w):
                pts[(int(round(p[0])) + dx, int(round(p[1])), int(round(p[2])) + dz)] = (c2 if c2 and (i // seg) % 2 else c)
    return pts


def ring_tube(length, r, c="plate", ring="plate2"):
    pts = {}
    for y in range(length):
        rr = r + (1 if y % 4 == 0 else 0)
        for x in range(-rr, rr + 1):
            for z in range(-rr, rr + 1):
                if x * x + z * z <= rr * rr + 0.5:
                    hole = y == length - 1 and x * x + z * z <= (rr - 1) ** 2
                    pts[(x, -y, z)] = "dark" if hole else (ring if y % 4 == 0 else c)
    return pts


def boxes_pts(boxes):
    pts = {}
    for (x0, y0, z0, w, h, d, ck) in boxes:
        for x in range(w):
            for y in range(h):
                for z in range(d):
                    pts[(x0 + x, y0 + y, z0 + z)] = ck
    return pts


# ---------------------------------------------------------------------------------------------------------------------
# the strains: each returns [(host, G, pts, role)] in mockup box frames (host: body, head, arm, leg)

class Grow:
    def __init__(self):
        self.items = []

    def add(self, host, pts, local=(0, 0, 0), R=None, role="rooted"):
        G = T(*local) @ (R if R is not None else np.eye(4))
        self.items.append((host, G, pts, role))
        return G


# The plans' leans (mockup pose lean, degrees forward), so growths that must stand upright can counter them.
LEAN = {1: 6, 2: 18, 3: 30}


def dweller(st, rng):
    g = Grow()
    if st == 1:
        g.add("body", shelf_pts(3, 2, 2, "cap2", "gill"), (7, 9, 1))
    if st == 2:
        g.add("head", shelf_pts(4, 3, 2, "cap", "gill"), (6, 5, 2))
        g.add("head", shelf_pts(3, 3, 2, "cap2", "gill"), (7, 2, 3))
        g.add("body", shelf_pts(4, 3, 2, "cap", "gill"), (6, 10, 0))
        # drool from the mouth: held still (as "sway" it swung free of the face, Jams 2026-12-16)
        g.add("head", strand_pts(5, "fibre", rng, 5, 5), (1.5, 0, 7), role="rooted")
    if st == 3:
        g.add("head", cap_pts(8, "cap", "gill", "spot", rng, 3), (4, 8, 4))
        skirt = {}
        for x in range(-8, 9):
            for z in range(-8, 9):
                if 6.2 ** 2 < x * x + z * z <= 8.6 ** 2:
                    for y in range(1, 3 + (abs(x + z) % 2)):
                        skirt[(x, -y, z)] = "cap" if y == 1 else "cap2"
        g.add("head", skirt, (4, 8, 4))
        # (held still with the cap: swaying, they swung loose of its rim, Jams 2026-12-16)
        g.add("head", strand_pts(14, "strand", rng, 10, 15), (-3, 7, -3))
        g.add("head", strand_pts(10, "fibre", rng, 7, 15), (-3, 7, 10))
        side = {(0, -y, z): "strand" for z in range(-3, 11, 2) for y in range(0, 4 + (z % 3) * 2)}
        g.add("head", dict(side), (-4, 7, 0))
        g.add("head", dict(side), (12, 7, 0))
        g.add("body", shelf_pts(4, 3, 2, "cap2", "gill"), (-2, 6, 0))
    return g


def ward(st, rng):
    g = Grow()
    if st == 1:
        g.add("body", blob_pts(2, 2, 2, "sac", "vein", rng), (5, 11, 0))
    if st == 2:
        g.add("body", blob_pts(3, 3, 3, "sac", "vein", rng), (3, 9, -2))
        g.add("body", blob_pts(2, 2, 2, "sac", "vein", rng), (6.5, 11, -1))
        g.add("body", blob_pts(2, 2, 2, "sac", "vein", rng), (1, 5, -1.5))
    if st == 3:
        g.add("body", blob_pts(6, 6, 5, "sac", "vein", rng), (4, 9, -5))
        g.add("body", blob_pts(4, 4, 4, "sac", "vein", rng), (8, 14, -3))
        g.add("body", blob_pts(3, 3, 3, "sac", "vein", rng), (-1, 13, -3))
        g.add("head", blob_pts(2, 2, 2, "sac", "vein", rng), (1, 2, 4))
    return g


def stack(st, rng):
    g = Grow()
    up = Rx(-LEAN[st] - 12)

    def stk(host, at, h, w=2, capr=2, tilt=0):
        R = (up @ Rz(tilt)) if host == "body" else np.eye(4)
        g.add(host, stalk_pts(h, w), at, R)
        g.add(host, cap_pts(capr, "cap2", "gill", "spot", rng), at, R @ T(w / 2 - 0.5, h, w / 2 - 0.5))
    if st == 1:
        stk("body", (6, 11, 0), 3, 1, 1)
    if st == 2:
        stk("body", (1, 8, -1), 9, 2, 2, 8)
        stk("body", (5, 6, -1), 6, 2, 1, -12)
    if st == 3:
        stk("body", (0, 8, -1.5), 12, 3, 2, 14)
        stk("body", (2.5, 10, -1.5), 18, 3, 3)
        stk("body", (5, 7, -1.5), 10, 3, 2, -16)
        stk("body", (3, 3, -1), 6, 2, 1, 30)
        stk("head", (5, 7, 3), 5, 1, 1)
    return g


def helmet(g):
    """A helmet that sits over the whole head (head box 8x8x8 at the origin): brim, walls and crown all outside it (the
    old shallow dome let the head's top show through, Jams 2026-12-16)."""
    h = {}
    for x in range(-2, 10):
        for z in range(-2, 10):
            if not (0 <= x <= 7 and 0 <= z <= 7):
                h[(x, 6, z)] = "helmet"                       # brim
            if -1 <= x <= 8 and -1 <= z <= 8:
                if not (0 <= x <= 7 and 0 <= z <= 7):
                    h[(x, 7, z)] = "helmet"                   # wall
                h[(x, 8, z)] = "helmet"                       # crown
                if 0 <= x <= 7 and 0 <= z <= 7:
                    h[(x, 9, z)] = "helmet"                   # dome
    g.add("head", h)


def bulwark(st, rng):
    g = Grow()
    helmet(g)
    rx, ry, rz, cy = {1: (3, 3, 2, 9), 2: (6, 7, 3, 8), 3: (9, 11, 6, 9)}[st]
    shell = {}
    for x in range(-rx, rx + 1):
        for y in range(-ry, ry + 1):
            for z in range(-rz, 1):
                e = (x / (rx + .5)) ** 2 + (y / (ry + .5)) ** 2 + (z / (rz + .5)) ** 2
                if 0.45 < e <= 1:
                    shell[(x, y, z)] = "gill" if y <= -ry + 1 else ("plate2" if (y + ry) % 3 == 0 else "plate")
    g.add("body", shell, (4, cy, -2.5))
    return g


def quill(st, rng):
    g = Grow()
    helmet(g)
    if st >= 2:
        for i in range(5 if st == 2 else 7):
            g.add("body", blob_pts(1, 1, 1, "sac", "vein", rng), (1 + i * 1.2, 11 - i * 1.6, 4.5))
    if st == 3:
        for i in range(3):
            for j in range(2):
                g.add("body", blob_pts(2, 2, 2, "sac", "vein", rng), (1.5 + i * 2.6, 6 + j * 4, -2))
        for i in range(4):
            g.add("body", line_pts((0, 0, 0), (rng.uniform(-2, 2), 5, rng.uniform(-2, 0)), "fibre", 1), (rng.choice([0, 7]), 11, 1 + i % 3))
    return g


def blind_head(st, biome, rng):
    """The Blind strain's head: the voxel skull with what the fungus took removed and the bloom grown in its place."""
    g = Grow()
    if st == 1:
        gone = lambda p: p[0] >= 5 and p[1] >= 3 and p[2] >= 3
    elif st == 2:
        gone = lambda p: p[1] >= 4 and (p[0] >= 3 or p[2] >= 5)
    else:
        gone = lambda p: p[1] >= 3
    x0, x1, z0, z1, ybase, hmax = {1: (4, 9, 3, 9, 3, 7), 2: (0, 9, 2, 9, 4, 9), 3: (-2, 10, -1, 10, 3, 13)}[st]
    crag = {}
    for x in range(x0, x1):
        for z in range(z0, z1):
            cx, cz = (x0 + x1) / 2, (z0 + z1) / 2
            dd = ((x - cx) / ((x1 - x0) / 2)) ** 2 + ((z - cz) / ((z1 - z0) / 2)) ** 2
            if dd > 1.15: continue
            h = int(hmax * (1 - dd * 0.55)) + rng.randint(-2, 1)
            if st == 1 and not gone((min(max(x, 0), 7), 7, min(max(z, 0), 7))): h = min(h, 5)
            for y in range(ybase, ybase + max(h, 1)):
                band = (y + (x * 7 + z * 3) % 3) % 4
                crag[(x, y, z)] = "dark" if (band == 0 and rng.random() < 0.5) else ("mould" if band % 2 else "mould2")
    g.add("head", crag)
    n = {1: 4, 2: 9, 3: 16}[st]
    cx, cz = (x0 + x1) / 2, (z0 + z1) / 2
    for k in range(n):
        ang = (k * 137.5 + rng.uniform(-20, 20)) % 360
        y = ybase + 1 + (k * 2.3) % max(hmax - 1, 2)
        rr = ((x1 - x0) / 2) * (1.0 - 0.45 * (y - ybase) / hmax)
        if st == 1 and not (0 <= ang <= 140): ang = 30 + ang % 110
        px_, pz_ = cx + math.cos(math.radians(ang)) * rr, cz + math.sin(math.radians(ang)) * rr
        w = rng.randint(3, 4 + st); d = rng.randint(2, 2 + st // 2 + 1)
        g.add("head", shelf_pts(w, d, 2 if st < 3 else rng.choice([2, 3]), "cap" if k % 3 else "cap2", "gill"),
              (px_, y, pz_), Ry(-ang + 90) @ Rx(rng.uniform(-8, 12)) @ T(-w / 2, 0, -0.5))
    if st >= 2:
        g.add("head", shelf_pts(5 + st, 4 + st // 2, 3, "cap", "gill"), (cx, ybase + hmax - 1, cz),
              Ry(rng.uniform(0, 90)) @ T(-(5 + st) / 2, 0, -(4 + st // 2) / 2))
    return gone, g


def blind(st, rng):
    g = Grow()
    if st >= 2:
        g.add("body", boxes_pts([(3, 12, 0, 5, 2, 4, "mould2"), (5, 14, 1, 3, 1, 2, "mould")]))
        g.add("body", shelf_pts(3, 3, 2, "cap2", "gill"), (6, 14.5, -0.5), Rx(-70) @ T(-1.5, 0, -1.5))
    return g


STRAINS = {"dweller": dweller, "ward": ward, "stack": stack, "bulwark": bulwark, "quill": quill, "blind": blind}


# ---------------------------------------------------------------------------------------------------------------------
# the person underneath (mockup box frames, voxel per pixel)

def head_vox(cloud=False):
    """The 8x8x8 head in mockup frame (front z = 7): skin, hair, eyes, a slack mouth."""
    v = {}
    for x in range(8):
        for y in range(8):
            for z in range(8):
                m = "skin"
                if y == 7 or (z == 0 and y >= 5) or ((x in (0, 7)) and y >= 6 and z <= 5):
                    m = "dye_hair"
                if z == 7:
                    if y == 4 and x in (1, 2, 5, 6):
                        m = "eye_cloud" if cloud else "dark"
                    if y == 1 and 2 <= x <= 5:
                        m = "dark"
                v[(x, y, z)] = m
    return v


def split_rows(vox, rows):
    return {p: m for p, m in vox.items() if rows[0] <= p[1] < rows[1]}


def bands(rows, mat, pad=0.15, w=4):
    """Rings (cubes a hair outside the limb on every side) at the given mockup rows, in the part frame later."""
    return [(r, mat, pad) for r in rows]


# ---------------------------------------------------------------------------------------------------------------------
# writing parts

PARTS = []


def part(slot, pid, **kw):
    p = {"weight": 0}
    for key in ("provides", "requires_any", "excludes", "attach", "stats", "affinity", "plan", "skin", "attacks", "mode"):
        if kw.get(key):
            p[key] = kw[key]
    if "bones" in kw:
        p["bones"] = kw["bones"]
    if "sockets" in kw:
        p["sockets"] = kw["sockets"]
    PARTS.append((slot, pid, p))


def sock(bone_name, pos, rot=(0, 0, 0)):
    return {"bone": bone_name, "pos": [round(v, 3) for v in pos], "rot": [round(v, 3) for v in rot]}


def declip(pts, G, solid_boxes):
    """Drops voxels whose centre (placed by G) falls inside any of the boxes ((lo), (hi)) in the same frame."""
    out = {}
    for p, m in pts.items():
        c = G @ np.array([p[0] + .5, p[1] + .5, p[2] + .5, 1.0])
        if any(all(lo[i] - 0.1 < c[i] < hi[i] + 0.1 for i in range(3)) for lo, hi in solid_boxes):
            continue
        out[p] = m
    return out


BODY_BOX = ((0, 0, 0), (8, 12, 4))
HEAD_BOX = ((0, 0, 0), (8, 8, 8))
ARM_BOX = ((0, 0, 0), (4, 12, 4))


def place_boxes(vox, G, minus=(0, 0, 0), biome="_"):
    """Voxels placed by G (a quarter-turn rotation and a move) as axis-aligned cubes, less the bone's pivot."""
    out = []
    for a, b, m in greedy(vox):
        p0 = G @ np.array([*a, 1.0]); p1 = G @ np.array([*b, 1.0])
        lo = [min(p0[i], p1[i]) - minus[i] for i in range(3)]
        hi = [max(p0[i], p1[i]) - minus[i] for i in range(3)]
        out.append(cube(lo, hi, mat_of(m, biome)))
    return out


def build_torso(o):
    v = W.torso_vox(o)
    pelvis = {"name": "pelvis", "pivot": [0, 0, 0], "role": "torso", "cubes": place_boxes(split_rows(v, (0, 3)), C_BODY)}
    chest = {"name": "chest", "parent": "pelvis", "pivot": [0, 3, 0], "role": "torso",
             "cubes": place_boxes(split_rows(v, (3, 12)), C_BODY, (0, 3, 0))}
    sockets = {
        "neck": sock("chest", (0, 9, 0)),
        "shoulder_l": sock("chest", (-6, 7, 0)), "shoulder_r": sock("chest", (6, 7, 0)),
        "hip_l": sock("pelvis", (-2, 0, 0)), "hip_r": sock("pelvis", (2, 0, 0)),
        "back": sock("chest", (0, 5, 2), (90, 0, 0)), "chest": sock("chest", (0, 5, -2), (-90, 0, 0)),
        "side_l": sock("chest", (-4, 4, 0), (0, 0, 90)), "side_r": sock("chest", (4, 4, 0), (0, 0, -90)),
        "tail": sock("pelvis", (0, 0, 0)),
        "nape": sock("chest", (0, 8, 2), (90, 0, 0)),
    }
    # growth sockets sit at the torso root, so a growth written in the root frame lands where the mockup had it
    for i in range(TORSO_SOCKETS):
        sockets[f"inf_t{i}"] = sock("chest", (0, -3, 0))
    part("torso", f"inf_torso_{o['id']}", provides=["infected", "torso:plain"], bones=[pelvis, chest], sockets=sockets)


TORSO_SOCKETS, HEAD_SOCKETS = 24, 12   # (a growth with no socket left would be dropped from the body)


def build_head(pid, vox, extra=(), biome="_"):
    # One bone, jaw and all: a working jaw hinged the whole lower head away from the rest (Jams 2026-12-16: the heads
    # looked detached), so the mouth stays shut and the head moves as one.
    bones = [{"name": "head", "pivot": [0, 0, 0], "role": "head", "cubes": place_boxes(vox, C_HEAD, biome=biome)}]
    for k, (G, pts, role) in enumerate(extra):
        bones.append(vox_bone(f"bloom{k}", pts, C_HEAD @ G, biome, role=role, parent="head"))
    sockets = {"crown": sock("head", (0, 8, 0))}
    for i in range(HEAD_SOCKETS):
        sockets[f"inf_h{i}"] = sock("head", (0, 0, 0))
    part("head", pid, provides=["infected"], bones=bones, sockets=sockets)


def limb_bones(vox, C, cuts, roles, names, rigid_end=False, biome="_"):
    """Splits mockup-frame limb voxels into chained bones at mockup rows cuts (top first): [(rows, depth)], depth
    being how far below the socket the bone's pivot is. rigid_end: the end bone's voxels go on the bone before it and
    the end bone is left empty (a wrist joint for the rig to aim, with nothing on it to twist: Jams 2026-12-16, hands
    turned on their own)."""
    bones = []
    prev = 0.0
    for k, ((rows, depth), role, name) in enumerate(zip(cuts, roles, names)):
        b = {"name": name}
        if bones:
            b["parent"] = bones[-1]["name"]
        b["pivot"] = [0, -(depth - prev), 0]
        b["role"] = role
        last = k == len(cuts) - 1
        if rigid_end and last:
            b["cubes"] = []
        elif rigid_end and k == len(cuts) - 2:
            lo = cuts[-1][0][0]
            b["cubes"] = place_boxes(split_rows(vox, (lo, rows[1])), C, (0, -depth, 0), biome)
        else:
            b["cubes"] = place_boxes(split_rows(vox, rows), C, (0, -depth, 0), biome)
        prev = depth
        bones.append(b)
    return bones


ARM_CUTS = [((5, 12), 0), ((1, 5), 5), ((0, 1), 9)]
LEG_CUTS = [((6, 12), 0), ((1, 6), 6), ((0, 1), 11)]


def ring(bone, y0, y1, mat, pad=0.15, half=2.0):
    bone["cubes"].append(cube((-half - pad, y0, -half - pad), (half + pad, y1, half + pad), mat))


def build_arm(cut, variant=None, biome=None, extra=()):
    v = W.arm_vox(cut)
    if variant and variant.startswith("mould"):
        import dweller_heads
        v, tufts = dweller_heads.mould_arm(v, int(variant[5]), variant[6])
        v.update(dweller_heads.tuft_pts(tufts, 9))
    bones = limb_bones(v, C_ARM, ARM_CUTS, ("upper", "lower", "end"), ("upper", "lower", "hand"), rigid_end=True, biome=biome or "_")
    bm = lambda k: mat_of(k, biome) if biome else None
    if variant == "wrapped":
        for b, rows in ((bones[0], ((-4.5, -3.5), (-2, -1))), (bones[1], ((-3.6, -2.6), (-1.6, -0.6)))):
            for y0, y1 in rows:
                ring(b, y0, y1, bm("fibre"))
        bones[1]["cubes"] = [dict(c, mat=bm("fibre2") if c["mat"] == "skin" else c["mat"]) for c in bones[1]["cubes"]]
    # growths on the arm: [(G in mockup arm frame, pts, role)] hung on whichever bone their middle is in
    for k, (G, pts, role) in enumerate(extra):
        Gf = C_ARM @ G
        ys = [(Gf @ np.array([p[0] + .5, p[1] + .5, p[2] + .5, 1.0]))[1] for p in pts]
        mid = sum(ys) / max(1, len(ys))
        host, piv = (bones[0], 0.0) if mid > -5 else (bones[1], 5.0)
        bones.append(vox_bone(f"g{k}", pts, T(0, piv, 0) @ Gf, biome or "_", role=role, parent=host["name"]))
    pid = f"inf_arm_{cut}" + (f"_{variant}" if variant else "") + (f"_{biome}" if biome else "")
    part("arm", pid, provides=["infected"], bones=bones)
    return pid


def build_leg(cut, plated_biome=None):
    v = W.leg_vox(cut)
    bones = limb_bones(v, C_LEG, LEG_CUTS, ("upper", "lower", "end"), ("upper", "lower", "foot"), rigid_end=True)
    if plated_biome:
        for b, rows in ((bones[0], ((-5, -3.5), (-2.5, -1))), (bones[1], ((-4, -2.5),))):
            for y0, y1 in rows:
                ring(b, y0, y1, mat_of("plate", plated_biome))
    pid = f"inf_leg_{cut}" + (f"_plated_{plated_biome}" if plated_biome else "")
    part("leg", pid, provides=["infected"], bones=bones)
    return pid


def arm_extras(strain, st, biome, rng):
    """(variant, [(G, pts, role)]) for the arm a strain grows at a stage, or None for the plain one; per side."""
    out = {}
    if strain == "dweller" and DWELLER_OPT == "G":
        return {} if R6 else {"l": (f"mould{st}l", []), "r": (f"mould{st}r", [])}
    if strain == "dweller" and st >= 2:
        out["l"] = ("wrapped", [])
        if st == 3:
            out["r"] = ("wrapped", [])
    if strain == "ward" and st == 3:
        out["r"] = ("sac", [(T(2, 6, 2), blob_pts(3, 3, 3, "sac", "vein", rng), "rooted")])
    if strain == "stack" and st >= 2:
        h = 3 if st == 2 else 4
        caps = cap_pts(1, "cap2", "gill", "spot", rng)
        out["r" if st == 2 else "l"] = (f"stalk{st}", [(T(1, 9, 1 if st == 3 else 0), stalk_pts(h, 1), "rooted"),
                                                 (T(1, 9 + h, 1 if st == 3 else 0), caps, "rooted")])
        if st == 3:
            out["r"] = ("wrapped", [])
    if strain == "bulwark" and st >= 2:
        club = lambda: {(x, y, z): ("plate2" if (y + x) % 3 == 0 else "plate") for x in range(6) for y in range(6) for z in range(6)}
        out["r"] = ("club", [(T(-1, -5, -1), club(), "rooted")])
        if st == 3:
            out["l"] = ("club", [(T(-1, -5, -1), club(), "rooted")])
    if strain == "quill":
        nq = {1: 3, 2: 5, 3: 8}[st]
        items = []
        for i in range(nq):
            q = line_pts((0, 0, 0), (rng.uniform(-1, 1), 3 + i % 2, rng.uniform(-1.5, 0.5)), "fibre", 1)
            q[(0, 0, 0)] = "fibre2"
            items.append((T(rng.choice([-0.5, 3.5]), 2 + i * 1.2 % 10, 1 + (i % 3)) @ (Rz(90 if i % 2 else -90)), q, "rooted"))
        if st >= 2:
            L = 8 if st == 2 else 15; r = 2 if st == 2 else 3
            items.append((T(2, 2, 2), ring_tube(L, r), "rooted"))
        out["r"] = ("quills" if st == 1 else f"barrel{st}", items)
    if strain == "blind" and st == 3:
        out["r"] = ("wrapped", [])
        out["l"] = ("shelf", [(T(4.6, 6, 2) @ Rz(-85) @ T(-1.5, 0, -1), shelf_pts(3, 2, 2, "cap", "gill"), "rooted")])
    return out


def mould_specks(st, seed):
    """The film mould as 1 px plates a hair off the clothes, blotches breaking into specks (Dweller, option G)."""
    import dweller_heads as D
    cubes = []
    srcs = [(0, 12, 0), (-3, 7, -2), (3, 4, 2)]
    reach = {1: 4, 2: 7, 3: 11}[st]
    for face, (ax, val) in {"n": (2, -2.15), "s": (2, 2.0), "w": (0, -4.15), "e": (0, 4.0)}.items():
        span = range(-2, 2) if ax == 0 else range(-4, 4)
        for u in span:
            for y in range(0, 12):
                p = (val, y, u) if ax == 0 else (u, y, val)
                d = min(math.dist((p[0], y, p[2]), q) for q in srcs)
                v = D._vnoise((u, y, ax), 2.4, seed) * 0.6 + D._hash(u, y, ax, seed) * 0.4 + (1 - d / reach) * 0.9 - 0.55
                if v < 0.4 or (v < 0.5 and D._hash(u, y, ax, seed + 1) < 0.5):
                    continue
                if ax == 0:
                    cubes.append(((val, y, u), (val + 0.15, y + 1, u + 1), "mould2" if v > 0.62 else ("mould" if v > 0.5 else "spot")))
                else:
                    cubes.append(((u, y, val), (u + 1, y + 1, val + 0.15), "mould2" if v > 0.62 else ("mould" if v > 0.5 else "spot")))
    return cubes


def mould_patches(st, rng):
    """Thin plates of mould a hair off the clothes (stage 2 and 3), in the torso root frame."""
    cubes = []
    n = {2: 5, 3: 10}[st]
    for _ in range(n):
        face = rng.choice(("n", "s", "w", "e"))
        w, h = rng.randint(2, 3 + st), rng.randint(2, 2 + st)
        y = rng.uniform(1, 12 - h)
        if face in ("n", "s"):
            x = rng.uniform(-4, 4 - w)
            z = -2.15 if face == "n" else 2.0
            cubes.append(((x, y, z), (x + w, y + h, z + 0.15)))
        else:
            zz = rng.uniform(-2, 2 - min(w, 4))
            x = -4.15 if face == "w" else 4.0
            cubes.append(((x, y, zz), (x + 0.15, y + h, zz + min(w, 4))))
    return cubes


def centres(pts, G):
    """Voxel centres placed by G, as an (n, 3) array."""
    if not pts:
        return np.zeros((0, 3))
    P = np.array([[p[0] + .5, p[1] + .5, p[2] + .5, 1.0] for p in pts])
    return (G @ P.T).T[:, :3]


def touches(a, b, gap=0.9):
    """Whether any voxel centre of a lies within gap (each axis) of one of b's: they would clip or touch."""
    if len(a) == 0 or len(b) == 0:
        return False
    for i in range(0, len(a), 256):
        d = np.abs(a[i:i + 256, None, :] - b[None, :, :]).max(axis=2)
        if (d < gap).any():
            return True
    return False


WEAR_FRAMES = {}


def build_wear():
    """Hair volume, hats, glasses, a mask, a bag, a badge, dog tags: growth-like parts BloomDress picks from the seed and
    BloomBodies hangs on the next free socket (they take no hits: BloomGrowths.breakable)."""
    for name, (host, pts) in W.WEAR.items():
        C = C_HEAD if host == "head" else C_BODY
        sockets = [f"inf_h{i}" for i in range(HEAD_SOCKETS)] if host == "head" else [f"inf_t{i}" for i in range(TORSO_SOCKETS)]
        part("growth", f"inf_wear_{name}", provides=["infected"], attach=sockets, bones=[vox_bone("g", pts, C, "_", role="rooted")])
        WEAR_FRAMES[name] = (host, centres(pts, C))


def build_all():
    rng = random.Random(9031)
    for o in W.OUTFITS:
        build_torso(o)
    for cut in W.ARM_CUTS:
        build_arm(cut)
    for cut in W.LEG_CUTS:
        build_leg(cut)
        for biome in BIOMES:
            build_leg(cut, biome)
    build_head("inf_head", head_vox(False))
    build_head("inf_head_cloud", head_vox(True))
    # The plain Bloomed head (Jams 2026-12-19: plain zombies under the mould): one box, hair on top and back by face;
    # eyes and mouth are decals the mould pass lays on (core/infected/BloomMould), so the crowd mesh stays one box.
    part("head", "inf_head_plain", provides=["infected"],
         bones=[{"name": "head", "pivot": [0, 0, 0], "role": "head",
                 "cubes": [{"from": [-4.0, 0.0, -4.0], "to": [4.0, 8.0, 4.0], "mat": "skin",
                            "faces": {"up": "inf_dye_hair", "south": "inf_dye_hair"}}]}],
         sockets=dict({"crown": sock("head", (0, 8, 0))}, **{f"inf_h{i}": sock("head", (0, 0, 0)) for i in range(HEAD_SOCKETS)}))
    build_wear()
    # plans: lean forward a little more each stage; arms reach out ahead (Facsimile front is -Z: +X turns raise them)
    for name, pitch, arms in (("1", 6, 70), ("2", 18, 50), ("3", 30, 35), ("low", 42, 20)):
        part("plan", f"inf_plan_{name}", provides=["family:biped", "infected"],
             plan={"pitch": pitch, "family": "biped",
                   "limbs": {"shoulder": {"kind": "arm", "upright": True, "rot": [arms, 0, 0]},
                             "hip": {"kind": "leg", "upright": True}}})
    for st in (1, 2, 3):
        for biome in BIOMES:
            part("skin", f"inf_skin_{st}_{biome}", skin={"material": f"skin_infected_{st}", "tints": [SKIN_TINT[biome]]})
    # The old Fruiting Dweller's cap and skirt, kept for the Metamorph's Bloom Crown shape (core/shape/Shape) after the
    # Dweller's head was redrawn (2026-12-17).
    crown_rng = random.Random(_h("dweller", 3))
    crown = {}
    for x in range(-8, 9):
        for z in range(-8, 9):
            if 6.2 ** 2 < x * x + z * z <= 8.6 ** 2:
                for y in range(1, 3 + (abs(x + z) % 2)):
                    crown[(x, -y, z)] = "cap" if y == 1 else "cap2"
    for gid, pts in (("inf_crown_cap", cap_pts(8, "cap", "gill", "spot", crown_rng, 3)), ("inf_crown_skirt", crown)):
        part("growth", gid, provides=["infected"], attach=["inf_h0"],
             bones=[vox_bone("g", declip(pts, T(4, 8, 4), [HEAD_BOX]), C_HEAD @ T(4, 8, 4), "overgrown")])
    manifest = {}
    for strain, fn in STRAINS.items():
        for st in (1, 2, 3):
            for biome in BIOMES:
                r = random.Random(_h(strain, st))   # same shapes in both biomes
                key = f"{strain}{st}_{biome}"
                entry = {"stage": st, "growths": [], "head": "inf_head" if st == 1 else "inf_head_cloud"}
                grown = {"head": [], "body": []}
                if strain == "blind":
                    gone, hg = blind_head(st, biome, random.Random(800 + st))
                    # What the fungus took is fungus now, not a hole: from behind or below the bloom didn't cover
                    # it all, and the head showed missing chunks (Jams 2026-12-16).
                    hv = {p: (m if not gone(p) else ("mould2" if ((p[0] // 2 + p[1] // 2 + p[2] // 2) % 2 if R6 else (p[0] + p[1] * 2 + p[2]) % 3) else "mould")) for p, m in head_vox(st == 1).items()}
                    extra = [(G, declip(chunky(pts), G, [HEAD_BOX]), role) for host, G, pts, role in hg.items]
                    big = {}
                    for G, pts, role in extra:
                        big.update({tuple(np.round((G @ np.array([*p, 1.0]))[:3]).astype(int)): m for p, m in pts.items()})
                    if big:
                        entry.setdefault("lod", []).append(lod_box(1, big, C_HEAD, biome))
                    pid = f"inf_head_blind{st}_{biome}"
                    build_head(pid, hv, extra, biome)
                    entry["head"] = pid
                if strain == "dweller" and DWELLER_OPT:
                    import dweller_heads
                    rp, hg = dweller_heads.OPTIONS[DWELLER_OPT](st, random.Random(900 + st))
                    hv = rp(head_vox(st == 1))
                    if DWELLER_OPT == "G":
                        # Off the head's own voxels (its mouth is a cavity now, so not the whole head box).
                        def off_head(pts, G):
                            out = {}
                            for p, m in pts.items():
                                c = G @ np.array([p[0] + .5, p[1] + .5, p[2] + .5, 1.0])
                                if tuple(int(math.floor(v)) for v in c[:3]) not in hv:
                                    out[p] = m
                            return out
                        extra = [(G, off_head(chunky(pts) if pts is not rp.jaw else pts, G), role) for G, pts, role in dweller_heads.gape_items(st, rp)]
                    else:
                        extra = [(G, declip(pts, G, [HEAD_BOX]), role) for host, G, pts, role in hg.items]
                    extra = [e for e in extra if e[1]]
                    # No far-body box for the feelers or tufts (one box round the feelers was far too big on the horde:
                    # Jams 2026-12-17); only a hung jaw gets one.
                    big = {}
                    jaw_only = extra[:1] if (DWELLER_OPT == "G" and rp.jaw and not getattr(rp, "pixel", False)) else []
                    for G, pts, role in (jaw_only if DWELLER_OPT == "G" else extra):
                        big.update({tuple(np.round((G @ np.array([*p, 1.0]))[:3]).astype(int)): m for p, m in pts.items()})
                    if big:
                        entry.setdefault("lod", []).append(lod_box(1, big, C_HEAD, biome))
                    pid = f"inf_head_dweller{st}_{biome}"
                    build_head(pid, hv, extra, biome)
                    entry["head"] = pid
                g = fn(st, r)
                if strain == "dweller" and DWELLER_OPT:
                    g.items = [it for it in g.items if it[0] != "head"]
                nt = nh = 0
                for host, G, pts, role in g.items:
                    pts = chunky(pts)
                    if host == "body":
                        pts = declip(pts, G, [BODY_BOX])
                        C, sockname = C_BODY, f"t{nt}"; nt += 1
                    else:
                        pts = declip(pts, G, [HEAD_BOX])
                        C, sockname = C_HEAD, f"h{nh}"; nh += 1
                    # Nothing where an earlier growth already is: two growths' boxes overlapping lay faces in one
                    # plane, and they flickered (Jams 2026-12-16, the Fruiting Dweller's cap).
                    if pts and grown[host]:
                        keys = list(pts)
                        mine = centres(keys, C @ G)
                        prior = np.concatenate(grown[host])
                        keep = []
                        for i in range(0, len(mine), 256):
                            d = np.abs(mine[i:i + 256, None, :] - prior[None, :, :]).max(axis=2)
                            keep.extend(~(d < 0.999).any(axis=1))
                        pts = {k: pts[k] for k, ok in zip(keys, keep) if ok}
                    if not pts:
                        continue
                    grown[host].append(centres(pts, C @ G))
                    gid = f"inf_{key}_{sockname}"
                    entry.setdefault("lod", []).append(lod_box(0 if host == "body" else 1, pts, C @ G, biome))
                    part("growth", gid, provides=["infected"], attach=["inf_" + sockname], bones=[vox_bone("g", pts, C @ G, biome, role=role)])
                    entry["growths"].append([gid, "inf_" + sockname])
                if R6:
                    pass   # the mould pass (core/infected/BloomMould) paints it at bake time
                elif strain == "dweller" and DWELLER_OPT == "G":
                    cubes = [cube(a, b, mat_of(m, biome)) for a, b, m in mould_specks(st, 70 + st)]
                    gid = f"inf_{key}_mould"
                    part("growth", gid, provides=["infected"], attach=[f"inf_t{nt}"], bones=[{"name": "g", "pivot": [0, 0, 0], "role": "rooted", "cubes": cubes}])
                    entry["growths"].append([gid, f"inf_t{nt}"])
                    nt += 1
                elif st >= 2:
                    cubes = [cube(a, b, mat_of("mould", biome)) for a, b in mould_patches(st, random.Random(_h(strain, st, 7)))]
                    gid = f"inf_{key}_mould"
                    part("growth", gid, provides=["infected"], attach=[f"inf_t{nt}"], bones=[{"name": "g", "pivot": [0, 0, 0], "role": "rooted", "cubes": cubes}])
                    entry["growths"].append([gid, f"inf_t{nt}"])
                    nt += 1
                arms = arm_extras(strain, st, biome, random.Random(_h(strain, st, 3)))
                # Nothing of a growth inside the arm: faces lying in the arm's own flickered (Jams 2026-12-16, puffball
                # and barrel arms).
                arms = {side: (v, [(G, declip(chunky(pts), G, [ARM_BOX]), role) for G, pts, role in items]) for side, (v, items) in arms.items()}
                arms = {side: (v, [(G, pts, role) for G, pts, role in items if pts]) for side, (v, items) in arms.items()}
                for side in ("l", "r"):
                    if side in arms:
                        variant, items = arms[side]
                        for cut in W.ARM_CUTS:
                            build_arm(cut, variant, biome, items)
                        entry["arm_" + side] = f"_{variant}_{biome}"
                        for G, pts, role in items:
                            entry.setdefault("lod", []).append(lod_box(2 if side == "l" else 3, pts, C_ARM @ G, biome))
                    else:
                        entry["arm_" + side] = ""
                entry["plated"] = strain == "bulwark" and st == 3
                entry["plan"] = "inf_plan_" + ("low" if strain == "blind" and st == 3 else str(st))
                entry["skin"] = f"inf_skin_{st}_{biome}"
                # Wear that would clip a growth (or float where the Blind's skull is gone) is left off this kind.
                no = []
                for name, (host, pts) in WEAR_FRAMES.items():
                    if (strain == "blind" or (strain == "dweller" and DWELLER_OPT)) and host == "head":
                        no.append(name)
                    elif any(touches(pts, gpts) for gpts in grown[host]):
                        no.append(name)
                entry["no_wear"] = no
                assert nt + 1 <= TORSO_SOCKETS and nh + 2 <= HEAD_SOCKETS, (key, nt, nh)
                manifest[key] = entry
    return manifest


# ---------------------------------------------------------------------------------------------------------------------

RECIPES_JAVA = os.path.join(ROOT, "src/main/java/com/jams/relicforge/core/infected/BloomRecipes.java")


def write_recipes_java(manifest):
    """The strain x stage x biome table core builds genomes from (generated: edit tools/gen_infected.py)."""
    def q(v):
        return '"' + v + '"'
    rows = []
    for key in sorted(manifest):
        e = manifest[key]
        gs = ", ".join("{" + q(g) + ", " + q(k) + "}" for g, k in e["growths"])
        lod = ", ".join("{" + ", ".join(f"{v}f" for v in b[:7]) + f", 0x{b[7]:06X}" + "}" for b in e.get("lod", []))
        no = ", ".join(q(n) for n in e["no_wear"])
        rows.append(f'            Map.entry({q(key)}, new Recipe({q(e["plan"])}, {q(e["head"])}, '
                    f'{q(e["arm_l"])}, {q(e["arm_r"])}, {str(e["plated"]).lower()}, {q(e["skin"])}, new String[][]{{{gs}}},\n'
                    f'                    new float[][]{{{lod}}}, java.util.Set.of({no})))')
    src = f'''package com.jams.relicforge.core.infected;

import java.util.Map;

/**
 * GENERATED by tools/gen_infected.py: do not edit. Which Facsimile parts each Bloomed strain, stage and biome is built
 * from, keyed "strain + stage + _ + biome" (e.g. "dweller2_ashen"). Growths are {{part, socket}} pairs, all on the torso
 * (sockets inf_t*) or the head (inf_h*). The clothes come from the body's own seed (BloomDress).
 */
final class BloomRecipes {{
    private BloomRecipes() {{}}

    /**
     * @param armL, armR what follows the cut in the arm part's id ("" plain, "_wrapped_ashen"...): inf_arm_[cut][suffix]
     * @param plated     the legs wear plates (inf_leg_[cut]_plated_[biome])
     * @param lod        a flat box round each growth for the far bodies: host (0 torso, 1 head, 2 left arm, 3 right arm),
     *                   box in that part's frame (pixels, facing -Z), colour
     * @param noWear     wear (inf_wear_*) this kind can't have: it would clip one of its growths
     */
    record Recipe(String plan, String head, String armL, String armR, boolean plated, String skin, String[][] growths,
                  float[][] lod, java.util.Set<String> noWear) {{}}

    static final Map<String, Recipe> ALL = Map.ofEntries(
{(","+chr(10)).join(rows)});
}}
'''
    os.makedirs(os.path.dirname(RECIPES_JAVA), exist_ok=True)
    with open(RECIPES_JAVA, "w", newline="\n") as f:
        f.write(src)


def write_parts():
    """Writes every inf_* part (dropping stale ones first) and the strain manifest core reads."""
    from zfight import tidy_part
    global PARTS
    PARTS = []
    manifest = build_all()
    for slot in ("plan", "torso", "head", "arm", "leg", "growth", "skin"):
        d = os.path.join(DATA, slot)
        if os.path.isdir(d):
            for f in os.listdir(d):
                if f.startswith("inf_"):
                    os.remove(os.path.join(d, f))
    seen = set()
    for slot, pid, p in PARTS:
        if (slot, pid) in seen:
            continue
        seen.add((slot, pid))
        d = os.path.join(DATA, slot)
        os.makedirs(d, exist_ok=True)
        tidy_part(p)
        with open(os.path.join(d, pid + ".json"), "w", newline="\n") as f:
            json.dump(p, f, indent=1)
            f.write("\n")
    write_recipes_java(manifest)
    W.write_java(ROOT)
    return len(seen)


def main():
    n = write_parts()
    img = Image.open(TEXTURE).convert("RGBA")
    paint(img).save(TEXTURE)
    # the atlas regions go into FacsimileAtlas.java through gen_facsimile's writer (it merges REGIONS from here)
    import gen_facsimile
    gen_facsimile.write_atlas_java()
    print(f"{n} infected parts, {len(REGIONS)} materials")


if __name__ == "__main__":
    main()
