package peerchat.ui;

/** Shows a pop-up on the desktop. Implementations never throw: if it does not work, nothing is shown. */
interface Notifier extends AutoCloseable {
    void show(String title, String body);

    /** Short name for the diagnostics, such as "notify-send" or "tray". */
    String name();

    @Override
    default void close() {}
}
