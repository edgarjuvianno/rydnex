#!/usr/bin/env bash
# Cross-compile libvalhalla runtime for Android arm64-v8a (guardrail B recipe).
# Valhalla source is vendored at nav-engine/src/main/cpp/valhalla-src (tag 3.9.3):
#   git clone --depth 1 --branch 3.9.3 https://github.com/valhalla/valhalla \
#     nav-engine/src/main/cpp/valhalla-src
# Prerequisites:
#   * Android NDK (ANDROID_NDK_HOME) + CMake >= 3.22
#   * Host protoc IDENTICAL in version to the libprotobuf built for Android
#     (guardrail B2) - pass -DProtobuf_PROTOC_EXECUTABLE=$(command -v protoc)
#   * Boost headers + compiled subset (filesystem/system/iostreams) for arm64,
#     Protobuf + libprotobuf for arm64, lz4 optional (our .tar is uncompressed).
#     These cross libs are the remaining dependency-hell surface: build them once
#     with the NDK toolchain into $DEPS_PREFIX, then point CMake at it below.
set -euo pipefail
: "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME}"
: "${DEPS_PREFIX:?set DEPS_PREFIX to the arm64 deps prefix (boost/protobuf)}"
REPO_ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
SRC="$REPO_ROOT/nav-engine/src/main/cpp/valhalla-src"
BUILD="$REPO_ROOT/nav-engine/src/main/cpp/build-valhalla-arm64"
[ -f "$SRC/CMakeLists.txt" ] || { echo "vendored valhalla-src missing - clone tag 3.9.3 first" >&2; exit 1; }
command -v protoc >/dev/null || { echo "host protoc missing (must match Android libprotobuf version)" >&2; exit 1; }

cmake -S "$SRC" -B "$BUILD" \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-23 \
  -DCMAKE_BUILD_TYPE=Release \
  -DProtobuf_PROTOC_EXECUTABLE="$(command -v protoc)" \
  -DBoost_ROOT="$DEPS_PREFIX" -DBoost_NO_SYSTEM_PATHS=ON \
  -DProtobuf_ROOT="$DEPS_PREFIX" \
  -DENABLE_DATA_TOOLS=OFF -DENABLE_SERVICES=OFF -DENABLE_HTTP=OFF \
  -DENABLE_TOOLS=OFF -DENABLE_PYTHON_BINDINGS=OFF -DENABLE_TESTS=OFF -DENABLE_BENCHMARKS=OFF
cmake --build "$BUILD" -j"$(sysctl -n hw.ncpu 2>/dev/null || nproc)" --target tyr
echo "runtime libs built under $BUILD - wire them into nav-engine/src/main/cpp/CMakeLists.txt"
echo "then: ./gradlew :app:assembleFdroidNorootDebug (externalNativeBuild picks up valhalla_jni)"
