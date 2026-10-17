#!/bin/bash
# Offline stills of the dark between (Archivist Act 2): the game's own sky geometry and generator blocks, no game needed.
#   tools/beyond_preview/render.sh   -> build/beyond_preview/*.png
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars/jars}
CP=$(ls "$J"/*.jar | tr '\n' ':')
O=build/beyond_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  javac --release 17 -nowarn -proc:none -implicit:class -d $O/classes -cp "$CP" -sourcepath src/main/java:src/dhapi/java:src/jadeapi/java:tools/compile_stubs tools/beyond_preview/BeyondPreview.java
  # the Backrooms preview's models colour the debris cut from its levels
  javac --release 17 -nowarn -proc:none -implicit:class -d $O/classes -cp "$O/classes:$CP" -sourcepath src/main/java tools/backrooms_preview/BackroomsPreview.java
fi
java -Djava.awt.headless=true -cp "$O/classes:$CP" com.jams.relicforge.client.archivist.beyond.BeyondPreview $O $1
ls $O/*.png | tail -3
