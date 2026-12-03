package smart.card.smart_card_project.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import smart.card.smart_card_project.dto.BookRequest;
import smart.card.smart_card_project.dto.BookResponse;
import smart.card.smart_card_project.service.BookService;

@RestController
@RequestMapping("/api/v1/admin/books")
@RequiredArgsConstructor
public class AdminBookController {

    private final BookService bookService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookResponse createBook(
            @Valid @RequestBody BookRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return bookService.createBook(request, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @PutMapping("/{bookCode}")
    public BookResponse updateBook(
            @PathVariable String bookCode,
            @Valid @RequestBody BookRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return bookService.updateBook(bookCode, request, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @DeleteMapping("/{bookCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archiveBook(
            @PathVariable String bookCode,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        bookService.deleteOrArchiveBook(bookCode, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }
}
