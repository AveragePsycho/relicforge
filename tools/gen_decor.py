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
# Sounds: TODO(plan 07) swap in the workshop's own block sound sets when they land; the nearest vanilla set until then.

# The Workshop: seared brick from the kiln's own textures. No Swatch: the workshop is the player's own place.
seared = entry('seared_brick', 'Seared Brick', 'workshop', 'cube', {'all': B + 'kiln/brick'}, 'pickaxe',
               'DEEPSLATE_BRICKS', 'TERRACOTTA_BROWN', (2.0, 6.0), more=[B + 'kiln/brick_alt'])
shapeless(seared, seared['id'], [item('bricks')] * 4 + [tag('coals')], 4)
family(seared)
sooted = entry('sooted_seared_brick', 'Sooted Seared Brick', 'workshop', 'cube', {'all': B + 'decor/sooted_seared_brick'},
               'pickaxe', 'DEEPSLATE_BRICKS', 'TERRACOTTA_BLACK', (2.0, 6.0),
               more=[B + 'decor/sooted_seared_brick_1', B + 'decor/sooted_seared_brick_2'])
shapeless(sooted, sooted['id'], [item('relicforge:decor_seared_brick')] * 4 + [tag('coals')], 4)
family(sooted)
tile = entry('seared_tile', 'Seared Tile', 'workshop', 'cube', {'all': B + 'kiln/brick_top'}, 'pickaxe',
             'DEEPSLATE_TILES', 'TERRACOTTA_GRAY', (2.0, 6.0),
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
carpet = entry('office_carpet', 'Office Carpet', 'lobby', 'cube', {'all': B + 'backrooms_carpet'}, 'wool', 'WOOL',
               'COLOR_BROWN', (0.8, 0.8))
ring(carpet, 'white_wool')
thin = entry('office_carpet_thin', 'Thin Office Carpet', 'lobby', 'carpet_layer', {'wool': B + 'backrooms_carpet'},
             'wool', 'WOOL', 'COLOR_BROWN', (0.1, 0.1), parent=carpet['id'])
shaped(thin, thin['id'], ['CC'], {'C': item('relicforge:' + carpet['id'])}, 3)
ceiling = entry('ceiling_tile', 'Ceiling Tile', 'lobby', 'cube', {'all': B + 'backrooms_ceiling'}, 'pickaxe', 'STONE',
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
               {'housing': B + 'pool_frame', 'bezel': B + 'pool_enamel', 'lens_on': B + 'pool_lens_on',
                'lens_off': B + 'pool_lens_off'},
               'pickaxe', 'GLASS', 'SNOW', (0.6, 0.6), light=15)
shaped(plight, plight['id'], ['GGG', 'GSG', 'GLG'], {'G': item('glass'), 'L': item('sea_lantern'),
                                                    'S': item(swatch_item('pool_rooms'))}, 4)

LOST_PROPERTY_CHANCE = 0.05   # a Lost Property opened on a Swatch's level holds one, now and then

# ---- textures ----------------------------------------------------------------------------------------------------
SOOT = (40, 34, 32)


def sooted_brick(seed=15, soot_seed=5150):
    """The workshop's seared brick (kiln_textures.brick) with soot settled on it: each brick takes its own amount, so a
    wall reads as fired and used without a pattern repeating per block. Mortar goes darker still."""
    im = kt.brick(seed)
    px = im.load()
    rnd = random.Random(soot_seed)
    amount = {}
    for y in range(16):
        r = y // 4
        off = 4 if r % 2 else 0
        for x in range(16):
            key = (r, ((x - off) % 16) // 8)
            if key not in amount:
                amount[key] = rnd.uniform(0.3, 0.62)
            c = px[x, y]
            k = amount[key] if c[:3] != kt.MORTAR else 0.5
            n = rnd.uniform(-3, 3)
            px[x, y] = tuple(kt.clamp(c[i] * (1 - k) + SOOT[i] * k + n) for i in range(3)) + (255,)
    return im


def textures():
    """decor/: the sooted brick and its two variants, and three more seared tiles (kiln_textures.brick top=True with
    other seeds) so a tiled floor or wall doesn't repeat the same four tones every block."""
    os.makedirs(f'{A}/textures/block/decor', exist_ok=True)
    for i, (seed, soot) in enumerate(((15, 5150), (16, 5151), (17, 5152))):
        sooted_brick(seed, soot).save(f'{A}/textures/block/decor/sooted_seared_brick{"_" + str(i) if i else ""}.png')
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
    write(f'{A}/blockstates/{name}.json', {'variants': {f'part={p}': {'model': f'relicforge:block/{name}_{p}'}
                                                        for p in ('base', 'mid', 'crown', 'single')}})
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


POOL_LIGHT_BOX = (3, 3, 12, 13, 13, 16)   # the housing and bezel, facing north: Java turns it for the other facings


def pool_light_models(e):
    """A pool wall light: an enamelled housing on the wall, a 1 px bezel and the lens sunk half a pixel inside it."""
    name = e['id']
    t = e['tex']
    for lit in (True, False):
        tx = {'housing': t['housing'], 'bezel': t['bezel'], 'lens': t['lens_on' if lit else 'lens_off']}
        bez = lambda frm, to: el(frm, to, {s: f('#bezel') for s in ('north', 'east', 'west', 'up', 'down')})
        els = [
            el((3, 3, 13), (13, 13, 16), {'south': f('#housing', 'south'), 'east': f('#housing'), 'west': f('#housing'),
                                          'up': f('#housing'), 'down': f('#housing'), 'north': f('#housing')}),
            bez((3, 12, 12), (13, 13, 13)), bez((3, 3, 12), (13, 4, 13)),
            bez((3, 4, 12), (4, 12, 13)), bez((12, 4, 12), (13, 12, 13)),
            el((4, 4, 12.5), (12, 12, 13), {'north': f('#lens', None, [0, 0, 16, 16])}, shade=not lit, glow=lit),
            el((7, 13, 13.5), (9, 13.5, 15.5), {s: f('#bezel') for s in ('north', 'east', 'west', 'up')}),  # the cable lug
        ]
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
        more = e.get('more', [])
        for i, t in enumerate(more, 1):
            write(f'{A}/models/block/{name}_{i}.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': t}})
        # Random variants (rf plan 05 tiling test): one model per texture, picked per position like Parkade Concrete.
        state = [{'model': f'relicforge:block/{name}' + (f'_{i}' if i else '')} for i in range(len(more) + 1)]
        write(f'{A}/blockstates/{name}.json', {'variants': {'': state if more else state[0]}})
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
    vals = [v for v in d['values'] if v not in keep_out]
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
        tool = 'true' if e['tool'] == 'pickaxe' and k not in ('light_panel', 'pool_light') else 'false'
        props = f'props(MapColor.{e["colour"]}, SoundType.{e["sound"]}, {h}f, {r}f, {tool})'
        if k == 'cube':
            ctor = f'new Block({props})'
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

import com.jams.relicforge.block.decor.DecorPanelBlock;
import com.jams.relicforge.block.decor.LightPanelBlock;
import com.jams.relicforge.block.decor.PoolLightBlock;
import com.jams.relicforge.block.decor.SwatchItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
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

    // TODO(plan 07): the workshop's own block sound sets, when they land, in place of the nearest vanilla ones.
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

    public enum Kind {{ CUBE, STAIRS, SLAB, WALL, CARPET_LAYER, PANEL, LIGHT_PANEL, POOL_LIGHT }}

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
