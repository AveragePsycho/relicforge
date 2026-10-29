#!/bin/bash
# New Leaf: the Margin's screen drawn offline: tools/margin_preview/render.sh [out dir] -> overview.png, might.png, hand.png, ...
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/margin_preview
mkdir -p $O/classes
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac -nowarn -proc:none -d $O/classes -cp "$(ls $J/jars/*.jar | tr '\n' ':')" @$O/srcs.txt tools/guide_preview/GuidePreview.java tools/margin_preview/MarginPreview.java
java -Djava.awt.headless=true -cp "$O/classes:src/main/resources:$(ls $J/jars/*.jar | tr '\n' ':')" MarginPreview ${1:-$O}
