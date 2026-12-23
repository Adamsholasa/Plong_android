# Audit Menyeluruh Kode & Implementasi — Plong v1.0

> **Tanggal Audit:** 24 Desember 2026  
> **Cakupan:** Audit langsung (*read-only*) terhadap seluruh 12 modul (`:app`, `:core:*`, `:engine:*`, `:feature:*`) dan seluruh `AndroidManifest.xml` berdasarkan kode aktual, dengan acuan [prd.md](../prd.md) (`FR-01` s/d `FR-22`, `NFR-01` s/d `NFR-08`) serta [AGENTS.md](../AGENTS.md).  
> **Status Kode:** Tidak ada kode aplikasi yang diubah selama proses audit ini.

---

## 1. Daftar Layar & Navigasi (`NavHost`)

Seluruh route didefinisikan di `app/src/main/java/com/plong/app/navigation/PlongAppRoot.kt`.

| No | Route | Layar / Composable | Akses Masuk | Status Sambungan |
| :-: | :--- | :--- | :--- | :--- |
| 1 | `dashboard` | `DashboardScreen` | Start destination + Tab 1 Glass Bar (**Beranda**) | Tersambung penuh |
| 2 | `sosmed` | `SosmedScreen` | Tab 2 Glass Bar (**Sosmed**) + Kartu pintasan Dashboard | Tersambung penuh |
| 3 | `deepclean` | `DeepCleanScreen` | Tab 3 Glass Bar (**Deep Clean**) + Kartu pintasan Dashboard | Tersambung penuh |
| 4 | `cooler` | `CoolerScreen` | Tab 4 Glass Bar (**Pendingin**) + Kartu mini suhu Dashboard | Tersambung penuh |
| 5 | `settings` | `SettingsScreen` | Ikon gear di Dashboard + Kartu Engine Status Dashboard | Tersambung penuh |
| 6 | `settings/shizuku` | `ShizukuGuideScreen` | Tombol "Panduan & Status" / dialog Shizuku di Settings | Tersambung penuh |
| 7 | `settings/whitelist` | `WhitelistScreen` | Kartu menu **Whitelist** di Settings | Tersambung penuh |
| 8 | `settings/history` | `HistoryScreen` | Kartu menu **Riwayat Pembersihan** di Settings | Tersambung penuh |
| 9 | `settings/oem-tips` | `OemTipsScreen` | Kartu menu **Tips HP Kamu** di Settings | Tersambung penuh |

### Pemeriksaan Tombol Mati (*Dead Button*) & `TODO`
- **Dead button (`onClick = {}`) / `TODO` / `FIXME` / screen placeholder:** **0 ditemukan** di seluruh layar Compose.
- **Kode helper tidak terpakai (*dead helper* minor):**
  - `DashboardViewModel.createStorageSettingsIntent()` (`feature/dashboard/.../DashboardViewModel.kt:242`) tidak dipanggil oleh `DashboardScreen` dan masih menuliskan string hardcode `"com.plong.app"` (pada build debug `applicationId` adalah `"com.plong.app.debug"`).
  - `CacheTrimResult.manualSettingsIntent` (`engine/privilege/.../StandardEngine.kt:136`) belum dikonsumsi langsung oleh UI (UI membuat intent `ACTION_INTERNAL_STORAGE_SETTINGS` sendiri).

---

## 2. Kesesuaian terhadap PRD (`FR-01` s/d `FR-22`)

| Kode | Fitur | Status Aktual | Analisis Jujur Berdasarkan Kode |
| :--- | :--- | :---: | :--- |
| `FR-01` | Dashboard Hero Storage & CTA | **Berjalan Penuh** | Ring progres animatif, `RollingNumericText` dengan `tabular-nums`, tombol solid pill **"Gas Sikat!"**, kartu mini suhu. *Catatan kecil:* kartu mini masih berlabel `"Suhu HP"`, bukan `"Suhu Baterai"`. |
| `FR-02` | Scan Quick Clean di `Dispatchers.IO` | **Berjalan Penuh** | `QuickCleanScanner.scan()` 100% di `withContext(ioDispatcher)` untuk cache internal Plong, `.tmp`, `.temp`, `.log`, `.thumbdata*`, dan `.apk`. |
| `FR-03` | Dynamic Status Pill + Batal Scan | **Berjalan Penuh** | Pil status atas menampilkan *"Sabar yaa, lagi ngorek-ngorek sisa masa lalu (cache)..."* dan tombol **"Batal"** membatalkan `activeScanJob` secara bersih. |
| `FR-04` | Ringkasan, Konfirmasi & Kalimat Penenang | **Berjalan Penuh** | Menampilkan *"Waduh, ketemu X beban hidup HP nih."*, badge *"Tenang, foto & chat aman kok"*, dan hasil *"Plong! X berhasil diusir ✨"*. |
| `FR-05` | Privilege Switch (Standar / Shizuku) | **Berjalan Sebagian** | `DelegatingPrivilegeEngine` sudah switch otomatis. **Celah:** (1) Jika scan Quick Clean menghasilkan 0 item (`EMPTY`), user Mode Shizuku tidak mendapat tombol untuk tetap menjalankan `pm trim-caches` sistem. (2) Pada Android 11+, `MediaStore.createDeleteRequest` tidak mendukung URI `MediaStore.Files` non-media (`.apk`/`.tmp`/`.log`) sehingga dialog konfirmasi hapus bisa gagal diam-diam di `runCatching`. |
| `FR-06` | Deep Clean (File Besar, Folder Kosong, Residual) | **Berjalan Sebagian** | Pemindaian berjalan di `Dispatchers.IO`. **3 Celah Nyata:** (1) `scanBasicResidualFolders` berisiko false-positive menandai folder aplikasi aktif di Android 11+ (termasuk `com.whatsapp`) akibat batasan *package visibility* `getPackageInfo()`. (2) `StandardEngine.deleteTargets` memakai `file.delete()` non-rekursif sehingga folder residual yang tidak kosong selalu gagal dihapus. (3) `DeepCleanScreen` belum meminta izin media bila dibuka langsung sebelum Dashboard. |
| `FR-07` | Hold-to-Confirm (`1.2s`) + Drain Back | **Berjalan Penuh** | `HoldToConfirmButton` mengisi selama `1200ms`, surut balik (*drain back*) saat dilepas lebih awal, memberi *haptic feedback*, dan menghormati *reduced motion*. |
| `FR-08` | Multi-select, Select All, Filter & Sort | **Berjalan Penuh** | State filter/sort disimpan terpisah di `DeepCleanViewModel`, `animateItem()` aktif saat ganti filter/sort (`Terbesar`, `Terbaru`, `Terlama`). |
| `FR-09` | Social Media SAF (WhatsApp & Telegram) | **Berjalan Penuh** | Membuka `ACTION_OPEN_DOCUMENT_TREE` dengan hint path `Android/media/com.whatsapp/WhatsApp/Media` dan `Telegram`, izin persisten disimpan ke `DataStore` di `Dispatchers.IO`. |
| `FR-10` | Kategori Media WA/Telegram | **Berjalan Penuh** | `SocialMediaCategorizer` mengelompokkan ke `Video`, `Gambar`, `Voice Note`, `Dokumen`, `Stiker/GIF`, dan `Sent` (terverifikasi unit test). |
| `FR-11` | Hardcoded Safety Filter Database Chat | **Berjalan Sebagian** | **Aktif kuat** di `SocialMediaScanner` & `QuickCleanScanner` (memblokir `msgstore*.db*`, `wa.db*`, `*.crypt*`, `cache4.db*`, `Databases`, `Backups` saat scan & sebelum hapus). **Celah tidak langsung:** di `DeepCleanScanner.scanBasicResidualFolders`, nama folder induk `Android/media/com.whatsapp` tidak mengandung kata `databases`, sehingga berisiko lolos apabila `isPackageInstalled()` gagal mendeteksi WhatsApp. |
| `FR-12` | Preview Cepat Bottom Sheet | **Berjalan Penuh** | `ModalBottomSheet` menampilkan thumbnail Coil (*downsampled* `512px`) untuk gambar/stiker serta nama, ukuran, dan path untuk semua jenis file. |
| `FR-13` | Pendingin HP — Suhu Baterai Real-time | **Berjalan Sebagian** | Membaca `BatteryManager.EXTRA_TEMPERATURE` dan memetakan `Normal (<38°C)`, `Hangat (38–41°C)`, `Panas (≥42°C)`. **Celah kejujuran:** (1) Default fallback `300` (`30.0°C`) jika extra suhu tidak tersedia; (2) Label di Dashboard masih `"Suhu HP"` dan teks di `ThermalLevel` masih menyebut *"Suhu HP"* bukan *"Suhu Baterai"*. |
| `FR-14` | UsageStatsTracker & Kartu Edukasi | **Berjalan Penuh** | Query `UsageStatsManager` di `Dispatchers.IO`, kartu edukasi + tombol 1-tap ke `ACTION_USAGE_ACCESS_SETTINGS` + tips OEM. *Catatan:* panduan **Restricted Settings (Android 13–15)** untuk APK sideload belum ditambahkan. |
| `FR-15` | Aksi Force Stop (Standar & Shizuku) | **Berjalan Sebagian** | Jalur `App Info` (Standar) dan `am force-stop` (Shizuku) berjalan. **2 Celah:** (1) Belum ada proteksi daftar paket sistem/kritis yang di-update Play Store (`GMS`, `Gboard`, `Launcher`, `Telepon`, `Alarm`, `Shizuku`). (2) Tombol utama hanya menghentikan 1 aplikasi teratas (`firstOrNull()`), belum mendukung *force-stop* semua sekaligus di Mode Shizuku. |
| `FR-16` | Toggle Shizuku & Izin Binder | **Berjalan Penuh** | Cek terpasang → cek running → minta izin Binder → badge status + dialog panduan non-crash. *Catatan minor:* UI belum auto-refresh saat `ON_RESUME` jika izin dicabut dari luar aplikasi. |
| `FR-17` | OEM Helper (Xiaomi/Infinix/Oppo) | **Berjalan Penuh** | `OemDetector` mendeteksi Xiaomi/Redmi/POCO (`HyperOS/MIUI`), Infinix/Tecno/itel (`XOS/HiOS`), dan Oppo/Realme/OnePlus (`ColorOS/Realme UI`), lalu mengurutkan panduan yang cocok paling atas di `OemTipsScreen`. |
| `FR-18` | Whitelist (`DataStore`) & Riwayat (`Room`) | **Berjalan Sebagian** | Skema Room & DataStore 100% sesuai PRD. **Celah P1:** `SocialMediaSafetyFilter.isWhitelisted()` mencocokkan URI SAF mentah (`content://.../tree/primary%3A...`) terhadap path `MediaStore` (`Documents/...`) pakai `startsWith`, sehingga whitelist folder SAF **tidak memblokir file hasil scan `MediaStore`** di Quick Clean & Deep Clean. |
| `FR-19` | Loading Shimmer, Empty State, Error Shake | **Berjalan Penuh** | Semua layar memiliki `LiquidGlassSkeletonRow`/`ShimmerBox`, `PlongEmptyStateCard` (`220ms`), dan `ErrorShakeContainer` (`±6dp`, `300ms`). |
| `FR-20` | Edge Cases (File Hilang, Delta Nol, Cancel) | **Berjalan Penuh** | File yang sudah hilang dilewati (`skippedCount`), delta `StatFs` di-clamp `≥ 0`, dan pembatalan scan memakai `ensureActive()` + pembatalan `Job`. |
| `FR-21` | Validasi Input & Search Debounce `300ms` | **Berjalan Penuh** | Input dibatasi 64 karakter, `debounce(300L)`, pencarian *case-insensitive substring* di `SosmedViewModel` dan `DeepCleanViewModel`. |
| `FR-22` | Micro-Celebration `360ms` & Snackbar Undo | **Berjalan Penuh** | `MorphQuickCleanButton` menggambar centang + 8 partikel `360ms` saat selesai bersih-bersih; `WhitelistScreen` memiliki *swipe-to-dismiss* + Snackbar **Undo**. |

---

## 3. Audit Kejujuran & Keamanan (*Zero-Gimmick*)

### A. Label Suhu ("Suhu Baterai" vs "Suhu CPU / HP")
- **Tidak ada** klaim palsu `"Suhu CPU"` di seluruh layar UI.
- **Perlu perbaikan teks agar 100% akurat & transparan:**
  - `feature/dashboard/.../DashboardScreen.kt:466,471`: masih tertulis `"Suhu HP"` (seharusnya `"Suhu Baterai"`).
  - `engine/thermal/.../BatteryThermalMonitor.kt:31,39`: masih tertulis `"Suhu HP adem..."` dan `"Suhu HP tinggi!..."` (seharusnya `"Suhu baterai..."`).
  - `feature/cooler/.../CoolerScreen.kt`: subjudul sudah menulis *"Pantau suhu baterai asli"*, tetapi di dalam kartu angka besar belum ada label teks `"Suhu Baterai"` yang terlihat langsung (baru ada di `contentDescription` ikon).
  - `engine/thermal/.../BatteryThermalMonitor.kt:115`: fallback `intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300)` akan diam-diam menghasilkan `30.0°C` jika extra tidak tersedia. Harus diubah ke default `-1` agar menampilkan `--.-°C` jika sensor tidak terbaca.

### B. Kejujuran Pembersihan Cache di Mode Standar
- **LOLOS AUDIT:** `StandardEngine.trimAppCaches()` hanya menghapus `context.cacheDir` dan `context.externalCacheDir` milik Plong sendiri, mengembalikan jumlah byte aktual yang benar-benar terhapus, dan menyetel `requiresManualAppInfo = true` agar UI menampilkan tombol panduan ke Penyimpanan Sistem. **Tidak pernah** memalsukan pembersihan cache aplikasi lain.
- **Catatan kecil kejujuran di Pendingin HP:** Pada `CoolerViewModel.forceStopApp()` (baris 173–192), saat Mode Standar hanya membuka halaman `App Info`, aplikasi langsung menyimpan riwayat `THERMAL_STOP` dengan `status = CleanupStatus.SUCCESS` dan `itemsAffected = 1`, padahal Plong tidak tahu apakah pengguna benar-benar menekan *"Paksa Berhenti"* di Pengaturan Android.

### C. Keamanan Filter Database WhatsApp & Telegram
- **Aktif di layer `:engine:scanner`:** `SocialMediaSafetyFilter` memblokir `msgstore*`, `wa.db*`, `chatsettings*`, `axolotl*`, `cache4.db*`, `tgnet*`, `*.db`, `*.db-wal`, `*.db-shm`, `*.sqlite*`, `*.crypt*`, serta direktori `Databases`, `Backups`, `.Shared`, `Telegram Databases` saat pemindaian **dan** dicek ulang sebelum penghapusan (`QuickCleanScanner.clean`, `SocialMediaScanner.clean`, `DeepCleanScanner.clean`).
- **Celah P0 yang ditemukan:** Di `DeepCleanScanner.scanBasicResidualFolders()` (baris 363–384), pengecekan `isProtectedChatOrDatabase(dir.absolutePath, candidatePkg)` dijalankan pada folder induk `Android/media/<packageName>` (misal `Android/media/com.whatsapp`). Nama folder itu tidak mengandung kata `databases`, sehingga bila `isPackageInstalled("com.whatsapp")` keliru mengembalikan `false`, folder `com.whatsapp` (yang berisi `WhatsApp/Databases`) bisa masuk daftar Residual!

### D. Audit `AndroidManifest.xml` di Semua 12 Modul (+ Merged Debug & Release)
- **LOLOS 100%:**
  - `android.permission.INTERNET`: **TIDAK ADA** di semua modul sumber maupun manifest gabungan (debug & release).
  - `android.permission.MANAGE_EXTERNAL_STORAGE`: **TIDAK ADA**.
  - `AccessibilityService`: **TIDAK ADA**.
  - Izin yang aktif hanya: `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `PACKAGE_USAGE_STATS` (opsional), `moe.shizuku.manager.permission.API_V23` + `rikka.shizuku.ShizukuProvider` (opsional dari `:engine:privilege`).

### E. Proteksi Force Stop terhadap Aplikasi Sistem & Penting
- **BELUM MEMADAI (Celah P0):**
  - `UsageStatsTracker.kt:93-95` hanya menyaring `isSystemApp && !isUpdatedSystemApp`. Aplikasi sistem/penting yang pernah diperbarui lewat Play Store memiliki flag `FLAG_UPDATED_SYSTEM_APP`, sehingga tetap lolos ke daftar aktif, antara lain: `com.google.android.gms` (Google Play Services), `com.android.vending` (Play Store), `com.google.android.inputmethod.latin` (Gboard / keyboard aktif), launcher bawaan (`com.miui.home`, `com.oppo.launcher`, dll.), `Telepon`, `Alarm/Jam`, dan `moe.shizuku.privileged.api` (Shizuku sendiri).
  - `ShizukuEngine.forceStopPackage()` dan `PlongShizukuUserService.forceStop()` hanya memvalidasi format regex nama paket, belum memiliki *hardcoded denylist* paket sistem/kritis/launcher/IME.

---

## 4. Audit Edge Case & Ketahanan Crash

### A. Izin Shizuku Dicabut Tiba-Tiba
- **Eksekusi aman dari crash:** `DelegatingPrivilegeEngine.resolveActiveEngine()` selalu memanggil `shizukuController.refreshAvailability()` sebelum menjalankan perintah dan otomatis fallback ke `StandardEngine`. `ShizukuEngine.executeWithUserService()` membungkus `bindUserService`/`unbindUserService` dalam `runCatching` dengan batas waktu `4 detik` (`withTimeoutOrNull`).
- **Celah UX:** Jika user mencabut izin Plong di aplikasi Shizuku (tanpa mematikan layanan Shizuku), `binderDeadListener` tidak terpanggil. Akibatnya badge di `DashboardScreen` / `SettingsScreen` bisa tetap menampilkan *"Aktif • Mode Shizuku"* sampai user membuka ulang atau menekan *"Cek Ulang Status"* (belum ada refresh otomatis di lifecycle `ON_RESUME`).

### B. Scan Dibatalkan atau Aplikasi Diminimalkan
- **Pembatalan manual:** `DashboardViewModel.cancelScan()` membatalkan `activeScanJob` dan semua loop scanner memeriksa `ensureActive()` sehingga berhenti bersih tanpa leak atau crash.
- **Pindah tab / tekan Back / tutup layar:** `onCleared()` di `DashboardViewModel`, `SosmedViewModel`, dan `DeepCleanViewModel` membatalkan job scan aktif.
- **Diminimalkan (`ON_STOP`):** Scan berjalan di `viewModelScope` pada `Dispatchers.IO` (aman, tidak memblokir UI). Jika sistem OEM mematikan proses saat di latar belakang, saat dibuka lagi state mulai bersih dari awal tanpa crash.

### C. Izin Ditolak di Android 8–15 (termasuk *Restricted Settings*)
- **Android 8–12 (`READ_EXTERNAL_STORAGE`) & Android 13+ (`READ_MEDIA_*`):**
  - Di `DashboardScreen`, penolakan izin ditangani aman dengan pesan santai + *micro-shake* + tombol "Coba Lagi" & "Pengaturan".
  - **Celah 1:** `DeepCleanScreen` langsung menjalankan `scan()` tanpa meminta izin media terlebih dahulu jika dibuka sebelum Dashboard.
  - **Celah 2:** Android 14–15 (`API 34–35`) memperkenalkan *Selected Photos Access* (`READ_MEDIA_VISUAL_USER_SELECTED`), belum ditangani eksplisit (juga muncul sebagai warning `SelectedPhotoAccess` di `lintDebug`).
  - **Celah 3:** **Restricted Settings (Android 13–15)** — saat pengguna memasang APK dari luar Play Store (misalnya APK dari GitHub Actions), Android memblokir sakelar *Akses Penggunaan* (`PACKAGE_USAGE_STATS`) hingga user membuka *Info Aplikasi Plong → ikon 3 titik pojok kanan atas → Izinkan setelan yang dibatasi*. Panduan langkah ini belum tersedia di kartu edukasi `CoolerScreen` maupun `OemTipsScreen`.

---

## 5. Rekomendasi Perbaikan Prioritas (Sebelum Masuk v2)

Urutan perbaikan yang disarankan sebelum membangun fitur baru (Onboarding, Storage Analyzer, Trash Bin):

### Prioritas P0 — Kritis (Keamanan Data & Stabilitas Sistem)
1. **Tambahkan *Hardcoded Protected Package Filter* untuk Force Stop** di `UsageStatsTracker`, `ShizukuEngine`, dan `PlongShizukuUserService`:
   - Selalu blokir paket Plong sendiri, `moe.shizuku.privileged.api`, launcher aktif (`Intent.CATEGORY_HOME`), keyboard/IME aktif (`Settings.Secure.DEFAULT_INPUT_METHOD`), serta prefix/paket inti sistem (`android`, `com.android.systemui`, `com.android.settings`, `com.android.phone`, `com.google.android.gms`, `com.android.vending`, telepon, alarm/jam).
2. **Perbaiki `DeepCleanScanner.scanBasicResidualFolders()` agar nol *false positive*:**
   - Blokir secara hardcoded folder milik WhatsApp/Telegram (`com.whatsapp`, `com.whatsapp.w4b`, `org.telegram.*`) dan semua folder yang di dalamnya berisi `Databases`/`Backups`.
   - Pada Android 11+ tanpa `QUERY_ALL_PACKAGES`, jangan mengandalkan `getPackageInfo()` mentah saja; verifikasi terhadap daftar aplikasi terdeteksi atau tandai residual hanya jika benar-benar aman/terkonfirmasi agar folder aplikasi aktif tidak pernah ikut terhapus.

### Prioritas P1 — Tinggi (Fungsionalitas Inti & Kejujuran)
3. **Perbaiki pencocokan Whitelist SAF vs `MediaStore` di `SocialMediaSafetyFilter.isWhitelisted()`:**
   - Ekstrak relative path dari URI SAF (misal `primary:Documents/Kerja` → `documents/kerja/`) agar folder yang di-whitelist lewat SAF benar-benar melindungi file hasil scan `MediaStore` di Quick Clean dan Deep Clean.
4. **Koreksi Kejujuran Suhu Baterai:**
   - Ubah label `"Suhu HP"` → `"Suhu Baterai"` di `DashboardScreen`, `CoolerScreen`, dan deskripsi `ThermalLevel`.
   - Ubah fallback `EXTRA_TEMPERATURE` di `BatteryThermalMonitor` dari `300` (`30.0°C`) menjadi `null` / tidak mengemisi angka palsu jika sensor tidak ada.
5. **Perbaiki Penghapusan Folder Residual & File Non-Media Android 11+:**
   - Tambahkan penghapusan rekursif aman (`deleteRecursively` dengan re-validasi safety filter di setiap anak file) khusus target direktori residual pada `StandardEngine`.
   - Pisahkan URI media (`Images`/`Video`/`Audio`) dari URI `MediaStore.Files` non-media sebelum memanggil `MediaStore.createDeleteRequest` (berikan pesan jujur / panduan SAF jika file non-media di-tolak Scoped Storage Android 11+).
6. **Lengkapi Alur Izin Android 13–15:**
   - Tambahkan permintaan izin media di `DeepCleanScreen` (sama seperti Dashboard) + dukung `READ_MEDIA_VISUAL_USER_SELECTED` (Android 14+).
   - Tambahkan panduan singkat **Restricted Settings (Android 13–15)** di `CoolerScreen` dan `OemTipsScreen` untuk pengguna yang memasang APK dari luar Play Store.
7. **Auto-Refresh Status Izin saat `ON_RESUME`:**
   - Refresh `shizukuController.refreshAvailability()` dan `usageStatsTracker.hasUsageStatsPermission()` saat layar kembali ke foreground (`Lifecycle.Event.ON_RESUME`) di `DashboardScreen`, `CoolerScreen`, dan `SettingsScreen`.

### Prioritas P2 — Minor (UX Polish & Kebersihan Kode)
8. **Dukungan `pm trim-caches` di Dashboard saat Quick Clean Kosong (Mode Shizuku):**
   - Jika Mode Shizuku aktif dan hasil scan file sampah = 0, tetap sediakan aksi **"Bersihkan Cache Sistem (Shizuku)"** agar power-user tidak terhenti di *empty state*.
9. **Kejujuran Catatan Riwayat & Aksi Batch di `CoolerScreen`:**
   - Bedakan status/catatan riwayat saat Mode Standar hanya membuka `App Info` (jangan dianggap pasti terhenti), dan sediakan opsi **"Hentikan Semua"** khusus saat Mode Shizuku aktif.
10. **Bersihkan `DashboardViewModel.createStorageSettingsIntent()`:**
    - Hapus helper tidak terpakai tersebut (atau gunakan `context.packageName` agar tidak hardcode `"com.plong.app"`).
