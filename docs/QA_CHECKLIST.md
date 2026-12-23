# Checklist Uji Manual (QA) — Plong v1.0

Dokumen ini dipakai untuk mengecek langsung Plong di HP fisik (terutama HP Android RAM 4 GB seperti Xiaomi, Infinix/Tecno, dan Oppo/Realme) sebelum rilis v1.0.

---

## 1. Uji Dasar & Keamanan Data (Wajib Lolos 100%)

- [ ] **100% Offline:** Buka Pengaturan HP → Info Aplikasi Plong → Izin & Penggunaan Data. Pastikan **tidak ada izin Internet / Akses Semua File (`MANAGE_EXTERNAL_STORAGE`)** dan pemakaian data seluler/Wi-Fi selalu `0 B`.
- [ ] **Keamanan Foto & Chat WhatsApp/Telegram:**
  - Jalankan **Gas Sikat!** di Beranda → pastikan foto kamera (`DCIM/Camera`) tidak pernah masuk daftar hapus.
  - Buka tab **Sosmed**, beri izin folder Media WhatsApp/Telegram → pastikan folder `Databases`, `Backups`, dan file `msgstore*.db*` / `cache4.db` **tidak pernah muncul** di daftar file yang bisa dipilih.
  - Pastikan pesan penenang (*"Tenang, foto & chat aman kok"* / *"Database chat dikunci aman"*) selalu tampil jelas di dekat tombol aksi.
- [ ] **Angka Ruang Jujur:** Catat ruang kosong di Pengaturan Penyimpanan HP sebelum dan sesudah membersihkan sampah. Pastikan angka ruang lega di Plong sesuai perubahan nyata sistem (tidak dibuat-buat).

---

## 2. Skenario Izin Ditolak (*Permission Denied*)

- [ ] **Beranda (Quick Clean):** Ketuk **"Gas Sikat!"**, lalu pilih **Tolak / Jangan Izinkan** pada dialog izin media.
  - **Hasil yang diharapkan:** Tidak crash, muncul pesan Bahasa Indonesia yang ramah, kartu error bergetar singkat ke kanan-kiri (`±6dp`, `300ms`), dan tersedia tombol **"Coba Lagi"** serta **"Pengaturan"**.
- [ ] **Pembersih Sosmed (SAF):** Ketuk **"Pilih"** folder WhatsApp/Telegram, lalu tekan tombol **Back** tanpa memilih folder.
  - **Hasil yang diharapkan:** Kartu izin bergetar singkat, muncul pesan ajakan memilih folder Media tanpa crash.
- [ ] **Pendingin HP (Akses Penggunaan):** Ketuk **"Buka Pengaturan Akses Penggunaan"**, lalu langsung kembali tanpa mengaktifkan izin untuk Plong.
  - **Hasil yang diharapkan:** Kartu edukasi tetap tampil, bergetar singkat, dan tidak crash.
- [ ] **Pengaturan (Toggle Shizuku):** Nyalakan toggle **Mode Shizuku** saat aplikasi Shizuku belum terpasang atau layanannya mati.
  - **Hasil yang diharapkan:** Toggle tidak nyangkut aktif, muncul getaran ringan + dialog panduan ringkas, dan aplikasi tetap berjalan normal di **Mode Standar**.

---

## 3. Skenario Batalkan Scan di Tengah Jalan (*Cancel Scan*)

- [ ] Di Beranda, ketuk **"Gas Sikat!"** lalu saat pil status atas bertuliskan *"Sabar yaa, lagi ngorek-ngorek sisa masa lalu (cache)..."* muncul, langsung tekan tombol **"Batal"**.
  - **Hasil yang diharapkan:** Proses scan langsung berhenti bersih, pil status hilang mulus, tombol kembali ke **"Gas Sikat!"**, dan tidak ada crash/hang.
- [ ] Mulai scan di **Beranda**, **Sosmed**, atau **Deep Clean**, lalu pindah tab atau tekan tombol **Back / Home** di tengah pemindaian.
  - **Hasil yang diharapkan:** Pemindaian dibatalkan rapi di latar belakang tanpa error saat kembali membuka aplikasi.

---

## 4. Skenario Tahan-untuk-Hapus Dilepas (*Hold-to-Confirm 1,2 Detik*)

- [ ] Buka tab **Sosmed** atau **Deep Clean**, centang 1 atau lebih file.
- [ ] Tekan tombol merah **"Tahan 1,2 dtk untuk Hapus Permanen"** selama sekitar `0,5 detik` lalu **lepas jari sebelum bar penuh**.
  - **Hasil yang diharapkan:** Warna isian merah langsung surut balik ke awal (*drain back*) dan **tidak ada file yang terhapus**.
- [ ] Coba tahan penuh selama `1,2 detik` sampai bergetar halus (*haptic*).
  - **Hasil yang diharapkan:** File yang dicentang baru benar-benar dihapus setelah penuh, muncul ringkasan ruang lega, dan tercatat di **Pengaturan → Riwayat Pembersihan**.

---

## 5. Animasi, *Reduced Motion*, dan Tampilan *Liquid Glass*

- [ ] **Morph Tombol Utama:** Selesaikan 1 kali Quick Clean dan amati perubahan tombol: **"Gas Sikat!"** → **"Lagi nyapu..."** → centang tergambar + percikan halus `360ms` → **"Mantap, Kelar!"**.
- [ ] **Angka Stabil (`tabular-nums`):** Amati angka ruang penyimpanan (GB) dan suhu (`°C`) saat berubah — lebar teks tidak bergoyang ke kanan-kiri.
- [ ] **Mode Animasi Dikurangi (*Reduced Motion*):**
  - Buka **Opsi Pengembang (Developer Options)** di HP → ubah **Skala durasi animator (Animator duration scale)** menjadi **Mati / 0x**.
  - Kembali ke Plong: coba tekan tombol, pindah tab, scan, dan hapus.
  - **Hasil yang diharapkan:** Efek loncatan pegas, getar error, percikan partikel, dan shimmer otomatis berubah menjadi transisi pudar (*fade*) halus tanpa patah-patah.
- [ ] **Tampilan Kaca di Android 8–11 vs Android 12+:**
  - Di HP Android 8.0–11 (API 26–30) atau HP RAM kecil: tampilan kartu kaca tetap rapi semi-transparan dengan garis tepi tipis `1px` dan gulir daftar tetap mulus 60 fps tanpa lag.
  - Di HP Android 12–15 (API 31+): efek kaca buram ringan aktif dengan kontras teks tetap tajam.
- [ ] **Dark Mode Otomatis:** Ubah tema HP ke Mode Gelap → Plong otomatis ikut gelap tanpa tombol manual.
- [ ] **Undo di Whitelist:** Tambah 1 folder/aplikasi di **Pengaturan → Whitelist**, lalu geser ke kiri untuk menghapusnya → ketuk **"Undo"** di bilah bawah (*snackbar*) → pastikan item langsung muncul kembali.
- [ ] **Tarik untuk Muat Ulang (*Pull-to-Refresh*):** Tarik layar ke bawah di **Beranda**, **Sosmed**, **Deep Clean**, dan **Pendingin** → pastikan pemindaian ulang berjalan lancar.

---

## 6. Uji Khusus HP OEM Indonesia (RAM 4 GB)

### A. Xiaomi / Redmi / POCO (HyperOS / MIUI)
- [ ] Buka **Pengaturan → Tips HP Kamu** dan pastikan kartu **Xiaomi / Redmi / POCO (HyperOS / MIUI)** otomatis tampil paling atas dengan label **"HP Kamu"**.
- [ ] Ikuti panduan di layar: atur Penghemat Baterai Plong ke **"Tidak ada pembatasan"** dan aktifkan **Akses Penggunaan**.
- [ ] Uji scan di penyimpanan hampir penuh — pastikan sistem tidak mematikan Plong di tengah jalan dan gulir tetap mulus.

### B. Infinix / Tecno / itel (XOS / HiOS)
- [ ] Pastikan kartu **Infinix / Tecno / itel (XOS / HiOS)** otomatis terdeteksi di urutan paling atas.
- [ ] Cek pintasan **Akses Penggunaan** dan izinkan Plong di **Phone Master → Mulai Otomatis** agar pemindaian tidak terpotong.
- [ ] Pastikan fitur **Pendingin HP** membaca suhu baterai nyata dan daftar aplikasi aktif tampil normal.

### C. Oppo / Realme / OnePlus (ColorOS / Realme UI)
- [ ] Pastikan kartu **Oppo / Realme / OnePlus (ColorOS / Realme UI)** otomatis terdeteksi di urutan paling atas.
- [ ] Cek izin **Aktivitas Latar Belakang** dan **Akses Penggunaan** melalui tombol pintasan di layar Tips OEM.
- [ ] Uji pemilihan folder WhatsApp (`Android/media/com.whatsapp/WhatsApp/Media`) lewat pemilih folder SAF dan pastikan izin tetap tersimpan setelah aplikasi ditutup lalu dibuka kembali.
