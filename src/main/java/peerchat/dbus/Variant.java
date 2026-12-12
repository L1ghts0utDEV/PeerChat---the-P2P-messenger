package peerchat.dbus;

/** A D-Bus "variant": a value together with its type signature (for example {@code "s"} or {@code "(ia{sv}av)"}). */
public record Variant(String signature, Object value) {
    public static Variant string(String text) {
        return new Variant("s", text);
    }

    public static Variant bool(boolean on) {
        return new Variant("b", on);
    }

    public static Variant uint32(long number) {
        return new Variant("u", number);
    }
}
