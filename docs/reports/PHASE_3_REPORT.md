# PHASE_3_REPORT.md — Plong Security Hardening Phase 3 (Accuracy, Reliability & Polish P2)

> **Tanggal:** 24 Desember 2026  
> **Basis Commit Sebelum Phase 3:** `2bf3920` (*Rapikan hapus folder aman, dialog MediaStore, suhu baterai jujur, izin Android 13-15, dan riwayat pendingin*)  
> **Cakupan:** Phase `3A` (pemisahan pengukuran storage), Phase `3B` (refresh Shizuku saat `ON_RESUME`), Phase `3C` (konsistensi status error & `CancellationException`), dan 4 item P2 dari `docs/AUDIT_V1.md`.

---

## 1. Ringkasan Perubahan

### Phase 3A — Pemisahan Pengukuran Storage
* **`ScannerModels.kt`:** Menambahkan `StorageMeasurementSummary` dan memisahkan eksplisit pada `CleanupExecutionResult`:
  * `estimatedTargetBytes` — estimasi ukuran target sebelum penghapusan.
  * `reportedBytesDeleted` — byte file/URI yang benar-benar terverifikasi terhapus.
  * `measuredStorageDeltaBytes` — delta ruang kosong `StatFs` sebelum vs sesudah (dapat dipengaruhi aktivitas app lain).
  * `cacheTrimDeltaBytes` — delta `StatFs` khusus `pm trim-caches` Shizuku.
* **`QuickCleanScanner.kt`, `DeepCleanScanner.kt`, `SocialMediaScanner.kt`:** Menghapus pola lama yang menimpa `reportedBytesDeleted` dengan `statFsDelta`.
* **`DashboardScreen/ViewModel`, `DeepCleanViewModel`, `SosmedViewModel`:** Menampilkan angka terverifikasi terhapus secara utama dan menampilkan estimasi awal serta delta ruang kosong sistem (`StatFs`) sebagai informasi terpisah yang transparan.

### Phase 3B — Refresh Lifecycle Shizuku saat `ON_RESUME`
* **`PrivilegeEngine.kt`, `ShizukuEngine.kt`, `DelegatingPrivilegeEngine.kt`:** Menambahkan `refreshAvailability()` yang menyegarkan `shizukuController.refreshAvailability()` sehingga `activeModeFlow` langsung mencerminkan pencabutan izin/matinya layanan Shizuku.
* **`DashboardScreen/ViewModel` (`onResumeRefresh`), `CoolerScreen/ViewModel` (`onResumeRefresh`), `SettingsScreen/ViewModel` (`onResumeRefreshShizuku`):** Menyegarkan status Shizuku otomatis setiap `Lifecycle.Event.ON_RESUME` tanpa perlu restart aplikasi.

### Phase 3C — Konsistensi Status Error & `CancellationException`
* **`CancellableRunCatching.kt` (`:core:common`):** Menambahkan `runCatchingCancellable` yang selalu melempar ulang `CancellationException`.
* Mengganti seluruh `runCatching` pada blok `suspend` dan kueri kursor MediaStore (`ensureActive()`) di `QuickCleanScanner.kt`, `DeepCleanScanner.kt`, `SocialMediaScanner.kt`, `StandardEngine.kt`, `DeletionSafetyGuard.kt`, `DelegatingPrivilegeEngine.kt`, dan `CoolerViewModel.kt` agar pembatalan coroutine tidak pernah tertelan.
* **`CleanupEnums.kt` & `HistoryScreen.kt`:** Menambahkan `CleanupStatus.UNKNOWN` (tanpa ubah versi schema Room) dan `CleanupStatusResolver` agar status `SUCCESS` / `PARTIAL` / `FAILED` / `UNKNOWN` selalu akurat dan tidak pernah menyamarkan hasil ambigu sebagai `SUCCESS`.

### 4 Item P2 dari `docs/AUDIT_V1.md`
1. **Dashboard (Mode Shizuku saat `EMPTY`):** Menambahkan tombol **"Bersihkan Cache Sistem (Shizuku)"** (`QuickCleanScanner.trimSystemCachesViaShizuku()` & `DashboardViewModel.trimSystemCachesViaShizuku()`) sehingga `pm trim-caches` tetap bisa dijalankan meski tidak ada sampah temp/log/APK.
2. **CoolerScreen (Mode Shizuku):** Menambahkan aksi batch **"Hentikan Semua (Mode Shizuku)"** (`CoolerViewModel.forceStopAllViaShizuku()`) yang tetap memeriksa `ProtectedPackageRegistry` dan `whitelistPackages` pada setiap paket serta mencatat riwayat secara jujur.
3. **Pembersihan Dead Helper:** Menghapus helper tidak terpakai `DashboardViewModel.createStorageSettingsIntent()`.
4. **SettingsScreen:** Menambahkan kartu ringkas **"Transparansi Izin & Privasi"** (100% offline tanpa `INTERNET`, tanpa `AccessibilityService`, tanpa `MANAGE_EXTERNAL_STORAGE`, tanpa iklan/login, dan proteksi permanen database chat WA/Telegram).

---

## 2. Daftar File Baru & Diubah

* **File baru:**
  * `core/common/src/main/java/com/plong/core/common/coroutines/CancellableRunCatching.kt`
  * `core/common/src/test/java/com/plong/core/common/coroutines/CancellableRunCatchingTest.kt`
  * `engine/scanner/src/test/java/com/plong/engine/scanner/model/StorageMeasurementSummaryTest.kt`
* **File diubah:**
  * `core/database/src/main/java/com/plong/core/database/model/CleanupEnums.kt`
  * `core/database/src/test/java/com/plong/core/database/converter/PlongTypeConvertersTest.kt`
  * `engine/privilege/src/main/java/com/plong/engine/privilege/PrivilegeEngine.kt`
  * `engine/privilege/src/main/java/com/plong/engine/privilege/DelegatingPrivilegeEngine.kt`
  * `engine/privilege/src/main/java/com/plong/engine/privilege/StandardEngine.kt`
  * `engine/privilege/src/main/java/com/plong/engine/privilege/safety/DeletionSafetyGuard.kt`
  * `engine/privilege/src/main/java/com/plong/engine/privilege/shizuku/ShizukuEngine.kt`
  * `engine/scanner/src/main/java/com/plong/engine/scanner/model/ScannerModels.kt`
  * `engine/scanner/src/main/java/com/plong/engine/scanner/quick/QuickCleanScanner.kt`
  * `engine/scanner/src/main/java/com/plong/engine/scanner/deep/DeepCleanScanner.kt`
  * `engine/scanner/src/main/java/com/plong/engine/scanner/social/SocialMediaScanner.kt`
  * `feature/dashboard/src/main/java/com/plong/feature/dashboard/DashboardViewModel.kt`
  * `feature/dashboard/src/main/java/com/plong/feature/dashboard/DashboardScreen.kt`
  * `feature/deepclean/src/main/java/com/plong/feature/deepclean/DeepCleanViewModel.kt`
  * `feature/sosmed/src/main/java/com/plong/feature/sosmed/SosmedViewModel.kt`
  * `feature/cooler/src/main/java/com/plong/feature/cooler/CoolerViewModel.kt`
  * `feature/cooler/src/main/java/com/plong/feature/cooler/CoolerScreen.kt`
  * `feature/settings/src/main/java/com/plong/feature/settings/SettingsViewModel.kt`
  * `feature/settings/src/main/java/com/plong/feature/settings/SettingsScreen.kt`
  * `feature/settings/src/main/java/com/plong/feature/settings/HistoryScreen.kt`
  * `PROGRESS.md`

---

## 3. Hasil Verifikasi

Perintah: `./gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon`

* **Unit Tests (`testDebugUnitTest`):** **PASS — 86/86 lulus** (0 gagal, 0 dilewati; +5 tes baru Phase 3: `CancellableRunCatchingTest` 2 tes, `StorageMeasurementSummaryTest` 2 tes, `PlongTypeConvertersTest` +1 tes `CleanupStatusResolver` & `UNKNOWN`).
* **Lint (`lintDebug`):** **PASS — 0 error** di seluruh 12 modul.
* **Debug Build (`assembleDebug`):** **PASS** (`app/build/outputs/apk/debug/app-debug.apk` = 19 MB).
* **Regresi Phase 1 & 2:** **Nihil** — seluruh filter keamanan dan desain Liquid Glass terjaga utuh.

---

## 4. Langkah Selanjutnya (Menunggu Persetujuan)

* **Phase 4:** Melengkapi pengujian untuk seluruh 20 skenario wajib keamanan.
* **Phase 5:** Audit penuh build Debug & Release (`assembleRelease`), merged manifest, package visibility, dependensi antar modul, dan aturan ProGuard/R8 untuk `PlongShizukuUserService`.
* **Phase 6:** Penulisan `SECURITY_HARDENING_REPORT.md` final.
