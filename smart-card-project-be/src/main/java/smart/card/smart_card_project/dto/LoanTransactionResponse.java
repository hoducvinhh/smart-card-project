package smart.card.smart_card_project.dto;

import smart.card.smart_card_project.smartcard.JCardSimCardManager;

public record LoanTransactionResponse(
        BorrowRecordResponse loan,
        String rsaAlgorithm,
        String publicKeyFingerprint,
        String canonicalPayload,
        String signatureBase64,
        boolean signatureVerified,
        JCardSimCardManager.ApduExchangeResult verifyPinApdu,
        JCardSimCardManager.SignatureApduResult signApdu
) {
}
