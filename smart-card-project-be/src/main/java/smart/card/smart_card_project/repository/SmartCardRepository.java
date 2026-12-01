package smart.card.smart_card_project.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import smart.card.smart_card_project.entity.CardStatus;
import smart.card.smart_card_project.entity.SmartCard;

import java.util.Optional;
import java.util.UUID;

public interface SmartCardRepository extends JpaRepository<SmartCard, UUID>, JpaSpecificationExecutor<SmartCard> {

    Optional<SmartCard> findByCardUid(String cardUid);

    boolean existsByCardUid(String cardUid);

    long countByStatusAndDeletedAtIsNull(CardStatus status);

    long countByDeletedAtIsNotNull();

    long countByDeletedAtIsNull();
}
