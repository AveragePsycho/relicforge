#!/bin/bash
# Horde rework W2: the crowd micro bench and preview sheet, no game needed.
#   tools/crowd_bench/render.sh            -> bench for 600 bodies (plain and shader-pack budgets), build/crowd_bench/sheet.png
#   BODIES=1000 tools/crowd_bench/render.sh
#   CROWD_TURN=3 tools/crowd_bench/render.sh   -> camera turning 3 deg a frame: counts visible tier changes (R4)
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/crowd_bench
mkdir -p $O/classes
CP="$J/jars/gson-2.10.1.jar:$(ls $J/jars/fastutil*.jar | head -1)"
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac --release 17 -nowarn -proc:none -d $O/classes -cp "$J/jars/jsr305-3.0.2.jar:$CP" @$O/srcs.txt tools/crowd_bench/CrowdBench.java
fi
java -cp "$O/classes:$CP" CrowdBench bench ${BODIES:-600} ${FRAMES:-3000}
java -cp "$O/classes:$CP" CrowdBench bench ${BODIES:-600} ${FRAMES:-3000} pack
java -cp "$O/classes:$CP" CrowdBench preview $O/preview.json
python3 tools/bake_preview/render.py $O/preview.json $O/sheet.png 4 -35 12
