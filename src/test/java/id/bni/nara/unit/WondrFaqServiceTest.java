package id.bni.nara.unit;

import id.bni.nara.module.assistant.model.constants.AssistantIntentTypeEnum;
import id.bni.nara.module.assistant.model.dto.response.AssistantNavigationPayload;
import id.bni.nara.module.assistant.service.WondrFaqService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class WondrFaqServiceTest {

    private final WondrFaqService faqService = new WondrFaqService();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "apa itu taplus | bni-taplus",
            "apa itu tapls | bni-taplus",
            "biaya bifst antar bank berapa | bni-bifast",
            "apa itu wondr wraped | wondr-wrapped",
            "apa itu tapluuuus | bni-taplus",
            "apa itu bni taplus muda | bni-taplus-muda",
            "bedanya taplus biasa sama taplus muda apa | bni-taplus-muda",
            "biaya transfer bi fast di wondr berapa | bni-bifast",
            "tarif bifast antar bank berapa ya | bni-bifast",
            "apa itu fitur wondr wrapped | wondr-wrapped",
            "nomor call center bni berapa | bni-call-cs",
            "apa yang terjadi kalau salah pin 3 kali | wondr-pin-security",
            "apa itu ai privacy vault di wondr | wondr-privacy-vault",
            "gimana cara bayar pakai qris di wondr | bni-qris",
            "info suku bunga deposito bni dong | bni-deposito",
            "cara dapat wondr poin dan healthy xp gimana | wondr-quest-poin",
            "berapa lama draf transfer nara berlaku | wondr-draft-edit",
            "apakah nara bisa pakai perintah suara | wondr-voice-nara",
            "apa itu dplk bni simponi | bni-dplk-pensiun"
    })
    void matchesCuratedBniAndWondrFaqs(String query, String expectedArticleId) {
        var match = faqService.findBestMatch(query);
        assertThat(match).as(query).isPresent();
        assertThat(match.get().article().id()).as(query).isEqualTo(expectedArticleId);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "resep nasi goreng enak gimana",
            "cuaca jakarta besok hujan atau cerah",
            "berapa harga saham bank mandiri hari ini",
            "siapa presiden pertama indonesia",
            "jelaskan hukum newton kedua dalam fisika",
            "berapa jarak bumi ke bulan",
            "rekomendasi film bagus malam ini",
            "asdfghjkl"
    })
    void ignoresOutOfScopeQueries(String query) {
        assertThat(faqService.findBestMatch(query)).as(query).isEmpty();
    }

    @Test
    void returnsNavigationPayloadWhenShortcutsExistAndGeneralHelpOtherwise() {
        var wrappedResp = faqService.findAnswerResponse("apa itu fitur wondr wrapped").orElseThrow();
        assertThat(wrappedResp.intentType()).isEqualTo(AssistantIntentTypeEnum.NAVIGATION.name());
        assertThat(wrappedResp.payload()).isInstanceOf(AssistantNavigationPayload.class);
        var nav = (AssistantNavigationPayload) wrappedResp.payload();
        assertThat(nav.shortcuts()).extracting(AssistantNavigationPayload.Shortcut::id).contains("WRAPPED");

        var pinResp = faqService.findAnswerResponse("apa yang terjadi kalau salah pin 3 kali").orElseThrow();
        assertThat(pinResp.intentType()).isEqualTo(AssistantIntentTypeEnum.GENERAL_HELP.name());
        assertThat(pinResp.payload()).isNull();
        assertThat(pinResp.replyText()).contains("15 menit");
    }
}
