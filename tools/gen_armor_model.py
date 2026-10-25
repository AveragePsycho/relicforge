#!/usr/bin/env python3
"""The worn artifact armour as real 3D models, one style per armour class. Run from anywhere:
python3 tools/gen_armor_model.py

Each style below is a set of cuboids per slot (children of the vanilla armour parts) with a material
each, and a paint function per slot for the shell and the details. Together they generate:
- src/main/java/com/jams/relicforge/client/armor/ArtifactArmorMesh.java, the LayerDefinition per style
  and slot: vanilla's HumanoidArmorModel shell (1.0 outer deformation, 0.5 for the legs slot) plus the
  style's pieces, which follow the pose and part visibility Forge copies from the original model;
- textures/models/armor/artifact_<slot>_<style>.png, greyscale bases (the game multiplies them by the
  material colour, the dyeable-leather path), vanilla UVs where vanilla has them, the pieces' UVs packed
  into the free space (64x64, or 128x128 when a slot's pieces need the room);
- textures/models/armor/artifact_<slot>_<style>_overlay_<rarity>.png: the rank trim as a muted inlay of
  the rank colour (RelicItem.color(rarity)), more of it at higher ranks, plus the details that keep their
  own colour whatever the material (leather straps, brass buckles, fur, horn, and the heraldic tabard,
  sash or plume dyed in the rank's colour);
- ..._glow_<rarity>.png (Uncommon up): the trim's glow, drawn additively and full-bright over the worn
  armour by client.armor.ArtifactArmorGlowLayer, brighter each rank, with a halo from Fabled
  (armor_kit.GLOW, HALO); ..._lit_<rarity>.png: the trim with its glow baked in, for the item models;
- models/item/artifact_<helmet|chestplate|leggings|boots>_<style>_<rarity>.json: the item models, the
  worn pieces themselves (armor_kit.item_model), picked by the armor_class and rank item properties
  from the item's own model; assets/minecraft/atlases/blocks.json stitches their textures;
- tools/preview/armor_worn.png, an offline render of every style worn (z-buffered orthographic).

The styles, light to heavy, each with its own silhouette:
- cloth: a pointed hood with a falling tail, a robe with a cowl, bell sleeves, a sash and a skirt to
  the knee; baggy trousers; slippers with curled toes;
- leather: a cap with ear flaps and a feather, a jerkin with a fur collar, shoulder pads, a bandolier,
  a belt with a pouch and a knife; breeches with thigh straps and pouches; cuffed boots;
- chain: a conical nasal helm over a mail coif, mail under a tabard in the rank's colour, a belted
  mail skirt; chausses with knee cops; shoes with spurs;
- scale: a lamellar helm with a tassel and layered neck lames, a scale coat with a brass breast mirror, stepped shoulder
  lames, a rank-coloured sash and split skirt flaps; scale leggings; boots with shin plates;
- plate: a knight's helm with a pointed visor, bevor and plume, a ridged breastplate with faulds,
  stepped pauldrons, couters and vambraces; tassets and knee cops; sabatons;
- heavy: a horned, crowned great helm with a cross slit, a gorget and boss, huge spiked three-tier
  pauldrons, wide faulds and gauntlet flares; double tassets; big sabatons with greaves and spurs.

Checks (asserted, per style): every piece's UV footprint lies inside its texture, clear of all vanilla
UVs and of every other piece in its slot; every piece overlaps its parent's shell or a sibling (nothing
floats) and stays within 2.75 px of the shell; no piece's face is coplanar and overlapping with any
other face of the style's worn set (no z-fighting). Deterministic.
"""
import os, sys
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)
from armor_kit import (Cube, sym, Painter, rects, shell_rects, pack, check_uv, check_attach, check_zfight,
                       java, render, IDLE, WALK, HERE, ARMOR, SIDES, FACES, STRAP, BRASS, STEEL, shade, RARITIES, MOD,
                       item_model)  # noqa: E402

PREVIEW = f'{HERE}/preview/armor_worn.png'
BONE = (226, 212, 178)
QUILL = (236, 230, 214)
SOLE = (62, 44, 30)

def face_open(f, i, j):
    """The face left bare by a hood or coif: the front, below the brow, inside the cheeks."""
    return f == 'north' and 2 <= j <= 6 and 1 <= i <= 6

def open_below(row):
    return lambda f, i, j: f == 'north' and j >= row and 1 <= i <= 6

# Small painting helpers: P is the Painter, R a face-rect dict (armor_kit.rects / shell_rects).

def edge(P, R, faces, side, k=0, every=1, kind='trim', inset=0):
    """Rank trim along one side of each face: 'top', 'bottom', 'left' or 'right'."""
    for f in faces:
        r = R[f]
        if side in ('top', 'bottom'):
            j = inset if side == 'top' else r[3] - 1 - inset
            for i in range(0, r[2], every): P.trim(r, i, j, k, kind)
        else:
            i = inset if side == 'left' else r[2] - 1 - inset
            for j in range(0, r[3], every): P.trim(r, i, j, k, kind)

def rivets(P, r, pts, v=236):
    for i, j in pts:
        if 0 <= i < r[2] and 0 <= j < r[3]: P.grey(r[0] + i, r[1] + j, v)

def row(P, r, j, dv):
    for i in range(r[2]): P.shade(r, i, j, dv)

def strap_row(P, R, faces, j, col=STRAP):
    for f in faces:
        r = R[f]
        for i in range(r[2]): P.paint(r, i, j, shade(col, 1.0 + (0.12 if i % 2 == 0 else 0)))

# ==================================================================================================
# cloth: a mage's hood and robe
# ==================================================================================================

CLOTH = {
    'head': ('Cloth hood: a point falling back to a tail, a brim over the brow, drapes past the cheeks.', [
        Cube('peak', 'head', (-3.5, -10.5, -2.5), (7, 2, 7), mat='cloth', note='the hood rising to a point'),
        Cube('tip', 'head', (-2, -10.25, 3), (4, 3, 3), mat='cloth', note='the point, falling back'),
        Cube('tail', 'head', (-1, -8, 5.25), (2, 4, 2), mat='cloth', note='its tail'),
        Cube('brim', 'head', (-5, -9.6, -5.6), (10, 2, 2), (0.3, 0, 0), mat='cloth', note='the hood\'s edge over the brow'),
        *sym('drape', 'head', (-5.6, -7.5, -5.6), (1, 9, 4), mat='cloth', note='the hood falling past the cheek'),
    ]),
    'chest': ('Cloth robe: a cowl and shoulder mantles, bell sleeves, a sash with a knot and tail, a skirt to the knee.', [
        Cube('cowl', 'body', (-4.5, -1.6, -3.5), (9, 3, 7), (0.25, 0, 0), mat='cloth', note='the cowl round the neck'),
        *sym('mantle', 'right_arm', (-4.5, -3.75, -3.5), (6, 3, 7), (0, 0, 0.1), mat='cloth', note='the mantle over the shoulder'),
        *sym('sleeve', 'right_arm', (-4.6, 4.8, -3.5), (6, 4, 7), mat='cloth', note='the sleeve widening'),
        *sym('cuff', 'right_arm', (-5.3, 8.75, -4.1), (7, 3, 8), mat='cloth', note='the bell of the sleeve'),
        Cube('sash', 'body', (-5, 8, -3), (10, 2, 6), (0.35, 0, 0.45), mat='rank', note='the sash'),
        Cube('knot', 'body', (1, 7.5, -4.2), (2, 3, 1), mat='rank', note='its knot'),
        Cube('tail', 'body', (1.5, 10.3, -4.1), (1, 6, 1), mat='rank', note='its tail'),
        Cube('skirt_front', 'body', (-4.5, 12, -3.6), (9, 7, 1), mat='cloth', note='the robe\'s skirt, front'),
        Cube('skirt_back', 'body', (-4.5, 12, 2.6), (9, 7, 1), mat='cloth', note='the robe\'s skirt, back'),
        *sym('skirt_side', 'body', (-5.1, 12.2, -2.5), (1, 6, 5), (0, 0, 0.2), mat='cloth', note='the robe\'s skirt, side'),
    ]),
    'legs': ('Cloth trousers: a sash with a knot, baggy legs gathered at the ankle.', [
        Cube('sash', 'body', (-4.5, 9, -2.5), (9, 2, 5), (0.3, 0, 0.3), mat='rank', note='the sash'),
        Cube('knot', 'body', (-2.8, 8.5, -3.6), (2, 3, 1), mat='rank', note='its knot'),
        Cube('tail', 'body', (-2.3, 11.3, -3.3), (1, 4, 1), mat='rank', note='its tail'),
        *sym('puff', 'right_leg', (-2.5, 3, -2.5), (4, 5, 5), (0.3, 0, 0.3), mat='cloth', note='the baggy leg'),
        *sym('cuff', 'right_leg', (-2.5, 9, -2.5), (4, 2, 5), (0.2, 0, 0.2), mat='cloth', note='gathered at the ankle'),
    ]),
    'feet': ('Cloth slippers: curled toes and an ankle wrap.', [
        *sym('toe', 'right_leg', (-1.5, 10.6, -4.5), (3, 2, 2), mat='cloth', note='the toe'),
        *sym('curl', 'right_leg', (-1, 9.4, -5.3), (2, 2, 1), mat='cloth', note='curling up'),
        *sym('wrap', 'right_leg', (-2.6, 8.5, -2.5), (4, 1, 5), (0.4, 0, 0.5), mat='cloth', note='the ankle wrap'),
    ]),
}

def cloth_head(P, C):
    P.shell('head', 'cloth', faces=SIDES + ('top',), skip=face_open)
    H = shell_rects('head'); N = H['north']
    for i in range(1, 7): P.trim(N, i, 1, 0)                                # the hem over the brow
    for j in range(2, 8): P.shade(N, 0, j, -46); P.shade(N, 7, j, -46)      # shadow inside the hood
    for i in range(1, 7): P.shade(N, i, 7, -34)
    for j in range(8): P.shade(H['south'], 3, j, -14); P.shade(H['south'], 4, j, 10)   # the seam down the back
    P.gem(N, 3, 0, 3, big=False); P.gem(N, 4, 0, 4)                         # a circlet stone
    for f in ('west', 'east', 'south'): P.hline(H[f], 6, lambda r, i, j: P.trim(r, i, j, 3), every=2)
    R = rects(C['brim']); edge(P, R, ['north'], 'bottom', 1)
    R = rects(C['right_drape']); edge(P, R, ['west', 'north', 'south'], 'bottom', 2)
    R = rects(C['tail']); edge(P, R, SIDES, 'bottom', 2); P.gem(R['bottom'], 0, 0, 4, big=True)

def cloth_chest(P, C):
    P.shell('body', 'cloth'); P.shell('arm', 'cloth')
    B = shell_rects('body')
    for j in range(1, 12): P.shade(B['north'], 3, j, -16); P.shade(B['north'], 4, j, -8)   # the front opening
    for j in (2, 4, 6): P.trim(B['north'], 3, j, 2)                                   # its clasps
    R = rects(C['cowl']); edge(P, R, SIDES, 'bottom', 2)
    R = rects(C['right_mantle']); edge(P, R, SIDES, 'bottom', 1)
    R = rects(C['right_cuff']); edge(P, R, SIDES, 'bottom', 0); edge(P, R, SIDES, 'bottom', 3, every=2, inset=1)
    R = rects(C['tail']); edge(P, R, SIDES, 'bottom', 0, kind='gem_lo'); P.gem(R['north'], 0, 5, 4)
    for side in ('skirt_front', 'skirt_back'):
        R = rects(C[side]); F = R['north' if side == 'skirt_front' else 'south']
        edge(P, R, ['north', 'south'], 'bottom', 0)
        edge(P, {'f': F}, ['f'], 'left', 2); edge(P, {'f': F}, ['f'], 'right', 2)
        P.trim(F, 4, 2, 3, 'gem'); P.trim(F, 3, 3, 3); P.trim(F, 5, 3, 3); P.trim(F, 4, 4, 3)   # an embroidered star
        P.gem(F, 4, 3, 4)
    R = rects(C['right_skirt_side']); edge(P, R, ['west', 'north', 'south'], 'bottom', 0)

def cloth_legs(P, C):
    P.shell('body', 'cloth', faces=SIDES, rows=(8, 12)); P.shell('leg', 'cloth', faces=SIDES)
    R = rects(C['right_puff'])
    for f in ('north', 'south'): P.vline(R[f], 2, lambda r, i, j: P.trim(r, i, j, 3), every=2)
    R = rects(C['right_cuff']); edge(P, R, SIDES, 'top', 1); edge(P, R, SIDES, 'bottom', 4, every=2)
    R = rects(C['tail']); P.gem(R['north'], 0, 3, 3)

def cloth_feet(P, C):
    P.shell('leg', 'cloth', faces=SIDES + ('bottom',), rows=(9, 12))
    L = shell_rects('leg')
    for f in SIDES: row(P, L[f], 11, -24)
    R = rects(C['right_wrap']); edge(P, R, SIDES, 'top', 0, every=2)
    R = rects(C['right_curl']); P.gem(R['north'], 0, 0, 2); P.gem(R['top'], 1, 0, 4)

# ==================================================================================================
# leather: a ranger's cap and jerkin
# ==================================================================================================

LEATHER = {
    'head': ('Leather cap: a brim, a seam over the crown, ear flaps, a feather in the band.', [
        Cube('brim', 'head', (-4.5, -6.4, -6.6), (9, 1, 2), mat='hide', note='the brim'),
        Cube('seam', 'head', (-0.5, -9.5, -5.2), (1, 1, 10), mat='hide', note='the seam over the crown'),
        *sym('flap', 'head', (-5.7, -6, -2.5), (1, 6, 4), mat='hide', note='the ear flap'),
        Cube('quill', 'head', (4.6, -8.5, 1), (1, 3, 1), mat='hide', note='the quill in the band'),
        Cube('feather', 'head', (4.8, -11.2, 1.6), (1, 4, 2), mat='rank', note='the feather'),
        Cube('feather_tip', 'head', (4.9, -11.7, 3.4), (1, 2, 2), mat='rank', note='its tip, swept back'),
    ]),
    'chest': ('Leather jerkin: a fur collar, layered shoulder pads, a belt with a buckle, a pouch and a knife, bracers.', [
        Cube('collar', 'body', (-5, -0.2, -3.5), (10, 3, 7), (0.3, 0, 0.2), mat='fur', note='the fur collar'),
        *sym('pad', 'right_arm', (-4.6, -3.5, -3.5), (5, 3, 7), mat='hide', note='the shoulder pad'),
        *sym('pad_lower', 'right_arm', (-4.9, -1, -3), (2, 3, 6), (0, 0, 0.25), mat='hide', note='a second pad below it'),
        Cube('belt', 'body', (-5, 9.5, -3), (10, 2, 6), (0.35, 0, 0.35), mat='strap', note='the belt'),
        Cube('buckle', 'body', (-1.5, 9.25, -3.7), (3, 2, 1), mat='metal', note='its buckle'),
        Cube('pouch', 'body', (2, 10.5, -4.2), (2, 3, 1), mat='hide', note='a pouch on the belt'),
        Cube('sheath', 'body', (-5.7, 9.3, -1.5), (1, 7, 2), mat='hide', note='a knife at the hip'),
        *sym('bracer', 'right_arm', (-4, 6, -3), (6, 4, 6), (0.35, 0, 0.4), mat='hide', note='the laced bracer'),
    ]),
    'legs': ('Leather breeches: a belt, thigh straps with pouches, knee patches.', [
        Cube('belt', 'body', (-4.5, 9, -2.5), (9, 2, 5), (0.3, 0, 0.3), mat='strap', note='the belt'),
        *sym('strap', 'right_leg', (-2.5, 1.5, -2.5), (4, 1, 5), (0.15, 0, 0.15), mat='strap', note='the thigh strap'),
        *sym('pouch', 'right_leg', (-3.3, 1.2, -1.6), (1, 3, 3), mat='hide', note='a pouch on it'),
        *sym('knee', 'right_leg', (-1.5, 4.5, -3), (3, 3, 1), mat='hide', note='the knee patch'),
    ]),
    'feet': ('Leather boots: folded-over cuffs, laced fronts, round toes.', [
        *sym('cuff', 'right_leg', (-3, 6.5, -3), (4, 2, 6), (0.2, 0, 0.2), mat='hide', note='the folded cuff'),
        *sym('toe', 'right_leg', (-1.5, 10.4, -3.8), (3, 2, 1), mat='hide', note='the toe'),
    ]),
}

def leather_head(P, C):
    P.shell('head', 'hide', faces=SIDES, rows=(0, 4)); P.shell('head', 'hide', faces=('top',))
    H = shell_rects('head')
    strap_row(P, H, SIDES, 3)                                                  # the band
    P.paint(H['west'], 3, 3, BRASS); P.paint(H['west'], 4, 3, shade(BRASS, 0.7))     # the band's buckle
    for j in range(8): P.shade(H['top'], 3, j, -18)
    R = rects(C['brim']); edge(P, R, ['north'], 'bottom', 1)
    R = rects(C['right_flap']); edge(P, R, ['west', 'north', 'south'], 'bottom', 2)
    R = rects(C['quill'])
    for f in FACES: P.fill(R[f], 'metal', f, col=QUILL)
    R = rects(C['feather'])
    for f in ('west', 'east'): P.vline(R[f], 0, lambda r, i, j: P.trim(r, i, j, 0, 'dim'))   # the vane's spine
    R = rects(C['feather_tip']); P.gem(R['west'], 1, 0, 4); P.gem(R['east'], 0, 0, 4)

def leather_chest(P, C):
    P.shell('body', 'hide', stitch=True); P.shell('arm', 'hide', faces=SIDES, rows=(0, 7)); P.shell('arm', 'hide', faces=('top',))
    B = shell_rects('body'); N, S = B['north'], B['south']
    for j in range(1, 9): P.shade(N, 3, j, -30); P.shade(N, 4, j, -30)       # the laced front
    for j in (2, 4, 6): P.trim(N, 3, j, 1); P.trim(N, 4, j + 1, 1)
    for r in (N, S):                                                          # the bandolier, shoulder to hip
        for j in range(0, 9):
            i = 7 - (j * 7) // 8 if r is N else (j * 7) // 8
            for di in (0, 1):
                if 0 <= i + di < 8: P.paint(r, i + di, j, shade(STRAP, 1.15 if di == 0 else 0.85))
    P.paint(N, 5, 2, BRASS); P.gem(N, 2, 6, 3)
    A = shell_rects('arm')
    for f in SIDES: P.hline(A[f], 6, lambda r, i, j: P.trim(r, i, j, 2))
    R = rects(C['right_pad']); edge(P, R, ['west', 'north', 'south'], 'bottom', 2); P.gem(R['top'], 2, 3, 3)
    R = rects(C['right_pad_lower']); edge(P, R, ['west'], 'bottom', 3)
    R = rects(C['buckle']); P.fill(R['north'], 'metal', 'north', col=BRASS)
    for j in (0, 1): P.paint(R['north'], 0 if j else 1, j, shade(BRASS, 0.6))
    R = rects(C['pouch']); row(P, R['north'], 0, -20); P.gem(R['north'], 0, 1, 2); P.gem(R['north'], 1, 1, 2)
    R = rects(C['sheath'])
    for f in SIDES: P.paint(R[f], 0, R[f][3] - 1, STEEL); P.paint(R[f], R[f][2] - 1, R[f][3] - 1, STEEL)
    for f in ('top',): P.fill(R[f], 'metal', f, col=BONE)                   # the knife's grip
    R = rects(C['right_bracer'])
    for j in range(R['west'][3]): P.shade(R['west'], 3, j, -36)
    for j in (0, 2): P.trim(R['west'], 2, j, 1); P.trim(R['west'], 4, j + 1, 1)
    edge(P, R, SIDES, 'bottom', 0)

def leather_legs(P, C):
    P.shell('body', 'hide', faces=SIDES, rows=(8, 12)); P.shell('leg', 'hide', faces=SIDES, rows=(0, 11))
    L = shell_rects('leg')
    for f in SIDES: P.hline(L[f], 10, lambda r, i, j: P.trim(r, i, j, 2))
    N = shell_rects('body')['north']                                          # the laced fly: lit from Uncommon
    for j in (8, 10): P.trim(N, 3, j, 1); P.trim(N, 4, j + 1, 1)
    R = rects(C['right_pouch']); row(P, R['west'], 0, -20); P.gem(R['west'], 1, 1, 3)
    R = rects(C['right_knee']); P.fill(R['north'], 'hide', 'north', stitch=True, base=160)
    P.gem(R['north'], 1, 1, 3)

def leather_feet(P, C):
    P.shell('leg', 'hide', faces=SIDES + ('bottom',), rows=(6, 12))
    L = shell_rects('leg')
    for f in SIDES: strap_row(P, L, [f], 11, SOLE)
    for j in (7, 8, 9): P.shade(L['north'], 1, j, -30); P.shade(L['north'], 2, j, -30)   # laces
    P.trim(L['north'], 1, 8, 1); P.trim(L['north'], 2, 7, 1); P.trim(L['north'], 2, 9, 1)
    R = rects(C['right_cuff']); P.cube(C['right_cuff'], base=192, faces=('top',))
    edge(P, R, SIDES, 'bottom', 0); P.gem(R['west'], 2, 0, 4); P.gem(R['north'], 2, 0, 3)
    R = rects(C['right_toe']); strap_row(P, R, ['north', 'west', 'east'], 1, SOLE)

# ==================================================================================================
# chain: a man-at-arms in mail under a tabard
# ==================================================================================================

CHAIN = {
    'head': ('Mail coif under a conical nasal helm: a rim, a stepped dome and spike, a mail curtain round the neck.', [
        Cube('rim', 'head', (-5, -8.2, -5), (10, 1, 10), (0.35, 0, 0.35), mat='plate', note='the helm\'s rim'),
        Cube('dome', 'head', (-4.5, -9.6, -4.5), (9, 1, 9), mat='plate', note='the dome'),
        Cube('dome2', 'head', (-3, -10.4, -3), (6, 1, 6), mat='plate', note='narrowing'),
        Cube('spike', 'head', (-1, -11.2, -1), (2, 1, 2), mat='plate', note='to a point'),
        Cube('nasal', 'head', (-0.5, -7.6, -5.8), (1, 4, 1), mat='plate', note='the nasal'),
        Cube('aventail', 'head', (-5, -4, 4.6), (10, 6, 1), (0.3, 0, 0), mat='mail', note='the mail curtain at the back'),
        *sym('camail', 'head', (-5.6, -4.5, -3.2), (1, 6, 8), mat='mail', note='the mail curtain at the side'),
    ]),
    'chest': ('Mail shirt under a tabard in the rank\'s colour: a mail collar, a belt, a mail skirt, small spaulders.', [
        Cube('collar', 'body', (-4, -1.7, -3.5), (8, 2, 7), mat='mail', note='the mail collar'),
        Cube('tabard', 'body', (-3.5, -0.5, -3.6), (7, 17, 1), mat='rank', note='the tabard, front'),
        Cube('tabard_back', 'body', (-3.5, -0.5, 2.6), (7, 17, 1), mat='rank', note='the tabard, back'),
        Cube('belt', 'body', (-5, 10.4, -3), (10, 2, 6), (0.4, 0, 0.75), mat='strap', note='the belt over it'),
        Cube('buckle', 'body', (-1, 10.25, -4.05), (2, 2, 1), mat='metal', note='its buckle'),
        Cube('skirt', 'body', (-4.5, 12.1, -3), (9, 4, 6), (0.35, 0, 0.35), mat='mail', note='the mail skirt'),
        *sym('spaulder', 'right_arm', (-4.5, -3.4, -3), (4, 2, 6), (0, 0, 0.25), mat='plate', note='the small spaulder'),
        *sym('hem', 'right_arm', (-4, 6, -3), (6, 2, 6), (0.3, 0, 0.3), mat='mail', note='the sleeve\'s flared hem'),
    ]),
    'legs': ('Mail chausses: a belt, garters below the knee, knee cops with side wings.', [
        Cube('belt', 'body', (-4.5, 9, -2.5), (9, 2, 5), (0.3, 0, 0.3), mat='strap', note='the belt'),
        *sym('garter', 'right_leg', (-2.5, 7.5, -2.5), (4, 1, 5), (0.15, 0, 0.15), mat='strap', note='the garter'),
        *sym('knee', 'right_leg', (-1.5, 4, -3.1), (3, 3, 1), mat='plate', note='the knee cop'),
        *sym('knee_wing', 'right_leg', (-3, 4.5, -2.5), (1, 2, 2), mat='plate', note='its wing'),
    ]),
    'feet': ('Mail over leather shoes: an ankle strap, toe caps, spurs.', [
        *sym('strap', 'right_leg', (-2.6, 9, -2.5), (4, 1, 5), (0.4, 0, 0.5), mat='strap', note='the ankle strap'),
        *sym('toe', 'right_leg', (-1.5, 10.5, -3.8), (3, 2, 1), mat='plate', note='the toe cap'),
        *sym('spur', 'right_leg', (-0.5, 10.2, 2.6), (1, 1, 2), mat='metal', note='the spur'),
        *sym('rowel', 'right_leg', (-0.5, 9.7, 4.4), (1, 2, 1), (0.15, 0, 0), mat='metal', note='its rowel'),
    ]),
}

def chain_head(P, C):
    P.shell('head', 'mail', faces=SIDES + ('top',), skip=face_open)
    H = shell_rects('head')
    P.hline(H['north'], 7, lambda r, i, j: P.trim(r, i, j, 2), every=2)
    R = rects(C['rim']); edge(P, R, SIDES, 'bottom', 1); P.gem(R['north'], 4, 0, 3); P.gem(R['north'], 5, 0, 3)
    P.gem(R['west'], 4, 0, 4); P.gem(R['east'], 5, 0, 4)
    R = rects(C['dome']); rivets(P, R['north'], [(1, 0), (4, 0), (7, 0)])
    R = rects(C['spike']); P.gem(R['top'], 0, 0, 4, big=True)
    R = rects(C['nasal']); P.trim(R['north'], 0, 3, 2)
    for c in ('aventail', 'right_camail'):
        R = rects(C[c]); edge(P, R, SIDES, 'bottom', 0, every=2)

def chain_chest(P, C):
    P.shell('body', 'mail'); P.shell('arm', 'mail', faces=SIDES, rows=(0, 9)); P.shell('arm', 'mail', faces=('top',))
    for c in ('tabard', 'tabard_back'):
        R = rects(C[c]); F = R['north' if c == 'tabard' else 'south']
        for j in range(2, 10): P.trim(F, 3, j, 0, 'dim')                         # the cross
        for i in range(1, 6): P.trim(F, i, 4, 0, 'dim')
        edge(P, {'f': F}, ['f'], 'bottom', 0, kind='dim')
        P.gem(F, 3, 4, 3)
        for i in range(0, 7, 2): P.trim(F, i, F[3] - 2, 4, 'gem')
    R = rects(C['buckle']); P.fill(R['north'], 'metal', 'north', col=BRASS); P.paint(R['north'], 0, 1, shade(BRASS, 0.6))
    R = rects(C['skirt']); edge(P, R, SIDES, 'bottom', 1, every=2)
    R = rects(C['right_spaulder']); edge(P, R, ['west', 'north', 'south'], 'bottom', 2); P.gem(R['top'], 2, 3, 3)
    R = rects(C['right_hem']); edge(P, R, SIDES, 'bottom', 0, every=2)
    R = rects(C['collar']); edge(P, R, ['north'], 'top', 3, every=2)

def chain_legs(P, C):
    P.shell('body', 'mail', faces=SIDES, rows=(8, 12)); P.shell('leg', 'mail', faces=SIDES)
    R = rects(C['belt']); P.paint(R['north'], 4, 0, BRASS); P.paint(R['north'], 4, 1, shade(BRASS, 0.7))
    R = rects(C['right_knee']); P.gem(R['north'], 1, 1, 3); edge(P, R, ['north'], 'bottom', 1)
    R = rects(C['right_knee_wing']); P.gem(R['west'], 0, 0, 4)

def chain_feet(P, C):
    P.shell('leg', 'mail', faces=SIDES, rows=(5, 12)); P.shell('leg', 'dark', faces=('bottom',))
    L = shell_rects('leg')
    for f in SIDES:
        strap_row(P, L, [f], 10, SOLE); strap_row(P, L, [f], 11, SOLE)
    R = rects(C['right_toe']); edge(P, R, ['north'], 'bottom', 1)
    R = rects(C['right_strap']); P.paint(R['west'], 2, 0, BRASS)
    for c in ('right_spur', 'right_rowel'):
        for f in FACES: P.fill(rects(C[c])[f], 'metal', f, col=STEEL)
    P.gem(rects(C['right_rowel'])['west'], 0, 0, 3)

# ==================================================================================================
# scale: lamellar and scale, with a rank-coloured sash
# ==================================================================================================

SCALE = {
    'head': ('Lamellar helm: a peak, a scaled dome with a finial and tassel, two tiers of neck lames.', [
        Cube('peak', 'head', (-4.5, -7.6, -6.6), (9, 1, 2), mat='plate', note='the peak'),
        Cube('dome', 'head', (-4, -9.75, -4), (8, 1, 8), mat='scale', note='the dome'),
        Cube('finial', 'head', (-0.5, -11.6, -0.5), (1, 2, 1), mat='metal', note='the finial'),
        Cube('tassel', 'head', (-1, -10.5, 0.4), (2, 2, 2), mat='rank', note='the tassel'),
        *sym('lame', 'head', (-5.5, -5, -4.2), (1, 3, 9), mat='scale', note='the neck lame'),
        *sym('lame_low', 'head', (-5.9, -2.4, -4.6), (1, 3, 10), mat='scale', note='the lower neck lame'),
        Cube('lame_back', 'head', (-5, -5.2, 4.6), (10, 3, 1), (0.3, 0, 0), mat='scale', note='the back lame'),
        Cube('lame_back_low', 'head', (-5, -2.6, 5.1), (10, 3, 1), (0.7, 0, 0), mat='scale', note='the lower back lame'),
    ]),
    'chest': ('Scale coat: a plate collar, a brass breast mirror, three stepped shoulder lames, a sash, split skirt flaps, vambraces.', [
        Cube('gorget', 'body', (-4, -1.8, -3.5), (8, 2, 7), mat='plate', note='the collar'),
        *sym('pauldron', 'right_arm', (-4.6, -3.6, -3.5), (5, 2, 7), mat='scale', note='the first shoulder lame'),
        *sym('pauldron2', 'right_arm', (-4.8, -2, -3.5), (3, 2, 7), (0, 0, 0.15), mat='scale', note='the second'),
        *sym('pauldron3', 'right_arm', (-5.1, -0.5, -3.5), (3, 2, 7), (0, 0, 0.3), mat='scale', note='the third'),
        Cube('sash', 'body', (-5, 9.5, -3), (10, 2, 6), (0.4, 0, 0.4), mat='rank', note='the sash'),
        Cube('mirror', 'body', (-2, 2.5, -3.7), (4, 4, 1), mat='metal', note='the breast mirror'),
        *sym('skirt', 'body', (-4.6, 11.25, -3.7), (4, 6, 1), mat='scale', note='the skirt flap, front'),
        *sym('skirt_back', 'body', (-4.6, 11.25, 2.7), (4, 6, 1), mat='scale', note='the skirt flap, back'),
        *sym('skirt_side', 'body', (-5.6, 11.25, -2.5), (1, 5, 5), (0, 0, 0.1), mat='scale', note='the skirt flap, side'),
        *sym('vambrace', 'right_arm', (-4, 5.3, -3), (6, 4, 6), (0.3, 0, 0.3), mat='plate', note='the vambrace'),
    ]),
    'legs': ('Scale leggings: a belt, scaled side flaps, knee plates.', [
        Cube('belt', 'body', (-4.5, 9, -2.5), (9, 2, 5), (0.3, 0, 0.3), mat='strap', note='the belt'),
        *sym('flap', 'right_leg', (-3.2, 0, -2), (1, 6, 4), mat='scale', note='the side flap'),
        *sym('knee', 'right_leg', (-1.5, 4.5, -3.1), (3, 3, 1), mat='plate', note='the knee plate'),
    ]),
    'feet': ('Scale boots: shin plates, a strapped cuff, toe caps.', [
        *sym('shin', 'right_leg', (-1.5, 5, -3.6), (3, 5, 1), (0.2, 0, 0), mat='plate', note='the shin plate'),
        *sym('cuff', 'right_leg', (-2.6, 9.5, -2.5), (4, 1, 5), (0.45, 0, 0.55), mat='strap', note='the ankle strap'),
        *sym('toe', 'right_leg', (-1.5, 10.7, -3.8), (3, 2, 1), mat='plate', note='the toe cap'),
    ]),
}

def scale_head(P, C):
    P.shell('head', 'scale', faces=('top', 'west', 'east', 'south', 'north'), skip=face_open)
    P.shell('head', 'plate', faces=('north',), rows=(0, 2))
    H = shell_rects('head'); P.gem(H['north'], 3, 0, 3, big=True)
    R = rects(C['peak']); edge(P, R, ['north'], 'bottom', 1)
    for f in FACES: P.fill(rects(C['finial'])[f], 'metal', f, col=BRASS)
    for c in ('right_lame_low', 'lame_back_low'): edge(P, rects(C[c]), SIDES, 'bottom', 2)
    for c in ('right_lame', 'lame_back'): edge(P, rects(C[c]), SIDES, 'bottom', 4, every=2)

def scale_chest(P, C):
    P.shell('body', 'scale'); P.shell('arm', 'scale', faces=SIDES, rows=(0, 8)); P.shell('arm', 'scale', faces=('top',))
    B = shell_rects('body')
    for r in (B['north'], B['south']):                                       # lacing up the middle
        for j in range(1, 9, 2): P.trim(r, 3, j, 3); P.trim(r, 4, j + 1, 3)
    R = rects(C['gorget']); edge(P, R, SIDES, 'bottom', 2); P.gem(R['north'], 3, 0, 4, big=True)
    for c, k in (('right_pauldron', 1), ('right_pauldron2', 2), ('right_pauldron3', 0)):
        edge(P, rects(C[c]), SIDES, 'bottom', k)
    R = rects(C['mirror']); N = R['north']                                      # a round brass disc, a stone in it
    for f in FACES: P.fill(R[f], 'metal', f, col=BRASS)
    for i, j in ((0, 0), (3, 0), (0, 3), (3, 3)): P.clear(N[0] + i, N[1] + j)
    P.paint(N, 1, 1, shade(BRASS, 1.25)); P.paint(N, 2, 2, shade(BRASS, 0.75)); P.gem(N, 1, 1, 2, big=True)
    R = rects(C['sash']); P.trim(R['north'], 2, 0, 0, 'dim'); P.trim(R['north'], 2, 1, 0, 'dim')   # its knot
    for c in ('right_skirt', 'right_skirt_back', 'right_skirt_side'):
        R = rects(C[c]); edge(P, R, SIDES, 'bottom', 0)
        for f in ('north', 'south'): P.vline(R[f], R[f][2] // 2, lambda r, i, j: P.trim(r, i, j, 3), every=2)
    R = rects(C['right_vambrace']); edge(P, R, SIDES, 'top', 1); P.gem(R['west'], 2, 2, 3)

def scale_legs(P, C):
    P.shell('body', 'scale', faces=SIDES, rows=(8, 12)); P.shell('leg', 'scale', faces=SIDES)
    R = rects(C['belt']); P.paint(R['north'], 4, 0, BRASS); P.paint(R['north'], 4, 1, shade(BRASS, 0.7))
    R = rects(C['right_flap']); edge(P, R, SIDES, 'bottom', 2)
    R = rects(C['right_knee']); P.gem(R['north'], 1, 1, 3); edge(P, R, ['north'], 'top', 1)

def scale_feet(P, C):
    P.shell('leg', 'scale', faces=SIDES, rows=(6, 12)); P.shell('leg', 'dark', faces=('bottom',))
    L = shell_rects('leg')
    for f in SIDES: strap_row(P, L, [f], 11, SOLE)
    R = rects(C['right_shin']); edge(P, R, ['north'], 'top', 1); P.gem(R['north'], 1, 2, 3)
    R = rects(C['right_cuff']); P.paint(R['west'], 2, 0, BRASS)
    R = rects(C['right_toe']); edge(P, R, ['north'], 'bottom', 2)

# ==================================================================================================
# plate: a knight's harness
# ==================================================================================================

PLATE = {
    'head': ('Knight\'s helm: a pointed visor with an eye slit, a bevor, rondels, a comb and a plume in the rank\'s colour.', [
        Cube('visor', 'head', (-4, -7, -5.6), (8, 5, 1), mat='plate', note='the visor'),
        Cube('snout', 'head', (-2, -5.7, -6.5), (4, 3, 1), mat='plate', note='its point'),
        Cube('bevor', 'head', (-4.5, -2.5, -5.8), (9, 3, 2), mat='plate', note='the bevor over the chin'),
        Cube('comb', 'head', (-0.5, -10.2, -4.5), (1, 1, 9), mat='plate', note='the comb'),
        Cube('plume', 'head', (-0.5, -11.6, 0.5), (1, 3, 3), (0.1, 0, 0), mat='rank', note='the plume'),
        Cube('plume_tail', 'head', (-0.5, -10.6, 3.2), (1, 3, 3), (0.2, 0, 0), mat='rank', note='falling back'),
        *sym('rondel', 'head', (-5.6, -5, -1), (1, 2, 2), mat='plate', note='the visor\'s pivot'),
    ]),
    'chest': ('Cuirass: a ridged breastplate, three faulds, stepped pauldrons, couters and vambraces.', [
        Cube('breastplate', 'body', (-4, -0.5, -3.7), (8, 8, 1), mat='plate', note='the breastplate'),
        Cube('ridge', 'body', (-0.5, 0, -4.2), (1, 6, 1), mat='plate', note='its ridge'),
        Cube('fauld', 'body', (-4.5, 8, -3), (9, 2, 6), (0.2, 0, 0.6), mat='plate', note='the first fauld'),
        Cube('fauld2', 'body', (-4.5, 9.8, -3), (9, 2, 6), (0.4, 0, 0.7), mat='plate', note='the second'),
        Cube('fauld3', 'body', (-4.5, 11.7, -3), (9, 2, 6), (0.6, 0, 0.8), mat='plate', note='the third'),
        *sym('pauldron', 'right_arm', (-4.75, -4.1, -3.5), (5, 3, 7), mat='plate', note='the pauldron'),
        *sym('pauldron_lame', 'right_arm', (-5.2, -1.4, -3.5), (3, 2, 7), (0, 0, 0.15), mat='plate', note='its lame'),
        *sym('pauldron_lame2', 'right_arm', (-5.5, 0.4, -3.5), (2, 2, 7), (0, 0, 0.3), mat='plate', note='and a second'),
        *sym('couter', 'right_arm', (-4.6, 4, -1.5), (1, 3, 3), mat='plate', note='the couter at the elbow'),
        *sym('vambrace', 'right_arm', (-4, 6.4, -3), (6, 4, 6), (0.35, 0, 0.35), mat='plate', note='the vambrace'),
    ]),
    'legs': ('Cuisses: two-step tassets, a culet, thigh plates, knee cops with wings.', [
        *sym('tasset', 'body', (-4.4, 11.4, -3.3), (4, 4, 1), mat='plate', note='the tasset'),
        *sym('tasset2', 'body', (-4.6, 14.2, -3.5), (4, 3, 1), mat='plate', note='its lower lame'),
        Cube('culet', 'body', (-4, 11.2, 2.3), (8, 4, 1), mat='plate', note='the culet'),
        *sym('cuisse', 'right_leg', (-2, 0.7, -3.05), (3, 4, 1), (0.45, 0, 0), mat='plate', note='the thigh plate'),
        *sym('knee', 'right_leg', (-1.5, 4.25, -3.3), (3, 3, 1), mat='plate', note='the knee cop'),
        *sym('knee_wing', 'right_leg', (-3, 4.75, -2.3), (1, 2, 3), mat='plate', note='its wing'),
    ]),
    'feet': ('Sabatons: pointed toes with an instep lame, a cuff at the top.', [
        *sym('toe', 'right_leg', (-1.5, 9.8, -4.5), (3, 3, 2), (0.25, 0, 0), mat='plate', note='the toe'),
        *sym('instep', 'right_leg', (-1.5, 8.6, -3.7), (3, 2, 1), (0.35, 0, 0), mat='plate', note='the instep lame'),
        *sym('cuff', 'right_leg', (-3, 7.5, -3), (4, 2, 6), (0.15, 0, 0.15), mat='plate', note='the cuff'),
    ]),
}

def plate_head(P, C):
    P.shell('head', 'plate', faces=('top', 'west', 'east', 'south'))
    P.shell('head', 'plate', faces=('north',))
    H = shell_rects('head')
    for f in ('west', 'east', 'south'): row(P, H[f], 5, -40); row(P, H[f], 6, 22)
    R = rects(C['visor']); N = R['north']
    for i in range(N[2]):                                                     # the eye slit
        if i in (3, 4): continue
        P.grey(N[0] + i, N[1] + 1, 46); P.trim(N, i, 1, 3, 'glow')
    edge(P, R, ['north'], 'top', 1)
    R = rects(C['snout']); N = R['north']
    for j in range(3): P.grey(N[0], N[1] + j, 96 - 12 * j); P.grey(N[0] + 3, N[1] + j, 96 - 12 * j)   # breaths
    R = rects(C['bevor']); edge(P, R, ['north', 'west', 'east'], 'bottom', 1); P.gem(R['north'], 4, 1, 3)
    R = rects(C['comb']); edge(P, R, ['top'], 'left', 0)
    R = rects(C['right_rondel']); P.gem(R['west'], 0, 0, 2, big=True)

def plate_chest(P, C):
    P.shell('body', 'plate'); P.shell('arm', 'plate')
    B = shell_rects('body'); S = B['south']
    for j in range(12): P.shade(S, 3, j, 14); P.shade(S, 4, j, -18)          # the backplate's spine
    for j in range(4):                                                         # shoulder straps
        for i in (1, 6): P.paint(S, i, j, shade(STRAP, 1.15 if j == 0 else 1.0))
    for i in (1, 6): P.paint(S, i, 4, BRASS)
    for i in range(8): P.paint(S, i, 8, shade(STRAP, 1.0 + 0.15 * (i % 2)))   # the waist strap
    P.paint(S, 3, 8, BRASS); P.paint(S, 4, 8, shade(BRASS, 0.7))
    A = shell_rects('arm')
    for f in SIDES: row(P, A[f], 7, -36)
    R = rects(C['breastplate']); N = R['north']
    edge(P, R, ['north'], 'top', 1); edge(P, R, ['north'], 'left', 2); edge(P, R, ['north'], 'right', 2)
    P.gem(N, 1, 1, 3); P.gem(N, 6, 1, 3)
    R = rects(C['ridge']); P.gem(R['north'], 0, 1, 0); P.trim(R['north'], 0, 3, 4, 'gem')
    for c, k in (('fauld', 4), ('fauld2', 3), ('fauld3', 0)): edge(P, rects(C[c]), SIDES, 'bottom', k)
    R = rects(C['fauld']); P.paint(R['north'], 4, 0, BRASS); P.paint(R['north'], 4, 1, shade(BRASS, 0.7))
    R = rects(C['right_pauldron']); edge(P, R, ['west', 'north', 'south'], 'bottom', 0)
    P.gem(R['west'], 3, 1, 1); P.gem(R['west'], 1, 1, 3); P.gem(R['west'], 5, 1, 3); P.gem(R['top'], 2, 3, 4, big=True)
    for c in ('right_pauldron_lame', 'right_pauldron_lame2'): edge(P, rects(C[c]), ['west', 'north', 'south'], 'bottom', 2)
    R = rects(C['right_couter']); P.gem(R['west'], 1, 1, 2)
    R = rects(C['right_vambrace']); edge(P, R, SIDES, 'bottom', 1); P.gem(R['west'], 2, 2, 3); P.gem(R['west'], 3, 2, 3)

def plate_legs(P, C):
    P.shell('body', 'plate', faces=SIDES, rows=(8, 12)); P.shell('leg', 'plate', faces=SIDES)
    L = shell_rects('leg')
    for f in SIDES: row(P, L[f], 6, -36); row(P, L[f], 7, 20)
    for c, k in (('right_tasset', 1), ('right_tasset2', 2), ('culet', 2)):
        R = rects(C[c]); edge(P, R, ['north', 'south'], 'bottom', k)
    P.gem(rects(C['right_tasset'])['north'], 1, 1, 3); P.gem(rects(C['right_tasset'])['north'], 2, 1, 4)
    R = rects(C['right_knee']); P.gem(R['north'], 1, 1, 0)
    for (i, j) in ((0, 0), (2, 0), (0, 2), (2, 2)): P.trim(R['north'], i, j, 4)
    R = rects(C['right_knee_wing']); edge(P, R, ['west'], 'bottom', 2)
    R = rects(C['right_cuisse']); edge(P, R, ['north'], 'top', 3)

def plate_feet(P, C):
    P.shell('leg', 'plate', faces=SIDES, rows=(6, 12)); P.shell('leg', 'dark', faces=('bottom',))
    R = rects(C['right_toe']); edge(P, R, ['north', 'west', 'east'], 'bottom', 0); P.gem(R['north'], 1, 0, 3)
    P.trim(R['top'], 1, R['top'][3] - 1, 4, 'gem')
    R = rects(C['right_cuff']); edge(P, R, SIDES, 'top', 1); P.gem(R['north'], 2, 1, 0)
    P.gem(R['west'], 1, 1, 3); P.gem(R['west'], 4, 1, 3)

# ==================================================================================================
# heavy: a juggernaut in blackened plate
# ==================================================================================================

HB = 156   # heavy plate is darker, with brighter edges

HEAVY = {
    'head': ('Horned great helm: a crown and cap, horns, a face plate with a cross slit and breath ridge, cheek plates.', [
        Cube('crown', 'head', (-5, -10, -5), (10, 2, 10), (0.3, 0, 0.3), mat='plate', note='the crown'),
        Cube('cap', 'head', (-3.5, -10.8, -3.5), (7, 1, 7), mat='plate', note='the cap'),
        *sym('horn', 'head', (-7.2, -8.5, -1), (2, 2, 2), mat='plate', note='the horn\'s root'),
        *sym('horn2', 'head', (-7.7, -10.3, -0.8), (2, 2, 2), mat='plate', note='curving up'),
        *sym('horn3', 'head', (-7.6, -11.7, -0.4), (1, 2, 1), mat='plate', note='to its tip'),
        Cube('faceplate', 'head', (-4.5, -7.5, -5.9), (9, 8, 1), mat='plate', note='the face plate'),
        Cube('breath', 'head', (-0.5, -6, -6.6), (1, 6, 1), mat='plate', note='the breath ridge'),
        *sym('cheek', 'head', (-5.8, -7.2, -5.2), (1, 8, 5), mat='plate', note='the cheek plate'),
    ]),
    'chest': ('War plate: a high gorget, a breastplate with a boss, huge three-tier spiked pauldrons, two wide faulds, flared vambraces.', [
        Cube('gorget', 'body', (-4.5, -2.7, -3.5), (9, 3, 7), (0.2, 0, 0.3), mat='plate', note='the gorget'),
        Cube('breastplate', 'body', (-4.5, -0.6, -3.9), (9, 9, 1), mat='plate', note='the breastplate'),
        Cube('boss', 'body', (-1.5, 2, -4.6), (3, 3, 1), mat='plate', note='its boss'),
        *sym('pauldron', 'right_arm', (-5.6, -4.5, -4), (6, 4, 8), mat='plate', note='the great pauldron'),
        *sym('pauldron2', 'right_arm', (-6, -1, -3.5), (3, 2, 7), (0, 0, 0.25), mat='plate', note='its second tier'),
        *sym('pauldron3', 'right_arm', (-6.3, 0.6, -3.5), (2, 2, 7), (0, 0, 0.1), mat='plate', note='its third tier'),
        *sym('spike', 'right_arm', (-3.5, -5.7, -2.5), (1, 2, 1), mat='plate', note='a spike'),
        *sym('spike_b', 'right_arm', (-3.5, -5.7, 1.5), (1, 2, 1), mat='plate', note='and another'),
        Cube('fauld', 'body', (-4.5, 9, -3), (9, 2, 6), (0.6, 0, 0.9), mat='plate', note='the first fauld'),
        Cube('fauld2', 'body', (-4.5, 10.8, -3), (9, 2, 6), (0.8, 0, 1.1), mat='plate', note='the second'),
        *sym('vambrace', 'right_arm', (-4, 5, -3), (6, 5, 6), (0.5, 0, 0.55), mat='plate', note='the vambrace'),
        *sym('flare', 'right_arm', (-4, 9.5, -3), (6, 2, 6), (0.8, 0, 0.8), mat='plate', note='the gauntlet\'s flare'),
    ]),
    'legs': ('Heavy cuisses: double tassets, a double culet, thigh plates, big knee cops with wings.', [
        *sym('tasset', 'body', (-4.6, 11.2, -3.45), (4, 4, 1), mat='plate', note='the tasset'),
        *sym('tasset2', 'body', (-4.9, 14, -3.8), (4, 3, 1), mat='plate', note='its lower lame'),
        Cube('culet', 'body', (-4.5, 11.2, 2.3), (9, 4, 1), (0.15, 0, 0), mat='plate', note='the culet'),
        Cube('culet2', 'body', (-4.5, 14, 2.6), (9, 3, 1), (0.4, 0, 0), mat='plate', note='its lower lame'),
        *sym('cuisse', 'right_leg', (-2, 0.3, -3.1), (3, 4, 1), (0.45, 0, 0), mat='plate', note='the thigh plate'),
        *sym('knee', 'right_leg', (-1.5, 4, -3.6), (3, 4, 1), (0.35, 0, 0), mat='plate', note='the knee cop'),
        *sym('knee_wing', 'right_leg', (-3.3, 4.5, -2.5), (1, 3, 3), mat='plate', note='its wing'),
    ]),
    'feet': ('Heavy sabatons: broad toes with a toe lame, greaves, a thick cuff, spurs.', [
        *sym('sabaton', 'right_leg', (-1.5, 9.6, -5), (3, 3, 3), (0.35, 0, 0), mat='plate', note='the sabaton'),
        *sym('toe_lame', 'right_leg', (-1.5, 10.5, -5.6), (3, 2, 1), mat='plate', note='its toe lame'),
        *sym('cuff', 'right_leg', (-3, 6.5, -3), (4, 2, 6), (0.35, 0, 0.4), mat='plate', note='the cuff'),
        *sym('greave', 'right_leg', (-1.5, 1.7, -3.5), (3, 5, 1), (0.3, 0, 0), mat='plate', note='the greave'),
        *sym('spur', 'right_leg', (-0.5, 10, 2.8), (1, 1, 2), mat='metal', note='the spur'),
    ]),
}

def heavy_rivets(P, r):
    pts = [(1, 1), (r[2] - 2, 1), (1, r[3] - 2), (r[2] - 2, r[3] - 2)] if r[2] >= 4 and r[3] >= 4 else []
    rivets(P, r, pts, 238)

def heavy_head(P, C):
    P.shell('head', 'plate', base=HB)
    H = shell_rects('head')
    for f in ('west', 'east', 'south'): heavy_rivets(P, H[f])
    for c in ('right_horn', 'right_horn2', 'right_horn3'):
        R = rects(C[c])
        for f in FACES: P.fill(R[f], 'metal', f, col=shade(BONE, {'right_horn': 0.8, 'right_horn2': 0.92, 'right_horn3': 1.05}[c]))
    R = rects(C['crown']); edge(P, R, SIDES, 'bottom', 0)
    for f in SIDES:
        for i in range(1, R[f][2], 3): P.gem(R[f], i, 0, 3)
    R = rects(C['cap']); P.gem(R['top'], 3, 3, 4)
    R = rects(C['faceplate']); N = R['north']
    for i in list(range(1, 4)) + list(range(5, 8)): P.grey(N[0] + i, N[1] + 2, 40); P.trim(N, i, 2, 3, 'glow')   # the cross slit
    for j in (1, 3): P.grey(N[0] + 4, N[1] + j, 40)
    for j in (4, 6):                                                                                          # breaths
        for i in (2, 3, 5, 6): P.grey(N[0] + i, N[1] + j, 64)
    edge(P, R, ['north'], 'bottom', 2); heavy_rivets(P, N)
    R = rects(C['breath']); P.gem(R['north'], 0, 0, 3)
    R = rects(C['right_cheek']); heavy_rivets(P, R['west']); edge(P, R, ['west'], 'bottom', 1)

def heavy_chest(P, C):
    P.shell('body', 'plate', base=HB); P.shell('arm', 'plate', base=HB)
    B = shell_rects('body'); heavy_rivets(P, B['south']); row(P, B['south'], 5, -40)
    A = shell_rects('arm')
    for f in SIDES: row(P, A[f], 4, -36); row(P, A[f], 8, -36)
    R = rects(C['gorget']); edge(P, R, SIDES, 'top', 1); heavy_rivets(P, R['north'])
    R = rects(C['breastplate']); N = R['north']; heavy_rivets(P, N)
    edge(P, R, ['north'], 'top', 0); edge(P, R, ['north'], 'left', 3); edge(P, R, ['north'], 'right', 3)
    R = rects(C['boss']); P.gem(R['north'], 1, 1, 0); P.trim(R['north'], 1, 0, 2); P.trim(R['north'], 1, 2, 2)
    P.trim(R['north'], 0, 1, 2); P.trim(R['north'], 2, 1, 2)
    R = rects(C['right_pauldron']); heavy_rivets(P, R['west']); edge(P, R, ['west', 'north', 'south'], 'bottom', 0)
    P.gem(R['west'], 3, 2, 2, big=True); P.gem(R['top'], 3, 3, 4, big=True)
    for c, k in (('right_pauldron2', 1), ('right_pauldron3', 2)): edge(P, rects(C[c]), ['west', 'north', 'south'], 'bottom', k)
    for c in ('right_spike', 'right_spike_b'):
        R = rects(C[c])
        for f in FACES: P.fill(R[f], 'metal', f, col=STEEL)
        P.trim(R['top'], 0, 0, 3, 'gem')
    for c, k in (('fauld', 1), ('fauld2', 0)):
        R = rects(C[c]); edge(P, R, SIDES, 'bottom', k)
        for i in range(1, R['north'][2], 3): rivets(P, R['north'], [(i, 0)], 236)
    R = rects(C['right_vambrace']); heavy_rivets(P, R['west'])
    R = rects(C['right_flare']); edge(P, R, SIDES, 'bottom', 0); P.gem(R['west'], 3, 0, 3)

def heavy_legs(P, C):
    P.shell('body', 'plate', faces=SIDES, rows=(8, 12), base=HB); P.shell('leg', 'plate', faces=SIDES, base=HB)
    L = shell_rects('leg')
    for f in SIDES: row(P, L[f], 4, -36); row(P, L[f], 8, -36)
    for c, k in (('right_tasset', 0), ('right_tasset2', 1), ('culet', 0), ('culet2', 1)):
        R = rects(C[c]); edge(P, R, ['north', 'south'], 'bottom', k); heavy_rivets(P, R['north']); heavy_rivets(P, R['south'])
    R = rects(C['right_knee']); P.gem(R['north'], 1, 1, 0, big=True); heavy_rivets(P, R['north'])
    R = rects(C['right_knee_wing']); edge(P, R, ['west'], 'bottom', 2)
    R = rects(C['right_cuisse']); heavy_rivets(P, R['north'])

def heavy_feet(P, C):
    P.shell('leg', 'plate', faces=SIDES, rows=(5, 12), base=HB); P.shell('leg', 'dark', faces=('bottom',))
    R = rects(C['right_sabaton']); edge(P, R, ['north', 'west', 'east'], 'bottom', 0); P.gem(R['top'], 1, 1, 3)
    R = rects(C['right_toe_lame']); edge(P, R, ['north'], 'top', 1)
    R = rects(C['right_cuff']); edge(P, R, SIDES, 'top', 0); heavy_rivets(P, R['west']); P.gem(R['north'], 2, 1, 2)
    R = rects(C['right_greave']); heavy_rivets(P, R['north']); P.gem(R['north'], 1, 2, 4, big=True)
    for f in FACES: P.fill(rects(C['right_spur'])[f], 'metal', f, col=STEEL)

# ==================================================================================================

STYLES = [
    ('cloth', CLOTH, {'head': cloth_head, 'chest': cloth_chest, 'legs': cloth_legs, 'feet': cloth_feet}, 186),
    ('leather', LEATHER, {'head': leather_head, 'chest': leather_chest, 'legs': leather_legs, 'feet': leather_feet}, 176),
    ('chain', CHAIN, {'head': chain_head, 'chest': chain_chest, 'legs': chain_legs, 'feet': chain_feet}, 176),
    ('scale', SCALE, {'head': scale_head, 'chest': scale_chest, 'legs': scale_legs, 'feet': scale_feet}, 186),
    ('plate', PLATE, {'head': plate_head, 'chest': plate_chest, 'legs': plate_legs, 'feet': plate_feet}, 196),
    ('heavy', HEAVY, {'head': heavy_head, 'chest': heavy_chest, 'legs': heavy_legs, 'feet': heavy_feet}, HB),
]
PLATE_BASE = {'heavy': HB}

def tex_size(cubes):
    for n in (64, 128):
        try:
            pack(cubes, n, n); return n
        except AssertionError:
            continue
    raise AssertionError('no UV room even at 128x128')

LEATHER_TINT = 0x9A6640

def blend(a, b, t):
    return tuple(round(((a >> s) & 255) * (1 - t) + ((b >> s) & 255) * t) for s in (16, 8, 0))

def preview(built):
    """Every style worn: front, three-quarter, back, and walking; iron, gold, diamond and netherite."""
    views = [(0, 'uncommon', 0xD8D8D8, IDLE), (-35, 'rare', 0xF2C94C, IDLE), (180, 'fabled', 0x6FE3E0, IDLE),
             (30, 'mythic', 0x4A3F44, WALK)]
    tiles = []
    for style, slots, textures in built:
        row_ = []
        for yaw, rank, tint, pose in views:
            if style == 'leather':
                r, g, b = blend(tint, LEATHER_TINT, 0.55); tint = r << 16 | g << 8 | b
            row_.append(render(slots, textures, tint, rank, yaw, pose))
        tiles.append(row_)
    w, h = tiles[0][0].size
    out = Image.new('RGB', (w * len(views), h * len(tiles)))
    for j, r in enumerate(tiles):
        for i, im in enumerate(r): out.paste(im, (i * w, j * h))
    os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
    out.save(PREVIEW)
    return out

def main():
    built, report = [], []
    for n, (style, design, painters, base) in enumerate(STYLES):
        slots = {slot: cubes for slot, (doc, cubes) in design.items()}
        sizes = {}
        for slot, cubes in slots.items():
            sizes[slot] = tex_size(cubes)
            check_uv(f'{style}/{slot}', cubes, sizes[slot], sizes[slot])
            check_attach(f'{style}/{slot}', slot, cubes)
        bad = check_zfight(slots)
        assert not bad, f'{style}: coplanar overlapping faces:\n  ' + '\n  '.join(bad)
        textures = {}
        for m, (slot, cubes) in enumerate(slots.items()):
            P = Painter(1000 + 10 * n + m, sizes[slot], sizes[slot])
            for c in cubes: P.cube(c, **({'base': base} if c.mat == 'plate' and style == 'heavy' else {}))
            painters[slot](P, {c.name: c for c in cubes})
            P.save(f'{slot}_{style}')
            glows = {r: P.glow_images(r) for r in RARITIES[1:]}
            textures[slot] = (P.base, P.over, {r: g for r, (g, _) in glows.items()}, {r: l for r, (_, l) in glows.items()})
        built.append((style, slots, textures))
        report.append(f'{style}: ' + ', '.join(f'{s} {len(c)} pieces ({sizes[s]}px)' for s, c in slots.items()))
    java([(style, design) for style, design, *_ in STYLES], sizes_of(built))
    items(built)
    preview(built)
    print('\n'.join(report)); print('checks passed: UVs, attachment, no z-fighting')

# --- item models: the worn pieces themselves, one model per class and rank ---------------------------

ITEM_SLOT = {'head': 'helmet', 'chest': 'chestplate', 'legs': 'leggings', 'feet': 'boots'}
CLASSES = ['cloth', 'leather', 'chain', 'scale', 'plate', 'heavy']   # ArmorClass order; armor_class = index + 1
ITEMS = f'{MOD}/src/main/resources/assets/relicforge/models/item'
ATLAS = f'{MOD}/src/main/resources/assets/minecraft/atlases/blocks.json'
# Three-quarter on, front toward you, like the other armour objects (gen_artifact_models.OBJECT).
DISPLAY = {
    'gui': {'rotation': [20, -30, 0], 'translation': [0, 0, 0], 'scale': [0.9, 0.9, 0.9]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.35, 0.35, 0.35]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [0.75, 0.75, 0.75]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [75, 225, 0], 'translation': [0, 2.5, 0], 'scale': [0.45, 0.45, 0.45]},
    'thirdperson_lefthand': {'rotation': [75, 225, 0], 'translation': [0, 2.5, 0], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_righthand': {'rotation': [0, 225, 0], 'translation': [0, 1, 0], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_lefthand': {'rotation': [0, 45, 0], 'translation': [0, 1, 0], 'scale': [0.45, 0.45, 0.45]},
}

def items(built):
    """models/item/artifact_<item>_<class>_<rank>.json for every class and rank, the item's own model
    (an unmade piece: plate, Common) choosing among them by the armor_class and rank properties, and
    the block-atlas sources for the textures they use."""
    import json
    sprites = []
    by_style = {style: (slots, textures) for style, slots, textures in built}
    for slot, item in ITEM_SLOT.items():
        overrides = []
        for ci, style in enumerate(CLASSES):
            slots, textures = by_style[style]
            base, over, _, lit = textures[slot]
            tw, th = base.size
            stem = f'models/armor/artifact_{slot}_{style}'
            sprites.append(stem)
            for k, rank in enumerate(RARITIES):
                names = {'base': f'relicforge:{stem}', 'overlay': f'relicforge:{stem}_overlay_{rank}',
                         'lit': f'relicforge:{stem}_lit_{rank}' if k else None}
                sprites.append(f'{stem}_overlay_{rank}')
                if k: sprites.append(f'{stem}_lit_{rank}')
                model = item_model(slot, slots[slot], tw, th, base, over[rank], lit.get(rank), names, DISPLAY, k)
                name = f'artifact_{item}_{style}_{rank}'
                with open(f'{ITEMS}/{name}.json', 'w') as f: f.write(json.dumps(tidy(model), indent=1) + '\n')
                overrides.append({'predicate': {'relicforge:armor_class': ci + 1, 'relicforge:rank': k},
                                  'model': f'relicforge:item/{name}'})
        top = {'parent': f'relicforge:item/artifact_{item}_plate_common', 'overrides': overrides}
        with open(f'{ITEMS}/artifact_{item}.json', 'w') as f: f.write(json.dumps(top, indent=1) + '\n')
    os.makedirs(os.path.dirname(ATLAS), exist_ok=True)
    with open(ATLAS, 'w') as f:
        f.write(json.dumps({'sources': [{'type': 'single', 'resource': f'relicforge:{s}'} for s in sprites]}, indent=1) + '\n')

def sizes_of(built):
    return {(style, slot): textures[slot][0].size[0] for style, slots, textures in built for slot in slots}

if __name__ == '__main__':
    main()
