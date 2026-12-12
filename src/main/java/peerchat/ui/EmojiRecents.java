package peerchat.ui;

import java.util.ArrayList;
import java.util.List;

/** The emoji used most recently, newest first. Kept in the settings table as one line, the emoji separated by spaces. */
final class EmojiRecents {
    static final String KEY = "recentEmoji";
    static final int MAX = 24;

    private final List<String> items = new ArrayList<>();

    /** Reads the stored line; anything that is not an emoji of the built-in set is dropped. */
    static EmojiRecents parse(String stored) {
        EmojiRecents recents = new EmojiRecents();
        if (stored == null) return recents;
        for (String token : stored.strip().split("\\s+")) {
            if (recents.items.size() >= MAX) break;
            if (!token.isEmpty() && Emoji.has(token) && !recents.items.contains(token)) recents.items.add(token);
        }
        return recents;
    }

    String format() {
        return String.join(" ", items);
    }

    List<String> list() {
        return List.copyOf(items);
    }

    /** Puts the emoji at the front. */
    void use(String emoji) {
        if (!Emoji.has(emoji)) return;
        items.remove(emoji);
        items.add(0, emoji);
        while (items.size() > MAX) items.remove(items.size() - 1);
    }
}
