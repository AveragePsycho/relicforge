#!/bin/bash
# Renders the Research Floor offline (plan 3): see ResearchPreview.java for the commands. Examples:
#   tools/research_preview/render.sh iso 13 225 build/research_preview/iso.png
#   tools/research_preview/render.sh shot 56.5 3.6 92 180 -8 build/research_preview/lobby.png
# Unzips the vanilla block textures from client-extra.jar the first time (JARS, default /mnt/project-files/build-jars).
set -e
cd "$(dirname "$0")/../.."
J=${JARS:-/mnt/project-files/build-jars}
O=build/research_preview
mkdir -p $O/classes
if [ ! -d $O/vanilla ]; then (mkdir -p $O/vanilla && cd $O/vanilla && unzip -q -o $J/client-extra.jar 'assets/minecraft/textures/block/*'); fi
if [ -z "$NOCOMPILE" ]; then
  javac -nowarn -proc:none -d $O/classes src/main/java/com/jams/relicforge/core/secret/ResearchPlan.java tools/research_preview/ResearchPreview.java
fi
java -Djava.awt.headless=true $JOPTS -cp "$O/classes" ResearchPreview "$@"
