package id.moto.nav.moto;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/// RYDNEX screen texts in Indonesian. English texts are the keys; anything missing stays English.
public final class MotoI18n
{
  private static final Map<String, String> ID = new HashMap<>();
  private static volatile boolean sIndonesian;

  static
  {
    ID.put("this week", "minggu ini");
    ID.put("Primary", "Utama");
    ID.put("No-toll", "Bebas tol");
    ID.put("Repair", "Bengkel");
    ID.put("Female · warm and friendly", "Wanita · hangat dan ramah");
    ID.put("Female · clear and neutral", "Wanita · jelas dan netral");
    ID.put("Female · bright", "Wanita · ceria");
    ID.put("Female · natural", "Wanita · alami");
    ID.put("Male · calm", "Pria · tenang");
    ID.put("Male · relaxed", "Pria · santai");
    ID.put("Male · deep", "Pria · dalam");
    ID.put("Male · natural", "Pria · alami");
    ID.put("Indonesian · news reader", "Indonesia · pembaca berita");
    ID.put("63 MB · works offline", "63 MB · jalan offline");
    ID.put(" · auto recorded", " · terekam otomatis");
    ID.put(" parts", " bagian");
    ID.put(" of ", " dari ");
    ID.put(" downloaded", " terunduh");
    ID.put("update ready", "pembaruan siap");
    ID.put("Opening in your browser — tap the downloaded file to install it.",
           "Dibuka di browser — ketuk file yang terunduh untuk memasangnya.");
    ID.put("Park", "Parkir");
    ID.put("Parked", "Diparkir");
    ID.put("✓ Up to date · ", "✓ Terbaru · ");
    ID.put(" done", " selesai");
    ID.put("off", "mati");
    ID.put(" on", " nyala");
    ID.put("Fast", "Cepat");
    ID.put(" allowed", " diizinkan");
    ID.put("microphone", "mikrofon");
    ID.put("notification access", "akses notifikasi");
    ID.put("nearby devices", "perangkat sekitar");
    ID.put("call access", "akses panggilan");
    ID.put("up ", "aktif ");
    ID.put(" free", " bebas");
    ID.put("✓ Microphone: Android asks to let RYDNEX record audio",
           "✓ Mikrofon: Android meminta izin agar RYDNEX merekam suara");
    ID.put("✓ Speech model: pick one under Voice, it works offline",
           "✓ Model suara: pilih satu di Suara, jalan offline");
    ID.put("✕ Audio stays on this head unit. Turn off any time.",
           "✕ Suara tetap di head unit ini. Matikan kapan saja.");
    ID.put("✓ Notification access: Android will open its settings page",
           "✓ Akses notifikasi: Android akan membuka halaman pengaturannya");
    ID.put("✓ Reads only the song that is playing", "✓ Hanya membaca lagu yang sedang diputar");
    ID.put("✕ Nothing leaves this head unit. Turn off any time.",
           "✕ Tidak ada yang keluar dari head unit ini. Matikan kapan saja.");
    ID.put("✓ Nearby devices: Android asks to let RYDNEX find your phone",
           "✓ Perangkat sekitar: Android meminta izin agar RYDNEX menemukan ponsel Anda");
    ID.put("✓ Only the phone you pair connects", "✓ Hanya ponsel yang Anda pasangkan yang terhubung");
    ID.put("✕ No internet needed, nothing is uploaded. Turn off any time.",
           "✕ Tanpa internet, tidak ada yang diunggah. Matikan kapan saja.");
    ID.put("✓ Android asks to let RYDNEX handle outgoing calls",
           "✓ Android meminta izin agar RYDNEX menangani panggilan keluar");
    ID.put("✓ Call history: removes the fake redial call it catches",
           "✓ Riwayat panggilan: menghapus panggilan redial palsu yang ditangkap");
    ID.put("✕ Never uploads or shares your calls. Turn off any time.",
           "✕ Tidak pernah mengunggah atau membagikan panggilan Anda. Matikan kapan saja.");
    ID.put("place", "tempat");
    ID.put("saved trip", "perjalanan tersimpan");
    ID.put("stop", "pemberhentian");
    ID.put(" trip · ", " trip · ");
    ID.put(" trips · ", " trip · ");
    ID.put("distance", "jarak");
    ID.put("duration", "durasi");
    ID.put("average", "rata-rata");
    ID.put("top speed", "tertinggi");
    ID.put(" h ", " jam ");
    ID.put(
        "No trips yet. A trip starts automatically when you ride faster than 10 km/h and ends after 5 minutes stopped.",
        "Belum ada perjalanan. Perjalanan dimulai otomatis saat Anda melaju di atas 10 km/jam dan berakhir setelah "
            + "berhenti 5 menit.");
    ID.put("Auto: light sensor · now ", "Otomatis: sensor cahaya · kini ");
    ID.put(" · now", " · kini");
    ID.put("Max lean L/R", "Miring L/R");
    ID.put(" left", " lagi");
    ID.put(" arrive", " tiba");
    ID.put(" step", " langkah");
    ID.put(" steps", " langkah");
    ID.put(" left in Settings", " lagi di Pengaturan");
    ID.put("% · get your rain gear ready", "% · siapkan jas hujan");
    ID.put(" call", " · panggilan");
    ID.put("1 stop", "1 pemberhentian");
    ID.put(" stops", " pemberhentian");
    ID.put(" · from ", " · dari ");
    ID.put("\" not recognized", "\" tidak dikenali");
    ID.put("\" not found", "\" tidak ditemukan");
    ID.put("on route", "di rute");
    ID.put("detour · on route", "memutar · di rute");
    ID.put("detour · ", "memutar · ");
    ID.put("new arrival", "tiba baru");
    ID.put("+  New trip", "+  Baru");
    ID.put("from GPX track · ", "dari jalur GPX · ");
    ID.put("from GPX · ", "dari GPX · ");
    ID.put(" routes", " rute");
    ID.put(" away", " jauhnya");
    ID.put(". Ride now joins it at the nearest point", ". Berangkat sekarang bergabung di titik terdekat");
    ID.put(" from you.", " dari Anda.");
    ID.put(" more stop", " pemberhentian lagi");
    ID.put(" more stops", " pemberhentian lagi");
    ID.put(" via point", " titik lewat");
    ID.put(" via points", " titik lewat");
    ID.put(" along the track", " di sepanjang jalur");
    ID.put(" route points → ", " titik rute → ");
    ID.put(" named stop", " pemberhentian bernama");
    ID.put(" named stops", " pemberhentian bernama");
    ID.put(" stop · ", " pemberhentian · ");
    ID.put(" stops · ", " pemberhentian · ");
    ID.put("+ Add stop", "+ Tambah pemberhentian");
    ID.put("✓  Save", "✓  Simpan");
    ID.put(" from you", " dari Anda");
    ID.put(" stop", " pemberhentian");
    ID.put(" ride", " perjalanan");
    ID.put("☆ Save", "☆ Simpan");
    ID.put("☆ Save trip", "☆ Simpan");
    ID.put(" map parts", " bagian peta");
    ID.put("this map part", "bagian peta ini");
    ID.put(" is ready", " siap");
    ID.put(" typed a wrong PIN", " salah mengetik PIN");
    ID.put(" try", " kesempatan");
    ID.put(" tries", " kesempatan");
    ID.put(" left, then pairing closes", " tersisa, lalu pemasangan ditutup");
    ID.put(" needs a newer RYDNEX LINK", " butuh RYDNEX LINK yang lebih baru");
    ID.put("3 wrong PINs. Open it again for a new PIN", "3 kali salah PIN. Buka lagi untuk PIN baru");
    ID.put(" was removed", " dicabut");
    ID.put("1  Tap Open app info below", "1  Ketuk Buka info aplikasi di bawah");
    ID.put("2  Tap ⋮ in the top corner → Allow restricted settings",
           "2  Ketuk ⋮ di pojok atas → Izinkan setelan terbatas");
    ID.put("3  Come back and turn Music controls on again", "3  Kembali lalu nyalakan lagi Kontrol musik");
    ID.put("● Recording · ", "● Merekam · ");
    ID.put(" since ", " sejak ");
    ID.put("to ", "ke ");
    ID.put("To", "Ke");
    ID.put("1h", "1j");
    ID.put("h", "j");
    ID.put("Fuel", "BBM");
    // Maintenance & fuel log.
    ID.put("Maintenance", "Perawatan");
    ID.put("Oil Change", "Ganti Oli");
    ID.put("Log Oil Change", "Catat Ganti Oli");
    ID.put("Edit Oil Change", "Ubah Ganti Oli");
    ID.put("Oil change due soon", "Ganti oli sebentar lagi");
    ID.put("Oil overdue", "Oli lewat jatuh tempo");
    ID.put("Oil due soon", "Oli sebentar lagi");
    ID.put("Next oil in", "Oli berikutnya dalam");
    ID.put("No oil logged yet", "Belum ada oli tercatat");
    ID.put("No oil logged yet. Log a change to start the reminder.",
           "Belum ada oli tercatat. Catat ganti oli untuk memulai pengingat.");
    ID.put("Oil & fuel log · no oil logged yet", "Log oli & bensin · belum ada oli tercatat");
    ID.put(" km over", " km lewat");
    ID.put(" km left", " km lagi");
    ID.put(" day left", " hari lagi");
    ID.put(" days left", " hari lagi");
    ID.put(" day over", " hari lewat");
    ID.put(" days over", " hari lewat");
    ID.put("Distance: ", "Jarak: ");
    ID.put("Time: ", "Waktu: ");
    ID.put(" months", " bulan");
    ID.put("Last: ", "Terakhir: ");
    ID.put("Last Refuel: ", "Isi Terakhir: ");
    ID.put("Fuel Economy", "Konsumsi BBM");
    ID.put("Average Efficiency", "Efisiensi Rata-rata");
    ID.put("Log Refuel", "Catat Isi Bensin");
    ID.put("Edit Refuel", "Ubah Isi Bensin");
    ID.put("Fuel Refill", "Isi Bensin");
    ID.put("Add Service / Part Note", "Tambah Catatan Servis / Suku Cadang");
    ID.put("Service Note", "Catatan Servis");
    ID.put("Edit Service Note", "Ubah Catatan Servis");
    ID.put("Service", "Servis");
    ID.put("All", "Semua");
    ID.put("Oil", "Oli");
    ID.put("Due soon", "SEGERA");
    ID.put("Overdue", "LEWAT");
    ID.put("OK", "OK");
    ID.put("No refuels logged yet.", "Belum ada isi bensin tercatat.");
    ID.put("Baseline refuel", "Isi awal (baseline)");
    ID.put("no trip data", "data trip kosong");
    ID.put(" km since last", " km sejak isi terakhir");
    ID.put("No entries yet.", "Belum ada catatan.");
    ID.put("Date", "Tanggal");
    ID.put("Oil brand & spec", "Merek & spesifikasi oli");
    ID.put("Volume (liters)", "Volume (liter)");
    ID.put("Title (optional)", "Judul (opsional)");
    ID.put("Note", "Catatan");
    ID.put("Motul GP Power 10W-40", "Motul GP Power 10W-40");
    ID.put("Reminder settings", "Pengaturan pengingat");
    ID.put("Every %d km / %d months", "Tiap %d km / %d bulan");
    ID.put("Reminder triggers on whichever target is reached first based on Trip History: every ",
           "Pengingat aktif mana yang tercapai lebih dulu berdasarkan Trip History: tiap ");
    ID.put("Reminder triggers on whichever target is reached first based on Trip History.",
           "Pengingat aktif mana yang tercapai lebih dulu berdasarkan Trip History.");
    ID.put("Remind every (km)", "Ingatkan tiap (km)");
    ID.put("Remind every (months)", "Ingatkan tiap (bulan)");
    ID.put("Warn me (km before due)", "Peringatkan (km sebelum jatuh tempo)");
    ID.put("Warn me (days before due)", "Peringatkan (hari sebelum jatuh tempo)");
    ID.put("Distance since last refuel (km, optional)", "Jarak sejak isi terakhir (km, opsional)");
    ID.put("From Trip History", "Dari Trip History");
    ID.put("Leave empty to use Trip History. Set it when trips are missing or incomplete.",
           "Kosongkan untuk memakai Trip History. Isi bila trip kosong atau tidak lengkap.");
    ID.put("Save Log", "Simpan");
    ID.put("Clear maintenance log", "Hapus log perawatan");
    ID.put("Maintenance log cleared", "Log perawatan terhapus");
    ID.put("All oil, fuel and service entries will be deleted. Reminder settings are kept.",
           "Semua catatan oli, bensin, dan servis akan terhapus. Pengaturan pengingat tetap.");
    ID.put("Food", "Makan");
    ID.put("Parking", "Parkir");
    ID.put("Mosque", "Masjid");
    ID.put("Hospital", "Rumah sakit");
    ID.put("Pharmacy", "Apotek");
    ID.put("Café", "Kafe");
    ID.put("MORE NEARBY", "LAINNYA DI SEKITAR");
    ID.put("HEADING", "ARAH");
    ID.put("ALTITUDE", "KETINGGIAN");
    ID.put("GPS · ", "GPS · ");
    ID.put(" sats · ±", " satelit · ±");
    ID.put(" satellites · ±", " satelit · ±");
    ID.put("Clear", "Cerah");
    ID.put("Cloudy", "Berawan");
    ID.put("Partly cloudy", "Cerah berawan");
    ID.put("Fog", "Berkabut");
    ID.put("Drizzle", "Gerimis");
    ID.put("Rain", "Hujan");
    ID.put("Snow", "Salju");
    ID.put("Thunderstorm", "Badai petir");
    ID.put("Low rain chance", "Peluang hujan kecil");
    ID.put("App language", "Bahasa aplikasi");
    ID.put("Restarts the app", "Memulai ulang aplikasi");
    ID.put("Files", "File");
    ID.put("Music", "Musik");
    ID.put("Settings", "Pengaturan");
    ID.put("Choose a shortcut", "Pilih pintasan");
    ID.put("Menu", "Menu");
    ID.put("Trip planner", "Perencana perjalanan");
    ID.put("No saved trips yet. Plan one, or import a GPX.",
           "Belum ada perjalanan tersimpan. Buat baru, atau impor GPX.");
    ID.put("Plan a ride", "Buat perjalanan");
    ID.put("Ride", "Riding");
    ID.put("Bookmarks", "Penanda");
    ID.put("No places", "Belum ada tempat");
    ID.put("Save a place", "Simpan tempat");
    ID.put("Tap a place on the map, then Save", "Ketuk tempat di peta, lalu Simpan");
    ID.put("You're at ", "Anda di ");
    ID.put("Saved place", "Tempat tersimpan");
    ID.put("Nearest · ", "Terdekat · ");
    ID.put("Navigate", "Navigasi");
    ID.put("Trips", "Perjalanan");
    ID.put("Phone link, voice, theme and more", "Tautan ponsel, suara, tema, dan lainnya");
    ID.put("Already in dock", "Sudah ada di dock");
    ID.put("Add to dock", "Tambah ke dock");
    ID.put("App info", "Info aplikasi");
    ID.put("Added to dock", "Ditambahkan ke dock");
    ID.put("Dock is full (", "Dock penuh (");
    ID.put("No GPS", "Tanpa GPS");
    ID.put("Later", "Nanti");
    ID.put("Map update available, but storage is full", "Pembaruan peta tersedia, tetapi penyimpanan penuh");
    ID.put("Updating offline maps · ", "Memperbarui peta offline · ");
    ID.put("Cancel", "Batal");
    ID.put("Voice command", "Perintah suara");
    ID.put("End navigation", "Akhiri navigasi");
    ID.put("Nearest gas station", "SPBU terdekat");
    ID.put("Apps", "Aplikasi");
    ID.put("Apps are locked while riding", "Aplikasi terkunci saat berkendara");
    ID.put("Search places or addresses", "Cari tempat atau alamat");
    ID.put("Save place", "Simpan tempat");
    ID.put("Ringing your phone", "Membunyikan ponsel Anda");
    ID.put("It keeps ringing until you find it", "Berbunyi sampai ketemu");
    ID.put("Found it", "Ketemu");
    ID.put("Phone battery", "Baterai ponsel");
    ID.put("Your phone is at ", "Baterai ponsel Anda ");
    ID.put("Consider charging it", "Sebaiknya isi daya");
    ID.put("Stop", "Berhenti");
    ID.put("Next stop: ", "Pemberhentian berikutnya: ");
    ID.put("Waiting for GPS…", "Menunggu GPS…");
    ID.put("Calculating route…", "Menghitung rute…");
    ID.put("GPS searching ", "Mencari GPS ");
    ID.put("GPS · no permission", "GPS · tanpa izin");
    ID.put("GPS · location off", "GPS · lokasi mati");
    ID.put("Searching GPS…", "Mencari GPS…");
    ID.put("Music controls off", "Kontrol musik mati");
    ID.put("Turn on in Settings", "Nyalakan di Pengaturan");
    ID.put("Tap ▶ to pick a music app", "Ketuk ▶ untuk memilih aplikasi musik");
    ID.put("Tap ▶ to resume", "Ketuk ▶ untuk melanjutkan");
    ID.put("Riding · tap to say a destination", "Berkendara · ketuk untuk menyebut tujuan");
    ID.put("Waiting for GPS → ", "Menunggu GPS → ");
    ID.put("Finish setting up", "Selesaikan pengaturan");
    ID.put("Open", "Buka");
    ID.put("Add shortcut", "Tambah pintasan");
    ID.put("Replace", "Ganti");
    ID.put("Move left", "Geser ke kiri");
    ID.put("Move right", "Geser ke kanan");
    ID.put("Remove", "Hapus");
    ID.put("Reset to default", "Kembalikan ke bawaan");
    ID.put("Phone is hot \u00B7 Battery ", "Ponsel panas \u00B7 Baterai ");
    ID.put("Navigating to ", "Menuju ");
    ID.put("Name you will say, e.g. office", "Nama yang akan Anda ucapkan, mis. kantor");
    ID.put("Say \"navigate to <name>\" to go there later.", "Ucapkan \"navigasi ke <nama>\" untuk ke sana nanti.");
    ID.put("Save", "Simpan");
    ID.put("Saved \"", "Tersimpan \"");
    ID.put("Getting weather…", "Mengambil cuaca…");
    ID.put("Weather", "Cuaca");
    ID.put("Rain expected around %02d:00", "Hujan diperkirakan sekitar pukul %02d:00");
    ID.put("Find phone is off in RYDNEX LINK on your phone", "Cari ponsel dimatikan di RYDNEX LINK pada ponsel Anda");
    ID.put("Phone connected", "Ponsel terhubung");
    ID.put("Phone disconnected", "Ponsel terputus");
    ID.put("Unknown caller", "Penelepon tak dikenal");
    ID.put("Call", "Panggilan");
    ID.put("Incoming call", "Panggilan masuk");
    ID.put("Place from phone", "Tempat dari ponsel");
    ID.put("Saved from phone", "Disimpan dari ponsel");
    ID.put("Trip received: ", "Perjalanan diterima: ");
    ID.put("Trip received", "Perjalanan diterima");
    ID.put("Turn on Voice commands in Settings › Setup", "Nyalakan Perintah suara di Pengaturan › Setup");
    ID.put("No voice input on this device", "Perangkat ini tidak punya input suara");
    ID.put("Searching gas stations", "Mencari SPBU");
    ID.put("Looking for \"", "Mencari \"");
    ID.put("Found \"", "Ditemukan \"");
    ID.put("Opening ", "Membuka ");
    ID.put("App \"", "Aplikasi \"");
    ID.put("Play", "Putar");
    ID.put("Pause", "Jeda");
    ID.put("Next track", "Lagu berikutnya");
    ID.put("Previous track", "Lagu sebelumnya");
    ID.put("RYDNEX voice", "Suara RYDNEX");
    ID.put("No data", "Tidak ada data");
    ID.put("Back", "Kembali");
    ID.put("Via point", "Titik lewat");
    ID.put("Start", "Mulai");
    ID.put("Destination", "Tujuan");
    ID.put("Stop ", "Berhenti ");
    ID.put("Ignition", "Kunci kontak");
    ID.put("Watching the ignition", "Memantau kunci kontak");
    ID.put("Music app", "Aplikasi musik");
    ID.put("Clear all", "Hapus semua");
    ID.put("No notifications", "Tidak ada notifikasi");
    ID.put("Phone link settings", "Pengaturan tautan ponsel");
    ID.put("Connect RYDNEX LINK", "Hubungkan RYDNEX LINK");
    ID.put("Connect RYDNEX LINK to see your phone’s notifications here",
           "Hubungkan RYDNEX LINK untuk melihat notifikasi ponsel Anda di sini");
    ID.put("Messages from your phone show here", "Pesan dari ponsel tampil di sini");
    ID.put("RYDNEX bookmarks", "Penanda RYDNEX");
    ID.put("Where to start from", "Mulai dari mana");
    ID.put("Add a stop on the way", "Tambah pemberhentian di jalan");
    ID.put("Road closed ahead", "Jalan ditutup di depan");
    ID.put("Road closed", "Jalan ditutup");
    ID.put("Traffic data", "Data traffic");
    ID.put("Accident ahead", "Kecelakaan di depan");
    ID.put("Lane closed ahead", "Lajur ditutup di depan");
    ID.put("Road works ahead", "Ada pekerjaan jalan di depan");
    ID.put("Heavy traffic ahead", "Macet parah di depan");
    ID.put("Traffic ahead", "Ada gangguan lalu lintas di depan");
    ID.put("TomTom reports this road is closed ahead — slow down and watch for barriers",
           "TomTom melaporkan jalan ditutup di depan — pelankan laju dan awasi pembatas jalan");
    ID.put("m ahead", "m di depan");
    ID.put("km ahead", "km di depan");
    ID.put("min delay", "mnt tundaan");
    ID.put("Rest reminder", "Pengingat istirahat");
    ID.put("Time for a rest", "Saatnya istirahat");
    ID.put("You have been riding a while. Time for a rest break.",
           "Sudah riding cukup lama. Saatnya istirahat sebentar.");
    ID.put("Over the speed limit", "Melewati batas kecepatan");
    ID.put("Limit %d km/h", "Batas %d km/h");
    ID.put("Sharp curve ahead", "Kurva tajam di depan");
    ID.put("Traffic delay ahead", "Macet di depan");
    ID.put("Arrival %s · +%d min delay", "Tiba %s · +%d mnt tundaan");
    ID.put("Searching…", "Mencari…");
    ID.put("Search unavailable", "Pencarian tidak tersedia");
    ID.put("No places found", "Tempat tidak ditemukan");
    ID.put("Search a place to stop at on the way", "Cari tempat untuk berhenti di jalan");
    ID.put("My position", "Posisi saya");
    ID.put("Start from where you are", "Mulai dari posisi Anda");
    ID.put("Waiting for GPS", "Menunggu GPS");
    ID.put("Add stop", "Tambah pemberhentian");
    ID.put("Add as next stop", "Tambah sebagai pemberhentian berikutnya");
    ID.put("You  →  ", "Anda  →  ");
    ID.put("No saved trips yet", "Belum ada perjalanan tersimpan");
    ID.put("Plan one here, import a .gpx file, or send one from RYDNEX LINK.",
           "Buat di sini, impor file .gpx, atau kirim dari RYDNEX LINK.");
    ID.put("Import GPX", "Impor GPX");
    ID.put("Imported trip", "Perjalanan impor");
    ID.put("File too large (max 5 MB)", "File terlalu besar (maks 5 MB)");
    ID.put("Can't read this file", "File ini tidak bisa dibaca");
    ID.put("This is not a GPX file", "Ini bukan file GPX");
    ID.put("No route in this file", "Tidak ada rute di file ini");
    ID.put("This trip starts ", "Perjalanan ini dimulai ");
    ID.put("Start · ", "Mulai · ");
    ID.put("Via points keep the route on the track. They are passed silently.",
           "Titik lewat menjaga rute tetap di jalur. Dilewati tanpa suara.");
    ID.put("Save trip", "Simpan perjalanan");
    ID.put("Ride now", "Berangkat sekarang");
    ID.put("Join route", "Gabung rute");
    ID.put("Trip name", "Nama perjalanan");
    ID.put("New", "Baru");
    ID.put("Edit", "Ubah");
    ID.put("Delete", "Hapus");
    ID.put("Delete trip \"", "Hapus perjalanan \"");
    ID.put("Trip name (optional)", "Nama perjalanan (opsional)");
    ID.put("My location", "Lokasi saya");
    ID.put("Bookmark", "Penanda");
    ID.put("Bookmark · ", "Penanda · ");
    ID.put("Search a destination", "Cari tujuan");
    ID.put("Change", "Ubah");
    ID.put("Import trip", "Impor perjalanan");
    ID.put("Edit trip", "Ubah perjalanan");
    ID.put("New trip", "Perjalanan baru");
    ID.put("No bookmarks yet", "Belum ada penanda");
    ID.put("Tap a spot on the map to save it", "Ketuk titik di peta untuk menyimpannya");
    ID.put("Delete bookmark \"", "Hapus penanda \"");
    ID.put("Building", "Bangunan");
    ID.put("Selected spot", "Titik terpilih");
    ID.put("★ Save bookmark", "★ Simpan penanda");
    ID.put("Search a destination or tap the map", "Cari tujuan atau ketuk peta");
    ID.put("Finding route…", "Mencari rute…");
    ID.put("No route", "Tidak ada rute");
    ID.put("Add as stop", "Tambah sebagai pemberhentian");
    ID.put("Set as end", "Jadikan tujuan akhir");
    ID.put("Selected place", "Tempat terpilih");
    ID.put("Arrive ", "Tiba ");
    ID.put("Try another destination", "Coba tujuan lain");
    ID.put("Via", "Via");
    ID.put("From", "Dari");
    ID.put("Point", "Titik");
    ID.put("Continue", "Lanjut");
    ID.put("Find it in Menu › Trip planner.", "Temukan di Menu › Perencana perjalanan.");
    ID.put("Saved trip \"", "Perjalanan tersimpan \"");
    ID.put("Saved start", "Titik awal tersimpan");
    ID.put("Routing from your position", "Rute dari posisi Anda");
    ID.put("Nearest", "Terdekat");
    ID.put("Setup", "Setup");
    ID.put("Phone link", "Tautan ponsel");
    ID.put("Voice", "Suara");
    ID.put("Display", "Layar");
    ID.put("Maps", "Peta");
    ID.put("About", "Tentang");
    ID.put("Allow it in App info → Permissions", "Izinkan di Info aplikasi → Izin");
    ID.put("Saving…", "Menyimpan…");
    ID.put("Saved. Tap Preview to see it.", "Tersimpan. Ketuk Pratinjau untuk melihat.");
    ID.put("Couldn't use that image.", "Gambar tidak bisa dipakai.");
    ID.put("Heard: \u201C", "Terdengar: “");
    ID.put("▶ Test", "▶ Tes");
    ID.put("Download a voice first", "Unduh suara dulu");
    ID.put("In two hundred meters, turn right. Then, you have arrived.",
           "Dua ratus meter lagi, belok kanan. Lalu, Anda telah sampai.");
    ID.put("Voice is loading, try again in a moment", "Suara sedang dimuat, coba sebentar lagi");
    ID.put("Guidance voice", "Suara panduan");
    ID.put("Voice commands", "Perintah suara");
    ID.put("Downloading ", "Mengunduh ");
    ID.put("In use", "Dipakai");
    ID.put("Use", "Pakai");
    ID.put("Download · ", "Unduh · ");
    ID.put("Delete ", "Hapus ");
    ID.put("Speed", "Kecepatan");
    ID.put("Street names", "Nama jalan");
    ID.put("Read with each turn", "Dibacakan di tiap belokan");
    ID.put("Language", "Bahasa");
    ID.put("You speak", "Ucapan");
    ID.put("No voice input on this device. Voice commands stay off.",
           "Tidak ada input suara di perangkat ini. Perintah suara tetap mati.");
    ID.put("Intercom redial starts voice", "Redial memulai suara");
    ID.put("Redial listens instead of calling", "Redial mendengarkan, bukan menelepon");
    ID.put("Try it", "Coba");
    ID.put("Say \u201Cgo to home\u201D or \u201Copen Spotify\u201D",
           "Ucapkan \u201Cnavigasi ke rumah\u201D atau \u201Cbuka Spotify\u201D");
    ID.put("Test", "Tes");
    ID.put("Theme", "Tema");
    ID.put("Falling petals", "Kelopak berguguran");
    ID.put("Over your own splash", "Di atas splash buatan Anda");
    ID.put("Auto", "Otomatis");
    ID.put("Light", "Terang");
    ID.put("Dark", "Gelap");
    ID.put("Always ", "Selalu ");
    ID.put("Follow the ignition", "Ikuti kunci kontak");
    ID.put("Wakes and sleeps with the charger", "Hidup dan tidur mengikuti pengisi daya");
    ID.put("Power off when parked", "Matikan saat parkir");
    ID.put("After unplugged for", "Setelah dicabut selama");
    ID.put("Off after", "Mati setelah");
    ID.put("On the road", "Di jalan");
    ID.put("Hide system pop-ups", "Sembunyikan pop-up sistem");
    ID.put("Keeps Android pop-ups off the map", "Jauhkan pop-up Android dari peta");
    ID.put("Trips this week", "Perjalanan minggu ini");
    ID.put("More", "Lainnya");
    ID.put("Update all", "Perbarui semua");
    ID.put("Not enough storage for the update", "Penyimpanan tidak cukup untuk pembaruan");
    ID.put("Map look", "Tampilan peta");
    ID.put("Light map", "Peta ringan");
    ID.put("No 3D buildings, cooler phone", "Tanpa gedung 3D, ponsel adem");
    ID.put("Auto update", "Pembaruan otomatis");
    ID.put("Over Wi-Fi only", "Hanya lewat Wi-Fi");
    ID.put("Storage", "Penyimpanan");
    ID.put("Maps work offline; nothing is sent while riding.",
           "Peta bekerja offline; tidak ada data terkirim saat berkendara.");
    ID.put("Indonesia maps", "Peta Indonesia");
    ID.put("World map", "Peta dunia");
    ID.put("Required base map · ", "Peta dasar wajib · ");
    ID.put("Downloading · ", "Mengunduh · ");
    ID.put("Download failed", "Unduhan gagal");
    ID.put("Retry", "Coba lagi");
    ID.put("Not enough storage for this map", "Penyimpanan tidak cukup untuk peta ini");
    ID.put("Removes ", "Menghapus ");
    ID.put("Check again", "Periksa lagi");
    ID.put("Free, not for sale. Only official builds get updates.",
           "Gratis, tidak dijual. Hanya build resmi yang mendapat pembaruan.");
    ID.put("RYDNEX is free and not for sale. If you paid for it, ask for a refund and get the ",
           "RYDNEX gratis dan tidak dijual. Jika Anda membayar, minta pengembalian dana dan dapatkan ");
    ID.put("Please wait…", "Mohon tunggu…");
    ID.put("Checking…", "Memeriksa…");
    ID.put("Couldn't check for updates", "Tidak bisa memeriksa pembaruan");
    ID.put("Update ", "Perbarui ");
    ID.put("Update now", "Perbarui sekarang");
    ID.put("Downloading…", "Mengunduh…");
    ID.put("READY TO PAIR · %d:%02d LEFT", "SIAP DIPASANGKAN · SISA %d:%02d");
    ID.put("Android is asking to pair · 0:%02d", "Android meminta pemasangan · 0:%02d");
    ID.put("Phone link is off", "Tautan ponsel mati");
    ID.put("Shows phone notifications, calls and weather", "Menampilkan notifikasi, panggilan, dan cuaca ponsel");
    ID.put("Turn on", "Nyalakan");
    ID.put("Ready to pair", "Siap dipasangkan");
    ID.put("Type this PIN in RYDNEX LINK", "Ketik PIN ini di RYDNEX LINK");
    ID.put("Update RYDNEX LINK to 1.6.0 or later, then pair",
           "Perbarui RYDNEX LINK ke 1.6.0 atau lebih baru, lalu pasangkan");
    ID.put("Android is asking to pair", "Android meminta pemasangan");
    ID.put("Pull down from the top, tap Pair & connect", "Tarik dari atas, ketuk Pasangkan & hubungkan");
    ID.put("Pairing closed", "Pemasangan ditutup");
    ID.put("Pair a phone", "Pasangkan ponsel");
    ID.put("No phone paired", "Belum ada ponsel terpasang");
    ID.put("No phone in use", "Tidak ada ponsel dipakai");
    ID.put("Pair one to see its notifications here", "Pasangkan untuk lihat notifikasi");
    ID.put("Pick one under Phones", "Pilih satu di Ponsel");
    ID.put("Update needed", "Perlu pembaruan");
    ID.put("Connected", "Terhubung");
    ID.put("Seen ", "Terakhir terlihat ");
    ID.put("Not seen yet", "Belum pernah terlihat");
    ID.put("Find phone", "Cari ponsel");
    ID.put("Connect your phone first", "Hubungkan ponsel dulu");
    ID.put("Rename", "Ganti nama");
    ID.put("Connected since ", "Terhubung sejak ");
    ID.put("Not connected", "Tidak terhubung");
    ID.put("What it sends: set in LINK", "Yang dikirim: atur di LINK");
    ID.put("Forget", "Lupakan");
    ID.put("Phones · ", "Ponsel · ");
    ID.put("Open RYDNEX LINK, tap Pair", "Buka RYDNEX LINK, ketuk Pasangkan");
    ID.put("Pick RYDNEX, then type the PIN", "Pilih RYDNEX, lalu ketik PIN");
    ID.put("Tap Pair on both screens", "Ketuk Pasangkan di kedua layar");
    ID.put("Android shows the same 6 digits", "Android menampilkan 6 digit yang sama");
    ID.put("Rename phone", "Ganti nama ponsel");
    ID.put("Shown on the head unit only.", "Hanya tampil di head unit.");
    ID.put("Forget ", "Lupakan ");
    ID.put("RYDNEX stops connecting to it. Pair it again to use it.",
           "RYDNEX berhenti menyambung ke ponsel ini. Pasangkan lagi untuk memakainya.");
    ID.put("Needed · ", "Diperlukan · ");
    ID.put("Download", "Unduh");
    ID.put("Set", "Atur");
    ID.put("Allow", "Izinkan");
    ID.put("Features · ", "Fitur · ");
    ID.put("Turned off · ", "Dimatikan · ");
    ID.put("On · ", "Nyala · ");
    ID.put("Allow restricted settings", "Izinkan setelan terbatas");
    ID.put("Android blocked this for now", "Android memblokirnya untuk sementara");
    ID.put("Apps installed outside the Play Store need one extra step before notification access can be turned on.",
           "Aplikasi yang dipasang di luar Play Store perlu satu langkah tambahan sebelum akses notifikasi bisa "
               + "dinyalakan.");
    ID.put("Turn on Location in Android settings to pair. Without it Android hides the pairing prompt.",
           "Nyalakan Lokasi di pengaturan Android untuk pairing. Tanpa itu Android menyembunyikan permintaan pairing.");
    ID.put("Allow the last prompt here", "Izinkan permintaan terakhir di sini");
    ID.put("Android asks once more on this screen", "Android bertanya sekali lagi di layar ini");
    ID.put("Open app info", "Buka info aplikasi");
    ID.put("Not now", "Nanti saja");
    ID.put("Not supported on this phone", "Tidak didukung di ponsel ini");
    ID.put("Shown when the screen turns on. Tap Light or Dark to pick a picture, such as ",
           "Tampil saat layar menyala. Ketuk Terang atau Gelap untuk memilih gambar, seperti ");
    ID.put("Preview", "Pratinjau");
    ID.put("Use default", "Pakai bawaan");
    ID.put("Back to the default splash.", "Kembali ke splash bawaan.");
    ID.put("Device", "Perangkat");
    ID.put("Battery", "Baterai");
    ID.put("Batt °C", "Suhu bat.");
    ID.put("Voltage", "Tegangan");
    ID.put("RAM free", "RAM bebas");
    ID.put("Charging · ", "Mengisi · ");
    ID.put("Full · ", "Penuh · ");
    ID.put("Plugged, not charging · ", "Tersambung, tidak mengisi · ");
    ID.put("On battery · ", "Pakai baterai · ");
    ID.put("Home screen", "Layar utama");
    ID.put("Opens RYDNEX on wake", "Membuka RYDNEX saat bangun");
    ID.put("Location", "Lokasi");
    ID.put("Map, speed, navigation", "Peta, kecepatan, navigasi");
    ID.put("Notifications", "Notifikasi");
    ID.put("Map download progress", "Progres unduhan peta");
    ID.put("Microphone", "Mikrofon");
    ID.put("Say \"navigate to …\", \"next song\" or \"find a gas station\" after tapping the mic button.",
           "Ucapkan \"navigasi ke …\", \"lagu berikutnya\" atau \"cari SPBU\" setelah mengetuk tombol mik.");
    ID.put("Music controls", "Kontrol musik");
    ID.put("Notification access", "Akses notifikasi");
    ID.put("Shows the song playing on the home screen and lets you pause or skip tracks.",
           "Menampilkan lagu yang diputar di layar utama dan memungkinkan jeda atau lompat lagu.");
    ID.put("Nearby devices", "Perangkat sekitar");
    ID.put("Connects RYDNEX LINK on your phone for notifications, calls and weather.",
           "Menghubungkan RYDNEX LINK di ponsel Anda untuk notifikasi, panggilan, dan cuaca.");
    ID.put("Intercom button", "Tombol interkom");
    ID.put("Redial starts voice", "Redial memulai suara");
    ID.put("Press redial on your intercom to start a voice command instead of calling.",
           "Tekan redial di interkom untuk memulai perintah suara, bukan menelepon.");
    ID.put("No storage", "Tanpa penyimpanan");
    ID.put("Rename failed", "Gagal mengganti nama");
    ID.put("No route recorded", "Tidak ada rute terekam");
    ID.put("Distance", "Jarak");
    ID.put("Riding time", "Durasi");
    ID.put("Average", "Rata-rata");
    ID.put("Top speed", "Kec. maks");
    ID.put("Climb", "Tanjakan");
    ID.put("Max lean", "Miring maks");
    ID.put("Charts are recorded for trips ridden from v1.10 on.", "Grafik direkam untuk perjalanan sejak v1.10.");
    ID.put("Altitude", "Ketinggian");
    ID.put("Lean", "Kemiringan");
    ID.put("Accel", "Akselerasi");
    ID.put("Delete trip", "Hapus perjalanan");
    ID.put("Delete this trip?", "Hapus perjalanan ini?");
    ID.put("Trip recording", "Perekaman perjalanan");
    ID.put("Recording trip", "Merekam perjalanan");
    ID.put("No location access", "Tidak ada akses lokasi");
    ID.put("Today", "Hari ini");
    ID.put("This week", "Minggu ini");
    ID.put("This month", "Bulan ini");
    ID.put("All time", "Sepanjang waktu");
    ID.put("No trips on this day.", "Tidak ada perjalanan di hari ini.");
    ID.put("Yesterday", "Kemarin");
    ID.put("Start street → end street", "Jalan awal → jalan akhir");
    ID.put("No release with an APK found", "Tidak ada rilis dengan APK");
    ID.put("No published release found", "Tidak ada rilis yang dipublikasikan");
    ID.put("Couldn't reach GitHub", "Tidak bisa menjangkau GitHub");
    ID.put("Updates", "Pembaruan");
    ID.put("Tap to update now", "Ketuk untuk memperbarui sekarang");
    ID.put("Accept", "Terima");
    ID.put("Checksum mismatch", "Checksum tidak cocok");
    ID.put("Installing…", "Memasang…");
    ID.put("Update failed: ", "Pembaruan gagal: ");
    ID.put("Updated, restarting…", "Diperbarui, memulai ulang…");
    ID.put("Confirm the update to finish installing", "Konfirmasi pembaruan untuk menyelesaikan pemasangan");
    ID.put("Update not installed", "Pembaruan tidak terpasang");
    ID.put("Indonesian · news reader", "Indonesia · pembaca berita");
    ID.put("Download failed. Check your connection.", "Unduhan gagal. Periksa koneksi Anda.");
    ID.put("Raining now", "Sedang hujan");
    ID.put("Rain from %02d:00", "Hujan mulai pukul %02d:00");
    ID.put("Low chance of rain", "Peluang hujan rendah");
    ID.put("Dry next hours", "Tidak hujan beberapa jam ke depan");
    ID.put("Root access required. Grant permission to enable disabled features.",
           "Diperlukan akses root. Berikan izin untuk mengaktifkan fitur-fitur yang dinonaktifkan.");
    ID.put("Persistent Data", "Data Persisten");
    ID.put("Persistent Data", "Data Persisten");
    ID.put("All file access", "Akses ke semua file");
    ID.put("Prevent auto-removal of your trips, plans, and bookmarks.",
           "Cegah penghapusan otomatis perjalanan, rencana, dan penanda Anda.");
    ID.put("✓ All file access: Android asks to let RYDNEX access all files",
           "✓ Akses ke semua file: Android meminta izin agar RYDNEX dapat mengakses semua file");
    ID.put("Backup detected", "Cadangan terdeteksi");
    ID.put("Yes, restore now", "Ya, pulihkan sekarang");
    ID.put("Data restored. Restarting app…", "Data dipulihkan. Memulai ulang aplikasi…");
    ID.put("Cache", "Cache");
    ID.put("Backup", "Cadangan");
    ID.put("Total", "Total");
    ID.put("Clear cache", "Hapus cache");
    ID.put("Cache cleared", "Cache dihapus");
    ID.put("Clear backup", "Hapus backup");
    ID.put("Backup cleared", "Backup dihapus");
    ID.put("No backup data", "Belum ada data backup");
    ID.put("Places", "Tempat");
    ID.put("Trip plans", "Rencana perjalanan");
    ID.put("Trips data", "Data perjalanan");
    ID.put("Trips files", "Berkas perjalanan");
    ID.put("Voices", "Suara");
    ID.put("Preview tiles and temporary files will be downloaded again if needed.",
           "Tile pratinjau dan file sementara akan diunduh lagi bila diperlukan.");
    // Batch 2: mini-features & dashboard polish.
    ID.put("Mute voice guidance", "Bisukan suara navigasi");
    ID.put("Unmute voice guidance", "Nyalakan suara navigasi");
    ID.put("Trip finished", "Perjalanan selesai");
    ID.put("Avg %d km/h · Saved to Trip History", "Rata-rata %d km/jam · Tersimpan di Riwayat");
    ID.put("Details", "Detail");
    ID.put("Dusk reminder", "Peringatan senja");
    ID.put("Sunset in ~30 minutes", "Matahari terbenam ~30 menit lagi");
    ID.put("Prepare clear visor or plan a rest stop", "Siapkan visor bening atau titik istirahat");
    ID.put("Dismiss", "Hapus");
    ID.put("Close", "Tutup");
    ID.put("Connect RYDNEX LINK to see phone notifications",
           "Hubungkan RYDNEX LINK untuk melihat notifikasi ponsel");
    ID.put("Connect RYDNEX LINK to see your phone’s notifications",
           "Hubungkan RYDNEX LINK untuk melihat notifikasi ponsel Anda");
    ID.put("No maintenance entries yet", "Belum ada catatan perawatan");
    ID.put("Log oil, fuel, or service notes to track bike health.",
           "Catat ganti oli, bensin, atau servis untuk memantau kondisi motor.");
    ID.put("Temp cache", "Cache sementara");
    ID.put("Clear log", "Hapus log");
    ID.put("Searching maps…", "Mencari di peta…");
    ID.put("Saved", "Tersimpan");
    ID.put("Bearing", "Arah");
    ID.put("Plan", "Rencanakan");
    ID.put("+ Service note", "+ Catatan servis");
    ID.put("Trips & logs", "Perjalanan & log");
    ID.put("Paired", "Disandingkan");
    ID.put("Coordinates", "Koordinat");
  }

  private static final String PREFS = "moto";
  private static final String KEY_APP_LANG = "app_lang";

  private MotoI18n() {}

  /// Reads the language the app runs in: saved preference first, then per-app locale, then system configuration.
  public static void init(@NonNull Context context)
  {
    String saved =
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_APP_LANG, null);
    if ("id".equals(saved) || "in".equals(saved))
    {
      sIndonesian = true;
      return;
    }
    if ("en".equals(saved))
    {
      sIndonesian = false;
      return;
    }
    LocaleListCompat appLocales = AppCompatDelegate.getApplicationLocales();
    if (!appLocales.isEmpty() && appLocales.get(0) != null)
    {
      String lang = appLocales.get(0).getLanguage();
      sIndonesian = "in".equals(lang) || "id".equals(lang);
      return;
    }
    Locale l = context.getResources().getConfiguration().getLocales().get(0);
    String lang = l == null ? "" : l.getLanguage();
    sIndonesian = "in".equals(lang) || "id".equals(lang);
  }

  public static Locale locale()
  {
    return sIndonesian ? new Locale("id", "ID") : Locale.ENGLISH;
  }

  public static boolean isIndonesian()
  {
    return sIndonesian;
  }

  /// Persists and applies the app language synchronously before the caller restarts the process.
  public static void setIndonesian(@NonNull Context context, boolean indonesian)
  {
    String tag = indonesian ? "id" : "en";
    context.getApplicationContext()
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_APP_LANG, tag)
        .commit();
    sIndonesian = indonesian;
    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag));
  }

  /// RYDNEX CAR wording: the English source text is swapped first, then translated as usual.
  private static final Map<String, String> CAR = new HashMap<>();

  static
  {
    CAR.put("Ride", "Drive");
    CAR.put("Ride now", "Drive now");
    CAR.put("Plan a ride", "Plan a drive");
    CAR.put(". Ride now joins it at the nearest point", ". Drive now joins it at the nearest point");
    CAR.put("Prepare clear visor or plan a rest stop", "Check headlights or plan a rest stop");
    CAR.put("No trips yet. A trip starts automatically when you ride faster than 10 km/h and ends after 5 minutes stopped.",
            "No trips yet. A trip starts automatically when you drive faster than 10 km/h and ends after 5 minutes stopped.");
    CAR.put("Pick RYDNEX, then type the PIN", "Pick RYDNEX CAR, then type the PIN");
    CAR.put("Opens RYDNEX on wake", "Opens RYDNEX CAR on wake");
    CAR.put("RYDNEX stops connecting to it. Pair it again to use it.",
            "RYDNEX CAR stops connecting to it. Pair it again to use it.");
    CAR.put("Disable search while riding", "Disable search while driving");
    CAR.put("Riding · tap to say a destination", "Driving · tap to say a destination");

    ID.put("Disable search while riding", "Nonaktifkan pencarian saat berkendara");
    ID.put("Disable search while driving", "Nonaktifkan pencarian saat mengemudi");
    ID.put("Use voice input instead of typing while moving", "Gunakan perintah suara ganti ketik saat jalan");
    ID.put("Driving · tap to say a destination", "Mengemudi · ketuk untuk sebut tujuan");
    ID.put("Files stay in internal app storage until you move a category.",
           "Semua kategori tetap di penyimpanan internal aplikasi sampai dipindahkan.");
    ID.put("INTERNAL", "INTERNAL");
    ID.put("CUSTOM", "KUSTOM");
    ID.put("SD UNMOUNTED", "SD LEPAS");
    ID.put("Via Toll", "Via Tol");
    ID.put("TOLL", "TOL");
    ID.put("NO TOLL", "NON-TOL");
    ID.put("Toll road", "Jalan tol");
    ID.put("via ", "Lewat ");
    ID.put("No Toll", "Non-Tol");
    ID.put("Scenic", "Santai");
    ID.put("Rest Area", "Rest Area");
    ID.put("Car Repair", "Bengkel Mobil");
    ID.put("Start driving", "Mulai mengemudi");
    ID.put("Drive", "Kemudi");
    ID.put("Drive now", "Berangkat sekarang");
    ID.put("Plan a drive", "Buat perjalanan");
    ID.put(". Drive now joins it at the nearest point", ". Berangkat sekarang bergabung di titik terdekat");
    ID.put("Check headlights or plan a rest stop", "Periksa lampu utama atau rencanakan titik istirahat");
    ID.put("No trips yet. A trip starts automatically when you drive faster than 10 km/h and ends after 5 minutes stopped.",
           "Belum ada perjalanan. Perjalanan dimulai otomatis saat Anda mengemudi lebih cepat dari 10 km/jam dan berakhir setelah berhenti 5 menit.");
    ID.put("Pick RYDNEX CAR, then type the PIN", "Pilih RYDNEX CAR, lalu ketik PIN");
    ID.put("Opens RYDNEX CAR on wake", "Membuka RYDNEX CAR saat layar menyala");
    ID.put("RYDNEX CAR stops connecting to it. Pair it again to use it.",
           "RYDNEX CAR berhenti terhubung ke sana. Pasangkan lagi untuk memakainya.");
    ID.put("Log oil, fuel, or service notes to track car health.",
           "Catat oli, BBM, atau servis untuk memantau kondisi mobil.");
    ID.put("Engine oil & filter", "Oli mesin & filter");
    ID.put("Transmission / ATF", "Transmisi / ATF");
    ID.put("AC & air filter", "AC & filter udara");
    ID.put("Tire rotation & alignment", "Rotasi ban & spooring");
    ID.put("Brake pads", "Kampas rem");
    ID.put("Radiator coolant", "Air radiator");
    ID.put("12V Battery", "Aki 12V");
    ID.put("Quick presets", "Pilihan cepat");
    ID.put("Data folder locations", "Folder lokasi data");
    ID.put("Allow storage access", "Izinkan akses penyimpanan");
    ID.put("Storage access active", "Akses penyimpanan aktif");
    ID.put("Allow storage access above to move data folders outside the app or to an SD card.",
           "Izinkan akses penyimpanan di atas untuk memindahkan folder data ke luar aplikasi atau ke kartu SD.");
    ID.put("Allow storage access to move this folder.", "Izinkan akses penyimpanan untuk memindahkan folder ini.");
    ID.put("Internal app storage", "Penyimpanan internal aplikasi");
    ID.put("Actions", "Aksi");
    ID.put("Folder contents", "Daftar isi folder");
    ID.put("Move folder", "Pindah folder");
    ID.put("Delete data", "Hapus data");
    ID.put("Clear temp cache", "Hapus cache sementara");
    ID.put("SD Card Unmounted", "Kartu SD Lepas");
    ID.put("SD card folder unreadable \u2014 temporarily using internal app storage",
           "Folder kartu SD tidak terbaca \u2014 sementara memakai penyimpanan internal aplikasi");
    ID.put("No data stored in this folder yet.", "Belum ada data di folder ini.");
    ID.put("Moving folder\u2026", "Memindahkan folder\u2026");
    ID.put("All data in this folder will be deleted. This can't be undone.",
           "Semua data di folder ini akan dihapus. Tindakan ini tidak bisa dibatalkan.");
    ID.put("Data deleted", "Data dihapus");
    ID.put("Couldn't delete the data", "Gagal menghapus data");
    ID.put("Can't use that folder. Pick one on internal storage or an SD card.",
           "Folder itu tidak bisa dipakai. Pilih folder di penyimpanan internal atau kartu SD.");
    ID.put("Folder moved", "Folder dipindahkan");
    ID.put("Couldn't move the folder", "Gagal memindahkan folder");
    ID.put("World base map", "Peta dasar dunia");
    ID.put("Wait for map download to finish", "Tunggu unduhan peta selesai");
    ID.put("Shared with another RYDNEX app \u2014 unlinks this app without deleting shared files.",
           "Dipakai bersama aplikasi RYDNEX lain \u2014 melepas tautan di aplikasi ini tanpa menghapus file bersama.");
    ID.put(" trip", " perjalanan");
    ID.put(" trips", " perjalanan");
    ID.put("Refuel", "Isi BBM");
    ID.put("all file access", "akses semua file");
    ID.put("Prevent auto-removal of your downloaded maps, trips, bookmarks, etc.",
           "Mencegah penghapusan otomatis peta terunduh, perjalanan, penanda, dll.");
    ID.put("You have arrived", "Anda telah tiba");
    ID.put("+ Stop", "+ Singgah");
    ID.put("Re-centre", "Pusatkan");
    ID.put("Place", "Tempat");
    ID.put("Phone not connected", "Ponsel belum terhubung");
    ID.put("Touring", "Touring");
    ID.put("ADV", "ADV");
    ID.put("Coming soon", "Segera hadir");
    ID.put("Verifying · ", "Memverifikasi · ");
    ID.put("Installing after the ride · ", "Memasang setelah perjalanan · ");
    ID.put("Installing · ", "Memasang · ");
    ID.put("Failed · ", "Gagal · ");
    ID.put("Use mobile data?", "Gunakan data seluler?");
    ID.put("This download is ", "Unduhan ini berukuran ");
    ID.put(" and you are not on Wi-Fi.", " dan Anda tidak terhubung ke Wi-Fi.");
    ID.put("Removes the map, places and routing data (", "Menghapus peta, tempat, dan data rute (");
    ID.put("). Places there won't show offline until you download it again.",
           "). Tempat di wilayah itu tidak akan tampil offline sampai diunduh lagi.");
    ID.put("Expand map", "Perbesar peta");
    ID.put("Zoom in", "Perbesar");
    ID.put("Zoom out", "Perkecil");
    ID.put("Fit route", "Muat rute");
    ID.put("months", "bulan");
    ID.put(" km / ", " km / ");
    ID.putIfAbsent("Delete ", "Hapus ");
    ID.putIfAbsent("Caution", "Peringatan");
    ID.put("Hairpin turn right", "Tikungan balik tajam kanan");
    ID.put("Hairpin turn left", "Tikungan balik tajam kiri");
    ID.put("Hairpin turn ahead", "Tikungan balik tajam di depan");
    ID.put("Slow down before entry", "Kurangi kecepatan sebelum tikungan");
  }

  @NonNull
  public static String t(@NonNull String english)
  {
    String key = id.moto.nav.BuildConfig.MOTO_CAR ? CAR.getOrDefault(english, english) : english;
    String r = sIndonesian ? ID.get(key) : null;
    if (r == null)
      r = key;
    return r;
  }
}
