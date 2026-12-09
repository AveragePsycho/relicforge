#!/usr/bin/env python3
"""Texture repaints from Jams's photo booth grades (2026-12-07). Each painter names the block and the note.
Plan 09 rules: at most 12 colours, hue-shifted ramps (lights warm, darks cool), clumps not per-pixel noise,
light from the top left. Deterministic: python3 tools/qa_booth_textures.py rewrites the same PNGs.
    python3 tools/qa_booth_textures.py            write every texture
    python3 tools/qa_booth_textures.py --sheet F  also write a before/after sheet (3x3 tiled, scaled) to F
"""
import os
import random
import sys

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'relicforge',
                    'textures', 'block')


def canvas(c):
    return [[c for _ in range(16)] for _ in range(16)]


def save(name, px):
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            c = px[y][x]
            im.putpixel((x, y), tuple(c) + ((255,) if len(c) == 3 else ()))
    im.save(os.path.join(ROOT, name + '.png'))


def clumps(px, rng, n, colours, sizes=(2, 3), avoid=None, wrap=True):
    """Scatters n small clumps (2-4 pixel blobs that wander), each in one colour of `colours`."""
    for _ in range(n):
        x, y = rng.randrange(16), rng.randrange(16)
        c = rng.choice(colours)
        for _ in range(rng.choice(sizes)):
            xx, yy = (x % 16, y % 16) if wrap else (x, y)
            if 0 <= xx < 16 and 0 <= yy < 16 and not (avoid and avoid(xx, yy)):
                px[yy][xx] = c
            d = rng.choice(((1, 0), (0, 1), (1, 0), (-1, 0), (0, 1)))
            x, y = x + d[0], y + d[1]


# --- backrooms_ceiling: "frame reads as hard outline; darks not hue-shifted" ---------------------------------------------
# The seam was one flat brown-grey line on two sides, so every tile wore a drawn outline. A real drop ceiling seen from
# below shows a pale enamelled T-bar and the tile's edge in its shadow, so the seam is now a light cool bar with a soft
# warm-grey shadow line under its top/left, and the acoustic pits are low-contrast fissure clumps (cool, not brown).
CEIL = {'bar': (226, 224, 212), 'hi': (220, 213, 189), 'base': (208, 201, 178), 'mid': (196, 189, 168),
        'shade': (186, 179, 163), 'pit': (172, 166, 158), 'deep': (166, 160, 154)}


def ceiling():
    rng = random.Random(4103)
    px = canvas(CEIL['base'])
    inner = lambda x, y: x in (0, 1) or y in (0, 1)
    clumps(px, rng, 16, [CEIL['hi']], sizes=(2, 3), avoid=inner)
    clumps(px, rng, 26, [CEIL['mid'], CEIL['mid'], CEIL['pit']], sizes=(2, 3), avoid=inner)
    clumps(px, rng, 7, [CEIL['deep']], sizes=(1, 2), avoid=inner)
    for i in range(16):
        px[0][i] = px[i][0] = CEIL['bar']
        if i:
            px[1][i] = px[i][1] = CEIL['shade']
    return px


PAINTERS = {}


def painter(fn):
    PAINTERS[fn.__name__] = fn
    return fn


STAIN = (150, 112, 56)


def mix(a, b, t):
    return tuple(int(round(a[i] * (1 - t) + b[i] * t)) for i in range(3))


def ceiling_stained(base):
    """The leak tile (gen_backrooms.ceiling_stained's ring) laid over the new tile, in three stain steps."""
    rng = random.Random(4102)
    px = [row[:] for row in base]
    for y in range(1, 16):
        for x in range(1, 16):
            d = ((x - 8.5) ** 2 + (y - 7.5) ** 2) ** 0.5 + 0.9 * (rng.random() - 0.5)
            if 4.6 < d < 6.0:
                px[y][x] = mix(CEIL['shade'], STAIN, 0.6)
            elif d <= 4.6:
                px[y][x] = mix(px[y][x], STAIN, 0.22)
            elif d < 6.8:
                px[y][x] = mix(CEIL['mid'], STAIN, 0.14)
    return px




# --- hotel_wall_2 (decor_hotel_wall_ruby): "Grunge tiles too much and is missing from much of the texture" -----------------
# The old grime was two square smudges in the top third, so a wall showed a grid of dark boxes on clean paper. Now the
# weave of hotel_wall_0 is kept, aged evenly and quietly: low-contrast grime clumps that wrap across every edge, so no
# shape repeats loud enough to show the block grid.
RUBY = {'base': (150, 33, 58), 'dark': (108, 23, 47),
        'g_base': (130, 32, 52), 'g_dark': (92, 22, 42)}


@painter
def ruby_wall():
    weave = Image.open(os.path.join(ROOT, 'hotel_wall_0.png')).convert('RGB')
    rng = random.Random(4201)
    dark = [[weave.getpixel((x, y))[0] < 125 for x in range(16)] for y in range(16)]
    px = [[RUBY['dark'] if dark[y][x] else RUBY['base'] for x in range(16)] for y in range(16)]
    grime = [[False] * 16 for _ in range(16)]
    for _ in range(14):
        x, y = rng.randrange(16), rng.randrange(16)
        for _ in range(rng.choice((3, 4, 5, 6))):
            grime[y % 16][x % 16] = True
            d = rng.choice(((1, 0), (0, 1), (-1, 0), (0, 1), (1, 1)))
            x, y = x + d[0], y + d[1]
    for y in range(16):
        for x in range(16):
            if grime[y][x]:
                px[y][x] = RUBY['g_dark'] if dark[y][x] else RUBY['g_base']
    return {'hotel_wall_2': px}


# --- decor_oil_stained_concrete: "Doesn't match the main concrete texture, looks out of place tiled" ----------------------
# It used the Parkade's parking-bay floor (parkade_floor_3): a lighter, cleaner concrete with one round black blot in the
# middle of every block, so a floor of it was a polka-dot grid. Now two stain tiles are painted on Parkade Concrete's own
# texture (parkade_floor_0): one broad irregular pool each, set off-centre, darkening and cooling the concrete in two steps
# with a short violet glint at its wet heart, and mixed 1:1:2 with the clean concrete so no grid of stains shows.
OIL_RIM, OIL_CORE, OIL_SHEEN = (0.82, 0.82, 0.86), (0.66, 0.66, 0.72), (88, 80, 98)


def oil_tile(seed, blobs, sheen):
    base = Image.open(os.path.join(ROOT, 'parkade_floor_0.png')).convert('RGB')
    rng = random.Random(seed)
    depth = [[0.0] * 16 for _ in range(16)]
    for cx, cy, r in blobs:
        for y in range(16):
            for x in range(16):
                dx, dy = x - cx, y - cy
                d = (dx * dx + dy * dy * 1.4) ** 0.5 + 0.9 * (rng.random() - 0.5)
                depth[y][x] = max(depth[y][x], 1 - d / (r * 1.5))
    px = canvas((0, 0, 0))
    for y in range(16):
        for x in range(16):
            c = base.getpixel((x, y))
            k = depth[y][x]
            if k > 0.5:
                px[y][x] = tuple(int(c[i] * OIL_CORE[i]) for i in range(3))
            elif k > 0.12:
                px[y][x] = tuple(int(c[i] * OIL_RIM[i]) for i in range(3))
            else:
                px[y][x] = c
    for x, y in sheen:  # the wet heart catches the light: a short violet glint, top left of the pool
        px[y][x] = OIL_SHEEN
    return px


@painter
def oil_concrete():
    return {'decor/oil_stained_concrete_0': oil_tile(4301, [(7, 8, 5), (9.5, 9, 4.5), (8, 6.5, 3.2), (10.5, 11, 2.2)],
                                                     [(6, 7), (7, 7)]),
            'decor/oil_stained_concrete_1': oil_tile(4302, [(10, 6, 4.8), (7, 8, 3.6), (12, 10, 3), (4, 12, 1.8)],
                                                     [(9, 5), (10, 5)])}


# --- workshop/leather_fold (bellows_furnace): "bellows not readable" -------------------------------------------------------
# The bellows' bag was three red steps, read as bricks. Its pleats now alternate the leather with this fold shade: the
# workshop leather pulled darker and cooler, the shadow inside each crease.
@painter
def leather_fold():
    src = Image.open(os.path.join(ROOT, 'workshop', 'leather.png')).convert('RGB')
    px = [[tuple(int(v) for v in (c[0] * 0.62, c[1] * 0.6, c[2] * 0.7)) for c in (src.getpixel((x, y)) for x in range(16))]
          for y in range(16)]
    return {'workshop/leather_fold': px}


# --- filing_shutter: "Doesn't read as a shutter" ----------------------------------------------------------------------
# It was a framed grey box with four thin lines. A roller shutter is its slats: four 4-pixel slats a block, each rounded
# (lit lip on top, falling into shade, a deep cool crease under it), no frame, so a doorway of them is one curtain of
# steel. End-lock clips on every other slat, scuffs in clumps along the lips.
SHUT = {'lip': (170, 174, 178), 'hi': (146, 150, 156), 'mid': (122, 126, 134), 'low': (100, 103, 114),
        'crease': (58, 58, 72), 'clip': (186, 182, 168), 'scuff': (134, 132, 130)}


@painter
def filing_shutter():
    rng = random.Random(4401)
    rows = ('lip', 'hi', 'mid', 'low')
    px = [[SHUT[rows[y % 4]] for _ in range(16)] for y in range(16)]
    for y in range(3, 16, 4):
        for x in range(16):
            px[y][x] = SHUT['crease']
    for slat in range(4):
        y = slat * 4
        cx = 2 if slat % 2 == 0 else 10
        px[y + 1][cx] = px[y + 1][cx + 1] = SHUT['clip']           # the end-lock clip on the slat's face
        px[y + 2][cx] = px[y + 2][cx + 1] = SHUT['low']
        for _ in range(2):                                         # scuffs along the lip, two or three pixels
            x = rng.randrange(16)
            for i in range(rng.choice((2, 3))):
                if px[y + 1][(x + i) % 16] == SHUT['hi']:
                    px[y + 1][(x + i) % 16] = SHUT['scuff']
    return {'filing_shutter': px}


# --- decor/pool_light_lens_on/off (decor_pool_light): "Not recognisable as a light, nor a pool light" --------------------
# The lens of the round pool light (gen_decor.pool_light_models): a reflector seen through glass, in rings round the
# centre: a white-hot heart, a pale ring, the dimpled reflector, a pool-blue rim. Off, the same rings in cool greys.
LENS_ON = ((252, 253, 250), (232, 246, 248), (204, 236, 242), (150, 212, 228), (110, 184, 210))
LENS_OFF = ((176, 180, 184), (156, 162, 168), (138, 144, 152), (116, 124, 134), (98, 106, 118))


def lens(ramp):
    px = canvas(ramp[-1])
    for y in range(16):
        for x in range(16):
            d = ((x + 0.5 - 8) ** 2 + (y + 0.5 - 8) ** 2) ** 0.5
            i = 0 if d < 1.6 else 1 if d < 2.6 else 2 if d < 3.4 else 3 if d < 4.1 else 4
            if i == 2 and (x + y) % 2 == 0:                                       # the dimpled reflector
                i = 1
            if i == 1 and x < 8 and y < 8 and (x + y) % 3 == 0:                   # top-left glint on the glass
                i = 0
            c = ramp[i]
            if (x * 3 + y) % 4 == 0 or (x + y * 5) % 7 == 0:                      # a fleck of grain in the glass
                c = tuple(max(0, v - 9) for v in c)
            px[y][x] = c
    return px


@painter
def pool_lens():
    return {'decor/pool_light_lens_on': lens(LENS_ON), 'decor/pool_light_lens_off': lens(LENS_OFF)}


# --- blight_vent_strip (blight_vent): the curtain's strips and the passage behind them --------------------------------
# Rubbery chitin strips, wet: a lit left edge, a sheen streak, a cool shadow on the right; worn ends at the foot. The last
# column (x 15) is the passage's black, sampled by the model for the dark behind the curtain.
STRIP = {'hi': (132, 122, 160), 'sheen': (108, 100, 136), 'mid': (78, 72, 102), 'low': (56, 50, 76), 'tip': (96, 70, 96),
         'void': (12, 10, 18)}


@painter
def vent_strip():
    rng = random.Random(4501)
    px = canvas(STRIP['mid'])
    for y in range(16):
        for x in range(15):
            k = x % 3
            px[y][x] = STRIP['hi'] if k == 0 else STRIP['mid'] if k == 1 else STRIP['low']
        if rng.random() < 0.35:
            px[y][rng.randrange(0, 15, 3) + 1] = STRIP['sheen']
        px[y][15] = STRIP['void']
    for x in range(15):
        px[15][x] = STRIP['tip']
    return {'blight_vent_strip': px}


# --- anchor_knot_thread (anchor_knot): "Not visually appealing, looks like a placeholder" -------------------------------
# The thread a knot is tied of: twisted strands on the diagonal, lit (the model draws it full-bright), pale at the twist's
# crown and a deep blue in its grooves.
THREAD = ((210, 230, 250), (172, 208, 244), (120, 168, 232), (70, 104, 190))


@painter
def knot_thread():
    px = canvas(THREAD[1])
    for y in range(16):
        for x in range(16):
            px[y][x] = THREAD[(x + y) % 4] if (x + y) % 4 != 3 or (x - y) % 8 else THREAD[1]
    return {'anchor_knot_thread': px}


# --- house_conservator_{side,top}_glow (house_conservator): "more detail, more emissive, clear signifiers" -------------
# Masks of the lit House Script and eye on the Conservator's plates (every pixel brighter than the alloy, the rest
# clear), drawn full-bright over the plates by the model (qa_booth_fixes.conservator).
@painter
def conservator_glow():
    out = {}
    for n in ('house_conservator_side', 'house_conservator_top'):
        src = Image.open(os.path.join(ROOT, n + '.png')).convert('RGBA')
        px = canvas((0, 0, 0, 0))
        for y in range(16):
            for x in range(16):
                c = src.getpixel((x, y))
                if c[1] > 110 and c[2] > 110:
                    px[y][x] = c
        out[n + '_glow'] = px
    return out


def main():
    sheet = sys.argv[sys.argv.index('--sheet') + 1] if '--sheet' in sys.argv else None
    before = {}
    out = {}
    c = ceiling()
    out['backrooms_ceiling'] = c
    out['backrooms_ceiling_stained'] = ceiling_stained(c)
    for name, fn in PAINTERS.items():
        out.update(fn())
    for name in out:
        p = os.path.join(ROOT, name + '.png')
        if os.path.exists(p):
            before[name] = Image.open(p).convert('RGBA')
    for name, px in out.items():
        save(name, px)
    if sheet:
        S, names = 5, list(out)
        im = Image.new('RGBA', (2 * (48 * S + 8), len(names) * (48 * S + 8)), (40, 40, 40, 255))
        for r, name in enumerate(names):
            for col, src in enumerate((before.get(name), Image.open(os.path.join(ROOT, name + '.png')).convert('RGBA'))):
                if src is None:
                    continue
                t = Image.new('RGBA', (48, 48))
                for i in range(3):
                    for j in range(3):
                        t.paste(src, (i * 16, j * 16))
                im.paste(t.resize((48 * S, 48 * S), Image.NEAREST), (col * (48 * S + 8), r * (48 * S + 8)))
        im.save(sheet)


if __name__ == '__main__':
    main()
