"""
The Bloomed's wardrobe (approved sheet 2026-12-16: zombie-outbreak/infected-mockups/wardrobe/, script tools/wardrobe.py
there): the citizens the city's people were. One catalogue drives the close body (parts and dye materials written by
gen_infected.py) and the horde's far body (core/infected/BloomLod reads the generated BloomWardrobeData).

Clothes are dyed: their atlas materials are light grey and the renderer multiplies each by the body's own colour for that
slot (FacsimileModel, from core/infected/BloomDress), so one torso part per outfit covers every colour of it.

Dye slots (material inf_dye_<slot>):  top, top2 (its seams, buttons, camo), low, low2, shoe, hair, hat, acc (tie, scarf,
apron, the shirt under a coat, a bag).
"""
import os

DYES = ("top", "top2", "low", "low2", "shoe", "hair", "hat", "acc")

# Palettes: muted, worn, real-world.
TEES = [0x8C3B34, 0x2E3B5C, 0xD8D4C8, 0x7E7E80, 0x262428, 0x5E6438, 0xB08A36, 0x2F6A6A, 0x6A2A36, 0x7C9CB8,
        0xC08A94, 0x34503A, 0xA4552E, 0x8A7CA0, 0x4A4A50, 0xD6C8A6]
DENIM = [0x2E3E5E, 0x3E5478, 0x5E7898, 0x262830, 0x5A5C62, 0x24304A, 0x6E86A4, 0x3A4458]
TROUSERS = [0x2A2A2E, 0x4A4438, 0x6E6250, 0x3A3E4A, 0x5A5048, 0x8A7E66, 0x2E3A30, 0x4E3A2E]
SHIRTS = [0xD8D8D0, 0xA8BCD0, 0xD8C8C8, 0xC8CCB0, 0x7C8CA8, 0xE0D8C0, 0x9AA0A6, 0xB8A8C8]
SUITS = [0x2A2C34, 0x3A3A3E, 0x4A4A52, 0x2E3446, 0x5A5650, 0x3A2E2A]
TIES = [0x6A2028, 0x2A3E6A, 0x3A5A3A, 0x7A6A30, 0x4A2A4A]
DRESSES = [0x6A2A36, 0x2E4A6A, 0x3E5A3E, 0xB08A36, 0x2A2A30, 0x8A4A6A, 0x6E86A4, 0xA4552E, 0xD8C8A6, 0x5A3E6E]
PJS = [0x8AA0C0, 0xC0A0A8, 0x9AB094, 0xD8D0B8, 0x6E7EA4, 0xA08AA8]
ROBES = [0xE0DCD0, 0x8A6A5A, 0x3A4A6A, 0x8A2A34, 0xA8A8A0]
COATS = [0x4A4038, 0x2A2C30, 0x6E5A40, 0x3A4A3A, 0x5A2E2E, 0x8A7A62, 0x2E3446]
SCRUBS = [0x6E9CB4, 0x4E8A84, 0x3E5A86, 0x7A6A9A, 0x5E8A5E, 0x2E3A5A]
GOWNS = [0x9FC3C4, 0xA8B8C8, 0xC8C8C0, 0x9AB0A0]
WORK = [0x6C7A86, 0x5A6A7A, 0x7A6A5A, 0x4A5A6A, 0x8A8A7A]
OVERALLS = [0x6E5236, 0x3E4A5E, 0x5A5A4A, 0x4A3A2A]
HIVIS = [0xD8E040, 0xE08A30]
BOILER = [0x3E4A5E, 0xA4552E, 0x5A6A4A, 0x7A7A72, 0x2E3A5A]
CAMO = [0x5B6236, 0x8A7A56, 0x6A6A60, 0x4A4E36]
CARGO = [0x56603A, 0x6E6250, 0x4A4E44, 0x3A3A36]
METRO = [0x2F3E58, 0x3A3A40, 0x2E4A44]
WADERS = [0x2E3A2E, 0x4A4438, 0x2A2A2A]
SKIRTS = [0x2A2A30, 0x3A3E4A, 0x6A2A36, 0x5A5048, 0x2E4A6A, 0x8A7E66]
SHOES = [0x2A2420, 0x3A2E26, 0x5A4A3A, 0xD0CCC4, 0x262428, 0x6A3A2A]
SCARVES = [0x8C3B34, 0x2E3B5C, 0x5E6438, 0xB08A36, 0x6A2A36, 0x7E7E80]
APRONS = [0x5C4128, 0x2E4A3A, 0x6A2A36, 0x2E3B5C]
BAGS = [0x3A2E26, 0x2E3446, 0x262428, 0x5E6438]
UNDER = SHIRTS   # the shirt under a white coat

# Outfits. Index order is the save format (a body's seed picks by index): append, never reorder.
#   w: weight by city site     sleeve: rows of sleeve from the shoulder (11 long, 8 robe, 4 short, 0 none)
#   legs: trousers, shorts, skirt, dress, gown, bare        f: features (see torso_vox)      acc: the acc dye's palette
OUTFITS = [
    dict(id="tee_jeans", name="Tee and jeans", w=dict(home=5, shop=3, garage=2, office=1), top=TEES, low=DENIM, sleeve=4, legs="trousers"),
    dict(id="hoodie", name="Hoodie and joggers", w=dict(home=4, shop=2, garage=1), top=TEES, low=TROUSERS + [0x7E7E80], sleeve=11, legs="trousers", f=["hood", "pocket"]),
    dict(id="shirt_chinos", name="Shirt and chinos", w=dict(office=4, shop=2, home=1, penthouse=1), top=SHIRTS, low=TROUSERS, sleeve=11, legs="trousers", f=["buttons"]),
    dict(id="suit", name="Suit and tie", w=dict(office=5, penthouse=3), top=SUITS, low=None, sleeve=11, legs="trousers", f=["jacket", "tie"], acc=TIES),
    dict(id="blouse_skirt", name="Blouse and skirt", w=dict(office=3, shop=2, home=1), top=SHIRTS + TEES[:4], low=SKIRTS, sleeve=4, legs="skirt"),
    dict(id="dress", name="Dress", w=dict(home=2, penthouse=3, shop=1), top=DRESSES, low=None, sleeve=0, legs="dress"),
    dict(id="apron", name="Shop apron", w=dict(shop=5), top=TEES, low=TROUSERS, sleeve=4, legs="trousers", f=["apron"], acc=APRONS),
    dict(id="pyjamas", name="Pyjamas", w=dict(home=3), top=PJS, low=None, sleeve=11, legs="trousers", f=["buttons", "stripes"]),
    dict(id="robe", name="Bathrobe", w=dict(home=1, penthouse=3), top=ROBES, low=None, sleeve=8, legs="bare", f=["robe"]),
    dict(id="mechanic", name="Mechanic coverall", w=dict(garage=6), top=BOILER, low=None, sleeve=11, legs="trousers", f=["zip", "grease"]),
    dict(id="tank_shorts", name="Tank top and shorts", w=dict(home=2, garage=1), top=TEES, low=DENIM + TROUSERS[:3], sleeve=0, legs="shorts"),
    dict(id="winter_coat", name="Winter coat", w=dict(home=2, office=2, shop=1, penthouse=1), top=COATS, low=DENIM + TROUSERS, sleeve=11, legs="trousers", f=["coat", "scarf"], acc=SCARVES),
    dict(id="gown", name="Patient gown", w=dict(hospital=6), top=GOWNS, low=None, sleeve=4, legs="gown", f=["gown"]),
    dict(id="scrubs", name="Scrubs", w=dict(hospital=4), top=SCRUBS, low=None, sleeve=4, legs="trousers", f=["vneck"]),
    dict(id="white_coat", name="White coat", w=dict(hospital=2), top=[0xE4E2DA], low=TROUSERS, sleeve=11, legs="trousers", f=["labcoat"], acc=UNDER),
    dict(id="overalls", name="Workshirt and overalls", w=dict(industrial=4), top=WORK, low=OVERALLS, sleeve=11, legs="trousers", f=["bib"]),
    dict(id="hivis", name="Hi-vis and work trousers", w=dict(industrial=3, metro=1), top=HIVIS, low=TROUSERS, sleeve=4, legs="trousers", f=["hivis"]),
    dict(id="boiler", name="Boiler suit", w=dict(industrial=3, garage=1), top=BOILER, low=None, sleeve=11, legs="trousers", f=["zip"]),
    dict(id="fatigues", name="Fatigues", w=dict(military=6), top=CAMO, low=None, sleeve=11, legs="trousers", f=["camo", "vest"]),
    dict(id="off_duty", name="Off-duty tee and cargos", w=dict(military=3), top=[0x5B6236, 0x7E7E80, 0x262428, 0x8A7A56], low=CARGO, sleeve=4, legs="trousers", f=["tags"]),
    dict(id="metro", name="Metro coverall", w=dict(metro=4), top=METRO, low=None, sleeve=11, legs="trousers", f=["stripe"]),
    dict(id="commuter", name="Commuter coat", w=dict(metro=3), top=COATS, low=TROUSERS, sleeve=11, legs="trousers", f=["coat"]),
    dict(id="waders", name="Sewer waders", w=dict(sewer=5), top=WORK, low=WADERS, sleeve=11, legs="trousers", f=["bib"]),
]
SITES = ("home", "shop", "office", "penthouse", "garage", "industrial", "hospital", "military", "metro", "sewer")   # CitySite order after NONE
# Where a body with no site stamped is from, by strain (its city strain's own sites).
STRAIN_SITES = {"dweller": dict(home=5, shop=2, office=2, penthouse=1, garage=1), "ward": dict(hospital=1),
                "stack": dict(industrial=1), "bulwark": dict(military=1), "quill": dict(military=1),
                "blind": dict(metro=3, sewer=1)}
TONES = [0xF1D0B5, 0xE3B896, 0xD2A07A, 0xBC8460, 0x9E6A48, 0x7E5236, 0x603C26, 0x4A2E1E]
PALLOR = 0.3   # how far each tone is pulled toward the city's fungal pallor
HAIRS = ("short", "buzz", "bald", "long", "bun", "curly", "cap", "beanie")
HAIR_WEIGHTS = [5, 2, 1.2, 3, 1.5, 1.5, 1.2, 1]
HAIR_RGB = [0x1A1612, 0x3B2A1E, 0x6A4A2E, 0x8A3E1E, 0xC9A86A, 0x8E8A84, 0xD8D4CC, 0x5A3A8A]
HAIR_RGB_WEIGHTS = [4, 4, 3, 1.5, 2, 1.5, 0.6, 0.4]
HAT_RGB = [0x2E3B5C, 0x8C3B34, 0x262428, 0x5E6438, 0xB08A36, 0x7E7E80]
HARD_HATS = [0xD8B030, 0xE0E0D8, 0xE08A30]
ACCESSORIES = ("none", "glasses", "bag", "own")   # own: badge (office, shop), mask (hospital), tags (military), hard hat (industrial)
ACC_WEIGHTS = [5, 2, 2, 1.5]


# --------------------------------------------------------------------------------------------- voxels (mockup frames) --
import os
# Horde round 2 R6 (2026-12-19): the baked crowd wants no 1 px strips; patterns become patterned cloth materials
# (dye_top_camo, dye_top_stripes, dye_top_gown, dye_low_camo: tiled, tinted by the slot like plain cloth).
R6 = os.environ.get("R6", "1") == "1"


def torso_vox(o):
    """8 x 12 x 4, front z = 3, y up. Materials: dye_<slot>, skin, white, vest, stripe, dark, metal."""
    f = set(o.get("f", []))
    has_low = o["low"] is not None and o["legs"] in ("trousers", "shorts", "skirt")
    v = {}
    for x in range(8):
        for y in range(12):
            for z in range(4):
                fy = 11 - y                      # row from the top
                front, back = z == 3, z == 0
                m = "dye_top"
                hips = y <= 2
                if hips and has_low and "bib" not in f:
                    m = "dye_low"
                if "bib" in f and (hips or (front and y >= 3 and fy >= 2 and 2 <= x <= 5) or ((front or back) and x in (1, 6))):
                    m = "dye_low"
                if "jacket" in f and front:
                    if 2 <= x <= 5 and fy <= 2 or 3 <= x <= 4 and fy <= 6:
                        m = "white"
                    if "tie" in f and x in (3, 4) and 1 <= fy <= 7:
                        m = "dye_acc"
                if "labcoat" in f and front and 3 <= x <= 4:
                    m = "dye_acc"
                if "coat" in f and front and x in (3, 4):
                    m = "dark" if fy % 3 == 0 else "dye_top2"
                if "scarf" in f and fy <= 1:
                    m = "dye_acc"
                if "buttons" in f and front and x == 4 and fy % 2 == 1 and fy < 9 and not R6:
                    m = "dye_top2"
                if "zip" in f and front and x == 4 and fy < 10 and not R6:
                    m = "dye_top2"
                if "vneck" in f and front and fy <= 1 and 3 <= x <= 4:
                    m = "skin"
                if "gown" in f and (x + y) % 4 == 0:
                    m = "dye_top2" if not R6 else "dye_top_gown"
                if R6 and "gown" in f and m == "dye_top":
                    m = "dye_top_gown"
                if "gown" in f and back and 3 <= x <= 4:
                    m = "skin"
                if "hood" in f and back and fy <= 3:
                    m = "dye_top2"
                if "pocket" in f and front and 7 <= fy <= 9 and 2 <= x <= 5:
                    m = "dye_top2"
                if "apron" in f and front and fy >= 3 and 1 <= x <= 6:
                    m = "dye_acc"
                if "hivis" in f and fy in (6, 7):
                    m = "white"
                if "stripe" in f and (fy == 5 or (R6 and fy == 6)):
                    m = "stripe"
                if "stripes" in f and not hips and (R6 and m == "dye_top" or not R6 and x % 3 == 0):
                    m = "dye_top_stripes" if R6 else "dye_top2"
                if "camo" in f and (R6 and m == "dye_top" or not R6 and (x * 7 + y * 5 + z * 3) % 6 < 2):
                    m = "dye_top_camo" if R6 else "dye_top2"
                if "vest" in f and fy < 9 and (front or back) and 1 <= x <= 6:
                    m = "vest"
                if "robe" in f and front and x in (3, 4) and fy < 6:
                    m = "skin"
                if "robe" in f and fy == 8 and not R6:
                    m = "dye_top2"
                if "grease" in f and (x * 13 + y * 7 + z * 5) % 17 == 0 and not R6:
                    m = "dark"
                if "tags" in f and front and ((fy == 2 and x in (2, 5)) or (fy == 3 and x in (3, 4))) and not R6:
                    m = "metal"
                if o["legs"] == "dress" and hips:
                    m = "dye_top2"
                if front and fy == 0 and o["sleeve"] in (0, 4) and not f & {"jacket", "coat", "scarf"} and 3 <= x <= 4:
                    m = "skin"
                v[(x, y, z)] = m
    return v


def arm_cut(o):
    """The arm part an outfit wears: sleeve length and what's on the sleeve."""
    f = set(o.get("f", []))
    s = o["sleeve"]
    name = {11: "long", 8: "robe", 4: "short", 0: "bare"}[s]
    if "jacket" in f:
        name += "_cuff"
    elif "camo" in f:
        name += "_camo"
    elif "hivis" in f:
        name += "_band"
    return name


ARM_CUTS = sorted({arm_cut(o) for o in OUTFITS})


def arm_vox(cut):
    """4 x 12 x 4, y up (0 = the hand)."""
    s = {"long": 11, "robe": 8, "short": 4, "bare": 0}[cut.split("_")[0]]
    v = {}
    for x in range(4):
        for y in range(12):
            for z in range(4):
                m = "dye_top" if y >= 12 - s else "skin"
                if cut.endswith("_cuff") and (y == 12 - s or (R6 and y == 13 - s)):
                    m = "white"
                if cut.endswith("_band") and (y == 9 or (R6 and y == 8)):
                    m = "white"
                if cut.endswith("_camo") and m == "dye_top" and (R6 or (x * 7 + y * 5 + z * 3) % 6 < 2):
                    m = "dye_top_camo" if R6 else "dye_top2"
                v[(x, y, z)] = m
    return v


def leg_cut(o):
    f = set(o.get("f", []))
    return o["legs"] + ("_camo" if "camo" in f else "")


LEG_CUTS = sorted({leg_cut(o) for o in OUTFITS})


def leg_vox(cut):
    """4 x 12 x 4, y up (0 = the sole)."""
    kind = cut.split("_")[0]
    v = {}
    for x in range(4):
        for y in range(12):
            for z in range(4):
                fy = 11 - y
                if y <= 1:
                    m = "dye_shoe"
                elif kind == "trousers":
                    m = "dye_low"
                elif kind == "shorts":
                    m = "dye_low" if fy < 5 else "skin"
                elif kind == "skirt":
                    m = "dye_low" if fy < 5 else "skin"
                elif kind == "dress":
                    m = "dye_top2" if fy < 6 else "skin"
                else:   # gown, bare
                    m = "dye_top" if fy < 3 else "skin"
                if cut.endswith("_camo") and m == "dye_low" and (R6 or (x * 7 + y * 5 + z * 3) % 6 < 2):
                    m = "dye_low_camo" if R6 else "dye_low2"
                v[(x, y, z)] = m
    return v


# Wear: hair volume, hats, glasses, a mask (head, mockup head frame 8x8x8, front z = 7); a bag, a badge, tags (torso frame).
def wear_vox():
    out = {}
    out["long"] = ("head", {(x, y, -1): "dye_hair" for x in range(8) for y in range(2, 7)})
    out["bun"] = ("head", {(x, y, z): "dye_hair" for x in range(3, 6) for y in range(6, 9) for z in range(-2, 0)})
    curly = {}
    for x in range(-1, 9):
        for z in range(-1, 9):
            for y in (6, 7, 8):
                outside = x in (-1, 8) or z in (-1, 8) or y == 8
                # A solid shell: the old speckled one was 48 cubes, 1100+ verts (perf budget 2026-12-19).
                if outside and not (z == 8 and y < 8):
                    curly[(x, y, z)] = "dye_hair"
    out["curly"] = ("head", curly)
    cap = {(x, 8, z): "dye_hat" for x in range(8) for z in range(8)}
    cap.update({(x, 9, z): "dye_hat" for x in range(1, 7) for z in range(0, 7)})
    cap.update({(x, 8, z): "dye_hat" for x in range(1, 7) for z in range(8, 11)})
    out["cap"] = ("head", cap)
    out["beanie"] = ("head", {(x, y, z): "dye_hat" for x in range(-1, 9) for y in range(5, 9) for z in range(-1, 9)
                              if (x in (-1, 8) or z in (-1, 8) or y == 8) and (y >= 6 or z != 8) and not (z == 8 and y < 7)})
    out["hard_hat"] = ("head", {(x, y, z): "dye_hat" for x in range(-1, 9) for y in range(8, 10) for z in range(-1, 9)
                                if y == 8 or (0 <= x <= 7 and 0 <= z <= 7)})
    # thin grey rims round the eyes, a gap at the bridge (all dark, they read as one black bar across the face)
    glasses = {(x, 4, 8): "metal" for x in (0, 3, 4, 7)}
    glasses.update({(x, 5, 8): "metal" for x in range(0, 8) if x not in (3, 4)})
    glasses.update({(x, 5, z): "dark" for x in (-1, 8) for z in range(3, 8)})
    out["glasses"] = ("head", glasses)
    out["mask"] = ("head", {(x, y, 8): "mask" for x in range(1, 7) for y in range(1, 4)})
    out["bag"] = ("body", {(x, y, z): "dye_acc" for x in range(1, 7) for y in range(3, 10) for z in range(-3, 0)})
    badge = {(x, 11, 4): "dye_acc" for x in (2, 5)}
    badge.update({(x, y, 4): "dye_acc" for x, y in ((2, 10), (5, 10), (3, 9), (4, 9))})
    badge.update({(x, y, 4): "white" for x in (3, 4) for y in (7, 8)})
    out["badge"] = ("body", badge)
    out["tags"] = ("body", {(3, 8, 4): "metal", (4, 8, 4): "metal", (3, 9, 4): "metal", (2, 10, 4): "metal", (5, 10, 4): "metal"})
    return out


WEAR = wear_vox()
# Which "own" accessory each site's people carry.
OWN = dict(office="badge", shop="badge", hospital="mask", military="tags", industrial="hard_hat")


# --------------------------------------------------------------------------------------------- Java --
WARDROBE_JAVA = "src/main/java/com/jams/relicforge/core/infected/BloomWardrobeData.java"


def write_java(root):
    def arr(xs):
        return "{" + ", ".join(f"0x{v:06X}" for v in xs) + "}"

    def fl(xs):
        return "{" + ", ".join(f"{v}f" for v in xs) + "}"
    rows = []
    for i, o in enumerate(OUTFITS):
        w = [o["w"].get(s, 0) for s in SITES]
        f = set(o.get("f", []))
        rows.append(f'            new Outfit("{o["id"]}", "{arm_cut(o)}", "{leg_cut(o)}", {o["sleeve"]}, "{o["legs"]}", new int[]{{{", ".join(map(str, w))}}},\n'
                    f'                    new int[]{arr(o["top"])}, {("new int[]" + arr(o["low"])) if o["low"] else "null"}, '
                    f'{("new int[]" + arr(o["acc"])) if o.get("acc") else "null"}, {str("bib" in f).lower()})')
    strain = []
    for k, ws in STRAIN_SITES.items():
        strain.append(f'"{k}", new int[]{{{", ".join(str(ws.get(s, 0)) for s in SITES)}}}')
    src = f'''package com.jams.relicforge.core.infected;

/**
 * GENERATED by tools/gen_infected.py from tools/infected_wardrobe.py: do not edit. The Bloomed's wardrobe (approved
 * 2026-12-16): outfits with their weights by city site, palettes and cuts; skin tones, hair and accessories. Outfit order
 * is the save format (a body's seed picks by index).
 */
final class BloomWardrobeData {{
    private BloomWardrobeData() {{}}

    /**
     * @param arm, leg the cut of arm and leg part it wears (inf_arm_[cut], inf_leg_[cut])
     * @param sleeve   rows of sleeve from the shoulder (11 long, 4 short, 0 none)
     * @param legs     trousers, shorts, skirt, dress, gown or bare
     * @param weights  by city site, in CitySite order after NONE
     * @param low, acc palettes, or null (the low colour is then the top's; the acc colour its own default)
     * @param bib      the low colour runs up the front in a bib
     */
    record Outfit(String id, String arm, String leg, int sleeve, String legs, int[] weights, int[] top, int[] low, int[] acc, boolean bib) {{}}

    static final String[] DYES = {{{", ".join('"' + d + '"' for d in DYES)}}};
    static final Outfit[] OUTFITS = {{
{(","+chr(10)).join(rows)}
    }};
    static final java.util.Map<String, int[]> STRAIN_SITES = java.util.Map.of({", ".join(strain)});
    static final int[] TONES = {arr(TONES)};
    static final double PALLOR = {PALLOR};
    static final String[] HAIRS = {{{", ".join('"' + h + '"' for h in HAIRS)}}};
    static final double[] HAIR_WEIGHTS = {{{", ".join(map(str, HAIR_WEIGHTS))}}};
    static final int[] HAIR_RGB = {arr(HAIR_RGB)};
    static final double[] HAIR_RGB_WEIGHTS = {{{", ".join(map(str, HAIR_RGB_WEIGHTS))}}};
    static final int[] HAT_RGB = {arr(HAT_RGB)};
    static final int[] HARD_HATS = {arr(HARD_HATS)};
    static final int[] SHOES = {arr(SHOES)};
    static final int[] BAGS = {arr(BAGS)};
    static final String[] ACCESSORIES = {{{", ".join('"' + a + '"' for a in ACCESSORIES)}}};
    static final double[] ACC_WEIGHTS = {{{", ".join(map(str, ACC_WEIGHTS))}}};
    /** The "own" accessory by city site (CitySite order after NONE), "" for none. */
    static final String[] OWN = {{{", ".join('"' + OWN.get(s, "") + '"' for s in SITES)}}};
}}
'''
    path = os.path.join(root, WARDROBE_JAVA)
    with open(path, "w", newline="\n") as fh:
        fh.write(src)
