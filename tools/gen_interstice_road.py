"""Nether/End expansion step 6: Lattice Filings, cut from the Blight's plating on the Strands (design 4.5, 5.2).
Its flat sprite gave way to a 3D model in the 2026-10-27 model pass: a pinch of lit lattice shavings, drawn in
tools/gen_nether_end_models.py, which this runs.

Run from the repo root: python3 tools/gen_interstice_road.py
"""


def main():
    import gen_nether_end_models
    gen_nether_end_models.main()


if __name__ == "__main__":
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
