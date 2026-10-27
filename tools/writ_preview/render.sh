#!/bin/bash
# Draws a writ on a wall as the game does (client.rune.ClientWrits + WritFx), offline, to PNG frames and a GIF, to set
# beside the previews in automation/writ-language/previews.
#   tools/writ_preview/render.sh <scene> <feed> <frames> <ticks per frame> <name> [day|night] [block texture] [px per block]
# Scenes (core.guide.visual.QuillDemo.scene): sorter (feed 0 ore, 1 stone), coil, counter (feed = stacks waiting).
# PREVIEW_OPTS="-Ddialect=water -Dhot=all" draws it in a dialect, every lit cell white-hot.
# Output: build/writ_preview/<name>.gif and <name>.png. NOCOMPILE=1 skips compiling. Needs the real-compile jars (JARS) and Pillow.
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/writ_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac -nowarn -proc:none -d $O/classes -cp "$(ls $J/jars/*.jar | tr '\n' ':')" @$O/srcs.txt tools/writ_preview/WritPreview.java
fi
rm -rf $O/frames/$5
JARS=$J java -Djava.awt.headless=true $PREVIEW_OPTS -cp "$O/classes:src/main/resources:$(ls $J/jars/*.jar | tr '\n' ':')" WritPreview $1 $2 $3 $4 $O/frames/$5 ${6:-day} ${7:-stone_bricks} ${8:-64}
python3 - "$O" "$5" "$4" <<'PY'
import sys, glob
from PIL import Image
out, name, step = sys.argv[1], sys.argv[2], int(sys.argv[3])
ims = [Image.open(f).convert('RGB') for f in sorted(glob.glob(f'{out}/frames/{name}/f*.png'))]
ims[0].save(f'{out}/{name}.png')
if len(ims) > 1:
    pal = [im.convert('P', palette=Image.ADAPTIVE, colors=192) for im in ims]
    pal[0].save(f'{out}/{name}.gif', save_all=True, append_images=pal[1:], duration=step * 50, loop=0, optimize=True)
print(f'{out}/{name}.gif: {len(ims)} frames')
PY
