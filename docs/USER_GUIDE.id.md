# Panduan Pengguna RYDNEX (`v3.0.1` & RYDNEX LINK `v1.12.4`)

[Read this guide in English](USER_GUIDE.md)

**RYDNEX** (`id.moto.nav`) adalah launcher cockpit motor *offline-first* (`823×387dp` landscape) berbasis engine FOSS mandiri (**MapLibre Native + Valhalla Offline + Ferrostar Core + SQLite FTS5/R-Tree**). Hubungkan dengan **RYDNEX LINK** (`id.moto.link`) di HP utama via Bluetooth (BLE) terenkripsi untuk notifikasi, panggilan, cuaca, traffic/insiden TomTom, kirim rute GPX, dan *Find my bike*.

---

## 1. Perangkat Teruji & Memilih APK yang Tepat

| Build / Aplikasi | Perangkat Teruji | Kapan Digunakan |
| :--- | :--- | :--- |
| **`RYDNEX-v3.0.1-<abi>.apk`** | Samsung Galaxy S23 FE | Head unit / HP cadangan **tanpa root** |
| **`rooted-RYDNEX-v3.0.1-<abi>.apk`** | Asus Zenfone Max Pro M1 (LineageOS) | Head unit **rooted** (Magisk, otomasi kunci kontak) |
| **`RYDNEX-LINK-v1.12.4-<abi>.apk`** | Samsung Galaxy S23 FE | **HP utama** Anda (Android 12+, `minSdk 31`) |

- Pilih **`arm64-v8a`** untuk HP/head unit 64-bit modern, atau **`armeabi-v7a`** untuk perangkat 32-bit lama.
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

### Pengaturan Awal di Head Unit
1. Jadikan **RYDNEX** sebagai aplikasi Home (launcher) bawaan.
2. Buka **Apps (grid) → Settings → Setup**, lalu berikan izin Lokasi (Selalu izinkan), Mikrofon (perintah suara), dan Akses Notifikasi (kontrol musik).
3. Buka **Settings → Maps** dan ketuk **Download** pada region Indonesia yang Anda lewati (unduhan 1-klik `.pmtiles` + `.valhalla.tar.zst` + `.poi.db.zst` dengan dukungan resume).
4. Buka **Settings → Voice** dan unduh suara Piper TTS offline untuk panduan navigasi.

---

## 3. Tampilan Cockpit Option C Full-Map HUD

RYDNEX dirancang layar penuh landscape agar mudah dilihat sekilas dan ramah sarung tangan:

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
  - **Grid `Apps`:** Akses Trips, Maintenance, Bookmarks, Trip Planner, Settings, dan hingga **6 aplikasi favorit**

---

## 4. Tombol `P` (Park) di Non-Root vs. Otomasi Root

- **Pada RYDNEX Non-Root (`RYDNEX-v3.0.1-*.apk`):**
  Tombol manual **`P` (Park)** di dock kanan **hanya muncul saat terhubung ke RYDNEX LINK** lewat Bluetooth. Ketuk `P` saat parkir untuk mengirim koordinat motor ke HP utama untuk fitur **Find my bike** (ketuk `P` lagi saat berangkat untuk menghapus pin).
- **Pada RYDNEX Rooted (`rooted-RYDNEX-v3.0.1-*.apk`):**
  Tombol `P` disembunyikan; RYDNEX mencatat lokasi parkir secara otomatis saat arus charger/kontak terputus.

---

## 5. Routing Motor Offline, Navigasi 3D & Perintah Suara

### Membuat Rute
1. Ketuk kolom pencarian, ketuk chip kategori (`Fuel`, `Food`, `Parking`, `ATM`, `Repair`, `Mosque`, `Toilet`), atau tekan-tahan titik mana saja di peta.
2. Pilih karakter rute motor (**bebas tol** secara default):
   - **Fast** — memprioritaskan jalan utama & waktu tercepat
   - **Touring** — memilih jalur jalan kecil/pemandangan dibanding jalan raya
   - **ADV** — menyertakan jalur tanah/trail petualangan
3. Valhalla menghitung hingga **3 opsi rute** (utama + 2 alternatif) secara 100% offline. Ketuk garis rute alternatif di peta atau kartunya di panel kiri untuk berpindah seketika, lalu ketuk **Start**.

### Navigasi 3D Aktif
- **Ferrostar Core** menjalankan panduan *turn-by-turn* 3D, peringatan batas kecepatan, peringatan tikungan tajam (`100–320 m`, `>55°`), dan **auto-reroute offline 35 m** yang mempertimbangkan arah hadap motor.
- **Panel Kiri:** Menampilkan manuver berikutnya, jarak, ETA, serta tombol **`[＋ Stop | Mute | ✕]`**.
- **Impor GPX:** Impor rute/track `.gpx` dari Kurviger, Calimoto, atau `RYDNEX LINK`; Valhalla `trace_route` mencocokkan track ke jalan nyata menjadi instruksi *turn-by-turn*.

### Perintah Suara (Bahasa Indonesia & Inggris)
Ketuk **`🎤 Mic`** (atau ketuk ganda intercom helm) dengan pengenal suara perangkat offline seperti **FUTO Voice Input**:
- *"Navigasi ke Bandung"*, *"Cari pom bensin"*, *"Bawa saya pulang"*
- *"Navigate to Garut"*, *"Take me home"*, *"Find a gas station"*
- *"Next song"*, *"Pause music"*, *"Open Musicolet"*

---

## 6. Tampilan, `Light map` & Custom Splash

Buka **Settings → Display**:
- **Theme (`Auto` / `Light` / `Dark`):** Mode `Auto` mengikuti sensor cahaya atau perhitungan matahari terbit/terbenam NOAA (`SolarCalculator`).
- **`Light map`:** Menampilkan jejak bangunan 2D yang rapi tanpa ekstrusi 3D untuk menjaga suhu perangkat tetap dingin di bawah terik matahari.
- **Custom Splash:** Pilih gambar Light/Dark sendiri (misalnya foto motor Anda) dan aktifkan efek **Falling petals**. Gambar tersimpan aman saat update aplikasi.

---

## 7. Menghubungkan HP Utama (`RYDNEX LINK v1.12.4`)

1. Pasang `RYDNEX-LINK-v1.12.4-<abi>.apk` di HP utama (Android 12+).
2. Buka `RYDNEX LINK`, berikan izin Bluetooth/Nearby Devices, dan pasangkan dengan head unit.
3. Aktifkan hanya fitur yang Anda butuhkan:
   - **Notifikasi & Panggilan:** Ikon aplikasi, isi pesan, dan banner panggilan masuk/WhatsApp
   - **Cuaca & TomTom Traffic:** Prakiraan hujan 12 jam serta aliran macet & peringatan penutupan jalan/insiden langsung di peta head unit
   - **Online Search Relay:** Melengkapi hasil pencarian offline `FTS5` saat HP memiliki internet
   - **Send Trip / Pull Rides:** Bagikan lokasi dari Google Maps atau kirim rute `.gpx` ke motor; tarik rekaman perjalanan ke HP
   - **Find My Bike / Find Phone:** Navigasi jalan kaki menuju lokasi parkir motor, atau bunyikan HP dari cockpit

---

## 8. Peta Offline, Penyimpanan & Update

- **Maps (`Settings → Maps`):** Unduh, perbarui, atau hapus 9 paket regional Indonesia. Saat tersambung Wi-Fi dan tidak sedang berkendara, RYDNEX dapat memperbarui region yang berubah secara otomatis di latar belakang.
- **Storage (`Settings → Storage`):** Pantau pemakaian ruang Maps, Voices, Trips & logs, Temp cache, dan Backup dengan tombol `Clear cache`, `Clear log`, dan `Clear backup`.
- **Update Aplikasi (`Settings → About → Check again`):** Mengecek rilis resmi `v3.0.x` terbaru di GitHub Releases. Versi rooted memasang update otomatis; versi non-rooted membuka installer Android.
