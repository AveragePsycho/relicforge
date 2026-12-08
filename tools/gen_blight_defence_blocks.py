#!/usr/bin/env python3
"""The Blight's defences (rf214; part 4, the Works, step 4): textures, models and blockstates for the Ward's pylon
core, the lens turret's base, the gallery mortar, the sentry port, thorn cells (quiet, flaring, spiked, resting), the
tether post (still and spinning) and the shield membrane, and the Static's effect icon.

Same rules as tools/gen_blight_works_blocks.py (whose palette and helpers this uses): chitin from the one ramp, nacre
for inlay, every lit part greyscale on an overlay the Hive's colour tints (tint index 0); animated glows swell on the
one shared beat (20 frames of 2 ticks). The turret's head and the Ward's beams are drawn by block entity renderers
(client/blight/TurretRenderer, WardRenderer). Project file blight/blight-works-design.md, section 7. Run from the
repository root after the other two: python3 tools/gen_blight_defence_blocks.py
"""
import json
import math
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_blight_blocks import CLEAR, ITEMS, MODELS, ROOT, STATES, TEX, cells, lit, save, save_animated, swell, tone  # noqa: E402
from gen_blight_works_blocks import NACRE, NACRE_M, SIDES, canvas, jit, plate, rivet, tex  # noqa: E402
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

FRAMES = 20


def animated(w=16, frames=FRAMES):
    return Image.new("RGBA", (w, w * frames), CLEAR)


# --- textures ----------------------------------------------------------------------------------------------------------

def ward():
    """The Ward core's drum: ribbed housing top and bottom, a window band round its middle where the core shows,
    breathing on the beat (bright, the Ward is a beacon); nacre glyph studs on the ribs. And its cap."""
    base, glow = canvas(), animated()
    n = jit(213)
    for y in range(16):
        for x in range(16):
            if 5 <= y <= 10:
                t = 0.6 if 1 <= x % 8 <= 6 else 5.6        # the window, between mullions
            else:
                t = (7.4, 5.8, 4.6, 3.6, 2.6)[min(4, y if y < 5 else 15 - y)]
                if x % 4 == 0:
                    t -= 1.2                                # ribs
            base.putpixel((x, y), tone(t + 0.2 * n[y][x]))
    for y in range(5, 11):
        for x in range(16):
            if not 1 <= x % 8 <= 6:
                continue
            mid = 1 - abs(y - 7.5) / 3
            for f in range(FRAMES):
                glow.putpixel((x, y + 16 * f), lit(110 + 145 * (0.45 + 0.55 * swell(f, FRAMES)) * (0.55 + 0.45 * mid)))
    for x in (2, 6, 10, 14):
        base.putpixel((x, 2), NACRE_M)
        base.putpixel((x, 13), NACRE_M)
    cap, cap_g = canvas(), canvas()
    plate(cap, 0, 0, 15, 15, 4.4, n, chamfer=2)
    plate(cap, 4, 4, 11, 11, 1.6, n, chamfer=1, recess=True)
    for y in range(6, 10):
        for x in range(6, 10):
            cap.putpixel((x, y), tone(0.6))
            cap_g.putpixel((x, y), lit(230))
    for (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
        rivet(cap, x, y)
    return base, glow, cap, cap_g


def mortar():
    """The mortar's barrel: banded bronze-dark tube with a nacre inscription band, and its muzzle ring."""
    side = canvas()
    for y in range(16):
        for x in range(16):
            t = (3.0, 5.2, 6.8, 5.6, 4.6, 3.6, 2.6, 1.8)[min(7, abs(x - 7) if x < 8 else x - 8)]
            if y % 5 == 0:
                t += 1.4                                    # bands
            side.putpixel((x, y), tone(t))
            if y in (7, 8) and (x * 3 + y) % 4 < 2:
                side.putpixel((x, y), NACRE if y == 7 else NACRE_M)
    muzzle, muzzle_g = canvas(), canvas()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            muzzle.putpixel((x, y), tone(0.4 if d < 4 else 6.0 if d < 5.2 else 3.4))
            if d < 4:
                muzzle_g.putpixel((x, y), lit(255 - 25 * d))
    return side, muzzle, muzzle_g


def port():
    """The sentry port's floor: a ring of nacre-studded plate round a lit iris (where a sentry is printed)."""
    top, top_g = canvas(), canvas()
    n = jit(214)
    plate(top, 0, 0, 15, 15, 4.0, n, chamfer=2)
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if d < 5.6:
                a = math.atan2(y - 7.5, x - 7.5)
                blade = (a * 6 / math.pi + d * 0.6) % 2 < 1    # an iris of six blades, spiralling
                top.putpixel((x, y), tone(1.0 if blade else 2.4))
                top_g.putpixel((x, y), lit((200 if blade else 130) * (1 - d / 7)))
            elif d < 6.6:
                top.putpixel((x, y), tone(6.6))
    for a in range(6):
        x, y = int(round(7.5 + math.cos(a * math.pi / 3) * 7)), int(round(7.5 + math.sin(a * math.pi / 3) * 7))
        if 0 <= x < 16 and 0 <= y < 16:
            top.putpixel((x, y), NACRE_M)
    return top, top_g


def thorn():
    """A thorn cell's face: a hex of lit comb in a chitin rim, a dark star of folded spikes in it. Four glows: quiet,
    flaring (the whole cell, bright), resting (nearly out). And its sides, plain chitin with a lit seam at the top."""
    base = canvas()
    quiet, flare, rest = canvas(), canvas(), canvas()
    for y in range(16):
        for x in range(16):
            _, dx, dy, e = cells([(8, 8)], x, y)
            hx = max(abs(dx) * 0.866 + abs(dy) * 0.5, abs(dy))
            if hx > 6.6:
                base.putpixel((x, y), tone(5.0 if hx < 7.4 else 3.0))
                continue
            a = math.atan2(dy, dx)
            spoke = abs(((a * 3 / math.pi) % 1) - 0.5) < 0.12 and hx > 1.2   # six folded spikes, lying flat
            base.putpixel((x, y), tone(1.6 if spoke else 0.6))
            k = 1 - hx / 6.6
            quiet.putpixel((x, y), lit(0 if spoke else 60 + 140 * k))
            flare.putpixel((x, y), lit(180 + 75 * k if not spoke else 140))
            rest.putpixel((x, y), lit(0 if spoke else 18 + 30 * k))
    side, side_q, side_f, side_r = canvas(), canvas(), canvas(), canvas()
    n = jit(215)
    for y in range(16):
        for x in range(16):
            side.putpixel((x, y), tone((3.4 if y > 1 else 5.6) + 0.3 * n[y][x] - (1.4 if y == 2 else 0)))
            if y == 1:
                side_q.putpixel((x, y), lit(120))
                side_f.putpixel((x, y), lit(250))
                side_r.putpixel((x, y), lit(30))
    spike = canvas()
    for y in range(16):
        for x in range(16):
            v = int(150 + 90 * (1 - y / 15) + (25 if x % 8 in (3, 4) else 0))
            spike.putpixel((x, y), (min(255, v), min(255, v), min(255, v + 8), 255))
    return base, quiet, flare, rest, side, side_q, side_f, side_r, spike


def tether():
    """The tether post: a dark ribbed shaft with a lit seam, its tip a crystal; spinning, bands of light race up it
    (fast, 8 frames of a tick)."""
    shaft, shaft_g = canvas(), canvas()
    for y in range(16):
        for x in range(16):
            t = (2.0, 4.6, 6.2, 5.0, 3.6, 2.6)[min(5, abs(x - 7) if x < 8 else x - 8)]
            if y % 4 == 0:
                t += 1.2
            shaft.putpixel((x, y), tone(t))
            if x in (7, 8) and y % 4 != 0:
                shaft.putpixel((x, y), tone(0.6))
                shaft_g.putpixel((x, y), lit(140))
    spin = Image.new("RGBA", (16, 16 * 8), CLEAR)
    for f in range(8):
        for y in range(16):
            for x in range(16):
                if x in (7, 8) or y % 4 == (f // 2) % 4 and 3 <= x <= 12:
                    band = ((y + f * 2) % 8) / 8
                    spin.putpixel((x, y + 16 * f), lit(120 + 135 * (1 - band)))
    return shaft, shaft_g, spin


def shield():
    """The shield membrane: hex cells of the Hive's light in fine leading, brighter than a Work's membranes, a
    shimmer crossing it on the beat (animated). All of it tinted; translucent."""
    im = animated()
    pts = [(0.5, 0.5), (8.5, 0.5), (4.5, 7.5), (12.5, 7.5)]
    for f in range(FRAMES):
        s = swell(f, FRAMES)
        for y in range(16):
            for x in range(16):
                _, dx, dy, e = cells(pts, x, y)
                wave = math.exp(-(((x + y) - f * 32 / FRAMES) % 32 - 16) ** 2 / 18)
                if e < 0.7:
                    v, a = 235, int(120 + 60 * s)
                else:
                    r = math.hypot(dx, dy) / 4.5
                    v = int(190 + 50 * max(0, 1 - r) + 15 * wave)
                    a = int(22 + 18 * max(0, 1 - r) + 30 * s + 45 * wave)
                im.putpixel((x, y + 16 * f), (min(255, v), min(255, v), min(255, v), min(255, a)))
    return im


def static_icon():
    """The Static's effect icon (18 px): a lens with grain across it."""
    import random
    im = Image.new("RGBA", (18, 18), CLEAR)
    rng = random.Random(213)
    for y in range(18):
        for x in range(18):
            d = math.hypot(x - 8.5, y - 8.5)
            if d < 8:
                v = 60 + int(120 * (1 - d / 8)) + rng.randint(-40, 40)
                im.putpixel((x, y), (max(0, min(255, v)), max(0, min(255, v)), max(0, min(255, v + 20)), 255))
            elif d < 9:
                im.putpixel((x, y), (30, 28, 40, 255))
    for y in (5, 11):
        for x in range(2, 16):
            im.putpixel((x, y), (220, 220, 230, 255))
    return im


# --- models ------------------------------------------------------------------------------------------------------------

def box(lo, hi, t, tint=False, shade=True, rot=None, uv=None, faces=SIDES, cull=False):
    d = {"from": lo, "to": hi, "faces": {}}
    for f in faces:
        e = {"texture": t}
        if uv:
            e["uv"] = uv(f) if callable(uv) else uv
        if tint:
            e["tintindex"] = 0
        if cull and ((f == "down" and lo[1] == 0) or (f == "up" and hi[1] == 16) or (f == "north" and lo[2] == 0)
                     or (f == "south" and hi[2] == 16) or (f == "west" and lo[0] == 0) or (f == "east" and hi[0] == 16)):
            e["cullface"] = f
        d["faces"][f] = e
    if not shade:
        d["shade"] = False
    if rot:
        d["rotation"] = rot
    return d


def glow_of(el, t):
    """The same box a hair larger, its faces the tinted glow."""
    lo = [c - 0.01 for c in el["from"]]
    hi = [c + 0.01 for c in el["to"]]
    g = box(lo, hi, t, tint=True, shade=False, rot=el.get("rotation"), faces=tuple(el["faces"].keys()), cull=False)
    for f, e in el["faces"].items():
        if "uv" in e:
            g["faces"][f]["uv"] = e["uv"]
        if "cullface" in e:
            g["faces"][f]["cullface"] = e["cullface"]
    return g


def model(textures, elements, render="minecraft:cutout", **kw):
    m = {"parent": "block/block", "render_type": render, "textures": textures, "elements": elements}
    m.update(kw)
    return tidy(m)


def ward_model():
    body = box([0, 0, 0], [16, 16, 16], "#side", faces=("north", "south", "east", "west"), cull=True)
    ends = box([0, 0, 0], [16, 16, 16], "#cap", faces=("up", "down"), cull=True)
    g1 = glow_of(body, "#side_glow")
    g2 = glow_of(ends, "#cap_glow")
    return model({"particle": tex("blight_ward"), "side": tex("blight_ward"), "side_glow": tex("blight_ward_glow"),
                  "cap": tex("blight_ward_cap"), "cap_glow": tex("blight_ward_cap_glow")}, [body, ends, g1, g2])


def turret_base(with_head=False):
    """The turret's base: a footing plate, a drum with the rotor band, a turntable the head sits on; for the item, a
    head too (the block's is the renderer's)."""
    els = [box([1, 0, 1], [15, 3, 15], "#plate", cull=True),
           box([3, 3, 3], [13, 7, 13], "#band", uv=lambda f: [0, 4, 16, 12] if f not in ("up", "down") else [3, 3, 13, 13]),
           box([2.5, 7, 2.5], [13.5, 8, 13.5], "#plate")]
    band_g = box([2.99, 4.6, 2.99], [13.01, 5.4, 13.01], "#band_glow", tint=True, shade=False, faces=("north", "south", "east", "west"),
                 uv=[0, 7, 16, 9])
    els.append(band_g)
    if with_head:
        els += [box([4.5, 8, 7], [5.5, 13, 9], "#plate"), box([10.5, 8, 7], [11.5, 13, 9], "#plate"),
                box([5.5, 9, 5], [10.5, 14, 11], "#plate"),
                box([6.5, 10, 11], [9.5, 13, 13.5], "#crystal", tint=True, shade=False)]
    return model({"particle": tex("blight_lens_cradle"), "plate": tex("blight_lens_cradle"), "band": tex("blight_rotor"),
                  "band_glow": tex("blight_rotor_glow"), "crystal": tex("blight_lens")}, els)


def mortar_model():
    tilt = {"origin": [8, 4, 8], "axis": "x", "angle": -22.5}
    barrel = box([5, 4, 5], [11, 15, 11], "#barrel", rot=tilt, faces=("north", "south", "east", "west", "down"),
                 uv=lambda f: [5, 1, 11, 12] if f != "down" else [5, 5, 11, 11])
    muzzle = box([4.5, 14, 4.5], [11.5, 15.5, 11.5], "#muzzle", rot=tilt, uv=lambda f: [4.5, 4.5, 11.5, 11.5] if f in ("up", "down") else [0, 6, 16, 8])
    mg = box([4.49, 15.51, 4.49], [11.51, 15.52, 11.51], "#muzzle_glow", tint=True, shade=False, rot=tilt, faces=("up",), uv=[4.5, 4.5, 11.5, 11.5])
    els = [box([1, 0, 1], [15, 2.5, 15], "#plate", cull=True),
           box([2.5, 2.5, 2.5], [13.5, 5.5, 13.5], "#band", uv=lambda f: [0, 4, 16, 12] if f not in ("up", "down") else [2.5, 2.5, 13.5, 13.5]),
           box([2.49, 3.6, 2.49], [13.51, 4.4, 13.51], "#band_glow", tint=True, shade=False, faces=("north", "south", "east", "west"), uv=[0, 7, 16, 9]),
           box([3.5, 5.5, 7], [5, 9, 9], "#plate"), box([11, 5.5, 7], [12.5, 9, 9], "#plate"),
           barrel, muzzle, mg]
    return model({"particle": tex("blight_mortar"), "plate": tex("blight_lens_cradle"), "band": tex("blight_rotor"),
                  "band_glow": tex("blight_rotor_glow"), "barrel": tex("blight_mortar"), "muzzle": tex("blight_mortar_muzzle"),
                  "muzzle_glow": tex("blight_mortar_muzzle_glow")}, els)


def port_model():
    floor = box([0, 0, 0], [16, 2, 16], "#top", cull=True, uv=lambda f: [0, 0, 16, 16] if f in ("up", "down") else [0, 14, 16, 16])
    fg = box([-0.01, 2.0, -0.01], [16.01, 2.01, 16.01], "#top_glow", tint=True, shade=False, faces=("up",), uv=[0, 0, 16, 16])
    els = [floor, fg]
    # A low ring wall round it, and four claws at the corners leaning in (the cradle).
    for lo, hi in (([0, 2, 0], [16, 4, 1.5]), ([0, 2, 14.5], [16, 4, 16]), ([0, 2, 1.5], [1.5, 4, 14.5]), ([14.5, 2, 1.5], [16, 4, 14.5])):
        els.append(box(lo, hi, "#band", uv=[0, 4, 16, 8]))
    for (x, z) in ((0.5, 0.5), (13, 0.5), (0.5, 13), (13, 13)):
        els.append(box([x, 2, z], [x + 2.5, 7, z + 2.5], "#plate", rot={"origin": [x + 1.25, 2, z + 1.25], "axis": "y", "angle": 45}))
    return model({"particle": tex("blight_port"), "top": tex("blight_port"), "top_glow": tex("blight_port_glow"),
                  "band": tex("blight_rotor"), "plate": tex("blight_lens_cradle")}, els)


def thorn_model(glow_top, glow_side, spiked):
    body_top = box([0, 0, 0], [16, 16, 16], "#top", faces=("up",), cull=True)
    body_side = box([0, 0, 0], [16, 16, 16], "#side", faces=("north", "south", "east", "west"), cull=True)
    body_down = box([0, 0, 0], [16, 16, 16], "#bottom", faces=("down",), cull=True)
    els = [body_top, body_side, body_down, glow_of(body_top, "#top_glow"), glow_of(body_side, "#side_glow")]
    tx = {"particle": tex("blight_thorn"), "top": tex("blight_thorn"), "side": tex("blight_thorn_side"),
          "bottom": tex("blight_chitin_small"), "top_glow": tex(glow_top), "side_glow": tex(glow_side)}
    if spiked:
        tx["spike"] = tex("blight_thorn_spike")
        # Lattice spikes thrust up out of the cell: crossed blades, a tall one in the middle, six round it.
        def blade(cx, cz, h, w):
            # A spike: three stacked boxes narrowing to a point, turned 45 degrees (a lattice thorn).
            out = []
            y = 16
            for k, (frac, ww) in enumerate(((0.45, w), (0.8, w * 0.6), (1.0, w * 0.28))):
                top = 16 + h * frac
                out.append({"from": [cx - ww, y, cz - ww], "to": [cx + ww, top, cz + ww], "shade": False,
                            "rotation": {"origin": [cx, 16, cz], "axis": "y", "angle": 45},
                            "faces": {f: {"texture": "#spike", "tintindex": 0} for f in ("north", "south", "east", "west", "up")}})
                y = top
            return out
        els += blade(8, 8, 13, 1.6)
        for i in range(6):
            a = i * math.pi / 3 + math.pi / 6
            els += blade(8 + math.cos(a) * 4.6, 8 + math.sin(a) * 4.6, 7.5, 1.1)
    return model(tx, els)


def tether_model(spinning):
    shaft = box([6, 0, 6], [10, 10, 10], "#shaft", faces=("north", "south", "east", "west", "down"), cull=True,
                uv=lambda f: [6, 6, 10, 10] if f == "down" else [6, 6, 10, 16])
    collar = box([4.5, 0, 4.5], [11.5, 2, 11.5], "#plate", cull=True)
    collar2 = box([5, 8, 5], [11, 10, 11], "#plate")
    tip = box([6, 10, 6], [10, 15, 10], "#crystal", tint=True, shade=False, rot={"origin": [8, 12.5, 8], "axis": "y", "angle": 45})
    els = [shaft, glow_of(shaft, "#shaft_glow"), collar, collar2, tip]
    # Three vanes round the tip that the spin lights.
    for i in range(3):
        a = i * 120
        els.append(box([7.5, 9.5, 2.5], [8.5, 13.5, 4.5], "#plate", rot={"origin": [8, 11, 8], "axis": "y", "angle": [0, 45, -45][i]}))
    return model({"particle": tex("blight_tether"), "shaft": tex("blight_tether"),
                  "shaft_glow": tex("blight_tether_spin" if spinning else "blight_tether_glow"),
                  "plate": tex("blight_lens_cradle"), "crystal": tex("blight_lens")}, els)


def shield_model():
    t = lambda f: {"texture": "#pane", "uv": [0, 0, 16, 16], "tintindex": 0, "cullface": f}
    return {"parent": "block/block", "ambientocclusion": False, "render_type": "minecraft:translucent",
            "textures": {"particle": tex("blight_shield"), "pane": tex("blight_shield")},
            "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "shade": False, "faces": {f: t(f) for f in SIDES}}]}


def main():
    out = lambda name: os.path.join(TEX, name + ".png")  # noqa: E731

    b, g, c, cg = ward()
    b.save(out("blight_ward"))
    save_animated(g, out("blight_ward_glow"))
    c.save(out("blight_ward_cap"))
    cg.save(out("blight_ward_cap_glow"))
    save(os.path.join(MODELS, "blight_ward.json"), ward_model())

    save(os.path.join(MODELS, "blight_turret.json"), turret_base(False))
    save(os.path.join(MODELS, "blight_turret_item.json"), turret_base(True))

    s, m, mg = mortar()
    s.save(out("blight_mortar"))
    m.save(out("blight_mortar_muzzle"))
    mg.save(out("blight_mortar_muzzle_glow"))
    save(os.path.join(MODELS, "blight_mortar.json"), mortar_model())

    t, tg = port()
    t.save(out("blight_port"))
    tg.save(out("blight_port_glow"))
    save(os.path.join(MODELS, "blight_port.json"), port_model())

    base, quiet, flare, rest, side, side_q, side_f, side_r, spike = thorn()
    base.save(out("blight_thorn"))
    quiet.save(out("blight_thorn_glow"))
    flare.save(out("blight_thorn_flare"))
    rest.save(out("blight_thorn_rest"))
    side.save(out("blight_thorn_side"))
    side_q.save(out("blight_thorn_side_glow"))
    side_f.save(out("blight_thorn_side_flare"))
    side_r.save(out("blight_thorn_side_rest"))
    spike.save(out("blight_thorn_spike"))
    save(os.path.join(MODELS, "blight_thorn.json"), thorn_model("blight_thorn_glow", "blight_thorn_side_glow", False))
    save(os.path.join(MODELS, "blight_thorn_flare.json"), thorn_model("blight_thorn_flare", "blight_thorn_side_flare", False))
    save(os.path.join(MODELS, "blight_thorn_spiked.json"), thorn_model("blight_thorn_flare", "blight_thorn_side_flare", True))
    save(os.path.join(MODELS, "blight_thorn_rest.json"), thorn_model("blight_thorn_rest", "blight_thorn_side_rest", False))

    sh, shg, sp = tether()
    sh.save(out("blight_tether"))
    shg.save(out("blight_tether_glow"))
    sp.save(out("blight_tether_spin"))
    with open(out("blight_tether_spin") + ".mcmeta", "w") as f:
        json.dump({"animation": {"frametime": 1}}, f)
        f.write("\n")
    save(os.path.join(MODELS, "blight_tether.json"), tether_model(False))
    save(os.path.join(MODELS, "blight_tether_spin.json"), tether_model(True))

    save_animated(shield(), out("blight_shield"))
    save(os.path.join(MODELS, "blight_shield.json"), shield_model())

    effect_dir = os.path.join(ROOT, "textures", "mob_effect")
    os.makedirs(effect_dir, exist_ok=True)
    static_icon().save(os.path.join(effect_dir, "blight_static.png"))

    # Blockstates (the aspect only tints, so every aspect shares a model).
    one = lambda name: {"variants": {"": {"model": tex(name)}}}  # noqa: E731
    for name in ("blight_ward", "blight_turret", "blight_mortar", "blight_port", "blight_shield"):
        save(os.path.join(STATES, name + ".json"), one(name))
    save(os.path.join(STATES, "blight_thorn.json"), {"variants": {
        "phase=0": {"model": tex("blight_thorn")}, "phase=1": {"model": tex("blight_thorn_flare")},
        "phase=2": {"model": tex("blight_thorn_spiked")}, "phase=3": {"model": tex("blight_thorn_rest")}}})
    save(os.path.join(STATES, "blight_tether.json"), {"variants": {
        "spin=false": {"model": tex("blight_tether")}, "spin=true": {"model": tex("blight_tether_spin")}}})

    # Items.
    for name in ("blight_ward", "blight_mortar", "blight_port", "blight_thorn", "blight_tether", "blight_shield"):
        save(os.path.join(ITEMS, name + ".json"), {"parent": tex(name)})
    save(os.path.join(ITEMS, "blight_turret.json"), {"parent": tex("blight_turret_item")})


if __name__ == "__main__":
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
    import fix_blight_studs  # photo booth grades 2026-12-07: dim studs, fill see-through plate corners
    fix_blight_studs.apply_all()
