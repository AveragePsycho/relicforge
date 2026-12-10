#!/usr/bin/env python3
"""Assemblies step 3c: worn armour shows the fittings it's made of. Run from the repo root:
    python3 tools/gen_fitting_armor.py

Every worn artifact style (tools/gen_armor_model.py) keeps vanilla's armour shell with vanilla's UVs, so a fitting can
be painted onto the shell once for every style: textures/models/armor/fitting/<part>_<slot>_<shape>.png, greyscale,
drawn over the worn piece by client.armor.FittingArmorLayer in the fitting's material colour. 64 x 64, and a 128 x 128
copy (_128) for the styles whose slot texture is that size (the drawing sits in the same pixels; the UVs are pixels).

  padding  a band where the lining shows: the helm's rim, the collar and cuffs, the tops of the legs, the boot tops
           (quilted: stitched diamonds; felt: plain; fur: a ragged tufted edge)
  straps   a chin strap, a baldric across the chest, thigh straps, ankle straps (buckled, laced, riveted)
  gem      a stone on the brow, the breast, the belt, each toe (round, square, marquise)
  inlay    lines on the shell: round the helm, down the chest and arms, down each leg, round the boots
           (line, scroll, runic)
Deterministic.
"""
import os
from PIL import Image

OUT = 'src/main/resources/assets/relicforge/textures/models/armor/fitting'
SHAPES = {'padding': ['quilted', 'felt', 'fur'], 'straps': ['buckled', 'laced', 'riveted'],
          'gem': ['round', 'square', 'marquise'], 'inlay': ['line', 'scroll', 'runic']}

# Vanilla armour faces (u, v, w, h).
HEAD = {'top': (8, 0, 8, 8), 'right': (0, 8, 8, 8), 'front': (8, 8, 8, 8), 'left': (16, 8, 8, 8), 'back': (24, 8, 8, 8)}
BODY = {'right': (16, 20, 4, 12), 'front': (20, 20, 8, 12), 'left': (28, 20, 4, 12), 'back': (32, 20, 8, 12)}
ARM = {'right': (40, 20, 4, 12), 'front': (44, 20, 4, 12), 'left': (48, 20, 4, 12), 'back': (52, 20, 4, 12)}
LEG = {'right': (0, 20, 4, 12), 'front': (4, 20, 4, 12), 'left': (8, 20, 4, 12), 'back': (12, 20, 4, 12)}
SIDES = ['right', 'front', 'left', 'back']

class P:
    def __init__(self):
        self.im = Image.new('RGBA', (64, 64), (0, 0, 0, 0))

    def px(self, x, y, v, a=255):
        if 0 <= x < 64 and 0 <= y < 64:
            self.im.putpixel((x, y), (v, v, v, a))

    def rect(self, x0, y0, w, h, v):
        for y in range(y0, y0 + h):
            for x in range(x0, x0 + w):
                self.px(x, y, v)

def ring(faces, row):
    """The pixels of one row round a box's four sides, in order: (x, y, k) with k counting along."""
    out, k = [], 0
    for s in SIDES:
        u, v, w, h = faces[s]
        if w == 0:
            continue
        for i in range(w):
            out.append((u + i, v + row, k)); k += 1
    return out

def band(p, faces, rows, shape, top=True):
    """A padding band over the first (or last) rows of a box's sides."""
    for r in range(rows):
        row = r if top else faces['front'][3] - 1 - r
        for x, y, k in ring(faces, row):
            if shape == 'quilted':
                v = 150 if (k + r) % 3 == 0 else 225
            elif shape == 'felt':
                v = 210 + ((k * 7 + r * 3) % 5) * 4
            else:                                               # fur: the last row tufts
                if r == rows - 1 and k % 2:
                    continue
                v = 235 if r == rows - 1 else 196 + (k * 5 % 3) * 10
            p.px(x, y, v)

def stripe_down(p, face, col, rows, shape, v=232):
    u, v0, w, h = face
    r0, r1 = rows
    for y in range(v0 + r0, v0 + r1):
        i = y - v0 - r0
        if shape == 'scroll' and i % 3 == 2:
            continue
        if shape == 'runic' and i % 4 == 3:
            continue
        p.px(u + col, y, v)
        if shape == 'runic' and i % 4 == 0:
            p.px(u + col + 1, y, v - 30)

def stripe_round(p, faces, row, shape):
    for x, y, k in ring(faces, row):
        if shape == 'scroll' and k % 3 == 2:
            continue
        if shape == 'runic':
            if k % 4 == 3:
                continue
            if k % 4 == 0:
                p.px(x, y - 1, 200)
        p.px(x, y, 232)

def strap_round(p, faces, row, shape):
    for x, y, k in ring(faces, row):
        p.px(x, y, 196); p.px(x, y + 1, 176)
        if shape == 'riveted' and k % 3 == 1:
            p.px(x, y, 245)
        if shape == 'laced' and k % 2:
            p.px(x, y, 236); p.px(x, y + 1, 150)
    if shape == 'buckled':
        u, v, w, h = faces['front']
        bx = u + w // 2 - 1
        p.rect(bx, v + row - 1, 3, 4, 245)
        p.px(bx + 1, v + row, 120); p.px(bx + 1, v + row + 1, 120)

def baldric(p, face, shape, flip=False):
    u, v, w, h = face
    for i in range(h):
        t = i / (h - 1)
        x = u + round((1 - t if flip else t) * (w - 2))
        for dx in (0, 1):
            val = 200 if dx == 0 else 176
            if shape == 'riveted' and i % 3 == 1 and dx == 0:
                val = 245
            if shape == 'laced' and (i + dx) % 2:
                val = 236
            p.px(x + dx, v + i, val)
    if shape == 'buckled':
        cx, cy = u + w // 2 - 1, v + h // 2 - 1
        p.rect(cx, cy, 3, 3, 245); p.px(cx + 1, cy + 1, 120)

def gem(p, cx, cy, shape):
    if shape == 'square':
        pts = [(x, y) for x in range(-1, 2) for y in range(-1, 2)]
    elif shape == 'marquise':
        pts = [(0, y) for y in range(-2, 3)] + [(-1, 0), (1, 0), (-1, -1), (1, 1)]
    else:
        pts = [(0, -1), (-1, 0), (0, 0), (1, 0), (0, 1)]
    for x, y in pts:
        p.px(cx + x, cy + y, 230)
    p.px(cx, cy, 252)
    p.px(cx - (1 if shape != 'marquise' else 0), cy - 1, 255)

def draw(part, slot, shape):
    p = P()
    if slot == 'padding':
        if part == 'head':
            band(p, {k: v for k, v in HEAD.items() if k != 'front'} | {'front': (8, 8, 0, 8)}, 2, shape, top=False)  # the face stays open
        elif part == 'chest':
            band(p, BODY, 2, shape); band(p, ARM, 2, shape, top=False)
        elif part == 'legs':
            band(p, LEG, 2, shape)
        else:
            band(p, {s: (u, 25, w, 7) for s, (u, v, w, h) in LEG.items()}, 2, shape)
    elif slot == 'straps':
        if part == 'head':
            for s in ('right', 'left'):
                u, v, w, h = HEAD[s]
                for y in range(v + 3, v + h):
                    p.px(u + 4, y, 200); p.px(u + 5, y, 176)
                if shape == 'buckled':
                    p.rect(u + 3, v + 5, 3, 2, 245)
                if shape == 'riveted':
                    p.px(u + 4, v + 4, 245); p.px(u + 4, v + 7, 245)
        elif part == 'chest':
            baldric(p, BODY['front'], shape); baldric(p, BODY['back'], shape, flip=True)
        elif part == 'legs':
            strap_round(p, LEG, 4, shape)
        else:
            strap_round(p, LEG, 9, shape)
    elif slot == 'gem':
        if part == 'head':
            gem(p, 12, 10, shape)
        elif part == 'chest':
            gem(p, 24, 23, shape)
        elif part == 'legs':
            gem(p, 24, 29, shape)
        else:
            gem(p, 6, 30, shape)
    elif slot == 'inlay':
        if part == 'head':
            stripe_round(p, HEAD, 3, shape)
        elif part == 'chest':
            stripe_down(p, BODY['front'], 1, (2, 11), shape); stripe_down(p, BODY['front'], 6, (2, 11), shape)
            for s in ('right', 'left'):
                stripe_down(p, ARM[s], 2, (2, 10), shape)
        elif part == 'legs':
            for s in ('right', 'left'):
                stripe_down(p, LEG[s], 2, (1, 8), shape)
        else:
            stripe_round(p, LEG, 7, shape)
    return p.im

def main():
    os.makedirs(OUT, exist_ok=True)
    n = 0
    for part in ('head', 'chest', 'legs', 'feet'):
        for slot, shapes in SHAPES.items():
            for shape in shapes:
                im = draw(part, slot, shape)
                im.save(f'{OUT}/{part}_{slot}_{shape}.png')
                big = Image.new('RGBA', (128, 128), (0, 0, 0, 0)); big.paste(im, (0, 0))
                big.save(f'{OUT}/{part}_{slot}_{shape}_128.png')
                n += 1
    print(f'ok: {n} overlays')

if __name__ == '__main__':
    main()
