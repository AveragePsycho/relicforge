#!/usr/bin/env python3
"""Offline stills of the Hotel's Night Manager (rf289, Backrooms bosses step 3): the boss put together from its real
parts (the design's look: tall and thin on a long neck, a guest door for a chest with the lit room in miniature behind
it, wall sconces on brass arms, key fobs, the dumbwaiter head) from two sides, its other two crowns (the luggage cart,
the sconces), then each Hotel part on its own. Drawn the way tools/lifeguard_preview.py draws the Lifeguard. Run from
the repo root after tools/gen_facsimile.py:

    python3 tools/night_manager_preview.py [out.png]        (default tools/preview/hotel_boss.png)
"""
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import fixture_preview as F  # noqa: E402
import lifeguard_preview as L  # noqa: E402
import preview_shapes as P  # noqa: E402

BG = (46, 22, 26)


def door_chest(scene):
    L.body(scene, plan_id='upright', torso_id='long_spine', arms=('gaunt', 'gaunt'), head_id='dumbwaiter_head', legs='human',
           fixtures=(('chest', 'door_chest'), ('nape', 'brass_sconces'), ('side_l', 'key_fobs'), ('side_r', 'service_bell')),
           skin='skin_waxy')


def cart(scene):
    L.body(scene, plan_id='hunched', torso_id='slender', arms=('gaunt', 'grasping'), head_id='dumbwaiter_head', legs='luggage_cart',
           fixtures=(('back', 'cart_frame'), ('chest', 'dnd_card'), ('nape', 'brass_sconces'), ('side_l', 'key_fobs')),
           skin='skin_mannequin')


def sconces(scene):
    L.body(scene, plan_id='upright', torso_id='emaciated', arms=('gaunt', 'gaunt'), head_id='slack_jaw', legs='tiptoe',
           fixtures=(('nape', 'brass_sconces'), ('back', 'guest_doors'), ('chest', 'dnd_card'), ('side_r', 'key_fobs')),
           crown='service_bell', skin='skin_ashen')


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(P.OUT, 'hotel_boss.png')
    os.makedirs(os.path.dirname(out) or '.', exist_ok=True)
    big = (420, 560)
    panels = [F.panel(door_chest, 'The Night Manager', size=big, yaw=-30, bg=BG),
              F.panel(door_chest, 'from behind', size=big, yaw=150, pitch=5, bg=BG),
              F.panel(cart, 'crown: the luggage cart', size=big, yaw=-55, bg=BG),
              F.panel(sconces, 'crown: the sconces', size=big, yaw=-40, bg=BG)]
    parts = (('fixture', 'door_chest'), ('fixture', 'brass_sconces'), ('leg', 'luggage_cart'), ('fixture', 'cart_frame'),
             ('head', 'dumbwaiter_head'), ('fixture', 'key_fobs'), ('fixture', 'dnd_card'), ('fixture', 'service_bell'),
             ('fixture', 'guest_doors'))
    small = []
    for slot, pid in parts:
        yaw = -35 if slot != 'fixture' else 25
        if pid in ('door_chest', 'dnd_card'):
            yaw = 200
        small.append(F.panel(F.part_alone(slot, pid), pid, size=(336, 260), yaw=yaw, bg=BG))
    sheet = Image.new('RGBA', (1680, 560 + 260 * 2), (20, 12, 14, 255))
    for i in range(4):
        sheet.paste(panels[i], (i * 420, 0))
    for i, p in enumerate(small):
        sheet.paste(p, ((i % 5) * 336, 560 + (i // 5) * 260))
    sheet.save(out)
    print('wrote', out)


if __name__ == '__main__':
    main()
