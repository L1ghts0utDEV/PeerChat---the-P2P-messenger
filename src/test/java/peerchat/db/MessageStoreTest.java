package peerchat.db;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageStoreTest {

    @TempDir
    Path tempDir;
    MessageStore store;

    @BeforeEach
    void setUp() throws Exception {
        store = new MessageStore(new Database(tempDir.resolve("PeerChat.db")));
    }

    private StoredMessage sent(String msgId, String room, long time, MessageStatus status) throws SQLException {
        return store.saveSent(msgId, room, "me", room, "text " + msgId, time, status);
    }

    @Test
    void savesAndFindsASentMessage() throws Exception {
        StoredMessage saved = store.saveSent("m1", "EVERYONE", "me", "EVERYONE", "Hello", 100, MessageStatus.PENDING);
        assertTrue(saved.id() > 0);
        StoredMessage found = store.find("m1").orElseThrow();
        assertEquals(saved, found);
        assertEquals("Hello", found.content());
        assertEquals(MessageStatus.PENDING, found.status());
    }

    @Test
    void receivedMessageIsSavedOnlyOnce() throws Exception {
        assertTrue(store.saveReceived("m1", "dev-1", "dev-1", "me", "hi", 100).isPresent());
        assertTrue(store.saveReceived("m1", "dev-1", "dev-1", "me", "hi", 200).isEmpty());
        assertEquals(1, store.history("dev-1", 10).size());
        assertEquals(100, store.find("m1").orElseThrow().timestamp());
        assertEquals(MessageStatus.RECEIVED, store.find("m1").orElseThrow().status());
    }

    @Test
    void sentMessageWithAnExistingIdIsRefused() throws Exception {
        sent("m1", "dev-1", 1, MessageStatus.DELIVERED);
        assertThrows(SQLException.class, () -> sent("m1", "dev-1", 2, MessageStatus.DELIVERED));
    }

    @Test
    void historyIsOldestFirstAndKeepsTheNewestWhenLimited() throws Exception {
        for (int i = 1; i <= 5; i++) sent("m" + i, "dev-1", i * 10L, MessageStatus.DELIVERED);
        List<String> all = store.history("dev-1", 100).stream().map(StoredMessage::msgId).toList();
        assertEquals(List.of("m1", "m2", "m3", "m4", "m5"), all);
        List<String> newest = store.history("dev-1", 2).stream().map(StoredMessage::msgId).toList();
        assertEquals(List.of("m4", "m5"), newest);
    }

    @Test
    void messagesWithTheSameTimeKeepTheirSavingOrder() throws Exception {
        for (int i = 1; i <= 4; i++) sent("m" + i, "dev-1", 500, MessageStatus.DELIVERED);
        assertEquals(List.of("m1", "m2", "m3", "m4"), store.history("dev-1", 10).stream().map(StoredMessage::msgId).toList());
    }

    @Test
    void chatsAreSeparate() throws Exception {
        sent("a", "dev-1", 1, MessageStatus.DELIVERED);
        sent("b", "dev-2", 2, MessageStatus.DELIVERED);
        sent("c", "EVERYONE", 3, MessageStatus.DELIVERED);
        assertEquals(1, store.history("dev-1", 10).size());
        assertEquals(1, store.history("dev-2", 10).size());
        assertEquals(1, store.history("EVERYONE", 10).size());
        assertTrue(store.history("nobody", 10).isEmpty());
    }

    @Test
    void lastMessagesGivesTheNewestOfEveryChat() throws Exception {
        sent("a1", "dev-1", 1, MessageStatus.DELIVERED);
        sent("a2", "dev-1", 2, MessageStatus.DELIVERED);
        sent("b1", "EVERYONE", 3, MessageStatus.FAILED);
        store.saveReceived("c1", "dev-2", "dev-2", "me", "hi", 4);
        var latest = store.lastMessages();
        assertEquals(3, latest.size());
        assertEquals("a2", latest.get("dev-1").msgId());
        assertEquals("b1", latest.get("EVERYONE").msgId());
        assertEquals("c1", latest.get("dev-2").msgId());
        assertTrue(new MessageStore(new Database(tempDir.resolve("empty.db"))).lastMessages().isEmpty());
    }

    @Test
    void statusCanBeUpdated() throws Exception {
        sent("m1", "dev-1", 1, MessageStatus.PENDING);
        store.updateStatus("m1", MessageStatus.PARTIAL);
        assertEquals(MessageStatus.PARTIAL, store.find("m1").orElseThrow().status());
    }

    @Test
    void messagesStuckInPendingBecomeFailed() throws Exception {
        sent("m1", "dev-1", 1, MessageStatus.PENDING);
        sent("m2", "dev-1", 2, MessageStatus.DELIVERED);
        assertEquals(1, store.failPending());
        assertEquals(MessageStatus.FAILED, store.find("m1").orElseThrow().status());
        assertEquals(MessageStatus.DELIVERED, store.find("m2").orElseThrow().status());
        assertEquals(0, store.failPending());
    }

    @Test
    void undeliveredListsOnlyOwnFailedAndPartialMessagesToOthers() throws Exception {
        sent("failed", "dev-1", 1, MessageStatus.FAILED);
        sent("partial", "EVERYONE", 2, MessageStatus.PARTIAL);
        sent("done", "dev-1", 3, MessageStatus.DELIVERED);
        sent("pending", "dev-1", 4, MessageStatus.PENDING);
        store.saveSent("note", "SELF", "me", "me", "note", 5, MessageStatus.FAILED);
        store.saveReceived("theirs", "dev-1", "dev-1", "me", "hi", 6);
        List<String> ids = store.undelivered("me").stream().map(StoredMessage::msgId).toList();
        assertEquals(List.of("failed", "partial"), ids);
    }

    @Test
    void unknownStatusTextBecomesFailed() {
        assertEquals(MessageStatus.FAILED, MessageStatus.parse("SOMETHING_NEW"));
        assertEquals(MessageStatus.FAILED, MessageStatus.parse(null));
    }

    @Test
    void textSurvivesStorageUnchanged() throws Exception {
        String text = "Grüße 😀 100% a+b\nline two\ttab 'quotes' \"double\" ; DROP TABLE messages;--";
        store.saveSent("m1", "dev-1", "me", "dev-1", text, 1, MessageStatus.DELIVERED);
        assertEquals(text, store.find("m1").orElseThrow().content());
    }
}
