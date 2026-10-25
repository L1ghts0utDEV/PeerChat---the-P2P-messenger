package peerchat.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Small per-device preferences, kept in {@code settings.properties} in the data folder (next to the identity file
 * and the database). Right now there is one setting: how large the window is drawn. It is read once at startup,
 * because the whole window is built with that size.
 *
 * @param uiScalePercent size of the window in percent, {@value #MIN_PERCENT} to {@value #MAX_PERCENT}
 */
public record Settings(int uiScalePercent) {
    public static final int MIN_PERCENT = 80;
    public static final int MAX_PERCENT = 200;
    public static final int DEFAULT_PERCENT = 100;
    public static final String FILE_NAME = "settings.properties";

    private static final String KEY_SCALE = "uiScalePercent";

    public Settings {
        uiScalePercent = Math.max(MIN_PERCENT, Math.min(MAX_PERCENT, uiScalePercent));
    }

    public static Settings defaults() {
        return new Settings(DEFAULT_PERCENT);
    }

    /** The drawing scale as a factor, for example 1.25. */
    public double uiScale() {
        return uiScalePercent / 100.0;
    }

    public Settings withUiScalePercent(int percent) {
        return new Settings(percent);
    }

    /** Reads the settings. A missing, unreadable or damaged file just gives the defaults. */
    public static Settings load(Path dataDir) {
        Path file = dataDir.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) return defaults();
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        } catch (IOException | IllegalArgumentException e) {
            return defaults();
        }
        try {
            return new Settings(Integer.parseInt(properties.getProperty(KEY_SCALE, "").strip()));
        } catch (NumberFormatException e) {
            return defaults();
        }
    }

    /** Writes the settings. The file is replaced in one step, so a crash cannot leave half a file behind. */
    public void save(Path dataDir) throws IOException {
        Files.createDirectories(dataDir);
        Properties properties = new Properties();
        properties.setProperty(KEY_SCALE, String.valueOf(uiScalePercent));
        Path temp = Files.createTempFile(dataDir, "settings", ".tmp");
        try (OutputStream out = Files.newOutputStream(temp)) {
            properties.store(out, "PeerChat settings");
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
        try {
            Files.move(temp, dataDir.resolve(FILE_NAME), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(temp, dataDir.resolve(FILE_NAME), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
