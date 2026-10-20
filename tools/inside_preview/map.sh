#!/bin/bash
# A district of ring one from above, straight from InsidePlan: tools/inside_preview/map.sh held|won|stacks|hall|page|scriptorium|walk|gaze -> build/inside_preview/map-<name>.png
set -e
cd "$(dirname "$0")/../.."
O=build/inside_preview
mkdir -p $O/map
javac --release 17 -nowarn -proc:none -d $O/map src/main/java/com/jams/relicforge/core/archivist/inside/*.java tools/inside_preview/DistrictMap.java tools/inside_preview/StacksMap.java tools/inside_preview/StacksView.java tools/inside_preview/ScriptoriumMap.java tools/inside_preview/ScriptoriumView.java
for n in "$@"; do
  if [ "$n" = page ]; then java -Djava.awt.headless=true -cp $O/map StacksView $O/map-$n.png page
  elif [ "$n" = hall ]; then java -Djava.awt.headless=true -cp $O/map StacksView $O/map-$n.png
  elif [ "$n" = walk ]; then java -Djava.awt.headless=true -cp $O/map ScriptoriumView $O/map-$n.png
  elif [ "$n" = gaze ]; then java -Djava.awt.headless=true -cp $O/map ScriptoriumView $O/map-$n.png gaze
  elif [ "$n" = scriptorium ]; then java -Djava.awt.headless=true -cp $O/map ScriptoriumMap $O/map-$n.png
  elif [ "$n" = stacks ]; then java -Djava.awt.headless=true -cp $O/map StacksMap $O/map-$n.png
  else java -Djava.awt.headless=true -cp $O/map DistrictMap "$n" $O/map-$n.png; fi
  echo $O/map-$n.png
done
