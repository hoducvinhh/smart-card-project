package smart.card.smart_card_project.dto;

public record AdminLoginResponse(
        String accessToken,
        String tokenType,
        long expiresInMs,
        String username,
        String fullName,
        String role
) {
}
