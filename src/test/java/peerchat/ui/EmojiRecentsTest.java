package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiRecentsTest {
    private static final String SMILE = "\uD83D\uDE00";
    private static final String THUMB = "\uD83D\uDC4D";
    private static final String HEART = "\u2764\uFE0F";

    @Test
    void newestComesFirstAndNothingIsTwice() {
        EmojiRecents recents = new EmojiRecents();
        recents.use(SMILE);
        recents.use(THUMB);
        recents.use(SMILE);
        assertEquals(List.of(SMILE, THUMB), recents.list());
    }

    @Test
    void keepsAtMostTheLimit() {
        EmojiRecents recents = new EmojiRecents();
        List<Emoji.Entry> all = Emoji.entries();
        for (int i = 0; i < EmojiRecents.MAX + 10; i++) recents.use(all.get(i).text());
        assertEquals(EmojiRecents.MAX, recents.list().size());
        assertEquals(all.get(EmojiRecents.MAX + 9).text(), recents.list().get(0));
    }

    @Test
    void whatIsNotInTheSetIsIgnored() {
        EmojiRecents recents = new EmojiRecents();
        recents.use("a");
        recents.use("\uD83D\uDC4D\uD83C\uDFFD");
        assertTrue(recents.list().isEmpty());
        assertEquals(List.of(SMILE, HEART), EmojiRecents.parse(SMILE + " abc " + HEART + " " + SMILE + " \uD83D\uDC4D\uD83C\uDFFD").list());
    }

    @Test
    void formatAndParseAgree() {
        EmojiRecents recents = new EmojiRecents();
        recents.use(HEART);
        recents.use(THUMB);
        recents.use(SMILE);
        assertEquals(recents.list(), EmojiRecents.parse(recents.format()).list());
        assertTrue(EmojiRecents.parse(null).list().isEmpty());
        assertTrue(EmojiRecents.parse("   ").list().isEmpty());
    }
}
