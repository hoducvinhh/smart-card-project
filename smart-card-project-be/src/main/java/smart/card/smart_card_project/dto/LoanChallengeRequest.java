package smart.card.smart_card_project.dto;

import jakarta.validation.constraints.NotBlank;

public record LoanChallengeRequest(
        @NotBlank(message = "Card UID is required")
        String cardUid,
        @NotBlank(message = "Action is required (BORROW, RETURN, RENEW)")
        String action,
        @NotBlank(message = "Target reference (bookCode or loanId) is required")
        String targetRef
) {
}
