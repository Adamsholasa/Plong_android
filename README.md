<div align="center">
  <img src="core/designsystem/src/main/res/drawable-nodpi/plong_logo.webp" alt="Plong Logo" width="112" />
  <h1>Plong</h1>
  <p><strong>100% Offline, Zero-Gimmick Android Storage Cleaner &amp; Battery Thermal Monitor</strong></p>

  <p>
    <img src="https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
    <img src="https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
    <img src="https://img.shields.io/badge/Android-8.0%E2%80%9316_(API_26%E2%80%9336)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android API" />
    <img src="https://img.shields.io/badge/Internet_Permission-None_(Offline)-00C896?style=flat-square" alt="Offline" />
    <img src="https://img.shields.io/badge/Release_APK-1.94_MB_(R8)-2EA44F?style=flat-square" alt="Release APK Size" />
  </p>
</div>

---

## Why Plong?

Most Android cleaner apps rely on invasive permissions (`MANAGE_EXTERNAL_STORAGE`, `AccessibilityService`), fake RAM-boost animations, intrusive ads, or cloud telemetry. **Plong** takes the opposite approach:

- **100% Free Forever** — No ads, no subscriptions, no locked Pro tiers, no login.
- **100% Offline** — Zero `INTERNET` permission. Your files never leave your device.
- **Zero-Gimmick Honesty** — Real bytes from `StatFs`, `MediaStore`, and `StorageStatsManager`. Real battery temperature from `BatteryManager` (displays `--.-°C` when unavailable, never a fake `30°C` fallback).
- **Safety by Hardcode** — WhatsApp & Telegram chat databases (`msgstore*`, `Databases`, `Backups`, `cache4.db`, `tgnet.dat`) are protected at the engine layer before scanning and again before deletion.

---

## Key Features

### Core Cleaning & Monitoring
- **Quick Clean (Dashboard):** Scans app-accessible caches, `.tmp`, `.log`, `.thumbdata*`, and leftover `.apk` files with cancelable background scanning and honest `reportedBytesDeleted` vs. `StatFs` delta reporting.
- **Social Media Cleaner (WhatsApp & Telegram):** Scoped Storage / SAF folder scanning grouped by Video, Images, Voice Notes, Documents, Stickers/GIFs, and Sent media, complete with quick thumbnail preview and hardcoded chat database protection.
- **Deep Clean:** Large files, empty folders, residual folder policy (fail-closed on Android 11+ without `QUERY_ALL_PACKAGES`), plus quick filter chips for **Screenshots > 30 Days**, **Screenshots > 90 Days**, and **Large Videos**.
- **Battery Thermal Monitor (Pendingin):** Real-time battery temperature (`Normal`, `Warm`, `Hot`, or `Unavailable`), `UsageStats` background app insights, OEM-specific tips (Xiaomi HyperOS/MIUI, Infinix/Tecno XOS/HiOS, Oppo/Realme ColorOS), and Restricted Settings guidance for sideloaded Android 13–15+ APKs.

### Optional Power-User Mode (Shizuku)
- Works seamlessly out of the box in **Standard Mode** (`MediaStore`, SAF, `App Info` redirect).
- Optional **Shizuku** toggle enables `pm trim-caches` (even when Quick Clean finds 0 local junk) and `am force-stop` (batch or per-app), guarded by `ProtectedPackageRegistry`.
- **Android 16 Compatibility Fallback:** Includes an automatic session-cached `ShizukuBinderWrapper` (`SHELL_COMMAND_TRANSACTION`) fallback when Shizuku's `UserService` hits the upstream Android 16 `LoadedApk.makeApplicationInner` NPE—verified clearing **2.68 GB** of real system cache on an Infinix X6873 (Android 16 / SDK 36).

### Wave 2.1 & 2.2 Additions
- **3-Step Onboarding & Permission Center (`FR-23`):** Real-time `ON_RESUME` status for Media access (`Full` / `Partial` / `Denied` on Android 14–15), Usage Access, SAF WA/Telegram grants, and Shizuku.
- **Manual Theme Toggle (`FR-24`):** `System`, `Light`, and `Dark` *Liquid Glass* themes with reduced-motion-aware transitions.
- **Local Quarantine & Native System Trash (`FR-25`):** Local/SAF files move safely into `filesDir/plong_quarantine/` (Room v2 `MIGRATION_1_2`, `7 / 14 / 30`-day auto-purge via `WorkManager`, rollback on source-delete failure, anti-traversal guards), while public gallery media on Android 11+ routes directly to **`MediaStore.createTrashRequest()`** (30-day Android System Trash, zero duplicate space).
- **Storage Analyzer & Treemap (`FR-26`):** Interactive Compose `Canvas` Treemap for storage categories plus per-app breakdown via `StorageStatsManager` (without `QUERY_ALL_PACKAGES`).
- **On-Device Duplicate & Blur Photo Detector (`FR-27`):** 3-stage exact duplicate scanner (`size > 1 KB` → partial 4 KB+4 KB SHA-256 → full 64 KB streaming SHA-256), anchor-based 64-bit `dHash` (Hamming distance `≤ 6`), conservative Laplacian variance blur detection, side-by-side comparison preview, and smart selection that always preserves at least one original.
- **Non-Destructive Offline Photo Compression (`FR-28`):** Three presets (`Light`, `Balanced`, `Max Savings`) preserving EXIF orientation, refusing to save when output isn't smaller than the original, and saving copies to `Pictures/Plong Compressed`.

---

## Security & Privacy Architecture

Plong enforces **fail-closed, defense-in-depth** rules across every destructive path:

- **`ProtectedPackageRegistry`:** Blocks force-stop on Plong, Shizuku, active Home launcher (`CATEGORY_HOME`), active IME (`DEFAULT_INPUT_METHOD`), SystemUI, Settings, GMS, Play Store, dialer, and alarm packages—re-validated right before `am force-stop` execution.
- **`DeletionSafetyGuard` & `SafeRecursiveDirectoryDeleter`:** Pre-scans folders deterministically before deleting children; checks symlinks (`NOFOLLOW_LINKS`), canonical root boundaries, parent directory stability, file identity changes, and live DataStore whitelist re-validation at execution time.
- **`WhitelistMatcher`:** Segment-boundary normalization across encoded SAF tree URIs, MediaStore relative paths, and local file paths (`Documents/Kerja` protects its children without blocking `Documents/Kerja2`).

### Merged Release Permissions
| Forbidden Permissions | Status |
| :--- | :---: |
| `android.permission.INTERNET` | **0 (Absent)** |
| `android.permission.MANAGE_EXTERNAL_STORAGE` | **0 (Absent)** |
| `android.permission.QUERY_ALL_PACKAGES` | **0 (Absent)** |
| `AccessibilityService` | **0 (Absent)** |

*Active scoped permissions:* `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `PACKAGE_USAGE_STATS` (optional), `moe.shizuku.manager.permission.API_V23` (optional), plus standard `WorkManager` merger permissions (`WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`).

---

## Architecture & Tech Stack

Multi-module **Clean Architecture + MVVM** with **Jetpack Compose**, **Material 3 (Liquid Glass + Bento Grid)**, **Hilt**, **Coroutines/Flow**, **Room (v2)**, **DataStore**, **WorkManager**, and **R8 full mode**:

```text
:app                 Entry point, MainActivity, NavHost (4-tab Glass Bar + sub-routes), WorkManager
:core:common         Security policies (ProtectedPackage, ChatDB, WhitelistMatcher), permissions, formatters
:core:database       Room v2 (plong_db), MIGRATION_1_2, CleanupHistory, ThermalSample, QuarantineItem
:core:datastore      Preferences DataStore (themeMode, onboarding, whitelist, SAF URIs, retention days)
:core:designsystem   Liquid Glass theme, adaptive motion tokens, PlongLogo, reusable components
:engine:privilege    Strategy pattern: StandardEngine + ShizukuEngine (UserService + BinderWrapper fallback)
:engine:scanner      QuickClean, DeepClean, SocialMedia, Quarantine, StorageAnalyzer, Duplicates, PhotoCompress
:engine:thermal      BatteryThermalMonitor & UsageStatsTracker
:feature:dashboard   Home Bento dashboard, storage ring, Quick Clean morph CTA
:feature:sosmed      WhatsApp & Telegram SAF cleaner + preview sheet
:feature:deepclean   Deep Clean, quick filters, Analyzer/Treemap, Duplicates/Blur, Photo Compressor
:feature:cooler      Battery temperature monitor, app usage & Force Stop controls
:feature:settings    Onboarding, Theme, Permission Center, Trash/Quarantine, Whitelist, History, OEM Tips
```

---

## Building Locally

**Requirements:** JDK 17 (Temurin 17 recommended) and Android SDK Platform 35 (`compileSdk = 35`, `minSdk = 26`).

```bash
# Run unit tests
./gradlew testDebugUnitTest --no-daemon

# Run Android Lint across all 12 modules
./gradlew lintDebug --no-daemon

# Build Debug APK
./gradlew assembleDebug --no-daemon

# Build R8-shrunk Release APK
./gradlew assembleRelease --no-daemon
```

> **Windows Note:** `4` symlink security tests inside `:engine:privilege` use `Files.createSymbolicLink` and require Windows Developer Mode / Administrator privilege locally; they pass out of the box on Linux CI (`.github/workflows/android-apk.yml`).

---

## Documentation & Audit Reports

| Document | Purpose |
| :--- | :--- |
| [prd.md](prd.md) | Product Requirements Document (`FR-01` to `FR-28`, `NFR-01` to `NFR-08`, local Room v2 & DataStore schema) |
| [AGENTS.md](AGENTS.md) | Engineering rules, permanent guardrails, and coding conventions |
| [PROGRESS.md](PROGRESS.md) | Session-by-session development tracker |
| [docs/QA_CHECKLIST.md](docs/QA_CHECKLIST.md) | Manual QA checklist for physical Android devices |
| [docs/AUDIT_V1.md](docs/AUDIT_V1.md) | Initial v1 codebase audit |
| [docs/reports/SECURITY_HARDENING_REPORT.md](docs/reports/SECURITY_HARDENING_REPORT.md) | v1.0 security hardening report (20 security test scenarios, R8 & manifest audit) |
| [docs/reports/WAVE_2_1_REPORT.md](docs/reports/WAVE_2_1_REPORT.md) | Wave 2.1 report (`FR-23`–`FR-25`, Room v1→v2 Quarantine, Shizuku Android 16 fallback) |
| [docs/reports/WAVE_2_2_REPORT.md](docs/reports/WAVE_2_2_REPORT.md) | Wave 2.2 report (`FR-26`–`FR-28`, Storage Analyzer Treemap, Duplicates/Blur, Offline Photo Compression) |
| [docs/reports/PHASE_2_REPORT.md](docs/reports/PHASE_2_REPORT.md) | Security Hardening Phase 2 report |
| [docs/reports/PHASE_3_REPORT.md](docs/reports/PHASE_3_REPORT.md) | Security Hardening Phase 3 report |

