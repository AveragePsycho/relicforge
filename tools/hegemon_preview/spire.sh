#!/bin/bash
# Offline picture of a Convergence Spire (part 3, step 6) on flat ground with its veins, from the ground and above.
#   tools/hegemon_preview/spire.sh <strain> <seed> -> build/hegemon_preview/spire_<strain>_<seed>.png
set -e
cd "$(dirname "$0")/../.."
O=build/hegemon_preview/crucible
mkdir -p $O
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/hegemon_preview/CrucibleShot.java tools/hegemon_preview/SpireShot.java
OUT=build/hegemon_preview/spire_$1_$2.png
java -Djava.awt.headless=true -cp $O SpireShot $OUT $1 $2
echo "$OUT"
