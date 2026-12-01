package smart.card.smart_card_project.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import smart.card.smart_card_project.crypto.PinHashService;
import smart.card.smart_card_project.dto.CardProfilePayload;
import smart.card.smart_card_project.dto.CardStatusResponse;
import smart.card.smart_card_project.dto.ChangePinRequest;
import smart.card.smart_card_project.dto.UpdateProfileByUserRequest;
import smart.card.smart_card_project.dto.VerifyPinResponse;
import smart.card.smart_card_project.entity.AuditActorType;
import smart.card.smart_card_project.entity.AuditResultStatus;
import smart.card.smart_card_project.entity.CardStatus;
import smart.card.smart_card_project.entity.SmartCard;
import smart.card.smart_card_project.exception.ApiException;
import smart.card.smart_card_project.repository.SmartCardRepository;
import smart.card.smart_card_project.smartcard.JCardSimCardManager;

import javax.crypto.SecretKey;
import java.time.OffsetDateTime;

@Service
@RequiredArgsConstructor
public class MobileCardService {

    private final SmartCardRepository smartCardRepository;
    private final PinHashService pinHashService;
    private final CardCryptoSupport cryptoSupport;
    private final AuditLogService auditLogService;
    private final JCardSimCardManager jCardSimCardManager;

    @Transactional(readOnly = true)
    public CardStatusResponse getCardStatus(String cardUid) {
        SmartCard card = findCardOrThrow(cardUid);
        return new CardStatusResponse(
                card.getCardUid(),
                card.getStatus(),
                card.getPinAttemptsRemaining(),
                card.getMaxPinAttempts(),
                card.getStatus() == CardStatus.ACTIVE && !card.isSoftDeleted(),
                card.getLockedAt()
        );
    }

    @Transactional(noRollbackFor = ApiException.class)
    public VerifyPinResponse verifyPinAndDecrypt(String cardUid, String pin, String clientIp) {
        SmartCard card = findCardOrThrow(cardUid);
        SecretKey dek = authenticateCardPin(card, pin, "PIN_VERIFY", clientIp);

        CardProfilePayload profile = cryptoSupport.decryptProfile(card, dek);
        String avatarBase64 = cryptoSupport.decryptAvatarBase64(card, dek);

        auditLogService.record(
                card.getId(),
                card.getCardUid(),
                AuditActorType.USER_MOBILE,
                card.getCardUid(),
                "PIN_VERIFY_SUCCESS",
                AuditResultStatus.SUCCESS,
                "Cardholder verified PIN and decrypted profile",
                clientIp
        );

        return toVerifyResponse(card, profile, avatarBase64);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public VerifyPinResponse updateProfile(String cardUid, UpdateProfileByUserRequest req, String clientIp) {
        SmartCard card = findCardOrThrow(cardUid);
        SecretKey dek = authenticateCardPin(card, req.pin(), "PROFILE_UPDATE_USER", clientIp);

        CardProfilePayload existing = cryptoSupport.decryptProfile(card, dek);
        CardProfilePayload updated = new CardProfilePayload(
                existing.readerCode(),
                req.fullName().trim(),
                req.dateOfBirth(),
                req.studentId().trim(),
                req.email().trim()
        );
        cryptoSupport.encryptProfile(card, updated, dek);

        if (req.removeAvatar()) {
            cryptoSupport.clearAvatar(card);
        } else if (req.avatarBase64() != null && !req.avatarBase64().isBlank()) {
            var avatar = cryptoSupport.decodeAndValidateAvatar(req.avatarBase64(), req.avatarContentType());
            cryptoSupport.encryptAvatar(card, avatar, dek);
        }

        SmartCard saved = smartCardRepository.save(card);
        jCardSimCardManager.writeEncryptedCardSummary(
                saved.getCardUid(),
                updated.readerCode() + "|" + updated.studentId() + "|" + updated.fullName()
        );
        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.USER_MOBILE,
                saved.getCardUid(),
                "PROFILE_UPDATE_USER",
                AuditResultStatus.SUCCESS,
                "Cardholder updated personal information and re-encrypted with AES",
                clientIp
        );

        return toVerifyResponse(saved, updated, cryptoSupport.decryptAvatarBase64(saved, dek));
    }

    @Transactional(noRollbackFor = ApiException.class)
    public CardStatusResponse changePin(String cardUid, ChangePinRequest req, String clientIp) {
        SmartCard card = findCardOrThrow(cardUid);
        SecretKey dek = authenticateCardPin(card, req.oldPin(), "PIN_CHANGE", clientIp);

        cryptoSupport.validatePinFormat(req.newPin());
        if (req.oldPin().equals(req.newPin())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SAME_PIN", "New PIN must differ from current PIN");
        }

        // Re-wrap DEK with AES key derived from the new PIN while preserving all encrypted data
        cryptoSupport.applyPinProtection(card, req.newPin(), dek);
        SmartCard saved = smartCardRepository.save(card);
        var apduResult = jCardSimCardManager.changePin(saved.getCardUid(), req.oldPin(), req.newPin());
        String swInfo = apduResult != null ? " (jCardSim APDU SW=" + apduResult.statusWordHex() + ")" : "";

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.USER_MOBILE,
                saved.getCardUid(),
                "PIN_CHANGE",
                AuditResultStatus.SUCCESS,
                "Cardholder changed PIN and re-wrapped AES data encryption key" + swInfo,
                clientIp
        );

        return new CardStatusResponse(
                saved.getCardUid(),
                saved.getStatus(),
                saved.getPinAttemptsRemaining(),
                saved.getMaxPinAttempts(),
                true,
                saved.getLockedAt()
        );
    }

    private SecretKey authenticateCardPin(SmartCard card, String pin, String contextAction, String clientIp) {
        if (card.isSoftDeleted()) {
            auditLogService.record(
                    card.getId(),
                    card.getCardUid(),
                    AuditActorType.USER_MOBILE,
                    card.getCardUid(),
                    contextAction,
                    AuditResultStatus.FAILED,
                    "Rejected request because card is closed/disabled by admin",
                    clientIp
            );
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "CARD_DISABLED",
                    "This card has been closed by the library administrator",
                    0
            );
        }

        if (card.getStatus() == CardStatus.LOCKED || card.getPinAttemptsRemaining() <= 0) {
            auditLogService.record(
                    card.getId(),
                    card.getCardUid(),
                    AuditActorType.USER_MOBILE,
                    card.getCardUid(),
                    contextAction,
                    AuditResultStatus.FAILED,
                    "Rejected request because card is locked",
                    clientIp
            );
            throw new ApiException(
                    HttpStatus.LOCKED,
                    "CARD_LOCKED",
                    "Card is locked due to exceeding failed PIN attempts. Contact library admin to unblock.",
                    0
            );
        }

        boolean pinMatches = pinHashService.verifyPin(pin, card.getPinSalt(), card.getPinHash());
        jCardSimCardManager.verifyPin(card.getCardUid(), pin);
        if (!pinMatches) {
            int remaining = Math.max(0, card.getPinAttemptsRemaining() - 1);
            card.setPinAttemptsRemaining(remaining);
            if (remaining == 0) {
                card.setStatus(CardStatus.LOCKED);
                card.setLockedAt(OffsetDateTime.now());
                smartCardRepository.save(card);
                auditLogService.record(
                        card.getId(),
                        card.getCardUid(),
                        AuditActorType.SYSTEM,
                        card.getCardUid(),
                        "CARD_AUTO_LOCKED",
                        AuditResultStatus.FAILED,
                        "Card automatically locked after reaching maximum failed PIN attempts",
                        clientIp
                );
                throw new ApiException(
                        HttpStatus.LOCKED,
                        "CARD_LOCKED",
                        "Maximum PIN attempts exceeded. Card has been automatically locked.",
                        0
                );
            }

            smartCardRepository.save(card);
            auditLogService.record(
                    card.getId(),
                    card.getCardUid(),
                    AuditActorType.USER_MOBILE,
                    card.getCardUid(),
                    "PIN_VERIFY_FAILED",
                    AuditResultStatus.FAILED,
                    "Incorrect PIN entered; remaining attempts: " + remaining,
                    clientIp
            );
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_PIN",
                    "Incorrect PIN. Remaining attempts: " + remaining,
                    remaining
            );
        }

        if (card.getPinAttemptsRemaining() != card.getMaxPinAttempts()) {
            card.setPinAttemptsRemaining(card.getMaxPinAttempts());
            smartCardRepository.save(card);
        }

        return cryptoSupport.unwrapDekWithPin(card, pin);
    }

    private SmartCard findCardOrThrow(String cardUid) {
        return smartCardRepository.findByCardUid(cardUid.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CARD_NOT_FOUND", "Card not found: " + cardUid));
    }

    private VerifyPinResponse toVerifyResponse(SmartCard card, CardProfilePayload profile, String avatarBase64) {
        return new VerifyPinResponse(
                card.getCardUid(),
                card.getStatus(),
                card.getPinAttemptsRemaining(),
                card.getMaxPinAttempts(),
                profile,
                avatarBase64,
                card.getAvatarContentType(),
                card.getUpdatedAt()
        );
    }
}
