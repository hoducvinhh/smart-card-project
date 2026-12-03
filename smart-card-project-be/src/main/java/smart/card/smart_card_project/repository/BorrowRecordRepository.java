package smart.card.smart_card_project.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import smart.card.smart_card_project.entity.BorrowRecord;
import smart.card.smart_card_project.entity.BorrowStatus;
import smart.card.smart_card_project.entity.FineStatus;

import java.util.List;
import java.util.UUID;

public interface BorrowRecordRepository extends JpaRepository<BorrowRecord, UUID>, JpaSpecificationExecutor<BorrowRecord> {

    long countByCardUidAndStatus(String cardUid, BorrowStatus status);

    long countByCardUidAndFineStatus(String cardUid, FineStatus fineStatus);

    boolean existsByBookCodeAndStatus(String bookCode, BorrowStatus status);

    List<BorrowRecord> findByCardUidOrderByBorrowedAtDesc(String cardUid);
}
