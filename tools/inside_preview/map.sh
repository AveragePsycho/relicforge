#!/bin/bash
# A district of ring one from above, straight from InsidePlan: tools/inside_preview/map.sh held|changed|won|stacks|hall|page|scriptorium|walk|gaze -> build/inside_preview/map-<name>.png
# The Heart's chamber (HeartPlan) with the Heart's forms (HeartModels): heart -> heart-chamber, heart-ledge, heart-root; fallen -> heart-fallen (build/inside_preview/)
set -e
cd "$(dirname "$0")/../.."
O=build/inside_preview
mkdir -p $O/map
javac --release 17 -nowarn -proc:none -d $O/map src/main/java/com/jams/relicforge/core/archivist/inside/*.java src/main/java/com/jams/relicforge/core/archivist/inside/layout/*.java tools/inside_preview/DistrictMap.java tools/inside_preview/StacksMap.java tools/inside_preview/StacksView.java tools/inside_preview/ScriptoriumMap.java tools/inside_preview/ScriptoriumView.java \
  src/main/java/com/jams/relicforge/client/archivist/inside/cells/{CellMesh,CellModels,CellIK,HeartModels}.java tools/inside_preview/HeartView.java
for n in "$@"; do
  if [ "$n" = heart ] || [ "$n" = fallen ]; then java -Xmx6g -Djava.awt.headless=true -cp $O/map HeartView $O $n; continue
  elif [ "$n" = page ]; then java -Djava.awt.headless=true -cp $O/map StacksView $O/map-$n.png page
  elif [ "$n" = hall ]; then java -Djava.awt.headless=true -cp $O/map StacksView $O/map-$n.png
  elif [ "$n" = walk ]; then java -Djava.awt.headless=true -cp $O/map ScriptoriumView $O/map-$n.png
  elif [ "$n" = gaze ]; then java -Djava.awt.headless=true -cp $O/map ScriptoriumView $O/map-$n.png gaze
  elif [ "$n" = scriptorium ]; then java -Djava.awt.headless=true -cp $O/map ScriptoriumMap $O/map-$n.png
  elif [ "$n" = stacks ]; then java -Djava.awt.headless=true -cp $O/map StacksMap $O/map-$n.png
  else java -Djava.awt.headless=true -cp $O/map DistrictMap "$n" $O/map-$n.png ${SEED:-0} ${DISTRICT:-1} "${SLICE:-}"; fi
  echo $O/map-$n.png
done
