package smart.card.smart_card_project.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import smart.card.smart_card_project.config.AppProperties;
import smart.card.smart_card_project.crypto.AesPinCryptoService;
import smart.card.smart_card_project.crypto.PinHashService;
import smart.card.smart_card_project.dto.CardProfilePayload;
import smart.card.smart_card_project.entity.SmartCard;
import smart.card.smart_card_project.exception.ApiException;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.SecretKey;
import java.util.Base64;
import java.util.Set;

/**
 * Shared cryptographic and validation helper used by both Admin and Mobile card services
 * to avoid duplicating PIN validation, avatar validation, DEK wrapping, and profile AES encryption.
 */
@Component
@RequiredArgsConstructor
public class CardCryptoSupport {

    private static final Set<String> ALLOWED_AVATAR_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final AppProperties appProperties;
    private final AesPinCryptoService aesPinCryptoService;
    private final PinHashService pinHashService;
    private final ObjectMapper objectMapper;

    public void validatePinFormat(String pin) {
        int expectedLength = appProperties.getCard().getPinLength();
        if (pin == null || !pin.matches("^\\d{" + expectedLength + "}$")) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PIN_FORMAT",
                    "PIN must consist of exactly " + expectedLength + " digits"
            );
        }
    }

    public DecodedAvatar decodeAndValidateAvatar(String avatarBase64, String contentType) {
        if (avatarBase64 == null || avatarBase64.isBlank()) {
            return null;
        }
        String cleanBase64 = avatarBase64.trim();
        String resolvedType = contentType;
        if (cleanBase64.startsWith("data:") && cleanBase64.contains(",")) {
            int commaIdx = cleanBase64.indexOf(',');
            String meta = cleanBase64.substring(5, commaIdx);
            if (resolvedType == null || resolvedType.isBlank()) {
                resolvedType = meta.split(";")[0];
            }
            cleanBase64 = cleanBase64.substring(commaIdx + 1);
        }
        if (resolvedType == null || !ALLOWED_AVATAR_TYPES.contains(resolvedType.toLowerCase())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AVATAR_TYPE",
                    "Avatar content type must be image/jpeg, image/png, or image/webp"
            );
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(cleanBase64);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_AVATAR_BASE64", "Avatar is not valid Base64");
        }
        int maxBytes = appProperties.getCard().getMaxAvatarBytes();
        if (bytes.length == 0 || bytes.length > maxBytes) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "AVATAR_TOO_LARGE",
                    "Avatar size must be between 1 byte and " + maxBytes + " bytes"
            );
        }
        return new DecodedAvatar(bytes, resolvedType.toLowerCase());
    }

    public void applyPinProtection(SmartCard card, String pin, SecretKey dek) {
        byte[] pinSalt = pinHashService.generateSalt();
        String pinHash = pinHashService.hashPin(pin, pinSalt);

        byte[] pinKdfSalt = aesPinCryptoService.generateSalt();
        SecretKey kekPin = aesPinCryptoService.deriveKeyFromPin(pin, pinKdfSalt);
        var pinWrapped = aesPinCryptoService.wrapDek(dek, kekPin);

        card.setPinSalt(pinSalt);
        card.setPinHash(pinHash);
        card.setPinKdfSalt(pinKdfSalt);
        card.setPinWrapIv(pinWrapped.iv());
        card.setPinWrappedDek(pinWrapped.ciphertext());
    }

    public void applyAdminRecoveryWrap(SmartCard card, SecretKey dek) {
        var adminWrapped = aesPinCryptoService.wrapDek(dek, aesPinCryptoService.getAdminMasterKey());
        card.setAdminWrapIv(adminWrapped.iv());
        card.setAdminWrappedDek(adminWrapped.ciphertext());
    }

    public SecretKey unwrapDekWithPin(SmartCard card, String pin) {
        SecretKey kekPin = aesPinCryptoService.deriveKeyFromPin(pin, card.getPinKdfSalt());
        return aesPinCryptoService.unwrapDek(card.getPinWrappedDek(), card.getPinWrapIv(), kekPin);
    }

    public SecretKey unwrapDekWithAdminMasterKey(SmartCard card) {
        return aesPinCryptoService.unwrapDek(
                card.getAdminWrappedDek(),
                card.getAdminWrapIv(),
                aesPinCryptoService.getAdminMasterKey()
        );
    }

    public void encryptProfile(SmartCard card, CardProfilePayload profile, SecretKey dek) {
        byte[] jsonBytes = objectMapper.writeValueAsBytes(profile);
        var encrypted = aesPinCryptoService.encrypt(jsonBytes, dek);
        card.setProfileIv(encrypted.iv());
        card.setEncryptedProfile(encrypted.ciphertext());
    }

    public CardProfilePayload decryptProfile(SmartCard card, SecretKey dek) {
        byte[] plainBytes = aesPinCryptoService.decrypt(card.getEncryptedProfile(), card.getProfileIv(), dek);
        return objectMapper.readValue(plainBytes, CardProfilePayload.class);
    }

    public void encryptAvatar(SmartCard card, DecodedAvatar avatar, SecretKey dek) {
        if (avatar == null) {
            return;
        }
        var encrypted = aesPinCryptoService.encrypt(avatar.bytes(), dek);
        card.setAvatarIv(encrypted.iv());
        card.setEncryptedAvatar(encrypted.ciphertext());
        card.setAvatarContentType(avatar.contentType());
    }

    public void clearAvatar(SmartCard card) {
        card.setAvatarIv(null);
        card.setEncryptedAvatar(null);
        card.setAvatarContentType(null);
    }

    public String decryptAvatarBase64(SmartCard card, SecretKey dek) {
        if (card.getEncryptedAvatar() == null || card.getAvatarIv() == null) {
            return null;
        }
        byte[] plainBytes = aesPinCryptoService.decrypt(card.getEncryptedAvatar(), card.getAvatarIv(), dek);
        return Base64.getEncoder().encodeToString(plainBytes);
    }

    public record DecodedAvatar(byte[] bytes, String contentType) {
    }
}
