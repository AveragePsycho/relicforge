#!/usr/bin/env python3
"""Textures and models for the Archivist finale's Act 1 and the Godbox (archivist/fight, archivist/godbox): the rift at
the far end of a crack in the dome's wall (animated: the dark outside, specks drifting), a field station's heart (sealed
and open) and its nodes, and the Godbox (a small brass box with the sun set in its lid; once used, its lid ajar and the
sun gone dark). Deterministic. Run from the repo root:

    python3 tools/gen_archivist_fight.py
"""
import json
import math
import os
import random

from PIL import Image
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

ROOT = 'src/main/resources/assets/relicforge'
BLOCK = os.path.join(ROOT, 'textures/block')
ITEM = os.path.join(ROOT, 'textures/item')


def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(tidy(obj), f, indent=2)
        f.write('\n')


def clamp(v):
    return max(0, min(255, int(v)))


def rift():
    frames = 16
    img = Image.new('RGBA', (16, 16 * frames))
    rng = random.Random(7)
    specks = [(rng.random() * 16, rng.random() * 16, rng.random() * 0.6 + 0.2, rng.random()) for _ in range(14)]
    for f in range(frames):
        for y in range(16):
            for x in range(16):
                # the dark outside: near black, a slow violet swell
                w = 0.5 + 0.5 * math.sin((x * 0.6 + y * 0.35) + f * 2 * math.pi / frames)
                img.putpixel((x, f * 16 + y), (clamp(8 + 14 * w), clamp(4 + 6 * w), clamp(18 + 30 * w), 235))
        for sx, sy, sp, ph in specks:
            yy = (sy + f * sp) % 16
            b = 0.5 + 0.5 * math.sin(ph * 6.28 + f * 0.8)
            img.putpixel((int(sx), f * 16 + int(yy)), (clamp(200 + 55 * b), clamp(210 + 45 * b), 255, 255))
    save(img, os.path.join(BLOCK, 'archivist_rift.png'))
    write(os.path.join(BLOCK, 'archivist_rift.png.mcmeta'), {'animation': {'frametime': 3, 'interpolate': True}})


def hexes(x, y):
    """Distance to the nearest hex seam, 0 on a seam."""
    q = (x * 0.577 - y / 3.0) / 3.0
    r = (y * 2 / 3.0) / 3.0
    fq, fr = q - math.floor(q), r - math.floor(r)
    return min(fq, 1 - fq, fr, 1 - fr, abs(fq - fr))


def heart(sealed):
    img = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5) / 8
            glow = max(0, 1 - d)
            if sealed:
                seam = hexes(x + 0.5, y + 0.5) < 0.12
                base = (40 + 120 * glow, 34 + 100 * glow, 20 + 40 * glow)
                c = (20, 18, 24) if seam else base
                if seam and glow > 0.4:
                    c = (60, 220, 200)  # the lattice's lit seams over it
            else:
                c = (255, 220 + 30 * glow, 150 + 100 * glow) if glow > 0.35 else (200 + 50 * glow, 160 + 60 * glow, 70 + 80 * glow)
            img.putpixel((x, y), tuple(clamp(v) for v in c) + (255,))
    save(img, os.path.join(BLOCK, 'archivist_station_heart_sealed.png' if sealed else 'archivist_station_heart.png'))


def node():
    img = Image.new('RGBA', (16, 16))
    rng = random.Random(3)
    for y in range(16):
        for x in range(16):
            n = rng.random() * 18
            img.putpixel((x, y), (clamp(222 + n - 9), clamp(220 + n - 9), clamp(212 + n - 9), 255))
    # an amber eye-ring rune
    for a in range(0, 360, 8):
        r = math.radians(a)
        img.putpixel((int(7.5 + math.cos(r) * 4.6), int(7.5 + math.sin(r) * 4.6)), (240, 170, 40, 255))
    for x, y in [(7, 7), (8, 7), (7, 8), (8, 8)]:
        img.putpixel((x, y), (255, 220, 120, 255))
    for x in range(16):
        img.putpixel((x, 0), (160, 156, 150, 255))
        img.putpixel((x, 15), (160, 156, 150, 255))
    save(img, os.path.join(BLOCK, 'archivist_station_node.png'))


def godbox():
    # brass sides with an engraved band, a darker lid, the sun as a gem (and its dark, spent self)
    side = Image.new('RGBA', (16, 16))
    lid = Image.new('RGBA', (16, 16))
    gem = Image.new('RGBA', (16, 16))
    dark = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            t = 0.85 + 0.15 * math.sin(x * 0.9 + y * 0.3)
            band = y in (5, 10)
            edge = x in (0, 15) or y in (0, 15)
            c = (180 * t, 132 * t, 60 * t)
            if band:
                c = (120, 84, 36)
            if edge:
                c = (96, 66, 30)
            if 6 <= y <= 9 and (x + y) % 4 == 0:
                c = (230, 190, 100)  # the engraving catching light
            side.putpixel((x, y), tuple(clamp(v) for v in c) + (255,))
            d = math.hypot(x - 7.5, y - 7.5)
            lc = (150 * t, 104 * t, 46 * t)
            if abs(d - 5.5) < 0.6:
                lc = (230, 190, 100)
            if edge:
                lc = (96, 66, 30)
            lid.putpixel((x, y), tuple(clamp(v) for v in lc) + (255,))
            g = max(0, 1 - d / 8)
            gem.putpixel((x, y), (clamp(255), clamp(180 + 75 * g), clamp(60 + 180 * g), 255))
            dark.putpixel((x, y), (clamp(40 + 30 * g), clamp(34 + 20 * g), clamp(30 + 20 * g), 255))
    save(side, os.path.join(ITEM, 'godbox_side.png'))
    save(lid, os.path.join(ITEM, 'godbox_lid.png'))
    save(gem, os.path.join(ITEM, 'godbox_sun.png'))
    save(dark, os.path.join(ITEM, 'godbox_sun_dark.png'))


def box_model(used):
    tex = {'side': 'relicforge:item/godbox_side', 'lid': 'relicforge:item/godbox_lid',
           'sun': 'relicforge:item/godbox_sun_dark' if used else 'relicforge:item/godbox_sun',
           'particle': 'relicforge:item/godbox_side'}
    faces = lambda t: {d: {'texture': t} for d in ('north', 'south', 'east', 'west', 'up', 'down')}
    body = {'from': [3, 0, 3], 'to': [13, 7, 13], 'faces': {**faces('#side'), 'up': {'texture': '#lid'}}}
    lid = {'from': [2.5, 7, 2.5], 'to': [13.5, 9, 13.5], 'faces': {**faces('#side'), 'up': {'texture': '#lid'}}}
    sun = {'from': [6.5, 9, 6.5], 'to': [9.5, 11, 9.5], 'faces': faces('#sun')}
    if used:
        # the lid ajar on its back hinge, the sun gone dark
        for e in (lid, sun):
            e['rotation'] = {'origin': [8, 7, 13.5], 'axis': 'x', 'angle': -22.5}
    return {'parent': 'minecraft:block/block', 'textures': tex, 'elements': [body, lid, sun],
            'display': {'gui': {'rotation': [30, 225, 0], 'scale': [0.9, 0.9, 0.9], 'translation': [0, 1, 0]},
                        'ground': {'scale': [0.5, 0.5, 0.5], 'translation': [0, 3, 0]},
                        'firstperson_righthand': {'rotation': [0, 45, 0], 'scale': [0.6, 0.6, 0.6], 'translation': [0, 2, 0]},
                        'thirdperson_righthand': {'rotation': [75, 45, 0], 'scale': [0.5, 0.5, 0.5], 'translation': [0, 2.5, 0]},
                        'fixed': {'scale': [0.75, 0.75, 0.75]}}}


def models():
    m = os.path.join(ROOT, 'models')
    write(os.path.join(m, 'block/archivist_rift.json'), {'parent': 'minecraft:block/cube_all', 'render_type': 'minecraft:translucent',
                                                       'textures': {'all': 'relicforge:block/archivist_rift'}})
    write(os.path.join(m, 'block/archivist_station_heart.json'), {'parent': 'minecraft:block/cube_all', 'textures': {'all': 'relicforge:block/archivist_station_heart'}})
    write(os.path.join(m, 'block/archivist_station_heart_sealed.json'), {'parent': 'minecraft:block/cube_all', 'textures': {'all': 'relicforge:block/archivist_station_heart_sealed'}})
    write(os.path.join(m, 'block/archivist_station_node.json'), {'parent': 'minecraft:block/cube_all', 'textures': {'all': 'relicforge:block/archivist_station_node'}})
    bs = os.path.join(ROOT, 'blockstates')
    write(os.path.join(bs, 'archivist_rift.json'), {'variants': {'': {'model': 'relicforge:block/archivist_rift'}}})
    write(os.path.join(bs, 'archivist_station_heart.json'), {'variants': {'sealed=true': {'model': 'relicforge:block/archivist_station_heart_sealed'},
                                                                        'sealed=false': {'model': 'relicforge:block/archivist_station_heart'}}})
    write(os.path.join(bs, 'archivist_station_node.json'), {'variants': {'sealed=true': {'model': 'relicforge:block/archivist_station_node'},
                                                                       'sealed=false': {'model': 'relicforge:block/archivist_station_node'}}})
    full = box_model(False)
    full['overrides'] = [{'predicate': {'relicforge:used': 1}, 'model': 'relicforge:item/godbox_used'}]
    write(os.path.join(m, 'item/godbox.json'), full)
    write(os.path.join(m, 'item/godbox_used.json'), box_model(True))


if __name__ == '__main__':
    rift()
    heart(True)
    heart(False)
    node()
    godbox()
    models()
