#!/bin/bash
# Packs builds/android_apk/ForgottenSands.apk without Gradle. Linux version of build_apk.sh, same steps.
#   APP_ID=com.example.app   another package name
#   APP_LABEL="Name"         the name under the icon
#   LIBMAIN=<file>           another libmain.so (default: builds/android_runtime)
#   DEBUGGABLE=1             for RenderDoc and simpleperf
#   KEYSTORE, KEYSTORE_PASS, KEY_ALIAS   signing key (default: the Android debug key of this computer)
set -euo pipefail
. "$(dirname "$0")/env.sh"
A=$SRC/android OUT=$FS_ROOT/builds/android_apk
SDL_JAVA=$FS_ROOT/tools/UnleashedRecomp/thirdparty/SDL/android-project/app/src/main/java
KEYSTORE=${KEYSTORE:-$HOME/.android/debug.keystore} KEYSTORE_PASS=${KEYSTORE_PASS:-android} KEY_ALIAS=${KEY_ALIAS:-androiddebugkey}
mkdir -p "$OUT"; cd "$OUT"
rm -rf classes dex lib res_c gen && mkdir -p classes dex lib/arm64-v8a res_c gen
rm -f base.apk unsigned.apk aligned.apk
echo "[apk] resources"
mkdir -p assets/licenses
cp "$FS_ROOT/repo/LICENSE" "$FS_ROOT/repo/recomp/THIRD_PARTY.md" assets/licenses/
sed ${APP_LABEL:+-e "s|android:label=\"Forgotten Sands Mali\"|android:label=\"$APP_LABEL\"|"} -e '' "$A/app/AndroidManifest.xml" > AndroidManifest.xml
"$BUILD_TOOLS/aapt2" compile --dir "$A/app/res" -o res_c/res.zip
"$BUILD_TOOLS/aapt2" link -o base.apk -I "$PLATFORM_JAR" --manifest AndroidManifest.xml --java gen --custom-package com.fsrecomp.forgottensands -A assets res_c/res.zip \
    --min-sdk-version 30 --target-sdk-version 34 ${DEBUGGABLE:+--debug-mode} ${APP_ID:+--rename-manifest-package "$APP_ID"} ${APP_VERSION_CODE:+--version-code "$APP_VERSION_CODE" --replace-version}
echo "[apk] java"
find "$SDL_JAVA" "$A/app/src" gen -name '*.java' > sources.txt
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:-options -cp "$PLATFORM_JAR" -d classes @sources.txt
find classes -name '*.class' > classes.txt
"$JAVA_HOME/bin/java" -cp "$BUILD_TOOLS/lib/d8.jar" com.android.tools.r8.D8 --lib "$PLATFORM_JAR" --min-api 30 --output dex @classes.txt
echo "[apk] native libraries"
L=lib/arm64-v8a
"$TC/llvm-strip" --strip-unneeded -o $L/libmain.so "${LIBMAIN:-$FS_ROOT/builds/android_runtime/libmain.so}"
"$TC/llvm-strip" --strip-unneeded -o $L/libdxcompiler.so "$FS_ROOT/builds/android_dxc/lib/libdxcompiler.so"
cp "$TC/../sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" $L/
ADRENO=$FS_ROOT/builds/android_runtime/adrenotools # custom Adreno drivers, only when the runtime was built with them
if [ -d "$ADRENO" ]; then
    find "$ADRENO" -name 'lib*hook*.so' | while read -r h; do "$TC/llvm-strip" --strip-unneeded -o "$L/$(basename "$h")" "$h"; done
fi
cp base.apk unsigned.apk
(cd dex && "$JAVA_HOME/bin/jar" uf ../unsigned.apk classes.dex)
"$JAVA_HOME/bin/jar" uf0 unsigned.apk $L/*.so # stored, not compressed: loaded straight from the APK
"$BUILD_TOOLS/zipalign" -f -p 16384 unsigned.apk aligned.apk
"$JAVA_HOME/bin/java" -jar "$BUILD_TOOLS/lib/apksigner.jar" sign --ks "$KEYSTORE" --ks-pass "pass:$KEYSTORE_PASS" --ks-key-alias "$KEY_ALIAS" --out ForgottenSands.apk aligned.apk
"$JAVA_HOME/bin/java" -jar "$BUILD_TOOLS/lib/apksigner.jar" verify ForgottenSands.apk
ls -la ForgottenSands.apk
