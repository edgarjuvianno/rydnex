#!/usr/bin/env bash
# Fetch Valhalla 3.9.3 source and ONLY the runtime submodules required by nav-engine.
set -euo pipefail
ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
VALHALLA_DIR="$ROOT_DIR/nav-engine/src/main/cpp/valhalla-src"

if [ ! -f "$VALHALLA_DIR/CMakeLists.txt" ]; then
  rm -rf "$VALHALLA_DIR"
  git clone --depth 1 --branch 3.9.3 https://github.com/valhalla/valhalla "$VALHALLA_DIR"
  git -C "$VALHALLA_DIR" submodule update --init --depth 1 \
    third_party/cpp-statsd-client \
    third_party/cxxopts \
    third_party/date \
    third_party/dirent \
    third_party/flatbush \
    third_party/just_gtfs \
    third_party/microtar \
    third_party/protozero \
    third_party/rapidjson \
    third_party/tz \
    third_party/unordered_dense \
    third_party/vtzero
fi
