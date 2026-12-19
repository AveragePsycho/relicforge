#!/bin/bash
# Horde rework W1/R3: offline sheets of baked Bloomed bodies, no game needed.
#   tools/bake_preview/render.sh            -> build/bake_preview/tiers.png (8 kinds x today/full/mid/far)
#                                              build/bake_preview/clips.png (15 clips for one Dweller)
#                                              build/bake_preview/real_overgrown.png, real_ashen.png (every strain x stage:
#                                                full / mid / far, and each at its on-screen size at 12 / 24 / 64 blocks)
#                                              build/bake_preview/lineup_<strain>.png (24 seeds standing: postures)
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/bake_preview
mkdir -p $O/classes
CP="$J/jars/gson-2.10.1.jar:$(ls $J/jars/fastutil*.jar | head -1)"
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac --release 17 -nowarn -proc:none -d $O/classes -cp "$J/jars/jsr305-3.0.2.jar:$CP" @$O/srcs.txt tools/bake_preview/BakeDump.java
fi
# The bake reads facsimile.png from the source tree here (no jar).
java -cp "$O/classes:$CP" BakeDump $O/tiers.json tiers
java -cp "$O/classes:$CP" BakeDump $O/clips.json clips
python3 tools/bake_preview/render.py $O/tiers.json $O/tiers.png 4 -35 12
python3 tools/bake_preview/render.py $O/clips.json $O/clips.png 5 -55 10
for b in 0 1; do
  name=$([ $b = 0 ] && echo overgrown || echo ashen)
  java -cp "$O/classes:$CP" BakeDump $O/grid_$name.json grid $b
  python3 tools/bake_preview/real.py $O/grid_$name.json $O/real_$name.png
done
if [ -z "$NOLINEUP" ]; then
  for s in dweller ward stack bulwark quillgunner blind; do
    java -cp "$O/classes:$CP" BakeDump $O/lineup_$s.json lineup $s
    python3 tools/bake_preview/render.py $O/lineup_$s.json $O/lineup_$s.png 8 -25 6
  done
fi
