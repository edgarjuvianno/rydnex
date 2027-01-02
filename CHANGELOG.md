# Changelog

## [3.3.2 / 2027-01-02]
### Fixed & Improved
- **Google-Maps-Style Inline Active-Route Traffic & Two-Way Left-Hand Lane Separation (`RouteLayerRenderer`, `TrafficLayerRenderer`, `MotoTrafficOverlay`, `NavSessionState`):** Separated opposing traffic flows on narrow undivided two-way streets via Indonesian left-hand lateral `lineOffset` (`-0.5..-3.6 px`), projected same-direction (`<= 26 m`, `<= 55°` bearing match) `Slow` (`#FF9100`), `Jam` (`#EA4335`), and `Closed` (`#7F1D1D`) traffic directly inline onto the forward active blue navigation route ribbon beneath route direction chevrons, and masked opposing-lane bleed & off-direction road-closure alerts.
- **Intersection Red-Light Heading Lock (`MotoRoutingController`, `FerrostarNavigationBridge`):** Locked vehicle chevron and 3D navigation camera heading while stopped or creeping (`< 8 km/h`), added multi-tick consistent movement confirmation (`mMovingStreak >= 2`) against urban GNSS multipath jumps, and guarded `> 35°` pre-corner `SNAP_TO_ROUTE` tangent jumps until actual vehicle travel aligns with the turn.
- **Winding-Road Curve Silence & `150 m` Fold-Back Hairpin Safety Alert (`ValhallaOfflineRouter`, `MotoCarDirection`, `FerrostarEngine`, `SharpBendScanner`, `MotoNavSpeech`, `MotoBar`):** Suppressed redundant voice & smartwatch turn notifications on non-branching bends and gentle same-road curves (e.g., winding mountain roads where the rider simply stays on the main road), while upgrading `SharpBendScanner` exclusively to true fold-back hairpins (`>= 115°`, `chord <= 0.85 * arc`, `130–280 m` early braking lookahead) with conversational EN/ID spoken alerts and a 7-second HUD caution banner.
- **Piper Neural TTS Loudness Normalization (`-14 dBFS`) & Music Auto-Ducking (`MotoTtsService`, `MotoTtsController`):** Added active-speech RMS normalization (`0.20f` target, `[1.0x, 4.2x]` gain clamp) + $C^1$-continuous `tanh` soft-knee limiter (`0.82f` knee, `0.96f` ceiling, `0` clipped samples) so navigation speech matches phone media loudness, plus `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` `AudioAttributes`, `KEY_PARAM_VOLUME = 1.0f`, and `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` music auto-ducking.
- **Google-Maps-Style Conversational Speech Naturalizer & Indonesian Street Pronouncer (`MotoNavSpeech`):** Rewrote raw Valhalla/Ferrostar/SharpBend/warning prompts into natural conversational English & Bahasa Indonesia (sub-km `0.X km` -> rounded meters, `. Then, ` / `. Lalu, ` breath cadence, compass-free `"Head onto..."` / `"Mulai di..."`, `"At the roundabout, take the Nth exit..."`, named toll exits/ramps, pre-arrival & waypoint alerts, and voice-language-matched rider warnings), stripped secondary OSM `/11` & `; 11` route numbers, expanded Indonesian road & honorific abbreviations (`Jl.`->`Jalan`, `Gg.`->`Gang`, `Dr.`->`Dokter`, `Ir.`->`Insinyur`, `H./Hj./KH.`, `Jend./Letjen./Mayjen./Brigjen.`, Roman numerals `I..XX` -> `1..20`), and added English-voice G2P respellings (`Juanda`->`Joo-anda`, `Soekarno`/`Soedirman`->`Sukarno`/`Sudirman`, `Ci-`->`Chi-`, `Tj-`->`Ch-`).
- **Live Voice Locale Sync, Hot-Swap Rebind & `Street names` Toggle Fix (`MotoTtsController`, `MotoTtsPlayer`, `MotoVoices`, `MotoSettingsActivity`, `MotoRoutingController`):** Fixed hardcoded `id-ID` TTS locale to dynamically track the selected voice (`en-US` vs `id-ID`), live-rebound `MotoTtsPlayer` when downloading/switching/deleting voices without restarting the app, reconnected the **`Street names`** toggle in `Settings → Voice`, and immediately silenced queued speech on `End navigation`.

## [3.3.1 & RYDNEX LINK 2.1.1 / 2026-12-31]
### Fixed & Improved
- **Full Bahasa Indonesia Localization (`MotoI18n` & `I18n`):** Activated `MotoI18n.init(this)` at `MotoApp.onCreate()` before storage init, persisted `app_lang` (`"id"`/`"en"`) via `.commit()` + `AppCompatDelegate.setApplicationLocales(...)` across Android 7.1–16, completed 45 missing translations (`1,182` total strings across `RYDNEX` & `RYDNEX LINK`), and fixed the `"Bookmark · "` label typo.
- **Real-Execution BLE Confirmations (`PLACE_ACK` `0x61` & `TRIP_ACK` `0x63`):** `RYDNEX LINK` now waits for real execution confirmation from `RYDNEX` with honest in-flight loading and error restoration, `mInFlightIds` BLE queue deduplication + `AtomicInteger` IDs, non-blocking Back/re-share background continuation, and auto-clearing `Show on map` drop-pins on 30s banner expiry or navigation start.
- **Trip Planner & `My position` Polish:** Added in-panel Trip Planner row preview (`Delete` · `Edit` · `Ride` `44dp` pills + right-side map preview), single-CTA `Save trip` editor, `My position` `BUILDING` auto-start fix, and pure-rename GPX route preservation.
- **Instant `0 ms` Cached Traffic Redraw:** Fixed `MotoTrafficOverlay` losing TomTom traffic after `Calculate route → Cancel` by caching `mLastSegments` + `mLayerDrawn`, widening `MAX_VIEWPORT_SPAN_DEG` to `~39 km`, wiring `NavSessionState` transitions, and resetting backoff on BLE link-up.
- **Backup, Car Routing & Website Polish:** Fixed `MotoPersistentData` shared-start Trip Plan merge keys, switched `RYDNEX CAR` GPX map-matching to `CAR_TOLL`, kept `Delete data` isolated per flavor, cleaned up `WatchTurnNotifier` on disconnect, and launched the official GitHub Pages portal (`https://edgarjuvianno.github.io/rydnex/`).

## [3.3.0 / 2026-12-30]
### Added
- **1-Column `Settings → Storage` & `Data folder locations` (`Desain A`):** Redesigned Storage with a compact top summary card (`Maps`, `Voices`, `Trips & logs`, `Temp cache`, free device space pill, and `Clear temp cache` pill) above the `Data folder locations` (`FOLDER LOKASI DATA`) manager with 6 independent categories (`Maps`, `Voices`, `Trips`, `Places`, `Trip plans`, `Maintenance`), status badges (`INTERNAL`, `CUSTOM` / `KUSTOM`, `SD UNMOUNTED` / `SD LEPAS`), and `Actions` (`Aksi`) modal (`Folder contents`, `Delete data`, and `Move folder` via Android's native folder picker).
- **Explicit User Ownership & Cross-App Sharing (`RYDNEX` + `RYDNEX CAR`):** Granting `Allow storage access` never auto-creates external folders or moves data behind the user's back; after uninstall → reinstall, pointing a category back to a custom folder adopts/imports existing data. Pointing `Maps` or `Voices` in both `RYDNEX` and `RYDNEX CAR` to the same folder shares offline packs/voices (`0 MB` re-download), while `Trips`, `Places`, `Trip plans`, and `Maintenance` isolate `RYDNEX CAR` backups with a `car_` prefix.
- **Internal-Only `world-base.pmtiles` & SD Card `SIGBUS` Guard:** Kept bundled `world-base.pmtiles` strictly in app-internal storage (`filesDir`), fixed recursive Valhalla tile byte accounting (excluding `.rydnex-owners.json` and empty stubs), disabled SQLite `mmap` (`PRAGMA mmap_size=0`) on removable SD cards with safe fallback to internal storage when unmounted, and made setting **Home screen** in `Settings → Setup` optional.

## [3.2.0 / 2026-12-30]
### Added
- **`RYDNEX CAR` Edition (`car` Product Flavor, `id.moto.nav.car`):** Added dedicated car head-unit & dashboard-phone flavor installable side-by-side with `RYDNEX` (`id.moto.nav`), complete with Option A car launcher icon, the same `.rydnex.pack` regional map catalog (downloaded per app when installed side-by-side), and full `RYDNEX LINK` BLE compatibility.
- **Valhalla `"auto"` Car Routing Profiles:** Added `[Via Toll | No Toll | Scenic]` (`Via Tol` / `Non-Tol` / `Santai`) routing presets using Valhalla `"auto"` costing with toll/arterial support.
- **Car POI Search & Maintenance Presets:** Added `Rest Area` and `Car Repair` (`Bengkel Mobil`) smart POI category ranking, `10,000 km / 6 months` car oil-change reminder defaults and maintenance presets, and isolated `Documents/RydnexCarPersistent` backups.
- **8-APK SLSA Release Build Matrix:** Updated `.github/workflows/release-build.yml` to build, verify (`apksigner`), checksum (`SHA256SUMS`), and attest all 8 dual-ABI split APKs (`rooted`, `noroot`, `car`, and `motolink`).
- **`Disable search while riding / driving` Toggle:** Added under **Settings → Ride / Drive → On the road** across all flavors (default **ON** on Motorcycle `rooted`/`noroot` for voice-only safety while moving, default **OFF** on `RYDNEX CAR`).

## [3.1.0 & RYDNEX LINK 2.1.0 / 2026-12-28]
### Added
- **Smartwatch Turn Alerts (`WatchTurnNotifier`, Zero Watch App · 0 Trackers):** Added universal turn-by-turn smartwatch vibration alerts exclusively for `RYDNEX` offline navigation over BLE `NAV_TURN` (`Protocol.MINOR = 7`, `0x89`) for Huawei Watch/Band (Huawei Health), Wear OS (vector maneuver `largeIcon`), Amazfit (Zepp), Xiaomi/Redmi (Mi Fitness), Garmin (Garmin Connect), and COROS/Suunto/CMF.
- **1-Column `SMARTWATCH` Card in `Settings & Relay`:** Added silent-audio high-priority channel (`watch_turns_alert`, `IMPORTANCE_HIGH`, pops up over watchfaces with vibration and no speaker sound), 3 distance presets (`Standard 250 m + 50 m`, `Touring 400 m + 70 m`, `Compact 70 m only`), 3 watch display styles (`Wear OS` | `Huawei / Zepp` | `ASCII`), 6-second auto-clear, and 1-tap `Test Watch` button.

## [3.0.3 & RYDNEX LINK 2.0.1 / 2026-12-28]
### Fixed
- **Android 8–12 Compatibility (`RYDNEX v3.0.3` & `RYDNEX LINK v2.0.1`):** Eliminated Java 9–11 / API 33 `NoSuchMethodError` startup crashes (`InputStream.readAllBytes`, `transferTo`, `ByteArrayOutputStream.writeBytes`, `String.lines`, `URLDecoder.decode(Charset)`) via `IoCompat`, lowered `RYDNEX LINK` `minSdk` from `31` to `26` (Android 8.0+), added `FileProvider` GPX export support on Android 8–9, and isolated API 27–36 framework types (`MotoIntercomRedial`, `MotoHidLink`, `CompanionService`, `TelephonyCallback`, `OnBackInvokedCallback`, `AssociationInfo`, `WindowInsetsCompat`) with `0` Android Lint errors across all modules.
- **Connected Weather Relay Fix:** `WeatherUpdater` now uses `WEATHER_REQ` (`Protocol.MINOR = 6`, `0x88`, ~1.1 km coarse coordinates on link-up) as well as live `BIKE_POS` / `TRAFFIC_REQ` coordinates relayed over BLE so forecasts update reliably while `RYDNEX LINK` runs in the background without requiring `ACCESS_BACKGROUND_LOCATION`, adds a 12-second location watchdog, refreshes on `MainActivity.onResume()`, and isolates optional Nominatim city lookup so rate-limits/timeouts never block Open-Meteo forecasts.

## [RYDNEX LINK 2.0.0 / 2026-12-25]
### Added
- **3-Tab Cockpit Redesign (`Bike` · `Rides` · `Settings & Relay`):** Rebuilt `RYDNEX LINK` (`id.moto.link`) with a modern 3-tab cockpit layout, `LinkTheme` (`Auto` / `Light` / `Dark` + sub-1.0 `fontScale` readability guard), and `LinkRadarView` ride list thumbnails.
- **Notifications Filter & Search:** Added single-row app search and an **`All | On (N)`** toggle filter in `Notifications` to manage forwarded apps cleanly.
- **Fullscreen 2D Light Map & Parking Notes:** Upgraded `InteractiveMapActivity` to an edge-to-edge fullscreen 2D Light map with a Parking Note preview bar and distinct `Add note`, `Note`, `Note & photo`, and `Photo` vector icons.

### Changed
- **MapPreview & Traffic Validation:** Hardened `MapPreview` `TextureView` lifecycle handling and validated TomTom `Live traffic` relay updates.

## [3.0.2 / 2026-12-25]
### Added
- **Cockpit Radar Grid in Trips List (`MotoRouteView`, `MotoTripsActivity`):** Replaced the flat route thumbnail in `Trips` with a zero-MapLibre `64×54dp` Cockpit Radar Grid (`3×3` micro-grid, route glow, ringed start/finish pins, `N/NE/.../LOOP` cardinal badge, recessed `Morning`/`Afternoon`/`Night` pill, and right-aligned telemetry columns).
- **Automated Supply-Chain Verification:** Added GitHub Actions SLSA Build Provenance attestations (`multiple.intoto.jsonl` / `provenance.sigstore.json`), CodeQL Security Analysis, Exodus Privacy (`0 Trackers`) audit, batch-parallel VirusTotal multi-engine scan, OpenSSF Scorecard, `SECURITY.md`, and Dependabot.
- **Offline Interactive Trip Detail Map (`MotoTripMapView`):** Replaced the static track thumbnail in Trip Detail with an offline MapLibre preview card featuring start/end markers, live chart-scrub highlight marker, and **tap-to-expand fullscreen interactive mode** (pinch zoom, pan, double-tap zoom, `+`/`−` zoom buttons, and `Fit` route bounds).
- **Offline `Start → End` Street Reverse-Geocoding:** Added cached asynchronous reverse-geocoding in `Trips` and `Trip Detail` using local `.poi.db` (`SqlitePoiSearch` + `MotoPlaces.spotName`) to display street names offline.
- **20-Screenshot Documentation Gallery:** Updated `README.md`, `docs/USER_GUIDE.md`, and `docs/USER_GUIDE.id.md` with the complete 20-screenshot showcase covering Home, Search, Route Planning, 3D Navigation, Menu, Trips, Trip Detail, Maintenance, Settings, and `RYDNEX LINK`.

## [3.0.1 / 2026-12-25]
### Added
- **Option C Full-Map HUD:** Full-bleed map layout with unified `1-Capsule` Search + `⛽ Fuel` bar, seamless 3-state Location Puck with `➤ Re-centre`, floating left telemetry/weather/music/notification pods, and floating right dock (`🎤 Mic`, conditional `P` Park, `Apps` grid + up to 6 favourite apps).
- **Documentation & User Guides:** Added bilingual [User Guide (EN)](docs/USER_GUIDE.md) and [Panduan Pengguna (ID)](docs/USER_GUIDE.id.md), tested devices matrix, and Google Play Protect first-install instructions.

### Changed
- **Non-Rooted `P` (Park) Button Gating:** On non-rooted builds (`noroot`), the manual `P` (Park) button in the right dock now appears **only when connected to RYDNEX LINK** over Bluetooth (`MotoLinkServer.isLinked()`) and resets cleanly on disconnect; rooted builds continue to hide `P` and record parking automatically via ignition power.
- **Noroot / Rooted Flavor & DEX Isolation:** Isolated `noroot` and `rooted` manifests, resources, and release build outputs (`RYDNEX-v3.0.1-<abi>.apk` & `rooted-RYDNEX-v3.0.1-<abi>.apk`), and hardened 60 cockpit/navigation audit items.

### Fixed
- **Release Packaging & Cockpit Polish:** Cleaned up temporary capture artifacts, verified release signing across all 6 split APKs, and resolved remaining HUD/navigation edge cases.

## [3.0.0 / 2026-12-23]
### Added
- **Standalone FOSS Navigation Engine (`:nav-engine`):** Replaced the Organic Maps C++ core (`app.organicmaps.*`) and Google Play Services with a pure Android + Gradle + CMake architecture.
- **MapLibre Native OpenGL ES (`12.+`) & Offline Basemap:** Added `MapSceneController`, `LocalPmtilesServer` (`127.0.0.1` loopback HTTP Range), bundled `world-base.pmtiles` (zoom `0–8`), offline FreeType SDF glyph PBFs (`0-255`, `256-511`, `8192-8447`), Google Maps Day/Night styles with `buildings-3d` (`Light map` toggle), and NOAA `SolarCalculator` for automatic day/night switching.
- **Dual-ABI Offline Valhalla `3.9.3` JNI (`libvalhalla_jni.so`):** Added native `arm64-v8a` & `armeabi-v7a` routing (`tile_dir` mode, `64 MB` / `128 MB` `mjolnir.max_cache_size`), motorcycle costing (`use_tolls: 0`), route profile presets (**Fastest**, **Touring**, **Adventure**), up to 2 alternate routes (`alternates: 2`) with interactive tap-to-switch (`RouteLayerRenderer`), and `GpxTraceMatcher` (`trace_route` `map_snap`) for turn-by-turn GPX imports.
- **Ferrostar Core `0.58.0` Turn-by-Turn Navigation:** Integrated `FerrostarEngine` + `FerrostarNavigationBridge` with 35 m heading-aware offline rerouting, `SpeedLimitLookup`, `SharpBendScanner` (`100–320 m`, `>55°`), `CameraDirector`, and 60 FPS `LinearInterpolator` puck animation.
- **Offline SQLite `3.55.0` FTS5 + R-Tree Search:** Embedded native SQLite `FTS5` + `R*Tree` (`mmap_size=64MB`) inside `libvalhalla_jni.so` (`poi_sqlite_jni.cpp`) powering `<10 ms` category chips (`SpatialRTreeQuery`), prefix BM25+distance text search (`SqlitePoiSearch`), and `SearchMerger` (`MotoOnlineRelay` deduplication within `40 m` + `MotoNameMatcher`).
- **1-Click `.zst` Regional Pack Downloader:** Added `IslandPackManager` & `AtomicPackInstaller` with 64 KB streaming Zstd decompression, HTTP Range resume, SHA-256 verification, `nativeClose()` mmap safety, and `tools/map-packer/` pipeline for 9 Indonesian regional packs.
- **Dual-ABI Sherpa-ONNX Piper TTS & Split APKs:** Added `armeabi-v7a` `libonnxruntime.so` + `libsherpa-onnx-jni.so` (`v1.13.8`), `splits.abi` (`arm64-v8a`, `armeabi-v7a`, `universalApk false`) across `:app` and `:motolink`, and ABI-aware `MotoUpdater`.

### Changed
- **Product Flavors & Versioning:** Renamed `:app` flavors from `fdroid` / `fdroidNoroot` to `rooted` / `noroot` (`rooted-RYDNEX-v3.0.0-<abi>.apk` & `RYDNEX-v3.0.0-<abi>.apk`, alongside `RYDNEX-LINK-v1.12.4-<abi>.apk`); raised `minSdk` to `25` (`targetSdk 36`).
- **Cockpit UI (`MotoBar`, `MotoPanels`, `MotoSettingsActivity`):** Ported full cockpit UI (`823×387dp` baseline via `MotoUiScale`), TomTom traffic/incidents (`TrafficLayerRenderer`, `MotoTrafficOverlay`, `MotoIncidents`), `[Fast | Touring | ADV]` profile chips, alternate route cards, Google Maps route/arrow/Blue-Dot/Drop-Pin visuals, landscape-compensated `MotoCompassSensor`, 3-state `my_position` FAB, and `Choreographer`-gated `MotoSplashView`.
- **Security Hardening:** Removed `app/deferred-tier3/`, `PackTestHook`, and gated `MotoMainActivity.handleCockpitIntent` behind `BuildConfig.DEBUG`.

### Fixed
- **Offline Tile Loading in Airplane Mode:** Set `MapLibre.setConnected(Boolean.TRUE)` in `MapSceneController` so local loopback `PMTiles` requests are not suppressed when OS connectivity is off.
- **Navigation Location Jumping & Jitter:** Filtered coarse `NETWORK_PROVIDER` fixes while `GPS_PROVIDER` is fresh (`< 15 s`) or accuracy `> 35 m`, isolated `MotoBar.mLocationListener` during GPX simulation, added stationary `< 1.5 m/s` bearing noise masking + drift deadband, and smoothed camera/puck updates to 60 FPS.
- **Cockpit UI & Start Navigation Flows:** Fixed `closePlacePage` / `buildPlace` state reset on Start Nav, centered `MotoSpeedCard`, styled `SwitchCompat` controls, removed MapLibre built-in compass/logo/attribution overlays, and fixed clipped oval/pill shadows on floating map buttons.
