#!/usr/bin/env python3
"""rf208: draws PlanDump's whole Hive (Apex, Siphon, Foundry, conduits) on rolling land with the real textures.

  python3 hive_render.py <hive.txt> <out dir> [prefix]
    -> <prefix>hive.png     the whole Hive from above
    -> <prefix>apex.png     the Apex up close
    -> <prefix>siphon.png / <prefix>foundry.png   the other Works up close
    -> <prefix>plinth.png   the Apex's plinth cut open: the Heart in its sealed chamber
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import scene as S  # noqa: E402

A = {"aspect": 0}
SKY = ((34, 38, 56), (16, 14, 22))
PARTS = {
    "CHITIN": ("blight_chitin", {}), "FILL": ("blight_chitin", {}), "PLATE": ("blight_plating", A),
    "PILLAR": ("blight_pillar", {"axis": "y"}), "PILLAR_X": ("blight_pillar", {"axis": "x"}),
    "PILLAR_Z": ("blight_pillar", {"axis": "z"}), "GLYPH": ("blight_glyph", A), "GRILLE": ("blight_grille", A), "VENT": ("blight_vent", A),
    "TRUSS": ("blight_truss", A), "COMB": ("blight_comb", A), "LENS": ("blight_lens", dict(A, hanging="false")),
    "LENS_DOWN": ("blight_lens", dict(A, hanging="true")), "MEMBRANE": ("blight_membrane", A),
    "ROTOR": ("blight_rotor", {"axis": "y", "_spin": 20}), "STRUT": ("blight_strut", {"axis": "y"}),
    "STRUT_X": ("blight_strut", {"axis": "x"}), "STRUT_Z": ("blight_strut", {"axis": "z"}),
    "GANTRY": ("blight_gantry", {"half": "bottom"}), "GANTRY_TOP": ("blight_gantry", {"half": "top"}),
    "HEART": ("blight_heart", {}),
    "WARD": ("blight_ward", A), "TURRET": ("blight_turret", dict(A, _model="relicforge:block/blight_turret_item")),
    "MORTAR": ("blight_mortar", A), "PORT": ("blight_port", A), "THORN": ("blight_thorn", dict(A, phase=0)),
    "TETHER": ("blight_tether", dict(A, spin="false")), "SHIELD": ("blight_shield", A),
    "SPECIMEN": ("blight_membrane", A), "BODY": ("blight_plating", A),
}


def load(path):
    raw = {}
    for line in open(path):
        if line.startswith("#"):
            continue
        x, y, z, name = line.split()
        raw[(int(x), int(y), int(z))] = name
    sc = {}
    for p, name in raw.items():
        if name.startswith("minecraft:"):
            # Only land that touches open air or the Hive (not the bottom of the dump).
            if all(raw.get((p[0] + d[0], p[1] + d[1], p[2] + d[2]), "minecraft:" if n == "down" else "").startswith("minecraft:")
                   for n, d in S.DIRS.items()):
                continue
            sc[p] = (name, {"snowy": "false"} if name.endswith("grass_block") else {})
        elif name in PARTS:
            sc[p] = PARTS[name]
        else:
            sc[p] = (name, {})
    for p, (name, _) in list(sc.items()):
        if name == "PIPE":
            links = set()
            for d, (dx, dy, dz) in S.DIRS.items():
                q = sc.get((p[0] + dx, p[1] + dy, p[2] + dz))
                # As BlightPipeBlock.joins: pipes, struts end-on (rf215), the solid face of a Blight block.
                axis = "y" if dy else "x" if dx else "z"
                if q and (q[0] == "PIPE" or q[0] == "blight_pipe"
                          or (q[0] == "blight_strut" and q[1].get("axis") == axis)
                          or (q[0].startswith("blight_") and q[0] in S.OPAQUE)):
                    links.add(d)
            sc[p] = ("blight_pipe", {d: ("true" if d in links else "false") for d in S.DIRS})
        elif name == "MEMBRANE":
            pass
    # Struts join up (BlightStrutBlock.end): on into the next strut, a flange on a block, a collar in the air.
    ends = {"y": ((0, -1, 0), (0, 1, 0)), "x": ((-1, 0, 0), (1, 0, 0)), "z": ((0, 0, 1), (0, 0, -1))}
    for p, (name, props) in list(sc.items()):
        if name != "blight_strut":
            continue
        a = props["axis"]
        out = dict(props)
        for key, d in zip(("lo", "hi"), ends[a]):
            q = sc.get((p[0] + d[0], p[1] + d[1], p[2] + d[2]))
            out[key] = ("join" if q and ((q[0] == "blight_strut" and q[1].get("axis") == a) or q[0] == "blight_pipe")
                        else "foot" if q else "cap")
        sc[p] = (name, out)
    return sc


def near(sc, cx, cz, r, ymin=-99, ymax=999):
    out = {p: b for p, b in sc.items() if abs(p[0] - cx) <= r and abs(p[2] - cz) <= r and ymin <= p[1] <= ymax}
    # No land deep under the Work (the bottom of the dump would float under it).
    ys = [p[1] for p, b in out.items() if not b[0].startswith("minecraft:")]
    low = max(set(ys), key=ys.count) - 3 if ys else -99  # a little under its terrace floor (the commonest height)
    return {p: b for p, b in out.items() if not b[0].startswith("minecraft:") or p[1] >= low - 1}


def centre(sc, part):
    ps = [p for p, b in sc.items() if b[0] == part]
    return ps


def main(src, dst, prefix=""):
    os.makedirs(dst, exist_ok=True)
    sc = load(src)
    out = lambda n: os.path.join(dst, prefix + n)  # noqa: E731
    S.render(sc, out("hive.png"), S.Camera(yaw=225, pitch=38, scale=6), sky=SKY)
    S.render(near(sc, 0, 0, 16), out("apex.png"), S.Camera(yaw=225, pitch=18, scale=9), sky=SKY)
    # The other Works: the rotors over the Siphon's bore and the Foundry's bed mark them; tell them by height.
    rotors = [p for p, b in sc.items() if b[0] == "blight_rotor" and math.hypot(p[0], p[2]) > 10]
    groups = {}
    for p in rotors:
        groups.setdefault((round(p[0] / 4), round(p[2] / 4)), []).append(p)
    works = sorted(groups.values(), key=len, reverse=True)
    for ps in works[:2]:
        x, z = ps[0][0], ps[0][2]
        name = "siphon.png" if len(ps) >= 3 else "foundry.png"
        S.render(near(sc, x, z, 13), out(name), S.Camera(yaw=225, pitch=26, scale=16), sky=SKY)
    # The plinth cut open on the far side of a line through the Heart.
    cut = {p: b for p, b in near(sc, 0, 0, 14, -6, 7).items() if p[0] + p[2] <= 0}
    S.render(cut, out("plinth.png"), S.Camera(yaw=225, pitch=30, scale=18), sky=SKY)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else "")
