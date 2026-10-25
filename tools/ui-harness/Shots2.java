package peerchat.ui;

import peerchat.app.AppRuntime;
import javax.swing.*;
import java.awt.*;
import java.util.*;
import java.util.List;

public class Shots2 {
    static RoundedButton findMenuButton(Container c) {
        for (RoundedButton b : Flow.all(c, RoundedButton.class)) if ("Menu".equals(b.getToolTipText())) return b;
        throw new IllegalStateException("no menu button");
    }
    static void root(String name) throws Exception {
        new ProcessBuilder("import", "-window", "root", "/tmp/shots/" + name + ".png").inheritIO().start().waitFor();
    }
    public static void main(String[] args) throws Exception {
        String tag = args[0];
        if (args.length > 1) Look.setScale(Double.parseDouble(args[1]));
        AppRuntime a = Harness.start("Laptop", 18888), b = Harness.start("Desktop", 18889);
        Harness.pair(a, b);
        b.messaging().send(a.me().deviceId(), "Hey, are you coming to dinner tonight?").report().get();
        a.messaging().send(b.me().deviceId(), "Yes! Leaving in ten minutes.").report().get();
        MainWindow[] h = new MainWindow[1];
        SwingUtilities.invokeAndWait(() -> { h[0] = new MainWindow(a); h[0].setExitOnClose(false); h[0].frame().setLocation(10, 10); h[0].open(); });
        Thread.sleep(1500);
        System.out.println(tag + " frame=" + h[0].frame().getSize() + " menuBar=" + h[0].frame().getJMenuBar() + " scale=" + h[0].frame().getGraphicsConfiguration().getDefaultTransform().getScaleX());
        root(tag + "-a-main");
        RoundedButton menu = findMenuButton(h[0].frame());
        SwingUtilities.invokeAndWait(menu::doClick);
        Thread.sleep(700);
        root(tag + "-b-menu");
        MenuSelectionManager.defaultManager().clearSelectedPath();
        for (Window w : Window.getWindows()) if (w.isVisible() && !(w instanceof JFrame) && !(w instanceof JDialog)) w.setVisible(false);
        var m = MainWindow.class.getDeclaredMethod("openSettings"); m.setAccessible(true);
        SwingUtilities.invokeLater(() -> { try { m.invoke(h[0]); } catch (Exception e) { throw new RuntimeException(e); } });
        Thread.sleep(1200);
        for (JSlider s : Flow.all(Flow.visibleDialog(null), JSlider.class)) SwingUtilities.invokeAndWait(() -> s.setValue(140));
        Thread.sleep(500);
        root(tag + "-c-settings");
        Harness.closeDialogs();
        System.exit(0);
    }
}
