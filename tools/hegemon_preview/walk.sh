#!/bin/bash
# Offline Construct walk GIFs (rf327): before/after of a Strider's stepping legs and a Roller's rolling wheel.
#   tools/hegemon_preview/walk.sh [strider|roller|coil] [strain] -> build/construct_walk/<loco>.gif (before | after)
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/construct_walk
L=${1:-strider}
S=${2:-200}
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac --release 17 -nowarn -proc:none -d $O/classes -cp "$J/jars/jsr305-3.0.2.jar" @$O/srcs.txt tools/hegemon_preview/HegemonPreview.java tools/hegemon_preview/ConstructWalk.java
fi
rm -rf $O/$L-old $O/$L-new
java -Djava.awt.headless=true -cp $O/classes ConstructWalk $O/$L-old $L $S 240 old
java -Djava.awt.headless=true -cp $O/classes ConstructWalk $O/$L-new $L $S 240 new
ffmpeg -loglevel error -y -framerate 10 -i $O/$L-old/f%04d.png -framerate 10 -i $O/$L-new/f%04d.png \
  -filter_complex "[0][1]hstack=inputs=2,split[a][b];[a]palettegen=max_colors=96[p];[b][p]paletteuse" $O/$L.gif
echo "$O/$L.gif"
