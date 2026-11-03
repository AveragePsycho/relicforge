#!/usr/bin/env python3
"""Contact sheet of the alien lab's blocks (tools/gen_lab_blocks.py), two views each, the vat stacked.
Run from the repo root: python3 tools/lab_preview.py [out.png]"""
import sys, os
sys.path.insert(0, os.path.dirname(__file__))
import preview_models as pm

NAMES = ["house_alloy", "house_alloy_floor", "house_alloy_trim", "house_lamp", "specimen_vat", "rune_lathe", "glyph_loom",
         "assembly_cradle", "conduit_junction", "lens_array", "sample_rack", "lab_console", "pressure_tank", "grinder",
         "hopper_chute", "conveyor_belt", "line_valve", "line_valve_off"]


def m(name):
    mo = pm.resolve(pm.load(f"relicforge:block/{name}"))
    if "elements" not in mo:   # a vanilla cube parent: draw it as a cube
        tx = mo["textures"]
        side = tx.get("all") or tx.get("side")
        top = tx.get("all") or tx.get("end")
        mo = {"display": {}, "textures": {"s": side, "t": top}, "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {
            f: {"uv": [0, 0, 16, 16], "texture": "#t" if f in ("up", "down") else "#s"} for f in ("north", "south", "west", "east", "up", "down")}}]}
    return mo


def stacked():
    lo, up = m("specimen_vat_lower"), m("specimen_vat_upper")
    els = list(lo["elements"])
    for e in up["elements"]:
        e = dict(e, **{"from": [e["from"][0], e["from"][1] + 16, e["from"][2]], "to": [e["to"][0], e["to"][1] + 16, e["to"][2]]})
        els.append(e)
    tex = dict(lo["textures"]); tex.update(up["textures"])
    return {"display": {}, "textures": tex, "elements": els}


def main(out):
    three_q = {"rotation": [30, 225, 0], "scale": [0.8, 0.8, 0.8]}
    front = {"rotation": [20, 160, 0], "scale": [0.8, 0.8, 0.8]}
    cells = []
    for n in NAMES:
        if n == "specimen_vat":
            mo = stacked()
            fit, dy = pm.frame([mo], [three_q, front])
            kw = dict(fit=fit, dy=dy)
        else:
            mo = m(n)
            kw = {}
        cells.append((n, pm.render(mo, {}, three_q, 192, **kw)))
        cells.append(("front", pm.render(mo, {}, front, 192, **kw)))
    pm.sheet(cells, 4, 192, out, cell_bg=(30, 30, 36, 255), page_bg=(18, 18, 22, 255), text=(220, 222, 228, 255))
    print(out)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "tools/preview/lab_blocks.png")
