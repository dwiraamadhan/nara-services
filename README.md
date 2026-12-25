# NARA (*Sahabat Wondr*) — System Overview

> Rekap lengkap backend `nara-services`: arsitektur high-level, modul & fungsi, flow bisnis end-to-end, relasi data (ERD), AI/NLU, konfigurasi, testing, dan catatan known-gap.
> Dokumen ini ditulis berdasarkan **perilaku kode aktual** (bukan spesifikasi lama). Bila ada perbedaan dengan dokumen lain, dicatat di [§10](#10-catatan-gap--known-limitations).

**Dokumen detail terkait**

| Dokumen | Isi |
|---|---|
| [API_CONTRACT.md](./docs/API_CONTRACT.md) | Kontrak request/response per endpoint |
| [openapi.yaml](./docs/openapi.yaml) | Spesifikasi OpenAPI 3.0.3 |
| [NLU_ASSISTANT.md](./docs/NLU_ASSISTANT.md) | Detail NLU asisten (typo, konteks, routing model, evaluasi) |
| [TECHNICAL_SPECIFICATION.md](./docs/TECHNICAL_SPECIFICATION.md) | Spesifikasi teknis lengkap |
| [DATABASE_DOCKER.md](./docs/DATABASE_DOCKER.md) | Setup Oracle lokal via Docker |
| [NARA_ALP_Full_Postman_Collection.json](./docs/NARA_ALP_Full_Postman_Collection.json) | Postman collection |
| [../nlp-training/README.md](./nlp-training/README.md) | Pipeline training & rilis model NLU |

---

## Quick Start (setelah clone)

Prasyarat: **Docker** (untuk Oracle 23ai) dan **JDK 25**. Maven tidak perlu dipasang karena sudah ada `./mvnw`.

```bash
git clone https://github.com/dwiraamadhan/nara-services.git
cd nara-services
cp .env.example .env      # isi ORACLE_SYS_PASSWORD, ORACLE_PASSWORD, NARA_JWT_SECRET (min. 32 karakter)
docker compose up -d      # Oracle 23ai; tunggu `docker compose ps` = healthy (pertama kali 1–3 menit)
./scripts/fetch-model.sh  # model NLU ONNX ~125 MB dari GitHub Release, dicek sha256 (Windows: lihat di bawah)
./mvnw spring-boot:run    # profile dev: Flyway membuat skema + data demo
```

| Setelah jalan | Alamat / nilai |
|---|---|
| API | `http://localhost:8080/api/v1` |
| Swagger UI | `http://localhost:8080/swagger-ui.html` |
| Akun demo | `nara.demo@example.com` / PIN `123456` |

- **Model NLU ONNX** tidak ikut di Git (`models/**/*.onnx` di-ignore, di atas batas 100 MB GitHub). `scripts/fetch-model.sh` mengunduhnya dari release [`2.1`](https://github.com/dwiraamadhan/nara-services/releases/tag/2.1); di Windows tanpa Git Bash: `powershell -ExecutionPolicy Bypass -File scripts\fetch-model.ps1`. Tanpa model, backend tetap jalan tetapi hanya memakai parser Tier-0: log startup menulis `OnnxLocalNluProvider disabled`, dan kalimat santai yang tidak dikenali parser dijawab "di luar cakupan". Melatih ulang model: [nlp-training/README.md](./nlp-training/README.md).
- **Aplikasi mobile:** `cd nara && cp .env.example .env` sudah memakai backend ini (`EXPO_PUBLIC_USE_MOCK_API=false`, `EXPO_PUBLIC_API_BASE_URL=auto`). HP dan laptop harus satu jaringan. Detail di README repo mobile.
- **Test:** `./mvnw -Dtest='!*IntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false test` (unit saja). Suite penuh mengubah data demo, lihat [§9.5](#95-testing).
- **Reset data demo:** `docker compose down -v && docker compose up -d`, lalu jalankan backend lagi. Login biometrik di HP perlu didaftarkan ulang setelahnya.

---

## Daftar Isi

1. [Ringkasan Sistem & Tech Stack](#1-ringkasan-sistem--tech-stack)
2. [High-Level Architecture](#2-high-level-architecture)
3. [Konvensi API & Error Model](#3-konvensi-api--error-model)
4. [Security](#4-security)
5. [Modul & Fungsinya](#5-modul--fungsinya)
6. [Flow Bisnis Utama](#6-flow-bisnis-utama)
7. [Data Model & Relasi (ERD)](#7-data-model--relasi-erd)
8. [AI / NLU Assistant](#8-ai--nlu-assistant)
9. [Konfigurasi, Deployment, Data Demo & Testing](#9-konfigurasi-deployment-data-demo--testing)
10. [Catatan, Gap & Known Limitations](#10-catatan-gap--known-limitations)

---

## 1. Ringkasan Sistem & Tech Stack

NARA adalah backend REST API untuk asisten keuangan *Sahabat Wondr* (BNI). Fitur utamanya:

- **Auth**: login PIN dan biometric, session berbasis JWT dengan refresh rotation.
- **Rekening & e-wallet**: daftar rekening, e-wallet, promo, dan katalog growth.
- **Transfer**: inquiry, lalu draft sekali-pakai, lalu execute atomik dengan PIN.
- **Riwayat transaksi** (mutasi) dan **insights / recap** pengeluaran.
- **AI Assistant** (chat & voice) berbahasa Indonesia. Bisa membuat draft transfer, top-up e-wallet, cek mutasi, mendeteksi anomali pengeluaran, dan cek progress quest.
- **Gamification**: RPG profile, quest, badge, dan voucher.
- **Privacy** (consent UU-PDP) dan **Wrapped** (rekap bulanan ala "wrapped").
- **Admin back-office**: analytics, audit, manajemen user, dan master data.

| Layer | Teknologi |
|---|---|
| Runtime | **Java 25 LTS**, Maven Wrapper (`./mvnw`) |
| Framework | **Spring Boot 4.2.0** (webmvc, security, data-jpa, jdbc, validation, actuator, restclient) |
| Database | **Oracle Database 23ai Free** (`ojdbc17`), migrasi **Flyway** (`flyway-database-oracle`) |
| Auth | **jjwt 0.13.0** (HMAC JWT), BCrypt (cost 10) |
| Rate limit | **Bucket4j 8.23.0** (in-memory) |
| API Docs | **springdoc-openapi 3.2.1** (Swagger UI) |
| AI lokal | **ONNX Runtime 1.20.0** + **DJL HuggingFace tokenizers 0.31.1** (IndoBERT INT8) |
| AI cloud (opsional) | OpenAI-compatible (default **Sumopod**), Google **Gemini** |
| JSON | **Jackson 3** (`tools.jackson.databind`) |
| Lainnya | Lombok, mapper manual (tanpa MapStruct) |

Entry point: `src/main/java/id/bni/nara/NaraBackendApplication.java` (`@SpringBootApplication` + `@ConfigurationPropertiesScan`).

---

## 2. High-Level Architecture

### 2.1 Diagram Konteks

```mermaid
flowchart LR
    subgraph Client
        FE["Mobile / Web FE<br/>(wondr app, admin console)"]
    end

    subgraph Backend["nara-services (Spring Boot 4.2)"]
        direction TB
        F1["PiiRedactionLoggingFilter"] --> F2["JwtAuthenticationFilter"] --> F3["RateLimitFilter (Bucket4j)"]
        F3 --> C["Controllers<br/>/api/v1/**"]
        C --> S["Services<br/>(business logic, @Transactional)"]
        S --> R["Repositories<br/>Spring Data JPA + JdbcTemplate"]
        S --> AI["AI layer<br/>Tier0 parser + AiProviderRouter"]
        GEH["GlobalExceptionHandler<br/>ApiResponse envelope"]
    end

    subgraph DB["Oracle 23ai Free (FREEPDB1)"]
        T["27 tabel"]
        V["3 view<br/>v_all_transactions, v_*_draft_state"]
        TR["3 trigger append-only"]
    end

    subgraph AIP["AI Providers"]
        ONNX["ONNX lokal<br/>models/nara-intent-onnx"]
        OAI["OpenAI-compatible<br/>(Sumopod) chat + Whisper STT"]
        GEM["Gemini<br/>generateContent"]
    end

    subgraph Offline["Offline / CI"]
        NLP["nlp-training/ (Python, uv)"] --> REL["GitHub Release<br/>model.quant.onnx"]
        REL --> FETCH["scripts/fetch-model.sh<br/>(cek sha256)"]
    end

    FE -- "HTTPS JSON / multipart<br/>Bearer JWT" --> F1
    R --> T & V
    AI --> ONNX
    AI -. "opsional / fallback" .-> OAI
    AI -. "opsional / fallback" .-> GEM
    FETCH --> ONNX
```

### 2.2 Layering per Modul

Setiap modul di `id.bni.nara.module.<nama>` mengikuti pola berikut:

```
module/<nama>/
├── controller/        # REST endpoint, validasi @Valid, ambil @AuthenticationPrincipal AuthPrincipal
├── service/           # logika bisnis, @Transactional, lock, idempotency, cross-module call
├── repository/        # Spring Data JPA (+ projection/), sebagian native SQL / JdbcTemplate
├── mapper/            # mapper manual entity -> DTO
└── model/
    ├── constants/     # enum (*Enum): policy, status, error detail, katalog
    ├── dto/request|response|internal
    └── entity/        # JPA entity -> tabel Oracle
```

Pengecualian:
- `assistant/` memiliki `ai/` (provider dan router AI) dan `parser/` (`Tier0IndonesianParser`, `RecipientSlotResolver`). Modul ini tidak punya entity sendiri dan mengakses DB lewat JdbcTemplate.
- `admin/` memiliki `support/AdminSupport` (static helper).
- `compat/` hanya berisi controller stub.

### 2.3 Package Map

| Package | Fungsi |
|---|---|
| `common/api` | `ApiResponse`, `ErrorResponse`, `Pagination` (envelope standar) |
| `common/config` | `SecurityConfig`, `SecurityProperties`, `FeeProperties`, `AiProviderProperties`, `RestClientConfig`, `OpenApiConfig`, `RateLimitFilter`, `PiiRedactionLoggingFilter` |
| `common/constants` | `ErrorCodeEnum`, `CurrencyCodeEnum` (IDR) |
| `common/exception` | `GlobalExceptionHandler`, `ErrorResponseFactory`, `error/BusinessException` |
| `common/security` | `JwtService`, `JwtAuthenticationFilter`, `AuthPrincipal(userId, email, role, sessionId)` |
| `common/util` | `AccountMaskingUtil`, `CategoryMetaCatalog`, `CryptoHashUtil`, `FuzzyMatchUtil`, `IdrFormatter`, `IndonesianNumberParser`, `WibTimeUtil` |
| `module/auth` | Login PIN/biometric, refresh, logout, verifikasi PIN, security event |
| `module/accounts` | Rekening, e-wallet summary, promo, growth overview |
| `module/transfers` | Bank, recipient, inquiry, execute transfer |
| `module/transactions` | Riwayat transaksi (ledger) + filter |
| `module/insights` | Highlight, recap pengeluaran/pemasukan, recap settings |
| `module/assistant` | Chat/voice NLU, draft transfer/top-up via chat, execute top-up |
| `module/gamification` | RPG profile, quest, badge, voucher, quest sync |
| `module/privacy` | Consent UU-PDP, clear AI memory |
| `module/wrapped` | Rekap bulanan "wondr Wrapped" |
| `module/admin` | Back-office: analytics, audit, user, master data, quest publish |
| `module/compat` | Stub fitur prototype di luar MVP |

**Util penting**

| Util | Fungsi |
|---|---|
| `AccountMaskingUtil` | Masking nomor rekening, ambil last-4, inisial nama, masking nama lengkap |
| `CryptoHashUtil` | `sha256Hex`, `randomTokenHex`, `newUuid`, `generateTransactionRefId` |
| `FuzzyMatchUtil` | Levenshtein / OSA distance, `closestUnique` (untuk typo NLU) |
| `IndonesianNumberParser` | Mengubah angka terucap ("dua ratus lima puluh ribu", "gopek", "cepek", "gocap") menjadi rupiah |
| `WibTimeUtil` | Waktu dan format Asia/Jakarta |
| `CategoryMetaCatalog` | Label, ikon, dan warna per `category_code` |

### 2.4 Dependensi Antar Modul

```mermaid
flowchart LR
    transfers --> auth_pin["auth: PinVerificationService"]
    transfers --> accounts_repo["accounts: AccountRepository (lock + debit)"]
    transfers --> ledger["transactions: AccountLedgerEntryRepository"]
    transfers --> qsync["gamification: QuestSyncService"]
    transfers --> auth_user["auth: AppUserRepository (proxy lookup)"]

    assistant --> transfers_svc["transfers: createTransferDraft / isHomeBank / resolveMethodFee"]
    assistant --> qsync
    assistant --> gami["gamification: GamificationService"]
    assistant --> privacy_svc["privacy: PrivacyService.isAnomalyAllowed"]
    assistant --> auth_pin
    assistant --> fee["EwalletTopupPolicyValidator: EWALLET_PROVIDERS.admin_fee<br/>fallback FeeProperties (NARA_EWALLET_ADMIN_FEE)"]

    wrapped --> privacy_svc
    wrapped --> gami

    privacy --> sec["auth: SecurityEventService"]
    admin --> sec
    admin --> repos["repos auth/transfers/accounts/gamification"]

    insights --> view[("v_all_transactions")]
    wrapped --> view
    admin --> view
    assistant --> view
```

Prinsip yang dipakai:
- Modul berbagi logika lewat **service publik** (`PinVerificationService`, `SecurityEventService`, `QuestSyncService`, `TransfersService.createTransferDraft`).
- Untuk akses data, modul memakai **repository modul lain**.
- Sisi baca (read side: insights, wrapped, admin, assistant) memakai **satu sumber**, yaitu view `v_all_transactions`.

---

## 3. Konvensi API & Error Model

### 3.1 Base URL & Endpoint Infrastruktur

| URL | Fungsi |
|---|---|
| `http://localhost:8080/api/v1` | Base API |
| `/swagger-ui.html` | Swagger UI |
| `/v3/api-docs` | OpenAPI JSON |
| `/actuator/health` | Healthcheck |

### 3.2 Envelope Response

Semua response dibungkus `ApiResponse` (`@JsonInclude(NON_NULL)`):

```json
{
  "success": true,
  "data": { },
  "error": null,
  "pagination": { "page": 0, "size": 20, "totalElements": 42, "totalPages": 3, "hasNext": true, "hasPrevious": false },
  "timestamp": "2026-12-10T10:00:00+07:00",
  "traceId": "a1b2c3d4e5f60718"
}
```

Bentuk `error` (`ErrorResponse`):

```json
{
  "errorCode": "NARA-4003",
  "message": "PIN salah",
  "path": "/api/v1/transfers/execute",
  "timestamp": "...",
  "traceId": "16-hex",
  "validationErrors": [{ "field": "pin", "message": "...", "rejectedValue": null }],
  "details": { "remainingAttempts": 2 }
}
```

> `rejectedValue` **tidak pernah** di-echo untuk field sensitif: `pin`, `password`, `refreshToken`, `biometricToken`, `authorization`.

### 3.3 `ErrorCodeEnum`

| Code | Nama | HTTP |
|---|---|---|
| NARA-4000 | VALIDATION_ERROR | 400 |
| NARA-4001 | UNAUTHORIZED | 401 |
| NARA-4002 | TOKEN_EXPIRED | 401 |
| NARA-4003 | INVALID_PIN | 401 |
| NARA-4004 | FORBIDDEN | 403 |
| NARA-4005 | RECIPIENT_NOT_FOUND | 404 |
| NARA-4006 | DUPLICATE_TRANSACTION | 409 |
| NARA-4007 | INSUFFICIENT_BALANCE | 422 |
| NARA-4008 | PIN_LOCKED | 423 |
| NARA-4009 | RATE_LIMITED | 429 |
| NARA-4010 | INVALID_CREDENTIALS | 401 |
| NARA-4011 | ACCOUNT_INACTIVE | 403 |
| NARA-4012 | INVALID_BIOMETRIC_TOKEN | 401 |
| NARA-4013 | BIOMETRIC_DEVICE_NOT_ENROLLED | 401 |
| NARA-4014 | USER_NOT_FOUND | 401 |
| NARA-4015 | CREDENTIAL_NOT_FOUND | 401 |
| NARA-4016 | INVALID_REFRESH_TOKEN | 401 |
| NARA-4017 | SESSION_INVALID | 401 |
| NARA-4018 | REFRESH_TOKEN_EXPIRED | 401 |
| NARA-4019 | RESOURCE_NOT_FOUND | 404 |
| NARA-4020 | METHOD_NOT_ALLOWED | 405 |
| NARA-4021 | INVALID_REQUEST_FORMAT | 400 |
| NARA-4022 | INVALID_DATE_FORMAT | 400 |
| NARA-4023 | MAX_UPLOAD_SIZE_EXCEEDED | 400 |
| NARA-4024 | DUPLICATE_CODE | 409 |
| NARA-5000 | UNKNOWN_ERROR | 500 |
| NARA-5001 | FEATURE_MAINTENANCE | 503 |

Beberapa modul punya enum **detail error** sendiri yang dimasukkan ke `details`, misalnya `TransferErrorEnum` (26 kasus) dan `TransactionErrorEnum`.

### 3.4 Mapping `GlobalExceptionHandler`

| Exception | Code |
|---|---|
| `BusinessException` | sesuai `ErrorCodeEnum` yang dibawa |
| `MethodArgumentNotValidException` / `ConstraintViolationException` | 4000 (+ `validationErrors`) |
| Body tidak terbaca, header/param/part hilang, type mismatch, `IllegalArgumentException` | 4021 |
| `DateTimeParseException` | 4022 |
| `NoResourceFoundException` | 4019 |
| Method tidak didukung | 4020 |
| `MaxUploadSizeExceededException` | 4023 |
| `AccessDeniedException` | 4004 |
| `AuthenticationException` | 4001 |
| `Exception` lain | 5000 (di-log bersama `traceId`) |

### 3.5 Konvensi Lain

- **Zona waktu**: Asia/Jakarta (WIB), dipakai di Hibernate, Jackson, dan `period_ym` di view.
- **Uang**: `NUMBER(18,2)` di DB, `BigDecimal` / `long` di DTO. Mata uang hanya IDR.
- **Boolean DB**: `NUMBER(1)` + `CHECK IN (0,1)`.
- **Prefix ID**:

  | Prefix | Dipakai untuk |
  |---|---|
  | `ses_` | session |
  | `drf_` | transfer draft |
  | `inq_tok_` | inquiry token (raw) |
  | `INQ-` | switch inquiry ref |
  | `txf_` | transfer |
  | `SW-` | switch ref |
  | `rcp_` | recipient |
  | `vch_` | voucher |
  | `bill_inq_` | token draft top-up |

- **Header**:
  - `Authorization: Bearer <jwt>`
  - `Idempotency-Key` (wajib di endpoint execute)
  - `X-Device-Id`, `X-Request-Id`, `X-App-Version`

---

## 4. Security

### 4.1 Mekanisme

- **Stateless JWT (HMAC)** lewat `JwtService`:
  - Claims: `sub` = userId, `email`, `role`, `sid` = sessionId.
  - Access token berlaku **900 detik** (`nara.security.access-exp-seconds`).
  - Jika secret kurang dari 32 byte, key diturunkan via SHA-256.
- **Refresh token**: 32 byte random (hex). Yang disimpan di `AUTH_SESSIONS.refresh_token_hash` hanya **SHA-256**-nya. Masa berlaku session **7 hari** (`refresh-exp-days`).
- **PIN**: BCrypt (cost 10) di `USER_CREDENTIALS.pin_hash`.
- **Biometric**: disimpan `sha256(deviceId + ":" + biometricToken)` di `USER_CREDENTIALS.biometric_token_hash`. Satu binding per user; enroll ulang menimpa binding lama.
- **Pengaturan lain**: CSRF disabled, session policy `STATELESS`, `@EnableMethodSecurity` aktif.

### 4.2 Filter Chain

```mermaid
sequenceDiagram
    autonumber
    participant FE as Client
    participant PII as PiiRedactionLoggingFilter
    participant JWT as JwtAuthenticationFilter
    participant RL as RateLimitFilter
    participant C as Controller
    participant DB as Oracle

    FE->>PII: HTTP request
    PII->>JWT: lanjut (log: METHOD URI -> status, ms, device)
    alt ada Authorization: Bearer
        JWT->>JWT: parse & verifikasi JWT (expired -> 4002, invalid -> 4001)
        JWT->>DB: AUTH_SESSIONS[sid] ada, milik user, revoked_at NULL, belum expired?
        alt session invalid
            JWT-->>FE: 401 NARA-4017
        end
        JWT->>DB: USERS.status = ACTIVE?
        alt tidak aktif
            JWT-->>FE: 403 NARA-4011
        end
        JWT->>JWT: set Authentication(ROLE_<role>, AuthPrincipal)
    end
    JWT->>RL: lanjut
    alt POST ke path ber-limit & bucket habis
        RL-->>FE: 429 NARA-4009 (retryAfterSeconds=60)
    end
    RL->>C: authorize (permitAll / authenticated / hasRole ADMIN)
    C-->>FE: ApiResponse
```

Karena session dicek ke DB pada **setiap request**, logout dan revoke (oleh admin, PIN lock, atau replay detection) langsung mematikan access token yang masih valid.

### 4.3 Matriks Akses

| Akses | Endpoint |
|---|---|
| **Public** | `POST /auth/login`, `POST /auth/biometric`, `POST /auth/refresh`, `GET /promos`, Swagger, `/v3/api-docs/**`, `/actuator/health` |
| **ADMIN** | `/api/v1/admin/**` (URL rule + `@PreAuthorize("hasRole('ADMIN')")` di setiap admin controller) |
| **Authenticated** (CUSTOMER/ADMIN) | Semua endpoint lain |

- Role (`UserRoleEnum`): `CUSTOMER`, `ADMIN`.
- Status user (`UserStatusEnum`): `ACTIVE`, `LOCKED`, `CLOSED`.
- Entry point 401 mengembalikan NARA-4001 dan access-denied handler mengembalikan NARA-4004. Keduanya memakai envelope `ApiResponse` dengan pesan berbahasa Indonesia.

### 4.4 Rate Limit (`RateLimitFilter`)

- Rate limit hanya untuk **POST**.
- Batas per menit: `/auth/login` dan `/auth/biometric` 20, `/transfers/inquiry` 40, `/transfers/execute` dan `/assistant/topup-bill/execute` 15, `/assistant/chat` 30, `/assistant/voice` dan `/assistant/voice/transcribe` 10. Lewat batas → 429 NARA-4009 (`details.retryAfterSeconds = 60`).
- Key bucket = path + subject. Subject adalah userId jika sudah login; jika belum, IP pertama dari `X-Forwarded-For`, atau remote address.
- Disimpan in-memory (`ConcurrentHashMap`), sehingga limit berlaku **per instance**.

| Path | Limit / menit |
|---|---|
| `/auth/login`, `/auth/biometric` | 20 |
| `/transfers/inquiry` | 40 |
| `/transfers/execute`, `/assistant/topup-bill/execute` | 15 |

### 4.5 CORS

- Origin: dari `nara.security.cors-allowed-origins` (default `localhost:8081`, `localhost:5173`, `127.0.0.1:8081`).
- Methods: GET, POST, PUT, PATCH, DELETE, OPTIONS.
- Allowed headers: `Authorization`, `Content-Type`, `X-App-Version`, `X-Device-Id`, `X-Request-Id`, `Idempotency-Key`.
- Exposed header: `X-Request-Id`. Credentials allowed.

### 4.6 Redaksi PII

`PiiRedactionLoggingFilter.redact()` me-mask hal-hal berikut:
- Field JSON sensitif.
- PIN yang ditulis dalam kalimat (misalnya "pin saya 123456").
- Deret angka 10 digit atau lebih (hanya 3 digit terakhir yang disisakan).
- Alamat email.
- Nomor HP berformat spasi/strip, misalnya `+62 812-3456-7890` (hanya 3 digit terakhir yang disisakan).

Fungsi yang sama dipakai untuk menyimpan `ASSISTANT_INTENT_LOGS.message_redacted` (maksimal 480 karakter) dan untuk menyensor pesan **sebelum dikirim ke LLM cloud** bila provider cloud dinyalakan (OpenAI-compatible dan Gemini; nonaktif di konfigurasi default). Audio voice hanya diproses in-memory dan **tidak disimpan**.

### 4.7 Kebijakan PIN (`PinVerificationService`)

- Berjalan dalam transaksi `REQUIRES_NEW` + `noRollbackFor=BusinessException`, sehingga counter gagal **tetap tersimpan** meskipun transaksi pemanggil rollback.
- Row credential di-lock dengan `PESSIMISTIC_WRITE`.
- **3x salah** (`PinPolicyEnum.MAX_FAILED_ATTEMPTS`): PIN di-lock **15 menit** (`LOCKOUT_MINUTES`), **semua session aktif di-revoke**, event `PIN_LOCKED` dicatat, lalu dikembalikan NARA-4008 (`details.lockedUntil`).
- Sebelum batas itu: NARA-4003 dengan `details.remainingAttempts`.
- Unlock dilakukan admin lewat `PATCH /admin/users/{id}/status` (`unlockPin=true`), atau otomatis setelah lock lewat waktunya.

### 4.8 Security Events (`SECURITY_EVENTS`, append-only)

Ditulis oleh `SecurityEventService` (JdbcTemplate, `REQUIRES_NEW`). Kolom `detail_json` berisi CLOB JSON.

| Sumber | Event type |
|---|---|
| auth | `LOGIN_SUCCESS`, `LOGIN_FAILED`, `LOGIN_BIOMETRIC`, `BIOMETRIC_ENROLLED`, `PIN_VERIFIED`, `PIN_FAILED`, `PIN_LOCKED`, `REFRESH_REPLAY_DETECTED`, `LOGOUT` |
| privacy | `PRIVACY_CONSENT_UPDATED`, `AI_MEMORY_CLEARED` |
| admin | `ADMIN_STATUS_UPDATED`, `ADMIN_*_CREATED`, `ADMIN_*_UPDATED`, `ADMIN_QUEST_PUBLISHED` |

---

## 5. Modul & Fungsinya

> Semua path di bawah ini berprefix `/api/v1`. Detail payload: [API_CONTRACT.md](./docs/API_CONTRACT.md).

### 5.1 `auth`: Autentikasi & Session

| Method | Path | Auth | Fungsi |
|---|---|---|---|
| POST | `/auth/login` | Public (20/menit) | Login email + PIN 6 digit + deviceId → `{accessToken, refreshToken, expiresIn, user}` |
| POST | `/auth/biometric` | Public (20/menit) | Login dengan `deviceId` + `biometricToken` |
| POST | `/auth/biometric/enroll` | Bearer | Daftarkan atau ganti binding biometric device |
| POST | `/auth/refresh` | Public | Rotasi refresh token (dengan replay detection) |
| POST | `/auth/logout` | Bearer | Revoke session saat ini |

**Service**

| Service | Fungsi |
|---|---|
| `AuthService` | `login`, `biometricLogin`, `enrollBiometric`, `refresh`, `logout`, `createSessionResponse` |
| `PinVerificationService.verifyPinOrThrow(userId, pin, sessionId, draftId, ip, isLogin)` | Dipakai juga oleh transfers dan assistant |
| `SecurityEventService.recordSecurityEvent(...)` | Dipakai juga oleh privacy dan admin |

**Tabel**: `USERS`, `USER_CREDENTIALS`, `AUTH_SESSIONS`, `SECURITY_EVENTS`.

> Tidak ada endpoint register / ganti PIN. User dibuat lewat seed (lihat §9.4).

### 5.2 `accounts`: Rekening, E-Wallet, Promo, Growth

| Method | Path | Auth | Fungsi |
|---|---|---|---|
| GET | `/accounts` | Bearer | Rekening `ACTIVE` milik user, primary di urutan pertama |
| GET | `/ewallets/summary` | Bearer | E-wallet yang terhubung (`EWALLET_ACCOUNTS`) |
| GET | `/promos?placement=prelogin\|dashboard` | **Public** | Kartu promo dari katalog enum statis (`PromoCatalogEnum`) |
| GET | `/growth/overview` | Bearer | Portofolio "Growth" + katalog produk (enum statis, bukan DB) |

- **Entity**: `Account` (`ACCOUNTS`, `@Version`), `EwalletAccount`, `EwalletProvider`.
- **Repository yang dipakai modul lain**: `AccountRepository.findByIdAndUserIdForUpdate` (PESSIMISTIC_WRITE) dan `findByAccountNumberAndStatus`.
- **Enum**: `AccountStatusEnum` (ACTIVE/FROZEN/CLOSED), `CardThemeEnum` (orange/teal/dark), `PromoPlacementEnum`, `PromoPeriodTypeEnum`, `GrowthProductCatalogEnum`, `GrowthPortfolioCatalogEnum`.

### 5.3 `transfers`: Transfer Dana

| Method | Path | Auth | Fungsi |
|---|---|---|---|
| GET | `/transfers/banks` | Bearer | Bank aktif, home bank (BNI) di urutan pertama |
| GET | `/transfers/recipients?tab=saved\|recent&q=` | Bearer | Daftar recipient tersimpan / terakhir, dengan pencarian |
| POST | `/transfers/recipients` | Bearer (201) | Simpan recipient (kuota **250**) |
| DELETE | `/transfers/recipients/{recipientId}` | Bearer | Soft delete (`deleted_at`) |
| POST | `/transfers/inquiry` | Bearer (40/menit) | Resolve tujuan (ACCOUNT / PROXY), lalu buat **draft sekali-pakai 5 menit** |
| POST | `/transfers/execute` | Bearer (15/menit), header **`Idempotency-Key`** | Execute atomik: PIN, lock rekening, debit, ledger |

**Service**

| Service | Fungsi |
|---|---|
| `TransfersService` | `inquiryTransfer`, `executeTransfer`, `createTransferDraft` (dipakai assistant), `isHomeBank`, `resolveMethodFee` |
| `TransferRecipientService` | `resolveInquiryDestination`, `saveRecipient`, `getRecipients`, `deleteRecipient`, `recordOrUpdateAfterTransfer` |
| `TransferLedgerService` | `recordStatusHistories`, `recordTransferLedgerEntries` |

**Aturan penting**

| Aturan | Detail |
|---|---|
| Method | `INTERNAL` (home bank, fee 0), `BI_FAST` (2.500), `REALTIME_ONLINE` (6.500). Fee diambil dari `TRANSFER_METHODS.fee_amount` |
| Limit per method | `min_amount` ≤ amount ≤ `max_amount` |
| Limit harian | Total transfer SUCCESS hari ini (WIB) per rekening sumber ≤ `ACCOUNTS.daily_transfer_limit` (default 100 jt) |
| Saldo | `amount + fee ≤ effective_balance` |
| Draft | Token raw `inq_tok_…` dikembalikan ke client. DB hanya menyimpan SHA-256. TTL 5 menit. Single-use |
| Idempotency | Unique (`user_id`, `idempotency_key`). Replay dengan amount sama mengembalikan receipt lama. Amount berbeda menghasilkan `IDEMPOTENCY_AMOUNT_MISMATCH` |

**Enum**:
- `TransferPolicyEnum` (MAX_SAVED_RECIPIENTS=250, DRAFT_TTL_MINUTES=5, MAX_ALIAS_LENGTH=25)
- `TransferMethodCodeEnum`
- `TransferStatusEnum` (PROCESSING/SUCCESS/FAILED)
- `TransferDraftStateEnum` (ACTIVE/USED/EXPIRED/CANCELLED)
- `TransferPurposeEnum` (OTHERS/TRANSFER_OF_WEALTH/PURCHASE)
- `TransferErrorEnum`

### 5.4 `transactions`: Riwayat Transaksi

| Method | Path | Auth | Fungsi |
|---|---|---|---|
| GET | `/transactions/history` | Bearer | Riwayat ledger dengan filter dan paginasi ("Bukti Transaksi") |

Query param:

| Param | Nilai |
|---|---|
| `month` | YYYY-MM |
| `sourceIds` | CSV atau `ALL` |
| `periodPreset` | TODAY, LAST_7_DAYS, LAST_30_DAYS, LAST_3_MONTHS, CUSTOM |
| `startDate`, `endDate` | dipakai jika preset CUSTOM |
| `methods` | label atau kode, contoh `Transfer` → INTERNAL/BI_FAST/REALTIME_ONLINE/TRANSFER |
| `statuses` | PENDING/SUCCESS/FAILED |
| `page` | default 0 |
| `size` | default 50, rentang 1–200 |

- Prioritas rentang tanggal: `periodPreset`, lalu `month`, lalu tanpa batas.
- Query JPQL: `AccountLedgerEntry` JOIN `Account` LEFT JOIN `Transfer`.
- `method_code` = COALESCE(method transfer, `EWALLET_TOPUP`, `entry_code`).
- Response juga menyertakan `availableSources` (semua rekening user).

### 5.5 `insights`: Highlight & Recap

| Method | Path | Fungsi |
|---|---|---|
| GET | `/insights/highlight` | Kartu highlight aktif (`InsightHighlightCatalogEnum.ACTIVE` = LIFE_GOALS) + feedback user |
| POST | `/insights/highlight/{id}/feedback` | `{feedback: LIKE\|DISLIKE}`, **disimpan in-memory** |
| GET | `/insights/recap?period=YYYY-MM&accountIds=ALL&type=EXPENSE\|INCOME` | Total pemasukan & pengeluaran + breakdown kategori (%) |
| GET | `/insights/recap/categories/{categoryCode}` | Drill-down transaksi per kategori |
| GET | `/insights/recap/settings` | Setting siklus recap (default jika belum ada row) |
| PUT | `/insights/recap/settings` | `start_day_of_month` (1–28), notifikasi highlight mingguan/bulanan |

- Semua query recap dijalankan lewat `InsightsTransactionRepository` (JdbcTemplate) ke **`v_all_transactions`**.
- `type` INCOME berarti CREDIT; selain itu EXPENSE (DEBIT).

### 5.6 `assistant`: AI Chat & Voice

| Method | Path | Fungsi |
|---|---|---|
| POST | `/assistant/chat` | 30/menit. `{sessionId, message, preferredSourceAccountId?, selectedOptionId?, intentHint?}` → `{intentId, intentType, replyText, payload}`. `message` maks 500 karakter; `sessionId`, `preferredSourceAccountId`, `selectedOptionId` maks 64 karakter (lebih → 400 NARA-4000) |
| POST | `/assistant/voice/transcribe` | 10/menit. multipart `audio`, `sessionId`, `durationSec` → `{transcript, durationSec}` |
| POST | `/assistant/voice` | 10/menit. STT lalu chat → `{transcript, chatResponse}` |
| POST | `/assistant/topup-bill/execute` | Header `Idempotency-Key`; `{intentId, inquiryToken, optionId, sourceAccountId, amount, pin}` |

**`intentType`**: `TRANSFER_INTENT`, `TOPUP_BILL_INTENT`, `TOPUP_BILL_MULTI`, `MUTATION_QUERY`, `SPENDING_ANOMALY`, `QUEST_PROGRESS`, `DISAMBIGUATION`, `NOT_FOUND`, `CLARIFICATION`, `INSUFFICIENT_BALANCE`, `NAVIGATION`, `OUT_OF_SCOPE`, `GENERAL_HELP`.

**Komponen**

| Komponen | Fungsi |
|---|---|
| `AssistantService` | Orkestrator tipis: `chat()` me-resolve intent **di luar transaksi DB**, lalu membuka transaksi pendek untuk draf dan log intent; `transcribeVoice` dan `processVoiceOneStep` (tanpa transaksi DB); `executeTopupBill` |
| `AssistantIntentResolver` | Urutan resolusi: guardrail → edge case → Tier-0/ONNX → konfirmasi saran penerima → revisi draf aktif → slot yang kurang (`TRANSFER_AWAITING_*`, `TOPUP_AWAITING_AMOUNT`) → pencari menu (`AssistantMenuShortcutEnum`) → model fallback (aktif: ONNX lokal; LLM cloud nonaktif). Output model divalidasi dulu (lihat §6.6) |
| `AssistantTransferService` | Draf transfer via chat: 4 pengaman (disambiguasi, tidak ditemukan, saldo kurang, nominal ekstrem) dan revisi draf |
| `AssistantEwalletTopupDraftService` / `AssistantEwalletTopupService` | Draf top-up e-wallet dan eksekusinya (Idempotency-Key, PIN, row lock) |
| `AssistantAnalyticsService` | `MUTATION_QUERY`, `SPENDING_ANOMALY`, `QUEST_PROGRESS` (deterministik via SQL) |
| `AssistantIntentLogService` | Menulis `ASSISTANT_INTENT_LOGS` (pesan diredaksi, maks 480 karakter) |
| `support/AssistantEdgeCaseHandler` | Jawaban template untuk batal, komplain, jadwal, beberapa nominal, sapaan |
| `parser/TransferFollowUpParser` | Balasan ya/tidak, memilih kandidat dari nama, revisi relatif ("tambah 50rb", "setengahnya") |
| `validator/EwalletTopupPolicyValidator` | Provider harus aktif dan nominal di antara `min_topup_amount`–`max_topup_amount`; biaya dari `EWALLET_PROVIDERS.admin_fee` bila > 0, fallback `NARA_EWALLET_ADMIN_FEE` |
| `validator/TransferAmountRiskEvaluator` | Peringatan nominal ekstrem: > 5× median transfer keluar pengguna |
| `ai/PromptGuardrail` | Menolak prompt injection / spam |
| `parser/Tier0IndonesianParser` | Parser rule-based: normalisasi typo, detectAction, slot extraction |
| `parser/RecipientSlotResolver` | Fuzzy match nama recipient (skor minimum 0.72) |
| `ai/NluRoutingPolicy` | Memutuskan KEEP_TIER0 / OVERRIDE_ACTION / REJECT_OUT_OF_SCOPE |
| `ai/AiProviderRouter` | Memilih provider NLU & STT aktif |
| `ai/OnnxLocalNluProvider` | IndoBERT ONNX lokal |
| `ai/OpenAiCompatibleAiProvider` | Chat completions (mis. Sumopod) + STT Whisper (default Groq); pesan diredaksi sebelum dikirim |
| `ai/GeminiNativeAiProvider` | Gemini |
| `ai/DisabledAiProvider` | Provider no-op |
| `TransferFollowUpService` | Konteks percakapan: saran recipient tertunda, revisi draft aktif |

**Tabel**: `ASSISTANT_INTENT_LOGS`, `TRANSFER_DRAFTS` (via transfers), `EWALLET_TOPUP_DRAFTS`, `EWALLET_TOPUPS`, `EWALLET_ACCOUNTS`, `ACCOUNTS`, `ACCOUNT_LEDGER_ENTRIES`, `CATEGORY_MONTHLY_BASELINES`, dan view `v_all_transactions` / `v_*_draft_state`.

Detail pipeline: §6.6 dan §8.

### 5.7 `gamification`: RPG, Quest, Badge, Voucher

| Method | Path | Fungsi |
|---|---|---|
| GET | `/assistant/rewards` | RPG profile + quests + badges + vouchers |
| POST | `/assistant/quests/{questId}/accept` | OFFERED → ACTIVE |
| POST | `/assistant/quests/{questId}/claim` | Klaim reward (anti double-claim) |
| POST | `/assistant/vouchers/{voucherId}/redeem` | Voucher AVAILABLE → USED |
| PUT | `/assistant/profile/badges` | Pin maksimal 3 badge yang sudah unlocked |

**Service**

| Service | Fungsi |
|---|---|
| `GamificationService` | `getRewardsWallet`, `loadQuests`, `acceptQuest`, `claimQuestReward`, `redeemVoucher`, `updatePinnedBadges`, `awardHealthyXp` |
| `QuestSyncService.syncQuestProgress(userId, categoryCode, amount)` | Dipanggil setelah transfer (`OUTGOING_TRANSFER`) dan top-up (`TOPUP`). Menambah `current_spend` (SPEND_CAP) dan `current_count` (ACTION_COUNT), match pada kategori = X atau `ALL`, hanya untuk quest yang `expires_at`-nya belum lewat |

**Aturan XP**
- Klaim quest: **+150 XP**.
- Badge reward ter-unlock: **+25 XP**.
- Naik level berulang (loop); setiap level `next_level_xp` bertambah 150.
- Transfer **tidak** memberi XP (hanya update progress quest).
- Voucher hasil klaim: scope "Tenant Partner BNI & QRIS", berlaku 30 hari.

**Aturan periode quest** (`GamificationService.claimRejection`, satu sumber untuk klaim dan field `claimable`)
- Quest yang `expires_at`-nya lewat tidak bisa diterima (422) dan tidak menerima progres baru.
- `SPEND_CAP` baru bisa diklaim **setelah** periodenya berakhir. Saat diterima dan saat diklaim, `current_spend` dihitung ulang dari `v_all_transactions` (DEBIT sukses, kategori quest atau semua kecuali `FEE`) sejak quest diterbitkan, dan nilainya tidak pernah diturunkan. Jadi "terima lalu langsung klaim di Rp0" dan "terima di hari terakhir" tidak lagi memberi hadiah.
- `ACTION_COUNT` bisa diklaim begitu target tercapai, termasuk setelah periode lewat (progres berhenti dihitung saat periode lewat).
- `status = EXPIRED` dan `claimable` dihitung saat dibaca (tidak disimpan; CHECK DB tetap 4 status, tanpa migrasi).
- Voucher yang lewat `expires_at` tidak bisa di-redeem (422) dan tampil `EXPIRED`.

### 5.8 `privacy`: Consent UU-PDP

| Method | Path | Fungsi |
|---|---|---|
| GET | `/assistant/privacy` | Flag consent + 10 audit event privacy terakhir |
| PUT | `/assistant/privacy` | Update `allow_anomaly_analysis`, `allow_wrapped_analytics`, `allow_quest_personalization` |
| POST | `/assistant/privacy/clear-memory` | Set `memory_cleared_at` + audit `AI_MEMORY_CLEARED` |

- `isAnomalyAllowed` / `isWrappedAllowed` / `isQuestAllowed`: user **tanpa row consent dianggap setuju**.
- Pemakai:

  | Pemakai | Flag |
  |---|---|
  | Assistant (anomali) | `isAnomalyAllowed` |
  | Wrapped | `isWrappedAllowed` |
  | Admin quest publish | membaca `allow_quest_personalization` langsung |

### 5.9 `wrapped`: Rekap Bulanan

| Method | Path | Fungsi |
|---|---|---|
| GET | `/assistant/wrapped?period=YYYY-MM` | 6 slide deterministik: hari aktif, jumlah transaksi, jam puncak, kategori teratas, merchant teratas, partner transfer teratas, ringkasan RPG + tagline personality |

- Cek `isWrappedAllowed` hanya jika `NARA_WRAPPED_CONSENT_GATE=true`; jika tidak diizinkan: FORBIDDEN. Default `false` (AI Privacy Vault sedang disembunyikan di aplikasi), jadi Wrapped terbuka untuk semua user.
- **Bulan lalu** (sudah tutup): baca cache `WRAPPED_MONTHLY_SNAPSHOTS`. Jika tidak ada atau rusak, compute lalu `insertIfAbsent` (Oracle `MERGE`, best-effort).
- **Bulan berjalan**: selalu di-compute, tidak di-cache.

### 5.10 `admin`: Back-Office (ROLE_ADMIN)

| Controller | Endpoint | Fungsi |
|---|---|---|
| `AdminController` | GET `/admin/analytics/overview?period=TODAY\|LAST_7_DAYS\|LAST_30_DAYS` | KPI user, transaksi, volume |
| | GET `/admin/ai/routing-metrics?period=` | Distribusi `routing_tier` dari `ASSISTANT_INTENT_LOGS`; "savings %" = porsi TIER_0 |
| | GET `/admin/audit/security-events?eventType&userId&limit&from&to&page&size` | Audit log (limit mode atau paged, maks 200) |
| | PATCH `/admin/users/{userId}/status` | Ubah status dan/atau `unlockPin` |
| `AdminUserController` | GET `/admin/users?q&status&role&page&size` | Daftar user (status termasuk `PIN_LOCKED`; size default 20, maks 100) |
| | GET `/admin/users/status-counts` | Jumlah user per status |
| `AdminBankController` | GET/POST `/admin/banks`, PUT `/admin/banks/{bankCode}` | Master bank |
| | GET `/admin/transfer-methods`, PUT `/admin/transfer-methods/{methodCode}` | Fee & limit metode transfer |
| `AdminEwalletProviderController` | GET/POST `/admin/ewallet-providers`, PUT `/{providerCode}` | Master provider e-wallet (alias dipakai NLU) |
| `AdminBadgeController` | GET `/admin/badges?tier&includeInactive`, POST, PUT `/{badgeCode}` | Master badge |
| `AdminQuestController` | GET/POST `/admin/quests`, PUT `/{questId}`, POST `/{questId}/publish` | Template quest + publish ke nasabah |

**Aturan bisnis admin**

`updateUserStatus`
- Admin tidak bisa mengubah dirinya sendiri, dan tidak bisa mengubah user ber-role ADMIN.
- `unlockPin=true` me-reset `pin_failed_count` dan `pin_locked_until`.
- Jika status akhir bukan ACTIVE, semua session user di-revoke.
- Perubahan diaudit sebagai `ADMIN_STATUS_UPDATED` beserta diff-nya.

Bank
- Kode duplikat: 409 `NARA-4024`.
- Home bank tidak bisa dinonaktifkan.
- Bank baru selalu `is_home_bank=0`.

Transfer method dan e-wallet provider
- Wajib `min < max`.

Alias e-wallet
- Di-lowercase dan di-dedup.
- Maksimal 400 karakter.
- Harus unik antar provider karena dipakai NLU.

Badge
- Update badge juga menyinkronkan field display yang didenormalisasi di `USER_BADGES` (`syncDisplayFields`).

Quest template
- Kode berpola `QST_…`.
- SPEND_CAP: wajib `targetLimit` Rp1.000–100.000.000 dan tanpa `targetCount`.
- ACTION_COUNT: wajib `targetCount` 1–100 dan tanpa `targetLimit`.

Publish
- Menjalankan `INSERT…SELECT` yang membuat `USER_QUESTS` berstatus OFFERED untuk setiap CUSTOMER ACTIVE yang `allow_quest_personalization=1` dan belum pernah menerima template tersebut (unique index template+user).
- Response: `{publishedCount, skippedOptOutCount, alreadyReceivedCount}`.

Helper `support/AdminSupport`
- `flag`/`isOn` (boolean ↔ NUMBER(1)), `money`, `iso`, `pagination`.
- Error standar: `notFound`, `duplicate`, `invalid`.
- Audit: `putChange` (diff), `auditDetail`.

### 5.11 `compat`: Stub Prototype

| Method | Path | Perilaku |
|---|---|---|
| GET | `/assistant/recurring` | `[]` |
| POST | `/assistant/recurring` | 503 NARA-5001 |
| POST | `/assistant/split-bill` | 503 NARA-5001 |
| POST | `/assistant/split-bill/scan-receipt` | 503 NARA-5001 |
| POST | `/qris/pay` | 503 NARA-5001 |

Tujuannya agar FE prototype tidak crash untuk fitur di luar MVP. Endpoint POST ditandai `deprecated` di OpenAPI.

---

## 6. Flow Bisnis Utama

### 6.1 Login PIN

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant API as AuthController
    participant AS as AuthService
    participant PV as PinVerificationService (REQUIRES_NEW)
    participant DB as Oracle

    U->>API: POST /auth/login {email, pin, deviceId}
    API->>AS: login()
    AS->>DB: USERS by email (ignore case)
    alt tidak ada / status != ACTIVE
        AS-->>U: 401 NARA-4010
    end
    AS->>PV: verifyPinOrThrow(isLogin=true)
    PV->>DB: SELECT USER_CREDENTIALS FOR UPDATE
    alt pin_locked_until > now
        PV-->>U: 423 NARA-4008 {lockedUntil}
    end
    PV->>PV: BCrypt.matches(pin, pin_hash)
    alt PIN salah
        PV->>DB: pin_failed_count++
        alt failed >= 3
            PV->>DB: pin_locked_until = now+15m, revoke semua AUTH_SESSIONS
            PV->>DB: SECURITY_EVENTS PIN_LOCKED
            PV-->>U: 423 NARA-4008
        else
            PV->>DB: SECURITY_EVENTS LOGIN_FAILED
            PV-->>U: 401 NARA-4003 {remainingAttempts}
        end
    end
    PV->>DB: reset counter, SECURITY_EVENTS LOGIN_SUCCESS
    AS->>DB: INSERT AUTH_SESSIONS(ses_…, device, sha256(refresh), expires=+7d)
    AS-->>U: {accessToken(JWT sid), refreshToken, expiresIn=900, user}
```

### 6.2 Biometric Enroll & Login

1. **Enroll** (`POST /auth/biometric/enroll`, perlu Bearer): lock credential, lalu `biometric_token_hash = sha256(deviceId:token)`, lalu event `BIOMETRIC_ENROLLED`.
2. **Login** (`POST /auth/biometric`):
   1. Token `"true"`/`"false"` atau kurang dari 12 karakter: NARA-4012.
   2. Lookup hash `sha256(deviceId:token)`. Tidak ditemukan: NARA-4013.
   3. PIN sedang terkunci: NARA-4008.
   4. User harus ada (4014) dan ACTIVE (4011).
   5. Catat event `LOGIN_BIOMETRIC`, lalu buat session seperti login PIN.

### 6.3 Refresh Token Rotation & Logout

```mermaid
flowchart TD
    A["POST /auth/refresh {refreshToken}"] --> B["hash = sha256(token)<br/>SELECT AUTH_SESSIONS FOR UPDATE"]
    B -->|tidak ada| E1["401 NARA-4016"]
    B --> C{"revoked_at != NULL?"}
    C -->|ya: REPLAY| R["revoke SEMUA session user<br/>event REFRESH_REPLAY_DETECTED"] --> E2["401 NARA-4017"]
    C -->|tidak| D{"expires_at < now?"}
    D -->|ya| E3["401 NARA-4018"]
    D -->|tidak| F{"USERS.status = ACTIVE?"}
    F -->|tidak| E4["403 NARA-4011"]
    F -->|ya| G["revoke session lama<br/>buat session baru (deviceId sama)"] --> H["{accessToken, refreshToken} baru"]
```

**Logout**: revoke session `sid` dari JWT (jika milik user), lalu catat event `LOGOUT`. Karena filter mengecek session ke DB, access token langsung tidak berlaku.

### 6.4 Transfer Manual: Inquiry

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant TS as TransfersService
    participant RS as TransferRecipientService
    participant DB as Oracle

    U->>TS: POST /transfers/inquiry {type, bankCode, accountNumber|proxy, amount?, methodCode?, sourceAccountId?}
    TS->>RS: resolveInquiryDestination()
    alt type = PROXY (email)
        RS->>DB: USERS by email (ACTIVE) -> rekening ACTIVE pertama di home bank (nama di-mask)
        RS->>DB: atau RECIPIENTS.findProxyMatches -> else PROXY_NOT_FOUND
    else type = ACCOUNT
        RS->>DB: recipient existing / pemilik rekening internal / fallback "NASABAH <BANK> <last4>"
        Note over RS: account "0000000000" = simulasi tidak ditemukan
    end
    TS->>DB: BANKS aktif? (DESTINATION_BANK_NOT_FOUND)
    TS->>TS: method default: INTERNAL (home bank) / BI_FAST (bank lain)<br/>INTERNAL ke bank lain -> dipaksa BI_FAST
    TS->>DB: fee = TRANSFER_METHODS.fee_amount
    TS->>DB: INSERT TRANSFER_DRAFTS(drf_…, token_hash=sha256(inq_tok_…), INQ-…, expires=+5m)
    TS-->>U: {inquiryToken (raw), expiresAt, recipient, availableMethods (+fee), purposes}
```

### 6.5 Transfer Manual: Execute (atomik, satu `@Transactional`)

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant TS as TransfersService
    participant PV as PinVerificationService
    participant LS as TransferLedgerService
    participant QS as QuestSyncService
    participant DB as Oracle

    U->>TS: POST /transfers/execute (Idempotency-Key) {inquiryToken, amount, sourceAccountId, methodCode, pin, note}
    TS->>TS: Idempotency-Key wajib (IDEMPOTENCY_KEY_REQUIRED)
    TS->>DB: TRANSFERS by (user, idempotency_key)
    alt sudah ada
        TS-->>U: receipt lama (amount beda -> IDEMPOTENCY_AMOUNT_MISMATCH)
    end
    TS->>DB: v_transfer_draft_state by sha256(token)
    Note over TS: cek owner, state ACTIVE (USED/EXPIRED ditolak), amount & source cocok dengan draft
    TS->>DB: TRANSFER_METHODS aktif, min <= amount <= max
    TS->>PV: verifyPinOrThrow(sessionId, draftId)
    TS->>DB: SELECT ACCOUNTS FOR UPDATE (owner & ACTIVE)
    TS->>DB: SUM transfer SUCCESS hari ini <= daily_transfer_limit
    TS->>TS: amount + fee <= effective_balance (else 422 NARA-4007)
    TS->>DB: UPDATE ACCOUNTS effective_balance -= amount + fee
    TS->>DB: INSERT TRANSFERS(txf_…, refId, status SUCCESS, SW-refId, pin_verified_at)
    Note over DB: unique (user,idempotency_key) & draft_id -> DUPLICATE_TRANSFER
    TS->>LS: status history null->PROCESSING->SUCCESS (TRANSFER_ENGINE)
    TS->>LS: ledger DEBIT TRANSFER/OUTGOING_TRANSFER (+ DEBIT FEE jika fee>0)
    TS->>DB: RECIPIENTS: update last_transferred_at / buat "recent" (is_saved=0)
    TS->>QS: syncQuestProgress(user, OUTGOING_TRANSFER, amount)
    TS-->>U: receipt {refId, amount, adminFee, totalAmount, remainingBalance, maskedSource, isSavedRecipient}
```

**State draft** (dihitung oleh view `v_transfer_draft_state`):

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: inquiry / chat membuat draft
    ACTIVE --> USED: TRANSFERS.draft_id terisi (execute sukses)
    ACTIVE --> CANCELLED: cancelled_at diisi (draft baru di sesi chat yang sama)
    ACTIVE --> EXPIRED: expires_at < SYSTIMESTAMP (5 menit)
    USED --> [*]
    CANCELLED --> [*]
    EXPIRED --> [*]
```

**State transfer** (dicatat di `TRANSFER_STATUS_HISTORY`, append-only): `null → PROCESSING → SUCCESS`. Enum juga punya `FAILED` (wajib `reason_code`), tetapi engine saat ini langsung menulis SUCCESS.

### 6.6 Pipeline Chat Assistant

```mermaid
flowchart TD
    M["POST /assistant/chat {sessionId, message ≤ 500}"] --> G{"PromptGuardrail<br/>blank / spam / injection?"}
    G -->|ya| OOS["OUT_OF_SCOPE<br/>(TIER_0_GATEWAY, guardrail-pre-v1)"]
    G -->|tidak| EDGE{"Edge case?<br/>batal / komplain / jadwal / multi-nominal / sapaan"}
    EDGE -->|ya| EGH["jawaban template<br/>(GENERAL_HELP / CLARIFICATION)"]
    EDGE -->|tidak| T0["Tier-0 Indonesian Parser<br/>normalizeTypos → detectAction → slots"]
    T0 --> HIT{"Tier-0 menemukan intent?"}
    HIT -->|ya| ONNX["ONNX analysis (sekali)<br/>NluRoutingPolicy.decide"]
    ONNX --> MODE{"routing-mode"}
    MODE -->|OFF / SHADOW| KEEP["pakai hasil Tier-0<br/>(SHADOW: log disagreement)"]
    MODE -->|ENFORCE| DEC{"keputusan"}
    DEC -->|KEEP_TIER0| KEEP
    DEC -->|OVERRIDE_ACTION| OV["ganti action, re-slot<br/>TIER_1_SLM onnx-bert-v1"]
    DEC -->|REJECT_OUT_OF_SCOPE| OOS
    HIT -->|UNKNOWN / follow-up| CTX{"Pending RECIPIENT_SUGGESTION<br/>< 5 menit di sesi ini?"}
    CTX -->|ya| PICK["classifyReply YA/TIDAK<br/>pickCandidate / selectedOptionId"]
    CTX -->|tidak| DRAFT{"Draft aktif di sesi?<br/>(v_transfer_draft_state)"}
    DRAFT -->|ya| REV["Revisi draft: amount / recipient / rekening sumber"]
    DRAFT -->|tidak| SLOT{"Slot yang kurang?<br/>(TRANSFER_AWAITING_* / TOPUP_AWAITING_AMOUNT < 5 menit)"}
    SLOT -->|ya| SLOTR["lanjutkan transfer / top-up dengan<br/>penerima, e-wallet, atau nominal yang diingat"]
    SLOT -->|tidak| MENU{"Kata kunci menu app?<br/>(AssistantMenuShortcutEnum)"}
    MENU -->|ya| NAV["NAVIGATION → tombol buka layar<br/>(maks. 3, TIER_0_GATEWAY)"]
    MENU -->|tidak| FB{"Model fallback: activeLlmProvider<br/>(aktif: ONNX lokal, LLM cloud nonaktif)"}
    FB -->|"lolos gerbang p1 ≥ 0.60, margin ≥ 0.20"| MAP["validasi output model (periode, kategori, nominal)<br/>mapLlmAction + isi slot, TIER_1_SLM onnx-bert-v1"]
    FB -->|"kelas OOS / ragu"| OOS
    FB -->|"1 kata / model tidak termuat"| HELP["GENERAL_HELP"]
    KEEP & OV & PICK & REV & SLOTR & MAP --> DISP{"Dispatch action"}
    DISP --> TR["TRANSFER → draft transfer"]
    DISP --> TU["TOPUP_EWALLET → draft top-up"]
    DISP --> MQ["MUTATION_QUERY → v_all_transactions"]
    DISP --> SA["SPENDING_ANOMALY → baseline + quest"]
    DISP --> QP["QUEST_PROGRESS → rewards wallet"]
    DISP --> GH["SPLIT_BILL / RECURRING → GENERAL_HELP"]
    TR & TU & MQ & SA & QP & GH & HELP & OOS & EGH & NAV --> LOG["logIntent → ASSISTANT_INTENT_LOGS<br/>(message redacted, tier, model, latency, candidates_json)"]
```

**Pencari menu (`NAVIGATION`).** Bila pesan bukan transfer/top-up/mutasi/anomali/quest dan bukan lanjutan draf, `AssistantMenuShortcutEnum` mencocokkan kata kunci (regex, tanpa LLM, akhiran -ku/-mu/-nya diterima) ke menu yang sudah ada di app: Kartu Kredit, Rekening Saya, Portofolio, Dana Pensiun, Riwayat Transaksi, Rekap Keuangan, Pengaturan Rekap, Scan QRIS, Tambah Penerima, Daftar Penerima, Rewards & Poin, wondr Wrapped, Profil Sahabat. Balasan berisi maks. 3 tombol (`payload.kind = NAVIGATION`, `shortcuts[{id,label}]`); app memetakan `id` ke layar dan tidak pernah pindah layar otomatis. Menu "Segera hadir" (TapCash, Bayar & Beli, Virtual Account, Transfer Luar Negeri, Lifestyle) dijawab jujur "belum tersedia" tanpa tombol. Read-only: saldo tidak ditampilkan di chat. Dicatat sebagai `detected_action = NAVIGATE`, `outcome_code = NAVIGATION`, `TIER_0_GATEWAY` (tanpa migrasi).

**Routing tier** (`ASSISTANT_INTENT_LOGS.routing_tier`):

| Tier | Arti | Model version | Status konfigurasi aktif |
|---|---|---|---|
| `TIER_0_GATEWAY` | Guardrail, edge case, parser rule-based, konteks sesi, pencari menu (tanpa biaya AI) | `guardrail-pre-v1`, `tier0-regex-v1`, `tier0-edge-v1`, `tier0-context-v1` | Aktif, dijalankan pertama |
| `TIER_1_SLM` | ONNX IndoBERT lokal (fallback pesan `UNKNOWN`; di mode `ask` bertanya balik bila berbeda dengan Tier-0, atau langsung mengoreksi bila keduanya hanya menampilkan data; di mode `enforce` selalu mengoreksi) | `onnx-bert-v1` | Aktif; routing mode `ask` |
| `TIER_2_LLM` | LLM cloud (Sumopod / Gemini) | nama model chat | **Nonaktif** (`NARA_AI_CLOUD_FALLBACK_ENABLED=false`) |

**Konfigurasi aktif (default `.env`):** `NARA_AI_PROVIDER=onnx-local`, `NARA_AI_CLOUD_FALLBACK_ENABLED=false`, `NARA_AI_ONNX_ROUTING_MODE=ask`. Artinya **LLM cloud tidak pernah dipanggil**: model fallback untuk pesan `UNKNOWN` adalah ONNX IndoBERT lokal (`TIER_1_SLM`), dan ONNX pada pesan yang sudah dikenali Tier-0 membuat NARA bertanya balik bila pendapatnya berbeda (perbedaannya dicatat di log `NLU_ROUTING_DISAGREEMENT`). Kode provider LLM (OpenAI-compatible, Gemini) tetap ada dan bisa dinyalakan lewat `.env` (lihat bagian 9). Satu-satunya layanan cloud yang aktif adalah STT untuk voice (Groq Whisper).

**Validasi output model fallback** (`AssistantIntentResolver`): output model (ONNX, atau LLM bila dinyalakan) dianggap tidak tepercaya. `period` yang bukan `YYYY-MM` dibuang (dipakai bulan berjalan), `categoryCode` di luar `CategoryMetaCatalog` dibuang, dan `amount` dibuang bila pesan pengguna tidak mengandung nominal, sehingga angka karangan model tidak masuk draf. Balasan ke pengguna selalu dari template, bukan teks model.

### 6.7 Transfer via Chat

1. **Lookup recipient**: query LIKE di `RECIPIENTS ⋈ BANKS`. Jika 0 hasil, dicoba sekali dengan fuzzy (`RecipientSlotResolver`, skor ≥ 0.72).
2. Hasil fuzzy **tidak langsung dijadikan draft**. Hasilnya dikembalikan sebagai `DISAMBIGUATION` "maksud Anda …?" dan dicatat dengan outcome `RECIPIENT_SUGGESTION` (`candidates_json`).
3. Hasil berdasarkan jumlah match:

   | Kondisi | Response |
   |---|---|
   | 0 match | `NOT_FOUND` |
   | lebih dari 1 match | `DISAMBIGUATION` |
   | recipient/amount kosong | `CLARIFICATION` |

4. `prepareTransferDraftResponse`:
   1. Pilih rekening sumber (preferred, atau primary).
   2. Pilih method (INTERNAL/BI_FAST) dan fee lewat `TransfersService.resolveMethodFee`.
   3. Jika saldo kurang: `INSUFFICIENT_BALANCE` + rekening alternatif.
   4. Jika amount lebih dari **5× median** transfer keluar user: tambahkan warning nominal ekstrem.
   5. `TransfersService.createTransferDraft`, lalu `cancelOtherSessionDrafts` (draft lama di sesi yang sama → CANCELLED).
5. Follow-up seperti "jadi 300rb aja" atau "pakai rekening bisnis" **merevisi draft aktif**. Rekening dicocokkan lewat last-4 atau Jaccard + fuzzy nama produk.
6. FE menampilkan konfirmasi, lalu user memasukkan PIN, lalu **`POST /transfers/execute`** (flow §6.5).

### 6.8 Top-up E-Wallet via Chat

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant AS as AssistantService
    participant PV as PinVerificationService
    participant QS as QuestSyncService
    participant DB as Oracle

    U->>AS: chat "topup gopay 100rb"
    AS->>DB: EWALLET_ACCOUNTS by provider (filter hint "biasa/utama")
    alt >1 akun
        AS-->>U: TOPUP_BILL_MULTI (pilih akun)
    else amount kosong
        AS-->>U: CLARIFICATION
    else saldo kurang
        AS-->>U: INSUFFICIENT_BALANCE
    end
    AS->>AS: EwalletTopupPolicyValidator: provider aktif, min ≤ nominal ≤ max (gagal → 400)
    AS->>DB: INSERT EWALLET_TOPUP_DRAFTS(token_hash=sha256(bill_inq_…), fee=EWALLET_PROVIDERS.admin_fee atau NARA_EWALLET_ADMIN_FEE, +5m)
    AS-->>U: TOPUP_BILL_INTENT {inquiryToken, fee, total}
    U->>AS: POST /assistant/topup-bill/execute (Idempotency-Key) {pin, ...}
    AS->>DB: EWALLET_TOPUPS by (user, key) -> replay receipt
    AS->>DB: v_ewallet_draft_state: owner, ACTIVE, amount, source, option & intent cocok
    AS->>AS: cek ulang kebijakan provider (aktif, min/max)
    AS->>PV: verifyPinOrThrow
    AS->>DB: SELECT ACCOUNTS FOR UPDATE, cek saldo
    AS->>DB: debit ACCOUNTS, credit EWALLET_ACCOUNTS.cached_balance, INSERT EWALLET_TOPUPS
    AS->>DB: ledger EWALLET_TOPUP/TOPUP + EWALLET_FEE/FEE
    AS->>QS: syncQuestProgress(user, TOPUP, amount)
    AS-->>U: receipt
```

### 6.9 Voice

`POST /assistant/voice` (multipart, maks 5 MB/file)
1. `AiProviderRouter.activeSttProvider()` dipilih: Whisper lewat endpoint OpenAI-compatible (default Groq `whisper-large-v3-turbo`), Gemini, atau Disabled.
2. Transkripsi audio (bahasa `id`).
3. Jika transkrip kosong: NARA-4000 `EMPTY_TRANSCRIPT`.
4. Transkrip diteruskan ke `chat(..., "VOICE")`.
5. STT dan model NLU dipanggil **tanpa** transaksi DB terbuka; `chat()` membuka transaksi pendek sendiri untuk draf dan log.

Batas 10 request/menit per pengguna. Jika STT disabled atau belum dikonfigurasi, response-nya 503 NARA-5001 ("ketik perintah di chat"). Rekaman tidak terbaca atau transkrip kosong → 400 NARA-4000.

### 6.10 Mutasi & Anomali Pengeluaran

**`MUTATION_QUERY`**
- Parser mengambil periode: bulan, "hari ini", "kemarin", "minggu ini/lalu", "7/30 hari", "3 bulan".
- Kategori (FOOD_BEVERAGE, TRANSPORT, TOPUP, SHOPPING, HEALTH, OUTGOING_TRANSFER, SALARY) dan keyword ("kopi", "pesawat") juga diambil.
- Query ke `v_all_transactions` per DEBIT/CREDIT, menghasilkan total, jumlah, dan 5 transaksi terakhir.

**`SPENDING_ANOMALY`**
1. Cek `PrivacyService.isAnomalyAllowed`. Jika opt-out: `GENERAL_HELP`.
2. Debit bulan berjalan per kategori dibandingkan dengan baseline: rata-rata debit bulanan kategori itu selama 4 bulan sebelumnya dari `v_all_transactions` (dibagi jumlah bulan yang ada transaksinya). `CATEGORY_MONTHLY_BASELINES.baseline_avg_amount` hanya dipakai untuk kategori yang belum punya riwayat.
3. Kategori yang naik **≥ 20%** ditandai; diambil top 3.
4. Ditambah maksimal 2 quest yang belum diklaim (`GamificationService.loadQuests`) sebagai saran aksi.

### 6.11 Quest Lifecycle

```mermaid
stateDiagram-v2
    [*] --> TEMPLATE: Admin POST /admin/quests (QUEST_TEMPLATES)
    TEMPLATE --> OFFERED: POST /admin/quests/{id}/publish<br/>(CUSTOMER ACTIVE & opt-in)
    OFFERED --> ACTIVE: POST /assistant/quests/{id}/accept
    OFFERED --> EXPIRED_VIEW: expires_at lewat (accept ditolak 422)
    ACTIVE --> ACTIVE: QuestSync (transfer/top-up, sebelum expires_at)<br/>current_spend += amount / current_count++
    ACTIVE --> COMPLETED: ACTION_COUNT target tercapai
    ACTIVE --> CLAIMED: claim SPEND_CAP setelah expires_at<br/>(spend periode dihitung ulang <= target_limit)
    ACTIVE --> EXPIRED_VIEW: lewat expires_at & tidak memenuhi syarat
    COMPLETED --> CLAIMED: POST /assistant/quests/{id}/claim
    EXPIRED_VIEW --> [*]: status EXPIRED di response saja
    CLAIMED --> [*]: +150 XP, unlock badge (+25 XP), voucher vch_… AVAILABLE
```

Voucher: `AVAILABLE → USED` lewat `POST /assistant/vouchers/{id}/redeem` (ditolak bila sudah lewat `expires_at`). Klaim ganda dicegah oleh lock dan unique `USER_VOUCHERS.source_quest_id`.

### 6.12 Wrapped

```mermaid
flowchart LR
    A["GET /assistant/wrapped?period"] --> B{"consent gate aktif<br/>& !isWrappedAllowed?"}
    B -->|ya| F["403 NARA-4004"]
    B -->|tidak| C{"bulan sudah lewat?"}
    C -->|ya| D{"snapshot ada & valid?"}
    D -->|ya| R["return payload_json"]
    D -->|tidak| E["compute dari v_all_transactions<br/>+ GamificationService"] --> S["MERGE insertIfAbsent"] --> R2["return"]
    C -->|"tidak, bulan berjalan"| E2["compute (tanpa cache)"] --> R3["return"]
```

### 6.13 Admin: Ubah Status User / Unlock PIN

1. `PATCH /admin/users/{id}/status {status?, unlockPin?}`.
2. Validasi: bukan diri sendiri dan target bukan ADMIN.
3. Update `USERS.status`. Jika `unlockPin`, reset counter di `USER_CREDENTIALS`.
4. Jika status ≠ ACTIVE: `revokeAllActiveByUserId`, sehingga semua token user langsung mati.
5. Catat audit `ADMIN_STATUS_UPDATED` dengan diff `changes`.

---

## 7. Data Model & Relasi (ERD)

Ringkasan skema:
- **27 tabel, 48 foreign key, 3 view, 3 trigger** (diverifikasi oleh `SchemaMigrationIntegrationTest`).
- PK umumnya `VARCHAR2(36)`. Yang memakai `NUMBER(19) IDENTITY`: `SECURITY_EVENTS`, `TRANSFER_STATUS_HISTORY`, `ACCOUNT_LEDGER_ENTRIES`.
- Hampir semua tabel punya `created_at` / `updated_at` (`TIMESTAMP WITH TIME ZONE`).

### 7.1 Riwayat Migrasi

| File | Isi |
|---|---|
| `V1__schema_tables.sql` | 24 tabel inti + 43 FK |
| `V2__indexes_and_views.sql` | Index (termasuk function-based unique) + 3 view |
| `V3__triggers.sql` | 3 trigger append-only |
| `V4__rename_users_email_column.sql` | `USERS.email_or_identifier` → `email` |
| `V5__add_user_credentials_biometric_index.sql` | Index `biometric_token_hash` |
| `V6__admin_master_tables.sql` | `EWALLET_PROVIDERS`, `BADGE_DEFINITIONS`, `QUEST_TEMPLATES` (+5 FK), `USER_QUESTS.template_id`, `BANKS.created_at`, backfill |
| `db/seed/R__demo_seed.sql` | Seed demo (repeatable, **hanya profile `dev`**) |

### 7.2 ERD: Identity, Security & Privacy

```mermaid
erDiagram
    USERS ||--|| USER_CREDENTIALS : "has"
    USERS ||--o| USER_PRIVACY_CONSENTS : "consents"
    USERS ||--o{ AUTH_SESSIONS : "logs in"
    USERS ||--o{ SECURITY_EVENTS : "audited"
    AUTH_SESSIONS ||--o{ SECURITY_EVENTS : "context"
    TRANSFER_DRAFTS ||--o{ SECURITY_EVENTS : "context"

    USERS {
        string id PK
        string cif_number UK
        string email UK
        string full_name
        string display_name
        number poin_wondr
        string role "CUSTOMER|ADMIN"
        string status "ACTIVE|LOCKED|CLOSED"
    }
    USER_CREDENTIALS {
        string user_id PK,FK
        string pin_hash "BCrypt"
        number pin_failed_count
        timestamp pin_locked_until
        string biometric_token_hash "sha256(device:token)"
    }
    AUTH_SESSIONS {
        string id PK "ses_..."
        string user_id FK
        string device_id
        string refresh_token_hash UK
        timestamp expires_at
        timestamp revoked_at
    }
    USER_PRIVACY_CONSENTS {
        string user_id PK,FK
        number allow_anomaly_analysis
        number allow_wrapped_analytics
        number allow_quest_personalization
        string consent_version "UU-PDP-v1.0"
        timestamp memory_cleared_at
    }
    SECURITY_EVENTS {
        number id PK "identity, append-only"
        string user_id FK
        string session_id FK
        string draft_id FK
        string event_type
        string ip_address
        clob detail_json
    }
```

### 7.3 ERD: Master Data, Accounts, Transfer & Ledger

```mermaid
erDiagram
    USERS ||--o{ ACCOUNTS : "owns"
    USERS ||--o{ RECIPIENTS : "saves"
    USERS ||--o{ EWALLET_ACCOUNTS : "links"
    USERS ||--o{ TRANSFER_DRAFTS : "creates"
    USERS ||--o{ TRANSFERS : "executes"
    USERS ||--o{ EWALLET_TOPUP_DRAFTS : "creates"
    USERS ||--o{ EWALLET_TOPUPS : "executes"

    BANKS ||--o{ RECIPIENTS : "bank_code"
    BANKS ||--o{ TRANSFER_DRAFTS : "dest_bank_code"
    TRANSFER_METHODS ||--o{ TRANSFER_DRAFTS : "method_code"
    TRANSFER_METHODS ||--o{ TRANSFERS : "method_code"
    EWALLET_PROVIDERS ||--o{ EWALLET_ACCOUNTS : "provider_code"

    RECIPIENTS ||--o{ TRANSFER_DRAFTS : "recipient_id"
    ACCOUNTS ||--o{ TRANSFER_DRAFTS : "source"
    ACCOUNTS ||--o{ TRANSFERS : "source"
    ACCOUNTS ||--o{ EWALLET_TOPUP_DRAFTS : "source"
    ACCOUNTS ||--o{ EWALLET_TOPUPS : "source"
    ACCOUNTS ||--o{ ACCOUNT_LEDGER_ENTRIES : "account_id"

    TRANSFER_DRAFTS ||--o| TRANSFERS : "draft_id (unique)"
    TRANSFERS ||--o{ TRANSFER_STATUS_HISTORY : "transfer_id"
    TRANSFERS ||--o{ ACCOUNT_LEDGER_ENTRIES : "transfer_id"

    EWALLET_ACCOUNTS ||--o{ EWALLET_TOPUP_DRAFTS : "ewallet_account_id"
    EWALLET_ACCOUNTS ||--o{ EWALLET_TOPUPS : "ewallet_account_id"
    EWALLET_TOPUP_DRAFTS ||--o| EWALLET_TOPUPS : "draft_id (unique)"
    EWALLET_TOPUPS ||--o{ ACCOUNT_LEDGER_ENTRIES : "ewallet_topup_id"

    BANKS {
        string bank_code PK
        string bank_name
        string short_name
        number is_home_bank "maks 1"
        number supports_bi_fast
        number is_active
    }
    TRANSFER_METHODS {
        string method_code PK "INTERNAL|BI_FAST|REALTIME_ONLINE"
        number fee_amount
        number min_amount
        number max_amount
        number is_active
    }
    EWALLET_PROVIDERS {
        string provider_code PK
        number admin_fee
        number min_topup_amount
        number max_topup_amount
        string aliases_csv
        string brand_color
    }
    ACCOUNTS {
        string id PK
        string user_id FK
        string account_number UK
        string product_name
        string status "ACTIVE|FROZEN|CLOSED"
        number is_primary "maks 1 per user"
        number effective_balance
        number daily_transfer_limit
        number version "optimistic lock"
    }
    RECIPIENTS {
        string id PK "rcp_..."
        string user_id FK
        string bank_code FK
        string account_number
        string account_holder_name
        string alias_name
        number is_saved
        timestamp deleted_at "soft delete"
    }
    EWALLET_ACCOUNTS {
        string id PK
        string user_id FK
        string provider_code FK
        string phone_number
        number is_linked
        number cached_balance
    }
    TRANSFER_DRAFTS {
        string id PK "drf_..."
        string user_id FK
        string intent_id FK
        string recipient_id FK
        string source_account_id FK
        string dest_bank_code FK
        string method_code FK
        string token_hash UK
        number amount
        number fee_amount
        timestamp expires_at
        timestamp cancelled_at
    }
    TRANSFERS {
        string id PK "txf_..."
        string ref_id UK
        string user_id FK
        string draft_id FK,UK
        string idempotency_key "UK(user_id, key)"
        string source_account_id FK
        string method_code FK
        number amount
        number fee_amount
        number total_amount "VIRTUAL"
        string status
        timestamp pin_verified_at
    }
    TRANSFER_STATUS_HISTORY {
        number id PK "append-only"
        string transfer_id FK
        string from_status
        string to_status
        string reason_code
        string changed_by
    }
    EWALLET_TOPUP_DRAFTS {
        string id PK
        string user_id FK
        string intent_id FK
        string ewallet_account_id FK
        string source_account_id FK
        string token_hash UK
        number amount
        number fee_amount
        timestamp expires_at
    }
    EWALLET_TOPUPS {
        string id PK
        string ref_id UK
        string user_id FK
        string draft_id FK,UK
        string ewallet_account_id FK
        string source_account_id FK
        string intent_id FK
        number amount
        number total_amount "VIRTUAL"
        string status
    }
    ACCOUNT_LEDGER_ENTRIES {
        number id PK "append-only"
        string account_id FK
        string transfer_id FK
        string ewallet_topup_id FK
        string entry_type "DEBIT|CREDIT"
        string entry_code
        string category_code
        string merchant_name
        number amount
        number balance_after
        string status "PENDING|SUCCESS|FAILED"
    }
```

### 7.4 ERD: Assistant, Insights & Gamification

```mermaid
erDiagram
    USERS ||--o{ ASSISTANT_INTENT_LOGS : "chats"
    ASSISTANT_INTENT_LOGS ||--o{ ASSISTANT_INTENT_LOGS : "parent_intent_id"
    ASSISTANT_INTENT_LOGS ||--o{ TRANSFER_DRAFTS : "intent_id"
    ASSISTANT_INTENT_LOGS ||--o{ EWALLET_TOPUP_DRAFTS : "intent_id"
    ASSISTANT_INTENT_LOGS ||--o{ EWALLET_TOPUPS : "intent_id"

    USERS ||--o| RECAP_SETTINGS : "configures"
    USERS ||--o{ CATEGORY_MONTHLY_BASELINES : "baseline"
    USERS ||--o{ WRAPPED_MONTHLY_SNAPSHOTS : "snapshot"

    USERS ||--o| RPG_PROFILES : "plays"
    USERS ||--o{ USER_QUESTS : "takes"
    USERS ||--o{ USER_VOUCHERS : "owns"
    USERS ||--o{ USER_BADGES : "earns"
    USERS ||--o{ QUEST_TEMPLATES : "created_by (admin)"
    QUEST_TEMPLATES ||--o{ USER_QUESTS : "template_id"
    BADGE_DEFINITIONS ||--o{ USER_BADGES : "badge_code"
    BADGE_DEFINITIONS ||--o{ QUEST_TEMPLATES : "reward_badge_code"
    USER_QUESTS ||--o| USER_VOUCHERS : "source_quest_id (unique)"

    ASSISTANT_INTENT_LOGS {
        string id PK
        string user_id FK
        string parent_intent_id FK
        string session_id
        string input_channel "TEXT|VOICE"
        string detected_action
        string outcome_code
        number extracted_amount
        clob candidates_json
        string message_redacted
        string nlu_model_version
        string routing_tier "TIER_0|TIER_1|TIER_2"
        number latency_ms
    }
    RECAP_SETTINGS {
        string user_id PK,FK
        number start_day_of_month "1-28"
        number weekly_highlight_notif
        number monthly_highlight_notif
    }
    CATEGORY_MONTHLY_BASELINES {
        string id PK
        string user_id FK
        string category_code "UK(user, category)"
        number baseline_avg_amount
        number window_periods
    }
    WRAPPED_MONTHLY_SNAPSHOTS {
        string id PK
        string user_id FK
        string period_ym "UK(user, period)"
        clob payload_json
    }
    RPG_PROFILES {
        string user_id PK,FK
        number rpg_level
        number xp
        number next_level_xp
        number streak_days
        string financial_class_code
        clob pinned_badge_ids_json
    }
    QUEST_TEMPLATES {
        string id PK
        string code UK "QST_..."
        string quest_type "SPEND_CAP|ACTION_COUNT"
        string category_code
        number target_limit
        number target_count
        string reward_badge_code FK
        number duration_days
        timestamp published_at
        string created_by FK
    }
    USER_QUESTS {
        string id PK
        string user_id FK
        string template_id FK "UK(template, user)"
        string quest_type
        string category_code
        number target_limit
        number current_spend
        number target_count
        number current_count
        string status "OFFERED|ACTIVE|COMPLETED|CLAIMED"
        timestamp expires_at
    }
    USER_VOUCHERS {
        string id PK "vch_..."
        string user_id FK
        string source_quest_id FK,UK
        number discount_amount
        string status "AVAILABLE|USED"
        timestamp expires_at
    }
    BADGE_DEFINITIONS {
        string badge_code PK
        string title
        string tier "BRONZE|SILVER|GOLD"
        string category "HEMAT|DISIPLIN|SOSIAL|GROWTH"
        number default_target
        number xp_bonus
    }
    USER_BADGES {
        string id PK
        string user_id FK
        string badge_code FK "UK(user, badge)"
        number progress_current
        number progress_target
        number is_unlocked
    }
```

### 7.5 Ringkasan Relasi

| Jenis | Relasi |
|---|---|
| **1:1** dengan `USERS` | `USER_CREDENTIALS`, `USER_PRIVACY_CONSENTS`, `RECAP_SETTINGS`, `RPG_PROFILES` (PK = FK `user_id`) |
| **1:N** dari `USERS` | `AUTH_SESSIONS`, `RECIPIENTS`, `EWALLET_ACCOUNTS`, `ACCOUNTS`, `ASSISTANT_INTENT_LOGS`, `TRANSFER_DRAFTS`, `SECURITY_EVENTS`, `TRANSFERS`, `EWALLET_TOPUP_DRAFTS`, `EWALLET_TOPUPS`, `CATEGORY_MONTHLY_BASELINES`, `WRAPPED_MONTHLY_SNAPSHOTS`, `USER_QUESTS`, `USER_VOUCHERS`, `USER_BADGES`, `QUEST_TEMPLATES.created_by` |
| **1:0..1** (unique FK) | `TRANSFER_DRAFTS → TRANSFERS.draft_id`, `EWALLET_TOPUP_DRAFTS → EWALLET_TOPUPS.draft_id`, `USER_QUESTS → USER_VOUCHERS.source_quest_id` |
| **Self-reference** | `ASSISTANT_INTENT_LOGS.parent_intent_id` (revisi draft lewat percakapan) |
| **N:M efektif** | USERS↔BANKS (via `RECIPIENTS`), USERS↔EWALLET_PROVIDERS (via `EWALLET_ACCOUNTS`), USERS↔BADGE_DEFINITIONS (via `USER_BADGES`), USERS↔QUEST_TEMPLATES (via `USER_QUESTS`) |
| **Soft reference (tanpa FK)** | `RPG_PROFILES.pinned_badge_ids_json`, `USER_QUESTS.reward_badge_code` |

### 7.6 Index Penting

| Index | Tujuan |
|---|---|
| `uq_recipients_active` (user, bank, account) WHERE `deleted_at IS NULL` | Recipient unik di antara yang aktif (soft delete aman) |
| `uq_accounts_single_primary` | Maksimal 1 rekening primary per user |
| `uq_banks_single_home` | Maksimal 1 home bank |
| `uq_user_quests_template_user` (template, user) WHERE template not null | Publish quest idempotent |
| `idx_ledger_account_created`, `idx_ledger_account_cat_created` | Query riwayat & recap |
| `idx_transfers_user_created`, `idx_ewallet_topups_user_created` | Riwayat & limit harian |
| `idx_intent_logs_user_sess_created`, `idx_intent_logs_tier_created` | Konteks chat & AI metrics admin |
| `idx_security_events_user_created`, `idx_auth_sessions_user_active` | Audit & validasi session |
| `idx_user_cred_bio_hash` | Lookup login biometric |
| `idx_user_quests_active`, `idx_user_quests_template` | Quest sync & publish |

### 7.7 Views

| View | Fungsi | Dipakai oleh |
|---|---|---|
| `v_all_transactions` | Gabungan `ACCOUNT_LEDGER_ENTRIES ⋈ ACCOUNTS` + LEFT JOIN `TRANSFERS`, `TRANSFER_DRAFTS`, `BANKS`, `EWALLET_TOPUPS`, `EWALLET_ACCOUNTS`. Menghitung `period_ym` (WIB), `method_code`, `counterparty_name`, `counterparty_bank`. **Hanya `status = 'SUCCESS'`** | insights, wrapped, admin overview, assistant (mutasi, anomali, median) |
| `v_transfer_draft_state` | `TRANSFER_DRAFTS` + `executed_transfer_id` + `draft_state` (USED/CANCELLED/EXPIRED/ACTIVE) | transfers execute, assistant (draft aktif) |
| `v_ewallet_draft_state` | Pola yang sama untuk draft top-up | assistant top-up execute |

### 7.8 Triggers (Append-Only)

`trg_security_events_append_only`, `trg_ledger_entries_append_only`, dan `trg_transfer_hist_append_only` berjalan `BEFORE UPDATE OR DELETE` dan memanggil `RAISE_APPLICATION_ERROR(-20001)`. Ketiga tabel itu (audit, ledger, histori status) jadi **immutable**.

> **Catatan**: `docs/ERD_SAHABAT_WONDR_ORACLE (1).drawio` **sudah usang**. File itu masih memuat `TRANSACTIONS`, `TRANSFER_INQUIRIES`, `BILLER_INQUIRIES`, `SAVED_BILLER_OPTIONS`, dan `IDEMPOTENCY_RECORDS`, padahal tabel-tabel itu tidak ada di migrasi. Sebaliknya, banyak tabel baru belum ada di file itu. **Acuan resmi adalah migrasi Flyway dan diagram di dokumen ini.**

---

## 8. AI / NLU Assistant

### 8.1 Tier-0 Indonesian Parser (`Tier0IndonesianParser`)

**1. Normalisasi typo** (`normalizeTypos`)
- Jarak OSA/Damerau ke `TYPO_LEXICON` (~30 keyword intent).
- Token hanya dikoreksi jika:
  - panjangnya ≥ 4 huruf;
  - bukan kata di `nlu/known-words.txt` (18.987 kata vocab IndoBERT; ini mencegah "tabungan" berubah jadi "patungan");
  - tidak berada setelah ke/buat/untuk/kepada (slot recipient);
  - huruf pertamanya sama;
  - hanya ada satu kandidat dalam jarak 1 (atau jarak 2 untuk token ≥ 9 huruf).
- Teks hasil normalisasi **hanya dipakai untuk deteksi intent**. Slot diambil dari teks asli.

**2. `detectAction`** (urutan prioritas)
1. QUEST
2. SPLIT_BILL (patungan ke satu orang bernominal dibaca TRANSFER)
3. RECURRING
4. SPENDING_ANOMALY
5. MUTATION_QUERY
6. TOPUP_EWALLET
7. TRANSFER
8. UNKNOWN

**3. Slot**

| Slot | Cara ekstraksi |
|---|---|
| Amount | Angka terucap lewat `IndonesianNumberParser`, angka + unit (rb/k/jt), atau digit |
| Recipient | Teks setelah ke/buat/untuk |
| Provider e-wallet | Nama provider + hint ("biasa"/"utama") |
| Kriteria mutasi | Periode, kategori, keyword |

### 8.2 Provider & Routing

| Provider | ID / Model | Fungsi |
|---|---|---|
| `OnnxLocalNluProvider` | `onnx-bert-v1` (IndoBERT INT8, max 64 token, temperature scaling) | Klasifikasi 6 label: TRANSFER, TOPUP_EWALLET, MUTATION_QUERY, SPENDING_ANOMALY, QUEST_PROGRESS, OUT_OF_SCOPE. Abstain jika p1 < 0.60 (LOW_CONFIDENCE) atau margin < 0.20 (LOW_MARGIN) |
| `OpenAiCompatibleAiProvider` | default Sumopod `gpt-4o-mini`, Whisper `whisper-1` | `chat/completions` (json_object, temperature 0) + `audio/transcriptions` |
| `GeminiNativeAiProvider` | `generateContent` (STT `gemini-2.5-flash`) | Alternatif NLU/STT |
| `DisabledAiProvider` | none | NLU kosong; STT menghasilkan 503 |

**`AiProviderRouter.activeLlmProvider()`** (nama historis; dengan konfigurasi aktif mengembalikan ONNX, bukan LLM)
- `onnx-local` (**aktif**): ONNX jika model ter-load. Jika tidak, dan `cloud-fallback-enabled=true`: OpenAI-compatible, lalu Gemini, lalu Disabled. Karena `cloud-fallback-enabled=false`, model yang gagal dimuat berarti Disabled (`GENERAL_HELP`), bukan LLM cloud.
- `openai-compatible` / `gemini`: provider tersebut (jika dikonfigurasi).

**`NluRoutingPolicy`** (hanya untuk hit Tier-0; dijalankan di mode **ENFORCE**; di mode **ASK**, yang dipakai `.env.example`, `OVERRIDE_ACTION` menjadi pertanyaan balik (kecuali antara mutasi, cek boros, dan Quest: model langsung diikuti) dan `REJECT_OUT_OF_SCOPE` membuang tebakan kata kunci; **SHADOW** = log saja)

| Keputusan | Kondisi |
|---|---|
| `KEEP_TIER0` | Model abstain/setuju, atau command Tier-0 sudah lengkap (transfer dengan recipient+amount, top-up dengan wallet). SPLIT_BILL/RECURRING tidak pernah di-override |
| `OVERRIDE_ACTION` | Gate model menerima label domain yang berbeda |
| `REJECT_OUT_OF_SCOPE` | Model memprediksi OOS dengan p1 ≥ 0.90 |

**Konstanta yang di-hardcode**

| Konstanta | Nilai |
|---|---|
| Confidence output model fallback diterima (setelah gerbang ONNX 0.60/0.20) | 0.45 |
| OOS trust | 0.90 |
| Fuzzy recipient | 0.72 |
| Threshold anomali | 20% |
| Warning nominal ekstrem | 5× median |
| TTL draft | 5 menit |
| TTL pending suggestion | 5 menit |

### 8.3 Lifecycle Model

```mermaid
flowchart LR
    D["dataset_nara_nlu.jsonl<br/>+ import_labeled_logs.py (dari ASSISTANT_INTENT_LOGS)"] --> P["prepare_dataset.py<br/>split 80/20, augmentasi typo (train)"]
    P --> T["train_and_export_onnx.py<br/>--calibrate --cv"]
    T --> O["model.quant.onnx + tokenizer + labels.json (temperature)<br/>+ eval_report.json + model.sha256"]
    T --> K["export_known_words.py → nlu/known-words.txt"]
    O --> GR["GitHub Release (2.0)"]
    GR --> F["scripts/fetch-model.sh / fetch-model.ps1 → models/nara-intent-onnx/"]
    F --> RT["OnnxLocalNluProvider (runtime)"]
```

- File `.onnx` (~120 MB) di-gitignore; sisa file model ikut di-commit.
- Unduh model setelah clone: `scripts/fetch-model.sh` (macOS/Linux) atau, di Windows tanpa Git Bash, `powershell -ExecutionPolicy Bypass -File scripts\fetch-model.ps1`. Keduanya memverifikasi sha256 dan memakai `gh` bila sudah login (wajib untuk repo private).
- Evaluasi memakai `nlp-training/eval/holdout.jsonl` (196 kalimat).
- Detail lengkap: [NLU_ASSISTANT.md](./docs/NLU_ASSISTANT.md) dan [nlp-training/README.md](./nlp-training/README.md).

---

## 9. Konfigurasi, Deployment, Data Demo & Testing

### 9.1 Environment Variables (`application.yml`)

| Property | Env | Nilai contoh (wajib diset di `.env`) |
|---|---|---|
| `server.address` | `SERVER_ADDRESS` | `0.0.0.0` |
| `server.port` | `SERVER_PORT` | 8080 |
| `spring.profiles.active` | `SPRING_PROFILES_ACTIVE` | `dev` |
| datasource URL | `SPRING_DATASOURCE_URL` / `ORACLE_HOST`, `ORACLE_PORT`, `ORACLE_SERVICE` | `localhost:1521/FREEPDB1` |
| datasource user/pass | `ORACLE_USER`, `ORACLE_PASSWORD` | `NARA_APP` |
| `nara.security.jwt-secret` | `NARA_JWT_SECRET` | placeholder (**wajib diganti di non-dev**) |
| `nara.security.access-exp-seconds` | `NARA_JWT_ACCESS_EXP_SECONDS` | 900 |
| `nara.security.refresh-exp-days` | `NARA_JWT_REFRESH_EXP_DAYS` | 7 |
| `nara.security.cors-allowed-origins` | `NARA_CORS_ALLOWED_ORIGINS` | localhost:8081, :5173 |
| `nara.fees.ewallet-topup` | `NARA_EWALLET_ADMIN_FEE` | 1500 |
| `nara.privacy.wrapped-consent-gate` | `NARA_WRAPPED_CONSENT_GATE` | `false` (true = consent `allow_wrapped_analytics` memblokir Wrapped) |
| `nara.ai.provider` | `NARA_AI_PROVIDER` | `onnx-local` (`openai-compatible` \| `gemini` \| `disabled`) |
| `nara.ai.base-url` | `NARA_AI_BASE_URL` | `https://ai.sumopod.com/v1` |
| `nara.ai.api-key` | `NARA_AI_API_KEY` | (kosong) |
| `nara.ai.chat-model` | `NARA_AI_CHAT_MODEL` | `gpt-4o-mini` |
| `nara.ai.timeout-ms` | `NARA_AI_TIMEOUT_MS` | 8000 |
| `nara.ai.cloud-fallback-enabled` | `NARA_AI_CLOUD_FALLBACK_ENABLED` | false |
| `nara.ai.onnx.model-dir` | `NARA_AI_ONNX_MODEL_DIR` | `./models/nara-intent-onnx` |
| `nara.ai.onnx.confidence-threshold` | `NARA_AI_ONNX_CONFIDENCE_THRESHOLD` | 0.60 |
| `nara.ai.onnx.margin-threshold` | `NARA_AI_ONNX_MARGIN_THRESHOLD` | 0.20 |
| `nara.ai.onnx.max-length` | `NARA_AI_ONNX_MAX_LENGTH` | 64 |
| `nara.ai.onnx.routing-mode` | `NARA_AI_ONNX_ROUTING_MODE` | `ask` (`off` \| `shadow` \| `ask` \| `enforce`) |
| `nara.ai.stt.provider` | `NARA_AI_STT_PROVIDER` | `openai-compatible` |
| `nara.ai.stt.base-url` / `api-key` | `NARA_AI_STT_BASE_URL` / `NARA_AI_STT_API_KEY` | `https://api.groq.com/openai/v1` (Groq Whisper, free tier) / wajib diisi sendiri; key chat hanya dipakai jika base-url STT dikosongkan (host sama dengan chat) |
| `nara.ai.stt.model` | `NARA_AI_STT_MODEL` | `whisper-large-v3-turbo` |

**Pengaturan lain di `application.yml`**

| Setting | Nilai |
|---|---|
| Hikari | maks 15 koneksi, min idle 3 |
| JPA | `ddl-auto: validate`, `open-in-view: false` |
| Multipart | 5 MB per file, 6 MB per request |
| Actuator | expose `health` dan `info` |

**Profile `dev`** (`application-dev.yml`): menambahkan `classpath:db/seed` ke Flyway sehingga `R__demo_seed.sql` ikut dijalankan.

### 9.2 Deployment

```mermaid
flowchart LR
    subgraph Host
        APP["nara-backend.jar<br/>(eclipse-temurin:25-jre, user non-root 'nara')<br/>:8080 healthcheck /actuator/health"]
        MODEL["models/nara-intent-onnx<br/>(mount / provision terpisah)"]
    end
    subgraph Compose["docker-compose.yml"]
        ORA["oracle-db<br/>gvenzl/oracle-free:23.26.4-slim<br/>127.0.0.1:1521, volume nara-oracle-data"]
    end
    APP -- JDBC --> ORA
    MODEL -. read .-> APP
    APP -. HTTPS opsional .-> CLOUD["Sumopod / Gemini"]
```

**Dockerfile** (multi-stage)
- Stage 1 (`temurin:25-jdk`): `mvnw dependency:go-offline`, lalu `package -DskipTests`.
- Stage 2 (`temurin:25-jre`): curl + user non-root.
- **Model ONNX tidak di-copy ke image.** Model perlu di-mount, atau app jalan tanpa ONNX (Tier-0 + cloud fallback).

**`docker-compose.yml`**
- Hanya berisi Oracle; backend dijalankan terpisah (`./mvnw spring-boot:run` atau image).
- Env wajib: `ORACLE_SYS_PASSWORD`, `ORACLE_PASSWORD`.

**Quick start**

```bash
docker compose up -d oracle-db        # tunggu healthy
./scripts/fetch-model.sh              # opsional: model ONNX
./mvnw spring-boot:run                # Flyway migrate + seed (profile dev)
```

### 9.3 Struktur Repo

```
nara-services/
├── src/main/java/id/bni/nara/      # kode aplikasi (common + module)
├── src/main/resources/
│   ├── application.yml, application-dev.yml
│   ├── db/migration/V1..V6         # Flyway
│   ├── db/seed/R__demo_seed.sql    # seed demo (dev)
│   └── nlu/known-words.txt         # leksikon typo normalizer
├── src/test/java/id/bni/nara/      # unit/ + integration/
├── models/nara-intent-onnx/        # tokenizer, labels, eval report, sha256 (.onnx di-fetch)
├── nlp-training/                   # pipeline Python (uv) training & export ONNX
├── scripts/fetch-model.sh          # download model dari GitHub Release
├── docs/                           # dokumentasi + Postman + OpenAPI
├── Dockerfile, docker-compose.yml, pom.xml, mvnw
```

### 9.4 Data Demo (Seed, profile `dev`)

**Akun login**

| User | Email | Role | PIN | Catatan |
|---|---|---|---|---|
| `usr_01` | `nara.demo@example.com` | CUSTOMER | `123456` | Nara Pratama, 1.250 poin |
| `usr_admin_01` | `admin.bni@example.com` | ADMIN | `654321` | Admin Operations BNI |

**Master data**

| Data | Isi |
|---|---|
| Bank | 009 BNI (home), 022 CIMB NIAGA, 014 BCA, 008 MANDIRI, 002 BRI |
| Metode transfer | INTERNAL (fee 0, maks 500 jt), BI_FAST (2.500, maks 250 jt), REALTIME_ONLINE (6.500, maks 100 jt) |
| E-wallet provider | GOPAY, OVO, LINKAJA (biaya top-up dari `NARA_EWALLET_ADMIN_FEE`, default 1.500, kecuali `admin_fee` provider diisi admin; top-up 10rb–10 jt) |

**Data `usr_01`**

| Data | Isi |
|---|---|
| Rekening | `acc_01` TAPLUS BNI 1000000001 (12,5 jt, primary), `acc_02` TAPLUS BISNIS (5,4 jt), `acc_03` TAPLUS (0) |
| Recipient | ANDI WIJAYA (CIMB), SITI RAHMAWATI (BNI), RAMA PRATAMA, DEWI LESTARI, FAJAR NUGROHO, ANDI PRATAMA (BNI, saved). Dua "Andi" dipakai untuk test disambiguation |
| E-wallet | GoPay 081200001111 (150rb), OVO (75rb), LinkAja (unlinked) |
| Ledger | ~28 entri Jun–Des 2026 (termasuk 1 PENDING dan 1 FAILED). FOOD_BEVERAGE Desember 980rb vs baseline 750rb (+30,7%), sehingga anomali langsung terpicu |
| Gamification | Level 3 (320/500 XP), streak 6, 7 badge (3 unlocked), quest `q_food_01` & `q_shop_01` (OFFERED, periode relatif +7/+30 hari), `q_daily_s5` (ACTIVE 3/3, siap klaim), voucher `vch_starter` 10rb (+30 hari), template `QST_HEMAT_TRANSPORT` (belum publish) |

### 9.5 Testing

```bash
# Unit test saja (tanpa Oracle, aman dijalankan kapan pun)
./mvnw -Dtest='!*IntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false test

# Semua test, termasuk integration (butuh Oracle lokal lewat docker compose; tidak memakai Testcontainers)
./mvnw clean test
```

> **Perhatian:** integration test memakai database yang sama dengan backend lokal dan demo. Test ini mengembalikan saldo `acc_01` ke 12.500.000 dan meninggalkan transfer serta top-up uji di riwayat. Jangan jalankan suite penuh di database yang sedang dipakai demo; pakai perintah unit di atas. Pola `-Dtest='!id.bni.nara.integration.*'` **tidak** mengecualikan integration test.

**Integration test** (`src/test/java/id/bni/nara/integration/`; `@SpringBootTest`, Oracle asli, reset data via JdbcTemplate)

| Test | Cakupan |
|---|---|
| `AuthAndRbacIntegrationTest` | Login, refresh rotation, logout, 403 CUSTOMER ke admin, 3x PIN salah → lock → unlock admin, biometric enroll, Swagger |
| `AssistantGamificationWrappedIntegrationTest` | Chat assistant, rewards/quest, wrapped |
| `TransferAndEwalletIntegrationTest` | Inquiry/execute transfer, top-up e-wallet, idempotency |
| `SchemaMigrationIntegrationTest` | 27 tabel, 48 FK, 3 view, seed customer/admin/transaksi |

**Unit test** (`unit/`, JUnit 5 + Mockito)
- `AccountsServiceUnitTest`, `AssistantEwalletTopupServiceUnitTest`, `AssistantInputLimitsTest`, `AssistantMenuShortcutEnumTest`, `AssistantServiceUnitTest`
- `AssistantTransferAndAnalyticsUnitTest`, `AuthSecurityHardeningUnitTest`, `BackendAuditFixesUnitTest`, `EdgeCaseTest`
- `IndonesianNumberParserTest`, `NluRoutingPolicyTest`, `OnnxLocalNluProviderTest`, `OnnxTemperatureTest`
- `PiiRedactionLoggingFilterTest`, `PluggableAiProviderTest`, `RecipientSlotResolverTest`, `RoutingReplayTest`
- `Tier0IndonesianParserTest`, `TransactionsServiceUnitTest`, `TransferFollowUpServiceTest`, `TransfersServiceUnitTest`, `UtilAndJwtTest`

Total 318 test (304 unit, 14 integrasi), hijau per 21 Desember 2026 dengan Oracle lokal menyala.

> `OnnxTemperatureTest`, `NluRoutingPolicyTest`, dan `RoutingReplayTest` otomatis **skip** (`assumeTrue`) jika model ONNX belum di-fetch. `RoutingReplayTest` juga skip jika split dataset belum dibuat (`uv run prepare_dataset.py`).


---

## 10. Catatan, Gap & Known Limitations

Temuan berdasarkan kode saat ini. Berguna sebagai backlog atau catatan saat integrasi.

| # | Area | Catatan |
|---|---|---|
| 1 | Transfer | Transfer (termasuk INTERNAL ke sesama nasabah NARA) **hanya mendebit pengirim**. Tidak ada leg kredit ke rekening penerima |
| 2 | Transfer | Status langsung ditulis `SUCCESS` (simulasi switching). Jalur `FAILED` belum dipakai engine |
| 3 | View | `v_all_transactions` hanya berisi baris `SUCCESS`, sehingga PENDING/FAILED tidak pernah muncul di insights/wrapped/assistant. Ini berbeda dengan [NLU_ASSISTANT.md](./docs/NLU_ASSISTANT.md) §11, dan filter `status <> 'FAILED'` di `handleMutationQuery` jadi tidak berpengaruh. Riwayat transaksi (`/transactions/history`) tetap menampilkan semua status karena membaca ledger langsung |
| 4 | Fee top-up | Sudah ditangani: flow top-up memakai `EWALLET_PROVIDERS.admin_fee` bila > 0, fallback `NARA_EWALLET_ADMIN_FEE` (default 1.500); draf memakai fee yang tersimpan saat draf dibuat |
| 5 | Insights | Feedback highlight disimpan in-memory (`ConcurrentHashMap`), sehingga hilang saat restart dan tidak tersinkron antar instance |
| 6 | Rate limit | Bucket in-memory per instance. Untuk horizontal scaling perlu backend terdistribusi |
| 7 | Assistant | Field `intentHint` di request chat diterima tetapi belum dipakai |
| 8 | Assistant | Sudah ditangani di docs: `NLU_ASSISTANT.md` §1 dan §6.6 di sini menjelaskan LLM cloud nonaktif (`onnx-local` + `cloud-fallback-enabled=false`), fallback aktif = ONNX. STT tetap lewat Whisper cloud (Groq) |
| 9 | Gamification | Sudah ditangani: redeem voucher dan klaim/terima quest kini mengecek `expires_at`. Sisa: status/tipe quest masih berupa string literal (belum enum); streak dan kelas finansial belum diperbarui otomatis |
| 10 | Kode | `TransactionMethodLabelEnum` terduplikasi di `insights` dan `transactions` |
| 11 | Auth | Belum ada endpoint register, ganti PIN, dan lupa PIN. User hanya berasal dari seed |
| 12 | Compat | Recurring, split-bill, dan QRIS masih stub (503) |
| 13 | Deployment | Image Docker tidak membawa model ONNX. `docker-compose.yml` belum memuat service backend |
| 14 | Dokumentasi | ERD `.drawio` usang (lihat §7.8). Acuan resmi adalah migrasi Flyway |
| 15 | Assistant | Sudah ditangani (22 Des 2026): pertanyaan mutasi di chat yang menemukan transaksi sempat selalu 500 karena query native mengembalikan `TIMESTAMPTZ` mentah. Query native yang membaca kolom waktu kini memakai `SYS_EXTRACT_UTC` (TSD `DM-04`, N-22) |
