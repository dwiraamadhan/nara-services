package id.bni.nara.unit;

import id.bni.nara.common.config.AiProviderProperties;
import id.bni.nara.module.assistant.ai.OnnxLocalNluProvider;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Temperature scaling read from labels.json ("temperature", written by train_and_export_onnx.py --calibrate). */
class OnnxTemperatureTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void temperatureSoftensProbabilitiesWithoutChangingTheWinner() {
        float[] logits = {4.0f, 1.0f, 0.5f};
        double[] plain = OnnxLocalNluProvider.softmax(logits, 1.0);
        double[] soft = OnnxLocalNluProvider.softmax(logits, 2.0);
        double[] sharp = OnnxLocalNluProvider.softmax(logits, 0.5);

        assertThat(soft[0]).isLessThan(plain[0]).isGreaterThan(soft[1]);
        assertThat(sharp[0]).isGreaterThan(plain[0]);
        assertThat(soft[0] + soft[1] + soft[2]).isCloseTo(1.0, within(1e-9));
        // Bad values fall back to plain softmax.
        assertThat(OnnxLocalNluProvider.softmax(logits, 0.0)).containsExactly(plain, within(1e-12));
        assertThat(OnnxLocalNluProvider.softmax(logits, Double.NaN)).containsExactly(plain, within(1e-12));
    }

    @Test
    void readsTemperatureFromLabelsJsonWithSafeDefaults() {
        assertThat(OnnxLocalNluProvider.readTemperature(mapper.readTree("{}"))).isEqualTo(1.0);
        assertThat(OnnxLocalNluProvider.readTemperature(mapper.readTree("{\"temperature\": 1.35}"))).isEqualTo(1.35);
        assertThat(OnnxLocalNluProvider.readTemperature(mapper.readTree("{\"temperature\": -2}"))).isEqualTo(1.0);
        assertThat(OnnxLocalNluProvider.readTemperature(mapper.readTree("{\"temperature\": 0}"))).isEqualTo(1.0);
        assertThat(OnnxLocalNluProvider.readTemperature(mapper.readTree("{\"temperature\": \"2\"}"))).isEqualTo(1.0);
    }

    @Test
    void energySeparatesConfidentFromFlatLogitsAndReadsOptionalThreshold() {
        double strong = OnnxLocalNluProvider.energy(new float[]{5.0f, -1.0f, -1.0f});
        double flat = OnnxLocalNluProvider.energy(new float[]{1.4f, -0.3f, -0.4f});
        assertThat(strong).isLessThan(flat);

        assertThat(OnnxLocalNluProvider.readEnergyThreshold(mapper.readTree("{}"))).isEqualTo(Double.POSITIVE_INFINITY);
        assertThat(OnnxLocalNluProvider.readEnergyThreshold(mapper.readTree("{\"energyThreshold\": -2.75}"))).isEqualTo(-2.75);
        assertThat(OnnxLocalNluProvider.readEnergyThreshold(mapper.readTree("{\"energyThreshold\": null}"))).isEqualTo(Double.POSITIVE_INFINITY);
        assertThat(OnnxLocalNluProvider.readEnergyThreshold(mapper.readTree("{\"energyThreshold\": \"bad\"}"))).isEqualTo(Double.POSITIVE_INFINITY);
    }

    @Test
    void providerAppliesEnergyThresholdFromLabelsJson(@TempDir Path dir) throws Exception {
        Path modelDir = Path.of("./models/nara-intent-onnx").toAbsolutePath();
        assumeTrue(Files.isRegularFile(modelDir.resolve("model.quant.onnx")), "ONNX model not installed");

        Files.createSymbolicLink(dir.resolve("model.quant.onnx"), modelDir.resolve("model.quant.onnx"));
        Files.createSymbolicLink(dir.resolve("tokenizer.json"), modelDir.resolve("tokenizer.json"));
        ObjectNode labels = (ObjectNode) mapper.readTree(modelDir.resolve("labels.json").toFile());
        // Extremely strict energy threshold (-100.0) must reject even a confident in-domain utterance as HIGH_ENERGY_OOS.
        labels.put("energyThreshold", -100.0);
        Files.writeString(dir.resolve("labels.json"), mapper.writeValueAsString(labels));

        try (var strictEnergy = provider(dir.toString())) {
            assumeTrue(strictEnergy.isEnabled(), "ONNX runtime unavailable");
            assertThat(strictEnergy.energyThreshold()).isEqualTo(-100.0);
            var detail = strictEnergy.inferDetailed("transfer ke siti 200rb");
            assertThat(detail.gatedLabel()).isEqualTo("OUT_OF_SCOPE");
            assertThat(detail.reason()).isEqualTo("HIGH_ENERGY_OOS");
        }
    }

    @Test
    void defaultsMatchTheCalibratedGate() {
        var defaults = AiProviderProperties.OnnxProperties.defaults();
        assertThat(defaults.confidenceThreshold()).isEqualTo(0.60);
        assertThat(defaults.marginThreshold()).isEqualTo(0.20);
    }

    /** Needs the real model (scripts/fetch-model.sh); skipped otherwise. */
    @Test
    void providerAppliesTemperatureFromLabelsJson(@TempDir Path dir) throws Exception {
        Path modelDir = Path.of("./models/nara-intent-onnx").toAbsolutePath();
        assumeTrue(Files.isRegularFile(modelDir.resolve("model.quant.onnx")), "ONNX model not installed");

        Files.createSymbolicLink(dir.resolve("model.quant.onnx"), modelDir.resolve("model.quant.onnx"));
        Files.createSymbolicLink(dir.resolve("tokenizer.json"), modelDir.resolve("tokenizer.json"));
        ObjectNode labels = (ObjectNode) mapper.readTree(modelDir.resolve("labels.json").toFile());
        labels.put("temperature", 3.0);
        Files.writeString(dir.resolve("labels.json"), mapper.writeValueAsString(labels));

        String sentence = "transfer ke siti 200rb";
        try (var plain = provider(modelDir.toString()); var softened = provider(dir.toString())) {
            assumeTrue(plain.isEnabled() && softened.isEnabled(), "ONNX runtime unavailable");
            assertThat(softened.temperature()).isEqualTo(3.0);
            var a = plain.inferDetailed(sentence);
            var b = softened.inferDetailed(sentence);
            assertThat(b.rawLabel()).isEqualTo(a.rawLabel());
            assertThat(b.p1()).isLessThan(a.p1());
        }
    }

    private OnnxLocalNluProvider provider(String modelDir) {
        return new OnnxLocalNluProvider(
                new AiProviderProperties("onnx-local", "", "", "", 5000, null,
                        new AiProviderProperties.OnnxProperties(modelDir, 0.60, 0.20, 64), false),
                new Tier0IndonesianParser(), mapper);
    }
}
