#!/usr/bin/env python3
"""Before and after sheets for a texture repaint (plan 09). Run from the repo root.

  python3 tools/texture_sheet.py textures <before dir> <after dir> <label> out.png
      every PNG in <after dir> beside the same file in <before dir>: large, and tiled 3 x 3, with its colour count.
  python3 tools/texture_sheet.py vanilla <before dir> <after dir> <vanilla block dir> <label> out.png
      plan 09 rev 2: before | now | the material's vanilla reference (REFS below), each large and tiled, with the four
      tone measures (tools/texture_check.py) under each.
  python3 tools/texture_sheet.py stations out.png [title]
      the workshop and kiln stations rendered with today's textures (tools/workshop_preview.py, needs VANILLA).
"""
import os, sys
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

BG, INK, MUTED, HEAD = (24, 24, 28), (226, 222, 214), (150, 146, 140), (232, 199, 122)


def colours(im):
    im = im.convert('RGBA')
    return len({im.getpixel((x, y)) for x in range(im.width) for y in range(im.height) if im.getpixel((x, y))[3] > 0})


def tiled(im, n=3):
    t = Image.new('RGBA', (16 * n, 16 * n))
    for a in range(n):
        for b in range(n):
            t.paste(im, (a * 16, b * 16))
    return t


def texture_sheet(before, after, label, out, cols=3):
    names = sorted(f for f in os.listdir(after) if f.endswith('.png'))
    sc, tile = 6, 2
    cell_w = 16 * sc + 6 + 48 * tile
    pair_w = 2 * cell_w + 28
    row_h = 16 * sc + 34
    rows = (len(names) + cols - 1) // cols
    W, H = cols * pair_w + 20, 40 + rows * row_h
    sheet = Image.new('RGB', (W, H), BG)
    d = ImageDraw.Draw(sheet)
    d.text((10, 10), f'{label}: before (left of each pair) and after (right), 6x and tiled 3 x 3', fill=HEAD)
    for i, n in enumerate(names):
        x0 = 10 + (i % cols) * pair_w
        y0 = 34 + (i // cols) * row_h
        d.text((x0, y0), n[:-4], fill=INK)
        for k, folder in enumerate((before, after)):
            p = os.path.join(folder, n)
            if not os.path.exists(p):
                continue
            im = Image.open(p).convert('RGBA')
            frame = im.crop((0, 0, 16, 16))
            x = x0 + k * (cell_w + 10)
            y = y0 + 14
            sheet.paste((70, 70, 76), (x, y, x + 16 * sc, y + 16 * sc))
            big = frame.resize((16 * sc, 16 * sc), Image.NEAREST)
            sheet.paste(big, (x, y), big)
            t = tiled(frame).resize((48 * tile, 48 * tile), Image.NEAREST)
            sheet.paste((70, 70, 76), (x + 16 * sc + 6, y, x + 16 * sc + 6 + 48 * tile, y + 48 * tile))
            sheet.paste(t, (x + 16 * sc + 6, y), t)
            d.text((x + 16 * sc + 8, y + 48 * tile + 2), f'{colours(im)} col', fill=MUTED)
    sheet.save(out)
    return out


# The vanilla reference each workshop and kiln texture is judged beside (plan 09 rev 2's material table).
REFS = {
    'iron': 'anvil', 'iron_plate': 'iron_block', 'iron_tempered': 'anvil', 'iron_resonant': 'anvil', 'band': 'anvil',
    'band_tempered': 'anvil', 'band_resonant': 'anvil', 'trim': 'iron_block', 'trim_tempered': 'iron_block',
    'trim_resonant': 'netherite_block', 'anvil': 'anvil', 'anvil_face': 'anvil_top', 'anvil_tempered': 'iron_block',
    'anvil_resonant': 'netherite_block', 'anvil_face_tempered': 'iron_block', 'anvil_face_resonant': 'netherite_block',
    'door': 'iron_door_bottom', 'door_tempered': 'iron_door_bottom', 'door_resonant': 'iron_door_bottom',
    'forge_door': 'iron_door_bottom', 'forge_door_tempered': 'iron_door_bottom', 'forge_door_resonant': 'iron_door_bottom',
    'grate': 'iron_bars', 'brass': 'copper_block', 'copper': 'copper_block', 'strap_tempered': 'iron_block',
    'strap_resonant': 'gold_block', 'brick': 'bricks', 'brick_alt': 'bricks', 'brick_top': 'nether_bricks',
    'stone': 'stone_bricks', 'stone_dark': 'deepslate_bricks', 'mouth': 'furnace_front', 'glow': 'magma',
    'embers': 'magma', 'coal': 'coal_block', 'fire': 'fire_0', 'flame': 'fire_0', 'soul_band': 'soul_fire_0',
    'planks': 'spruce_planks', 'log_side': 'spruce_log', 'log_top': 'spruce_log_top', 'leather': 'brown_wool',
    'glass': 'glass', 'water': 'water_still', 'ink': 'black_concrete_powder', 'paper': 'birch_planks',
    'pages': 'bookshelf', 'book_red': 'red_wool', 'book_blue': 'blue_wool', 'book_green': 'green_wool',
    'sack': 'hay_block_side', 'cork': 'mushroom_stem', 'candle': 'white_candle', 'candle_top': 'white_wool',
    'wax': 'red_concrete_powder', 'brew': 'amethyst_block', 'amethyst': 'amethyst_block', 'marble': 'calcite',
    'powder': 'white_concrete_powder', 'rune_plate': 'purpur_block', 'planish': 'iron_block',
    'inlay_tempered': 'iron_block', 'inlay_resonant': 'netherite_block', 'plaque_tempered': 'iron_block',
    'plaque_resonant': 'netherite_block', 'chip_tempered': 'diamond_block', 'chip_resonant': 'amethyst_block',
    # phase B (lab equipment, conjured blocks, Backrooms provisions)
    'lab_alloy_dark': 'netherite_block', 'lab_amber': 'shroomlight', 'lab_glow': 'sea_lantern', 'lab_belt': 'black_wool',
    'lab_jar_0': 'glass', 'lab_jar_1': 'glass', 'lab_jar_2': 'glass', 'lab_jar_3': 'glass',
    'masonry_force': 'quartz_bricks', 'cap_black': 'black_concrete', 'cap_blue': 'blue_concrete', 'chrome': 'iron_block',
    'honey': 'honey_block_side', 'mint': 'white_concrete_powder', 'kraft_dark': 'stripped_oak_log',
    'tin_dark': 'iron_block', 'carton_inside': 'birch_planks',
}


def vanilla_sheet(before, after, van, label, out, only=None, refs=None):
    """refs: {name: vanilla reference} over REFS. With `only` holding paths ('nether_end/steel'), they are read
    under `before` and `after` as given."""
    from texture_check import measure
    refs = dict(REFS, **(refs or {}))
    if only and any('/' in n for n in only):
        names = sorted(n + '.png' for n in only)
    else:
        names = sorted(f for f in os.listdir(after) if f.endswith('.png') and (only is None or f[:-4] in only))
    sc, tile = 6, 2
    cell = 16 * sc + 6 + 48 * tile
    row_h = 16 * sc + 44
    W, H = 3 * (cell + 14) + 190, 40 + len(names) * row_h
    sheet = Image.new('RGB', (W, H), BG)
    d = ImageDraw.Draw(sheet)
    d.text((10, 10), f'{label}: before | now | vanilla reference. rng tonal range, nb neighbour step, '
                     f'big hard edges, flat dead-flat share', fill=HEAD)
    for i, n in enumerate(names):
        y = 34 + i * row_h
        ref = refs.get(n[:-4])
        d.text((10, y + 30), n[:-4], fill=INK)
        same = os.path.exists(os.path.join(before, n)) and \
            open(os.path.join(before, n), 'rb').read() == open(os.path.join(after, n), 'rb').read()
        d.text((10, y + 46), 'kept' if same else 'repainted', fill=MUTED if same else HEAD)
        for k, p in enumerate((os.path.join(before, n), os.path.join(after, n),
                               os.path.join(van, ref + '.png') if ref else None)):
            if not p or not os.path.exists(p):
                continue
            im = Image.open(p).convert('RGBA')
            frame = im.crop((0, 0, 16, 16))
            x = 190 + k * (cell + 14)
            sheet.paste((70, 70, 76), (x, y, x + 16 * sc, y + 16 * sc))
            big = frame.resize((16 * sc, 16 * sc), Image.NEAREST)
            sheet.paste(big, (x, y), big)
            t = tiled(frame).resize((48 * tile, 48 * tile), Image.NEAREST)
            sheet.paste((70, 70, 76), (x + 16 * sc + 6, y, x + cell, y + 48 * tile))
            sheet.paste(t, (x + 16 * sc + 6, y), t)
            m = measure(p)
            txt = (f"rng {m['rng']:.0f} nb {m['nb']:.1f} big {m['big']:.2f} flat {m['flat']:.2f}" if m else 'see-through')
            d.text((x, y + 16 * sc + 3), (ref + ': ' if k == 2 else '') + txt, fill=MUTED)
    sheet.save(out)
    return out


def triage_sheet(items, van, title, out):
    """Plan 09's per-phase triage: each texture (first frame, large and tiled) beside its vanilla reference, the four
    tone measures under each, and the proposed call (keep / fix) with its reason. items: (label, path, ref, call, why)."""
    from texture_check import measure
    sc, tile = 6, 2
    cell = 16 * sc + 6 + 48 * tile
    row_h = 16 * sc + 30
    W, H = 2 * (cell + 14) + 520, 40 + len(items) * row_h
    sheet = Image.new('RGB', (W, H), BG)
    d = ImageDraw.Draw(sheet)
    d.text((10, 10), title, fill=HEAD)
    for i, (label, path, ref, call, why) in enumerate(items):
        y = 34 + i * row_h
        for k, p in enumerate((path, os.path.join(van, ref + '.png') if ref else None)):
            if not p or not os.path.exists(p):
                continue
            im = Image.open(p).convert('RGBA')
            frame = im.crop((0, 0, 16, 16))
            x = 10 + k * (cell + 14)
            sheet.paste((70, 70, 76), (x, y, x + 16 * sc, y + 16 * sc))
            big = frame.resize((16 * sc, 16 * sc), Image.NEAREST)
            sheet.paste(big, (x, y), big)
            t = tiled(frame).resize((48 * tile, 48 * tile), Image.NEAREST)
            sheet.paste((70, 70, 76), (x + 16 * sc + 6, y, x + cell, y + 48 * tile))
            sheet.paste(t, (x + 16 * sc + 6, y), t)
            m = measure(p)
            txt = (f"rng {m['rng']:.0f} nb {m['nb']:.1f} big {m['big']:.2f} flat {m['flat']:.2f}" if m else 'see-through')
            d.text((x, y + 16 * sc + 3), (('vanilla ' + ref + ': ') if k else '') + txt, fill=MUTED)
        x = 10 + 2 * (cell + 14)
        d.text((x, y + 4), label, fill=INK)
        d.text((x, y + 22), call.upper(), fill=HEAD if call == 'fix' else MUTED)
        words, line, ly = why.split(), '', y + 40
        for w in words:
            if len(line) + len(w) > 70:
                d.text((x, ly), line, fill=INK); ly += 14; line = ''
            line += w + ' '
        d.text((x, ly), line, fill=INK)
    sheet.save(out)
    return out


STATIONS = [
    ('forge_anvil', {}), ('quench_trough', {}), ('bellows_furnace', {}), ('soul_font', {}), ('grindstone_mill', {}),
    ('armourers_stand', {}), ('balance_beam', {}), ('lathe', {}), ('stitching_frame', {}), ('fitters_bench', {}),
    ('jewellers_bench', {}), ('wire_bench', {}), ('inlay_bench', {}), ('pattern_bench', {}), ('forge_shelf', {}),
    ('hammer_rack', {}), ('anvil_bed', {}), ('planishing_floor', {}), ('axle_frame', {}), ('beam_span', {}),
    ('font_rim', {}), ('kiln_bellows', {}), ('forge_brazier', {}), ('slack_tub', {}), ('anvil_horn', {}),
    ('annealing_furnace', {}),
    ('relic_forge', dict(tier='crude')), ('relic_forge', dict(tier='tempered')), ('relic_forge', dict(tier='resonant')),
    ('forge_anvil', dict(tier='tempered')), ('forge_anvil', dict(tier='resonant')),
    ('kiln_tank', dict(fill='3', lava='true', north='false', south='false', east='false', west='false', up='false', down='false')), ('kiln_drain', {}), ('casting_table', {}), ('casting_basin', {}),
    ('faucet', {}), ('forge_chimney', {}),
    ('kiln_duct', dict(north='true', south='true', east='false', west='false', up='false', down='false')),
    ('athanor', {}), ('mortar', {}), ('crucible', {}), ('alembic', {}), ('sealing_bench', {}), ('resonance_altar', {}),
]


def station_sheet(out, title='stations'):
    from workshop_preview import Scene, sheet
    cells = []
    for name, props in STATIONS:
        props = dict({'facing': 'north'}, **props)
        label = name + ('' if props.get('tier', 'crude') == 'crude' else ' ' + props['tier'])
        try:
            sc = Scene().put((0, 0, 0), 'relicforge:' + name, **props)
            cells.append(sc.render(size=(170, 170), px=96, yaw=210, label=label))
        except Exception as e:  # a missing model shows as a labelled blank, never stops the sheet
            im = Image.new('RGB', (170, 170), BG)
            ImageDraw.Draw(im).text((6, 6), f'{label}\n{type(e).__name__}', fill=INK)
            cells.append(im)
    sheet(cells, 8, out)
    im = Image.open(out)
    top = Image.new('RGB', (im.width, im.height + 26), BG)
    top.paste(im, (0, 26))
    ImageDraw.Draw(top).text((8, 8), title, fill=HEAD)
    top.save(out)
    return out


if __name__ == '__main__':
    if sys.argv[1] == 'textures':
        print(texture_sheet(*sys.argv[2:6]))
    elif sys.argv[1] == 'vanilla':
        print(vanilla_sheet(*sys.argv[2:7]))
    elif sys.argv[1] == 'stations':
        print(station_sheet(sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else 'stations'))
