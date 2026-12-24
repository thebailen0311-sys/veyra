#!/bin/sh
# Builds the plugin for Paper into dist/. Run from the project root.
set -e
find_() { find ~/.gradle/caches/modules-2 -name "$1" | grep -v sources | tail -1; }
CP=""; for J in "paper-api-1.21.11*.jar" "gson-2*.jar" "adventure-api-4*.jar" "adventure-key-4*.jar" "examination-api*.jar" "joml-1.10.8.jar" "guava-3*-jre.jar" "annotations-2*.jar"; do CP="$CP;$(cygpath -w "$(find_ "$J")")"; done
rm -rf build/plugin; mkdir -p build/plugin dist
javac -encoding UTF-8 --release 21 -nowarn -cp "$CP" -d build/plugin plugin/src/dev/glasune/server/*.java
cp plugin/plugin.yml plugin/config.yml plugin/res/blocks.txt build/plugin/
mkdir -p build/plugin/emotes; cp src/client/resources/assets/halcyon/emotes/*.json build/plugin/emotes/
jar cf dist/GlasuneFriends-1.3.0.jar -C build/plugin .

# The sounds alone, as a resource pack for players without Glasune.
P=build/soundpack; rm -rf $P; mkdir -p $P/assets/veyra/sounds; cp src/client/resources/assets/halcyon/sounds/emote/*.ogg $P/assets/veyra/sounds/
echo '{"pack":{"description":"Glasune emote sounds","pack_format":64,"supported_formats":[34,9999],"min_format":34,"max_format":9999}}' > $P/pack.mcmeta
(echo '{'; C=""; for F in $P/assets/veyra/sounds/*.ogg; do N=$(basename $F .ogg); [ $N = own ] && continue; printf '%s"emote.%s":{"sounds":[{"name":"veyra:%s","stream":true}]}' "$C" $N $N; C=","; done; echo '}') > $P/assets/veyra/sounds.json
rm -f dist/GlasuneSounds.zip; jar cfM dist/GlasuneSounds.zip -C $P .
