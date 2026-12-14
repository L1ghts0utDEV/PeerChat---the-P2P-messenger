package peerchat.presence;

import peerchat.core.LocalIdentity;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.db.SettingsStore;
import peerchat.net.Frame;
import peerchat.net.PeerClient;
import peerchat.net.PeerInfo;
import peerchat.net.PeerServer;
import peerchat.net.Protocol;
import peerchat.net.ProtocolException;
import peerchat.net.Signing;

import java.io.IOException;
import java.net.InetAddress;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Who is online. A device is "online" while PeerChat is running and its window is not minimized (and Ghost Mode is
 * off). Each device tells its paired devices when that changes and repeats it every 30 seconds; a device that has not
 * been heard from for 90 seconds counts as offline, which also covers crashes and a switched-off computer.
 *
 * <p>Everything is signed with the pairing key, like chat messages, so a stranger on the network cannot make someone
 * look online or offline. Presence is only a hint for the display. It never decides whether a message is sent: a
 * device in Ghost Mode still receives everything.
 *
 * <p>Commands (see PROTOCOL.md): {@code PRESENCE sender state seq sig} is answered with {@code PRESENCE_OK};
 * {@code PRESENCE_QUERY sender sig} is answered with a signed {@code PRESENCE} of the answering device. Unknown senders
 * and wrong signatures both get {@code ERROR NOT_PAIRED}.
 */
public final class PresenceService implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger("peerchat.presence");

    public static final String ONLINE = "ONLINE";
    public static final String OFFLINE = "OFFLINE";
    public static final String GHOST_KEY = "ghost_mode";

    private static final int CONNECT_TIMEOUT_MS = 1000;
    private static final int READ_TIMEOUT_MS = 2000;
    private static final long GOODBYE_WAIT_MS = 1500;

    /**
     * @param debounceMillis how long to wait after the window state changes before telling the others (a quick
     *                       minimize and restore then sends nothing)
     * @param heartbeatMillis how often an online device repeats that it is online
     * @param timeoutMillis  how long without news until a device counts as offline
     * @param checkMillis    how often to look for devices that have gone quiet
     */
    public record Timing(long debounceMillis, long heartbeatMillis, long timeoutMillis, long checkMillis) {
        public static final Timing DEFAULT = new Timing(1_000, 30_000, 90_000, 10_000);
    }

    /** What is known about one other device. Only touched while holding its own lock. */
    private static final class Seen {
        boolean known;
        long lastSeq;
        long lastAccepted;
        boolean online;
    }

    private final LocalIdentity me;
    private final PeerStore peers;
    private final SettingsStore settings;
    private final PresenceListener listener;
    private final LongSupplier clock;
    private final Timing timing;

    private final Map<String, Seen> seen = new HashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "peerchat-presence");
        thread.setDaemon(true);
        return thread;
    });
    private final ExecutorService network = Executors.newVirtualThreadPerTaskExecutor();

    private volatile boolean windowActive = true;
    private volatile boolean ghost;
    private volatile String lastBroadcast;
    private volatile boolean closed;
    private long lastSeqSent;
    private ScheduledFuture<?> pendingPush;

    public PresenceService(LocalIdentity me, PeerStore peers, SettingsStore settings, PresenceListener listener) {
        this(me, peers, settings, listener, System::currentTimeMillis, Timing.DEFAULT);
    }

    public PresenceService(LocalIdentity me, PeerStore peers, SettingsStore settings, PresenceListener listener,
                           LongSupplier clock, Timing timing) {
        this.me = me;
        this.peers = peers;
        this.settings = settings;
        this.listener = listener;
        this.clock = clock;
        this.timing = timing;
        try {
            this.ghost = settings.getBoolean(GHOST_KEY, false);
        } catch (SQLException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not read Ghost Mode: {0}", e.getMessage());
        }
    }

    public void register(PeerServer server) {
        server.register(Protocol.PRESENCE, this::onPresence);
        server.register(Protocol.PRESENCE_QUERY, this::onQuery);
    }

    /** Starts the heartbeat, tells the paired devices that this one is up and asks them how they are. */
    public void start() {
        scheduler.scheduleWithFixedDelay(() -> guarded(this::heartbeat),
                timing.heartbeatMillis(), timing.heartbeatMillis(), TimeUnit.MILLISECONDS);
        scheduler.scheduleWithFixedDelay(() -> guarded(this::expire),
                timing.checkMillis(), timing.checkMillis(), TimeUnit.MILLISECONDS);
        scheduler.execute(() -> guarded(() -> pushState(true)));
        queryAll();
    }

    // ------------------------------------------------------------------ what this device says about itself

    /** True while this device is hidden: it always looks offline and does not show up in scans. */
    public boolean ghostMode() {
        return ghost;
    }

    public void setGhostMode(boolean on) throws SQLException {
        settings.putBoolean(GHOST_KEY, on);
        ghost = on;
        try {
            scheduler.execute(() -> guarded(() -> pushState(false)));
        } catch (RuntimeException ignored) {
            // already shut down
        }
    }

    /** Called when the window is shown, minimized or restored. */
    public void setWindowActive(boolean active) {
        if (windowActive == active) return;
        windowActive = active;
        schedulePush();
    }

    /** What this device tells others right now. */
    public String ownState() {
        return !ghost && windowActive ? ONLINE : OFFLINE;
    }

    private synchronized void schedulePush() {
        if (closed) return;
        if (pendingPush != null) pendingPush.cancel(false);
        try {
            pendingPush = scheduler.schedule(() -> guarded(() -> pushState(false)),
                    timing.debounceMillis(), TimeUnit.MILLISECONDS);
        } catch (RuntimeException ignored) {
            // already shut down
        }
    }

    private void pushState(boolean force) {
        String state = ownState();
        if (!force && state.equals(lastBroadcast)) return;
        lastBroadcast = state;
        broadcast(state);
    }

    private void heartbeat() {
        if (ONLINE.equals(ownState())) broadcast(ONLINE);
    }

    private void broadcast(String state) {
        long seq = nextSeq();
        List<Peer> all;
        try {
            all = peers.all();
        } catch (SQLException e) {
            return;
        }
        for (Peer peer : all) {
            try {
                network.execute(() -> sendState(peer, state, seq));
            } catch (RuntimeException ignored) {
                // shutting down
            }
        }
    }

    private void sendState(Peer peer, String state, long seq) {
        String seqText = String.valueOf(seq);
        Frame frame = Frame.of(Protocol.PRESENCE, me.deviceId(), state, seqText,
                Signing.sign(peer.secret(), Protocol.PRESENCE, me.deviceId(), state, seqText));
        try {
            PeerClient.request(peer.lastIp(), peer.port(), frame, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
        } catch (IOException ignored) {
            // the device is off or not reachable; it will ask when it starts
        }
    }

    private synchronized long nextSeq() {
        lastSeqSent = Math.max(clock.getAsLong(), lastSeqSent + 1);
        return lastSeqSent;
    }

    /** Right after pairing: tell the new device our state and ask for its state. */
    public void peerPaired(String deviceId) {
        Optional<Peer> peer;
        try {
            peer = peers.find(deviceId.toLowerCase());
        } catch (SQLException e) {
            return;
        }
        peer.ifPresent(p -> {
            try {
                network.execute(() -> {
                    sendState(p, ownState(), nextSeq());
                    query(p);
                });
            } catch (RuntimeException ignored) {
                // shutting down
            }
        });
    }

    private void queryAll() {
        List<Peer> all;
        try {
            all = peers.all();
        } catch (SQLException e) {
            return;
        }
        for (Peer peer : all) {
            try {
                network.execute(() -> query(peer));
            } catch (RuntimeException ignored) {
                // shutting down
            }
        }
    }

    private void query(Peer peer) {
        Frame request = Frame.of(Protocol.PRESENCE_QUERY, me.deviceId(),
                Signing.sign(peer.secret(), Protocol.PRESENCE_QUERY, me.deviceId()));
        try {
            Frame reply = PeerClient.request(peer.lastIp(), peer.port(), request, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
            if (!reply.command().equals(Protocol.PRESENCE) || reply.argCount() < 4) return;
            String sender = reply.arg(0);
            String state = reply.arg(1);
            String seqText = reply.arg(2);
            if (!sender.equalsIgnoreCase(peer.deviceId()) || !validState(state)) return;
            long seq = Long.parseLong(seqText);
            if (!Signing.verify(peer.secret(), Protocol.PRESENCE, List.of(sender, state, seqText), reply.arg(3))) return;
            apply(peer.deviceId(), state.equals(ONLINE), seq);
        } catch (IOException | RuntimeException ignored) {
            // not reachable, or not a valid answer: stays as it was
        }
    }

    // ------------------------------------------------------------------ what other devices say

    private Frame onPresence(Frame request, InetAddress remote) throws Exception {
        if (request.argCount() < 4) throw new ProtocolException("PRESENCE needs 4 arguments");
        String senderId = request.arg(0);
        String state = request.arg(1);
        String seqText = request.arg(2);
        String signature = request.arg(3);
        if (!PeerInfo.isUuid(senderId)) throw new ProtocolException("Invalid sender ID");
        if (!validState(state)) throw new ProtocolException("Invalid state");
        long seq;
        try {
            seq = Long.parseLong(seqText);
        } catch (NumberFormatException e) {
            throw new ProtocolException("Invalid sequence number");
        }
        Optional<Peer> peer = peers.find(senderId.toLowerCase());
        if (peer.isEmpty() || !Signing.verify(peer.get().secret(), Protocol.PRESENCE,
                List.of(senderId, state, seqText), signature)) {
            return Frame.error(Protocol.ERR_NOT_PAIRED, "Not paired");
        }
        apply(peer.get().deviceId(), state.equals(ONLINE), seq);
        return Frame.of(Protocol.PRESENCE_OK);
    }

    private Frame onQuery(Frame request, InetAddress remote) throws Exception {
        if (request.argCount() < 2) throw new ProtocolException("PRESENCE_QUERY needs 2 arguments");
        String senderId = request.arg(0);
        if (!PeerInfo.isUuid(senderId)) throw new ProtocolException("Invalid sender ID");
        Optional<Peer> peer = peers.find(senderId.toLowerCase());
        if (peer.isEmpty() || !Signing.verify(peer.get().secret(), Protocol.PRESENCE_QUERY,
                List.of(senderId), request.arg(1))) {
            return Frame.error(Protocol.ERR_NOT_PAIRED, "Not paired");
        }
        String state = ownState();
        String seqText = String.valueOf(nextSeq());
        return Frame.of(Protocol.PRESENCE, me.deviceId(), state, seqText,
                Signing.sign(peer.get().secret(), Protocol.PRESENCE, me.deviceId(), state, seqText));
    }

    private static boolean validState(String state) {
        return state.equals(ONLINE) || state.equals(OFFLINE);
    }

    /**
     * Takes in a signed message. An older or repeated sequence number is ignored, so a recorded message cannot be
     * played back later. The exception is a device that has been quiet for longer than the timeout: from that one
     * anything validly signed is accepted, which keeps a device whose clock was set back from staying "offline".
     */
    private void apply(String deviceId, boolean online, long seq) {
        Seen entry;
        synchronized (seen) {
            entry = seen.computeIfAbsent(deviceId, id -> new Seen());
        }
        boolean changed;
        synchronized (entry) {
            long now = clock.getAsLong();
            boolean fresh = !entry.known || seq > entry.lastSeq || now - entry.lastAccepted > timing.timeoutMillis();
            if (!fresh) return;
            changed = !entry.known ? online : entry.online != online;
            entry.known = true;
            entry.lastSeq = seq;
            entry.lastAccepted = now;
            entry.online = online;
        }
        if (changed) notifyListener(deviceId, online);
    }

    /** Marks devices that have gone quiet as offline. */
    private void expire() {
        List<String> gone = new java.util.ArrayList<>();
        synchronized (seen) {
            for (Map.Entry<String, Seen> e : seen.entrySet()) {
                Seen entry = e.getValue();
                synchronized (entry) {
                    if (entry.online && clock.getAsLong() - entry.lastAccepted > timing.timeoutMillis()) {
                        entry.online = false;
                        gone.add(e.getKey());
                    }
                }
            }
        }
        for (String id : gone) notifyListener(id, false);
    }

    /** True if the device announced itself recently and has not said goodbye. */
    public boolean isOnline(String deviceId) {
        Seen entry;
        synchronized (seen) {
            entry = seen.get(deviceId.toLowerCase());
        }
        if (entry == null) return false;
        synchronized (entry) {
            return entry.online && clock.getAsLong() - entry.lastAccepted <= timing.timeoutMillis();
        }
    }

    private void notifyListener(String deviceId, boolean online) {
        try {
            listener.onPresenceChanged(deviceId, online);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Presence listener failed", e);
        }
    }

    private static void guarded(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Presence task failed", e);
        }
    }

    // ------------------------------------------------------------------ shutting down

    /** Says goodbye to the paired devices (if they think this one is online) and stops. */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        scheduler.shutdownNow();
        try {
            // a task that is just reading the database must be finished when close() returns, like in PeerServer
            scheduler.awaitTermination(GOODBYE_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (ONLINE.equals(lastBroadcast)) {
            lastBroadcast = OFFLINE;
            broadcastOffline();
        }
        network.shutdown();
        try {
            if (!network.awaitTermination(GOODBYE_WAIT_MS, TimeUnit.MILLISECONDS)) network.shutdownNow();
        } catch (InterruptedException e) {
            network.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void broadcastOffline() {
        long seq = nextSeq();
        try {
            for (Peer peer : peers.all()) {
                network.execute(() -> sendState(peer, OFFLINE, seq));
            }
        } catch (SQLException | RuntimeException ignored) {
            // best effort
        }
    }

    /** For tests: stops like a crash would, without saying goodbye. */
    void crash() {
        closed = true;
        scheduler.shutdownNow();
        network.shutdownNow();
    }
}
