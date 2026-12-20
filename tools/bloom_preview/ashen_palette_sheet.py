#!/usr/bin/env python3
"""Ashen mould palette before/after (Jams 2026-12-20): a block wall wearing the ashen film (levels thin to thick across
it, the film field read at each block's place as client/bloom/FilmModel does) and Bloomed from the real bake, close and
at their on-screen size at 4 and 16 blocks.
  ashen_palette_sheet.py list.json out.png before_film_dir before_atlas vanilla_block_dir"""
import importlib.util
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..'))
_spec = importlib.util.spec_from_file_location('bake_real', os.path.join(HERE, '..', 'bake_preview', 'real.py'))
RL = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(RL)
R = RL.R
import preview_shapes as P  # noqa: E402
import json  # noqa: E402

FILM = 'src/main/resources/assets/relicforge/textures/block/bloom/film_field'
BW, BH, S = 8, 5, 8   # wall blocks, texel scale


def wall(film_dir, vanilla):
    bases = ['white_concrete', 'smooth_stone', 'stone_bricks', 'bricks']
    tex = {b: Image.open(os.path.join(vanilla, b + '.png')).convert('RGBA') for b in bases}
    levels = [Image.open(os.path.join(film_dir, f'ashen_{i}.png')).convert('RGBA') for i in range(6)]
    im = Image.new('RGBA', (BW * 16, BH * 16))
    for by in range(BH):
        base = tex[bases[by % len(bases)] if by < 4 else 'white_concrete']
        for bx in range(BW):
            im.paste(base, (bx * 16, by * 16))
            lv = levels[min(5, bx * 6 // BW)]
            u, v = (bx * 16) % 256, (by * 16 + 64) % 256
            im.alpha_composite(lv.crop((u, v, u + 16, v + 16)), (bx * 16, by * 16))
    return im.resize((BW * 16 * S // 2, BH * 16 * S // 2), Image.NEAREST)


def bodies(js):
    out = []
    for b in js:
        big = R.panel(b, -25, 6, size=(330, 390)).convert('RGB')
        strip = Image.new('RGB', (150, 390), RL.SKY)
        d = ImageDraw.Draw(strip)
        y = 10
        for dist in (4, 16):
            sm = RL.shrink(R.panel(b, -25, 6, size=(400, 470)), b['h'], dist)
            if sm.size[1] > 250:
                s = 250 / sm.size[1]
                sm = sm.resize((int(sm.size[0] * s), 250), Image.BOX)
            strip.paste(sm, (10, y))
            d.text((10 + sm.size[0] + 4, y), '%d b' % dist, fill=(0, 0, 0))
            y += sm.size[1] + 14
        t = Image.new('RGB', (480, 390))
        t.paste(big, (0, 0))
        t.paste(strip, (330, 0))
        out.append(t)
    return out


def column(film_dir, js, vanilla, label):
    w = wall(film_dir, vanilla).convert('RGB')
    bs = bodies(js)
    width = max(w.size[0], sum(b.size[0] for b in bs))
    col = Image.new('RGB', (width, 30 + w.size[1] + 10 + bs[0].size[1]), RL.BG)
    ImageDraw.Draw(col).text((8, 8), label, fill=(240, 230, 170))
    col.paste(w, (0, 30))
    x = 0
    for b in bs:
        col.paste(b, (x, 40 + w.size[1]))
        x += b.size[0]
    return col


def main():
    js = json.load(open(sys.argv[1]))
    out, before_film, before_atlas, vanilla = sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5]
    after_atlas = P.ATLAS
    P.ATLAS = Image.open(before_atlas).convert('RGBA')
    a = column(before_film, js, vanilla, 'BEFORE: ashen mould (pale)')
    P.ATLAS = after_atlas
    b = column(FILM, js, vanilla, 'AFTER: soot / charcoal, ash grey highlights, ember specks')
    sheet = Image.new('RGB', (a.size[0] + b.size[0] + 12, max(a.size[1], b.size[1])), (0, 0, 0))
    sheet.paste(a, (0, 0))
    sheet.paste(b, (a.size[0] + 12, 0))
    sheet.save(out)
    print(out)


if __name__ == '__main__':
    main()
