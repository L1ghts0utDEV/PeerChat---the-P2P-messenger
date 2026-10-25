package peerchat.ui;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Notifications through the {@code notify-send} program (package libnotify, present on most Linux desktops). The
 * desktop's own notification service draws the pop-up, so on KDE it looks and behaves like every other notification.
 */
final class NotifySendNotifier implements Notifier {
    private static final System.Logger LOG = System.getLogger(NotifySendNotifier.class.getName());
    private static final int SHOW_MILLIS = 8000;
    private static final int PROCESS_TIMEOUT_SECONDS = 5;

    private final Path executable;
    private final String appName;
    private final String iconName;
    private final String desktopEntry;

    NotifySendNotifier(Path executable, String appName, String iconName, String desktopEntry) {
        this.executable = executable;
        this.appName = appName;
        this.iconName = iconName;
        this.desktopEntry = desktopEntry;
    }

    /** Looks for notify-send in the folders of a PATH value. */
    static Optional<Path> find(String pathValue) {
        if (pathValue == null) return Optional.empty();
        for (String folder : pathValue.split(File.pathSeparator)) {
            if (folder.isBlank()) continue;
            Path candidate = Path.of(folder, "notify-send");
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) return Optional.of(candidate);
        }
        return Optional.empty();
    }

    /** The command line. Title and text come after {@code --}, so they can never be taken for options. */
    List<String> command(String title, String body) {
        List<String> command = new ArrayList<>();
        command.add(executable.toString());
        command.add("--app-name=" + appName);
        command.add("--icon=" + iconName);
        command.add("--expire-time=" + SHOW_MILLIS);
        command.add("--hint=string:desktop-entry:" + desktopEntry);
        command.add("--");
        command.add(title);
        command.add(escapeMarkup(body));
        return command;
    }

    /** Many notification services read the text as a little HTML, so a message like "<b>hi</b>" must not be drawn bold. */
    static String escapeMarkup(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override
    public void show(String title, String body) {
        List<String> command = command(title, body);
        Thread.ofVirtual().name("peerchat-notify").start(() -> {
            try {
                Process process = new ProcessBuilder(command)
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
                if (!process.waitFor(PROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (IOException e) {
                LOG.log(System.Logger.Level.DEBUG, "notify-send failed: {0}", e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    @Override
    public String name() {
        return "notify-send";
    }
}
