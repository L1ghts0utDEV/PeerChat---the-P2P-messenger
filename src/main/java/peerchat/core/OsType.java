package peerchat.core;

import java.util.Locale;

/** The operating systems PeerChat devices can run on. The name travels over the network as text. */
public enum OsType {
    WINDOWS, LINUX, MACOS, ANDROID, UNKNOWN;

    /** Detects the OS this JVM is running on. */
    public static OsType detect() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        // "darwin" contains "win", so macOS has to be checked first
        if (os.contains("mac") || os.contains("darwin")) return MACOS;
        if (os.contains("win")) return WINDOWS;
        if (os.contains("nux") || os.contains("nix")) return LINUX;
        return UNKNOWN;
    }

    /** Parses a value received from another device. Never throws; unknown text becomes UNKNOWN. */
    public static OsType parse(String text) {
        if (text == null) return UNKNOWN;
        try {
            return valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return UNKNOWN;
        }
    }
}
