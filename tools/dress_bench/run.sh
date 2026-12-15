#!/usr/bin/env bash
# Bloom dressing benchmark: ./run.sh [citySize]
set -euo pipefail
cd "$(dirname "$0")/../.."
JARS=${JARS:-/mnt/project-files/build-jars/jars}
OUT=build/dress_bench; mkdir -p $OUT
javac --release 17 -nowarn -d $OUT -cp $JARS/fastutil-8.5.12.jar src/main/java/com/jams/relicforge/core/dressing/*.java \
  src/main/java/com/jams/relicforge/core/city/CitySite.java src/main/java/com/jams/relicforge/core/horde/VoxelTerrain.java \
  src/main/java/com/jams/relicforge/core/horde/HordeTerrain.java tools/dress_bench/DressBench.java
java -cp $OUT:$JARS/fastutil-8.5.12.jar DressBench "$@"
