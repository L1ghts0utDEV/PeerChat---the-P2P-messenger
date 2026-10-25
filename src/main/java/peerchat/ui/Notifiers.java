package peerchat.ui;

import java.awt.Image;
import java.util.Optional;

/** Chooses the best way to show desktop notifications on this system. */
final class Notifiers {
    private Notifiers() {}

    static final String APP_NAME = "PeerChat";
    static final String ICON_NAME = "peerchat";
    static final String DESKTOP_ENTRY = "peerchat";

    /** notify-send where it exists, otherwise the system tray, otherwise nothing. */
    static Optional<Notifier> choose(Image trayImage) {
        Optional<Notifier> viaProgram = NotifySendNotifier.find(System.getenv("PATH"))
                .map(path -> new NotifySendNotifier(path, APP_NAME, ICON_NAME, DESKTOP_ENTRY));
        if (viaProgram.isPresent()) return viaProgram;
        if (trayImage != null && TrayNotifier.supported()) return Optional.of(new TrayNotifier(trayImage));
        return Optional.empty();
    }
}
