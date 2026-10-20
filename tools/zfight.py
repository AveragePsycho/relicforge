#!/usr/bin/env python3
"""Stops z-fighting in cuboid models: where two faces lie in the same plane, face the same way and
overlap, the renderer can't tell which is in front and the textures flicker through each other
(the trough's water under its bands, decals flush with the body they sit on, a lid flush with its
box, two parts of a multipart block sharing a face, two cubes of a Facsimile limb).

Faces are compared in block space: element rotations (any axis, angle and origin, with rescale) and
blockstate x/y turns are applied first, so a tilted part flush with another tilted part is caught
as well as two plain boxes.

resolve(elements) nudges the smaller of each such pair of faces out by EPS (a tenth of a model
pixel) so it reliably wins; the bigger face is usually the body, the smaller the detail on it.
Before an element grows, every face of it that leans on Minecraft's default uv gets that uv written
out (fitted onto the texture, as gen_backrooms.fit_uvs does), so the nudge never shifts or bleeds
its texture.

Every generator that writes models calls resolve() on the way out (gen_backrooms.model and
gen_blight_blocks.save do it for the generators built on them). ModelZFightTest fails the build if
any model or multipart blockstate still fights. Run on its own it fixes what's on disk:
    python3 tools/zfight.py            every relicforge model, multipart blockstate and Facsimile part
    python3 tools/zfight.py --check    report only, exit 1 if anything fights
    python3 tools/zfight.py FILES...   just those model files
"""
import glob, json, math, os, sys

EPS = 0.1
ROOT = 'src/main/resources/assets/relicforge'
AXES = {'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1), 'north': (2, 0), 'south': (2, 1)}
AXIS_INDEX = {'x': 0, 'y': 1, 'z': 2}


# ---- geometry -------------------------------------------------------------------------------

def _rot(axis, deg):
    """Right-handed rotation matrix about x/y/z (FaceBakery's setAngleAxis)."""
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    if axis == 'x': return ((1, 0, 0), (0, c, -s), (0, s, c))
    if axis == 'y': return ((c, 0, s), (0, 1, 0), (-s, 0, c))
    return ((c, -s, 0), (s, c, 0), (0, 0, 1))


def _mul(m, v):
    return tuple(m[i][0] * v[0] + m[i][1] * v[1] + m[i][2] * v[2] for i in range(3))


def _mm(a, b):
    return tuple(tuple(sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)) for i in range(3))


IDENTITY = ((1, 0, 0), (0, 1, 0), (0, 0, 1))


def state_rot(x=0, y=0):
    """A blockstate variant's turn (BlockModelRotation: Y(-y) after X(-x)), about the block centre."""
    return _mm(_rot('y', -y), _rot('x', -x))


def _element_xf(e):
    """Point transform of an element's rotation (with rescale), or None."""
    r = e.get('rotation')
    if not r or not r.get('angle'): return None
    ax = AXIS_INDEX[r['axis']]
    m = _rot(r['axis'], r['angle'])
    o = r.get('origin', [8, 8, 8])
    k = 1 / math.cos(math.radians(r['angle'])) if r.get('rescale') else 1.0

    def f(p):
        d = [p[i] - o[i] for i in range(3)]
        d = _mul(m, d)
        d = [d[i] * (1 if i == ax else k) for i in range(3)]
        return tuple(d[i] + o[i] for i in range(3))
    return f


def face_quad(e, name):
    """The 4 corners (element space, before rotation) and outward normal of a face."""
    f, t = e['from'], e['to']
    ax, side = AXES[name]
    u, v = [a for a in range(3) if a != ax]
    w = t[ax] if side else f[ax]
    pts = []
    for a, b in ((f[u], f[v]), (t[u], f[v]), (t[u], t[v]), (f[u], t[v])):
        p = [0, 0, 0]
        p[ax], p[u], p[v] = w, a, b
        pts.append(tuple(p))
    n = [0, 0, 0]
    n[ax] = 1 if side else -1
    return pts, tuple(n)


def world_faces(elements, xf=IDENTITY, tag=None):
    """Every face as (tag, element index, face name, corners, normal) in block space."""
    out = []
    for i, e in enumerate(elements):
        ef = _element_xf(e)
        r = e.get('rotation')
        em = _rot(r['axis'], r['angle']) if r and r.get('angle') else IDENTITY
        for name in e.get('faces', {}):
            pts, n = face_quad(e, name)
            if ef: pts = [ef(p) for p in pts]
            n = _mul(em, n)
            if xf is not IDENTITY:
                pts = [tuple(c + 8 for c in _mul(xf, [p[0] - 8, p[1] - 8, p[2] - 8])) for p in pts]
                n = _mul(xf, n)
            out.append((tag, i, name, pts, n))
    return out


def _basis(n):
    a = (1, 0, 0) if abs(n[0]) < 0.9 else (0, 1, 0)
    u = (n[1] * a[2] - n[2] * a[1], n[2] * a[0] - n[0] * a[2], n[0] * a[1] - n[1] * a[0])
    l = math.sqrt(sum(c * c for c in u))
    u = tuple(c / l for c in u)
    v = (n[1] * u[2] - n[2] * u[1], n[2] * u[0] - n[0] * u[2], n[0] * u[1] - n[1] * u[0])
    return u, v


def _area2(poly):
    return abs(sum(poly[i][0] * poly[i - 1][1] - poly[i - 1][0] * poly[i][1] for i in range(len(poly)))) / 2


def _ccw(poly):
    s = sum(poly[i][0] * poly[i - 1][1] - poly[i - 1][0] * poly[i][1] for i in range(len(poly)))
    return poly if s < 0 else poly[::-1]


def _clip(subject, clip):
    """Sutherland-Hodgman intersection of two convex polygons (both counter-clockwise)."""
    out = subject
    for i in range(len(clip)):
        a, b = clip[i - 1], clip[i]
        inp, out = out, []
        if not inp: break

        def inside(p):
            return (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]) >= -1e-9

        def cross(p, q):
            dx1, dy1 = q[0] - p[0], q[1] - p[1]
            dx2, dy2 = b[0] - a[0], b[1] - a[1]
            den = dx1 * dy2 - dy1 * dx2
            if abs(den) < 1e-12: return q
            tt = ((a[0] - p[0]) * dy2 - (a[1] - p[1]) * dx2) / den
            return (p[0] + tt * dx1, p[1] + tt * dy1)
        for j in range(len(inp)):
            p, q = inp[j - 1], inp[j]
            if inside(q):
                if not inside(p): out.append(cross(p, q))
                out.append(q)
            elif inside(p):
                out.append(cross(p, q))
    return out


def overlap(fa, fb):
    """Area two coplanar faces share (in model pixels squared)."""
    u, v = _basis(fa[4])
    pa = _ccw([(sum(p[k] * u[k] for k in range(3)), sum(p[k] * v[k] for k in range(3))) for p in fa[3]])
    pb = _ccw([(sum(p[k] * u[k] for k in range(3)), sum(p[k] * v[k] for k in range(3))) for p in fb[3]])
    inter = _clip(pa, pb)
    return _area2(inter) if len(inter) >= 3 else 0.0


def face_area(f):
    u, v = _basis(f[4])
    return _area2([(sum(p[k] * u[k] for k in range(3)), sum(p[k] * v[k] for k in range(3))) for p in f[3]])


MIN_OVERLAP = 0.001  # px^2; slivers smaller than this are float noise along shared edges


def fighting_pairs(faces, same_tag_only=False):
    """Pairs of faces that are coplanar, face the same way and overlap."""
    buckets = {}
    for f in faces:
        n = f[4]
        if abs(sum(c * c for c in n) - 1) > 1e-3: continue
        d = sum(n[k] * f[3][0][k] for k in range(3))
        key = (round(n[0], 3), round(n[1], 3), round(n[2], 3), round(d, 3))
        buckets.setdefault(key, []).append(f)
    out = []
    for group in buckets.values():
        for i in range(len(group)):
            for j in range(i + 1, len(group)):
                a, b = group[i], group[j]
                if (a[0], a[1]) == (b[0], b[1]): continue
                if same_tag_only and a[0] != b[0]: continue
                if overlap(a, b) > MIN_OVERLAP:
                    out.append((a, b))
    return out


def fights(elements):
    """Pairs of faces that fight in one model: [(a, b)], each (tag, index, face, corners, normal)."""
    return fighting_pairs(world_faces(elements))


# ---- fixing ---------------------------------------------------------------------------------

def _default_uv(name, f, t):
    """Minecraft's uv for a face with none given (BlockElement.uvsByFace)."""
    if name == 'down': return [f[0], 16 - t[2], t[0], 16 - f[2]]
    if name == 'up': return [f[0], f[2], t[0], t[2]]
    if name == 'north': return [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]]
    if name == 'south': return [f[0], 16 - t[1], t[0], 16 - f[1]]
    if name == 'west': return [f[2], 16 - t[1], t[2], 16 - f[1]]
    return [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]]  # east


def _fit(a, b):
    """Slides (and if need be shrinks) a uv span onto 0..16, as gen_backrooms.fit does."""
    lo, hi = min(a, b), max(a, b)
    if hi - lo > 16: lo, hi = 0, 16
    if lo < 0: lo, hi = 0, hi - lo
    if hi > 16: lo, hi = lo - (hi - 16), 16
    return (lo, hi) if a <= b else (hi, lo)


def pin_uvs(e):
    """Writes out every default uv of an element (fitted onto the texture) so resizing it keeps them."""
    for name, d in e.get('faces', {}).items():
        if 'uv' in d: continue
        uv = _default_uv(name, e['from'], e['to'])
        u0, u1 = _fit(uv[0], uv[2])
        v0, v1 = _fit(uv[1], uv[3])
        d['uv'] = [round(u0, 3), round(v0, 3), round(u1, 3), round(v1, 3)]


def nudge(e, name, eps=EPS, model=True):
    """Pushes one face of an element out by eps. model: a Minecraft model element (uvs pinned, kept in -16..32)."""
    lo, hi = (-16, 32) if model else (-1e9, 1e9)
    if model: pin_uvs(e)
    ax, side = AXES[name]
    if side: e['to'][ax] = round(min(hi, e['to'][ax] + eps), 3)
    else: e['from'][ax] = round(max(lo, e['from'][ax] - eps), 3)


def _order(pairs):
    """For every cluster of faces fighting on one plane, how many steps out each face goes: the biggest
    face (the body) stays, the rest stack out above it smallest-last, so the smallest detail is on top
    and no two of them share a plane again. Keys are (tag, element index, face)."""
    parent = {}

    def find(k):
        while parent.setdefault(k, k) != k: k = parent[k]
        return k
    faces = {}
    for a, b in pairs:
        ka, kb = (a[0], a[1], a[2]), (b[0], b[1], b[2])
        faces[ka], faces[kb] = a, b
        parent[find(ka)] = find(kb)
    groups = {}
    for k in faces: groups.setdefault(find(k), []).append(k)
    steps = {}
    for keys in groups.values():
        keys.sort(key=lambda k: (-face_area(faces[k]), k[1]))
        for r, k in enumerate(keys):
            if r: steps[k] = r
    return steps


def resolve(elements, eps=EPS, model=True):
    """Nudges faces apart until nothing fights (in place); returns how many faces moved."""
    moved = 0
    for _ in range(32):
        pairs = fights(elements)
        if not pairs: break
        for (tag, i, name), r in _order(pairs).items():
            nudge(elements[i], name, eps * r, model)
            moved += 1
    return moved


def tidy(model):
    """resolve() for a whole model dict (or anything else, passed through); generators call it on the way out."""
    if isinstance(model, dict) and model.get('elements'): resolve(model['elements'])
    return model


# ---- files ----------------------------------------------------------------------------------

def _model_path(ref):
    ns, _, path = ref.partition(':') if ':' in ref else ('minecraft', '', ref)
    if ns != 'relicforge': return None
    return f'{ROOT}/models/{path}.json'


def _write(path, model, text):
    indent = 2 if text.startswith('{\n  "') else (None if '\n' not in text.strip() else 1)
    with open(path, 'w') as f: f.write(json.dumps(model, indent=indent) + '\n')


class Models:
    """Loads relicforge models (with parent elements) once, and writes back the ones that changed."""
    def __init__(self):
        self.cache, self.text, self.dirty = {}, {}, set()

    def file_of(self, ref):
        """The file that actually holds a model's elements (itself or the parent it inherits them from)."""
        seen = set()
        path = _model_path(ref)
        while path and path not in seen and os.path.exists(path):
            seen.add(path)
            m = self.load(path)
            if m.get('elements'): return path
            parent = m.get('parent')
            path = _model_path(parent) if parent else None
        return None

    def load(self, path):
        if path not in self.cache:
            with open(path) as f: self.text[path] = f.read()
            self.cache[path] = json.loads(self.text[path])
        return self.cache[path]

    def save(self):
        for p in sorted(self.dirty): _write(p, self.cache[p], self.text[p])
        return sorted(self.dirty)


def _values(v):
    return set(str(v).lower().split('|'))


def _clauses(when):
    """A multipart 'when' as a list of alternative {prop: allowed values} (an OR of ANDs)."""
    if when is None: return [{}]
    if 'OR' in when:
        return [c for w in when['OR'] for c in _clauses(w)]
    if 'AND' in when:
        out = [{}]
        for w in when['AND']:
            nxt = []
            for a in out:
                for b in _clauses(w):
                    m = dict(a)
                    ok = True
                    for k, s in b.items():
                        m[k] = m[k] & s if k in m else s
                        if not m[k]: ok = False
                    if ok: nxt.append(m)
            out = nxt
        return out
    return [{k: _values(v) for k, v in when.items()}]


def can_coexist(w1, w2):
    for a in _clauses(w1):
        for b in _clauses(w2):
            if all(a[k] & b[k] for k in a.keys() & b.keys()): return True
    return False


def _applies(part):
    a = part['apply']
    return a if isinstance(a, list) else [a]


def multipart_fights(state, models):
    """Faces of different parts of a multipart blockstate that can show at once and fight:
    [(a, b)] with tags (model file, part index)."""
    parts = state.get('multipart', [])
    faces = []
    for pi, part in enumerate(parts):
        for ap in _applies(part)[:1]:  # weighted alternatives share a slot; the first stands for all
            path = models.file_of(ap['model'])
            if not path: continue
            xf = state_rot(ap.get('x', 0), ap.get('y', 0))
            for f in world_faces(models.load(path)['elements'], xf, (path, pi)):
                faces.append(f)
    out = []
    for a, b in fighting_pairs(faces):
        if a[0][1] == b[0][1]: continue  # same part: the model's own check covers it
        if a[0][0] == b[0][0] and a[1] == b[1] and a[2] == b[2]: continue  # one model placed twice
        if not can_coexist(parts[a[0][1]].get('when'), parts[b[0][1]].get('when')): continue
        out.append((a, b))
    return out


FACSIMILE = 'src/main/resources/data/relicforge/relicforge/facsimile'


def bone_elements(bone):
    """A Facsimile bone's cubes as elements (sharing their from/to lists, so a nudge lands on the cube). They
    draw all six faces, in the bone's own frame; cubes on different bones move apart and are not compared."""
    return [{'from': c['from'], 'to': c['to'], 'faces': {k: {} for k in AXES}} for c in bone.get('cubes', [])]


def tidy_part(part):
    """resolve() for every bone of a Facsimile part (BodyPart json); gen_facsimile calls it on the way out.
    Cubes take their uvs from the Facsimile atlas by size, so nothing is pinned."""
    moved = 0
    for bone in part.get('bones', []):
        moved += resolve(bone_elements(bone), model=False)
    return moved


def model_files():
    return sorted(glob.glob(f'{ROOT}/models/**/*.json', recursive=True))


def multipart_files():
    out = []
    for p in sorted(glob.glob(f'{ROOT}/blockstates/*.json')):
        with open(p) as f:
            if '"multipart"' in f.read(): out.append(p)
    return out


def audit(fix=False, paths=None):
    """Checks (and with fix=True repairs) models and multipart blockstates. Returns [(file, message)]."""
    models = Models()
    found = []
    for p in paths or model_files():
        m = models.load(p)
        els = m.get('elements')
        if not els: continue
        pairs = fights(els)
        if not pairs: continue
        for a, b in pairs:
            found.append((p, f'elements {a[1]} and {b[1]} fight on their {a[2]} face'))
        if fix and resolve(els): models.dirty.add(p)
    if paths is None:
        for s in multipart_files():
            with open(s) as f: state = json.load(f)
            pairs = multipart_fights(state, models)
            for a, b in pairs:
                found.append((s, f'{a[0][0]} element {a[1]} {a[2]} and {b[0][0]} element {b[1]} {b[2]}'))
            for _ in range(4 if fix else 0):
                if not pairs: break
                for ((path, _part), i, name), r in _order(pairs).items():
                    nudge(models.load(path)['elements'][i], name, EPS * r)
                    models.dirty.add(path)
                pairs = multipart_fights(state, models)
        for p in sorted(glob.glob(f'{FACSIMILE}/**/*.json', recursive=True)):
            with open(p) as f: text = f.read()
            part = json.loads(text)
            for bone in part.get('bones', []):
                for a, b in fights(bone_elements(bone)):
                    found.append((p, f'bone {bone.get("name")} cubes {a[1]} and {b[1]} fight on their {a[2]} face'))
            if fix and tidy_part(part): _write(p, part, text)
    if fix: models.save()
    return found


def fix_file(path):
    """Fixes one model file in place; returns how many faces moved."""
    models = Models()
    els = models.load(path).get('elements')
    if not els: return 0
    n = resolve(els)
    if n:
        models.dirty.add(path)
        models.save()
    return n


if __name__ == '__main__':
    args = sys.argv[1:]
    check = '--check' in args
    args = [a for a in args if a != '--check']
    found = audit(fix=not check, paths=args or None)
    files = sorted({f for f, _ in found})
    for f in files:
        print(f'{f}: {sum(1 for g, _ in found if g == f)} fighting face pairs')
    print(f'{len(found)} fighting face pairs in {len(files)} files' + ('' if check else ' (fixed)'))
    if check and found: sys.exit(1)
