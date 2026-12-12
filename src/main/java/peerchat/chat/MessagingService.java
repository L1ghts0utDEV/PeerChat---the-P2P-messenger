package peerchat.chat;

import peerchat.core.LocalIdentity;
import peerchat.db.MessageStatus;
import peerchat.db.MessageStore;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.db.StoredMessage;
import peerchat.net.ChatCipher;
import peerchat.net.Frame;
import peerchat.net.PeerClient;
import peerchat.net.PeerInfo;
import peerchat.net.PeerServer;
import peerchat.net.Protocol;
import peerchat.net.ProtocolException;
import peerchat.net.Signing;

import java.io.IOException;
import java.net.InetAddress;
import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Sending and receiving chat messages, and unpairing.
 *
 * Message text travels encrypted (CHATE, see ChatCipher). Every CHATE and UNPAIR command is also signed with the
 * key from pairing. A device that is not paired, or whose signature is wrong, gets the same answer: NOT_PAIRED.
 * Nothing from it is stored or shown.
 */
public final class MessagingService implements AutoCloseable {

    private static final String SCOPE_DIRECT = "DIRECT";
    private static final String SCOPE_EVERYONE = "EVERYONE";
    private static final System.Logger LOG = System.getLogger("peerchat.chat");

    private final LocalIdentity me;
    private final PeerStore peers;
    private final MessageStore messages;
    private final MessageListener listener;
    private final PeerLocator locator;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    public MessagingService(LocalIdentity me, PeerStore peers, MessageStore messages, MessageListener listener,
                            PeerLocator locator) {
        this.me = me;
        this.peers = peers;
        this.messages = messages;
        this.listener = listener;
        this.locator = locator;
    }

    /** Makes the server answer CHAT and UNPAIR. */
    public void register(PeerServer server) {
        server.register(Protocol.CHATE, this::onChat);
        server.register(Protocol.UNPAIR, this::onUnpair);
    }

    // ------------------------------------------------------------------ sending

    /**
     * Sends a message to a chat: Rooms.SELF, Rooms.EVERYONE (all paired devices), or the device ID of one
     * paired device. The message is saved first and returned at once; delivery continues in the background.
     *
     * @throws IllegalArgumentException if the text is empty or too long, or the device is not paired
     */
    public SendHandle send(String roomId, String text) throws SQLException {
        String cleaned = TextRules.clean(text);
        String msgId = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();

        if (roomId.equals(Rooms.SELF)) {
            StoredMessage note = messages.saveSent(msgId, Rooms.SELF, me.deviceId(), me.deviceId(), cleaned, now,
                    MessageStatus.DELIVERED);
            return new SendHandle(note, CompletableFuture.completedFuture(
                    new DeliveryReport(msgId, MessageStatus.DELIVERED, Map.of())));
        }

        List<Peer> recipients;
        String scope;
        String recipientId;
        if (roomId.equals(Rooms.EVERYONE)) {
            recipients = peers.all();
            scope = SCOPE_EVERYONE;
            recipientId = Rooms.EVERYONE;
        } else {
            Peer peer = peers.find(roomId).orElseThrow(
                    () -> new IllegalArgumentException("You are not paired with that device"));
            recipients = List.of(peer);
            scope = SCOPE_DIRECT;
            recipientId = peer.deviceId();
        }

        StoredMessage message = messages.saveSent(msgId, roomId, me.deviceId(), recipientId, cleaned, now,
                MessageStatus.PENDING);
        return new SendHandle(message, dispatch(message, scope, recipients));
    }

    /**
     * Tries again to deliver a message that failed or only partly arrived. Devices that already have it
     * recognise it by its ID and do not show it twice.
     */
    public SendHandle retry(String msgId) throws SQLException {
        StoredMessage message = messages.find(msgId).orElseThrow(() -> new IllegalArgumentException("Unknown message"));
        if (!message.senderId().equals(me.deviceId()) || message.roomId().equals(Rooms.SELF)) {
            throw new IllegalArgumentException("Only messages you sent to other devices can be sent again");
        }
        List<Peer> recipients;
        String scope;
        if (message.roomId().equals(Rooms.EVERYONE)) {
            recipients = peers.all();
            scope = SCOPE_EVERYONE;
        } else {
            recipients = peers.find(message.roomId()).map(List::of).orElse(List.of());
            scope = SCOPE_DIRECT;
        }
        messages.updateStatus(msgId, MessageStatus.PENDING);
        StoredMessage pending = message.withStatus(MessageStatus.PENDING);
        return new SendHandle(pending, dispatch(pending, scope, recipients));
    }

    private CompletableFuture<DeliveryReport> dispatch(StoredMessage message, String scope, List<Peer> recipients) {
        return CompletableFuture.supplyAsync(() -> {
            Map<String, DeliveryResult> results = new ConcurrentHashMap<>();
            List<CompletableFuture<Void>> jobs = new ArrayList<>();
            for (Peer peer : recipients) {
                jobs.add(CompletableFuture.runAsync(
                        () -> results.put(peer.deviceId(), deliver(peer, message, scope)), workers));
            }
            jobs.forEach(CompletableFuture::join);

            MessageStatus status = summarise(results, recipients.size());
            StoredMessage finished = message.withStatus(status);
            try {
                messages.updateStatus(message.msgId(), status);
            } catch (SQLException e) {
                LOG.log(System.Logger.Level.ERROR, "Could not save the delivery status", e);
            }
            try {
                listener.onStatusChanged(finished);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Message listener failed", e);
            }
            return new DeliveryReport(message.msgId(), status, Map.copyOf(results));
        }, workers);
    }

    private static MessageStatus summarise(Map<String, DeliveryResult> results, int recipientCount) {
        if (recipientCount == 0) return MessageStatus.FAILED;
        long delivered = results.values().stream().filter(r -> r == DeliveryResult.DELIVERED).count();
        if (delivered == recipientCount) return MessageStatus.DELIVERED;
        return delivered == 0 ? MessageStatus.FAILED : MessageStatus.PARTIAL;
    }

    private DeliveryResult deliver(Peer peer, StoredMessage message, String scope) {
        ChatCipher.Sealed sealed = ChatCipher.seal(peer.secret(), message.msgId(), me.deviceId(), scope, message.content());
        Frame request = Frame.of(Protocol.CHATE, message.msgId(), me.deviceId(), scope, sealed.nonce(), sealed.ciphertext(),
                Signing.sign(peer.secret(), Protocol.CHATE, message.msgId(), me.deviceId(), scope, sealed.nonce(),
                        sealed.ciphertext()));

        DeliveryResult first = attempt(peer.lastIp(), peer.port(), request, message.msgId());
        if (first != DeliveryResult.UNREACHABLE) return first;

        // The device may have a new address (the router hands them out): look for it once.
        Optional<PeerInfo> found = locator.locate(peer.deviceId());
        if (found.isEmpty() || found.get().host().equals(peer.lastIp())) return DeliveryResult.UNREACHABLE;
        DeliveryResult second = attempt(found.get().host(), peer.port(), request, message.msgId());
        if (second == DeliveryResult.DELIVERED) {
            try {
                peers.updateLastIp(peer.deviceId(), found.get().host());
            } catch (SQLException e) {
                LOG.log(System.Logger.Level.WARNING, "Could not save the new address: {0}", e.getMessage());
            }
        }
        return second;
    }

    /** A "too many connections" answer is only a request to wait a moment: it is tried again this many times. */
    private static final int BUSY_RETRIES = 6;
    private static final long BUSY_PAUSE_MILLIS = 100;

    private DeliveryResult attempt(String host, int port, Frame request, String msgId) {
        try {
            Frame reply = PeerClient.request(host, port, request);
            for (int retry = 0; isBusy(reply) && retry < BUSY_RETRIES; retry++) {
                // a little longer each time, with some chance so that many waiting messages do not all come back together
                Thread.sleep(BUSY_PAUSE_MILLIS * (retry + 1) + ThreadLocalRandom.current().nextLong(BUSY_PAUSE_MILLIS));
                reply = PeerClient.request(host, port, request);
            }
            if (reply.command().equals(Protocol.CHAT_ACK) && reply.argCount() >= 1
                    && reply.arg(0).equalsIgnoreCase(msgId)) {
                return DeliveryResult.DELIVERED;
            }
            if (reply.isError(Protocol.ERR_UNKNOWN_COMMAND)) {
                return DeliveryResult.NEEDS_UPDATE; // an older PeerChat that does not know CHATE
            }
            if (reply.command().equals(Protocol.ERROR) && reply.argCount() >= 1
                    && reply.arg(0).equals(Protocol.ERR_NOT_PAIRED)) {
                return DeliveryResult.NOT_PAIRED;
            }
            return DeliveryResult.ERROR;
        } catch (IOException e) {
            return DeliveryResult.UNREACHABLE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return DeliveryResult.ERROR;
        }
    }

    private static boolean isBusy(Frame reply) {
        return reply.command().equals(Protocol.ERROR) && reply.argCount() >= 1 && reply.arg(0).equals(Protocol.ERR_BUSY);
    }

    // ------------------------------------------------------------------ receiving

    private Frame onChat(Frame request, InetAddress remote) throws Exception {
        if (request.argCount() < 6) throw new ProtocolException("CHATE needs 6 arguments");
        String msgId = request.arg(0);
        String senderId = request.arg(1);
        String scope = request.arg(2);
        String nonce = request.arg(3);
        String ciphertext = request.arg(4);
        String signature = request.arg(5);

        if (!PeerInfo.isUuid(msgId)) throw new ProtocolException("Invalid message ID");
        if (!PeerInfo.isUuid(senderId)) throw new ProtocolException("Invalid sender ID");
        if (!scope.equals(SCOPE_DIRECT) && !scope.equals(SCOPE_EVERYONE)) throw new ProtocolException("Invalid scope");

        Optional<Peer> peer = peers.find(senderId.toLowerCase());
        if (peer.isEmpty() || !Signing.verify(peer.get().secret(), Protocol.CHATE,
                List.of(msgId, senderId, scope, nonce, ciphertext), signature)) {
            return Frame.error(Protocol.ERR_NOT_PAIRED, "Not paired");
        }

        String text;
        try {
            text = ChatCipher.open(peer.get().secret(), msgId, senderId, scope, nonce, ciphertext);
        } catch (GeneralSecurityException e) {
            throw new ProtocolException("The message could not be decrypted");
        }
        String cleaned;
        try {
            cleaned = TextRules.clean(text);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException(e.getMessage());
        }

        boolean everyone = scope.equals(SCOPE_EVERYONE);
        Optional<StoredMessage> saved = messages.saveReceived(msgId.toLowerCase(),
                everyone ? Rooms.EVERYONE : peer.get().deviceId(), peer.get().deviceId(),
                everyone ? Rooms.EVERYONE : me.deviceId(), cleaned, System.currentTimeMillis());
        saved.ifPresent(message -> {
            try {
                listener.onMessageReceived(message);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Message listener failed", e);
            }
        });
        return Frame.of(Protocol.CHAT_ACK, msgId);
    }

    // ------------------------------------------------------------------ unpairing

    /**
     * Removes the pairing on this device at once, and tells the other device in the background so that it
     * removes it too. Returns empty if there was no such pairing.
     */
    public Optional<UnpairHandle> unpair(String deviceId) throws SQLException {
        Optional<Peer> peer = peers.find(deviceId);
        if (peer.isEmpty()) return Optional.empty();
        peers.delete(deviceId);
        CompletableFuture<Boolean> informed = CompletableFuture.supplyAsync(() -> informPeer(peer.get()), workers);
        return Optional.of(new UnpairHandle(peer.get(), informed));
    }

    private boolean informPeer(Peer peer) {
        Frame request = Frame.of(Protocol.UNPAIR, me.deviceId(),
                Signing.sign(peer.secret(), Protocol.UNPAIR, me.deviceId()));
        try {
            Frame reply = PeerClient.request(peer.lastIp(), peer.port(), request);
            return reply.command().equals(Protocol.UNPAIR_OK);
        } catch (IOException e) {
            return false;
        }
    }

    private Frame onUnpair(Frame request, InetAddress remote) throws Exception {
        if (request.argCount() < 2) throw new ProtocolException("UNPAIR needs 2 arguments");
        String senderId = request.arg(0);
        if (!PeerInfo.isUuid(senderId)) throw new ProtocolException("Invalid sender ID");

        Optional<Peer> peer = peers.find(senderId.toLowerCase());
        if (peer.isEmpty() || !Signing.verify(peer.get().secret(), Protocol.UNPAIR,
                List.of(senderId), request.arg(1))) {
            return Frame.error(Protocol.ERR_NOT_PAIRED, "Not paired");
        }
        peers.delete(peer.get().deviceId());
        try {
            listener.onPeerUnpaired(peer.get());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Message listener failed", e);
        }
        return Frame.of(Protocol.UNPAIR_OK);
    }

    @Override
    public void close() {
        workers.shutdown();
    }
}
