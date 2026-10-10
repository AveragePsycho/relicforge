#!/bin/bash
# Renders an alchemy lab stage offline, played by a ghost (rf210), to PNG frames and a GIF.
#   tools/ui_preview/lab_preview.sh <grind|steep|distil> <frames> <ticks per frame> [scale]
# Output: build/lab_preview/<game>.gif. Needs the jar folder from the real-compile recipe (JARS) and Pillow.
# Vanilla item icons: ICONS=<folder of textures/item pngs> (unzip them from build-jars/client-extra.jar).
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/lab_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac -nowarn -proc:none -d $O/classes -cp "$(ls $J/jars/*.jar | tr '\n' ':')" @$O/srcs.txt tools/guide_preview/GuidePreview.java tools/ui_preview/LabPreview.java
fi
rm -rf $O/frames/$1
java -Djava.awt.headless=true -Dicons=${ICONS:-tools/guide_preview/icons} -cp "$O/classes:src/main/resources:$(ls $J/jars/*.jar | tr '\n' ':')" LabPreview $1 $O/frames/$1 $2 $3 ${4:-2}
python3 - "$O" "$1" "$3" <<'PY'
import sys, glob
from PIL import Image
out, name, step = sys.argv[1], sys.argv[2], int(sys.argv[3])
ims = [Image.open(f).convert('RGB') for f in sorted(glob.glob(f'{out}/frames/{name}/f*.png'))]
ims[0].save(f'{out}/{name}.png')
pal = [im.convert('P', palette=Image.ADAPTIVE, colors=192) for im in ims]
pal[0].save(f'{out}/{name}.gif', save_all=True, append_images=pal[1:], duration=step * 50, loop=0, optimize=True)
print(f'{out}/{name}.gif: {len(ims)} frames')
PY
