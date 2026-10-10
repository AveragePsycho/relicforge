#!/bin/bash
# rf211: offline pictures of the Tenders, from the core bodies the game draws.  tools/tender_preview/render.sh <out dir>
set -e
cd "$(dirname "$0")/../.."
O=build/tender_preview
mkdir -p $O "$1"
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/tender_preview/TenderDump.java
java -cp $O TenderDump $O/tenders.txt
python3 tools/tender_preview/render.py $O/tenders.txt "$1"
