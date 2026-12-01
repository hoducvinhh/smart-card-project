package smart.card.smart_card_project.dto;

import jakarta.validation.constraints.NotBlank;

public record VerifyPinRequest(
        @NotBlank(message = "PIN is required")
        String pin
) {
}
