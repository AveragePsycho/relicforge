#!/bin/bash
# Renders the Backrooms offline (rf136): see BackroomsPreview.java for the commands. Examples:
#   tools/backrooms_preview/render.sh list 7
#   tools/backrooms_preview/render.sh piece 7 cubicles 0 0 0 0 -45 10 build/backrooms_preview/cubicles.png
#   tools/backrooms_preview/render.sh shot 7 10.5 13.6 4.5 0 5 build/backrooms_preview/halls.png
#   LEVEL=parkade tools/backrooms_preview/render.sh arrive 7 1   (then a shot there; LEVEL: parkade, boiler_rooms, pool_rooms)
# Needs the jar folder from the real-compile recipe (JARS, default /mnt/project-files/build-jars) for gson.
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/backrooms_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac -nowarn -proc:none -d $O/classes -cp "$(ls $J/jars/*.jar | tr '\n' ':')" @$O/srcs.txt tools/backrooms_preview/BackroomsPreview.java
fi
java -Djava.awt.headless=true -Dlevel=${LEVEL:-lobby} -Dbleed=${BLEED:-false} -cp "$O/classes:$(ls $J/jars/*.jar | tr '\n' ':')" BackroomsPreview "$@"
