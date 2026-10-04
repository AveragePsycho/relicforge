"""
Generates the Facsimile's parts and skins.

Writes:
  src/main/resources/data/relicforge/relicforge/facsimile/<slot>/<id>.json   the part library (a datapack)
  src/main/resources/assets/relicforge/textures/entity/facsimile.png         the texture atlas
  src/main/java/com/jams/relicforge/core/facsimile/FacsimileAtlas.java       where each material sits on it

Geometry is in pixels (1/16 block), Y up, the body facing -Z (north) with its left on -X.
Limbs are written for the left side; the right side is mirrored in game. A growth grows along +Y,
out of the surface of whatever socket it lands on.

Run from the mod root:  py tools\\gen_facsimile.py   (needs Pillow:  py -m pip install pillow)
"""
import json
import math
import os
import random
import shutil

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "src/main/resources/data/relicforge/relicforge/facsimile")
TEXTURE = os.path.join(ROOT, "src/main/resources/assets/relicforge/textures/entity/facsimile.png")
ATLAS_JAVA = os.path.join(ROOT, "src/main/java/com/jams/relicforge/core/facsimile/FacsimileAtlas.java")

# ---------------------------------------------------------------------------------------------
# geometry helpers


def cube(fr, to, mat="skin", faces=None):
    c = {"from": [round(v, 3) for v in fr], "to": [round(v, 3) for v in to], "mat": mat}
    if faces:
        c["faces"] = faces
    return c


def bone(name, cubes, parent=None, pivot=(0, 0, 0), rot=(0, 0, 0), stretch=None, role="growth"):
    b = {"name": name}
    if parent:
        b["parent"] = parent
    b["pivot"] = [round(v, 3) for v in pivot]
    if any(rot):
        b["rot"] = [round(v, 3) for v in rot]
    if stretch:
        b["stretch"] = list(stretch)
    b["role"] = role
    b["cubes"] = cubes
    return b


def sock(bone_name, pos, rot=(0, 0, 0)):
    return {"bone": bone_name, "pos": [round(v, 3) for v in pos], "rot": [round(v, 3) for v in rot]}


def mirror_socket(s):
    return {"bone": s["bone"], "pos": [-s["pos"][0], s["pos"][1], s["pos"][2]], "rot": [s["rot"][0], -s["rot"][1], -s["rot"][2]]}


# growth socket rotations: local +Y pointing out of the surface
BACK, FRONT, LEFT, RIGHT = (90, 0, 0), (-90, 0, 0), (0, 0, 90), (0, 0, -90)


def torso_sockets(chest, pelvis, neck_y, shoulder, hip_x, back, front, sides, extra=None):
    """Standard torso sockets. shoulder = (bone, x, y); sides = (bone, x, y)."""
    s = {
        "neck": sock(chest, (0, neck_y, 0)),
        "shoulder_l": sock(shoulder[0], (-shoulder[1], shoulder[2], 0)),
        "hip_l": sock(pelvis, (-hip_x, 0.5, 0)),
        "tail": sock(pelvis, (0, 0, 0)),
        "back": sock(back[0], (0, back[1], back[2]), BACK),
        "chest": sock(front[0], (0, front[1], -front[2]), FRONT),
        "side_l": sock(sides[0], (-sides[1], sides[2], 0), LEFT),
    }
    s["shoulder_r"] = mirror_socket(s["shoulder_l"])
    s["hip_r"] = mirror_socket(s["hip_l"])
    s["side_r"] = sock(sides[0], (sides[1], sides[2], 0), RIGHT)
    if extra:
        s.update(extra)
    return s


PARTS = []


def part(slot, pid, weight=10, **kw):
    p = {"weight": weight}
    for key in ("provides", "requires_any", "excludes", "stats", "affinity", "attach", "mode", "plan", "skin", "attacks"):
        if key in kw and kw[key]:
            p[key] = kw[key]
    if "bones" in kw:
        p["bones"] = kw["bones"]
    if "sockets" in kw:
        p["sockets"] = kw["sockets"]
    PARTS.append((slot, pid, p))


def fingers(count, spread, length, base_y, thick=0.35, x0=None, z=0.0, mat="skin"):
    out = []
    xs = [((i - (count - 1) / 2) * spread if x0 is None else x0 + i * spread) for i in range(count)]
    for i, x in enumerate(xs):
        ln = length * (0.85 + 0.3 * ((i * 37) % 7) / 7)
        out.append(cube((x - thick, base_y - ln, z - thick), (x + thick, base_y, z + thick), mat))
    return out


# ---------------------------------------------------------------------------------------------
# plans

LIMB = lambda kind, upright=False, rot=(0, 0, 0): {"kind": kind, "upright": upright, "rot": list(rot)} if (upright or any(rot)) else {"kind": kind}

part("plan", "upright", 30, provides=["family:biped", "upright"],
     plan={"pitch": 0, "family": "biped", "limbs": {"shoulder": LIMB("arm"), "hip": LIMB("leg")}})
part("plan", "hunched", 20, provides=["family:biped", "hunched"],
     plan={"pitch": 32, "family": "biped",
           "limbs": {"shoulder": LIMB("arm", True, (12, 0, 0)), "hip": LIMB("leg", True)}})
part("plan", "crawler", 18, provides=["family:crawler"],
     plan={"pitch": 82, "family": "crawler",
           "limbs": {"shoulder": LIMB("arm", True, (-6, 18, 0)), "hip": LIMB("leg", True, (8, 14, 0))}})
part("plan", "dragger", 10, provides=["family:dragger", "legless"],
     plan={"pitch": 78, "family": "dragger",
           "limbs": {"shoulder": LIMB("arm", True, (72, 0, -10)), "hip": LIMB("none")}})
part("plan", "stacked", 7, provides=["family:biped", "stacked"],
     plan={"pitch": 0, "family": "biped", "chain": "stack", "segments": [2, 2],
           "limbs": {"shoulder": LIMB("arm"), "hip": LIMB("leg")},
           "extra_limbs": {"shoulder": LIMB("arm", False, (-50, 0, -10)), "hip": LIMB("none")}})
part("plan", "centipede", 8, provides=["family:many", "legless"],
     plan={"pitch": 90, "family": "many", "chain": "line", "segments": [3, 5],
           "limbs": {"shoulder": LIMB("arm", True, (0, 55, 0)), "hip": LIMB("none")},
           "extra_limbs": {"shoulder": LIMB("arm", True, (0, 55, 0)), "hip": LIMB("none")}})

# ---------------------------------------------------------------------------------------------
# torsos (root at the hips)

part("torso", "slender", 22, provides=["torso:plain"],
     bones=[bone("pelvis", [cube((-3.5, 0, -2), (3.5, 3, 2))], role="torso"),
            bone("chest", [cube((-4, 0, -2), (4, 9.5, 2)), cube((-4.6, 7.5, -2.2), (4.6, 9.8, 2.2))],
                 parent="pelvis", pivot=(0, 3, 0), stretch=(1.0, 1.12), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 9.8, ("chest", 4.6, 9.3), 2, ("chest", 5, 2), ("chest", 5.5, 2),
                           ("chest", 4, 4.5)))

ribs = [cube((-3.4, y, -1.8), (3.4, y + 0.9, 1.2)) for y in (1.4, 3.3, 5.2, 7.1)]
part("torso", "emaciated", 18, provides=["thin"], stats={"health": -4, "speed": 0.02}, affinity=["drain_stamina"],
     bones=[bone("pelvis", [cube((-3, 0, -1.5), (3, 3, 1.5))], role="torso"),
            bone("chest", [cube((-0.75, 0, 0.6), (0.75, 10, 1.6)), cube((-2.8, 0.4, -1.2), (2.8, 8.2, 0.8), "dark")] + ribs
                 + [cube((-4.5, 8.5, -1.6), (4.5, 10.5, 1.6))],
                 parent="pelvis", pivot=(0, 3, 0), stretch=(1.0, 1.15), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 10.5, ("chest", 4.5, 10), 2, ("chest", 6, 1.6), ("chest", 7, 1.8),
                           ("chest", 3.4, 5), extra={"cavity": sock("chest", (0, 4, 0.6), FRONT)}))

part("torso", "bloated", 12, provides=["heavy"], stats={"health": 12, "speed": -0.03, "armor": 2, "knockback": 0.2},
     affinity=["lobbed_flask", "element:corrosive"],
     bones=[bone("pelvis", [cube((-4, 0, -3), (4, 4, 3))], role="torso"),
            bone("gut", [cube((-5.5, 0, -5), (5.5, 8, 3.5)), cube((-0.6, 3, -5.25), (0.6, 4.2, -4.95), "dark")],
                 parent="pelvis", pivot=(0, 3, 0), stretch=(1.0, 1.1), role="torso"),
            bone("chest", [cube((-4.5, 0, -3), (4.5, 4, 3))], parent="gut", pivot=(0, 8, 0), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 4, ("chest", 5, 3.5), 2.5, ("gut", 4, 3.5), ("chest", 2, 3),
                           ("gut", 5.5, 4), extra={"belly": sock("gut", (0, 3, -5), FRONT)}))

vert = lambda: [cube((-0.5, 1, 1), (0.5, 2, 1.6), "bone"), cube((-0.5, 4, 1), (0.5, 5, 1.6), "bone")]
part("torso", "long_spine", 14, provides=["tall"], stats={"speed": 0.01}, affinity=["chain", "element:lightning"],
     bones=[bone("pelvis", [cube((-3, 0, -1.5), (3, 2.5, 1.5))], role="torso"),
            bone("spine1", [cube((-1, 0, -1), (1, 6, 1))] + vert(), parent="pelvis", pivot=(0, 2.5, 0), rot=(0, 0, 5),
                 stretch=(1.0, 1.2), role="torso"),
            bone("spine2", [cube((-1, 0, -1), (1, 6, 1))] + vert(), parent="spine1", pivot=(0, 6, 0), rot=(0, 0, -9),
                 stretch=(1.0, 1.2), role="torso"),
            bone("chest", [cube((-4, 0, -1.8), (4, 5, 1.8))], parent="spine2", pivot=(0, 6, 0), rot=(0, 0, 4), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 5, ("chest", 4.5, 4.5), 2, ("chest", 2.5, 1.8), ("chest", 2.5, 1.8),
                           ("spine2", 1, 3)))

part("torso", "hollow", 10, provides=["hollow"], stats={"health": -2}, affinity=["domain", "element:void"],
     bones=[bone("pelvis", [cube((-3.5, 0, -2), (3.5, 3, 2))], role="torso"),
            bone("chest", [cube((-3.5, 0, 0.8), (3.5, 10, 2)), cube((-3.5, 0, -2), (-2.2, 10, 0.8)),
                           cube((2.2, 0, -2), (3.5, 10, 0.8)), cube((-4.5, 8.5, -2), (4.5, 10.5, 2)),
                           cube((-2.2, 0, -2), (2.2, 1.5, 0.8)), cube((-2.2, 1.5, -0.4), (2.2, 8.5, 0.8), "dark")],
                 parent="pelvis", pivot=(0, 3, 0), stretch=(1.0, 1.1), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 10.5, ("chest", 4.5, 10), 2, ("chest", 5, 2), ("chest", 9, 2),
                           ("chest", 3.5, 5), extra={"cavity": sock("chest", (0, 4.5, 0.2), FRONT)}))

part("torso", "twisted", 10, provides=["twisted"], affinity=["sweeping_arc", "element:psychic"],
     bones=[bone("pelvis", [cube((-3.5, 0, -2), (3.5, 3, 2))], rot=(0, -12, 0), role="torso"),
            bone("chest", [cube((-4, 0, -2), (4, 9, 2)), cube((-4.6, 7, -2.2), (-2.4, 9.6, 2.2))],
                 parent="pelvis", pivot=(0, 3, 0), rot=(8, 38, -6), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 9, ("chest", 4.5, 8.5), 2, ("chest", 5, 2), ("chest", 5, 2),
                           ("chest", 4, 4.5), extra={"neck": sock("chest", (0, 9, 0), (0, -34, 0))}))

# ---------------------------------------------------------------------------------------------
# heads (root at the neck socket)

NECK = lambda h=3, stretch=(1.0, 1.6): bone("neck", [cube((-1, 0, -1), (1, h, 1))], role="neck", stretch=stretch)
CROWN = lambda y, b="head": {"crown": sock(b, (0, y, 0))}

part("head", "blank", 16, provides=["faceless"], affinity=["invisibility"],
     bones=[NECK(), bone("head", [cube((-3.5, 0, -3.5), (3.5, 9, 3.5)), cube((-2.5, -0.5, -3.2), (2.5, 1, 2))],
                         parent="neck", pivot=(0, 3, 0), role="head")],
     sockets=CROWN(9))

EYES = [(-2.5, 5.6, 1.7), (0.4, 6.2, 1.2), (2.2, 4.6, 1.9), (-1.4, 2.9, 1.3), (1.3, 2.0, 1.0), (-3.0, 1.6, 0.9), (3.0, 7.0, 1.0)]
part("head", "many_eyes", 14, provides=["eyes"], affinity=["beam", "element:psychic"],
     bones=[NECK(), bone("head", [cube((-4, 0, -4), (4, 8, 4))]
                         + [cube((x - s / 2, y - s / 2, -4.45), (x + s / 2, y + s / 2, -3.55), "eye") for x, y, s in EYES],
                         parent="neck", pivot=(0, 3, 0), role="head")],
     sockets=CROWN(8))

part("head", "vertical_mouth", 12, provides=["mouth"], affinity=["drain_mana", "element:blood"],
     bones=[NECK(), bone("head", [cube((-3.5, 0, -3.5), (3.5, 9, 3.5)),
                                  cube((-1.3, 0.8, -3.8), (1.3, 8.2, -3.45), "skin", {"north": "mouth_vertical"})],
                         parent="neck", pivot=(0, 3, 0), role="head")],
     sockets=CROWN(9))

# A head that's on wrong (backwards, upside down) keeps an upright "head" bone sat on the neck, so it
# looks and turns the right way, and hangs its turned-round face on a child bone that turns with it.
# (Turning the head bone itself flips its axes: an upside-down head turned left when it meant right,
# nodded the wrong way, and floated off a stretched neck, its pivot riding the stretch.)
part("head", "backwards", 10, provides=["backwards"], affinity=["blink"],
     bones=[NECK(), bone("head", [], parent="neck", pivot=(0, 3, 0), role="head"),
            bone("face", [cube((-4, -4, -4), (4, 4, 4), "skin", {"north": "face_human"})],
                 parent="head", pivot=(0, 4, 0), rot=(0, 180, 0), role="face")],
     sockets=CROWN(8))

part("head", "upside_down", 10, provides=["inverted"], affinity=["confuse"],
     bones=[NECK(), bone("head", [], parent="neck", pivot=(0, 3, 0), role="head"),
            bone("face", [cube((-4, -4, -4), (4, 4, 4), "skin", {"north": "face_human"})],
                 parent="head", pivot=(0, 4, 0), rot=(0, 0, 180), role="face")],
     sockets=CROWN(8))

part("head", "long_neck", 12, provides=["long_neck"], affinity=["beam"], attacks=["lunge"],
     bones=[bone("neck1", [cube((-0.9, 0, -0.9), (0.9, 6, 0.9))], rot=(-10, 0, 0), stretch=(1.0, 1.4), role="neck"),
            bone("neck2", [cube((-0.9, 0, -0.9), (0.9, 6, 0.9))], parent="neck1", pivot=(0, 6, 0), rot=(16, 0, 6),
                 stretch=(1.0, 1.4), role="neck"),
            bone("neck3", [cube((-0.9, 0, -0.9), (0.9, 6, 0.9))], parent="neck2", pivot=(0, 6, 0), rot=(-8, 0, -10),
                 stretch=(1.0, 1.4), role="neck"),
            bone("head", [cube((-2.8, 0, -3), (2.8, 6.5, 3), "skin", {"north": "face_human"})],
                 parent="neck3", pivot=(0, 6, 0), rot=(2, 0, 4), role="head")],
     sockets=CROWN(6.5))

# A lamprey: a long neck of ringed links ending in a round mouth of teeth, carried forward. It
# draws back and shoots out to bite (the "lunge" move).
lamprey = [bone("neck1", [cube((-1.3, 0, -1.3), (1.3, 4, 1.3)), cube((-1.5, 3, -1.5), (1.5, 4, 1.5), "muscle")],
                rot=(-25, 0, 0), stretch=(1.0, 1.2), role="neck")]
for i, (rx, rz) in enumerate([(-18, 4), (-14, -6), (-10, 5), (-8, -3)]):
    lamprey.append(bone(f"neck{i + 2}", [cube((-1.2 + 0.1 * i, 0, -1.2 + 0.1 * i), (1.2 - 0.1 * i, 4, 1.2 - 0.1 * i)),
                                         cube((-1.4 + 0.1 * i, 3, -1.4 + 0.1 * i), (1.4 - 0.1 * i, 4, 1.4 - 0.1 * i), "muscle")],
                        parent=f"neck{i + 1}", pivot=(0, 4, 0), rot=(rx, 0, rz), stretch=(1.0, 1.2), role="neck"))
ring = [cube((-2.6, 0, -2.6), (2.6, 3.2, 2.6), "skin", {"up": "dark"})]
for k in range(8):
    import math as _m
    a = k * _m.pi / 4
    x, z = 1.9 * _m.cos(a), 1.9 * _m.sin(a)
    ring.append(cube((x - 0.35, 3.2, z - 0.35), (x + 0.35, 4.6 - 0.4 * (k % 2), z + 0.35), "teeth"))
lamprey.append(bone("head", ring, parent="neck5", pivot=(0, 4, 0), rot=(-20, 0, 0), role="head"))
part("head", "lamprey", 8, provides=["lamprey", "mouth", "faceless"], affinity=["lifesteal", "drain_stamina", "element:blood"],
     attacks=["lunge"], stats={"attack": 1}, bones=lamprey, sockets={})

finger_bones = []
for i, x in enumerate((-2.2, -0.75, 0.75, 2.2)):
    finger_bones.append(bone(f"f{i}", [cube((-0.65, 0, -0.65), (0.65, 6 + (i % 2), 0.65))], parent="palm",
                             pivot=(x, 6.5, 0), rot=(-8 - 3 * i, 0, -x * 2.5), stretch=(1.0, 1.3), role="twitch"))
    finger_bones.append(bone(f"f{i}b", [cube((-0.6, 0, -0.6), (0.6, 4, 0.6))], parent=f"f{i}",
                             pivot=(0, 6 + (i % 2), 0), rot=(-28, 0, 0), role="twitch"))
part("head", "hand_head", 8, provides=["hand_head", "faceless"], affinity=["touch", "element:force"],
     bones=[NECK(4), bone("palm", [cube((-3, 0, -1.2), (3, 6.5, 1.2), "skin", {"north": "palm"})], parent="neck",
                          pivot=(0, 4, 0), role="head")]
     + finger_bones
     + [bone("thumb", [cube((-0.7, 0, -0.7), (0.7, 5, 0.7))], parent="palm", pivot=(-3, 2, 0), rot=(-10, 0, 45), role="twitch")],
     sockets={})

part("head", "grin", 12, provides=["grin"], affinity=["cone", "element:fire"],
     bones=[NECK(), bone("head", [cube((-4, 0, -4), (4, 8, 4), "skin", {"north": "face_grin"})], parent="neck",
                         pivot=(0, 3, 0), role="head")],
     sockets=CROWN(8))

part("head", "mask", 10, provides=["mask", "faceless"], affinity=["phase", "invisibility"],
     bones=[NECK(), bone("head", [cube((-3.5, 0, -3.5), (3.5, 8.5, 3.5)),
                                  cube((-3.3, 0.6, -3.95), (3.3, 8, -3.5), "mask", {"north": "mask"})],
                         parent="neck", pivot=(0, 3, 0), role="head")],
     sockets=CROWN(8.5))

part("head", "slack_jaw", 12, provides=["mouth"], affinity=["drain_stamina", "lifesteal"],
     bones=[NECK(), bone("head", [cube((-3.5, 3, -3.5), (3.5, 9, 3.5), "skin", {"north": "eyes_only"}),
                                  cube((-3, 1.5, -3.2), (3, 3, 1), "dark"),
                                  cube((-3, 2.2, -3.6), (3, 3, -3.2), "teeth")],
                         parent="neck", pivot=(0, 3, 0), role="head"),
            bone("jaw", [cube((-3, -1.5, -4.5), (3, 0, 0), "skin", {"up": "gum"}),
                         cube((-2.8, 0, -4.4), (2.8, 0.8, -3.8), "teeth")],
                 parent="head", pivot=(0, 3, 1), rot=(42, 0, 0), role="jaw")],
     sockets=CROWN(9))

# Split down the middle: two halves of a face hinged at the neck, parted, with a gullet between
# them, teeth along both cut edges and a tongue lolling out. The halves part wider as it works its jaws.
def split_half(side):
    s_ = -1 if side == "l" else 1
    x_in, x_out = 0.0, s_ * 3.7
    lo, hi = min(x_in, x_out), max(x_in, x_out)
    inner = "east" if side == "l" else "west"
    cubes = [cube((lo, 0, -4), (hi, 8, 4), "skin", {"north": "face_half_" + side, inner: "gum"})]
    for i, (y, ln) in enumerate([(0.8, 0.9), (2.3, 1.3), (3.9, 0.8), (5.4, 1.2), (6.8, 0.7)]):
        z0 = -3.7 + (i % 2) * 0.4
        x0, x1 = (-0.1, ln) if side == "l" else (-ln, 0.1)
        cubes.append(cube((x0, y, z0), (x1, y + 0.9, z0 + 0.7), "teeth"))
        cubes.append(cube((x0, y + 0.4, z0 + 2.6), (x1, y + 1.2, z0 + 3.2), "teeth"))
    return bone("half_" + side, cubes, parent="head", pivot=(s_ * 0.3, 0, 0), rot=(0, 0, -s_ * 11), role="split_" + side)


part("head", "split", 8, provides=["mouth", "split"], affinity=["lifesteal", "element:blood"],
     bones=[NECK(), bone("head", [cube((-1.2, 0.2, -3.0), (1.2, 5.6, 3.0), "dark"), cube((-3.4, 0, -3.6), (3.4, 0.8, 3.6), "skin",
                                                                                   {"up": "gum"})],
                         parent="neck", pivot=(0, 3, 0), role="head"),
            split_half("l"), split_half("r"),
            bone("tongue", [cube((-1, -0.5, -5.5), (1, 0.5, 0), "muscle")], parent="head", pivot=(0, 1.3, -1), rot=(-28, 0, 0),
                 role="tongue")],
     sockets={"crown": sock("half_l", (-1.8, 8, 0))})


# Split on the slant: a cut from the lower left corner to the upper right, the top lifting away on
# a hinge at the right, gums along the cut and jagged teeth spilling out of it every which way.
def rent_head():
    r = random.Random(4517)
    lower, upper, teeth = [], [], []
    for i in range(8):
        x0, x1, top = -4 + i, -3 + i, i + 0.5
        if top > 0.6:
            lower.append(cube((x0, 0, -4), (x1, top, 4), "skin", {"up": "gum"}))
        upper.append(cube((x0 - 4, top - 8 + 0.15, -4), (x1 - 4, 0, 4), "skin", {"down": "gum"}))   # lid frame: pivot (4, 8)
        if top > 1.2:
            lower.append(cube((x0 + 0.1, top - 1.1, -3.4), (x1 - 0.1, top, 3.4), "dark"))
    lower.append(cube((1.2, 1.6, -4.05), (3.0, 3.4, -3.95), "eye"))
    upper.append(cube((-7.2, -2.7, -4.05), (-5.4, -0.9, -3.95), "eye"))
    for i in range(1, 8):
        # From the lower gum, up and out of the mouth.
        for k in range(1 + (i % 2)):
            ln = r.uniform(1.4, 3.2)
            teeth.append(bone(f"tooth_lo{i}_{k}", [cube((-0.3, 0, -0.3), (0.3, ln, 0.3), "teeth")], parent="head",
                              pivot=(-3.5 + i, i + 0.4, -3.3 + k * 1.8), rot=(r.uniform(-55, -20), 0, r.uniform(-30, 30)),
                              role="teeth"))
        # From the lid's gum, hanging down and out.
        ln = r.uniform(1.2, 2.8)
        teeth.append(bone(f"tooth_up{i}", [cube((-0.3, -ln, -0.3), (0.3, 0, 0.3), "teeth")], parent="lid",
                          pivot=(-7.5 + i, i + 0.6 - 8, -3.2 + (i % 3) * 0.9), rot=(r.uniform(20, 50), 0, r.uniform(-35, 35)),
                          role="teeth"))
    return ([NECK(), bone("head", lower, parent="neck", pivot=(0, 3, 0), role="head"),
             bone("lid", upper, parent="head", pivot=(4, 8, 0), rot=(0, 0, -12), role="hinge")] + teeth)


part("head", "rent", 8, provides=["mouth", "rent"], affinity=["drain_stamina", "element:blood"],
     bones=rent_head(), sockets={"crown": sock("lid", (-6, 0, 0))})

# A borrowed head: a person's, cube for cube, its face taken from whoever it last hunted (the
# renderer draws "player_head" and "player_hat" with that player's skin; until it has one, it's bare).
part("head", "borrowed", 6, provides=["borrowed", "face"], affinity=["puppet", "swap"],
     bones=[NECK(), bone("head", [cube((-4, 0, -4), (4, 8, 4), "player_head"),
                                  cube((-4.5, -0.5, -4.5), (4.5, 8.5, 4.5), "player_hat")],
                         parent="neck", pivot=(0, 3, 0), role="head")],
     sockets=CROWN(8.5))

# ---------------------------------------------------------------------------------------------
# arms (left; hang from the shoulder)


def hand(name, parent, y, palm_w=1.4, finger_count=3, finger_len=4.5, thick=0.35, mat="skin", role="end"):
    cubes = [cube((-palm_w, -3.5, -0.6), (palm_w, 0, 0.6), mat)]
    cubes += fingers(finger_count, palm_w * 2 / max(1, finger_count), finger_len, -3.5, thick, mat=mat)
    cubes.append(cube((-palm_w - 0.6, -5, -0.4), (-palm_w + 0.1, -2, 0.4), mat))
    return bone(name, cubes, parent=parent, pivot=(0, y, 0), role=role)


part("arm", "gaunt", 25, affinity=["touch"], stats={"attack": 0.5},
     bones=[bone("upper", [cube((-1, -12, -1), (1, 0, 1))], rot=(0, 0, -5), stretch=(1.0, 1.2), role="upper"),
            bone("lower", [cube((-0.9, -12, -0.9), (0.9, 0, 0.9))], parent="upper", pivot=(0, -12, 0), rot=(6, 0, 0),
                 stretch=(1.0, 1.25), role="lower"),
            hand("hand", "lower", -12, finger_len=4.5)])

part("arm", "extra_joint", 14, provides=["jointed"], affinity=["dash_strike"],
     bones=[bone("upper", [cube((-0.9, -9, -0.9), (0.9, 0, 0.9))], rot=(0, 0, -6), stretch=(1.0, 1.15), role="upper"),
            bone("mid", [cube((-0.85, -9, -0.85), (0.85, 0, 0.85))], parent="upper", pivot=(0, -9, 0), rot=(-28, 0, 0),
                 stretch=(1.0, 1.15), role="lower"),
            bone("low", [cube((-0.8, -9, -0.8), (0.8, 0, 0.8))], parent="mid", pivot=(0, -9, 0), rot=(44, 0, 0),
                 stretch=(1.0, 1.15), role="lower"),
            hand("hand", "low", -9, finger_len=4)])

part("arm", "swollen", 12, provides=["swollen"], stats={"attack": 3, "health": 3, "speed": -0.015},
     affinity=["burst_damage", "ground_eruption", "element:force"],
     bones=[bone("upper", [cube((-2.5, -10, -2.5), (2.5, 0, 2.5))], rot=(0, 0, -12), role="upper"),
            bone("lower", [cube((-3, -10, -3), (3, 0, 3))], parent="upper", pivot=(0, -10, 0), rot=(10, 0, 0), role="lower"),
            bone("hand", [cube((-3.2, -5, -2.2), (3.2, 0, 2.2))] + fingers(4, 1.6, 3.5, -5, 0.8),
                 parent="lower", pivot=(0, -10, 0), role="end")])

part("arm", "mantis", 8, provides=["mantis"], excludes=["family:crawler", "family:many", "family:dragger"],
     stats={"attack": 1.5}, affinity=["sweeping_arc", "element:void"],
     bones=[bone("upper", [cube((-0.8, -10, -0.8), (0.8, 0, 0.8))], rot=(70, 0, -8), role="upper"),
            bone("lower", [cube((-0.7, -11, -0.7), (0.7, 0, 0.7))], parent="upper", pivot=(0, -10, 0), rot=(-135, 0, 0),
                 stretch=(1.0, 1.3), role="lower"),
            bone("claw", [cube((-0.3, -6, -0.6), (0.3, 0, 0.6), "bone")], parent="lower", pivot=(0, -11, 0), rot=(45, 0, 0),
                 role="end")])

part("arm", "bone_arm", 10, provides=["bony"], stats={"attack": 1, "health": -2}, affinity=["terrain_spikes", "element:void"],
     bones=[bone("upper", [cube((-1, -11, -1), (1, 0, 1))], rot=(0, 0, -4), role="upper"),
            bone("lower", [cube((-0.6, -12, -0.6), (0.6, 0, 0.6), "bone"), cube((0.2, -12, -0.5), (0.8, 0, 0.1), "bone")],
                 parent="upper", pivot=(0, -11, 0), rot=(8, 0, 0), stretch=(1.0, 1.2), role="lower"),
            hand("hand", "lower", -12, finger_count=3, finger_len=5, thick=0.3, mat="bone")])

many = [cube((-1.6, -3.5, -0.6), (1.6, 0, 0.6))]
spread = [bone(f"f{i}", [cube((-0.3, -5 - (i % 3), -0.3), (0.3, 0, 0.3))], parent="hand", pivot=(-1.5 + i * 0.5, -3.5, 0),
               rot=(0, 0, -30 + i * 10), role="twitch") for i in range(7)]
part("arm", "many_fingers", 10, provides=["fingers"], affinity=["chain", "split_cast"],
     bones=[bone("upper", [cube((-1, -12, -1), (1, 0, 1))], rot=(0, 0, -5), stretch=(1.0, 1.15), role="upper"),
            bone("lower", [cube((-0.9, -12, -0.9), (0.9, 0, 0.9))], parent="upper", pivot=(0, -12, 0), rot=(5, 0, 0),
                 role="lower"),
            bone("hand", many, parent="lower", pivot=(0, -12, 0), role="end")] + spread)

# Blade arms: the forearm ends in a long flat blade of bone instead of a hand ("blade" move).
part("arm", "blade", 9, provides=["blade"], stats={"attack": 2}, affinity=["sweeping_arc", "shred"], attacks=["blade"],
     bones=[bone("upper", [cube((-1, -11, -1), (1, 0, 1))], rot=(0, 0, -6), stretch=(1.0, 1.15), role="upper"),
            bone("lower", [cube((-0.9, -10, -0.9), (0.9, 0, 0.9)), cube((-1.2, -10, -1.2), (1.2, -8.5, 1.2), "muscle")],
                 parent="upper", pivot=(0, -11, 0), rot=(8, 0, 0), stretch=(1.0, 1.2), role="lower"),
            bone("blade", [cube((-0.25, -11, -1.4), (0.25, 0, 0.9), "bone"), cube((-0.2, -13, -0.6), (0.2, -11, 0.6), "bone"),
                           cube((-0.3, -2, -1.6), (0.3, 0, 1.1), "muscle")],
                 parent="lower", pivot=(0, -10, 0), rot=(-6, 0, 0), role="end")])

# Grasping arms: long, with a hand far too big for them ("grab" move).
part("arm", "grasping", 8, provides=["grasping"], stats={"health": 2}, affinity=["touch", "puppet"], attacks=["grab"],
     bones=[bone("upper", [cube((-1.1, -11, -1.1), (1.1, 0, 1.1))], rot=(0, 0, -5), stretch=(1.0, 1.15), role="upper"),
            bone("lower", [cube((-1, -11, -1), (1, 0, 1))], parent="upper", pivot=(0, -11, 0), rot=(6, 0, 0),
                 stretch=(1.0, 1.15), role="lower"),
            hand("hand", "lower", -11, palm_w=2.6, finger_count=4, finger_len=7, thick=0.5)])

# ---------------------------------------------------------------------------------------------
# legs (left; hang from the hip)

part("leg", "human", 25,
     bones=[bone("upper", [cube((-1.5, -12, -1.5), (1.5, 0, 1.5))], stretch=(1.0, 1.15), role="upper"),
            bone("lower", [cube((-1.3, -12, -1.3), (1.3, 0, 1.3))], parent="upper", pivot=(0, -12, 0), stretch=(1.0, 1.15),
                 role="lower"),
            bone("foot", [cube((-1.5, -1.5, -3.5), (1.5, 0, 1.2))], parent="lower", pivot=(0, -12, 0), role="end")])

part("leg", "backward_knee", 14, provides=["digitigrade"], stats={"speed": 0.02}, affinity=["dash_strike"],
     bones=[bone("upper", [cube((-1.6, -10, -1.6), (1.6, 0, 1.6))], rot=(35, 0, 0), role="upper"),
            bone("lower", [cube((-1.1, -10, -1.1), (1.1, 0, 1.1))], parent="upper", pivot=(0, -10, 0), rot=(-78, 0, 0),
                 stretch=(1.0, 1.2), role="lower"),
            bone("foot", [cube((-1.0, -6, -1.0), (1.0, 0, 1.0)), cube((-1.6, -6.8, -2.6), (1.6, -6, 0.8))],
                 parent="lower", pivot=(0, -10, 0), rot=(43, 0, 0), role="end")])

part("leg", "stilts", 10, provides=["tall"], stats={"speed": 0.04, "health": -4}, affinity=["blink"],
     bones=[bone("upper", [cube((-0.8, -16, -0.8), (0.8, 0, 0.8))], stretch=(1.0, 1.25), role="upper"),
            bone("lower", [cube((-0.7, -17, -0.7), (0.7, 0, 0.7))], parent="upper", pivot=(0, -16, 0), stretch=(1.0, 1.25),
                 role="lower"),
            bone("foot", [cube((-0.9, -1, -1.5), (0.9, 0, 0.9))], parent="lower", pivot=(0, -17, 0), role="end")])

flat_hand = [cube((-2, -1, -3), (2, 0, 1))] + [cube((x - 0.4, -1, -7), (x + 0.4, -0.2, -3)) for x in (-1.5, -0.5, 0.5, 1.5)] \
            + [cube((-3.5, -1, -2), (-2, -0.2, -1.2))]
part("leg", "hand_feet", 10, provides=["hand_feet"], affinity=["touch"],
     bones=[bone("upper", [cube((-1.5, -12, -1.5), (1.5, 0, 1.5))], role="upper"),
            bone("lower", [cube((-1.3, -12, -1.3), (1.3, 0, 1.3))], parent="upper", pivot=(0, -12, 0), role="lower"),
            bone("foot", flat_hand, parent="lower", pivot=(0, -12, 0), role="end")])

part("leg", "stumps", 8, provides=["short"], stats={"speed": -0.04, "health": 4, "knockback": 0.2}, affinity=["aura"],
     bones=[bone("upper", [cube((-2, -6, -2), (2, 0, 2))], role="upper"),
            bone("lower", [cube((-2.3, -5, -2.3), (2.3, 0, 2.3))], parent="upper", pivot=(0, -6, 0), role="lower"),
            bone("foot", [cube((-2.3, -1, -2.8), (2.3, 0, 2.3))], parent="lower", pivot=(0, -5, 0), role="end")])

# ---------------------------------------------------------------------------------------------
# growths (grow along +Y out of a socket)

ANY_BODY = ["back", "chest", "side_l", "side_r", "belly", "cavity"]

eyes = [(-1, -0.5, 1.6), (0.8, 0.6, 1.3), (0.2, -1.4, 1.0), (-0.9, 1.0, 1.1)]
part("growth", "eye_cluster", 14, affinity=["beam", "element:psychic"], attach=ANY_BODY + ["crown"],
     bones=[bone("base", [cube((-2, 0, -2), (2, 0.8, 2))] + [cube((x - s / 2, 0.8, z - s / 2), (x + s / 2, 0.8 + s, z + s / 2), "eye")
                                                             for x, z, s in eyes])])

part("growth", "mouth", 12, affinity=["drain_stamina", "lifesteal", "element:blood"], attach=ANY_BODY,
     bones=[bone("lips", [cube((-2.5, 0, -1.2), (2.5, 0.8, 1.2), "skin", {"up": "mouth_teeth"})], role="jaw")])

part("growth", "extra_hand", 12, affinity=["touch", "puppet"], attach=["back", "side_l", "side_r", "crown", "chest", "cavity"],
     bones=[bone("forearm", [cube((-0.8, 0, -0.8), (0.8, 7, 0.8))], rot=(10, 0, 8), stretch=(1.0, 1.4), role="twitch"),
            bone("hand", [cube((-1.3, 0, -0.5), (1.3, 3, 0.5))] + [cube((x - 0.3, 3, -0.35), (x + 0.3, 6.5, 0.35)) for x in (-1, -0.33, 0.33, 1)],
                 parent="forearm", pivot=(0, 7, 0), rot=(-15, 0, 0), role="twitch")])

spurs = [bone(f"spur{i}", [cube((-0.4, 0, -0.4), (0.4, ln, 0.4), "bone")], pivot=(x, 0, z), rot=(rx, 0, rz))
         for i, (x, z, rx, rz, ln) in enumerate([(-1, 0, 25, 20, 5), (1, 0.5, -20, -25, 6), (0, -1, 30, -5, 4), (0.5, 1, -35, 10, 3.5)])]
part("growth", "bone_spurs", 12, stats={"armor": 2}, affinity=["terrain_spikes", "element:earth"],
     attach=["back", "side_l", "side_r", "crown"], bones=spurs)

part("growth", "teeth_row", 10, affinity=["shred", "element:blood"], attach=["chest", "back", "belly", "side_l", "side_r"],
     bones=[bone("gum", [cube((-3, 0, -0.6), (3, 0.4, 0.6), "gum")]
                 + [cube((x - 0.35, 0.4, -0.4), (x + 0.35, 1.4, 0.4), "teeth") for x in (-2.5, -1.5, -0.5, 0.5, 1.5, 2.5)])])

part("growth", "antlers", 8, affinity=["knockback", "element:force"], attach=["crown"],
     bones=[bone("root", [cube((-0.5, 0, -0.5), (0.5, 1, 0.5), "bone")]),
            bone("left", [cube((-0.4, 0, -0.4), (0.4, 7, 0.4), "bone")], parent="root", pivot=(-0.5, 1, 0), rot=(0, 0, 35)),
            bone("left_tine", [cube((-0.3, 0, -0.3), (0.3, 3.5, 0.3), "bone")], parent="left", pivot=(0, 4, 0), rot=(0, 0, -50)),
            bone("right", [cube((-0.4, 0, -0.4), (0.4, 6, 0.4), "bone")], parent="root", pivot=(0.5, 1, 0), rot=(0, 0, -30)),
            bone("right_tine", [cube((-0.3, 0, -0.3), (0.3, 3, 0.3), "bone")], parent="right", pivot=(0, 3.5, 0), rot=(0, 0, 45))])

part("growth", "face_plate", 10, affinity=["confuse", "element:psychic"], attach=["chest", "back", "belly"],
     bones=[bone("face", [cube((-2.8, 0, -2.8), (2.8, 0.5, 2.8), "skin", {"up": "face_human"})], rot=(0, 180, 0))])

part("growth", "eye_stalk", 10, affinity=["sentinel", "beam"], attach=["back", "crown", "side_l", "side_r"],
     bones=[bone("stalk", [cube((-0.4, 0, -0.4), (0.4, 6, 0.4))], stretch=(1.0, 1.5), role="sway"),
            bone("eye", [cube((-1, 0, -1), (1, 2, 1), "eye")], parent="stalk", pivot=(0, 6, 0), role="twitch")])

# A brood sac: a swollen, veined bag with small limbs pressing out of it. It heaves and births a small
# Facsimile ("brood" move). Never on a brood's own spawn.
sac = [cube((-3, 0, -2.6), (3, 5.5, 2.6), "gum"), cube((-2.4, 4.5, -2.2), (2.6, 7, 2.0), "gum"),
       cube((-3.4, 1.5, -1.6), (-2.6, 4.5, 1.2), "muscle"), cube((2.8, 2, -1.2), (3.4, 5, 1.6), "muscle"),
       cube((-1, 6.8, -0.6), (-0.4, 8.2, 0.0), "skin"), cube((0.8, 6.5, 0.2), (1.3, 7.6, 0.7), "skin"),
       cube((-0.6, 2.5, -2.9), (0.6, 3.6, -2.5), "skin", {"north": "palm"})]
part("growth", "brood_sac", 7, excludes=["minion"], stats={"health": 4}, affinity=["summon", "element:blood"], attacks=["brood"],
     attach=["back", "belly", "side_l", "side_r", "cavity"], bones=[bone("sac", sac, role="sac")])

# A spit gland: a bulb with a puckered nozzle. It swells and lobs a glob of acid ("spit" move).
part("growth", "spit_gland", 8, affinity=["element:corrosive", "damage_over_time"], attacks=["spit"],
     attach=["crown", "chest", "side_l", "side_r", "back"],
     bones=[bone("gland", [cube((-2, 0, -2), (2, 3.5, 2), "gum"), cube((-1.5, 3.5, -1.5), (1.5, 4.5, 1.5), "muscle")], role="gland"),
            bone("nozzle", [cube((-0.8, 0, -0.8), (0.8, 2.5, 0.8), "skin", {"up": "dark"})], parent="gland", pivot=(0, 4.5, 0),
                 rot=(-30, 0, 0), role="twitch")])

# --- rf49: aerial, aquatic and more -----------------------------------------------------------


def mirror_bones(bones, rename):
    """The same bones for the other side: x flipped, turns about Y and Z reversed, names and roles swapped."""
    out = []
    for b in bones:
        m = json.loads(json.dumps(b))
        m["name"] = rename(b["name"])
        if "parent" in m:
            m["parent"] = rename(m["parent"])
        m["pivot"][0] = -m["pivot"][0]
        if "rot" in m:
            m["rot"] = [m["rot"][0], -m["rot"][1], -m["rot"][2]]
        m["role"] = rename(b["role"])
        for c in m["cubes"]:
            c["from"][0], c["to"][0] = -b_to(c), -b_from(c)
        out.append(m)
    return out


def b_from(c):
    return c["from"][0]


def b_to(c):
    return c["to"][0]


# Wings: a pair of arms grown out of the shoulder blades, each with three fingers grown far too long
# and its own skin stretched between them. They hang folded down its back (the rest pose, so they
# don't widen the hitbox) and open to flap or glide (roles wing_l/_r for the arm, wingf_l/_r for
# the fingers: the animation unfolds them). Gliding, wingbeats that carry it up to you, a swoop.
WING_FOLD, FINGER_FOLD = 116, 130
wing_l = [bone("wing_l", [cube((-8, -0.7, -0.8), (0, 0.7, 0.8)), cube((-15.6, -0.5, -0.55), (-7.8, 0.5, 0.55)),
                          cube((-17, -0.4, -2.8), (-15.4, 0.4, -0.7), "bone"),          # the thumb, a hook
                          cube((-10, 0.05, 0.6), (-0.6, 0.25, 8), "membrane")],          # skin under the arm
               parent="root", pivot=(-2, 1, -1), rot=(0, WING_FOLD, 0), role="wing_l")]
for i, (at, open_, ln, w, lift) in enumerate([(-15.4, -40, 15, 6.4, 0.3), (-15.4, -13, 14, 7, 0.55), (-10, 12, 11, 8.6, 0.8)]):
    wing_l.append(bone(f"finger{i}_l", [cube((-0.4, -0.35, 0), (0.4, 0.35, ln), "bone"),
                                        cube((0.25, lift - 0.1, 0.4), (w, lift + 0.1, ln * 0.92), "membrane")],
                       parent="wing_l", pivot=(at, 0, 0), rot=(0, open_ + FINGER_FOLD, 0), role="wingf_l"))
wings = [bone("root", [cube((-3, 0, -1.6), (3, 1.4, 1.6)), cube((-2.6, 0.6, -1.2), (-1.4, 1.9, 0.2), "bone"),
                       cube((1.4, 0.6, -1.2), (2.6, 1.9, 0.2), "bone")], role="wing_root")]
wings += wing_l + mirror_bones(wing_l, lambda n: n[:-2] + "_r" if n.endswith("_l") else n)
part("growth", "wings", 6, provides=["winged"], stats={"health": -2, "speed": 0.01}, affinity=["levitate", "dash_strike", "element:force"],
     attacks=["swoop"], attach=["back"], bones=wings)

# Gills: three slits cut across the flank, chest or belly, each under a flap of skin that lifts as it
# breathes (role gill). It breathes water and swims after you.
gills = []
for i, z in enumerate((-2.2, 0, 2.2)):
    gills.append(cube((-2.6, -0.25, z - 0.3), (2.6, 0.1, z + 0.3), "dark"))
    gills.append(cube((-2.8, -0.05, z + 0.3), (2.8, 0.3, z + 0.6), "gum"))
gill_bones = [bone("slits", gills, role="growth")]
for i, z in enumerate((-2.2, 0, 2.2)):
    gill_bones.append(bone(f"flap{i}", [cube((-2.6, 0, 0), (2.6, 0.3, 1.1))], parent="slits", pivot=(0, 0.1, z - 0.4),
                           rot=(-6, 0, 0), role="gill"))
part("growth", "gills", 5, provides=["gilled", "aquatic"], stats={"health": 1}, affinity=["element:water", "drain_stamina"],
     attach=["side_l", "side_r", "chest", "belly"], bones=gill_bones)

# A fin: a crest of fingers, knuckles and all, swept back with webbing between them (role fin). On
# the back or the crown. It swims fast, and drags you under ("drown").
spines = [(-4, 7), (-2, 6.4), (0, 5.4), (2, 4.2), (4, 2.8)]
fin = []
for i, (z, ln) in enumerate(spines):
    fin.append(cube((-0.35, 0, z - 0.35), (0.35, ln, z + 0.35), "bone"))
    fin.append(cube((-0.5, ln * 0.45, z - 0.5), (0.5, ln * 0.45 + 0.7, z + 0.5), "bone"))   # a knuckle
    if i + 1 < len(spines):
        z2, ln2 = spines[i + 1]
        fin.append(cube((-0.1, 0, z + 0.3), (0.1, min(ln, ln2) * 0.9, z2 - 0.3), "membrane"))
part("growth", "fin", 5, provides=["finned", "aquatic"], stats={"speed": 0.005}, affinity=["element:water", "sweeping_arc"],
     attacks=["drown"], attach=["back", "crown"], bones=[bone("fin", fin, rot=(28, 0, 0), role="fin")])

# A rib maw: the chest split open down the middle, ribs for teeth along both edges, interlocking
# shut over a dark gullet (roles rib_l/_r). They gape, then snap shut on you ("devour"): it feeds.
maw = [cube((-2.6, -0.4, -3.6), (2.6, 0.05, 3.6), "dark"),
       cube((-3.4, -0.2, -4.2), (3.4, 0.4, -3.6), "gum"), cube((-3.4, -0.2, 3.6), (3.4, 0.4, 4.2), "gum")]
rib_l = []
for z in (-3.0, -1.0, 1.0, 3.0):
    rib_l += [cube((0, 0, z - 0.4), (1.7, 1.1, z + 0.4), "bone"), cube((1.5, 0.5, z - 0.35), (3.1, 1.5, z + 0.35), "bone")]
rib_r = []
for z in (-2.0, 0.0, 2.0):
    rib_r += [cube((-1.7, 0, z - 0.4), (0, 1.1, z + 0.4), "bone"), cube((-3.1, 0.5, z - 0.35), (-1.5, 1.5, z + 0.35), "bone")]
part("growth", "rib_maw", 7, provides=["maw"], stats={"health": 2}, affinity=["lifesteal", "element:blood"], attacks=["devour"],
     attach=["chest", "belly", "cavity"],
     bones=[bone("maw", maw, role="growth"),
            bone("rib_l", [cube((-0.5, -0.3, -4), (0.4, 0.5, 4), "gum")] + rib_l, parent="maw", pivot=(-3, 0, 0), role="rib_l"),
            bone("rib_r", [cube((-0.4, -0.3, -4), (0.5, 0.5, 4), "gum")] + rib_r, parent="maw", pivot=(3, 0, 0), role="rib_r")])

# Blisters: a crop of swollen pustules on a raw patch. Hit it and one bursts in a cloud of sickness;
# when it dies they all go.
blisters = [cube((-2.6, 0, -2.6), (2.6, 0.4, 2.6), "gum")]
for x, z, s in ((-1.2, -1.1, 2.2), (1.3, -0.6, 1.6), (0.2, 1.3, 1.9), (-1.6, 1.4, 1.1), (1.7, 1.7, 1.0), (1.2, -2.0, 0.9)):
    h = s * 0.8
    blisters.append(cube((x - s / 2, 0.3, z - s / 2), (x + s / 2, 0.3 + h, z + s / 2), "pustule"))
    if s > 1.5:
        blisters.append(cube((x - 0.25, 0.3 + h, z - 0.25), (x + 0.25, 0.4 + h, z + 0.25), "dark"))   # a weeping pore
part("growth", "pustules", 8, provides=["blistered"], affinity=["element:corrosive", "damage_over_time", "lingering_residue"],
     attach=ANY_BODY + ["crown"], bones=[bone("blisters", blisters, role="blister")])

# A cord: a length of umbilical out of a knotted navel, ending in a small hand with hooked fingers
# (roles cord, cord_end). It whips the hand out to hook you and reels you in ("tether").
cord = [bone("navel", [cube((-1.6, 0, -1.6), (1.6, 1, 1.6), "gum"), cube((-0.9, 0.8, -0.9), (0.9, 1.4, 0.9), "muscle")], role="growth")]
for i in range(4):
    cord.append(bone(f"cord{i}", [cube((-0.6, 0, -0.6), (0.6, 2.6, 0.6), "muscle")], parent="navel" if i == 0 else f"cord{i - 1}",
                     pivot=(0, 1.2 if i == 0 else 2.6, 0), rot=(-26, 0, 0), stretch=(1.0, 1.25), role="cord"))
hook = [cube((-1, 0, -0.4), (1, 1.5, 0.4))]
for x in (-0.65, 0, 0.65):
    hook += [cube((x - 0.22, 1.5, -0.22), (x + 0.22, 3.1, 0.22), "bone"), cube((x - 0.22, 2.7, 0.2), (x + 0.22, 3.1, 1.2), "bone")]
cord.append(bone("hook", hook, parent="cord3", pivot=(0, 2.6, 0), rot=(-20, 0, 0), role="cord_end"))
part("growth", "umbilical", 6, provides=["cord"], affinity=["pull", "tether", "element:blood"], attacks=["tether"],
     attach=["belly", "chest", "cavity", "back"], bones=cord)


# ---------------------------------------------------------------------------------------------
# skins, gaits, quirks

for sid, w, tints, aff in [("waxy", 20, ["#ffffff", "#f4ebe3", "#efe9dc", "#e9efe0"], ["element:ice"]),
                           ("mannequin", 14, ["#ffffff", "#f6eee6", "#e8e2da"], ["element:force"]),
                           ("flayed", 10, ["#ffffff", "#f0d8d8"], ["element:blood"]),
                           ("mottled", 16, ["#ffffff", "#e6e6ee", "#eef0e4"], ["element:corrosive", "damage_over_time"]),
                           ("wallpaper", 10, ["#ffffff", "#f3eccf"], ["domain", "element:void"]),
                           ("ashen", 12, ["#ffffff", "#e6e2dc"], ["element:fire", "element:earth"])]:
    part("skin", sid, w, affinity=aff, skin={"material": "skin_" + sid, "tints": tints})

# Drowned and swollen with it: only on a body that breathes water.
part("skin", "waterlogged", 60, requires_any=["aquatic"], affinity=["element:water"],
     skin={"material": "skin_waterlogged", "tints": ["#ffffff", "#e2ebee", "#dde6dc"]})

part("gait", "stutter", 30, mode="stutter")
part("gait", "glide", 14, mode="glide")
part("gait", "scuttle", 25, mode="scuttle", requires_any=["family:crawler", "family:many"])
part("gait", "limp", 15, mode="limp", requires_any=["family:biped"])
part("gait", "offbeat", 15, mode="offbeat", requires_any=["family:biped", "family:crawler"])
part("gait", "drag", 30, mode="drag", requires_any=["family:dragger"])

part("quirk", "unseen", 14, mode="unseen")
part("quirk", "stare", 20, mode="stare")
part("quirk", "owl", 18, mode="owl", excludes=["hand_head"])
part("quirk", "mimic", 20, mode="mimic")
part("quirk", "stalker", 25, mode="stalker")
part("quirk", "mirror", 10, mode="mirror")

# ---------------------------------------------------------------------------------------------
# the atlas

ATLAS = 256
REGIONS = {
    "skin_waxy": (0, 0, 64, 64), "skin_mannequin": (64, 0, 64, 64), "skin_flayed": (128, 0, 64, 64),
    "skin_mottled": (192, 0, 64, 64), "skin_wallpaper": (0, 64, 64, 64), "skin_ashen": (64, 64, 64, 64),
    "bone": (128, 64, 32, 32), "dark": (160, 64, 16, 16), "gum": (176, 64, 16, 16), "cloth": (192, 64, 32, 32),
    "muscle": (224, 64, 32, 32), "eye": (128, 96, 16, 16), "eye_shut": (144, 96, 16, 16), "teeth": (160, 96, 32, 8),
    "palm": (192, 96, 16, 16), "mask": (208, 96, 32, 32),
    "mouth_teeth": (0, 128, 32, 16), "mouth_vertical": (32, 128, 16, 32), "face_human": (48, 128, 32, 32),
    "face_grin": (80, 128, 32, 32), "eyes_only": (112, 128, 32, 16),
    "face_half_r": (144, 128, 16, 32), "face_half_l": (160, 128, 16, 32),
    "skin_waterlogged": (0, 160, 64, 64), "membrane": (64, 160, 32, 32), "pustule": (96, 160, 16, 16),
}
# Materials drawn from somewhere other than the atlas (a player's skin), by the renderer.
SPECIAL = ("player_head", "player_hat")
# Materials that are a pattern (sampled a window at a time, like skin) rather than a picture fitted to a face.
TILED = {"skin_waxy", "skin_mannequin", "skin_flayed", "skin_mottled", "skin_wallpaper", "skin_ashen", "bone", "dark", "gum",
         "cloth", "muscle", "teeth", "skin_waterlogged", "membrane", "pustule"}

rng = random.Random(1307)


def noise_grid(w, h, cell, seed):
    r = random.Random(seed)
    gw, gh = w // cell + 2, h // cell + 2
    g = [[r.random() for _ in range(gw)] for _ in range(gh)]

    def at(x, y):
        fx, fy = x / cell, y / cell
        x0, y0 = int(fx), int(fy)
        tx, ty = fx - x0, fy - y0
        tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
        a = g[y0 % gh][x0 % gw] * (1 - tx) + g[y0 % gh][(x0 + 1) % gw] * tx
        b = g[(y0 + 1) % gh][x0 % gw] * (1 - tx) + g[(y0 + 1) % gh][(x0 + 1) % gw] * tx
        return a * (1 - ty) + b * ty
    return at


def clamp(v):
    return max(0, min(255, int(v)))


def fill(img, region, fn):
    x0, y0, w, h = region
    px = img.load()
    for y in range(h):
        for x in range(w):
            px[x0 + x, y0 + y] = fn(x, y)


def blend(c, d, t):
    return tuple(clamp(a + (b - a) * t) for a, b in zip(c, d))


def paint_atlas():
    img = Image.new("RGBA", (ATLAS, ATLAS), (0, 0, 0, 0))

    n1, n2, n3 = noise_grid(64, 64, 8, 1), noise_grid(64, 64, 3, 2), noise_grid(64, 64, 16, 3)

    def waxy(x, y):
        base = (232, 222, 204)
        v = (n1(x, y) - 0.5) * 18 + (n2(x, y) - 0.5) * 8
        c = tuple(clamp(b + v) for b in base)
        if rng.random() < 0.012:
            c = blend(c, (170, 130, 120), 0.5)  # a pore, a blemish
        if n3(x, y) > 0.72:
            c = blend(c, (196, 214, 214), 0.25)  # veins under the wax
        return c + (255,)

    def mannequin(x, y):
        base = (226, 203, 176)
        v = (n1(x, y) - 0.5) * 6
        c = tuple(clamp(b + v) for b in base)
        if y in (21, 44) or x == 31:
            c = blend(c, (120, 100, 85), 0.55)   # joints and seams
        if y in (22, 45) or x == 32:
            c = blend(c, (250, 236, 220), 0.4)
        return c + (255,)

    def flayed(x, y):
        stri = math.sin(x * 1.3 + n1(x, y) * 6) * 0.5 + 0.5
        c = blend((120, 22, 26), (186, 58, 54), stri)
        if n2(x, y) > 0.8:
            c = blend(c, (228, 210, 196), 0.6)   # fascia
        if n3(x, y) < 0.25:
            c = blend(c, (70, 10, 14), 0.5)
        return c + (255,)

    def mottled(x, y):
        base = (178, 172, 166)
        v = (n2(x, y) - 0.5) * 16
        c = tuple(clamp(b + v) for b in base)
        b = n3(x * 1.3, y * 1.3)
        if b > 0.66:
            c = blend(c, (104, 86, 118), (b - 0.66) * 2.2)   # bruises
        elif b < 0.22:
            c = blend(c, (128, 140, 98), (0.22 - b) * 2.5)
        return c + (255,)

    def wallpaper(x, y):
        stripe = (x // 4) % 2
        c = (206, 190, 126) if stripe else (196, 178, 112)
        dx, dy = (x % 16) - 8, (y % 16) - 8
        if abs(dx) + abs(dy) in (5, 6):
            c = blend(c, (150, 128, 70), 0.6)    # the diamond motif
        s = n3(x, y)
        if s > 0.68:
            c = blend(c, (120, 98, 54), (s - 0.68) * 2.5)    # water stains
        return c + (255,)

    def ashen(x, y):
        v = (n2(x, y) - 0.5) * 20
        c = tuple(clamp(b + v) for b in (96, 92, 88))
        k = abs(n1(x * 1.7, y * 1.7) - 0.5)
        if k < 0.03:
            c = (40, 36, 34)                      # cracks
        elif k < 0.06:
            c = blend(c, (150, 140, 130), 0.5)
        return c + (255,)

    for name, fn in [("skin_waxy", waxy), ("skin_mannequin", mannequin), ("skin_flayed", flayed), ("skin_mottled", mottled),
                     ("skin_wallpaper", wallpaper), ("skin_ashen", ashen)]:
        fill(img, REGIONS[name], fn)

    fill(img, REGIONS["bone"], lambda x, y: blend((222, 212, 186), (190, 176, 146), n2(x * 2, y * 0.6)) + (255,))
    fill(img, REGIONS["dark"], lambda x, y: blend((14, 6, 8), (52, 12, 16), n2(x * 3, y * 3)) + (255,))
    fill(img, REGIONS["gum"], lambda x, y: blend((170, 68, 80), (200, 100, 110), n2(x * 3, y * 3)) + (255,))
    fill(img, REGIONS["cloth"], lambda x, y: blend((106, 98, 84), (80, 72, 60), ((x + y) % 3 == 0) * 0.6 + n2(x, y) * 0.3) + (255,))
    fill(img, REGIONS["muscle"], lambda x, y: blend((120, 22, 26), (186, 58, 54), math.sin(x * 1.3 + n1(x, y) * 6) * 0.5 + 0.5) + (255,))

    def teeth(x, y):
        if x % 4 == 0:
            return (90, 70, 60, 255)
        return blend((236, 228, 206), (196, 182, 150), y / 8 + n2(x * 3, y * 3) * 0.3) + (255,)
    fill(img, REGIONS["teeth"], teeth)

    def eye(x, y):
        cx, cy = 7.5, 7.5
        d = math.hypot(x - cx, y - cy)
        if d < 1.8:
            return (6, 6, 8, 255)
        if d < 4.2:
            return blend((96, 82, 52), (60, 70, 52), n2(x * 4, y * 4)) + (255,)
        if (x, y) in ((6, 5), (5, 6)):
            return (255, 255, 255, 255)
        c = blend((236, 230, 218), (214, 196, 186), d / 10)
        if n2(x * 5, y * 5) > 0.78:
            c = (180, 40, 40)   # veins
        return c + (255,)
    fill(img, REGIONS["eye"], eye)

    def eye_shut(x, y):
        c = (220, 204, 186)
        if y == 8 and 2 <= x <= 13:
            c = (60, 40, 36)
        if y == 9 and 3 <= x <= 12 and x % 2 == 0:
            c = (70, 50, 44)
        return c + (255,)
    fill(img, REGIONS["eye_shut"], eye_shut)

    def palm(x, y):
        c = blend((226, 200, 184), (210, 182, 166), n2(x * 2, y * 2))
        if abs(y - (5 + x * 0.3)) < 0.5 or abs(y - (10 - x * 0.2)) < 0.5 or abs(x - 8 - math.sin(y) * 0.5) < 0.4:
            c = blend(c, (150, 110, 100), 0.6)
        return c + (255,)
    fill(img, REGIONS["palm"], palm)

    def mask(x, y):
        c = blend((244, 240, 232), (222, 216, 206), n2(x, y))
        for ex in (10, 21):
            if (x - ex) ** 2 / 9 + (y - 13) ** 2 / 5 < 1:
                return (8, 6, 6, 255)
        if abs(x - (24 - y * 0.4)) < 0.4 and 4 < y < 12:
            c = (150, 144, 136)   # a hairline crack
        return c + (255,)
    fill(img, REGIONS["mask"], mask)

    def lips(w, h, vertical):
        def f(x, y):
            u, v = (y, x) if vertical else (x, y)
            W, H = (h, w) if vertical else (w, h)
            nu, nv = (u - W / 2) / (W / 2), (v - H / 2) / (H / 2)
            r = nu * nu + (nv * 1.1) ** 2
            if r > 1:
                return (200, 150, 140, 255)
            if r > 0.72:
                return (128, 40, 46, 255)       # lips
            if abs(nv) > 0.35 and (u % 3 != 0):
                return (232, 222, 196, 255)     # teeth
            return (20, 6, 8, 255)              # throat
        return f
    fill(img, REGIONS["mouth_teeth"], lips(32, 16, False))
    fill(img, REGIONS["mouth_vertical"], lips(16, 32, True))

    def face(grin):
        def f(x, y):
            c = blend((232, 214, 196), (214, 192, 172), n2(x, y))
            if grin:
                for ex in (10, 21):
                    if (x - ex) ** 2 + (y - 9) ** 2 < 3.2:
                        return (6, 4, 4, 255)
                nu = (x - 15.5) / 13.5
                if abs(nu) < 1:
                    top = 16.5 + 3.5 * (1 - nu * nu)       # a crescent: corners pulled up too far
                    bot = 17.5 + 10 * (1 - nu * nu)
                    if top - 1 <= y <= bot + 1:
                        if y < top or y > bot:
                            return (110, 30, 36, 255)   # lips
                        if y < top + 2.6 or y > bot - 2.6:
                            return (90, 60, 50, 255) if x % 2 == 0 else (236, 228, 204, 255)   # teeth
                        return (16, 4, 6, 255)
                return c + (255,)
            for ex in (9, 22):               # set a little too wide, a little too low
                d = math.hypot(x - ex, (y - 14) * 1.6)
                if d < 1.5:
                    return (20, 14, 10, 255)
                if d < 3.0:
                    return (90, 74, 50, 255)
                if d < 4.2:
                    return (236, 232, 222, 255)
            if 14.5 < x < 16.5 and 15 < y < 21:
                c = blend(c, (170, 140, 120), 0.4)  # nose shadow
            if 11 < x < 21 and 24 <= y <= 25:
                return (150, 80, 80, 255)           # thin lips
            return c + (255,)
        return f
    fill(img, REGIONS["face_human"], face(False))
    # The face cut in two (seen from the front, the picture's left half is the body's right).
    whole = face(False)
    fill(img, REGIONS["face_half_r"], lambda x, y: whole(x, y) if x < 15 else (150, 40, 46, 255))
    fill(img, REGIONS["face_half_l"], lambda x, y: whole(x + 16, y) if x > 0 else (150, 40, 46, 255))
    fill(img, REGIONS["face_grin"], face(True))

    def eyes_only(x, y):
        c = blend((226, 208, 190), (210, 188, 170), n2(x, y))
        for ex in (8, 23):
            d = math.hypot(x - ex, (y - 8) * 1.5)
            if d < 1.4:
                return (10, 8, 8, 255)
            if d < 3.6:
                return (230, 226, 214, 255)
        return c + (255,)
    fill(img, REGIONS["eyes_only"], eyes_only)

    # rf49. (Own noise and random streams, so everything above paints exactly as before.)
    w1, w2, w3 = noise_grid(64, 64, 6, 11), noise_grid(64, 64, 2, 12), noise_grid(64, 64, 12, 13)
    wr = random.Random(4049)

    def waterlogged(x, y):
        # Drowned skin: grey-green and swollen, wrinkled in folds, blotched, crusted with little pale growths.
        base = blend((164, 178, 168), (138, 156, 150), w1(x, y))
        fold = math.sin(x * 0.55 + w3(x, y) * 7) * 0.5 + 0.5
        c = blend(base, (110, 126, 122), fold * 0.35)
        if w3(x * 1.4, y * 1.4) > 0.7:
            c = blend(c, (96, 112, 92), 0.45)        # rot
        if w2(x, y) > 0.8:
            c = blend(c, (206, 212, 196), 0.6)       # crust
        if wr.random() < 0.01:
            c = (230, 226, 210)                      # a barnacle
        return c + (255,)
    fill(img, REGIONS["skin_waterlogged"], waterlogged)

    def membrane(x, y):
        # Skin stretched thin: dark, with the light through it, veined.
        c = blend((122, 84, 80), (152, 108, 100), w1(x * 2, y * 2))
        v = abs(w3(x * 2.2, y * 2.2) - 0.5)
        if v < 0.035:
            c = (86, 26, 34)
        elif v < 0.07:
            c = blend(c, (110, 40, 46), 0.5)
        return c + (255,)
    fill(img, REGIONS["membrane"], membrane)

    def pustule(x, y):
        c = blend((206, 196, 92), (168, 170, 70), w2(x * 3, y * 3))
        if (x - 4) ** 2 + (y - 4) ** 2 < 5:
            c = blend(c, (250, 246, 200), 0.6)       # the shine on a swollen skin
        if w1(x * 4, y * 4) > 0.78:
            c = blend(c, (150, 80, 60), 0.5)
        return c + (255,)
    fill(img, REGIONS["pustule"], pustule)
    return img


def write_atlas_java():
    lines = []
    for name, (x, y, w, h) in REGIONS.items():
        lines.append(f'        r("{name}", {x}, {y}, {w}, {h}, {"true" if name in TILED else "false"});')
    src = f'''package com.jams.relicforge.core.facsimile;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where each Facsimile material sits on the texture atlas
 * (assets/relicforge/textures/entity/facsimile.png). Generated by tools/gen_facsimile.py:
 * edit that and rerun it rather than this file.
 *
 * Tiled materials (skins, bone, teeth...) are patterns: each face samples a window of them, one
 * texel per pixel. The others are pictures (an eye, a face) stretched over the whole face.
 */
public final class FacsimileAtlas {{
    private FacsimileAtlas() {{}}

    public static final int SIZE = {ATLAS};

    public record Region(int x, int y, int w, int h, boolean tiled) {{}}

    private static final Map<String, Region> REGIONS = new LinkedHashMap<>();

    private static void r(String name, int x, int y, int w, int h, boolean tiled) {{
        REGIONS.put(name, new Region(x, y, w, h, tiled));
    }}

    static {{
{chr(10).join(lines)}
    }}

    public static Region get(String name) {{
        return REGIONS.get(name);
    }}

    public static boolean has(String name) {{
        return REGIONS.containsKey(name);
    }}

    /** Materials the renderer draws from elsewhere (a player's skin), not from the atlas. */
    public static boolean special(String name) {{
        return {" || ".join(f'name.equals("{m}")' for m in SPECIAL)};
    }}
}}
'''
    with open(ATLAS_JAVA, "w", newline="\n") as f:
        f.write(src)


def main():
    if os.path.isdir(DATA):
        shutil.rmtree(DATA)
    for slot, pid, p in PARTS:
        d = os.path.join(DATA, slot)
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, pid + ".json"), "w", newline="\n") as f:
            json.dump(p, f, indent=1)
            f.write("\n")
    os.makedirs(os.path.dirname(TEXTURE), exist_ok=True)
    paint_atlas().save(TEXTURE)
    write_atlas_java()
    print(f"{len(PARTS)} parts, atlas {TEXTURE}")


if __name__ == "__main__":
    main()
