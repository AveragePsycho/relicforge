#!/bin/bash
# Renders a Smith's Guide page offline to PNG frames and a GIF (rf115).
#   tools/guide_preview/render.sh <chapter> <page index> <frames> <ticks per frame> <name> [scale]
# Output: build/guide_preview/<name>.gif and <name>.png. Needs the jar folder from the real-compile recipe
# (JARS, default /mnt/project-files/build-jars) and Pillow. Item icons come from tools/guide_preview/icons/<path>[_<detail>].png
# when present (render them with tools/preview_models.py), else the mod's own item textures, else a labelled stand-in.
# PREVIEW_OPTS=-Dlocked=true draws a new reader's book (pages that wait on an advancement left out).
# PREVIEW_OPTS='-Dmouse=x,y;x,y -DmouseEvery=20' walks a pointer over the picture (its own coordinates) for hover demos.
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/guide_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac -nowarn -proc:none -d $O/classes -cp "$(ls $J/jars/*.jar | tr '\n' ':')" @$O/srcs.txt tools/guide_preview/GuidePreview.java
fi
rm -rf $O/frames/$5
java -Djava.awt.headless=true $PREVIEW_OPTS -cp "$O/classes:src/main/resources:$(ls $J/jars/*.jar | tr '\n' ':')" GuidePreview $1 $2 $3 $4 $O/frames/$5 ${6:-2}
python3 - "$O" "$5" "$4" <<'PY'
import sys, glob
from PIL import Image
out, name, step = sys.argv[1], sys.argv[2], int(sys.argv[3])
ims = [Image.open(f).convert('RGB') for f in sorted(glob.glob(f'{out}/frames/{name}/f*.png'))]
ims[0].save(f'{out}/{name}.png')
if len(ims) > 1:
    pal = [im.convert('P', palette=Image.ADAPTIVE, colors=128) for im in ims]
    pal[0].save(f'{out}/{name}.gif', save_all=True, append_images=pal[1:], duration=step * 50, loop=0, optimize=True)
print(f'{out}/{name}.gif: {len(ims)} frames')
PY
