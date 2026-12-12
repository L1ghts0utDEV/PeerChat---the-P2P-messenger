package peerchat.autostart;

import org.junit.jupiter.api.Test;
import peerchat.core.AppConfig;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LaunchCommandTest {
    @Test
    void theDefaultStartIsJavaJarAndHidden() {
        LaunchCommand command = LaunchCommand.of(Path.of("/jdk/bin/java"), Path.of("/app/peerchat.jar"),
                AppConfig.parse(new String[0]));
        assertEquals(List.of("/jdk/bin/java", "--enable-native-access=ALL-UNNAMED", "-jar", "/app/peerchat.jar", "--hidden"),
                command.parts());
    }

    @Test
    void unusualOptionsAreKept() {
        LaunchCommand command = LaunchCommand.of(Path.of("/jdk/bin/java"), Path.of("/app/peerchat.jar"),
                AppConfig.parse(new String[] {"--port", "8889", "--data-dir", "/tmp/b", "--name", "Test B"}));
        assertEquals(List.of("/jdk/bin/java", "--enable-native-access=ALL-UNNAMED", "-jar", "/app/peerchat.jar",
                "--port", "8889", "--data-dir", "/tmp/b", "--name", "Test B", "--hidden"), command.parts());
    }

    @Test
    void thereIsNothingToStartWhenNotRunningFromAJar() {
        assertTrue(LaunchCommand.forRunningApp(AppConfig.parse(new String[0]), false).isEmpty(),
                "tests run from class folders, not from peerchat.jar");
    }
}
