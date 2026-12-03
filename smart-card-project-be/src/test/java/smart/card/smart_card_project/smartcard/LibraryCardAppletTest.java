package smart.card.smart_card_project.smartcard;

import com.licel.jcardsim.smartcardio.CardSimulator;
import com.licel.jcardsim.smartcardio.CardTerminalSimulator;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.AID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import smart.card.smart_card_project.config.AppProperties;
import smart.card.smart_card_project.crypto.RsaTransactionCryptoService;

import javax.smartcardio.Card;
import javax.smartcardio.CardChannel;
import javax.smartcardio.CardTerminal;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class LibraryCardAppletTest {

    private JCardSimCardManager cardManager;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getCard().setMaxPinAttempts(3);
        props.getCard().setPinLength(6);
        cardManager = new JCardSimCardManager(props);
    }

    @Test
    void testInstallVerifyWriteReadChangePinAndUnblockOnVirtualCard() {
        String uid = "CARD-VIRTUAL-001";

        // 1. Install applet on virtual JavaCard and initialize with PIN 123456
        var initStatus = cardManager.installAndInitializeCard(uid, "123456", 3);
        assertTrue(initStatus.installedOnSimulator());
        assertEquals(0x9000, initStatus.statusWord());
        assertEquals(3, initStatus.triesRemaining());
        assertFalse(initStatus.blocked());

        // 2. Writing before PIN verification must fail with SW=6982
        var writeBeforePin = cardManager.writeEncryptedCardSummary(uid, "RD001|SV001|Nguyen Van A");
        assertEquals(LibraryCardApplet.SW_PIN_REQUIRED & 0xFFFF, writeBeforePin.statusWord());

        // 3. Wrong PIN decrements tries remaining (63C2)
        var wrongPin = cardManager.verifyPin(uid, "000000");
        assertFalse(wrongPin.success());
        assertEquals(0x63C2, wrongPin.statusWord());
        assertEquals(2, wrongPin.triesRemaining());

        // 4. Correct PIN succeeds (9000) and resets tries to 3
        var okPin = cardManager.verifyPin(uid, "123456");
        assertTrue(okPin.success());
        assertEquals(0x9000, okPin.statusWord());

        var statusAfterVerify = cardManager.queryStatus(uid);
        assertEquals(3, statusAfterVerify.triesRemaining());
        assertTrue(statusAfterVerify.success());

        // 5. Write and read extended (>255 bytes) AES-encrypted JSON payload on virtual card EEPROM
        String longJson = "{\"readerCode\":\"RD001\",\"fullName\":\"Nguyen Van A With Extended Profile Payload\","
                + "\"dateOfBirth\":\"2003-05-15\",\"studentId\":\"SV2024001\","
                + "\"email\":\"nguyenvana.extended.library.card.payload@university.edu.vn\","
                + "\"note\":\"Testing ExtendedLength APDU AES-128 EEPROM storage on jCardSim virtual card over 255 bytes!\"}";
        assertTrue(longJson.length() > 255);
        var writeRes = cardManager.writeEncryptedCardSummary(uid, longJson);
        assertEquals(0x9000, writeRes.statusWord());

        var readRes = cardManager.readEncryptedCardSummary(uid);
        assertEquals(0x9000, readRes.statusWord());
        assertEquals(longJson, readRes.responseData());

        // 6. Cold-restart simulation: export EEPROM, evict simulator from RAM, restore, and verify PIN + read EEPROM
        byte[] eepromSnapshot = cardManager.exportEepromState(uid);
        assertNotNull(eepromSnapshot);
        cardManager.evictFromMemory(uid);
        assertFalse(cardManager.hasActiveSimulator(uid));

        assertTrue(cardManager.ensureCardLoaded(uid, eepromSnapshot, 3));
        assertEquals(0x63C2, cardManager.verifyPin(uid, "999999").statusWord());
        assertEquals(0x9000, cardManager.verifyPin(uid, "123456").statusWord());
        var readAfterRestore = cardManager.readEncryptedCardSummary(uid);
        assertEquals(0x9000, readAfterRestore.statusWord());
        assertEquals(longJson, readAfterRestore.responseData());

        // 7. Change PIN -> applet re-encrypts EEPROM payload with new PIN's key
        var changeRes = cardManager.changePin(uid, "123456", "654321");
        assertEquals(0x9000, changeRes.statusWord());

        var verifyNewPin = cardManager.verifyPin(uid, "654321");
        assertEquals(0x9000, verifyNewPin.statusWord());

        var readAfterPinChange = cardManager.readEncryptedCardSummary(uid);
        assertEquals(0x9000, readAfterPinChange.statusWord());
        assertEquals(longJson, readAfterPinChange.responseData());

        // 8. Soft delete & restore on virtual card preserves EEPROM data
        assertEquals(0x9000, cardManager.setCardState(uid, LibraryCardApplet.STATE_SOFT_DELETED).statusWord());
        assertEquals(LibraryCardApplet.SW_CARD_DISABLED & 0xFFFF, cardManager.verifyPin(uid, "654321").statusWord());

        assertEquals(0x9000, cardManager.setCardState(uid, LibraryCardApplet.STATE_ACTIVE).statusWord());
        assertEquals(0x9000, cardManager.verifyPin(uid, "654321").statusWord());
        assertEquals(longJson, cardManager.readEncryptedCardSummary(uid).responseData());

        // 9. Exceed 3 wrong attempts -> card blocks (6983)
        assertEquals(0x63C2, cardManager.verifyPin(uid, "111111").statusWord());
        assertEquals(0x63C1, cardManager.verifyPin(uid, "111111").statusWord());
        var locked = cardManager.verifyPin(uid, "111111");
        assertEquals(0x6983, locked.statusWord());
        assertTrue(locked.blocked());

        // 10. Admin unblock with new PIN resets counter and clears stale ciphertext safely
        var unblockWithNewPin = cardManager.unblockPin(uid, "246810");
        assertEquals(0x9000, unblockWithNewPin.statusWord());
        assertEquals(0x9000, cardManager.verifyPin(uid, "246810").statusWord());
        var readCleared = cardManager.readEncryptedCardSummary(uid);
        assertEquals(0x9000, readCleared.statusWord());
        assertEquals("", readCleared.responseData());
    }

    @Test
    void testOnCardRsa2048SigningAndColdRestorePersistence() {
        String uid = "CARD-RSA-001";
        RsaTransactionCryptoService rsaCrypto = new RsaTransactionCryptoService();

        cardManager.installAndInitializeCard(uid, "123456", 3);
        byte[] publicKeyEncoded = cardManager.getCardPublicKeyEncoded(uid);
        assertNotNull(publicKeyEncoded);
        assertTrue(publicKeyEncoded.length > 200);

        String payload = rsaCrypto.buildCanonicalPayload("BORROW", uid, "BOOK-001", "NONCE-12345", "2026-12-03T07:30:00Z");

        // Signing before PIN verification must fail with SW=6982
        var signBeforePin = cardManager.signTransaction(uid, payload);
        assertFalse(signBeforePin.success());
        assertEquals(LibraryCardApplet.SW_PIN_REQUIRED & 0xFFFF, signBeforePin.statusWord());

        // Verify PIN and sign on card
        assertEquals(0x9000, cardManager.verifyPin(uid, "123456").statusWord());
        var signOk = cardManager.signTransaction(uid, payload);
        assertTrue(signOk.success());
        assertEquals(0x9000, signOk.statusWord());
        assertNotNull(signOk.signatureBase64());

        // Backend verifies RSA signature against original payload and rejects tampered payload
        assertTrue(rsaCrypto.verifySignature(publicKeyEncoded, payload, signOk.signatureBase64()));
        assertFalse(rsaCrypto.verifySignature(publicKeyEncoded, payload + "-TAMPERED", signOk.signatureBase64()));

        // Cold restart persistence keeps the exact same RSA-2048 keypair
        byte[] snapshot = cardManager.exportEepromState(uid);
        cardManager.evictFromMemory(uid);
        assertTrue(cardManager.ensureCardLoaded(uid, snapshot, 3));

        assertEquals(0x9000, cardManager.verifyPin(uid, "123456").statusWord());
        String returnPayload = rsaCrypto.buildCanonicalPayload("RETURN", uid, "BOOK-001", "NONCE-67890", "2026-12-10T07:30:00Z");
        var signAfterRestore = cardManager.signTransaction(uid, returnPayload);
        assertTrue(signAfterRestore.success());
        assertTrue(rsaCrypto.verifySignature(publicKeyEncoded, returnPayload, signAfterRestore.signatureBase64()));
    }

    @Test
    void testSmartCardIoTerminalSelectAndApduFlow() throws Exception {
        CardSimulator simulator = new CardSimulator();
        AID aid = AIDUtil.create(JCardSimCardManager.APPLET_AID_HEX);
        byte[] pin = "123456".getBytes(StandardCharsets.UTF_8);
        byte[] params = new byte[3 + pin.length];
        params[0] = 3;
        params[1] = 6;
        params[2] = (byte) pin.length;
        System.arraycopy(pin, 0, params, 3, pin.length);

        simulator.installApplet(aid, LibraryCardApplet.class, params, (short) 0, (byte) params.length);

        CardTerminal terminal = CardTerminalSimulator.terminal(simulator, "Virtual Reader");
        assertTrue(terminal.isCardPresent());
        Card card = terminal.connect("*");
        assertNotNull(card.getATR());

        CardChannel channel = card.getBasicChannel();
        ResponseAPDU selectResp = channel.transmit(new CommandAPDU(
                0x00, 0xA4, 0x04, 0x00, HexFormat.of().parseHex(JCardSimCardManager.APPLET_AID_HEX)
        ));
        assertEquals(0x9000, selectResp.getSW());

        ResponseAPDU verifyResp = channel.transmit(new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_VERIFY_PIN, 0x00, 0x00, pin
        ));
        assertEquals(0x9000, verifyResp.getSW());

        ResponseAPDU writeResp = channel.transmit(new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_WRITE_DATA, 0x00, 0x00,
                "LIB-CARD-DATA".getBytes(StandardCharsets.UTF_8)
        ));
        assertEquals(0x9000, writeResp.getSW());

        ResponseAPDU readResp = channel.transmit(new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_READ_DATA, 0x00, 0x00, 256
        ));
        assertEquals(0x9000, readResp.getSW());
        assertEquals("LIB-CARD-DATA", new String(readResp.getData(), StandardCharsets.UTF_8));

        card.disconnect(false);
    }
}
