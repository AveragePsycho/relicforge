#!/usr/bin/env python3
"""Writes the shipped rune JSON (data/relicforge/relicforge/rune/<id>.json) and checks every shape:
drawable (no edge twice), small enough for a slate, and unlike every other rune from either end.
Edit the table here, not the JSON. Shapes are turn letters (core.rune.Stroke): w straight, q left,
a sharp left, d sharp right, e right."""
import json, os, sys

# id: (clause, type, shape, family, tier, requires_any, params)
RUNES = {
    # WHEN
    "ward":       ("when", "ward", "qaq", "", 0, [], {}),
    "far_ward":   ("when", "ward", "qaqw", "", 2, [], {"radius": 6}),
    "tripwire":   ("when", "tripwire", "ww", "", 0, [], {}),
    "pressure":   ("when", "pressure", "aa", "", 0, [], {}),
    "sight":      ("when", "sight", "wqw", "", 1, [], {}),
    "pulse":      ("when", "pulse", "qqqqq", "", 0, [], {}),
    "hearing":    ("when", "signal", "wdw", "", 0, [], {}),
    "struck":     ("when", "struck", "eae", "", 0, [], {}),
    "powered":    ("when", "powered", "wwqa", "wright", 0, [], {}),
    "stocked":    ("when", "stocked", "qwwq", "wright", 0, [], {}),
    "ripe":       ("when", "ripe", "aqwqa", "verdant", 0, [], {}),
    "and":        ("when", "and", "a", "", 0, [], {}),
    "not":        ("when", "not", "q", "", 0, [], {}),
    # WHEN, for flask seals only (rf114): the bearer, not a block
    "wounded":    ("when", "wounded", "dqdq", "", 0, [], {}),
    "casting":    ("when", "cast", "wqqw", "", 1, [], {}),
    "burning":    ("when", "burning", "eqwqe", "", 0, [], {}),
    # WHEN, for worn and flesh arrays only (armour and flesh awling): the bearer lands a blow
    "blow":       ("when", "hit", "dwe", "", 0, [], {}),
    # WHEN, Runeworks: how full what the face meets is
    "measure":    ("when", "measure", "eweq", "", 0, [], {}),
    # WHO
    "enemies":    ("who", "enemies", "dad", "", 0, [], {}),
    "monsters":   ("who", "monsters", "dwd", "", 0, [], {}),
    "players":    ("who", "players", "qqa", "", 0, [], {}),
    "animals":    ("who", "animals", "awe", "", 0, [], {}),
    "undead":     ("who", "undead", "dqd", "", 0, [], {}),
    "items":      ("who", "items", "wwew", "wright", 0, [], {}),
    "nearest":    ("who", "nearest", "w", "", 0, [], {}),
    "weakest":    ("who", "weakest", "ea", "", 0, [], {}),
    "strongest":  ("who", "strongest", "qd", "", 0, [], {}),
    "all":        ("who", "all", "aqa", "", 1, [], {}),
    # WHO, Runeworks ports: items like the framed ones
    "filter":     ("who", "filter", "dwqwd", "", 0, [], {}),
    "appraise":   ("who", "appraise", "dwqqwd", "", 1, [], {}),
    "cull":       ("who", "cull", "ewaawe", "", 1, [], {}),
    # WHAT
    "emit":       ("what", "emit", "qwq", "", 0, [], {}),
    "bolt":       ("what", "bolt", "wwqww", "", 1, ["projectile"], {}),
    "spike":      ("what", "spike", "adaa", "", 1, [], {}),
    "snare":      ("what", "snare", "eqe", "", 0, [], {}),
    "slow":       ("what", "slow", "qeeq", "", 0, [], {}),
    "pull":       ("what", "pull", "waa", "", 0, [], {}),
    "push":       ("what", "push", "wdd", "", 0, [], {}),
    "signal":     ("what", "signal", "awaw", "", 0, [], {}),
    "pulse_out":  ("what", "pulse_out", "wwe", "wright", 0, [], {}),
    "latch":      ("what", "latch", "wwaw", "wright", 0, [], {}),
    "shove":      ("what", "shove", "awwa", "wright", 1, ["element:force", "element:wind", "element:earth", "element:spatial"], {}),
    "ferry":      ("what", "ferry", "qwwwq", "wright", 0, [], {}),
    "harvest":    ("what", "harvest", "aeaea", "verdant", 0, [], {}),
    "sow":        ("what", "sow", "eaeqe", "verdant", 0, [], {}),
    "craft":      ("what", "craft", "adada", "wright", 2, [], {}),
    "kindle":     ("what", "kindle", "qqqq", "lapidary", 0, [], {}),
    "dose":       ("what", "dose", "qeqe", "", 0, ["brew"], {}),
    # WHAT, for worn and flesh arrays only: on the bearer
    "mend":       ("what", "mend", "wqwq", "", 0, [], {}),
    "harden":     ("what", "harden", "deed", "", 1, [], {}),
    "surge":      ("what", "surge", "wewe", "", 1, [], {}),
    # WHAT, Runeworks: module keystones, ports and grooves (core.rune.works)
    "crush":      ("what", "crush", "dwdwd", "", 0, [], {}),
    "wash":       ("what", "wash", "eqeqe", "", 0, [], {}),
    "sift":       ("what", "sift", "wawwa", "", 0, [], {}),
    "kiln":       ("what", "kiln", "qwqwq", "", 0, [], {}),
    "cistern":    ("what", "cistern", "awwwa", "", 0, [], {}),
    "anchor":     ("what", "anchor", "adwwda", "", 2, [], {}),
    "intake":     ("what", "intake", "wwaa", "", 0, [], {}),
    "outflow":    ("what", "outflow", "wwdd", "", 0, [], {}),
    "channel":    ("what", "channel", "www", "", 0, [], {}),
    "conduit":    ("what", "conduit", "wwww", "", 0, [], {}),
    # WHAT, Runeworks step 3: more modules, and the fluid groove
    "mill":       ("what", "mill", "eweqe", "", 0, [], {}),
    "press":      ("what", "press", "ddwdd", "", 0, [], {}),
    "mould":      ("what", "mould", "qwwqw", "", 0, [], {}),
    "chill":      ("what", "chill", "eaee", "", 1, [], {}),
    "still":      ("what", "still", "wqwqw", "", 1, [], {}),
    "cauldron":   ("what", "cauldron", "awdwa", "", 1, [], {}),
    "trough":     ("what", "trough", "wwwww", "", 0, [], {}),
    # WHAT, Runeworks step 4: gear work
    "etcher":     ("what", "etcher", "dqwqd", "", 1, [], {}),
    "reliquary":  ("what", "reliquary", "awqwa", "", 1, [], {}),
    # WHAT, Runeworks step 5: the world's work, and the port that picks things up
    "gather":     ("what", "gather", "wwee", "", 0, [], {}),
    "bore":       ("what", "bore", "dwdwwd", "", 1, [], {}),
    "reaper":     ("what", "reaper", "eqwqeq", "", 0, [], {}),
    # WHAT, Emblems: the Concord binds relics into an emblem
    "concord":    ("what", "concord", "aqwwqa", "", 1, [], {}),
    # WHAT, grand works (rf401): endgame Runeworks, carved with a Fabled awl or better (the rank is checked when carving)
    "gatehouse":  ("what", "gatehouse", "wqwwqw", "", 3, [], {}),
    "lodestar":   ("what", "lodestar", "eqwweq", "", 4, [], {}),
    "orrery":     ("what", "orrery", "qeqqeq", "", 3, [], {}),
    "wellspring": ("what", "wellspring", "wqeeqw", "", 3, [], {}),
    "reactor":    ("what", "reactor", "eqeqwe", "", 4, [], {}),
    "spire":      ("what", "spire", "wewqww", "", 3, [], {}),
    "aegis":      ("what", "aegis", "qwqqwq", "", 3, [], {}),
    "quickening": ("what", "quickening", "wqqwee", "", 3, [], {}),
    "garden": ("what", "garden", "eweqww", "", 3, [], {}),
    "demesne": ("what", "demesne", "qwewqe", "", 3, [], {}),
    "choir": ("what", "choir", "ewqqwe", "", 3, [], {}),
    "breach": ("what", "breach", "wqewqe", "", 4, [], {}),
    "apotheosis": ("what", "apotheosis", "qewwqe", "", 4, [], {}),
    "witness": ("what", "witness", "eqqweq", "", 4, [], {}),
    # HOW
    "amplify":    ("how", "amplify", "wawaw", "", 1, [], {}),
    "repeat":     ("how", "repeat", "qq", "", 1, [], {}),
    "delay":      ("how", "delay", "eww", "", 0, [], {}),
    "fork":       ("how", "fork", "aw", "", 1, [], {}),
    "lead":       ("how", "lead", "wwqq", "lapidary", 1, [], {}),
    "widen":      ("how", "widen", "dwa", "", 0, [], {}),
    "extend":     ("how", "extend", "qwe", "", 0, [], {}),
    "quicken":    ("how", "quicken", "ewq", "", 2, [], {}),
    "hidden":     ("how", "hidden", "dwdw", "lapidary", 0, [], {}),
    "every":      ("how", "every", "qaqd", "", 0, [], {}),
    # HOW, Runeworks ports
    "split":      ("how", "split", "wdaw", "", 0, [], {}),
    "overflow":   ("how", "overflow", "qwqe", "", 0, [], {}),
}

DIRS = [(1, 0), (1, -1), (0, -1), (-1, 0), (-1, 1), (0, 1)]
TURN = {"w": 0, "q": 1, "a": 2, "s": 3, "d": 4, "e": 5}
SWAP = {"q": "e", "e": "q", "a": "d", "d": "a", "w": "w"}

def canonical(s):
    r = "".join(SWAP[c] for c in reversed(s))
    return min(s, r)

def path(shape):
    p = [(0, 0)]; d = 0
    p.append((DIRS[d][0], DIRS[d][1]))
    for c in shape:
        d = (d + TURN[c]) % 6
        q, r = p[-1]
        p.append((q + DIRS[d][0], r + DIRS[d][1]))
    return p

def check():
    bad = []; seen = {}
    for rid, (clause, typ, shape, *_rest) in RUNES.items():
        pts = path(shape); edges = set()
        for a, b in zip(pts, pts[1:]):
            e = tuple(sorted([a, b]))
            if e in edges: bad.append(f"{rid}: {shape} retraces an edge")
            edges.add(e)
        qs = [q for q, r in pts]; rs = [r for q, r in pts]
        if max(qs) - min(qs) > 7 or max(rs) - min(rs) > 7: bad.append(f"{rid}: {shape} is too big for a slate")
        c = canonical(shape)
        if c in seen: bad.append(f"{rid}: {shape} reads like {seen[c]}")
        seen[c] = rid
    return bad

if __name__ == "__main__":
    problems = check()
    if problems:
        print("\n".join(problems)); sys.exit(1)
    out = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/data/relicforge/relicforge/rune")
    os.makedirs(out, exist_ok=True)
    for f in os.listdir(out):
        if f.endswith(".json"): os.remove(os.path.join(out, f))
    for rid, (clause, typ, shape, family, tier, req, params) in RUNES.items():
        o = {"clause": clause, "type": typ, "shape": shape}
        if family: o["family"] = family
        if tier: o["tier"] = tier
        if req: o["requires_any"] = req
        if params: o["params"] = params
        with open(os.path.join(out, rid + ".json"), "w") as fh:
            fh.write(json.dumps(o, indent=2) + "\n")
    print(f"{len(RUNES)} runes written")
