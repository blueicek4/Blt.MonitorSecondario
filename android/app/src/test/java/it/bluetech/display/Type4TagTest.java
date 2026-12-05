package it.bluetech.display;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** L'etichetta letta come la legge un telefono Android o un iPhone: applicazione, CC, lunghezza, messaggio a pezzi. */
public class Type4TagTest {
    private static byte[] hex(String text) {
        String clean = text.replace(" ", "");
        byte[] bytes = new byte[clean.length() / 2];
        for (int i = 0; i < bytes.length; i++)
            bytes[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        return bytes;
    }

    private static byte[] ok(byte[] answer) {
        assertEquals("SW1", (byte) 0x90, answer[answer.length - 2]);
        assertEquals("SW2", 0x00, answer[answer.length - 1]);
        return Arrays.copyOf(answer, answer.length - 2);
    }

    /** Come un lettore NFC Forum: legge il CC, poi NLEN, poi il messaggio a pezzi di MLe byte. */
    private static byte[] readNdef(Type4Tag tag) {
        ok(tag.process(hex("00 A4 04 00 07 D2760000850101 00")));
        ok(tag.process(hex("00 A4 00 0C 02 E103")));
        byte[] cc = ok(tag.process(hex("00 B0 0000 0F")));
        assertEquals(15, cc.length);
        int mle = ((cc[3] & 0xFF) << 8) | (cc[4] & 0xFF);
        assertEquals(0xE104, ((cc[9] & 0xFF) << 8) | (cc[10] & 0xFF));
        ok(tag.process(hex("00 A4 00 0C 02 E104")));
        byte[] nlen = ok(tag.process(hex("00 B0 0000 02")));
        int length = ((nlen[0] & 0xFF) << 8) | (nlen[1] & 0xFF);
        ByteArrayOutputStream message = new ByteArrayOutputStream();
        while (message.size() < length) {
            int offset = 2 + message.size();
            int chunk = Math.min(mle, length - message.size());
            byte[] part = ok(tag.process(new byte[] {0x00, (byte) 0xB0, (byte) (offset >> 8), (byte) offset, (byte) chunk}));
            assertEquals(chunk, part.length);
            message.write(part, 0, part.length);
        }
        return message.toByteArray();
    }

    @Test
    public void A_phone_reads_the_link_in_several_pieces() {
        Type4Tag tag = new Type4Tag();
        String link = "https://scontrini.example.it/s/AbCdEf0123456789?cassa=1&negozio=prova-con-un-link-lungo-quanto-basta";
        tag.setMessage(Type4Tag.uri(link));
        byte[] message = readNdef(tag);
        assertArrayEquals(Type4Tag.uri(link), message);
        // Un record URI breve, unico nel messaggio, con il prefisso https:// abbreviato (0x04).
        assertEquals((byte) 0xD1, message[0]);
        assertEquals(1, message[1]);
        assertEquals(message.length - 4, message[2] & 0xFF);
        assertEquals('U', message[3]);
        assertEquals(0x04, message[4]);
        assertEquals(link.substring("https://".length()), new String(message, 5, message.length - 5, StandardCharsets.UTF_8));
    }

    @Test
    public void The_link_prefixes_are_shortened_as_the_specification_says() {
        assertEquals(0x02, Type4Tag.uri("https://www.example.it")[4]);
        assertEquals(0x01, Type4Tag.uri("http://www.example.it")[4]);
        assertEquals(0x03, Type4Tag.uri("http://192.168.1.20:5080/s/1")[4]);
        assertEquals(0x00, Type4Tag.uri("tel:+390000000")[4]);
    }

    @Test
    public void A_text_carries_its_language_and_utf8() {
        byte[] record = Type4Tag.text("Riquadro 5 di 12 ✓", "it");
        assertEquals('T', record[3]);
        assertEquals(2, record[4]);
        assertEquals("it", new String(record, 5, 2, StandardCharsets.US_ASCII));
        assertEquals("Riquadro 5 di 12 ✓", new String(record, 7, record.length - 7, StandardCharsets.UTF_8));
    }

    @Test
    public void A_long_message_uses_the_long_record_header() {
        StringBuilder link = new StringBuilder("https://example.it/");
        while (link.length() < 400)
            link.append('a');
        byte[] record = Type4Tag.uri(link.toString());
        assertEquals((byte) 0xC1, record[0]);   // MB, ME, niente SR
        int length = ((record[2] & 0xFF) << 24) | ((record[3] & 0xFF) << 16) | ((record[4] & 0xFF) << 8) | (record[5] & 0xFF);
        assertEquals(record.length - 7, length);
        Type4Tag tag = new Type4Tag();
        tag.setMessage(record);
        assertArrayEquals(record, readNdef(tag));
    }

    @Test
    public void An_empty_tag_says_it_has_no_message() {
        Type4Tag tag = new Type4Tag();
        assertEquals(0, readNdef(tag).length);
    }

    @Test
    public void Nothing_is_read_without_selecting_the_ndef_application_and_nothing_is_written() {
        Type4Tag tag = new Type4Tag();
        tag.setMessage(Type4Tag.text("x", "it"));
        assertArrayEquals(Type4Tag.NOT_FOUND, tag.process(hex("00 A4 00 0C 02 E104")));
        assertArrayEquals(Type4Tag.NO_FILE, tag.process(hex("00 B0 0000 02")));
        assertArrayEquals(Type4Tag.NOT_FOUND, tag.process(hex("00 A4 04 00 07 A0000000041010 00")));   // una carta di pagamento
        ok(tag.process(hex("00 A4 04 00 07 D2760000850101 00")));
        assertArrayEquals(Type4Tag.NOT_FOUND, tag.process(hex("00 A4 00 0C 02 E105")));
        ok(tag.process(hex("00 A4 00 0C 02 E104")));
        assertArrayEquals(Type4Tag.READ_ONLY, tag.process(hex("00 D6 0000 02 0000")));
        assertArrayEquals(Type4Tag.WRONG_OFFSET, tag.process(hex("00 B0 0400 02")));
        assertArrayEquals(Type4Tag.UNKNOWN_CLASS, tag.process(hex("80 B0 0000 02")));
        assertArrayEquals(Type4Tag.UNKNOWN_INSTRUCTION, tag.process(hex("00 CA 0000 00")));
        assertArrayEquals(Type4Tag.WRONG_LENGTH, tag.process(hex("00 A4")));
        tag.reset();   // il telefono si è allontanato
        assertArrayEquals(Type4Tag.NO_FILE, tag.process(hex("00 B0 0000 02")));
    }

    @Test
    public void A_message_changed_during_a_reading_does_not_mix_with_the_old_one() {
        Type4Tag tag = new Type4Tag();
        tag.setMessage(Type4Tag.text("Riquadro 1 di 12", "it"));
        ok(tag.process(hex("00 A4 04 00 07 D2760000850101 00")));
        ok(tag.process(hex("00 A4 00 0C 02 E104")));
        byte[] nlen = ok(tag.process(hex("00 B0 0000 02")));
        tag.setMessage(Type4Tag.text("Riquadro 2 di 12 — un testo più lungo", "it"));
        byte[] rest = ok(tag.process(new byte[] {0x00, (byte) 0xB0, 0x00, 0x02, nlen[1]}));
        assertArrayEquals(Type4Tag.text("Riquadro 1 di 12", "it"), rest);
        assertArrayEquals(Type4Tag.text("Riquadro 2 di 12 — un testo più lungo", "it"), readNdef(tag));   // la lettura dopo
    }

    @Test(expected = IllegalArgumentException.class)
    public void A_message_too_big_for_the_file_is_refused() {
        new Type4Tag().setMessage(new byte[Type4Tag.MAX_MESSAGE + 1]);
    }
}
