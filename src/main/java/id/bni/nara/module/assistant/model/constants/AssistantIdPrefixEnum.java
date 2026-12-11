package id.bni.nara.module.assistant.model.constants;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AssistantIdPrefixEnum {

    INTENT("intent_"),
    EWALLET_DRAFT("ewd_"),
    EWALLET_TOKEN("bill_inq_"),
    EWALLET_TOPUP("ewt_"),
    LEDGER_TX("tx_");

    private final String prefix;
}
