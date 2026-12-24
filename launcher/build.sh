#!/bin/sh
# Builds Glasune for every supported version, then the launcher with all of them inside. Run from the project root.
set -e
export GRADLE_OPTS="-Dorg.gradle.priority=low"
V=1.6.0
mkdir -p dist
# Older jars step aside, they are not deleted.
mkdir -p build/old
for J in dist/glasune-*.jar; do [ -f "$J" ] && mv -f "$J" build/old/; done
one() { (cd "$1" && ./gradlew build -x test -x runClientGameTest -x runGameTest -q); }
# Two at a time: separate projects, and light enough to run beside a game.
one . & A=$!
one versions/26.1.2 & B=$!
wait $A; wait $B
one versions/26.2 & A=$!
one versions/26.3 & B=$!
wait $A; wait $B
cp build/libs/glasune-client-$V.jar dist/glasune-$V-mc1.21.11.jar
RES="/res:dist\\\\glasune-$V-mc1.21.11.jar,glasune-1.21.11.jar"
for G in 26.1.2 26.2 26.3; do
 cp versions/$G/build/libs/glasune-client-$V.jar dist/glasune-$V-mc$G.jar
 RES="$RES /res:dist\\\\glasune-$V-mc$G.jar,glasune-$G.jar"
done
SND=""
for W in click hover open success fail on off page intro launch tick lofi; do SND="$SND /res:launcher\\sounds\\$W.wav,$W.wav"; done
IDRES=""
[ -f launcher/clientid.txt ] && IDRES="/res:launcher\\clientid.txt,clientid.txt"
F=C:/Windows/Microsoft.NET/Framework64/v4.0.30319
MSYS2_ARG_CONV_EXCL='*' $F/csc.exe /nologo /target:winexe /optimize+ /platform:anycpu /out:dist\\\\GlasuneLauncher.new.exe \
 /win32icon:launcher\\\\glasune.ico \
 /r:$F/WPF/PresentationFramework.dll /r:$F/WPF/PresentationCore.dll /r:$F/WPF/WindowsBase.dll /r:$F/System.Xaml.dll /r:$F/System.Web.Extensions.dll /r:$F/Microsoft.VisualBasic.dll /r:$F/System.IO.Compression.dll /r:$F/System.IO.Compression.FileSystem.dll \
 $IDRES $RES $SND /res:launcher\\\\sounds\\\\christmas.mp3,christmas.mp3 /res:launcher\\\\glasune.ico,glasune.ico /res:src\\\\client\\\\resources\\\\assets\\\\halcyon\\\\font\\\\inter-bold.ttf,inter-bold.ttf launcher\\\\Launcher.cs launcher\\\\Core.cs launcher\\\\Look.cs launcher\\\\Crystal.cs launcher\\\\Festive.cs launcher\\\\Gifts.cs launcher\\\\Sky.cs launcher\\\\Party.cs launcher\\\\Frost.cs launcher\\\\Motion.cs /res:launcher\\\\changelog.json,changelog.json /res:launcher\\\\repo.txt,repo.txt
# An open launcher keeps its file busy, but Windows lets it be moved out of the way.
[ -f dist/GlasuneLauncher.exe ] && mkdir -p build/old && mv dist/GlasuneLauncher.exe build/old/GlasuneLauncher-$(date +%s).exe
mv dist/GlasuneLauncher.new.exe dist/GlasuneLauncher.exe
# What the launcher checks an update against.
# Launchers up to 1.5.9 look for an update under the old name, so every release needs both.
cp dist/GlasuneLauncher.exe dist/VeyraLauncher.exe
(cd dist && sha256sum GlasuneLauncher.exe VeyraLauncher.exe glasune-$V-mc*.jar > SHA256SUMS.txt)
