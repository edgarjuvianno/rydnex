# valhalla-android — real `libvalhalla_jni.so` (arm64-v8a + armeabi-v7a)

1. `bash tools/valhalla-android/build_deps.sh` (once): Boost 1.86 headers flattened into `deps/boost/boost`,
   host `protoc` 25.4, Android libprotobuf for `arm64-v8a` and `armeabi-v7a` (API 24, `-D_FILE_OFFSET_BITS=64`),
   and symlinks the cross-built `protoc*` to the host protoc (CMake resolves `protobuf::protoc`).
2. Valhalla 3.9.3 source must live in `nav-engine/src/main/cpp/valhalla-src`.
3. `./gradlew :nav-engine:assembleRelease :app:assembleFdroidNorootDebug` — `nav-engine/src/main/cpp/CMakeLists.txt`
   forces `Release`, auto-resolves `deps/`, and `FATAL_ERROR`s if anything is missing (no stub `.so`).

Notes
- `minSdk` is 24: 32-bit bionic only provides `fseeko/ftello/mmap64` (needed by `_FILE_OFFSET_BITS=64`) from API 24.
- `valhalla_jni.cpp` merges the JSON passed from Java onto an embedded full default config
  (`valhalla_default_config.h`, generated from `valhalla_build_config`) and calls `actor_t::cleanup()` after every request.
- `mjolnir.max_cache_size`: 64 MB on 32-bit processes, 128 MB on 64-bit.
- Debug hook (MotoMainActivity extras): `valhalla_packs_dir` (+`route_from_lat/lon`, `route_to_lat/lon`, `route_profile`)
  or `gpx_file`; results are logged under tag `RouteHook` and drawn by `RouteLayerRenderer`.

## Release notes (Phase 2)
- Real Valhalla routing engine, dual ABI; MapLibre `android-sdk-opengl` 12.x; multi-route renderer (tap to switch);
  GPX map-matching (`trace_route`, OSRM `matchings`); minSdk raised to 24.
