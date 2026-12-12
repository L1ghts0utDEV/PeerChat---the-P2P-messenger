package peerchat.dbus;

import java.util.ArrayList;
import java.util.List;

/** One D-Bus message: a method call, its return value or error, or a signal. */
public record Message(int type, int flags, long serial, String path, String iface, String member,
                      String destination, String sender, String errorName, long replySerial,
                      String signature, List<Object> args) {
    public static final int METHOD_CALL = 1;
    public static final int METHOD_RETURN = 2;
    public static final int ERROR = 3;
    public static final int SIGNAL = 4;
    public static final int NO_REPLY_EXPECTED = 1;

    public Message {
        signature = signature == null ? "" : signature;
        args = List.copyOf(args);
    }

    public boolean expectsReply() {
        return type == METHOD_CALL && (flags & NO_REPLY_EXPECTED) == 0;
    }

    public static Message methodCall(String destination, String path, String iface, String member,
                                     String signature, List<Object> args) {
        return new Message(METHOD_CALL, 0, 0, path, iface, member, destination, null, null, 0, signature, args);
    }

    public static Message signal(String path, String iface, String member, String signature, List<Object> args) {
        return new Message(SIGNAL, NO_REPLY_EXPECTED, 0, path, iface, member, null, null, null, 0, signature, args);
    }

    static Message reply(Message call, String signature, List<Object> args) {
        return new Message(METHOD_RETURN, NO_REPLY_EXPECTED, 0, null, null, null, call.sender(), null, null,
                call.serial(), signature, args);
    }

    static Message error(Message call, String name, String text) {
        return new Message(ERROR, NO_REPLY_EXPECTED, 0, null, null, null, call.sender(), null, name,
                call.serial(), "s", List.of(text == null ? "" : text));
    }

    byte[] encode(long newSerial) {
        DBusWriter body = new DBusWriter();
        List<String> types = Signatures.split(signature);
        if (types.size() != args.size()) throw new IllegalArgumentException("arguments do not match " + signature);
        for (int i = 0; i < types.size(); i++) body.write(types.get(i), args.get(i));
        byte[] bodyBytes = body.toByteArray();

        List<Object> fields = new ArrayList<>();
        field(fields, 1, "o", path);
        field(fields, 2, "s", iface);
        field(fields, 3, "s", member);
        field(fields, 4, "s", errorName);
        if (replySerial > 0) field(fields, 5, "u", replySerial);
        field(fields, 6, "s", destination);
        if (!signature.isEmpty()) field(fields, 8, "g", signature);

        DBusWriter message = new DBusWriter();
        message.put('l');
        message.put(type);
        message.put(flags);
        message.put(1);
        message.write("u", (long) bodyBytes.length);
        message.write("u", newSerial);
        message.write("a(yv)", fields);
        message.align(8);
        message.bytes(bodyBytes);
        return message.toByteArray();
    }

    private static void field(List<Object> fields, int code, String type, Object value) {
        if (value != null) fields.add(List.of(code, new Variant(type, value)));
    }

    /** Parses one whole message; throws IllegalArgumentException if it is malformed. */
    static Message decode(byte[] frame) {
        if (frame.length < 16) throw new IllegalArgumentException("message too short");
        boolean little = frame[0] == 'l';
        if (!little && frame[0] != 'B') throw new IllegalArgumentException("unknown byte order");
        if (frame[3] != 1) throw new IllegalArgumentException("unknown protocol version");
        java.nio.ByteBuffer head = java.nio.ByteBuffer.wrap(frame)
                .order(little ? java.nio.ByteOrder.LITTLE_ENDIAN : java.nio.ByteOrder.BIG_ENDIAN);
        int type = frame[1] & 0xFF;
        int flags = frame[2] & 0xFF;
        long bodyLength = head.getInt(4) & 0xFFFFFFFFL;
        long serial = head.getInt(8) & 0xFFFFFFFFL;

        DBusReader reader = new DBusReader(frame, 12, little);
        Object[] values = ((List<?>) reader.read("a(yv)")).toArray();
        String path = null;
        String iface = null;
        String member = null;
        String destination = null;
        String sender = null;
        String errorName = null;
        String signature = "";
        long replySerial = 0;
        for (Object entry : values) {
            List<?> pair = (List<?>) entry;
            int code = (Integer) pair.get(0);
            Object value = ((Variant) pair.get(1)).value();
            switch (code) {
                case 1 -> path = (String) value;
                case 2 -> iface = (String) value;
                case 3 -> member = (String) value;
                case 4 -> errorName = (String) value;
                case 5 -> replySerial = (Long) value;
                case 6 -> destination = (String) value;
                case 7 -> sender = (String) value;
                case 8 -> signature = (String) value;
                default -> { } // unknown header fields are ignored, as the specification says
            }
        }
        reader.alignTo(8);
        int bodyOffset = reader.position();
        if (bodyOffset + bodyLength != frame.length) throw new IllegalArgumentException("body length does not match");
        DBusReader body = new DBusReader(frame, bodyOffset, little);
        List<Object> args = new ArrayList<>();
        for (String argument : Signatures.split(signature)) args.add(body.read(argument));
        return new Message(type, flags, serial, path, iface, member, destination, sender, errorName, replySerial,
                signature, args);
    }
}
