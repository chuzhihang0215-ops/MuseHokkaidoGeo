#!/usr/bin/env bash
# 本地构建（无需 Android SDK / Gradle）：aapt2 + javac + d8 + zipalign + apksigner
# 用法：./local-build.sh [versionName] [versionCode]
set -euo pipefail

VNAME="${1:-1.0.0}"
VCODE="${2:-1}"
ROOT="$(cd "$(dirname "$0")" && pwd)"
BUILD="$ROOT/build-local"
ANDROID_JAR="${ANDROID_JAR:-/tmp/android.jar}"
XPOSED_JAR="$ROOT/app/libs/xposed-api-82.jar"
R8_JAR="${R8_JAR:-/tmp/r8.jar}"
KS="${KS:-/tmp/musehokkaido.jks}"
# 签名口令：优先用环境变量 KS_PASS；否则读 keystore 旁边的 .pass 文件；
# 都没有就随机生成一个并写进该文件（下次构建复用，不会因为口令变了解不开旧 keystore）。
KS_PASS_FILE="${KS}.pass"
if [ -z "${KS_PASS:-}" ]; then
  if [ -f "$KS_PASS_FILE" ]; then
    KS_PASS="$(cat "$KS_PASS_FILE")"
  elif [ -f "$KS" ]; then
    # 有 keystore 但口令丢了：无法签名，明确报错而不是默默失败
    echo "错误：$KS 已存在但找不到口令文件 $KS_PASS_FILE" >&2
    echo "      请设置 KS_PASS 环境变量，或删除该 keystore 重新生成。" >&2
    exit 1
  else
    KS_PASS="$(head -c 18 /dev/urandom | base64 | tr -dc "A-Za-z0-9" | head -c 20)"
    printf '%s' "$KS_PASS" > "$KS_PASS_FILE"
    chmod 600 "$KS_PASS_FILE"
  fi
fi
PKG="com.chuzhihang.musehokkaido"

rm -rf "$BUILD"
mkdir -p "$BUILD/res" "$BUILD/classes" "$BUILD/dex" "$BUILD/gen"

echo "[1/6] 编译资源"
aapt2 compile --dir "$ROOT/app/src/main/res" -o "$BUILD/res.zip"

echo "[2/6] 补 package 属性（AGP 下由 namespace 提供）"
sed "s#<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">#<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"$PKG\">#" \
  "$ROOT/app/src/main/AndroidManifest.xml" > "$BUILD/AndroidManifest.xml"

echo "[3/6] 链接资源"
aapt2 link -o "$BUILD/base.apk" -I "$ANDROID_JAR" \
  --manifest "$BUILD/AndroidManifest.xml" \
  -A "$ROOT/app/src/main/assets" \
  "$BUILD/res.zip" \
  --java "$BUILD/gen" \
  --min-sdk-version 29 --target-sdk-version 34 \
  --version-code "$VCODE" --version-name "$VNAME"

echo "[4/6] 编译 Java"
javac -nowarn -encoding UTF-8 -source 17 -target 17 \
  -cp "$ANDROID_JAR:$XPOSED_JAR" \
  -d "$BUILD/classes" \
  $(find "$ROOT/app/src/main/java" -name '*.java')

echo "[5/6] 生成 dex"
java -cp "$R8_JAR" com.android.tools.r8.D8 \
  --min-api 29 --lib "$ANDROID_JAR" --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name '*.class')

echo "[6/6] 打包 + 对齐 + 签名"
cp "$BUILD/base.apk" "$BUILD/unsigned.apk"
zip -q -j "$BUILD/unsigned.apk" "$BUILD/dex/classes.dex"
zipalign -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

# 每次构建随机一个签名口令（仅本地自用，不用于正式发布）。
# 想固定口令就自己设环境变量 KS_PASS。
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias musehokkaido -keyalg RSA -keysize 2048 \
    -validity 10950 -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=Muse Hokkaido Geo" >/dev/null 2>&1
fi
apksigner sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "$ROOT/MuseHokkaidoGeo-v$VNAME.apk" "$BUILD/aligned.apk"
apksigner verify --print-certs "$ROOT/MuseHokkaidoGeo-v$VNAME.apk" | head -2

echo "完成：$ROOT/MuseHokkaidoGeo-v$VNAME.apk"
