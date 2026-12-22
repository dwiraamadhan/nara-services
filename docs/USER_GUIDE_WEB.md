# Panduan Pengguna NARA Admin — Portal Web

| Item | Keterangan |
|---|---|
| Aplikasi | NARA Admin Portal (`alp-nara-web-app`), React 19 + Vite, khusus akun berperan `ADMIN` |
| Backend | `nara-services` (Spring Boot), base URL `/api/v1` |
| Pembaca | Admin BNI, QA, penguji, dan tim produk |
| Tanggal | 15 Desember 2026 |
| Sumber pemetaan API | Kode FE `alp-nara-web-app/src` (`api/adminApi.ts`, `features/*/queries.ts`, `pages/*`, `components/organisms/*`) dan controller backend `nara-services/src/main/java/id/bni/nara/module/admin/controller` serta `module/auth/controller` |
| Detail kontrak API | [TECHNICAL_SPECIFICATION.md §5 Spesifikasi API][tsd-api] dan [API_CONTRACT.md §6.J Web Admin Portal][api-j] |
| Panduan terkait | Aplikasi mobile nasabah: [USER_GUIDE.md](./USER_GUIDE.md) |

---

## Daftar Isi

1. [Tentang Dokumen Ini](#1-tentang-dokumen-ini)
2. [Peta Navigasi Portal](#2-peta-navigasi-portal)
3. [Perilaku Umum di Semua Halaman](#3-perilaku-umum-di-semua-halaman)
4. [Masuk ke Portal Admin](#4-masuk-ke-portal-admin)
5. [Beranda](#5-beranda)
6. [Bank & Transfer](#6-bank--transfer)
7. [E-Wallet](#7-e-wallet)
8. [Badge](#8-badge)
9. [Quest](#9-quest)
10. [Nasabah](#10-nasabah)
11. [Audit Trail](#11-audit-trail)
12. [Matriks Endpoint per Halaman](#12-matriks-endpoint-per-halaman)
13. [Fitur tanpa Endpoint Backend Khusus](#13-fitur-tanpa-endpoint-backend-khusus)
14. [Ketidaksesuaian FE, Backend, dan Dokumen](#14-ketidaksesuaian-fe-backend-dan-dokumen)
15. [Checklist Gambar](#15-checklist-gambar)

---

## 1. Tentang Dokumen Ini

Dokumen ini menjelaskan setiap halaman portal web Admin NARA: fungsi halaman, langkah penggunaan, dan daftar API backend yang dipanggil halaman tersebut. Portal ini dipakai Admin BNI untuk mengatur katalog yang tampil di aplikasi mobile nasabah (bank, metode transfer, e-wallet, badge, quest) dan untuk operasional (status akun nasabah, audit). Panduan untuk aplikasi mobile nasabah ada di [USER_GUIDE.md](./USER_GUIDE.md).

Detail request, response, dan kode error **tidak** ditulis ulang di sini. Setiap endpoint ditautkan ke sumber kontraknya.

**Cara membaca tabel API.** Setiap halaman punya tabel dengan kolom berikut.

| Kolom | Arti |
|---|---|
| Method | HTTP method |
| Endpoint | Path setelah `/api/v1` |
| Kapan dipanggil | Aksi atau kondisi di layar yang memicu panggilan |
| Referensi | Nomor baris di [Katalog Endpoint TSD §5.4][katalog] bila ada, dan subbagian [API_CONTRACT.md §6.J][api-j]. Katalog TSD baru memuat 4 dari 21 endpoint admin, jadi sebagian besar endpoint hanya merujuk ke API_CONTRACT (lihat [§14](#14-ketidaksesuaian-fe-backend-dan-dokumen)). |

Semua endpoint di dokumen ini ditelusuri langsung dari `src/api/adminApi.ts` dan pemanggilnya, lalu dicocokkan dengan controller backend. Tidak ada pemetaan yang ditebak. Bila sebuah keterangan disimpulkan dari alur kode dan belum diuji ke backend yang berjalan, keterangannya ditandai *(disimpulkan)*.

**Mode mock dan backend asli.** Portal punya dua mode yang diatur di `.env.local` portal:

- `VITE_USE_MOCK` tidak diisi atau bernilai selain `false` (default): portal memakai API palsu (MSW) di browser dengan data contoh. Perubahan tersimpan di memori dan kembali ke data awal saat halaman di-refresh.
- `VITE_USE_MOCK=false` dan `VITE_API_BASE_URL=http://localhost:8080/api/v1`: portal memanggil `nara-services`. Tabel API di dokumen ini berlaku untuk mode ini.

**Akun demo** (sama di mock dan seed backend): Admin `admin.bni@example.com`, PIN `654321`. Akun nasabah `nara.demo@example.com` (PIN `123456`) bisa dipakai untuk mencoba penolakan login.

**Tentang gambar.** Semua 8 gambar di dokumen ini dirender dari desain Figma portal web (file ekspor `UI-Web.fig`, bagian "High Fidelity Website Admin"). Desain di beberapa halaman sedikit berbeda dari portal yang sudah jadi. Langkah dan tombol di dokumen ini mengikuti portal, dan perbedaannya dicatat tepat di bawah gambar. Figma web belum punya frame untuk form dan dialog, jadi bagian itu dijelaskan dengan teks. Rinciannya ada di [§15](#15-checklist-gambar).

---

## 2. Peta Navigasi Portal

Semua halaman selain Masuk berada di dalam kerangka yang sama: sidebar di kiri dan area konten di kanan. Menu sidebar dibagi menjadi tiga kelompok.

```mermaid
flowchart TD
  LOGIN["Masuk<br/>/masuk"] -->|"akun ADMIN"| HOME["Beranda<br/>/"]
  LOGIN -->|"akun CUSTOMER"| TOLAK["Ditolak:<br/>Akun tidak memiliki hak akses Admin"]

  subgraph KATALOG["Katalog untuk nasabah"]
    BANK["Bank & transfer<br/>/bank"]
    EW["E-wallet<br/>/e-wallet"]
    BADGE["Badge<br/>/badge"]
    QUEST["Quest<br/>/quest"]
  end

  subgraph OPS["Operasional"]
    USERS["Nasabah<br/>/nasabah"]
    AUDIT["Audit trail<br/>/audit"]
  end

  HOME --> KATALOG
  HOME --> OPS
  HOME -->|"Lihat audit trail"| AUDIT
  QUEST -.->|"pilihan reward"| BADGE
  HOME -->|"Keluar (sidebar)"| LOGIN
```

| Menu sidebar | Rute | Judul halaman | Bagian |
|---|---|---|---|
| Beranda | `/` | Beranda | [§5](#5-beranda) |
| Bank & transfer | `/bank` | Bank & Metode Transfer | [§6](#6-bank--transfer) |
| E-wallet | `/e-wallet` | E-Wallet Provider | [§7](#7-e-wallet) |
| Badge | `/badge` | Katalog Badge RPG | [§8](#8-badge) |
| Quest | `/quest` | Template Quest Dual-Track | [§9](#9-quest) |
| Nasabah | `/nasabah` | Manajemen Nasabah | [§10](#10-nasabah) |
| Audit trail | `/audit` | Audit Trail Keamanan | [§11](#11-audit-trail) |

Di bagian bawah sidebar ada kartu akun (nama dan email Admin) dengan tombol **Keluar**.

---

## 3. Perilaku Umum di Semua Halaman

Perilaku berikut berlaku di seluruh portal dan tidak diulang di setiap halaman.

| Perilaku | Keterangan |
|---|---|
| Halaman terlindungi | Semua halaman selain Masuk butuh sesi Admin. Tanpa sesi, portal membuka halaman Masuk, lalu kembali ke halaman semula setelah login berhasil. |
| Sesi per tab | Sesi disimpan di `sessionStorage`. Sesi bertahan saat halaman di-refresh dan berakhir saat tab ditutup. Saat halaman di-refresh, portal menampilkan "Memulihkan sesi…" sambil menukar refresh token. |
| Perpanjang sesi otomatis | Jika API mengembalikan 401, portal memanggil `POST /auth/refresh` satu kali (dipakai bersama oleh request yang berjalan paralel), lalu mengulang request. Jika refresh gagal, sesi dihapus dan halaman Masuk menampilkan "Sesi Anda telah berakhir. Silakan masuk kembali." |
| Akun Admin dikunci | Jika API mengembalikan 403 `NARA-4011` (akun admin dikunci atau ditutup), sesi langsung berakhir. |
| Header otomatis | Setiap request membawa `Authorization: Bearer <token>`, `X-Device-Id`, dan `X-Request-Id`. |
| Cache data | Data dianggap segar selama 30 detik. Data yang lebih lama dimuat ulang saat halaman dibuka lagi atau saat tab browser kembali aktif. Setelah Admin menyimpan perubahan, daftar terkait, Audit Trail, dan angka Beranda ditandai usang sehingga dimuat ulang saat dibuka. |
| Pesan error | Kode error backend (`NARA-xxxx`) diterjemahkan ke Bahasa Indonesia. Error per field (misalnya kode duplikat 409 `NARA-4024`) tampil di bawah field form. Jika data gagal dimuat, kartu menampilkan pesan error dengan tombol **Coba lagi**. |
| Simpan perubahan | Pada form ubah, tombol simpan baru aktif setelah ada isian yang berubah. Kode (bank, provider, badge, quest) terkunci saat mengubah data. |
| Tidak ada hapus | Data katalog tidak bisa dihapus. Untuk menyembunyikannya dari aplikasi nasabah, matikan switch **Aktif**. Datanya tetap tersimpan. |
| Halaman tidak ditemukan | URL yang tidak dikenal membuka halaman "tidak ditemukan" di dalam kerangka portal. |

**API lintas halaman**

| Method | Endpoint | Kapan dipanggil | Referensi |
|---|---|---|---|
| POST | `/auth/refresh` | Saat halaman di-refresh dan masih ada sesi di tab ini, dan otomatis saat access token kedaluwarsa (401) | [#4][katalog] · [§5.5][kontrak] · [API §A][api-auth] |
| POST | `/auth/logout` | Tombol **Keluar** di sidebar. Jika server tidak terjangkau, sesi lokal tetap dihapus. | [#5][katalog] · [API §A][api-auth] |

---

## 4. Masuk ke Portal Admin

<img src="./images/web/login.png" alt="Masuk ke Portal Admin" width="720">

*Sumber gambar: desain Figma (UI-Web, Hi-Fi). Di portal, label field pertama adalah "Email" dengan contoh `nama@bni.co.id`. Petunjuk akun demo dan tombol **Isi otomatis** hanya muncul di mode mock. Gelembung sapaan NARA di panel kiri hanya ada di desain, dan teks di bawah tombol Masuk berbeda.*

**Fungsi.** Login Admin dengan email dan PIN 6 digit. Hanya akun berperan `ADMIN` yang boleh masuk. Panel kiri (judul, maskot, dan daftar hal yang bisa diatur) tampil di layar lebar saja.

**Cara menggunakan.**
1. Isi **Email** akun Admin.
2. Isi **PIN 6 digit**. Di mode mock, klik **Isi otomatis** untuk mengisi akun Admin demo.
3. Klik **Masuk**.
4. Jika berhasil, portal membuka Beranda, atau halaman yang tadinya ingin dibuka.
5. Jika gagal, pesan error tampil di atas tombol Masuk dan kolom PIN dikosongkan. Contoh:
   - Email atau PIN salah. Pesan menyebutkan sisa percobaan.
   - PIN terkunci setelah 3 kali salah. Pesan menyebutkan kapan bisa dicoba lagi.
   - Akun nasabah (`CUSTOMER`): "Akun tidak memiliki hak akses Admin."

**Validasi form.** Email wajib dan harus berformat email. PIN harus tepat 6 digit angka.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | Referensi |
|---|---|---|---|
| POST | `/auth/login` | Klik **Masuk** setelah validasi form lolos. Body `{email, pin, deviceId}`. | [#1][katalog] · [§5.5][kontrak] · [API §A][api-auth] · [§J.8][api-j8] |
| POST | `/auth/logout` | Langsung setelah login bila akun bukan `ADMIN`, memakai access token dari respons login, supaya sesi yang terlanjur dibuat backend dicabut | [#5][katalog] · [API §A][api-auth] |

> Backend menerima login akun `CUSTOMER` karena endpoint login dipakai bersama aplikasi mobile. Penolakan akun nasabah dilakukan di portal (aturan R1), lihat [§13](#13-fitur-tanpa-endpoint-backend-khusus).

---

## 5. Beranda

<img src="./images/web/beranda.png" alt="Beranda" width="720">

*Sumber gambar: desain Figma (UI-Web, Hi-Fi). Di portal, catatan kartu Akun Terkunci berbunyi "… PIN terkunci · … akun dikunci", dan label di kartu AI Routing berbunyi "… selesai di Tier-0". Nama event `ADMIN_USER_STATUS` di desain tercatat di backend sebagai `ADMIN_STATUS_UPDATED`.*

**Fungsi.** Ringkasan kondisi layanan untuk Admin: angka nasabah dan transaksi, distribusi routing AI NARA Chat, volume per kategori, jumlah master data, dan aksi Admin terbaru.

**Cara menggunakan.**
1. Baca sapaan, tanggal, dan ringkasan harian di bagian atas, misalnya jumlah item katalog baru hari ini dan quest yang belum diterbitkan.
2. Pilih periode **Hari ini**, **7 hari**, atau **30 hari** (default 30 hari). Kartu angka, AI Routing Telemetry, Volume per Kategori, dan Master Data Aktif mengikuti periode ini.
3. Baca empat kartu angka utama:
   - **Total Nasabah**, dengan perubahan dibanding bulan lalu.
   - **Akun Terkunci**, dipecah menjadi PIN terkunci dan akun dikunci.
   - **Volume Transaksi**, dengan jumlah transaksi.
   - **Quest Aktif / Selesai**, dengan jumlah template aktif.
4. Di **AI Routing Telemetry**, lihat porsi permintaan NARA Chat per tier (Tier-0, Tier-1, Tier-2), jumlah permintaan, dan rata-rata latensi.
5. Di **Master Data Aktif**, lihat jumlah bank, e-wallet, badge, dan quest yang aktif dan nonaktif.
6. Di **Aktivitas Admin Terbaru**, lihat lima aksi Admin terakhir. Klik **Lihat audit trail** untuk membuka [Audit Trail](#11-audit-trail).
7. Jika salah satu kartu gagal dimuat, klik **Coba lagi** pada kartu tersebut.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | Referensi |
|---|---|---|---|
| GET | `/admin/analytics/overview?period=` | Saat halaman dibuka dan saat periode diganti. Nilai `period`: `TODAY`, `LAST_7_DAYS`, `LAST_30_DAYS`. Dipakai untuk ringkasan harian, kartu angka, Volume per Kategori, dan Master Data Aktif. | [#36][katalog] · [§J.1][api-j1] |
| GET | `/admin/ai/routing-metrics?period=` | Saat halaman dibuka dan saat periode diganti | [#37][katalog] · [§J.1][api-j1] · [§J.8][api-j8] |
| GET | `/admin/audit/security-events?page=0&size=50` | Saat halaman dibuka. Portal mengambil 50 event terbaru dari semua jenis, lalu menampilkan 5 event `ADMIN_*` teratas. | [#38][katalog] · [§J.1][api-j1] |

> Jam di bagian atas memakai waktu browser dan diperbarui setiap menit tanpa memanggil API.

---

## 6. Bank & Transfer

<img src="./images/web/bank-transfer.png" alt="Bank & Metode Transfer" width="720">

*Sumber gambar: desain Figma (UI-Web, Hi-Fi). Kalimat deskripsi di bagian atas berbeda di portal, dan catatan `POST /transfers/inquiry` di samping judul Metode Transfer hanya ada di desain. Isi kartu metode dan tabel bank sama.*

**Fungsi.** Mengatur biaya dan batas nominal tiga metode transfer (Sesama BNI `INTERNAL`, BI-FAST `BI_FAST`, Transfer Online `REALTIME_ONLINE`) dan daftar bank tujuan transfer. Bank yang aktif langsung muncul sebagai tujuan transfer di aplikasi nasabah. Home bank BNI (`009`) tidak bisa dinonaktifkan.

**Cara menggunakan.**

*Mengubah biaya dan batas metode transfer*
1. Pada kartu metode, klik **Ubah biaya & batas**.
2. Isi **Biaya** (0 berarti gratis), **Nominal minimum**, dan **Nominal maksimum**. Atur switch **Metode aktif** bila perlu. Metode nonaktif tidak bisa dipilih nasabah saat transfer.
3. Klik **Simpan**.

*Mencari dan menyaring bank*
1. Ketik kode, nama pendek, nama resmi, atau BIC di kolom **Cari kode atau nama bank**.
2. Pilih filter **Semua**, **Aktif**, atau **Nonaktif**.
3. Pencarian dan filter berjalan langsung di browser tanpa memanggil API lagi.

*Menambah bank*
1. Klik **Tambah Bank** di kanan atas.
2. Isi form, lalu klik **Tambah bank**.

*Mengubah atau menonaktifkan bank*
1. Klik **Ubah** pada baris bank.
2. Ubah isian, lalu klik **Simpan perubahan**. Untuk menyembunyikan bank dari aplikasi nasabah, matikan switch **Aktif**.

**Isian form.**

| Form | Field | Aturan |
|---|---|---|
| Metode transfer | Biaya | Rupiah bulat, 0 sampai Rp100.000 |
| | Nominal minimum | Minimal Rp1 |
| | Nominal maksimum | Lebih besar dari minimum, maksimal Rp1.000.000.000 |
| Bank | Kode bank | Tepat 3 digit angka, harus unik. Terkunci saat diubah. |
| | Nama pendek | Wajib, maksimal 40 karakter. Tampil di aplikasi, misalnya "Bank Jago". |
| | Nama resmi bank | Wajib, maksimal 100 karakter |
| | BIC / SWIFT | Opsional, 8 atau 11 huruf atau angka |
| | Mendukung BI-FAST, Mendukung Transfer Online | Switch |
| | Aktif | Switch. Terkunci untuk home bank. |

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | Referensi |
|---|---|---|---|
| GET | `/admin/transfer-methods` | Saat halaman dibuka (tiga kartu metode) | [§J.2][api-j2] |
| PUT | `/admin/transfer-methods/{methodCode}` | Klik **Simpan** di form Ubah biaya & batas | [§J.2][api-j2] |
| GET | `/admin/banks` | Saat halaman dibuka, tanpa parameter (pencarian dan filter dilakukan di browser) | [§J.2][api-j2] |
| POST | `/admin/banks` | Klik **Tambah bank** di form. Kode yang sudah dipakai ditolak 409 `NARA-4024`. | [§J.2][api-j2] |
| PUT | `/admin/banks/{bankCode}` | Klik **Simpan perubahan** di form Ubah | [§J.2][api-j2] |

---

## 7. E-Wallet

<img src="./images/web/e-wallet.png" alt="E-Wallet Provider" width="720">

*Sumber gambar: desain Figma (UI-Web, Hi-Fi). Kalimat deskripsi di bagian atas sedikit berbeda di portal. Ringkasan, kartu provider, dan tombol sama.*

**Fungsi.** Mengatur provider e-wallet yang bisa ditautkan nasabah: warna brand, biaya admin, rentang nominal top-up, dan alias yang dikenali NARA Chat (misalnya "top up gopay"). Provider aktif tampil lebih dulu, lalu provider nonaktif.

**Cara menggunakan.**
1. Baca ringkasan di atas daftar: jumlah provider aktif, nonaktif, dan total akun nasabah yang tertaut.
2. Untuk menambah provider, klik **Tambah Provider**, isi form, lalu simpan.
3. Untuk mengubah provider, klik **Ubah provider** pada kartunya, ubah isian, lalu simpan.
4. Untuk menambah alias, ketik alias di kolom **Alias NARA Chat**, lalu tekan Enter atau koma. Satu alias tidak boleh dipakai dua provider. Jika bentrok, pesan menyebutkan provider pemiliknya.
5. Untuk menyembunyikan provider dari aplikasi nasabah dan NARA Chat, matikan switch **Aktif**.

**Isian form.**

| Field | Aturan |
|---|---|
| Kode provider | 2 sampai 20 huruf kapital, angka, atau garis bawah, misalnya `SHOPEEPAY`. Harus unik dan terkunci saat diubah. |
| Nama provider | Wajib, maksimal 40 karakter |
| Biaya admin | Rupiah bulat, 0 sampai Rp100.000 |
| Top-up minimum / maksimum | Minimum minimal Rp1. Maksimum lebih besar dari minimum dan paling besar Rp1.000.000.000. |
| Alias NARA Chat | Minimal satu alias, setiap alias minimal 2 karakter. Dikirim ke backend sebagai `aliasesCsv`. |
| Warna brand | Format hex, misalnya `#00AA13` |
| Aktif | Switch |

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | Referensi |
|---|---|---|---|
| GET | `/admin/ewallet-providers` | Saat halaman dibuka. Ringkasan dihitung dari daftar ini (`linkedAccountCount`). | [§J.3][api-j3] |
| POST | `/admin/ewallet-providers` | Simpan form Tambah Provider. Kode atau alias duplikat ditolak 409 `NARA-4024`. | [§J.3][api-j3] |
| PUT | `/admin/ewallet-providers/{providerCode}` | Simpan form Ubah | [§J.3][api-j3] |

---

## 8. Badge

<img src="./images/web/badge.png" alt="Katalog Badge RPG" width="720">

*Sumber gambar: desain Figma (UI-Web, Hi-Fi). Di portal, checkbox **Tampilkan badge nonaktif** juga menampilkan jumlah badge nonaktif.*

**Fungsi.** Mengatur katalog badge RPG per tier (Bronze, Silver, Gold). Badge aktif muncul di aplikasi nasabah dan bisa dijadikan hadiah quest. Form punya pratinjau kartu badge yang berubah langsung saat diisi.

**Cara menggunakan.**
1. Pilih filter tier **Semua tier**, **Bronze**, **Silver**, atau **Gold**.
2. Centang **Tampilkan badge nonaktif** untuk ikut menampilkan badge nonaktif. Lihat catatan di [§14 no. 1](#14-ketidaksesuaian-fe-backend-dan-dokumen).
3. Untuk menambah badge, klik **Tambah Badge**, isi form, lalu simpan.
4. Untuk mengubah badge, klik **Ubah** pada kartunya, ubah isian, lalu simpan.

**Isian form.**

| Field | Aturan |
|---|---|
| Kode badge | 3 sampai 32 huruf kapital, angka, atau garis bawah, diawali huruf, misalnya `HEMAT_CHAMPION`. Harus unik dan terkunci saat diubah. |
| Nama badge | Wajib, maksimal 40 karakter |
| Deskripsi syarat | Wajib, maksimal 160 karakter. Tampil di aplikasi nasabah. |
| Ikon | Pilih satu dari daftar ikon |
| Tier | `BRONZE`, `SILVER`, atau `GOLD` |
| Kategori | `HEMAT`, `DISIPLIN`, `SOSIAL`, atau `GROWTH` |
| Target | 1 sampai 1.000, yaitu berapa kali syarat harus terpenuhi |
| Bonus XP | 0 sampai 500, default 25 |
| Aktif | Switch. Badge nonaktif tidak bisa didapat nasabah baru dan tidak bisa dijadikan hadiah quest. |

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | Referensi |
|---|---|---|---|
| GET | `/admin/badges` | Saat halaman dibuka, tanpa parameter. Filter tier dan badge nonaktif dilakukan di browser. | [§J.4][api-j4] |
| POST | `/admin/badges` | Simpan form Tambah Badge | [§J.4][api-j4] |
| PUT | `/admin/badges/{badgeCode}` | Simpan form Ubah. Setelah berhasil, daftar quest juga dimuat ulang karena badge tampil sebagai reward quest. | [§J.4][api-j4] |

---

## 9. Quest

<img src="./images/web/quest.png" alt="Template Quest Dual-Track" width="720">

*Sumber gambar: desain Figma (UI-Web, Hi-Fi). Di desain, kolom Status dan Aksi terpotong di tepi frame. Di portal, kolom tersebut tampil berisi tombol **Ubah** dan **Terbitkan**. Durasi tampil di kolom Tipe & target, bukan kolom sendiri. Peringatan RSK-04 tampil di dalam form Buat/Ubah Quest, bukan di halaman.*

**Fungsi.** Mengelola template quest dual-track untuk nasabah: **batas hemat** (`SPEND_CAP`, belanja tidak melewati batas) atau **jumlah aktivitas** (`ACTION_COUNT`, melakukan transaksi tertentu sejumlah kali). Hadiah quest selalu voucher, dan badge boleh ditambahkan. XP tidak pernah dihitung dari besar nominal belanja (aturan anti-konsumtif RSK-04).

**Cara menggunakan.**

*Membaca statistik dan daftar*
1. Baca kartu statistik: **Template aktif**, lalu jumlah quest nasabah berstatus **OFFERED**, **ACTIVE**, dan **CLAIMED**.
2. Di tabel, kolom **Adopsi** menampilkan bar OFFERED, ACTIVE, dan CLAIMED per template. Template yang belum pernah diterbitkan menampilkan "Belum diterbitkan".

*Membuat atau mengubah quest*
1. Klik **Buat Quest**, atau **Ubah** pada baris quest.
2. Pilih tipe quest. Field target menyesuaikan: **Batas pengeluaran** untuk batas hemat, **Jumlah transaksi** untuk jumlah aktivitas.
3. Isi reward voucher (wajib) dan pilih badge (opsional), lalu simpan.
4. Mengubah template tidak mengubah quest yang sudah terkirim ke nasabah.

*Menerbitkan quest*
1. Klik **Terbitkan** pada baris quest. Tombol ini nonaktif bila quest nonaktif.
2. Baca dialog konfirmasi. Quest hanya dikirim ke nasabah yang mengizinkan personalisasi quest (UU PDP). Nasabah yang menolak dilewati.
3. Klik **Terbitkan**. Untuk quest yang sudah pernah terbit, dialog menampilkan waktu terbit terakhir dan tombolnya **Terbitkan ulang**. Terbit ulang hanya menjangkau nasabah yang belum pernah menerima.
4. Toast menampilkan jumlah terkirim, dilewati (opt-out), dan yang sudah pernah menerima.

**Isian form.**

| Field | Aturan |
|---|---|
| Kode quest | Diawali `QST_`, lalu huruf kapital, angka, atau garis bawah. Terkunci saat diubah. |
| Nama quest | Wajib, maksimal 60 karakter. Tampil di aplikasi nasabah. |
| Deskripsi | Opsional, maksimal 300 karakter |
| Tipe quest | `SPEND_CAP` (batas hemat) atau `ACTION_COUNT` (jumlah aktivitas) |
| Kategori | Pilih dari daftar kategori transaksi, misalnya `FOOD_BEVERAGE`, `TRANSPORT`, `SHOPPING` |
| Batas pengeluaran | Khusus `SPEND_CAP`: Rp1.000 sampai Rp100.000.000 |
| Jumlah transaksi | Khusus `ACTION_COUNT`: 1 sampai 100 kali |
| Durasi | 1 sampai 365 hari |
| Badge | Opsional. Badge nonaktif tidak bisa dipilih, kecuali sudah terpasang di quest ini. |
| Judul voucher | Wajib, maksimal 60 karakter |
| Nilai voucher | Wajib, Rp1 sampai Rp1.000.000 |
| Cakupan merchant | Opsional, maksimal 60 karakter |
| Aktif | Switch. Quest nonaktif tidak bisa diterbitkan. |

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | Referensi |
|---|---|---|---|
| GET | `/admin/quests` | Saat halaman dibuka. Statistik dihitung dari `stats` setiap template. | [§J.5][api-j5] |
| GET | `/admin/badges` | Saat halaman dibuka, untuk nama badge di kolom Reward dan pilihan badge di form | [§J.4][api-j4] |
| POST | `/admin/quests` | Simpan form Buat Quest (template baru belum terbit) | [§J.5][api-j5] |
| PUT | `/admin/quests/{id}` | Simpan form Ubah | [§J.5][api-j5] |
| POST | `/admin/quests/{id}/publish` | Klik **Terbitkan** atau **Terbitkan ulang** di dialog konfirmasi | [§J.5][api-j5] |

---

## 10. Nasabah

<img src="./images/web/nasabah.png" alt="Manajemen Nasabah" width="720">

*Sumber gambar: desain Figma (UI-Web, Hi-Fi). Di portal, ID pengguna tampil di bawah email, bukan di kolom sendiri, dan kolom Aksi tampil utuh. Baris akun Admin yang sedang login bertuliskan "Akun Anda".*

**Fungsi.** Mencari nasabah, lalu mengunci akun, mengaktifkan akun, atau membuka blokir PIN. Setiap aksi wajib disertai alasan, dan alasan tersebut tercatat di Audit Trail bersama ID Admin.

**Cara menggunakan.**
1. Ketik nama, email, atau ID pengguna di kolom pencarian. Portal mencari setelah Anda berhenti mengetik sekitar 0,3 detik.
2. Pilih chip filter **Semua**, **Aktif**, **Terkunci**, **Ditutup**, atau **PIN terkunci**. Setiap chip menampilkan jumlah pengguna.
3. Pindah halaman dengan navigasi di bawah tabel (20 pengguna per halaman).
4. Pilih aksi pada baris nasabah:
   - **Buka blokir PIN**: hanya muncul bila PIN sedang terkunci. Nasabah bisa langsung mencoba PIN lagi tanpa menunggu.
   - **Kunci akun**: nasabah tidak bisa masuk, dan semua sesinya diakhiri.
   - **Aktifkan**: muncul untuk akun yang terkunci. Nasabah bisa masuk dan bertransaksi lagi.
5. Isi **Alasan** di dialog konfirmasi (minimal 5 karakter), lalu klik tombol konfirmasi.

**Aturan aksi.**
- Aksi hanya tersedia untuk akun `CUSTOMER` yang belum ditutup. Akun `ADMIN` bertuliskan "Tidak ada aksi", dan akun sendiri bertuliskan "Akun Anda".
- Backend juga menolak perubahan pada akun sendiri (400) dan pada akun `ADMIN` lain (403 `NARA-4004`).

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | Referensi |
|---|---|---|---|
| GET | `/admin/users?q=&status=&page=&size=20` | Saat halaman dibuka, saat pencarian berubah, saat chip filter dipilih, dan saat pindah halaman | [§J.6][api-j6] |
| GET | `/admin/users/status-counts` | Saat halaman dibuka, untuk angka di chip filter | [§J.6][api-j6] |
| PATCH | `/admin/users/{userId}/status` | Klik tombol konfirmasi di dialog aksi. Body: buka blokir PIN `{status: <status saat ini>, unlockPin: true, reason}`, kunci `{status: "LOCKED", unlockPin: false, reason}`, aktifkan `{status: "ACTIVE", unlockPin: false, reason}`. | [#39][katalog] · [§J.6][api-j6] |

---

## 11. Audit Trail

<img src="./images/web/audit-trail.png" alt="Audit Trail Keamanan" width="720">

*Sumber gambar: desain Figma (UI-Web, Hi-Fi). Di portal, kolom Request ID diganti kolom **IP**, dan ada kolom **Detail** untuk membuka rincian. Periode default di portal adalah **7 hari**. Nama event `LOGIN_FAILED_FORBIDDEN` dan `ADMIN_USER_STATUS_UPDATED` di desain tidak ada di backend. Nama yang dipakai backend adalah `LOGIN_FAILED` dan `ADMIN_STATUS_UPDATED`.*

**Fungsi.** Menampilkan log `SECURITY_EVENTS` yang hanya bisa ditambah (append-only): login, PIN, logout, perubahan consent privasi, dan semua aksi Admin. Catatan tidak bisa diubah atau dihapus. Detail perubahan aksi Admin ditampilkan sebagai nilai sebelum dan sesudah.

**Cara menggunakan.**
1. Saring dengan **Jenis event** (daftar semua tipe event), **User ID** (misalnya `usr_7f21a9`), dan periode **Hari ini**, **7 hari**, atau **30 hari**. "Hari ini" dihitung mulai pukul 00.00 WIB.
2. Jumlah event yang cocok tampil di kanan atas tabel.
3. Klik tombol panah di kolom **Detail** untuk membuka rincian event. Untuk `ADMIN_STATUS_UPDATED`, kolom Ringkasan juga menampilkan nasabah yang diubah.
4. Pindah halaman dengan navigasi di bawah tabel (20 event per halaman).
5. Klik **Ekspor CSV** untuk mengunduh semua event yang sesuai filter aktif, bukan hanya halaman yang sedang tampil. File bernama `audit-trail-<tanggal-jam>.csv` dan bisa dibuka langsung di Excel.

**API yang digunakan.**

| Method | Endpoint | Kapan dipanggil | Referensi |
|---|---|---|---|
| GET | `/admin/audit/security-events?eventType=&userId=&from=&page=&size=20` | Saat halaman dibuka, saat filter diganti (User ID setelah jeda 0,3 detik), dan saat pindah halaman. `from` diisi awal periode dalam format ISO-8601. | [#38][katalog] · [§J.1][api-j1] · [§J.7][api-j7] |
| GET | `/admin/audit/security-events?…&page=N&size=100` | Klik **Ekspor CSV**. Dipanggil berulang untuk setiap halaman sampai semua event terambil, lalu CSV disusun di browser. | [#38][katalog] · [§J.1][api-j1] |

> Membuka rincian event tidak memanggil API karena datanya sudah ada di respons daftar.

---

## 12. Matriks Endpoint per Halaman

Portal web memanggil 24 endpoint: 3 endpoint `/auth/*` dan semua 21 endpoint `/admin/**`. Semua endpoint ini sudah ada di controller backend. Aplikasi mobile tidak memanggil endpoint `/admin/**` (lihat [USER_GUIDE.md §12](./USER_GUIDE.md#12-matriks-endpoint-per-halaman)).

| TSD | Method | Endpoint | Halaman yang memanggil | API_CONTRACT |
|---|---|---|---|---|
| [#1][katalog] | POST | `/auth/login` | Masuk | [§A][api-auth] |
| [#4][katalog] | POST | `/auth/refresh` | Semua halaman (pemulihan sesi dan otomatis saat 401) | [§A][api-auth] |
| [#5][katalog] | POST | `/auth/logout` | Sidebar (Keluar), Masuk (menolak akun CUSTOMER) | [§A][api-auth] |
| [#36][katalog] | GET | `/admin/analytics/overview` | Beranda | [§J.1][api-j1] |
| [#37][katalog] | GET | `/admin/ai/routing-metrics` | Beranda | [§J.1][api-j1] |
| [#38][katalog] | GET | `/admin/audit/security-events` | Beranda (aktivitas terbaru), Audit Trail (daftar dan ekspor CSV) | [§J.1][api-j1] |
| [#39][katalog] | PATCH | `/admin/users/{userId}/status` | Nasabah | [§J.6][api-j6] |
| belum ada | GET | `/admin/transfer-methods` | Bank & Transfer | [§J.2][api-j2] |
| belum ada | PUT | `/admin/transfer-methods/{methodCode}` | Bank & Transfer | [§J.2][api-j2] |
| belum ada | GET | `/admin/banks` | Bank & Transfer | [§J.2][api-j2] |
| belum ada | POST | `/admin/banks` | Bank & Transfer | [§J.2][api-j2] |
| belum ada | PUT | `/admin/banks/{bankCode}` | Bank & Transfer | [§J.2][api-j2] |
| belum ada | GET | `/admin/ewallet-providers` | E-Wallet | [§J.3][api-j3] |
| belum ada | POST | `/admin/ewallet-providers` | E-Wallet | [§J.3][api-j3] |
| belum ada | PUT | `/admin/ewallet-providers/{providerCode}` | E-Wallet | [§J.3][api-j3] |
| belum ada | GET | `/admin/badges` | Badge, Quest | [§J.4][api-j4] |
| belum ada | POST | `/admin/badges` | Badge | [§J.4][api-j4] |
| belum ada | PUT | `/admin/badges/{badgeCode}` | Badge | [§J.4][api-j4] |
| belum ada | GET | `/admin/quests` | Quest | [§J.5][api-j5] |
| belum ada | POST | `/admin/quests` | Quest | [§J.5][api-j5] |
| belum ada | PUT | `/admin/quests/{id}` | Quest | [§J.5][api-j5] |
| belum ada | POST | `/admin/quests/{id}/publish` | Quest | [§J.5][api-j5] |
| belum ada | GET | `/admin/users` | Nasabah | [§J.6][api-j6] |
| belum ada | GET | `/admin/users/status-counts` | Nasabah | [§J.6][api-j6] |

"belum ada" berarti endpoint tersebut belum tercantum di katalog TSD §5.4 (lihat [§14 no. 3](#14-ketidaksesuaian-fe-backend-dan-dokumen)).

**Endpoint backend yang tidak dipanggil portal web:** `POST /auth/biometric` dan `POST /auth/biometric/enroll` (khusus aplikasi mobile), serta semua endpoint nasabah di luar `/admin/**`.

---

## 13. Fitur tanpa Endpoint Backend Khusus

Semua halaman portal web memanggil endpoint yang sudah ada di backend. Tidak ada halaman yang fiturnya bergantung pada endpoint yang belum dibuat. Fitur berikut berjalan di browser atau memakai endpoint umum, dan perlu diketahui penguji.

| Fitur | Halaman | Cara kerja saat ini | Catatan |
|---|---|---|---|
| Ekspor CSV | Audit Trail | Portal memanggil `GET /admin/audit/security-events` berulang kali (100 event per halaman), lalu menyusun CSV di browser | API_CONTRACT [§J.8][api-j8] mencatat ekspor CSV audit sebagai "belum tersedia" di backend. Untuk rentang 30 hari dengan banyak event, ekspor bisa memicu banyak request. |
| Penolakan akun nasabah | Masuk | Portal memeriksa `user.role` setelah login berhasil, lalu memanggil `POST /auth/logout` untuk akun selain `ADMIN` | Backend tetap menerima login `CUSTOMER` karena endpoint dipakai bersama aplikasi mobile ([§J.8][api-j8]) |
| Pencarian dan filter bank | Bank & Transfer | Disaring di browser dari daftar lengkap | Backend sebenarnya mendukung `q` dan `isActive`, tetapi portal tidak mengirimnya |
| Filter tier dan badge nonaktif | Badge | Disaring di browser dari daftar yang dimuat | Backend mendukung `tier` dan `includeInactive`, tetapi portal tidak mengirimnya. Lihat [§14 no. 1](#14-ketidaksesuaian-fe-backend-dan-dokumen). |
| Tombol Isi otomatis akun demo | Masuk | Hanya ada di mode mock dan tidak ikut build untuk backend asli | |
| Jam dan sapaan | Beranda | Waktu browser, diperbarui setiap menit | |

---

## 14. Ketidaksesuaian FE, Backend, dan Dokumen

Temuan dari pencocokan kode portal (`alp-nara-web-app/src/api` dan pemanggilnya), MSW mock, controller backend di `nara-service-dwi-repo/nara-services`, dan dokumen di folder `docs/`.

| No | Temuan | Dampak ke pengguna | Saran |
|---|---|---|---|
| 1 | **Badge nonaktif tidak pernah dimuat di mode backend asli.** Portal memanggil `GET /admin/badges` tanpa parameter. Backend memakai `includeInactive=false` sebagai default, sedangkan MSW mock menganggap default-nya `true`. | Di mode backend asli, centang **Tampilkan badge nonaktif** tidak menampilkan apa pun. Di halaman Quest, badge nonaktif yang terpasang di quest tampil sebagai kode, bukan nama, dan tidak muncul di pilihan badge. Di mode mock semuanya terlihat normal. | Kirim `includeInactive=true` dari portal (`badgeApi.list`), lalu samakan default di MSW mock dengan backend. |
| 2 | **Aktivitas Admin Terbaru bisa kosong.** Beranda mengambil 50 event terbaru dari semua jenis, lalu menyaring `ADMIN_*` di browser. API_CONTRACT §J menyebut `page=0&size=5`. Filter `eventType` backend hanya mencocokkan satu tipe persis. *(disimpulkan)* | Bila ada lebih dari 50 event login, PIN, atau logout yang lebih baru dari aksi Admin terakhir, kartu menampilkan daftar kosong walaupun aksi Admin ada. | Tambahkan filter prefiks atau kategori event di backend (misalnya `eventTypePrefix=ADMIN_`), lalu minta 5 event saja. |
| 3 | **Katalog TSD §5.4 belum memuat endpoint Web Admin.** Katalog baru memuat 4 endpoint admin (#36 sampai #39). 17 endpoint lain (bank, metode transfer, e-wallet, badge, quest, daftar nasabah, jumlah status) hanya ada di API_CONTRACT §J. Baris #38 juga belum mencantumkan `from`, `to`, `page`, dan `size`, dan #36 serta #37 belum mencantumkan `period`. | Tidak terasa di portal. Pembaca TSD tidak menemukan kontrak sebagian besar halaman portal. | Tambahkan 17 baris endpoint dan parameter baru ke TSD §5.4, dan perbarui §4.11 (FR-ADM). |
| 4 | **TSD tertinggal soal audit aksi Admin.** TSD §4.11 masih menandai FR-ADM-05 sebagai `GAP`, dan katalog event keamanan menyebut ID admin pelaku `ADMIN_STATUS_UPDATED` tidak dicatat. Kode backend kini menyimpan `details.adminUserId`, menolak perubahan akun sendiri (400), dan menolak perubahan akun `ADMIN` lain (403). Katalog event TSD juga belum memuat 10 event katalog (`ADMIN_BANK_*`, `ADMIN_TRANSFER_METHOD_UPDATED`, `ADMIN_EWALLET_*`, `ADMIN_BADGE_*`, `ADMIN_QUEST_*`). | Tidak terasa di portal. Kolom Aktor di Audit Trail sudah benar. | Perbarui status FR-ADM-05 (yang tersisa hanya *maker-checker*), tabel event keamanan, dan R-17 di TSD. |
| 5 | **README portal menyebut status backend yang sudah usang.** README `alp-nara-web-app` (salinan kontrak 8 Desember 2026) menyebut endpoint katalog, `GET /admin/users`, `?period=`, dan paginasi audit masih spesifikasi. Semua endpoint tersebut kini sudah ada di controller backend. | Penguji bisa mengira portal hanya bisa dicoba di mode mock. | Perbarui bagian "Pindah ke backend asli" di README portal. |
| 6 | **Percobaan masuk akun nasabah tidak tercatat sebagai penolakan.** Desain Audit Trail menampilkan event `LOGIN_FAILED_FORBIDDEN`. Backend tidak punya event tersebut. Karena login `CUSTOMER` sukses di backend lalu langsung di-logout portal, jejaknya berupa `LOGIN_SUCCESS` diikuti `LOGOUT`. *(disimpulkan)* | Admin tidak bisa menyaring percobaan akses portal oleh akun nasabah di Audit Trail. | Bila jejak ini diperlukan, tambahkan penanda klien (misalnya header asal portal) dan event penolakan di backend, atau tolak role yang tidak sesuai langsung di endpoint login khusus admin. |

---

## 15. Checklist Gambar

Semua 8 gambar di folder `docs/images/web/` sudah terisi dari desain Figma.

- **Sumber.** File ekspor `UI-Web.fig` (15 Desember 2026), bagian "High Fidelity Website Admin" di Page 1. File yang sama juga berisi versi Low Fidelity, yang tidak dipakai di dokumen ini.
- **Ukuran.** Lebar 1440 px (skala 1x), sama dengan lebar frame desain. Tinggi gambar mengikuti frame, jadi beberapa halaman lebih tinggi dari satu layar, misalnya Bank & Transfer dan Audit Trail.
- **Cara render.** Frame dibaca langsung dari file `.fig` lalu digambar ulang dengan HTML/SVG memakai font Plus Jakarta Sans, sama seperti gambar di [USER_GUIDE.md](./USER_GUIDE.md#14-checklist-screenshot). Hasilnya sudah diperiksa secara visual. Gambar web belum dicocokkan dengan render resmi Figma, jadi lebar teks atau pemenggalan baris bisa sedikit berbeda.
- **Isi desain.** Di frame Nasabah, label role `ADMIN` memakai warna teks yang sama dengan latarnya, sehingga tulisannya tidak terbaca. Ini berasal dari desain, bukan dari proses render.
- **Form dan dialog.** Figma web belum punya frame untuk form Tambah/Ubah, dialog Terbitkan quest, dan dialog aksi nasabah. Bagian tersebut dijelaskan dengan teks di setiap halaman.

**Mengganti gambar.** Untuk mengganti gambar dengan screenshot portal, timpa file di `docs/images/web/` dengan **nama file yang sama**, lalu sesuaikan keterangan sumber di bawah gambarnya. Kolom "Cara menuju halaman" bisa dipakai sebagai panduan.

| Selesai | File | Halaman | Frame Figma | Cara menuju halaman dan kondisi yang direkomendasikan |
|---|---|---|---|---|
| [x] | `login.png` | Masuk | 01 Login Admin 1 (`1:2481`) | Buka `/masuk` di layar lebar (minimal 1024 px) supaya panel kiri tampil |
| [x] | `beranda.png` | Beranda | 02 Beranda 1 (`1:2612`) | Login sebagai Admin; periode 30 hari |
| [x] | `bank-transfer.png` | Bank & Transfer | 03 Bank dan Transfer 1 (`1:2884`) | Sidebar, Bank & transfer; filter Semua |
| [x] | `e-wallet.png` | E-Wallet | 04 E-wallet Provider 1 (`1:3399`) | Sidebar, E-wallet; ada minimal satu provider nonaktif |
| [x] | `badge.png` | Badge | 05 Katalog Badge 1 (`1:3653`) | Sidebar, Badge; filter Semua tier |
| [x] | `quest.png` | Quest | 06 Template Quest 1 (`1:3994`) | Sidebar, Quest; ada template yang sudah dan belum terbit |
| [x] | `nasabah.png` | Nasabah | 07 Manajemen Nasabah 1 (`1:4365`) | Sidebar, Nasabah; ada nasabah dengan PIN terkunci |
| [x] | `audit-trail.png` | Audit Trail | 08 Audit Trail 1 (`1:5582`) | Sidebar, Audit trail; buka detail satu event Admin |

[tsd-api]: ./TECHNICAL_SPECIFICATION.md#5-spesifikasi-api
[katalog]: ./TECHNICAL_SPECIFICATION.md#54-katalog-endpoint
[kontrak]: ./TECHNICAL_SPECIFICATION.md#55-kontrak-endpoint-kritis
[api-auth]: ./API_CONTRACT.md#a-authentication-5-endpoint
[api-j]: ./API_CONTRACT.md#j-web-admin-portal-21-endpoint--khusus-role_admin
[api-j1]: ./API_CONTRACT.md#j1-analytics--audit-3-endpoint--sudah-ada-diperluas-secara-opsional
[api-j2]: ./API_CONTRACT.md#j2-bank--metode-transfer-5-endpoint
[api-j3]: ./API_CONTRACT.md#j3-provider-e-wallet-3-endpoint
[api-j4]: ./API_CONTRACT.md#j4-badge-3-endpoint
[api-j5]: ./API_CONTRACT.md#j5-quest--terbitkan-4-endpoint
[api-j6]: ./API_CONTRACT.md#j6-nasabah-3-endpoint
[api-j7]: ./API_CONTRACT.md#j7-event-audit-aksi-admin
[api-j8]: ./API_CONTRACT.md#j8-catatan-integrasi-untuk-tim-web-admin-fe
