#!/bin/bash
# Round 7c offline GL harness for the Direct crowd path (Xvfb + Mesa llvmpipe, Minecraft's LWJGL 3.3.1 natives).
# usage: tools/crowd_gl/render.sh [bodies=600] [out dir=build/crowd_gl/out]
# Prints: GL version, whether Direct runs here, upload totals, GL state before/after, the pixel diff against the
# batched path drawn with vanilla's rendertype_entity_cutout_no_cull; writes cpu-vanilla.png, direct.png, diff.png.
set -e
cd "$(dirname "$0")/../.."
J=/mnt/project-files/build-jars; L=$J/runtime/libs; O=build/crowd_gl
CP="$J/jars/gson-2.10.1.jar:$(ls $J/jars/fastutil*.jar | head -1):$L/lwjgl-3.3.1.jar:$L/lwjgl-glfw-3.3.1.jar:$L/lwjgl-opengl-3.3.1.jar"
NAT=$O/natives; mkdir -p $NAT
for j in $L/lwjgl-3.3.1-natives-linux.jar $L/lwjgl-glfw-3.3.1-natives-linux.jar $L/lwjgl-opengl-3.3.1-natives-linux.jar; do unzip -o -q -j $j '*.so' -d $NAT; done
MC=$O/mc; [ -d $MC/assets ] || unzip -o -q $J/client-extra.jar 'assets/minecraft/shaders/*' -d $MC
rm -rf $O/classes; mkdir -p $O/classes
find src/main/java/com/jams/relicforge/core -name "*.java" > $O/srcs.txt
echo src/main/java/com/jams/relicforge/client/crowd/direct/DirectGl.java >> $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O/classes -cp "$J/jars/jsr305-3.0.2.jar:$CP" @$O/srcs.txt tools/crowd_bench/CrowdBench.java tools/crowd_gl/CrowdGl.java 2>&1 | grep -v "Picked\|^Note" | tail -5
pgrep -x Xvfb >/dev/null || (Xvfb :99 -screen 0 1280x1024x24 >/dev/null 2>&1 &) ; sleep 1
DISPLAY=:99 java -Dorg.lwjgl.librarypath=$PWD/$NAT -cp "$O/classes:$CP" CrowdGl ${1:-600} ${2:-$O/out} $MC/assets/minecraft/shaders 2>&1 | grep -v Picked
