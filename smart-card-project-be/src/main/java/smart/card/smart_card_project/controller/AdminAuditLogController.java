package smart.card.smart_card_project.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import smart.card.smart_card_project.dto.AuditLogResponse;
import smart.card.smart_card_project.dto.PagedResponse;
import smart.card.smart_card_project.entity.AuditActorType;
import smart.card.smart_card_project.entity.AuditResultStatus;
import smart.card.smart_card_project.service.AuditLogService;

@RestController
@RequestMapping("/api/v1/admin/audit-logs")
@RequiredArgsConstructor
public class AdminAuditLogController {

    private final AuditLogService auditLogService;

    @GetMapping
    public PagedResponse<AuditLogResponse> listAuditLogs(
            @RequestParam(required = false) String cardUid,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) AuditActorType actorType,
            @RequestParam(required = false) AuditResultStatus resultStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        var pageable = PageRequest.of(Math.max(page, 0), safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        return auditLogService.search(cardUid, action, actorType, resultStatus, pageable);
    }
}
