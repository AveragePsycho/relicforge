#!/bin/bash
# rf330: offline pictures of a Hold's way in under an Apex, as rf233 built it and as it is built now.
#   tools/blight_hold_preview/stair.sh <out dir> [strain] [seed]
set -e
cd "$(dirname "$0")/../.."
O=build/blight_hold_preview
mkdir -p $O "$1"
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/blight_hold_preview/StairDump.java
for m in before after; do
  java -cp $O StairDump $m ${2:-60} ${3:-7} $O/stair_$m.txt
  python3 tools/blight_hold_preview/stair_render.py $O/stair_$m.txt "$1" "${m}_"
done
