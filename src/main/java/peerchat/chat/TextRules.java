package peerchat.chat;

/** What a message text may look like. The same rules apply when sending and when receiving. */
public final class TextRules {
    private TextRules() {}

    /** Longest message, counted in characters (an emoji counts once). */
    public static final int MAX_CODE_POINTS = 4000;

    /**
     * Cleans a message text: removes control characters except line breaks and tabs, and trims the ends.
     *
     * @throws IllegalArgumentException if nothing is left or the text is too long
     */
    public static String clean(String text) {
        StringBuilder cleaned = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            if (cp == '\n' || cp == '\t' || !Character.isISOControl(cp)) {
                cleaned.appendCodePoint(cp);
            }
        });
        String result = cleaned.toString().strip();
        if (result.isEmpty()) {
            throw new IllegalArgumentException("The message is empty");
        }
        if (result.codePointCount(0, result.length()) > MAX_CODE_POINTS) {
            throw new IllegalArgumentException("The message is longer than " + MAX_CODE_POINTS + " characters");
        }
        return result;
    }
}
