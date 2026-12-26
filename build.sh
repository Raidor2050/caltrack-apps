#!/usr/bin/env bash
# Builds build/CalTrack.apk using only the Android framework (no AndroidX):
#   aapt2 (resources) -> javac (R) + kotlinc (app code) -> dx (dex) -> zipalign -> apksigner
# Tools: JDK 17+, aapt2, dx (Debian: dalvik-exchange), zipalign, apksigner,
#        an android.jar for API 34, and the Kotlin 2.0 compiler jars (KOTLIN_LIBS dir).
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_JAR="${ANDROID_JAR:-/opt/android-sdk/platforms/android-34/android.jar}"
KOTLIN_LIBS="${KOTLIN_LIBS:-/opt/kotlinc-libs}"
AAPT2="${AAPT2:-aapt2}"; DX="${DX:-dalvik-exchange}"
STDLIB="$KOTLIN_LIBS/kotlin-stdlib-2.0.21.jar"
# One APK per person: ./build.sh raiyan | ./build.sh afra | ./build.sh (both)
# Sync key (both apps must share it, or they can't read each other's data). Source, in order:
#   SYNC_KEY_FILE=path/to/sync-key.txt   (file content)
#   CALTRACK_SYNC_KEY=...                (e.g. a GitHub Actions secret)
#   else a random key for this build only (both flavors of one ./build.sh run share it).
# The key is never printed.
if [ -z "${SYNC_KEY_FILE:-}" ] && [ -z "${CALTRACK_SYNC_KEY:-}" ]; then
  CALTRACK_SYNC_KEY="$(openssl rand -base64 32 2>/dev/null || head -c 32 /dev/urandom | base64)"
  export CALTRACK_SYNC_KEY
  echo "WARNING: no SYNC_KEY_FILE or CALTRACK_SYNC_KEY set: using a random sync key. These APKs sync only with each other, not with release builds." >&2
fi
# Update key: unlocks the encrypted APKs the in-app updater downloads. Same sources/rules as the sync key:
#   UPDATE_KEY_FILE=path/to/update-key.txt, or CALTRACK_UPDATE_KEY=..., else random for this build only.
if [ -z "${UPDATE_KEY_FILE:-}" ] && [ -z "${CALTRACK_UPDATE_KEY:-}" ]; then
  CALTRACK_UPDATE_KEY="$(openssl rand -base64 32 2>/dev/null || head -c 32 /dev/urandom | base64)"
  export CALTRACK_UPDATE_KEY
  echo "WARNING: no UPDATE_KEY_FILE or CALTRACK_UPDATE_KEY set: using a random update key. These APKs can't unlock release updates." >&2
fi
if [ $# -eq 0 ]; then "$0" raiyan; "$0" afra; exit 0; fi
ME="$1"; case "$ME" in raiyan) PARTNER=afra; NAME=Raiyan ;; afra) PARTNER=raiyan; NAME=Afra ;; *) echo "usage: $0 [raiyan|afra]"; exit 1 ;; esac
APP_ID="com.raiyan.caltrack.$ME"
BD="${BUILD_DIR:-build}"; OUT=$BD/$ME; rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dexin" "$OUT/src"
sed -e "s/@APP_LABEL@/CalTrack $NAME/g" -e "s/@APP_ID@/$APP_ID/g" -e "s/@ICON@/ic_launcher_$ME/g" app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
# Optional version override, e.g. VERSION_CODE=6 VERSION_NAME=1.3.1 ./build.sh (test updates)
[ -n "${VERSION_CODE:-}" ] && sed -i -E "s/android:versionCode=\"[0-9]+\"/android:versionCode=\"$VERSION_CODE\"/" "$OUT/AndroidManifest.xml"
[ -n "${VERSION_NAME:-}" ] && sed -i -E "s/android:versionName=\"[^\"]*\"/android:versionName=\"$VERSION_NAME\"/" "$OUT/AndroidManifest.xml"
cat > "$OUT/src/Flavor.kt" <<KT
package com.raiyan.caltrack
object Flavor { const val ME = "$ME"; const val PARTNER = "$PARTNER" }
KT
if [ -n "${SYNC_KEY_FILE:-}" ]; then
  [ -r "$SYNC_KEY_FILE" ] || { echo "SYNC_KEY_FILE is not readable" >&2; exit 1; }
  SK="$(tr -d ' \t\r\n' < "$SYNC_KEY_FILE")"
else
  SK="$(printf %s "$CALTRACK_SYNC_KEY" | tr -d ' \t\r\n')"
fi
[ -n "$SK" ] || { echo "The sync key is empty" >&2; exit 1; }
# Only base64-ish characters go into Kotlin source; anything else is base64-encoded first.
if ! printf %s "$SK" | grep -Eq '^[A-Za-z0-9+/=_-]+$'; then SK="$(printf %s "$SK" | base64 -w0)"; fi
if [ -n "${UPDATE_KEY_FILE:-}" ]; then
  [ -r "$UPDATE_KEY_FILE" ] || { echo "UPDATE_KEY_FILE is not readable" >&2; exit 1; }
  UK="$(tr -d ' \t\r\n' < "$UPDATE_KEY_FILE")"
else
  UK="$(printf %s "$CALTRACK_UPDATE_KEY" | tr -d ' \t\r\n')"
fi
printf %s "$UK" | grep -Eq '^[A-Za-z0-9+/=]{40,}$' || { echo "The update key must be base64 of 32 bytes" >&2; exit 1; }
( umask 077; printf 'package com.raiyan.caltrack\nobject BuildSecrets { const val SYNC_KEY = "%s"; const val UPDATE_KEY = "%s" }\n' "$SK" "$UK" > "$OUT/src/BuildSecrets.kt" )
unset SK UK

echo "== resources"
"$AAPT2" compile --dir app/src/main/res -o "$OUT/res.zip" 2>&1 | grep -v '^warn' || true
"$AAPT2" link -I "$ANDROID_JAR" --manifest "$OUT/AndroidManifest.xml" --rename-manifest-package "$APP_ID" --java "$OUT/gen" \
   --min-sdk-version 26 --target-sdk-version 34 -A app/src/main/assets -o "$OUT/base.apk" "$OUT/res.zip" 2>&1 | grep -v '^warn' || true
[ -f "$OUT/base.apk" ]

echo "== R + kotlin"
javac -nowarn --release 8 -cp "$ANDROID_JAR" -d "$OUT/classes" $(find "$OUT/gen" -name '*.java') 2>&1 | grep -v -e JAVA_TOOL -e 'warning:' || true
CP=$(ls "$KOTLIN_LIBS"/*.jar | tr '\n' ':')
TFL="$(ls app/libs/tflite/*.jar | tr '\n' ':')"
java -Xmx3g -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-reflect -no-stdlib -nowarn \
   -jvm-target 1.8 -Xlambdas=class -Xsam-conversions=class -Xstring-concat=inline \
   -Xno-param-assertions -Xno-call-assertions -Xno-receiver-assertions \
   -cp "$ANDROID_JAR:$STDLIB:$TFL$OUT/classes" -d "$OUT/classes" "$OUT/src/Flavor.kt" "$OUT/src/BuildSecrets.kt" $(find app/src/main/kotlin -name '*.kt' ! -name Flavor.kt ! -name BuildSecrets.kt) 2>&1 | grep -v JAVA_TOOL || true
[ -n "$(find "$OUT/classes" -name 'MainActivity.class')" ]

echo "== dex"
(cd "$OUT/classes" && jar cf ../dexin/app.jar .)
cp "$STDLIB" "$OUT/dexin/stdlib.jar"; zip -q -d "$OUT/dexin/stdlib.jar" 'META-INF/versions/*' 'module-info.class' >/dev/null 2>&1 || true
"$DX" --dex --min-sdk-version=26 --output="$OUT/classes.dex" "$OUT/dexin/app.jar" "$OUT/dexin/stdlib.jar" app/libs/tflite/*.jar 2>&1 | grep -v JAVA_TOOL || true

echo "== package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"; (cd "$OUT" && zip -q unsigned.apk classes.dex)
# TensorFlow Lite native code for on-device food recognition (ARM phones only)
rm -rf "$OUT/native" && mkdir -p "$OUT/native/lib" && cp -r app/libs/tflite/jni/* "$OUT/native/lib/" && (cd "$OUT/native" && zip -q -r ../unsigned.apk lib)
zipalign -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ -n "${RELEASE_KEYSTORE:-}" ] && [ -f "$RELEASE_KEYSTORE" ]; then
  # Release signing: RELEASE_KEYSTORE=path/to.jks RELEASE_PASS_FILE=path/to/password.txt ./build.sh
  export CT_PASS="$(cat "$RELEASE_PASS_FILE")"
  apksigner sign --ks "$RELEASE_KEYSTORE" --ks-pass env:CT_PASS --key-pass env:CT_PASS --ks-key-alias caltrack \
    --out "$BD/CalTrack-$NAME.apk" "$OUT/aligned.apk"
else
  KS="${KEYSTORE:-$HOME/.caltrack-debug.keystore}"
  [ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias caltrack \
     -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=CalTrack Debug" >/dev/null 2>&1
  apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias caltrack --out "$BD/CalTrack-$NAME.apk" "$OUT/aligned.apk"
fi
apksigner verify "$BD/CalTrack-$NAME.apk" && ls -la "$BD/CalTrack-$NAME.apk"
