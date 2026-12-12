package peerchat.ui;

/** Tries the desktop's own tray protocol first and Java's built-in tray if that is not there. */
final class ChainedTray implements Tray {
    private final Tray primary;
    private final Tray fallback;
    private Tray active;

    ChainedTray(Tray primary, Tray fallback) {
        this.primary = primary;
        this.fallback = fallback;
    }

    @Override
    public synchronized boolean available() {
        return active != null || primary.available() || (fallback != null && fallback.available());
    }

    @Override
    public synchronized boolean ensure() {
        if (active != null) return true;
        if (primary.ensure()) {
            active = primary;
            return true;
        }
        if (fallback != null && fallback.ensure()) {
            active = fallback;
            return true;
        }
        return false;
    }

    @Override
    public synchronized void setToolTip(String text) {
        primary.setToolTip(text);
        if (fallback != null) fallback.setToolTip(text);
    }

    @Override
    public synchronized void showMessage(String title, String body) {
        if (active != null) active.showMessage(title, body);
    }

    @Override
    public synchronized void close() {
        primary.close();
        if (fallback != null) fallback.close();
        active = null;
    }
}
