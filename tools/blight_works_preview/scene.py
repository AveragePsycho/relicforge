#!/usr/bin/env python3
"""Offline renders of scenes built from the mod's real block models and textures (rf205, for the Blight's Works).

A small software renderer: it reads blockstates and models (the mod's, and vanilla's from the client jar in project
files build-jars/client-extra.jar), places every element of every block in an orthographic isometric view and fills a
z-buffer face by face with texture-mapped pixels. It knows what the game does to these blocks that a model file
doesn't say: the Hive's colour on tint index 0, vanilla's face shading, culled faces against full neighbours, the
TiledModel cells (plating, chitin and glyph plates) and the rotor's ring. Not the game's renderer: no smooth lighting,
no fog, animated textures show their first frame.

Used by works_render.py (contact sheet and a Work). Run from the repository root.
"""
import json
import math
import os
import zipfile

import numpy as np
from PIL import Image

ROOT = "src/main/resources/assets/relicforge"
JAR = "/mnt/project-files/build-jars/client-extra.jar"
HIVE = (70, 240, 200)
GRASS = (124, 189, 80)
_jar = None
_json, _tex = {}, {}

# Blocks whose whole faces hide their neighbours' (and whose TiledModel shifts their UVs).
OPAQUE = {"blight_chitin", "blight_plating", "blight_glyph", "blight_pillar", "blight_grille", "blight_vent", "blight_comb",
          "blight_heart", "blight_knot", "blight_resin", "minecraft:stone", "minecraft:dirt", "minecraft:grass_block",
          "minecraft:deepslate", "minecraft:cobblestone", "minecraft:oak_planks", "minecraft:oak_log"}
# Blocks that hide their faces against another of themselves (BlightMembraneBlock.skipRendering).
SELF_CULL = {"blight_membrane", "blight_shield"}
TILED = {"blight_plating": ("connected", 4), "blight_chitin": ("large", 2), "blight_glyph": ("glyph", 4)}
DIRS = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "west": 0.6, "east": 0.6}


def jar():
    global _jar
    if _jar is None:
        _jar = zipfile.ZipFile(JAR)
    return _jar


def split(ref):
    return ref.split(":", 1) if ":" in ref else ("minecraft", ref)


def read_json(kind, ref):
    ns, path = split(ref)
    key = (kind, ns, path)
    if key not in _json:
        if ns == "relicforge":
            _json[key] = json.load(open(f"{ROOT}/{kind}/{path}.json"))
        else:
            _json[key] = json.loads(jar().read(f"assets/minecraft/{kind}/{path}.json"))
    return _json[key]


def texture(ref):
    """A texture as a float RGBA array; an animated strip gives its first frame."""
    if ref not in _tex:
        ns, path = split(ref)
        if ns == "relicforge":
            im = Image.open(f"{ROOT}/textures/{path}.png")
        else:
            import io
            im = Image.open(io.BytesIO(jar().read(f"assets/minecraft/textures/{path}.png")))
        im = im.convert("RGBA")
        if im.height > im.width:
            im = im.crop((0, 0, im.width, im.width))
        _tex[ref] = np.asarray(im, dtype=np.float32)
    return _tex[ref]


def model(ref):
    """A model merged with its parents: (textures, elements)."""
    chain = []
    m = read_json("models", ref)
    chain.append(m)
    while "parent" in m:
        p = m["parent"]
        if p.startswith("builtin/"):
            break
        m = read_json("models", p if ":" in p else "minecraft:" + p)
        chain.append(m)
    tex, elements = {}, None
    for m in reversed(chain):
        tex.update(m.get("textures", {}))
        if "elements" in m:
            elements = m["elements"]
    return tex, elements or []


def resolve(tex, ref):
    for _ in range(8):
        if not ref.startswith("#"):
            return ref if ":" in ref else "minecraft:" + ref
        ref = tex.get(ref[1:], "minecraft:block/stone")
    return "minecraft:block/stone"


def state_models(name, props):
    """[(model ref, x, y)] the blockstate picks for a block with these properties."""
    bs = read_json("blockstates", name if ":" in name else "relicforge:" + name)

    def matches(cond):
        for k, v in cond.items():
            if k == "OR":
                if not any(matches(c) for c in v):
                    return False
                continue
            if str(props.get(k, "")) not in str(v).split("|"):
                return False
        return True

    out = []
    if "variants" in bs:
        for key, v in bs["variants"].items():
            cond = dict(kv.split("=") for kv in key.split(",")) if key else {}
            if matches(cond):
                v = v[0] if isinstance(v, list) else v
                out.append((v["model"], v.get("x", 0), v.get("y", 0)))
                break
    else:
        for part in bs["multipart"]:
            if "when" not in part or matches(part["when"]):
                v = part["apply"]
                v = v[0] if isinstance(v, list) else v
                out.append((v["model"], v.get("x", 0), v.get("y", 0)))
    return out


def rot_x(p, deg, o=(8, 8, 8)):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    y, z = p[1] - o[1], p[2] - o[2]
    return (p[0], o[1] + y * c - z * s, o[2] + y * s + z * c)


def rot_y(p, deg, o=(8, 8, 8)):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    x, z = p[0] - o[0], p[2] - o[2]
    return (o[0] + x * c + z * s, p[1], o[2] - x * s + z * c)


def rot_z(p, deg, o=(8, 8, 8)):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    x, y = p[0] - o[0], p[1] - o[1]
    return (o[0] + x * c - y * s, o[1] + x * s + y * c, p[2])


def turn_dir(d, x, y):
    """A face direction after the blockstate's x then y turns (vanilla's: both clockwise, as seen down the axis)."""
    v = DIRS[d]
    v = rot_x(v, -x, (0, 0, 0))
    v = rot_y(v, -y, (0, 0, 0))
    best = max(DIRS, key=lambda k: sum(a * b for a, b in zip(DIRS[k], v)))
    return best


def default_uv(face, f, t):
    return {"down": [f[0], 16 - t[2], t[0], 16 - f[2]], "up": [f[0], f[2], t[0], t[2]],
            "north": [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]], "south": [f[0], 16 - t[1], t[0], 16 - f[1]],
            "west": [f[2], 16 - t[1], t[2], 16 - f[1]], "east": [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]]}[face]


def corners(face, f, t):
    """The face's corners at (u0,v0), (u1,v0), (u0,v1) of its UVs."""
    x0, y0, z0 = f
    x1, y1, z1 = t
    return {"north": ((x1, y1, z0), (x0, y1, z0), (x1, y0, z0)), "south": ((x0, y1, z1), (x1, y1, z1), (x0, y0, z1)),
            "west": ((x0, y1, z0), (x0, y1, z1), (x0, y0, z0)), "east": ((x1, y1, z1), (x1, y1, z0), (x1, y0, z1)),
            "up": ((x0, y1, z0), (x1, y1, z0), (x0, y1, z1)), "down": ((x0, y0, z1), (x1, y0, z1), (x0, y0, z0))}[face]


AXES = {"down": ((1, 0, 0), (0, 0, -1)), "up": ((1, 0, 0), (0, 0, 1)), "north": ((-1, 0, 0), (0, -1, 0)),
        "south": ((1, 0, 0), (0, -1, 0)), "west": ((0, 0, 1), (0, -1, 0)), "east": ((0, 0, -1), (0, -1, 0))}


def place(a, ahead, behind, size=3):
    ja = ahead and (a + 1) // size == a // size
    jb = behind and (a - 1) // size == a // size
    return (2 if jb else 1) if ja else (3 if jb else 0)


def tile_cell(mode, cells, face, x, y, z, scene=None, name=None):
    if mode == "connected":
        out = []
        for d in AXES[face]:
            a = x * d[0] + y * d[1] + z * d[2]
            ahead = scene.get((x + d[0], y + d[1], z + d[2]), ("",))[0] == name
            behind = scene.get((x - d[0], y - d[1], z - d[2]), ("",))[0] == name
            out.append(place(a, ahead, behind))
        return out[0] + 4 * out[1]
    if mode == "glyph":
        # Mth.getSeed, then TiledModel's floorMod((int) (seed >>> 16), cells * cells), in 64-bit wrapping arithmetic.
        M = (1 << 64) - 1

        def i32(v):
            v &= 0xFFFFFFFF
            return v - (1 << 32) if v >> 31 else v
        i = (i32(x * 3129871) & M) ^ ((z * 116129781) & M) ^ (y & M)
        i = (i * i * 42317861 + i * 11) & M
        signed = i - (1 << 64) if i >> 63 else i
        seed = (signed >> 16) & M
        return i32(seed >> 16) % (cells * cells)
    a, b = {"down": (x, -z), "up": (x, z), "north": (-x, -y), "south": (x, -y), "west": (z, -y), "east": (-z, -y)}[face]
    return a % cells + (b % cells) * cells


class Camera:
    def __init__(self, yaw=45, pitch=30, scale=24):
        self.k = scale
        a, b = math.radians(yaw), math.radians(pitch)
        self.right = np.array([math.cos(a), 0, -math.sin(a)])
        fwd = np.array([math.sin(a) * math.cos(b), -math.sin(b), math.cos(a) * math.cos(b)])
        self.fwd = fwd
        self.up = np.cross(self.right, fwd) * -1
        if self.up[1] < 0:
            self.up = -self.up

    def project(self, p):
        p = np.asarray(p, dtype=np.float64)
        return p @ self.right * self.k, -(p @ self.up) * self.k, p @ self.fwd


def faces_of(scene, pos, name, props, hive):
    """Every face of a block, in world units (blocks): (face dir, p00, p10, p01, uv, texture, tint, shade)."""
    x, y, z = pos
    out = []
    parts = state_models(name, props)
    if "_model" in props:
        parts = [(props["_model"], 0, 0)]  # a stand-in model (rf214: a turret's head is its renderer's in the game)
    if name == "blight_rotor":
        parts = parts + [("relicforge:block/blight_rotor_ring", props.get("_ringx", 0), props.get("_ringy", 0))]
    for ref, bx, by in parts:
        tex, elements = model(ref if ":" in ref else "minecraft:" + ref)
        spin = props.get("_spin", 0) if ref.endswith("rotor_ring") else 0
        for el in elements:
            f, t = el["from"], el["to"]
            rot = el.get("rotation")
            for face, spec in el["faces"].items():
                world_face = turn_dir(face, bx, by)
                cull = spec.get("cullface")
                if cull:
                    cd = DIRS[turn_dir(cull, bx, by)]
                    n = scene.get((x + cd[0], y + cd[1], z + cd[2]))
                    if n and (n[0] in OPAQUE or (n[0] == name and name in SELF_CULL)):
                        continue
                uv = list(spec.get("uv") or default_uv(face, f, t))
                if name in TILED and cull:
                    mode, cells = TILED[name]
                    c = tile_cell(mode, cells, world_face, x, y, z, scene, name)
                    du, dv = (c % cells) * 16 / cells, (c // cells) * 16 / cells
                    uv = [uv[0] + du, uv[1] + dv, uv[2] + du, uv[3] + dv]
                pts = []
                for p in corners(face, f, t):
                    if rot:
                        o = rot["origin"]
                        p = {"x": rot_x, "y": rot_y, "z": rot_z}[rot["axis"]](p, rot["angle"], o)
                    if spin:
                        p = rot_y(p, spin)
                    p = rot_x(p, -bx)
                    p = rot_y(p, -by)
                    pts.append((x + p[0] / 16, y + p[1] / 16, z + p[2] / 16))
                r = spec.get("rotation", 0)
                if r:
                    u0, v0, u1, v1 = uv
                    uv = {90: [u0, v1, u1, v0], 180: [u1, v1, u0, v0], 270: [u1, v0, u0, v1]}[r]
                tint = None
                if "tintindex" in spec:
                    tint = hive if not name.startswith("minecraft:") else GRASS
                    tint = props.get("_tint%d" % spec["tintindex"], tint)  # a block's own tints (the Interstice's Stitch)
                shade = 1.0 if el.get("shade", True) is False else SHADE[world_face]
                out.append((world_face, pts, uv, resolve(tex, spec["texture"]), tint, shade, el.get("shade", True) is False))
    return out


def render(scene, out, cam=None, hive=HIVE, bg=(18, 16, 26), ss=2, margin=24, sky=None, extra=()):
    """Draws scene {(x, y, z): (name, props)} to out (PNG), plus any extra quads (as faces_of makes them); returns the
    image."""
    cam = cam or Camera()
    k = cam.k
    cam.k = k * ss
    quads = list(extra)
    for pos, (name, props) in scene.items():
        for q in faces_of(scene, pos, name, props, hive):
            quads.append(q)
    # Screen bounds.
    allp = np.array([p for q in quads for p in q[1]])
    sx, sy, _ = cam.project(allp)
    p2 = np.stack([sx, sy], 1)
    ext = np.array([p2.min(0), p2.max(0)])
    off = -ext[0] + margin * ss
    W, H = (ext[1] - ext[0] + 2 * margin * ss).astype(int) + 1
    col = np.zeros((H, W, 3), np.float32)
    col[:] = bg
    if sky:
        g = np.linspace(0, 1, H)[:, None]
        col[:] = (np.array(sky[0]) * (1 - g) + np.array(sky[1]) * g)[:, None, :]
    zb = np.full((H, W), np.inf, np.float32)

    def translucent(q):
        img = texture(q[3])
        a = img[..., 3]
        return ((a > 25) & (a < 230)).mean() > 0.2

    solid = [q for q in quads if not q[6] and not translucent(q)]
    glows = [q for q in quads if q[6]]
    clear = [q for q in quads if not q[6] and translucent(q)]
    clear.sort(key=lambda q: -float(np.mean(cam.project(np.array(q[1]))[2])))
    quads = solid + glows + clear
    glowm = np.zeros((H, W), np.float32)
    for face, pts, uv, tref, tint, shade, glow in quads:
        n = np.array(DIRS[face], float)
        # Rotated elements: use the true normal for the back-face test.
        a = np.array(pts[1]) - np.array(pts[0])
        b = np.array(pts[2]) - np.array(pts[0])
        nn = np.cross(b, a)
        if np.linalg.norm(nn) < 1e-9:
            continue
        if nn @ cam.fwd >= 0:
            nn = -nn
            if n @ cam.fwd >= 0:
                continue
        if nn @ cam.fwd >= -1e-6:
            continue
        P = np.array(pts)
        X, Y, D = cam.project(P)
        X, Y = X + off[0], Y + off[1]
        x0, x1 = int(max(0, math.floor(min(X.min(), X[1] + X[2] - X[0])))), int(min(W - 1, math.ceil(max(X.max(), X[1] + X[2] - X[0]))))
        y0, y1 = int(max(0, math.floor(min(Y.min(), Y[1] + Y[2] - Y[0])))), int(min(H - 1, math.ceil(max(Y.max(), Y[1] + Y[2] - Y[0]))))
        if x1 < x0 or y1 < y0:
            continue
        e1 = np.array([X[1] - X[0], Y[1] - Y[0]])
        e2 = np.array([X[2] - X[0], Y[2] - Y[0]])
        det = e1[0] * e2[1] - e1[1] * e2[0]
        if abs(det) < 1e-9:
            continue
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        rx, ry = gx - X[0], gy - Y[0]
        s = (rx * e2[1] - ry * e2[0]) / det
        t = (e1[0] * ry - e1[1] * rx) / det
        inside = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
        if not inside.any():
            continue
        depth = D[0] + s * (D[1] - D[0]) + t * (D[2] - D[0]) - (0.002 if glow else 0)
        img = texture(tref)
        th, tw = img.shape[:2]
        u = uv[0] + s * (uv[2] - uv[0])
        v = uv[1] + t * (uv[3] - uv[1])
        tu = np.clip((u / 16 * tw).astype(int), 0, tw - 1)
        tv = np.clip((v / 16 * th).astype(int), 0, th - 1)
        texel = img[tv, tu]
        ok = inside & (texel[..., 3] > 25) & (depth < zb[y0:y1 + 1, x0:x1 + 1])
        if not ok.any():
            continue
        c = texel[..., :3].copy()
        alpha = texel[..., 3:4] / 255.0
        if tint is not None:
            c = c * np.array(tint, np.float32) / 255.0
        c = c * shade
        region = col[y0:y1 + 1, x0:x1 + 1]
        if glow:
            # A lit overlay: light added where its texel is bright (it is drawn over its base, a hair outside).
            lum = texel[..., :3].mean(-1, keepdims=True) / 255.0
            add = c * 1.15
            blended = region * (1 - lum * alpha) + add * (lum * alpha) + add * 0.25 * lum
            region[ok] = np.clip(blended, 0, 255)[ok]
            glowm[y0:y1 + 1, x0:x1 + 1][ok] = np.maximum(glowm[y0:y1 + 1, x0:x1 + 1][ok], lum[ok][:, 0])
            continue
        if (alpha < 0.99).any():
            blended = region * (1 - alpha) + c * alpha
            region[ok] = blended[ok]
            continue
        region[ok] = c[ok]
        zb[y0:y1 + 1, x0:x1 + 1][ok] = depth[ok]
    cam.k = k
    img = Image.fromarray(np.clip(col, 0, 255).astype(np.uint8))
    # A soft bloom from the lit parts.
    gl = Image.fromarray((np.clip(glowm, 0, 1) * 255).astype(np.uint8))
    from PIL import ImageFilter
    blur = np.asarray(gl.filter(ImageFilter.GaussianBlur(6 * ss)), np.float32)[..., None] / 255.0
    arr = np.asarray(img, np.float32) + blur * np.array(hive, np.float32) * 0.55
    img = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))
    if ss > 1:
        img = img.resize((img.width // ss, img.height // ss), Image.LANCZOS)
    if out:
        img.save(out)
    return img
