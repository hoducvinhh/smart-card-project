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
import smart.card.smart_card_project.crypto.RsaTransactionCryptoService;
import smart.card.smart_card_project.dto.AdminCardDetailResponse;
import smart.card.smart_card_project.dto.AdminCardSummaryResponse;
import smart.card.smart_card_project.dto.AdminStatsResponse;
import smart.card.smart_card_project.dto.CardProfilePayload;
import smart.card.smart_card_project.dto.CardPublicKeyResponse;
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
import smart.card.smart_card_project.smartcard.LibraryCardApplet;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.SecretKey;
import java.time.Year;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminCardService {

    private final SmartCardRepository smartCardRepository;
    private final AesPinCryptoService aesPinCryptoService;
    private final CardCryptoSupport cryptoSupport;
    private final AppProperties appProperties;
    private final AuditLogService auditLogService;
    private final JCardSimCardManager jCardSimCardManager;
    private final RsaTransactionCryptoService rsaTransactionCryptoService;
    private final ObjectMapper objectMapper;

    private static final String DEFAULT_INITIAL_PIN = "123456";

    @Transactional(readOnly = true)
    public String previewNextCardUid() {
        return generateNextCardUid();
    }

    private String generateNextCardUid() {
        String prefix = "CARD-" + Year.now().getValue() + "-";
        List<String> existing = smartCardRepository.findCardUidsByPrefix(prefix + "%");
        int maxSeq = 0;
        for (String uid : existing) {
            if (uid != null && uid.startsWith(prefix)) {
                String suffix = uid.substring(prefix.length());
                try {
                    int val = Integer.parseInt(suffix);
                    if (val > maxSeq) {
                        maxSeq = val;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return String.format("%s%03d", prefix, maxSeq + 1);
    }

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
                .map(this::toSummaryResponse);
        return PagedResponse.from(page);
    }

    @Transactional
    public AdminCardDetailResponse createCard(CreateCardRequest req, String adminUsername, String clientIp) {
        String cardUid = generateNextCardUid();
        if (smartCardRepository.existsByCardUid(cardUid)) {
            throw new ApiException(HttpStatus.CONFLICT, "CARD_ALREADY_EXISTS", "Card UID already exists: " + cardUid);
        }

        String initialPin = DEFAULT_INITIAL_PIN;
        cryptoSupport.validatePinFormat(initialPin);
        var avatar = cryptoSupport.decodeAndValidateAvatar(req.avatarBase64(), req.avatarContentType());

        int maxAttempts = appProperties.getCard().getMaxPinAttempts();
        SecretKey dek = aesPinCryptoService.generateDataEncryptionKey();

        SmartCard card = SmartCard.builder()
                .cardUid(cardUid)
                .status(CardStatus.ACTIVE)
                .pinAttemptsRemaining(maxAttempts)
                .maxPinAttempts(maxAttempts)
                .mustChangePin(true)
                .build();

        cryptoSupport.applyPinProtection(card, initialPin, dek);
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

        // Install LibraryCardApplet on jCardSim virtual card, verify PIN, export RSA-2048 public key, and write full JSON profile
        jCardSimCardManager.installAndInitializeCard(cardUid, initialPin, maxAttempts);
        jCardSimCardManager.verifyPin(cardUid, initialPin);
        jCardSimCardManager.writeEncryptedCardSummary(cardUid, objectMapper.writeValueAsString(profile));
        card.setCardPublicKey(jCardSimCardManager.getCardPublicKeyEncoded(cardUid));
        card.setPublicKeyAlgorithm(RsaTransactionCryptoService.ALGORITHM_LABEL);
        card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(cardUid));
        card.setEepromSyncPending(false);

        SmartCard saved = smartCardRepository.save(card);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_CREATE",
                AuditResultStatus.SUCCESS,
                "Issued smart card, installed jCardSim applet (" + JCardSimCardManager.APPLET_AID_HEX + "), and persisted encrypted EEPROM",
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
        // Admin does not hold user's plaintext PIN; virtual card EEPROM will sync on next user PIN verification
        card.setEepromSyncPending(true);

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

        if (jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts())) {
            jCardSimCardManager.setCardState(card.getCardUid(), LibraryCardApplet.STATE_SOFT_DELETED);
            card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(card.getCardUid()));
        }

        SmartCard saved = smartCardRepository.save(card);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_SOFT_DELETE",
                AuditResultStatus.SUCCESS,
                "Card closed/soft-deleted on jCardSim virtual card; encrypted EEPROM preserved",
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

        if (jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts())) {
            jCardSimCardManager.setCardState(card.getCardUid(), LibraryCardApplet.STATE_ACTIVE);
            jCardSimCardManager.unblockPin(card.getCardUid(), null);
            card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(card.getCardUid()));
        }

        SmartCard saved = smartCardRepository.save(card);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_RESTORE",
                AuditResultStatus.SUCCESS,
                "Card restored to ACTIVE on jCardSim virtual card with preserved EEPROM data",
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

        if (jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts())) {
            jCardSimCardManager.setCardState(card.getCardUid(), LibraryCardApplet.STATE_ADMIN_LOCKED);
            card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(card.getCardUid()));
        }

        SmartCard saved = smartCardRepository.save(card);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_LOCK",
                AuditResultStatus.SUCCESS,
                "Card manually locked on jCardSim virtual card; EEPROM data preserved",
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

        if (jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts())) {
            jCardSimCardManager.setCardState(card.getCardUid(), LibraryCardApplet.STATE_ACTIVE);
            jCardSimCardManager.unblockPin(card.getCardUid(), null);
            card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(card.getCardUid()));
        }

        SmartCard saved = smartCardRepository.save(card);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_UNBLOCK",
                AuditResultStatus.SUCCESS,
                "Card unblocked on jCardSim virtual card and PIN retry counter reset",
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
        String targetPin = (req.newPin() == null || req.newPin().isBlank()) ? DEFAULT_INITIAL_PIN : req.newPin().trim();
        cryptoSupport.validatePinFormat(targetPin);

        // Recover DEK via admin recovery wrap so all personal data & photo remain intact
        SecretKey dek = cryptoSupport.unwrapDekWithAdminMasterKey(card);
        cryptoSupport.applyPinProtection(card, targetPin, dek);
        CardProfilePayload profile = cryptoSupport.decryptProfile(card, dek);

        card.setDeletedAt(null);
        card.setLockedAt(null);
        card.setStatus(CardStatus.ACTIVE);
        card.setPinAttemptsRemaining(card.getMaxPinAttempts());
        card.setEepromSyncPending(false);
        card.setMustChangePin(true);

        boolean loaded = jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts());
        jCardSimCardManager.unblockPin(card.getCardUid(), targetPin);
        jCardSimCardManager.verifyPin(card.getCardUid(), targetPin);
        jCardSimCardManager.writeEncryptedCardSummary(card.getCardUid(), objectMapper.writeValueAsString(profile));
        if (!loaded || card.getCardPublicKey() == null) {
            card.setCardPublicKey(jCardSimCardManager.getCardPublicKeyEncoded(card.getCardUid()));
            card.setPublicKeyAlgorithm(RsaTransactionCryptoService.ALGORITHM_LABEL);
        }
        card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(card.getCardUid()));

        SmartCard saved = smartCardRepository.save(card);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "CARD_RESET_PIN",
                AuditResultStatus.SUCCESS,
                "Admin reset PIN on jCardSim virtual card and re-encrypted EEPROM profile",
                clientIp
        );
        return toSummaryResponse(saved);
    }

    @Transactional(readOnly = true)
    public JCardSimCardManager.ApduExchangeResult getSimulatorStatus(String cardUid) {
        SmartCard card = findCardOrThrow(cardUid);
        jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts());
        return jCardSimCardManager.queryStatus(card.getCardUid());
    }

    @Transactional(readOnly = true)
    public CardPublicKeyResponse getCardPublicKey(String cardUid) {
        SmartCard card = findCardOrThrow(cardUid);
        byte[] pub = card.getCardPublicKey();
        String encoded = pub != null ? java.util.Base64.getEncoder().encodeToString(pub) : null;
        return new CardPublicKeyResponse(
                card.getCardUid(),
                card.getPublicKeyAlgorithm() != null ? card.getPublicKeyAlgorithm() : RsaTransactionCryptoService.ALGORITHM_LABEL,
                encoded,
                rsaTransactionCryptoService.publicKeyFingerprint(pub)
        );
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
                card.getUpdatedAt(),
                card.isMustChangePin()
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
                card.getUpdatedAt(),
                card.isMustChangePin()
        );
    }
}
