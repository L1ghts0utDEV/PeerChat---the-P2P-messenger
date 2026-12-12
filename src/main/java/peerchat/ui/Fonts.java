package peerchat.ui;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.InputStream;

/**
 * The font of the window: Comic Neue (SIL Open Font License, bundled in the jar, nothing to install). It has the Latin
 * alphabets but no emoji, Cyrillic, Greek or Asian scripts, so text with other characters is drawn with the system's
 * SansSerif instead (see {@link TextRuns}). If the bundled font cannot be loaded, SansSerif is used for everything.
 */
final class Fonts {
    private static final System.Logger LOG = System.getLogger(Fonts.class.getName());
    static final String FAMILY = "Comic Neue";
    /** Indexed by the style: plain, bold, italic, bold italic. */
    private static final String[] FILES = {"ComicNeue-Regular.ttf", "ComicNeue-Bold.ttf", "ComicNeue-Italic.ttf",
            "ComicNeue-BoldItalic.ttf"};
    /** Comic Neue is drawn smaller than most fonts at the same size; this brings it to about the usual reading size. */
    private static final float SIZE_BOOST = 1.08f;
    private static final Font[] FACES = load();

    private Fonts() {}

    private static Font[] load() {
        Font[] faces = new Font[FILES.length];
        try {
            GraphicsEnvironment environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
            for (int i = 0; i < FILES.length; i++) {
                try (InputStream in = Fonts.class.getResourceAsStream("/fonts/" + FILES[i])) {
                    if (in == null) throw new IOException("missing " + FILES[i]);
                    faces[i] = Font.createFont(Font.TRUETYPE_FONT, in);
                }
                // registered by name, because HTML labels and FlatLaf look fonts up by their family name
                environment.registerFont(faces[i]);
            }
            return faces;
        } catch (IOException | FontFormatException | RuntimeException | LinkageError e) {
            LOG.log(System.Logger.Level.WARNING, "The bundled font could not be loaded, using the system font: {0}", e.toString());
            return null;
        }
    }

    /** How much larger than the requested size the window font is drawn (1 if the system font is used). */
    static float sizeFactor() {
        return FACES == null ? 1f : SIZE_BOOST;
    }

    static boolean loaded() {
        return FACES != null;
    }

    /** The window font in this style (Font.PLAIN, BOLD, ITALIC or both) and size. */
    static Font font(int style, float size) {
        if (FACES == null) return system(style, size);
        return FACES[style & 3].deriveFont(size * SIZE_BOOST);
    }

    /** The system's logical SansSerif, which falls back to other fonts for symbols and scripts. */
    static Font system(int style, float size) {
        return new Font(Font.SANS_SERIF, style, 12).deriveFont(style, size);
    }

    /** The system font that matches a window font in style and size. */
    static Font fallbackFor(Font font) {
        boolean ours = font.getFontName().contains(FAMILY);
        return system(styleOf(font), ours ? font.getSize2D() / SIZE_BOOST : font.getSize2D());
    }

    /** The style of a font; a font made from the bold file reports plain, so its name is looked at too. */
    static int styleOf(Font font) {
        String name = font.getFontName();
        int style = font.getStyle();
        if (name.contains("Bold")) style |= Font.BOLD;
        if (name.contains("Italic")) style |= Font.ITALIC;
        return style;
    }

    /** The font if it can show all of the text, otherwise the system font (for whole labels and text fields). */
    static Font forText(Font font, String text) {
        return TextRuns.needsFallback(font, text) ? fallbackFor(font) : font;
    }
}
