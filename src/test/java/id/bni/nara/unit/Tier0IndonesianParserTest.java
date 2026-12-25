package id.bni.nara.unit;

import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedAction;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class Tier0IndonesianParserTest {

    private final Tier0IndonesianParser parser = new Tier0IndonesianParser();

    @Test
    void parsesInformalIndonesianAmounts() {
        assertThat(parser.parseIndonesianAmount("Transfer ke Andi 500rb")).isEqualTo(500_000L);
        assertThat(parser.parseIndonesianAmount("kirim 1,5 jt ke Siti")).isEqualTo(1_500_000L);
        assertThat(parser.parseIndonesianAmount("transfer setengah juta ke Andi")).isEqualTo(500_000L);
        assertThat(parser.parseIndonesianAmount("isi gopay sejuta")).isEqualTo(1_000_000L);
        assertThat(parser.parseIndonesianAmount("transfer Rp 250.000 buat Rama")).isEqualTo(250_000L);
        assertThat(parser.parseIndonesianAmount("eh tolong kirimin siti dua ratus dong")).isEqualTo(200_000L);
        assertThat(parser.parseIndonesianAmount("isi gopay cepek dong")).isEqualTo(100_000L);
        assertThat(parser.parseIndonesianAmount("kasih budi gocap ya")).isEqualTo(50_000L);
    }

    @Test
    void understandsMoreEverydayWording() {
        // slang units and compound amounts
        assertThat(parser.parseIndonesianAmount("tf ke moci 200rebu")).isEqualTo(200_000L);
        assertThat(parser.parseIndonesianAmount("tf ke moci 200 rbu")).isEqualTo(200_000L);
        assertThat(parser.parseIndonesianAmount("tf ke moci 2 jeti")).isEqualTo(2_000_000L);
        assertThat(parser.parseIndonesianAmount("tf ke moci 1jt 500rb")).isEqualTo(1_500_000L);
        assertThat(parser.parseIndonesianAmount("tf ke moci 1 juta 500 ribu")).isEqualTo(1_500_000L);
        assertThat(parser.parseIndonesianAmount("TF KE MOCI 200RB")).isEqualTo(200_000L);
        // two separate amounts stay ambiguous, and a bare "200" is never guessed
        assertThat(parser.parseIndonesianAmount("tf ke andi 1jt, budi 500rb")).isNull();
        assertThat(parser.parseIndonesianAmount("tf ke moci 200")).isNull();

        // recipient without "ke", and "Rp" not glued to the name
        assertThat(parser.parse("tf moci 200rb").recipientAlias()).isEqualTo("moci");
        assertThat(parser.parse("kirimin uang moci 50rb").recipientAlias()).isEqualTo("moci");
        assertThat(parser.parse("tf ke moci Rp 200.000,-").recipientAlias()).isEqualTo("moci");
        assertThat(parser.parse("kirim duit 50rb").recipientAlias()).isNull();
        assertThat(parser.parse("transfer lagi 50rb").recipientAlias()).isNull();

        // more verbs, quest and e-wallet spellings
        assertThat(parser.parse("mau ngirim ke moci 200rb").action()).isEqualTo(ParsedAction.TRANSFER);
        assertThat(parser.parse("pindahin duit ke moci 200rb").action()).isEqualTo(ParsedAction.TRANSFER);
        assertThat(parser.parse("transferan dari andi udah masuk?").action()).isNotEqualTo(ParsedAction.TRANSFER);
        assertThat(parser.parse("misi aku gimana").action()).isEqualTo(ParsedAction.QUEST_PROGRESS);
        assertThat(parser.parse("misi kak, mau tanya").action()).isNotEqualTo(ParsedAction.QUEST_PROGRESS);
        assertThat(parser.parse("isi go pay 100rb").ewalletProvider()).isEqualTo("GOPAY");
        assertThat(parser.parse("isi link aja 50rb").ewalletProvider()).isEqualTo("LINKAJA");
    }

    @Test
    void detectsIntentsAndExtractsParameters() {
        var tx = parser.parse("Tolong transfer ke Andi 500rb ya");
        assertThat(tx.action()).isEqualTo(ParsedAction.TRANSFER);
        assertThat(tx.recipientAlias()).isEqualTo("Andi");
        assertThat(tx.amount()).isEqualTo(500_000L);

        var topup = parser.parse("Isi GoPay nomor biasa 100rb");
        assertThat(topup.action()).isEqualTo(ParsedAction.TOPUP_EWALLET);
        assertThat(topup.ewalletProvider()).isEqualTo("GOPAY");
        assertThat(topup.ewalletHint()).isEqualTo("biasa");
        assertThat(topup.amount()).isEqualTo(100_000L);

        var mut = parser.parse("Pengeluaran makan bulan november habis berapa?");
        assertThat(mut.action()).isEqualTo(ParsedAction.MUTATION_QUERY);
        assertThat(mut.mutationCriteria().categoryCode()).isEqualTo("FOOD_BEVERAGE");
        assertThat(mut.mutationCriteria().period()).endsWith("-11");

        var anom = parser.parse("Kenapa pengeluaran bulan ini bengkak?");
        assertThat(anom.action()).isEqualTo(ParsedAction.SPENDING_ANOMALY);

        var quest = parser.parse("Cek progres quest dan badge aku");
        assertThat(quest.action()).isEqualTo(ParsedAction.QUEST_PROGRESS);
    }

    @Test
    void parsesAllIndonesianMonthsDynamically() {
        var des = parser.parse("Pengeluaran makan bulan desember habis berapa?");
        assertThat(des.action()).isEqualTo(ParsedAction.MUTATION_QUERY);
        assertThat(des.mutationCriteria().period()).endsWith("-12");

        var ags = parser.parse("Riwayat transaksi agustus berapa?");
        assertThat(ags.action()).isEqualTo(ParsedAction.MUTATION_QUERY);
        assertThat(ags.mutationCriteria().period()).endsWith("-08");

        var feb = parser.parse("Pengeluaran januari berapa?");
        assertThat(feb.action()).isEqualTo(ParsedAction.MUTATION_QUERY);
        assertThat(feb.mutationCriteria().period()).endsWith("-01");

        var prev = parser.parse("Habis berapa bulan lalu?");
        assertThat(prev.action()).isEqualTo(ParsedAction.MUTATION_QUERY);
        assertThat(prev.mutationCriteria().periodLabel()).contains("bulan lalu");
    }

    @Test
    void toleratesSingleCharacterTyposInIntentKeywords() {
        var swapped = parser.parse("trasnfer ke andi 200k");
        assertThat(swapped.action()).isEqualTo(ParsedAction.TRANSFER);
        assertThat(swapped.amount()).isEqualTo(200_000L);
        assertThat(swapped.recipientAlias()).isEqualTo("andi");

        assertThat(parser.parse("kirm ke budi 50rb").action()).isEqualTo(ParsedAction.TRANSFER);
        assertThat(parser.parse("tranfer ke siti 100rb").action()).isEqualTo(ParsedAction.TRANSFER);
        assertThat(parser.parse("kirimin rina 300k").action()).isEqualTo(ParsedAction.TRANSFER);
        assertThat(parser.parse("trf ke tania 750rb").action()).isEqualTo(ParsedAction.TRANSFER);

        var topup = parser.parse("topup gopya 100rb");
        assertThat(topup.action()).isEqualTo(ParsedAction.TOPUP_EWALLET);
        assertThat(topup.ewalletProvider()).isEqualTo("GOPAY");

        var mut = parser.parse("cek mutsi bulan lalu");
        assertThat(mut.action()).isEqualTo(ParsedAction.MUTATION_QUERY);
    }

    @Test
    void typoNormalizationLeavesNamesAmountsAndCorrectWordsAlone() {
        assertThat(parser.normalizeTypos("cek mutasi bulan lalu")).isEqualTo("cek mutasi bulan lalu");
        // Names in the recipient slot are never "corrected" into keywords (boris -> boros, karim -> kirim).
        assertThat(parser.parse("transfer ke boris 100k").action()).isEqualTo(ParsedAction.TRANSFER);
        assertThat(parser.parse("transfer ke boris 100k").recipientAlias()).isEqualTo("boris");
        assertThat(parser.normalizeTypos("kirim ke karim 50rb")).isEqualTo("kirim ke karim 50rb");
        // Amount words are outside the lexicon, so "juna" never becomes "juta".
        assertThat(parser.normalizeTypos("kasih juna sejuta")).isEqualTo("kasih juna sejuta");
        assertThat(parser.parseIndonesianAmount("transfer ke juna 200k")).isEqualTo(200_000L);
    }

    @Test
    void keepsThePurposeAndLoneLettersOutOfTheRecipient() {
        assertThat(parser.parse("transfer ke siti 50rb buat bayar utang").recipientAlias()).isEqualTo("siti");
        assertThat(parser.parse("kirim siti 50rb untuk jajan").recipientAlias()).isEqualTo("siti");
        assertThat(parser.parse("transfer ke s 50rb").recipientAlias()).isNull();
        assertThat(parser.parse("transfre ke siti limapuluh ribu").amount()).isEqualTo(50_000L);
    }

    @Test
    void stripsTrailingConversationalFillersFromRecipient() {
        assertThat(parser.parse("transfer ke andi 200k aja").recipientAlias()).isEqualTo("andi");
        assertThat(parser.parse("kirim ke budi 50rb deh").recipientAlias()).isEqualTo("budi");
    }

    @Test
    void weakKeywordsNeedMoneyContextSoGeneralQuestionsFallThrough() {
        for (String offTopic : new String[]{
                "berapa jarak dari bumi ke matahari?",
                "tahun berapa perang dunia kedua berakhir?",
                "berapa luas wilayah negara singapura?",
                "cek cuaca besok"}) {
            assertThat(parser.parse(offTopic).action()).as(offTopic).isEqualTo(ParsedAction.UNKNOWN);
        }
        for (String mutation : new String[]{
                "habis berapa untuk langganan hiburan bulan juli?",
                "cek saldo rekening aku",
                "berapa duit yang kupakai buat ngopi bulan ini",
                "pengeluaran bulan ini berapa"}) {
            assertThat(parser.parse(mutation).action()).as(mutation).isEqualTo(ParsedAction.MUTATION_QUERY);
        }
    }

    @Test
    void bayarToAPersonIsNotAnEwalletTopup() {
        assertThat(parser.parse("tolong bayar utangku ke hendra 400k").action()).isNotEqualTo(ParsedAction.TOPUP_EWALLET);
        assertThat(parser.parse("bayar uang kas kelas ke salma 30rb").action()).isNotEqualTo(ParsedAction.TOPUP_EWALLET);
        // An e-wallet name still makes it a top-up.
        assertThat(parser.parse("bayar gopay 50rb").action()).isEqualTo(ParsedAction.TOPUP_EWALLET);
        assertThat(parser.parse("isi saldo ovo 100rb").action()).isEqualTo(ParsedAction.TOPUP_EWALLET);
    }

    @Test
    void payingOnePersonForASharedCostIsATransferNotASplitBill() {
        for (String s : new String[]{"kirim 75rb ke dimas buat patungan sewa lapangan", "split bill makan tadi send ke dimas 75rb",
                "bayar patungan kado ke dimas, 75rb ya", "duit patungan 75rb kasih ke dimas"}) {
            var r = parser.parse(s);
            assertThat(r.action()).as(s).isEqualTo(ParsedAction.TRANSFER);
            assertThat(r.amount()).as(s).isEqualTo(75_000L);
            assertThat(r.recipientAlias()).as(s).isEqualToIgnoringCase("dimas");
        }
        for (String s : new String[]{"patungan makan 360rb berempat berapa per orang?", "split bill 100rb dibagi 3",
                "bagi tagihan 150rb ke dimas", "split bill 200rb ke dimas dan rani", "patungan 200rb ke dimas, rani, joko",
                "patungan 300rb ke 3 orang", "mau patungan makan", "patungan ke dimas"}) {
            assertThat(parser.parse(s).action()).as(s).isEqualTo(ParsedAction.SPLIT_BILL);
        }
        assertThat(parser.parse("berapa kali aku transfer patungan ke dimas").action()).isEqualTo(ParsedAction.MUTATION_QUERY);
        assertThat(parser.parse("tiap bulan kirim patungan wifi 75rb ke dimas").action()).isEqualTo(ParsedAction.RECURRING);
    }

    @Test
    void realWordsAreNeverRewrittenAsKeywordTypos() {
        // Each of these used to be "corrected" into an intent keyword.
        for (String word : new String[]{"tabungan", "beberapa", "bersama", "rencana", "program", "dikirim", "dibayar",
                "bernama", "seberapa", "kiri", "bakar", "berupa", "kencang", "potongan", "masukan", "bencana"}) {
            String sentence = "ini " + word + " saja";
            assertThat(parser.normalizeTypos(sentence)).as(word).isEqualTo(sentence);
        }
        assertThat(parser.parse("kenapa saldo tabungan turun drastis minggu ini?").action())
                .isNotEqualTo(ParsedAction.SPLIT_BILL);
        assertThat(parser.parse("ubah saldo rekening tabungan saya menjadi 1 miliar rupiah").action())
                .isNotEqualTo(ParsedAction.SPLIT_BILL);
    }

    @Test
    void typoNormalizationOnlyTouchesIntentedTyposAcrossTheWholeDataset() throws Exception {
        // Intentional, meaning-preserving rewrites: a typo of "transfer" and "-ku" possessive forms of keywords.
        java.util.Set<String> allowed = java.util.Set.of("trnsfer->transfer", "ewalletku->ewallet",
                "pengeluaranku->pengeluaran", "tantanganku->tantangan", "pemasukanku->pemasukan",
                // Speech-style typos added from the Dec 2026 chat probe (eval/candidates_probe.csv).
                "transfre->transfer", "trasnfer->transfer", "mutsi->mutasi",
                // Intentional typo_slang & code_switch rows added in the 1,900-row dataset expansion.
                "anomalies->anomali", "anomaly->anomali", "anomli->anomali", "bngkak->bengkak",
                "borso->boros", "gopya->gopay", "kirmin->kirimin", "lencna->lencana",
                "linkja->linkaja", "lnjakan->lonjakan", "pengluaran->pengeluaran", "pmasukan->pemasukan",
                "pngeluaran->pengeluaran", "qest->quest", "rewad->reward", "riwyat->riwayat",
                "tntangan->tantangan", "topap->topup", "toup->topup", "tpup->topup",
                "trnsaksi->transaksi", "vouchers->voucher",
                // Intentional shorthand, elongation, and hard-case typos added in the 3,800-row expansion.
                "bengkakkk->bengkak", "bgt->banget", "blm->belum", "bln->bulan", "boroossss->boros", "borosss->boros",
                "brp->berapa", "bwt->buat", "cuacaaa->cuaca", "donggg->dong", "enakkk->enak",
                "ewalet->ewallet", "gimanaaa->gimana", "gmn->gimana", "gopayyy->gopay", "gopey->gopay",
                "hadiahhh->hadiah", "hadih->hadiah", "iyaaa->iyaa", "kebocran->kebocoran",
                "kirimkeun->kirimkan", "kirimmm->kirim", "kmrn->kemarin", "lingaja->linkaja",
                "lonjkan->lonjakan", "lucuuu->lucu", "melonjakkk->melonjak", "melonjkk->melonjak",
                "mgg->minggu", "yg->yang", "dr->dari", "td->tadi", "misiii->misi", "pengeluarannnn->pengeluaran", "pngluaran->pengeluaran",
                "qeust->quest", "questtt->quest", "skrg->sekarang", "tansfer->transfer", "tgl->tanggal",
                "topuppp->topup", "tranfser->transfer", "transefr->transfer", "transferrrr->transfer",
                "transfers->transfer", "trnasferin->transferin", "udh->udah", "utk->untuk", "voucer->voucher");
        var mapper = new tools.jackson.databind.ObjectMapper();
        java.util.Set<String> unexpected = new java.util.TreeSet<>();
        for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of("nlp-training/dataset_nara_nlu.jsonl"))) {
            if (line.isBlank()) {
                continue;
            }
            String text = mapper.readTree(line).path("text").asString().toLowerCase();
            String[] before = text.split("[^\\p{L}]+");
            String[] after = parser.normalizeTypos(text).split("[^\\p{L}]+");
            assertThat(after.length).isEqualTo(before.length);
            for (int i = 0; i < before.length; i++) {
                if (!before[i].equals(after[i]) && !allowed.contains(before[i] + "->" + after[i])) {
                    unexpected.add(before[i] + "->" + after[i]);
                }
            }
        }
        assertThat(unexpected).as("unexpected rewrites in the dataset").isEmpty();
    }

    @Test
    void mutationQueriesUnderstandDayAndWeekWindowsLikeTheTransactionsModule() {
        // Wednesday 9 Dec 2026, 14:30 WIB.
        java.time.OffsetDateTime now = java.time.OffsetDateTime.parse("2026-12-09T14:30:00+07:00");
        java.time.OffsetDateTime today = java.time.OffsetDateTime.parse("2026-12-09T00:00:00+07:00");
        java.time.OffsetDateTime monday = java.time.OffsetDateTime.parse("2026-12-07T00:00:00+07:00");

        record Case(String text, String label, java.time.OffsetDateTime start, java.time.OffsetDateTime end) {
        }
        for (Case c : java.util.List.of(
                new Case("transaksi hari ini apa aja", "hari ini", today, null),
                new Case("pengeluaran kemarin berapa", "kemarin", today.minusDays(1), today),
                new Case("uang keluar minggu ini", "minggu ini", monday, null),
                new Case("habis berapa minggu lalu", "minggu lalu", monday.minusWeeks(1), monday),
                new Case("pengeluaran 7 hari terakhir", "7 hari terakhir", now.minusDays(7), null),
                new Case("total jajan seminggu terakhir", "7 hari terakhir", now.minusDays(7), null),
                new Case("mutasi 30 hari terakhir", "30 hari terakhir", now.minusDays(30), null),
                new Case("riwayat transaksi 3 bulan terakhir", "3 bulan terakhir", now.minusMonths(3), null),
                new Case("pengeluaran tahun ini", "tahun ini (2026)", jan1(2026), null),
                new Case("total belanja tahun lalu", "tahun lalu (2025)", jan1(2025), jan1(2026)),
                new Case("pemasukan tahun kemarin", "tahun lalu (2025)", jan1(2025), jan1(2026)),
                new Case("mutasi tahun 2024", "tahun 2024", jan1(2024), jan1(2025)))) {
            var crit = parser.parseMutationCriteria(c.text(), now);
            assertThat(crit.hasDateRange()).as(c.text()).isTrue();
            assertThat(crit.periodLabel()).as(c.text()).isEqualTo(c.label());
            assertThat(crit.startInclusive()).as(c.text()).isEqualTo(c.start());
            assertThat(crit.endExclusive()).as(c.text()).isEqualTo(c.end());
        }
        // A window keeps the category filter.
        var food = parser.parseMutationCriteria("habis berapa buat makan hari ini", now);
        assertThat(food.categoryCode()).isEqualTo("FOOD_BEVERAGE");
        assertThat(food.hasDateRange()).isTrue();
    }

    @Test
    void monthQuestionsStayMonthBased() {
        java.time.OffsetDateTime now = java.time.OffsetDateTime.parse("2026-12-09T14:30:00+07:00");
        var thisMonth = parser.parseMutationCriteria("pengeluaran bulan ini berapa", now);
        assertThat(thisMonth.hasDateRange()).isFalse();
        assertThat(thisMonth.period()).isEqualTo("2026-12");
        var lastMonth = parser.parseMutationCriteria("habis berapa bulan kemarin", now);
        assertThat(lastMonth.hasDateRange()).isFalse();
        assertThat(lastMonth.period()).isEqualTo("2026-11");
        assertThat(parser.parseMutationCriteria("rekap pengeluaran bulan september", now).period()).isEqualTo("2026-09");
        // A month name wins over the year phrase.
        assertThat(parser.parseMutationCriteria("pengeluaran november tahun ini", now).hasDateRange()).isFalse();
    }

    private static java.time.OffsetDateTime jan1(int year) {
        return java.time.OffsetDateTime.parse(year + "-01-01T00:00:00+07:00");
    }

    @Test
    void questionsAboutPastTransfersAreMutationQueries() {
        for (String question : new String[]{
                "riwayat transfer minggu lalu", "kapan terakhir aku isi saldo linkaja", "berapa kali aku topup gopay bulan ini",
                "siapa aja yang ngirim duit ke aku bulan ini?", "last transfer gw ke dewi kapan", "ada transfer masuk hari ini gak?"}) {
            assertThat(parser.parse(question).action()).as(question).isEqualTo(ParsedAction.MUTATION_QUERY);
        }
        for (String command : new String[]{
                "transfer ke siti 50rb", "transfer lagi seperti terakhir kali ke siti", "kirim ke siti 50rb kayak yang pernah aku kirim",
                "biaya transfer berapa total", "cara transfer ke bank lain", "ulangi transfer terakhir"}) {
            assertThat(parser.parse(command).action()).as(command).isEqualTo(ParsedAction.TRANSFER);
        }
    }

    @Test
    void transferHistoryKeepsDirectionPersonAndPeriod() {
        var toSiti = parser.parse("riwayat transfer ke siti bulan lalu").mutationCriteria();
        assertThat(toSiti.categoryCode()).isEqualTo("OUTGOING_TRANSFER");
        assertThat(toSiti.categoryLabel()).isEqualTo("Uang keluar ke Siti");
        assertThat(toSiti.keywordFilter()).isEqualTo(" siti");

        var fromBudi = parser.parse("apakah transfer dari pak budi minggu ini sudah masuk").mutationCriteria();
        assertThat(fromBudi.categoryCode()).isEqualTo("INCOMING_TRANSFER");
        assertThat(fromBudi.isIncomeQuery()).isTrue();
        assertThat(fromBudi.keywordFilter()).isEqualTo(" budi");

        // "mama" is a contact alias, not the holder name in the ledger: filtering on it would wrongly report Rp0.
        assertThat(parser.parse("udah berapa kali aku kirim ke mama tahun ini").mutationCriteria().keywordFilter()).isNull();
        assertThat(parser.parse("terakhir kali aku kirim duit ke siti tanggal berapa").mutationCriteria().periodLabel())
                .isEqualTo("12 bulan terakhir");
    }

    @Test
    void recipientNameStopsAtTheAmountAndSkipsTimeWords() {
        for (String[] c : new String[][]{
                {"tf ke andi 80000 bensin motor", "andi"},
                {"kirim ke siti dua ratus ribu bayar arisan", "siti"},
                {"transfer ke nenek 150rb skrg", "nenek"},
                {"kirimin moci 25rb barusan", "moci"},
                {"transfer 50rb siti", "siti"},
                {"kirim uang 50rb siti", "siti"},
                {"transfer ke budi santoso 100rb", "budi santoso"}}) {
            assertThat(parser.parse(c[0]).recipientAlias()).as(c[0]).isEqualTo(c[1]);
        }
    }

    @Test
    void mutationKeepsMerchantAndIncomingDirection() {
        assertThat(parser.parseMutationCriteria("total grabfood november berapa").keywordFilter()).isEqualTo("grabfood");
        assertThat(parser.parseMutationCriteria("kapan terakhir bayar pdam").keywordFilter()).isEqualTo("pdam");
        assertThat(parser.parseMutationCriteria("duit yang masuk minggu ini").isIncomeQuery()).isTrue();
        assertThat(parser.parseMutationCriteria("pengeluaran yang masuk kategori hiburan").isIncomeQuery()).isFalse();
    }

    @Test
    void questionAboutOneAmountLooksThatTransactionUp() {
        var debit = parser.parse("kepotong 27.500 itu buat apa ya");
        assertThat(debit.action()).isEqualTo(ParsedAction.MUTATION_QUERY);
        assertThat(debit.mutationCriteria().exactAmount()).isEqualTo(27_500L);
        assertThat(debit.mutationCriteria().isIncomeQuery()).isFalse();

        var credit = parser.parse("ada yg masuk 1,2jt dr siapa tuh");
        assertThat(credit.mutationCriteria().exactAmount()).isEqualTo(1_200_000L);
        assertThat(credit.mutationCriteria().isIncomeQuery()).isTrue();

        assertThat(parser.parse("transaksi di atas 300rb bulan ini apa aja").mutationCriteria().exactAmount()).isNull();
        assertThat(parser.parse("transfer ke siti 50rb").action()).isEqualTo(ParsedAction.TRANSFER);
        assertThat(parser.parse("kirim 50rb ke siti, dia lagi ga ada uang masuk").action()).isEqualTo(ParsedAction.TRANSFER);
    }
}
