package peerchat.autostart;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Runs a program and returns its exit code. A small seam so tests can check the commands without running them. */
public interface CommandRunner {
    int run(List<String> command) throws IOException;

    static CommandRunner system() {
        return command -> {
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            try {
                if (!process.waitFor(15, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    throw new IOException("\"" + command.get(0) + "\" did not finish in time");
                }
                return process.exitValue();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
                throw new IOException("Interrupted while running \"" + command.get(0) + "\"");
            }
        };
    }
}
