# Browseran

**Browseran** adalah browser Android super ringan (**±1 MB**) untuk **HP & Tablet** (Android 10+), dibangun dengan Kotlin dan System WebView bawaan perangkat, lengkap dengan pemblokir iklan YouTube & website, anti-redirect, serta **pemutaran YouTube di background (layar mati) dengan kontrol & progress bar di layar terkunci**.

---

## Download APK Langsung

**[⬇ Download Browseran.apk (Terbaru — v0.17)](https://github.com/ajianndaru99/browser-ajian/releases/latest/download/Browseran.apk)**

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
| `ACCESS_NETWORK_STATE` | Mendeteksi sinyal lemah/offline untuk mengaktifkan mode *cache-first* otomatis. |
| `POST_NOTIFICATIONS` | Menampilkan kontrol & progress bar YouTube di layar terkunci serta status unduhan. |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Menjaga layanan audio tetap hidup saat pindah aplikasi / layar mati. |
| `WAKE_LOCK` | Mencegah CPU tidur saat audio YouTube sedang diputar dengan layar mati. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Membuka pintasan pengaturan baterai **Tanpa pembatasan**. |

---

## Fitur Utama
- **Putar YouTube di Background & Layar Mati:** Suara tetap berjalan saat pindah aplikasi atau layar dikunci, dilengkapi notifikasi & **kontrol lock-screen** (**`Prev`**, **`Play/Pause`**, **`Next`**, **`Stop`**, dan **progress bar/seekbar**). Otomatis menurunkan resolusi ke **144p** saat layar mati (kembali normal saat layar dibuka) agar hemat RAM, baterai, dan kuota.
- **Super Ringan — Lancar di HP RAM 2 GB (~400–600 KB APK dengan R8):** Batas WebView hidup adaptif (`1` untuk RAM ≤ 3 GB, `2` untuk 3–5 GB, `3` untuk > 5 GB), tab lain otomatis dibekukan (`💤`) saat masuk background, dan pengecekan media adaptif agar hemat CPU/baterai.
- **Mode Sinyal Lemah & Cache-First:** Otomatis memprioritaskan cache saat koneksi putus/lambat (< 500 kbps). Tersedia toggle **`⋮ > Mode sinyal lemah`** (blokir gambar & font web berat) agar teks cepat terbuka walau sinyal jelek.
- **Manajemen Cache Cerdas:** Cache mempercepat loading; ukuran cache tampil di **`⋮ > Info RAM & cache`**, otomatis menghapus file usang **> 3 hari**, memberi peringatan jika melebihi **150 MB**, serta tombol **Hapus cache** yang aman bagi login/tab.
- **Homepage Native Instan & Pintasan Kustom:** Mengetuk **`+`** membuka halaman **Beranda** instan (0 MB WebView RAM) dengan pintasan yang bisa Anda tambah lewat **`⋮ > Sematkan ke Beranda`** (maks. 12) dan hapus dengan **tekan lama**.
- **Mode Baca & Cari di Halaman:** Menu **`⋮ > Mode baca`** merapikan artikel panjang menjadi tampilan teks bersih, dan **`⋮ > Cari di halaman`** mencari kata dengan navigasi `▲`/`▼`.
- **Antarmuka *Thumb-Friendly* di HP & Profesional di Tablet (Ikon Vektor Tajam, 0 Library UI):**
  - **HP (`< 600dp`):** Seluruh kontrol berada di **zona ibu jari (bawah layar)** — pil alamat membulat + `+` tepat di atas bilah navigasi bawah (`←`, `→`, `⌂`, `[N]`, `⋮`), Beranda ramah ibu jari, dan Tab Switcher menempel di bawah layar; area atas layar 100% lega untuk konten web!
  - **Tablet (`>= 600dp`):** Tata letak desktop profesional di bagian atas — deretan tab horizontal + `+` di baris pertama, toolbar navigasi lengkap di baris kedua, mendukung rotasi & split-screen.
- **Mode Desktop Per-Tab yang Ringan:** Hanya berlaku pada tab yang Anda aktifkan (`⋮ > Mode desktop`), memakai viewport **`980px`** standar Chrome (~40% lebih ringan bagi GPU) dan tidak memengaruhi tab YouTube/lainnya.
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
- **Versi:** `0.17`
- **Minimum OS:** Android 10 (API 29) ke atas
- **Target SDK:** Android 14 (API 34) / Compile SDK 35
- **Ukuran APK:** ±400–600 KB (R8 minify + shrink, hanya `androidx.webkit`)

## Lisensi
`adclean.js` dan `blocklist.txt` diadaptasi dari `madriztra/Madify-Source` (MIT), lihat [LICENSE-Madify.txt](app/src/main/assets/LICENSE-Madify.txt).
