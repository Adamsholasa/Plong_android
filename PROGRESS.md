# PROGRESS.md — Plong

> **Terakhir diperbarui:** 2026-12-24 | **Acuan:** `PRD.md` & `AGENTS.md` **Cara pakai untuk AI:** Baca bagian **Status Sekarang** sebelum mulai. Perbarui file ini hanya setelah task/fase selesai dan lolos verifikasi.

## Status Sekarang

* **Fase Aktif:** `Phase 0 – Foundation`
* **Task Terakhir Selesai:** `[belum ada]`
* **Task Berikutnya:** `0.1 Setup project multi-modul Kotlin + Compose + Hilt + R8`
* **Status Build/Check:** `[ ] lintDebug` | `[ ] compileDebugKotlin` | `[ ] testDebugUnitTest` | `[ ] assembleDebug`

## Progress per Fase

Status: `[ ]` Belum mulai · `[/]` Sedang dikerjakan · `[x]` Selesai & terverifikasi

### Phase 0 – Foundation

* \[ \] `0.1` Setup project multi-modul Gradle (Kotlin DSL), Compose, Material 3, Hilt, Version Catalog, dan konfigurasi R8 (`AndroidManifest.xml` tanpa `INTERNET` & `MANAGE_EXTERNAL_STORAGE`)
* \[ \] `0.2` `:core:designsystem` — Theme *Liquid Glass* pastel mint-putih (mode terang utama + Dark Mode ikut sistem), *1px specular highlight*, tipografi `tabular-nums`, dan motion tokens (`spring`, *reduced motion*, *fallback* API `< 31`)
* \[ \] `0.3` `:core:database` (Room `plong_db`: `cleanup_history`, `thermal_samples`) & `:core:datastore` (`plong_prefs`)
* \[ \] `0.4` `:core:common` — Byte formatter, `StatFs` helper, OEM detector (HyperOS/MIUI, XOS/HiOS, ColorOS), dan *reduced motion* helper

### Phase 1 – Core Workflow (`P0`)

* \[ \] `1.1` `:engine:privilege` — Interface `PrivilegeEngine` & `StandardEngine` (`MediaStore`, SAF, `ACTION_APPLICATION_DETAILS_SETTINGS`)
* \[ \] `1.2` `:engine:scanner` — `QuickCleanScanner` (`.tmp`, `.log`, thumbnail, `.apk` bekas) (`FR-02`)
* \[ \] `1.3` `:feature:dashboard` — Bento Grid, storage card (*rolling numbers*), *Dynamic Status Pill*, morph CTA **"Gas Sikat!"**, dan delta ruang riil (`FR-01`, `FR-03`, `FR-04`, `FR-05`, `FR-19`, `FR-20`)
* \[ \] `1.4` `:engine:scanner` — `SocialMediaScanner` WA & Telegram + *hardcoded safety filter* (`msgstore*.db*`, `Databases`, `Backups`) (`FR-09`, `FR-10`, `FR-11`)
* \[ \] `1.5` `:feature:sosmed` — Tab WA/TG, filter kategori, preview sheet (`FR-12`), pesan penenang, dan *Hold-to-Confirm* `1.2s`
* \[ \] `1.6` `:engine:scanner` — `DeepCleanScanner` (file besar, folder kosong, residual dasar) (`FR-06`)
* \[ \] `1.7` `:feature:deepclean` — Filter/sort (*layout animation*), *multi-select* (`FR-08`), *expandable search* (`FR-21`), dan *Hold-to-Confirm* `1.2s` (`FR-07`)
* \[ \] `1.8` `:engine:thermal` — `BatteryThermalMonitor` & `UsageStatsTracker` (`FR-13`, `FR-14`)
* \[ \] `1.9` `:feature:cooler` — Monitor suhu `tabular-nums`, status termal, daftar app boros, dan aksi *Force Stop* (`FR-15`)

### Phase 2 – Secondary Features (`P1`)

* \[ \] `2.1` `:engine:privilege` — `ShizukuEngine` (`pm trim-caches`, `am force-stop`) + fallback aman jika Shizuku mati (`FR-05`, `FR-16`)
* \[ \] `2.2` `:feature:settings` — Toggle Shizuku (*squash-and-stretch*), Whitelist (`DataStore`), Riwayat (`Room`), dan panduan otomatis OEM (`FR-16`, `FR-17`, `FR-18`)

### Phase 3 – Polish & Optimization (`P2`)

* \[ \] `3.1` High-Craft Motion Pass: *shared element*, *checkmark draw* + partikel `360ms`, *snackbar Undo*, *error shake*, *skeleton shimmer handoff*, *empty-state transition*, dan *pull-to-refresh* (`FR-22`)
* \[ \] `3.2` *Fallback* *Liquid Glass* API 26–30, audit `NFR-01`..`NFR-08` (APK R8 `≤ 15 MB`, RAM `≤ 160 MB`), dan pengujian pada HP RAM 4 GB (Xiaomi/Infinix/Oppo)

### Phase 4 – Future (`v2 / TBD` — jangan dikerjakan dulu)

* \[ \] Toggle tema manual Terang / Gelap / Sistem dengan transisi *liquid ink wipe*
* \[ \] Detektor Foto Kembar & Buram offline (`dHash`/`pHash` & Laplacian variance)
* \[ \] App Freeze / Hibernasi aplikasi (`pm disable-user`)
* \[ \] Storage Visualizer (*Treemap* interaktif)
* \[ \] *Wireless Debugging / on-device ADB* mandiri & opsi **Root** (`libsu`)
* \[ \] Jadwal pemindaian otomatis & notifikasi pintar (`WorkManager`)
* \[ \] Pertimbangan monetisasi (donasi / Pro sekali bayar — tetap tanpa iklan)

## Keputusan & Deviasi dari `PRD.md`

Catat setiap perubahan yang sudah disetujui agar sesi AI baru tidak mengembalikannya ke versi lama.

* `2026-12-23` — Inisialisasi `PRD.md` v1.0: Mode Standar + toggle Shizuku opsional, 100% offline tanpa izin `INTERNET`, desain *Liquid Glass* pastel mint-putih (mode terang utama + Dark Mode ikut sistem di v1; toggle tema manual di v2).

## Blocker / Isu Aktif

* `[belum ada]`

## Log Sesi Singkat *(simpan 5–10 entri terbaru)*

| Tanggal | Fase / Task | File Utama Diubah | Hasil Check | Catatan Berikutnya |
| :--- | :--- | :--- | :--- | :--- |
| `2026-12-24` | `Docs Init` | `PRD.md`, `AGENTS.md`, `PROGRESS.md` | `N/A (dokumen)` | Mulai `0.1 Setup project multi-modul` |