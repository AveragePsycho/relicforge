#!/bin/bash
# Abyss step 3: offline stills of Sunken Facsimile forms from core's real body code, no game needed.
#   tools/sea_preview/render.sh out.png [yaw] [pitch] form:seed[:age] ...     (forms: fish bell fry crawler angler)
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/sea_preview
mkdir -p $O/classes
OUT=$1; shift
YAW=${1:--35}; PITCH=${2:-12}; shift 2 || true
if [ -z "$NOCOMPILE" ]; then
  find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
  javac --release 17 -nowarn -proc:none -d $O/classes -cp "$J/jars/jsr305-3.0.2.jar:$J/jars/gson-2.10.1.jar" @$O/srcs.txt tools/sea_preview/SeaDump.java
fi
java -cp "$O/classes:$J/jars/gson-2.10.1.jar" SeaDump $O/bodies.json "$@"
python3 tools/sea_preview/render.py $O/bodies.json "$OUT" "$YAW" "$PITCH"
