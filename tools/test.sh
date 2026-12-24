#!/usr/bin/env bash
# JVM unit tests for the app's engine (no emulator, no Gradle).
# Compiles app/src/main/kotlin/{engine,data} + generated Flavor/BuildSecrets + app/src/test/kotlin with kotlinc
# against the API-34 android.jar (built from Robolectric's android-all, so org.json, android.util.Base64 etc. are
# real implementations) and runs them with JUnit 4.   Usage: tools/test.sh [raiyan|afra]   (default raiyan)
set -euo pipefail
cd "$(dirname "$0")/.."
ME="${1:-raiyan}"; case "$ME" in raiyan) PARTNER=afra ;; afra) PARTNER=raiyan ;; *) echo "usage: $0 [raiyan|afra]"; exit 1 ;; esac
ANDROID_JAR="${ANDROID_JAR:-/opt/android-sdk/platforms/android-34/android.jar}"
KOTLIN_LIBS="${KOTLIN_LIBS:-/opt/kotlinc-libs}"
STDLIB="$KOTLIN_LIBS/kotlin-stdlib-2.0.21.jar"
TB="${TEST_BUILD_DIR:-build/test-$ME}"; rm -rf "$TB"; mkdir -p "$TB/src" "$TB/classes"
LIB="${TEST_LIBS:-$HOME/.cache/caltrack-test-libs}"; mkdir -p "$LIB"
M=https://repo1.maven.org/maven2; M2=https://repo.maven.apache.org/maven2
for a in junit/junit/4.13.2/junit-4.13.2.jar org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar; do
  f="$LIB/$(basename $a)"
  [ -s "$f" ] || for i in 1 2 3 4; do curl -sfL -o "$f" "$M/$a" || curl -sfL -o "$f" "$M2/$a" && break; sleep $((i * 2)); done
  [ -s "$f" ] || { echo "could not download $a"; exit 1; }
done

# Generated sources, as build.sh makes them. BuildSecrets gets a fixed test key unless build.sh generated one.
cat > "$TB/src/Flavor.kt" <<KT
package com.raiyan.caltrack
object Flavor { const val ME = "$ME"; const val PARTNER = "$PARTNER" }
KT
if grep -rqs "BuildSecrets" app/src/main/kotlin; then
  if [ -n "${BUILD_SECRETS_KT:-}" ] && [ -f "$BUILD_SECRETS_KT" ]; then cp "$BUILD_SECRETS_KT" "$TB/src/BuildSecrets.kt"
  else cat > "$TB/src/BuildSecrets.kt" <<'KT'
package com.raiyan.caltrack
object BuildSecrets { const val SYNC_KEY = "dGVzdC1rZXktdGVzdC1rZXktdGVzdC1rZXktdGVzdC0="; const val UPDATE_KEY = "dXBkYXRlLWtleS11cGRhdGUta2V5LXVwZGF0ZS1rZXk=" }
KT
  fi
fi

# R class (engine code may reference R.drawable.*), generated the same way build.sh does it
AAPT2="${AAPT2:-aapt2}"; mkdir -p "$TB/gen" "$TB/rclasses"
sed -e "s/@APP_LABEL@/CalTrack/g" -e "s/@APP_ID@/com.raiyan.caltrack.$ME/g" -e "s/@ICON@/ic_launcher_$ME/g" app/src/main/AndroidManifest.xml > "$TB/AndroidManifest.xml"
"$AAPT2" compile --dir app/src/main/res -o "$TB/res.zip" 2>&1 | grep -v '^warn' || true
"$AAPT2" link -I "$ANDROID_JAR" --manifest "$TB/AndroidManifest.xml" --rename-manifest-package "com.raiyan.caltrack.$ME" --java "$TB/gen" \
   --min-sdk-version 26 --target-sdk-version 34 -o "$TB/base.apk" "$TB/res.zip" 2>&1 | grep -v '^warn' || true
javac -nowarn --release 8 -cp "$ANDROID_JAR" -d "$TB/rclasses" $(find "$TB/gen" -name '*.java') 2>&1 | grep -v -e JAVA_TOOL -e 'warning:' || true
SRCS=$(find app/src/main/kotlin/com/raiyan/caltrack/engine app/src/main/kotlin/com/raiyan/caltrack/data -name '*.kt')
TESTS=$(find app/src/test/kotlin -name '*.kt')
CP=$(ls "$KOTLIN_LIBS"/*.jar | tr '\n' ':')
echo "== compile (engine + data + tests, flavor $ME)"
java -Xmx3g -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-reflect -no-stdlib -nowarn -jvm-target 1.8 \
  -cp "$ANDROID_JAR:$STDLIB:$TB/rclasses:$LIB/junit-4.13.2.jar:$LIB/hamcrest-core-1.3.jar" -d "$TB/classes" \
  "$TB/src/"*.kt $SRCS $TESTS 2>&1 | grep -v JAVA_TOOL_OPTIONS || true
CLASSES=$(cd "$TB/classes" && find . -path '*/test/*' -o -name '*Test.class' | grep -E 'Test\.class$' | grep -v '\$' | sed 's|^\./||; s|\.class$||; s|/|.|g' | sort)
[ -n "$CLASSES" ] || { echo "compile failed (no test classes)"; exit 1; }
echo "== run: $(echo $CLASSES | wc -w) test classes"
# The test classes go first; android.jar after the JDK so java.* comes from the JDK.
java -Duser.timezone="${TEST_TZ:-Asia/Dhaka}" -cp "$TB/classes:$TB/rclasses:$STDLIB:$LIB/junit-4.13.2.jar:$LIB/hamcrest-core-1.3.jar:$ANDROID_JAR" \
  org.junit.runner.JUnitCore $CLASSES 2>&1 | grep -v JAVA_TOOL_OPTIONS | tee "$TB/results.txt"
grep -q '^OK (' "$TB/results.txt"
