#!/usr/bin/env bash
# Build from installed official SDK tools, without Gradle. No external runtime dependencies.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:=$ANDROID_HOME/platforms/android-35/android.jar}"
: "${BUILD_TOOLS:=$ANDROID_HOME/build-tools/35.0.0}"
src=app/src/main; out="${ATLAS_OUT:-build/preview}"; mkdir -p "$out"/{classes,dex,tests,generated}
"$BUILD_TOOLS/aapt2" compile --dir "$src/res" -o "$out/resources.zip"
sed 's/<manifest /<manifest package="dev.three2four.atlas" /' "$src/AndroidManifest.xml" > "$out/AndroidManifest.xml"
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest "$out/AndroidManifest.xml" --min-sdk-version 33 --target-sdk-version 35 --version-code 6 --version-name 0.1.5 --java "$out/generated" -o "$out/base.apk" "$out/resources.zip"
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -classpath "$ANDROID_JAR" -d "$out/classes" $(find "$src/java" "$out/generated" -name '*.java')
java -m jdk.jartool/sun.tools.jar.Main cf "$out/classes.jar" -C "$out/classes" .
"$BUILD_TOOLS/d8" --min-api 33 --lib "$ANDROID_JAR" --output "$out/dex" "$out/classes.jar"
python3 - "$out" <<'PY'
import os,shutil,sys,zipfile
d=sys.argv[1]
shutil.copyfile(d+'/base.apk',d+'/unsigned.apk')
with zipfile.ZipFile(d+'/unsigned.apk','a') as z:z.write(d+'/dex/classes.dex','classes.dex',compress_type=zipfile.ZIP_DEFLATED)
PY
"$BUILD_TOOLS/zipalign" -f -p 4 "$out/unsigned.apk" "$out/aligned.apk"
# Local test signature only. Private generation on first build; never include private key in a source release.
key="${ATLAS_PREVIEW_KEY:-$out/preview-key.p12}"
if [ ! -f "$key" ]; then keytool -genkeypair -storetype PKCS12 -alias preview -keystore "$key" -storepass atlas-preview -keypass atlas-preview -keyalg RSA -keysize 3072 -validity 365 -dname "CN=Atlas Local Preview"; fi
"$BUILD_TOOLS/apksigner" sign --ks "$key" --ks-pass pass:atlas-preview --out "$out/AtlasMotion-preview.apk" "$out/aligned.apk"
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs "$out/AtlasMotion-preview.apk"
"$BUILD_TOOLS/aapt" dump permissions "$out/AtlasMotion-preview.apk"
java -m jdk.compiler/com.sun.tools.javac.Main -source 11 -target 11 -d "$out/tests" "$src/java/dev/three2four/atlas/"{MotionGate,Airports,Journeys}.java tests/GateTest.java tests/JourneysTest.java tools/ReadArchive.java tests/ArchiveTest.java
java -ea -cp "$out/tests" dev.three2four.atlas.GateTest
java -ea -cp "$out/tests" ArchiveTest
java -ea -cp "$out/tests" dev.three2four.atlas.JourneysTest "$src/res/raw/airports.bin"
