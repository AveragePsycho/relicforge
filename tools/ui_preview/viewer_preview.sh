#!/bin/bash
# Renders the recipe viewer's Crushing Wheel category offline (create-tier plan 02), to PNG frames, a still and a GIF.
#   tools/ui_preview/viewer_preview.sh [frames] [ticks per frame] [scale]
# Output: build/viewer_preview/viewer_sheet.png (a still mid-light) and viewer_sheet.gif (one turn of the groove's light).
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/viewer_preview
mkdir -p $O/classes $O/icons
# Vanilla item and block textures, from the client assets jar (build-jars/README.md).
if [ ! -d $O/icons/item ]; then
  (cd $O && unzip -qo "$J/client-extra.jar" 'assets/minecraft/textures/item/*' 'assets/minecraft/textures/block/*' -d unpack \
    && mv unpack/assets/minecraft/textures/item icons/item && mv unpack/assets/minecraft/textures/block icons/block && rm -rf unpack)
fi
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac -nowarn -proc:none --release 17 -d $O/classes -cp "$(ls $J/jars/*.jar | tr '\n' ':')" @$O/srcs.txt \
  tools/guide_preview/GuidePreview.java tools/ui_preview/ViewerPreview.java tools/ui_preview/ModelIcon.java
rm -rf $O/frames
FR=${1:-20}; ST=${2:-2}
java -Djava.awt.headless=true -Dvanilla=$O/icons -cp "$O/classes:src/main/resources:$(ls $J/jars/*.jar | tr '\n' ':')" ViewerPreview $O/frames $FR $ST ${3:-3}
python3 - "$O" "$ST" <<'PY'
import sys, glob
from PIL import Image
out, step = sys.argv[1], int(sys.argv[2])
ims = [Image.open(f).convert('RGB') for f in sorted(glob.glob(f'{out}/frames/f*.png'))]
ims[len(ims) * 2 // 5].save(f'{out}/viewer_sheet.png')
pal = [im.convert('P', palette=Image.ADAPTIVE, colors=224) for im in ims]
pal[0].save(f'{out}/viewer_sheet.gif', save_all=True, append_images=pal[1:], duration=step * 50, loop=0, optimize=True)
print(f'{out}/viewer_sheet.gif: {len(ims)} frames')
PY
