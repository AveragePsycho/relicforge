#!/usr/bin/env python3
"""Offline stills of the Pool Rooms' Lifeguard (rf282, Backrooms bosses step 2): the boss put together from its real
parts (the design's revised look: grown into its lifeguard chair, a drain-grate face, the whistle, lane ropes) from two
sides, then each Pool Rooms part on its own. Drawn the way tools/fixture_preview.py draws the Custodian (its helpers).
Run from the repo root after tools/gen_facsimile.py:

    python3 tools/lifeguard_preview.py [out.png]        (default tools/preview/pool_rooms_boss.png)
"""
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import fixture_preview as F  # noqa: E402
import preview_shapes as P  # noqa: E402
from preview_shapes import T, R  # noqa: E402

BG = (24, 44, 52)


def body(scene, plan_id='hunched', torso_id='slender', arms=('gaunt', 'gaunt'), head_id='drain_face', legs='lifeguard_chair',
         fixtures=(('chest', 'rescue_float'), ('side_l', 'lane_ropes'), ('side_r', 'lane_ropes'), ('back', 'tile_hide'),
                   ('nape', 'pool_light_eyes')), crown=None, skin='skin_drowned_flesh'):
    """A body as BodyAssembly puts it together (torso leant by the plan, limbs and head turned back upright)."""
    plan = P.load('plan', plan_id)['plan']
    pitch = plan['pitch']
    torso = P.load('torso', torso_id)
    tb = F.bones_of(torso)
    tf = F.chain(lambda b: T(*b['pivot']) @ R(b['rot'][0] - pitch, b['rot'][1], b['rot'][2]), tb)
    index = {b['name']: i for i, b in enumerate(tb)}
    F.draw_bones(scene, tf, tb, skin)
    for pair, kind, pids in (('shoulder', 'arm', arms), ('hip', 'leg', (legs, legs))):
        limb = plan['limbs'][pair]
        counter = pitch if limb.get('upright') else 0
        lr = limb.get('rot', [0, 0, 0])
        for side, pid in zip((-1, 1), pids):
            s = torso['sockets'][pair + '_l']
            pos, srot = list(s['pos']), list(s['rot'])
            if side > 0:
                pos[0], srot[1], srot[2] = -pos[0], -srot[1], -srot[2]
            turn = (srot[0] + counter + lr[0], srot[1] - side * lr[1], srot[2] - side * lr[2])
            bones = F.bones_of(P.load(kind, pid), side > 0)
            base = tf[index[s['bone']]]
            fr = F.chain(lambda b: base @ T(pos[0] + b['pivot'][0], pos[1] + b['pivot'][1], pos[2] + b['pivot'][2])
                         @ R(b['rot'][0] + turn[0], b['rot'][1] + turn[1], b['rot'][2] + turn[2]), bones)
            F.draw_bones(scene, fr, bones, skin)
    head = P.load('head', head_id)
    hb = F.bones_of(head)
    neck = torso['sockets']['neck']
    nbase = tf[index[neck['bone']]]
    hf = F.chain(lambda b: nbase @ T(*[neck['pos'][k] + b['pivot'][k] for k in range(3)])
                 @ R(b['rot'][0] + neck['rot'][0] + pitch, b['rot'][1] + neck['rot'][1], b['rot'][2] + neck['rot'][2]), hb)
    F.draw_bones(scene, hf, hb, skin)
    for socket, pid in fixtures:
        F.put_on(scene, tf, index, torso, socket, 'fixture', pid, skin)
    if crown:
        F.put_on(scene, hf, {b['name']: i for i, b in enumerate(hb)}, head, 'crown', 'fixture', crown, skin)


def springboard(scene):
    body(scene, plan_id='upright', torso_id='bloated', arms=('gaunt', 'grasping'), head_id='springboard_jaw', legs='human',
         fixtures=(('back', 'high_board'), ('chest', 'lounger_cage'), ('side_r', 'gills'), ('side_l', 'lane_ropes')), crown='pool_light_eyes',
         skin='skin_waterlogged')


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(P.OUT, 'pool_rooms_boss.png')
    os.makedirs(os.path.dirname(out) or '.', exist_ok=True)
    big = (420, 520)
    panels = [F.panel(body, 'The Lifeguard', size=big, yaw=-35, bg=BG),
              F.panel(body, 'from behind, below', size=big, yaw=150, pitch=-15, bg=BG),
              F.panel(springboard, 'another roll: springboard jaw', size=big, yaw=-50, bg=BG)]
    parts = (('leg', 'lifeguard_chair'), ('head', 'drain_face'), ('head', 'springboard_jaw'), ('fixture', 'tile_hide'),
             ('fixture', 'high_board'), ('fixture', 'lounger_cage'), ('fixture', 'rescue_float'), ('fixture', 'lane_ropes'),
             ('fixture', 'gills'), ('fixture', 'pool_light_eyes'))
    for slot, pid in parts:
        panels.append(F.panel(F.part_alone(slot, pid), pid, size=(252, 240), yaw=-35 if slot != 'fixture' else (200 if pid == 'pool_light_eyes' else 25), bg=BG))
    sheet = Image.new('RGBA', (1260, 520 + 240 * 2), (12, 18, 22, 255))
    for i in range(3):
        sheet.paste(panels[i], (i * 420, 0))
    for i, p in enumerate(panels[3:]):
        sheet.paste(p, ((i % 5) * 252, 520 + (i // 5) * 240))
    sheet.save(out)
    print('wrote', out)


if __name__ == '__main__':
    main()
