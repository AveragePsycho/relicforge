#!/bin/bash
# rf217: the Salvaged skin stage on vanilla cow and zombie.  tools/blight_salvage_preview/render.sh <out.png>
set -e
cd "$(dirname "$0")/../.."
O=build/salvage_preview
mkdir -p $O/skins
find src/main/java/com/jams/relicforge/core -name '*.java' > $O/srcs.txt
javac --release 17 -nowarn -proc:none -d $O -cp /mnt/project-files/build-jars/jars/jsr305-3.0.2.jar @$O/srcs.txt tools/blight_salvage_preview/SalvageDump.java
(cd $O/skins && unzip -o -j -q /mnt/project-files/build-jars/client-extra.jar assets/minecraft/textures/entity/cow/cow.png assets/minecraft/textures/entity/zombie/zombie.png)
java -cp $O SalvageDump $O/layers $O/skins/cow.png $O/skins/zombie.png
python3 tools/blight_salvage_preview/render.py $O/layers "${1:-$O/salvage.png}" /mnt/project-files/blight
python3 tools/blight_salvage_preview/rendering.py $O/layers "$O/rendering.png" /mnt/project-files/blight
python3 tools/blight_salvage_preview/bodies.py $O/layers "$O/bodies.png" /mnt/project-files/blight
