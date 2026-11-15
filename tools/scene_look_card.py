#!/usr/bin/env python3
"""Plan 04: a swatch card of every SceneLook (its body and accent sprites tinted in its own colours), read from
core/visual/SceneLook.java. Not a particle preview: it shows what each look is made of, side by side, so two looks
that read alike show up before anyone stands in game. Usage: python3 tools/scene_look_card.py <out.png>"""
import re, sys
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/jams/relicforge/core/visual/SceneLook.java"
TEX = ROOT / "src/main/resources/assets/relicforge/textures/particle"
LOOK = re.compile(r"^\s+([A-Z_]+)\(SceneSprite\.([A-Z]+), 0x([0-9A-F]{6}), 0x([0-9A-F]{6}), SceneSprite\.([A-Z]+), "
                  r"0x([0-9A-F]{6}), 0x([0-9A-F]{6}), ([0-9.]+)f, (\d+), (-?[0-9.]+)f, (true|false)\)", re.M)
S = 6  # pixel scale

def rgb(h): return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))

def frames(sprite):
    return sorted(TEX.glob(f"{sprite.lower()}_*.png"))

def tinted(path, colour):
    im = Image.open(path).convert("RGBA")
    out = Image.new("RGBA", im.size)
    px, po = im.load(), out.load()
    for y in range(im.height):
        for x in range(im.width):
            r, g, b, a = px[x, y]
            lum = (r + g + b) / 765
            po[x, y] = tuple(int(c * lum) for c in colour) + (a,)
    return out.resize((im.width * S, im.height * S), Image.NEAREST)

def main(out):
    looks = LOOK.findall(SRC.read_text())
    cell, pad = 16 * S, 10
    w = 220 + 8 * (cell + pad)
    h = 30 + len(looks) * (2 * cell + 3 * pad + 20)
    img = Image.new("RGB", (w, h), (30, 27, 24))
    d = ImageDraw.Draw(img)
    y = 14
    for name, body, bf, bt, acc, af, at, scale, life, grav, glows in looks:
        d.text((12, y), name, fill=(233, 223, 200))
        d.text((12, y + 14), f"scale {scale} life {life} grav {grav}{' glows' if glows == 'true' else ''}", fill=(154, 143, 124))
        for row, (sprite, a, b) in enumerate(((body, bf, bt), (acc, af, at))):
            ry = y + 32 + row * (cell + pad)
            d.text((12, ry + cell // 2 - 6), ("body " if row == 0 else "accent ") + sprite.lower(), fill=(176, 138, 72))
            d.rectangle((150, ry, 170, ry + cell // 2 - 2), fill=rgb(a))
            d.rectangle((150, ry + cell // 2 + 2, 170, ry + cell), fill=rgb(b))
            x = 200
            for f in frames(sprite)[:4]:
                for c in (a, b):
                    img.paste(tinted(f, rgb(c)), (x, ry), tinted(f, rgb(c)))
                    x += cell + pad
        y += 2 * cell + 3 * pad + 20 + 12
    img.save(out)
    print("wrote", out, len(looks), "looks")

if __name__ == "__main__":
    main(sys.argv[1])
