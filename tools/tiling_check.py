#!/usr/bin/env python3
"""Does a block texture repeat visibly when it covers a wall? (visual QA layer 1, 2026-12-07)

A texture placed over many blocks shows its 16 px period when the tile has a seam at its edge, when one half is
brighter than the other (bands or a checker across the wall), or when a few small spots stand out of a calm field (a
"flaw" that repeats on every block). Four measures on luminance, taken on the first 16 x 16 frame of every fully opaque
block texture:

  seam_x  step across the left/right wrap edge, against the 90th percentile of the 15 interior column lines
  seam_y  the same for the top/bottom wrap edge
  drift   brightness difference between the halves (left/right or top/bottom), over the tonal range
  spot    the four strongest pixels against their eight neighbours, over the tile's median neighbour step

Only FIELD textures count: those on 4 or more faces of a full-cube element of some block (walls, floors, building
blocks), found by walking every blockstate's models. TilingTest fails a field texture with seam_x, seam_y or drift
past vanilla's 97th percentile (BAND), unless src/test/resources/tiling_allowlist.txt lists it with a reason (a
texture meant to join others, e.g. wallpaper rows). spot is reported, never enforced: whether a spot is a feature or a
flaw is for the eye (the sheet) and the judge.

  python3 tools/tiling_check.py                      report the field textures, worst first
  python3 tools/tiling_check.py sheet out.png [N]     the N worst (default 24) tiled 6 x 6 beside vanilla stone and dirt
  python3 tools/tiling_check.py --write-allowlist     add today's offenders to the allow-list (keeps existing reasons)
  python3 tools/tiling_check.py --usage               the field textures and the blocks that use them
"""
import json, os, statistics as st, sys
from PIL import Image, ImageDraw

A = 'src/main/resources/assets/relicforge'
BLOCK = A + '/textures/block'
ALLOW = 'src/test/resources/tiling_allowlist.txt'
# Vanilla 1.20.1's 97th percentile over its opaque 16 px block textures (measured 2026-12-07; median in the comment).
BAND = {'seam_x': 2.83, 'seam_y': 2.90, 'drift': 0.22, 'spot': 27.8}   # medians 0.61, 0.72, 0.05, 3.2
ENFORCED = ('seam_x', 'seam_y', 'drift')


def lum(path):
    im = Image.open(path).convert('RGBA')
    if im.size[0] != 16 or im.size[1] % 16:
        return None
    px = im.crop((0, 0, 16, 16)).load()
    if any(px[x, y][3] < 255 for x in range(16) for y in range(16)):
        return None
    return [[0.299 * px[x, y][0] + 0.587 * px[x, y][1] + 0.114 * px[x, y][2] for x in range(16)] for y in range(16)]


def measure(path):
    L = lum(path)
    if L is None:
        return None
    col = [st.mean(abs(L[y][x] - L[y][(x + 1) % 16]) for y in range(16)) for x in range(16)]
    row = [st.mean(abs(L[y][x] - L[(y + 1) % 16][x]) for x in range(16)) for y in range(16)]

    def seam(lines):
        return lines[15] / (sorted(lines[:15])[12] + 1.0)

    flat = sorted(v for r in L for v in r)
    rng = flat[-13] - flat[12] + 1
    lr = abs(st.mean(L[y][x] for y in range(16) for x in range(8)) - st.mean(L[y][x] for y in range(16) for x in range(8, 16)))
    tb = abs(st.mean(L[y][x] for y in range(8) for x in range(16)) - st.mean(L[y][x] for y in range(8, 16) for x in range(16)))
    nb = st.median(abs(L[y][x] - L[y][(x + 1) % 16]) for y in range(16) for x in range(16)) + 2
    dev = sorted((abs(L[y][x] - st.mean(L[(y + dy) % 16][(x + dx) % 16] for dy in (-1, 0, 1) for dx in (-1, 0, 1) if dy or dx))
                  for y in range(16) for x in range(16)), reverse=True)
    return {'seam_x': round(seam(col), 2), 'seam_y': round(seam(row), 2), 'drift': round(max(lr, tb) / rng, 3),
            'spot': round(st.mean(dev[:4]) / nb, 1)}


def faults(m):
    return [f'{k} {m[k]} over {BAND[k]}' for k in ENFORCED if m[k] > BAND[k]]


# ---- usage map ---------------------------------------------------------------------------------------------------
# Vanilla's full-cube parents, face -> texture variable (their models are not in the repo).
FACES = ('down', 'up', 'north', 'south', 'west', 'east')
CUBES = {
    'block/cube_all': dict.fromkeys(FACES, '#all'),
    'block/cube': {f: '#' + f for f in FACES},
    'block/cube_column': {'down': '#end', 'up': '#end', 'north': '#side', 'south': '#side', 'west': '#side', 'east': '#side'},
    'block/cube_bottom_top': {'down': '#bottom', 'up': '#top', 'north': '#side', 'south': '#side', 'west': '#side', 'east': '#side'},
    'block/orientable': {'down': '#top', 'up': '#top', 'north': '#front', 'south': '#side', 'west': '#side', 'east': '#side'},
}


def _model(ref):
    ns, p = ref.split(':', 1) if ':' in ref else ('minecraft', ref)
    if ns == 'minecraft' and p in CUBES:
        return {'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16],
                              'faces': {f: {'texture': v} for f, v in CUBES[p].items()}}]}
    f = f'{A}/models/{p}.json'
    return json.load(open(f)) if ns == 'relicforge' and os.path.exists(f) else None


def _chain(ref, tex, depth=0):
    m = _model(ref)
    if m is None or depth > 16:
        return None
    els = None
    if 'parent' in m and 'builtin/' not in m['parent']:
        els = _chain(m['parent'], tex, depth + 1)
    tex.update(m.get('textures', {}))
    return m.get('elements', els)


def _resolve(tex, v):
    for _ in range(16):
        if not v.startswith('#'):
            return v
        v = tex.get(v[1:], '#?')
    return v


def usage():
    """{texture path under textures/block: [blocks]} for every field texture."""
    out = {}
    for f in sorted(os.listdir(A + '/blockstates')):
        s = json.load(open(f'{A}/blockstates/{f}'))
        refs = []
        for v in s.get('variants', {}).values():
            refs += [x['model'] for x in (v if isinstance(v, list) else [v])]
        for part in s.get('multipart', []):
            a = part['apply']
            refs += [x['model'] for x in (a if isinstance(a, list) else [a])]
        for r in sorted(set(refs)):
            tex = {}
            for e in _chain(r, tex) or []:
                if e['from'] != [0, 0, 0] or e['to'] != [16, 16, 16]:
                    continue
                count = {}
                for d in e.get('faces', {}).values():
                    t = _resolve(tex, d['texture'])
                    count[t] = count.get(t, 0) + 1
                for t, n in count.items():
                    if n >= 4 and t.startswith('relicforge:block/'):
                        out.setdefault(t[len('relicforge:block/'):], set()).add(f[:-5])
    return {k: sorted(v) for k, v in sorted(out.items())}


def rows():
    out = []
    for rel, blocks in usage().items():
        p = f'{BLOCK}/{rel}.png'
        m = measure(p) if os.path.exists(p) else None
        if m:
            out.append((rel, m, blocks))
    return out


def score(m):
    return max(m[k] / BAND[k] for k in BAND)


def allowlist():
    if not os.path.exists(ALLOW):
        return {}
    out = {}
    for line in open(ALLOW):
        line = line.strip()
        if line and not line.startswith('#'):
            name, _, why = line.partition('#')
            out[name.strip()] = why.strip()
    return out


def write_allowlist():
    old = allowlist()
    bad = {rel: old.get(rel, 'untriaged 2026-12-07') for rel, m, _ in rows() if faults(m)}
    with open(ALLOW, 'w') as f:
        f.write('# Field block textures (on 4+ faces of a full cube) whose seam or drift is past vanilla\'s 97th percentile\n'
                '# (tools/tiling_check.py). Each line: texture  # why it may stay, e.g. "joins: wallpaper rows" for a texture\n'
                '# meant to meet the ones above and below it. TilingTest fails an unlisted offender and a listed texture that\n'
                '# now passes. Only shrinks: an "untriaged" line is waiting for a look at its sheet.\n')
        for rel in sorted(bad):
            f.write(f'{rel}  # {bad[rel]}\n')
    print(f'{len(bad)} textures in {ALLOW}')


def sheet(out, n=24):
    """The n worst field textures tiled 6 x 6 (3x), with vanilla stone and dirt first for scale."""
    van = os.environ.get('VANILLA_BLOCK')  # optional: a folder of vanilla block textures
    items = [(f'{van}/{v}.png', 'vanilla ' + v, None) for v in ('stone', 'dirt')] if van else []
    ranked = sorted(rows(), key=lambda r: -score(r[1]))[:n]
    items += [(f'{BLOCK}/{rel}.png', rel, m) for rel, m, _ in ranked]
    N, S, cols, pad = 6, 3, 6, 30
    T = 16 * N * S
    img = Image.new('RGB', (cols * (T + 10) + 10, ((len(items) + cols - 1) // cols) * (T + pad + 8) + 8), (28, 30, 34))
    d = ImageDraw.Draw(img)
    for i, (p, label, m) in enumerate(items):
        t = Image.open(p).convert('RGB').crop((0, 0, 16, 16)).resize((16 * S, 16 * S), Image.NEAREST)
        x0, y0 = 10 + (i % cols) * (T + 10), 8 + (i // cols) * (T + pad + 8)
        for a in range(N):
            for b in range(N):
                img.paste(t, (x0 + a * 16 * S, y0 + b * 16 * S))
        d.text((x0, y0 + T + 3), label[-34:], fill=(235, 235, 235))
        if m:
            d.text((x0, y0 + T + 16), f"sx {m['seam_x']} sy {m['seam_y']} dr {m['drift']} sp {m['spot']}",
                   fill=(255, 190, 110) if faults(m) else (200, 200, 200))
    img.save(out)
    print(out, img.size)


if __name__ == '__main__':
    a = sys.argv[1:]
    if '--write-allowlist' in a:
        write_allowlist()
    elif '--usage' in a:
        for k, v in usage().items():
            print(k, ' '.join(v))
    elif a and a[0] == 'sheet':
        sheet(a[1], int(a[2]) if len(a) > 2 else 24)
    else:
        rs = sorted(rows(), key=lambda r: -score(r[1]))
        for rel, m, blocks in rs:
            print(f"{'FAIL' if faults(m) else '  ok'}  sx {m['seam_x']:5.2f} sy {m['seam_y']:5.2f} dr {m['drift']:5.3f} "
                  f"sp {m['spot']:5.1f}  {rel}  ({len(blocks)} blocks)")
        print(f'\n{len(rs)} field textures; {sum(1 for _, m, _ in rs if faults(m))} past vanilla\'s seam or drift band')
