#!/bin/bash
# Offline previews of the Return fought inside the Archivist (Jams I1-I14 all A): the body's ring worlds from the game's
# own WitnessMesh, and blocks round you inside, drawn with the sky preview's rasteriser.
#   tools/inside_preview/render.sh body|ring|district|cells|cells2|cells-ring2   -> build/inside_preview/<name>.png
set -e
cd "$(dirname "$0")/../.."
O=build/inside_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  javac --release 17 -nowarn -proc:none -d $O/classes src/main/java/com/jams/relicforge/client/archivist/{SkySink,SkyQuads,V,WitnessMesh,DomeTear}.java \
    src/main/java/com/jams/relicforge/core/archivist/setpieces/FingerShape.java \
    src/main/java/com/jams/relicforge/client/archivist/inside/cells/{CellMesh,CellModels,CellIK}.java tools/inside_preview/CellSheet.java tools/inside_preview/CellRing2.java \
    tools/archivist_preview/ArchivistPreview.java tools/archivist_preview/Sketch.java tools/return_preview/ReturnPreview.java tools/inside_preview/InsidePreview.java
fi
for n in "$@"; do
  java -Djava.awt.headless=true -cp $O/classes InsidePreview "$n" $O/$n.png
  echo $O/$n.png
done
