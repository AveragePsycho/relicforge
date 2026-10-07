#!/bin/sh
# Renders the rf133 element-mark mockups: compiles core/visual, dumps the real layouts, draws them.
# Usage: tools/mock_element_marks.sh [fire|lightning|necrotic|psychic|all] [out_dir]
set -e
TMP=$(mktemp -d)
javac -proc:none -d "$TMP" src/main/java/com/jams/relicforge/core/visual/ScorchShape.java \
    src/main/java/com/jams/relicforge/core/visual/BoneShape.java src/main/java/com/jams/relicforge/core/visual/TabletShape.java
java -cp "$TMP" tools/mock_marks/MarksDump.java > "$TMP/marks.json"
python3 tools/mock_element_marks.py "$TMP/marks.json" "${1:-all}" "${2:-tools/preview/element_marks}"
rm -rf "$TMP"
