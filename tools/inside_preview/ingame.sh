#!/bin/bash
# What a player sees standing on ring one in game, the sky from the game's own InsideView (client/archivist/inside),
# and the overworld's sky in the Return's INSIDE piece (the body as ring worlds over the tear).
#   tools/inside_preview/ingame.sh held|won|two|three|overworld   -> build/inside_preview/ingame-<name>.png
set -e
cd "$(dirname "$0")/../.."
O=build/inside_preview
mkdir -p $O/ingame
if [ -z "$NOCOMPILE" ]; then
  javac --release 17 -nowarn -proc:none -d $O/ingame src/main/java/com/jams/relicforge/client/archivist/{SkySink,SkyQuads,V,WitnessMesh,DomeTear}.java \
    src/main/java/com/jams/relicforge/client/archivist/inside/InsideView.java \
    src/main/java/com/jams/relicforge/core/archivist/inside/*.java src/main/java/com/jams/relicforge/core/archivist/inside/layout/*.java \
    src/main/java/com/jams/relicforge/core/archivist/setpieces/FingerShape.java \
    tools/archivist_preview/ArchivistPreview.java tools/archivist_preview/Sketch.java tools/return_preview/ReturnPreview.java \
    tools/inside_preview/InsidePreview.java tools/inside_preview/CellSheet.java tools/inside_preview/CellRing2.java src/main/java/com/jams/relicforge/client/archivist/inside/cells/{CellMesh,CellModels,CellIK}.java tools/inside_preview/IngamePreview.java tools/inside_preview/OverworldPreview.java tools/inside_preview/RingTwoSky.java
fi
for n in "$@"; do
  if [ "$n" = two ]; then
    java -Djava.awt.headless=true -cp $O/ingame RingTwoSky $O/ingame-$n.png
  elif [ "$n" = three ]; then
    java -Djava.awt.headless=true -cp $O/ingame RingTwoSky $O/ingame-$n.png 3
  elif [ "$n" = overworld ]; then
    java -Djava.awt.headless=true -cp $O/ingame OverworldPreview $O/ingame-$n.png
  else
    java -Djava.awt.headless=true -cp $O/ingame IngamePreview "$n" $O/ingame-$n.png
  fi
  echo $O/ingame-$n.png
done
