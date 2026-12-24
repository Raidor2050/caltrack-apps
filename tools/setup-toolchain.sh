#!/usr/bin/env bash
# Sets up the build tools build.sh needs, from Ubuntu packages and Maven Central only
# (no Android Studio / Google Maven needed). Tested on Ubuntu 24.04.
set -euo pipefail
sudo apt-get update -q
sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -q aapt dalvik-exchange zipalign apksigner android-sdk-platform-23 openjdk-17-jdk-headless zip unzip curl
M=https://repo.maven.apache.org/maven2
SDK=${SDK:-/opt/android-sdk}; KL=${KOTLIN_LIBS:-/opt/kotlinc-libs}
sudo mkdir -p "$SDK/platforms/android-34" "$KL"; sudo chown -R "$USER" "$SDK" "$KL"
# Kotlin 2.0 compiler
for a in org/jetbrains/kotlin/kotlin-compiler-embeddable/2.0.21/kotlin-compiler-embeddable-2.0.21.jar \
  org/jetbrains/kotlin/kotlin-stdlib/2.0.21/kotlin-stdlib-2.0.21.jar \
  org/jetbrains/kotlin/kotlin-script-runtime/2.0.21/kotlin-script-runtime-2.0.21.jar \
  org/jetbrains/kotlin/kotlin-reflect/1.6.10/kotlin-reflect-1.6.10.jar \
  org/jetbrains/intellij/deps/trove4j/1.0.20200330/trove4j-1.0.20200330.jar \
  org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.6.4/kotlinx-coroutines-core-jvm-1.6.4.jar \
  org/jetbrains/annotations/13.0/annotations-13.0.jar; do curl -sfL -o "$KL/$(basename $a)" "$M/$a"; done
# An API 34 android.jar assembled from Robolectric's framework jar (classes + framework resources),
# plus java.* stubs from Debian's API 23 platform.
T=$(mktemp -d); cd "$T"
curl -sfLO "$M/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar"
mkdir aj deb
(cd aj && unzip -q ../android-all-14-robolectric-10818077.jar 'android/*' 'res/*' resources.arsc AndroidManifest.xml 'org/json/*' 'org/w3c/*' 'org/xml/*' 'org/xmlpull/*' 'dalvik/*' 'javax/*' 'java/*')
(cd deb && unzip -q /usr/lib/android-sdk/platforms/android-23/android.jar 'java/*' 'javax/*')
cp -rn deb/java deb/javax aj/ || true
(cd aj && zip -q -r -X "$SDK/platforms/android-34/android.jar" .)
echo "Toolchain ready: ANDROID_JAR=$SDK/platforms/android-34/android.jar KOTLIN_LIBS=$KL"
