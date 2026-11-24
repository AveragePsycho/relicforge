#!/usr/bin/env python3
"""Item models for the Nether/End step 8 boss materials: the Dragon's Knot Scale and the Wither's Incinerator Ash.
Their flat sprites gave way to 3D models in the 2026-10-27 model pass (a stepped dragon scale lit along its keel with a
knotted cord round its root; a heap of ash with embers still alive in it), drawn in tools/gen_nether_end_models.py,
which this runs.

Run from the repo root: python3 tools/gen_boss_items.py
"""


def main():
    import gen_nether_end_models
    gen_nether_end_models.main()


if __name__ == '__main__':
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
