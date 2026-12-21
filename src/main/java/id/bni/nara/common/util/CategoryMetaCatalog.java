package id.bni.nara.common.util;

import java.util.Map;

public final class CategoryMetaCatalog {

    public record CategoryMeta(String code, String name, String color, String iconKey, String defaultType) {}

    private static final Map<String, CategoryMeta> CATALOG = Map.ofEntries(
            Map.entry("OUTGOING_TRANSFER", new CategoryMeta("OUTGOING_TRANSFER", "Uang keluar", "#FF6B18", "transfer_out", "EXPENSE")),
            Map.entry("FOOD_BEVERAGE", new CategoryMeta("FOOD_BEVERAGE", "Makanan & minuman", "#F5B731", "food", "EXPENSE")),
            Map.entry("TRANSPORT", new CategoryMeta("TRANSPORT", "Transportasi", "#8F7CE8", "transport", "EXPENSE")),
            Map.entry("TOPUP", new CategoryMeta("TOPUP", "Top-up", "#71D4C5", "topup", "EXPENSE")),
            Map.entry("SHOPPING", new CategoryMeta("SHOPPING", "Belanja", "#4B8BFF", "shopping", "EXPENSE")),
            Map.entry("HEALTH", new CategoryMeta("HEALTH", "Kesehatan", "#22B573", "health", "EXPENSE")),
            Map.entry("LOAN", new CategoryMeta("LOAN", "Pinjaman", "#64748B", "loan", "EXPENSE")),
            Map.entry("FEE", new CategoryMeta("FEE", "Biaya", "#EE5A52", "fee", "EXPENSE")),
            Map.entry("SALARY", new CategoryMeta("SALARY", "Gaji", "#22B573", "salary", "INCOME")),
            Map.entry("INCOMING_TRANSFER", new CategoryMeta("INCOMING_TRANSFER", "Uang masuk", "#71D4C5", "transfer_in", "INCOME"))
    );

    private CategoryMetaCatalog() {
    }

    public static boolean isKnown(String code) {
        return code != null && CATALOG.containsKey(code.toUpperCase());
    }

    public static CategoryMeta get(String code) {
        if (code == null) {
            return new CategoryMeta("OUTGOING_TRANSFER", "Uang keluar", "#FF6B18", "transfer_out", "EXPENSE");
        }
        return CATALOG.getOrDefault(
                code.toUpperCase(),
                new CategoryMeta(code.toUpperCase(), code, "#6E7179", "transfer_out", "EXPENSE")
        );
    }
}
