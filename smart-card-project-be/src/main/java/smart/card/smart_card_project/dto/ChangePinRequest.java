package smart.card.smart_card_project.dto;

import jakarta.validation.constraints.NotBlank;

public record ChangePinRequest(
        @NotBlank(message = "Current PIN is required")
        String oldPin,
        @NotBlank(message = "New PIN is required")
        String newPin
) {
}
