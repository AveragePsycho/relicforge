#!/usr/bin/env python3
"""The advancement binder's textures (2026-10-20). Run from the repo root: python3 tools/gen_binder_textures.py

Writes, deterministically, into assets/relicforge/textures/gui/binder/ (drawn by client/advancement/BinderArt):
  - board.png: the binder's board, 264x152, drawn at the window's (-2, -1). Bookcloth with scuffed corners, a drop shadow,
    a transparent hole for the page (the vanilla inner area, 234x113 at 11,19), the three rings through punched holes,
    the page's edge shading and a dog-eared corner. The title label and the count are drawn at runtime.
  - bg_<divider>.png: each divider's paper as a seamless tile (graph paper, lined paper, cork, kraft field notes, a memo,
    green ledger rows, vellum). The binder tiles it at its own size. bg_<divider>_tile.png is a 16x16 version for the
    advancement JSON's background, since the plain vanilla screen always tiles that at 16x16.
  - stains.png: four coffee-cup rings and a drip at 4x (GUI 48x48 each, 192 px cells), blitted scaled down.
  - frames.png: 26x26 cells, columns task / goal / challenge / redacted, rows done / not yet. A task is a taped index
    card, a goal a rubber-stamp ring, a challenge a gold-foil seal; not yet = a pencil outline. Done ones carry a red tick.
  - dividers.png: 28x32 index-divider tabs, one column per divider colour, row 0 selected, row 1 behind.
  - toast.png: the 160x36 paper slip the binder's toast is written on.
  - doodles.png: 24x16 pencil margin doodles (a many-legged stick creature, an arrow, a smiley, a star).
The look was agreed from the mock in project files advancements/binder-mock/.
"""
import math
import os
import random

from PIL import Image, ImageDraw

OUT = 'src/main/resources/assets/relicforge/textures/gui/binder'

PAPER = 0xEFE6D0
INK_BLUE = 0x24418F
PENCIL = 0x6F6A62
RED_PEN = 0xC0302A
COFFEE = (104, 62, 30)
BOARD = 0x5B2C27
# Divider colours, in BinderArt.DIVIDERS order: workshop, relics, cornerstones, field, personnel, ledger, beyond, plenum,
# interstice (Nether/End step 7), incidents (secrets step 9).
DIVIDERS = [0xE8C987, 0x9CC7E0, 0xBBA6D9, 0xA8D5A2, 0xE6D36A, 0xE39A86, 0xD8D2C4, 0xD9844A, 0xB7C3CF, 0x8F8AA8]


def rgba(c, a=255):
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255, a)


def mix_rgb(a, b, t):
    out = 0
    for s in (0, 8, 16):
        ca, cb = a >> s & 255, b >> s & 255
        out |= int(round(ca + (cb - ca) * t)) << s
    return out


class Canvas:
    """Pixel canvas with alpha blending, in texture pixels."""
    def __init__(self, w, h, bg=(0, 0, 0, 0)):
        self.w, self.h = w, h
        self.img = Image.new('RGBA', (w, h), bg)

    def fill(self, x0, y0, x1, y1, c, a=255):
        x0, y0, x1, y1 = max(0, int(x0)), max(0, int(y0)), min(self.w, int(x1)), min(self.h, int(y1))
        if x1 <= x0 or y1 <= y0: return
        self.img.alpha_composite(Image.new('RGBA', (x1 - x0, y1 - y0), rgba(c, a)), (x0, y0))

    def px(self, x, y, c, a=255):
        self.fill(x, y, x + 1, y + 1, c, a)

    def clear(self, x0, y0, x1, y1):
        self.img.paste((0, 0, 0, 0), (x0, y0, x1, y1))

    def save(self, name):
        os.makedirs(OUT, exist_ok=True)
        self.img.save(f'{OUT}/{name}', optimize=True)
        if name.startswith('bg_'):
            # The plain vanilla screen always tiles a root's background as 16x16, so it gets its own 16x16 crop.
            # Square papers scale down (still seamless); the ledger's 48x8 rows are stacked and cut.
            w, h = self.img.size
            if w == h:
                tile = self.img.resize((16, 16), Image.LANCZOS)
            else:
                tall = Image.new('RGBA', (w, h * 2)); tall.paste(self.img, (0, 0)); tall.paste(self.img, (0, h))
                tile = tall.crop((0, 0, 16, 16))
            tile.save(f'{OUT}/{name[:-4]}_tile.png', optimize=True)


def noise(c, seed, amount, dark=(0, 0, 0), light=(255, 255, 255), density=1.0):
    rnd = random.Random(seed)
    for y in range(c.h):
        for x in range(c.w):
            if rnd.random() < density:
                v = rnd.random()
                if v < 0.5: c.px(x, y, (dark[0] << 16) | (dark[1] << 8) | dark[2], int(amount * (0.5 - v) * 2))
                else: c.px(x, y, (light[0] << 16) | (light[1] << 8) | light[2], int(amount * (v - 0.5) * 2))


def circle_px(c, cx, cy, r, col, a=255, thick=1.0, dashed=False):
    for j in range(int(cy - r - 2), int(cy + r + 3)):
        for i in range(int(cx - r - 2), int(cx + r + 3)):
            d = math.hypot(i + 0.5 - cx, j + 0.5 - cy)
            if abs(d - r) <= thick / 2 + 0.25:
                if dashed and int((math.atan2(j - cy, i - cx) + math.pi) / (2 * math.pi) * 24) % 2: continue
                c.px(i, j, col, a)


def disc_px(c, cx, cy, r, col, a=255):
    for j in range(int(cy - r - 1), int(cy + r + 2)):
        for i in range(int(cx - r - 1), int(cx + r + 2)):
            if math.hypot(i + 0.5 - cx, j + 0.5 - cy) <= r: c.px(i, j, col, a)


def inside(poly, x, y):
    n, ins = len(poly), False
    for i in range(n):
        (x1, y1), (x2, y2) = poly[i], poly[(i + 1) % n]
        if (y1 > y) != (y2 > y) and x < (x2 - x1) * (y - y1) / (y2 - y1) + x1: ins = not ins
    return ins


def star_points(cx, cy, r_out, r_in, n=5, rot=-math.pi / 2):
    return [(cx + (r_out if k % 2 == 0 else r_in) * math.cos(rot + k * math.pi / n),
             cy + (r_out if k % 2 == 0 else r_in) * math.sin(rot + k * math.pi / n)) for k in range(n * 2)]


def tape(c, x, y, w, h, a=150):
    c.fill(x, y, x + w, y + h, 0xE9DDB4, a)
    for i in range(0, h, 2):
        c.px(x - 1, y + i, 0xE9DDB4, a // 2); c.px(x + w, y + i + 1, 0xE9DDB4, a // 2)


def tick(c, x, y, col=RED_PEN):
    for dx, dy in ((0, 2), (1, 3), (2, 4), (3, 3), (4, 2), (5, 1), (6, 0)):
        c.px(x + dx, y + dy, col)
        if dx >= 2: c.px(x + dx, y + dy + 1, col, 140)


def dashed_rect(c, x, y, w, h, col, a=200):
    for i in range(0, w, 3):
        c.fill(x + i, y, x + min(i + 2, w), y + 1, col, a); c.fill(x + i, y + h - 1, x + min(i + 2, w), y + h, col, a)
    for i in range(0, h, 3):
        c.fill(x, y + i, x + 1, y + min(i + 2, h), col, a); c.fill(x + w - 1, y + i, x + w, y + min(i + 2, h), col, a)


# ---------------------------------------------------------------------------------------------------------- frames
def frame(c, kind, done, x, y):
    cx, cy = x + 13, y + 13
    if kind == 'task':
        if done:
            c.fill(x + 3, y + 4, x + 25, y + 26, 0x3A2A1A, 60)
            c.fill(x + 2, y + 3, x + 24, y + 25, 0xFBF8EE)
            c.fill(x + 2, y + 7, x + 24, y + 8, 0xD9746E, 170)
            for ly in (12, 16, 20): c.fill(x + 3, y + ly, x + 23, y + ly + 1, 0x86A3CF, 90)
            tape(c, x + 8, y + 1, 10, 4)
        else:
            dashed_rect(c, x + 2, y + 3, 22, 22, PENCIL, 190)
    elif kind == 'goal':
        if done:
            disc_px(c, cx, cy, 12.2, 0xF4EEDD)
            circle_px(c, cx, cy, 11.6, INK_BLUE, 225, 1.4)
            circle_px(c, cx, cy, 9.4, INK_BLUE, 170, 0.9)
            rnd = random.Random(7)
            for _ in range(22):
                a = rnd.uniform(0, 2 * math.pi); r = rnd.choice((11.6, 9.4))
                c.px(int(cx + r * math.cos(a)), int(cy + r * math.sin(a)), 0xF4EEDD)
        else:
            circle_px(c, cx, cy, 11.4, PENCIL, 190, 1.0, dashed=True)
    elif kind == 'challenge':
        if done:
            for dx in (-5, 3):
                c.fill(cx + dx, cy + 6, cx + dx + 3, cy + 13, 0xB0282A)
            seal = [(cx + (12.4 if k % 2 == 0 else 11) * math.cos(k * math.pi / 16),
                     cy + (12.4 if k % 2 == 0 else 11) * math.sin(k * math.pi / 16)) for k in range(32)]
            for j in range(y, y + 26):
                for i in range(x, x + 26):
                    if inside(seal, i + 0.5, j + 0.5):
                        d = math.hypot(i + 0.5 - cx, j + 0.5 - cy)
                        col = 0xE8B83A if d < 9 else 0xC9932A
                        if (i - x) + (j - y) < 18 and d < 9: col = 0xF4D46A
                        c.px(i, j, col)
            circle_px(c, cx, cy, 9.2, 0x9A6A1C, 255, 0.8)
        else:
            pts = star_points(cx, cy, 12.5, 5.8)
            for j in range(y, y + 26):
                for i in range(x, x + 26):
                    a_in = inside(pts, i + 0.5, j + 0.5)
                    b_in = all(inside(pts, i + 0.5 + dx, j + 0.5 + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                    if a_in and not b_in and (i + j) % 3: c.px(i, j, PENCIL, 200)
    else:  # redacted: a black bar over a card, and a paper clip
        c.fill(x + 3, y + 4, x + 25, y + 26, 0x3A2A1A, 50)
        c.fill(x + 2, y + 3, x + 24, y + 25, 0xF3EEDF)
        for ly in (8, 13, 18): c.fill(x + 4, y + ly, x + 22 - (ly % 7), y + ly + 3, 0x141210)
        if not done:
            pass
    if done and kind in ('task', 'goal'):
        tick(c, x + 19, y + 19)


def frames():
    c = Canvas(26 * 4, 26 * 2)
    for col, kind in enumerate(('task', 'goal', 'challenge', 'redacted')):
        for row, done in enumerate((True, False)):
            frame(c, kind, done, col * 26, row * 26)
    c.save('frames.png')


# ---------------------------------------------------------------------------------------------------------- board
def ring(c, x, y):
    disc_px(c, x + 9.5, y + 3.5, 3.6, 0xF7F2E2)
    circle_px(c, x + 9.5, y + 3.5, 3.6, 0xD8CDB4, 255, 0.8)
    disc_px(c, x + 9.5, y + 3.5, 1.9, 0x1E140E)
    c.fill(x - 1, y + 1, x + 10, y + 3, 0x8C9096)
    c.fill(x - 1, y + 1, x + 10, y + 2, 0xE6E9EE)
    c.fill(x - 2, y + 2, x - 1, y + 6, 0x8C9096)
    c.fill(x - 1, y + 5, x + 4, y + 7, 0x6E7278)
    c.fill(x + 8, y + 2, x + 10, y + 4, 0xB9BDC3)


def board():
    W, H = 264, 152
    c = Canvas(W, H)
    x, y, w, h = 0, 0, 256, 143
    c.fill(x + 3, y + 4, x + w + 3, y + h + 4, 0x000000, 110)
    c.clear(x, y, x + w, y + h)
    c.fill(x, y, x + w, y + h, mix_rgb(BOARD, 0x000000, 0.35))
    c.fill(x + 1, y + 1, x + w - 1, y + h - 1, BOARD)
    rnd = random.Random(3)
    for _ in range(int(w * h / 9)):
        c.px(x + 1 + rnd.randrange(w - 2), y + 1 + rnd.randrange(h - 2), 0x000000 if rnd.random() < .5 else 0xFFFFFF, rnd.randrange(10, 24))
    for sx, sy in ((x, y), (x + w - 4, y), (x, y + h - 4), (x + w - 4, y + h - 4)):
        for i in range(4):
            for j in range(4):
                if rnd.random() < 0.6: c.px(sx + i, sy + j, mix_rgb(BOARD, 0xD8C6A8, 0.45))
    c.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFFFFFF, 28)
    # the page hole: the vanilla inner area (9,18 of the window) is at (11,19) here
    IX, IY = 11, 19
    c.clear(IX, IY, IX + 234, IY + 113)
    for k in range(4): c.fill(IX, IY + k, IX + 234, IY + k + 1, 0x6B4A20, 40 - k * 10)
    for k in range(3): c.fill(IX + 234 - k - 1, IY, IX + 234 - k, IY + 113, 0x6B4A20, 34 - k * 10)
    for ry in (IY + 14, IY + 52, IY + 90): ring(c, IX - 7, ry)
    # the dog-eared bottom-right corner: the board shows through the folded-back triangle, the fold lies on the page
    for k in range(9):
        for m in range(9 - k):
            c.px(IX + 234 - 9 + k + m, IY + 113 - 1 - k, BOARD if m > 0 else 0x2E1A12)
    for k in range(9):
        for m in range(k + 1): c.px(IX + 234 - 9 + m, IY + 113 - 9 + k, 0xE0D4B8 if m < k else 0xBFAF8E)
    c.save('board.png')


# ---------------------------------------------------------------------------------------------------------- papers
def paper_graph():
    c = Canvas(32, 32, rgba(PAPER)); noise(c, 11, 18)
    for i in range(0, 32, 8):
        c.fill(i, 0, i + 1, 32, 0x7FA6C8, 120 if i == 0 else 70); c.fill(0, i, 32, i + 1, 0x7FA6C8, 120 if i == 0 else 70)
    c.save('bg_workshop.png')


def paper_ruled():
    c = Canvas(36, 36, rgba(PAPER)); noise(c, 12, 18)
    for i in range(0, 36, 9): c.fill(0, i, 36, i + 1, 0x86A3CF, 150)
    c.save('bg_relics.png')


def paper_cork():
    c = Canvas(32, 32, rgba(0x9C7650)); rnd = random.Random(13)
    for _ in range(260):
        c.px(rnd.randrange(32), rnd.randrange(32), rnd.choice((0x6E4E30, 0xB89068, 0x80603E, 0xC8A27A)), rnd.randrange(120, 230))
    c.save('bg_cornerstones.png')


def paper_kraft():
    c = Canvas(40, 40, rgba(0xC9A97A)); noise(c, 14, 34, dark=(80, 50, 20), light=(240, 220, 180))
    for i in range(0, 40, 10): c.fill(0, i, 40, i + 1, 0x8E6E44, 90)
    c.save('bg_field.png')


def paper_memo():
    c = Canvas(36, 36, rgba(0xF1E39B)); noise(c, 15, 22, dark=(90, 80, 30))
    for i in range(0, 36, 9): c.fill(0, i, 36, i + 1, 0xB9A65A, 110)
    c.save('bg_personnel.png')


def paper_ledger():
    c = Canvas(48, 8, rgba(0xE9F0DE)); noise(c, 16, 14)
    c.fill(0, 0, 48, 1, 0x8AB894, 120)
    c.fill(0, 0, 1, 8, 0x5E9A6A, 150)
    c.save('bg_ledger.png')


def paper_vellum():
    c = Canvas(64, 64, rgba(0xE9E2CC)); noise(c, 17, 16, dark=(120, 100, 60))
    rnd = random.Random(18)
    for _ in range(40):  # fibres
        x, y, ln = rnd.randrange(64), rnd.randrange(64), rnd.randrange(3, 9)
        for k in range(ln): c.px((x + k) % 64, (y + k // 3) % 64, 0xC9BC98, 70)
    c.save('bg_beyond.png')


def paper_blueprint():
    """The Plenum: a plant drawing on singed buff paper, a pipe run and a flange in faded red."""
    c = Canvas(32, 32, rgba(0xE3CFA6)); noise(c, 21, 22, dark=(110, 60, 20), light=(250, 230, 190))
    c.fill(0, 13, 32, 14, 0xA4472E, 90); c.fill(0, 18, 32, 19, 0xA4472E, 90)
    c.fill(15, 11, 17, 21, 0xA4472E, 70)
    rnd = random.Random(22)
    for _ in range(14):  # scorch flecks
        c.px(rnd.randrange(32), rnd.randrange(32), 0x5A3418, rnd.randrange(60, 140))
    c.save('bg_plenum.png')


def paper_tracing():
    """The Interstice: grey tracing paper with a fine dot lattice and one taut line across it."""
    c = Canvas(40, 40, rgba(0xDCE1E6)); noise(c, 23, 12, dark=(70, 80, 95))
    for j in range(0, 40, 5):
        for i in range(0, 40, 5): c.px(i, j, 0x7D8A99, 120)
    for i in range(40): c.px(i, (i * 2) // 5 % 40, 0x5B6B80, 80)
    c.save('bg_interstice.png')


def paper_carbon():
    """Incidents (secrets step 9): a carbon copy of an incident form, pale violet, typed rules and a blacked-out field."""
    c = Canvas(32, 32, rgba(0xE4E1EC)); noise(c, 29, 12, dark=(60, 50, 90))
    for y in (7, 15, 23, 31): c.fill(0, y, 32, y + 1, 0x7A70A0, 70)
    c.fill(3, 10, 19, 13, 0x2A2438, 150)  # a redaction bar
    c.fill(22, 2, 23, 32, 0x7A70A0, 40)
    c.save('bg_incidents.png')


# ---------------------------------------------------------------------------------------------------------- stains
def coffee_ring(img, cx, cy, R, seed, strength=1.0, gaps=1, scale=4):
    """A cup ring: a darker rim (the coffee-ring effect), a faint wash inside, a wobble and a gap where the cup lifted."""
    rnd = random.Random(seed)
    lp = img.load()
    gap_list = [(rnd.uniform(0, 2 * math.pi), rnd.uniform(0.4, 1.1)) for _ in range(gaps)]
    wob = [(rnd.uniform(0, 2 * math.pi), rnd.uniform(0.6, 2.2), k) for k in (2, 3, 5, 7)]
    S = scale
    for j in range(img.height):
        for i in range(img.width):
            dx, dy = i - cx, j - cy
            d = math.hypot(dx, dy)
            a = math.atan2(dy, dx)
            rr = R + sum(amp * S * 0.35 * math.sin(k * a + ph) for ph, amp, k in wob)
            t = d - rr
            al = math.exp(-(t / (1.3 * S)) ** 2) * 0.55 + math.exp(-((t + 2.2 * S) / (2.0 * S)) ** 2) * 0.18
            if d < rr - 2 * S: al += 0.08
            for ga, gw in gap_list:
                da = abs((a - ga + math.pi) % (2 * math.pi) - math.pi)
                if da < gw: al *= (da / gw) ** 2
            al *= strength
            if al > 0.01:
                lp[i, j] = (COFFEE[0], COFFEE[1], COFFEE[2], int(min(1, al) * 255))


def stains():
    cell = 192
    img = Image.new('RGBA', (cell * 5, cell), (0, 0, 0, 0))
    for k, (r, seed, gaps) in enumerate(((19, 11, 1), (17, 12, 2), (20, 21, 1), (16, 33, 2))):
        sub = Image.new('RGBA', (cell, cell), (0, 0, 0, 0))
        coffee_ring(sub, cell / 2, cell / 2, r * 4, seed, 0.9, gaps)
        img.alpha_composite(sub, (k * cell, 0))
    sub = Image.new('RGBA', (cell, cell), (0, 0, 0, 0)); d = ImageDraw.Draw(sub, 'RGBA'); rnd = random.Random(5)
    for _ in range(7):  # a drip and its splashes
        x, y, r = rnd.uniform(40, 150), rnd.uniform(40, 150), rnd.uniform(6, 22)
        a = int(rnd.uniform(50, 100))
        d.ellipse((x - r, y - r, x + r, y + r), fill=COFFEE + (a,))
        d.ellipse((x - r * .6, y - r * .6, x + r * .6, y + r * .6), fill=COFFEE + (a // 2,))
    img.alpha_composite(sub, (4 * cell, 0))
    os.makedirs(OUT, exist_ok=True)
    img.save(f'{OUT}/stains.png', optimize=True)


# ---------------------------------------------------------------------------------------------------------- tabs
def divider(c, x, y, colour, selected):
    top = y + (0 if selected else 4)
    shade = colour if selected else mix_rgb(colour, 0x6B5A44, 0.25)
    c.fill(x + 3, top + 1, x + 27, y + 32, 0x1A120A, 90)
    c.fill(x + 2, top + 2, x + 26, y + 32, shade)
    c.fill(x + 1, top + 4, x + 2, y + 32, shade); c.fill(x + 26, top + 4, x + 27, y + 32, shade)
    c.fill(x + 3, top + 1, x + 25, top + 2, shade)
    c.fill(x + 2, top + 2, x + 26, top + 3, 0xFFFFFF, 60)
    c.fill(x + 5, top + 6, x + 23, top + 24, 0xFFFFFF, 70)
    c.fill(x + 5, top + 6, x + 23, top + 7, 0xFFFFFF, 120)
    if not selected: c.fill(x + 1, y + 28, x + 27, y + 32, 0x000000, 50)


def dividers():
    c = Canvas(28 * len(DIVIDERS), 64)
    for i, col in enumerate(DIVIDERS):
        divider(c, i * 28, 0, col, True)
        divider(c, i * 28, 32, col, False)
    c.save('dividers.png')


# ---------------------------------------------------------------------------------------------------------- toast, doodles
def toast():
    c = Canvas(160, 36)
    c.fill(2, 3, 160, 36, 0x000000, 70)
    c.clear(0, 0, 160, 32)
    c.fill(0, 0, 160, 32, 0xFBF8EE)
    noise(c, 19, 10)
    for ly in (12, 21, 30): c.fill(0, ly, 160, ly + 1, 0x86A3CF, 110)
    c.fill(24, 0, 25, 32, 0xD9746E, 170)
    for k in range(0, 160, 4): c.clear(k, 31, k + 2, 32)  # torn bottom edge
    tape(c, 70, 0, 18, 4)
    c.save('toast.png')


def doodles():
    c = Canvas(24 * 4, 16)
    P = PENCIL
    # 0: a stick creature with too many legs
    x, y = 4, 5
    for i in range(9): c.px(x + i, y + 3, P, 210)
    for i in range(3): c.px(x + 9 + i, y + 2 - (i // 2), P, 210)
    circle_px(c, x + 13, y + 1, 1.6, P, 210, 0.8)
    for k, lx in enumerate((1, 3, 5, 7)):
        c.px(x + lx, y + 4, P, 210); c.px(x + lx - (k % 2), y + 5, P, 210); c.px(x + lx - (k % 2), y + 6, P, 210)
    # 1: a curly arrow
    for i in range(14): c.px(24 + 4 + i, 8 + int(2 * math.sin(i / 2.2)), P, 210)
    for i in range(4): c.px(24 + 17 - i, 8 - i + 1, P, 210); c.px(24 + 17 - i, 8 + i + 1, P, 210)
    # 2: a smiley
    circle_px(c, 48 + 12, 8, 5.5, P, 210, 0.9)
    c.px(48 + 10, 6, P); c.px(48 + 14, 6, P)
    for i in range(-2, 3): c.px(48 + 12 + i, 10 + (1 if abs(i) < 2 else 0), P, 210)
    # 3: a star
    pts = star_points(72 + 12, 8, 6.5, 2.8)
    for j in range(16):
        for i in range(72, 96):
            a_in = inside(pts, i + .5, j + .5)
            b_in = all(inside(pts, i + .5 + dx, j + .5 + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            if a_in and not b_in: c.px(i, j, P, 210)
    c.save('doodles.png')


if __name__ == '__main__':
    frames(); board(); stains(); dividers(); toast(); doodles()
    paper_graph(); paper_ruled(); paper_cork(); paper_kraft(); paper_memo(); paper_ledger(); paper_vellum()
    paper_blueprint(); paper_tracing(); paper_carbon()
    print('binder textures written to', OUT)
