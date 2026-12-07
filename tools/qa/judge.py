#!/usr/bin/env python3
"""Visual QA layer 6: the judge. A model looks at a Relicforge asset beside its vanilla reference and its siblings,
with the numbers, the rubric (qa/rubric.md) and past calls (qa/verdicts.jsonl), and says keep, fix or look.
Advisory only: it never fails a build.

    python3 tools/qa/judge.py calibrate [N]        # blind re-judge N past plan 09 calls (as they looked then); agreement
    python3 tools/qa/judge.py changed BASE HEAD    # judge block textures changed between two commits
    python3 tools/qa/judge.py texture REL...       # judge named textures (paths under textures/block)
    python3 tools/qa/judge.py sweep [FAMILY]       # family coherence: one sheet per family, outliers named
    options: --vanilla DIR (vanilla assets/minecraft/textures/block; default /tmp/van/...), --out DIR,
             --record (append the judge's calls to the ledger), --dry (build dossiers, call nothing)

Needs ANTHROPIC_API_KEY (or `ant auth login`) unless --dry. Model claude-opus-5-5, effort low, structured output.
Each call is one composite image (~1-2k tokens) plus the cached rubric: about $0.01-0.03 a texture.
"""
import base64, io, json, os, random, re, subprocess, sys
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools'))
from texture_check import measure  # noqa: E402
import tiling_check  # noqa: E402

BLOCK = ROOT / 'src/main/resources/assets/relicforge/textures/block'
LEDGER = ROOT / 'qa/verdicts.jsonl'
RUBRIC = ROOT / 'qa/rubric.md'
MODEL = 'claude-opus-5-5'

# Where a texture's name says what it is made of, the vanilla textures it should sit beside (plan 09 triage table).
CAT = [('wood', r'door|casing|leaf|walnut|oak|wood|desk|shelf|board_frame|records|cabinet|table|bin|pigeon|plank',
        'oak_planks spruce_planks dark_oak_planks birch_planks jungle_planks mangrove_planks'),
       ('fabric', r'carpet|velvet|seat|cover|chair|tufted|garment|thread|strap|float|cloth|wool',
        'red_wool blue_wool green_wool black_wool white_wool gray_wool brown_wool orange_wool'),
       ('light', r'bulb|lamp|glow|lens|lit|shade_on|visor|screen|core',
        'glowstone sea_lantern shroomlight redstone_lamp_on ochre_froglight pearlescent_froglight'),
       ('glass', r'glass|jewel', 'glass tinted_glass'),
       ('metal', r'steel|pipe|valve|chrome|tyre|housing|paint|gantry|joint|brass|bronze|switch|bar|rail|rotor|gauge|'
                 r'battery|plate|rebar|kiosk|handrail|hazard|band|shell|bracket|catwalk|bell|rod|buoy|vent|iron|anvil',
        'iron_block netherite_block copper_block gold_block anvil polished_basalt_side waxed_oxidized_copper'),
       ('stone', r'floor|concrete|ledge|wall|stone|ceiling|soot|ash|brick|spall|tile|well_bed|masonry',
        'stone smooth_stone polished_andesite calcite deepslate_tiles tuff smooth_sandstone quartz_block bricks'),
       ('other', r'.', 'white_concrete gray_concrete light_gray_concrete white_terracotta terracotta brown_terracotta '
                       'red_concrete blue_concrete green_concrete black_concrete')]

SCHEMA = {
    'type': 'object',
    'properties': {
        'verdict': {'type': 'string', 'enum': ['keep', 'fix', 'look']},
        'fault': {'type': 'string', 'description': 'The named fault for fix or look (rubric wording); empty for keep.'},
        'reference': {'type': 'string', 'description': 'The vanilla texture to paint toward, for fix; else empty.'},
        'confidence': {'type': 'number'},
        'why': {'type': 'string', 'description': 'One or two sentences a pixel artist can act on.'},
    },
    'required': ['verdict', 'fault', 'reference', 'confidence', 'why'],
    'additionalProperties': False,
}
SWEEP_SCHEMA = {
    'type': 'object',
    'properties': {
        'coherent': {'type': 'boolean'},
        'outliers': {'type': 'array', 'items': {'type': 'object', 'properties': {
            'texture': {'type': 'string'}, 'fault': {'type': 'string'}}, 'required': ['texture', 'fault'],
            'additionalProperties': False}},
        'why': {'type': 'string'},
    },
    'required': ['coherent', 'outliers', 'why'],
    'additionalProperties': False,
}


def ledger():
    return [json.loads(l) for l in LEDGER.read_text().splitlines() if l.strip()]


def git_image(commit, rel):
    """The texture as it was at a commit (None if it did not exist)."""
    try:
        data = subprocess.check_output(['git', 'show', f'{commit}:src/main/resources/assets/relicforge/textures/block/{rel}'],
                                       cwd=ROOT, stderr=subprocess.DEVNULL)
    except subprocess.CalledProcessError:
        return None
    return Image.open(io.BytesIO(data)).convert('RGBA').crop((0, 0, 16, 16))


def mean(im):
    px = list(im.convert('RGB').getdata())
    return [sum(c[i] for c in px) / len(px) for i in range(3)]


def reference(rel, im, vanilla, past=None):
    if past and past.get('reference'):
        name = past['reference'].split('/')[-1]
        if (vanilla / f'{name}.png').exists():
            return name
    stem = Path(rel).stem
    m = mean(im)
    for cat, rx, refs in CAT:
        if re.search(rx, stem):
            cands = [r for r in refs.split() if (vanilla / f'{r}.png').exists()]
            if cands:
                return min(cands, key=lambda r: sum((a - b) ** 2 for a, b in
                                                    zip(mean(Image.open(vanilla / f'{r}.png').crop((0, 0, 16, 16))), m)))
    return None


def tile(im, n, scale):
    out = Image.new('RGBA', (16 * n, 16 * n))
    for x in range(n):
        for y in range(n):
            out.paste(im, (16 * x, 16 * y))
    return out.resize((16 * n * scale, 16 * n * scale), Image.NEAREST)


def siblings(rel, n=8):
    """Textures beside it in its folder with the longest shared name prefix: its family as a player sees it."""
    here = BLOCK / rel
    stem = Path(rel).stem
    pool = [p for p in here.parent.glob('*.png') if p != here and measure(p)]
    pool.sort(key=lambda p: (-len(os.path.commonprefix([p.stem, stem])), p.stem))
    return pool[:n]


def dossier(rel, im, vanilla, past=None):
    """One picture: the texture at 8x, tiled 3 x 3, its vanilla reference the same two ways, and its siblings."""
    ref = reference(rel, im, vanilla, past)
    W = 128 + 8 + 192 + 24 + 128 + 8 + 192
    sib = siblings(rel)
    H = 18 + 192 + 22 + (68 if sib else 0)
    sheet = Image.new('RGB', (W, H), (40, 40, 44))
    d = ImageDraw.Draw(sheet)
    d.text((2, 2), f'relicforge {rel}', fill=(240, 220, 160))
    sheet.paste(im.resize((128, 128), Image.NEAREST), (0, 18))
    sheet.paste(tile(im, 3, 4), (136, 18))
    if ref:
        v = Image.open(vanilla / f'{ref}.png').convert('RGBA').crop((0, 0, 16, 16))
        x = 136 + 192 + 24
        d.text((x, 2), f'vanilla {ref}', fill=(160, 220, 240))
        sheet.paste(v.resize((128, 128), Image.NEAREST), (x, 18))
        sheet.paste(tile(v, 3, 4), (x + 136, 18))
    if sib:
        y = 18 + 192 + 22
        d.text((2, y - 14), 'siblings: ' + ' '.join(p.stem for p in sib), fill=(200, 200, 200))
        for i, p in enumerate(sib):
            sheet.paste(Image.open(p).convert('RGBA').crop((0, 0, 16, 16)).resize((64, 64), Image.NEAREST), (i * 68, y))
    buf = io.BytesIO()
    sheet.save(buf, 'PNG')
    return buf.getvalue(), ref


def numbers(im):
    tmp = io.BytesIO()
    im.save(tmp, 'PNG')
    tmp.seek(0)
    m = measure(tmp)
    tmp.seek(0)
    try:
        t = tiling_check.measure(tmp)
    except Exception:
        t = None
    return m, t


def examples(exclude, k=6, seed=7):
    """A few past calls with reasons, both verdicts, as text (the judge's anchors)."""
    rows = [r for r in ledger() if r.get('kind') == 'block_texture' and r['asset'] != exclude]
    rnd = random.Random(seed)
    fix = rnd.sample([r for r in rows if r['verdict'] == 'fix'], k // 2)
    keep = rnd.sample([r for r in rows if r['verdict'] == 'keep'], k - k // 2)
    return '\n'.join(f"- {r['asset']} ({r.get('family', '')}): {r['verdict']}: {r['reason']}" for r in fix + keep)


def client():
    import anthropic
    return anthropic.Anthropic()


def system_blocks():
    text = ('You judge 16 px Minecraft block textures for the Relicforge mod against vanilla 1.20.1, which is the '
            'benchmark. Follow the rubric exactly. Look at the picture first: the texture at 8x and tiled 3 x 3, '
            'its vanilla reference the same two ways, and its siblings. The numbers help but do not decide. '
            'When unsure, keep, or say look; a false fix costs a repaint. Never ask for fewer colours.\n\n'
            + RUBRIC.read_text())
    return [{'type': 'text', 'text': text, 'cache_control': {'type': 'ephemeral'}}]


def ask(cl, png, prompt, schema):
    resp = cl.messages.create(
        model=MODEL, max_tokens=4000, system=system_blocks(),
        output_config={'effort': 'low', 'format': {'type': 'json_schema', 'schema': schema}},
        messages=[{'role': 'user', 'content': [
            {'type': 'image', 'source': {'type': 'base64', 'media_type': 'image/png',
                                         'data': base64.standard_b64encode(png).decode()}},
            {'type': 'text', 'text': prompt}]}])
    if resp.stop_reason == 'refusal':
        return None
    return json.loads(next(b.text for b in resp.content if b.type == 'text'))


def judge(cl, rel, im, vanilla, history=(), past=None, dry=False):
    png, ref = dossier(rel, im, vanilla, past)
    m, t = numbers(im)
    prompt = (f'Texture: relicforge:block/{rel[:-4]}. Vanilla reference shown: {ref or "none found"}.\n'
              f'Numbers (vanilla middle 80%: rng 18-142, nb 4.4-32, big 0-0.46, flat 0.16-0.49): {m}.\n'
              f'Tiling (vanilla p97: seam_x 2.83, seam_y 2.90, drift 0.22): {t}.\n'
              + (('Earlier calls on this texture:\n' + '\n'.join(f"- {h['verdict']}: {h['reason']}" for h in history) + '\n')
                 if history else '')
              + 'Past calls on other textures, for calibration:\n' + examples(f'relicforge:block/{rel[:-4]}') + '\n'
              'Your verdict on this texture.')
    if dry:
        return {'verdict': 'dry', 'fault': '', 'reference': ref or '', 'confidence': 0, 'why': f'{len(png)} byte dossier'}, png
    return ask(cl, png, prompt, SCHEMA), png


def triage_image(r):
    """How a ledger entry's texture looked when the call was made: before the repaint for fixes."""
    rel = r['asset'].split('relicforge:block/')[1] + '.png'
    commit = {'plan09-phaseA': '38797db72^', 'plan09-phaseB': 'e8851d27b^'}.get(r['source'], 'e8851d27b')
    return rel, git_image(commit, rel)


def calibrate(cl, vanilla, out, n, dry):
    rows = [r for r in ledger() if r.get('kind') == 'block_texture' and r.get('source', '').startswith('plan09')]
    rnd = random.Random(2026)
    fixes = [r for r in rows if r['verdict'] == 'fix']
    keeps = [r for r in rows if r['verdict'] == 'keep']
    pick = rnd.sample(fixes, min(len(fixes), n // 2)) + rnd.sample(keeps, n - min(len(fixes), n // 2))
    res, conf = [], {}
    for r in pick:
        rel, im = triage_image(r)
        if im is None:
            continue
        call, png = judge(cl, rel, im, vanilla, dry=dry)
        if call is None:
            continue
        (out / 'dossiers').mkdir(parents=True, exist_ok=True)
        (out / 'dossiers' / (rel.replace('/', '__'))).write_bytes(png)
        said = 'fix' if call['verdict'] in ('fix', 'look') else 'keep'
        conf[(r['verdict'], said)] = conf.get((r['verdict'], said), 0) + 1
        res.append({'asset': r['asset'], 'ledger': r['verdict'], 'ledger_reason': r['reason'], 'judge': call})
        print(f"{r['verdict']:5} -> {call['verdict']:5} {rel}: {call['why'][:100]}", flush=True)
    agree = sum(v for (a, b), v in conf.items() if a == b)
    total = sum(conf.values()) or 1
    md = [f'# Judge calibration on {total} plan 09 calls', '',
          f'Agreement {agree}/{total} = {agree / total:.0%} (look counts as fix). Target 80%.', '',
          '| ledger \\ judge | keep | fix or look |', '| --- | --- | --- |']
    for a in ('keep', 'fix'):
        md.append(f"| {a} | {conf.get((a, 'keep'), 0)} | {conf.get((a, 'fix'), 0)} |")
    md += ['', '## Disagreements', '']
    md += [f"- {x['asset']}: ledger {x['ledger']} ({x['ledger_reason']}); judge {x['judge']['verdict']}: {x['judge']['why']}"
           for x in res if (x['judge']['verdict'] == 'keep') != (x['ledger'] == 'keep')]
    (out / 'calibration.md').write_text('\n'.join(md) + '\n')
    (out / 'calibration.json').write_text(json.dumps(res, indent=1))
    print('\n'.join(md[:8]))


def judge_list(cl, rels, vanilla, out, record, dry):
    hist = {}
    for r in ledger():
        hist.setdefault(r['asset'], []).append(r)
    lines = ['# Judge on changed textures', '']
    for rel in rels:
        p = BLOCK / rel
        if not p.exists() or not measure(p):
            continue
        im = Image.open(p).convert('RGBA').crop((0, 0, 16, 16))
        asset = f'relicforge:block/{rel[:-4]}'
        call, png = judge(cl, rel, im, vanilla, hist.get(asset, ()), (hist.get(asset) or [None])[-1], dry)
        if call is None:
            continue
        (out / 'dossiers').mkdir(parents=True, exist_ok=True)
        (out / 'dossiers' / rel.replace('/', '__')).write_bytes(png)
        lines.append(f"- **{call['verdict']}** {asset} ({call['confidence']:.1f}): {call['fault'] or ''} {call['why']}"
                     + (f" Reference: {call['reference']}." if call['reference'] else ''))
        if record and not dry:
            with LEDGER.open('a') as f:
                f.write(json.dumps({'asset': asset, 'kind': 'block_texture', 'verdict': call['verdict'],
                                    'reason': (call['fault'] + ': ' if call['fault'] else '') + call['why'],
                                    'reference': ('minecraft:block/' + call['reference']) if call['reference'] else None,
                                    'source': 'judge', 'decided_by': f'judge ({MODEL}), not reviewed',
                                    'date': __import__('datetime').date.today().isoformat(),
                                    'confidence': call['confidence']}) + '\n')
    text = '\n'.join(lines) + '\n'
    (out / 'judge.md').write_text(text)
    if os.environ.get('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'], 'a') as f:
            f.write(text)
    print(text)


def sweep(cl, vanilla, out, only, dry):
    fams = {}
    for r in ledger():
        if r.get('kind') == 'block_texture' and r.get('family'):
            fams.setdefault(r['family'], set()).add(r['asset'].split('relicforge:block/')[1] + '.png')
    lines = ['# Family coherence sweep', '']
    for fam, rels in sorted(fams.items()):
        if only and fam != only:
            continue
        rels = sorted(r for r in rels if (BLOCK / r).exists())
        cols = 12
        rows = (len(rels) + cols - 1) // cols
        sheet = Image.new('RGB', (cols * 80, rows * 92), (40, 40, 44))
        d = ImageDraw.Draw(sheet)
        for i, rel in enumerate(rels):
            x, y = (i % cols) * 80, (i // cols) * 92
            sheet.paste(Image.open(BLOCK / rel).convert('RGBA').crop((0, 0, 16, 16)).resize((64, 64), Image.NEAREST), (x + 8, y + 4))
            d.text((x + 2, y + 72), Path(rel).stem[:13], fill=(220, 220, 220))
        buf = io.BytesIO()
        sheet.save(buf, 'PNG')
        (out / 'families').mkdir(parents=True, exist_ok=True)
        (out / 'families' / (re.sub(r'\W+', '_', fam) + '.png')).write_bytes(buf.getvalue())
        if dry:
            continue
        call = ask(cl, buf.getvalue(), f'Family "{fam}": {len(rels)} textures, names under each. Judge the family\'s '
                                        'coherence (rubric, family section) and name the outliers.', SWEEP_SCHEMA)
        if call:
            lines.append(f"## {fam}: {'coherent' if call['coherent'] else 'outliers'}\n{call['why']}\n"
                         + '\n'.join(f"- {o['texture']}: {o['fault']}" for o in call['outliers']) + '\n')
    (out / 'sweep.md').write_text('\n'.join(lines) + '\n')
    print('\n'.join(lines))


def main(a):
    opts = {'--vanilla': '/tmp/van/assets/minecraft/textures/block', '--out': 'qa-judge'}
    flags = {f for f in ('--record', '--dry') if f in a}
    a = [x for x in a if x not in flags]
    for k in list(opts):
        if k in a:
            i = a.index(k)
            opts[k] = a[i + 1]
            del a[i:i + 2]
    if not a:
        print(__doc__)
        return 2
    vanilla, out, dry = Path(opts['--vanilla']), Path(opts['--out']), '--dry' in flags
    out.mkdir(parents=True, exist_ok=True)
    cl = None if dry else client()
    if a[0] == 'calibrate':
        calibrate(cl, vanilla, out, int(a[1]) if len(a) > 1 else 60, dry)
    elif a[0] == 'changed':
        names = subprocess.check_output(['git', 'diff', '--name-only', '--diff-filter=AM', a[1], a[2], '--',
                                         'src/main/resources/assets/relicforge/textures/block'], cwd=ROOT, text=True).split()
        rels = [n.split('textures/block/')[1] for n in names if n.endswith('.png')]
        judge_list(cl, rels, vanilla, out, '--record' in flags, dry)
    elif a[0] == 'texture':
        judge_list(cl, a[1:], vanilla, out, '--record' in flags, dry)
    elif a[0] == 'sweep':
        sweep(cl, vanilla, out, a[1] if len(a) > 1 else None, dry)
    else:
        print(__doc__)
        return 2
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
