package smart.card.smart_card_project.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import smart.card.smart_card_project.entity.CardAuditLog;

import java.util.UUID;

public interface CardAuditLogRepository extends JpaRepository<CardAuditLog, UUID>, JpaSpecificationExecutor<CardAuditLog> {
}
