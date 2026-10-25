package peerchat.cli;

import peerchat.chat.MessageListener;
import peerchat.chat.Rooms;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.db.StoredMessage;

import java.sql.SQLException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Prints incoming messages in the console. The window replaces this in a later step. */
public final class ConsoleMessageListener implements MessageListener {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final PeerStore peers;

    public ConsoleMessageListener(PeerStore peers) {
        this.peers = peers;
    }

    @Override
    public void onMessageReceived(StoredMessage message) {
        String name = nameOf(message.senderId());
        String where = message.roomId().equals(Rooms.EVERYONE) ? " (to everyone)" : "";
        System.out.println();
        System.out.println("[" + time(message.timestamp()) + "] " + name + where + ": " + message.content());
        System.out.print("> ");
        System.out.flush();
    }

    @Override
    public void onPeerUnpaired(Peer peer) {
        System.out.println();
        System.out.println("*** " + peer.name() + " removed the pairing. It is no longer in your paired devices.");
        System.out.print("> ");
        System.out.flush();
    }

    private String nameOf(String deviceId) {
        try {
            return peers.find(deviceId).map(Peer::name).orElse(deviceId.substring(0, 8));
        } catch (SQLException e) {
            return deviceId.substring(0, 8);
        }
    }

    static String time(long millis) {
        return LocalTime.ofInstant(java.time.Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(TIME);
    }
}
