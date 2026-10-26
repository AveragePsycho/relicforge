#!/usr/bin/env python3
"""Textures, models and blockstates for the Interstice's Strands (Nether/End expansion step 4): the strand bundle in
every room's colours with its stepped twist, the bindings wrapped round it, the Stitch that holds a Seam's tear shut,
and the strand fibre item cut from a bundle.

Run from the repo root: python3 tools/gen_interstice_blocks.py
Deterministic: rerunning it leaves every file byte-identical. The colours are core.interstice.Room's.

Look (rules: blocky, room-coloured, thick; not the dark between's thin blue threads):
- A bundle block's long faces carry fine fibres along the Strand and one raised ridge; the ridge sits a quarter of
  the way further round every twist step (blockstate twist 0-3, stepping every 2 blocks along), so down a Strand the
  ridges climb round it in steps: the lay of a rope, drawn in blocks. Its ends show the cut fibres packed square.
- A binding is a band wrapped across the Strand, its edges rolled darker, a clasp of rivets, and a hairline of the
  room's glow along its middle.
- Each room puts its own grain in the fibre: wallpaper chevrons for Level 0, tile grout for the Pool Rooms, rivets
  for the Plenum, bark for the overworld, the Annex's ribs.
- The Stitch: torn end stone lips round a slit, staples across it (tinted the room's fibre, a slow taut-and-slack
  shimmer), and in the slit the room's glow (tinted), brighter and wider once it's unpicked.
"""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'relicforge')
TEX = os.path.join(ROOT, 'textures', 'block', 'interstice')
ITEM_TEX = os.path.join(ROOT, 'textures', 'item')
MODELS = os.path.join(ROOT, 'models', 'block', 'interstice')
ITEM_MODELS = os.path.join(ROOT, 'models', 'item')
STATES = os.path.join(ROOT, 'blockstates')

# core.interstice.Room: id, fibre, binding, glow, grain
ROOMS = [
    ('overworld', 0x5E8F36, 0x6B4A2B, 0xBFF07A, 'bark'),
    ('plenum', 0x3A3C42, 0xB08A3C, 0xFF8A3A, 'rivets'),
    ('lobby', 0xC9B45A, 0xEDEBDD, 0xFFF3B0, 'chevron'),
    ('parkade', 0x8A8A86, 0xD9B21E, 0xFFB347, 'hazard'),
    ('boiler_rooms', 0x7A3B2A, 0xB8733E, 0xFF6A2A, 'soot'),
    ('pool_rooms', 0xD8EEF0, 0x4FB7C4, 0x9FF6FF, 'grout'),
    ('mall', 0xCDB79A, 0xC2457A, 0xFF7FC4, 'fleck'),
    ('hotel', 0x6E1F2C, 0xC7A24A, 0xFFD27A, 'damask'),
    ('school', 0x4C6B4A, 0xE6E0CC, 0xD6FFB0, 'chalk'),
    ('library', 0x5A2A22, 0xD8C79E, 0xFFE6A8, 'tooling'),
    ('abyss', 0x2F5B3A, 0x15191C, 0x5CFFC8, 'wet'),
    ('annex', 0x242A33, 0x3C4654, 0x2E9BFF, 'ribs'),
]
FRAMES = 16


def rgb(c):
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255)


def shade(c, k):
    return tuple(max(0, min(255, int(round(v * k)))) for v in c)


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def save(img, path, animated=False, frametime=3):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    meta = path + '.mcmeta'
    if animated:
        with open(meta, 'w') as f:
            json.dump({'animation': {'frametime': frametime, 'interpolate': True}}, f, indent=2)
            f.write('\n')
    elif os.path.exists(meta):
        os.remove(meta)


def grain(kind, x, y, rng):
    """The room's own mark in the fibre, -1 to 1 (darker to lighter)."""
    if kind == 'chevron':
        return 0.18 if (x + abs((y % 8) - 4)) % 8 == 0 else 0
    if kind == 'grout':
        return -0.35 if x % 8 == 0 or y % 8 == 0 else 0
    if kind == 'rivets':
        return 0.35 if x % 8 == 3 and y % 8 == 3 else (-0.25 if x % 8 == 4 and y % 8 == 4 else 0)
    if kind == 'bark':
        return -0.22 if (x * 3 + y // 3) % 7 == 0 else 0
    if kind == 'hazard':
        return 0.2 if (x + y) % 8 < 2 else 0
    if kind == 'soot':
        return -0.3 if rng.random() < 0.12 else 0
    if kind == 'fleck':
        return 0.3 if rng.random() < 0.06 else (-0.15 if rng.random() < 0.06 else 0)
    if kind == 'damask':
        return 0.16 if (x % 8 - 4) ** 2 + (y % 8 - 4) ** 2 in (4, 5) else 0
    if kind == 'chalk':
        return 0.25 if rng.random() < 0.05 else 0
    if kind == 'tooling':
        return 0.2 if y % 8 == 1 or y % 8 == 6 else 0
    if kind == 'wet':
        return 0.35 if rng.random() < 0.05 else 0
    if kind == 'ribs':
        return 0.25 if x % 4 == 0 else (-0.2 if x % 4 == 2 else 0)
    return 0


def bundle_side(fibre, glow, kind, twist, seed):
    """A bundle's long face: fibres along it (x), one ridge across 4 px at a quarter-step of the twist."""
    rng = random.Random(seed)
    base = rgb(fibre)
    img = Image.new('RGBA', (16, 16))
    ridge0 = (twist * 4) % 16
    for y in range(16):
        line = 0.92 + 0.12 * math.sin(y * 2.1 + seed % 7) + rng.uniform(-0.03, 0.03)
        for x in range(16):
            k = line + rng.uniform(-0.05, 0.05)
            d = (y - ridge0) % 16
            if d < 4:  # the ridge: lit along its top, shadowed under
                k *= (1.22, 1.14, 1.04, 0.86)[d]
            elif d == 15 or d == 4:
                k *= 0.78
            k += grain(kind, x, y, rng)
            c = shade(base, k)
            if d == 1 and x % 5 == (twist + y) % 5:
                c = mix(c, rgb(glow), 0.18)
            img.putpixel((x, y), c + (255,))
    return img


def bundle_end(fibre, kind, seed):
    """A bundle's cut end: the fibres packed square, each a lighter core in a dark ring."""
    rng = random.Random(seed)
    base = rgb(fibre)
    img = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            cx, cy = x % 4 - 1.5, y % 4 - 1.5
            r = math.hypot(cx, cy)
            k = 1.1 - 0.3 * r + rng.uniform(-0.05, 0.05) + grain(kind, x, y, rng) * 0.5
            img.putpixel((x, y), shade(base, k) + (255,))
    return img


def binding_side(binding, glow, seed):
    """A binding's band, wrapped across the Strand (stripes across x), rolled edges, rivets, a hairline of glow."""
    rng = random.Random(seed)
    base = rgb(binding)
    img = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            k = 1.0 + rng.uniform(-0.04, 0.04)
            if x in (0, 15):
                k *= 0.62
            elif x in (1, 14):
                k *= 0.82
            elif x in (2, 13):
                k *= 1.12
            if y % 4 == 0:
                k *= 0.9
            c = shade(base, k)
            if x in (7, 8):
                c = mix(c, rgb(glow), 0.35)
            if x in (4, 11) and y % 8 == 4:
                c = shade(base, 1.45)
            if x in (4, 11) and y % 8 == 5:
                c = shade(base, 0.55)
            img.putpixel((x, y), c + (255,))
    return img


def binding_end(binding, glow, seed):
    rng = random.Random(seed)
    base = rgb(binding)
    img = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            ring = min(x, y, 15 - x, 15 - y)
            k = (0.62, 0.84, 1.12, 1.0, 0.92)[min(ring, 4)] + rng.uniform(-0.04, 0.04)
            c = shade(base, k)
            if ring == 3:
                c = mix(c, rgb(glow), 0.22)
            img.putpixel((x, y), c + (255,))
    return img


def staple():
    """The Stitch's staples, greyscale for the room's fibre tint: a highlight that slides along as they pull taut and slacken."""
    img = Image.new('RGBA', (16, 16 * FRAMES))
    for t in range(FRAMES):
        p = 0.5 + 0.5 * math.sin(t / FRAMES * 2 * math.pi)
        for y in range(16):
            for x in range(16):
                k = 0.62 + 0.18 * math.sin(x * 0.9 + y * 0.4)
                band = math.exp(-((x - 3 - 10 * p) ** 2) / 6.0)
                k += 0.38 * band
                if y % 4 == 0:
                    k *= 0.8
                v = max(0, min(255, int(255 * k)))
                img.putpixel((x, y + 16 * t), (v, v, v, 255))
    return img


def tear(open_):
    """The room's light in the slit, greyscale for the room's glow tint: a slow pulse, brighter open."""
    img = Image.new('RGBA', (16, 16 * FRAMES))
    for t in range(FRAMES):
        p = 0.5 + 0.5 * math.sin(t / FRAMES * 2 * math.pi)
        for y in range(16):
            for x in range(16):
                ripple = 0.5 + 0.5 * math.sin(y * 0.8 - t / FRAMES * 2 * math.pi * 2 + x * 0.3)
                k = (0.55 if not open_ else 0.78) + 0.2 * p * ripple + (0.15 if open_ else 0) * ripple
                v = max(0, min(255, int(255 * k)))
                img.putpixel((x, y + 16 * t), (v, v, v, 255))
    return img


def fibre_item():
    """A skein of cut fibre: a looped hank, room-neutral (greys and a dull gold)."""
    img = Image.new('RGBA', (16, 16))
    body = (154, 140, 110)
    for y in range(16):
        for x in range(16):
            cx, cy = x - 7.5, y - 7.5
            r = math.hypot(cx / 1.15, cy)
            if 3.0 <= r <= 6.6:
                k = 0.8 + 0.25 * math.sin(math.atan2(cy, cx) * 7 + r * 1.6)
                if r > 6.0 or r < 3.5:
                    k *= 0.7
                img.putpixel((x, y), shade(body, k) + (255,))
    for y in range(5, 11):  # the tie
        for x in (2, 3):
            img.putpixel((x, y), (92, 70, 46, 255))
    return img


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def cube(side, end):
    """Runs along x: its ends face east and west."""
    return {'parent': 'minecraft:block/cube', 'textures': {'particle': side, 'north': side, 'south': side, 'up': side,
                                                          'down': side, 'east': end, 'west': end}}


def box(frm, to, tex, tint=None, glow=False, cull=None, uv=None):
    faces = {}
    for f in ('north', 'south', 'east', 'west', 'up', 'down'):
        face = {'texture': tex}
        if tint is not None:
            face['tintindex'] = tint
        if cull and f in cull:
            face['cullface'] = f
        if uv:
            face['uv'] = uv(f)
        faces[f] = face
    el = {'from': frm, 'to': to, 'faces': faces}
    if glow:
        el['shade'] = False
        el['forge_data'] = {'block_light': 15, 'sky_light': 15}
    return el


def stitch_model(lower, staples, open_):
    """One half of the Stitch, facing north (its front looks -z): lips, the slit's light, the staples left in it."""
    els = []
    gap = 6 if open_ else 2  # half the slit's width
    # torn lips of end stone either side of the slit
    for side in (-1, 1):
        x0, x1 = (8 - gap - 3, 8 - gap) if side < 0 else (8 + gap, 8 + gap + 3)
        x0, x1 = max(0, x0), min(16, x1)
        jag = [(0, 6, 2.5), (6, 11, 1.5), (11, 16, 2.0)] if lower else [(0, 5, 2.0), (5, 12, 1.0), (12, 16, 2.5)]
        for y0, y1, depth in jag:
            els.append(box([x0, y0, 8 - depth], [x1, y1, 8 + depth], '#lip'))
    # the light in the slit
    els.append(box([8 - gap, 0, 7.5], [8 + gap, 16, 8.5], '#tear', tint=0, glow=True))
    # staples across it, bottom to top: (y, its index 0-5 counted from the Stitch's foot)
    for k, y in enumerate((2.5, 7.5, 12.5)):
        if k >= staples:
            continue
        els.append(box([8 - gap - 3.5, y, 6.25], [8 + gap + 3.5, y + 2, 9.75], '#staple', tint=1,
                       uv=lambda f: [0, 0, 16, 2] if f in ('north', 'south', 'up', 'down') else [0, 0, 3.5, 2]))
    return {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout',
            'textures': {'particle': 'minecraft:block/end_stone', 'lip': 'minecraft:block/end_stone',
                         'tear': 'relicforge:block/interstice/stitch_tear' + ('_open' if open_ else ''),
                         'staple': 'relicforge:block/interstice/stitch_staple'},
            'elements': els}


def main():
    variants_b, variants_w = {}, {}
    for i, (rid, fibre, binding, glow, kind) in enumerate(ROOMS):
        end_tex = 'relicforge:block/interstice/strand_%s_end' % rid
        save(bundle_end(fibre, kind, 1000 + i), os.path.join(TEX, 'strand_%s_end.png' % rid))
        for t in range(4):
            save(bundle_side(fibre, glow, kind, t, 100 * i + t), os.path.join(TEX, 'strand_%s_%d.png' % (rid, t)))
            write(os.path.join(MODELS, 'strand_bundle_%s_%d.json' % (rid, t)),
                  cube('relicforge:block/interstice/strand_%s_%d' % (rid, t), end_tex))
            for axis in ('x', 'z'):
                v = {'model': 'relicforge:block/interstice/strand_bundle_%s_%d' % (rid, t)}
                if axis == 'z':
                    v['y'] = 90
                variants_b['axis=%s,room=%s,twist=%d' % (axis, rid, t)] = v
        save(binding_side(binding, glow, 2000 + i), os.path.join(TEX, 'binding_%s.png' % rid))
        save(binding_end(binding, glow, 3000 + i), os.path.join(TEX, 'binding_%s_end.png' % rid))
        write(os.path.join(MODELS, 'strand_binding_%s.json' % rid),
              cube('relicforge:block/interstice/binding_%s' % rid, 'relicforge:block/interstice/binding_%s_end' % rid))
        for axis in ('x', 'z'):
            v = {'model': 'relicforge:block/interstice/strand_binding_%s' % rid}
            if axis == 'z':
                v['y'] = 90
            variants_w['axis=%s,room=%s' % (axis, rid)] = v
    write(os.path.join(STATES, 'strand_bundle.json'), {'variants': variants_b})
    write(os.path.join(STATES, 'strand_binding.json'), {'variants': variants_w})

    # the Stitch
    save(staple(), os.path.join(TEX, 'stitch_staple.png'), animated=True, frametime=4)
    save(tear(False), os.path.join(TEX, 'stitch_tear.png'), animated=True, frametime=3)
    save(tear(True), os.path.join(TEX, 'stitch_tear_open.png'), animated=True, frametime=2)
    for half in ('lower', 'upper'):
        for n in range(4):
            write(os.path.join(MODELS, 'stitch_%s_%d.json' % (half, n)), stitch_model(half == 'lower', n, False))
        write(os.path.join(MODELS, 'stitch_%s_open.json' % half), stitch_model(half == 'lower', 0, True))
    variants_s = {}
    rot = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
    for facing, y in rot.items():
        for half in ('lower', 'upper'):
            for picked in range(7):
                for open_ in (False, True):
                    left = 6 - picked
                    n = min(3, left) if half == 'lower' else max(0, left - 3)
                    m = 'stitch_%s_open' % half if open_ else 'stitch_%s_%d' % (half, n)
                    v = {'model': 'relicforge:block/interstice/' + m}
                    if y:
                        v['y'] = y
                    variants_s['facing=%s,half=%s,open=%s,picked=%d' % (facing, half, 'true' if open_ else 'false', picked)] = v
    write(os.path.join(STATES, 'stitch.json'), {'variants': variants_s})

    # the strand fibre item (cut from a bundle; a Stitch's toll)
    save(fibre_item(), os.path.join(ITEM_TEX, 'strand_fibre.png'))
    write(os.path.join(ITEM_MODELS, 'strand_fibre.json'), {'parent': 'minecraft:item/generated',
                                                           'textures': {'layer0': 'relicforge:item/strand_fibre'}})
    for b in ('strand_bundle', 'strand_binding'):
        rid = 'lobby'
        model = 'strand_bundle_%s_0' % rid if b == 'strand_bundle' else 'strand_binding_%s' % rid
        write(os.path.join(ITEM_MODELS, b + '.json'), {'parent': 'relicforge:block/interstice/' + model})


if __name__ == '__main__':
    main()
