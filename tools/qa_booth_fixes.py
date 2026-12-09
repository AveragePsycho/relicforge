#!/usr/bin/env python3
"""Model fixes from Jams's photo booth grades (2026-12-07, gallery run dc99ffd3). Each fix names the block and the note.
Idempotent: python3 tools/qa_booth_fixes.py rewrites the same files. Generators that own one of these models call the
matching function here so a rerun keeps the fix.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'relicforge')
MODELS = os.path.join(ROOT, 'models', 'block')
RF = 'relicforge:block/'
SIDES = ('north', 'south', 'east', 'west', 'up', 'down')


def load(name):
    with open(os.path.join(MODELS, name + '.json')) as f:
        return json.load(f)


def save(name, m):
    """Writes in the file's own indent (the generators use 1 or 2 spaces), so a fix shows as a small diff."""
    path, indent = os.path.join(MODELS, name + '.json'), 2
    if os.path.exists(path):
        with open(path) as f:
            f.readline()
            second = f.readline()
        indent = len(second) - len(second.lstrip(' ')) or 2
    import zfight
    zfight.tidy(m)                      # nothing written here may fight (ModelZFightTest)
    with open(path, 'w') as f:
        json.dump(m, f, indent=indent)
        f.write('\n')


def box(fr, to, tex, uvs=None, cull=None):
    """An element with every face on one texture; uv from position unless given per face."""
    faces = {}
    for s in SIDES:
        face = {'texture': tex}
        if uvs and s in uvs:
            face['uv'] = uvs[s]
        if cull and s in cull:
            face['cullface'] = s
        faces[s] = face
    return {'from': list(fr), 'to': list(to), 'faces': faces}


# --- catwalk_grate: "The interior faces of the grating could use inner faces" ------------------------------------------
# It was one 3-high slab with a see-through texture, so the holes had no sides. Now a frame and real bars: the bars sit
# where the texture's opaque lines are (x 0/4/8/12, z 0/8), so it still tiles with its neighbours, and every bar has
# four sides.

def catwalk_model(rf=RF):
    els, top, low = [], 16, 13
    edge_uv = lambda a, b: {'north': [a, 0, b, 3], 'south': [a, 0, b, 3], 'east': [a, 0, b, 3], 'west': [a, 0, b, 3]}
    # Bars running north-south (along z) at x = 0, 4, 8, 12, and the closing rail at x = 15.
    for x in (0, 4, 8, 12, 15):
        els.append(box((x, low, 0), (x + 1, top, 16), '#edge', dict(edge_uv(0, 16), up=[x, 0, x + 1, 16],
                                                                      down=[x, 0, x + 1, 16]),
                       cull=('up', 'north', 'south') + (('west',) if x == 0 else ('east',) if x == 15 else ())))
    # Cross bars running east-west (along z = 0, 8, 15), between the long bars so no two faces share a plane.
    for z in (0, 8, 15):
        for a, b in ((1, 4), (5, 8), (9, 12), (13, 15)):
            els.append(box((a, low + 0.5, z), (b, top - 0.01, z + 1), '#edge',
                           dict(edge_uv(a, b), up=[a, z, b, z + 1], down=[a, z, b, z + 1]),
                           cull=(('north',) if z == 0 else ('south',) if z == 15 else ())))
    return {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout',
            'textures': {'particle': rf + 'catwalk_grate_edge', 'grate': rf + 'catwalk_grate', 'edge': rf + 'catwalk_grate_edge'},
            'elements': els}


# --- workshop glass (alembic and kin): "The glass of the jar the alembic drips into isn't visible" -------------------------
# workshop/glass is clear inside a one-texel rim. Small vessels took their uv from their position, so a 4.5-px jar showed
# only clear texels and vanished under cutout. Every glass face now shows the whole texture, rim and glint included.

def glass_full_uv():
    changed = []
    for fn in sorted(os.listdir(MODELS)):
        if not fn.endswith('.json'):
            continue
        name = fn[:-5]
        m = load(name)
        keys = [k for k, v in (m.get('textures') or {}).items() if v.endswith('workshop/glass')]
        if not keys or not m.get('elements'):
            continue
        refs = {'#' + k for k in keys}
        hit = False
        for e in m['elements']:
            for s, face in e['faces'].items():
                if face.get('texture') in refs and face.get('uv') != [0, 0, 16, 16]:
                    face['uv'] = [0, 0, 16, 16]
                    hit = True
        if hit:
            save(name, m)
            changed.append(name)
    return changed


# --- athanor: "Seems like two blocks are clipping together here" -----------------------------------------------------------
# The copper pipe ran down the east side through the upper band and the corner strap. It now stands off the tower, held
# by a brass bracket on the band and ending in a collar on the lower band (gen_item_models.athanor says the same).

def athanor():
    old = ([[11.5, 12, 7.4], [14.5, 12.9, 8.6]], [[13.6, 6, 7.4], [14.5, 12, 8.6]])
    new = [box((11.5, 12, 7.4), (15.4, 12.9, 8.6), '#copper'), box((14.5, 3.5, 7.4), (15.4, 12, 8.6), '#copper'),
           box((14.25, 9.1, 7.7), (14.5, 9.9, 8.3), '#brass'), box((14.25, 3, 7.15), (15.65, 3.5, 8.85), '#brass')]
    for name in ('athanor', 'athanor_tempered', 'athanor_resonant'):
        m = load(name)
        els = [e for e in m['elements'] if [e['from'], e['to']] not in [list(o) for o in old]]
        if len(els) == len(m['elements']):
            continue                                    # already fixed
        m['elements'] = els + [json.loads(json.dumps(e)) for e in new]
        save(name, m)


# --- archivist_marrow (archivist_cage_*): "Clipping of the struts through the corners of the block" -------------------------
# The diagonal braces were 22 long; turned 45 degrees their square ends stood half a pixel out past the frame's corners.
# At 20.4 the ends stay inside the corner posts (gen_inside_blocks_v2 says the same).

def marrow():
    for name in ('archivist_cage_0', 'archivist_cage_1'):
        m = load(name)
        for e in m['elements']:
            for i in range(3):
                if e['from'][i] == -3 and e['to'][i] == 19:
                    e['from'][i], e['to'][i] = -2.2, 18.2      # its uvs stay: the bone strip squeezes a little
        save(name, m)


# --- blight_summons: "Many seemingly missing segments" -----------------------------------------------------------------------
# Its cage posts wore the see-through lattice texture, so thin posts showed as broken pieces. Solid strut now.

def summons():
    m = load('blight_summons')
    m['textures']['cage'] = 'relicforge:block/blight_strut'
    save('blight_summons', m)


# --- annex_cache: "top symbols cut off at the edges"; "side white bars confusing, the texture isn't properly wrapped" ------
# Its faces cropped the 64-px glyph and plating textures through the middle of a cell. The top now shows three whole
# glyph cells, each side the plating's one big square panel, and the band is a ribbed Blight band instead of a bare glow
# overlay (white without the Hive's tint).

def annex_cache():
    m = load('annex_cache')
    m['textures']['band'] = 'relicforge:block/blight_ward'
    body, band = m['elements'][0], m['elements'][1]
    body['faces']['up']['uv'] = [0, 0, 12, 12]
    body['faces']['down']['uv'] = [4, 4, 16, 16]
    for s in ('north', 'south', 'east', 'west'):
        body['faces'][s]['uv'] = [4, 4, 16, 16]
        band['faces'][s]['uv'] = [0, 1, 16, 3]
    save('annex_cache', m)


# --- archivist_leaf_ramp: "thin bright line between the angled rail and the side frame" (the judge, Jams agreed) -------------
# The flicker tidy had pushed the slanted page to z 16.1 and the base to -0.1..16.2, so both stood proud of the rail and
# the steps as pale slivers. The page now sits just inside the rail (z 0.1..15.9) and the base flush with the block.

def leaf_ramp():
    m = load('archivist_leaf_ramp')
    base, page = m['elements'][0], m['elements'][4]
    base['from'][2], base['to'][2] = 0, 16.1          # zfight's nudge, kept so a rerun is clean
    page['from'][2], page['to'][2] = 0.1, 15.9
    save('archivist_leaf_ramp', m)


# --- bellows_furnace: "bellows not readable, no brass hand detail" -------------------------------------------------------
# The bag was three stacked red boxes under a tilted board: it read as bricks. Now it is a wedge of pleated leather
# between the bottom board and the hinged top board (each pleat a leather slab at its own angle, a dark crease between,
# the lips standing out past the boards), a brass grip across the top board's tail and a brass ferrule on the nozzle.
# The tier models (written once by gen_station_tiers from the base) get the same bellows.

def rot(e, angle, origin=(14, 4, 4)):
    e['rotation'] = {'angle': angle, 'axis': 'x', 'origin': list(origin)}
    return e


def bellows_elements(nozzle):
    E = []
    E.append(box((12.75, 0, 4.75), (13.75, 2, 5.75), '#planks'))                     # legs
    E.append(box((14.25, 0, 11.25), (15.25, 2, 12.25), '#planks'))
    E.append(box((12.5, 2, 4), (15.5, 2.75, 14), '#planks'))                         # bottom board
    # the pleated bag (the game turns elements only by 22.5-degree steps): leather filling the wedge in two steps, and
    # under the top board four thin pleats at the board's tilt, leather and crease by turns, the leather lips standing
    # out past the boards so the folds show down both sides
    E.append(box((12.75, 2.75, 4.5), (15.25, 3.5, 13.25), '#leather_fold'))
    E.append(box((12.75, 3.5, 7.5), (15.25, 4.5, 13.25), '#leather'))
    E.append(box((12.75, 4.5, 10.5), (15.25, 5.5, 13.25), '#leather_fold'))
    for k in range(4):
        y0 = 2.75 + 0.25 * k
        x0, x1, tex = (12.4, 15.6, '#leather') if k % 2 == 0 else (12.85, 15.15, '#leather_fold')
        E.append(rot(box((x0, y0, 4.5), (x1, y0 + 0.25, 13.25), tex), -22.5, (14, 2.75, 4)))
    E.append(rot(box((12.5, 3.75, 4), (15.5, 4.5, 14), '#planks'), -22.5))                # top board
    E.append(rot(box((13.5, 4.5, 12.5), (14.5, 5.25, 15.25), '#planks'), -22.5))          # its tail
    E.append(rot(box((12.75, 4.6, 14.6), (15.25, 5.6, 15.6), '#brass'), -22.5))           # brass grip
    E.append(rot(box((12.5, 4.5, 4.25), (15.5, 4.75, 4.75), '#brass'), -22.5))            # brass hinge strap
    E.append(box((11.5, 2.5, 3), (13.35, 3.75, 4.5), nozzle))                          # nozzle into the furnace
    E.append(box((12.4, 1.9, 3.25), (13.25, 4, 4.25), nozzle))
    E.append(box((11.25, 2.35, 3.2), (11.75, 3.9, 4.3), '#brass'))                     # brass ferrule at the furnace
    return E


def bellows():
    for suffix in ('', '_tempered', '_resonant'):
        name = 'bellows_furnace' + suffix
        m = load(name)
        nozzle = '#trim' if not suffix else '#strap' + suffix
        old = lambda e: ({f['texture'] for f in e['faces'].values()} <= {'#planks', '#leather', '#leather_fold', '#brass'}
                         and e['from'][0] >= 11.2) or e['from'] in ([11.5, 2.5, 3], [12.4, 1.9, 3.25])
        m['elements'] = [e for e in m['elements'] if not old(e)] + bellows_elements(nozzle)
        m['textures']['leather_fold'] = 'relicforge:block/workshop/leather_fold'
        m['textures']['brass'] = 'relicforge:block/workshop/brass'
        save(name, m)


# --- blight_vent: "Needs a more 3D visual; doesn't read as a vent" ------------------------------------------------------
# It was a full cube painted with strips. Now it is a mouth: four chitin corner posts under a heavy lintel, a curtain of
# hanging strips set a pixel and a half in on every side (the block has no facing, so a Tender can come through either
# way), each strip its own length, and the dark of the passage behind them. BlightVentBlock no longer occludes.

def uvbox(fr, to, tex, uv=None, faces=SIDES, cull=()):
    """An element whose faces all show `uv` of `tex` (or each face's own span of the block when uv is None)."""
    out = {}
    for s in faces:
        face = {'texture': tex}
        if uv:
            face['uv'] = list(uv)
        if s in cull:
            face['cullface'] = s
        out[s] = face
    return {'from': list(fr), 'to': list(to), 'faces': out}


def vent():
    T = '#base'
    E = [uvbox((0, 12, 0), (16, 16, 16), T, None, cull=('up',)),                        # the lintel
         uvbox((0, 0, 0), (16, 0.5, 16), T, (0, 15, 16, 16), cull=('down',))]          # the sill
    for x0, z0 in ((0, 0), (13.5, 0), (0, 13.5), (13.5, 13.5)):                         # corner posts
        E.append(uvbox((x0, 0.5, z0), (x0 + 2.5, 12, z0 + 2.5), T, (0, 4, 2.5, 15.5)))
    E.append(uvbox((3, 0.5, 3), (13, 12, 13), '#strip', (15, 2, 16, 3)))                 # the dark passage
    lengths = (1.0, 2.5, 1.5, 3.0, 2.0)
    for side in range(4):
        for i, x in enumerate((3, 5, 7, 9, 11)):
            y0 = lengths[(i + side * 2) % 5]
            u = (i * 3, 16 - (12 - y0), i * 3 + 1.5, 16)
            S = '#strip'
            if side == 0:
                E.append(uvbox((x, y0, 1.5), (x + 1.5, 12, 2), S, u))
            elif side == 1:
                E.append(uvbox((x, y0, 14), (x + 1.5, 12, 14.5), S, u))
            elif side == 2:
                E.append(uvbox((1.5, y0, x), (2, 12, x + 1.5), S, u))
            else:
                E.append(uvbox((14, y0, x), (14.5, 12, x + 1.5), S, u))
    save('blight_vent', {'parent': 'block/block', 'render_type': 'minecraft:cutout',
                         'textures': {'particle': 'relicforge:block/blight_vent', 'base': 'relicforge:block/blight_vent',
                                      'strip': 'relicforge:block/blight_vent_strip'},
                         'elements': E})


# --- blight_seal + breach_gate: "Needs more detailing to signify importance" / "Doesn't visually signify its importance" -
# Both were the same full cube with a painted spiral. Now the spiral iris sits sunk a pixel and a half in a raised rim,
# held by four ribs from the rim's midpoints, its light on its own glowing layer; the sides keep their glyph glow. The
# Breach Gate (overworld, opened with a Breach Key) gets its own model: an Annex ward-plate rim, a ring of four glowing
# keyway slots round the iris and corner bolts, so the two no longer read as one block. Open, both stay the lit pit.

def glow(e):
    e['shade'] = False
    e['forge_data'] = {'block_light': 15, 'sky_light': 15}
    return e


def seal_model(rim, breach):
    E = [uvbox((0, 0, 0), (16, 14.5, 16), '#base', None, faces=('north', 'south', 'east', 'west', 'down'),
               cull=('north', 'south', 'east', 'west', 'down')),
         glow(uvbox((-0.01, -0.01, -0.01), (16.01, 14.5, 16.01), '#glow', None, faces=('north', 'south', 'east', 'west'),
                    cull=('north', 'south', 'east', 'west'))),
         uvbox((2.5, 14, 2.5), (13.5, 14.5, 13.5), '#base', None, faces=('up',)),         # the iris, sunk in the rim
         glow(uvbox((2.5, 14.51, 2.5), (13.5, 14.51, 13.5), '#glow', None, faces=('up',)))]
    for fr, to in (((0, 14.5, 0), (16, 16, 2.5)), ((0, 14.5, 13.5), (16, 16, 16)),        # the rim
                   ((0, 14.5, 2.5), (2.5, 16, 13.5)), ((13.5, 14.5, 2.5), (16, 16, 13.5))):
        E.append(uvbox(fr, to, '#rim', None, cull=('up',) if fr[1] == 14.5 and to[1] == 16 else ()))
    for fr, to in (((7.25, 14.5, 2.5), (8.75, 15.25, 4.5)), ((7.25, 14.5, 11.5), (8.75, 15.25, 13.5)),   # the ribs
                   ((2.5, 14.5, 7.25), (4.5, 15.25, 8.75)), ((11.5, 14.5, 7.25), (13.5, 15.25, 8.75))):
        E.append(uvbox(fr, to, '#rim', None, faces=('north', 'south', 'east', 'west', 'up')))
    tex = {'particle': '#base', 'base': 'relicforge:block/blight_seal', 'glow': 'relicforge:block/blight_seal_glow',
           'rim': rim}
    if breach:
        for fr, to in (((4.75, 15.9, 0.75), (11.25, 16.02, 1.75)), ((4.75, 15.9, 14.25), (11.25, 16.02, 15.25)),   # keyways
                       ((0.75, 15.9, 4.75), (1.75, 16.02, 11.25)), ((14.25, 15.9, 4.75), (15.25, 16.02, 11.25))):
            E.append(glow(uvbox(fr, to, '#key', (7, 7, 9, 9), faces=('up',))))
        for x, z in ((0.5, 0.5), (14, 0.5), (0.5, 14), (14, 14)):                       # corner bolts
            E.append(uvbox((x, 16, z), (x + 1.5, 16.5, z + 1.5), '#bolt', None, faces=('up',)))
            E.append(uvbox((x, 16, z), (x + 1.5, 16.5, z + 1.5), '#bolt', (0, 0, 1.5, 0.5),
                           faces=('north', 'south', 'east', 'west')))
        tex.update(key='relicforge:block/blight_seal_glow', bolt='relicforge:block/blight_strut')
    return {'parent': 'block/block', 'render_type': 'minecraft:cutout', 'textures': tex, 'elements': E}


def seals():
    save('blight_seal', seal_model('relicforge:block/blight_strut', False))
    save('breach_gate', seal_model('relicforge:block/blight_ward', True))
    path = os.path.join(ROOT, 'blockstates', 'breach_gate.json')
    with open(path, 'w') as f:
        json.dump({'variants': {'open=false': {'model': 'relicforge:block/breach_gate'},
                                'open=true': {'model': 'relicforge:block/blight_seal_open'}}}, f, indent=2)
        f.write('\n')


# --- anchor_knot: "Not visually appealing, looks like a placeholder" ----------------------------------------------------
# It was a black cube with a blue diamond on each face. A knot is where an anchor's threads are tied: now a dark core bound
# by lit thread, a band round each axis and a fourth crossed over them at an angle, and a strand leaving through the
# middle of every face, so a broken anchor reads as threads cut. KnotBlock no longer occludes.

def knot():
    T = '#thread'
    E = [uvbox((3, 3, 3), (13, 13, 13), '#base', None)]
    E += [glow(uvbox((2.5, 6.5, 2.5), (13.5, 8.5, 13.5), T, None)),                       # round y
          glow(uvbox((6.5, 2.5, 2.5), (8.5, 13.5, 13.5), T, None)),                       # round x
          glow(uvbox((2.5, 2.5, 8.5), (13.5, 13.5, 10.5), T, None))]                      # round z
    cross = glow(uvbox((2.25, 9.75, 2.25), (13.75, 11.25, 13.75), T, None))
    cross['rotation'] = {'angle': 22.5, 'axis': 'y', 'origin': [8, 8, 8]}
    E.append(cross)
    for fr, to in (((7.25, 13, 7.25), (8.75, 16, 8.75)), ((7.25, 0, 7.25), (8.75, 3, 8.75)),   # strands out
                   ((7.25, 7.25, 0), (8.75, 8.75, 3)), ((7.25, 7.25, 13), (8.75, 8.75, 16)),
                   ((0, 7.25, 7.25), (3, 8.75, 8.75)), ((13, 7.25, 7.25), (16, 8.75, 8.75))):
        E.append(glow(uvbox(fr, to, T, None)))
    save('anchor_knot', {'parent': 'block/block', 'render_type': 'minecraft:cutout',
                         'textures': {'particle': '#base', 'base': 'relicforge:block/anchor_knot',
                                      'thread': 'relicforge:block/anchor_knot_thread'}, 'elements': E})


# --- arbor: "Looks unfinished; needs context on where it is placed/used" -------------------------------------------------
# It was a plain cube in vanilla iron. A Counterweight Arbor is a cradle the sandbags rest on to fly the room's doors:
# now a stage arbor, an open frame of two guide rods between a bottom plate and the deck the bags land on, three cast
# weights stacked in it (short of the deck: the bags make up the rest), and brass tags hung under the deck's front and
# back edges, one per bag it needs (the block's NEED, 1-4), so the room tells you how many to bring. No longer occludes.

def arbor_model(need):
    E = [uvbox((0, 0, 1), (16, 1.5, 15), '#plate', None, cull=('down',)),                 # bottom plate
         uvbox((0, 14.5, 1), (16, 16, 15), '#plate', None, faces=('north', 'south', 'east', 'west', 'down')),
         uvbox((0, 16, 1), (16, 16, 15), '#deck', None, faces=('up',), cull=('up',)),         # the deck the bags land on
         uvbox((0.5, 1.5, 7), (2, 14.5, 9), '#plate', None), uvbox((14, 1.5, 7), (15.5, 14.5, 9), '#plate', None)]
    for y in (1.5, 4.5, 7.5):                                                               # the cast weights
        E.append(uvbox((2, y, 4), (14, y + 2.5, 12), '#weight', None))
    xs = {1: (7.25,), 2: (5.25, 9.25), 3: (3.75, 7.25, 10.75), 4: (2.75, 5.75, 8.75, 11.75)}[need]
    for x in xs:                                                                            # one brass tag per bag
        E.append(uvbox((x, 12.25, 0.5), (x + 1.5, 14.5, 1), '#brass', None, faces=('north', 'south', 'east', 'west', 'down')))
        E.append(uvbox((x, 12.25, 15), (x + 1.5, 14.5, 15.5), '#brass', None, faces=('north', 'south', 'east', 'west', 'down')))
    return {'parent': 'block/block', 'render_type': 'minecraft:cutout',
            'textures': {'particle': 'minecraft:block/iron_block', 'plate': 'minecraft:block/iron_block',
                         'deck': 'minecraft:block/iron_block', 'weight': 'minecraft:block/anvil',
                         'brass': 'relicforge:block/workshop/brass'}, 'elements': E}


def arbor():
    for n in range(1, 5):
        save('arbor_%d' % n, arbor_model(n))
    save('arbor', arbor_model(2))
    with open(os.path.join(ROOT, 'blockstates', 'arbor.json'), 'w') as f:
        json.dump({'variants': {'need=%d' % n: {'model': 'relicforge:block/arbor_%d' % n} for n in range(1, 5)}}, f, indent=2)
        f.write('\n')


# --- archivist_nib: graded "fix" (no note) ---------------------------------------------------------------------------
# It was a full cube of dark steel with a cream stripe: a wrapped parcel on top of the inkwell, nothing like a nib. It
# stands alone on an inkwell's core (ScriptoriumPlan), so it can take a nib's shape: a ferrule gripping the well, the
# shoulder, three tapering steps to the point, flat across z like a pen nib, the slit lit with the Font down each face
# from the breather hole to the tip. No longer occludes (InsideBlocks).

def nib():
    S, E = '#side', []
    for fr, to in (((3, 0, 5), (13, 3, 11)), ((2.5, 2.5, 4.5), (13.5, 3.5, 11.5)),       # ferrule and its band
                   ((3.5, 3.5, 5.5), (12.5, 7, 10.5)), ((4.5, 7, 6), (11.5, 9.5, 10)),    # shoulder, steps
                   ((5.5, 9.5, 6.5), (10.5, 12, 9.5)), ((6.5, 12, 7), (9.5, 14, 9)), ((7.25, 14, 7.5), (8.75, 15.5, 8.5))):
        E.append(uvbox(fr, to, '#end' if fr[1] == 2.5 else S, (1, 9, 6, 14) if fr[1] else None,   # plain steel, off the slit
                       cull=('down',) if fr[1] == 0 else ()))
    for y0, y1, z0, z1 in ((5, 7, 5.45, 10.55), (7, 9.5, 5.95, 10.05), (9.5, 12, 6.45, 9.55), (12, 14, 6.95, 9.05),
                           (14, 15.5, 7.45, 8.55)):
        w = 0.5 if y0 >= 12 else 0.75                                                       # the lit slit, each step
        E.append(glow(uvbox((8 - w / 2, y0, z0), (8 + w / 2, y1, z1), S, (7, 2, 9, 10), faces=('north', 'south'))))
    E.append(glow(uvbox((7, 5.5, 5.4), (9, 7, 10.6), S, (7, 2, 9, 4), faces=('north', 'south'))))   # the breather hole
    save('archivist_nib', {'parent': 'block/block', 'render_type': 'minecraft:cutout',
                           'textures': {'particle': 'relicforge:block/archivist_nib', 'side': 'relicforge:block/archivist_nib',
                                        'end': 'relicforge:block/archivist_nib_top'}, 'elements': E})


# --- house_conservator: "Placeholder-y; more detail, more emissive, clear signifiers of importance/function" ---------
# It was a cube wearing its two textures. Now a shrine of House alloy: a stepped plinth and cap, four corner pillars with
# lit lamp studs on the cap's corners, and on each side the script-ringed eye on a plate set back between the pillars,
# its script and eye drawn full-bright, a band of House lamp light under the cap and over the plinth. No longer occludes
# (its inset plates would light black inside a solid block).

def conservator():
    E = [uvbox((0, 0, 0), (16, 2, 16), '#trim', None, cull=('down',)),
         uvbox((0.75, 2, 0.75), (15.25, 3, 15.25), '#alloy', None),
         uvbox((0.75, 13, 0.75), (15.25, 14, 15.25), '#alloy', None),
         uvbox((0, 14, 0), (16, 16, 16), '#trim', None, faces=('north', 'south', 'east', 'west', 'down')),
         uvbox((0, 16, 0), (16, 16, 16), '#top', None, faces=('up',), cull=('up',)),
         glow(uvbox((0, 16.01, 0), (16, 16.01, 16), '#top_glow', None, faces=('up',), cull=('up',))),
         glow(uvbox((2, 12.25, 2), (14, 13, 14), '#lamp', (0, 0, 16, 1), faces=('north', 'south', 'east', 'west'))),
         glow(uvbox((2, 3, 2), (14, 3.75, 14), '#lamp', (0, 0, 16, 1), faces=('north', 'south', 'east', 'west')))]
    for x, z in ((0.5, 0.5), (12.5, 0.5), (0.5, 12.5), (12.5, 12.5)):                      # pillars
        E.append(uvbox((x, 3, z), (x + 3, 13, z + 3), '#alloy', None))
    for x, z in ((1, 1), (13.5, 1), (1, 13.5), (13.5, 13.5)):                               # lamp studs on the cap
        E.append(glow(uvbox((x, 15.9, z), (x + 1.5, 16.02, z + 1.5), '#lamp', (6, 6, 8, 8), faces=('up',))))
    E += [uvbox((3.5, 3.75, 1.75), (12.5, 12.25, 14.25), '#alloy', None, faces=('up', 'down')),   # the plates' core
          uvbox((1.75, 3.75, 3.5), (14.25, 12.25, 12.5), '#alloy', None, faces=('up', 'down'))]
    plates = {'north': ((3.5, 3.75, 1.75), (12.5, 12.25, 1.75)), 'south': ((3.5, 3.75, 14.25), (12.5, 12.25, 14.25)),
              'west': ((1.75, 3.75, 3.5), (1.75, 12.25, 12.5)), 'east': ((14.25, 3.75, 3.5), (14.25, 12.25, 12.5))}
    out = {'north': -0.01, 'south': 0.01, 'west': -0.01, 'east': 0.01}
    for side, (fr, to) in plates.items():
        E.append(uvbox(fr, to, '#side', (2, 1, 14, 15), faces=(side,)))
        ax = 2 if side in ('north', 'south') else 0
        gf, gt = list(fr), list(to)
        gf[ax] += out[side]
        gt[ax] += out[side]
        E.append(glow(uvbox(gf, gt, '#side_glow', (2, 1, 14, 15), faces=(side,))))
    save('house_conservator', {'parent': 'block/block', 'render_type': 'minecraft:cutout',
                               'textures': {'particle': 'relicforge:block/house_conservator_side',
                                            'side': 'relicforge:block/house_conservator_side',
                                            'side_glow': 'relicforge:block/house_conservator_side_glow',
                                            'top': 'relicforge:block/house_conservator_top',
                                            'top_glow': 'relicforge:block/house_conservator_top_glow',
                                            'alloy': 'relicforge:block/house_alloy', 'trim': 'relicforge:block/house_alloy_trim',
                                            'lamp': 'relicforge:block/house_lamp'}, 'elements': E})


def main():
    save('catwalk_grate', catwalk_model())
    athanor()
    marrow()
    summons()
    annex_cache()
    leaf_ramp()
    bellows()
    vent()
    seals()
    knot()
    arbor()
    nib()
    conservator()
    print('glass rims:', ', '.join(glass_full_uv()))


if __name__ == '__main__':
    main()
