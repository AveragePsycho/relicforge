#!/usr/bin/env python3
"""rf211: offline pictures of the Blight's Tenders from core.blight.works.Tender (the same boxes the game draws).

  tools/tender_preview/render.sh <out dir>   -> tenders.png (the unfold, then the five kinds and a few poses)
"""
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "blight_works_preview"))
import scene as S  # noqa: E402

BG = (22, 20, 30)
SKY = ((34, 38, 56), (16, 14, 22))
COLOURS = {"DARK": (30, 28, 38, 255), "MID": (58, 55, 72, 255), "LIGHT": (96, 92, 112, 255), "LIT": (255, 255, 255, 255),
           "NACRE": (214, 204, 178, 255), "MEMBRANE": (200, 255, 240, 120)}


def flat(name):
    ref = "flat:" + name
    if ref not in S._tex:
        c = np.array(COLOURS[name], np.float32)
        img = np.tile(c, (16, 16, 1))
        if name not in ("LIT", "MEMBRANE"):
            # A faint bevel so plates read.
            img[0, :, :3] *= 1.35
            img[:, 0, :3] *= 1.2
            img[15, :, :3] *= 0.7
            img[:, 15, :3] *= 0.8
        S._tex[ref] = np.clip(img, 0, 255)
    return ref


def nearest_face(n):
    best, bd = None, -2
    for f, d in S.DIRS.items():
        dot = n[0] * d[0] + n[1] * d[1] + n[2] * d[2]
        if dot > bd:
            best, bd = f, dot
    return best


def box_quads(c, ax, ay, az, h, mat, xf):
    """The six faces of an oriented box, through transform xf (a function of a point)."""
    c, ax, ay, az = (np.array(v) for v in (c, ax, ay, az))
    ex, ey, ez = ax * h[0], ay * h[1], az * h[2]
    out = []
    for sgn in (1, -1):
        for (n, u, v) in ((ex, ey, ez), (ey, ez, ex), (ez, ex, ey)):
            ctr = c + sgn * n
            p00 = ctr - u - v
            p10 = ctr + u - v if sgn > 0 else ctr - u + v
            p01 = ctr - u + v if sgn > 0 else ctr + u - v
            pts = [xf(p) for p in (p00, p10, p01)]
            on = xf(ctr + n * sgn) - xf(ctr)
            nn = on / (np.linalg.norm(on) + 1e-9)
            face = nearest_face(nn)
            shade = 1.0 if mat == "LIT" else 0.55 + 0.45 * max(0.0, float(nn @ np.array([0.3, 0.9, 0.25])))
            glow = mat == "LIT"
            tint = S.HIVE if mat in ("LIT", "MEMBRANE") else None
            out.append((face, [tuple(p) for p in pts], [0, 0, 16, 16], flat(mat), tint, shade, glow))
    return out


def load(path):
    frames = []
    for line in open(path):
        if line.startswith("#"):
            name, tilt = line[2:].strip().split("|")
            frames.append((name, float(tilt), []))
            continue
        f = line.split()
        nums = list(map(float, f[:15]))
        frames[-1][2].append((nums[0:3], nums[3:6], nums[6:9], nums[9:12], nums[12:15], f[15]))
    return frames


def frame_image(name, tilt, boxes, scale=700):
    # Lying in the wall (its up out of the wall, +z) at tilt 0; standing on the floor in front of it at 1.
    th = (1 - tilt) * math.pi / 2
    cs, sn = math.cos(th), math.sin(th)
    origin = np.array([0.5, 0.5 * (1 - tilt), 0.02 + 0.55 * tilt])

    def xf(p):
        x, y, z = p
        return np.array([x, y * cs - z * sn, y * sn + z * cs]) + origin

    quads = []
    for c, ax, ay, az, h, mat in boxes:
        quads += box_quads(c, ax, ay, az, h, mat, xf)
    # A block's face of wall behind it and of floor under it (a Tender is half a block across).
    ident = lambda p: np.array(p)  # noqa: E731
    quads += box_quads((0.5, -0.03, 0.5), (1, 0, 0), (0, 1, 0), (0, 0, 1), (0.5, 0.03, 0.5), "MID", ident)
    quads += box_quads((0.5, 0.5, -0.03), (1, 0, 0), (0, 1, 0), (0, 0, 1), (0.5, 0.5, 0.03), "MID", ident)
    return S.render({}, None, S.Camera(yaw=200, pitch=28, scale=scale), sky=SKY, margin=8, extra=quads)


def construct_image(boxes, scale=170):
    ident = lambda p: np.array(p) + np.array([1.0, 0, 1.0])  # noqa: E731
    quads = []
    for c, ax, ay, az, h, mat in boxes:
        quads += box_quads(c, ax, ay, az, h, mat, ident)
    quads += box_quads((1, -0.05, 1), (1, 0, 0), (0, 1, 0), (0, 0, 1), (1.2, 0.05, 1.2), "MID", lambda p: np.array(p))
    return S.render({}, None, S.Camera(yaw=200, pitch=14, scale=scale), sky=SKY, margin=8, extra=quads)


def defence_image(boxes, scale=520):
    """rf214: a defence's body floating, seen a little from above and in front (+z is its front)."""
    ident = lambda p: np.array(p) + np.array([0.5, 0.6, 0.5])  # noqa: E731
    quads = []
    for c, ax, ay, az, h, mat in boxes:
        quads += box_quads(c, ax, ay, az, h, mat, ident)
    return S.render({}, None, S.Camera(yaw=160, pitch=22, scale=scale), sky=SKY, margin=8, extra=quads)


def sleepers_image():
    """The sleeper panels as they sit in a wall: 3 to 7 arms, base under the glow in the Hive's colour, 8x."""
    tex = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src/main/resources/assets/relicforge/textures/block")
    tiles = []
    for n in range(3, 8):
        base = np.array(Image.open(os.path.join(tex, "blight_sleeper_%d.png" % n)).convert("RGBA"), np.float32)
        glow = np.array(Image.open(os.path.join(tex, "blight_sleeper_%d_glow.png" % n)).convert("RGBA"), np.float32)
        a = glow[..., 3:4] / 255.0
        hive = np.array(S.HIVE[:3], np.float32)
        lit = glow[..., :3] / 255.0 * hive
        out = base[..., :3] * (1 - a) + lit * a
        tiles.append(Image.fromarray(np.clip(out, 0, 255).astype(np.uint8)).resize((128, 128), Image.NEAREST))
    sheet = Image.new("RGB", (5 * 136 + 8, 160), BG)
    d = ImageDraw.Draw(sheet)
    for i, t in enumerate(tiles):
        sheet.paste(t, (8 + i * 136, 26))
        d.text((8 + i * 136, 6), "%d arms" % (i + 3), fill=(220, 220, 225))
    return sheet


def sheet_of(tiles, cw, cols):
    ch = max(int(im.height * cw / im.width) for im, _ in tiles)
    rows = (len(tiles) + cols - 1) // cols
    sheet = Image.new("RGB", (cw * cols, (ch + 22) * rows), BG)
    d = ImageDraw.Draw(sheet)
    for i, (im, label) in enumerate(tiles):
        im = im.resize((cw, int(im.height * cw / im.width)), Image.LANCZOS)
        x, y = (i % cols) * cw, (i // cols) * (ch + 22)
        sheet.paste(im, (x, y + 20))
        d.text((x + 8, y + 4), label, fill=(220, 220, 225))
    return sheet


def main(src, dst):
    os.makedirs(dst, exist_ok=True)
    frames = load(src)
    cons = [(construct_image(b), n[2:]) for n, t, b in frames if n.startswith("C:")]
    if cons:
        sheet_of(cons, 360, 4).save(os.path.join(dst, "construct.png"))
    sleepers_image().save(os.path.join(dst, "sleepers.png"))
    defs = [(defence_image(b), n[2:]) for n, t, b in frames if n.startswith("D:")]
    if defs:
        sheet_of(defs, 300, 5).save(os.path.join(dst, "defences_bodies.png"))
    tiles = [(frame_image(n, t, b), n) for n, t, b in frames if not n[:2] in ("C:", "D:")]
    cw = 360
    ch = max(int(im.height * cw / im.width) for im, _ in tiles)
    cols = 5
    rows = (len(tiles) + cols - 1) // cols
    sheet = Image.new("RGB", (cw * cols, (ch + 22) * rows), BG)
    d = ImageDraw.Draw(sheet)
    for i, (im, label) in enumerate(tiles):
        im = im.resize((cw, int(im.height * cw / im.width)), Image.LANCZOS)
        x, y = (i % cols) * cw, (i // cols) * (ch + 22)
        sheet.paste(im, (x, y + 20))
        d.text((x + 8, y + 4), label, fill=(220, 220, 225))
    sheet.save(os.path.join(dst, "tenders.png"))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
