package peerchat.ui;

/**
 * The hidden way to Ghost Mode: sending the word "secret" written in binary (8 digits per letter) in the chat with
 * yourself opens the Ghost Mode dialog instead of sending a message. Spaces do not matter.
 */
final class SecretMenu {
    private SecretMenu() {}

    /** "secret" as ASCII bits: 01110011 01100101 01100011 01110010 01100101 01110100 */
    private static final String TRIGGER = "011100110110010101100011011100100110010101110100";

    static boolean isTrigger(String text) {
        // every kind of space (also the no-break and zero-width ones that come with copy and paste) is ignored
        return text != null && text.replaceAll("[\\s\\p{Z}\\p{C}]+", "").equals(TRIGGER);
    }
}
