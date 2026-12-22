package id.bni.nara.module.assistant.model.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Top-up form (no chat): the wallet is picked on screen, so no provider/NLU resolution is needed. */
public record AssistantTopupBillInquiryRequest(
        @NotBlank(message = "E-wallet account ID is required.")
        @Size(max = 64, message = "E-wallet account ID must be at most 64 characters.") String ewalletAccountId,
        @NotBlank(message = "Source account ID is required.")
        @Size(max = 64, message = "Source account ID must be at most 64 characters.") String sourceAccountId,
        @Positive(message = "Top-up amount must be greater than 0.") long amount
) {}
