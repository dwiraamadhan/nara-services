package id.bni.nara.unit;

import id.bni.nara.module.assistant.model.constants.AssistantMenuShortcutEnum;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantMenuShortcutEnumTest {

    @ParameterizedTest
    @CsvSource({
            "kartu kreditku di mana?, CREDIT_CARD",
            "mau lihat portofolio, PORTFOLIO",
            "cek saldo dong, ACCOUNTS",
            "rekeningku ada berapa, ACCOUNTS",
            "dana pensiun aku, PENSION",
            "lihat riwayat transaksi, TRANSACTION_HISTORY",
            "minta bukti transfer kemarin, TRANSACTION_HISTORY",
            "atur rekap mingguan, RECAP_SETTINGS",
            "laporan keuangan bulan ini, FINANCIAL_RECAP",
            "mau scan qr, QRIS",
            "tambah penerima baru, NEW_RECIPIENT",
            "daftar penerima saya, RECIPIENTS",
            "poin wondr aku berapa, REWARDS",
            "buka wrapped, WRAPPED",
            "lencana aku apa aja, PROFILE",
            "isi tapcash, TAPCASH",
            "bayar tagihan pln, BILL_PAYMENT",
            "nomor VA buat bayar, VIRTUAL_ACCOUNT",
            "kirim uang ke luar negeri, INTERNATIONAL_TRANSFER",
            "beli tiket bioskop, LIFESTYLE"
    })
    void match_findsMenu(String message, AssistantMenuShortcutEnum expected) {
        assertThat(AssistantMenuShortcutEnum.match(message)).first().isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cuaca hari ini gimana", "tolong bantu aku dong", "java itu apa", "privasi aku aman?", ""})
    void match_ignoresUnrelatedMessages(String message) {
        assertThat(AssistantMenuShortcutEnum.match(message)).isEmpty();
    }

    @Test
    void match_specificMenuComesBeforeGeneralOne() {
        assertThat(AssistantMenuShortcutEnum.match("atur rekap"))
                .containsExactly(AssistantMenuShortcutEnum.RECAP_SETTINGS, AssistantMenuShortcutEnum.FINANCIAL_RECAP);
    }
}
