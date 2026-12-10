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

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "smart_cards")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SmartCard {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "card_uid", nullable = false, unique = true, length = 64)
    private String cardUid;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CardStatus status;

    @Column(name = "pin_hash", nullable = false)
    private String pinHash;

    @Column(name = "pin_salt", nullable = false)
    private byte[] pinSalt;

    @Column(name = "pin_attempts_remaining", nullable = false)
    private int pinAttemptsRemaining;

    @Column(name = "max_pin_attempts", nullable = false)
    private int maxPinAttempts;

    @Column(name = "pin_kdf_salt", nullable = false)
    private byte[] pinKdfSalt;

    @Column(name = "pin_wrapped_dek", nullable = false)
    private byte[] pinWrappedDek;

    @Column(name = "pin_wrap_iv", nullable = false)
    private byte[] pinWrapIv;

    @Column(name = "admin_wrapped_dek", nullable = false)
    private byte[] adminWrappedDek;

    @Column(name = "admin_wrap_iv", nullable = false)
    private byte[] adminWrapIv;

    @Column(name = "profile_iv", nullable = false)
    private byte[] profileIv;

    @Column(name = "encrypted_profile", nullable = false, length = 65535)
    private byte[] encryptedProfile;

    @Column(name = "avatar_iv")
    private byte[] avatarIv;

    @Column(name = "encrypted_avatar", length = 1048576)
    private byte[] encryptedAvatar;

    @Column(name = "avatar_content_type", length = 50)
    private String avatarContentType;

    @Column(name = "virtual_card_eeprom", length = 16384)
    private byte[] virtualCardEeprom;

    @Builder.Default
    @Column(name = "eeprom_sync_pending", nullable = false)
    private boolean eepromSyncPending = false;

    @Builder.Default
    @Column(name = "must_change_pin", nullable = false)
    private boolean mustChangePin = false;

    @Column(name = "card_public_key", length = 1024)
    private byte[] cardPublicKey;

    @Column(name = "public_key_algorithm", length = 40)
    private String publicKeyAlgorithm;

    @Column(name = "locked_at")
    private OffsetDateTime lockedAt;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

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

    public boolean isSoftDeleted() {
        return this.deletedAt != null || this.status == CardStatus.DISABLED;
    }
}
