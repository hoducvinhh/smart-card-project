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
import smart.card.smart_card_project.smartcard.LibraryCardApplet;
import tools.jackson.databind.ObjectMapper;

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
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public CardStatusResponse getCardStatus(String cardUid) {
        SmartCard card = findCardOrThrow(cardUid);
        return new CardStatusResponse(
                card.getCardUid(),
                card.getStatus(),
                card.getPinAttemptsRemaining(),
                card.getMaxPinAttempts(),
                card.getStatus() == CardStatus.ACTIVE && !card.isSoftDeleted(),
                card.getLockedAt(),
                card.isMustChangePin()
        );
    }

    @Transactional(noRollbackFor = ApiException.class)
    public VerifyPinResponse verifyPinAndDecrypt(String cardUid, String pin, String clientIp) {

        SmartCard card = findCardOrThrow(cardUid);
        
        SecretKey dek = authenticateCardPin(card, pin, "PIN_VERIFY", clientIp);

        if ((card.getCardPublicKey() == null || card.getCardPublicKey().length == 0)
                && card.getVirtualCardEeprom() != null) {
            card.setCardPublicKey(jCardSimCardManager.getCardPublicKeyEncoded(card.getCardUid()));
            smartCardRepository.save(card);
        }

        CardProfilePayload profile = readOrSyncProfileFromVirtualCard(card, dek);
        String avatarBase64 = cryptoSupport.decryptAvatarBase64(card, dek);

        auditLogService.record(
                card.getId(),
                card.getCardUid(),
                AuditActorType.USER_MOBILE,
                card.getCardUid(),
                "PIN_VERIFY_SUCCESS",
                AuditResultStatus.SUCCESS,
                "Cardholder verified PIN on jCardSim applet and decrypted EEPROM profile",
                clientIp
        );

        return toVerifyResponse(card, profile, avatarBase64);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public VerifyPinResponse updateProfile(String cardUid, UpdateProfileByUserRequest req, String clientIp) {
        SmartCard card = findCardOrThrow(cardUid);
        SecretKey dek = authenticateCardPin(card, req.pin(), "PROFILE_UPDATE_USER", clientIp);
        if (card.isMustChangePin()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PIN_CHANGE_REQUIRED",
                    "Please change your default PIN before updating personal information.");
        }

        CardProfilePayload existing = readOrSyncProfileFromVirtualCard(card, dek);
        CardProfilePayload updated = new CardProfilePayload(
                existing.readerCode(),
                req.fullName().trim(),
                req.dateOfBirth(),
                req.studentId().trim(),
                req.email().trim()
        );

        // Write updated profile onto jCardSim virtual card EEPROM first (AES-128 encrypted on card)
        if (jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts())) {
            jCardSimCardManager.verifyPin(card.getCardUid(), req.pin());
            var writeRes = jCardSimCardManager.writeEncryptedCardSummary(
                    card.getCardUid(),
                    objectMapper.writeValueAsString(updated)
            );
            if (writeRes == null || writeRes.statusWord() != 0x9000) {
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "VIRTUAL_CARD_WRITE_FAILED",
                        "Failed to write profile onto virtual card EEPROM");
            }
            card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(card.getCardUid()));
            card.setEepromSyncPending(false);
        }

        cryptoSupport.encryptProfile(card, updated, dek);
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
                AuditActorType.USER_MOBILE,
                saved.getCardUid(),
                "PROFILE_UPDATE_USER",
                AuditResultStatus.SUCCESS,
                "Cardholder updated personal information on jCardSim EEPROM and server AES storage",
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

        // Execute CHANGE_PIN on jCardSim applet (re-encrypts EEPROM with new PIN's SHA-256 AES key)
        String swInfo = "";
        if (jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts())) {
            var apduResult = jCardSimCardManager.changePin(card.getCardUid(), req.oldPin(), req.newPin());
            if (apduResult == null || apduResult.statusWord() != 0x9000) {
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "VIRTUAL_CARD_PIN_CHANGE_FAILED",
                        "Virtual card rejected CHANGE_PIN with SW=" + (apduResult != null ? apduResult.statusWordHex() : "NULL"));
            }
            card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(card.getCardUid()));
            swInfo = " (jCardSim APDU SW=" + apduResult.statusWordHex() + ")";
        }

        cryptoSupport.applyPinProtection(card, req.newPin(), dek);
        card.setMustChangePin(false);
        SmartCard saved = smartCardRepository.save(card);

        auditLogService.record(
                saved.getId(),
                saved.getCardUid(),
                AuditActorType.USER_MOBILE,
                saved.getCardUid(),
                "PIN_CHANGE",
                AuditResultStatus.SUCCESS,
                "Cardholder changed PIN and re-encrypted virtual card EEPROM" + swInfo,
                clientIp
        );

        return new CardStatusResponse(
                saved.getCardUid(),
                saved.getStatus(),
                saved.getPinAttemptsRemaining(),
                saved.getMaxPinAttempts(),
                true,
                saved.getLockedAt(),
                saved.isMustChangePin()
        );
    }

    private CardProfilePayload readOrSyncProfileFromVirtualCard(SmartCard card, SecretKey dek) {
        if (!jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts())) {
            return cryptoSupport.decryptProfile(card, dek);
        }
        if (card.isEepromSyncPending()) {
            CardProfilePayload dbProfile = cryptoSupport.decryptProfile(card, dek);
            jCardSimCardManager.writeEncryptedCardSummary(card.getCardUid(), objectMapper.writeValueAsString(dbProfile));
            card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(card.getCardUid()));
            card.setEepromSyncPending(false);
            smartCardRepository.save(card);
            return dbProfile;
        }
        var readRes = jCardSimCardManager.readEncryptedCardSummary(card.getCardUid());
        if (readRes != null && readRes.statusWord() == 0x9000 && readRes.responseData() != null && !readRes.responseData().isBlank()) {
            try {
                return objectMapper.readValue(readRes.responseData(), CardProfilePayload.class);
            } catch (Exception ignored) {
                // Fallback if legacy non-JSON summary was stored
            }
        }
        return cryptoSupport.decryptProfile(card, dek);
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

        // Authenticate directly on jCardSim virtual card when available; keep DB state synchronized
        boolean loaded = jCardSimCardManager.ensureCardLoaded(
                card.getCardUid(),
                card.getVirtualCardEeprom(),
                card.getMaxPinAttempts()
        );
        boolean pinMatches;
        int remainingFromCard = -1;
        if (loaded) {
            var verifyRes = jCardSimCardManager.verifyPin(card.getCardUid(), pin);
            card.setVirtualCardEeprom(jCardSimCardManager.exportEepromState(card.getCardUid()));
            if (verifyRes != null && verifyRes.statusWord() == (LibraryCardApplet.SW_CARD_DISABLED & 0xFFFF)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "CARD_DISABLED",
                        "Virtual card reports card is closed/disabled", 0);
            }
            pinMatches = verifyRes != null && verifyRes.statusWord() == 0x9000;
            remainingFromCard = verifyRes != null ? verifyRes.triesRemaining() : -1;
        } else {
            pinMatches = pinHashService.verifyPin(pin, card.getPinSalt(), card.getPinHash());
        }

        if (!pinMatches) {
            int remaining = remainingFromCard >= 0
                    ? remainingFromCard
                    : Math.max(0, card.getPinAttemptsRemaining() - 1);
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
                        "Card automatically locked on jCardSim virtual card after exceeding failed PIN attempts",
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
                    "Incorrect PIN entered on jCardSim applet; remaining attempts: " + remaining,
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
        }
        smartCardRepository.save(card);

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
                card.getUpdatedAt(),
                card.isMustChangePin()
        );
    }
}
