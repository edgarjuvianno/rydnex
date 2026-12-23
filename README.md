# RYDNEX Standalone (`v3.0.0`) & RYDNEX LINK (`v1.12.4`)

**RYDNEX** (`id.moto.nav`) is a standalone, 100% FOSS, offline-first motorcycle cockpit launcher (`823×387dp` landscape) and navigation system for Android head units, paired with **RYDNEX LINK** (`id.moto.link`) over BLE.

Version **3.0.0** completely removes the legacy Organic Maps C++ core (`app.organicmaps.*`) and Google Play Services dependencies, running on a pure Android + Gradle + CMake stack.

<p align="center">
  <img src="docs/screenshots/home_light.jpg" width="49%" alt="RYDNEX Home (Light)" />
  <img src="docs/screenshots/home_dark.jpg" width="49%" alt="RYDNEX Home (Dark)" />
</p>
<p align="center">
  <img src="docs/screenshots/route_planning.jpg" width="49%" alt="Offline Motorcycle Route Planning" />
  <img src="docs/screenshots/navigation_3d.jpg" width="49%" alt="3D Turn-by-Turn Navigation" />
</p>
<p align="center">
  <img src="docs/screenshots/splash.jpg" width="37%" alt="Cockpit Splash" />
  <img src="docs/screenshots/settings.jpg" width="37%" alt="Offline Maps Manager" />
  <img src="docs/screenshots/link_send_trip.jpg" width="21%" alt="RYDNEX LINK Send Trip" />
</p>

---

## 1. Architecture (4 Gradle Modules)

```text
rydnex/
├── app/                 # Head Unit Launcher & Cockpit UI (id.moto.nav, flavors: rooted / noroot)
├── nav-engine/          # MapLibre, Valhalla JNI, Ferrostar Core, SQLite FTS5/R-Tree, Zstd Pack Manager
├── motolink/            # Phone Companion App (id.moto.link, Android 12+ minSdk 31)
├── motolink-protocol/   # Shared BLE Binary Protocol
└── tools/
    ├── map-packer/      # Docker/Python pipeline for 9 Indonesian regional offline map packs
    ├── valhalla-android/# Dual-ABI Boost 1.86 + Protobuf 25.4 dependency builder for libvalhalla_jni.so
    └── generate_glyphs.py # Offline FreeType SDF glyph PBF generator
```

### Core FOSS Engine Stack (Zero Organic Maps, Zero GMS)

| Layer | Technology | Key Capabilities |
| :--- | :--- | :--- |
| **Map Rendering** | `org.maplibre.gl:android-sdk-opengl:12.+` | `LocalPmtilesServer` (`127.0.0.1` loopback HTTP Range), `MapLibre.setConnected(true)` offline mode, offline SDF glyphs (`0-255`, `256-511`, `8192-8447`), Google Maps Day/Night styles, `buildings-3d` (`Light map` toggle), NOAA `SolarCalculator` |
| **Offline Routing** | **Valhalla 3.9.3 JNI** (`libvalhalla_jni.so`) | Dual-ABI (`arm64-v8a` & `armeabi-v7a`), `tile_dir` mode, `mjolnir.max_cache_size` (`64 MB` 32-bit / `128 MB` 64-bit), `costing: "motorcycle"` (`use_tolls: 0`), presets (**Fastest**, **Touring**, **Adventure**), `alternates: 2`, `trace_route` GPX map-matching |
| **Turn-by-Turn** | **Ferrostar Core `0.58.0`** (`com.stadiamaps.ferrostar:core`) | Kotlin shim (`FerrostarEngine` + `FerrostarNavigationBridge`), 35 m heading-aware offline reroute, `SpeedLimitLookup`, `SharpBendScanner` (`100–320 m`, `>55°`), `CameraDirector` + 60 FPS `LinearInterpolator` puck |
| **Offline Search** | **SQLite 3.55.0** (`FTS5` + `R*Tree`) | Embedded in `libvalhalla_jni.so` (`poi_sqlite_jni.cpp`, `mmap_size=64MB`); `<10 ms` category chips (`poi_rtree`) + prefix BM25+distance (`poi_fts`) + `SearchMerger` (`MotoOnlineRelay`, `<40 m` & `MotoNameMatcher` dedup) |
| **Map Packs** | **Streaming Zstd (`.zst`)** | 1-click 9 Indonesian regional packs (`IslandPackManager` + `AtomicPackInstaller`), 64 KB streaming buffers, HTTP Range resume, SHA-256 verification, `nativeClose()` mmap guard |
| **Voice & ASR** | **Sherpa-ONNX `v1.13.8`** + **Whisper** | Dual-ABI Piper TTS (`libonnxruntime.so` + `libsherpa-onnx-jni.so`) & offline voice commands |
| **Companion Relay** | **RYDNEX LINK** (`id.moto.link`) | BLE relay for TomTom live traffic/incidents (`TrafficLayerRenderer`), online search, weather, media, and notifications |

---

## 2. Building Native Dependencies & Release APKs

### Prerequisites
- JDK 17, Android SDK (`compileSdk 36`, `minSdk 25`, `targetSdk 36`), NDK `29.0.14206865`, CMake `3.22.1`
- `curl`, `tar`, `cmake`, `ninja` (for native Valhalla dependencies)

### Step 1: Build Dual-ABI Valhalla Dependencies (Once)
```bash
bash tools/valhalla-android/build_deps.sh
```
This prepares Boost `1.86.0` flattened headers, host `protoc 25.4`, and Android `libprotobuf` (`arm64-v8a` & `armeabi-v7a`, API 24+, `-D_FILE_OFFSET_BITS=64`) under `tools/valhalla-android/deps/`. Valhalla `3.9.3` sources reside in `nav-engine/src/main/cpp/valhalla-src`.

### Step 2: Build All 6 Dual-ABI Release Split APKs
`splits.abi` is enabled with `universalApk false` for both `:app` and `:motolink`:
```bash
./gradlew :app:assembleRootedRelease :app:assembleNorootRelease :motolink:assembleRelease --console=plain -q
```

**Output APKs:**
- **Head Unit (Rooted):**
  - `app/build/outputs/apk/rooted/release/rooted-RYDNEX-v3.0.0-arm64-v8a.apk`
  - `app/build/outputs/apk/rooted/release/rooted-RYDNEX-v3.0.0-armeabi-v7a.apk`
- **Head Unit (No-Root):**
  - `app/build/outputs/apk/noroot/release/RYDNEX-v3.0.0-arm64-v8a.apk`
  - `app/build/outputs/apk/noroot/release/RYDNEX-v3.0.0-armeabi-v7a.apk`
- **Phone Companion:**
  - `motolink/build/outputs/apk/release/RYDNEX-LINK-v1.12.4-arm64-v8a.apk`
  - `motolink/build/outputs/apk/release/RYDNEX-LINK-v1.12.4-armeabi-v7a.apk`

Each RYDNEX APK bundles its single-ABI native libraries (`libvalhalla_jni.so`, `libmaplibre.so`, `libferrostar.so`, `libjnidispatch.so`, `libsherpa-onnx-jni.so`, `libonnxruntime.so`); each RYDNEX LINK APK bundles `libmaplibre.so`.

---

## 3. Offline Map Pack Pipeline (`tools/map-packer/`)

For full step-by-step instructions (including full Indonesia builds, `.zst` compression, `make_manifest.py`, GitHub Releases `maps-latest` publishing, and `world-base.pmtiles` / SDF glyph regeneration), see **[tools/map-packer/README.md](tools/map-packer/README.md)**.

Packs are built once from an OSM `.osm.pbf` extract and split cleanly across **9 Indonesian regions** (`regions.json`: `jawa-barat`, `jawa-tengah`, `jawa-timur`, `bali-nusa`, `sumatera-selatan`, `sumatera-utara`, `kalimantan`, `sulawesi`, `maluku-papua`) so cross-border roads and ferries are never severed.

Requires `docker`, `python3`, and `sqlite3`:
```bash
bash tools/map-packer/build_pack.sh work/java-latest.osm.pbf jawa-barat,jawa-tengah,jawa-timur
```

1. **Vector Tiles (`<region>.pmtiles`):** Planetiler full build cut per region via `go-pmtiles extract`.
2. **Valhalla Tiles (`<region>.valhalla.tar`):** Single motorcycle-only `valhalla_build_tiles` run split by `.gph` bbox subsets (all level-0 tiles included in every pack).
3. **POI & Address Index (`<region>.poi.db`):** Extracted via `extract_poi_fts.py` (`SQLite FTS5` + `R*Tree`) and split per region.
4. **World Basemap & Manifest:** `build_world_base.sh` generates `world-base.pmtiles` (zoom `0–8`), and `make_manifest.py` produces `.zst` compressed archives with `SHA-256` checksums and `latest.json`.
