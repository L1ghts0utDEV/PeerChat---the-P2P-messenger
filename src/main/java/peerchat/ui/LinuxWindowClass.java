package peerchat.ui;

import java.awt.Toolkit;
import java.lang.reflect.Field;

/**
 * On Linux with X11 (this includes KDE running through XWayland) the window class decides how the taskbar groups
 * windows and which launcher entry they belong to. Java names it after the main class ("peerchat-Main"), which
 * matches nothing. This sets it to the name used in the {@code .desktop} file ({@code StartupWMClass}).
 *
 * It needs the manifest entry {@code Add-Opens: java.desktop/sun.awt.X11} (the build adds it). If that is missing or
 * the toolkit is a different one, nothing happens and the window simply gets Java's default class.
 */
public final class LinuxWindowClass {
    private LinuxWindowClass() {}

    /** Call before the first window is shown. Returns true if the class name was set. */
    public static boolean apply(String name) {
        try {
            Toolkit toolkit = Toolkit.getDefaultToolkit();
            if (!toolkit.getClass().getName().equals("sun.awt.X11.XToolkit")) return false;
            Field field = toolkit.getClass().getDeclaredField("awtAppClassName");
            field.setAccessible(true);
            field.set(toolkit, name);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }
}
