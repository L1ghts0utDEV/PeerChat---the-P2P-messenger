package peerchat.ui;

import javax.swing.UIManager;
import java.awt.Insets;

/**
 * Sets up the look of the window. FlatLaf (a modern dark Swing look) is used if it is on the classpath, which it
 * is in the normal build; if it is missing, the standard Swing look is used and everything still works.
 */
public final class Look {
    private Look() {}

    private static boolean installed;

    /**
     * Sets how large everything is drawn (1.0 is normal). Call it once at startup, before {@link #install()} and before
     * any window exists. FlatLaf is told as well, so its own parts (text fields, scroll bars, menus) grow with ours.
     */
    public static void setScale(double factor) {
        Theme.setScale(factor);
        if (Math.abs(factor - 1.0) > 0.001) {
            System.setProperty("flatlaf.uiScale", String.valueOf(Theme.scale()));
        }
    }

    public static synchronized void install() {
        if (installed) return;
        installed = true;
        try {
            if (Fonts.loaded()) {
                // FlatLaf's own parts (menus, text fields) use the same font, scaled by FlatLaf itself
                Class.forName("com.formdev.flatlaf.FlatLaf").getMethod("setPreferredFontFamily", String.class)
                        .invoke(null, Fonts.FAMILY);
            }
            Class.forName("com.formdev.flatlaf.FlatDarkLaf").getMethod("setup").invoke(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            // keep the default look
        }

        UIManager.put("Component.arc", 12);
        UIManager.put("Button.arc", 12);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("ScrollBar.width", 12);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.showButtons", false);
        UIManager.put("ScrollBar.track", Theme.BG);
        UIManager.put("ScrollBar.thumb", Theme.DIVIDER);

        UIManager.put("Panel.background", Theme.BG);
        UIManager.put("OptionPane.background", Theme.BG);
        UIManager.put("Viewport.background", Theme.BG);
        UIManager.put("ScrollPane.background", Theme.BG);
        UIManager.put("List.background", Theme.SIDEBAR);
        UIManager.put("TextField.background", Theme.PANEL);
        UIManager.put("TextField.foreground", Theme.TEXT);
        UIManager.put("TextField.caretForeground", Theme.TEXT);
        UIManager.put("TextArea.background", Theme.PANEL);
        UIManager.put("TextArea.foreground", Theme.TEXT);
        UIManager.put("Label.foreground", Theme.TEXT);
        UIManager.put("OptionPane.messageForeground", Theme.TEXT);
        UIManager.put("PopupMenu.background", Theme.PANEL);
        UIManager.put("MenuItem.background", Theme.PANEL);
        UIManager.put("MenuItem.foreground", Theme.TEXT);
        UIManager.put("MenuBar.background", Theme.SIDEBAR);
        UIManager.put("Menu.background", Theme.SIDEBAR);
        UIManager.put("Menu.foreground", Theme.TEXT);
        UIManager.put("Slider.thumbColor", Theme.ACCENT);
        UIManager.put("Slider.trackValueColor", Theme.ACCENT);
        UIManager.put("Slider.trackColor", Theme.DIVIDER);
        UIManager.put("Slider.tickColor", Theme.MUTED);
        UIManager.put("ToolTip.background", Theme.PANEL);
        UIManager.put("ToolTip.foreground", Theme.TEXT);
        UIManager.put("Component.focusColor", Theme.ACCENT);
        UIManager.put("Button.default.background", Theme.ACCENT);
        UIManager.put("Button.default.foreground", java.awt.Color.WHITE);
    }
}
