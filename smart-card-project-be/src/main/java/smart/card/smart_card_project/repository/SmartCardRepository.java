package smart.card.smart_card_project.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import smart.card.smart_card_project.entity.CardStatus;
import smart.card.smart_card_project.entity.SmartCard;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SmartCardRepository extends JpaRepository<SmartCard, UUID>, JpaSpecificationExecutor<SmartCard> {

    Optional<SmartCard> findByCardUid(String cardUid);

    boolean existsByCardUid(String cardUid);

    @Query("SELECT s.cardUid FROM SmartCard s WHERE s.cardUid LIKE :prefix ORDER BY s.cardUid DESC")
    List<String> findCardUidsByPrefix(@Param("prefix") String prefix);

    long countByStatusAndDeletedAtIsNull(CardStatus status);

    long countByDeletedAtIsNotNull();

    long countByDeletedAtIsNull();
}
