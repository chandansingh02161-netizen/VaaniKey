#!/usr/bin/env bash
set -euo pipefail

# Self-contained offline APK build script using Android SDK build-tools
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK_DIR="${ANDROID_HOME:-/opt/android-sdk}"
BUILD_TOOLS="${SDK_DIR}/build-tools/35.0.0"
PLATFORM_JAR="${SDK_DIR}/platforms/android-35/android.jar"

BUILD_DIR="${PROJECT_DIR}/build-cli"
GEN_DIR="${BUILD_DIR}/gen"
OBJ_DIR="${BUILD_DIR}/obj"
DEX_DIR="${BUILD_DIR}/dex"
RES_DIR="${PROJECT_DIR}/app/src/main/res"
SRC_DIR="${PROJECT_DIR}/app/src/main/java"
MANIFEST="${PROJECT_DIR}/app/src/main/AndroidManifest.xml"
KEYSTORE="${BUILD_DIR}/vaanikey-debug.keystore"
OUT_APK="${PROJECT_DIR}/VaaniKey-debug.apk"

DEPS_DIR="${PROJECT_DIR}/build-deps"
SHERPA_AAR="${DEPS_DIR}/sherpa-onnx-2.0.4.aar"
SHERPA_JAR="${DEPS_DIR}/classes.jar"
KOTLIN_JAR="${DEPS_DIR}/kotlin-stdlib.jar"

mkdir -p "${DEPS_DIR}"
if [ ! -f "${SHERPA_AAR}" ]; then
  echo "[0/6] Downloading Sherpa-ONNX Android AAR (v2.0.4)..."
  curl -fsSL -o "${SHERPA_AAR}" "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-static-link-onnxruntime-2.0.4.aar"
fi
if [ ! -f "${KOTLIN_JAR}" ]; then
  SDK_KOTLIN="$(find "${SDK_DIR}/cmdline-tools" -name 'kotlin-stdlib-*.jar' ! -name '*-common-*' ! -name '*-jdk*' 2>/dev/null | head -n 1 || true)"
  if [ -n "${SDK_KOTLIN}" ] && [ -f "${SDK_KOTLIN}" ]; then
    cp "${SDK_KOTLIN}" "${KOTLIN_JAR}"
  else
    echo "[0/6] Downloading kotlin-stdlib from GitHub..."
    curl -fsSL -o "${DEPS_DIR}/kotlin-compiler.zip" "https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip"
    unzip -ojq "${DEPS_DIR}/kotlin-compiler.zip" "kotlinc/lib/kotlin-stdlib.jar" -d "${DEPS_DIR}"
    rm -f "${DEPS_DIR}/kotlin-compiler.zip"
  fi
fi
if [ ! -f "${SHERPA_JAR}" ] || [ ! -f "${DEPS_DIR}/lib/arm64-v8a/libsherpa-onnx-jni.so" ]; then
  unzip -oq "${SHERPA_AAR}" classes.jar "jni/arm64-v8a/libsherpa-onnx-jni.so" "jni/armeabi-v7a/libsherpa-onnx-jni.so" -d "${DEPS_DIR}"
  rm -rf "${DEPS_DIR}/lib"
  mv "${DEPS_DIR}/jni" "${DEPS_DIR}/lib"
fi

rm -rf "${BUILD_DIR}"
mkdir -p "${GEN_DIR}" "${OBJ_DIR}" "${DEX_DIR}"

echo "[1/6] Compiling Android resources with aapt2..."
"${BUILD_TOOLS}/aapt2" compile --dir "${RES_DIR}" -o "${BUILD_DIR}/compiled_res.zip"

echo "[2/6] Linking resources and generating R.java..."
"${BUILD_TOOLS}/aapt2" link \
  -o "${BUILD_DIR}/unsigned.apk" \
  -I "${PLATFORM_JAR}" \
  --manifest "${MANIFEST}" \
  --java "${GEN_DIR}" \
  --min-sdk-version 24 \
  --target-sdk-version 35 \
  --version-code 23 \
  --version-name "1.9.0" \
  --auto-add-overlay \
  "${BUILD_DIR}/compiled_res.zip"

echo "[3/6] Compiling Java sources..."
find "${SRC_DIR}" "${GEN_DIR}" -name '*.java' > "${BUILD_DIR}/sources.txt"
javac \
  --release 17 \
  -encoding UTF-8 \
  -classpath "${PLATFORM_JAR}:${SHERPA_JAR}:${KOTLIN_JAR}" \
  -d "${OBJ_DIR}" \
  @"${BUILD_DIR}/sources.txt"

echo "[4/6] Converting bytecode to DEX with d8..."
find "${OBJ_DIR}" -name '*.class' > "${BUILD_DIR}/classes.txt"
"${BUILD_TOOLS}/d8" \
  --min-api 24 \
  --lib "${PLATFORM_JAR}" \
  --output "${DEX_DIR}" \
  @"${BUILD_DIR}/classes.txt" \
  "${SHERPA_JAR}" \
  "${KOTLIN_JAR}"

echo "[5/6] Adding classes.dex, native libs, and aligning APK..."
(cd "${DEX_DIR}" && zip -qj "${BUILD_DIR}/unsigned.apk" classes*.dex)
(cd "${DEPS_DIR}" && zip -qr "${BUILD_DIR}/unsigned.apk" lib)
"${BUILD_TOOLS}/zipalign" -f -p 4 "${BUILD_DIR}/unsigned.apk" "${BUILD_DIR}/aligned.apk"

echo "[6/6] Signing debug APK with apksigner..."
keytool -genkeypair \
  -keystore "${KEYSTORE}" \
  -storepass android \
  -keypass android \
  -alias androiddebugkey \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=VaaniKey,O=VaaniKey,C=IN" >/dev/null 2>&1

"${BUILD_TOOLS}/apksigner" sign \
  --ks "${KEYSTORE}" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --out "${OUT_APK}" \
  "${BUILD_DIR}/aligned.apk"

"${BUILD_TOOLS}/apksigner" verify --print-certs "${OUT_APK}" | head -n 5
ls -lh "${OUT_APK}"
echo "SUCCESS: Built ${OUT_APK}"
