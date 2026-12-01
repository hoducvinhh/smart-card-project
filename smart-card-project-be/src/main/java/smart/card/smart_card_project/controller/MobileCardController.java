package smart.card.smart_card_project.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import smart.card.smart_card_project.dto.CardStatusResponse;
import smart.card.smart_card_project.dto.ChangePinRequest;
import smart.card.smart_card_project.dto.UpdateProfileByUserRequest;
import smart.card.smart_card_project.dto.VerifyPinRequest;
import smart.card.smart_card_project.dto.VerifyPinResponse;
import smart.card.smart_card_project.service.MobileCardService;

@RestController
@RequestMapping("/api/v1/mobile/cards")
@RequiredArgsConstructor
public class MobileCardController {

    private final MobileCardService mobileCardService;

    @GetMapping("/{cardUid}/status")
    public CardStatusResponse getCardStatus(@PathVariable String cardUid) {
        return mobileCardService.getCardStatus(cardUid);
    }

    @PostMapping("/{cardUid}/verify-pin")
    public VerifyPinResponse verifyPin(
            @PathVariable String cardUid,
            @Valid @RequestBody VerifyPinRequest request,
            HttpServletRequest httpRequest
    ) {
        return mobileCardService.verifyPinAndDecrypt(cardUid, request.pin(), RequestIpResolver.resolve(httpRequest));
    }

    @PutMapping("/{cardUid}/profile")
    public VerifyPinResponse updateProfile(
            @PathVariable String cardUid,
            @Valid @RequestBody UpdateProfileByUserRequest request,
            HttpServletRequest httpRequest
    ) {
        return mobileCardService.updateProfile(cardUid, request, RequestIpResolver.resolve(httpRequest));
    }

    @PutMapping("/{cardUid}/change-pin")
    public CardStatusResponse changePin(
            @PathVariable String cardUid,
            @Valid @RequestBody ChangePinRequest request,
            HttpServletRequest httpRequest
    ) {
        return mobileCardService.changePin(cardUid, request, RequestIpResolver.resolve(httpRequest));
    }
}
