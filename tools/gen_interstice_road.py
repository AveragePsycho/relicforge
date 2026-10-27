"""Nether/End expansion step 6: Lattice Filings, cut from the Blight's plating on the Strands (design 4.5, 5.2).
A small pile of dark lattice shavings, lit blue at the cut edges.

Run from the repo root: python3 tools/gen_interstice_road.py
"""
import json, random
from PIL import Image

ROOT = "src/main/resources/assets/relicforge"


def filings():
    r = random.Random(61)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    # a low heap of slivers, each a short diagonal of lattice grey with one lit end
    for n in range(22):
        x = r.randint(3, 11)
        y = r.randint(7, 12) if n > 5 else r.randint(9, 12)
        length = r.randint(2, 4)
        dx = r.choice((1, -1))
        for i in range(length):
            xx, yy = x + i * dx, y - (i // 2)
            if 1 <= xx <= 14 and 1 <= yy <= 14:
                k = r.uniform(0.85, 1.15)
                px[xx, yy] = (int(52 * k), int(62 * k), int(78 * k), 255)
        ex, ey = x + (length - 1) * dx, y - ((length - 1) // 2)
        if 1 <= ex <= 14 and 1 <= ey <= 14 and r.random() < 0.55:
            px[ex, ey] = (90, 190, 255, 255)
    # shadow under the heap
    for x in range(3, 13):
        if px[x, 13][3] == 0:
            px[x, 13] = (20, 22, 28, 160)
    return img


def main():
    filings().save(f"{ROOT}/textures/item/lattice_filings.png")
    with open(f"{ROOT}/models/item/lattice_filings.json", "w") as f:
        json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "relicforge:item/lattice_filings"}}, f, indent=2)
        f.write("\n")
    print("filings written")


if __name__ == "__main__":
    main()
