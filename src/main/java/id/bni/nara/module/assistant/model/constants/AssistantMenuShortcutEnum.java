package id.bni.nara.module.assistant.model.constants;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Allow-listed app menus NARA can point to when a user does not know where a feature lives.
 * Matching is deterministic (no LLM); the mobile app maps each id to a screen. Unavailable
 * entries are "coming soon" tiles NARA answers honestly about, without a button.
 * Order matters: buttons are shown in enum order.
 */
@Getter
public enum AssistantMenuShortcutEnum {

    CREDIT_CARD("Kartu Kredit", true, "kartu\\s*kredit|credit\\s*card|limit\\s+kartu|tagihan\\s+kartu"),
    ACCOUNTS("Rekening Saya", true,
            "rekening\\s*(?:saya|aku|ku)|(?:daftar|semua)\\s+rekening|(?:cek|lihat|sisa)\\s+saldo"
                    + "|saldo\\s*(?:saya|aku|ku)|tabungan|giro|(?:my|check|cek)\\s+balance"),
    PORTFOLIO("Portofolio", true, "portofolio|portfolio|total\\s+aset|aset\\s*(?:saya|aku|ku)|pinjaman"),
    PENSION("Dana Pensiun", true, "pensiun|dplk"),
    TRANSACTION_HISTORY("Riwayat Transaksi", true,
            "riwayat|histori|history|bukti\\s+(?:transfer|transaksi|bayar|pembayaran)|struk|resi"),
    RECAP_SETTINGS("Pengaturan Rekap", true, "(?:atur|pengaturan|setting|ubah)\\s+rekap"),
    FINANCIAL_RECAP("Rekap Keuangan", true, "rekap|laporan\\s+keuangan|ringkasan\\s+(?:keuangan|bulanan)"),
    QRIS("Scan QRIS", true, "qris|scan\\s+qr|qr\\s*code|bayar\\s+(?:pakai|pake|via|lewat)\\s+qr"),
    NEW_RECIPIENT("Tambah Penerima", true,
            "tambah\\s+(?:penerima|kontak|rekening\\s+tujuan)|(?:penerima|rekening\\s+tujuan)\\s+baru"),
    RECIPIENTS("Daftar Penerima", true,
            "daftar\\s+(?:penerima|kontak)|(?:penerima|kontak)\\s+tersimpan"),
    REWARDS("Rewards & Poin", true, "poin|point|voucher|reward|rewards|hadiah"),
    WRAPPED("wondr Wrapped", true, "wrapped|rangkuman\\s+tahun(?:an)?|kilas\\s+balik"),
    PROFILE("Profil Sahabat", true, "profil|profile|level|lencana|badge|xp"),

    TAPCASH("TapCash", false, "tap\\s*cash"),
    BILL_PAYMENT("Bayar & Beli", false,
            "bayar\\s+tagihan|tagihan\\s+(?:listrik|air|pln|pdam|bpjs|internet|wifi)|token\\s+(?:listrik|pln)"
                    + "|pulsa|paket\\s+data|bpjs|pdam|pln"),
    VIRTUAL_ACCOUNT("Virtual Account", false, "virtual\\s+account|va"),
    INTERNATIONAL_TRANSFER("Transfer Luar Negeri", false, "luar\\s+negeri|internasional|international|swift"),
    LIFESTYLE("Lifestyle", false, "lifestyle|tiket|hotel|bioskop");

    private final String label;
    private final boolean available;
    private final Pattern pattern;

    AssistantMenuShortcutEnum(String label, boolean available, String keywordRegex) {
        this.label = label;
        this.available = available;
        // Optional possessive suffix: "kartu kreditku", "poinmu", "saldonya".
        this.pattern = Pattern.compile("\\b(?:" + keywordRegex + ")(?:ku|mu|nya)?\\b",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    /** Every menu whose keywords appear in the message, in enum order. */
    public static List<AssistantMenuShortcutEnum> match(String message) {
        if (message == null || message.isBlank()) {
            return List.of();
        }
        return Arrays.stream(values())
                .filter(menu -> menu.pattern.matcher(message).find())
                .toList();
    }
}
