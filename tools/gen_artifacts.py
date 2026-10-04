#!/usr/bin/env python3
"""Artifact art (depth pass, step 3): greyscale item icons tinted in game (layer 0 by material,
layer 1 by rank), bow pull frames, the Facsimile and Mutant part items, empty trinket-slot
outlines, the shared armour layers (greyscale, tinted per piece) and every item model.
Deterministic. Run from the repo root: python3 tools/gen_artifacts.py"""
import json, os, random
from PIL import Image

ROOT = 'src/main/resources/assets/relicforge'
TEX = ROOT + '/textures/item/artifact'
MODELS = ROOT + '/models/item'

# Body shades (tinted by material) and accent shades (tinted by rank).
BODY = {'o': 70, '-': 125, '#': 175, '+': 225, '=': 150}
ACCENT = {'*': 215, '^': 255}

def sprite(rows):
    assert len(rows) == 16, len(rows)
    for r in rows: assert len(r) == 16, (r, len(r))
    body = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    acc = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c in BODY: v = BODY[c]; body.putpixel((x, y), (v, v, v, 255))
            elif c in ACCENT: v = ACCENT[c]; acc.putpixel((x, y), (v, v, v, 255))
    return body, acc

S = {}
S['helmet'] = [
 "................",
 "................",
 ".....oooooo.....",
 "....o++###-o....",
 "...o+#####--o...",
 "...o+######-o...",
 "...o**^***^*o...",
 "...o#######-o...",
 "...o#oooooo-o...",
 "...o#o....o-o...",
 "...o#o....o-o...",
 "...o-o....o-o...",
 "...ooo....ooo...",
 "................",
 "................",
 "................"]
S['chestplate'] = [
 "................",
 "..ooo......ooo..",
 ".o+#oo....oo#-o.",
 ".o+##oooooo##-o.",
 ".o+##########-o.",
 "..oo+#####-#oo..",
 "...o+#*^*##-o...",
 "...o+##*###-o...",
 "...o+######-o...",
 "...o+######-o...",
 "...o+######-o...",
 "...o-######-o...",
 "...o********o...",
 "...oooooooooo...",
 "................",
 "................"]
S['leggings'] = [
 "................",
 "...oooooooooo...",
 "...o********o...",
 "...o+######-o...",
 "...o+##oo##-o...",
 "...o+#o..o#-o...",
 "...o+#o..o#-o...",
 "...o+#o..o#-o...",
 "...o+#o..o#-o...",
 "...o+#o..o#-o...",
 "...o+#o..o#-o...",
 "...o*-o..o*-o...",
 "...oooo..oooo...",
 "................",
 "................",
 "................"]
S['boots'] = [
 "................",
 "................",
 "................",
 "................",
 "...ooo....ooo...",
 "...o#o....o#o...",
 "...o#o....o#o...",
 "...o#o....o#o...",
 "...o*o....o*o...",
 "...o#o....o#o...",
 "..o+#o...o+#o...",
 ".o+##o..o+##o...",
 ".o+#-o..o+#-o...",
 ".oooooo.oooooo..",
 "................",
 "................"]
S['blade'] = [
 "..............oo",
 ".............o+o",
 "............o+#o",
 "...........o+#o.",
 "..........o+#o..",
 ".........o+#o...",
 "........o+#o....",
 ".......o+#o.....",
 "..*...o+#o......",
 "...*.o+#o.......",
 "....*+#o........",
 "....=**.........",
 "...=o.*.........",
 "..=o...*........",
 ".^o.............",
 "^^.............."]
S['battleaxe'] = [
 "........ooooo...",
 ".......o+####o..",
 "......o+#####-o.",
 ".....o+######-o.",
 ".....o+####o--o.",
 ".....o*+##o.oo..",
 ".....o=*oo......",
 "....o=o.........",
 "...o=o..........",
 "..o=o...........",
 ".o=o............",
 "o=o.............",
 "*o..............",
 "^...............",
 "................",
 "................"]
S['hammer'] = [
 ".......oooooo...",
 "......o++###-o..",
 "......o+####-o..",
 "......o+####-o..",
 "......o*****-o..",
 ".......oo=oooo..",
 "........o=o.....",
 ".......o=o......",
 "......o=o.......",
 ".....o=o........",
 "....o=o.........",
 "...o*o..........",
 "..o=o...........",
 ".o=o............",
 ".^o.............",
 "................"]
S['spear'] = [
 ".............oo.",
 "............o+o.",
 "...........o+#o.",
 "..........o+#-o.",
 ".........o+#-o..",
 "..........**o...",
 ".........o*.....",
 "........o=o.....",
 ".......o=o......",
 "......o=o.......",
 ".....o=o........",
 "....o=o.........",
 "...o*o..........",
 "..o=o...........",
 ".o=o............",
 ".oo............."]
S['pickaxe'] = [
 "................",
 "....ooooooo.....",
 "...o++####-o....",
 "..o+o*ooo#--o...",
 ".o+o.o=o.o#-o...",
 ".oo.o=o...o#o...",
 "...o=o.....oo...",
 "..o=o...........",
 ".o=o............",
 "o=o.............",
 "*o..............",
 "................",
 "................",
 "................",
 "................",
 "................"]
S['shovel'] = [
 "..........ooo...",
 ".........o+#-o..",
 "........o+###-o.",
 "........o+###-o.",
 ".........o##-o..",
 "........o*ooo...",
 ".......o=o......",
 "......o=o.......",
 ".....o=o........",
 "....o=o.........",
 "...o=o..........",
 "..o*o...........",
 ".o=o............",
 ".oo.............",
 "................",
 "................"]
S['hatchet'] = [
 "................",
 "........ooo.....",
 ".......o+#-o....",
 "......o+###-o...",
 "......o*+##-o...",
 ".....o=*o#-o....",
 "....o=o.ooo.....",
 "...o=o..........",
 "..o=o...........",
 ".o=o............",
 "o*o.............",
 "oo..............",
 "................",
 "................",
 "................",
 "................"]
S['hoe'] = [
 "................",
 "......ooooo.....",
 ".....o+###-o....",
 ".....oo*oo-o....",
 "....o=o...oo....",
 "...o=o..........",
 "..o=o...........",
 ".o=o............",
 "o=o.............",
 "*o..............",
 "................",
 "................",
 "................",
 "................",
 "................",
 "................"]
S['ring'] = [
 "................",
 "................",
 "................",
 "......o^^o......",
 ".....o*^^*o.....",
 "......o**o......",
 ".....o+##-o.....",
 "....o+o..o-o....",
 "...o+o....o-o...",
 "...o#o....o-o...",
 "...o#o....o-o...",
 "....o#o..o-o....",
 ".....o###-o.....",
 "......oooo......",
 "................",
 "................"]
S['amulet'] = [
 "................",
 "..o..........o..",
 "..o=........=o..",
 "...o=......=o...",
 "....o=....=o....",
 ".....o=..=o.....",
 "......oo+o......",
 ".....o+##-o.....",
 "....o+*^*#-o....",
 "....o#^^^*-o....",
 "....o#*^*#-o....",
 ".....o###-o.....",
 "......oooo......",
 "................",
 "................",
 "................"]
S['charm'] = [
 "................",
 ".......oo.......",
 "......o=o.......",
 ".......o........",
 "......o+o.......",
 ".....o+##o......",
 "....o+#*#-o.....",
 "...o+#*^*#-o....",
 "...o##*^*#-o....",
 "....o##*#-o.....",
 ".....o###o......",
 "......o#o.......",
 ".......o........",
 "................",
 "................",
 "................"]
S['bow'] = [
 "........ooo.....",
 ".......o+#o.^...",
 "......o+#o...^..",
 ".....o+#o.....^.",
 "....o+#o......^.",
 "....o#o.......^.",
 "...o*o........^.",
 "...o*o........^.",
 "...o#o........^.",
 "....o#o.......^.",
 "....o+#o......^.",
 ".....o+#o.....^.",
 "......o+#o...^..",
 ".......o+#o.^...",
 "........ooo.....",
 "................"]

def bow_frame(pull):
    """The string drawn back {pull} columns, with an arrow (accent) nocked."""
    rows = [list(r) for r in S['bow']]
    for r in rows:
        for i, c in enumerate(r):
            if c == '^': r[i] = '.'
    mid = 7
    for y in range(1, 14):
        d = abs(y - mid) / 6.0
        x = 14 - int(round(pull * (1 - d * d)))
        if y in (1, 13): x = 12
        elif y in (2, 12): x = max(13 - pull // 2, x)
        rows[y][min(15, x)] = '^'
    tip = 14 - pull if pull else 0
    for x in range(1, tip):
        if rows[mid][x] == '.': rows[mid][x] = '*'
    if pull: rows[mid][0] = '^'
    return [''.join(r) for r in rows]

PARTS = {
 'facsimile_plate': ("""
................
................
....oooooooo....
...o++++###-o...
..o+#######--o..
..o+##-###-#-o..
..o+#########o..
..o+##-####-#o..
..o+#########o..
...o+######-o...
....o######o....
.....oooooo.....
................
................
................
................""", (0x8E, 0x8A, 0x7E)),
 'facsimile_sinew': ("""
................
...........oo...
..........o+o...
.........o+#o...
........o+#o....
.......o+#o.....
......o+-o......
.....o+#o.......
....o+#o........
...o+-o.........
..o+#o..........
..o#o...........
...o............
................
................
................""", (0xB5, 0x67, 0x5A)),
 'facsimile_tooth': ("""
................
................
.....oooooo.....
....o++++#-o....
....o+####-o....
....o+####-o....
.....o+##-o.....
.....o+##-o.....
......o#-o......
......o#-o......
.......o-o......
.......oo.......
................
................
................
................""", (0xE9, 0xE2, 0xC8)),
 'facsimile_eye': ("""
................
................
................
.....oooooo.....
...oo++++++oo...
..o++++##+++-o..
.o+++#----#++-o.
.o+++#-oo-#++-o.
.o+++#-oo-#++-o.
.o+++#----#++-o.
..o++++##+++-o..
...oo+++++-oo...
.....oooooo.....
................
................
................""", (0x7F, 0xC8, 0xB4)),
 'mutant_carapace': ("""
................
................
...oooooooooo...
..o+++###+++-o..
.o+##-###-##--o.
.o+#-#####-#--o.
.o+##-###-##--o.
.o+#-#####-#--o.
..o+##-#-##--o..
...o+#####--o...
....oo---ooo....
......ooo.......
................
................
................
................""", (0x5D, 0x7A, 0x3A)),
 'mutant_heart': ("""
................
................
.....oo..oo.....
....o++oo##o....
...o+++#####o...
...o++#####-o...
...o+######-o...
....o+####-o....
....o+####-o....
.....o+##-o.....
......o#-o......
.......oo.......
................
................
................
................""", (0xA3, 0x24, 0x3B)),
}

EMPTY = {
 'ring': """
................
................
................
......oooo......
.....o....o.....
......oooo......
.....o....o.....
....o......o....
...o........o...
...o........o...
...o........o...
....o......o....
.....o....o.....
......oooo......
................
................""",
 'amulet': """
................
..o..........o..
...o........o...
....o......o....
.....o....o.....
......oooo......
.....o....o.....
....o......o....
....o......o....
....o......o....
.....o....o.....
......oooo......
................
................
................
................""",
 'charm': """
................
.......oo.......
.......o........
.......o........
......ooo.......
.....o...o......
....o.....o.....
...o.......o....
...o.......o....
....o.....o.....
.....o...o......
......o.o.......
.......o........
................
................
................""",
}

def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, optimize=False)

# The artifact_<kind> item models are 3D now (tools/gen_artifact_models.py, depth pass step 5); the
# flat sprites above are still drawn, but their models are only written when this is True.
WRITE_FLAT_MODELS = False

def flat_model(name, parent, layers, extra=None):
    if WRITE_FLAT_MODELS: model(name, parent, layers, extra)

def model(name, parent, layers, extra=None):
    m = {'parent': parent, 'textures': {f'layer{i}': l for i, l in enumerate(layers)}}
    if extra: m.update(extra)
    os.makedirs(MODELS, exist_ok=True)
    with open(f'{MODELS}/{name}.json', 'w') as f:
        f.write(json.dumps(m, indent=2) + '\n')

def lines(text):
    rows = [r for r in text.strip('\n').split('\n')]
    return rows

HANDHELD = {'blade', 'battleaxe', 'hammer', 'spear', 'pickaxe', 'shovel', 'hatchet', 'hoe'}

def main():
    for kind, rows in S.items():
        body, acc = sprite(rows if kind != 'bow' else bow_frame(0))
        save(body, f'{TEX}/{kind}.png')
        save(acc, f'{TEX}/{kind}_accent.png')
        parent = 'minecraft:item/handheld' if kind in HANDHELD else 'minecraft:item/generated'
        if kind == 'bow':
            for i, pull in enumerate((2, 4, 6)):
                b, a = sprite(bow_frame(pull))
                save(b, f'{TEX}/bow_pulling_{i}.png')
                save(a, f'{TEX}/bow_pulling_{i}_accent.png')
                flat_model(f'artifact_bow_pulling_{i}', 'minecraft:item/bow',
                      [f'relicforge:item/artifact/bow_pulling_{i}', f'relicforge:item/artifact/bow_pulling_{i}_accent'])
            overrides = [{'predicate': {'pulling': 1}, 'model': 'relicforge:item/artifact_bow_pulling_0'},
                         {'predicate': {'pulling': 1, 'pull': 0.65}, 'model': 'relicforge:item/artifact_bow_pulling_1'},
                         {'predicate': {'pulling': 1, 'pull': 0.9}, 'model': 'relicforge:item/artifact_bow_pulling_2'}]
            flat_model('artifact_bow', 'minecraft:item/bow', ['relicforge:item/artifact/bow', 'relicforge:item/artifact/bow_accent'],
                  {'overrides': overrides})
        else:
            flat_model(f'artifact_{kind}', parent, [f'relicforge:item/artifact/{kind}', f'relicforge:item/artifact/{kind}_accent'])
    for name, (text, rgb) in PARTS.items():
        rows = lines(text)
        img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
        for y, r in enumerate(rows):
            assert len(r) == 16, (name, r)
            for x, c in enumerate(r):
                if c in BODY:
                    k = BODY[c] / 175.0
                    img.putpixel((x, y), tuple(min(255, int(v * k)) for v in rgb) + (255,))
        save(img, f'{ROOT}/textures/item/{name}.png')
        flat_model(name, 'minecraft:item/generated', [f'relicforge:item/{name}'])
    for name, text in EMPTY.items():
        rows = lines(text)
        img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
        for y, r in enumerate(rows):
            assert len(r) == 16, (name, r)
            for x, c in enumerate(r):
                if c == 'o': img.putpixel((x, y), (255, 255, 255, 110))
        save(img, f'{ROOT}/textures/item/empty_{name}.png')
    armour()

# --- armour layers (64x32, the humanoid armour UV layout) -------------------------------------

def box(u, v, w, h, d):
    """The six faces of a model box at (u, v) of size w x h x d: (x, y, width, height)."""
    return [(u + d, v, w, d), (u + d + w, v, w, d),              # top, bottom
            (u, v + d, d, h), (u + d, v + d, w, h),              # right, front
            (u + d + w, v + d, d, h), (u + 2 * d + w, v + d, w, h)]  # left, back

def armour():
    rnd = random.Random(35)
    def paint(img, over, faces, rows=None, trim=False):
        for (x0, y0, w, h) in faces:
            for y in range(y0, y0 + h):
                if rows and not (rows[0] <= y < rows[1]): continue
                for x in range(x0, x0 + w):
                    edge = x == x0 or x == x0 + w - 1 or y == y0 or y == y0 + h - 1
                    v = 120 if edge else 185 + rnd.randint(-12, 12)
                    if not edge and (y - y0) == 1: v = 225
                    img.putpixel((x, y), (v, v, v, 255))
                    if trim and edge:
                        over.putpixel((x, y), (40, 36, 48, 90))
    head = box(0, 0, 8, 8, 8)
    body = box(16, 16, 8, 12, 4)
    arm = box(40, 16, 4, 12, 4)
    leg = box(0, 16, 4, 12, 4)
    l1 = Image.new('RGBA', (64, 32), (0, 0, 0, 0)); o1 = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    paint(l1, o1, head, trim=True)
    paint(l1, o1, body, trim=True)
    paint(l1, o1, arm, trim=True)
    paint(l1, o1, leg, rows=(16, 20), trim=True)       # boot soles (top/bottom faces)
    paint(l1, o1, leg, rows=(26, 32), trim=True)       # boots: the lower shin and foot
    l2 = Image.new('RGBA', (64, 32), (0, 0, 0, 0)); o2 = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    paint(l2, o2, body, rows=(16, 20), trim=True)
    paint(l2, o2, body, rows=(26, 32), trim=True)      # the belt
    paint(l2, o2, leg, trim=True)
    a = ROOT + '/textures/models/armor'
    save(l1, f'{a}/artifact_layer_1.png'); save(o1, f'{a}/artifact_layer_1_overlay.png')
    save(l2, f'{a}/artifact_layer_2.png'); save(o2, f'{a}/artifact_layer_2_overlay.png')

if __name__ == '__main__':
    main()
