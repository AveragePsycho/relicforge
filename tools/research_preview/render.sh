#!/bin/bash
# Renders the Research Floor offline (plan 3): see ResearchPreview.java for the commands. Examples:
#   tools/research_preview/render.sh iso 13 225 build/research_preview/iso.png
#   tools/research_preview/render.sh shot 56.5 3.6 92 180 -8 build/research_preview/lobby.png
# Unzips the vanilla block textures from client-extra.jar the first time (JARS, default /mnt/project-files/build-jars).
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/research_preview
mkdir -p $O/classes
if [ ! -d $O/vanilla ]; then (mkdir -p $O/vanilla && cd $O/vanilla && unzip -q -o $J/client-extra.jar 'assets/minecraft/textures/block/*'); fi
# The carved runes (stand-ins for the in-game awl carvings), tinted calm blue or alarm red.
python3 tools/gen_research_runes.py
python3 - <<'PY'
import os
from PIL import Image
T = "build/research_preview/runes"
os.makedirs("build/research_preview/tex", exist_ok=True)
base = Image.open("src/main/resources/assets/relicforge/textures/block/house_alloy.png").convert("RGBA")   # (the runes are cut into House alloy)
for mood, rgb in (("calm", (0x5E, 0xC8, 0xFF)), ("alarm", (0xFF, 0x4A, 0x3A))):
    for n in range(8):
        g = Image.open(f"{T}/rune_glyph_{n}.png").convert("RGBA")
        t = base.copy()
        for y in range(16):
            for x in range(16):
                r, _, _, a = g.getpixel((x, y))
                if a: t.putpixel((x, y), tuple(int(c * r / 255) for c in rgb) + (255,))
        t.save(f"build/research_preview/tex/rune_{mood}_{n}.png")
PY
if [ -z "$NOCOMPILE" ]; then
  javac -nowarn -proc:none -d $O/classes -cp "$(ls $J/jars/*.jar|tr "\n" ":")" -sourcepath src/main/java src/main/java/com/jams/relicforge/core/secret/ResearchPlan.java tools/research_preview/ResearchPreview.java
fi
java -Djava.awt.headless=true $JOPTS -cp "$O/classes" ResearchPreview "$@"
