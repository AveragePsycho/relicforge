#!/bin/bash
# Horde rework W1: offline sheets of baked Bloomed bodies, no game needed.
#   tools/bake_preview/render.sh            -> build/bake_preview/tiers.png (8 kinds x today/full/mid/far)
#                                              build/bake_preview/clips.png (15 clips for one Dweller)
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
java -cp "$O/classes:$CP" BakeDump $O/tiers.json tiers
java -cp "$O/classes:$CP" BakeDump $O/clips.json clips
python3 tools/bake_preview/render.py $O/tiers.json $O/tiers.png 4 -35 12
python3 tools/bake_preview/render.py $O/clips.json $O/clips.png 5 -55 10
