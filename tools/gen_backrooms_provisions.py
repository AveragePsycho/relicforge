#!/usr/bin/env python3
"""Backrooms audit D: the floors' provisions and the staff memo, as 16x16 item icons and item/generated models.

Run from the repo root: python3 tools/gen_backrooms_provisions.py
"""
import json
import os

from PIL import Image

ROOT = 'src/main/resources/assets/relicforge'
TEX = os.path.join(ROOT, 'textures/item')
MODEL = os.path.join(ROOT, 'models/item')


def hexc(s, a=255):
    s = s.lstrip('#')
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


class Icon:
    def __init__(self):
        self.im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))

    def px(self, x, y, c):
        if 0 <= x < 16 and 0 <= y < 16:
            self.im.putpixel((x, y), hexc(c) if isinstance(c, str) else c)

    def rect(self, x0, y0, x1, y1, c):
        """Inclusive rectangle."""
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.px(x, y, c)

    def outline(self, x0, y0, x1, y1, c):
        for x in range(x0, x1 + 1):
            self.px(x, y0, c)
            self.px(x, y1, c)
        for y in range(y0, y1 + 1):
            self.px(x0, y, c)
            self.px(x1, y, c)


def almond_water():
    i = Icon()
    # A plain plastic bottle of something cloudy and pale; a blue cap, a blank label.
    i.rect(7, 1, 8, 2, '2f5fa8')
    i.rect(6, 3, 9, 3, 'b8c4c8')
    i.rect(5, 4, 10, 14, 'e9e2cc')
    i.rect(5, 4, 10, 5, 'f4f1e6')
    i.rect(5, 8, 10, 11, 'f8f8f2')
    i.rect(6, 9, 9, 9, 'c9c2a8')
    i.rect(5, 14, 10, 14, 'cfc6a8')
    i.outline(4, 4, 11, 15, '6b6a60')
    i.px(6, 5, 'ffffff')
    i.px(6, 6, 'ffffff')
    return i


def glovebox_mints():
    i = Icon()
    # A dented round tin of mints, one rolled out.
    i.rect(3, 5, 12, 11, 'd7dde0')
    i.rect(4, 4, 11, 4, 'eef2f4')
    i.rect(4, 12, 11, 12, '9aa3a8')
    i.rect(5, 7, 10, 9, '4fae84')
    i.rect(6, 8, 9, 8, 'eaf6ef')
    i.outline(2, 4, 13, 12, '5b6368')
    i.px(11, 6, '9aa3a8')
    i.rect(12, 13, 13, 14, 'f6f8f4')
    i.px(12, 13, 'ffffff')
    return i


def unlabelled_tin():
    i = Icon()
    # A grey tin, its label torn away but for a strip of glue.
    i.rect(4, 3, 11, 13, 'a3a7ab')
    i.rect(4, 3, 11, 4, 'c9cdd0')
    i.rect(4, 12, 11, 13, '7d8184')
    for y in (6, 9):
        i.rect(4, y, 11, y, '8e9296')
    i.rect(8, 5, 11, 10, 'd8ccb0')
    i.rect(9, 6, 11, 6, 'bfb193')
    i.outline(3, 3, 12, 14, '4a4d50')
    i.px(5, 5, 'e6e9ea')
    return i


def lifeguard_ice():
    i = Icon()
    # An ice lolly on a stick, red melting into orange, frost on it.
    i.rect(5, 2, 10, 4, 'd9342b')
    i.rect(5, 5, 10, 8, 'e8632a')
    i.rect(5, 9, 10, 10, 'f0a33a')
    i.outline(4, 2, 11, 11, '7a2418')
    i.px(6, 3, 'f7c9c2')
    i.px(6, 4, 'f7c9c2')
    i.px(9, 11, 'f0a33a')
    i.rect(7, 12, 8, 15, 'd9b98a')
    i.px(7, 15, 'a88a5a')
    return i


def food_court_fries():
    i = Icon()
    # A red carton of fries.
    for x, top in [(4, 3), (5, 2), (6, 4), (7, 1), (8, 3), (9, 2), (10, 4), (11, 3)]:
        i.rect(x, top, x, 7, 'f2c744')
        i.px(x, top, 'f8e08a')
    i.rect(3, 7, 12, 14, 'c8302b')
    i.rect(4, 8, 11, 8, 'e0504a')
    i.rect(6, 10, 9, 12, 'f2c744')
    i.outline(2, 7, 13, 15, '6e1a17')
    return i


def minibar_miniature():
    i = Icon()
    # A miniature bottle, amber, a gilt label and a black cap.
    i.rect(7, 1, 8, 2, '202020')
    i.rect(7, 3, 8, 5, 'b06b24')
    i.rect(5, 6, 10, 14, 'c47a28')
    i.rect(5, 9, 10, 11, 'e8d38a')
    i.rect(6, 10, 9, 10, '8e1f36')
    i.outline(4, 6, 11, 15, '4e2a0e')
    i.px(6, 7, 'f3c98a')
    i.px(6, 12, 'f3c98a')
    return i


def packed_lunch():
    i = Icon()
    # A brown paper bag, folded over at the top.
    i.rect(4, 5, 11, 14, 'b8935a')
    i.rect(4, 3, 11, 5, 'a07a44')
    i.rect(4, 6, 11, 6, '8a6634')
    i.rect(6, 9, 9, 11, 'cfae76')
    i.outline(3, 3, 12, 15, '5a4020')
    i.px(5, 8, 'd9bd8a')
    return i


def throat_lozenge():
    i = Icon()
    # A paper twist of honey lozenges, two spilled.
    i.rect(3, 4, 12, 9, 'efe6cf')
    i.rect(3, 4, 12, 4, 'faf6ea')
    i.rect(5, 6, 10, 7, 'c9a23a')
    i.outline(2, 4, 13, 10, '7a6a48')
    i.rect(4, 12, 6, 14, 'd99a2a')
    i.px(4, 12, 'f6d27a')
    i.rect(9, 12, 11, 14, 'd99a2a')
    i.px(9, 12, 'f6d27a')
    return i


def staff_memo():
    i = Icon()
    # A typed memo, yellowed, a staple in its corner and a coffee ring.
    i.rect(3, 1, 12, 14, 'efe7c8')
    i.rect(3, 1, 12, 2, 'f8f2dc')
    for y in (4, 6, 8, 10, 12):
        i.rect(5, y, 11 if y != 12 else 8, y, '6a6658')
    i.rect(5, 3, 9, 3, '3a3830')
    i.outline(2, 1, 13, 15, '8a8068')
    i.rect(3, 1, 4, 1, 'b0b4b8')
    for x, y in [(9, 9), (10, 9), (11, 10), (11, 11), (10, 12), (9, 12), (8, 11), (8, 10)]:
        i.px(x, y, 'c9a878')
    return i


ICONS = {
    'almond_water': almond_water,
    'glovebox_mints': glovebox_mints,
    'unlabelled_tin': unlabelled_tin,
    'lifeguard_ice': lifeguard_ice,
    'food_court_fries': food_court_fries,
    'minibar_miniature': minibar_miniature,
    'packed_lunch': packed_lunch,
    'throat_lozenge': throat_lozenge,
    'staff_memo': staff_memo,
}


def main():
    os.makedirs(TEX, exist_ok=True)
    os.makedirs(MODEL, exist_ok=True)
    for name, make in ICONS.items():
        make().im.save(os.path.join(TEX, name + '.png'))
        with open(os.path.join(MODEL, name + '.json'), 'w') as f:
            json.dump({'credit': 'Relic Forge, generated by tools/gen_backrooms_provisions.py (Backrooms audit D)',
                       'parent': 'minecraft:item/generated', 'textures': {'layer0': f'relicforge:item/{name}'}}, f, indent=1)
            f.write('\n')
    print(f'{len(ICONS)} icons')


if __name__ == '__main__':
    main()
