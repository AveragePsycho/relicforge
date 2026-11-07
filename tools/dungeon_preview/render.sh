#!/bin/bash
# Vault dungeons step 3: grown wings from above.  tools/dungeon_preview/render.sh <out.png> [seed...]
set -e
cd "$(dirname "$0")/../.."
O=build/dungeon_preview
mkdir -p $O
find src/main/java/com/jams/relicforge/core/withheld/dungeon -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O @$O/srcs.txt tools/dungeon_preview/DungeonPreview.java
OUT=$1; shift
java -cp $O DungeonPreview "$OUT" "${@:-1 2 3 4}"
