#!/bin/bash
# Horde rework W6: hero layer before/after stills (stairs, a wall, a lunge, carved wounds), no game needed.
#   tools/hero_preview/render.sh  -> build/hero_preview/sheet.png
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/hero_preview
mkdir -p $O/classes
CP="$J/jars/gson-2.10.1.jar:$(ls $J/jars/fastutil*.jar | head -1)"
if [ -z "$NOCOMPILE" ]; then
  { find src/main/java/com/jams/relicforge/core -name '*.java'; echo src/main/java/com/jams/relicforge/client/gore/FacsCarve.java;
    echo src/main/java/com/jams/relicforge/client/crowd/hero/HeroCarve.java; } > $O/srcs.txt
  javac --release 17 -nowarn -proc:none -d $O/classes -cp "$J/jars/jsr305-3.0.2.jar:$CP" @$O/srcs.txt tools/hero_preview/HeroPreview.java
fi
java -cp "$O/classes:$CP" HeroPreview $O/preview.json $MODE
python3 tools/bake_preview/render.py $O/preview.json $O/sheet.png 2 ${YAW:-30} ${PITCH:-10}
