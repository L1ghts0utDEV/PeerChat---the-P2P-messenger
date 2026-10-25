package peerchat.ui;

import peerchat.app.AppRuntime;
import peerchat.core.AppConfig;
import peerchat.core.OsType;
import peerchat.net.PeerInfo;
import peerchat.pairing.PairRequest;
import peerchat.pairing.PairResult;
import peerchat.pairing.PairingAttempt;

import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.*;

public class Harness {
    static AppRuntime start(String name, int port) throws Exception {
        Path dir = Path.of("/tmp/hh-" + name.toLowerCase());
        if (Files.exists(dir)) try (var s = Files.walk(dir)) { s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        return AppRuntime.start(AppConfig.parse(new String[]{"--port", "" + port, "--data-dir", dir.toString(), "--name", name}));
    }

    static void pair(AppRuntime requester, AppRuntime responder) throws Exception {
        BlockingQueue<PairRequest> q = new LinkedBlockingQueue<>();
        responder.events().addPairingListener(new peerchat.pairing.PairingListener() {
            @Override public void onPairRequest(PairRequest r) { q.add(r); }
        });
        PairingAttempt a = requester.pairing().begin("127.0.0.1", responder.port());
        PairRequest r = q.poll(3, TimeUnit.SECONDS);
        if (!a.checkCode(r.code()) || a.complete() != PairResult.PAIRED) throw new IllegalStateException("pairing failed");
    }

    static void shot(Window w, String name) throws Exception {
        Rectangle b = w.getBounds();
        BufferedImage img = new Robot().createScreenCapture(b);
        ImageIO.write(img, "png", new File("/tmp/shots/" + name + ".png"));
        System.out.println("shot " + name + " " + b.width + "x" + b.height);
    }

    static void closeDialogs() throws Exception {
        SwingUtilities.invokeAndWait(() -> { for (Window w : Window.getWindows()) if (w instanceof JDialog d && d.isVisible()) d.dispose(); });
        Thread.sleep(300);
    }

    static void select(MainWindow win, String room) throws Exception {
        var m = MainWindow.class.getDeclaredMethod("selectRoom", String.class);
        m.setAccessible(true);
        SwingUtilities.invokeAndWait(() -> { try { m.invoke(win, room); } catch (Exception e) { throw new RuntimeException(e); } });
        Thread.sleep(700);
    }

    public static void main(String[] args) throws Exception {
        if (System.getProperty("hh.scale") != null) Look.setScale(Double.parseDouble(System.getProperty("hh.scale")));
        AppRuntime a = start("Laptop", 18888), b = start("Desktop", 18889), c = start("Tablet", 18890);
        pair(a, b); pair(a, c);
        String bId = b.me().deviceId(), cId = c.me().deviceId();
        b.messaging().send(peerchat.chat.Rooms.SELF, "ignore").report().get();
        b.messaging().send(a.me().deviceId(), "Hey, are you coming to dinner tonight?").report().get();
        Thread.sleep(50);
        a.messaging().send(bId, "Yes! Leaving in ten minutes. Should I bring dessert?").report().get();
        b.messaging().send(a.me().deviceId(), "Please do. And if you pass the shop, we are out of milk, bread, and the good coffee. Also, could you check whether the printer still works? I tried it yesterday and it kept saying the paper was jammed, but there was no paper in it at all.").report().get();
        a.messaging().send(peerchat.chat.Rooms.SELF, "Buy milk, bread, coffee").report().get();
        a.messaging().send(peerchat.chat.Rooms.EVERYONE, "Dinner is at seven, see you all there").report().get();

        MainWindow[] holder = new MainWindow[1];
        SwingUtilities.invokeAndWait(() -> { holder[0] = new MainWindow(a); holder[0].setExitOnClose(false); holder[0].frame().setLocation(20, 20); holder[0].open(); });
        MainWindow win = holder[0];
        Thread.sleep(2000);
        c.messaging().send(peerchat.chat.Rooms.EVERYONE, "I will be a bit late, start without me").report().get();
        Thread.sleep(800);
        shot(win.frame(), "01-main-chat");
        select(win, "EVERYONE"); shot(win.frame(), "02-everyone");
        select(win, "SELF"); shot(win.frame(), "03-notes");
        c.close();
        var h = a.messaging().send(cId, "Are you still there?");
        System.out.println("report: " + h.report().get(30, TimeUnit.SECONDS).status());
        select(win, cId); shot(win.frame(), "04-failed");

        // welcome page: a device without any pairing
        AppRuntime d = start("Phone", 18891);
        MainWindow[] w2 = new MainWindow[1];
        SwingUtilities.invokeAndWait(() -> { w2[0] = new MainWindow(d); w2[0].setExitOnClose(false); w2[0].frame().setLocation(40, 40); w2[0].open(); });
        Thread.sleep(1500);
        shot(w2[0].frame(), "05-welcome");

        // add-device dialog with injected scan results
        PeerInfo p1 = new PeerInfo(bId, "Desktop", OsType.LINUX, "192.168.178.58", 1);
        PeerInfo p2 = new PeerInfo("5b0f2f7a-1c2d-4e3f-8a9b-0c1d2e3f4a5b", "Anna's Laptop", OsType.WINDOWS, "192.168.178.77", 1);
        PeerInfo p3 = new PeerInfo("6c1a3a8b-2d3e-4f40-9b0c-1d2e3f4a5b6c", "Pixel 8", OsType.ANDROID, "192.168.178.91", 1);
        AddDeviceDialog add = new AddDeviceDialog(win.frame(), a, found -> {
            try { Thread.sleep(500); found.accept(p3); Thread.sleep(400); found.accept(p1); Thread.sleep(2500); found.accept(p2); Thread.sleep(300); } catch (InterruptedException e) { }
            return List.of(p1, p2, p3);
        }, id -> { });
        SwingUtilities.invokeLater(add::open);
        Thread.sleep(1500);
        Window dlg = null; for (Window w : Window.getWindows()) if (w instanceof JDialog j && j.isVisible()) dlg = w;
        shot(dlg, "06-add-scanning");
        Thread.sleep(3500);
        shot(dlg, "07-add-done");
        closeDialogs();
        AddDeviceDialog empty = new AddDeviceDialog(win.frame(), a, found -> List.of(), id -> { });
        SwingUtilities.invokeLater(empty::open);
        Thread.sleep(1500);
        for (Window w : Window.getWindows()) if (w instanceof JDialog j && j.isVisible()) dlg = w;
        shot(dlg, "08-add-empty");
        closeDialogs();

        // enter-code dialog
        AppRuntime e = start("Kitchen", 18892);
        PairingAttempt attempt = a.pairing().begin("127.0.0.1", e.port());
        SwingUtilities.invokeLater(() -> new EnterCodeDialog(win.frame(), attempt).setVisible(true));
        Thread.sleep(1500);
        for (Window w : Window.getWindows()) if (w instanceof JDialog j && j.isVisible()) dlg = w;
        shot(dlg, "09-enter-code");
        closeDialogs();

        // incoming request
        PairRequest req = new PairRequest(p2, "482913", Instant.now().plusSeconds(105));
        SwingUtilities.invokeAndWait(() -> new IncomingPairDialog(win.frame(), req, () -> { }).open());
        Thread.sleep(1200);
        for (Window w : Window.getWindows()) if (w instanceof JDialog j && j.isVisible()) dlg = w;
        shot(dlg, "10-incoming");
        closeDialogs();

        // diagnostics
        SwingUtilities.invokeLater(() -> new DiagnosticsDialog(win.frame(), a).open());
        Thread.sleep(1500);
        for (Window w : Window.getWindows()) if (w instanceof JDialog j && j.isVisible()) dlg = w;
        shot(dlg, "11-diagnostics");
        closeDialogs();
        System.exit(0);
    }
}
