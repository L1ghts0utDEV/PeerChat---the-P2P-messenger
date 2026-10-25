package peerchat.ui;

import peerchat.core.OsType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StartRoomTest {
    private static ChatEntry entry(String id, ChatEntry.Kind kind) {
        return new ChatEntry(id, kind, id, "", OsType.LINUX, "", 0, 0);
    }

    private static final List<ChatEntry> LIST = List.of(
            entry("dev-1", ChatEntry.Kind.DEVICE), entry("dev-2", ChatEntry.Kind.DEVICE),
            entry("EVERYONE", ChatEntry.Kind.EVERYONE), entry("SELF", ChatEntry.Kind.SELF));

    @Test
    void theChatThatWasOpenLastIsReopened() {
        assertEquals("SELF", MainWindow.pickStartRoom("SELF", LIST));
        assertEquals("EVERYONE", MainWindow.pickStartRoom("EVERYONE", LIST));
        assertEquals("dev-2", MainWindow.pickStartRoom("dev-2", LIST));
    }

    @Test
    void withoutAUsableMemoryTheFirstDeviceChatIsOpened() {
        assertEquals("dev-1", MainWindow.pickStartRoom(null, LIST));
        assertEquals("dev-1", MainWindow.pickStartRoom("unpaired-device", LIST), "that chat no longer exists");
    }

    @Test
    void withoutDevicesAndMemoryNothingIsOpened() {
        List<ChatEntry> fixedOnly = List.of(entry("EVERYONE", ChatEntry.Kind.EVERYONE), entry("SELF", ChatEntry.Kind.SELF));
        assertNull(MainWindow.pickStartRoom(null, fixedOnly));
        assertEquals("SELF", MainWindow.pickStartRoom("SELF", fixedOnly));
        assertNull(MainWindow.pickStartRoom("gone", List.of()));
    }
}
