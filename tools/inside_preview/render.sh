#!/bin/bash
# Offline previews of the Return fought inside the Archivist (Jams I1-I14 all A): the body's ring worlds from the game's
# own WitnessMesh, and blocks round you inside, drawn with the sky preview's rasteriser.
#   tools/inside_preview/render.sh body|ring|district|cells|cells2|cells-ring2|cells-ring3   -> build/inside_preview/<name>.png
set -e
cd "$(dirname "$0")/../.."
O=build/inside_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  javac --release 17 -nowarn -proc:none -sourcepath src/main/java -d $O/classes src/main/java/com/jams/relicforge/client/archivist/{SkySink,SkyQuads,V,WitnessMesh,DomeTear}.java \
    src/main/java/com/jams/relicforge/core/archivist/setpieces/FingerShape.java \
    src/main/java/com/jams/relicforge/client/archivist/inside/cells/{CellMesh,CellModels,CellIK}.java tools/inside_preview/CellSheet.java \
    tools/inside_preview/CellRing2.java tools/inside_preview/CellRing3.java \
    tools/archivist_preview/ArchivistPreview.java tools/archivist_preview/Sketch.java tools/return_preview/ReturnPreview.java tools/inside_preview/InsidePreview.java
fi
for n in "$@"; do
  if [ "$n" = cells-ring3 ]; then
    # ring three's Redactors and Quills (CellRing3, its own main)
    java -Djava.awt.headless=true -cp $O/classes CellRing3 $O/$n.png
  else
    java -Djava.awt.headless=true -cp $O/classes InsidePreview "$n" $O/$n.png
  fi
  echo $O/$n.png
done
