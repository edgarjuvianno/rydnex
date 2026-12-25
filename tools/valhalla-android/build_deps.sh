#!/usr/bin/env bash
# Build arm64-v8a + armeabi-v7a dependency prefix for libvalhalla (guardrail B):
#   deps/boost/            - Boost headers (>=1.71; Valhalla links Boost::boost only)
#   deps/protobuf-arm64/   - libprotobuf for Android arm64-v8a
#   deps/protobuf-armeabi-v7a/ - libprotobuf for Android armeabi-v7a
#   deps/protoc-host/      - host protoc from the SAME protobuf source (guardrail B2:
#                            protoc version must exactly match the Android libprotobuf)
set -euo pipefail
cd "$(dirname "$0")"
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
: "${ANDROID_NDK_HOME:=$SDK_ROOT/ndk/29.0.14206865}"
JOBS="${JOBS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || sysctl -n hw.ncpu 2>/dev/null || echo 4)}"
DEPS="$(pwd)/deps"
BOOST_VER=1.86.0
PROTOBUF_VER=25.4
mkdir -p "$DEPS" work
cd work

if [ ! -d "$DEPS/boost/libs/config" ]; then
  echo "== Boost $BOOST_VER headers"
  curl -sL -o boost.tar.xz "https://github.com/boostorg/boost/releases/download/boost-$BOOST_VER/boost-$BOOST_VER-cmake.tar.xz"
  tar xf boost.tar.xz
  rm -rf "$DEPS/boost"
  mv "boost-$BOOST_VER" "$DEPS/boost"
fi

# Boost 1.86 release tarball is modular (libs/<lib>/include/boost, libs/<a>/<b>/include/boost):
# flatten every module include root into ONE header root ($DEPS/boost/boost) so CMake
# FindBoost (BOOST_ROOT=$DEPS/boost) finds boost/version.hpp.
if [ ! -f "$DEPS/boost/boost/version.hpp" ]; then
  echo "== Boost header flatten"
  mkdir -p "$DEPS/boost/boost"
  for inc in "$DEPS"/boost/libs/*/include/boost "$DEPS"/boost/libs/*/*/include/boost; do
    [ -d "$inc" ] && cp -R "$inc"/. "$DEPS/boost/boost/"
  done
fi

if [ ! -d protobuf-src ]; then
  echo "== Protobuf v$PROTOBUF_VER source"
  git clone --depth 1 --branch v$PROTOBUF_VER https://github.com/protocolbuffers/protobuf protobuf-src
  git -C protobuf-src submodule update --init --depth 1 third_party/utf8_range third_party/abseil-cpp
fi

# Local patch: Abseil's generated copts leak x86 -msse4.1/-maes into arm64 builds
# (host Apple Silicon + Android clang both reject them). HW-AES random is optional.
if [ -d protobuf-src ]; then
  perl -pi -e 's/^\s*"-(msse4\.1|maes)"\s*$//' protobuf-src/third_party/abseil-cpp/absl/copts/GENERATED_AbseilCopts.cmake
fi

CMAKE="$(ls -d "$SDK_ROOT/cmake/"*/bin/cmake 2>/dev/null | sort -V | tail -1 || true)"
if [ -z "$CMAKE" ]; then
  CMAKE="$(command -v cmake)"
fi
TOOLCHAIN="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake"

if [ ! -x "$DEPS/protoc-host/bin/protoc" ]; then
  echo "== Protobuf host build (protoc)"
  "$CMAKE" -S protobuf-src -B pb-host -DCMAKE_BUILD_TYPE=Release \
    -Dprotobuf_BUILD_TESTS=OFF -Dprotobuf_BUILD_CONFORMANCE=OFF -DABSL_RANDOM_HWAES=OFF \
    -DCMAKE_INSTALL_PREFIX="$DEPS/protoc-host"
  "$CMAKE" --build pb-host -j"$JOBS"
  "$CMAKE" --install pb-host --prefix "$DEPS/protoc-host"
fi

if [ ! -f "$DEPS/protobuf-arm64/lib/libprotobuf.a" ]; then
  echo "== Protobuf Android arm64-v8a build"
  "$CMAKE" -S protobuf-src -B pb-android \
    -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-24 \
    -DCMAKE_BUILD_TYPE=Release -Dprotobuf_BUILD_TESTS=OFF -Dprotobuf_BUILD_CONFORMANCE=OFF -DABSL_RANDOM_HWAES=OFF \
    -DProtobuf_PROTOC_EXECUTABLE="$DEPS/protoc-host/bin/protoc" \
    -DCMAKE_INSTALL_PREFIX="$DEPS/protobuf-arm64"
  "$CMAKE" --build pb-android -j"$JOBS"
  "$CMAKE" --install pb-android --prefix "$DEPS/protobuf-arm64"
fi
if [ ! -f "$DEPS/protobuf-armeabi-v7a/lib/libprotobuf.a" ]; then
  echo "== Protobuf Android armeabi-v7a build (same protoc-host $PROTOBUF_VER)"
  # android-24 is the floor for -D_FILE_OFFSET_BITS=64 on 32-bit bionic (fseeko/ftello/mmap64).
  "$CMAKE" -S protobuf-src -B pb-android-v7a \
    -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN" -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-24 \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_C_FLAGS=-D_FILE_OFFSET_BITS=64 -DCMAKE_CXX_FLAGS=-D_FILE_OFFSET_BITS=64 \
    -Dprotobuf_BUILD_TESTS=OFF -Dprotobuf_BUILD_CONFORMANCE=OFF -DABSL_RANDOM_HWAES=OFF \
    -DProtobuf_PROTOC_EXECUTABLE="$DEPS/protoc-host/bin/protoc" \
    -DCMAKE_INSTALL_PREFIX="$DEPS/protobuf-armeabi-v7a"
  "$CMAKE" --build pb-android-v7a -j"$JOBS"
  "$CMAKE" --install pb-android-v7a --prefix "$DEPS/protobuf-armeabi-v7a"
fi
# Valhalla/CMake resolves protobuf::protoc from the installed Android config; point those
# cross-built (non-executable on host) binaries at the version-matched host protoc.
for prefix in "$DEPS/protobuf-arm64" "$DEPS/protobuf-armeabi-v7a"; do
  for exe in protoc protoc-$PROTOBUF_VER.0 protoc-$PROTOBUF_VER; do
    if [ -e "$prefix/bin/$exe" ] && [ ! -L "$prefix/bin/$exe" ]; then
      rm -f "$prefix/bin/$exe"
      ln -s "$DEPS/protoc-host/bin/protoc" "$prefix/bin/$exe"
    fi
  done
done
echo "deps done:"
"$DEPS/protoc-host/bin/protoc" --version
ls "$DEPS/protobuf-arm64/lib/" | head -5
ls "$DEPS/protobuf-armeabi-v7a/lib/" | head -5
ls "$DEPS/boost/boost/version.hpp"

if [ "${CLEAN_WORK:-0}" = "1" ]; then
  rm -rf "$DEPS/../work"
fi
