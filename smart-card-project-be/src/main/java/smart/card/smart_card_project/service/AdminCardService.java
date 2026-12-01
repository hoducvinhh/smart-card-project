package smart.card.smart_card_project.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import smart.card.smart_card_project.config.AppProperties;
import smart.card.smart_card_project.crypto.AesPinCryptoService;
import smart.card.smart_card_project.dto.AdminCardDetailResponse;
import smart.card.smart_card_project.dto.AdminCardSummaryResponse;
import smart.card.smart_card_project.dto.AdminStatsResponse;
import smart.card.smart_card_project.dto.CardProfilePayload;
import smart.card.smart_card_project.dto.CreateCardRequest;
import smart.card.smart_card_project.dto.PagedResponse;
import smart.card.smart_card_project.dto.ResetPinRequest;
import smart.card.smart_card_project.dto.UpdateCardByAdminRequest;
import smart.card.smart_card_project.entity.AuditActorType;
import smart.card.smart_card_project.entity.AuditResultStatus;
import smart.card.smart_card_project.entity.CardStatus;
import smart.card.smart_card_project.entity.SmartCard;
import smart.card.smart_card_project.exception.ApiException;
import smart.card.smart_card_project.repository.SmartCardRepository;
import smart.card.smart_card_project.smartcard.JCardSimCardManager;

import javax.crypto.SecretKey;

@Service
@RequiredArgsConstructor
public class AdminCardService {

    private final SmartCardRepository smartCardRepository;
    private final AesPinCryptoService aesPinCryptoService;
    private final CardCryptoSupport cryptoSupport;
    private final AppProperties appProperties;
    private final AuditLogService auditLogService;
    private final JCardSimCardManager jCardSimCardManager;

    @Transactional(readOnly = true)
    public AdminStatsResponse getStats() {
        long active = smartCardRepository.countByStatusAndDeletedAtIsNull(CardStatus.ACTIVE);
        long locked = smartCardRepository.countByStatusAndDeletedAtIsNull(CardStatus.LOCKED);
        long disabled = smartCardRepository.countByDeletedAtIsNotNull();
        long total = smartCardRepository.count();
        return new AdminStatsResponse(total, active, locked, disabled);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminCardSummaryResponse> listCards(
            String keyword,
            CardStatus status,
            boolean includeDeleted,
            Pageable pageable
    ) {
        Specification<SmartCard> spec = Specification.where((root, query, cb) -> cb.conjunction());
        if (!includeDeleted) {
            spec = spec.and((root, query, cb) -> cb.isNull(root.get("deletedAt")));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim().toLowerCase();
            spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("cardUid")), "%" + kw + "%"));
        }

        Page<AdminCardSummaryResponse> page = smartCardRepository.findAll(spec, pageable)
                .map(card -> new AdminCardSummaryResponse(
                        card.getId(),
                        card.getCardUid(),
                        card.getStatus(),
                        card.getPinAttemptsRemaining(),
                        card.getMaxPinAttempts(),
                        card.getEncryptedAvatar() != null,
                        card.getLockedAt(),
                        card.getDeletedAt(),
                        card.getCreatedAt(),
                        card.getUpdatedAt()
                ));
        return PagedResponse.from(page);
    }

    @Transactional
    public AdminCardDetailResponse createCard(CreateCardRequest req, String adminUsername, String clientIp) {
        String cardUid = req.cardUid().trim();
        if (smartCardRepository.existsByCardUid(cardUid)) {
            throw new ApiException(HttpStatus.CONFLICT, "CARD_ALREADY_EXISTS", "Card UID already exists: " + cardUid);
        }

        cryptoSupport.validatePinFormat(req.pin());
        var avatar = cryptoSupport.decodeAndValidateAvatar(req.avatarBase64(), req.avatarContentType());

        int maxAttempts = appProperties.getCard().getMaxPinAttempts();
        SecretKey dek = aesPinCryptoService.generateDataEncryptionKey();

        SmartCard card = SmartCard.builder()
                .cardUid(cardUid)
                .status(CardStatus.ACTIVE)
                .pinAttemptsRemaining(maxAttempts)
                .maxPinAttempts(maxAttempts)
                .build();

        cryptoSupport.applyPinProtection(card, req.pin(), dek);
        cryptoSupport.applyAdminRecoveryWrap(card, dek);

        CardProfilePayload profile = new CardProfilePayload(
                req.readerCode().trim(),
                req.fullName().trim(),
                req.dateOfBirth(),
                req.studentId().trim(),
                req.email().trim()
        );
        cryptoSupport.encryptProfile(card, profile, dek);
        cryptoSupport.encryptAvatar(card, avatar, dek);

        SmartCard saved = smartCardRepository.save(card);

        // Install LibraryCardApplet onto jCardSim virtual card and write encrypted summary
        jCardSimCardManager.installAndInitializeCard(saved.getCardUid(), req.pin(), maxAttempts);
        jCardSimCardManager.verifyPin(saved.getCardUid(), req.pin());
        jCardSimCardManager.writeEncryptedCardSummary(
                saved.getCardUid(),
                profile.readerCode() + "|" + profile.studentId() + "|" + profile.fullName()
        );

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_CREATE",
                AuditResultStatus.SUCCESS,
                "Issued new smart card, installed jCardSim applet (" + JCardSimCardManager.APPLET_AID_HEX + "), and encrypted profile with AES",
                clientIp
        );

        return toDetailResponse(saved, profile, cryptoSupport.decryptAvatarBase64(saved, dek));
    }

    @Transactional(readOnly = true)
    public AdminCardDetailResponse getCardDetail(String cardUid, String adminUsername, String clientIp) {
        SmartCard card = findCardOrThrow(cardUid);
        SecretKey dek = cryptoSupport.unwrapDekWithAdminMasterKey(card);
        CardProfilePayload profile = cryptoSupport.decryptProfile(card, dek);
        String avatarBase64 = cryptoSupport.decryptAvatarBase64(card, dek);

        auditLogService.record(
                card.getId(),
                card.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_VIEW_DETAIL",
                AuditResultStatus.SUCCESS,
                "Admin viewed decrypted cardholder profile",
                clientIp
        );

        return toDetailResponse(card, profile, avatarBase64);
    }

    @Transactional
    public AdminCardDetailResponse updateCard(
            String cardUid,
            UpdateCardByAdminRequest req,
            String adminUsername,
            String clientIp
    ) {
        SmartCard card = findCardOrThrow(cardUid);
        SecretKey dek = cryptoSupport.unwrapDekWithAdminMasterKey(card);

        CardProfilePayload updatedProfile = new CardProfilePayload(
                req.readerCode().trim(),
                req.fullName().trim(),
                req.dateOfBirth(),
                req.studentId().trim(),
                req.email().trim()
        );
        cryptoSupport.encryptProfile(card, updatedProfile, dek);

        if (req.removeAvatar()) {
            cryptoSupport.clearAvatar(card);
        } else if (req.avatarBase64() != null && !req.avatarBase64().isBlank()) {
            var avatar = cryptoSupport.decodeAndValidateAvatar(req.avatarBase64(), req.avatarContentType());
            cryptoSupport.encryptAvatar(card, avatar, dek);
        }

        SmartCard saved = smartCardRepository.save(card);
        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_UPDATE",
                AuditResultStatus.SUCCESS,
                "Admin updated cardholder profile",
                clientIp
        );

        return toDetailResponse(saved, updatedProfile, cryptoSupport.decryptAvatarBase64(saved, dek));
    }

    @Transactional
    public AdminCardSummaryResponse softDeleteCard(String cardUid, String adminUsername, String clientIp) {
        SmartCard card = findCardOrThrow(cardUid);
        if (card.isSoftDeleted()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ALREADY_DISABLED", "Card is already closed/soft-deleted");
        }
        card.setStatus(CardStatus.DISABLED);
        card.setDeletedAt(java.time.OffsetDateTime.now());
        SmartCard saved = smartCardRepository.save(card);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_SOFT_DELETE",
                AuditResultStatus.SUCCESS,
                "Card closed/soft-deleted; encrypted personal data preserved",
                clientIp
        );
        return toSummaryResponse(saved);
    }

    @Transactional
    public AdminCardSummaryResponse restoreCard(String cardUid, String adminUsername, String clientIp) {
        SmartCard card = findCardOrThrow(cardUid);
        if (!card.isSoftDeleted()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_DISABLED", "Card is not closed/soft-deleted");
        }
        card.setDeletedAt(null);
        card.setLockedAt(null);
        card.setStatus(CardStatus.ACTIVE);
        card.setPinAttemptsRemaining(card.getMaxPinAttempts());
        SmartCard saved = smartCardRepository.save(card);
        jCardSimCardManager.unblockPin(saved.getCardUid(), null);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_RESTORE",
                AuditResultStatus.SUCCESS,
                "Card restored to ACTIVE with preserved cardholder data",
                clientIp
        );
        return toSummaryResponse(saved);
    }

    @Transactional
    public AdminCardSummaryResponse lockCard(String cardUid, String adminUsername, String clientIp) {
        SmartCard card = findCardOrThrow(cardUid);
        if (card.isSoftDeleted()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CARD_DISABLED", "Cannot lock a soft-deleted card");
        }
        card.setStatus(CardStatus.LOCKED);
        card.setLockedAt(java.time.OffsetDateTime.now());
        SmartCard saved = smartCardRepository.save(card);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_LOCK",
                AuditResultStatus.SUCCESS,
                "Card manually locked by admin; personal data preserved",
                clientIp
        );
        return toSummaryResponse(saved);
    }

    @Transactional
    public AdminCardSummaryResponse unblockCard(String cardUid, String adminUsername, String clientIp) {
        SmartCard card = findCardOrThrow(cardUid);
        if (card.isSoftDeleted()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CARD_DISABLED", "Restore soft-deleted card before unblocking");
        }
        card.setStatus(CardStatus.ACTIVE);
        card.setLockedAt(null);
        card.setPinAttemptsRemaining(card.getMaxPinAttempts());
        SmartCard saved = smartCardRepository.save(card);
        jCardSimCardManager.unblockPin(saved.getCardUid(), null);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_UNBLOCK",
                AuditResultStatus.SUCCESS,
                "Card unblocked by admin and PIN retry counter reset",
                clientIp
        );
        return toSummaryResponse(saved);
    }

    @Transactional
    public AdminCardSummaryResponse resetPin(
            String cardUid,
            ResetPinRequest req,
            String adminUsername,
            String clientIp
    ) {
        SmartCard card = findCardOrThrow(cardUid);
        cryptoSupport.validatePinFormat(req.newPin());

        // Recover DEK via admin recovery wrap so all personal data & photo remain intact
        SecretKey dek = cryptoSupport.unwrapDekWithAdminMasterKey(card);
        cryptoSupport.applyPinProtection(card, req.newPin(), dek);

        card.setDeletedAt(null);
        card.setLockedAt(null);
        card.setStatus(CardStatus.ACTIVE);
        card.setPinAttemptsRemaining(card.getMaxPinAttempts());
        SmartCard saved = smartCardRepository.save(card);
        CardProfilePayload profile = cryptoSupport.decryptProfile(saved, dek);
        jCardSimCardManager.unblockPin(saved.getCardUid(), req.newPin());
        jCardSimCardManager.verifyPin(saved.getCardUid(), req.newPin());
        jCardSimCardManager.writeEncryptedCardSummary(
                saved.getCardUid(),
                profile.readerCode() + "|" + profile.studentId() + "|" + profile.fullName()
        );

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_RESET_PIN",
                AuditResultStatus.SUCCESS,
                "Admin reset PIN and reactivated card while preserving encrypted data",
                clientIp
        );
        return toSummaryResponse(saved);
    }

    @Transactional(readOnly = true)
    public JCardSimCardManager.ApduExchangeResult getSimulatorStatus(String cardUid) {
        findCardOrThrow(cardUid);
        return jCardSimCardManager.queryStatus(cardUid.trim());
    }

    private SmartCard findCardOrThrow(String cardUid) {
        return smartCardRepository.findByCardUid(cardUid.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CARD_NOT_FOUND", "Card not found: " + cardUid));
    }

    private AdminCardSummaryResponse toSummaryResponse(SmartCard card) {
        return new AdminCardSummaryResponse(
                card.getId(),
                card.getCardUid(),
                card.getStatus(),
                card.getPinAttemptsRemaining(),
                card.getMaxPinAttempts(),
                card.getEncryptedAvatar() != null,
                card.getLockedAt(),
                card.getDeletedAt(),
                card.getCreatedAt(),
                card.getUpdatedAt()
        );
    }

    private AdminCardDetailResponse toDetailResponse(SmartCard card, CardProfilePayload profile, String avatarBase64) {
        return new AdminCardDetailResponse(
                card.getId(),
                card.getCardUid(),
                card.getStatus(),
                card.getPinAttemptsRemaining(),
                card.getMaxPinAttempts(),
                profile,
                avatarBase64,
                card.getAvatarContentType(),
                card.getLockedAt(),
                card.getDeletedAt(),
                card.getCreatedAt(),
                card.getUpdatedAt()
        );
    }
}
