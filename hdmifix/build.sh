#!/bin/bash
# Build hdmifix.apk (Android 2.3 / API 10, v1-signed) with the plain SDK tools, no Gradle.
# Inputs besides the sources:
#   ../patch/pokemem.c     built here into a freestanding ARM binary (needs arm-none-eabi-gcc)
#   prebuilt/libtweak.so   from the installed OpenMemories-Tweak apk (provides Shell.nativeExec)
set -euo pipefail
cd "$(dirname "$0")"

SDK=${ANDROID_HOME:-$HOME/Android/Sdk}
BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
JAR=$(ls -d "$SDK"/platforms/android-*/android.jar | sort -V | tail -1)
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/apk/lib/armeabi"

arm-none-eabi-gcc -march=armv7-a -marm -Os -nostdlib -static -ffreestanding -fno-builtin -e _start \
	-Wl,--build-id=none -o ../patch/pokemem ../patch/pokemem.c

javac -nowarn --release 11 -cp "$JAR" -d "$OUT/classes" $(find src -name '*.java')
"$BT/d8" --min-api 10 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
"$BT/aapt2" link --manifest AndroidManifest.xml -I "$JAR" --min-sdk-version 10 --target-sdk-version 10 \
	-o "$OUT/base.apk"

cp "$OUT/dex/classes.dex" "$OUT/apk/"
cp prebuilt/libtweak.so "$OUT/apk/lib/armeabi/libtweak.so"
cp ../patch/pokemem "$OUT/apk/lib/armeabi/libpokemem.so"
cp otp_boot.sh "$OUT/apk/lib/armeabi/libotpboot.so"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/apk" && zip -q -r ../unsigned.apk classes.dex lib)

"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KS=debug.keystore
[ -f $KS ] || keytool -genkeypair -keystore $KS -storepass android -keypass android -alias hdmifix \
	-keyalg RSA -keysize 2048 -validity 10000 -dname "CN=hdmifix" >/dev/null 2>&1
"$BT/apksigner" sign --ks $KS --ks-pass pass:android --key-pass pass:android \
	--min-sdk-version 10 --v1-signing-enabled true --v2-signing-enabled false --v3-signing-enabled false \
	--out hdmifix.apk "$OUT/aligned.apk"
"$BT/apksigner" verify --min-sdk-version 10 -v hdmifix.apk | head -4
ls -l hdmifix.apk
