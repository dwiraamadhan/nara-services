package id.bni.nara.module.assistant.ai;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import id.bni.nara.common.config.AiProviderProperties;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser;
import id.bni.nara.module.assistant.parser.Tier0IndonesianParser.ParsedMutationCriteria;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Tier-1 On-Premise NLU provider powered by quantized IndoBERT ONNX Runtime + DJL HuggingFace Tokenizers
 * with 4-Layer OUT_OF_SCOPE guardrails (pre-filter, trained OOS class, dual softmax confidence+margin gate,
 * and deterministic Tier0IndonesianParser slot extraction).
 */
@Component
public class OnnxLocalNluProvider implements LlmNluProvider, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(OnnxLocalNluProvider.class);
    private static final List<String> DEFAULT_LABELS = List.of(
            "TRANSFER", "TOPUP_EWALLET", "MUTATION_QUERY", "SPENDING_ANOMALY", "QUEST_PROGRESS", "OUT_OF_SCOPE"
    );

    public record InferenceDetail(
            String rawLabel,
            String gatedLabel,
            double p1,
            double p2,
            double margin,
            String reason
    ) {
    }

    private final AiProviderProperties properties;
    private final Tier0IndonesianParser tier0Parser;
    private final ObjectMapper objectMapper;

    private final boolean enabled;
    private final double confidenceThreshold;
    private final double marginThreshold;
    private final double temperature;
    private final double energyThreshold;
    private final int maxLength;
    private final List<String> labels;
    private final OrtEnvironment ortEnv;
    private final OrtSession ortSession;
    private final HuggingFaceTokenizer tokenizer;
    private final Set<String> sessionInputNames;

    public OnnxLocalNluProvider(
            AiProviderProperties properties,
            Tier0IndonesianParser tier0Parser,
            ObjectMapper objectMapper
    ) {
        this.properties = properties;
        this.tier0Parser = tier0Parser;
        this.objectMapper = objectMapper;

        AiProviderProperties.OnnxProperties onnxCfg = properties != null && properties.onnx() != null
                ? properties.onnx()
                : AiProviderProperties.OnnxProperties.defaults();

        double cfgConf = onnxCfg.confidenceThreshold() > 0
                ? onnxCfg.confidenceThreshold() : AiProviderProperties.OnnxProperties.DEFAULT_CONFIDENCE_THRESHOLD;
        double cfgMargin = onnxCfg.marginThreshold() > 0
                ? onnxCfg.marginThreshold() : AiProviderProperties.OnnxProperties.DEFAULT_MARGIN_THRESHOLD;
        int cfgMaxLen = onnxCfg.maxLength() > 0 ? onnxCfg.maxLength() : 64;

        Path modelDir = resolveModelDir(onnxCfg.modelDir());
        List<String> loadedLabels = DEFAULT_LABELS;
        String onnxFilename = "model.quant.onnx";
        String tokenizerFilename = "tokenizer.json";
        double loadedTemperature = 1.0;
        double loadedEnergyThreshold = Double.POSITIVE_INFINITY;

        if (modelDir != null) {
            Path labelsFile = modelDir.resolve("labels.json");
            if (Files.isRegularFile(labelsFile)) {
                try {
                    JsonNode meta = objectMapper.readTree(labelsFile.toFile());
                    if (meta.has("onnxFile") && !meta.path("onnxFile").asString("").isBlank()) {
                        onnxFilename = meta.path("onnxFile").asString("");
                    }
                    if (meta.has("tokenizerFile") && !meta.path("tokenizerFile").asString("").isBlank()) {
                        tokenizerFilename = meta.path("tokenizerFile").asString("");
                    }
                    loadedTemperature = readTemperature(meta);
                    loadedEnergyThreshold = readEnergyThreshold(meta);
                    if (meta.has("confidenceThreshold") && meta.has("marginThreshold")
                            && (meta.path("confidenceThreshold").asDouble(cfgConf) != cfgConf
                            || meta.path("marginThreshold").asDouble(cfgMargin) != cfgMargin)) {
                        log.info("labels.json was calibrated with confidence={} margin={}; configured gate is "
                                        + "confidence={} margin={} (NARA_AI_ONNX_CONFIDENCE_THRESHOLD / _MARGIN_THRESHOLD)",
                                meta.path("confidenceThreshold").asDouble(), meta.path("marginThreshold").asDouble(),
                                cfgConf, cfgMargin);
                    }
                    if (meta.has("labels") && meta.get("labels").isArray()) {
                        List<String> parsed = new ArrayList<>();
                        for (JsonNode n : meta.get("labels")) {
                            parsed.add(n.asString(""));
                        }
                        if (!parsed.isEmpty()) {
                            loadedLabels = List.copyOf(parsed);
                        }
                    }
                } catch (Exception ex) {
                    log.warn("Failed to parse labels.json at {}: {}", labelsFile, ex.getMessage());
                }
            }
        }

        this.confidenceThreshold = cfgConf;
        this.marginThreshold = cfgMargin;
        this.temperature = loadedTemperature;
        this.energyThreshold = loadedEnergyThreshold;
        this.maxLength = cfgMaxLen;
        this.labels = loadedLabels;

        OrtEnvironment envRef = null;
        OrtSession sessionRef = null;
        HuggingFaceTokenizer tokRef = null;
        Set<String> inputNamesRef = Set.of();
        boolean ready = false;

        if (modelDir != null
                && Files.isRegularFile(modelDir.resolve(onnxFilename))
                && Files.isRegularFile(modelDir.resolve(tokenizerFilename))) {
            try {
                Path onnxPath = modelDir.resolve(onnxFilename);
                Path tokPath = modelDir.resolve(tokenizerFilename);

                envRef = OrtEnvironment.getEnvironment();
                OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
                opts.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
                sessionRef = envRef.createSession(onnxPath.toString(), opts);
                inputNamesRef = Set.copyOf(sessionRef.getInputNames());

                tokRef = HuggingFaceTokenizer.newInstance(
                        tokPath,
                        Map.of("maxLength", String.valueOf(cfgMaxLen), "truncation", "true")
                );
                ready = true;
                log.info("OnnxLocalNluProvider loaded model from {} (labels={}, confThreshold={}, marginThreshold={}, temperature={}, energyThreshold={})",
                        onnxPath, loadedLabels.size(), cfgConf, cfgMargin, loadedTemperature,
                        Double.isFinite(loadedEnergyThreshold) ? loadedEnergyThreshold : "disabled");
            } catch (Exception ex) {
                log.warn("Failed to initialize OnnxLocalNluProvider from {}: {}", modelDir, ex.getMessage());
                closeQuietly(sessionRef);
                closeQuietly(tokRef);
                sessionRef = null;
                tokRef = null;
            }
        } else {
            log.info("ONNX NLU model files not found under '{}' — OnnxLocalNluProvider disabled.",
                    onnxCfg.modelDir());
        }

        this.ortEnv = envRef;
        this.ortSession = sessionRef;
        this.tokenizer = tokRef;
        this.sessionInputNames = inputNamesRef;
        this.enabled = ready;
    }

    @Override
    public String providerId() {
        return "onnx-bert-v1";
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    /** One inference: the gate decision plus the slots extracted for the accepted label. */
    public record Analysis(InferenceDetail detail, ExtractedNluIntent intent) {
    }

    public NluRoutingMode routingMode() {
        return NluRoutingMode.parse(properties != null && properties.onnx() != null ? properties.onnx().routingMode() : null);
    }

    @Override
    public Optional<ExtractedNluIntent> extractIntent(String sanitizedMessage) {
        if (!enabled) {
            return Optional.empty();
        }
        return Optional.of(analyze(sanitizedMessage).intent());
    }

    /** Runs inference once; {@link #extractIntent} and the routing policy both build on this. */
    public Analysis analyze(String sanitizedMessage) {
        InferenceDetail detail = inferDetailed(sanitizedMessage);
        return new Analysis(detail, buildIntent(detail, sanitizedMessage));
    }

    private ExtractedNluIntent buildIntent(InferenceDetail detail, String sanitizedMessage) {
        if ("OUT_OF_SCOPE".equals(detail.gatedLabel())) {
            return new ExtractedNluIntent(
                    "OUT_OF_SCOPE", null, null, null, null, null, null, null, detail.p1()
            );
        }

        String action = detail.gatedLabel();
        Long amount = tier0Parser.parseIndonesianAmount(sanitizedMessage);
        String recipientAlias = null;
        String ewalletProvider = null;
        String ewalletHint = null;
        String categoryCode = null;
        String period = null;
        String keywordFilter = null;

        if ("TRANSFER".equals(action)) {
            recipientAlias = tier0Parser.extractRecipientQuery(sanitizedMessage);
        } else if ("TOPUP_EWALLET".equals(action)) {
            ewalletProvider = tier0Parser.extractEwalletProvider(sanitizedMessage);
            ewalletHint = tier0Parser.extractEwalletHint(sanitizedMessage);
        } else if ("MUTATION_QUERY".equals(action)) {
            ParsedMutationCriteria criteria = tier0Parser.parseMutationCriteria(sanitizedMessage);
            categoryCode = criteria.categoryCode();
            period = criteria.period();
            keywordFilter = criteria.keywordFilter();
        }

        return new ExtractedNluIntent(
                action,
                recipientAlias,
                amount,
                ewalletProvider,
                ewalletHint,
                categoryCode,
                period,
                keywordFilter,
                detail.p1()
        );
    }

    /**
     * Runs Guardrail Layer 1 + ONNX inference + Dual Softmax Gate (Layers 2 & 3).
     */
    public InferenceDetail inferDetailed(String message) {
        Optional<String> preReject = PromptGuardrail.checkPreFilterRejection(message);
        if (preReject.isPresent()) {
            return new InferenceDetail("OUT_OF_SCOPE", "OUT_OF_SCOPE", 1.0, 0.0, 1.0, preReject.get());
        }
        if (!enabled) {
            return new InferenceDetail("OUT_OF_SCOPE", "OUT_OF_SCOPE", 0.0, 0.0, 0.0, "PROVIDER_DISABLED");
        }

        try {
            Encoding enc = tokenizer.encode(message.trim());
            // Use actual sequence length (clamped to maxLength) via ONNX dynamic seq_len axis for 2-3x faster CPU inference.
            int seqLen = Math.max(1, Math.min(enc.getIds().length, maxLength));
            long[] ids = padOrTruncate(enc.getIds(), seqLen, 0L);
            long[] mask = padOrTruncate(enc.getAttentionMask(), seqLen, 0L);
            long[] typeIds = padOrTruncate(enc.getTypeIds(), seqLen, 0L);

            float[] logits = runOnnxSession(ids, mask, typeIds);
            double[] probs = softmax(logits, temperature);

            int topIdx = 0;
            int secondIdx = 0;
            double p1 = -1.0;
            double p2 = -1.0;
            for (int i = 0; i < probs.length; i++) {
                if (probs[i] > p1) {
                    p2 = p1;
                    secondIdx = topIdx;
                    p1 = probs[i];
                    topIdx = i;
                } else if (probs[i] > p2) {
                    p2 = probs[i];
                    secondIdx = i;
                }
            }
            if (p2 < 0.0) {
                p2 = 0.0;
            }
            double margin = p1 - p2;
            String rawLabel = topIdx < labels.size() ? labels.get(topIdx) : "OUT_OF_SCOPE";

            if ("OUT_OF_SCOPE".equals(rawLabel)) {
                return new InferenceDetail(rawLabel, "OUT_OF_SCOPE", p1, p2, margin, "OOS_CLASS_PREDICTED");
            }
            if (p1 < confidenceThreshold) {
                return new InferenceDetail(rawLabel, "OUT_OF_SCOPE", p1, p2, margin, "LOW_CONFIDENCE");
            }
            if (margin < marginThreshold) {
                return new InferenceDetail(rawLabel, "OUT_OF_SCOPE", p1, p2, margin, "LOW_MARGIN");
            }
            if (Double.isFinite(energyThreshold) && energy(logits) > energyThreshold) {
                return new InferenceDetail(rawLabel, "OUT_OF_SCOPE", p1, p2, margin, "HIGH_ENERGY_OOS");
            }
            return new InferenceDetail(rawLabel, rawLabel, p1, p2, margin, "ACCEPTED");
        } catch (Exception ex) {
            log.warn("ONNX NLU inference error: {}", ex.getMessage());
            return new InferenceDetail("OUT_OF_SCOPE", "OUT_OF_SCOPE", 0.0, 0.0, 0.0, "INFERENCE_ERROR");
        }
    }

    private float[] runOnnxSession(long[] ids, long[] mask, long[] typeIds) throws OrtException {
        Map<String, OnnxTensor> feed = new LinkedHashMap<>();
        try (OnnxTensor idsTensor = OnnxTensor.createTensor(ortEnv, new long[][]{ids});
             OnnxTensor maskTensor = OnnxTensor.createTensor(ortEnv, new long[][]{mask});
             OnnxTensor typeTensor = sessionInputNames.contains("token_type_ids")
                     ? OnnxTensor.createTensor(ortEnv, new long[][]{typeIds})
                     : null) {
            feed.put("input_ids", idsTensor);
            feed.put("attention_mask", maskTensor);
            if (typeTensor != null) {
                feed.put("token_type_ids", typeTensor);
            }
            try (OrtSession.Result result = ortSession.run(feed)) {
                Object val = result.get(0).getValue();
                if (val instanceof float[][] batchLogits && batchLogits.length > 0) {
                    return batchLogits[0];
                }
                if (val instanceof float[] flatLogits) {
                    return flatLogits;
                }
                throw new IllegalStateException("Unexpected ONNX output tensor type: " + (val != null ? val.getClass() : "null"));
            }
        }
    }

    static long[] padOrTruncate(long[] src, int targetLen, long padVal) {
        long[] out = new long[targetLen];
        if (padVal != 0L) {
            Arrays.fill(out, padVal);
        }
        if (src != null && src.length > 0) {
            System.arraycopy(src, 0, out, 0, Math.min(src.length, targetLen));
        }
        return out;
    }

    static double[] softmax(float[] logits) {
        return softmax(logits, 1.0);
    }

    /**
     * Softmax of {@code logits / temperature}. The temperature comes from labels.json ("temperature", written by
     * train_and_export_onnx.py --calibrate); 1.0 means plain softmax. It changes how confident the model
     * claims to be, never which label wins.
     */
    public static double[] softmax(float[] logits, double temperature) {
        double t = temperature > 0.0 && Double.isFinite(temperature) ? temperature : 1.0;
        double max = Double.NEGATIVE_INFINITY;
        for (float v : logits) {
            if (v > max) max = v;
        }
        double sum = 0.0;
        double[] exp = new double[logits.length];
        for (int i = 0; i < logits.length; i++) {
            exp[i] = Math.exp((logits[i] - max) / t);
            sum += exp[i];
        }
        for (int i = 0; i < exp.length; i++) {
            exp[i] = sum > 0.0 ? exp[i] / sum : 0.0;
        }
        return exp;
    }

    /** "temperature" from labels.json; 1.0 when missing (older models) or not a positive number. */
    public static double readTemperature(JsonNode meta) {
        JsonNode node = meta.path("temperature");
        if (!node.isNumber()) {
            return 1.0;
        }
        double t = node.asDouble();
        if (!(t > 0.0) || !Double.isFinite(t)) {
            log.warn("Ignoring invalid temperature {} in labels.json, using 1.0", t);
            return 1.0;
        }
        return t;
    }

    /**
     * Free energy score {@code E(x) = -log(sum(exp(logit_i)))} on raw logits (Liu et al., NeurIPS 2020).
     * Lower (more negative) energy indicates confident in-domain activation; higher energy flags flat/OOD inputs.
     */
    public static double energy(float[] logits) {
        if (logits == null || logits.length == 0) {
            return Double.POSITIVE_INFINITY;
        }
        double max = Double.NEGATIVE_INFINITY;
        for (float v : logits) {
            if (v > max) max = v;
        }
        double sum = 0.0;
        for (float v : logits) {
            sum += Math.exp(v - max);
        }
        return -(max + Math.log(sum));
    }

    /** "energyThreshold" from labels.json; +Infinity (disabled) when missing or not a finite number. */
    public static double readEnergyThreshold(JsonNode meta) {
        JsonNode node = meta.path("energyThreshold");
        if (!node.isNumber()) {
            return Double.POSITIVE_INFINITY;
        }
        double thr = node.asDouble();
        if (!Double.isFinite(thr)) {
            log.warn("Ignoring non-finite energyThreshold {} in labels.json, disabling energy gate", thr);
            return Double.POSITIVE_INFINITY;
        }
        return thr;
    }

    public double temperature() {
        return temperature;
    }

    public double energyThreshold() {
        return energyThreshold;
    }

    private static Path resolveModelDir(String configuredDir) {
        if (configuredDir == null || configuredDir.isBlank()) {
            return null;
        }
        Path direct = Path.of(configuredDir).toAbsolutePath().normalize();
        if (Files.isDirectory(direct)) {
            return direct;
        }
        Path nested = Path.of("nara-backend").resolve(configuredDir).toAbsolutePath().normalize();
        if (Files.isDirectory(nested)) {
            return nested;
        }
        return direct;
    }

    @PreDestroy
    @Override
    public void close() {
        closeQuietly(ortSession);
        closeQuietly(tokenizer);
    }

    private static void closeQuietly(AutoCloseable c) {
        if (c != null) {
            try {
                c.close();
            } catch (Exception ignored) {
            }
        }
    }
}
