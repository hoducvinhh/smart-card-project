package smart.card.smart_card_project.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import smart.card.smart_card_project.dto.BookRequest;
import smart.card.smart_card_project.dto.BookResponse;
import smart.card.smart_card_project.dto.PagedResponse;
import smart.card.smart_card_project.entity.AuditActorType;
import smart.card.smart_card_project.entity.AuditResultStatus;
import smart.card.smart_card_project.entity.Book;
import smart.card.smart_card_project.entity.BookStatus;
import smart.card.smart_card_project.entity.BorrowStatus;
import smart.card.smart_card_project.exception.ApiException;
import smart.card.smart_card_project.repository.BookRepository;
import smart.card.smart_card_project.repository.BorrowRecordRepository;

@Service
@RequiredArgsConstructor
public class BookService {

    private final BookRepository bookRepository;
    private final BorrowRecordRepository borrowRecordRepository;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public PagedResponse<BookResponse> listBooks(
            String keyword,
            String category,
            BookStatus status,
            Pageable pageable
    ) {
        Specification<Book> spec = Specification.where((root, query, cb) -> cb.conjunction());
        if (keyword != null && !keyword.isBlank()) {
            String kw = "%" + keyword.trim().toLowerCase() + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("bookCode")), kw),
                    cb.like(cb.lower(root.get("title")), kw),
                    cb.like(cb.lower(root.get("author")), kw)
            ));
        }
        if (category != null && !category.isBlank()) {
            String cat = category.trim().toLowerCase();
            spec = spec.and((root, query, cb) -> cb.equal(cb.lower(root.get("category")), cat));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }

        Page<BookResponse> page = bookRepository.findAll(spec, pageable).map(this::toResponse);
        return PagedResponse.from(page);
    }

    @Transactional(readOnly = true)
    public BookResponse getBook(String bookCode) {
        return toResponse(findBookOrThrow(bookCode));
    }

    @Transactional
    public BookResponse createBook(BookRequest req, String adminUsername, String clientIp) {
        String code = req.bookCode().trim();
        if (bookRepository.existsByBookCode(code)) {
            throw new ApiException(HttpStatus.CONFLICT, "BOOK_ALREADY_EXISTS", "Book code already exists: " + code);
        }

        BookStatus initialStatus = resolveStatus(req.status(), req.totalQuantity());
        Book book = Book.builder()
                .bookCode(code)
                .title(req.title().trim())
                .author(req.author().trim())
                .category(req.category().trim())
                .totalQuantity(req.totalQuantity())
                .availableQuantity(req.totalQuantity())
                .status(initialStatus)
                .build();

        Book saved = bookRepository.save(book);
        auditLogService.record(
                null,
                null,
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "BOOK_CREATE",
                AuditResultStatus.SUCCESS,
                "Created book " + saved.getBookCode() + " (" + saved.getTitle() + "), qty=" + saved.getTotalQuantity(),
                clientIp
        );
        return toResponse(saved);
    }

    @Transactional
    public BookResponse updateBook(String bookCode, BookRequest req, String adminUsername, String clientIp) {
        Book book = findBookOrThrow(bookCode);
        int borrowedCount = Math.max(0, book.getTotalQuantity() - book.getAvailableQuantity());
        if (req.totalQuantity() < borrowedCount) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_QUANTITY",
                    "Total quantity cannot be less than currently borrowed copies (" + borrowedCount + ")"
            );
        }

        int newAvailable = req.totalQuantity() - borrowedCount;
        book.setTitle(req.title().trim());
        book.setAuthor(req.author().trim());
        book.setCategory(req.category().trim());
        book.setTotalQuantity(req.totalQuantity());
        book.setAvailableQuantity(newAvailable);
        book.setStatus(resolveStatus(req.status(), newAvailable));

        Book saved = bookRepository.save(book);
        auditLogService.record(
                null,
                null,
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "BOOK_UPDATE",
                AuditResultStatus.SUCCESS,
                "Updated book " + saved.getBookCode() + ", total=" + saved.getTotalQuantity() + ", avail=" + saved.getAvailableQuantity(),
                clientIp
        );
        return toResponse(saved);
    }

    @Transactional
    public void deleteOrArchiveBook(String bookCode, String adminUsername, String clientIp) {
        Book book = findBookOrThrow(bookCode);
        if (borrowRecordRepository.existsByBookCodeAndStatus(book.getBookCode(), BorrowStatus.BORROWED)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BOOK_CURRENTLY_BORROWED",
                    "Cannot delete or archive book while copies are currently borrowed"
            );
        }
        book.setStatus(BookStatus.ARCHIVED);
        book.setAvailableQuantity(0);
        bookRepository.save(book);

        auditLogService.record(
                null,
                null,
                AuditActorType.ADMIN_WEB,
                adminUsername,
                "BOOK_ARCHIVE",
                AuditResultStatus.SUCCESS,
                "Archived book " + book.getBookCode(),
                clientIp
        );
    }

    private BookStatus resolveStatus(BookStatus requested, int availableQuantity) {
        if (requested == BookStatus.MAINTENANCE || requested == BookStatus.ARCHIVED) {
            return requested;
        }
        return availableQuantity > 0 ? BookStatus.AVAILABLE : BookStatus.OUT_OF_STOCK;
    }

    private Book findBookOrThrow(String bookCode) {
        return bookRepository.findByBookCode(bookCode.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "BOOK_NOT_FOUND", "Book not found: " + bookCode));
    }

    private BookResponse toResponse(Book b) {
        return new BookResponse(
                b.getId(),
                b.getBookCode(),
                b.getTitle(),
                b.getAuthor(),
                b.getCategory(),
                b.getTotalQuantity(),
                b.getAvailableQuantity(),
                b.getStatus(),
                b.getCreatedAt(),
                b.getUpdatedAt()
        );
    }
}
