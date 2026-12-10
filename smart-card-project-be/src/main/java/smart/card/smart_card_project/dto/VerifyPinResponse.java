package smart.card.smart_card_project.dto;

import smart.card.smart_card_project.entity.CardStatus;

import java.time.OffsetDateTime;

public record VerifyPinResponse(
        String cardUid,
        CardStatus status,
        int pinAttemptsRemaining,
        int maxPinAttempts,
        CardProfilePayload profile,
        String avatarBase64,
        String avatarContentType,
        OffsetDateTime updatedAt,
        boolean mustChangePin
) {
}
