#!/usr/bin/env bash
# Whole-mod compile against the real Forge jars, as Gradle does it: --release 17 matches the
# build.gradle toolchain, so Java 21+ syntax (unconditional instanceof patterns, switch patterns,
# record patterns) fails here instead of on Jams's machine.
set -euo pipefail
JARS=${JARS:-/mnt/project-files/build-jars/jars}
CP=$(ls "$JARS"/*.jar | tr '\n' ':')
OUT=$(mktemp -d)
find src/main/java src/dhapi/java src/jadeapi/java src/ponderapi/java src/jeiapi/java src/createapi/java tools/compile_stubs -name '*.java' > "$OUT/srcs.txt"
javac --release 17 -nowarn -proc:none -d "$OUT/classes" -cp "$CP" @"$OUT/srcs.txt"
echo "compile ok (--release 17)"
