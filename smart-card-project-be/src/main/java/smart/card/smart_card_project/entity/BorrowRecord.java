package smart.card.smart_card_project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "borrow_records")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BorrowRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "card_id", nullable = false)
    private UUID cardId;

    @Column(name = "card_uid", nullable = false, length = 64)
    private String cardUid;

    @Column(name = "book_id", nullable = false)
    private UUID bookId;

    @Column(name = "book_code", nullable = false, length = 50)
    private String bookCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private BorrowStatus status;

    @Column(name = "borrowed_at", nullable = false)
    private OffsetDateTime borrowedAt;

    @Column(name = "due_date", nullable = false)
    private OffsetDateTime dueDate;

    @Column(name = "returned_at")
    private OffsetDateTime returnedAt;

    @Builder.Default
    @Column(name = "renewal_count", nullable = false)
    private int renewalCount = 0;

    @Builder.Default
    @Column(name = "max_renewals", nullable = false)
    private int maxRenewals = 2;

    @Builder.Default
    @Column(name = "overdue_days", nullable = false)
    private int overdueDays = 0;

    @Builder.Default
    @Column(name = "fine_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal fineAmount = BigDecimal.ZERO;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "fine_status", nullable = false, length = 20)
    private FineStatus fineStatus = FineStatus.NONE;

    @Column(name = "borrow_payload", nullable = false, columnDefinition = "TEXT")
    private String borrowPayload;

    @Column(name = "borrow_signature_b64", nullable = false, columnDefinition = "TEXT")
    private String borrowSignatureB64;

    @Column(name = "return_payload", columnDefinition = "TEXT")
    private String returnPayload;

    @Column(name = "return_signature_b64", columnDefinition = "TEXT")
    private String returnSignatureB64;

    @Builder.Default
    @Column(name = "signature_verified", nullable = false)
    private boolean signatureVerified = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }
}
