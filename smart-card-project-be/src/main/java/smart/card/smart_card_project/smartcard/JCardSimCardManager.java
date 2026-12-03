package smart.card.smart_card_project.smartcard;

import com.licel.jcardsim.smartcardio.CardSimulator;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.AID;
import org.springframework.stereotype.Service;
import smart.card.smart_card_project.config.AppProperties;

import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages virtual JavaCard instances via jCardSim (installs LibraryCardApplet,
 * exchanges ISO 7816-4 APDUs, exports/restores EEPROM state, and performs on-card RSA-2048 signing).
 */
@Service
public class JCardSimCardManager {

    public static final String APPLET_AID_HEX = "A00000006203010C0101";
    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    private final AID appletAid = AIDUtil.create(APPLET_AID_HEX);
    private final Map<String, CardSimulator> simulators = new ConcurrentHashMap<>();
    private final AppProperties appProperties;

    public JCardSimCardManager(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public ApduExchangeResult installAndInitializeCard(String cardUid, String initialPin, int maxTries) {
        CardSimulator simulator = new CardSimulator();
        byte[] pinBytes = initialPin.getBytes(StandardCharsets.UTF_8);
        byte[] installParams = new byte[3 + pinBytes.length];
        installParams[0] = (byte) maxTries;
        installParams[1] = (byte) appProperties.getCard().getPinLength();
        installParams[2] = (byte) pinBytes.length;
        System.arraycopy(pinBytes, 0, installParams, 3, pinBytes.length);

        simulator.installApplet(appletAid, LibraryCardApplet.class, installParams, (short) 0, (byte) installParams.length);
        simulator.selectApplet(appletAid);
        simulators.put(cardUid, simulator);

        return queryStatus(cardUid);
    }

    /**
     * Restores a virtual card simulator from persisted EEPROM bytes if not currently loaded in memory.
     */
    public boolean ensureCardLoaded(String cardUid, byte[] persistedEepromState, int maxTries) {
        if (simulators.containsKey(cardUid)) {
            return true;
        }
        if (persistedEepromState == null || persistedEepromState.length == 0) {
            return false;
        }
        CardSimulator simulator = new CardSimulator();
        byte[] dummyInit = new byte[]{(byte) maxTries, (byte) appProperties.getCard().getPinLength(), 0};
        simulator.installApplet(appletAid, LibraryCardApplet.class, dummyInit, (short) 0, (byte) dummyInit.length);
        simulator.selectApplet(appletAid);

        CommandAPDU importCmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_IMPORT_STATE,
                0x00,
                0x00,
                persistedEepromState
        );
        ResponseAPDU resp = simulator.transmitCommand(importCmd);
        if (resp.getSW() != 0x9000) {
            throw new IllegalStateException("Failed to import virtual card EEPROM state; SW=" + String.format("%04X", resp.getSW()));
        }
        simulators.put(cardUid, simulator);
        return true;
    }

    public byte[] exportEepromState(String cardUid) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            return null;
        }
        simulator.selectApplet(appletAid);
        CommandAPDU cmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_EXPORT_STATE,
                0x00,
                0x00,
                8192
        );
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        if (resp.getSW() != 0x9000) {
            throw new IllegalStateException("Failed to export virtual card EEPROM state; SW=" + String.format("%04X", resp.getSW()));
        }
        return resp.getData();
    }

    public byte[] getCardPublicKeyEncoded(String cardUid) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            return null;
        }
        simulator.selectApplet(appletAid);
        CommandAPDU cmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_GET_PUBLIC_KEY,
                0x00,
                0x00,
                1024
        );
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        if (resp.getSW() != 0x9000) {
            throw new IllegalStateException("Failed to export RSA public key from virtual card; SW=" + String.format("%04X", resp.getSW()));
        }
        byte[] raw = resp.getData();
        if (raw.length < 4) {
            throw new IllegalStateException("Invalid RSA public key payload from virtual card");
        }
        int modLen = ((raw[0] & 0xFF) << 8) | (raw[1] & 0xFF);
        int expLenOffset = 2 + modLen;
        int expLen = ((raw[expLenOffset] & 0xFF) << 8) | (raw[expLenOffset + 1] & 0xFF);
        byte[] modBytes = new byte[modLen];
        byte[] expBytes = new byte[expLen];
        System.arraycopy(raw, 2, modBytes, 0, modLen);
        System.arraycopy(raw, expLenOffset + 2, expBytes, 0, expLen);

        try {
            RSAPublicKeySpec spec = new RSAPublicKeySpec(new BigInteger(1, modBytes), new BigInteger(1, expBytes));
            PublicKey pub = KeyFactory.getInstance("RSA").generatePublic(spec);
            return pub.getEncoded();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to reconstruct RSA public key", ex);
        }
    }

    public SignatureApduResult signTransaction(String cardUid, String canonicalPayload) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            return null;
        }
        simulator.selectApplet(appletAid);
        byte[] payloadBytes = canonicalPayload.getBytes(StandardCharsets.UTF_8);
        CommandAPDU cmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_SIGN_TRANSACTION,
                0x00,
                0x00,
                payloadBytes,
                512
        );
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        byte[] sigBytes = resp.getData();
        String sigB64 = sigBytes.length > 0 ? Base64.getEncoder().encodeToString(sigBytes) : null;
        return new SignatureApduResult(
                APPLET_AID_HEX,
                HEX.formatHex(cmd.getBytes()),
                HEX.formatHex(resp.getBytes()),
                resp.getSW(),
                resp.getSW() == 0x9000,
                sigB64
        );
    }

    public ApduExchangeResult verifyPin(String cardUid, String pin) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            return null;
        }
        simulator.selectApplet(appletAid);
        byte[] pinBytes = pin.getBytes(StandardCharsets.UTF_8);
        CommandAPDU cmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_VERIFY_PIN,
                0x00,
                0x00,
                pinBytes
        );
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        return toResult("VERIFY_PIN", cmd, resp, true);
    }

    public ApduExchangeResult changePin(String cardUid, String oldPin, String newPin) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            return null;
        }
        simulator.selectApplet(appletAid);
        byte[] oldBytes = oldPin.getBytes(StandardCharsets.UTF_8);
        byte[] newBytes = newPin.getBytes(StandardCharsets.UTF_8);
        byte[] data = new byte[2 + oldBytes.length + newBytes.length];
        data[0] = (byte) oldBytes.length;
        System.arraycopy(oldBytes, 0, data, 1, oldBytes.length);
        data[1 + oldBytes.length] = (byte) newBytes.length;
        System.arraycopy(newBytes, 0, data, 2 + oldBytes.length, newBytes.length);

        CommandAPDU cmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_CHANGE_PIN,
                0x00,
                0x00,
                data
        );
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        return toResult("CHANGE_PIN", cmd, resp, true);
    }

    public ApduExchangeResult unblockPin(String cardUid, String optionalNewPin) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            if (optionalNewPin != null && !optionalNewPin.isBlank()) {
                return installAndInitializeCard(cardUid, optionalNewPin, appProperties.getCard().getMaxPinAttempts());
            }
            return null;
        }
        simulator.selectApplet(appletAid);
        CommandAPDU cmd;
        if (optionalNewPin != null && !optionalNewPin.isBlank()) {
            byte[] pinBytes = optionalNewPin.getBytes(StandardCharsets.UTF_8);
            cmd = new CommandAPDU(
                    LibraryCardApplet.CLA_LIBRARY,
                    LibraryCardApplet.INS_UNBLOCK_PIN,
                    0x01,
                    0x00,
                    pinBytes
            );
        } else {
            cmd = new CommandAPDU(
                    LibraryCardApplet.CLA_LIBRARY,
                    LibraryCardApplet.INS_UNBLOCK_PIN,
                    0x00,
                    0x00
            );
        }
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        return toResult("UNBLOCK_PIN", cmd, resp, optionalNewPin != null);
    }

    public ApduExchangeResult setCardState(String cardUid, byte state) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            return null;
        }
        simulator.selectApplet(appletAid);
        CommandAPDU cmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_SET_CARD_STATE,
                state & 0xFF,
                0x00
        );
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        return toResult("SET_CARD_STATE", cmd, resp, false);
    }

    public ApduExchangeResult writeEncryptedCardSummary(String cardUid, String summaryUtf8) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            return null;
        }
        simulator.selectApplet(appletAid);
        byte[] payload = summaryUtf8.getBytes(StandardCharsets.UTF_8);
        CommandAPDU cmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_WRITE_DATA,
                0x00,
                0x00,
                payload
        );
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        return toResult("WRITE_EEPROM_AES", cmd, resp, false);
    }

    public ApduExchangeResult readEncryptedCardSummary(String cardUid) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            return null;
        }
        simulator.selectApplet(appletAid);
        CommandAPDU cmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_READ_DATA,
                0x00,
                0x00,
                4096
        );
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        return toResult("READ_EEPROM_AES", cmd, resp, false);
    }

    public ApduExchangeResult queryStatus(String cardUid) {
        CardSimulator simulator = simulators.get(cardUid);
        if (simulator == null) {
            return new ApduExchangeResult(
                    "GET_STATUS",
                    APPLET_AID_HEX,
                    false,
                    "N/A",
                    "N/A",
                    0,
                    -1,
                    false,
                    false,
                    false,
                    null
            );
        }
        simulator.selectApplet(appletAid);
        CommandAPDU cmd = new CommandAPDU(
                LibraryCardApplet.CLA_LIBRARY,
                LibraryCardApplet.INS_GET_STATUS,
                0x00,
                0x00,
                6
        );
        ResponseAPDU resp = simulator.transmitCommand(cmd);
        byte[] data = resp.getData();
        int tries = data.length >= 1 ? (data[0] & 0xFF) : -1;
        boolean validated = data.length >= 2 && data[1] == 0x01;
        boolean blocked = data.length >= 3 && data[2] == 0x01;
        boolean disabled = data.length >= 6 && data[5] == LibraryCardApplet.STATE_SOFT_DELETED;
        return new ApduExchangeResult(
                "GET_STATUS",
                APPLET_AID_HEX,
                true,
                HEX.formatHex(cmd.getBytes()),
                HEX.formatHex(resp.getBytes()),
                resp.getSW(),
                tries,
                validated,
                blocked,
                disabled,
                HEX.formatHex(data)
        );
    }

    public boolean hasActiveSimulator(String cardUid) {
        return simulators.containsKey(cardUid);
    }

    public void evictFromMemory(String cardUid) {
        simulators.remove(cardUid);
    }

    private ApduExchangeResult toResult(String op, CommandAPDU cmd, ResponseAPDU resp, boolean redactPayload) {
        String cmdHex = redactPayload
                ? String.format("%02X%02X%02X%02X[REDACTED]", cmd.getCLA(), cmd.getINS(), cmd.getP1(), cmd.getP2())
                : HEX.formatHex(cmd.getBytes());
        byte[] data = resp.getData();
        int sw = resp.getSW();
        int tries = -1;
        if (sw == 0x9000) {
            tries = appProperties.getCard().getMaxPinAttempts();
        } else if ((sw & 0xFFF0) == (LibraryCardApplet.SW_WRONG_PIN_PREFIX & 0xFFF0)) {
            tries = sw & 0x0F;
        } else if (sw == (LibraryCardApplet.SW_PIN_BLOCKED & 0xFFFF)) {
            tries = 0;
        }
        return new ApduExchangeResult(
                op,
                APPLET_AID_HEX,
                true,
                cmdHex,
                HEX.formatHex(resp.getBytes()),
                sw,
                tries,
                sw == 0x9000,
                sw == (LibraryCardApplet.SW_PIN_BLOCKED & 0xFFFF),
                sw == (LibraryCardApplet.SW_CARD_DISABLED & 0xFFFF),
                data.length > 0 ? new String(data, StandardCharsets.UTF_8) : ""
        );
    }

    public record ApduExchangeResult(
            String operation,
            String appletAid,
            boolean installedOnSimulator,
            String requestApduHex,
            String responseApduHex,
            int statusWord,
            int triesRemaining,
            boolean success,
            boolean blocked,
            boolean disabled,
            String responseData
    ) {
        public String statusWordHex() {
            return String.format("%04X", statusWord);
        }
    }

    public record SignatureApduResult(
            String appletAid,
            String requestApduHex,
            String responseApduHex,
            int statusWord,
            boolean success,
            String signatureBase64
    ) {
        public String statusWordHex() {
            return String.format("%04X", statusWord);
        }
    }
}
