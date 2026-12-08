#!/usr/bin/env python3
"""Decor palette (create-tier plan 05): building blocks from the places a player has been, earned with a Swatch.

The place blocks themselves stay unbreakable. Decor blocks are new blocks with new ids (all `decor_...`) that reuse the
places' textures. A Swatch (a small sample book, one per place) is found in its place; eight of a plain base block round
it make eight decor blocks and give the Swatch back. Workshop decor needs no Swatch.

One table (DECOR, built by the helpers below) writes everything:
  blockstates, block and item models (zfight.tidy + fit_uvs on every hand-built model), loot tables (slabs drop two when
  double), recipes (Swatch rings, shapeless workshop mixes, stonecutter cuts and vanilla stair/slab/wall shapes), tags
  (mineable/pickaxe, mineable/axe, wool, wool_carpets, stairs, slabs, walls), lang names and tooltip lines,
  src/main/java/com/jams/relicforge/registry/DecorBlocks.java (registrations, literal ids so RegistryIdsTest sees them)
  and src/main/java/com/jams/relicforge/core/decor/DecorPalette.java (the table as pure data, for core and DecorTableTest).
The Sooted Seared Brick texture is painted here from kiln_textures.brick (the workshop's own brick, darkened per brick).
The Swatch item models and textures are tools/gen_swatches.py.

Run from the repo root: python3 tools/gen_decor.py. Deterministic.
"""
import copy, json, os, random, sys

from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import zfight  # noqa: E402
from gen_backrooms import fit_uvs  # noqa: E402
import kiln_textures as kt  # noqa: E402

ROOT = 'src/main/resources'
A = f'{ROOT}/assets/relicforge'
D = f'{ROOT}/data/relicforge'
B = 'relicforge:block/'
JAVA = 'src/main/java/com/jams/relicforge'

# ---- the places ------------------------------------------------------------------------------------------------
# place id -> (display name, level id whose Department Head and Lost Property hand out its Swatch; None = no Swatch)
PLACES = {
    'workshop': ('Workshop', None),
    'lobby': ('Lobby', 'lobby'),
    'pool_rooms': ('Pool Rooms', 'pool_rooms'),
    'hotel': ('Hotel', 'hotel'),
    'boiler_rooms': ('Boiler Rooms', 'boiler_rooms'),
    'parkade': ('Parkade', 'parkade'),
    'library': ('Library', 'library'),
    'school': ('School', 'school'),
    'mall': ('Mall', 'mall'),
}

DECOR = []      # dicts, in creative-tab order
RECIPES = {}    # recipe file name -> json


def entry(id, name, place, kind, tex, tool, sound, colour, strength, **kw):
    e = dict(id='decor_' + id, name=name, place=place, kind=kind, tex=tex, tool=tool, sound=sound, colour=colour,
             strength=strength, parent=None, light=0, recipes=[])
    e.update(kw)
    DECOR.append(e)
    return e


def item(i):
    return {'item': i if ':' in i else 'minecraft:' + i}


def tag(t):
    return {'tag': t if ':' in t else 'minecraft:' + t}


def swatch_item(place):
    return f'relicforge:swatch_{place}'


def ring(e, base, count=8):
    """Eight of {base} round the place's Swatch: {count} of the block, and the Swatch stays (SwatchItem)."""
    shaped(e, f'{e["id"]}', ['BBB', 'BSB', 'BBB'], {'B': item(base), 'S': item(swatch_item(e['place']))}, count)


def shaped(e, name, pattern, key, count):
    RECIPES[name] = {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': pattern, 'key': key,
                     'result': {'item': 'relicforge:' + e['id'], 'count': count}}
    e['recipes'].append(name)


def shapeless(e, name, ingredients, count):
    RECIPES[name] = {'type': 'minecraft:crafting_shapeless', 'category': 'building', 'ingredients': ingredients,
                     'result': {'item': 'relicforge:' + e['id'], 'count': count}}
    e['recipes'].append(name)


def cut(e, src, count=1):
    """A stonecutter cut from another decor block."""
    name = f'{e["id"]}_from_{src["id"][len("decor_"):]}_stonecutting'
    RECIPES[name] = {'type': 'minecraft:stonecutting', 'ingredient': item('relicforge:' + src['id']),
                     'result': 'relicforge:' + e['id'], 'count': count}
    e['recipes'].append(name)


def family(e, stairs=True, slab=True, wall=True, plural=None):
    """Stairs, slab and wall of a full block, crafted the vanilla way and cut on a stonecutter."""
    stem = plural or e['name']
    base = e['id'][len('decor_'):]
    out = []
    common = dict(tool=e['tool'], sound=e['sound'], colour=e['colour'], strength=e['strength'], parent=e['id'])
    if stairs:
        s = entry(base + '_stairs', stem + ' Stairs', e['place'], 'stairs', e['tex'], **common)
        shaped(s, s['id'], ['B  ', 'BB ', 'BBB'], {'B': item('relicforge:' + e['id'])}, 4)
        cut(s, e)
        out.append(s)
    if slab:
        s = entry(base + '_slab', stem + ' Slab', e['place'], 'slab', e['tex'], **common)
        shaped(s, s['id'], ['BBB'], {'B': item('relicforge:' + e['id'])}, 6)
        cut(s, e, 2)
        out.append(s)
    if wall:
        s = entry(base + '_wall', stem + ' Wall', e['place'], 'wall', e['tex'], **common)
        shaped(s, s['id'], ['BBB', 'BBB'], {'B': item('relicforge:' + e['id'])}, 6)
        cut(s, e)
        out.append(s)
    return out


# ---- the palette (phase A: the Workshop, the Lobby, the Pool Rooms) ---------------------------------------------
# Sounds: the mod's own sets from plan 07 ('Mod:SEARED' = ModSoundTypes.SEARED) where one fits, vanilla's otherwise.

# The Workshop: seared brick from the kiln's own textures. No Swatch: the workshop is the player's own place.
seared = entry('seared_brick', 'Seared Brick', 'workshop', 'cube', {'all': B + 'kiln/brick'}, 'pickaxe',
               'Mod:SEARED', 'TERRACOTTA_BROWN', (2.0, 6.0), more=[B + 'kiln/brick_alt'])
shapeless(seared, seared['id'], [item('bricks')] * 4 + [tag('coals')], 4)
family(seared)
sooted = entry('sooted_seared_brick', 'Sooted Seared Brick', 'workshop', 'cube', {'all': B + 'decor/sooted_seared_brick'},
               'pickaxe', 'Mod:SEARED', 'TERRACOTTA_BLACK', (2.0, 6.0),
               more=[B + 'decor/sooted_seared_brick_1', B + 'decor/sooted_seared_brick_2'])
shapeless(sooted, sooted['id'], [item('relicforge:decor_seared_brick')] * 4 + [tag('coals')], 4)
family(sooted)
tile = entry('seared_tile', 'Seared Tile', 'workshop', 'cube', {'all': B + 'kiln/brick_top'}, 'pickaxe',
             'Mod:SEARED', 'TERRACOTTA_GRAY', (2.0, 6.0),
             more=[B + 'decor/seared_tile_1', B + 'decor/seared_tile_2', B + 'decor/seared_tile_3'])
cut(tile, seared)
family(tile)

# The Lobby (Level 0).
paper0 = entry('yellowed_wallpaper', 'Yellowed Wallpaper', 'lobby', 'panel',
               {'side': B + 'backrooms_wallpaper_0', 'base': B + 'backrooms_wallpaper_0_base',
                'crown': B + 'backrooms_wallpaper_0_crown', 'end': B + 'backrooms_wallpaper_2'},
               'axe', 'WOOD', 'COLOR_YELLOW', (1.5, 3.0))
ring(paper0, 'oak_planks')
paper1 = entry('yellowed_lattice_wallpaper', 'Yellowed Lattice Wallpaper', 'lobby', 'panel',
               {'side': B + 'backrooms_wallpaper_1', 'base': B + 'backrooms_wallpaper_1_base',
                'crown': B + 'backrooms_wallpaper_1_crown', 'end': B + 'backrooms_wallpaper_2'},
               'axe', 'WOOD', 'COLOR_YELLOW', (1.5, 3.0))
cut(paper1, paper0)
cut(paper0, paper1)
carpet = entry('office_carpet', 'Office Carpet', 'lobby', 'cube', {'all': B + 'backrooms_carpet'}, 'wool', 'Mod:OFFICE_CARPET',
               'COLOR_BROWN', (0.8, 0.8))
ring(carpet, 'white_wool')
thin = entry('office_carpet_thin', 'Thin Office Carpet', 'lobby', 'carpet_layer', {'wool': B + 'backrooms_carpet'},
             'wool', 'Mod:OFFICE_CARPET', 'COLOR_BROWN', (0.1, 0.1), parent=carpet['id'])
shaped(thin, thin['id'], ['CC'], {'C': item('relicforge:' + carpet['id'])}, 3)
ceiling = entry('ceiling_tile', 'Ceiling Tile', 'lobby', 'cube', {'all': B + 'backrooms_ceiling'}, 'pickaxe', 'Mod:CEILING_TILE',
                'SAND', (1.0, 3.0))
ring(ceiling, 'smooth_stone')
family(ceiling)
panel = entry('light_panel', 'Light Panel', 'lobby', 'light_panel',
              {'frame': B + 'fluorescent_frame', 'lens_on': B + 'fluorescent_lens_on', 'lens_off': B + 'fluorescent_lens_off'},
              'pickaxe', 'GLASS', 'SNOW', (0.6, 0.6), light=15)
shaped(panel, panel['id'], ['GGG', 'GSG', 'GDG'], {'G': item('glass'), 'D': item('glowstone'),
                                                  'S': item(swatch_item('lobby'))}, 4)

# The Pool Rooms.
pool = entry('pool_tile', 'Pool Tile', 'pool_rooms', 'cube', {'all': B + 'pool_tile_0'}, 'pickaxe', 'CALCITE', 'SNOW',
             (1.5, 6.0))
ring(pool, 'quartz_block')
family(pool)
trim = entry('pool_tile_trim', 'Pool Tile Trim', 'pool_rooms', 'cube', {'all': B + 'pool_tile_2'}, 'pickaxe', 'CALCITE',
             'COLOR_LIGHT_BLUE', (1.5, 6.0))
cut(trim, pool)
cut(pool, trim)
family(trim)
plight = entry('pool_light', 'Pool Light', 'pool_rooms', 'pool_light',
               {'housing': B + 'pool_enamel', 'bezel': 'minecraft:block/iron_block', 'lens_on': B + 'decor/pool_light_lens_on',
                'lens_off': B + 'decor/pool_light_lens_off'},
               'pickaxe', 'GLASS', 'SNOW', (0.6, 0.6), light=15)
shaped(plight, plight['id'], ['GGG', 'GSG', 'GLG'], {'G': item('glass'), 'L': item('sea_lantern'),
                                                    'S': item(swatch_item('pool_rooms'))}, 4)

# ---- phase B: the other levels (Jams 2026-12-05, "continue") ------------------------------------------------------
def carpets(place, id, name, tex, colour, base='white_wool', sound='WOOL', swatch=True):
    """A carpet: the full block, ringed from wool, and a thin layer (two full blocks make three, like vanilla)."""
    c = entry(id, name, place, 'cube', {'all': tex}, 'wool', sound, colour, (0.8, 0.8))
    if swatch:
        ring(c, base)
    t = entry(id + '_thin', 'Thin ' + name, place, 'carpet_layer', {'wool': tex}, 'wool', sound, colour, (0.1, 0.1),
              parent=c['id'])
    shaped(t, t['id'], ['CC'], {'C': item('relicforge:' + c['id'])}, 3)
    return c


def cycle(*blocks):
    """A stonecutter loop through looks of one material, so one Swatch ring gets them all."""
    for a, b in zip(blocks, blocks[1:] + blocks[:1]):
        cut(b, a)


# The Hotel: four wall finishes, three carpets (the cleanest of its nine), marble and walnut.
hw = [entry('hotel_wall_' + k, n, 'hotel', 'cube', {'all': B + f'hotel_wall_{i}'}, 'axe', 'WOOD', c, (1.5, 3.0))
      for i, (k, n, c) in enumerate((('crimson', 'Crimson Damask Wall', 'COLOR_RED'), ('panelled', 'Panelled Hotel Wall', 'COLOR_BROWN'),
                                     ('ruby', 'Ruby Damask Wall', 'COLOR_RED'), ('cream', 'Cream Striped Wall', 'SAND')))]
ring(hw[0], 'oak_planks')
cycle(*hw)
hc = [carpets('hotel', 'hotel_carpet_' + k, n, B + f'hotel_carpet_{i}', c, swatch=False)
      for k, n, i, c in (('crimson', 'Crimson Hotel Carpet', 0, 'COLOR_RED'), ('navy', 'Navy Hotel Carpet', 4, 'COLOR_BLUE'),
                         ('green', 'Green Hotel Carpet', 6, 'COLOR_GREEN'))]
ring(hc[0], 'white_wool')
cycle(*hc)
marble = entry('hotel_marble', 'Hotel Marble', 'hotel', 'cube', {'all': B + 'hotel_marble'}, 'pickaxe', 'CALCITE',
               'QUARTZ', (1.5, 6.0), flip=True)
ring(marble, 'calcite')
family(marble)
walnut = entry('walnut_panel', 'Walnut Panel', 'hotel', 'cube', {'all': B + 'hotel_walnut'}, 'axe', 'WOOD', 'COLOR_BROWN',
               (2.0, 3.0))
ring(walnut, 'dark_oak_planks')
family(walnut, wall=False)

# The Boiler Rooms: brick, riveted plate, a see-through grate.
bb = entry('boiler_brick', 'Boiler Brick', 'boiler_rooms', 'cube', {'all': B + 'boiler_brick_0'}, 'pickaxe', 'NETHER_BRICKS',
           'COLOR_RED', (2.0, 6.0))
ring(bb, 'bricks')
family(bb)
plate = entry('riveted_plate', 'Riveted Plate', 'boiler_rooms', 'cube', {'all': B + 'steel_plate'}, 'pickaxe', 'METAL',
              'METAL', (3.0, 6.0))
ring(plate, 'iron_block')
family(plate, wall=False)
grate = entry('catwalk_grate', 'Catwalk Grate', 'boiler_rooms', 'grate',
              {'grate': B + 'catwalk_grate', 'edge': B + 'catwalk_grate_edge'}, 'pickaxe', 'METAL', 'METAL', (2.0, 6.0))
ring(grate, 'iron_bars')

# The Parkade: concrete in three looks, hazard stripes, a sodium lamp.
conc = entry('parkade_concrete', 'Parkade Concrete', 'parkade', 'cube', {'all': B + 'parkade_floor_0'}, 'pickaxe', 'STONE',
             'STONE', (1.5, 6.0))
ring(conc, 'stone')
family(conc)
hazard = entry('hazard_stripe', 'Hazard Stripe', 'parkade', 'cube', {'all': B + 'decor/hazard_stripe'}, 'pickaxe', 'STONE',
               'COLOR_YELLOW', (1.5, 6.0))
ring(hazard, 'yellow_concrete')
family(hazard, wall=False)
sodium = entry('sodium_lamp', 'Sodium Lamp', 'parkade', 'light_panel',
               {'frame': B + 'sodium_housing', 'lens_on': B + 'sodium_lens_on', 'lens_off': B + 'sodium_lens_off'},
               'pickaxe', 'LANTERN', 'COLOR_ORANGE', (0.6, 0.6), light=15)
shaped(sodium, sodium['id'], ['GGG', 'GSG', 'GTG'], {'G': item('glass'), 'T': item('torch'),
                                                    'S': item(swatch_item('parkade'))}, 4)

# The Library: parquet and a panelled bookcase.
parquet = entry('library_parquet', 'Library Parquet', 'library', 'cube', {'all': B + 'library_floor_0'}, 'axe', 'WOOD',
                'WOOD', (2.0, 3.0))
ring(parquet, 'oak_planks')
family(parquet, wall=False)
case = entry('panelled_bookcase', 'Panelled Bookcase', 'library', 'column',
             {'side': B + 'library_bookshelf_0', 'end': B + 'library_oak_end'}, 'axe', 'WOOD', 'WOOD', (1.5, 3.0),
             more=[B + 'library_bookshelf_1'])
ring(case, 'bookshelf')

# The School: linoleum, chalkboard, lockers in four colours.
lino = entry('linoleum', 'Linoleum', 'school', 'cube', {'all': B + 'linoleum_0'}, 'pickaxe', 'STONE', 'SAND', (1.0, 3.0))
ring(lino, 'smooth_stone')
family(lino, wall=False)
chalk = entry('chalkboard_panel', 'Chalkboard Panel', 'school', 'cube', {'all': B + 'chalkboard_0'}, 'axe', 'WOOD',
              'COLOR_GREEN', (1.0, 3.0))
ring(chalk, 'black_concrete')
lockers = [entry(f'{c}_locker_front', f'{n} Locker Front', 'school', 'facing',
                 {'front': B + f'locker_front_{i}', 'side': B + f'locker_side_{i}', 'top': B + f'locker_side_{i}'},
                 'pickaxe', 'METAL', mc, (2.0, 6.0))
           for i, (c, n, mc) in enumerate((('blue', 'Blue', 'COLOR_BLUE'), ('red', 'Red', 'COLOR_RED'),
                                           ('green', 'Green', 'COLOR_GREEN'), ('grey', 'Grey', 'COLOR_GRAY')))]
ring(lockers[0], 'iron_block')
cycle(*lockers)

# The Mall: floor tile and shopfront glass.
mtile = entry('mall_tile', 'Mall Tile', 'mall', 'cube', {'all': B + 'mall_tile_0'}, 'pickaxe', 'CALCITE', 'QUARTZ',
              (1.5, 6.0))
ring(mtile, 'quartz_block')
family(mtile)
glass = entry('shopfront_glass', 'Shopfront Glass', 'mall', 'glass', {'all': B + 'storefront_0'}, 'pickaxe', 'GLASS',
              'NONE', (0.3, 0.3))
ring(glass, 'glass')
pane = entry('shopfront_glass_pane', 'Shopfront Glass Pane', 'mall', 'pane',
             {'pane': B + 'storefront_0', 'edge': B + 'mall_chrome'}, 'pickaxe', 'GLASS', 'NONE', (0.3, 0.3),
             parent=glass['id'])
shaped(pane, pane['id'], ['GGG', 'GGG'], {'G': item('relicforge:' + glass['id'])}, 16)

# ---- worn variants: separate blocks cut from the clean one, so the builder picks the mood -------------------------
def worn(src, id, name, tex, **kw):
    w = entry(id, name, src['place'], src['kind'], tex, src['tool'], src['sound'], kw.pop('colour', src['colour']),
              src['strength'], **kw)
    cut(w, src)
    return w


worn(ceiling, 'stained_ceiling_tile', 'Stained Ceiling Tile', {'all': B + 'backrooms_ceiling_stained'},
     more=[(B + 'backrooms_ceiling', 2)])
worn(carpet, 'damp_office_carpet', 'Damp Office Carpet', {'all': B + 'backrooms_carpet_damp'})
worn(paper0, 'peeled_wallpaper', 'Peeled Wallpaper',
     {'side': B + 'backrooms_wallpaper_0_peel', 'base': B + 'backrooms_wallpaper_0_base_peel',
      'crown': B + 'backrooms_wallpaper_0_crown_peel', 'end': B + 'backrooms_wallpaper_2'}, mix=(paper0, 2))
worn(pool, 'grimy_pool_tile', 'Grimy Pool Tile', {'all': B + 'pool_tile_3'})
worn(bb, 'crumbling_boiler_brick', 'Crumbling Boiler Brick', {'all': B + 'boiler_brick_2'})
# Stains painted on Parkade Concrete's own texture and running over block edges (tools/qa_booth_textures.py, photo booth
# 2026-12-07: the Parkade's bay floor was a different concrete with a blot in every block).
worn(conc, 'oil_stained_concrete', 'Oil-Stained Concrete', {'all': B + 'decor/oil_stained_concrete_0'},
     more=[(B + 'decor/oil_stained_concrete_1', 1), (B + 'parkade_floor_0', 2)])

# ---- the Hive: chitin is already a block that drops itself; its stairs, slab and wall get recipes ---------------
HIVE = []
for kind, pattern, n in (('stairs', ['B  ', 'BB ', 'BBB'], 4), ('slab', ['BBB'], 6), ('wall', ['BBB', 'BBB'], 6)):
    rid = f'blight_chitin_{kind}'
    RECIPES[rid] = {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': pattern,
                    'key': {'B': item('relicforge:blight_chitin')}, 'result': {'item': 'relicforge:' + rid, 'count': n}}
    RECIPES[rid + '_stonecutting'] = {'type': 'minecraft:stonecutting', 'ingredient': item('relicforge:blight_chitin'),
                                      'result': 'relicforge:' + rid, 'count': 2 if kind == 'slab' else 1}
    HIVE.append(rid)

LOST_PROPERTY_CHANCE = 0.05   # a Lost Property opened on a Swatch's level holds one, now and then

# ---- textures ----------------------------------------------------------------------------------------------------
SOOT = (40, 34, 32)


def sooted_brick(seed=15, k=0.42):
    """The workshop's seared brick (kiln_textures.brick, kept as painted at 0d333cc under plan 09 revision 2) with soot
    settled on it: every pixel pulled toward soot by the same amount, so it keeps the brick's soft tones and tiles
    exactly as the clean brick does."""
    im = kt.brick(seed)
    px = im.load()
    for y in range(16):
        for x in range(16):
            c = px[x, y]
            px[x, y] = tuple(int(round(c[i] * (1 - k) + SOOT[i] * k)) for i in range(3)) + (c[3],)
    return im


def hazard_stripe():
    """Hazard stripes that run on across blocks: 4 px yellow, 4 px black, on the diagonal (period 8 divides 16, so
    a wall of them is one unbroken run, where the Parkade pillar's banded texture breaks at every block). The yellow
    and black are the pillar's own; the tone is softened in plan 09 rev 2's manner (soft_pass)."""
    import soft_pass
    src = Image.open(f'{A}/textures/block/parkade_pillar_1.png').convert('RGB')
    cols = sorted({src.getpixel((x, 8)) for x in range(16)}, key=lambda c: sum(c))
    dark, yellow = cols[0], cols[-1]
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), (yellow if (x + y) % 8 < 4 else dark) + (255,))
    soft_pass._frame(im, 0, 8086, 'soft', 0.04, None)
    return im


def textures():
    """decor/: the sooted brick and its two variants, and three more seared tiles (kiln_textures.brick top=True with
    other seeds) so a tiled floor or wall doesn't repeat the same four tones every block."""
    os.makedirs(f'{A}/textures/block/decor', exist_ok=True)
    for i, seed in enumerate((15, 16, 17)):
        sooted_brick(seed).save(f'{A}/textures/block/decor/sooted_seared_brick{"_" + str(i) if i else ""}.png')
    hazard_stripe().save(f'{A}/textures/block/decor/hazard_stripe.png')
    for i, seed in enumerate((31, 32, 33), 1):
        kt.brick(seed, top=True).save(f'{A}/textures/block/decor/seared_tile_{i}.png')


# ---- models ------------------------------------------------------------------------------------------------------
FACES = ('north', 'south', 'east', 'west', 'up', 'down')


def write(path, obj, indent=1):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=indent)
        f.write('\n')


def built(textures, elements, cutout=False):
    m = {'parent': 'block/block', 'textures': dict(textures, particle=next(iter(textures.values()))),
         'elements': copy.deepcopy(elements)}
    if cutout:
        m['render_type'] = 'minecraft:cutout'
    fit_uvs(m)
    return zfight.tidy(m)


def el(frm, to, faces, shade=True, glow=False):
    e = {'from': list(frm), 'to': list(to), 'faces': faces}
    if not shade:
        e['shade'] = False
    if glow:
        e['forge_data'] = {'block_light': 15, 'sky_light': 15}
    return e


def f(tex, cull=None, uv=None):
    d = {'texture': tex}
    if cull:
        d['cullface'] = cull
    if uv:
        d['uv'] = uv
    return d


def panel_models(e):
    """The wallpaper panel: `part` picks the strip. base = skirting at the foot, crown = cornice at the top, mid = plain,
    single = both (the lower half of the skirted texture under the upper half of the crowned one)."""
    t = e['tex']
    name = e['id']
    tx = {'side': t['side'], 'base': t['base'], 'crown': t['crown'], 'end': t['end']}
    sides = ('north', 'south', 'east', 'west')
    for part, side in (('base', '#base'), ('mid', '#side'), ('crown', '#crown')):
        faces = {s: f(side, s) for s in sides}
        faces['up'] = f('#end', 'up')
        faces['down'] = f('#end', 'down')
        write(f'{A}/models/block/{name}_{part}.json', built(tx, [el((0, 0, 0), (16, 16, 16), faces)]))
    low = {s: f('#base', s, [0, 8, 16, 16]) for s in sides}
    low['down'] = f('#end', 'down')
    high = {s: f('#crown', s, [0, 0, 16, 8]) for s in sides}
    high['up'] = f('#end', 'up')
    write(f'{A}/models/block/{name}_single.json', built(tx, [el((0, 0, 0), (16, 8, 16), low), el((0, 8, 0), (16, 16, 16), high)]))
    parts = ('base', 'mid', 'crown', 'single')
    mix = e.get('mix')
    if mix:
        # A worn wallpaper mixes the clean paper in (mix = (clean decor entry, its weight)), so peels don't repeat.
        clean, w = mix
        write(f'{A}/blockstates/{name}.json', {'variants': {f'part={p}': [
            {'model': f'relicforge:block/{name}_{p}'}, {'model': f'relicforge:block/{clean["id"]}_{p}', 'weight': w}]
            for p in parts}})
    else:
        write(f'{A}/blockstates/{name}.json', {'variants': {f'part={p}': {'model': f'relicforge:block/{name}_{p}'}
                                                            for p in parts}})
    write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}_single'})


def facing6(name, extra, model_for):
    """Variants for FACING (all six) x {extra}: models drawn facing north, turned like a piston."""
    rot = {'north': (0, 0), 'east': (0, 90), 'south': (0, 180), 'west': (0, 270), 'up': (270, 0), 'down': (90, 0)}
    variants = {}
    import itertools
    keys = list(extra)
    for facing, (x, y) in rot.items():
        for combo in itertools.product(*[extra[k] for k in keys]):
            props = dict(zip(keys, combo))
            v = {'model': model_for(props)}
            if x:
                v['x'] = x
            if y:
                v['y'] = y
            k = ','.join(f'{a}={b}' for a, b in sorted(dict(props, facing=facing).items()))
            variants[k] = v
    return {'variants': variants}


def light_panel_models(e):
    """A ceiling troffer as a block: an iron-grey frame round a lens set 1 px back, split by a centre bar into two tubes'
    worth (7 elements). Drawn facing north (the lens on the north face); lit, the lens is its own full-bright element."""
    name = e['id']
    t = e['tex']
    for lit in (True, False):
        tx = {'frame': t['frame'], 'lens': t['lens_on' if lit else 'lens_off']}
        bar = lambda frm, to: el(frm, to, {'north': f('#frame', 'north'), 'east': f('#frame'), 'west': f('#frame'),
                                           'up': f('#frame'), 'down': f('#frame')})
        els = [
            el((0, 0, 2), (16, 16, 16), {s: f('#frame', s) for s in ('south', 'east', 'west', 'up', 'down')}),
            bar((0, 14, 0), (16, 16, 2)), bar((0, 0, 0), (16, 2, 2)),     # top and bottom rails
            bar((0, 2, 0), (2, 14, 2)), bar((14, 2, 0), (16, 14, 2)),     # side rails
            el((2, 2, 1), (14, 14, 2), {'north': f('#lens', None, [2, 2, 14, 14])}, shade=not lit, glow=lit),
            el((7.5, 2, 0.5), (8.5, 14, 1), {'north': f('#frame'), 'east': f('#frame'), 'west': f('#frame')}),  # the centre bar
        ]
        write(f'{A}/models/block/{name}_{"on" if lit else "off"}.json', built(tx, els))
    write(f'{A}/blockstates/{name}.json', facing6(name, {'powered': ('false', 'true')},
                                                   lambda p: f'relicforge:block/{name}_{"off" if p["powered"] == "true" else "on"}'))
    write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}_on'})


POOL_LIGHT_BOX = (2, 2, 12.5, 14, 14, 16)   # the housing and bezel, facing north: Java turns it for the other facings


def _disc_runs(r_in, r_out):
    """Rows of a pixel disc round the face's centre (8, 8): (y, x0, x1) runs of cells whose centres lie in r_in..r_out."""
    runs = []
    for y in range(16):
        row = [x for x in range(16) if r_in <= ((x + 0.5 - 8) ** 2 + (y + 0.5 - 8) ** 2) ** 0.5 < r_out]
        while row:
            x0 = row[0]
            x1 = x0
            while x1 + 1 in row:
                x1 += 1
            runs.append((y, x0, x1 + 1))
            row = [x for x in row if x > x1]
    return runs


def pool_light_models(e):
    """A pool wall light (photo booth 2026-12-07: "not recognisable as a light, nor a pool light"): round, as pool lights
    are. An enamelled housing disc on the wall, a raised stainless bezel ring, and the lens sunk a pixel inside the ring,
    painted as a round reflector (decor/pool_light_lens_on/off): white at the heart, pool-water blue at the rim."""
    name = e['id']
    t = e['tex']
    for lit in (True, False):
        tx = {'housing': t['housing'], 'bezel': t['bezel'], 'lens': t['lens_on' if lit else 'lens_off']}
        els = []
        for y, x0, x1 in _disc_runs(0, 6.1):                                   # the housing, on the wall
            els.append(el((x0, 15 - y, 14.5), (x1, 16 - y, 16), {s: f('#housing', 'south' if s == 'south' else None)
                                                                  for s in ('north', 'south', 'east', 'west', 'up', 'down')}))
        for y, x0, x1 in _disc_runs(4.6, 6.1):                                 # the stainless bezel ring
            els.append(el((x0, 15 - y, 12.5), (x1, 16 - y, 14.5), {s: f('#bezel') for s in ('north', 'east', 'west', 'up', 'down')}))
        for y, x0, x1 in _disc_runs(0, 4.6):                                   # the lens, a pixel back in the ring
            els.append(el((x0, 15 - y, 13.5), (x1, 16 - y, 14.5), {'north': f('#lens', None, [x0, y, x1, y + 1])},
                          shade=not lit, glow=lit))
        els.append(el((7, 14, 14.5), (9, 15, 16), {s: f('#bezel') for s in ('north', 'east', 'west', 'up')}))  # cable gland
        write(f'{A}/models/block/{name}_{"on" if lit else "off"}.json', built(tx, els, cutout=True))
    write(f'{A}/blockstates/{name}.json', facing6(name, {'powered': ('false', 'true'), 'waterlogged': ('false', 'true')},
                                                   lambda p: f'relicforge:block/{name}_{"off" if p["powered"] == "true" else "on"}'))
    write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}_on'})


def all_tex(e):
    return e['tex'].get('all') or next(iter(e['tex'].values()))


def stairs_state(name):
    base = {'east': 0, 'south': 90, 'west': 180, 'north': 270}
    variants = {}
    for facing, y0 in base.items():
        for half in ('bottom', 'top'):
            for shape in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right'):
                suffix = '' if shape == 'straight' else '_' + shape.split('_')[0]
                left = shape.endswith('left')
                if half == 'bottom':
                    x, y = 0, (y0 - 90) % 360 if left else y0
                else:
                    x, y = 180, (y0 + 90) % 360 if shape.endswith('right') else y0
                v = {'model': f'relicforge:block/{name}{suffix}'}
                if x:
                    v['x'] = x
                if y:
                    v['y'] = y
                if x or y:
                    v['uvlock'] = True
                variants[f'facing={facing},half={half},shape={shape}'] = v
    return {'variants': variants}


def wall_state(name):
    parts = [{'when': {'up': 'true'}, 'apply': {'model': f'relicforge:block/{name}_post'}}]
    for kind, height in (('side', 'low'), ('side_tall', 'tall')):
        for d, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
            a = {'model': f'relicforge:block/{name}_{kind}', 'uvlock': True}
            if y:
                a['y'] = y
            parts.append({'when': {d: height}, 'apply': a})
    return {'multipart': parts}


def models(e):
    name, kind = e['id'], e['kind']
    if kind == 'cube':
        write(f'{A}/models/block/{name}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': all_tex(e)}})
        # Random variants (plan 05 tiling test): one model per texture, picked per position like Parkade Concrete. An
        # entry of `more` may be (texture, weight). A worn block mixes in its clean texture so the wear doesn't grid.
        more = [m if isinstance(m, tuple) else (m, 1) for m in e.get('more', [])]
        state = [{'model': f'relicforge:block/{name}', 'weight': e.get('weight', 1)}]
        for i, (t, w) in enumerate(more, 1):
            write(f'{A}/models/block/{name}_{i}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': t}})
            state.append({'model': f'relicforge:block/{name}_{i}', 'weight': w})
        if e.get('flip'):
            # A texture with a diagonal (marble veins) mirrored on every face, so / and \ mix and no grid shows.
            mirror = {fc: {'texture': '#all', 'cullface': fc, 'uv': [16, 0, 0, 16]} for fc in FACES}
            write(f'{A}/models/block/{name}_m.json', {'parent': 'minecraft:block/block', 'textures': {
                'all': all_tex(e), 'particle': all_tex(e)}, 'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': mirror}]})
            state.append({'model': f'relicforge:block/{name}_m'})
            state.append({'model': f'relicforge:block/{name}_m', 'y': 90})
            state.append({'model': f'relicforge:block/{name}', 'y': 90})
        for v in state:
            if v.get('weight') == 1:
                del v['weight']
        write(f'{A}/blockstates/{name}.json', {'variants': {'': state if len(state) > 1 else state[0]}})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
    elif kind == 'stairs':
        t = all_tex(e)
        for suffix, parent in (('', 'stairs'), ('_inner', 'inner_stairs'), ('_outer', 'outer_stairs')):
            write(f'{A}/models/block/{name}{suffix}.json', {'parent': f'minecraft:block/{parent}',
                                                            'textures': {'bottom': t, 'top': t, 'side': t}})
        write(f'{A}/blockstates/{name}.json', stairs_state(name))
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
    elif kind == 'slab':
        t = all_tex(e)
        for suffix, parent in (('', 'slab'), ('_top', 'slab_top')):
            write(f'{A}/models/block/{name}{suffix}.json', {'parent': f'minecraft:block/{parent}',
                                                            'textures': {'bottom': t, 'top': t, 'side': t}})
        write(f'{A}/blockstates/{name}.json', {'variants': {
            'type=bottom': {'model': f'relicforge:block/{name}'}, 'type=top': {'model': f'relicforge:block/{name}_top'},
            'type=double': {'model': f'relicforge:block/{e["parent"]}'}}})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
    elif kind == 'wall':
        t = all_tex(e)
        for suffix, parent in (('_post', 'template_wall_post'), ('_side', 'template_wall_side'),
                               ('_side_tall', 'template_wall_side_tall'), ('_inventory', 'wall_inventory')):
            write(f'{A}/models/block/{name}{suffix}.json', {'parent': f'minecraft:block/{parent}', 'textures': {'wall': t}})
        write(f'{A}/blockstates/{name}.json', wall_state(name))
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}_inventory'})
    elif kind == 'column':
        more = e.get('more', [])
        sides = [e['tex']['side']] + more
        for i, t in enumerate(sides):
            write(f'{A}/models/block/{name}' + (f'_{i}' if i else '') + '.json',
                  {'parent': 'minecraft:block/cube_column', 'textures': {'side': t, 'end': e['tex']['end']}})
        state = [{'model': f'relicforge:block/{name}' + (f'_{i}' if i else '')} for i in range(len(sides))]
        write(f'{A}/blockstates/{name}.json', {'variants': {'': state if more else state[0]}})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
    elif kind == 'facing':
        write(f'{A}/models/block/{name}.json', {'parent': 'minecraft:block/orientable', 'textures': e['tex']})
        write(f'{A}/blockstates/{name}.json', {'variants': {
            f'facing={d}': dict({'model': f'relicforge:block/{name}'}, **({'y': y} if y else {}))
            for d, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
    elif kind == 'glass':
        write(f'{A}/models/block/{name}.json', {'parent': 'minecraft:block/cube_all', 'render_type': 'minecraft:translucent',
                                                'textures': {'all': all_tex(e)}})
        write(f'{A}/blockstates/{name}.json', {'variants': {'': {'model': f'relicforge:block/{name}'}}})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
    elif kind == 'pane':
        tx = {'pane': e['tex']['pane'], 'edge': e['tex']['edge']}
        for part in ('post', 'side', 'side_alt', 'noside', 'noside_alt'):
            write(f'{A}/models/block/{name}_{part}.json', {'parent': f'minecraft:block/template_glass_pane_{part}',
                                                          'render_type': 'minecraft:translucent', 'textures': tx})
        mp = [{'apply': {'model': f'relicforge:block/{name}_post'}}]
        for d, m, y in (('north', 'side', 0), ('east', 'side', 90), ('south', 'side_alt', 0), ('west', 'side_alt', 90)):
            mp.append({'when': {d: 'true'}, 'apply': dict({'model': f'relicforge:block/{name}_{m}'}, **({'y': y} if y else {}))})
        for d, m, y in (('north', 'noside', 0), ('east', 'noside_alt', 0), ('south', 'noside_alt', 90), ('west', 'noside', 270)):
            mp.append({'when': {d: 'false'}, 'apply': dict({'model': f'relicforge:block/{name}_{m}'}, **({'y': y} if y else {}))})
        write(f'{A}/blockstates/{name}.json', {'multipart': mp})
        # The item is the pane itself, a 2 px sheet in its frame (3D, not a flat sprite).
        im = built({'pane': tx['pane'], 'edge': tx['edge']}, [
            el((0, 0, 7), (16, 16, 9), {'north': f('#pane'), 'south': f('#pane'), 'up': f('#edge', None, [7, 0, 9, 16]),
                                        'down': f('#edge', None, [7, 0, 9, 16]), 'east': f('#edge', None, [7, 0, 9, 16]),
                                        'west': f('#edge', None, [7, 0, 9, 16])})])
        im['render_type'] = 'minecraft:translucent'
        write(f'{A}/models/item/{name}.json', im)
    elif kind == 'grate':
        write(f'{A}/models/block/{name}.json', {'parent': 'relicforge:block/catwalk_grate', 'textures': e['tex']})
        write(f'{A}/blockstates/{name}.json', {'variants': {f'waterlogged={w}': {'model': f'relicforge:block/{name}'}
                                                            for w in ('false', 'true')}})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
    elif kind == 'carpet_layer':
        write(f'{A}/models/block/{name}.json', {'parent': 'minecraft:block/carpet', 'textures': {'wool': e['tex']['wool']}})
        write(f'{A}/blockstates/{name}.json', {'variants': {'': {'model': f'relicforge:block/{name}'}}})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
    elif kind == 'panel':
        panel_models(e)
    elif kind == 'light_panel':
        light_panel_models(e)
    elif kind == 'pool_light':
        pool_light_models(e)
    else:
        raise ValueError(kind)


def loot(e):
    name = 'relicforge:' + e['id']
    entry_ = {'type': 'minecraft:item', 'name': name}
    if e['kind'] == 'slab':
        entry_['functions'] = [{'function': 'minecraft:set_count', 'add': False, 'count': 2.0, 'conditions': [
            {'condition': 'minecraft:block_state_property', 'block': name, 'properties': {'type': 'double'}}]},
                               {'function': 'minecraft:explosion_decay'}]
        pool_ = {'rolls': 1.0, 'bonus_rolls': 0.0, 'entries': [entry_]}
    else:
        pool_ = {'rolls': 1.0, 'bonus_rolls': 0.0, 'entries': [entry_], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}
    write(f'{D}/loot_tables/blocks/{e["id"]}.json', {'type': 'minecraft:block', 'pools': [pool_]})


# ---- tags --------------------------------------------------------------------------------------------------------
def edit_tag(path, ids, keep_out=()):
    """Adds {ids} to a tag file (creating it), and takes out {keep_out} (decor ids that moved to another tag)."""
    if os.path.exists(path):
        with open(path) as fh:
            d = json.load(fh)
    else:
        d = {'replace': False, 'values': []}
    # an entry may be {'id': ..., 'required': false} (the Create blocks)
    vals = [v for v in d['values'] if (v['id'] if isinstance(v, dict) else v) not in keep_out]
    vals += [i for i in ids if i not in vals]
    d['values'] = vals
    write(path, d, indent=2)


def tags():
    rid = lambda e: 'relicforge:' + e['id']
    every = {rid(e) for e in DECOR}
    by = lambda pred: [rid(e) for e in DECOR if pred(e)]
    mc = f'{ROOT}/data/minecraft/tags'
    for tool in ('pickaxe', 'axe'):
        mine = by(lambda e: e['tool'] == tool)
        edit_tag(f'{mc}/blocks/mineable/{tool}.json', mine, every - set(mine))
    soft = by(lambda e: e['tool'] == 'wool')
    edit_tag(f'{mc}/blocks/wool.json', by(lambda e: e['tool'] == 'wool' and e['kind'] == 'cube'), every)
    edit_tag(f'{mc}/blocks/wool_carpets.json', by(lambda e: e['kind'] == 'carpet_layer'), every)
    assert soft
    for kind, t in (('stairs', 'stairs'), ('slab', 'slabs'), ('wall', 'walls')):
        ids = by(lambda e: e['kind'] == kind)
        edit_tag(f'{mc}/blocks/{t}.json', ids, every)
        edit_tag(f'{mc}/items/{t}.json', ids, every)


# ---- lang --------------------------------------------------------------------------------------------------------
SWATCH_NAMES = {p: f'{n} Swatch' for p, (n, lvl) in PLACES.items() if lvl}
ROLE = 'tooltip.relicforge.kit.role.'
USE = 'tooltip.relicforge.kit.use.'


def lang():
    p = f'{A}/lang/en_us.json'
    with open(p) as fh:
        d = json.load(fh)
    for e in DECOR:
        d[f'block.relicforge.{e["id"]}'] = e['name']
    for place, name in SWATCH_NAMES.items():
        sid = f'swatch_{place}'
        d[f'item.relicforge.{sid}'] = name
        d[ROLE + sid] = f'A sample book of the {PLACES[place][0]}\'s finishes.'
        d[USE + sid + '.1'] = 'Eight plain blocks around it in a crafting grid become one of its finishes.'
        d[USE + sid + '.2'] = 'The book is never used up, so it can be lent or handed on.'
    d['itemGroup.relicforge.decor'] = 'Relic Forge: Decor'
    with open(p, 'w') as fh:
        json.dump(d, fh, indent=2, ensure_ascii=False)
        fh.write('\n')


# ---- Java --------------------------------------------------------------------------------------------------------
def java_registry():
    lines, items = [], []
    for e in DECOR:
        i, k = e['id'], e['kind']
        h, r = e['strength']
        # Stone needs a pickaxe to drop; lamps and wallpaper drop for any hand, like glass lamps and planks do.
        tool = 'true' if e['tool'] == 'pickaxe' and k not in ('light_panel', 'pool_light', 'glass', 'pane') else 'false'
        snd = 'ModSoundTypes.' + e['sound'][4:] if e['sound'].startswith('Mod:') else 'SoundType.' + e['sound']
        props = f'props(MapColor.{e["colour"]}, {snd}, {h}f, {r}f, {tool})'
        if k in ('cube', 'column'):
            ctor = f'new Block({props})'
        elif k == 'facing':
            ctor = f'new DecorFacingBlock({props})'
        elif k == 'glass':
            ctor = f'new GlassBlock({props}.noOcclusion().isValidSpawn((s, l, p, t) -> false).isRedstoneConductor((s, l, p) -> false)' \
                   f'.isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false))'
        elif k == 'pane':
            ctor = f'new IronBarsBlock({props}.noOcclusion())'
        elif k == 'grate':
            ctor = f'new CatwalkGrateBlock({props}.noOcclusion())'
        elif k == 'stairs':
            ctor = f'new StairBlock(() -> block("{e["parent"]}").defaultBlockState(), {props})'
        elif k == 'slab':
            ctor = f'new SlabBlock({props})'
        elif k == 'wall':
            ctor = f'new WallBlock({props})'
        elif k == 'carpet_layer':
            ctor = f'new CarpetBlock({props})'
        elif k == 'panel':
            ctor = f'new DecorPanelBlock({props})'
        elif k == 'light_panel':
            ctor = f'new LightPanelBlock({props}.noOcclusion().lightLevel(LightPanelBlock::light))'
        elif k == 'pool_light':
            ctor = f'new PoolLightBlock({props}.noOcclusion().lightLevel(LightPanelBlock::light))'
        else:
            raise ValueError(k)
        lines.append(f'        put(ModBlocks.BLOCKS.register("{i}", () -> {ctor}));')
        items.append(f'        ITEMS.put("{i}", ModItems.ITEMS.register("{i}", () -> new BlockItem(block("{i}"), new Item.Properties())));')
    sw = []
    for place, (name, lvl) in PLACES.items():
        if lvl:
            sw.append(f'        SWATCHES.put("{lvl}", ModItems.ITEMS.register("swatch_{place}", () -> new SwatchItem(new Item.Properties().stacksTo(16))));')
    src = f'''package com.jams.relicforge.registry;

import com.jams.relicforge.backrooms.CatwalkGrateBlock;
import com.jams.relicforge.block.decor.DecorFacingBlock;
import com.jams.relicforge.block.decor.DecorPanelBlock;
import com.jams.relicforge.block.decor.LightPanelBlock;
import com.jams.relicforge.block.decor.PoolLightBlock;
import com.jams.relicforge.block.decor.SwatchItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Decor palette (create-tier plan 05): building blocks from the places a player has been, and each place's Swatch.
 * Written by tools/gen_decor.py from the same table as {{@link com.jams.relicforge.core.decor.DecorPalette}}; edit the
 * generator, not this file. The place blocks stay unbreakable: these are new blocks that reuse their textures.
 */
public final class DecorBlocks {{
    private DecorBlocks() {{}}

    /** Decor block id to its block, in the creative tab's order. */
    public static final Map<String, RegistryObject<? extends Block>> BLOCKS = new LinkedHashMap<>();
    public static final Map<String, RegistryObject<Item>> ITEMS = new LinkedHashMap<>();
    /** Backrooms level id to that place's Swatch. */
    public static final Map<String, RegistryObject<SwatchItem>> SWATCHES = new LinkedHashMap<>();

    static void blocks() {{
{chr(10).join(lines)}
    }}

    static void items() {{
{chr(10).join(sw)}
{chr(10).join(items)}
    }}

    public static Block block(String id) {{
        return BLOCKS.get(id).get();
    }}

    private static void put(RegistryObject<? extends Block> block) {{
        BLOCKS.put(block.getId().getPath(), block);
    }}

    private static BlockBehaviour.Properties props(MapColor colour, SoundType sound, float hardness, float resistance, boolean tool) {{
        BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(colour).sound(sound).strength(hardness, resistance);
        return tool ? p.requiresCorrectToolForDrops() : p;
    }}
}}
'''
    with open(f'{JAVA}/registry/DecorBlocks.java', 'w') as fh:
        fh.write(src)


def java_core():
    rows = []
    for e in DECOR:
        rows.append(f'            new Entry("{e["id"]}", "{e["place"]}", Kind.{e["kind"].upper()}, '
                    f'{json.dumps(e["parent"]) if e["parent"] else "null"}, "{e["tool"]}"),')
    sw = [f'            new Swatch("swatch_{p}", "{p}", "{lvl}"),' for p, (n, lvl) in PLACES.items() if lvl]
    src = f'''package com.jams.relicforge.core.decor;

import java.util.List;

/**
 * Decor palette (create-tier plan 05) as pure data: every decor block, the place it comes from and its kind, and each
 * place's Swatch with the Backrooms level that hands it out. Written by tools/gen_decor.py (edit the generator, not
 * this file); the Minecraft side is {{@code registry.DecorBlocks}}, built from the same table.
 */
public final class DecorPalette {{
    private DecorPalette() {{}}

    public enum Kind {{ CUBE, COLUMN, FACING, GLASS, PANE, GRATE, STAIRS, SLAB, WALL, CARPET_LAYER, PANEL, LIGHT_PANEL, POOL_LIGHT }}

    /** A decor block: {{@code parent}} is the full block a stair, slab, wall or thin carpet is cut from; {{@code tool}} is
     * pickaxe, axe or wool (no tool, sheared fast). */
    public record Entry(String id, String place, Kind kind, String parent, String tool) {{}}

    /** A place's Swatch item and the Backrooms level whose Department Head and Lost Property hand it out. */
    public record Swatch(String item, String place, String level) {{}}

    public static final List<Entry> BLOCKS = List.of(
{chr(10).join(rows)[:-1]}
    );

    public static final List<Swatch> SWATCHES = List.of(
{chr(10).join(sw)[:-1]}
    );

    /** The chance a Lost Property opened on a Swatch's level holds that Swatch too. */
    public static final double LOST_PROPERTY_CHANCE = {LOST_PROPERTY_CHANCE};

    /** The Swatch item id handed out on {{@code level}}, or null if that level has none. */
    public static String swatchFor(String level) {{
        for (Swatch s : SWATCHES) if (s.level().equals(level)) return s.item();
        return null;
    }}
}}
'''
    os.makedirs(f'{JAVA}/core/decor', exist_ok=True)
    with open(f'{JAVA}/core/decor/DecorPalette.java', 'w') as fh:
        fh.write(src)


def main():
    textures()
    ids = [e['id'] for e in DECOR]
    assert len(ids) == len(set(ids)), 'duplicate decor id'
    for e in DECOR:
        models(e)
        loot(e)
    for name, r in RECIPES.items():
        write(f'{D}/recipes/decor/{name}.json', r)
    tags()
    lang()
    java_registry()
    java_core()
    print(f'{len(DECOR)} decor blocks, {len(SWATCH_NAMES)} swatches, {len(RECIPES)} recipes')


if __name__ == '__main__':
    main()
