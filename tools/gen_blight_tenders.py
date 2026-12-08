#!/usr/bin/env python3
"""rf211: the Tender sleeper panel (part 4, the Works, step 3; project file blight/blight-works-design.md section 8).

A sleeping Tender is a plating panel with its seams drawn in the Hive's light as a star of its Hive's symmetry (3 to 7
arms): the seams the panel splits along when it unfolds, its petals between them, a small core boss at the middle.
One base and one glow texture per arm count, a model each, a blockstate over arms. Run from the repository root:
python3 tools/gen_blight_tenders.py
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_blight_blocks import ITEMS, MODELS, STATES, TEX, lit, overlay_cube, save, tone  # noqa: E402
from gen_blight_works_blocks import NACRE_D, canvas, jit, rivet, tex  # noqa: E402


def sleeper(n):
    """The panel for n arms: a bevelled frame, a field split into n petals by deep seams from the middle out to the
    frame (lit), each petal bevelled toward its seams, a hex core boss lit at the middle, rivets at the corners."""
    base, glow = canvas(), canvas()
    noise = jit(300 + n)
    turn = math.pi / 2
    for y in range(16):
        for x in range(16):
            px, py = x + 0.5 - 8, y + 0.5 - 8
            edge = min(x, y, 15 - x, 15 - y)
            if edge == 0:
                t = 6.6 if (x == 0 or y == 0) else 1.2
            elif edge == 1:
                t = 4.4 if (x == 1 or y == 1) else 1.8
            else:
                r = math.hypot(px, py)
                a = math.atan2(py, px) - turn
                sector = 2 * math.pi / n
                off = a - round(a / sector) * sector  # angle from the nearest seam
                d = abs(math.sin(off) * r) if math.cos(off) > 0 else r  # distance from it
                if r < 2.2:
                    t = 0.6
                    glow.putpixel((x, y), lit(255 if r < 1.4 else 170))
                elif r < 3.2:
                    t = 5.6 - 1.6 * (py > 0)
                elif d < 0.75:
                    t = 0.4
                    glow.putpixel((x, y), lit(200 - 6 * r))
                elif d < 1.6:
                    t = 1.6
                    glow.putpixel((x, y), lit(40))
                else:
                    # The petal, lit from the top left and falling away toward its seams.
                    t = 3.4 + 0.5 * min(1.0, (d - 1.6) / 2.5) + (0.5 if px + py < -6 else 0)
            base.putpixel((x, y), tone(t + 0.16 * noise[y][x]))
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        rivet(base, x, y)
    base.putpixel((7, 1), NACRE_D)
    base.putpixel((8, 1), NACRE_D)
    return base, glow


def socket(n):
    """rf222: the same panel with its Tender out: the frame and the seam ribs stay, the petals are gone to a dark
    hollow, the ribs and the core socket only faintly lit (it waits for its Tender to fold back in)."""
    base, glow = canvas(), canvas()
    noise = jit(320 + n)
    turn = math.pi / 2
    for y in range(16):
        for x in range(16):
            px, py = x + 0.5 - 8, y + 0.5 - 8
            edge = min(x, y, 15 - x, 15 - y)
            if edge == 0:
                t = 6.6 if (x == 0 or y == 0) else 1.2
            elif edge == 1:
                t = 1.0 if (x == 1 or y == 1) else 4.0  # the frame's inner lip, shadowed from the top left
            else:
                r = math.hypot(px, py)
                a = math.atan2(py, px) - turn
                sector = 2 * math.pi / n
                off = a - round(a / sector) * sector
                d = abs(math.sin(off) * r) if math.cos(off) > 0 else r
                if r < 1.4:
                    t = 0.3
                    glow.putpixel((x, y), lit(70))
                elif r < 2.4:
                    t = 3.6
                elif d < 0.7:
                    t = 2.8  # a rib where a seam was
                    glow.putpixel((x, y), lit(34))
                else:
                    # The hollow, deeper toward the top left (in its frame's shadow).
                    t = 0.25 + 0.35 * min(1.0, (px + py + 12) / 18)
            base.putpixel((x, y), tone(t + 0.12 * noise[y][x]))
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        rivet(base, x, y)
    return base, glow


def vent():
    """rf222: a vent (a Tender's way through a wall): plating above, a low dark mouth below hung with a curtain of
    flexible strips, each lit faintly at its foot, the Hive's light deep inside. The same on every face."""
    base, glow = canvas(), canvas()
    noise = jit(360)
    for y in range(16):
        for x in range(16):
            edge = min(x, 15 - x)
            if y == 0 or edge == 0:
                t = 6.6 if (y == 0 or x == 0) else 1.2
            elif y < 6:
                t = 3.6 + (0.5 if x + y < 8 else 0)
            elif y == 6:
                t = 6.0  # the lintel's lip
            elif y == 7:
                t = 0.8  # its shadow
            elif edge == 1:
                t = 4.2 if x == 1 else 1.4  # the mouth's jambs
            else:
                strip = (x - 2) % 3
                if strip == 2:
                    t = 0.15  # a gap between strips: the dark inside
                    if y > 11:
                        glow.putpixel((x, y), lit(60))
                else:
                    t = (2.6, 1.8)[strip] - 0.1 * (y - 8)
                    if y == 15:
                        glow.putpixel((x, y), lit(110))
            base.putpixel((x, y), tone(t + 0.14 * noise[y][x]))
    for x, y in ((2, 2), (13, 2)):
        rivet(base, x, y)
    return base, glow


def main():
    out = lambda name: os.path.join(TEX, name + ".png")  # noqa: E731
    variants = {}
    for n in range(3, 8):
        b, g = sleeper(n)
        name = "blight_sleeper_%d" % n
        b.save(out(name))
        g.save(out(name + "_glow"))
        save(os.path.join(MODELS, name + ".json"), overlay_cube(tex(name), tex(name + "_glow"), tex(name)))
        variants["arms=%d,empty=false" % n] = {"model": tex(name)}
        b, g = socket(n)
        empty = "blight_sleeper_%d_empty" % n
        b.save(out(empty))
        g.save(out(empty + "_glow"))
        save(os.path.join(MODELS, empty + ".json"), overlay_cube(tex(empty), tex(empty + "_glow"), tex(empty)))
        variants["arms=%d,empty=true" % n] = {"model": tex(empty)}
    save(os.path.join(STATES, "blight_sleeper.json"), {"variants": variants})
    save(os.path.join(ITEMS, "blight_sleeper.json"), {"parent": tex("blight_sleeper_6")})
    b, g = vent()
    b.save(out("blight_vent"))
    g.save(out("blight_vent_glow"))
    import qa_booth_fixes   # photo booth 2026-12-07: a 3D mouth with a strip curtain, not a painted cube
    qa_booth_fixes.vent()
    save(os.path.join(STATES, "blight_vent.json"), {"variants": {"": {"model": tex("blight_vent")}}})
    save(os.path.join(ITEMS, "blight_vent.json"), {"parent": tex("blight_vent")})


if __name__ == "__main__":
    main()
