#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
app=${1:?Studio or Home or overlay name}
src="$PWD/src/$app"
obj="$PWD/work/build-$app"
out="$PWD/work/vOS$app.apk"
bt="${VOS_BUILD_TOOLS:-$PWD/.build/android-15}"
jarfile="${VOS_PLATFORM:-$PWD/.build/android-35/android.jar}"
test -f "$jarfile" || jarfile="$PWD/.build/android-15/android.jar"
test -f "$jarfile"
if [ "$app" = Studio ]; then
    jarfile="${VOS_SYSTEM_PLATFORM:-$PWD/.build/android-system-35/android.jar}"
    test -s "$jarfile" || { echo "Studio requires the Android system SDK. See BUILD.md." >&2; exit 1; }
fi
if ! test -s .keys/apps.pk8; then bash tools/keys.sh; fi
mkdir -p "$obj"
rm -rf "$obj/classes" "$obj/gen" "$obj/classes.dex"
mkdir "$obj/classes" "$obj/gen"
resources=()
if test -d "$src/java"; then resources+=(-A "$PWD/src/Common/assets"); fi
if [ "$app" = Studio ]; then
 mkdir -p "$obj/assets"
 cp themes/*.vts "$obj/assets/"
 resources+=(-A "$obj/assets")
fi
if [ -d "$src/res" ] && [ -n "$(find "$src/res" -type f -print -quit)" ]; then
 "$bt/aapt2" compile --dir "$src/res" -o "$obj/res.zip"
 resources+=("$obj/res.zip")
fi
"$bt/aapt2" link -I "$jarfile" --manifest "$src/AndroidManifest.xml" --min-sdk-version 33 --target-sdk-version 35 --version-code 100 --version-name "1.0" --java "$obj/gen" -o "$obj/raw.apk" "${resources[@]}"
if test -d "$src/java"; then
 javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$jarfile" -classpath "$bt/core-lambda-stubs.jar" -d "$obj/classes" $(find "$src/java" "$obj/gen" "$PWD/src/Common/java" -name "*.java")
 "$bt/d8" --min-api 33 --lib "$jarfile" --output "$obj" $(find "$obj/classes" -name '*.class')
 (cd "$obj"; python -c 'import zipfile;zipfile.ZipFile("raw.apk","a").write("classes.dex")')
fi
"$bt/zipalign" -f -P 16 4 "$obj/raw.apk" "$obj/aligned.apk"
"$bt/apksigner" sign --key .keys/apps.pk8 --cert .keys/apps.x509.pem --v4-signing-enabled false --out "$out" "$obj/aligned.apk"
"$bt/apksigner" verify --verbose "$out" | head -6
ls -lh "$out"
