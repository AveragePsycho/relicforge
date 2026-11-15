#!/usr/bin/env python3
"""The mod's material ramps (plan 09, 2026-11-15). One ramp per material, shared by every block that has it.

A painter imports a ramp from here and paints with its steps; it never writes a colour of its own. Every ramp is
hue-shifted (darker steps cooler and richer, lighter steps warmer and paler) and runs darkest first. No ramp holds pure
black, pure white or a pure grey. Add a material here (and a row to the material table in HANDOFF.md), never inline.

Run alone for a swatch of every ramp: python3 tools/palette.py out.png
"""
import os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from pixel_kit import ramp

# ---- metals --------------------------------------------------------------------------------------------------------
IRON = ramp((72, 72, 82), 6, shadow_hue=-0.06, contrast=0.48)                    # blackened iron: plate, straps, frames
IRON_TEMPERED = ramp((78, 94, 104), 6, shadow_hue=-0.05, contrast=0.48, sat_shift=0.2)   # blued steel (Tempered)
IRON_RESONANT = ramp((64, 54, 82), 6, shadow_hue=-0.04, light_hue=0.02, contrast=0.48)   # amethyst-dark iron (Resonant)
STEEL = ramp((98, 100, 112), 6, shadow_hue=-0.06, contrast=0.5)                  # forged steel: anvil bodies
STEEL_BRIGHT = ramp((150, 154, 166), 6, shadow_hue=-0.06, contrast=0.42)         # polished steel: anvil faces, planish
TEMPERED = ramp((140, 162, 178), 6, shadow_hue=-0.05, light_hue=0.02, contrast=0.5, sat_shift=0.25)   # polished tier steel
RESONANT = ramp((80, 68, 84), 6, shadow_hue=-0.04, light_hue=0.03, contrast=0.55)                     # blackened netherite
STRAP_TEMPERED = ramp((92, 142, 156), 6, shadow_hue=-0.04, light_hue=0.03, contrast=0.5, sat_shift=0.2)  # blued strap
BRASS = ramp((196, 148, 60), 6, shadow_hue=-0.035, light_hue=0.025, contrast=0.46, sat_shift=0.25)    # brass and gilt
COPPER = ramp((180, 102, 62), 6, shadow_hue=-0.04, light_hue=0.03, contrast=0.46, sat_shift=0.22)
VERDIGRIS = ramp((88, 154, 128), 4, shadow_hue=-0.03, contrast=0.4)

# ---- stone and clay ------------------------------------------------------------------------------------------------
SEARED = ramp((108, 84, 72), 6, shadow_hue=-0.05, contrast=0.5, sat_shift=0.3)    # seared brick and kiln clay
MORTAR = ramp((50, 42, 42), 3, shadow_hue=-0.05, contrast=0.3)
STONE = ramp((112, 100, 92), 6, shadow_hue=-0.06, light_hue=0.03, contrast=0.42, sat_shift=0.3)   # dressed seared stone
STONE_DARK = ramp((78, 68, 64), 6, shadow_hue=-0.06, light_hue=0.03, contrast=0.45, sat_shift=0.3)
MARBLE = ramp((200, 196, 188), 5, shadow_hue=-0.08, light_hue=0.03, contrast=0.16, sat_shift=0.5)
COAL = ramp((44, 42, 48), 5, shadow_hue=-0.04, contrast=0.6, sat_shift=0.2)

# ---- timber, hide, cloth, paper ------------------------------------------------------------------------------------
OAK = ramp((132, 96, 62), 6, shadow_hue=-0.022, light_hue=0.025, contrast=0.42, sat_shift=0.1)     # bench and shelf planks
BARK = ramp((88, 62, 42), 5, shadow_hue=-0.04, contrast=0.5, sat_shift=0.2)
HEARTWOOD = ramp((176, 134, 84), 5, shadow_hue=-0.035, light_hue=0.02, contrast=0.32, sat_shift=0.2)
LEATHER = ramp((122, 58, 40), 6, shadow_hue=-0.04, light_hue=0.03, contrast=0.5, sat_shift=0.2)
PARCHMENT = ramp((214, 198, 160), 5, shadow_hue=-0.05, light_hue=0.02, contrast=0.2, sat_shift=0.3)
BURLAP = ramp((168, 140, 96), 5, shadow_hue=-0.04, light_hue=0.02, contrast=0.3, sat_shift=0.2)
CORK = ramp((172, 128, 84), 5, shadow_hue=-0.04, light_hue=0.02, contrast=0.36, sat_shift=0.2)
WAX_CREAM = ramp((222, 206, 168), 5, shadow_hue=-0.05, light_hue=0.02, contrast=0.18, sat_shift=0.3)   # candles
CLOTH_RED = ramp((124, 40, 36), 5, shadow_hue=-0.03, contrast=0.4, sat_shift=0.15)                   # book cloth
CLOTH_BLUE = ramp((44, 60, 116), 5, shadow_hue=-0.03, light_hue=-0.02, contrast=0.4, sat_shift=0.15)
CLOTH_GREEN = ramp((40, 94, 62), 5, shadow_hue=-0.03, light_hue=-0.03, contrast=0.4, sat_shift=0.15)
POWDER = ramp((210, 200, 178), 4, shadow_hue=-0.05, light_hue=0.02, contrast=0.16, sat_shift=0.3)
SEALING_WAX = ramp((168, 34, 44), 5, shadow_hue=-0.02, light_hue=0.03, contrast=0.42, sat_shift=0.1)

# ---- liquids, crystal, glass ---------------------------------------------------------------------------------------
WATER = ramp((48, 98, 176), 5, shadow_hue=0.02, light_hue=-0.03, contrast=0.45, sat_shift=0.2)
INK = ramp((30, 32, 52), 4, shadow_hue=0.02, contrast=0.6, sat_shift=0.1)
BREW_VIOLET = ramp((118, 72, 214), 4, shadow_hue=0.02, light_hue=0.02, contrast=0.4, sat_shift=0.2)
BREW_TEAL = ramp((60, 200, 186), 4, shadow_hue=0.03, light_hue=-0.03, contrast=0.35, sat_shift=0.2)
AMETHYST = ramp((160, 104, 220), 6, shadow_hue=0.03, light_hue=-0.03, contrast=0.5, sat_shift=0.25)
TEMPERED_GEM = ramp((70, 180, 206), 6, shadow_hue=0.03, light_hue=-0.03, contrast=0.55, sat_shift=0.3)  # cut diamond
INLAY_TEMPERED = ramp((58, 132, 142), 4, shadow_hue=0.02, contrast=0.4)
INLAY_RESONANT = ramp((112, 74, 154), 4, shadow_hue=0.02, contrast=0.4)
GLASS = [(150, 196, 214), (196, 224, 234), (232, 244, 246)]                      # rim, glint, hot glint

# ---- fire (bright, drawn unshaded) ---------------------------------------------------------------------------------
EMBER = [(58, 22, 20), (112, 34, 16), (176, 58, 18), (222, 102, 28), (248, 156, 52), (254, 214, 112), (255, 240, 184)]
FLAME = [(214, 70, 22), (240, 118, 34), (252, 168, 58), (255, 214, 112), (255, 242, 190)]
SOUL = [(26, 70, 92), (34, 120, 140), (70, 182, 196), (140, 230, 232), (214, 252, 246)]
RUNE_VIOLET = [(62, 34, 104), (84, 50, 136), (108, 66, 166), (132, 88, 194), (226, 196, 252)]
RUNE_AMBER = [(178, 104, 34), (232, 156, 52), (252, 200, 96)]


def all_ramps():
    """Every ramp by name, for the texture check."""
    return {k: v for k, v in globals().items() if k.isupper() and isinstance(v, list) and v and isinstance(v[0], tuple)}


if __name__ == '__main__':
    from PIL import Image, ImageDraw
    rs = all_ramps()
    im = Image.new('RGB', (420, 22 * len(rs) + 8), (24, 24, 28))
    d = ImageDraw.Draw(im)
    for i, (k, v) in enumerate(rs.items()):
        y = 4 + i * 22
        d.text((6, y + 4), k, fill=(220, 220, 220))
        for j, c in enumerate(v):
            d.rectangle((150 + j * 36, y, 150 + j * 36 + 32, y + 18), fill=c)
    im.save(sys.argv[1] if len(sys.argv) > 1 else 'build/palette.png')
