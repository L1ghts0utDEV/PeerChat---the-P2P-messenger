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
 * and the database). The size of the window is read once at startup, because the whole window is built with that size.
 *
 * @param uiScalePercent  size of the window in percent, {@value #MIN_PERCENT} to {@value #MAX_PERCENT}
 * @param runInBackground true if closing the window keeps PeerChat running in the tray (where there is a tray)
 */
public record Settings(int uiScalePercent, boolean runInBackground) {
    public static final int MIN_PERCENT = 80;
    public static final int MAX_PERCENT = 200;
    public static final int DEFAULT_PERCENT = 100;
    public static final String FILE_NAME = "settings.properties";

    private static final String KEY_SCALE = "uiScalePercent";
    private static final String KEY_BACKGROUND = "runInBackground";

    public Settings {
        uiScalePercent = Math.max(MIN_PERCENT, Math.min(MAX_PERCENT, uiScalePercent));
    }

    public Settings(int uiScalePercent) {
        this(uiScalePercent, true);
    }

    public static Settings defaults() {
        return new Settings(DEFAULT_PERCENT, true);
    }

    /** The drawing scale as a factor, for example 1.25. */
    public double uiScale() {
        return uiScalePercent / 100.0;
    }

    public Settings withUiScalePercent(int percent) {
        return new Settings(percent, runInBackground);
    }

    public Settings withRunInBackground(boolean on) {
        return new Settings(uiScalePercent, on);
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
        int scale = DEFAULT_PERCENT;
        try {
            scale = Integer.parseInt(properties.getProperty(KEY_SCALE, "").strip());
        } catch (NumberFormatException e) {
            // keep the default size; the other settings are still read
        }
        boolean background = !"false".equalsIgnoreCase(properties.getProperty(KEY_BACKGROUND, "").strip());
        return new Settings(scale, background);
    }

    /** Writes the settings. The file is replaced in one step, so a crash cannot leave half a file behind. */
    public void save(Path dataDir) throws IOException {
        Files.createDirectories(dataDir);
        Properties properties = new Properties();
        properties.setProperty(KEY_SCALE, String.valueOf(uiScalePercent));
        properties.setProperty(KEY_BACKGROUND, String.valueOf(runInBackground));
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
