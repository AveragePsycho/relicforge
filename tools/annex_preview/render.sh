#!/bin/bash
# Part 5: offline pictures of an Annex region.  tools/annex_preview/render.sh <out dir> [seed] [tier] [cell]
set -e
cd "$(dirname "$0")/../.."
O=build/annex_preview
mkdir -p $O "$1"
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/annex_preview/AnnexDump.java
SEED=${2:-2024}; TIER=${3:-1}; CELL=${4:-3}
java -cp $O AnnexDump districts $SEED $TIER $CELL
java -cp $O AnnexDump map $SEED $TIER $CELL "$1/region_map.png"
java -cp $O AnnexDump box $SEED $TIER $CELL -16 -16 33 33 $O/beachhead.txt
python3 tools/annex_preview/annex_render.py $O/beachhead.txt "$1/beachhead.png" 225 30 16
# Step 4: one of each district's yards (where the region has it), from a little way off.
for K in ${KINDS:-FOUNDRY TANK MAST INDEX SIPHON SPIRE}; do
  D=""; [ $K = MAST ] && D=MAST_FOREST
  read FX FZ < <(java -cp $O AnnexDump near $SEED $TIER $CELL 0 0 $K $D) || true
  [ "$FX" = "none" ] && continue
  R=34; [ $K = SPIRE ] && R=40
  java -cp $O AnnexDump box $SEED $TIER $CELL $((FX-R)) $((FZ-R)) $((2*R+1)) $((2*R+1)) $O/$K.txt
  python3 tools/annex_preview/annex_render.py $O/$K.txt "$1/$(echo $K | tr A-Z a-z).png" 215 28 9
done
# Step 4b: each site.
if [ -n "$SITES" ]; then
  java -cp $O AnnexDump sites $SEED $TIER $CELL | grep -v JAVA_TOOL | while read K SX SZ M; do
    R=36; [ $K = CRUCIBLE ] && R=40
    java -cp $O AnnexDump box $SEED $TIER $CELL $((SX-R)) $((SZ-R)) $((2*R+1)) $((2*R+1)) $O/site_$K.txt
    python3 tools/annex_preview/annex_render.py $O/site_$K.txt "$1/site_$(echo $K | tr A-Z a-z).png" 215 28 8
  done
fi
