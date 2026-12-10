#!/usr/bin/env python3
"""Assemblies step 3b: forged pieces drawn from the fittings they're made of. Run from the repo root, after
gen_artifact_models.py:
    python3 tools/gen_fitting_models.py

Every artifact kind with fitting slots (core.workshop.FittingSlot.of) is split into its core (blade, head, socket,
everything the forging made) and its fittings (guard, grip, pommel, haft, wrap, gem, inlay), each in the same model
coordinates as the kind's own model (tools/gen_artifact_models.py). The core goes to models/item/artifact_core/<kind>,
and every shape of every slot (core.workshop.FittingShape) to models/item/artifact_fit/<kind>/<slot>_<shape>: the
slot's first shape is the part as the kind's model has always drawn it, the others are built from its bounds. The game
(client/workshop/ComposedModels) draws a benched piece as its core plus the fittings it carries, so swapping a pommel
at the Assembly Bench changes the pommel in the hand. A piece never put on the bench keeps its whole model.

Fitting faces are tinted 10 + the slot's ordinal (FittingSlot order), coloured by the fitting's material; wood and
leather parts use greyscale stand-ins (fit_grain, fit_hide) so they can take it. Rank trim and the pommel stone keep
the rank's tint. Where a slot has no part in the kind's model (a katana's gem, every inlay, a bow's wrap) its first
shape is made here too.

Also writes core/assembly/FitAnchors.java: each slot's middle on its kind's model (the bench's leader lines end
there) and each kind's bounds (the bench sizes the piece by them). Deterministic.
"""
import json, math, os, random, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image
import gen_artifact_models as G
from zfight import resolve

MOD = G.MOD
CORE_DIR = f'{MOD}/artifact_core'
FIT_DIR = f'{MOD}/artifact_fit'
JAVA = 'src/main/java/com/jams/relicforge/core/assembly/FitAnchors.java'

# FittingSlot order (tint = 10 + ordinal) and shapes (FittingShape), first is the default.
SLOTS = ['guard', 'grip', 'pommel', 'haft', 'wrap', 'padding', 'straps', 'gem', 'inlay']
SHAPES = {'guard': ['cross', 'swept', 'disc', 'bar'], 'grip': ['plain', 'ridged', 'cord'], 'pommel': ['wheel', 'cube', 'lobed'],
          'haft': ['straight', 'banded', 'knotted'], 'wrap': ['plain', 'ridged', 'cord'], 'gem': ['round', 'square', 'marquise'],
          'inlay': ['line', 'scroll', 'runic']}
SWORDS = ['blade', 'dagger', 'greatsword', 'katana', 'rapier', 'claws']
HAFTED = ['battleaxe', 'hammer', 'spear', 'scythe', 'mace', 'polearm', 'staff']
TOOLS = ['pickaxe', 'shovel', 'hatchet', 'hoe', 'awl']
TRINKETS = ['ring', 'amulet', 'charm']
KIND_SLOTS = {**{k: ['guard', 'grip', 'pommel', 'inlay', 'gem'] for k in SWORDS},
              **{k: ['haft', 'wrap', 'inlay', 'gem'] for k in HAFTED},
              **{k: ['haft', 'wrap'] for k in TOOLS},
              'bow': ['grip', 'wrap'],
              **{k: ['gem', 'inlay'] for k in TRINKETS}}

# --- tagging the kinds' own models as they're built -----------------------------------------------

TAG = [None]
_box = G.Model.box

def _tagged_box(self, frm, to, mat, rot=None):
    _box(self, frm, to, mat, rot)
    if TAG[0]:
        self.elements[-1]['_tag'] = TAG[0]
    return self

G.Model.box = _tagged_box

def _tagging(fn, tag):
    def f(*a, **k):
        old = TAG[0]; TAG[0] = tag
        try:
            return fn(*a, **k)
        finally:
            TAG[0] = old
    return f

G.haft = _tagging(G.haft, 'haft')
G.wrap = _tagging(G.wrap, 'wrap')

def model_of(kind):
    return G.bow_model(0) if kind == 'bow' else G.MODELS[kind]()

def mat(e):
    for f in e['faces'].values():
        return f['texture'][1:]
    return ''

def lo(e, i): return e['from'][i]
def hi(e, i): return e['to'][i]
def cx(e): return (lo(e, 0) + hi(e, 0)) / 2
def cz(e): return (lo(e, 2) + hi(e, 2)) / 2
def width(e): return hi(e, 0) - lo(e, 0)

def bounds(els):
    return ([min(lo(e, i) for e in els) for i in range(3)], [max(hi(e, i) for e in els) for i in range(3)])

def classify(kind, model):
    """{slot: [elements]} for the slots the kind's model draws, and the core's elements."""
    els = model['elements']
    parts = {s: [] for s in KIND_SLOTS[kind]}
    taken = set()

    def take(slot, e):
        if slot in parts and id(e) not in taken:
            parts[slot].append(e); taken.add(id(e))

    if kind in SWORDS:
        grips = [e for e in els if mat(e) in ('leather', 'string') or e.get('_tag') == 'wrap']
        g_lo = min(lo(e, 1) for e in grips); g_hi = max(hi(e, 1) for e in grips)
        for e in grips:
            take('grip', e)
        for e in els:
            # a katana's tsuka: the dark core under the cord, on the axis, along the grip
            if mat(e) in ('dark', 'wood') and abs(cx(e) - 8) < 1 and abs(cz(e) - 8) < 1 and width(e) < 2.2 \
                    and lo(e, 1) >= g_lo - 0.7 and hi(e, 1) <= g_hi + 0.7:
                take('grip', e)
        for e in els:
            if (lo(e, 1) + hi(e, 1)) / 2 < g_lo and id(e) not in taken:
                take('pommel', e)
        for e in els:
            if id(e) in taken:
                continue
            m = mat(e)
            wide = width(e) > 2.6 or abs(cx(e) - 8) > 1.5
            if m in ('dark', 'trim') and wide and lo(e, 1) < g_hi + 2.4 and hi(e, 1) > g_lo - 0.5:
                take('guard', e)
            elif m == 'metal' and width(e) > 5 and lo(e, 1) < g_hi + 1.5:
                take('guard', e)                                   # a rapier's cup
        for e in els:
            if mat(e) == 'gem' and id(e) not in taken:
                take('gem', e)
    elif kind in HAFTED or kind in TOOLS:
        for e in els:
            t = e.get('_tag')
            if t in ('haft', 'wrap'):
                take(t, e)
            elif kind == 'awl' and mat(e) == 'wood':
                take('haft', e)
            elif kind == 'awl' and mat(e) == 'leather':
                take('wrap', e)
        for e in els:
            if mat(e) == 'gem' and id(e) not in taken:
                take('gem', e)
    elif kind == 'bow':
        for e in els:
            if mat(e) == 'leather':
                take('grip', e)
    elif kind in TRINKETS:
        for e in els:
            if mat(e) == 'gem':
                take('gem', e)
    core = [e for e in els if id(e) not in taken]
    return parts, core

# --- building shapes -------------------------------------------------------------------------------

def box(frm, to, m, rot=None):
    mm = G.Model()
    G.Model.box(mm, frm, to, m, rot)
    e = mm.elements[0]
    e.pop('_tag', None)
    return e

def cube(c, s, m, rot=None):
    return box([c[i] - s[i] / 2 for i in range(3)], [c[i] + s[i] / 2 for i in range(3)], m, rot)

def default_gem(kind, model, core):
    """A stone where the kind's model has none: at the guard's middle for a blade, else on its head."""
    if kind in SWORDS:
        grips = [e for e in model['elements'] if mat(e) in ('leather', 'string')]
        y = max(hi(e, 1) for e in grips) + 0.9
        return [cube([8, y, 8], [1.2, 1.2, 1.9], 'gem')]
    b0, b1 = bounds(core)
    return [cube([8, b1[1] - 1.2, 8], [1.2, 1.2, 1.6], 'gem')]

def default_wrap_bow(parts):
    """A bow's wrap: two bound rings at the ends of its grip."""
    (x0, y0, z0), (x1, y1, z1) = bounds(parts['grip'])
    return [box([x0 - 0.2, y0 - 0.1, z0 - 0.2], [x1 + 0.2, y0 + 0.7, z1 + 0.2], 'leather'),
            box([x0 - 0.2, y1 - 0.7, z0 - 0.2], [x1 + 0.2, y1 + 0.1, z1 + 0.2], 'leather')]

def main_face(kind, core):
    """The core's main face an inlay is laid on: its biggest metal box (or trim, dark), its long axis."""
    for m in ('metal', 'trim', 'dark'):
        cands = [e for e in core if mat(e) == m and 'rotation' not in e]
        if cands:
            return max(cands, key=lambda e: (hi(e, 0) - lo(e, 0)) * (hi(e, 1) - lo(e, 1)) * (hi(e, 2) - lo(e, 2)))
    return None

def inlay(kind, core, shape):
    e = main_face(kind, core)
    if e is None:
        return []
    (x0, y0, z0), (x1, y1, z1) = e['from'], e['to']
    along = 1 if (y1 - y0) >= (x1 - x0) else 0
    across = 1 - along
    a0, a1 = (y0, y1) if along == 1 else (x0, x1)
    c = ((x0 + x1) / 2, (y0 + y1) / 2)[across]
    L = a1 - a0
    start, end = a0 + L * 0.12, a0 + L * 0.82
    # Lie just proud of whatever else sits on that face (a fuller, a ridge).
    def proud(front):
        z = z1 if front else z0
        for o in core:
            if 'rotation' in o:
                continue
            ov = all(lo(o, i) < [x1, y1][i] and hi(o, i) > [x0, y0][i] for i in (0, 1))
            if ov:
                z = max(z, hi(o, 2)) if front else min(z, lo(o, 2))
        return z
    zf, zb = proud(True) + 0.02, proud(False) - 0.02
    w = min(0.5, (((x1 - x0), (y1 - y0))[across]) * 0.3)
    segs = []
    if shape == 'line':
        segs = [(start, end, 0, w)]
    elif shape == 'scroll':
        p, k = start, 0
        while p < end - 0.4:
            segs.append((p, min(end, p + 0.9), (0.18 if k % 2 else -0.18), w * 0.8)); p += 1.35; k += 1
    else:                                                   # runic: a square, a dash, a square...
        p, k = start, 0
        while p < end - 0.4:
            n = 0.6 if k % 2 == 0 else 1.2
            segs.append((p, min(end, p + n), 0, w * (1.3 if k % 2 == 0 else 0.7))); p += n + 0.45; k += 1
    out = []
    for s0, s1, off, ww in segs:
        for front in (True, False):
            zz = (zf, zf + 0.15) if front else (zb - 0.15, zb)
            a = [0, 0, zz[0]]; b = [0, 0, zz[1]]
            a[along], b[along] = s0, s1
            a[across], b[across] = c + off - ww / 2, c + off + ww / 2
            out.append(box(a, b, 'trim'))
    return out

def around(els):
    """The bounds of parts round the long axis: x/z middle, half width, and y span."""
    (x0, y0, z0), (x1, y1, z1) = bounds(els)
    return (x0 + x1) / 2, (z0 + z1) / 2, max(x1 - x0, z1 - z0) / 2, y0, y1

def shaft_shape(els, shape, base_mat):
    """Grip, wrap and haft shapes, from the default part's bounds round its axis. Parts lying across (a katar's
    cross grips) are shaped bar by bar, turned on their side."""
    (bx0, by0, _), (bx1, by1, _) = bounds(els)
    if bx1 - bx0 > by1 - by0:
        out = []
        for g in clusters(els, 1):
            (gx0, gy0, gz0), (gx1, gy1, gz1) = bounds(g)
            turned = [box([8 - (gy1 - gy0) / 2, gx0 - 8 + 8, 8 - (gz1 - gz0) / 2], [8 + (gy1 - gy0) / 2, gx1 - 8 + 8, 8 + (gz1 - gz0) / 2], base_mat)]
            cy = (gy0 + gy1) / 2
            for e in shaft_shape(turned, shape, base_mat):
                (ex0, ey0, ez0), (ex1, ey1, ez1) = e['from'], e['to']
                out.append(box([ey0, cy - (ex1 - 8), ez0], [ey1, cy + (8 - ex0), ez1], base_mat))
        return out
    x, z, w, y0, y1 = around(els)
    core_w = w * 0.88
    out = [box([x - core_w, y0, z - core_w], [x + core_w, y1, z + core_w], base_mat)]
    if shape in ('ridged', 'banded'):
        step = 0.9 if shape == 'ridged' else max(1.6, (y1 - y0) / 4)
        t = 0.35 if shape == 'ridged' else 0.55
        rw = w * (1.08 if shape == 'ridged' else 1.25)
        p = y0 + step / 2
        while p + t < y1:
            out.append(box([x - rw, p, z - rw], [x + rw, p + t, z + rw], base_mat if shape == 'ridged' else 'dark')); p += step
    elif shape == 'cord':
        p, k = y0, 0
        while p < y1 - 0.05:
            q = min(y1, p + 0.6)
            ax, az = (w * 1.12, w * 0.92) if k % 2 == 0 else (w * 0.92, w * 1.12)
            out.append(box([x - ax, p, z - az], [x + ax, q, z + az], base_mat)); p = q; k += 1
    elif shape == 'knotted':
        for f in (0.18, 0.47, 0.74):
            y = y0 + (y1 - y0) * f
            out.append(box([x - w * 1.35, y, z - w * 1.35], [x + w * 1.35, y + 0.65, z + w * 1.35], base_mat))
    return out

def clusters(els, axis=0):
    """The parts' separate pieces: elements whose spans along {@code axis} overlap, joined."""
    groups = []
    for e in sorted(els, key=lambda e: lo(e, axis)):
        if groups and lo(e, axis) < max(hi(o, axis) for o in groups[-1]) + 0.01:
            groups[-1].append(e)
        else:
            groups.append([e])
    return groups

def pommel_shape(els, shape):
    out = []
    for g in clusters(els):
        out += pommel_piece(g, shape)
    return out

def pommel_piece(els, shape):
    (x0, y0, z0), (x1, y1, z1) = bounds(els)
    c = [(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2]
    s = max(x1 - x0, y1 - y0, z1 - z0)
    if shape == 'cube':
        return [cube(c, [s * 1.05] * 3, 'dark')]
    k = s * 0.36
    out = [cube(c, [s * 0.8, s * 0.8, s * 0.8], 'dark')]
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        out.append(cube([c[0] + dx * s * 0.45, c[1], c[2] + dz * s * 0.45], [k, k, k], 'dark'))
    out.append(cube([c[0], y0 - k * 0.3, c[2]], [k, k, k], 'dark'))
    return out

def guard_shape(els, shape, kind):
    wide = max(els, key=width)
    (x0, y0, z0), (x1, y1, z1) = bounds(els)
    gx0, gx1 = min(x0, wide['from'][0]), max(x1, wide['to'][0])
    c = (gx0 + gx1) / 2
    half = (gx1 - gx0) / 2
    yb = wide['from'][1]
    if shape == 'swept':
        bar = box([c - half * 0.85, yb, 7.25], [c + half * 0.85, yb + 0.9, 8.75], 'dark')
        tips = [box([c - half, yb + 0.3, 7.45], [c - half * 0.85, yb + 2.1, 8.55], 'dark'),
                box([c + half * 0.85, yb + 0.3, 7.45], [c + half, yb + 2.1, 8.55], 'dark')]
        return [bar] + tips
    if shape == 'disc':
        r = max(1.6, half * 0.55)
        return [box([c - r, yb, 8 - r], [c + r, yb + 0.7, 8 + r], 'dark'),
                box([c - r * 0.75, yb - 0.1, 8 - r * 1.1], [c + r * 0.75, yb + 0.8, 8 + r * 1.1], 'dark')]
    if shape == 'bar':
        return [box([c - half, yb - 0.2, 7.0], [c + half, yb + 1.2, 9.0], 'dark')]
    return None

def gem_shape(els, shape):
    (x0, y0, z0), (x1, y1, z1) = bounds(els)
    c = [(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2]
    s = max(x1 - x0, y1 - y0) * 0.9
    if shape == 'square':
        return [cube(c, [s, s, z1 - z0], 'gem')]
    return [cube(c, [s * 0.55, s * 1.6, (z1 - z0) * 0.9], 'gem'),
            cube(c, [s * 0.8, s * 0.9, (z1 - z0) * 0.95], 'gem')]

# --- writing ---------------------------------------------------------------------------------------

STAND_IN = {'wood': 'fit_grain', 'leather': 'fit_hide', 'string': 'fit_hide'}

def as_fitting(els, slot):
    """The part's elements, tinted by the fitting's material (rank trim and the pommel stone keep the rank's)."""
    out = []
    for e in els:
        e = json.loads(json.dumps(e))
        e.pop('_tag', None)
        for f in e['faces'].values():
            m = f['texture'][1:]
            keeps = m == 'trim' and slot != 'inlay' or m == 'gem' and slot != 'gem'
            if keeps:
                continue
            f['texture'] = '#' + STAND_IN.get(m, m)
            f['tintindex'] = 10 + SLOTS.index(slot)
        out.append(e)
    return out

def textures(els):
    used = sorted({f['texture'][1:] for e in els for f in e['faces'].values()})
    return {m: f'relicforge:item/artifact/model/{m}' for m in used} | {'particle': 'relicforge:item/artifact/model/metal'}

def save(path, model):
    resolve(model.get('elements', []))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        f.write(json.dumps(model, indent=1) + '\n')

def stand_in_textures():
    rng = random.Random(3101)
    def tex(name, fn):
        im = Image.new('RGBA', (16, 16))
        for y in range(16):
            for x in range(16):
                v = max(0, min(255, int(fn(x, y, rng))))
                im.putpixel((x, y), (v, v, v, 255))
        im.save(f'{G.TEX}/{name}.png')
    tex('fit_grain', lambda x, y, r: 168 + 12 * math.sin(x * 1.7 + math.sin(y * 0.4) * 1.5) + r.uniform(-6, 6)
        - (18 if (x + (y // 5)) % 5 == 0 else 0))
    tex('fit_hide', lambda x, y, r: 160 + (-22 if (x + y) % 4 == 0 else (12 if (x + y) % 4 == 2 else 0)) + r.uniform(-5, 5))

def main():
    stand_in_textures()
    anchors, kind_bounds = {}, {}
    count = 0
    for kind, slots in KIND_SLOTS.items():
        model = model_of(kind)
        parts, core = classify(kind, model)
        for slot in slots:
            if not parts[slot]:
                if slot == 'gem':
                    parts[slot] = default_gem(kind, model, core)
                elif slot == 'wrap' and kind == 'bow':
                    parts[slot] = default_wrap_bow(parts)
        b0, b1 = bounds(model['elements'])
        kind_bounds[kind] = b0 + b1
        clean = lambda els: [{k: v for k, v in e.items() if k != '_tag'} for e in els]
        core_model = {'credit': 'Relic Forge, generated by tools/gen_fitting_models.py', 'textures': textures(core),
                      'elements': clean(core), 'display': model['display']}
        save(f'{CORE_DIR}/{kind}.json', core_model)
        for slot in slots:
            for shape in SHAPES[slot]:
                if slot == 'inlay':
                    els = inlay(kind, core, shape)
                elif shape == SHAPES[slot][0]:
                    els = parts[slot]
                elif slot in ('grip', 'wrap'):
                    els = shaft_shape(parts[slot], shape, 'leather')
                elif slot == 'haft':
                    els = shaft_shape(parts[slot], shape, 'wood' if all(mat(e) == 'wood' for e in parts[slot]) else 'dark')
                elif slot == 'pommel':
                    els = pommel_shape(parts[slot], shape) if parts[slot] else []
                elif slot == 'guard':
                    els = (guard_shape(parts[slot], shape, kind) or parts[slot]) if parts[slot] else []
                elif slot == 'gem':
                    els = gem_shape(parts[slot], shape)
                else:
                    els = parts[slot]
                els = as_fitting(els, slot)
                if shape == SHAPES[slot][0] and els:
                    (x0, y0, z0), (x1, y1, z1) = bounds(els)
                    anchors[f'{kind}|{slot}'] = [round((x0 + x1) / 2, 3), round((y0 + y1) / 2, 3), round((z0 + z1) / 2, 3)]
                save(f'{FIT_DIR}/{kind}/{slot}_{shape}.json', {'credit': 'Relic Forge, generated by tools/gen_fitting_models.py',
                                                              'textures': textures(els), 'elements': els})
                count += 1
    write_java(anchors, kind_bounds)
    print(f'ok: {len(KIND_SLOTS)} cores, {count} fittings')

def write_java(anchors, kind_bounds):
    a = ',\n'.join(f'            Map.entry("{k}", new double[]{{{v[0]}, {v[1]}, {v[2]}}})' for k, v in sorted(anchors.items()))
    b = ',\n'.join(f'            Map.entry("{k}", new double[]{{{", ".join(str(round(x, 3)) for x in v)}}})' for k, v in sorted(kind_bounds.items()))
    kinds = ', '.join(f'"{k}"' for k in KIND_SLOTS)
    src = f'''package com.jams.relicforge.core.assembly;

import java.util.List;
import java.util.Map;

/**
 * Assemblies step 3b: generated by tools/gen_fitting_models.py; do not edit. Each fitting slot's middle on its kind's
 * model (model pixels, as models/item/artifact_&lt;kind&gt;.json draws it), where the Assembly Bench's leader lines end,
 * and each kind's bounds {{x0, y0, z0, x1, y1, z1}}, by which the bench sizes the piece.
 */
public final class FitAnchors {{
    private FitAnchors() {{}}

    /** The kinds drawn from their fittings (models/item/artifact_core/&lt;kind&gt; and artifact_fit/&lt;kind&gt;/). */
    public static final List<String> KINDS = List.of({kinds});

    private static final Map<String, double[]> ANCHORS = Map.ofEntries(
{a});

    private static final Map<String, double[]> BOUNDS = Map.ofEntries(
{b});

    /** Where {{@code slot}} sits on {{@code kind}}'s model, or null. */
    public static double[] of(String kind, String slot) {{
        return ANCHORS.get(kind + "|" + slot);
    }}

    /** {{@code kind}}'s bounds, or null. */
    public static double[] bounds(String kind) {{
        return BOUNDS.get(kind);
    }}
}}
'''
    with open(JAVA, 'w') as f:
        f.write(src)

if __name__ == '__main__':
    main()
