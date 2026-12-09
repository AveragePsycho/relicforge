#!/usr/bin/env python3
"""3D cuboid models for the relic / harvest items, the forge workpiece and tongs, and the six forge
workshop blocks. Run from the repo root: python3 tools/gen_item_models.py

Same cuboid style as tools/gen_conjured_models.py and tools/gen_artifact_models.py. It owns only:
  textures/item/model/*.png            item materials
  textures/block/workshop/*.png        workshop block materials
  models/item/{relic,relic_shard,facsimile_plate,facsimile_sinew,facsimile_tooth,facsimile_eye,
               facsimile_membrane,facsimile_gill,facsimile_fin,facsimile_rib,facsimile_bile,facsimile_cord,
               facsimile_fang,facsimile_scale,facsimile_fluke,facsimile_lure,facsimile_barbel,megalodon_jaw,
               mutant_carapace,mutant_heart,workpiece,forge_tongs,smiths_guide,forge_flux,phoenix_cinder,
               sundry_{figurine,packet,charge,ration,fuse,stone,lens,bell}[_wound],mainspring}.json
  models/block/<station>.json, models/item/<station>.json, blockstates/<station>.json
for the stations bellows_furnace, forge_anvil, resonance_altar,
quench_trough (the Casting Forge, relic_forge, is gen_station_parts.py's since rf767).

Tint indices:
  relic, relic_shard   0 = the gem / crystal (relic: genome colour, shard: rank colour), as before
  workpiece            0 = the billet (heat colour), 1 = the rune line (rank colour)
  stations (block)     0 = the metal trim (tier colour)
everything else is untinted. Glowing parts are full-bright (forge_data light 15, shade false).

Item models face south (+z) like the artifact objects; block models face north (-z, vanilla's
default), and the blockstates turn them with y = 0/90/180/270 for north/east/south/west.
Deterministic: rerunning rewrites the same files.
"""
import json, math, os, random
from PIL import Image
import sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from zfight import resolve

ROOT = 'src/main/resources/assets/relicforge'
ITEX = f'{ROOT}/textures/item/model'
BTEX = f'{ROOT}/textures/block/workshop'
IMOD = f'{ROOT}/models/item'
BMOD = f'{ROOT}/models/block'
BST = f'{ROOT}/blockstates'
for d in (ITEX, BTEX, IMOD, BMOD, BST): os.makedirs(d, exist_ok=True)

# --- textures -----------------------------------------------------------------------------------

def clamp(v): return max(0, min(255, int(round(v))))

def paint(folder, name, fn):
    rng = random.Random(name)
    n = lambda a: rng.uniform(-a, a)
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            c = fn(x, y, n)
            im.putpixel((x, y), tuple(clamp(v) for v in c[:3]) + (255,))
    im.save(f'{folder}/{name}.png')

def mix(a, b, t): return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))
def grey(v): return (v, v, v)

# item materials
def gem(x, y, n):
    # Four facets meeting at a bright table, edged with dark lines: reads through a flat tint.
    dx, dy = x - 7.5, y - 7.5
    if max(abs(dx), abs(dy)) < 3: return grey(255)
    if abs(abs(dx) - abs(dy)) < 0.8: return grey(150)
    facet = {(True, True): 245, (False, False): 215, (True, False): 190, (False, True): 170}[(dx > 0, dy > 0)]
    return grey(facet + n(4))

def crystal(x, y, n):
    # Long facets down the shard: bright and dark bands with a lit edge.
    band = [235, 200, 172, 214][(x // 4) % 4]
    edge = 20 if x % 4 == 0 else 0
    return grey(band + edge + n(4))

def crystal_tip(x, y, n): return grey(246 + n(6))

def brass(x, y, n):
    hi = 30 if (x + y) % 6 == 0 else 0
    edge = -30 if x in (0, 15) or y in (0, 15) else 0
    v = n(8)
    return 222 + hi + edge + v, 178 + hi + edge + v, 74 + edge + v

def rock(x, y, n):
    c = 92 + (14 if (x * 7 + y * 3) % 9 < 3 else 0) + n(10)
    return c, c - 3, c - 8

def bone(x, y, n):
    pit = (x * 5 + y * 11) % 17 == 0
    base = mix((182, 177, 162), (142, 138, 126), 0.5 + 0.5 * math.sin(x * 0.9 + y * 0.5))
    if pit: base = (101, 98, 90)
    return tuple(c + n(5) for c in base)

def bone_dark(x, y, n): return tuple(c + n(5) for c in (101, 98, 90))

def sinew(x, y, n):
    t = (x + y * 2) % 5
    base = [(232, 132, 115), (181, 103, 90), (181, 103, 90), (129, 73, 64), (200, 115, 100)][t]
    return tuple(c + n(6) for c in base)

def enamel(x, y, n):
    hi = 18 if x in (3, 4) else 0
    return 233 + hi + n(5), 226 + hi + n(5), 200 + hi + n(5)

def root(x, y, n):
    return tuple(c + n(7) for c in mix((166, 161, 142), (120, 104, 82), y / 15))

def eye_white(x, y, n):
    vein = (x * 3 + y * 5) % 41 == 0 and y > 3
    if vein: return 205, 120, 120
    return 190 + n(5), 245 + n(5), 228 + n(5)

def iris(x, y, n):
    d = math.hypot(x - 7.5, y - 7.5)
    if d < 2.3: return 18, 34, 30
    if d < 4.2: return 120 + n(8), 235 + n(8), 205 + n(8)
    if d < 6.6: return mix((127, 220, 190), (60, 140, 120), (d - 4.2) / 2.4)
    if d < 7.6: return 40, 80, 72
    return 190, 245, 228

def stalk(x, y, n):
    t = (y + (x // 3)) % 4
    return tuple(c + n(6) for c in [(129, 73, 64), (100, 55, 48), (72, 41, 36), (110, 62, 54)][t])

def carapace(x, y, n):
    m = math.sin(x * 0.8) * math.cos(y * 0.6)
    return tuple(c + n(6) for c in mix((66, 87, 41), (93, 122, 58), 0.5 + 0.5 * m))

def carapace_ridge(x, y, n):
    return tuple(c + n(6) for c in mix((119, 156, 74), (93, 122, 58), y / 15))

def carapace_dark(x, y, n): return tuple(c + n(4) for c in (37, 48, 23))

def moss(x, y, n):
    return (140, 175, 80) if (x * 3 + y * 7) % 5 < 2 else (104, 140, 60)

def heart(x, y, n):
    m = math.sin(x * 0.7 + 1) * math.sin(y * 0.9)
    return tuple(c + n(6) for c in mix((163, 36, 59), (209, 46, 75), 0.5 + 0.5 * m))

def heart_dark(x, y, n): return tuple(c + n(6) for c in mix((116, 25, 42), (65, 14, 23), y / 15))

def vein(x, y, n): return 88 + n(6), 22 + n(4), 60 + n(6)

def heart_core(x, y, n):
    d = math.hypot(x - 7.5, y - 7.5)
    return mix((255, 236, 214), (255, 92, 120), min(1, d / 8))

def hot(x, y, n):
    scale = 8 * math.sin(x * 0.9 + y * 0.4)
    return grey(232 + scale + n(5))

def hammered(x, y, n):
    # Overlapping round dents, each darker in its centre.
    v = 238
    for cx, cy in ((3, 3), (10, 2), (6, 8), (13, 9), (2, 12), (9, 13)):
        d = math.hypot(x - cx, y - cy)
        if d < 2.6: v -= 34 * (1 - d / 2.6)
    return grey(v + n(4))

def rune(x, y, n):
    # A bright glyph band: a centre line with short ticks.
    on = y in (7, 8) or (x % 4 == 1 and y in (5, 6, 9, 10)) or (x % 8 == 3 and y in (4, 11))
    return grey(255 if on else 150 + n(6))

def iron(x, y, n):
    scratch = 12 if (x * 3 + y * 7) % 11 == 0 else 0
    edge = 16 if x in (0, 15) or y in (0, 15) else 0
    v = 74 + scratch + edge + n(5)
    return v, v, v + 6

# block materials
def stone(x, y, n):
    row = y // 4
    off = 4 if row % 2 else 0
    mortar = y % 4 == 3 or (x + off) % 8 == 7
    v = (78 if mortar else 122 + 10 * math.sin(((x + off) // 8) * 2.1 + row) ) + n(8)
    return v, v - 2, v - 6

def stone_dark(x, y, n):
    v = 82 + (16 if (x * 5 + y * 3) % 7 < 2 else 0) + (-18 if (x + y * 3) % 11 == 0 else 0) + n(8)
    return v, v - 2, v - 4

def trim(x, y, n):
    # Light greyscale plate (tinted per tier) with rivets and a bevel.
    bevel = 22 if y == 0 or x == 0 else (-26 if y == 15 or x == 15 else 0)
    rivet = (x % 8 == 3 and y % 8 == 3)
    v = 200 + bevel + 6 * math.sin(y * 2.1) + n(5)
    if rivet: v = 250
    if (x % 8 == 4 and y % 8 == 4): v = 140
    return grey(v)

def anvil(x, y, n):
    v = 186 + (-24 if (x * 5 + y * 3) % 9 == 0 else 0) + 6 * math.sin(x * 1.1) + n(6)
    return grey(v)

def anvil_face(x, y, n):
    v = 228 - 3 * abs(y - 7.5) + n(4)
    return grey(v)

def embers(x, y, n):
    t = 0.5 + 0.5 * math.sin(x * 1.3 + math.sin(y * 0.8) * 2) * math.cos(y * 1.1 - x * 0.4)
    if (x * 7 + y * 5) % 13 < 2: return 60 + n(8), 40, 34          # dark coal flecks
    return mix((210, 60, 18), (255, 220, 110), t)

def coal(x, y, n):
    if (x * 3 + y * 7) % 11 == 0: return 240, 110, 40
    v = 36 + n(8)
    return v, v - 4, v - 6

def fire(x, y, n):
    t = y / 15
    flick = 0.15 * math.sin(x * 1.7 + y)
    return mix((255, 236, 150), (220, 70, 20), max(0, min(1, 1 - t + flick)))

def rune_plate(x, y, n):
    on = (x in (3, 12) and 2 <= y <= 13) or (y in (2, 13) and 3 <= x <= 12) or \
         (x == 7 and 4 <= y <= 11) or (y == 7 and 5 <= x <= 10) or (x + y == 14 and 5 <= x <= 9)
    if on: return 236, 196, 255
    return mix((92, 54, 140), (130, 80, 190), 0.5 + 0.4 * math.sin(x * 0.9 + y * 0.6) + n(0.1))

def planks(x, y, n):
    board = y // 4
    seam = y % 4 == 3
    grain = 9 * math.sin(x * 0.9 + board * 2.3) + n(6)
    v = (-30 if seam else 0) + (-14 if (x + board * 5) % 9 == 0 else 0)
    return 128 + grain + v, 90 + grain * 0.8 + v, 56 + grain * 0.5 + v

def log_side(x, y, n):
    furrow = -28 if (x * 2 + (y // 3)) % 5 == 0 else 0
    v = n(8)
    return 92 + furrow + v, 66 + furrow + v, 42 + furrow * 0.6 + v

def log_top(x, y, n):
    d = math.hypot(x - 7.5, y - 7.5)
    if d > 7: return log_side(x, y, n)
    ring = -18 if int(d * 1.2) % 2 else 0
    return 176 + ring + n(5), 136 + ring + n(5), 84 + ring + n(4)

def leather(x, y, n):
    fold = -34 if x % 3 == 0 else (14 if x % 3 == 1 else 0)
    v = n(5)
    return 120 + fold + v, 52 + fold * 0.6 + v, 38 + fold * 0.5 + v

def water(x, y, n):
    rip = 0.5 + 0.5 * math.sin(x * 0.8 + y * 0.35) * math.sin(y * 0.9 - x * 0.2)
    return mix((30, 70, 150), (70, 130, 205), rip)

def paper(x, y, n):
    glyph = (y % 4 == 1 and 2 <= x <= 13 and (x * 7 + y) % 5 != 0) or \
            (y % 4 == 2 and (x * 3 + y) % 4 == 0 and 2 <= x <= 13)
    if glyph: return 255, 176, 60
    edge = -24 if x in (0, 15) or y in (0, 15) else 0
    return 236 + edge + n(4), 222 + edge + n(4), 182 + edge + n(4)

def amethyst(x, y, n):
    dx, dy = x - 7.5, y - 7.5
    facet = 30 if (dx > 0) == (dy > 0) else 0
    return mix((150, 90, 220), (240, 210, 255), min(1, (facet + 140 - 4 * max(abs(dx), abs(dy))) / 170))

def ink(x, y, n):
    hi = 50 if (x, y) in ((4, 4), (5, 4), (4, 5)) else 0
    return 24 + hi + n(4), 26 + hi + n(4), 44 + hi + n(4)


def cover(x, y, n):
    # Dark oxblood leather with a tooled border.
    border = x in (1, 14) or y in (1, 14)
    base = (92, 30, 26) if not border else (128, 52, 34)
    return tuple(c + n(5) for c in base)

def page(x, y, n):
    line = y % 3 == 0
    v = (226, 214, 184) if not line else (196, 184, 156)
    return tuple(c + n(4) for c in v)

def cloth(x, y, n):
    weave = 10 if (x + y) % 2 == 0 else -6
    return tuple(c + weave + n(5) for c in (170, 146, 108))

def flux(x, y, n):
    # Pale borax grains with blue and red specks.
    k = (x * 7 + y * 13) % 23
    if k == 0: return 90, 130, 220
    if k == 11: return 200, 70, 60
    v = 222 + n(14)
    return v, v, v - 6

# rf49: the newer Facsimile parts.
def membrane(x, y, n):
    # Skin stretched thin between finger bones: dark, veined, the light coming through it.
    v = abs(math.sin(x * 0.7 + y * 0.35) * math.cos(y * 0.5 - x * 0.2))
    if v < 0.08: return 86 + n(5), 26 + n(4), 34 + n(4)
    return tuple(c + n(6) for c in mix((152, 108, 100), (118, 80, 76), y / 15))

def gill_flesh(x, y, n):
    m = math.sin(x * 0.6) * math.cos(y * 0.8)
    return tuple(c + n(6) for c in mix((140, 160, 150), (168, 182, 172), 0.5 + 0.5 * m))

def gill_red(x, y, n):
    return tuple(c + n(8) for c in ((178, 40, 52) if (x + y) % 3 else (130, 24, 36)))

def fin_web(x, y, n):
    # Thin skin with the light coming through: rosy, darker fine rays running up it.
    if x % 4 == 1: return 150 + n(5), 92 + n(4), 96 + n(4)
    t = 0.5 + 0.5 * math.sin(y * 0.6)
    return tuple(c + n(5) for c in mix((214, 158, 150), (190, 130, 128), t))

def bile(x, y, n):
    d = math.hypot(x - 5, y - 5)
    if d < 2.2: return 246, 242, 196
    m = math.sin(x * 0.9 + 1) * math.sin(y * 0.7)
    return tuple(c + n(6) for c in mix((190, 186, 76), (150, 156, 56), 0.5 + 0.5 * m))

def cord(x, y, n):
    t = (x + y * 2) % 6
    base = [(170, 52, 62), (150, 42, 52), (124, 32, 42), (150, 42, 52), (190, 70, 78), (170, 52, 62)][t]
    return tuple(c + n(6) for c in base)

# rf54: the sea's.
def sharkskin(x, y, n):
    t = 0.5 + 0.5 * math.sin(x * 0.5 + y * 0.3)
    return tuple(c + n(7) for c in mix((150, 160, 172), (112, 122, 136), t))

def fish_scale(x, y, n):
    u, v = (x + (y // 3 % 2) * 2) % 4, y % 3
    base = (210, 216, 222) if (u - 1.5) ** 2 + (v - 2.5) ** 2 < 4 else (128, 136, 150)
    return tuple(c + n(6) for c in base)

def scale_rim(x, y, n): return tuple(c + n(5) for c in (236, 240, 244))

def fluke_web(x, y, n):
    # The pale underside of the hide, fine rays fanning through it.
    if (x + y // 3) % 5 == 0: return tuple(c + n(4) for c in (150, 160, 172))
    t = 0.5 + 0.5 * math.sin(y * 0.9)
    return tuple(c + n(5) for c in mix((204, 212, 220), (176, 186, 198), t))

def glow(x, y, n):
    d = math.hypot(x - 7.5, y - 7.5)
    return tuple(clamp(c + n(4)) for c in mix((226, 255, 246), (120, 236, 214), min(1, d / 9)))

def whisker(x, y, n): return tuple(c + n(6) for c in mix((150, 138, 110), (112, 100, 78), (x + y) % 4 / 4))

def jawbone(x, y, n):
    v = 224 + n(10) - (y % 5 == 0) * 14
    return v, v - 4, v - 22

ITEM_TEX = dict(sharkskin=sharkskin, fish_scale=fish_scale, scale_rim=scale_rim, fluke_web=fluke_web, glow=glow,
                whisker=whisker, jawbone=jawbone, membrane=membrane, gill_flesh=gill_flesh, gill_red=gill_red, fin_web=fin_web, bile=bile, cord=cord, gem=gem, crystal=crystal, crystal_tip=crystal_tip, brass=brass, rock=rock, bone=bone,
                bone_dark=bone_dark, sinew=sinew, enamel=enamel, root=root, eye_white=eye_white, iris=iris,
                stalk=stalk, carapace=carapace, carapace_ridge=carapace_ridge, carapace_dark=carapace_dark,
                moss=moss, heart=heart, heart_dark=heart_dark, vein=vein, heart_core=heart_core, hot=hot,
                hammered=hammered, rune=rune, iron=iron, cover=cover, page=page,
                cloth=cloth, flux=flux)
BLOCK_TEX = dict(stone=stone, stone_dark=stone_dark, trim=trim, anvil=anvil, anvil_face=anvil_face,
                 embers=embers, coal=coal, fire=fire, rune_plate=rune_plate, planks=planks, log_side=log_side,
                 log_top=log_top, leather=leather, water=water, paper=paper, amethyst=amethyst, ink=ink,
                 iron=iron, brass=brass)

# --- alchemy lab materials (rf113) ---

def copper(x, y, n):
    # Hammered copper: warm orange-brown, dimpled, a lit top edge and a verdigris fleck or two.
    dimple = 14 * math.sin(x * 1.7 + y * 0.6) * math.cos(y * 1.3 - x * 0.4)
    bevel = 26 if y == 0 or x == 0 else (-30 if y == 15 or x == 15 else 0)
    if (x * 7 + y * 11) % 37 == 0: return 92 + n(6), 160 + n(6), 132 + n(6)
    return 184 + dimple + bevel + n(5), 104 + dimple * 0.6 + bevel * 0.7 + n(4), 62 + dimple * 0.4 + bevel * 0.4 + n(4)

def wax(x, y, n):
    t = 0.5 + 0.5 * math.sin(x * 0.7 + y * 0.5)
    return tuple(c + n(4) for c in mix((150, 24, 34), (196, 46, 56), t))

def brew(x, y, n):
    # A bright alchemical liquid: violet swirling into teal.
    t = 0.5 + 0.5 * math.sin(x * 0.6 + math.sin(y * 0.5) * 2.2)
    return mix((120, 70, 220), (60, 220, 200), t)

def marble(x, y, n):
    vein = 26 * max(0, 1 - abs(math.sin(x * 0.5 + y * 0.9) * 3))
    v = 206 - vein + n(5)
    return v, v - 2, v - 6

def powder(x, y, n):
    v = 224 + n(14)
    return v, v - 8, v - 26

def glass_alpha(x, y):
    """Clear glass: an opaque frame and a couple of streaks of light; the rest see-through."""
    if x in (0, 15) or y in (0, 15): return (196, 222, 232, 255)
    if (x + y) in (5, 6) and 2 <= x <= 6: return (240, 250, 255, 255)
    if (x + y) == 9 and 3 <= x <= 5: return (230, 244, 250, 255)
    return (0, 0, 0, 0)

def paint_rgba(folder, name, fn):
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16): im.putpixel((x, y), fn(x, y))
    im.save(f'{folder}/{name}.png')

def liquid(x, y, n):
    # Item liquid, light so the brew colour tints it (tint 0).
    t = 0.5 + 0.5 * math.sin(x * 0.8 + y * 0.4)
    v = 200 + 40 * t + n(4)
    return v, v, v

def cinder(x, y, n):
    # Charcoal, split by thin cracks that glow from the core (rf486, the Phoenix Cinder).
    crack = (x * 3 + y * 5) % 13 == 0 or (x - y * 2) % 11 == 0 and 3 <= x <= 12
    if crack: return 255, 150 + n(20), 40
    v = 44 + (12 if (x * 7 + y * 3) % 9 < 2 else 0) + n(6)
    return v, v - 4, v - 6

def cinder_core(x, y, n):
    d = math.hypot(x - 7.5, y - 7.5)
    return mix((255, 246, 196), (255, 118, 34), min(1, d / 9))

def flame(x, y, n):
    return mix((255, 236, 140), (255, 104, 30), y / 15)

def notebook(x, y, n):
    # The Casebook's boards: a black-green cloth hard cover, pebbled, its edges rubbed lighter.
    edge = x in (0, 15) or y in (0, 15)
    pebble = 6 if (x * 5 + y * 3) % 7 == 0 else 0
    base = (44, 52, 46) if not edge else (70, 78, 68)
    return tuple(c + pebble + n(4) for c in base)

def band(x, y, n):
    # A red elastic band, ribbed.
    rib = 14 if y % 2 == 0 else 0
    return 150 + rib + n(6), 36 + n(4), 32 + n(4)

def card(x, y, n):
    # An index card: pale, a red rule along the top, faint blue lines under it.
    if y == 3: return 196 + n(4), 70 + n(4), 64 + n(4)
    if y > 3 and y % 3 == 0: return 186 + n(3), 200 + n(3), 214 + n(3)
    return 236 + n(4), 230 + n(4), 214 + n(4)

def pencil(x, y, n):
    # A yellow pencil's flats, the lead at its end.
    v = (226, 182, 58) if x % 4 else (196, 150, 40)
    return tuple(c + n(5) for c in v)

ITEM_TEX.update(copper=copper, liquid=liquid, cinder=cinder, cinder_core=cinder_core, flame=flame,
                notebook=notebook, band=band, card=card, pencil=pencil)
BLOCK_TEX.update(copper=copper, wax=wax, brew=brew, marble=marble, powder=powder)

for name, fn in ITEM_TEX.items(): paint(ITEX, name, fn)
# The workshop block materials are painted by tools/kiln_textures.py since plan 09 (indexed pixel art on the shared
# ramps in tools/palette.py); BLOCK_TEX's functions above are kept only as the list of names this script owns.
import kiln_textures
kiln_textures.write_workshop(set(BLOCK_TEX) | {'glass'})

# --- model building -----------------------------------------------------------------------------

FACE_SIZES = lambda dx, dy, dz: {'north': (dx, dy), 'south': (dx, dy), 'east': (dz, dy), 'west': (dz, dy),
                                 'up': (dx, dz), 'down': (dx, dz)}

class Model:
    """Cuboids textured from materials. tints maps material -> tintindex; glow is the set of
    full-bright materials (an element is full-bright when its main material is)."""

    def __init__(self, tex_ns, tints=None, glow=(), credit='tools/gen_item_models.py'):
        self.ns = tex_ns
        self.tints = tints or {}
        self.glow = set(glow)
        self.elements = []
        self.used = set()
        # Plan 01 (living blocks): while set, boxes belong to this moving part (block/<id>__<part>, see split_living).
        self.part = None

    def box(self, frm, to, mat, rot=None, faces=None, face_mat=None, full=(), shade=None):
        frm = [round(v, 3) for v in frm]; to = [round(v, 3) for v in to]
        dx, dy, dz = (round(to[i] - frm[i], 3) for i in range(3))
        assert dx > 0 and dy > 0 and dz > 0, (frm, to)
        assert all(-16 <= v <= 32 for v in frm + to), (frm, to)
        el = {'from': frm, 'to': to, 'faces': {}}
        if rot:
            axis, angle, origin = rot
            assert angle in (-45, -22.5, 0, 22.5, 45), angle
            el['rotation'] = {'angle': angle, 'axis': axis, 'origin': [round(v, 3) for v in origin]}
        for face, (w, h) in FACE_SIZES(dx, dy, dz).items():
            if faces and face not in faces: continue
            m = (face_mat or {}).get(face, mat)
            self.used.add(m)
            if face in full:
                uv = [0, 0, 16, 16]
            else:
                w, h = max(0.5, min(16, w)), max(0.5, min(16, h))
                u0 = (frm[0] * 3 + frm[2] * 5) % max(0.01, 16 - w) if w < 16 else 0
                v0 = (frm[1] * 7) % max(0.01, 16 - h) if h < 16 else 0
                uv = [round(u0, 2), round(v0, 2), round(u0 + w, 2), round(v0 + h, 2)]
            assert all(0 <= v <= 16 for v in uv), uv
            f = {'uv': uv, 'texture': '#' + m}
            if m in self.tints: f['tintindex'] = self.tints[m]
            el['faces'][face] = f
        if mat in self.glow:
            el['shade'] = False
            el['forge_data'] = {'block_light': 15, 'sky_light': 15}
        elif shade is False:
            el['shade'] = False
        if self.part: el['_part'] = self.part
        self.elements.append(el)
        return el

    def textures(self, particle):
        t = {m: f'relicforge:{self.ns}/{m}' for m in sorted(self.used)}
        t['particle'] = f'relicforge:{self.ns}/{particle}'
        return t

def copy(d): return json.loads(json.dumps(d))

# --- display transforms -------------------------------------------------------------------------

# A small object seen three-quarter on, its front (south, +z) toward you (as the artifact objects).
OBJECT = {
    'gui': {'rotation': [20, -30, 0], 'translation': [0, 0, 0], 'scale': [0.8, 0.8, 0.8]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.35, 0.35, 0.35]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [0.75, 0.75, 0.75]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [75, 225, 0], 'translation': [0, 2.5, 0], 'scale': [0.45, 0.45, 0.45]},
    'thirdperson_lefthand': {'rotation': [75, 225, 0], 'translation': [0, 2.5, 0], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_righthand': {'rotation': [0, 225, 0], 'translation': [0, 1, 0], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_lefthand': {'rotation': [0, 45, 0], 'translation': [0, 1, 0], 'scale': [0.45, 0.45, 0.45]},
}

def object_display(gui=0.8, rot=(20, -30, 0), ty=0):
    d = copy(OBJECT)
    d['gui'] = {'rotation': list(rot), 'translation': [0, ty, 0], 'scale': [gui] * 3}
    return d

# Vanilla handheld (as the conjured weapons): the upright tool laid on the sword diagonal.
HANDHELD = {
    'thirdperson_righthand': {'rotation': [0, -90, 55], 'translation': [0, 4, 0.5], 'scale': [0.85, 0.85, 0.85]},
    'thirdperson_lefthand': {'rotation': [0, 90, -55], 'translation': [0, 4, 0.5], 'scale': [0.85, 0.85, 0.85]},
    'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
}

def tool_display(gui_scale=0.72, gui_tilt=(15, 30)):
    d = {}
    for k, v in HANDHELD.items():
        v = copy(v); v['rotation'][2] += -45; d[k] = v
    d['gui'] = {'rotation': [gui_tilt[0], gui_tilt[1], -45], 'translation': [0, 0, 0], 'scale': [gui_scale] * 3}
    return d

def item_json(m, display, particle):
    return {'credit': 'Relic Forge, generated by tools/gen_item_models.py',
            'textures': m.textures(particle), 'elements': m.elements, 'display': display}

def rounded(m, cx, cy, cz, rx, ry, rz, mat, steps=((0, 0.55), (0.15, 0.85), (0.32, 1), (0.68, 1), (0.85, 0.85), (1, 0.55))):
    """A rounded lump: crossing slabs, widest in the middle (y from cy - ry to cy + ry)."""
    y0, h = cy - ry, 2 * ry
    for (a, wa), (b, wb) in zip(steps, steps[1:]):
        w = min(wa, wb)
        ya, yb = y0 + a * h, y0 + b * h
        m.box([cx - rx * w, ya, cz - rz * w * 0.7], [cx + rx * w, yb, cz + rz * w * 0.7], mat)
        m.box([cx - rx * w * 0.7, ya, cz - rz * w], [cx + rx * w * 0.7, yb, cz + rz * w], mat)

# --- items --------------------------------------------------------------------------------------

def relic(touched=False, maw=0, ash=False, knot=False):
    m = Model('item/model', tints={'gem': 0}, glow={'gem', 'lattice', 'hot'})
    # Claw mount: foot, stem, cup and four prongs gripping the gem's faces. An Ashen relic (the Wither's evolution,
    # Nether/End step 8) has its mount burnt to charcoal, embers glowing in the seams.
    metal = 'cinder' if ash else 'brass'
    m.box([5, 0, 5], [11, 0.75, 11], metal)
    m.box([6.75, 0.75, 6.75], [9.25, 2, 9.25], metal)
    m.box([5, 2, 5], [11, 3.25, 11], metal)
    m.box([5.75, 3.25, 5.75], [10.25, 3.75, 10.25], metal)
    for sx, sz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        px, pz = 8 + sx * 3.1, 8 + sz * 3.1
        m.box([px - 0.5, 2.5, pz - 0.5], [px + 0.5, 8, pz + 0.5], metal)
        tx, tz = 8 + sx * 2.5, 8 + sz * 2.5
        m.box([tx - 0.5, 7.5, tz - 0.5], [tx + 0.5, 9, tz + 0.5], metal)
    if ash:
        # Ember seams: a glowing line where the foot meets the stem and round the cup's lip, and a crack up one prong.
        m.box([4.9, 0.75, 4.9], [11.1, 0.95, 11.1], 'hot')
        m.box([4.9, 3.25, 4.9], [11.1, 3.4, 11.1], 'hot')
        m.box([10.55, 4, 10.55], [10.75, 7, 10.75], 'hot')
    if knot:
        # Knotted (the Dragon's evolution): a cord tied round the girdle, its knot and two tails hanging at the front.
        for x0, z0, x1, z1 in ((4.4, 4.4, 11.6, 4.8), (4.4, 11.2, 11.6, 11.6), (4.4, 4.8, 4.8, 11.2), (11.2, 4.8, 11.6, 11.2)):
            m.box([x0, 7.6, z0], [x1, 8.1, z1], 'cord')
        m.box([7.4, 7.2, 3.9], [8.6, 8.5, 4.4], 'cord')
        m.box([7.3, 5.4, 3.95], [7.7, 7.2, 4.3], 'cord')
        m.box([8.3, 5.8, 3.95], [8.7, 7.2, 4.3], 'cord')
    # The faceted gem, turned 45 degrees: crown, girdle, pavilion.
    r = ('y', 45, [8, 8, 8])
    m.box([6.75, 2.75, 6.75], [9.25, 4, 9.25], 'gem', r)
    m.box([5.5, 4, 5.5], [10.5, 5.5, 10.5], 'gem', r)
    m.box([4.6, 5.5, 4.6], [11.4, 9, 11.4], 'gem', r)
    m.box([5.5, 9, 5.5], [10.5, 10.5, 10.5], 'gem', r)
    m.box([6.5, 10.5, 6.5], [9.5, 11.5, 9.5], 'gem', r)
    m.box([5.4, 6, 5.4], [10.6, 8.5, 10.6], 'gem')          # unturned girdle: the facets between
    if touched:
        # Blight-touched (the Annex, step 7c): lattice ribs in the Hive's blue, a lit band round the girdle, and
        # flakes lifting off the crown.
        for x0, z0, x1, z1 in ((4.3, 4.3, 11.7, 4.65), (4.3, 11.35, 11.7, 11.7), (4.3, 4.65, 4.65, 11.35), (11.35, 4.65, 11.7, 11.35)):
            m.box([x0, 6.9, z0], [x1, 7.3, z1], 'lattice')
        for sx, sz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
            px, pz = 8 + sx * 3.55, 8 + sz * 3.55
            m.box([px - 0.2, 3.6, pz - 0.2], [px + 0.2, 9.6, pz + 0.2], 'lattice')
        m.box([7.1, 12.4, 7.6], [7.7, 13.0, 8.2], 'lattice')
        m.box([8.6, 13.4, 8.1], [9.0, 13.8, 8.5], 'lattice')
        m.box([7.9, 14.4, 7.2], [8.2, 14.7, 7.5], 'lattice')
    if maw:
        ravenous_maw(m, maw)
    j = item_json(m, object_display(1.0, (25, -30, 0), 0.5), 'gem')
    if not touched and not maw and not ash and not knot:
        # A Ravenous Edge grows a stage per open branch (polish P10; client predicate relicforge:ravenous = branches / 5).
        j['overrides'] = [{'predicate': {'relicforge:ravenous': round(n / 5, 2)}, 'model': f'relicforge:item/relic_ravenous_{n}'}
                          for n in range(1, 6)]
        j['overrides'].append({'predicate': {'relicforge:touched': 1}, 'model': 'relicforge:item/relic_touched'})
        # Boss evolutions (Nether/End step 8; client predicate relicforge:evolved, 0.5 Knotted, 1 Ashen).
        j['overrides'].append({'predicate': {'relicforge:evolved': 0.5}, 'model': 'relicforge:item/relic_knotted'})
        j['overrides'].append({'predicate': {'relicforge:evolved': 1}, 'model': 'relicforge:item/relic_ashen'})
    return j

def ravenous_maw(m, stage):
    """A Ravenous Edge's growth (cornerstone 34, polish P10), one stage per open branch: blocky fangs from the cup, then a
    crown of spines, sinew lashings over the prongs, and at five a jaw closing round the foot. Stylised, never organic:
    the life is in the growl and the bite, not the shape."""
    # Fangs from the cup's rim, in the gaps between the prongs: front and back first, then the sides; longer from stage 4.
    fangs = [(8, 4.6), (8, 11.4)] + ([(4.6, 8), (11.4, 8)] if stage >= 2 else [])
    tall = 3.2 if stage >= 4 else 2.4
    for fx, fz in fangs:
        m.box([fx - 0.55, 3.25, fz - 0.55], [fx + 0.55, 3.25 + tall * 0.6, fz + 0.55], 'bone')
        m.box([fx - 0.3, 3.25 + tall * 0.6, fz - 0.3], [fx + 0.3, 3.25 + tall, fz + 0.3], 'bone')
    if stage >= 3:
        # A crown of short spines round the gem's shoulder.
        for sx, sz in ((-1, 0), (1, 0), (0, -1), (0, 1), (-0.7, -0.7), (0.7, -0.7), (-0.7, 0.7), (0.7, 0.7)):
            cx, cz = 8 + sx * 2.6, 8 + sz * 2.6
            m.box([cx - 0.25, 10.2, cz - 0.25], [cx + 0.25, 11.6 if abs(sx) + abs(sz) < 1.2 else 11.0, cz + 0.25], 'bone_dark')
    if stage >= 4:
        # Sinew lashed round each prong.
        for sx, sz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
            px, pz = 8 + sx * 3.1, 8 + sz * 3.1
            m.box([px - 0.7, 5.0, pz - 0.7], [px + 0.7, 5.6, pz + 0.7], 'sinew')
            m.box([px - 0.7, 6.6, pz - 0.7], [px + 0.7, 7.2, pz + 0.7], 'sinew')
    if stage >= 5:
        # The jaw: a jawbone ring round the foot, teeth up along its rim.
        m.box([3.6, 0, 3.6], [12.4, 1.4, 4.6], 'jawbone')
        m.box([3.6, 0, 11.4], [12.4, 1.4, 12.4], 'jawbone')
        m.box([3.6, 0, 4.6], [4.6, 1.4, 11.4], 'jawbone')
        m.box([11.4, 0, 4.6], [12.4, 1.4, 11.4], 'jawbone')
        for t in (5.0, 7.0, 9.0, 11.0):
            m.box([t - 0.3, 1.4, 3.8], [t + 0.3, 2.4, 4.4], 'bone')
            m.box([t - 0.3, 1.4, 11.6], [t + 0.3, 2.4, 12.2], 'bone')

def relic_shard():
    m = Model('item/model', tints={'crystal': 0, 'crystal_tip': 0}, glow={'crystal_tip'})
    m.box([3.5, 0, 5], [12.5, 1.5, 11], 'rock')
    m.box([4.5, 1.5, 6], [11, 2.25, 10], 'rock')
    # The big shard, leaning left.
    r1 = ('z', 22.5, [8, 1, 8])
    m.box([6.5, 1, 6.5], [9.5, 10, 9.5], 'crystal', r1)
    m.box([7, 10, 7], [9, 12.5, 9], 'crystal_tip', r1)
    m.box([7.5, 12.5, 7.5], [8.5, 14, 8.5], 'crystal_tip', r1)
    # A smaller one leaning right.
    r2 = ('z', -22.5, [10, 1, 8])
    m.box([9, 1, 7], [11.25, 7, 9.25], 'crystal', r2)
    m.box([9.5, 7, 7.5], [10.75, 8.75, 8.75], 'crystal_tip', r2)
    # A stub leaning forward.
    r3 = ('x', 22.5, [7, 1, 9])
    m.box([5.75, 1, 8.25], [7.75, 5, 10.25], 'crystal', r3)
    m.box([6.25, 5, 8.75], [7.25, 6.5, 9.75], 'crystal_tip', r3)
    return item_json(m, object_display(0.95, (20, -30, 0), 0.5), 'crystal')

def facsimile_plate():
    """A domed oval of bone, its rim curving down all round, pitted with holes; lies flat."""
    m = Model('item/model')
    m.box([4.75, 3, 3.5], [11.25, 4.5, 12.5], 'bone')                  # crown
    m.box([1.9, 3, 4.5], [4.9, 4.5, 11.5], 'bone', ('z', 22.5, [4.9, 3.75, 8]),
          face_mat={'down': 'bone_dark'})                              # sides, curving down
    m.box([11.1, 3, 4.5], [14.1, 4.5, 11.5], 'bone', ('z', -22.5, [11.1, 3.75, 8]),
          face_mat={'down': 'bone_dark'})
    m.box([5.5, 3, 12.4], [10.5, 4.5, 15], 'bone', ('x', 22.5, [8, 3.75, 12.4]),
          face_mat={'down': 'bone_dark'})                              # ends, curving down
    m.box([5.5, 3, 1], [10.5, 4.5, 3.6], 'bone', ('x', -22.5, [8, 3.75, 3.6]),
          face_mat={'down': 'bone_dark'})
    m.box([5.75, 4.5, 4.5], [10.25, 5.25, 11.5], 'bone')               # raised boss
    for x, z in ((6.25, 5.25), (8.75, 7.5), (6.5, 9.75)):
        m.box([x, 5.15, z], [x + 1, 5.35, z + 1], 'bone_dark', faces=('up',))   # holes
    return item_json(m, object_display(0.95, (40, -30, 0), 0), 'bone')

def facsimile_sinew():
    """A coil of sinew cord: eight-sided loops stacked two and a half turns high, a loose end
    trailing off to the front."""
    m = Model('item/model')
    c, t = 8, 1.5               # centre, cord thickness
    for i in range(20):
        a = 4.75 if i < 16 else 4.75 - 1.5   # the last half turn coils inside the top loop
        half = a * math.tan(math.radians(22.5)) + 0.45
        yy = 0.5 + i * (t / 8) + (t * 0.6 if i >= 16 else 0)
        side, diag = (i % 8) // 2, i % 2
        if side in (0, 2):
            z0 = c + a - t if side == 0 else c - a
            frm, to = [c - half, yy, z0], [c + half, yy + t, z0 + t]
        else:
            x0 = c + a - t if side == 1 else c - a
            frm, to = [x0, yy, c - half], [x0 + t, yy + t, c + half]
        m.box(frm, to, 'sinew', ('y', 45, [c, yy, c]) if diag else None)
    # The loose end leaves the bottom loop and trails out to the front.
    m.box([c - 3, 0, c + 3.25], [c - 1.2, 1.5, c + 7.5], 'sinew', ('y', -22.5, [c - 2, 0, c + 3.25]))
    m.box([c - 5, 0, c + 6.5], [c - 3.6, 1.2, c + 8], 'stalk', ('y', -22.5, [c - 2, 0, c + 3.25]))
    return item_json(m, object_display(0.88, (35, -30, 0), 0), 'sinew')

def facsimile_tooth():
    """A big fang with a forked root, curving toward +x as it tapers to a point; front faces +z."""
    m = Model('item/model')
    # Forked root: two short prongs tapering in toward each other, so it reads as a root, not legs.
    m.box([5.75, 0.5, 7.25], [7.5, 3, 8.75], 'root', ('z', 22.5, [6.6, 3, 8]))
    m.box([8.5, 0.5, 7.25], [10.25, 3, 8.75], 'root', ('z', -22.5, [9.4, 3, 8]))
    m.box([5, 2.5, 6.75], [11, 4.75, 9.25], 'root')
    m.box([4.75, 4.25, 6.5], [11.25, 5.25, 9.5], 'heart_dark')          # torn gum still round the neck
    m.box([5.25, 5.25, 6.6], [10.75, 5.75, 9.4], 'enamel')
    m.box([5, 5.5, 6.6], [11, 9, 9.4], 'enamel')                        # crown, straight
    # Bending: each segment hangs off the top centre of the last.
    m.box([5.6, 8.75, 6.85], [10.4, 12.5, 9.15], 'enamel', ('z', -22.5, [8, 9, 8]))
    tx, ty = 8 + 3.5 * math.sin(math.radians(22.5)), 9 + 3.5 * math.cos(math.radians(22.5))
    m.box([tx - 1.75, ty - 0.25, 7.15], [tx + 1.75, ty + 2.75, 8.85], 'enamel', ('z', -45, [tx, ty, 8]))
    ux, uy = tx + 2.5 * math.sin(math.radians(45)), ty + 2.5 * math.cos(math.radians(45))
    m.box([ux - 1, uy - 0.25, 7.45], [ux + 1, uy + 2, 8.55], 'enamel', ('z', -45, [ux, uy, 8]))
    vx, vy = ux + 1.75 * math.sin(math.radians(45)), uy + 1.75 * math.cos(math.radians(45))
    m.box([vx - 0.4, vy - 0.25, 7.7], [vx + 0.4, vy + 1.25, 8.3], 'enamel', ('z', -45, [vx, vy, 8]))
    return item_json(m, object_display(0.9, (10, -25, 0), -0.5), 'enamel')

def facsimile_eye():
    """An eyeball on a stalk of flesh, the iris looking out of the front (+z) and glowing."""
    m = Model('item/model', glow={'iris'})
    m.box([7, 0, 6.5], [9.5, 1, 9], 'stalk')                    # stalk, curling up behind
    m.box([7.25, 1, 7.5], [9.25, 4, 9.5], 'stalk', ('x', -22.5, [8, 1, 8.5]))
    rounded(m, 8, 8.5, 8, 4.5, 4.5, 4.5, 'eye_white')
    m.box([5.25, 6, 12.25], [10.75, 11.5, 12.75], 'iris', faces=('south',), full=('south',))
    m.box([5.25, 6, 12.25], [10.75, 11.5, 12.75], 'eye_white', faces=('east', 'west', 'up', 'down'))
    return item_json(m, object_display(0.9, (15, -30, 0), 0), 'eye_white')

def mutant_carapace():
    """A ridged shell segment: three overlapping arched bands, mossy on top; front edge +z."""
    m = Model('item/model')
    for i, (z0, z1, y0) in enumerate(((1.5, 6.5, 2.5), (5.5, 10.5, 3.25), (9.5, 14.5, 2.75))):
        h = 1.5
        m.box([5, y0, z0], [11, y0 + h, z1], 'carapace', face_mat={'down': 'carapace_dark'})
        m.box([2, y0, z0 + 0.25], [5.2, y0 + h, z1 - 0.25], 'carapace', ('z', 22.5, [5.2, y0 + h / 2, 8]),
              face_mat={'down': 'carapace_dark'})
        m.box([10.8, y0, z0 + 0.25], [14, y0 + h, z1 - 0.25], 'carapace', ('z', -22.5, [10.8, y0 + h / 2, 8]),
              face_mat={'down': 'carapace_dark'})
        # The raised ridge along each band's back edge.
        m.box([5, y0 + h, z1 - 1.25], [11, y0 + h + 0.75, z1 - 0.25], 'carapace_ridge')
        m.box([2.6, y0 + h - 0.3, z1 - 1.25], [5.2, y0 + h + 0.45, z1 - 0.25], 'carapace_ridge', ('z', 22.5, [5.2, y0 + h, 8]))
        m.box([10.8, y0 + h - 0.3, z1 - 1.25], [13.4, y0 + h + 0.45, z1 - 0.25], 'carapace_ridge', ('z', -22.5, [10.8, y0 + h, 8]))
    for x, z, y in ((6, 3, 4), (9, 8, 4.75), (7, 12, 4.25)):
        m.box([x, y, z], [x + 1.5, y + 0.6, z + 1.5], 'moss')
    return item_json(m, object_display(0.95, (35, -30, 0), 0), 'carapace')

def mutant_heart():
    """A lumpy heart: two lobes, vessels on top, dark veins, a glowing core showing at the front."""
    m = Model('item/model', glow={'heart_core'})
    m.box([7.25, 0.5, 7], [8.75, 2, 9], 'heart')                 # point
    m.box([6, 1.5, 6], [10, 4, 10], 'heart')
    rounded(m, 8, 6.75, 8, 4.5, 3.5, 3.75, 'heart')
    rounded(m, 5.75, 9.75, 8, 2.5, 2.25, 2.75, 'heart')         # lobes
    rounded(m, 10.25, 9.75, 8, 2.5, 2.25, 2.75, 'heart')
    m.box([6.75, 10.5, 8], [8.75, 14.5, 10], 'heart_dark')       # aorta and vessels
    m.box([8.75, 13, 8.25], [10.75, 14.25, 9.75], 'heart_dark')
    m.box([9.25, 11, 6], [10.75, 13.5, 7.5], 'heart_dark')
    m.box([5, 11, 6.5], [6.5, 12.75, 8], 'heart_dark')
    # Veins over the front.
    m.box([6.5, 4, 11.35], [7.25, 9.5, 11.6], 'vein')
    m.box([8.5, 6, 11.35], [9.25, 11, 11.6], 'vein')
    m.box([9.25, 5.5, 11.35], [11, 6.25, 11.6], 'vein')
    m.box([3.3, 6, 7], [3.55, 9, 7.75], 'vein')
    # The glowing core, bulging through the front of the heart.
    m.box([6.75, 5.25, 10.75], [9.25, 8.25, 11.75], 'heart_core', faces=('south', 'east', 'west', 'up', 'down'),
          full=('south',))
    return item_json(m, object_display(0.9, (15, -30, 0), 0), 'heart')

def facsimile_membrane():
    """A wing torn off at the wrist: three finger bones fanning out from a knuckle, skin stretched
    between them in steps, a hooked thumb; it lies flat."""
    m = Model('item/model')
    m.box([2, 0, 11.5], [4.5, 2, 14], 'bone')                                       # the knuckle
    m.box([1.25, 1.25, 12.25], [2.25, 2.5, 13.25], 'bone_dark')
    # The fingers: the middle one straight back, the outer two splayed.
    m.box([2.75, 0.5, 2], [3.75, 1.5, 12], 'bone')
    r1, r2 = ('y', -22.5, [3.25, 1, 12.5]), ('y', -45, [3.25, 1, 12.5])
    m.box([2.75, 0.5, 2.5], [3.75, 1.5, 12.5], 'bone', r1)
    m.box([2.75, 0.5, 3.5], [3.75, 1.5, 12.5], 'bone', r2)
    # The skin between, in steps: thin sheets just under the bones.
    for x0, x1, z0 in ((3.75, 6, 3), (6, 8, 4.5), (8, 10, 6.25), (10, 11.75, 8), (11.75, 13.25, 9.75)):
        m.box([x0, 0.75, z0], [x1, 1.1, 12.5], 'membrane')
    m.box([1, 0.75, 4], [2.75, 1.1, 11.5], 'membrane')
    m.box([4.5, 1.5, 13], [6, 2.25, 14.25], 'bone', ('y', -22.5, [4.5, 2, 13.5]))   # the thumb, hooked
    m.box([5.5, 1.5, 14], [6.25, 3, 14.75], 'bone_dark')
    return item_json(m, object_display(0.9, (45, -60, 0), 2), 'membrane')

def facsimile_gill():
    """A cut of grey-green flank with three gill slits, red filaments showing in each."""
    m = Model('item/model')
    m.box([2.5, 0, 3.5], [13.5, 2, 12.5], 'gill_flesh')
    m.box([3.25, 2, 4.25], [12.75, 2.5, 11.75], 'gill_flesh')
    for z in (5.25, 7.75, 10.25):
        m.box([4, 2.3, z - 0.6], [12, 2.6, z + 0.6], 'gill_red', faces=('up', 'north', 'south'))      # filaments
        m.box([4, 2.5, z + 0.6], [12, 3.1, z + 1.2], 'gill_flesh')                                  # the flap over it
    m.box([2.5, 0, 12.5], [13.5, 1.25, 13.25], 'gill_red')                                          # the raw cut edge
    return item_json(m, object_display(0.9, (40, -30, 0), 0), 'gill_flesh')

def facsimile_fin():
    """A fin of fingers: four jointed spars rising from a ridge of flesh, swept back, the skin stretched
    between them in a sheet that dips between each pair."""
    m = Model('item/model')
    m.box([3, 0, 6.75], [15, 1.75, 9.25], 'gill_flesh')
    m.box([3.75, 1.75, 7.25], [14.25, 2.25, 8.75], 'gill_flesh')
    def lean(x): return ('z', 22.5, [x, 1.5, 8])   # each piece leans about its own foot, so none lifts off the base
    spars = ((5, 11.5), (7.5, 10.25), (10, 8.75), (12.5, 7))
    for x, h in spars:
        m.box([x - 0.6, 1.5, 7.4], [x + 0.6, 1.5 + h, 8.6], 'bone', lean(x))
        m.box([x - 0.85, 1.5 + h * 0.45, 7.2], [x + 0.85, 2.2 + h * 0.45, 8.8], 'bone', lean(x))   # a knuckle
        m.box([x - 0.4, 1.5 + h, 7.6], [x + 0.4, 2.5 + h, 8.4], 'bone_dark', lean(x))              # the claw tip
    # The web: a sheet between each pair, as high as the shorter spar less a scallop, and a trailing flap.
    for (x0, h0), (x1, h1) in zip(spars, spars[1:]):
        h = min(h0, h1)
        m.box([x0 + 0.6, 1.5, 7.8], [x1 - 0.6, 1.5 + h - 1.5, 8.2], 'fin_web', lean((x0 + x1) / 2))
        m.box([x0 + 0.6, 1.5 + h - 1.5, 7.8], [x0 + 1.4, 1.5 + h - 0.4, 8.2], 'fin_web', lean((x0 + x1) / 2))
    m.box([13.1, 1.5, 7.8], [14.5, 5, 8.2], 'fin_web', lean(13.8))
    return item_json(m, object_display(0.9, (15, -30, 0), -0.5), 'fin_web')

def facsimile_rib():
    """A curved rib, gum still on the root, ending in a point like a tooth (one of the maw's)."""
    m = Model('item/model')
    m.box([1.5, 0, 6.5], [5.5, 2.5, 9.5], 'heart_dark')                             # the gum it was torn from
    m.box([4, 0.5, 7], [8.5, 2, 9], 'bone')
    m.box([7.5, 1, 7.1], [11.5, 2.4, 8.9], 'bone', ('z', 22.5, [8, 1.5, 8]))
    m.box([10.25, 3, 7.25], [13.25, 4.25, 8.75], 'bone', ('z', 45, [10.75, 3.5, 8]))
    m.box([12.25, 5.75, 7.4], [13.75, 9, 8.6], 'enamel', ('z', 22.5, [13, 6, 8]))   # the point
    m.box([12.6, 8.75, 7.65], [13.4, 10.5, 8.35], 'enamel', ('z', 22.5, [13, 6, 8]))
    return item_json(m, object_display(0.95, (10, -30, 0), 0), 'bone')

def facsimile_bile():
    """A blister cut loose: a swollen sac of yellow bile, veined, a puckered pore weeping on top."""
    m = Model('item/model')
    rounded(m, 8, 5, 8, 4.75, 5, 4.75, 'bile')
    rounded(m, 10.75, 3, 10.5, 2, 2, 2, 'bile')                                    # a smaller one beside it
    m.box([7, 10, 7], [9, 10.75, 9], 'heart_dark')                                 # the pore
    m.box([7.5, 10.5, 7.5], [8.5, 11, 8.5], 'vein')
    m.box([3.1, 3, 7.5], [3.35, 8, 8.25], 'vein')
    m.box([6, 2, 12.15], [6.75, 7, 12.4], 'vein')
    m.box([8.5, 5, 12.15], [11, 5.75, 12.4], 'vein')
    return item_json(m, object_display(0.9, (20, -30, 0), 0), 'bile')

def facsimile_cord():
    """A coil of umbilical cord, the small hooked hand at its end lying on top."""
    m = Model('item/model')
    c, t = 8, 1.5
    for i in range(16):
        a = 4.75
        half = a * math.tan(math.radians(22.5)) + 0.45
        yy = 0.5 + i * (t / 8)
        side, diag = (i % 8) // 2, i % 2
        if side in (0, 2):
            z0 = c + a - t if side == 0 else c - a
            frm, to = [c - half, yy, z0], [c + half, yy + t, z0 + t]
        else:
            x0 = c + a - t if side == 1 else c - a
            frm, to = [x0, yy, c - half], [x0 + t, yy + t, c + half]
        m.box(frm, to, 'cord', ('y', 45, [c, yy, c]) if diag else None)
    # The hand: a small palm across the coil, three fingers curled into hooks.
    m.box([5.5, 3.25, 6.75], [9.5, 4.25, 9.75], 'gill_flesh')
    for x in (6, 7.5, 9):
        m.box([x - 0.4, 3.25, 9.75], [x + 0.4, 4.25, 12.5], 'bone')
        m.box([x - 0.4, 4.25, 11.75], [x + 0.4, 5.5, 12.5], 'bone')
        m.box([x - 0.4, 4.75, 10.75], [x + 0.4, 5.5, 11.75], 'bone')
    return item_json(m, object_display(0.88, (35, -30, 0), 0), 'cord')

def facsimile_fang():
    """A shark's tooth: a broad serrated triangle on a dark root, the edge notched."""
    m = Model('item/model')
    m.box([4, 0, 7], [12, 2.5, 9], 'bone_dark')                                     # the root
    for i, (x0, x1) in enumerate(((4.5, 11.5), (5.25, 10.75), (6, 10), (6.75, 9.25), (7.4, 8.6))):
        y = 2.5 + i * 2
        m.box([x0, y, 7.2], [x1, y + 2, 8.8], 'enamel')
        m.box([x0 - 0.3, y + 0.5, 7.6], [x0, y + 1.2, 8.4], 'enamel')             # serrations
        m.box([x1, y + 0.5, 7.6], [x1 + 0.3, y + 1.2, 8.4], 'enamel')
    m.box([7.6, 12.5, 7.6], [8.4, 13.5, 8.4], 'enamel')
    return item_json(m, object_display(0.95, (10, -30, 0), -1), 'enamel')

def facsimile_scale():
    """A torn patch of hide: overlapping scales on a dark backing, curled a little at one corner."""
    m = Model('item/model')
    m.box([2.5, 0, 2.5], [13.5, 1, 13.5], 'sharkskin')
    for i, z in enumerate((3, 5.5, 8, 10.5)):
        for x in ((3, 6, 9) if i % 2 else (4.5, 7.5, 10.5)):
            m.box([x, 1, z], [x + 2.75, 1.6, z + 2.4], 'fish_scale', faces=('up', 'north', 'east', 'west', 'south'))
            m.box([x, 1.6, z + 2], [x + 2.75, 1.8, z + 2.4], 'scale_rim', faces=('up', 'south'))
    m.box([11.5, 1, 11.5], [13.5, 2.5, 13.5], 'sharkskin', ('y', 45, [12.5, 1, 12.5]))
    return item_json(m, object_display(0.9, (45, -30, 0), 0), 'fish_scale')

def chain(m, x, y, z, links, mat, up=True, dz=None):
    """Bend a limb out of straight links, each hung off the end of the last: links = [(angle, length, width)],
    angles about z (positive leans toward -x going up, toward +x going down). Returns the end point."""
    for angle, ln, w in links:
        d = dz if dz is not None else w
        if up:
            m.box([x - w / 2, y - 0.2, z - d / 2], [x + w / 2, y + ln, z + d / 2], mat, ('z', angle, [x, y, z]) if angle else None)
            a = math.radians(angle); x, y = x - ln * math.sin(a), y + ln * math.cos(a)
        else:
            m.box([x - w / 2, y - ln, z - d / 2], [x + w / 2, y + 0.2, z + d / 2], mat, ('z', angle, [x, y, z]) if angle else None)
            a = math.radians(angle); x, y = x + ln * math.sin(a), y - ln * math.cos(a)
    return x, y

def facsimile_fluke():
    """A tail fin cut off at the wrist of the tail: two swept lobes of webbing in a crescent, their
    leading edges thick with hide, on the stump of the tail."""
    m = Model('item/model')
    m.box([6.75, 0, 6.75], [9.25, 3.5, 9.25], 'sharkskin')                           # the stump of the tail
    m.box([6.25, 0, 7.25], [9.75, 2.5, 8.75], 'sharkskin')
    m.box([7, 0, 6.85], [9, 0.6, 9.15], 'heart_dark', faces=('down', 'north', 'south', 'east', 'west'))  # the cut
    m.box([5.5, 3, 7.4], [10.5, 5.5, 8.6], 'fluke_web')                               # the root of the fin
    for side in (-1, 1):
        # The lobe: broad at the root, tapering and sweeping up to a point; the leading edge (the outer,
        # lower one) thick with hide, offset out from the lobe's centre line.
        links = [(-45, 3.5, 4.4), (-45, 2.5, 3.2), (-22.5, 2.5, 2.2), (0, 2, 1.1)]
        chain(m, 8 + side * 1.4, 4, 8, [(side * a, ln, w) for a, ln, w in links], 'fluke_web', dz=0.8)
        o = 1.55
        chain(m, 8 + side * (1.4 + o * 0.707), 4 - o * 0.707, 8,
              [(side * -45, 5.6, 1.0), (side * -22.5, 2.4, 0.9), (0, 2.0, 0.6)], 'sharkskin', dz=1.3)
    return item_json(m, object_display(0.95, (10, -30, 0), -1), 'fluke_web')

def facsimile_lure():
    """An angler's lure on a stub of its rod: a glowing bulb that still lights the dark."""
    m = Model('item/model', glow={'glow'})
    m.box([7.25, 0, 7.25], [8.75, 6, 8.75], 'bone')
    m.box([7.5, 5.5, 7.5], [8.5, 9, 8.5], 'bone', ('z', -22.5, [8, 5.5, 8]))
    rounded(m, 10.25, 10.5, 8, 2.5, 2.5, 2.5, 'glow')
    m.box([9.75, 7.25, 7.5], [10.75, 8.25, 8.5], 'glow')
    return item_json(m, object_display(0.95, (15, -30, 0), -1), 'glow')

def facsimile_barbel():
    """Whiskers torn off at the lip: a scrap of lip with three feelers hanging from it, long and limp,
    tapering and curling at the tips."""
    m = Model('item/model')
    rounded(m, 7.75, 13.25, 8, 2.75, 1.75, 2.25, 'gill_flesh')                         # a scrap of lip
    m.box([4.5, 11.75, 7], [10.5, 12.5, 9], 'heart_dark', faces=('down', 'north', 'south', 'east', 'west'))  # the torn edge
    chain(m, 5.5, 12, 8, [(0, 2.5, 1.1), (22.5, 2.5, 1.0), (45, 2, 0.9), (22.5, 2, 0.8), (0, 1.5, 0.7),
                          (-22.5, 1.5, 0.6), (-45, 1.2, 0.5)], 'whisker', up=False)
    chain(m, 8, 12, 8.5, [(22.5, 2, 1.0), (0, 2.5, 0.9), (-22.5, 2, 0.8), (0, 2, 0.7), (22.5, 1.5, 0.6),
                          (45, 1.2, 0.5)], 'whisker', up=False)
    chain(m, 10, 12.5, 7.5, [(45, 2, 0.9), (22.5, 2.5, 0.8), (0, 2, 0.7), (-22.5, 1.5, 0.6), (-45, 1, 0.5)],
          'whisker', up=False)
    return item_json(m, object_display(0.95, (10, -30, 0), -1), 'whisker')

def megalodon_jaw():
    """A megalodon's jaw: a great arch of bone, rows of serrated teeth standing up all round it."""
    m = Model('item/model')
    # The arch, laid flat: two sides and the front, the hinge ends thick.
    m.box([1, 0, 3], [3, 3, 13], 'jawbone')
    m.box([13, 0, 3], [15, 3, 13], 'jawbone')
    m.box([3, 0, 11], [13, 3, 13.5], 'jawbone')
    m.box([0.5, 0, 2], [3.5, 4, 4.5], 'jawbone')
    m.box([12.5, 0, 2], [15.5, 4, 4.5], 'jawbone')
    teeth = [(2, z) for z in (5, 7, 9, 11)] + [(14, z) for z in (5, 7, 9, 11)] + [(x, 12.25) for x in (4.5, 6.5, 8.5, 10.5)]
    for i, (x, z) in enumerate(teeth):
        h = 3.5 if i % 2 else 2.75
        m.box([x - 0.75, 3, z - 0.5], [x + 0.75, 3 + h, z + 0.5], 'enamel')
        m.box([x - 0.35, 3 + h, z - 0.3], [x + 0.35, 4 + h, z + 0.3], 'enamel')
    return item_json(m, object_display(0.85, (40, -30, 0), 0), 'jawbone')

def workpiece():
    """A hot billet: the whole bar glows (tint 0, heat), a hammered top and a rune line (tint 1, rank)."""
    m = Model('item/model', tints={'hot': 0, 'hammered': 0, 'rune': 1}, glow={'hot', 'rune'})
    m.box([3.5, 0, 5], [12.5, 3, 11], 'hot', face_mat={'up': 'hammered'}, full=('up',))
    m.box([2.25, 0.25, 5.5], [3.5, 2.5, 10.5], 'hot')            # drawn-out ends
    m.box([12.5, 0.25, 5.5], [13.75, 2.5, 10.5], 'hot')
    m.box([1.5, 0.5, 6.5], [2.25, 2, 9.5], 'hot')
    m.box([13.75, 0.5, 6.5], [14.5, 2, 9.5], 'hot')
    m.box([4.5, 3, 7.6], [11.5, 3.25, 8.4], 'rune', faces=('up', 'north', 'south', 'east', 'west'))
    m.box([5, 0.75, 10.95], [11, 2.25, 11.2], 'rune', faces=('south', 'up', 'down', 'east', 'west'),
          full=('south',))
    return item_json(m, object_display(1.0, (30, -30, 0), 1), 'hot')

def forge_tongs():
    """Blacksmith tongs, upright on the x = 8, z = 8 axis: long handles below a rivet, curved jaws above.
    Raised so the handles (y 1 to 12), not the rivet, sit where the hand grips a held tool."""
    m = Model('item/model')
    # Handles, flaring slightly apart toward the ends.
    m.box([6.1, 1, 7.5], [7.1, 12, 8.5], 'iron')
    m.box([8.9, 1, 7.5], [9.9, 12, 8.5], 'iron')
    m.box([5.6, -0.5, 7.4], [6.9, 1, 8.6], 'iron')                # end knobs
    m.box([9.1, -0.5, 7.4], [10.4, 1, 8.6], 'iron')
    m.box([6.6, 11.5, 7.5], [7.6, 14, 8.5], 'iron')                  # converging to the joint
    m.box([8.4, 11.5, 7.5], [9.4, 14, 8.5], 'iron')
    m.box([6.6, 13.5, 7.25], [9.4, 16.5, 8.75], 'iron')             # the joint
    m.box([7.4, 14.4, 6.9], [8.6, 15.6, 9.1], 'brass')               # rivet head through both arms
    # Jaws: bowed out, then turned back in to grip.
    m.box([6.4, 16.5, 7.5], [7.4, 18, 8.5], 'iron')
    m.box([8.6, 16.5, 7.5], [9.6, 18, 8.5], 'iron')
    m.box([5.6, 17.75, 7.5], [6.6, 21, 8.5], 'iron')
    m.box([9.4, 17.75, 7.5], [10.4, 21, 8.5], 'iron')
    m.box([6.4, 20.75, 7.4], [7.6, 22.25, 8.6], 'iron')
    m.box([8.4, 20.75, 7.4], [9.6, 22.25, 8.6], 'iron')
    m.box([7.2, 21.25, 7.4], [7.75, 22.25, 8.6], 'iron')
    d = tool_display(0.62)
    d['gui']['translation'] = [-1.5, -1.5, 0]   # recentred for the raised geometry
    return item_json(m, d, 'iron')

def smiths_guide():
    """The Smith's Guide: a thick leather-bound book lying flat, a brass anvil on its cover, brass corners."""
    m = Model('item/model')
    m.box([2.5, 0, 2], [13.5, 0.75, 14], 'cover')                   # back board
    m.box([3, 0.75, 2.5], [13, 3.25, 13.5], 'page')                  # the block of pages
    m.box([2.5, 3.25, 2], [13.5, 4, 14], 'cover')                    # front board
    m.box([2, 0, 2], [2.75, 4, 14], 'cover')                         # spine
    for x0, z0 in ((12.25, 2), (12.25, 12.75)):                      # corner caps
        m.box([x0, 0, z0], [x0 + 1.5, 4.1, z0 + 1.25], 'brass')
    # The anvil, inlaid on the cover: face, waist, foot, and the horn to the left.
    m.box([6, 4, 5.5], [11, 4.4, 7.25], 'brass')
    m.box([4.75, 4, 6], [6, 4.4, 6.75], 'brass')
    m.box([7.5, 4, 7.25], [9.5, 4.4, 9], 'brass')
    m.box([6.5, 4, 9], [10.5, 4.4, 10.5], 'brass')
    m.box([8, 4, 11.25], [9, 4.25, 12.75], 'cover')                  # ribbon tail
    return item_json(m, object_display(0.8, (30, -30, 0), 4), 'cover')

def casebook():
    """The Casebook: a squat hardback notebook lying flat, held shut by a red elastic band, index cards sticking out
    of its pages, a pencil pushed under the band. Kept with the Smith's Guide's lie and size."""
    m = Model('item/model')
    m.box([3.5, 0, 2.5], [12.5, 0.75, 13.5], 'notebook')            # back board
    m.box([4, 0.75, 3], [12, 3.5, 13], 'page')                       # the block of pages
    m.box([3.5, 3.5, 2.5], [12.5, 4.25, 13.5], 'notebook')           # front board
    m.box([3, 0, 2.5], [3.75, 4.25, 13.5], 'notebook')               # spine
    # Cards stuck in at odd places, proud of the page edge.
    m.box([12, 1.25, 4], [13.5, 1.6, 6.5], 'card')
    m.box([12, 2.4, 8.5], [14, 2.75, 10.5], 'card')
    m.box([6, 1.8, 13], [8.5, 2.15, 14.25], 'card')
    # The elastic band round the length, over the front board, the back and both ends.
    m.box([9.5, 4.25, 2.25], [10.5, 4.6, 13.75], 'band')
    m.box([9.5, -0.35, 2.25], [10.5, 0, 13.75], 'band')
    m.box([9.5, -0.35, 2.25], [10.5, 4.6, 2.5], 'band')
    m.box([9.5, -0.35, 13.5], [10.5, 4.6, 13.75], 'band')
    # A pencil under the band, along the spine side.
    m.box([5, 4.25, 3], [5.9, 5.15, 12.5], 'pencil')
    m.box([5.15, 4.4, 12.5], [5.75, 5, 13.5], 'band')                # its rubber end
    return item_json(m, object_display(0.8, (30, -30, 0), 4), 'notebook')

def forge_flux():
    """A tied cloth pouch of flux, with a little heap spilled beside it."""
    m = Model('item/model')
    rounded(m, 7, 4, 8, 3.6, 4, 3.6, 'cloth')
    m.box([5.8, 8, 6.8], [8.2, 9.2, 9.2], 'cloth')                   # gathered neck
    m.box([5.4, 8.3, 6.4], [8.6, 8.9, 9.6], 'brass')                 # the tie
    m.box([5.2, 9.2, 6.2], [8.8, 10.4, 9.8], 'cloth')                # frilled top
    m.box([6.2, 10.4, 7.2], [7.8, 11, 8.8], 'flux')                  # flux peeking out
    m.box([10.5, 0, 9], [14, 0.8, 12.5], 'flux')                     # the spilled heap
    m.box([11.25, 0.8, 9.75], [13.25, 1.5, 11.75], 'flux')
    return item_json(m, object_display(0.85, (30, -30, 0), 2.5), 'cloth')

def phoenix_cinder():
    """rf486: a blocky lump of charcoal that never quite went out, its core showing through, a flame tongue on top."""
    m = Model('item/model', glow={'cinder_core', 'flame'})
    m.box([4, 0, 4.5], [12, 2.5, 11.5], 'cinder')                    # the lump, stepped like a coal
    m.box([5, 2.5, 5], [11.5, 5, 11], 'cinder')
    m.box([6, 5, 6], [10.5, 6.75, 10], 'cinder')
    m.box([3, 0.5, 6], [4, 2, 9.5], 'cinder')                         # a chip off the side
    m.box([7, 1.5, 4.25], [9.5, 4, 4.5], 'cinder_core', faces=('north',))   # the core, through a split
    m.box([11.5, 2.75, 6.5], [11.75, 4.5, 9], 'cinder_core', faces=('east',))
    m.box([7, 6.75, 7], [9.5, 8.25, 9], 'flame')                      # the flame, two blocks narrowing
    m.box([7.75, 8.25, 7.5], [9, 10, 8.5], 'flame')
    return item_json(m, object_display(0.95, (30, -30, 0), 2.5), 'cinder')

def brew_vessel():
    """The brew in progress (rf113): a squat lidded copper crucible, the brew (tint 0) showing at the spout."""
    m = Model('item/model', tints={'liquid': 0}, glow={'liquid'})
    m.box([4, 0, 4], [12, 1, 12], 'copper')                         # foot
    m.box([3, 1, 3], [13, 6.5, 13], 'copper')                       # belly
    rim(m, 3, 3, 13, 13, 6.5, 7, 1, 'copper')
    rim(m, 3, 3, 13, 13, 7, 8, 1, 'brass')                          # rim
    m.box([4.5, 6.5, 4.5], [11.5, 7.5, 11.5], 'liquid', faces=('up',))
    m.box([3.5, 8, 3.5], [8.5, 9, 12.5], 'copper')                  # lid, slid half off
    m.box([4.5, 9, 5], [7.5, 9.75, 11], 'copper')
    m.box([5.25, 9.75, 7.25], [6.75, 11, 8.75], 'brass')            # knob
    m.box([12, 5, 7], [14.5, 6.5, 9], 'copper')                     # spout
    m.box([13.5, 5.5, 7.25], [14.75, 6.4, 8.75], 'liquid', faces=('up', 'east'))
    m.box([1, 3, 7.4], [3, 4, 8.6], 'brass')                        # handle
    m.box([0.5, 2, 7.4], [1.5, 5, 8.6], 'brass')
    return item_json(m, object_display(0.95, (30, -30, 0), 1.5), 'copper')

# --- sundries (design v2.1): one body per chassis; tint 0 (gem, glowing) is the relic's own colour -----------------

def sundry_model():
    return Model('item/model', tints={'gem': 0}, glow={'gem'})

def winding_key(m):
    """S15: a sundry wound with a Mainspring wears a small brass winding key out of its east side."""
    m.box([12.5, 3.5, 7.5], [14, 4.5, 8.5], 'brass')                 # stem
    m.box([14, 2, 7.6], [14.75, 6, 8.4], 'brass')                     # the bow, a flat loop
    m.box([14.75, 2, 7.6], [15.5, 3, 8.4], 'brass')
    m.box([14.75, 5, 7.6], [15.5, 6, 8.4], 'brass')
    m.box([15.5, 2, 7.6], [16, 6, 8.4], 'brass')

def sundry_item(fn):
    """The plain body, turning to its wound model by the client predicate relicforge:wound."""
    def build():
        j = fn()
        j['overrides'] = [{'predicate': {'relicforge:wound': 1}, 'model': f'relicforge:item/{fn.__name__}_wound'}]
        return j
    return build

def sundry_figurine(wound=False):
    """A stocky stone statuette on a plinth, eyes and a chest seam lit: set down, it grows."""
    m = sundry_model()
    m.box([4, 0, 4], [12, 1.5, 12], 'rock')                          # plinth
    m.box([5.5, 1.5, 6], [10.5, 7.5, 10], 'rock')                    # body
    m.box([3.5, 3, 6.75], [5.5, 7, 9.25], 'rock')                    # arms, hanging long
    m.box([10.5, 3, 6.75], [12.5, 7, 9.25], 'rock')
    m.box([6.25, 7.5, 6.5], [9.75, 10.5, 9.5], 'rock')               # head
    m.box([6.75, 9, 9.5], [7.75, 9.75, 9.75], 'gem', faces=('south',))   # eyes
    m.box([8.25, 9, 9.5], [9.25, 9.75, 9.75], 'gem', faces=('south',))
    m.box([7.25, 4, 10], [8.75, 6.5, 10.25], 'gem', faces=('south',))    # chest seam
    if wound: winding_key(m)
    return item_json(m, object_display(0.9, (20, -30, 0), 1), 'rock')

def sundry_packet(wound=False):
    """A folded paper parcel, cord-tied, a wax seal in the relic's colour: thrown, it opens where it lands."""
    m = sundry_model()
    m.box([3.5, 0, 4.5], [12.5, 3.5, 11.5], 'page')
    m.box([4.5, 3.5, 5.5], [11.5, 4.25, 10.5], 'page')                # the fold
    m.box([7.5, 0, 4.25], [8.5, 4.5, 11.75], 'cord')                  # the cord, both ways
    m.box([3.25, 0, 7.5], [12.75, 4.5, 8.5], 'cord')
    m.box([7, 4.5, 7], [9, 5.25, 9], 'gem')                           # the seal
    if wound: winding_key(m)
    return item_json(m, object_display(0.95, (30, -30, 0), 2.5), 'page')

def sundry_charge(wound=False):
    """A clay pot charge with an iron band and a stub of wick, its fill glowing at the neck: thrown or loosed."""
    m = sundry_model()
    rounded(m, 8, 4.5, 8, 4, 4.5, 4, 'rock')
    m.box([3.75, 3.5, 3.75], [12.25, 4.5, 12.25], 'iron')             # band
    m.box([6.5, 9, 6.5], [9.5, 10, 9.5], 'iron')                      # neck
    m.box([7, 10, 7], [9, 10.5, 9], 'gem')                            # the fill, showing
    m.box([7.6, 10.5, 7.6], [8.4, 12, 8.4], 'cord')                   # wick
    if wound: winding_key(m)
    return item_json(m, object_display(0.9, (30, -30, 0), 1.5), 'rock')

def sundry_ration(wound=False):
    """A wrapped hard-tack bar, one end torn open, a glazed stripe in the relic's colour: eaten."""
    m = sundry_model()
    m.box([2.5, 0, 5.5], [10.5, 3.5, 10.5], 'cloth')                  # the wrap
    m.box([10.5, 0.25, 5.75], [13.5, 3.25, 10.25], 'flux')            # the bar, showing
    m.box([10.5, 3.25, 6.5], [13.5, 3.75, 9.5], 'gem')                # the glaze
    m.box([9.75, 0, 5.25], [10.5, 3.75, 10.75], 'cord')               # the tie at the torn end
    if wound: winding_key(m)
    return item_json(m, object_display(0.95, (30, -30, 0), 2.5), 'cloth')

def sundry_fuse(wound=False):
    """A brass cartridge with a coiled wick and a lit cap: armed, it goes off on its moment."""
    m = sundry_model()
    m.box([6, 0, 6], [10, 7, 10], 'brass')
    m.box([5.5, 0, 5.5], [10.5, 1, 10.5], 'brass')                   # foot
    m.box([5.5, 6, 5.5], [10.5, 7, 10.5], 'brass')                   # lip
    m.box([6.75, 7, 6.75], [9.25, 8, 9.25], 'gem')                   # the cap
    m.box([7.6, 8, 7.6], [8.4, 9.5, 8.4], 'cord')                    # wick, up and over
    m.box([8.4, 8.75, 7.6], [10.5, 9.5, 8.4], 'cord')
    m.box([10.5, 7, 7.6], [11.25, 9.5, 8.4], 'cord')
    if wound: winding_key(m)
    return item_json(m, object_display(0.9, (20, -30, 0), 1), 'brass')

def sundry_stone(wound=False):
    """A smooth river stone with a rune cut into it, lit: crushed in the hand."""
    m = sundry_model()
    rounded(m, 8, 3, 8, 5, 3, 4, 'rock', steps=((0, 0.7), (0.2, 0.95), (0.5, 1), (0.8, 0.95), (1, 0.7)))
    m.box([6.5, 6, 7.5], [9.5, 6.25, 8.5], 'gem', faces=('up',))      # the rune
    m.box([7.5, 6, 6.5], [8.5, 6.25, 9.5], 'gem', faces=('up',))
    if wound: winding_key(m)
    return item_json(m, object_display(0.95, (35, -30, 0), 2.5), 'rock')

def sundry_lens(wound=False):
    """A brass-ringed glass on a short handle: held to the eye."""
    m = sundry_model()
    m.box([4, 6, 7.5], [12, 7, 8.5], 'brass')                         # the ring
    m.box([4, 13, 7.5], [12, 14, 8.5], 'brass')
    m.box([4, 7, 7.5], [5, 13, 8.5], 'brass')
    m.box([11, 7, 7.5], [12, 13, 8.5], 'brass')
    m.box([5, 7, 7.75], [11, 13, 8.25], 'gem', faces=('north', 'south'))   # the glass
    m.box([7.25, 0, 7.25], [8.75, 6, 8.75], 'iron')                   # handle
    if wound: winding_key(m)
    return item_json(m, object_display(0.9, (10, -30, 0), 0), 'brass')

def sundry_bell(wound=False):
    """A little hand bell, its clapper lit: rung."""
    m = sundry_model()
    m.box([4, 0, 4], [12, 1.5, 12], 'brass')                          # lip
    m.box([4.75, 1.5, 4.75], [11.25, 5, 11.25], 'brass')
    m.box([5.75, 5, 5.75], [10.25, 7, 10.25], 'brass')
    m.box([7.25, 0, 7.25], [8.75, 1, 8.75], 'gem', faces=('down', 'north', 'south', 'east', 'west'))   # clapper
    m.box([7.4, 7, 7.4], [8.6, 10.5, 8.6], 'iron')                    # handle
    m.box([6.9, 10.5, 6.9], [9.1, 11.5, 9.1], 'iron')
    if wound: winding_key(m)
    return item_json(m, object_display(0.9, (20, -30, 0), 1), 'brass')

def mainspring():
    """S15: a wound coil in a brass cage, the coil in its rank's colour."""
    m = sundry_model()
    rim(m, 4, 4, 12, 12, 0, 1, 1, 'brass')                            # the cage: floor and top rings, four posts
    rim(m, 4, 4, 12, 12, 9, 10, 1, 'brass')
    for x, z in ((4, 4), (11, 4), (4, 11), (11, 11)):
        m.box([x, 1, z], [x + 1, 9, z + 1], 'brass')
    for i, (r, y) in enumerate(((3, 1.5), (2.4, 3), (3, 4.5), (2.4, 6), (3, 7.5))):   # the coil, turn on turn
        rim(m, 8 - r, 8 - r, 8 + r, 8 + r, y, y + 1, 0.75, 'gem')
    m.box([7.5, 1, 7.5], [8.5, 10.5, 8.5], 'iron')                    # the arbor
    m.box([8.5, 10, 7.5], [10.5, 10.75, 8.5], 'iron')                 # its key
    return item_json(m, object_display(0.9, (25, -30, 0), 1), 'brass')

ITEMS = {
    **{k: v for c, f in (('figurine', sundry_figurine), ('packet', sundry_packet), ('charge', sundry_charge),
        ('ration', sundry_ration), ('fuse', sundry_fuse), ('stone', sundry_stone), ('lens', sundry_lens), ('bell', sundry_bell))
       for k, v in ((f'sundry_{c}', sundry_item(f)), (f'sundry_{c}_wound', (lambda f=f: f(True))))},
    'mainspring': mainspring,
    'brew_vessel': brew_vessel,
    'relic': relic, 'relic_touched': lambda: relic(True), 'relic_ashen': lambda: relic(ash=True), 'relic_knotted': lambda: relic(knot=True),
    **{f'relic_ravenous_{_n}': (lambda n=_n: relic(maw=n)) for _n in range(1, 6)}, 'relic_shard': relic_shard, 'facsimile_plate': facsimile_plate,
    'facsimile_sinew': facsimile_sinew, 'facsimile_tooth': facsimile_tooth, 'facsimile_eye': facsimile_eye,
    'facsimile_membrane': facsimile_membrane, 'facsimile_gill': facsimile_gill, 'facsimile_fin': facsimile_fin,
    'facsimile_rib': facsimile_rib, 'facsimile_bile': facsimile_bile, 'facsimile_cord': facsimile_cord,
    'facsimile_fang': facsimile_fang, 'facsimile_scale': facsimile_scale, 'facsimile_fluke': facsimile_fluke,
    'facsimile_lure': facsimile_lure, 'facsimile_barbel': facsimile_barbel, 'megalodon_jaw': megalodon_jaw,
    'mutant_carapace': mutant_carapace, 'mutant_heart': mutant_heart, 'workpiece': workpiece,
    'forge_tongs': forge_tongs, 'smiths_guide': smiths_guide, 'casebook': casebook, 'forge_flux': forge_flux, 'phoenix_cinder': phoenix_cinder,
}

# --- workshop blocks (front = north, -z) --------------------------------------------------------

BLOCK_TINTS = {'trim': 0, 'anvil': 0, 'anvil_face': 0}
BLOCK_GLOW = {'embers', 'fire', 'rune_plate', 'paper', 'amethyst'}

def block_model():
    return Model('block/workshop', tints=BLOCK_TINTS, glow=BLOCK_GLOW)

def block_json(m, particle, ao=True):
    j = {'credit': 'Relic Forge, generated by tools/gen_item_models.py',
         'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout'}
    if not ao: j['ambientocclusion'] = False
    j['textures'] = m.textures(particle)
    j['elements'] = m.elements
    return j

def hearth():
    """The Hearth: a banded stone hearth, a bed of live coals in its basin, a rune plate in front."""
    m = block_model()
    m.box([1, 0, 1], [15, 3, 15], 'stone_dark')                         # plinth
    m.box([5, 0.75, 0.75], [11, 2.25, 1], 'embers', faces=('north',))     # ash-pit glow
    m.box([2, 3, 2], [14, 10, 14], 'stone')                             # body
    m.box([1.75, 3, 1.75], [14.25, 4, 14.25], 'trim')                   # bands
    m.box([1.75, 9, 1.75], [14.25, 10, 14.25], 'trim')
    for x0 in (1.75, 13.25):                                            # corner straps
        for z0 in (1.75, 13.25):
            m.box([x0, 4, z0], [x0 + 1, 9, z0 + 1], 'trim')
    # Rim around the basin.
    m.box([1, 10, 1], [15, 12, 3], 'stone')
    m.box([1, 10, 13], [15, 12, 15], 'stone')
    m.box([1, 10, 3], [3, 12, 13], 'stone')
    m.box([13, 10, 3], [15, 12, 13], 'stone')
    for x0 in (0.75, 12.75):                                            # corner caps
        for z0 in (0.75, 12.75):
            m.box([x0, 11.25, z0], [x0 + 2.5, 12.5, z0 + 2.5], 'trim')
    m.box([3, 10, 3], [13, 11.25, 13], 'embers', faces=('up',))         # coal bed
    m.box([4, 11, 4.5], [6.5, 12.25, 7], 'coal')
    m.box([8, 11, 8], [10.5, 12.5, 10.5], 'embers')
    m.box([10, 11, 4], [12, 12, 6], 'embers')
    m.box([5, 11, 9.5], [7.5, 12, 12], 'coal')
    m.box([7, 11, 5.5], [8.75, 11.75, 7.25], 'embers')
    m.box([10.75, 11, 10.25], [12.25, 11.75, 11.75], 'coal')
    # Rune plate on the front, framed in trim.
    m.box([4.5, 4.5, 1.5], [11.5, 8.5, 2], 'trim')
    m.box([5, 5, 1.25], [11, 8, 1.5], 'rune_plate', faces=('north',), full=('north',))
    return block_json(m, 'stone')

def bellows_furnace():
    """A squat banded furnace with a glowing mouth, a chimney stub, and a bellows on its east side."""
    m = block_model()
    m.box([1, 0, 2], [12, 9, 14], 'stone')                              # body
    m.box([2, 9, 3], [11, 11, 13], 'stone')                             # shoulder
    m.box([4, 11, 5.5], [9, 15, 10.5], 'stone_dark')                    # chimney
    m.box([3.5, 14.25, 5], [9.5, 15.25, 11], 'trim')
    m.box([4.75, 14.5, 6.25], [8.25, 15.5, 9.75], 'coal', faces=('up',))
    m.box([0.75, 8, 1.75], [12.25, 9, 14.25], 'trim')                   # band
    for x0 in (0.75, 11.25):
        for z0 in (1.75, 13.25):
            m.box([x0, 0, z0], [x0 + 1, 8, z0 + 1], 'trim')
    # The mouth: trim frame, a recessed glowing fire.
    m.box([3, 1, 1.25], [10, 2, 2], 'stone_dark')
    m.box([3, 2, 1.25], [4, 6.5, 2], 'trim')
    m.box([9, 2, 1.25], [10, 6.5, 2], 'trim')
    m.box([3, 6.5, 1.25], [10, 7.5, 2], 'trim')
    m.box([4, 2, 1.9], [9, 6.5, 2.5], 'fire', faces=('north',), full=('north',))
    # Bellows on the east: boards hinged at the nozzle end (north), the bag between, a handle.
    m.box([12.75, 0, 4.75], [13.75, 2, 5.75], 'planks')                 # legs
    m.box([14.25, 0, 11.25], [15.25, 2, 12.25], 'planks')
    m.box([12.5, 2, 4], [15.5, 2.75, 13.5], 'planks')                   # bottom board
    m.box([12.75, 2.75, 4.75], [15.25, 4, 7.5], 'leather')              # bag, opening toward the back
    m.box([12.75, 2.75, 7.5], [15.25, 5, 10.5], 'leather')
    m.box([12.75, 2.75, 10.5], [15.25, 6, 13], 'leather')
    hinge = ('x', -22.5, [14, 4, 4])
    m.box([12.5, 3.75, 4], [15.5, 4.5, 13.5], 'planks', hinge)          # top board
    m.box([13.5, 4.5, 11.5], [14.5, 5.25, 15.5], 'planks', hinge)       # handle
    m.box([13.25, 4.4, 15], [14.75, 5.4, 16], 'planks', hinge)
    m.box([11.5, 2.5, 3], [13.25, 3.75, 4.5], 'trim')                   # nozzle into the furnace
    m.box([12.5, 2, 3.25], [13.25, 4, 4.25], 'trim')
    return block_json(m, 'stone', ao=False)

def forge_anvil():
    """A blacksmith anvil (tinted) on a wooden stump, a hammer laid at its foot."""
    m = block_model()
    m.box([3, 0, 3], [13, 6, 13], 'log_side', face_mat={'up': 'log_top', 'down': 'log_top'}, full=('up', 'down'))
    m.box([4, 6, 5], [12, 7.25, 11], 'anvil')                           # feet
    m.box([5, 7.25, 5.75], [11, 8.5, 10.25], 'anvil')
    m.box([6, 8.5, 6.5], [10, 10.5, 9.5], 'anvil')                      # waist
    m.part = 'head'                     # plan 01: the head drops under a blow and settles (core.living.LivingSpecs)
    m.box([4.5, 10.5, 6], [11.5, 11.25, 10], 'anvil')
    m.box([3, 11.25, 5.5], [13, 14, 10.5], 'anvil', face_mat={'up': 'anvil_face'})   # body and face
    m.box([1.25, 11.75, 6.25], [3, 14, 9.75], 'anvil', face_mat={'up': 'anvil_face'})  # horn
    m.box([0.25, 12.5, 7], [1.25, 13.75, 9], 'anvil')
    m.box([13, 12.25, 6.5], [14.75, 14, 9.5], 'anvil', face_mat={'up': 'anvil_face'})  # heel
    m.box([11, 13.9, 7.5], [12, 14.05, 8.5], 'iron', faces=('up',))     # hardy hole
    m.part = None
    # Hammer on the stump, in front of the anvil.
    m.box([6.5, 6, 3.4], [12.5, 6.75, 4.1], 'planks')
    m.box([4.5, 6, 3], [6.5, 7.5, 4.6], 'iron')
    return block_json(m, 'anvil')

def ring_bars(m, plane, centre, a, t, mat, offset=False):
    """An eight-sided ring in the given plane ('xy' faces north/south, 'zy' faces east/west):
    bars of thickness t whose outer edge sits a from the centre. offset turns it 22.5 degrees."""
    cx, cy, cz = centre
    half = a * math.tan(math.radians(22.5)) + t * 0.25
    axis = 'z' if plane == 'xy' else 'x'
    def bar(kind, ang):
        if kind in ('top', 'bottom'):
            y0 = cy + a - t if kind == 'top' else cy - a
            if plane == 'xy': frm, to = [cx - half, y0, cz - t / 2], [cx + half, y0 + t, cz + t / 2]
            else: frm, to = [cx - t / 2, y0, cz - half], [cx + t / 2, y0 + t, cz + half]
        else:
            if plane == 'xy':
                x0 = cx + a - t if kind == 'right' else cx - a
                frm, to = [x0, cy - half, cz - t / 2], [x0 + t, cy + half, cz + t / 2]
            else:
                z0 = cz + a - t if kind == 'right' else cz - a
                frm, to = [cx - t / 2, cy - half, z0], [cx + t / 2, cy + half, z0 + t]
        m.box(frm, to, mat, ('%s' % axis, ang, [cx, cy, cz]) if ang else None)
    if offset:
        for kind in ('top', 'bottom', 'left', 'right'):
            bar(kind, 22.5); bar(kind, -22.5)
    else:
        for kind in ('top', 'bottom', 'left', 'right'): bar(kind, 0)
        bar('top', 45); bar('top', -45); bar('bottom', 45); bar('bottom', -45)

def resonance_altar():
    """A stone plinth carrying three concentric upright rings around a glowing crystal."""
    m = block_model()
    m.box([1.5, 0, 1.5], [14.5, 2.5, 14.5], 'stone_dark')
    m.box([2.5, 2.5, 2.5], [13.5, 4, 13.5], 'stone')
    m.box([2.25, 2, 2.25], [13.75, 2.75, 13.75], 'trim')
    m.box([6.5, 4, 6.5], [9.5, 6, 9.5], 'stone_dark')                   # post
    m.box([7.5, 6, 7.5], [8.5, 8.5, 8.5], 'trim')                       # spindle
    c = (8, 9.75, 8)
    m.part = 'rings'                    # plan 01: the rings turn 45 degrees with each ring of the work
    ring_bars(m, 'xy', c, 5.75, 1.0, 'trim')                            # outer, facing front
    ring_bars(m, 'zy', c, 4.25, 0.9, 'trim')                            # middle, crossing it
    ring_bars(m, 'xy', c, 2.9, 0.75, 'trim', offset=True)               # inner, turned 22.5
    m.part = None
    m.box([6.75, 8.25, 6.75], [9.25, 11.25, 9.25], 'amethyst', ('y', 45, [8, 9.75, 8]))
    m.box([7.25, 7.5, 7.25], [8.75, 12, 8.75], 'amethyst', ('y', 45, [8, 9.75, 8]))
    for x, z in ((2.5, 2.5), (12.5, 2.5), (2.5, 12.5), (12.5, 12.5)):  # little corner studs
        m.box([x, 4, z], [x + 1, 4.75, z + 1], 'trim')
    return block_json(m, 'stone', ao=False)

def quench_trough():
    """A banded wooden trough of water on two stone footings."""
    m = block_model()
    m.box([2, 0, 3.5], [4.5, 1.5, 12.5], 'stone_dark')                  # footings
    m.box([11.5, 0, 3.5], [14, 1.5, 12.5], 'stone_dark')
    m.box([1, 1.5, 3], [15, 2.5, 13], 'planks')                         # floor
    m.box([1, 2.5, 3], [15, 9, 4.5], 'planks')                          # walls
    m.box([1, 2.5, 11.5], [15, 9, 13], 'planks')
    m.box([1, 2.5, 4.5], [2.5, 9, 11.5], 'planks')
    m.box([13.5, 2.5, 4.5], [15, 9, 11.5], 'planks')
    m.box([2.5, 2.5, 4.5], [13.5, 8, 11.5], 'water', faces=('up',))
    for y0 in (3, 7):                                                   # bands
        m.box([0.75, y0, 2.75], [15.25, y0 + 1, 13.25], 'trim')
    return block_json(m, 'planks')

# --- the alchemy lab (rf113) ---

BLOCK_GLOW.update({'brew'})

def rim(m, x0, z0, x1, z1, y0, y1, t, mat):
    """A square ring of four bars, t thick: open in the middle so what's inside shows."""
    m.box([x0, y0, z0], [x1, y1, z0 + t], mat)
    m.box([x0, y0, z1 - t], [x1, y1, z1], mat)
    m.box([x0, y0, z0 + t], [x0 + t, y1, z1 - t], mat)
    m.box([x1 - t, y0, z0 + t], [x1, y1, z1 - t], mat)

def athanor():
    """The Athanor: a banded stone tower furnace with a fire in its mouth and a copper egg on top."""
    m = block_model()
    m.box([1.5, 0, 1.5], [14.5, 2, 14.5], 'stone_dark')                 # plinth
    m.box([2, 2, 2], [14, 10, 14], 'stone')                             # body
    rim(m, 1.75, 1.75, 14.25, 14.25, 2, 3, 0.75, 'trim')               # bands
    rim(m, 1.75, 1.75, 14.25, 14.25, 9, 10, 0.75, 'trim')
    for x0 in (1.75, 13.25):                                            # corner straps
        for z0 in (1.75, 13.25):
            m.box([x0, 3, z0], [x0 + 1, 9, z0 + 1], 'trim')
    # The fire mouth, framed in dark stone.
    m.box([5, 3, 1.5], [11, 3.5, 2], 'stone_dark')
    m.box([5, 3.5, 1.5], [5.75, 6, 2], 'stone_dark')
    m.box([10.25, 3.5, 1.5], [11, 6, 2], 'stone_dark')
    m.box([5, 6, 1.5], [11, 6.75, 2], 'stone_dark')
    m.box([5.75, 3.5, 1.9], [10.25, 6, 2.3], 'fire', faces=('north',), full=('north',))
    # The copper egg (the aludel) on a collar, its lid and knob, a pipe down the east side.
    m.box([4, 10, 4], [12, 11, 12], 'stone_dark')
    rim(m, 3.75, 3.75, 12.25, 12.25, 10, 11, 0.75, 'trim')
    m.box([4.5, 11, 4.5], [11.5, 13.5, 11.5], 'copper')
    m.box([5.25, 13.5, 5.25], [10.75, 14.75, 10.75], 'copper')
    m.box([6.25, 14.75, 6.25], [9.75, 15.25, 9.75], 'brass')
    m.box([7.25, 15.25, 7.25], [8.75, 16, 8.75], 'brass')
    # The pipe stands off the tower (photo booth 2026-12-07: it ran down through the band and the corner strap),
    # held by a bracket on the upper band and ending in a collar on the lower one.
    m.box([11.5, 12, 7.4], [15.4, 12.9, 8.6], 'copper')
    m.box([14.5, 3.5, 7.4], [15.4, 12, 8.6], 'copper')
    m.box([14.25, 9.1, 7.7], [14.5, 9.9, 8.3], 'brass')
    m.box([14.25, 3, 7.15], [15.65, 3.5, 8.85], 'brass')
    return block_json(m, 'stone', ao=False)

def mortar():
    """The Mortar: a pale stone bowl of powder on a stump, banded in metal, the pestle leaning in it."""
    m = block_model()
    m.box([3, 0, 3], [13, 6, 13], 'log_side', face_mat={'up': 'log_top', 'down': 'log_top'}, full=('up', 'down'))
    m.box([4, 6, 4], [12, 8.5, 12], 'marble')                           # bowl
    m.box([3.5, 8.5, 3.5], [12.5, 10.5, 4.5], 'marble')                 # rim walls
    m.box([3.5, 8.5, 11.5], [12.5, 10.5, 12.5], 'marble')
    m.box([3.5, 8.5, 4.5], [4.5, 10.5, 11.5], 'marble')
    m.box([11.5, 8.5, 4.5], [12.5, 10.5, 11.5], 'marble')
    m.box([4.5, 8.5, 4.5], [11.5, 9.25, 11.5], 'powder', faces=('up',))
    m.box([3.25, 7, 3.25], [12.75, 8, 12.75], 'trim')                   # band
    lean = ('z', -22.5, [8, 9, 8])
    m.part = 'pestle'                   # plan 01: the pestle circles the bowl while someone grinds
    m.box([7.4, 9, 7.4], [8.6, 16, 8.6], 'marble', lean)                # pestle
    m.box([7, 8.75, 7], [9, 10.25, 9], 'marble', lean)
    m.part = None
    return block_json(m, 'marble')

def crucible():
    """The Crucible: a copper pot of bright brew on an iron tripod over a bed of coals, a rod in it."""
    m = block_model()
    m.box([1, 0, 1], [15, 1.5, 15], 'stone_dark')                       # hearth stone
    m.box([3.5, 1.5, 3.5], [12.5, 2, 12.5], 'embers', faces=('up',))
    m.box([5, 1.5, 5], [7.5, 2.5, 7.5], 'coal')
    m.box([8.5, 1.5, 8], [11, 2.75, 10.5], 'embers')
    m.box([6, 1.5, 9], [8, 2.25, 11], 'coal')
    for x0, z0 in ((2.25, 2.25), (12.75, 2.25), (7.5, 12.75)):          # tripod legs
        m.box([x0, 0.5, z0], [x0 + 1, 4, z0 + 1], 'trim')
    rim(m, 3, 3, 13, 13, 3.5, 4, 1, 'trim')                             # ring
    m.box([3.5, 4, 3.5], [12.5, 9.5, 12.5], 'copper')                   # pot
    rim(m, 3.5, 3.5, 12.5, 12.5, 9.5, 10.5, 1, 'copper')
    rim(m, 2.75, 2.75, 13.25, 13.25, 10.5, 11.5, 1, 'trim')             # rim
    m.box([4.5, 9.5, 4.5], [11.5, 10.25, 11.5], 'brew', faces=('up',))
    m.box([1.75, 8, 7.25], [2.75, 9.5, 8.75], 'trim')                   # handles
    m.box([13.25, 8, 7.25], [14.25, 9.5, 8.75], 'trim')
    m.box([9.6, 9, 8.6], [10.4, 16, 9.4], 'planks', ('x', 22.5, [10, 11, 9]))   # stirring rod
    return block_json(m, 'copper', ao=False)

def alembic():
    """The Alembic: a copper boiler over a small burner, its head and arm running down to a glass receiver."""
    m = block_model()
    m.box([1.5, 0, 3.5], [8.5, 1.5, 10.5], 'stone_dark')                # burner base
    m.box([3.5, 1.5, 5.5], [6.5, 3, 8.5], 'fire', full=('north', 'south', 'east', 'west'))
    for x0, z0 in ((1.75, 3.75), (7.25, 3.75), (1.75, 9.25), (7.25, 9.25)):     # stand posts
        m.box([x0, 1.5, z0], [x0 + 1, 3.5, z0 + 1], 'trim')
    m.box([1.75, 3, 3.75], [8.25, 3.5, 10.25], 'trim')                  # stand ring
    m.box([2, 3.5, 4], [8, 8.5, 10], 'copper')                          # boiler
    m.box([2.75, 8.5, 4.75], [7.25, 9.25, 9.25], 'copper')
    m.box([3.75, 9.25, 5.75], [6.25, 12, 8.25], 'copper')               # head
    m.box([3.25, 12, 5.25], [6.75, 13, 8.75], 'copper')
    m.box([4, 13, 6], [6, 14, 8], 'brass')
    m.box([6, 11.25, 6.6], [14.5, 12.25, 7.4], 'copper', ('z', -22.5, [6, 12, 7]))    # arm, sloping down
    # The receiver: a glass flask with brew in it on the east side.
    m.box([10, 0, 5], [14.5, 4.5, 9.5], 'glass')
    m.box([10.5, 0.25, 5.5], [14, 2.75, 9], 'brew')
    m.box([11.25, 4.5, 6.25], [13.25, 7, 8.25], 'glass')
    return block_json(m, 'copper', ao=False)

def sealing_bench():
    """The Sealing Bench: a small table with a pot of red wax, a brass seal, wax sticks and sealed flasks."""
    m = block_model()
    for x0 in (1.25, 13.25):                                            # legs
        for z0 in (2.25, 12.25):
            m.box([x0, 0, z0], [x0 + 1.5, 8, z0 + 1.5], 'planks')
    m.box([1.75, 2, 3], [14.25, 3, 13], 'planks')                       # shelf
    m.box([1, 7, 2], [15, 9, 14], 'planks')                             # apron
    m.box([0.5, 9, 1.5], [15.5, 10, 14.5], 'planks')                    # top
    for x0 in (0.25, 13.75):                                            # metal corner caps
        for z0 in (1.25, 12.75):
            m.box([x0, 8.75, z0], [x0 + 2, 10.25, z0 + 2], 'trim')
    # Wax pot over a stub of candle.
    m.box([2, 10, 3.5], [5.5, 10.75, 7], 'brass')
    m.box([2.5, 10.75, 4], [5, 13, 6.5], 'copper')
    m.box([2.9, 12.25, 4.4], [4.6, 12.9, 6.1], 'wax', faces=('up',))
    # The seal: a brass stamp standing on its face.
    m.box([9.5, 10, 3.5], [11.5, 10.75, 5.5], 'brass')
    m.box([10.1, 10.75, 4.1], [10.9, 13.5, 4.9], 'planks')
    m.box([9.75, 13.5, 3.75], [11.25, 14.25, 5.25], 'planks')
    # Sticks of wax.
    m.box([12, 10, 3.5], [14.5, 10.75, 4.25], 'wax')
    m.box([12.25, 10, 4.75], [14.75, 10.75, 5.5], 'wax')
    # Two sealed flasks of brew.
    for x0, z0, h in ((6, 8.5, 3), (9.25, 9.5, 2.5)):
        m.box([x0, 10, z0], [x0 + 2.5, 10 + h, z0 + 2.5], 'glass')
        m.box([x0 + 0.4, 10.25, z0 + 0.4], [x0 + 2.1, 10 + h - 0.6, z0 + 2.1], 'brew')
        m.box([x0 + 0.75, 10 + h, z0 + 0.75], [x0 + 1.75, 10 + h + 1, z0 + 1.75], 'glass')
        m.box([x0 + 0.6, 10 + h + 1, z0 + 0.6], [x0 + 1.9, 10 + h + 1.6, z0 + 1.9], 'wax')
    return block_json(m, 'planks', ao=False)

STATIONS = {
    'athanor': athanor, 'mortar': mortar, 'crucible': crucible, 'alembic': alembic, 'sealing_bench': sealing_bench,
    'bellows_furnace': bellows_furnace, 'forge_anvil': forge_anvil,
    'resonance_altar': resonance_altar, 'quench_trough': quench_trough,
}

FACING_Y = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
TIERS = ('crude', 'tempered', 'resonant')

def blockstate(name):
    v = {}
    for facing, y in FACING_Y.items():
        for tier in TIERS:
            # Crude is the base model; the upgraded tiers have their own (tools/gen_station_tiers.py).
            e = {'model': f'relicforge:block/{name}' + ('' if tier == 'crude' else f'_{tier}')}
            if y: e['y'] = y
            v[f'facing={facing},tier={tier}'] = e
    return {'variants': v}

STATION_GUI = {'gui': {'rotation': [30, 225, 0], 'translation': [0, 0, 0], 'scale': [0.625, 0.625, 0.625]}}

def split_living(j):
    """Plan 01 (living blocks): (static model, {part: its model}, whole model) for a model whose boxes were marked with
    Model.part; ({}, None) parts when nothing moves. Each copy shares the textures."""
    def strip(els): return [{k: v for k, v in e.items() if k != '_part'} for e in els]
    parts = {}
    for e in j['elements']:
        if '_part' in e: parts.setdefault(e['_part'], []).append(e)
    if not parts:
        return j, {}, None
    static = dict(j, elements=strip([e for e in j['elements'] if '_part' not in e]))
    models = {pn: dict(j, elements=strip(els)) for pn, els in parts.items()}
    return static, models, dict(j, elements=strip(j['elements']))

def write(path, data):
    if 'elements' in data: resolve(data['elements'])
    with open(path, 'w') as f:
        f.write(json.dumps(data, indent=1) + '\n')

if __name__ == '__main__':
    for name, fn in ITEMS.items():
        write(f'{IMOD}/{name}.json', fn())
    for name, fn in STATIONS.items():
        # Plan 01: a station with moving parts writes block/<name> without them, block/<name>__<part> and __whole
        # (tools/gen_station_tiers.py does the same for each tier); its items show the whole.
        static, parts, whole = split_living(fn())
        write(f'{BMOD}/{name}.json', static)
        for pn, pm in parts.items(): write(f'{BMOD}/{name}__{pn}.json', pm)
        if whole: write(f'{BMOD}/{name}__whole.json', whole)
        w = '__whole' if whole else ''
        write(f'{BST}/{name}.json', blockstate(name))
        # In hand the item picks its tier's model (relicforge:tier, ClientRegistration): 0 crude, 1, 2.
        write(f'{IMOD}/{name}.json', {'parent': f'relicforge:block/{name}{w}', 'display': copy(STATION_GUI),
                                      'overrides': [{'predicate': {'relicforge:tier': i}, 'model': f'relicforge:item/{name}_{t}'}
                                                    for i, t in ((1, 'tempered'), (2, 'resonant'))]})
        for t in TIERS[1:]:
            write(f'{IMOD}/{name}_{t}.json', {'parent': f'relicforge:block/{name}_{t}{w}', 'display': copy(STATION_GUI)})
    import gen_station_tiers
    gen_station_tiers.main()
    import qa_booth_fixes          # the photo booth fixes to station models (athanor pipe, bellows) on top
    qa_booth_fixes.main()
    print('ok')
