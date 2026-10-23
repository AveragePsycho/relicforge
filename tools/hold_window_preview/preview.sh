#!/usr/bin/env bash
# Rasterises a Hold window's view (core/blight/WindowView) from a few eyes. Usage: tools/hold_window_preview/preview.sh out.png [seed]
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
OUT=$(mktemp -d)
javac -d "$OUT" "$ROOT/src/main/java/com/jams/relicforge/core/blight/WindowView.java" "$ROOT/src/main/java/com/jams/relicforge/core/blight/Aspect.java" "$ROOT/tools/hold_window_preview/Preview.java"
java -Djava.awt.headless=true -cp "$OUT" Preview "$@"
