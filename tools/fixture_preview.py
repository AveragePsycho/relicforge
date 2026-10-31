#!/usr/bin/env python3
"""Offline stills of a level's fixture parts (the Backrooms bosses): each Lobby part from its JSON on its own, and the
Custodian put together from them (hunched, a slender torso, gaunt and grasping arms), drawn as the client draws them:
atlas faces from the Facsimile atlas, block-textured faces from the real block textures (a texel to a pixel, tiled every
16, or the whole texture on a fitted face; glowing faces brightened). Run from the repo root after tools/gen_facsimile.py:

    python3 tools/fixture_preview.py [out.png]           (default tools/preview/fixture_parts.png)
    python3 tools/fixture_preview.py parkade [out.png]   the Attendant's parts (default tools/preview/parkade_boss.png)
    python3 tools/fixture_preview.py mall [out.png]      rf289: the Floorwalker (default tools/preview/mall_boss.png)
    python3 tools/fixture_preview.py school [out.png]    rf291: the Principal (default tools/preview/school_boss.png)

The put-together body follows core.facsimile.BodyAssembly's rules (torso leant by the plan's pitch, limbs and head
turned back upright, growths and fixtures in their sockets' frames); stretch is left at 1 and nothing is animated.
"""
import math
import os
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import preview_shapes as P  # noqa: E402
from preview_shapes import T, S, R  # noqa: E402

BLOCK = 'src/main/resources/assets/relicforge/textures/block'
_tex = {}


def block_texture(tid):
    """A block texture by id (relicforge:block/name): its first 16 by 16 frame."""
    ns, path = tid.split(':', 1)
    name = path.split('/', 1)[1]
    if ns == 'minecraft':   # plan 3: vanilla textures, unzipped by tools/research_preview/render.sh
        name = 'minecraft/' + name
    if name not in _tex:
        src = f'build/research_preview/vanilla/assets/minecraft/textures/block/{name[10:]}.png' if ns == 'minecraft' else f'{BLOCK}/{name}.png'
        im = Image.open(src).convert('RGBA')
        _tex[name] = im.crop((0, 0, im.size[0], im.size[0]))
    return _tex[name]


def faces_of(v):
    return set(P.FACE_CORNERS) if v is True else set(v or ())


def mirrored(cubes):
    sw = lambda k: 'west' if k == 'east' else 'east' if k == 'west' else k
    out = []
    for c in cubes:
        m = dict(c)
        m['from'] = [-c['to'][0], c['from'][1], c['from'][2]]
        m['to'] = [-c['from'][0], c['to'][1], c['to'][2]]
        m['faces'] = {sw(k): v for k, v in c.get('faces', {}).items()}
        m['tex_faces'] = {sw(k): v for k, v in c.get('tex_faces', {}).items()}
        for key in ('fit', 'glow'):
            if key in c:
                m[key] = sorted(sw(f) for f in faces_of(c[key]))
        out.append(m)
    return out


def draw_cube(scene, m, cube, skin, tint, salt):
    """FacsimileModel's two passes: atlas faces (P.draw_cube, without the block-textured ones), then block faces."""
    tex_faces = cube.get('tex_faces', {})
    tex = cube.get('tex')
    if not tex and not tex_faces:
        P.draw_cube(scene, m, cube, 1.0, skin, tint, salt)
        return
    fit, glow = faces_of(cube.get('fit')), faces_of(cube.get('glow'))
    (x0, y0, z0), (x1, y1, z1) = cube['from'], cube['to']
    dims = {'north': (x1 - x0, y1 - y0), 'south': (x1 - x0, y1 - y0), 'west': (z1 - z0, y1 - y0),
            'east': (z1 - z0, y1 - y0), 'up': (x1 - x0, z1 - z0), 'down': (x1 - x0, z1 - z0)}
    for face, corners in P.FACE_CORNERS.items():
        t = tex_faces.get(face, tex)
        tl, tr, bl = [np.array(m @ np.array([*p, 1.0]))[:3] for p in corners(x0, y0, z0, x1, y1, z1)]
        normal = np.cross(bl - tl, tr - tl)
        if t is None:
            # An atlas face on a textured cube: its own material.
            one = {'from': cube['from'], 'to': cube['to'], 'mat': cube.get('faces', {}).get(face, cube['mat'])}
            sub = P.Scene()
            P.draw_cube(sub, m, one, 1.0, skin, tint, salt)
            scene.quads += [q for q in sub.quads if np.allclose(q[2] / (np.linalg.norm(q[2]) or 1), normal / (np.linalg.norm(normal) or 1))]
            continue
        im = block_texture(t)
        n = im.size[0]
        w, h = dims[face]
        whole = face in fit
        cols = n if whole else max(1, round(abs(w)))
        rows = n if whole else max(1, round(abs(h)))
        du, dv = (tr - tl) / cols, (bl - tl) / rows
        for j in range(rows):
            for i in range(cols):
                c = im.getpixel((i % n, j % n))
                if c[3] < 128:
                    continue
                rgb = c[:3]
                if face in glow:
                    rgb = tuple(min(255, int(v * 1.35 + 30)) for v in rgb)
                p = tl + du * i + dv * j
                scene.add_quad([p, p + du, p + du + dv, p + dv], rgb, normal)


def bones_of(part, mirror=False):
    bones = P.graft(part, False)
    if mirror:
        for b in bones:
            b['pivot'][0] = -b['pivot'][0]
            b['rot'][1], b['rot'][2] = -b['rot'][1], -b['rot'][2]
            b['cubes'] = mirrored(b['cubes'])
    return bones


def draw_bones(scene, frames, bones, skin='skin_waxy', tint=(255, 255, 255), salt=0):
    for i, b in enumerate(bones):
        for k, c in enumerate(b['cubes']):
            draw_cube(scene, frames[i], c, skin, tint, salt + i * 977 + k * 131)


def chain(root_of, bones):
    """Bone frames: each root bone's from root_of(bone), the rest from their parents."""
    out = []
    for b in bones:
        if b['parent'] < 0:
            out.append(root_of(b))
        else:
            out.append(out[b['parent']] @ T(*b['pivot']) @ R(*b['rot']))
    return out


def socket_frame(frames, index, part, name, mirror=False):
    s = part['sockets'][name]
    pos, rot = list(s['pos']), list(s['rot'])
    if mirror:
        pos[0], rot[1], rot[2] = -pos[0], -rot[1], -rot[2]
    return frames[index[s['bone']]] @ T(*pos), rot


def put_on(scene, frames, index, carrier, socket, slot, pid, skin):
    """A growth or fixture on a socket (BodyAssembly: written in the socket's frame, +Y out of the surface)."""
    real = socket[:-2] + '_l' if socket.endswith('_r') else socket
    mirror = socket.endswith('_r')
    at, rot = socket_frame(frames, index, carrier, real, mirror)
    turn = R(*rot)
    bones = bones_of(P.load(slot, pid), mirror)
    fr = chain(lambda b: at @ turn @ T(*b['pivot']) @ R(*b['rot']), bones)
    draw_bones(scene, fr, bones, skin)


def assemble(scene, plan_id, torso_id, head_id, arms, legs, fixtures, head_fixtures=(), skin='skin_waxy'):
    """A body put together by hand: plan, torso, head, arm and leg ids (left, right), fixtures as (socket, id) on the
    torso and on the head."""
    plan = P.load('plan', plan_id)['plan']
    pitch = plan['pitch']
    torso = P.load('torso', torso_id)
    tb = bones_of(torso)
    tf = chain(lambda b: T(*b['pivot']) @ R(b['rot'][0] - pitch, b['rot'][1], b['rot'][2]), tb)
    index = {b['name']: i for i, b in enumerate(tb)}
    draw_bones(scene, tf, tb, skin)
    # Limbs: the plan's turn written for the left, mirrored for the right, turned back upright against the lean.
    for pair, kind, pids in (('shoulder', 'arm', arms), ('hip', 'leg', legs)):
        limb = plan['limbs'][pair]
        if limb.get('kind') == 'none':
            continue
        counter = pitch if limb.get('upright') else 0
        lr = limb.get('rot', [0, 0, 0])
        for side, pid in zip((-1, 1), pids):
            name = pair + '_l'
            s = torso['sockets'][name]
            pos, srot = list(s['pos']), list(s['rot'])
            if side > 0:
                pos[0], srot[1], srot[2] = -pos[0], -srot[1], -srot[2]
            turn = (srot[0] + counter + lr[0], srot[1] - side * lr[1], srot[2] - side * lr[2])
            bones = bones_of(P.load(kind, pid), side > 0)
            base = tf[index[s['bone']]]
            fr = chain(lambda b: base @ T(pos[0] + b['pivot'][0], pos[1] + b['pivot'][1], pos[2] + b['pivot'][2])
                       @ R(b['rot'][0] + turn[0], b['rot'][1] + turn[1], b['rot'][2] + turn[2]), bones)
            draw_bones(scene, fr, bones, skin)
    # The head, its face lifted back level.
    head = P.load('head', head_id)
    hb = bones_of(head)
    neck = torso['sockets']['neck']
    nbase = tf[index[neck['bone']]]
    hf = chain(lambda b: nbase @ T(*[neck['pos'][k] + b['pivot'][k] for k in range(3)])
               @ R(b['rot'][0] + neck['rot'][0] + pitch, b['rot'][1] + neck['rot'][1], b['rot'][2] + neck['rot'][2]), hb)
    draw_bones(scene, hf, hb, skin)
    hindex = {b['name']: i for i, b in enumerate(hb)}
    for socket, pid in fixtures:
        put_on(scene, tf, index, torso, socket, 'fixture', pid, skin)
    for socket, pid in head_fixtures:
        put_on(scene, hf, hindex, head, socket, 'fixture', pid, skin)


def custodian(scene):
    assemble(scene, 'hunched', 'slender', 'crt_head', ('gaunt', 'grasping'), ('swivel', 'swivel'),
             (('back', 'troffer_carapace'), ('side_l', 'cubicle_pauldron'), ('side_r', 'cubicle_pauldron'),
              ('nape', 'carpet_mantle')), (('crown', 'ceiling_cables'),))


def attendant(scene, torso='slender', head='slack_jaw', stage=2):
    """The Attendant as it is mostly rolled: a crawler on hand-legs under its car, a boom barrier; at its stages it
    takes doors off another car, then a lamp."""
    fx = [('back', 'car_shell'), ('side_l', 'barrier_arm')]
    if stage >= 1:
        fx.append(('side_r', 'car_doors'))
    if stage >= 2:
        fx.append(('nape', 'sodium_lure'))
    assemble(scene, 'crawler', torso, head, ('claws', 'grasping'), ('hand_feet', 'hand_feet'), fx, skin='skin_mottled')


def booth_attendant(scene):
    """The ticket-booth crown: an upright body standing in its booth, headlights for eyes, a pay machine on its back."""
    assemble(scene, 'upright', 'slender', 'blank', ('hammerfist', 'claws'), ('human', 'human'),
             (('chest', 'ticket_booth'), ('side_l', 'barrier_arm'), ('back', 'payment_machine')), (('crown', 'headlight_eyes'),),
             skin='skin_ashen')


def coil_attendant(scene):
    """The ramp-coil crown on a hunched body: the coil down its back, a lure, the pay machine on its flank."""
    assemble(scene, 'hunched', 'emaciated', 'many_eyes', ('blade', 'blade'), ('backward_knee', 'backward_knee'),
             (('back', 'ramp_coil'), ('nape', 'sodium_lure'), ('side_r', 'payment_machine')), skin='skin_waxy')


def panel(build, title, yaw=-35, size=(300, 330), pitch=15, bg=(52, 48, 32)):
    """A still of whatever build() draws, fitted to the panel (pitch > 0 looks down on it)."""
    sc = P.Scene()
    build(sc)
    pts = np.array([p for q in sc.quads for p in q[0]])
    view = P.view_matrix(yaw, pitch)
    vp = np.array([(view @ P.TO_MODEL @ np.array([*p, 1.0]))[:2] for p in pts])
    lo, hi = vp.min(0), vp.max(0)
    s = min((size[0] - 30) / max(1e-6, hi[0] - lo[0]), (size[1] - 60) / max(1e-6, hi[1] - lo[1]))
    mid = (lo + hi) / 2
    img = P.render(sc, size, view @ P.TO_MODEL, s, (size[0] / 2 - mid[0] * s, size[1] / 2 + 14 - mid[1] * s))
    out = Image.new('RGBA', size, bg + (255,))
    out.alpha_composite(img)
    P.label(out, title)
    return out


def part_alone(slot, pid):
    def build(sc):
        bones = bones_of(P.load(slot, pid))
        draw_bones(sc, chain(lambda b: T(*b['pivot']) @ R(*b['rot']), bones), bones)
    return build


def main():
    args = sys.argv[1:]
    level = 'lobby'
    if args and args[0] in ('lobby', 'parkade', 'mall', 'school', 'research'):
        level = args.pop(0)
    if level == 'parkade':
        parkade(args[0] if args else os.path.join(P.OUT, 'parkade_boss.png'))
        return
    if level == 'mall':   # rf289
        mall(args[0] if args else os.path.join(P.OUT, 'mall_boss.png'))
        return
    if level == 'research':   # plan 3
        research(args[0] if args else os.path.join(P.OUT, 'research_security.png'))
        return
    if level == 'school':   # rf291
        school(args[0] if args else os.path.join(P.OUT, 'school_boss.png'))
        return
    out = args[0] if args else os.path.join(P.OUT, 'fixture_parts.png')
    os.makedirs(os.path.dirname(out) or '.', exist_ok=True)
    panels = [panel(custodian, 'The Custodian', size=(420, 520), yaw=-35),
              panel(custodian, 'from behind, below', size=(420, 520), yaw=150, pitch=-20)]
    for slot, pid in (('fixture', 'troffer_carapace'), ('fixture', 'cubicle_pauldron'), ('fixture', 'carpet_mantle'),
                      ('fixture', 'ceiling_cables'), ('head', 'crt_head'), ('leg', 'swivel')):
        panels.append(panel(part_alone(slot, pid), pid, size=(280, 260), yaw=-35 if slot != 'fixture' else 25))
    top = Image.new('RGBA', (840, 520), (16, 16, 20, 255))
    top.paste(panels[0], (0, 0))
    top.paste(panels[1], (420, 0))
    rows = Image.new('RGBA', (840, 520), (16, 16, 20, 255))
    for i, p in enumerate(panels[2:]):
        rows.paste(p.resize((280, 260)), ((i % 3) * 280, (i // 3) * 260))
    sheet = Image.new('RGBA', (840, 1040), (16, 16, 20, 255))
    sheet.paste(top, (0, 0))
    sheet.paste(rows, (0, 520))
    sheet.save(out)
    print('wrote', out)


def parkade(out):
    """The Attendant from the front and from behind (its stage-2 body), its other two crowns, then each part alone."""
    os.makedirs(os.path.dirname(out) or '.', exist_ok=True)
    bg = (40, 42, 46)
    big = [panel(attendant, 'The Attendant', size=(560, 460), yaw=35, pitch=16, bg=bg),
           panel(attendant, 'from behind', size=(560, 460), yaw=-150, pitch=20, bg=bg),
           panel(booth_attendant, 'ticket booth crown', size=(560, 460), yaw=35, pitch=12, bg=bg),
           panel(coil_attendant, 'ramp coil crown', size=(560, 460), yaw=-150, pitch=25, bg=bg)]
    parts = [('fixture', 'car_shell'), ('fixture', 'car_doors'), ('fixture', 'ticket_booth'), ('fixture', 'ramp_coil'),
             ('fixture', 'headlight_eyes'), ('fixture', 'barrier_arm'), ('fixture', 'sodium_lure'), ('fixture', 'payment_machine')]
    small = [panel(part_alone(slot, pid), pid, size=(280, 260), yaw=35, bg=bg) for slot, pid in parts]
    sheet = Image.new('RGBA', (1120, 920 + 520), (16, 16, 20, 255))
    for i, p in enumerate(big):
        sheet.paste(p, ((i % 2) * 560, (i // 2) * 460))
    for i, p in enumerate(small):
        sheet.paste(p, ((i % 4) * 280, 920 + (i // 4) * 260))
    sheet.save(out)
    print('wrote', out)


# --- rf289: the Mall's Floorwalker ----------------------------------------------------------------------------------

def moved(build, m):
    """build() drawn through the matrix m (the knot hung head down, a puppet scaled and set down beside it)."""
    def b(sc):
        sub = P.Scene()
        build(sub)
        for pts, rgb, normal in sub.quads:
            sc.add_quad([np.array(m @ np.array([*p[:3], 1.0]))[:3] for p in pts], rgb, np.array(m[:3, :3] @ normal))
    return b


def floorwalker_knot(track='trolley', stage=0):
    """The knot as it's mostly rolled, drawn upright (the client turns it under the ceiling): an upright body, the shutter
    on its chest, the arms in a knot, the mannequin's head; on a ceiling trolley, an escalator's handrail or a sign."""
    def build(scene):
        legs = ('trolley_hangers', 'trolley_hangers') if track == 'trolley' else ('human', 'human')
        fx = [('chest', 'shutter_chest')]
        if track == 'escalator':
            fx += [('back', 'escalator_spine'), ('nape', 'arm_knot')]
        elif track == 'sign':
            fx += [('nape', 'hung_sign'), ('back', 'arm_knot')]
        else:
            fx += [('back', 'arm_knot'), ('side_r', 'price_gun')]
        if stage >= 1:
            fx.append(('side_l', 'mannequin_limbs'))
        if stage >= 2:
            fx.append(('nape', 'shutter_cape') if track != 'sign' else ('side_r', 'shutter_cape'))
        assemble(scene, 'upright', 'slender', 'mannequin_head', ('gaunt', 'grasping'), legs, fx, skin='skin_mannequin')
    return build


def puppet(dress=()):
    def build(scene):
        assemble(scene, 'upright', 'slender', 'mannequin_head', ('gaunt', 'gaunt'), ('human', 'human'), list(dress), skin='skin_mannequin')
    return build


def string(scene, a, b, rgb=(236, 232, 220), w=0.25):
    """A puppet's string: a thin pale strip from a to b, crossed so it shows from any side."""
    a, b = np.array(a, float), np.array(b, float)
    for off in (np.array([w, 0, 0]), np.array([0, 0, w])):
        n = np.cross(b - a, off)
        scene.add_quad([a - off, a + off, b + off, b - off], rgb, n)
        scene.add_quad([a + off, a - off, b - off, b + off], rgb, -n)


CEILING = 96    # body pixels: the skylight over the atrium, squeezed down so the scene fits a panel


def floorwalker_scene(track='trolley', stage=1):
    """The fight as it looks: the knot hung head down under its track, strings down to four of the Mall's mannequins."""
    knot = moved(floorwalker_knot(track, stage), T(0, CEILING, 0) @ R(0, 0, 180))
    small = 0.65 / 1.7   # a puppet's scale against the knot's
    spots = [(-34, -18, ()), (30, -24, (('chest', 'rack_garment'),)), (-22, 30, (('side_l', 'price_tag'),)),
             (36, 26, (('chest', 'rack_garment'), ('nape', 'price_tag')))]

    def build(sc):
        rail = {'from': (-44, CEILING, -2), 'to': (44, CEILING + 3, 2), 'mat': 'dark', 'tex': 'relicforge:block/mall_chrome'}
        draw_cube(sc, np.eye(4), rail, 'skin_mannequin', (255, 255, 255), 0)
        hung = P.Scene()
        knot(hung)
        sc.quads += hung.quads
        low = min(p[1] for q in hung.quads for p in q[0])   # its hands: where the strings start
        for x, z, dress in spots:
            one = P.Scene()
            moved(puppet(dress), T(x, 0, z) @ R(0, math.degrees(math.atan2(-x, -z)), 0) @ S(small, small, small))(one)
            sc.quads += one.quads
            top = max(p[1] for q in one.quads for p in q[0])
            string(sc, (x * 0.12, low + 3, z * 0.12), (x, top, z))
    return build


def mall(out):
    """The Floorwalker hung under its track working its puppets (front, below), its other tracks, then each part alone."""
    os.makedirs(os.path.dirname(out) or '.', exist_ok=True)
    bg = (44, 40, 46)
    big = [panel(floorwalker_scene('trolley', 1), 'The Floorwalker and its puppets', size=(560, 520), yaw=30, pitch=10, bg=bg),
           panel(floorwalker_scene('trolley', 2), 'stage 2, from below', size=(560, 520), yaw=-150, pitch=-18, bg=bg),
           panel(moved(floorwalker_knot('escalator'), R(0, 0, 180)), 'escalator handrail track', size=(560, 460), yaw=-140, pitch=12, bg=bg),
           panel(moved(floorwalker_knot('sign'), R(0, 0, 180)), 'shop sign track', size=(560, 460), yaw=35, pitch=12, bg=bg)]
    parts = [('fixture', 'shutter_chest'), ('head', 'mannequin_head'), ('leg', 'trolley_hangers'), ('fixture', 'arm_knot'),
             ('fixture', 'escalator_spine'), ('fixture', 'hung_sign'), ('fixture', 'price_gun'), ('fixture', 'mannequin_limbs'),
             ('fixture', 'shutter_cape'), ('fixture', 'rack_garment'), ('fixture', 'price_tag')]
    small = [panel(part_alone(slot, pid), pid, size=(280, 260), yaw=35, bg=bg) for slot, pid in parts]
    small.append(panel(puppet((('chest', 'rack_garment'), ('nape', 'price_tag'))), 'a puppet', size=(280, 260), yaw=35, bg=bg))
    sheet = Image.new('RGBA', (1120, 980 + 3 * 260), (16, 16, 20, 255))
    for i, p in enumerate(big):
        sheet.paste(p, ((i % 2) * 560, (i // 2) * 520))
    for i, p in enumerate(small):
        sheet.paste(p, ((i % 4) * 280, 980 + (i // 4) * 260))
    sheet.save(out)
    print('wrote', out)


# --- rf291: the School's Principal ----------------------------------------------------------------------------------

def principal(plan='hunched', head='pa_horn', fixtures=(('chest', 'locker_bank'), ('back', 'chalkboard_back'), ('side_r', 'hand_bell'),
                                                       ('nape', 'chair_stack')), head_fixtures=(), arms=('gaunt', 'grasping')):
    """The Principal put together by hand: hunched (or upright) on desk legs, a bank of lockers for a torso."""
    def build(sc):
        assemble(sc, plan, 'slender', head, arms, ('desk_legs', 'desk_legs'), fixtures, head_fixtures, skin='skin_ashen')
    return build


def school(out):
    """The Principal from the front and from behind, its chalkboard crown, its stage-2 body, then each part alone."""
    os.makedirs(os.path.dirname(out) or '.', exist_ok=True)
    bg = (40, 46, 40)
    big = [panel(principal(), 'The Principal', size=(560, 520), yaw=35, pitch=12, bg=bg),
           panel(principal(), 'from behind', size=(560, 520), yaw=-150, pitch=16, bg=bg),
           panel(principal('upright', 'many_eyes', (('back', 'chalkboard_back'), ('nape', 'chair_stack'), ('side_r', 'hand_bell')),
                           arms=('hammerfist', 'gaunt')), 'chalkboard crown, from behind', size=(560, 520), yaw=-140, pitch=14, bg=bg),
           panel(principal('upright', 'pa_horn', (('chest', 'locker_bank'), ('back', 'bleacher_spine'), ('side_l', 'locker_stack'),
                                                  ('nape', 'scoreboard'), ('side_r', 'hand_bell'))),
                 'stage 2: lockers, bleachers, scoreboard', size=(560, 520), yaw=30, pitch=12, bg=bg)]
    parts = [('fixture', 'locker_bank'), ('head', 'pa_horn'), ('fixture', 'chalkboard_back'), ('leg', 'desk_legs'),
             ('fixture', 'hand_bell'), ('fixture', 'chair_stack'), ('fixture', 'locker_stack'), ('fixture', 'bleacher_spine'),
             ('fixture', 'scoreboard')]
    small = [panel(part_alone(slot, pid), pid, size=(280, 260), yaw=35 if pid != 'chalkboard_back' else 200, bg=bg) for slot, pid in parts]
    sheet = Image.new('RGBA', (1120, 1040 + 3 * 260), (16, 16, 20, 255))
    for i, p in enumerate(big):
        sheet.paste(p, ((i % 2) * 560, (i // 2) * 520))
    for i, p in enumerate(small):
        sheet.paste(p, ((i % 4) * 280, 1040 + (i // 4) * 260))
    sheet.save(out)
    print('wrote', out)


# --- plan 3: the Research Floor's defenders and its Head of Security ---------------------------------------------------

LAB = 'skin_mannequin'


def defender(plan, head, arms, legs, fixtures):
    def build(sc):
        assemble(sc, plan, 'slender', head, arms, legs, fixtures, skin=LAB)
    return build


def head_of_security(crown='blast_shutter', stage=0):
    """The Head as mostly rolled: a hunched frame, the security head, a blast shutter for a chest, a baton; its stages
    put on the hall's turrets, its alarm lamps and its floodlights."""
    fx = [('chest', crown)] if crown != 'searchlight' else [('back', 'searchlight')]
    if crown == 'arc_coils':
        fx = [('back', 'arc_coils')]
    if stage >= 1:
        fx.append(('side_l', 'turret_pod'))
    if stage >= 2:
        fx.append(('nape', 'alarm_beacon'))
    def build(sc):
        assemble(sc, 'hunched', 'slender', 'security_head', ('riot_shield', 'stun_baton'), ('piston_leg', 'piston_leg'), fx, skin=LAB)
    return build


def research(out):
    """The four defenders, the Head of Security (three crowns and a stage-2 body), then its parts alone."""
    os.makedirs(os.path.dirname(out) or '.', exist_ok=True)
    bg = (34, 38, 44)
    rows = [
        panel(defender('upright', 'visor_helm', ('stun_baton', 'riot_shield'), ('strut_leg', 'strut_leg'),
                       (('back', 'power_cell'), ('side_l', 'shoulder_lamp'))), 'Sentinel', size=(280, 340), yaw=35, pitch=10, bg=bg),
        panel(defender('crawler', 'scanner_dome', ('clamp_arm', 'clamp_arm'), ('piston_leg', 'piston_leg'),
                       (('back', 'sensor_mast'),)), 'Seeker', size=(280, 340), yaw=35, pitch=18, bg=bg),
        panel(defender('upright', 'sentry_lens', ('arc_emitter', 'arc_emitter'), ('strut_leg', 'strut_leg'),
                       (('back', 'sensor_mast'), ('chest', 'chest_plate'))), 'Sentry', size=(280, 340), yaw=35, pitch=10, bg=bg),
        panel(defender('hunched', 'visor_helm', ('riot_shield', 'riot_shield'), ('piston_leg', 'piston_leg'),
                       (('chest', 'chest_plate'), ('back', 'power_cell'))), 'Warden', size=(280, 340), yaw=35, pitch=10, bg=bg),
    ]
    big = [panel(head_of_security(), 'The Head of Security', size=(560, 520), yaw=35, pitch=12, bg=bg),
           panel(head_of_security(stage=2), 'stage 2: turret, alarm beacon (behind)', size=(560, 520), yaw=-150, pitch=16, bg=bg),
           panel(head_of_security('searchlight'), 'searchlight crown', size=(560, 520), yaw=-140, pitch=14, bg=bg),
           panel(head_of_security('arc_coils', 1), 'arc coils crown', size=(560, 520), yaw=-150, pitch=14, bg=bg)]
    parts = [('head', 'security_head'), ('fixture', 'blast_shutter'), ('fixture', 'searchlight'), ('fixture', 'arc_coils'),
             ('fixture', 'turret_pod'), ('fixture', 'alarm_beacon'), ('arm', 'stun_baton'), ('arm', 'riot_shield')]
    small = [panel(part_alone(slot, pid), pid, size=(280, 260), yaw=35, bg=bg) for slot, pid in parts]
    sheet = Image.new('RGBA', (1120, 340 + 1040 + 520), (16, 16, 20, 255))
    for i, p in enumerate(rows):
        sheet.paste(p, (i * 280, 0))
    for i, p in enumerate(big):
        sheet.paste(p, ((i % 2) * 560, 340 + (i // 2) * 520))
    for i, p in enumerate(small):
        sheet.paste(p, ((i % 4) * 280, 1380 + (i // 4) * 260))
    sheet.save(out)
    print('wrote', out)


if __name__ == '__main__':
    main()
