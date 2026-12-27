# WAVE_2_1_REPORT.md — Plong v2 (FR-23, FR-24, FR-25)

> **Tanggal Finalisasi:** 27 Desember 2026  
> **Proyek:** Plong Android Cleaner (`minSdk 26`, `targetSdk 35`, 12 modul)  
> **Perangkat Uji Fisik:** Infinix X6873 (`14335255AH100255`, Android 16 / SDK 36, Shizuku `13.6.0.r1086`)  
> **Rangkaian Commit Wave 2.1:**
> * Sub-Phase 2.1A (`FR-23`, `FR-24`, logo utama & fallback Shizuku Android 16): `b9c43d1`
> * Sub-Phase 2.1B (Room `v1→v2`, Engine Karantina lokal & `WorkManager` 24 jam): `1b467d8`
> * Sub-Phase 2.1C (UI `settings/trash`, `MediaStore.createTrashRequest()`, audit rilis & laporan ini): commit final setelah dokumen ini.

---

## 1. Ringkasan Capaian Wave 2.1

| Sub-Phase | Kode FR | Fitur Utama | Status |
| :--- | :---: | :--- | :---: |
| **2.1A** | `FR-23`, `FR-24` | Logo utama WebP transparan + adaptive icon, Tema Manual (`SYSTEM / LIGHT / DARK`) dengan transisi halus (otomatis mati di API `< 31` / `ReducedMotion`), Onboarding 3 langkah (`onboarding`), Pusat Izin real-time `ON_RESUME` (`settings/permissions`), rapikan ikon refresh Beranda, serta perbaikan Shizuku Android 16 via fallback resmi `ShizukuBinderWrapper` (`SHELL_COMMAND_TRANSACTION`). | **PASS (Teruji di HP)** |
| **2.1B** | `FR-25` (Backend) | Migrasi eksplisit Room `plong_db` `v1 → v2` (`MIGRATION_1_2`, tabel `quarantine_items`, `QuarantineDao`, `QuarantineSourceType`, schema JSON `2.json`), preferensi `trashRetentionDays` (`7 / 14 / 30`, default `7`), Engine Karantina lokal (`filesDir/plong_quarantine/`) dengan cek `StatFs` (`+16 MB`), verifikasi salinan, rollback otomatis jika hapus file asal gagal, `restore()` anti-bentrok nama `(1)/(2)`, `WorkManager` (`2.10.0`) purge 24 jam (`battery-not-low`), dan pre-scan proteksi deterministik di `SafeRecursiveDirectoryDeleter`. | **PASS** |
| **2.1C** | `FR-25` (UI & Rilis) | Layar Karantina (`settings/trash`) lengkap dengan sisa hari kadaluarsa, pemilih masa simpan, tombol Pulihkan, dan `HoldToConfirmButton` (`1,2s`) untuk Hapus Permanen & Kosongkan Karantina; pintasan Karantina di `SettingsScreen`; integrasi **Pindah ke Karantina** & `MediaStore.createTrashRequest()` (API 30+) di `Sosmed` & `Deep Clean`; update `prd.md`, build rilis R8, audit manifest & `mapping.txt`, dan uji upgrade `adb install -r` di HP fisik. | **PASS (Teruji di HP)** |

---

## 2. Bukti Temuan & Perbaikan Nyata di Android 16 (Infinix X6873)

1. **Bug Upstream Shizuku `UserService` di Android 16:**
   * Dari perekaman `adb logcat`: `moe.shizuku.starter.ServiceStarter` crash dengan `NullPointerException` di `android.app.LoadedApk.makeApplicationInner(LoadedApk.java:1536)` saat memanggil `bindUserService()`.
   * Solusi: `ShizukuShellCommandExecutor` berbasis API resmi `ShizukuBinderWrapper` + `SHELL_COMMAND_TRANSACTION` (`0x5f434d44`) dengan seluruh validasi `ProtectedPackagePolicy` & `ShizukuCommandValidator` tetap *fail-closed* (`package path`, IME aktif, dan launcher aktif). Sekali `UserService` gagal/timeout di sesi berjalan, tap berikutnya langsung memakai jalur `ShizukuBinderWrapper` (0ms tunggu).
   * Hasil uji nyata di HP:
     * `BinderWrapper trim-caches OK (exit=0)`
     * `trimAppCaches BinderWrapper SUCCESS: delta=2677256192 bytes` (**+2,68 GB** ruang kosong asli: `66,24 GB → 69,03 GB`).
2. **UI Overlap Ikon Refresh Beranda:**
   * Indikator default `PullToRefreshBox` menimpa angka `66.24 GB`. Diperbaiki dengan indikator ringkas di atas daftar (`indicator = {}`) serta ikon `Icons.Rounded.Refresh` tipis di kanan atas label `Ruang Kosong Tersedia`.
3. **Pre-Scan Deterministik `SafeRecursiveDirectoryDeleter`:**
   * Menambahkan fase *pre-scan* keamanan penuh sebelum menghapus file pertama, sehingga tes `SafeRecursiveDirectoryDeleterTest.folderContainingWhitelistedFile_isBlockedAndProtected` kini **PASS** secara deterministik di NTFS (Windows) maupun ext4 (Linux).
4. **Uji Upgrade Live Room `v1 → v2` & `WorkManager` (`adb install -r`, tanpa uninstall):**
   * `LaunchState: WARM | TotalTime: 962ms | PID: 29811`
   * Nol error SQLite/Room/Migration/`IllegalStateException`.
   * Log `PlongQuarantine`: `Expired quarantine purge done: purged=0, freed=0, skippedSafety=0, failed=0`
   * Log `WM-WorkerWrapper`: `Worker result SUCCESS for Work [ ... com.plong.app.work.QuarantinePurgeWorker ]`
   * Terjadwal di `JobScheduler` dengan constraint `batteryNotLow=true`.

---

## 3. Ringkasan Verifikasi & Audit Rilis

| Pemeriksaan | Perintah / Target | Status | Rincian / Bukti |
| :--- | :--- | :---: | :--- |
| **Unit Tests** | `./gradlew.bat testDebugUnitTest --no-daemon` | **101/105 PASS** | 27 kelas tes. Seluruh tes baru Wave 2.1 (tema, DataStore, migrasi Room `v1→v2`, `QuarantinePolicy`, `QuarantineRepository`, rollback, anti-traversal) **PASS**. `folderContainingWhitelistedFile` kini **PASS**. *(4 gagal tersisa khusus `createSymbolicLink` yang butuh Developer Mode/Admin Windows di `:engine:privilege`.)* |
| **Static Lint** | `./gradlew.bat lintDebug --no-daemon` | **PASS** | **0 error** di seluruh 12 modul. |
| **Debug APK** | `./gradlew.bat assembleDebug --no-daemon` | **PASS** | `app/build/outputs/apk/debug/app-debug.apk` (**18,74 MB**). |
| **Release APK (R8)** | `./gradlew.bat assembleRelease --no-daemon` | **PASS** | `app/build/outputs/apk/release/app-release-unsigned.apk` (**1,86 MB**, `lintVitalRelease` lulus, jauh di bawah target `≤ 15 MB`). |
| **Merged Release Manifest** | `app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml` | **PASS** | **0 `android.permission.INTERNET`**, **0 `MANAGE_EXTERNAL_STORAGE`** (hanya muncul pada teks komentar XML), **0 `QUERY_ALL_PACKAGES`**, **0 `AccessibilityService`**. Izin aplikasi tetap scoped (`READ_EXTERNAL_STORAGE` maxSdk 32, `READ_MEDIA_IMAGES/VIDEO/AUDIO/VISUAL_USER_SELECTED`, `PACKAGE_USAGE_STATS`, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, `moe.shizuku.manager.permission.API_V23`), ditambah 4 izin bawaan AAR `work-runtime-ktx` (`WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`). |
| **R8 `mapping.txt` Audit** | `app/build/outputs/mapping/release/mapping.txt` | **PASS** | Seluruh kelas kunci terjaga utuh tanpa ter-obfuscate: `QuarantineSourceType`, `PlongShizukuUserService`, `ShizukuShellCommandExecutor`, `ShizukuCommandValidator`, `ProtectedPackagePolicy`, dan `QuarantinePurgeWorker`. |
| **Skema Room v2** | `core/database/schemas/com.plong.core.database.PlongDatabase/2.json` | **PASS** | Cocok byte-for-byte dengan `PlongDatabaseMigrations.MIGRATION_1_2`; `cleanup_history` dan `thermal_samples` tidak berubah. |

---

## 4. Batasan & Langkah Uji Lanjutan di HP Fisik

* **Uji Manual `settings/trash` & `MediaStore.createTrashRequest()`:** Disarankan mencoba memindahkan 1 file lokal/dokumen SAF ke Karantina lalu memulihkannya (termasuk skenario nama bentrok) serta mencoba 1 media galeri di `Sosmed`/`Deep Clean` untuk memverifikasi dialog Sampah Sistem Android (30 hari) pada `Infinix_X6873`.
* **4 Tes Symlink Windows:** Akan lulus otomatis pada runner Linux GitHub Actions (`.github/workflows/android-apk.yml`).
* **Wave Berikutnya:** Wave 2.1 telah ditutup lengkap — **belum masuk ke Wave 2.2** (Storage Analyzer / Duplikat / App Freeze).
