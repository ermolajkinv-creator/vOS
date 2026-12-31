#!/bin/bash
# Build the vOS callbacks and native clock renderer for two known Lineage 24 prebuilts.
set -euo pipefail
cd "$(dirname "$0")/../.."
d="$PWD/work/sysui"
mkdir -p "$d"/{lib,bin}
bt="${VOS_BUILD_TOOLS:-$PWD/.build/android-15}"
sdk="${VOS_TEST_SDK:-$PWD/.build/android-test-36/android.jar}"
if ! test -s "$sdk"; then
  mkdir -p "$(dirname "$sdk")"
  curl -fsSL 'https://android.googlesource.com/platform/prebuilts/sdk/+/refs/heads/android16-qpr2-release/36/test/android.jar?format=TEXT' |base64 -d > "$sdk"
fi
echo "928defda1feb591189e947e52443bdf93d321b77e50863077368c92e1e33a267  $sdk"|sha256sum -c
fetch(){
  local path="$d/lib/${2##*/}"
  test -s "$path" || curl -fsSL "$2" -o "$path"
  echo "$1  $path" |sha256sum -c
}
m=https://repo.maven.apache.org/maven2/com/google
fetch 8b547506f62f91d74b70f4beb4989b99e1ff61fc50b2525e9796ca35f0a351dc https://dl.google.com/dl/android/maven2/com/android/tools/smali/smali-dexlib2/3.0.9/smali-dexlib2-3.0.9.jar
fetch 32ac2ed709d96d278b5d2e3e5cea178fa4939939c525fb647532f013308db309 "$m/guava/guava/31.1-android/guava-31.1-android.jar"
fetch 766ad2a0783f2687962c8ad74ceecc38a28b9f72a2d085ee438b7813e928d0c7 "$m/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.jar"
fetch a171ee4c734dd2da837e4b16be9df4661afab72a41adaf31eb84dfdaf936ca26 "$m/guava/failureaccess/1.0.1/failureaccess-1.0.1.jar"
javac -cp "$d/lib/*" -d "$d/bin" tools/clock/ClockLink.java
classes=$(mktemp -d "$d/classes.XXXXXXXX")
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$sdk" -classpath "$bt/core-lambda-stubs.jar" -d "$classes" \
  tools/clock/FlexClockViewGroup.java src/SystemUI/java/org/vos/systemui/{VosKeyguardClock,ClockEditSession,ClockPlacement}.java \
  src/Common/java/org/vos/glass/{ClockFace,ClockDesign,DigitGlass,ClockFont,Looks,LockLayout,ClockTransform}.java
"$bt/d8" --min-api 34 --lib "$sdk" --output "$d" $(find "$classes" -name '*.class')
