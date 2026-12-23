# PHASE_2_REPORT.md — Plong Security Hardening Phase 2 (P1 Functional & Data Safety)

> **Tanggal:** 24 Desember 2026  
> **Basis Commit Sebelum Phase 2:** `709c910` (*Amankan filter paket sistem, folder chat WA/Telegram, dan cek ulang whitelist sebelum hapus*)  
> **Cakupan:** Subphase `2B` → `2C` → `2D` → `2E` → `2F` (+ perluasan uji segmen path `WhitelistMatcherTest` & panduan *Restricted Settings* di `CoolerScreen` dan `OemTipsScreen`).

---

## 1. Semua Perubahan File

### File Baru
1. `engine/privilege/src/main/java/com/plong/engine/privilege/safety/SafeRecursiveDirectoryDeleter.kt`
2. `engine/privilege/src/test/java/com/plong/engine/privilege/safety/SafeRecursiveDirectoryDeleterTest.kt`
3. `core/common/src/main/java/com/plong/core/common/safety/DeleteOperationState.kt`
4. `core/common/src/test/java/com/plong/core/common/safety/DeleteOperationStateResolverTest.kt`
5. `engine/privilege/src/main/java/com/plong/engine/privilege/safety/MediaStoreUriClassifier.kt`
6. `engine/privilege/src/test/java/com/plong/engine/privilege/safety/MediaStoreUriClassifierTest.kt`
7. `core/common/src/main/java/com/plong/core/common/permission/MediaPermissionPolicy.kt`
8. `core/common/src/test/java/com/plong/core/common/permission/MediaPermissionPolicyTest.kt`

### File yang Diubah
1. `core/common/src/test/java/com/plong/core/common/safety/WhitelistMatcherTest.kt`
2. `engine/privilege/src/main/java/com/plong/engine/privilege/PrivilegeEngine.kt`
3. `engine/privilege/src/main/java/com/plong/engine/privilege/StandardEngine.kt`
4. `engine/privilege/src/main/java/com/plong/engine/privilege/safety/DeletionSafetyGuard.kt`
5. `engine/scanner/src/main/java/com/plong/engine/scanner/model/ScannerModels.kt`
6. `engine/scanner/src/main/java/com/plong/engine/scanner/quick/QuickCleanScanner.kt`
7. `engine/scanner/src/main/java/com/plong/engine/scanner/deep/DeepCleanScanner.kt`
8. `engine/scanner/src/main/java/com/plong/engine/scanner/social/SocialMediaScanner.kt`
9. `engine/thermal/src/main/java/com/plong/engine/thermal/BatteryThermalMonitor.kt`
10. `engine/thermal/src/test/java/com/plong/engine/thermal/ThermalLevelMapperTest.kt`
11. `core/database/src/main/java/com/plong/core/database/model/CleanupEnums.kt`
12. `core/database/src/test/java/com/plong/core/database/converter/PlongTypeConvertersTest.kt`
13. `app/src/main/AndroidManifest.xml`
14. `feature/dashboard/src/main/java/com/plong/feature/dashboard/DashboardViewModel.kt`
15. `feature/dashboard/src/main/java/com/plong/feature/dashboard/DashboardScreen.kt`
16. `feature/deepclean/src/main/java/com/plong/feature/deepclean/DeepCleanViewModel.kt`
17. `feature/deepclean/src/main/java/com/plong/feature/deepclean/DeepCleanScreen.kt`
18. `feature/sosmed/src/main/java/com/plong/feature/sosmed/SosmedViewModel.kt`
19. `feature/sosmed/src/main/java/com/plong/feature/sosmed/SosmedScreen.kt`
20. `feature/cooler/src/main/java/com/plong/feature/cooler/CoolerViewModel.kt`
21. `feature/cooler/src/main/java/com/plong/feature/cooler/CoolerScreen.kt`
22. `feature/settings/src/main/java/com/plong/feature/settings/HistoryScreen.kt`
23. `feature/settings/src/main/java/com/plong/feature/settings/OemTipsScreen.kt`
24. `PROGRESS.md`

---

## 2. Detail Implementasi per Subphase

### Phase 2B — Safe Recursive Directory Deletion (+ Edge-Case WhitelistMatcher)
* **`SafeRecursiveDirectoryDeleter.kt`** & **`DeletionSafetyGuard.deleteDirectorySafely()`**:
  * Penghapusan direktori dilakukan secara konservatif (*post-order*) tanpa pernah memanggil `File.deleteRecursively()`.
  * Memvalidasi direktori root, setiap subdirektori, dan setiap file anak melalui `FileTargetSafetyValidator` (symlink `NOFOLLOW_LINKS`, batas canonical root, `ChatDatabaseSafetyPolicy`, `WhitelistMatcher`, dan direktori aplikasi aktif).
  * Memeriksa stabilitas direktori induk (*parent directory*) sebelum dan selama pemrosesan tiap anak; jika induk berubah atau diganti symlink di tengah jalan, operasi langsung dihentikan (*fail closed*).
  * `rootDeleted` hanya bernilai `true` jika direktori benar-benar kosong, `delete()` sukses, dan `!Files.exists(path, LinkOption.NOFOLLOW_LINKS)` terkonfirmasi.
* **`StandardEngine.kt`**:
  * Seluruh `DeletionTarget.FileTarget` berbentuk direktori kini melewati `deletionSafetyGuard.deleteDirectorySafely(...)`, dan pembersihan cache internal Plong (`deleteChildrenRecursively`) juga melewati symlink.
* **`WhitelistMatcherTest.kt`**:
  * Diperluas untuk edge-case batas segmen path: `Documents/Kerja` melindungi `Documents/Kerja/file.pdf` dan subfoldernya, tetapi **tidak** memblokir `Documents/Kerja2/file.pdf`, `Documents/Kerja_Backup/file.pdf`, atau `Documents/Kerja.pdf`.

### Phase 2C — MediaStore Delete Request & State Operasi Eksplisit
* **`MediaStoreUriClassifier.kt`**:
  * Memisahkan URI `SAF_DOCUMENT`, media `MEDIA_IMAGE` / `MEDIA_VIDEO` / `MEDIA_AUDIO`, dan `NON_MEDIA_FILE` (`.apk`, `.tmp`, `.log`, `.pdf`, `.thumbdata*`, dll.).
  * Mengonversi URI generik `content://media/<vol>/file/<id>` bertipe media ke URI koleksi kanonis (`images/media/<id>`, `video/media/<id>`, `audio/media/<id>`) agar kompatibel dengan `MediaStore.createDeleteRequest` di berbagai OEM Android 11–15.
  * URI non-media **tidak pernah** dikirim ke `MediaStore.createDeleteRequest`; bila ditolak `SecurityException`, dicatat di `failedCount`, `unsupportedNonMediaCount`, dan `failedTargetNames`.
* **`DeleteOperationState.kt`** & **`DeleteOperationStateResolver`**:
  * Menyediakan 7 state eksplisit: `IDLE`, `AWAITING_CONFIRMATION`, `PROCESSING`, `SUCCESS`, `PARTIAL`, `FAILED`, `CANCELLED`.
  * Tidak pernah melaporkan `SUCCESS` saat masih menunggu konfirmasi sistem (`AWAITING_CONFIRMATION`) atau ketika ada file gagal.
* **`DashboardScreen/ViewModel`, `DeepCleanScreen/ViewModel`, `SosmedScreen/ViewModel`**:
  * Seluruh pemanggilan `MediaStore.createDeleteRequest` dan `deleteConfirmLauncher.launch(...)` memakai `try / catch` eksplisit (`ActivityNotFoundException`, `SecurityException`, `IllegalArgumentException`, `Exception`) — tidak ada lagi `runCatching` yang menelan error.
  * Dilengkapi `pendingConfirmationRequestId` + `rememberSaveable` untuk mencegah duplikasi peluncuran saat rekomposisi/perubahan konfigurasi.
  * Penolakan dialog sistem (`Activity.RESULT_CANCELED`) dipetakan ke `CANCELLED` (atau `PARTIAL` jika ada item terhapus sebelumnya), dan nama file yang gagal ditampilkan terpisah di UI (`failedItemNames`).

### Phase 2D — Battery Temperature Honesty
* **`BatteryThermalMonitor.kt`** & **`ThermalLevelMapper`**:
  * Fallback palsu `300` (`30.0°C`) dihapus total.
  * Menambahkan `ThermalLevel.UNAVAILABLE` (`"Tidak Tersedia"`) dan `ThermalSensorStatus` (`AVAILABLE`, `UNAVAILABLE`, `INVALID_READING`).
  * `ThermalSnapshot.temperatureC` diubah menjadi nullable `Float?`; pembacaan tidak tersedia atau tidak valid (`<= 0°C`, `> 100°C`, `NaN`, `Infinity`) menghasilkan `null` + `ThermalLevel.UNAVAILABLE` (bukan `NORMAL`), **tidak** dimasukkan ke `trendTemperatures`, dan **tidak** disimpan ke Room `thermal_samples`.
* **`DashboardScreen.kt`, `DashboardViewModel.kt`, `CoolerScreen.kt`, `CoolerViewModel.kt`**:
  * Default awal `thermalLevel` adalah `ThermalLevel.UNAVAILABLE` dengan tampilan `--.-°C`.
  * Label diseragamkan menjadi **"Suhu Baterai"** di Dashboard dan Pendingin HP.

### Phase 2E — Android 8–15 Permission Handling & Restricted Settings
* **`app/src/main/AndroidManifest.xml`**:
  * Menambahkan `android.permission.READ_MEDIA_VISUAL_USER_SELECTED` sesuai izin eksplisit Override #1.
  * Tetap **0** izin `INTERNET`, **0** `MANAGE_EXTERNAL_STORAGE`, **0** `QUERY_ALL_PACKAGES`, **0** `AccessibilityService`.
* **`MediaPermissionPolicy.kt`**:
  * Membedakan secara eksplisit Android 8–12 (`READ_EXTERNAL_STORAGE`), Android 13 (`IMAGES`/`VIDEO`/`AUDIO`), dan Android 14–15 (`IMAGES`/`VIDEO`/`AUDIO` + `READ_MEDIA_VISUAL_USER_SELECTED`).
  * Memisahkan `MediaAccessLevel.FULL`, `MediaAccessLevel.PARTIAL`, dan `MediaAccessLevel.DENIED` — akses foto/video pilihan parsial **tidak pernah** dianggap akses penuh.
* **`DashboardScreen/ViewModel` & `DeepCleanScreen/ViewModel`**:
  * Refresh izin otomatis saat `Lifecycle.Event.ON_RESUME`.
  * Deep Clean tidak lagi mengasumsikan izin sudah diberikan dari Dashboard: saat `DENIED`, pemindaian MediaStore file besar dilewati (`includeSharedMediaScan = false`) dan kartu izin + tombol **Berikan Izin** & **Pengaturan Izin** ditampilkan; saat `PARTIAL`, cakupan terbatas ditampilkan jujur beserta tombol **Pengaturan Izin**.
* **`CoolerScreen.kt` & `OemTipsScreen.kt`**:
  * `CoolerScreen` menyegarkan status *Usage Access* saat `ON_RESUME` dan menampilkan panduan **Restricted Settings (Android 13–15 / APK Sideload)** lengkap dengan tombol langsung ke Info Aplikasi Plong.
  * `OemTipsScreen` menampilkan kartu panduan **Restricted Settings (Android 13–15)** bernomor urut + pintasan ke Info Aplikasi Plong.

### Phase 2F — Force Stop History Accuracy (Tanpa Ubah Versi Schema Room)
* **`CleanupEnums.kt`**:
  * Menambahkan enum `ACTION_OPENED`, `STOP_CONFIRMED`, `STOP_FAILED`, `STOP_UNKNOWN` pada `CleanupStatus` serta `ForceStopHistoryStatusMapper`.
  * Versi schema Room (`PlongDatabase` version `1`) **tidak diubah** karena kolom `status` disimpan sebagai `TEXT` melalui `PlongTypeConverters`, sehingga baris riwayat lama (`SUCCESS`, `PARTIAL`, `CANCELLED`, `FAILED`) tetap kompatibel 100%.
* **`CoolerViewModel.kt`, `CoolerScreen.kt`, `HistoryScreen.kt`**:
  * Mode Standar yang hanya membuka Info Aplikasi kini dicatat sebagai `ACTION_OPENED` (`itemsAffected = 0`), **tidak pernah** `SUCCESS`.
  * Mode Shizuku yang berhasil menghentikan paket dicatat sebagai `STOP_CONFIRMED` (`itemsAffected = 1`); yang ditolak/gagal dicatat `STOP_FAILED`; hasil ambigu dicatat `STOP_UNKNOWN`.
  * Kegagalan membuka Intent Info Aplikasi ditangani melalui `CoolerViewModel.onAppInfoLaunchFailed()`.
  * `HistoryScreen` menampilkan tag status jujur (`Info Dibuka`, `Dihentikan`, `Gagal Henti`, `Status Tidak Pasti`) dan menampilkan `"Aksi Manual"` alih-alih `"1 app"` untuk `ACTION_OPENED`.

---

## 3. Hasil Verifikasi per Subphase & Verifikasi Akhir

| Subphase / Tahap | Perintah yang Dijalankan | Hasil |
| :--- | :--- | :--- |
| **Phase 2B** | `./gradlew :core:common:testDebugUnitTest :engine:privilege:testDebugUnitTest testDebugUnitTest lintDebug --no-daemon` | **PASS** (65/65 unit test lulus, 0 gagal, `lintDebug` 0 error; sempat 2 tes gagal di percobaan pertama karena assertion test memanggil `file.length()` setelah file terhapus — diperbaiki di test lalu lulus penuh) |
| **Phase 2C** | `./gradlew :core:common:testDebugUnitTest :engine:privilege:testDebugUnitTest testDebugUnitTest lintDebug --no-daemon` | **PASS** (71/71 unit test lulus, 0 gagal, `lintDebug` 0 error) |
| **Phase 2D** | `./gradlew :engine:thermal:testDebugUnitTest testDebugUnitTest lintDebug --no-daemon` | **PASS** (74/74 unit test lulus, 0 gagal, `lintDebug` 0 error) |
| **Phase 2E** | `./gradlew :core:common:testDebugUnitTest testDebugUnitTest lintDebug --no-daemon` | **PASS** (78/78 unit test lulus, 0 gagal, `lintDebug` 0 error) |
| **Phase 2F + Final** | `./gradlew :core:database:testDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease --no-daemon` | **PASS** (**81/81** unit test lulus, 0 gagal, 0 dilewati; `lintDebug` 0 error; `lintVitalRelease` lulus) |

### Rincian Seluruh Unit Test (81/81 PASS)
* `com.plong.core.common.format.ByteSizeFormatterTest`: 4/4 PASS
* `com.plong.core.common.motion.ReducedMotionHelperTest`: 1/1 PASS
* `com.plong.core.common.oem.OemDetectorTest`: 1/1 PASS
* `com.plong.core.common.permission.MediaPermissionPolicyTest`: 4/4 PASS *(baru di 2E)*
* `com.plong.core.common.safety.DeleteOperationStateResolverTest`: 3/3 PASS *(baru di 2C)*
* `com.plong.core.common.safety.ProtectedPackagePolicyTest`: 4/4 PASS
* `com.plong.core.common.safety.WhitelistMatcherTest`: 5/5 PASS *(+1 edge-case di 2B)*
* `com.plong.core.common.storage.StorageStatsHelperTest`: 2/2 PASS
* `com.plong.core.database.converter.PlongTypeConvertersTest`: 5/5 PASS *(+3 tes kompatibilitas & Force Stop di 2F)*
* `com.plong.core.datastore.PlongPreferencesDataSourceTest`: 3/3 PASS
* `com.plong.core.designsystem.components.LiquidGlassCapabilitiesTest`: 3/3 PASS
* `com.plong.core.designsystem.motion.PlongMotionTokensTest`: 2/2 PASS
* `com.plong.engine.privilege.safety.DeletionSafetyGuardTest`: 13/13 PASS
* `com.plong.engine.privilege.safety.MediaStoreUriClassifierTest`: 3/3 PASS *(baru di 2C)*
* `com.plong.engine.privilege.safety.SafeRecursiveDirectoryDeleterTest`: 8/8 PASS *(baru di 2B)*
* `com.plong.engine.privilege.shizuku.ShizukuControllerTest`: 4/4 PASS
* `com.plong.engine.scanner.deep.ResidualFolderPolicyTest`: 5/5 PASS
* `com.plong.engine.scanner.safety.SocialMediaSafetyFilterTest`: 5/5 PASS
* `com.plong.engine.scanner.social.SocialMediaCategorizerTest`: 1/1 PASS
* `com.plong.engine.thermal.ThermalLevelMapperTest`: 4/4 PASS *(+3 tes unavailable/invalid/valid di 2D)*
* `com.plong.feature.settings.OemTipsProviderTest`: 1/1 PASS

### Hasil Build Debug & Release
* **Debug APK (`assembleDebug`):** **PASS** — `app/build/outputs/apk/debug/app-debug.apk` (**19 MB**)
* **Release APK R8 (`assembleRelease`):** **PASS** — `app/build/outputs/apk/release/app-release-unsigned.apk` (**1.7 MB**, jauh di bawah batas 15 MB)
* **Audit Merged Release Manifest:** Hanya berisi `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `PACKAGE_USAGE_STATS`, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, dan `moe.shizuku.manager.permission.API_V23`. Tidak ada `INTERNET`, `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`, atau `AccessibilityService`.

---

## 4. Regresi, Masalah Belum Selesai, & Risiko Tersisa

### Regresi yang Ditemukan
* **Tidak ada regresi Phase 1 maupun v1:** Seluruh 56 tes Phase 1 tetap lulus tanpa perubahan/pelemahan pada `ProtectedPackageRegistry`, `ChatDatabaseSafetyPolicy`, `ResidualFolderPolicy`, `DeletionSafetyGuard`, maupun `WhitelistMatcher`. Desain *Liquid Glass* dan navigasi tidak berubah.

### Item yang Sengaja Belum Dikerjakan (Menunggu Persetujuan Phase 3)
1. **Phase 3A — Pemisahan Pengukuran Storage:** Memisahkan secara eksplisit *reported deleted bytes*, *StatFs delta*, dan *estimated target bytes* di `QuickCleanScanner` / `DeepCleanScanner` (saat ini masih menggunakan `if (statFsDelta > 0L) statFsDelta else totalReported`).
2. **Phase 3B — Refresh Lifecycle Shizuku saat `ON_RESUME`:** Menambahkan refresh status Shizuku saat aplikasi kembali ke foreground agar pencabutan izin Shizuku langsung tercermin di UI.
3. **Phase 3C — Status Error Terstandar & Konsistensi `CancellationException`:** Audit menyeluruh seluruh operasi kritis (`SUCCESS`/`PARTIAL`/`FAILED`/`UNKNOWN`) + 3 item P2 dari `docs/AUDIT_V1.md` (tombol *Bersihkan Cache Sistem Shizuku* di Dashboard kosong, tombol *Hentikan Semua* Mode Shizuku di `CoolerScreen`, dan pembersihan `DashboardViewModel.createStorageSettingsIntent()`).
4. **Phase 4–6:** Penambahan sisa skenario pengujian dari 20 skenario wajib + audit R8 `PlongShizukuUserService` + `SECURITY_HARDENING_REPORT.md`.

### Risiko yang Masih Tersisa (Perlu Uji Perangkat Nyata)
1. **Perilaku `MediaStore.createDeleteRequest` antar-OEM:** Meskipun URI koleksi media kini dikonversi ke jalur kanonis (`images/media`, `video/media`, `audio/media`), beberapa ROM OEM (HyperOS/ColorOS/XOS) tetap perlu diuji langsung untuk memastikan dialog konfirmasi muncul normal dan tidak membatalkan mass-delete di atas puluhan file.
2. **Akses Parsial Android 14–15 (`READ_MEDIA_VISUAL_USER_SELECTED`):** Perlu diverifikasi langsung di perangkat Android 14/15 ketika pengguna memilih "Select photos and videos" lalu beralih ke "Allow all" di Pengaturan sistem, untuk memastikan refresh `ON_RESUME` langsung memperbarui daftar Deep Clean.
3. **Alur *Restricted Settings* APK Sideload (Android 13–15):** Panduan dan pintasan Info Aplikasi sudah tersedia di `CoolerScreen` & `OemTipsScreen`, namun posisi menu titik tiga (`⋮`) di Info Aplikasi tetap bergantung pada ROM masing-masing OEM (terutama Xiaomi HyperOS & Infinix XOS).
4. **Penghapusan file non-media di Android 11+ (`.apk`, `.tmp`, `.log` milik aplikasi lain):** Di Mode Standar tanpa `MANAGE_EXTERNAL_STORAGE`, Android membatasi penghapusan file non-media milik aplikasi lain melalui `MediaStore`. Plong kini melaporkan kegagalan ini secara jujur (tidak lagi crash atau klaim sukses), namun pengguna tetap perlu menghapusnya lewat SAF atau manajer file bawaan.
