package id.bni.nara.unit;

import id.bni.nara.common.api.ApiResponse;
import id.bni.nara.common.config.SecurityConfig;
import id.bni.nara.common.config.SecurityProperties;
import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.GlobalExceptionHandler;
import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.auth.service.PinVerificationService;
import id.bni.nara.module.gamification.service.GamificationService;
import id.bni.nara.module.gamification.service.QuestSyncService;
import id.bni.nara.module.insights.mapper.InsightsMapper;
import id.bni.nara.module.insights.repository.InsightsTransactionRepository;
import id.bni.nara.module.insights.repository.RecapSettingRepository;
import id.bni.nara.module.insights.service.InsightsService;
import id.bni.nara.module.privacy.service.PrivacyService;
import id.bni.nara.module.transactions.mapper.TransactionMapper;
import id.bni.nara.module.transactions.repository.AccountLedgerEntryRepository;
import id.bni.nara.module.transactions.service.TransactionsService;
import id.bni.nara.module.transfers.mapper.TransferMapper;
import id.bni.nara.module.transfers.model.constants.TransferDraftStateEnum;
import id.bni.nara.module.transfers.model.constants.TransferErrorDetailKeyEnum;
import id.bni.nara.module.transfers.model.dto.request.TransferExecuteRequest;
import id.bni.nara.module.transfers.repository.BankRepository;
import id.bni.nara.module.transfers.repository.TransferDraftRepository;
import id.bni.nara.module.transfers.repository.TransferMethodRepository;
import id.bni.nara.module.transfers.repository.TransferRepository;
import id.bni.nara.module.transfers.repository.projection.TransferDraftStateProjection;
import id.bni.nara.module.transfers.service.TransferLedgerService;
import id.bni.nara.module.transfers.service.TransferRecipientService;
import id.bni.nara.module.transfers.service.TransfersService;
import id.bni.nara.module.wrapped.mapper.WrappedMapper;
import id.bni.nara.module.wrapped.repository.WrappedSnapshotRepository;
import id.bni.nara.module.wrapped.repository.WrappedTransactionRepository;
import id.bni.nara.module.wrapped.service.WrappedService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.format.DateTimeParseException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BackendAuditFixesUnitTest {

    @Mock
    private AccountLedgerEntryRepository accountLedgerEntryRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private PinVerificationService pinVerificationService;

    @Mock
    private QuestSyncService questSyncService;

    @Mock
    private BankRepository bankRepository;

    @Mock
    private TransferMethodRepository transferMethodRepository;

    @Mock
    private TransferDraftRepository transferDraftRepository;

    @Mock
    private TransferRepository transferRepository;

    @Mock
    private TransferRecipientService transferRecipientService;

    @Mock
    private TransferLedgerService transferLedgerService;

    @Test
    void corsConfiguration_allowsAndExposesXRequestIdHeader() {
        SecurityConfig config = new SecurityConfig();
        SecurityProperties props = new SecurityProperties(
                "01234567890123456789012345678901",
                900L,
                7L,
                "http://localhost:5173"
        );

        CorsConfigurationSource source = config.corsConfigurationSource(props);
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/api/v1/accounts");
        CorsConfiguration cors = source.getCorsConfiguration(request);

        assertThat(cors).isNotNull();
        assertThat(cors.getAllowedHeaders()).contains("X-Request-Id", "Authorization", "Idempotency-Key");
        assertThat(cors.getExposedHeaders()).contains("X-Request-Id");
    }

    @Test
    void globalExceptionHandler_mapsNotFoundMethodNotAllowedDateParseAndTypeMismatch() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/unknown");

        ResponseEntity<ApiResponse<Void>> notFoundRes =
                handler.handleNotFound(mock(NoResourceFoundException.class), request);
        assertThat(notFoundRes.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notFoundRes.getBody()).isNotNull();
        assertThat(notFoundRes.getBody().error().errorCode()).isEqualTo(ErrorCodeEnum.RESOURCE_NOT_FOUND.getCode());
        assertThat(notFoundRes.getBody().error().message()).isEqualTo(ErrorCodeEnum.RESOURCE_NOT_FOUND.getMessage());

        ResponseEntity<ApiResponse<Void>> noHandlerRes =
                handler.handleNotFound(mock(NoHandlerFoundException.class), request);
        assertThat(noHandlerRes.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<ApiResponse<Void>> methodRes =
                handler.handleMethodNotSupported(new HttpRequestMethodNotSupportedException("DELETE"), request);
        assertThat(methodRes.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(methodRes.getBody()).isNotNull();
        assertThat(methodRes.getBody().error().errorCode()).isEqualTo(ErrorCodeEnum.METHOD_NOT_ALLOWED.getCode());
        assertThat(methodRes.getBody().error().message()).isEqualTo(ErrorCodeEnum.METHOD_NOT_ALLOWED.getMessage());

        ResponseEntity<ApiResponse<Void>> dateRes = handler.handleDateTimeParseException(
                new DateTimeParseException("Text '2026-99' could not be parsed", "2026-99", 5),
                request
        );
        assertThat(dateRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(dateRes.getBody()).isNotNull();
        assertThat(dateRes.getBody().error().errorCode()).isEqualTo(ErrorCodeEnum.INVALID_DATE_FORMAT.getCode());
        assertThat(dateRes.getBody().error().message()).isEqualTo(ErrorCodeEnum.INVALID_DATE_FORMAT.getMessage());

        ResponseEntity<ApiResponse<Void>> mismatchRes =
                handler.handleBadRequest(mock(MethodArgumentTypeMismatchException.class), request);
        assertThat(mismatchRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(mismatchRes.getBody()).isNotNull();
        assertThat(mismatchRes.getBody().error().errorCode()).isEqualTo(ErrorCodeEnum.INVALID_REQUEST_FORMAT.getCode());
        assertThat(mismatchRes.getBody().error().message()).isEqualTo(ErrorCodeEnum.INVALID_REQUEST_FORMAT.getMessage());

        ResponseEntity<ApiResponse<Void>> maxUploadRes =
                handler.handleMaxUpload(new MaxUploadSizeExceededException(5_242_880L), request);
        assertThat(maxUploadRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(maxUploadRes.getBody()).isNotNull();
        assertThat(maxUploadRes.getBody().error().errorCode()).isEqualTo(ErrorCodeEnum.MAX_UPLOAD_SIZE_EXCEEDED.getCode());
        assertThat(maxUploadRes.getBody().error().message()).isEqualTo(ErrorCodeEnum.MAX_UPLOAD_SIZE_EXCEEDED.getMessage());

        ResponseEntity<ApiResponse<Void>> deniedRes =
                handler.handleAccessDenied(new AccessDeniedException("denied"), request);
        assertThat(deniedRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(deniedRes.getBody()).isNotNull();
        assertThat(deniedRes.getBody().error().errorCode()).isEqualTo(ErrorCodeEnum.FORBIDDEN.getCode());
        assertThat(deniedRes.getBody().error().message()).isEqualTo(ErrorCodeEnum.FORBIDDEN.getMessage());

        ResponseEntity<ApiResponse<Void>> unauthRes =
                handler.handleAuthenticationException(mock(AuthenticationException.class), request);
        assertThat(unauthRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthRes.getBody()).isNotNull();
        assertThat(unauthRes.getBody().error().errorCode()).isEqualTo(ErrorCodeEnum.UNAUTHORIZED.getCode());
        assertThat(unauthRes.getBody().error().message()).isEqualTo(ErrorCodeEnum.UNAUTHORIZED.getMessage());
    }

    @Test
    void transactionsGetHistory_rejectsMalformedMonthWithDateTimeParseException() {
        TransactionsService transactionsService = new TransactionsService(
                accountLedgerEntryRepository,
                accountRepository,
                new TransactionMapper()
        );

        assertThatThrownBy(() -> transactionsService.getTransactionHistory(
                "usr_01", "2026-99", null, null, null, null, null, null, null, null
        )).isInstanceOf(DateTimeParseException.class);
    }

    @Test
    void wrappedAndInsights_rejectMalformedPeriodBeforeQueryingDatabase() {
        // Consent gate is off by default (NARA_WRAPPED_CONSENT_GATE), so privacy is never consulted here.
        PrivacyService privacyService = mock(PrivacyService.class);
        WrappedTransactionRepository wrappedTransactions = mock(WrappedTransactionRepository.class);
        WrappedSnapshotRepository wrappedSnapshots = mock(WrappedSnapshotRepository.class);
        InsightsTransactionRepository insightsTransactions = mock(InsightsTransactionRepository.class);
        RecapSettingRepository recapSettings = mock(RecapSettingRepository.class);

        WrappedService wrappedService = new WrappedService(
                wrappedTransactions,
                wrappedSnapshots,
                new WrappedMapper(),
                privacyService,
                mock(GamificationService.class),
                new ObjectMapper()
        );
        InsightsService insightsService = new InsightsService(insightsTransactions, recapSettings, new InsightsMapper());

        assertThatThrownBy(() -> wrappedService.getWrapped("usr_01", "2026-99"))
                .isInstanceOf(DateTimeParseException.class);
        assertThatThrownBy(() -> insightsService.getFinancialRecap("usr_01", "2026-99", null, null))
                .isInstanceOf(DateTimeParseException.class);
        assertThatThrownBy(() -> insightsService.getCategoryTransactions("usr_01", "FOOD_BEVERAGE", "2026-99", null, null))
                .isInstanceOf(DateTimeParseException.class);

        verifyNoInteractions(wrappedTransactions, wrappedSnapshots, insightsTransactions, recapSettings);
    }

    @Test
    void executeTransfer_rejectsAmountMismatchAgainstDraftBeforePinVerification() {
        TransfersService transfersService = new TransfersService(
                bankRepository,
                transferMethodRepository,
                transferDraftRepository,
                transferRepository,
                accountRepository,
                pinVerificationService,
                questSyncService,
                transferRecipientService,
                transferLedgerService,
                new TransferMapper()
        );

        TransferDraftStateProjection draft = mock(TransferDraftStateProjection.class);
        when(draft.getUserId()).thenReturn("usr_01");
        when(draft.getDraftState()).thenReturn(TransferDraftStateEnum.ACTIVE.name());
        when(draft.getAmount()).thenReturn(BigDecimal.valueOf(100_000L));

        when(transferRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-01"))
                .thenReturn(Optional.empty());
        when(transferDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));

        TransferExecuteRequest request = new TransferExecuteRequest(
                "inq_tok_01", "acc_01", BigDecimal.valueOf(250_000L), "BI_FAST", "OTHERS", "Uji", "123456"
        );

        assertThatThrownBy(() -> transfersService.executeTransfer(
                "usr_01", "idem-01", request, "sess_01", "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCodeEnum.VALIDATION_ERROR);
                    assertThat(be.getDetails()).containsEntry(
                            TransferErrorDetailKeyEnum.EXPECTED_AMOUNT.getKey(), BigDecimal.valueOf(100_000L));
                    assertThat(be.getDetails()).containsEntry(
                            TransferErrorDetailKeyEnum.REQUESTED_AMOUNT.getKey(), BigDecimal.valueOf(250_000L));
                });

        verifyNoInteractions(pinVerificationService);
    }
}
