#!/usr/bin/env python3
"""Contact sheet of the cast forge's station and part models (rf750-rf754), two views each.
Run from the repo root: python3 tools/forge_preview.py [out.png]"""
import sys, os
sys.path.insert(0, os.path.dirname(__file__))
import preview_models as pm
from PIL import Image

# Vanilla textures: VANILLA=<folder holding assets/minecraft/textures> (unzip them from build-jars/client-extra.jar).
VANILLA = os.environ.get("VANILLA", "")
_own = pm.texture


def texture(ref):
    ns, path = ref.split(':') if ':' in ref else ("minecraft", ref)
    if ns == "minecraft" and VANILLA:
        p = f"{VANILLA}/assets/minecraft/textures/{path}.png"
        if p not in pm._tex:
            pm._tex[p] = Image.open(p).convert('RGBA') if os.path.exists(p) else Image.new('RGBA', (16, 16), (200, 0, 200, 255))
        return pm._tex[p]
    return _own(ref)


pm.texture = texture


def default_uvs(mo):
    """Faces with no uv take Minecraft's default: the element's own extent on that face's plane."""
    for el in mo.get("elements", []):
        (x0, y0, z0), (x1, y1, z1) = el["from"], el["to"]
        auto = {"down": [x0, 16 - z1, x1, 16 - z0], "up": [x0, z0, x1, z1], "north": [16 - x1, 16 - y1, 16 - x0, 16 - y0],
                "south": [x0, 16 - y1, x1, 16 - y0], "west": [z0, 16 - y1, z1, 16 - y0], "east": [16 - z1, 16 - y1, 16 - z0, 16 - y0]}
        for d, f in el.get("faces", {}).items():
            f.setdefault("uv", auto[d])
    return mo

NAMES = ["relic_forge", "forge_shelf", "casting_table", "pattern_bench", "forge_chimney", "hammer_rack", "station_brace",
         "forge_anvil", "quench_trough", "soul_font", "grindstone_mill", "armourers_stand", "balance_beam", "lathe",
         "stitching_frame", "fitters_bench", "jewellers_bench", "wire_bench", "inlay_bench",
         "anvil_bed", "axle_frame", "planishing_floor", "beam_span", "lathe_bed", "frame_rail", "bench_section",
         "pour_channel", "font_rim", "circle_floor", "lapidary_board", "draw_run", "inlay_desk", "kiln_drain", "faucet", "output_spout"]


def main(out):
    three_q = {"rotation": [30, 225, 0], "scale": [0.8, 0.8, 0.8]}
    front = {"rotation": [20, 160, 0], "scale": [0.8, 0.8, 0.8]}
    cells = []
    for n in NAMES:
        try:
            # Plan 01: a living block shows whole (its moving parts at rest).
            whole = os.path.exists(f"src/main/resources/assets/relicforge/models/block/{n}__whole.json")
            mo = default_uvs(pm.resolve(pm.load(f"relicforge:block/{n}" + ("__whole" if whole else ""))))
        except Exception as e:  # a model that won't load shows as a gap
            print(n, e)
            continue
        if "elements" not in mo:
            continue
        cells.append((n, pm.render(mo, {}, three_q, 160)))
        cells.append(("front", pm.render(mo, {}, front, 160)))
    pm.sheet(cells, 4, 160, out, cell_bg=(30, 30, 36, 255), page_bg=(18, 18, 22, 255), text=(220, 222, 228, 255))
    print(out)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "tools/preview/forge_stations.png")
