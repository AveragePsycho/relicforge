#!/usr/bin/env python3
"""The kiln family's textures (workshop look pass, 2026-11-07): one material set every kiln-side block is built from.

Seared brick (warm dark fired clay), blackened iron plate, brass, a grate, an ember glow (animated), clear glass and a
dark bore. Pixel art drawn in code so it can be tuned; deterministic. tools/gen_kiln_look.py calls write_all().
Run alone to write them and a swatch: python3 tools/kiln_textures.py [swatch.png]
"""
import json, os, random, sys
from PIL import Image

OUT = 'src/main/resources/assets/relicforge/textures/block/kiln'


def clamp(v):
    return max(0, min(255, int(round(v))))


def shade(c, k):
    return tuple(clamp(x * k) for x in c[:3])


def add(c, d):
    return tuple(clamp(x + d) for x in c[:3])


def img(w=16, h=16):
    return Image.new('RGBA', (w, h), (0, 0, 0, 0))


# ---- the palette -------------------------------------------------------------------------------------------------
BRICK = (98, 84, 76)       # seared brick face
MORTAR = (46, 39, 36)
IRON = (66, 66, 74)        # blackened iron
IRON_HI = (104, 104, 114)
IRON_LO = (38, 38, 44)
BRASS = (196, 150, 64)
BRASS_HI = (240, 204, 112)
BRASS_LO = (128, 88, 36)


def brick(seed=1, rows=4, top=False):
    """Seared bricks: courses of 3 px brick over 1 px mortar, 8 px long, offset half a brick each course. Each brick has
    its own tone, a lit top edge and a shaded underside; a few chips. top=True: square 8x8 tiles (the top of a block)."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    h = 16 // rows
    for y in range(16):
        for x in range(16):
            px[x, y] = MORTAR + (255,)
    if top:
        cells = [(x0, y0, 8, 8) for y0 in (0, 8) for x0 in (0, 8)]
    else:
        cells = []
        for r in range(rows):
            off = 4 if r % 2 else 0
            for b in range(-1, 3):
                cells.append((b * 8 + off, r * h, 8, h))
    for (x0, y0, w, hh) in cells:
        tone = rnd.uniform(-9, 9)
        warm = rnd.uniform(-4, 4)
        for y in range(y0, y0 + hh - 1):
            for x in range(x0, x0 + w - 1):
                if not (0 <= x < 16 and 0 <= y < 16):
                    continue
                c = add(BRICK, tone)
                c = (clamp(c[0] + warm), c[1], clamp(c[2] - warm))
                if y == y0:
                    c = add(c, 14)          # the lit top edge
                elif y == y0 + hh - 2:
                    c = add(c, -12)         # the underside
                if x == x0:
                    c = add(c, 6)
                elif x == x0 + w - 2:
                    c = add(c, -7)
                n = rnd.random()
                if n < 0.08:
                    c = add(c, -10)
                elif n < 0.12:
                    c = add(c, 8)
                px[x % 16, y] = c + (255,)
    return im


def iron(seed=2, base=IRON, rivets=False, rim=False):
    """Blackened iron plate: a soft mottle, hammer marks; rim=True bevels its edges (a plate, not a band)."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            c = add(base, rnd.uniform(-5, 5))
            if rnd.random() < 0.06:
                c = add(c, 9)
            px[x, y] = c + (255,)
    if rim:
        for i in range(16):
            px[i, 0] = add(base, 30) + (255,)
            px[0, i] = add(base, 22) + (255,)
            px[i, 15] = add(base, -22) + (255,)
            px[15, i] = add(base, -18) + (255,)
    if rivets:
        for (x, y) in ((2, 2), (12, 2), (2, 12), (12, 12)):
            rivet(px, x, y, base)
    return im


def rivet(px, x, y, base=IRON):
    px[x, y] = add(base, 50) + (255,)
    px[x + 1, y] = add(base, 28) + (255,)
    px[x, y + 1] = add(base, 22) + (255,)
    px[x + 1, y + 1] = add(base, -18) + (255,)


def band(seed=3, base=IRON):
    """An iron strap seen side on: a lit upper edge, a dark lower one, a rivet every 5 px down its middle."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            c = add(base, rnd.uniform(-4, 4))
            px[x, y] = c + (255,)
    for x in range(16):
        for y in range(0, 16, 4):
            px[x, y] = add(base, 24) + (255,)
            px[x, y + 3] = add(base, -20) + (255,)
    for y in range(0, 16, 4):
        for x in range(2, 16, 5):
            px[x, y + 1] = add(base, 52) + (255,)
            px[x, y + 2] = add(base, -10) + (255,)
    return im


def brass(seed=4):
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            # a diagonal sheen across the metal
            k = ((x + y) % 16) / 15.0
            c = tuple(BRASS[i] + (BRASS_HI[i] - BRASS[i]) * max(0, 1 - abs(k - 0.35) * 4) for i in range(3))
            c = add(c, rnd.uniform(-6, 6))
            px[x, y] = c + (255,)
    for i in range(16):
        px[i, 15] = BRASS_LO + (255,)
        px[15, i] = BRASS_LO + (255,)
        px[i, 0] = BRASS_HI + (255,)
    return im


def grate():
    """Bars across an opening (cutout): four upright bars and one cross bar, lit on their left edges."""
    im = img()
    px = im.load()
    for x0 in (1, 5, 9, 13):
        for y in range(16):
            px[x0, y] = IRON_HI + (255,)
            px[x0 + 1, y] = IRON_LO + (255,)
    for y0 in (7,):
        for x in range(16):
            px[x, y0] = IRON_HI + (255,)
            px[x, y0 + 1] = IRON_LO + (255,)
    return im


GLOW_RAMP = [(70, 16, 6), (140, 36, 8), (205, 72, 14), (240, 128, 28), (255, 186, 70), (255, 230, 150)]


def glow(frames=8, seed=5):
    """Embers behind a door or down a bore: hotter low down, a slow flicker (an animated strip, 16 x 16*frames)."""
    rnd = random.Random(seed)
    im = img(16, 16 * frames)
    px = im.load()
    base = [[rnd.random() for _ in range(16)] for _ in range(16)]
    for f in range(frames):
        ph = f / frames
        for y in range(16):
            for x in range(16):
                heat = (y / 15.0) * 0.75 + base[y][x] * 0.35
                heat += 0.12 * ((base[(y + f) % 16][x] - 0.5))
                heat = max(0.0, min(0.999, heat))
                c = GLOW_RAMP[int(heat * len(GLOW_RAMP))]
                px[x, f * 16 + y] = c + (255,)
    return im


def mouth():
    """A bore into the kiln: near-black in the middle, the brick's colour fading in at the rim, embers at the bottom."""
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5)) / 8.0
            k = 0.12 + 0.5 * d ** 3
            c = shade(BRICK, k)
            if y >= 12 and 3 <= x <= 12:
                c = (clamp(c[0] + 60 * (y - 11) / 4), clamp(c[1] + 14 * (y - 11) / 4), c[2])
            px[x, y] = c + (255,)
    return im


def glass():
    """Clear glass (cutout): see-through but for a few lit streaks and a corner glint, like vanilla glass."""
    im = img()
    px = im.load()
    for (x, y) in ((2, 2), (3, 2), (2, 3), (13, 12), (12, 13)):
        px[x, y] = (226, 234, 238, 255)
    for i in (7, 8):
        px[i, 15 - i] = (200, 212, 218, 255)
    return im


def door(seed=6, base=IRON, trim=None):
    """The Casting Forge's door: two upright iron leaves with a seam, hinge straps across, a rivet line along each."""
    rnd = random.Random(seed)
    im = iron(seed, base)
    px = im.load()
    for y in range(16):
        px[7, y] = add(base, -22) + (255,)
        px[8, y] = add(base, 16) + (255,)
    for y0 in ():
        for x in range(16):
            px[x, y0] = add(trim or base, 26) + (255,)
            px[x, y0 + 1] = add(trim or base, 8) + (255,)
            px[x, y0 + 2] = add(trim or base, -20) + (255,)
        for x in (1, 4, 11, 14):
            px[x, y0 + 1] = add(trim or base, 58) + (255,)
    return im


def coal(seed=7):
    """Coal heaped in a tank: dark lumps with grey glints."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            v = rnd.random()
            c = (28, 27, 30) if v < 0.6 else (44, 43, 48) if v < 0.9 else (92, 92, 100)
            px[x, y] = c + (255,)
    return im


def forge_door(base=(86, 84, 92), trim=None):
    """The Casting Forge's door face, drawn 1:1 on the block's front (uv u 2-14, v 2.5-14.5 as seen from the front):
    two leaves of upright planks with a seam between, bevelled edges, a rivet row low down, and a peep window
    (u 5-11, v 6-9, see-through: the glow is drawn behind it) in a bright iron frame."""
    im = img()
    px = im.load()
    rnd = random.Random(9)
    trim = trim or add(base, 34)
    for v in range(2, 15):
        for u in range(2, 14):
            c = add(base, rnd.uniform(-4, 4))
            if u in (4, 11):
                c = add(c, -10)                      # plank joints
            if u == 7:
                c = add(c, -30)                      # the leaves' seam
            elif u == 8:
                c = add(c, 14)
            if u in (2, 9):
                c = add(c, 14)                       # leaves lit on the left
            if u in (6, 13):
                c = add(c, -14)
            if v == 2:
                c = add(c, 18)
            if v == 14:
                c = add(c, -24)
            px[u, v] = c + (255,)
    for u in (3, 5, 10, 12):
        rivet(px, u, 12, base)
    for u in range(4, 12):                           # the window frame
        px[u, 5] = trim + (255,)
        px[u, 10] = add(trim, -30) + (255,)
    for v in range(5, 11):
        px[4, v] = trim + (255,)
        px[11, v] = add(trim, -30) + (255,)
    for v in range(6, 10):
        for u in range(5, 11):
            px[u, v] = (0, 0, 0, 0)
    return im


def seared_stone(seed=14, k=1.0):
    """Dressed seared stone for station bodies and bases: two courses of long blocks, the brick's clay and mortar."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    base = shade(BRICK, k * 1.04)
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(MORTAR, k) + (255,)
    for r in range(2):
        off = 8 if r else 0
        for b in range(-1, 2):
            tone = rnd.uniform(-7, 7)
            x0, y0 = b * 16 + off, r * 8
            for y in range(y0, y0 + 7):
                for x in range(x0, x0 + 15):
                    if not 0 <= x < 16:
                        continue
                    c = add(base, tone + rnd.uniform(-4, 4))
                    if y == y0:
                        c = add(c, 12)
                    elif y == y0 + 6:
                        c = add(c, -10)
                    if rnd.random() < 0.05:
                        c = add(c, -9)
                    px[x, y] = c + (255,)
    return im


def steel(seed=15, base=(92, 94, 104), face=False):
    """Forged steel for anvils: darker than polished, hammer marks; face=True the polished working face."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            c = add(base, rnd.uniform(-5, 5))
            if face:
                c = add(c, 14 * max(0.0, 1 - abs(y - 5) / 4.0))     # a sheen across the face
            elif rnd.random() < 0.07:
                c = add(c, 12)
            px[x, y] = c + (255,)
    return im


TEMPERED = (78, 92, 100)   # blued steel
RESONANT = (62, 52, 78)    # amethyst-dark iron


def write_all(root='.'):
    out = os.path.join(root, OUT)
    os.makedirs(out, exist_ok=True)
    tex = {
        'brick': brick(11), 'brick_alt': brick(12), 'brick_top': brick(13, top=True),
        'iron': iron(21), 'iron_plate': iron(22, rim=True, rivets=True), 'band': band(23),
        'iron_tempered': iron(24, TEMPERED), 'band_tempered': band(25, TEMPERED),
        'iron_resonant': iron(26, RESONANT), 'band_resonant': band(27, RESONANT),
        'brass': brass(31), 'grate': grate(), 'mouth': mouth(), 'glass': glass(), 'coal': coal(),
        'door': door(41), 'door_tempered': door(42, TEMPERED, BRASS), 'door_resonant': door(43, RESONANT, (150, 110, 200)),
        'glow': glow(), 'forge_door': forge_door(), 'forge_door_tempered': forge_door((84, 100, 110), (226, 180, 86)),
        'forge_door_resonant': forge_door((70, 60, 88), (176, 136, 226)),
    }
    for k, im in tex.items():
        im.save(os.path.join(out, k + '.png'))
    # The look pass puts every workshop block on this one set: the station models' shared names get the same metal and
    # stone (models/block/* that use relicforge:block/workshop/iron, brass, stone, stone_dark, trim, anvil, anvil_face).
    shop = os.path.join(root, 'src/main/resources/assets/relicforge/textures/block/workshop')
    family = {'iron': tex['iron'], 'brass': tex['brass'], 'stone': seared_stone(14), 'stone_dark': seared_stone(16, 0.72),
              'trim': iron(28, (80, 80, 88), rim=True, rivets=True), 'anvil': steel(17),
              'anvil_face': steel(18, (124, 128, 138), face=True)}
    for k, im in family.items():
        im.save(os.path.join(shop, k + '.png'))
    tex.update({'workshop/' + k: v for k, v in family.items()})
    with open(os.path.join(out, 'glow.png.mcmeta'), 'w') as f:
        json.dump({'animation': {'frametime': 4, 'interpolate': True}}, f, indent=1)
        f.write('\n')
    return tex


def swatch(tex, path):
    from PIL import ImageDraw
    names = list(tex)
    cols = 7
    rows = (len(names) + cols - 1) // cols
    im = Image.new('RGB', (cols * 110, rows * 120), (30, 30, 34))
    d = ImageDraw.Draw(im)
    for i, n in enumerate(names):
        t = tex[n].crop((0, 0, 16, 16)).resize((96, 96), Image.NEAREST)
        x, y = (i % cols) * 110 + 7, (i // cols) * 120 + 4
        im.paste((90, 90, 96), (x, y, x + 96, y + 96))
        im.paste(t, (x, y), t)
        d.text((x, y + 100), n, fill=(220, 220, 220))
    im.save(path)


if __name__ == '__main__':
    t = write_all()
    if len(sys.argv) > 1:
        swatch(t, sys.argv[1])
