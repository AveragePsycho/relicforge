"""Renders the stack display (rf71) the way client/StackHud draws it, for review outside the game.

Reads the glyphs from core/ui/StackGlyphs.java and mirrors core/ui/StackCellArt (frame, glyph,
timer sweep, stack segments, count). Writes a glyph sheet and a mock HUD scene.

    python3 tools/preview_stack_hud.py <out_dir>
"""
import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/jams/relicforge/core/ui/StackGlyphs.java"


def load_glyphs():
    src = JAVA.read_text()
    out = {}
    for m in re.finditer(r'g\("(\w+)",[^\n]*\n((?:\s*"[.#+]{9}"[,)]\s*;?\s*\n)+)', src):
        out[m.group(1)] = re.findall(r'"([.#+]{9})"', m.group(2))
    return out


GLYPHS = load_glyphs()
CELL = 22


def argb(c):
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255, (c >> 24) & 255)


def tone(rgb, f):
    """Mirror of StackCellArt.tone: f > 0 mixes toward white, f < 0 toward black."""
    r, g, b = (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255
    if f >= 0:
        r, g, b = (int(v + (255 - v) * f) for v in (r, g, b))
    else:
        r, g, b = (int(v * (1 + f)) for v in (r, g, b))
    return 0xFF000000 | (r << 16) | (g << 8) | b


class G:
    """A tiny GuiGraphics: fill with alpha blending."""

    def __init__(self, w, h, bg):
        self.img = Image.new("RGBA", (w, h), bg)
        self.font = ImageFont.load_default()

    def fill(self, x0, y0, x1, y1, c):
        if x1 <= x0 or y1 <= y0:
            return
        layer = Image.new("RGBA", (x1 - x0, y1 - y0), argb(c))
        self.img.alpha_composite(layer, (x0, y0))

    def text(self, s, x, y, c=0xFFFFFFFF, shadow=True):
        d = ImageDraw.Draw(self.img)
        if shadow:
            d.text((x + 1, y + 1), s, fill=(60, 60, 60, 255), font=self.font)
        d.text((x, y), s, fill=argb(c), font=self.font)

    def width(self, s):
        return int(ImageDraw.Draw(self.img).textlength(s, font=self.font))


# Frame colours by side, as in StackHud.
FRAMES = {
    "blessing": (0xFF6A5420, 0xFFFFD24A, 0xFFE0B040),
    "harm": (0xFF4A1A34, 0xFFE0508A, 0xFFB83C70),
}


def glyph(g, x, y, rows, colour, scale):
    bright, deep = tone(colour, 0.35), tone(colour, -0.35)
    for r, row in enumerate(rows):
        for c, ch in enumerate(row):
            if ch == "#":
                g.fill(x + c * scale, y + r * scale, x + (c + 1) * scale, y + (r + 1) * scale, bright)
            elif ch == "+":
                g.fill(x + c * scale, y + r * scale, x + (c + 1) * scale, y + (r + 1) * scale, deep)


def cell(g, x, y, icon, colour, blessing, stacks, mx, threshold=0, left=1.0, ready=False, lit=False):
    base, top, side = FRAMES["blessing" if blessing else "harm"]
    if ready and lit:
        base, top, side = 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF
    g.fill(x, y, x + CELL, y + CELL, 0xFF0B0B10)
    g.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, base)
    g.fill(x + 2, y + 2, x + CELL - 2, y + CELL - 2, 0xE0141218)
    g.fill(x + 1, y + 1, x + CELL - 1, y + 2, top)
    g.fill(x + 1, y + 1, x + 2, y + CELL - 1, side)
    glyph(g, x + 2, y + 2, GLYPHS.get(icon, GLYPHS["stacks"]), colour, 2)
    # Timer: the cell darkens from the top as time runs out.
    h = round(18 * (1 - left))
    if h > 0:
        g.fill(x + 2, y + 2, x + CELL - 2, y + 2 + h, 0x90000000)
    if mx > 0:
        segs(g, x + 2, y + CELL - 4, 18, stacks, mx, threshold, colour)
        s = str(stacks)
        g.text(s, x + CELL - 1 - g.width(s), y + CELL - 13, 0xFFFFD24A if ready else 0xFFFFFFFF)


def segs(g, x, y, w, stacks, mx, threshold, colour):
    g.fill(x, y, x + w, y + 2, 0xC0000000)
    bright = tone(colour, 0.5)
    if mx <= 10:
        for i in range(mx):
            a = x + w * i // mx
            b = x + w * (i + 1) // mx - (1 if i < mx - 1 else 0)
            g.fill(a, y, b, y + 2, bright if i < stacks else 0x50FFFFFF)
    else:
        g.fill(x, y, x + round(w * stacks / mx), y + 2, bright)
    if 0 < threshold < mx:
        t = x + w * threshold // mx
        g.fill(t - 1, y - 1, t, y + 2, 0xFFFFFFFF)


ELEMENT = {"ice": 0x7FD8FF, "fire": 0xFF6A2A, "void": 0x8A4DFF, "blood": 0xC8102E, "earth": 0x9C7A4A,
           "lightning": 0xFFE14A, "necrotic": 0x7FBF5A, "water": 0x3A8DFF, "psychic": 0xFF6AD5}


def sheet(out):
    ids = list(GLYPHS)
    cols = 8
    rows = (len(ids) + cols - 1) // cols
    g = G(cols * 64 + 8, rows * 48 + 8, (40, 44, 52, 255))
    blessing = {"ward", "fervor", "quicken", "mend", "spite", "thirst", "keen", "shell", "poise", "radiance"}
    palette = list(ELEMENT.values())
    for i, gid in enumerate(ids):
        x, y = 8 + (i % cols) * 64, 8 + (i // cols) * 48
        cell(g, x, y, gid, palette[i % len(palette)], gid in blessing, 3 + i % 4, 6, 0, 0.35 + (i % 5) * 0.15)
        g.text(gid, x, y + 26, 0xFFDDDDDD, False)
    img = g.img.resize((g.img.width * 3, g.img.height * 3), Image.NEAREST)
    img.save(out / "stack_glyphs.png")


def scene(out):
    W, H = 520, 236
    g = G(W, H, (92, 130, 70, 255))
    # sky and ground
    g.fill(0, 0, W, 120, 0xFF7FA8D8)
    g.fill(0, 120, W, H, 0xFF5E8A40)
    # a zombie-ish enemy with its stacks over its head
    ex, ey = 300, 70
    g.fill(ex - 6, ey, ex + 6, ey + 12, 0xFF3F7F3F)
    g.fill(ex - 6, ey + 12, ex + 6, ey + 28, 0xFF2F5FA0)
    g.fill(ex - 6, ey + 28, ex + 6, ey + 46, 0xFF3A3A80)
    row = [("slow", ELEMENT["ice"], False, 5, 6, 0, 0.7, False), ("doom", ELEMENT["void"], False, 3, 8, 0, 0.4, False),
           ("cascade", ELEMENT["water"], False, 4, 6, 3, 0.8, False)]
    s = 0.75
    total = len(row) * (CELL + 2) - 2
    sx = ex - total * s / 2
    # scaled cells: draw at full size on a temp then resize
    tmp = G(total, CELL, (0, 0, 0, 0))
    for i, (icon, col, bl, st, mx, th, left, rdy) in enumerate(row):
        cell(tmp, i * (CELL + 2), 0, icon, col, bl, st, mx, th, left, rdy)
    small = tmp.img.resize((round(total * s), round(CELL * s)), Image.NEAREST)
    g.img.alpha_composite(small, (round(sx), ey - 22))

    # targeted enemy: the detailed list
    tx, ty = 110, 66
    g.fill(tx - 6, ty + 30, tx + 6, ty + 42, 0xFF3F7F3F)
    g.fill(tx - 6, ty + 42, tx + 6, ty + 58, 0xFF6A3A3A)
    lst = [("bleed", ELEMENT["blood"], "Weeping Ichor", 6, 6, 0, 0.9, True), ("shred", ELEMENT["earth"], "Rending Gravel", 2, 5, 0, 0.5, False),
           ("prison", ELEMENT["ice"], "Cryo-Prison", 0, 0, 0, 0.6, False)]
    rows = []
    for icon, col, name, st, mx, th, left, rdy in lst:
        label = name + (f"  {st}/{mx}" if mx else "")
        rows.append((icon, col, label, st, mx, th, left, rdy))
    w = max(g.width(r[2]) for r in rows) + CELL + 6
    lx, ly = tx - w // 2, ty - len(rows) * (CELL + 1) + 22
    g.fill(lx - 3, ly - 3, lx + w + 3, ly + len(rows) * (CELL + 1) + 2, 0x90000000)
    for i, (icon, col, label, st, mx, th, left, rdy) in enumerate(rows):
        y = ly + i * (CELL + 1)
        cell(g, lx, y, icon, col, False, st, mx, th, left, rdy, lit=True)
        g.text(label, lx + CELL + 4, y + 7, 0xFFFFD24A if rdy else 0xFFFFD0E0)

    # hotbar and core panel placeholders, then the player's own row above the panel
    hx = W // 2 - 91
    g.fill(hx, H - 22, hx + 182, H, 0xC0303030)
    for i in range(9):
        g.fill(hx + 1 + i * 20, H - 21, hx + 21 + i * 20 - 2, H - 1, 0xC0606060)
    px = W // 2 - 124 - 111
    g.fill(px, H - 22, px + 111, H, 0xC0202028)
    g.text("core panel", px + 26, H - 16, 0xFFAAAAAA, False)
    me = [("ward", ELEMENT["void"], True, 6, 6, 0, 0.85, True, None), ("radiance", ELEMENT["fire"], True, 2, 5, 0, 0.5, False, None),
          ("sting", ELEMENT["lightning"], False, 1, 4, 0, 0.95, False, "Stinging Spark")]
    for i, (icon, col, bl, st, mx, th, left, rdy, label) in enumerate(me):
        x = px + i * (CELL + 2)
        y = H - 22 - 4 - CELL - 2
        cell(g, x, y, icon, col, bl, st, mx, th, left, rdy, lit=True)
        if label:
            g.text(label, x, y - 12, 0xFFFF9AC0)
    g.img.resize((W * 3, H * 3), Image.NEAREST).save(out / "stack_hud_scene.png")


if __name__ == "__main__":
    out = Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    out.mkdir(parents=True, exist_ok=True)
    sheet(out)
    scene(out)
    print("glyphs:", len(GLYPHS))
