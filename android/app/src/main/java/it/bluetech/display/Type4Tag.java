package it.bluetech.display;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Un'etichetta NFC Forum di tipo 4 in sola lettura, come la legge un telefono: l'applicazione NDEF (AID D2760000850101),
 * il file CC (E103) che dice come leggere, il file NDEF (E104) con il messaggio. Il telefono del cliente la legge come
 * un adesivo NFC: Android e iPhone aprono da soli un link (un record URI), senza app.
 * <p>
 * Solo Java: le risposte alle APDU si provano sul PC (Type4TagTest). Il servizio Android che riceve le APDU è
 * {@link NfcTag}; tutto avviene sul thread principale dell'app.
 */
final class Type4Tag {
    /** L'applicazione NDEF del tipo 4, versione 2.0: l'unica che Android e iPhone cercano. */
    static final byte[] AID = {(byte) 0xD2, 0x76, 0x00, 0x00, (byte) 0x85, 0x01, 0x01};
    static final int CC_FILE = 0xE103;
    static final int NDEF_FILE = 0xE104;
    /** Il file NDEF: i 2 byte della lunghezza (NLEN) e il messaggio. Un link di uno scontrino ne usa un centinaio. */
    static final int MAX_FILE = 1024;
    static final int MAX_MESSAGE = MAX_FILE - 2;
    /**
     * Quanto si legge per volta (MLe) e si scrive (MLc), come l'esempio della specifica NFC Forum: valori bassi che ogni
     * lettore e ogni chip NFC accettano; per un link bastano due o tre letture.
     */
    private static final int MLE = 0x3B;
    private static final int MLC = 0x34;

    static final byte[] OK = {(byte) 0x90, 0x00};
    static final byte[] NOT_FOUND = {0x6A, (byte) 0x82};
    static final byte[] WRONG_OFFSET = {0x6B, 0x00};
    static final byte[] WRONG_LENGTH = {0x67, 0x00};
    static final byte[] NO_FILE = {0x69, (byte) 0x86};
    static final byte[] READ_ONLY = {0x69, (byte) 0x82};
    static final byte[] UNKNOWN_INSTRUCTION = {0x6D, 0x00};
    static final byte[] UNKNOWN_CLASS = {0x6E, 0x00};

    private static final byte[] CC = {
            0x00, 0x0F,                                       // lunghezza del CC
            0x20,                                             // mappatura 2.0
            0x00, (byte) MLE,
            0x00, (byte) MLC,
            0x04, 0x06,                                       // TLV del file NDEF
            (byte) (NDEF_FILE >> 8), (byte) NDEF_FILE,
            (byte) (MAX_FILE >> 8), (byte) MAX_FILE,
            0x00,                                             // lettura libera
            (byte) 0xFF,                                      // scrittura vietata
    };

    /** Il file NDEF attuale: cambia tutto insieme, mai a metà. */
    private volatile byte[] ndef = {0x00, 0x00};
    private boolean appSelected;
    /** Il file scelto con SELECT, fermato in quel momento: un messaggio cambiato durante una lettura non si mescola. */
    private byte[] file;

    /** Il messaggio NDEF da far leggere (un record da {@link #uri} o {@link #text}); null o vuoto = etichetta vuota. */
    void setMessage(byte[] message) {
        byte[] body = message == null ? new byte[0] : message;
        if (body.length > MAX_MESSAGE)
            throw new IllegalArgumentException("Messaggio NDEF di " + body.length + " byte: al massimo " + MAX_MESSAGE);
        byte[] next = new byte[body.length + 2];
        next[0] = (byte) (body.length >> 8);
        next[1] = (byte) body.length;
        System.arraycopy(body, 0, next, 2, body.length);
        ndef = next;
    }

    /** Il telefono si è allontanato o ha scelto un'altra applicazione: si riparte da capo. */
    void reset() {
        appSelected = false;
        file = null;
    }

    /** La risposta a una APDU del telefono. */
    byte[] process(byte[] apdu) {
        if (apdu == null || apdu.length < 4)
            return WRONG_LENGTH;
        if (apdu[0] != 0x00)
            return UNKNOWN_CLASS;
        switch (apdu[1] & 0xFF) {
            case 0xA4:
                return select(apdu);
            case 0xB0:
                return read(apdu);
            case 0xD6:
                return READ_ONLY;
            default:
                return UNKNOWN_INSTRUCTION;
        }
    }

    private byte[] select(byte[] apdu) {
        int p1 = apdu[2] & 0xFF;
        if (apdu.length < 5)
            return WRONG_LENGTH;
        int lc = apdu[4] & 0xFF;
        if (apdu.length < 5 + lc)
            return WRONG_LENGTH;
        byte[] data = Arrays.copyOfRange(apdu, 5, 5 + lc);
        if (p1 == 0x04) {   // per nome: l'applicazione NDEF
            appSelected = Arrays.equals(data, AID);
            file = null;
            return appSelected ? OK : NOT_FOUND;
        }
        if (p1 == 0x00 && lc == 2 && appSelected) {   // per identificativo: il CC o il file NDEF
            int id = ((data[0] & 0xFF) << 8) | (data[1] & 0xFF);
            if (id == CC_FILE) {
                file = CC;
                return OK;
            }
            if (id == NDEF_FILE) {
                file = ndef;
                return OK;
            }
        }
        file = null;
        return NOT_FOUND;
    }

    private byte[] read(byte[] apdu) {
        if (file == null)
            return NO_FILE;
        if ((apdu[2] & 0x80) != 0)   // file indicato con il SFI nel P1: non serve a nessun lettore NDEF
            return WRONG_OFFSET;
        if (apdu.length > 5)
            return WRONG_LENGTH;
        int offset = ((apdu[2] & 0x7F) << 8) | (apdu[3] & 0xFF);
        int wanted = apdu.length == 5 ? apdu[4] & 0xFF : 0;
        if (wanted == 0)
            wanted = 256;
        if (offset >= file.length)
            return WRONG_OFFSET;
        int count = Math.min(wanted, file.length - offset);
        byte[] answer = new byte[count + 2];
        System.arraycopy(file, offset, answer, 0, count);
        answer[count] = OK[0];
        answer[count + 1] = OK[1];
        return answer;
    }

    /** I prefissi abbreviati del record URI (NFC Forum RTD URI): il link occupa qualche byte in meno. */
    private static final String[] PREFIXES = {"", "http://www.", "https://www.", "http://", "https://"};

    /** Un messaggio con un solo link: il telefono lo apre nel browser. */
    static byte[] uri(String link) {
        int code = 0;
        for (int i = PREFIXES.length - 1; i > 0; i--)
            if (link.startsWith(PREFIXES[i]) && PREFIXES[i].length() > PREFIXES[code].length())
                code = i;
        byte[] rest = link.substring(PREFIXES[code].length()).getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[rest.length + 1];
        payload[0] = (byte) code;
        System.arraycopy(rest, 0, payload, 1, rest.length);
        return record(new byte[] {'U'}, payload);
    }

    /** Un messaggio con un testo: il telefono lo mostra (o dice che non ha un'app per leggerlo), senza aprire niente. */
    static byte[] text(String text, String language) {
        byte[] lang = language.getBytes(StandardCharsets.US_ASCII);
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[1 + lang.length + body.length];
        payload[0] = (byte) lang.length;   // bit 7 a zero: UTF-8
        System.arraycopy(lang, 0, payload, 1, lang.length);
        System.arraycopy(body, 0, payload, 1 + lang.length, body.length);
        return record(new byte[] {'T'}, payload);
    }

    /** Un record "well known" che è tutto il messaggio (MB e ME), corto se il contenuto sta in un byte di lunghezza. */
    private static byte[] record(byte[] type, byte[] payload) {
        boolean shortRecord = payload.length < 256;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x80 | 0x40 | (shortRecord ? 0x10 : 0) | 0x01);
        out.write(type.length);
        if (shortRecord) {
            out.write(payload.length);
        } else {
            out.write(payload.length >>> 24);
            out.write(payload.length >>> 16);
            out.write(payload.length >>> 8);
            out.write(payload.length);
        }
        out.write(type, 0, type.length);
        out.write(payload, 0, payload.length);
        return out.toByteArray();
    }
}
