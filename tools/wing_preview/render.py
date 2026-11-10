#!/usr/bin/env python3
"""Any wing's rooms from above at an angle, the near walls and ceiling cut away (as tools/fly_loft_preview does for the
Fly Loft's first twelve), from the generators' own cells. Run from the repo root:
    python3 tools/wing_preview/render.py <suite> <out.png> [new]     ("new": only the rf797 rooms)
"""
import os
import sys
import zlib

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..'))
sys.path.insert(0, os.path.join(HERE, '..', 'fly_loft_preview'))
import render as fly  # noqa: E402
import gen_fly_loft_rooms as kit  # noqa: E402
import gen_wing_rooms as wings  # noqa: E402
import gen_wing_rooms2 as more  # noqa: E402

EXTRA = {
    'relicforge:house_lamp': (255, 220, 120), 'relicforge:house_tile': (74, 76, 84), 'relicforge:false_tile': (104, 72, 72),
    'relicforge:dart_slot': (200, 60, 60), 'relicforge:muster_plate': (230, 180, 60), 'relicforge:staff_kettle': (170, 176, 186),
    'relicforge:backrooms_wallpaper': (196, 180, 110), 'relicforge:backrooms_carpet': (150, 130, 80),
    'relicforge:fluorescent_panel': (240, 240, 220), 'relicforge:backrooms_ceiling': (200, 200, 190),
    'white_concrete': (207, 213, 214), 'black_concrete': (20, 21, 25), 'polished_blackstone_bricks': (48, 43, 50),
    'blackstone': (42, 36, 41), 'basalt': (73, 72, 78), 'smooth_basalt': (72, 72, 78), 'polished_basalt': (88, 88, 92),
    'end_stone_bricks': (218, 224, 162), 'purpur_block': (170, 126, 170), 'purpur_pillar': (172, 130, 172), 'end_stone': (220, 223, 158),
    'waxed_weathered_cut_copper': (109, 145, 107), 'waxed_cut_copper': (191, 107, 81), 'waxed_copper_block': (192, 108, 80),
    'iron_block': (220, 220, 220), 'polished_deepslate': (72, 73, 73), 'deepslate_tiles': (54, 54, 55),
    'oak_planks': (162, 131, 79), 'stripped_oak_wood': (177, 144, 86), 'stripped_oak_log': (177, 144, 86), 'white_wool': (234, 236, 237),
    'smooth_stone': (158, 158, 158), 'magma_block': (142, 63, 32), 'anvil': (68, 68, 68), 'scaffolding': (170, 132, 73),
    'chiseled_bookshelf': (178, 144, 88), 'end_rod': (240, 240, 230), 'shroomlight': (240, 146, 70), 'sea_lantern': (172, 200, 190),
    'verdant_froglight': (211, 235, 208), 'pearlescent_froglight': (245, 229, 239), 'ochre_froglight': (250, 245, 206),
    'iron_bars': (136, 139, 135), 'iron_door': (194, 193, 193), 'spruce_log': (58, 37, 16),
}
fly.COLOURS.update(EXTRA)
_colour = fly.colour


def colour(name):
    c = _colour(name)
    if c != (255, 0, 255):
        return c
    n = name.replace('minecraft:', '')
    if n.endswith('_slab'):
        return colour(n[:-5].replace('brick', 'bricks').replace('tile', 'tiles') if n[:-5] + 's' not in fly.COLOURS else n[:-5] + 's') \
            if n[:-5] in fly.COLOURS or n[:-5] + 's' in fly.COLOURS or n[:-5].replace('brick', 'bricks').replace('tile', 'tiles') in fly.COLOURS else (150, 150, 150)
    h = zlib.crc32(n.encode())
    return (90 + h % 120, 90 + (h >> 8) % 120, 90 + (h >> 16) % 120)


fly.colour = colour


def rooms(suite, only_new):
    out = []
    if not only_new:
        if suite == 'rigging':
            out += [make() for make in kit.ROOMS]
        for w, rs in wings.all_rooms():
            if w.suite == suite:
                out += rs
    for w, rs in more.all_rooms():
        if w.suite == suite:
            out += rs
    return out


def main(suite, out, only_new):
    panels = [fly.panel(r) for r in rooms(suite, only_new)]
    cols = 4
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
    main(sys.argv[1], sys.argv[2], len(sys.argv) > 3)
