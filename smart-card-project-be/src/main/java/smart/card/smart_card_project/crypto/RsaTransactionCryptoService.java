package smart.card.smart_card_project.crypto;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Verifies RSA-2048 (SHA256withRSA) signatures produced on the virtual JavaCard applet
 * and builds canonical transaction payloads for borrow/return/renew non-repudiation.
 */
@Service
public class RsaTransactionCryptoService {

    public static final String ALGORITHM_LABEL = "RSA-2048-SHA256";
    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    public String buildCanonicalPayload(String action, String cardUid, String targetRef, String nonce, String timestampIso) {
        return String.join("|", action, cardUid, targetRef, nonce, timestampIso);
    }

    public boolean verifySignature(byte[] encodedX509PublicKey, String canonicalPayload, String signatureBase64) {
        if (encodedX509PublicKey == null || encodedX509PublicKey.length == 0
                || canonicalPayload == null || signatureBase64 == null || signatureBase64.isBlank()) {
            return false;
        }
        try {
            PublicKey publicKey = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encodedX509PublicKey));
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(publicKey);
            verifier.update(canonicalPayload.getBytes(StandardCharsets.UTF_8));
            byte[] sigBytes = Base64.getDecoder().decode(signatureBase64.trim());
            return verifier.verify(sigBytes);
        } catch (Exception ex) {
            return false;
        }
    }

    public String publicKeyFingerprint(byte[] encodedX509PublicKey) {
        if (encodedX509PublicKey == null || encodedX509PublicKey.length == 0) {
            return null;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(encodedX509PublicKey);
            return HEX.formatHex(digest).substring(0, 16);
        } catch (Exception ex) {
            return null;
        }
    }
}
