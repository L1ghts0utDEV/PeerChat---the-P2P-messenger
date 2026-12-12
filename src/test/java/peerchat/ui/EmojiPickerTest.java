package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class EmojiPickerTest {
    private static final String SMILE = "\uD83D\uDE00";

    @Test
    void startsWithTheFirstCategory() {
        assumeFalse(GraphicsEnvironment.isHeadless());
        EmojiPicker picker = EmojiPicker.create(null, List.of(), emoji -> { });
        assertEquals(Emoji.entries(Emoji.categories().get(0)), picker.shown());
        picker.close();
    }

    @Test
    void recentlyUsedComeFirstWhenThereAreAny() {
        assumeFalse(GraphicsEnvironment.isHeadless());
        EmojiPicker picker = EmojiPicker.create(null, List.of(SMILE, "\u2764\uFE0F"), emoji -> { });
        assertEquals(2, picker.shown().size());
        assertEquals(SMILE, picker.shown().get(0).text());
        picker.close();
    }

    @Test
    void searchFiltersAndEmptyingItGoesBack() {
        assumeFalse(GraphicsEnvironment.isHeadless());
        EmojiPicker picker = EmojiPicker.create(null, List.of(), emoji -> { });
        List<Emoji.Entry> category = picker.shown();
        picker.setSearch("heart");
        assertFalse(picker.shown().isEmpty());
        for (Emoji.Entry entry : picker.shown()) {
            assertTrue((entry.name() + " " + entry.tags()).toLowerCase().contains("heart"), entry.name());
        }
        picker.setSearch("qqqqqq");
        assertTrue(picker.shown().isEmpty());
        picker.setSearch("");
        assertEquals(category, picker.shown());
        picker.close();
    }

    @Test
    void pickingHandsOverTheEmojiAndCloses() {
        assumeFalse(GraphicsEnvironment.isHeadless());
        List<String> picked = new ArrayList<>();
        EmojiPicker picker = EmojiPicker.create(null, List.of(), picked::add);
        String expected = picker.shown().get(3).text();
        picker.pick(3, false);
        assertEquals(List.of(expected), picked);
        assertFalse(picker.isOpen());
        assertTrue(EmojiPicker.justClosed());
    }

    @Test
    void shiftKeepsItOpenForMorePicks() {
        assumeFalse(GraphicsEnvironment.isHeadless());
        List<String> picked = new ArrayList<>();
        EmojiPicker picker = EmojiPicker.create(null, List.of(), picked::add);
        picker.pick(0, true);
        picker.pick(1, true);
        assertEquals(2, picked.size());
        assertTrue(picker.isOpen());
        picker.close();
    }
}
