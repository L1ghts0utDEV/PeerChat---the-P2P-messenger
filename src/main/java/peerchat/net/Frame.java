package peerchat.net;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One protocol message: a COMMAND and its arguments. On the wire it is one line:
 * the command, then each argument percent-encoded, all separated by single spaces.
 */
public record Frame(String command, List<String> args) {

    private static final Pattern COMMAND_PATTERN = Pattern.compile("[A-Z][A-Z0-9_]{0,31}");

    public Frame {
        if (!COMMAND_PATTERN.matcher(command).matches()) {
            throw new IllegalArgumentException("Invalid command: " + command);
        }
        args = List.copyOf(args);
    }

    public static Frame of(String command, String... args) {
        return new Frame(command, List.of(args));
    }

    public static Frame error(String code, String message) {
        return of(Protocol.ERROR, code, message);
    }

    /** True if this is an ERROR reply with the given code (for example Protocol.ERR_UNKNOWN_COMMAND). */
    public boolean isError(String code) {
        return command.equals(Protocol.ERROR) && !args.isEmpty() && args.get(0).equals(code);
    }

    public int argCount() {
        return args.size();
    }

    public String arg(int index) {
        return args.get(index);
    }

    /** The line as it is sent over the network, without the final line break. */
    public String format() {
        StringBuilder line = new StringBuilder(command);
        for (String arg : args) {
            line.append(' ').append(Wire.encode(arg));
        }
        return line.toString();
    }

    public static Frame parse(String line) throws ProtocolException {
        String[] parts = line.split(" ", -1);
        if (!COMMAND_PATTERN.matcher(parts[0]).matches()) {
            throw new ProtocolException("Invalid command");
        }
        List<String> args = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            args.add(Wire.decode(parts[i]));
        }
        return new Frame(parts[0], args);
    }
}
