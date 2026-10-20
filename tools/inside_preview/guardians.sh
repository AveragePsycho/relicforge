#!/bin/bash
# The ring guardians' model sheets (archivist-inside-design.md G6A/G8A) from the game's own meshes (GuardianModels):
#   tools/inside_preview/guardians.sh [outDir] [phagocyte|curator|scrivener|lineup]
#   -> <outDir>/guardian-phagocyte.png, guardian-curator.png, guardian-scrivener.png, guardians-lineup.png
# (outDir defaults to build/inside_preview)
set -e
cd "$(dirname "$0")/../.."
O=build/inside_preview
mkdir -p $O/guardians
javac --release 17 -nowarn -proc:none -d $O/guardians \
  src/main/java/com/jams/relicforge/client/archivist/inside/cells/{CellMesh,CellModels,CellIK,HeartModels,GuardianModels}.java tools/inside_preview/GuardianSheet.java
java -Xmx4g -Djava.awt.headless=true -cp $O/guardians GuardianSheet "${1:-$O}" "${2:-}"
