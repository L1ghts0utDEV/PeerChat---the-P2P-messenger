package peerchat;

import peerchat.app.AppRuntime;
import peerchat.app.SingleInstance;
import peerchat.cli.ConsoleMessageListener;
import peerchat.cli.ConsolePairingListener;
import peerchat.cli.ConsoleShell;
import peerchat.core.AppConfig;
import peerchat.core.Settings;
import peerchat.core.Version;
import peerchat.net.Protocol;
import peerchat.ui.Look;
import peerchat.ui.LinuxWindowClass;
import peerchat.ui.MainWindow;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;

/**
 * Starts PeerChat: the window by default, or the text console with --console (or when there is no screen).
 */
public final class Main {

    public static void main(String[] args) {
        AppConfig config;
        try {
            config = AppConfig.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.err.println(AppConfig.USAGE);
            System.exit(2);
            return;
        }

        boolean useWindow = !config.console() && !GraphicsEnvironment.isHeadless();
        if (useWindow && SingleInstance.ask(config.port(), config.hidden() ? Protocol.LOCAL_PING : Protocol.LOCAL_SHOW)) {
            return; // PeerChat already runs here: it was asked to show its window (a hidden start leaves it alone)
        }
        if (useWindow) {
            System.setProperty("awt.useSystemAAFontSettings", "on");
            System.setProperty("swing.aatext", "true");
            applySavedScale(config);
            LinuxWindowClass.apply("PeerChat");
        }

        AppRuntime runtime;
        try {
            runtime = AppRuntime.start(config);
        } catch (Exception e) {
            String message = "PeerChat could not start: " + e.getMessage();
            System.err.println(message);
            if (Boolean.getBoolean("peerchat.debug")) {
                e.printStackTrace();
            }
            if (useWindow) {
                JOptionPane.showMessageDialog(null, message, "PeerChat", JOptionPane.ERROR_MESSAGE);
            }
            System.exit(1);
            return;
        }

        if (useWindow) {
            Runtime.getRuntime().addShutdownHook(new Thread(runtime::close));
            SwingUtilities.invokeLater(() -> {
                MainWindow window = new MainWindow(runtime);
                if (config.hidden()) window.openHidden();
                else window.open();
            });
        } else {
            runConsole(runtime);
        }
    }

    /**
     * The size chosen in the settings has to be known before the first window is built, so it is read and applied
     * here. (Java itself can only scale in whole steps on Linux, so PeerChat scales its own drawing.)
     */
    private static void applySavedScale(AppConfig config) {
        Look.setScale(Settings.load(config.dataDir()).uiScale());
    }

    private static void runConsole(AppRuntime runtime) {
        var me = runtime.me();
        System.out.println("PeerChat " + Version.CURRENT);
        System.out.println("Device ID   : " + me.deviceId());
        System.out.println("Device name : " + me.deviceName());
        System.out.println("OS          : " + me.os());
        System.out.println("LAN IP      : " + (me.lanIp() != null ? me.lanIp() : "NOT FOUND (no home network connection?)"));
        System.out.println("Port        : " + runtime.port());
        System.out.println("Data folder : " + runtime.config().dataDir());
        System.out.println("Database    : " + runtime.database().file());
        if (runtime.interruptedMessages() > 0) {
            System.out.println("Note: " + runtime.interruptedMessages() + " message(s) were still being sent when PeerChat was last "
                    + "closed; they are marked as not delivered (type retry).");
        }
        System.out.println();

        runtime.events().addPairingListener(new ConsolePairingListener());
        runtime.events().addMessageListener(new ConsoleMessageListener(runtime.peers()));
        Runtime.getRuntime().addShutdownHook(new Thread(runtime::close));
        new ConsoleShell(runtime.config(), me, runtime.peers(), runtime.messages(), runtime.pairing(),
                runtime.messaging()).run();
        runtime.close();
    }
}
