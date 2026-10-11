"""Renders the lasting status cells (rf258) and the core HUD's press states the way the game draws them, for review.

Every LastingStatus kind as a cell with its English name, then a mock scene: your own row (a resist, a guard, a shape,
a data boon), a taunted creature, the list over the one you look at, and the relic box with a hold filling its frame,
a kit's steps and an aim mark's reticle.

    python3 tools/preview_status_hud.py <out_dir>
"""
import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from preview_stack_hud import CELL, ELEMENT, G, cell  # noqa: E402
from PIL import Image  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
KINDS = ROOT / "src/main/java/com/jams/relicforge/core/ui/LastingStatus.java"
LANG = json.loads((ROOT / "src/main/resources/assets/relicforge/lang/en_us.json").read_text())


def kinds():
    out = []
    for m in re.finditer(r'^\s+[A-Z_]+\("(\w+)",\s*(?:"(\w+)",\s*)?(true|false)\)', KINDS.read_text(), re.M):
        out.append((m.group(1), m.group(2) or m.group(1), m.group(3) == "true"))
    return out


SAMPLE = {"resist": "fire", "immune": "fire", "weakness": "lightning", "raised": "Armor", "lowered": "Speed",
          "shape": "Wolf", "cover_blown": "Wolf", "reveal": "monsters", "boon": "Stoneskin"}


def name(sid):
    line = LANG["status.relicforge." + sid]
    return line.replace("%s", SAMPLE.get(sid, "")) if "%s" in line else line


def sheet(out):
    ks = kinds()
    cols = 4
    rows = (len(ks) + cols - 1) // cols
    g = G(cols * 150 + 8, rows * 30 + 8, (40, 44, 52, 255))
    palette = list(ELEMENT.values())
    for i, (sid, glyph, harmful) in enumerate(ks):
        x, y = 8 + (i % cols) * 150, 8 + (i // cols) * 30
        cell(g, x, y, glyph, palette[i % len(palette)], not harmful, 0, 0, 0, 0.4 + (i % 4) * 0.2)
        g.text(name(sid), x + CELL + 4, y + 7, 0xFFFFD0E0 if harmful else 0xFFFFF0C0)
    g.img.resize((g.img.width * 3, g.img.height * 3), Image.NEAREST).save(out / "status_cells.png")


def frame(g, x, y, size, share, colour):
    side = size - 1
    lit = round(side * 4 * max(0, min(1, share)))
    for k, (ax, ay, bx, by) in enumerate([(1, 0, 0, 0), (0, 1, 0, 0), (-1, 0, 0, 0), (0, -1, 0, 0)]):
        run = min(lit, side)
        if run <= 0:
            break
        if k == 0:
            g.fill(x, y, x + run, y + 1, colour)
        elif k == 1:
            g.fill(x + size - 1, y, x + size, y + run, colour)
        elif k == 2:
            g.fill(x + size - run, y + size - 1, x + size, y + size, colour)
        else:
            g.fill(x, y + size - run, x + 1, y + size, colour)
        lit -= run


def slot(g, x, y):
    g.fill(x, y, x + 22, y + 22, 0xFF0B0B10)
    g.fill(x + 1, y + 1, x + 21, y + 21, 0xFF6A5420)
    g.fill(x + 2, y + 2, x + 20, y + 20, 0xD0141218)
    g.fill(x + 1, y + 1, x + 21, y + 2, 0xFFFFD24A)
    g.fill(x + 1, y + 1, x + 2, y + 21, 0xFFE0B040)
    g.fill(x + 6, y + 6, x + 16, y + 16, 0xFF9A7AD8)  # the relic


def scene(out):
    W, H = 560, 250
    g = G(W, H, (92, 130, 70, 255))
    g.fill(0, 0, W, 130, 0xFF7FA8D8)
    g.fill(0, 130, W, H, 0xFF5E8A40)
    # a taunted creature, and one you look at (the list)
    ex, ey = 360, 80
    g.fill(ex - 6, ey, ex + 6, ey + 46, 0xFF3F7F3F)
    cell(g, ex - CELL // 2, ey - 26, "taunted", ELEMENT["fire"], False, 0, 0, 0, 0.6)
    tx, ty = 130, 78
    g.fill(tx - 6, ty + 30, tx + 6, ty + 70, 0xFF6A3A3A)
    rows = [("taunted", ELEMENT["fire"], "Taunted", 0.5), ("linked", ELEMENT["blood"], "Soul-linked", 0.8),
            ("weakness", ELEMENT["lightning"], "Weak to lightning", 0.3)]
    w = max(g.width(r[2]) for r in rows) + CELL + 6
    lx, ly = tx - w // 2, ty - len(rows) * (CELL + 1) + 22
    g.fill(lx - 3, ly - 3, lx + w + 3, ly + len(rows) * (CELL + 1) + 2, 0x90000000)
    for i, (icon, col, label, left) in enumerate(rows):
        y = ly + i * (CELL + 1)
        cell(g, lx, y, icon, col, False, 0, 0, 0, left)
        g.text(label, lx + CELL + 4, y + 7, 0xFFFFD0E0)
    # an aim mark's reticle on the ground, with its seconds
    mx, my = 470, 170
    for (a, b, c, d) in [(-6, 0, -3, 1), (4, 0, 7, 1), (0, -6, 1, -3), (0, 4, 1, 7), (0, 0, 1, 1)]:
        g.fill(mx + a, my + b, mx + c, my + d, 0xFFFFB040)
    g.text("3.4", mx - 8, my + 9, 0xFFFFB040)
    # hotbar, the core panel's relic box (a hold past ready, kit step 1 of 3), and your row above it
    hx = W // 2 - 91
    g.fill(hx, H - 22, hx + 182, H, 0xC0303030)
    px = W // 2 - 124 - 111
    slot(g, px, H - 22)
    frame(g, px, H - 22, 22, 1, 0x70FFFFFF)
    frame(g, px, H - 22, 22, 0.55, 0xFFFFD24A)
    for i in range(3):
        cx, cy = px + 22 - 4 - (2 - i) * 4, H - 22 + 3
        c = 0xFF6FE0FF if i < 1 else 0xFFFFFFFF if i == 1 else 0x80303848
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF0B0B10)
        g.fill(cx - 1, cy, cx + 2, cy + 1, c)
    g.fill(px + 2, H - 4, px + 20, H - 2, 0xC0000000)
    g.fill(px + 2, H - 4, px + 14, H - 2, 0xFF6FE0FF)
    g.fill(px + 24, H - 22, px + 111, H, 0xC0202028)
    g.text("mana / stamina", px + 30, H - 16, 0xFFAAAAAA, False)
    me = [("resist", ELEMENT["fire"], True, 0.7), ("guarded", ELEMENT["ice"], True, 0.4), ("shape", ELEMENT["earth"], True, 0.85),
          ("stoneskin", ELEMENT["earth"], True, 1.0)]
    for i, (icon, col, bl, left) in enumerate(me):
        cell(g, px + i * (CELL + 2), H - 22 - 6 - CELL, icon, col, bl, 0, 0, 0, left)
    g.text("In the shape of Wolf", px + 2 * (CELL + 2), H - 22 - 6 - CELL - 12, 0xFFFFE08A)
    g.img.resize((W * 3, H * 3), Image.NEAREST).save(out / "status_hud_scene.png")


if __name__ == "__main__":
    out = Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    out.mkdir(parents=True, exist_ok=True)
    sheet(out)
    scene(out)
