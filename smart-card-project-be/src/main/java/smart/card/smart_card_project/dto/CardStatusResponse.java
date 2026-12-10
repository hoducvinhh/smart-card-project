package smart.card.smart_card_project.dto;

import smart.card.smart_card_project.entity.CardStatus;

import java.time.OffsetDateTime;

public record CardStatusResponse(
        String cardUid,
        CardStatus status,
        int pinAttemptsRemaining,
        int maxPinAttempts,
        boolean usable,
        OffsetDateTime lockedAt,
        boolean mustChangePin
) {
}
