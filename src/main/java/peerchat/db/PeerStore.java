package peerchat.db;

import peerchat.core.OsType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/** Reads and writes the devices this device is paired with. */
public final class PeerStore {

    private final Database database;

    public PeerStore(Database database) {
        this.database = database;
    }

    /** Saves a peer. If the device was already paired, its entry (including the secret) is replaced. */
    public void save(Peer peer) throws SQLException {
        String sql = """
                INSERT INTO peers (device_id, name, os, last_ip, port, paired_at, shared_secret)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(device_id) DO UPDATE SET
                    name = excluded.name, os = excluded.os, last_ip = excluded.last_ip, port = excluded.port,
                    paired_at = excluded.paired_at, shared_secret = excluded.shared_secret""";
        try (Connection connection = database.open(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, peer.deviceId());
            statement.setString(2, peer.name());
            statement.setString(3, peer.os().name());
            statement.setString(4, peer.lastIp());
            statement.setInt(5, peer.port());
            statement.setLong(6, peer.pairedAt());
            statement.setString(7, Base64.getEncoder().encodeToString(peer.secret()));
            statement.executeUpdate();
        }
    }

    public Optional<Peer> find(String deviceId) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT device_id, name, os, last_ip, port, paired_at, shared_secret FROM peers WHERE device_id = ?")) {
            statement.setString(1, deviceId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(read(rs)) : Optional.empty();
            }
        }
    }

    public boolean isPaired(String deviceId) throws SQLException {
        return find(deviceId).isPresent();
    }

    /** All paired devices, ordered by name. */
    public List<Peer> all() throws SQLException {
        List<Peer> peers = new ArrayList<>();
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT device_id, name, os, last_ip, port, paired_at, shared_secret FROM peers ORDER BY name COLLATE NOCASE, device_id");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                peers.add(read(rs));
            }
        }
        return peers;
    }

    /** Removes a pairing on this device only. Returns true if there was one. */
    public boolean delete(String deviceId) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM peers WHERE device_id = ?")) {
            statement.setString(1, deviceId);
            return statement.executeUpdate() > 0;
        }
    }

    public void updateLastIp(String deviceId, String ip) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement("UPDATE peers SET last_ip = ? WHERE device_id = ?")) {
            statement.setString(1, ip);
            statement.setString(2, deviceId);
            statement.executeUpdate();
        }
    }

    private static Peer read(ResultSet rs) throws SQLException {
        String secret = rs.getString("shared_secret");
        return new Peer(
                rs.getString("device_id"),
                rs.getString("name"),
                OsType.parse(rs.getString("os")),
                rs.getString("last_ip"),
                rs.getInt("port"),
                rs.getLong("paired_at"),
                secret == null ? new byte[0] : Base64.getDecoder().decode(secret));
    }
}
