#!/bin/bash
# Offline stills of the Bloomed (outbreak thread A) from core body code, no game needed.
#   tools/bloom_preview/render.sh out.png [yaw] [pitch] strain:stage:biome[:seed] ...
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/bloom_preview
mkdir -p $O/classes
OUT=$1; shift
YAW=${1:--35}; PITCH=${2:-12}; shift 2 || true
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac --release 17 -nowarn -proc:none -d $O/classes -cp "$J/jars/jsr305-3.0.2.jar:$J/jars/gson-2.10.1.jar:$(ls $J/jars/fastutil*.jar | head -1)" @$O/srcs.txt tools/bloom_preview/BloomDump.java src/main/java/com/jams/relicforge/client/gore/FacsCarve.java
fi
java -cp "$O/classes:$J/jars/gson-2.10.1.jar:$(ls $J/jars/fastutil*.jar | head -1)" BloomDump $O/bodies.json "$@"
python3 tools/sea_preview/render.py $O/bodies.json "$OUT" "$YAW" "$PITCH"
