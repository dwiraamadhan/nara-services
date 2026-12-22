package id.bni.nara.module.accounts.model.dto.request;

/** Optional body: only needed when the user has no e-wallet number on file yet. */
public record LinkEwalletRequest(String phoneNumber) {
}
