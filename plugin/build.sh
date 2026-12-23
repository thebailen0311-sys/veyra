#!/bin/sh
# Builds the plugin for Paper into dist/. Run from the project root.
set -e
find_() { find ~/.gradle/caches/modules-2 -name "$1" | grep -v sources | tail -1; }
CP=""; for J in "paper-api-1.21.11*.jar" "gson-2*.jar" "adventure-api-4*.jar" "adventure-key-4*.jar" "examination-api*.jar"; do CP="$CP;$(cygpath -w "$(find_ "$J")")"; done
rm -rf build/plugin; mkdir -p build/plugin dist
javac -encoding UTF-8 --release 21 -nowarn -cp "$CP" -d build/plugin plugin/src/dev/veyra/server/*.java
cp plugin/plugin.yml build/plugin/
jar cf dist/VeyraFriends-1.1.0.jar -C build/plugin .
