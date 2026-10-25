package peerchat.ui;

import peerchat.app.AppRuntime;
import peerchat.net.PeerClient;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowEvent;
import java.io.IOException;

public class Presence {
    static void check(boolean ok, String what) { Flow.check(ok, what); }

    static void waitFor(java.util.function.BooleanSupplier c, long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        while (!c.getAsBoolean() && System.currentTimeMillis() < end) Thread.sleep(50);
    }

    public static void main(String[] args) throws Exception {
        AppRuntime a = Harness.start("Laptop", 18888), b = Harness.start("Desktop", 18889);
        Harness.pair(a, b);
        a.presence().peerPaired(b.me().deviceId());
        b.presence().peerPaired(a.me().deviceId());
        String aId = a.me().deviceId(), bId = b.me().deviceId();

        MainWindow[] h = new MainWindow[1];
        SwingUtilities.invokeAndWait(() -> { h[0] = new MainWindow(a); h[0].setExitOnClose(false); h[0].frame().setLocation(10, 10); h[0].open(); });
        MainWindow win = h[0];
        waitFor(() -> a.presence().isOnline(bId), 4000);
        check(a.presence().isOnline(bId), "the window's runtime sees the other device online");
        check(b.presence().isOnline(aId), "the other device sees the window's runtime online");
        Thread.sleep(800);
        Harness.shot(win.frame(), "50-online");

        // the other device is minimized -> offline
        b.presence().setWindowActive(false);
        waitFor(() -> !a.presence().isOnline(bId), 4000);
        check(!a.presence().isOnline(bId), "minimized device shows as offline");
        Thread.sleep(500);
        Harness.shot(win.frame(), "51-offline");
        b.presence().setWindowActive(true);
        waitFor(() -> a.presence().isOnline(bId), 4000);
        check(a.presence().isOnline(bId), "restored device is online again");

        // minimizing OUR window tells the other device
        SwingUtilities.invokeAndWait(() -> win.frame().dispatchEvent(new WindowEvent(win.frame(), WindowEvent.WINDOW_STATE_CHANGED, Frame.NORMAL, Frame.ICONIFIED)));
        waitFor(() -> !b.presence().isOnline(aId), 4000);
        check(!b.presence().isOnline(aId), "minimizing the window makes this device offline for the others");
        SwingUtilities.invokeAndWait(() -> win.frame().dispatchEvent(new WindowEvent(win.frame(), WindowEvent.WINDOW_STATE_CHANGED, Frame.ICONIFIED, Frame.NORMAL)));
        waitFor(() -> b.presence().isOnline(aId), 4000);
        check(b.presence().isOnline(aId), "restoring it brings it back");

        // the secret word, typed in the Notes chat, opens Ghost Mode and is not sent as a message
        var select = MainWindow.class.getDeclaredMethod("selectRoom", String.class); select.setAccessible(true);
        var send = MainWindow.class.getDeclaredMethod("sendMessage", String.class); send.setAccessible(true);
        SwingUtilities.invokeAndWait(() -> { try { select.invoke(win, "SELF"); } catch (Exception e) { throw new RuntimeException(e); } });
        int before = a.messages().history("SELF", 50).size();
        SwingUtilities.invokeLater(() -> { try { send.invoke(win, "01110011 01100101 01100011 01110010 01100101 01110100"); } catch (Exception e) { throw new RuntimeException(e); } });
        Thread.sleep(1200);
        Window dlg = Flow.visibleDialog(null);
        check(dlg instanceof JDialog d && "Ghost Mode".equals(d.getTitle()), "the secret word opens the Ghost Mode dialog");
        check(a.messages().history("SELF", 50).size() == before, "nothing was saved as a message");
        Harness.shot(dlg, "52-ghost-off");

        ToggleSwitch toggle = Flow.all((Container) dlg, ToggleSwitch.class).get(0);
        var flip = ToggleSwitch.class.getDeclaredMethod("flip"); flip.setAccessible(true);
        SwingUtilities.invokeAndWait(() -> { try { flip.invoke(toggle); } catch (Exception e) { throw new RuntimeException(e); } });
        Thread.sleep(500);
        check(a.presence().ghostMode(), "switching it on turns Ghost Mode on");
        Harness.shot(dlg, "53-ghost-on");
        waitFor(() -> !b.presence().isOnline(aId), 4000);
        check(!b.presence().isOnline(aId), "the other device now sees us as offline");
        boolean answered = true;
        try { PeerClient.whoAmI("127.0.0.1", a.port(), 500, 1000); } catch (IOException e) { answered = false; }
        check(!answered, "a ghost does not answer WHOAMI (stays out of scans)");
        Harness.closeDialogs();
        Thread.sleep(300);
        Harness.shot(win.frame(), "54-ghost-footer");

        // a message still arrives while in Ghost Mode
        b.messaging().send(aId, "Can you see this?").report().get();
        Thread.sleep(500);
        check(a.messages().history(bId, 50).stream().anyMatch(m -> m.content().equals("Can you see this?")), "messages still arrive in Ghost Mode");
        System.out.println("failures: " + Flow.failures);
        System.exit(Flow.failures);
    }
}
