#!/usr/bin/env bash
# 重新编译 module/notify.dex（常驻通知那个 Java 小工具）
#
# 需要 JDK 和 Android SDK：
#   JAVA_HOME          JDK 根目录（javac 由它提供）
#   ANDROID_SDK        SDK 根目录，默认取 ANDROID_HOME / LOCALAPPDATA/Android/Sdk
# 产物直接覆盖 module/notify.dex，提交进仓库，CI 不编译它。
set -euo pipefail
HERE=$(cd "$(dirname "$0")/.." && pwd)

: "${JAVA_HOME:?设置 JAVA_HOME 指向 JDK}"
SDK="${ANDROID_SDK:-${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}}"
[ -d "$SDK" ] || { echo "找不到 Android SDK：$SDK"; exit 1; }

PLATFORM=$(ls -1 "$SDK/platforms" | sort -V | tail -n1)
BT=$(ls -1 "$SDK/build-tools" | sort -V | tail -n1)
JAR="$SDK/platforms/$PLATFORM/android.jar"
D8="$SDK/build-tools/$BT/d8"
[ -f "$JAR" ] || { echo "缺少 $JAR"; exit 1; }
[ -x "$D8" ] || D8="$D8.bat"

OUT="$HERE/tools/notify/build"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex"

"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -nowarn \
    -bootclasspath "$JAR" -d "$OUT/classes" "$HERE/tools/notify/o2p/Notify.java"

"$D8" --min-api 29 --lib "$JAR" --output "$OUT/dex" "$OUT/classes/o2p/Notify.class"

cp "$OUT/dex/classes.dex" "$HERE/module/notify.dex"
echo "生成 module/notify.dex（$(wc -c < "$HERE/module/notify.dex") 字节）"
