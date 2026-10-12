#!/bin/bash
# Part 5, step 1: offline pictures of an Annex region.  tools/annex_preview/render.sh <out dir> [seed] [tier] [cell]
set -e
cd "$(dirname "$0")/../.."
O=build/annex_preview
mkdir -p $O "$1"
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/annex_preview/AnnexDump.java
SEED=${2:-2024}; TIER=${3:-1}; CELL=${4:-3}
java -cp $O AnnexDump map $SEED $TIER $CELL "$1/region_map.png"
java -cp $O AnnexDump box $SEED $TIER $CELL -16 -16 33 33 $O/beachhead.txt
python3 tools/annex_preview/annex_render.py $O/beachhead.txt "$1/beachhead.png" 225 30 16
java -cp $O AnnexDump box $SEED $TIER $CELL -110 -110 150 150 $O/yards.txt
python3 tools/annex_preview/annex_render.py $O/yards.txt "$1/yards.png" 225 34 4
read FX FZ < <(java -cp $O AnnexDump near $SEED $TIER $CELL 80 0)
java -cp $O AnnexDump box $SEED $TIER $CELL $((FX-30)) $((FZ-30)) 61 61 $O/yard.txt
python3 tools/annex_preview/annex_render.py $O/yard.txt "$1/yard.png" 200 24 12
