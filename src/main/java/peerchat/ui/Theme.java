package peerchat.ui;

import java.awt.Color;
import java.awt.Font;

/** Colours and fonts of the window. Change them here to change the whole look. */
public final class Theme {
    private Theme() {}

    private static volatile float scale = 1f;

    /**
     * How much larger than normal the window is drawn (1.0 is normal). Set once at startup, before any window or
     * any class of this package that keeps a size in a constant is loaded. Everything that is drawn or laid out with a
     * pixel size goes through {@link #px(int)}.
     */
    public static void setScale(double factor) {
        scale = (float) Math.max(0.5, Math.min(3.0, factor));
    }

    public static float scale() {
        return scale;
    }

    /** A size in pixels at normal scale, turned into the size to use now. */
    public static int px(int normalPixels) {
        return Math.round(normalPixels * scale);
    }


    public static final Color BG = new Color(0x13151A);
    public static final Color SIDEBAR = new Color(0x1A1D23);
    public static final Color PANEL = new Color(0x20242B);
    public static final Color DIVIDER = new Color(0x2B3038);
    public static final Color SELECTED = new Color(0x2A3140);
    public static final Color HOVER = new Color(0x22262E);

    public static final Color TEXT = new Color(0xE8EAED);
    public static final Color MUTED = new Color(0x8D95A3);

    public static final Color ACCENT = new Color(0x4C8DFF);
    public static final Color BUBBLE_OUT = new Color(0x2F63D8);
    public static final Color BUBBLE_OUT_FAILED = new Color(0x5C2F36);
    public static final Color BUBBLE_IN = new Color(0x2A2F38);

    public static final Color DANGER = new Color(0xF0625C);
    public static final Color OK = new Color(0x3FB950);
    public static final Color WARN = new Color(0xE3B341);

    private static final Color[] AVATAR_COLORS = {
            new Color(0x4C8DFF), new Color(0x9B6BFF), new Color(0xE0709A),
            new Color(0xE8924A), new Color(0x3FB9A0), new Color(0x7FB93F)};

    /** A stable colour for a name or ID, so that the same device always looks the same. */
    public static Color avatarColor(String key) {
        return AVATAR_COLORS[Math.floorMod(key.hashCode(), AVATAR_COLORS.length)];
    }

    /** The window font: Comic Neue, bundled in the jar (see {@link Fonts}). Text with other characters goes through {@link TextRuns}. */
    public static Font font(int style, float size) {
        return fontPx(style, size * scale);
    }

    /** A font of exactly this size, without the window scale (for sizes that were already scaled). */
    public static Font fontPx(int style, float size) {
        return Fonts.font(style, size);
    }

    /** One or two capital letters for an avatar. An emoji counts as one letter and is kept whole. */
    public static String initials(String name) {
        String trimmed = name.strip();
        if (trimmed.isEmpty()) return "?";
        String[] parts = trimmed.split("[\\s_-]+");
        StringBuilder letters = new StringBuilder();
        int count = 0;
        for (String part : parts) {
            if (part.isEmpty()) continue;
            letters.append(firstClusterUpper(part));
            if (++count == 2) break;
        }
        return letters.length() == 0 ? "?" : letters.toString();
    }

    private static String firstClusterUpper(String part) {
        int[] ends = RichText.clusterEnds(part);
        String cluster = ends.length == 0 ? part : part.substring(0, ends[0]);
        if (cluster.codePointCount(0, cluster.length()) == 1) {
            return new String(Character.toChars(Character.toUpperCase(cluster.codePointAt(0))));
        }
        return cluster.toUpperCase(java.util.Locale.ROOT);
    }
}
