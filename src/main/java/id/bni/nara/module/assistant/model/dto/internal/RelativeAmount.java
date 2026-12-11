package id.bni.nara.module.assistant.model.dto.internal;

/**
 * Amount revision computed relative to the current draft amount ("tambah 50rb", "setengahnya").
 * {@code amount} is {@code null} when the adjusted value is non-positive or overflows {@code long}.
 */
public record RelativeAmount(
        Long amount,
        String note
) {

    public boolean valid() {
        return amount != null && amount > 0;
    }
}
