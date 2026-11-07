#!/bin/bash
# Renders a forge minigame offline, played by a ghost (minigame visual pass), to PNG frames and a GIF.
#   tools/ui_preview/forge_game_preview.sh <game> <frames> <ticks per frame> [scale]
# Games: see ForgeGhosts.of. Output: build/forge_game_preview/<game>.gif (and .png, its middle frame).
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/forge_game_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac -nowarn -proc:none --release 17 -d $O/classes -cp "$(ls $J/jars/*.jar | tr '\n' ':')" @$O/srcs.txt \
    tools/guide_preview/GuidePreview.java tools/ui_preview/ForgeGamePreview.java tools/ui_preview/ForgeGhosts.java
fi
rm -rf $O/frames/$1
java -Djava.awt.headless=true -Dicons=${ICONS:-tools/guide_preview/icons} -cp "$O/classes:src/main/resources:$(ls $J/jars/*.jar | tr '\n' ':')" ForgeGamePreview $1 $O/frames/$1 $2 $3 ${4:-2}
python3 - "$O" "$1" "$3" <<'PY'
import sys, glob
from PIL import Image
out, name, step = sys.argv[1], sys.argv[2], int(sys.argv[3])
ims = [Image.open(f).convert('RGB') for f in sorted(glob.glob(f'{out}/frames/{name}/f*.png'))]
ims[len(ims) // 2].save(f'{out}/{name}.png')
pal = [im.convert('P', palette=Image.ADAPTIVE, colors=224) for im in ims]
pal[0].save(f'{out}/{name}.gif', save_all=True, append_images=pal[1:], duration=step * 50, loop=0, optimize=True)
print(f'{out}/{name}.gif: {len(ims)} frames')
PY
