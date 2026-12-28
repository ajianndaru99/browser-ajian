# Browser Ringan (v0.3)

Android 10+ (HP & Tablet). Kotlin + System WebView + Adblock bawaan.

## Fitur Utama
- **Sangat ringan & hemat RAM:** Maksimal 2–3 tab aktif di memori (otomatis membekukan `💤` tab lama saat tidak memutar audio/video atau saat RAM menipis).
- **Adaptif HP & Tablet:**
  - **Tablet (`>= 600dp`):** Deretan tab horizontal otomatis tampil di bawah bilah alamat (mendukung rotasi & split-screen).
  - **HP:** Tampilan ringkas dengan penghitung `Tab (N)` agar layar konten maksimal.
- **Mode Desktop:** Bisa dinyalakan lewat menu `⋮` (otomatis beralih antara YouTube seluler & desktop).
- **Adblock & Privasi:** Pemblokir domain iklan/pelacak (`blocklist.txt` + `adclean.js` untuk YouTube/Spotify/umum), normalisasi domain FQDN bertitik, pemblokiran cookie pihak ketiga, `MIXED_CONTENT_NEVER_ALLOW`, dan `android:allowBackup="false"`.
- **Dukungan Harian:** Indikator progres pemuatan halaman, video layar penuh, unduhan file (dengan konfirmasi & penanganan cookie aman saat redirect), unggah file (`<input type="file">` dengan validasi URI `content://`), dan bisa dipilih sebagai browser bawaan untuk membuka tautan dari aplikasi lain.

## Cara Build & Install (GitHub Actions)
1. Buat repositori GitHub baru (boleh privat), unggah **seluruh** isi folder proyek termasuk folder `.github` *(disarankan jangan ikut mengunggah folder `security-audit` ke repo GitHub)*.
2. Buka tab **Actions > Build APK > Run workflow** (juga otomatis berjalan setiap `push`).
3. Setelah selesai (centang hijau), unduh artifact **`apk`**, ekstrak, lalu pasang **`app-release.apk`** (`isDebuggable = false`) di HP dan Tablet (izinkan *Instal aplikasi tidak dikenal*).
4. Jika build gagal, salin pesan error dari log Actions.

*Catatan: Build release sementara memakai debug keystore bawaan runner GitHub Actions sehingga kunci tanda tangan bisa berubah antar build; hapus instalasi versi lama sebelum memasang build baru (atau konfigurasikan keystore tetap via GitHub Secrets untuk update langsung).*

## Belum Ada
Riwayat penjelajahan, bookmark, tab privat/incognito, daftar putih adblock per situs.

## Lisensi
`adclean.js` dan `blocklist.txt` diadaptasi dari `madriztra/Madify-Source` (MIT), lihat `app/src/main/assets/LICENSE-Madify.txt`.
