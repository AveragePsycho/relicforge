#!/bin/bash
# Horde rework W7: FacsimileModel per-cube body pass vs the per-bone bake, 24 Bloomed, no game needed.
#   tools/bone_bench/run.sh [frames]
# Also renders build/bone_bench/parity.png (old vs new vs difference).
# Compiles the whole mod against the Forge jars (as tools/compile_check.sh), then runs BoneBench on the JVM.
set -e
cd "$(dirname "$0")/../.."
JARS=${JARS:-/mnt/project-files/build-jars/jars}
CP=$(ls "$JARS"/*.jar | tr '\n' ':')
O=build/bone_bench
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  find src/main/java src/dhapi/java src/jadeapi/java src/ponderapi/java src/jeiapi/java src/createapi/java tools/compile_stubs -name '*.java' > $O/srcs.txt
  javac --release 17 -nowarn -proc:none -d $O/classes -cp "$CP" @$O/srcs.txt tools/bone_bench/BoneBench.java tools/bone_bench/BoneParity.java 2>&1 | grep -v '^Note' || true
fi
java -cp "$O/classes:$CP" BoneBench ${1:-2000}
# Pixel parity sheet: old per-cube pass vs baked + culled, 15 bodies -> build/bone_bench/parity.png
java -cp "$O/classes:$CP" BoneParity $O/parity.json
python3 tools/bone_bench/parity.py $O/parity.json $O/parity.png
