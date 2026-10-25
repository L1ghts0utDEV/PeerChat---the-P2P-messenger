package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecretMenuTest {
    private static String bits(String text, String separator) {
        StringBuilder out = new StringBuilder();
        for (byte b : text.getBytes(StandardCharsets.US_ASCII)) {
            if (out.length() > 0) out.append(separator);
            out.append(String.format("%8s", Integer.toBinaryString(b & 0xFF)).replace(' ', '0'));
        }
        return out.toString();
    }

    @Test
    void theWordSecretInBinaryOpensTheMenuWithOrWithoutSpaces() {
        assertEquals("01110011 01100101 01100011 01110010 01100101 01110100", bits("secret", " "));
        assertTrue(SecretMenu.isTrigger(bits("secret", " ")));
        assertTrue(SecretMenu.isTrigger(bits("secret", "")));
        assertTrue(SecretMenu.isTrigger("  " + bits("secret", "  ") + "\n"));
        assertTrue(SecretMenu.isTrigger(bits("secret", "\n")));
    }

    @Test
    void oddSpacesFromCopyAndPasteDoNotMatter() {
        String nbsp = "\u00A0";
        String zeroWidth = "\u200B";
        assertTrue(SecretMenu.isTrigger(bits("secret", nbsp)));
        assertTrue(SecretMenu.isTrigger(bits("secret", "\u2009"))); // thin space
        assertTrue(SecretMenu.isTrigger(bits("secret", " " + zeroWidth)));
        assertTrue(SecretMenu.isTrigger("\uFEFF" + bits("secret", " ")));
    }

    @Test
    void anythingElseIsAnOrdinaryMessage() {
        assertFalse(SecretMenu.isTrigger("secret"));
        assertFalse(SecretMenu.isTrigger(""));
        assertFalse(SecretMenu.isTrigger(null));
        assertFalse(SecretMenu.isTrigger(bits("secrets", " ")));
        assertFalse(SecretMenu.isTrigger(bits("secre", " ")));
        assertFalse(SecretMenu.isTrigger(bits("secret", " ") + " hello"));
        assertFalse(SecretMenu.isTrigger("hello " + bits("secret", " ")));
        assertFalse(SecretMenu.isTrigger(bits("Secret", " ")));
    }
}
