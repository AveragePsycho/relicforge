#!/usr/bin/env python3
"""The Research Floor's carved runes (Jams 2026-11-02: "We're missing the runic motifs ... on the research floor").

One block, relicforge:research_rune: pale cut stone with a rune carved in every face, the cuts lit from inside. Eight
glyphs (GLYPH 0-7), each its own model; the glow is an unshaded, full-bright overlay tinted by the block's MOOD
(calm blue, active gold, alarm red, dark), so one texture per glyph serves every mood.

Writes textures/block/research/rune_stone.png, rune_glyph_<n>.png, models/block/research/rune_<n>.json and
blockstates/research_rune.json. Run from the repo root.
"""
import json
import os
import random

from PIL import Image

RES = "src/main/resources/assets/relicforge"
TEX = os.path.join(RES, "textures/block/research")
MOD = os.path.join(RES, "models/block/research")

# The nodes a glyph's strokes run between: a 3 x 3 lattice inside a 1-pixel margin, a little off-square like a cut.
NODE = [3, 8, 12]

# Eight runes, as strokes between lattice nodes (col, row). Every glyph keeps one long upright or a closed shape, so
# a run of tiles on a floor reads as a line of script.
GLYPHS = [
    [((1, 0), (1, 2)), ((0, 0), (1, 1)), ((2, 0), (1, 1))],                     # a fork on a stem
    [((0, 0), (0, 2)), ((0, 0), (2, 1)), ((2, 1), (0, 2))],                     # a flag
    [((0, 2), (1, 0)), ((1, 0), (2, 2)), ((0, 1), (2, 1))],                     # a roof and a bar
    [((0, 0), (2, 0)), ((1, 0), (1, 2)), ((0, 2), (2, 2))],                     # an I-beam
    [((0, 0), (2, 2)), ((2, 0), (0, 2)), ((1, 0), (1, 1))],                     # a cross with a tail
    [((0, 0), (0, 2)), ((2, 0), (2, 2)), ((0, 1), (2, 1)), ((1, 1), (1, 2))],   # a ladder with a drop
    [((1, 0), (2, 1)), ((2, 1), (1, 2)), ((1, 2), (0, 1)), ((0, 1), (1, 0))],   # a diamond
    [((0, 2), (0, 0)), ((0, 0), (2, 0)), ((2, 0), (2, 1)), ((2, 1), (1, 2))],   # a hook
]


def line(img, a, b, value):
    (x0, y0), (x1, y1) = a, b
    dx, dy = abs(x1 - x0), -abs(y1 - y0)
    sx, sy = (1 if x0 < x1 else -1), (1 if y0 < y1 else -1)
    err = dx + dy
    while True:
        img.putpixel((x0, y0), value)
        if x0 == x1 and y0 == y1:
            return
        e2 = 2 * err
        if e2 >= dy:
            err += dy
            x0 += sx
        if e2 <= dx:
            err += dx
            y0 += sy


def node(p):
    return NODE[p[0]], NODE[p[1]]


def stone():
    """Pale cut stone: a fine speckle, a slightly darker border where the block's edge is chamfered."""
    rnd = random.Random(2)
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            v = 214 + rnd.randint(-7, 7)
            if x in (0, 15) or y in (0, 15):
                v -= 22
            elif x in (1, 14) or y in (1, 14):
                v += 6
            img.putpixel((x, y), (v, v - 3, v - 10, 255))
    return img


def glyph(strokes):
    """The cuts, white (the block's tint colours them), with a dim lip a pixel round them."""
    core = Image.new("L", (16, 16), 0)
    for a, b in strokes:
        line(core, node(a), node(b), 255)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            if core.getpixel((x, y)):
                img.putpixel((x, y), (255, 255, 255, 255))
                continue
            near = any(core.getpixel((x + dx, y + dy)) for dx in (-1, 0, 1) for dy in (-1, 0, 1)
                       if 0 <= x + dx < 16 and 0 <= y + dy < 16)
            if near:
                img.putpixel((x, y), (96, 96, 96, 255))
    return img


def faces(tex, **extra):
    return {d: dict({"texture": tex, "cullface": d}, **extra) for d in ("down", "up", "north", "south", "west", "east")}


def model(n):
    return {
        "parent": "block/block",
        "render_type": "minecraft:cutout",
        "textures": {
            "particle": "relicforge:block/research/rune_stone",
            "stone": "relicforge:block/research/rune_stone",
            "glyph": f"relicforge:block/research/rune_glyph_{n}",
        },
        "elements": [
            {"from": [0, 0, 0], "to": [16, 16, 16], "faces": faces("#stone")},
            {"from": [-0.01, -0.01, -0.01], "to": [16.01, 16.01, 16.01], "shade": False,
             "forge_data": {"block_light": 15, "sky_light": 15},
             "faces": faces("#glyph", tintindex=0)},
        ],
    }


def main():
    os.makedirs(TEX, exist_ok=True)
    os.makedirs(MOD, exist_ok=True)
    stone().save(os.path.join(TEX, "rune_stone.png"))
    variants = {}
    for n, strokes in enumerate(GLYPHS):
        glyph(strokes).save(os.path.join(TEX, f"rune_glyph_{n}.png"))
        with open(os.path.join(MOD, f"rune_{n}.json"), "w") as f:
            json.dump(model(n), f, indent=2)
            f.write("\n")
        for mood in ("calm", "active", "alarm", "dark"):
            variants[f"glyph={n},mood={mood}"] = {"model": f"relicforge:block/research/rune_{n}"}
    with open(os.path.join(RES, "blockstates/research_rune.json"), "w") as f:
        json.dump({"variants": variants}, f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
