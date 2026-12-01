package smart.card.smart_card_project.dto;

import jakarta.validation.constraints.NotBlank;

public record ResetPinRequest(
        @NotBlank(message = "New PIN is required")
        String newPin
) {
}
