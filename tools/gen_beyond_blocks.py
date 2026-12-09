#!/usr/bin/env python3
"""Textures, models and blockstates for the dark between's blocks (Archivist Act 2):
the threads (lit, dead, the Archivist's own pale one), the anchors' knots, and the Font's light.

Run from the repo root: python3 tools/gen_beyond_blocks.py
Glow layers are drawn full-bright (forge_data) and animate on the Blight's beat: 20 frames of 2 ticks = 40 ticks.
"""
import json, math, os, random
from PIL import Image
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'relicforge')
TEX = os.path.join(ROOT, 'textures', 'block')
MODELS = os.path.join(ROOT, 'models', 'block')
STATES = os.path.join(ROOT, 'blockstates')
FRAMES = 20
ANNEX = (0x2E, 0x9B, 0xFF)
PALE = (255, 240, 205)


def save(img, name, animated=False, frametime=2):
    img.save(os.path.join(TEX, name + '.png'))
    meta = os.path.join(TEX, name + '.png.mcmeta')
    if animated:
        with open(meta, 'w') as f:
            json.dump({'animation': {'frametime': frametime, 'interpolate': True}}, f, indent=2)
    elif os.path.exists(meta):
        os.remove(meta)


def beat(t):
    """The Blight's swell, 0 to 1 over a frame index: quick rise, slow fall."""
    p = t / FRAMES
    return math.exp(-((p - 0.18) % 1.0) * 5.0)


def strands(dark):
    """A cable seen from any side: strands twisted along it, dark between."""
    rng = random.Random(7 if dark else 3)
    img = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            twist = math.sin((x + y * 0.6) * 0.9) * 0.5 + 0.5
            n = rng.random() * 0.08
            k = (0.10 + 0.10 * twist + n) if not dark else (0.16 + 0.08 * twist + n)
            c = (int(k * 255 * 0.9), int(k * 255 * 0.88), int(k * 255 * (1.15 if not dark else 1.0)))
            img.putpixel((x, y), c + (255,))
    return img


def filaments(colour, animated):
    """The lit filaments in the cable: diagonal lines, a pulse running along them on the beat."""
    frames = FRAMES if animated else 1
    img = Image.new('RGBA', (16, 16 * frames))
    for t in range(frames):
        b = beat(t) if animated else 0.6
        for y in range(16):
            for x in range(16):
                d = ((x + y * 0.6) % 5.0)
                line = max(0.0, 1 - abs(d - 2.5) / 0.9)
                run = 0.5 + 0.5 * math.cos((x / 16.0 - t / frames) * 2 * math.pi) if animated else 1
                a = line * (0.45 + 0.55 * b * run)
                if a <= 0.02:
                    continue
                c = tuple(min(255, int(v * (0.7 + 0.5 * a))) for v in colour)
                img.putpixel((x, y + 16 * t), c + (int(255 * min(1, a * 1.3)),))
    return img


def knot(base):
    rng = random.Random(11)
    img = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            if base:
                cx, cy = x - 7.5, y - 7.5
                r = math.hypot(cx, cy)
                hexy = (abs(cx) + abs(cy) * 0.6) % 4 < 0.9
                k = 0.07 + 0.05 * rng.random() + (0.06 if hexy else 0)
                img.putpixel((x, y), (int(k * 230), int(k * 210), int(k * 290)) + (255,))
    if base:
        return img
    frames = Image.new('RGBA', (16, 16 * FRAMES))
    for t in range(FRAMES):
        b = beat(t)
        for y in range(16):
            for x in range(16):
                cx, cy = x - 7.5, y - 7.5
                r = math.hypot(cx, cy)
                core = max(0.0, 1 - r / (3.2 + 1.2 * b))
                ray = max(0.0, 1 - min(abs(cx), abs(cy)) / 0.8) * max(0.0, 1 - r / 8.5)
                a = min(1.0, core * 1.4 + ray * (0.5 + 0.5 * b))
                if a < 0.03:
                    continue
                c = tuple(min(255, int(v + (255 - v) * core * 0.6)) for v in ANNEX)
                frames.putpixel((x, y + 16 * t), c + (int(255 * a),))
    return frames


def font():
    frames = 32
    img = Image.new('RGBA', (16, 16 * frames))
    for t in range(frames):
        for y in range(16):
            for x in range(16):
                s = math.sin((x * 0.5 + t * 2 * math.pi / frames) ) * math.cos((y * 0.45 - t * 2 * math.pi / frames))
                k = 0.82 + 0.18 * s
                c = (int(255 * k), int(250 * k), int(232 * k))
                img.putpixel((x, y + 16 * t), c + (int(255 * (0.62 + 0.2 * s)),))
    return img


def cube(base, glow=None, render='cutout', glow_tint=False):
    faces = ['down', 'up', 'north', 'south', 'west', 'east']
    els = [{'from': [0, 0, 0], 'to': [16, 16, 16],
            'faces': {f: {'texture': '#base', 'cullface': f} for f in faces}}]
    tex = {'particle': '#base', 'base': base}
    if glow:
        tex['glow'] = glow
        els.append({'from': [-0.01, -0.01, -0.01], 'to': [16.01, 16.01, 16.01], 'shade': False,
                    'forge_data': {'block_light': 15, 'sky_light': 15},
                    'faces': {f: {'texture': '#glow', 'cullface': f} for f in faces}})
    return {'parent': 'block/block', 'render_type': 'minecraft:' + render, 'textures': tex, 'elements': els}


def write(path, obj):
    with open(path, 'w') as f:
        json.dump(tidy(obj), f, indent=2)
        f.write('\n')


def main():
    save(strands(False), 'beyond_thread')
    save(strands(True), 'beyond_thread_dead')
    save(filaments(ANNEX, True), 'beyond_thread_glow', animated=True)
    save(filaments(PALE, True), 'beyond_thread_pale_glow', animated=True, frametime=3)
    save(knot(True), 'anchor_knot')
    save(knot(False), 'anchor_knot_glow', animated=True)
    save(font(), 'font_light', animated=True, frametime=3)

    write(os.path.join(MODELS, 'beyond_thread.json'), cube('relicforge:block/beyond_thread', 'relicforge:block/beyond_thread_glow'))
    write(os.path.join(MODELS, 'beyond_thread_dead.json'), cube('relicforge:block/beyond_thread_dead'))
    write(os.path.join(MODELS, 'beyond_thread_pale.json'), cube('relicforge:block/beyond_thread', 'relicforge:block/beyond_thread_pale_glow'))
    import qa_booth_fixes   # photo booth 2026-12-07: a core bound in lit thread, strands out through each face
    qa_booth_fixes.knot()
    font_model = cube('relicforge:block/font_light', render='translucent')
    font_model['elements'][0]['shade'] = False
    font_model['elements'][0]['forge_data'] = {'block_light': 15, 'sky_light': 15}
    write(os.path.join(MODELS, 'font_light.json'), font_model)

    variants = {}
    for a in range(10):
        for lit in (False, True):
            m = 'beyond_thread_pale' if a == 9 else 'beyond_thread' if lit else 'beyond_thread_dead'
            variants['anchor=%d,lit=%s' % (a, 'true' if lit else 'false')] = {'model': 'relicforge:block/' + m}
    write(os.path.join(STATES, 'beyond_thread.json'), {'variants': variants})
    write(os.path.join(STATES, 'anchor_knot.json'), {'variants': {'': {'model': 'relicforge:block/anchor_knot'}}})
    write(os.path.join(STATES, 'font_light.json'), {'variants': {'': {'model': 'relicforge:block/font_light'}}})


if __name__ == '__main__':
    main()
