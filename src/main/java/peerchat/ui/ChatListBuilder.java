package peerchat.ui;

import peerchat.chat.Rooms;
import peerchat.db.Peer;
import peerchat.db.StoredMessage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/** Works out what the chat list shows. Contains no drawing, so it can be tested. */
public final class ChatListBuilder {
    private ChatListBuilder() {}

    private static final int PREVIEW_CHARS = 70;

    /**
     * The chat list: notes to yourself, everyone, then the paired devices, those with the newest message first.
     *
     * @param lastByRoom the newest message of each chat
     * @param unread     unread counts by chat
     * @param nameOf     turns a device ID into a name (used for "Anna: ..." in the Everyone chat)
     */
    public static List<ChatEntry> build(String meId, List<Peer> peers, Map<String, StoredMessage> lastByRoom,
                                        Map<String, Integer> unread, Function<String, String> nameOf) {
        return build(meId, peers, lastByRoom, unread, nameOf, deviceId -> false);
    }

    /** As above; {@code online} says which devices are online right now (shown as a dot and in the chat header). */
    public static List<ChatEntry> build(String meId, List<Peer> peers, Map<String, StoredMessage> lastByRoom,
                                        Map<String, Integer> unread, Function<String, String> nameOf,
                                        Predicate<String> online) {
        return build(meId, peers, lastByRoom, unread, nameOf, online, deviceId -> null);
    }

    /**
     * As above; {@code nicknameOf} gives the private nickname of a device, or null. A nickname replaces the device's
     * name in the list and in the header, and the real name moves to the small text so it is still known which device it is.
     */
    public static List<ChatEntry> build(String meId, List<Peer> peers, Map<String, StoredMessage> lastByRoom,
                                        Map<String, Integer> unread, Function<String, String> nameOf,
                                        Predicate<String> online, Function<String, String> nicknameOf) {
        List<ChatEntry> entries = new ArrayList<>();
        entries.add(entry(Rooms.SELF, ChatEntry.Kind.SELF, "Notes to self", "Only on this device", null,
                lastByRoom, unread, meId, nameOf));
        String everyoneSubtitle = peers.isEmpty() ? "No paired devices yet"
                : "Sent to " + (peers.size() == 1 ? "1 paired device" : "all " + peers.size() + " paired devices");
        entries.add(entry(Rooms.EVERYONE, ChatEntry.Kind.EVERYONE, "Everyone", everyoneSubtitle, null,
                lastByRoom, unread, meId, nameOf));

        List<ChatEntry> devices = new ArrayList<>();
        for (Peer peer : peers) {
            String subtitle = peer.os().name().charAt(0) + peer.os().name().substring(1).toLowerCase()
                    + " \u00b7 " + peer.lastIp();
            String nickname = nicknameOf.apply(peer.deviceId());
            if (nickname != null) subtitle = peer.name() + " \u00b7 " + subtitle;
            ChatEntry device = entry(peer.deviceId(), ChatEntry.Kind.DEVICE, nickname != null ? nickname : peer.name(),
                    subtitle, peer, lastByRoom, unread, meId, nameOf);
            devices.add(new ChatEntry(device.roomId(), device.kind(), device.title(), device.subtitle(), device.os(),
                    device.preview(), device.lastTime(), device.unread(), online.test(peer.deviceId())));
        }
        devices.sort(Comparator.comparingLong(ChatEntry::lastTime).reversed()
                .thenComparing(e -> e.title().toLowerCase()));
        entries.addAll(devices);
        return entries;
    }

    private static ChatEntry entry(String roomId, ChatEntry.Kind kind, String title, String subtitle, Peer peer,
                                   Map<String, StoredMessage> lastByRoom, Map<String, Integer> unread, String meId,
                                   Function<String, String> nameOf) {
        StoredMessage last = lastByRoom.get(roomId);
        String preview = "";
        long time = 0;
        if (last != null) {
            time = last.timestamp();
            String text = oneLine(last.content());
            if (last.senderId().equals(meId)) {
                preview = "You: " + text;
            } else if (kind == ChatEntry.Kind.EVERYONE) {
                preview = nameOf.apply(last.senderId()) + ": " + text;
            } else {
                preview = text;
            }
        }
        return new ChatEntry(roomId, kind, title, subtitle, peer == null ? null : peer.os(), preview, time,
                unread.getOrDefault(roomId, 0));
    }

    static String oneLine(String text) {
        String flat = text.replaceAll("\\s+", " ").strip();
        if (flat.codePointCount(0, flat.length()) <= PREVIEW_CHARS) return flat;
        return flat.substring(0, RichText.cutPoint(flat, PREVIEW_CHARS)) + "\u2026";
    }
}
