package id.bni.nara.module.assistant.support;

import id.bni.nara.module.accounts.model.entity.Account;

import java.util.List;

/**
 * Selects the customer's explicitly preferred source account or falls back to primary/first active account.
 */
public final class AssistantSourceAccountSelector {

    private AssistantSourceAccountSelector() {
    }

    public static Account selectPreferredOrPrimary(List<Account> activeAccounts, String preferredId) {
        if (preferredId != null && !preferredId.isBlank()) {
            String normalizedPreferredId = preferredId.trim();
            for (Account account : activeAccounts) {
                if (account.getId().equals(normalizedPreferredId)) {
                    return account;
                }
            }
        }
        return activeAccounts.stream()
                .filter(Account::isPrimaryAccount)
                .findFirst()
                .orElse(activeAccounts.getFirst());
    }
}
