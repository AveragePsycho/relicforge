#!/bin/bash
# Abyss step 5: offline stills of the Leviathan from core's real body and chain code, no game needed.
#   tools/leviathan_preview/render.sh out.png [yaw] [pitch] seed[:mouth[:bend]] ...
#   (W=, H= set each panel's size; NOCOMPILE=1 skips the compile.)
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/leviathan_preview
mkdir -p $O/classes
OUT=$1; shift
YAW=${1:--35}; PITCH=${2:-20}; shift 2 || true
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac --release 17 -nowarn -proc:none -d $O/classes -cp "$J/jars/jsr305-3.0.2.jar:$J/jars/gson-2.10.1.jar" @$O/srcs.txt tools/leviathan_preview/LeviathanDump.java
fi
java -cp "$O/classes:$J/jars/gson-2.10.1.jar" LeviathanDump $O/bodies.json "$@"
python3 tools/leviathan_preview/render.py $O/bodies.json "$OUT" "$YAW" "$PITCH"
