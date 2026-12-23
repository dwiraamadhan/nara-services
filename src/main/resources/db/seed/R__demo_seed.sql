-- =============================================================================
-- R__demo_seed.sql
-- Idempotent repeatable synthetic demo seed (profile: dev)
-- Zero real PII — 100% synthetic fixtures aligned with mockDb.ts & UT-01..05
-- =============================================================================

-- 1. USERS (Customer + Admin for RBAC demonstration)
MERGE INTO USERS t
USING (
    SELECT 'usr_01' AS id, 'CIF10000001' AS cif_number, 'nara.demo@example.com' AS email,
           'Nara Pratama' AS full_name, 'Nara' AS display_name, 1250 AS poin_wondr,
           'CUSTOMER' AS role, 'ACTIVE' AS status FROM DUAL
    UNION ALL
    SELECT 'usr_admin_01', 'CIF90000001', 'admin.bni@example.com',
           'Admin Operations BNI', 'Admin BNI', 0,
           'ADMIN', 'ACTIVE' FROM DUAL
) s
ON (t.id = s.id)
WHEN NOT MATCHED THEN
    INSERT (id, cif_number, email, full_name, display_name, poin_wondr, role, status)
    VALUES (s.id, s.cif_number, s.email, s.full_name, s.display_name, s.poin_wondr, s.role, s.status);

-- 2. USER_CREDENTIALS (Demo PINs: Customer '123456', Admin '654321' — BCrypt hashed)
MERGE INTO USER_CREDENTIALS t
USING (
    SELECT 'usr_01' AS user_id,
           '$2a$10$tOUOo1iLDGmEhBMHeOAj0u5J6L4lh7QycZZdx72t9XfXqcik5N.fu' AS pin_hash,
           '8f6d72b0f47c7e2c97a96d5e0bb73f5b10796d8356ce7dc2a19d8e5f95f9f601' AS biometric_token_hash
    FROM DUAL
    UNION ALL
    SELECT 'usr_admin_01',
           '$2a$10$fldofqwIYC/LyPJ/Ts41Wu77vVeOYwtH0JuxiZOQxy3W.2OTfiJmG',
           NULL
    FROM DUAL
) s
ON (t.user_id = s.user_id)
WHEN NOT MATCHED THEN
    INSERT (user_id, pin_hash, pin_hash_algo, pin_failed_count, biometric_token_hash)
    VALUES (s.user_id, s.pin_hash, 'BCRYPT', 0, s.biometric_token_hash);

-- 3. USER_PRIVACY_CONSENTS
MERGE INTO USER_PRIVACY_CONSENTS t
USING (SELECT 'usr_01' AS user_id FROM DUAL) s
ON (t.user_id = s.user_id)
WHEN NOT MATCHED THEN
    INSERT (user_id, allow_anomaly_analysis, allow_wrapped_analytics, allow_quest_personalization, consent_version)
    VALUES (s.user_id, 1, 1, 1, 'UU-PDP-v1.0');

-- 4. BANKS (BNI as home bank + 4 major Indonesian banks)
MERGE INTO BANKS t
USING (
    SELECT '009' AS bank_code, 'BANK NEGARA INDONESIA' AS bank_name, 'BNI' AS short_name, 'BNINIDJA' AS bic_code, 1 AS is_home_bank FROM DUAL
    UNION ALL SELECT '022', 'CIMB NIAGA', 'CIMB NIAGA', 'BNIAIDJA', 0 FROM DUAL
    UNION ALL SELECT '014', 'BANK CENTRAL ASIA', 'BCA', 'CENAIDJA', 0 FROM DUAL
    UNION ALL SELECT '008', 'BANK MANDIRI', 'MANDIRI', 'BMRIIDJA', 0 FROM DUAL
    UNION ALL SELECT '002', 'BANK RAKYAT INDONESIA', 'BRI', 'BRINIDJA', 0 FROM DUAL
) s
ON (t.bank_code = s.bank_code)
WHEN NOT MATCHED THEN
    INSERT (bank_code, bank_name, short_name, bic_code, is_home_bank, supports_bi_fast, supports_online, is_active)
    VALUES (s.bank_code, s.bank_name, s.short_name, s.bic_code, s.is_home_bank, 1, 1, 1);

-- 5. TRANSFER_METHODS
MERGE INTO TRANSFER_METHODS t
USING (
    SELECT 'INTERNAL' AS method_code, 'Transfer Sesama BNI (Gratis)' AS method_name, 0 AS fee_amount, 10000 AS min_amount, 500000000 AS max_amount FROM DUAL
    UNION ALL SELECT 'BI_FAST', 'Transfer BI Fast (Rp2.500)', 2500, 10000, 250000000 FROM DUAL
    UNION ALL SELECT 'REALTIME_ONLINE', 'Transfer Online (Rp6.500)', 6500, 10000, 100000000 FROM DUAL
) s
ON (t.method_code = s.method_code)
WHEN NOT MATCHED THEN
    INSERT (method_code, method_name, fee_amount, min_amount, max_amount, is_active)
    VALUES (s.method_code, s.method_name, s.fee_amount, s.min_amount, s.max_amount, 1);

-- 6. ACCOUNTS
MERGE INTO ACCOUNTS t
USING (
    SELECT 'acc_01' AS id, 'usr_01' AS user_id, '1000000001' AS account_number, 'TAPLUS BNI' AS product_name,
           1 AS is_primary, 'orange' AS card_theme, 12500000 AS effective_balance FROM DUAL
    UNION ALL
    SELECT 'acc_02', 'usr_01', '1000000002', 'TAPLUS BISNIS', 0, 'teal', 5400000 FROM DUAL
    UNION ALL
    SELECT 'acc_03', 'usr_01', '1000000003', 'TAPLUS', 0, 'teal', 0 FROM DUAL
) s
ON (t.id = s.id)
WHEN NOT MATCHED THEN
    INSERT (id, user_id, account_number, product_name, currency, status, is_primary, card_theme, effective_balance, daily_transfer_limit)
    VALUES (s.id, s.user_id, s.account_number, s.product_name, 'IDR', 'ACTIVE', s.is_primary, s.card_theme, s.effective_balance, 100000000);

-- 7. RECIPIENTS (includes 2 "Andi" contacts for Disambiguation UT-02 + Siti for UT-01)
MERGE INTO RECIPIENTS t
USING (
    SELECT 'rcp_01' AS id, 'usr_01' AS user_id, '022' AS bank_code, '880011223344' AS account_number,
           'ANDI WIJAYA' AS account_holder_name, 'ANDI WIJAYA' AS alias_name, 0 AS is_saved,
           TIMESTAMP '2026-11-26 22:45:00 +07:00' AS last_transferred_at FROM DUAL
    UNION ALL
    SELECT 'rcp_02', 'usr_01', '009', '2000000001', 'SITI RAHMAWATI', 'SITI RAHMAWATI', 0,
           TIMESTAMP '2026-11-25 16:10:00 +07:00' FROM DUAL
    UNION ALL
    SELECT 'rcp_03', 'usr_01', '009', '2000000002', 'RAMA PRATAMA', 'RAMA PRATAMA', 0,
           TIMESTAMP '2026-11-24 11:20:00 +07:00' FROM DUAL
    UNION ALL
    SELECT 'rcp_04', 'usr_01', '009', '2000000003', 'DEWI LESTARI', 'DEWI LESTARI', 0,
           TIMESTAMP '2026-11-22 09:05:00 +07:00' FROM DUAL
    UNION ALL
    SELECT 'rcp_05', 'usr_01', '009', '2000000004', 'FAJAR NUGROHO', 'FAJAR NUGROHO', 0,
           TIMESTAMP '2026-11-20 19:40:00 +07:00' FROM DUAL
    UNION ALL
    SELECT 'rcp_06', 'usr_01', '009', '2000000005', 'ANDI PRATAMA', 'ANDI PRATAMA', 1,
           TIMESTAMP '2026-11-18 14:00:00 +07:00' FROM DUAL
) s
ON (t.id = s.id)
WHEN NOT MATCHED THEN
    INSERT (id, user_id, bank_code, account_number, account_holder_name, alias_name, is_saved, is_favorite, last_transferred_at)
    VALUES (s.id, s.user_id, s.bank_code, s.account_number, s.account_holder_name, s.alias_name, s.is_saved, 0, s.last_transferred_at);

-- 7b. EWALLET_PROVIDERS (parent master required by V6 fk_ewallet_provider on fresh DB)
MERGE INTO EWALLET_PROVIDERS t
USING (
    SELECT 'GOPAY' AS provider_code, 'GoPay' AS provider_name, 'gopay' AS aliases_csv, 1 AS is_active FROM DUAL
    UNION ALL
    SELECT 'OVO', 'OVO', 'ovo', 1 FROM DUAL
    UNION ALL
    SELECT 'LINKAJA', 'LinkAja!', 'linkaja', 1 FROM DUAL
    -- Known but not supported yet: chat answers "belum didukung" instead of opening the wallet picker.
    UNION ALL
    SELECT 'DANA', 'DANA', 'dana', 0 FROM DUAL
    UNION ALL
    SELECT 'SHOPEEPAY', 'ShopeePay', 'shopeepay,shopee pay,spay', 0 FROM DUAL
) s
ON (t.provider_code = s.provider_code)
WHEN NOT MATCHED THEN
    INSERT (provider_code, provider_name, aliases_csv, is_active)
    VALUES (s.provider_code, s.provider_name, s.aliases_csv, s.is_active);

-- 8. EWALLET_ACCOUNTS
MERGE INTO EWALLET_ACCOUNTS t
USING (
    SELECT 'tb_gopay_01' AS id, 'usr_01' AS user_id, 'GOPAY' AS provider_code, 'GoPay' AS provider_name,
           '081200001111' AS phone_number, 'Nomor Biasa' AS label_hint, 1 AS is_linked, 150000 AS cached_balance FROM DUAL
    UNION ALL
    SELECT 'tb_ovo_01', 'usr_01', 'OVO', 'OVO', '081200001111', 'Nomor Biasa', 1, 75000 FROM DUAL
    UNION ALL
    SELECT 'tb_linkaja_01', 'usr_01', 'LINKAJA', 'LinkAja!', '081200001111', 'Utama', 0, 0 FROM DUAL
) s
ON (t.id = s.id)
WHEN NOT MATCHED THEN
    INSERT (id, user_id, provider_code, provider_name, phone_number, label_hint, is_linked, cached_balance)
    VALUES (s.id, s.user_id, s.provider_code, s.provider_name, s.phone_number, s.label_hint, s.is_linked, s.cached_balance);

-- 9. RECAP_SETTINGS
MERGE INTO RECAP_SETTINGS t
USING (SELECT 'usr_01' AS user_id FROM DUAL) s
ON (t.user_id = s.user_id)
WHEN NOT MATCHED THEN
    INSERT (user_id, start_day_of_month, weekly_highlight_notif, monthly_highlight_notif)
    VALUES (s.user_id, 1, 1, 1);

-- 10. CATEGORY_MONTHLY_BASELINES (4-period baseline for >=20% anomaly detection)
MERGE INTO CATEGORY_MONTHLY_BASELINES t
USING (
    SELECT 'base_out' AS id, 'usr_01' AS user_id, 'OUTGOING_TRANSFER' AS category_code, 4200000 AS baseline_avg_amount FROM DUAL
    UNION ALL SELECT 'base_fnb', 'usr_01', 'FOOD_BEVERAGE', 750000 FROM DUAL
    UNION ALL SELECT 'base_trn', 'usr_01', 'TRANSPORT', 380000 FROM DUAL
    UNION ALL SELECT 'base_top', 'usr_01', 'TOPUP', 200000 FROM DUAL
    UNION ALL SELECT 'base_shp', 'usr_01', 'SHOPPING', 90000 FROM DUAL
    UNION ALL SELECT 'base_hlt', 'usr_01', 'HEALTH', 50000 FROM DUAL
    UNION ALL SELECT 'base_lon', 'usr_01', 'LOAN', 30000 FROM DUAL
    UNION ALL SELECT 'base_fee', 'usr_01', 'FEE', 5000 FROM DUAL
) s
ON (t.user_id = s.user_id AND t.category_code = s.category_code)
WHEN NOT MATCHED THEN
    INSERT (id, user_id, category_code, baseline_avg_amount, window_periods)
    VALUES (s.id, s.user_id, s.category_code, s.baseline_avg_amount, 4);

-- 11. ACCOUNT_LEDGER_ENTRIES (Append-only: insert once if seed marker missing)
-- Includes 2026-06..2026-11 matching mockDb.ts + 2026-12 current month data for live anomaly & recap
INSERT INTO ACCOUNT_LEDGER_ENTRIES
    (account_id, entry_type, entry_code, category_code, merchant_name, description, amount, balance_after, status, created_at)
SELECT account_id, entry_type, entry_code, category_code, merchant_name, description, amount, balance_after, status, created_at
FROM (
    SELECT 'acc_01' AS account_id, 'DEBIT' AS entry_type, 'TRANSFER' AS entry_code, 'OUTGOING_TRANSFER' AS category_code,
           'CIMB NIAGA · ANDI WIJAYA' AS merchant_name, 'Transfer' AS description, 2500000 AS amount, 12500000 AS balance_after,
           'SUCCESS' AS status, TIMESTAMP '2026-11-26 20:15:00 +07:00' AS created_at FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'TRANSFER', 'OUTGOING_TRANSFER', 'BNI · SITI RAHMAWATI', 'Transfer', 2000000, 15000000, 'SUCCESS', TIMESTAMP '2026-11-25 14:20:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_02', 'DEBIT', 'QRIS', 'OUTGOING_TRANSFER', 'TOKO ELEKTRONIK NUSANTARA', 'Pembayaran QRIS', 1500000, 5400000, 'SUCCESS', TIMESTAMP '2026-11-22 11:10:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'FOOD_BEVERAGE', 'KOPI NUSANTARA - JAKARTA', 'Pembayaran QRIS', 65000, 14935000, 'SUCCESS', TIMESTAMP '2026-11-26 12:40:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'FOOD_BEVERAGE', 'WARUNG SEJAHTERA - TANGERANG', 'Pembayaran QRIS', 185000, 14750000, 'SUCCESS', TIMESTAMP '2026-11-24 19:05:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'FOOD_BEVERAGE', 'RESTO MENTENG RAYA', 'Pembayaran QRIS', 450000, 14300000, 'SUCCESS', TIMESTAMP '2026-11-20 18:30:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_02', 'DEBIT', 'QRIS', 'FOOD_BEVERAGE', 'DAPUR KITA CATERING', 'Pembayaran QRIS', 500000, 6900000, 'SUCCESS', TIMESTAMP '2026-11-18 12:15:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'TRANSPORT', 'TRANSKOTA COMMUTER', 'Pembayaran QRIS', 250000, 14050000, 'SUCCESS', TIMESTAMP '2026-11-21 08:45:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'TAPCASH', 'TRANSPORT', 'KARTU TRANSPORTASI', 'TapCash Top-up', 150000, 13900000, 'SUCCESS', TIMESTAMP '2026-11-15 17:20:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'EWALLET', 'TOPUP', 'GOPAY · 081200001111', 'E-Wallet', 200000, 13700000, 'SUCCESS', TIMESTAMP '2026-11-25 10:00:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'VA', 'SHOPPING', 'MARKETPLACE NUSANTARA', 'Virtual Account', 120000, 13580000, 'SUCCESS', TIMESTAMP '2026-11-12 15:10:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'HEALTH', 'APOTEK SEHAT SENTOSA', 'Pembayaran QRIS', 45000, 13535000, 'SUCCESS', TIMESTAMP '2026-11-10 16:40:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'BILL', 'LOAN', 'CICILAN MULTIFINANCE', 'Bayar & Beli', 30000, 13505000, 'SUCCESS', TIMESTAMP '2026-11-05 09:00:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'FEE', 'FEE', 'BI FAST TRANSFER FEE', 'Biaya Admin', 5000, 13500000, 'SUCCESS', TIMESTAMP '2026-11-26 20:15:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'CREDIT', 'TRANSFER', 'SALARY', 'PT TEKNOLOGI NUSANTARA', 'Gaji Bulanan', 5800000, 17000000, 'SUCCESS', TIMESTAMP '2026-11-25 08:00:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_02', 'CREDIT', 'TRANSFER', 'INCOMING_TRANSFER', 'BNI · RAMA PRATAMA', 'Transfer Masuk', 700000, 7400000, 'SUCCESS', TIMESTAMP '2026-11-14 13:25:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'CREDIT', 'TRANSFER', 'SALARY', 'PT TEKNOLOGI NUSANTARA', 'Gaji Bulanan', 5800000, 11200000, 'SUCCESS', TIMESTAMP '2026-10-25 08:00:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'TRANSFER', 'OUTGOING_TRANSFER', 'BNI · DEWI LESTARI', 'Transfer', 1800000, 9400000, 'SUCCESS', TIMESTAMP '2026-10-20 14:00:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'FOOD_BEVERAGE', 'KOPI NUSANTARA - JAKARTA', 'Pembayaran QRIS', 320000, 9080000, 'SUCCESS', TIMESTAMP '2026-10-12 19:30:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'TRANSFER', 'OUTGOING_TRANSFER', 'BCA · FAJAR NUGROHO', 'Transfer', 750000, 8330000, 'SUCCESS', TIMESTAMP '2026-09-18 14:15:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'EWALLET', 'TOPUP', 'GOPAY · 081200001111', 'E-Wallet', 150000, 8180000, 'SUCCESS', TIMESTAMP '2026-08-21 10:30:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'LIFESTYLE', 'SHOPPING', 'TIKET PESAWAT NUSANTARA', 'Lifestyle', 1250000, 8180000, 'PENDING', TIMESTAMP '2026-07-14 16:45:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'FOOD_BEVERAGE', 'WARUNG SEJAHTERA - TANGERANG', 'Pembayaran QRIS', 45000, 8180000, 'FAILED', TIMESTAMP '2026-06-09 11:10:00 +07:00' FROM DUAL
    -- Current month (2026-12) so current-period PFM, Anomaly >= 20%, and Wrapped work live immediately
    UNION ALL SELECT 'acc_01', 'CREDIT', 'TRANSFER', 'SALARY', 'PT TEKNOLOGI NUSANTARA', 'Gaji Desember', 6200000, 13480000, 'SUCCESS', TIMESTAMP '2026-12-01 08:30:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'FOOD_BEVERAGE', 'KOPI NUSANTARA - JAKARTA', 'Pembayaran QRIS', 145000, 13335000, 'SUCCESS', TIMESTAMP '2026-12-01 12:20:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'FOOD_BEVERAGE', 'RESTO MENTENG RAYA', 'Pembayaran QRIS', 520000, 12815000, 'SUCCESS', TIMESTAMP '2026-12-01 19:15:00 +07:00' FROM DUAL
    UNION ALL SELECT 'acc_01', 'DEBIT', 'QRIS', 'FOOD_BEVERAGE', 'DAPUR KITA CATERING', 'Pembayaran QRIS', 315000, 12500000, 'SUCCESS', TIMESTAMP '2026-12-02 07:45:00 +07:00' FROM DUAL
) seed_rows
WHERE NOT EXISTS (
    SELECT 1 FROM ACCOUNT_LEDGER_ENTRIES WHERE account_id = 'acc_01' AND merchant_name = 'KOPI NUSANTARA - JAKARTA'
);

-- 12. RPG_PROFILES
MERGE INTO RPG_PROFILES t
USING (
    SELECT 'usr_01' AS user_id, 3 AS rpg_level, 320 AS xp, 500 AS next_level_xp, 6 AS streak_days,
           'THE_STRATEGIST' AS financial_class_code, '["bdg_starter","bdg_investor","bdg_bifast"]' AS pinned_badge_ids_json
    FROM DUAL
) s
ON (t.user_id = s.user_id)
WHEN NOT MATCHED THEN
    INSERT (user_id, rpg_level, xp, next_level_xp, streak_days, financial_class_code, pinned_badge_ids_json)
    VALUES (s.user_id, s.rpg_level, s.xp, s.next_level_xp, s.streak_days, s.financial_class_code, s.pinned_badge_ids_json);

-- 13. USER_QUESTS (Dual-Track: SPEND_CAP + ACTION_COUNT S5)
MERGE INTO USER_QUESTS t
USING (
    SELECT 'q_food_01' AS id, 'usr_01' AS user_id, 'SPEND_CAP' AS quest_type, 'FOOD_BEVERAGE' AS category_code,
           'Jaga pengeluaran makanan & kopi minggu ini di bawah Rp300rb' AS title,
           'Kendalikan jajan makanan & kopi minggu ini agar tetap hemat dan raih voucher QRIS.' AS description,
           300000 AS target_limit, 185000 AS current_spend, NULL AS target_count, 0 AS current_count,
           'OFFERED' AS status, 'bdg_food' AS reward_badge_code,
           'Voucher Diskon QRIS Rp25.000' AS reward_voucher_title, 25000 AS reward_discount_amount,
           SYSTIMESTAMP + INTERVAL '7' DAY AS expires_at FROM DUAL
    UNION ALL
    SELECT 'q_shop_01', 'usr_01', 'SPEND_CAP', 'SHOPPING',
           'Batasi belanja bulan ini maksimal Rp250rb',
           'Pertahankan pengeluaran belanja di bawah batas bulanan untuk membuka badge Smart Shopper.',
           250000, 120000, NULL, 0,
           'OFFERED', 'bdg_shop',
           'Voucher Cashback Belanja Rp15.000', 15000,
           SYSTIMESTAMP + INTERVAL '30' DAY FROM DUAL
    UNION ALL
    SELECT 'q_daily_s5', 'usr_01', 'ACTION_COUNT', 'ALL',
           'Selesaikan 3 aktivitas transaksi rutin sehat di wondr/NARA minggu ini',
           'Misi Aktivitas Harian S5 (0 XP dari besar nominal belanja): lakukan 3 transaksi rutin.',
           NULL, 0, 3, 3,
           'ACTIVE', 'bdg_voucher',
           'Voucher Tenant Partner BNI Rp20.000', 20000,
           SYSTIMESTAMP + INTERVAL '7' DAY FROM DUAL
) s
ON (t.id = s.id)
-- Demo periods are relative so the quests stay playable; re-running the seed renews unclaimed ones.
WHEN MATCHED THEN
    UPDATE SET t.expires_at = s.expires_at WHERE t.status <> 'CLAIMED'
WHEN NOT MATCHED THEN
    INSERT (id, user_id, quest_type, category_code, title, description, target_limit, current_spend, target_count, current_count, status, reward_badge_code, reward_voucher_title, reward_discount_amount, expires_at)
    VALUES (s.id, s.user_id, s.quest_type, s.category_code, s.title, s.description, s.target_limit, s.current_spend, s.target_count, s.current_count, s.status, s.reward_badge_code, s.reward_voucher_title, s.reward_discount_amount, s.expires_at);

-- 13b. BADGE_DEFINITIONS (parent master required by V6 fk_user_badges_definition on fresh DB)
MERGE INTO BADGE_DEFINITIONS t
USING (
    SELECT 'bdg_starter' AS badge_code, 'Sahabat Awal' AS title,
           'Mulai menggunakan Sahabat Wondr untuk mengelola keuangan.' AS description, 'sparkles' AS icon_key,
           'BRONZE' AS tier, 'HEMAT' AS category, 1 AS default_target FROM DUAL
    UNION ALL
    SELECT 'bdg_investor', 'Investor Pemula',
           'Memiliki portofolio aktif di Dana Pensiun (DPLK) untuk masa depan.', 'trending',
           'SILVER', 'GROWTH', 1 FROM DUAL
    UNION ALL
    SELECT 'bdg_bifast', 'Bebas Biaya Admin',
           'Kirim transfer hemat dengan jalur BI-Fast minimal 2 kali.', 'zap',
           'BRONZE', 'DISIPLIN', 2 FROM DUAL
    UNION ALL
    SELECT 'bdg_food', 'Hemat Kuliner',
           'Selesaikan quest batas pengeluaran makanan & minuman mingguan.', 'utensils',
           'GOLD', 'HEMAT', 1 FROM DUAL
    UNION ALL
    SELECT 'bdg_shop', 'Smart Shopper',
           'Selesaikan quest kontrol belanja bulanan.', 'shopping',
           'SILVER', 'HEMAT', 1 FROM DUAL
    UNION ALL
    SELECT 'bdg_split', 'Jago Split Bill',
           'Buat permintaan patungan rapi via Sahabat Wondr.', 'users',
           'BRONZE', 'SOSIAL', 1 FROM DUAL
    UNION ALL
    SELECT 'bdg_voucher', 'Pemburu Voucher',
           'Selesaikan Misi Aktivitas Harian atau raih voucher reward tenant partner BNI.', 'ticket',
           'SILVER', 'DISIPLIN', 1 FROM DUAL
) s
ON (t.badge_code = s.badge_code)
WHEN NOT MATCHED THEN
    INSERT (badge_code, title, description, icon_key, tier, category, default_target)
    VALUES (s.badge_code, s.title, s.description, s.icon_key, s.tier, s.category, s.default_target);

-- 14. USER_BADGES (7 Badges across BRONZE/SILVER/GOLD)
MERGE INTO USER_BADGES t
USING (
    SELECT 'bdg_starter' AS id, 'usr_01' AS user_id, 'bdg_starter' AS badge_code, 'Sahabat Awal' AS title,
           'Mulai menggunakan Sahabat Wondr untuk mengelola keuangan.' AS description, 'sparkles' AS icon_key,
           'BRONZE' AS tier, 'HEMAT' AS category, 1 AS progress_current, 1 AS progress_target, 1 AS is_unlocked,
           TIMESTAMP '2026-11-27 10:00:00 +07:00' AS unlocked_at FROM DUAL
    UNION ALL
    SELECT 'bdg_investor', 'usr_01', 'bdg_investor', 'Investor Pemula',
           'Memiliki portofolio aktif di Dana Pensiun (DPLK) untuk masa depan.', 'trending',
           'SILVER', 'GROWTH', 1, 1, 1, TIMESTAMP '2026-11-25 10:00:00 +07:00' FROM DUAL
    UNION ALL
    SELECT 'bdg_bifast', 'usr_01', 'bdg_bifast', 'Bebas Biaya Admin',
           'Kirim transfer hemat dengan jalur BI-Fast minimal 2 kali.', 'zap',
           'BRONZE', 'DISIPLIN', 2, 2, 1, TIMESTAMP '2026-11-26 10:00:00 +07:00' FROM DUAL
    UNION ALL
    SELECT 'bdg_food', 'usr_01', 'bdg_food', 'Hemat Kuliner',
           'Selesaikan quest batas pengeluaran makanan & minuman mingguan.', 'utensils',
           'GOLD', 'HEMAT', 0, 1, 0, NULL FROM DUAL
    UNION ALL
    SELECT 'bdg_shop', 'usr_01', 'bdg_shop', 'Smart Shopper',
           'Selesaikan quest kontrol belanja bulanan.', 'shopping',
           'SILVER', 'HEMAT', 0, 1, 0, NULL FROM DUAL
    UNION ALL
    SELECT 'bdg_split', 'usr_01', 'bdg_split', 'Jago Split Bill',
           'Buat permintaan patungan rapi via Sahabat Wondr.', 'users',
           'BRONZE', 'SOSIAL', 0, 1, 0, NULL FROM DUAL
    UNION ALL
    SELECT 'bdg_voucher', 'usr_01', 'bdg_voucher', 'Pemburu Voucher',
           'Selesaikan Misi Aktivitas Harian atau raih voucher reward tenant partner BNI.', 'ticket',
           'SILVER', 'DISIPLIN', 0, 1, 0, NULL FROM DUAL
) s
ON (t.user_id = s.user_id AND t.badge_code = s.badge_code)
WHEN NOT MATCHED THEN
    INSERT (id, user_id, badge_code, title, description, icon_key, tier, category, progress_current, progress_target, is_unlocked, unlocked_at)
    VALUES (s.id, s.user_id, s.badge_code, s.title, s.description, s.icon_key, s.tier, s.category, s.progress_current, s.progress_target, s.is_unlocked, s.unlocked_at);

-- 15. USER_VOUCHERS
MERGE INTO USER_VOUCHERS t
USING (
    SELECT 'vch_starter' AS id, 'usr_01' AS user_id, NULL AS source_quest_id,
           'Voucher Cashback Kopi Rp10.000' AS title, 'Merchant QRIS Kopi Pilihan' AS merchant_scope,
           10000 AS discount_amount, 'AVAILABLE' AS status, SYSTIMESTAMP + INTERVAL '30' DAY AS expires_at FROM DUAL
) s
ON (t.id = s.id)
WHEN MATCHED THEN
    UPDATE SET t.expires_at = s.expires_at WHERE t.status = 'AVAILABLE'
WHEN NOT MATCHED THEN
    INSERT (id, user_id, source_quest_id, title, merchant_scope, discount_amount, status, expires_at)
    VALUES (s.id, s.user_id, s.source_quest_id, s.title, s.merchant_scope, s.discount_amount, s.status, s.expires_at);
