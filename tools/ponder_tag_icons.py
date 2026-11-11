#!/usr/bin/env python3
"""rf798: the Ponder topic icons (assets/relicforge/textures/ponder/tag/<tag>.png, 64x64, drawn by Ponder at 16):
a dark slate disc in a brass ring with the topic's rune cut in Mana blue. Run from the repo root."""
import math
from PIL import Image, ImageDraw

DIRS = [(1, 0), (1, -1), (0, -1), (-1, 0), (-1, 1), (0, 1)]
TURNS = "wqasde"
# tag -> the rune drawn on it (shapes as data/relicforge/relicforge/rune/<id>.json has them)
ICONS = {"rune_arrays": "qaq", "rune_machines": "dwdwd", "rune_items": "wwaa", "rune_mana": "qwqwq",
         "rune_frames_ore": "eqeqe", "rune_frames_craft": "dqwqd"}
OUT = "src/main/resources/assets/relicforge/textures/ponder/tag/"
S = 4  # supersampling


def points(shape):
    q, r, d = 0, 0, 0
    pts = [(q, r)]
    q, r = q + DIRS[d][0], r + DIRS[d][1]
    pts.append((q, r))
    for c in shape:
        d = (d + TURNS.index(c)) % 6
        q, r = q + DIRS[d][0], r + DIRS[d][1]
        pts.append((q, r))
    return [(q + r / 2.0, r * math.sqrt(3) / 2) for q, r in pts]


def icon(shape):
    n = 64 * S
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)
    dr.ellipse([2 * S, 2 * S, n - 2 * S, n - 2 * S], fill=(176, 132, 62, 255))   # brass ring
    dr.ellipse([5 * S, 5 * S, n - 5 * S, n - 5 * S], fill=(116, 84, 38, 255))    # its shadowed inner edge
    dr.ellipse([8 * S, 8 * S, n - 8 * S, n - 8 * S], fill=(38, 40, 48, 255))     # slate
    pts = points(shape)
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    span = max(max(xs) - min(xs), max(ys) - min(ys), 1e-6)
    k = 30 * S / span
    cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
    at = [(n / 2 + (x - cx) * k, n / 2 + (y - cy) * k) for x, y in pts]
    for width, colour in ((7 * S, (30, 60, 130, 255)), (4 * S, (74, 140, 255, 255)), (int(1.5 * S), (190, 220, 255, 255))):
        dr.line(at, fill=colour, width=width, joint="curve")
        for x, y in at:
            dr.ellipse([x - width / 2, y - width / 2, x + width / 2, y + width / 2], fill=colour)
    x, y = at[0]
    dr.ellipse([x - 3.5 * S, y - 3.5 * S, x + 3.5 * S, y + 3.5 * S], fill=(240, 246, 255, 255))  # the start bead
    return img.resize((64, 64), Image.LANCZOS)


if __name__ == "__main__":
    for tag, shape in ICONS.items():
        icon(shape).save(OUT + tag + ".png")
        print(tag)
