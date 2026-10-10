#!/usr/bin/env python3
"""rf224: pictures of a Hold floor built as Works (HoldDump's output), with the real textures.

  java HoldDump seed index strain order hold.txt; python3 render.py hold.txt <out dir>
    -> floor.png       the whole floor from above, cut open at head height
    -> <room>.png      each kind of room up close, cut open on the near side
"""
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "blight_works_preview"))
import hive_render as H  # noqa: E402
import scene as S  # noqa: E402

SEAL = None
PARTS = dict(H.PARTS, RESIN=("blight_resin", {}), KNOT=("blight_knot", {}), SEAL=("blight_seal", {"open": "true", "kind": "down"}))


def load(path):
    rooms, raw = [], {}
    global SEAL
    for line in open(path):
        if line.startswith("# seal"):
            SEAL = tuple(int(v) for v in line.split()[2:])
            continue
        if line.startswith("# room"):
            _, _, t, x, y, z, rx, ry = line.split()
            rooms.append((t, int(x), int(y), int(z), int(rx), int(ry)))
            continue
        x, y, z, name = line.split()
        raw[(int(x), int(y), int(z))] = name
    sc = {}
    for p, name in raw.items():
        sc[p] = PARTS.get(name, (name, {}))
    for p, (name, _) in list(sc.items()):
        if name == "PIPE":
            links = set()
            for d, (dx, dy, dz) in S.DIRS.items():
                q = sc.get((p[0] + dx, p[1] + dy, p[2] + dz))
                if q and (q[0] in ("PIPE", "blight_pipe") or (q[0].startswith("blight_") and q[0] in S.OPAQUE)):
                    links.add(d)
            sc[p] = ("blight_pipe", {d: ("true" if d in links else "false") for d in S.DIRS})
    return rooms, sc


def main(src, dst):
    os.makedirs(dst, exist_ok=True)
    rooms, sc = load(src)
    floor_y = min(r[2] for r in rooms)
    # Plan view: everything up to head height over each room's own floor (walls cut off there, roofs gone).
    cut = {p: b for p, b in sc.items() if p[1] <= floor_y + 2}
    S.render(cut, os.path.join(dst, "floor.png"), S.Camera(yaw=200, pitch=70, scale=9), sky=H.SKY)
    if SEAL:
        # rf227: the seal down in its gate, beside the Knot.
        x, y, z = SEAL
        # The floor round it, the gate itself, and the Knot; the room's other fittings left out.
        part = {p: b for p, b in sc.items() if abs(p[0] - x) <= 5 and abs(p[2] - z) <= 5 and y - 1 <= p[1] <= y + 6
                and (p[1] <= y or (abs(p[0] - x) <= 1 and abs(p[2] - z) <= 1) or b[0] in ("blight_knot", "blight_comb"))}
        S.render(part, os.path.join(dst, "gate.png"), S.Camera(yaw=198, pitch=22, scale=40), sky=H.SKY)
    seen = set()
    for t, x, y, z, rx, ry in rooms:
        if t in seen:
            continue
        seen.add(t)
        r = rx + 3
        # Cut open on the camera's side, and its roof off.
        part = {p: b for p, b in sc.items() if abs(p[0] - x) <= r and abs(p[2] - z) <= r and y - 4 <= p[1] <= y + ry - 1
                and (p[0] - x) + (p[2] - z) <= 1}
        S.render(part, os.path.join(dst, t.lower() + ".png"), S.Camera(yaw=225, pitch=42, scale=26), sky=H.SKY)
        # rf233: the room from inside: only its near walls and its roof taken off, everything standing in it kept.
        hexd = lambda dx, dz: max(abs(dx), abs(dx * 0.5 + dz * 0.866), abs(dx * 0.5 - dz * 0.866))
        inner = {p: b for p, b in sc.items() if abs(p[0] - x) <= r and abs(p[2] - z) <= r and y - 4 <= p[1] <= y + ry - 1
                 and not ((p[0] - x) + (p[2] - z) > 1 and hexd(p[0] - x, p[2] - z) > rx - 0.6)
                 and not (p[1] >= y + ry - 2 and hexd(p[0] - x, p[2] - z) > rx - 1.5 and (p[0] - x) + (p[2] - z) > -3)}
        S.render(inner, os.path.join(dst, t.lower() + "_in.png"), S.Camera(yaw=225, pitch=48, scale=26), sky=H.SKY)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
