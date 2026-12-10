package smart.card.smart_card_project.smartcard;

import javacard.framework.APDU;
import javacard.framework.Applet;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.OwnerPIN;
import javacard.framework.Util;
import javacard.security.AESKey;
import javacard.security.KeyBuilder;
import javacard.security.KeyPair;
import javacard.security.MessageDigest;
import javacard.security.RSAPrivateKey;
import javacard.security.RSAPublicKey;
import javacard.security.RandomData;
import javacard.security.Signature;
import javacardx.apdu.ExtendedLength;
import javacardx.crypto.Cipher;

/**
 * JavaCard 3.0.x Applet for Library Smart Card (executed on jCardSim or JavaCard hardware).
 * Stores salted PIN hash, retry counter, card status flags, AES-128-CBC encrypted cardholder
 * profile JSON in virtual EEPROM, and an on-card RSA-2048 keypair for signing borrow/return/renew
 * transactions after PIN verification.
 */
public class LibraryCardApplet extends Applet implements ExtendedLength {

    public static final byte CLA_LIBRARY = (byte) 0x80;
    public static final byte INS_VERIFY_PIN = (byte) 0x20;
    public static final byte INS_CHANGE_PIN = (byte) 0x24;
    public static final byte INS_UNBLOCK_PIN = (byte) 0x2C;
    public static final byte INS_SET_CARD_STATE = (byte) 0x2E;
    public static final byte INS_GET_PUBLIC_KEY = (byte) 0x30;
    public static final byte INS_SIGN_TRANSACTION = (byte) 0x50;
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
    private static final short MAX_IO_BUFFER = 8192;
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
    private final RSAPublicKey rsaPublicKey;
    private final RSAPrivateKey rsaPrivateKey;
    private final Signature rsaSignature;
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
        boolean skipKeyGen = false;

        if (bLength >= 3) {
            this.maxTries = bArray[bOffset];
            this.maxPinSize = bArray[(short) (bOffset + 1)];
            pinLen = bArray[(short) (bOffset + 2)];
            pinSource = bArray;
            pinOffset = (short) (bOffset + 3);
            if (pinLen == 0) {
                // Cold-restore dummy install: importState will supply RSA keys & PIN hash immediately
                skipKeyGen = true;
                pinSource = defaultPin;
                pinOffset = 0;
                pinLen = (byte) defaultPin.length;
            }
        }

        this.triesRemaining = this.maxTries;
        this.cardState = STATE_ACTIVE;
        this.pinValidated = false;
        this.ownerPinSynced = !skipKeyGen;

        this.pin = new OwnerPIN(this.maxTries, this.maxPinSize);
        this.pin.update(pinSource, pinOffset, pinLen);

        this.pinSalt = new byte[PIN_SALT_LEN];
        this.saltedPinHash = new byte[PIN_HASH_LEN];
        this.sha256 = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
        this.randomData = RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
        this.aesKey = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
        this.aesCipher = Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD, false);

        if (skipKeyGen) {
            this.rsaPublicKey = (RSAPublicKey) KeyBuilder.buildKey(KeyBuilder.TYPE_RSA_PUBLIC, KeyBuilder.LENGTH_RSA_2048, false);
            this.rsaPrivateKey = (RSAPrivateKey) KeyBuilder.buildKey(KeyBuilder.TYPE_RSA_PRIVATE, KeyBuilder.LENGTH_RSA_2048, false);
        } else {
            KeyPair rsaKeyPair = new KeyPair(KeyPair.ALG_RSA, KeyBuilder.LENGTH_RSA_2048);
            rsaKeyPair.genKeyPair();
            this.rsaPublicKey = (RSAPublicKey) rsaKeyPair.getPublic();
            this.rsaPrivateKey = (RSAPrivateKey) rsaKeyPair.getPrivate();
        }
        this.rsaSignature = Signature.getInstance(Signature.ALG_RSA_SHA_256_PKCS1, false);

        this.keyBuffer = new byte[32];
        this.tempBuffer = new byte[MAX_IO_BUFFER];
        this.eepromEncryptedData = new byte[MAX_EEPROM_DATA];
        this.encryptedDataLength = 0;

        if (!skipKeyGen) {
            updatePinHashAndAesKey(pinSource, pinOffset, pinLen);
        }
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
            case INS_GET_PUBLIC_KEY -> getPublicKey(apdu);
            case INS_SIGN_TRANSACTION -> signTransaction(apdu, buffer);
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

    private void getPublicKey(APDU apdu) {
        short modLen = rsaPublicKey.getModulus(tempBuffer, (short) 2);
        Util.setShort(tempBuffer, (short) 0, modLen);
        short expLenOffset = (short) (2 + modLen);
        short expLen = rsaPublicKey.getExponent(tempBuffer, (short) (expLenOffset + 2));
        Util.setShort(tempBuffer, expLenOffset, expLen);
        short totalLen = (short) (expLenOffset + 2 + expLen);

        apdu.setOutgoing();
        apdu.setOutgoingLength(totalLen);
        apdu.sendBytesLong(tempBuffer, (short) 0, totalLen);
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, totalLen, (byte) 0);
    }

    private void signTransaction(APDU apdu, byte[] buffer) {
        ensureCardUsableForUser();
        if (!pinValidated) {
            ISOException.throwIt(SW_PIN_REQUIRED);
        }
        short payloadLen = receiveIncoming(apdu, buffer);
        if (payloadLen <= 0 || payloadLen > MAX_EEPROM_DATA) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }

        rsaSignature.init(rsaPrivateKey, Signature.MODE_SIGN);
        short sigLen = rsaSignature.sign(tempBuffer, (short) 0, payloadLen, tempBuffer, payloadLen);

        apdu.setOutgoing();
        apdu.setOutgoingLength(sigLen);
        apdu.sendBytesLong(tempBuffer, payloadLen, sigLen);
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, (short) (payloadLen + sigLen), (byte) 0);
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
        short pos = 0;
        tempBuffer[pos++] = maxTries;
        tempBuffer[pos++] = maxPinSize;
        tempBuffer[pos++] = triesRemaining;
        tempBuffer[pos++] = cardState;
        Util.arrayCopyNonAtomic(pinSalt, (short) 0, tempBuffer, pos, PIN_SALT_LEN);
        pos += PIN_SALT_LEN;
        Util.arrayCopyNonAtomic(saltedPinHash, (short) 0, tempBuffer, pos, PIN_HASH_LEN);
        pos += PIN_HASH_LEN;
        Util.setShort(tempBuffer, pos, encryptedDataLength);
        pos += 2;
        if (encryptedDataLength > 0) {
            Util.arrayCopyNonAtomic(eepromEncryptedData, (short) 0, tempBuffer, pos, encryptedDataLength);
            pos += encryptedDataLength;
        }

        // Persist RSA-2048 keypair components: [pubModLen|pubMod|pubExpLen|pubExp|privModLen|privMod|privExpLen|privExp]
        pos = writeKeyComponent(tempBuffer, pos, rsaPublicKey.getModulus(tempBuffer, (short) (pos + 2)));
        pos = writeKeyComponent(tempBuffer, pos, rsaPublicKey.getExponent(tempBuffer, (short) (pos + 2)));
        pos = writeKeyComponent(tempBuffer, pos, rsaPrivateKey.getModulus(tempBuffer, (short) (pos + 2)));
        pos = writeKeyComponent(tempBuffer, pos, rsaPrivateKey.getExponent(tempBuffer, (short) (pos + 2)));

        apdu.setOutgoing();
        apdu.setOutgoingLength(pos);
        apdu.sendBytesLong(tempBuffer, (short) 0, pos);
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, pos, (byte) 0);
    }

    private short writeKeyComponent(byte[] buf, short lenOffset, short componentLen) {
        Util.setShort(buf, lenOffset, componentLen);
        return (short) (lenOffset + 2 + componentLen);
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
        if (encLen < 0 || (short) (STATE_HEADER_LEN + encLen) > bytesRead || encLen > MAX_EEPROM_DATA) {
            ISOException.throwIt(ISO7816.SW_DATA_INVALID);
        }
        this.encryptedDataLength = encLen;
        short pos = STATE_HEADER_LEN;
        if (encLen > 0) {
            Util.arrayCopyNonAtomic(tempBuffer, pos, eepromEncryptedData, (short) 0, encLen);
            pos += encLen;
        }

        // Restore RSA-2048 keypair if included in snapshot (backward compatible with legacy snapshots)
        if (pos < bytesRead) {
            short pubModLen = readComponentLengthChecked(pos, bytesRead);
            rsaPublicKey.setModulus(tempBuffer, (short) (pos + 2), pubModLen);
            pos += (short) (2 + pubModLen);

            short pubExpLen = readComponentLengthChecked(pos, bytesRead);
            rsaPublicKey.setExponent(tempBuffer, (short) (pos + 2), pubExpLen);
            pos += (short) (2 + pubExpLen);

            short privModLen = readComponentLengthChecked(pos, bytesRead);
            rsaPrivateKey.setModulus(tempBuffer, (short) (pos + 2), privModLen);
            pos += (short) (2 + privModLen);

            short privExpLen = readComponentLengthChecked(pos, bytesRead);
            rsaPrivateKey.setExponent(tempBuffer, (short) (pos + 2), privExpLen);
            pos += (short) (2 + privExpLen);

            if (pos != bytesRead) {
                ISOException.throwIt(ISO7816.SW_DATA_INVALID);
            }
        } else if (!rsaPublicKey.isInitialized() || !rsaPrivateKey.isInitialized()) {
            // Upgrade legacy EEPROM snapshots (pre-RSA) by generating an on-card RSA-2048 keypair in place.
            KeyPair rsaKeyPair = new KeyPair(this.rsaPublicKey, this.rsaPrivateKey);
            rsaKeyPair.genKeyPair();
        }

        this.pinValidated = false;
        this.ownerPinSynced = false;
        Util.arrayFillNonAtomic(tempBuffer, (short) 0, bytesRead, (byte) 0);
    }

    private short readComponentLengthChecked(short pos, short totalBytes) {
        if ((short) (pos + 2) > totalBytes) {
            ISOException.throwIt(ISO7816.SW_DATA_INVALID);
        }
        short len = Util.getShort(tempBuffer, pos);
        if (len <= 0 || (short) (pos + 2 + len) > totalBytes) {
            ISOException.throwIt(ISO7816.SW_DATA_INVALID);
        }
        return len;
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
            if ((short) (received + bytesRead) > MAX_IO_BUFFER) {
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
