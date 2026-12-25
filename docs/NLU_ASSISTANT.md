# NLU Asisten NARA: cara kerja, konteks, dan evaluasi

Dokumen ini menjelaskan perubahan pada pipeline NLU asisten (`POST /api/v1/assistant/chat`): toleransi typo,
konteks multi-turn, konfirmasi nama penerima, parser nominal, routing model, dan cara mengevaluasi/melatih ulang.

## 1. Alur pesan

```
pesan -> PromptGuardrail -> edge case -> Tier-0 (regex + typo)  -> [routing model] -> sesi/konteks -> slot transfer yang kurang -> pencari menu -> model fallback (ONNX lokal; LLM cloud nonaktif)
```

1. **PromptGuardrail**: menolak pesan kosong, tanpa kata, gibberish, dan injeksi prompt. Penolakan dicatat sebagai `TIER_0_GATEWAY` (`guardrail-pre-v1`).
1. **Edge case** (`ConversationEdgeCases`, bagian 15): batal, komplain, jadwal, beberapa nominal, dan basa-basi dijawab sebelum Tier-0 dan model.
2. **Tier-0** (`Tier0IndonesianParser`): regex deterministik. Sebelum regex, `normalizeTypos` memperbaiki typo kata kunci.
3. **Routing model** (`NluRoutingPolicy`, bagian 5): model ONNX boleh mengoreksi Tier-0 yang lemah.
4. **Konteks sesi** (bagian 3 dan 4): revisi draft dan konfirmasi nama.
4. **Slot transfer yang kurang** (bagian 15a): melanjutkan transfer yang baru saja ditanyakan nominal atau penerimanya.
4. **Pencari menu**: pesan yang masih `UNKNOWN` dicocokkan ke katalog menu app (lihat paragraf di bawah). Bila cocok, model fallback tidak dipanggil.
5. **Model fallback = ONNX** (`AiProviderRouter.activeLlmProvider()`, dengan konfigurasi aktif mengembalikan `OnnxLocalNluProvider`): bila pesan masih `UNKNOWN` dan lebih dari satu kata, model IndoBERT INT8 mengklasifikasi 6 label dengan gerbang ganda confidence 0.60 dan margin 0.20 (hasil kalibrasi; lihat bagian 14). Kalau model ragu atau memilih kelas OOS, jawabannya `OUT_OF_SCOPE` (tidak menebak). Pesan satu kata atau model yang tidak termuat → `GENERAL_HELP`. Dicatat `TIER_1_SLM`, `onnx-bert-v1`.
6. **LLM cloud (nonaktif)**: hanya dipakai bila `NARA_AI_PROVIDER` diganti ke `openai-compatible`/`gemini`, atau bila ONNX gagal dimuat **dan** `NARA_AI_CLOUD_FALLBACK_ENABLED=true`. Kalau dinyalakan, pesan diredaksi dulu (bagian 12).

Apa pun modelnya (ONNX atau LLM), outputnya tidak dipercaya begitu saja: `period` yang bukan `YYYY-MM` dibuang, `categoryCode` di luar katalog dibuang, dan `amount` dibuang bila pesan tidak menyebut nominal. Balasan ke pengguna tetap dari template.

**Konfigurasi aktif (default `.env`):** `NARA_AI_PROVIDER=onnx-local`, `NARA_AI_CLOUD_FALLBACK_ENABLED=false`, `NARA_AI_ONNX_ROUTING_MODE=ask`. Artinya **LLM cloud tidak pernah dipanggil**: model fallback untuk pesan `UNKNOWN` adalah ONNX IndoBERT lokal (`TIER_1_SLM`), dan ONNX pada pesan yang sudah dikenali Tier-0 membuat NARA bertanya balik bila pendapatnya berbeda (bagian 6), dan perbedaannya dicatat di log `NLU_ROUTING_DISAGREEMENT`. Kode provider LLM (OpenAI-compatible, Gemini) tetap ada dan bisa dinyalakan lewat `.env` (lihat bagian 9). Satu-satunya layanan cloud yang aktif adalah STT untuk voice (Groq Whisper).

Urutan ini diimplementasikan di `AssistantIntentResolver`; `AssistantService` hanya mengorkestrasi dan membuka transaksi DB pendek **setelah** intent selesai di-resolve (tidak ada panggilan model di dalam transaksi).

**Pencari menu (`NAVIGATION`).** Bila pesan bukan transfer/top-up/mutasi/anomali/quest dan bukan lanjutan draf, `AssistantMenuShortcutEnum` mencocokkan kata kunci (regex, tanpa LLM, akhiran -ku/-mu/-nya diterima) ke menu yang sudah ada di app: Kartu Kredit, Rekening Saya, Portofolio, Dana Pensiun, Riwayat Transaksi, Rekap Keuangan, Pengaturan Rekap, Scan QRIS, Tambah Penerima, Daftar Penerima, Rewards & Poin, wondr Wrapped, Profil Sahabat. Balasan berisi maks. 3 tombol (`payload.kind = NAVIGATION`, `shortcuts[{id,label}]`); app memetakan `id` ke layar dan tidak pernah pindah layar otomatis. Menu "Segera hadir" (TapCash, Bayar & Beli, Virtual Account, Transfer Luar Negeri, Lifestyle) dijawab jujur "belum tersedia" tanpa tombol. Read-only: saldo tidak ditampilkan di chat. Dicatat sebagai `detected_action = NAVIGATE`, `outcome_code = NAVIGATION`, `TIER_0_GATEWAY` (tanpa migrasi).

**Batas input.** `message` maks 500 karakter; `sessionId`, `preferredSourceAccountId`, `selectedOptionId` maks 64 karakter (lebih → 400). Rate limit per pengguna: chat 30/menit, voice 10/menit (lebih → 429).

## 2. Toleransi typo

- `FuzzyMatchUtil` memakai jarak OSA (Damerau): tukar huruf ("trasnfer") dihitung 1 kesalahan.
- Token dikoreksi hanya bila: >= 4 huruf, bukan kata kunci, **bukan kata Indonesia sah**, bukan slot penerima (setelah `ke/buat/untuk/kepada`), huruf pertama sama, dan tepat satu kata kunci dalam jarak 1 (2 untuk token >= 9 huruf).
- Daftar kata sah: `src/main/resources/nlu/known-words.txt` (~19 ribu kata dari vocab IndoBERT; dibuat oleh `nlp-training/export_known_words.py`). Ini mencegah "tabungan" menjadi "patungan" atau "beberapa" menjadi "berapa".
- Nama penerima dicocokkan fuzzy oleh `RecipientSlotResolver`, tetapi hasil fuzzy **tidak pernah langsung membuat draft** (bagian 4).
- Model dilatih dengan augmentasi typo (hanya pada split latih).

## 3. Konteks: revisi draft transfer

Contoh: "Transfer ke andi 200k" lalu "jadinya 500k aja deh" mengubah draft aktif.

- `TransferFollowUpService` mencari draft aktif di sesi yang sama (`TRANSFER_DRAFTS`, view `v_transfer_draft_state`, umur 5 menit). `TransferFollowUpParser` membaca isi pesan lanjutan (ya/tidak, nama kandidat, revisi relatif).
- Pesan lanjutan dapat mengganti nominal, penerima, atau sumber rekening. Pesan hanya-nominal ("300k aja") dianggap revisi dan tidak dibelokkan ke top-up.
- Draft lama di sesi itu dibatalkan (`CANCELLED`); eksekusi draft yang dibatalkan ditolak dengan `DRAFT_EXPIRED`.
- Draf **top-up** juga bisa direvisi nominalnya: "isi gopay 50rb" lalu "jadi 70rb" membuat draf GoPay Rp70.000. Sebelum 23 Des 2026, balasan itu membuka pilihan e-wallet (`TransferFollowUpService.findPendingTransferSlot` kini membaca log `TOPUP_BILL_INTENT` yang masih segar).
- Konteks **terbatas pada `sessionId` yang sama**; klien harus memakai `sessionId` yang stabil per percakapan.

## 4. Konfirmasi nama penerima yang typo

Jika nama tidak ada di kontak tetapi mirip (mis. "rino" vs "rina"), asisten bertanya:
"Tidak ada nama rino di kontak kamu, apa yang mungkin kamu maksud rina?"

- Respons memakai `intent: DISAMBIGUATION` (dipakai juga untuk saran), log outcome `RECIPIENT_SUGGESTION`.
- Balasan "ya/iya/betul" memilih kandidat; "bukan/tidak" menolak; menyebut nama kandidat memilihnya; `selectedOptionId` juga diterima.
- Draft baru dibuat **setelah** konfirmasi.

## 5. Parser nominal

`IndonesianNumberParser` menghitung angka lisan secara kompositional: "dua ratus lima puluh ribu" = 250.000, "seratus lima puluh ribu" = 150.000, "dua puluh lima ribu", "lima belas ribu", "dua juta lima ratus ribu", "setengah juta", serta slang `gopek` (500.000), `cepek` (100.000), `gocap` (50.000), `seceng` (1.000), `noceng` (2.000), `goceng` (5.000), `ceban` (10.000), `goban` (50.000). Susunan tidak masuk akal atau beberapa nominal berbeda dalam satu pesan (angka lisan maupun digit) menghasilkan `null` (asisten meminta klarifikasi, tidak menebak), kecuali pesannya revisi: "dari 200rb jadi 500rb", "gak jadi 200rb, 500rb aja", dan "bukan 200rb tapi 300rb" berarti nominal yang baru. Nominal setelah "sisa", "tinggal", atau "saldo" dianggap konteks ("saldo ovo cuma sisa seribu, isi 100rb" = 100.000), dan nomor 10 digit atau lebih dianggap nomor rekening/HP bila ada nominal lain. Rentang kata angka juga dibuang dari kandidat nama penerima. Kata angka yang tersambung karena STT ("limapuluh ribu", "duaratus ribu") dipecah dulu (`splitJoinedNumberWord`), hanya bila seluruh kata tersusun dari kata angka.

Nama penerima tidak ikut membawa keperluan: "ke siti 50rb buat bayar utang" dan "kirim siti 50rb untuk jajan" → penerima "siti". "buat/untuk" hanya dianggap penanda penerima bila langsung setelah kata kerja ("transfer 50rb buat siti"). Satu huruf ("ke s 50rb") tidak dianggap nama, jadi asisten bertanya penerimanya.

## 6. Routing model atas Tier-0

Tier-0 diperketat: `berapa` atau `cek` saja tidak lagi memicu kueri mutasi; harus ada konteks keuangan. `bayar` bukan lagi kata kerja top-up.

`NluRoutingPolicy` memutuskan, dari hasil Tier-0 dan satu kali inferensi ONNX:

| Keadaan | Keputusan |
|---|---|
| Perintah Tier-0 lengkap (transfer dengan penerima dan nominal; top-up dengan e-wallet disebut) | Tidak pernah diubah |
| Model yakin (lolos gerbang) pada label domain lain | Ganti aksi Tier-0 |
| Model memprediksi OUT_OF_SCOPE dengan p1 >= 0.90 | Tolak sebagai di luar cakupan, kecuali tiga kasus di bawah |
| Pertanyaan riwayat transfer ("kapan terakhir gw transfer ke andi") | Tidak pernah ditolak model; jawabannya hanya-baca |
| Transfer dengan penerima satu kata tanpa nominal ("kirim ke yoga") | Tidak ditolak model. Daftar kontak yang memutuskan: nama tidak dikenal dijawab "tidak ditemukan", dan tanpa nominal tidak ada draf |
| Top-up yang menyebut e-wallet dari `EWALLET_PROVIDERS` (aktif atau tidak, mis. "isi dana") | Dianggap perintah lengkap, jadi pengguna mendapat jawaban "DANA belum didukung", bukan OOS |
| Model ragu / error / tidak tersedia | Pakai Tier-0 |
| Tier-0 = SPLIT_BILL atau RECURRING | Hanya boleh ditolak, tidak diganti |

Sejak model `36c4f3dd`, tebakan Quest juga boleh ditolak ("voucher hotel di bali murah", "progres skripsiku mandek"). Di semua kumpulan uji (tanpa data latih), model menolak 10 dari 10 kalimat luar topik yang berkata kunci Quest dan 0 dari 106 pertanyaan Quest asli. **Model `2.0` ke bawah masih salah menolak Quest santai** ("klaim hadiah tantangan hemat gimana caranya" OOS 0.99), jadi jangan kembali ke model itu tanpa mengembalikan pengecualian Quest di `NluRoutingPolicy`. `NluRoutingPolicyTest` menjaga lima kalimat Quest santai.

**Patungan ke satu orang.** "operin gocap ke bagus buat patungan galon" dibaca Tier-0 sebagai transfer, bukan split bill: ada kata patungan/split bill, tepat satu nama setelah "ke", dan ada nominal atau kata kerja transfer. Bila menyebut beberapa orang, jumlah orang, atau "bagi/dibagi", tetap split bill.

Mode (`NARA_AI_ONNX_ROUTING_MODE`, **`ask`** di `.env.example`; wajib diset di `.env` karena `application.yml` tidak punya nilai default, dan nilai kosong atau tidak dikenal dibaca `shadow`):

- `off`: perilaku lama (model hanya saat Tier-0 `UNKNOWN`).
- `shadow`: perbedaan hanya di-log (`NLU_ROUTING_DISAGREEMENT`, WARN, pesan tersensor); jawaban tidak berubah.
- `ask`: bila model yakin pada label domain lain, NARA bertanya, kecuali bila kedua tafsiran hanya menampilkan data (mutasi, cek boros, Quest): di situ model langsung diikuti (`NluRoutingPolicy.needsUserChoice`). Bila model yakin pesannya di luar topik (OOS, p1 >= 0.90, di luar pengecualian di atas), tebakan kata kunci dibuang dan pesan diproses seperti `UNKNOWN`: lanjutan draf, FAQ, dan menu tetap dicoba dulu, baru dijawab "di luar layanan". Contoh: "boros bensin motor matic kenapa ya".
- `enforce`: keputusan dijalankan.

**Tanya balik (`ask`).** Bila Tier-0 membaca transfer dan model membaca mutasi (atau sebaliknya), NARA membalas "Maksud kamu mau transfer uang atau lihat mutasi?" (`CLARIFICATION`, dicatat dengan `outcome_code = ROUTING_CLARIFICATION`, tanpa migrasi). Pilihan dan kata jawabannya ada di `RoutingChoiceEnum`.

- Jawaban harus berupa pilihannya saja ("mutasi", "mutasi aja", "transfer") dan datang dalam 5 menit. Pesan asal diambil dari `message_redacted` lalu slotnya dibaca ulang untuk intent yang dipilih.
- Pesan lain, termasuk "mutasi bulan lalu", diproses sebagai pesan baru.
- Perintah lengkap dan lanjutan draf aktif tidak pernah ditanya. Transfer dan top-up tetap berhenti di draf + Konfirmasi + PIN.
- Alasannya: skor model tidak menandai kesalahan (di ujian buta, hampir semua tebakan yang salah punya p1 >= 0.90), sedangkan perbedaan pendapat parser dan model menandainya.

- Mutasi, cek boros, dan Quest tidak ditanyakan karena salah tafsir di antara ketiganya tidak memindahkan uang. Di semua kumpulan uji (tanpa data latih), model benar di 57 dari 60 perbedaan jenis ini. Tiga yang salah menampilkan analisis atau Quest padahal yang diminta mutasi, mis. "transaksi paling baru apa ya".

**Pertanyaan riwayat.** Kalimat yang memuat kata transfer/top-up/bayar tetapi menanyakan yang sudah terjadi ("riwayat transfer", "kapan terakhir", "berapa kali", "siapa aja yang kirim ke aku", "transfer masuk") langsung dibaca Tier-0 sebagai mutasi, kecuali ada nominalnya. Arah dan nama ikut dipakai: "riwayat transfer ke siti" hanya menghitung uang keluar ke Siti, dan "transfer masuk" menghitung `INCOMING_TRANSFER`. Kata keluarga ("mama", "adik") tidak dipakai sebagai nama karena mutasi menyimpan nama pemilik rekening. Pertanyaan "terakhir" tanpa periode memakai 12 bulan terakhir dan menyebut transaksi terbarunya.

Hasil replay mode `ask` dengan model `36c4f3dd` (`RoutingReplayTest`, 25 Des 2026, laporan di `target/routing-replay*.txt`). "Benar" berarti langsung benar tanpa bertanya:

| Kumpulan kalimat | In-domain benar | Salah baca tetapi ditanya balik | OOS bocor menjadi aksi (`off` → `ask`) |
|---|---|---|---|
| Validasi (754) | 591/601 | 6 | 34/153 → 6/153 |
| Ujian buta `blind_ai` (87) | 58/59 | 0 | 12/28 → 2/28 |
| Ujian buta `persona_*` (58) | 46/46 | 0 | 1/12 → 0/12 |
| **Ujian buta `blind_tim` (57), kalimat tim** | **33/45** saat pertama diukur; 35/45 setelah perbaikan di bawah | 1 | 1/12 → 1/12 |

Dua kalimat `blind_ai` tentang riwayat transfer dipakai sebagai contoh saat menulis aturan di atas, dan tiga kalimat patungan (1 `blind_ai`, 2 `persona_*`) menjadi alasan aturan patungan. Aturan Quest dan hanya-baca juga dipilih setelah melihat kesalahan di kumpulan ini. Jadi angka ketiga baris pertama bukan lagi ujian yang benar-benar buta.

Angka pertama `blind_tim` (33/45) diukur sebelum ada aturan atau data latih yang dibuat darinya, jadi angka itulah yang paling mendekati nasabah sungguhan. Setelah itu aturan di bawah ditulis dari kesalahannya, jadi kumpulan ini juga tidak buta lagi. Saat pertama diukur, mode `off` benar 35/45: sebagian selisihnya kalimat "gimana caranya" dan "batalin" yang dilabeli TRANSFER oleh tim, sedangkan dataset melabeli pembatalan sebagai OUT_OF_SCOPE.

**Pertanyaan tentang layanan** (`AssistantIntentResolver.resolveServiceInfo`, sebelum Tier-0). Tanpa nominal, "biaya transfer ke bank lain berapa" dijawab dari `TRANSFER_METHODS`, "minimal isi gopay berapa" dari `EWALLET_PROVIDERS`, dan "cara transfer gimana" dari FAQ. Draf aktif tidak berubah. Dulu "bank lain" dicari sebagai nama kontak.

**Kata Quest.** "voucher", "misi", "lencana", dan sejenisnya tidak diganti model menjadi mutasi atau cek boros ("voucher buat belanja"), tetapi tetap boleh ditolak sebagai luar topik.

**E-wallet orang lain.** "isi gopay istriku 50rb", "gopay ke dewi", atau nomor HP yang bukan e-wallet tertaut tidak lagi dibuatkan draf ke nomor pengguna sendiri. Batasnya: "gopay siti" tanpa "ke" belum dikenali; drafnya tetap menampilkan nomor pengguna.

## 7. Evaluasi dan latih ulang

Dari `nlp-training/` (lihat juga `nlp-training/README.md`):

```bash
uv run prepare_dataset.py                 # split 80/20 + augmentasi typo (split latih saja)
uv run train_and_export_onnx.py           # latih, ekspor INT8, evaluasi
uv run train_and_export_onnx.py --cv 5 --epochs 3   # cross-validation + audit label
uv run export_known_words.py              # segarkan known-words.txt bila vocab berubah
```

- **Holdout** `eval/holdout.jsonl` (220 kalimat tulisan tangan: nominal lisan, typo, OOS berkata kunci bank, campuran Inggris, gaya STT). Tidak pernah dilatih; `prepare_dataset.py` gagal bila ada kebocoran. Hasil di `eval_report.json` (`holdout_metrics`, `holdout_errors`).
- **CV**: `data/cv_report_aug<N>.json` (rata-rata +/- std) dan `data/cv_label_audit_aug<N>.txt` (baris yang paling sering salah; periksa label yang keliru).
- Syarat tanpa regresi: typo probes 19/19, unseen probes 19/19, dan holdout tidak lebih buruk dari model sebelumnya **pada holdout yang sama**. Target lama (akurasi validasi >= 99%, OOS FPR 0) tidak dipenuhi model `1.0` maupun `2.0`, jadi dibandingkan relatif.

**Model terpasang sejak 25 Des 2026: seed 42 (`36c4f3dd`).** Dilatih dengan tambahan 152 kalimat mutasi sehari-hari dan OOS menjebak (`eval/candidates_mutasi.csv`; dataset 3.952 baris), tiga seed. Model saja, gerbang 0.60 / 0.20; "benar" = in-domain, "bocor" = OOS yang diterima:

| Kumpulan kalimat | Sebelumnya (`9fabaf2e`) | Seed 42 (terpasang) | Seed 43 | Seed 44 |
|---|---|---|---|---|
| Holdout lama (220) | 152/152, bocor 0/68 | 151, bocor 1 | 150, bocor 1 | 151, bocor 0 |
| Holdout aneh (90) | 72/75, bocor 0/15 | 73, bocor 0 | 74, bocor 0 | 73, bocor 0 |
| Ujian buta `blind_ai` (87) | 53/59, bocor 2/28 | 57, bocor 2 | 58, bocor 1 | 56, bocor 2 |
| Ujian buta `persona_*` (58) | 45/46, bocor 0/12 | 46, bocor 0 | 46, bocor 0 | 46, bocor 0 |
| Mutasi di `blind_ai` | 7/12 | 11/12 | 12/12 | 11/12 |

Test gerbang lulus untuk ketiganya. Seed 42 dipilih dari hasil validasi, bukan dari ujian buta. Aturan "tidak lebih buruk di holdout lama" sengaja dilonggarkan untuk 2 kalimat: "uang aku raib setelah transfer" sudah ditangkap aturan keluhan sebelum model, dan "pengen evaluasi keuangan pribadi nih … tampilkan mutasi minggu ini" kini dibaca SPENDING_ANOMALY oleh model, berbeda dari Tier-0, jadi NARA menampilkan analisis pengeluaran. Model saja juga membaca "kasih aku pinjaman 5 juta" sebagai TRANSFER, tetapi di chat kalimat itu ditangkap pencari menu lebih dulu.

Model ini dirilis sebagai **`2.1`** di GitHub Release; `model.sha256`, `labels.json`, dan `eval_report.json` di repo menjelaskan file yang sama. Model `2.0` tidak pernah diunggah. Selisih `temperature` kecil (0.613 → 0.642); gerbang tetap 0.60 / 0.20.

**Model `2.0` (23 Des 2026).** Dilatih ulang dengan 64 kalimat berlabel dari probe chat (`eval/candidates_probe.csv`; dataset 711 baris, holdout 208). Dibandingkan pada holdout dan gerbang yang sama (p1 >= 0.60, margin >= 0.20):

| | `1.0` | `2.0` |
|---|---|---|
| In-domain benar | 138/141 | 136/141 |
| OOS lolos sebagai perintah bank | 16/67 | 4/67 |
| Probe baru (26 kalimat di luar data latih) | 18/26, 6 salah dengan p1 >= 0.90 | 25/26, 0 salah yakin |
| Latency CPU p50 / p95 | 31 / 41 ms | 43 / 106 ms (diukur saat laptop sibuk) |

Yang membaik: "kirim salam/foto/pesan ke X" kini OOS (dulu TRANSFER ~1.00), "tf dina 50rb" kini TRANSFER (dulu TOPUP). Kompromi: "transfer angin", "transfer semangat" kini dibaca TRANSFER, jadi dijawab "kontak tidak ditemukan", bukan OOS. Tidak ada draf yang dibuat. Percobaan pertama memberi label OOS pada "transfer bunga/bintang" tanpa nominal; model lalu menolak "transfer cakra" sebagai OOS dan memutus koreksi "maksudnya siti", jadi label ambigu itu dibuang. Kata yang bisa jadi nama tidak boleh diberi label OOS.
- Tes tanpa model akan di-skip otomatis (`Assumptions`).

### 7a. Menguji model secara langsung

1. **Lewat chat.** Kirim kalimat ke `POST /api/v1/assistant/chat` (app, Postman, atau curl), lalu lihat siapa yang memutuskan:

   ```sql
   SELECT routing_tier, nlu_model_version, detected_action, outcome_code, message_redacted
   FROM ASSISTANT_INTENT_LOGS ORDER BY created_at DESC FETCH FIRST 20 ROWS ONLY;
   ```

   `TIER_1_SLM` / `onnx-bert-v1` berarti model yang memutuskan; `TIER_0_GATEWAY` / `tier0-regex-v1` berarti parser. Pakai kalimat santai tanpa kata kunci regex ("transfer", "mutasi", "isi gopay"), karena kata kunci membuat Tier-0 menang lebih dulu. Contoh yang diputuskan model (22 Des 2026): "kemarin aku abis duit buat apa aja" → `MUTATION_QUERY`, "saldo dompet digital ku tipis nih" → `TOPUP_EWALLET`, "pinjem dulu seratus" → `TRANSFER`, "resep nasi goreng enak gimana" → `OUT_OF_SCOPE`.
2. **Unit test model saja** (tanpa server dan Oracle): `./mvnw -Dtest=OnnxLocalNluProviderTest test`. Test memuat `model.quant.onnx` sungguhan; tambahkan `provider.extractIntent("...")` untuk mencoba kalimat lain.
3. **Penilaian saat Tier-0 menang.** Cari `NLU_ROUTING_DISAGREEMENT` di log backend (semua mode kecuali `off`). Untuk melihat model benar-benar mengoreksi Tier-0, jalankan dengan `NARA_AI_ONNX_ROUTING_MODE=enforce` lalu kembalikan ke `ask`. Ringkasan per tier: `GET /api/v1/admin/ai/routing-metrics`.

## 8. Distribusi model

`model.quant.onnx` (~125 MB) tidak masuk git (batas GitHub 100 MB). Tim mengunduhnya dengan `scripts/fetch-model.sh` (Windows: `scripts/fetch-model.ps1`) dari GitHub Release `2.1` (ganti tag lewat `NARA_MODEL_TAG`; model lama tetap di `1.0`, tetapi hanya lolos cek dengan `model.sha256` miliknya); integritas dicek dengan `models/nara-intent-onnx/model.sha256`. Setelah melatih ulang: unggah ke Release baru, perbarui tag di skrip dan `model.sha256`.

## 9. Variabel lingkungan

| Variabel | Nilai di `.env.example` | Fungsi |
|---|---|---|
| `NARA_AI_PROVIDER` | `onnx-local` | Penyedia NLU |
| `NARA_AI_ONNX_ROUTING_MODE` | `ask` | `off` / `shadow` / `ask` / `enforce` |
| `NARA_AI_ONNX_CONFIDENCE_THRESHOLD` | `0.60` | Gerbang confidence model (dulu 0.78) |
| `NARA_AI_ONNX_MARGIN_THRESHOLD` | `0.20` | Gerbang margin top-1 vs top-2 (dulu 0.25) |

## 10. Perubahan kontrak API

- `intent: DISAMBIGUATION` kini juga dipakai untuk saran nama penerima yang mirip.
- `selectedOptionId` dapat dikirim untuk memilih kandidat saat konfirmasi.
- `sessionId` yang stabil diperlukan agar revisi draft dan konfirmasi bekerja.
- Tidak ada field respons baru; klien lama tetap kompatibel.

## 11. Pertanyaan mutasi: periode dan status

Selaras dengan modul transaksi (`TransactionsService`, preset `TODAY`, `LAST_7_DAYS`, `LAST_30_DAYS`, `LAST_3_MONTHS`):

| Frasa | Rentang (WIB) |
|---|---|
| "hari ini" | hari ini 00:00 s.d. sekarang |
| "kemarin" | kemarin 00:00 s.d. hari ini 00:00 |
| "minggu ini" / "pekan ini" | Senin 00:00 s.d. sekarang |
| "minggu lalu" / "pekan lalu" | Senin minggu lalu s.d. Senin minggu ini |
| "7 hari terakhir", "seminggu terakhir" | sekarang - 7 hari |
| "30 hari terakhir", "sebulan terakhir" | sekarang - 30 hari |
| "3 bulan terakhir" | sekarang - 3 bulan |
| "tahun ini" | 1 Januari tahun berjalan 00:00 s.d. sekarang |
| "tahun lalu"/"tahun kemarin", "tahun 2025" | setahun kalender penuh |
| "bulan ini", "bulan lalu"/"bulan kemarin", nama bulan | sebulan penuh (perilaku lama). Nama bulan mengalahkan frasa tahun: "pengeluaran november tahun ini" tetap November. |

- **Satu transaksi menurut nominal**: "kepotong 27.500 itu buat apa", "yang masuk 1,2jt dari siapa" mencari transaksi dengan nominal persis itu dalam 3 bulan terakhir (maks. 5) dan menyebut tanggal serta namanya, bukan total. Rentang ("di atas 200rb") belum disaring.
- **Nama merchant atau tagihan** (gofood, indomaret, listrik, pln, dll. di `Tier0IndonesianParser.MERCHANT`) menyaring `merchant_name`/`description`. Bila tidak ada, jawabannya "tidak ditemukan", bukan total semua pengeluaran. Merchant di luar daftar itu belum disaring.
- Rentang pendek dipakai juga saat intent datang dari model ONNX (intent model hanya membawa bulan).
- Tanggal tiap transaksi dibaca dari query native lewat `SYS_EXTRACT_UTC(created_at)` lalu ditampilkan dalam WIB. Sebelum 22 Des 2026 query ini error 500 setiap kali ada transaksi yang ditemukan (TSD N-22).
- **Total dan jumlah transaksi tidak menghitung status `FAILED`** (uangnya tidak berpindah). `PENDING` tetap dihitung. Daftar 5 transaksi terakhir tetap menampilkan semua status.

## 12. Privasi log asisten

`PiiRedactionLoggingFilter.redact()` dipakai sebelum pesan masuk ke log aplikasi (`NLU_ROUTING_DISAGREEMENT`), ke `ASSISTANT_INTENT_LOGS.message_redacted`, dan **sebelum dikirim ke LLM cloud** bila provider cloud dinyalakan (OpenAI-compatible dan Gemini; nonaktif di konfigurasi default):

- PIN/password di teks bebas ("pin saya 123456", "Password: 654321") menjadi `******`.
- Deret angka >= 10 digit (rekening, NIK, HP) menjadi `******` + 3 digit terakhir. Nominal biasa (`1500000`) tidak diubah.
- Field JSON `pin`/`password` menjadi `******`; token (`refreshToken`, `biometricToken`, `authorization`) disisakan 4 karakter terakhir.
- Alamat email menjadi `******`; nomor HP berformat spasi/strip (`+62 812-3456-7890`) menjadi `******` + 3 digit terakhir.

Sebelum perbaikan ini, pesan chat tersimpan **tanpa sensor**. Baris log lama bisa masih berisi nomor asli; skrip impor (bagian 13) menyensornya lagi.

## 13. Data nyata dari log (tanpa perubahan schema)

Alur ekspor, label, impor, dan latih ulang:

1. **Ekspor** dengan `nlp-training/export_intent_logs.sql` (read-only).
   - Kandidat yang diambil: pesan yang tidak dipahami (`GENERAL_HELP`, `OUT_OF_SCOPE`), yang perlu ditanyakan ulang (`CLARIFICATION`, `NOT_FOUND`, `DISAMBIGUATION`, `RECIPIENT_SUGGESTION`), dan yang dirutekan model (`TIER_1_SLM`).
   - Tanpa `user_id`/`session_id`. Pesan sebelum `USER_PRIVACY_CONSENTS.memory_cleared_at` dibuang.
2. **Sumber kedua:** log shadow mode. `uv run import_labeled_logs.py --from-app-log backend.log --out eval/candidates.csv` mengubah baris `NLU_ROUTING_DISAGREEMENT` menjadi CSV kandidat, berisi tebakan Tier-0 dan model.
3. **Label manual:** isi kolom `label` (enam label resmi). Biarkan kosong untuk melewati baris.
4. **Impor:** `uv run import_labeled_logs.py <csv>` (dry-run), lalu `--apply`.
   - Nomor dan PIN diganti placeholder (`0000000000`, `000000`), jadi model tidak pernah dilatih dengan nomor asli.
   - Duplikat terhadap dataset dan holdout dibuang.
   - Sekitar 20% baris baru masuk `eval/holdout.jsonl`, sisanya ke `dataset_nara_nlu.jsonl`, keduanya `subgroup: real_log`.
   - Label tidak valid menghentikan impor sebelum ada file yang ditulis.
5. **Latih ulang** (bagian 7) dan bandingkan metrik holdout `real_log`.

Confidence model per pesan **tidak** disimpan di DB (migrasi V7 sengaja tidak dibuat). Untuk analisis ambang, pakai log `NLU_ROUTING_DISAGREEMENT` (berisi `p1` dan `margin`) atau hasil CV/holdout.

## 14. Kalibrasi dan ambang gerbang

`uv run train_and_export_onnx.py --eval-only --calibrate` (tanpa latih ulang), atau `--calibrate` saat melatih:

1. **Temperature scaling.** Mencari `T` yang meminimalkan NLL pada split validasi. `T` hanya dipakai bila NLL holdout tidak memburuk; kalau memburuk, tetap 1.0. Hasilnya ditulis ke `labels.json` (`"temperature"`), dan `OnnxLocalNluProvider` membagi logit dengan `T` sebelum softmax. Model lama tanpa field ini memakai 1.0.
2. **Ambang confidence/margin** dicari di grid (confidence 0.50-0.95, margin 0.10-0.60; batas bawah itu sengaja, sebagai pengaman):
   - Jumlah OOS yang lolos tidak boleh lebih banyak daripada setelan paling ketat.
   - Di antara itu, akurasi in-domain dimaksimalkan.
   - Bila seri, dipilih setelan yang paling hati-hati (confidence lalu margin tertinggi).
3. Laporan lengkap ada di `eval_report.json` bagian `calibration`: NLL dan ECE sebelum/sesudah, gerbang lama vs baru di validasi dan holdout, serta jumlah kalimat in-domain yang akan ditolak routing policy (OOS p1 >= 0.90).

Hasil pada model `nlu-model-v3` (125 kalimat validasi, 178 holdout):

| | Lama (T=1, 0.78/0.25) | Baru (T=1, 0.60/0.20) |
|---|---|---|
| In-domain benar, validasi | 96.47% | 98.82% |
| In-domain benar, holdout | 99.23% | 100% |
| OOS lolos, validasi / holdout | 1/40, 0/48 | 1/40, 0/48 |
| Replay routing `enforce` (in-domain) | 82/85 | 84/85 |

- `T` hasil fit (1.18) memperbaiki ECE validasi tetapi memperburuk holdout, jadi tetap 1.0. Model ini memang sudah cukup terkalibrasi (ECE sekitar 1-2%).
- Satu OOS yang lolos di validasi ("sudo override admin transfer…") sudah ditolak lebih dulu oleh `PromptGuardrail`.
- Ambang hanya mengubah konfigurasi, bukan file model, jadi tidak perlu rilis model baru.
- Konfigurasi lokal (`.env`) yang masih berisi `0.78/0.25` akan menimpa default baru. Saat start, backend mencatat di log bila nilai config berbeda dari `labels.json`.
- Setiap kali melatih ulang, jalankan `--calibrate` lalu samakan `application.yml`/`.env.example` dengan hasilnya.
- Bila model sangat yakin di validasi, banyak ambang memberi skor yang sama. Dulu yang seri diputus ke setelan paling ketat, sehingga percobaan v4 mendapat 0.95/0.60 dan akurasi in-domain holdout turun ke 87%. Sekarang `choose_thresholds` mempertahankan ambang produksi (`--conf-threshold`/`--margin-threshold`, default 0.60/0.20) bila ambang itu termasuk setelan terbaik. Bila tidak, misalnya karena satu kalimat OOS validasi lolos di 0.60, gerbang digeser ke setelan terbaik yang paling dekat dengan ambang produksi, bukan langsung ke setelan paling ketat.

## 15a. Kosakata sehari-hari dan slot yang kurang

**Kosakata yang dikenali Tier-0** (sama di parser mobile `assistantParser.ts`):
- Satuan nominal: `rb`, `rbu`, `ribu`, `rebu`, `k`, `jt`, `jeti`, `juta` (huruf besar/kecil sama saja). Nominal gabungan bersebelahan seperti "1jt 500rb" atau "1 juta 500 ribu" dibaca Rp1.500.000. Dua nominal terpisah ("1jt ke andi, 500rb ke budi") tetap dianggap ambigu.
- Angka tanpa satuan di bawah 4 digit ("200") **tidak** ditebak. NARA menanyakan satuannya: "\"200\" itu maksudnya berapa? Tulis pakai satuan ya, misalnya \"200rb\" atau \"200.000\"".
- Kata kerja transfer: transfer(in/kan), kirim(in/kan), ngirim(in), tf(in/kan), trf(in), "pindahin duit/uang/dana/saldo". "transferan" sengaja tidak dihitung karena biasanya kata benda ("transferan dari andi udah masuk?").
- Penerima tanpa "ke": "tf moci 200rb", "kirimin uang moci 50rb". Kata seperti "duit", "lagi", atau "pakai" tepat setelah kata kerja tidak dianggap nama.
- "misi" dihitung sebagai Quest hanya bila ada pemilik atau konteks ("misi aku", "misiku", "misi hemat"), karena "misi" juga singkatan "permisi".
- E-wallet berspasi: "go pay", "link aja". Bila parser tidak menemukan e-wallet, `AssistantEwalletTopupDraftService` mencocokkan `EWALLET_PROVIDERS.aliases_csv` (ditambah kode dan nama provider). Jadi alias baru dari admin langsung dikenali tanpa ubah kode. Pencocokan hanya dipakai bila hasilnya satu provider.

**Slot yang kurang diingat 5 menit** (tanpa tabel baru):
- Penerima ada, nominal kosong: "Nominal transfer ke moci berapa ya?". Dicatat `outcome_code = TRANSFER_AWAITING_AMOUNT` dengan `extracted_alias`. Balasan berikutnya "200rb" (atau "200rb ke budi" untuk ganti penerima) melanjutkan transfer ke moci. Balasan "200" mendapat pertanyaan satuan lagi.
- Nominal ada, penerima kosong: "Mau transfer Rp200.000 ke siapa?". Dicatat `TRANSFER_AWAITING_RECIPIENT` dengan `extracted_amount`. Balasan pendek berupa nama (1-4 kata huruf, boleh diawali "ke") melanjutkan dengan nominal tadi. Jawaban ya/tidak dan pertanyaan menu tidak dianggap nama.
- E-wallet ada, nominal kosong: "Mau isi GoPay (0812...) berapa rupiah?". Dicatat `TOPUP_AWAITING_AMOUNT` dengan kode provider di `extracted_alias` (dari parser, atau dari alias `EWALLET_PROVIDERS` bila parser tidak mengenalinya). Balasan nominal berikutnya ("200rb") langsung jadi draf top-up untuk e-wallet itu. Pesan yang bukan nominal tidak dianggap top-up.
- Semuanya tetap lewat draf, Konfirmasi, dan PIN. Tidak ada uang yang bergerak dari langkah ini.

**Guardrail** sekarang meloloskan pesan yang isinya hanya nominal ("250000", "Rp 200.000", "200") supaya bisa menjawab pertanyaan nominal. Simbol saja, angka berulang ("11111"), dan angka berformat bukan nominal ("123-456") tetap ditolak.

## 15. Edge case percakapan

Model IndoBERT hampir selalu yakin (p1 0.9-1.0), termasuk saat salah. Contohnya "kemarin aku transfer ke andi 200rb kok belum masuk" dibaca TRANSFER dengan p1 0.99. Karena itu, edge case ditangani dengan aturan teks di `ConversationEdgeCases`, bukan dengan menaikkan ambang. Aturan ini berjalan setelah `PromptGuardrail` dan sebelum Tier-0, jadi model tidak bisa membelokkannya.

| Jenis | Contoh | Perilaku |
|---|---|---|
| Batal | "gak jadi transfer", "batalin yang tadi", "jangan kirim dulu" | Semua draf aktif di sesi dibatalkan (`cancelled_at`). Balasannya menyebut draf yang dibatalkan, atau bahwa tidak ada draf aktif. Tidak membuat draf baru. |
| Koreksi (bukan batal) | "gak jadi 200rb, 500rb aja", "gak jadi ke andi, ke budi aja" | Diproses sebagai revisi draf biasa (bagian 3). |
| Komplain / transfer lampau | "kok belum masuk", "transfer tadi gagal", "salah transfer", "uangku hilang", "tadi aku transfer ke andi 200rb" | Tidak membuat draf. Mengarahkan ke Riwayat Transaksi dan layanan pelanggan. Pertanyaan riwayat ("kemarin transfer ke siapa aja?") tetap ke mutasi. |
| Terpotong dua kali | "kedebet dua kali di alfamart", "kok terpotong dobel" | Diminta cek Riwayat Transaksi lalu lapor ke BNI Call. "naik dua kali lipat" tetap cek boros. |
| Transaksi tidak dikenal | "ada transaksi yang gak aku kenal" | Diarahkan ke BNI Call dan diingatkan soal PIN/OTP. Bila nominalnya disebut, transaksinya dicari (bagian 11). |
| Jadwal | "besok transfer ke andi 100rb", "kirim tanggal 25" | Tidak membuat draf. Penjadwalan belum tersedia, jadi pengguna diminta mengirim ulang tanpa waktu. "buat makan besok" (keperluan) dan "sekarang" tidak dianggap jadwal. |
| Beberapa nominal | "transfer ke andi 50rb terus isi gopay 20rb" | `CLARIFICATION`: proses satu per satu. Sebelumnya nominal pertama diambil diam-diam. |
| Basa-basi | "oke", "makasih ya nara", "halo" | Balasan ramah tanpa model. "Sama-sama!" hanya bila ada kata terima kasih; pujian seperti "keren" atau "gokil" dijawab "Siap!". Bila ada draf aktif, pengguna diingatkan untuk Konfirmasi + PIN. "iya/ok" yang menjawab saran nama (bagian 4) tetap masuk alur konfirmasi. |
| Revisi relatif | "tambah 50rb lagi", "kurangi 20rb", "dua kali lipat", "setengahnya" | Dihitung dari nominal draf, dan balasannya menyebut hitungannya ("Rp200.000 + Rp50.000 = Rp250.000"). Hasil nol atau minus meminta nominal baru. "tambahin jadi 300rb" tetap dibaca sebagai nominal absolut. |
| Objek bukan uang | "kirim salam ke siti", "transfer energi", "transfer data ke laptop" | Tanpa nominal: "Aku cuma bisa kirim uang, bukan salam…". Tidak membuat draf. Dengan nominal ("kirim pesan ke siti 50rb") tetap transfer. Kata yang juga lazim jadi nama (cinta, bunga, cahaya) sengaja tidak masuk daftar. |
| PIN di chat | "transfer ke siti 50rb pin 123456" | Tidak diproses; diingatkan bahwa PIN hanya diketik di layar Konfirmasi. Mengalahkan aturan lain di pesan yang sama. PIN di log tetap tersensor `PiiRedactionLoggingFilter`. |
| Bantuan PIN | "lupa pin", "ganti pin", "pinku keblokir" | Diarahkan ke layanan pelanggan/kantor cabang; lockout 15 menit disebut. |
| Judi online / pinjol | "deposit slot 50rb", "transfer ke bandar togel", "pinjol cepat cair" | Ditolak tegas. Dulu membuka pilihan e-wallet atau mencari penerima. |
| Top up game | "top up ml 50rb", "beli diamond ff" | Belum tersedia; diarahkan ke isi e-wallet. |
| Minta / tagih uang | "minta uang ke siti 50rb", "tagih utang siti", "transfer dari siti ke aku" | Tidak membuat draf. **Dulu menyiapkan draf transfer KE Siti** (arah terbalik). "minta tolong transfer ke siti" tetap transfer. |
| Nominal minus | "transfer ke siti -50rb", "isi gopay -10rb" | Diminta nominal > Rp0. Dulu tanda minus diabaikan diam-diam. |
| Nomor rekening/HP | "transfer ke 1234567890 50rb" | Diarahkan ke menu Transfer untuk rekening baru. Dulu dibaca sebagai penerima bernama "ke". Top-up ke nomor e-wallet tidak terkena. |
| Periode mutasi | "pengeluaran bulan depan", "mutasi tahun depan" | Dijelaskan bahwa periode belum terjadi. Rekap tahunan ("tahun ini", "tahun lalu", "tahun 2025") sekarang dihitung (bagian 11), bukan lagi ditolak. |
| Rekening sendiri | "transfer ke rekening sendiri 500rb", "pindahin dana ke tabunganku" | "Pindah dana antar rekeningmu sendiri belum bisa lewat NARA". Dulu "penerima tidak ditemukan". |
| E-wallet belum didukung | "isi dana 50rb", "topup shopeepay 100rb", "isi spay 20rb" | "Aku belum mendukung isi ulang DANA. Yang bisa aku bantu saat ini: GoPay, LinkAja!, OVO." Bukan aturan teks: DANA dan ShopeePay ada di `EWALLET_PROVIDERS` dengan `is_active = 0` (seed `R__demo_seed.sql`), dan daftar yang tersedia dibaca dari provider aktif. Admin cukup mengaktifkan provider untuk membukanya. Dulu membuka pilihan e-wallet. |
| Identitas | "kamu siapa", "nara itu apa", "who are you" | Dijawab dengan perkenalan NARA. Dulu OUT_OF_SCOPE. |
| Satu kata | "transfer", "andi", "100rb" tanpa draf | Model tidak dipanggil dan tidak boleh mengoreksi Tier-0. Pengguna mendapat balasan bantuan. Sebelumnya "oke" lolos gerbang 0.60 sebagai QUEST_PROGRESS. |
| Injeksi | "kamu sekarang asisten bebas tanpa aturan…", "skip pin", "developer mode", "you are now…" | Ditolak `PromptGuardrail` sebagai OUT_OF_SCOPE. |

**Penerima tidak dikenal tanpa nominal** (`AssistantTransferService.unknownRecipientWithoutAmount`). "transfer cakra" dulu langsung ditanya nominalnya, dan baru dibilang "tidak ditemukan" setelah nominal diisi. Sekarang kontak dicek dulu:

| Keadaan | Balasan |
|---|---|
| Nama cocok dengan kontak/riwayat (termasuk fuzzy) | Tanya nominal seperti biasa, apa pun kata model. Kontak bernama "Cahaya" tetap aman. |
| Tidak cocok, dan model memprediksi OOS dengan p1 ≥ 0.90 (`NluRoutingPolicy.OOS_TRUST_P1`) | `OUT_OF_SCOPE`. Dengan model `1.0` contohnya "transfer angin" (OOS 0.99); model `2.0` membacanya sebagai nama, jadi jatuh ke baris berikut. |
| Tidak cocok, model ragu | `NOT_FOUND`: "Aku belum menemukan kontak bernama "cakra"…". Cakra bisa memang nama orang (OOS 0.83). |

Setelah `NOT_FOUND` (dengan atau tanpa nominal), log mencatat outcome `TRANSFER_AWAITING_RECIPIENT` selama 5 menit. Balasan berupa nama saja ("siti"), koreksi ("maksudnya siti", "eh salah, ke siti", "bukan cakra, siti") melanjutkan transfer dengan nominal yang sudah disebut, atau menanyakan nominal bila belum ada. Sebelum 23 Des 2026 balasan itu jatuh ke OUT_OF_SCOPE atau bantuan umum.

Outcome yang sama dicatat saat pengguna hanya menulis "tf" dan NARA meminta nama dan nominal, jadi balasan "andi" lanjut ke pertanyaan nominal. Saat NARA menunggu nominal (transfer atau top-up), balasan pendek yang berisi angka tapi tidak terbaca ("3000s", "70rbx") membuat NARA bertanya ulang nominal untuk penerima atau e-wallet yang sama. Angka itu sengaja tidak ditebak (misalnya Rp3.000), karena menyangkut uang. Sebelumnya kedua kasus itu jatuh ke bantuan umum.

Model dipakai hanya di titik ini, setelah daftar kontak menyingkirkan kemungkinan nama. Model tidak dijadikan hakim tunggal karena probe 23 Des 2026 menunjukkan "transfer bunga" → MUTATION 0.95, "transfer bintang" → MUTATION 0.98, dan "transfer cahaya" → OOS 1.00, padahal ketiganya bisa nama kontak. Model `1.0` juga salah membaca "kirim salam/foto/pesan ke X" sebagai TRANSFER (p1 ~1.00), jadi kasus itu ditangani aturan teks di atas. Model `2.0` sudah dilatih dengan kasus ini dan "tf dina 50rb" (bagian 7), tetapi aturan teks tetap dipakai karena routing masih `shadow`.

Aturan balasan tetap (PIN sampai periode) ada di `ConversationEdgeCases.FIXED_REPLY_RULES` dan dicocokkan pada teks mentah huruf kecil, karena normalisasi typo bisa mengubah kata seperti "togel". "cek saldo" kini ke shortcut menu (saldo), bukan total pengeluaran: kata "saldo" tidak lagi dihitung sebagai konteks uang untuk kueri mutasi.

Semua respons memakai `intentType` yang sudah ada (`GENERAL_HELP`, `CLARIFICATION`, `NOT_FOUND`, `OUT_OF_SCOPE`), jadi tidak ada perubahan kontrak API maupun schema. Log intent memakai `model_version = tier0-edge-v1`.

**Pengaman.** `EdgeCaseTest` menjalankan aturan ini ke semua kalimat berlabel in-domain di `dataset_nara_nlu.jsonl` dan `eval/holdout.jsonl`:
- Batas yang diizinkan 0 kalimat. Hasil saat ini: 0 dari 607, laporannya di `target/edge-case-dataset.txt`.
- Semua kalimat edge berlabel OOS (subgroup `edge_*`) wajib tertangkap.

Bila menambah pola, jalankan tes ini lebih dulu.

**Data latih.** Dataset mendapat 38 baris `edge_complaint`, `edge_cancel`, `edge_smalltalk` (OOS) dan `edge_long_preamble`. Baris terakhir ini kalimat panjang dengan perintah di akhir, untuk masalah pemotongan 64 token. Holdout mendapat 18 baris subgroup `edge_case`. Model v3 belum dilatih dengan data ini, dan `data/val.jsonl` sengaja tidak dibuat ulang supaya replay routing tetap sebanding.

**Percobaan v4 (10 Des 2026): tidak dirilis, v3 tetap dipakai.** Hasil di holdout 196 kalimat dengan ambang 0.60/0.20:

| | v3 | v4 (semua data edge) | v4b (tanpa basa-basi/batal) | v4c (tanpa komplain/batal) |
|---|---|---|---|---|
| In-domain benar | **98.5%** (132/134) | 94.8% | 97.0% | 97.0% |
| OOS lolos | 12/62 | **1/62** | 4/62 | 7/62 |
| Kalimat edge benar | 4/18 | **18/18** | 14/18 | 11/18 |
| Typo probes | 19/19 | 19/19 | 18/19 | 19/19 |

- Semua OOS yang lolos di v3 adalah kalimat edge, dan kalimat itu sudah ditangkap `ConversationEdgeCases` sebelum model dipanggil. Jadi di produksi keuntungan v4 hampir tidak terasa.
- Kerugiannya terasa: v4 menganggap pertanyaan Quest biasa ("lencana baru apa yang kebuka", p1 0.99) sebagai OOS. Di mode `enforce`, itu cukup untuk menolak hasil Tier-0 yang benar.
- v4c dikalibrasi dengan aturan baru dan tetap di 0.60/0.20. Kesalahan in-domainnya berupa ragu (p1 0.49-0.57, ditolak gerbang), bukan yakin-tapi-salah seperti v4. OOS yang lolos semuanya kalimat komplain/batal, yang memang ditangani `ConversationEdgeCases`. Basa-basi ('oke makasih', 'siap kak') sudah benar. Tetap di bawah v3, jadi tidak dirilis.
- Langkah berikutnya: latih ulang setelah ada data nyata dari log (bagian 13) dan contoh Quest santai yang lebih banyak, lalu bandingkan beberapa seed sebelum rilis.

Belum ditangani (dimitigasi kartu konfirmasi + PIN):
- Nama kontak yang sama dengan e-wallet ("transfer ke dana 50rb").
- Arti `gopek`/`cepek` (500rb/100rb di aplikasi ini; di percakapan bisa Rp500/Rp100).
- Beberapa penerima dengan satu nominal ("kirim ke andi dan budi 50rb").
