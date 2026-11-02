#!/usr/bin/env python3
"""Rune glyph tiles for the Research Floor's offline preview only (tools/research_preview/render.sh).

In game the floor's runes are real awl carvings (secret.HouseRunes, drawn by client.rune.ClientInscriptions); the
preview has no inscription renderer, so it paints a stand-in glyph on each carved block's texture instead.
Writes build/research_preview/runes/rune_stone.png and rune_glyph_<n>.png. Run from the repo root.
"""
import os
import random

from PIL import Image

TEX = "build/research_preview/runes"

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


def main():
    os.makedirs(TEX, exist_ok=True)
    stone().save(os.path.join(TEX, "rune_stone.png"))
    for n, strokes in enumerate(GLYPHS):
        glyph(strokes).save(os.path.join(TEX, f"rune_glyph_{n}.png"))


if __name__ == "__main__":
    main()
