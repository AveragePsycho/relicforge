#!/bin/bash
# offline pictures of the Transcendent build.  tools/transcend_preview/render.sh <out dir> [seed]
set -e
cd "$(dirname "$0")/../.."
O=build/transcend_preview
mkdir -p $O "$1"
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/transcend_preview/SiteDump.java
java -cp $O SiteDump ${2:-2024} 3 > $O/sites.txt
python3 tools/transcend_preview/transcend_render.py "$1" $O/sites.txt
