package peerchat.ui;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The built-in set of about 500 colour emoji. The pictures are Noto Emoji (Google, Apache License 2.0), scaled to
 * 64 x 64 pixels and packed into one sheet ({@code /emoji/noto-64.png}); {@code /emoji/emoji.tsv} lists them in the
 * same order (cell index, code points, category, name, search tags). If the files are missing the set is simply
 * empty and emoji are drawn as text like any other character.
 */
final class Emoji {
    /** Side of one picture on the sheet, in pixels. */
    static final int CELL = 64;
    /** Pictures per row on the sheet. */
    static final int COLUMNS = 24;

    /** One emoji of the set. {@code text} is the string to insert (with the emoji marker U+FE0F where it belongs). */
    record Entry(int index, String text, String category, String name, String tags) {}

    private static final class Holder {
        static final Emoji INSTANCE = load();
    }

    private final Map<String, Entry> byKey;
    private final List<Entry> entries;
    private final List<String> categories;
    private final BufferedImage sheet;
    private final Map<Long, BufferedImage> scaled = Lru.of(300);

    private Emoji(Map<String, Entry> byKey, List<Entry> entries, List<String> categories, BufferedImage sheet) {
        this.byKey = byKey;
        this.entries = entries;
        this.categories = categories;
        this.sheet = sheet;
    }

    /** Loads the set in the background so that the first message with an emoji does not wait for it. */
    static void preload() {
        Thread thread = new Thread(() -> Holder.INSTANCE.entries.size(), "emoji-preload");
        thread.setDaemon(true);
        thread.start();
    }

    static boolean available() {
        return !Holder.INSTANCE.entries.isEmpty();
    }

    /** All emoji of the set in the order of the sheet (that is the order of the picker). */
    static List<Entry> entries() {
        return Holder.INSTANCE.entries;
    }

    /** The categories in the order of the picker. */
    static List<String> categories() {
        return Holder.INSTANCE.categories;
    }

    static List<Entry> entries(String category) {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : Holder.INSTANCE.entries) {
            if (entry.category().equals(category)) result.add(entry);
        }
        return result;
    }

    /**
     * Emoji whose name or search words contain every word of the query, best matches first. A query that is itself
     * an emoji of the set finds just that one.
     */
    static List<Entry> search(String query) {
        String q = query.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return List.of();
        Entry direct = lookup(query.strip());
        if (direct != null) return List.of(direct);
        String[] words = q.split("\\s+");
        List<Entry> best = new ArrayList<>();
        List<Entry> rest = new ArrayList<>();
        for (Entry entry : Holder.INSTANCE.entries) {
            String name = entry.name().toLowerCase(Locale.ROOT);
            String haystack = name + " " + entry.tags().toLowerCase(Locale.ROOT);
            boolean all = true;
            for (String word : words) {
                if (!haystack.contains(word)) {
                    all = false;
                    break;
                }
            }
            if (!all) continue;
            if (name.equals(q) || name.startsWith(q) || (" " + haystack + " ").contains(" " + q + " ")) best.add(entry);
            else rest.add(entry);
        }
        best.addAll(rest);
        return best;
    }

    /** Quick check that lets plain text skip the emoji search: can this text contain an emoji of the set at all? */
    static boolean mayContain(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x203C || c == 0xA9 || c == 0xAE) return true;
        }
        return false;
    }

    /** The code points of the text without U+FE0F, in hex, joined with "-". */
    static String key(String text) {
        StringBuilder key = new StringBuilder();
        text.codePoints().filter(cp -> cp != 0xFE0F).forEach(cp -> {
            if (key.length() > 0) key.append('-');
            key.append(Integer.toHexString(cp));
        });
        return key.toString();
    }

    /**
     * Finds the emoji for one grapheme cluster, or null. A symbol that is text by default (a heart, an arrow, the
     * trademark sign) only becomes a picture when it carries the emoji marker U+FE0F; written without it, or with the
     * text marker U+FE0E, it stays text.
     */
    static Entry lookup(String cluster) {
        Emoji set = Holder.INSTANCE;
        if (set.byKey.isEmpty() || cluster.isEmpty()) return null;
        if (cluster.indexOf('\uFE0E') >= 0) return null;
        boolean marked = cluster.indexOf('\uFE0F') >= 0;
        boolean single = cluster.codePointCount(0, cluster.length()) == 1;
        if (single && !marked && !Character.isEmojiPresentation(cluster.codePointAt(0))) return null;
        return set.byKey.get(key(cluster));
    }

    static boolean has(String cluster) {
        return lookup(cluster) != null;
    }

    /** The picture of the emoji as a square of {@code size} pixels, or null when the sheet is not available. */
    static BufferedImage image(Entry entry, int size) {
        Emoji set = Holder.INSTANCE;
        if (set.sheet == null || size < 1) return null;
        long cacheKey = (long) entry.index() * 4096 + size;
        BufferedImage cached = set.scaled.get(cacheKey);
        if (cached != null) return cached;
        BufferedImage cell = set.sheet.getSubimage(
                (entry.index() % COLUMNS) * CELL, (entry.index() / COLUMNS) * CELL, CELL, CELL);
        BufferedImage result = scale(cell, size);
        set.scaled.put(cacheKey, result);
        return result;
    }

    /** Halves the picture while that still leaves it at least as big as wanted, then does the last step smoothly. */
    private static BufferedImage scale(BufferedImage source, int size) {
        BufferedImage current = source;
        while (current.getWidth() / 2 >= size) {
            current = resample(current, current.getWidth() / 2, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        }
        if (current == source || current.getWidth() != size) {
            current = resample(current, size, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        }
        return current;
    }

    private static BufferedImage resample(BufferedImage source, int size, Object interpolation) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(source, 0, 0, size, size, null);
        g.dispose();
        return out;
    }

    private static Emoji load() {
        try (InputStream tsv = Emoji.class.getResourceAsStream("/emoji/emoji.tsv");
             InputStream png = Emoji.class.getResourceAsStream("/emoji/noto-64.png")) {
            if (tsv == null || png == null) return empty();
            BufferedImage sheet = ImageIO.read(png);
            if (sheet == null) return empty();
            List<Entry> list = new ArrayList<>();
            Map<String, Entry> keys = new HashMap<>();
            Set<String> categories = new LinkedHashSet<>();
            BufferedReader reader = new BufferedReader(new InputStreamReader(tsv, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] fields = line.split("\t", -1);
                if (fields.length < 4) continue;
                int index = Integer.parseInt(fields[0]);
                int row = index / COLUMNS;
                int column = index % COLUMNS;
                if ((row + 1) * CELL > sheet.getHeight() || (column + 1) * CELL > sheet.getWidth()) continue;
                StringBuilder text = new StringBuilder();
                for (String hex : fields[1].split(" ")) text.appendCodePoint(Integer.parseInt(hex, 16));
                Entry entry = new Entry(index, text.toString(), fields[2], fields[3], fields.length > 4 ? fields[4] : "");
                list.add(entry);
                keys.putIfAbsent(key(entry.text()), entry);
                categories.add(entry.category());
            }
            return new Emoji(keys, List.copyOf(list), List.copyOf(categories), sheet);
        } catch (IOException | RuntimeException e) {
            return empty();
        }
    }

    private static Emoji empty() {
        return new Emoji(Map.of(), List.of(), List.of(), null);
    }
}
