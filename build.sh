#!/bin/bash
# Offline build for SchedSwitch (Android SDK platform + build-tools + JDK)
set -e
BASE="$(cd "$(dirname "$0")" && pwd)"
cd "$BASE"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  for c in "$HOME/Android/Sdk" "$HOME/AppData/Local/Android/Sdk" "/c/Users/$USER/AppData/Local/Android/Sdk"; do
    [ -d "$c/platforms" ] && SDK="$c" && break
  done
fi
[ -n "$SDK" ] || { echo "Set ANDROID_HOME or ANDROID_SDK_ROOT"; exit 1; }

PLATFORM=$(ls -d "$SDK"/platforms/android-* 2>/dev/null | sort -V | tail -1)
BUILDTOOLS=$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1)
[ -n "$PLATFORM" ] && [ -n "$BUILDTOOLS" ] || { echo "Need Android platform and build-tools"; exit 1; }
ANDROID_JAR="$PLATFORM/android.jar"
BT="$BUILDTOOLS"
BT_WIN=$(cygpath -w "$BT" 2>/dev/null || echo "$BT")
ANDROID_JAR_WIN=$(cygpath -w "$ANDROID_JAR" 2>/dev/null || echo "$ANDROID_JAR")

JAVAC="${JAVA_HOME:+${JAVA_HOME}/bin/}javac"
KEYTOOL="${JAVA_HOME:+${JAVA_HOME}/bin/}keytool"
JAVA="${JAVA_HOME:+${JAVA_HOME}/bin/}java"
command -v "$JAVAC" >/dev/null 2>&1 || JAVAC=javac
command -v "$KEYTOOL" >/dev/null 2>&1 || KEYTOOL=keytool
command -v "$JAVA" >/dev/null 2>&1 || JAVA=java
D8_CP="$R8_JAR"
if [ -z "$D8_CP" ] && [ -n "$ANDROID_STUDIO" ] && [ -f "$ANDROID_STUDIO/plugins/android/lib/r8.jar" ]; then
  D8_CP="$ANDROID_STUDIO/plugins/android/lib/r8.jar"
fi
if [ -z "$D8_CP" ]; then
  D8_CP="$BT/lib/d8.jar"
  [ -f "$D8_CP" ] || D8_CP="$BT/../framework/d8.jar"
fi

AAR_API=libs/shizuku-api-13.1.5.aar
AAR_PROV=libs/shizuku-provider-13.1.5.aar
[ -f "$AAR_API" ] && [ -f "$AAR_PROV" ] || { echo "Missing Shizuku AARs in libs/"; exit 1; }

rm -rf build/gen build/classes build/dex build/res.zip build/app-unsigned.apk build/app-aligned.apk build/app.apk build/aar_api build/aar_prov build/aar_aidl build/aar_shared
mkdir -p build/gen build/classes build/dex build/aar_api build/aar_prov build/aar_aidl build/aar_shared
unzip -o -q "$AAR_API" classes.jar -d build/aar_api
unzip -o -q "$AAR_PROV" classes.jar -d build/aar_prov
unzip -o -q libs/shizuku-aidl-13.1.5.aar classes.jar -d build/aar_aidl
unzip -o -q libs/shizuku-shared-13.1.5.aar classes.jar -d build/aar_shared
"$BT/aapt2.exe" compile --dir app/res -o build/res.zip
"$BT/aapt2.exe" link -o build/app-unsigned.apk -I "$ANDROID_JAR" --manifest app/AndroidManifest.xml --java build/gen build/res.zip --min-sdk-version 29 --target-sdk-version 29 --auto-add-overlay
"$JAVAC" -encoding UTF-8 -source 8 -target 8 -classpath "$ANDROID_JAR_WIN;build/aar_api/classes.jar;build/aar_prov/classes.jar;build/aar_aidl/classes.jar;build/aar_shared/classes.jar" -d build/classes $(find app/src build/gen -name "*.java")
"$JAVA" -cp "$D8_CP" com.android.tools.r8.D8 --release --min-api 29 --lib "$ANDROID_JAR" --output build/dex $(find build/classes -name "*.class") build/aar_api/classes.jar build/aar_prov/classes.jar build/aar_aidl/classes.jar build/aar_shared/classes.jar
python - <<'PY'
import zipfile,os
base=os.getcwd()
with zipfile.ZipFile(os.path.join(base,'build','app-unsigned.apk'),'a',zipfile.ZIP_DEFLATED) as z:
    z.write(os.path.join(base,'build','dex','classes.dex'),'classes.dex')
    z.write(os.path.join(base,'app','assets','shell_tune.sh'),'assets/shell_tune.sh')
PY
"$BT/zipalign.exe" -f -p 4 build/app-unsigned.apk build/app-aligned.apk
# Signing: the keystore password is never stored in this script or the repo.
# - Maintainer: export SS_KS_PASS=<password of build/release.keystore> before building.
# - Contributors: with no build/release.keystore present, a local test keystore is
#   generated with a random password saved to build/release.keystore.pass (never commit).
if [ -f build/release.keystore ]; then
  if [ -z "${SS_KS_PASS:-}" ]; then
    echo "build/release.keystore exists but SS_KS_PASS is not set."
    echo "Run: export SS_KS_PASS='<keystore password>' && bash build.sh"
    exit 1
  fi
else
  if [ -z "${SS_KS_PASS:-}" ]; then
    SS_KS_PASS=$(python -c "import secrets;print(secrets.token_urlsafe(24))")
    export SS_KS_PASS
    echo "$SS_KS_PASS" > build/release.keystore.pass
    echo "No release.keystore found: generated a local test keystore; password saved to build/release.keystore.pass (do not commit)."
  else
    export SS_KS_PASS
  fi
  "$KEYTOOL" -genkeypair -keystore build/release.keystore -alias release -keyalg RSA -keysize 2048 -validity 10000 -storepass:env SS_KS_PASS -keypass:env SS_KS_PASS -dname "CN=SchedSwitch,O=OpenSource,C=CN"
fi
"$JAVA" -cp "$BT/lib/apksigner.jar" com.android.apksigner.ApkSignerTool sign --ks build/release.keystore --ks-pass env:SS_KS_PASS --key-pass env:SS_KS_PASS --ks-key-alias release --min-sdk-version 21 --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --out build/app.apk build/app-aligned.apk
ls -la build/app.apk
