package peerchat.ui;

import peerchat.core.OsType;
import peerchat.db.MessageStatus;
import peerchat.db.Peer;
import peerchat.db.StoredMessage;
import peerchat.chat.Rooms;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatListBuilderTest {
    private static final String ME = "me";
    private static final Function<String, String> NAMES = id -> switch (id) {
        case "anna" -> "Anna";
        case "ben" -> "Ben";
        default -> "?";
    };

    private static Peer peer(String id, String name) {
        return new Peer(id, name, OsType.LINUX, "192.168.1.5", 8888, 0L, new byte[32]);
    }

    private static StoredMessage message(String room, String sender, String text, long time) {
        return new StoredMessage(1, "m-" + room + time, room, sender, room, text, time, MessageStatus.DELIVERED);
    }

    @Test
    void startsWithNotesAndEveryoneEvenWithoutDevices() {
        List<ChatEntry> entries = ChatListBuilder.build(ME, List.of(), Map.of(), Map.of(), NAMES);
        assertEquals(2, entries.size());
        assertEquals(Rooms.SELF, entries.get(0).roomId());
        assertEquals(ChatEntry.Kind.SELF, entries.get(0).kind());
        assertEquals(Rooms.EVERYONE, entries.get(1).roomId());
        assertEquals("No paired devices yet", entries.get(1).subtitle());
    }

    @Test
    void everyoneSaysHowManyDevicesItReaches() {
        List<ChatEntry> one = ChatListBuilder.build(ME, List.of(peer("anna", "Anna")), Map.of(), Map.of(), NAMES);
        assertEquals("Sent to 1 paired device", one.get(1).subtitle());
        List<ChatEntry> two = ChatListBuilder.build(ME, List.of(peer("anna", "Anna"), peer("ben", "Ben")),
                Map.of(), Map.of(), NAMES);
        assertEquals("Sent to all 2 paired devices", two.get(1).subtitle());
    }

    @Test
    void devicesWithTheNewestMessageComeFirstThenByName() {
        List<Peer> peers = List.of(peer("ben", "Ben"), peer("anna", "Anna"), peer("cleo", "Cleo"));
        Map<String, StoredMessage> last = Map.of(
                "ben", message("ben", "ben", "hi", 2000),
                "anna", message("anna", "anna", "hi", 1000));
        List<ChatEntry> entries = ChatListBuilder.build(ME, peers, last, Map.of(), NAMES);
        assertEquals(List.of("Ben", "Anna", "Cleo"), entries.subList(2, 5).stream().map(ChatEntry::title).toList());
    }

    @Test
    void devicesWithoutMessagesAreSortedByNameIgnoringCase() {
        List<Peer> peers = List.of(peer("2", "bob"), peer("1", "Alice"), peer("3", "Carl"));
        List<ChatEntry> entries = ChatListBuilder.build(ME, peers, Map.of(), Map.of(), NAMES);
        assertEquals(List.of("Alice", "bob", "Carl"), entries.subList(2, 5).stream().map(ChatEntry::title).toList());
    }

    @Test
    void previewsSayWhoWroteWhere() {
        List<Peer> peers = List.of(peer("anna", "Anna"));
        Map<String, StoredMessage> last = Map.of(
                "anna", message("anna", "anna", "see you", 10),
                Rooms.EVERYONE, message(Rooms.EVERYONE, "anna", "dinner at 7", 20),
                Rooms.SELF, message(Rooms.SELF, ME, "buy milk", 30));
        List<ChatEntry> entries = ChatListBuilder.build(ME, peers, last, Map.of(), NAMES);
        assertEquals("You: buy milk", entries.get(0).preview());
        assertEquals("Anna: dinner at 7", entries.get(1).preview());
        assertEquals("see you", entries.get(2).preview());
        assertEquals(20, entries.get(1).lastTime());
    }

    @Test
    void ownMessagesInADeviceChatGetYouPrefix() {
        Map<String, StoredMessage> last = Map.of("anna", message("anna", ME, "ok", 10));
        List<ChatEntry> entries = ChatListBuilder.build(ME, List.of(peer("anna", "Anna")), last, Map.of(), NAMES);
        assertEquals("You: ok", entries.get(2).preview());
    }

    @Test
    void unreadCountsAreCarriedOver() {
        List<ChatEntry> entries = ChatListBuilder.build(ME, List.of(peer("anna", "Anna")), Map.of(),
                Map.of("anna", 3, Rooms.EVERYONE, 1), NAMES);
        assertEquals(0, entries.get(0).unread());
        assertEquals(1, entries.get(1).unread());
        assertEquals(3, entries.get(2).unread());
    }

    @Test
    void previewsAreOneLineAndShortened() {
        String text = "first line\n\n   second    line " + "x".repeat(100);
        Map<String, StoredMessage> last = Map.of("anna", message("anna", "anna", text, 10));
        String preview = ChatListBuilder.build(ME, List.of(peer("anna", "Anna")), last, Map.of(), NAMES).get(2).preview();
        assertTrue(preview.startsWith("first line second line xxx"), preview);
        assertTrue(preview.endsWith("\u2026"));
        assertEquals(71, preview.length());
        assertTrue(!preview.contains("\n"));
    }

    @Test
    void deviceEntriesCarryTheOsAndAddress() {
        ChatEntry entry = ChatListBuilder.build(ME, List.of(peer("anna", "Anna")), Map.of(), Map.of(), NAMES).get(2);
        assertEquals(ChatEntry.Kind.DEVICE, entry.kind());
        assertEquals(OsType.LINUX, entry.os());
        assertEquals("Linux \u00b7 192.168.1.5", entry.subtitle());
    }

    @Test
    void onlyDeviceChatsCanBeOnline() {
        List<ChatEntry> entries = ChatListBuilder.build(ME, List.of(peer("anna", "Anna"), peer("ben", "Ben")),
                Map.of(), Map.of(), NAMES, id -> id.equals("anna"));
        assertTrue(!entries.get(0).online(), "notes to self");
        assertTrue(!entries.get(1).online(), "everyone");
        ChatEntry anna = entries.stream().filter(e -> e.roomId().equals("anna")).findFirst().orElseThrow();
        ChatEntry ben = entries.stream().filter(e -> e.roomId().equals("ben")).findFirst().orElseThrow();
        assertTrue(anna.online());
        assertTrue(!ben.online());
    }

    @Test
    void withoutAPresenceSourceNobodyIsOnline() {
        List<ChatEntry> entries = ChatListBuilder.build(ME, List.of(peer("anna", "Anna")), Map.of(), Map.of(), NAMES);
        assertTrue(entries.stream().noneMatch(ChatEntry::online));
    }

    @Test
    void aNicknameReplacesTheNameAndTheRealNameMovesToTheSmallText() {
        List<Peer> peers = List.of(peer("anna", "Anna's PC"), peer("ben", "Ben"));
        List<ChatEntry> entries = ChatListBuilder.build(ME, peers, Map.of(), Map.of(), NAMES, id -> false,
                id -> id.equals("anna") ? "Mum" : null);
        ChatEntry anna = entries.stream().filter(e -> e.roomId().equals("anna")).findFirst().orElseThrow();
        ChatEntry ben = entries.stream().filter(e -> e.roomId().equals("ben")).findFirst().orElseThrow();
        assertEquals("Mum", anna.title());
        assertTrue(anna.subtitle().startsWith("Anna's PC \u00b7 "), anna.subtitle());
        assertEquals("Ben", ben.title());
        assertTrue(ben.subtitle().startsWith("Linux"), ben.subtitle());
    }
}
