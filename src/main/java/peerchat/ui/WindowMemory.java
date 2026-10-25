package peerchat.ui;

import peerchat.db.SettingsStore;

import java.awt.Rectangle;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Remembers where the window was and how large, so it opens the same way next time. It is kept in the settings
 * table as {@code x,y,width,height,maximized}. A saved position is only used if the window would still be clearly
 * visible on one of the screens that exist now (a monitor may have been unplugged since).
 */
final class WindowMemory {
    private WindowMemory() {}

    static final String KEY = "window";
    private static final int MIN_VISIBLE_WIDTH = 200;
    private static final int MIN_VISIBLE_HEIGHT = 100;

    /** Normal (not maximized) position and size, and whether the window was maximized. */
    record Saved(Rectangle bounds, boolean maximized) {}

    static String format(Saved saved) {
        Rectangle b = saved.bounds();
        return b.x + "," + b.y + "," + b.width + "," + b.height + "," + (saved.maximized() ? 1 : 0);
    }

    static Optional<Saved> parse(String text) {
        if (text == null) return Optional.empty();
        String[] parts = text.strip().split(",");
        if (parts.length != 5) return Optional.empty();
        try {
            int x = Integer.parseInt(parts[0].strip());
            int y = Integer.parseInt(parts[1].strip());
            int width = Integer.parseInt(parts[2].strip());
            int height = Integer.parseInt(parts[3].strip());
            int maximized = Integer.parseInt(parts[4].strip());
            if (width <= 0 || height <= 0 || width > 20000 || height > 20000) return Optional.empty();
            if (maximized != 0 && maximized != 1) return Optional.empty();
            return Optional.of(new Saved(new Rectangle(x, y, width, height), maximized == 1));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** True if enough of the window would be on one of the screens to grab and use it. */
    static boolean visible(Rectangle bounds, List<Rectangle> screens) {
        for (Rectangle screen : screens) {
            Rectangle overlap = bounds.intersection(screen);
            if (overlap.width >= MIN_VISIBLE_WIDTH && overlap.height >= MIN_VISIBLE_HEIGHT) return true;
        }
        return false;
    }

    /** The saved state, or empty if nothing usable was saved or it would not be visible on any screen now. */
    static Optional<Saved> load(SettingsStore store, List<Rectangle> screens) {
        try {
            return store.get(KEY).flatMap(WindowMemory::parse).filter(saved -> visible(saved.bounds(), screens));
        } catch (SQLException e) {
            return Optional.empty();
        }
    }

    static void save(SettingsStore store, Saved saved) {
        try {
            store.put(KEY, format(saved));
        } catch (SQLException e) {
            // not important enough to disturb the user
        }
    }
}
