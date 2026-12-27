#!/bin/bash
# Builds a signed APK with Ubuntu's own packages: aapt, dalvik-exchange, zipalign, apksigner, libandroid-23-java, a JDK.
# usage: android/build.sh app|apps
set -euo pipefail; cd "$(dirname "$0")/.."; M=$1; S=android/$M; O=/tmp/dabba-$M; J=/usr/lib/android-sdk/platforms/android-23/android.jar; KEY=${KEY:-android/dabba.p12}; export KS_PASS=${KS_PASS:-dabba-local}
rm -rf $O; mkdir -p $O/cls $O/gen
[ -f $KEY ] || keytool -genkeypair -keystore $KEY -storetype PKCS12 -storepass "$KS_PASS" -alias dabba -keyalg RSA -keysize 3072 -validity 12000 -dname CN=Dabba 2>/dev/null
A=(); if [ $M = app ]; then ./build-core.sh; mkdir -p $O/assets; cp -r core $O/assets/core; A=(-A $O/assets); fi
aapt package ${DEBUG:+--debug-mode} -f -M $S/AndroidManifest.xml -S $S/res "${A[@]}" -I $J -J $O/gen -0 zst -0 woff2 -F $O/raw.apk
javac -nowarn -Xlint:-options --release 8 -encoding UTF-8 -cp $J -d $O/cls $(find $S/java $O/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=28 --output=$O/classes.dex $O/cls
(cd $O && zip -q raw.apk classes.dex); zipalign -f -p 4 $O/raw.apk $O/al.apk
mkdir -p out; N=$([ $M = app ] && echo Dabba || echo Dabba-Apps)
apksigner sign --ks $KEY --ks-pass env:KS_PASS --min-sdk-version 28 --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false --out out/$N.apk $O/al.apk 2>&1 | grep -v JAVA_TOOL || true
apksigner verify --min-sdk-version 28 out/$N.apk && ls -la out/$N.apk
