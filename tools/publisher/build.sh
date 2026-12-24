#!/bin/sh
# Builds the Veyra Publisher app into dist/VeyraPublisher.exe. Run it from the project root.
cd /c/Users/Trace/Desktop/Halcyon || exit 1
F=C:/Windows/Microsoft.NET/Framework64/v4.0.30319
mkdir -p dist
cp -f launcher/veyra.ico dist/veyra.ico 2>/dev/null
MSYS2_ARG_CONV_EXCL='*' $F/csc.exe /nologo /target:winexe /optimize+ /platform:anycpu /out:dist\\VeyraPublisher.exe \
 /win32icon:launcher\\veyra.ico \
 /r:$F/System.Windows.Forms.dll /r:$F/System.Drawing.dll /r:$F/System.Web.Extensions.dll /r:$F/System.Core.dll \
 tools\\publisher\\VeyraPublisher.cs tools\\publisher\\Gui.cs
