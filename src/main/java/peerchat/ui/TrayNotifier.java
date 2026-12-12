package peerchat.ui;

/** Notifications as pop-ups from the tray icon (Windows, macOS and desktops without notify-send). */
final class TrayNotifier implements Notifier {
    private final Tray tray;

    TrayNotifier(Tray tray) {
        this.tray = tray;
    }

    @Override
    public void show(String title, String body) {
        if (tray.ensure()) tray.showMessage(title, body);
    }

    @Override
    public String name() {
        return "tray";
    }
}
