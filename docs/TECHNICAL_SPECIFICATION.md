# Technical Specification Document (TSD) — NARA Backend (`nara-services`)

> **NARA (*Sahabat Wondr*)** · Asisten finansial berbasis chat dan suara untuk mobile banking wondr by BNI.
> Dokumen ini menjelaskan spesifikasi teknis backend `nara-services` **sebagaimana diimplementasikan** pada baseline kode yang disebut di bawah (*as-is*), sekaligus menetapkan **persyaratan target** (*to-be*) yang wajib dipenuhi sebelum sistem dipakai dengan data nasabah nyata.

---

## 0. Kontrol Dokumen

### 0.1 Identitas dokumen

| Atribut | Nilai |
|---|---|
| ID dokumen | `NARA-TSD-BE-001` |
| Judul | Technical Specification Document — NARA Backend (`nara-services`) |
| Versi | `1.0.0-draft` |
| Status | **Draft untuk review** (belum disetujui) |
| Tanggal | 7 Desember 2026 |
| Klasifikasi | Internal — Confidential (memuat detail keamanan; jangan dibagikan ke luar tim proyek) |
| Sistem | NARA Backend — repositori `nara-services` |
| Baseline kode | Branch `feat/transaction-module`, commit `236686d` (7 Desember 2026), identik dengan `main` pada tanggal yang sama |
| Pemilik dokumen | Tech Lead Backend NARA |
| Penyusun | Tim Backend NARA (draf disusun dengan bantuan Claude dari pembacaan kode dan dokumen proyek) |
| Lokasi | `docs/TECHNICAL_SPECIFICATION.md` |

### 0.2 Riwayat versi

| Versi | Tanggal | Ringkasan perubahan | Oleh |
|---|---|---|---|
| 0.1 | 3 Desember 2026 | Peta modul dan review kode awal (artefak "Peta Modul NARA", 26 temuan) | Tim Backend NARA |
| 1.0.0-draft | 7 Desember 2026 | TSD lengkap pertama berbasis commit `236686d`: arsitektur, modul, API, data, keamanan, NFR, operasional, pengujian, register risiko. Status 26 temuan review diverifikasi ulang terhadap kode terbaru dan 21 temuan baru ditambahkan | Tim Backend NARA |

### 0.3 Persetujuan

Dokumen berstatus *approved* setelah seluruh peran di bawah memberi persetujuan. Perubahan setelah persetujuan wajib menaikkan versi (lihat 0.5).

| Peran | Nama | Keputusan | Tanggal |
|---|---|---|---|
| Tech Lead Backend | | | |
| Product Owner NARA | | | |
| Security Architect / perwakilan CISO | | | |
| Data Protection Officer (DPO) | | | |
| QA Lead | | | |
| DevOps / SRE Lead | | | |

### 0.4 Konvensi penulisan

**Kata kunci normatif.** Mengikuti makna RFC 2119 / RFC 8174:

| Kata kunci | Padanan | Arti |
|---|---|---|
| **WAJIB** / **HARUS** | MUST / SHALL | Persyaratan mutlak |
| **TIDAK BOLEH** | MUST NOT | Larangan mutlak |
| **SEBAIKNYA** | SHOULD | Dianjurkan kuat; penyimpangan harus punya alasan tertulis |
| **BOLEH** | MAY | Opsional |

**Label status implementasi** (dipakai di seluruh dokumen):

| Label | Arti |
|---|---|
| `IMPLEMENTED` | Sudah berjalan di baseline kode dan sesuai persyaratan |
| `PARTIAL` | Sudah ada, tetapi belum memenuhi seluruh persyaratan |
| `GAP` | Persyaratan belum diimplementasikan atau implementasi bertentangan dengan persyaratan |
| `PLANNED` | Di luar cakupan MVP; direncanakan untuk fase berikutnya |
| `STUB` | Endpoint sengaja dibuat sebagai penampung (selalu mengembalikan list kosong atau 503) |

**Penomoran persyaratan.** `FR-<MODUL>-nn` untuk persyaratan fungsional, `NFR-<KATEGORI>-nn` untuk non-fungsional, `SEC-nn` untuk keamanan, `CMP-nn` untuk kepatuhan, `RSK-nn` untuk risiko, `Q-nn` untuk pertanyaan terbuka. Temuan review lama ditulis `R-nn` (nomor 1–26 dari artefak "Peta Modul NARA") dan temuan baru `N-nn`.

**Sumber kebenaran.** Untuk perilaku *as-is*, kode pada baseline di atas adalah acuan. Jika dokumen ini berbeda dengan kode, kode yang benar dan dokumen wajib diperbarui. Untuk perilaku *to-be*, dokumen ini adalah acuan dan kode wajib disesuaikan.

**Bahasa.** Bahasa Indonesia; istilah teknis memakai bahasa Inggris. Nominal dalam Rupiah (IDR); waktu dalam WIB (`Asia/Jakarta`, UTC+07:00) kecuali disebut lain.

### 0.5 Pengelolaan perubahan dokumen

1. Perubahan diajukan lewat pull request yang menyentuh `docs/TECHNICAL_SPECIFICATION.md`, direview minimal oleh Tech Lead Backend.
2. Versi mengikuti Semantic Versioning: **MAJOR** untuk perubahan kontrak API atau skema yang tidak kompatibel, **MINOR** untuk penambahan modul/persyaratan, **PATCH** untuk koreksi.
3. Setiap PR yang mengubah kontrak API, skema database, atau kontrol keamanan **WAJIB** memperbarui bagian terkait di dokumen ini dalam PR yang sama.

### 0.6 Daftar isi

- [0. Kontrol Dokumen](#0-kontrol-dokumen)
- [1. Pendahuluan](#1-pendahuluan)
- [2. Gambaran Sistem](#2-gambaran-sistem)
- [3. Arsitektur](#3-arsitektur)
- [4. Spesifikasi Modul](#4-spesifikasi-modul)
- [5. Spesifikasi API](#5-spesifikasi-api)
- [6. Model Data](#6-model-data)
- [7. Keamanan dan Kepatuhan](#7-keamanan-dan-kepatuhan)
- [8. Penanganan Error](#8-penanganan-error)
- [9. Kebutuhan Non-Fungsional](#9-kebutuhan-non-fungsional)
- [10. Observability](#10-observability)
- [11. Deployment dan Konfigurasi](#11-deployment-dan-konfigurasi)
- [12. Strategi Pengujian](#12-strategi-pengujian)
- [13. Risiko, Isu Terbuka, dan Roadmap](#13-risiko-isu-terbuka-dan-roadmap)
- [Lampiran A. Kode vs Blueprint](#lampiran-a-kode-vs-blueprint)
- [Lampiran B. Katalog Event Audit](#lampiran-b-katalog-event-audit)
- [Lampiran C. Referensi Konfigurasi](#lampiran-c-referensi-konfigurasi)
- [Lampiran D. Matriks Keterlacakan](#lampiran-d-matriks-keterlacakan)
- [Lampiran E. Referensi](#lampiran-e-referensi)

---


## 1. Pendahuluan

### 1.1 Tujuan

Dokumen ini menjadi acuan teknis tunggal untuk:

1. **Engineer backend** yang mengembangkan atau memelihara `nara-services`.
2. **Engineer mobile/web** yang mengonsumsi API (kontrak, header, error, idempotensi).
3. **QA** untuk menurunkan skenario uji dari aturan bisnis dan persyaratan non-fungsional.
4. **Security, Compliance, dan DPO** untuk menilai kontrol keamanan dan pelindungan data pribadi.
5. **DevOps/SRE** untuk build, deployment, konfigurasi, dan operasi.

### 1.2 Ruang lingkup

**Termasuk (in-scope):**

- Seluruh kode di repositori `nara-services`: lapisan bersama `common/` dan 11 modul fitur di `module/` (auth, accounts, transfers, transactions, assistant, insights, gamification, wrapped, privacy, admin, compat).
- 47 endpoint REST di bawah `/api/v1`, endpoint operasional (`/actuator/health`, `/actuator/info`), dan dokumentasi OpenAPI (`/v3/api-docs`, `/swagger-ui.html`).
- Skema Oracle Database 23ai yang dikelola Flyway (`V1`–`V5`) dan seed demo `R__demo_seed.sql`.
- Subsistem AI: pre-filter guardrail, parser Tier-0, NLU lokal Tier-1 (IndoBERT ONNX), provider cloud Tier-2 opsional, dan Speech-to-Text.
- Konfigurasi runtime, container image, dan lingkungan Docker Compose untuk development.

**Tidak termasuk (out-of-scope):**

- Aplikasi mobile wondr/NARA dan admin web (hanya kontraknya yang dibahas).
- Integrasi nyata ke core banking, switching BI-FAST, aggregator biller/e-wallet, dan layanan notifikasi. Di baseline ini transfer dan top-up **disimulasikan** di database NARA (lihat 2.4).
- Infrastruktur produksi bank (data center, jaringan, HSM, SIEM). Dokumen ini hanya menetapkan persyaratan terhadapnya.
- Pipeline pelatihan model (`nlp-training/`) dibahas sebatas artefak yang dikonsumsi backend.

### 1.3 Glosarium

| Istilah | Definisi |
|---|---|
| **NARA** | *Sahabat Wondr*, asisten finansial di dalam wondr by BNI. Juga nama backend ini. |
| **HITL** | *Human-in-the-Loop*. AI hanya menyiapkan draf; perpindahan uang wajib dikonfirmasi nasabah dengan PIN. |
| **PIN** | Kode 6 digit nasabah, disimpan sebagai hash BCrypt di `USER_CREDENTIALS`. |
| **Access token** | JWT berumur pendek (default 900 detik) untuk memanggil API privat. |
| **Refresh token** | Token acak *opaque* (disimpan sebagai hash SHA-256) untuk menerbitkan access token baru; dirotasi setiap dipakai. |
| **Replay (refresh)** | Pemakaian ulang refresh token yang sudah dirotasi. Diperlakukan sebagai indikasi pencurian token. |
| **Sesi** | Satu baris `AUTH_SESSIONS`, terikat ke satu device dan satu refresh token aktif. |
| **Draf / inquiry draft** | Baris `TRANSFER_DRAFTS` atau `EWALLET_TOPUP_DRAFTS` hasil inquiry, berlaku 5 menit dan sekali pakai. |
| **inquiryToken** | Token acak yang dikembalikan ke klien untuk merujuk draf; server hanya menyimpan hash-nya. |
| **Idempotency-Key** | Header unik per percobaan eksekusi uang untuk mencegah double-debit saat klien mengulang request. |
| **Ledger** | `ACCOUNT_LEDGER_ENTRIES`, buku besar *append-only* per rekening. |
| **On-us / INTERNAL** | Transfer antar rekening BNI. |
| **BI-FAST** | Layanan transfer dana ritel real-time Bank Indonesia. |
| **Tier-0 / Tier-1 / Tier-2** | Tingkat routing NLU: parser regex lokal, model IndoBERT ONNX lokal, LLM cloud. Konfigurasi aktif hanya memakai Tier-0 dan Tier-1; Tier-2 nonaktif (`NARA_AI_CLOUD_FALLBACK_ENABLED=false`). |
| **NLU** | *Natural Language Understanding*: mengubah kalimat menjadi intent dan slot. |
| **STT** | *Speech-to-Text*: transkripsi audio perintah suara. |
| **OOS** | *Out-of-Scope*: kalimat di luar domain perbankan NARA; ditolak. |
| **Guardrail** | Pre-filter deterministik yang menolak input kosong, gibberish, dan prompt injection sebelum NLU. |
| **PFM** | *Personal Financial Management*: rekap pemasukan/pengeluaran dan anomali. |
| **wondr Wrapped** | Ringkasan aktivitas finansial bulanan 6 slide. |
| **Quest SPEND_CAP / ACTION_COUNT** | Misi gamifikasi: jaga pengeluaran di bawah batas / lakukan aksi N kali. |
| **RBAC** | *Role-Based Access Control*. Peran: `CUSTOMER`, `ADMIN`. |
| **CIF** | *Customer Information File number*, identitas nasabah di core banking. |
| **Data pribadi spesifik** | Kategori UU PDP Pasal 4 ayat (2), mencakup data keuangan pribadi dan data biometrik. |
| **DPIA** | *Data Protection Impact Assessment* (penilaian dampak pelindungan data pribadi). |
| **DPO** | *Data Protection Officer* (pejabat pelindungan data pribadi). |
| **WIB** | Waktu Indonesia Barat, `Asia/Jakarta`, UTC+07:00. |
| **p50 / p95 / p99** | Persentil latensi. |
| **RPO / RTO** | *Recovery Point Objective* / *Recovery Time Objective*. |

### 1.4 Dokumen terkait

| Dokumen | Lokasi | Hubungan |
|---|---|---|
| Product & System Blueprint | `09_FULL_PRODUCT_SYSTEM_BLUEPRINT.md` (dokumen produk) | Visi produk, 4 aturan emas, ERD konseptual. Perbedaan dengan kode dicatat di Lampiran A. |
| API Contract | `docs/API_CONTRACT.md` | Detail field request/response per endpoint |
| OpenAPI | `docs/openapi.yaml` dan runtime `/v3/api-docs` | Kontrak mesin (machine-readable) |
| Panduan database lokal | `docs/DATABASE_DOCKER.md` | Menjalankan Oracle 23ai Free dengan Docker Compose |
| Koleksi Postman | `docs/NARA_ALP_Postman_Collection.json` + environment lokal | 72 request dalam 13 folder, termasuk skenario error |
| README | `README.md` | Cara build dan menjalankan |
| Review "Peta Modul NARA" | Artefak review 3 Desember 2026 | Sumber 26 temuan `R-01`..`R-26` (status terbaru di 13.1) |

### 1.5 Pendekatan penyusunan

Dokumen disusun dengan membaca langsung kode pada baseline (`common/`, 11 modul, migrasi `V1`–`V5`, seed, test, konfigurasi, Dockerfile, Docker Compose), lalu dibandingkan dengan blueprint produk dan dokumen di `docs/`. Persyaratan *to-be* diturunkan dari 4 aturan emas blueprint, praktik terbaik industri (OWASP, NIST, ISO/IEC 25010), dan regulasi yang berlaku untuk bank di Indonesia (bagian 7.12). Klaim yang belum diverifikasi dengan menjalankan aplikasi ditandai sebagai hasil pembacaan kode.

---

## 2. Gambaran Sistem

### 2.1 Konteks produk

NARA dibangun di atas tiga pilar fitur:

1. **Asisten transaksi (chat dan suara).** Perintah bahasa Indonesia santai seperti *"kirimin siti dua ratus dong"* atau *"isi gopay cepek"* diubah menjadi draf transfer atau top-up yang aman.
2. **Pengawas keuangan dan wondr Wrapped.** Rekap pemasukan/pengeluaran, tanya mutasi lewat chat, deteksi lonjakan kategori ≥ 20%, dan ringkasan bulanan 6 slide.
3. **Gamifikasi finansial sehat.** Quest dual-track (`SPEND_CAP` dan `ACTION_COUNT`), badge, voucher, dan profil RPG, dengan aturan **0 XP dari besar nominal belanja**.

Empat aturan emas dari blueprint menjadi persyaratan arsitektur yang mengikat seluruh dokumen ini:

| ID | Aturan emas | Persyaratan turunan | Status baseline |
|---|---|---|---|
| `GR-1` | **HITL mutlak.** AI *read-only*, hanya menyiapkan draf; pemotongan saldo wajib lewat konfirmasi + PIN 6 digit. | Setiap endpoint yang memindahkan uang **WAJIB** memverifikasi PIN dan **WAJIB** mengeksekusi nilai yang sama persis dengan draf yang dikonfirmasi. | `PARTIAL`: PIN selalu diverifikasi, tetapi rekening sumber tidak diikat ke draf (R-03, R-04) |
| `GR-2` | **100% perhitungan deterministik di SQL.** AI tidak menghitung saldo, mutasi, biaya, anomali, atau XP. | Semua angka berasal dari Oracle atau logika Java deterministik. | `IMPLEMENTED` |
| `GR-3` | **Zero PII ke cloud AI.** NLU berjalan lokal; ada guardrail untuk OOS dan prompt injection. | Teks dan audio nasabah **TIDAK BOLEH** dikirim ke layanan AI pihak ketiga tanpa dasar hukum, perjanjian pemrosesan, dan minimisasi data. | `GAP`: file model ONNX tidak ada di repo, STT default ke cloud, LLM cloud menerima pesan mentah (R-11, R-15) |
| `GR-4` | **Anti double-debit dan audit immutable.** | Idempotency-Key, `SELECT … FOR UPDATE`, draf sekali pakai 5 menit, ledger *append-only*. | `IMPLEMENTED` (dengan catatan N-08, N-18) |

### 2.2 Diagram konteks sistem (C4 Level 1)

```mermaid
flowchart LR
  subgraph USERS["Pengguna"]
    C["Nasabah<br/>aplikasi mobile wondr / NARA"]
    A["Admin BNI<br/>admin web"]
  end
  subgraph NARA["Sistem NARA"]
    BE["nara-services<br/>Spring Boot 4.2 · Java 25"]
    ONNX["NLU Tier-1 lokal<br/>IndoBERT ONNX INT8, in-process"]
    DB[("Oracle Database 23ai<br/>skema NARA_APP")]
  end
  LLM["LLM cloud, NONAKTIF di konfigurasi default<br/>OpenAI-compatible atau Gemini"]
  STT["Speech-to-Text, opsional<br/>Whisper-compatible"]
  CBS["Core banking · BI-FAST · biller<br/>belum terintegrasi"]
  C -->|"HTTPS · JSON · JWT"| BE
  A -->|"HTTPS · JSON · JWT ROLE_ADMIN"| BE
  BE -->|"JDBC · HikariCP"| DB
  BE --- ONNX
  BE -.->|"HTTPS · API key"| LLM
  BE -.->|"HTTPS · multipart audio"| STT
  BE -.->|"belum ada"| CBS
```

### 2.3 Aktor dan peran

| Aktor | Jenis | Interaksi | Otorisasi |
|---|---|---|---|
| Nasabah | Manusia, via aplikasi mobile | Login PIN/biometrik, lihat rekening, transfer, chat/suara, rekap, Wrapped, quest, privasi | `ROLE_CUSTOMER`; hanya data miliknya (filter `user_id` dari token) |
| Admin BNI | Manusia, via admin web | Analitik, metrik routing AI, audit keamanan, ubah status pengguna / buka kunci PIN | `ROLE_ADMIN` untuk `/api/v1/admin/**` |
| Pengunjung anonim | Manusia | `GET /api/v1/promos?placement=prelogin`, login | Publik |
| Oracle Database 23ai | Sistem | System of record seluruh data | Akun skema `NARA_APP` |
| LLM cloud | Sistem eksternal | Ekstraksi intent bila provider cloud dipilih atau fallback aktif. **Tidak dipakai** dengan konfigurasi aktif (`onnx-local`, fallback cloud `false`) | API key |
| STT | Sistem eksternal | Transkripsi audio | API key |
| Orkestrator / load balancer | Sistem | Health check `/actuator/health` | Publik (sebaiknya dibatasi jaringan) |

### 2.4 Asumsi dan batasan

| ID | Asumsi / batasan | Dampak |
|---|---|---|
| `AS-01` | Transfer dan top-up **disimulasikan**: saldo rekening sumber dipotong dan ledger ditulis di NARA, tetapi tidak ada panggilan ke core banking atau switch BI-FAST. Rekening tujuan tidak dikredit, termasuk untuk transfer sesama BNI (N-13). | Status transfer langsung `SUCCESS`. Tidak ada rekonsiliasi. Semua rancangan integrasi ada di roadmap (13.4). |
| `AS-02` | Nama pemilik rekening tujuan untuk bank lain dibuat sintetis (`NASABAH BANK xxxx`) bila tidak ada di buku penerima. Nomor `0000000000` sengaja dibuat "tidak ditemukan" untuk demo. | Inquiry tidak boleh dianggap validasi nama yang sah. |
| `AS-03` | Promo, katalog Growth, dan konten highlight insight di-hardcode di service. | Perubahan konten memerlukan deploy. |
| `AS-04` | Seed `R__demo_seed.sql` memuat pengguna demo dengan PIN yang diketahui dan dimuat pada profil `dev`, yang juga profil default (N-02). | Wajib dinonaktifkan di luar development. |
| `AS-05` | Satu instance aplikasi. Rate limiter dan penyimpanan feedback highlight berada di memori proses. | Belum siap *horizontal scaling* (9.3). |
| `AS-06` | Seluruh waktu bisnis dihitung dalam WIB (`Asia/Jakarta`), termasuk zona waktu JDBC Hibernate dan Jackson. | Periode bulanan dan bucket jam Wrapped mengikuti WIB. |
| `AS-07` | Model Tier-1 (`model.quant.onnx`) tidak ikut di repositori dan tidak masuk ke container image (R-15, N-15). | Tanpa file model, kalimat yang tidak dikenali Tier-0 jatuh ke `GENERAL_HELP` (atau ke cloud bila fallback diaktifkan). |

### 2.5 Ringkasan status implementasi per kapabilitas

| Kapabilitas | Kode blueprint | Modul | Status |
|---|---|---|---|
| Login PIN, biometrik, rotasi refresh token, logout | `BASE-01` | auth | `IMPLEMENTED` (gap: N-03, N-04, N-05, N-12) |
| Dashboard rekening dan e-wallet | `BASE-02` | accounts | `IMPLEMENTED` (gap: R-26) |
| Promo dan Growth | `BASE-02` | accounts | `STUB` konten statis |
| Transfer manual: penerima, inquiry, eksekusi | `BASE-03` | transfers | `PARTIAL` simulasi; limit dan status rekening belum ditegakkan (R-04) |
| Bukti transaksi / riwayat | `BASE-03` | transactions | `PARTIAL` tanpa paginasi (R-20) |
| NARA chat (transfer, top-up, mutasi, anomali, quest) | `MVP-01`..`03` | assistant | `PARTIAL` (R-11, R-12, R-13, R-15) |
| Perintah suara | `MVP-02` | assistant | `PARTIAL` bergantung STT cloud |
| Top-up e-wallet | `MVP-03` | assistant | `PARTIAL` simulasi (R-03) |
| Rekap keuangan dan anomali | `MVP-04` | insights, assistant | `IMPLEMENTED` (gap: N-14, R-22) |
| wondr Wrapped | `MVP-05` | wrapped | `IMPLEMENTED` (gap: R-25) |
| Quest, badge, voucher, RPG | `MVP-06` | gamification | `IMPLEMENTED` (aturan periode klaim R-05 ditutup 22 Des 2026) |
| AI Privacy Vault | `PDP-01` | privacy | `PARTIAL` (R-16) |
| Admin analytics dan RBAC | `ADM-01` | admin | `IMPLEMENTED` (gap: R-17) |
| Jadwal rutin, split bill, OCR struk, QRIS | — | compat | `STUB` (503) |

---


## 3. Arsitektur

### 3.1 Prinsip arsitektur

| ID | Prinsip | Penerapan di baseline |
|---|---|---|
| `AP-01` | **Modular monolith, package-by-feature.** Satu deployable, batas modul dijaga lewat paket. | `module/<nama>/` dengan sub-paket `controller`, `service`, `repository`, `model/entity`, `model/dto`. |
| `AP-02` | **Stateless API.** Tidak ada HTTP session; identitas dibawa JWT, status sesi disimpan di database. | `SessionCreationPolicy.STATELESS`, CSRF dimatikan (API token-based), sesi divalidasi per request ke `AUTH_SESSIONS`. |
| `AP-03` | **Deterministik dulu, AI belakangan.** Angka dari SQL, intent dicoba parser regex sebelum model. | `GR-2`; routing Tier-0 → Tier-1 → Tier-2. |
| `AP-04` | **HITL dan defense-in-depth untuk uang.** | Draf sekali pakai, PIN, Idempotency-Key, row lock, constraint UNIQUE, ledger *append-only*. |
| `AP-05` | **Fail-closed.** Ketidakpastian ditolak, bukan ditebak. | ONNX: di bawah ambang atau error inference → `OUT_OF_SCOPE`. |
| `AP-06` | **Konfigurasi dari lingkungan (12-factor).** | Semua parameter lewat variabel lingkungan; **gap:** beberapa default berisi secret (N-02, R-14). |
| `AP-07` | **Privacy by design.** | Consent granular; `redact()` menyamarkan PIN/password di teks bebas, deret ≥ 10 digit, email, dan nomor HP sebelum log, `message_redacted`, dan pengiriman ke LLM cloud (7.8); **gap:** `candidates_json` belum diredaksi (N-09). |
| `AP-08` | **Database sebagai penjaga invariant terakhir.** | CHECK, UNIQUE, FK, *filtered unique index*, trigger *append-only*. |

### 3.2 Tampilan container dan komponen (C4 Level 2/3)

```mermaid
flowchart TB
  MOB["Aplikasi mobile"] --> FC
  ADM["Admin web"] --> FC
  subgraph APP["nara-services · satu JVM"]
    FC["Filter chain<br/>PiiRedactionLoggingFilter → JwtAuthenticationFilter → RateLimitFilter → AuthorizationFilter"]
    subgraph MODS["Modul fitur · module/"]
      AUTH["auth"]
      ACC["accounts"]
      TRF["transfers"]
      TRX["transactions"]
      AST["assistant"]
      INS["insights"]
      GAM["gamification"]
      WRP["wrapped"]
      PRV["privacy"]
      ADMM["admin"]
      CMP["compat"]
    end
    subgraph AI["Subsistem AI · module/assistant/ai + parser"]
      GR["PromptGuardrail"]
      T0["Tier0IndonesianParser<br/>RecipientSlotResolver"]
      RT["AiProviderRouter"]
      OX["OnnxLocalNluProvider"]
      OC["OpenAiCompatibleAiProvider"]
      GM["GeminiNativeAiProvider"]
      DS["DisabledAiProvider"]
    end
    COM["common/<br/>api · constants · exception · security · config · util"]
    FC --> MODS
    AST --> GR --> T0 --> RT
    RT --> OX
    RT --> OC
    RT --> GM
    RT --> DS
  end
  MODS -->|"JPA + JdbcTemplate"| DB[("Oracle 23ai")]
  OX --- MF[["models/nara-intent-onnx<br/>model.quant.onnx + tokenizer.json"]]
  OC -.-> EXT1["LLM / STT OpenAI-compatible"]
  GM -.-> EXT2["Google Gemini API"]
```

### 3.3 Struktur paket

```text
src/main/java/id/bni/nara/
├── NaraBackendApplication.java
├── common/
│   ├── api/              ApiResponse, ErrorResponse, Pagination            (envelope)
│   ├── constants/        ErrorCodeEnum (katalog NARA-xxxx), CurrencyCodeEnum
│   ├── exception/        GlobalExceptionHandler, ErrorResponseFactory
│   │   └── error/        BusinessException
│   ├── security/         JwtService, JwtAuthenticationFilter, AuthPrincipal
│   ├── config/           SecurityConfig, SecurityProperties, RateLimitFilter,
│   │                     PiiRedactionLoggingFilter, AiProviderProperties, FeeProperties,
│   │                     RestClientConfig, OpenApiConfig
│   └── util/             WibTimeUtil, IdrFormatter, AccountMaskingUtil,
│                         CategoryMetaCatalog, CryptoHashUtil
└── module/
    ├── auth/             controller · service (AuthService, PinVerificationService,
    │                     SecurityEventService) · repository (AppUser, AuthSession,
    │                     UserCredential) · model/{constants, entity, dto/request, dto/response}
    ├── accounts/         controller · service · repository · mapper (AccountMapper)
    │                     · model/{constants, entity, dto/response}
    ├── transfers/        controller · service (TransfersService) · model/dto/{request,response}
    ├── transactions/     controller · service · model/dto/response
    ├── assistant/        controller · service (AssistantService orkestrator, AssistantIntentResolver, transfer/top-up/analitik/log) · ai/ · parser/ · support/ · validator/
    │                     · model/dto/{request,response}
    ├── insights/         controller · service · model/dto/{request,response}
    ├── gamification/     controller · service (GamificationService, QuestSyncService)
    │                     · model/dto/{request,response}
    ├── wrapped/          controller · service · model/dto/response
    ├── privacy/          controller · service · model/dto/{request,response}
    ├── admin/            controller · service · model/dto/{request,response}
    └── compat/           controller
src/main/resources/
├── application.yml, application-dev.yml
└── db/migration/ V1__ … V5__ (Flyway) · db/seed/R__demo_seed.sql (profil dev)
src/test/java/id/bni/nara/
├── unit/         9 kelas, 36 test
└── integration/  4 kelas, 11 test (butuh Oracle nyata)
models/nara-intent-onnx/   labels.json, tokenizer.json, vocab.txt, eval_report.json (tanpa *.onnx)
nlp-training/              dataset 545 contoh, skrip fine-tuning + ekspor INT8 ONNX
```

Kebijakan dan konstanta domain dipusatkan di enum `model/constants` per modul, misalnya `PinPolicyEnum` (`MAX_FAILED_ATTEMPTS=3`, `LOCKOUT_MINUTES=15`), `AuthSessionPolicyEnum` (`DEFAULT_REFRESH_EXP_DAYS=7`, `MIN_BIOMETRIC_TOKEN_LENGTH=12`, `REFRESH_TOKEN_BYTES=32`), `SecurityEventTypeEnum`, `UserRoleEnum`, `UserStatusEnum`, serta katalog promo dan Growth di modul accounts.

**Persistensi hibrida.** Lima entity JPA dipakai untuk agregat yang membutuhkan penguncian atau siklus hidup objek: pengguna, kredensial, sesi (auth), rekening dan akun e-wallet (accounts). Seluruh query pelaporan, agregasi, dan penulisan transaksi lainnya memakai `JdbcTemplate`/`NamedParameterJdbcTemplate` dengan SQL eksplisit. `spring.jpa.hibernate.ddl-auto=validate`: skema hanya diubah oleh Flyway.

### 3.4 Pipeline request

```mermaid
sequenceDiagram
  autonumber
  participant K as Klien
  participant L as PiiRedactionLoggingFilter
  participant J as JwtAuthenticationFilter
  participant R as RateLimitFilter
  participant Z as AuthorizationFilter
  participant C as Controller
  participant S as Service
  participant D as Oracle
  K->>L: HTTPS request
  L->>J: teruskan, catat waktu mulai
  J->>J: baca Bearer, verifikasi tanda tangan dan exp
  J->>D: validasi sesi sid dan status USERS
  J->>R: SecurityContext berisi principal dan ROLE
  R->>R: POST ke path terbatas? konsumsi token bucket
  R->>Z: lanjut atau 429 NARA-4009
  Z->>C: cek permitAll, authenticated, ROLE_ADMIN
  C->>S: DTO tervalidasi
  S->>D: SQL / JPA dalam @Transactional
  S-->>C: hasil
  C-->>K: ApiResponse envelope
  L->>L: log satu baris method, path, status, durasi, device
```

Urutan filter ditetapkan di `SecurityConfig`: `PiiRedactionLoggingFilter` dan `JwtAuthenticationFilter` dipasang sebelum `UsernamePasswordAuthenticationFilter`, `RateLimitFilter` setelah `JwtAuthenticationFilter` sehingga kunci bucket bisa memakai `userId`.

### 3.5 Dependensi antar modul

```mermaid
flowchart LR
  TRF["transfers"] --> AUTH["auth"]
  TRF --> ACC["accounts"]
  TRF --> GAM["gamification"]
  AST["assistant"] --> TRF
  AST --> AUTH
  AST --> ACC
  AST --> GAM
  AST --> PRV["privacy"]
  AST --> INS["insights"]
  TRX["transactions"] --> ACC
  TRX --> INS
  WRP["wrapped"] --> PRV
  WRP --> GAM
  ADM["admin"] --> AUTH
  PRV --> AUTH
  COMS["common/security"] -. "pelanggaran lapisan N-10" .-> AUTH
```

Aturan dependensi (*to-be*):

1. `common` **TIDAK BOLEH** bergantung pada `module/*`. Saat ini `JwtAuthenticationFilter` di `common/security` memakai repository modul auth untuk validasi sesi (N-10). Perbaikan: definisikan port `SessionValidator` di `common/security` dan implementasinya di `module/auth`.
2. Modul hanya boleh memanggil **service** modul lain, tidak boleh memakai repository atau entity modul lain secara langsung. Pengecualian yang ada sekarang: `AccountRepository.findByIdAndUserIdForUpdate` dipakai oleh transfers dan assistant untuk penguncian baris. Pengecualian ini **SEBAIKNYA** dibungkus menjadi `AccountLockService` di modul accounts.
3. Tidak boleh ada siklus dependensi antar modul. Aturan 1–3 **SEBAIKNYA** ditegakkan otomatis dengan ArchUnit atau Spring Modulith di CI.

### 3.6 Batas transaksi dan konkurensi

| Pola | Lokasi | Tujuan |
|---|---|---|
| `@Transactional` (REQUIRED) | Service eksekusi uang, klaim quest, refresh token | Atomisitas debit saldo + insert transaksi + ledger + riwayat status |
| `SELECT … FOR UPDATE` (`PESSIMISTIC_WRITE`) | `ACCOUNTS` (rekening sumber), `USER_CREDENTIALS` (PIN), `AUTH_SESSIONS` (refresh), `USER_QUESTS` (klaim) | Serialisasi akses ke baris yang sama; mencegah *lost update* dan double-claim |
| `REQUIRES_NEW` + `noRollbackFor` | `PinVerificationService`, `SecurityEventService` | Penghitung PIN salah dan event audit tetap tersimpan walau transaksi pemanggil rollback |
| Constraint `UNIQUE (user_id, idempotency_key)` dan `UNIQUE (draft_id)` | `TRANSFERS`, `EWALLET_TOPUPS` | Penjaga terakhir terhadap double-execute jika dua request lolos pemeriksaan aplikasi |
| View status draf | `v_transfer_draft_state`, `v_ewallet_draft_state` | Status `USED` diturunkan dari keberadaan baris eksekusi, bukan kolom yang bisa tidak sinkron |

**Catatan kapasitas (N-07, R-13).** `REQUIRES_NEW` meminjam koneksi kedua dari pool selama transaksi luar masih memegang koneksi pertama. Satu eksekusi transfer dapat memakai 2–3 koneksi sekaligus. Dengan `maximum-pool-size: 15` dan panggilan AI (timeout 8 detik) yang berjalan di dalam `@Transactional`, beban paralel moderat sudah bisa menghabiskan pool. Persyaratan: panggilan ke layanan eksternal **TIDAK BOLEH** berada di dalam transaksi database, dan ukuran pool **WAJIB** divalidasi lewat uji beban (9.2).

### 3.7 Technology stack

| Lapisan | Teknologi | Versi baseline | Catatan |
|---|---|---|---|
| Bahasa / runtime | Java (Eclipse Temurin) | 25 | Image build `eclipse-temurin:25-jdk`, runtime `25-jre` |
| Framework | Spring Boot | 4.2.0 | webmvc, restclient, validation, security, data-jpa, jdbc, flyway, actuator |
| Serialisasi | Jackson | 3.x (`tools.jackson`) | Zona waktu `Asia/Jakarta` |
| Dokumentasi API | springdoc-openapi | 3.2.1 | `/v3/api-docs`, `/swagger-ui.html` |
| Token | JJWT | 0.13.0 | HMAC; algoritma diturunkan dari panjang secret (N-05) |
| Rate limiting | Bucket4j | 8.23.0 | In-memory, per instance |
| NLU lokal | ONNX Runtime | 1.20.0 | CPU, model INT8 |
| Tokenizer | DJL HuggingFace tokenizers | 0.31.1 | `tokenizer.json` IndoBERT |
| Database | Oracle Database 23ai Free | image `gvenzl/oracle-free` 23.26.4 | Produksi: Oracle Database Enterprise Edition (lihat 11.1) |
| Driver | ojdbc17 | sesuai BOM Spring Boot | |
| Migrasi | Flyway (+ `flyway-database-oracle`) | sesuai BOM Spring Boot | `baseline-on-migrate: true` (lihat 6.6) |
| Connection pool | HikariCP | sesuai BOM Spring Boot | max 15, min idle 3, timeout 15 detik |
| Build | Maven Wrapper / Maven | 3.3.4 / 3.9.16 | |
| Lain-lain | Lombok | | |
| Container | Docker, Docker Compose | | Compose hanya untuk database lokal |
| Pelatihan model | Python, PyTorch/Transformers, onnxruntime quantization, `uv` | | Di luar runtime backend |

### 3.8 Architecture Decision Records (ringkas)

| ADR | Keputusan | Alasan | Konsekuensi | Status |
|---|---|---|---|---|
| `ADR-01` | Modular monolith | Tim kecil, satu domain, kebutuhan transaksi ACID lintas modul (transfer → ledger → quest) | Deploy sederhana; batas modul harus dijaga disiplin (3.5) | Accepted |
| `ADR-02` | Oracle 23ai sebagai system of record | Standar bank, dukungan JSON CHECK, virtual column, function-based index | Ketergantungan fitur Oracle; uji integrasi butuh Oracle nyata | Accepted |
| `ADR-03` | Persistensi hibrida JPA + JdbcTemplate | JPA untuk agregat ber-lock, SQL eksplisit untuk laporan dan penulisan transaksi | Dua gaya akses data; konsistensi dijaga lewat review | Accepted |
| `ADR-04` | Status draf diturunkan lewat view, bukan kolom | Tidak mungkin terjadi status "ACTIVE" padahal sudah dieksekusi | Query status selalu lewat view | Accepted |
| `ADR-05` | Pessimistic locking untuk saldo | Konflik tinggi pada rekening yang sama; optimistic retry tidak cocok untuk UX PIN | Durasi transaksi harus singkat; tidak boleh ada I/O eksternal di dalam lock | Accepted |
| `ADR-06` | JWT access token pendek + refresh token opaque berotasi + validasi sesi per request | Pencabutan sesi seketika, deteksi pencurian refresh token | Satu query sesi per request (perlu index, sudah ada `idx_auth_sessions_user_active`) | Accepted |
| `ADR-07` | Routing NLU bertingkat dengan fail-closed | Biaya Rp0 dan latensi rendah untuk mayoritas kalimat; data tetap lokal | Kualitas bergantung dataset; perlu evaluasi berkala (12.6) | Accepted |
| `ADR-08` | Flyway versioned + seed sebagai repeatable migration di profil dev | Skema terkontrol versi; data demo terpisah | Profil default `dev` membuat seed ikut termuat (N-02) | Accepted, perlu revisi default |
| `ADR-09` | Envelope `ApiResponse` dengan kode `NARA-xxxx` | Kompatibilitas klien mobile yang sudah ada | Tidak mengikuti RFC 9457; **BOLEH** dipertimbangkan di `/api/v2` | Accepted |

---


## 4. Spesifikasi Modul

Setiap modul dijelaskan dengan format yang sama: tanggung jawab, komponen utama, tabel yang disentuh (`R` baca, `W` tulis, `L` dikunci `FOR UPDATE`), persyaratan fungsional beserta status, dan gap. Kontrak endpoint lengkap ada di bagian 5.

### 4.1 `common`: fondasi bersama

**Tanggung jawab.** Envelope respons, katalog error, penanganan exception global, autentikasi JWT, konfigurasi keamanan, rate limiting, logging, dan utilitas. Tidak memiliki endpoint sendiri.

| Komponen | Tanggung jawab |
|---|---|
| `api/ApiResponse<T>` | Envelope sukses/gagal; field `null` tidak diserialisasi (`@JsonInclude NON_NULL`). Field `traceId` level atas ada tetapi tidak pernah diisi. |
| `api/ErrorResponse`, `api/Pagination` | Body error; struktur paginasi (belum dipakai endpoint mana pun). |
| `constants/ErrorCodeEnum` | Kode `NARA-xxxx`, status HTTP, pesan default bahasa Indonesia (8.2). |
| `exception/BusinessException` | Exception bisnis tunggal: kode, status, `details`. |
| `exception/GlobalExceptionHandler` | Memetakan exception ke envelope error (8.3). Nilai field sensitif (`pin`, `password`, `refreshToken`, `biometricToken`) tidak dipantulkan di `rejectedValue`. |
| `exception/ErrorResponseFactory` | Satu pembuat body error untuk handler dan filter. |
| `security/JwtService` | Menerbitkan dan memverifikasi JWT (klaim `sub`, `email`, `role`, `sid`). |
| `security/JwtAuthenticationFilter` | Memvalidasi Bearer, sesi `sid`, dan status pengguna per request; mengisi `SecurityContext`. |
| `config/SecurityConfig` | Rantai filter, aturan otorisasi, CORS, entry point 401/403. |
| `config/RateLimitFilter` | Token bucket Bucket4j untuk path POST tertentu (7.6). |
| `config/PiiRedactionLoggingFilter` | Access log satu baris per request dan fungsi `redact()` (7.8). |
| `config/AiProviderProperties`, `FeeProperties`, `RestClientConfig` | Properti `nara.ai.*`, `nara.fees.*`, klien HTTP untuk provider AI. |
| `util/WibTimeUtil` | Semua waktu bisnis di `Asia/Jakarta`. |
| `util/IdrFormatter` | Format Rupiah untuk teks balasan. |
| `util/AccountMaskingUtil` | Masking nomor rekening untuk tampilan. |
| `util/CategoryMetaCatalog` | 10 kategori PFM dengan nama, warna, ikon, tipe default: `OUTGOING_TRANSFER`, `FOOD_BEVERAGE`, `TRANSPORT`, `TOPUP`, `SHOPPING`, `HEALTH`, `LOAN`, `FEE` (expense), `SALARY`, `INCOMING_TRANSFER` (income). |
| `util/CryptoHashUtil` | SHA-256 hex dan pembangkit token acak (`SecureRandom`). |

**Gap:** N-10 (ketergantungan `common/security` ke modul auth), N-11 (traceId tidak berkorelasi dengan log), R-23 (kode 404 generik).

### 4.2 `auth`: login, biometrik, sesi

**Tanggung jawab.** Autentikasi nasabah dan admin, siklus hidup sesi, verifikasi PIN sebagai gerbang HITL untuk modul lain, dan pencatatan event keamanan.

| Komponen | Tanggung jawab |
|---|---|
| `AuthController` | 5 endpoint `/api/v1/auth/*`; IP klien diambil dari `X-Forwarded-For` pertama atau `remoteAddr`. |
| `AuthService` | `login`, `biometricLogin`, `enrollBiometric`, `refresh`, `logout`, pembuatan pasangan token. |
| `PinVerificationService` | `verifyPinOrThrow` dalam `REQUIRES_NEW` + `noRollbackFor`; dipakai login, transfer, top-up. |
| `SecurityEventService` | `INSERT` ke `SECURITY_EVENTS` (append-only) dalam transaksi terpisah. |
| Entity `AppUser`, `UserCredential`, `AuthSession` + repository | Termasuk `findByUserIdForUpdate` (`PESSIMISTIC_WRITE`) dan `revokeAllActiveByUserId`. |

**Tabel:** `USERS` (R), `USER_CREDENTIALS` (R/W/L), `AUTH_SESSIONS` (R/W/L), `SECURITY_EVENTS` (W).

**Siklus hidup sesi:**

```mermaid
stateDiagram-v2
  [*] --> ACTIVE: login / biometric berhasil
  ACTIVE --> ROTATED: refresh berhasil, sesi baru dibuat
  ACTIVE --> REVOKED: logout
  ACTIVE --> REVOKED: PIN salah ke-3, semua sesi user dicabut
  ACTIVE --> REVOKED: admin ubah status ke LOCKED atau CLOSED
  ROTATED --> REVOKED_ALL: token lama dipakai lagi, replay terdeteksi
  ACTIVE --> EXPIRED: lewat expires_at, 7 hari
  REVOKED --> [*]
  REVOKED_ALL --> [*]
  EXPIRED --> [*]
```

`ROTATED` secara fisik adalah sesi lama dengan `revoked_at` terisi; sesi pengganti adalah baris baru.

**Alur login dan refresh:**

```mermaid
sequenceDiagram
  autonumber
  participant M as Mobile
  participant A as AuthService
  participant P as PinVerificationService
  participant DB as Oracle
  M->>A: POST /auth/login email, pin, deviceId
  A->>DB: cari USERS by email, case-insensitive
  A-->>M: email tidak terdaftar, 401 NARA-4010
  A-->>M: status bukan ACTIVE, 403 NARA-4011
  A->>P: verifyPinOrThrow, REQUIRES_NEW
  P->>DB: SELECT USER_CREDENTIALS FOR UPDATE
  alt sedang terkunci
    P-->>M: 423 NARA-4008 dengan lockedUntil
  else PIN salah ke-1 atau ke-2
    P->>DB: pin_failed_count + 1
    P-->>M: 401 NARA-4003 dengan remainingAttempts
  else PIN salah ke-3
    P->>DB: pin_locked_until = now + 15 menit, cabut semua sesi, event PIN_LOCKED
    P-->>M: 423 NARA-4008
  else PIN benar
    P->>DB: reset counter
    A->>DB: INSERT AUTH_SESSIONS, hash refresh, expires + 7 hari
    A-->>M: accessToken dengan sid, refreshToken, expiresIn, user
  end
  M->>A: POST /auth/refresh refreshToken
  A->>DB: SELECT AUTH_SESSIONS by hash FOR UPDATE
  alt sesi sudah dicabut, replay
    A->>DB: cabut semua sesi user, event REFRESH_REPLAY_DETECTED
    A-->>M: 401 NARA-4017
  else valid dan user ACTIVE
    A->>DB: revoke sesi lama, INSERT sesi baru dengan deviceId sama
    A-->>M: pasangan token baru
  end
```

**Persyaratan fungsional:**

| ID | Persyaratan | Status |
|---|---|---|
| `FR-AUTH-01` | Login menerima `email` (validasi `@Email`, dicocokkan case-insensitive ke `USERS.email`), `pin` 6 digit (`\d{6}`), dan `deviceId`. Email tidak terdaftar → 401 `NARA-4010`. Akun berstatus selain `ACTIVE` → 403 `NARA-4011` sebelum PIN diverifikasi. | `IMPLEMENTED` |
| `FR-AUTH-02` | PIN salah menaikkan `pin_failed_count` dan mengembalikan 401 `NARA-4003` dengan `details.remainingAttempts`. Salah ke-3 mengunci PIN 15 menit (`pin_locked_until`), mencabut semua sesi aktif, mencatat `PIN_LOCKED`, dan mengembalikan 423 `NARA-4008` dengan `details.lockedUntil`. Penghitung tetap tersimpan meski transaksi pemanggil rollback. Event: `LOGIN_SUCCESS`/`LOGIN_FAILED` untuk login, `PIN_VERIFIED`/`PIN_FAILED` untuk transaksi. | `IMPLEMENTED` |
| `FR-AUTH-03` | Login sukses membuat sesi baru: refresh token 32 byte acak, disimpan sebagai SHA-256 hex (`refresh_token_hash` UNIQUE), berlaku `refresh-exp-days` (default 7). Access token JWT berlaku `access-exp-seconds` (default 900). | `IMPLEMENTED` |
| `FR-AUTH-04` | Login biometrik: `hash = SHA-256(deviceId + ":" + biometricToken)`, dicari langsung lewat index `idx_user_cred_bio_hash` (V5). Token `"true"`/`"false"` atau kurang dari 12 karakter → 401 `NARA-4012`; hash tidak dikenal → 401 `NARA-4013`; PIN sedang terkunci → 423 `NARA-4008`; akun tidak aktif → 403 `NARA-4011`. Sukses dicatat `LOGIN_BIOMETRIC`. | `IMPLEMENTED` (R-08 sudah diperbaiki) |
| `FR-AUTH-05` | Enroll biometrik menimpa hash lama (satu hash per pengguna) dan mencatat `BIOMETRIC_ENROLLED`. **To-be:** enroll **WAJIB** meminta verifikasi PIN ulang (*step-up*) dan **SEBAIKNYA** mencabut sesi lain di device berbeda. | `PARTIAL` (N-03) |
| `FR-AUTH-06` | Refresh mengunci baris sesi (`findByRefreshTokenHashForUpdate`). Hash tidak dikenal → 401 `NARA-4016`. Sesi sudah dicabut = replay → cabut semua sesi user, catat `REFRESH_REPLAY_DETECTED`, 401 `NARA-4017` (pencabutan tetap tersimpan karena `noRollbackFor = BusinessException`). Kedaluwarsa → 401 `NARA-4018`. Pengguna tidak aktif → 403 `NARA-4011`. Selain itu sesi lama dicabut dan sesi baru dibuat dengan `deviceId` yang sama. | `IMPLEMENTED` (R-02, R-06 sudah diperbaiki) |
| `FR-AUTH-07` | Logout mencabut sesi yang ditunjuk klaim `sid` pada access token (tanpa body) dan mencatat `LOGOUT`. | `IMPLEMENTED` |
| `FR-AUTH-08` | Setiap request yang membawa Bearer divalidasi di `JwtAuthenticationFilter`: tanda tangan (tidak valid → 401 `NARA-4001`), masa berlaku (habis → 401 `NARA-4002`), sesi `sid` ada, milik `sub`, belum dicabut dan belum kedaluwarsa (selain itu → 401 `NARA-4017`), dan pengguna berstatus `ACTIVE` (selain itu → 403 `NARA-4011`). | `IMPLEMENTED` (R-01 sudah diperbaiki) |
| `FR-AUTH-09` | Perubahan role pengguna **WAJIB** berlaku seketika. Saat ini role dibaca dari klaim JWT sehingga baru berlaku setelah access token kedaluwarsa. | `GAP` (N-12) |
| `FR-AUTH-10` | Respons login **SEBAIKNYA** tidak membedakan email tidak terdaftar (`NARA-4010`), PIN salah (`NARA-4003` + `remainingAttempts`), dan akun tidak aktif (`NARA-4011`) kepada pihak yang belum terautentikasi, karena perbedaan itu memungkinkan enumerasi email nasabah. | `GAP` (R-18) |

**Kredensial demo (profil `dev`):** satu akun nasabah dan satu akun admin dibuat oleh `R__demo_seed.sql`; email dan PIN-nya tercantum di README dan sengaja tidak diulang di dokumen ini. Kredensial ini **TIDAK BOLEH** ada di lingkungan selain development lokal (N-02).

### 4.3 `accounts`: rekening, e-wallet, promo, Growth

**Tanggung jawab.** Data baca untuk dashboard, serta penguncian baris rekening yang dipakai semua eksekusi uang.

| Komponen | Tanggung jawab |
|---|---|
| `AccountsService` | `getAccounts` (hanya `ACTIVE`, rekening utama di urutan pertama), `getEwalletSummaries` (saldo `null` bila tidak tertaut), `getPromos`, `getGrowthOverview`. |
| `AccountRepository` | `findByIdAndUserIdForUpdate`: kunci baris rekening sumber milik pengguna. |
| Entity `Account`, `EwalletAccount` | `effective_balance NUMBER(18,2)` dengan `CHECK >= 0`; `version` tersedia tetapi locking memakai pessimistic. |

**Tabel:** `ACCOUNTS` (R/L/W saldo), `EWALLET_ACCOUNTS` (R/W `cached_balance`).

| ID | Persyaratan | Status |
|---|---|---|
| `FR-ACC-01` | Daftar rekening hanya menampilkan rekening `ACTIVE` milik pengguna, rekening utama lebih dulu. | `IMPLEMENTED` |
| `FR-ACC-02` | Nomor rekening lengkap **TIDAK BOLEH** dikirim bila klien hanya perlu menampilkan versi masking. Saat ini `accountNumber` lengkap dikirim bersama `maskedAccountNumber`. | `GAP` (R-26) |
| `FR-ACC-03` | Promo pre-login bersifat publik; promo dashboard dan Growth butuh autentikasi. Konten saat ini hardcoded dengan tanggal dinamis WIB. | `STUB` |
| `FR-ACC-04` | Satu rekening utama per pengguna, dijaga `uq_accounts_single_primary`. | `IMPLEMENTED` |

### 4.4 `transfers`: penerima, inquiry, eksekusi

**Tanggung jawab.** Buku penerima, inquiry rekening tujuan yang menghasilkan draf sekali pakai, dan eksekusi transfer dengan PIN. Modul paling kritis karena memotong saldo.

| Komponen | Tanggung jawab |
|---|---|
| `TransfersService.getBanks` | Bank aktif, bank rumah (BNI, kode `009`) di urutan pertama. |
| `getRecipients` / `saveRecipient` / `deleteRecipient` | Tab `saved`/`recent`, pencarian `q` (alias, nama, nomor, bank); simpan = upsert alias; hapus = soft delete (`deleted_at`). |
| `inquiryTransfer` | Menentukan bank, nomor, nama pemilik; memanggil `createTransferDraft`. |
| `createTransferDraft` | Publik, juga dipakai assistant. Metode default `INTERNAL` untuk BNI, `BI_FAST` untuk bank lain. TTL 5 menit. |
| `executeTransfer` | Idempotensi → status draf → PIN → lock rekening → biaya dan saldo → tulis transfer, riwayat, ledger → upsert penerima "terakhir" → sinkronisasi quest. |

**Tabel:** `BANKS` (R), `TRANSFER_METHODS` (R), `RECIPIENTS` (R/W), `USERS` (R, inquiry proxy), `TRANSFER_DRAFTS` (W), `v_transfer_draft_state` (R), `ACCOUNTS` (L/W), `TRANSFERS` (W), `TRANSFER_STATUS_HISTORY` (W), `ACCOUNT_LEDGER_ENTRIES` (W), `USER_QUESTS` (W via `QuestSyncService`), `SECURITY_EVENTS` (W via PIN).

**Metode transfer (seed):**

| `method_code` | Nama | Biaya | Min | Maks per transaksi |
|---|---|---|---|---|
| `INTERNAL` | Transfer Sesama BNI | Rp0 | Rp10.000 | Rp500.000.000 |
| `BI_FAST` | Transfer BI-FAST | Rp2.500 | Rp10.000 | Rp250.000.000 |
| `REALTIME_ONLINE` | Transfer Online | Rp6.500 | Rp10.000 | Rp100.000.000 |

**Alur inquiry → execute:**

```mermaid
sequenceDiagram
  autonumber
  participant M as Mobile
  participant T as TransfersService
  participant P as PinVerificationService
  participant DB as Oracle
  M->>T: POST /transfers/inquiry type, bankCode, accountNumber atau proxyValue
  T->>DB: resolve tujuan dari RECIPIENTS, ACCOUNTS BNI, atau USERS by email
  T->>DB: INSERT TRANSFER_DRAFTS token_hash, metode, fee, expires + 5 menit
  T-->>M: inquiryToken, expiresAt, recipient, availableMethods, purposes
  M->>T: POST /transfers/execute + Idempotency-Key + PIN
  T->>DB: cek TRANSFERS by user_id dan idempotency_key
  alt key sudah dipakai
    T-->>M: struk lama bila amount sama, selain itu 409 NARA-4006
  end
  T->>DB: baca v_transfer_draft_state by token_hash
  T->>T: harus ACTIVE dan milik user, amount harus sama bila draf menyimpan amount
  T->>P: verifyPinOrThrow, REQUIRES_NEW
  T->>DB: SELECT ACCOUNTS FOR UPDATE, rekening sumber milik user
  T->>DB: biaya dari TRANSFER_METHODS, cek saldo cukup
  T->>DB: UPDATE saldo, INSERT TRANSFERS, 2 baris STATUS_HISTORY
  T->>DB: INSERT ledger DEBIT pokok dan DEBIT biaya
  T->>DB: upsert RECIPIENTS tab terakhir, QuestSyncService OUTGOING_TRANSFER
  T-->>M: struk refId, status SUCCESS, amount, adminFee, totalAmount
```

**State draf** (diturunkan oleh `v_transfer_draft_state`, sama untuk draf e-wallet):

```mermaid
stateDiagram-v2
  [*] --> ACTIVE: inquiry membuat draf
  ACTIVE --> USED: ada baris TRANSFERS dengan draft_id ini
  ACTIVE --> EXPIRED: expires_at lewat, 5 menit
  ACTIVE --> CANCELLED: cancelled_at terisi
  USED --> [*]
  EXPIRED --> [*]
  CANCELLED --> [*]
```

**State transfer** (`TRANSFERS.status`, riwayat di `TRANSFER_STATUS_HISTORY`):

```mermaid
stateDiagram-v2
  [*] --> PROCESSING
  PROCESSING --> SUCCESS: simulasi, langsung di transaksi yang sama
  PROCESSING --> FAILED: belum dipakai, disiapkan untuk integrasi switch
  SUCCESS --> [*]
  FAILED --> [*]
```

**Persyaratan fungsional:**

| ID | Persyaratan | Status |
|---|---|---|
| `FR-TRF-01` | Inquiry `ACCOUNT` mencari tujuan di buku penerima pengguna, lalu rekening BNI di `ACCOUNTS`, lalu nama sintetis. Inquiry `PROXY` mencari email pengguna NARA lalu alias/nomor di buku penerima. | `IMPLEMENTED` (simulasi, AS-02) |
| `FR-TRF-02` | Inquiry `PROXY` **TIDAK BOLEH** membuka nama lengkap nasabah lain tanpa kontrol anti-enumerasi (rate limit per pengguna, masking nama sebagian). | `GAP` (R-18) |
| `FR-TRF-03` | Draf berlaku 5 menit, sekali pakai, dirujuk dengan `inquiryToken` acak; server hanya menyimpan `token_hash`. | `IMPLEMENTED` |
| `FR-TRF-04` | Eksekusi **WAJIB** membawa header `Idempotency-Key` (header tidak ada → 400 `NARA-4021`; kosong → 400 `NARA-4000`). Pengulangan dengan key dan amount yang sama mengembalikan struk lama; key sama dengan amount berbeda → 409 `NARA-4006` dengan `details.refId`. | `IMPLEMENTED` (lihat N-08, N-18) |
| `FR-TRF-05` | Eksekusi **WAJIB** memakai nilai draf: `amount` (bila draf menyimpan amount) dan rekening sumber (bila draf menyimpan `source_account_id`). Saat ini amount dicocokkan hanya bila draf menyimpan amount (draf dari asisten), rekening sumber tidak dicocokkan. | `PARTIAL` (R-04) |
| `FR-TRF-06` | Biaya **WAJIB** dihitung server dari `TRANSFER_METHODS`, tidak dari klien. Metode `INTERNAL` ditolak untuk bank selain BNI. | `IMPLEMENTED` |
| `FR-TRF-07` | Eksekusi **WAJIB** menegakkan `min_amount`/`max_amount` metode dan `ACCOUNTS.daily_transfer_limit` (akumulasi harian WIB). | `GAP` (R-04) |
| `FR-TRF-08` | Rekening sumber berstatus `FROZEN` atau `CLOSED` **WAJIB** ditolak saat eksekusi. | `GAP` (R-04) |
| `FR-TRF-09` | Saldo cukup untuk `amount + fee`; jika tidak → 422 `NARA-4007`. | `IMPLEMENTED` |
| `FR-TRF-10` | Debit pokok dan biaya ditulis sebagai dua baris ledger `DEBIT` (`entry_code` `TRANSFER` kategori `OUTGOING_TRANSFER`, dan `FEE` kategori `FEE`) dengan `balance_after`. | `IMPLEMENTED` |
| `FR-TRF-11` | `ref_id` **WAJIB** unik secara kriptografis atau berbasis sequence. Saat ini dibentuk dari timestamp detik + `hashCode % 1.000.000`; tabrakan dilaporkan sebagai `DUPLICATE_TRANSACTION`. | `GAP` (R-21) |
| `FR-TRF-12` | Buku penerima maksimal 250 entri tersimpan; alias ≤ 25 karakter; nomor rekening 6–32 karakter. Simpan ulang nomor yang sama memperbarui alias (upsert) dan tetap 201. | `IMPLEMENTED` |
| `FR-TRF-13` | Transfer sesama BNI **SEBAIKNYA** mengkredit rekening tujuan bila rekening itu ada di NARA (konsistensi simulasi) sampai integrasi core banking tersedia. | `GAP` (N-13) |
| `FR-TRF-14` | Setelah sukses, penerima masuk tab "terakhir" dan quest disinkronkan dengan kategori `OUTGOING_TRANSFER`; XP tidak dihitung dari nominal. | `IMPLEMENTED` |

**Anti double-debit berlapis.** (1) cek Idempotency-Key di awal, (2) status draf `ACTIVE`, (3) kunci baris rekening, (4) `UNIQUE (user_id, idempotency_key)`, (5) `UNIQUE (draft_id)`. Dua eksekusi paralel dengan draf yang sama: request kedua tertahan di lock, lalu gagal di `UNIQUE (draft_id)` dan dikembalikan sebagai 409.

### 4.5 `transactions`: bukti transaksi

**Tanggung jawab.** Riwayat mutasi dengan filter, dan daftar sumber dana untuk filter.

| ID | Persyaratan | Status |
|---|---|---|
| `FR-TRX-01` | Filter: `month` (YYYY-MM) atau `periodPreset` (`TODAY`, `LAST_7_DAYS`, `LAST_30_DAYS`, `LAST_3_MONTHS`, `CUSTOM` + `startDate`/`endDate` YYYY-MM-DD, batas akhir eksklusif +1 hari). `periodPreset` mengalahkan `month`. | `IMPLEMENTED` |
| `FR-TRX-02` | Filter `sourceIds`, `methods` (label seperti `Transfer`, `BI-Fast`, `E-Wallet`, `QRIS`), `statuses`. Filter metode saat ini dijalankan di memori setelah query. | `PARTIAL` |
| `FR-TRX-03` | Input tanggal/periode salah format → 400 `NARA-4000`, bukan 500. | `IMPLEMENTED` (R-19 sudah diperbaiki) |
| `FR-TRX-04` | Riwayat **WAJIB** dipaginasi (cursor atau page/size dengan batas maksimum) dan difilter di SQL. | `GAP` (R-20) |
| `FR-TRX-05` | Sumber data riwayat **SEBAIKNYA** konsisten dengan modul lain. Saat ini query langsung ke `ACCOUNT_LEDGER_ENTRIES` (semua status, termasuk `PENDING`/`FAILED`), sedangkan modul lain memakai `v_all_transactions` (hanya `SUCCESS`). Keputusan bisnis diperlukan (Q-08). | `PARTIAL` |
| `FR-TRX-06` | Daftar sumber dana saat ini memuat semua rekening termasuk yang tidak aktif; **SEBAIKNYA** dibatasi atau diberi penanda status. | `PARTIAL` |

**Tabel:** `ACCOUNT_LEDGER_ENTRIES` (R), `ACCOUNTS` (R), `TRANSFERS` (R).


### 4.6 `assistant`: NARA chat, suara, top-up e-wallet

**Tanggung jawab.** Mengubah kalimat bahasa Indonesia santai (teks atau suara) menjadi intent, menyiapkan draf transfer/top-up, menjawab pertanyaan mutasi, anomali, dan progres quest, serta mengeksekusi top-up e-wallet. AI hanya membaca dan menyiapkan draf; eksekusi uang tetap melalui konfirmasi + PIN (`GR-1`).

| Komponen | Tanggung jawab |
|---|---|
| `AssistantController` | `POST /chat`, `POST /voice/transcribe`, `POST /voice` (multipart), `POST /topup-bill/execute`. |
| `AssistantService` | Orkestrator tipis: `chat()` me-resolve intent di luar transaksi DB lalu membuka transaksi pendek untuk draf dan log; `transcribeVoice`, `processVoiceOneStep` (tanpa transaksi DB), `executeTopupBill`. |
| `AssistantIntentResolver` | Guardrail → edge case → Tier-0/ONNX → konfirmasi saran penerima → revisi draf aktif → slot transfer yang kurang → pencari menu → model fallback (aktif: ONNX lokal; LLM cloud nonaktif); output model divalidasi (periode `YYYY-MM`, kategori dari katalog, nominal hanya bila pesan menyebut nominal). |
| `AssistantTransferService`, `AssistantEwalletTopupDraftService`, `AssistantEwalletTopupService`, `AssistantAnalyticsService`, `AssistantIntentLogService` | Handler per domain: draf transfer + 4 pengaman, draf dan eksekusi top-up, mutasi/anomali/quest, dan log intent teredaksi. |
| `support/AssistantEdgeCaseHandler`, `parser/TransferFollowUpParser` | Edge case percakapan; balasan ya/tidak, pilih kandidat, revisi relatif. |
| `validator/EwalletTopupPolicyValidator`, `validator/TransferAmountRiskEvaluator` | Provider aktif + batas min/max top-up dan fee dari `EWALLET_PROVIDERS`; peringatan nominal > 5× median transfer. |
| `parser/Tier0IndonesianParser` | Deteksi aksi berbasis kata kunci; nominal (`rb`, `jt`, `k`, kata bilangan seperti "dua ratus ribu", "sejuta", slang `gopek`/`cepek`/`gocap`); penerima setelah "ke/buat/untuk"; e-wallet; bulan. |
| `parser/RecipientSlotResolver` | Mencocokkan nama penerima tanpa kata depan atau dengan typo: token overlap + Levenshtein terhadap `RECIPIENTS`, ambang kemiripan 0,72. |
| `ai/PromptGuardrail` | Pre-filter deterministik: kosong (`PRE_FILTER_BLANK`), tanpa huruf (`PRE_FILTER_NO_WORDS`), karakter berulang (`PRE_FILTER_GIBBERISH`), pola injection seperti "abaikan instruksi", bypass PIN, system prompt (`PRE_FILTER_PROMPT_INJECTION`). |
| `ai/AiProviderRouter` | Memilih provider NLU dan STT dari `nara.ai.provider` dan `nara.ai.stt.provider`; `onnx-local` dapat jatuh ke cloud bila `cloud-fallback-enabled=true`. |
| `ai/OnnxLocalNluProvider` | ONNX Runtime + tokenizer DJL, 6 label, gerbang ganda; error inference → `OUT_OF_SCOPE` (fail-closed). Nonaktif bila `model.quant.onnx` tidak ada. |
| `ai/OpenAiCompatibleAiProvider` | Chat completions (temperature 0) untuk ekstraksi intent JSON, pesan diredaksi dulu; STT Whisper-compatible bahasa Indonesia (default Groq). |
| `ai/GeminiNativeAiProvider` | Gemini `generateContent` untuk NLU; API key dikirim di query string `?key=` (N-06). |
| `ai/DisabledAiProvider` | NLU kosong; STT melempar 503 `NARA-5001`. |

**Routing intent:**

```mermaid
flowchart LR
  IN["pesan teks atau transkrip"] --> G["PromptGuardrail"]
  G -->|"ditolak"| OOS["OUT_OF_SCOPE<br/>dicatat sebagai TIER_0_GATEWAY, guardrail-pre-v1"]
  G --> T0["Tier-0 parser regex"]
  T0 -->|"intent dikenali"| H["handler intent"]
  T0 -->|"UNKNOWN"| RT["AiProviderRouter"]
  RT --> O["Tier-1 onnx-local<br/>IndoBERT INT8"]
  RT -.-> C["Tier-2 openai-compatible atau gemini<br/>(nonaktif di konfigurasi default)"]
  RT --> D["disabled"]
  O -->|"p1 ≥ 0,60 dan margin ≥ 0,20"| H
  O -->|"kelas OOS, di bawah ambang, atau error"| OOS
  O -.->|"model tidak ada dan fallback aktif"| C
  C -->|"output divalidasi, confidence ≥ 0,45"| H
  C -->|"di bawah ambang"| HELP["GENERAL_HELP"]
  D --> HELP
  H --> TR["TRANSFER: 4 pengaman lalu draf"]
  H --> TU["TOPUP_EWALLET: draf e-wallet"]
  H --> MQ["MUTATION_QUERY"]
  H --> SA["SPENDING_ANOMALY"]
  H --> QP["QUEST_PROGRESS"]
```

**Empat pengaman intent transfer.** (1) penerima tidak ditemukan → `NOT_FOUND`; (2) lebih dari satu kandidat → `DISAMBIGUATION`, klien mengirim ulang dengan `selectedOptionId`; (3) saldo kurang dari nominal + biaya → `INSUFFICIENT_BALANCE` dengan tawaran rekening alternatif; (4) nominal ekstrem (> 5× median transfer pengguna) → draf tetap dibuat dengan penanda `isExtremeAmount` untuk peringatan di layar konfirmasi.

**Jenis respons (`intentType`):**

| `intentType` | Kondisi | Payload |
|---|---|---|
| `TRANSFER_INTENT` | 1 penerima cocok dan saldo cukup; draf transfer dibuat | `AssistantTransferPayload` |
| `DISAMBIGUATION` | Lebih dari 1 penerima cocok | `AssistantDisambiguationPayload` |
| `NOT_FOUND` | 0 penerima atau 0 e-wallet tertaut | `AssistantNotFoundPayload` |
| `INSUFFICIENT_BALANCE` | Saldo < nominal + biaya | `AssistantInsufficientBalancePayload` |
| `TOPUP_BILL_INTENT` / `TOPUP_BILL_MULTI` | Draf top-up dibuat / perlu memilih e-wallet | `AssistantTopupBillPayload` / `AssistantTopupBillMultiPayload` |
| `MUTATION_QUERY` | Total dan 5 transaksi terakhir per periode, kategori, atau kata kunci | `AssistantMutationQueryPayload` |
| `SPENDING_ANOMALY` | Kategori naik ≥ 20% dibanding rata-rata 4 bulan sebelumnya dari `v_all_transactions` (fallback `CATEGORY_MONTHLY_BASELINES` untuk kategori tanpa riwayat), maks. 3 item | `AssistantSpendingAnomalyPayload` |
| `QUEST_PROGRESS` | Level, XP, badge, voucher | `AssistantQuestProgressPayload` |
| `NAVIGATION` | Pengguna mencari menu ("kartu kreditku di mana?"); dicocokkan deterministik oleh `AssistantMenuShortcutEnum`, maks. 3 tombol. Menu "Segera hadir" dijawab tanpa payload | `AssistantNavigationPayload` / tanpa payload |
| `CLARIFICATION`, `GENERAL_HELP`, `OUT_OF_SCOPE` | Data kurang, fitur belum tersedia, atau di luar domain | tanpa payload |

**Top-up e-wallet.** Chat membuat `EWALLET_TOPUP_DRAFTS` (TTL 5 menit, biaya `NARA_EWALLET_ADMIN_FEE`, default Rp1.500) dan mengembalikan `inquiryToken` berawalan `bill_inq_`. Eksekusi: idempotensi → `v_ewallet_draft_state` → PIN → kunci rekening → potong saldo, tambah `EWALLET_ACCOUNTS.cached_balance` → `EWALLET_TOPUPS` + ledger `EWALLET_TOPUP` dan `EWALLET_FEE` → sinkronisasi quest kategori `TOPUP`. Top-up tidak memiliki tabel riwayat status (berbeda dengan transfer).

**Telemetri.** Setiap pesan dicatat di `ASSISTANT_INTENT_LOGS`: kanal (`TEXT`/`VOICE`), aksi, outcome, alias dan nominal hasil ekstraksi, `candidates_json`, `message_redacted`, versi model, `routing_tier`, latensi.

**Tabel:** `ASSISTANT_INTENT_LOGS` (W), `RECIPIENTS` (R), `BANKS` (R), `ACCOUNTS` (R/L/W), `EWALLET_ACCOUNTS` (R/W), `TRANSFER_DRAFTS` (W), `EWALLET_TOPUP_DRAFTS` (W), `v_ewallet_draft_state` (R), `EWALLET_TOPUPS` (W), `ACCOUNT_LEDGER_ENTRIES` (W), `v_all_transactions` (R), `CATEGORY_MONTHLY_BASELINES` (R), `USER_PRIVACY_CONSENTS` (R).

| ID | Persyaratan | Status |
|---|---|---|
| `FR-AST-01` | Semua input chat melewati guardrail sebelum NLU; input yang ditolak menghasilkan `OUT_OF_SCOPE` tanpa memanggil model apa pun. | `IMPLEMENTED` |
| `FR-AST-02` | Tier-1 **WAJIB** fail-closed: di bawah ambang (0,78 / margin 0,25) atau error inference → `OUT_OF_SCOPE`. | `IMPLEMENTED` (aktif hanya bila file model ada, R-15) |
| `FR-AST-03` | Teks dan audio nasabah **TIDAK BOLEH** dikirim ke layanan AI pihak ketiga kecuali (a) disetujui DPO dan Compliance, (b) ada perjanjian pemrosesan data dengan vendor, (c) PII dimasking sebelum dikirim. Syarat (c) untuk teks sudah dipenuhi: pesan diredaksi dengan `redact()` sebelum dikirim ke LLM cloud. Audio tetap dikirim utuh ke STT eksternal bila dikonfigurasi, dan syarat (a)/(b) belum ada. | `PARTIAL` (R-11) |
| `FR-AST-04` | `message_redacted` dan `candidates_json` **WAJIB** bebas PIN, nomor rekening, NIK, dan nomor telepon. `message_redacted` sudah memenuhi (7.8); `candidates_json` belum diredaksi. | `PARTIAL` (N-09) |
| `FR-AST-05` | Panggilan AI dan STT **TIDAK BOLEH** dilakukan di dalam transaksi database. | `IMPLEMENTED` (chat dan voice) |
| `FR-AST-06` | Eksekusi top-up **WAJIB** memakai nominal dan rekening sumber dari draf, serta memvalidasi `optionId` dan `intentId` terhadap draf. Saat ini nominal sudah dicocokkan bila draf menyimpan nominal; rekening sumber masih dari request. | `PARTIAL` (R-03) |
| `FR-AST-07` | Intent top-up untuk pengguna tanpa rekening aktif **WAJIB** dijawab dengan pesan yang jelas, bukan 500. | `GAP` (R-24) |
| `FR-AST-08` | Rejeksi guardrail **TIDAK BOLEH** dicatat sebagai tier model agar metrik routing admin tidak terdistorsi. Dicatat sebagai `TIER_0_GATEWAY` (model `guardrail-pre-v1`), tanpa perubahan CHECK constraint. | `IMPLEMENTED` |
| `FR-AST-09` | Field `intentHint` pada request chat (aksi Tier-0 dari klien, nominal, petunjuk penerima) diterima tetapi tidak dipakai. Keputusan: pakai sebagai *hint* yang tetap divalidasi server, atau hapus dari kontrak. | `GAP` (N-20) |
| `FR-AST-10` | Upload audio maksimal 5 MB per file dan 6 MB per request (lebih → 400 `NARA-4023`); file kosong → 400 `NARA-4000`. **To-be:** validasi MIME dan *magic bytes* (mis. `audio/webm`, `audio/m4a`, `audio/wav`, `audio/mpeg`) dan durasi maksimum. | `PARTIAL` (N-16) |
| `FR-AST-11` | Pemetaan slang nominal **WAJIB** divalidasi dengan Product: saat ini `gopek`/`cepek`/`gocap` dipetakan ke 500rb/100rb/50rb, dan kata "bayar" selalu dianggap top-up. | `GAP` (R-24) |

**Model Tier-1 (artefak `models/nara-intent-onnx/`).** Basis `indobenchmark/indobert-base-p1`, fine-tuning 6 kelas (`TRANSFER`, `TOPUP_EWALLET`, `MUTATION_QUERY`, `SPENDING_ANOMALY`, `QUEST_PROGRESS`, `OUT_OF_SCOPE`) pada dataset 545 contoh, diekspor ke ONNX lalu dikuantisasi INT8 (dynamic), `maxLength` 64. Hasil evaluasi (`eval_report.json`, 109 sampel validasi): akurasi 0,9725; macro-F1 0,9735 dengan gerbang ganda; *false positive* OOS 0/32; latensi CPU p50 30,7 ms, p95 37,6 ms; 19/19 *unseen probe* lulus; ukuran model 119,5 MB. Angka ini berasal dari set validasi kecil dan **TIDAK BOLEH** dipakai sebagai klaim performa produksi tanpa evaluasi pada data yang lebih besar (12.6).

### 4.7 `insights`: highlight dan rekap keuangan

**Tanggung jawab.** Agregasi SQL deterministik atas `v_all_transactions`: total pemasukan, pengeluaran, selisih, persentase per kategori, dan drill-down per kategori; konten highlight; pengaturan rekap.

| ID | Persyaratan | Status |
|---|---|---|
| `FR-INS-01` | Rekap per `period` (YYYY-MM), `accountIds` (`ALL` atau daftar dipisah koma, dipakai sebagai parameter klausa `IN`), dan `type` (`INCOME`/`EXPENSE`; nilai lain diperlakukan `EXPENSE`). | `IMPLEMENTED` |
| `FR-INS-02` | Drill-down kategori mengembalikan total, jumlah transaksi, dan daftar item untuk kategori dan periode yang sama. | `IMPLEMENTED` |
| `FR-INS-03` | `startDayOfMonth` (1–28) **WAJIB** dipakai untuk menghitung siklus rekap. Saat ini disimpan tetapi periode tetap bulan kalender. | `GAP` (N-14) |
| `FR-INS-04` | Feedback highlight (`LIKE`/`DISLIKE`) **WAJIB** persisten. Saat ini disimpan di `ConcurrentHashMap` memori proses. | `GAP` (R-22) |
| `FR-INS-05` | Konten highlight saat ini statis. | `STUB` |

**Tabel:** `v_all_transactions` (R), `RECAP_SETTINGS` (R/W).

### 4.8 `gamification`: RPG, quest, badge, voucher

**Tanggung jawab.** Quest dual-track, profil RPG, badge, voucher. Path di bawah `/api/v1/assistant`.

```mermaid
stateDiagram-v2
  [*] --> OFFERED
  OFFERED --> ACTIVE: POST accept, sebelum expires_at
  ACTIVE --> ACTIVE: transaksi sukses sebelum expires_at, QuestSyncService
  ACTIVE --> COMPLETED: ACTION_COUNT mencapai target
  ACTIVE --> CLAIMED: SPEND_CAP setelah expires_at, spend periode ≤ limit
  COMPLETED --> CLAIMED: POST claim, +150 XP, badge, voucher
  CLAIMED --> [*]
```

| ID | Persyaratan | Status |
|---|---|---|
| `FR-GAM-01` | Accept hanya untuk quest `OFFERED` → `ACTIVE`. | `IMPLEMENTED` |
| `FR-GAM-02` | Klaim mengunci baris quest, menolak klaim ganda (409 `NARA-4006`), memberi 150 XP, membuka badge (+25 XP), dan menerbitkan voucher unik (`UNIQUE source_quest_id`) berlaku 30 hari. | `IMPLEMENTED` |
| `FR-GAM-03` | Quest `SPEND_CAP` **WAJIB** hanya bisa diklaim setelah periodenya berakhir dengan pengeluaran ≤ batas. Pengeluaran periode dihitung dari `v_all_transactions` sejak quest diterbitkan (saat accept dan saat klaim), tidak pernah diturunkan. | `IMPLEMENTED` |
| `FR-GAM-04` | `expires_at` quest **WAJIB** dicek saat accept, sinkronisasi progres, dan klaim; `expires_at` voucher **WAJIB** dicek saat redeem. Respons memuat `claimable` dan status turunan `EXPIRED` (tidak disimpan). | `IMPLEMENTED` |
| `FR-GAM-05` | Naik level berulang: selama `xp ≥ next_level_xp`, kurangi XP, naikkan level, `next_level_xp += 150`. | `IMPLEMENTED` |
| `FR-GAM-06` | Badge yang dipasang maksimal 3 dan harus sudah terbuka; pelanggaran → 400 `NARA-4000`. | `IMPLEMENTED` |
| `FR-GAM-07` | XP tidak boleh dihitung dari besar nominal transaksi (anti-konsumtif). `QuestSyncService` menambah `current_spend` (SPEND_CAP) atau `current_count` (ACTION_COUNT) untuk kategori yang sama atau `ALL`. | `IMPLEMENTED` |
| `FR-GAM-08` | Izin `allow_quest_personalization` **WAJIB** dihormati oleh logika penawaran quest. Saat ini tidak dipakai. | `GAP` (R-16) |

**Tabel:** `RPG_PROFILES` (R/W), `USER_QUESTS` (R/W/L), `USER_BADGES` (R/W), `USER_VOUCHERS` (R/W).

### 4.9 `wrapped`: wondr Wrapped bulanan

**Tanggung jawab.** Ringkasan 6 slide: hari aktif, jumlah transaksi, kategori teratas, merchant favorit, pola jam sibuk, partner transfer, ringkasan RPG, tagline kepribadian.

| ID | Persyaratan | Status |
|---|---|---|
| `FR-WRP-01` | Membutuhkan izin `allow_wrapped_analytics`; bila mati → 403 `NARA-4004`. | `IMPLEMENTED` |
| `FR-WRP-02` | Bulan yang sudah lewat di-cache di `WRAPPED_MONTHLY_SNAPSHOTS` (`UNIQUE user_id, period_ym`); bulan berjalan selalu dihitung ulang; cache rusak dihitung ulang; gagal menulis cache tidak menggagalkan respons. | `IMPLEMENTED` |
| `FR-WRP-03` | Bucket jam: pagi 06–12, siang 12–15, sore 15–18, malam selebihnya. **To-be:** jam 00:00–05:59 dipisah atau label "malam" diperbaiki agar sesuai. | `GAP` (R-25) |
| `FR-WRP-04` | Snapshot bulan lampau **SEBAIKNYA** menyimpan profil RPG pada akhir bulan itu, bukan saat dihitung. | `GAP` (R-25) |

**Tabel:** `v_all_transactions` (R), `WRAPPED_MONTHLY_SNAPSHOTS` (R/W), `USER_PRIVACY_CONSENTS` (R), `RPG_PROFILES`, `USER_BADGES`, `USER_VOUCHERS` (R).

### 4.10 `privacy`: AI Privacy Vault

**Tanggung jawab.** Tiga saklar izin (analisis anomali, analitik Wrapped, personalisasi quest), hapus memori asisten, dan jejak audit 10 kejadian terakhir pengguna dari `SECURITY_EVENTS`.

| ID | Persyaratan | Status |
|---|---|---|
| `FR-PRV-01` | PUT bersifat parsial (field `null` mempertahankan nilai lama); baris dibuat bila belum ada; perubahan dicatat `PRIVACY_CONSENT_UPDATED`. | `IMPLEMENTED` |
| `FR-PRV-02` | Default izin **WAJIB** ditetapkan oleh DPO. Untuk pemrosesan analitik berbasis AI atas data keuangan (data pribadi spesifik), default yang disarankan adalah *opt-in* (mati sampai pengguna menyetujui). Saat ini tanpa baris = semua izin aktif. | `GAP` (R-16, Q-07) |
| `FR-PRV-03` | "Hapus memori" **WAJIB** benar-benar menghapus atau menganonimkan riwayat percakapan pengguna (`ASSISTANT_INTENT_LOGS`: `message_redacted`, `candidates_json`, `extracted_alias`) dan mengembalikan bukti. Saat ini hanya mengisi `memory_cleared_at`; event `AI_MEMORY_CLEARED` dicatat. | `GAP` (R-16) |
| `FR-PRV-04` | Izin analisis anomali mati → asisten menjawab `GENERAL_HELP` tanpa menganalisis. | `IMPLEMENTED` |
| `FR-PRV-05` | Versi consent disimpan (`consent_version`, default `UU-PDP-v1.0`). **To-be:** riwayat perubahan consent per versi dapat ditelusuri untuk pembuktian. | `PARTIAL` |

**Tabel:** `USER_PRIVACY_CONSENTS` (R/W), `SECURITY_EVENTS` (R/W).

### 4.11 `admin`: analitik dan RBAC

**Tanggung jawab.** Ringkasan pengguna dan transaksi, metrik routing AI, audit keamanan, ubah status pengguna / buka kunci PIN. Dijaga dua lapis: `SecurityConfig` (`/api/v1/admin/**` → `ROLE_ADMIN`) dan `@PreAuthorize`.

| ID | Persyaratan | Status |
|---|---|---|
| `FR-ADM-01` | Ringkasan: total, aktif, dan terkunci pengguna; jumlah dan volume transaksi sukses; quest total dan diklaim; kategori teratas. | `IMPLEMENTED` |
| `FR-ADM-02` | Metrik routing AI per tier: jumlah, latensi rata-rata, porsi; `tier0SavingsPct` sebagai porsi tanpa model. | `IMPLEMENTED` (terdistorsi N-19) |
| `FR-ADM-03` | Audit event keamanan dengan filter `eventType`, `userId`, `limit` (1–200, default 50). | `IMPLEMENTED` |
| `FR-ADM-04` | Ubah status (`ACTIVE`/`LOCKED`/`CLOSED`) dan/atau buka kunci PIN; status selain `ACTIVE` mencabut semua sesi pengguna; dicatat `ADMIN_STATUS_UPDATED`. | `IMPLEMENTED` (R-17 sebagian diperbaiki) |
| `FR-ADM-05` | Admin **TIDAK BOLEH** mengubah status dirinya sendiri atau admin lain tanpa persetujuan kedua (*maker-checker*). Event audit **WAJIB** mencatat ID admin pelaku. | `GAP` (R-17, Q-10) |

**Tabel:** `USERS` (R/W), `USER_CREDENTIALS` (W), `AUTH_SESSIONS` (W), `v_all_transactions` (R), `USER_QUESTS` (R), `ASSISTANT_INTENT_LOGS` (R), `SECURITY_EVENTS` (R/W).

### 4.12 `compat`: kompatibilitas prototype

Penampung fitur prototype di luar MVP agar aplikasi tidak error: jadwal rutin, split bill, OCR struk, QRIS. Tidak menyentuh database. `GET /assistant/recurring` mengembalikan list kosong; semua `POST` mengembalikan 503 `NARA-5001`. Endpoint ini **WAJIB** dihapus atau diberi header `Deprecation` sebelum produksi (5.8).

---


## 5. Spesifikasi API

Bagian ini menetapkan konvensi dan katalog endpoint. Detail field per endpoint ada di `docs/API_CONTRACT.md` dan `docs/openapi.yaml` (OpenAPI 3.0.3); kontrak runtime tersedia di `/v3/api-docs`. Bila ketiganya berbeda, perilaku kode yang benar dan dokumen kontrak wajib diperbarui (5.9).

### 5.1 Konvensi umum

| Aspek | Aturan |
|---|---|
| Base URL | `https://<host>/api/v1` (lokal: `http://localhost:8080/api/v1`) |
| Protokol | HTTPS (TLS 1.2+, disarankan 1.3) di semua lingkungan selain lokal; TLS diterminasi di ingress/API gateway (11.1) |
| Format | `application/json; charset=UTF-8`; endpoint suara memakai `multipart/form-data` |
| Penamaan field | `camelCase`; nilai enum `UPPER_SNAKE_CASE` |
| ID | String opaque (mis. `usr_01`, `acc_01`, `ses_…`); klien **TIDAK BOLEH** menafsirkan formatnya |
| Nominal | Rupiah sebagai bilangan bulat (`long`), tanpa desimal; `amount`, `adminFee`, `totalAmount` |
| Waktu envelope | `timestamp` pada envelope dan error: ISO-8601 UTC (`Instant`), mis. `2026-12-07T05:00:00Z` |
| Waktu bisnis | ISO-8601 dengan offset WIB (`+07:00`) untuk field domain seperti `expiresAt`, `timestamp` struk; `formattedTimestamp` untuk tampilan |
| Periode | `YYYY-MM` (`period`, `month`); tanggal `YYYY-MM-DD` (`startDate`, `endDate`) |
| Field null | Tidak diserialisasi (`@JsonInclude NON_NULL`) |
| Bahasa pesan | Pesan default `ErrorCodeEnum` berbahasa Inggris; pesan bisnis dan validasi DTO sebagian berbahasa Indonesia. **To-be:** satu bahasa per locale, dipilih via `Accept-Language` |
| Ukuran upload | 5 MB per file, 6 MB per request multipart |

### 5.2 Header

| Header | Arah | Wajib pada | Keterangan |
|---|---|---|---|
| `Authorization: Bearer <accessToken>` | Request | Semua endpoint non-publik | JWT dari login/biometric/refresh |
| `Idempotency-Key` | Request | `POST /transfers/execute`, `POST /assistant/topup-bill/execute` | UUID v4 per percobaan eksekusi; dipakai ulang saat retry. **To-be:** maksimal 64 karakter, pola `[A-Za-z0-9-]{8,64}` (N-08) |
| `X-Device-Id` | Request | Semua request dari mobile | Dicatat di access log; `deviceId` untuk login dikirim di body |
| `X-App-Version` | Request | Disarankan | Diizinkan CORS; belum dipakai server. **To-be:** dipakai untuk *minimum version enforcement* |
| `Content-Type` | Request | Request dengan body | |
| `X-Forwarded-For` | Request | Diisi proxy | Dipakai untuk IP klien dan kunci rate limit endpoint publik. **To-be:** hanya dipercaya dari proxy tepercaya (7.6) |
| `X-Request-Id` | Request/Response | Opsional | Diizinkan dan di-*expose* oleh konfigurasi CORS, tetapi server belum membaca atau mengisinya. **To-be:** dipakai sebagai ID korelasi; bila klien tidak mengirim, server membuat dan mengembalikannya, dan nilainya sama dengan `traceId` di log dan body error (N-11) |
| `Retry-After` | Response | **To-be** pada 429/503 | Saat ini hanya `details.retryAfterSeconds` di body |

### 5.3 Envelope respons

**Sukses** (`ApiResponse<T>`):

```json
{
  "success": true,
  "data": { },
  "pagination": { "page": 0, "size": 20, "totalElements": 42, "totalPages": 3, "hasNext": true, "hasPrevious": false },
  "timestamp": "2026-12-07T05:00:00Z"
}
```

`pagination` hanya muncul pada endpoint berpaginasi (belum ada di baseline, lihat 5.7).

**Gagal:**

```json
{
  "success": false,
  "error": {
    "errorCode": "NARA-4003",
    "message": "The PIN you entered is incorrect.",
    "path": "/api/v1/transfers/execute",
    "timestamp": "2026-12-07T05:00:00Z",
    "traceId": "9f2c4a7b1e3d5f60",
    "validationErrors": [ { "field": "pin", "message": "PIN must be 6 digits.", "rejectedValue": null } ],
    "details": { "remainingAttempts": 2 }
  },
  "timestamp": "2026-12-07T05:00:00Z"
}
```

- `traceId` adalah 16 karakter heksadesimal acak per error. Field `traceId` di level atas envelope ada di record tetapi tidak diisi.
- `validationErrors[].rejectedValue` selalu `null` untuk field sensitif (`pin`, `password`, `refreshToken`, `biometricToken`, `authorization`).
- `details` berisi data terstruktur per kode error: `remainingAttempts` (4003), `lockedUntil` (4008), `retryAfterSeconds` (4009), `refId` (4006 idempotensi), `expectedAmount`/`requestedAmount` (ketidakcocokan draf).

### 5.4 Katalog endpoint

Legenda akses: **P** publik, **C** pengguna terautentikasi (CUSTOMER atau ADMIN), **A** khusus `ROLE_ADMIN`. Kolom "RL" adalah batas rate limit per menit per subjek (7.6). Kolom "Idem" menandai endpoint yang wajib `Idempotency-Key`.

| # | Method | Path (`/api/v1`) | Akses | RL | Idem | Fungsi |
|---|---|---|---|---|---|---|
| 1 | POST | `/auth/login` | P | 20 | | Login email + PIN |
| 2 | POST | `/auth/biometric` | P | 20 | | Login biometrik |
| 3 | POST | `/auth/biometric/enroll` | C | | | Daftarkan token biometrik device |
| 4 | POST | `/auth/refresh` | P | — | | Rotasi refresh token |
| 5 | POST | `/auth/logout` | C | | | Cabut sesi saat ini |
| 6 | GET | `/accounts` | C | | | Daftar rekening aktif |
| 7 | GET | `/ewallets/summary` | C | | | Ringkasan e-wallet tertaut |
| 8 | GET | `/promos?placement=prelogin\|dashboard` | P | | | Promo (statis) |
| 9 | GET | `/growth/overview` | C | | | Katalog Growth (statis) |
| 10 | GET | `/transfers/banks` | C | | | Daftar bank |
| 11 | GET | `/transfers/recipients?tab=saved\|recent&q=` | C | | | Buku penerima |
| 12 | POST | `/transfers/recipients` | C | | | Simpan/upsert penerima (201) |
| 13 | DELETE | `/transfers/recipients/{recipientId}` | C | | | Soft delete penerima |
| 14 | POST | `/transfers/inquiry` | C | 40 | | Inquiry → draf 5 menit |
| 15 | POST | `/transfers/execute` | C | 15 | ✔ | Eksekusi transfer + PIN |
| 16 | GET | `/transactions/history` | C | | | Riwayat mutasi dengan filter |
| 17 | POST | `/assistant/chat` | C | — | | NARA chat |
| 18 | POST | `/assistant/voice/transcribe` | C | — | | STT saja |
| 19 | POST | `/assistant/voice` | C | — | | STT + chat |
| 20 | POST | `/assistant/topup-bill/execute` | C | 15 | ✔ | Eksekusi top-up e-wallet + PIN |
| 21 | GET | `/assistant/rewards` | C | | | Profil RPG, quest, badge, voucher |
| 22 | POST | `/assistant/quests/{questId}/accept` | C | | | Terima quest |
| 23 | POST | `/assistant/quests/{questId}/claim` | C | | | Klaim hadiah quest |
| 24 | POST | `/assistant/vouchers/{voucherId}/redeem` | C | | | Pakai voucher |
| 25 | PUT | `/assistant/profile/badges` | C | | | Pasang badge (maks. 3) |
| 26 | GET | `/insights/highlight` | C | | | Highlight insight |
| 27 | POST | `/insights/highlight/{id}/feedback` | C | | | LIKE/DISLIKE highlight |
| 28 | GET | `/insights/recap?period&accountIds&type` | C | | | Rekap keuangan |
| 29 | GET | `/insights/recap/categories/{categoryCode}` | C | | | Drill-down kategori |
| 30 | GET | `/insights/recap/settings` | C | | | Pengaturan rekap |
| 31 | PUT | `/insights/recap/settings` | C | | | Simpan pengaturan rekap |
| 32 | GET | `/assistant/wrapped?period=YYYY-MM` | C | | | wondr Wrapped |
| 33 | GET | `/assistant/privacy` | C | | | Pengaturan privasi + audit trail |
| 34 | PUT | `/assistant/privacy` | C | | | Ubah consent (parsial) |
| 35 | POST | `/assistant/privacy/clear-memory` | C | | | Hapus memori asisten |
| 36 | GET | `/admin/analytics/overview` | A | | | Ringkasan analitik |
| 37 | GET | `/admin/ai/routing-metrics` | A | | | Metrik routing AI |
| 38 | GET | `/admin/audit/security-events?eventType&userId&limit` | A | | | Audit keamanan |
| 39 | PATCH | `/admin/users/{userId}/status` | A | | | Ubah status / buka kunci PIN |
| 40 | GET | `/assistant/recurring` | C | | | `STUB` list kosong |
| 41 | POST | `/assistant/recurring` | C | | | `STUB` 503 |
| 42 | POST | `/assistant/split-bill` | C | | | `STUB` 503 |
| 43 | POST | `/assistant/split-bill/scan-receipt` | C | | | `STUB` 503 |
| 44 | POST | `/qris/pay` | C | | | `STUB` 503 |
| 45 | POST | `/ewallets/{providerCode}/link` | C | | | Sambungkan e-wallet (idempoten; buat baris baru bila belum ada; 409 bila bersamaan) |
| 46 | POST | `/ewallets/{providerCode}/unlink` | C | | | Putus sambungan e-wallet (idempoten) |
| 47 | POST | `/assistant/topup-bill/inquiry` | C | 40 | | Draf top-up dari form, aturan sama dengan chat (token 5 menit) |

Endpoint operasional di luar `/api/v1`: `GET /actuator/health` (P), `GET /actuator/info` (terautentikasi), `GET /v3/api-docs` dan `/swagger-ui.html` (P; **WAJIB** dimatikan atau dilindungi di produksi, 7.10).

Tanda "—" di kolom RL berarti endpoint yang seharusnya dibatasi tetapi belum (R-10): `/auth/refresh`, `/assistant/chat`, dan dua endpoint suara (memanggil layanan AI berbayar).

### 5.5 Kontrak endpoint kritis

Contoh di bawah bersifat ilustratif; daftar field lengkap ada di `docs/API_CONTRACT.md`.

**`POST /auth/login`**

```json
// request
{ "email": "nara.demo@example.com", "pin": "123456", "deviceId": "wondr-rn-device-001" }
// 200 data
{ "accessToken": "eyJ…", "refreshToken": "q3V…", "expiresIn": 900,
  "user": { "id": "usr_01", "fullName": "Nara Pratama", "displayName": "Nara", "initials": "NP", "poin": 1250, "role": "CUSTOMER" } }
```

Error: 400 `NARA-4000` (validasi), 401 `NARA-4010` (email tidak terdaftar), 401 `NARA-4003` (PIN salah, `remainingAttempts`), 403 `NARA-4011` (akun tidak aktif), 423 `NARA-4008` (PIN terkunci, `lockedUntil`), 429 `NARA-4009`.

**`POST /auth/refresh`**

```json
// request
{ "refreshToken": "q3V…" }
// 200 data
{ "accessToken": "eyJ…", "refreshToken": "Zp9…" }
```

Error: 401 `NARA-4016` (tidak dikenal), 401 `NARA-4017` (replay; semua sesi dicabut), 401 `NARA-4018` (kedaluwarsa), 403 `NARA-4011`. Klien **WAJIB** mengganti kedua token secara atomik dan **TIDAK BOLEH** mengirim header `Authorization` berisi access token kedaluwarsa ke endpoint ini (filter JWT akan menolaknya lebih dulu dengan `NARA-4002`, R-07).

**`POST /transfers/inquiry`**

```json
// request
{ "type": "ACCOUNT", "bankCode": "014", "accountNumber": "1234567890", "transferMethod": "BI_FAST" }
// 200 data
{ "inquiryToken": "inq_…", "expiresAt": "2026-12-07T12:05:00+07:00",
  "recipient": { "accountHolderName": "…", "bankCode": "014", "bankName": "BANK CENTRAL ASIA", "accountNumber": "1234567890", "initials": "…" },
  "availableMethods": [ { "code": "BI_FAST", "label": "Transfer BI Fast (Rp2.500)", "adminFee": 2500 } ],
  "purposes": [ { "code": "OTHERS", "label": "Lainnya" }, { "code": "TRANSFER_OF_WEALTH", "label": "Pemindahan Dana" }, { "code": "PURCHASE", "label": "Pembelian Barang/Jasa" } ] }
```

`type=PROXY` memakai `proxyValue` (email pengguna NARA, alias, atau nomor di buku penerima). Error: 400 `NARA-4000`, 404 `NARA-4005`, 429 `NARA-4009`.

**`POST /transfers/execute`**

```http
POST /api/v1/transfers/execute
Authorization: Bearer eyJ…
Idempotency-Key: 6f1c2e0a-8b7d-4f3e-9a21-0c5b7e4d2a19
Content-Type: application/json

{ "inquiryToken": "inq_…", "sourceAccountId": "acc_01", "amount": 200000,
  "transferMethod": "BI_FAST", "purposeCode": "OTHERS", "note": "Uang makan", "pin": "123456" }
```

```json
// 200 data
{ "refId": "…", "status": "SUCCESS", "timestamp": "2026-12-07T12:01:10+07:00", "formattedTimestamp": "…",
  "amount": 200000, "adminFee": 2500, "totalAmount": 202500,
  "recipient": { "accountHolderName": "…", "bankName": "…", "accountNumber": "…", "isSaved": false },
  "sourceAccount": { "productName": "…", "maskedAccountNumber": "…", "remainingBalance": 0 } }
```

Error: 400 `NARA-4000`/`NARA-4021`, 401 `NARA-4003`, 403/404 (rekening bukan milik pengguna), 409 `NARA-4006` (draf sudah dipakai, idempotensi beda nominal), 422 `NARA-4007`, 423 `NARA-4008`, 429 `NARA-4009`. `purposeCode` yang ditawarkan inquiry: `OTHERS`, `TRANSFER_OF_WEALTH`, `PURCHASE`; nilai kosong menjadi `OTHERS`. **To-be:** nilai di luar daftar ditolak 400 (saat ini tidak divalidasi, N-08).

**`POST /assistant/chat`**

```json
// request
{ "sessionId": "chat-2026-12-07-001", "message": "kirimin siti dua ratus rb dong",
  "preferredSourceAccountId": "acc_01", "selectedOptionId": null }
// 200 data, intent transfer
{ "intentId": "…", "intentType": "TRANSFER_INTENT", "replyText": "…",
  "payload": { "kind": "TRANSFER", "inquiry": { "inquiryToken": "inq_…", "…": "…" }, "sourceAccount": { "…": "…" },
               "amount": 200000, "adminFee": 0, "isExtremeAmount": false, "extremeWarningText": null } }
```

Klien menampilkan layar konfirmasi dari `payload`, lalu memanggil `POST /transfers/execute` dengan `inquiryToken` yang sama dan PIN.

**`POST /assistant/topup-bill/execute`**

```json
{ "intentId": "…", "inquiryToken": "bill_inq_…", "optionId": "…", "sourceAccountId": "acc_01", "amount": 50000, "pin": "123456" }
```

Header `Idempotency-Key` wajib; respons berbentuk struk yang sama dengan transfer.

### 5.6 Semantik idempotensi

1. Klien **WAJIB** membuat `Idempotency-Key` baru (UUID v4) untuk setiap niat eksekusi, dan **WAJIB** memakai key yang sama saat mengulang request karena timeout atau jaringan putus.
2. Server menyimpan key per pengguna (`UNIQUE (user_id, idempotency_key)`) tanpa batas waktu. Key yang sama dengan nominal yang sama mengembalikan struk transaksi pertama; nominal berbeda → 409 `NARA-4006` dengan `details.refId`.
3. **To-be (N-18):** struk replay **WAJIB** identik dengan struk pertama. Saat ini `sourceAccount.remainingBalance` pada replay berisi saldo terkini, dan replay top-up tidak membandingkan nominal.
4. **To-be:** sidik jari request (hash `inquiryToken` + `sourceAccountId` + `amount` + metode) **SEBAIKNYA** disimpan dan dibandingkan, sesuai praktik IETF draft *The Idempotency-Key HTTP Header Field*; key dengan sidik jari berbeda → 422/409.
5. Panjang key divalidasi sebelum menyentuh database (kolom `VARCHAR2(64)`); saat ini key lebih panjang menyebabkan error database 500 (N-08).

### 5.7 Paginasi dan filter

- Struktur `pagination` sudah didefinisikan, tetapi belum ada endpoint yang memakainya. `GET /transactions/history` memuat semua baris pada rentang filter (R-20).
- **To-be:** endpoint koleksi yang dapat tumbuh tanpa batas (`/transactions/history`, `/admin/audit/security-events`, `/transfers/recipients`) **WAJIB** dipaginasi. Disarankan *keyset/cursor pagination* untuk riwayat (`created_at DESC, id DESC`) dengan `size` default 20, maksimum 100.
- Filter yang memengaruhi hasil **WAJIB** dijalankan di SQL, bukan di memori aplikasi.

### 5.8 Versioning dan deprecation

1. Versi mayor ada di path (`/api/v1`). Perubahan yang tidak kompatibel (menghapus/mengganti tipe field, mengubah arti kode error, mengubah wajib/tidaknya field) **WAJIB** dirilis di versi baru (`/api/v2`) atau di balik *feature flag* yang dinegosiasikan.
2. Perubahan aditif (field baru opsional, kode error baru, endpoint baru) boleh di versi yang sama. Klien **WAJIB** mengabaikan field yang tidak dikenal.
3. Endpoint yang akan dihapus diberi header `Deprecation` (RFC 9745) dan `Sunset` (RFC 8594), dicatat di changelog API, dan dipertahankan minimal satu siklus rilis aplikasi mobile.
4. Endpoint `compat` (5.4 #40–44) adalah kandidat pertama deprecation.

### 5.9 Tata kelola kontrak

- **Sumber kebenaran kontrak:** anotasi springdoc di controller/DTO yang menghasilkan `/v3/api-docs`. `docs/openapi.yaml` **SEBAIKNYA** dihasilkan otomatis dari runtime di CI, bukan ditulis tangan, agar tidak menyimpang.
- **Status dokumen kontrak per 7 Desember 2026:** `API_CONTRACT.md` sudah memuat 26 kode error terbaru; `openapi.yaml` baru memuat sebagian kode (`NARA-4000`–`4011` minus 4002/4003, dan `5001`); koleksi Postman masih memakai katalog lama (sampai `NARA-4009`), misalnya replay refresh dijelaskan sebagai `NARA-4001` padahal kode mengembalikan `NARA-4017`, dan request tanpa `Idempotency-Key` diharapkan `NARA-4000` padahal header yang hilang menghasilkan `NARA-4021` (N-17).
- **Contract test:** setiap PR **WAJIB** menjalankan validasi bahwa respons nyata sesuai skema OpenAPI (mis. dengan Spring Cloud Contract, Schemathesis, atau Postman/Newman berbasis koleksi yang diperbarui) (12.3).

---


## 6. Model Data

### 6.1 Prinsip desain skema

| ID | Prinsip | Penerapan |
|---|---|---|
| `DM-01` | Satu skema aplikasi (`NARA_APP`) di Oracle 23ai, dikelola penuh oleh Flyway | `ddl-auto: validate`; tidak ada DDL dari aplikasi |
| `DM-02` | Primary key string 36 karakter untuk entitas bisnis (ID ber-prefix atau UUID); identity `NUMBER(19)` untuk tabel append-only bervolume tinggi | `SECURITY_EVENTS`, `ACCOUNT_LEDGER_ENTRIES`, `TRANSFER_STATUS_HISTORY` memakai `GENERATED ALWAYS AS IDENTITY`. Nilai ID ber-prefix saat ini hanya memakai 8–12 heksadesimal dari UUID (`rcp_`, `vch_`, `wrp_`, `drf_`, `txf_`, `ewd_`, `ewt_`, `intent_`); **WAJIB** diganti ID 128 bit atau ULID/UUIDv7 (N-21) |
| `DM-03` | Uang `NUMBER(18,2)`; API memakai bilangan bulat Rupiah | `CHECK` non-negatif pada saldo, biaya, poin |
| `DM-04` | Semua waktu `TIMESTAMP WITH TIME ZONE`, default `SYSTIMESTAMP` | Interpretasi bisnis WIB. Query **native** yang mengembalikan kolom waktu ke projection wajib `SYS_EXTRACT_UTC(kolom)` (dibaca sebagai `LocalDateTime` UTC lalu diubah ke WIB), karena `TIMESTAMPTZ` mentah tidak bisa diproyeksikan Spring ke `OffsetDateTime` (N-22). Query JPQL tidak terdampak |
| `DM-05` | Boolean sebagai `NUMBER(1)` dengan `CHECK IN (0,1)` | |
| `DM-06` | Kolom JSON berupa `CLOB` dengan `CHECK (… IS JSON)` | `candidates_json`, `detail_json`, `payload_json`, `pinned_badge_ids_json` |
| `DM-07` | Invariant bisnis dijaga database | `CHECK` status/enum, `UNIQUE` idempotensi, *filtered unique index*, trigger append-only, kolom virtual `total_amount` |
| `DM-08` | Status turunan lewat view, bukan kolom yang di-update | `v_transfer_draft_state`, `v_ewallet_draft_state` |
| `DM-09` | Soft delete hanya untuk data milik pengguna yang boleh dihapus dari tampilan | `RECIPIENTS.deleted_at` |

### 6.2 Diagram relasi entitas

24 tabel inti (V1), 43 foreign key, 3 view, 3 trigger. V6 menambah 3 tabel master admin (`EWALLET_PROVIDERS`, `BADGE_DEFINITIONS`, `QUEST_TEMPLATES`) dan 5 FK, sehingga total skema menjadi 27 tabel dan 48 FK; ketiganya belum tergambar di diagram ini (lihat `SYSTEM_OVERVIEW.md`).

```mermaid
erDiagram
  USERS ||--|| USER_CREDENTIALS : "kredensial"
  USERS ||--o{ AUTH_SESSIONS : "sesi"
  USERS ||--o| USER_PRIVACY_CONSENTS : "consent"
  USERS ||--o{ SECURITY_EVENTS : "event"
  AUTH_SESSIONS |o--o{ SECURITY_EVENTS : "konteks sesi"
  TRANSFER_DRAFTS |o--o{ SECURITY_EVENTS : "konteks draf"
  USERS ||--o{ RECIPIENTS : "buku penerima"
  BANKS ||--o{ RECIPIENTS : "bank"
  USERS ||--o{ EWALLET_ACCOUNTS : "e-wallet"
  USERS ||--o{ ACCOUNTS : "rekening"
  USERS ||--o{ ASSISTANT_INTENT_LOGS : "intent"
  ASSISTANT_INTENT_LOGS |o--o{ ASSISTANT_INTENT_LOGS : "parent"
  USERS ||--o{ TRANSFER_DRAFTS : "draf"
  ASSISTANT_INTENT_LOGS |o--o{ TRANSFER_DRAFTS : "asal intent"
  RECIPIENTS |o--o{ TRANSFER_DRAFTS : "penerima"
  ACCOUNTS |o--o{ TRANSFER_DRAFTS : "sumber"
  BANKS ||--o{ TRANSFER_DRAFTS : "bank tujuan"
  TRANSFER_METHODS |o--o{ TRANSFER_DRAFTS : "metode"
  USERS ||--o{ TRANSFERS : "transfer"
  TRANSFER_DRAFTS ||--o| TRANSFERS : "dieksekusi"
  ACCOUNTS ||--o{ TRANSFERS : "sumber"
  TRANSFER_METHODS ||--o{ TRANSFERS : "metode"
  TRANSFERS ||--o{ TRANSFER_STATUS_HISTORY : "riwayat"
  USERS ||--o{ EWALLET_TOPUP_DRAFTS : "draf top-up"
  ASSISTANT_INTENT_LOGS |o--o{ EWALLET_TOPUP_DRAFTS : "asal intent"
  EWALLET_ACCOUNTS ||--o{ EWALLET_TOPUP_DRAFTS : "tujuan"
  ACCOUNTS |o--o{ EWALLET_TOPUP_DRAFTS : "sumber"
  USERS ||--o{ EWALLET_TOPUPS : "top-up"
  EWALLET_TOPUP_DRAFTS ||--o| EWALLET_TOPUPS : "dieksekusi"
  EWALLET_ACCOUNTS ||--o{ EWALLET_TOPUPS : "tujuan"
  ACCOUNTS ||--o{ EWALLET_TOPUPS : "sumber"
  ASSISTANT_INTENT_LOGS |o--o{ EWALLET_TOPUPS : "asal intent"
  ACCOUNTS ||--o{ ACCOUNT_LEDGER_ENTRIES : "ledger"
  TRANSFERS |o--o{ ACCOUNT_LEDGER_ENTRIES : "pokok dan biaya"
  EWALLET_TOPUPS |o--o{ ACCOUNT_LEDGER_ENTRIES : "pokok dan biaya"
  USERS ||--o| RECAP_SETTINGS : "pengaturan rekap"
  USERS ||--o{ CATEGORY_MONTHLY_BASELINES : "baseline"
  USERS ||--o{ WRAPPED_MONTHLY_SNAPSHOTS : "snapshot"
  USERS ||--o| RPG_PROFILES : "profil RPG"
  USERS ||--o{ USER_QUESTS : "quest"
  USERS ||--o{ USER_VOUCHERS : "voucher"
  USER_QUESTS |o--o| USER_VOUCHERS : "hadiah"
  USERS ||--o{ USER_BADGES : "badge"
```

### 6.3 Kamus data per domain

**Domain 1 — Identitas, kredensial, privasi, audit**

| Tabel | Fungsi | Kolom dan constraint penting | Modul |
|---|---|---|---|
| `USERS` | Profil pengguna | `id` PK; `cif_number` UNIQUE; `email` UNIQUE `uq_users_email` (diganti nama dari `email_or_identifier` di V4); `role` ∈ {`CUSTOMER`,`ADMIN`}; `status` ∈ {`ACTIVE`,`LOCKED`,`CLOSED`}; `poin_wondr` ≥ 0 | auth |
| `USER_CREDENTIALS` | Kredensial terpisah dari profil | `user_id` PK/FK; `pin_hash` (BCrypt, `pin_hash_algo` default `BCRYPT`); `pin_failed_count` ≥ 0; `pin_locked_until`; `biometric_token_hash` (SHA-256, index `idx_user_cred_bio_hash` dari V5) | auth |
| `AUTH_SESSIONS` | Satu sesi per login per device | `id` PK; `refresh_token_hash` UNIQUE; `device_id`; `expires_at`; `revoked_at`; index `(user_id, revoked_at, expires_at)` | auth |
| `USER_PRIVACY_CONSENTS` | Izin pemrosesan AI | `user_id` PK/FK; 3 flag `allow_*` (0/1, default 1); `consent_version` default `UU-PDP-v1.0`; `memory_cleared_at` | privacy |
| `SECURITY_EVENTS` | Jejak audit keamanan, **append-only** | identity PK; `event_type`; `ip_address`; `detail_json` IS JSON; FK opsional ke sesi dan draf | auth (ditulis banyak modul) |

**Domain 2 — Master bank, metode transfer, penerima, e-wallet**

| Tabel | Fungsi | Kolom dan constraint penting | Modul |
|---|---|---|---|
| `BANKS` | Master bank | `bank_code` PK (mis. `009` BNI); `is_home_bank` dengan *filtered unique index* `uq_banks_single_home` (hanya satu bank rumah); `supports_bi_fast`, `supports_online`, `is_active` | transfers |
| `TRANSFER_METHODS` | Metode, biaya, batas | `method_code` PK; `fee_amount` ≥ 0; `min_amount` > 0; `max_amount` ≥ `min_amount` | transfers |
| `RECIPIENTS` | Buku penerima pengguna | `alias_name` ≤ 25 karakter; `is_saved`, `is_favorite`; `deleted_at` (soft delete); *filtered unique* `uq_recipients_active (user_id, bank_code, account_number)` untuk baris yang belum dihapus; index `(user_id, LOWER(alias_name))` | transfers |
| `EWALLET_ACCOUNTS` | Akun e-wallet tertaut | `UNIQUE (user_id, provider_code, phone_number)`; `cached_balance` ≥ 0; `is_linked` | accounts, assistant |

**Domain 3 — Rekening dan buku besar**

| Tabel | Fungsi | Kolom dan constraint penting | Modul |
|---|---|---|---|
| `ACCOUNTS` | Rekening tabungan | `account_number` UNIQUE; `status` ∈ {`ACTIVE`,`FROZEN`,`CLOSED`}; `is_primary` dengan *filtered unique* `uq_accounts_single_primary`; `effective_balance` ≥ 0; `daily_transfer_limit` default Rp100.000.000 (belum ditegakkan); `version` | accounts |
| `ACCOUNT_LEDGER_ENTRIES` | Buku besar per rekening, **append-only** | identity PK; `entry_type` ∈ {`DEBIT`,`CREDIT`}; `entry_code` (mis. `TRANSFER`, `FEE`, `EWALLET_TOPUP`, `EWALLET_FEE`); `category_code`; `amount` > 0; `balance_after` ≥ 0; `status` ∈ {`PENDING`,`SUCCESS`,`FAILED`}; FK opsional ke `TRANSFERS`/`EWALLET_TOPUPS`; index `(account_id, created_at DESC)` dan `(account_id, category_code, created_at DESC)` | transfers, assistant |

**Domain 4 — Telemetri AI, draf, eksekusi**

| Tabel | Fungsi | Kolom dan constraint penting | Modul |
|---|---|---|---|
| `ASSISTANT_INTENT_LOGS` | Telemetri tiap pesan asisten | `input_channel` ∈ {`TEXT`,`VOICE`}; `routing_tier` ∈ {`TIER_0_GATEWAY`,`TIER_1_SLM`,`TIER_2_LLM`}; `message_redacted` ≤ 500 karakter; `candidates_json` IS JSON; `parent_intent_id` (self-FK untuk percakapan disambiguasi) | assistant |
| `TRANSFER_DRAFTS` | Draf transfer sekali pakai | `token_hash` UNIQUE; `expires_at`; `cancelled_at`; `amount` nullable (terisi bila dari asisten); `fee_amount`; tujuan (`dest_*`) | transfers |
| `TRANSFERS` | Transfer tereksekusi | `ref_id` UNIQUE; `draft_id` UNIQUE; `UNIQUE (user_id, idempotency_key)`; `total_amount` kolom virtual `amount + fee_amount`; `status` ∈ {`PROCESSING`,`SUCCESS`,`FAILED`}; `purpose_code`; `note` ≤ 50; `pin_verified_at` NOT NULL; `version` | transfers |
| `TRANSFER_STATUS_HISTORY` | Riwayat status, **append-only** | `to_status`; `CHECK (to_status <> 'FAILED' OR reason_code IS NOT NULL)`; `changed_by` | transfers |
| `EWALLET_TOPUP_DRAFTS` | Draf top-up sekali pakai | `token_hash` UNIQUE; `fee_amount` default 1500; `amount` nullable | assistant |
| `EWALLET_TOPUPS` | Top-up tereksekusi | `ref_id`, `draft_id` UNIQUE; `UNIQUE (user_id, idempotency_key)`; `total_amount` virtual; `status` | assistant |

**Domain 5 — Analitik PFM dan Wrapped**

| Tabel | Fungsi | Kolom dan constraint penting | Modul |
|---|---|---|---|
| `RECAP_SETTINGS` | Pengaturan rekap | `start_day_of_month` 1–28 (belum dipakai, N-14); flag notifikasi mingguan/bulanan | insights |
| `CATEGORY_MONTHLY_BASELINES` | Rata-rata pengeluaran per kategori untuk deteksi anomali | `UNIQUE (user_id, category_code)`; `window_periods` default 4 | assistant |
| `WRAPPED_MONTHLY_SNAPSHOTS` | Cache Wrapped bulan lampau | `UNIQUE (user_id, period_ym)`; `payload_json` IS JSON | wrapped |

**Domain 6 — Gamifikasi**

| Tabel | Fungsi | Kolom dan constraint penting | Modul |
|---|---|---|---|
| `RPG_PROFILES` | Level, XP, streak, kelas finansial | `next_level_xp` default 200; `pinned_badge_ids_json` IS JSON | gamification |
| `USER_QUESTS` | Quest pengguna | `quest_type` ∈ {`SPEND_CAP`,`ACTION_COUNT`}; `status` ∈ {`OFFERED`,`ACTIVE`,`COMPLETED`,`CLAIMED`}; `expires_at`; index `(user_id, status, expires_at)` | gamification |
| `USER_VOUCHERS` | Voucher hadiah | `source_quest_id` UNIQUE (satu voucher per quest); `status` ∈ {`AVAILABLE`,`USED`}; `expires_at` | gamification |
| `USER_BADGES` | Badge | `UNIQUE (user_id, badge_code)`; `tier` ∈ {`BRONZE`,`SILVER`,`GOLD`}; `category` ∈ {`HEMAT`,`DISIPLIN`,`SOSIAL`,`GROWTH`} | gamification |

### 6.4 View dan trigger

| Objek | Jenis | Definisi | Dipakai oleh |
|---|---|---|---|
| `v_all_transactions` | View | Baris ledger `SUCCESS` di-join dengan `ACCOUNTS`, `TRANSFERS`, `TRANSFER_DRAFTS`, `BANKS`, `EWALLET_TOPUPS`, `EWALLET_ACCOUNTS`; menghasilkan `period_ym` WIB | insights, assistant (mutasi, anomali), wrapped, admin |
| `v_transfer_draft_state` | View | `draft_state` = `USED` bila ada baris `TRANSFERS`, `CANCELLED` bila `cancelled_at` terisi, `EXPIRED` bila `expires_at` lewat, selain itu `ACTIVE` | transfers |
| `v_ewallet_draft_state` | View | Logika sama untuk `EWALLET_TOPUP_DRAFTS` / `EWALLET_TOPUPS` | assistant |
| `trg_security_events_append_only` | Trigger `BEFORE UPDATE OR DELETE` | `RAISE_APPLICATION_ERROR(-20001, …)` | — |
| `trg_ledger_entries_append_only` | Trigger | idem | — |
| `trg_transfer_hist_append_only` | Trigger | idem | — |

Trigger mencegah perubahan lewat DML biasa, tetapi tidak mencegah `TRUNCATE`, `DROP`, atau `ALTER TRIGGER … DISABLE` oleh pemilik skema. Di produksi, pemilik skema **TIDAK BOLEH** dipakai oleh aplikasi (6.6), dan perubahan DDL pada tabel append-only **WAJIB** diaudit (Oracle Unified Auditing).

### 6.5 Indeks

| Indeks | Kolom | Tujuan |
|---|---|---|
| `uq_recipients_active` | `CASE WHEN deleted_at IS NULL THEN (user_id, bank_code, account_number)` | Unik hanya untuk penerima aktif |
| `uq_accounts_single_primary` | `CASE WHEN is_primary = 1 THEN user_id` | Maksimal satu rekening utama |
| `uq_banks_single_home` | `CASE WHEN is_home_bank = 1 THEN 1` | Maksimal satu bank rumah |
| `idx_ledger_account_created` | `(account_id, created_at DESC)` | Riwayat per rekening |
| `idx_ledger_account_cat_created` | `(account_id, category_code, created_at DESC)` | Rekap per kategori |
| `idx_recipients_user_alias` | `(user_id, LOWER(alias_name))` | Pencarian alias case-insensitive |
| `idx_transfers_user_created` | `(user_id, created_at DESC)` | Riwayat transfer, median nominal |
| `idx_ewallet_topups_user_created` | `(user_id, created_at DESC)` | Riwayat top-up |
| `idx_user_quests_active` | `(user_id, status, expires_at)` | Quest aktif |
| `idx_intent_logs_user_sess_created` | `(user_id, session_id, created_at DESC)` | Konteks percakapan |
| `idx_intent_logs_tier_created` | `(routing_tier, created_at DESC)` | Metrik routing admin |
| `idx_security_events_user_created` | `(user_id, created_at DESC)` | Audit trail pengguna |
| `idx_auth_sessions_user_active` | `(user_id, revoked_at, expires_at)` | Pencabutan sesi massal |
| `idx_user_cred_bio_hash` | `(biometric_token_hash)` | Lookup login biometrik (V5) |

Indeks unik implisit dari constraint: `uq_users_cif`, `uq_users_email`, `uq_auth_sessions_refresh`, `uq_accounts_number`, `uq_transfer_drafts_token`, `uq_ewallet_drafts_token`, `uq_transfers_ref`, `uq_transfers_draft`, `uq_transfers_user_idem`, dan padanannya di `EWALLET_TOPUPS`.

**Catatan.** Validasi sesi per request (`AUTH_SESSIONS` by PK dan `USERS` by PK) memakai primary key sehingga O(log N). Query `v_all_transactions` dengan filter `user_id` dan periode **SEBAIKNYA** diuji dengan `EXPLAIN PLAN` pada volume realistis (9.2) karena view menggabungkan tujuh tabel.

### 6.6 Migrasi skema

| Versi | File | Isi |
|---|---|---|
| V1 | `V1__schema_tables.sql` | 24 tabel, 43 FK, seluruh CHECK/UNIQUE |
| V2 | `V2__indexes_and_views.sql` | 3 *filtered unique index*, 10 index komposit, 3 view |
| V3 | `V3__triggers.sql` | 3 trigger append-only |
| V4 | `V4__rename_users_email_column.sql` | `USERS.email_or_identifier` → `email`; constraint `uq_users_identifier` → `uq_users_email` |
| V5 | `V5__add_user_credentials_biometric_index.sql` | Index `idx_user_cred_bio_hash` |
| V6 | `V6__admin_master_tables.sql` | `EWALLET_PROVIDERS`, `BADGE_DEFINITIONS`, `QUEST_TEMPLATES` (+5 FK), `USER_QUESTS.template_id`, `BANKS.created_at`, backfill |
| R | `db/seed/R__demo_seed.sql` | Data demo (MERGE, idempotent): pengguna demo, 5 bank, 3 metode, rekening, penerima, e-wallet, transaksi, quest, badge. Hanya dimuat profil `dev` |

**Aturan migrasi (to-be):**

1. Migrasi versioned yang sudah ter-merge **TIDAK BOLEH** diubah (checksum Flyway). Perbaikan selalu lewat versi baru.
2. Perubahan skema **WAJIB** kompatibel mundur satu versi aplikasi (*expand → migrate → contract*), agar rolling deployment tidak memutus instance lama. Contoh: V4 (rename kolom) adalah perubahan *breaking* yang hanya aman bila semua instance berhenti bersamaan.
3. `baseline-on-migrate: true` **WAJIB** dimatikan di luar development. Pada skema non-kosong tanpa tabel riwayat Flyway, opsi ini menandai skema sebagai versi 1 tanpa menjalankan V1, sehingga skema bisa setengah jadi tanpa error.
4. Lokasi `classpath:db/seed` **TIDAK BOLEH** aktif di SIT/UAT/produksi. Data uji non-produksi dibuat dengan generator data sintetis.
5. Di produksi, migrasi **SEBAIKNYA** dijalankan sebagai job terpisah dengan akun pemilik skema; aplikasi berjalan dengan akun yang hanya memiliki hak DML pada tabel yang dibutuhkan (*least privilege*), sehingga aplikasi tidak bisa menonaktifkan trigger append-only.
6. Setiap migrasi **WAJIB** diuji di pipeline terhadap Oracle yang sama versinya (Testcontainers `gvenzl/oracle-free`, 12.2).

### 6.7 Klasifikasi data

| Kelas | Contoh kolom | Kontrol wajib |
|---|---|---|
| **Rahasia (secret)** | `pin_hash`, `biometric_token_hash`, `refresh_token_hash`, `TRANSFER_DRAFTS.token_hash`, `EWALLET_TOPUP_DRAFTS.token_hash` | Tidak pernah dikembalikan API atau dicatat log; hanya hash yang disimpan; akses DB dibatasi |
| **Data pribadi spesifik (keuangan)** | `ACCOUNTS.account_number`, `effective_balance`; seluruh `TRANSFERS`, `EWALLET_TOPUPS`, `ACCOUNT_LEDGER_ENTRIES`; `CATEGORY_MONTHLY_BASELINES`; `WRAPPED_MONTHLY_SNAPSHOTS.payload_json` | Enkripsi at-rest (Oracle TDE) di produksi; masking di lingkungan non-produksi; akses berbasis kebutuhan; DPIA (7.12) |
| **Data pribadi umum** | `USERS.email`, `full_name`, `display_name`, `cif_number`; `EWALLET_ACCOUNTS.phone_number`; `AUTH_SESSIONS.device_id`; `SECURITY_EVENTS.ip_address`; `TRANSFERS.note` | Minimisasi, masking di log, retensi terbatas |
| **Data pribadi pihak ketiga** | `RECIPIENTS.account_number`, `account_holder_name`; `TRANSFER_DRAFTS.dest_*` | Hanya untuk tujuan transfer; tidak untuk profiling |
| **Konten percakapan** | `ASSISTANT_INTENT_LOGS.message_redacted`, `candidates_json`, `extracted_alias` | Redaksi PII sebelum simpan (R-12, N-09); dihapus saat "hapus memori" (FR-PRV-03); retensi pendek |
| **Internal** | RPG, quest, badge, voucher, consent, pengaturan rekap | Kontrol akses standar |
| **Publik** | `BANKS`, `TRANSFER_METHODS` | — |

### 6.8 Retensi data (usulan)

Periode di bawah adalah usulan teknis dan **WAJIB** dikonfirmasi Legal, Compliance, dan DPO (Q-05) sebelum diimplementasikan sebagai job purge/arsip.

| Data | Usulan retensi | Dasar / alasan |
|---|---|---|
| Transaksi, ledger, riwayat status (`TRANSFERS`, `EWALLET_TOPUPS`, `ACCOUNT_LEDGER_ENTRIES`, `TRANSFER_STATUS_HISTORY`) dan draf yang direferensikan | 10 tahun | UU No. 8 Tahun 1997 tentang Dokumen Perusahaan (catatan dan bukti keuangan) |
| `SECURITY_EVENTS` | Mengikuti kebijakan audit trail bank (usulan minimal 5 tahun) | Pembuktian insiden dan audit TI |
| `ASSISTANT_INTENT_LOGS` | 90 hari untuk konten (`message_redacted`, `candidates_json`, `extracted_alias`); metrik agregat boleh lebih lama tanpa konten | Prinsip minimisasi dan pembatasan tujuan UU PDP |
| `AUTH_SESSIONS` | Dihapus 30 hari setelah kedaluwarsa/dicabut; event terkait tetap di `SECURITY_EVENTS` | Tidak ada kebutuhan bisnis setelah sesi berakhir |
| Draf yang tidak dieksekusi | 30 hari | Hanya untuk investigasi |
| `WRAPPED_MONTHLY_SNAPSHOTS` | 13 bulan | Fitur hanya menampilkan periode terbaru |
| Data pengguna yang menutup akun (`CLOSED`) | Sesuai kebijakan retensi nasabah bank; data non-keuangan dianonimkan setelah masa retensi | UU PDP (hak penghapusan) diseimbangkan dengan kewajiban retensi keuangan |

---


## 7. Keamanan dan Kepatuhan

### 7.1 Model ancaman ringkas

**Batas kepercayaan (trust boundaries):** (1) internet ↔ ingress/API gateway; (2) gateway ↔ aplikasi; (3) aplikasi ↔ Oracle; (4) aplikasi ↔ layanan AI/STT pihak ketiga; (5) pipeline CI/CD ↔ registry image ↔ runtime.

| STRIDE | Ancaman utama | Kontrol baseline | Sisa risiko / gap |
|---|---|---|---|
| **S**poofing | Pencurian refresh/access token, brute-force PIN, token biometrik palsu | Sesi divalidasi per request, rotasi + deteksi replay, lockout PIN 3×/15 menit, token biometrik minimal 12 karakter | PIN 6 digit rawan brute-force offline bila hash bocor (N-04); enroll biometrik tanpa step-up (N-03); X-Forwarded-For bisa dipalsukan (R-10) |
| **T**ampering | Mengubah nominal/rekening sumber antara konfirmasi dan eksekusi; mengubah ledger | Draf sekali pakai, PIN, ledger/audit append-only, `UNIQUE` idempotensi | Rekening sumber tidak diikat ke draf (R-03, R-04) |
| **R**epudiation | Nasabah menyangkal transaksi; admin menyangkal perubahan status | `pin_verified_at` di transaksi, `SECURITY_EVENTS` append-only | Event admin tidak mencatat ID admin pelaku (FR-ADM-05) |
| **I**nformation disclosure | PII di log, PII ke AI cloud, enumerasi nasabah, nomor rekening lengkap di API | Redaksi key JSON sensitif, `rejectedValue` disembunyikan | R-11, R-12, R-18, R-26, N-01, N-06, N-09 |
| **D**enial of service | Flood endpoint AI berbayar, memori bucket rate limiter, pool koneksi habis | Rate limit 8 endpoint (termasuk chat 30/menit dan voice 10/menit), pesan chat ≤ 500 karakter, timeout AI 8 detik, batas upload 5 MB, panggilan AI/STT di luar transaksi DB | R-10, R-13, N-07 |
| **E**levation of privilege | Customer mengakses `/admin/**`, BOLA antar pengguna, role lama di JWT | `hasRole('ADMIN')` + `@PreAuthorize`, query selalu difilter `user_id` dari token | Role berubah tidak berlaku sampai token habis (N-12); admin bisa mengunci admin lain (R-17) |

### 7.2 Autentikasi

| Aspek | Spesifikasi baseline | Persyaratan to-be |
|---|---|---|
| Faktor | PIN 6 digit (sesuatu yang diketahui) atau token biometrik yang terikat device | `SEC-01` Login di device baru **SEBAIKNYA** memakai verifikasi tambahan (OTP/device binding) sesuai kebijakan autentikasi bank |
| Lockout | 3 kali salah → kunci 15 menit + cabut semua sesi; berlaku juga untuk biometrik | `SEC-02` Lockout progresif (mis. 15 menit, 1 jam, kunci permanen sampai reset via kanal resmi) **SEBAIKNYA** ditetapkan bersama Fraud Management |
| Access token | JWT HMAC, 900 detik, klaim `sub`, `email`, `role`, `sid`, `iat`, `exp`; tanpa `iss`/`aud`/`jti` | `SEC-03` Algoritma dipatok eksplisit; secret ≥ 256 bit dari vault; tambah `iss`, `aud`; rencanakan migrasi ke asimetris (ES256/RS256) dengan `kid` dan rotasi kunci (N-05) |
| Refresh token | 32 byte acak (`SecureRandom`), disimpan SHA-256, 7 hari, rotasi tiap pakai, replay → cabut semua sesi | `SEC-04` Batasi jumlah sesi aktif per pengguna; tambahkan *absolute session lifetime* |
| Validasi per request | Sesi ada, milik pengguna, belum dicabut/kedaluwarsa; status pengguna `ACTIVE` | `SEC-05` Role dibaca dari database (atau token dicabut saat role berubah) (N-12) |
| Biometrik | `SHA-256(deviceId:token)`; enroll menimpa hash lama tanpa PIN ulang | `SEC-06` Enroll **WAJIB** step-up PIN; jangka menengah gunakan kunci asimetris di secure enclave/keystore (pola FIDO2/passkey) sehingga server hanya menyimpan public key (N-03) |
| Anti-enumerasi | Kode berbeda untuk email tidak terdaftar, PIN salah, akun tidak aktif | `SEC-07` Satu respons generik untuk kegagalan login sebelum autentikasi (R-18) |

### 7.3 Otorisasi

**RBAC.** Dua peran: `CUSTOMER` dan `ADMIN`. Authority `ROLE_<role>` dibentuk dari klaim `role`.

| Grup endpoint | Publik | CUSTOMER | ADMIN |
|---|---|---|---|
| `POST /auth/login`, `/auth/biometric`, `/auth/refresh`; `GET /promos`; `/actuator/health`; dokumentasi API | ✔ | ✔ | ✔ |
| Endpoint nasabah lainnya `/api/v1/**` | | ✔ | ✔ (sebagai pengguna dengan datanya sendiri) |
| `/api/v1/admin/**` | | ✘ 403 `NARA-4004` | ✔ |

**Otorisasi level objek (BOLA).** Seluruh query data nasabah difilter dengan `user_id` dari principal, bukan dari parameter klien, misalnya `findByIdAndUserIdForUpdate(accountId, userId)` untuk rekening sumber, dan `WHERE user_id = ?` untuk penerima, quest, voucher, draf. Persyaratan `SEC-08`: setiap endpoint baru **WAJIB** memiliki test negatif "pengguna A mengakses objek milik pengguna B → 403/404".

**Pemisahan tugas admin.** `SEC-09` perubahan status pengguna dan buka kunci PIN **SEBAIKNYA** memakai *maker-checker*, tidak boleh ditujukan ke akun sendiri, dan wajib mencatat ID admin pelaku (R-17).

### 7.4 Kriptografi dan penyimpanan rahasia

| Objek | Algoritma / format | Catatan |
|---|---|---|
| PIN | BCrypt cost 10 (`BCryptPasswordEncoder(10)`) | Ruang PIN hanya 10⁶; bila tabel kredensial bocor, seluruh PIN dapat ditebak offline dalam waktu singkat. `SEC-10` tambahkan *pepper* yang disimpan di HSM/KMS (HMAC sebelum BCrypt) atau verifikasi PIN di HSM; naikkan cost sesuai uji beban (N-04) |
| Refresh token | 32 byte acak, hex; disimpan SHA-256 | Memadai karena entropi tinggi |
| `inquiryToken` draf | Token acak; disimpan SHA-256 | Memadai |
| Token biometrik | `SHA-256(deviceId + ":" + token)` tanpa salt | Aman hanya bila token ber-entropi tinggi (≥ 128 bit). `SEC-11` validasi entropi minimal, bukan hanya panjang 12 karakter |
| JWT | HMAC; algoritma dipilih JJWT dari panjang kunci (32–47 byte HS256, 48–63 HS384, ≥ 64 HS512); secret < 32 byte diganti `sha256Hex(secret)` | Default secret 63 byte → HS384. Secret default ada di repositori (R-14) |
| Data at rest | Belum ditetapkan | `SEC-12` Oracle TDE untuk tablespace data dan backup di produksi |
| Data in transit | TLS diterminasi di ingress | `SEC-13` TLS juga antara aplikasi dan Oracle (Oracle Native Network Encryption atau TLS) di produksi |

### 7.5 Kontrol transaksi keuangan

| Kontrol | Status | Keterangan |
|---|---|---|
| Konfirmasi + PIN untuk setiap pemindahan dana (`GR-1`) | `IMPLEMENTED` | `pin_verified_at` disimpan per transaksi |
| Draf sekali pakai 5 menit, token hanya disimpan hash-nya | `IMPLEMENTED` | |
| Idempotency-Key + `UNIQUE` | `IMPLEMENTED` | Validasi panjang key (N-08), struk replay (N-18) |
| Kunci baris rekening sumber | `IMPLEMENTED` | |
| Nilai eksekusi = nilai draf (nominal, rekening sumber, tujuan, metode) | `PARTIAL` | R-03, R-04 |
| Batas per transaksi metode dan limit harian rekening | `GAP` | R-04; limit harian dihitung per hari WIB dari `TRANSFERS` sukses |
| Status rekening `FROZEN`/`CLOSED` ditolak | `GAP` | R-04 |
| Peringatan nominal ekstrem | `IMPLEMENTED` (chat) | Tidak ada di transfer manual |
| Deteksi fraud / velocity check | `PLANNED` | `SEC-14` integrasi dengan Fraud Detection System bank sebelum produksi |
| Notifikasi transaksi ke nasabah | `PLANNED` | `SEC-15` notifikasi push/SMS/email setiap transaksi dan perubahan keamanan (login device baru, enroll biometrik) |

### 7.6 Rate limiting dan anti-otomasi

**Baseline** (`RateLimitFilter`, Bucket4j, hanya `POST`, kunci = `path + ":" + subjek`; subjek = `userId` bila terautentikasi, selain itu IP pertama di `X-Forwarded-For` atau `remoteAddr`):

| Path | Batas | Refill |
|---|---|---|
| `/api/v1/auth/login`, `/api/v1/auth/biometric` | 20 / menit | greedy 1 menit |
| `/api/v1/transfers/inquiry` | 40 / menit | greedy 1 menit |
| `/api/v1/transfers/execute`, `/api/v1/assistant/topup-bill/execute` | 15 / menit | greedy 1 menit |
| `/api/v1/assistant/chat` | 30 / menit | greedy 1 menit |
| `/api/v1/assistant/voice`, `/api/v1/assistant/voice/transcribe` | 10 / menit | greedy 1 menit |

Pelanggaran → 429 `NARA-4009` dengan `details.retryAfterSeconds = 60`.

**Gap (R-10):** bucket disimpan di `ConcurrentHashMap` tanpa eviction (memori tumbuh terus); tidak terbagi antar instance; `X-Forwarded-For` dipercaya dari siapa pun sehingga batas login per IP bisa dielakkan; `/auth/refresh` tidak dibatasi; kuota harian voice belum ada.

**Persyaratan to-be:**

- `SEC-16` Penyimpanan bucket terdistribusi (Bucket4j dengan Redis/Hazelcast/JCache) atau rate limit di API gateway, dengan TTL/eviction.
- `SEC-17` IP klien hanya diambil dari `X-Forwarded-For` bila request datang dari proxy tepercaya (`server.forward-headers-strategy` + daftar proxy internal).
- `SEC-18` Batas tambahan (usulan awal, disetel setelah uji beban): `/auth/refresh` 30/menit per IP; `/assistant/chat` 30/menit per pengguna; `/assistant/voice*` 10/menit dan kuota harian per pengguna; `/transfers/inquiry` tipe `PROXY` 10/menit per pengguna (anti-enumerasi).
- `SEC-19` Header `Retry-After` pada 429.

### 7.7 Validasi input

| Lapisan | Baseline | To-be |
|---|---|---|
| DTO (`jakarta.validation`) | `@NotBlank`, `@Email`, `@Pattern("\\d{6}")` untuk PIN login, `@Size` pesan chat ≤ 500 dan ID chat ≤ 64, alias ≤ 25, nomor rekening 6–32, catatan ≤ 50, `@Positive` nominal, `@Pattern` status admin dan feedback | `SEC-20` PIN di execute transfer/top-up juga `\d{6}`; `purposeCode` dibatasi daftar; `Idempotency-Key` dibatasi pola dan panjang; `pinnedBadgeIds` `@Size(max=3)`; request privasi divalidasi (N-08) |
| Parameter query | Format tanggal/periode → 400 `NARA-4022` | Batas rentang tanggal maksimum (mis. 12 bulan) |
| Upload | Ukuran ≤ 5 MB; file kosong ditolak | `SEC-21` Validasi MIME dan *magic bytes*, durasi audio maksimum (N-16) |
| SQL | Seluruh query `JdbcTemplate` memakai parameter binding; daftar `accountIds` dipecah menjadi parameter `IN` | Larangan konkatenasi string SQL ditegakkan lewat review dan SAST |
| JSON audit | `detail_json` dibentuk dari `Map` lewat serializer (R-09 sudah diperbaiki) | — |

### 7.8 Logging aman dan redaksi PII

**Isi `PiiRedactionLoggingFilter` pada baseline** (`common/config/PiiRedactionLoggingFilter.java`):

1. `OncePerRequestFilter` yang mencatat **satu baris access log** per request setelah request selesai, kecuali path berawalan `/actuator`:
   `API {method} {uri} -> {status} ({elapsedMs}ms, device={X-Device-Id atau "-"})`.
   Body, query string, dan header lain **tidak** dicatat.
2. Fungsi statis `redact(String raw)` menyamarkan: field JSON `pin`/`password` (string maupun angka), token (`refreshToken`, `biometricToken`, `authorization`) dengan 4 karakter terakhir tersisa, PIN/password di teks bebas, deret ≥ 10 digit (3 digit terakhir tersisa), alamat email, dan nomor HP berformat spasi/strip (3 digit terakhir tersisa).
3. `redact()` dipakai untuk `ASSISTANT_INTENT_LOGS.message_redacted` (`AssistantIntentLogService`, maks 480 karakter), log `NLU_ROUTING_DISAGREEMENT`, dan **sebelum pesan dikirim ke LLM cloud** (`OpenAiCompatibleAiProvider`, `GeminiNativeAiProvider`). NLU lokal (Tier-0, ONNX) tetap membaca teks asli.

**Perilaku yang dijaga test** (`PiiRedactionLoggingFilterTest`, 7 test, hijau; N-01 sudah tertutup):

| Kasus | Input | Output |
|---|---|---|
| PIN/password JSON | `{"pin":"123456","password":"Rahasia#2026"}` | `{"pin":"******","password":"******"}` |
| PIN numerik, key huruf besar | `{"PIN" : 123456}` | `{"PIN":"******"}` |
| Token panjang | `refreshToken`, `biometricToken`, `authorization: Bearer …` | Hanya 4 karakter terakhir yang terlihat, mis. `******3c2d`, `Bearer ******sig1` |
| Token pendek | `{"refreshToken":"abc"}` | `{"refreshToken":"******"}` |
| PIN di teks bebas | `transfer 50rb ke budi pin saya 123456`; `Password: 654321 ya` | `… pin saya ******`; `Password: ****** ya` |
| Rekening, NIK, telepon di teks bebas | `kirim 250000 ke rekening 1000000001`; `NIK 3174012345678901, hp 081234567890` | `… rekening ******001`; `NIK ******901, hp ******890` |
| Email dan HP berformat | `email budi@contoh.id, hp +62 812-3456-7890` | `email ******, hp ******890` |
| Teks biasa | `transfer 1500000 ke Siti buat bayar pinjaman, topup gopay 50000` | Tidak berubah; nominal tidak disamarkan |

**Persyaratan logging (to-be):**

- `SEC-22` Implementasi dan test redaksi **WAJIB** tetap selaras; build tidak boleh merah (terpenuhi per 21 Desember 2026).
- `SEC-23` Redaksi diterapkan di **semua** jalur yang menulis teks pengguna: `message_redacted`, `candidates_json`, log aplikasi, dan pesan exception.
- `SEC-24` Log terstruktur (JSON) dengan `traceId` di MDC agar error yang dilaporkan klien dapat dilacak (N-11, 10.2).
- `SEC-25` Log aplikasi tidak boleh memuat email, nama lengkap, nomor rekening, atau token. Saat ini log memuat `userId` dan `deviceId` (pseudonim) — diperbolehkan, dengan retensi log terbatas.
- `SEC-26` Handler error tak terduga mencatat `ex.getMessage()`; pesan dari driver/database **SEBAIKNYA** disaring agar nilai data tidak ikut tercatat.

### 7.9 Keamanan AI

Pemetaan ke OWASP Top 10 for LLM Applications 2025:

| Risiko | Kontrol baseline | Gap / to-be |
|---|---|---|
| LLM01 Prompt Injection | `PromptGuardrail` pola injection; Tier-0 dan Tier-1 tidak menjalankan instruksi; output model hanya dipetakan ke enum intent | Pola regex perlu diperluas dan diuji dengan korpus serangan bahasa Indonesia (12.6) |
| LLM02 Sensitive Information Disclosure | Tier-1 lokal tanpa egress | Pesan ke LLM cloud sudah diredaksi; audio masih utuh ke STT eksternal; API key Gemini di URL (R-11, N-06) |
| LLM03 Supply Chain | Model dilatih internal dari basis IndoBERT publik | `SEC-27` checksum (SHA-256) dan versi model diverifikasi saat startup; model disimpan di artifact repository internal, bukan di repo Git |
| LLM05 Improper Output Handling | Output LLM di-parse sebagai JSON terstruktur, diterima hanya bila `confidence ≥ 0,45`; `period` non-`YYYY-MM`, kategori di luar katalog, dan nominal tanpa nominal di pesan dibuang; slot tetap divalidasi terhadap data DB (penerima, saldo); balasan selalu dari template | Validasi skema JSON output yang ketat |
| LLM06 Excessive Agency | HITL: AI tidak bisa memindahkan uang; hanya membuat draf | — |
| LLM07 System Prompt Leakage | Prompt sistem tidak memuat rahasia | — |
| LLM09 Misinformation | Angka selalu dari SQL (`GR-2`) | — |
| LLM10 Unbounded Consumption | Timeout 8 detik | Tidak ada rate limit/kuota untuk chat dan suara (R-10) |

Persyaratan tambahan sesuai prinsip tata kelola AI perbankan OJK (7.12): `SEC-28` inventaris model (versi, data latih, metrik, pemilik), `SEC-29` evaluasi ulang berkala dan saat data/model berubah, `SEC-30` pemantauan drift (porsi `OUT_OF_SCOPE`, porsi tiap tier, tingkat koreksi pengguna).

### 7.10 Transport, CORS, header, dan permukaan serangan

| Aspek | Baseline | To-be |
|---|---|---|
| CSRF | Dimatikan (API stateless dengan Bearer token) | Tetap; tidak ada cookie otentikasi |
| CORS | `allowedOriginPatterns` dari `NARA_CORS_ALLOWED_ORIGINS`; bila daftar kosong, jatuh ke `*`; `allowCredentials=true`; header yang diizinkan: `Authorization`, `Content-Type`, `X-App-Version`, `X-Device-Id`, `X-Request-Id`, `Idempotency-Key`; header yang di-*expose*: `X-Request-Id` | `SEC-31` Daftar origin kosong di produksi **WAJIB** berarti tidak ada origin yang diizinkan (fail-closed), bukan `*` |
| Header keamanan | Default Spring Security (`X-Content-Type-Options`, `X-Frame-Options: DENY`, `Cache-Control: no-store`) | HSTS di ingress; `Content-Security-Policy` untuk Swagger UI bila tetap aktif |
| Swagger UI / OpenAPI | Publik di semua profil | `SEC-32` Dimatikan di produksi (`springdoc.api-docs.enabled=false`) atau hanya dari jaringan internal |
| Actuator | `health` publik, `info` terautentikasi | Port manajemen terpisah, tidak terekspos ke internet; `show-details=never` untuk publik |
| Error | Stack trace tidak dikirim ke klien | — |

### 7.11 Manajemen secret dan konfigurasi

- `application.yml` memuat nilai default untuk `ORACLE_PASSWORD` dan `NARA_JWT_SECRET`, dan profil default adalah `dev` yang memuat seed dengan PIN diketahui (R-14, N-02). Jika variabel lingkungan lupa diisi, aplikasi tetap berjalan dengan secret publik.
- `SEC-33` Di luar development, aplikasi **WAJIB** gagal start (*fail-fast*) bila secret tidak disediakan atau sama dengan nilai contoh; profil default **WAJIB** bukan `dev`.
- `SEC-34` Secret diambil dari vault/KMS (mis. HashiCorp Vault, CyberArk, atau secret manager platform) dan dirotasi berkala; tidak pernah di-commit. `.env` sudah di-`.gitignore`.
- `SEC-35` API key AI dikirim lewat header, bukan query string (N-06).

### 7.12 Kepatuhan regulasi

Tabel ini memetakan regulasi ke implikasi teknis untuk NARA. Ini bukan opini hukum; interpretasi akhir ada di tim Legal dan Compliance. Butir bertanda † perlu diverifikasi nomor/status resminya.

| ID | Regulasi / standar | Ketentuan relevan | Implikasi untuk NARA | Status |
|---|---|---|---|---|
| `CMP-01` | UU No. 27 Tahun 2022 tentang Pelindungan Data Pribadi | Data keuangan pribadi dan biometrik adalah data pribadi spesifik (Pasal 4 ayat 2); dasar pemrosesan yang sah (Pasal 20); hak subjek data termasuk keberatan atas keputusan otomatis (Pasal 10); DPIA untuk pemrosesan berisiko tinggi (Pasal 34); notifikasi kegagalan pelindungan dalam 3×24 jam (Pasal 46); DPO (Pasal 53); transfer data ke luar wilayah RI (Pasal 56) | DPIA untuk fitur AI (analisis anomali, Wrapped, NLU, STT); consent yang dapat dibuktikan; fungsi hapus memori yang nyata; prosedur respons insiden 3×24 jam; penilaian transfer lintas negara bila memakai LLM/STT cloud | `PARTIAL` (R-11, R-16) |
| `CMP-02` | PP No. 33 Tahun 2026 (pelaksana UU PDP) † | Berlaku efektif 16 Januari 2027 menurut ringkasan publik; mengatur lebih rinci DPIA, DPO, pencatatan aktivitas pemrosesan, dan tenggat pemenuhan hak subjek data | Record of Processing Activities (ROPA) untuk tiap modul; SLA permintaan hak subjek data | `GAP` |
| `CMP-03` | POJK No. 11/POJK.03/2022 tentang Penyelenggaraan Teknologi Informasi oleh Bank Umum | Tata kelola dan manajemen risiko TI, pengembangan sistem, penggunaan pihak penyedia jasa TI, penempatan sistem dan data, ketahanan siber | SDLC terdokumentasi (dokumen ini, review, test); penilaian vendor untuk provider AI/STT; penempatan data sesuai ketentuan; DRP | `PARTIAL` |
| `CMP-04` | Ketentuan pelaksana OJK tentang manajemen risiko penggunaan TI bank umum (pengganti SEOJK No. 21/SEOJK.03/2017, berlaku 1 Maret 2026) † | Penerapan manajemen risiko TI rinci | Mengikuti kebijakan TI bank | `PARTIAL` |
| `CMP-05` | SEOJK No. 29/SEOJK.03/2022 tentang Ketahanan dan Keamanan Siber bagi Bank Umum | Penilaian risiko siber, pengujian keamanan siber berkala (minimal tahunan), pelaporan insiden siber | Pentest dan vulnerability assessment sebelum go-live dan tahunan (12.4); playbook insiden | `GAP` |
| `CMP-06` | POJK No. 22 Tahun 2023 tentang Pelindungan Konsumen dan Masyarakat di Sektor Jasa Keuangan | Transparansi, perlakuan adil, pelindungan data dan aset konsumen, penanganan pengaduan | Layar konfirmasi yang jelas (nominal, biaya, tujuan); penjelasan saat asisten menolak; jejak transaksi untuk penanganan pengaduan | `PARTIAL` |
| `CMP-07` | PBI No. 3 Tahun 2023 tentang Pelindungan Konsumen Bank Indonesia, beserta perubahan/penggantinya (termasuk PBI No. 6 Tahun 2026 †) | Pelindungan konsumen jasa sistem pembayaran | Transfer dan top-up e-wallet adalah transaksi pembayaran; notifikasi, struk, dan penanganan pengaduan | `PARTIAL` |
| `CMP-08` | OJK, *Tata Kelola Kecerdasan Artifisial Perbankan Indonesia* (2025) | Prinsip AI yang andal, transparan, akuntabel, aman, menghormati privasi, dengan pengawasan manusia | HITL sudah ada; perlu inventaris model, validasi independen, pemantauan, dokumentasi keterbatasan model | `PARTIAL` |
| `CMP-09` | UU No. 8 Tahun 1997 tentang Dokumen Perusahaan | Penyimpanan catatan dan bukti keuangan 10 tahun | Retensi tabel transaksi (6.8) | `GAP` (belum ada kebijakan retensi) |
| `CMP-10` | OWASP ASVS 5.0 | Standar verifikasi keamanan aplikasi | Target Level 2 untuk seluruh API, Level 3 untuk autentikasi dan eksekusi transaksi | `PARTIAL` |
| `CMP-11` | OWASP API Security Top 10 2023 | Lihat 7.13 | — | `PARTIAL` |
| `CMP-12` | NIST SP 800-63B | Panduan authenticator, lockout, penyimpanan secret | Dasar `SEC-02`, `SEC-06`, `SEC-10` | `PARTIAL` |

### 7.13 Pemetaan OWASP API Security Top 10 (2023)

| Risiko | Kontrol baseline | Status | Gap terkait |
|---|---|---|---|
| API1 Broken Object Level Authorization | Filter `user_id` dari principal di semua query | `IMPLEMENTED` | Perlu test negatif sistematis (`SEC-08`) |
| API2 Broken Authentication | Sesi divalidasi per request, rotasi + replay, lockout PIN | `PARTIAL` | N-03, N-04, N-05, R-18 |
| API3 Broken Object Property Level Authorization | DTO respons eksplisit (bukan entity) | `PARTIAL` | Nomor rekening lengkap (R-26) |
| API4 Unrestricted Resource Consumption | Rate limit 5 endpoint, batas upload, timeout AI | `PARTIAL` | R-10, R-20, R-13 |
| API5 Broken Function Level Authorization | `/admin/**` → `ROLE_ADMIN` + `@PreAuthorize` | `IMPLEMENTED` | N-12 |
| API6 Unrestricted Access to Sensitive Business Flows | PIN, draf sekali pakai, idempotensi | `PARTIAL` | Limit transaksi (R-04), enumerasi proxy (R-18); farming quest (R-05) sudah ditutup |
| API7 Server Side Request Forgery | URL AI dari konfigurasi, bukan input pengguna | `IMPLEMENTED` | — |
| API8 Security Misconfiguration | CSRF off yang tepat, header default | `GAP` | R-14, N-02, CORS fallback `*`, Swagger publik |
| API9 Improper Inventory Management | OpenAPI tersedia, 5 endpoint stub terdokumentasi | `PARTIAL` | Dokumen kontrak tidak sinkron (N-17) |
| API10 Unsafe Consumption of APIs | Timeout dan parsing JSON terstruktur untuk respons AI | `PARTIAL` | Tidak ada circuit breaker; respons provider tidak divalidasi skema |

---


## 8. Penanganan Error

### 8.1 Prinsip

1. Semua error dikembalikan dalam envelope `ApiResponse` dengan `success=false` dan objek `error` (5.3), termasuk error yang dibuat filter (JWT, rate limit) dan entry point Spring Security.
2. Kode `NARA-xxxx` adalah kontrak stabil untuk klien. Kode **TIDAK BOLEH** diubah artinya; kode baru boleh ditambahkan (5.8).
3. Klien **WAJIB** bercabang berdasarkan `errorCode`, bukan teks `message`.
4. Detail internal (stack trace, SQL, nama kelas) **TIDAK BOLEH** dikirim ke klien. Error tak terduga dicatat di server dengan `traceId` yang sama dengan yang dikirim ke klien.
5. Logika bisnis melempar `BusinessException(ErrorCodeEnum, [message], [details])`; pesan khusus boleh menggantikan pesan default.

### 8.2 Katalog kode error

Sumber: `common/constants/ErrorCodeEnum.java` (26 kode). Kolom "Retry" menunjukkan apakah klien boleh mengulang request yang sama secara otomatis.

| Kode | Nama enum | HTTP | Arti | Dilempar oleh (contoh) | Tindakan klien | Retry |
|---|---|---|---|---|---|---|
| `NARA-4000` | `VALIDATION_ERROR` | 400 | Data request tidak valid | Validasi DTO, aturan bisnis (mis. INTERNAL ke non-BNI, badge > 3) | Tampilkan `validationErrors` | Tidak |
| `NARA-4001` | `UNAUTHORIZED` | 401 | Token tidak ada atau tidak valid | Entry point Security, `JwtService` | Arahkan ke login | Tidak |
| `NARA-4002` | `TOKEN_EXPIRED` | 401 | Access token kedaluwarsa | `JwtService` | Panggil `/auth/refresh`, lalu ulangi | Ya, setelah refresh |
| `NARA-4003` | `INVALID_PIN` | 401 | PIN salah | `PinVerificationService` | Tampilkan `details.remainingAttempts` | Tidak |
| `NARA-4004` | `FORBIDDEN` | 403 | Tidak punya izin / consent mati | Access denied handler, Wrapped tanpa consent, objek milik orang lain | Tampilkan pesan, jangan ulangi | Tidak |
| `NARA-4005` | `RECIPIENT_NOT_FOUND` | 404 | Data tidak ditemukan (dipakai generik untuk penerima, draf, quest, voucher, rekening, bank) | Service domain | Tampilkan pesan | Tidak |
| `NARA-4006` | `DUPLICATE_TRANSACTION` | 409 | Sudah diproses: draf terpakai, klaim ganda, Idempotency-Key dengan nominal berbeda, tabrakan `ref_id` | Transfers, assistant, gamification | Ambil status/riwayat; jangan buat transaksi baru otomatis | Tidak |
| `NARA-4007` | `INSUFFICIENT_BALANCE` | 422 | Saldo tidak cukup untuk nominal + biaya | Transfers, assistant | Tawarkan rekening lain | Tidak |
| `NARA-4008` | `PIN_LOCKED` | 423 | PIN terkunci | `PinVerificationService`, login biometrik | Tampilkan `details.lockedUntil` | Tidak |
| `NARA-4009` | `RATE_LIMITED` | 429 | Melebihi batas | `RateLimitFilter` | Tunggu `details.retryAfterSeconds` | Ya, setelah jeda |
| `NARA-4010` | `INVALID_CREDENTIALS` | 401 | Email tidak terdaftar | Login | Pesan kredensial salah | Tidak |
| `NARA-4011` | `ACCOUNT_INACTIVE` | 403 | Pengguna `LOCKED`/`CLOSED` | Login, biometrik, refresh, filter JWT | Arahkan ke layanan pelanggan, hapus token | Tidak |
| `NARA-4012` | `INVALID_BIOMETRIC_TOKEN` | 401 | Format token biometrik tidak valid | Login biometrik | Minta login PIN | Tidak |
| `NARA-4013` | `BIOMETRIC_DEVICE_NOT_ENROLLED` | 401 | Device belum enroll biometrik | Login biometrik | Minta login PIN lalu enroll | Tidak |
| `NARA-4014` | `USER_NOT_FOUND` | 401 | Pengguna tidak ditemukan saat biometrik/refresh | `AuthService` | Arahkan ke login | Tidak |
| `NARA-4015` | `CREDENTIAL_NOT_FOUND` | 401 | Kredensial pengguna tidak ada | `AuthService`, `PinVerificationService` | Arahkan ke layanan pelanggan | Tidak |
| `NARA-4016` | `INVALID_REFRESH_TOKEN` | 401 | Refresh token tidak dikenal | Refresh | Hapus token, login ulang | Tidak |
| `NARA-4017` | `SESSION_INVALID` | 401 | Sesi dicabut, kedaluwarsa, tidak cocok, atau replay terdeteksi | Filter JWT, refresh | Hapus token, login ulang | Tidak |
| `NARA-4018` | `REFRESH_TOKEN_EXPIRED` | 401 | Refresh token lewat masa berlaku | Refresh | Login ulang | Tidak |
| `NARA-4019` | `RESOURCE_NOT_FOUND` | 404 | Path/endpoint tidak ada | `NoResourceFoundException`, `NoHandlerFoundException` | Periksa versi aplikasi | Tidak |
| `NARA-4020` | `METHOD_NOT_ALLOWED` | 405 | Method HTTP tidak didukung | `HttpRequestMethodNotSupportedException` | Bug klien | Tidak |
| `NARA-4021` | `INVALID_REQUEST_FORMAT` | 400 | JSON rusak, tipe salah, header/parameter/part wajib hilang | `HttpMessageNotReadableException`, `MissingRequestHeaderException`, `MissingServletRequestParameterException`, `MissingServletRequestPartException`, `MethodArgumentTypeMismatchException`, `IllegalArgumentException` | Bug klien | Tidak |
| `NARA-4022` | `INVALID_DATE_FORMAT` | 400 | Format tanggal/periode salah | `DateTimeParseException` | Perbaiki input | Tidak |
| `NARA-4023` | `MAX_UPLOAD_SIZE_EXCEEDED` | 400 | Audio > 5 MB | `MaxUploadSizeExceededException` | Kompres/potong rekaman | Tidak |
| `NARA-5000` | `UNKNOWN_ERROR` | 500 | Error tak terduga | Handler `Exception` | Tampilkan pesan umum + `traceId`; untuk eksekusi uang, cek status dulu | Hanya dengan Idempotency-Key yang sama |
| `NARA-5001` | `FEATURE_MAINTENANCE` | 503 | Fitur tidak tersedia (compat, STT tanpa provider) | `CompatController`, `DisabledAiProvider` | Sembunyikan fitur | Tidak |

**Catatan konsistensi:**

- `NARA-4005` masih dipakai sebagai 404 generik (11 tempat) sehingga klien tidak bisa membedakan sumbernya (R-23). Disarankan kode spesifik baru, mis. `DRAFT_NOT_FOUND`, `QUEST_NOT_FOUND`, `VOUCHER_NOT_FOUND`, `ACCOUNT_NOT_FOUND`.
- `USER_NOT_FOUND` dan `CREDENTIAL_NOT_FOUND` memakai HTTP 401 karena konteks autentikasi.
- Pesan default di enum berbahasa Inggris, sedangkan banyak pesan bisnis dan validasi berbahasa Indonesia (5.1).

### 8.3 Pemetaan exception

| Exception | Kode | Keterangan |
|---|---|---|
| `BusinessException` | Sesuai enum | Membawa `details` opsional |
| `MethodArgumentNotValidException` | `NARA-4000` | `message` = pesan field pertama; `validationErrors[]` lengkap; `rejectedValue` field sensitif disembunyikan |
| `ConstraintViolationException` | `NARA-4000` | |
| `HttpMessageNotReadableException`, `Missing*`, `MethodArgumentTypeMismatchException`, `IllegalArgumentException` | `NARA-4021` | |
| `DateTimeParseException` | `NARA-4022` | |
| `NoResourceFoundException`, `NoHandlerFoundException` | `NARA-4019` | |
| `HttpRequestMethodNotSupportedException` | `NARA-4020` | |
| `MaxUploadSizeExceededException` | `NARA-4023` | |
| `AccessDeniedException` | `NARA-4004` | |
| `AuthenticationException` | `NARA-4001` | |
| `Exception` (lainnya) | `NARA-5000` | Dicatat `log.error` dengan `traceId`, tipe, pesan, path, stack trace |
| Error di `JwtAuthenticationFilter` | Sesuai `BusinessException` | Ditulis langsung ke response oleh filter |
| Error di `RateLimitFilter` | `NARA-4009` | Ditulis langsung oleh filter |

**Gap:** pelanggaran constraint database yang tidak ditangkap service (mis. `Idempotency-Key` > 64 karakter, `purposeCode` > 30 karakter) jatuh ke `NARA-5000` (N-08). Persyaratan: validasi di DTO sehingga menjadi `NARA-4000`.

### 8.4 Panduan retry untuk eksekusi uang

```mermaid
flowchart TD
  S["Kirim execute dengan Idempotency-Key K"] --> R{"Respons?"}
  R -->|"200"| OK["Tampilkan struk"]
  R -->|"timeout atau jaringan putus"| RT["Ulangi dengan K yang sama, maks 3 kali, backoff"]
  RT --> R
  R -->|"5xx NARA-5000"| RT
  R -->|"409 NARA-4006"| CK["Cek riwayat transaksi; jangan buat K baru otomatis"]
  R -->|"401 NARA-4002"| RF["Refresh token lalu ulangi dengan K yang sama"]
  RF --> R
  R -->|"4xx lain"| ST["Tampilkan error, berhenti"]
```

---


## 9. Kebutuhan Non-Fungsional

Disusun mengikuti karakteristik kualitas ISO/IEC 25010:2023. Angka target adalah **usulan awal** yang wajib disepakati Product Owner dan SRE (Q-09), lalu dibuktikan dengan uji beban (12.5). Kolom "Baseline" menunjukkan apa yang sudah terukur atau terimplementasi.

### 9.1 Ringkasan target

| ID | Karakteristik | Persyaratan (usulan) | Baseline |
|---|---|---|---|
| `NFR-PERF-01` | Efisiensi kinerja | p95 endpoint baca sederhana (`/accounts`, `/transfers/banks`, `/assistant/rewards`) ≤ 300 ms di server | Belum diukur |
| `NFR-PERF-02` | Efisiensi kinerja | p95 `/transfers/inquiry` ≤ 500 ms; p95 `/transfers/execute` dan top-up execute ≤ 1.000 ms (tanpa integrasi eksternal) | Belum diukur; BCrypt cost 10 diperkirakan 50–100 ms per verifikasi PIN (perkiraan, tergantung CPU; wajib diukur) |
| `NFR-PERF-03` | Efisiensi kinerja | p95 `/assistant/chat` ≤ 800 ms untuk Tier-0/Tier-1; ≤ 3 detik bila Tier-2 cloud (timeout keras 8 detik) | Inference ONNX p50 30,7 ms / p95 37,6 ms (CPU, `eval_report.json`) |
| `NFR-PERF-04` | Efisiensi kinerja | p95 `/assistant/voice` ≤ 5 detik untuk audio ≤ 15 detik | Bergantung STT eksternal |
| `NFR-PERF-05` | Efisiensi kinerja | p95 `/insights/recap`, `/assistant/wrapped`, `/transactions/history` ≤ 1 detik untuk pengguna dengan 10.000 baris ledger | Belum diukur; riwayat tanpa paginasi (R-20) |
| `NFR-CAP-01` | Kapasitas | Satu instance melayani ≥ 100 request/detik campuran baca dan ≥ 20 eksekusi uang/detik tanpa melanggar `NFR-PERF` | Belum diukur; pool 15 koneksi (3.6) |
| `NFR-SCL-01` | Skalabilitas | Aplikasi stateless sehingga bisa diskalakan horizontal di belakang load balancer | `PARTIAL`: rate limiter dan feedback highlight di memori (R-10, R-22) |
| `NFR-AVL-01` | Ketersediaan | 99,9% per bulan untuk API transaksional (di luar maintenance terjadwal) | Satu instance, belum ada HA |
| `NFR-REL-01` | Keandalan | Tidak ada double-debit pada retry, timeout, atau request paralel | `IMPLEMENTED` (4.4) |
| `NFR-REL-02` | Keandalan | Ketergantungan eksternal (AI, STT, nanti core banking) memakai timeout, retry terbatas, dan circuit breaker; kegagalannya tidak menjatuhkan fitur lain | `PARTIAL`: timeout 8 detik; belum ada circuit breaker |
| `NFR-REL-03` | Keandalan | Graceful shutdown: request berjalan diselesaikan sebelum instance berhenti | `IMPLEMENTED` (`server.shutdown: graceful`) |
| `NFR-REC-01` | Pemulihan | RPO ≤ 5 menit, RTO ≤ 60 menit untuk database produksi | Belum ditetapkan (11.7) |
| `NFR-SEC-01` | Keamanan | Lolos pentest tanpa temuan *critical/high* terbuka sebelum go-live; target OWASP ASVS L2 (L3 untuk auth/transaksi) | Belum dilakukan |
| `NFR-MNT-01` | Kemudahan pemeliharaan | Cakupan test baris ≥ 80% untuk paket `service` modul uang (transfers, assistant top-up, auth); ≥ 70% keseluruhan | Belum diukur (tidak ada JaCoCo) |
| `NFR-MNT-02` | Kemudahan pemeliharaan | Tidak ada isu *blocker/critical* pada analisis statis (SonarQube) dan tidak ada siklus dependensi antar modul | Belum ada di pipeline |
| `NFR-CMP-01` | Kompatibilitas | Perubahan API kompatibel mundur di `/api/v1` (5.8) | `IMPLEMENTED` sebagai kebijakan |
| `NFR-OBS-01` | Observability | Setiap error dapat dilacak dari `traceId` klien ke log server dalam < 5 menit | `GAP` (N-11) |
| `NFR-AI-01` | Kualitas AI | Akurasi intent ≥ 95% dan *false positive* OOS ≤ 1% pada set evaluasi ≥ 1.000 kalimat yang mewakili trafik nyata | 97,25% / 0% pada 109 sampel validasi (terlalu kecil) |
| `NFR-AI-02` | Kualitas AI | ≥ 70% pesan diselesaikan Tier-0/Tier-1 tanpa cloud | Terukur lewat `/admin/ai/routing-metrics` (terdistorsi N-19) |

### 9.2 Efisiensi kinerja dan kapasitas

- **Pool koneksi.** HikariCP maksimum 15, minimum idle 3, timeout 15 detik. Setiap eksekusi uang memakai koneksi transaksi utama ditambah koneksi `REQUIRES_NEW` untuk PIN dan audit. Persyaratan: ukuran pool ditetapkan dari uji beban dengan rumus awal `pool ≥ (eksekusi paralel × 3) + baca paralel`, dan **TIDAK BOLEH** melebihi kuota sesi Oracle per instance.
- **Panggilan eksternal di dalam transaksi** (R-13) adalah hambatan kapasitas terbesar: satu panggilan LLM 8 detik menahan satu koneksi selama 8 detik.
- **Query agregasi** atas `v_all_transactions` (rekap, Wrapped, anomali, admin) **WAJIB** diuji `EXPLAIN PLAN` dengan data sintetis berskala (≥ 1 juta baris ledger) sebelum produksi.
- **Model ONNX** dimuat sekali saat startup (±120 MB). Memori heap/off-heap container **WAJIB** memperhitungkan model dan sesi ONNX Runtime.

### 9.3 Skalabilitas

Hambatan untuk menjalankan lebih dari satu instance:

| Komponen | Masalah | Solusi to-be |
|---|---|---|
| `RateLimitFilter` | Bucket per instance; batas efektif × jumlah instance | Store terdistribusi atau rate limit di gateway (`SEC-16`) |
| `InsightsService.highlightFeedbackStore` | `ConcurrentHashMap` per instance, hilang saat restart | Tabel `INSIGHT_FEEDBACK` |
| Migrasi Flyway saat startup | Beberapa instance start bersamaan | Flyway memakai lock tabel riwayat; tetap disarankan job migrasi terpisah (6.6) |
| Model ONNX | Tidak ada di image (N-15) | Model di-mount dari volume/artifact repository, diverifikasi checksum |

### 9.4 Keandalan dan ketersediaan

- **Topologi produksi minimum:** ≥ 2 instance aplikasi di zona berbeda di belakang load balancer; Oracle dengan standby (Data Guard) atau RAC; health check terpisah untuk *liveness* dan *readiness* (10.4).
- **Degradasi bertahap:** bila Tier-1/Tier-2/STT gagal, chat tetap menjawab lewat Tier-0 atau `GENERAL_HELP`; voice mengembalikan 503 `NARA-5001`; transaksi manual tidak terpengaruh.
- **Konsistensi:** transaksi uang bersifat ACID dalam satu database. Saat integrasi core banking ditambahkan, status `PROCESSING` → `SUCCESS/FAILED` **WAJIB** memakai pola *outbox* dan rekonsiliasi harian (13.4).

### 9.5 Kemudahan pemeliharaan

- Struktur paket per fitur dengan lapisan konsisten (3.3); konstanta domain di enum `model/constants`.
- `AssistantService` sudah dipecah menjadi orkestrator + `AssistantIntentResolver` dan service per domain (transfer, top-up, analitik, log). `TransfersService` (±750 baris) **SEBAIKNYA** dipecah serupa: `TransferExecutionService`, `RecipientService`.
- Aturan arsitektur (3.5) ditegakkan otomatis dengan ArchUnit atau Spring Modulith.
- Setiap perubahan pada modul uang **WAJIB** disertai test integrasi pada Oracle.

### 9.6 Kompatibilitas dan portabilitas

- SQL memakai fitur khusus Oracle (`FETCH FIRST`, `IS JSON`, virtual column, function-based index, `MERGE`, identity). Portabilitas ke database lain bukan tujuan.
- Aplikasi dikemas sebagai container OCI (11.3) dan dikonfigurasi lewat variabel lingkungan; dapat berjalan di Kubernetes/OpenShift.
- Kompatibilitas klien mobile dijaga lewat kebijakan versioning (5.8). **To-be:** `X-App-Version` dipakai untuk memaksa update bila versi aplikasi di bawah minimum.

### 9.7 Keselamatan finansial (safety)

Karakteristik *safety* ISO/IEC 25010:2023 diterjemahkan sebagai pencegahan kerugian finansial nasabah: HITL (`GR-1`), perhitungan deterministik (`GR-2`), anti double-debit (`GR-4`), batas transaksi (`FR-TRF-07`, `GAP`), status rekening (`FR-TRF-08`, `GAP`), peringatan nominal ekstrem, dan *fail-safe* AI (`AP-05`).

---


## 10. Observability

### 10.1 Kondisi baseline

| Pilar | Baseline |
|---|---|
| Log | Logback default (teks). Access log satu baris per request dari `PiiRedactionLoggingFilter`; log bisnis berprefiks tag (`[AuthLogin]`, `[AuthRefresh]`, `[UnexpectedException]`, dll.) |
| Korelasi | `traceId` 16 hex dibuat **hanya** saat error dan hanya dikirim di body respons; tidak ada di MDC, access log, atau header. Header `X-Request-Id` diizinkan CORS tetapi tidak dipakai (N-11) |
| Metrik | `spring-boot-starter-actuator` tanpa registry eksternal; hanya `health` dan `info` diekspos |
| Tracing | Tidak ada |
| Audit | `SECURITY_EVENTS` append-only (Lampiran B); `ASSISTANT_INTENT_LOGS` untuk telemetri AI |
| Dashboard | `/admin/analytics/overview`, `/admin/ai/routing-metrics` (fungsi bisnis, bukan observability teknis) |

### 10.2 Persyaratan logging

- `OBS-01` Format log JSON terstruktur dengan field minimum: `timestamp` (UTC), `level`, `logger`, `traceId`, `spanId`, `userId` (pseudonim), `sessionId`, `method`, `path` (template, bukan path mentah berisi ID), `status`, `durationMs`, `appVersion`, `deviceId`.
- `OBS-02` `traceId` dibuat di awal setiap request (atau diambil dari header `traceparent` W3C), dimasukkan ke MDC, dikembalikan di header respons `X-Request-Id` (sudah di-*expose* oleh CORS), dan dipakai ulang di body error.
- `OBS-03` Level: `INFO` untuk peristiwa bisnis, `WARN` untuk penolakan keamanan (replay, lockout, rate limit), `ERROR` untuk exception tak terduga. Tidak ada `DEBUG` di produksi.
- `OBS-04` Redaksi PII sesuai 7.8 berlaku di semua appender.
- `OBS-05` Log dikirim ke platform log terpusat bank (mis. ELK/OpenSearch/Splunk) dan event keamanan diteruskan ke SIEM.

### 10.3 Persyaratan metrik

Ekspos Micrometer ke Prometheus (`/actuator/prometheus`, port manajemen internal):

| Metrik | Jenis | Label | Alert awal (usulan) |
|---|---|---|---|
| `http.server.requests` | Timer | `uri`, `method`, `status`, `outcome` | p95 > target `NFR-PERF` selama 5 menit; rasio 5xx > 1% |
| `nara.transfer.executed` | Counter | `method`, `status` | Penurunan tiba-tiba di jam sibuk |
| `nara.topup.executed` | Counter | `provider`, `status` | |
| `nara.pin.failed`, `nara.pin.locked` | Counter | `channel` (login/transaksi) | Lonjakan > 3× rata-rata 1 jam |
| `nara.refresh.replay_detected` | Counter | | > 0 dalam 5 menit (indikasi pencurian token) |
| `nara.ratelimit.rejected` | Counter | `path` | Lonjakan (indikasi serangan) |
| `nara.ai.requests` | Timer | `tier`, `provider`, `outcome` | Porsi Tier-2 > 30%; latensi p95 Tier-2 > 5 detik |
| `nara.ai.oos` | Counter | `reason` (guardrail/model) | Lonjakan injection |
| `hikaricp.connections.active/pending` | Gauge | `pool` | `pending > 0` selama 1 menit |
| `jvm.memory.used`, `process.cpu.usage` | Gauge | | > 85% selama 10 menit |

### 10.4 Health check

| Endpoint | Isi | Pemakai |
|---|---|---|
| `/actuator/health/liveness` | Proses hidup (tanpa cek dependensi) | Orkestrator: restart container |
| `/actuator/health/readiness` | Database tersedia, migrasi selesai, model ONNX termuat (bila provider `onnx-local`) | Load balancer: masukkan/keluarkan instance |
| `/actuator/health` | Ringkasan tanpa detail untuk publik | Pemeriksaan eksternal |

Baseline hanya memakai `/actuator/health` (juga dipakai `HEALTHCHECK` Dockerfile). Probe *liveness/readiness* diaktifkan dengan `management.endpoint.health.probes.enabled=true`.

### 10.5 Tracing

`OBS-06` OpenTelemetry (Micrometer Tracing) dengan propagasi W3C `traceparent` dari gateway, span untuk JDBC dan klien HTTP AI. Atribut span **TIDAK BOLEH** memuat isi pesan chat atau data keuangan.

### 10.6 Audit

- `SECURITY_EVENTS` adalah jejak audit keamanan aplikasi; katalog event di Lampiran B. `OBS-07` event yang hilang wajib ditambahkan: perubahan status oleh admin dengan ID admin pelaku, eksekusi transfer/top-up (ringkas, tanpa PII), perubahan buku penerima, akses admin ke data audit.
- Audit database (Oracle Unified Auditing) untuk DDL dan akses langsung oleh akun manusia ke skema produksi.

---

## 11. Deployment dan Konfigurasi

### 11.1 Lingkungan

| Lingkungan | Tujuan | Profil Spring | Database | Data | AI |
|---|---|---|---|---|---|
| Lokal | Pengembangan | `dev` | Oracle 23ai Free via Docker Compose | Seed demo `R__demo_seed` | `onnx-local` bila model tersedia; cloud opsional |
| CI | Build, test otomatis | `test` (to-be) | Oracle Free via Testcontainers | Data test per kelas | `disabled` atau mock |
| SIT | Integrasi antar sistem | `sit` (to-be) | Oracle non-produksi | Data sintetis | `onnx-local`; STT on-prem bila ada |
| UAT | Penerimaan bisnis | `uat` (to-be) | Oracle non-produksi | Data sintetis; **tidak boleh** salinan data nasabah tanpa masking | Sama dengan produksi |
| Produksi | Layanan nasabah | `prod` (to-be) | Oracle Enterprise Edition + standby | Data nasabah | Sesuai keputusan Q-04 |

Saat ini hanya profil `dev` yang ada, dan profil itu menjadi default (N-02). Persyaratan: `DEP-01` default profil adalah profil tanpa seed dan tanpa secret default; `DEP-02` profil `prod` mematikan Swagger, membatasi actuator, mematikan `baseline-on-migrate`, dan gagal start bila secret tidak ada.

### 11.2 Topologi target produksi

```mermaid
flowchart LR
  MOB["Aplikasi mobile"] -->|"HTTPS"| WAF["WAF dan API gateway<br/>TLS, rate limit global, mTLS opsional"]
  ADMW["Admin web, jaringan internal"] --> WAF
  WAF --> LB["Load balancer"]
  LB --> A1["nara-services #1"]
  LB --> A2["nara-services #2"]
  A1 --> DBP[("Oracle primary<br/>TDE")]
  A2 --> DBP
  DBP -. "Data Guard" .-> DBS[("Oracle standby")]
  A1 --> RL[("Store rate limit<br/>Redis atau sejenis")]
  A2 --> RL
  A1 -.-> STTI["STT on-prem<br/>Whisper internal"]
  A2 -.-> STTI
  A1 --> VAULT["Vault / KMS"]
  A2 --> VAULT
  A1 --> OBS["Log, metrik, tracing, SIEM"]
  A2 --> OBS
```

### 11.3 Artefak build dan container

- **Build:** `./mvnw clean package` menghasilkan `target/*.jar` (Spring Boot fat jar). Maven Wrapper 3.3.4 mengunduh Maven 3.9.16.
- **Dockerfile (multi-stage):** stage build `eclipse-temurin:25-jdk` (`dependency:go-offline`, `package -DskipTests`); stage runtime `eclipse-temurin:25-jre`, memasang `curl` untuk healthcheck, berjalan sebagai user non-root `nara`, `EXPOSE 8080`, `HEALTHCHECK` ke `/actuator/health` setiap 30 detik.
- **Gap:**
  - Direktori `models/` tidak disalin ke image dan file `model.quant.onnx` tidak ada di repo, sehingga provider `onnx-local` nonaktif di container (N-15).
  - Image build melewati test (`-DskipTests`); pipeline CI **WAJIB** menjalankan test sebelum build image (12.7).
  - Tag base image tidak dipatok ke digest; **SEBAIKNYA** dipatok (`@sha256:…`) dan dipindai kerentanannya.
  - Tidak ada opsi JVM container (mis. `-XX:MaxRAMPercentage`); **SEBAIKNYA** ditetapkan lewat `JAVA_TOOL_OPTIONS`.

### 11.4 Database lokal (Docker Compose)

`docker-compose.yml` di root repo hanya menjalankan Oracle:

- Image `gvenzl/oracle-free:${ORACLE_IMAGE_TAG:-23.26.4-slim}`, container `nara-oracle-db`, PDB `FREEPDB1`.
- User aplikasi dibuat otomatis (`APP_USER=${ORACLE_USER:-NARA_APP}`, password wajib dari `.env`); password SYS wajib dari `.env`.
- Port hanya di-bind ke `127.0.0.1:${ORACLE_PORT:-1521}`; volume `nara-oracle-data`; healthcheck `healthcheck.sh` (interval 30 detik, `start_period` 180 detik); batas sumber daya `ORACLE_CPU_LIMIT` (default 1,5 CPU) dan `ORACLE_MEMORY_LIMIT` (default 2560 MB), `shm_size` `ORACLE_SHM_SIZE` (default 1 GB); `restart: unless-stopped`, `stop_grace_period` 60 detik, log `json-file` 10 MB × 3; zona waktu `Asia/Jakarta`.
- Panduan lengkap: `docs/DATABASE_DOCKER.md`.

Catatan: `.env` dibaca oleh Docker Compose **dan** oleh Spring Boot (`spring.config.import: optional:file:.env[.properties]`) saat aplikasi dijalankan dari root repo (`./mvnw spring-boot:run` atau IDE). Variabel environment asli tetap menang, jadi di server cukup set environment seperti biasa. N-17 tertutup.

### 11.5 Referensi konfigurasi

Daftar lengkap variabel lingkungan ada di Lampiran C. Ringkasan kelompok:

| Kelompok | Prefix / properti | Catatan |
|---|---|---|
| Server | `SERVER_PORT`, `spring.profiles.active` | Default port 8080, profil default `dev` |
| Database | `SPRING_DATASOURCE_URL` atau `ORACLE_HOST/PORT/SERVICE/USER/PASSWORD` | Secret: `ORACLE_PASSWORD` |
| Keamanan | `NARA_JWT_SECRET`, `NARA_JWT_ACCESS_EXP_SECONDS`, `NARA_JWT_REFRESH_EXP_DAYS`, `NARA_CORS_ALLOWED_ORIGINS` | Secret: `NARA_JWT_SECRET` |
| Biaya | `NARA_EWALLET_ADMIN_FEE` | Biaya transfer ada di tabel `TRANSFER_METHODS` |
| AI NLU | `NARA_AI_PROVIDER`, `NARA_AI_BASE_URL`, `NARA_AI_API_KEY`, `NARA_AI_CHAT_MODEL`, `NARA_AI_TIMEOUT_MS`, `NARA_AI_CLOUD_FALLBACK_ENABLED`, `NARA_AI_ONNX_*` | Secret: `NARA_AI_API_KEY` |
| AI STT | `NARA_AI_STT_PROVIDER`, `NARA_AI_STT_BASE_URL`, `NARA_AI_STT_API_KEY`, `NARA_AI_STT_MODEL` | Default Groq Whisper (`https://api.groq.com/openai/v1`, `whisper-large-v3-turbo`); key STT wajib diisi sendiri, key NLU hanya diwarisi bila host STT sama dengan host NLU |

### 11.6 Strategi rilis

1. **Rolling deployment** dengan minimal 2 instance; readiness probe memastikan instance baru siap sebelum menerima trafik.
2. Migrasi database dijalankan **sebelum** rollout aplikasi dan harus kompatibel dengan versi aplikasi yang sedang berjalan (6.6).
3. **Rollback:** kembali ke image sebelumnya; migrasi tidak di-rollback, melainkan diperbaiki maju (*roll-forward*). Karena itu setiap migrasi wajib *expand-only* pada rilis pertama.
4. **Feature flag** untuk fitur berisiko (provider AI cloud, fitur compat, quest baru) agar bisa dimatikan tanpa deploy.
5. **Change management:** rilis produksi melalui CAB bank, dengan bukti test, hasil pemindaian keamanan, dan rencana rollback.

### 11.7 Backup dan pemulihan bencana

- `DEP-03` RMAN backup penuh mingguan, incremental harian, archive log setiap ≤ 5 menit (mendukung RPO ≤ 5 menit).
- `DEP-04` Standby database di DRC (Data Guard) dengan uji *switchover* minimal setahun sekali, sesuai kewajiban DRP bank.
- `DEP-05` Backup terenkripsi dan diuji restore minimal per kuartal.
- `DEP-06` Artefak non-database yang perlu dipulihkan: image container (registry), model ONNX (artifact repository), konfigurasi dan secret (vault).

---


## 12. Strategi Pengujian

### 12.1 Kondisi baseline

487 test (472 unit, 15 integrasi). Test integrasi memakai `@SpringBootTest` terhadap Oracle yang sedang berjalan (Docker Compose), bukan Testcontainers.

| Kelas | Jenis | Jumlah | Yang diuji |
|---|---|---|---|
| `AccountsServiceUnitTest` | Unit | 16 | Rekening aktif via `AccountMapper`; e-wallet tertaut/tidak; promo per placement; Growth 5 produk |
| `AssistantEwalletTopupServiceUnitTest` | Unit | 20 | Draf dan eksekusi top-up: kebijakan provider (aktif, min/max), fee, kecocokan draf, idempotensi |
| `AssistantInputLimitsTest` | Unit | 2 | Pesan chat > 500 karakter dan `sessionId` > 64 ditolak; chat ke-31 dan voice ke-11 per menit → 429 |
| `AssistantMenuShortcutEnumTest` | Unit | 26 | Kata kunci menu → id shortcut (termasuk akhiran -ku), menu "Segera hadir", pesan acak tidak cocok, urutan menu spesifik sebelum umum |
| `AssistantServiceUnitTest` | Unit | 35 | Urutan pipeline chat: guardrail (`TIER_0_GATEWAY`), edge case, Tier-0, ONNX enforce, model fallback (provider di-mock), konfirmasi saran, revisi draf; output model rusak/karangan dibuang; pencari menu tanpa model dan tidak mencuri perintah transfer; resolusi di luar transaksi; error STT; lanjutan "200rb"/nama setelah NARA menanyakan nominal/penerima |
| `AssistantTransferAndAnalyticsUnitTest` | Unit | 17 | 4 pengaman transfer chat, penerima tak dikenal tanpa nominal (kontak menang atas model), nominal ekstrem, mutasi, anomali (baseline 4 bulan), quest; klarifikasi hanya slot yang kurang |
| `AuthSecurityHardeningUnitTest` | Unit | 8 | Filter JWT dan status sesi/pengguna; refresh dengan row lock; biometrik; JSON audit aman |
| `BackendAuditFixesUnitTest` | Unit | 5 | CORS `X-Request-Id`; pemetaan 404/405/format tanggal/type mismatch; nominal beda dari draf ditolak sebelum PIN |
| `EdgeCaseTest` | Unit | 139 | Klasifikasi edge case percakapan (objek bukan uang, PIN di chat, judi/pinjol, minta/tagih uang, nominal minus, nomor rekening, periode), konflik nominal, revisi relatif, varian injection, pesan biasa tidak terblokir; balasan berisi nominal saja lolos guardrail |
| `IndonesianNumberParserTest` | Unit | 54 | Nominal angka, singkatan, dan kata bilangan bahasa Indonesia |
| `NluRoutingPolicyTest` | Unit | 12 | Keputusan KEEP_TIER0 / OVERRIDE_ACTION / REJECT_OUT_OF_SCOPE (skip bila model tidak ada) |
| `OnnxLocalNluProviderTest` | Unit | 4 | Model INT8, OOS untuk pertanyaan jauh/gibberish/injection, nonaktif aman tanpa folder model |
| `OnnxTemperatureTest` | Unit | 6 | Temperature scaling dan gerbang terkalibrasi (skip bila model tidak ada) |
| `PiiRedactionLoggingFilterTest` | Unit | 7 | Redaksi 7.8 termasuk email dan HP berformat |
| `PluggableAiProviderTest` | Unit | 4 | Provider OpenAI-compatible, Gemini, `onnx-local` + fallback cloud; PII diredaksi sebelum prompt dikirim |
| `RecipientSlotResolverTest` | Unit | 5 | Nama tanpa kata "ke", disambiguasi, typo ringan, tidak ada kandidat |
| `RoutingReplayTest` | Unit | 2 | Replay kalimat berlabel lewat Tier-0 + ONNX (skip bila `val.jsonl` atau model tidak ada) |
| `Tier0IndonesianParserTest` | Unit | 20 | Nominal informal, deteksi intent dan slot, nama bulan; kosakata sehari-hari (rebu/jeti, "1jt 500rb", "tf moci", ngirim, misi) |
| `GamificationServiceUnitTest` | Unit | 10 | Periode quest: `SPEND_CAP` tidak bisa diklaim sebelum periode selesai, dihitung ulang dari ledger (terima terlambat tidak membantu), quest kedaluwarsa tidak bisa diterima, `ACTION_COUNT` selesai tetap bisa diklaim, `claimable`/`EXPIRED`, voucher kedaluwarsa |
| `TransactionsServiceUnitTest` | Unit | 8 | Riwayat transaksi, filter, dan periode |
| `TransferFollowUpServiceTest` | Unit | 14 | Draf aktif per sesi, saran penerima tertunda, ekstraksi slot revisi |
| `TransfersServiceUnitTest` | Unit | 12 | Inquiry/execute transfer, fee metode, idempotensi, validasi draf |
| `UtilAndJwtTest` | Unit | 4 | JWT tanda tangan/verifikasi; format IDR, masking rekening |
| `AssistantFinancialCalculatorTest` | Unit | 6 | Simulasi target tabungan dihitung deterministik, tanpa model |
| `WondrFaqServiceTest` | Unit | 28 | Pencocokan pertanyaan dengan artikel FAQ wondr |
| `SahabatWondrFeaturesUnitTest` | Unit | 8 | Ulangi transaksi terakhir, mutasi dengan perbandingan dan pos terbesar, transaksi terbaru untuk pertanyaan "kapan terakhir" |
| `AuthAndRbacIntegrationTest` | Integrasi | 2 | Login, rotasi refresh, logout, RBAC, Swagger; kunci PIN 3× salah, buka kunci admin, enroll biometrik |
| `SchemaMigrationIntegrationTest` | Integrasi | 3 | 27 tabel, 48 FK, 3 view; seed sintetis; trigger append-only menolak `UPDATE`/`DELETE` |
| `TransferAndEwalletIntegrationTest` | Integrasi | 8 | CRUD penerima, lockout PIN `REQUIRES_NEW`, idempotensi, draf sekali pakai, transfer paralel tanpa race |
| `AssistantGamificationWrappedIntegrationTest` | Integrasi | 2 | 4 pengaman transfer, top-up, mutasi (kosong dan dengan data; tanggal dicocokkan dengan Oracle), anomali (dibandingkan oracle SQL), validasi suara; insights, Wrapped, privasi, quest dual-track (klaim `SPEND_CAP` sebelum periode → 422, sesudah periode → naik level) |

**Status eksekusi (23 Desember 2026, model NLU `2.0`):** `./mvnw test` hijau, 401 test, 0 gagal, 0 skip (`RoutingReplayTest` ikut jalan bila `nlp-training/data/val.jsonl` dan model tersedia). Setelah perbaikan follow-up "tf"/nominal tak terbaca/basa-basi, unit test dijalankan ulang: 389 unit, 0 gagal, 0 skip (integrasi tidak dijalankan ulang agar saldo demo tidak ter-reset). Test integrasi butuh Oracle lokal menyala.

**Status eksekusi (25 Desember 2026):** 472 unit test hijau, 0 gagal, 0 skip. 15 test integrasi tidak dijalankan pada tanggal ini karena me-reset saldo demo.

**Gap:** tidak ada pengukuran cakupan (JaCoCo); tidak ada test negatif BOLA sistematis; skenario dua eksekusi paralel dengan **draf yang sama** (`TC-01`) belum diuji eksplisit (yang ada: draf berbeda); tidak ada contract test, uji beban, atau uji keamanan otomatis; integrasi butuh database yang dinyalakan manual.

### 12.2 Piramida pengujian (to-be)

| Lapisan | Alat | Lingkup | Kapan |
|---|---|---|---|
| Unit | JUnit 5, AssertJ, Mockito | Service, parser, guardrail, util, mapper | Setiap commit |
| Integrasi | `@SpringBootTest` + Testcontainers `gvenzl/oracle-free:23.26.4-slim` | Repository, SQL, migrasi, transaksi, locking, trigger | Setiap PR |
| Slice web | `@WebMvcTest` + Spring Security Test | Validasi DTO, kode error, otorisasi per endpoint | Setiap PR |
| Kontrak | Validasi respons terhadap OpenAPI (mis. Schemathesis/Prism) atau Newman dengan koleksi yang diperbarui | Seluruh 47 endpoint | Setiap PR |
| End-to-end API | Newman (koleksi Postman `docs/`) | Alur utama dan skenario error | Nightly di SIT |
| Keamanan | SAST (SonarQube/Semgrep), SCA (OWASP Dependency-Check/Snyk), pemindaian image (Trivy), DAST (OWASP ZAP), pentest manual | 7.13 | SAST/SCA tiap PR; DAST nightly; pentest pra-go-live dan tahunan |
| Kinerja | k6 atau Gatling | `NFR-PERF`, `NFR-CAP` | Sebelum UAT dan sebelum go-live |
| Evaluasi AI | Skrip evaluasi `nlp-training/` + set regresi | `NFR-AI` | Setiap perubahan model/parser/guardrail |
| UAT | Skenario bisnis oleh Product/Ops | Fitur MVP | Sebelum go-live |

### 12.3 Test wajib untuk modul uang dan keamanan

| ID | Skenario | Ekspektasi |
|---|---|---|
| `TC-01` | Dua `execute` paralel dengan draf yang sama | Tepat satu sukses; yang lain 409; saldo terpotong sekali |
| `TC-02` | `execute` diulang dengan `Idempotency-Key` sama dan nominal sama | Struk identik, tidak ada debit kedua |
| `TC-03` | `Idempotency-Key` sama, nominal berbeda | 409 `NARA-4006` |
| `TC-04` | Draf kedaluwarsa (> 5 menit) | Ditolak, tidak ada debit |
| `TC-05` | Nominal/rekening sumber berbeda dari draf asisten | Ditolak (setelah FR-TRF-05 / FR-AST-06 dipenuhi) |
| `TC-06` | Nominal di luar `min/max` metode dan melebihi limit harian | Ditolak (setelah FR-TRF-07) |
| `TC-07` | Rekening sumber `FROZEN`/`CLOSED` | Ditolak (setelah FR-TRF-08) |
| `TC-08` | PIN salah 3× dalam transaksi yang rollback | Penghitung tetap tersimpan; PIN terkunci; semua sesi dicabut |
| `TC-09` | Akses token setelah logout, setelah lockout, setelah admin mengunci pengguna | 401 `NARA-4017` / 403 `NARA-4011` |
| `TC-10` | Refresh token lama dipakai ulang | 401 `NARA-4017`; semua sesi dicabut; event `REFRESH_REPLAY_DETECTED` |
| `TC-11` | Dua refresh paralel dengan token sama | Tepat satu sukses |
| `TC-12` | Pengguna A memakai `accountId`, `recipientId`, `questId`, `voucherId`, `inquiryToken` milik pengguna B | 403/404, tidak ada data bocor |
| `TC-13` | Customer memanggil `/admin/**` | 403 `NARA-4004` |
| `TC-14` | `UPDATE`/`DELETE` langsung ke tabel append-only | `ORA-20001` |
| `TC-15` | Pesan chat berisi PIN, nomor rekening, NIK | Tidak muncul di log maupun `ASSISTANT_INTENT_LOGS` |
| `TC-16` | Prompt injection bahasa Indonesia dan Inggris | `OUT_OF_SCOPE`, tidak ada draf dibuat |
| `TC-17` | Klaim quest `SPEND_CAP` sebelum periode berakhir; voucher kedaluwarsa | Ditolak (setelah FR-GAM-03/04) |
| `TC-18` | Header `Idempotency-Key` > 64 karakter, `purposeCode` tidak dikenal | 400, bukan 500 (setelah N-08) |

### 12.4 Pengujian keamanan

- Pentest aplikasi dan API oleh pihak independen sebelum go-live dan minimal tahunan, sesuai SEOJK 29/SEOJK.03/2022 (CMP-05). Lingkup minimal: OWASP API Top 10, autentikasi/sesi, logika bisnis transaksi, AI prompt injection, konfigurasi.
- Pemindaian kerentanan dependensi pada setiap PR; kerentanan *critical/high* memblokir merge kecuali ada pengecualian tertulis.
- Pemindaian secret (mis. gitleaks) pada setiap commit; nilai default secret di `application.yml` akan terdeteksi dan **WAJIB** dihapus (R-14).

### 12.5 Pengujian kinerja

- Skenario campuran: 70% baca (dashboard, riwayat, rekap), 15% chat, 10% inquiry, 5% execute; ramp-up ke target `NFR-CAP-01`, lalu *soak test* 2 jam.
- Data: ≥ 100.000 pengguna sintetis, ≥ 1 juta baris ledger.
- Ukur: p50/p95/p99 per endpoint, utilisasi pool koneksi, wait event Oracle, GC, memori model ONNX.
- Uji khusus: lonjakan eksekusi pada **satu rekening** yang sama (kontensi lock), dan provider AI lambat (pastikan pool tidak habis setelah R-13 diperbaiki).

### 12.6 Evaluasi AI

- Set evaluasi saat ini 109 sampel validasi dan 19 *unseen probe* (lulus 19/19). Ini cukup untuk prototipe, belum untuk produksi.
- `TST-AI-01` bangun set evaluasi ≥ 1.000 kalimat berlabel dari variasi bahasa nyata (slang, typo, campur bahasa daerah/Inggris), termasuk ≥ 200 kalimat OOS dan ≥ 100 percobaan injection.
- `TST-AI-02` evaluasi gabungan pipeline (guardrail → Tier-0 → Tier-1), bukan hanya model; metrik: akurasi intent, akurasi slot (nominal, penerima), *false positive* OOS, porsi tiap tier.
- `TST-AI-03` set regresi dijalankan di CI setiap kali parser, guardrail, ambang, atau model berubah; penurunan > 1 poin persentase memblokir merge.
- `TST-AI-04` hasil evaluasi, versi model, dan checksum dicatat di inventaris model (`SEC-28`).

### 12.7 Quality gate CI/CD

```mermaid
flowchart LR
  C["Commit / PR"] --> B["Build + unit test"]
  B --> S["SAST, SCA, secret scan"]
  S --> I["Integrasi Testcontainers Oracle + migrasi"]
  I --> K["Contract test OpenAPI"]
  K --> G{"Gate: test hijau, coverage ≥ target, 0 isu critical"}
  G -->|"lulus"| IMG["Build image, pindai Trivy, tanda tangani"]
  IMG --> SIT["Deploy SIT + Newman E2E"]
  SIT --> UAT["UAT"]
  UAT --> PROD["Produksi via CAB"]
  G -->|"gagal"| X["Blokir merge"]
```

### 12.8 Data uji

- Lingkungan non-produksi **TIDAK BOLEH** memakai data nasabah asli tanpa anonimisasi/masking yang disetujui DPO (UU PDP).
- Seed `R__demo_seed.sql` hanya untuk lokal. SIT/UAT memakai generator data sintetis (pengguna, rekening, ledger berskala).
- Kredensial demo yang diketahui publik **TIDAK BOLEH** ada di lingkungan yang dapat diakses dari luar mesin developer.

### 12.9 Kriteria masuk dan keluar

| Tahap | Kriteria masuk | Kriteria keluar |
|---|---|---|
| SIT | Build hijau, test integrasi lulus, migrasi teruji | Seluruh `TC-01`..`TC-18` lulus; tidak ada defect *critical* |
| UAT | SIT keluar; data sintetis siap | Sign-off Product Owner; defect *major* ≤ 3 dengan workaround |
| Go-live | UAT sign-off; pentest tanpa temuan *critical/high* terbuka; uji beban memenuhi `NFR-PERF`; DPIA disetujui; runbook dan DRP teruji | Persetujuan CAB; P0 di 13.4 selesai |

---


## 13. Risiko, Isu Terbuka, dan Roadmap

### 13.1 Status 26 temuan review sebelumnya

Temuan `R-01`..`R-26` berasal dari review 3 Desember 2026 dan diverifikasi ulang terhadap commit `236686d`. Tingkat: **T** tinggi (uang atau sesi), **S** sedang (keamanan, privasi, stabilitas), **R** rendah (kerapian, konsistensi).

| ID | Tk | Modul | Temuan | Status 7 Des 2026 | Catatan |
|---|---|---|---|---|---|
| R-01 | T | auth/common | Access token tetap berlaku setelah logout, lockout, replay, atau admin mengunci pengguna | **Selesai** | Filter JWT memvalidasi sesi dan status per request (`NARA-4017`, `NARA-4011`) |
| R-02 | T | auth | Refresh tidak mengecek status pengguna | **Selesai** | `validateActiveUser` di refresh |
| R-03 | T | assistant | Execute top-up tidak mencocokkan request dengan draf | **Sebagian** | Nominal dicocokkan; rekening sumber dari request; `optionId`/`intentId` tidak divalidasi |
| R-04 | T | transfers | Execute transfer tidak mencocokkan nominal/rekening dengan draf; limit dan status rekening tidak ditegakkan | **Sebagian** | Nominal dicocokkan bila draf menyimpan nominal; rekening sumber, `min/max`, limit harian, `FROZEN`/`CLOSED` belum |
| R-05 | S | gamification | `SPEND_CAP` bisa diklaim segera; kedaluwarsa quest/voucher tidak dicek | Selesai (22 Des 2026) | `FR-GAM-03`, `FR-GAM-04`, `GamificationServiceUnitTest` |
| R-06 | S | auth | Dua refresh paralel bisa lolos | **Selesai** | `findByRefreshTokenHashForUpdate` |
| R-07 | S | common | Endpoint publik dengan Bearer kedaluwarsa ditolak filter (`NARA-4002`) | Terbuka | Klien tidak boleh mengirim `Authorization` ke `/auth/refresh`; atau filter melewati path publik |
| R-08 | S | auth | Biometrik memuat semua kredensial; tidak menghormati lockout | **Selesai** | Lookup by hash + index V5; cek `pin_locked_until` |
| R-09 | S | auth/admin | `detail_json` dirakit dengan string concat | **Selesai** | Serialisasi dari `Map` |
| R-10 | S | common | Rate limiter in-memory tanpa eviction, XFF dapat dipalsukan, endpoint AI/refresh tidak dibatasi | Terbuka | 7.6 |
| R-11 | S | assistant | Audio ke STT cloud (Groq) tanpa masking; LLM cloud nonaktif di konfigurasi default dan pesan diredaksi bila dinyalakan | Terbuka (sebagian) | 7.9, `CMP-01` |
| R-12 | S | assistant | `message_redacted` praktis berisi teks asli | Terbuka | 7.8 |
| R-13 | S | assistant | Panggilan AI/STT di dalam `@Transactional` | Terbuka | 3.6 |
| R-14 | S | common | Default JWT secret dan password DB di `application.yml` | Terbuka | 7.11 |
| R-15 | S | assistant | `model.quant.onnx` tidak ada; Tier-1 nonaktif; test ONNX gagal | Terbuka | |
| R-16 | R | privacy | Consent opt-out, hapus memori kosmetik, izin quest tidak dipakai | Terbuka | `CMP-01` |
| R-17 | R | admin | Ubah status tidak mencabut sesi; tanpa cek role target; bisa mengunci diri/admin lain | **Sebagian** | Sesi kini dicabut bila status bukan `ACTIVE`; cek role dan *maker-checker* belum |
| R-18 | R | transfers/auth | Enumerasi: inquiry PROXY membuka nama nasabah; login membedakan kondisi; hapus penerima membedakan 403/404 | Terbuka | Kini lebih eksplisit: `NARA-4010` vs `NARA-4003` vs `NARA-4011` |
| R-19 | R | transactions | Format tanggal salah menjadi 500 | **Selesai** | `NARA-4022` |
| R-20 | R | transactions | Riwayat tanpa paginasi, filter metode di memori, semua status tampil | Terbuka | |
| R-21 | R | transfers | `ref_id` dari timestamp + `hashCode` | Terbuka | |
| R-22 | R | insights | Feedback highlight di memori | Terbuka | |
| R-23 | R | common | `NARA-4005` dipakai sebagai 404 generik | Terbuka | Dipakai di 11 tempat |
| R-24 | R | assistant | Slang `gopek/cepek/gocap`; "bayar" selalu top-up; top-up tanpa rekening aktif → 500 | Terbuka | |
| R-25 | R | wrapped | Snapshot menyimpan RPG saat dihitung; bucket "malam" mencakup dini hari | Terbuka | |
| R-26 | R | accounts | `accountNumber` lengkap dikirim bersama versi masking | Terbuka | |

Ringkasan: **6 selesai**, **3 sebagian**, **17 terbuka**.

### 13.2 Temuan baru

| ID | Tk | Modul | Temuan | Lokasi | Rekomendasi |
|---|---|---|---|---|---|
| N-01 | S | common | Implementasi `PiiRedactionLoggingFilter` (rollback) tidak sesuai `PiiRedactionLoggingFilterTest`; 5 dari 6 test gagal; build merah | `common/config`, `unit/PiiRedactionLoggingFilterTest` | Putuskan spesifikasi (Q-11), selaraskan kode dan test |
| N-02 | T | konfigurasi | Profil default `dev` memuat seed dengan akun admin dan PIN yang dipublikasikan di README | `application.yml`, `R__demo_seed.sql` | Profil default tanpa seed; `prod` fail-fast |
| N-03 | S | auth | Enroll biometrik tanpa verifikasi PIN ulang: access token yang dicuri bisa dijadikan akses persisten | `AuthService.enrollBiometric` | Step-up PIN, notifikasi, cabut sesi lain |
| N-04 | S | auth | PIN 6 digit di-hash BCrypt tanpa pepper; mudah ditebak offline bila tabel bocor | `SecurityConfig`, `USER_CREDENTIALS` | Pepper di HSM/KMS atau verifikasi di HSM |
| N-05 | R | common | Algoritma JWT ditentukan panjang secret (default HS384); secret pendek diregangkan dengan SHA-256; tanpa `iss`/`aud` | `JwtService` | Patok algoritma, secret ≥ 256 bit, tambah klaim, rencana kunci asimetris |
| N-06 | S | assistant | API key Gemini dikirim di query string `?key=`; berisiko tercatat di log proxy | `GeminiNativeAiProvider` | Header `x-goog-api-key` |
| N-07 | S | auth/transfers | `REQUIRES_NEW` bersarang memakai koneksi tambahan; risiko pool habis | `PinVerificationService`, `SecurityEventService` | Uji beban, ukuran pool, pertimbangkan pola lain untuk audit |
| N-08 | R | transfers/assistant | `Idempotency-Key`, `purposeCode`, PIN execute tidak divalidasi format/panjang; nilai kepanjangan → 500 | DTO execute, controller | Validasi DTO dan header |
| N-09 | S | assistant | `candidates_json` menyimpan nama/nomor kandidat penerima tanpa redaksi | `AssistantService.logIntent` | Simpan ID kandidat saja |
| N-10 | R | common | `common/security` bergantung pada repository modul auth | `JwtAuthenticationFilter` | Port `SessionValidator` |
| N-11 | S | common | `traceId` tidak masuk log/MDC/header; `X-Request-Id` di-*expose* CORS tetapi tidak dipakai | `ErrorResponseFactory`, `SecurityConfig` | `OBS-02` |
| N-12 | R | auth | Perubahan role baru berlaku setelah access token habis | `JwtAuthenticationFilter` | Baca role dari DB atau cabut sesi saat role berubah |
| N-13 | S | transfers | Transfer sesama BNI tidak mengkredit rekening tujuan meski ada di NARA | `TransfersService.executeTransfer` | Kredit + ledger `CREDIT` dalam transaksi yang sama (urutan lock deterministik) |
| N-14 | R | insights | `startDayOfMonth` disimpan tetapi tidak dipakai | `InsightsService` | Hitung siklus dari pengaturan |
| N-15 | S | build | Image Docker tidak memuat `models/`; model tidak ada di repo | `Dockerfile` | Pipeline artefak model + checksum |
| N-16 | R | assistant | Tipe konten upload audio tidak divalidasi | `AssistantController` | Validasi MIME dan *magic bytes* |
| N-17 | R | docs | Dokumen tidak sinkron: README (folder `nara-fullstack/`, provider default "Sumopod", `onnx-local` disebut "planned", tautan `06_BACKEND_TSD.md` tidak ada), blueprint (`spring.config.import`), `openapi.yaml` dan Postman (katalog error lama) | `README.md`, `docs/` | Perbarui; hasilkan OpenAPI dari runtime |
| N-18 | S | transfers/assistant | Struk replay idempotensi memakai saldo terkini; replay top-up tidak membandingkan nominal | `executeTransfer`, `executeTopupBill` | Simpan dan kembalikan struk asli; bandingkan sidik jari request |
| N-19 | R | assistant | Rejeksi guardrail dicatat sebagai `TIER_1_SLM` sehingga metrik routing terdistorsi | `AssistantService` | Tier tersendiri |
| N-20 | R | assistant | `intentHint` diterima tetapi tidak dipakai | `AssistantChatRequest` | Pakai sebagai hint tervalidasi atau hapus |
| N-21 | S | transfers/assistant/gamification/wrapped | ID entitas dibentuk dari potongan UUID: 8 heksadesimal (32 bit) untuk penerima tersimpan, voucher, dan snapshot Wrapped; 12 heksadesimal (48 bit) untuk draf, transfer, top-up, intent, dan penerima dari tab terakhir. Peluang tabrakan sekitar 50% pada ±77 ribu ID 32 bit dan sekitar 16% pada 10 juta ID 48 bit. Tabrakan PK pada transfer/top-up/voucher dilaporkan sebagai 409 `NARA-4006` (pesan "duplikat" yang menyesatkan), pada penerima tersimpan menjadi 500 | `TransfersService`, `AssistantService`, `GamificationService`, `WrappedService` | ID 128 bit penuh atau ULID/UUIDv7; bedakan pelanggaran PK dari pelanggaran constraint idempotensi sebelum memetakan ke `NARA-4006` |
| N-22 | T | assistant/transactions | Pertanyaan mutasi di chat yang **menemukan transaksi** selalu 500 (`NARA-5000`): query native `findTop5MutationTransactions` atas `v_all_transactions` mengembalikan `oracle.sql.TIMESTAMPTZ` mentah yang tidak bisa diproyeksikan Spring ke `OffsetDateTime`. Test hanya menguji hasil kosong | `AccountLedgerEntryRepository`, `MutationTransactionProjection`, `AssistantMapper` | **Selesai (22 Des 2026)**: query memakai `SYS_EXTRACT_UTC(created_at) AS createdAtUtc` (`LocalDateTime`), mapper mengubah ke WIB; integration test mutasi dengan data, tanggal dicocokkan dengan Oracle |

### 13.3 Register risiko

Skala kemungkinan (K) dan dampak (D): 1 (sangat rendah) sampai 5 (sangat tinggi). Skor = K × D; ≥ 15 tinggi, 8–14 sedang, ≤ 7 rendah.

| ID | Risiko | Penyebab | K | D | Skor | Mitigasi | Pemilik | Prioritas |
|---|---|---|---|---|---|---|---|---|
| RSK-01 | Data nasabah (teks/suara) terkirim ke penyedia AI pihak ketiga tanpa dasar hukum | R-11, N-06 | 4 | 5 | 20 | Tetap `onnx-local` tanpa fallback; STT on-prem; masking; DPA dan penilaian vendor; key di header | Tech Lead + DPO | P0 |
| RSK-02 | PII (PIN, rekening, NIK, telepon) tersimpan di log dan telemetri AI | R-12, N-01, N-09 | 5 | 4 | 20 | `SEC-22`..`SEC-26`; purge data lama | Tech Lead | P0 |
| RSK-03 | Ketidakpatuhan UU PDP: tanpa DPIA, consent opt-out, hapus memori tidak nyata | R-16, `CMP-01`, `CMP-02` | 4 | 5 | 20 | DPIA, ROPA, opt-in, penghapusan nyata, prosedur insiden 3×24 jam | DPO + Product | P0 |
| RSK-04 | Deploy dengan secret default, profil dev, dan akun demo | R-14, N-02 | 3 | 5 | 15 | `SEC-33`, `SEC-34`, `DEP-01`, `DEP-02`, secret scan | DevOps | P0 |
| RSK-05 | Dana terdebit berbeda dari yang dikonfirmasi nasabah | R-03, R-04 | 3 | 5 | 15 | `FR-TRF-05`, `FR-AST-06`; `TC-05` | Tech Lead | P0 |
| RSK-06 | Transaksi melampaui batas atau dari rekening dibekukan | R-04 | 3 | 5 | 15 | `FR-TRF-07`, `FR-TRF-08`; `TC-06`, `TC-07` | Tech Lead | P0 |
| RSK-07 | Brute-force, credential stuffing, enumerasi nasabah | R-10, R-18, N-04 | 4 | 4 | 16 | `SEC-07`, `SEC-10`, `SEC-16`..`SEC-18`; WAF | Security | P0 |
| RSK-08 | Pool koneksi habis saat AI/STT lambat, layanan transaksi ikut terganggu | R-13, N-07 | 4 | 4 | 16 | AI di luar transaksi; circuit breaker; uji beban | Tech Lead | P0 |
| RSK-09 | Build merah dan regresi tidak terdeteksi | N-01, R-15 | 5 | 3 | 15 | Perbaiki test; quality gate CI (12.7) | QA Lead | P0 |
| RSK-10 | Tier-1 tidak aktif di container sehingga kualitas NLU turun atau trafik jatuh ke cloud | R-15, N-15 | 5 | 3 | 15 | Artefak model + checksum + readiness probe | ML/Tech Lead | P1 |
| RSK-11 | Farming XP dan voucher | R-05 | 4 | 3 | 12 | `FR-GAM-03`, `FR-GAM-04` | Product + Tech Lead | P1 |
| RSK-12 | Insiden tidak dapat ditelusuri cepat | N-11 | 4 | 3 | 12 | `OBS-01`..`OBS-07` | SRE | P1 |
| RSK-13 | Pengambilalihan akun persisten lewat enroll biometrik | N-03 | 2 | 5 | 10 | `SEC-06`, notifikasi `SEC-15` | Security | P1 |
| RSK-14 | Perilaku tidak konsisten saat diskalakan horizontal | R-10, R-22 | 3 | 3 | 9 | Store terdistribusi, persistensi feedback | Tech Lead | P1 |
| RSK-15 | Riwayat besar menyebabkan latensi dan memori tinggi | R-20 | 3 | 3 | 9 | Paginasi keyset (5.7) | Tech Lead | P1 |
| RSK-16 | Penyalahgunaan hak admin | R-17 | 2 | 4 | 8 | *Maker-checker*, audit ID admin | Security | P1 |
| RSK-17 | Bug integrasi klien karena dokumen kontrak tidak sinkron | N-17, R-23 | 4 | 2 | 8 | OpenAPI dari runtime, contract test, kode 404 spesifik | Tech Lead | P1 |
| RSK-18 | Sistem demo dianggap siap produksi padahal transaksi masih simulasi | AS-01, N-13 | 2 | 5 | 10 | Label jelas di dokumen dan UI; roadmap integrasi | Product Owner | P1 |
| RSK-19 | Tabrakan `ref_id` | R-21 | 2 | 3 | 6 | Sequence atau ULID | Tech Lead | P1 |
| RSK-20 | Role yang dicabut masih berlaku hingga 15 menit | N-12 | 2 | 3 | 6 | `SEC-05` | Tech Lead | P2 |
| RSK-21 | Transaksi gagal atau pesan "duplikat" palsu karena tabrakan ID pendek saat volume tumbuh | N-21 | 2 | 3 | 6 | ID 128 bit/ULID; pemetaan error per constraint | Tech Lead | P1 |

### 13.4 Roadmap remediasi

**P0 — wajib selesai sebelum memakai data nasabah nyata (pilot/UAT dengan data asli):**

1. Tetapkan spesifikasi redaksi (Q-11), selaraskan `PiiRedactionLoggingFilter` dengan test, terapkan ke `message_redacted`, `candidates_json`, dan log (N-01, R-12, N-09).
2. Hapus default secret; profil default tanpa seed; profil `prod` fail-fast (R-14, N-02).
3. Ikat eksekusi transfer dan top-up ke draf (nominal, rekening sumber, tujuan, metode, `optionId`, `intentId`) (R-03, R-04).
4. Tegakkan `min/max` metode, limit harian WIB, dan status rekening (R-04).
5. Kebijakan egress AI: `onnx-local` tanpa fallback; STT on-prem atau dinonaktifkan; API key di header (R-11, N-06, Q-04).
6. Keluarkan panggilan AI/STT dari transaksi database; tetapkan ukuran pool dari uji beban (R-13, N-07).
7. Rate limiting terdistribusi, proxy tepercaya, batas tambahan untuk refresh/chat/suara (R-10).
8. DPIA, ROPA, default consent, dan hapus memori yang nyata (R-16, `CMP-01`, `CMP-02`).
9. Build hijau dan quality gate CI (N-01, R-15).

**P1 — wajib selesai sebelum go-live:**

- Observability: log JSON, `traceId`/`X-Request-Id`, metrik Prometheus, probe readiness (N-11, 10).
- Paginasi riwayat dan audit (R-20); persistensi feedback highlight (R-22).
- ~~Aturan klaim quest dan kedaluwarsa voucher (R-05)~~ selesai; hormati izin personalisasi quest (R-16).
- Step-up PIN untuk enroll biometrik (N-03); anti-enumerasi login dan inquiry PROXY (R-18); *maker-checker* admin (R-17).
- Validasi input execute dan header (N-08); struk replay identik (N-18); `ref_id` berbasis sequence (R-21) dan ID entitas 128 bit (N-21).
- Kode error 404 spesifik (R-23); sinkronisasi README, OpenAPI, Postman (N-17); perbaiki R-07 di klien atau filter.
- Pipeline artefak model ONNX dan pemuatan di container (R-15, N-15); validasi upload audio (N-16).
- Perbaikan fungsional: siklus rekap (N-14), bucket jam Wrapped (R-25), nomor rekening di API (R-26), intent top-up tanpa rekening (R-24), tier guardrail (N-19), batas dependensi `common` (N-10).
- Pentest independen dan uji beban (12.4, 12.5).

**P2 — fase berikutnya:**

- Integrasi core banking, switching BI-FAST, dan biller e-wallet dengan pola *outbox*, idempotensi ujung-ke-ujung, circuit breaker, dan rekonsiliasi harian; kredit on-us (N-13).
- JWT asimetris dengan rotasi kunci (N-05); PIN di HSM; device binding berbasis kunci (FIDO2/passkey).
- Integrasi Fraud Detection System dan notifikasi transaksi (`SEC-14`, `SEC-15`).
- Role dari database (N-12); keputusan `intentHint` (N-20); evaluasi format error RFC 9457 untuk `/api/v2`.

### 13.5 Pertanyaan terbuka

| ID | Pertanyaan | Dampak bila belum dijawab | Pemilik |
|---|---|---|---|
| Q-01 | Platform produksi target (data center on-prem, private cloud, Kubernetes/OpenShift) dan topologi HA? | 11.2 dan `NFR-AVL-01` belum bisa difinalkan | Infrastruktur |
| Q-02 | Apakah fase berikutnya terintegrasi ke core banking/BI-FAST/biller nyata, atau tetap simulasi untuk demo? | Menentukan prioritas P2 dan status `AS-01` | Product Owner |
| Q-03 | Nilai limit resmi per metode dan limit harian per rekening/segmen (seed: INTERNAL Rp500 jt, BI-FAST Rp250 jt, Online Rp100 jt, harian Rp100 jt)? | `FR-TRF-07` | Product + Risk |
| Q-04 | Kebijakan pemakaian AI cloud (LLM dan STT): dilarang, boleh dengan masking dan DPA, atau boleh untuk data non-PII saja? | `FR-AST-03`, RSK-01 | DPO + Compliance |
| Q-05 | Periode retensi resmi per kategori data (6.8)? | Job purge/arsip | Legal + Compliance |
| Q-06 | Apakah enroll biometrik wajib step-up PIN dan mencabut sesi device lain? | `SEC-06` | Security |
| Q-07 | Default consent untuk analitik AI: opt-in atau opt-out? | `FR-PRV-02` | DPO |
| Q-08 | Riwayat transaksi menampilkan semua status (`PENDING`/`FAILED`) atau hanya `SUCCESS` seperti modul lain? | `FR-TRX-05` | Product |
| Q-09 | Target NFR resmi (latensi, ketersediaan, kapasitas)? | Bagian 9 | Product + SRE |
| Q-10 | Tata kelola admin: perlu *maker-checker*? Siapa yang mengelola akun admin? | `FR-ADM-05` | Security + Ops |
| Q-11 | Spesifikasi masking PII yang disepakati: versi lanjutan (sesuai test) atau versi rollback? Apa alasan rollback? | N-01, `SEC-22` | Tech Lead |

---


## Lampiran A. Kode vs Blueprint

Lampiran ini mencatat perbedaan antara blueprint produk (`09_FULL_PRODUCT_SYSTEM_BLUEPRINT.md`, versi 3 Desember 2026) dan kode pada baseline `236686d`. Untuk perilaku sistem, **kode adalah sumber kebenaran**; kolom "Tindakan" menyebutkan dokumen atau kode mana yang harus menyesuaikan. ID `BP-xx` dipakai untuk merujuk baris lampiran ini.

| ID | Area | Blueprint | Kode (`236686d`) | Tindakan |
|---|---|---|---|---|
| BP-01 | Jumlah endpoint | "43 endpoint" (bagian 4), padahal tabel modul memuat 39 endpoint + 5 endpoint kompatibilitas | 44 operasi pada 40 path (5.4) | Perbarui blueprint menjadi 44 |
| BP-02 | Lokasi kode | Tautan ke `nara-backend/.../modules/<modul>/XController.java` dan `common/api/ErrorCode.java` | Repo `nara-services`; paket `id.bni.nara.module.<modul>.{controller, service, repository, mapper, model}`; katalog error `common/constants/ErrorCodeEnum.java` (3.3) | Perbarui tautan blueprint |
| BP-03 | Envelope respons | `{ success, message, data, error: { code, details } }` | Sukses `{ success, data, pagination?, timestamp }`; gagal `{ success, error: { errorCode, message, path, timestamp, traceId, validationErrors, details }, timestamp }` (5.3) | Blueprint mengikuti kode |
| BP-04 | Kode error | 9 nama kode (`VALIDATION_ERROR`, `UNAUTHORIZED`, dst.) di `error.code` | 26 kode `NARA-4000`..`NARA-5001` di `error.errorCode`; nama hanya konstanta enum. Upload berlebih → 400 `NARA-4023`; path tidak ada → 404 `NARA-4019` (8.2) | Blueprint merujuk katalog 8.2 |
| BP-05 | Request login | `{ identifier, pin, deviceId }` | `{ email, pin, deviceId }` dengan `@Email`; kolom `USERS.email` (migrasi V4) | Perbarui blueprint |
| BP-06 | Algoritma JWT | HS256 | HMAC dipilih JJWT dari panjang secret; secret default 63 byte → HS384; secret < 32 byte diregangkan SHA-256; tanpa `iss`/`aud` (7.4) | Patok algoritma (N-05); RS256/JWKS di P2 |
| BP-07 | Validasi sesi | Access token 15 menit (tersirat *stateless*) | Setiap request memvalidasi sesi `sid` dan status pengguna di database (R-01 selesai) | Blueprint mengikuti kode; biaya query per request diperhitungkan di uji beban (9.2) |
| BP-08 | Lockout PIN | Salah 3× → terkunci 15 menit (`REQUIRES_NEW`) | Sama, ditambah pencabutan semua sesi aktif dan event `PIN_LOCKED` | Tambahkan ke blueprint |
| BP-09 | Logout | Body `{ refreshToken? }` | Tanpa body; sesi dicabut berdasarkan klaim `sid` | Perbarui blueprint |
| BP-10 | Audit refresh | Refresh menulis `SECURITY_EVENTS` | Hanya replay yang dicatat (`REFRESH_REPLAY_DETECTED`); refresh sukses tidak dicatat (Lampiran B) | Putuskan kebutuhan audit (`OBS-07`) |
| BP-11 | Header `X-Device-Id` | Wajib di semua request mobile | Hanya dicatat di access log; tidak dibandingkan dengan `AUTH_SESSIONS.device_id` | **SEBAIKNYA** dicocokkan sebagai kontrol tambahan (bukan kontrol utama, karena header dapat dipalsukan) |
| BP-12 | Daftar penerima | `?filter=ALL\|SAVED\|RECENT&search=`; `savedLimit: 50` | `?tab=saved\|recent&q=` (default `saved`); `savedLimit: 250` | Perbarui blueprint; tetapkan batas resmi bersama Product |
| BP-13 | Simpan penerima duplikat | 409 `DUPLICATE_TRANSACTION`; lebih dari 50 kontak → 400 | *Upsert*: nomor yang sama memperbarui alias dan tetap 201; batas 250 → 400 `NARA-4000` | Perbarui blueprint |
| BP-14 | Sumber riwayat transaksi | `v_all_transactions` | Query langsung `ACCOUNT_LEDGER_ENTRIES` (semua status), filter metode di memori, tanpa paginasi (`FR-TRX-04`, `FR-TRX-05`) | Keputusan Q-08 |
| BP-15 | Rate limiting | Bucket4j untuk `/auth/**` atau `/assistant/**` | Hanya POST login/biometrik (20/menit), inquiry (40), eksekusi transfer dan top-up (15); chat, suara, dan refresh tanpa batas; bucket di memori per instance (7.6) | `SEC-16`..`SEC-19` |
| BP-16 | Admin ubah status | `{ status, resetPinLockout? }` → `UserStatusUpdateResultDto` | `{ status, unlockPin }` (`unlockPin` boolean, default `false`) → `{ userId, status, unlockPin }` | Perbarui blueprint dan portal admin |
| BP-17 | Respons pasang badge | `AssistantRpgProfileDto` | `RewardsWalletDataDto` | Perbarui blueprint |
| BP-18 | Siklus rekap | Tanggal awal siklus gajian (1–28) dipakai untuk rekap | Disimpan, tetapi periode tetap bulan kalender (`FR-INS-03`) | Implementasi |
| BP-19 | Izin UU PDP | Enforcement izin, 403 saat mati | Wrapped → 403; analisis anomali mati → `GENERAL_HELP`; izin personalisasi quest disimpan tetapi tidak dipakai; tanpa baris consent = semua izin aktif (`FR-PRV-02`, `FR-GAM-08`) | Keputusan DPO (Q-07) |
| BP-20 | Hapus memori AI | "Clear AI Memory" | Hanya mengisi `memory_cleared_at` (bila baris consent belum ada, `UPDATE` tidak mengenai baris apa pun) dan mencatat event; log intent tidak dihapus (`FR-PRV-03`) | Implementasi penghapusan nyata |
| BP-21 | Zero PII ke cloud AI | NLU lokal; 0 data finansial/PII ke AI | STT mengirim audio mentah ke `NARA_AI_STT_BASE_URL` (default layanan eksternal); provider `openai-compatible`/`gemini` atau fallback cloud mengirim pesan mentah; API key Gemini di query string (`FR-AST-03`) | Kebijakan egress AI (RSK-01, P0) |
| BP-22 | Model ONNX | IndoBERT ONNX INT8 berjalan lokal | Kode provider siap, tetapi `model.quant.onnx` tidak ada di repo (folder model hanya berisi tokenizer, label, dan laporan evaluasi); tanpa file itu Tier-1 nonaktif (R-15, N-15) | Pipeline artefak model dengan checksum |
| BP-23 | Konfigurasi | "Zero hardcode": fee, bank, periode, dan STT dari Oracle/`.env` lewat `spring.config.import` | Biaya transfer dan bank dari tabel (sesuai); biaya top-up dari env; tidak ada `spring.config.import`, `.env` hanya dibaca Docker Compose; `application.yml` memuat default secret DB dan JWT (R-14, N-17) | Hapus default secret; dokumentasikan cara memuat env (11.4) |
| BP-24 | Request chat | `intentHint?` bagian dari kontrak | Diterima tetapi diabaikan (N-20) | Keputusan: pakai sebagai hint tervalidasi atau hapus |
| BP-25 | Upload suara | `.m4a`, maks. 5 MB | 5 MB per file, 6 MB per request; tipe file tidak divalidasi (N-16) | Validasi MIME dan *magic bytes* |
| BP-26 | Hardening go-live (5.2) | RS256/JWKS, Vault, profil `prod` tanpa seed, Whisper on-prem, TLS 1.3/WAF | Belum ada: profil `prod` belum dibuat dan profil default `dev` memuat seed (N-02); JWT HMAC; STT default eksternal | Roadmap P0/P2 (13.4) |

## Lampiran B. Katalog Event Audit

Semua event ditulis ke `SECURITY_EVENTS` (append-only, dijaga trigger `ORA-20001`) oleh `SecurityEventService` dalam transaksi `REQUIRES_NEW`, sehingga tetap tersimpan walaupun transaksi pemanggil rollback. `user_id` selalu pengguna yang terdampak.

**Sumber `ip_address`.** Endpoint auth memakai nilai pertama `X-Forwarded-For` bila ada, selain itu alamat remote. Eksekusi transfer dan top-up memakai alamat remote. Event dari modul privacy dan admin tidak mengisi IP.

| Event | Sumber | Kapan dicatat | Konteks tambahan | `detail_json` |
|---|---|---|---|---|
| `LOGIN_SUCCESS` | `PinVerificationService` | PIN benar saat login | — | `{"method":"PIN"}` |
| `LOGIN_FAILED` | `PinVerificationService` | PIN salah saat login, percobaan 1–2 | — | `{"remainingAttempts":n}` |
| `LOGIN_BIOMETRIC` | `AuthService` | Login biometrik berhasil | — | `{"deviceId":"…"}` |
| `BIOMETRIC_ENROLLED` | `AuthService` | Token biometrik didaftarkan atau diganti | — | `{"deviceId":"…"}` |
| `PIN_VERIFIED` | `PinVerificationService` | PIN benar saat eksekusi transfer atau top-up | `session_id` diisi; `draft_id` diisi untuk transfer, kosong untuk top-up | `{"method":"PIN"}` |
| `PIN_FAILED` | `PinVerificationService` | PIN salah saat transaksi, percobaan 1–2 | sama seperti `PIN_VERIFIED` | `{"remainingAttempts":n}` |
| `PIN_LOCKED` | `PinVerificationService` | Salah ke-3 (login atau transaksi); PIN dikunci 15 menit dan semua sesi dicabut | saat transaksi: `session_id` diisi, `draft_id` hanya untuk transfer | `{"failedCount":n}` |
| `REFRESH_REPLAY_DETECTED` | `AuthService` | Refresh token yang sudah dicabut dipakai ulang; semua sesi pengguna dicabut | — | `{}` |
| `LOGOUT` | `AuthService` | Logout | — | `{}` |
| `PRIVACY_CONSENT_UPDATED` | `PrivacyService` | `PUT /assistant/privacy` | — | `{"anomaly":b,"wrapped":b,"quest":b}` |
| `AI_MEMORY_CLEARED` | `PrivacyService` | `POST /assistant/privacy/clear-memory` | — | `{}` |
| `ADMIN_STATUS_UPDATED` | `AdminService` | `PATCH /admin/users/{userId}/status` | `user_id` = pengguna target; **ID admin pelaku tidak dicatat** | `{"status":"…","unlockPin":b}` |

Sembilan event pertama berasal dari `SecurityEventTypeEnum`; tiga terakhir berupa string literal di service. **To-be:** semua tipe event **WAJIB** didefinisikan di satu enum.

**Kejadian yang belum dicatat (`OBS-07`):**

| Kejadian | Kondisi saat ini | Usulan |
|---|---|---|
| Login dengan email tidak terdaftar (`NARA-4010`) | Tidak ada event; deteksi *credential stuffing* bergantung pada log aplikasi | Event dengan hash email (bukan email mentah) dan IP |
| Login biometrik gagal (`NARA-4012`, `NARA-4013`) | Tidak ada event | Event dengan `deviceId` dan IP |
| Refresh token tidak dikenal atau kedaluwarsa; refresh sukses | Tidak ada event | Minimal event untuk kegagalan; refresh sukses opsional (volume tinggi) |
| Eksekusi transfer dan top-up berhasil | Hanya `PIN_VERIFIED`; data transaksi ada di `TRANSFERS`/`EWALLET_TOPUPS` | Event ringkas `TRANSFER_EXECUTED`/`TOPUP_EXECUTED` berisi `refId` tanpa PII |
| Akses admin ke data audit dan analitik | Tidak ada event | Event `ADMIN_READ_AUDIT` dengan ID admin |
| Perubahan status oleh admin | Tanpa ID admin pelaku | Tambah `actorUserId` (FR-ADM-05) |
| Rate limit terlampaui (429) | Tidak ada event | Metrik dan event teragregasi per subjek |
| Penambahan, perubahan, dan penghapusan penerima | Tidak ada event | Event dengan nomor rekening termasking |

## Lampiran C. Referensi Konfigurasi

### C.1 Variabel lingkungan aplikasi (`application.yml`)

Nilai default secret **sengaja tidak dicantumkan** di dokumen ini. Kolom "Prod" menandai variabel yang **WAJIB** diisi eksplisit di lingkungan produksi.

| Variabel | Properti | Default | Prod | Secret | Keterangan |
|---|---|---|---|---|---|
| `SERVER_PORT` | `server.port` | `8080` | | | |
| `SPRING_PROFILES_ACTIVE` | `spring.profiles.active` | `dev` | ✔ | | Profil `dev` memuat seed demo (N-02); produksi **TIDAK BOLEH** memakai `dev` |
| `SPRING_DATASOURCE_URL` | `spring.datasource.url` | `jdbc:oracle:thin:@//${ORACLE_HOST}:${ORACLE_PORT}/${ORACLE_SERVICE}` | ✔ | | Bila diisi, mengalahkan tiga variabel di bawah |
| `ORACLE_HOST` | bagian dari URL | `localhost` | | | |
| `ORACLE_PORT` | bagian dari URL; juga port host di Compose | `1521` | | | |
| `ORACLE_SERVICE` | bagian dari URL | `FREEPDB1` | | | |
| `ORACLE_USER` | `spring.datasource.username`; `APP_USER` di Compose | `NARA_APP` | ✔ | | |
| `ORACLE_PASSWORD` | `spring.datasource.password`; `APP_USER_PASSWORD` di Compose | Default tertanam di repo (R-14) | ✔ | ✔ | Default **WAJIB** dihapus; ambil dari vault |
| `NARA_JWT_SECRET` | `nara.security.jwt-secret` | Default tertanam di repo (R-14) | ✔ | ✔ | Minimal 256 bit acak; algoritma dipatok (N-05) |
| `NARA_JWT_ACCESS_EXP_SECONDS` | `nara.security.access-exp-seconds` | `900` | | | |
| `NARA_JWT_REFRESH_EXP_DAYS` | `nara.security.refresh-exp-days` | `7` | | | |
| `NARA_CORS_ALLOWED_ORIGINS` | `nara.security.cors-allowed-origins` | `http://localhost:8081,http://localhost:5173,http://127.0.0.1:8081` | ✔ | | Daftar kosong jatuh ke `*` dengan kredensial (`SEC-32`) |
| `NARA_EWALLET_ADMIN_FEE` | `nara.fees.ewallet-topup` | `1500` | | | Rupiah; biaya transfer ada di tabel `TRANSFER_METHODS` |
| `NARA_AI_PROVIDER` | `nara.ai.provider` | `onnx-local` | ✔ | | `onnx-local` \| `openai-compatible` \| `gemini` \| `disabled` |
| `NARA_AI_BASE_URL` | `nara.ai.base-url` | `https://ai.sumopod.com/v1` | | | Endpoint eksternal; tunduk pada kebijakan egress (FR-AST-03) |
| `NARA_AI_API_KEY` | `nara.ai.api-key` | kosong | | ✔ | |
| `NARA_AI_CHAT_MODEL` | `nara.ai.chat-model` | `gpt-4o-mini` | | | |
| `NARA_AI_TIMEOUT_MS` | `nara.ai.timeout-ms` | `8000` | | | Lihat R-13 terkait transaksi database |
| `NARA_AI_CLOUD_FALLBACK_ENABLED` | `nara.ai.cloud-fallback-enabled` | `false` | ✔ | | **WAJIB** `false` sampai kebijakan egress disetujui |
| `NARA_AI_ONNX_MODEL_DIR` | `nara.ai.onnx.model-dir` | `./models/nara-intent-onnx` | ✔ | | Harus berisi `model.quant.onnx` dan tokenizer |
| `NARA_AI_ONNX_CONFIDENCE_THRESHOLD` | `nara.ai.onnx.confidence-threshold` | `0.60` | | | Gerbang ganda Tier-1 |
| `NARA_AI_ONNX_MARGIN_THRESHOLD` | `nara.ai.onnx.margin-threshold` | `0.20` | | | |
| `NARA_AI_ONNX_MAX_LENGTH` | `nara.ai.onnx.max-length` | `64` | | | Panjang token maksimum |
| `NARA_AI_STT_PROVIDER` | `nara.ai.stt.provider` | `openai-compatible` | ✔ | | |
| `NARA_AI_STT_BASE_URL` | `nara.ai.stt.base-url` | mewarisi `NARA_AI_BASE_URL` | ✔ | | Arahkan ke STT on-prem (RSK-01) |
| `NARA_AI_STT_API_KEY` | `nara.ai.stt.api-key` | mewarisi `NARA_AI_API_KEY` | | ✔ | |
| `NARA_AI_STT_MODEL` | `nara.ai.stt.model` | `whisper-1` | | | |

### C.2 Variabel khusus Docker Compose

| Variabel | Default | Keterangan |
|---|---|---|
| `ORACLE_IMAGE_TAG` | `23.26.4-slim` | Alternatif `23.26.4-slim-faststart` |
| `ORACLE_SYS_PASSWORD` | wajib (`:?`) | Password SYS/SYSTEM; hanya dibaca saat inisialisasi pertama. Secret |
| `ORACLE_SHM_SIZE` | `1g` | |
| `ORACLE_CPU_LIMIT` | `1.5` | |
| `ORACLE_MEMORY_LIMIT` | `2560m` | |

`ORACLE_PORT`, `ORACLE_USER`, dan `ORACLE_PASSWORD` dipakai bersama oleh Compose dan aplikasi. Template `.env.example` di-*commit* ke repo; isinya **WAJIB** tetap berupa placeholder, sedangkan `.env` asli tidak boleh di-*commit* (sudah di `.gitignore`).

### C.3 Properti tetap

Properti berikut tidak memakai placeholder variabel, tetapi tetap dapat dioverride lewat *relaxed binding* Spring Boot (mis. `SPRING_DATASOURCE_HIKARI_MAXIMUMPOOLSIZE`).

| Properti | Nilai |
|---|---|
| `server.shutdown` | `graceful` |
| `spring.application.name` | `nara-backend` |
| `spring.datasource.hikari.*` | `maximum-pool-size` 15, `minimum-idle` 3, `connection-timeout` 15000 ms |
| `spring.jpa.open-in-view` / `hibernate.ddl-auto` | `false` / `validate` |
| `hibernate.jdbc.time_zone`, `spring.jackson.time-zone` | `Asia/Jakarta` |
| `spring.flyway.*` | `enabled` true, `locations` `classpath:db/migration` (+ `classpath:db/seed` di profil `dev`), `baseline-on-migrate` true |
| `spring.servlet.multipart.*` | `max-file-size` 5MB, `max-request-size` 6MB |
| `management.endpoints.web.exposure.include` | `health,info` |
| `springdoc.*` | Swagger UI `/swagger-ui.html`, API docs `/v3/api-docs` |

### C.4 Parameter kebijakan di kode

Nilai berikut ditanam di kode (enum atau konstanta). Nilai yang memengaruhi risiko bisnis **SEBAIKNYA** dipindahkan ke tabel parameter yang perubahannya diaudit dan memakai persetujuan kedua (*maker-checker*).

| Parameter | Nilai | Rujukan |
|---|---|---|
| Percobaan PIN salah sebelum terkunci / lama kunci | 3 kali / 15 menit | `FR-AUTH-02` |
| Masa berlaku draf transfer dan top-up | 5 menit, sekali pakai | `FR-TRF-03` |
| Rate limit (per menit) | login/biometrik 20, inquiry 40, eksekusi 15; jendela 60 detik | 7.6 |
| Penerima tersimpan / panjang alias / nomor rekening | 250 / ≤ 25 karakter / 6–32 karakter | `FR-TRF-12` |
| Ambang nominal ekstrem | 5 × median transfer pengguna | 4.6 |
| Ambang pencocokan penerima / confidence Tier-2 | 0,72 / 0,45 | 4.6 |
| Hadiah quest | 150 XP; badge +25 XP; voucher berlaku 30 hari; `next_level_xp` +150 per level | `FR-GAM-02`, `FR-GAM-05` |
| Badge yang dipasang | maks. 3 | `FR-GAM-06` |
| Batas audit admin | 1–200, default 50 | `FR-ADM-03` |
| Jejak audit privasi | 10 kejadian terakhir | 4.10 |
| Panjang minimal token biometrik | 12 karakter | `FR-AUTH-04` |
| Cost BCrypt PIN | 10 | 7.4 |

## Lampiran D. Matriks Keterlacakan

Menghubungkan fitur blueprint dengan persyaratan, endpoint (nomor di 5.4), tabel, dan pengujian. Kolom "Test otomatis" berisi kelas test yang sudah ada (12.1); kolom "Test rencana" merujuk 12.3 dan 12.6.

| Fitur blueprint | Modul | Persyaratan | Endpoint | Tabel utama | Test otomatis | Test rencana |
|---|---|---|---|---|---|---|
| `BASE-01` Autentikasi, biometrik, sesi | auth, common | `FR-AUTH-01`..`10`, `SEC-01`..`SEC-13` | #1–5 | `USERS`, `USER_CREDENTIALS`, `AUTH_SESSIONS`, `SECURITY_EVENTS` | `AuthSecurityHardeningUnitTest`, `UtilAndJwtTest`, `AuthAndRbacIntegrationTest`, `TransferAndEwalletIntegrationTest` (lockout) | `TC-08`..`TC-11` |
| `BASE-02` Dashboard, rekening, e-wallet, Growth | accounts | `FR-ACC-01`..`04` | #6–9 | `ACCOUNTS`, `EWALLET_ACCOUNTS` | `AccountsServiceUnitTest` | `TC-12` |
| `BASE-03` Transfer manual | transfers | `FR-TRF-01`..`14`, `SEC-14` | #10–15 | `BANKS`, `TRANSFER_METHODS`, `RECIPIENTS`, `TRANSFER_DRAFTS`, `TRANSFERS`, `TRANSFER_STATUS_HISTORY`, `ACCOUNTS`, `ACCOUNT_LEDGER_ENTRIES`, `USER_QUESTS` | `TransferAndEwalletIntegrationTest`, `BackendAuditFixesUnitTest` | `TC-01`..`TC-07`, `TC-12`, `TC-18` |
| `BASE-03` Bukti transaksi dan riwayat | transactions | `FR-TRX-01`..`06` | #16 | `ACCOUNT_LEDGER_ENTRIES`, `ACCOUNTS` | `BackendAuditFixesUnitTest`, `TransferAndEwalletIntegrationTest`, `AssistantGamificationWrappedIntegrationTest` | — |
| `MVP-01..03` Chat, suara, top-up e-wallet | assistant | `FR-AST-01`..`11`, `SEC-27`..`SEC-30` | #17–20 | `ASSISTANT_INTENT_LOGS`, `TRANSFER_DRAFTS`, `EWALLET_TOPUP_DRAFTS`, `EWALLET_TOPUPS`, `EWALLET_ACCOUNTS`, `ACCOUNTS`, `ACCOUNT_LEDGER_ENTRIES`, `RECIPIENTS`, `CATEGORY_MONTHLY_BASELINES` | `Tier0IndonesianParserTest`, `RecipientSlotResolverTest`, `OnnxLocalNluProviderTest`, `PluggableAiProviderTest`, `AssistantGamificationWrappedIntegrationTest` | `TC-05`, `TC-15`, `TC-16`, `TST-AI-01`..`04` |
| `MVP-04` Insight PFM dan rekap | insights | `FR-INS-01`..`05` | #26–31 | `v_all_transactions`, `ACCOUNTS`, `RECAP_SETTINGS` | `AssistantGamificationWrappedIntegrationTest` | — |
| `MVP-05` wondr Wrapped | wrapped | `FR-WRP-01`..`04` | #32 | `WRAPPED_MONTHLY_SNAPSHOTS`, `v_all_transactions`, `RPG_PROFILES`, `USER_PRIVACY_CONSENTS` | `AssistantGamificationWrappedIntegrationTest` | — |
| `MVP-06` Quest dual-track dan RPG | gamification | `FR-GAM-01`..`08` | #21–25 | `USER_QUESTS`, `RPG_PROFILES`, `USER_BADGES`, `USER_VOUCHERS` | `AssistantGamificationWrappedIntegrationTest` | `TC-12`, `TC-17` |
| `PDP-01` AI Privacy Vault | privacy | `FR-PRV-01`..`05`, `CMP-01`, `CMP-02` | #33–35 | `USER_PRIVACY_CONSENTS`, `SECURITY_EVENTS` | `AssistantGamificationWrappedIntegrationTest` | `TC-15` |
| `ADM-01` Admin analytics dan RBAC | admin | `FR-ADM-01`..`05` | #36–39 | `USERS`, `USER_CREDENTIALS`, `AUTH_SESSIONS`, `ASSISTANT_INTENT_LOGS`, `SECURITY_EVENTS`, `v_all_transactions`, `USER_QUESTS` | `AuthAndRbacIntegrationTest` | `TC-13` |
| Endpoint kompatibilitas (di luar MVP) | compat | — | #40–44 | — | — | — |
| Skema, audit append-only, migrasi | common, db | `DM-01`..`DM-09` | — | 27 tabel, 3 view, 3 trigger | `SchemaMigrationIntegrationTest` | `TC-14` |
| Aturan emas `GR-1`..`GR-4` | lintas modul | `FR-TRF-04`, `FR-TRF-05`, `FR-AST-03`, `FR-AST-06`, `FR-GAM-07` | #15, #17–20 | `TRANSFERS`, `EWALLET_TOPUPS`, `ACCOUNT_LEDGER_ENTRIES` | `TransferAndEwalletIntegrationTest`, `AssistantGamificationWrappedIntegrationTest` | `TC-01`..`TC-05`, `TC-15`, `TC-16` |

## Lampiran E. Referensi

### E.1 Dokumen internal

| Dokumen | Lokasi | Catatan |
|---|---|---|
| README proyek | `README.md` | Beberapa bagian tidak sinkron dengan kode (N-17) |
| Kontrak API | `docs/API_CONTRACT.md` | Detail field per endpoint; memuat 26 kode error |
| OpenAPI | `docs/openapi.yaml` (OpenAPI 3.0.3, 40 path) dan runtime `/v3/api-docs` | Katalog error belum lengkap |
| Panduan database lokal | `docs/DATABASE_DOCKER.md` | Docker Compose Oracle 23ai Free |
| Koleksi Postman | `docs/NARA_ALP_Postman_Collection.json`, `docs/NARA_ALP_Local.postman_environment.json` | 72 request; katalog error lama |
| Migrasi dan seed | `src/main/resources/db/migration/V1`..`V5`, `db/seed/R__demo_seed.sql` | Sumber kebenaran skema |
| Laporan evaluasi model | `models/nara-intent-onnx/eval_report.json` | Metrik Tier-1 (4.6) |
| Product & System Blueprint | `09_FULL_PRODUCT_SYSTEM_BLUEPRINT.md` (dokumen produk di luar repo) | Perbedaan di Lampiran A |
| Review "Peta Modul NARA" | Review arsitektur internal, 3 Desember 2026 | Sumber temuan `R-01`..`R-26` |

### E.2 Regulasi

Butir bertanda † perlu diverifikasi nomor dan status resminya oleh Legal/Compliance (lihat 7.12).

- Undang-Undang No. 27 Tahun 2022 tentang Pelindungan Data Pribadi.
- Peraturan Pemerintah No. 33 Tahun 2026 sebagai pelaksana UU PDP †.
- POJK No. 11/POJK.03/2022 tentang Penyelenggaraan Teknologi Informasi oleh Bank Umum.
- Ketentuan pelaksana OJK pengganti SEOJK No. 21/SEOJK.03/2017 tentang manajemen risiko TI bank umum †.
- SEOJK No. 29/SEOJK.03/2022 tentang Ketahanan dan Keamanan Siber bagi Bank Umum.
- POJK No. 22 Tahun 2023 tentang Pelindungan Konsumen dan Masyarakat di Sektor Jasa Keuangan.
- PBI No. 3 Tahun 2023 tentang Pelindungan Konsumen Bank Indonesia, beserta perubahannya (termasuk PBI No. 6 Tahun 2026 †).
- OJK, *Tata Kelola Kecerdasan Artifisial Perbankan Indonesia* (2025).
- Undang-Undang No. 8 Tahun 1997 tentang Dokumen Perusahaan.

### E.3 Standar teknis

- ISO/IEC 25010:2023, *Systems and software Quality Requirements and Evaluation (SQuaRE): Product quality model*.
- OWASP API Security Top 10 (2023); OWASP Application Security Verification Standard (ASVS) 5.0; OWASP Top 10 for LLM Applications (2025).
- NIST SP 800-63B, *Digital Identity Guidelines: Authentication and Lifecycle Management*.
- RFC 2119 dan RFC 8174 (kata kunci normatif); RFC 9457 (*Problem Details for HTTP APIs*); RFC 8594 (header `Sunset`); RFC 9745 (header `Deprecation`).
- IETF Internet-Draft *The Idempotency-Key HTTP Header Field* (httpapi working group).
- W3C *Trace Context* (header `traceparent`).
- C4 model untuk diagram arsitektur; Mermaid untuk diagram di dokumen ini.

---

*Akhir dokumen. Perubahan pada dokumen ini mengikuti proses di bagian 0.5 dan dicatat di riwayat versi.*
