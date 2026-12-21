#!/usr/bin/env bash
# Builds build/quicknote.apk with the Android SDK tools only (no Gradle).
# Usage: ./build.sh <versionCode> <versionName>
set -euo pipefail
cd "$(dirname "$0")"
CODE=${1:?versionCode}; NAME=${2:?versionName}
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}
BT=$SDK/build-tools/36.0.0
JAR=$SDK/platforms/android-36/android.jar
# Updates install only if every build is signed with this same key. Never commit it.
KEY=${QUICKNOTE_KEYSTORE:-$HOME/.android/quicknote.keystore}
PASS=$KEY.pass

rm -rf build; mkdir -p build/classes build/dex
if [ ! -f "$KEY" ]; then
  mkdir -p "$(dirname "$KEY")"
  (umask 077; openssl rand -hex 24 > "$PASS"
   keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -storepass:file "$PASS" \
     -alias quicknote -keyalg RSA -keysize 3072 -validity 10000 -dname CN=QuickNote)
fi

mkdir build/test
javac --release 11 -d build/test app/src/com/quicknote/app/{Action,Trigger,History,StrokeRecognizer,StepDrag,ImportanceDrag,TagSearch,NoteFile,WeightedPicker}.java $(find test -name '*.java')
java -cp build/test com.quicknote.app.StrokeRecognizerTest
java -cp build/test com.quicknote.app.LogicTest

# Every font offered in settings must have its file and licence.
for f in $(sed -nE 's/^    [A-Z_]+\("[^"]+", "([a-z_]+)", .*/\1/p' app/src/com/quicknote/app/AppFont.java); do
  [ -s "app/assets/fonts/$f.ttf" ] && [ -s "app/assets/fonts/licenses/$f-OFL.txt" ] || { echo "missing font $f"; exit 1; }
done

"$BT/aapt2" compile --dir app/res -o build/res.zip
"$BT/aapt2" link build/res.zip -I "$JAR" -A app/assets -0 .ttf --manifest app/AndroidManifest.xml \
  --min-sdk-version 30 --target-sdk-version 36 \
  --version-code "$CODE" --version-name "$NAME" -o build/unaligned.apk
javac -Xlint:all,-options --release 11 -cp "$JAR" -d build/classes $(find app/src -name '*.java')
"$BT/d8" --release --min-api 30 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q ../unaligned.apk classes.dex)
"$BT/zipalign" -f 4 build/unaligned.apk build/quicknote.apk
"$BT/apksigner" sign --ks "$KEY" --ks-pass "file:$PASS" build/quicknote.apk
"$BT/apksigner" verify --verbose build/quicknote.apk | grep -E '^Verif|true'
ls -l build/quicknote.apk
