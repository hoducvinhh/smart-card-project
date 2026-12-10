package smart.card.smart_card_project.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import smart.card.smart_card_project.config.AppProperties;
import smart.card.smart_card_project.crypto.RsaTransactionCryptoService;
import smart.card.smart_card_project.dto.BorrowRecordResponse;
import smart.card.smart_card_project.dto.LoanBorrowRequest;
import smart.card.smart_card_project.dto.LoanChallengeRequest;
import smart.card.smart_card_project.dto.LoanChallengeResponse;
import smart.card.smart_card_project.dto.LoanPinActionRequest;
import smart.card.smart_card_project.dto.LoanTransactionResponse;
import smart.card.smart_card_project.dto.PagedResponse;
import smart.card.smart_card_project.entity.AuditActorType;
import smart.card.smart_card_project.entity.AuditResultStatus;
import smart.card.smart_card_project.entity.Book;
import smart.card.smart_card_project.entity.BookStatus;
import smart.card.smart_card_project.entity.BorrowRecord;
import smart.card.smart_card_project.entity.BorrowStatus;
import smart.card.smart_card_project.entity.FineStatus;
import smart.card.smart_card_project.entity.LoanChallenge;
import smart.card.smart_card_project.entity.SmartCard;
import smart.card.smart_card_project.exception.ApiException;
import smart.card.smart_card_project.repository.BookRepository;
import smart.card.smart_card_project.repository.BorrowRecordRepository;
import smart.card.smart_card_project.repository.LoanChallengeRepository;
import smart.card.smart_card_project.repository.SmartCardRepository;
import smart.card.smart_card_project.smartcard.JCardSimCardManager;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LoanService {

    private static final Set<String> SUPPORTED_ACTIONS = Set.of("BORROW", "RETURN", "RENEW");
    private static final HexFormat HEX = HexFormat.of().withUpperCase();
    private final SecureRandom secureRandom = new SecureRandom();

    private final SmartCardRepository smartCardRepository;
    private final BookRepository bookRepository;
    private final BorrowRecordRepository borrowRecordRepository;
    private final LoanChallengeRepository challengeRepository;
    private final VirtualCardPinAuthenticator pinAuthenticator;
    private final JCardSimCardManager jCardSimCardManager;
    private final RsaTransactionCryptoService rsaCrypto;
    private final AuditLogService auditLogService;
    private final AppProperties appProperties;

    @Transactional
    public LoanChallengeResponse createChallenge(LoanChallengeRequest req) {
        String action = req.action().trim().toUpperCase();
        if (!SUPPORTED_ACTIONS.contains(action)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ACTION", "Unsupported loan action: " + action);
        }
        SmartCard card = findCardOrThrow(req.cardUid());
        ensureCardActive(card);
        ensureCardPublicKeyReady(card);

        LoanChallenge saved = issueChallenge(card, action, req.targetRef().trim());
        return new LoanChallengeResponse(
                saved.getId(),
                saved.getAction(),
                saved.getCardUid(),
                saved.getTargetRef(),
                saved.getNonce(),
                saved.getPayloadText(),
                saved.getExpiresAt(),
                rsaCrypto.publicKeyFingerprint(card.getCardPublicKey())
        );
    }

    @Transactional(noRollbackFor = ApiException.class)
    public LoanTransactionResponse borrowBook(LoanBorrowRequest req, String clientIp) {
        SmartCard card = findCardOrThrow(req.cardUid());
        String bookCode = req.bookCode().trim();

        // 1. Authenticate PIN on virtual JavaCard first (counts failed attempts & locks on 3 failures)
        var verifyPinApdu = pinAuthenticator.verifyPinOnVirtualCard(
                card,
                req.pin(),
                "LOAN_BORROW",
                AuditActorType.USER_MOBILE,
                card.getCardUid(),
                clientIp
        );
        ensurePinChanged(card);

        // 2. Validate card borrow eligibility & book availability
        if (borrowRecordRepository.countByCardUidAndFineStatus(card.getCardUid(), FineStatus.UNPAID) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNPAID_FINES_EXIST",
                    "Cardholder has unpaid overdue fines. Please settle fines before borrowing.");
        }
        long activeLoans = borrowRecordRepository.countByCardUidAndStatus(card.getCardUid(), BorrowStatus.BORROWED);
        int maxActive = appProperties.getLoan().getMaxActivePerCard();
        if (activeLoans >= maxActive) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BORROW_LIMIT_REACHED",
                    "Cardholder reached maximum active borrowed books (" + maxActive + ")");
        }

        Book book = bookRepository.findByBookCodeForUpdate(bookCode)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOOK_NOT_FOUND", "Book not found: " + bookCode));
        if (book.getStatus() != BookStatus.AVAILABLE || book.getAvailableQuantity() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BOOK_UNAVAILABLE",
                    "Book is not available for borrowing: " + bookCode);
        }

        // 3. Challenge + On-Card RSA-2048 Signature + Verification
        LoanChallenge challenge = resolveOrIssueChallenge(card, "BORROW", bookCode, req.challengeId());
        SignedTransactionContext sigCtx = signAndVerifyOnCard(card, challenge);

        // 4. Deduct inventory and persist BorrowRecord
        int newAvailable = book.getAvailableQuantity() - 1;
        book.setAvailableQuantity(newAvailable);
        if (newAvailable == 0) {
            book.setStatus(BookStatus.OUT_OF_STOCK);
        }
        bookRepository.save(book);

        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime dueDate = now.plusDays(appProperties.getLoan().getDefaultDays());

        BorrowRecord record = BorrowRecord.builder()
                .cardId(card.getId())
                .cardUid(card.getCardUid())
                .bookId(book.getId())
                .bookCode(book.getBookCode())
                .status(BorrowStatus.BORROWED)
                .borrowedAt(now)
                .dueDate(dueDate)
                .renewalCount(0)
                .maxRenewals(appProperties.getLoan().getMaxRenewals())
                .overdueDays(0)
                .fineAmount(BigDecimal.ZERO)
                .fineStatus(FineStatus.NONE)
                .borrowPayload(challenge.getPayloadText())
                .borrowSignatureB64(sigCtx.signApdu().signatureBase64())
                .signatureVerified(true)
                .build();

        BorrowRecord saved = borrowRecordRepository.save(record);

        auditLogService.record(
                card.getId(),
                card.getCardUid(),
                AuditActorType.USER_MOBILE,
                card.getCardUid(),
                "LOAN_BORROW",
                AuditResultStatus.SUCCESS,
                "Borrowed book " + book.getBookCode() + " with PIN + RSA-2048 signature (fp=" + sigCtx.fingerprint() + ")",
                clientIp
        );

        return new LoanTransactionResponse(
                toResponse(saved, book, now),
                RsaTransactionCryptoService.ALGORITHM_LABEL,
                sigCtx.fingerprint(),
                challenge.getPayloadText(),
                sigCtx.signApdu().signatureBase64(),
                true,
                verifyPinApdu,
                sigCtx.signApdu()
        );
    }

    @Transactional(noRollbackFor = ApiException.class)
    public LoanTransactionResponse returnBook(UUID loanId, LoanPinActionRequest req, String clientIp) {
        SmartCard card = findCardOrThrow(req.cardUid());
        BorrowRecord record = findLoanOrThrow(loanId);
        if (!record.getCardUid().equals(card.getCardUid())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "CARD_LOAN_MISMATCH", "Loan record does not belong to this card");
        }
        if (record.getStatus() != BorrowStatus.BORROWED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ALREADY_RETURNED", "Book has already been returned");
        }

        // 1. Verify PIN on virtual JavaCard
        var verifyPinApdu = pinAuthenticator.verifyPinOnVirtualCard(
                card,
                req.pin(),
                "LOAN_RETURN",
                AuditActorType.USER_MOBILE,
                card.getCardUid(),
                clientIp
        );
        ensurePinChanged(card);

        // 2. Challenge + On-Card RSA-2048 Signature + Verification
        LoanChallenge challenge = resolveOrIssueChallenge(card, "RETURN", record.getId().toString(), req.challengeId());
        SignedTransactionContext sigCtx = signAndVerifyOnCard(card, challenge);

        // 3. Restore inventory & calculate overdue fine
        Book book = bookRepository.findByBookCodeForUpdate(record.getBookCode())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOOK_NOT_FOUND", "Book not found: " + record.getBookCode()));
        book.setAvailableQuantity(book.getAvailableQuantity() + 1);
        if (book.getStatus() == BookStatus.OUT_OF_STOCK && book.getAvailableQuantity() > 0) {
            book.setStatus(BookStatus.AVAILABLE);
        }
        bookRepository.save(book);

        OffsetDateTime now = OffsetDateTime.now();
        int overdueDays = calculateOverdueDays(record.getDueDate(), now);
        BigDecimal fineAmount = overdueDays > 0
                ? BigDecimal.valueOf(overdueDays).multiply(BigDecimal.valueOf(appProperties.getLoan().getFinePerDay()))
                : BigDecimal.ZERO;

        record.setReturnedAt(now);
        record.setOverdueDays(overdueDays);
        record.setFineAmount(fineAmount);
        record.setFineStatus(overdueDays > 0 ? FineStatus.UNPAID : FineStatus.NONE);
        record.setStatus(overdueDays > 0 ? BorrowStatus.OVERDUE_RETURNED : BorrowStatus.RETURNED);
        record.setReturnPayload(challenge.getPayloadText());
        record.setReturnSignatureB64(sigCtx.signApdu().signatureBase64());
        record.setSignatureVerified(true);

        BorrowRecord saved = borrowRecordRepository.save(record);

        auditLogService.record(
                card.getId(),
                card.getCardUid(),
                AuditActorType.USER_MOBILE,
                card.getCardUid(),
                "LOAN_RETURN",
                AuditResultStatus.SUCCESS,
                "Returned book " + book.getBookCode() + " (overdueDays=" + overdueDays + ", fine=" + fineAmount + ") with RSA-2048 signature",
                clientIp
        );

        return new LoanTransactionResponse(
                toResponse(saved, book, now),
                RsaTransactionCryptoService.ALGORITHM_LABEL,
                sigCtx.fingerprint(),
                challenge.getPayloadText(),
                sigCtx.signApdu().signatureBase64(),
                true,
                verifyPinApdu,
                sigCtx.signApdu()
        );
    }

    @Transactional(noRollbackFor = ApiException.class)
    public LoanTransactionResponse renewLoan(UUID loanId, LoanPinActionRequest req, String clientIp) {
        SmartCard card = findCardOrThrow(req.cardUid());
        BorrowRecord record = findLoanOrThrow(loanId);
        if (!record.getCardUid().equals(card.getCardUid())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "CARD_LOAN_MISMATCH", "Loan record does not belong to this card");
        }
        if (record.getStatus() != BorrowStatus.BORROWED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LOAN_NOT_ACTIVE", "Only active borrowed books can be renewed");
        }

        // 1. Verify PIN on virtual JavaCard
        var verifyPinApdu = pinAuthenticator.verifyPinOnVirtualCard(
                card,
                req.pin(),
                "LOAN_RENEW",
                AuditActorType.USER_MOBILE,
                card.getCardUid(),
                clientIp
        );
        ensurePinChanged(card);

        OffsetDateTime now = OffsetDateTime.now();
        if (now.isAfter(record.getDueDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LOAN_ALREADY_OVERDUE",
                    "Overdue loans cannot be renewed. Please return the book and settle overdue fines.");
        }
        if (record.getRenewalCount() >= record.getMaxRenewals()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RENEWAL_LIMIT_REACHED",
                    "Maximum renewal limit (" + record.getMaxRenewals() + ") reached for this loan");
        }

        // 2. Challenge + On-Card RSA-2048 Signature + Verification
        LoanChallenge challenge = resolveOrIssueChallenge(card, "RENEW", record.getId().toString(), req.challengeId());
        SignedTransactionContext sigCtx = signAndVerifyOnCard(card, challenge);

        record.setRenewalCount(record.getRenewalCount() + 1);
        record.setDueDate(record.getDueDate().plusDays(appProperties.getLoan().getExtendDays()));
        BorrowRecord saved = borrowRecordRepository.save(record);
        Book book = bookRepository.findByBookCode(saved.getBookCode()).orElse(null);

        auditLogService.record(
                card.getId(),
                card.getCardUid(),
                AuditActorType.USER_MOBILE,
                card.getCardUid(),
                "LOAN_RENEW",
                AuditResultStatus.SUCCESS,
                "Renewed loan " + saved.getId() + " (book " + saved.getBookCode() + ") by " + appProperties.getLoan().getExtendDays() + " days with RSA-2048 signature",
                clientIp
        );

        return new LoanTransactionResponse(
                toResponse(saved, book, now),
                RsaTransactionCryptoService.ALGORITHM_LABEL,
                sigCtx.fingerprint(),
                challenge.getPayloadText(),
                sigCtx.signApdu().signatureBase64(),
                true,
                verifyPinApdu,
                sigCtx.signApdu()
        );
    }

    @Transactional
    public BorrowRecordResponse markFinePaid(UUID loanId, String adminUsername, String clientIp) {
        BorrowRecord record = findLoanOrThrow(loanId);
        if (record.getFineStatus() != FineStatus.UNPAID) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_UNPAID_FINE", "Loan does not have an unpaid fine");
        }
        record.setFineStatus(FineStatus.PAID);
        BorrowRecord saved = borrowRecordRepository.save(record);
        Book book = bookRepository.findByBookCode(saved.getBookCode()).orElse(null);

        auditLogService.record(
                saved.getCardId(),
                saved.getCardUid(),
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "LOAN_FINE_PAID",
                AuditResultStatus.SUCCESS,
                "Marked overdue fine (" + saved.getFineAmount() + ") as PAID for loan " + saved.getId(),
                clientIp
        );
        return toResponse(saved, book, OffsetDateTime.now());
    }

    @Transactional(readOnly = true)
    public List<BorrowRecordResponse> listLoansForCard(String cardUid) {
        findCardOrThrow(cardUid);
        List<BorrowRecord> list = borrowRecordRepository.findByCardUidOrderByBorrowedAtDesc(cardUid.trim());
        Map<String, Book> booksByCode = loadBooksMap(list);
        OffsetDateTime now = OffsetDateTime.now();
        return list.stream().map(r -> toResponse(r, booksByCode.get(r.getBookCode()), now)).toList();
    }

    @Transactional(readOnly = true)
    public PagedResponse<BorrowRecordResponse> searchLoansForAdmin(
            String cardUid,
            String bookCode,
            BorrowStatus status,
            FineStatus fineStatus,
            Pageable pageable
    ) {
        Specification<BorrowRecord> spec = Specification.where((root, query, cb) -> cb.conjunction());
        if (cardUid != null && !cardUid.isBlank()) {
            String kw = "%" + cardUid.trim().toLowerCase() + "%";
            spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("cardUid")), kw));
        }
        if (bookCode != null && !bookCode.isBlank()) {
            String kw = "%" + bookCode.trim().toLowerCase() + "%";
            spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("bookCode")), kw));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (fineStatus != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("fineStatus"), fineStatus));
        }

        Page<BorrowRecord> page = borrowRecordRepository.findAll(spec, pageable);
        Map<String, Book> booksByCode = loadBooksMap(page.getContent());
        OffsetDateTime now = OffsetDateTime.now();
        return PagedResponse.from(page.map(r -> toResponse(r, booksByCode.get(r.getBookCode()), now)));
    }

    private LoanChallenge resolveOrIssueChallenge(SmartCard card, String action, String targetRef, UUID challengeId) {
        ensureCardPublicKeyReady(card);
        if (challengeId == null) {
            LoanChallenge issued = issueChallenge(card, action, targetRef);
            issued.setUsed(true);
            return challengeRepository.save(issued);
        }

        LoanChallenge existing = challengeRepository.findById(challengeId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "CHALLENGE_NOT_FOUND", "Invalid loan challenge"));
        if (existing.isUsed()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CHALLENGE_ALREADY_USED", "Challenge nonce was already consumed");
        }
        if (OffsetDateTime.now().isAfter(existing.getExpiresAt())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CHALLENGE_EXPIRED", "Loan challenge expired");
        }
        if (!existing.getCardUid().equals(card.getCardUid())
                || !existing.getAction().equals(action)
                || !existing.getTargetRef().equals(targetRef)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CHALLENGE_MISMATCH", "Challenge does not match card/action/target");
        }
        existing.setUsed(true);
        return challengeRepository.save(existing);
    }

    private LoanChallenge issueChallenge(SmartCard card, String action, String targetRef) {
        byte[] nonceBytes = new byte[16];
        secureRandom.nextBytes(nonceBytes);
        String nonce = HEX.formatHex(nonceBytes);
        OffsetDateTime now = OffsetDateTime.now();
        String payload = rsaCrypto.buildCanonicalPayload(action, card.getCardUid(), targetRef, nonce, now.toString());

        LoanChallenge challenge = LoanChallenge.builder()
                .cardUid(card.getCardUid())
                .action(action)
                .targetRef(targetRef)
                .nonce(nonce)
                .payloadText(payload)
                .expiresAt(now.plusSeconds(appProperties.getLoan().getChallengeTtlSeconds()))
                .used(false)
                .build();
        return challengeRepository.save(challenge);
    }

    private SignedTransactionContext signAndVerifyOnCard(SmartCard card, LoanChallenge challenge) {
        jCardSimCardManager.ensureCardLoaded(card.getCardUid(), card.getVirtualCardEeprom(), card.getMaxPinAttempts());
        var signApdu = jCardSimCardManager.signTransaction(card.getCardUid(), challenge.getPayloadText());
        if (signApdu == null || !signApdu.success() || signApdu.signatureBase64() == null) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "VIRTUAL_CARD_SIGN_FAILED",
                    "Virtual card failed to sign transaction; SW=" + (signApdu != null ? signApdu.statusWordHex() : "NULL"));
        }

        boolean verified = rsaCrypto.verifySignature(
                card.getCardPublicKey(),
                challenge.getPayloadText(),
                signApdu.signatureBase64()
        );
        if (!verified) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "RSA_SIGNATURE_INVALID",
                    "RSA-2048 signature verification failed for transaction payload");
        }

        String fingerprint = rsaCrypto.publicKeyFingerprint(card.getCardPublicKey());
        return new SignedTransactionContext(signApdu, fingerprint);
    }

    private void ensureCardPublicKeyReady(SmartCard card) {
        if (card.getCardPublicKey() != null && card.getCardPublicKey().length > 0) {
            return;
        }
        boolean loaded = jCardSimCardManager.ensureCardLoaded(
                card.getCardUid(),
                card.getVirtualCardEeprom(),
                card.getMaxPinAttempts()
        );
        if (loaded) {
            card.setCardPublicKey(jCardSimCardManager.getCardPublicKeyEncoded(card.getCardUid()));
            card.setPublicKeyAlgorithm(RsaTransactionCryptoService.ALGORITHM_LABEL);
            smartCardRepository.save(card);
        }
        if (card.getCardPublicKey() == null || card.getCardPublicKey().length == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CARD_MISSING_RSA_KEY",
                    "Card does not have an RSA-2048 public key. Reset PIN or reissue card.");
        }
    }

    private void ensureCardActive(SmartCard card) {
        if (card.isSoftDeleted()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "CARD_DISABLED", "Card is closed/disabled");
        }
        if (card.getStatus() != smart.card.smart_card_project.entity.CardStatus.ACTIVE || card.getPinAttemptsRemaining() <= 0) {
            throw new ApiException(HttpStatus.LOCKED, "CARD_LOCKED", "Card is locked");
        }
    }

    private int calculateOverdueDays(OffsetDateTime dueDate, OffsetDateTime comparisonTime) {
        if (!comparisonTime.isAfter(dueDate)) {
            return 0;
        }
        long secondsLate = Duration.between(dueDate, comparisonTime).getSeconds();
        return secondsLate > 0 ? (int) ((secondsLate + 86399) / 86400) : 0;
    }

    private Map<String, Book> loadBooksMap(List<BorrowRecord> records) {
        if (records.isEmpty()) {
            return Map.of();
        }
        return bookRepository.findAll().stream()
                .collect(Collectors.toMap(Book::getBookCode, Function.identity(), (a, b) -> a));
    }

    private BorrowRecordResponse toResponse(BorrowRecord r, Book book, OffsetDateTime now) {
        int overdueDays = r.getStatus() == BorrowStatus.BORROWED
                ? calculateOverdueDays(r.getDueDate(), now)
                : r.getOverdueDays();
        BigDecimal fineAmount = r.getStatus() == BorrowStatus.BORROWED
                ? BigDecimal.valueOf(overdueDays).multiply(BigDecimal.valueOf(appProperties.getLoan().getFinePerDay()))
                : r.getFineAmount();
        FineStatus fineStatus = r.getStatus() == BorrowStatus.BORROWED
                ? (overdueDays > 0 ? FineStatus.UNPAID : FineStatus.NONE)
                : r.getFineStatus();

        return new BorrowRecordResponse(
                r.getId(),
                r.getCardUid(),
                r.getBookCode(),
                book != null ? book.getTitle() : r.getBookCode(),
                book != null ? book.getAuthor() : "-",
                r.getStatus(),
                r.getBorrowedAt(),
                r.getDueDate(),
                r.getReturnedAt(),
                r.getRenewalCount(),
                r.getMaxRenewals(),
                overdueDays,
                fineAmount,
                fineStatus,
                r.getBorrowPayload(),
                r.getBorrowSignatureB64(),
                r.getReturnPayload(),
                r.getReturnSignatureB64(),
                r.isSignatureVerified()
        );
    }

    private void ensurePinChanged(SmartCard card) {
        if (card.isMustChangePin()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PIN_CHANGE_REQUIRED",
                    "Please change your default PIN before performing loan transactions.");
        }
    }

    private SmartCard findCardOrThrow(String cardUid) {
        return smartCardRepository.findByCardUid(cardUid.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CARD_NOT_FOUND", "Card not found: " + cardUid));
    }

    private BorrowRecord findLoanOrThrow(UUID loanId) {
        return borrowRecordRepository.findById(loanId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "LOAN_NOT_FOUND", "Borrow record not found: " + loanId));
    }

    private record SignedTransactionContext(
            JCardSimCardManager.SignatureApduResult signApdu,
            String fingerprint
    ) {
    }
}
