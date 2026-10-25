package peerchat.ui;

import peerchat.app.AppRuntime;
import javax.swing.*;
import java.awt.*;

public class Composer {
    public static void main(String[] args) throws Exception {
        AppRuntime a = Harness.start("Laptop", 18888);
        MainWindow[] h = new MainWindow[1];
        SwingUtilities.invokeAndWait(() -> { h[0] = new MainWindow(a); h[0].setExitOnClose(false); h[0].frame().setLocation(10, 10); h[0].open(); });
        Thread.sleep(1000);
        var select = MainWindow.class.getDeclaredMethod("selectRoom", String.class); select.setAccessible(true);
        SwingUtilities.invokeAndWait(() -> { try { select.invoke(h[0], "SELF"); } catch (Exception e) { throw new RuntimeException(e); } });
        Thread.sleep(500);
        for (String text : new String[] {"01110011 01100101 01100011 01110010 01100101 01110100", "011100110110010101100011011100100110010101110100"}) {
            int before = a.messages().history("SELF", 50).size();
            JTextArea input = Flow.all(h[0].frame(), JTextArea.class).get(0);
            SwingUtilities.invokeLater(() -> { input.setText(text); input.getActionMap().get("send").actionPerformed(new java.awt.event.ActionEvent(input, 0, "send")); });
            Thread.sleep(1200);
            Window dlg = Flow.visibleDialog(null);
            boolean opened = dlg instanceof JDialog d && "Ghost Mode".equals(d.getTitle());
            int after = a.messages().history("SELF", 50).size();
            System.out.println((text.contains(" ") ? "with spaces   " : "without spaces") + " -> dialog opened: " + opened + ", messages saved: " + (after - before) + ", input actions: " + java.util.Arrays.toString(input.getActionMap().keys()).length());
            Harness.closeDialogs();
        }
        System.exit(0);
    }
}
