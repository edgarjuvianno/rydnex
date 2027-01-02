# RYDNEX User Guide (`v3.3.2` & RYDNEX LINK `v2.1.1`)

[Baca panduan ini dalam Bahasa Indonesia](USER_GUIDE.id.md)

**RYDNEX** (`id.moto.nav`) is an offline-first motorcycle cockpit launcher (`823×387dp` landscape) powered by a 100% FOSS standalone stack (**MapLibre Native + Offline Valhalla + Ferrostar Core + SQLite FTS5/R-Tree**). Pair it with **RYDNEX LINK** (`id.moto.link`) on your main phone over encrypted Bluetooth (BLE) for notifications, calls, live weather, TomTom traffic/incidents, GPX trip sending, and *Find my bike*.

---

## 1. Tested Devices & Choosing the Right APK

**[⬇️ Download Latest Official APKs (GitHub Releases)](https://github.com/edgarjuvianno/rydnex/releases/latest)** · **[1-Tap Direct Links in README](../README.md#download--apk-selection)**

| Build / App | Tested Device | When to Use |
| :--- | :--- | :--- |
| **`RYDNEX-v3.3.2-<abi>.apk`** | Samsung Galaxy S23 FE | Standard / **non-rooted** motorcycle head unit or spare phone |
| **`rooted-RYDNEX-v3.3.2-<abi>.apk`** | Asus Zenfone Max Pro M1 (LineageOS) | **Rooted** (Magisk) motorcycle head unit with ignition automation |
| **`RYDNEX-CAR-v3.3.2-<abi>.apk`** | Android Car Head Units &amp; Dashboard Phones | **Car** variant (`id.moto.nav.car`) with toll-road routing &amp; car maintenance |
| **`RYDNEX-LINK-v2.1.1-<abi>.apk`** | Samsung Galaxy S23 FE | Your **main phone** (Android 8.0+, `minSdk 26`) |

- Choose **`arm64-v8a`** for modern 64-bit phones/head units, or **`armeabi-v7a`** for older 32-bit hardware.
- **`RYDNEX CAR` (`id.moto.nav.car`):** Can be installed **side-by-side** with motorcycle `RYDNEX` (`id.moto.nav`), uses Valhalla `"auto"` routing with **`[Via Toll | No Toll | Scenic]`** presets, adds **`Rest Area`** &amp; **`Car Repair`** POI chips, defaults oil reminders to **`10,000 km / 6 months`**, shares custom **`Maps`** &amp; **`Voices`** folders seamlessly while isolating `car_` backup files, and works seamlessly with **`RYDNEX LINK`**.
- All official APKs are signed with the RYDNEX release key (`SHA-256: 07:BC:31:72:29:95:24:F9:AB:95:A2:24:51:C8:4B:A2:95:1D:41:FC:DE:7E:C3:A4:A8:78:BF:4D:0C:01:CE:8D`).

---

## 2. First-Time Installation & Google Play Protect Notice

### Google Play Protect "Sensitive Data" Notice
On first-time sideloads from a browser, file manager, or chat app, Android's regional **Enhanced Fraud Protection** may display:

> *"Google Play Protect — App blocked to protect your device — This app can request access to sensitive data..."*

**Why this appears:** `RYDNEX` (for Music Controls) and `RYDNEX LINK` (for forwarding phone notifications to your head unit) declare `NotificationListenerService`. **In-place updates are not blocked.**

**How to install cleanly:**
1. **Method A (On-device):** Open **Google Play Store** → tap your **Profile icon** → **Play Protect** → **⚙️ (Settings)** → temporarily turn **OFF** *"Scan apps with Play Protect"* → install the APK → **immediately turn Play Protect back ON** (daily Play Protect scans remain clean).
2. **Method B (ADB):** Install from a computer via `adb install -r <apk-filename>.apk`.
3. **Android 13+ Notification Access:** If Android restricts Notification Access when enabling Music Controls or Notification Relay, open **Settings → Apps → RYDNEX (or RYDNEX LINK) → ⋮ (top-right) → Allow restricted settings**.

### Permission Transparency (What RYDNEX Can & Never Accesses)
- **Never Requested (`0` in `AndroidManifest.xml`, verified by Exodus Privacy):** No SMS/OTP (`READ_SMS`/`RECEIVE_SMS`/`SEND_SMS`), no Accessibility/screen-control service (`BIND_ACCESSIBILITY_SERVICE`), no Contacts/Camera/Accounts (`READ_CONTACTS`/`CAMERA`/`GET_ACCOUNTS`), and no cloud server, login, or analytics (**0 trackers** — data travels directly phone-to-bike over encrypted BLE).
- **Opt-In Permissions (all optional features start `OFF`):**
  - **Notification Access:** Used by `RYDNEX` for `MediaSession` Music Controls, and by `RYDNEX LINK` to forward **only the specific apps you manually switch ON** (every app—including banking & email—starts **OFF** by default).
  - **Location & Bluetooth:** Offline GPS navigation/speedometer, coarse local weather area (`RYDNEX LINK`), and encrypted BLE pairing.
  - **Optional Head-Unit Extras (`RYDNEX` only, off until enabled):** Microphone (only while tapping `🎤 Mic`), Call Log (only if *Intercom redial starts voice* is enabled), and All-Files Access (off by default; used only if granted in **Settings → Storage** to move data folders outside the app or to an SD card).

### Initial Setup on the Head Unit

- **Motorcycle Head Unit / Spare Phone (`RYDNEX`):**
  1. Open **Apps (grid) → Settings → Setup** and grant Location (Always), Microphone (for voice commands), and Notification access (for Music Controls). Setting **Home screen** (default launcher) is **optional** (recommended only on dedicated motorcycle mounts).
  2. Open **Settings → Maps** and tap **Download** on the Indonesian regions you ride in (1-click `.pmtiles` + `.valhalla.tar.zst` + `.poi.db.zst` download with resume support).
  3. Open **Settings → Voice** and download an offline Piper voice for turn-by-turn guidance.

### Installing `RYDNEX CAR` on Android Car Head Units

1. **Choose `arm64-v8a` vs `armeabi-v7a`:** Modern octa-core head units (4–8 GB RAM, e.g., `TS10`, `TS18`, `FYT 7862/8581`, Teyes, Orca, Sansui, DHD) use **`RYDNEX-CAR-v3.3.2-arm64-v8a.apk`**. Entry-level 1–2 GB quad-core units (`8227L`, `T3L`, `TS7`) often run a 32-bit Android OS even on 64-bit chips—if `arm64-v8a` fails with *"App not installed"*, use **`RYDNEX-CAR-v3.3.2-armeabi-v7a.apk`**.
2. **Install via USB Flash Drive or Wi-Fi:** Copy the `.apk` onto a FAT32 USB flash drive, plug it into the head unit's USB port, and install via the built-in **File Manager / APK Installer** (or download directly in the head unit's browser via phone hotspot).
3. **Bind to the Head Unit `NAVI` Setting:** Open **Car Settings → Navigation → Navigation App** and choose **`RYDNEX CAR`** to bind your physical/on-screen **`NAVI`** button (and optional *"Auto-start Navi on boot"*), then download your offline map packs in **Settings → Maps** and a Piper voice in **Settings → Voice**.

> [!CAUTION]
> **NEVER set `RYDNEX CAR` as the Default Home Launcher on an Android Car Head Unit!**
> If Android asks *"Select a Home app"*, always keep your factory **Car Launcher** selected. (Home Launcher mode is **only** for standalone spare phones or tablets mounted on a dashboard.)
> **Why:** Factory Car Head Unit launchers initialize and bridge the vehicle's hardware **MCU controller** (FM/AM Radio, DSP/amplifier audio routing, Steering Wheel Controls / SWC, CANBUS AC/door overlays, 360°/reverse camera UI hooks, and factory Car Settings). Replacing the factory launcher can break radio/audio/SWC or lock you out of factory head-unit settings.

<p align="center">
  <img src="screenshots/settings_setup.jpg" width="49%" alt="Settings — Setup" />
  <img src="screenshots/settings_voice.jpg" width="49%" alt="Settings — Voice" />
</p>

---

## 3. Full-Map Cockpit HUD &amp; Bento Menu

RYDNEX uses a full-bleed landscape cockpit designed for gloved operation:

<p align="center">
  <img src="screenshots/home_light.jpg" width="49%" alt="Home Screen (Light)" />
  <img src="screenshots/home_dark.jpg" width="49%" alt="Home Screen (Dark)" />
</p>
<p align="center">
  <img src="screenshots/menu.jpg" width="75%" alt="Bento Menu &amp; App Drawer" />
</p>

- **Top `1-Capsule` Bar:** Tap **Search places or addresses** to search offline (`SQLite FTS5` + `R*Tree`) or online via `RYDNEX LINK`, or tap **⛽ Fuel** for instant nearest gas stations (`<10 ms`).
- **Seamless 3-State Location Puck (bottom-right of map):**
  1. **Follow** (centered blue dot)
  2. **Compass / Heading-Up** (rotates map to your riding direction)
  3. **Free Pan** (drag the map freely; tap **`➤ Re-centre`** to snap back)
- **Floating Left Pods:**
  - **Telemetry & Weather Card:** Speed (`KM/H`), compass heading, altitude, GPS accuracy (`±m`), and current weather/rain alert.
  - **Music & Notifications Card:** Media playback controls and incoming phone notifications/calls from `RYDNEX LINK`.
  - **Clock & Battery Pod:** Time, date, head-unit battery, phone battery, and cellular signal from `RYDNEX LINK`.
- **Floating Right Dock:**
  - **Bluetooth / Files / Settings** quick icons (top)
  - **`🎤 Mic`:** Trigger offline voice commands
  - **`P` (Park) — Non-Rooted Only:** Manually mark or clear your parked bike location (*see Section 4*)
  - **`Apps` Grid:** Open the 2×2 Bento **Menu** (`Trips`, `Bookmarks`, `Maintenance`, `Trip planner`, `Settings`) alongside your 4×3 App Drawer

---

## 4. Non-Rooted `P` (Park) Button vs. Rooted Ignition Parking

- **On Non-Rooted RYDNEX (`RYDNEX-v3.3.2-*.apk`):**
  The manual **`P` (Park)** button in the right dock **only appears when connected to RYDNEX LINK** over Bluetooth. Tap `P` when you park to send your motorcycle's coordinates to your main phone for **Find my bike** (tap `P` again when you return to clear the pin).
- **On Rooted RYDNEX (`rooted-RYDNEX-v3.3.2-*.apk`):**
  The `P` button is hidden; RYDNEX automatically records your parking spot and manages screen/airplane/power sleep via **Settings → Ride** when ignition/charger power is cut.
- **Typing Search While Moving (`Settings → Ride / Drive → On the road`):**
  Use **Disable search while riding / driving** to switch between voice-only search while moving (default **ON** on Motorcycle) and allowing full keyboard search while moving (default **OFF** on `RYDNEX CAR`).

---

## 5. Offline Motorcycle Routing, 3D Navigation, Saved Places &amp; Voice

<p align="center">
  <img src="screenshots/search.jpg" width="49%" alt="Offline Search &amp; Category Chips" />
  <img src="screenshots/route_planning.jpg" width="49%" alt="Motorcycle Route Planning" />
</p>
<p align="center">
  <img src="screenshots/navigation_3d.jpg" width="49%" alt="Active 3D Navigation" />
  <img src="screenshots/bookmarks.jpg" width="49%" alt="Saved Places Panel" />
</p>

### Planning a Route
1. Tap the search bar, tap a category chip (`Fuel`, `Food`, `Café`, `Parking`, `ATM`, `Repair`, `Mosque`, `Toilet`), or long-press any point on the map.
2. In the route panel, choose a motorcycle preset (**no tolls** by default):
   - **Fast** — prioritizes main roads and speed
   - **Touring** — prefers scenic backroads over highways
   - **ADV** — includes unpaved trails and adventure routes
3. Valhalla calculates up to **3 route options** (primary + 2 alternates) completely offline. Tap any alternate route line on the map or its card in the left panel to switch instantly, then tap **Start**.

### Active 3D Navigation
- **Ferrostar Core** drives turn-by-turn guidance with 3D perspective, speed limit warnings, fold-back hairpin lookahead alerts (`130–280 m`, `>=115°`), and automatic **35 m heading-aware offline rerouting** if you take a detour.
- **Left Pod:** Displays next maneuver, distance, ETA, and **`[＋ Stop | Mute | ✕]`** controls.
- **Saved Places & Trip Planner:** Open **Menu → Bookmarks** or **Trip planner** for the floating **`★ Saved | Trips`** panel over the map, or import `.gpx` routes/tracks from Kurviger, Calimoto, or `RYDNEX LINK` (`Valhalla trace_route` map-matching). Tapping a Trip Planner row previews the route on the map and expands **`Delete | Edit | Ride`** (`Edit` uses a single **`Save trip`** button).

<p align="center">
  <img src="screenshots/trip_planner.jpg" width="75%" alt="Trip Planner &amp; GPX Import" />
</p>

### Voice Commands (English & Bahasa Indonesia)
Tap **`🎤 Mic`** (or double-tap your helmet intercom) using an offline device speech recognizer such as **FUTO Voice Input**:
- *"Navigate to Garut"*, *"Take me home"*, *"Find a gas station"*
- *"Navigasi ke Bandung"*, *"Cari pom bensin"*, *"Bawa saya pulang"*
- *"Next song"*, *"Pause music"*, *"Open Musicolet"*

---

## 6. Ride History, Telemetry Charts &amp; Maintenance Log

- **Automatic Ride History (`Menu → Trips`):** Automatically records rides above `10 km/h` (trips `< 300 m` are skipped) with daily, weekly, monthly, and all-time totals and offline `Start → End` street names. Tap any ride to open **Trip Detail** with an offline MapLibre preview map, **Distance**, **Riding time**, **Average & Top speed**, **Climb**, **Max lean L/R**, and interactive **`Speed | Altitude | Lean | Accel`** charts (scrubbing the chart moves a live marker on the map). Tap the map preview (or its `⤢` expand icon) to open a **fullscreen interactive offline map** with pinch zoom, pan, `+`/`−` zoom buttons, and `Fit` route bounds.
- **Maintenance & Fuel Log (`Menu → Maintenance`):** Track oil-change intervals by distance/days (with a persistent status-bar check-engine reminder when due), log refuels (`km/L` or `L/100 km`), and record service notes.

<p align="center">
  <img src="screenshots/trips.jpg" width="49%" alt="Recorded Ride History" />
  <img src="screenshots/trip_detail.jpg" width="49%" alt="Ride Telemetry Detail &amp; Offline Map Preview" />
</p>
<p align="center">
  <img src="screenshots/trip_detail_map.jpg" width="49%" alt="Fullscreen Interactive Offline Trip Map" />
  <img src="screenshots/maintenance.jpg" width="49%" alt="Maintenance &amp; Fuel Economy Log" />
</p>

---

## 7. Display, `Light map` &amp; Custom Splash

Open **Settings → Display**:
- **Theme (`Auto` / `Light` / `Dark`):** `Auto` follows your light sensor or NOAA sunrise/sunset calculation (`SolarCalculator`).
- **`Light map`:** Keeps clean 2D building footprints without 3D extrusion to reduce GPU load and keep your device cool in direct sunlight.
- **Custom Splash:** Pick custom Light/Dark photos (e.g. your motorcycle) and toggle **Falling petals**. Images survive app updates.

<p align="center">
  <img src="screenshots/settings_display.jpg" width="56%" alt="Settings — Display &amp; Custom Splash" />
  <img src="screenshots/splash.jpg" width="41%" alt="Custom Cockpit Splash" />
</p>

---

## 8. Connecting Your Main Phone (`RYDNEX LINK v2.1.1`)

<p align="center">
  <img src="screenshots/settings_phone_link.jpg" width="68%" alt="Settings — Phone Link" />
  <img src="screenshots/link_home.jpg" width="29%" alt="RYDNEX LINK v2.1.1 — Bike Tab" />
</p>
<p align="center">
  <img src="screenshots/link_map.jpg" width="23%" alt="RYDNEX LINK — Fullscreen 2D Light Map" />
  <img src="screenshots/link_rides.jpg" width="23%" alt="RYDNEX LINK — Rides Radar List" />
  <img src="screenshots/link_notifications.jpg" width="23%" alt="RYDNEX LINK — Notifications" />
  <img src="screenshots/link_settings.jpg" width="23%" alt="RYDNEX LINK — Settings &amp; Relay" />
</p>

1. Install `RYDNEX-LINK-v2.1.1-<abi>.apk` on your main phone (Android 8.0+).
2. Open `RYDNEX LINK`, grant Bluetooth/Nearby Devices, and pair with your head unit.
3. Navigate the 3-tab layout (**Bike**, **Rides**, and **Settings & Relay**) and toggle only the features you want:
   - **Notifications & Calls:** Single-row app search with **`All | On (N)`** filter, app icons, message previews, and incoming/WhatsApp call banners
   - **Weather & TomTom Traffic:** 12-hour rain forecast plus live traffic flow & road-closure/incident alerts rendered on the head unit map
   - **Send Trip / Pull Rides:** Share places from Google Maps or send `.gpx` routes to the bike (`RYDNEX LINK` waits for real execution confirmation from `RYDNEX` before showing success or errors); pull recorded rides back to your phone with Cockpit Radar Grid thumbnails
   - **Fullscreen Parked-Bike Map & Find Phone:** Open the edge-to-edge 2D Light map to inspect or walk back to your parked motorcycle with optional notes & photos, or ring your phone from the cockpit

### Smartwatch Turn Alerts (Zero Watch App · 0 Trackers)

<p align="center">
  <img src="screenshots/link_settings.jpg" width="30%" alt="RYDNEX LINK — SMARTWATCH Settings" />
  <img src="screenshots/link_smartwatch.png" width="34%" alt="Smartwatch Turn-by-Turn Alert Pop-Up" />
</p>

Receive wrist vibrations for upcoming turns on any smartwatch or smartband without installing a separate watch app:

1. **Connection Topology:**
   ```text
   RYDNEX (Head Unit) ──BLE──▶ RYDNEX LINK (Main Phone) ──Watch Bluetooth──▶ Smartwatch
   ```
   **Keep your smartwatch paired to your main phone as usual — never pair the watch to the head unit.** Your main phone can stay in your pocket or tank bag (alerts use a silent `1 ms` micro-flag channel with zero phone speaker sound).
2. **Enable `RYDNEX LINK` in Your Watch Companion App:**
   - **Huawei (Watch GT 3–5, Watch 3/4/Ultimate, Fit 2/3, Band 8–10):** `Huawei Health → Devices → [Your Watch] → Notifications → ON → toggle RYDNEX LINK = ON`
   - **Wear OS (Galaxy Watch 4–7/Ultra, Pixel Watch, Xiaomi Watch 2, TicWatch, OnePlus Watch 2):** `Galaxy Wearable → Watch settings → Notifications → App notifications → RYDNEX LINK = ON` *(or `Pixel Watch / Wear OS → Notifications → From phone apps → RYDNEX LINK = ON`)*
   - **Amazfit (Zepp OS):** `Zepp → Device → Notifications and Reminders → App Alerts → Manage apps → RYDNEX LINK = ON`
   - **Xiaomi / Redmi:** `Mi Fitness → Device → App notifications → RYDNEX LINK = ON`
   - **Garmin:** `Garmin Connect → More (⋯) → Settings → Notifications → App Notifications → RYDNEX LINK = ON`
3. **Configure in `RYDNEX LINK` → `Settings & Relay` → `SMARTWATCH`:**
   - **Alert timing:** Pick **`Standard (250 m + 50 m)`** (advance lane warning + turn execution), **`Touring (400 m + 70 m)`** (earlier highway notice), or **`Compact (70 m only)`** (single city alert). Notifications auto-clear 6 seconds after the turn or when navigation ends.
   - **Watch display:** Choose **`Wear OS`** (renders the vector maneuver `largeIcon` without duplicate title emoji), **`Huawei / Zepp`** (adds emoji arrows), or **`ASCII`** (`<<` / `>>`) for older non-emoji bands.
4. **Verify with `Test Watch`:** Keep your watch on its **main watchface** with **Do Not Disturb (DND) OFF**, then tap **`Test Watch`** in the `SMARTWATCH` card to confirm instant wrist vibration and pop-up display.

---

## 9. Offline Maps, Storage &amp; Updates

<p align="center">
  <img src="screenshots/settings.jpg" width="49%" alt="Settings — Offline Indonesia Maps" />
  <img src="screenshots/settings_storage.jpg" width="49%" alt="Settings — Storage &amp; Data Folder Locations" />
</p>
<p align="center">
  <img src="screenshots/settings_storage_actions.jpg" width="49%" alt="Settings — Data Folder Contents &amp; Move Folder Modal" />
  <img src="screenshots/settings_about.jpg" width="49%" alt="Settings — About &amp; Device Telemetry" />
</p>

- **Maps (`Settings → Maps`):** Download, update, or remove any of the 9 Indonesian regional packs. When Wi-Fi is connected and you are not riding, RYDNEX can auto-update changed regions safely in the background.
- **Storage &amp; Data Folder Locations (`Settings → Storage`):**
  - **1-Column Summary Card:** Inspect space used by `Maps`, `Voices`, `Trips & logs`, and `Temp cache`, plus available device storage (`free` pill) and a 1-tap `Clear temp cache` pill.
  - **`Data folder locations` Manager:** Lists 6 independent categories (`Maps`, `Voices`, `Trips`, `Places`, `Trip plans`, `Maintenance`) with status badges (`INTERNAL`, `CUSTOM`, `SD UNMOUNTED`) and an `Actions` dialog (`Folder contents`, `Delete data`, and `Move folder` via Android's native folder picker).
  - **Explicit User Ownership (Zero Auto-Created Folders):** Granting `Allow storage access` never creates external folders or moves files automatically; every category remains in `Internal app storage` until you explicitly move it. After uninstall → reinstall, the app starts clean in internal storage and adopts/imports existing data when you point a category back to your custom folder. Bundled `world-base.pmtiles` always stays inside internal app storage.
  - **Cross-App Sharing (`RYDNEX` + `RYDNEX CAR`) &amp; SD Card Safety:** Pointing `Maps` or `Voices` in both apps to the same custom folder shares offline maps/voices immediately (`0 MB` re-download), while `Trips`, `Places`, `Trip plans`, and `Maintenance` isolate `RYDNEX CAR` backups with a `car_` filename prefix so logs never mix. Removable SD cards automatically disable SQLite `mmap` (`PRAGMA mmap_size=0`) against `SIGBUS` crashes and fall back safely to internal storage if unmounted.
- **App Updates (`Settings → About → Check again`):** Checks GitHub Releases for newer official `v3.x` builds. Rooted builds install silently; non-rooted builds open Android's package installer.
