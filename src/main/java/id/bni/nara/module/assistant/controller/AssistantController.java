package id.bni.nara.module.assistant.controller;

import id.bni.nara.common.api.ApiResponse;
import id.bni.nara.common.security.AuthPrincipal;
import id.bni.nara.module.assistant.model.constants.AssistantChannelEnum;
import id.bni.nara.module.assistant.model.constants.AssistantErrorEnum;
import id.bni.nara.module.assistant.model.dto.request.AssistantChatRequest;
import id.bni.nara.module.assistant.model.dto.request.AssistantTopupBillExecuteRequest;
import id.bni.nara.module.assistant.model.dto.request.AssistantTopupBillInquiryRequest;
import id.bni.nara.module.assistant.model.dto.response.AssistantChatResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantVoiceResponse;
import id.bni.nara.module.assistant.model.dto.response.AssistantVoiceTranscribeResponse;
import id.bni.nara.module.assistant.service.AssistantService;
import id.bni.nara.module.transfers.model.dto.response.TransferReceiptDataDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/api/v1/assistant")
@RequiredArgsConstructor
@Tag(name = "Sahabat Wondr Assistant (MVP-01..04)", description = "Chat NLU, 4 Pengaman HITL, Voice Stateless, & Top-Up E-Wallet")
public class AssistantController {

    private final AssistantService assistantService;

    @PostMapping("/chat")
    @Operation(summary = "Proses perintah bahasa alami (Tier-0 Fast Router + Pluggable LLM Read-Only)")
    public ApiResponse<AssistantChatResponse> processChatMessage(
            @AuthenticationPrincipal AuthPrincipal authenticatedUser,
            @Valid @RequestBody AssistantChatRequest chatRequest
    ) {
        return ApiResponse.success(
                assistantService.chat(
                        authenticatedUser.userId(),
                        chatRequest,
                        AssistantChannelEnum.TEXT.name()
                )
        );
    }

    @PostMapping(value = "/voice/transcribe", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Transkripsi audio suara stateless di RAM (0 BLOB)")
    public ApiResponse<AssistantVoiceTranscribeResponse> transcribeVoiceCommand(
            @RequestPart("audio") MultipartFile audioFile,
            @RequestParam("sessionId") String sessionId,
            @RequestParam(value = "durationSec", required = false) String durationSec
    ) {
        byte[] audioBytes = readAudioBytes(audioFile);
        Integer durationSeconds = parseDurationSeconds(durationSec);
        return ApiResponse.success(assistantService.transcribeVoice(
                audioBytes, audioFile.getOriginalFilename(), audioFile.getContentType(), durationSeconds
        ));
    }

    @PostMapping(value = "/voice", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Endpoint gabungan STT + NLU (Fallback One-Step Voice)")
    public ApiResponse<AssistantVoiceResponse> processVoiceOneStep(
            @AuthenticationPrincipal AuthPrincipal authenticatedUser,
            @RequestPart("audio") MultipartFile audioFile,
            @RequestParam("sessionId") String sessionId,
            @RequestParam(value = "durationSec", required = false) String durationSec,
            @RequestParam(value = "preferredSourceAccountId", required = false) String preferredSourceAccountId
    ) {
        byte[] audioBytes = readAudioBytes(audioFile);
        Integer durationSeconds = parseDurationSeconds(durationSec);
        return ApiResponse.success(assistantService.processVoiceOneStep(
                authenticatedUser.userId(),
                sessionId,
                audioBytes,
                audioFile.getOriginalFilename(),
                audioFile.getContentType(),
                durationSeconds,
                preferredSourceAccountId
        ));
    }

    @PostMapping("/topup-bill/inquiry")
    @Operation(summary = "Draf top-up e-wallet dari form (tanpa chat); eksekusi tetap lewat /topup-bill/execute + PIN")
    public ApiResponse<AssistantChatResponse> inquireTopupBill(
            @AuthenticationPrincipal AuthPrincipal authenticatedUser,
            @Valid @RequestBody AssistantTopupBillInquiryRequest inquiryRequest
    ) {
        return ApiResponse.success(assistantService.inquireTopupBill(authenticatedUser.userId(), inquiryRequest));
    }

    @PostMapping("/topup-bill/execute")
    @Operation(summary = "Eksekusi top-up e-wallet atomik dengan Idempotency-Key & PIN HITL")
    public ApiResponse<TransferReceiptDataDto> executeTopupBill(
            @AuthenticationPrincipal AuthPrincipal authenticatedUser,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody AssistantTopupBillExecuteRequest executeRequest,
            HttpServletRequest httpServletRequest
    ) {
        return ApiResponse.success(assistantService.executeTopupBill(
                authenticatedUser.userId(),
                idempotencyKey,
                executeRequest,
                authenticatedUser.sessionId(),
                httpServletRequest.getRemoteAddr()
        ));
    }

    private byte[] readAudioBytes(MultipartFile audioFile) {
        if (audioFile == null || audioFile.isEmpty()) {
            throw AssistantErrorEnum.AUDIO_FILE_EMPTY.toException();
        }
        try {
            return audioFile.getBytes();
        } catch (IOException ex) {
            throw AssistantErrorEnum.AUDIO_READ_FAILED.toException();
        }
    }

    private Integer parseDurationSeconds(String durationSec) {
        if (durationSec == null || durationSec.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(durationSec.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
