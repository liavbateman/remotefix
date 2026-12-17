#!/bin/sh
# Builds RemoteFix without Gradle: aapt2 → javac → d8 → zipalign → apksigner.  Output: build/RemoteFix.apk
set -e
cd "$(dirname "$0")"
T=/d/Cluade/tivo
export JAVA_HOME="$(ls -d $T/jdk/*/ | head -1)"
J="$JAVA_HOME/bin"
BT=$T/sdk/build-tools/34.0.0
JAR=$T/sdk/platforms/android-34/android.jar
rm -rf build && mkdir -p build/gen build/obj build/dex

"$BT/aapt2.exe" compile --dir res -o build/res.zip
"$BT/aapt2.exe" link -o build/unsigned.apk -I "$JAR" --manifest AndroidManifest.xml -A assets --java build/gen \
  --min-sdk-version 24 --target-sdk-version 34 build/res.zip
"$J/javac.exe" -encoding UTF-8 -nowarn --release 11 -cp "$JAR" -d build/obj \
  $(find src build/gen -name '*.java')
"$BT/d8.bat" --lib "$JAR" --min-api 24 --release --output build/dex $(find build/obj -name '*.class')
(cd build/dex && "$BT/aapt.exe" add ../unsigned.apk classes.dex >/dev/null)
"$BT/zipalign.exe" -f 4 build/unsigned.apk build/aligned.apk

# a personal signing key, created once and kept next to the project
[ -f "$T/remotefix.keystore" ] || "$J/keytool.exe" -genkeypair -keystore "$T/remotefix.keystore" -alias remotefix \
  -keyalg RSA -keysize 2048 -validity 36500 -storepass remotefix -keypass remotefix -dname "CN=RemoteFix" >/dev/null 2>&1
"$BT/apksigner.bat" sign --ks "$T/remotefix.keystore" --ks-pass pass:remotefix --out build/RemoteFix.apk build/aligned.apk
ls -la build/RemoteFix.apk
