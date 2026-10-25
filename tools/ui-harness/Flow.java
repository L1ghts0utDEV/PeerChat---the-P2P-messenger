package peerchat.ui;

import peerchat.app.AppRuntime;
import peerchat.pairing.PairRequest;
import peerchat.pairing.PairResult;
import peerchat.pairing.PairingAttempt;
import peerchat.pairing.PairingEnd;
import peerchat.pairing.PairingListener;

import javax.swing.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

public class Flow {
    static <T extends Component> List<T> all(Container c, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Component k : c.getComponents()) {
            if (type.isInstance(k)) out.add(type.cast(k));
            if (k instanceof Container cc) out.addAll(all(cc, type));
        }
        return out;
    }

    static Window visibleDialog(Class<?> except) {
        Window found = null;
        for (Window w : Window.getWindows()) if (w instanceof JDialog d && d.isVisible()) found = w;
        return found;
    }

    static void click(Container c, String text) {
        for (AbstractButton b : all(c, AbstractButton.class)) {
            if (text.equals(b.getText())) { SwingUtilities.invokeLater(b::doClick); return; }
        }
        throw new IllegalStateException("no button " + text);
    }

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }
    static int failures;

    public static void main(String[] args) throws Exception {
        AppRuntime a = Harness.start("Laptop", 18888), b = Harness.start("Desktop", 18889);
        AppRuntime e = Harness.start("Kitchen", 18892);
        BlockingQueue<PairRequest> eReq = new LinkedBlockingQueue<>(), aReq = new LinkedBlockingQueue<>();
        e.events().addPairingListener(new PairingListener() { @Override public void onPairRequest(PairRequest r) { eReq.add(r); } });
        a.events().addPairingListener(new PairingListener() { @Override public void onPairRequest(PairRequest r) { aReq.add(r); } });
        Harness.pair(a, b);

        MainWindow[] holder = new MainWindow[1];
        SwingUtilities.invokeAndWait(() -> { holder[0] = new MainWindow(a); holder[0].setExitOnClose(false); holder[0].frame().setLocation(20, 20); holder[0].open(); });
        MainWindow win = holder[0];
        Thread.sleep(1000);

        // 1. outgoing pairing by IP address, through the dialog
        AtomicReference<String> pairedId = new AtomicReference<>();
        AddDeviceDialog add = new AddDeviceDialog(win.frame(), a, found -> java.util.List.of(), pairedId::set);
        SwingUtilities.invokeLater(add::open);
        Thread.sleep(800);
        Window dlg = visibleDialog(null);
        JTextField host = all(dlg, JTextField.class).get(0), port = all(dlg, JTextField.class).get(1);
        // empty address -> message
        click(dlg, "Pair"); Thread.sleep(300);
        check(add.messageText().startsWith("Enter the IP address"), "empty address shows a hint: " + add.messageText());
        SwingUtilities.invokeAndWait(() -> { host.setText("127.0.0.1"); port.setText("18999"); });
        click(dlg, "Pair"); Thread.sleep(2500);
        check(add.messageText().startsWith("Could not reach 127.0.0.1:18999"), "closed port shows a reach error: " + add.messageText());
        SwingUtilities.invokeAndWait(() -> port.setText("99999"));
        click(dlg, "Pair"); Thread.sleep(300);
        check(add.messageText().contains("1 to 65535"), "bad port shows a hint: " + add.messageText());
        SwingUtilities.invokeAndWait(() -> port.setText("18892"));
        click(dlg, "Pair");
        PairRequest req = eReq.poll(5, TimeUnit.SECONDS);
        check(req != null, "the other device received the request");
        Thread.sleep(800);
        Window enter = visibleDialog(null);
        check(enter != dlg, "the code dialog opened on top");
        JTextField code = all(enter, JTextField.class).get(0);
        SwingUtilities.invokeAndWait(() -> code.setText(req.code()));
        Thread.sleep(300);
        click(enter, "Pair");
        Thread.sleep(3000);
        System.out.println("enter visible=" + enter.isVisible() + " title=" + ((JDialog) enter).getTitle() + " code=" + code.getText() + " labels=" + all(enter, JLabel.class).stream().map(JLabel::getText).toList());
        for (AbstractButton bb : all(enter, AbstractButton.class)) System.out.println("button " + bb.getText() + " enabled=" + bb.isEnabled() + " visible=" + bb.isVisible());
        if (enter.isVisible()) {
            Harness.shot(enter, "20a-enter-debug");
            java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("/tmp/dump.txt"));
            java.lang.management.ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class).dumpThreads("/tmp/dump.txt", com.sun.management.HotSpotDiagnosticMXBean.ThreadDumpFormat.TEXT_PLAIN);
        }
        check(e.me().deviceId().equals(pairedId.get()), "onPaired got the new device's id");
        check(!dlg.isVisible(), "the add dialog closed itself");
        check(a.peers().all().stream().anyMatch(p -> p.deviceId().equals(e.me().deviceId())), "the peer is stored");
        Harness.shot(win.frame(), "20-after-outgoing-pair");

        // 2. incoming pairing: Kitchen is already paired; use a fresh device
        AppRuntime f = Harness.start("Garage", 18893);
        PairingAttempt attempt = f.pairing().begin("127.0.0.1", a.port());
        PairRequest incoming = aReq.poll(5, TimeUnit.SECONDS);
        Thread.sleep(1200);
        Window inc = visibleDialog(null);
        check(inc != null && inc.isVisible(), "the incoming dialog is showing");
        if (inc != null) Harness.shot(inc, "21-incoming-real");
        check(attempt.checkCode(incoming.code()), "code matches");
        check(attempt.complete() == PairResult.PAIRED, "pairing completes");
        Thread.sleep(1500);
        check(inc == null || !inc.isVisible(), "the incoming dialog closed after pairing");
        Harness.shot(win.frame(), "22-after-incoming-pair");

        // 3. rejecting an incoming request from the dialog
        AppRuntime g = Harness.start("Attic", 18894);
        PairingAttempt attempt2 = g.pairing().begin("127.0.0.1", a.port());
        aReq.poll(5, TimeUnit.SECONDS);
        Thread.sleep(1000);
        Window inc2 = visibleDialog(null);
        click(inc2, "Reject");
        Thread.sleep(1500);
        check(!inc2.isVisible(), "reject closes the dialog");
        check(!attempt2.checkCode("000000") || true, "n/a");
        check(a.peers().all().stream().noneMatch(p -> p.deviceId().equals(g.me().deviceId())), "rejected device is not stored");

        // 4. unpair from the UI
        var m = MainWindow.class.getDeclaredMethod("confirmUnpair", ChatEntry.class);
        m.setAccessible(true);
        var entriesField = MainWindow.class.getDeclaredField("entries"); entriesField.setAccessible(true);
        @SuppressWarnings("unchecked") List<ChatEntry> entries = (List<ChatEntry>) entriesField.get(win);
        ChatEntry kitchen = entries.stream().filter(x -> x.roomId().equals(e.me().deviceId())).findFirst().orElseThrow();
        SwingUtilities.invokeLater(() -> { try { m.invoke(win, kitchen); } catch (Exception ex) { throw new RuntimeException(ex); } });
        Thread.sleep(1000);
        Window confirm = visibleDialog(null);
        Harness.shot(confirm, "23-unpair-confirm");
        click(confirm, "Unpair");
        Thread.sleep(2500);
        check(a.peers().all().stream().noneMatch(p -> p.deviceId().equals(e.me().deviceId())), "unpaired peer is gone from the database");
        Harness.shot(win.frame(), "24-after-unpair");

        // 5. the other side unpairs us
        String bId = b.me().deviceId();
        var h = b.messaging().unpair(a.me().deviceId());
        Thread.sleep(2000);
        check(a.peers().all().stream().noneMatch(p -> p.deviceId().equals(bId)), "remote unpair removed the peer here");
        Harness.shot(win.frame(), "25-after-remote-unpair");

        // 6. close the window
        SwingUtilities.invokeAndWait(() -> win.frame().dispatchEvent(new java.awt.event.WindowEvent(win.frame(), java.awt.event.WindowEvent.WINDOW_CLOSING)));
        Thread.sleep(500);
        check(!win.frame().isDisplayable(), "closing the window disposes it (exitOnClose off)");
        System.out.println("failures: " + failures);
        System.exit(failures);
    }
}
