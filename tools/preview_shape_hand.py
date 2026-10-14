#!/usr/bin/env python3
"""Offline first-person view of a Metamorph arms shape: your own grafted arm as RenderArmEvent draws it (GraftDraw.drawArm),
put where vanilla's ItemInHandRenderer.renderPlayerArm puts the empty hand, seen through the 70 degree hand camera on a
16:9 screen. Run from the repo root:

    python3 tools/preview_shape_hand.py [shape] [out.png]

Numbers come from core.shape.GraftMotion (viewPose, viewHand, VIEW_*): keep them in step.
"""
import math, os, sys
import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(__file__))
import preview_shapes as P  # noqa: E402

T, R, S = P.T, P.R, P.S
W, H, FOV = 640, 360, 70.0

# GraftMotion.viewPose / viewHand / VIEW_SCALE / VIEW_DROP (keep in step).
VIEW_SCALE = 0.62
VIEW_DROP = (0.0, 4.0, 1.5)      # pixels in the arm's own space: down the arm (+Y) and back (+Z)


def view_pose(shape):
    """{pitch, abd, twist, bend}"""
    return {'blade': (-25, 0, 15, 40), 'whipfist': (-15, 0, 0, 55)}.get(shape, (-15, 0, 0, 30))


def view_hand(shape):
    """{wrist, talons}"""
    if shape in ('blade', 'whipfist'):
        return 0, 0
    return 35, 38 if shape == 'claws' else 0


def vanilla_hand(right, swing=0.0, equip=0.0):
    """ItemInHandRenderer.renderPlayerArm (1.20.1), in blocks, view space (camera at 0, looking down -Z, Y up)."""
    f = 1 if right else -1
    f1 = math.sqrt(swing)
    f2, f3, f4 = -0.3 * math.sin(f1 * math.pi), 0.4 * math.sin(f1 * math.pi * 2), -0.4 * math.sin(swing * math.pi)
    m = T(f * (f2 + 0.64000005), f3 - 0.6 + equip * -0.6, f4 - 0.71999997)
    m = m @ R(0, f * 45, 0)
    f5, f6 = math.sin(swing * swing * math.pi), math.sin(f1 * math.pi)
    m = m @ R(0, f * f6 * 70, 0) @ R(0, 0, f * f5 * -20)
    m = m @ T(f * -1.0, 3.6, 3.5) @ R(0, 0, f * 120) @ R(200, 0, 0) @ R(0, f * -135, 0) @ T(f * 5.6, 0, 0)
    return m


def project(p):
    fy = (H / 2) / math.tan(math.radians(FOV / 2))
    z = -p[2]
    return W / 2 + fy * p[0] / z, H / 2 - fy * p[1] / z, z


def render(scene, bg):
    color = np.array(bg.convert('RGBA'))
    zbuf = np.full((H, W), np.inf)
    light = np.array([0.2, 0.9, 0.4]); light /= np.linalg.norm(light)
    for pts, rgb, normal, alpha in scene:
        nl = np.linalg.norm(normal)
        shade = 0.55 + 0.45 * abs(float(np.dot(normal / nl, light))) if nl > 0 else 1
        c = np.array([min(255, int(v * shade)) for v in rgb], np.float64)
        pr = [project(p) for p in pts]
        if any(q[2] <= 0.05 for q in pr):
            continue
        sx = np.array([q[0] for q in pr]); sy = np.array([q[1] for q in pr]); sz = np.array([q[2] for q in pr])
        for a, b, d in ((0, 1, 2), (0, 2, 3)):
            x0, x1 = int(max(0, np.floor(min(sx[a], sx[b], sx[d])))), int(min(W - 1, np.ceil(max(sx[a], sx[b], sx[d]))))
            y0, y1 = int(max(0, np.floor(min(sy[a], sy[b], sy[d])))), int(min(H - 1, np.ceil(max(sy[a], sy[b], sy[d]))))
            if x1 < x0 or y1 < y0:
                continue
            den = (sy[b] - sy[d]) * (sx[a] - sx[d]) + (sx[d] - sx[b]) * (sy[a] - sy[d])
            if abs(den) < 1e-9:
                continue
            gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
            l0 = ((sy[b] - sy[d]) * (gx - sx[d]) + (sx[d] - sx[b]) * (gy - sy[d])) / den
            l1 = ((sy[d] - sy[a]) * (gx - sx[d]) + (sx[a] - sx[d]) * (gy - sy[d])) / den
            l2 = 1 - l0 - l1
            inside = (l0 >= -1e-4) & (l1 >= -1e-4) & (l2 >= -1e-4)
            if not inside.any():
                continue
            z = l0 * sz[a] + l1 * sz[b] + l2 * sz[d]
            region = zbuf[y0:y1 + 1, x0:x1 + 1]
            win = inside & (z < region)
            region[win] = z[win]
            px = color[y0:y1 + 1, x0:x1 + 1]
            px[win, :3] = (px[win, :3] * (1 - alpha) + c * alpha).astype(np.uint8)
    return Image.fromarray(color, 'RGBA')


class Collect(P.Scene):
    def __init__(self, alpha=1.0):
        super().__init__()
        self.alpha = alpha

    def add_quad(self, pts, rgb, normal):
        self.quads.append((pts, rgb, normal, self.alpha))


def arm_scene(shape, right, new, swing=0.0):
    """The grafted arm in first person (GraftDraw.drawArm). new: the rf339 view model (smaller, lower, posed to
    strike); else as it was (the vanilla arm's pose, full size, the rig's resting elbow)."""
    _, part_id, _, w, l = P.SHAPES[shape]
    hand = vanilla_hand(right, swing) @ S(1 / 16, 1 / 16, 1 / 16)
    x = -5 if right else 5
    sc = Collect()
    bones = P.graft(P.load('arm', part_id), right)
    if new:
        pitch, abd, twist, bend = view_pose(shape)
        wrist, talons = view_hand(shape)
        talons *= 1 - 0.8 * math.sin(swing * math.pi)
        arm = T(x, 2, 0) @ T(*VIEW_DROP) @ R(pitch, -twist if right else twist, abd if right else -abd) @ S(VIEW_SCALE, VIEW_SCALE, VIEW_SCALE)
    else:
        bend, wrist, talons = 28, 0, 0
        arm = T(x, 2, 0)
    root = P.T(-1 if right else 1, -2, 0) @ P.TO_MODEL @ S(w, l, w)
    extra = {}
    for b in bones:
        if b['role'] == 'lower':
            extra[b['name']] = [bend, 0, 0]
        elif b['role'] == 'end':
            extra[b['name']] = [wrist, 0, 0]
        elif b['role'] == 'claw' and bones[b['parent']]['role'] == 'end':
            extra[b['name']] = [talons, 0, 0]
    P.draw_part(sc, hand @ arm @ root, bones, 'skin_biomass', P.ELEMENT_TINT, extra=extra, salt=13, grow=[1.0] * len(bones))
    return sc.quads


def background():
    img = Image.new('RGBA', (W, H), (120, 160, 210, 255))
    d = ImageDraw.Draw(img)
    d.rectangle((0, H * 0.55, W, H), fill=(110, 110, 110, 255))
    d.line((W / 2 - 6, H / 2, W / 2 + 6, H / 2), fill=(255, 255, 255, 255), width=2)
    d.line((W / 2, H / 2 - 6, W / 2, H / 2 + 6), fill=(255, 255, 255, 255), width=2)
    return img


def shot(shape, new, title, swing=0.0):
    img = render(arm_scene(shape, True, new, swing), background())
    ImageDraw.Draw(img).text((10, 8), title, fill=(255, 255, 255, 255))
    return img


if __name__ == '__main__':
    shape = sys.argv[1] if len(sys.argv) > 1 else 'claws'
    out = sys.argv[2] if len(sys.argv) > 2 else f'tools/preview/hand_{shape}.png'
    os.makedirs(os.path.dirname(out), exist_ok=True)
    a, b = shot(shape, False, f'{shape}: before'), shot(shape, True, f'{shape}: after')
    sheet = Image.new('RGBA', (W, H * 2 + 6), (20, 20, 20, 255))
    sheet.paste(a, (0, 0)); sheet.paste(b, (0, H + 6))
    sheet.save(out)
    print('wrote', out)
