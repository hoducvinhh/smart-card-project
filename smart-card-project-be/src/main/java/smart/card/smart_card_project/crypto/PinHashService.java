package smart.card.smart_card_project.crypto;

import org.springframework.stereotype.Service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

@Service
public class PinHashService {

    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 100_000;
    private static final int KEY_BITS = 256;
    private static final int SALT_BYTES = 16;

    private final SecureRandom secureRandom = new SecureRandom();

    public byte[] generateSalt() {
        byte[] salt = new byte[SALT_BYTES];
        secureRandom.nextBytes(salt);
        return salt;
    }

    public String hashPin(String pin, byte[] salt) {
        char[] pinChars = pin.toCharArray();
        try {
            PBEKeySpec spec = new PBEKeySpec(pinChars, salt, ITERATIONS, KEY_BITS);
            SecretKeyFactory factory = SecretKeyFactory.getInstance(ALGORITHM);
            byte[] hash = factory.generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(hash);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to hash PIN", ex);
        } finally {
            Arrays.fill(pinChars, '\0');
        }
    }

    public boolean verifyPin(String rawPin, byte[] salt, String expectedHash) {
        if (rawPin == null || salt == null || expectedHash == null) {
            return false;
        }
        String candidate = hashPin(rawPin, salt);
        byte[] expectedBytes = Base64.getDecoder().decode(expectedHash);
        byte[] candidateBytes = Base64.getDecoder().decode(candidate);
        return MessageDigest.isEqual(expectedBytes, candidateBytes);
    }
}
