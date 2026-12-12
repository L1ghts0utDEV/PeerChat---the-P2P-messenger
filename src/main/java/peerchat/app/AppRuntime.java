package peerchat.app;

import peerchat.net.Protocol;
import peerchat.net.Frame;
import java.util.concurrent.atomic.AtomicReference;
import peerchat.chat.MessagingService;
import peerchat.chat.SecureLocator;
import peerchat.core.AppConfig;
import peerchat.core.FilePermissions;
import peerchat.core.LegacyData;
import peerchat.core.LocalIdentity;
import peerchat.db.Database;
import peerchat.db.MessageStore;
import peerchat.db.PeerStore;
import peerchat.db.SettingsStore;
import peerchat.net.CoreHandlers;
import peerchat.net.NetworkScanner;
import peerchat.net.PeerInfo;
import peerchat.net.PeerServer;
import peerchat.pairing.PairingService;
import peerchat.presence.PresenceService;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Consumer;

/**
 * Everything that makes up a running PeerChat device, without any user interface: identity, database, server,
 * pairing and messaging. The window and the console both sit on top of this.
 */
public final class AppRuntime implements AutoCloseable {

    private final AppConfig config;
    private final LocalIdentity me;
    private final Database database;
    private final PeerStore peers;
    private final MessageStore messages;
    private final EventHub events;
    private final PeerServer server;
    private final PairingService pairing;
    private final MessagingService messaging;
    private final PresenceService presence;
    private final int interruptedMessages;
    private final AtomicReference<Runnable> showHandler;

    private AppRuntime(AppConfig config, LocalIdentity me, Database database, PeerStore peers, MessageStore messages,
                       EventHub events, PeerServer server, PairingService pairing, MessagingService messaging,
                       PresenceService presence, int interruptedMessages, AtomicReference<Runnable> showHandler) {
        this.config = config;
        this.me = me;
        this.database = database;
        this.peers = peers;
        this.messages = messages;
        this.events = events;
        this.server = server;
        this.pairing = pairing;
        this.messaging = messaging;
        this.presence = presence;
        this.interruptedMessages = interruptedMessages;
        this.showHandler = showHandler;
    }

    /**
     * Starts this device: loads the identity, opens the database, and starts listening.
     *
     * @throws IOException  if the port cannot be used (for example because PeerChat is already running)
     * @throws SQLException if the database cannot be opened
     */
    public static AppRuntime start(AppConfig config) throws IOException, SQLException {
        LegacyData.migrate(config);
        FilePermissions.protectDataDir(config.dataDir());
        LocalIdentity me = LocalIdentity.load(config);
        Database database = new Database(config.databaseFile());
        FilePermissions.protectFiles(config.dataDir());
        PeerStore peers = new PeerStore(database);
        MessageStore messages = new MessageStore(database);
        int interrupted = messages.failPending();

        EventHub events = new EventHub();
        PeerServer server = new PeerServer(config.port());
        PairingService pairing = new PairingService(me, peers, events, server::port);
        SecureLocator locator = new SecureLocator(me, peers);
        MessagingService messaging = new MessagingService(me, peers, messages, events, locator);
        PresenceService presence = new PresenceService(me, peers, new SettingsStore(database), events);
        CoreHandlers.register(server, me, presence::ghostMode);
        pairing.register(server);
        messaging.register(server);
        locator.register(server);
        presence.register(server);
        AtomicReference<Runnable> showHandler = new AtomicReference<>();
        registerLocalCommands(server, showHandler);
        try {
            server.start();
        } catch (IOException e) {
            pairing.close();
            messaging.close();
            presence.close();
            throw e;
        }
        presence.start();
        return new AppRuntime(config, me, database, peers, messages, events, server, pairing, messaging, presence,
                interrupted, showHandler);
    }

    /**
     * LOCAL_PING and LOCAL_SHOW let a second PeerChat on this computer find the first one. They are answered only
     * when the request really comes from this computer; anybody else gets UNKNOWN_COMMAND, as before.
     */
    private static void registerLocalCommands(PeerServer server, AtomicReference<Runnable> showHandler) {
        server.register(Protocol.LOCAL_PING, (request, remote) -> remote.isLoopbackAddress()
                ? Frame.of(Protocol.LOCAL_OK)
                : Frame.error(Protocol.ERR_UNKNOWN_COMMAND, Protocol.LOCAL_PING));
        server.register(Protocol.LOCAL_SHOW, (request, remote) -> {
            Runnable action = showHandler.get();
            if (!remote.isLoopbackAddress() || action == null) {
                return Frame.error(Protocol.ERR_UNKNOWN_COMMAND, Protocol.LOCAL_SHOW);
            }
            action.run();
            return Frame.of(Protocol.LOCAL_OK);
        });
    }

    /** What to do when a second PeerChat asks this one to show itself (the window sets this). */
    public void setShowHandler(Runnable action) {
        showHandler.set(action);
    }

    public AppConfig config() {
        return config;
    }

    public LocalIdentity me() {
        return me;
    }

    public Database database() {
        return database;
    }

    public PeerStore peers() {
        return peers;
    }

    public MessageStore messages() {
        return messages;
    }

    public EventHub events() {
        return events;
    }

    public PairingService pairing() {
        return pairing;
    }

    public MessagingService messaging() {
        return messaging;
    }

    /** The port the server is really listening on. */
    public PresenceService presence() {
        return presence;
    }

    public int port() {
        return server.port();
    }

    /** How many messages were still being sent when the app was last closed (now marked as not delivered). */
    public int interruptedMessages() {
        return interruptedMessages;
    }

    /**
     * Scans the home network for other PeerChat devices (takes about two seconds, call it from a background thread).
     * Returns an empty list if this device has no home network address.
     */
    public List<PeerInfo> scanNetwork(Consumer<PeerInfo> onFound) {
        if (me.lanIp() == null) return List.of();
        return new NetworkScanner(config.port()).scan(me.lanIp(), me.deviceId(), onFound);
    }

    @Override
    public void close() {
        presence.close(); // says goodbye while the network is still up
        server.close();
        pairing.close();
        messaging.close();
    }
}
