# NARA (*Sahabat Wondr*) — API Contract

Kontrak API resmi untuk backend **NARA (*Sahabat Wondr*)** berbasis Java 25, Spring Boot `4.2.0`, dan Oracle Database 23ai Free.

> **Artefak Terkait:**
> - Spesifikasi OpenAPI 3.0.3 (YAML): [openapi.yaml](./openapi.yaml)
> - Live Swagger UI: `http://localhost:8080/swagger-ui.html`
> - Live OpenAPI JSON: `http://localhost:8080/v3/api-docs`
> - Postman Collection & Environment: [NARA_ALP_Postman_Collection.json](./NARA_ALP_Postman_Collection.json) · [NARA_ALP_Local.postman_environment.json](./NARA_ALP_Local.postman_environment.json)
> - Panduan Database Lokal: [DATABASE_DOCKER.md](./DATABASE_DOCKER.md)

---

## 1. Konvensi Umum

| Item | Nilai / Aturan |
|---|---|
| **Base URL (Local)** | `http://localhost:8080/api/v1` |
| **Content-Type** | `application/json; charset=UTF-8` (kecuali endpoint Voice menggunakan `multipart/form-data`) |
| **Timezone & Timestamp** | `Asia/Jakarta` (`WIB` / `UTC+07:00`) untuk waktu bisnis; field `ApiResponse.timestamp` & `ErrorResponse.timestamp` menggunakan ISO-8601 UTC (`Instant`) |
| **Mata Uang** | `IDR` dalam bilangan bulat (`long`, tanpa desimal sen di DTO API) |
| **Upload Audio Maksimal** | `5 MB` per file (`6 MB` total multipart request) |

---

## 2. Standar Response Envelope

Seluruh endpoint `/api/v1/**` mengembalikan struktur pembungkus seragam `ApiResponse<T>` (`@JsonInclude(NON_NULL)`).

### Sukses
```json
{
  "success": true,
  "data": { },
  "pagination": {
    "page": 0,
    "size": 20,
    "totalElements": 42,
    "totalPages": 3,
    "hasNext": true,
    "hasPrevious": false
  },
  "timestamp": "2026-12-04T09:00:00Z"
}
```

### Error
```json
{
  "success": false,
  "error": {
    "errorCode": "NARA-4003",
    "message": "The PIN you entered is incorrect.",
    "path": "/api/v1/auth/login",
    "timestamp": "2026-12-04T09:00:00Z",
    "traceId": "trc_9a8b7c6d5e4f",
    "validationErrors": [
      {
        "field": "pin",
        "message": "PIN must be 6 digits.",
        "rejectedValue": null
      }
    ],
    "details": {
      "remainingAttempts": 2
    }
  },
  "timestamp": "2026-12-04T09:00:00Z"
}
```
> **Keamanan Validasi:** Field sensitif (`pin`, `password`, `refreshToken`, `biometricToken`, `authorization`) selalu memiliki `rejectedValue: null` pada `validationErrors` dan diredaksi pada log server.

---

## 3. Autentikasi, Siklus Sesi & RBAC

### A. Jenis Endpoint
- **Publik (`permitAll`):** `POST /auth/login`, `POST /auth/biometric`, `POST /auth/refresh`, `GET /promos`, serta `/swagger-ui/**`, `/v3/api-docs/**`, `/actuator/health`.
- **Terautentikasi (`CUSTOMER` / `ADMIN`):** Seluruh endpoint `/api/v1/**` lainnya wajib mengirim header `Authorization: Bearer <accessToken>`.
- **Khusus Admin (`ROLE_ADMIN`):** Seluruh endpoint `/api/v1/admin/**`. Role `CUSTOMER` mendapat `403 FORBIDDEN` (`NARA-4004`).

### B. Siklus Access & Refresh Token
1. Login (`/auth/login` atau `/auth/biometric`) menghasilkan `accessToken` (JWT, default `900s` / 15 menit) berisi klaim `sub` (`userId`), `email`, `role`, dan `sid` (`sessionId`), serta `refreshToken` acak (opaque, default 7 hari) yang hash SHA-256-nya disimpan di `AUTH_SESSIONS`.
2. **Validasi Per-Request di `JwtAuthenticationFilter`:** Setiap request terautentikasi memverifikasi tanda tangan JWT **sekaligus** mengecek ke DB bahwa sesi `sid` ada, belum `revoked_at`, belum `expires_at`, dan `USERS.status = 'ACTIVE'`. Setelah logout, replay detection, atau penguncian akun oleh admin, access token langsung tertolak seketika (`401 NARA-4017` atau `403 NARA-4011`).
3. **Refresh Token Rotation & Anti-Replay (`/auth/refresh`):** Menggunakan *row-level lock* (`SELECT ... FOR UPDATE`), mengecek `USERS.status = 'ACTIVE'`, mencabut token lama, lalu menerbitkan pasangan `accessToken` + `refreshToken` baru. Pemakaian ulang token lama langsung mencabut **seluruh sesi aktif** milik user dan mencatat event `REFRESH_REPLAY_DETECTED`.
4. **PIN Lockout:** Salah PIN 3× berturut-turut memblokir akun sementara selama **15 menit** (`423 NARA-4008`), mencabut semua sesi aktif, dan juga memblokir `POST /auth/biometric`.

---

## 4. Header Khusus, Idempotency & Rate Limiting

### Header Wajib Eksekusi Finansial
| Header | Wajib pada | Fungsi |
|---|---|---|
| `Authorization` | Semua endpoint non-publik | `Bearer <accessToken>` |
| `Idempotency-Key` | `POST /transfers/execute`, `POST /assistant/topup-bill/execute` | Mencegah debit ganda saat retry jaringan (unik per user + transaksi) |

### Kebijakan Rate Limiting (`RateLimitFilter` — Token Bucket per Menit)
Subjek rate limit dihitung berdasarkan `userId` (jika sudah terautentikasi) atau IP client (`X-Forwarded-For` / `remoteAddr`). Melebihi batas mengembalikan `429 Too Many Requests` (`NARA-4009`, `details.retryAfterSeconds = 60`).

| Method & Path | Batas |
|---|---|
| `POST /api/v1/auth/login` | `20 req / menit` |
| `POST /api/v1/auth/biometric` | `20 req / menit` |
| `POST /api/v1/transfers/inquiry` | `40 req / menit` |
| `POST /api/v1/transfers/execute` | `15 req / menit` |
| `POST /api/v1/assistant/topup-bill/execute` | `15 req / menit` |
| `POST /api/v1/assistant/chat` | `30 req / menit` |
| `POST /api/v1/assistant/voice`, `POST /api/v1/assistant/voice/transcribe` | `10 req / menit` |

---

## 5. Katalog Kode Error (`ErrorCodeEnum`)

| Error Code | HTTP Status | Pesan Standar | Keterangan / Penanganan Client |
|---|---|---|---|
| `NARA-4000` | `400 Bad Request` | `Invalid request data.` | Periksa `validationErrors` atau format JSON/multipart |
| `NARA-4001` | `401 Unauthorized` | `Invalid or expired session. Please log in again.` | Token rusak / tidak ada otorisasi — arahkan ke login |
| `NARA-4002` | `401 Unauthorized` | `Session has expired. Refreshing token...` | Access token habis — panggil `POST /auth/refresh` |
| `NARA-4003` | `401 Unauthorized` | `The PIN you entered is incorrect.` | Tampilkan `details.remainingAttempts` ke pengguna |
| `NARA-4004` | `403 Forbidden` | `Access denied. You do not have permission for this resource.` | Role tidak mencukupi (mis. akses `/admin/**`) |
| `NARA-4005` | `404 Not Found` | `Data not found.` | Target/rekening/penerima/draft tidak ditemukan |
| `NARA-4006` | `409 Conflict` | `Transaction has already been processed.` | Idempotency/draft/quest sudah pernah dieksekusi/diklaim |
| `NARA-4007` | `422 Unprocessable Content` | `Insufficient account balance.` | Saldo efektif rekening sumber tidak cukup |
| `NARA-4008` | `423 Locked` | `Your PIN is temporarily locked.` | Tampilkan waktu buka blokir dari `details.lockedUntil` |
| `NARA-4009` | `429 Too Many Requests` | `Too many requests. Please wait a moment before trying again.` | Tahan request selama `details.retryAfterSeconds` |
| `NARA-4010` | `401 Unauthorized` | `Invalid email or PIN.` | Email tidak terdaftar |
| `NARA-4011` | `403 Forbidden` | `Account is inactive or locked. Please contact BNI support.` | Akun berstatus `LOCKED` atau `CLOSED` |
| `NARA-4012` | `401 Unauthorized` | `Invalid biometric token.` | Format token biometrik tidak valid (`<12` karakter / dummy) |
| `NARA-4013` | `401 Unauthorized` | `Device is not enrolled for biometric login. Please log in with PIN.` | Perangkat belum enroll biometrik |
| `NARA-4014` | `401 Unauthorized` | `User not found.` | Data user tidak ditemukan saat login/refresh |
| `NARA-4015` | `401 Unauthorized` | `User credentials not found.` | Kredensial user tidak ditemukan |
| `NARA-4016` | `401 Unauthorized` | `Invalid refresh token.` | Refresh token tidak cocok di DB |
| `NARA-4017` | `401 Unauthorized` | `Invalid session. Please log in again.` | Sesi revoked/replay/tidak valid — hapus token lokal & login ulang |
| `NARA-4018` | `401 Unauthorized` | `Refresh token has expired. Please log in again.` | Refresh token melewati 7 hari — login ulang |
| `NARA-4019` | `404 Not Found` | `Resource or endpoint not found.` | Path endpoint tidak tersedia, atau data master admin (bank, provider, badge, quest) tidak ditemukan |
| `NARA-4020` | `405 Method Not Allowed` | `HTTP method is not allowed for this endpoint.` | Method HTTP tidak didukung pada endpoint ini |
| `NARA-4021` | `400 Bad Request` | `Invalid request format or missing required header.` | Body JSON rusak, tipe argumen salah, atau header/param wajib kosong |
| `NARA-4022` | `400 Bad Request` | `Invalid date or period format. Use YYYY-MM-DD or YYYY-MM.` | Format parameter `startDate`, `endDate`, `month`, atau `period` tidak valid |
| `NARA-4023` | `400 Bad Request` | `Uploaded audio file exceeds the maximum limit of 5MB.` | Ukuran file audio melebihi batas maksimal 5MB |
| `NARA-4024` | `409 Conflict` | `Code or alias is already in use.` | Kode master data (bank/provider/badge/quest) atau alias e-wallet sudah dipakai. `details.field` berisi nama field, `details.value` nilainya |
| `NARA-5000` | `500 Internal Server Error` | `An internal system error occurred. Please try again later.` | Catat `traceId` untuk investigasi server |
| `NARA-5001` | `503 Service Unavailable` | `Feature is currently unavailable.` | Endpoint prototype compat di luar MVP produksi |

---

## 6. Spesifikasi Endpoint per Modul (61 Endpoint)

### A. Authentication (5 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `POST` | `/api/v1/auth/login` | Publik | Login email + PIN 6-digit (20 req/m) |
| `POST` | `/api/v1/auth/biometric` | Publik | Login dengan `deviceId` + `biometricToken` (20 req/m) |
| `POST` | `/api/v1/auth/biometric/enroll` | Bearer | Daftarkan token biometrik perangkat |
| `POST` | `/api/v1/auth/refresh` | Publik | Rotasi single-use refresh token |
| `POST` | `/api/v1/auth/logout` | Bearer | Cabut sesi aktif saat ini |

**Contoh `POST /api/v1/auth/login`:**
```json
// Request
{
  "email": "nara.demo@example.com",
  "pin": "123456",
  "deviceId": "wondr-rn-device-001"
}

// Response 200 OK
{
  "success": true,
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
    "refreshToken": "f7c2b1...",
    "expiresIn": 900,
    "user": {
      "id": "usr_01",
      "fullName": "Nara Pratama",
      "displayName": "Nara",
      "initials": "NP",
      "poin": 1250,
      "role": "CUSTOMER"
    }
  },
  "timestamp": "2026-12-04T09:00:00Z"
}
```

---

### B. Accounts, Promos & Growth (6 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/accounts` | Bearer | Daftar rekening nasabah (`id`, `maskedAccountNumber`, `effectiveBalance`, `cardTheme`) |
| `GET` | `/api/v1/ewallets/summary` | Bearer | Ringkasan e-wallet milik nasabah (`id`, `providerCode`, `isLinked`, `balance`, `maskedPhoneNumber`), lalu provider aktif di `EWALLET_PROVIDERS` yang belum punya akun milik nasabah sebagai item belum tertaut (`id = null`, `isLinked = false`, `balance = null`) |
| `POST` | `/api/v1/ewallets/{providerCode}/link` | Bearer | Tautkan e-wallet milik nasabah (set `is_linked = 1`); balasan `EwalletSummaryItem`. Nomor HP (`^08\d{8,11}$`) wajib bila belum ada nomor e-wallet lain (`400`); provider tak dikenal/nonaktif `404`; dua request link bersamaan `409` |
| `POST` | `/api/v1/ewallets/{providerCode}/unlink` | Bearer | Putuskan sambungan e-wallet (set `is_linked = 0`, idempoten); balasan `EwalletSummaryItem` dengan `balance = null` |
| `GET` | `/api/v1/promos?placement=prelogin\|dashboard` | Publik | Daftar promo |
| `GET` | `/api/v1/growth/overview` | Bearer | Portofolio & katalog produk tabungan/investasi Growth |

> Tautkan e-wallet bekerja pada `userId` dari JWT. Provider harus aktif di `EWALLET_PROVIDERS`; jika tidak, `404 NARA-4005`. Jika baris `EWALLET_ACCOUNTS` untuk provider itu sudah ada, baris itu diberi `is_linked = 1` (idempoten). Jika belum ada, backend membuat baris baru yang langsung tertaut: nomor HP dari body opsional `{ "phoneNumber": "08…" }` (pola `^08\d{8,11}$`), atau nomor pada e-wallet lain milik nasabah (urutan sama dengan `/ewallets/summary`). Tanpa nomor sama sekali atau format salah → `400 NARA-4000`. Putuskan sambungan hanya mengubah `is_linked` menjadi `0` pada baris milik nasabah (saldo tersimpan tetap ada dan tampil lagi setelah disambungkan ulang); tidak ada baris → `404 NARA-4005`. Eksekusi top-up menolak e-wallet yang sudah tidak tersambung. Verifikasi di aplikasi provider masih di-mock di mobile. `maskedPhoneNumber` berbentuk `0812****1111`. Top-up e-wallet lewat asisten hanya memakai akun dengan `isLinked = true`.

---

### C. Transfers & Recipients (6 Endpoint — HITL 2-Tahap)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/transfers/banks` | Bearer | Daftar bank tujuan yang didukung |
| `GET` | `/api/v1/transfers/recipients?tab=saved\|recent&q=...` | Bearer | Buku kontak penerima (`savedLimit`, `savedCount`, `items`) |
| `POST` | `/api/v1/transfers/recipients` | Bearer | Simpan penerima baru (`201 Created`) |
| `DELETE` | `/api/v1/transfers/recipients/{recipientId}` | Bearer | Soft delete penerima tersimpan |
| `POST` | `/api/v1/transfers/inquiry` | Bearer | Inquiry tujuan (`ACCOUNT` / `PROXY`) & buat draft 5 menit (40 req/m) |
| `POST` | `/api/v1/transfers/execute` | Bearer + `Idempotency-Key` | Eksekusi transfer atomik dengan `inquiryToken` & PIN (15 req/m) |

**Contoh Alur `POST /api/v1/transfers/inquiry` → `POST /api/v1/transfers/execute`:**
```json
// Inquiry Request
{
  "type": "ACCOUNT",
  "bankCode": "009",
  "accountNumber": "2000000001",
  "transferMethod": "INTERNAL"
}

// Execute Request (Header: Idempotency-Key: idem-20261204-0001)
{
  "inquiryToken": "inq_8f7e6d5c...",
  "sourceAccountId": "acc_01",
  "amount": 100000,
  "transferMethod": "INTERNAL",
  "purposeCode": "OTHERS",
  "note": "Bayar makan",
  "pin": "123456"
}
```

---

### D. Transaction History (1 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/transactions/history` | Bearer | Mutasi terfilter via query `month`, `sourceIds`, `periodPreset`, `startDate`, `endDate`, `methods`, `statuses` |

---

### E. Insight & Financial Recap (6 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/insights/highlight` | Bearer | Highlight insight keuangan aktif |
| `POST` | `/api/v1/insights/highlight/{id}/feedback` | Bearer | Kirim feedback (`{"feedback": "LIKE" \| "DISLIKE"}`) |
| `GET` | `/api/v1/insights/recap?period=YYYY-MM&accountIds=ALL&type=EXPENSE\|INCOME` | Bearer | Rekap keuangan deterministik |
| `GET` | `/api/v1/insights/recap/categories/{categoryCode}` | Bearer | Drill-down transaksi per kategori |
| `GET` | `/api/v1/insights/recap/settings` | Bearer | Ambil pengaturan tanggal mulai siklus (1–28) & notifikasi |
| `PUT` | `/api/v1/insights/recap/settings` | Bearer | Simpan pengaturan siklus Rekap Keuanganmu |

---

### F. Sahabat Wondr Assistant (4 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `POST` | `/api/v1/assistant/chat` | Bearer | Chat NLU (`sessionId` ≤ 64, `message` ≤ 500 karakter, opsional `preferredSourceAccountId` ≤ 64, `selectedOptionId` ≤ 64, `intentHint`) (30 req/m) |
| `POST` | `/api/v1/assistant/voice/transcribe` | Bearer (`multipart/form-data`) | Transkripsi audio stateless di RAM (`audio`, `sessionId`, `durationSec`) (10 req/m) |
| `POST` | `/api/v1/assistant/voice` | Bearer (`multipart/form-data`) | One-step STT + NLU (`audio`, `sessionId`, `durationSec`, `preferredSourceAccountId`) (10 req/m) |
| `POST` | `/api/v1/assistant/topup-bill/inquiry` | Bearer | Draf top-up e-wallet dari form tanpa chat (`ewalletAccountId`, `sourceAccountId`, `amount`); balasan `AssistantChatResponse` dengan aturan sama seperti chat (`TOPUP_BILL_INTENT` berisi `inquiryToken` 5 menit, atau `INSUFFICIENT_BALANCE` / `NOT_FOUND`). `sourceAccountId` bukan milik nasabah atau tidak aktif → `403` (tidak diganti diam-diam ke rekening utama) (40 req/m) |
| `POST` | `/api/v1/assistant/topup-bill/execute` | Bearer + `Idempotency-Key` | Eksekusi top-up e-wallet atomik (`intentId`, `inquiryToken`, `optionId`, `sourceAccountId`, `amount`, `pin`) (15 req/m) |

**Daftar `payload.kind` pada `AssistantChatResponse`:**
`TRANSFER_INTENT`, `DISAMBIGUATION`, `NOT_FOUND`, `INSUFFICIENT_BALANCE`, `TOPUP_BILL_INTENT`, `TOPUP_BILL_MULTI`, `MUTATION_QUERY`, `SPENDING_ANOMALY`, `QUEST_PROGRESS`, `NAVIGATION` (atau `null` untuk jawaban chat informasional).

> `NAVIGATION` (`intentType` sama): `{ "kind": "NAVIGATION", "shortcuts": [{ "id": "CREDIT_CARD", "label": "Kartu Kredit" }] }`, maks. 3 item. `id` yang mungkin: `CREDIT_CARD`, `ACCOUNTS`, `PORTFOLIO`, `PENSION`, `TRANSACTION_HISTORY`, `RECAP_SETTINGS`, `FINANCIAL_RECAP`, `QRIS`, `NEW_RECIPIENT`, `RECIPIENTS`, `REWARDS`, `WRAPPED`, `PROFILE`. Untuk fitur yang belum tersedia, `intentType = NAVIGATION` dengan `payload = null` dan `replyText` menjelaskannya. Klien wajib mengabaikan `id` yang tidak dikenal.

> `NOT_FOUND`: `{ "kind": "NOT_FOUND", "queryName": "...", "ewalletProviderCode": "OVO" | null, "ewalletProviderName": "OVO" | null }`. Dua field `ewalletProvider*` hanya terisi saat top-up ke provider aktif yang belum tertaut di akun nasabah; klien menawarkan tombol Sambungkan ke `POST /ewallets/{providerCode}/link`.

> `DISAMBIGUATION` juga dipakai untuk konfirmasi nama penerima yang mirip (typo); balas dengan teks "ya"/nama kandidat atau `selectedOptionId`. Revisi draft ("jadinya 500k aja") dan konfirmasi hanya bekerja dalam `sessionId` yang sama. Detail: [NLU_ASSISTANT.md](./NLU_ASSISTANT.md).

**Error khusus asisten** (`AssistantErrorEnum`; pesan apa adanya dari backend):

| Kondisi | HTTP / Kode | Pesan | `details` |
|---|---|---|---|
| `message` > 500 karakter atau ID > 64 | `400` `NARA-4000` | validasi DTO | `validationErrors` |
| File audio kosong | `400` `NARA-4000` | `Audio file cannot be empty.` | `reason: EMPTY_TRANSCRIPT` |
| Transkrip kosong | `400` `NARA-4000` | `Voice input could not be understood. Please record again.` | `reason: EMPTY_TRANSCRIPT` |
| STT gagal memproses rekaman | `400` `NARA-4000` | `Failed to process voice recording. Please record again or type in chat.` | — |
| STT disabled / belum dikonfigurasi | `503` `NARA-5001` | `Speech-to-text service is currently disabled...` / `...is not configured...` | — |
| Provider e-wallet nonaktif | `400` `NARA-4000` | `Top-up service for this e-wallet provider is currently inactive.` | `providerCode` |
| Nominal top-up di bawah minimum provider | `400` `NARA-4000` | `Top-up amount is below the provider minimum limit.` | `minAmount`, `requestedAmount` |
| Nominal top-up di atas maksimum provider | `400` `NARA-4000` | `Top-up amount exceeds the provider maximum limit.` | `maxAmount`, `requestedAmount` |
| Rekening sumber/opsi/intent tidak cocok dengan draf top-up | `400` `NARA-4000` | `... does not match the e-wallet top-up draft.` | — |

> Biaya top-up memakai `EWALLET_PROVIDERS.admin_fee` bila > 0, fallback `NARA_EWALLET_ADMIN_FEE`.

> Jawaban `MUTATION_QUERY` mengenali periode "hari ini", "kemarin", "minggu ini/lalu", "7/30 hari terakhir", dan "3 bulan terakhir" (selain bulan). Total tidak menghitung transaksi berstatus `FAILED`.

---

### G. wondr Wrapped (1 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/assistant/wrapped?period=YYYY-MM` | Bearer | Ringkasan 6-slide deterministik (`topCategory`, `topMerchant`, `peakHourPattern`, `topPartner`, `rpgSummary`, `personalityTagline`). Terbuka untuk semua user; `403` karena izin `allowWrappedAnalytics` hanya aktif jika `NARA_WRAPPED_CONSENT_GATE=true` |

---

### H. Gamification & Rewards (5 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/assistant/rewards` | Bearer | RPG Profile, daftar quests, badges, dan vouchers |
| `POST` | `/api/v1/assistant/quests/{questId}/accept` | Bearer | Aktifkan quest (`OFFERED` → `ACTIVE`) |
| `POST` | `/api/v1/assistant/quests/{questId}/claim` | Bearer | Klaim reward quest yang sudah memenuhi target |
| `POST` | `/api/v1/assistant/vouchers/{voucherId}/redeem` | Bearer | Tandai voucher sebagai `USED` |
| `PUT` | `/api/v1/assistant/profile/badges` | Bearer | Update maksimal 3 `pinnedBadgeIds` |

**Aturan periode quest** (semua dihitung backend, aplikasi cukup membaca `claimable` dan `status`):

| Kasus | Hasil |
|---|---|
| `accept` quest yang `expiresAt`-nya sudah lewat | `422` `NARA-4000` "Quest ini sudah berakhir dan tidak bisa diterima lagi." |
| `accept` quest `SPEND_CAP` | `currentSpend` diisi dari transaksi sukses kategori itu sejak quest diterbitkan (`created_at`), tidak pernah diturunkan. Menerima di hari terakhir tidak menghapus pengeluaran sebelumnya. |
| Progres dari transaksi setelah `expiresAt` | Tidak dihitung (`SPEND_CAP` maupun `ACTION_COUNT`) |
| `claim` `SPEND_CAP` sebelum `expiresAt` | `422` "Quest hemat baru bisa diklaim setelah periodenya berakhir (dd MMM yyyy)." |
| `claim` `SPEND_CAP` setelah `expiresAt` | Pengeluaran periode dihitung ulang dari `v_all_transactions`; `≤ targetLimit` → sukses, `>` → `422` "Pengeluaran sudah melebihi batas hemat quest ini." |
| `claim` `ACTION_COUNT` | Sukses bila `currentCount ≥ targetCount`, termasuk setelah `expiresAt` |
| `claim` kedua kali | `409` `NARA-4006` |
| `redeem` voucher yang `expiresAt`-nya lewat | `422` "Voucher ini sudah kedaluwarsa." |

**Field quest di `GET /rewards`** (juga di payload chat `QUEST_PROGRESS` / `SPENDING_ANOMALY`): `id, categoryCode, title, description, targetLimit, currentSpend, remainingDays, rewardBadgeTitle, rewardVoucherTitle, rewardDiscountAmount, status, questType, targetCount, currentCount, claimable`.

- `claimable` (boolean): `true` bila tombol Klaim akan berhasil sekarang.
- `status` bisa bernilai `EXPIRED` (hanya di response, tidak disimpan di DB): periode sudah lewat dan quest tidak bisa diklaim (belum diterima, melebihi batas, atau target tidak tercapai).
- Voucher: `status` bisa bernilai `EXPIRED` untuk voucher `AVAILABLE` yang sudah lewat masa berlaku; `expiryLabel` menjadi "Kedaluwarsa dd MMM yyyy".

---

### I. AI Privacy Vault — UU PDP (3 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/assistant/privacy` | Bearer | Status izin pemrosesan data AI (`allowAnomalyAnalysis`, `allowWrappedAnalytics`, `allowQuestPersonalization`) & audit trail |
| `PUT` | `/api/v1/assistant/privacy` | Bearer | Perbarui preferensi persetujuan privasi AI |
| `POST` | `/api/v1/assistant/privacy/clear-memory` | Bearer | Hapus memori percakapan asisten & catat audit |

---

### J. Web Admin Portal (21 Endpoint — Khusus `ROLE_ADMIN`)

Semua endpoint di bawah `/api/v1/admin/**` wajib token dengan role `ADMIN`. Role `CUSTOMER` mendapat `403 NARA-4004`.

**Pemetaan Halaman Portal → Endpoint**

| Halaman | Endpoint |
|---|---|
| Masuk | `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout` (lihat catatan J.8) |
| Beranda | `GET /admin/analytics/overview?period=`, `GET /admin/ai/routing-metrics?period=`, `GET /admin/audit/security-events?page=0&size=5` (aktivitas terbaru) |
| Bank & Transfer | `GET/POST /admin/banks`, `PUT /admin/banks/{bankCode}`, `GET /admin/transfer-methods`, `PUT /admin/transfer-methods/{methodCode}` |
| E-wallet | `GET/POST /admin/ewallet-providers`, `PUT /admin/ewallet-providers/{providerCode}` |
| Badge | `GET/POST /admin/badges`, `PUT /admin/badges/{badgeCode}` |
| Quest + terbitkan | `GET/POST /admin/quests`, `PUT /admin/quests/{id}`, `POST /admin/quests/{id}/publish` |
| Nasabah | `GET /admin/users`, `GET /admin/users/status-counts`, `PATCH /admin/users/{userId}/status` |
| Audit Trail | `GET /admin/audit/security-events` |

**Aturan umum master data:**
- Kode (`bankCode`, `providerCode`, `badgeCode`, `code` quest) unik dan **tidak bisa diubah** setelah dibuat. Kode duplikat → `409 NARA-4024`.
- **Tidak ada hapus.** Data dinonaktifkan lewat `isActive=false`.
- Setiap aksi tulis admin dicatat otomatis ke `SECURITY_EVENTS` (lihat J.7).
- Error validasi → `400 NARA-4000`. Error dari aturan bisnis menyertakan `details.field`. Data tidak ditemukan → `404 NARA-4019`.

#### J.1 Analytics & Audit (3 Endpoint — sudah ada, diperluas secara opsional)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/admin/analytics/overview?period=TODAY\|LAST_7_DAYS\|LAST_30_DAYS` | Bearer (`ADMIN`) | Statistik user, volume transaksi, quest, & top 5 kategori. `period` opsional. |
| `GET` | `/api/v1/admin/ai/routing-metrics?period=...` | Bearer (`ADMIN`) | Distribusi Tier-0 vs Tier-1/2 & rata-rata latensi. `period` opsional. |
| `GET` | `/api/v1/admin/audit/security-events?eventType=&userId=&limit=50&from=&to=&page=&size=` | Bearer (`ADMIN`) | Audit log keamanan append-only |

**Kompatibilitas:** tanpa parameter baru, respons ketiga endpoint ini **sama seperti sebelumnya**. Field baru hanya ditambahkan, tidak ada field lama yang berubah.

**Overview — field tambahan:**
- `period`: hanya muncul kalau `?period=` dikirim.
- `totalCustomers`: jumlah user role `CUSTOMER`.
- `customerGrowthPct`: % nasabah baru dalam periode dibanding jumlah sebelum periode. Hanya muncul kalau ada `period`.
- `lockedAccounts {total, pinLocked, accountLocked}`.
- `transactionVolume`, `transactionCount`: mengikuti periode, atau sepanjang waktu kalau tanpa `period`.
- `quests {active, claimed, activeTemplates, unpublishedTemplates}`.
- `volumeByCategory [{category, amount}]`: debit per kategori, mengikuti periode.
- `masterData {banks, ewallets, badges, quests: {active, inactive}}`.
- `newCatalogItemsToday`: jumlah bank, provider, badge, dan quest yang dibuat hari ini (WIB).

**Audit — mode paginasi:**
- Kirim `page` (0-based) untuk mengaktifkan paginasi. `size` default 50, maks 200. Metadata ada di field `pagination` envelope, dan `data` tetap berupa array.
- Tanpa `page`, perilaku lama berlaku: `limit` event terbaru.
- `from`/`to` menerima `YYYY-MM-DD` (hari WIB, `to` inklusif) atau timestamp ISO-8601.
- Field tambahan per item:
  - `actorName`: nama user pada `userId`.
  - `summary`: label singkat bahasa Indonesia.
  - `details`: `detailJson` yang sudah di-parse menjadi objek. Untuk aksi admin isinya `adminUserId` dan `changes {field: {from, to}}`.
- `detailJson` (string) tetap ada.

```json
// GET /api/v1/admin/audit/security-events?eventType=ADMIN_QUEST_PUBLISHED&page=0&size=20
{
  "success": true,
  "data": [
    {
      "id": 812,
      "userId": "usr_admin_01",
      "eventType": "ADMIN_QUEST_PUBLISHED",
      "ipAddress": null,
      "detailJson": "{\"adminUserId\":\"usr_admin_01\",\"questId\":\"qtpl_5f1c...\",\"code\":\"QST_HEMAT_KOPI\",\"publishedCount\":1250,\"skippedOptOutCount\":37,\"alreadyReceivedCount\":0}",
      "createdAt": "2026-12-08T10:15:00+07:00",
      "actorName": "Admin Operations BNI",
      "summary": "Admin menerbitkan quest",
      "details": { "adminUserId": "usr_admin_01", "questId": "qtpl_5f1c...", "code": "QST_HEMAT_KOPI", "publishedCount": 1250, "skippedOptOutCount": 37, "alreadyReceivedCount": 0 }
    }
  ],
  "pagination": { "page": 0, "size": 20, "totalElements": 1, "totalPages": 1, "hasNext": false, "hasPrevious": false },
  "timestamp": "2026-12-08T03:15:01Z"
}
```

#### J.2 Bank & Metode Transfer (5 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/admin/banks?q=&isActive=` | Bearer (`ADMIN`) | Daftar bank (cari kode/nama singkat/nama lengkap, filter aktif). Tanpa paginasi. |
| `POST` | `/api/v1/admin/banks` | Bearer (`ADMIN`) | Tambah bank (`201 Created`) |
| `PUT` | `/api/v1/admin/banks/{bankCode}` | Bearer (`ADMIN`) | Ubah bank / aktif-nonaktifkan |
| `GET` | `/api/v1/admin/transfer-methods` | Bearer (`ADMIN`) | Daftar metode transfer (`INTERNAL`, `BI_FAST`, `REALTIME_ONLINE`) |
| `PUT` | `/api/v1/admin/transfer-methods/{methodCode}` | Bearer (`ADMIN`) | Ubah `feeAmount`, `minAmount`, `maxAmount`, `isActive` |

**Validasi bank:**
- `bankCode` harus `^\d{3}$`.
- `bankName` maks 100 karakter, `shortName` maks 40.
- `bicCode` opsional, `^[A-Z0-9]{8}([A-Z0-9]{3})?$`.
- `supportsBiFast`, `supportsOnline`, dan `isActive` wajib diisi.
- **Bank home (`009`) tidak boleh dinonaktifkan** → `400 NARA-4000`.
- `isHomeBank` tidak bisa diatur dari API.

**Validasi metode transfer:** `feeAmount` 0–100.000, `minAmount`/`maxAmount` 1–1.000.000.000, dan `minAmount < maxAmount`.

```json
// POST /api/v1/admin/banks
{ "bankCode": "451", "bankName": "BANK SYARIAH INDONESIA", "shortName": "BSI", "bicCode": "BSMDIDJA",
  "supportsBiFast": true, "supportsOnline": true, "isActive": true }

// Response 201 Created → data
{ "bankCode": "451", "bankName": "BANK SYARIAH INDONESIA", "shortName": "BSI", "bicCode": "BSMDIDJA",
  "supportsBiFast": true, "supportsOnline": true, "isActive": true, "isHomeBank": false,
  "createdAt": "2026-12-08T10:00:00+07:00", "updatedAt": "2026-12-08T10:00:00+07:00" }
```

#### J.3 Provider E-wallet (3 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/admin/ewallet-providers` | Bearer (`ADMIN`) | Daftar provider + `linkedAccountCount` (akun nasabah yang tertaut) |
| `POST` | `/api/v1/admin/ewallet-providers` | Bearer (`ADMIN`) | Tambah provider (`201 Created`) |
| `PUT` | `/api/v1/admin/ewallet-providers/{providerCode}` | Bearer (`ADMIN`) | Ubah provider / aktif-nonaktifkan |

**Field:** `providerCode, providerName, adminFee, minTopupAmount, maxTopupAmount, aliasesCsv, brandColor, isActive, linkedAccountCount, createdAt, updatedAt`.

**Validasi:**
- `providerCode` harus `^[A-Z0-9_]{2,20}$`.
- `providerName` maks 40 karakter.
- `adminFee` 0–100.000.
- Nominal top-up 1–1.000.000.000, dengan min < max.
- `aliasesCsv` minimal 1 alias. Alias disimpan dalam huruf kecil, dirapikan, dan tanpa duplikat. Alias yang sudah dipakai provider lain → `409 NARA-4024`.
- `brandColor` harus `#RRGGBB` (disimpan dalam huruf besar).

#### J.4 Badge (3 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/admin/badges?tier=&includeInactive=false` | Bearer (`ADMIN`) | Daftar badge. Default hanya yang aktif. |
| `POST` | `/api/v1/admin/badges` | Bearer (`ADMIN`) | Tambah badge (`201 Created`) |
| `PUT` | `/api/v1/admin/badges/{badgeCode}` | Bearer (`ADMIN`) | Ubah badge / aktif-nonaktifkan |

**Field:** `badgeCode, title, description, iconKey, tier, category, defaultTarget, xpBonus, isActive, unlockedCount, createdAt, updatedAt`.

**Validasi:**
- `badgeCode` harus `^[A-Z][A-Z0-9_]{2,31}$`. Badge bawaan seed memakai kode huruf kecil, mis. `bdg_food`.
- `title` maks 40 karakter, `description` maks 160.
- `iconKey` salah satu dari `sparkles|trending|zap|utensils|shopping|users|ticket|award`.
- `tier` salah satu dari `BRONZE|SILVER|GOLD`.
- `category` salah satu dari `HEMAT|DISIPLIN|SOSIAL|GROWTH`.
- `defaultTarget` 1–1000.
- `xpBonus` 0–500, default 25.

Mengubah badge juga memperbarui judul, deskripsi, ikon, tier, dan kategori badge yang sudah dimiliki nasabah. Progresnya tidak berubah. `xpBonus` baru disimpan di master dan belum dipakai oleh alur klaim nasabah.

#### J.5 Quest + Terbitkan (4 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/admin/quests` | Bearer (`ADMIN`) | Daftar quest template + `stats {offered, active, claimed}` |
| `POST` | `/api/v1/admin/quests` | Bearer (`ADMIN`) | Buat quest template (`201 Created`, belum terbit: `publishedAt = null`) |
| `PUT` | `/api/v1/admin/quests/{id}` | Bearer (`ADMIN`) | Ubah template (`code` diabaikan). Quest yang sudah terkirim ke nasabah tidak berubah. |
| `POST` | `/api/v1/admin/quests/{id}/publish` | Bearer (`ADMIN`) | Terbitkan ke nasabah |

**Field:** `id, code, title, description, questType, categoryCode, targetLimit, targetCount, rewardBadgeCode, rewardVoucherTitle, rewardMerchantScope, rewardDiscountAmount, durationDays, isActive, publishedAt, stats, createdAt, updatedAt`.

**Validasi:**
- `code` harus `^QST_[A-Z0-9_]{2,40}$` (wajib saat create).
- `title` maks 60 karakter, `description` opsional maks 300.
- `questType` hanya `SPEND_CAP` atau `ACTION_COUNT`.
- `categoryCode` salah satu dari `FOOD_BEVERAGE|TRANSPORT|SHOPPING|TOPUP|OUTGOING_TRANSFER|ALL_HEALTHY|ALL`.
- `SPEND_CAP` wajib punya `targetLimit` Rp1.000–Rp100.000.000 dengan `targetCount = null`. `ACTION_COUNT` wajib punya `targetCount` 1–100 dengan `targetLimit = null`.
- `rewardBadgeCode` opsional, tapi kalau diisi harus badge yang aktif.
- **Voucher wajib diisi:** `rewardVoucherTitle` (maks 60 karakter) dan `rewardDiscountAmount` (1–1.000.000), karena klaim quest nasabah selalu menghasilkan voucher.
- `rewardMerchantScope` opsional maks 60. Untuk sekarang nilainya hanya disimpan di template; voucher hasil klaim tetap memakai scope standar.
- `durationDays` 1–365.

**Aturan terbitkan:**
- Quest nonaktif ditolak `400`.
- Quest dikirim sebagai `USER_QUESTS` berstatus `OFFERED` ke **semua nasabah `ACTIVE` yang mengizinkan personalisasi quest** (`allow_quest_personalization = 1`, atau belum punya baris consent).
- `expiresAt = waktu terbit + durationDays`.
- Nasabah yang sudah pernah menerima template ini dilewati, jadi aman diterbitkan ulang: penerbitan ulang hanya menjangkau nasabah baru.
- Kalau ada reward badge, badge itu juga diberikan ke nasabah dalam keadaan terkunci, supaya bisa terbuka saat quest diklaim.
- `ALL_HEALTHY` disimpan sebagai kategori wildcard `ALL` pada quest nasabah.

```json
// POST /api/v1/admin/quests/qtpl_5f1c.../publish → data
{ "publishedCount": 1250, "skippedOptOutCount": 37, "alreadyReceivedCount": 0 }
```

#### J.6 Nasabah (3 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/admin/users?q=&status=&role=&page=0&size=20` | Bearer (`ADMIN`) | Daftar pengguna (cari nama/email/ID). `status`: `ACTIVE\|LOCKED\|CLOSED\|PIN_LOCKED`. `role`: `ADMIN\|CUSTOMER`. `size` maks 100. |
| `GET` | `/api/v1/admin/users/status-counts` | Bearer (`ADMIN`) | `{ALL, ACTIVE, LOCKED, CLOSED, PIN_LOCKED}` untuk chip filter |
| `PATCH` | `/api/v1/admin/users/{userId}/status` | Bearer (`ADMIN`) | Ubah status akun dan/atau buka blokir PIN |

`PIN_LOCKED` bukan status akun. Nilainya dihitung dari `pinLockedUntil` yang masih berlaku. `lastLoginAt` adalah waktu sesi login terakhir.

```json
// GET /api/v1/admin/users?q=nara&page=0&size=20
{
  "success": true,
  "data": [
    { "id": "usr_01", "fullName": "Nara Pratama", "email": "nara.demo@example.com", "role": "CUSTOMER",
      "accountStatus": "ACTIVE", "pinLockedUntil": null, "lastLoginAt": "2026-12-08T09:12:00+07:00",
      "createdAt": "2026-11-20T08:00:00+07:00" }
  ],
  "pagination": { "page": 0, "size": 20, "totalElements": 1, "totalPages": 1, "hasNext": false, "hasPrevious": false },
  "timestamp": "2026-12-08T03:15:01Z"
}
```

**`PATCH /admin/users/{userId}/status`**
- Field lama `{ "status": "ACTIVE|LOCKED|CLOSED", "unlockPin": true }` **tetap berlaku**.
- Alias tambahan dari Web Admin: `accountStatus` (= `status`), `resetPinLockout` (= `unlockPin`), dan `reason` (opsional, 5–200 karakter, dicatat di audit).
- Minimal satu perubahan harus diminta, kalau tidak → `400`.
- Admin tidak bisa mengubah akunnya sendiri (`400`).
- Akun `ADMIN` lain tidak bisa diubah (`403 NARA-4004`).
- Status selain `ACTIVE` langsung mencabut semua sesi aktif user tersebut.

#### J.7 Event Audit Aksi Admin
| `eventType` | Pemicu |
|---|---|
| `ADMIN_BANK_CREATED` / `ADMIN_BANK_UPDATED` | Tambah / ubah bank |
| `ADMIN_TRANSFER_METHOD_UPDATED` | Ubah metode transfer |
| `ADMIN_EWALLET_CREATED` / `ADMIN_EWALLET_UPDATED` | Tambah / ubah provider e-wallet |
| `ADMIN_BADGE_CREATED` / `ADMIN_BADGE_UPDATED` | Tambah / ubah badge |
| `ADMIN_QUEST_CREATED` / `ADMIN_QUEST_UPDATED` / `ADMIN_QUEST_PUBLISHED` | Buat / ubah / terbitkan quest |
| `ADMIN_STATUS_UPDATED` | Ubah status nasabah / buka blokir PIN. Event ini dicatat pada `userId` nasabah target, dan `details.adminUserId` berisi admin pelaku. |

#### J.8 Catatan Integrasi untuk Tim Web Admin (FE)
Backend memakai konvensi yang sama dengan seluruh API NARA. Ada beberapa hal yang berbeda dari asumsi di `src/api/types.ts` FE:

| Topik | Kontrak backend |
|---|---|
| Login | `POST /auth/login` body `{ "email", "pin", "deviceId" }` (bukan `identifier`). `deviceId` boleh diisi nilai header `X-Device-Id` portal. Respons `user` = `{id, fullName, displayName, initials, poin, role}` tanpa `email`. Cek `user.role === "ADMIN"` di FE; login akun CUSTOMER tetap sukses di backend. |
| Paginasi | Di field envelope `pagination {page, size, totalElements, totalPages, hasNext, hasPrevious}`. `data` berupa array, **bukan** `data.items`. |
| Kode error | `error.errorCode` berformat `NARA-xxxx`. Pemetaan: `NARA-4000` validasi (`validationErrors[]` per field atau `details.field`), `NARA-4004` role ditolak, `NARA-4019` tidak ditemukan, `NARA-4024` kode/alias duplikat, `NARA-4002`/`NARA-4017` token. |
| Korelasi | Envelope memakai `timestamp` dan `error.traceId`, bukan `requestId`. |
| Routing metrics | Nama tier: `TIER_0_GATEWAY`, `TIER_1_SLM`, `TIER_2_LLM`. Field per tier: `routingTier, requestCount, avgLatencyMs, sharePct`. |
| Nama field nasabah | Status akun di respons list = `accountStatus`. Respons PATCH tetap `{userId, status, pinUnlocked}`. |
| Quest | Status terbit dibaca dari `publishedAt` (`null` = draft). Voucher reward wajib diisi. |
| Belum tersedia | Ekspor CSV audit; trend/time-series dashboard. |

---

### K. Prototype Compatibility (5 Endpoint)
| Method | Path | Auth | Ringkasan |
|---|---|---|---|
| `GET` | `/api/v1/assistant/recurring` | Bearer | Mengembalikan list kosong `[]` |
| `POST` | `/api/v1/assistant/recurring` | Bearer | *Deprecated stub* → `503 NARA-5001` |
| `POST` | `/api/v1/assistant/split-bill` | Bearer | *Deprecated stub* → `503 NARA-5001` |
| `POST` | `/api/v1/assistant/split-bill/scan-receipt` | Bearer | *Deprecated stub* → `503 NARA-5001` |
| `POST` | `/api/v1/qris/pay` | Bearer | *Deprecated stub* → `503 NARA-5001` |

---

## 7. Kredensial Demo & Cara Menguji

| Role | Email | PIN |
|---|---|---|
| `CUSTOMER` | `nara.demo@example.com` | `123456` |
| `ADMIN` | `admin.bni@example.com` | `654321` |

1. **Swagger UI Interaktif:** Jalankan server (`./mvnw spring-boot:run`), buka `http://localhost:8080/swagger-ui.html`, panggil `POST /api/v1/auth/login`, salin `data.accessToken`, lalu klik tombol **Authorize** dan masukkan token JWT tersebut.
2. **Import OpenAPI / Postman:** Import [openapi.yaml](./openapi.yaml) ke Swagger Editor / Insomnia / Postman, atau langsung gunakan [NARA_ALP_Postman_Collection.json](./NARA_ALP_Postman_Collection.json).
