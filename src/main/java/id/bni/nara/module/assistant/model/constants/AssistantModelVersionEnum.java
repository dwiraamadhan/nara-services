package id.bni.nara.module.assistant.model.constants;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AssistantModelVersionEnum {

    TIER0_REGEX("tier0-regex-v1"),
    TIER0_EDGE("tier0-edge-v1"),
    TIER0_CONTEXT("tier0-context-v1"),
    GUARDRAIL_PRE("guardrail-pre-v1"),
    ONNX_BERT("onnx-bert-v1");

    private final String version;
}
