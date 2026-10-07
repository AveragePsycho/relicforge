"""Generates Relic Forge's particle sprites: white/greyscale shapes with alpha, tinted at runtime.
Run from the repo root: python tools/gen_particles.py"""
import json, math, os, random
from PIL import Image, ImageDraw, ImageFilter

OUT = 'src/main/resources/assets/relicforge/textures/particle'
DEF = 'src/main/resources/assets/relicforge/particles'
os.makedirs(OUT, exist_ok=True); os.makedirs(DEF, exist_ok=True)
SS = 8  # supersampling

def canvas(size):
    return Image.new('RGBA', (size * SS, size * SS), (0, 0, 0, 0))

def finish(im, size, blur=0):
    if blur: im = im.filter(ImageFilter.GaussianBlur(blur * SS))
    return im.resize((size, size), Image.LANCZOS)

def save(name, frames):
    files = []
    for i, im in enumerate(frames):
        fn = f'{name}_{i}'
        im.save(f'{OUT}/{fn}.png'); files.append(f'relicforge:{fn}')
    json.dump({'textures': files}, open(f'{DEF}/{name}.json', 'w'), indent=2)

def P(x, y, s): return (x * SS, y * SS)

def poly(d, pts, fill): d.polygon([(x * SS, y * SS) for x, y in pts], fill=fill)

def ellipse(d, x0, y0, x1, y1, fill=None, outline=None, width=1):
    d.ellipse([x0 * SS, y0 * SS, x1 * SS, y1 * SS], fill=fill, outline=outline, width=int(width * SS))

def line(d, pts, fill, width):
    d.line([(x * SS, y * SS) for x, y in pts], fill=fill, width=int(width * SS), joint='curve')

rng = random.Random(42)

# --- droplet: teardrops with a highlight --------------------------------------------------
frames = []
for i, (w, h, tilt) in enumerate([(6, 11, 0), (5, 9, 0.25), (7, 12, -0.2), (4.5, 8, 0.12)]):
    im = canvas(16); d = ImageDraw.Draw(im)
    cx, cy = 8, 8.5
    pts = []
    for k in range(60):
        t = k / 60 * 2 * math.pi
        x = w / 2 * math.sin(t) * math.sin(t / 2) ** 1.4
        y = -h / 2 * math.cos(t)
        pts.append((cx + x + tilt * -y, cy + y))
    poly(d, pts, (225, 225, 225, 255))
    ellipse(d, cx - w * 0.22 - 0.7, cy + h * 0.08, cx - w * 0.22 + 0.9, cy + h * 0.08 + 2.2, fill=(255, 255, 255, 255))
    frames.append(finish(im, 16, 0.12))
save('droplet', frames)

# --- flame: animated tongues, 6 frames (played with age) -------------------------------------
frames = []
for i in range(6):
    t = i / 5
    im = canvas(16); d = ImageDraw.Draw(im)
    scale = 1 - 0.5 * t
    for tongue, (dx, hh, ww, ph) in enumerate([(0, 13, 8, 0.0), (-2.2, 8, 4, 1.3), (2.4, 9, 4, 2.1)]):
        h = hh * scale; w = ww * scale; sway = math.sin(i * 1.3 + ph) * 1.4
        pts = []
        for k in range(31):
            u = k / 30
            half = w / 2 * math.sin(math.pi * (u * 0.85 + 0.15)) * (1 - u) ** 0.6
            pts.append((8 + dx * scale + sway * u ** 1.5 + half, 15 - u * h))
        for k in range(30, -1, -1):
            u = k / 30
            half = w / 2 * math.sin(math.pi * (u * 0.85 + 0.15)) * (1 - u) ** 0.6
            pts.append((8 + dx * scale + sway * u ** 1.5 - half, 15 - u * h))
        poly(d, pts, (190, 190, 190, int(255 * (1 - 0.35 * t))) if tongue else (210, 210, 210, int(255 * (1 - 0.3 * t))))
        if tongue == 0:
            inner = [(8 + dx + (x - 8 - dx) * 0.45, 15 - (15 - y) * 0.55) for x, y in pts]
            poly(d, inner, (255, 255, 255, 255))
    frames.append(finish(im, 16, 0.25))
save('flame', frames)

# --- ember: small hot specks --------------------------------------------------------------
frames = []
for i in range(3):
    im = canvas(8); d = ImageDraw.Draw(im)
    r = [1.6, 1.2, 2.0][i]
    ellipse(d, 4 - r, 4 - r, 4 + r, 4 + r, fill=(255, 255, 255, 255))
    frames.append(finish(im, 8, 0.35))
save('ember', frames)

# --- frost: snowflake, crystal, star shard --------------------------------------------------
frames = []
for i in range(4):
    im = canvas(16); d = ImageDraw.Draw(im)
    if i < 2:
        arms = 6
        for k in range(arms):
            a = k / arms * 2 * math.pi + i * 0.26
            x1, y1 = 8 + math.cos(a) * 6.5, 8 + math.sin(a) * 6.5
            line(d, [(8, 8), (x1, y1)], (240, 240, 255, 255), 1.1)
            for f in (0.45, 0.7):
                bx, by = 8 + math.cos(a) * 6.5 * f, 8 + math.sin(a) * 6.5 * f
                for sgn in (1, -1):
                    b = a + sgn * 0.7
                    line(d, [(bx, by), (bx + math.cos(b) * 1.8, by + math.sin(b) * 1.8)], (220, 230, 255, 255), 0.8)
        ellipse(d, 6.8, 6.8, 9.2, 9.2, fill=(255, 255, 255, 255))
    else:
        # faceted crystal
        pts = [(8, 1.5), (11.5, 6), (10, 14.5), (6, 14.5), (4.5, 6)] if i == 2 else [(8, 2), (13, 8), (8, 14), (3, 8)]
        poly(d, pts, (215, 215, 215, 255))
        poly(d, [pts[0], pts[1], (8, 9)], (255, 255, 255, 255))
    frames.append(finish(im, 16, 0.12))
save('frost', frames)

# --- shard: angular glass/stone splinters ---------------------------------------------------
frames = []
for i in range(3):
    im = canvas(16); d = ImageDraw.Draw(im)
    a = rng.uniform(0, math.pi)
    L, W = rng.uniform(5, 7), rng.uniform(1.6, 2.6)
    ca, sa = math.cos(a), math.sin(a)
    pts = [(8 + ca * L, 8 + sa * L), (8 - sa * W, 8 + ca * W), (8 - ca * L * 0.7, 8 - sa * L * 0.7), (8 + sa * W * 0.8, 8 - ca * W * 0.8)]
    poly(d, pts, (225, 225, 230, 255))
    poly(d, [pts[0], pts[3], (8, 8)], (255, 255, 255, 255))
    frames.append(finish(im, 16, 0.08))
save('shard', frames)

# --- rock: chunky rubble, shaded (rendered transparent, not additive) -----------------------
frames = []
for i in range(4):
    im = canvas(16); d = ImageDraw.Draw(im)
    n = rng.randint(6, 8); r0 = rng.uniform(5.5, 6.8)
    pts = []
    for k in range(n):
        a = k / n * 2 * math.pi + rng.uniform(-0.2, 0.2)
        r = r0 * rng.uniform(0.7, 1.05)
        pts.append((8 + math.cos(a) * r, 8 + math.sin(a) * r * 0.85))
    poly(d, pts, (150, 150, 150, 255))
    # lit top-left facets
    lit = [(x * 0.75 + 8 * 0.25 - 0.6, y * 0.75 + 8 * 0.25 - 0.8) for x, y in pts[n // 2:] + pts[:1]]
    poly(d, lit, (215, 215, 215, 255))
    line(d, pts + [pts[0]], (90, 90, 90, 255), 0.6)
    frames.append(finish(im, 16, 0.05))
save('rock', frames)

# --- bubble: rings with a glint --------------------------------------------------------------
frames = []
for i, r in enumerate([5.5, 4.2, 3.0]):
    im = canvas(16); d = ImageDraw.Draw(im)
    ellipse(d, 8 - r, 8 - r, 8 + r, 8 + r, fill=(255, 255, 255, 60), outline=(255, 255, 255, 255), width=0.9)
    ellipse(d, 8 - r * 0.55, 8 - r * 0.6, 8 - r * 0.15, 8 - r * 0.2, fill=(255, 255, 255, 255))
    frames.append(finish(im, 16, 0.1))
save('bubble', frames)

# --- arc: jagged lightning segments ---------------------------------------------------------
frames = []
for i in range(4):
    im = canvas(16); d = ImageDraw.Draw(im)
    pts = [(1.5, 8 + rng.uniform(-3, 3))]
    for k in range(1, 6):
        pts.append((1.5 + k * 2.6, 8 + rng.uniform(-4, 4)))
    line(d, pts, (200, 200, 255, 180), 2.4)
    line(d, pts, (255, 255, 255, 255), 1.0)
    if i % 2 == 0:
        b = pts[2]; line(d, [b, (b[0] + 2, b[1] + rng.choice([-4, 4]))], (255, 255, 255, 255), 0.7)
    frames.append(finish(im, 16, 0.15))
save('arc', frames)

# --- glyph: psychic runes ------------------------------------------------------------------
glyphs = [
    [[(4, 3), (8, 13), (12, 3)], [(5, 8), (11, 8)]],
    [[(8, 2), (8, 14)], [(4, 5), (12, 11)], [(12, 5), (4, 11)]],
    [[(4, 4), (12, 4), (8, 12), (4, 4)], [(8, 12), (8, 14)]],
    [[(4, 12), (4, 4), (12, 12), (12, 4)]],
    [[(5, 3), (11, 3)], [(8, 3), (8, 13)], [(5, 13), (11, 13)], [(8, 8), (12, 8)]],
    [[(3, 8), (8, 3), (13, 8), (8, 13), (3, 8)]],
]
frames = []
for g in glyphs:
    im = canvas(16); d = ImageDraw.Draw(im)
    for stroke in g: line(d, stroke, (255, 255, 255, 255), 1.3)
    if len(g) < 3: ellipse(d, 7, 7, 9, 9, fill=(255, 255, 255, 255))
    frames.append(finish(im, 16, 0.12))
save('glyph', frames)

# --- rift: void motes, a bright rim around a hollow ----------------------------------------
frames = []
for i in range(3):
    im = canvas(16); d = ImageDraw.Draw(im)
    r = [6, 5, 4][i]
    ellipse(d, 8 - r, 8 - r, 8 + r, 8 + r, outline=(255, 255, 255, 255), width=1.4)
    off = [1.5, -1.2, 0.8][i]
    ellipse(d, 8 - r + 1 + off, 8 - r + 1, 8 + r - 1 + off, 8 + r - 1, fill=(0, 0, 0, 0))
    frames.append(finish(im, 16, 0.25))
save('rift', frames)

# --- splatter: blood blobs with flecks -----------------------------------------------------
frames = []
for i in range(3):
    im = canvas(16); d = ImageDraw.Draw(im)
    r = rng.uniform(3.2, 4.2)
    pts = [(8 + math.cos(k / 14 * 2 * math.pi) * r * rng.uniform(0.75, 1.15),
            8 + math.sin(k / 14 * 2 * math.pi) * r * rng.uniform(0.75, 1.15)) for k in range(14)]
    poly(d, pts, (220, 220, 220, 255))
    for k in range(4):
        a = rng.uniform(0, 2 * math.pi); dd = rng.uniform(4.5, 6.5); s = rng.uniform(0.5, 1.1)
        x, y = 8 + math.cos(a) * dd, 8 + math.sin(a) * dd
        ellipse(d, x - s, y - s, x + s, y + s, fill=(220, 220, 220, 255))
    ellipse(d, 6, 6, 7.5, 7.5, fill=(255, 255, 255, 255))
    frames.append(finish(im, 16, 0.05))
save('splatter', frames)

# --- ripple: thin ring, for ground shockwaves and splashes (32px) --------------------------
frames = []
for i, w in enumerate([1.2, 2.2]):
    im = canvas(32); d = ImageDraw.Draw(im)
    ellipse(d, 2, 2, 30, 30, outline=(255, 255, 255, 255), width=w)
    frames.append(finish(im, 32, 0.4))
save('ripple', frames)

# --- crack: ground fractures, branching from the centre (32px) -----------------------------
frames = []
for i in range(3):
    im = canvas(32); d = ImageDraw.Draw(im)
    for k in range(rng.randint(4, 6)):
        a = rng.uniform(0, 2 * math.pi); x, y = 16, 16; w = 1.6
        pts = [(x, y)]
        for s in range(6):
            a += rng.uniform(-0.5, 0.5); step = rng.uniform(2.2, 2.6)
            x += math.cos(a) * step; y += math.sin(a) * step; pts.append((x, y))
            if rng.random() < 0.3:
                b = a + rng.choice([-1, 1]) * rng.uniform(0.6, 1.1)
                line(d, [(x, y), (x + math.cos(b) * 3, y + math.sin(b) * 3)], (230, 230, 230, 255), 0.7)
        line(d, pts, (255, 255, 255, 255), w)
    frames.append(finish(im, 32, 0.1))
save('crack', frames)

# --- puff: soft cloud with real alpha, for smoke and dust drawn solid (not additive) -----------
frames = []
for i in range(3):
    im = canvas(32); d = ImageDraw.Draw(im)
    for k in range(7):
        a = rng.uniform(0, 2 * math.pi); dist = rng.uniform(0, 6); r = rng.uniform(5, 8.5)
        x, y = 16 + math.cos(a) * dist, 16 + math.sin(a) * dist
        ellipse(d, x - r, y - r, x + r, y + r, fill=(255, 255, 255, 255))
    im = finish(im, 32, 2.2)
    alpha = im.getchannel('A')
    im = Image.new('RGBA', im.size, (255, 255, 255, 255)); im.putalpha(alpha)  # no dark fringe when drawn solid
    frames.append(im)
save('puff', frames)

# --- shockwave textures for the geometry renderer -------------------------------------------
GEO = 'src/main/resources/assets/relicforge/textures/vfx'
os.makedirs(GEO, exist_ok=True)

def radial(size, f):
    im = Image.new('RGBA', (size, size))
    px = im.load()
    for y in range(size):
        for x in range(size):
            r = math.hypot((x + 0.5) / size * 2 - 1, (y + 0.5) / size * 2 - 1)
            a = max(0.0, min(1.0, f(r)))
            px[x, y] = (255, 255, 255, int(a * 255))
    return im

radial(64, lambda r: (1 - r) ** 2.2 if r < 1 else 0).save(f'{GEO}/glow.png')
radial(128, lambda r: math.exp(-((r - 0.86) / 0.07) ** 2) + 0.35 * math.exp(-((r - 0.8) / 0.18) ** 2)).save(f'{GEO}/ring.png')

# beam: soft across V, streaky noise along U (scrolls along the beam)
W, H = 64, 32
im = Image.new('RGBA', (W, H)); px = im.load()
streaks = [rng.uniform(0.6, 1.0) for _ in range(W)]
for x in range(W):
    for y in range(H):
        v = (y + 0.5) / H * 2 - 1
        core = math.exp(-(v / 0.22) ** 2)
        body = math.exp(-(v / 0.6) ** 2) * (0.55 + 0.45 * math.sin(x / W * 2 * math.pi * 3 + v * 3) ** 2) * streaks[(x + int(v * 5)) % W]
        a = min(1, core + 0.7 * body)
        px[x, y] = (255, 255, 255, int(a * 255))
im.save(f'{GEO}/beam.png')

# noise: tileable cloudy noise for domes and fans
N = 64
base = [[rng.random() for _ in range(8)] for _ in range(8)]
im = Image.new('RGBA', (N, N)); px = im.load()
def smooth(t): return t * t * (3 - 2 * t)
for y in range(N):
    for x in range(N):
        val = 0; amp = 1; tot = 0
        for octave, cells in ((0, 4), (1, 8)):
            fx, fy = x / N * cells, y / N * cells
            ix, iy = int(fx), int(fy); tx, ty = smooth(fx - ix), smooth(fy - iy)
            g = lambda a, b, c=cells: base[(a % c) * (8 // c)][(b % c) * (8 // c)]
            v00, v10, v01, v11 = g(ix, iy), g(ix + 1, iy), g(ix, iy + 1), g(ix + 1, iy + 1)
            v = (v00 * (1 - tx) + v10 * tx) * (1 - ty) + (v01 * (1 - tx) + v11 * tx) * ty
            val += v * amp; tot += amp; amp *= 0.5
        a = 0.35 + 0.65 * (val / tot)
        px[x, y] = (255, 255, 255, int(a * 255))
im.save(f'{GEO}/noise.png')
print('ok')

# --- screen vignette for ScreenFx flashes ---------------------------------------------------
S = 256
im = Image.new('RGBA', (S, S)); px = im.load()
for y in range(S):
    for x in range(S):
        dx = (x + 0.5) / S * 2 - 1; dy = (y + 0.5) / S * 2 - 1
        d = max(abs(dx), abs(dy)) * 0.6 + math.hypot(dx, dy) * 0.4
        a = max(0, min(1, (d - 0.55) / 0.45)) ** 1.8
        px[x, y] = (255, 255, 255, int(a * 255))
im.save(f'{GEO}/vignette.png')

# --- conjured wall block: faceted crystal, tinted by element at runtime ----------------------
wr = random.Random(9)
im = Image.new('RGBA', (16, 16)); px = im.load()
pts = [(wr.uniform(0, 16), wr.uniform(0, 16)) for _ in range(7)]
shade = [wr.uniform(0.55, 0.95) for _ in pts]
for y in range(16):
    for x in range(16):
        ds = sorted(((x + 0.5 - qx) ** 2 + (y + 0.5 - qy) ** 2, i) for i, (qx, qy) in enumerate(pts))
        seam = math.sqrt(ds[1][0]) - math.sqrt(ds[0][0]) < 0.8
        rim = x in (0, 15) or y in (0, 15)
        v = 1.0 if (seam or rim) else shade[ds[0][1]]
        c = int(255 * v)
        px[x, y] = (c, c, c, 235 if rim else (210 if seam else 150))
im.save('src/main/resources/assets/relicforge/textures/block/relic_wall.png')
print('extras ok')

# --- leaf (rf94, verdant): small leaves with a midrib, a few shapes and turns ------------------
frames = []
for i, (w, h, ang) in enumerate([(5.5, 11, 0.3), (4.5, 9, -0.5), (6.5, 10, 1.1), (4, 8, -1.3)]):
    im = canvas(16); d = ImageDraw.Draw(im)
    cx, cy = 8, 8
    ca, sa = math.cos(ang), math.sin(ang)
    def rot(x, y): return (cx + x * ca - y * sa, cy + x * sa + y * ca)
    pts = []
    for k in range(48):
        t = k / 48 * 2 * math.pi
        x = w / 2 * math.sin(t) * (0.55 + 0.45 * math.cos(t)) * (1.15 if math.sin(t) > 0 else 1)
        y = -h / 2 * math.cos(t)
        pts.append(rot(x, y))
    poly(d, pts, (200, 200, 200, 255))
    line(d, [rot(0, -h / 2 + 0.6), rot(0, h / 2 + 1.2)], (255, 255, 255, 255), 0.7)
    for v in (-0.2, 0.15):
        line(d, [rot(0, v * h), rot(w * 0.3, v * h - 1.6)], (240, 240, 240, 255), 0.45)
        line(d, [rot(0, v * h + 1), rot(-w * 0.3, v * h - 0.6)], (240, 240, 240, 255), 0.45)
    frames.append(finish(im, 16, 0.06))
save('leaf', frames)

# --- conjured rampart block: opaque masonry, tinted by element at runtime -------------------
mr = random.Random(21)
im = Image.new('RGBA', (16, 16)); px = im.load()
for y in range(16):
    row = y // 4
    offset = 4 if row % 2 else 0
    for x in range(16):
        mortar = y % 4 == 3 or (x + offset) % 8 == 7
        if mortar:
            v = 120 + mr.randint(-6, 6)
        else:
            # Each brick gets its own tone, lit slightly from the top-left.
            brick = (row, ((x + offset) // 8))
            base = 190 + (hash(brick) % 5) * 8
            v = base + (8 if y % 4 == 0 else 0) - (6 if (x + offset) % 8 == 6 else 0) + mr.randint(-8, 8)
        v = max(0, min(255, v))
        px[x, y] = (v, v, v, 255)
im.save('src/main/resources/assets/relicforge/textures/block/relic_rampart.png')
print('rampart ok')
