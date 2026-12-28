# Browser Ringan

Browser Android super ringan (**< 1 MB**) untuk **HP & Tablet** (Android 10+), dibangun dengan Kotlin dan System WebView bawaan perangkat, lengkap dengan pemblokir iklan YouTube & website.

---

## Download APK Langsung

**[⬇ Download BrowserRingan.apk (Terbaru)](https://github.com/ajianndaru99/browser-ajian/releases/latest/download/BrowserRingan.apk)**

Atau buka halaman **[Releases](https://github.com/ajianndaru99/browser-ajian/releases/latest)** (juga muncul di halaman depan repo bagian kanan/bawah **Releases**). Tidak perlu login GitHub dan tidak perlu ekstrak `.zip`.

### Cara Pasang di HP & Tablet
1. Ketuk tautan **Download BrowserRingan.apk** di atas.
2. Buka file hasil unduhan.
3. Jika diminta, izinkan **Instal aplikasi tidak dikenal** untuk browser yang mengunduh.
4. Selesai — buka **Browser Ringan**!

*Catatan: Jika memperbarui dari build lama dan gagal pasang ("Aplikasi tidak terinstal"), hapus dulu versi lama lalu pasang versi baru (karena kunci tanda tangan build otomatis dapat berubah).*

---

## Fitur Utama
- **Super ringan & hemat RAM (~1 MB):** Hanya mempertahankan 2–3 tab aktif di memori; tab lama otomatis dibekukan (`💤`) saat tidak memutar audio/video atau saat RAM menipis.
- **Adaptif HP & Tablet:**
  - **Tablet (`>= 600dp`):** Deretan tab horizontal otomatis muncul di bawah bilah alamat (mendukung rotasi layar & split-screen).
  - **HP:** Tampilan ringkas dengan tombol penghitung `Tab (N)` agar area halaman maksimal.
- **Blokir Iklan Bawaan:** Pemblokir domain iklan/pelacak (`blocklist.txt` + `adclean.js` untuk YouTube, Spotify, dan situs umum), termasuk normalisasi domain bertitik FQDN.
- **Mode Desktop:** Dapat diaktifkan lewat menu `⋮` (otomatis beralih antara YouTube seluler dan desktop).
- **Pemakaian Harian Lengkap:** Indikator progres pemuatan halaman, video layar penuh, unduhan file, unggah file (`<input type="file">`), dan dapat dipilih sebagai browser default untuk membuka tautan dari aplikasi lain.

## Privasi & Keamanan
- Pemblokiran cookie pihak ketiga.
- `MIXED_CONTENT_NEVER_ALLOW` (mencegah subresource HTTP tidak aman di dalam halaman HTTPS).
- Validasi URI hasil file chooser (`content://` saja, melindungi file privat aplikasi).
- Konfirmasi sebelum mengunduh file & perlindungan cookie saat redirect lintas domain / HTTPS→HTTP.
- Isolasi tab latar belakang (tidak dapat membuka file chooser atau fullscreen di atas tab aktif).
- `android:allowBackup="false"` dan build `release` non-debuggable (`isDebuggable = false`).

## Spesifikasi
- **Versi:** `0.3`
- **Minimum OS:** Android 10 (API 29) ke atas
- **Target SDK:** Android 14 (API 34) / Compile SDK 35
- **Ukuran APK:** ±1 MB

## Build Mandiri (GitHub Actions)
Setiap `push` ke branch `main` otomatis membangun `BrowserRingan.apk` melalui **Actions > Build APK** dan memperbarui halaman **Releases** (`latest`).

## Belum Ada
Riwayat penjelajahan, bookmark, tab privat/incognito, daftar putih adblock per situs.

## Lisensi
`adclean.js` dan `blocklist.txt` diadaptasi dari `madriztra/Madify-Source` (MIT), lihat [LICENSE-Madify.txt](app/src/main/assets/LICENSE-Madify.txt).
