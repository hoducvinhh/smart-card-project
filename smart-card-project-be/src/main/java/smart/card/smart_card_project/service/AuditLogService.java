package smart.card.smart_card_project.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import smart.card.smart_card_project.dto.AuditLogResponse;
import smart.card.smart_card_project.dto.PagedResponse;
import smart.card.smart_card_project.entity.AuditActorType;
import smart.card.smart_card_project.entity.AuditResultStatus;
import smart.card.smart_card_project.entity.CardAuditLog;
import smart.card.smart_card_project.repository.CardAuditLogRepository;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final CardAuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(
            UUID cardId,
            String cardUid,
            AuditActorType actorType,
            String actorId,
            String action,
            AuditResultStatus resultStatus,
            String detail,
            String clientIp
    ) {
        CardAuditLog log = CardAuditLog.builder()
                .cardId(cardId)
                .cardUid(cardUid)
                .actorType(actorType)
                .actorId(actorId)
                .action(action)
                .resultStatus(resultStatus)
                .detail(detail)
                .clientIp(clientIp)
                .build();
        auditLogRepository.save(log);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AuditLogResponse> search(
            String cardUid,
            String action,
            AuditActorType actorType,
            AuditResultStatus resultStatus,
            Pageable pageable
    ) {
        Specification<CardAuditLog> spec = Specification.where((root, query, cb) -> cb.conjunction());
        if (cardUid != null && !cardUid.isBlank()) {
            String trimmed = cardUid.trim().toLowerCase();
            spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("cardUid")), "%" + trimmed + "%"));
        }
        if (action != null && !action.isBlank()) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("action"), action.trim()));
        }
        if (actorType != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("actorType"), actorType));
        }
        if (resultStatus != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("resultStatus"), resultStatus));
        }

        Page<AuditLogResponse> page = auditLogRepository.findAll(spec, pageable)
                .map(log -> new AuditLogResponse(
                        log.getId(),
                        log.getCardId(),
                        log.getCardUid(),
                        log.getActorType(),
                        log.getActorId(),
                        log.getAction(),
                        log.getResultStatus(),
                        log.getDetail(),
                        log.getClientIp(),
                        log.getCreatedAt()
                ));
        return PagedResponse.from(page);
    }
}
