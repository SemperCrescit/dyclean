#!/bin/sh
# 无 Gradle 构建脚本。
# 需要的环境变量（都有默认值，按需覆盖）：
#   JAVA_HOME   JDK 17（含 javac/keytool）
#   ANDROID_JAR Android SDK 里的 platforms/android-34/android.jar
#   R8_JAR      r8.jar（内含 d8，com.android.tools.r8.D8）
#   APKSIG_JAR  com.android.tools.build:apksig 的 jar
#   AAPT        aapt 可执行文件
# 输出：out/DouyinSearchCleaner.apk
set -e

ROOT=$(cd "$(dirname "$0")" && pwd)
JAVA_HOME=${JAVA_HOME:-$(dirname "$(dirname "$(command -v javac)")")}
ANDROID_JAR=${ANDROID_JAR:-$ROOT/tool/android.jar}
R8_JAR=${R8_JAR:-$ROOT/tool/r8.jar}
APKSIG_JAR=${APKSIG_JAR:-$ROOT/tool/apksig.jar}
AAPT=${AAPT:-$ROOT/tool/aapt}
API_JAR=${API_JAR:-$ROOT/tool/api-82.jar}

KS="$ROOT/build/dyclean.keystore"
ALIAS=dyclean
PASS=dyclean
OUT="$ROOT/out"
BUILD="$ROOT/build/work"

rm -rf "$OUT" "$BUILD"
mkdir -p "$OUT" "$BUILD/gen" "$BUILD/classes" "$BUILD/tools" "$BUILD/assets"

echo "[1/6] aapt: 生成 R.java"
"$AAPT" package -f -m -J "$BUILD/gen" \
    -M "$ROOT/AndroidManifest.xml" -S "$ROOT/res" -I "$ANDROID_JAR"

echo "[2/6] javac: 模块源码"
find "$ROOT/src" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
"$JAVA_HOME/bin/javac" -nowarn -encoding UTF-8 --release 8 \
    -classpath "$ANDROID_JAR:$API_JAR" -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "[3/6] javac: 签名工具"
"$JAVA_HOME/bin/javac" -nowarn -encoding UTF-8 --release 8 \
    -classpath "$APKSIG_JAR" -d "$BUILD/tools" "$ROOT/tools/Sign.java"

echo "[4/6] d8: 生成 dex"
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
"$JAVA_HOME/bin/java" -cp "$R8_JAR" com.android.tools.r8.D8 \
    --min-api 21 --release --lib "$ANDROID_JAR" --output "$BUILD" @"$BUILD/classes.txt"

echo "[5/6] aapt: 打包 apk"
cp "$ROOT/assets/xposed_init" "$BUILD/assets/xposed_init"
"$AAPT" package -f \
    -M "$ROOT/AndroidManifest.xml" -S "$ROOT/res" -A "$BUILD/assets" \
    -I "$ANDROID_JAR" -F "$BUILD/app.apk"

python3 - "$BUILD/app.apk" "$BUILD/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
print("dex added")
PY

echo "[6/6] 签名"
if [ ! -f "$KS" ] && [ -f "$ROOT/tool/dyclean.keystore" ]; then
    mkdir -p "$ROOT/build"
    cp "$ROOT/tool/dyclean.keystore" "$KS"   # 复用固定签名，保证能覆盖安装
fi
if [ ! -f "$KS" ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storetype PKCS12 \
        -alias "$ALIAS" -keyalg RSA -keysize 2048 -validity 10950 \
        -dname "CN=DYClean, O=DIY" -storepass "$PASS" -keypass "$PASS" >/dev/null 2>&1
fi
"$JAVA_HOME/bin/java" -cp "$APKSIG_JAR:$BUILD/tools" Sign \
    "$BUILD/app.apk" "$OUT/DouyinSearchCleaner.apk" "$KS" "$ALIAS" "$PASS"

ls -l "$OUT"
