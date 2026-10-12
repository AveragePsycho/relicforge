#!/bin/bash
# Offline shot of a Hegemon as the game's own HegemonRenderer draws it (part 3, step 2), no game needed:
#   tools/hegemon_preview/ingame.sh one <seed> <strain> <class|any> [time] [expose] -> build/hegemon_preview/ingame_<seed>.png (near, mid, far)
#   tools/hegemon_preview/ingame.sh sheet <class|any> [strain] [count]              -> build/hegemon_preview/ingame_<class>.png
#   tools/hegemon_preview/ingame.sh walk <seed> [strain] [cut]                       -> a Strider walking (cut: two legs gone)
#   tools/hegemon_preview/ingame.sh motion <seed> <coil|roller> [strain]             -> eases up, stops (a Roller opens)
#   tools/hegemon_preview/ingame.sh rewrite <seed> [strain] [class|any]              -> limbs cut, unspooling, blueprint, assembling
#   tools/hegemon_preview/ingame.sh constructs <strain> [count]                     -> Annex Constructs, a person beside each
# Compiles the mod against the real Forge jars (as tools/compile_check.sh does), so it takes a minute the first time.
set -e
cd "$(dirname "$0")/../.."
JARS=${JARS:-/mnt/project-files/build-jars/jars}
CP=$(ls "$JARS"/*.jar | tr '\n' ':')
O=build/hegemon_preview
mkdir -p $O/mod
if [ -z "$NOCOMPILE" ]; then
  find src/main/java -name '*.java' > $O/modsrcs.txt
  javac --release 17 -nowarn -proc:none -d $O/mod -cp "$CP" @$O/modsrcs.txt tools/hegemon_preview/HegemonShot.java
fi
RUN="java -Djava.awt.headless=true -cp $O/mod:$CP com.jams.relicforge.client.blight.HegemonShot"
if [ "$1" = "motion" ]; then
  $RUN motion $O/ingame_motion_$3_$2.png $2 ${4:-200} $3
  echo "$O/ingame_motion_$3_$2.png"
elif [ "$1" = "walk" ]; then
  $RUN walk $O/ingame_walk_$2$4.png $2 ${3:-200} $4
  echo "$O/ingame_walk_$2$4.png"
elif [ "$1" = "rewrite" ]; then
  $RUN rewrite $O/ingame_rewrite_$2.png $2 ${3:-200} ${4:-any}
  echo "$O/ingame_rewrite_$2.png"
elif [ "$1" = "constructs" ]; then
  $RUN constructs $O/ingame_constructs_$2.png ${2:-200} ${3:-12}
  echo "$O/ingame_constructs_$2.png"
elif [ "$1" = "sheet" ]; then
  $RUN sheet $O/ingame_$2.png $2 ${3:-200} ${4:-12}
  echo "$O/ingame_$2.png"
else
  $RUN $O/ingame_$2.png $2 $3 $4 ${5:-0} ${6:-0}
  echo "$O/ingame_$2.png"
fi
