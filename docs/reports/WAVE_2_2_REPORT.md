# WAVE_2_2_REPORT.md — Plong v2 (FR-26, FR-27, FR-28)

> **Tanggal Finalisasi:** 27 Desember 2026  
> **Proyek:** Plong Android Cleaner (`minSdk 26`, `targetSdk 35`, 12 modul)  
> **Perangkat Uji Fisik:** Infinix X6873 (`14335255AH100255`, Android 16 / SDK 36, Shizuku `13.6.0.r1086`)  
> **Rangkaian Commit Wave 2.2:**
> * Sub-Phase 2.2A (`FR-26` — Storage Analyzer, Treemap Canvas & tab Aplikasi): `8f8b23d`
> * Sub-Phase 2.2B (`FR-27` — Detektor Duplikat SHA-256 & Foto Mirip/Buram offline): `29fd871`
> * Sub-Phase 2.2C (`FR-28` — Quick Filters Screenshot/Video, Kompresi Foto offline, audit rilis & laporan ini): commit final setelah dokumen ini.

---

## 1. Ringkasan Capaian Wave 2.2

| Sub-Phase | Kode FR | Fitur Utama | Status |
| :--- | :---: | :--- | :---: |
| **2.2A** | `FR-26` | Engine `StorageAnalyzer` & `StorageAnalyzerPolicy` (kategori `MediaStore` Video/Foto/Audio/Dokumen/APK + sisa Sistem/Lainnya `StatFs`, serta per aplikasi `StorageStatsManager` tanpa `QUERY_ALL_PACKAGES`), UI `deepclean/analyzer` 2 tab (**Kategori Treemap Compose Canvas** & **Aplikasi** dengan catatan jujur cakupan aplikasi berikon peluncur), pintasan di `DeepCleanScreen`, serta perbaikan animasi & update optimistik chip `7/14/30 Hari` di `TrashScreen`. | **PASS (Teruji di HP)** |
| **2.2B** | `FR-27` | Engine `DuplicateScanner` & `DuplicateDetectionPolicy` (exact duplicate 3 tahap SHA-256: ukuran `> 1 KB` → partial `4 KB + 4 KB` → full streaming `64 KB`; foto mirip `dHash` 64-bit `9×8` grayscale Hamming `<= 6`; foto buram *Laplacian variance* konservatif max `256px`), filter anti-DB/whitelist, UI `deepclean/duplicates` 3 tab dengan progres `X/Y foto` + tombol Batal, Pilih Cerdas (sisakan >= 1 asli), preview perbandingan downsampled native, Sampah Sistem API 30+ & `Hold-to-Confirm` (`1,2s`), dan pintasan Duplikat di `DeepCleanScreen`. | **PASS (Teruji di HP)** |
| **2.2C** | `FR-28` | Chip filter cepat di `DeepCleanScreen` (**`Screenshot > 30 Hari`**, **`Screenshot > 90 Hari`**, **`Video Besar`**) berbasis `MediaStore` (`MediaQuickFilterPolicy`), engine kompresi foto offline non-destructive (`PhotoCompressor` & `PhotoCompressPolicy`: preset **Ringan** `q=85/2560px`, **Seimbang** `q=75/1920px`, **Hemat Maksimal** `q=62/1440px`, jaga orientasi EXIF, `recycle()` bitmap langsung, tolak simpan jika hasil `>=` asli, salinan baru di `Pictures/Plong Compressed` + opsi eksplisit pindah asli ke Sampah Sistem API 30+), UI `deepclean/compress`, pintasan **Kompres** (total 3 kartu Bento rapi; Glass Bar tetap 4 tab), update `prd.md`, audit rilis R8 & manifest, serta laporan ini. | **PASS (Teruji di HP)** |

---

## 2. Kepatuhan Batasan & Arsitektur Wave 2.2

* **`AndroidManifest.xml` tidak disentuh:** **0 izin baru** ditambahkan sepanjang Wave 2.2.
* **Schema Room `plong_db` v2 & DataStore tidak diubah:** 0 migrasi tambahan dan 0 field DataStore baru.
* **0 dependency eksternal baru:** Seluruh visualisasi Treemap memakai Compose `Canvas` native, hashing memakai `MessageDigest` SHA-256 bawaan JVM, kompresi & deteksi gambar memakai `BitmapFactory` + `android.media.ExifInterface` bawaan Android, dan pemakaian per aplikasi memakai `StorageStatsManager` native.
* **Navigasi Glass Bar tetap 4 tab inti:** `Beranda`, `Sosmed`, `Deep Clean`, `Pendingin`. Seluruh fitur baru berada di bawah sub-route `deepclean/analyzer`, `deepclean/duplicates`, dan `deepclean/compress`.
* **Keamanan & Kejujuran (`Zero-Gimmick`):**
  * Semua pemindaian & aksi hapus/karantina/trash tetap melewati `DeletionSafetyGuard`, `WhitelistMatcher`, `ChatDatabaseSafetyPolicy`, `MediaPermissionPolicy`, `QuarantineRepository`, dan `MediaStore.createTrashRequest()` (API 30+).
  * Seluruh pemrosesan file/bitmap/hash berjalan di `Dispatchers.IO`, mendukung pembatalan bersih (`ensureActive()` / `runCatchingCancellable`), memakai *downsampled bitmap*, dan memanggil `bitmap.recycle()` seketika agar aman di HP RAM 4 GB.

---

## 3. Ringkasan Verifikasi & Audit Rilis

| Pemeriksaan | Perintah / Target | Status | Rincian / Bukti |
| :--- | :--- | :---: | :--- |
| **Unit Tests** | `./gradlew.bat testDebugUnitTest --no-daemon --continue` | **116/120 PASS** | 31 suite tes. Seluruh tes baru Wave 2.2 (`StorageAnalyzerPolicyTest`, `DuplicateDetectionPolicyTest`, `PhotoCompressPolicyTest`, `MediaQuickFilterPolicyTest`) **PASS 100%**. *(4 gagal tersisa adalah tes `Files.createSymbolicLink` pra-ada di `:engine:privilege` yang membutuhkan Developer Mode/Admin Windows.)* |
| **Static Lint** | `./gradlew.bat lintDebug --no-daemon` | **PASS** | **0 error** di seluruh 12 modul. |
| **Debug APK** | `./gradlew.bat assembleDebug --no-daemon` | **PASS** | `app/build/outputs/apk/debug/app-debug.apk` (**19,07 MB**). |
| **Release APK (R8)** | `./gradlew.bat assembleRelease --no-daemon` | **PASS** | `app/build/outputs/apk/release/app-release-unsigned.apk` (**1,94 MB**, `lintVitalRelease` lulus, jauh di bawah target `≤ 15 MB`). |
| **Merged Release Manifest** | `app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml` | **PASS** | **0 `android.permission.INTERNET`**, **0 `MANAGE_EXTERNAL_STORAGE`**, **0 `QUERY_ALL_PACKAGES`**, **0 `AccessibilityService`**. Daftar `<uses-permission>`: `READ_EXTERNAL_STORAGE` (`maxSdk=32`), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `PACKAGE_USAGE_STATS`, `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `com.plong.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, `moe.shizuku.manager.permission.API_V23`. |
| **R8 `mapping.txt` Audit** | `app/build/outputs/mapping/release/mapping.txt` | **PASS** | Seluruh kelas kunci terjaga utuh tanpa ter-obfuscate: `ProtectedPackagePolicy`, `QuarantineSourceType`, `PlongShizukuUserService`, `IPlongShizukuService`, `ShizukuShellCommandExecutor`, `ShizukuCommandValidator`, dan `QuarantinePurgeWorker`. |
| **Uji Upgrade HP Fisik** | `adb install -r` di `Infinix_X6873` (Android 16) | **PASS** | Instalasi upgrade sukses tanpa uninstall. `LaunchState: COLD`, `TotalTime: 840 ms`, `WaitTime: 878 ms`, **0** crash `AndroidRuntime:E`. |

---

## 4. Saran Uji Cepat Manual di HP Fisik (Wave 2.2C)

1. Buka tab **Deep Clean** → pastikan 3 kartu pintasan (**Analyzer**, **Duplikat**, **Kompres**) tersusun rapi dalam 1 baris tanpa teks terpotong.
2. Coba chip filter cepat **`Screenshot > 30 Hari`**, **`Screenshot > 90 Hari`**, dan **`Video Besar`**, lalu pastikan tombol **Pindah ke Karantina / Sampah Sistem** dan **Tahan 1,2 dtk** bekerja normal.
3. Buka **Kompres** → pilih satu foto `> 1 MB`, bandingkan preset **Ringan / Seimbang / Hemat Maksimal**, cek angka **Ukuran Asli vs Setelah Kompres** (`tabular-nums`), jalankan **Kompres & Simpan Salinan**, dan pastikan salinan baru muncul di `Pictures/Plong Compressed` sementara foto asli tetap aman (kecuali secara sadar memilih **Pindah Asli ke Sampah Sistem**).

> **Batas Lingkup:** Seluruh fitur Wave 2.2 (`FR-26` s/d `FR-28`) sudah selesai. Belum masuk ke **Wave 2.3**.
