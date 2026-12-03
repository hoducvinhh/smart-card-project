package smart.card.smart_card_project.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import smart.card.smart_card_project.dto.BookResponse;
import smart.card.smart_card_project.dto.PagedResponse;
import smart.card.smart_card_project.entity.BookStatus;
import smart.card.smart_card_project.service.BookService;

@RestController
@RequestMapping("/api/v1/books")
@RequiredArgsConstructor
public class PublicBookController {

    private final BookService bookService;

    @GetMapping
    public PagedResponse<BookResponse> listBooks(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) BookStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        var pageable = PageRequest.of(Math.max(page, 0), safeSize, Sort.by(Sort.Direction.ASC, "bookCode"));
        return bookService.listBooks(keyword, category, status, pageable);
    }

    @GetMapping("/{bookCode}")
    public BookResponse getBook(@PathVariable String bookCode) {
        return bookService.getBook(bookCode);
    }
}
