# AGENTS.md — Plong

> **Aturan Utama:** File ini mengatur *cara kerja* AI coding. Untuk *apa yang dibangun* (fitur, layar, data model, roadmap), **`PRD.md` adalah satu-satunya acuan utama (*single source of truth*).**

## 1. Ringkasan Proyek & Stack

* **Nama & Tujuan:** **Plong** — Aplikasi pembersih cache, sampah media sosial (WhatsApp & Telegram), dan pemantau suhu HP Android yang 100% offline, bebas iklan, berdesain *Liquid Glass* yang ringan, dan jujur tanpa gimmick.
* **Platform:** Android Native (`minSdk 26` / Android 8.0 Oreo, `targetSdk 34/35` / Android 14–15), siap Google Play Store (Mode Standar) + opsi toggle Shizuku.
* **Tech Stack:** Kotlin Native, Jetpack Compose, Material 3 (Dynamic Color + *Liquid Glass* + *Bento Grid*), MVVM / Clean Architecture ringan (multi-modul), Room Database, DataStore, Hilt (DI), Kotlin Coroutines + `Flow`, WorkManager, Coil, Shizuku API (opsional), R8.
* **Build Tool / Package Manager:** Gradle (Kotlin DSL + Version Catalog `libs.versions.toml`).
* **Sumber Konteks Wajib (baca sebelum coding):**
  1. `PRD.md` — spesifikasi produk, `FR-01`..`FR-22`, `NFR-01`..`NFR-08`, `Data Model`, `Roadmap`
  2. `PROGRESS.md` — status fase & task terakhir yang sudah selesai

## 2. Alur Eksekusi Wajib (Jangan Loncat)

Setiap kali menerima instruksi baru, ikuti urutan ini:

1. **Baca dulu, jangan menebak:** Periksa file terkait serta bagian relevan di `PRD.md` (kode `FR-x`, route/screen, `Data Model`, *Dependencies Flow*) dan `PROGRESS.md`.
2. **Kerjakan 1 fase/task dalam 1 waktu:** Jangan mengerjakan fase berikutnya sebelum pemilik proyek mengonfirmasi selesai.
3. **Buat rencana singkat sebelum edit besar:** Jika perubahan menyentuh `> 2` file, *schema* Room/DataStore, `AndroidManifest.xml`, atau struktur modul, tulis daftar file yang akan diubah lalu minta persetujuan dulu.
4. **Eksekusi minimal & tepat sasaran:** Ubah hanya file yang diperlukan untuk task aktif. Jangan melakukan *refactor* besar atau "merapikan" kode lain yang tidak diminta.
5. **Verifikasi sebelum melapor selesai:** Jalankan perintah Gradle yang relevan dan laporkan hasilnya apa adanya (jangan mengklaim lulus jika belum dijalankan atau masih ada error).

## 3. Batasan & Larangan Keras (*Guardrails*)

* **Prinsip Permanen Plong (berlaku untuk v1, v2 / Phase 4, dan seterusnya — tidak boleh dilanggar):**
  1. Plong bersifat **100% GRATIS selamanya** untuk semua pengguna.
  2. **Tidak ada iklan** dalam bentuk apa pun (*no ads SDK*).
  3. **Tidak ada sistem berbayar, prabayar, langganan, donasi, atau fitur Pro yang dikunci.**
  4. **Tidak ada sistem login, akun, atau registrasi.**
  5. Tetap **100% offline** tanpa izin `android.permission.INTERNET` dan tanpa pelacak/telemetry.
* **Dilarang *scope creep*:** Jangan menambah fitur di luar scope fase aktif pada `PRD.md` (misalnya fitur v2 seperti *dHash* foto kembar/buram, *App Freeze*, *Treemap*, jadwal/notifikasi otomatis, *Wireless ADB* mandiri, *Root*, atau toggle tema manual Terang/Gelap sebelum pemilik proyek menyetujui masuk ke v2).
* **Dilarang ubah fondasi tanpa izin:** Jangan mengubah *schema* Room/DataStore, daftar route/screen, matriks izin `AndroidManifest.xml`, atau menambah *dependency*/library baru tanpa konfirmasi eksplisit.
* **Larangan izin berbahaya & SDK terlarang (permanen):**
  * **Dilarang** mendeklarasikan `android.permission.INTERNET` (aplikasi wajib 100% offline selamanya).
  * **Dilarang** mendeklarasikan `MANAGE_EXTERNAL_STORAGE` (wajib pakai `MediaStore` + SAF).
  * **Dilarang** menambahkan `AccessibilityService`, SDK iklan, SDK pembayaran/billing, SDK login/auth, atau SDK analitik/telemetry.
* **Keamanan data pengguna (Hardcoded Safety):** Filter pengecualian database chat WhatsApp/Telegram (`msgstore*.db*`, folder `Databases`, `Backups`) **wajib** dipasang di layer `:engine:scanner`, bukan hanya disembunyikan di UI.
* **Dilarang membuat asumsi diam-diam:** Jika ada konflik perilaku antar-versi Android (API 26–35), pembatasan SAF baru, atau *edge case* OEM (HyperOS/MIUI, XOS/HiOS, ColorOS) yang belum tertulis di `PRD.md`, **berhenti sejenak dan tanya** sambil sebutkan opsi singkat.
* **Zero-Gimmick Honesty:** Dilarang memalsukan progres, mengarang angka sampah, atau menulis klaim "RAM boost / pendingin instan". Seluruh angka byte dan suhu wajib berasal dari API sistem nyata (`StatFs`, `MediaStore`, `BatteryManager`, `UsageStatsManager`, atau output `Shizuku`).

## 4. Konvensi Kode & Arsitektur

* **Struktur multi-modul:**
  * `:app` — entry point, `MainActivity`, `NavHost`, Hilt root
  * `:core:designsystem` — theme *Liquid Glass* pastel mint-putih (mode terang utama + Dark Mode ikut sistem), motion tokens, komponen reusable
  * `:core:common` — byte formatter, `StatFs` helper, OEM detector, *reduced motion* helper
  * `:core:database` — Room DB (`plong_db`), DAO, Entity (`cleanup_history`, `thermal_samples`)
  * `:core:datastore` — DataStore (`plong_prefs`) untuk whitelist, toggle Shizuku, dan URI SAF
  * `:engine:privilege` — `PrivilegeEngine` (*Strategy Pattern*): `StandardEngine` + `ShizukuEngine`
  * `:engine:scanner` — `QuickCleanScanner`, `DeepCleanScanner`, `SocialMediaScanner`
  * `:engine:thermal` — `BatteryThermalMonitor`, `UsageStatsTracker`
  * `:feature:<nama>` — `dashboard`, `deepclean`, `sosmed`, `cooler`, `settings`
* **Pemisahan layer:** UI Compose tidak boleh memanggil I/O file, Room query, atau logika `Shizuku` secara langsung. Seluruh I/O disk wajib di `Dispatchers.IO`, dan aksi istimewa wajib melewati `PrivilegeEngine`.
* **Performa & Motion Compose:**
  * Tandai UI state dengan `@Immutable` / `@Stable` dan selalu beri `key` unik pada `LazyColumn`.
  * Gunakan *spring physics* yang *interruptible*, *tactile press* (`scale 0.96f`), `tabular-nums` (`fontFeatureSettings = "tnum"`), *exit lebih cepat dari enter* (`150ms` vs `250ms`), *hold-to-confirm* (`1.2s`) untuk aksi hapus permanen, dan wajib cek `Settings.Global.ANIMATOR_DURATION_SCALE == 0f` untuk *reduced motion*.
  * Sediakan *fallback* kaca semi-transparan ringan pada Android `< 12` (API `< 31`) agar tetap 60 fps di HP RAM 4 GB.
* **Penanganan state UI wajib:** Setiap layar wajib menangani:
  * *Loading state* (*skeleton shimmer* berdimensi identik, tanpa *layout shift*)
  * *Empty state* animatif dengan bahasa Bahasa Indonesia santai
  * *Error state* & pesan jelas (+ *horizontal micro-shake* `±6dp`, `300ms` saat izin ditolak/gagal)
  * Pembatalan proses scan (*cancel* bersih tanpa leak/crash)
* **Naming & Copywriting:** `PascalCase` untuk Composable/class/interface, `camelCase` untuk fungsi/variabel/properti, `lowercase` untuk nama modul/package. Copywriting UI memakai Bahasa Indonesia santai & jenaka secukupnya + selalu ada kalimat penenang di dekat tombol aksi (*"Tenang, foto & chat aman kok"*).
* **Bahasa Commit Git & Laporan `PROGRESS.md`:** Setiap pesan `git commit` dan laporan perkembangan di `PROGRESS.md` **wajib** ditulis dalam Bahasa Indonesia sehari-hari yang santai, jelas, dan mudah dipahami (hindari istilah teknis bahasa Inggris yang kaku kalau bisa dijelaskan dengan bahasa biasa).

## 5. Aturan Sinkronisasi dengan `PRD.md`

* Setiap implementasi fitur wajib mengikuti kode `FR-x`, prioritas (`P0/P1/P2`), dan *Acceptance Criteria* di `PRD.md`.
* Jika pemilik proyek menyetujui perubahan desain/fitur baru saat *coding*, **perbarui bagian terkait di `PRD.md`** dan catat di bagian **Keputusan & Deviasi** pada `PROGRESS.md`.
* Ikuti **10. Design Principles & Architecture Rules** di `PRD.md` secara konsisten di seluruh layar.

## 6. Perintah Verifikasi Proyek

Jalankan perintah berikut yang relevan setiap selesai mengerjakan task/fase:

* **Lint:** `./gradlew lintDebug`
* **Compile Check:** `./gradlew compileDebugKotlin`
* **Unit Test:** `./gradlew testDebugUnitTest` *(wajib lulus untuk filter keamanan WA/Telegram & kalkulasi byte)*
* **Build Debug:** `./gradlew assembleDebug`
* **Build Release (R8 — Phase 3):** `./gradlew assembleRelease`

## 7. Definition of Done (DoD)

Sebuah task atau fase baru dianggap **selesai** jika:

* \[ \] Semua `FR-x` dan *Acceptance Criteria* untuk task/fase tersebut terpenuhi.
* \[ \] Tidak ada operasi disk/file berjalan di `Main` thread.
* \[ \] *Loading* (*skeleton shimmer*), *empty*, *error state* (*micro-shake*), dan *reduced motion* sudah dicek.
* \[ \] Tidak ada fitur `Out of Scope` atau izin terlarang (`INTERNET`, `MANAGE_EXTERNAL_STORAGE`) yang ikut masuk.
* \[ \] Perintah Gradle (`lintDebug`, `compileDebugKotlin`, `testDebugUnitTest`, `assembleDebug`) lulus tanpa error baru.
* \[ \] `PROGRESS.md` sudah diperbarui dan ringkasan akhir menyebutkan: file yang diubah, hasil verifikasi, serta catatan *edge case*/TODO (jika ada).