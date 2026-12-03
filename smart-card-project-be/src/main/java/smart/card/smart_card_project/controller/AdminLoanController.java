package smart.card.smart_card_project.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import smart.card.smart_card_project.dto.BorrowRecordResponse;
import smart.card.smart_card_project.dto.PagedResponse;
import smart.card.smart_card_project.entity.BorrowStatus;
import smart.card.smart_card_project.entity.FineStatus;
import smart.card.smart_card_project.service.LoanService;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/loans")
@RequiredArgsConstructor
public class AdminLoanController {

    private final LoanService loanService;

    @GetMapping
    public PagedResponse<BorrowRecordResponse> listLoans(
            @RequestParam(required = false) String cardUid,
            @RequestParam(required = false) String bookCode,
            @RequestParam(required = false) BorrowStatus status,
            @RequestParam(required = false) FineStatus fineStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        var pageable = PageRequest.of(Math.max(page, 0), safeSize, Sort.by(Sort.Direction.DESC, "borrowedAt"));
        return loanService.searchLoansForAdmin(cardUid, bookCode, status, fineStatus, pageable);
    }

    @PostMapping("/{loanId}/pay-fine")
    public BorrowRecordResponse markFinePaid(
            @PathVariable UUID loanId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return loanService.markFinePaid(loanId, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }
}
