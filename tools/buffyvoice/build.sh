#!/bin/bash
# Builds Buffy Voice -> dist/Buffy.exe (C# WinForms, needs no extra packages).
set -e
cd "$(dirname "$0")/../.."
F="C:/Windows/Microsoft.NET/Framework64/v4.0.30319"
MSYS2_ARG_CONV_EXCL='*' "$F/csc.exe" /nologo /target:winexe /optimize+ /platform:anycpu /out:dist\\Buffy.exe \
  /r:"$F/WPF/System.Speech.dll" /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Core.dll \
  'tools\buffyvoice\BuffyVoice.cs'
ls -la --time-style=+%H:%M dist/Buffy.exe
