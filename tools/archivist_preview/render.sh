#!/bin/bash
# Offline previews of the Archivist's sky (finale step 2), drawn from the game's own meshes in client/archivist
# (WitnessMesh, DomeTear, SkyQuads: plain Java, no game needed).
#   tools/archivist_preview/render.sh body                  -> build/archivist_preview/body.png
#   tools/archivist_preview/render.sh smash                 -> build/archivist_preview/smash.gif
#   tools/archivist_preview/render.sh prelude               -> build/archivist_preview/prelude.gif
#   tools/archivist_preview/render.sh sketch                -> build/archivist_preview/sketch.png
#   tools/archivist_preview/render.sh still <name> <tick> <wound> <hour> <x> <y> <z> <yaw> <pitch> <fov>
set -e
cd "$(dirname "$0")/../.."
O=build/archivist_preview
mkdir -p $O/classes
if [ -z "$NOCOMPILE" ]; then
  javac --release 17 -nowarn -proc:none -sourcepath src/main/java -d $O/classes src/main/java/com/jams/relicforge/client/archivist/{SkySink,SkyQuads,V,WitnessMesh,DomeTear}.java tools/archivist_preview/ArchivistPreview.java tools/archivist_preview/Sketch.java
fi
run() { java -Djava.awt.headless=true -cp $O/classes ArchivistPreview "$@"; }
gif() { python3 tools/archivist_preview/gif.py "$1" "$2" "${3:-90}"; }
case "$1" in
  body) run body $O/body.png; echo $O/body.png ;;
  smash) rm -rf $O/smash; run smash $O/smash; gif $O/smash $O/smash.gif 90; echo $O/smash.gif ;;
  prelude) rm -rf $O/prelude; run prelude $O/prelude; gif $O/prelude $O/prelude.gif 140; echo $O/prelude.gif ;;
  sketch) run sketch $O/sketch.png; echo $O/sketch.png ;;
  still) n=$2; shift 2; run still $O/$n.png "$@"; echo $O/$n.png ;;
esac
