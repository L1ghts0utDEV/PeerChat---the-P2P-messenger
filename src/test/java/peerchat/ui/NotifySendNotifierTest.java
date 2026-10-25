package peerchat.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NotifySendNotifierTest {
    @TempDir
    Path dir;

    private NotifySendNotifier notifier(Path executable) {
        return new NotifySendNotifier(executable, "PeerChat", "peerchat", "peerchat");
    }

    @Test
    void textAfterTheDoubleDashCanNeverBeTakenForAnOption() {
        List<String> command = notifier(Path.of("/usr/bin/notify-send")).command("--hint=evil", "-t 1 <b>bold</b> & more");
        int dashes = command.indexOf("--");
        assertTrue(dashes > 0);
        assertEquals(List.of("--hint=evil", "-t 1 &lt;b&gt;bold&lt;/b&gt; &amp; more"), command.subList(dashes + 1, command.size()));
        assertEquals("/usr/bin/notify-send", command.get(0));
        assertTrue(command.contains("--app-name=PeerChat"));
        assertTrue(command.contains("--icon=peerchat"));
        assertTrue(command.contains("--hint=string:desktop-entry:peerchat"));
    }

    @Test
    void markupCharactersAreEscaped() {
        assertEquals("a &amp; b &lt;i&gt;c&lt;/i&gt;", NotifySendNotifier.escapeMarkup("a & b <i>c</i>"));
        assertEquals("&amp;lt;", NotifySendNotifier.escapeMarkup("&lt;"), "an already escaped text is shown as typed");
    }

    @Test
    void findsTheProgramInThePathAndIgnoresOtherFiles() throws Exception {
        assumeTrue(System.getProperty("os.name").toLowerCase().contains("linux"));
        Path first = Files.createDirectory(dir.resolve("first"));
        Path second = Files.createDirectory(dir.resolve("second"));
        Files.writeString(first.resolve("notify-send"), "not executable");
        Path program = second.resolve("notify-send");
        Files.writeString(program, "#!/bin/sh\n");
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwxr-xr-x"));

        assertEquals(Optional.of(program), NotifySendNotifier.find(first + File.pathSeparator + second));
        assertTrue(NotifySendNotifier.find(first.toString()).isEmpty());
        assertTrue(NotifySendNotifier.find("").isEmpty());
        assertTrue(NotifySendNotifier.find(null).isEmpty());
    }

    @Test
    void runsTheProgramWithTheRightArguments() throws Exception {
        assumeTrue(System.getProperty("os.name").toLowerCase().contains("linux"));
        Path out = dir.resolve("args.txt");
        Path program = dir.resolve("notify-send");
        Files.writeString(program, "#!/bin/sh\nprintf '%s\\n' \"$@\" > '" + out + ".tmp'\nmv '" + out + ".tmp' '" + out + "'\n");
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwxr-xr-x"));

        notifier(program).show("Laptop", "hello <there>");

        long end = System.currentTimeMillis() + 5000;
        while (!Files.exists(out) && System.currentTimeMillis() < end) {
            Thread.sleep(50);
        }
        List<String> args = Files.readAllLines(out);
        assertEquals("Laptop", args.get(args.size() - 2));
        assertEquals("hello &lt;there&gt;", args.get(args.size() - 1));
        assertEquals("--", args.get(args.size() - 3));
    }

    @Test
    void aMissingProgramIsNotAnError() throws Exception {
        notifier(dir.resolve("does-not-exist")).show("Title", "Body"); // must just do nothing
        Thread.sleep(200);
    }
}
