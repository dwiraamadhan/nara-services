package id.bni.nara.unit;

import id.bni.nara.common.util.IndonesianNumberParser;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class IndonesianNumberParserTest {

    private final Tier0IndonesianParser parser = new Tier0IndonesianParser();

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource(delimiter = '|', value = {
            // hundreds-of-thousands, the cases that used to be wrong
            "bagi saldo ke dewi dua ratus lima puluh ribu | 250000",
            "uang jajan buat adek seratus lima puluh ribu | 150000",
            "top-up gopay sebesar dua ratus lima puluh ribu | 250000",
            "transfer tiga ratus lima puluh ribu ke andi | 350000",
            "kirim empat ratus ribu | 400000",
            "kirim sembilan ratus sembilan puluh ribu | 990000",
            // tens and teens of thousands
            "eh tolong kasih sinta dua puluh lima ribu | 25000",
            "kirimin ke nabila duit jajan lima puluh ribu | 50000",
            "isi saldo ovo lima puluh ribu dong | 50000",
            "isi gopay lima belas ribu | 15000",
            "isi gopay dua belas ribu | 12000",
            "isi gopay sebelas ribu | 11000",
            "isi gopay sepuluh ribu | 10000",
            "kirim tiga puluh lima ribu | 35000",
            // thousands, millions, billions
            "kirim seribu | 1000",
            "kirim lima ribu | 5000",
            "kirim dua ribu lima ratus | 2500",
            "setorin duit ke rekening ayah satu juta dong | 1000000",
            "kirim sejuta | 1000000",
            "kirim dua juta | 2000000",
            "kirim dua juta lima ratus ribu | 2500000",
            "kirim satu juta dua ratus lima puluh ribu | 1250000",
            "kirim tiga ratus juta | 300000000",
            "kirim satu miliar | 1000000000",
            // half units
            "transfer setengah juta ke Andi | 500000",
            "kirim satu setengah juta | 1500000",
            "kirim dua setengah juta | 2500000",
            // slang and colloquial hundreds
            "isi gopay cepek dong | 100000",
            "kasih budi gocap ya | 50000",
            "tolong tf ke rina gopek sekarang | 500000",
            "eh tolong kirimin siti dua ratus dong | 200000",
            "kirim seratus ribu | 100000",
            "kirim seratus | 100000",
            "kirim dua ratus lima puluh | 250000",
            // digit forms must keep working
            "Transfer ke Andi 500rb | 500000",
            "kirim 1,5 jt ke Siti | 1500000",
            "transfer Rp 250.000 buat Rama | 250000",
            "isi gopay 50k | 50000",
            "kirim 2 juta | 2000000",
            // case and punctuation
            "KIRIM DUA RATUS LIMA PULUH RIBU | 250000",
            "kirim dua ratus lima puluh ribu, ya | 250000",
    })
    void parsesAmounts(String message, long expected) {
        assertThat(parser.parseIndonesianAmount(message.trim())).isEqualTo(expected);
    }

    @ParameterizedTest(name = "\"{0}\" has no amount")
    @CsvSource(delimiter = '|', value = {
            "tolong kirim ke andi",
            "aku punya dua adik",
            "satu rekening saja",
            "lima puluh orang datang",
            "kirim dua ribu lima",
            "kirim lima dua ratus ribu",
            "kirim dua ribu juta lima ratus",
            "kirim dua juta dua juta",
            "kirim setengah",
    })
    void rejectsInvalidOrNumberlessInput(String message) {
        assertThat(parser.parseIndonesianAmount(message)).isNull();
    }

    @Test
    void twoDifferentSpokenAmountsAreAmbiguousAndYieldNoAmount() {
        assertThat(parser.parseIndonesianAmount("kirim lima puluh ribu atau seratus ribu")).isNull();
        // Same amount repeated is fine.
        assertThat(parser.parseIndonesianAmount("kirim lima puluh ribu, iya lima puluh ribu")).isEqualTo(50_000L);
    }

    @Test
    void splitsNumberWordsThatSpeechToTextJoined() {
        assertThat(parser.parseIndonesianAmount("kirim limapuluh ribu")).isEqualTo(50_000L);
        assertThat(parser.parseIndonesianAmount("transfer duaratus ribu")).isEqualTo(200_000L);
        assertThat(parser.parseIndonesianAmount("transfer seratusribu")).isEqualTo(100_000L);
        // Ordinary words that merely start with a number word stay whole.
        assertThat(IndonesianNumberParser.splitJoinedNumberWord("limarta")).containsExactly("limarta");
        assertThat(IndonesianNumberParser.splitJoinedNumberWord("duanya")).containsExactly("duanya");
    }

    @Test
    void stripsAmountPhrasesButKeepsNames() {
        assertThat(IndonesianNumberParser.stripAmountPhrases("ke dewi dua ratus lima puluh ribu").trim())
                .isEqualTo("ke dewi");
        assertThat(IndonesianNumberParser.stripAmountPhrases("ke siti seratus lima puluh ribu dong").replaceAll("\\s+", " "))
                .isEqualTo("ke siti dong");
        // A name that happens to be a number word without any scale is left alone.
        assertThat(IndonesianNumberParser.stripAmountPhrases("ke tiga budi")).isEqualTo("ke tiga budi");
    }

    @Test
    void recipientDoesNotLeakSpokenAmountWords() {
        assertThat(parser.parse("bagi saldo ke dewi dua ratus lima puluh ribu").recipientAlias()).isNull();
        assertThat(parser.extractRecipientQuery("transfer ke dewi dua ratus lima puluh ribu")).isEqualTo("dewi");
        assertThat(parser.extractRecipientQuery("kirim ke siti seratus lima puluh ribu dong")).isEqualTo("siti");
        assertThat(parser.extractRecipientQuery("transfer ke budi dua juta lima ratus ribu")).isEqualTo("budi");
        assertThat(parser.extractRecipientQuery("kirim ke rina gopek")).isEqualTo("rina");
    }
}
