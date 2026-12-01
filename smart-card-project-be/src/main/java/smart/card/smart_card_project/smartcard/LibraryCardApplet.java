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
import javacard.security.RandomData;
import javacardx.apdu.ExtendedLength;
import javacardx.crypto.Cipher;

/**
 * JavaCard 3.0.x Applet for Library Smart Card (executed on jCardSim or JavaCard hardware).
 * Stores salted PIN hash, retry counter, card status flags, and AES-128-CBC encrypted
 * cardholder profile JSON in virtual EEPROM, with state export/import for persistence across restarts.
 */
public class LibraryCardApplet extends Applet implements ExtendedLength {

    public static final byte CLA_LIBRARY = (byte) 0x80;
    public static final byte INS_VERIFY_PIN = (byte) 0x20;
    public static final byte INS_CHANGE_PIN = (byte) 0x24;
    public static final byte INS_UNBLOCK_PIN = (byte) 0x2C;
    public static final byte INS_SET_CARD_STATE = (byte) 0x2E;
    public static final byte INS_WRITE_DATA = (byte) 0xD0;
    public static final byte INS_READ_DATA = (byte) 0xB0;
    public static final byte INS_EXPORT_STATE = (byte) 0xE0;
    public static final byte INS_IMPORT_STATE = (byte) 0xE2;
    public static final byte INS_GET_STATUS = (byte) 0xF2;

    public static final byte STATE_ACTIVE = (byte) 0x00;
    public static final byte STATE_ADMIN_LOCKED = (byte) 0x01;
    public static final byte STATE_SOFT_DELETED = (byte) 0x02;

    public static final short SW_PIN_BLOCKED = (short) 0x6983;
    public static final short SW_PIN_REQUIRED = (short) 0x6982;
    public static final short SW_CARD_DISABLED = (short) 0x6985;
    public static final short SW_WRONG_PIN_PREFIX = (short) 0x63C0;

    private static final short MAX_EEPROM_DATA = 4096;
    private static final byte AES_BLOCK_SIZE = 16;
    private static final byte PIN_SALT_LEN = 16;
    private static final byte PIN_HASH_LEN = 32;
    private static final short STATE_HEADER_LEN = 4 + PIN_SALT_LEN + PIN_HASH_LEN + 2; // 54 bytes

    private final OwnerPIN pin;
    private byte maxTries;
    private byte maxPinSize;
    private byte triesRemaining;
    private byte cardState;
    private boolean pinValidated;
    private boolean ownerPinSynced;

    private final byte[] pinSalt;
    private final byte[] saltedPinHash;
    private final AESKey aesKey;
    private final Cipher aesCipher;
    private final MessageDigest sha256;
    private final RandomData randomData;
    private final byte[] keyBuffer;
    private final byte[] tempBuffer;
    private final byte[] eepromEncryptedData;
    private short encryptedDataLength;

    protected LibraryCardApplet(byte[] bArray, short bOffset, byte bLength) {
        this.maxTries = 3;
        this.maxPinSize = 6;
        byte[] defaultPin = new byte[]{'0', '0', '0', '0', '0', '0'};
        short pinOffset = 0;
        byte pinLen = (byte) defaultPin.length;
        byte[] pinSource = defaultPin;

        if (bLength >= 3) {
            this.maxTries = bArray[bOffset];
            this.maxPinSize = bArray[(short) (bOffset + 1)];
            pinLen = bArray[(short) (bOffset + 2)];
            pinSource = bArray;
            pinOffset = (short) (bOffset + 3);
        }

        this.triesRemaining = this.maxTries;
        this.cardState = STATE_ACTIVE;
        this.pinValidated = false;
        this.ownerPinSynced = true;

        this.pin = new OwnerPIN(this.maxTries, this.maxPinSize);
        this.pin.update(pinSource, pinOffset, pinLen);

        this.pinSalt = new byte[PIN_SALT_LEN];
        this.saltedPinHash = new byte[PIN_HASH_LEN];
        this.sha256 = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
        this.randomData = RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
        this.aesKey = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
        this.aesCipher = Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD, false);
        this.keyBuffer = new byte[32];
        this.tempBuffer = new byte[MAX_EEPROM_DATA];
        this.eepromEncryptedData = new byte[MAX_EEPROM_DATA];
        this.encryptedDataLength = 0;

        updatePinHashAndAesKey(pinSource, pinOffset, pinLen);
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
            case INS_SET_CARD_STATE -> setCardState(apdu, buffer);
            case INS_WRITE_DATA -> writeData(apdu, buffer);
            case INS_READ_DATA -> readData(apdu, buffer);
            case INS_EXPORT_STATE -> exportState(apdu);
            case INS_IMPORT_STATE -> importState(apdu, buffer);
            case INS_GET_STATUS -> getStatus(apdu, buffer);
            default -> ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
    }

    private void verifyPin(APDU apdu, byte[] buffer) {
        ensureCardUsableForUser();
        short bytesRead = receiveIncoming(apdu, buffer);
        if (bytesRead <= 0 || bytesRead > maxPinSize) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }

        if (!checkPinMatches(tempBuffer, (short) 0, (byte) bytesRead)) {
            pinValidated = false;
            if (triesRemaining > 0) {
                triesRemaining--;
            }
            if (triesRemaining == 0) {
                ISOException.throwIt(SW_PIN_BLOCKED);
            }
            ISOException.throwIt((short) (SW_WRONG_PIN_PREFIX | (triesRemaining & 0x0F)));
        }

        triesRemaining = maxTries;
        pinValidated = true;
        if (!ownerPinSynced) {
            pin.resetAndUnblock();
            pin.update(tempBuffer, (short) 0, (byte) bytesRead);
            pin.check(tempBuffer, (short) 0, (byte) bytesRead);
            ownerPinSynced = true;
        }
        deriveAesKeyFromPin(tempBuffer, (short) 0, (byte) bytesRead);
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, bytesRead, (byte) 0);
    }

    private void changePin(APDU apdu, byte[] buffer) {
        ensureCardUsableForUser();
        short bytesRead = receiveIncoming(apdu, buffer);
        if (bytesRead < 2) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        byte oldLen = tempBuffer[0];
        short oldOffset = 1;
        short newLenPos = (short) (oldOffset + oldLen);
        if (newLenPos >= bytesRead) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        byte newLen = tempBuffer[newLenPos];
        short newOffset = (short) (newLenPos + 1);
        if ((short) (newOffset + newLen) > bytesRead || newLen <= 0 || newLen > maxPinSize) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }

        if (!checkPinMatches(tempBuffer, oldOffset, oldLen)) {
            pinValidated = false;
            if (triesRemaining > 0) {
                triesRemaining--;
            }
            if (triesRemaining == 0) {
                ISOException.throwIt(SW_PIN_BLOCKED);
            }
            ISOException.throwIt((short) (SW_WRONG_PIN_PREFIX | (triesRemaining & 0x0F)));
        }

        byte[] plainTemp = null;
        short plainLen = 0;
        if (encryptedDataLength > 0) {
            deriveAesKeyFromPin(tempBuffer, oldOffset, oldLen);
            plainTemp = new byte[encryptedDataLength];
            plainLen = decryptEepromPayload(plainTemp);
        }

        triesRemaining = maxTries;
        pinValidated = true;
        ownerPinSynced = true;
        pin.resetAndUnblock();
        pin.update(tempBuffer, newOffset, newLen);
        pin.check(tempBuffer, newOffset, newLen);
        updatePinHashAndAesKey(tempBuffer, newOffset, newLen);

        if (plainTemp != null && plainLen > 0) {
            encryptToEepromPayload(plainTemp, (short) 0, plainLen);
            Util.arrayFillNonAtomic(plainTemp, (short) 0, (short) plainTemp.length, (byte) 0);
        }
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, bytesRead, (byte) 0);
    }

    private void unblockPin(APDU apdu, byte[] buffer) {
        byte p1 = buffer[ISO7816.OFFSET_P1];
        short bytesRead = receiveIncoming(apdu, buffer);
        pin.resetAndUnblock();
        triesRemaining = maxTries;
        if (cardState == STATE_ADMIN_LOCKED) {
            cardState = STATE_ACTIVE;
        }

        if (p1 == 0x01 && bytesRead > 0) {
            if (bytesRead > maxPinSize) {
                ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            }
            pin.update(tempBuffer, (short) 0, (byte) bytesRead);
            ownerPinSynced = true;
            cardState = STATE_ACTIVE;
            updatePinHashAndAesKey(tempBuffer, (short) 0, (byte) bytesRead);
            Util.arrayFillNonAtomic(tempBuffer, (short) 0, bytesRead, (byte) 0);
            if (encryptedDataLength > 0) {
                Util.arrayFillNonAtomic(eepromEncryptedData, (short) 0, encryptedDataLength, (byte) 0);
                encryptedDataLength = 0;
            }
        }
    }

    private void setCardState(APDU apdu, byte[] buffer) {
        byte newState = buffer[ISO7816.OFFSET_P1];
        receiveIncoming(apdu, buffer);
        if (newState != STATE_ACTIVE && newState != STATE_ADMIN_LOCKED && newState != STATE_SOFT_DELETED) {
            ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        }
        this.cardState = newState;
        if (newState != STATE_ACTIVE) {
            this.pinValidated = false;
            this.pin.reset();
        } else {
            this.triesRemaining = this.maxTries;
            this.pin.resetAndUnblock();
        }
    }

    private void writeData(APDU apdu, byte[] buffer) {
        ensureCardUsableForUser();
        if (!pinValidated) {
            ISOException.throwIt(SW_PIN_REQUIRED);
        }
        short bytesRead = receiveIncoming(apdu, buffer);
        if (bytesRead <= 0 || (short) (bytesRead + AES_BLOCK_SIZE) > MAX_EEPROM_DATA) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        encryptToEepromPayload(tempBuffer, (short) 0, bytesRead);
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, bytesRead, (byte) 0);
    }

    private void readData(APDU apdu, byte[] buffer) {
        ensureCardUsableForUser();
        if (!pinValidated) {
            ISOException.throwIt(SW_PIN_REQUIRED);
        }
        if (encryptedDataLength == 0) {
            apdu.setOutgoingAndSend((short) 0, (short) 0);
            return;
        }
        short plainLen = decryptEepromPayload(tempBuffer);
        apdu.setOutgoing();
        apdu.setOutgoingLength(plainLen);
        apdu.sendBytesLong(tempBuffer, (short) 0, plainLen);
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, plainLen, (byte) 0);
    }

    private void exportState(APDU apdu) {
        short totalLen = (short) (STATE_HEADER_LEN + encryptedDataLength);
        tempBuffer[0] = maxTries;
        tempBuffer[1] = maxPinSize;
        tempBuffer[2] = triesRemaining;
        tempBuffer[3] = cardState;
        Util.arrayCopyNonAtomic(pinSalt, (short) 0, tempBuffer, (short) 4, PIN_SALT_LEN);
        Util.arrayCopyNonAtomic(saltedPinHash, (short) 0, tempBuffer, (short) (4 + PIN_SALT_LEN), PIN_HASH_LEN);
        Util.setShort(tempBuffer, (short) (4 + PIN_SALT_LEN + PIN_HASH_LEN), encryptedDataLength);
        if (encryptedDataLength > 0) {
            Util.arrayCopyNonAtomic(eepromEncryptedData, (short) 0, tempBuffer, STATE_HEADER_LEN, encryptedDataLength);
        }

        apdu.setOutgoing();
        apdu.setOutgoingLength(totalLen);
        apdu.sendBytesLong(tempBuffer, (short) 0, totalLen);
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, totalLen, (byte) 0);
    }

    private void importState(APDU apdu, byte[] buffer) {
        short bytesRead = receiveIncoming(apdu, buffer);
        if (bytesRead < STATE_HEADER_LEN) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        this.maxTries = tempBuffer[0];
        this.maxPinSize = tempBuffer[1];
        this.triesRemaining = tempBuffer[2];
        this.cardState = tempBuffer[3];
        Util.arrayCopyNonAtomic(tempBuffer, (short) 4, pinSalt, (short) 0, PIN_SALT_LEN);
        Util.arrayCopyNonAtomic(tempBuffer, (short) (4 + PIN_SALT_LEN), saltedPinHash, (short) 0, PIN_HASH_LEN);
        short encLen = Util.getShort(tempBuffer, (short) (4 + PIN_SALT_LEN + PIN_HASH_LEN));
        if (encLen < 0 || (short) (STATE_HEADER_LEN + encLen) != bytesRead || encLen > MAX_EEPROM_DATA) {
            ISOException.throwIt(ISO7816.SW_DATA_INVALID);
        }
        this.encryptedDataLength = encLen;
        if (encLen > 0) {
            Util.arrayCopyNonAtomic(tempBuffer, STATE_HEADER_LEN, eepromEncryptedData, (short) 0, encLen);
        }
        this.pinValidated = false;
        this.ownerPinSynced = false;
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, bytesRead, (byte) 0);
    }

    private void getStatus(APDU apdu, byte[] buffer) {
        buffer[0] = triesRemaining;
        buffer[1] = pinValidated ? (byte) 0x01 : (byte) 0x00;
        buffer[2] = (triesRemaining == 0 || cardState == STATE_ADMIN_LOCKED) ? (byte) 0x01 : (byte) 0x00;
        Util.setShort(buffer, (short) 3, encryptedDataLength);
        buffer[5] = cardState;
        apdu.setOutgoingAndSend((short) 0, (short) 6);
    }

    private short receiveIncoming(APDU apdu, byte[] buffer) {
        short bytesRead = apdu.setIncomingAndReceive();
        short dataOffset = apdu.getOffsetCdata();
        short received = 0;
        while (bytesRead > 0) {
            if ((short) (received + bytesRead) > MAX_EEPROM_DATA) {
                ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            }
            Util.arrayCopyNonAtomic(buffer, dataOffset, tempBuffer, received, bytesRead);
            received += bytesRead;
            bytesRead = apdu.receiveBytes(dataOffset);
        }
        return received;
    }

    private void ensureCardUsableForUser() {
        if (cardState == STATE_SOFT_DELETED) {
            ISOException.throwIt(SW_CARD_DISABLED);
        }
        if (cardState == STATE_ADMIN_LOCKED || triesRemaining == 0) {
            ISOException.throwIt(SW_PIN_BLOCKED);
        }
    }

    private boolean checkPinMatches(byte[] candidate, short offset, byte length) {
        if (ownerPinSynced) {
            return pin.check(candidate, offset, length);
        }
        computeSaltedPinHash(candidate, offset, length, keyBuffer);
        boolean matches = Util.arrayCompare(keyBuffer, (short) 0, saltedPinHash, (short) 0, PIN_HASH_LEN) == 0;
        Util.arrayFillNonAtomic(keyBuffer, (short) 0, (short) keyBuffer.length, (byte) 0);
        return matches;
    }

    private void updatePinHashAndAesKey(byte[] pinBytes, short offset, byte length) {
        randomData.generateData(pinSalt, (short) 0, PIN_SALT_LEN);
        computeSaltedPinHash(pinBytes, offset, length, saltedPinHash);
        deriveAesKeyFromPin(pinBytes, offset, length);
    }

    private void computeSaltedPinHash(byte[] pinBytes, short offset, byte length, byte[] outHash) {
        sha256.reset();
        sha256.update(pinSalt, (short) 0, PIN_SALT_LEN);
        sha256.doFinal(pinBytes, offset, length, outHash, (short) 0);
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
