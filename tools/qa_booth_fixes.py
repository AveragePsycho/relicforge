#!/usr/bin/env python3
"""Model fixes from Jams's photo booth grades (2026-12-07, gallery run dc99ffd3). Each fix names the block and the note.
Idempotent: python3 tools/qa_booth_fixes.py rewrites the same files. Generators that own one of these models call the
matching function here so a rerun keeps the fix.
"""
import json
import os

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
    base['from'][2], base['to'][2] = 0, 16
    page['from'][2], page['to'][2] = 0.1, 15.9
    save('archivist_leaf_ramp', m)


def main():
    save('catwalk_grate', catwalk_model())
    athanor()
    marrow()
    summons()
    annex_cache()
    leaf_ramp()
    print('glass rims:', ', '.join(glass_full_uv()))


if __name__ == '__main__':
    main()
