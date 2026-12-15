"""Status effect icons for Relic Forge's effects (18x18). Run from the repo root: python tools/gen_effect_icons.py"""
import os
from PIL import Image, ImageDraw

OUT = 'src/main/resources/assets/relicforge/textures/mob_effect'
os.makedirs(OUT, exist_ok=True)
S = 8  # supersample

def icon(name, color, draw_fn):
    im = Image.new('RGBA', (18 * S, 18 * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    dark = tuple(max(0, int(c * 0.35)) for c in color) + (255,)
    draw_fn(d, color + (255,), dark)
    im = im.resize((18, 18), Image.LANCZOS)
    im.save(f'{OUT}/{name}.png')

def P(*pts): return [(x * S, y * S) for x, y in pts]

def vulnerable(d, c, k):   # cracked shield
    d.polygon(P((3, 2), (15, 2), (15, 9), (9, 16), (3, 9)), fill=k)
    d.polygon(P((4, 3), (14, 3), (14, 8.6), (9, 14.6), (4, 8.6)), fill=c)
    d.line(P((9, 3), (7.5, 7), (10, 9), (8, 14)), fill=k, width=int(1.4 * S))

def marked(d, c, k):       # crosshair
    d.ellipse(P((2.5, 2.5), (15.5, 15.5)), outline=c, width=int(1.6 * S))
    for a, b in [((9, 1), (9, 6)), ((9, 12), (9, 17)), ((1, 9), (6, 9)), ((12, 9), (17, 9))]:
        d.line(P(a, b), fill=c, width=int(1.6 * S))
    d.ellipse(P((7.5, 7.5), (10.5, 10.5)), fill=c)

def shredded(d, c, k):     # torn plate
    d.polygon(P((3, 3), (15, 3), (15, 15), (3, 15)), fill=k)
    d.polygon(P((4, 4), (14, 4), (14, 7), (11, 9), (14, 11), (14, 14), (4, 14), (4, 11), (7, 9), (4, 7)), fill=c)

def rooted(d, c, k):       # roots grasping
    d.rectangle(P((2, 13), (16, 16)), fill=k)
    for x in (5, 9, 13):
        d.line(P((x, 13), (x - 1.5, 9), (x + 0.5, 5), (x - 0.5, 2.5)), fill=c, width=int(1.5 * S))

def disarmed(d, c, k):     # broken blade
    d.line(P((3, 15), (8, 10)), fill=c, width=int(2.2 * S))
    d.line(P((10, 8), (15, 3)), fill=c, width=int(2.2 * S))
    d.line(P((4, 10), (8, 14)), fill=k, width=int(1.6 * S))

def time_slowed(d, c, k):  # hourglass
    d.polygon(P((4, 2), (14, 2), (9, 9), (14, 16), (4, 16), (9, 9)), fill=c)
    d.polygon(P((6, 3.5), (12, 3.5), (9, 7.5)), fill=k)
    d.polygon(P((9, 12), (12.5, 14.8), (5.5, 14.8)), fill=k)

def feared(d, c, k):       # wide eye
    d.ellipse(P((1.5, 4.5), (16.5, 13.5)), fill=c)
    d.ellipse(P((6.5, 6.5), (11.5, 11.5)), fill=k)
    d.ellipse(P((8, 7.5), (9.5, 9)), fill=(255, 255, 255, 255))

def confused(d, c, k):     # spiral
    d.arc(P((2, 2), (16, 16)), 0, 300, fill=c, width=int(1.6 * S))
    d.arc(P((5, 5), (13, 13)), 120, 420, fill=c, width=int(1.6 * S))
    d.ellipse(P((8, 8), (10, 10)), fill=c)

def puppeted(d, c, k):     # strings
    d.line(P((2, 2), (16, 2)), fill=k, width=int(1.6 * S))
    for x0, x1, y in [(5, 6, 11), (9, 9, 7), (13, 12, 11)]:
        d.line(P((x0, 2), (x1, y)), fill=c, width=int(1 * S))
    d.ellipse(P((7, 6), (11, 10)), fill=c)
    d.line(P((9, 10), (9, 14)), fill=c, width=int(1.6 * S))
    d.line(P((9, 14), (6.5, 17)), fill=c, width=int(1.4 * S)); d.line(P((9, 14), (11.5, 17)), fill=c, width=int(1.4 * S))
    d.line(P((6, 11), (12, 11)), fill=c, width=int(1.4 * S))

def mirrored(d, c, k):     # mirror with glint
    d.ellipse(P((3, 1.5), (15, 16.5)), fill=k)
    d.ellipse(P((4.2, 2.7), (13.8, 15.3)), fill=c)
    d.line(P((6.5, 6), (9, 3.8)), fill=(255, 255, 255, 255), width=int(1.3 * S))
    d.line(P((6.5, 9), (11.5, 4.5)), fill=(255, 255, 255, 200), width=int(1 * S))

def stunned(d, c, k):      # three stars circling a dizzy head
    import math
    d.ellipse(P((5, 7), (13, 15)), fill=k)
    d.ellipse(P((6, 8), (12, 14)), fill=c)
    d.arc(P((1.5, 1.5), (16.5, 8.5)), 200, 340, fill=c, width=int(1 * S))
    for cx, cy in [(3.5, 5), (9, 2.2), (14.5, 5)]:
        pts = []
        for i in range(10):
            a = -math.pi / 2 + i * math.pi / 5
            r = 2.0 if i % 2 == 0 else 0.85
            pts.append((cx + math.cos(a) * r, cy + math.sin(a) * r))
        d.polygon(P(*pts), fill=c, outline=k)

def shrunk(d, c, k):       # a small figure with arrows pressing in
    d.ellipse(P((7.6, 6.6), (10.4, 9.4)), fill=c)
    d.rectangle(P((7.8, 9.5), (10.2, 13)), fill=c)
    for (x0, y0, x1, y1) in [(1, 1, 5, 5), (17, 1, 13, 5), (1, 17, 5, 13), (17, 17, 13, 13)]:
        d.line(P((x0, y0), (x1, y1)), fill=k, width=int(1.6 * S))
        d.polygon(P((x1, y1), (x1 - (x1 - x0) * 0.6, y1), (x1, y1 - (y1 - y0) * 0.6)), fill=k)

def grown(d, c, k):        # a big figure with arrows pushing out
    d.ellipse(P((6, 1.5), (12, 7.5)), fill=c)
    d.rectangle(P((5.5, 8), (12.5, 16.5)), fill=c)
    for (x0, y0, x1, y1) in [(4, 4, 1, 1), (14, 4, 17, 1), (4, 14, 1, 17), (14, 14, 17, 17)]:
        d.line(P((x0, y0), (x1, y1)), fill=k, width=int(1.4 * S))

for name, col, fn in [
    ('vulnerable', (0x9A, 0x3C, 0xFF), vulnerable), ('marked', (0xFF, 0xD0, 0x40), marked),
    ('shredded', (0xB0, 0x8A, 0x5A), shredded), ('rooted', (0x7B, 0x5A, 0x3A), rooted),
    ('disarmed', (0xA8, 0xA8, 0xB0), disarmed), ('time_slowed', (0x55, 0xAA, 0xFF), time_slowed),
    ('feared', (0xC8, 0xB8, 0xE0), feared), ('confused', (0xC0, 0x80, 0xFF), confused),
    ('puppeted', (0xE0, 0x40, 0x80), puppeted), ('mirrored', (0xD0, 0xF0, 0xFF), mirrored),
    ('stunned', (0xE8, 0xD8, 0x6A), stunned), ('shrunk', (0x7A, 0xC8, 0xE8), shrunk), ('grown', (0xD8, 0x8A, 0x3A), grown)]:
    icon(name, col, fn)

# --- alchemy (rf108) ---------------------------------------------------------------------------------

def flask_shape(d, c, k):  # a round flask with a neck, liquid in c
    d.ellipse(P((3, 6), (15, 17)), fill=k)
    d.rectangle(P((7, 1.5), (11, 7.5)), fill=k)
    d.ellipse(P((4.2, 7.2), (13.8, 15.8)), fill=(255, 255, 255, 70))
    d.chord(P((4.2, 7.2), (13.8, 15.8)), 200, 340, fill=c)
    d.rectangle(P((7.6, 1), (10.4, 2.6)), fill=(150, 100, 60, 255))

def toxicity(d, c, k):     # a bubbling flask
    flask_shape(d, c, k)
    for x, y, r in [(7, 11, 1.2), (10.5, 9.5, 0.9), (9, 13.5, 0.8)]:
        d.ellipse(P((x - r, y - r), (x + r, y + r)), fill=k)

def plus(d, k, at=(13.5, 4.5)):
    x, y = at
    d.rectangle(P((x - 2.6, y - 0.8), (x + 2.6, y + 0.8)), fill=(255, 255, 255, 255))
    d.rectangle(P((x - 0.8, y - 2.6), (x + 0.8, y + 2.6)), fill=(255, 255, 255, 255))

def replenish_mana(d, c, k):     # a crystal, plus
    d.polygon(P((7, 3), (11, 7), (7, 16), (3, 7)), fill=k)
    d.polygon(P((7, 4.4), (10, 7.2), (7, 14.2), (4, 7.2)), fill=c)
    plus(d, k)

def replenish_stamina(d, c, k):  # a bolt, plus
    d.polygon(P((8.5, 2), (3.5, 10), (7, 10), (5, 16.5), (11.5, 7.5), (8, 7.5), (10, 2)), fill=c, outline=k)
    plus(d, k)

def replenish_health(d, c, k):   # a heart, plus
    d.ellipse(P((2, 5), (8, 11)), fill=c)
    d.ellipse(P((6, 5), (12, 11)), fill=c)
    d.polygon(P((2.3, 9), (11.7, 9), (7, 15.5)), fill=c)
    plus(d, k)

def elixir(d, c, k):       # a flask with a rising chevron
    flask_shape(d, c, k)
    d.line(P((6, 13), (9, 10), (12, 13)), fill=(255, 255, 255, 255), width=int(1.4 * S))

def blightward(d, c, k):   # a hex shield with a lit seam
    import math
    pts = [(9 + 7 * math.cos(math.pi / 6 + i * math.pi / 3), 9 + 7 * math.sin(math.pi / 6 + i * math.pi / 3)) for i in range(6)]
    d.polygon(P(*pts), fill=k)
    inner = [(9 + 5.4 * math.cos(math.pi / 6 + i * math.pi / 3), 9 + 5.4 * math.sin(math.pi / 6 + i * math.pi / 3)) for i in range(6)]
    d.polygon(P(*inner), fill=(24, 22, 28, 255))
    d.line(P((9, 4), (9, 14)), fill=c, width=int(1.6 * S))
    d.line(P((5, 7), (13, 11)), fill=c, width=int(1.2 * S))

def hive_taint(d, c, k):   # a black drop with a teal seam
    d.polygon(P((9, 2), (14, 10), (12.5, 14.5), (9, 16), (5.5, 14.5), (4, 10)), fill=(20, 22, 24, 255))
    d.line(P((7, 9), (9, 11), (11, 8.5), (12, 12)), fill=(70, 255, 200, 255), width=int(1.3 * S))

for name, col, fn in [
    ('blightward', (0xBF, 0xF5, 0xE8), blightward), ('hive_taint', (0x2B, 0x3A, 0x36), hive_taint),
    ('toxicity', (0x7C, 0xA0, 0x40), toxicity), ('replenish_mana', (0x4A, 0x8C, 0xFF), replenish_mana),
    ('replenish_stamina', (0xF0, 0xC0, 0x40), replenish_stamina), ('replenish_health', (0xE0, 0x40, 0x60), replenish_health),
    ('elixir_might', (0xC0, 0x39, 0x2B), elixir), ('elixir_finesse', (0x2E, 0xCC, 0x71), elixir),
    ('elixir_vitality', (0xE6, 0x7E, 0x22), elixir), ('elixir_intellect', (0x34, 0x98, 0xDB), elixir),
    ('elixir_spirit', (0x9B, 0x59, 0xB6), elixir), ('elixir_resolve', (0x95, 0xA5, 0xA6), elixir),
    ('elixir_mana_regen', (0x5D, 0xAD, 0xE2), elixir), ('elixir_stamina_regen', (0xF5, 0xB0, 0x41), elixir),
    ('elixir_status_resist', (0xAA, 0xB7, 0xB8), elixir)]:
    icon(name, col, fn)
# --- rf289: Silenced (the Night Manager's Do Not Disturb) ----------------------------------------------

def silenced(d, c, k):     # a do-not-disturb card on its door handle
    d.ellipse(P((6.5, 1), (11.5, 6)), outline=c, width=int(1.4 * S))
    d.rectangle(P((4, 5), (14, 17)), fill=k)
    d.rectangle(P((5, 6), (13, 16)), fill=c)
    d.line(P((6.5, 9), (11.5, 9)), fill=k, width=int(1.2 * S))
    d.line(P((6.5, 11.5), (11.5, 11.5)), fill=k, width=int(1.2 * S))
    d.line(P((6.5, 14), (10, 14)), fill=k, width=int(1.2 * S))

icon('silenced', (0x8C, 0xA6, 0xD2), silenced)

# --- polish P10: Ashen (the Phoenix's price after a rebirth) -----------------------------------------------

def ashen(d, c, k):        # a guttered flame over a heap of ash
    d.polygon(P((3, 16.5), (5, 12.5), (9, 11), (13, 12.5), (15, 16.5)), fill=k)
    d.polygon(P((9, 2), (12.5, 7.5), (11.5, 11), (6.5, 11), (5.5, 7.5)), fill=c)
    d.polygon(P((9, 5.5), (10.8, 8.5), (9, 10.5), (7.2, 8.5)), fill=k)
    for x, y in ((5.5, 14), (9, 13), (12.5, 14.5)):
        d.ellipse(P((x - 0.8, y - 0.8), (x + 0.8, y + 0.8)), fill=c)

icon('ashen', (0xB8, 0xA8, 0x98), ashen)

# --- outbreak thread D: Dulled (painkillers) ----------------------------------------------------------------

def dulled(d, c, k):       # a two-tone capsule, tilted
    d.line(P((4, 14), (14, 4)), fill=k, width=int(6.4 * S))
    d.line(P((4.6, 13.4), (9, 9)), fill=c, width=int(4.6 * S))
    d.line(P((9, 9), (13.4, 4.6)), fill=(0xC8, 0x6A, 0x4A, 255), width=int(4.6 * S))

icon('dulled', (0xD8, 0xD2, 0xC0), dulled)
print('ok')
