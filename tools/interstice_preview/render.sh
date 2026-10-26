#!/bin/bash
# Offline pictures of the Interstice (Nether/End expansion step 4): the web round the Knot from above, then one Seam of
# each room (its Strand, island, patch and Stitch) and close on its patch.  tools/interstice_preview/render.sh <out dir> [seed]
set -e
cd "$(dirname "$0")/../.."
O=build/interstice_preview
mkdir -p $O "$1"
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/interstice_preview/IntersticeDump.java
SEED=${2:-2024}
java -cp $O IntersticeDump map $SEED 4600 "$1/web_map.png"
java -cp $O IntersticeDump seams $SEED 5 > $O/seams.txt
for R in ${ROOMS:-overworld plenum lobby parkade boiler_rooms pool_rooms mall hotel school library abyss annex}; do
  read _ IX TOP IZ F W SX SY SZ < <(grep "^$R " $O/seams.txt | head -1) || continue
  case $F in north) Y=20;; east) Y=290;; south) Y=200;; west) Y=110;; esac
  java -cp $O IntersticeDump box $SEED $((IX-20)) $((IZ-20)) $((IX+20)) $((IZ+20)) $O/$R.txt > /dev/null
  python3 tools/interstice_preview/render.py $O/$R.txt "$1/seam_$R.png" $R $Y 38 14
  # Close: the patch and its Stitch.
  java -cp $O IntersticeDump box $SEED $((IX-9)) $((IZ-9)) $((IX+9)) $((IZ+9)) $O/${R}_close.txt > /dev/null
  python3 tools/interstice_preview/render.py $O/${R}_close.txt "$1/close_$R.png" $R $Y 30 30
done
