# Menjalankan Database Lokal (Docker Compose)

Database: **Oracle Database 23ai Free** (`gvenzl/oracle-free:23.26.4-slim`), PDB `FREEPDB1`, user aplikasi `NARA_APP`.
Skema dibuat oleh **Flyway** saat backend start (`V1`–`V6`, plus seed demo `R__demo_seed.sql` di profile `dev`), jadi tidak ada init script SQL di container.

## 1. Setup pertama kali

```bash
cd nara-services
cp .env.example .env          # ganti ORACLE_SYS_PASSWORD (dan ORACLE_PASSWORD bila perlu)
docker compose up -d
docker compose ps             # tunggu STATUS = healthy (pertama kali ±1–3 menit)
```

Pastikan `.env` ada di `.gitignore`. Hanya `.env.example` yang di-commit.

## 2. Jalankan backend

```bash
./mvnw spring-boot:run
```

Spring Boot membaca `.env` otomatis (`spring.config.import: optional:file:.env[.properties]`) saat dijalankan dari root repo, baik lewat `./mvnw` maupun IDE. Format `KEY=VALUE` tanpa tanda kutip. File yang tidak ada diabaikan, dan variabel environment asli tetap menang (server/Docker). Tidak perlu lagi mengekspor `.env` ke shell.

Akun demo dari seed: email `nara.demo@example.com`, PIN `123456`. Swagger UI: `http://localhost:8080/swagger-ui.html`.

Setelah database direset, semua sesi login dan pendaftaran biometrik ikut hilang. Di HP, login sekali dengan PIN lalu aktifkan biometrik lagi (error `BIOMETRIC_DEVICE_NOT_ENROLLED` sebelum itu wajar).

## 3. Koneksi manual (DBeaver / SQL Developer / IntelliJ)

| Field | Nilai |
|---|---|
| Host | `localhost` |
| Port | `1521` (atau `ORACLE_PORT`) |
| Service name | `FREEPDB1` |
| User / Password | `NARA_APP` / nilai `ORACLE_PASSWORD` |
| JDBC URL | `jdbc:oracle:thin:@//localhost:1521/FREEPDB1` |

SQL*Plus dari dalam container:

```bash
docker compose exec oracle-db sqlplus NARA_APP/"<password>"@FREEPDB1
```

## 4. Perintah harian

| Tujuan | Perintah |
|---|---|
| Stop (data tetap) | `docker compose stop` |
| Lihat log | `docker compose logs -f oracle-db` |
| Reset total (hapus semua data, skema dibuat ulang oleh Flyway) | `docker compose down -v`, lalu `docker compose up -d` dan jalankan backend lagi |
| Upgrade versi image | ubah `ORACLE_IMAGE_TAG` di `.env`, lalu `docker compose pull && docker compose up -d` |

## Catatan best practice yang diterapkan

- Tag image di-pin ke versi patch ringan (`23.26.4-slim`, tanpa komponen non-relasional), bukan `latest` (opsi `23.26.4-slim-faststart` tersedia di `.env` bila ingin cold-start lebih cepat).
- Data di named volume `nara-oracle-data` (aman dari `docker compose down` tanpa `-v`).
- Kredensial dari `.env` (wajib diisi; compose gagal dengan pesan jelas bila kosong), tidak hard-code.
- Port hanya di-bind ke `127.0.0.1`, tidak terbuka ke jaringan.
- Healthcheck bawaan image dengan interval `30s` + `start_period` untuk inisialisasi pertama.
- Batas resource ringan sesuai kebutuhan minimum Oracle Free (`1.5` CPU, `2.5 GB` RAM dengan `shm_size: 1g`, dapat disesuaikan via `ORACLE_CPU_LIMIT` / `ORACLE_MEMORY_LIMIT` / `ORACLE_SHM_SIZE` di `.env`), rotasi log, `restart: unless-stopped`, dan `stop_grace_period` agar shutdown bersih.
- Password `ORACLE_*`/`APP_USER*` hanya dibaca saat inisialisasi pertama. Untuk mengganti password setelahnya, pakai `ALTER USER` atau reset volume.
