#!/usr/bin/env python3
"""Photo booth grades (Jams, 2026-12-07): on the Blight's defence blocks the nacre studs read as stray white dots, and
the chamfered plates left see-through corners wherever a plate covers a whole face. This pass, run after
gen_blight_works_blocks.py and gen_blight_defence_blocks.py (they call it), dims the studs to a violet-steel bolt and
fills the cut corners with the plate's darkest edge tone. It is idempotent.
"""
import os

import numpy as np
from PIL import Image

TEX = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets",
                   "relicforge", "textures", "block")
# Only the textures on the blocks Jams flagged; chitin, resin and glyph keep their nacre.
STUDDED = ("blight_lens_cradle", "blight_rotor", "blight_mortar", "blight_port", "blight_ward", "blight_ward_cap")
CORNERED = ("blight_lens_cradle", "blight_port", "blight_ward_cap")
BOLT_HI, BOLT_LO, EDGE = (74, 76, 106), (52, 53, 78), (10, 10, 18)


def fix(name):
    path = os.path.join(TEX, name + ".png")
    a = np.asarray(Image.open(path).convert("RGBA")).copy()
    r, g, b, al = (a[..., i].astype(int) for i in range(4))
    cream = (al > 0) & (r > 120) & (r >= b + 15) & (g > 100)
    lum = (r + g + b) / 3
    a[cream & (lum >= 190), :3] = BOLT_HI
    a[cream & (lum < 190), :3] = BOLT_LO
    if name in CORNERED:
        hole = al == 0
        a[hole] = (*EDGE, 255)
    Image.fromarray(a).save(path)


def apply_all():
    for n in STUDDED:
        fix(n)


if __name__ == "__main__":
    apply_all()
