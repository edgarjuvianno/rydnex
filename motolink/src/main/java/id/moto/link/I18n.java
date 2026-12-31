package id.moto.link;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/// English/Indonesian UI text. English strings are the keys; a missing key shows the English text.
final class I18n
{
  private static final String PREFS = "language";
  private static final String KEY = "indonesian";
  private static final Map<String, String> ID = new HashMap<>();
  private static boolean sIndonesian;

  static
  {
    ID.put("Online data",
           "Data online");
    ID.put("With your own TomTom API key, LINK fetches traffic and online place search for RYDNEX over "
           + "this phone's mobile data. Without a key, online features stay off. The key is stored only "
           + "on this phone and is never sent to the head unit. If the monthly TomTom limit runs out, "
           + "online features pause until it resets.",
           "Dengan API key TomTom milikmu sendiri, LINK mengambil data traffic dan pencarian tempat "
           + "online untuk RYDNEX lewat mobile data HP ini. Tanpa key, fitur online tetap mati. Key "
           + "hanya tersimpan di HP ini dan tidak pernah dikirim ke head unit. Kalau limit bulanan "
           + "TomTom habis, fitur online berhenti sampai limit reset.");
    ID.put("TomTom API key", "API key TomTom");
    ID.put("Save key", "Simpan key");
    ID.put("Test key", "Tes key");
    ID.put("Remove key", "Hapus key");
    ID.put("Enter a key first.", "Masukkan key dulu.");
    ID.put("Limit reached — online features paused until ", "Limit habis — fitur online berhenti sampai ");
    ID.put("No key saved — online features off", "Belum ada key — fitur online mati");
    ID.put("Key saved", "Key tersimpan");
    ID.put("Testing…", "Sedang mengetes…");
    ID.put("Key works ✓", "Key berfungsi ✓");
    ID.put("Key rejected — check the key.", "Key ditolak — periksa kembali key-nya.");
    ID.put("Couldn't reach TomTom — check mobile data.",
           "Tidak bisa menghubungi TomTom — periksa mobile data.");
    ID.put("Parked bike", "Motor terparkir");
    ID.put("Ride route", "Rute perjalanan");
    ID.put("Rides",
           "Perjalanan");
    ID.put("Loading rides…",
           "Memuat perjalanan…");
    ID.put("No rides yet.",
           "Belum ada perjalanan.");
    ID.put("Connect to RYDNEX to see its rides.",
           "Hubungkan ke RYDNEX untuk melihat perjalanannya.");
    ID.put("Not connected: showing the last list.",
           "Tidak terhubung: menampilkan daftar terakhir.");
    ID.put("This week",
           "Minggu ini");
    ID.put("This month",
           "Bulan ini");
    ID.put("All time",
           "Sepanjang waktu");
    ID.put(" ride",
           " perjalanan");
    ID.put(" rides",
           " perjalanan");
    ID.put("On phone",
           "Di HP");
    ID.put("Ride",
           "Detail perjalanan");
    ID.put("Downloading from RYDNEX…",
           "Mengunduh dari RYDNEX…");
    ID.put("RYDNEX no longer has this ride.",
           "RYDNEX sudah tidak menyimpan perjalanan ini.");
    ID.put("Connect to RYDNEX to download this ride.",
           "Hubungkan ke RYDNEX untuk mengunduh perjalanan ini.");
    ID.put("Distance",
           "Jarak");
    ID.put("Moving",
           "Bergerak");
    ID.put("Average",
           "Rata-rata");
    ID.put("Top speed",
           "Kecepatan tertinggi");
    ID.put("Climb",
           "Tanjakan");
    ID.put("Max lean",
           "Kemiringan maks");
    ID.put("Speed",
           "Kecepatan");
    ID.put("Altitude",
           "Ketinggian");
    ID.put("Recorded before RYDNEX 2.7: the route is rough.",
           "Direkam sebelum RYDNEX 2.7: rute kasar.");
    ID.put("Save GPX",
           "Simpan GPX");
    ID.put("Open GPX",
           "Buka GPX");
    ID.put("Share",
           "Bagikan");
    ID.put("Could not save the file.",
           "Gagal menyimpan file.");
    ID.put("Saved in Downloads/RYDNEX",
           "Disimpan di Downloads/RYDNEX");
    ID.put("Rides on RYDNEX ›",
           "Perjalanan di RYDNEX ›");
    ID.put("Bike",
           "Motor");
    ID.put("Riding",
           "Sedang jalan");
    ID.put("Parked ",
           "Diparkir ");
    ID.put("Parked just now",
           "Baru saja diparkir");
    ID.put("May be outdated",
           "Mungkin sudah lama");
    ID.put("RYDNEX hasn't sent a newer position since then.",
           "RYDNEX belum mengirim posisi yang lebih baru sejak itu.");
    ID.put("Walk to bike",
           "Jalan ke motor");
    ID.put("Note",
           "Catatan");
    ID.put("Photo",
           "Foto");
    ID.put("GPS was lost ",
           "GPS hilang ");
    ID.put("from here: probably indoors.",
           "dari sini: kemungkinan di dalam gedung.");
    ID.put("Parking note",
           "Catatan parkir");
    ID.put("Where exactly? Level, pillar, row…",
           "Tepatnya di mana? Lantai, pilar, baris…");
    ID.put("Take photo",
           "Ambil foto");
    ID.put("Choose photo",
           "Pilih foto");
    ID.put("Saved ",
           "Disimpan ");
    ID.put("Edit",
           "Ubah");
    ID.put("Delete",
           "Hapus");
    ID.put("Tap again to delete",
           "Ketuk lagi untuk menghapus");
    ID.put("Remember where I parked",
           "Ingat tempat parkir saya");
    ID.put("No permission needed",
           "Tanpa izin");
    ID.put("Keeps the spot where RYDNEX last saw your bike, so you can walk back to it.",
           "Menyimpan lokasi terakhir motor dilihat RYDNEX, supaya Anda bisa jalan kembali ke sana.");
    ID.put("✓Only the last parking spot is kept, on this phone",
           "✓Hanya lokasi parkir terakhir yang disimpan, di HP ini");
    ID.put("✓A note and photo are optional and stay here",
           "✓Catatan dan foto bersifat opsional dan tetap di sini");
    ID.put("✕Nothing is sent anywhere",
           "✕Tidak ada yang dikirim ke mana pun");
    ID.put("On",
           "Aktif");
    ID.put("h",
           "j");
    ID.put("min",
           "mnt");
    ID.put("avg",
           "rata-rata");
    ID.put("max",
           "maks");
    ID.put(" Last: ",
           " Terakhir: ");
    ID.put(" allowed",
           " diizinkan");
    ID.put(" app on",
           " aplikasi nyala");
    ID.put(" apps on",
           " aplikasi nyala");
    ID.put(" charging",
           " mengisi");
    ID.put(" days ago",
           " hari lalu");
    ID.put(" for this phone's location",
           " untuk lokasi ponsel ini");
    ID.put(" forgot this phone",
           " melupakan ponsel ini");
    ID.put(" from this phone and from Android's Bluetooth list, so ",
           " dari ponsel ini dan dari daftar Bluetooth Android, jadi ");
    ID.put(" h ago",
           " jam lalu");
    ID.put(" head units",
           " head unit");
    ID.put(" is available",
           " tersedia");
    ID.put(" is not nearby",
           " tidak di dekat");
    ID.put(" kept",
           " tetap");
    ID.put(" min ago",
           " mnt lalu");
    ID.put("%d min ago",
           "%d menit lalu");
    ID.put("1 hour ago",
           "1 jam lalu");
    ID.put("%d hours ago",
           "%d jam lalu");
    ID.put("1 day ago",
           "kemarin");
    ID.put("%d days ago",
           "%d hari lalu");
    ID.put("a week ago",
           "seminggu lalu");
    ID.put("%d weeks ago",
           "%d minggu lalu");
    ID.put(" named stop",
           " pemberhentian bernama");
    ID.put(" named stops",
           " pemberhentian bernama");
    ID.put(" not accepted",
           " tidak diterima");
    ID.put(" open Settings → Phone link, pick this ",
           " buka Pengaturan → Tautan ponsel, pilih ");
    ID.put(" refused this phone. On ",
           " menolak ponsel ini. Di ");
    ID.put(" route points → ",
           " titik rute → ");
    ID.put(" routes is sent.",
           " rute yang dikirim.");
    ID.put(" sent today",
           " terkirim hari ini");
    ID.put(" stop → ",
           " pemberhentian → ");
    ID.put(" stops → ",
           " pemberhentian → ");
    ID.put(" the route on the track.",
           " rute di jalur.");
    ID.put(" via point keeps",
           " titik via tetap");
    ID.put(" via points keep",
           " titik via tetap");
    ID.put(" waiting",
           " menunggu");
    ID.put(" was removed",
           " dicabut");
    ID.put(" · RYDNEX ",
           " · RYDNEX ");
    ID.put(" · tap Update to download from GitHub",
           " · ketuk Perbarui untuk mengunduh dari GitHub");
    ID.put(" · none paired yet",
           " · belum ada yang dipasangkan");
    ID.put(" · pairing…",
           " · memasangkan…");
    ID.put("+  Add head unit",
           "+  Tambah head unit");
    ID.put(", this app v",
           ", aplikasi ini v");
    ID.put(". Save or ride it from the head unit.",
           ". Simpan atau jalankan dari head unit.");
    ID.put(". Update the older one.",
           ". Perbarui yang lebih lama.");
    ID.put("1 head unit",
           "1 head unit");
    ID.put("1Tap Open app info below",
           "1Ketuk Buka info aplikasi di bawah");
    ID.put("2Tap ⋮ in the top corner → Allow restricted settings",
           "2Ketuk ⋮ di pojok atas → Izinkan setelan terbatas");
    ID.put("3Come back and turn the feature on again",
           "3Kembali lalu nyalakan fitur ini lagi");
    ID.put("Accept",
           "Terima");
    ID.put("Allow",
           "Izinkan");
    ID.put("Allowed",
           "Diizinkan");
    ID.put("Android blocked this for now",
           "Android memblokir ini untuk sementara");
    ID.put("approximate",
           "perkiraan");
    ID.put("Approximate location",
           "Lokasi perkiraan");
    ID.put("Apps",
           "Aplikasi");
    ID.put("Apps installed outside the Play Store need one extra step before notification access can be turned on.",
           "Aplikasi yang dipasang di luar Play Store butuh satu langkah tambahan sebelum akses notifikasi bisa dinyalakan.");
    ID.put("Back",
           "Kembali");
    ID.put("Bluetooth is off",
           "Bluetooth mati");
    ID.put("Bluetooth refused to pair. Try again.",
           "Bluetooth menolak memasangkan. Coba lagi.");
    ID.put("Can't read this file",
           "File ini tidak bisa dibaca");
    ID.put("Can't send",
           "Tidak bisa mengirim");
    ID.put("Cancel",
           "Batal");
    ID.put("Check",
           "Cek");
    ID.put("Checking…",
           "Memeriksa…");
    ID.put("Close",
           "Tutup");
    ID.put("Connect now",
           "Hubungkan");
    ID.put("Connected",
           "Terhubung");
    ID.put("Connecting",
           "Menghubungkan");
    ID.put("Connects to whichever RYDNEX is on nearby. If two are on, the one used last wins.",
           "Terhubung ke RYDNEX mana pun yang menyala di dekat. Jika dua menyala, yang terakhir dipakai menang.");
    ID.put("Continue",
           "Lanjut");
    ID.put("Couldn't check. Are you online?",
           "Gagal memeriksa. Apakah Anda online?");
    ID.put("Couldn't find a location in this link",
           "Lokasi tidak ditemukan di tautan ini");
    ID.put("Couldn't open the pairing dialog.",
           "Dialog pemasangan tidak bisa dibuka.");
    ID.put("Couldn't read the selected device.",
           "Perangkat yang dipilih tidak bisa dibaca.");
    ID.put("Done",
           "Selesai");
    ID.put("End",
           "Akhir");
    ID.put("Features · off until you turn them on",
           "Fitur · mati sampai Anda menyalakannya");
    ID.put("File too large (max 5 MB)",
           "File terlalu besar (maks 5 MB)");
    ID.put("Find phone",
           "Cari ponsel");
    ID.put("Finding the location…",
           "Mencari lokasi…");
    ID.put("Forget",
           "Lupakan");
    ID.put("Forget ",
           "Lupakan ");
    ID.put("Forget removes ",
           "Lupakan menghapus ");
    ID.put("Forgot this phone",
           "Melupakan ponsel ini");
    ID.put("Forgotten",
           "Dilupakan");
    ID.put("Forward notifications & calls",
           "Teruskan notifikasi & panggilan");
    ID.put("Found it",
           "Ketemu");
    ID.put("From GPX",
           "Dari GPX");
    ID.put("Full-screen alarm over lock screen",
           "Alarm layar penuh di atas layar kunci");
    ID.put("Getting the weather…",
           "Mengambil cuaca…");
    ID.put("Head unit ",
           "Head unit ");
    ID.put("Head units",
           "Head unit");
    ID.put("Hide message text",
           "Sembunyikan isi pesan");
    ID.put("Keeps a quiet notification while RYDNEX is connected, so you see the link at a glance.",
           "Menjaga satu notifikasi senyap selama RYDNEX terhubung, agar status tautan terlihat sekilas.");
    ID.put("Last seen ",
           "Terakhir terlihat ");
    ID.put("Last seen riding ",
           "Terakhir terlihat berkendara ");
    ID.put("Lets RYDNEX ring this phone at full volume, even on silent, until you find it.",
           "Memungkinkan RYDNEX membunyikan ponsel ini dengan volume penuh, bahkan saat senyap, sampai ketemu.");
    ID.put("Link status",
           "Status tautan");
    ID.put("Loading apps…",
           "Memuat aplikasi…");
    ID.put("Looking for RYDNEX…",
           "Mencari RYDNEX…");
    ID.put("Low-priority ones stay on the phone",
           "Yang prioritas rendah tetap di ponsel");
    ID.put("Navigate",
           "Navigasi");
    ID.put("Nearby devices",
           "Perangkat di sekitar");
    ID.put("Needed",
           "Diperlukan");
    ID.put("Needs notification access",
           "Butuh akses notifikasi");
    ID.put("No app matches “",
           "Tidak ada aplikasi cocok “");
    ID.put("No apps switched on yet",
           "Belum ada aplikasi yang dinyalakan");
    ID.put("No head unit",
           "Tidak ada head unit");
    ID.put("No head unit paired yet.",
           "Belum ada head unit yang dipasangkan.");
    ID.put("No route in this file",
           "Tidak ada rute di file ini");
    ID.put("Not accepted",
           "Tidak diterima");
    ID.put("Not connected now: it is sent when this head unit connects.",
           "Belum terhubung: akan dikirim saat head unit ini terhubung.");
    ID.put("Not now",
           "Nanti saja");
    ID.put("Not paired",
           "Belum dipasangkan");
    ID.put("Not seen yet",
           "Belum terlihat");
    ID.put("Not seen yet.",
           "Belum terlihat.");
    ID.put("Notification while connected",
           "Notifikasi saat terhubung");
    ID.put("Notifications",
           "Notifikasi");
    ID.put("OK",
           "OK");
    ID.put("Off",
           "Mati");
    ID.put("Off · allow notification access below",
           "Mati · izinkan akses notifikasi di bawah");
    ID.put("On RYDNEX open Settings → Phone link → Pair a phone, then tap Pair here.",
           "Di RYDNEX buka Pengaturan → Tautan ponsel → Pasangkan ponsel, lalu ketuk Pasangkan di sini.");
    ID.put("On the head unit: Settings → Phone link → + Pair a phone.",
           "Di head unit: Pengaturan → Tautan ponsel → + Pasangkan ponsel.");
    ID.put("Only apps switched on are sent, calls included. Calls from the Phone app always come through.",
           "Hanya aplikasi yang dinyalakan yang dikirim, termasuk panggilan. Panggilan dari aplikasi Telepon selalu diteruskan.");
    ID.put("Only the first of ",
           "Hanya yang pertama dari ");
    ID.put("Open app info",
           "Buka info aplikasi");
    ID.put("PIN typed ✓\nOn RYDNEX, tap Pair when Android asks.",
           "PIN diketik ✓\nDi RYDNEX, ketuk Pasangkan saat Android bertanya.");
    ID.put("Pair",
           "Pasangkan");
    ID.put("Pair here.",
           "Pasangkan di sini.");
    ID.put("Pair with RYDNEX",
           "Pasangkan dengan RYDNEX");
    ID.put("Pairing closed on RYDNEX",
           "Pemasangan ditutup di RYDNEX");
    ID.put("Pairing didn't finish",
           "Pemasangan belum selesai");
    ID.put("Pairing was cancelled or the codes didn't match. Try again.",
           "Pemasangan dibatalkan atau kodenya tidak cocok. Coba lagi.");
    ID.put("Pairing with RYDNEX",
           "Memasangkan dengan RYDNEX");
    ID.put("Pairing · %d:%02d",
           "Memasangkan · %d:%02d");
    ID.put("Pick another .gpx file.",
           "Pilih file .gpx lain.");
    ID.put("Pick another file",
           "Pilih file lain");
    ID.put("Places",
           "Tempat");
    ID.put("RYDNEX",
           "RYDNEX");
    ID.put("RYDNEX LINK ",
           "RYDNEX LINK ");
    ID.put("RYDNEX connected",
           "RYDNEX terhubung");
    ID.put("RYDNEX didn't answer Android's pairing prompt in time. Open Pair a phone on RYDNEX again, then try.",
           "RYDNEX tidak menjawab permintaan pemasangan Android tepat waktu. Buka Pasangkan ponsel di RYDNEX lagi, lalu coba.");
    ID.put("RYDNEX is looking for this phone",
           "RYDNEX sedang mencari ponsel ini");
    ID.put("RYDNEX not found. Is it in pairing mode and nearby?",
           "RYDNEX tidak ditemukan. Apakah dalam mode pemasangan dan berada di dekat?");
    ID.put("RYDNEX removed this phone. On RYDNEX open Settings → Phone link → Pair a phone, then tap ",
           "RYDNEX mencabut ponsel ini. Di RYDNEX buka Pengaturan → Tautan ponsel → Pasangkan ponsel, lalu ketuk ");
    ID.put("RYDNEX shows only the app and sender",
           "RYDNEX hanya menampilkan aplikasi dan pengirim");
    ID.put("RYDNEX speaks protocol v",
           "RYDNEX memakai protokol v");
    ID.put("RYDNEX uses another phone. On RYDNEX open Settings → Phone link, tap Use next to ",
           "RYDNEX memakai ponsel lain. Di RYDNEX buka Pengaturan → Tautan ponsel, ketuk Pakai di sebelah ");
    ID.put("Reading the file…",
           "Membaca file…");
    ID.put("Rename",
           "Ganti nama");
    ID.put("Rename head unit",
           "Ganti nama head unit");
    ID.put("Ringing at full volume · stops in %d:%02d",
           "Berbunyi volume penuh · berhenti dalam %d:%02d");
    ID.put("Save",
           "Simpan");
    ID.put("Save place",
           "Simpan tempat");
    ID.put("Search apps",
           "Cari aplikasi");
    ID.put("Seen ",
           "Terlihat ");
    ID.put("Send a .gpx route to RYDNEX.",
           "Kirim rute .gpx ke RYDNEX.");
    ID.put("Send to",
           "Kirim ke");
    ID.put("Send to ",
           "Kirim ke ");
    ID.put("Send to RYDNEX",
           "Kirim ke RYDNEX");
    ID.put("Send trip",
           "Kirim perjalanan");
    ID.put("Sends by itself when it connects. Cancel in LINK → Trips.",
           "Terkirim sendiri saat terhubung. Batalkan di LINK → Perjalanan.");
    ID.put("Sends when RYDNEX connects",
           "Terkirim saat RYDNEX terhubung");
    ID.put("Sent to RYDNEX",
           "Terkirim ke RYDNEX");
    ID.put("Sent ✓",
           "Terkirim ✓");
    ID.put("%s is on %s. Save or ride it from the head unit.",
           "%s sudah ada di %s. Simpan atau jalankan dari head unit.");
    ID.put("Shared place",
           "Tempat dibagikan");
    ID.put("Show",
           "Tampilkan");
    ID.put("Show on map",
           "Tampilkan di peta");
    ID.put("Shows messages and incoming calls from apps you pick on RYDNEX.",
           "Menampilkan pesan dan panggilan masuk dari aplikasi pilihan Anda di RYDNEX.");
    ID.put("Shows the forecast and rain alerts for where you are on RYDNEX.",
           "Menampilkan prakiraan dan peringatan hujan di lokasi Anda pada RYDNEX.");
    ID.put("Skip silent notifications",
           "Lewati notifikasi senyap");
    ID.put("Start",
           "Awal");
    ID.put("This head unit runs an older RYDNEX. Update it to 1.12 or newer to receive trips.",
           "Head unit ini memakai RYDNEX versi lama. Perbarui ke 1.12 atau lebih baru untuk menerima perjalanan.");
    ID.put("This is not a GPX file",
           "Ini bukan file GPX");
    ID.put("This phone stops connecting to it. Pair it again to use it.",
           "Ponsel ini berhenti terhubung ke sana. Pasangkan lagi untuk memakainya.");
    ID.put("To connect to RYDNEX",
           "Untuk terhubung ke RYDNEX");
    ID.put("To send a place, tap Share in your maps app and pick RYDNEX LINK.",
           "Untuk mengirim tempat, ketuk Bagikan di aplikasi peta Anda lalu pilih RYDNEX LINK.");
    ID.put("Too many wrong PINs. On the head unit, tap + Pair a phone again for a new PIN.",
           "Terlalu banyak PIN salah. Di head unit, ketuk + Pasangkan ponsel lagi untuk PIN baru.");
    ID.put("Trip",
           "Perjalanan");
    ID.put("Trips",
           "Perjalanan");
    ID.put("Try again",
           "Coba lagi");
    ID.put("Turn Bluetooth on first.",
           "Nyalakan Bluetooth dulu.");
    ID.put("Turn Bluetooth on to link with RYDNEX.",
           "Nyalakan Bluetooth untuk menautkan dengan RYDNEX.");
    ID.put("Turn on",
           "Nyalakan");
    ID.put("Turned off · ",
           "Dimatikan · ");
    ID.put("Type the PIN from RYDNEX",
           "Ketik PIN dari RYDNEX");
    ID.put("Up to date",
           "Sudah terbaru");
    ID.put("Update",
           "Perbarui");
    ID.put("Opening in your browser — tap the downloaded file to install it.",
           "Dibuka di browser — ketuk file yang terunduh untuk memasangnya.");
    ID.put("Update needed",
           "Perlu pembaruan");
    ID.put("Updated ",
           "Diperbarui ");
    ID.put("Updating…",
           "Memperbarui…");
    ID.put("Uses another phone",
           "Memakai ponsel lain");
    ID.put("Version ",
           "Versi ");
    ID.put("Waiting",
           "Menunggu");
    ID.put("Waiting for ",
           "Menunggu ");
    ID.put("Weather",
           "Cuaca");
    ID.put("Weather on RYDNEX",
           "Cuaca di RYDNEX");
    ID.put("Wrong PIN. Check the head unit and try again.",
           "PIN salah. Periksa head unit lalu coba lagi.");
    ID.put("\nConnects by itself when the bike is on.",
           "\nTerhubung sendiri saat motor menyala.");
    ID.put("\nRYDNEX ",
           "\nRYDNEX ");
    ID.put("exact pin",
           "titik tepat");
    ID.put("full-screen alarm",
           "alarm layar penuh");
    ID.put("just now",
           "baru saja");
    ID.put("notification access",
           "akses notifikasi");
    ID.put("pairing again asks for the 6-digit code.",
           "pemasangan ulang meminta kode 6 digit.");
    ID.put("phone and tap Use this phone.",
           "ponsel lalu ketuk Pakai ponsel ini.");
    ID.put("sent ",
           "terkirim ");
    ID.put("since ",
           "sejak ");
    ID.put("this phone, then Connect now. If that doesn't help, pair again.",
           "ponsel ini, lalu Hubungkan. Jika tidak membantu, pasangkan lagi.");
    ID.put("waiting for RYDNEX",
           "menunggu RYDNEX");
    ID.put("✓Approximate location: Android asks once",
           "✓Lokasi perkiraan: Android bertanya sekali");
    ID.put("✓Full-screen alarm: shows over the lock screen",
           "✓Alarm layar penuh: tampil di atas layar kunci");
    ID.put("✓Notification access: Android will open its settings page",
           "✓Akses notifikasi: Android akan membuka halaman setelannya");
    ID.put("✓Notifications: Android asks once",
           "✓Notifikasi: Android bertanya sekali");
    ID.put("✓Only apps you switch on are sent, and only to your RYDNEX",
           "✓Hanya aplikasi yang Anda nyalakan yang dikirim, dan hanya ke RYDNEX Anda");
    ID.put("✓The forecast is fetched for your rough area, not your exact spot",
           "✓Prakiraan diambil untuk area kasar Anda, bukan titik tepat");
    ID.put("✕No sound and no pop-ups",
           "✕Tanpa suara dan tanpa pop-up");
    ID.put("✕Nothing leaves the phone except to your head unit",
           "✕Tidak ada yang keluar dari ponsel selain ke head unit Anda");
    ID.put("✕Only your paired RYDNEX can ring it",
           "✕Hanya RYDNEX yang dipasangkan yang bisa membunyikannya");
    ID.put("✕Your location is never stored or sent to RYDNEX",
           "✕Lokasi Anda tidak pernah disimpan atau dikirim ke RYDNEX");
    ID.put("Clear",
           "Cerah");
    ID.put("Partly cloudy",
           "Cerah berawan");
    ID.put("Cloudy",
           "Berawan");
    ID.put("Fog",
           "Berkabut");
    ID.put("Drizzle",
           "Gerimis");
    ID.put("Rain",
           "Hujan");
    ID.put("Snow",
           "Salju");
    ID.put("Thunderstorm",
           "Badai petir");
    ID.put("Rain now",
           "Hujan sekarang");
    ID.put("Rain around",
           "Hujan sekitar");
    ID.put("Language",
           "Bahasa");
    ID.put("Send GPX to RYDNEX",
           "Kirim GPX ke RYDNEX");
    ID.put("On · ",
           "Nyala · ");
    ID.put("location",
           "lokasi");
    ID.put("notifications",
           "notifikasi");
    ID.put("Tap Found it to stop the sound",
           "Ketuk Ketemu untuk menghentikan suara");
    ID.put("Connected to ",
           "Terhubung ke ");
    ID.put("Update RYDNEX LINK or RYDNEX",
           "Perbarui RYDNEX LINK atau RYDNEX");
    ID.put("Looking for ",
           "Mencari ");
    ID.put("Appearance",
           "Tampilan");
    ID.put("Theme",
           "Tema");
    ID.put("Auto",
           "Otomatis");
    ID.put("Light",
           "Terang");
    ID.put("Dark",
           "Gelap");
    ID.put("Settings",
           "Setelan");
    ID.put("Live relay",
           "Relai langsung");
    ID.put("Traffic & weather",
           "Lalu lintas & cuaca");
    ID.put("Send GPX / Place",
           "Kirim GPX / Tempat");
    ID.put("Share from Maps or .gpx",
           "Bagikan dari Peta atau .gpx");
    ID.put("Bike rides",
           "Perjalanan motor");
    ID.put("All",
           "Semua");
    ID.put("On",
           "Nyala");
    ID.put("apps allowed · banking stays off",
           "aplikasi diizinkan · perbankan tetap mati");
    ID.put("Search installed apps…",
           "Cari aplikasi terpasang…");
    ID.put("Manage",
           "Kelola");
    ID.put("Switch ›",
           "Ganti ›");
    ID.put("Paired head units",
           "Head unit terpasang");
    ID.put("Connected · Encrypted BLE",
           "Terhubung · BLE Terenkripsi");
    ID.put("Peak ",
           "Puncak ");
    ID.put("Max ",
           "Maks ");
    ID.put("Share GPX",
           "Bagikan GPX");
    ID.put("Edit note / photo",
           "Ubah catatan / foto");
    ID.put("GPX route",
           "Rute GPX");
    ID.put("Send a .gpx file",
           "Kirim file .gpx");
    ID.put("Pick a .gpx route or track (up to 5 MB) for RYDNEX. If RYDNEX is offline, LINK queues it and sends automatically when connected.",
           "Pilih rute atau jejak .gpx (maks 5 MB) untuk RYDNEX. Jika RYDNEX offline, LINK mengantrekannya dan mengirim otomatis saat terhubung.");
    ID.put("Choose .gpx file",
           "Pilih file .gpx");
    ID.put("From Maps app",
           "Dari aplikasi Peta");
    ID.put("Share a place from Maps",
           "Bagikan tempat dari Peta");
    ID.put("In Google Maps or any map app, tap Share → Send to RYDNEX to navigate, preview on map, or save the pin.",
           "Di Google Maps atau aplikasi peta lain, ketuk Bagikan → Kirim ke RYDNEX untuk navigasi, pratinjau di peta, atau simpan pin.");
    ID.put("Add note",
           "Tambah catatan");
    ID.put("Note",
           "Catatan");
    ID.put("Note & photo",
           "Catatan & foto");
    ID.put("Photo",
           "Foto");
    ID.put("Parking photo saved",
           "Foto parkir tersimpan");
    ID.put("Live traffic",
           "Lalu lintas langsung");
    ID.put("No key saved — live traffic off",
           "Belum ada kunci — lalu lintas langsung mati");
    ID.put("Limit reached — live traffic paused until ",
           "Batas tercapai — lalu lintas langsung dijeda sampai ");
    ID.put("With your own TomTom API key, LINK fetches live traffic flow and road incidents for RYDNEX over this phone's mobile data. Without a key, live traffic stays off. The key is stored only on this phone and is never sent to the head unit. If the monthly TomTom limit runs out, live traffic pauses until it resets.",
           "Dengan kunci API TomTom Anda sendiri, LINK mengambil arus lalu lintas langsung dan insiden jalan untuk RYDNEX lewat data seluler ponsel ini. Tanpa kunci, lalu lintas langsung tetap mati. Kunci hanya disimpan di ponsel ini dan tidak pernah dikirim ke head unit. Jika batas bulanan TomTom habis, lalu lintas langsung dijeda sampai direset.");
    ID.put("Re-center",
           "Pusatkan ulang");
    ID.put("Fit route",
           "Paskan rute");
    ID.put("this week",
           "minggu ini");
    ID.put("Week",
           "Minggu");
    ID.put("Month",
           "Bulan");
    ID.put("Settings & Relay",
           "Setelan & Relay");
    ID.put("Features",
           "Fitur");
    ID.put("Parked · ",
           "Parkir · ");
    ID.put("Watch turn alerts",
           "Notifikasi belokan jam tangan");
    ID.put("Mirrors active RYDNEX turn-by-turn cues to your smartwatch. Turn on RYDNEX LINK in Huawei Health, Zepp, Mi Fitness, or Garmin Connect (Wear OS mirrors automatically).",
           "Meneruskan arah belokan aktif RYDNEX ke jam tangan Anda. Nyalakan RYDNEX LINK di Huawei Health, Zepp, Mi Fitness, atau Garmin Connect (Wear OS otomatis).");
    ID.put("Mirror turn alerts on your smartwatch (Huawei Health, Zepp, Mi Fitness, Garmin, Wear OS)",
           "Cerminkan arahan belokan ke jam tangan pintar Anda (Huawei Health, Zepp, Mi Fitness, Garmin, Wear OS)");
    ID.put("Navigation source",
           "Sumber navigasi");
    ID.put("RYDNEX Only",
           "RYDNEX Saja");
    ID.put("RYDNEX + Phone Maps",
           "RYDNEX + Peta Ponsel");
    ID.put("Notification access",
           "Akses notifikasi");
    ID.put("Needed to mirror Google Maps & Waze",
           "Diperlukan untuk mencerminkan Google Maps & Waze");
    ID.put("Alert timing",
           "Jarak peringatan");
    ID.put("250 m & 50 m (Recommended)",
           "250 m & 50 m (Disarankan)");
    ID.put("400 m & 70 m (Early)",
           "400 m & 70 m (Lebih awal)");
    ID.put("70 m only (Minimal)",
           "70 m saja (Minimal)");
    ID.put("Works with RYDNEX, Google Maps, Waze, and 6 more",
           "Mendukung RYDNEX, Google Maps, Waze, dan 6 lainnya");
    ID.put("Works with RYDNEX BLE, Google Maps, Waze, OsmAnd, HERE WeGo, Petal Maps, Organic Maps, TomTom AmiGO, and Sygic.",
           "Mendukung RYDNEX BLE, Google Maps, Waze, OsmAnd, HERE WeGo, Petal Maps, Organic Maps, TomTom AmiGO, dan Sygic.");
    ID.put("Show more ▾",
           "Lihat semua ▾");
    ID.put("Show less ▴",
           "Sembunyikan ▴");
    ID.put("Watch display",
           "Gaya panah jam");
    ID.put("Wear OS uses vector icon; Huawei/Zepp adds emoji arrow",
           "Wear OS memakai ikon grafis; Huawei/Zepp menambah emoji panah");
    ID.put("No sound · Auto-clears 6s after turn",
           "Tanpa suara · Auto-hapus 6 dtk setelah belok");
    ID.put("Test Watch",
           "Tes Jam");
    ID.put("Test alert sent to watch",
           "Notifikasi tes dikirim ke jam tangan");
    ID.put("Allow notifications first.",
           "Izinkan notifikasi terlebih dahulu.");
    ID.put("TomTom ✓ · Watch ✓",
           "TomTom ✓ · Jam ✓");
    ID.put("Watch alerts ✓",
           "Jam tangan ✓");
    ID.put("Arrive",
           "Tiba");
    ID.put("Exit",
           "Keluar");
    ID.put("Turn left",
           "Belok kiri");
    ID.put("Sharp left",
           "Belok tajam kiri");
    ID.put("Keep left",
           "Ambil kiri");
    ID.put("Turn right",
           "Belok kanan");
    ID.put("Sharp right",
           "Belok tajam kanan");
    ID.put("Keep right",
           "Ambil kanan");
    ID.put("U-turn",
           "Putar balik");
    ID.put("Roundabout",
           "Bundaran");
    ID.put("Take exit",
           "Ambil jalan keluar");
    ID.put("Destination",
           "Tujuan");
    ID.put("Continue",
           "Lurus terus");
    ID.put("Exit %d",
           "Keluar %d");
    ID.put("TURN LEFT!",
           "BELOK KIRI!");
    ID.put("SHARP LEFT!",
           "BELOK TAJAM KIRI!");
    ID.put("KEEP LEFT!",
           "AMBIL KIRI!");
    ID.put("TURN RIGHT!",
           "BELOK KANAN!");
    ID.put("SHARP RIGHT!",
           "BELOK TAJAM KANAN!");
    ID.put("KEEP RIGHT!",
           "AMBIL KANAN!");
    ID.put("U-TURN NOW!",
           "PUTAR BALIK!");
    ID.put("ROUNDABOUT!",
           "BUNDARAN!");
    ID.put("EXIT NOW!",
           "KELUAR SEKARANG!");
    ID.put("ARRIVING!",
           "TIBA DI TUJUAN!");
    ID.put("CONTINUE!",
           "LURUS TERUS!");
    ID.put("EXIT %d NOW!",
           "KELUAR %d!");
    ID.put("RYDNEX navigation",
           "Navigasi RYDNEX");
    ID.put("Smartwatch turn alerts",
           "Turn-by-Turn di Jam");
    ID.put("Notification access",
           "Akses notifikasi");
    ID.put("Needed to read phone map apps",
           "Diperlukan untuk membaca aplikasi peta HP");
    ID.put("Standard (250 m + 50 m)",
           "Standar (250 m + 50 m)");
    ID.put("Touring (400 m + 70 m)",
           "Touring (400 m + 70 m)");
    ID.put("Compact (70 m only)",
           "Ringkas (70 m saja)");
    ID.put("Showing on RYDNEX map…",
           "Menampilkan di peta RYDNEX…");
    ID.put("Calculating route on RYDNEX…",
           "Menghitung rute di RYDNEX…");
    ID.put("Saving place on RYDNEX…",
           "Menyimpan tempat di RYDNEX…");
    ID.put("Shown on RYDNEX map ✓",
           "Ditampilkan di peta RYDNEX ✓");
    ID.put("Route ready on RYDNEX ✓",
           "Rute siap di RYDNEX ✓");
    ID.put("Saved on RYDNEX ✓",
           "Tersimpan di RYDNEX ✓");
    ID.put("RYDNEX is waiting for a GPS fix",
           "RYDNEX sedang menunggu sinyal GPS");
    ID.put("RYDNEX couldn't calculate a route (check offline map)",
           "RYDNEX gagal menghitung rute (cek peta offline)");
    ID.put("Sending to ",
           "Mengirim ke ");
    ID.put("Waiting for RYDNEX to import and save the route…",
           "Menunggu RYDNEX mengimpor dan menyimpan rute…");
    ID.put("RYDNEX couldn't import this GPX route.",
           "RYDNEX gagal mengimpor rute GPX ini.");
    ID.put("1 paired head unit",
           "1 head unit terhubung");
    ID.put("Battery",
           "Baterai");
    ID.put("Charging",
           "Mengisi daya");
    ID.put("Couldn't reach GitHub",
           "Tidak dapat menghubungi GitHub");
    ID.put("No apps",
           "Tidak ada aplikasi");
    ID.put("Notification access needed",
           "Perlu akses notifikasi");
    ID.put("Pair your Head Unit",
           "Hubungkan Head Unit Anda");
    ID.put("Refresh",
           "Muat ulang");
    ID.put("Rides on RYDNEX",
           "Perjalanan di RYDNEX");
    ID.put("Tap Check to look for updates on GitHub",
           "Ketuk Cek untuk memeriksa update di GitHub");
    ID.put("Tap to open",
           "Ketuk untuk buka");
    ID.put("Tap to turn on",
           "Ketuk untuk aktifkan");
    ID.put("Traffic off",
           "Traffic mati");
    ID.put("Update available: ",
           "Update tersedia: ");
    ID.put("Weather off",
           "Cuaca mati");
    ID.put("d ago",
           "h lalu");
    ID.put("h ago",
           "j lalu");
    ID.put("min ago",
           "mnt lalu");
    ID.put("today",
           "hari ini");
    ID.put("yesterday",
           "kemarin");
    ID.put("Previous item continues sending in background",
           "Item sebelumnya tetap dikirim di latar belakang");
    ID.put("Trip continues sending in background",
           "Rute tetap dikirim di latar belakang");
  }

  private I18n() {}

  /// Reads the saved language once at startup; the first run follows the phone's language.
  static void init(Context context)
  {
    SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    sIndonesian = p.contains(KEY) ? p.getBoolean(KEY, false) : "in".equals(Locale.getDefault().getLanguage())
                                                                  || "id".equals(Locale.getDefault().getLanguage());
  }

  static boolean isIndonesian()
  {
    return sIndonesian;
  }

  static void setIndonesian(Context context, boolean indonesian)
  {
    sIndonesian = indonesian;
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, indonesian).apply();
  }

  static Locale locale()
  {
    return sIndonesian ? new Locale("id", "ID") : Locale.ENGLISH;
  }

  static String t(String english)
  {
    if (!sIndonesian)
      return english;
    String id = ID.get(english);
    return id == null ? english : id;
  }

  static String[] translate(String[] lines)
  {
    String[] out = new String[lines.length];
    for (int n = 0; n < lines.length; ++n)
      out[n] = t(lines[n]);
    return out;
  }

  /// "Rain now · 80%" / "Rain around 14:00 · 70%" from the shared forecast code.
  static String rainHint(String hint)
  {
    if (!sIndonesian)
      return hint;
    if (hint.startsWith("Rain now"))
      return t("Rain now") + hint.substring("Rain now".length());
    if (hint.startsWith("Rain around"))
      return t("Rain around") + hint.substring("Rain around".length());
    return hint;
  }
}
