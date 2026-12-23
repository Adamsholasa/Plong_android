# PROGRESS.md — Plong

> **Terakhir diperbarui:** 2026-12-23 | **Acuan:** `prd.md` & `AGENTS.md` **Cara pakai untuk AI:** Baca bagian **Status Sekarang** sebelum mulai. Perbarui file ini hanya setelah task/fase selesai dan lolos verifikasi.

## Status Sekarang

* **Fase Aktif:** `Phase 3 – Polish & Optimization (Selesai — Siap QA Perangkat Fisik v1.0)`
* **Task Terakhir Selesai:** `3.1 High-Craft Motion Pass & 3.2 Fallback API < 31 + R8 Release (1.7 MB)`
* **Task Berikutnya:** `QA manual perangkat fisik RAM 4 GB (Xiaomi/Infinix/Oppo) sebelum v1.0 release / Phase 4 (v2)`
* **Status Build/Check:** `[x] lintDebug` | `[x] compileDebugKotlin` | `[x] testDebugUnitTest` | `[x] assembleDebug` | `[x] assembleRelease`

## Progress per Fase

Status: `[ ]` Belum mulai · `[/]` Sedang dikerjakan · `[x]` Selesai & terverifikasi

### Phase 0 – Foundation

* [x] `0.1` Setup project multi-modul Gradle (Kotlin DSL), Compose, Material 3, Hilt, Version Catalog, dan konfigurasi R8 (`AndroidManifest.xml` tanpa `INTERNET` & `MANAGE_EXTERNAL_STORAGE`)
* [x] `0.2` `:core:designsystem` — Theme *Liquid Glass* pastel mint-putih (mode terang utama + Dark Mode ikut sistem), *1px specular highlight*, tipografi `tabular-nums`, dan motion tokens (`spring`, *reduced motion*, *fallback* API `< 31`)
* [x] `0.3` `:core:database` (Room `plong_db`: `cleanup_history`, `thermal_samples`) & `:core:datastore` (`plong_prefs`)
* [x] `0.4` `:core:common` — Byte formatter, `StatFs` helper, OEM detector (HyperOS/MIUI, XOS/HiOS, ColorOS), dan *reduced motion* helper

### Phase 1 – Core Workflow (`P0`)

* [x] `1.1` `:engine:privilege` — Interface `PrivilegeEngine` & `StandardEngine` (`MediaStore`, SAF, `ACTION_APPLICATION_DETAILS_SETTINGS`)
* [x] `1.2` `:engine:scanner` — `QuickCleanScanner` (`.tmp`, `.log`, thumbnail, `.apk` bekas) (`FR-02`)
* [x] `1.3` `:feature:dashboard` — Bento Grid, storage card (*rolling numbers*), *Dynamic Status Pill*, morph CTA **"Gas Sikat!"**, dan delta ruang riil (`FR-01`, `FR-03`, `FR-04`, `FR-05`, `FR-19`, `FR-20`)
* [x] `1.4` `:engine:scanner` — `SocialMediaScanner` WA & Telegram + *hardcoded safety filter* (`msgstore*.db*`, `Databases`, `Backups`) (`FR-09`, `FR-10`, `FR-11`)
* [x] `1.5` `:feature:sosmed` — Tab WA/TG, filter kategori, preview sheet (`FR-12`), pesan penenang, dan *Hold-to-Confirm* `1.2s`
* [x] `1.6` `:engine:scanner` — `DeepCleanScanner` (file besar, folder kosong, residual dasar) (`FR-06`)
* [x] `1.7` `:feature:deepclean` — Filter/sort (*layout animation*), *multi-select* (`FR-08`), *expandable search* (`FR-21`), dan *Hold-to-Confirm* `1.2s` (`FR-07`)
* [x] `1.8` `:engine:thermal` — `BatteryThermalMonitor` & `UsageStatsTracker` (`FR-13`, `FR-14`)
* [x] `1.9` `:feature:cooler` — Monitor suhu `tabular-nums`, status termal, daftar app boros, dan aksi *Force Stop* (`FR-15`)

### Phase 2 – Secondary Features (`P1`)

* [x] `2.1` `:engine:privilege` — `ShizukuEngine` (`pm trim-caches`, `am force-stop`) + fallback aman jika Shizuku mati (`FR-05`, `FR-16`)
* [x] `2.2` `:feature:settings` — Toggle Shizuku (*squash-and-stretch*), Whitelist (`DataStore`), Riwayat (`Room`), dan panduan otomatis OEM (`FR-16`, `FR-17`, `FR-18`)

### Phase 3 – Polish & Optimization (`P2`)

* [x] `3.1` High-Craft Motion Pass: *morph button* **"Gas Sikat!"** → **"Lagi nyapu..."** → *checkmark draw* + partikel `360ms` → **"Mantap, Kelar!"**, *rolling numbers* per digit (`tabular-nums`), *tactile press* (`scale 0.96f`), *hold-to-confirm* `1.2s` (*drain back*), *error micro-shake* (`±6dp`, `300ms`), *skeleton shimmer handoff*, *empty-state transition* (`220ms`), *sliding pill Glass Bar*, *snackbar Undo*, dan *pull-to-refresh* (`FR-22`)
* [x] `3.2` *Fallback* *Liquid Glass* API `< 31` & low-RAM, kepatuhan *reduced motion* (`ANIMATOR_DURATION_SCALE == 0f`), optimasi R8 + resource filtering (`app-release-unsigned.apk` = **1.7 MB**, jauh di bawah target `≤ 15 MB`), serta `lintDebug` & `lintVitalRelease` 0 error

### Phase 4 – Future (`v2 / TBD` — jangan dikerjakan dulu)

* [ ] Toggle tema manual Terang / Gelap / Sistem dengan transisi *liquid ink wipe*
* [ ] Detektor Foto Kembar & Buram offline (`dHash`/`pHash` & Laplacian variance)
* [ ] App Freeze / Hibernasi aplikasi (`pm disable-user`)
* [ ] Storage Visualizer (*Treemap* interaktif)
* [ ] *Wireless Debugging / on-device ADB* mandiri & opsi **Root** (`libsu`)
* [ ] Jadwal pemindaian otomatis & notifikasi pintar (`WorkManager`)
* [ ] Pertimbangan monetisasi (donasi / Pro sekali bayar — tetap tanpa iklan)

## Keputusan & Deviasi dari `PRD.md`

Catat setiap perubahan yang sudah disetujui agar sesi AI baru tidak mengembalikannya ke versi lama.

* `2026-12-23` — Inisialisasi `prd.md` v1.0: Mode Standar + toggle Shizuku opsional, 100% offline tanpa izin `INTERNET`, desain *Liquid Glass* pastel mint-putih (mode terang utama + Dark Mode ikut sistem di v1; toggle tema manual di v2).
* `2026-12-23` — Implementasi `ShizukuEngine` memakai `Shizuku.bindUserService` + AIDL (`IPlongShizukuService`) dengan `rikka.shizuku.ShizukuProvider` dideklarasikan di `:engine:privilege/src/main/AndroidManifest.xml` (modul pemilik dependency `dev.rikka.shizuku:provider`) sehingga lolos `lintDebug` dan otomatis fallback ke `StandardEngine`.
* `2026-12-23` — Menambahkan `resourceConfigurations += listOf("in", "id", "en")` pada `:app` agar APK rilis R8 ringkas (**1.7 MB**) tanpa menghilangkan bahasa Indonesia & Inggris.

## Blocker / Isu Aktif

* Pengujian fisik langsung di perangkat OEM RAM 4 GB (Xiaomi HyperOS/MIUI, Infinix XOS/HiOS, Oppo ColorOS) dan profiling JankStats / Android Studio Profiler belum dapat dijalankan dari lingkungan cloud VM; perlu QA manual pada perangkat fisik menggunakan APK rilis/debug.

## Log Sesi Singkat *(simpan 5–10 entri terbaru)*

| Tanggal | Fase / Task | File Utama Diubah | Hasil Check | Catatan Berikutnya |
| :--- | :--- | :--- | :--- | :--- |
| `2026-12-23` | `Phase 0 (0.1–0.4)` | Gradle multi-modul, `:core:designsystem`, `:core:database`, `:core:datastore`, `:core:common`, `:app` | `assembleDebug` & `testDebugUnitTest` lulus | Lanjut Phase 1 |
| `2026-12-23` | `Phase 1 (1.1–1.9)` | `:engine:privilege`, `:engine:scanner`, `:engine:thermal`, `:feature:dashboard/sosmed/deepclean/cooler`, `:app` | `assembleDebug` & 23/23 unit test lulus | Lanjut Phase 2 |
| `2026-12-23` | `Phase 2 (2.1–2.2)` | `ShizukuEngine`, `DelegatingPrivilegeEngine`, `:feature:settings`, `PlongAppRoot` | `assembleDebug` & 27/27 unit test lulus | Lanjut Phase 3 |
| `2026-12-23` | `Phase 3 (3.1–3.2)` | `PlongComponents.kt`, `PlongMotionTokensTest.kt`, `DashboardScreen.kt`, `CoolerScreen.kt`, `SosmedScreen.kt`, `DeepCleanScreen.kt`, `PlongAppRoot.kt`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `AndroidManifest.xml`, `PROGRESS.md` | `lintDebug`, `compileDebugKotlin`, 29/29 `testDebugUnitTest`, `assembleDebug`, `assembleRelease` (R8 **1.7 MB**) lulus semua | Siap QA fisik OEM RAM 4 GB / signing release |