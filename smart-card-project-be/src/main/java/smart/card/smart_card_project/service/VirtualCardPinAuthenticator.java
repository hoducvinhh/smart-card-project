package smart.card.smart_card_project.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import smart.card.smart_card_project.crypto.PinHashService;
import smart.card.smart_card_project.entity.AuditActorType;
import smart.card.smart_card_project.entity.AuditResultStatus;
import smart.card.smart_card_project.entity.CardStatus;
import smart.card.smart_card_project.entity.SmartCard;
import smart.card.smart_card_project.exception.ApiException;
import smart.card.smart_card_project.repository.SmartCardRepository;
import smart.card.smart_card_project.smartcard.JCardSimCardManager;
import smart.card.smart_card_project.smartcard.LibraryCardApplet;

import java.time.OffsetDateTime;

/**
 * Shared virtual-card PIN verification helper used by both MobileCardService and LoanService
 * so PIN retry counting, auto-locking, EEPROM persistence, and audit logging stay consistent.
 */
@Component
@RequiredArgsConstructor
public class VirtualCardPinAuthenticator {

    private final SmartCardRepository smartCardRepository;
    private final PinHashService pinHashService;
    private final AuditLogService auditLogService;
    private final JCardSimCardManager jCardSimCardManager;

    public JCardSimCardManager.ApduExchangeResult verifyPinOnVirtualCard(
            SmartCard card,
            String pin,
            String contextAction,
            AuditActorType actorType,
            String actorId,
            String clientIp
    ) {
        if (card.isSoftDeleted()) {
            auditLogService.record(
                    card.getId(),
                    card.getCardUid(),
                    actorType,
                    actorId,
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
                    actorType,
                    actorId,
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

        boolean loaded = jCardSimCardManager.ensureCardLoaded(
                card.getCardUid(),
                card.getVirtualCardEeprom(),
                card.getMaxPinAttempts()
        );

        JCardSimCardManager.ApduExchangeResult verifyRes = null;
        boolean pinMatches;
        int remainingFromCard = -1;

        if (loaded) {
            verifyRes = jCardSimCardManager.verifyPin(card.getCardUid(), pin);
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
                    actorType,
                    actorId,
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
        return verifyRes;
    }
}
