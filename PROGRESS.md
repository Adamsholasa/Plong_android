# PROGRESS.md — Plong

> **Terakhir diperbarui:** 27 Desember 2026 | **Acuan:** `prd.md` & `AGENTS.md`
> **Catatan buat AI:** Baca dulu bagian **Status Sekarang** sebelum mulai kerja, dan selalu tulis laporan perkembangan di sini pakai Bahasa Indonesia sehari-hari yang santai serta gampang dipahami.

## Status Sekarang

* **Tahap Sekarang:** `Plong v2 — Perbaikan 5 Temuan UX & Perapian Struktur Repo Selesai!`
* **Kerjaan Terakhir yang Beres:** `Rebase README.md dari GitHub, perbaiki 5 temuan UX dari rekaman layar HP (label Asli/Salinan duplikat + sort tertua/path terpendek, cakupan cepat 300 foto terbaru + jumlah kandidat sementara & RGB_565 di scan Mirip/Buram, transisi anti-ghosting NavHost & Deep Clean, opasitas Bottom Glass Bar 94% via LiquidGlassTier.NAV_BAR, dan pisahkan baris chip ukuran vs urutan di Deep Clean), lalu pindahkan 5 laporan historis ke docs/reports/ dan lengkapi tautan README.md`
* **Langkah Selanjutnya:** `Uji cepat 5 perbaikan UX di Infinix X6873 sebelum menyusun rencana Wave 2.3`
* **Status Pengecekan:** `[x] 117/121 unit test lulus (4 gagal khusus symlink Windows)` | `[x] lintDebug 0 error` | `[x] assembleDebug (19,09 MB)` | `[x] adb install -r sukses di Infinix X6873 (cold start 0,97 dtk)` | `[x] 5 laporan dipindah ke docs/reports/ & tautan README.md terverifikasi`

## Perkembangan per Tahap

Tanda: `[ ]` Belum mulai · `[/]` Lagi dikerjakan · `[x]` Beres & sudah dicek

### Phase 0 – Fondasi Awal

* [x] `0.1` Siapkan proyek Android multi-modul (Kotlin, Compose, Material 3, Hilt, daftar pustaka, dan R8) tanpa izin internet maupun akses semua file
* [x] `0.2` `:core:designsystem` — Tema kaca lembut warna mint-putih (otomatis ikut mode gelap HP), garis tepi kilau tipis `1px`, angka rapi sejajar (`tabular-nums`), dan aturan animasi pegas yang ramah HP lama
* [x] `0.3` `:core:database` (simpan riwayat bersih-bersih & catatan suhu di HP) dan `:core:datastore` (simpan pengaturan, daftar pengecualian/whitelist, dan izin folder)
* [x] `0.4` `:core:common` — Penghitung ukuran file (B sampai TB), pembaca ruang kosong asli HP, pendeteksi merek HP (Xiaomi/Infinix/Oppo), dan pembaca pengaturan kurangi animasi

### Phase 1 – Fitur Utama (`P0`)

* [x] `1.1` `:engine:privilege` — Jalur kerja standar yang ramah Play Store (akses media, pemilih folder, dan pintasan Info Aplikasi)
* [x] `1.2` `:engine:scanner` — Pemindai sampah aman harian (file sementara, catatan log, gambar mini cache, dan file APK bekas)
* [x] `1.3` `:feature:dashboard` — Layar Beranda kotak-kotak kaca (Bento), lingkaran kapasitas penyimpanan dengan angka bergulir, pil status saat scan + tombol Batal, serta tombol utama **"Gas Sikat!"**
* [x] `1.4` `:engine:scanner` — Pemindai media WhatsApp & Telegram dengan kunci keamanan permanen di mesin pemindai supaya database chat (`msgstore`, folder `Databases`, `Backups`) tidak pernah tersentuh
* [x] `1.5` `:feature:sosmed` — Tab WhatsApp & Telegram, filter jenis file, pratinjau cepat, kalimat penenang, dan tombol tahan `1,2 detik` untuk hapus permanen
* [x] `1.6` `:engine:scanner` — Pemindai mendalam untuk file berukuran besar, folder kosong, dan sisa folder aplikasi lama
* [x] `1.7` `:feature:deepclean` — Filter kategori terpisah, pencarian, pilihan batas ukuran file (`>50MB` s/d `>500MB`), urutkan daftar, dan tombol tahan `1,2 detik`
* [x] `1.8` `:engine:thermal` — Pembaca suhu baterai asli dan pelacak aplikasi yang paling aktif belakangan ini
* [x] `1.9` `:feature:cooler` — Layar Pendingin HP lengkap dengan angka suhu stabil, grafik tren singkat, daftar aplikasi boros, dan tombol hentikan aplikasi

### Phase 2 – Fitur Tambahan (`P1`)

* [x] `2.1` `:engine:privilege` — Dukungan opsional **Shizuku** buat bersih-bersih cache & hentikan aplikasi otomatis, tetap otomatis balik ke Mode Standar tanpa error kalau Shizuku belum dipasang atau mati
* [x] `2.2` `:feature:settings` — Halaman Pengaturan lengkap: sakelar Mode Shizuku, kelola Whitelist (geser untuk hapus + tombol batal/Undo), Riwayat Pembersihan dari database lokal, dan Tips khusus sesuai merek HP

### Phase 3 – Poles Tampilan, Optimasi & Audit Akhir (`P2`)

* [x] `3.1` Poles animasi halus: tombol **"Gas Sikat!"** berubah jadi **"Lagi nyapu..."** lalu centang tergambar + percikan singkat `360ms` → **"Mantap, Kelar!"**, angka bergulir per digit, tombol membal saat ditekan, tahan `1,2 detik` yang surut balik kalau dilepas, kartu bergetar singkat saat izin ditolak, tampilan muat bergelombang (skeleton), bilah navigasi kaca meluncur mulus, Undo di Whitelist, dan tarik layar untuk muat ulang
* [x] `3.2` Mode tampilan kaca ringan untuk Android 8–11 & HP RAM kecil, patuh penuh saat animasi HP dimatikan, pengecekan kode tanpa error, ukuran APK rilis R8 cuma **1,7 MB** (jauh di bawah batas `15 MB`), audit keamanan izin & pemrosesan latar tuntas, serta panduan uji manual di `docs/QA_CHECKLIST.md`

### Wave 2.1 – Fondasi UX v2 & Karantina (`FR-23`, `FR-24`, `FR-25`)

* [x] `2.1A` Tema manual (Sistem / Terang / Gelap + transisi halus), Onboarding 3 langkah, Pusat Izin (`ON_RESUME`), logo utama WebP transparan + adaptive icon, rapikan ikon refresh Beranda, dan fallback `ShizukuBinderWrapper` untuk bug Android 16 (`LoadedApk.makeApplicationInner`)
* [x] `2.1B` Migrasi Room v1→v2 (`quarantine_items` + `MIGRATION_1_2`), `trashRetentionDays`, Engine Karantina lokal + `WorkManager` 24 jam, dan pre-scan proteksi `SafeRecursiveDirectoryDeleter`
* [x] `2.1C` UI Karantina (`settings/trash`), `MediaStore.createTrashRequest` API 30+, update `prd.md`, audit rilis R8 & manifest, dan `docs/reports/WAVE_2_1_REPORT.md`

### Wave 2.2 – Storage Analyzer, Detektor Duplikat & Kompresi Foto (`FR-26`, `FR-27`, `FR-28`)

* [x] `2.2A` Storage Analyzer & Treemap interaktif (`deepclean/analyzer`), tab Aplikasi via `StorageStatsManager` (tanpa `QUERY_ALL_PACKAGES`), pintasan di `DeepCleanScreen`, dan perbaikan chip `7/14/30 Hari` di `TrashScreen`
* [x] `2.2B` Detektor file duplikat (SHA-256) & foto mirip/buram (`dHash` + *Laplacian variance*) offline (`deepclean/duplicates`)
* [x] `2.2C` Filter screenshot lama & video besar + kompresi foto offline (`deepclean/compress`), update `prd.md`, audit rilis R8, dan `docs/reports/WAVE_2_2_REPORT.md`

### Phase 4 – Rencana Versi 2 Lainnya (Nanti Dulu, Jangan Dikerjakan Sekarang)

* [ ] Pencari foto kembar & buram secara offline
* [ ] Pembeku aplikasi otomatis
* [ ] Peta visual penyimpanan (Treemap)
* [ ] Jalur Wireless ADB mandiri & opsi Root
* [ ] Jadwal pembersihan otomatis & pengingat pintar

## Keputusan & Deviasi dari `PRD.md`

* `23 Des 2026` — Pegangan utama dari `prd.md`: Mode Standar + opsi Shizuku, 100% tanpa internet & tanpa iklan, tampilan kaca mint-putih terang yang otomatis ikut mode gelap sistem.
* `23 Des 2026` — Layanan Shizuku dipasang di modul `:engine:privilege` agar rapi dan otomatis kembali ke Mode Standar kalau Shizuku tidak aktif.
* `23 Des 2026` — Sumber daya bahasa APK rilis diringkas ke bahasa Indonesia & Inggris saja supaya ukuran APK rilis cuma **1,7 MB**.
* `24 Des 2026` — Aturan baru ditambahkan ke `AGENTS.md`: semua pesan commit git dan laporan di `PROGRESS.md` wajib memakai Bahasa Indonesia sehari-hari yang santai dan mudah dipahami.
* `24 Des 2026` — **Keputusan Prinsip Permanen untuk Plong v2 (Phase 4) dan seterusnya:**
  1. Plong **100% gratis selamanya** buat semua pengguna.
  2. **Tidak ada iklan** dalam bentuk apa pun (tanpa pustaka iklan).
  3. **Tidak ada sistem berbayar, prabayar, langganan, donasi, atau fitur Pro yang dikunci** (rencana monetisasi/Pro di Phase 4 resmi dihapus).
  4. **Tidak ada sistem login, akun, atau pendaftaran**.
  5. Tetap **100% offline** tanpa izin `INTERNET` dan tanpa pelacak apa pun.

## Kendala / Yang Masih Perlu Dicek di HP Asli

* Karena pengerjaan dilakukan di komputer server, pengujian langsung di HP beneran RAM 4 GB (Xiaomi HyperOS/MIUI, Infinix XOS/HiOS, Oppo ColorOS) belum bisa dijalankan otomatis di sini. Semua langkah pengecekan manualnya sudah disiapkan lengkap di `docs/QA_CHECKLIST.md`.

## Catatan Sesi Terbaru

| Tanggal | Tahap | Yang Dikerjakan | Hasil Cek | Langkah Berikutnya |
| :--- | :--- | :--- | :--- | :--- |
| `23 Des 2026` | `Phase 0` | Bikin fondasi proyek multi-modul, tema kaca, database, penyimpanan pengaturan, dan utilitas dasar | Build debug & tes unit lulus | Lanjut Phase 1 |
| `23 Des 2026` | `Phase 1` | Bikin mesin standar, pemindai sampah/WA-Telegram/file besar, pantau suhu, dan 4 layar utama | Build debug & 23/23 tes lulus | Lanjut Phase 2 |
| `23 Des 2026` | `Phase 2` | Tambah mode opsional Shizuku dan layar Pengaturan (Whitelist, Riwayat, Tips HP) | Build debug & 27/27 tes lulus | Lanjut Phase 3 |
| `23 Des 2026` | `Phase 3` | Poles animasi tombol/angka/navigasi, cek lint 0 error, dan perkecil APK rilis pakai R8 | Semua 5 cek Gradle lulus, APK rilis **1,7 MB** | Lanjut audit akhir & panduan QA |
| `24 Des 2026` | `Audit Akhir & QA` | Tambah aturan bahasa santai di `AGENTS.md`, rapikan izin folder SAF ke jalur latar, audit izin manifest & keamanan chat WA/Telegram, dan bikin `docs/QA_CHECKLIST.md` | 29/29 tes lulus, build debug & rilis lulus (APK rilis **1,7 MB**), nol izin internet/semua file | Uji manual di HP fisik pakai `docs/QA_CHECKLIST.md` |
| `24 Des 2026` | `Otomasi Build APK` | Tambah `.github/workflows/android-apk.yml` buat tes otomatis, bikin APK debug tiap push ke `main`, plus opsi manual bikin APK rilis R8 | Sempat gagal di langkah `setup-android`, lalu diperbaiki pakai Android SDK bawaan runner + `sdkmanager` | Pantau build ulang di tab Actions GitHub |
| `24 Des 2026` | `Pembaruan Dokumen` | Kunci prinsip permanen di `prd.md`, `AGENTS.md`, dan `PROGRESS.md`: 100% gratis selamanya, tanpa iklan, tanpa fitur berbayar/Pro, tanpa login, dan 100% offline; hapus rencana monetisasi di Phase 4 | Dokumen sudah sinkron semua | Siap lanjut uji di HP fisik atau mulai rencana v2 |
| `24 Des 2026` | `Audit Kode v1` | Audit menyeluruh layar, navigasi, kesesuaian PRD, kejujuran angka/suhu, proteksi chat WA/Telegram, dan ketahanan crash lalu disimpan ke `docs/AUDIT_V1.md` | Laporan audit selesai tanpa mengubah kode dulu | Lanjut perbaikan keamanan bertahap dari P0 |
| `24 Des 2026` | `Penguatan Keamanan Tahap 0–1 (P0)` | Cek ulang semua modul & dependensi, pasang `ProtectedPackageRegistry` (lindungi Plong, Shizuku, launcher, keyboard aktif, dan sistem kritis sampai ke UserService Shizuku), kunci folder WA/Telegram + aturan fail-closed Android 11+ di sisa aplikasi, bangun `DeletionSafetyGuard` (cek symlink/path khusus file, cek izin & metadata khusus URI), serta wajib cek ulang Whitelist terbaru di semua pemindai sebelum hapus | **56/56 tes unit lulus** (27 tes keamanan baru) & `assembleDebug` sukses | Tunggu persetujuan pemilik proyek sebelum masuk Tahap 2 |
| `24 Des 2026` | `Penguatan Keamanan Tahap 2 (P1: 2B–2F)` | Commit Tahap 1 (`709c910`), tambah penghapusan folder rekursif aman per anak + cek ulang edge-case Whitelist, pisahkan konfirmasi hapus MediaStore media vs non-media di Dashboard/Deep Clean/Sosmed dengan status operasi jelas, hilangkan suhu palsu `30°C` jadi `--.-°C` + status tidak tersedia, rapikan izin Android 8–15 (`READ_MEDIA_VISUAL_USER_SELECTED`) + panduan Restricted Settings di Pendingin & Tips HP, rapikan status riwayat Force Stop (`ACTION_OPENED`/`STOP_CONFIRMED`/`STOP_FAILED`/`STOP_UNKNOWN`) tanpa ubah versi database, lalu tulis `docs/reports/PHASE_2_REPORT.md` | **81/81 tes unit lulus** (25 tes baru), `lintDebug` 0 error, `assembleDebug` (19 MB) & `assembleRelease` (**1,7 MB**) sukses, izin manifest rilis bersih | Tunggu persetujuan pemilik proyek sebelum lanjut ke Tahap 3 |
| `24 Des 2026` | `Penguatan Keamanan Tahap 3 (3A–3C & P2)` | Commit Tahap 2 (`2bf3920`), pisahkan angka estimasi awal vs byte terverifikasi terhapus vs delta ruang kosong StatFs di semua pemindai, refresh otomatis status Shizuku saat kembali ke layar Beranda/Pendingin/Pengaturan, cegah pembatalan scan tertelan di `runCatching` + tambah status `UNKNOWN`, tambah tombol trim cache Shizuku di Beranda kosong, tambah tombol Hentikan Semua (khusus Shizuku) di Pendingin, hapus fungsi nganggur, tambah kartu Transparansi Izin & Privasi di Pengaturan, lalu tulis `docs/reports/PHASE_3_REPORT.md` | **86/86 tes unit lulus** (5 tes baru), `lintDebug` 0 error, `assembleDebug` sukses | Tunggu persetujuan pemilik proyek sebelum masuk Tahap 4–6 |
| `24 Des 2026` | `Penguatan Keamanan Tahap 4–6 (Penutup v1.0)` | Commit Tahap 3 (`1470ab2`), lengkapi seluruh 20 skenario uji keamanan wajib (+4 tes baru), perketat aturan R8 full mode untuk Shizuku UserService & enum Room, audit ulang manifest gabungan rilis (nol izin internet/semua file/AccessibilityService), lalu tulis laporan akhir `docs/reports/SECURITY_HARDENING_REPORT.md` | **90/90 tes unit lulus**, `lintDebug` 0 error, `assembleDebug` (19 MB) & `assembleRelease` (**1,7 MB**) sukses, R8 mapping & manifest rilis bersih | Siap uji langsung di HP fisik sebelum masuk versi 2 |
| `27 Des 2026` | `Wave 2.1 — Sub-Phase 2.1A` | Pasang logo utama WebP transparan (`plong_logo.webp` 33,6 KB + adaptive foreground 14,6 KB), tambah tema manual (`SYSTEM/LIGHT/DARK`) + transisi halus (mati di API < 31 / reduced motion), buat layar Onboarding 3 langkah & Pusat Izin (`ON_RESUME`), rapikan ikon refresh Beranda agar tidak menimpa angka `GB`, serta tambah fallback resmi `ShizukuBinderWrapper` (`SHELL_COMMAND_TRANSACTION`) untuk mengatasi crash `LoadedApk.makeApplicationInner` pada Shizuku Android 16 | `lintDebug` 0 error, `assembleDebug` (18,12 MB), teruji langsung di **Infinix X6873 (Android 16)**: cold start **0,86 detik**, Shizuku sukses bersihkan **+2,68 GB** cache asli (`66,24 → 69,03 GB`). Catatan tes lokal Windows: 88/93 lulus (5 gagal khusus NTFS/symlink di `:engine:privilege` v1.0) | Lanjut susun rencana & eksekusi **Sub-Phase 2.1B** |
| `27 Des 2026` | `Wave 2.1 — Sub-Phase 2.1B` | Naikkan Room `plong_db` v1→v2 (`MIGRATION_1_2` eksplisit, tabel `quarantine_items`, `QuarantineDao`, `QuarantineSourceType`, ekspor schema `2.json`), tambah `trashRetentionDays` (`7/14/30`, default `7`) di DataStore, bangun Engine Karantina lokal (`filesDir/plong_quarantine/`) dengan cek ruang `+16 MB`, verifikasi ukuran salinan, rollback otomatis jika hapus file asal gagal, `restore()` anti-bentrok nama `(1)/(2)`, `WorkManager` (`2.10.0`) purge 24 jam (battery-not-low), serta pre-scan proteksi deterministik di `SafeRecursiveDirectoryDeleter` | **101/105 tes unit lulus** (`folderContainingWhitelistedFile` kini PASS; 4 gagal tersisa khusus izin symlink Windows), `lintDebug` 0 error, `assembleDebug` (**18,45 MB**), schema `2.json` cocok `MIGRATION_1_2`, 0 `INTERNET`/`MANAGE_EXTERNAL_STORAGE`/`AccessibilityService` | Berhenti untuk review sebelum lanjut ke **Sub-Phase 2.1C** |
| `27 Des 2026` | `Wave 2.1 — Sub-Phase 2.1C (Penutup Wave 2.1)` | Buat layar Karantina (`settings/trash`) lengkap dengan pemilih masa simpan `7/14/30` hari, tombol Pulihkan, dan `HoldToConfirmButton` (`1,2s`), tambah pintasan Karantina di `SettingsScreen`, integrasikan opsi **Pindah ke Karantina** & `MediaStore.createTrashRequest()` API 30+ di `Sosmed` & `Deep Clean`, perbarui `prd.md` (`FR-23` s/d `FR-25` & Room v2), audit manifest & R8 rilis, uji upgrade langsung di **Infinix X6873** (`adb install -r`), dan tulis `docs/reports/WAVE_2_1_REPORT.md` | **101/105 tes unit lulus**, `lintDebug` 0 error, `assembleDebug` (**18,74 MB**), `assembleRelease` (**1,86 MB**), R8 mapping & manifest rilis bersih (0 `INTERNET`/`MANAGE_EXTERNAL_STORAGE`/`QUERY_ALL_PACKAGES`/`AccessibilityService`), migrasi Room `v1→v2` & `QuarantinePurgeWorker` sukses di HP asli tanpa error | Siap review & uji manual Karantina sebelum rencana Wave 2.2 |
| `27 Des 2026` | `Wave 2.2 — Sub-Phase 2.2A` | Bangun engine `StorageAnalyzer` (kategori `MediaStore` + `StatFs` + per aplikasi `StorageStatsManager` tanpa `QUERY_ALL_PACKAGES`), algoritma Treemap proporsional (`StorageAnalyzerPolicy`), UI `deepclean/analyzer` 2 tab (Treemap Compose Canvas + daftar Aplikasi dengan catatan jujur), pintasan di `DeepCleanScreen`, serta perbaikan animasi + update optimistik chip `7/14/30 Hari` di `TrashScreen` | `StorageAnalyzerPolicyTest` 3/3 lulus, `lintDebug` 0 error, `assembleDebug` sukses, ter-install di **Infinix X6873** via `adb install -r` | Berhenti untuk review visual sebelum masuk **Sub-Phase 2.2B** |
| `27 Des 2026` | `Wave 2.2 — Sub-Phase 2.2B` | Bangun engine `DuplicateScanner` & `DuplicateDetectionPolicy` (exact duplicate 3 tahap SHA-256 `4KB+4KB` → streaming `64KB`, `dHash` 64-bit Hamming `<= 6`, *Laplacian variance* konservatif max `256px`, filter anti-DB/whitelist), UI `deepclean/duplicates` 3 tab dengan progres `X/Y foto` + tombol Batal, Pilih Cerdas (sisakan >= 1 asli), preview perbandingan downsampled native, Sampah Sistem API 30+ & `HoldToConfirmButton` (`1,2s`), dan pintasan Duplikat di `DeepCleanScreen` | `DuplicateDetectionPolicyTest` **5/5 lulus**, `lintDebug` 0 error, `assembleDebug` sukses, ter-install di **Infinix X6873** via `adb install -r` | Berhenti untuk review cepat sebelum masuk **Sub-Phase 2.2C** |
| `27 Des 2026` | `Wave 2.2 — Sub-Phase 2.2C (Penutup Wave 2.2)` | Tambah chip filter cepat `Screenshot > 30 Hari`, `Screenshot > 90 Hari`, & `Video Besar` di Deep Clean (`MediaQuickFilterPolicy`), engine kompresi foto offline non-destructive (`PhotoCompressor` & `PhotoCompressPolicy` dengan 3 preset, jaga EXIF, tolak hasil `>=` asli, salinan `Pictures/Plong Compressed` + opsi eksplisit Sampah Sistem API 30+), UI `deepclean/compress` & kartu pintasan **Kompres**, perbarui `prd.md` (`FR-26` s/d `FR-28`), audit rilis R8 & manifest, uji upgrade di **Infinix X6873**, dan tulis `docs/reports/WAVE_2_2_REPORT.md` | **116/120 tes unit lulus** (4 gagal khusus symlink Windows), `lintDebug` 0 error, `assembleDebug` (**19,07 MB**), `assembleRelease` (**1,94 MB**), manifest & R8 mapping bersih (0 `INTERNET`/`MANAGE_EXTERNAL_STORAGE`/`QUERY_ALL_PACKAGES`/`AccessibilityService`), cold start **0,84 dtk** tanpa crash | Siap uji manual Wave 2.2C sebelum menyusun rencana Wave 2.3 |
| `27 Des 2026` | `UI Polish Pass (antislop + Motion)` | Perbaiki kontras `thermalWarm` Light Mode (`#B86500` ke `#9E5500`, `5.50:1 PASS`), tambah `LiquidGlassTier` (`HERO/CARD/ROW`) & cache `specularBrush` agar baris `LazyColumn` ringan, perluas area sentuh ikon refresh Beranda ke `44.dp`, tambah `LiveStatusRadarDot` kondisional (`SCANNING`/`HOT`), *animated chart draw* pada grafik suhu `CoolerScreen` + pull-to-refresh non-overlap, seragamkan `PlongSlidingSegmentedBar` di Deep Clean & Sosmed, tambah slider **Before/After** downsampled (maks `520px`, `recycle()` aman) di `CompressPhotosScreen`, serta bersihkan seluruh emoji dekoratif `✨` | **116/120 tes unit lulus** (4 gagal khusus symlink Windows), `lintDebug` 0 error, `assembleDebug` (**19,08 MB**), 0 izin/dependency baru, cold start **0,82 dtk** di **Infinix X6873** tanpa crash | Uji visual di HP asli sebelum masuk rencana Wave 2.3 |
| `27 Des 2026` | `Perbaikan 5 Temuan UX & Rapikan Repo` | Perbaiki 5 temuan dari rekaman layar HP: label `Asli`/`Salinan` (hanya 1 asli tertua/path terpendek), opsi cepat `300 foto terbaru` vs `Semua foto` + progres jumlah kandidat sementara & decode `RGB_565` pada scan Mirip/Buram, transisi anti-ghosting di `PlongAppRoot` & `DeepCleanScreen`, opasitas `PlongGlassBottomBar` 94% (`LiquidGlassTier.NAV_BAR`), dan pisahkan baris chip ukuran vs urutan di Deep Clean; lalu pindahkan 5 laporan historis ke `docs/reports/` via `git mv` dan lengkapi tautan relatif di `README.md` | **117/121 tes unit lulus** (4 gagal khusus symlink Windows), `lintDebug` 0 error, `assembleDebug` (**19,09 MB**), cold start **0,97 dtk** di **Infinix X6873** tanpa crash, seluruh tautan `README.md` & `docs/reports/` terverifikasi | Siap cek cepat di HP sebelum masuk rencana Wave 2.3 |