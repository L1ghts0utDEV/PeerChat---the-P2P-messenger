package peerchat.dbus;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DBusMarshalTest {
    private static Object roundTrip(String type, Object value) {
        DBusWriter writer = new DBusWriter();
        writer.write(type, value);
        DBusReader reader = new DBusReader(writer.toByteArray(), 0, true);
        Object back = reader.read(type);
        assertEquals(writer.size(), reader.position(), "everything written was read");
        return back;
    }

    @Test
    void aStringHasALengthAndAnEndMarker() {
        DBusWriter writer = new DBusWriter();
        writer.write("s", "hi");
        assertArrayEquals(new byte[] {2, 0, 0, 0, 'h', 'i', 0}, writer.toByteArray());
    }

    @Test
    void numbersAreAlignedToTheirSize() {
        DBusWriter writer = new DBusWriter();
        writer.write("y", 1);
        writer.write("u", 0x01020304L);
        assertArrayEquals(new byte[] {1, 0, 0, 0, 4, 3, 2, 1}, writer.toByteArray());
    }

    @Test
    void structsStartOnAnEightByteBoundary() {
        DBusWriter writer = new DBusWriter();
        writer.write("y", 1);
        writer.write("(ix)", List.of(5, 6L));
        assertEquals(24, writer.size());
    }

    @Test
    void anEmptyArrayStillPadsToItsElementAlignment() {
        DBusWriter writer = new DBusWriter();
        writer.write("y", 1);
        writer.write("a(ii)", List.of());
        assertEquals(8, writer.size());
    }

    @Test
    void textInAnyLanguageSurvives() {
        assertEquals("Grüße 日本 🙂", roundTrip("s", "Grüße 日本 🙂"));
    }

    @Test
    void dictionariesWithVariantsSurvive() {
        Map<String, Variant> properties = new LinkedHashMap<>();
        properties.put("Id", Variant.string("peerchat"));
        properties.put("ItemIsMenu", Variant.bool(false));
        properties.put("WindowId", Variant.uint32(4_000_000_000L));
        properties.put("ToolTip", new Variant("(sa(iiay)ss)", List.of("", List.of(List.of(1, 1, new byte[] {1, 2, 3, 4})), "t", "d")));
        properties.put("Paths", new Variant("as", List.of("a", "b")));
        Object back = roundTrip("a{sv}", properties);
        assertEquals(properties.keySet().stream().toList(), ((Map<?, ?>) back).keySet().stream().toList());
        Map<?, ?> map = (Map<?, ?>) back;
        assertEquals(Variant.string("peerchat"), map.get("Id"));
        assertEquals(Variant.bool(false), map.get("ItemIsMenu"));
        assertEquals(Variant.uint32(4_000_000_000L), map.get("WindowId"));
        assertEquals(new Variant("as", List.of("a", "b")), map.get("Paths"));
        List<?> toolTip = (List<?>) ((Variant) map.get("ToolTip")).value();
        assertEquals("t", toolTip.get(2));
        assertArrayEquals(new byte[] {1, 2, 3, 4}, (byte[]) ((List<?>) ((List<?>) toolTip.get(1)).get(0)).get(2));
    }

    @Test
    void aMenuLayoutSurvives() {
        List<Object> child = List.of(1, Map.of("label", Variant.string("Open")), List.of());
        List<Object> layout = List.of(0, Map.of("children-display", Variant.string("submenu")),
                List.of(new Variant("(ia{sv}av)", child)));
        Object back = roundTrip("(ia{sv}av)", layout);
        List<?> root = (List<?>) back;
        assertEquals(0, root.get(0));
        Variant first = (Variant) ((List<?>) root.get(2)).get(0);
        assertEquals("(ia{sv}av)", first.signature());
        assertEquals(Variant.string("Open"), ((Map<?, ?>) ((List<?>) first.value()).get(1)).get("label"));
    }

    @Test
    void numbersComeBackWithTheirKinds() {
        assertEquals(-5, roundTrip("i", -5));
        assertEquals(4_000_000_000L, roundTrip("u", 4_000_000_000L));
        assertEquals(-1L, roundTrip("x", -1L));
        assertEquals(true, roundTrip("b", true));
        assertEquals(255, roundTrip("y", 255));
        assertEquals(65535, roundTrip("q", 65535));
        assertEquals(-2, roundTrip("n", -2));
    }

    @Test
    void bigEndianInputIsRead() {
        assertEquals(258L, new DBusReader(new byte[] {0, 0, 1, 2}, 0, false).read("u"));
    }

    @Test
    void badInputIsRejectedInsteadOfReadOn() {
        assertThrows(IllegalArgumentException.class, () -> new DBusReader(new byte[] {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x7F, 'a'}, 0, true).read("s"));
        assertThrows(IllegalArgumentException.class, () -> new DBusReader(new byte[] {10, 0, 0, 0, 1, 2}, 0, true).read("a(ii)"));
        assertThrows(IllegalArgumentException.class, () -> new DBusReader(new byte[] {2, 0, 0, 0}, 0, true).read("b"));
        assertThrows(IllegalArgumentException.class, () -> new DBusReader(new byte[] {2, 0, 0, 0, 'h', 'i', 1}, 0, true).read("s"));
        assertThrows(IllegalArgumentException.class, () -> new DBusReader(new byte[2], 0, true).read("u"));
    }

    @Test
    void deeplyNestedVariantsAreRefused() {
        Object value = Variant.string("x");
        for (int i = 0; i < 40; i++) value = new Variant("v", value);
        DBusWriter writer = new DBusWriter();
        writer.write("v", value);
        DBusReader reader = new DBusReader(writer.toByteArray(), 0, true);
        assertThrows(IllegalArgumentException.class, () -> reader.read("v"));
    }

    @Test
    void signaturesAreSplitIntoCompleteTypes() {
        assertEquals(List.of("s", "a{sv}", "(ia{sv}av)", "i"), Signatures.split("sa{sv}(ia{sv}av)i"));
        assertEquals(List.of(), Signatures.split(""));
        assertThrows(IllegalArgumentException.class, () -> Signatures.split("(ii"));
        assertThrows(IllegalArgumentException.class, () -> Signatures.split("a"));
    }

    @Test
    void messagesSurviveTheTripThroughBytes() {
        Message call = Message.methodCall("org.example.App", "/the/path", "org.example.Iface", "Do", "sa{sv}",
                List.of("text", Map.of("k", Variant.bool(true))));
        Message back = Message.decode(call.encode(42));
        assertEquals(Message.METHOD_CALL, back.type());
        assertEquals(42, back.serial());
        assertEquals("/the/path", back.path());
        assertEquals("org.example.Iface", back.iface());
        assertEquals("Do", back.member());
        assertEquals("org.example.App", back.destination());
        assertEquals("sa{sv}", back.signature());
        assertEquals("text", back.args().get(0));
        assertEquals(Map.of("k", Variant.bool(true)), back.args().get(1));

        Message error = Message.error(new Message(Message.METHOD_CALL, 0, 7, "/", "i", "m", null, ":1.5", null, 0, "", List.of()),
                "org.example.Error.Nope", "no way");
        Message errorBack = Message.decode(error.encode(9));
        assertEquals(Message.ERROR, errorBack.type());
        assertEquals("org.example.Error.Nope", errorBack.errorName());
        assertEquals(7, errorBack.replySerial());
        assertEquals(":1.5", errorBack.destination());
        assertEquals(List.of("no way"), errorBack.args());
    }

    @Test
    void aBrokenMessageIsRefused() {
        byte[] good = Message.methodCall("a.b", "/x", "a.b", "M", "", List.of()).encode(1);
        byte[] shortened = java.util.Arrays.copyOf(good, good.length - 3);
        assertThrows(IllegalArgumentException.class, () -> Message.decode(shortened));
        byte[] wrongVersion = good.clone();
        wrongVersion[3] = 2;
        assertThrows(IllegalArgumentException.class, () -> Message.decode(wrongVersion));
    }
}
