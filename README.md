<h1 align="center">RYDNEX Standalone (v3.3.2) &amp; RYDNEX LINK (v2.1.1)</h1>

<p align="center">An offline-first motorcycle cockpit launcher and navigation system for Android, powered by a 100% FOSS standalone engine.</p>

<p align="center">
  <a href="https://github.com/edgarjuvianno/rydnex/actions/workflows/release-build.yml"><img src="https://github.com/edgarjuvianno/rydnex/actions/workflows/release-build.yml/badge.svg" alt="SLSA Release Build &amp; Provenance" /></a>
  <a href="https://github.com/edgarjuvianno/rydnex/actions/workflows/privacy-audit.yml"><img src="https://github.com/edgarjuvianno/rydnex/actions/workflows/privacy-audit.yml/badge.svg" alt="Exodus Privacy Audit (0 Trackers)" /></a>
  <a href="https://github.com/edgarjuvianno/rydnex/actions/workflows/virustotal-scan.yml"><img src="https://github.com/edgarjuvianno/rydnex/actions/workflows/virustotal-scan.yml/badge.svg" alt="VirusTotal Antivirus Scan" /></a>
  <a href="https://securityscorecards.dev/viewer/?uri=github.com/edgarjuvianno/rydnex"><img src="https://api.securityscorecards.dev/projects/github.com/edgarjuvianno/rydnex/badge" alt="OpenSSF Scorecard" /></a>
  <a href="https://github.com/edgarjuvianno/rydnex/actions/workflows/codeql.yml"><img src="https://github.com/edgarjuvianno/rydnex/actions/workflows/codeql.yml/badge.svg" alt="CodeQL Security Analysis" /></a>
</p>

<p align="center">
  <a href="https://edgarjuvianno.github.io/rydnex/"><img src="https://img.shields.io/badge/%F0%9F%8C%90_WEBSITE-GITHUB_PAGES-0F172A?style=for-the-badge" alt="Website (GitHub Pages)" /></a>
  <a href="https://github.com/edgarjuvianno/rydnex/releases/latest"><img src="https://img.shields.io/badge/%E2%AC%87_DOWNLOAD_LATEST_APK-RYDNEX_v3.3.2_%7C_LINK_v2.1.1-E53935?style=for-the-badge&logo=android&logoColor=white" alt="Download Latest APK" /></a>
  <a href="https://saweria.co/edgarjuvianno"><img src="https://img.shields.io/badge/%E2%98%95_SUPPORT-SAWERIA-FFB300?style=for-the-badge&labelColor=0B1220" alt="Support on Saweria" /></a>
</p>
<p align="center">
  <a href="https://edgarjuvianno.github.io/rydnex/"><b>🌐 Website (GitHub Pages)</b></a> &nbsp;·&nbsp;
  <a href="#download--apk-selection"><b>⬇️ Direct APK Download Links</b></a> &nbsp;·&nbsp;
  <a href="https://github.com/edgarjuvianno/rydnex/releases/latest"><b>📦 GitHub Releases Page</b></a> &nbsp;·&nbsp;
  <a href="docs/USER_GUIDE.md"><b>📖 User Guide (EN)</b></a> &nbsp;·&nbsp;
  <a href="docs/USER_GUIDE.id.md"><b>🇮🇩 Panduan Pengguna (ID)</b></a> &nbsp;·&nbsp;
  <a href="https://saweria.co/edgarjuvianno"><b>☕ Support on Saweria</b></a>
</p>

**RYDNEX** (`id.moto.nav`) turns a dedicated or spare Android phone into a landscape (`823×387dp`) dashboard for your motorcycle. It runs as the home screen (launcher), is built for handlebar mounts, gloves, and quick glances while riding, and requires zero Google Play Services and zero accounts.

Version **3.3.2** runs on a pure Android + Gradle + CMake stack (**MapLibre Native + Offline Valhalla + Ferrostar Core + SQLite FTS5/R-Tree**), completely independent of Organic Maps C++ core (`app.organicmaps.*`), paired with **RYDNEX LINK** (`id.moto.link`) over encrypted BLE. Includes **`RYDNEX CAR`** (`id.moto.nav.car`) for car head units and dashboard phones with `[Via Toll | No Toll | Scenic]` car routing, `Rest Area` &amp; `Car Repair` search chips, `10,000 km` car maintenance presets, and per-category custom folder / cross-app `Maps` &amp; `Voices` sharing in **Settings → Storage**.

<p align="center">
  <img src="docs/screenshots/home_light.jpg" width="49%" alt="RYDNEX Full-Map Cockpit HUD (Light)" />
  <img src="docs/screenshots/home_dark.jpg" width="49%" alt="RYDNEX Full-Map Cockpit HUD (Dark)" />
</p>
<p align="center">
  <img src="docs/screenshots/route_planning.jpg" width="49%" alt="Offline Motorcycle Route Planning with Alternates" />
  <img src="docs/screenshots/navigation_3d.jpg" width="49%" alt="3D Turn-by-Turn Navigation" />
</p>
<p align="center">
  <img src="docs/screenshots/splash.jpg" width="37%" alt="Cockpit Splash" />
  <img src="docs/screenshots/menu.jpg" width="37%" alt="Bento Menu &amp; App Drawer" />
  <img src="docs/screenshots/link_home.jpg" width="21%" alt="RYDNEX LINK v2.1.1 Companion" />
</p>

<details>
<summary><b>View All Menus, Telemetry, Companion &amp; Settings Screenshots (22 More Screens)</b></summary>
<br />

<h4 align="center">Search, Bookmarks, Trip Planner, Ride History &amp; Maintenance</h4>
<p align="center">
  <img src="docs/screenshots/search.jpg" width="49%" alt="Offline SQLite FTS5 &amp; Category Search" />
  <img src="docs/screenshots/bookmarks.jpg" width="49%" alt="Saved Places Floating Panel" />
</p>
<p align="center">
  <img src="docs/screenshots/trip_planner.jpg" width="49%" alt="Trip Planner &amp; GPX Import" />
  <img src="docs/screenshots/maintenance.jpg" width="49%" alt="Maintenance &amp; Fuel Economy Log" />
</p>
<p align="center">
  <img src="docs/screenshots/trips.jpg" width="49%" alt="Automatic Ride History with Offline Street Names" />
  <img src="docs/screenshots/trip_detail.jpg" width="49%" alt="Ride Detail — Offline Map &amp; Speed/Altitude/Lean/Accel Chart" />
</p>
<p align="center">
  <img src="docs/screenshots/trip_detail_map.jpg" width="75%" alt="Fullscreen Interactive Offline Trip Map (Zoom, Pan &amp; Fit)" />
</p>

<h4 align="center">Settings (Setup, Phone Link, Voice, Display, Maps, Storage &amp; About)</h4>
<p align="center">
  <img src="docs/screenshots/settings_setup.jpg" width="49%" alt="Settings — Setup" />
  <img src="docs/screenshots/settings_phone_link.jpg" width="49%" alt="Settings — Phone Link" />
</p>
<p align="center">
  <img src="docs/screenshots/settings_voice.jpg" width="49%" alt="Settings — Voice Guidance &amp; Voice Commands" />
  <img src="docs/screenshots/settings_display.jpg" width="49%" alt="Settings — Display &amp; Custom Splash" />
</p>
<p align="center">
  <img src="docs/screenshots/settings.jpg" width="49%" alt="Settings — Offline 9-Region Maps Manager" />
  <img src="docs/screenshots/settings_storage.jpg" width="49%" alt="Settings — Storage &amp; Data Folder Locations" />
</p>
<p align="center">
  <img src="docs/screenshots/settings_storage_actions.jpg" width="49%" alt="Settings — Data Folder Contents &amp; Move Folder Modal" />
  <img src="docs/screenshots/settings_about.jpg" width="49%" alt="Settings — About &amp; Device Telemetry" />
</p>

<h4 align="center">RYDNEX LINK v2.1.1 — Android Phone Companion (Bike, Fullscreen Map, Rides, Notifications, Send Trip &amp; Settings)</h4>
<p align="center">
  <img src="docs/screenshots/link_home.jpg" width="31%" alt="RYDNEX LINK — Bike Tab" />
  <img src="docs/screenshots/link_map.jpg" width="31%" alt="RYDNEX LINK — Fullscreen 2D Light Map" />
  <img src="docs/screenshots/link_rides.jpg" width="31%" alt="RYDNEX LINK — Rides Radar List" />
</p>
<p align="center">
  <img src="docs/screenshots/link_notifications.jpg" width="31%" alt="RYDNEX LINK — Notifications Filter" />
  <img src="docs/screenshots/link_send_trip.jpg" width="31%" alt="RYDNEX LINK — Send GPX Trip" />
  <img src="docs/screenshots/link_settings.jpg" width="31%" alt="RYDNEX LINK — Settings &amp; Relay" />
</p>
<p align="center">
  <img src="docs/screenshots/link_smartwatch.png" width="26%" alt="Smartwatch Turn-by-Turn Alert Pop-Up" />
</p>
</details>

**Ready to install?** Jump straight to **[⬇️ Direct APK Download](#download--apk-selection)** · **[User Guide (English)](docs/USER_GUIDE.md)** · **[Panduan Pengguna (Bahasa Indonesia)](docs/USER_GUIDE.id.md)**

---

## Features

**Full-Map Cockpit HUD**
- Full-bleed offline vector map (`MapLibre OpenGL ES 12.+`) with `1-Capsule` Search + `⛽ Fuel` bar, seamless 3-state Location Puck (Follow → Compass/Heading-Up → Free pan + `➤ Re-centre`), floating left telemetry/weather/music/notification pods, and floating right dock (`🎤 Mic`, conditional `P` Park, `Apps` grid + up to 6 favourite apps)
- Light, Dark, or Auto theme driven by light sensor or NOAA astronomical `SolarCalculator` (sunrise/sunset)
- `Light map` toggle keeps crisp 2D building footprints without 3D extrusion to reduce GPU heat and battery draw
- Maintenance & fuel economy log with distance/time oil-change reminders and check-engine indicator, Trip history (offline MapLibre Trip Detail preview with tap-to-expand fullscreen interactive zoom/pan, chart-scrub marker, and offline `Start → End` street names), thermal warning, and **Settings → Storage** (`Maps`, `Voices`, `Trips & logs`, `Temp cache`, free device space pill, `Clear temp cache`) + **`Data folder locations`** (`INTERNAL`, `CUSTOM`, `SD UNMOUNTED` badges; zero auto-created folders; cross-app `Maps`/`Voices` sharing between `RYDNEX` & `RYDNEX CAR` + `car_` backup isolation; internal-only `world-base.pmtiles`; removable SD card `PRAGMA mmap_size=0` safety)

**Offline Motorcycle Navigation & Search**
- **Valhalla `3.9.3` JNI** offline motorcycle routing (`no-toll`, `[Fast | Touring | ADV]` presets, up to 2 alternate routes with interactive tap-to-switch, and `trace_route` GPX map-matching)
- **Ferrostar Core `0.58.0`** turn-by-turn navigation with 35 m heading-aware offline reroute, speed limit alerts, and fold-back hairpin lookahead alerts (`130–280 m`, `>=115°`)
- **SQLite `3.55.0` (`FTS5` + `R*Tree`)** 100% offline POI & address search (`<10 ms` category chips)
- **1-Click `.zst` Regional Packs:** 9 Indonesian regions (`jawa-barat` through `maluku-papua`) with HTTP Range resume, SHA-256 verification, and automatic Wi-Fi updates when not riding
- **Sherpa-ONNX (Piper)** offline guidance voices + device speech recognizer (e.g. FUTO Voice Input offline) supporting **English & Bahasa Indonesia**

**Phone Link (`RYDNEX LINK v2.1.1`) & Park (`P`)**
- Companion app for your main phone over encrypted BLE with a 3-tab Cockpit UI (`Bike` · `Rides` · `Settings`), Auto/Light/Dark theme, Cockpit Radar Grid rides, `All | On (N)` notification filter, fullscreen 2D Light map, and parking note + photo
- Relays app notifications with icons, incoming call banners (including WhatsApp), 12-hour rain forecast, TomTom live traffic flow & road-closure/incident alerts, GPX trip sending, recorded ride sync, Find my bike, and Find your phone
- On **RYDNEX (non-rooted)**, the manual **`P` (Park)** button in the right dock **only appears when connected to RYDNEX LINK** over Bluetooth—tap it to send or clear your parked motorcycle location for *Find my bike* on your main phone (rooted builds hide `P` and record parking automatically via ignition power)

**Smartwatch Turn Alerts (Zero Watch App · 0 Trackers)**
- **Connection Topology:** `RYDNEX Head Unit` ──BLE──▶ `RYDNEX LINK on Main Phone` ──Watch Bluetooth──▶ `Smartwatch`. **Keep your smartwatch paired to your main phone as usual — never pair the watch directly to the head unit.**
- **Supported Smartwatches & Watch Apps (enable notifications for `RYDNEX LINK`):**
  - **Huawei (Watch GT 3–5, Watch 3/4/Ultimate, Fit 2/3, Band 8–10):** `Huawei Health → Devices → [Watch] → Notifications → RYDNEX LINK = ON`
  - **Wear OS (Galaxy Watch 4–7/Ultra, Pixel Watch, Xiaomi Watch 2, TicWatch, OnePlus Watch 2):** `Galaxy Wearable → Watch settings → Notifications → App notifications → RYDNEX LINK = ON` (or `Pixel Watch / Wear OS → Notifications → From phone apps`)
  - **Amazfit (Zepp OS):** `Zepp → Device → Notifications and Reminders → App Alerts → Manage apps → RYDNEX LINK = ON`
  - **Xiaomi / Redmi:** `Mi Fitness → Device → App notifications → RYDNEX LINK = ON`
  - **Garmin:** `Garmin Connect → More (⋯) → Settings → Notifications → App Notifications → RYDNEX LINK = ON`
- **Settings & Rider Ergonomics:** Relays active `RYDNEX` offline turn-by-turn navigation (`NAV_TURN`, `0x89`) with **zero phone vibration** (`1 ms` micro-flag) and **zero speaker sound**, `Alert timing` (`Standard 250 m + 50 m`, `Touring 400 m + 70 m`, `Compact 70 m only`), `Watch display` (`Wear OS` vector `largeIcon` | `Huawei / Zepp` emoji arrows | `ASCII` `<<` / `>>` for legacy bands), `6s` auto-clear, and 1-tap **Test Watch** in `Settings & Relay`.

**Ignition Automation (Rooted Builds)**
- Charger plugged in: wakes screen, enables location, disables airplane mode, and recenters position
- Charger unplugged: turns screen off, disables location and enables airplane mode after 15 s (Bluetooth turns off immediately if idle or 2 min after disconnect), and optional 48 h auto-shutdown
- Returns RYDNEX to the foreground on screen-off so the map is always ready

---

## Tested Devices

| Build / App | Tested Device |
| :--- | :--- |
| **RYDNEX Rooted (`v3.3.2`)** | Asus Zenfone Max Pro M1 (LineageOS) |
| **RYDNEX Non-Rooted (`v3.3.2`)** | Samsung Galaxy S23 FE |
| **RYDNEX CAR (`v3.3.2`)** | Android Car Head Units &amp; Dashboard Phones |
| **RYDNEX LINK (`v2.1.1`)** | Samsung Galaxy S23 FE |

---

## Download & APK Selection

Tap a direct `.apk` link below to download immediately from the **`v3.3.2`** release, or open **[Releases](https://github.com/edgarjuvianno/rydnex/releases/latest)**:

| Variant / Target Device | 64-bit (`arm64-v8a`, Recommended) | 32-bit (`armeabi-v7a`) |
| :--- | :--- | :--- |
| **Head Unit — No Root**<br />Standard Android phone / head unit (`Android 7.1+`) | [⬇️ RYDNEX-v3.3.2-arm64-v8a.apk](https://github.com/edgarjuvianno/rydnex/releases/download/v3.3.2/RYDNEX-v3.3.2-arm64-v8a.apk) | [⬇️ RYDNEX-v3.3.2-armeabi-v7a.apk](https://github.com/edgarjuvianno/rydnex/releases/download/v3.3.2/RYDNEX-v3.3.2-armeabi-v7a.apk) |
| **Head Unit — Rooted**<br />Magisk, automatic ignition wake/sleep (`Android 7.1+`) | [⬇️ rooted-RYDNEX-v3.3.2-arm64-v8a.apk](https://github.com/edgarjuvianno/rydnex/releases/download/v3.3.2/rooted-RYDNEX-v3.3.2-arm64-v8a.apk) | [⬇️ rooted-RYDNEX-v3.3.2-armeabi-v7a.apk](https://github.com/edgarjuvianno/rydnex/releases/download/v3.3.2/rooted-RYDNEX-v3.3.2-armeabi-v7a.apk) |
| **Car Head Unit — `RYDNEX CAR`** (`id.moto.nav.car`)<br />Android car head units &amp; dashboard phones, Valhalla `"auto"` toll/arterial routing (`Android 7.1+`) | [⬇️ RYDNEX-CAR-v3.3.2-arm64-v8a.apk](https://github.com/edgarjuvianno/rydnex/releases/download/v3.3.2/RYDNEX-CAR-v3.3.2-arm64-v8a.apk) | [⬇️ RYDNEX-CAR-v3.3.2-armeabi-v7a.apk](https://github.com/edgarjuvianno/rydnex/releases/download/v3.3.2/RYDNEX-CAR-v3.3.2-armeabi-v7a.apk) |
| **Main Phone Companion — `RYDNEX LINK`**<br />Your everyday phone in pocket (`Android 8.0+`) | [⬇️ RYDNEX-LINK-v2.1.1-arm64-v8a.apk](https://github.com/edgarjuvianno/rydnex/releases/download/v3.3.2/RYDNEX-LINK-v2.1.1-arm64-v8a.apk) | [⬇️ RYDNEX-LINK-v2.1.1-armeabi-v7a.apk](https://github.com/edgarjuvianno/rydnex/releases/download/v3.3.2/RYDNEX-LINK-v2.1.1-armeabi-v7a.apk) |

> *Not sure whether your phone is 64-bit or 32-bit? Nearly all phones from 2018 onwards use **`arm64-v8a`**. You can also browse all versions and checksums on the **[GitHub Releases page](https://github.com/edgarjuvianno/rydnex/releases/latest)**.*

1. Install the chosen `RYDNEX` APK: on a dedicated **Motorcycle Head Unit / Spare Phone**, setting **Home screen** (default launcher) in **Settings → Setup** is **optional** (recommended for dedicated mounts). *(On a built-in **Android Car Head Unit**, never replace the factory Car Launcher—see below!)*
2. In **Settings → Maps**, download your regional offline map packs (`.pmtiles` + `.valhalla.tar.zst` + `.poi.db.zst`), and in **Settings → Voice**, download a Piper TTS voice.
3. On your main phone, install `RYDNEX-LINK-v2.1.1-<abi>.apk` and pair over Bluetooth (see the [User Guide](docs/USER_GUIDE.md)).

### Installing `RYDNEX CAR` on Android Car Head Units

1. **Choose `arm64-v8a` vs `armeabi-v7a`:** Modern octa-core units (4–8 GB RAM, e.g., `TS10`, `TS18`, `FYT 7862/8581`, Teyes, Orca, Sansui, DHD) use **`arm64-v8a`**. Entry-level 1–2 GB quad-core units (`8227L`, `T3L`, `TS7`) often run 32-bit Android even on 64-bit chips—if `arm64-v8a` shows *"App not installed"*, install **`RYDNEX-CAR-v3.3.2-armeabi-v7a.apk`**.
2. **Sideload via USB Flash Drive or Wi-Fi:** Copy the `.apk` to a FAT32 USB flash drive, plug it into the head unit's USB port, and install via the built-in **File Manager / APK Installer** (or download directly via browser over a Wi-Fi hotspot).
3. **Bind to the `NAVI` Button (Recommended):** Open your head unit's **Car Settings → Navigation → Navigation App** (*Aplikasi Navigasi*) and select **`RYDNEX CAR`** so the physical/on-screen **`NAVI`** button (and optional *"Auto-start Navi on boot"*) launches `RYDNEX CAR` directly.

> [!CAUTION]
> **NEVER set `RYDNEX CAR` as the Default Home Launcher on a built-in or aftermarket Android Car Head Unit!**
> Keep your **Car Launcher** selected if Android prompts *"Select a Home app"* (Home Launcher mode is **only** for standalone spare phones/tablets mounted on a dashboard).
> **Why:** Factory Car Head Unit launchers initialize and bridge the vehicle's hardware **MCU controller** (FM/AM Radio, DSP/amplifier audio routing, Steering Wheel Controls / SWC, CANBUS AC/door overlays, 360°/reverse camera UI hooks, and factory Car Settings). Replacing the factory launcher can break radio/audio/SWC or lock you out of factory head-unit settings.

### Google Play Protect First-Install Notice

On some devices/regions, Android's **Enhanced Fraud Protection** may show a warning on **first-time sideloads** from Browser, Files, or Chat apps:

> *"Google Play Protect — App blocked to protect your device — This app can request access to sensitive data..."*

This happens because `RYDNEX` (for Music Controls) and `RYDNEX LINK` (for forwarding notifications to your head unit) declare `NotificationListenerService`. **In-place app updates are not blocked.** To complete a first-time install safely:

- **Method A (On-device):** Open **Google Play Store** → tap your **Profile icon** → **Play Protect** → **⚙️ (Settings)** → temporarily turn **OFF** *"Scan apps with Play Protect"* → install the APK → **immediately turn Play Protect back ON** (Play Protect's daily scans remain clean).
- **Method B (ADB):** Install via USB/Wi-Fi ADB: `adb install -r <apk-filename>.apk`.
- **Android 13+ Notification Access Tip:** If Android restricts Notification Access for sideloaded apps, open **App info** (`RYDNEX` or `RYDNEX LINK`) → tap **⋮** (top-right) → **Allow restricted settings**.
- **Public Security & Privacy Audits:** Every official GitHub Release APK is automatically scanned in public GitHub Actions via **[Exodus Privacy (`exodus-standalone`)](https://github.com/edgarjuvianno/rydnex/actions/workflows/privacy-audit.yml)** (**0 embedded trackers**) and **[VirusTotal](https://github.com/edgarjuvianno/rydnex/actions/workflows/virustotal-scan.yml)**, with repository supply-chain checks by **[OpenSSF Scorecard](https://github.com/edgarjuvianno/rydnex/actions/workflows/scorecard.yml)** (see [SECURITY.md](SECURITY.md)).
- **SLSA Provenance Verification:** Verify any downloaded APK against its GitHub Actions build provenance:
  ```bash
  gh attestation verify <apk-filename>.apk -R edgarjuvianno/rydnex
  ```

### Permission Transparency (What RYDNEX Can & Never Accesses)

**Never Requested (`0` in `AndroidManifest.xml`, verified by Exodus Privacy):**
- **No SMS or OTP access:** `READ_SMS` / `RECEIVE_SMS` / `SEND_SMS` = none.
- **No Accessibility / screen-control service:** `BIND_ACCESSIBILITY_SERVICE` = none (cannot read your screen or control banking apps).
- **No Contacts, Camera, or Account access:** `READ_CONTACTS` / `CAMERA` / `GET_ACCOUNTS` = none.
- **No Cloud Server, Login, or Analytics:** **0 trackers** — all data travels directly phone-to-bike over encrypted BLE.

**Why Requested Permissions Exist (Opt-In — every optional feature starts `OFF`):**
- **Notification Access:** Lets `RYDNEX` read active `MediaSession` song title/album art for Music Controls, and lets `RYDNEX LINK` forward **only the specific apps you manually switch ON** (every app—including banking & email—starts **OFF** by default).
- **Location & Bluetooth:** Offline GPS navigation/speedometer, coarse local weather area (`RYDNEX LINK`), and encrypted BLE pairing.
- **Optional Head-Unit Extras (`RYDNEX` only, off until enabled):** Microphone (only while tapping `🎤 Mic`), Call Log (only if *Intercom redial starts voice* is enabled), and All-Files Access (off by default; used only if granted in **Settings → Storage** to move data folders outside the app or to an SD card).

---

## Free, Not for Sale

RYDNEX is free and open source. Please don't sell it, bundle it with phones or head units you sell, or charge people to install it. If you paid for RYDNEX, you were overcharged—ask for a refund and get it here instead.

Official builds come only from this repository's **[Releases](https://github.com/edgarjuvianno/rydnex/releases)** and are signed with the official RYDNEX release key:

```text
SHA-256: 07:BC:31:72:29:95:24:F9:AB:95:A2:24:51:C8:4B:A2:95:1D:41:FC:DE:7E:C3:A4:A8:78:BF:4D:0C:01:CE:8D
```

Only official builds receive in-app updates via **Settings → About → Check again**. If you see RYDNEX being sold, please [open an issue](https://github.com/edgarjuvianno/rydnex/issues).

---

## Custom Splash

Show your own picture when RYDNEX starts or when the screen turns on:

1. Open **Settings → Display**.
2. Under **Splash**, tap the **Light** or **Dark** image slot and pick a photo (if you pick only one, it is used for both themes).
3. Tap **Preview** to check it, or **Use default** to restore the RYDNEX artwork.

Photos are center-cropped to fill the landscape cockpit, with the loading bar along the lower right. **Falling petals** adds drifting red petals on top. Custom images survive app updates.

---

## Architecture (4 Gradle Modules)

```text
rydnex/
├── app/                  # Head Unit Launcher & Cockpit UI (id.moto.nav, flavors: rooted / noroot)
├── nav-engine/           # MapLibre, Valhalla JNI, Ferrostar Core, SQLite FTS5/R-Tree, Zstd Pack Manager
├── motolink/             # Phone Companion App (id.moto.link, Android 8.0+ minSdk 26)
├── motolink-protocol/    # Shared BLE Binary Protocol
└── tools/
    ├── map-packer/       # Docker/Python pipeline for 9 Indonesian regional offline map packs
    ├── valhalla-android/ # Dual-ABI Boost 1.86 + Protobuf 25.4 dependency builder for libvalhalla_jni.so
    └── generate_glyphs.py # Offline FreeType SDF glyph PBF generator
```

| Layer | Technology | Key Capabilities |
| :--- | :--- | :--- |
| **Map Rendering** | `org.maplibre.gl:android-sdk-opengl:12.+` | `LocalPmtilesServer` (`127.0.0.1` loopback HTTP Range), `MapLibre.setConnected(true)` offline mode, offline SDF glyphs (`0-255`, `256-511`, `8192-8447`), Google Maps Day/Night styles, `buildings-3d` (`Light map` toggle), NOAA `SolarCalculator` |
| **Offline Routing** | **Valhalla 3.9.3 JNI** (`libvalhalla_jni.so`) | Dual-ABI (`arm64-v8a` & `armeabi-v7a`), `tile_dir` mode, `mjolnir.max_cache_size` (`64 MB` 32-bit / `128 MB` 64-bit), `costing: "motorcycle"` (`use_tolls: 0`), presets (**Fastest**, **Touring**, **Adventure**), `alternates: 2`, `trace_route` GPX map-matching |
| **Turn-by-Turn** | **Ferrostar Core `0.58.0`** (`com.stadiamaps.ferrostar:core`) | Kotlin shim (`FerrostarEngine` + `FerrostarNavigationBridge`), 35 m heading-aware offline reroute, `SpeedLimitLookup`, `SharpBendScanner` (`130–280 m`, `>=115°` hairpins), `CameraDirector` + 60 FPS `LinearInterpolator` puck |
| **Offline Search** | **SQLite 3.55.0** (`FTS5` + `R*Tree`) | Embedded in `libvalhalla_jni.so` (`poi_sqlite_jni.cpp`, `mmap_size=64MB`); `<10 ms` category chips (`poi_rtree`) + prefix BM25+distance (`poi_fts`) |
| **Map Packs** | **Streaming Zstd (`.zst`)** | 1-click 9 Indonesian regional packs (`IslandPackManager` + `AtomicPackInstaller`), 64 KB streaming buffers, HTTP Range resume, SHA-256 verification, `nativeClose()` mmap guard |
| **Voice & ASR** | **Sherpa-ONNX `v1.13.8`** + device ASR | Dual-ABI Piper TTS (`libonnxruntime.so` + `libsherpa-onnx-jni.so`) & offline voice commands (EN / ID) |
| **Companion Relay** | **RYDNEX LINK `v2.1.1`** (`id.moto.link`) | BLE relay for TomTom live traffic/incidents (`TrafficLayerRenderer`), 12-hour rain weather, media, calls, notifications, Smartwatch Turn Alerts, GPX trips, rides, and Find my bike |

---

## Building from Source (`v3.3.2`)

### Prerequisites
- JDK 17, Android SDK (`compileSdk 36`, `minSdk 25`, `targetSdk 36`), NDK `29.0.14206865`, CMake `3.22.1`
- `curl`, `tar`, `cmake`, `ninja`

### Step 1: Fetch Valhalla 3.9.3 & Build Dual-ABI Dependencies (Once)
```bash
bash tools/valhalla-android/fetch_valhalla_src.sh
bash tools/valhalla-android/build_deps.sh
```
This clones Valhalla `3.9.3` (with its 11 runtime submodules) into `nav-engine/src/main/cpp/valhalla-src` and prepares Boost `1.86.0` flattened headers, host `protoc 25.4`, and Android `libprotobuf` (`arm64-v8a` & `armeabi-v7a`, API 24+, `-D_FILE_OFFSET_BITS=64`) under `tools/valhalla-android/deps/`.

### Step 2: Build All 8 Dual-ABI Release Split APKs
`splits.abi` is enabled with `universalApk false` for both `:app` and `:motolink`:
```bash
./gradlew :app:assembleRootedRelease :app:assembleNorootRelease :app:assembleCarRelease :motolink:assembleRelease --console=plain -q
```

**Output APKs:**
- **Head Unit (Rooted):**
  - `app/build/outputs/apk/rooted/release/rooted-RYDNEX-v3.3.2-arm64-v8a.apk`
  - `app/build/outputs/apk/rooted/release/rooted-RYDNEX-v3.3.2-armeabi-v7a.apk`
- **Head Unit (No-Root):**
  - `app/build/outputs/apk/noroot/release/RYDNEX-v3.3.2-arm64-v8a.apk`
  - `app/build/outputs/apk/noroot/release/RYDNEX-v3.3.2-armeabi-v7a.apk`
- **Car Head Unit (`RYDNEX CAR`):**
  - `app/build/outputs/apk/car/release/RYDNEX-CAR-v3.3.2-arm64-v8a.apk`
  - `app/build/outputs/apk/car/release/RYDNEX-CAR-v3.3.2-armeabi-v7a.apk`
- **Phone Companion:**
  - `motolink/build/outputs/apk/release/RYDNEX-LINK-v2.1.1-arm64-v8a.apk`
  - `motolink/build/outputs/apk/release/RYDNEX-LINK-v2.1.1-armeabi-v7a.apk`

---

## Offline Map Pack Pipeline (`tools/map-packer/`)

For full step-by-step instructions (including full Indonesia builds, `.zst` compression, `make_manifest.py`, GitHub Releases `maps-latest` rolling updates, and `world-base.pmtiles` / SDF glyph regeneration), see **[tools/map-packer/README.md](tools/map-packer/README.md)**.

Packs are built once from an OSM `.osm.pbf` extract and split cleanly across **9 Indonesian regions** (`regions.json`: `jawa-barat`, `jawa-tengah`, `jawa-timur`, `bali-nusa`, `sumatera-selatan`, `sumatera-utara`, `kalimantan`, `sulawesi`, `maluku-papua`) so cross-border roads and ferries are never severed:

```bash
bash tools/map-packer/build_pack.sh work/java-latest.osm.pbf jawa-barat,jawa-tengah,jawa-timur
```
