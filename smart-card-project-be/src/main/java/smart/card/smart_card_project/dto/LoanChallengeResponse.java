package smart.card.smart_card_project.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record LoanChallengeResponse(
        UUID challengeId,
        String action,
        String cardUid,
        String targetRef,
        String nonce,
        String canonicalPayload,
        OffsetDateTime expiresAt,
        String publicKeyFingerprint
) {
}
