package peerchat.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import peerchat.app.AppRuntime;
import peerchat.core.AppConfig;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class ChatInputTest {
    @TempDir
    Path dir;

    private static JTextArea findArea(Container container) {
        for (Component child : container.getComponents()) {
            if (child instanceof JTextArea area) return area;
            if (child instanceof Container inner) {
                JTextArea area = findArea(inner);
                if (area != null) return area;
            }
        }
        return null;
    }

    private static void flush() throws Exception {
        SwingUtilities.invokeAndWait(() -> {});
        SwingUtilities.invokeAndWait(() -> {});
    }

    @Test
    void replacingOrDeletingTextWithEmojiAndOtherScriptsDoesNotBreakTheBox() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        AppRuntime runtime = AppRuntime.start(AppConfig.parse(new String[] {"--port", String.valueOf(port),
                "--data-dir", dir.toString(), "--name", "Test"}));
        try {
            AtomicReference<MainWindow> ref = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> {
                MainWindow window = new MainWindow(runtime);
                window.setExitOnClose(false);
                window.open();
                ref.set(window);
            });
            MainWindow window = ref.get();
            JTextArea input = findArea(window.frame());
            assertNotNull(input);
            Font normal = input.getFont();

            SwingUtilities.invokeAndWait(() -> input.setText("Hi \uD83D\uDE00 \u041F\u0440\u0438\u0432\u0435\u0442 \u65E5\u672C"));
            flush();
            assertNotEquals(normal, input.getFont(), "text the window font lacks is shown with the system font");

            SwingUtilities.invokeAndWait(() -> input.setText("Plain text, Gr\u00FC\u00DFe"));
            flush();
            assertEquals(normal, input.getFont(), "and the window font comes back with ordinary text");

            SwingUtilities.invokeAndWait(() -> input.setText("\uD83D\uDE00\uD83D\uDE80"));
            flush();
            SwingUtilities.invokeAndWait(() -> input.setText(""));
            flush();
            assertEquals(normal, input.getFont());
            SwingUtilities.invokeAndWait(() -> window.frame().dispose());
        } finally {
            runtime.close();
        }
    }
}
