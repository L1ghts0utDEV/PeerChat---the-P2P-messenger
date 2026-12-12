package peerchat.dbus;

import java.util.ArrayList;
import java.util.List;

/** Helpers for D-Bus type signatures such as {@code a{sv}} or {@code (ia{sv}av)}. */
final class Signatures {
    private Signatures() {}

    /** The index just after the complete type that starts at {@code start}. */
    static int end(String signature, int start) {
        if (start >= signature.length()) throw new IllegalArgumentException("incomplete signature: " + signature);
        char c = signature.charAt(start);
        switch (c) {
            case 'a':
                return end(signature, start + 1);
            case '(': {
                int i = start + 1;
                while (i < signature.length() && signature.charAt(i) != ')') i = end(signature, i);
                if (i >= signature.length()) throw new IllegalArgumentException("unclosed struct: " + signature);
                return i + 1;
            }
            case '{': {
                int i = start + 1;
                while (i < signature.length() && signature.charAt(i) != '}') i = end(signature, i);
                if (i >= signature.length()) throw new IllegalArgumentException("unclosed dict entry: " + signature);
                return i + 1;
            }
            case ')', '}':
                throw new IllegalArgumentException("unexpected " + c + " in signature: " + signature);
            default:
                return start + 1;
        }
    }

    /** Splits a signature such as {@code "sa{sv}i"} into its complete types: s, a{sv}, i. */
    static List<String> split(String signature) {
        List<String> types = new ArrayList<>();
        int i = 0;
        while (i < signature.length()) {
            int end = end(signature, i);
            types.add(signature.substring(i, end));
            i = end;
        }
        return types;
    }

    static int alignment(char type) {
        return switch (type) {
            case 'y', 'g', 'v' -> 1;
            case 'n', 'q' -> 2;
            case 'b', 'i', 'u', 's', 'o', 'a' -> 4;
            case 'x', 't', 'd', '(', '{' -> 8;
            default -> throw new IllegalArgumentException("unsupported D-Bus type: " + type);
        };
    }
}
