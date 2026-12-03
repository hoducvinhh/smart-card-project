package smart.card.smart_card_project.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import smart.card.smart_card_project.dto.BorrowRecordResponse;
import smart.card.smart_card_project.dto.CardPublicKeyResponse;
import smart.card.smart_card_project.service.AdminCardService;
import smart.card.smart_card_project.service.LoanService;

import java.util.List;

@RestController
@RequestMapping("/api/v1/mobile/cards")
@RequiredArgsConstructor
public class MobileLoanController {

    private final LoanService loanService;
    private final AdminCardService adminCardService;

    @GetMapping("/{cardUid}/loans")
    public List<BorrowRecordResponse> getCardLoans(@PathVariable String cardUid) {
        return loanService.listLoansForCard(cardUid);
    }

    @GetMapping("/{cardUid}/public-key")
    public CardPublicKeyResponse getCardPublicKey(@PathVariable String cardUid) {
        return adminCardService.getCardPublicKey(cardUid);
    }
}
