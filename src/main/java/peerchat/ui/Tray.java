package peerchat.ui;

/** The icon in the system tray. A small interface so the window can be tested without a real tray. */
interface Tray extends AutoCloseable {
    /** True if this system has a tray that can show the icon (checked without showing anything). */
    boolean available();

    /** Makes sure the icon is there. Returns false if this system has no usable tray. */
    boolean ensure();

    void setToolTip(String text);

    /** A pop-up next to the icon. Does nothing if the icon could not be shown. */
    void showMessage(String title, String body);

    @Override
    void close();
}
