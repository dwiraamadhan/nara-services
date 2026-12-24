package id.bni.nara.unit;

import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.support.AssistantFinancialCalculator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantFinancialCalculatorTest {

    private final AssistantFinancialCalculator calculator =
            new AssistantFinancialCalculator(new Tier0IndonesianParser());

    @Test
    void calculatesExactSplitBillWithIndonesianGroupWord() {
        var reply = calculator.tryCalculateSplitBill("patungan makan 360rb berempat berapa per orang?");
        assertThat(reply).isPresent();
        assertThat(reply.get()).contains("Rp360.000").contains("4 orang").contains("Rp90.000 per orang");
        assertThat(reply.get()).doesNotContain("sisa pembulatan");
    }

    @Test
    void calculatesSplitBillWithRemainderNote() {
        var reply = calculator.tryCalculateSplitBill("split bill 100rb dibagi 3");
        assertThat(reply).isPresent();
        assertThat(reply.get()).contains("Rp100.000").contains("3 orang").contains("Rp33.333 per orang").contains("sisa pembulatan Rp1");
    }

    @Test
    void returnsEmptyWhenSplitBillMissingPeopleOrAmount() {
        assertThat(calculator.tryCalculateSplitBill("mau patungan makan")).isEmpty();
        assertThat(calculator.tryCalculateSplitBill("split bill 200rb buat 1 orang")).isEmpty();
    }

    @Test
    void calculatesMonthlySavingsAccumulation() {
        var reply = calculator.tryCalculateSavingsSimulation("kalau nabung 500rb sebulan selama setahun jadi berapa?");
        assertThat(reply).isPresent();
        assertThat(reply.get()).contains("Rp500.000").contains("1 tahun (12 bulan)").contains("Rp6.000.000");
    }

    @Test
    void calculatesTargetSavingsMonthlyRequirement() {
        var reply = calculator.tryCalculateSavingsSimulation("mau kumpulin 10 juta dalam 5 bulan, per bulan nabung berapa?");
        assertThat(reply).isPresent();
        assertThat(reply.get()).contains("Rp10.000.000").contains("5 bulan").contains("Rp2.000.000 per bulan");
    }

    @Test
    void ignoresOrdinaryMessagesInSavingsCalculator() {
        assertThat(calculator.tryCalculateSavingsSimulation("transfer ke siti 500rb")).isEmpty();
        assertThat(calculator.tryCalculateSavingsSimulation("apa itu tabungan taplus")).isEmpty();
    }
}
