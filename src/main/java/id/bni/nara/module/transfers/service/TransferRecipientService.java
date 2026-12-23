package id.bni.nara.module.transfers.service;

import id.bni.nara.common.util.AccountMaskingUtil;
import id.bni.nara.common.util.CryptoHashUtil;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.auth.model.constants.UserStatusEnum;
import id.bni.nara.module.auth.model.entity.AppUser;
import id.bni.nara.module.auth.repository.AppUserRepository;
import id.bni.nara.module.transfers.mapper.TransferMapper;
import id.bni.nara.module.transfers.model.constants.RecipientTabEnum;
import id.bni.nara.module.transfers.model.constants.TransferDirectoryFallbackEnum;
import id.bni.nara.module.transfers.model.constants.TransferErrorEnum;
import id.bni.nara.module.transfers.model.constants.TransferFlagEnum;
import id.bni.nara.module.transfers.model.constants.TransferIdPrefixEnum;
import id.bni.nara.module.transfers.model.constants.TransferInquiryTypeEnum;
import id.bni.nara.module.transfers.model.constants.TransferPolicyEnum;
import id.bni.nara.module.transfers.model.dto.internal.ResolvedTransferDestination;
import id.bni.nara.module.transfers.model.dto.request.SaveRecipientRequest;
import id.bni.nara.module.transfers.model.dto.request.TransferInquiryRequest;
import id.bni.nara.module.transfers.model.dto.response.RecipientItemDto;
import id.bni.nara.module.transfers.model.dto.response.RecipientsListDataDto;
import id.bni.nara.module.transfers.model.dto.response.SaveRecipientDataDto;
import id.bni.nara.module.transfers.model.entity.Bank;
import id.bni.nara.module.transfers.model.entity.Recipient;
import id.bni.nara.module.transfers.repository.BankRepository;
import id.bni.nara.module.transfers.repository.RecipientRepository;
import id.bni.nara.module.transfers.repository.projection.RecipientWithBankProjection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransferRecipientService {

    private final BankRepository bankRepository;
    private final RecipientRepository recipientRepository;
    private final AccountRepository accountRepository;
    private final AppUserRepository appUserRepository;
    private final TransferMapper transferMapper;

    @Transactional(readOnly = true)
    public RecipientsListDataDto getRecipients(String userId, String recipientTab, String searchQuery) {
        int savedLimit = TransferPolicyEnum.MAX_SAVED_RECIPIENTS.getValue();
        int activeFlag = TransferFlagEnum.ACTIVE.getValue();
        int savedCount = Math.toIntExact(
                recipientRepository.countByUserIdAndIsSavedAndDeletedAtIsNull(userId, activeFlag)
        );
        String searchPattern = TransferDirectoryFallbackEnum.toContainsSearchPattern(searchQuery);

        List<RecipientWithBankProjection> rows = switch (RecipientTabEnum.resolve(recipientTab)) {
            case SAVED -> recipientRepository.findSavedRecipients(userId, searchPattern);
            case RECENT -> recipientRepository.findRecentRecipients(userId, searchPattern);
        };

        List<RecipientItemDto> items = rows.stream()
                .map(transferMapper::toRecipientItemDto)
                .toList();

        return new RecipientsListDataDto(savedLimit, savedCount, items);
    }

    @Transactional
    public SaveRecipientDataDto saveRecipient(String userId, SaveRecipientRequest saveRecipientRequest) {
        String aliasName = saveRecipientRequest.aliasName().trim();
        String destinationBankCode = saveRecipientRequest.bankCode().trim();
        String destinationAccountNumber = saveRecipientRequest.accountNumber().trim();
        int activeFlag = TransferFlagEnum.ACTIVE.getValue();

        Bank destinationBank = bankRepository.findByBankCodeAndIsActive(destinationBankCode, activeFlag)
                .orElseThrow(TransferErrorEnum.INVALID_DESTINATION_BANK::toException);

        OffsetDateTime now = WibTimeUtil.nowWib();
        Optional<Recipient> existingOpt = recipientRepository
                .findByUserIdAndBankCodeAndAccountNumberAndDeletedAtIsNull(
                        userId, destinationBankCode, destinationAccountNumber);

        if (existingOpt.isPresent()) {
            return promoteExistingRecipient(existingOpt.get(), aliasName, destinationBank.getShortName(), now);
        }

        ensureSavedRecipientQuotaAvailable(userId, activeFlag);

        Recipient recipient = createSavedRecipient(
                userId, destinationBankCode, destinationAccountNumber, aliasName, now);
        return transferMapper.toSaveRecipientDataDto(recipient, destinationBank.getShortName());
    }

    @Transactional
    public void deleteRecipient(String userId, String recipientId) {
        Recipient recipient = recipientRepository.findByIdAndUserIdAndDeletedAtIsNull(recipientId, userId)
                .orElseThrow(TransferErrorEnum.RECIPIENT_NOT_FOUND::toException);

        OffsetDateTime now = WibTimeUtil.nowWib();
        recipient.setDeletedAt(now);
        recipient.setUpdatedAt(now);
        recipientRepository.save(recipient);
    }

    @Transactional(readOnly = true)
    public ResolvedTransferDestination resolveInquiryDestination(
            String userId,
            TransferInquiryRequest inquiryRequest
    ) {
        return switch (TransferInquiryTypeEnum.from(inquiryRequest.type())) {
            case PROXY -> resolveProxyDestination(userId, inquiryRequest.proxyValue());
            case ACCOUNT -> resolveAccountDestination(
                    userId, inquiryRequest.bankCode(), inquiryRequest.accountNumber());
        };
    }

    @Transactional
    public boolean recordOrUpdateAfterTransfer(
            String userId,
            String recipientId,
            String destinationBankCode,
            String destinationAccountNumber,
            String destinationHolderName,
            OffsetDateTime executedAt
    ) {
        if (recipientId != null) {
            return touchRecipientById(recipientId, executedAt);
        }

        Optional<Recipient> existingOpt = recipientRepository
                .findByUserIdAndBankCodeAndAccountNumberAndDeletedAtIsNull(
                        userId, destinationBankCode, destinationAccountNumber);
        if (existingOpt.isPresent()) {
            return touchExistingRecipient(existingOpt.get(), executedAt);
        }

        createRecentRecipient(
                userId, destinationBankCode, destinationAccountNumber, destinationHolderName, executedAt);
        return false;
    }

    private SaveRecipientDataDto promoteExistingRecipient(
            Recipient existing,
            String aliasName,
            String bankShortName,
            OffsetDateTime now
    ) {
        existing.setAliasName(aliasName);
        existing.setIsSaved(TransferFlagEnum.ACTIVE.getValue());
        existing.setUpdatedAt(now);
        recipientRepository.save(existing);
        return transferMapper.toSaveRecipientDataDto(existing, bankShortName);
    }

    private void ensureSavedRecipientQuotaAvailable(String userId, int activeFlag) {
        long savedCount = recipientRepository.countByUserIdAndIsSavedAndDeletedAtIsNull(userId, activeFlag);
        if (savedCount >= TransferPolicyEnum.MAX_SAVED_RECIPIENTS.getValue()) {
            throw TransferErrorEnum.SAVED_RECIPIENT_LIMIT_REACHED.toException();
        }
    }

    private Recipient createSavedRecipient(
            String userId,
            String destinationBankCode,
            String destinationAccountNumber,
            String aliasName,
            OffsetDateTime now
    ) {
        String id = TransferIdPrefixEnum.RECIPIENT.getPrefix() + CryptoHashUtil.newUuid().substring(0, 8);
        String holderName = resolveDirectoryHolderName(
                userId, destinationBankCode, destinationAccountNumber, aliasName.toUpperCase());

        Recipient recipient = Recipient.builder()
                .id(id)
                .userId(userId)
                .bankCode(destinationBankCode)
                .accountNumber(destinationAccountNumber)
                .accountHolderName(holderName)
                .aliasName(aliasName)
                .isSaved(TransferFlagEnum.ACTIVE.getValue())
                .isFavorite(TransferFlagEnum.INACTIVE.getValue())
                .nameVerifiedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();
        return recipientRepository.save(recipient);
    }

    private ResolvedTransferDestination resolveProxyDestination(String userId, String rawProxyValue) {
        if (rawProxyValue == null || rawProxyValue.isBlank()) {
            throw TransferErrorEnum.PROXY_VALUE_REQUIRED.toException();
        }
        String proxyValue = rawProxyValue.trim();

        Optional<ResolvedTransferDestination> internalMatch = resolveProxyFromActiveUsers(proxyValue);
        if (internalMatch.isPresent()) {
            return internalMatch.get();
        }

        List<Recipient> recipientMatches = recipientRepository.findProxyMatches(userId, proxyValue);
        if (recipientMatches.isEmpty()) {
            throw TransferErrorEnum.PROXY_NOT_FOUND.toException();
        }
        Recipient matched = recipientMatches.getFirst();
        return new ResolvedTransferDestination(
                matched.getId(),
                matched.getBankCode(),
                matched.getAccountNumber(),
                matched.getAccountHolderName()
        );
    }

    private ResolvedTransferDestination resolveAccountDestination(
            String userId,
            String rawBankCode,
            String rawAccountNumber
    ) {
        if (rawBankCode == null || rawBankCode.isBlank()
                || rawAccountNumber == null || rawAccountNumber.isBlank()) {
            throw TransferErrorEnum.ACCOUNT_DESTINATION_REQUIRED.toException();
        }
        String destinationBankCode = rawBankCode.trim();
        String destinationAccountNumber = rawAccountNumber.trim();

        if (TransferDirectoryFallbackEnum.INVALID_ACCOUNT_NUMBER.getValue().equals(destinationAccountNumber)) {
            throw TransferErrorEnum.DESTINATION_ACCOUNT_NOT_FOUND.toException();
        }

        return recipientRepository
                .findByUserIdAndBankCodeAndAccountNumberAndDeletedAtIsNull(
                        userId, destinationBankCode, destinationAccountNumber)
                .map(existing -> new ResolvedTransferDestination(
                        existing.getId(),
                        destinationBankCode,
                        destinationAccountNumber,
                        existing.getAccountHolderName()
                ))
                .orElseGet(() -> new ResolvedTransferDestination(
                        null,
                        destinationBankCode,
                        destinationAccountNumber,
                        resolveDirectoryHolderName(userId, destinationBankCode, destinationAccountNumber, null)
                ));
    }

    private Optional<ResolvedTransferDestination> resolveProxyFromActiveUsers(String proxyEmail) {
        Optional<AppUser> activeUserOpt = appUserRepository.findByEmailIgnoreCase(proxyEmail)
                .filter(user -> UserStatusEnum.ACTIVE.name().equals(user.getStatus()));
        if (activeUserOpt.isEmpty()) {
            return Optional.empty();
        }

        AppUser activeUser = activeUserOpt.get();
        List<Account> activeAccounts = accountRepository
                .findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                        activeUser.getId(), AccountStatusEnum.ACTIVE.name());

        Optional<Bank> homeBankOpt = bankRepository.findFirstByIsHomeBankAndIsActive(
                TransferFlagEnum.ACTIVE.getValue(), TransferFlagEnum.ACTIVE.getValue());

        if (activeAccounts.isEmpty() || homeBankOpt.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(new ResolvedTransferDestination(
                null,
                homeBankOpt.get().getBankCode(),
                activeAccounts.getFirst().getAccountNumber(),
                AccountMaskingUtil.maskFullName(activeUser.getFullName().toUpperCase()),
                true
        ));
    }

    private String resolveDirectoryHolderName(
            String userId,
            String bankCode,
            String accountNumber,
            String customFallback
    ) {
        Optional<String> savedHolder = recipientRepository
                .findByUserIdAndBankCodeAndAccountNumberAndDeletedAtIsNull(userId, bankCode, accountNumber)
                .map(Recipient::getAccountHolderName);
        if (savedHolder.isPresent()) {
            return savedHolder.get();
        }

        Optional<Bank> bankOpt = bankRepository.findByBankCodeAndIsActive(
                bankCode, TransferFlagEnum.ACTIVE.getValue());

        Optional<String> internalHolder = bankOpt
                .filter(Bank::isHomeBankFlag)
                .flatMap(ignored -> accountRepository.findByAccountNumberAndStatus(
                        accountNumber, AccountStatusEnum.ACTIVE.name()))
                .flatMap(account -> appUserRepository.findById(account.getUserId()))
                .map(user -> user.getFullName().toUpperCase());
        if (internalHolder.isPresent()) {
            return internalHolder.get();
        }

        if (customFallback != null && !customFallback.isBlank()) {
            return customFallback;
        }

        String bankLabel = bankOpt
                .map(bank -> bank.getShortName().toUpperCase())
                .orElse(TransferDirectoryFallbackEnum.DEFAULT_BANK_LABEL.getValue());
        return TransferDirectoryFallbackEnum.DEFAULT_HOLDER_PREFIX.getValue()
                + bankLabel + " " + AccountMaskingUtil.last4Digits(accountNumber);
    }

    private boolean touchRecipientById(String recipientId, OffsetDateTime executedAt) {
        return recipientRepository.findById(recipientId)
                .map(existing -> touchExistingRecipient(existing, executedAt))
                .orElse(false);
    }

    private boolean touchExistingRecipient(Recipient existing, OffsetDateTime executedAt) {
        existing.setLastTransferredAt(executedAt);
        existing.setUpdatedAt(executedAt);
        recipientRepository.save(existing);
        return existing.isSavedRecipient();
    }

    private void createRecentRecipient(
            String userId,
            String destinationBankCode,
            String destinationAccountNumber,
            String destinationHolderName,
            OffsetDateTime executedAt
    ) {
        int maxAliasLength = TransferPolicyEnum.MAX_ALIAS_LENGTH.getValue();
        String truncatedAlias = destinationHolderName.length() > maxAliasLength
                ? destinationHolderName.substring(0, maxAliasLength)
                : destinationHolderName;

        Recipient newRecipient = Recipient.builder()
                .id(TransferIdPrefixEnum.RECIPIENT.getPrefix() + CryptoHashUtil.newUuid().substring(0, 12))
                .userId(userId)
                .bankCode(destinationBankCode)
                .accountNumber(destinationAccountNumber)
                .accountHolderName(destinationHolderName)
                .aliasName(truncatedAlias)
                .isSaved(TransferFlagEnum.INACTIVE.getValue())
                .isFavorite(TransferFlagEnum.INACTIVE.getValue())
                .nameVerifiedAt(executedAt)
                .lastTransferredAt(executedAt)
                .createdAt(executedAt)
                .updatedAt(executedAt)
                .build();
        recipientRepository.save(newRecipient);
    }
}
