# Browseran

**Browseran** adalah browser Android super ringan (**±1 MB**) untuk **HP & Tablet** (Android 10+), dibangun dengan Kotlin dan System WebView bawaan perangkat, lengkap dengan pemblokir iklan YouTube & website serta perlindungan anti-redirect.

---

## Download APK Langsung

**[⬇ Download Browseran.apk (Terbaru — v0.7)](https://github.com/ajianndaru99/browser-ajian/releases/latest/download/Browseran.apk)**

Atau buka halaman **[Releases](https://github.com/ajianndaru99/browser-ajian/releases/latest)** (juga muncul di halaman depan repo). Tidak perlu login GitHub dan tidak perlu ekstrak `.zip`.

### Cara Pasang & Update
1. Ketuk tautan **Download Browseran.apk** di atas.
2. Buka file hasil unduhan dan izinkan **Instal aplikasi tidak dikenal** jika diminta.
3. Untuk mengecek pembaruan berikutnya langsung dari dalam aplikasi, buka menu **`⋮ > Cek update`**.
4. Dengan keystore tetap yang aktif di GitHub Secrets, update akan **langsung menimpa versi lama tanpa uninstall** dan tanpa kehilangan tab/login.

---

## Fitur Utama
- **Super Ringan & Hemat RAM (±1 MB):** Hanya mempertahankan 2–3 tab aktif di memori; tab lama otomatis dibekukan (`💤`) saat tidak memutar audio/video atau saat RAM menipis.
- **Homepage Native Instan:** Mengetuk tombol **`+`** membuka halaman **Beranda** instan (0 MB WebView RAM) berisi pintasan cepat **YouTube**, **Google**, **Wikipedia**, dan **GitHub**, otomatis mengikuti mode terang/gelap.
- **Tab Switcher Interaktif:**
  - **HP:** Tombol angka ringkas di pojok atas membuka daftar kartu tab lengkap dengan judul, domain, badge status (`Aktif`, `💤 Hemat RAM`, `🔒 Terkunci`), tombol **`×`** di tiap tab, **`+ Baru`**, dan **`Tutup semua`**.
  - **Tablet (`>= 600dp`):** Deretan tab horizontal otomatis tampil di bawah bilah alamat (mendukung rotasi layar & split-screen).
- **Blokir Iklan & Anti-Redirect:**
  - Pemblokir domain iklan/pelacak (`blocklist.txt` + `adclean.js` untuk YouTube, Spotify, dan situs umum), termasuk normalisasi domain FQDN bertitik.
  - Memblokir popup tab baru otomatis & redirect iklan utama.
  - **Kunci Domain (`⋮ > Kunci domain`):** Mengunci tab pada satu domain agar iklan *click-overlay* di situs streaming tidak memindahkan halaman, sementara pemutar video `<iframe>` tetap jalan normal.
- **Multi-Tab & Long-Press Menu:** Mendukung link `target="_blank"` yang aman serta menu tekan lama (**Buka di tab baru** / **Salin tautan**).
- **Unduhan Lengkap dengan Status:** Mengirim `Referer` & `User-Agent`, mendukung file `data:`, dan menampilkan notifikasi jelas **Unduhan berhasil** / **Unduhan gagal** saat unduhan selesai.
- **Mode Desktop:** Dapat diaktifkan lewat menu `⋮` (otomatis beralih antara YouTube seluler dan desktop).
- **Cek Update In-App:** Menu `⋮ > Cek update` memeriksa rilis terbaru langsung dari GitHub Releases.

## Privasi & Keamanan
- Pemblokiran cookie pihak ketiga.
- `MIXED_CONTENT_NEVER_ALLOW` (mencegah subresource HTTP tidak aman di halaman HTTPS).
- Validasi URI hasil file chooser (`content://` saja, melindungi file privat aplikasi).
- Konfirmasi sebelum mengunduh file & pelepasan header `Cookie` saat redirect lintas domain / HTTPS→HTTP.
- Isolasi tab latar belakang (tidak dapat membuka file chooser atau fullscreen di atas tab aktif).
- `android:allowBackup="false"` dan build `release` non-debuggable (`isDebuggable = false`).

## Spesifikasi
- **Nama Aplikasi:** Browseran
- **Versi:** `0.7`
- **Minimum OS:** Android 10 (API 29) ke atas
- **Target SDK:** Android 14 (API 34) / Compile SDK 35
- **Ukuran APK:** ±1 MB (0 dependensi UI tambahan, hanya `androidx.webkit`)

## Build Mandiri (GitHub Actions)
Setiap `push` ke branch `main` otomatis membangun **`Browseran.apk`** melalui **Actions > Build APK** dan memperbarui halaman **Releases** (`latest`).

## Belum Ada
Riwayat penjelajahan, bookmark kustom, tab privat/incognito, daftar putih adblock per situs.

## Lisensi
`adclean.js` dan `blocklist.txt` diadaptasi dari `madriztra/Madify-Source` (MIT), lihat [LICENSE-Madify.txt](app/src/main/assets/LICENSE-Madify.txt).
