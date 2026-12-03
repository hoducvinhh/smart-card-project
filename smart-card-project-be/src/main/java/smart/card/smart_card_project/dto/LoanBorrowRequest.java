package smart.card.smart_card_project.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public record LoanBorrowRequest(
        @NotBlank(message = "Card UID is required")
        String cardUid,
        @NotBlank(message = "Book code is required")
        String bookCode,
        @NotBlank(message = "PIN is required")
        String pin,
        UUID challengeId
) {
}
