#!/usr/bin/env python3
"""Offline stills of the Library's Archivist (rf291, Backrooms bosses step 4): the boss put together from its real parts
(Jams's revised look: stooped on ladder legs, a bookcase for a body with two catalogue drawers pulled out as mouths, the
banker's-lamp head with its finger to its lips, a ruff of pages, an open book in the other hand) from two sides, its
other two crowns (the ladders alone, the card catalogue), then each Library part on its own. Drawn the way
tools/night_manager_preview.py draws the Night Manager. Run from the repo root after tools/gen_facsimile.py:

    python3 tools/archivist_preview.py [out.png]        (default tools/preview/library_boss.png)
"""
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import fixture_preview as F  # noqa: E402
import lifeguard_preview as L  # noqa: E402
import preview_shapes as P  # noqa: E402

BG = (30, 34, 26)


def bookcase(scene):
    L.body(scene, plan_id='hunched', torso_id='slender', arms=('gaunt', 'gaunt'), head_id='lamp_head', legs='ladder_legs',
           fixtures=(('chest', 'bookcase_torso'), ('nape', 'page_ruff'), ('side_r', 'open_book'), ('back', 'fallen_shelves')),
           skin='skin_waxy')


def ladders(scene):
    L.body(scene, plan_id='hunched', torso_id='emaciated', arms=('gaunt', 'grasping'), head_id='lamp_head', legs='ladder_legs',
           fixtures=(('nape', 'page_ruff'), ('side_r', 'open_book'), ('back', 'reading_lamps'), ('side_l', 'date_stamp')),
           skin='skin_ashen')


def catalogue(scene):
    L.body(scene, plan_id='upright', torso_id='slender', arms=('gaunt', 'gaunt'), head_id='lamp_head', legs='tiptoe',
           fixtures=(('chest', 'card_catalogue'), ('nape', 'page_ruff'), ('side_l', 'open_book'), ('back', 'reading_lamps')),
           skin='skin_waxy')


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(P.OUT, 'library_boss.png')
    os.makedirs(os.path.dirname(out) or '.', exist_ok=True)
    big = (420, 560)
    panels = [F.panel(bookcase, 'The Archivist', size=big, yaw=-30, bg=BG),
              F.panel(bookcase, 'from behind', size=big, yaw=150, pitch=5, bg=BG),
              F.panel(ladders, 'crown: the ladders', size=big, yaw=-55, bg=BG),
              F.panel(catalogue, 'crown: the card catalogue', size=big, yaw=-40, bg=BG)]
    parts = (('fixture', 'bookcase_torso'), ('leg', 'ladder_legs'), ('head', 'lamp_head'), ('fixture', 'page_ruff'),
             ('fixture', 'open_book'), ('fixture', 'card_catalogue'), ('fixture', 'fallen_shelves'), ('fixture', 'reading_lamps'),
             ('fixture', 'date_stamp'))
    small = []
    for slot, pid in parts:
        yaw = -35 if slot != 'fixture' else 25
        if pid in ('bookcase_torso', 'card_catalogue'):
            yaw = 200
        small.append(F.panel(F.part_alone(slot, pid), pid, size=(336, 260), yaw=yaw, bg=BG))
    sheet = Image.new('RGBA', (1680, 560 + 260 * 2), (16, 18, 14, 255))
    for i in range(4):
        sheet.paste(panels[i], (i * 420, 0))
    for i, p in enumerate(small):
        sheet.paste(p, ((i % 5) * 336, 560 + (i // 5) * 260))
    sheet.save(out)
    print('wrote', out)


if __name__ == '__main__':
    main()
