# SECURITY_HARDENING_REPORT.md — Plong Android Cleaner (v1.0)

> **Tanggal Finalisasi:** 24 Desember 2026  
> **Proyek:** Plong Android Cleaner (`minSdk 26`, `targetSdk 35`, 12 modul)  
> **Prinsip Penguatan:** *User Data Safety First • Fail Closed • Zero Data Loss • Zero False Success • Zero Gimmick*  
> **Rangkaian Commit Hardening:**
> * Phase 0–1 (P0): `709c910`
> * Phase 2 (P1: 2B–2F): `2bf3920`
> * Phase 3 (3A–3C & P2): `1470ab2`
> * Phase 4–6 (Finalisasi Uji, Audit R8 & Laporan): commit final setelah dokumen ini.

---

## 1. Temuan Awal (Hasil Audit & Revalidasi Source Code)

Berdasarkan `docs/AUDIT_V1.md` dan revalidasi langsung source code di seluruh modul (`:engine:scanner`, `:engine:privilege`, `:engine:thermal`, `:feature:*`, `:core:datastore`, `:core:database`), ditemukan celah berikut sebelum hardening:

| Prioritas | Kode | Temuan Awal pada Source Code v1 |
| :--- | :--- | :--- |
| **P0** | `1A` | Penyaringan paket force-stop belum terpusat; hanya mengandalkan `FLAG_SYSTEM` dan tidak memverifikasi ulang Home Launcher aktif, IME aktif, Shizuku, paket kritis OEM, atau eksistensi paket tepat sebelum `am force-stop` di `PlongShizukuUserService`. |
| **P0** | `1B` | `DeepCleanScanner.scanBasicResidualFolders()` hanya mengandalkan `PackageManager.getPackageInfo()`. Pada Android 11+ tanpa `QUERY_ALL_PACKAGES`, aplikasi aktif (termasuk WhatsApp/Telegram) yang tidak terlihat oleh PM berisiko dianggap tidak terpasang dan masuk daftar residual. |
| **P0** | `1C` | Belum ada gerbang validasi penghapusan terpusat (*fail-closed*) untuk memeriksa eksistensi target, stabilitas identitas (nama/ukuran/waktu modifikasi), symlink, path traversal, batas canonical root, dan izin URI tepat sebelum penghapusan. |
| **P0** | `1D` | Fungsi `clean()` di `DeepCleanScanner`, `QuickCleanScanner`, dan `SocialMediaScanner` belum membaca ulang Whitelist terbaru dari DataStore tepat sebelum eksekusi, sehingga hasil scan lama bisa menghapus item yang baru dimasukkan ke Whitelist. |
| **P1** | `2A` | Pencocokan Whitelist masih menggunakan `startsWith` mentah tanpa normalisasi segmen path antara URI SAF, MediaStore relative path, dan URI ter-encode. |
| **P1** | `2B` | Penghapusan direktori di `StandardEngine` masih memakai `File.delete()` langsung tanpa penghapusan rekursif aman per anak + cek symlink/database/whitelist/parent stability. |
| **P1** | `2C` | `MediaStore.createDeleteRequest` dibungkus `runCatching` tanpa penanganan error, menerima URI `MediaStore.Files` non-media secara membabi buta, dan UI langsung melapor `COMPLETED/SUCCESS` sebelum dialog konfirmasi sistem selesai (Dashboard, Deep Clean, dan Sosmed). |
| **P1** | `2D` | `BatteryThermalMonitor` memakai fallback `300` (`30.0°C`) saat `EXTRA_TEMPERATURE` tidak tersedia sehingga menampilkan angka palsu & klasifikasi `Normal`, serta label Dashboard menyebut "Suhu HP" alih-alih "Suhu Baterai". |
| **P1** | `2E` | Belum mendukung `READ_MEDIA_VISUAL_USER_SELECTED` (Android 14–15), Deep Clean berasumsi izin media sudah ada tanpa alur izin mandiri, dan belum ada panduan *Restricted Settings* untuk APK sideload (Android 13–15). |
| **P1** | `2F` | `CoolerViewModel` mencatat pembukaan Info Aplikasi di Mode Standar sebagai `CleanupStatus.SUCCESS` seolah aplikasi sudah dipaksa berhenti. |
| **P2** | `3A–3C & Audit` | Angka `reportedBytesDeleted` ditimpa `statFsDelta`, status Shizuku tidak direfresh saat `ON_RESUME`, beberapa `runCatching` di fungsi `suspend` & kursor MediaStore menelan `CancellationException`, belum ada tombol trim cache Shizuku saat Quick Clean kosong, belum ada aksi batch "Hentikan Semua" khusus Shizuku di Cooler, ada fungsi nganggur `createStorageSettingsIntent()`, dan belum ada kartu Transparansi Izin & Privasi di Settings. |

---

## 2. Daftar Lengkap File Baru & Diubah (Phase 1–5)

### File Baru
* `core/common/src/main/java/com/plong/core/common/coroutines/CancellableRunCatching.kt`
* `core/common/src/main/java/com/plong/core/common/permission/MediaPermissionPolicy.kt`
* `core/common/src/main/java/com/plong/core/common/safety/ChatDatabaseSafetyPolicy.kt`
* `core/common/src/main/java/com/plong/core/common/safety/DeleteOperationState.kt`
* `core/common/src/main/java/com/plong/core/common/safety/ProtectedPackagePolicy.kt`
* `core/common/src/main/java/com/plong/core/common/safety/ProtectedPackageRegistry.kt`
* `core/common/src/main/java/com/plong/core/common/safety/WhitelistMatcher.kt`
* `engine/privilege/src/main/java/com/plong/engine/privilege/safety/DeletionSafetyGuard.kt`
* `engine/privilege/src/main/java/com/plong/engine/privilege/safety/MediaStoreUriClassifier.kt`
* `engine/privilege/src/main/java/com/plong/engine/privilege/safety/SafeRecursiveDirectoryDeleter.kt`
* `engine/scanner/src/main/java/com/plong/engine/scanner/deep/ResidualFolderPolicy.kt`
* `core/common/src/test/java/com/plong/core/common/coroutines/CancellableRunCatchingTest.kt`
* `core/common/src/test/java/com/plong/core/common/permission/MediaPermissionPolicyTest.kt`
* `core/common/src/test/java/com/plong/core/common/safety/DeleteOperationStateResolverTest.kt`
* `core/common/src/test/java/com/plong/core/common/safety/ProtectedPackagePolicyTest.kt`
* `core/common/src/test/java/com/plong/core/common/safety/WhitelistMatcherTest.kt`
* `engine/privilege/src/test/java/com/plong/engine/privilege/safety/DeletionSafetyGuardTest.kt`
* `engine/privilege/src/test/java/com/plong/engine/privilege/safety/MediaStoreUriClassifierTest.kt`
* `engine/privilege/src/test/java/com/plong/engine/privilege/safety/SafeRecursiveDirectoryDeleterTest.kt`
* `engine/scanner/src/test/java/com/plong/engine/scanner/deep/ResidualFolderPolicyTest.kt`
* `engine/scanner/src/test/java/com/plong/engine/scanner/model/StorageMeasurementSummaryTest.kt`
* `docs/AUDIT_V1.md`, `PHASE_2_REPORT.md`, `PHASE_3_REPORT.md`, `SECURITY_HARDENING_REPORT.md`

### File Diubah
* `app/src/main/AndroidManifest.xml`, `app/proguard-rules.pro`
* `core/database/consumer-rules.pro`
* `core/database/src/main/java/com/plong/core/database/model/CleanupEnums.kt`
* `core/database/src/test/java/com/plong/core/database/converter/PlongTypeConvertersTest.kt`
* `engine/privilege/consumer-rules.pro`
* `engine/privilege/src/main/java/com/plong/engine/privilege/DelegatingPrivilegeEngine.kt`
* `engine/privilege/src/main/java/com/plong/engine/privilege/PrivilegeEngine.kt`
* `engine/privilege/src/main/java/com/plong/engine/privilege/StandardEngine.kt`
* `engine/privilege/src/main/java/com/plong/engine/privilege/shizuku/PlongShizukuUserService.kt`
* `engine/privilege/src/main/java/com/plong/engine/privilege/shizuku/ShizukuEngine.kt`
* `engine/privilege/src/test/java/com/plong/engine/privilege/shizuku/ShizukuControllerTest.kt`
* `engine/scanner/src/main/java/com/plong/engine/scanner/deep/DeepCleanScanner.kt`
* `engine/scanner/src/main/java/com/plong/engine/scanner/model/ScannerModels.kt`
* `engine/scanner/src/main/java/com/plong/engine/scanner/quick/QuickCleanScanner.kt`
* `engine/scanner/src/main/java/com/plong/engine/scanner/safety/SocialMediaSafetyFilter.kt`
* `engine/scanner/src/main/java/com/plong/engine/scanner/social/SocialMediaScanner.kt`
* `engine/thermal/src/main/java/com/plong/engine/thermal/BatteryThermalMonitor.kt`
* `engine/thermal/src/test/java/com/plong/engine/thermal/ThermalLevelMapperTest.kt`
* `engine/thermal/src/main/java/com/plong/engine/thermal/UsageStatsTracker.kt`
* `feature/cooler/src/main/java/com/plong/feature/cooler/CoolerScreen.kt`, `CoolerViewModel.kt`
* `feature/dashboard/src/main/java/com/plong/feature/dashboard/DashboardScreen.kt`, `DashboardViewModel.kt`
* `feature/deepclean/src/main/java/com/plong/feature/deepclean/DeepCleanScreen.kt`, `DeepCleanViewModel.kt`
* `feature/sosmed/src/main/java/com/plong/feature/sosmed/SosmedScreen.kt`, `SosmedViewModel.kt`
* `feature/settings/src/main/java/com/plong/feature/settings/HistoryScreen.kt`, `OemTipsScreen.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt`
* `PROGRESS.md`

---

## 3. Perubahan Utama & Alasan Teknis

1. **Protected Package Registry (`ProtectedPackagePolicy` + `ProtectedPackageRegistry` + UserService Revalidation):** Memusatkan proteksi paket Plong, Shizuku, Home Launcher aktif (`CATEGORY_HOME`), IME aktif (`DEFAULT_INPUT_METHOD` + `InputMethodManager`), SystemUI, Settings, GMS, Play Store, telepon/alarm, dan layanan sistem persisten. Revalidasi ulang tepat sebelum `am force-stop` di `PlongShizukuUserService` mencegah perintah destruktif jika ada paket kritis yang lolos dari UI atau tidak dapat diverifikasi (`pm path`).
2. **Hardcoded WA/Telegram & Android 11+ Fail-Closed Residual Policy (`ChatDatabaseSafetyPolicy` + `ResidualFolderPolicy`):** Tanpa `QUERY_ALL_PACKAGES`, `PackageManager.getPackageInfo()` gagal mendeteksi aplikasi terpasang di Android 11+. Oleh karena itu folder `Android/media/<pkg>` yang tidak bisa dipastikan sudah ter-uninstall ditandai `UNVERIFIABLE` dan **tidak pernah** ditawarkan sebagai residual; WhatsApp & Telegram selalu diproteksi permanen di semua versi API.
3. **Centralized Deletion Safety Guard & Safe Recursive Deletion (`DeletionSafetyGuard` + `SafeRecursiveDirectoryDeleter`):** Mencegah TOCTOU, symlink escape, path traversal, dan penghapusan file berubah/terlindungi. Khusus `FileTarget` menjalankan cek symlink (`NOFOLLOW_LINKS`), canonical root boundary, dan stabilitas parent; khusus `UriTarget` memvalidasi eksistensi URI, izin persistensi/akses, metadata live, proteksi DB/backup, dan `WhitelistMatcher` tanpa *false-rejection* pada media valid.
4. **Segment-Boundary Whitelist & Revalidasi Sebelum Hapus (`WhitelistMatcher`):** Menormalisasi URI SAF, relative path MediaStore, URI ter-encode, dan path lokal dengan batas segmen penuh (`Documents/Kerja` melindungi anak foldernya, bukan `Documents/Kerja2`), serta membaca ulang Whitelist terbaru dari DataStore tepat sebelum eksekusi hapus di semua pemindai.
5. **MediaStore Delete Request & Explicit States (`MediaStoreUriClassifier` + `DeleteOperationState`):** Memisahkan URI media (Images/Video/Audio dikonversi ke URI kanonis) dari non-media agar `MediaStore.createDeleteRequest` tidak crash. Menghapus `runCatching` penelan error, menangani `ActivityNotFoundException` / `SecurityException` / `IllegalArgumentException` / `RESULT_CANCELED`, dan tidak pernah melaporkan `SUCCESS` saat masih `AWAITING_CONFIRMATION`.
6. **Battery Temperature Honesty (`BatteryThermalMonitor`):** Menghapus fallback `300` (`30.0°C`), memperkenalkan `ThermalLevel.UNAVAILABLE` + `--.-°C`, melarang data invalid masuk grafik/Room, dan menyeragamkan label **Suhu Baterai**.
7. **Android 8–15 Permission Flow & Restricted Settings (`MediaPermissionPolicy`):** Mendukung `READ_MEDIA_VISUAL_USER_SELECTED` tanpa pernah menganggap akses parsial sebagai penuh, menyegarkan izin & status Shizuku saat `ON_RESUME`, dan menyediakan panduan *Restricted Settings* APK sideload di `CoolerScreen` & `OemTipsScreen`.
8. **Force Stop History Accuracy & Separated Storage Measurement (`CleanupEnums` + `StorageMeasurementSummary`):** Memisahkan `ACTION_OPENED` / `STOP_CONFIRMED` / `STOP_FAILED` / `STOP_UNKNOWN` / `UNKNOWN` tanpa mengubah versi schema Room (100% kompatibel mundur), serta memisahkan `estimatedTargetBytes`, `reportedBytesDeleted`, dan `measuredStorageDeltaBytes` (StatFs).
9. **Cancellation Safety & R8 Full Mode Integrity (`runCatchingCancellable` + ProGuard):** Mengamankan propagasi `CancellationException` di seluruh kueri MediaStore & operasi `suspend`, serta mengunci `PlongShizukuUserService`, AIDL, `ProtectedPackagePolicy`, dan enum Room (`-keep enum com.plong.core.database.model.** { *; }`) di R8 full mode.

---

## 4. Pemetaan 20 Skenario Uji Wajib (Phase 4)

| # | Skenario Keamanan Wajib | Kelas & Metode Uji yang Benar-Benar Dijalankan | Status |
| :---: | :--- | :--- | :---: |
| 1 | WhatsApp database tidak dapat dihapus | `SocialMediaSafetyFilterTest.whatsappChatDatabasesAndBackups_areAlwaysBlocked`, `DeletionSafetyGuardTest.fileTarget_directoryContainingProtectedDatabase_isBlocked`, `DeletionSafetyGuardTest.uriTarget_chatDatabaseOrWhitelistedMedia_isBlocked`, `SafeRecursiveDirectoryDeleterTest.folderContainingDatabase_isBlockedAndUntouched` | **PASS** |
| 2 | Telegram database tidak dapat dihapus | `SocialMediaSafetyFilterTest.telegramDatabasesAndConfig_areAlwaysBlocked`, `DeletionSafetyGuardTest.telegramDatabase_isBlockedInBothFileAndUriValidators` | **PASS** |
| 3 | Folder WhatsApp aktif tidak masuk residual | `ResidualFolderPolicyTest.activeWhatsappAndTelegramFolders_neverEnterResidualCandidates`, `whatsappAndTelegram_areAlwaysProtectedEvenWhenNotDetectedByPackageManager` | **PASS** |
| 4 | Folder Telegram aktif tidak masuk residual | `ResidualFolderPolicyTest.activeWhatsappAndTelegramFolders_neverEnterResidualCandidates`, `whatsappAndTelegram_areAlwaysProtectedEvenWhenNotDetectedByPackageManager` | **PASS** |
| 5 | Folder app tidak terdeteksi PM tidak otomatis dianggap aman | `ResidualFolderPolicyTest.android11Plus_unverifiableOwnership_failsClosed`, `whatsappAndTelegram_areAlwaysProtectedEvenWhenNotDetectedByPackageManager` | **PASS** |
| 6 | Launcher tidak dapat di-force-stop | `ProtectedPackagePolicyTest.hardcodedPolicy_protectsPlongShizukuAndCriticalSystemComponents`, `ShizukuControllerTest.forceStopValidator_blocksCriticalSystemShizukuPlongLauncherAndIme` | **PASS** |
| 7 | IME aktif tidak dapat di-force-stop | `ProtectedPackagePolicyTest.hardcodedPolicy_protectsPlongShizukuAndCriticalSystemComponents`, `extractPackageFromComponentString_parsesImeAndLauncherComponents`, `ShizukuControllerTest.forceStopValidator_blocksCriticalSystemShizukuPlongLauncherAndIme` | **PASS** |
| 8 | Shizuku tidak dapat di-force-stop | `ProtectedPackagePolicyTest.hardcodedPolicy_protectsPlongShizukuAndCriticalSystemComponents`, `ShizukuControllerTest.forceStopValidator_blocksCriticalSystemShizukuPlongLauncherAndIme` | **PASS** |
| 9 | Paket sistem penting tidak dapat di-force-stop | `ProtectedPackagePolicyTest.hardcodedPolicy_protectsPlongShizukuAndCriticalSystemComponents`, `ShizukuControllerTest.forceStopValidator_blocksCriticalSystemShizukuPlongLauncherAndIme` | **PASS** |
| 10 | Whitelist SAF melindungi file MediaStore | `WhitelistMatcherTest.safTreeUri_protectsMediaStoreRelativePathAndSubfolders`, `segmentBoundary_documentsKerjaProtectsChildrenButNotDocumentsKerja2` | **PASS** |
| 11 | Whitelist baru melindungi hasil scan lama | `DeletionSafetyGuardTest.fileTarget_newlyAddedWhitelistEntry_blocksPreviouslyScannedFile`, `uriTarget_newlyAddedSafWhitelist_blocksPreviouslyScannedMediaStoreUri` | **PASS** |
| 12 | Direktori berisi file terlindungi tidak terhapus | `SafeRecursiveDirectoryDeleterTest.folderContainingDatabase_isBlockedAndUntouched`, `folderContainingWhitelistedFile_isBlockedAndProtected` | **PASS** |
| 13 | Symlink tidak dapat menghapus di luar target | `DeletionSafetyGuardTest.fileTarget_directSymlink_isBlocked`, `fileTarget_symlinkParentDirectory_isBlocked`, `SafeRecursiveDirectoryDeleterTest.folderContainingSymlink_isBlockedAndTargetOutsideUntouched`, `parentDirectoryChangedMidOperation_abortsImmediately` | **PASS** |
| 14 | URI SAF dicabut izinnya ditangani aman | `DeletionSafetyGuardTest.uriTarget_revokedSafPermission_isBlocked` | **PASS** |
| 15 | File berubah setelah scan ditolak | `DeletionSafetyGuardTest.fileTarget_identityChangedSinceScan_isBlocked`, `uriTarget_changedMetadata_isBlocked` | **PASS** |
| 16 | Permission dicabut saat scanning ditangani aman | `MediaPermissionPolicyTest.revokedPermissionMidSession_transitionsSafelyToDenied`, `CancellableRunCatchingTest.runCatchingCancellable_capturesNonCancellationFailuresAndSuccessValues` | **PASS** |
| 17 | MediaStore delete request gagal ditangani benar | `MediaStoreUriClassifierTest.nonMediaFilesAreNeverSentToCreateDeleteRequest`, `DeleteOperationStateResolverTest.confirmationOutcome_handlesApprovedCancelledAndLaunchError` | **PASS** |
| 18 | Sensor suhu tidak tersedia tidak menghasilkan angka palsu | `ThermalLevelMapperTest.unavailableSensor_neverProducesFake30COrNormalTier`, `invalidSensorReadings_areRejectedAndClassifiedUnavailable` | **PASS** |
| 19 | Penghapusan parsial dilaporkan `PARTIAL` | `DeleteOperationStateResolverTest.engineExecution_resolvesSuccessPartialAndFailedAccurately`, `PlongTypeConvertersTest.cleanupStatusResolver_distinguishesSuccessPartialFailedAndUnknown`, `SafeRecursiveDirectoryDeleterTest.partialFileDeletionFailure_neverClaimsFolderDeleted` | **PASS** |
| 20 | Force-stop Mode Standar tidak dilaporkan sukses otomatis | `PlongTypeConvertersTest.forceStopHistoryStatusMapper_neverMarksStandardAppInfoOpenAsSuccess` | **PASS** |

---

## 5. Ringkasan Seluruh Verifikasi & Build (Phase 5)

| Pemeriksaan | Perintah yang Dijalankan | Status | Bukti / Rincian |
| :--- | :--- | :---: | :--- |
| **Unit Tests** | `./gradlew testDebugUnitTest --no-daemon` | **PASS** | **90/90 tes lulus** across 23 test classes (0 gagal, 0 dilewati) |
| **Static Lint** | `./gradlew lintDebug --no-daemon` | **PASS** | **0 error** di seluruh 12 modul |
| **Debug Build** | `./gradlew assembleDebug --no-daemon` | **PASS** | `app/build/outputs/apk/debug/app-debug.apk` (**19 MB**) |
| **Release Build (R8)** | `./gradlew assembleRelease --no-daemon` | **PASS** | `app/build/outputs/apk/release/app-release-unsigned.apk` (**1,7 MB**, `lintVitalRelease` lulus) |
| **Merged Release Manifest** | Inspeksi `app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml` | **PASS** | `minSdk 26`, `targetSdk 35`; **0 `INTERNET`**, **0 `MANAGE_EXTERNAL_STORAGE`**, **0 `QUERY_ALL_PACKAGES`**, **0 `AccessibilityService`**; hanya izin media scoped (`READ_EXTERNAL_STORAGE` maxSdk 32, `READ_MEDIA_IMAGES/VIDEO/AUDIO/VISUAL_USER_SELECTED`), `PACKAGE_USAGE_STATS`, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, dan `moe.shizuku.manager.permission.API_V23`. |
| **R8 Mapping Audit** | Inspeksi `app/build/outputs/mapping/release/mapping.txt` | **PASS** | `PlongShizukuUserService`, `IPlongShizukuService` (`$Stub`, `$Default`), `ShizukuCommandValidator`, `ProtectedPackagePolicy`, dan `CleanupStatus` (`values`, `valueOf`, seluruh konstanta enum) terjaga utuh tanpa ter-obfuscate. |
| **Modul Dependencies** | Audit grafik Gradle antar 12 modul | **PASS** | Asiklik penuh; `:core:common` menjadi pusat kebijakan bersama tanpa dependensi sirkular. |
| **Instrumented / Physical Device Test** | Tidak tersedia emulator/HP fisik di VM server | **BLOCKED (Lingkungan VM)** | Harus diverifikasi langsung di HP fisik menggunakan checklist Bagian 7 di bawah & `docs/QA_CHECKLIST.md`. |

---

## 6. Temuan yang Belum Dapat Diselesaikan di VM & Risiko Tersisa

1. **Pengujian Instrumented / Perangkat Fisik (BLOCKED di VM):** Pengujian binder IPC Shizuku nyata (`PlongShizukuUserService` di proses shell), dialog sistem `MediaStore.createDeleteRequest` lintas OEM, serta transisi *Restricted Settings* APK sideload tidak bisa dijalankan otomatis di VM Linux tanpa perangkat Android fisik.
2. **Batasan Scoped Storage untuk File Non-Media di Android 11+:** Tanpa `MANAGE_EXTERNAL_STORAGE` (sengaja tidak diminta demi privasi & kepatuhan Play Store), file non-media (`.apk`, `.tmp`, `.log`, `.pdf`) milik aplikasi lain tidak dapat dihapus lewat dialog `MediaStore.createDeleteRequest`. Plong kini melaporkannya secara jujur sebagai gagal/butuh penghapusan via SAF atau manajer file.
3. **Variasi ROM OEM (HyperOS/MIUI, ColorOS, XOS/HiOS):** Lokasi menu titik tiga (`⋮`) untuk *Allow restricted settings* dan kebijakan *background kill* bervariasi antar versi ROM OEM; panduan di `CoolerScreen` & `OemTipsScreen` sudah disesuaikan namun perlu dicek ulang pada pembaruan Android terbaru.
4. **Fluktuasi Delta `StatFs`:** Pengukuran ruang kosong `StatFs` dipengaruhi aktivitas aplikasi lain di latar belakang; Plong kini memisahkannya secara eksplisit dari `reportedBytesDeleted` agar tidak menyesatkan pengguna.

---

## 7. Checklist Ringkas Pengujian Perangkat Nyata (Sebelum Rilis)

- [ ] **Android 14–15 (Partial Media Access):** Pilih *"Select photos and videos"* di Deep Clean → pastikan banner **"Akses Media Terbatas (Parsial)"** muncul (tidak dianggap penuh) → ubah ke *Allow all* di Pengaturan → kembali ke Plong → pastikan daftar otomatis ter-refresh saat `ON_RESUME`.
- [ ] **Android 13–15 Sideload APK (Restricted Settings):** Install `app-release-unsigned.apk` (setelah ditandatangani keystore rilis) → buka Pendingin HP → verifikasi panduan *Restricted Settings* & tombol **Info Plong** membantu membuka sakelar *Usage Access*.
- [ ] **Dialog Hapus MediaStore (Cancel & Approve):** Coba hapus media di Dashboard, Deep Clean, dan Sosmed → tekan **Batal** pada dialog sistem → pastikan status `CANCELLED` (bukan sukses) → ulangi dan tekan **Izinkan** → pastikan item benar-benar terhapus dan angka terverifikasi vs delta StatFs tampil terpisah.
- [ ] **Proteksi Chat WhatsApp & Telegram:** Beri izin SAF folder `Android/media/com.whatsapp/WhatsApp` → pastikan `Databases/msgstore*.db*` dan `Backups` tidak pernah muncul di Sosmed maupun Deep Clean Residual.
- [ ] **Mode Shizuku & Pencabutan Izin:** Aktifkan Shizuku → uji **"Bersihkan Cache Sistem (Shizuku)"** saat Dashboard kosong dan **"Hentikan Semua (Mode Shizuku)"** di Pendingin (pastikan Launcher, Keyboard aktif, Plong, dan Shizuku dilewati) → cabut izin Plong di aplikasi Shizuku → kembali ke Plong → pastikan UI langsung balik ke Mode Standar saat `ON_RESUME` tanpa restart.
- [ ] **Riwayat Force Stop Mode Standar:** Matikan Shizuku → tekan Force Stop pada 1 app di Pendingin → cek Riwayat Pembersihan → pastikan tercatat sebagai **Info Dibuka / Aksi Manual** (`ACTION_OPENED`), bukan *Berhasil*.
