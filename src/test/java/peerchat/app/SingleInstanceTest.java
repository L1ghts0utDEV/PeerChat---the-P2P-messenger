package peerchat.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import peerchat.core.AppConfig;
import peerchat.net.Protocol;

import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SingleInstanceTest {
    @TempDir
    Path dir;

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private AppRuntime start() throws Exception {
        return AppRuntime.start(AppConfig.parse(new String[] {"--port", String.valueOf(freePort()),
                "--data-dir", dir.toString(), "--name", "Test"}));
    }

    @Test
    void aRunningPeerChatAnswersAPing() throws Exception {
        try (AppRuntime runtime = start()) {
            assertTrue(SingleInstance.ask(runtime.port(), Protocol.LOCAL_PING));
        }
    }

    @Test
    void showNeedsSomebodyWhoCanShowTheWindow() throws Exception {
        try (AppRuntime runtime = start()) {
            assertFalse(SingleInstance.ask(runtime.port(), Protocol.LOCAL_SHOW), "console mode has no window to show");

            AtomicInteger shown = new AtomicInteger();
            runtime.setShowHandler(shown::incrementAndGet);
            assertTrue(SingleInstance.ask(runtime.port(), Protocol.LOCAL_SHOW));
            assertEquals(1, shown.get());
            assertTrue(SingleInstance.ask(runtime.port(), Protocol.LOCAL_PING));
            assertEquals(1, shown.get(), "a ping does not show the window");
        }
    }

    @Test
    void nothingListeningMeansNobodyAnswers() throws Exception {
        long start = System.nanoTime();
        assertFalse(SingleInstance.ask(freePort(), Protocol.LOCAL_SHOW));
        assertTrue((System.nanoTime() - start) / 1_000_000 < 1500, "fails fast when nothing listens");
    }

    @Test
    void anotherCommandIsNotAnAnswer() throws Exception {
        try (AppRuntime runtime = start()) {
            assertFalse(SingleInstance.ask(runtime.port(), Protocol.WHOAMI), "HELLO is not LOCAL_OK");
        }
    }
}
