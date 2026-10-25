#!/bin/bash
# Audits decor placement in every Backrooms level offline: see PlacementAudit.java. Example:
#   tools/backrooms_audit/run.sh 7 4 2            (seed, regions square, epochs; levels default to all eight)
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/backrooms_audit
mkdir -p $O/classes
CP="$(ls $J/jars/*.jar | tr '\n' ':')"
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac -nowarn -proc:none -d $O/classes -cp "$CP" @$O/srcs.txt tools/backrooms_audit/PlacementAudit.java
java -Xmx4g -cp "$O/classes:$CP" PlacementAudit "$@"
