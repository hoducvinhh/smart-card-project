package smart.card.smart_card_project.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import smart.card.smart_card_project.dto.LoanBorrowRequest;
import smart.card.smart_card_project.dto.LoanChallengeRequest;
import smart.card.smart_card_project.dto.LoanChallengeResponse;
import smart.card.smart_card_project.dto.LoanPinActionRequest;
import smart.card.smart_card_project.dto.LoanTransactionResponse;
import smart.card.smart_card_project.service.LoanService;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/loans")
@RequiredArgsConstructor
public class LoanController {

    private final LoanService loanService;

    @PostMapping("/challenge")
    public LoanChallengeResponse createChallenge(@Valid @RequestBody LoanChallengeRequest request) {
        return loanService.createChallenge(request);
    }

    @PostMapping("/borrow")
    @ResponseStatus(HttpStatus.CREATED)
    public LoanTransactionResponse borrowBook(
            @Valid @RequestBody LoanBorrowRequest request,
            HttpServletRequest httpRequest
    ) {
        return loanService.borrowBook(request, RequestIpResolver.resolve(httpRequest));
    }

    @PostMapping("/{loanId}/return")
    public LoanTransactionResponse returnBook(
            @PathVariable UUID loanId,
            @Valid @RequestBody LoanPinActionRequest request,
            HttpServletRequest httpRequest
    ) {
        return loanService.returnBook(loanId, request, RequestIpResolver.resolve(httpRequest));
    }

    @PostMapping("/{loanId}/renew")
    public LoanTransactionResponse renewLoan(
            @PathVariable UUID loanId,
            @Valid @RequestBody LoanPinActionRequest request,
            HttpServletRequest httpRequest
    ) {
        return loanService.renewLoan(loanId, request, RequestIpResolver.resolve(httpRequest));
    }
}
