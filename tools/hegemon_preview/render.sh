#!/bin/bash
# Offline Hegemon preview (part 3, step 1): draws generated bodies from core's HegemonGen/HegemonPose, no game needed.
#   tools/hegemon_preview/render.sh sheet [count]                      -> build/hegemon_preview/sheet.png
#   tools/hegemon_preview/render.sh classes [strain]                   -> build/hegemon_preview/classes.png
#   tools/hegemon_preview/render.sh one <seed> <strain> [time] [expose] -> build/hegemon_preview/<seed>_<strain>.png
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/hegemon_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac --release 17 -nowarn -proc:none -d $O/classes -cp "$J/jars/jsr305-3.0.2.jar" @$O/srcs.txt tools/hegemon_preview/HegemonPreview.java
fi
if [ "$1" = "classes" ]; then
  java -Djava.awt.headless=true -cp $O/classes HegemonPreview classes $O/classes.png ${2:-250}
  echo "$O/classes.png"
elif [ "$1" = "sheet" ]; then
  java -Djava.awt.headless=true -cp $O/classes HegemonPreview sheet $O/sheet.png ${2:-50}
  echo "$O/sheet.png"
else
  java -Djava.awt.headless=true -cp $O/classes HegemonPreview one $O/$2_$3.png $2 $3 ${4:-0} ${5:-0}
  echo "$O/$2_$3.png"
fi
