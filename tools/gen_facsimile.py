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
from zfight import tidy_part  # noqa: E402  (no two cubes on a bone share a face plane: no flicker)

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "src/main/resources/data/relicforge/relicforge/facsimile")
TEXTURE = os.path.join(ROOT, "src/main/resources/assets/relicforge/textures/entity/facsimile.png")
ATLAS_JAVA = os.path.join(ROOT, "src/main/java/com/jams/relicforge/core/facsimile/FacsimileAtlas.java")

# ---------------------------------------------------------------------------------------------
# geometry helpers


def cube(fr, to, mat="skin", faces=None, tex=None, tex_faces=None, fit=None, glow=None):
    """A box. tex / tex_faces draw it in block textures (fixtures): a block atlas sprite on every face or on single
    faces, laid a texel to a pixel unless the face is in fit (the whole texture stretched over it); faces in glow are
    drawn full-bright. fit and glow take a list of faces or True for all. mat stays as the atlas fallback."""
    c = {"from": [round(v, 3) for v in fr], "to": [round(v, 3) for v in to], "mat": mat}
    if faces:
        c["faces"] = faces
    if tex:
        c["tex"] = tex
    if tex_faces:
        c["tex_faces"] = tex_faces
    if fit:
        c["fit"] = fit
    if glow:
        c["glow"] = glow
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


def torso_sockets(chest, pelvis, neck_y, shoulder, hip_x, back, front, sides, extra=None, nape_z=2.0):
    """Standard torso sockets. shoulder = (bone, x, y); sides = (bone, x, y). The nape (the top of the back, just under
    the neck; nape_z is how far back the chest's surface is there) is taken only by fixtures."""
    s = {
        "nape": sock(chest, (0, neck_y - 1.2, nape_z), BACK),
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


# Slots whose land parts never go on a sea body (and vice versa): rf54's Sunken Facsimiles are fish,
# built only from parts that require "sea" (the tag their generator starts from).
SEA_SLOTS = {"plan", "torso", "head", "arm", "leg", "growth", "skin", "gait"}


def settle(bones, nudge=0.05):
    """Stops z-fighting (the model draws without culling): wherever a cube's face lies in the same plane as an earlier
    cube's face on the same bone, facing the same way and overlapping it, the later cube's face is pushed out a hair."""
    for b in bones:
        cs = b["cubes"]
        for _ in range(4):
            moved = False
            for j in range(len(cs)):
                for i in range(j):
                    a, c = cs[i], cs[j]
                    for ax in range(3):
                        o = [k for k in range(3) if k != ax]
                        if not all(min(a["to"][k], c["to"][k]) - max(a["from"][k], c["from"][k]) > 1e-6 for k in o):
                            continue
                        if abs(a["from"][ax] - c["from"][ax]) < 1e-6:
                            c["from"][ax] = round(c["from"][ax] - nudge, 3); moved = True
                        if abs(a["to"][ax] - c["to"][ax]) < 1e-6:
                            c["to"][ax] = round(c["to"][ax] + nudge, 3); moved = True
            if not moved:
                break
    return bones


def part(slot, pid, weight=10, sea=False, shared=False, **kw):
    if slot in SEA_SLOTS and not sea and not shared:
        kw["excludes"] = list(kw.get("excludes") or []) + ["sea"]
    p = {"weight": weight}
    for key in ("provides", "requires_any", "excludes", "stats", "affinity", "attach", "mode", "plan", "skin", "attacks"):
        if key in kw and kw[key]:
            p[key] = kw[key]
    if "bones" in kw:
        p["bones"] = settle(kw["bones"]) if kw.get("settle") else kw["bones"]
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
                           ("chest", 4, 4.5), nape_z=2.2))

ribs = [cube((-3.4, y, -1.8), (3.4, y + 0.9, 1.2)) for y in (1.4, 3.3, 5.2, 7.1)]
part("torso", "emaciated", 18, provides=["thin"], stats={"health": -4, "speed": 0.02}, affinity=["drain_stamina"],
     bones=[bone("pelvis", [cube((-3, 0, -1.5), (3, 3, 1.5))], role="torso"),
            bone("chest", [cube((-0.75, 0, 0.6), (0.75, 10, 1.6)), cube((-2.8, 0.4, -1.2), (2.8, 8.2, 0.8), "dark")] + ribs
                 + [cube((-4.5, 8.5, -1.6), (4.5, 10.5, 1.6))],
                 parent="pelvis", pivot=(0, 3, 0), stretch=(1.0, 1.15), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 10.5, ("chest", 4.5, 10), 2, ("chest", 6, 1.6), ("chest", 7, 1.8),
                           ("chest", 3.4, 5), extra={"cavity": sock("chest", (0, 4, 0.6), FRONT)}, nape_z=1.6))

part("torso", "bloated", 12, provides=["heavy"], stats={"health": 12, "speed": -0.03, "armor": 2, "knockback": 0.2},
     affinity=["lobbed_flask", "element:corrosive"],
     bones=[bone("pelvis", [cube((-4, 0, -3), (4, 4, 3))], role="torso"),
            bone("gut", [cube((-5.5, 0, -5), (5.5, 8, 3.5)), cube((-0.6, 3, -5.25), (0.6, 4.2, -4.95), "dark")],
                 parent="pelvis", pivot=(0, 3, 0), stretch=(1.0, 1.1), role="torso"),
            bone("chest", [cube((-4.5, 0, -3), (4.5, 4, 3))], parent="gut", pivot=(0, 8, 0), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 4, ("chest", 5, 3.5), 2.5, ("gut", 4, 3.5), ("chest", 2, 3),
                           ("gut", 5.5, 4), extra={"belly": sock("gut", (0, 3, -5), FRONT)}, nape_z=3.0))

vert = lambda: [cube((-0.5, 1, 1), (0.5, 2, 1.6), "bone"), cube((-0.5, 4, 1), (0.5, 5, 1.6), "bone")]
part("torso", "long_spine", 14, provides=["tall"], stats={"speed": 0.01}, affinity=["chain", "element:lightning"],
     bones=[bone("pelvis", [cube((-3, 0, -1.5), (3, 2.5, 1.5))], role="torso"),
            bone("spine1", [cube((-1, 0, -1), (1, 6, 1))] + vert(), parent="pelvis", pivot=(0, 2.5, 0), rot=(0, 0, 5),
                 stretch=(1.0, 1.2), role="torso"),
            bone("spine2", [cube((-1, 0, -1), (1, 6, 1))] + vert(), parent="spine1", pivot=(0, 6, 0), rot=(0, 0, -9),
                 stretch=(1.0, 1.2), role="torso"),
            bone("chest", [cube((-4, 0, -1.8), (4, 5, 1.8))], parent="spine2", pivot=(0, 6, 0), rot=(0, 0, 4), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 5, ("chest", 4.5, 4.5), 2, ("chest", 2.5, 1.8), ("chest", 2.5, 1.8),
                           ("spine2", 1, 3), nape_z=1.8))

part("torso", "hollow", 10, provides=["hollow"], stats={"health": -2}, affinity=["domain", "element:void"],
     bones=[bone("pelvis", [cube((-3.5, 0, -2), (3.5, 3, 2))], role="torso"),
            bone("chest", [cube((-3.5, 0, 0.8), (3.5, 10, 2)), cube((-3.5, 0, -2), (-2.2, 10, 0.8)),
                           cube((2.2, 0, -2), (3.5, 10, 0.8)), cube((-4.5, 8.5, -2), (4.5, 10.5, 2)),
                           cube((-2.2, 0, -2), (2.2, 1.5, 0.8)), cube((-2.2, 1.5, -0.4), (2.2, 8.5, 0.8), "dark")],
                 parent="pelvis", pivot=(0, 3, 0), stretch=(1.0, 1.1), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 10.5, ("chest", 4.5, 10), 2, ("chest", 5, 2), ("chest", 9, 2),
                           ("chest", 3.5, 5), extra={"cavity": sock("chest", (0, 4.5, 0.2), FRONT)}, nape_z=2.0))

part("torso", "twisted", 10, provides=["twisted"], affinity=["sweeping_arc", "element:psychic"],
     bones=[bone("pelvis", [cube((-3.5, 0, -2), (3.5, 3, 2))], rot=(0, -12, 0), role="torso"),
            bone("chest", [cube((-4, 0, -2), (4, 9, 2)), cube((-4.6, 7, -2.2), (-2.4, 9.6, 2.2))],
                 parent="pelvis", pivot=(0, 3, 0), rot=(8, 38, -6), role="torso")],
     sockets=torso_sockets("chest", "pelvis", 9, ("chest", 4.5, 8.5), 2, ("chest", 5, 2), ("chest", 5, 2),
                           ("chest", 4, 4.5), extra={"neck": sock("chest", (0, 9, 0), (0, -34, 0))}, nape_z=2.2))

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
                                  cube((-2.8, 0, 1), (2.8, 3, 3.2)),                     # the back of it, on the neck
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

# rf146 heads: blocky like the rest, but with features built out of cubes instead of painted on.


def row_teeth(x0, x1, y, z, up=False, h=1.0, w=0.5, mat="teeth"):
    """A row of square teeth along x, hanging down from y (or standing up from it)."""
    out, x = [], x0
    while x + w <= x1 + 1e-6:
        out.append(cube((x, y if up else y - h, z), (x + w, y + h if up else y, z + 0.5), mat))
        x += w * 1.6
    return out


# Eye bloom: the top of the skull burst open into wet eyes of every size, each on a short stalk, twitching about
# on their own; a small lipless mouth below.
bloom = []
for i, (x, y, z, sz, rx, rz) in enumerate([(-1.6, 7.2, -1.5, 1.8, -20, 20), (1.8, 7.6, -0.5, 1.4, -10, -25),
                                           (0.2, 8.0, 1.2, 1.1, 20, 5), (-2.6, 5.0, -3.0, 1.2, -70, 30),
                                           (2.4, 4.6, -3.2, 1.6, -75, -20), (0, 3.2, -3.4, 0.9, -85, 0),
                                           (-2.4, 7.6, 2, 1.0, 30, 30), (2.8, 7.0, 2.2, 0.8, 30, -40)]):
    bloom.append(bone(f"stalk{i}", [cube((-0.3, 0, -0.3), (0.3, 1.0, 0.3), "muscle"),
                                    cube((-sz / 2, 1.0, -sz / 2), (sz / 2, 1.0 + sz, sz / 2), "eye")],
                      parent="head", pivot=(x, y, z), rot=(rx, 0, rz), role="twitch"))
part("head", "eye_bloom", settle=True, weight=10, provides=["eyes", "eye_bloom"], affinity=["beam", "element:psychic", "confuse"],
     bones=[NECK(), bone("head", [cube((-3.5, 0, -3.5), (3.5, 7, 3.5)), cube((-3, 6.2, -3), (3, 7.6, 3), "muscle"),
                                  cube((-1.6, 0.8, -3.7), (1.6, 1.6, -3.4), "dark")]
                         + row_teeth(-1.4, 1.4, 1.6, -3.8, h=0.6, w=0.4),
                         parent="neck", pivot=(0, 3, 0), role="head")] + bloom,
     sockets=CROWN(7.6))

# Peeled: a person's face swung open like a door on one edge, the head behind it raw muscle with staring eyes and a
# lipless grin, its hinge edge torn and raw. The face flaps as it works its jaws.
part("head", "peeled", settle=True, weight=8, provides=["mouth", "peeled", "face"], affinity=["lifesteal", "element:blood", "confuse"],
     bones=[NECK(), bone("head", [cube((-3.4, 0, -3), (3.4, 8.4, 3.4), "muscle"), cube((-2.6, 1.4, -3.3), (2.6, 3.0, -3), "gum"),
                                  cube((-2.4, 5, -3.2), (-0.8, 6.4, -3.0), "eye"), cube((0.8, 5, -3.2), (2.4, 6.4, -3.0), "eye"),
                                  cube((-3.0, 7.4, -3.4), (3.0, 8.4, -2.6))]
                         + row_teeth(-2.4, 2.4, 3.0, -3.4, h=0.7) + row_teeth(-2.4, 2.4, 1.4, -3.4, up=True, h=0.7),
                         parent="neck", pivot=(0, 3, 0), role="head"),
            bone("face", [cube((0, -8, -0.5), (6.8, 0, 0), "skin", {"north": "face_human", "south": "face_human"}),
                          cube((5.6, -7.8, -0.4), (6.6, -5, 0.6), "muscle"),
                          cube((0, -7.2, -0.4), (0.6, -5.8, 0.5), "muscle"), cube((0, -3.6, -0.4), (0.5, -2.0, 0.5), "muscle")],  # torn at the hinge
                 parent="head", pivot=(-3.4, 8.2, -3.4), rot=(0, -115, 0), role="hinge")],
     sockets=CROWN(8.4))


# Mandibles: the lower face split into two hooked jaws that spread apart, fangs along their inner edges and a gullet
# of teeth between them; three eyes above. The jaws scissor wide as it bites.
def mandible(s):
    side = "l" if s < 0 else "r"
    fangs = [cube((min(-0.9 * s, -1.5 * s), -0.6, -z - 0.5), (max(-0.9 * s, -1.5 * s), 0.4, -z), "fang") for z in (1.4, 2.8, 4.2, 5.6)]
    return bone("mandible_" + side, [cube((-0.9, -1.0, -5.2), (0.9, 1.4, 0)), cube((-0.5, -0.8, -7.4), (0.5, 0.6, -5.2), "bone"),
                                     cube((-0.4, -0.6, -8.0), (0.4, 0.2, -7.2), "fang")] + fangs,
                parent="head", pivot=(1.8 * s, 3.6, -1.6), rot=(-10, -30 * s, 0), role="mandible_" + side)


part("head", "mandibles", settle=True, weight=8, provides=["mouth", "mandibles"], affinity=["shred", "damage_over_time", "element:poison"],
     stats={"attack": 1},
     bones=[NECK(), bone("head", [cube((-3.2, 3, -2.6), (3.2, 8.6, 3.2)), cube((-2.2, 5.6, -2.9), (-0.8, 6.6, -2.6), "eye"),
                                  cube((0.8, 5.6, -2.9), (2.2, 6.6, -2.6), "eye"), cube((-0.5, 6.8, -2.9), (0.5, 7.6, -2.6), "eye"),
                                  cube((-2.8, 2.6, -1.4), (2.8, 3.4, 2.6)), cube((-1.1, 0, -1.1), (1.1, 2.6, 1.1)),  # the neck carried up into it
                                  cube((-1.6, 2.4, -2.8), (1.6, 4.4, -1.0), "gum")] + row_teeth(-1.4, 1.4, 4.4, -2.9, h=0.8, w=0.4),
                         parent="neck", pivot=(0, 3, 0), role="head"),
            mandible(-1), mandible(1)],
     sockets=CROWN(8.6))

# Long face: a face pulled too tall, its eyes dragged down into long sagging slits, and a mouth hanging open far wider
# than a mouth goes, the jaw dropped halfway down the chest on strings of stretched skin. It gapes wider to bite.
part("head", "long_face", settle=True, weight=8, provides=["mouth", "long_face", "face"], affinity=["drain_stamina", "drain_mana", "confuse"],
     bones=[NECK(), bone("head", [cube((-3, 4.5, -3), (3, 14, 3)),                                      # the skull, too tall
                                  cube((-2.4, 11.0, -3.15), (-0.8, 12.4, -3)), cube((0.8, 11.0, -3.15), (2.4, 12.4, -3)),  # brows
                                  cube((-2.3, 7.6, -3.2), (-0.8, 11.0, -3), "dark"), cube((0.8, 7.6, -3.2), (2.3, 11.0, -3), "dark"),
                                  cube((-1.9, 8.2, -3.25), (-1.1, 9.2, -3.1), "eye"), cube((1.1, 8.2, -3.25), (1.9, 9.2, -3.1), "eye"),
                                  cube((-0.5, 6.4, -3.6), (0.5, 10.4, -3)),                               # a nose drawn long
                                  cube((-0.7, 6.0, -3.5), (0.7, 6.6, -3), "dark"),
                                  cube((-2.8, 4.5, -2.9), (2.8, 5.6, 2.4), "gum"),                        # the roof of the mouth
                                  cube((-2.2, 0, -1.4), (2.2, 4.5, 2.2), "dark")]                         # the throat
                         + row_teeth(-2.6, 2.6, 4.6, -3.0, h=0.9, w=0.5),
                         parent="neck", pivot=(0, 3, 0), role="head"),
            bone("jaw", [cube((-3, -9, -3.2), (3, -6.8, 1.0)),                                  # the chin, hanging
                         cube((-2.6, -6.9, -2.8), (2.6, -6.6, 0.6), "gum"),
                         cube((-2.8, -6.8, 0.2), (2.8, 0, 0.6), "dark"), cube((-2.8, -6.8, 0.6), (2.8, 0, 1.0)),  # the back of the gape
                         cube((-3, -6.8, -3.0), (-2.6, 0, 1.0)), cube((2.6, -6.8, -3.0), (3, 0, 1.0)),   # cheeks pulled long
                         cube((-1.9, -6.8, -2.9), (-1.6, 0, -2.6)), cube((1.2, -6.8, -2.9), (1.45, -1.5, -2.6)),  # skin strung across
                         cube((0.2, -2.6, -2.9), (0.4, 0, -2.6))]
                        + row_teeth(-2.6, 2.6, -6.8, -3.0, up=True, h=0.9, w=0.5),
                 parent="head", pivot=(0, 4.6, 1.0), rot=(-8, 0, 0), role="jaw")],
     sockets=CROWN(14))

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

# --- rf122: the Metamorph relic's shapes (core.shape: Prototype-style grafts on a player), which grow on Facsimiles too.

# Claws: three long hooked talons of bone where the fingers were, spurs along the back of the forearm ("blade": a
# raking sweep that leaves you bleeding).
talons = []
# Splayed wide like a raised hand, each knuckled and hooked: the outer two fan out from the palm, the middle one longest.
for i, (x, fan, ln) in enumerate(((-1.5, -32, 6.0), (0.0, 0, 6.8), (1.5, 32, 6.0))):
    talons += [bone(f"talon{i}", [cube((-0.3, -ln, -0.4), (0.3, 0, 0.4), "bone"), cube((-0.42, -0.9, -0.5), (0.42, 0, 0.5))],
                    parent="hand", pivot=(x, -2.2, -0.1), rot=(14, 0, fan), role="claw"),
               bone(f"hook{i}", [cube((-0.24, -3.6, -0.3), (0.24, 0, 0.3), "bone"), cube((-0.14, -4.6, -0.2), (0.14, -3.6, 0.2), "bone")],
                    parent=f"talon{i}", pivot=(0, -ln, 0), rot=(42, 0, fan * 0.25), role="claw")]
talons.append(bone("thumb", [cube((-0.28, -4.2, -0.34), (0.28, 0, 0.34), "bone")],
                   parent="hand", pivot=(-1.6, -1.0, -0.3), rot=(28, -20, -62), role="claw"))
part("arm", "claws", 8, provides=["claws"], stats={"attack": 1.5, "speed": 0.01}, affinity=["shred", "damage_over_time", "element:blood"],
     attacks=["blade"],
     bones=[bone("upper", [cube((-1, -10, -1), (1, 0, 1))], rot=(0, 0, -6), stretch=(1.0, 1.12), role="upper"),
            bone("lower", [cube((-0.95, -9, -0.95), (0.95, 0, 0.95)),
                           cube((-0.25, -7, 0.9), (0.25, -5.6, 1.9), "bone"), cube((-0.25, -4.5, 0.9), (0.25, -3.3, 1.7), "bone"),
                           cube((-0.2, -2.2, 0.9), (0.2, -1.4, 1.5), "bone")],
                 parent="upper", pivot=(0, -10, 0), rot=(8, 0, 0), stretch=(1.0, 1.15), role="lower"),
            bone("hand", [cube((-1.9, -2.4, -0.7), (1.9, 0, 0.7)), cube((-1.4, -0.8, -0.8), (1.4, 0, 0.8), "muscle")],
                 parent="lower", pivot=(0, -9, 0), role="end")] + talons)

# Hammerfist: the hand swallowed into a club of gristle and bone, knuckled with plates ("slam": brought down on the
# ground, a shockwave you have to jump).
knuckles = [cube((x - 0.7, -5, -3.9), (x + 0.7, -2, -3.0), "bone") for x in (-2.4, -0.8, 0.8, 2.4)]
part("arm", "hammerfist", 7, provides=["hammer"], stats={"attack": 3.5, "health": 2, "speed": -0.02},
     affinity=["burst_damage", "ground_eruption", "knockback", "element:earth"], attacks=["slam"],
     bones=[bone("upper", [cube((-2, -9, -2), (2, 0, 2))], rot=(0, 0, -10), role="upper"),
            bone("lower", [cube((-2.4, -8, -2.4), (2.4, 0, 2.4)), cube((-2.7, -3, -2.7), (2.7, -1.5, 2.7), "muscle")],
                 parent="upper", pivot=(0, -9, 0), rot=(8, 0, 0), role="lower"),
            # (rf137: less bare bone. The club is gristle bound in bands of sinew; bone shows only where it strikes: knuckle
            # studs in front, a cracked cap of three ridges under it, two plates down its sides and one on its back.)
            bone("fist", [cube((-3.4, -6.5, -3.0), (3.4, 0, 3.0), "muscle"),
                          cube((-3.55, -4.4, -3.15), (3.55, -3.6, 3.15)), cube((-3.55, -1.9, -3.15), (3.55, -1.2, 3.15)),
                          cube((-2.9, -7.2, -2.6), (-1.1, -6.3, 2.6), "bone"), cube((-0.8, -7.4, -2.8), (0.8, -6.3, 2.8), "bone"),
                          cube((1.1, -7.2, -2.6), (2.9, -6.3, 2.6), "bone"),
                          cube((-3.9, -5.6, -1.2), (-3.3, -2.4, 1.2), "bone"), cube((3.3, -5.6, -1.2), (3.9, -2.4, 1.2), "bone"),
                          cube((-2.8, -1, -2.8), (2.8, 0, 2.8)), cube((-1.6, -5.8, 3.0), (1.6, -2.6, 3.6), "bone")] + knuckles,
                 parent="lower", pivot=(0, -8, 0), role="end")])

# Whipfist: past the elbow the arm comes apart into a rope of ringed links ending in a hooked blade; it hangs and
# swings ("tether": the blade lashes out, hooks you and it hauls you in). Free arms only: nothing walks on a whip.
whip = [bone("upper", [cube((-1, -9, -1), (1, 0, 1))], rot=(0, 0, -6), role="upper"),
        bone("lower", [cube((-0.9, -3.2, -0.9), (0.9, 0, 0.9)), cube((-1.1, -1.2, -1.1), (1.1, -0.4, 1.1), "muscle")],
             parent="upper", pivot=(0, -9, 0), rot=(10, 0, 0), role="lower")]
prev, drop = "lower", -3.2
for i, w in enumerate((0.8, 0.72, 0.64, 0.56)):
    whip.append(bone(f"link{i}", [cube((-w, -3, -w), (w, 0, w)), cube((-w - 0.2, -1.1, -w - 0.2), (w + 0.2, -0.4, w + 0.2), "muscle")],
                     parent=prev, pivot=(0, drop, 0), rot=(8, 0, 3 if i % 2 else -3), role="link"))
    prev, drop = f"link{i}", -3
whip.append(bone("tip", [cube((-0.2, -4.5, -1.0), (0.2, 0, 0.7), "bone"), cube((-0.18, -5.6, 0.0), (0.18, -4.2, 1.6), "bone"),
                         cube((-0.15, -2.6, 0.7), (0.15, -1.8, 1.4), "bone"), cube((-0.5, -0.6, -0.5), (0.5, 0, 0.5), "muscle")],
                 parent=prev, pivot=(0, -3, 0), rot=(-6, 0, 0), role="link_end"))
part("arm", "whipfist", 6, provides=["whip"], excludes=["family:crawler", "family:many", "family:dragger"], stats={"attack": 1},
     affinity=["pull", "tether", "chain", "element:blood"], attacks=["tether"], bones=whip)

# A bone shield: an ordinary arm with a curved plate of fused bone grown out along the outside of the forearm. It turns
# blows from the front (the plate is the "shield" bone; a Metamorph's bone shield grows only that).
shield = [cube((-2.4, -9.5, -3.2), (-1.6, -0.5, 3.2), "bone"),
          cube((-2.0, -9.0, -4.2), (-1.2, -1.0, -3.2), "bone"), cube((-2.0, -9.0, 3.2), (-1.2, -1.0, 4.2), "bone"),
          cube((-2.6, -8.5, -0.5), (-2.4, -1.5, 0.5), "muscle")]
shield += [cube((-3.4, y, -0.3), (-2.4, y + 0.6, 0.3), "bone") for y in (-8, -5.3, -2.6)]
part("arm", "bone_shield", 7, provides=["shielded"], stats={"armor": 3, "health": 2}, affinity=["shield", "barrier", "element:earth"],
     bones=[bone("upper", [cube((-1.1, -11, -1.1), (1.1, 0, 1.1))], rot=(0, 0, -6), stretch=(1.0, 1.12), role="upper"),
            bone("lower", [cube((-1, -10, -1), (1, 0, 1))], parent="upper", pivot=(0, -11, 0), rot=(10, 0, 0),
                 stretch=(1.0, 1.15), role="lower"),
            bone("shield", shield, parent="lower", pivot=(0, 0, 0), role="shield"),
            hand("hand", "lower", -10, finger_len=4.5)])

# ---------------------------------------------------------------------------------------------
# legs (left; hang from the hip)
#
# rf138 (quality pass): every leg has a knee, a calf or a hock, and toes, so it reads as a leg at a glance; the
# pivots, lengths and soles are unchanged (the IK and every saved body stand as before). New: turned_feet,
# tiptoe, flayed and spindle.


def toes(n, x0, x1, y0, y1, z_back, z_front, gap=0.25, mat="skin", nail=None):
    """n toes side by side from x0 to x1 sticking out in front (-Z) of a foot, each with a nail of bone if asked."""
    out, w = [], (x1 - x0 - gap * (n - 1)) / n
    for i in range(n):
        a = x0 + i * (w + gap)
        ln = abs(z_front - z_back) * (0.75 + 0.25 * ((i * 5 + 2) % 4) / 3)
        out.append(cube((a, y0, z_back - ln), (a + w, y1, z_back), mat))
        if nail:
            out.append(cube((a + w * 0.15, y1 - 0.01, z_back - ln - 0.01), (a + w * 0.85, y1 + 0.15, z_back - ln + 0.6), nail))
    return out


human_foot = [cube((-1.5, -1.5, -3.0), (1.5, 0, 1.2)), cube((-1.3, -1.5, 1.2), (1.3, -0.3, 1.7))] \
             + toes(4, -1.5, 1.5, -1.5, -0.6, -3.0, -4.2, nail="bone")
part("leg", "human", 25,
     bones=[bone("upper", [cube((-1.5, -12, -1.5), (1.5, 0, 1.5)), cube((-1.3, -9, -1.8), (1.3, -2.5, -1.5))],
                 stretch=(1.0, 1.15), role="upper"),
            bone("lower", [cube((-1.3, -12, -1.3), (1.3, 0, 1.3)), cube((-0.8, -1.6, -1.65), (0.8, 0, -1.3)),
                           cube((-1.15, -6.5, 1.3), (1.15, -1.5, 1.75))],
                 parent="upper", pivot=(0, -12, 0), stretch=(1.0, 1.15), role="lower"),
            bone("foot", human_foot, parent="lower", pivot=(0, -12, 0), role="end")])

# Digitigrade: a thigh thrown forward, a long shin back, standing on its toes, a spur of bone at the hock and three
# hooked claws.
hock = [cube((-0.4, -1.6, 1.1), (0.4, 0, 2.6), "bone"), cube((-0.3, -0.6, 2.6), (0.3, 0, 3.3), "bone")]
claws3 = []
for x in (-1.0, 0.0, 1.0):
    claws3 += [cube((x - 0.45, -6.8, -3.6), (x + 0.45, -6.0, -2.4)), cube((x - 0.3, -6.8, -4.4), (x + 0.3, -6.3, -3.6), "bone")]
# (Stumps are too short to walk beside a long digitigrade or tiptoe leg: on stairs the short foot is left hanging.)
part("leg", "backward_knee", 14, provides=["digitigrade"], excludes=["leg:stumps"], stats={"speed": 0.02}, affinity=["dash_strike"],
     bones=[bone("upper", [cube((-1.6, -10, -1.6), (1.6, 0, 1.6)), cube((-1.4, -8, -2.0), (1.4, -2, -1.6))], rot=(35, 0, 0),
                 role="upper"),
            bone("lower", [cube((-1.1, -10, -1.1), (1.1, 0, 1.1)), cube((-1.3, -4, -1.4), (1.3, 0, 1.0))] + hock, parent="upper",
                 pivot=(0, -10, 0), rot=(-78, 0, 0), stretch=(1.0, 1.2), role="lower"),
            bone("foot", [cube((-1.0, -6, -1.0), (1.0, 0, 1.0)), cube((-1.6, -6.8, -2.6), (1.6, -6, 0.8)),
                          cube((-0.5, -6.6, 0.8), (0.5, -6.0, 1.8), "bone")] + claws3,
                 parent="lower", pivot=(0, -10, 0), rot=(43, 0, 0), role="end")])

# Stilts: thin as poles, the joints knotted, standing on a splay of bone.
part("leg", "stilts", 10, provides=["tall"], stats={"speed": 0.04, "health": -4}, affinity=["blink"],
     bones=[bone("upper", [cube((-0.8, -16, -0.8), (0.8, 0, 0.8)), cube((-1.1, -2, -1.1), (1.1, 0, 1.1)),
                           cube((-1.0, -16, -1.0), (1.0, -14.8, 1.0), "bone")], stretch=(1.0, 1.25), role="upper"),
            bone("lower", [cube((-0.7, -17, -0.7), (0.7, 0, 0.7)), cube((-0.95, -1.2, -1.2), (0.95, 0, 0.95), "bone"),
                           cube((-0.85, -17, -0.85), (0.85, -16, 0.85))],
                 parent="upper", pivot=(0, -16, 0), stretch=(1.0, 1.25), role="lower"),
            bone("foot", [cube((-0.9, -1, -1.5), (0.9, 0, 0.9)), cube((-1.6, -1, -2.8), (-1.1, -0.5, -0.6), "bone"),
                          cube((-0.25, -1, -3.4), (0.25, -0.5, -1.5), "bone"), cube((1.1, -1, -2.8), (1.6, -0.5, -0.6), "bone"),
                          cube((-0.25, -1, 0.9), (0.25, -0.5, 2.0), "bone")],
                 parent="lower", pivot=(0, -17, 0), role="end")])

flat_hand = [cube((-2, -1, -3), (2, 0, 1)), cube((-1.8, -0.4, -2.8), (1.8, 0.3, 0.6), "skin", {"up": "palm"})] \
            + [cube((x - 0.4, -1, -7), (x + 0.4, -0.2, -3)) for x in (-1.5, -0.5, 0.5, 1.5)] \
            + [cube((x - 0.5, -1.1, -3.6), (x + 0.5, -0.1, -2.8)) for x in (-1.5, -0.5, 0.5, 1.5)] \
            + [cube((x - 0.3, -1.05, -7.4), (x + 0.3, -0.5, -7), "bone") for x in (-1.5, -0.5, 0.5, 1.5)] \
            + [cube((-3.5, -1, -2), (-2, -0.2, -1.2))]
part("leg", "hand_feet", 10, provides=["hand_feet"], affinity=["touch"],
     bones=[bone("upper", [cube((-1.5, -12, -1.5), (1.5, 0, 1.5))], role="upper"),
            bone("lower", [cube((-1.3, -12, -1.3), (1.3, 0, 1.3)), cube((-1.5, -2.5, -1.5), (1.5, 0, 1.5))], parent="upper",
                 pivot=(0, -12, 0), role="lower"),
            bone("foot", flat_hand, parent="lower", pivot=(0, -12, 0), role="end")])

# Stumps: short and heavy, the flesh folding over itself at the knee and the ankle, thick nails.
part("leg", "stumps", 8, provides=["short"], excludes=["leg:backward_knee", "leg:tiptoe"], stats={"speed": -0.04, "health": 4, "knockback": 0.2}, affinity=["aura"],
     bones=[bone("upper", [cube((-2, -6, -2), (2, 0, 2)), cube((-2.3, -6, -2.3), (2.3, -4.8, 2.3)),
                           cube((-2.2, -2.5, -2.2), (2.2, -1.6, 2.2))], role="upper"),
            bone("lower", [cube((-2.3, -5, -2.3), (2.3, 0, 2.3)), cube((-2.6, -4.6, -2.6), (2.6, -3.6, 2.6))],
                 parent="upper", pivot=(0, -6, 0), role="lower"),
            bone("foot", [cube((-2.3, -1, -2.8), (2.3, 0, 2.3))] + toes(3, -2.2, 2.2, -1, -0.2, -2.8, -3.6, nail="bone"),
                 parent="lower", pivot=(0, -5, 0), role="end")])

# Turned feet: an ordinary pair of legs, but the feet face the wrong way, heels first. It walks forwards on them.
turned_foot = [cube((-1.5, -1.5, -1.2), (1.5, 0, 3.0)), cube((-1.3, -1.5, -1.7), (1.3, -0.3, -1.2))] \
              + [cube((-c['to'][0], c['from'][1], -c['to'][2]), (-c['from'][0], c['to'][1], -c['from'][2]), c['mat'])
                 for c in toes(4, -1.5, 1.5, -1.5, -0.6, -3.0, -4.2, nail="bone")]
part("leg", "turned_feet", 8, provides=["turned"], affinity=["confuse", "blink"],
     bones=[bone("upper", [cube((-1.5, -12, -1.5), (1.5, 0, 1.5)), cube((-1.3, -9, -1.8), (1.3, -2.5, -1.5))],
                 stretch=(1.0, 1.15), role="upper"),
            bone("lower", [cube((-1.3, -12, -1.3), (1.3, 0, 1.3)), cube((-0.8, -1.6, -1.65), (0.8, 0, -1.3)),
                           cube((-1.15, -6.5, 1.3), (1.15, -1.5, 1.75))],
                 parent="upper", pivot=(0, -12, 0), stretch=(1.0, 1.15), role="lower"),
            bone("foot", turned_foot, parent="lower", pivot=(0, -12, 0), role="end")])

# Tiptoe: long legs that never put a heel down, the foot pointed straight at the ground like a dancer's, on the
# knuckles of its toes. Quick and silent.
part("leg", "tiptoe", 8, provides=["tiptoe"], excludes=["leg:stumps"], stats={"speed": 0.025, "health": -1}, affinity=["blink", "dash_strike"],
     bones=[bone("upper", [cube((-1.3, -10, -1.3), (1.3, 0, 1.3)), cube((-1.1, -8, -1.6), (1.1, -2.5, -1.3))],
                 stretch=(1.0, 1.15), role="upper"),
            bone("lower", [cube((-1.1, -10, -1.1), (1.1, 0, 1.1)), cube((-0.7, -1.5, -1.45), (0.7, 0, -1.1)),
                           cube((-1.0, -6, 1.1), (1.0, -1.5, 1.55)), cube((-0.35, -10, 1.1), (0.35, -6, 1.4), "muscle")],
                 parent="upper", pivot=(0, -10, 0), stretch=(1.0, 1.15), role="lower"),
            bone("foot", [cube((-1.15, -3.4, -1.6), (1.15, 0, 0.9)), cube((-0.9, -1.2, 0.9), (0.9, 0, 1.5))]
                 + [cube((x - 0.32, -4.4, -1.5), (x + 0.32, -3.4, -0.5)) for x in (-0.75, 0.0, 0.75)]
                 + [cube((x - 0.25, -4.5, -1.6), (x + 0.25, -4.2, -1.2), "bone") for x in (-0.75, 0.0, 0.75)],
                 parent="lower", pivot=(0, -10, 0), role="end")])

# Flayed: the skin peeled off below the hip and hanging in a flap at the knee, the muscle bare, the shinbone showing.
part("leg", "flayed", 9, provides=["flayed"], stats={"attack": 0.5, "health": -2}, affinity=["element:blood", "damage_over_time"],
     bones=[bone("upper", [cube((-1.35, -12, -1.35), (1.35, 0, 1.35), "muscle"), cube((-1.55, -3.5, -1.55), (1.55, 0, 1.55)),
                           cube((-1.5, -5.5, 0.6), (-0.2, -3.5, 1.6)), cube((0.4, -12, -1.6), (0.9, -4, -1.35), "bone")],
                 stretch=(1.0, 1.15), role="upper"),
            bone("lower", [cube((-0.65, -12, -1.3), (0.65, 0, -0.1), "bone"), cube((-1.2, -9, -0.1), (1.2, -1, 1.35), "muscle"),
                           cube((-1.25, -1.6, -1.35), (1.25, 0, 1.35), "muscle"), cube((-0.3, -12, 0.2), (0.3, -9, 0.7), "muscle"),
                           cube((-1.4, -3.2, 1.35), (1.1, 0.2, 1.75))],
                 parent="upper", pivot=(0, -12, 0), stretch=(1.0, 1.15), role="lower"),
            bone("flap", [cube((-1.1, -4.5, 0), (1.1, 0, 0.25))], parent="lower", pivot=(0, -3, 1.75), rot=(-12, 0, 0), role="sway"),
            bone("foot", [cube((-1.4, -1.5, -3.0), (1.4, 0, 1.2), "muscle"), cube((-0.4, -1.5, 1.2), (0.4, -0.5, 1.8), "bone")]
                 + toes(4, -1.4, 1.4, -1.5, -0.6, -3.0, -4.1, mat="muscle", nail="bone"),
                 parent="lower", pivot=(0, -12, 0), role="end")])

# Spindle: an insect's leg on a person, three long thin joints bent in a zigzag, knotted with bone at every joint,
# ending in a single point.
part("leg", "spindle", 7, provides=["jointed"], stats={"speed": 0.03, "health": -2}, affinity=["dash_strike", "element:void"],
     bones=[bone("upper", [cube((-0.9, -9, -0.9), (0.9, 0, 0.9)), cube((-1.1, -1.8, -1.1), (1.1, 0, 1.1), "bone")], rot=(-24, 0, 0),
                 stretch=(1.0, 1.15), role="upper"),
            bone("mid", [cube((-0.75, -9, -0.75), (0.75, 0, 0.75)), cube((-1.0, -1.2, -1.0), (1.0, 0.4, 1.0), "bone"),
                         cube((-0.3, -5, 0.75), (0.3, -4, 1.6), "bone")],
                 parent="upper", pivot=(0, -9, 0), rot=(52, 0, 0), stretch=(1.0, 1.15), role="lower"),
            bone("low", [cube((-0.6, -9, -0.6), (0.6, 0, 0.6)), cube((-0.85, -1.0, -0.85), (0.85, 0.4, 0.85), "bone")],
                 parent="mid", pivot=(0, -9, 0), rot=(-52, 0, 0), stretch=(1.0, 1.15), role="lower"),
            bone("tip", [cube((-0.45, -2.5, -0.45), (0.45, 0, 0.45), "bone"), cube((-0.3, -4, -0.3), (0.3, -2.5, 0.3), "bone")],
                 parent="low", pivot=(0, -9, 0), rot=(24, 0, 0), role="end")])

# ---------------------------------------------------------------------------------------------
# growths (grow along +Y out of a socket)

ANY_BODY = ["back", "chest", "side_l", "side_r", "belly", "cavity"]

eyes = [(-1, -0.5, 1.6), (0.8, 0.6, 1.3), (0.2, -1.4, 1.0), (-0.9, 1.0, 1.1)]
part("growth", "eye_cluster", 14, affinity=["beam", "element:psychic"], attach=ANY_BODY + ["crown"],
     bones=[bone("base", [cube((-2, 0, -2), (2, 0.8, 2))] + [cube((x - s / 2, 0.8, z - s / 2), (x + s / 2, 0.8 + s, z + s / 2), "eye")
                                                             for x, z, s in eyes])])

# rf137: eyes torn open in the flesh: a few bulging eyes, big and small, set flush in a ragged patch of skin and sinew.
# A Metamorph's many eyes open these over your temples, nape and shoulders; Facsimiles grow them anywhere.
spread_eyes = [(-1.0, 0.6, 1.6, 0.75), (1.0, -1.2, 1.2, 0.6), (0.3, 1.5, 0.8, 0.5), (-1.7, -1.1, 0.7, 0.45), (1.7, 0.7, 0.6, 0.4)]
part("growth", "eye_spread", 9, affinity=["beam", "sentinel", "element:psychic"], attach=ANY_BODY + ["crown"],
     bones=[bone("patch", [cube((-2.2, 0, -1.6), (1.4, 0.35, 2.2)), cube((-1.0, 0, -2.4), (2.3, 0.3, 0.4)),
                           cube((1.4, 0, 0.9), (2.7, 0.22, 1.3), "muscle"), cube((-2.9, 0, -0.7), (-2.2, 0.22, 0.1), "muscle"),
                           cube((-0.3, 0, 2.2), (0.2, 0.22, 3.0), "muscle")]
                 + [cube((x - d / 2, 0.15, z - d / 2), (x + d / 2, 0.15 + b, z + d / 2), "eye") for x, z, d, b in spread_eyes])])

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

# --- rf122: the Metamorph relic's hides and tendrils (core.shape), which grow on Facsimiles too.

# Tendrils: four ropes of sinew grown out of it, swaying, each ending in a hook of bone (role cord: they hang and swing).
tendril_bones = []
# (Their roots lean towards the socket's -Z, which on a back is up: they arch up over the shoulders.)
for t, (x, z, rx, rz) in enumerate(((-1.6, 0.6, -38, 30), (1.4, -0.4, -48, -34), (-0.4, -1.2, -58, 10), (0.6, 1.4, -25, -12))):
    prev = None
    for k, w in enumerate((0.7, 0.6, 0.5, 0.4)):
        name = f"t{t}_{k}"
        tendril_bones.append(bone(name, [cube((-w, 0, -w), (w, 2.8, w)), cube((-w - 0.15, 1.6, -w - 0.15), (w + 0.15, 2.1, w + 0.15), "muscle")],
                                  parent=prev, pivot=(x, 0, z) if prev is None else (0, 2.8, 0),
                                  rot=(rx, 0, rz) if prev is None else (-12, 0, 6 if k % 2 else -6), role="cord"))
        prev = name
    tendril_bones.append(bone(f"t{t}_hook", [cube((-0.2, 0, -0.2), (0.2, 1.8, 0.2), "bone"), cube((-0.18, 1.2, -1.2), (0.18, 1.8, 0.2), "bone")],
                              parent=prev, pivot=(0, 2.8, 0), role="cord_end"))
part("growth", "tendrils", 8, affinity=["pull", "puppet", "touch", "element:blood"], attach=["back", "side_l", "side_r"],
     bones=tendril_bones)

# A carapace: overlapping plates of bone laid over the back or chest like shingles, a ridge of spines down the middle.
plates_ = []
for i in range(3):
    z0 = -4.4 + i * 2.8
    plates_ += [cube((-3.7 + i * 0.2, 0, z0), (3.7 - i * 0.2, 1.0, z0 + 3.4), "bone"),
                cube((-0.35, 1.0, z0 + 0.8), (0.35, 2.2 - i * 0.2, z0 + 1.8), "bone")]
plates_ += [cube((-3.9, 0, -4.6), (-3.3, 0.7, 4.2), "muscle"), cube((3.3, 0, -4.6), (3.9, 0.7, 4.2), "muscle")]
part("growth", "carapace", 9, stats={"armor": 4, "speed": -0.01}, affinity=["shield", "barrier", "element:earth"],
     attach=["back", "chest"], bones=[bone("plates", plates_)])

# A hump: a great knot of corded muscle swollen up over the shoulders, heavy and hard to stop.
part("growth", "hump", 8, stats={"health": 6, "knockback": 0.25, "speed": -0.01}, affinity=["knockback", "burst_damage", "element:force"],
     attach=["back"],
     bones=[bone("hump", [cube((-4, 0, -3.2), (4, 2.4, 2.8)), cube((-3.2, 2.4, -2.6), (3.2, 4.2, 2.2), "muscle"),
                          cube((-2.2, 4.2, -1.8), (2.2, 5.2, 1.4)), cube((-4.3, 0.6, -0.4), (4.3, 1.4, 0.4), "muscle"),
                          cube((-0.4, 1.0, -3.5), (0.4, 4.6, -2.6), "muscle")])])

# rf137: a pauldron: shingles of bone capping a Metamorph's shoulder and dropping down its outer side (-X), two short
# spurs raking back off the top. Grown only by a Metamorph's carapace (weight 0: no Facsimile rolls it).
part("growth", "pauldron", 0, stats={"armor": 2}, affinity=["shield", "barrier", "element:earth"], attach=["side_l", "side_r"],
     bones=[bone("cap", [cube((-2.5, 0, -2.6), (2.3, 0.8, 2.6), "bone"), cube((-2.9, 0.6, -2.2), (0.9, 1.4, 2.2), "bone"),
                         cube((-2.7, -0.4, -2.7), (2.5, 0.15, 2.7), "muscle"),
                         cube((-3.4, -3.6, -2.5), (-2.5, 0.8, 2.5), "bone"), cube((-3.7, -5.6, -2.1), (-3.0, -3.2, 2.1), "bone"),
                         cube((-3.5, -3.9, -2.3), (-2.9, -3.4, 2.3), "muscle")]),
            bone("spur0", [cube((-0.35, 0, -0.35), (0.35, 3.2, 0.35), "bone")], parent="cap", pivot=(-1.9, 1.3, 0.9), rot=(25, 0, 35)),
            bone("spur1", [cube((-0.3, 0, -0.3), (0.3, 2.3, 0.3), "bone")], parent="cap", pivot=(-1.0, 1.3, -0.8), rot=(18, 0, 28))])

# rf147: sinew roots: where a Metamorph's graft meets the body, a knot of muscle with veins of black sinew creeping out
# over the skin, so a grafted limb grows out of you rather than sitting on you. Lies flat (+Y out a hair); the veins
# run towards +X and both ways along Z. Grown only by Metamorph grafts (weight 0).
roots = [cube((-0.9, 0, -0.9), (0.9, 0.45, 0.9), "muscle"), cube((-0.5, 0.35, -0.5), (0.5, 0.6, 0.5))]
for k, (ang, ln) in enumerate(((0, 3.4), (-40, 3.0), (-80, 2.6), (40, 2.8), (80, 2.2), (-130, 1.8), (150, 1.6))):
    x, z, w = 0.4, 0.0, 0.42
    a = math.radians(ang)
    steps = int(ln / 0.8)
    for i in range(steps):
        wob = math.sin(i * 1.7 + k) * 0.35
        nx, nz = x + math.cos(a) * 0.8 - math.sin(a) * wob * 0.3, z + math.sin(a) * 0.8 + math.cos(a) * wob * 0.3
        h = w * 0.5
        roots.append(cube((min(x, nx) - h, 0, min(z, nz) - h), (max(x, nx) + h, 0.18 + w * 0.3, max(z, nz) + h),
                          "skin" if (i + k) % 3 else "muscle"))
        x, z, w = nx, nz, max(0.22, w * 0.86)
part("growth", "sinew_roots", 0, affinity=["element:blood"], attach=["back", "chest"], bones=[bone("roots", roots, role="sway")])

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
def sc(c, k):
    """A cube k times the size (about the bone's origin)."""
    return dict(c, **{"from": [round(v * k, 3) for v in c["from"]], "to": [round(v * k, 3) for v in c["to"]]})


def wing_bones(k):
    """The pair, k times the size (the generator picks the size that suits the body: see BodyGenerator.sizeWings)."""
    wl = [bone("wing_l", [sc(c, k) for c in [cube((-8, -0.7, -0.8), (0, 0.7, 0.8)), cube((-15.6, -0.5, -0.55), (-7.8, 0.5, 0.55)),
                                             cube((-17, -0.4, -2.8), (-15.4, 0.4, -0.7), "bone"),          # the thumb, a hook
                                             cube((-10, 0.05, 0.6), (-0.6, 0.25, 8), "membrane")]],         # skin under the arm
               parent="root", pivot=(-2, 1, -1), rot=(0, WING_FOLD, 0), role="wing_l")]
    for i, (at, open_, ln, w, lift) in enumerate([(-15.4, -40, 15, 6.4, 0.3), (-15.4, -13, 14, 7, 0.55), (-10, 12, 11, 8.6, 0.8)]):
        wl.append(bone(f"finger{i}_l", [sc(cube((-0.4, -0.35, 0), (0.4, 0.35, ln), "bone"), k),
                                        sc(cube((0.25, lift - 0.1, 0.4), (w, lift + 0.1, ln * 0.92), "membrane"), k)],
                       parent="wing_l", pivot=(at * k, 0, 0), rot=(0, open_ + FINGER_FOLD, 0), role="wingf_l"))
    out = [bone("root", [cube((-3, 0, -1.6), (3, 1.4, 1.6)), cube((-2.6, 0.6, -1.2), (-1.4, 1.9, 0.2), "bone"),
                         cube((1.4, 0.6, -1.2), (2.6, 1.9, 0.2), "bone")], role="wing_root")]
    return out + wl + mirror_bones(wl, lambda n: n[:-2] + "_r" if n.endswith("_l") else n)


# (Only "wings" rolls by chance; the bigger ones are swapped in for a body big enough to need them.)
for wid, k, wt in (("wings", 1.0, 6), ("wings_broad", 1.3, 0), ("wings_vast", 1.65, 0)):
    part("growth", wid, wt, provides=["winged"], stats={"health": -2, "speed": 0.01}, affinity=["levitate", "dash_strike", "element:wind"],
         attacks=["swoop"], attach=["back"], bones=wing_bones(k))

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
# rf54: the sea. A Sunken Facsimile is a fish (or an eel), built only from these parts: each requires
# "sea", the tag its generator starts from, and every land part excludes it. Something that has seen
# fish, and people, and can't keep them apart.
#
# A fish lies along the ground like a crawler (pitch 90): in its torso's own space +Y runs forward
# (head end), +Z is its back and -Z its belly (north faces are the belly: pale), X is across. A fish
# torso is one segment of four bones: "mid" (the root), "fore" (on to the head), and "aft" and "aft2"
# turned half round so their +Y runs back to the tail (roles flex1, flex2: they swing as it swims).
# Every sea socket turns a growth so its +Y grows out of the surface and its +Z runs back along the
# body (fins sweep back); on the flanks its +X is up. Heads are upright (+Y up, -Z ahead), hung on
# the neck at the middle of the body's front.

SIDE_L = (0, -90, 90)         # out of the left flank, +Z back, +X up
BACK_F = (90, 0, 0)           # out of the back, +Z back (on mid)
BACK_A = (90, 0, 180)         # the same on a bone turned half round (aft)
BELLY_F = (-90, 0, 180)       # out of the belly, +Z back (on mid)
BELLY_A = (-90, 0, 0)         # the same on aft


def belly(c):
    c.setdefault("faces", {})["north"] = "fish_belly"
    return c


def slab(w, lo, hi, y0, y1, mat="skin"):
    """A length of body across x -w..w, z lo..hi (lo the belly), from y0 to y1, pale underneath."""
    return belly(cube((-w, y0, lo), (w, y1, hi), mat))


def fish_torso(pid, weight, mid, fore, aft, aft2, extra=None, stats=None, affinity=None, provides=None):
    """mid/fore/aft/aft2 = (half width, belly z, back z, length); extra = {bone: [cubes]}."""
    extra = extra or {}
    (w, lo, hi, L), (fw, flo, fhi, fL), (aw, alo, ahi, aL), (bw, blo, bhi, bL) = mid, fore, aft, aft2
    pw = max(0.9, bw * 0.55)
    pz = (blo + bhi) / 2
    bones = [
        bone("mid", [slab(w, lo, hi, 0, L)] + extra.get("mid", []), stretch=(1.0, 1.12), role="torso"),
        bone("fore", [slab(fw, flo, fhi, 0, fL)] + extra.get("fore", []), parent="mid", pivot=(0, L, 0), role="torso"),
        bone("aft", [slab(aw, alo, ahi, 0, aL)] + extra.get("aft", []), parent="mid", pivot=(0, 0, 0), rot=(0, 0, 180),
             stretch=(1.0, 1.15), role="flex1"),
        bone("aft2", [slab(bw, blo, bhi, 0, bL), slab(pw, pz - pw, pz + pw, bL, bL + 3)] + extra.get("aft2", []),
             parent="aft", pivot=(0, aL, 0), stretch=(1.0, 1.2), role="flex2"),
    ]
    sockets = {
        "neck": sock("fore", (0, fL, (flo + fhi) / 2)),
        "fluke": sock("aft2", (0, bL + 3, pz)),
        "back": sock("mid", (0, L * 0.45, hi), BACK_F),
        "back2": sock("aft", (0, aL * 0.55, ahi), BACK_A),
        "belly": sock("mid", (0, L * 0.5, lo), BELLY_F),
        "belly2": sock("aft2", (0, bL * 0.3, blo), BELLY_A),
        "pec_l": sock("fore", (-fw, fL * 0.3, flo + (fhi - flo) * 0.3), SIDE_L),
        "side_l": sock("mid", (-w, L * 0.5, (lo + hi) / 2), SIDE_L),
        "side2_l": sock("mid", (-w, L * 0.3, (lo + hi) / 2 + 0.5), SIDE_L),
    }
    sockets["pec_r"] = mirror_socket(sockets["pec_l"])
    sockets["side_r"] = mirror_socket(sockets["side_l"])
    sockets["side2_r"] = mirror_socket(sockets["side2_l"])
    part("torso", pid, weight, sea=True, requires_any=["fish_body"], provides=provides, stats=stats, affinity=affinity,
         bones=bones, sockets=sockets)


SEA = ["sea"]
part("plan", "fish", 10, sea=True, requires_any=SEA, provides=["family:fish", "fish_body", "aquatic", "finned"],
     stats={"health": -4, "speed": 0.02}, affinity=["element:water"],
     plan={"pitch": 90, "family": "fish", "chain": "line", "segments": [1, 1],
           "limbs": {"shoulder": LIMB("none"), "hip": LIMB("none")}})
part("plan", "eel", 4, sea=True, requires_any=SEA, provides=["family:fish", "eel_body", "aquatic", "finned"],
     stats={"health": -2, "speed": 0.03}, affinity=["element:water", "element:lightning", "chain"],
     plan={"pitch": 90, "family": "fish", "chain": "line", "segments": [4, 6],
           "limbs": {"shoulder": LIMB("none"), "hip": LIMB("none")}, "extra_limbs": {"shoulder": LIMB("none"), "hip": LIMB("none")}})

# A shark's body: long, deep at the shoulders, tapering hard to the tail.
fish_torso("torpedo", 16, (4.5, -4, 4.6, 10), (4.1, -3.6, 4.2, 6), (3.7, -3.2, 4, 8), (2.4, -2.2, 2.8, 7),
           stats={"speed": 0.01}, affinity=["dash_strike", "element:water"])
# Deep-sea: a round, swollen body on a thin tail, its skin stretched shiny over the gut.
fish_torso("bulb", 10, (5.8, -5.4, 5.6, 8), (5, -4.6, 5, 4), (3.4, -3, 3.6, 5), (1.8, -1.6, 2, 6),
           extra={"mid": [cube((-4, -2, -5.7), (4, 6, -5.3), "gum")]},
           stats={"health": 6, "speed": -0.02}, affinity=["drain_mana", "element:void"])
# Armoured: bony plates over the head end and down the back, like something very old.
plates = [cube((-4.9, y, 1.5), (4.9, y + 3.2, 5.2), "bone") for y in (0.4, 3.9, 7.4)]
fish_torso("armored", 14, (4.6, -4, 4.6, 11), (4.3, -3.6, 4.4, 5), (3.6, -3, 3.8, 8), (2.2, -2, 2.6, 6),
           extra={"mid": plates + [cube((-0.6, 0, 4.6), (0.6, 11, 5.6), "bone")],
                  "fore": [cube((-4.6, 0, 1), (4.6, 5, 4.9), "bone")],
                  "aft": [cube((-0.5, 0, 3.8), (0.5, 7, 4.5), "bone")]},
           provides=["armored"], stats={"armor": 4, "health": 4, "speed": -0.015}, affinity=["shield", "element:earth"])
# Starved: the skin sunk in between ribs that stand out along both flanks.
ribs_l = [cube((-4.4, y, -3.2), (-3.6, y + 0.8, 3.6), "bone") for y in (1, 3, 5, 7, 9)]
ribs_r = [cube((3.6, y, -3.2), (4.4, y + 0.8, 3.6), "bone") for y in (1, 3, 5, 7, 9)]
fish_torso("ribbed", 12, (3.8, -3.4, 3.9, 11), (3.6, -3.2, 3.8, 5), (3, -2.6, 3.2, 8), (1.9, -1.7, 2.2, 7),
           extra={"mid": ribs_l + ribs_r + [cube((-3.85, 0.5, -3), (3.85, 10.5, 3.5), "dark")]},
           stats={"health": -4, "speed": 0.02}, affinity=["drain_stamina", "lifesteal", "element:blood"])
# Humped: a great swelling over the shoulders, heavy and slow and hard to stop.
fish_torso("humped", 10, (5, -4.4, 5, 11), (4.4, -3.8, 4.6, 5), (3.8, -3.2, 4, 8), (2.4, -2.2, 2.8, 7),
           extra={"mid": [cube((-4.2, 2, 5), (4.2, 9, 8.5)), cube((-3, 3.5, 8.5), (3, 7.5, 10))]},
           provides=["heavy"], stats={"health": 10, "speed": -0.025, "knockback": 0.3}, affinity=["knockback", "element:force"])


# --- rf55: they were people once, some of them, and it shows. ------------------------------------
FLESH = "skin_drowned_flesh"   # a person's skin, grey from the water, wherever it comes through the hide

# Mauled: something took a bite out of its left flank and it healed wrong: raw muscle, the ribs
# showing through, and on the other side a swelling as big as a head.
mauled_mid = [cube((-4.8, 1, -2.5), (-4.3, 8.5, 3), "muscle"), cube((-4.9, 2.5, -1), (-4.6, 7, 1.5), "dark")]
mauled_mid += [cube((-5.1, y, -2.2), (-4.6, y + 0.6, 2.8), "bone") for y in (2, 3.8, 5.6, 7.2)]
mauled_mid += [cube((4.3, 2, -2.6), (7.2, 7.5, 3.2)), cube((6.6, 3.2, -1.5), (7.6, 5.8, 1.8), "pustule")]
fish_torso("mauled", 16, (4.5, -4, 4.6, 10), (4.1, -3.6, 4.2, 6), (3.7, -3.2, 4, 8), (2.4, -2.2, 2.8, 7),
           extra={"mid": mauled_mid, "aft": [cube((3.6, 1, -1), (4.1, 5, 2.5), "muscle"), cube((3.7, 1.5, -0.4), (4.2, 4.5, 0.4), "bone")]},
           stats={"health": 2}, affinity=["lifesteal", "element:blood"])
# Fused: a person's chest grown into its throat, ribs and all, and their shoulder blades
# standing out of its back where the dorsal fin should be.
fused_fore = [cube((-3.2, 0.5, -4.5), (3.2, 5.5, -3.2), FLESH), cube((-0.6, 2.2, -4.7), (0.6, 3, -4.4), "dark")]
fused_fore += [cube((-3, y, -4.75), (3, y + 0.45, -4.45), "bone") for y in (0.9, 2.0, 4.0, 5.0)]
fused_mid = [cube((-3.4, 1, 4.4), (-0.6, 4.5, 5.6), FLESH), cube((0.6, 1.4, 4.4), (3.2, 4.8, 5.5), FLESH)]
fused_mid += [cube((-0.35, y, 4.5), (0.35, y + 0.8, 5.3), "bone") for y in (0.5, 2, 3.5, 5, 6.5, 8)]
fish_torso("fused", 12, (4.4, -4, 4.4, 10), (4.0, -3.6, 4.0, 6), (3.6, -3.2, 3.8, 8), (2.3, -2.1, 2.6, 7),
           extra={"fore": fused_fore, "mid": fused_mid}, provides=["face"],
           stats={"health": 3}, affinity=["puppet", "confuse", "element:psychic"])
# Lopsided: one side grown out far past the other, the swelling blistered and veined.
lop_mid = [cube((-6.4, 0.8, -3.2), (-4.4, 9, 3.6)), cube((-7.4, 2.5, -2), (-6.2, 7, 2.4)),
           cube((-7.6, 3.5, -0.8), (-7.2, 5, 0.6), "pustule"), cube((-6.6, 7.5, 1.5), (-6.2, 8.6, 2.6), "pustule")]
fish_torso("lopsided", 12, (4.4, -4, 4.4, 10), (4.0, -3.6, 4.2, 6), (3.6, -3.2, 3.8, 8), (2.3, -2.1, 2.6, 7),
           extra={"mid": lop_mid, "aft2": [cube((2.2, 1, -1.5), (3.6, 5, 2.2))]},
           stats={"health": 5, "speed": -0.01}, affinity=["damage_over_time", "element:corrosive"])


def eel_torso(pid, weight, extra, stats=None, affinity=None):
    """One link of an eel: a tube with a low fin ribbon along its back. Root at the tail end."""
    bones = [bone("seg", [slab(2.4, -2.4, 2.8, 0, 9), cube((-0.2, 0, 2.8), (0.2, 9, 4.2), "fin_ray")] + extra,
                  stretch=(1.0, 1.1), role="torso")]
    sockets = {"neck": sock("seg", (0, 9, 0.2)), "tail": sock("seg", (0, 0, 0.2)), "fluke": sock("seg", (0, 9, 0.2)),
               "pec_l": sock("seg", (-2.4, 7, -1), SIDE_L), "side_l": sock("seg", (-2.4, 4.5, 0.2), SIDE_L),
               "belly": sock("seg", (0, 4.5, -2.4), BELLY_F)}
    sockets["pec_r"] = mirror_socket(sockets["pec_l"])
    sockets["side_r"] = mirror_socket(sockets["side_l"])
    part("torso", pid, weight, sea=True, requires_any=["eel_body"], stats=stats, affinity=affinity, bones=bones, sockets=sockets)


eel_torso("eel_link", 20, [], affinity=["chain", "element:lightning"])
eel_torso("banded_link", 12, [cube((-2.6, y, -2.6), (2.6, y + 1.2, 3), "muscle") for y in (1.5, 5.5)],
          stats={"health": 2}, affinity=["drain_stamina", "element:blood"])

# --- sea heads: upright, the snout out along -Z, centred on the neck -------------------------------

EYE_F = "eye_fish"


def fish_eyes(x, y, z, s=1.0):
    return [cube((-x - 0.2, y - s / 2, z - s / 2), (-x + 0.05, y + s / 2, z + s / 2), EYE_F),
            cube((x - 0.05, y - s / 2, z - s / 2), (x + 0.2, y + s / 2, z + s / 2), EYE_F)]


def row(points, top, bottom, w=0.3, mat="teeth"):
    """Teeth at (x, z) points, from y top down to bottom (or up, if bottom > top)."""
    lo, hi = min(top, bottom), max(top, bottom)
    return [cube((x - w, lo, z - w), (x + w, hi, z + w), mat) for x, z in points]


def u_shape(half, back, front, n):
    """Points along a U: down both sides from back to front, and across the front."""
    pts = []
    for i in range(n):
        z = back + (front - back) * i / max(1, n - 1)
        pts += [(-half, z), (half, z)]
    for i in range(1, 4):
        pts.append((-half + 2 * half * i / 4, front))
    return pts


def head_part(pid, weight, bones, provides, attacks, affinity, stats=None, sockets=None, eel=False):
    part("head", pid, weight, sea=True, requires_any=["eel_body"] if eel else ["fish_body"], provides=provides, attacks=attacks,
         affinity=affinity, stats=stats, bones=bones, sockets=sockets or {})


def jaw_bone(half, depth, length, teeth_n, pivot_y=-1.0, mat_teeth="fang", parent="head", z0=0.5):
    """A lower jaw hinged at the back of the mouth: a slab under the head with a row of teeth along its rim."""
    cubes = [cube((-half, -depth, -length), (half, 0, z0), "skin", {"up": "gum", "down": "fish_belly"})]
    cubes += row(u_shape(half - 0.5, -1, -length + 0.6, teeth_n), 0, 0.9, 0.28, mat_teeth)
    return bone("jaw", cubes, parent=parent, pivot=(0, pivot_y, 0), role="jaw")


def gill_marks(x, y0, y1, zs):
    out = []
    for z in zs:
        out += [cube((-x - 0.1, y0, z), (-x + 0.05, y1, z + 0.35), "dark"), cube((x - 0.05, y0, z), (x + 0.1, y1, z + 0.35), "dark")]
    return out


# A shark's: a long pointed snout over an underslung jaw full of serrated teeth, flat black eyes.
shark = [cube((-4.1, -1, -8), (4.1, 4.2, 0.5), "skin", {"down": "fish_belly"}),
         cube((-3.1, -0.4, -11), (3.1, 3.4, -8), "skin", {"down": "fish_belly"}),
         cube((-2, 0.2, -12.6), (2, 2.6, -11), "skin", {"down": "fish_belly"})]
shark += fish_eyes(3.5, 2.2, -6.8, 1.1) + gill_marks(4.1, -2.4, 2.2, (-2.6, -1.6, -0.6))
shark += row(u_shape(3.4, -1.5, -8.5, 4), -1, -2.1, 0.3, "fang")
head_part("shark_jaws", 16, [bone("head", shark, role="head"), jaw_bone(3.6, 2.8, 9, 4)],
          ["jaws"], ["thrash", "drown"], ["shred", "lifesteal", "element:blood"], stats={"attack": 2},
          sockets={"crown": sock("head", (0, 4.2, -4)), "chin": sock("jaw", (0, -2.8, -6), (180, 0, 0))})

# A hammerhead's: the head stretched out sideways into a flat blade, an eye at each end.
hammer = [cube((-3.6, -0.8, -6), (3.6, 3.6, 0.5), "skin", {"down": "fish_belly"}),
          cube((-10, 0, -9), (10, 2.6, -5), "skin", {"down": "fish_belly"}),
          cube((-11, 0.3, -8.4), (-10, 2.3, -6), EYE_F), cube((10, 0.3, -8.4), (11, 2.3, -6), EYE_F)]
hammer += row(u_shape(2.6, -1, -5.5, 3), -0.8, -1.7, 0.28, "fang") + gill_marks(3.6, -2, 2, (-2, -1, 0))
head_part("hammer", 10, [bone("head", hammer, role="head"), jaw_bone(3, 2.4, 6, 3)],
          ["jaws"], ["ram", "thrash"], ["knockback", "element:force"], stats={"attack": 1, "knockback": 0.2},
          sockets={"crown": sock("head", (0, 2.6, -7))})

# An angler's: a huge underbite, the lower jaw jutting past the upper, crammed with needles that
# point every which way; tiny eyes. (A lure on its crown suits it.)
angler = [cube((-4.6, 0, -6), (4.6, 5, 0.5), "skin"), cube((-3.8, 0.6, -7.5), (3.8, 3.6, -6), "skin")]
angler += fish_eyes(4.2, 3.6, -3.5, 0.7)
ar = random.Random(7731)
needles = []
for i in range(9):
    x = -3.6 + i * 0.9
    ln = ar.uniform(1.6, 3.6)
    needles.append(bone(f"needle{i}", [cube((-0.18, 0, -0.18), (0.18, ln, 0.18), "fang")], parent="jaw",
                        pivot=(x, 0, -9 + abs(x) * 0.3), rot=(ar.uniform(-35, 10), 0, ar.uniform(-25, 25)), role="teeth"))
angler_jaw = bone("jaw", [cube((-4.8, -3.6, -9.5), (4.8, 0, 0.5), "skin", {"up": "gum", "down": "fish_belly"})],
                  parent="head", pivot=(0, 0, 0), rot=(-8, 0, 0), role="jaw")
head_part("angler", 14, [bone("head", angler, role="head"), angler_jaw] + needles,
          ["jaws", "deep"], ["devour"], ["drain_mana", "summon", "element:void"],
          sockets={"crown": sock("head", (0, 5, -4)), "chin": sock("jaw", (0, -3.6, -6), (180, 0, 0))})

# A gulper's: almost all mouth. A little skull with pinhead eyes, and a jaw hinged far back that drops
# open into a pouch big enough to take you in.
gulper = [cube((-3, 0.5, -4), (3, 3.5, 0.5), "skin"), cube((-2.4, 0.6, -10), (2.4, 2.4, -4), "skin")]
gulper += fish_eyes(2.4, 2.8, -3, 0.5) + row([(x, -9.5 + abs(x) * 0.2) for x in (-2, -1, 0, 1, 2)], 0.6, -0.4, 0.22, "fang")
pouch = bone("jaw", [cube((-3.6, -5.5, -10), (3.6, 0, 0.5), "skin", {"up": "dark", "down": "fish_belly"}),
                     cube((-3.8, -6.2, -7), (3.8, -5.5, -1), "gum")],
             parent="head", pivot=(0, 0.5, 0.5), role="jaw")
head_part("gulper", 10, [bone("head", gulper, role="head"), pouch],
          ["jaws", "deep"], ["devour", "drown"], ["lifesteal", "element:void"], stats={"health": 3},
          sockets={"crown": sock("head", (0, 3.5, -2))})

# A pressed face: a fish's head with a person's face set flat into its front, too wide apart and too
# still, and a person's teeth along its lips.
pressed = [cube((-4.2, -3, -6), (4.2, 4.6, 0.5), "skin", {"north": "face_human", "down": "fish_belly"}),
           cube((-3.4, -3.4, -6.4), (3.4, -2.8, -5.6), "teeth")]
pressed += fish_eyes(4.2, 2.5, -2.5, 1.2)
head_part("pressed_face", 18, [bone("head", pressed, role="head"), jaw_bone(3.8, 1.8, 6, 3, pivot_y=-3, mat_teeth="teeth")],
          ["face", "jaws"], ["devour"], ["confuse", "puppet", "element:psychic"],
          sockets={"crown": sock("head", (0, 4.6, -3)), "chin": sock("jaw", (0, -1.8, -4), (180, 0, 0))})

# A catfish's: broad and flat, the mouth wide across the front, whiskers trailing from its lips.
cat = [cube((-5, -1, -7), (5, 3, 0.5), "skin", {"down": "fish_belly"}), cube((-4, -0.6, -8.5), (4, 2, -7), "skin")]
cat += fish_eyes(4.6, 2, -5.5, 0.8)
whiskers = []
for side in (-1, 1):
    for k, (x, ln, rx) in enumerate([(3.8, 9, -20), (2.4, 6, -35)]):
        whiskers.append(bone(f"whisker{k}{'l' if side < 0 else 'r'}", [cube((-0.2, -ln, -0.2), (0.2, 0, 0.2), "skin")],
                             parent="head", pivot=(side * x, 0, -8.2), rot=(rx, 0, side * 20), stretch=(1.0, 1.3), role="sway"))
head_part("barbel_head", 12, [bone("head", cat, role="head"), jaw_bone(4.2, 1.6, 8.3, 4, mat_teeth="teeth")] + whiskers,
          ["jaws", "barbeled"], ["drown"], ["touch", "element:earth", "element:water"], stats={"health": 2},
          sockets={"crown": sock("head", (0, 3, -3))})

# An eel's: a moray's narrow head, its mouth always a little open, hooked teeth inside.
moray = [cube((-2.5, -0.5, -7), (2.5, 3, 0.5), "skin", {"down": "fish_belly"})] + fish_eyes(2.4, 2, -5.2, 0.7)
moray += row(u_shape(2, -1, -6.5, 4), -0.5, -1.3, 0.22, "fang")
head_part("moray", 18, [bone("head", moray, role="head"),
                        bone("jaw", [cube((-2.3, -1.6, -6.8), (2.3, 0, 0.5), "skin", {"up": "gum", "down": "fish_belly"})]
                             + row(u_shape(1.8, -1, -6.2, 4), 0, 0.8, 0.22, "fang"),
                             parent="head", pivot=(0, -0.5, 0), rot=(-14, 0, 0), role="jaw")],
          ["jaws"], ["thrash", "drown"], ["shred", "element:lightning"], eel=True,
          sockets={"crown": sock("head", (0, 3, -3))})

# A lamprey's: no jaw at all, a round sucking disc ringed with teeth, facing straight ahead.
disc = [cube((-2.8, -2.4, -3), (2.8, 3.2, 0.5), "skin", {"north": "gum"})]
for k in range(10):
    a = k * math.pi / 5
    disc.append(cube((1.9 * math.cos(a) - 0.25, 0.4 + 1.9 * math.sin(a) - 0.25, -4.4), (1.9 * math.cos(a) + 0.25, 0.4 + 1.9 * math.sin(a) + 0.25, -3), "fang"))
disc.append(cube((-0.8, -0.4, -3.1), (0.8, 1.2, -2.9), "dark"))
head_part("lamprey_disc", 10, [bone("head", disc, role="head")], ["mouth"], ["devour"], ["lifesteal", "drain_stamina", "element:blood"],
          eel=True)

# A face in the maw: a shark's head with someone inside it. Their face looks out from the back of
# its throat between the teeth, and their fingers grip its lips from the inside.
maw = [cube((-4.1, 0, -8), (4.1, 4.2, 0.5), "skin", {"down": "gum"}),
       cube((-3.1, 0.4, -11), (3.1, 3.4, -8), "skin", {"down": "gum"}), cube((-2, 0.6, -12.6), (2, 2.6, -11), "skin"),
       cube((-3.6, -2.8, -6), (3.6, 0, 0.5), "dark"), cube((-1.9, -2.4, -6.3), (1.9, 0.6, -5.9), FLESH, {"north": "face_human"})]
maw += fish_eyes(3.5, 2.6, -6.8, 1.1) + gill_marks(4.1, -2.4, 2.2, (-2.6, -1.6, -0.6))
maw += row(u_shape(3.4, -1.5, -8.5, 4), 0, -1.1, 0.3, "fang")
maw_jaw = jaw_bone(3.6, 2.8, 9, 4)
maw_jaw["rot"] = [-12, 0, 0]
for side in (-1, 1):
    maw_jaw["cubes"] += [cube((side * 1.6 + k * 0.5 - 0.2, 0, -8.2), (side * 1.6 + k * 0.5 + 0.2, 1.4, -7.6), FLESH) for k in (-1, 0, 1)]
head_part("face_in_maw", 18, [bone("head", maw, role="head"), maw_jaw],
          ["jaws", "face"], ["thrash", "devour"], ["puppet", "lifesteal", "element:blood"], stats={"attack": 1, "health": 2},
          sockets={"crown": sock("head", (0, 4.2, -4)), "chin": sock("jaw", (0, -2.8, -6), (180, 0, 0))})

# A skull for a snout: a person's skull drawn out long and narrow, bare bone, people's teeth all
# down its length, small dull eyes far back in the sockets, the skin hanging off it in strips.
skull = [cube((-3.4, 0, -4), (3.4, 5.2, 1), "bone"), cube((-2.4, 0, -10.5), (2.4, 2.8, -4), "bone"),
         cube((-2.9, 2.6, -4.25), (-0.7, 4.4, -3.95), "dark"), cube((0.7, 2.6, -4.25), (2.9, 4.4, -3.95), "dark"),
         cube((-2.1, 3.1, -4.1), (-1.5, 3.7, -3.9), "eye"), cube((1.5, 3.1, -4.1), (2.1, 3.7, -3.9), "eye"),
         cube((-0.6, 1.2, -10.7), (0.6, 2.2, -10.4), "dark"), cube((-3.5, -1, -2), (3.5, 0, 1), "skin")]
skull += row(u_shape(2.1, -4.2, -10, 5), 0, -0.9, 0.24, "teeth")
skull_jaw = bone("jaw", [cube((-2.3, -1.8, -10), (2.3, 0, 0.5), "bone")] + row(u_shape(1.9, -4, -9.6, 5), 0, 0.8, 0.22, "teeth"),
                 parent="head", pivot=(0, -0.2, 0), role="jaw")
strips = [bone(f"strip{i}", [cube((-0.6, -4.5, -0.1), (0.6, 0, 0.15), "skin")], parent="head", pivot=(x, 5.2, z),
               rot=(rx, 0, rz), role="sway") for i, (x, z, rx, rz) in enumerate(((-3, 0.5, 70, -20), (2.4, -1, 80, 25), (0.3, 0.8, 95, 5)))]
head_part("skull_snout", 14, [bone("head", skull, role="head"), skull_jaw] + strips,
          ["jaws", "skull"], ["thrash"], ["shred", "element:void", "drain_mana"], stats={"attack": 2, "health": -2},
          sockets={"crown": sock("head", (0, 5.2, -1.5))})

# --- sea growths ------------------------------------------------------------------------------------


def sea_growth(pid, weight, attach, bones, provides=None, attacks=None, affinity=None, stats=None):
    part("growth", pid, weight, sea=True, requires_any=SEA, attach=attach, provides=provides, attacks=attacks,
         affinity=affinity, stats=stats, bones=bones)


def fin_plate(pts, base_y=0.0, thick=0.18, mat="fin_ray", step=0.8):
    """A thin fin (in the YZ plane) outlined by (y, z) points from its root outwards, built as slices."""
    cubes = []
    for (y0, z0a, z0b), (y1, z1a, z1b) in zip(pts, pts[1:]):
        n = max(1, int(abs(y1 - y0) / step))
        for i in range(n):
            t0, t1 = i / n, (i + 1) / n
            ya, yb = y0 + (y1 - y0) * t0, y0 + (y1 - y0) * t1
            za = min(z0a + (z1a - z0a) * t0, z0a + (z1a - z0a) * t1)
            zb = max(z0b + (z1b - z0b) * t0, z0b + (z1b - z0b) * t1)
            cubes.append(cube((-thick, base_y + ya, za), (thick, base_y + yb, zb), mat))
    return cubes


# Pectoral fins: always a pair, on the front flanks (the generator grows the right one as the left's mirror).
# Each hangs from an empty root on the socket, so its own turn (the droop, and the animation's
# sculling) is about the fin's own back-running axis rather than added to the socket's.


def pec(bones, droop):
    root = bone("pec_root", [], role="growth")
    out = [root]
    for b in bones:
        b = dict(b)
        if "parent" not in b:
            b["parent"] = "pec_root"
            r = b.get("rot", [0, 0, 0])
            b["rot"] = [r[0], r[1], droop]
        out.append(b)
    return out


sea_growth("pec_fin", 30, ["pec_l"], pec([bone("pec", fin_plate([(0, -1.5, 3), (4, 0.5, 5), (8, 3.5, 6.5), (10, 5.8, 6.8)], mat="skin"),
                                               role="pec")], 22),
           affinity=["dash_strike"])
sea_growth("frill_fin", 14, ["pec_l"], pec([bone("pec", [c for i, y in enumerate((2, 4.5, 7, 9.5))
                                                     for c in [cube((-0.15, 0, i * 1.6), (0.15, y + 1, i * 1.6 + 0.3), "bone")]]
                                             + fin_plate([(0, -0.5, 5.5), (5, 0.5, 6), (9, 3.5, 6.5)]),
                                             role="pec")], 18),
           affinity=["damage_over_time", "element:corrosive"], provides=["venomous"])
# A hand, webbed between the fingers and turned to row.
hand_fin = [cube((-0.4, 0, -1.4), (0.4, 3, 1.4))]
for k, z in enumerate((-1.1, -0.35, 0.4, 1.15)):
    hand_fin.append(cube((-0.25, 3, z - 0.25), (0.25, 7 + (k % 2), z + 0.25)))
hand_fin += fin_plate([(3, -1.2, 1.4), (6.5, -1, 1.3)], thick=0.12, mat="membrane")
sea_growth("hand_fin", 8, ["pec_l"], pec([bone("pec", hand_fin, role="pec")], 25), affinity=["touch", "puppet"], provides=["hand_fins"])
sea_growth("lobe_fin", 10, ["pec_l"], pec([bone("lobe", [cube((-0.8, 0, -1.2), (0.8, 3.5, 1.4))], role="pec"),
                                            bone("pec", fin_plate([(0, -1.2, 2), (3, -0.2, 3.5), (5, 1.4, 3.6)]), parent="lobe",
                                                 pivot=(0, 3.5, 0), role="pec")], 20),
           stats={"health": 1}, affinity=["shield"])

# A person's arm for a fin, grey and swollen, rowing with it; the hand opens and clenches.
arm_hand = [cube((-1.1, 0, -0.45), (1.1, 2.2, 0.45), "palm")]
arm_hand += [cube((x - 0.22, 2.2, -0.22), (x + 0.22, 2.2 + ln, 0.22), FLESH) for x, ln in ((-0.8, 2), (-0.27, 2.5), (0.27, 2.4), (0.8, 1.9))]
arm_hand += [cube((1.1, 0.4, -0.2), (2.4, 0.9, 0.2), FLESH)]
sea_growth("arm_fin", 20, ["pec_l"], pec([bone("pec", [cube((-0.95, 0, -0.95), (0.95, 5.5, 0.95), FLESH)], role="pec"),
                                          bone("forearm", [cube((-0.8, 0, -0.8), (0.8, 5, 0.8), FLESH)], parent="pec", pivot=(0, 5.5, 0),
                                               rot=(35, 0, 0), role="twitch"),
                                          bone("hand", arm_hand, parent="forearm", pivot=(0, 5, 0), rot=(10, 0, 0), role="grasp")], 18),
           affinity=["touch", "puppet"], provides=["hand_fins"])
# Torn off: a ragged stump where a fin was, bone through the meat.
sea_growth("stump", 6, ["pec_l"], pec([bone("pec", [cube((-1.1, 0, -1.1), (1.1, 2, 1.1)), cube((-1, 2, -1), (1, 2.4, 1), "muscle"),
                                                    cube((-0.3, 2, -0.3), (0.3, 3.8, 0.3), "bone")], role="twitch")], 30),
           stats={"health": -1}, affinity=["lifesteal"])

# Tails, on the end of the body. A shark's crescent, the top lobe longer; it rams with it.
sea_growth("crescent_tail", 26, ["fluke"], [bone("tail", fin_plate([(0, -1.3, 1.3), (2, -3, 3.6), (4, -4.5, 6.5), (6, -5, 9),
                                                             (7, -4.2, 10.5), (8, -2, 11)]), role="tail")],
           attacks=["ram"], affinity=["dash_strike", "element:force"], stats={"speed": 0.01})
sea_growth("fan_tail", 18, ["fluke"], [bone("tail", fin_plate([(0, -1.5, 1.5), (3, -4, 4), (6, -6, 6), (7, -5.6, 5.6)]), role="tail")],
           affinity=["shield", "element:water"])
whip = [bone("tail", [cube((-0.5, 0, -0.5), (0.5, 6, 0.5))], rot=(0, 0, 0), stretch=(1.0, 1.3), role="tail"),
        bone("tail2", [cube((-0.35, 0, -0.35), (0.35, 6, 0.35))], parent="tail", pivot=(0, 6, 0), stretch=(1.0, 1.3), role="tail"),
        bone("barb", [cube((-0.25, 0, -0.6), (0.25, 3, 0.6), "bone")], parent="tail2", pivot=(0, 6, 0), role="tail")]
sea_growth("whip_tail", 10, ["fluke"], whip, attacks=["thrash"], affinity=["damage_over_time", "element:corrosive"],
           provides=["venomous"])
# Two feet, toes and all, grown together at the ankle, webbed: they kick for it.
feet = []
for side in (-1, 1):
    feet.append(bone(f"foot{'l' if side < 0 else 'r'}", [cube((-0.5, 0, -1.4), (0.5, 5, 1.4))]
                     + [cube((-0.3, 5, z - 0.3), (0.3, 6.6, z + 0.3)) for z in (-1.1, -0.37, 0.37, 1.1)]
                     + fin_plate([(5, -1.1, 1.1), (6.4, -1.1, 1.1)], thick=0.1, mat="membrane"),
                     pivot=(0, 0, 0), rot=(side * 32, 0, 0), role="tail"))
sea_growth("foot_tail", 6, ["fluke"], [bone("ankle", [cube((-1, 0, -1), (1, 1.6, 1))], role="tail")]
           + [dict(b, parent="ankle", pivot=[0, 1.6, 0]) for b in feet],
           affinity=["blink", "element:psychic"], provides=["feet"])

# On the back: a shark's triangle, a tall spined sail, or a row of spines.
sea_growth("dorsal_fin", 22, ["back"], [bone("dorsal", fin_plate([(0, -2.5, 3.5), (3, -0.8, 4), (6, 1.5, 4.4), (8, 3.8, 4.6)], mat="skin"),
                                             role="dorsal")],
           affinity=["dash_strike"], provides=["dorsal"])
sail = []
for i, ln in enumerate((7, 9, 10, 9.5, 8, 6, 4)):
    z = -3 + i * 1.3
    sail.append(cube((-0.22, 0, z - 0.22), (0.22, ln, z + 0.22), "bone"))
sail += fin_plate([(0, -3, 5), (6, -2.4, 4.6), (9, -1.5, 2.2)])
sea_growth("sail_fin", 10, ["back"], [bone("sail", sail, role="dorsal")], affinity=["aura", "element:lightning"], provides=["dorsal"])
sea_growth("spine_row", 12, ["back", "back2"], [bone("spines", [cube((-0.25, 0, z - 0.25), (0.25, ln, z + 0.25), "bone")
                                                                 for z, ln in ((-3, 3), (-1.5, 4.2), (0, 3.6), (1.5, 2.8), (3, 2))],
                                                      rot=(25, 0, 0), role="dorsal")],
           stats={"armor": 1}, affinity=["terrain_spikes", "element:earth"])
sea_growth("second_dorsal", 14, ["back2"], [bone("dorsal2", fin_plate([(0, -1.2, 1.8), (2.5, 0, 2.2), (3.5, 1.2, 2.2)], mat="skin"),
                                                 role="dorsal")])
sea_growth("pelvic_fins", 14, ["belly", "belly2"], [bone("pelvic", [c for x in (-2, 2) for c in
                                                                    [cube((x - 0.15, 0, -0.5), (x + 0.15, 2.4, 2.5), "fin_ray"),
                                                                     cube((x - 0.15, 2.4, 1), (x + 0.15, 3.4, 3.2), "fin_ray")]],
                                                          role="pec")])

# Gill slits down the flank, each under a flap that lifts as it breathes.
gill_s = [bone("slits", [cube((-0.1, -0.05, z), (2.2, 0.15, z + 0.3), "dark") for z in (-2, -1, 0, 1)], role="growth")]
for i, z in enumerate((-2, -1, 0, 1)):
    gill_s.append(bone(f"flap{i}", [cube((-0.1, 0, 0), (2.2, 0.25, 0.8))], parent="slits", pivot=(0, 0.15, z + 0.3), rot=(-4, 0, 0), role="gill"))
sea_growth("gill_slits", 12, ["side_l", "side_r"], gill_s, provides=["gilled"], affinity=["element:water", "drain_stamina"])

# Lights: rows of glowing spots along the flank or belly; a lure dangling on a rod from the crown.
sea_growth("photophores", 10, ["side_l", "side_r", "belly"],
           [bone("lights", [cube((x - 0.4, 0, z - 0.4), (x + 0.4, 0.3, z + 0.4), "glow") for x, z in
                            ((-1.5, -3), (0.5, -2), (-0.8, -0.5), (1.2, 0.8), (-1, 2.2), (0.6, 3.5))], role="growth")],
           provides=["glowing"], affinity=["confuse", "element:psychic"])
lure = [bone("rod", [cube((-0.3, 0, -0.3), (0.3, 6, 0.3), "bone")], rot=(-38, 0, 0), stretch=(1.0, 1.4), role="sway"),
        bone("rod2", [cube((-0.25, 0, -0.25), (0.25, 4, 0.25), "bone")], parent="rod", pivot=(0, 6, 0), rot=(-55, 0, 0), role="sway"),
        bone("bulb", [cube((-0.9, -1.8, -0.9), (0.9, 0, 0.9), "glow"), cube((-0.3, -2.4, -0.3), (0.3, -1.8, 0.3), "glow")],
             parent="rod2", pivot=(0, 4, 0), rot=(80, 0, 0), role="lure")]
sea_growth("lure", 10, ["crown"], lure, provides=["glowing", "lure"], affinity=["confuse", "summon", "element:psychic"])
sea_growth("barbels", 12, ["chin"], [bone(f"barbel{i}", [cube((-0.2, 0, -0.2), (0.2, ln, 0.2))], pivot=(x, 0, 0),
                                          rot=(-15, 0, x * 6), stretch=(1.0, 1.4), role="sway")
                                     for i, (x, ln) in enumerate(((-1.6, 6), (-0.5, 8), (0.5, 7.5), (1.6, 5.5)))],
           provides=["barbeled"], affinity=["touch", "element:earth"])
# Crusts and wounds of the deep: barnacles, and old hooks still in it, their lines trailing.
sea_growth("barnacles", 10, ["back", "back2", "side_l", "side_r", "belly", "crown"],
           [bone("crust", [cube((x - s, 0, z - s), (x + s, s * 1.2, z + s), "bone") for x, z, s in
                           ((-1.5, -1.2, 0.9), (0.8, -1.8, 0.7), (0.2, 0.5, 1.1), (-1.2, 1.8, 0.6), (1.6, 1.4, 0.8))]
                     + [cube((x - 0.3, s * 1.2, z - 0.3), (x + 0.3, s * 1.2 + 0.1, z + 0.3), "dark") for x, z, s in
                        ((-1.5, -1.2, 0.9), (0.2, 0.5, 1.1), (1.6, 1.4, 0.8))], role="growth")],
           stats={"armor": 1}, affinity=["shield", "element:earth"])
hooks = []
for i, (x, z) in enumerate(((-1.2, -1), (1, 0.5), (0, 2))):
    hooks.append(bone(f"hook{i}", [cube((-0.15, 0, -0.15), (0.15, 1.6, 0.15), "cloth"), cube((-0.15, 1.6, -0.15), (0.15, 1.8, 0.8), "cloth")],
                      pivot=(x, 0, z), rot=(20 - i * 15, 0, (i - 1) * 25), role="growth"))
    hooks.append(bone(f"line{i}", [cube((-0.06, 0, -0.06), (0.06, 9, 0.06), "cloth")], parent=f"hook{i}", pivot=(0, 0.2, 0),
                      rot=(110, 0, 0), stretch=(1.0, 1.5), role="sway"))
sea_growth("hooks", 6, ["back", "side_l", "side_r", "back2"], hooks, affinity=["pull", "tether"])

# What's left of the people in it (each provides "remnant": the generator always grows one or more).
FLANKS = ["side_l", "side_r", "side2_l", "side2_r"]


def remnant(pid, weight, attach, bones, **kw):
    kw["provides"] = ["remnant"] + kw.get("provides", [])
    sea_growth(pid, weight, attach, bones, **kw)


# A face pushed out through the hide from inside, the skin torn back round it.
face_out = [cube((-2.3, 0, -1.9), (2.3, 0.9, 1.9), FLESH, {"up": "face_human"})]
face_out += [cube((-2.9, 0, -2.5), (2.9, 0.6, -1.9), "gum"), cube((-2.9, 0, 1.9), (2.9, 0.6, 2.4), "gum"),
             cube((-2.9, 0, -1.9), (-2.3, 0.5, 1.9), "gum"), cube((2.3, 0, -1.9), (2.7, 0.5, 1.9), "gum")]
remnant("flank_face", 16, FLANKS + ["back"], [bone("face", face_out, role="twitch"),
                                              bone("flap", [cube((-1.5, 0, 0), (1.5, 0.25, 3.2), "skin")], parent="face",
                                                   pivot=(-1.2, 0.6, 2.4), rot=(-30, 0, 15), role="sway")],
        affinity=["confuse", "puppet", "element:psychic"], provides=["face"])
# Torn open down the side: dark inside, the ribs standing out of the wound, ragged skin hanging.
breach = [cube((-2.4, -0.2, -3), (2.4, 0.25, 3), "dark"), cube((-2.8, 0, -3.4), (2.8, 0.5, -3), "gum"),
          cube((-2.8, 0, 3), (2.8, 0.5, 3.4), "gum"), cube((-1, 0, -1), (1, 0.6, 1.5), "muscle")]
ribs = [bone(f"rib{i}", [cube((-0.25, -0.6, -0.25), (0.25, ln, 0.25), "bone")], pivot=(x, 0.2, z), rot=(0, 0, rz), role="growth")
        for i, (x, z, ln, rz) in enumerate(((2.2, -2.2, 3.2, 38), (2.2, -0.6, 3.6, 34), (2.2, 1, 3.4, 40), (-2.2, -1.4, 3, -36),
                                            (-2.2, 0.4, 3.4, -32), (-2.2, 2.2, 2.6, -40)))]
remnant("rib_breach", 16, FLANKS + ["belly"], [bone("wound", breach, role="growth")] + ribs
        + [bone("tatter", [cube((-0.9, -3.5, -0.1), (0.9, 0, 0.15), "skin")], pivot=(-2.4, 0.4, 2.6), rot=(70, 0, 0), role="sway")],
        stats={"health": -1}, affinity=["lifesteal", "element:blood"])
# A person's mouth split open across its belly, lips and all, too many of their teeth, and a tongue.
mouth = [cube((-2.2, -0.2, -1.2), (2.2, 0.2, 1.2), "dark"), cube((-2.6, 0, -1.8), (2.6, 0.9, -1.1), "gum"),
         cube((-2.6, 0, 1.1), (2.6, 0.9, 1.8), "gum")]
mouth += row([(x, -1.05) for x in (-1.8, -1.2, -0.6, 0, 0.6, 1.2, 1.8)], 0.3, 1.2, 0.25, "teeth")
mouth += row([(x, 1.05) for x in (-1.5, -0.9, -0.3, 0.3, 0.9, 1.5)], 0.3, 1.1, 0.25, "teeth")
remnant("belly_mouth", 14, ["belly", "belly2"] + FLANKS, [bone("lips", mouth, role="growth"),
                                                          bone("tongue", [cube((-0.8, 0, -0.4), (0.8, 4, 0.4), "gum")], pivot=(0, 0.3, 0.3),
                                                               rot=(40, 0, 0), stretch=(1.0, 1.3), role="sway")],
        attacks=["devour"], affinity=["lifesteal", "element:void"], provides=["mouth"])
# Arms reaching up out of its back where a fin should be, hands open, clutching at the water.


def reaching(i, x, z, ln, rx, rz):
    hand_ = [cube((-0.9, 0, -0.35), (0.9, 1.8, 0.35), "palm")]
    hand_ += [cube((fx - 0.18, 1.8, -0.18), (fx + 0.18, 3.6, 0.18), FLESH) for fx in (-0.66, -0.22, 0.22, 0.66)]
    return [bone(f"arm{i}", [cube((-0.7, 0, -0.7), (0.7, ln, 0.7), FLESH)], pivot=(x, 0, z), rot=(rx, 0, rz), role="dorsal"),
            bone(f"hand{i}", hand_, parent=f"arm{i}", pivot=(0, ln, 0), role="grasp")]


remnant("reaching_arms", 14, ["back", "back2"], reaching(0, -1, -1.5, 7, 15, 12) + reaching(1, 0.8, 1, 5.5, 30, -10)
        + reaching(2, 0.2, 3, 3.5, 45, 4), affinity=["pull", "puppet"], provides=["hand_fins"])
# A person's legs, still in the rags of their trousers, hanging from its belly and trailing behind it.
legs = []
for side in (-1, 1):
    n = "l" if side < 0 else "r"
    legs += [bone(f"thigh{n}", [cube((-0.9, 0, -0.9), (0.9, 6, 0.9), FLESH), cube((-1.05, 0.5, -1.05), (1.05, 3.5, 1.05), "cloth")],
                  pivot=(side * 1.2, 0, 0), rot=(55 + side * 8, 0, side * 6), role="limp"),
             bone(f"shin{n}", [cube((-0.75, 0, -0.75), (0.75, 5.5, 0.75), FLESH), cube((-0.8, 5.5, -1.8), (0.8, 6.4, 0.75), FLESH)],
                  parent=f"thigh{n}", pivot=(0, 6, 0), rot=(20, 0, 0), role="limp")]
remnant("trailing_legs", 10, ["belly", "belly2"], legs, stats={"speed": -0.01}, affinity=["drain_stamina", "element:water"])
# Eyes: people's, too many, all sizes, bedded in raw gum, looking every way.
eyes_ = []
for i, (x, z, sz) in enumerate(((-1.4, -1.5, 1.4), (1.2, -0.8, 1.0), (0.1, 1.2, 1.7), (-1.6, 2, 0.8), (1.7, 2.2, 0.7))):
    eyes_.append(bone(f"eye{i}", [cube((-sz / 2 - 0.3, 0, -sz / 2 - 0.3), (sz / 2 + 0.3, 0.3, sz / 2 + 0.3), "gum"),
                                  cube((-sz / 2, 0.2, -sz / 2), (sz / 2, 0.2 + sz * 0.7, sz / 2), "eye")],
                      pivot=(x, 0, z), role="twitch"))
remnant("eye_crust", 12, FLANKS + ["back", "crown"], eyes_, affinity=["confuse", "element:psychic"], provides=["eyes"])
# A person's spine broken out through its back, the knuckled bones in a row, meat still on them.
spine = [cube((-1.1, -0.2, -4.5), (1.1, 0.5, 4.5), "muscle")]
for k, z in enumerate((-3.8, -2.3, -0.8, 0.7, 2.2, 3.7)):
    spine += [cube((-0.7, 0, z - 0.55), (0.7, 1.4, z + 0.55), "bone"), cube((-0.2, 1.4, z - 0.3), (0.2, 2.6 - (k % 2) * 0.6, z + 0.3), "bone")]
remnant("spine_breach", 12, ["back", "back2"], [bone("spine", spine, role="growth")], stats={"armor": 1},
        affinity=["terrain_spikes", "element:blood"])
# A head, a person's, half sunk into it, its jaw hanging open as if it's still trying to scream.
head_ = [cube((-2, -2, -2.2), (2, 1.8, 2.2), FLESH, {"up": "face_human"}), cube((-2.1, -0.5, -2.3), (2.1, 1.9, 2.3), "cloth", {"up": FLESH})]
remnant("sunken_head", 10, FLANKS + ["back", "belly"], [bone("skull", head_, role="twitch"),
                                                       bone("jawflap", [cube((-1.6, -0.4, 0), (1.6, 0.4, 2.4), FLESH, {"up": "dark"})],
                                                            parent="skull", pivot=(0, 1.6, 1.4), rot=(-35, 0, 0), role="sway")],
        affinity=["puppet", "summon", "element:void"], provides=["face"])
# Flayed: the hide hanging off it in flaps over the raw meat, trailing as it swims.
flaps = [bone("raw", [cube((-2.4, -0.1, -2.6), (2.4, 0.3, 2.6), "muscle")], role="growth")]
for i, (x, z, ln) in enumerate(((-1.6, -2.4, 4.5), (0.2, -1.8, 5.5), (1.8, -2.2, 3.8))):
    flaps.append(bone(f"flap{i}", [cube((-0.8, 0, 0), (0.8, 0.25, ln), "skin", {"down": "muscle"})], pivot=(x, 0.3, z),
                      rot=(-18, 0, (i - 1) * 12), role="sway"))
remnant("flayed_flaps", 14, FLANKS + ["back", "back2", "belly", "belly2"], flaps, stats={"health": -1},
        affinity=["damage_over_time", "element:blood"])

for sid, w, tints, aff in [("shark_hide", 18, ["#ffffff", "#c6d3e0", "#d8cdb6", "#aab7ae"], ["element:water"]),
                           ("scaled", 10, ["#ffffff", "#ffd27a", "#a9d9a0", "#ff9d8c", "#b8c7ff"], ["shield"]),
                           ("tiger", 8, ["#ffffff", "#ffe2b8", "#cfd7c0"], ["dash_strike"]),
                           ("spotted", 8, ["#ffffff", "#c9d8ff", "#d7d0e8"], ["element:psychic"]),
                           ("abyss", 10, ["#ffffff", "#c9b8ff", "#b8e8ff"], ["element:void", "drain_mana"]),
                           ("pallid", 12, ["#ffffff", "#ffe0e6", "#f0f0ff"], ["element:blood", "element:psychic"]),
                           ("drowned_flesh", 18, ["#ffffff", "#e6efe0", "#efe2da"], ["puppet", "element:water"]),
                           ("torn_hide", 22, ["#ffffff", "#c6d3e0", "#d8cdb6", "#e0c8c8"], ["lifesteal", "element:blood"]),
                           ("patchwork", 18, ["#ffffff", "#e6efe0", "#d8d0e8", "#f0dcc8"], ["puppet", "confuse"])]:
    part("skin", sid, w, sea=True, requires_any=SEA, affinity=aff, skin={"material": "skin_" + sid, "tints": tints})

part("gait", "swim", 30, sea=True, requires_any=SEA, mode="swim")
part("gait", "sway", 10, sea=True, requires_any=SEA, mode="sway")


# ---------------------------------------------------------------------------------------------
# fixtures: a level's own furniture grown into a body, drawn with the real block textures (the Backrooms bosses, the
# "Department Heads"). Never rolled: a boss's builder puts them on (BodyGenerator.withFixture), on sockets like
# growths (+Y out of the surface), and they share sockets with growths. "attach" is in order of preference. The heads
# and legs made of fixtures require their level's tag, which only the level's own parts provide, so they never roll
# on an ordinary body either.
#
# Sized against the real parts: a chest is 8 or 9 px across, an arm 3 thick and 24 long, a head 7 by 9.

B = lambda name: "relicforge:block/" + name

# Level 0, the Lobby: the Custodian.
LOBBY = "level:lobby"

# A carapace of ceiling tiles down its back, each with its fluorescent panel still lit, fanned like shingles. (On the
# back socket: local -Z runs up the back, +Y out of it.)
troffer = []
for i, (zc, fan) in enumerate(((-6.5, 10), (-1.5, 4), (3.5, -2))):
    troffer.append(bone("tile%d" % i, [
        cube((-6, 0, -2.6), (6, 1.0, 2.6), "dark", tex=B("backrooms_ceiling")),
        cube((-4.6, 1.0, -1.9), (4.6, 1.9, 1.9), "dark", tex=B("fluorescent_frame"),
             tex_faces={"up": B("fluorescent_lens_on")}, fit=["up"], glow=["up"]),
    ], pivot=(0, 0, zc), rot=(fan, 0, 0)))
part("fixture", "troffer_carapace", provides=[LOBBY, "troffers"], stats={"armor": 3, "health": 6},
     affinity=["beam", "flare", "element:radiance"], attach=["back"], bones=troffer)

# A cubicle partition for a pauldron, a shoulder plate standing up beside the arm's root and over the shoulder, its top
# leaning out. (On a side socket: local +X runs up the body, +Y out of the flank; the right one is mirrored.)
part("fixture", "cubicle_pauldron", provides=[LOBBY, "partitions"], stats={"armor": 2, "knockback": 0.1},
     affinity=["wall", "barrier", "element:earth"], attach=["side_l", "side_r"],
     bones=[bone("partition", [cube((2.5, 2.2, -3.5), (10, 3.6, 3.5), "dark", tex=B("cubicle_partition"),
                                    tex_faces={"east": B("cubicle_partition_top"), "west": B("cubicle_partition_top")},
                                    fit=["up", "down"])], rot=(0, 0, 8))])

# A sheet of soaked carpet hung from the nape, swept out over the carapace and trailing down behind it, its hem
# swinging. (On the nape: local +Z runs down the back, +Y out of it.)
part("fixture", "carpet_mantle", provides=[LOBBY, "carpet"], stats={"health": 4},
     affinity=["element:water", "drain_stamina"], attach=["nape", "back"],
     bones=[bone("mantle", [cube((-6.5, 0, -0.5), (6.5, 0.8, 6), "dark", tex=B("backrooms_carpet_soaked"))],
                 pivot=(0, 1.5, 0), rot=(-80, 0, 0)),
            bone("hem", [cube((-6.5, 0, 0), (6.5, 0.8, 14), "dark", tex=B("backrooms_carpet_soaked")),
                         cube((-6.5, 0, 14), (-2, 0.8, 16.5), "dark", tex=B("backrooms_carpet_soaked")),
                         cube((1, 0, 14), (5, 0.8, 15.5), "dark", tex=B("backrooms_carpet_soaked"))],
                 parent="mantle", pivot=(0, 0, 6), rot=(70, 0, 0), role="sway")])

# Cables rising off it into the ceiling it came out of, still plugged in: bare dark cords, no texture.
part("fixture", "ceiling_cables", provides=[LOBBY, "cables"], affinity=["chain", "element:lightning"],
     attach=["crown", "nape", "back"],
     bones=[bone("cable%d" % i, [cube((-0.4, 0, -0.4), (0.4, ln, 0.4), "dark")], pivot=p, rot=r)
            for i, (p, r, ln) in enumerate((((-2.5, 0, 1.5), (-4, 0, 5), 16), ((2, 0, -1), (3, 0, -4), 19),
                                             ((0.3, 0, 2.5), (6, 0, 1), 14)))])

# A CRT monitor where the head goes, on its stand on a short neck, its screen lit. The head bone is the monitor itself,
# upright on the neck (it turns and nods like any head); the cables plug into its crown.
part("head", "crt_head", 1, provides=[LOBBY, "screen"], requires_any=[LOBBY], affinity=["beam", "confuse", "element:psychic"],
     bones=[NECK(2.5, (1.0, 1.3)),
            bone("head", [cube((-2.2, 0, -2.2), (2.2, 0.8, 2.2), "dark", tex=B("office_chrome")),
                          cube((-5.5, 0.8, -4.5), (5.5, 10.3, 4.5), "dark", tex=B("office_monitor_side"),
                               tex_faces={"north": B("office_monitor_front_on")}, fit=True, glow=["north"])],
                 parent="neck", pivot=(0, 2.5, 0), role="head")],
     sockets=CROWN(10.3))

# An office chair's base for legs, split down the middle: each leg a chrome post in a gas-lift sleeve, its foot a hub
# with three of the six caster arms (the outer half of the star), wheels for soles. Knee and ankle as on a human leg
# (the same lengths, so the IK stands it the same); the casters hang off the foot and keep flat with it. It skates.
casters = []
for i, yaw in enumerate((35, 90, 145)):
    casters.append(bone("caster%d" % i, [
        cube((-0.55, -0.5, -6.5), (0.55, 0.5, -1), "dark", tex=B("office_chrome")),
        cube((-0.8, -0.7, -7.6), (0.8, 0.4, -5.8), "dark", tex=B("office_chair")),
        cube((-0.6, -2.2, -7.4), (0.6, -0.7, -6.0), "dark", tex=B("office_chair")),
    ], parent="foot", pivot=(0, -0.8, 0), rot=(0, yaw, 0), role="caster"))
part("leg", "swivel", 1, provides=[LOBBY, "casters"], requires_any=[LOBBY], stats={"speed": 0.03},
     affinity=["dash_strike", "slip_stream"],
     bones=[bone("upper", [cube((-1.6, -4, -1.6), (1.6, 0, 1.6)),
                           cube((-2, -4.6, -2), (2, -3.6, 2), "dark", tex=B("office_chair")),
                           cube((-0.8, -12, -0.8), (0.8, -4.6, 0.8), "dark", tex=B("office_chrome"))],
                 stretch=(1.0, 1.1), role="upper"),
            bone("lower", [cube((-1.2, -9, -1.2), (1.2, 0, 1.2), "dark", tex=B("office_chair")),
                           cube((-0.7, -12, -0.7), (0.7, -9, 0.7), "dark", tex=B("office_chrome"))],
                 parent="upper", pivot=(0, -12, 0), role="lower"),
            bone("foot", [cube((-1.4, -1.5, -1.4), (1.4, 0, 1.4), "dark", tex=B("office_chair"))],
                 parent="lower", pivot=(0, -12, 0), role="end")] + casters)

# The Pool Rooms: the Lifeguard (rf282, Backrooms bosses step 2). White tile, the pool lights' aquamarine, lane-rope
# floats, the lifeguard chair's white steel; the design's revised look (Jams): grown into its chair, the frame's front
# posts its legs with flesh fused down them, sat on the seat; a drain-grate face with two pool lights behind it; a
# whistle on a cord; lane ropes trailing to the water.
POOL = "level:pool_rooms"

# The chair's front posts for legs: a white steel post down the outside of each leg, the flesh fused out across to it
# in webs and strands, rungs across the front between them (the two legs' rungs meet in the middle, a ladder up the
# front of it), and at the hip half of the seat (the halves meet under the pelvis: it sits on its own chair). Longer
# than a human leg: the chair stands it up over the water.
chair_post = lambda y0, y1: cube((-4.6, y0, -2.6), (-2.6, y1, -0.6), "dark", tex=B("pool_lifeguard"))
chair_rung = lambda y: cube((-2.6, y - 0.9, -2.3), (1.9, y, -1.5), "dark", tex=B("pool_lifeguard"))
chair_web = lambda y0, y1: cube((-2.7, y0, -1.9), (-1.2, y1, -0.4), "muscle")
part("leg", "lifeguard_chair", 1, provides=[POOL, "chair"], requires_any=[POOL], stats={"health": 4, "armor": 1},
     affinity=["area", "element:water"],
     bones=[bone("upper", [cube((-1.6, -14, -1.6), (1.6, 0, 1.6)), chair_post(-14, 1.0), chair_web(-12.5, -1.5),
                           cube((-2.7, -6, -0.4), (-1.2, -3, 1.2)), chair_rung(-5), chair_rung(-11),
                           cube((-5.0, -0.2, -4.0), (1.9, 1.1, 5.0), "dark", tex=B("pool_board_side"),
                                tex_faces={"up": B("pool_board_top"), "down": B("pool_board_top")})],
                 stretch=(1.0, 1.1), role="upper"),
            bone("lower", [cube((-1.3, -14, -1.3), (1.3, 0, 1.3)), chair_post(-15, 0), chair_web(-11, -2),
                           cube((-1.6, -1.5, -1.9), (1.4, 0.5, 1.4)), cube((-2.7, -13, -0.4), (-1.2, -9, 1.0)),
                           chair_rung(-4), chair_rung(-10)],
                 parent="upper", pivot=(0, -14, 0), stretch=(1.0, 1.1), role="lower"),
            bone("foot", human_foot + [cube((-4.8, -1.6, -2.8), (-2.4, 0, -0.4), "dark")],
                 parent="lower", pivot=(0, -14, 0), role="end")])

# A drain for a face: a tiled block of a head, the grate across its front, and behind the bars two pool lights lit.
grate = [cube((x, 1.2, -3.9), (x + 0.35, 7.8, -3.5), "dark", tex=B("mall_chrome")) for x in (-2.95, -1.65, -0.35, 0.95, 2.25)]
part("head", "drain_face", 1, provides=[POOL, "drain", "faceless"], requires_any=[POOL],
     affinity=["drain_stamina", "pull", "element:water"],
     bones=[NECK(2.5, (1.0, 1.3)),
            bone("head", [cube((-4, 0, -3), (4, 9, 3.6), "dark", tex=B("pool_tile_0")),
                          cube((-3.4, 1.2, -3.3), (3.4, 7.8, -2.9), "dark"),
                          cube((-3.3, 2.4, -3.45), (-0.4, 6.4, -3.1), "dark", tex=B("pool_tank_lamp"), fit=True, glow=True),
                          cube((0.4, 2.4, -3.45), (3.3, 6.4, -3.1), "dark", tex=B("pool_tank_lamp"), fit=True, glow=True),
                          cube((-3.6, 7.4, -4.0), (3.6, 8.2, -3.3), "dark", tex=B("mall_chrome")),
                          cube((-3.6, 0.8, -4.0), (3.6, 1.6, -3.3), "dark", tex=B("mall_chrome"))] + grate,
                 parent="neck", pivot=(0, 2.5, 0), role="head")],
     sockets=CROWN(9))

# A springboard for a jaw: the board itself, hinged under a tiled skull, flexing on its coil and snapping shut. Two small
# pool lights for eyes.
part("head", "springboard_jaw", 1, provides=[POOL, "springboard", "mouth"], requires_any=[POOL], stats={"attack": 1},
     affinity=["knockback", "launch", "element:water"],
     bones=[NECK(2.5, (1.0, 1.3)),
            bone("head", [cube((-3.6, 2.5, -3.2), (3.6, 9, 3.4), "dark", tex=B("pool_tile_0")),
                          cube((-2.7, 5.4, -3.5), (-0.8, 7.0, -3.1), "dark", tex=B("pool_tank_lamp"), fit=True, glow=True),
                          cube((0.8, 5.4, -3.5), (2.7, 7.0, -3.1), "dark", tex=B("pool_tank_lamp"), fit=True, glow=True)],
                 parent="neck", pivot=(0, 2.5, 0), role="head"),
            bone("jaw", [cube((-2.6, -1.4, -14), (2.6, 0, 1), "dark", tex=B("pool_board_side"),
                              tex_faces={"up": B("pool_board_top"), "down": B("pool_board_top")}),
                         cube((-2.6, 0, -14.2), (2.6, 0.9, -13.2), "dark", tex=B("pool_board_side")),
                         cube((-1.4, -3, -2.5), (1.4, -1.4, 0.5), "dark", tex=B("pool_spring"))],
                 parent="head", pivot=(0, 2.8, 2.5), rot=(-10, 0, 0), role="jaw")],
     sockets=CROWN(9))

# Tile hide: slabs of white pool tile shingled down its back, the lowest with the dark stripe from the foot of every
# wall, the middle one mosaic. (On the back: local -Z runs up the back, +Y out of it.)
hide = []
for i, (zc, fan, t) in enumerate(((-6.5, 9, "pool_tile_0"), (-1.5, 4, "pool_tile_1"), (3.5, -2, "pool_tile_4"))):
    hide.append(bone("slab%d" % i, [cube((-5.5, 0, -2.6), (5.5, 1.0, 2.6), "dark", tex=B("pool_tile_0"), tex_faces={"up": B(t)})],
                     pivot=(0, 0, zc), rot=(fan, 0, 0)))
part("fixture", "tile_hide", provides=[POOL, "tiles"], stats={"armor": 3, "health": 4},
     affinity=["shield", "wall", "element:water"], attach=["back", "nape", "chest", "side_l", "side_r"], bones=hide)

# The high board grown into its spine, rising past its head like a fin, the springboard's coil at its root.
part("fixture", "high_board", provides=[POOL, "board"], stats={"knockback": 0.1},
     affinity=["dash_strike", "launch", "element:force"], attach=["nape", "back"],
     bones=[bone("board", [cube((-2.5, 0.6, -20), (2.5, 1.8, 3), "dark", tex=B("pool_board_side"),
                                tex_faces={"up": B("pool_board_top"), "down": B("pool_board_top")}),
                           cube((-1.5, 0, 0), (1.5, 2.5, 3.5), "dark", tex=B("pool_spring"))],
                 pivot=(0, 0, 2), rot=(15, 0, 0))])

# A lounger's strapped frame bent round its chest like ribs. (On the chest: local +Z runs up, +Y out of it; on the back,
# down and out.)
cage = [cube((-4.6, 0, -5), (-3.8, 1.2, 5), "dark", tex=B("pool_lifeguard")), cube((3.8, 0, -5), (4.6, 1.2, 5), "dark", tex=B("pool_lifeguard"))]
cage += [cube((-3.8, 0.3, z), (3.8, 0.9, z + 1.6), "dark", tex=B("pool_strap")) for z in (-4.4, -1.8, 0.8, 3.4)]
part("fixture", "lounger_cage", provides=[POOL, "lounger"], stats={"armor": 2},
     affinity=["barrier", "element:water"], attach=["back", "chest"],
     bones=[bone("frame", cage, pivot=(0, 0.2, 0), rot=(8, 0, 0))])

# A red rescue float slung across its chest, the cross on it, and the whistle on its cord swinging over it. (On the
# chest: local +Z up, +Y out.)
part("fixture", "rescue_float", provides=[POOL, "whistle"], stats={"health": 3},
     affinity=["knockback", "element:sound", "element:force"], attach=["chest"],
     bones=[bone("float", [cube((-4.6, 0.2, -1.6), (4.6, 1.8, 1.6), "dark", tex=B("pool_lifeguard_red"), fit=["up"])],
                 pivot=(0, 0, 0.5), rot=(0, 25, 0)),
            bone("whistle", [cube((-0.2, 1.9, -7.5), (0.2, 2.2, 0), "dark"),
                             cube((-0.9, 1.7, -9.1), (0.9, 2.9, -7.5), "dark", tex=B("mall_chrome"))],
                 pivot=(0, 0, 4.5), role="sway")])

# A lane rope off its shoulder, hanging past the arm and trailing on the floor behind: red and white floats with a blue
# one every so often, strung on a white cord. (On a flank: local +X runs up the body, +Y out of it.)
def lane_rope(n):
    cubes = [cube((-14, -0.25, -0.25), (0, 0.25, 0.25), "dark", tex=B("pool_strap_white"))]
    for k in range(5):
        x = -0.3 - k * 2.8
        t = "pool_float_blue" if (n * 5 + k) % 7 == 3 else ("pool_float_red" if k % 2 == 0 else "pool_float_white")
        cubes.append(cube((x - 2.2, -0.9, -0.9), (x, 0.9, 0.9), "dark", tex=B(t)))
    return cubes
part("fixture", "lane_ropes", provides=[POOL, "rope"], affinity=["chain", "pull", "element:water"], attach=["side_l", "side_r"],
     bones=[bone("rope0", lane_rope(0), pivot=(5, 1.5, 1.5), rot=(0, 0, 4), role="sway"),
            bone("rope1", lane_rope(1), parent="rope0", pivot=(-14, 0, 0), rot=(0, 8, 6), role="sway"),
            bone("rope2", lane_rope(2), parent="rope1", pivot=(-14, 0, 0), rot=(0, 20, -12), role="sway")])

# Gills: slits down its flank, their flaps lifting, edged in blue tile. They let it breathe the pool.
gill_bones = [bone("rim", [cube((-8, 0, -3.2), (1, 0.4, -2.6), "dark", tex=B("pool_tile_2")),
                           cube((-8, 0, 2.6), (1, 0.4, 3.2), "dark", tex=B("pool_tile_2")),
                           cube((-7.5, 0, -2.6), (0.5, 0.15, 2.6), "gum")])]
for i in range(4):
    gill_bones.append(bone("flap%d" % i, [cube((-1.7, 0, -2.5), (0, 0.45, 2.5), "muscle")], pivot=(-i * 1.9, 0.15, 0),
                           rot=(0, 0, -22 - 4 * i), role="sway"))
part("fixture", "gills", provides=[POOL, "gills"], affinity=["element:water", "drain_stamina"],
     attach=["side_r", "side_l", "nape"], bones=gill_bones)

# Pool lights for eyes on short stalks off its crown, lit aquamarine: under water they're all of it you see.
part("fixture", "pool_light_eyes", provides=[POOL, "lights"], affinity=["beam", "flare", "element:radiance"],
     attach=["crown", "nape"],
     bones=[bone("eyes", [cube((-2.6, 0, -0.5), (-1.6, 2, 0.5), "dark", tex=B("pool_lifeguard")),
                          cube((1.6, 0, -0.5), (2.6, 2, 0.5), "dark", tex=B("pool_lifeguard")),
                          cube((-3.8, 2, -1.6), (-0.4, 4.6, 1.2), "dark", tex=B("pool_tile_2"),
                               tex_faces={"north": B("pool_tank_lamp")}, fit=["north"], glow=["north"]),
                          cube((0.4, 2, -1.6), (3.8, 4.6, 1.2), "dark", tex=B("pool_tile_2"),
                               tex_faces={"north": B("pool_tank_lamp")}, fit=["north"], glow=["north"])])])

# ---------------------------------------------------------------------------------------------
# The Parkade: the Attendant (Backrooms bosses step 2). Its car crown needs a crawler under it (the body lifts the car
# on four limbs like a crab); the ticket booth needs a body standing up in it. Everything in the Parkade's own textures:
# the parked cars' paint, glass, grille and tyres, the sodium lamps, the columns' hazard stripes and bay letters.
PARKADE = "level:parkade"
CAR_PAINT, DOOR_PAINT = B("parked_car_paint_0"), B("parked_car_paint_1")
STRIPES, LAMP_BOX, LAMP_LENS = B("parkade_pillar_1"), B("sodium_housing"), B("sodium_lens_on")

# A whole parked car carried on its back, nose up. On the back socket local -Z runs up the spine (forward, on a
# crawler) and +Y up out of it. The cabin sits over the head, so the face watches out through the empty windscreen;
# the engine bay in front is a mouth lined with teeth, and the bonnet hinged up over it is the upper jaw (it gapes
# wider to bite), its headlights on the lip for eyes. Wheels hang off the sills, limp.
car = [cube((-10, -4, -14), (10, 2, 10), "dark", tex=CAR_PAINT,
            tex_faces={"south": B("parked_car_rear"), "down": B("parked_car_under")}, fit=["south"]),
       cube((-10, -4, -26), (10, 0, -14), "dark", tex=CAR_PAINT, tex_faces={"north": B("parked_car_front"),
                                                                           "down": B("parked_car_under")}, fit=["north"]),
       # the cabin: four pillars and a roof, side and rear glass, no windscreen
       cube((-10, 2, -14), (-9, 12, -13), "dark", tex=CAR_PAINT), cube((9, 2, -14), (10, 12, -13), "dark", tex=CAR_PAINT),
       cube((-10, 2, -2), (-9, 12, -1), "dark", tex=CAR_PAINT), cube((9, 2, -2), (10, 12, -1), "dark", tex=CAR_PAINT),
       cube((-10, 12, -14.5), (10, 13, -1), "dark", tex=CAR_PAINT),
       cube((-9.8, 2, -13), (-9.3, 12, -2), "dark", tex=B("parked_car_glass")),
       cube((9.3, 2, -13), (9.8, 12, -2), "dark", tex=B("parked_car_glass")),
       cube((-9, 2, -1.8), (9, 12, -1.3), "dark", tex=B("parked_car_glass")),
       # the engine bay: a red gullet, an engine of meat, teeth all round its rim
       cube((-9, 0, -25), (9, 0.5, -14.5), "gum"), cube((-4, 0.5, -22), (4, 2.5, -16), "muscle")] \
      + [cube((x - 0.6, 0, -25.6), (x + 0.6, 2.6, -24.4), "teeth") for x in (-8, -5.6, -3.2, -0.8, 1.6, 4, 6.4, 8.6)] \
      + [cube((sx * 9.4 - 0.6, 0, z - 0.6), (sx * 9.4 + 0.6, 2.2, z + 0.6), "teeth") for sx in (-1, 1) for z in (-22, -18.5, -15.5)]
bonnet = [cube((-10, -0.8, -12), (10, 0, 0), "dark", tex=CAR_PAINT)] \
         + [cube((x - 0.6, -3.2, -11.7), (x + 0.6, -0.8, -10.5), "teeth") for x in (-7.8, -5.2, -2.6, 0, 2.6, 5.2, 7.8)] \
         + [cube((sx * 6 - 2.2, -1.8, -12.8), (sx * 6 + 2.2, 0.6, -11.6), "dark", tex=LAMP_BOX,
                 tex_faces={"north": LAMP_LENS}, fit=["north"], glow=["north"]) for sx in (-1, 1)]
wheels = [bone("wheel%d" % i, [cube((-1.5, -6, -3), (1.5, 0, 3), "dark", tex=B("parked_car_tyre"))], parent="car",
               pivot=(sx * 10, -3, z), rot=(0, 0, sx * 32 + tilt), role="sway")
          for i, (sx, z, tilt) in enumerate(((-1, -20, -6), (1, -20, 4), (-1, 5, 3), (1, 5, -8)))]
part("fixture", "car_shell", provides=[PARKADE, "car"], requires_any=["family:crawler"],
     stats={"armor": 4, "health": 10, "knockback": 0.3}, affinity=["dash_strike", "knockback", "element:force"],
     attach=["back"],
     bones=[bone("car", car, rot=(8, 0, 0)),
            bone("bonnet", bonnet, parent="car", pivot=(0, 0, -14), rot=(30, 0, 0), role="jaw")] + wheels)

# Doors torn off another car (a different colour), hinged open off its flanks like ribs. (On a side socket: local +X runs
# up the body, +Y out of the flank, -Z forward.)
part("fixture", "car_doors", provides=[PARKADE, "doors"], stats={"armor": 2, "health": 4},
     affinity=["rampart", "element:metal"], attach=["side_l", "side_r"],
     bones=[bone("door", [cube((-6, 0.5, -11), (3, 1.5, 0), "dark", tex=DOOR_PAINT),
                          cube((3, 0.6, -10.5), (8, 1.4, -0.5), "dark", tex=B("parked_car_glass")),
                          cube((8, 0.5, -11), (9, 1.5, 0), "dark", tex=DOOR_PAINT),
                          cube((0, 1.5, -9.5), (0.8, 2, -7.5), "dark", tex=LAMP_BOX)],
                 pivot=(0, 0, 5), rot=(28, 0, 0))])

# A ticket booth for a torso, the body standing inside it: concrete walls with the columns' hazard band at the foot, a
# bay letter over the window, a sodium lamp under the eave, and the window is its mouth. (On the chest socket: local +Y
# out of the front, +Z up the body, X across.)
part("fixture", "ticket_booth", provides=[PARKADE, "booth"], requires_any=["family:biped"],
     stats={"armor": 3, "health": 8}, affinity=["vulnerability", "element:metal"], attach=["chest"],
     bones=[bone("booth", [cube((-7, -9, -11), (7, 2, 6), "dark", tex=B("parkade_pillar_0")),
                           cube((-7.05, -9.05, -11.05), (7.05, 2.05, -8.5), "dark", tex=STRIPES),
                           cube((-8.5, -10.5, 6), (8.5, 3.5, 7.5), "dark", tex=B("backrooms_concrete_0")),
                           cube((-5, 2, -3), (5, 2.3, 4.5), "gum"),
                           cube((-6, 2, -4.2), (6, 3, -3), "dark", tex=STRIPES),
                           cube((-3, 2.05, 4.6), (3, 2.35, 5.9), "dark", tex=B("parkade_pillar_2"), fit=["up"]),
                           cube((-1.6, 2.2, 5.2), (1.6, 3.4, 6), "dark", tex=LAMP_BOX,
                                tex_faces={"north": LAMP_LENS}, fit=["north"], glow=["north"])]
                          + [cube((x - 0.5, 2, -3), (x + 0.5, 2.9, -1.6), "teeth") for x in (-4, -2, 0, 2, 4)]
                          + [cube((x - 0.5, 2, 3.1), (x + 0.5, 2.9, 4.5), "teeth") for x in (-3, -1, 1, 3)])])

# A coil of ramp for a spine: deck slabs wound round its back one after another, kerbs striped, the bay letters
# painted on them counting wrong. (On the back socket: -Z up the spine, +Y out of it.)
coil = []
for i, (z, turn, letter) in enumerate(((7, -75, 5), (2.5, -45, 2), (-2, -15, 8), (-6.5, 15, 3), (-11, 45, 6), (-15.5, 75, 4))):
    lift = 3 + i * 0.5
    coil.append(bone("slab%d" % i, [cube((-8, lift, -2.6), (8, lift + 1.6, 2.6), "dark", tex=B("backrooms_concrete_0"),
                                         tex_faces={"up": B("parkade_floor_0")}),
                                    cube((6.4, lift + 1.6, -2.6), (8, lift + 2.8, 2.6), "dark", tex=STRIPES),
                                    cube((-2.6, lift + 1.6, -1.9), (1.6, lift + 1.9, 1.9), "dark", tex=B("parkade_pillar_%d" % letter),
                                         fit=["up"])],
                     pivot=(0, -2.5, z), rot=(0, 0, turn)))
part("fixture", "ramp_coil", provides=[PARKADE, "ramp"], stats={"armor": 3, "health": 6, "knockback": 0.2},
     affinity=["ground_eruption", "element:earth"], attach=["back"], bones=coil)

# Headlights for eyes: two sodium lamp housings on stalks, their lenses lit. (On the crown: -Z forward, +Y up.)
part("fixture", "headlight_eyes", provides=[PARKADE, "headlights"], affinity=["beam", "blind", "element:radiance"],
     attach=["crown", "chest", "back"],
     bones=[bone("eye%d" % i, [cube((-0.5, 0, -0.5), (0.5, 3, 0.5)),
                               cube((-1.8, 3, -2.4), (1.8, 6, 1.2), "dark", tex=LAMP_BOX, tex_faces={"north": LAMP_LENS},
                                    fit=["north"], glow=["north"])],
                 pivot=(sx * 2.4, 0, 0), rot=(-10, 0, -sx * 18), role="twitch") for i, sx in enumerate((-1, 1))])

# A car park's boom barrier for an arm: the striped pole on its hinge box, swung out of the flank and forward; it sweeps
# back as it strikes. (On a side socket: +X up the body, +Y out of the flank, -Z forward.)
part("fixture", "barrier_arm", provides=[PARKADE, "barrier"], stats={"attack": 2}, affinity=["sweeping_arc", "element:metal"],
     attach=["side_l", "side_r"],
     bones=[bone("hinge", [cube((-2.2, 0, -2.2), (2.2, 3.5, 2.2), "dark", tex=LAMP_BOX),
                           cube((-1.6, -2.5, -1.6), (1.6, 0, 1.6), "dark", tex=B("backrooms_concrete_0"))]),
            bone("pole", [cube((-0.8, 0, -0.8), (0.8, 30, 0.8), "dark", tex=STRIPES),
                          cube((-1, 28, -1), (1, 31, 1), "dark", tex=B("parkade_pillar_2"))],
                 parent="hinge", pivot=(0, 2.5, 0), rot=(-38, 0, -14), role="jaw")])

# A sodium lamp on a stalk of flesh, curled forward over its head like an angler's lure, lit. (On the nape: +Y out of the
# back, -Z towards the head.)
part("fixture", "sodium_lure", provides=[PARKADE, "lure"], affinity=["flare", "element:radiance"],
     attach=["nape", "crown", "back"],
     bones=[bone("stalk0", [cube((-0.7, 0, -0.7), (0.7, 7, 0.7), "muscle")], rot=(-12, 0, 0), role="cord"),
            bone("stalk1", [cube((-0.6, 0, -0.6), (0.6, 7, 0.6), "muscle")], parent="stalk0", pivot=(0, 7, 0),
                 rot=(-28, 0, 0), role="cord"),
            bone("stalk2", [cube((-0.5, 0, -0.5), (0.5, 6, 0.5), "muscle")], parent="stalk1", pivot=(0, 7, 0),
                 rot=(-40, 0, 0), role="cord"),
            bone("lamp", [cube((-2.6, -1, -2.6), (2.6, 2.2, 2.6), "dark", tex=LAMP_BOX,
                               tex_faces={"down": LAMP_LENS}, fit=["down"], glow=["down"])],
                 parent="stalk2", pivot=(0, 6, 0), rot=(-60, 0, 0), role="cord")])

# A pay-and-display machine grown into it: a lamp-housing box with a lit amber screen and a ticket hanging out of its
# slot. (+Y out of the surface it's on.)
part("fixture", "payment_machine", provides=[PARKADE, "machine"], stats={"health": 3}, affinity=["vulnerability", "debuff"],
     attach=["chest", "side_l", "side_r", "back"],
     bones=[bone("machine", [cube((-3.2, 0, -4.5), (3.2, 5, 4.5), "dark", tex=LAMP_BOX),
                             cube((-2.2, 5, 0.5), (2.2, 5.3, 3.5), "dark", tex=LAMP_LENS, fit=["up"], glow=["up"]),
                             cube((-2.2, 5, -2.6), (2.2, 5.25, -1.9), "dark"),
                             cube((-1.4, 5, -1.2), (1.4, 5.4, -0.4), "dark", tex=B("parkade_pillar_9"), fit=["up"])]),
            bone("ticket", [cube((-1.4, 0, -6), (1.4, 0.2, 0), "bone")], parent="machine", pivot=(0, 5.1, -2.2),
                 rot=(-50, 0, 0), role="sway")])

# Level 2, the Boiler Rooms: the Foreman. A processing line stacked on itself: belts down its back, a boiler for a
# belly, a press for a head, and the line's leavings hung and piped all over it.
BOILER = "level:boiler_rooms"

# A run of conveyor sections down its back, each a belt in its frame with goods still riding it, kinked at every joint
# like a centipede's plates, the last one trailing off below. (On the back socket: local -Z runs up the back, +Y out.)
belts = []
for i, (zc, kink) in enumerate(((-7.5, 8), (-2.5, -4), (2.5, 6), (7.5, -6))):
    goods = []
    if i % 2 == 0:
        goods.append(cube((-2.6 + i * 0.6, 2.0, -1.3), (-0.4 + i * 0.6, 4.2, 1.1), "dark", tex=B("goods_brick"),
                          tex_faces={"up": B("goods_brick_top")}))
    else:
        goods.append(cube((0.6, 2.0, -1.0), (2.8, 3.8, 1.2), "dark", tex=B("goods_tin"), tex_faces={"up": B("goods_tin_top")}))
    belts.append(bone("belt%d" % i, [
        cube((-4, 0, -2.4), (4, 1.4, 2.4), "dark", tex=B("line_frame")),
        cube((-3.4, 1.4, -2.4), (3.4, 2.0, 2.4), "dark", tex=B("line_frame"), tex_faces={"up": B("line_belt")}, fit=["up"]),
    ] + goods, pivot=(0, 0, zc), rot=(kink, 0, 0)))
belts.append(bone("tail", [
    cube((-3.4, 0, 0), (3.4, 1.4, 7), "dark", tex=B("line_frame"), tex_faces={"up": B("line_belt")}, fit=["up"]),
    cube((-3.8, -0.4, 6.6), (3.8, 2.2, 7.6), "dark", tex=B("line_beam")),
], pivot=(0, 0.2, 10), rot=(40, 0, 0), role="sway"))
part("fixture", "belt_spine", provides=[BOILER, "belts"], stats={"armor": 3, "health": 6, "speed": 0.01},
     affinity=["pull", "slip_stream", "element:earth"], attach=["back"], bones=belts)

# A boiler for a belly, strapped on in bands, its firebox door open on the fire. (On the chest socket: local +Y
# forward, +Z up the body.) A flue runs up from its top.
part("fixture", "boiler_belly", provides=[BOILER, "boiler"], stats={"armor": 4, "health": 10, "speed": -0.01},
     affinity=["cone", "burst_damage", "element:fire"], attach=["belly", "chest", "back"],
     bones=[bone("boiler", [
         cube((-4.5, 0, -6), (4.5, 5, 4), "dark", tex=B("boiler_shell")),
         cube((-3.6, 5.0, -5.4), (3.6, 5.6, 1.6), "dark", tex=B("boiler_band"),
              tex_faces={"up": B("boiler_firebox")}, fit=["up"], glow=["up"]),
         cube((-4.9, -0.2, -4.0), (4.9, 5.3, -3.0), "dark", tex=B("boiler_band")),
         cube((-4.9, -0.2, 2.0), (4.9, 5.3, 3.0), "dark", tex=B("boiler_band")),
         cube((-1.1, 1.4, 4), (1.1, 3.6, 9), "dark", tex=B("pipe_metal")),
         cube((-1.6, 0.9, 8.4), (1.6, 4.1, 9.4), "dark", tex=B("pipe_bracket")),
     ], pivot=(0, -0.5, 0))])

# A press where the head goes: the die plate in hazard stripes at the bottom, the ram above it in its guides, the
# crosshead on top. It turns and nods like any head; its crown is the crosshead.
part("head", "press_head", 1, provides=[BOILER, "press"], requires_any=[BOILER],
     affinity=["ground_eruption", "terrain_spikes", "element:force"],
     bones=[NECK(2.5, (1.0, 1.3)),
            bone("head", [cube((-4.5, 0, -4), (4.5, 1.5, 4), "dark", tex=B("machine_hazard")),
                          cube((-4.6, 1.5, -1.0), (-3.4, 7.5, 1.0), "dark", tex=B("machine_steel")),
                          cube((3.4, 1.5, -1.0), (4.6, 7.5, 1.0), "dark", tex=B("machine_steel")),
                          cube((-2.6, 2.6, -2.6), (2.6, 7.5, 2.6), "dark", tex=B("machine_steel")),
                          cube((-5.2, 7.5, -3.6), (5.2, 11, 3.6), "dark", tex=B("machine_press_head"), fit=True)],
                 parent="neck", pivot=(0, 2.5, 0), role="head")],
     sockets=CROWN(11))

# Wrapped forms on hooks, hung from a rail standing off its nape and swinging as it moves. (On the nape: +Y out of
# the back, +Z down it.)
forms = [bone("rail", [cube((-0.7, 0, -0.7), (0.7, 7, 0.7), "dark", tex=B("pipe_metal")),
                       cube((-7.5, 7, -0.6), (7.5, 8.2, 0.6), "dark", tex=B("line_beam"))])]
for i, (x, ln, stained) in enumerate(((-5.5, 9, False), (0.5, 11, True), (5.5, 8, False))):
    forms.append(bone("form%d" % i, [
        cube((-0.3, -0.3, 0), (0.3, 0.3, 1.5), "dark"),
        cube((-1.6, -1.6, 1.5), (1.6, 1.6, 1.5 + ln), "dark", tex=B("line_wrap_stained" if stained else "line_wrap")),
    ], parent="rail", pivot=(x, 7.6, 0.6), rot=(0, 0, (i - 1) * 6), role="sway"))
part("fixture", "hooked_forms", provides=[BOILER, "forms"], stats={"health": 4},
     affinity=["summon", "puppet", "element:necrotic"], attach=["nape", "back"], bones=forms)

# Pressure gauges on stalks for eyes, their dials lit, a red tick at the line. (On the crown: +Y up, the face north.)
gauges = []
for i, (x, lean, ln) in enumerate(((-3.5, 18, 6), (0, -6, 8), (3.5, -20, 5))):
    gauges.append(bone("stalk%d" % i, [cube((-0.5, 0, -0.5), (0.5, ln, 0.5), "dark", tex=B("pipe_metal"))],
                       pivot=(x, 0, 0), rot=(-8, 0, lean)))
    gauges.append(bone("gauge%d" % i, [
        cube((-1.8, 0, -1.0), (1.8, 3.6, 1.0), "dark", tex=B("machine_steel"),
             tex_faces={"north": B("caged_bulb_on")}, fit=["north"], glow=["north"]),
        cube((-0.15, 1.7, -1.3), (1.2, 2.0, -1.0), "dark"),
        cube((1.2, 2.8, -1.25), (1.6, 3.3, -1.0), "dark", tex=B("valve_red")),
    ], parent="stalk%d" % i, pivot=(0, ln, 0), rot=(8, 0, -lean * 0.6), role="sway"))
part("fixture", "gauge_eyes", provides=[BOILER, "gauges", "eyes"], affinity=["beam", "sentinel", "element:psychic"],
     attach=["crown", "chest", "nape"], bones=gauges)

# Steam pipes for tendrils off its flanks, three jointed lengths each, brackets at the joints and a vent at the end.
# (On a side socket: +X up the body, +Y out of the flank.)
pipes = []
for t, (z, up) in enumerate(((-1.5, 25), (1.5, -15))):
    parent = None
    for s in range(3):
        name = "pipe%d_%d" % (t, s)
        cubes = [cube((-0.7, 0, -0.7), (0.7, 5, 0.7), "dark", tex=B("pipe_metal")),
                 cube((-1.0, 4.4, -1.0), (1.0, 5.4, 1.0), "dark", tex=B("pipe_bracket"))]
        if s == 2:
            cubes.append(cube((-1.3, 5.4, -1.3), (1.3, 6.4, 1.3), "dark", tex=B("pipe_bracket"),
                              tex_faces={"up": B("steam_vent_top")}, fit=["up"]))
        pipes.append(bone(name, cubes, parent=parent, pivot=(0, 5 if parent else 0, 0 if parent else z),
                          rot=(0, 0, up if s == 0 else -up * 0.7), role="growth" if s == 0 else "sway"))
        parent = name
part("fixture", "steam_pipes", provides=[BOILER, "pipes"], affinity=["cone", "knockback", "element:water"],
     attach=["side_l", "side_r", "nape", "back"], bones=pipes)

# A band saw for an arm off its flank: the frame in machine paint, the two wheel housings, the blade running between
# them on the open side. (+X up the body, +Y out.)
part("fixture", "band_saw", provides=[BOILER, "saw"], stats={"attack": 1.0},
     affinity=["shred", "sweeping_arc", "element:force"], attach=["side_r", "side_l"],
     bones=[bone("saw", [
         cube((-1.5, 0, -1.5), (1.5, 3, 1.5), "dark", tex=B("machine_paint")),
         cube((-7, 3, -2.2), (9, 5, 2.2), "dark", tex=B("machine_paint")),
         cube((-7, 5, -2.2), (-3, 12, 2.2), "dark", tex=B("machine_paint")),
         cube((5, 5, -2.2), (9, 12, 2.2), "dark", tex=B("machine_paint")),
         cube((-3, 10.4, -0.5), (5, 12, 0.5), "dark", tex=B("machine_saw_blade"), fit=True),
         cube((-3, 5, -0.5), (5, 6.6, 0.5), "dark", tex=B("machine_saw_blade"), fit=True),
         cube((-7.3, 12, -1.6), (9.3, 13, 1.6), "dark", tex=B("machine_hazard")),
     ], rot=(0, 0, -10))])

# A small press bolted on, its ram half down. (On a side: +X up, +Y out; on the back: -Z up, +Y out.)
part("fixture", "press_ram", provides=[BOILER, "press"], stats={"armor": 2, "knockback": 0.15},
     affinity=["ground_eruption", "burst_damage", "element:earth"], attach=["side_l", "side_r", "back", "nape"],
     bones=[bone("press", [
         cube((-3.5, 0, -3), (3.5, 1.2, 3), "dark", tex=B("machine_hazard")),
         cube((-3.5, 1.2, -0.8), (-2.3, 9, 0.8), "dark", tex=B("machine_steel")),
         cube((2.3, 1.2, -0.8), (3.5, 9, 0.8), "dark", tex=B("machine_steel")),
         cube((-1.8, 3.5, -1.8), (1.8, 9, 1.8), "dark", tex=B("machine_steel")),
         cube((-4, 9, -2.6), (4, 12, 2.6), "dark", tex=B("machine_press_head"), fit=True),
     ])])

# A vat of what the line cooks, slung at its side, the top open and glowing. (On a side the top of the vat faces +X,
# up the body.)
part("fixture", "scald_vat", provides=[BOILER, "vat"], stats={"health": 6, "speed": -0.01},
     affinity=["lingering_residue", "damage_over_time", "element:water"], attach=["side_l", "side_r", "belly", "chest", "back"],
     bones=[bone("vat", [
         cube((-4, 0.5, -3), (3.6, 6, 3), "dark", tex=B("line_vat"), tex_faces={"east": B("line_vat_top")},
              fit=["east"], glow=["east"]),
         cube((-1.0, 0, -1.0), (1.0, 0.5, 1.0), "dark", tex=B("pipe_bracket")),
         cube((3.6, 2.4, -0.6), (6.5, 3.6, 0.6), "dark", tex=B("pipe_metal")),
     ])])

# ---------------------------------------------------------------------------------------------
# The Hotel: the Night Manager (rf289, Backrooms bosses step 3). Tall and thin on a long neck, stooping in a velvet
# tailcoat as if to show you to your room. Everything in the Hotel's own textures: the guest doors' walnut and brass
# number plates, the sconces' lit shades, the damask, the green guest-room carpet, the luggage cart's brass and leather,
# the dumbwaiter's hatch, the do-not-disturb card. Most parts hang off a root bone turned back to the torso's own frame
# (+Y up, -Z forward), so a door's face and its number plate read upright.
HOTEL = "level:hotel"
BRASS, WALNUT, VELVET = B("hotel_brass"), B("hotel_walnut"), B("hotel_velvet")
SHADE_ON = B("hotel_shade_on")
UPRIGHT_FROM_FRONT, UPRIGHT_FROM_BACK = (90, 0, 0), (-90, 0, 0)

# A guest room's door for a chest, standing open on its hinge, and behind it the room in miniature, lit: damask walls,
# the green carpet, a made bed with its pillow, a lamp on the nightstand. The lapels of its velvet tailcoat frame it.
# (On the chest; the root bone is upright: +Y up, -Z out of the chest.)
room = [cube((-4.6, -8.5, 2.4), (4.6, 8.5, 3.0), "dark", tex=B("hotel_wall_0"), glow=["north"]),
        cube((-4.6, -8.5, -0.6), (4.6, -7.7, 2.4), "dark", tex=B("hotel_carpet_6"), glow=["up"]),
        cube((-4.6, 7.7, -0.6), (4.6, 8.5, 2.4), "dark", tex=B("hotel_ceiling_2"), glow=["down"]),
        cube((-3.8, -7.7, 0.0), (1.4, -6.1, 2.4), "dark", tex=B("hotel_duvet"), glow=True),
        cube((-3.4, -6.1, 1.3), (1.0, -5.3, 2.3), "dark", tex=B("hotel_pillow"), glow=True),
        cube((-3.9, -7.7, 2.0), (1.5, -3.6, 2.4), "dark", tex=B("hotel_tufted"), glow=["north"]),
        cube((2.4, -7.7, 1.0), (3.8, -6.3, 2.4), "dark", tex=WALNUT),
        cube((2.6, -6.3, 1.2), (3.6, -4.9, 2.2), "dark", tex=SHADE_ON, glow=True)]
jambs = [cube((-5.6, -8.5, -1.2), (-4.6, 9.4, 3.0), "dark", tex=B("hotel_door_casing")),
         cube((4.6, -8.5, -1.2), (5.6, 9.4, 3.0), "dark", tex=B("hotel_door_casing")),
         cube((-5.6, 8.5, -1.2), (5.6, 9.4, 3.0), "dark", tex=B("hotel_door_casing"))]
lapels = [cube((-8.4, -9.5, -0.6), (-5.6, 6.5, 1.8), "dark", tex=VELVET), cube((5.6, -9.5, -0.6), (8.4, 6.5, 1.8), "dark", tex=VELVET),
          cube((-8.4, 6.5, -0.6), (-3.0, 8.0, 1.8), "dark", tex=VELVET), cube((3.0, 6.5, -0.6), (8.4, 8.0, 1.8), "dark", tex=VELVET)]
part("fixture", "door_chest", provides=[HOTEL, "door"], requires_any=["family:biped"], stats={"armor": 3, "health": 8},
     affinity=["blink", "banish", "element:void"], attach=["chest"],
     bones=[bone("frame", room + jambs + lapels, pivot=(0, -0.6, -1.0), rot=UPRIGHT_FROM_FRONT),
            bone("door", [cube((0, -8.5, -0.8), (9.2, 0, 0), "dark", tex=WALNUT,
                               tex_faces={"north": B("hotel_room_door_lower"), "south": B("hotel_room_door_lower")}, fit=["north", "south"]),
                          cube((0, 0, -0.8), (9.2, 8.5, 0), "dark", tex=WALNUT,
                               tex_faces={"north": B("hotel_room_door_upper_1"), "south": B("hotel_room_door_lower")},
                               fit=["north", "south"]),
                          cube((7.6, -0.8, -1.6), (8.4, 0.6, -0.8), "dark", tex=BRASS)],
                 parent="frame", pivot=(-4.6, 0, -1.2), rot=(0, 55, 0))])

# Wall sconces on brass arms (the design's revised crown, Jams: the chandelier looked scuffed): a velvet collar at the
# nape, an arm curling out and up over each shoulder and one up over the brow, each holding a lit shade on a brass
# cup. (On the nape or the back; the root bone is upright: +Y up, -Z forward.)
def sconce_arm(name, parent, pivot, rot, length, lamp=False):
    cubes = [cube((-0.45, 0, -0.45), (0.45, length, 0.45), "dark", tex=BRASS)]
    if lamp:
        cubes += [cube((-1.0, length - 0.4, -1.0), (1.0, length + 0.6, 1.0), "dark", tex=BRASS),
                  cube((-1.9, length + 0.6, -1.9), (1.9, length + 3.4, 1.9), "dark", tex=SHADE_ON, glow=True),
                  cube((-0.4, length + 3.4, -0.4), (0.4, length + 4.0, 0.4), "dark", tex=BRASS)]
    return bone(name, cubes, parent=parent, pivot=pivot, rot=rot)
sconces = [bone("collar", [cube((-4.5, -1.2, -1.6), (4.5, 1.4, 2.4), "dark", tex=VELVET),
                           cube((-1.2, 1.4, -0.6), (1.2, 2.2, 1.6), "dark", tex=BRASS)], rot=UPRIGHT_FROM_BACK)]
for s, side in enumerate((-1, 1)):
    sconces.append(sconce_arm("reach%d" % s, "collar", (side * 3.8, 0.6, 0.6), (0, 0, -side * 62), 7))
    sconces.append(sconce_arm("lamp%d" % s, "reach%d" % s, (0, 7, 0), (0, 0, side * 62), 4, lamp=True))
sconces.append(sconce_arm("brow0", "collar", (0, 2.0, 0.6), (-12, 0, 0), 12))
sconces.append(sconce_arm("brow1", "brow0", (0, 12, 0), (-62, 0, 0), 7))
sconces.append(sconce_arm("brow2", "brow1", (0, 7, 0), (74, 0, 0), 1, lamp=True))
part("fixture", "brass_sconces", provides=[HOTEL, "sconces", "lights"], stats={"health": 4},
     affinity=["flare", "blind", "element:radiance"], attach=["nape", "back"], bones=sconces)

# A luggage cart for legs: the cart's carpeted deck in two halves at its hips (they meet under the pelvis: it stands on
# its own cart), a brass upright down the outside of each leg to a castor at the foot, and its own legs folded up under
# the deck, flesh against the brass. Knee and ankle as on a human leg (the IK stands it the same). It glides.
cart_post = lambda y0, y1: cube((-3.4, y0, -0.5), (-2.4, y1, 0.5), "dark", tex=BRASS)
part("leg", "luggage_cart", 1, provides=[HOTEL, "casters", "cart"], requires_any=[HOTEL], stats={"health": 4, "speed": 0.02},
     affinity=["dash_strike", "element:metal"],
     bones=[bone("upper", [cube((-1.6, -6, -1.6), (1.6, 0, 1.6)),
                           cube((-1.4, -7.5, -1.4), (1.4, -5.0, 4.5)),
                           cube((-5.2, 0, -4.5), (1.9, 1.0, 4.5), "dark", tex=B("hotel_carpet_0")),
                           cube((-5.6, -0.4, -4.9), (-4.8, 1.6, 4.9), "dark", tex=BRASS),
                           cube((-5.6, -0.4, -4.9), (1.9, 1.6, -4.3), "dark", tex=BRASS),
                           cube((-5.6, -0.4, 4.3), (1.9, 1.6, 4.9), "dark", tex=BRASS),
                           cart_post(-12, 0)],
                 stretch=(1.0, 1.1), role="upper"),
            bone("lower", [cube((-0.6, -12, -0.6), (0.6, 0, 0.6), "dark", tex=BRASS),
                           cube((-1.2, -2.5, 1.0), (1.2, 0, 3.5), "muscle"),
                           cart_post(-12, 0)],
                 parent="upper", pivot=(0, -12, 0), stretch=(1.0, 1.1), role="lower"),
            bone("foot", [cube((-3.6, -0.6, -1.4), (0.6, 0, 1.4), "dark", tex=BRASS),
                          cube((-2.8, -2.6, -0.6), (-2.0, -0.6, 0.6), "dark", tex=BRASS),
                          cube((-3.2, -2.6, -1.3), (-1.6, -0.0, 1.3), "dark", tex=B("hotel_soot"))],
                 parent="lower", pivot=(0, -12, 0), role="end")])

# The cart's brass birdcage arch over its back, rising past its shoulders, a leather suitcase strapped across the rail
# and a garment bag hung from the top bar. It comes with the cart. (On the back: -Z up the back, +Y out of it.)
part("fixture", "cart_frame", provides=[HOTEL, "cart"], stats={"armor": 2, "health": 4},
     affinity=["shield", "element:metal"], attach=["back", "nape"],
     bones=[bone("arch", [cube((-6.6, 2.4, -17), (-5.6, 3.4, 6), "dark", tex=BRASS),
                          cube((5.6, 2.4, -17), (6.6, 3.4, 6), "dark", tex=BRASS),
                          cube((-6.6, 2.4, -18), (6.6, 3.4, -17), "dark", tex=BRASS),
                          cube((-6.6, 0, 5), (6.6, 3.4, 6), "dark", tex=BRASS),
                          cube((-4.8, 0.2, -3), (4.8, 3.6, 4), "dark", tex=B("hotel_leather")),
                          cube((-1.2, 3.6, -0.5), (1.2, 4.2, 0.5), "dark", tex=BRASS)]),
            bone("bag", [cube((-0.3, 0, -0.3), (0.3, 0.3, 2.0), "dark", tex=BRASS),
                         cube((-3.2, -0.6, 2.0), (3.2, 0.6, 12.0), "dark", tex=B("hotel_tufted"))],
                 parent="arch", pivot=(2.5, 2.9, -17.5), role="sway")])

# A dumbwaiter for a head on a long neck: the walnut cabinet, its hatch the mouth, which drops open on a tray of teeth
# and a dark shaft behind; two brass call buttons for eyes, lit. The head bone is the cabinet (it turns and nods like
# any head); its crown is the cabinet's top.
part("head", "dumbwaiter_head", 1, provides=[HOTEL, "dumbwaiter", "mouth"], requires_any=[HOTEL],
     affinity=["summon", "pull", "element:void"],
     bones=[NECK(5, (1.0, 1.6)),
            bone("head", [cube((-4, 0, -3.5), (4, 9.5, 3.5), "dark", tex=WALNUT),
                          cube((-3.2, 4.0, -3.7), (3.2, 8.6, -3.5), "dark", tex=B("hotel_dumbwaiter"), fit=True),
                          cube((-3.0, 0.8, -3.4), (3.0, 3.8, 2.0), "dark"),
                          cube((-2.4, 6.4, -3.9), (-1.2, 7.6, -3.6), "dark", tex=BRASS, glow=True),
                          cube((1.2, 6.4, -3.9), (2.4, 7.6, -3.6), "dark", tex=BRASS, glow=True)]
                 + [cube((x - 0.45, 2.6, -3.5), (x + 0.45, 3.8, -2.9), "teeth") for x in (-2.4, -1.2, 0, 1.2, 2.4)],
                 parent="neck", pivot=(0, 5, 0), role="head"),
            bone("jaw", [cube((-3.2, -0.4, -3.6), (3.2, 0.4, 0.4), "dark", tex=B("hotel_dumbwaiter"), fit=["down"]),
                         cube((-2.8, 0.4, -3.2), (2.8, 1.0, 0), "gum")]
                 + [cube((x - 0.4, 1.0, -3.2), (x + 0.4, 2.2, -2.5), "teeth") for x in (-2.0, -0.7, 0.7, 2.0)],
                 parent="head", pivot=(0, 0.8, -0.2), rot=(28, 0, 0), role="jaw")],
     sockets=CROWN(9.5))

# Room keys on a brass ring off its flank, each on its long brass fob, jangling. (On a side socket: +X up the body, +Y
# out of the flank.)
fobs = [bone("ring", [cube((-1.6, 0, -0.3), (1.6, 2.2, 0.3), "dark", tex=BRASS),
                      cube((-1.6, 2.2, -1.6), (1.6, 2.6, 1.6), "dark", tex=BRASS)])]
for i, (z, ln, swing) in enumerate(((-1.2, 5, -12), (-0.2, 6.5, 4), (0.8, 4.5, 16), (1.6, 5.5, -2))):
    fobs.append(bone("fob%d" % i, [cube((-0.15, -1.2, -0.15), (0.15, 0, 0.15), "dark", tex=BRASS),
                                   cube((-0.9, -1.2 - ln, -0.25), (0.9, -1.2, 0.25), "dark", tex=BRASS),
                                   cube((-0.25, -3.0 - ln, -0.2), (0.25, -1.2 - ln, 0.2), "dark", tex=B("hotel_gilt"))],
                     parent="ring", pivot=(0, 2.4, z), rot=(swing, 0, 8), role="sway"))
part("fixture", "key_fobs", provides=[HOTEL, "keys"], affinity=["chain", "element:metal"],
     attach=["side_l", "side_r", "belly"], bones=fobs)

# A do-not-disturb card hung on a cord under its jaw, swinging over its chest. (On the chest or the belly; the root
# bone is upright: +Y up, -Z out.)
part("fixture", "dnd_card", provides=[HOTEL, "card"], affinity=["disarm", "element:psychic"], attach=["chest", "belly"],
     bones=[bone("cord", [cube((-0.15, 0, -0.6), (0.15, 7, -0.3), "dark")], pivot=(0, 0.8, 0), rot=UPRIGHT_FROM_FRONT),
            bone("card", [cube((-2.4, -6.5, -0.3), (2.4, 0, 0), "dark", tex=B("hotel_dnd_card"), fit=["north", "south"])],
                 parent="cord", pivot=(0, 0.2, -0.6), rot=(-8, 0, 4), role="sway")])

# A front-desk service bell grown into it, the brass dome on its walnut base, the plunger up. (+Y out of the surface.)
part("fixture", "service_bell", provides=[HOTEL, "bell"], affinity=["summon", "element:sound"],
     attach=["side_r", "side_l", "crown", "back", "nape"],
     bones=[bone("bell", [cube((-2.8, 0, -2.8), (2.8, 1.0, 2.8), "dark", tex=WALNUT),
                          cube((-2.2, 1.0, -2.2), (2.2, 2.4, 2.2), "dark", tex=BRASS),
                          cube((-1.5, 2.4, -1.5), (1.5, 3.2, 1.5), "dark", tex=BRASS),
                          cube((-0.3, 3.2, -0.3), (0.3, 4.2, 0.3), "dark", tex=BRASS),
                          cube((-0.6, 4.2, -0.6), (0.6, 4.6, 0.6), "dark", tex=BRASS)])])

# Two numbered doors off the corridor hung on its back like folded wings, hinged at the spine and splayed back. (On
# the back; the root bone is upright: +Y up, +Z out of the back.)
def guest_door(i, side):
    plate = B("hotel_room_door_upper_%d" % (i * 2 + 1))
    x0, x1 = (0, 8.4) if side > 0 else (-8.4, 0)
    return bone("door%d" % i, [cube((x0, -2, 0), (x1, 6.5, 0.8), "dark", tex=WALNUT,
                                    tex_faces={"south": B("hotel_room_door_lower"), "north": B("hotel_room_door_lower")},
                                    fit=["north", "south"]),
                               cube((x0, 6.5, 0), (x1, 15, 0.8), "dark", tex=WALNUT,
                                    tex_faces={"south": plate, "north": B("hotel_room_door_lower")}, fit=["north", "south"]),
                               cube((side * 6.6 - 0.4, 5.6, 0.8), (side * 6.6 + 0.4, 7.0, 1.5), "dark", tex=BRASS)],
                parent="hinge", pivot=(side * 1.2, 0, 0.6), rot=(0, -side * 28, -side * 8), role="sway")
part("fixture", "guest_doors", provides=[HOTEL, "doors"], stats={"armor": 3, "health": 6},
     affinity=["blink", "rampart", "element:void"], attach=["back"],
     bones=[bone("hinge", [cube((-1.4, -3, -0.2), (1.4, 14, 1.0), "dark", tex=B("hotel_door_casing"))], rot=UPRIGHT_FROM_BACK),
            guest_door(0, -1), guest_door(1, 1)])

# The Mall: the Floorwalker (rf289, Backrooms bosses step 3). Jams's revised look: a pale knot of arms hung head-down from
# a ceiling track, a roller shutter on its chest and a mannequin's blank head, working the shop floor's mannequins on
# strings. Its crowns are its tracks (the ceiling trolley it hangs from by its feet, an escalator's handrail down its
# back, a hung shop sign); the knot, the shutter and the head come with every one. The puppets wear the same head and the
# mannequin skin, dressed off the racks. Everything in the Mall's own textures: the mannequins' resin, the shutters'
# slats, chrome, the escalator treads and handrail, the fascias and the neon signs.
MALL = "level:mall"
RESIN, CHROME, SLATS = B("mall_mannequin"), B("mall_chrome"), B("shop_shutter_0")

# A roller shutter for a ribcage, pulled down most of the way over its chest: the housing across the top of the chest,
# the slats down from it, the bottom rail with its lock, and under the rail a gap onto a dark gullet lined with teeth.
# (On the chest socket: local +Y out of the front, +Z up the body, X across.)
shutter_mouth = [cube((-4.6, 0, -6.5), (4.6, 0.4, -3.4), "gum")] \
    + [cube((x - 0.45, 0.2, -6.4), (x + 0.45, 1.4, -5.4), "teeth") for x in (-3.6, -1.8, 0, 1.8, 3.6)] \
    + [cube((x - 0.45, 0.2, -4.6), (x + 0.45, 1.6, -3.6), "teeth") for x in (-2.7, -0.9, 0.9, 2.7)]
part("fixture", "shutter_chest", provides=[MALL, "shutter"], requires_any=["family:biped"],
     stats={"armor": 3, "health": 6}, affinity=["wall", "barrier", "element:metal"], attach=["chest"],
     bones=[bone("shutter", [cube((-5.4, 0, 5.2), (5.4, 2.8, 8.2), "dark", tex=CHROME),
                             cube((-4.8, 0.4, -3.2), (4.8, 1.2, 5.2), "dark", tex=SLATS),
                             cube((-5.0, 0.3, -3.6), (5.0, 1.5, -2.8), "dark", tex=B("shop_shutter_1"), fit=["up"]),
                             cube((-5.6, -0.4, -7.0), (-4.8, 1.6, 8.0), "dark", tex=CHROME),
                             cube((4.8, -0.4, -7.0), (5.6, 1.6, 8.0), "dark", tex=CHROME)] + shutter_mouth,
                 pivot=(0, -0.6, 0))])

# A shop mannequin's head where its own should be: a smooth egg of resin, no face, a chrome collar where it twists onto
# the neck, the faintest ridge of a nose. Its puppets wear it too. (A head: -Z forward, +Y up.)
part("head", "mannequin_head", 1, provides=[MALL, "faceless", "mannequin"], requires_any=[MALL],
     affinity=["invisibility", "puppet", "element:psychic"],
     bones=[NECK(3, (1.0, 1.5)),
            bone("head", [cube((-1.6, 0, -1.6), (1.6, 0.8, 1.6), "dark", tex=CHROME),
                          cube((-3.0, 0.8, -3.4), (3.0, 8.6, 3.0), "dark", tex=RESIN),
                          cube((-2.4, 8.6, -2.8), (2.4, 9.4, 2.4), "dark", tex=RESIN),
                          cube((-0.5, 3.6, -3.8), (0.5, 5.6, -3.4), "dark", tex=RESIN)],
                 parent="neck", pivot=(0, 3, 0), role="head")],
     sockets=CROWN(9.4))


# Hanger rods for legs, the trolley it rides along the ceiling for feet: pale thighs running into chrome rods in a
# sleeve, and at each foot a trolley's bogie with its wheels on the sole (it hangs upside down from its track, its soles
# on the rail). Human lengths, so it stands (and hangs) as a human leg does.
def trolley_foot():
    out = [cube((-1.6, -1.4, -2.8), (1.6, 0, 2.8), "dark", tex=B("machine_steel"))]
    for z in (-1.9, 1.9):
        out += [cube((-1.9, -2.9, z - 0.9), (-1.0, -1.1, z + 0.9), "dark"), cube((1.0, -2.9, z - 0.9), (1.9, -1.1, z + 0.9), "dark")]
    out.append(cube((-0.6, -2.4, -2.2), (0.6, -1.4, 2.2), "dark", tex=CHROME))
    return out


part("leg", "trolley_hangers", 1, provides=[MALL, "trolley"], requires_any=[MALL], stats={"speed": 0.02},
     affinity=["pull", "element:metal"],
     bones=[bone("upper", [cube((-1.5, -6, -1.5), (1.5, 0, 1.5)),
                           cube((-1.9, -7, -1.9), (1.9, -5.6, 1.9), "dark", tex=CHROME),
                           cube((-0.8, -12, -0.8), (0.8, -7, 0.8), "dark", tex=CHROME)],
                 stretch=(1.0, 1.15), role="upper"),
            bone("lower", [cube((-0.9, -12, -0.9), (0.9, 0, 0.9), "dark", tex=B("machine_steel")),
                           cube((-1.3, -1.2, -1.3), (1.3, 0.4, 1.3), "dark", tex=CHROME)],
                 parent="upper", pivot=(0, -12, 0), stretch=(1.0, 1.15), role="lower"),
            bone("foot", trolley_foot(), parent="lower", pivot=(0, -12, 0), role="end")])

# The knot: a fist of pale arms grown out of its back, gaunt and too long, each bent at an elbow too many, their hands
# open and working (they twitch at strings nobody sees). The arms take its skin. (On the back: -Z up the spine, +Y out.)
knot = []
for i, (z, yaw, lean, ln, fold) in enumerate(((-5, -55, 30, 9, 50), (-3, 40, 26, 10, 60), (0.5, -20, 18, 8, 70),
                                                (2.5, 75, 34, 9, 45), (4.5, -85, 30, 7, 65))):
    knot.append(bone("reach%d" % i, [cube((-0.9, 0, -0.9), (0.9, ln, 0.9))], pivot=((i - 2) * 1.2, -0.5, z),
                     rot=(lean, yaw, 0)))
    knot.append(bone("fore%d" % i, [cube((-0.8, 0, -0.8), (0.8, ln - 1, 0.8))], parent="reach%d" % i, pivot=(0, ln, 0),
                     rot=(fold, 0, 0), role="sway"))
    grip = hand("grip%d" % i, "fore%d" % i, ln - 1, palm_w=1.1, finger_count=3, finger_len=3.5, thick=0.3, role="twitch")
    grip["rot"] = [180, 0, 0]
    knot.append(grip)
part("fixture", "arm_knot", provides=[MALL, "arms"], stats={"attack": 1.0, "health": 4}, affinity=["grab", "puppet", "pull"],
     attach=["back", "nape", "side_l", "side_r"], bones=knot)

# An escalator for a spine: a run of steps down its back, grooved treads and yellow-edged risers, kinked at every step,
# a black handrail on a glass balustrade up each side (its track, when it rides one). (On the back: -Z up the spine.)
steps = []
for i, (zc, kink) in enumerate(((-8, 10), (-4, -2), (0, 8), (4, -4), (8, 6))):
    steps.append(bone("step%d" % i, [
        cube((-3.6, 0, -2.0), (3.6, 1.6, 2.0), "dark", tex=B("mall_escalator_riser"), tex_faces={"up": B("mall_escalator_tread")}),
        cube((-4.4, 0, -2.0), (-3.6, 3.4, 2.0), "dark", tex=B("mall_counter_glass")),
        cube((3.6, 0, -2.0), (4.4, 3.4, 2.0), "dark", tex=B("mall_counter_glass")),
        cube((-4.7, 3.4, -2.1), (-3.3, 4.4, 2.1), "dark", tex=B("mall_handrail")),
        cube((3.3, 3.4, -2.1), (4.7, 4.4, 2.1), "dark", tex=B("mall_handrail")),
    ], pivot=(0, 0, zc), rot=(kink, 0, 0)))
steps.append(bone("comb", [cube((-3.6, -0.4, 0), (3.6, 1.2, 5), "dark", tex=B("mall_escalator_tread")),
                           cube((-4.7, 2.2, 0), (-3.3, 3.2, 6), "dark", tex=B("mall_handrail")),
                           cube((3.3, 2.2, 0), (4.7, 3.2, 6), "dark", tex=B("mall_handrail"))],
                   pivot=(0, 0.4, 10), rot=(38, 0, 0), role="sway"))
part("fixture", "escalator_spine", provides=[MALL, "escalator"], stats={"armor": 3, "health": 6, "speed": 0.01},
     affinity=["pull", "slip_stream", "element:metal"], attach=["back"], bones=steps)

# A shop's sign hung off its shoulders on two chains (the track it rides, in that crown): the two-block neon STYLE board,
# still lit, readable from both sides. (On the nape: +Y out of the back, +Z down it, X across.)
part("fixture", "hung_sign", provides=[MALL, "sign"], stats={"health": 3}, affinity=["flare", "blind", "element:radiance"],
     attach=["nape", "back"],
     bones=[bone("chains", [cube((-6.6, 0, -0.3), (-6.0, 7, 0.3), "dark"), cube((6.0, 0, -0.3), (6.6, 7, 0.3), "dark")],
                 rot=(-20, 0, 0)),
            bone("sign", [cube((-8, 0, -0.8), (0, 8, 0.8), "dark", tex=B("mall_sign_0_0_lit"), fit=["north", "south"],
                               glow=["north", "south"]),
                          cube((0, 0, -0.8), (8, 8, 0.8), "dark", tex=B("mall_sign_0_1_lit"), fit=["north", "south"],
                               glow=["north", "south"]),
                          cube((-8.3, 7.6, -1.0), (8.3, 8.4, 1.0), "dark", tex=CHROME)],
                 parent="chains", pivot=(0, 7, 0), rot=(70, 0, 0), role="sway")])

# A price gun grown into its flank, a roll of tags in it and a strip of them hanging from its nose. (On a side socket:
# +X up the body, +Y out of the flank, -Z forward.)
part("fixture", "price_gun", provides=[MALL, "price_gun"], stats={"attack": 0.5}, affinity=["vulnerability", "mark", "debuff"],
     attach=["side_l", "side_r", "chest"],
     bones=[bone("gun", [cube((-2.4, 0, -4.5), (2.4, 3.2, 2.5), "dark", tex=B("mall_wall_7")),
                         cube((-1.9, 3.2, -3.5), (1.9, 4.2, 1.5), "dark", tex=CHROME),
                         cube((-1.4, 0.5, 2.5), (1.4, 2.5, 6.5), "dark"),
                         cube((-1.6, 1.0, -6.2), (1.6, 2.4, -4.5), "dark", tex=CHROME),
                         cube((-1.2, 0.6, -2.0), (1.2, 2.6, 0.4), "bone")]),
            bone("tags", [cube((-1.0, -6, -0.1), (1.0, 0, 0.1), "bone"),
                          cube((-1.0, -6.4, -0.12), (1.0, -5.6, 0.12), "gum")],
                 parent="gun", pivot=(0, 1.2, -6.0), rot=(-20, 0, 0), role="sway")])

# What a stage pulls off the shop floor: mannequins' limbs pushed into its flank at the joints, resin arms and a leg
# sticking out stiff, chrome at the sockets.
mlimbs = [bone("limb%d" % i, [cube((-1.0, 0, -1.0), (1.0, ln, 1.0), "dark", tex=RESIN),
                              cube((-1.3, -0.3, -1.3), (1.3, 0.6, 1.3), "dark", tex=CHROME),
                              cube((-1.2, ln, -0.7), (1.2, ln + 2.6, 0.7), "dark", tex=RESIN)],
                  pivot=(x, 0, z), rot=(rx, 0, rz), role=role)
          for i, (x, z, ln, rx, rz, role) in enumerate(((-3, -2, 11, -30, 20, "twitch"), (1, 1, 14, 10, -25, "growth"),
                                                       (4, -3, 9, -55, 5, "twitch")))]
part("fixture", "mannequin_limbs", provides=[MALL, "mannequins"], stats={"health": 5, "armor": 1}, affinity=["puppet", "decoy"],
     attach=["side_l", "side_r", "back", "nape"], bones=mlimbs)

# And a shop's shutter, torn out of its front and hung down its back like a cape, its housing across the shoulders.
# (On the back: -Z up the spine, +Y out of it.)
part("fixture", "shutter_cape", provides=[MALL, "shutter"], stats={"armor": 3, "health": 5}, affinity=["rampart", "element:metal"],
     attach=["back", "nape"],
     bones=[bone("housing", [cube((-6.5, 0, -10.5), (6.5, 2.6, -7.5), "dark", tex=CHROME)]),
            bone("slats", [cube((-6, 0, 0), (6, 0.8, 14), "dark", tex=SLATS),
                           cube((-6.2, -0.1, 14), (6.2, 1.0, 15.2), "dark", tex=B("shop_shutter_1"), fit=["up"])],
                 parent="housing", pivot=(0, 1.2, -8.5), rot=(-8, 0, 0), role="sway")])

# The puppets' dress. A garment off a rail, draped over the chest and shoulders (on the chest: +Y out, +Z up).
part("fixture", "rack_garment", provides=[MALL, "garment"], stats={"armor": 1}, affinity=["shield", "element:force"], attach=["chest"],
     bones=[bone("garment", [cube((-4.6, -0.2, -6), (4.6, 0.6, 3.5), "dark", tex=B("mall_garment_1")),
                             cube((-4.8, -4.5, 3.5), (4.8, 0.6, 4.4), "dark", tex=B("mall_garment_1"))]),
            bone("hem", [cube((-4.6, -0.2, -3), (4.6, 0.5, 0), "dark", tex=B("mall_garment_1"))], parent="garment",
                 pivot=(0, 0, -6), rot=(-12, 0, 0), role="sway")])

# A price tag on its string, hung off a shoulder (+Y out of the surface).
part("fixture", "price_tag", provides=[MALL, "tag"], affinity=["vulnerability", "mark", "debuff"], attach=["side_l", "side_r", "nape", "chest"],
     bones=[bone("string", [cube((-0.15, 0, -0.15), (0.15, 3.5, 0.15), "dark")], rot=(0, 0, 25)),
            bone("tag", [cube((-1.2, 0, -0.1), (1.2, 3.2, 0.1), "bone"), cube((-0.4, 2.4, -0.15), (0.4, 2.8, 0.15), "dark")],
                 parent="string", pivot=(0, 3.5, 0), rot=(0, 0, 170), role="sway")])

# ---------------------------------------------------------------------------------------------
# The Library: the Archivist (rf291, Backrooms bosses step 4). Jams's revised look: stooped over its own shelves on
# ladder legs, one tall bookcase for a body with two card-catalogue drawers pulled out of it as toothed mouths, a green
# banker's lamp grown on its crown and two small lamp-lens eyes, a neat ruff of pages behind its head, one hand to its
# lips and the other holding an open book. Everything in the Library's own textures: the bookcases' shelves and oak, the
# reading lamps' green glass and brass, the pendants' bulbs; the pages and index cards are the office desk's pale top,
# the drawers the Hotel's walnut ones.
LIBRARY = "level:library"
OAK, OAK_DARK, SHELVES, GREEN = B("library_wall_0"), B("library_wall_1"), B("library_bookshelf_0"), B("reading_glass_on")
PAGE, BULB, LIB_BRASS = B("office_desk_top"), B("pendant_bulb_on"), B("hotel_brass")


# A card-catalogue drawer pulled out of the case as a mouth: its walnut front and sides, a dark gullet where the cards
# were, gums along the top of its front and teeth standing up off it. (In an upright frame: +Y up, -Z out.)
def drawer_mouth(x0, x1, y0, y1, z_back, depth):
    zf = z_back - depth
    out = [cube((x0, y0, zf), (x1, y1, zf + 0.6), "dark", tex=B("hotel_walnut"), tex_faces={"north": B("hotel_drawers")}),
           cube((x0, y0, zf + 0.6), (x0 + 0.5, y1 - 0.4, z_back), "dark", tex=B("hotel_walnut")),
           cube((x1 - 0.5, y0, zf + 0.6), (x1, y1 - 0.4, z_back), "dark", tex=B("hotel_walnut")),
           cube((x0 + 0.5, y0, zf + 0.6), (x1 - 0.5, y0 + 0.5, z_back), "dark", tex=B("hotel_walnut")),
           cube((x0 + 0.5, y0 + 0.5, zf + 0.6), (x1 - 0.5, y1 - 0.9, z_back), "dark"),
           cube((x0 + 0.5, y1 - 0.9, zf + 0.6), (x1 - 0.5, y1 - 0.5, zf + 1.4), "gum")]
    n = max(3, int((x1 - x0) / 1.1))
    for i in range(n):
        x = x0 + 0.6 + (x1 - x0 - 1.2) * (i + 0.5) / n
        out.append(cube((x - 0.35, y1 - 0.5, zf + 0.1), (x + 0.35, y1 + 0.7 + 0.3 * (i % 2), zf + 0.8), "teeth"))
        out.append(cube((x - 0.3, y1 - 0.5, z_back - 0.9), (x + 0.3, y1 + 0.4, z_back - 0.3), "teeth"))
    return out


# One tall bookcase for a body, the torso shut inside it: shelves of books across the top half, the bottom half's shelf
# emptied where two catalogue drawers are pulled out of it as mouths. It rises past the shoulders behind the neck, so it
# stoops over it. (On the chest; the root bone is upright: +Y up, -Z out of the chest.)
part("fixture", "bookcase_torso", provides=[LIBRARY, "bookcase", "shelves"], requires_any=["family:biped"],
     stats={"armor": 4, "health": 10}, affinity=["wall", "rampart", "element:earth"], attach=["chest"],
     bones=[bone("case", [cube((-6.2, -1.0, -1.6), (6.2, 7.2, 5.6), "dark", tex=OAK, tex_faces={"north": SHELVES, "up": B("library_oak_end")},
                               fit=["north"]),
                          cube((-6.2, -9.5, -1.6), (6.2, -1.0, 5.6), "dark", tex=OAK, tex_faces={"north": B("library_bookshelf_1")},
                               fit=["north"]),
                          cube((-6.6, 7.2, -2.0), (6.6, 8.0, 6.0), "dark", tex=OAK_DARK),
                          cube((-6.6, -10.2, -2.0), (6.6, -9.5, 6.0), "dark", tex=OAK_DARK)]
                 + drawer_mouth(-5.4, -0.5, -7.6, -3.4, -1.6, 3.6) + drawer_mouth(0.5, 5.4, -7.2, -3.0, -1.6, 2.6),
                 pivot=(0, -0.6, -1.0), rot=UPRIGHT_FROM_FRONT)])

# A card catalogue for a body in place of the bookcase (or, taken off the reading tables at a stage, strapped across its
# back): a squat oak cabinet faced with rows of little walnut drawers, two of them pulled out as mouths.
catalogue = [cube((-5.6, -8.0, -1.4), (5.6, 6.0, 4.6), "dark", tex=OAK_DARK, tex_faces={"up": B("library_oak_end")})]
for row, y in enumerate((2.6, -0.8)):
    for col, x in enumerate((-5.2, -1.6, 2.0)):
        catalogue.append(cube((x, y, -1.8), (x + 3.2, y + 3.0, -1.4), "dark", tex=B("hotel_drawers"), fit=["north"]))
part("fixture", "card_catalogue", provides=[LIBRARY, "catalogue", "drawers"], stats={"armor": 3, "health": 8},
     affinity=["mark", "chain", "element:psychic"], attach=["chest", "back"],
     bones=[bone("cabinet", catalogue + drawer_mouth(-5.0, -0.4, -6.8, -2.6, -1.4, 3.4) + drawer_mouth(0.4, 5.0, -6.4, -2.4, -1.4, 2.2),
                 pivot=(0, -0.6, -1.0), rot=UPRIGHT_FROM_FRONT)])

# Rolling library ladders for legs: two oak rails down each leg with rungs between them, the flesh of the thigh caught
# inside the top of the frame, and at the foot the ladder's brass wheel and its hook. Knee and ankle as on a human leg
# (the same lengths: the IK stands it the same). It rolls.
rungs = lambda ys: [cube((-1.5, y - 0.35, -0.35), (1.5, y + 0.35, 0.35), "dark", tex=OAK) for y in ys]
rails = lambda: [cube((-2.3, -12, -0.6), (-1.5, 0, 0.6), "dark", tex=OAK), cube((1.5, -12, -0.6), (2.3, 0, 0.6), "dark", tex=OAK)]
part("leg", "ladder_legs", 1, provides=[LIBRARY, "casters", "ladder"], requires_any=[LIBRARY], stats={"speed": 0.02, "health": 4},
     affinity=["dash_strike", "pull"],
     bones=[bone("upper", [cube((-1.4, -5.5, -1.4), (1.4, 0, 1.4))] + rails() + rungs((-6.5, -9.5)),
                 stretch=(1.0, 1.1), role="upper"),
            bone("lower", rails() + rungs((-2.5, -5.5, -8.5, -11.3)),
                 parent="upper", pivot=(0, -12, 0), stretch=(1.0, 1.1), role="lower"),
            bone("foot", [cube((-2.4, -0.8, -1.2), (2.4, 0, 1.2), "dark", tex=LIB_BRASS),
                          cube((-0.6, -2.6, -1.3), (0.6, -0.8, 1.3), "dark"),
                          cube((-0.4, -0.8, -2.8), (0.4, 0, -1.2), "dark", tex=LIB_BRASS)],
                 parent="lower", pivot=(0, -12, 0), role="end")])

# A head with a green banker's lamp grown on its crown, its shade out over the brow and lit; two small lamp lenses for
# eyes in brass rims; a thin mouth, and a hand come up from under its jaw holding one finger to its lips (shh). The head
# bone carries the hand, so the finger stays at the lips however it turns. Its own neck is long: it stoops.
part("head", "lamp_head", 1, provides=[LIBRARY, "lamp", "shush"], requires_any=[LIBRARY],
     affinity=["blind", "confuse", "element:psychic"],
     bones=[NECK(4, (1.0, 1.5)),
            bone("head", [cube((-3.0, 0, -3.2), (3.0, 7.4, 3.0)),
                          cube((-3.2, 5.6, -3.4), (3.2, 6.4, 2.6), "dark", tex=OAK_DARK),
                          cube((-2.7, 3.9, -3.6), (-0.7, 5.6, -3.15), "dark", tex=LIB_BRASS),
                          cube((0.7, 3.9, -3.6), (2.7, 5.6, -3.15), "dark", tex=LIB_BRASS),
                          cube((-2.35, 4.2, -3.75), (-1.05, 5.3, -3.5), "dark", tex=GREEN, glow=True),
                          cube((1.05, 4.2, -3.75), (2.35, 5.3, -3.5), "dark", tex=GREEN, glow=True),
                          cube((-1.5, 1.6, -3.35), (1.5, 2.1, -3.15), "dark"),
                          cube((-1.0, 7.4, -1.0), (1.0, 7.9, 1.0), "dark", tex=LIB_BRASS),
                          cube((-0.4, 7.9, -0.4), (0.4, 11.0, 0.4), "dark", tex=LIB_BRASS),
                          cube((-0.4, 10.6, -2.6), (0.4, 11.2, 0.4), "dark", tex=LIB_BRASS),
                          cube((-3.2, 11.0, -4.4), (3.2, 12.8, -0.8), "dark", tex=GREEN, glow=True),
                          cube((-1.0, 10.4, -3.2), (1.0, 11.0, -2.0), "dark", tex=BULB, glow=True),
                          # the hand at its lips: a forearm up from under the jaw, a fist, the finger raised
                          cube((-0.9, -6.5, -5.4), (0.9, 0.4, -3.6)),
                          cube((-1.4, 0.4, -5.6), (1.4, 1.8, -3.5)),
                          cube((-0.35, 1.2, -3.95), (0.35, 3.6, -3.35))],
                 parent="neck", pivot=(0, 4, 0), role="head")])

# A neat ruff of pages behind its head, fanned out round the back of the neck like a collar. (On the nape; the root
# bone is upright: +Y up, +Z out of the back.)
ruff = [bone("collar", [cube((-3.0, 0, -0.5), (3.0, 1.6, 1.6), "dark", tex=OAK_DARK)], rot=UPRIGHT_FROM_BACK)]
for i, a in enumerate(range(-105, 106, 21)):
    ruff.append(bone("page%d" % i, [cube((-1.5, 2.0, 0), (1.5, 11.5 - abs(a) / 35.0, 0.25), "dark", tex=PAGE)],
                     parent="collar", pivot=(0, 1.2, 1.9 + 0.08 * (i % 2)), rot=(-18, 0, a)))
part("fixture", "page_ruff", provides=[LIBRARY, "pages"], stats={"health": 2}, affinity=["shield", "element:psychic"],
     attach=["nape", "back"], bones=ruff)

# The other hand, holding an open book: a gaunt arm out of the flank, bent forward, and on its palm the book lying open,
# its pages up. (On a side socket: +X up the body, +Y out of the flank, -Z forward; the right one is mirrored.)
part("fixture", "open_book", provides=[LIBRARY, "book"], affinity=["mark", "vulnerability", "debuff"],
     attach=["side_r", "side_l"],
     bones=[bone("arm", [cube((-1.0, 0, -1.0), (1.0, 3.5, 1.0))]),
            bone("fore", [cube((-0.9, -0.9, -8.0), (0.9, 0.9, 0.6)), cube((-1.2, -1.6, -10.0), (1.4, 1.6, -7.6))],
                 parent="arm", pivot=(0, 3.5, 0)),
            bone("book", [cube((0, -4.8, -3.4), (0.5, 4.8, 3.4), "dark", tex=B("hotel_leather")),
                          cube((0.5, -4.5, -3.1), (1.3, -0.15, 3.1), "dark", tex=PAGE),
                          cube((0.5, 0.15, -3.1), (1.3, 4.5, 3.1), "dark", tex=PAGE),
                          cube((1.3, -0.15, 2.4), (1.5, 0.15, 3.6), "dark", tex=B("hotel_velvet"))],
                 parent="fore", pivot=(1.4, 0, -8.8))])

# What a stage pulls off the bookcases: shelf boards driven into its back, books still standing on them. (On the back:
# -Z up the back, +Y out of it.)
shelves = []
for i, (zc, fan) in enumerate(((-6.0, 12), (-1.0, 3), (4.0, -8))):
    shelves.append(bone("shelf%d" % i, [cube((-6.4, 0, -0.5), (6.4, 5.0, 0.5), "dark", tex=OAK)]
                        + [cube((x, 0.4, -3.4 + 0.3 * (k % 3)), (x + 1.1, 4.6 - 0.4 * (k % 2), -0.5), "dark", tex=SHELVES)
                           for k, x in enumerate((-5.8, -4.5, -3.2, -1.6, -0.3, 1.2, 2.6, 4.2))],
                        pivot=(0, 0, zc), rot=(fan, 0, 0)))
part("fixture", "fallen_shelves", provides=[LIBRARY, "shelves"], stats={"armor": 3, "health": 6},
     affinity=["wall", "barrier", "element:earth"], attach=["back"], bones=shelves)


# The reading tables' green lamps, two on brass stalks curling up over its shoulders. (On the nape or the back; the root
# bone is upright: +Y up, +Z out of the back.)
def banker_lamp(name, parent, pivot, rot, length):
    return bone(name, [cube((-0.4, 0, -0.4), (0.4, length, 0.4), "dark", tex=LIB_BRASS),
                       cube((-0.4, length - 0.4, -2.2), (0.4, length + 0.2, 0.4), "dark", tex=LIB_BRASS),
                       cube((-2.6, length, -3.8), (2.6, length + 1.6, -0.8), "dark", tex=GREEN, glow=True),
                       cube((-0.8, length - 0.5, -2.8), (0.8, length, -1.8), "dark", tex=BULB, glow=True)],
                parent=parent, pivot=pivot, rot=rot)


lamps = [bone("mount", [cube((-3.5, -1.0, -0.5), (3.5, 1.0, 1.5), "dark", tex=OAK_DARK)], rot=UPRIGHT_FROM_BACK)]
for k, side in enumerate((-1, 1)):
    lamps.append(banker_lamp("lamp%d" % k, "mount", (side * 2.8, 0.8, 0.8), (-8, 0, -side * 24), 9))
part("fixture", "reading_lamps", provides=[LIBRARY, "lamps", "lights"], stats={"health": 3},
     affinity=["flare", "blind", "element:radiance"], attach=["nape", "back"], bones=lamps)

# A library date stamp grown out of its flank, the walnut handle in the flesh and the brass head with its inked pad
# out. (+Y out of the surface.)
part("fixture", "date_stamp", provides=[LIBRARY, "stamp"], stats={"attack": 0.5}, affinity=["mark", "vulnerability", "debuff"],
     attach=["side_l", "side_r", "belly"],
     bones=[bone("stamp", [cube((-0.8, 0, -0.8), (0.8, 3.6, 0.8), "dark", tex=B("hotel_walnut")),
                           cube((-1.3, 3.0, -1.3), (1.3, 4.0, 1.3), "dark", tex=B("hotel_walnut")),
                           cube((-2.2, 4.0, -1.6), (2.2, 5.4, 1.6), "dark", tex=LIB_BRASS),
                           cube((-2.0, 5.4, -1.4), (2.0, 5.9, 1.4), "dark")], rot=(0, 0, 12))])

# The School: the Principal (rf291, Backrooms bosses step 4). Hunched or upright and broad, built of the school: a bank of
# lockers for a torso whose doors bang open and shut as it breathes (eyes inside), a PA horn for a head, a chalkboard on
# its back, spindly steel desk legs, a hand bell, a stack of classroom chairs on its shoulders; and what its stages pull
# off the gym (lockers, the bleachers, the scoreboard). Everything in the School's own textures: the lockers' four
# paints, the chalkboards, the gym's maple, the stair treads, the classroom furniture's chrome and black plastic, the
# doors' wood. Most parts hang off a root bone turned upright (+Y up, -Z forward), so lockers and boards read upright.
SCHOOL = "level:school"
CHROME_S, PLASTIC, WOOD = B("office_chrome"), B("office_chair"), B("school_door_leaf")
LOCKER_FRONT = lambda c: B("locker_front_%d" % c)
LOCKER_SIDE = lambda c: B("locker_side_%d" % c)


def locker(x0, x1, y0, y1, z0, z1, colour):
    """A locker's carcass, its paint on every side but the front, which is the dark inside (its door hangs over it)."""
    side = LOCKER_SIDE(colour)
    return cube((x0, y0, z0), (x1, y1, z1), "dark", tex_faces={"east": side, "west": side, "up": side, "down": side, "south": side})


def locker_door(name, parent, hinge, width, y0, y1, colour, open_deg=0):
    """A locker's door hung on its right-hand edge: a hinge bone that breathes (role gill: it swings out about the
    upright as the body breathes) carrying the door upright again, its front in two halves like a two-block locker."""
    front, side = LOCKER_FRONT(colour), LOCKER_SIDE(colour)
    mid = (y0 + y1) / 2
    leaf = [cube((-width, y0, -0.5), (0, mid, 0), "dark", tex=side, tex_faces={"north": front}, fit=["north"]),
            cube((-width, mid, -0.5), (0, y1, 0), "dark", tex=side, tex_faces={"north": front}, fit=["north"])]
    return [bone(name + "_hinge", [], parent=parent, pivot=hinge, rot=(-open_deg, 0, 90), role="gill"),
            bone(name, leaf, parent=name + "_hinge", rot=(0, 0, -90))]


# A bank of three lockers for a torso, across its chest and belly and wider than its shoulders: their doors swing open
# and bang shut as it breathes, and in the dark inside each one, eyes. (On the chest; it needs a biped's chest. The root
# bone is upright: +Y up, -Z out of the chest.)
bank = [bone("bank", [], rot=UPRIGHT_FROM_FRONT)]
for i, (cx, colour) in enumerate(((-5.0, 2), (0.0, 1), (5.0, 0))):
    x0, x1 = cx - 2.45, cx + 2.45
    bank[0]["cubes"].append(locker(x0, x1, -11, 5, -4.4, 1.2, colour))
    bank[0]["cubes"] += [cube((cx - 1.6 + k * 2.0, 0.6 - (i % 2) * 2.2, -3.6), (cx - 0.4 + k * 2.0, 1.8 - (i % 2) * 2.2, -3.0), "eye")
                         for k in (0, 1)]
    bank[0]["cubes"].append(cube((x0 + 0.3, -6.2, -4.2), (x1 - 0.3, -5.8, 0.8), "dark", tex=CHROME_S))   # a shelf
    bank += locker_door("door%d" % i, "bank", (x1, 0, -4.4), 4.85, -11, 5, colour, open_deg=6 + 7 * i)
bank[0]["cubes"] += [cube((-7.6, 5, -4.6), (7.6, 5.8, 1.4), "dark", tex=CHROME_S),     # the bank's top and plinth
                     cube((-7.6, -11.8, -4.6), (7.6, -11, 1.4), "dark", tex=PLASTIC)]
part("fixture", "locker_bank", provides=[SCHOOL, "lockers"], requires_any=["family:biped"], stats={"armor": 4, "health": 10},
     affinity=["root", "wall", "element:metal"], attach=["chest"], bones=bank)

# A PA horn for a head on a short neck: the black driver at the back, the grey horn flaring forward in steps to a square
# mouth, dark inside, a ring of teeth set back in the throat; a bracket on top where it was bolted to a corridor wall.
# The head bone is the horn (it turns and nods like any head; it crackles as it talks).
horn = [cube((-2.4, 2.4, 1.6), (2.4, 7.2, 5.6), "dark", tex=PLASTIC),
        cube((-1.6, 3.2, -0.8), (1.6, 6.4, 1.6), "dark", tex=CHROME_S),
        cube((-2.6, 2.2, -3.6), (2.6, 7.4, -0.8), "dark", tex=CHROME_S),
        cube((-3.8, 1.0, -6.0), (3.8, 8.6, -3.6), "dark", tex=CHROME_S),
        cube((-5.0, -0.2, -7.8), (5.0, 9.8, -6.0), "dark", tex=CHROME_S, tex_faces={"north": PLASTIC}),
        cube((-1.0, 7.4, 0.6), (1.0, 11.6, 2.6), "dark", tex=PLASTIC),
        cube((-3.0, 11.6, -0.4), (3.0, 12.4, 3.6), "dark", tex=CHROME_S)]
horn += [cube((x - 0.45, 1.0, -7.9), (x + 0.45, 2.4, -7.0), "teeth") for x in (-3.4, -1.7, 0, 1.7, 3.4)]
horn += [cube((x - 0.45, 7.2, -7.9), (x + 0.45, 8.6, -7.0), "teeth") for x in (-2.6, -0.9, 0.9, 2.6)]
horn += [cube((-3.0, 3.6, -7.6), (3.0, 6.0, -7.2), "gum")]
part("head", "pa_horn", 1, provides=[SCHOOL, "speaker", "mouth"], requires_any=[SCHOOL], affinity=["confuse", "fear", "element:sound"],
     bones=[NECK(3, (1.0, 1.4)), bone("head", horn, parent="neck", pivot=(0, 3, 0), role="head")],
     sockets=CROWN(12.4))

# A classroom's chalkboard bolted across its back, written on (your name is on it, somewhere), in its wooden frame with a
# chalk ledge and two stubs of chalk. (On the back; the root bone is upright: +Y up, +Z out of the back.)
part("fixture", "chalkboard_back", provides=[SCHOOL, "chalkboard"], stats={"armor": 3, "health": 6},
     affinity=["mark", "vulnerability", "element:psychic"], attach=["back", "nape"],
     bones=[bone("board", [cube((-1.0, -2, -0.2), (1.0, 6, 1.6), "dark", tex=WOOD),
                           cube((-9, -4, 1.6), (9, 9, 2.4), "dark", tex=WOOD, tex_faces={"south": B("chalkboard_1")}, fit=["south"]),
                           cube((-9.6, -4.6, 1.4), (9.6, -4, 2.6), "dark", tex=WOOD),
                           cube((-9.6, 9, 1.4), (9.6, 9.6, 2.6), "dark", tex=WOOD),
                           cube((-9.6, -4, 1.4), (-9, 9, 2.6), "dark", tex=WOOD),
                           cube((9, -4, 1.4), (9.6, 9, 2.6), "dark", tex=WOOD),
                           cube((-8, -4.9, 2.4), (8, -4.5, 3.6), "dark", tex=WOOD),
                           cube((-5, -4.5, 2.8), (-3.6, -4.1, 3.2), "bone"), cube((2.2, -4.5, 2.7), (3.0, -4.1, 3.1), "bone")],
                 rot=UPRIGHT_FROM_BACK)])

# Desk legs: a classroom desk's spindly steel legs where its own were, the flesh of the thigh pushed into the top of the
# tube, a crossbar at the knee, a sled foot of bent tube with black plastic caps. Knee and ankle as on a human leg (the
# same lengths, so the IK stands it the same).
part("leg", "desk_legs", 1, provides=[SCHOOL, "desk"], requires_any=[SCHOOL], stats={"speed": 0.02},
     affinity=["pin", "element:metal"],
     bones=[bone("upper", [cube((-1.5, -5, -1.5), (1.5, 0, 1.5)),
                           cube((-1.1, -6.2, -1.1), (1.1, -4.6, 1.1), "dark", tex=PLASTIC),
                           cube((-0.55, -12, -0.55), (0.55, -6.2, 0.55), "dark", tex=CHROME_S)],
                 stretch=(1.0, 1.1), role="upper"),
            bone("lower", [cube((-0.5, -12, -0.5), (0.5, 0, 0.5), "dark", tex=CHROME_S),
                           cube((-0.4, -2.0, -0.4), (2.6, -1.2, 0.4), "dark", tex=CHROME_S),
                           cube((-0.8, -0.6, -0.8), (0.8, 0.6, 0.8), "dark", tex=PLASTIC)],
                 parent="upper", pivot=(0, -12, 0), stretch=(1.0, 1.1), role="lower"),
            bone("foot", [cube((-0.5, -1.0, -3.4), (0.5, 0, 2.4), "dark", tex=CHROME_S),
                          cube((-0.7, -1.2, -4.2), (0.7, 0.2, -3.4), "dark", tex=PLASTIC),
                          cube((-0.7, -1.2, 2.4), (0.7, 0.2, 3.2), "dark", tex=PLASTIC),
                          cube((-0.45, -1.0, -0.45), (0.45, 0.6, 0.45), "dark", tex=CHROME_S)],
                 parent="lower", pivot=(0, -12, 0), role="end")])

# A brass hand bell grown out of it on its wooden handle, mouth out, its clapper swinging. (+Y out of the surface.)
part("fixture", "hand_bell", provides=[SCHOOL, "bell"], affinity=["confuse", "summon", "element:sound"],
     attach=["side_r", "side_l", "nape", "crown"],
     bones=[bone("handle", [cube((-0.7, 0, -0.7), (0.7, 4.5, 0.7), "dark", tex=WOOD),
                            cube((-1.1, 3.8, -1.1), (1.1, 4.6, 1.1), "dark", tex=WOOD)], rot=(0, 0, 18)),
            bone("bell", [cube((-1.2, 0, -1.2), (1.2, 1.2, 1.2), "dark", tex=BRASS),
                          cube((-2.0, 1.2, -2.0), (2.0, 3.0, 2.0), "dark", tex=BRASS),
                          cube((-2.8, 3.0, -2.8), (2.8, 4.6, 2.8), "dark", tex=BRASS, tex_faces={"up": PLASTIC}),
                          cube((-0.4, 3.2, -0.4), (0.4, 5.2, 0.4), "dark", tex=BRASS)],
                 parent="handle", pivot=(0, 4.6, 0), role="sway")])


# Classroom chairs stacked on its shoulders, upside down as they're left on the desks at the end of the day: wooden seats
# and backs on chrome legs, each a little askew on the one below. (On the nape or the back; the root bone is upright.)
def school_chair(name, parent, pivot, rot):
    legs = [cube((x - 0.35, 0, z - 0.35), (x + 0.35, 5.5, z + 0.35), "dark", tex=CHROME_S) for x in (-2.6, 2.6) for z in (-2.6, 2.6)]
    return bone(name, [cube((-3.2, -0.8, -3.2), (3.2, 0, 3.2), "dark", tex=WOOD),
                       cube((-3.2, -5.2, 2.6), (3.2, -0.8, 3.3), "dark", tex=WOOD)] + legs, parent=parent, pivot=pivot, rot=rot)


part("fixture", "chair_stack", provides=[SCHOOL, "chairs"], stats={"armor": 1, "health": 4}, affinity=["throw", "element:force"],
     attach=["nape", "back"],
     bones=[bone("shoulders", [cube((-8, -0.6, -1.0), (-2, 0.8, 2.6), "dark", tex=CHROME_S)], rot=UPRIGHT_FROM_BACK),
            school_chair("chair0", "shoulders", (-5.2, 1.6, 0.8), (0, 8, -6)),
            school_chair("chair1", "chair0", (0, 1.8, 0), (4, -14, -4)),
            school_chair("chair2", "chair1", (0, 1.8, 0), (-6, 20, -5))])

# What a stage pulls off the gym. Two lockers torn off its walls, worn on a shoulder like a pauldron standing up past it,
# doors shut. (On a side socket: +X up the body, +Y out of the flank; the root bone turns it upright: +Y up.)
part("fixture", "locker_stack", provides=[SCHOOL, "lockers"], stats={"armor": 3, "health": 6}, affinity=["wall", "root", "element:metal"],
     attach=["side_l", "side_r", "back"],
     bones=[bone("pair", [locker(-8.6, -4.0, -5, 11, -2.6, 2.6, 3), locker(-13.2, -8.6, -5, 11, -2.6, 2.6, 1),
                          cube((-8.6, -5, -3.1), (-4.0, 11, -2.6), "dark", tex=LOCKER_SIDE(3), tex_faces={"north": LOCKER_FRONT(3)},
                               fit=["north"]),
                          cube((-13.2, -5, -3.1), (-8.6, 11, -2.6), "dark", tex=LOCKER_SIDE(1), tex_faces={"north": LOCKER_FRONT(1)},
                               fit=["north"]),
                          cube((-4.0, 2, -1.2), (0.5, 4, 1.2), "muscle")], rot=(0, 0, -90))])

# The bleachers: their wooden benches in a stepped run down its back on steel risers, as if it had folded them up and
# put them on. (On the back: -Z up the spine, +Y out of it.)
benches = []
for i, (zc, rise) in enumerate(((-7, 4.5), (-2.5, 3.0), (2, 1.5), (6.5, 0))):
    benches.append(bone("bench%d" % i, [
        cube((-6.5, rise, -2.0), (6.5, rise + 1.0, 2.0), "dark", tex=B("gym_floor_0")),
        cube((-6.5, 0, 1.4), (6.5, rise + 1.0, 2.0), "dark", tex=B("school_stair_tread")),
        cube((-5.8, 0, -1.6), (-5.0, rise, -0.8), "dark", tex=CHROME_S),
        cube((5.0, 0, -1.6), (5.8, rise, -0.8), "dark", tex=CHROME_S)], pivot=(0, 0, zc), rot=(4 * (i % 2) - 2, 0, 0)))
part("fixture", "bleacher_spine", provides=[SCHOOL, "bleachers"], stats={"armor": 3, "health": 6}, affinity=["rampart", "throw"],
     attach=["back", "nape"], bones=benches)

# The scoreboard, wired up as a second head: on a post off its nape beside its own, the black board with HOME and GUEST
# lit in amber segments, its cables trailing. (On the nape or the crown; the root bone is upright: +Y up, -Z forward.)
SEG = B("railing_yellow")


def digit(x0, y0, segs):
    """A seven-segment digit 2.4 wide and 4 tall at (x0, y0), its lit segments of a, b, c, d, e, f, g."""
    at = {"a": (0.3, 3.6, 2.1, 4.0), "b": (2.0, 2.1, 2.4, 3.7), "c": (2.0, 0.3, 2.4, 1.9), "d": (0.3, 0, 2.1, 0.4),
          "e": (0, 0.3, 0.4, 1.9), "f": (0, 2.1, 0.4, 3.7), "g": (0.3, 1.8, 2.1, 2.2)}
    return [cube((x0 + at[k][0], y0 + at[k][1], -1.35), (x0 + at[k][2], y0 + at[k][3], -1.05), "dark", tex=SEG, glow=True) for k in segs]


board = [cube((-0.6, 0, -0.6), (0.6, 8, 0.6), "dark", tex=CHROME_S),
         cube((-7.5, 8, -1.0), (7.5, 16, 1.4), "dark", tex=PLASTIC),
         cube((-7.9, 7.6, -1.2), (7.9, 8.2, 1.6), "dark", tex=CHROME_S),
         cube((-7.9, 15.8, -1.2), (7.9, 16.4, 1.6), "dark", tex=CHROME_S)]
board += digit(-6.4, 9.6, "abdeg") + digit(-3.6, 9.6, "bc") + digit(1.2, 9.6, "abcdef") + digit(4.0, 9.6, "abcdef")
board += [cube((-6.4, 14.2, -1.35), (-1.2, 14.8, -1.05), "dark", tex=B("fluorescent_lens_on"), glow=True),
          cube((1.2, 14.2, -1.35), (6.4, 14.8, -1.05), "dark", tex=B("fluorescent_lens_on"), glow=True)]
part("fixture", "scoreboard", provides=[SCHOOL, "scoreboard", "screen"], stats={"health": 4}, affinity=["mark", "beam", "element:radiance"],
     attach=["nape", "crown", "back"],
     bones=[bone("post", board, pivot=(5.5, 0, 0), rot=(-90, 0, -26)),
            bone("cable", [cube((-0.3, 0, -0.3), (0.3, 9, 0.3), "dark")], pivot=(-2, 0, 0), rot=(-60, 0, 30), role="sway")])

# ---------------------------------------------------------------------------------------------
# skins, gaits, quirks

for sid, w, tints, aff in [("waxy", 20, ["#ffffff", "#f4ebe3", "#efe9dc", "#e9efe0"], ["element:ice"]),
                           ("mannequin", 14, ["#ffffff", "#f6eee6", "#e8e2da"], ["element:force"]),
                           ("flayed", 10, ["#ffffff", "#f0d8d8"], ["element:blood"]),
                           ("mottled", 16, ["#ffffff", "#e6e6ee", "#eef0e4"], ["element:corrosive", "damage_over_time"]),
                           ("wallpaper", 10, ["#ffffff", "#f3eccf"], ["domain", "element:void"]),
                           ("ashen", 12, ["#ffffff", "#e6e2dc"], ["element:fire", "element:earth"])]:
    part("skin", sid, w, affinity=aff, skin={"material": "skin_" + sid, "tints": tints})

# rf122: biomass, black flesh corded with red sinew, the Metamorph relic's grafts (and now and then a Facsimile's).
part("skin", "biomass", 6, affinity=["element:blood", "element:necrotic", "lifesteal"],
     skin={"material": "skin_biomass", "tints": ["#ffffff", "#f0e0e0", "#e8e8f0"]})

# Drowned and swollen with it: only on a body that breathes water.
part("skin", "waterlogged", 60, shared=True, requires_any=["aquatic"], excludes=["family:fish"], affinity=["element:water"],
     skin={"material": "skin_waterlogged", "tints": ["#ffffff", "#e2ebee", "#dde6dc"]})

part("gait", "stutter", 30, mode="stutter")
part("gait", "glide", 14, mode="glide")
part("gait", "scuttle", 25, mode="scuttle", requires_any=["family:crawler", "family:many"])
part("gait", "limp", 15, mode="limp", requires_any=["family:biped"])
part("gait", "offbeat", 15, mode="offbeat", requires_any=["family:biped", "family:crawler"])
part("gait", "drag", 30, mode="drag", requires_any=["family:dragger"])

part("quirk", "unseen", 14, mode="unseen", excludes=["sea", "winged"])     # (only ground ones freeze under your eyes)
part("quirk", "stare", 20, mode="stare")
part("quirk", "owl", 18, mode="owl", excludes=["hand_head", "sea"])
part("quirk", "mimic", 10, mode="mimic")  # rf557: halved (audit P11 D)
part("quirk", "stalker", 25, mode="stalker", excludes=["sea", "winged"])
part("quirk", "mirror", 10, mode="mirror", excludes=["sea"])

# ---------------------------------------------------------------------------------------------
# Abyss step 5: the Leviathan (core.backrooms.boss.LeviathanBody). An eel plan sixteen to twenty-four links long, each
# link a Sunken torso grown huge, with the building lodged in it. None of these is rolled for any other body (weight 0,
# and they need the "leviathan" tag no other body has).
LEVIATHAN = "leviathan"


def leviathan_link():
    """One link of the Leviathan: a deep tube a little longer than its joints (so a bend shows no gap), banded with
    muscle, a fin ribbon down its back and bony plates over it. Root at the tail end, +Y towards the head."""
    cubes = [slab(5.2, -4.8, 5.4, -0.8, 12.8),
             cube((-0.3, 0, 5.4), (0.3, 12, 7.6), "fin_ray"),
             cube((-4.4, 1.2, 5.3), (4.4, 5.2, 6.3), "bone"), cube((-4.4, 7.0, 5.3), (4.4, 11.0, 6.3), "bone")]
    cubes += [cube((-5.5, y, -4.3), (5.5, y + 1.4, 4.9), "muscle") for y in (2.6, 8.4)]
    bones = [bone("link", cubes, stretch=(1.0, 1.0), role="torso")]
    sockets = {"neck": sock("link", (0, 12, 0.3)), "tail": sock("link", (0, 0, 0.3)), "fluke": sock("link", (0, 12, 0.3)),
               "throat": sock("link", (0, 10.5, 0.3)),
               "pec_l": sock("link", (-5.2, 9.5, -1.2), SIDE_L), "side_l": sock("link", (-5.2, 6, 0.4), SIDE_L),
               "side2_l": sock("link", (-5.2, 2.6, 0.9), SIDE_L),
               "back": sock("link", (0, 8.6, 6.3), BACK_F), "back2": sock("link", (0, 3.2, 6.3), BACK_F),
               "belly": sock("link", (0, 6, -4.8), BELLY_F)}
    for k in ("pec", "side", "side2"):
        sockets[k + "_r"] = mirror_socket(sockets[k + "_l"])
    part("torso", "leviathan_link", 0, sea=True, requires_any=[LEVIATHAN], stats={"health": 6, "armor": 2},
         affinity=["chain", "element:water"], bones=bones, sockets=sockets)


leviathan_link()

EXIT = B("parkade_exit")
# The lure: a lit EXIT sign on a long stalk curled forward over its head. In the dark it is the first thing you see.
# (On the crown or the back: +Y up out of it, -Z towards the head.)
part("fixture", "exit_lure", 0, requires_any=[LEVIATHAN], provides=[LEVIATHAN, "lure", "glowing"], affinity=["pull", "element:radiance"],
     attach=["crown", "back", "nape"],
     bones=[bone("stalk0", [cube((-1.0, 0, -1.0), (1.0, 10, 1.0), "muscle")], rot=(-15, 0, 0), role="cord"),
            bone("stalk1", [cube((-0.8, 0, -0.8), (0.8, 10, 0.8), "muscle")], parent="stalk0", pivot=(0, 10, 0), rot=(-30, 0, 0), role="cord"),
            bone("stalk2", [cube((-0.7, 0, -0.7), (0.7, 8, 0.7), "muscle")], parent="stalk1", pivot=(0, 10, 0), rot=(-40, 0, 0), role="cord"),
            bone("sign", [cube((-0.3, -1.4, -0.3), (0.3, 0, 0.3), "dark", tex=B("abyss_chain")),
                          cube((-4.2, -6.2, -0.7), (4.2, -1.4, 0.7), "dark", tex=B("pipe_metal"),
                               tex_faces={"north": EXIT, "south": EXIT}, fit=["north", "south"], glow=["north", "south"])],
                 parent="stalk2", pivot=(0, 8, 0), rot=(85, 0, 0), role="sway")])

# A lift car lodged in its throat, doors towards its mouth, its lamp still on. (On the throat: +Y towards the head.)
part("fixture", "throat_lift", 0, requires_any=[LEVIATHAN], provides=[LEVIATHAN, "lift"], stats={"armor": 2},
     affinity=["pull", "element:metal"], attach=["throat"],
     bones=[bone("car", [cube((-3.6, -7, -3.4), (3.6, 0, 3.8), "dark", tex=B("riser_lift"),
                              tex_faces={"up": B("elevator_door_leaf")}, fit=["up"]),
                         cube((-1.2, -6.6, 3.8), (1.2, -4.4, 4.2), "dark", tex=B("abyss_lamp"), glow=True)],
                 role="growth")])

# A torn dorsal fin with a hotel chandelier hooked through it, swinging off the side, still lit.
chand = [cube((-0.3, -4, -0.3), (0.3, 0, 0.3), "dark", tex=BRASS), cube((-3.2, -4.6, -3.2), (3.2, -4.0, 3.2), "dark", tex=BRASS)]
for k in range(8):
    a = k * math.pi / 4
    x, z = 2.8 * math.cos(a), 2.8 * math.sin(a)
    chand.append(cube((x - 0.45, -6.2, z - 0.45), (x + 0.45, -4.6, z + 0.45), "glow", tex=B("hotel_crystal_on"), glow=True))
chand.append(cube((-0.8, -7.4, -0.8), (0.8, -4.6, 0.8), "glow", tex=B("hotel_crystal_on"), glow=True))
part("fixture", "fin_chandelier", 0, requires_any=[LEVIATHAN], provides=[LEVIATHAN, "chandelier", "lights"],
     affinity=["flare", "element:radiance"], attach=["back", "back2"],
     bones=[bone("fin", fin_plate([(0, -3.5, 3.5), (4, -2.5, 3.8), (8, -1, 2.6), (10.5, 0.6, 1.4)], mat="skin"), role="dorsal"),
            bone("hook", [cube((-0.5, -0.5, -1.6), (0.5, 0.5, 1.6), "dark", tex=BRASS)], parent="fin", pivot=(0, 7, 0), role="growth"),
            bone("chandelier", chand, parent="hook", pivot=(0.6, 0, 0), rot=(0, 0, 95), role="sway")])

# A filter screen grown into its flank like a gill, its mesh silted, a pipe frame round it.
part("fixture", "screen_gill", 0, requires_any=[LEVIATHAN], provides=[LEVIATHAN, "gilled"], stats={"armor": 1},
     affinity=["drain_stamina", "element:water"], attach=["side_l", "side_r", "side2_l", "side2_r"],
     bones=[bone("screen", [cube((-3.2, -0.4, -4.4), (3.2, 0.5, 4.4), "dark", tex=B("filter_screen")),
                            cube((-3.6, -0.2, -4.8), (-3.2, 0.9, 4.8), "dark", tex=B("pipe_metal")),
                            cube((3.2, -0.2, -4.8), (3.6, 0.9, 4.8), "dark", tex=B("pipe_metal")),
                            cube((-3.2, -0.2, -4.8), (3.2, 0.9, -4.4), "dark", tex=B("pipe_metal")),
                            cube((-3.2, -0.2, 4.4), (3.2, 0.9, 4.8), "dark", tex=B("pipe_metal"))], role="growth")])

# Pipes down its spine in their brackets, the way they ran along the building's ceilings.
pipes = [cube((-2.6, 0.2, -6.5), (-0.9, 1.9, 6.5), "dark", tex=B("pipe_metal")),
         cube((0.9, 0.2, -6.5), (2.6, 1.9, 6.5), "dark", tex=B("pipe_metal"))]
pipes += [cube((-3.2, -0.2, z - 0.45), (3.2, 2.5, z + 0.45), "dark", tex=B("pipe_bracket")) for z in (-4.5, 0, 4.5)]
part("fixture", "spine_pipes", 0, requires_any=[LEVIATHAN], provides=[LEVIATHAN, "pipes"], stats={"armor": 1},
     affinity=["element:metal"], attach=["back", "back2"], bones=[bone("pipes", pipes, role="growth")])

# ---------------------------------------------------------------------------------------------
# the atlas

ATLAS = 512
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
    # rf54: the sea (the atlas grew to 512 for these; everything above sits where it was).
    "skin_shark_hide": (0, 256, 64, 64), "skin_scaled": (64, 256, 64, 64), "skin_tiger": (128, 256, 64, 64),
    "skin_spotted": (192, 256, 64, 64), "skin_abyss": (256, 256, 64, 64), "skin_pallid": (320, 256, 64, 64),
    "skin_drowned_flesh": (384, 256, 64, 64), "fish_belly": (448, 256, 32, 32), "fin_ray": (448, 288, 32, 32),
    "glow": (480, 256, 16, 16), "eye_fish": (480, 272, 16, 16), "fang": (480, 288, 32, 8),
    # rf55: hides that have been through something.
    "skin_torn_hide": (0, 320, 64, 64), "skin_patchwork": (64, 320, 64, 64),
    # rf122: the Metamorph relic's biomass.
    "skin_biomass": (128, 320, 64, 64),
}
# Materials drawn from somewhere other than the atlas (a player's skin), by the renderer.
SPECIAL = ("player_head", "player_hat")
# Materials that are a pattern (sampled a window at a time, like skin) rather than a picture fitted to a face.
TILED = {"skin_waxy", "skin_mannequin", "skin_flayed", "skin_mottled", "skin_wallpaper", "skin_ashen", "bone", "dark", "gum",
         "cloth", "muscle", "teeth", "skin_waterlogged", "membrane", "pustule",
         "skin_shark_hide", "skin_scaled", "skin_tiger", "skin_spotted", "skin_abyss", "skin_pallid", "skin_drowned_flesh",
         "fish_belly", "fin_ray", "glow", "fang", "skin_torn_hide", "skin_patchwork", "skin_biomass"}
# The Bloomed's skins, clothes and fungus (tools/gen_infected.py, free area x 256-512, y 0-256).
import gen_infected  # noqa: E402
REGIONS.update(gen_infected.REGIONS)
TILED |= gen_infected.TILED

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

    # rf54: the sea. (Own streams again.)
    s1, s2, s3 = noise_grid(64, 64, 7, 21), noise_grid(64, 64, 2, 22), noise_grid(64, 64, 14, 23)
    sr = random.Random(5454)

    def shark_hide(x, y):
        # Grey, rough as sandpaper (fine speckle), darker and blotched in patches, old pale scars.
        c = blend((150, 158, 166), (120, 128, 138), s1(x, y))
        c = blend(c, (96, 102, 112), (s2(x * 2, y * 2) > 0.62) * 0.35)
        if s3(x, y) > 0.74:
            c = blend(c, (84, 90, 100), 0.4)
        if abs(s1(x * 1.6, y * 0.4) - 0.5) < 0.02:
            c = blend(c, (210, 212, 214), 0.6)       # a scar
        return c + (255,)

    def scaled(x, y):
        # Overlapping scales: rows of arcs, each scale lighter at its edge, a sheen across them.
        row_, col = y // 4, (x + (y // 4 % 2) * 2) // 4
        u, v = (x + (y // 4 % 2) * 2) % 4, y % 4
        c = blend((206, 210, 214), (170, 176, 184), s1(x, y))
        if (u - 1.5) ** 2 + (v - 3.5) ** 2 > 5:
            c = blend(c, (118, 122, 132), 0.55)      # the edge of the scale under it
        if v == 0:
            c = blend(c, (236, 238, 240), 0.4)
        c = blend(c, (240, 244, 250), max(0, math.sin((x + y) * 0.12) - 0.6) * 0.8)
        return c + (255,)

    def tiger(x, y):
        c = blend((204, 196, 176), (182, 172, 150), s1(x, y))
        band = math.sin(x * 0.42 + s3(x, y) * 5.5 + math.sin(y * 0.2) * 1.5)
        if band > 0.62:
            c = blend(c, (70, 62, 52), min(1, (band - 0.62) * 4))   # stripes
        return c + (255,)

    def spotted(x, y):
        c = blend((106, 116, 140), (86, 96, 120), s1(x, y))
        cx, cy = (x // 8) * 8 + 4 + int(s2(x // 8 * 8, y // 8 * 8) * 3) - 1, (y // 8) * 8 + 4
        d = math.hypot(x - cx, y - cy)
        if d < 1.6 + s3(x, y):
            c = blend(c, (232, 236, 240), 0.9)        # pale spots in a loose grid
        if (x + y) % 16 == 0 and s2(x, y) > 0.5:
            c = blend(c, (200, 206, 218), 0.35)
        return c + (255,)

    def abyss(x, y):
        c = blend((34, 30, 44), (20, 18, 28), s1(x, y))
        if s3(x, y) > 0.7:
            c = blend(c, (58, 44, 70), 0.6)
        if sr.random() < 0.012:
            c = (170, 230, 240)                        # a glint of light in the skin
        return c + (255,)

    def pallid(x, y):
        c = blend((236, 214, 214), (222, 196, 200), s1(x, y))
        v = abs(s3(x * 1.8, y * 1.8) - 0.5)
        if v < 0.03:
            c = (170, 70, 96)                          # veins through skin you can almost see through
        elif v < 0.06:
            c = blend(c, (196, 120, 140), 0.5)
        if s2(x, y) > 0.82:
            c = blend(c, (250, 240, 236), 0.6)
        return c + (255,)

    def drowned_flesh(x, y):
        # A person's skin, grey-green from the water, wrinkled, stitched across in places.
        c = blend((196, 190, 168), (168, 172, 150), s1(x, y))
        c = blend(c, (140, 150, 130), (math.sin(y * 0.9 + s3(x, y) * 6) * 0.5 + 0.5) * 0.25)
        if y % 21 == 10 and x % 3 != 0:
            c = (70, 50, 46)                            # stitches
        if s2(x, y) > 0.85:
            c = blend(c, (120, 90, 92), 0.4)
        return c + (255,)

    for name, fn in [("skin_shark_hide", shark_hide), ("skin_scaled", scaled), ("skin_tiger", tiger), ("skin_spotted", spotted),
                     ("skin_abyss", abyss), ("skin_pallid", pallid), ("skin_drowned_flesh", drowned_flesh)]:
        fill(img, REGIONS[name], fn)

    def torn_hide(x, y):
        # A shark's grey hide torn and healed over and torn again: raw patches, ragged pale scar
        # tissue round them, crude stitches across the worst.
        c = shark_hide(x, y)[:3]
        k = s3(x * 1.2 + 9, y * 1.2 + 4)
        if k > 0.68:
            c = blend((150, 34, 38), (196, 70, 64), math.sin(x * 1.1 + s1(x, y) * 5) * 0.5 + 0.5)   # raw meat
        elif k > 0.62:
            c = blend((226, 196, 190), (200, 150, 150), s2(x * 2, y * 2))                          # scar tissue
        if (x + 2 * y) % 23 == 0 and k > 0.55:
            c = (40, 30, 28)                                                                       # stitches
        return c + (255,)

    def patchwork(x, y):
        # Scales and a person's skin in patches, sewn together along the seams.
        cell = (int(s3(x * 0.9 + 30, y * 0.9) * 3) + (x // 21) + (y // 17)) % 3
        if cell == 0:
            c = scaled(x, y)[:3]
        elif cell == 1:
            c = drowned_flesh(x, y)[:3]
        else:
            c = blend(pallid(x, y)[:3], (204, 170, 160), 0.3)
        edge = abs(s3(x * 0.9 + 30, y * 0.9) * 3 % 1 - 0.5) > 0.46 or x % 21 == 0 or y % 17 == 0
        if edge:
            c = (66, 44, 40) if (x + y) % 2 == 0 else blend(c, (120, 70, 66), 0.5)                # the seams
        return c + (255,)

    fill(img, REGIONS["skin_torn_hide"], torn_hide)
    fill(img, REGIONS["skin_patchwork"], patchwork)

    def biomass(x, y):
        # Black, wet flesh corded with red sinew running every which way, glossy where it catches the light.
        c = blend((22, 14, 16), (44, 22, 26), s2(x * 2, y * 2))
        cord = min(abs(math.sin(x * 0.42 + s3(x, y + 11) * 6 + y * 0.12)),
                   abs(math.sin(y * 0.3 + s3(x + 17, y) * 5 - x * 0.08)) + 0.12)
        if cord < 0.22:
            c = blend((190, 34, 36), (118, 14, 20), cord / 0.22)              # sinew
        elif cord < 0.38:
            c = blend(c, (78, 12, 18), 0.65)                                   # its sheath
        k = s1(x * 1.6 + 5, y * 1.6 + 3)
        if k > 0.82:
            c = blend(c, (150, 120, 128), (k - 0.82) * 3)                       # a wet sheen
        if (x * 7 + y * 13) % 41 == 0:
            c = (8, 4, 6)                                                      # a pore
        return c + (255,)
    fill(img, REGIONS["skin_biomass"], biomass)

    fill(img, REGIONS["fish_belly"], lambda x, y: blend((232, 230, 222), (214, 212, 204), s1(x * 2, y * 2)) + (255,))

    def fin_ray(x, y):
        c = blend((176, 168, 160), (150, 140, 134), s1(x * 2, y * 2))
        if x % 4 == 0:
            c = blend(c, (226, 218, 200), 0.7)          # the rays
        return c + (255,)
    fill(img, REGIONS["fin_ray"], fin_ray)
    fill(img, REGIONS["glow"], lambda x, y: blend((214, 255, 246), (150, 240, 222), s2(x * 3, y * 3) + math.hypot(x - 7.5, y - 7.5) / 20) + (255,))

    def eye_fish(x, y):
        d = math.hypot(x - 7.5, y - 7.5)
        if d < 4.6:
            c = (8, 8, 12) if (x - 5.5) ** 2 + (y - 5.5) ** 2 > 2 else (210, 220, 220)   # flat black, a glint
            return c + (255,)
        if d < 6.2:
            return blend((150, 150, 120), (110, 110, 90), s2(x * 4, y * 4)) + (255,)
        return (70, 70, 70, 255)
    fill(img, REGIONS["eye_fish"], eye_fish)

    def fang(x, y):
        if x % 4 == 0:
            return (96, 84, 70, 255)
        return blend((250, 246, 230), (220, 210, 180), y / 8 + s2(x * 3, y * 3) * 0.3) + (255,)
    fill(img, REGIONS["fang"], fang)
    gen_infected.paint(img)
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
    # (Abyss step 3's sea-form parts, bell/crab, are hand-written JSON beside these: after a run, git checkout the
    # facsimile data folder's deletions to keep them.)
    if os.path.isdir(DATA):
        shutil.rmtree(DATA)
    for slot, pid, p in PARTS:
        d = os.path.join(DATA, slot)
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, pid + ".json"), "w", newline="\n") as f:
            tidy_part(p)
            json.dump(p, f, indent=1)
            f.write("\n")
    os.makedirs(os.path.dirname(TEXTURE), exist_ok=True)
    gen_infected.write_parts()
    paint_atlas().save(TEXTURE)
    write_atlas_java()
    print(f"{len(PARTS)} parts, atlas {TEXTURE}")


if __name__ == "__main__":
    main()
