# Browseran

**Browseran** adalah browser Android super ringan (**±1 MB**) untuk **HP & Tablet** (Android 10+), dibangun dengan Kotlin dan System WebView bawaan perangkat, lengkap dengan pemblokir iklan YouTube & website, anti-redirect, serta **pemutaran YouTube di background (layar mati) dengan kontrol & progress bar di layar terkunci**.

---

## Download APK Langsung

**[⬇ Download Browseran.apk (Terbaru — v0.12)](https://github.com/ajianndaru99/browser-ajian/releases/latest/download/Browseran.apk)**

Atau buka halaman **[Releases](https://github.com/ajianndaru99/browser-ajian/releases/latest)** (juga muncul di halaman depan repo). Tidak perlu login GitHub dan tidak perlu ekstrak `.zip`.

---

## Panduan Instalasi Wajib (HP & Tablet)

Karena **Browseran** didistribusikan langsung melalui GitHub (bukan dari Google Play Store), ikuti langkah berikut agar instalasi dan pemutaran background berjalan lancar:

1. **Unduh `Browseran.apk`** dari tautan download di atas.
2. **Izinkan *Instal aplikasi tidak dikenal*** untuk browser/file manager yang Anda gunakan saat membuka file APK.
3. **Google Play Protect (jika terblokir/muncul peringatan):**
   - Ketuk **Detail selengkapnya → Tetap instal**.
   - Jika pemasangan benar-benar diblokir, **matikan sementara Google Play Protect**: buka **Play Store → Foto profil → Play Protect → Pengaturan (ikon gerigi) → Nonaktifkan *Pindai aplikasi dengan Play Protect***. *(Setelah Browseran terpasang, Anda boleh mengaktifkannya kembali.)*
4. **Saat pertama kali membuka Browseran**, ikuti dialog **Panduan & Izin**:
   - Ketuk **Izinkan Notifikasi** *(wajib di Android 13+ agar progress bar YouTube & status unduhan muncul)*.
   - Ketuk **Atur Baterai → Tanpa pembatasan** *(wajib agar suara YouTube tidak berhenti saat layar mati)*.
5. **Update berikutnya:** Buka menu **`⋮ > Cek update`** di dalam aplikasi. Dengan keystore tetap di GitHub Secrets, update **langsung menimpa versi lama tanpa uninstall** dan tanpa kehilangan tab/login.

### Pengaturan Hemat Baterai per Merek HP/Tablet
Agar pemutaran YouTube saat layar mati tidak diputus paksa oleh sistem:
- **Xiaomi / POCO / Redmi (HyperOS/MIUI):** Info aplikasi Browseran → *Penghemat baterai* → **Tidak ada pembatasan** + aktifkan *Autostart* (opsional: kunci di *Recent Apps*).
- **Samsung (One UI):** Info aplikasi Browseran → *Baterai* → **Tidak dibatasi**.
- **Oppo / Realme (ColorOS):** Info aplikasi Browseran → *Penggunaan baterai* → **Izinkan aktivitas latar belakang**.
- **Vivo (FuntouchOS):** Info aplikasi Browseran → *Baterai* → **Penggunaan latar belakang tinggi**.

---

## Izin yang Diperlukan Aplikasi

| Izin | Fungsi |
|------|--------|
| `INTERNET` | Membuka website, streaming, dan unduhan. |
| `POST_NOTIFICATIONS` | Menampilkan kontrol & progress bar YouTube di layar terkunci serta status unduhan. |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Menjaga layanan audio tetap hidup saat pindah aplikasi / layar mati. |
| `WAKE_LOCK` | Mencegah CPU tidur saat audio YouTube sedang diputar dengan layar mati. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Membuka pintasan pengaturan baterai **Tanpa pembatasan**. |

---

## Fitur Utama
- **Putar YouTube di Background & Layar Mati:** Suara tetap berjalan saat pindah aplikasi atau layar dikunci, dilengkapi notifikasi & **kontrol lock-screen** (**`-10d`**, **`Play/Pause`**, **`+10d`**, **`Stop`**, dan **progress bar/seekbar**). Dapat diaktifkan/nonaktifkan lewat **`⋮ > Putar di background`**.
- **Super Ringan & Hemat RAM (±1 MB):** 0 library UI tambahan; maksimal 2–3 tab aktif di memori (tab lama otomatis dibekukan `💤` bila tidak memutar media).
- **Homepage Native Instan:** Mengetuk **`+`** membuka halaman **Beranda** instan (0 MB WebView RAM) berisi pintasan **YouTube**, **Google**, **Wikipedia**, dan **GitHub**, otomatis mengikuti mode terang/gelap.
- **Tab Switcher Interaktif:**
  - **HP:** Tombol angka ringkas **`[N]`** membuka kartu tab interaktif lengkap dengan judul, domain, badge status (`Aktif`, `💤 Hemat RAM`, `🔒 Terkunci`), tombol **`×`** di tiap kartu, **`+ Baru`**, dan **`Tutup semua`**.
  - **Tablet (`>= 600dp`):** Deretan tab horizontal otomatis muncul di bawah bilah alamat (mendukung rotasi & split-screen).
- **Blokir Iklan & Anti-Redirect:** Pemblokir domain (`blocklist.txt` + `adclean.js` untuk YouTube/Spotify/umum), normalisasi domain FQDN bertitik, blokir popup tab otomatis, dan **`⋮ > Kunci domain (anti-redirect)`** untuk situs streaming.
- **Multi-Tab & Long-Press Menu:** Mendukung link `target="_blank"` yang aman serta tekan lama (**Buka di tab baru** / **Salin tautan**).
- **Unduhan Lengkap dengan Status:** Mengirim `Referer` & `User-Agent`, mendukung file `data:`, serta menampilkan notifikasi **Unduhan berhasil** / **Unduhan gagal**.
- **Mode Desktop & Cek Update In-App:** Tersedia di menu **`⋮`** (termasuk pembaca **Info RAM & ukuran APK**).

## Privasi & Keamanan
- Pemblokiran cookie pihak ketiga.
- `MIXED_CONTENT_NEVER_ALLOW` (mencegah subresource HTTP tidak aman di halaman HTTPS).
- Validasi URI file chooser (`content://` saja, melindungi file privat aplikasi).
- Konfirmasi sebelum mengunduh & pelepasan header `Cookie` saat redirect lintas domain / HTTPS→HTTP.
- Isolasi tab latar belakang & `android:allowBackup="false"`, build `release` non-debuggable (`isDebuggable = false`).

## Spesifikasi
- **Nama Aplikasi:** Browseran
- **Versi:** `0.12`
- **Minimum OS:** Android 10 (API 29) ke atas
- **Target SDK:** Android 14 (API 34) / Compile SDK 35
- **Ukuran APK:** ±1 MB (hanya `androidx.webkit`)

## Lisensi
`adclean.js` dan `blocklist.txt` diadaptasi dari `madriztra/Madify-Source` (MIT), lihat [LICENSE-Madify.txt](app/src/main/assets/LICENSE-Madify.txt).
