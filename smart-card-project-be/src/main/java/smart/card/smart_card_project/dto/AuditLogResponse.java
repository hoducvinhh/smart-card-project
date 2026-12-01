package smart.card.smart_card_project.dto;

import smart.card.smart_card_project.entity.AuditActorType;
import smart.card.smart_card_project.entity.AuditResultStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AuditLogResponse(
        UUID id,
        UUID cardId,
        String cardUid,
        AuditActorType actorType,
        String actorId,
        String action,
        AuditResultStatus resultStatus,
        String detail,
        String clientIp,
        OffsetDateTime createdAt
) {
}
