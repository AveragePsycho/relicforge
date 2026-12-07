#!/usr/bin/env python3
"""Flags the mechanical breaks of STYLE.md in en_us.json.

Usage:
  python3 tools/lang_style_check.py                 # summary per rule and key group
  python3 tools/lang_style_check.py relicforge.ponder   # list every hit under these key prefixes
  python3 tools/lang_style_check.py --strict relicforge.ponder   # exit 1 if any hit (for a pass that is done)
  python3 tools/lang_style_check.py --baseline     # CI: exit 1 on a hit not in the baseline, or a baseline line that
                                                   # no longer hits (take it out: the baseline only shrinks)
  python3 tools/lang_style_check.py --write-baseline   # rewrite the baseline from today's hits (only ever to shrink it)

It only catches what a pattern can see. Tense, "general rule first" and plain wording still need
a reader; see STYLE.md.
"""
import collections
import json
import pathlib
import re
import sys

LANG = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/relicforge/lang/en_us.json"
BASELINE = pathlib.Path(__file__).resolve().parent.parent / "src/test/resources/lang_style_baseline.txt"

# The workshop kiln is lowercase; the rune one is "Mana Kiln". Shift is a real key in screen hints; crouching is "sneak".
# Key prefixes whose lines are captions or tooltips (no semicolons, word limits).
CAPTION = ("relicforge.ponder.", "guide.relicforge.demo.")
TOOLTIP = ("tooltip.relicforge.",)
SUBTITLE = ("subtitles.",)
# Minigame shout-outs ("Perfect!", "Meltdown!") flash for a moment like a sound effect and keep their "!".
SHOUTS = ("screen.relicforge.workshop.", "screen.relicforge.alchemy.")

NAMES = ["Mana", "Stamina", "Conduit", "Cistern", "Intake", "Outflow",
         "Crude", "Tempered", "Resonant", "Fabled", "Mythic"]


def group(key):
    parts = key.split(".")
    return ".".join(parts[:2]) if parts[0] == "relicforge" else parts[0]


def words(s):
    return len(re.sub(r"§.", "", s).split())


def check(key, s):
    hits = []
    if key.startswith(SUBTITLE):
        return hits
    if re.search(r"\bround\b(?! (of|trip|robin|table|number|shape|ball|stone|ed))", s):
        hits.append("round -> around")
    if re.search(r"\bcrouch", s):
        hits.append("crouch -> sneak")
    if re.search(r"\bEpic\b", s):
        hits.append("Epic is not a rank")
    for n in NAMES:
        if re.search(r"(?<![\w{.])" + n.lower() + r"s?\b", s):
            hits.append("lowercase " + n)
    if not key.startswith(SHOUTS) and re.search(r"!|\.\.\.|…|—", s):
        hits.append("! ... or dash")
    for code in re.findall(r"§([0-9a-fk-o])", s):
        if code not in "6ec":
            hits.append("colour §" + code)
    if len(re.findall(r"§[6ec]", s)) > len(re.findall(r"§r", s)):
        hits.append("colour not closed with §r")
    if key.startswith(CAPTION + TOOLTIP):
        if ";" in s:
            hits.append("semicolon in caption/tooltip")
        if s.count(":") > 1:
            hits.append("more than one colon")
    if key.startswith(CAPTION) and not key.endswith((".header", ".title")) and "%s" not in s:
        limit = 20 if key.startswith("relicforge.ponder.build_") and ":" in s.split(".")[0] else 35
        if words(s) > limit:
            hits.append("caption over %d words" % limit)
    if key.startswith(TOOLTIP) and words(s) > 25:
        hits.append("tooltip over 25 words")
    return hits


def all_hits():
    data = json.loads(LANG.read_text(encoding="utf-8"))
    return sorted({"%s\t%s" % (k, h) for k, s in data.items() for h in check(k, s)})


def baseline(write):
    now = all_hits()
    if write:
        BASELINE.write_text("# Lang lines that broke a STYLE.md rule before CI checked them (tools/lang_style_check.py).\n"
                            "# key<TAB>rule. CI fails on a hit not listed here and on a line here that no longer hits.\n"
                            + "".join(h + "\n" for h in now), encoding="utf-8")
        print("%d hits written to %s" % (len(now), BASELINE))
        return
    old = {l for l in BASELINE.read_text(encoding="utf-8").splitlines() if l and not l.startswith("#")}
    new = [h for h in now if h not in old]
    gone = sorted(old - set(now))
    for h in new:
        print("NEW   " + h.replace("\t", "  -> "))
    for h in gone:
        print("FIXED " + h.replace("\t", "  -> ") + "   (take this line out of the baseline)")
    print("%d hits, %d new, %d fixed but still listed" % (len(now), len(new), len(gone)))
    if new or gone:
        sys.exit(1)


def main(argv):
    if "--baseline" in argv or "--write-baseline" in argv:
        return baseline("--write-baseline" in argv)
    strict = "--strict" in argv
    prefixes = [a for a in argv if not a.startswith("--")]
    data = json.loads(LANG.read_text(encoding="utf-8"))
    total = collections.Counter()
    per_group = collections.Counter()
    listed = 0
    for key, s in data.items():
        if prefixes and not key.startswith(tuple(prefixes)):
            continue
        hits = check(key, s)
        for h in hits:
            total[h] += 1
            per_group[group(key)] += 1
        if prefixes and hits:
            listed += 1
            print("%s\n  %s\n  -> %s" % (key, s, "; ".join(hits)))
    print("\n== hits by rule")
    for rule, n in total.most_common():
        print("%6d  %s" % (n, rule))
    if not prefixes:
        print("\n== hits by key group (top 25)")
        for g, n in per_group.most_common(25):
            print("%6d  %s" % (n, g))
    if strict and sum(total.values()):
        sys.exit(1)


if __name__ == "__main__":
    main(sys.argv[1:])
