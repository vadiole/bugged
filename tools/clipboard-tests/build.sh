#!/bin/bash
# usage: build.sh  (writes build/probe.apk)
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
sdk=${ANDROID_HOME:-$HOME/Library/Android/sdk}
tools=$(ls -d "$sdk"/build-tools/*/ | sort -V | tail -1)
jar=$(ls -d "$sdk"/platforms/android-3[3-9]*/android.jar | sort -V | tail -1)
out=$here/build
rm -rf "$out"
mkdir -p "$out/classes"
javac -nowarn --release 11 -cp "$jar" -d "$out/classes" $(find "$here/probe/src" -name '*.java')
(cd "$out/classes" && jar cf ../classes.jar .)
"$tools/d8" --min-api 30 --output "$out" --lib "$jar" "$out/classes.jar"
"$tools/aapt2" compile --dir "$here/probe/res" -o "$out/res.zip"
"$tools/aapt2" link -I "$jar" --manifest "$here/probe/AndroidManifest.xml" -o "$out/unsigned.apk" "$out/res.zip"
(cd "$out" && zip -qj unsigned.apk classes.dex)
"$tools/zipalign" -f 4 "$out/unsigned.apk" "$out/aligned.apk"
"$tools/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --out "$out/probe.apk" "$out/aligned.apk"
echo "$out/probe.apk"
