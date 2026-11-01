#!/usr/bin/env bash
# Strange side: top-down maps of Off-Plan floors. Usage: tools/strange_preview/render.sh <out dir> <seed> <depth>...
# Writes <out>/B<depth>_s<seed>.png (version 2, warped) and prints each floor's line (sources, mutations, warps).
set -euo pipefail
OUT=$1; SEED=$2; shift 2
J=/mnt/project-files/build-jars
CP=$(ls $J/jars/*.jar | tr '\n' ':')
TMP=$(mktemp -d)
find src/main/java/com/jams/relicforge/core -name '*.java' > "$TMP/srcs.txt"
javac --release 17 -nowarn -proc:none -d "$TMP" -cp "$CP" @"$TMP/srcs.txt" tools/strange_preview/OffPlanMap.java
mkdir -p "$OUT"
for D in "$@"; do java -cp "$TMP:$CP" OffPlanMap "$SEED" "$D" 2 "$OUT/B${D}_s${SEED}.png" 3; done
