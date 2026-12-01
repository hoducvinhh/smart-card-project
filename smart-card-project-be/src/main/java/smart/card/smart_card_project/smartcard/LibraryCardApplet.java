package smart.card.smart_card_project.smartcard;

import javacard.framework.APDU;
import javacard.framework.Applet;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.OwnerPIN;
import javacard.framework.Util;
import javacard.security.AESKey;
import javacard.security.KeyBuilder;
import javacard.security.MessageDigest;
import javacardx.crypto.Cipher;

/**
 * JavaCard 3.0.x Applet for Library Smart Card (executed on jCardSim or JavaCard hardware).
 * Implements OwnerPIN verification with retry counter & auto-blocking, PIN change with
 * AES re-encryption of EEPROM cardholder data, and Admin PIN unblock.
 */
public class LibraryCardApplet extends Applet {

    public static final byte CLA_LIBRARY = (byte) 0x80;
    public static final byte INS_VERIFY_PIN = (byte) 0x20;
    public static final byte INS_CHANGE_PIN = (byte) 0x24;
    public static final byte INS_UNBLOCK_PIN = (byte) 0x2C;
    public static final byte INS_WRITE_DATA = (byte) 0xD0;
    public static final byte INS_READ_DATA = (byte) 0xB0;
    public static final byte INS_GET_STATUS = (byte) 0xF2;

    public static final short SW_PIN_BLOCKED = (short) 0x6983;
    public static final short SW_PIN_REQUIRED = (short) 0x6982;
    public static final short SW_WRONG_PIN_PREFIX = (short) 0x63C0;

    private static final short MAX_EEPROM_DATA = 4096;
    private static final byte AES_BLOCK_SIZE = 16;

    private final OwnerPIN pin;
    private final AESKey aesKey;
    private final Cipher aesCipher;
    private final MessageDigest sha256;
    private final byte[] keyBuffer;
    private final byte[] eepromEncryptedData;
    private short encryptedDataLength;

    protected LibraryCardApplet(byte[] bArray, short bOffset, byte bLength) {
        byte maxTries = 3;
        byte maxPinSize = 6;
        byte[] defaultPin = new byte[]{'0', '0', '0', '0', '0', '0'};
        short pinOffset = 0;
        byte pinLen = (byte) defaultPin.length;
        byte[] pinSource = defaultPin;

        if (bLength >= 3) {
            maxTries = bArray[bOffset];
            maxPinSize = bArray[(short) (bOffset + 1)];
            pinLen = bArray[(short) (bOffset + 2)];
            pinSource = bArray;
            pinOffset = (short) (bOffset + 3);
        }

        this.pin = new OwnerPIN(maxTries, maxPinSize);
        this.pin.update(pinSource, pinOffset, pinLen);

        this.sha256 = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
        this.aesKey = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
        this.aesCipher = Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD, false);
        this.keyBuffer = new byte[32];
        this.eepromEncryptedData = new byte[MAX_EEPROM_DATA];
        this.encryptedDataLength = 0;

        deriveAesKeyFromPin(pinSource, pinOffset, pinLen);
        register();
    }

    public static void install(byte[] bArray, short bOffset, byte bLength) {
        new LibraryCardApplet(bArray, bOffset, bLength);
    }

    @Override
    public void process(APDU apdu) {
        if (selectingApplet()) {
            return;
        }

        byte[] buffer = apdu.getBuffer();
        if (buffer[ISO7816.OFFSET_CLA] != CLA_LIBRARY) {
            ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        }

        byte ins = buffer[ISO7816.OFFSET_INS];
        switch (ins) {
            case INS_VERIFY_PIN -> verifyPin(apdu, buffer);
            case INS_CHANGE_PIN -> changePin(apdu, buffer);
            case INS_UNBLOCK_PIN -> unblockPin(apdu, buffer);
            case INS_WRITE_DATA -> writeData(apdu, buffer);
            case INS_READ_DATA -> readData(apdu, buffer);
            case INS_GET_STATUS -> getStatus(apdu, buffer);
            default -> ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
    }

    private void verifyPin(APDU apdu, byte[] buffer) {
        if (pin.getTriesRemaining() == 0) {
            ISOException.throwIt(SW_PIN_BLOCKED);
        }
        short bytesRead = apdu.setIncomingAndReceive();
        if (!pin.check(buffer, ISO7816.OFFSET_CDATA, (byte) bytesRead)) {
            byte remaining = pin.getTriesRemaining();
            if (remaining == 0) {
                ISOException.throwIt(SW_PIN_BLOCKED);
            }
            ISOException.throwIt((short) (SW_WRONG_PIN_PREFIX | (remaining & 0x0F)));
        }
        deriveAesKeyFromPin(buffer, ISO7816.OFFSET_CDATA, (byte) bytesRead);
    }

    private void changePin(APDU apdu, byte[] buffer) {
        if (pin.getTriesRemaining() == 0) {
            ISOException.throwIt(SW_PIN_BLOCKED);
        }
        short bytesRead = apdu.setIncomingAndReceive();
        if (bytesRead < 2) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        byte oldLen = buffer[ISO7816.OFFSET_CDATA];
        short oldOffset = (short) (ISO7816.OFFSET_CDATA + 1);
        short newLenPos = (short) (oldOffset + oldLen);
        if (newLenPos >= (short) (ISO7816.OFFSET_CDATA + bytesRead)) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        byte newLen = buffer[newLenPos];
        short newOffset = (short) (newLenPos + 1);
        if ((short) (newOffset + newLen) > (short) (ISO7816.OFFSET_CDATA + bytesRead)) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }

        if (!pin.check(buffer, oldOffset, oldLen)) {
            byte remaining = pin.getTriesRemaining();
            if (remaining == 0) {
                ISOException.throwIt(SW_PIN_BLOCKED);
            }
            ISOException.throwIt((short) (SW_WRONG_PIN_PREFIX | (remaining & 0x0F)));
        }

        // Re-encrypt EEPROM data using AES key derived from the new PIN
        byte[] plainTemp = null;
        short plainLen = 0;
        if (encryptedDataLength > 0) {
            deriveAesKeyFromPin(buffer, oldOffset, oldLen);
            plainTemp = new byte[encryptedDataLength];
            plainLen = decryptEepromPayload(plainTemp);
        }

        pin.update(buffer, newOffset, newLen);
        pin.check(buffer, newOffset, newLen);
        deriveAesKeyFromPin(buffer, newOffset, newLen);

        if (plainTemp != null && plainLen > 0) {
            encryptToEepromPayload(plainTemp, (short) 0, plainLen);
            Util.arrayFillNonAtomic(plainTemp, (short) 0, (short) plainTemp.length, (byte) 0);
        }
    }

    private void unblockPin(APDU apdu, byte[] buffer) {
        byte p1 = buffer[ISO7816.OFFSET_P1];
        short bytesRead = apdu.setIncomingAndReceive();
        pin.resetAndUnblock();
        if (p1 == 0x01 && bytesRead > 0) {
            pin.update(buffer, ISO7816.OFFSET_CDATA, (byte) bytesRead);
            deriveAesKeyFromPin(buffer, ISO7816.OFFSET_CDATA, (byte) bytesRead);
            if (encryptedDataLength > 0) {
                Util.arrayFillNonAtomic(eepromEncryptedData, (short) 0, encryptedDataLength, (byte) 0);
                encryptedDataLength = 0;
            }
        }
    }

    private void writeData(APDU apdu, byte[] buffer) {
        if (!pin.isValidated()) {
            ISOException.throwIt(SW_PIN_REQUIRED);
        }
        short bytesRead = apdu.setIncomingAndReceive();
        if (bytesRead <= 0 || (short) (bytesRead + AES_BLOCK_SIZE) > MAX_EEPROM_DATA) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        encryptToEepromPayload(buffer, ISO7816.OFFSET_CDATA, bytesRead);
    }

    private void readData(APDU apdu, byte[] buffer) {
        if (!pin.isValidated()) {
            ISOException.throwIt(SW_PIN_REQUIRED);
        }
        if (encryptedDataLength == 0) {
            apdu.setOutgoingAndSend((short) 0, (short) 0);
            return;
        }
        if (encryptedDataLength > (short) buffer.length) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        short plainLen = decryptEepromPayload(buffer);
        apdu.setOutgoingAndSend((short) 0, plainLen);
    }

    private void getStatus(APDU apdu, byte[] buffer) {
        byte tries = pin.getTriesRemaining();
        buffer[0] = tries;
        buffer[1] = pin.isValidated() ? (byte) 0x01 : (byte) 0x00;
        buffer[2] = tries == 0 ? (byte) 0x01 : (byte) 0x00;
        Util.setShort(buffer, (short) 3, encryptedDataLength);
        apdu.setOutgoingAndSend((short) 0, (short) 5);
    }

    private void deriveAesKeyFromPin(byte[] pinBytes, short offset, byte length) {
        sha256.reset();
        sha256.doFinal(pinBytes, offset, length, keyBuffer, (short) 0);
        aesKey.setKey(keyBuffer, (short) 0);
        Util.arrayFillNonAtomic(keyBuffer, (short) 0, (short) keyBuffer.length, (byte) 0);
    }

    private void encryptToEepromPayload(byte[] input, short offset, short length) {
        byte padLen = (byte) (AES_BLOCK_SIZE - (length % AES_BLOCK_SIZE));
        short totalPadded = (short) (length + padLen);
        byte[] padded = new byte[totalPadded];
        Util.arrayCopyNonAtomic(input, offset, padded, (short) 0, length);
        Util.arrayFillNonAtomic(padded, length, padLen, padLen);

        aesCipher.init(aesKey, Cipher.MODE_ENCRYPT);
        encryptedDataLength = aesCipher.doFinal(padded, (short) 0, totalPadded, eepromEncryptedData, (short) 0);
        Util.arrayFillNonAtomic(padded, (short) 0, totalPadded, (byte) 0);
    }

    private short decryptEepromPayload(byte[] output) {
        aesCipher.init(aesKey, Cipher.MODE_DECRYPT);
        short decLen = aesCipher.doFinal(eepromEncryptedData, (short) 0, encryptedDataLength, output, (short) 0);
        if (decLen <= 0) {
            return 0;
        }
        byte padLen = output[(short) (decLen - 1)];
        if (padLen <= 0 || padLen > AES_BLOCK_SIZE || padLen > decLen) {
            ISOException.throwIt(ISO7816.SW_DATA_INVALID);
        }
        return (short) (decLen - padLen);
    }
}
