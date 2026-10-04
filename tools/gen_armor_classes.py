#!/usr/bin/env python3
"""Worn textures for the light armour classes (cloth, leather, chain mail). Run from anywhere:
python3 tools/gen_armor_classes.py

The plated classes (scale, plate, heavy plate) are worn as the 3D model of tools/gen_armor_model.py;
the light ones sit close to the body on vanilla's own armour model (client.armor.ArtifactArmorModels
hands back the original), so these are 64x32 textures in vanilla's layout:
- textures/models/armor/artifact_<slot>_<class>.png, greyscale, multiplied by the material colour
  (artifact.ArtifactColors; leather blends it with a hide brown);
- textures/models/armor/artifact_<slot>_<class>_overlay_<rarity>.png, the rank trim pre-coloured,
  richer for higher ranks (a hem, then seams, then studs);
- tools/preview/armor_classes.png, a flat contact sheet of every base and its Mythic overlay.

Deterministic: rerunning it rewrites the same files.
"""
import os, random, sys
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from gen_armor_model import rank_colours, RARITIES, face_rects, clamp  # noqa: E402

MOD = os.path.dirname(HERE)
ARMOR = f'{MOD}/src/main/resources/assets/relicforge/textures/models/armor'
PREVIEW = f'{HERE}/preview/armor_classes.png'
W, H = 64, 32
COLOURS = rank_colours()

# Vanilla's armour boxes (texOffs, size w h d) on the 64x32 sheet.
BOX = {'head': ((0, 0), (8, 8, 8)), 'body': ((16, 16), (8, 12, 4)), 'arm': ((40, 16), (4, 12, 4)), 'leg': ((0, 16), (4, 12, 4))}
SIDES = ('west', 'north', 'east', 'south')   # north is the front


class Sheet:
    def __init__(self, seed):
        self.base = Image.new('RGBA', (W, H), (0, 0, 0, 0))
        self.over = {r: Image.new('RGBA', (W, H), (0, 0, 0, 0)) for r in RARITIES}
        self.rnd = random.Random(seed)

    def faces(self, box, faces=SIDES + ('top', 'bottom')):
        R = face_rects(*BOX[box])
        return [(f, R[f]) for f in faces]

    def fill(self, box, stuff, rows=None, faces=SIDES + ('top', 'bottom'), skip=None):
        """Paints `stuff` (a function of x, y, i, j, face -> grey) over each face's rows (side faces
        only; top and bottom whole), leaving out the face-local pixels `skip(face, i, j)` names."""
        for f, (x0, y0, w, h) in self.faces(box, faces):
            for j in range(h):
                if rows and f in SIDES and not (rows[0] <= j < rows[1]): continue
                for i in range(w):
                    if skip and skip(f, i, j): continue
                    v = stuff(x0 + i, y0 + j, i, j, f)
                    self.base.putpixel((x0 + i, y0 + j), (clamp(v),) * 3 + (255,))

    def shade(self, box, f, i, j, dv):
        """Darkens or lightens one painted pixel (seams, laces, belts)."""
        (x0, y0, w, h) = face_rects(*BOX[box])[f]
        if not (0 <= i < w and 0 <= j < h): return
        p = self.base.getpixel((x0 + i, y0 + j))
        if p[3]: self.base.putpixel((x0 + i, y0 + j), (clamp(p[0] + dv),) * 3 + (255,))

    def trim(self, box, f, i, j, rank_from=0, gem=False):
        """Rank colour at face-local (i, j) for every rank at or above rank_from."""
        (x0, y0, w, h) = face_rects(*BOX[box])[f]
        if not (0 <= i < w and 0 <= j < h): return
        for k, r in enumerate(RARITIES):
            if k < rank_from: continue
            c = COLOURS[r]
            fct = 1.25 if gem else 0.78 + 0.05 * k
            col = tuple(clamp(c[n] * fct + (255 - c[n]) * max(0, fct - 1) * 0.6) for n in range(3))
            self.over[r].putpixel((x0 + i, y0 + j), col + (255,))

    def band(self, box, j, rank_from=0, every=1, faces=SIDES):
        """A rank-coloured row round the box's sides (every n-th pixel for stitching)."""
        for f, (x0, y0, w, h) in self.faces(box, faces):
            for i in range(w):
                if (i + j) % every == 0: self.trim(box, f, i, j, rank_from)

    def save(self, name):
        self.base.save(f'{ARMOR}/artifact_{name}.png')
        for r in RARITIES: self.over[r].save(f'{ARMOR}/artifact_{name}_overlay_{r}.png')


# --- the stuff --------------------------------------------------------------------------------------

def weave(rnd):
    """Plain-woven cloth: threads over and under, a faint slub every few threads, soft folds."""
    def f(x, y, i, j, face):
        return 186 + (12 if (x + y) % 2 == 0 else -8) + (6 if x % 5 == 0 else 0) - (10 if face == 'bottom' else 0) + rnd.randint(-4, 4)
    return f

def hide(rnd):
    """Leather: a broad grain, creases, lighter where it's worn."""
    def f(x, y, i, j, face):
        crease = -22 if (x * 3 + y * 5) % 13 == 0 else 0
        return 168 + crease + (10 if (x // 2 + y // 3) % 3 == 0 else 0) + rnd.randint(-5, 5)
    return f

def rings(rnd):
    """Mail: rows of interlocked rings, a bright arc over a dark hole, rows offset by half a ring."""
    def f(x, y, i, j, face):
        rx = (x + (1 if y % 2 else 0)) % 2
        return (214 if rx == 0 else 138) + (12 if y % 2 == 0 else -6) + rnd.randint(-5, 5)
    return f


def face_open(f, i, j):
    """The face left bare by a hood or coif: the front, below the brow, inside the cheeks."""
    return f == 'north' and 2 <= j <= 6 and 1 <= i <= 6

# --- cloth ------------------------------------------------------------------------------------------

def cloth_head():
    S = Sheet(101); st = weave(S.rnd)
    S.fill('head', st, faces=SIDES + ('top',), skip=face_open)
    for i in range(8): S.shade('head', 'north', i, 1, -18)                 # the brow fold
    for i in range(1, 7): S.trim('head', 'north', i, 1)                    # hem round the face
    for j in range(2, 8): S.trim('head', 'north', 0, j); S.trim('head', 'north', 7, j)
    S.band('head', 7, 2)                                                     # a hem at the neck
    for i in (3, 4): S.trim('head', 'north', i, 0, 4, gem=True)              # a circlet stone
    return S

def cloth_chest():
    S = Sheet(102); st = weave(S.rnd)
    S.fill('body', st); S.fill('arm', st)
    for j in range(1, 12): S.shade('body', 'north', 3, j, -24); S.shade('body', 'north', 4, j, -10)  # the front opening
    for f in SIDES:
        for i in range(8): S.shade('body', f, i, 8, -30)                    # the sash
        for i in range(4): S.shade('arm', f, i, 11, -14)                    # wide cuffs
    S.band('body', 8)                                                        # sash in the rank's colour
    for i in range(2, 6): S.trim('body', 'north', i, 0)                      # collar
    S.band('arm', 11, 1)                                                     # cuffs
    S.band('arm', 10, 3, every=2)
    for j in (2, 4, 6): S.trim('body', 'north', 3, j, 2)                     # clasps down the front
    S.trim('body', 'north', 4, 0, 4, gem=True)
    return S

def cloth_legs():
    S = Sheet(103); st = weave(S.rnd)
    S.fill('body', st, rows=(8, 12), faces=SIDES)
    S.fill('leg', st, faces=SIDES)
    for f in SIDES:
        for i in range(4): S.shade('leg', f, i, 11, -26)                    # gathered at the ankle
    S.band('body', 9); S.band('body', 10, 2, every=2)                        # sash
    S.band('leg', 10, 1)
    S.trim('body', 'north', 5, 10, 3); S.trim('body', 'north', 5, 11, 3)    # knot tail
    return S

def cloth_feet():
    S = Sheet(104); st = weave(S.rnd)
    S.fill('leg', st, rows=(9, 12), faces=SIDES + ('bottom',))
    for f in SIDES:
        for i in range(4): S.shade('leg', f, i, 11, -20)                    # sole
    S.band('leg', 9, 0, every=2)
    S.trim('leg', 'north', 1, 10, 3); S.trim('leg', 'north', 2, 10, 3)
    return S

# --- leather ----------------------------------------------------------------------------------------

def leather_head():
    S = Sheet(201); st = hide(S.rnd)
    S.fill('head', st, rows=(0, 3), faces=SIDES)
    S.fill('head', st, faces=('top',))
    for f in SIDES:
        for i in range(8): S.shade('head', f, i, 2, -26)                    # band
    for j in range(8): S.shade('head', 'top', 3, j, -20); S.shade('head', 'top', 4, j, 10)  # seam over the crown
    S.band('head', 2, 0, every=2)                                            # band stitching
    S.trim('head', 'north', 3, 1, 3, gem=True)
    return S

def leather_chest():
    S = Sheet(202); st = hide(S.rnd)
    S.fill('body', st); S.fill('arm', st, rows=(0, 5))
    S.fill('arm', st, faces=('top',))
    for j in range(1, 8):                                                    # the laced front
        S.shade('body', 'north', 3, j, -30); S.shade('body', 'north', 4, j, -30)
    for f in SIDES:
        for i in range(8): S.shade('body', f, i, 9, -38); S.shade('body', f, i, 10, -38)  # belt
        for i in range(4): S.shade('arm', f, i, 4, -20)                     # sleeve hem
    for j in (2, 4, 6): S.trim('body', 'north', 3, j, 1); S.trim('body', 'north', 4, j + 1, 1)  # laces
    S.trim('body', 'north', 3, 9); S.trim('body', 'north', 4, 9); S.trim('body', 'north', 3, 10); S.trim('body', 'north', 4, 10)  # buckle
    S.band('arm', 4, 2, every=2)
    S.band('body', 11, 3, every=2)
    return S

def leather_legs():
    S = Sheet(203); st = hide(S.rnd)
    S.fill('body', st, rows=(9, 12), faces=SIDES)
    S.fill('leg', st, rows=(0, 11), faces=SIDES)
    for f in SIDES:
        for i in range(8): S.shade('body', f, i, 10, -36)                   # belt
    for i in range(4):                                                       # knee patches
        for j in (4, 5, 6): S.shade('leg', 'north', i, j, -16)
    S.trim('body', 'north', 3, 10); S.trim('body', 'north', 4, 10)            # buckle
    S.band('leg', 4, 1, every=2, faces=('north',))
    S.band('leg', 10, 2, every=2)
    S.trim('leg', 'west', 1, 2, 3); S.trim('leg', 'east', 2, 2, 3)            # side studs
    return S

def leather_feet():
    S = Sheet(204); st = hide(S.rnd)
    S.fill('leg', st, rows=(6, 12), faces=SIDES + ('bottom',))
    for f in SIDES:
        for i in range(4): S.shade('leg', f, i, 6, -24); S.shade('leg', f, i, 11, -34)  # cuff, sole
    for j in (7, 8, 9): S.shade('leg', 'north', 1, j, -26); S.shade('leg', 'north', 2, j, -26)  # laces
    S.band('leg', 6, 0, every=2)
    S.trim('leg', 'north', 1, 8, 2); S.trim('leg', 'north', 2, 8, 2)
    S.trim('leg', 'west', 1, 9, 4, gem=True); S.trim('leg', 'east', 2, 9, 4, gem=True)
    return S

# --- chain mail ------------------------------------------------------------------------------------

def chain_head():
    S = Sheet(301); st = rings(S.rnd)
    S.fill('head', st, faces=SIDES + ('top',), skip=face_open)
    for i in range(8): S.shade('head', 'north', i, 1, -40)                  # brow strap
    for i in range(1, 7): S.trim('head', 'north', i, 1, 1)
    S.band('head', 7, 0, every=2)                                            # the ringed edge
    S.trim('head', 'north', 3, 0, 3, gem=True); S.trim('head', 'north', 4, 0, 3, gem=True)
    return S

def chain_chest():
    S = Sheet(302); st = rings(S.rnd)
    S.fill('body', st); S.fill('arm', st, rows=(0, 8))
    S.fill('arm', st, faces=('top',))
    for f in SIDES:
        for i in range(8): S.shade('body', f, i, 9, -60)                    # belt
    S.trim('body', 'north', 3, 9, 1); S.trim('body', 'north', 4, 9, 1)
    S.band('body', 11, 0, every=2)                                           # hem
    S.band('arm', 7, 2, every=2)                                             # sleeve edge
    for i in range(2, 6): S.trim('body', 'north', i, 0, 3)                   # collar
    return S

def chain_legs():
    S = Sheet(303); st = rings(S.rnd)
    S.fill('body', st, rows=(9, 12), faces=SIDES)
    S.fill('leg', st, faces=SIDES)
    for f in SIDES:
        for i in range(8): S.shade('body', f, i, 10, -60)                   # belt
    for i in range(4):
        for j in (4, 5): S.shade('leg', 'north', i, j, -30)                  # padded knee
    S.trim('body', 'north', 3, 10); S.trim('body', 'north', 4, 10)
    S.band('leg', 11, 2, every=2)
    return S

def chain_feet():
    S = Sheet(304); st = rings(S.rnd)
    S.fill('leg', st, rows=(7, 12), faces=SIDES + ('bottom',))
    for f in SIDES:
        for i in range(4): S.shade('leg', f, i, 11, -60); S.shade('leg', f, i, 9, -40)  # sole, strap
    S.band('leg', 7, 0, every=2)
    S.trim('leg', 'north', 1, 9, 2); S.trim('leg', 'north', 2, 9, 2)
    return S


SHEETS = {
    'head_cloth': cloth_head, 'chest_cloth': cloth_chest, 'legs_cloth': cloth_legs, 'feet_cloth': cloth_feet,
    'head_leather': leather_head, 'chest_leather': leather_chest, 'legs_leather': leather_legs, 'feet_leather': leather_feet,
    'head_chain': chain_head, 'chest_chain': chain_chest, 'legs_chain': chain_legs, 'feet_chain': chain_feet,
}
TONE = {'cloth': (196, 60, 60), 'leather': (154, 102, 64), 'chain': (216, 216, 216)}


def preview(sheets):
    """Each base tinted as in game (cloth in a red dye, leather its own brown, mail iron), Mythic trim over it, x4."""
    k = 4
    rows = []
    for name, S in sheets.items():
        tone = TONE[name.split('_')[1]]
        im = Image.new('RGBA', (W, H), (60, 60, 66, 255))
        tinted = Image.new('RGBA', (W, H))
        for y in range(H):
            for x in range(W):
                p = S.base.getpixel((x, y))
                if p[3]: tinted.putpixel((x, y), tuple(p[0] * tone[n] // 255 for n in range(3)) + (255,))
        im.alpha_composite(tinted); im.alpha_composite(S.over['mythic'])
        rows.append((name, im.resize((W * k, H * k), Image.NEAREST)))
    out = Image.new('RGBA', (3 * (W * k + 8) + 8, 4 * (H * k + 22) + 8), (30, 30, 34, 255))
    d = ImageDraw.Draw(out)
    order = ['head', 'chest', 'legs', 'feet']
    for col, cls in enumerate(['cloth', 'leather', 'chain']):
        for row, slot in enumerate(order):
            name = f'{slot}_{cls}'
            img = dict(rows)[name]
            x = 8 + col * (W * k + 8); y = 8 + row * (H * k + 22)
            out.alpha_composite(img, (x, y + 14)); d.text((x, y), name, fill=(220, 220, 220, 255))
    out.save(PREVIEW)


def main():
    sheets = {}
    for name, fn in SHEETS.items():
        S = fn(); S.save(name); sheets[name] = S
    preview(sheets)
    print(f'wrote {len(SHEETS)} textures and {len(SHEETS) * len(RARITIES)} overlays')


if __name__ == '__main__':
    main()
