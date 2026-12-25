# Panduan Pengguna NARA (*Sahabat Wondr*) — Aplikasi Mobile

| Item | Keterangan |
|---|---|
| Aplikasi | NARA (*Sahabat Wondr*) mobile, React Native + Expo, versi `1.6.2` |
| Backend | `nara-services` (Spring Boot), base URL `/api/v1` |
| Pembaca | Pengguna demo, QA, penguji, dan tim produk |
| Tanggal | 22 Desember 2026 |
| Sumber pemetaan API | Kode FE `nara/src` (screen, hook, `services/api/endpoints.ts`) dan controller backend `nara-services/src/main/java/id/bni/nara/module/*/controller` |
| Detail kontrak API | [TECHNICAL_SPECIFICATION.md §5 Spesifikasi API][tsd-api] dan [API_CONTRACT.md](./API_CONTRACT.md) |
| Panduan terkait | Portal web Admin: [USER_GUIDE_WEB.md](./USER_GUIDE_WEB.md) |

---

## Daftar Isi

1. [Tentang Dokumen Ini](#1-tentang-dokumen-ini)
2. [Peta Navigasi Aplikasi](#2-peta-navigasi-aplikasi)
3. [Perilaku Umum di Semua Halaman](#3-perilaku-umum-di-semua-halaman)
4. [Masuk ke Aplikasi](#4-masuk-ke-aplikasi)
5. [Beranda](#5-beranda)
6. [Insight dan Rekap Keuangan](#6-insight-dan-rekap-keuangan)
7. [Rekening dan Portofolio](#7-rekening-dan-portofolio)
8. [Transfer](#8-transfer)
9. [Bukti Transaksi](#9-bukti-transaksi)
10. [QRIS](#10-qris)
11. [Sahabat Wondr (NARA)](#11-sahabat-wondr-nara)
12. [Matriks Endpoint per Halaman](#12-matriks-endpoint-per-halaman)
13. [Ketidaksesuaian FE dan Backend](#13-ketidaksesuaian-fe-dan-backend)
14. [Checklist Screenshot](#14-checklist-screenshot)

---

## 1. Tentang Dokumen Ini

Dokumen ini menjelaskan setiap halaman aplikasi mobile NARA: fungsi halaman, langkah penggunaan, dan daftar API backend yang dipanggil halaman tersebut. Panduan untuk portal web Admin ada di [USER_GUIDE_WEB.md](./USER_GUIDE_WEB.md). Detail request, response, dan kode error **tidak** ditulis ulang di sini. Setiap endpoint ditautkan ke nomor baris di [Katalog Endpoint TSD §5.4][katalog], dan endpoint kritis juga ke [Kontrak Endpoint Kritis §5.5][kontrak].

**Cara membaca tabel API.** Setiap halaman punya tabel dengan kolom berikut.

| Kolom | Arti |
|---|---|
| Method | HTTP method |
| Endpoint | Path setelah `/api/v1` |
| Kapan dipanggil | Aksi atau kondisi di layar yang memicu panggilan |
| TSD | Nomor baris di katalog TSD §5.4 (dan §5.5 bila ada contoh kontrak) |

**Mode Mock dan Live.** Aplikasi punya dua mode yang diatur di `.env` aplikasi mobile:

- `EXPO_PUBLIC_USE_MOCK_API=true` (default): semua data berasal dari mock lokal di aplikasi, **tidak ada** panggilan HTTP ke backend.
- `EXPO_PUBLIC_USE_MOCK_API=false`: aplikasi memanggil `nara-services`. Tabel API di dokumen ini berlaku untuk mode ini.

Beberapa fitur hanya muncul di mode Mock (split bill, scan struk, jadwal transfer rutin, bayar tagihan). Halaman yang terdampak diberi catatan.

**Cache data.** Aplikasi memakai cache React Query selama 30 detik. Jika halaman lain baru saja memuat data yang sama, halaman berikutnya memakai cache dan tidak memanggil API lagi. Jadi "dipanggil saat halaman dibuka" berarti "dipanggil bila data di cache sudah lebih dari 30 detik atau belum ada".

**Akun demo** (data sintetis dari seed backend): email `nara.demo@example.com`, PIN `123456`. Email login diambil otomatis oleh aplikasi, jadi pengguna cukup memasukkan PIN.

**Tentang gambar.** Hampir semua gambar di dokumen ini (29 dari 30) diambil dari desain Figma [NARA Sahabat Wondr - Hi-Fi](https://www.figma.com/design/NBAAt8g5hgDagc1JnkBLhp/NARA-Sahabat-Wondr---Hi-Fi?node-id=1-2776). Halaman AI Privacy Vault belum punya desain di Figma, jadi gambarnya memakai screenshot aplikasi versi web dalam mode Mock. Sumber setiap gambar ditulis tepat di bawah gambarnya. Desain Figma di beberapa halaman berbeda dari aplikasi yang sudah jadi. Langkah dan tombol di dokumen ini mengikuti aplikasi, dan perbedaannya dicatat di bawah gambar. Rinciannya ada di [§14](#14-checklist-screenshot).

---

## 2. Peta Navigasi Aplikasi

```mermaid
flowchart TD
  SPL["Splash"] --> PRE["Pre-Login"]
  PRE --> LOG["Login PIN & Biometrik"]
  LOG --> HOME["Beranda<br/>Tab Insight | Transaksi | Growth"]

  HOME --> NOTIF["Notifikasi Pintar"]
  HOME --> HIST["Bukti Transaksi"]
  HIST --> FILT["Filter Transaksi"]
  HOME --> PROF["Profil Sahabat"]

  HOME -->|"Tab Insight"| INS["Insight Buat Kamu"]
  HOME -->|"Tab Insight"| REK["Rekap Keuanganmu"]
  REK --> SET["Pengaturan Rekap"]
  REK --> CAT["Transaksi per Kategori"]
  HOME -->|"Tab Insight"| CAT

  HOME -->|"Tab Transaksi"| PORT["Portfolio Kamu"]
  HOME -->|"Tab Transaksi"| ALL["Semua Rekening"]
  PORT --> ALL
  HOME -->|"Kartu rekening"| AINFO["Info Rekening"]
  ALL --> AINFO
  PORT --> PEN["Dana Pensiun"]
  HOME -->|"Tab Growth"| PEN

  HOME -->|"Fitur Transfer"| HUB["Transfer"]
  HUB --> NEW["Transfer ke Penerima Baru"]
  HUB --> DET["Detail Transfer"]
  NEW --> DET
  DET --> CONF["Konfirmasi"]

  HOME -->|"Tombol QRIS"| SCAN["QRIS Scanner"]
  SCAN --> QPAY["Pembayaran QRIS"]
  QPAY --> CONF

  HOME -->|"Top-up kamu, belum tersambung"| ELINK["Sambungkan E-wallet"]
  ELINK --> EVER["Verifikasi E-wallet"]
  HOME -->|"Top-up kamu, tersambung"| ETOP["Top-up E-wallet"]
  ETOP --> TCONF["Konfirmasi Top-up"]
  TCONF --> PIN

  HOME -->|"Tombol NARA"| CHAT["Sahabat Wondr (Chat & Suara)"]
  CHAT -->|"draf transfer"| CONF
  CHAT -->|"draf top-up"| TCONF
  CHAT -->|"Sambungin e-wallet"| ELINK
  CONF --> PIN["Masukkan PIN"]
  PIN --> OK["Transfer Berhasil"]

  CHAT --> VAULT["AI Privacy Vault"]
  CHAT --> RWD["Quest & Reward"]
  PROF --> RWD
  PROF --> WRAP["wondr Wrapped"]
  PROF --> VAULT
  HOME --> WRAP
  RWD -->|"Pakai voucher"| QPAY
```

---

## 3. Perilaku Umum di Semua Halaman

Perilaku berikut berlaku di seluruh aplikasi dan tidak diulang di setiap halaman.

| Perilaku | Keterangan |
|---|---|
| Header otomatis | Setiap request membawa `X-Device-Id`, `X-Request-Id`, `X-App-Version`, dan `Authorization: Bearer <token>` (kecuali endpoint publik `/auth/login`, `/auth/biometric`, `/auth/refresh`, `/promos`). |
| Perpanjang sesi otomatis | Jika API mengembalikan 401 dengan kode yang bisa di-refresh, aplikasi memanggil `POST /auth/refresh` sekali, lalu mengulang request. Jika refresh gagal, sesi lokal dihapus dan pengguna kembali ke Pre-Login. |
| Logout otomatis | Jika aplikasi kembali aktif setelah tidak dipakai lebih dari **5 menit**, aplikasi memanggil `POST /auth/logout` lalu menghapus sesi lokal. |
| Saldo tertutup | Saldo dan nilai portofolio ditampilkan `Rp********` setiap kali login. Ketuk ikon mata untuk menampilkan. |
| Layar privasi | Saat aplikasi masuk ke background, tampilan ditutup layar privasi. |
| Anti-screenshot | Layar Login dan Masukkan PIN memblokir screenshot (Android `FLAG_SECURE`). |
| Fitur belum tersedia | Menu di luar cakupan MVP membuka pop-up "Coming Soon" tanpa memanggil API. |
| Pesan error | Error aksi ditampilkan sebagai toast di atas layar, kecuali halaman yang menampilkan error di dalam form (Transfer, PIN). |

**API lintas halaman**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| POST | `/auth/refresh` | Otomatis saat access token kedaluwarsa (401) | [#4][katalog] · [§5.5][kontrak] |
| POST | `/auth/logout` | Logout manual dari Beranda atau logout otomatis setelah 5 menit idle | [#5][katalog] |

---

## 4. Masuk ke Aplikasi

### 4.1 Splash

<img src="./images/splash.png" alt="Splash" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, maskot NARA tampil di tengah layar dan logo wondr berada di bagian bawah.*

**Fungsi.** Layar pembuka yang menampilkan maskot NARA melambai, logo wondr, dan keterangan izin OJK, BI, dan LPS.

**Cara menggunakan.**
1. Buka aplikasi.
2. Tunggu sekitar 2,4 detik. Aplikasi otomatis pindah ke halaman Pre-Login.

**API yang digunakan.** Tidak ada.

---

### 4.2 Pre-Login

<img src="./images/pre-login.png" alt="Pre-Login" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, banner atas berisi E-Bulletin wondr dan di mode Mock ada tombol **Reset Demo** di bawah tombol Login.*

**Fungsi.** Halaman sebelum login. Menampilkan carousel promo, logo wondr, menu cepat, dan tombol Login.

**Cara menggunakan.**
1. Geser banner promo di bagian atas untuk melihat promo lainnya.
2. Ketuk **Login** untuk membuka layar PIN.
3. Menu cepat **E-Wallet**, **QRIS**, **TapCash**, **Mobile Tunai**, dan ikon headset (Layanan Pelanggan) menampilkan pop-up Coming Soon.
4. Di mode Mock, tombol **Reset Demo** di bawah tombol Login mengembalikan data demo ke kondisi awal. Tombol ini tidak tampil di mode Live.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/promos?placement=prelogin` | Saat halaman dibuka (endpoint publik, tanpa token) | [#8][katalog] |

---

### 4.3 Login PIN dan Biometrik

<img src="./images/login-pin.png" alt="Login PIN" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, layar PIN tampil sebagai halaman penuh berjudul "Masukkan PIN wondr", bukan panel dari bawah, dan di mode Mock ada label PIN demo.*

**Fungsi.** Autentikasi pengguna dengan 6 digit PIN atau biometrik perangkat (sidik jari atau wajah). Layar ini memblokir screenshot.

**Cara menggunakan.**
1. Masukkan 6 digit PIN dengan keypad di layar. Begitu digit keenam diketik, aplikasi langsung memproses login.
2. Jika berhasil, aplikasi membuka Beranda.
3. Jika PIN salah, titik PIN berubah merah dan muncul pesan berisi sisa percobaan. Jika PIN terkunci, pesan menyebutkan kapan bisa dicoba lagi.
4. Untuk login biometrik, ketuk **Gunakan Biometrik**, lalu verifikasi di prompt perangkat.
   - Di mode Live, login dengan PIN minimal sekali dulu di perangkat yang sama. Setelah itu token biometrik perangkat terdaftar, dan prompt biometrik akan muncul otomatis saat layar Login dibuka.
5. **Lupa PIN?** menampilkan pop-up Coming Soon.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| POST | `/auth/login` | Saat digit PIN keenam dimasukkan | [#1][katalog] · [§5.5][kontrak] |
| POST | `/auth/biometric/enroll` | Tepat setelah login PIN berhasil, hanya di mode Live dan bila perangkat punya biometrik terdaftar. Jika gagal, login tetap berhasil. | [#3][katalog] |
| POST | `/auth/biometric` | Setelah pengguna lolos verifikasi biometrik di prompt perangkat | [#2][katalog] |

---

## 5. Beranda

Beranda terdiri dari header, tiga tab (**Insight**, **Transaksi**, **Growth**), dan dock melayang di bagian bawah. Tab yang terbuka pertama kali adalah **Transaksi**.

### 5.1 Beranda — Header, Dock, dan Tab Transaksi

<img src="./images/beranda-tab-transaksi.png" alt="Beranda Tab Transaksi" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, tombol asisten di dock berlabel **NARA** (Tahan: Suara) dan tombol keluar hanya berupa ikon.*

**Fungsi.** Pusat aktivitas harian: melihat rekening, membuka fitur transaksi, membuka asisten NARA, dan melihat promo serta saldo e-wallet.

**Elemen header (tampil di semua tab).**

| Elemen | Aksi |
|---|---|
| Avatar, sapaan "Hi, {nama}!", 3 badge, label **Profil & Wrapped** | Membuka Profil Sahabat. Cincin di avatar menandakan wondr Wrapped belum dilihat. |
| **Poin** | Pop-up Coming Soon |
| Ikon keluar | Logout |
| **Notifikasi** | Membuka panel Notifikasi Pintar |
| **Bukti Transaksi** | Membuka halaman Bukti Transaksi |

**Elemen dock melayang (tampil di semua tab).**

| Elemen | Aksi |
|---|---|
| Tombol **QRIS** | Membuka QRIS Scanner |
| Tombol **NARA**, diketuk | Membuka chat Sahabat Wondr |
| Tombol **NARA**, ditahan (sekitar 0,35 detik) | Membuka chat Sahabat Wondr dan langsung merekam suara |
| Gelembung saran NARA | Membuka chat, rekam suara, atau Quest & Reward sesuai saran. Ikon X menutup saran. |

**Cara menggunakan Tab Transaksi.**
1. **Rekening transaksi kamu**: geser kartu rekening. Ketuk ikon mata untuk menampilkan saldo, atau ketuk tombol salin untuk menyalin nomor rekening. Ketuk kartu rekening untuk membuka [Info Rekening](#74-info-rekening). **Lihat Portfolio** membuka Portfolio Kamu, **Lihat Semua** membuka Semua Rekening.
2. **Fitur pilihan kamu**: ketuk **Transfer** untuk membuka halaman Transfer. Fitur lain (TapCash, Bayar & Beli, E-Wallet, Virtual Account, Transfer Luar Negeri, Lifestyle, Lihat Semua) dan tautan **Atur** menampilkan Coming Soon.
3. **Kartu NARA**: **Tanya NARA** membuka chat, ikon mikrofon membuka chat dengan input suara, tombol **Misi** membuka Quest & Reward.
4. **Promo buat kamu**: kartu **wondr Wrapped** membuka wondr Wrapped. Promo lain menampilkan Coming Soon.
5. **Top-up kamu**: daftar e-wallet dari backend.
   - E-wallet yang **sudah tersambung** menampilkan saldo. Ketuk untuk membuka [Top-up E-wallet](#88-top-up-e-wallet).
   - E-wallet yang **belum tersambung** menampilkan tombol **Sambungin**. Ketuk untuk membuka [Sambungkan E-wallet](#87-sambungkan-e-wallet).
   - **Tahan** kartu e-wallet yang sudah tersambung untuk memutus sambungan. Setelah konfirmasi **Putuskan**, saldonya tidak tampil lagi dan top-up perlu disambungkan ulang.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/accounts` | Saat tab dibuka, untuk kartu rekening | [#6][katalog] |
| GET | `/promos?placement=dashboard` | Saat tab dibuka, untuk carousel promo | [#8][katalog] |
| GET | `/ewallets/summary` | Saat tab dibuka, untuk bagian Top-up kamu | [#7][katalog] |
| POST | `/ewallets/{providerCode}/unlink` | Saat **Putuskan** dikonfirmasi setelah menahan kartu e-wallet | [#46][katalog] |
| GET | `/assistant/rewards` | Saat Beranda dibuka, untuk level dan badge di header, kartu NARA, dan saran di dock | [#21][katalog] |
| GET | `/accounts`, `/assistant/recurring`, `/assistant/rewards` | Prefetch saat jari mulai menekan tombol NARA, agar chat terbuka lebih cepat | [#6][katalog], [#40][katalog], [#21][katalog] |
| POST | `/auth/logout` | Saat ikon keluar diketuk | [#5][katalog] |

---

### 5.2 Beranda — Tab Insight

<img src="./images/beranda-tab-insight.png" alt="Beranda Tab Insight" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, tab ini dimulai dengan kartu **wondr Wrapped** dan **Highlight**, lalu kartu **Rekap keuanganmu** yang punya filter rekening.*

**Fungsi.** Ringkasan kondisi keuangan bulan aktif: highlight insight, rekap pemasukan dan pengeluaran, serta 3 kategori teratas.

**Cara menggunakan.**
1. Ketuk kartu **wondr Wrapped · {bulan}** untuk membuka wondr Wrapped.
2. Ketuk kartu **Highlight** (Lihat Detailnya) untuk membuka Insight Buat Kamu.
3. Di kartu **Rekap keuanganmu**:
   - Ketuk filter rekening untuk membuka panel **Pilih rekening**. Centang satu atau lebih rekening, lalu ketuk **Tampilkan**. **Reset** mengosongkan pilihan (berarti semua rekening).
   - Pilih tab **Pemasukan** atau **Pengeluaran** untuk mengganti jenis rekap.
   - Ketuk salah satu dari 3 kategori teratas untuk membuka Transaksi per Kategori.
   - Ketuk **Selengkapnya** untuk membuka Rekap Keuanganmu. Ikon info menampilkan Coming Soon.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/insights/highlight` | Saat tab dibuka | [#26][katalog] |
| GET | `/insights/recap?period=YYYY-MM&accountIds=ALL\|id1,id2&type=EXPENSE\|INCOME` | Saat tab dibuka, dan setiap kali tipe rekap atau filter rekening berubah | [#28][katalog] |
| GET | `/accounts`, `/promos?placement=dashboard`, `/ewallets/summary` | Saat tab dibuka. Daftar rekening dipakai di panel Pilih rekening. Promo dan e-wallet ikut dimuat karena memakai hook yang sama dengan Tab Transaksi. | [#6][katalog], [#8][katalog], [#7][katalog] |

---

### 5.3 Beranda — Tab Growth

<img src="./images/beranda-tab-growth.png" alt="Beranda Tab Growth" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, kartu Dana Pensiun tampil langsung di bawah **Aset kamu**, dengan tombol **Tampilkan**/**Sembunyikan** di kanan atas.*

**Fungsi.** Menampilkan aset investasi (Dana Pensiun/DPLK) dan katalog produk tabungan atau investasi.

**Cara menggunakan.**
1. Ketuk **Tampilkan** atau **Sembunyikan** di kartu aset untuk membuka atau menutup nominal.
2. Ketuk kartu aset untuk membuka Dana Pensiun.
3. Ketuk produk di katalog. Produk yang sedang tidak tersedia membuka panel pemberitahuan maintenance. Produk lain menampilkan Coming Soon.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/growth/overview` | Saat tab dibuka | [#9][katalog] |

---

### 5.4 Notifikasi Pintar

<img src="./images/notifikasi-pintar.png" alt="Notifikasi Pintar" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, isi notifikasi mengikuti tabel di bawah, misalnya wondr Wrapped siap, peringatan pengeluaran Makanan & Minuman, dan Quest aktif, tanpa tombol aksi di dalam kartu.*

**Fungsi.** Panel notifikasi dari Beranda yang merangkum hal yang perlu diperhatikan pengguna.

**Isi notifikasi.**

| Notifikasi | Syarat tampil | Aksi saat diketuk |
|---|---|---|
| wondr Wrapped · {bulan} Siap! | Izin "Agregasi Kebiasaan & wondr Wrapped" aktif di AI Privacy Vault | Membuka wondr Wrapped |
| Peringatan Pengeluaran Makanan & Minuman | Izin "Analisis Anomali Pengeluaran" aktif | Membuka chat dengan pertanyaan "Kenapa pengeluaran bulan ini bengkak?" |
| Pengingat Jadwal Rutin · {judul} | Ada jadwal rutin tersimpan (hanya terjadi di mode Mock) | Membuka chat dengan perintah transfer sesuai jadwal |
| {n} Quest Hemat & {m} Voucher Aktif | Ada quest berstatus ditawarkan/aktif atau voucher tersedia | Membuka Quest & Reward |

**Cara menggunakan.**
1. Di Beranda, ketuk **Notifikasi**. Titik merah pada ikon hilang setelah panel dibuka.
2. Ketuk salah satu notifikasi, atau ketuk X untuk menutup panel.

**Catatan.** Judul peringatan pengeluaran saat ini berupa teks tetap di aplikasi. Analisis sebenarnya baru dijalankan NARA setelah notifikasi diketuk.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/assistant/privacy` | Saat Beranda dibuka, untuk menentukan notifikasi yang boleh tampil | [#33][katalog] |
| GET | `/assistant/recurring` | Saat Beranda dibuka (backend saat ini selalu mengembalikan list kosong) | [#40][katalog] |
| GET | `/assistant/rewards` | Saat Beranda dibuka, untuk jumlah quest dan voucher | [#21][katalog] |

---

## 6. Insight dan Rekap Keuangan

### 6.1 Insight Buat Kamu

<img src="./images/insight-detail.png" alt="Insight Buat Kamu" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, bagian atas memakai ikon Life Goals, bukan ilustrasi maskot.*

**Fungsi.** Menampilkan artikel highlight insight secara lengkap dan menerima feedback pengguna.

**Cara menggunakan.**
1. Dari Tab Insight, ketuk kartu Highlight.
2. Baca isi insight.
3. Beri penilaian dengan **Kurang Suka** atau **Suka!**. Pilihan yang aktif ditandai.
4. Ketuk tombol di bawah (default **Buat Life Goals**) untuk kembali ke Beranda di Tab Growth.

**Catatan.** Backend saat ini menyimpan feedback di memori proses, sehingga feedback hilang jika server restart (TSD `FR-INS-04`, R-22).

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/insights/highlight` | Saat halaman dibuka (biasanya dari cache Tab Insight) | [#26][katalog] |
| POST | `/insights/highlight/{id}/feedback` | Saat **Suka!** atau **Kurang Suka** diketuk. Body `{"feedback":"LIKE"\|"DISLIKE"}` | [#27][katalog] |

---

### 6.2 Rekap Keuanganmu

<img src="./images/rekap-detail.png" alt="Rekap Keuanganmu" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, ada filter rekening di bawah Periode, dan ringkasan Pemasukan, Pengeluaran, dan Selisih tampil di atas grafik.*

**Fungsi.** Rekap pemasukan dan pengeluaran yang lebih lengkap, dengan grafik donat dan rincian semua kategori.

**Cara menggunakan.**
1. Dari Tab Insight, ketuk **Selengkapnya** pada kartu Rekap keuanganmu.
2. Ketuk panah kiri atau kanan di samping **Periode** untuk berpindah bulan (6 bulan terakhir).
3. Ketuk filter rekening untuk memilih rekening.
4. Pilih **Pemasukan** atau **Pengeluaran**.
5. Di **Rincian kategori**, ketuk kategori untuk membuka Transaksi per Kategori.
6. Ketuk ikon roda gigi di kanan atas untuk membuka Pengaturan Rekap.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/insights/recap?period&accountIds&type` | Saat halaman dibuka, dan setiap kali periode, tipe, atau filter rekening berubah | [#28][katalog] |
| GET | `/accounts`, `/promos?placement=dashboard`, `/ewallets/summary` | Saat halaman dibuka, untuk daftar rekening di filter (biasanya dari cache) | [#6][katalog], [#8][katalog], [#7][katalog] |

---

### 6.3 Transaksi per Kategori

<img src="./images/transaksi-per-kategori.png" alt="Transaksi per Kategori" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, ringkasan nominal tampil di bagian atas tanpa kartu berwarna, dan setiap transaksi menampilkan nama kategori.*

**Fungsi.** Daftar transaksi dalam satu kategori dan periode, lengkap dengan total dan jumlah transaksi. Transaksi dikelompokkan per tanggal.

**Cara membuka halaman ini.**
- Tab Insight atau Rekap Keuanganmu: ketuk salah satu kategori.
- Chat Sahabat Wondr: ketuk transaksi di kartu mutasi, atau kategori di kartu anomali pengeluaran.
- wondr Wrapped: tombol pada slide kategori terfavorit.

**Cara menggunakan.** Gulir daftar transaksi. Ikon membedakan transaksi QRIS dan transfer, dan warna nominal membedakan pemasukan dan pengeluaran.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/insights/recap/categories/{categoryCode}?period&accountIds&type` | Saat halaman dibuka | [#29][katalog] |

---

### 6.4 Pengaturan Rekap

<img src="./images/pengaturan-rekap.png" alt="Pengaturan Rekap" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Tampilan di aplikasi hampir sama.*

**Fungsi.** Mengatur tanggal mulai periode rekap dan notifikasi highlight.

**Cara menggunakan.**
1. Dari Rekap Keuanganmu, ketuk ikon roda gigi.
2. Ketuk **Tanggal mulai periode**, lalu pilih **Mulai tanggal 1**, **15**, atau **25**.
3. Aktifkan atau nonaktifkan **Highlight mingguan** dan **Highlight bulanan**.
4. Setiap perubahan langsung disimpan dan muncul toast "Pengaturan rekap diperbarui".

**Catatan.** Backend menyimpan tanggal mulai, tetapi perhitungan rekap masih memakai bulan kalender (TSD `FR-INS-03`, N-14).

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/insights/recap/settings` | Saat halaman dibuka | [#30][katalog] |
| PUT | `/insights/recap/settings` | Setiap kali tanggal mulai atau toggle notifikasi diubah | [#31][katalog] |

---

## 7. Rekening dan Portofolio

### 7.1 Portfolio Kamu

<img src="./images/portfolio.png" alt="Portfolio Kamu" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, bagian atas menampilkan **Total aset dalam rupiah**, dan Kartu Kredit tampil di tab **Pinjaman**.*

**Fungsi.** Ringkasan total aset dan pinjaman pengguna.

**Cara menggunakan.**
1. Dari Tab Transaksi, ketuk **Lihat Portfolio**.
2. Pilih tab **Aset** atau **Pinjaman**.
3. Ketuk ikon mata untuk menampilkan atau menyembunyikan nominal.
4. Ketuk judul grup untuk membuka atau menutup rinciannya:
   - **Tabungan & Giro**: **Lihat Detail** membuka Semua Rekening (tab Tabungan & Giro).
   - **DPLK**: **Lihat Detail** membuka Dana Pensiun.
   - **Kartu Kredit** (tab Pinjaman): **Lihat Detail** membuka Semua Rekening (tab Kartu Kredit).
5. Ikon di kanan atas membuka Bukti Transaksi. **Tambah Produk** menampilkan Coming Soon.

**Catatan.** Total tabungan dihitung dari saldo efektif semua rekening dan total DPLK dari `/growth/overview`. Nilai pinjaman dan kartu kredit masih bernilai tetap `0` di aplikasi, belum dari API.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/accounts`, `/promos?placement=dashboard`, `/ewallets/summary` | Saat halaman dibuka (yang dipakai halaman ini hanya data rekening) | [#6][katalog], [#8][katalog], [#7][katalog] |
| GET | `/growth/overview` | Saat halaman dibuka, untuk nilai DPLK | [#9][katalog] |

---

### 7.2 Semua Rekening

<img src="./images/semua-rekening.png" alt="Semua Rekening" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, rekening tampil sebagai daftar di dalam grup **Rupiah**, dan kartu kredit ada di tab **Kartu Kredit**.*

**Fungsi.** Daftar semua rekening tabungan dan kartu kredit.

**Cara menggunakan.**
1. Buka dari **Lihat Semua** di Tab Transaksi, atau dari **Lihat Detail** di Portfolio Kamu.
2. Pilih tab **Tabungan & Giro** atau **Kartu Kredit**.
3. Ketuk grup **Rupiah** untuk membuka atau menutup daftar rekening.
4. Ketuk rekening untuk membuka [Info Rekening](#74-info-rekening). Kartu kredit dan **Buka Tabungan Baru** menampilkan Coming Soon.

**Catatan.** Data kartu kredit (BNI Visa Platinum, sisa limit Rp10.000.000) adalah data tetap di aplikasi, belum dari API.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/accounts`, `/promos?placement=dashboard`, `/ewallets/summary` | Saat halaman dibuka (yang dipakai hanya data rekening) | [#6][katalog], [#8][katalog], [#7][katalog] |

---

### 7.3 Dana Pensiun

<img src="./images/dana-pensiun.png" alt="Dana Pensiun" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, tombol aksinya **Top Up**, **Riwayat**, dan **E-Statement**, dan menu **Lainnya** ada di kanan atas.*

**Fungsi.** Detail saldo dan pengembangan Dana Pensiun (DPLK).

**Cara menggunakan.**
1. Buka dari kartu aset di Tab Growth, atau dari **Lihat Detail** grup DPLK di Portfolio Kamu.
2. Lihat **Total saldo** dan **Pengembangan**.
3. Tombol **Top Up**, **Riwayat**, **E-Statement**, **Lainnya**, **Tambah Rekening**, dan kartu rekening DPLK menampilkan Coming Soon.

**Catatan.** Nama produk "Simponi Moderat" dan nomor rekening DPLK yang tampil adalah data tetap di aplikasi. Hanya nominal yang berasal dari API.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/growth/overview` | Saat halaman dibuka | [#9][katalog] |

---

### 7.4 Info Rekening

*Belum ada gambar untuk halaman ini.*

**Fungsi.** Detail satu rekening: kartu rekening, pintasan, dan transaksi rekening itu per bulan.

**Cara membuka.** Ketuk kartu rekening di Tab Transaksi Beranda, atau ketuk rekening di Semua Rekening.

**Cara menggunakan.**
1. Lihat kartu rekening. Ketuk ikon salin untuk menyalin nomor rekening.
2. Pintasan **Transfer** membuka halaman Transfer. **Lihat Kartu**, **E-Wallet**, **Virtual Account**, ikon di header, **Lihat e-Statement**, dan ikon filter menampilkan Coming Soon.
3. Di **Semua transaksi**, pilih bulan (6 bulan terakhir). Daftar hanya berisi transaksi rekening ini.
4. Ketuk transaksi untuk membuka detailnya. Tarik ke bawah untuk memuat ulang.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/accounts` | Saat halaman dibuka, untuk data kartu rekening | [#6][katalog] |
| GET | `/transactions/history?month&sourceIds` | Saat halaman dibuka dan setiap kali bulan berganti, dengan `sourceIds` = rekening ini | [#16][katalog] |

---

## 8. Transfer

Alur transfer manual: **Transfer → (Penerima Baru) → Detail Transfer → Konfirmasi → Masukkan PIN → Transfer Berhasil**. Draf hasil inquiry berlaku **5 menit**. Jika lewat, ulangi dari pemilihan penerima.

Alur top-up e-wallet: **(Sambungkan E-wallet → Verifikasi) → Top-up E-wallet → Konfirmasi Top-up → Masukkan PIN → Transfer Berhasil**. Hanya e-wallet yang sudah tersambung yang bisa diisi. Draf top-up juga berlaku **5 menit**.

### 8.1 Transfer

<img src="./images/transfer-hub.png" alt="Transfer" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, menu cepat tampil paling atas, kolom pencarian ada di bawah Favorit kamu, dan daftar penerima mengikuti data akun.*

**Fungsi.** Memilih penerima transfer dari daftar tersimpan atau terakhir, atau memulai transfer ke penerima baru.

**Cara menggunakan.**
1. Dari Tab Transaksi, ketuk **Transfer** di Fitur pilihan kamu.
2. Ketuk **Penerima Baru** untuk transfer ke rekening yang belum pernah dipakai. Pintasan **Diri Sendiri**, **Grup Baru**, **Jadwal Transfer**, dan **Tambah** di Favorit menampilkan Coming Soon.
3. Cari penerima di kolom "Mau transfer ke siapa hari ini?".
4. Pilih tab **Tersimpan** (daftar abjad, dengan penghitung jumlah tersimpan dari batas 250) atau **Terakhir**.
5. Ketuk penerima. Aplikasi mengecek rekening tujuan, lalu membuka Detail Transfer.
6. Di tab **Terakhir**, ketuk ikon simpan pada penerima untuk membuka panel **Simpan penerima**. Isi nama alias, lalu ketuk **Simpan**.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/transfers/recipients?tab=saved\|recent&q={kata kunci}` | Saat halaman dibuka, saat ganti tab, dan setiap kali isi kolom pencarian berubah | [#11][katalog] |
| POST | `/transfers/inquiry` | Saat penerima diketuk. Body `type=ACCOUNT`, `bankCode`, `accountNumber`, `transferMethod=BI_FAST` | [#14][katalog] · [§5.5][kontrak] |
| POST | `/transfers/recipients` | Saat **Simpan** di panel Simpan penerima | [#12][katalog] |

---

### 8.2 Transfer ke Penerima Baru

<img src="./images/transfer-penerima-baru.png" alt="Transfer ke Penerima Baru" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, nama pemilik rekening belum tampil di form ini. Nama dicek setelah kamu mengetuk **Lanjut**.*

**Fungsi.** Memasukkan rekening tujuan baru, berupa nomor rekening atau nomor HP/email.

**Cara menggunakan.**
1. Dari halaman Transfer, ketuk **Penerima Baru**.
2. Pilih tab:
   - **Rekening**: ketuk **Nama bank** untuk memilih bank di panel **Pilih Nama Bank**, lalu isi **Nomor rekening**.
   - **No. HP/Email**: isi nomor HP atau email penerima. **Pilih dari Kontak** menampilkan Coming Soon.
3. Ketuk **Lanjut** (aktif setelah input minimal 6 karakter).
4. Jika rekening ditemukan, aplikasi membuka Detail Transfer. Jika tidak, pesan error muncul di bawah form.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/transfers/banks` | Saat halaman dibuka | [#10][katalog] |
| POST | `/transfers/inquiry` | Saat **Lanjut** diketuk. Tab Rekening mengirim `type=ACCOUNT` dengan `bankCode` dan `accountNumber`. Tab No. HP/Email mengirim `type=PROXY` dengan `proxyValue`. | [#14][katalog] · [§5.5][kontrak] |

---

### 8.3 Detail Transfer

<img src="./images/transfer-detail.png" alt="Detail Transfer" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, **Metode transfer** dipilih lewat dropdown, bukan chip, dan sumber dana tampil sebagai kartu berisi saldo.*

**Fungsi.** Mengisi nominal, sumber dana, metode transfer, tujuan transaksi, dan catatan.

**Cara menggunakan.**
1. Periksa nama dan bank penerima di bagian atas.
2. Isi **Nominal** dengan keypad di layar. Ikon X menghapus nominal. Pesan error muncul jika nominal melebihi saldo ditambah biaya.
3. Ketuk kartu **Sumber dana** untuk memilih rekening lain. Ikon mata menyembunyikan saldo.
4. Ketuk **Metode transfer** untuk memilih metode (daftar dan biaya dari hasil inquiry).
5. Ketuk **Tujuan transaksi** untuk memilih tujuan (Lainnya, Pemindahan Dana, Pembelian Barang/Jasa).
6. Isi **Catatan (opsional)**.
7. Ketuk **Lanjut** untuk membuka Konfirmasi. Tombol jadwal menampilkan Coming Soon.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/accounts`, `/promos?placement=dashboard`, `/ewallets/summary` | Saat halaman dibuka, untuk daftar sumber dana (biasanya dari cache) | [#6][katalog], [#8][katalog], [#7][katalog] |

Metode dan tujuan transaksi berasal dari respons `POST /transfers/inquiry` di halaman sebelumnya, jadi tidak ada panggilan baru.

---

### 8.4 Konfirmasi

<img src="./images/transfer-konfirmasi.png" alt="Konfirmasi Transfer" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Tampilan di aplikasi hampir sama.*

**Fungsi.** Ringkasan sebelum transaksi dieksekusi. Halaman ini dipakai bersama oleh transfer manual, transfer dari chat NARA, dan pembayaran QRIS. Top-up e-wallet memakai [Konfirmasi Top-up](#89-konfirmasi-top-up). Judulnya menyesuaikan: **Konfirmasi transfer**, **Konfirmasi pembayaran**, atau **Konfirmasi QRIS**.

**Cara menggunakan.**
1. Jika nominal tergolong besar (lebih dari 5 kali median transfer, terdeteksi oleh NARA), muncul kotak **Peringatan Nominal Besar**. Baca sebelum melanjutkan.
2. Periksa penerima dan sumber dana.
3. Ketuk tombol rincian untuk melihat nominal, potongan voucher (khusus QRIS), biaya transaksi, metode, tujuan, dan catatan.
4. Periksa **Total**, lalu ketuk **Transfer Sekarang** atau **Bayar Sekarang** untuk membuka layar PIN.

**API yang digunakan.** Tidak ada. Aplikasi membuat `Idempotency-Key` di halaman ini untuk dipakai di langkah PIN.

---

### 8.5 Masukkan PIN

<img src="./images/verifikasi-pin.png" alt="Masukkan PIN" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, judul di tengah layar berbunyi "Konfirmasi Transaksi", tanpa maskot dan tanpa tautan Lupa PIN.*

**Fungsi.** Verifikasi PIN dan eksekusi transaksi. Layar ini memblokir screenshot.

**Cara menggunakan.**
1. Masukkan 6 digit PIN. Transaksi langsung diproses setelah digit keenam.
2. Jika berhasil, aplikasi membuka Transfer Berhasil.
3. Jika PIN salah, muncul pesan berisi sisa percobaan.
4. Jika PIN terkunci, muncul panel **PIN Terblokir Sementara**. Di mode Live, menutup panel akan mengeluarkan pengguna dari sesi.

**API yang digunakan.** Satu dari tiga endpoint berikut, tergantung asal transaksi. Semua membawa header `Idempotency-Key`.

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| POST | `/transfers/execute` | Transfer manual, atau transfer dari draf chat NARA | [#15][katalog] · [§5.5][kontrak] |
| POST | `/assistant/topup-bill/execute` | Top-up e-wallet, dari form Top-up E-wallet maupun draf chat NARA | [#20][katalog] · [§5.5][kontrak] |
| POST | `/qris/pay` | Pembayaran QRIS (backend masih `STUB` 503, lihat [§13](#13-ketidaksesuaian-fe-dan-backend)) | [#44][katalog] |

Setelah eksekusi berhasil, aplikasi menandai data berikut perlu dimuat ulang: rekening, rekap, transaksi per kategori, bukti transaksi, dan rewards. Untuk transfer, daftar penerima juga dimuat ulang. Untuk top-up, ringkasan e-wallet juga dimuat ulang. Panggilan ulang terjadi saat halaman terkait dibuka lagi.

---

### 8.6 Transfer Berhasil

<img src="./images/transfer-berhasil.png" alt="Transfer Berhasil" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, bagian atas menampilkan maskot NARA, dan ada kartu **Misi Hemat & Rekapmu** di bawah sumber dana.*

**Fungsi.** Bukti bahwa transaksi berhasil, dengan nominal, waktu, Ref ID, penerima, dan sumber dana.

**Cara menggunakan.**
1. **Simpan Penerima** membuka panel Simpan penerima. Jika penerima sudah tersimpan, muncul toast pemberitahuan.
2. **Bukti Transaksi** membuka halaman Bukti Transaksi.
3. **Bagikan** membuka menu share perangkat dengan ringkasan transfer.
4. Kartu **Misi Hemat & Rekapmu otomatis terupdate** membuka Quest & Reward.
5. **Kembali ke Beranda** membuka Beranda di Tab Transaksi.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| POST | `/transfers/recipients` | Saat **Simpan** di panel Simpan penerima | [#12][katalog] |

---

### 8.7 Sambungkan E-wallet

*Belum ada gambar untuk halaman ini.*

**Fungsi.** Menyambungkan e-wallet ke wondr agar saldonya tampil di Beranda dan bisa diisi dari rekening BNI. Terdiri dari dua layar: **Sambungkan {e-wallet}** lalu halaman verifikasi e-wallet.

**Cara membuka.** Tombol **Sambungin** di Top-up kamu (Beranda), atau tombol **Sambungin {e-wallet}** di chat NARA saat top-up ke e-wallet yang belum tersambung.

**Cara menggunakan.**
1. Layar **Sambungkan {e-wallet}** menampilkan nomor HP yang terdaftar di akun wondr dan tiga hal yang terjadi setelah tersambung (saldo tampil, top-up selalu minta PIN, sambungan bisa diputus kapan saja).
2. Jika akun belum punya nomor HP, isi nomor yang terdaftar di e-wallet tersebut (diawali 08, 10–13 angka).
3. Ketuk **Lanjut ke {e-wallet}**. Halaman verifikasi menampilkan izin yang diminta wondr (melihat saldo, mengisi saldo dari rekening BNI). wondr tidak pernah melihat PIN e-wallet.
4. Ketuk **Izinkan**. Jika berhasil, muncul toast "{e-wallet} berhasil tersambung." dan aplikasi kembali ke layar asal. Ikon X membatalkan.

**Catatan.**
- Halaman verifikasi adalah **simulasi**: belum ada OTP atau sambungan ke server e-wallet sungguhan.
- Menyambungkan e-wallet yang sudah tersambung tidak mengubah apa pun (idempoten).
- Jika tombol **Izinkan** terkirim dua kali bersamaan, permintaan kedua mendapat pesan "E-wallet ini baru saja disambungkan. Muat ulang halaman, ya."

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/ewallets/summary` | Saat layar dibuka, untuk nama e-wallet dan nomor HP tersamar | [#7][katalog] |
| POST | `/ewallets/{providerCode}/link` | Saat **Izinkan** diketuk. Body `phoneNumber` hanya dikirim bila nomor diisi manual | [#45][katalog] |

---

### 8.8 Top-up E-wallet

*Belum ada gambar untuk halaman ini.*

**Fungsi.** Form isi saldo e-wallet yang sudah tersambung, tanpa lewat chat. Aturannya sama dengan top-up dari chat: batas minimal dan maksimal per e-wallet, biaya admin, cek saldo, dan draf sekali pakai.

**Cara membuka.** Ketuk e-wallet yang sudah tersambung di Top-up kamu (Beranda). Jika e-wallet ternyata belum tersambung, layar menampilkan tombol **Sambungin {e-wallet}**.

**Cara menggunakan.**
1. Isi **Nominal** dengan numpad, atau ketuk salah satu pilihan nominal (Rp20.000 sampai Rp500.000).
2. Di **Sumber dana**, ketuk ikon mata untuk melihat saldo, atau ketuk kartu rekening untuk memilih rekening lain.
3. Ketuk **Lanjut**. Jika berhasil, aplikasi membuka Konfirmasi Top-up.
4. Jika gagal, pesan tampil di layar, misalnya "Minimal top-up Rp10.000.", saldo tidak cukup, atau e-wallet sudah tidak tersambung.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/accounts` | Saat layar dibuka, untuk sumber dana | [#6][katalog] |
| GET | `/ewallets/summary` | Saat layar dibuka, untuk mencari e-wallet yang tersambung | [#7][katalog] |
| POST | `/assistant/topup-bill/inquiry` | Saat **Lanjut** diketuk. Mengirim `ewalletAccountId`, `sourceAccountId`, `amount`. Rekening yang bukan milik pengguna atau tidak aktif ditolak (403), tidak diganti diam-diam ke rekening utama | [#47][katalog] |

---

### 8.9 Konfirmasi Top-up

*Belum ada gambar untuk halaman ini.*

**Fungsi.** Ringkasan top-up sebelum PIN. Dipakai oleh form Top-up E-wallet dan draf top-up dari chat NARA.

**Cara menggunakan.**
1. Periksa **Penerima** (e-wallet dan nomornya) dan **Sumber dana**.
2. Periksa **Detail top-up**: nominal dan biaya transaksi, lalu **Total**.
3. Ketuk **Top-up Sekarang** untuk membuka Masukkan PIN. Setelah PIN benar, aplikasi membuka halaman berhasil.

**API yang digunakan.** Tidak ada. Aplikasi membuat `Idempotency-Key` di halaman ini untuk dipakai di langkah PIN (`POST /assistant/topup-bill/execute`, lihat [§8.5](#85-masukkan-pin)).

---

## 9. Bukti Transaksi

### 9.1 Bukti Transaksi

<img src="./images/bukti-transaksi.png" alt="Bukti Transaksi" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, pil bulan berurutan dari bulan terlama sampai bulan berjalan, dan ikon transaksi mengikuti jenisnya.*

**Fungsi.** Riwayat transaksi per bulan, lengkap dengan metode, nominal, dan status (Berhasil, Dalam Proses, Gagal).

**Cara menggunakan.**
1. Buka dari **Bukti Transaksi** di header Beranda, dari Portfolio Kamu, atau dari Transfer Berhasil.
2. Pilih bulan di deretan pil bulan (6 bulan terakhir). Memilih bulan juga menghapus filter lain.
3. Ketuk ikon filter untuk membuka Filter Transaksi. Jika filter aktif, muncul banner "Filter aktif: n kategori dipilih" dengan tombol **Reset**.
4. Ketuk ikon info untuk membaca **Tentang bukti transaksi** (transaksi wondr 1 tahun terakhir dari tabungan, giro, dan kartu kredit).

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/transactions/history?month&sourceIds&periodPreset&startDate&endDate&methods&statuses` | Saat halaman dibuka, dan setiap kali bulan atau filter berubah | [#16][katalog] |

---

### 9.2 Filter Transaksi

<img src="./images/filter-transaksi.png" alt="Filter Transaksi" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, setiap bagian filter bisa dibuka-tutup, dan **Sumber dana** tampil paling atas.*

**Fungsi.** Menyaring bukti transaksi berdasarkan sumber dana, periode, metode, dan status.

**Cara menggunakan.**
1. **Sumber dana**: centang rekening tabungan atau kartu kredit.
2. **Periode transaksi**: pilih Hari ini, 7 hari terakhir, 30 hari terakhir, 3 bulan terakhir, atau **Pilih tanggal** untuk membuka kalender rentang tanggal.
3. **Metode transaksi**: centang Transfer, QRIS, E-Wallet, Bayar & Beli, Virtual Account, TapCash Top-up, atau Lifestyle.
4. **Status transaksi**: centang Dalam Proses, Berhasil, atau Gagal.
5. Ketuk **Tampilin** untuk menerapkan filter dan kembali ke Bukti Transaksi. **Reset** mengosongkan semua pilihan.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/transactions/history` (dengan filter yang sedang aktif) | Saat halaman dibuka, untuk membaca daftar sumber dana (`availableSources`). Biasanya dari cache halaman Bukti Transaksi. | [#16][katalog] |

---

## 10. QRIS

Alur QRIS: **QRIS Scanner → Pembayaran QRIS → Konfirmasi QRIS → Masukkan PIN → Transfer Berhasil**.

### 10.1 QRIS Scanner

<img src="./images/qris-scanner.png" alt="QRIS Scanner" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, tombol Flash dan galeri ada di dalam area kamera, dan pilihan **Kode QR** dan **QRIS Tap** tampil sebagai ikon di bagian bawah.*

**Fungsi.** Simulasi pemindaian QR merchant. Aplikasi belum memakai kamera sungguhan. Merchant yang tersedia adalah 3 merchant sintetis di aplikasi.

**Cara menggunakan.**
1. Dari Beranda, ketuk tombol **QRIS** di dock.
2. Ketuk bingkai QR untuk memilih merchant pertama (KOPI KENANGAN KEMANG), atau ketuk **Kode QR** untuk memilih dari panel **Pilih QR Merchant Simulasi**.
3. Tombol kilat menyalakan atau mematikan ikon flash (simulasi). **QRIS Tap** membuka merchant pertama. Banner lintas negara menampilkan Coming Soon.

**API yang digunakan.** Tidak ada.

---

### 10.2 Pembayaran QRIS

<img src="./images/qris-pembayaran.png" alt="Pembayaran QRIS" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, voucher dipilih lewat tombol **Gunakan Voucher Diskon**, dan sumber dana tampil sebagai kartu berisi saldo.*

**Fungsi.** Mengisi nominal pembayaran QRIS, memilih voucher diskon, dan memilih sumber dana.

**Cara menggunakan.**
1. Periksa nama, PAN, dan lokasi merchant.
2. Isi nominal dengan keypad (minimal Rp1.000).
3. Ketuk **Gunakan Voucher Diskon** untuk memilih voucher di panel **Pilih Voucher QRIS**, atau pilih **Tanpa Voucher**.
4. Ketuk kartu sumber dana untuk mengganti rekening. Ikon mata menampilkan saldo.
5. Ketuk **Selesai** untuk membuka Konfirmasi QRIS, lalu lanjutkan ke PIN.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/accounts`, `/promos?placement=dashboard`, `/ewallets/summary` | Saat halaman dibuka, untuk sumber dana (biasanya dari cache) | [#6][katalog], [#8][katalog], [#7][katalog] |
| GET | `/assistant/rewards` | Saat halaman dibuka, untuk daftar voucher berstatus tersedia | [#21][katalog] |

Eksekusi pembayaran terjadi di layar PIN melalui `POST /qris/pay` ([§8.5](#85-masukkan-pin)).

> **Perhatian (mode Live).** `POST /qris/pay` di backend masih `STUB` yang selalu mengembalikan 503 `FEATURE_MAINTENANCE`. Pembayaran QRIS akan selalu gagal di layar PIN. Lihat [§13](#13-ketidaksesuaian-fe-dan-backend).

---

## 11. Sahabat Wondr (NARA)

### 11.1 Chat Sahabat Wondr

<img src="./images/sahabat-wondr-chat.png" alt="Chat Sahabat Wondr" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Gambar memakai contoh nominal besar sehingga muncul peringatan nominal tidak wajar. Di aplikasi, percakapan baru juga diawali sapaan NARA dan daftar contoh perintah. Kartu tombol menu (lihat di bawah) belum ada di desain Figma.*

**Fungsi.** Asisten keuangan berbasis bahasa Indonesia santai. Di mode Live, NARA bisa:

- menyiapkan draf **transfer** ("transfer ke Andi 50rb"),
- menyiapkan draf **isi e-wallet** ("isi GoPay 100rb"),
- menjawab **pertanyaan mutasi** ("bulan ini aku habis berapa buat makan?", "pengeluaran minggu lalu", "pengeluaran tahun ini"),
- menganalisis **pengeluaran yang membengkak** ("kenapa pengeluaran bulan ini bengkak?"),
- menampilkan **progres quest** ("cek progres quest aku"),
- **mencarikan menu** yang letaknya tidak kamu tahu ("kartu kreditku di mana?", "mau lihat portofolio"). NARA membalas dengan maksimal 3 tombol **Buka …** dan tidak pindah layar sendiri. Ketik "menu" atau ketuk chip **Lihat semua menu** untuk melihat semua 13 menu yang bisa dibuka.

Kalau penerima tidak ditemukan, cukup balas nama yang benar ("siti" atau "maksudnya siti"); nominal yang sudah disebut tetap dipakai. Cukup ketik "tf", lalu jawab nama dan nominal satu per satu. Kalau nominal yang diketik tidak terbaca ("3000s"), NARA bertanya ulang. Kalau tidak jelas kamu mau mengirim uang atau melihat data ("cek transfer minggu lalu"), NARA bertanya "Maksud kamu mau transfer uang atau lihat mutasi?"; balas "transfer" atau "mutasi", atau abaikan dan ketik perintah lain. Riwayat transfer juga bisa ditanya langsung: "kapan terakhir aku transfer ke siti", "siapa yang terakhir kirim uang ke aku", "riwayat transfer ke siti bulan lalu". Kalau kamu bingung dengan satu transaksi, sebut nominalnya: "potongan 50rb ini apa" atau "yang masuk 400rb dari siapa". Biaya, batas, dan cara transfer atau top-up juga bisa ditanya: "biaya transfer ke bank lain berapa", "minimal isi gopay berapa". Draf isi e-wallet bisa diubah nominalnya dengan membalas "jadi 70rb". E-wallet milik orang lain, e-wallet yang belum didukung (DANA, ShopeePay), dan pindah dana antar rekening sendiri dijawab "belum bisa", bukan dibuatkan draf.

Menu yang masih "Segera hadir" di aplikasi (TapCash, Bayar & Beli, Virtual Account, Transfer Luar Negeri, Lifestyle) dijawab jujur "belum tersedia", tanpa tombol.

Di mode Mock, NARA juga bisa bayar tagihan, split bill, scan struk, dan jadwal transfer rutin. Uang hanya berpindah setelah pengguna memeriksa draf di layar Konfirmasi dan memasukkan PIN.

**Cara membuka.** Tombol NARA di dock Beranda, **Tanya NARA** di kartu NARA, kartu GoPay di Top-up kamu, notifikasi, atau tombol di Profil Sahabat dan wondr Wrapped.

**Elemen header.** Tombol kembali, avatar NARA (membuka AI Privacy Vault), ikon profil (Profil Sahabat), ikon trofi (Quest & Reward), dan ikon mulai percakapan baru.

**Cara menggunakan.**
1. Ketuk salah satu contoh di **Mulai dari salah satu ini**, atau ketik perintah di kolom "Contoh: transfer ke Andi 50rb" lalu kirim.
2. NARA menjawab dengan teks dan, bila relevan, kartu aksi:

   | Kartu | Aksi pengguna |
   |---|---|
   | Draf transfer | Periksa, lalu ketuk **Lanjut ke konfirmasi** untuk membuka layar Konfirmasi, lalu PIN |
   | Pilih penerima (nama mirip atau lebih dari satu) | Ketuk **Pilih** pada kandidat yang benar |
   | Penerima tidak ditemukan | Ketuk **Tambah penerima baru** untuk membuka Transfer ke Penerima Baru |
   | Saldo tidak cukup | Pilih rekening di **Pakai rekening lain**. NARA memproses ulang perintah terakhir. |
   | Draf isi e-wallet / pilih e-wallet | Pilih akun e-wallet, lalu ketuk **Lanjut ke konfirmasi** untuk membuka Konfirmasi Top-up, lalu PIN |
   | E-wallet belum tersambung | Ketuk **Sambungin {e-wallet}** untuk membuka Sambungkan E-wallet |
   | Hasil mutasi | Ketuk transaksi untuk membuka Transaksi per Kategori |
   | Anomali pengeluaran | Ketuk kategori untuk membuka Transaksi per Kategori |
   | Progres quest | Ketuk **Terima Quest** atau **Klaim Reward**, atau tombol **Lihat n badge dan m voucher** untuk membuka Quest & Reward |
   | Menu (tombol **Buka …**) | Ketuk tombol untuk membuka layar yang dicari, misalnya Kartu Kredit atau Riwayat Transaksi |

3. **Kalau perintahnya belum lengkap**, cukup jawab bagian yang kurang:
   - "tf ke moci" → NARA menanyakan nominal → balas "200rb" saja.
   - "transfer 200rb" → NARA menanyakan penerima → balas "ke moci" atau "moci".
   - NARA mengingat bagian yang sudah disebut selama 5 menit di percakapan yang sama.
   - Angka tanpa satuan ("200") tidak ditebak. NARA akan meminta ditulis "200rb" atau "200.000".
   - Gaya bahasa sehari-hari juga dikenali, misalnya "kirimin andi 50rb" (tanpa "ke"), "1jt 500rb", "50 rebu", dan "isi go pay 100rb".
4. Chip saran di bawah jawaban terakhir mengirim pertanyaan lanjutan, atau membuka Quest & Reward dan wondr Wrapped.
5. Jika terjadi timeout atau jaringan putus, NARA menampilkan pesan dan tombol coba lagi.
6. Ketuk ikon mulai percakapan baru untuk menghapus percakapan dan memulai sesi baru.

**Catatan.**
- Percakapan tetap ada saat pengguna pindah ke layar Konfirmasi dan kembali, tetapi dihapus saat logout.
- Hanya satu pesan diproses pada satu waktu.
- Contoh perintah di awal chat memakai nama penerima dan e-wallet milik pengguna sendiri.
- NARA memahami perintah dengan aturan bahasa dan model kecil yang berjalan di server NARA sendiri. Pesan tidak dikirim ke layanan AI cloud. Uang tetap hanya berpindah setelah pengguna memeriksa layar Konfirmasi dan memasukkan PIN.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| POST | `/assistant/chat` | Setiap pesan terkirim: ketik manual, contoh perintah, chip saran, memilih kandidat penerima, mengganti sumber dana, memilih e-wallet, mencari menu, dan menjawab pertanyaan nominal/penerima. Timeout 20 detik. Pengecualian: "menu" dan chip **Lihat semua menu** dijawab langsung oleh aplikasi tanpa API. | [#17][katalog] · [§5.5][kontrak] |
| GET | `/transfers/recipients?tab=recent&q=` dan `?tab=saved&q=` | Saat chat dibuka, untuk menyusun contoh perintah | [#11][katalog] |
| GET | `/ewallets/summary` | Saat chat dibuka, untuk menyusun contoh perintah | [#7][katalog] |
| GET | `/assistant/recurring` | Saat chat dibuka, untuk banner jadwal rutin | [#40][katalog] |
| GET | `/assistant/rewards` | Saat chat dibuka, untuk progres quest di kartu | [#21][katalog] |
| POST | `/assistant/quests/{questId}/accept` | Tombol **Terima Quest** di kartu quest | [#22][katalog] |
| POST | `/assistant/quests/{questId}/claim` | Tombol **Klaim Reward** di kartu quest | [#23][katalog] |

Eksekusi transfer dan top-up dari chat terjadi di layar PIN (`POST /transfers/execute` atau `POST /assistant/topup-bill/execute`, lihat [§8.5](#85-masukkan-pin)).

**Endpoint yang hanya terpanggil di mode Mock.** Di mode Live, pintu masuk fitur-fitur ini disembunyikan, sehingga endpoint berikut tidak dipanggil.

| Method | Endpoint | Fitur | TSD |
|---|---|---|---|
| POST | `/assistant/split-bill` | Buat split bill | [#42][katalog] (`STUB` 503) |
| POST | `/assistant/split-bill/scan-receipt` | Scan struk untuk split bill | [#43][katalog] (`STUB` 503) |
| POST | `/assistant/recurring` | Simpan jadwal rutin | [#41][katalog] (`STUB` 503) |
| POST | `/assistant/recurring/{id}/prepare` | Tombol **Bayar** di banner jadwal rutin | Tidak ada di backend |
| DELETE | `/assistant/recurring/{id}` | Hapus jadwal di banner jadwal rutin | Tidak ada di backend |

---

### 11.2 Input Suara

<img src="./images/sahabat-wondr-voice.png" alt="Input Suara" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, tombol utamanya **Selesai Rekam** dan batas durasi 30 detik tampil di samping timer.*

**Fungsi.** Memberi perintah ke NARA dengan suara.

**Cara menggunakan.**
1. Buka input suara dengan salah satu cara: tahan tombol NARA di dock, ketuk ikon mikrofon di kartu NARA, atau ketuk tombol mikrofon di kolom chat saat kolom masih kosong.
2. Izinkan akses mikrofon bila diminta. Jika ditolak, muncul **Izin Mikrofon Diperlukan** dengan tombol **Coba Lagi**.
3. Ucapkan perintah. Durasi rekaman maksimal 30 detik.
4. Ketuk **Stop & Kirim** (mode Live). Di mode Mock, ketuk **Selesai Rekam**, lalu pilih contoh transkrip atau ketik ulang kalimatnya.
5. Transkrip muncul sebagai pesan pengguna, lalu NARA menjawab seperti chat biasa.

**API yang digunakan.** Alur dua langkah, dengan cadangan satu langkah.

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| POST | `/assistant/voice/transcribe` | Langkah 1: setelah rekaman dikirim. Body `multipart/form-data` berisi `audio`, `sessionId`, `durationSec`. Timeout 35 detik. | [#18][katalog] |
| POST | `/assistant/chat` | Langkah 2: transkrip dikirim sebagai pesan chat | [#17][katalog] · [§5.5][kontrak] |
| POST | `/assistant/voice` | Cadangan: hanya jika langkah 1 mengembalikan 404 atau 501 | [#19][katalog] |

Audio diubah menjadi teks oleh layanan speech-to-text (Whisper) lalu dibuang, tidak disimpan di server. Pemahaman perintahnya tetap dilakukan NARA di server sendiri.

---

### 11.3 Profil Sahabat

<img src="./images/profil-sahabat.png" alt="Profil Sahabat" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Gambar menampilkan halaman penuh sampai bagian paling bawah. Tampilan di aplikasi hampir sama.*

**Fungsi.** Profil RPG pengguna: level, kelas finansial, XP kebiasaan sehat, streak, rak pajangan 3 badge, dan koleksi pencapaian.

**Cara menggunakan.**
1. Dari Beranda, ketuk avatar atau **Profil & Wrapped**.
2. Lihat level, kelas finansial, bar XP, dan streak.
3. Di **Rak Pajangan Badge (3 Slot)**, ketuk slot untuk membuka panel **Pilih Badge untuk Slot n**. Pilih badge yang sudah terbuka, atau ketuk **Kosongkan Slot Ini**. Badge yang dipajang tampil di header Beranda.
4. Di **Koleksi Pencapaian**, saring badge dengan chip Semua, Hemat, Disiplin, Growth, atau Sosial.
5. Tombol di bawah:
   - **Buka wondr Wrapped** membuka wondr Wrapped.
   - **AI Privacy Vault (Kontrol UU PDP)** membuka AI Privacy Vault.
   - **Cari Quest Baru di Sahabat Wondr** membuka chat dengan perintah "Cek progres quest aku".
6. Tombol **Quest & Voucher** di kanan atas membuka Quest & Reward.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/assistant/rewards` | Saat halaman dibuka | [#21][katalog] |
| PUT | `/assistant/profile/badges` | Setiap kali badge di slot diganti atau dikosongkan. Body `{"pinnedBadgeIds":[...]}`, maksimal 3. | [#25][katalog] |

---

### 11.4 Quest dan Reward

<img src="./images/quest-reward.png" alt="Quest dan Reward" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, tab Quest diawali kartu **Target tercapai**, lalu tawaran quest dengan tombol **Terima Quest**.*

**Fungsi.** Dompet gamifikasi: daftar quest, badge, dan voucher.

**Cara menggunakan.**
1. Buka dari tombol Misi di kartu NARA, notifikasi, ikon trofi di chat, Profil Sahabat, atau Transfer Berhasil.
2. Tab **Quest**: ketuk **Terima Quest** untuk mengaktifkan quest yang ditawarkan, atau **Klaim Reward** untuk mengambil hadiah quest yang sudah memenuhi syarat.
   - **Quest hemat** (batas pengeluaran, misalnya "makan maks. Rp300rb minggu ini"): hadiahnya baru bisa diklaim **setelah periodenya selesai** dan pengeluaranmu tetap di bawah batas. Selama periode berjalan tombolnya bertuliskan **Klaim setelah periode selesai**. Pengeluaran dihitung sejak quest ditawarkan, jadi menerima quest belakangan tidak menghapus belanja sebelumnya.
   - **Quest aktivitas** (misalnya "3 transaksi rutin"): hadiah bisa langsung diklaim begitu target tercapai, termasuk sesudah periodenya lewat. Transaksi setelah periode berakhir tidak dihitung.
   - Quest yang periodenya lewat tanpa memenuhi syarat (atau tidak pernah diterima) ditandai **Sudah berakhir** tanpa tombol.
   - XP yang didapat selalu tetap (150 XP per quest, +25 XP bila badge terbuka), tidak dipengaruhi besar nominal belanja.
3. Tab **Badge**: lihat badge yang terbuka dan progres badge yang masih terkunci. **Atur & Pajang 3 Badge di Profil** membuka Profil Sahabat.
4. Tab **Voucher**: ketuk **Pakai Saat Bayar QRIS** untuk membuka Pembayaran QRIS dengan voucher tersebut sudah terpilih. Voucher yang lewat masa berlakunya bertuliskan **Kedaluwarsa** dan tidak bisa dipakai.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/assistant/rewards` | Saat halaman dibuka, dan setelah setiap aksi quest | [#21][katalog] |
| POST | `/assistant/quests/{questId}/accept` | Tombol **Terima Quest** | [#22][katalog] |
| POST | `/assistant/quests/{questId}/claim` | Tombol **Klaim Reward** | [#23][katalog] |

Aplikasi menampilkan tombol klaim berdasarkan field `claimable` dari backend, dan label **Sudah berakhir** dari `status = EXPIRED`. Aturan lengkapnya ada di [API_CONTRACT.md](./API_CONTRACT.md) bagian Gamification.

**Catatan.** Tombol **Pakai Saat Bayar QRIS** hanya memilih voucher di aplikasi. Endpoint `POST /assistant/vouchers/{voucherId}/redeem` ([#24][katalog]) tidak dipanggil dari halaman mana pun.

---

### 11.5 wondr Wrapped

<img src="./images/wondr-wrapped.png" alt="wondr Wrapped" width="280">

*Sumber gambar: desain Figma (Hi-Fi). Di aplikasi, slide pertama berjudul "Siap-siap, Nara!" dengan tombol **Bagikan** dan **Selanjutnya** di bagian bawah.*

**Fungsi.** Kilas balik keuangan bulanan dalam format story: aktivitas, kategori terfavorit, jam puncak, partner transfer, daftar teratas, kartu RPG, dan slide bagikan.

**Cara menggunakan.**
1. Buka dari kartu Wrapped di Tab Insight, promo Wrapped di Tab Transaksi, notifikasi, atau Profil Sahabat.
2. Ketuk sisi kanan layar untuk slide berikutnya, sisi kiri untuk slide sebelumnya, atau tahan untuk menjeda.
3. Tombol di beberapa slide membuka halaman terkait: Bukti Transaksi (aktivitas), Transaksi per Kategori (kategori), Rekap Keuanganmu (jam puncak), chat "Transfer ke {partner}" (partner), dan Profil Sahabat (kartu RPG).
4. Di slide terakhir, ketuk **Bagikan ke Story / Unduh**. Opsi **Sembunyikan nominal & nama** aktif secara default, sehingga nominal dan nama partner tidak ikut terbagikan.
5. Jika izin "Agregasi Kebiasaan & wondr Wrapped" dimatikan di AI Privacy Vault, atau API mengembalikan error, halaman menampilkan kondisi terkunci.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/assistant/wrapped?period=YYYY-MM` | Saat halaman dibuka (tanpa retry otomatis) | [#32][katalog] |
| GET | `/assistant/privacy` | Saat halaman dibuka, untuk mengecek izin Wrapped | [#33][katalog] |

---

### 11.6 AI Privacy Vault

<img src="./images/ai-privacy-vault.png" alt="AI Privacy Vault" width="280">

*Sumber gambar: aplikasi versi web, mode Mock.*

**Fungsi.** Kontrol izin pemrosesan data oleh AI sesuai UU PDP No. 27/2022, penghapusan memori asisten, dan log audit persetujuan.

**Cara menggunakan.**
1. Buka dari avatar NARA di header chat, atau tombol **AI Privacy Vault** di Profil Sahabat.
2. Di **Izin Pemrosesan Data AI**, aktifkan atau matikan:
   - **Analisis Anomali Pengeluaran**
   - **Agregasi Kebiasaan & wondr Wrapped**
   - **Personalisasi Quest & Voucher Hemat**
3. Untuk menghapus memori, ketuk **Bersihkan Memori & Preferensi AI**, lalu konfirmasi dengan **Ya, Bersihkan Memori AI**. Saldo dan riwayat transaksi tidak berubah.
4. Lihat riwayat perubahan izin di **Log Audit Persetujuan**.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | TSD |
|---|---|---|---|
| GET | `/assistant/privacy` | Saat halaman dibuka | [#33][katalog] |
| PUT | `/assistant/privacy` | Setiap kali toggle izin diubah (hanya field yang berubah). Setelah sukses, data Wrapped dimuat ulang. | [#34][katalog] |
| POST | `/assistant/privacy/clear-memory` | Saat **Ya, Bersihkan Memori AI** diketuk. Setelah sukses, highlight insight dimuat ulang. | [#35][katalog] |

---

## 12. Matriks Endpoint per Halaman

Daftar ini memuat semua endpoint yang dipanggil aplikasi mobile di mode Live. Endpoint admin (`/admin/**`) dipakai portal web admin dan tidak dipanggil dari aplikasi mobile. Pemetaannya ada di [USER_GUIDE_WEB.md §12](./USER_GUIDE_WEB.md#12-matriks-endpoint-per-halaman).

| TSD | Method | Endpoint | Halaman yang memanggil |
|---|---|---|---|
| [#1][katalog] | POST | `/auth/login` | Login |
| [#2][katalog] | POST | `/auth/biometric` | Login |
| [#3][katalog] | POST | `/auth/biometric/enroll` | Login (setelah login PIN) |
| [#4][katalog] | POST | `/auth/refresh` | Semua halaman (otomatis) |
| [#5][katalog] | POST | `/auth/logout` | Beranda (ikon keluar), logout idle |
| [#6][katalog] | GET | `/accounts` | Beranda (Transaksi, Insight), Rekap Keuanganmu, Portfolio, Semua Rekening, Info Rekening, Detail Transfer, Top-up E-wallet, Pembayaran QRIS, prefetch chat |
| [#7][katalog] | GET | `/ewallets/summary` | Beranda (Transaksi, Insight), Rekap Keuanganmu, Portfolio, Semua Rekening, Detail Transfer, Sambungkan E-wallet, Top-up E-wallet, Pembayaran QRIS, Chat |
| [#8][katalog] | GET | `/promos` | Pre-Login (`prelogin`); halaman yang memakai data rekening (`dashboard`) |
| [#9][katalog] | GET | `/growth/overview` | Beranda (Growth), Portfolio, Dana Pensiun |
| [#10][katalog] | GET | `/transfers/banks` | Transfer ke Penerima Baru |
| [#11][katalog] | GET | `/transfers/recipients` | Transfer, Chat |
| [#12][katalog] | POST | `/transfers/recipients` | Transfer (tab Terakhir), Transfer Berhasil |
| [#14][katalog] | POST | `/transfers/inquiry` | Transfer, Transfer ke Penerima Baru |
| [#15][katalog] | POST | `/transfers/execute` | Masukkan PIN |
| [#16][katalog] | GET | `/transactions/history` | Bukti Transaksi, Filter Transaksi, Info Rekening |
| [#17][katalog] | POST | `/assistant/chat` | Chat, Input Suara |
| [#18][katalog] | POST | `/assistant/voice/transcribe` | Input Suara |
| [#19][katalog] | POST | `/assistant/voice` | Input Suara (cadangan) |
| [#20][katalog] | POST | `/assistant/topup-bill/execute` | Masukkan PIN |
| [#21][katalog] | GET | `/assistant/rewards` | Beranda, Notifikasi, Chat, Profil Sahabat, Quest & Reward, Pembayaran QRIS |
| [#22][katalog] | POST | `/assistant/quests/{questId}/accept` | Chat, Quest & Reward |
| [#23][katalog] | POST | `/assistant/quests/{questId}/claim` | Chat, Quest & Reward |
| [#25][katalog] | PUT | `/assistant/profile/badges` | Profil Sahabat |
| [#26][katalog] | GET | `/insights/highlight` | Beranda (Insight), Insight Buat Kamu |
| [#27][katalog] | POST | `/insights/highlight/{id}/feedback` | Insight Buat Kamu |
| [#28][katalog] | GET | `/insights/recap` | Beranda (Insight), Rekap Keuanganmu |
| [#29][katalog] | GET | `/insights/recap/categories/{categoryCode}` | Transaksi per Kategori |
| [#30][katalog] | GET | `/insights/recap/settings` | Pengaturan Rekap |
| [#31][katalog] | PUT | `/insights/recap/settings` | Pengaturan Rekap |
| [#32][katalog] | GET | `/assistant/wrapped` | wondr Wrapped |
| [#33][katalog] | GET | `/assistant/privacy` | Beranda (Notifikasi), wondr Wrapped, AI Privacy Vault |
| [#34][katalog] | PUT | `/assistant/privacy` | AI Privacy Vault |
| [#35][katalog] | POST | `/assistant/privacy/clear-memory` | AI Privacy Vault |
| [#40][katalog] | GET | `/assistant/recurring` | Beranda (Notifikasi), Chat, prefetch chat |
| [#44][katalog] | POST | `/qris/pay` | Masukkan PIN (pembayaran QRIS) |
| [#45][katalog] | POST | `/ewallets/{providerCode}/link` | Sambungkan E-wallet (halaman verifikasi) |
| [#46][katalog] | POST | `/ewallets/{providerCode}/unlink` | Beranda (tahan kartu e-wallet) |
| [#47][katalog] | POST | `/assistant/topup-bill/inquiry` | Top-up E-wallet |

**Endpoint backend yang tidak dipanggil aplikasi mobile:** `DELETE /transfers/recipients/{recipientId}` ([#13][katalog]), `POST /assistant/vouchers/{voucherId}/redeem` ([#24][katalog]), endpoint `compat` mode Mock ([#41][katalog]–[#43][katalog]), dan semua endpoint `/admin/**`.

---

## 13. Ketidaksesuaian FE dan Backend

Temuan dari pencocokan kode FE (`nara/src/services/api/endpoints.ts` dan pemanggilnya) dengan controller backend terbaru di folder `nara-services`.

| No | Temuan | Dampak ke pengguna | Saran |
|---|---|---|---|
| 1 | **Sudah ditangani: endpoint suara aktif kembali.** `POST /assistant/voice/transcribe` dan `POST /assistant/voice` sudah aktif lagi di `AssistantController`, sesuai yang dipanggil FE dan tercantum di TSD §5.4 (#18, #19). | Input suara berfungsi di mode Live bila STT dikonfigurasi (`NARA_AI_STT_*`). Tanpa konfigurasi, backend menjawab 503 dan NARA meminta pengguna mengetik. | — |
| 2 | **Pembayaran QRIS masih `STUB`.** `POST /qris/pay` selalu 503 `FEATURE_MAINTENANCE`, tetapi FE tidak menyembunyikan alur QRIS di mode Live. | Pengguna bisa memilih merchant, mengisi nominal, dan memasukkan PIN, lalu transaksi gagal di langkah terakhir. | Sembunyikan tombol QRIS dan tombol voucher QRIS di mode Live, atau tampilkan Coming Soon sebelum pengguna mengisi PIN. |
| 3 | **Bukti Transaksi sudah dipaginasi di backend, FE belum.** `GET /transactions/history` kini menerima `page` dan `size` (default 50, maks 200) dan mengembalikan `pagination`. FE tidak mengirim parameter tersebut dan tidak memuat halaman berikutnya. TSD §5.7 masih menyebut endpoint ini belum dipaginasi. | Bila satu filter berisi lebih dari 50 transaksi, hanya 50 pertama yang tampil. | Tambahkan infinite scroll di FE yang membaca `pagination`. Perbarui TSD §5.7. |
| 4 | **Endpoint jadwal rutin yang tidak ada di backend.** FE punya `DELETE /assistant/recurring/{id}` dan `POST /assistant/recurring/{id}/prepare`. Backend tidak punya keduanya. | Tidak terasa di mode Live, karena `GET /assistant/recurring` selalu mengembalikan list kosong sehingga banner jadwal tidak muncul. | Tandai di kontrak sebagai fitur Mock saja, atau hapus dari `realApiService` sampai backend siap. |
| 5 | **Redeem voucher tidak pernah dipanggil.** Backend dan FE API client sama-sama punya `POST /assistant/vouchers/{voucherId}/redeem`, tetapi tidak ada layar yang memanggilnya. Tombol **Pakai Saat Bayar QRIS** hanya memilih voucher di aplikasi. | Status voucher tidak pernah berubah menjadi `USED` di backend. Saat ini tertutup oleh temuan 2. | Tentukan siapa yang menandai voucher terpakai: backend saat memproses `/qris/pay` dengan `voucherId`, atau FE dengan memanggil redeem setelah pembayaran sukses. |
| 6 | **Hapus penerima tidak tersedia di FE.** Backend punya `DELETE /transfers/recipients/{recipientId}`, tetapi FE tidak punya method API maupun UI. Tautan **Ubah** di halaman Transfer menampilkan Coming Soon. | Penerima tersimpan tidak bisa dihapus dari aplikasi. | Tambahkan aksi hapus di mode **Ubah**, atau catat sebagai di luar cakupan MVP. |
| 7 | **Pencarian penerima memanggil API di setiap ketikan.** Kolom pencarian di halaman Transfer mengirim `GET /transfers/recipients?q=` setiap kali isinya berubah, tanpa jeda (debounce). | Banyak request untuk satu pencarian. Belum ada rate limit di endpoint ini. | Tambahkan debounce sekitar 300 ms di FE. |

Catatan lain yang sudah tercatat di TSD dan berdampak pada perilaku layar: feedback highlight tidak persisten (R-22, §6.1), tanggal mulai periode rekap belum dipakai (N-14, §6.4), dan field `intentHint` yang dikirim FE pada chat belum dipakai backend (N-20).

---

## 14. Checklist Screenshot

Semua 30 gambar di folder `docs/images/` sudah terisi, dari dua sumber:

- **Desain Figma (29 gambar).** Dirender dari file ekspor `NARA Sahabat Wondr - Hi-Fi.fig` (14 Desember 2026), halaman "03 · Hi-Fi Screens" pada file Figma [NARA Sahabat Wondr - Hi-Fi](https://www.figma.com/design/NBAAt8g5hgDagc1JnkBLhp/NARA-Sahabat-Wondr---Hi-Fi?node-id=1-2776). Ukuran 2x (lebar 780 px). Beberapa gambar lebih tinggi dari layar ponsel karena frame-nya menampilkan halaman yang di-scroll, misalnya Rekap Keuanganmu, Detail Transfer, dan Profil Sahabat.
- **Aplikasi versi web (1 gambar).** AI Privacy Vault belum punya frame di Figma, jadi gambarnya diambil dengan Playwright dari build web aplikasi (`npx expo export --platform web`) dalam mode Mock, dengan viewport 390 x 844 pt dan skala 2x.

**Cara render gambar Figma.** Frame dibaca langsung dari file `.fig` lalu digambar ulang dengan HTML/SVG memakai font Plus Jakarta Sans. Hasilnya sudah dicocokkan dengan render resmi Figma untuk 16 frame dan hampir identik. Perbedaan kecil yang mungkin muncul ada pada lebar teks atau pemenggalan baris, karena teks digambar oleh browser.

**Desain Figma dan aplikasi yang sudah jadi.** Di banyak halaman, tata letak atau isi desain Figma berbeda dari aplikasi, misalnya Login PIN, Tab Insight, Dana Pensiun, Detail Transfer, dan QRIS. Langkah penggunaan di dokumen ini tetap mengikuti aplikasi, dan perbedaannya ditulis di bawah setiap gambar.

**Halaman tanpa gambar.** Info Rekening (§7.4), Sambungkan E-wallet (§8.7), Top-up E-wallet (§8.8), dan Konfirmasi Top-up (§8.9) belum punya frame di Figma maupun screenshot. Bila ditambahkan, simpan di `docs/images/` dan ganti baris "Belum ada gambar" di bagian masing-masing.

**Mengganti gambar.** Untuk mengganti gambar mana pun, timpa file di `docs/images/` dengan **nama file yang sama**, lalu sesuaikan keterangan sumber di bawah gambarnya. Kolom "Cara menuju halaman" di bawah bisa dipakai sebagai panduan.

| Selesai | File | Halaman | Sumber | Cara menuju halaman dan kondisi yang direkomendasikan |
|---|---|---|---|---|
| [x] | `splash.png` | Splash | Figma | Buka aplikasi dari kondisi tertutup |
| [x] | `pre-login.png` | Pre-Login | Figma | Tunggu splash selesai |
| [x] | `login-pin.png` | Login PIN dan Biometrik | Figma | Ketuk Login (layar ini anti-screenshot di perangkat) |
| [x] | `beranda-tab-transaksi.png` | Beranda — Tab Transaksi | Figma | Setelah login, tab default; tampilkan saldo |
| [x] | `beranda-tab-insight.png` | Beranda — Tab Insight | Figma | Ketuk tab Insight |
| [x] | `beranda-tab-growth.png` | Beranda — Tab Growth | Figma | Ketuk tab Growth |
| [x] | `notifikasi-pintar.png` | Notifikasi Pintar | Figma | Ketuk Notifikasi di header |
| [x] | `insight-detail.png` | Insight Buat Kamu | Figma | Tab Insight, ketuk kartu Highlight |
| [x] | `rekap-detail.png` | Rekap Keuanganmu | Figma | Tab Insight, ketuk Selengkapnya |
| [x] | `transaksi-per-kategori.png` | Transaksi per Kategori | Figma | Rekap Keuanganmu, ketuk satu kategori |
| [x] | `pengaturan-rekap.png` | Pengaturan Rekap | Figma | Rekap Keuanganmu, ketuk ikon roda gigi |
| [x] | `portfolio.png` | Portfolio Kamu | Figma | Tab Transaksi, ketuk Lihat Portfolio |
| [x] | `semua-rekening.png` | Semua Rekening | Figma | Tab Transaksi, ketuk Lihat Semua |
| [x] | `dana-pensiun.png` | Dana Pensiun | Figma | Tab Growth, ketuk kartu aset |
| [x] | `transfer-hub.png` | Transfer | Figma | Tab Transaksi, ketuk Transfer; tab Tersimpan berisi data |
| [x] | `transfer-penerima-baru.png` | Transfer ke Penerima Baru | Figma | Transfer, ketuk Penerima Baru; bank dan nomor rekening terisi |
| [x] | `transfer-detail.png` | Detail Transfer | Figma | Pilih penerima; isi nominal, misalnya Rp50.000 |
| [x] | `transfer-konfirmasi.png` | Konfirmasi | Figma | Detail Transfer, ketuk Lanjut; buka rincian |
| [x] | `verifikasi-pin.png` | Masukkan PIN | Figma | Konfirmasi, ketuk Transfer Sekarang, isi 2 digit PIN (layar ini anti-screenshot di perangkat) |
| [x] | `transfer-berhasil.png` | Transfer Berhasil | Figma | Selesaikan transfer dengan PIN benar |
| [x] | `bukti-transaksi.png` | Bukti Transaksi | Figma | Header Beranda, ketuk Bukti Transaksi |
| [x] | `filter-transaksi.png` | Filter Transaksi | Figma | Bukti Transaksi, ketuk ikon filter; buka beberapa bagian |
| [x] | `qris-scanner.png` | QRIS Scanner | Figma | Beranda, ketuk tombol QRIS di dock |
| [x] | `qris-pembayaran.png` | Pembayaran QRIS | Figma | QRIS Scanner, ketuk bingkai QR; isi nominal |
| [x] | `sahabat-wondr-chat.png` | Chat Sahabat Wondr | Figma | Kirim "transfer ke {nama penerima tersimpan} 50rb" sampai kartu draf muncul |
| [x] | `sahabat-wondr-voice.png` | Input Suara | Figma | Tahan tombol NARA saat merekam (mode Mock bila endpoint suara belum aktif) |
| [x] | `profil-sahabat.png` | Profil Sahabat | Figma | Ketuk avatar di header Beranda |
| [x] | `quest-reward.png` | Quest dan Reward | Figma | Kartu NARA, ketuk Misi; tab Quest |
| [x] | `wondr-wrapped.png` | wondr Wrapped | Figma | Tab Insight, ketuk kartu wondr Wrapped; slide pertama |
| [x] | `ai-privacy-vault.png` | AI Privacy Vault | Aplikasi (web) | Chat, ketuk avatar NARA di header |

[tsd-api]: ./TECHNICAL_SPECIFICATION.md#5-spesifikasi-api
[katalog]: ./TECHNICAL_SPECIFICATION.md#54-katalog-endpoint
[kontrak]: ./TECHNICAL_SPECIFICATION.md#55-kontrak-endpoint-kritis
