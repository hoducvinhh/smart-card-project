package smart.card.smart_card_project.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import smart.card.smart_card_project.dto.AdminCardDetailResponse;
import smart.card.smart_card_project.dto.AdminCardSummaryResponse;
import smart.card.smart_card_project.dto.AdminStatsResponse;
import smart.card.smart_card_project.dto.CardPublicKeyResponse;
import smart.card.smart_card_project.dto.CreateCardRequest;
import smart.card.smart_card_project.dto.PagedResponse;
import smart.card.smart_card_project.dto.ResetPinRequest;
import smart.card.smart_card_project.dto.UpdateCardByAdminRequest;
import smart.card.smart_card_project.entity.CardStatus;
import smart.card.smart_card_project.service.AdminCardService;
import smart.card.smart_card_project.smartcard.JCardSimCardManager;

@RestController
@RequestMapping("/api/v1/admin/cards")
@RequiredArgsConstructor
public class AdminCardController {

    private final AdminCardService adminCardService;

    @GetMapping("/stats")
    public AdminStatsResponse getStats() {
        return adminCardService.getStats();
    }

    @GetMapping
    public PagedResponse<AdminCardSummaryResponse> listCards(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) CardStatus status,
            @RequestParam(defaultValue = "false") boolean includeDeleted,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        var pageable = PageRequest.of(Math.max(page, 0), safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        return adminCardService.listCards(keyword, status, includeDeleted, pageable);
    }

    @GetMapping("/next-uid")
    public java.util.Map<String, String> getNextCardUid() {
        return java.util.Map.of("cardUid", adminCardService.previewNextCardUid());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminCardDetailResponse createCard(
            @Valid @RequestBody CreateCardRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return adminCardService.createCard(request, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @GetMapping("/{cardUid}")
    public AdminCardDetailResponse getCardDetail(
            @PathVariable String cardUid,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return adminCardService.getCardDetail(cardUid, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @PutMapping("/{cardUid}")
    public AdminCardDetailResponse updateCard(
            @PathVariable String cardUid,
            @Valid @RequestBody UpdateCardByAdminRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return adminCardService.updateCard(cardUid, request, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @DeleteMapping("/{cardUid}")
    public AdminCardSummaryResponse softDeleteCard(
            @PathVariable String cardUid,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return adminCardService.softDeleteCard(cardUid, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @PostMapping("/{cardUid}/restore")
    public AdminCardSummaryResponse restoreCard(
            @PathVariable String cardUid,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return adminCardService.restoreCard(cardUid, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @PostMapping("/{cardUid}/lock")
    public AdminCardSummaryResponse lockCard(
            @PathVariable String cardUid,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return adminCardService.lockCard(cardUid, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @PostMapping("/{cardUid}/unblock")
    public AdminCardSummaryResponse unblockCard(
            @PathVariable String cardUid,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return adminCardService.unblockCard(cardUid, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @PostMapping("/{cardUid}/reset-pin")
    public AdminCardSummaryResponse resetPin(
            @PathVariable String cardUid,
            @Valid @RequestBody ResetPinRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return adminCardService.resetPin(cardUid, request, authentication.getName(), RequestIpResolver.resolve(httpRequest));
    }

    @GetMapping("/{cardUid}/simulator")
    public JCardSimCardManager.ApduExchangeResult getSimulatorStatus(@PathVariable String cardUid) {
        return adminCardService.getSimulatorStatus(cardUid);
    }

    @GetMapping("/{cardUid}/public-key")
    public CardPublicKeyResponse getCardPublicKey(@PathVariable String cardUid) {
        return adminCardService.getCardPublicKey(cardUid);
    }
}
