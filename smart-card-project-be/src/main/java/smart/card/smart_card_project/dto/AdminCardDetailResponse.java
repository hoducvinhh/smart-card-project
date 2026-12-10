package smart.card.smart_card_project.dto;

import smart.card.smart_card_project.entity.CardStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AdminCardDetailResponse(
        UUID id,
        String cardUid,
        CardStatus status,
        int pinAttemptsRemaining,
        int maxPinAttempts,
        CardProfilePayload profile,
        String avatarBase64,
        String avatarContentType,
        OffsetDateTime lockedAt,
        OffsetDateTime deletedAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        boolean mustChangePin
) {
}
