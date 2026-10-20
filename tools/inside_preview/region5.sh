#!/bin/bash
# Previews of the seeded district layouts (blight/archivist-inside-design.md G8A), from core/archivist/inside/layout:
#   tools/inside_preview/region5.sh OUTDIR [ring2 ring2view ring1pool ring1district ring3pool ring3district]
# (all of them when none are named) -> OUTDIR/ring2-seedA-vs-B.png, ring2-maze-view.png, ring1-pool.png, ...
set -e
cd "$(dirname "$0")/../.."
O=build/inside_preview
OUT=$1
shift
mkdir -p $O/region5
javac --release 17 -nowarn -proc:none -d $O/region5 src/main/java/com/jams/relicforge/core/archivist/inside/*.java \
  src/main/java/com/jams/relicforge/core/archivist/inside/layout/*.java tools/inside_preview/StacksView.java \
  tools/inside_preview/Region5.java tools/inside_preview/Region5View.java
if [ $# -eq 0 ]; then set -- ring2 ring2view ring1pool ring1district ring3pool ring3district; fi
java -Djava.awt.headless=true -cp $O/region5 Region5 "$OUT" "$@"
