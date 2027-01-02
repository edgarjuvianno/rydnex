# Panduan Pengguna RYDNEX (`v3.3.2` & RYDNEX LINK `v2.1.1`)

[Read this guide in English](USER_GUIDE.md)

**RYDNEX** (`id.moto.nav`) adalah launcher cockpit motor *offline-first* (`823×387dp` landscape) berbasis engine FOSS mandiri (**MapLibre Native + Valhalla Offline + Ferrostar Core + SQLite FTS5/R-Tree**). Hubungkan dengan **RYDNEX LINK** (`id.moto.link`) di HP utama via Bluetooth (BLE) terenkripsi untuk notifikasi, panggilan, cuaca, traffic/insiden TomTom, kirim rute GPX, dan *Find my bike*.

---

## 1. Perangkat Teruji & Memilih APK yang Tepat

**[⬇️ Download APK Resmi Terbaru (GitHub Releases)](https://github.com/edgarjuvianno/rydnex/releases/latest)** · **[Link Langsung 1-Ketuk di README](../README.md#download--apk-selection)**

| Build / Aplikasi | Perangkat Teruji | Kapan Digunakan |
| :--- | :--- | :--- |
| **`RYDNEX-v3.3.2-<abi>.apk`** | Samsung Galaxy S23 FE | Head unit / HP cadangan motor **tanpa root** |
| **`rooted-RYDNEX-v3.3.2-<abi>.apk`** | Asus Zenfone Max Pro M1 (LineageOS) | Head unit motor **rooted** (Magisk, otomasi kunci kontak) |
| **`RYDNEX-CAR-v3.3.2-<abi>.apk`** | Android Car Head Units &amp; HP Dashboard Mobil | Varian **mobil** (`id.moto.nav.car`) dengan rute tol &amp; perawatan mobil |
| **`RYDNEX-LINK-v2.1.1-<abi>.apk`** | Samsung Galaxy S23 FE | **HP utama** Anda (Android 8.0+, `minSdk 26`) |

- Pilih **`arm64-v8a`** untuk HP/head unit 64-bit modern, atau **`armeabi-v7a`** untuk perangkat 32-bit lama.
- **`RYDNEX CAR` (`id.moto.nav.car`):** Dapat dipasang **berdampingan** dengan `RYDNEX` motor (`id.moto.nav`), memakai routing Valhalla `"auto"` dengan preset **`[Via Tol | Non-Tol | Santai]`**, menyediakan chip POI **`Rest Area`** &amp; **`Bengkel Mobil`**, default pengingat oli **`10.000 km / 6 bulan`**, berbagi folder **`Maps`** &amp; **`Voices`** kustom secara instan sambil memisahkan file backup `car_`, serta kompatibel penuh dengan **`RYDNEX LINK`**.
- Semua APK resmi ditandatangani dengan release key RYDNEX (`SHA-256: 07:BC:31:72:29:95:24:F9:AB:95:A2:24:51:C8:4B:A2:95:1D:41:FC:DE:7E:C3:A4:A8:78:BF:4D:0C:01:CE:8D`).

---

## 2. Instalasi Pertama & Catatan Google Play Protect

### Peringatan Google Play Protect "Sensitive Data"
Saat instalasi **pertama kali** lewat Browser, File Manager, atau aplikasi Chat, fitur **Enhanced Fraud Protection** regional Android dapat memunculkan peringatan:

> *"Google Play Protect — App blocked to protect your device — This app can request access to sensitive data..."*

**Penyebab:** `RYDNEX` (untuk kontrol musik) dan `RYDNEX LINK` (untuk meneruskan notifikasi HP ke head unit) mendeklarasikan `NotificationListenerService`. **Update aplikasi di atas versi yang sudah terpasang tidak diblokir.**

**Cara memasang dengan aman:**
1. **Cara A (Langsung di HP):** Buka **Google Play Store** → ketuk **ikon Profil** → **Play Protect** → **⚙️ (Setelan)** → matikan sementara *"Pindai aplikasi dengan Play Protect"* → pasang APK → **segera aktifkan kembali Play Protect** (pemindaian harian tetap bersih).
2. **Cara B (ADB):** Pasang lewat komputer: `adb install -r <nama-file>.apk`.
3. **Tip Android 13+ (Akses Notifikasi):** Jika Android membatasi akses notifikasi untuk APK sideload, buka **Info Aplikasi** (`RYDNEX` atau `RYDNEX LINK`) → ketuk **⋮** (pojok kanan atas) → **Izinkan setelan terbatas (Allow restricted settings)**.

### Transparansi Izin (Apa yang Diakses & TIDAK PERNAH Diakses)
- **Tidak Pernah Diminta (`0` di `AndroidManifest.xml`, terverifikasi Exodus Privacy):** Tanpa akses SMS/OTP (`READ_SMS`/`RECEIVE_SMS`/`SEND_SMS`), tanpa layanan Accessibility/kontrol layar (`BIND_ACCESSIBILITY_SERVICE`), tanpa Kontak/Kamera/Akun (`READ_CONTACTS`/`CAMERA`/`GET_ACCOUNTS`), dan tanpa server cloud, login, maupun analitik (**0 tracker** — data dikirim langsung dari HP ke motor via BLE terenkripsi).
- **Izin Opt-In (semua fitur opsional berawal `OFF`):**
  - **Akses Notifikasi:** Digunakan `RYDNEX` untuk kontrol musik `MediaSession`, dan oleh `RYDNEX LINK` untuk meneruskan **hanya aplikasi yang Anda aktifkan secara manual** (semua aplikasi—termasuk perbankan & email—secara default **OFF**).
  - **Lokasi & Bluetooth:** Navigasi GPS/speedometer offline, area cuaca lokal kasar (`RYDNEX LINK`), dan pairing BLE terenkripsi.
  - **Ekstra Head Unit Opsional (khusus `RYDNEX`, nonaktif hingga diaktifkan):** Mikrofon (hanya saat mengetuk `🎤 Mic`), Riwayat Panggilan (hanya jika *Intercom redial starts voice* diaktifkan), dan Akses Semua File (nonaktif secara default; hanya dipakai jika diizinkan di **Settings → Storage** untuk memindahkan folder data ke luar aplikasi atau ke kartu SD).

### Pengaturan Awal di Head Unit

- **Head Unit Motor / HP Cadangan (`RYDNEX`):**
  1. Buka **Apps (grid) → Settings → Setup**, lalu berikan izin Lokasi (Selalu izinkan), Mikrofon (perintah suara), dan Akses Notifikasi (kontrol musik). Menjadikan **Home screen** (launcher bawaan) bersifat **opsional** (disarankan hanya untuk HP khusus di motor).
  2. Buka **Settings → Maps** dan ketuk **Download** pada region Indonesia yang Anda lewati (unduhan 1-klik `.pmtiles` + `.valhalla.tar.zst` + `.poi.db.zst` dengan dukungan resume).
  3. Buka **Settings → Voice** dan unduh suara Piper TTS offline untuk panduan navigasi.

### Instalasi `RYDNEX CAR` di Head Unit Android Mobil

1. **Pilih `arm64-v8a` vs `armeabi-v7a`:** Head unit octa-core modern (RAM 4–8 GB, mis. `TS10`, `TS18`, `FYT 7862/8581`, Teyes, Orca, Sansui, DHD) memakai **`RYDNEX-CAR-v3.3.2-arm64-v8a.apk`**. Unit quad-core 1–2 GB (`8227L`, `T3L`, `TS7`) sering menjalankan Android 32-bit walau chip-nya 64-bit—jika `arm64-v8a` gagal dengan *"App not installed"*, gunakan **`RYDNEX-CAR-v3.3.2-armeabi-v7a.apk`**.
2. **Pasang lewat Flashdisk USB atau Wi-Fi:** Salin file `.apk` ke flashdisk USB FAT32, colok ke port USB head unit, lalu pasang melalui **File Manager / APK Installer** bawaan (atau unduh langsung lewat browser dengan hotspot HP).
3. **Atur sebagai Aplikasi Navigasi (`NAVI`):** Buka **Car Settings → Navigation → Navigation App** (*Aplikasi Navigasi*) dan pilih **`RYDNEX CAR`** agar tombol fisik/layar **`NAVI`** (serta opsi *"Auto-start Navi on boot"* bila tersedia) membuka `RYDNEX CAR` secara langsung, lalu unduh peta di **Settings → Maps** dan suara Piper di **Settings → Voice**.

> [!CAUTION]
> **JANGAN PERNAH menjadikan `RYDNEX CAR` sebagai Default Home Launcher di Head Unit Android Mobil!**
> Jika Android memunculkan pilihan *"Select a Home app"*, selalu pilih kembali **Car Launcher** bawaan pabrik. (Mode Home Launcher **hanya** untuk HP/tablet cadangan mandiri yang dipasang di dashboard.)
> **Alasannya:** Launcher bawaan head unit mobil menginisialisasi dan menjembatani **MCU controller** kendaraan (Radio FM/AM, routing audio DSP/amplifier, tombol setir / Steering Wheel Control, tampilan CANBUS AC/pintu, kamera mundur/360°, serta Car Settings pabrik). Mengganti launcher bawaan dapat membuat radio/audio/SWC tidak berfungsi atau mengunci akses ke pengaturan pabrik head unit.

<p align="center">
  <img src="screenshots/settings_setup.jpg" width="49%" alt="Settings — Setup" />
  <img src="screenshots/settings_voice.jpg" width="49%" alt="Settings — Voice" />
</p>

---

## 3. Tampilan Full-Map Cockpit HUD &amp; Bento Menu

RYDNEX dirancang layar penuh landscape agar mudah dilihat sekilas dan ramah sarung tangan:

<p align="center">
  <img src="screenshots/home_light.jpg" width="49%" alt="Layar Utama (Light)" />
  <img src="screenshots/home_dark.jpg" width="49%" alt="Layar Utama (Dark)" />
</p>
<p align="center">
  <img src="screenshots/menu.jpg" width="75%" alt="Bento Menu &amp; Daftar Aplikasi" />
</p>

- **Bar Atas `1-Capsule`:** Ketuk **Search places or addresses** untuk mencari offline (`SQLite FTS5` + `R*Tree`) maupun online via `RYDNEX LINK`, atau ketuk **⛽ Fuel** untuk SPBU terdekat secara instan (`<10 ms`).
- **Location Puck 3-Status (kanan bawah peta):**
  1. **Follow** (titik biru terpusat)
  2. **Compass / Heading-Up** (peta berputar mengikuti arah motor)
  3. **Free Pan** (geser peta bebas; ketuk **`➤ Re-centre`** untuk kembali ke posisi motor)
- **Kartu Mengambang Kiri:**
  - **Telemetri & Cuaca:** Kecepatan (`KM/H`), arah kompas, ketinggian, akurasi GPS (`±m`), dan peringatan hujan.
  - **Musik & Notifikasi:** Kontrol pemutar musik serta pratinjau notifikasi/panggilan dari `RYDNEX LINK`.
  - **Jam & Baterai:** Jam, tanggal, baterai head unit, baterai HP, dan sinyal seluler dari `RYDNEX LINK`.
- **Dock Kanan Mengambang:**
  - Ikon cepat **Bluetooth / Files / Settings** (atas)
  - **`🎤 Mic`:** Perintah suara offline
  - **`P` (Park) — Khusus Non-Root:** Tandai/hapus lokasi parkir motor secara manual (*lihat Bagian 4*)
  - **Grid `Apps`:** Membuka Bento **Menu** 2×2 (`Trips`, `Bookmarks`, `Maintenance`, `Trip planner`, `Settings`) beserta 4×3 daftar aplikasi

---

## 4. Tombol `P` (Park) di Non-Root vs. Otomasi Root

- **Pada RYDNEX Non-Root (`RYDNEX-v3.3.2-*.apk`):**
  Tombol manual **`P` (Park)** di dock kanan **hanya muncul saat terhubung ke RYDNEX LINK** lewat Bluetooth. Ketuk `P` saat parkir untuk mengirim koordinat motor ke HP utama untuk fitur **Find my bike** (ketuk `P` lagi saat berangkat untuk menghapus pin).
- **Pada RYDNEX Rooted (`rooted-RYDNEX-v3.3.2-*.apk`):**
  Tombol `P` disembunyikan; RYDNEX mencatat lokasi parkir serta mengatur layar/airplane mode/auto-off secara otomatis lewat **Settings → Ride** saat arus charger/kontak terputus.
- **Pencarian Ketik Saat Jalan (`Settings → Ride / Drive → Di jalan`):**
  Gunakan toggle **Nonaktifkan pencarian saat berkendara / mengemudi** untuk memilih pencarian suara saja saat melaju (default **ON** di Motor) atau tetap izinkan pencarian ketik saat jalan (default **OFF** di `RYDNEX CAR`).

---

## 5. Routing Motor Offline, Navigasi 3D, Tempat Tersimpan &amp; Perintah Suara

<p align="center">
  <img src="screenshots/search.jpg" width="49%" alt="Pencarian Offline &amp; Chip Kategori" />
  <img src="screenshots/route_planning.jpg" width="49%" alt="Perencanaan Rute Motor" />
</p>
<p align="center">
  <img src="screenshots/navigation_3d.jpg" width="49%" alt="Navigasi 3D Aktif" />
  <img src="screenshots/bookmarks.jpg" width="49%" alt="Panel Tempat Tersimpan" />
</p>

### Membuat Rute
1. Ketuk kolom pencarian, ketuk chip kategori (`Fuel`, `Food`, `Café`, `Parking`, `ATM`, `Repair`, `Mosque`, `Toilet`), atau tekan-tahan titik mana saja di peta.
2. Pilih karakter rute motor (**bebas tol** secara default):
   - **Fast** — memprioritaskan jalan utama & waktu tercepat
   - **Touring** — memilih jalur jalan kecil/pemandangan dibanding jalan raya
   - **ADV** — menyertakan jalur tanah/trail petualangan
3. Valhalla menghitung hingga **3 opsi rute** (utama + 2 alternatif) secara 100% offline. Ketuk garis rute alternatif di peta atau kartunya di panel kiri untuk berpindah seketika, lalu ketuk **Start**.

### Navigasi 3D Aktif
- **Ferrostar Core** menjalankan panduan *turn-by-turn* 3D, peringatan batas kecepatan, peringatan tikungan balik tajam / *hairpin* (`130–280 m`, `>=115°`), dan **auto-reroute offline 35 m** yang mempertimbangkan arah hadap motor.
- **Panel Kiri:** Menampilkan manuver berikutnya, jarak, ETA, serta tombol **`[＋ Stop | Mute | ✕]`**.
- **Tempat Tersimpan & Trip Planner:** Buka **Menu → Bookmarks** atau **Trip planner** untuk menampilkan panel mengambang **`★ Saved | Trips`** di atas peta, atau impor rute/track `.gpx` dari Kurviger, Calimoto, maupun `RYDNEX LINK` (`Valhalla trace_route`). Mengetuk baris Trip Planner menampilkan pratinjau rute di peta dan membuka **`Hapus | Ubah | Riding`** (layar `Ubah` memakai satu tombol **`Save trip`**).

<p align="center">
  <img src="screenshots/trip_planner.jpg" width="75%" alt="Trip Planner &amp; Impor GPX" />
</p>

### Perintah Suara (Bahasa Indonesia & Inggris)
Ketuk **`🎤 Mic`** (atau ketuk ganda intercom helm) dengan pengenal suara perangkat offline seperti **FUTO Voice Input**:
- *"Navigasi ke Bandung"*, *"Cari pom bensin"*, *"Bawa saya pulang"*
- *"Navigate to Garut"*, *"Take me home"*, *"Find a gas station"*
- *"Next song"*, *"Pause music"*, *"Open Musicolet"*

---

## 6. Riwayat Perjalanan, Grafik Telemetri &amp; Catatan Servis

- **Riwayat Perjalanan Otomatis (`Menu → Trips`):** Mencatat perjalanan secara otomatis saat kecepatan di atas `10 km/jam` (perjalanan `< 300 m` dilewati) lengkap dengan rekap harian, mingguan, bulanan, total keseluruhan, serta nama jalan `Start → End` secara offline. Ketuk salah satu perjalanan untuk membuka **Trip Detail** berisi peta pratinjau MapLibre offline, **Distance**, **Riding time**, **Average & Top speed**, **Climb**, **Max lean L/R**, dan grafik interaktif **`Speed | Altitude | Lean | Accel`** (menggeser grafik menggerakkan penanda langsung di peta). Ketuk pratinjau peta (atau ikon `⤢`) untuk membuka **peta interaktif offline layar penuh** dengan *pinch zoom*, *pan*, tombol zoom `+`/`−`, dan `Fit` rute.
- **Perawatan & Konsumsi BBM (`Menu → Maintenance`):** Pantau jadwal ganti oli berdasarkan jarak/hari (lengkap dengan indikator pengingat di status bar saat jatuh tempo), catat pengisian bensin (`km/L` atau `L/100 km`), dan simpan riwayat servis.

<p align="center">
  <img src="screenshots/trips.jpg" width="49%" alt="Riwayat Perjalanan" />
  <img src="screenshots/trip_detail.jpg" width="49%" alt="Detail Telemetri Perjalanan &amp; Peta Offline" />
</p>
<p align="center">
  <img src="screenshots/trip_detail_map.jpg" width="49%" alt="Peta Rute Perjalanan Fullscreen Interaktif" />
  <img src="screenshots/maintenance.jpg" width="49%" alt="Catatan Perawatan &amp; Konsumsi BBM" />
</p>

---

## 7. Tampilan, `Light map` &amp; Custom Splash

Buka **Settings → Display**:
- **Theme (`Auto` / `Light` / `Dark`):** Mode `Auto` mengikuti sensor cahaya atau perhitungan matahari terbit/terbenam NOAA (`SolarCalculator`).
- **`Light map`:** Menampilkan jejak bangunan 2D yang rapi tanpa ekstrusi 3D untuk menjaga suhu perangkat tetap dingin di bawah terik matahari.
- **Custom Splash:** Pilih gambar Light/Dark sendiri (misalnya foto motor Anda) dan aktifkan efek **Falling petals**. Gambar tersimpan aman saat update aplikasi.

<p align="center">
  <img src="screenshots/settings_display.jpg" width="56%" alt="Settings — Display &amp; Custom Splash" />
  <img src="screenshots/splash.jpg" width="41%" alt="Custom Cockpit Splash" />
</p>

---

## 8. Menghubungkan HP Utama (`RYDNEX LINK v2.1.1`)

<p align="center">
  <img src="screenshots/settings_phone_link.jpg" width="68%" alt="Settings — Phone Link" />
  <img src="screenshots/link_home.jpg" width="29%" alt="RYDNEX LINK v2.1.1 — Tab Bike" />
</p>
<p align="center">
  <img src="screenshots/link_map.jpg" width="23%" alt="RYDNEX LINK — Peta 2D Light Layar Penuh" />
  <img src="screenshots/link_rides.jpg" width="23%" alt="RYDNEX LINK — Daftar Rides Radar" />
  <img src="screenshots/link_notifications.jpg" width="23%" alt="RYDNEX LINK — Notifikasi" />
  <img src="screenshots/link_settings.jpg" width="23%" alt="RYDNEX LINK — Setelan &amp; Relay" />
</p>

1. Pasang `RYDNEX-LINK-v2.1.1-<abi>.apk` di HP utama (Android 8.0+).
2. Buka `RYDNEX LINK`, berikan izin Bluetooth/Nearby Devices, dan pasangkan dengan head unit.
3. Gunakan tata letak 3 tab (**Bike**, **Rides**, dan **Settings & Relay**) dan aktifkan hanya fitur yang Anda butuhkan:
   - **Notifikasi & Panggilan:** Pencarian aplikasi satu baris dengan filter **`All | On (N)`**, ikon aplikasi, isi pesan, dan banner panggilan masuk/WhatsApp
   - **Cuaca & TomTom Traffic:** Prakiraan hujan 12 jam serta aliran macet & peringatan penutupan jalan/insiden langsung di peta head unit
   - **Send Trip / Pull Rides:** Bagikan lokasi dari Google Maps atau kirim rute `.gpx` ke motor (`RYDNEX LINK` menunggu konfirmasi eksekusi nyata dari `RYDNEX` sebelum menampilkan sukses/gagal); tarik rekaman perjalanan ke HP dengan thumbnail Cockpit Radar Grid
   - **Peta Parkir Layar Penuh & Find Phone:** Buka peta 2D Light layar penuh untuk melihat lokasi parkir motor lengkap dengan catatan & foto opsional, atau bunyikan HP dari cockpit

### Turn-by-Turn di Smartwatch (Tanpa Aplikasi Jam · 0 Tracker)

<p align="center">
  <img src="screenshots/link_settings.jpg" width="30%" alt="RYDNEX LINK — Setelan SMARTWATCH" />
  <img src="screenshots/link_smartwatch.png" width="34%" alt="Pop-Up Turn-by-Turn di Smartwatch" />
</p>

Terima getaran arah belokan langsung di pergelangan tangan pada smartwatch atau smartband apa pun tanpa memasang aplikasi tambahan di jam:

1. **Cara Kerja Koneksi (Topologi):**
   ```text
   RYDNEX (Head Unit) ──BLE──▶ RYDNEX LINK (HP Utama) ──Bluetooth Jam──▶ Smartwatch
   ```
   **Smartwatch tetap terhubung ke HP Utama seperti biasa — jangan menghubungkan jam ke head unit `RYDNEX`.** HP Utama cukup disimpan di saku/tas (notifikasi memakai channel senyap `1 ms` tanpa suara speaker maupun getaran mengganggu di HP).
2. **Aktifkan `RYDNEX LINK` di Aplikasi Pendamping Jam:**
   - **Huawei (Watch GT 3–5, Watch 3/4/Ultimate, Fit 2/3, Band 8–10):** `Huawei Health → Devices → [Jam Anda] → Notifications → ON → aktifkan RYDNEX LINK = ON`
   - **Wear OS (Galaxy Watch 4–7/Ultra, Pixel Watch, Xiaomi Watch 2, TicWatch, OnePlus Watch 2):** `Galaxy Wearable → Watch settings → Notifications → App notifications → RYDNEX LINK = ON` *(atau `Pixel Watch / Wear OS → Notifications → From phone apps → RYDNEX LINK = ON`)*
   - **Amazfit (Zepp OS):** `Zepp → Device → Notifications and Reminders → App Alerts → Manage apps → RYDNEX LINK = ON`
   - **Xiaomi / Redmi:** `Mi Fitness → Device → App notifications → RYDNEX LINK = ON`
   - **Garmin:** `Garmin Connect → More (⋯) → Settings → Notifications → App Notifications → RYDNEX LINK = ON`
3. **Atur di `RYDNEX LINK` → `Settings & Relay` → `SMARTWATCH`:**
   - **Alert timing (Jarak Getar):** Pilih **`Standard (250 m + 50 m)`** (ancang-ancang + eksekusi belokan), **`Touring (400 m + 70 m)`** (peringatan lebih awal di jalan cepat), atau **`Compact (70 m only)`** (1× getar untuk dalam kota). Notifikasi otomatis terhapus 6 detik setelah belokan lewat atau navigasi selesai.
   - **Watch display (Gaya Tampilan):** Pilih **`Wear OS`** (ikon panah vektor `largeIcon` tanpa emoji ganda), **`Huawei / Zepp`** (menambahkan panah emoji), atau **`ASCII`** (`<<` / `>>`) untuk smartband lama.
4. **Uji dengan `Test Watch`:** Pastikan jam berada di **layar utama (*watchface*)** dan mode **Do Not Disturb (DND) mati**, lalu ketuk **`Test Watch`** pada kartu `SMARTWATCH` untuk memastikan jam bergetar dan menampilkan pop-up belokan.

---

## 9. Peta Offline, Penyimpanan &amp; Update

<p align="center">
  <img src="screenshots/settings.jpg" width="49%" alt="Settings — Peta Offline Indonesia" />
  <img src="screenshots/settings_storage.jpg" width="49%" alt="Settings — Penyimpanan &amp; Folder Lokasi Data" />
</p>
<p align="center">
  <img src="screenshots/settings_storage_actions.jpg" width="49%" alt="Settings — Modal Isi Folder &amp; Pindah Folder Data" />
  <img src="screenshots/settings_about.jpg" width="49%" alt="Settings — About &amp; Telemetri Perangkat" />
</p>

- **Maps (`Settings → Maps`):** Unduh, perbarui, atau hapus 9 paket regional Indonesia. Saat tersambung Wi-Fi dan tidak sedang berkendara, RYDNEX dapat memperbarui region yang berubah secara otomatis di latar belakang.
- **Storage &amp; `FOLDER LOKASI DATA` (`Settings → Storage`):**
  - **Kartu Ringkasan 1-Kolom:** Pantau pemakaian ruang `Maps`, `Voices`, `Trips & logs`, dan `Temp cache`, lengkap dengan pill sisa penyimpanan perangkat (`bebas`) dan tombol pill `Clear temp cache`.
  - **Manajer `FOLDER LOKASI DATA`:** Menampilkan 6 kategori terpisah (`Maps`, `Voices`, `Trips`, `Places`, `Trip plans`, `Maintenance`) dengan badge status (`INTERNAL`, `KUSTOM`, `SD LEPAS`) serta dialog `Aksi` (`Isi folder`, `Hapus data`, dan `Pindahkan folder` lewat pemilih folder sistem Android).
  - **Kepemilikan Eksplisit User (Tanpa Folder Otomatis):** Memberi izin `Allow storage access` tidak pernah membuat folder eksternal atau memindahkan file diam-diam; semua kategori tetap di penyimpanan internal aplikasi sampai Anda memindahkannya. Setelah uninstall → install ulang, aplikasi mulai bersih di penyimpanan internal dan mengadopsi/mengimpor data lama saat kategori diarahkan kembali ke folder kustom Anda. `world-base.pmtiles` bawaan selalu tersimpan di internal aplikasi.
  - **Berbagi Lintas Aplikasi (`RYDNEX` + `RYDNEX CAR`) &amp; Keamanan Kartu SD:** Mengarahkan `Maps` atau `Voices` di kedua aplikasi ke folder kustom yang sama langsung berbagi peta/suara (`0 MB` unduh ulang), sementara `Trips`, `Places`, `Trip plans`, dan `Maintenance` memisahkan backup `RYDNEX CAR` dengan prefiks `car_` agar log motor dan mobil tidak bercampur. Kartu SD eksternal menonaktifkan `mmap` SQLite (`PRAGMA mmap_size=0`) untuk mencegah crash `SIGBUS` dan kembali aman ke penyimpanan internal bila kartu SD terlepas.
- **Update Aplikasi (`Settings → About → Check again`):** Mengecek rilis resmi `v3.x` terbaru di GitHub Releases. Versi rooted memasang update otomatis; versi non-rooted membuka installer Android.
