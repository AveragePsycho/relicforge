#!/usr/bin/env python3
"""Fly Loft rooms from above at an angle (Vault dungeons step 5), the near walls and ceiling cut away, one panel per
room, from tools/gen_fly_loft_rooms.py's own cells. Run from the repo root:
    python3 tools/fly_loft_preview/render.py <out.png>
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
import gen_fly_loft_rooms as kit  # noqa: E402

COLOURS = {
    'stone_bricks': (122, 121, 122), 'cracked_stone_bricks': (110, 108, 108), 'mossy_stone_bricks': (104, 118, 92),
    'dark_oak_planks': (66, 43, 21), 'spruce_planks': (114, 84, 48), 'spruce_slab': (124, 92, 54), 'spruce_log': (58, 37, 16),
    'chain': (60, 64, 76), 'lantern': (250, 200, 90), 'ladder': (150, 110, 60), 'barrel': (130, 95, 55),
    'water_cauldron': (60, 90, 200), 'crafting_table': (140, 100, 60), 'jigsaw': (230, 230, 240),
    'relicforge:sandbag': (165, 130, 80), 'relicforge:arbor': (90, 90, 110), 'relicforge:pin_rail': (200, 160, 90),
    'relicforge:fly_deck': (170, 120, 70), 'relicforge:hand_line': (220, 210, 170), 'relicforge:vault_door': (70, 70, 90),
    'relicforge:fly_door': (190, 60, 50),
}
S = 7   # half a block's width in pixels


def colour(name):
    n = name.replace('minecraft:', '')
    return COLOURS.get(n, COLOURS.get(name, (255, 0, 255)))


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c)


def panel(room):
    w = (room.sx + room.sz) * S + 4 * S
    h = (room.sx + room.sz) * S // 2 + room.sy * S + 6 * S
    im = Image.new('RGB', (w, h + 20), (28, 27, 34))
    d = ImageDraw.Draw(im)
    ox, oy = room.sz * S + 2 * S, room.sy * S + 3 * S + 20
    cells = []
    for (x, y, z), s in room.cells.items():
        if s[0] == 'minecraft:air':
            continue
        if y == room.sy - 1 or x == room.sx - 1 or z == room.sz - 1:
            continue   # cut away: the ceiling and the near walls
        cells.append((x + z, y, x, z, s))
    cells.sort(key=lambda c: (c[0], c[1]))
    for _, y, x, z, s in cells:
        px = ox + (x - z) * S
        py = oy + (x + z) * S // 2 - y * S
        c = colour(s[0])
        top = [(px, py - S // 2), (px + S, py), (px, py + S // 2), (px - S, py)]
        left = [(px - S, py), (px, py + S // 2), (px, py + S // 2 + S), (px - S, py + S)]
        right = [(px + S, py), (px, py + S // 2), (px, py + S // 2 + S), (px + S, py + S)]
        d.polygon(top, fill=shade(c, 1.1))
        d.polygon(left, fill=shade(c, 0.8))
        d.polygon(right, fill=shade(c, 0.62))
    d.text((6, 4), '%s  %dx%dx%d' % (room.name, room.sx, room.sy, room.sz), fill=(255, 255, 255))
    return im


def main(out):
    panels = [panel(make()) for make in kit.ROOMS]
    cols = 3
    cw = max(p.width for p in panels)
    rows = (len(panels) + cols - 1) // cols
    rh = [max(p.height for p in panels[r * cols:(r + 1) * cols]) for r in range(rows)]
    sheet = Image.new('RGB', (cw * cols, sum(rh)), (28, 27, 34))
    y = 0
    for r in range(rows):
        for c in range(cols):
            i = r * cols + c
            if i < len(panels):
                sheet.paste(panels[i], (c * cw, y))
        y += rh[r]
    sheet.save(out)


if __name__ == '__main__':
    main(sys.argv[1])
