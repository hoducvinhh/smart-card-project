package smart.card.smart_card_project.crypto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import smart.card.smart_card_project.config.AppProperties;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class AesPinCryptoServiceTest {

    private AesPinCryptoService cryptoService;
    private PinHashService pinHashService;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getJwt().setSecret(Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8)));
        props.getCrypto().setAdminMasterKey(Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.UTF_8)));
        cryptoService = new AesPinCryptoService(props);
        pinHashService = new PinHashService();
    }

    @Test
    void testPinHashAndConstantTimeVerification() {
        byte[] salt = pinHashService.generateSalt();
        String hash = pinHashService.hashPin("123456", salt);

        assertTrue(pinHashService.verifyPin("123456", salt, hash));
        assertFalse(pinHashService.verifyPin("654321", salt, hash));
        assertFalse(pinHashService.verifyPin(null, salt, hash));
    }

    @Test
    void testPbkdf2AndAesGcmWrapUnwrapAndProfileEncryption() {
        byte[] kdfSalt = cryptoService.generateSalt();
        SecretKey dek = cryptoService.generateDataEncryptionKey();
        SecretKey pinKek = cryptoService.deriveKeyFromPin("123456", kdfSalt);
        SecretKey adminKek = cryptoService.getAdminMasterKey();

        var pinWrapped = cryptoService.wrapDek(dek, pinKek);
        var adminWrapped = cryptoService.wrapDek(dek, adminKek);

        byte[] profilePlain = "{\"readerCode\":\"RD001\",\"fullName\":\"Nguyen Van A\"}".getBytes(StandardCharsets.UTF_8);
        byte[] avatarPlain = new byte[]{1, 2, 3, 4, 5, 6, 7, 8};

        var encryptedProfile = cryptoService.encrypt(profilePlain, dek);
        var encryptedAvatar = cryptoService.encrypt(avatarPlain, dek);

        // Wrong PIN fails to unwrap DEK
        SecretKey wrongKek = cryptoService.deriveKeyFromPin("000000", kdfSalt);
        assertThrows(CryptoDecryptionException.class,
                () -> cryptoService.unwrapDek(pinWrapped.ciphertext(), pinWrapped.iv(), wrongKek));

        // Correct PIN unwraps DEK and decrypts profile + avatar
        SecretKey unwrappedByPin = cryptoService.unwrapDek(pinWrapped.ciphertext(), pinWrapped.iv(), pinKek);
        assertArrayEquals(profilePlain, cryptoService.decrypt(encryptedProfile.ciphertext(), encryptedProfile.iv(), unwrappedByPin));
        assertArrayEquals(avatarPlain, cryptoService.decrypt(encryptedAvatar.ciphertext(), encryptedAvatar.iv(), unwrappedByPin));

        // Admin recovery wrap also unwraps the exact same DEK
        SecretKey unwrappedByAdmin = cryptoService.unwrapDek(adminWrapped.ciphertext(), adminWrapped.iv(), adminKek);
        assertArrayEquals(profilePlain, cryptoService.decrypt(encryptedProfile.ciphertext(), encryptedProfile.iv(), unwrappedByAdmin));
    }
}
