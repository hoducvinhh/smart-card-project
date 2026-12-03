package smart.card.smart_card_project.dto;

import smart.card.smart_card_project.entity.BorrowStatus;
import smart.card.smart_card_project.entity.FineStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record BorrowRecordResponse(
        UUID id,
        String cardUid,
        String bookCode,
        String bookTitle,
        String bookAuthor,
        BorrowStatus status,
        OffsetDateTime borrowedAt,
        OffsetDateTime dueDate,
        OffsetDateTime returnedAt,
        int renewalCount,
        int maxRenewals,
        int overdueDays,
        BigDecimal fineAmount,
        FineStatus fineStatus,
        String borrowPayload,
        String borrowSignatureB64,
        String returnPayload,
        String returnSignatureB64,
        boolean signatureVerified
) {
}
