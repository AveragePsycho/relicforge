#!/bin/bash
# Vault dungeons step 3: grown wings from above.  tools/dungeon_preview/render.sh <out.png> [seed...]
# KIT=<folder of room .nbt files> grows from those rooms (step 5) instead of the stand-in kit.
set -e
cd "$(dirname "$0")/../.."
O=build/dungeon_preview
mkdir -p $O
find src/main/java/com/jams/relicforge/core/withheld/dungeon -name '*.java' > $O/srcs.txt
echo src/main/java/com/jams/relicforge/withheld/stacks/KitFiles.java >> $O/srcs.txt
CP=$(ls /mnt/project-files/build-jars/jars/*.jar | tr '\n' ':')
javac --release 17 -nowarn -proc:none -cp "$CP" -d $O @$O/srcs.txt tools/dungeon_preview/DungeonPreview.java
OUT=$1; shift
java -cp "$O:$CP" DungeonPreview "$OUT" "${@:-1 2 3 4}"
