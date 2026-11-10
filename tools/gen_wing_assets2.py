#!/usr/bin/env python3
"""Textures, models, blockstates and names for the blocks every wing's rooms can hold (rf797): the House lamp, House
tiles (true and false), the dart slot, the muster plate, the staff kettle and the dust sheet.

    python3 tools/gen_wing_assets2.py
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_wing_assets as a  # noqa: E402
from gen_wing_assets import img, save, write, box, cube, plain, facing_states, plate_model, BM, BS, IM, BT, CREDIT  # noqa: E402

LANG_KEYS = {
    "block.relicforge.house_lamp": "House Lamp",
    "block.relicforge.house_tile": "House Tile",
    "block.relicforge.false_tile": "False Tile",
    "block.relicforge.dart_slot": "Dart Slot",
    "block.relicforge.muster_plate": "Muster Plate",
    "block.relicforge.staff_kettle": "Staff Kettle",
    "block.relicforge.dust_sheet": "Dust Sheet",
}


def px(im, x, y, c):
    im.putpixel((x, y), tuple(c) + (255,))


def textures():
    # The lamp: a brass plate with a round glass, dark or lit.
    for lit in (False, True):
        im = img((150, 118, 58), 901, 5, edge=(96, 74, 34))
        glass = (255, 226, 140) if lit else (58, 52, 44)
        rim = (250, 200, 90) if lit else (40, 36, 30)
        for y in range(4, 12):
            for x in range(4, 12):
                d = (x - 7.5) ** 2 + (y - 7.5) ** 2
                if d <= 13:
                    px(im, x, y, glass if d <= 7 else rim)
        if lit:
            px(im, 6, 6, (255, 250, 220))
        save(im, 'house_lamp' + ('_lit' if lit else ''))
    # House tiles: four dark slabs to a block; the false one has a hairline across two of them.
    for false in (False, True):
        im = img((74, 76, 84), 911, 4)
        for i in range(16):
            for at in (0, 8):
                px(im, i, at, (48, 50, 56))
                px(im, at, i, (48, 50, 56))
            px(im, i, 15, (60, 62, 68))
            px(im, 15, i, (60, 62, 68))
        if false:
            for x, y in ((2, 3), (3, 4), (4, 4), (5, 5), (6, 5), (10, 11), (11, 11), (12, 12), (13, 13)):
                px(im, x, y, (56, 58, 64))
        save(im, 'false_tile' if false else 'house_tile')
    # The dart slot: a stone face with a dark mouth, brass-lipped.
    im = img((122, 122, 124), 921, 6, edge=(92, 92, 96))
    for y in range(6, 10):
        for x in range(5, 11):
            px(im, x, y, (150, 118, 58) if y in (6, 9) or x in (5, 10) else (14, 12, 12))
    save(im, 'dart_slot_front')
    # The muster plate: worn brass, a ring stamped in it.
    im = img((164, 130, 62), 931, 7, edge=(104, 80, 36))
    for y in range(16):
        for x in range(16):
            d = (x - 7.5) ** 2 + (y - 7.5) ** 2
            if 16 <= d <= 24:
                px(im, x, y, (112, 86, 40))
    save(im, 'muster_plate')
    # The kettle: dull tin, a darker band.
    im = img((150, 154, 160), 941, 5, edge=(98, 100, 108))
    for x in range(1, 15):
        px(im, x, 5, (104, 106, 114))
        px(im, x, 11, (118, 120, 128))
    save(im, 'staff_kettle')
    # The dust sheet: grey cloth in hanging folds.
    im = img((168, 166, 160), 951, 4)
    for x in (2, 6, 7, 11, 14):
        for y in range(16):
            px(im, x, y, (146, 144, 138) if x != 7 else (184, 182, 176))
    save(im, 'dust_sheet')


def models():
    lamps = []
    for lit in ('false', 'true'):
        m = 'house_lamp' + ('_lit' if lit == 'true' else '')
        plate_model(m, 'relicforge:block/' + m, edge='minecraft:block/copper_block')
        for n in range(8):
            lamps.append(('lit=%s,number=%d' % (lit, n), 'relicforge:block/' + m))
    facing_states('house_lamp', lamps)
    cube('house_tile', 'relicforge:block/house_tile')
    plain('house_tile')
    cube('false_tile', 'relicforge:block/false_tile')
    write(os.path.join(BM, 'false_tile_gone.json'), {'credit': CREDIT, 'textures': {'particle': 'relicforge:block/false_tile'}, 'elements': []})
    write(os.path.join(BS, 'false_tile.json'), {'variants': {'gone=false': {'model': 'relicforge:block/false_tile'},
                                                             'gone=true': {'model': 'relicforge:block/false_tile_gone'}}})
    write(os.path.join(BM, 'dart_slot.json'), {'credit': CREDIT, 'parent': 'minecraft:block/orientable', 'textures': {
        'front': 'relicforge:block/dart_slot_front', 'side': 'minecraft:block/stone_bricks', 'top': 'minecraft:block/stone_bricks'}})
    facing_states('dart_slot', [('cocked=%s' % c, 'relicforge:block/dart_slot') for c in ('false', 'true')])
    write(os.path.join(BM, 'muster_plate.json'), {'credit': CREDIT, 'textures': {'p': 'relicforge:block/muster_plate',
                                                                                'particle': 'relicforge:block/muster_plate'},
                                                 'elements': [box([1, 0, 1], [15, 1, 15], 'p')]})
    write(os.path.join(BS, 'muster_plate.json'), {'variants': {'stage=%d' % s: {'model': 'relicforge:block/muster_plate'} for s in range(3)}})
    write(os.path.join(BM, 'staff_kettle.json'), {'credit': CREDIT, 'textures': {'k': 'relicforge:block/staff_kettle',
                                                                                'particle': 'relicforge:block/staff_kettle'},
                                                 'elements': [box([3, 0, 3], [13, 8, 13], 'k'), box([6, 8, 6], [10, 10, 10], 'k'),
                                                              box([13, 4, 7], [15, 6, 9], 'k')]})
    write(os.path.join(BS, 'staff_kettle.json'), {'variants': {'cups=%d' % c: {'model': 'relicforge:block/staff_kettle'} for c in range(5)}})
    cube('dust_sheet', 'relicforge:block/dust_sheet')
    plain('dust_sheet')
    for item, model in {'house_lamp': 'house_lamp', 'house_tile': 'house_tile', 'false_tile': 'false_tile', 'dart_slot': 'dart_slot',
                        'muster_plate': 'muster_plate', 'staff_kettle': 'staff_kettle', 'dust_sheet': 'dust_sheet'}.items():
        write(os.path.join(IM, item + '.json'), {'parent': 'relicforge:block/' + model})


def lang():
    with open(a.LANG) as fh:
        en = json.load(fh)
    en.update(LANG_KEYS)
    with open(a.LANG, 'w') as fh:
        json.dump(en, fh, indent=2, ensure_ascii=False)
        fh.write('\n')


if __name__ == '__main__':
    textures()
    models()
    lang()
