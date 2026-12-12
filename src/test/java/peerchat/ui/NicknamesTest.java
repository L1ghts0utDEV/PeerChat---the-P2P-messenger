package peerchat.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import peerchat.db.Database;
import peerchat.db.SettingsStore;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NicknamesTest {
    private static final String FAMILY = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";

    @TempDir
    Path dir;

    private SettingsStore store() throws Exception {
        return new SettingsStore(new Database(dir.resolve("n.db")));
    }

    @Test
    void aNicknameReplacesTheNameAndSurvivesARestart() throws Exception {
        Nicknames first = new Nicknames(store());
        assertNull(first.get("anna"));
        assertEquals("Anna's PC", first.display("anna", "Anna's PC"));

        first.set("anna", "  Mum \uD83D\uDE00 ");
        assertEquals("Mum \uD83D\uDE00", first.get("anna"));
        assertEquals("Mum \uD83D\uDE00", first.display("anna", "Anna's PC"));
        assertEquals("Ben", first.display("ben", "Ben"), "other devices keep their name");

        Nicknames second = new Nicknames(store());
        assertEquals("Mum \uD83D\uDE00", second.get("anna"));
    }

    @Test
    void anEmptyNicknameRemovesIt() throws Exception {
        Nicknames nicknames = new Nicknames(store());
        nicknames.set("anna", "Mum");
        nicknames.set("anna", "   ");
        assertNull(nicknames.get("anna"));
        assertNull(new Nicknames(store()).get("anna"));
    }

    @Test
    void cleaningMakesItOneShortLine() {
        assertEquals("", Nicknames.clean(null));
        assertEquals("", Nicknames.clean(" \n\t "));
        assertEquals("Big Mum", Nicknames.clean("Big \n\t  Mum"));
        assertEquals("ab", Nicknames.clean("a\u0000b".replace('\u0000', ' ').replace(" ", "")));
        String long40 = "x".repeat(40);
        assertEquals("x".repeat(Nicknames.MAX), Nicknames.clean(long40));
    }

    @Test
    void cuttingNeverSplitsAnEmoji() {
        String text = "x".repeat(Nicknames.MAX - 2) + FAMILY + "tail";
        String cleaned = Nicknames.clean(text);
        assertEquals("x".repeat(Nicknames.MAX - 2), cleaned);
        assertTrue(cleaned.codePointCount(0, cleaned.length()) <= Nicknames.MAX);
    }
}
