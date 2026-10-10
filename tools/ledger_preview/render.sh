#!/bin/bash
# rf228: the Ledger's book drawn offline: tools/ledger_preview/render.sh [out dir] -> board.png, contracts.png, unmade.png
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/ledger_preview
mkdir -p $O/classes
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac -nowarn -proc:none -d $O/classes -cp "$(ls $J/jars/*.jar | tr '\n' ':')" @$O/srcs.txt tools/guide_preview/GuidePreview.java tools/ledger_preview/LedgerPreview.java
java -Djava.awt.headless=true -cp "$O/classes:src/main/resources:$(ls $J/jars/*.jar | tr '\n' ':')" LedgerPreview ${1:-$O}
