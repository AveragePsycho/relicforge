#!/bin/bash
# rf205: offline pictures of the Throne, a Crucible and a Spire as built in the Works' block set, with the real
# textures. Core plans only (quick):  tools/blight_works_preview/plans.sh <out dir> [strain] [seed]
set -e
cd "$(dirname "$0")/../.."
O=build/blight_works_preview
mkdir -p $O "$1"
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/blight_works_preview/PlanDump.java
for k in throne crucible spire; do
  [ -n "$HIVE_ONLY" ] && break
  java -cp $O PlanDump $k ${2:-20} ${3:-7} $O/$k.txt
done
[ -n "$HIVE_ONLY" ] || python3 tools/blight_works_preview/plans_render.py $O "$1"
# rf208: whole Hives (Apex, Siphon, Foundry) on rolling land, at a few strains.
for st in 10 60 200; do
  java -cp $O PlanDump hive $st ${3:-7} $O/hive_$st.txt
  python3 tools/blight_works_preview/hive_render.py $O/hive_$st.txt "$1" "s${st}_"
done
