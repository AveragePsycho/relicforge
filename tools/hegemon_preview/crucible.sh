#!/bin/bash
# Offline picture of a Crucible (part 3, step 5): the hall, its conduits and a few rounds of what its Hegemon builds,
# from the entry and from above with the roof cut away. Core only, so it's quick:
#   tools/hegemon_preview/crucible.sh <strain> <seed> [rounds] -> build/hegemon_preview/crucible_<strain>_<seed>.png
set -e
cd "$(dirname "$0")/../.."
O=build/hegemon_preview/crucible
mkdir -p $O
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/hegemon_preview/CrucibleShot.java
OUT=build/hegemon_preview/crucible_$1_$2.png
java -Djava.awt.headless=true -cp $O CrucibleShot $OUT $1 $2 ${3:-10}
echo "$OUT"
