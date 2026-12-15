"""Writes the risen copy's mould overlays (outbreak thread A): textures/entity/risen_mould_<biome>.png, 64x64 in the
player skin layout, transparent but for clumps of the biome's mould on the base layer and the clouded eyes. Drawn over
the dead player's own skin (client.bloom.RisenCopyRenderer). Same clumps as the approved risen sheet (tools in
/mnt/project-files/zombie-outbreak/infected-mockups/tools/risen.py)."""
import os
import random
from PIL import Image
import gen_infected as G

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "src/main/resources/assets/relicforge/textures/entity")

# base layer squares of a 64x64 skin: head, right leg, body, right arm, left leg, left arm (x0, y0, x1, y1)
BASE = [(0, 0, 32, 16), (0, 16, 16, 32), (16, 16, 40, 32), (40, 16, 56, 32), (16, 48, 32, 64), (32, 48, 48, 64)]


def main():
    for biome in G.BIOMES:
        pal = G.PAL[biome]
        rng = random.Random(G._h("risen", biome))
        img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
        px = img.load()
        seeds = [(rng.randrange(64), rng.randrange(64), rng.uniform(1.5, 4.4)) for _ in range(30)]
        for x0, y0, x1, y1 in BASE:
            for x in range(x0, x1):
                for y in range(y0, y1):
                    if x0 == 0 and y0 == 0 and 8 <= x < 16 and 8 <= y < 16 and not (y >= 14):
                        continue   # the face stays theirs, but for the eyes
                    best = min(((x - sx) ** 2 + (y - sy) ** 2) ** 0.5 / sr for sx, sy, sr in seeds)
                    if best < 1 and rng.random() < 0.92 - best * 0.3:
                        c = G.rgb(pal["mould"] if best < 0.6 else pal["mould2"])
                        px[x, y] = c + (235,)
                    elif best < 1.4 and rng.random() < 0.25:
                        px[x, y] = G.rgb(pal["mould2"]) + (150,)
        for x in (9, 10, 13, 14):
            px[x, 12] = (216, 212, 192, 255)
        img.save(os.path.join(OUT, f"risen_mould_{biome}.png"))


if __name__ == "__main__":
    main()
