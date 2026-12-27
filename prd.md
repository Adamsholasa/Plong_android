# PRD — Plong (Android Cache, Junk Cleaner & Thermal Monitor)

> **Status:** Wave 2.1 Aktif (Single Source of Truth)\
> **Terakhir diperbarui:** 27 Desember 2026\
> **Platform:** Android Native (`minSdk 26` / Android 8.0, `targetSdk 34/35` / Android 14–15)\
> **Bahasa Produk:** Bahasa Indonesia (santai, relatable, menenangkan)\
> **Aturan Dokumen:** Dokumen ini adalah acuan tunggal sebelum coding dimulai. Tidak ada kode aplikasi di dalam dokumen ini.

---

## 1. Product Overview & Problem Statement

| Atribut | Detail |
| :--- | :--- |
| **Nama Aplikasi** | **Plong** |
| **Tagline / Deskripsi 1 Kalimat** | Aplikasi pembersih cache, sampah media sosial, dan pemantau suhu HP Android yang 100% offline, bebas iklan, berdesain *Liquid Glass* yang ringan, dan jujur tanpa gimmick. |
| **Platform Target** | Android Native (smartphone), `minSdk 26` (Android 8.0 Oreo) – `targetSdk 35` (Android 15) |
| **Distribusi v1** | Siap Google Play Store (Mode Standar) dengan toggle opsional Shizuku untuk *power-user* |
| **Model Bisnis** | **Prinsip Permanen (v1, v2, dan seterusnya):** 100% GRATIS selamanya untuk semua pengguna, 100% offline tanpa izin `INTERNET`, tanpa iklan (*no ads SDK*), tanpa sistem berbayar/prabayar/langganan/fitur Pro yang dikunci, tanpa login/akun/registrasi, dan tanpa pelacak/telemetry. |

### Masalah Utama (Fakta & Observasi Lapangan)

1. **Cache & sampah media sosial cepat memenuhi storage:** Pada perangkat Android di Indonesia, akumulasi media forward, stiker, voice note, dan video grup di WhatsApp/Telegram menjadi penyebab paling sering penyimpanan penuh dan notifikasi *storage hampir habis*.
2. **Aplikasi pembersih populer penuh iklan & overclaim:** Banyak aplikasi *cleaner* di Play Store menyisipkan iklan layar penuh, animasi palsu, serta klaim tidak realistis (seperti "RAM boost 200%" atau "pendingin CPU instan") yang justru membebani baterai dan membuat pengguna (terutama Gen-Z dan orang tua) takut data pribadi ikut terhapus.
3. **Keterbatasan Scoped Storage & OEM background restriction:** Sejak Android 11+, aplikasi pihak ketiga tidak bebas menghapus cache aplikasi lain tanpa jalur khusus. Selain itu, antarmuka pabrikan seperti Xiaomi (HyperOS/MIUI), Infinix/Tecno (XOS/HiOS), dan Oppo/Realme (ColorOS) memiliki manajemen latar belakang ketat yang sering membunuh layanan pemindai atau menyulitkan pengguna mengetahui aplikasi mana yang benar-benar memicu panas.

### Goals & Success Metrics (KPI v1)

| Metrik (KPI) | Target v1 | Cara Ukur |
| :--- | :--- | :--- |
| **Cold start time** | ≤ 1.8 detik di HP kelas menengah (RAM 4 GB) | Macrobenchmark / Android Studio Profiler |
| **Keberhasilan scan Quick Clean** | 100% non-blocking (UI tetap ≥ 60 fps selama scan) | JankStats / Compose Frame Metrics |
| **Akurasi laporan ruang riil** | Selisih ruang kosong sebelum/sesudah sesuai delta sistem (`StatFs` / `MediaStore`) | Pengujian manual & unit test engine |
| **Ukuran APK rilis (R8 enabled)** | ≤ 15 MB | APK Analyzer |
| **Crash-free sessions** | ≥ 99.5% (internal beta testing minimal 3 OEM: MIUI/HyperOS, ColorOS, XOS/HiOS) | Local log / crash test matrix |
| **Keamanan data pengguna** | 0 kasus foto pribadi atau chat teks terhapus tanpa konfirmasi eksplisit | QA checklist & automated unit test filter |
| **Kepatuhan animasi & aksesibilitas** | 100% menghormati `ANIMATOR_DURATION_SCALE` (reduced motion) | Manual testing Developer Options |

---

## 2. Target User & Personas

| Persona | Profil & Peran | Pain Points | Konteks / Kapan Dipakai |
| :--- | :--- | :--- | :--- |
| **P1 — Gen-Z & Anak Muda (Utama)** | Usia 16–27 tahun, aktif di WhatsApp, Telegram, TikTok, dan game kasual. Pakai HP kelas *entry*–*midrange* (RAM 4–8 GB, storage 64–128 GB). | Storage sering penuh oleh stiker/video WA; benci aplikasi pembersih yang penuh iklan pop-up dan terlihat norak/kaku; khawatir privasi foto/chat bocor. | Saat muncul notifikasi memori penuh, sebelum download game/update besar, atau saat HP terasa hangat setelah scrolling/mabar. |
| **P2 — Pengguna Umum / Orang Tua (Sekunder)** | Usia 30–55+ tahun, kurang paham istilah teknis seperti *cache*, *APK*, atau *background process*. | Takut salah pencet dan menghapus foto keluarga atau chat penting; bingung dengan menu Pengaturan Android yang berbelit. | Saat diminta keluarga membersihkan HP atau saat HP mulai lambat/penuh. Membutuhkan bahasa menenangkan (*"Tenang, foto & chat aman kok"*). |
| **P3 — Power-User / Tech Enthusiast (Sekunder - Shizuku)** | Pengguna Android yang sudah mengenal Shizuku / Wireless Debugging. | Bosan klik "Hapus Cache" satu per satu di menu *App Info*; ingin pembersihan cache nyata tanpa harus root HP. | Pembersihan rutin mingguan dengan toggle Shizuku aktif untuk menjalankan `pm trim-caches` dan `force-stop` otomatis. |

---

## 3. User Stories & Acceptance Criteria

* **`US-01` — Quick Clean:** *Sebagai pengguna, saya ingin memindai dan membersihkan file sampah aman (cache, temp, APK bekas, thumbnail) dalam satu ketukan supaya ruang penyimpanan langsung lega tanpa takut kehilangan foto/chat.*

  * **Given** pengguna berada di layar Home/Dashboard dan belum memindai hari ini
  * **When** pengguna menekan tombol utama **"Gas Sikat!"**
  * **Then** sistem menampilkan status *"Sabar yaa, lagi ngorek-ngorek sisa masa lalu (cache)..."*, menghitung ukuran sampah riil di thread latar, menampilkan ringkasan *"Waduh, ketemu X GB beban hidup HP nih."*, lalu setelah konfirmasi membersihkan file yang dipilih dan menampilkan *"Plong! X GB berhasil diusir ✨"* beserta delta ruang kosong asli.

* **`US-02` — Deep Clean:** *Sebagai pengguna, saya ingin melihat daftar file berukuran besar, folder kosong, dan sisa folder aplikasi yang sudah dihapus supaya saya bisa memilih mana yang ingin dibuang secara manual.*

  * **Given** pemindaian Deep Clean selesai dijalankan
  * **When** pengguna memfilter kategori (File Besar / Folder Kosong / Residual)
  * **Then** daftar tersortir mulus dengan animasi *layout shift* halus, item dapat dicentang per file atau per kategori, dan tombol hapus permanen wajib menggunakan *hold-to-confirm* (`1.2s`) agar tidak terhapus tidak sengaja.

* **`US-03` — Social Media Junk Cleaner (WhatsApp & Telegram):** *Sebagai pengguna di Indonesia, saya ingin memisahkan media sampah dari WhatsApp dan Telegram (video besar, stiker, voice note, media sent/forward) supaya saya bisa menghapus file berat tanpa menghapus isi chat.*

  * **Given** pengguna memberikan izin akses folder `Android/media/...` (via SAF) atau `MediaStore`
  * **When** pengguna membuka menu **Pembersih Sosmed**
  * **Then** sistem mengelompokkan file WA & Telegram berdasarkan jenis dan ukuran, menampilkan preview thumbnail yang aman, serta menampilkan pesan penenang bahwa **database chat tidak pernah disentuh**.

* **`US-04` — Pendingin HP (Thermal Monitor):** *Sebagai pengguna, saya ingin memantau suhu baterai/CPU secara real-time dan mengetahui aplikasi latar belakang yang boros supaya HP tidak cepat panas.*

  * **Given** pengguna membuka tab **Pendingin**
  * **When** suhu baterai terbaca (mis. `≥ 40°C` = hangat, `≥ 42°C` = panas)
  * **Then** aplikasi menampilkan angka suhu *tabular-nums*, status kondisi HP, daftar aplikasi latar belakang (jika izin `UsageStats` diberikan), dan tombol *force-stop* (otomatis via Shizuku atau mengarahkan ke halaman *App Info* pada Mode Standar).

* **`US-05` — Toggle Shizuku Opsional:** *Sebagai power-user, saya ingin mengaktifkan mode Shizuku agar Plong bisa menjalankan pembersihan cache aplikasi lain dan force-stop otomatis tanpa root.*

  * **Given** pengguna masuk ke **Pengaturan** dan mengaktifkan toggle **Mode Shizuku**
  * **When** layanan Shizuku terdeteksi aktif dan pengguna menyetujui izin Binder
  * **Then** toggle menyala dengan animasi *squash-and-stretch*, status engine beralih dari `Standard` ke `Shizuku`, dan aksi Quick Clean & Pendingin langsung memakai jalur `pm trim-caches` / `am force-stop`. Jika Shizuku belum terpasang/mati, sistem menampilkan dialog panduan ringkas tanpa crash.

* **`US-06` — Riwayat & Whitelist Lokal:** *Sebagai pengguna, saya ingin melihat riwayat pembersihan sebelumnya dan mengecualikan folder/aplikasi tertentu supaya file penting tidak pernah ikut terhapus.*

  * **Given** pengguna menambahkan sebuah folder atau package aplikasi ke **Whitelist**
  * **When** pemindaian berikutnya berjalan
  * **Then** seluruh item di dalam whitelist otomatis dilewati dan riwayat pembersihan tersimpan lokal di Room Database.

---

## 4. Scope (v1)

### In Scope (v1 — Wajib Dikerjakan)

* **Quick Clean:** Pemindaian & pembersihan file sementara (`.tmp`, `.log`, cache thumbnail), APK bekas instalasi (`.apk` di Download/folder umum), dan cache aplikasi via `App Info` (Mode Standar) atau `pm trim-caches` (Mode Shizuku).
* **Deep Clean:** Pemindai file berukuran besar (`> 50 MB` / kustom), folder kosong, dan *corpse/residual finder* dasar di area shared storage yang diizinkan.
* **Social Media Junk Cleaner:** Pemindai & pengelompokan media **WhatsApp** (Business & reguler) dan **Telegram** (gambar, video, audio/voice note, dokumen, sent/forward) via SAF / `MediaStore`.
* **Pendingin HP (Thermal Monitor):** Pembacaan suhu baterai real-time (`BatteryManager`), estimasi beban/status termal, deteksi aplikasi boros berbasis `UsageStatsManager`, dan tombol *force-stop* (redirect `App Info` atau otomatis via Shizuku).
* **Mode Privilege v1:** **Mode Standar** (default, ramah Play Store) + **Toggle Shizuku** opsional.
* **Pengaturan Lokal:** Whitelist folder/paket aplikasi, riwayat pembersihan (Room), panduan khusus *background restriction* untuk Xiaomi (HyperOS/MIUI), Infinix/Tecno (XOS/HiOS), dan Oppo/Realme (ColorOS).
* **UI & Motion System v1:** Tema terang *frosted/pearl liquid glass* (utama) + mengikuti *Dark Mode* sistem otomatis, Bento Grid, Copywriting santai & menenangkan, serta paket animasi *spring physics* ringan.

### Out of Scope (v1 — Ditunda ke v2+)

* Detektor Foto Kembar & Buram (`dHash`/`pHash` & Laplacian variance).
* App Freeze / Hibernasi aplikasi otomatis (`pm disable-user`).
* Storage Visualizer (*Treemap* interaktif).
* Jadwal pemindaian otomatis & notifikasi pintar latar belakang (untuk v1 cukup kesiapan struktur WorkManager tanpa aktif paksa).
* *Wireless Debugging / on-device ADB* mandiri (tanpa aplikasi Shizuku) & dukungan **Root** (`libsu`).
* Toggle **pemilih tema manual (Terang / Gelap / Sistem)** dengan transisi *liquid ink wipe* — v1 otomatis mengikuti sistem.
* **Dilarang Permanen (v1, v2/Phase 4, dan seterusnya — tidak akan pernah dibuat):** iklan dalam bentuk apa pun (*no ads SDK*), sistem berbayar/prabayar/langganan/donasi/fitur Pro terkunci, sistem login/akun/registrasi, sinkronisasi cloud, izin `INTERNET`, maupun pelacak/telemetry.

---

## 5. Functional Requirements (FR)

| Kode | Fitur / Modul | Kebutuhan Spesifik (Testable) | Prioritas |
| :--- | :--- | :--- | :--- |
| `FR-01` | Dashboard / Quick Clean | Menampilkan ringkasan kapasitas storage (`total`, `terpakai`, `tersedia`) dengan *rolling numbers* dan `tabular-nums`, status suhu singkat, serta 1 tombol utama solid pill **"Gas Sikat!"**. | `P0` |
| `FR-02` | Dashboard / Quick Clean | Menjalankan pemindaian cache, `.tmp`, `.log`, thumbnail, dan `.apk` bekas di `Dispatchers.IO` tanpa memblokir UI thread. | `P0` |
| `FR-03` | Dashboard / Quick Clean | Saat scan berjalan, menampilkan **Dynamic Status Pill** + teks *"Sabar yaa, lagi ngorek-ngorek sisa masa lalu (cache)..."* dan memungkinkan pembatalan (*cancel*) kapan saja. | `P0` |
| `FR-04` | Dashboard / Quick Clean | Setelah selesai scan, menampilkan total sampah riil (*"Waduh, ketemu X GB beban hidup HP nih."*) dan memicu pembersihan saat user menekan tombol konfirmasi disertai kalimat penenang *"Tenang, foto & chat aman kok"*. | `P0` |
| `FR-05` | Quick Clean — Privilege Switch | Otomatis memakai `StandardEngine` secara default (`MediaStore`, SAF, redirect ke `ACTION_APPLICATION_DETAILS_SETTINGS`). Jika toggle Shizuku aktif dan tersedia, memakai `ShizukuEngine` untuk `pm trim-caches`. | `P0` |
| `FR-06` | Deep Clean | Memindai file berukuran besar dengan filter ambang (`> 50 MB`, `> 100 MB`, `> 500 MB`), folder kosong, dan folder sisa di shared storage yang sudah diizinkan. | `P0` |
| `FR-07` | Deep Clean | Menyediakan tombol hapus permanen berbasis **Hold-to-Confirm (`1.2s`)** dengan animasi *progress fill* yang surut balik (*drain back*) jika jari dilepas sebelum penuh. | `P0` |
| `FR-08` | Deep Clean | Menyediakan *multi-select*, *select all*, filter kategori independen, dan pengurutan (Ukuran Terbesar, Terbaru, Terlama) dengan animasi *layout shift*. | `P1` |
| `FR-09` | Social Media Cleaner | Mendeteksi & meminta izin SAF ke direktori WhatsApp (`Android/media/com.whatsapp/WhatsApp/Media`) dan Telegram jika pada Android 11+ (API 30+). | `P0` |
| `FR-10` | Social Media Cleaner | Mengelompokkan file media WA/Telegram ke kategori: Video, Gambar, Voice Note/Audio, Dokumen, Stiker/GIF, dan Folder `Sent`. | `P0` |
| `FR-11` | Social Media Cleaner | Wajib mengecualikan file database chat (`msgstore*.db*`, folder `Databases`, `Backups`) secara *hardcoded* agar tidak pernah bisa dipilih atau dihapus. | `P0` |
| `FR-12` | Social Media Cleaner | Menyediakan preview cepat (bottom sheet thumbnail/info file) sebelum user memutuskan hapus. | `P1` |
| `FR-13` | Pendingin HP | Membaca suhu baterai real-time via `BatteryManager.EXTRA_TEMPERATURE`, memetakan status: Normal (`< 38°C`), Hangat (`38–41°C`), Panas (`≥ 42°C`). | `P0` |
| `FR-14` | Pendingin HP | Menampilkan daftar aplikasi yang aktif/baru digunakan (via `UsageStatsManager`). Jika izin belum diberikan, tampilkan kartu edukasi + tombol satu tap ke Pengaturan *Usage Access*. | `P0` |
| `FR-15` | Pendingin HP | Aksi **"Dinginkan / Force Stop"**: menjalankan `am force-stop` via Shizuku bila aktif, atau membuka layar `App Info` sistem satu per satu dengan panduan ringkas pada Mode Standar. | `P0` |
| `FR-16` | Shizuku Integration | Toggle opsional di Pengaturan: cek apakah Shizuku terpasang → cek status *running* → minta izin Binder → tampilkan badge status aktif/nonaktif. | `P1` |
| `FR-17` | OEM Helper | Mendeteksi merek perangkat (`Build.MANUFACTURER` untuk Xiaomi/Redmi/POCO, Infinix/Tecno, Oppo/Realme) dan menampilkan kartu tips khusus cara mengizinkan *Usage Access* / menghindari *background kill* pada ROM tersebut. | `P1` |
| `FR-18` | Whitelist & Riwayat | Menyimpan daftar folder/package whitelist di `DataStore` dan riwayat pembersihan (`timestamp`, `bytesFreed`, `category`, `engineUsed`) di `Room`. | `P1` |
| `FR-19` | Empty, Loading & Error States | Seluruh layar wajib memiliki *skeleton shimmer handoff* (tanpa layout shift), *empty state* animatif saat tidak ada sampah (*"Bersih banget, HP kamu lagi enteng ✨"*), serta penanganan error izin ditolak dengan *horizontal micro-shake* (`±6dp`, `300ms`) dan tombol coba lagi/buka pengaturan. | `P0` |
| `FR-20` | Edge Cases | Menangani file yang sudah dihapus aplikasi lain saat proses pembersihan berlangsung (lewati tanpa crash, laporkan delta riil), menangani ruang kosong yang tidak berubah karena sistem OEM, serta membatalkan scan dengan bersih saat user menutup layar/tekan *Back*. | `P0` |
| `FR-21` | Validasi Input | Ambang ukuran file besar dan filter pencarian di Deep Clean / Sosmed memvalidasi input kosong/karakter aneh dan memakai pencarian tahan-typo sederhana (*case-insensitive substring* + *debounce* `300ms`). | `P2` |
| `FR-22` | Micro-Celebration & Undo | Menampilkan animasi *checkmark draw* + partikel halus (`360ms`) setelah pembersihan selesai, dan *snackbar Undo* pada aksi yang bisa dibatalkan (seperti hapus whitelist atau pemindahan sementara ke Trash internal jika diaktifkan). | `P2` |
| `FR-23` | Onboarding & Pusat Izin (Wave 2.1) | Menyediakan alur `onboarding` 3 langkah ringkas (filosofi offline/anti-hapus-chat, Mode Standar vs Shizuku, ringkasan izin dasar + tombol Lewati/Mulai) yang tampil hanya saat `hasCompletedOnboarding == false`, serta layar `settings/permissions` (Pusat Izin) yang menyegarkan status real-time pada `ON_RESUME` untuk Izin Media (`MediaPermissionPolicy`), Akses Penggunaan (+ panduan *Restricted Settings* Android 13–15), SAF WA/Telegram, dan Shizuku. | `P1` |
| `FR-24` | Tema Manual & Transisi Halus (Wave 2.1) | Menyediakan pilihan tema manual `SYSTEM | LIGHT | DARK` di Pengaturan yang tersimpan di DataStore (`themeMode`, default `"SYSTEM"`), dengan transisi warna halus (~260ms) yang otomatis mati saat `ANIMATOR_DURATION_SCALE == 0f` atau `API < 31` / perangkat low-RAM. | `P1` |
| `FR-25` | Karantina Lokal & MediaStore Trash (Wave 2.1) | File lokal & dokumen SAF dapat dipindahkan ke Karantina Lokal (`filesDir/plong_quarantine/`) dengan validasi `DeletionSafetyGuard` & `WhitelistMatcher`, cek ruang kosong `StatFs` (`availableBytes > sizeBytes + 16 MB`), verifikasi ukuran salinan, rollback otomatis jika hapus asal gagal, `restore()` anti-bentrok nama `(1)/(2)`, auto-purge harian `WorkManager` 24 jam (anti-symlink/traversal), dan masa simpan `7 | 14 | 30` hari (default `7`). Media galeri publik pada Android 11+ (API 30+) memakai dialog resmi `MediaStore.createTrashRequest()` tanpa duplikasi ruang. Aksi hapus permanen & kosongkan karantina wajib `Hold-to-Confirm` (`1.2s`). | `P1` |
| `FR-26` | Storage Analyzer & Treemap (Wave 2.2) | Menghitung pemakaian ruang nyata per kategori (`MediaStore` Video, Foto, Audio, Dokumen/Unduhan, APK, plus sisa Sistem/Lainnya dari `StatFs`) yang divisualisasikan sebagai **Treemap Compose Canvas** interaktif di `deepclean/analyzer`, serta tab **Aplikasi** via `StorageStatsManager` (app/data/cache, cek *Usage Access*, tanpa `QUERY_ALL_PACKAGES` dengan catatan jujur cakupan aplikasi berikon peluncur). Menghormati `MediaPermissionPolicy` (catatan akses parsial Android 14–15). | `P1` |
| `FR-27` | Detektor Duplikat & Foto Buram Offline (Wave 2.2) | Pemindaian offline di `deepclean/duplicates` dengan 3 tab: **Duplikat** (3 tahap SHA-256: ukuran identik `> 1 KB` → partial `4 KB + 4 KB` → full streaming buffer `64 KB`), **Mirip** (thumbnail downsampled `9×8` grayscale `dHash` 64-bit, *Hamming distance* `<= 6`), dan **Buram** (*Laplacian variance* konservatif max `256px`). Menampilkan progres bertahap `X/Y foto` + tombol Batal, label jujur *"Saran deteksi otomatis — cek dulu sebelum dihapus"*, pemilihan otomatis cerdas (sisakan minimal 1 file asli per grup), preview perbandingan downsampled, serta integrasi penuh ke Karantina / `MediaStore.createTrashRequest()` (API 30+) & `Hold-to-Confirm` (`1.2s`). | `P1` |
| `FR-28` | Filter Screenshot Lama, Video Besar & Kompresi Foto Offline (Wave 2.2) | Chip filter cepat di Deep Clean (`Screenshot > 30 Hari`, `Screenshot > 90 Hari`, dan `Video Besar`) berbasis `MediaStore` yang tetap menghormati `MediaPermissionPolicy` & `WhitelistMatcher`. Fitur kompresi foto offline di `deepclean/compress` mendukung JPEG/PNG/WebP (`> 1 MB`) dengan 3 preset jujur (**Ringan** `q=85/2560px`, **Seimbang** `q=75/1920px`, **Hemat Maksimal** `q=62/1440px`), menjaga orientasi EXIF, membuang bitmap antara seketika (`recycle()`), menampilkan ukuran sebelum vs sesudah (`tabular-nums`), menolak simpan otomatis bila hasil `>=` asli, serta default *non-destructive* (simpan salinan baru `*_plong.webp`/`.jpg` di `Pictures/Plong Compressed`; memindahkan foto asli ke Sampah Sistem API 30+ selalu opsional eksplisit). | `P1` |

---

## 6. Non-Functional Requirements (NFR)

| Kode | Kategori | Spesifikasi Target |
| :--- | :--- | :--- |
| `NFR-01` | **Performa Scan** | Pemindaian awal Quick Clean di storage 128 GB (hingga 20.000 metadata file) selesai ≤ 8 detik di thread IO tanpa ANR (`Application Not Responding`). |
| `NFR-02` | **Frame Rate & Motion** | Seluruh animasi Compose (*spring*, *stagger*, *rolling numbers*, *morph*) menjaga stabilitas 60 fps di HP RAM 4 GB; efek blur *Liquid Glass* dibatasi/fallback ke semi-transparan halus pada Android < 12 (API < 31) yang tidak mendukung `RenderEffect` agar tidak lag. |
| `NFR-03` | **Memori & Ukuran APK** | Penggunaan RAM puncak saat idle ≤ 80 MB, saat scanning ≤ 160 MB (selalu *downsample* thumbnail). Ukuran APK rilis setelah R8 shrinking ≤ 15 MB. |
| `NFR-04` | **Privasi & Keamanan** | 100% offline permanen (v1, v2, dan seterusnya): **tidak pernah mendeklarasikan** izin `android.permission.INTERNET` di `AndroidManifest.xml`. Tidak ada login/akun, analitik, pelacak/telemetry, sistem berbayar/Pro, atau iklan pihak ketiga. |
| `NFR-05` | **Kepatuhan Google Play** | Tidak memakai `MANAGE_EXTERNAL_STORAGE` di v1 (cukup `MediaStore` + SAF), tidak mengklaim "antivirus" atau "RAM booster", serta tidak meminta `AccessibilityService`. |
| `NFR-06` | **Reliabilitas & OEM** | Aman dari *crash* pada Android 8.0–15 termasuk ROM ketat (HyperOS/MIUI, XOS/HiOS, ColorOS) saat izin dicabut tiba-tiba dari sistem. |
| `NFR-07` | **Aksesibilitas & Reduced Motion** | Rasio kontras teks ≥ 4.5:1 di atas permukaan kaca; semua tombol ikon memiliki `contentDescription` dan label teks; jika *Animator duration scale* sistem diset `0` (*reduced motion*), animasi besar otomatis berubah menjadi *cross-fade* halus. |
| `NFR-08` | **Doherty Threshold** | Setiap tap/aksi navigasi memberi respons visual dalam `< 400ms` (pakai *tactile press* `scale 0.96f` + *optimistic UI*). |

---

## 7. Tech Stack, Integrations & Security/Permissions

### Tech Stack Utama

| Layer | Teknologi / Pustaka | Alasan Pemilihan |
| :--- | :--- | :--- |
| **Bahasa & Platform** | Kotlin Native | Akses langsung ke API sistem Android, ukuran APK kecil, hemat RAM |
| **UI Framework** | Jetpack Compose + Material 3 | Mendukung *Dynamic Color*, *Bento Grid*, *Canvas* custom, dan animasi *spring* bawaan |
| **Arsitektur** | MVVM + Clean Architecture ringan (Multi-Modul) | Memisahkan *engine privilege* dan *scanner* dari layer UI |
| **State Management** | `StateFlow` / `SharedFlow` + `ViewModel` (`@Immutable` UI state) | Reaktif, aman dari *recomposition* berlebih |
| **Database Lokal** | Room Database | Menyimpan riwayat pembersihan (`CleanupHistory`) dengan index & query selektif |
| **Preferensi Lokal** | Preferences / Proto DataStore | Menyimpan toggle Shizuku, whitelist, dan preferensi ambang file |
| **Dependency Injection** | Hilt | Standar matang, memudahkan *swap* `StandardEngine` vs `ShizukuEngine` |
| **Concurrency** | Kotlin Coroutines (`Dispatchers.IO`, `Flow`) + WorkManager | Scan non-blocking & kesiapan jadwal otomatis di v2 |
| **Thumbnail Loading** | Coil (Compose) dengan memory/disk cache terukur | *Downsampling* aman agar RAM tidak melonjak saat preview media WA/Telegram |
| **Build Optimization** | R8 (shrinking & obfuscation) + Baseline Profile (opsional) | Memenuhi batas optimasi DEX dan menjaga ukuran APK kecil |

### Konvensi Struktur Modul Folder

```text
plong-android/
├── app/                      # Entry point, MainActivity, NavHost, Hilt root
├── core/
│   ├── designsystem/         # Theme Liquid Glass, warna pastel mint-putih, typography, komponen motion
│   ├── common/               # Formatter ukuran byte, OEM detector, StatFs utils
│   ├── database/             # Room DB, DAO, Entity riwayat pembersihan
│   └── datastore/            # DataStore untuk whitelist & pengaturan
├── engine/
│   ├── privilege/            # Interface PrivilegeEngine + StandardEngine + ShizukuEngine
│   ├── scanner/              # QuickCleanScanner, DeepCleanScanner, SocialMediaScanner
│   └── thermal/              # BatteryThermalMonitor, UsageStatsTracker
└── feature/
    ├── dashboard/            # Layar Home Bento Grid + Quick Clean
    ├── deepclean/            # Layar Deep Clean (File besar, kosong, residual)
    ├── sosmed/               # Layar Pembersih WhatsApp & Telegram
    ├── cooler/               # Layar Pendingin HP
    └── settings/             # Layar Pengaturan, Shizuku toggle, Whitelist, Riwayat, Tips OEM
```

### Integrasi Eksternal & Konfigurasi

* **Layanan Eksternal / Cloud / Env Vars:** Tidak ada (0 API key, 0 env vars backend, 0 SDK iklan/analitik).
* **Library Eksternal Khusus:**
  * `dev.rikka.shizuku:api` & `dev.rikka.shizuku:provider` (opsional saat pengguna mengaktifkan Mode Shizuku).

### Matriks Izin Sistem (Pengganti RBAC — Single User, 2 Privilege Mode)

| Izin / Akses | Mode Standar (Default) | Mode Shizuku (Opsional) | Kegunaan & Cara Meminta |
| :--- | :---: | :---: | :--- |
| `MediaStore` / `READ_MEDIA_*` | ✅ Ya | ✅ Ya | Memindai file media, APK bekas, thumbnail bersama |
| Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) | ✅ Ya | ✅ Ya | Akses terarah ke folder `Android/media/com.whatsapp` & Telegram |
| `PACKAGE_USAGE_STATS` (Special Access) | Opsional | Opsional | Mendeteksi aplikasi aktif/boros pada fitur Pendingin HP |
| `Shizuku Binder Permission` | ❌ Tidak | ✅ Ya | Menjalankan `pm trim-caches` dan `am force-stop` otomatis |
| `INTERNET` | ❌ Tidak ada | ❌ Tidak ada | Aplikasi 100% offline permanen (v1, v2, dan seterusnya) |
| `MANAGE_EXTERNAL_STORAGE` | ❌ Tidak ada | ❌ Tidak ada | Dihindari demi kepatuhan Play Store |

---

## 8. Core Architecture

### Page / Screen Structure

```text
/ (Bottom Navigation — Glass Bar, tetap 4 tab inti)
├── /onboarding         # Onboarding 3 langkah ringkas (hanya saat hasCompletedOnboarding == false)
├── /dashboard          # Beranda Bento Grid, status storage, suhu ringkas, Quick Clean ("Gas Sikat!")
├── /sosmed             # Pembersih Media WhatsApp & Telegram (filter jenis, folder Sent, & opsi Karantina)
├── /deepclean          # Pembersihan Mendalam (File Besar, Folder Kosong, Residual, Quick Filters, & opsi Karantina)
│   ├── /deepclean/analyzer   # Storage Analyzer & Treemap Canvas + tab Aplikasi (StorageStatsManager)
│   ├── /deepclean/duplicates # Detektor Duplikat (SHA-256), Foto Mirip (dHash), & Buram (Laplacian)
│   └── /deepclean/compress   # Kompresi Foto Offline non-destructive (Ringan / Seimbang / Hemat Maksimal)
├── /cooler             # Pendingin HP (Thermal Monitor & daftar aplikasi boros)
└── /settings           # Pengaturan (tema manual, pintasan izin/karantina, Shizuku, whitelist, riwayat, OEM)
    ├── /settings/shizuku     # Panduan & toggle Mode Shizuku
    ├── /settings/permissions # Pusat Izin real-time (auto-refresh ON_RESUME)
    ├── /settings/trash       # Karantina Lokal / Sampah Sementara (7/14/30 hari, Pulihkan, Hold-to-Confirm)
    ├── /settings/whitelist   # Kelola daftar folder/aplikasi yang dilindungi
    ├── /settings/history     # Riwayat pembersihan (dari Room)
    └── /settings/oem-tips    # Panduan khusus HyperOS/MIUI, XOS/HiOS, ColorOS
```

### Page / Screen Details

| Route/Screen | Feature | Description (Komponen UI Utama & Aksi) |
| :--- | :--- | :--- |
| `/dashboard` | Quick Clean & Ringkasan | Latar aurora pastel mint-putih + kartu *Bento Grid* kaca (*1px specular highlight*): (1) Kartu Hero Storage (ring progres, *rolling numbers* GB bebas/terpakai), (2) Kartu mini Suhu HP, (3) Kartu pintasan WA/Telegram, (4) Kartu status Engine (Standar/Shizuku). Sticky bottom/primary pill CTA **"Gas Sikat!"**. Saat scan berjalan muncul **Dynamic Status Pill** di bagian atas layar. |
| `/sosmed` | Social Media Cleaner | Header status izin SAF (WhatsApp/Telegram) + *sliding segmented tab* (`WhatsApp` / `Telegram`), chip filter kategori (`Video`, `Gambar`, `Voice Note`, `Dokumen`, `Sent`), daftar item dengan *stagger `40ms`*, checkbox *multi-select*, preview thumbnail bottom sheet, label penenang *"Chat & database aman"*, dan sticky bottom bar **Hold-to-Confirm** hapus. |
| `/deepclean` | Deep Clean | Tab filter independen (`File Besar`, `Folder Kosong`, `Residual`), search bar *expandable* (`debounce 300ms`), chip ambang ukuran (`>50MB`, `>100MB`, `>500MB`), sorting (`Terbesar`, `Terbaru`, `Terlama`) dengan *layout animation*, dan sticky action bar **Hold-to-Confirm (`1.2s`)**. |
| `/cooler` | Thermal Monitor | Angka suhu besar (`tabular-nums`), badge status termal (*Normal / Hangat / Panas*), grafik tren suhu ringkas sesi ini, daftar aplikasi boros (dengan *skeleton shimmer* saat memuat `UsageStats`), serta tombol aksi *Force Stop* per aplikasi atau semua sekaligus. |
| `/settings` | Pengaturan & Power Toggle | Toggle **Mode Shizuku** (*squash-and-stretch knob*), tautan ke Whitelist, Riwayat Pembersihan, dan kartu otomatis **Tips HP Kamu** (terdeteksi merek Xiaomi/Infinix/Oppo/dll). Menampilkan info *"100% Offline • Tanpa Iklan • v1.0"*. |
| `/settings/whitelist` | Whitelist | Daftar folder/package yang dikecualikan dari scan, tombol tambah dari pemilih folder/daftar app, dan *swipe/delete collapse* + *snackbar Undo*. |
| `/settings/history` | Riwayat | Daftar kronologis pembersihan dari Room Database (tanggal, total ruang lega, kategori, mode engine yang dipakai) + *empty state* animatif bila belum ada riwayat. |

### Interaction, Motion & State Rules

Referensi desain gerak diadaptasi dari playbook UI/UX ke API native Jetpack Compose:

1. **Bahasa Gerak & Fisika (Global):**
   * Semua transisi memakai **spring physics** yang *interruptible* (dapat dibalik langsung jika user men-tap ulang di tengah animasi).
   * **Exit lebih cepat daripada Enter:** bottom sheet/dialog masuk `~250ms`, keluar `~150ms`.
   * **Reduced Motion:** Wajib membaca `Settings.Global.ANIMATOR_DURATION_SCALE`; jika `0f`, ganti semua animasi *scale/slide* besar dengan *fade* halus.
2. **Komponen & Micro-Interactions Inti:**
   * **Tactile Press:** Semua tombol & kartu interaktif memakai `scale 0.96f` saat ditekan lalu *spring back* ke `1.00f`.
   * **Morph Primary Button:** Satu elemen tombol pill **"Gas Sikat!"** bermorph mulus: tombol solid → pill progress **"Lagi nyapu..."** → *checkmark draw* + burst partikel halus (`360ms`) → **"Mantap, Kelar!"**.
   * **Rolling Numbers (Odometer):** Angka kapasitas GB, ukuran sampah, dan suhu bergerak vertikal per digit memakai `fontFeatureSettings = "tnum"` (`tabular-nums`) agar lebar teks tidak goyang.
   * **Bottom Navigation (Glass Bar):** Maksimal 4 tab berlabel jelas (sesuai *Icon Needs Labels* & *Hick's Law*), menggunakan latar kaca semi-transparan dengan indikator pil/titik aktif yang meluncur mulus (*elastic stretch*).
   * **Hold-to-Confirm (`1.2s`):** Wajib pada tombol hapus permanen di Deep Clean & Sosmed. Bar merah/aksen mengisi selama ditahan; jika dilepas sebelum `1.2s`, bar langsung surut balik (*drain back*).
   * **Shared Element & Origin-Aware:** Kartu kategori di `/dashboard` tumbuh mulus menuju layar detail (`/sosmed`, `/deepclean`, `/cooler`); menu *sort/filter* tumbuh dari titik tombol pemicunya.
   * **Stagger & Layout Animation:** Item list masuk dengan *stagger `40ms`*; perubahan filter/sort memakai `animateItem()` agar baris meluncur rapi tanpa melompat.
   * **Skeleton Handoff & Empty State:** Saat memuat data pakai *shimmer skeleton* berdimensi sama persis (*no layout shift*); saat item terakhir hilang, baris menyusut (`200ms`) lalu *empty state* naik masuk (`220ms`).
   * **Error Shake:** Jika izin ditolak atau Shizuku gagal terhubung, kartu/toggle bergetar horizontal cepat (`±6dp`, `300ms`).
   * **Elastic Overscroll & Pull-to-Refresh:** Daftar pada Dashboard, Deep Clean, dan Sosmed mendukung *pull-to-refresh* untuk scan ulang dan efek *overscroll* natural.
3. **Aturan State & UX Laws:**
   * **Satu Primary Button Solid per Layar:** Aksi sekunder selalu berbentuk *outline* atau *text button*.
   * **Filter & Scroll Independen:** State filter/sort di `/deepclean` dan `/sosmed` disimpan di `ViewModel` masing-masing dan tidak saling mereset saat pindah tab.
   * **Hardcoded Safety Rule:** Path database WhatsApp/Telegram (`Databases`, `Backups`, `msgstore`) tidak pernah dikirim ke UI state pembersihan.

### Data Model (Local Pseudo-Schema — Room & DataStore)

**Room Database (`plong_db`)**

*Entity: `cleanup_history`*

* `id`: `Long` (Primary Key, auto-generate)
* `category`: `Enum` (`QUICK_CLEAN`, `DEEP_CLEAN`, `WHATSAPP`, `TELEGRAM`, `THERMAL_STOP`)
* `engineUsed`: `Enum` (`STANDARD`, `SHIZUKU`)
* `itemsAffected`: `Int` (jumlah file/aplikasi yang dibersihkan atau dihentikan)
* `bytesFreed`: `Long` (selisih ruang riil dalam byte)
* `status`: `Enum` (`SUCCESS`, `PARTIAL`, `CANCELLED`, `FAILED`)
* `note`: `String?` (ringkasan singkat tanpa menyimpan nama file pribadi)
* `createdAt`: `Long` (epoch millis, **indexed**)
* `updatedAt`: `Long` (epoch millis)

*Entity: `thermal_samples` (opsional lokal, rolling 24 jam)*

* `id`: `Long` (Primary Key, auto-generate)
* `temperatureC`: `Float`
* `batteryPercent`: `Int`
* `isCharging`: `Boolean`
* `recordedAt`: `Long` (epoch millis, **indexed**)

*Entity: `quarantine_items` (Room v2 — `MIGRATION_1_2` eksplisit, tanpa `fallbackToDestructiveMigration()`)*

* `id`: `Long` (Primary Key, auto-generate)
* `quarantinedFileName`: `String` (UUID relatif di dalam `filesDir/plong_quarantine/`)
* `originalDisplayName`: `String`
* `originalPathOrUri`: `String`
* `originalParentUri`: `String?`
* `sourceType`: `Enum` (`LOCAL_FILE`, `SAF_DOCUMENT`)
* `sizeBytes`: `Long`
* `mimeType`: `String?`
* `quarantinedAt`: `Long` (epoch millis, **indexed**)
* `expiresAt`: `Long` (epoch millis, **indexed**)

**DataStore (`plong_prefs`)**

* `isShizukuEnabled`: `Boolean` (default: `false`)
* `largeFileThresholdMb`: `Int` (default: `50`, opsi: `50 | 100 | 250 | 500`)
* `whitelistUris`: `Set<String>` (URI SAF/folder yang dilindungi)
* `whitelistPackages`: `Set<String>` (package name aplikasi yang dilindungi dari *force-stop*/clean)
* `waSafTreeUri`: `String?` (URI persisten untuk folder WhatsApp)
* `tgSafTreeUri`: `String?` (URI persisten untuk folder Telegram)
* `hasSeenOemTips`: `Boolean` (default: `false`)
* `hasCompletedOnboarding`: `Boolean` (default: `false`, Wave 2.1)
* `themeMode`: `String` (default: `"SYSTEM"`, opsi: `"SYSTEM" | "LIGHT" | "DARK"`, Wave 2.1)
* `trashRetentionDays`: `Int` (default: `7`, opsi: `7 | 14 | 30`, Wave 2.1)
* `updatedAt`: `Long`

*(Catatan: Tidak ada kontrak REST API/endpoint karena seluruh data 100% lokal di perangkat).*

---

## 9. Feature Roadmap & Dependencies Flow

| \# | Feature | Priority | Dependency |
| :--- | :--- | :--- | :--- |
| 0.1 | Setup project multi-modul Kotlin + Compose + Hilt + R8 | `P0` | — |
| 0.2 | `:core:designsystem` (Liquid Glass theme, aurora mint-putih, Dark Mode sistem, motion tokens) | `P0` | 0.1 |
| 0.3 | `:core:database` (Room) & `:core:datastore` (DataStore) | `P0` | 0.1 |
| 0.4 | `:core:common` (Byte formatter, `StatFs` helper, OEM detector, Reduced Motion helper) | `P0` | 0.1 |
| 1.1 | `:engine:privilege` — `StandardEngine` (`MediaStore`, SAF, `App Info` intent) | `P0` | 0.4 |
| 1.2 | `:engine:scanner` — `QuickCleanScanner` (temp, log, thumbnail, APK bekas) | `P0` | 0.3, 1.1 |
| 1.3 | `:feature:dashboard` — Bento Grid, storage card, Quick Clean morph CTA, Dynamic Status Pill | `P0` | 0.2, 1.2 |
| 1.4 | `:engine:scanner` — `SocialMediaScanner` (WA & Telegram + hardcoded safety filter) | `P0` | 0.3, 1.1 |
| 1.5 | `:feature:sosmed` — Tab WA/TG, filter kategori, preview sheet, Hold-to-Confirm | `P0` | 0.2, 1.4 |
| 1.6 | `:engine:scanner` — `DeepCleanScanner` (file besar, folder kosong, residual dasar) | `P0` | 0.3, 1.1 |
| 1.7 | `:feature:deepclean` — Filter/sort, expandable search, Hold-to-Confirm | `P0` | 0.2, 1.6 |
| 1.8 | `:engine:thermal` — `BatteryThermalMonitor` & `UsageStatsTracker` | `P0` | 0.4 |
| 1.9 | `:feature:cooler` — Monitor suhu, status aplikasi boros, aksi Force Stop | `P0` | 0.2, 1.1, 1.8 |
| 2.1 | `:engine:privilege` — `ShizukuEngine` (`pm trim-caches`, `am force-stop`) | `P1` | 1.1 |
| 2.2 | `:feature:settings` — Toggle Shizuku, Whitelist, Riwayat, Tips OEM | `P1` | 0.2, 0.3, 0.4, 2.1 |
| 3.1 | Polish Motion (shared element, checkmark draw, partikel `360ms`, error shake, skeleton handoff) | `P2` | 1.3, 1.5, 1.7, 1.9 |
| 3.2 | Fallback Liquid Glass ringan untuk API 26–30 & uji performa HP RAM 4 GB (MIUI/ColorOS/XOS) | `P2` | 3.1 |
| 4.1 | Future v2 — Tema manual Terang/Gelap (*liquid ink wipe*), Foto Kembar/Buram (`dHash`), App Freeze, Treemap, Wireless ADB/Root, Jadwal otomatis | `TBD` | v1 rilis stabil |

### Dependencies Flow

```text
Phase 0 – Foundation
├── 0.1 Project & Multi-Module Setup
│   ├── 0.2 :core:designsystem (Liquid Glass + Motion Tokens)
│   ├── 0.3 :core:database & :core:datastore
│   └── 0.4 :core:common (StatFs, OEM Detector, Reduced Motion)

Phase 1 – Core Workflow (P0)
└── 1.1 :engine:privilege (StandardEngine)
    ├── 1.2 QuickCleanScanner      ──> 1.3 :feature:dashboard
    ├── 1.4 SocialMediaScanner     ──> 1.5 :feature:sosmed
    ├── 1.6 DeepCleanScanner       ──> 1.7 :feature:deepclean
    └── 1.8 :engine:thermal        ──> 1.9 :feature:cooler

Phase 2 – Secondary Features (P1)
└── 2.1 ShizukuEngine (opsional)   ──> 2.2 :feature:settings (Toggle, Whitelist, Riwayat, OEM Tips)

Phase 3 – Polish & Optimization (P2)
└── 3.1 High-Craft Motion Pass     ──> 3.2 API 26-30 Glass Fallback & Low-End OEM Profiling

Phase 4 – Future (v2 / TBD)
└── 4.1 Manual Dark/Light Toggle (Ink Wipe), dHash Photo Cleaner, App Freeze, Treemap, Wireless ADB, Root, Auto Schedule
```

---

## 10. Design Principles & Architecture Rules

1. **Zero-Gimmick Honesty:** Jangan pernah memalsukan progres, menampilkan angka sampah karangan, atau mengklaim "RAM booster / pendingin ajaib". Setiap angka byte dan suhu wajib berasal dari API sistem nyata.
2. **Safety by Hardcode:** Keamanan foto pribadi dan database chat (WhatsApp/Telegram) dijaga di layer *engine scanner* (bukan hanya disembunyikan di UI). Copywriting menenangkan selalu tampil di dekat tombol aksi destruktif.
3. **Liquid Glass yang Ramah HP Kentang:** Gunakan estetika *frosted/pearl glass* pastel mint-putih dengan tepi *specular highlight* `1px` dan `tabular-nums`, tetapi wajib menyediakan *fallback* semi-transparan ringan pada perangkat Android < 12 atau RAM kecil agar frame rate tetap 60 fps.
4. **Satu Antarmuka Engine (`Strategy Pattern`):** UI tidak boleh mengecek logika Shizuku/ADB/Root secara langsung. Seluruh aksi istimewa wajib melewati abstraksi `PrivilegeEngine` agar penambahan Wireless ADB/Root di v2 tidak merombak UI.
5. **Motion yang Punya Tujuan & Interruptible:** Animasi harus memperkuat umpan balik fisik (*tactile press*, *hold-to-confirm*, *rolling numbers*, *morph button*), bukan menghambat kecepatan kerja. Selalu hormati *reduced motion*.
6. **100% Gratis Selamanya, Offline & Zero Clutter:** Tidak ada izin `INTERNET`, tidak ada iklan (*no ads SDK*), tidak ada sistem berbayar/prabayar/langganan/fitur Pro yang dikunci, tidak ada login/akun/registrasi, dan tidak ada pelacak/telemetry (berlaku permanen di v1, v2, dan seterusnya). Maksimal 4 tab di *Glass Bar* berlabel jelas, dan hanya 1 tombol aksi solid per layar.

---

## 11. AI Execution Guardrails & Definition of Done

### Aturan Wajib untuk AI Coding Agent

1. **Kerjakan satu fase dalam satu waktu** sesuai urutan di Bagian 9. Jangan melompat ke Phase 2 sebelum Phase 1 selesai dan lolos build.
2. **Jangan mengubah schema Room/DataStore, daftar route, izin `AndroidManifest`, atau menambah fitur di luar Scope aktif** tanpa persetujuan eksplisit pemilik proyek.
3. **Larangan permanen (v1, v2, dan seterusnya):** dilarang menambahkan izin `INTERNET`, `MANAGE_EXTERNAL_STORAGE` (di v1), SDK iklan, pelacak/telemetry, sistem login/akun/registrasi, maupun sistem berbayar/langganan/fitur Pro terkunci.
4. **Wajib bertanya terlebih dahulu** jika menemukan konflik perilaku antar-versi Android (API 26–35), pembatasan SAF baru, atau edge case OEM yang tidak tercantum di PRD ini.
5. **Performa Compose:** Selalu gunakan `@Immutable` / `@Stable` pada UI state, berikan `key` unik pada setiap `LazyColumn`, dan pindahkan seluruh I/O file ke `Dispatchers.IO`.

### Checklist Definition of Done (DoD) per Fase

* \[ \] Seluruh `FR` berkode sesuai fase aktif sudah terimplementasi dan dapat diuji.
* \[ \] Seluruh state UI lengkap: *loading* (*skeleton shimmer*), *empty state*, *success*, dan *error* (dengan pesan Bahasa Indonesia santai + *micro-shake*).
* \[ \] Tidak ada operasi disk/file berjalan di `Main` thread.
* \[ \] Animasi inti berjalan mulus (*interruptible*, `tabular-nums` aktif) dan fallback *reduced motion* berfungsi saat *Animator duration scale = 0*.
* \[ \] Unit test minimal untuk filter keamanan WA/Telegram (memastikan `.db` / `Databases` tidak pernah lolos filter hapus) dan kalkulasi byte lulus 100%.
* \[ \] Proyek lolos `./gradlew assembleDebug` (dan `assembleRelease` dengan R8 di Phase 3) tanpa error atau *crash* di Android 8.0 (API 26) & Android 14/15 (API 34/35).
* \[ \] Diverifikasi minimal pada skenario izin ditolak (*Permission Denied*) dan pembatalan proses di tengah jalan (*Cancel Scan*).