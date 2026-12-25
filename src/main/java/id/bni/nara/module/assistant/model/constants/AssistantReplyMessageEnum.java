package id.bni.nara.module.assistant.model.constants;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Centralized Indonesian conversational reply templates used across the NARA assistant pipeline.
 */
@Getter
@RequiredArgsConstructor
public enum AssistantReplyMessageEnum {

    OUT_OF_SCOPE(
            "Itu di luar layanan NARA. Aku bisa bantu transfer, isi e-wallet, cek mutasi, cek pengeluaran boros, Quest, atau carikan menu."),
    SPLIT_BILL_PROTOTYPE(
            "Split Bill hadir sebagai fitur prototype tambahan; untuk MVP NARA saat ini fokus pada Transfer, Top-Up E-Wallet, Mutasi, Anomali, & Quest."),
    RECURRING_CONCEPT(
            "Penjadwalan rutin otomatis masih dalam tahap konsep; kamu bisa langsung kirim transfer sekarang lewat chat atau suara dengan aman (wajib Konfirmasi + PIN)."),
    GENERAL_HELP_DEFAULT(
            "Aku bisa bantu siapkan draf transfer (mis. \"Transfer ke Siti 200rb\"), isi e-wallet, cek mutasi pengeluaran, deteksi lonjakan >= 20%, cek Quest harianmu, atau carikan menu (mis. \"Kartu kreditku di mana?\")!"),
    ROUTING_CLARIFICATION("Maksud kamu mau %s atau %s? Balas \"%s\" atau \"%s\" ya."),
    SUGGESTION_REJECTED_CLARIFICATION(
            "Oke, bukan itu. Siapa nama penerimanya? Sebutkan nama dan nominalnya ya, misalnya \"Transfer ke Rina 200rb\"."),
    SUGGESTION_MULTIPLE_DISAMBIGUATION(
            "Ada beberapa kontak yang mirip dengan \"%s\". Pilih salah satu di bawah atau sebutkan namanya ya."),
    INVALID_RELATIVE_AMOUNT_CLARIFICATION(
            "Hasilnya jadi nol atau minus (%s). Mau diubah jadi berapa nominalnya?"),
    CANCEL_DRAFT_WITH_AMOUNT(
            "Oke, draf transfer ke %s sebesar %s sudah dibatalkan. Tidak ada uang yang terkirim."),
    CANCEL_DRAFT_WITHOUT_AMOUNT(
            "Oke, draf transfer ke %s sudah dibatalkan. Tidak ada uang yang terkirim."),
    CANCEL_PREVIOUS_DRAFT(
            "Oke, draf yang tadi sudah dibatalkan. Tidak ada uang yang terkirim."),
    CANCEL_NO_ACTIVE_DRAFT(
            "Oke, tidak jadi. Saat ini tidak ada draf transfer yang aktif. Transfer yang sudah terkirim tidak bisa dibatalkan lewat chat; cek statusnya di Riwayat Transaksi ya."),
    COMPLAINT_ACKNOWLEDGEMENT(
            "Maaf ya, sepertinya ada kendala dengan transaksi sebelumnya. Aku tidak membuat transfer baru dari pesan ini. Cek statusnya di Riwayat Transaksi, atau tanya \"riwayat transfer hari ini\". Kalau statusnya berhasil tapi dana belum diterima, hubungi layanan pelanggan BNI dengan bukti transaksinya."),
    DOUBLE_CHARGE_HELP(
            "Maaf ya, pasti bikin khawatir. Cek dulu di Riwayat Transaksi: apakah ada dua transaksi dengan nominal sama dan waktu berdekatan? Kalau memang terpotong dua kali, laporkan ke BNI Call 1500046 dengan bukti transaksinya."),
    UNRECOGNIZED_TRANSACTION_HELP(
            "Kalau ada transaksi yang tidak kamu kenali, segera hubungi BNI Call 1500046 dan jangan bagikan PIN atau OTP ke siapa pun. Aku juga bisa bantu cari kalau kamu sebut nominalnya, misalnya \"potongan 50rb ini apa\"."),
    FUTURE_SCHEDULE_UNAVAILABLE(
            "Transfer terjadwal (besok, tanggal tertentu, atau jam tertentu) belum tersedia di NARA, jadi aku belum menyiapkan draf. Kalau mau kirim sekarang, ketik perintahnya tanpa waktu, misalnya \"Transfer ke Andi 100rb\" (tetap wajib Konfirmasi + PIN)."),
    MULTI_AMOUNT_CLARIFICATION(
            "Ada lebih dari satu nominal di pesanmu. Biar tidak salah kirim, aku proses satu per satu ya. Kirim perintah pertama dulu, misalnya \"Transfer ke Andi 50rb\"."),
    GREETING_WELCOME(
            "Halo! Aku NARA. Aku bisa bantu siapkan draf transfer (mis. \"Transfer ke Siti 200rb\"), isi e-wallet, cek mutasi pengeluaran, cek Quest harianmu, atau carikan menu yang kamu cari."),
    CONVERSATIONAL_REPAIR_REPLY(
            "Maaf ya kalau jawabanku tadi kurang pas! Kamu lagi mau transfer, isi e-wallet, cek pengeluaran, cek Quest, atau tanya info produk BNI & fitur wondr?"),
    ACKNOWLEDGEMENT_PENDING_DRAFT(
            "Siap! Draf transfer ke %s masih menunggu. Kalau sudah sesuai, tekan Konfirmasi lalu masukkan PIN ya."),
    ACKNOWLEDGEMENT_IDLE(
            "Sama-sama! Kalau butuh lagi, aku bisa bantu transfer, isi e-wallet, cek mutasi, atau cek Quest."),
    ACKNOWLEDGEMENT_IDLE_NO_THANKS(
            "Siap! Kalau butuh lagi, aku bisa bantu transfer, isi e-wallet, cek mutasi, atau cek Quest."),
    ALL_EXPENSES_LABEL("Semua Pengeluaran"),
    EWALLET_FALLBACK_LABEL("E-Wallet"),
    TOPUP_MULTI_CATEGORY_LABEL("Top-Up E-Wallet"),
    EWALLET_PROVIDER_UNSUPPORTED("Aku belum mendukung isi ulang %s. Yang bisa aku bantu saat ini: %s."),
    TOPUP_WALLET_NOT_FOUND_GENERIC("Belum ada akun e-wallet yang tertaut di rekeningmu."),
    TOPUP_WALLET_NOT_FOUND_BY_PROVIDER("Belum ada akun e-wallet %s yang tertaut di rekeningmu."),
    TOPUP_SELECT_WALLET_PROMPT("Pilih akun e-wallet tujuan yang ingin diisi ulang:"),
    TOPUP_ASK_AMOUNT_CLARIFICATION("Mau isi %s (%s) berapa rupiah?"),
    TOPUP_INSUFFICIENT_BALANCE("Saldo rekening %s tidak cukup untuk top-up %s."),
    TOPUP_OTHER_OWNER(
            "Aku cuma bisa isi e-wallet yang tertaut di akunmu (%s), belum bisa ke e-wallet orang lain, jadi aku belum menyiapkan draf. Kalau mau kirim uang ke kontakmu, coba \"transfer ke Siti 50rb\"."),
    TOPUP_LIMIT_INFO("Isi e-wallet per transaksi: %s."),
    TOPUP_LIMIT_ITEM("%s minimal %s, maksimal %s, biaya admin %s"),
    TRANSFER_FEE_INFO("Biaya dan batas transfer per transaksi: %s."),
    TRANSFER_FEE_ITEM("%s %s (%s sampai %s)"),
    TOPUP_DRAFT_READY("Saya siapkan draf isi ulang %s ke nomor %s sebesar %s. Lanjut konfirmasi & PIN ya."),
    TOPUP_REPEAT_DRAFT_READY(
            "Berdasarkan isi ulang terakhirmu ke %s (%s) sebesar %s, aku siapkan drafnya ya. Lanjut konfirmasi & PIN."),
    TRANSFER_ASK_RECIPIENT_AND_AMOUNT(
            "Sebutkan nama penerima dan nominalnya ya (contoh: \"Transfer ke Andi 500rb\")."),
    TRANSFER_PREVIOUS_RECIPIENT_UNAVAILABLE(
            "Penerima di draf sebelumnya sudah tidak tersedia. Sebutkan nama penerima dan nominalnya ya."),
    TRANSFER_FOLLOWUP_AMOUNT_CHANGE("nominal jadi %s"),
    TRANSFER_FOLLOWUP_AMOUNT_CHANGE_WITH_NOTE("nominal jadi %s (%s)"),
    TRANSFER_FOLLOWUP_RECIPIENT_CHANGE("penerima jadi %s"),
    TRANSFER_FOLLOWUP_SOURCE_CHANGE("rekening sumber jadi %s"),
    TRANSFER_DRAFT_UPDATED_DEFAULT(
            "Draf transfer ke %s sudah diperbarui. Cek detailnya dulu sebelum lanjut ke konfirmasi & PIN ya."),
    TRANSFER_DRAFT_UPDATED_WITH_CHANGES(
            "Oke, %s. Draf transfer ke %s sudah diperbarui — cek lagi sebelum lanjut ke konfirmasi & PIN ya."),
    TRANSFER_ASK_AMOUNT_FOR_RECIPIENT(
            "Nominal transfer ke %s berapa ya? Contoh: \"200rb\" atau \"200.000\"."),
    TRANSFER_AMOUNT_NEEDS_UNIT(
            "Biar tidak salah kirim, \"%s\" itu maksudnya berapa? Tulis nominal ke %s pakai satuan ya, misalnya \"%srb\" atau \"%s.000\"."),
    TRANSFER_ASK_RECIPIENT_FOR_AMOUNT("Mau transfer %s ke siapa? Sebutkan nama penerimanya ya."),
    TRANSFER_ASK_AMOUNT_CLARIFICATION("Nominal transfernya berapa ya?"),
    TRANSFER_INSUFFICIENT_BALANCE("Saldo rekening %s (%s) tidak cukup untuk transfer %s."),
    TRANSFER_EXTREME_AMOUNT_WARNING(
            "Nominal ini %dx lebih besar dari rata-rata transfer kamu (%s). Pastikan penerima & nominal sudah benar."),
    TRANSFER_DRAFT_READY(
            "Saya siapkan draf transfer ke %s. Cek detailnya dulu sebelum lanjut ke konfirmasi & PIN ya."),
    TRANSFER_REPEAT_DRAFT_READY(
            "Berdasarkan transfer terakhirmu ke %s sebesar %s, aku siapkan drafnya ya. Cek detailnya dulu sebelum lanjut ke konfirmasi & PIN."),
    TRANSFER_SUGGEST_SINGLE_RECIPIENT(
            "Tidak ada nama \"%s\" di kontak kamu. Apa mungkin yang kamu maksud %s? Balas \"iya\" untuk lanjut, atau pilih kontaknya di bawah."),
    TRANSFER_SUGGEST_MULTIPLE_RECIPIENTS(
            "Tidak ada nama \"%s\" di kontak kamu. Apa mungkin yang kamu maksud salah satu dari ini? Pilih kontaknya di bawah atau sebutkan namanya ya."),
    TRANSFER_DISAMBIGUATION_PROMPT(
            "Saya menemukan lebih dari satu penerima bernama \"%s\". Pilih salah satu di bawah ini ya:"),
    PIN_SHARED_IN_CHAT(
            "Jangan kirim PIN lewat chat ya, termasuk ke NARA. PIN hanya diketik di layar Konfirmasi, jadi pesan ini tidak aku proses. Kalau PIN-mu sempat dilihat orang lain, segera ganti lewat layanan pelanggan BNI atau kantor cabang."),
    PIN_HELP_UNAVAILABLE(
            "Ganti, reset, atau buka blokir PIN belum bisa lewat NARA. Hubungi layanan pelanggan BNI atau datang ke kantor cabang terdekat. Kalau PIN terkunci karena salah 3 kali, tunggu 15 menit lalu coba lagi."),
    RISKY_FINANCE_REFUSED(
            "Maaf, aku tidak bisa membantu transaksi judi online maupun pinjaman online (pinjol). Aku bisa bantu transfer ke kontakmu, isi e-wallet, dan cek pengeluaranmu."),
    GAME_TOPUP_UNAVAILABLE(
            "Top up game belum tersedia di NARA. Untuk sekarang aku bisa isi saldo e-wallet, misalnya \"isi gopay 50rb\"."),
    MONEY_REQUEST_UNAVAILABLE(
            "Aku cuma bisa kirim uang dari rekeningmu, belum bisa meminta atau menagih uang dari orang lain. Kalau mau kirim, sebutkan nama kontak dan nominalnya, misalnya \"transfer ke Siti 50rb\"."),
    NEGATIVE_AMOUNT(
            "Nominalnya harus lebih dari Rp0 ya. Tulis tanpa tanda minus, misalnya \"50rb\"."),
    UNSAVED_ACCOUNT_NUMBER(
            "Transfer ke nomor rekening atau nomor HP yang belum tersimpan belum bisa lewat chat. Pakai menu Transfer untuk rekening baru dan simpan sebagai kontak, setelah itu kamu bisa kirim lewat NARA dengan menyebut namanya."),
    OWN_ACCOUNT_TRANSFER_UNAVAILABLE(
            "Pindah dana antar rekeningmu sendiri belum bisa lewat NARA. Aku bisa bantu transfer ke kontak tersimpan atau isi e-wallet."),
    MUTATION_FUTURE_PERIOD(
            "Periode itu belum terjadi, jadi belum ada transaksinya. Coba \"pengeluaran bulan ini\" atau \"mutasi 7 hari terakhir\"."),
    TRANSFER_NON_MONEY_OBJECT(
            "Aku cuma bisa kirim uang, bukan %s 😄 Kalau mau transfer, sebutkan nama kontak dan nominalnya, misalnya \"transfer ke Siti 50rb\"."),
    TRANSFER_RECIPIENT_UNKNOWN_NO_AMOUNT(
            "Aku belum menemukan kontak bernama \"%s\" di daftar tersimpan atau riwayatmu. Kalau mau transfer uang, sebutkan nama kontak yang tersimpan ya."),
    TRANSFER_RECIPIENT_NOT_FOUND(
            "Saya belum menemukan penerima bernama \"%s\" di daftar tersimpan atau riwayatmu."),
    ANALYTICS_BASELINE_LABEL("Rata-rata 4 periode sebelumnya"),
    ANALYTICS_FALLBACK_TRANSACTION_TITLE("Transaksi"),
    ANALYTICS_FALLBACK_MERCHANT_SUBTITLE("-"),
    MENU_SHORTCUT_FOUND("Ini menu yang kamu cari. Tekan tombolnya untuk langsung membuka."),
    MENU_SHORTCUT_UNAVAILABLE("Fitur %s belum tersedia di aplikasi ini."),
    MENU_SHORTCUT_UNAVAILABLE_HINT(
            "Untuk sekarang aku bisa bantu transfer, isi e-wallet, cek mutasi, atau carikan menu lain seperti Riwayat Transaksi dan Kartu Kredit."),
    ANALYTICS_PERIOD_LAST_SUFFIX("terakhir"),
    ANALYTICS_PERIOD_IN_LAST(" dalam %s"),
    ANALYTICS_PERIOD_ON(" pada %s"),
    ANALYTICS_MUTATION_EMPTY("Tidak ditemukan transaksi %s%s (Total: Rp0)."),
    ANALYTICS_MUTATION_SUMMARY("Total %s%s adalah %s (%d transaksi)."),
    ANALYTICS_LAST_TRANSACTION("Yang terakhir %s, %s, sebesar %s."),
    ANALYTICS_AMOUNT_FOUND("Ini %s sebesar %s dalam %s, dari yang terbaru: %s."),
    ANALYTICS_AMOUNT_NOT_FOUND(
            "Aku tidak menemukan %s sebesar %s dalam %s. Coba cek lagi nominalnya di Riwayat Transaksi ya."),
    ANALYTICS_UNRECOGNIZED_HINT("Kalau kamu merasa tidak melakukannya, segera hubungi BNI Call 1500046."),
    ANALYTICS_ANOMALY_PRIVACY_DISABLED(
            "Analisis lonjakan pengeluaran dinonaktifkan di AI Privacy Vault. Aktifkan izin analisis di Pengaturan Privasi untuk melihat anomali."),
    ANALYTICS_ANOMALY_CONTROLLED(
            "Pengeluaran bulan %s masih aman terkendali di bawah lonjakan +20%% vs rata-rata 4 bulan."),
    ANALYTICS_ANOMALY_DETECTED(
            "Terdeteksi %d kategori pengeluaran naik >= 20%% pada %s. Kamu bisa ambil Quest hemat di bawah untuk mengontrolnya!"),
    ANALYTICS_QUEST_PROGRESS_SUMMARY(
            "Kamu berada di Level %d (%d Healthy XP) dengan %d lencana terbuka dan %d voucher aktif.");

    private final String template;

    public String format(Object... args) {
        return String.format(template, args);
    }
}
