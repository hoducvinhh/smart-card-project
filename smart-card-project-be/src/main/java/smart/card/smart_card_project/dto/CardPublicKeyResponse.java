package smart.card.smart_card_project.dto;

public record CardPublicKeyResponse(
        String cardUid,
        String algorithm,
        String publicKeyBase64,
        String fingerprint
) {
}
