#!/usr/bin/env bash
# Regenerates the Ponder scenes' schematics and lang lines from core.guide.demo.BuildDemo (from the repo root).
# Run it after changing StationViewer's examples, StationBody's specs or the demo lang keys; BuildDemoTest fails until you do.
set -euo pipefail
JARS=${JARS:-/mnt/project-files/build-jars/jars}
OUT=$(mktemp -d)
find src/main/java/com/jams/relicforge/core -name '*.java' > "$OUT/srcs.txt"
javac --release 17 -nowarn -proc:none -d "$OUT" -cp "$(ls "$JARS"/*.jar | tr "\n" ":")" @"$OUT/srcs.txt" tools/ponder_demos/PonderDemos.java
java -cp "$OUT:$JARS/gson-2.10.1.jar" PonderDemos
python3 - <<'PY'
import json, collections
p = 'src/main/resources/assets/relicforge/lang/en_us.json'
d = json.load(open(p, encoding='utf-8'), object_pairs_hook=collections.OrderedDict)
new = json.load(open('build/ponder_lang.json', encoding='utf-8'), object_pairs_hook=collections.OrderedDict)
# Scene lines are all rewritten (a scene that lost a line loses its key); tag names are hand-written and kept.
for k in [k for k in d if k.startswith('relicforge.ponder.') and not k.startswith('relicforge.ponder.tag.')]:
    del d[k]
d.update(new)
open(p, 'w', encoding='utf-8').write(json.dumps(d, indent=2, ensure_ascii=False) + "\n")
PY
