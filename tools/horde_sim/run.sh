#!/bin/bash
# Offline horde sim (brief B): runs core/horde on made-up terrain and writes a GIF per scenario.
#   tools/horde_sim/run.sh [pour|choke|wall|city ...]      (default: all four)
# Output: build/horde_sim/<scenario>.gif (+ first/last frame PNGs). Needs Pillow; no Minecraft jars.
set -e
cd "$(dirname "$0")/../.."
O=build/horde_sim
mkdir -p $O/classes
javac --release 17 -nowarn -sourcepath src/main/java -d $O/classes src/main/java/com/jams/relicforge/core/horde/*.java src/main/java/com/jams/relicforge/core/infected/BloomPace.java tools/horde_sim/*.java
for s in ${@:-pour choke wall city}; do
  rm -rf $O/frames/$s
  java -Djava.awt.headless=true -cp $O/classes HordeSim $s $O/frames/$s
  python3 - "$O" "$s" <<'PY'
import sys, glob
from PIL import Image
out, name = sys.argv[1], sys.argv[2]
fs = sorted(glob.glob(f'{out}/frames/{name}/f*.png'))
ims = [Image.open(f).convert('RGB') for f in fs]
ims[len(ims)//2].save(f'{out}/{name}_mid.png'); ims[-1].save(f'{out}/{name}_end.png')
pal = [im.convert('P', palette=Image.ADAPTIVE, colors=96) for im in ims]
pal[0].save(f'{out}/{name}.gif', save_all=True, append_images=pal[1:], duration=60, loop=0, optimize=True)
print(f'{out}/{name}.gif: {len(ims)} frames')
PY
done
