package smart.card.smart_card_project.config;

import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.Base64;
import java.util.List;

@Getter
@Setter
@Component
@Validated
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private Crypto crypto = new Crypto();
    private Bootstrap bootstrap = new Bootstrap();
    private Card card = new Card();
    private Loan loan = new Loan();
    private Cors cors = new Cors();

    @PostConstruct
    void validateKeys() {
        byte[] jwtBytes = decodeBase64Key("app.jwt.secret", jwt.getSecret());
        if (jwtBytes.length < 32) {
            throw new IllegalStateException("APP_JWT_SECRET must decode to at least 32 bytes (256-bit)");
        }
        byte[] masterBytes = decodeBase64Key("app.crypto.admin-master-key", crypto.getAdminMasterKey());
        if (masterBytes.length != 32) {
            throw new IllegalStateException("APP_ADMIN_MASTER_KEY must decode to exactly 32 bytes (256-bit AES key)");
        }
    }

    private byte[] decodeBase64Key(String propName, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required secret property: " + propName);
        }
        try {
            return Base64.getDecoder().decode(value.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(propName + " must be valid Base64", ex);
        }
    }

    @Getter
    @Setter
    public static class Jwt {
        @NotBlank
        private String secret;
        @Min(60000)
        private long expirationMs = 86400000L;
    }

    @Getter
    @Setter
    public static class Crypto {
        @NotBlank
        private String adminMasterKey;
    }

    @Getter
    @Setter
    public static class Bootstrap {
        @NotBlank
        private String adminUsername;
        @NotBlank
        private String adminPassword;
        @NotBlank
        private String adminFullName = "Library Administrator";
    }

    @Getter
    @Setter
    public static class Card {
        @Min(1)
        @Max(10)
        private int maxPinAttempts = 3;
        @Min(4)
        @Max(12)
        private int pinLength = 6;
        @Min(10240)
        private int maxAvatarBytes = 512000;
    }

    @Getter
    @Setter
    public static class Loan {
        @Min(1)
        private int defaultDays = 14;
        @Min(1)
        private int extendDays = 7;
        @Min(0)
        private int maxRenewals = 2;
        @Min(1)
        private int maxActivePerCard = 5;
        @Min(0)
        private long finePerDay = 5000L;
        @Min(30)
        private int challengeTtlSeconds = 120;
    }

    @Getter
    @Setter
    public static class Cors {
        private List<String> allowedOrigins = List.of("http://localhost:3000", "http://127.0.0.1:3000");
    }
}
