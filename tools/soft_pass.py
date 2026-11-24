#!/usr/bin/env python3
"""Plan 09 phases C and D (2026-11-24): the soft pass over textures the triage marked to fix.

Each generator still paints its own texture (shapes, panels, seams, signs). Right after it saves one of the files in
FIX below, it calls soft_pass.apply(path), which repaints the tone in vanilla's soft manner and leaves the layout alone:

  soft    flat or featureless fill: broad clumps a step up and down (a lit step leans warm, a dark one cool), smaller
          clumps inside them, single pixels at their edges. A step is the same luminance on pale and dark materials.
  grain   the same, plus short streaks along the grain (wood, brushed metal, fabric weave): 'v' or 'h'.
  bands   a smooth gradient: the gradient is kept as the light, but cut into clumped steps instead of a smooth ramp.
  static  per-pixel dither: smoothed first (3 x 3, wrapping), then given soft clumps.
  frost   the same, smoothed three times (a checker of 2 px squares, frosted glass).

Deterministic: the clump field is seeded from the file name. apply() marks the PNG it writes (a 'soft_pass' text
chunk) and skips a file that already carries the mark, so it never softens twice: a generator that rewrites the file
drops the mark and the next apply() repaints it. Generators call apply(path) after a save, or apply_all() at the end;
by hand: python3 tools/soft_pass.py (after running any generator that writes one of these files).
"""
import os, sys, zlib
from PIL import Image
from PIL.PngImagePlugin import PngInfo

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from pixel_kit import Tex  # noqa: E402

BLOCK = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src/main/resources/assets/relicforge/textures/block')

# rel path under textures/block -> (recipe, strength, grain direction). Strength is luminance per clump
# step; 0 = the recipe's default.
FIX = {}


def _add(names, recipe, k=0.0, grain=None):
    for n in names.split():
        FIX[n if n.endswith('.png') else n + '.png'] = (recipe, k, grain)


# --- phase C: the Backrooms ---------------------------------------------------------------------------------------
# Level 0 (Lobby halls)
_add('backrooms_ceiling_gap_side backrooms_vent_dark lounge_vendor_side service_lift_side staff_lift_side', 'soft')
_add('backrooms_ledge_side backrooms_wallpaper_2', 'soft', 0.045)
_add('lounge_door_lower lounge_door_upper', 'grain', 0, 'v')
_add('lounge_door_side stairwell_door_casing stairwell_door_leaf', 'grain', 0, 'v')
# Office
_add('office_card office_clock office_coat office_grey office_pot office_putty office_red office_white', 'soft')
_add('office_chair office_seat', 'grain', 0, 'h')
_add('office_desk_side office_door_casing office_door_leaf records_cabinet_side', 'grain', 0, 'v')
_add('records_cabinet_front', 'soft')
_add('office_door_glass', 'frost')
# Pool Rooms
_add('pool_door_casing pool_door_leaf', 'grain', 0.045, 'v')
_add('pool_strap_blue', 'grain', 0, 'h')
_add('pool_tile_4', 'soft')
# Hotel
_add('hotel_carpet_6 hotel_ceiling_0 hotel_soot hotel_shade_on pendant_bulb_off pendant_bulb_on', 'soft')
_add('hotel_velvet', 'grain', 0, 'v')
_add('hotel_door_casing hotel_room_door_edge hotel_room_door_lower hotel_walnut lost_property_side_hotel', 'grain', 0, 'v')
_add('reading_glass_off reading_glass_on', 'soft')
# Mall
_add('mall_arcade_front mall_arcade_panel mall_bin mall_chair mall_handset mall_kiosk mall_mannequin mall_table '
     'mall_wall_0', 'soft')
_add('mall_arcade_marquee', 'soft')
_add('mall_handrail', 'grain', 0, 'h')
_add('mall_jewel', 'soft')
# Parkade
_add('parkade_floor_0 parkade_red parkade_steel sodium_housing parked_car_front parked_car_rear parked_car_under', 'soft')
_add('parked_car_paint_0 parked_car_paint_1 parked_car_paint_2 parked_car_paint_3', 'soft')
_add('parkade_sprinkler', 'grain', 0, 'h')
_add('parked_car_tyre', 'grain', 0, 'h')
_add('stencil_lamp stencil_lamp_lit', 'soft')
# Boiler Rooms
_add('boiler_band boiler_floor_0 boiler_shell caged_bulb_off catwalk_grate_edge machine_dark pipe_bracket valve_red '
     'lost_property_side_boiler_rooms boiler_door_casing', 'soft')
_add('boiler_door_leaf', 'grain', 0, 'v')
_add('containment_valve_steel containment_valve_wheel', 'grain', 0, 'h')
_add('caged_bulb_on', 'bands')
_add('machine_hazard', 'soft')
# School
_add('locker_side_0 locker_side_1 locker_side_2 locker_side_3', 'grain', 0, 'v')
_add('school_apple school_clock school_door_casing school_plastic school_rim', 'soft')
_add('school_door_leaf', 'grain', 0, 'v')
# Library
_add('library_cover_0 library_cover_1 library_cover_2', 'grain', 0, 'h')
_add('library_door_casing library_oak_end library_wall_1 library_wall_2', 'grain', 0, 'v')

# --- phase D ------------------------------------------------------------------------------------------------------
# Blight and Annex
_add('blight_gantry_side blight_membrane_edge blight_mortar_muzzle blight_pipe blight_pipe_joint blight_thorn', 'soft')
_add('nether_end/brass_dark nether_end/glass_dead nether_end/ink nether_end/lattice_dark nether_end/purpur_dark '
     'nether_end/steel nether_end/steel_dark', 'soft')
_add('nether_end/fibre nether_end/lattice relic_rebar relic_rebar_rubble', 'frost')
_add('nether_end/fibre_lit nether_end/lamp_dim nether_end/switch nether_end/void nether_end/void_sheen', 'bands')
_add('nether_end/hazard', 'soft')
# Archivist
_add('archivist/bar archivist_bronze_plain archivist_canal_side archivist_cyst_hollow archivist_cyst_yolk_glow '
     'archivist_eye_pupil archivist_mark_0 archivist_mark_1 archivist_mark_1_glow archivist_stone_plain '
     'archivist_well_bed', 'soft')
_add('archivist_rail_wood', 'grain', 0, 'h')
_add('archivist/lattice', 'soft')
_add('archivist/shard archivist_battery_core_1 archivist_battery_core_2 archivist_battery_core_3', 'bands')
_add('archivist_marrow_core archivist_pilaster archivist_plate_rib archivist_blade_edge', 'soft')
# Interstice
_add('interstice/splicer_rod', 'grain', 0, 'v')
_add('interstice/strand_pool_rooms_1 interstice/strand_pool_rooms_3 interstice/strand_pool_rooms_end', 'static')
# Research Floor, Premises, Plenum, Abyss
_add('house_bell_base lab_gauge', 'soft')
_add('house_flaps', 'bands')
_add('research/defender_visor', 'soft')
_add('lab_screen', 'soft', 0.045)
_add('research/defender_hazard', 'soft')
_add('premises_wall_spall', 'static')
_add('steel_side', 'grain', 0, 'h')
_add('buoy_red', 'soft')


def _lum(c):
    return 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]


def _clamp(v):
    return max(0, min(255, int(round(v))))


def _field(seed, w, h, big=9, small=4, grain=None):
    """A clump field of steps (-2 .. 2), tiling, from pixel_kit's random-walk clumps. With grain, fewer blobs and
    long streaks along it, so wood and weave read as grain rather than as patches."""
    t = Tex(seed=seed, fill=0, w=w, h=h)
    if grain:
        big, small = 4, 2
    t.clumps(big, 1, (8, 18), rel=True)
    t.clumps(big, -1, (8, 18), rel=True)
    t.clumps(small, 1, (3, 6), rel=True)
    t.clumps(small, -1, (3, 6), rel=True)
    if grain:
        t.streaks(12, -1, (4, 10), vertical=grain == 'v', rel=True)
        t.streaks(8, 1, (3, 8), vertical=grain == 'v', rel=True)
    t.scatter(5, 1, only=0)
    t.scatter(5, -1, only=0)
    return [[max(-2, min(2, t.get(x, y))) for x in range(w)] for y in range(h)]


def _shift(c, d, k):
    """One pixel moved d clump steps of about k*100 luminance (the same visible step on pale and dark materials):
    brighter steps lean a little warm, darker ones a little cool."""
    if d == 0:
        return c
    warm, cool = (255, 236, 200), (40, 44, 96)
    t = 0.03 * abs(d)
    tone = [c[i] * (1 - t) + (warm if d > 0 else cool)[i] * t for i in range(3)]
    L = max(_lum(c), 24)
    return tuple(_clamp(tone[i] * (1 + d * k * 100 / L)) for i in range(3))


def _frame(im, fy, seed, recipe, k, grain):
    w = im.width
    px = im.load()
    pix = [[px[x, fy + y] for x in range(w)] for y in range(16)]
    opaque = [p for row in pix for p in row if p[3] > 0]
    if not opaque:
        return
    for _ in range({'static': 1, 'frost': 3}.get(recipe, 0)):                # smooth the dither away first
        sm = [[None] * w for _ in range(16)]
        for y in range(16):
            for x in range(w):
                acc, n = [0, 0, 0], 0
                for dy in (-1, 0, 1):
                    for dx in (-1, 0, 1):
                        q = pix[(y + dy) % 16][(x + dx) % w]
                        if q[3] > 0:
                            wgt = 1
                            acc = [acc[i] + q[i] * wgt for i in range(3)]; n += wgt
                sm[y][x] = tuple(_clamp(a / n) for a in acc) + (pix[y][x][3],) if n else pix[y][x]
        pix = sm
    if recipe == 'bands':                                        # cut the smooth ramp into clumped steps
        f = _field(seed ^ 0x5A5A, w, 16, big=10, small=6)
        lums = sorted(_lum(p) for p in opaque)
        lo, hi = lums[len(lums) // 20], lums[-1 - len(lums) // 20]
        step = max(6.0, (hi - lo) / 6)
        out = []
        for y in range(16):
            row = []
            for x in range(w):
                p = pix[y][x]
                L = _lum(p)
                q = round((L - lo) / step + 0.45 * f[y][x])      # jitter the band edge by the clump field
                target = lo + q * step
                kk = (target + 1) / (L + 1)
                row.append(tuple(_clamp(p[i] * kk) for i in range(3)) + (p[3],))
            out.append(row)
        pix = out
    f = _field(seed, w, 16, grain=grain)
    kk = k or 0.055                                              # about 5.5 luminance a step
    for y in range(16):
        for x in range(w):
            p = pix[y][x]
            if p[3] == 0:
                continue
            px[x, fy + y] = _shift(p[:3], f[y][x], kk) + (p[3],)


MARK = 'soft_pass'


def apply(path):
    """Repaint a freshly generated texture if the triage marked it; returns True when it did."""
    rel = os.path.relpath(os.path.abspath(path), os.path.abspath(BLOCK)).replace(os.sep, '/')
    spec = FIX.get(rel)
    if not spec:
        return False
    im = Image.open(path)
    if im.info.get(MARK):
        return False
    im = apply_image(im, rel)
    info = PngInfo()
    info.add_text(MARK, '1')
    im.save(path, pnginfo=info)
    return True


def apply_all():
    """apply() over every file in FIX (those already softened are skipped)."""
    return sum(apply(os.path.join(BLOCK, rel)) for rel in sorted(FIX))


def apply_image(img, rel):
    """Repaint an Image the triage marked (rel: its path under textures/block); other images come back unchanged."""
    rel = rel if rel.endswith('.png') else rel + '.png'
    spec = FIX.get(rel)
    if not spec:
        return img
    recipe, k, grain = spec
    img = img.convert('RGBA')
    seed = zlib.crc32(rel.encode())
    for fy in range(0, img.height - img.height % 16, 16):
        _frame(img, fy, seed, recipe, k, grain)                  # the same clumps on every frame: no flicker
    return img


if __name__ == '__main__':
    print(apply_all(), 'textures softened')
