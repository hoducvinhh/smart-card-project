package smart.card.smart_card_project.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public record LoanPinActionRequest(
        @NotBlank(message = "Card UID is required")
        String cardUid,
        @NotBlank(message = "PIN is required")
        String pin,
        UUID challengeId
) {
}
