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


def main():
    out = lambda name: os.path.join(TEX, name + ".png")  # noqa: E731
    variants = {}
    for n in range(3, 8):
        b, g = sleeper(n)
        name = "blight_sleeper_%d" % n
        b.save(out(name))
        g.save(out(name + "_glow"))
        save(os.path.join(MODELS, name + ".json"), overlay_cube(tex(name), tex(name + "_glow"), tex(name)))
        variants["arms=%d" % n] = {"model": tex(name)}
    save(os.path.join(STATES, "blight_sleeper.json"), {"variants": variants})
    save(os.path.join(ITEMS, "blight_sleeper.json"), {"parent": tex("blight_sleeper_6")})


if __name__ == "__main__":
    main()
