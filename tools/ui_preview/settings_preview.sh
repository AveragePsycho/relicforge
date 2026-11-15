#!/bin/bash
# Renders the settings screen's five tabs (and its Defaults confirm) offline to PNGs (plan 08).
#   tools/ui_preview/settings_preview.sh [outDir] [scale]
# Output defaults to build/settings_preview/.
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/settings_preview
OUT=${1:-$O}
CP="$(ls $J/jars/*.jar | tr '\n' ':')"
mkdir -p $O/classes
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac -nowarn -proc:none --release 17 -d $O/classes -cp "$CP" -implicit:none -sourcepath src/main/java:src/dhapi/java:src/jadeapi/java:src/ponderapi/java:tools/compile_stubs @$O/srcs.txt \
  src/main/java/com/jams/relicforge/client/ClientConfig.java tools/guide_preview/GuidePreview.java tools/ui_preview/SettingsPreview.java
java -Djava.awt.headless=true -cp "$O/classes:src/main/resources:$CP" SettingsPreview "$OUT" ${2:-2}
