package smart.card.smart_card_project.smartcard;

import com.licel.jcardsim.smartcardio.CardSimulator;
import com.licel.jcardsim.smartcardio.CardTerminalSimulator;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.AID;

import javax.smartcardio.Card;
import javax.smartcardio.CardChannel;
import javax.smartcardio.CardException;
import javax.smartcardio.CardTerminal;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * Standalone console demo that installs LibraryCardApplet onto a jCardSim virtual JavaCard,
 * attaches it to a virtual PC/SC CardTerminal, and exchanges ISO 7816-4 APDUs.
 */
public class JCardSimDemoMain {

    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    public static void main(String[] args) throws CardException {
        System.out.println("=== jCardSim Virtual Smart Card Demo ===");

        // 1. Create virtual JavaCard simulator & install LibraryCardApplet
        CardSimulator simulator = new CardSimulator();
        AID appletAid = AIDUtil.create(JCardSimCardManager.APPLET_AID_HEX);
        byte[] initialPin = "123456".getBytes(StandardCharsets.UTF_8);
        byte[] installParams = new byte[3 + initialPin.length];
        installParams[0] = 3; // max PIN tries
        installParams[1] = 6; // max PIN length
        installParams[2] = (byte) initialPin.length;
        System.arraycopy(initialPin, 0, installParams, 3, initialPin.length);

        simulator.installApplet(appletAid, LibraryCardApplet.class, installParams, (short) 0, (byte) installParams.length);
        System.out.println("Installed LibraryCardApplet AID: " + JCardSimCardManager.APPLET_AID_HEX);

        // 2. Attach virtual card to javax.smartcardio CardTerminal & connect
        CardTerminal terminal = CardTerminalSimulator.terminal(simulator, "jCardSim Virtual Reader");
        Card card = terminal.connect("*");
        System.out.println("Reader: " + terminal.getName() + " | ATR: " + HEX.formatHex(card.getATR().getBytes()));
        CardChannel channel = card.getBasicChannel();

        // 3. SELECT Applet (00 A4 04 00 <Lc> <AID>)
        byte[] aidBytes = HEX.parseHex(JCardSimCardManager.APPLET_AID_HEX);
        transmit("SELECT APPLET", channel, new CommandAPDU(0x00, 0xA4, 0x04, 0x00, aidBytes));

        // 4. GET_STATUS before PIN verification
        transmit("GET_STATUS (initial)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_GET_STATUS, 0x00, 0x00, 5));

        // 5. Try READ_DATA before PIN -> expect SW=6982
        transmit("READ_DATA (without PIN)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_READ_DATA, 0x00, 0x00, 256));

        // 6. VERIFY_PIN (wrong PIN -> SW=63C2)
        transmit("VERIFY_PIN (wrong: 000000)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_VERIFY_PIN, 0x00, 0x00,
                        "000000".getBytes(StandardCharsets.UTF_8)));

        // 7. VERIFY_PIN (correct PIN -> SW=9000)
        transmit("VERIFY_PIN (correct: 123456)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_VERIFY_PIN, 0x00, 0x00, initialPin));

        // 8. WRITE_DATA (AES-128 encrypted on card EEPROM)
        byte[] payload = "RD001|SV2024001|Nguyen Van A".getBytes(StandardCharsets.UTF_8);
        transmit("WRITE_DATA (AES-128 EEPROM)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_WRITE_DATA, 0x00, 0x00, payload));

        // 9. READ_DATA (decrypted using PIN-derived AES key)
        ResponseAPDU readResp = transmit("READ_DATA (decrypt EEPROM)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_READ_DATA, 0x00, 0x00, 256));
        System.out.println("  -> Decrypted card data: " + new String(readResp.getData(), StandardCharsets.UTF_8));

        // 10. CHANGE_PIN (123456 -> 654321) and verify EEPROM re-encryption
        byte[] oldPin = "123456".getBytes(StandardCharsets.UTF_8);
        byte[] newPin = "654321".getBytes(StandardCharsets.UTF_8);
        byte[] changeData = new byte[2 + oldPin.length + newPin.length];
        changeData[0] = (byte) oldPin.length;
        System.arraycopy(oldPin, 0, changeData, 1, oldPin.length);
        changeData[1 + oldPin.length] = (byte) newPin.length;
        System.arraycopy(newPin, 0, changeData, 2 + oldPin.length, newPin.length);
        transmit("CHANGE_PIN (123456 -> 654321)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_CHANGE_PIN, 0x00, 0x00, changeData));

        ResponseAPDU readAfterChange = transmit("READ_DATA (after PIN change)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_READ_DATA, 0x00, 0x00, 256));
        System.out.println("  -> Decrypted card data: " + new String(readAfterChange.getData(), StandardCharsets.UTF_8));

        // 11. Exceed wrong PIN attempts -> card blocks (SW=6983)
        byte[] wrongPin = "999999".getBytes(StandardCharsets.UTF_8);
        transmit("VERIFY_PIN wrong #1", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_VERIFY_PIN, 0x00, 0x00, wrongPin));
        transmit("VERIFY_PIN wrong #2", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_VERIFY_PIN, 0x00, 0x00, wrongPin));
        transmit("VERIFY_PIN wrong #3 (blocked)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_VERIFY_PIN, 0x00, 0x00, wrongPin));

        // 12. Admin UNBLOCK_PIN
        transmit("UNBLOCK_PIN (admin reset counter)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_UNBLOCK_PIN, 0x00, 0x00));
        transmit("GET_STATUS (after unblock)", channel,
                new CommandAPDU(LibraryCardApplet.CLA_LIBRARY, LibraryCardApplet.INS_GET_STATUS, 0x00, 0x00, 5));

        card.disconnect(false);
        System.out.println("=== Demo finished successfully ===");
    }

    private static ResponseAPDU transmit(String label, CardChannel channel, CommandAPDU cmd) throws CardException {
        ResponseAPDU resp = channel.transmit(cmd);
        System.out.printf("[%s]%n  CMD : %s%n  RESP: %s (SW=%04X)%n",
                label,
                HEX.formatHex(cmd.getBytes()),
                HEX.formatHex(resp.getBytes()),
                resp.getSW());
        return resp;
    }
}
