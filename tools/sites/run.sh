#!/usr/bin/env bash
# Regenerates the overworld sites' structure templates (data/relicforge/structures/sites/*.nbt) from core.site.SitePlans
# (from the repo root). Run it after changing a site plan; SitePlanTest fails until you do.
set -euo pipefail
JARS=${JARS:-/mnt/project-files/build-jars/jars}
OUT=$(mktemp -d)
find src/main/java/com/jams/relicforge/core -name '*.java' > "$OUT/srcs.txt"
javac --release 17 -nowarn -proc:none -d "$OUT" -cp "$(ls "$JARS"/*.jar | tr "\n" ":")" @"$OUT/srcs.txt" tools/sites/Sites.java
java -cp "$OUT" Sites
