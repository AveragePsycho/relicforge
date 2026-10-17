#!/bin/bash
# The Archivist's writing screen (Original Ink, Vellum) drawn offline: tools/writing_preview/render.sh [out dir]
# -> relic_*.png, artifact_*.png. The preview column shows a short stand-in for the item's tooltip.
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/writing_preview
mkdir -p $O/classes
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac -nowarn -proc:none -d $O/classes -cp "$(ls $J/jars/*.jar | tr '\n' ':')" @$O/srcs.txt tools/guide_preview/GuidePreview.java tools/writing_preview/WritingPreview.java
java -Djava.awt.headless=true -cp "$O/classes:src/main/resources:$(ls $J/jars/*.jar | tr '\n' ':')" WritingPreview ${1:-$O}
