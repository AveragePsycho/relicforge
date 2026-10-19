#!/bin/bash
# A district of ring one from above, straight from InsidePlan: tools/inside_preview/map.sh held|won -> build/inside_preview/map-<name>.png
set -e
cd "$(dirname "$0")/../.."
O=build/inside_preview
mkdir -p $O/map
javac --release 17 -nowarn -proc:none -d $O/map src/main/java/com/jams/relicforge/core/archivist/inside/*.java tools/inside_preview/DistrictMap.java
for n in "$@"; do
  java -Djava.awt.headless=true -cp $O/map DistrictMap "$n" $O/map-$n.png
  echo $O/map-$n.png
done
