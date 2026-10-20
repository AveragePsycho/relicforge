#!/bin/bash
# Offline previews of the reworked Return (Jams R1-R10 all A): the sky from the sky preview's own meshes, the world
# (the finger's blocks from core FingerShape, ground, people, giants) drawn over it with a depth buffer.
#   tools/return_preview/render.sh fingers|stare|lean   -> build/return_preview/<name>.gif
set -e
cd "$(dirname "$0")/../.."
O=build/return_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  javac --release 17 -nowarn -proc:none -sourcepath src/main/java -d $O/classes src/main/java/com/jams/relicforge/client/archivist/{SkySink,SkyQuads,V,WitnessMesh,DomeTear}.java \
    src/main/java/com/jams/relicforge/core/archivist/setpieces/FingerShape.java \
    tools/archivist_preview/ArchivistPreview.java tools/archivist_preview/Sketch.java tools/return_preview/ReturnPreview.java
fi
rm -rf $O/$1
java -Djava.awt.headless=true -cp $O/classes ReturnPreview "$1" $O/$1
python3 tools/archivist_preview/gif.py $O/$1 $O/$1.gif 110
echo $O/$1.gif
