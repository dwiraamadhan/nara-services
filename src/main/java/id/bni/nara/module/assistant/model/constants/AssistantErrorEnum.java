package id.bni.nara.module.assistant.model.constants;

import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.error.BusinessException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Map;

@Getter
@RequiredArgsConstructor
public enum AssistantErrorEnum {

    NO_ACTIVE_SOURCE_ACCOUNT(ErrorCodeEnum.VALIDATION_ERROR, "No active source account found."),
    IDEMPOTENCY_KEY_REQUIRED(ErrorCodeEnum.VALIDATION_ERROR, "Idempotency-Key header is required."),
    IDEMPOTENCY_AMOUNT_MISMATCH(ErrorCodeEnum.DUPLICATE_TRANSACTION, "Idempotency-Key has already been used for a different transaction amount."),
    TOPUP_TOKEN_NOT_FOUND(ErrorCodeEnum.RECIPIENT_NOT_FOUND, "E-wallet top-up inquiry token not found."),
    TOPUP_TOKEN_FORBIDDEN(ErrorCodeEnum.FORBIDDEN, "Top-up inquiry token does not belong to this user."),
    TOPUP_DRAFT_ALREADY_USED(ErrorCodeEnum.DUPLICATE_TRANSACTION, "This e-wallet top-up draft has already been executed."),
    TOPUP_DRAFT_EXPIRED(ErrorCodeEnum.VALIDATION_ERROR, "E-wallet top-up session has expired. Please create a new draft."),
    TOPUP_DRAFT_AMOUNT_MISMATCH(ErrorCodeEnum.VALIDATION_ERROR, "Top-up amount does not match the inquiry draft."),
    TOPUP_DRAFT_SOURCE_MISMATCH(ErrorCodeEnum.VALIDATION_ERROR, "Source account does not match the e-wallet top-up draft."),
    TOPUP_DRAFT_OPTION_MISMATCH(ErrorCodeEnum.VALIDATION_ERROR, "Target e-wallet account does not match the top-up draft."),
    SOURCE_ACCOUNT_INVALID(ErrorCodeEnum.FORBIDDEN, "Source account is invalid or does not belong to this user."),
    SOURCE_ACCOUNT_INACTIVE(ErrorCodeEnum.ACCOUNT_INACTIVE, "Source account is inactive or frozen."),
    EWALLET_ACCOUNT_NOT_FOUND(ErrorCodeEnum.RECIPIENT_NOT_FOUND, "E-wallet account not found."),
    EWALLET_PROVIDER_INACTIVE(ErrorCodeEnum.VALIDATION_ERROR, "Top-up service for this e-wallet provider is currently inactive."),
    TOPUP_AMOUNT_BELOW_MIN(ErrorCodeEnum.VALIDATION_ERROR, "Top-up amount is below the provider minimum limit."),
    TOPUP_AMOUNT_ABOVE_MAX(ErrorCodeEnum.VALIDATION_ERROR, "Top-up amount exceeds the provider maximum limit."),
    INSUFFICIENT_BALANCE_TOPUP(ErrorCodeEnum.INSUFFICIENT_BALANCE, "Insufficient account balance for e-wallet top-up."),
    DUPLICATE_TOPUP(ErrorCodeEnum.DUPLICATE_TRANSACTION, "Duplicate e-wallet top-up detected.");
    // [STT temporarily disabled]
    // AUDIO_FILE_EMPTY(ErrorCodeEnum.VALIDATION_ERROR, "Audio file cannot be empty."),
    // AUDIO_READ_FAILED(ErrorCodeEnum.VALIDATION_ERROR, "Failed to read uploaded audio stream."),
    // EMPTY_TRANSCRIPT(ErrorCodeEnum.VALIDATION_ERROR, "Voice input could not be understood. Please record again."),
    // STT_PROVIDER_DISABLED(ErrorCodeEnum.FEATURE_MAINTENANCE, "Speech-to-text service is currently disabled. Please type your command in chat."),
    // STT_PROVIDER_UNAVAILABLE(ErrorCodeEnum.FEATURE_MAINTENANCE, "Speech-to-text service is not configured. Please type your command in chat."),
    // STT_TRANSCRIPTION_FAILED(ErrorCodeEnum.VALIDATION_ERROR, "Failed to process voice recording. Please record again or type in chat.");

    private final ErrorCodeEnum errorCode;
    private final String message;

    public BusinessException toException() {
        return new BusinessException(errorCode, message);
    }

    public BusinessException toException(Map<String, Object> details) {
        return new BusinessException(errorCode, message, details);
    }
}
