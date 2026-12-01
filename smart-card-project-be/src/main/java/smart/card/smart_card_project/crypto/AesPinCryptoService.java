package smart.card.smart_card_project.crypto;

import org.springframework.stereotype.Service;
import smart.card.smart_card_project.config.AppProperties;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * Cryptographic service using PBKDF2WithHmacSHA256 to derive an AES-256 Key Encryption Key (KEK)
 * from the cardholder's PIN and AES-256-GCM for authenticated encryption of cardholder data and key wrapping.
 */
@Service
public class AesPinCryptoService {

    private static final String KDF_ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final String AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int PBKDF2_ITERATIONS = 100_000;
    private static final int AES_KEY_BITS = 256;
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int SALT_BYTES = 16;

    private final SecureRandom secureRandom = new SecureRandom();
    private final AppProperties appProperties;

    public AesPinCryptoService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public byte[] generateSalt() {
        byte[] salt = new byte[SALT_BYTES];
        secureRandom.nextBytes(salt);
        return salt;
    }

    public SecretKey generateDataEncryptionKey() {
        try {
            KeyGenerator keyGenerator = KeyGenerator.getInstance("AES");
            keyGenerator.init(AES_KEY_BITS, secureRandom);
            return keyGenerator.generateKey();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Unable to generate AES DEK", ex);
        }
    }

    public SecretKey deriveKeyFromPin(String pin, byte[] salt) {
        char[] pinChars = pin.toCharArray();
        try {
            KeySpec spec = new PBEKeySpec(pinChars, salt, PBKDF2_ITERATIONS, AES_KEY_BITS);
            SecretKeyFactory factory = SecretKeyFactory.getInstance(KDF_ALGORITHM);
            byte[] keyBytes = factory.generateSecret(spec).getEncoded();
            return new SecretKeySpec(keyBytes, "AES");
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to derive AES key from PIN", ex);
        } finally {
            Arrays.fill(pinChars, '\0');
        }
    }

    public SecretKey getAdminMasterKey() {
        byte[] decoded = Base64.getDecoder().decode(appProperties.getCrypto().getAdminMasterKey().trim());
        return new SecretKeySpec(decoded, "AES");
    }

    public EncryptedPayload encrypt(byte[] plaintext, SecretKey key) {
        try {
            byte[] iv = new byte[GCM_IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext);
            return new EncryptedPayload(iv, ciphertext);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("AES-GCM encryption failed", ex);
        }
    }

    public byte[] decrypt(byte[] ciphertext, byte[] iv, SecretKey key) {
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return cipher.doFinal(ciphertext);
        } catch (GeneralSecurityException ex) {
            throw new CryptoDecryptionException("AES-GCM decryption failed or key/tag mismatch", ex);
        }
    }

    public EncryptedPayload wrapDek(SecretKey dek, SecretKey kek) {
        return encrypt(dek.getEncoded(), kek);
    }

    public SecretKey unwrapDek(byte[] wrappedDek, byte[] iv, SecretKey kek) {
        byte[] rawKey = decrypt(wrappedDek, iv, kek);
        return new SecretKeySpec(rawKey, "AES");
    }

    public record EncryptedPayload(byte[] iv, byte[] ciphertext) {
    }
}
