package peerchat.cli;

import peerchat.chat.DeliveryReport;
import peerchat.chat.DeliveryResult;
import peerchat.chat.MessagingService;
import peerchat.chat.Rooms;
import peerchat.chat.SendHandle;
import peerchat.chat.UnpairHandle;
import peerchat.core.AppConfig;
import peerchat.core.LocalIdentity;
import peerchat.db.MessageStatus;
import peerchat.db.MessageStore;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.db.StoredMessage;
import peerchat.net.NetworkScanner;
import peerchat.net.PeerClient;
import peerchat.net.PeerInfo;
import peerchat.net.Protocol;
import peerchat.pairing.PairResult;
import peerchat.pairing.PairingAttempt;
import peerchat.pairing.PairingService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * A small text interface for testing. It is replaced by the window in a later step.
 */
public final class ConsoleShell {

    private final AppConfig config;
    private final LocalIdentity me;
    private final PeerStore peers;
    private final MessageStore messages;
    private final PairingService pairing;
    private final MessagingService messaging;
    private final BufferedReader in = new BufferedReader(new InputStreamReader(System.in));

    /** Result of the last scan, so that "pair 1" can refer to it. */
    private List<PeerInfo> lastScan = new ArrayList<>();

    public ConsoleShell(AppConfig config, LocalIdentity me, PeerStore peers, MessageStore messages,
                        PairingService pairing, MessagingService messaging) {
        this.config = config;
        this.me = me;
        this.peers = peers;
        this.messages = messages;
        this.pairing = pairing;
        this.messaging = messaging;
    }

    /** Runs until the user types quit. If there is no console input at all, waits until the program is stopped. */
    public void run() {
        printHelp();
        while (true) {
            System.out.print("> ");
            System.out.flush();
            String line = readLine();
            if (line == null) {
                System.out.println("(no console input, running until stopped)");
                waitForever();
                return;
            }
            String[] words = line.trim().split("\\s+", 3);
            String command = words[0].toLowerCase();
            try {
                switch (command) {
                    case "" -> { }
                    case "help" -> printHelp();
                    case "info" -> info();
                    case "scan" -> scan();
                    case "whois" -> whois(words);
                    case "pair" -> pair(words);
                    case "reject" -> reject();
                    case "peers" -> listPeers();
                    case "unpair" -> unpair(words);
                    case "send" -> send(words);
                    case "history" -> history(words);
                    case "retry" -> retry();
                    case "quit", "exit", "stop" -> {
                        return;
                    }
                    default -> System.out.println("Unknown command. Type help.");
                }
            } catch (SQLException e) {
                System.out.println("Database problem: " + e.getMessage());
            }
        }
    }

    private String readLine() {
        try {
            return in.readLine();
        } catch (IOException e) {
            return null;
        }
    }

    private void printHelp() {
        System.out.println("Commands:");
        System.out.println("  scan                       find other PeerChat devices in the home network (numbered)");
        System.out.println("  pair <number|host> [port]  pair with a scanned device (by number) or a host");
        System.out.println("  reject                     refuse the pairing request that is showing a code here");
        System.out.println("  peers                      list paired devices (numbered)");
        System.out.println("  send <me|all|number> <text>  send a message: me = note to yourself, all = everyone paired,");
        System.out.println("                             number = one paired device from the peers list");
        System.out.println("  history <me|all|number> [count]  show a chat (default: last 20 messages)");
        System.out.println("  retry                      send messages again that did not arrive");
        System.out.println("  unpair <number>            remove a paired device here and tell it to remove this one");
        System.out.println("  whois <host> [port]        ask one device who it is (default port " + config.port() + ")");
        System.out.println("  info                       show this device");
        System.out.println("  quit                       stop");
    }

    private void info() {
        System.out.println("This device: " + me.deviceName() + " (" + me.os() + ")");
        System.out.println("  ID  : " + me.deviceId());
        System.out.println("  IP  : " + me.lanIp() + "  port " + config.port());
    }

    private void scan() throws SQLException {
        if (me.lanIp() == null) {
            System.out.println("No home network address found, cannot scan.");
            return;
        }
        System.out.println("Scanning the network around " + me.lanIp() + " on port " + config.port() + " ...");
        long start = System.nanoTime();
        List<PeerInfo> found = new NetworkScanner(config.port()).scan(me.lanIp(), me.deviceId(), null);
        double seconds = (System.nanoTime() - start) / 1e9;
        lastScan = found;
        for (int i = 0; i < found.size(); i++) {
            PeerInfo peer = found.get(i);
            String tag = peers.isPaired(peer.deviceId()) ? "  [paired]" : "";
            System.out.println("  " + (i + 1) + ". " + describe(peer) + tag);
        }
        System.out.printf("Scan finished: %d device(s) in %.1f s%n", found.size(), seconds);
    }

    private void whois(String[] words) {
        if (words.length < 2) {
            System.out.println("Usage: whois <host> [port]");
            return;
        }
        Integer port = parsePort(words, 2);
        if (port == null) return;
        try {
            PeerInfo peer = PeerClient.whoAmI(words[1], port, Protocol.CONNECT_TIMEOUT_MS, Protocol.READ_TIMEOUT_MS);
            System.out.println(describe(peer));
        } catch (IOException | IllegalArgumentException e) {
            System.out.println("No answer from " + words[1] + ":" + port + " (" + e.getMessage() + ")");
        }
    }

    private void pair(String[] words) {
        if (words.length < 2) {
            System.out.println("Usage: pair <number from the last scan | host> [port]");
            return;
        }
        String host = words[1];
        String expectedId = null;
        if (words[1].matches("\\d{1,3}")) {
            int number = Integer.parseInt(words[1]);
            if (number < 1 || number > lastScan.size()) {
                System.out.println("No device " + number + " in the last scan. Type scan first.");
                return;
            }
            PeerInfo chosen = lastScan.get(number - 1);
            host = chosen.host();
            expectedId = chosen.deviceId();
        }
        Integer port = parsePort(words, 2);
        if (port == null) return;

        PairingAttempt attempt;
        try {
            attempt = pairing.begin(host, port, expectedId);
        } catch (IOException e) {
            System.out.println("Could not start pairing: " + e.getMessage());
            return;
        }

        System.out.println("Asked " + attempt.remote().name() + " to pair.");
        System.out.println("Type the 6-digit code that is now showing on that device (or 'cancel'):");
        while (true) {
            System.out.print("code> ");
            System.out.flush();
            String typed = readLine();
            if (typed == null || typed.trim().equalsIgnoreCase("cancel") || typed.isBlank()) {
                attempt.cancel();
                System.out.println("Pairing cancelled.");
                return;
            }
            if (attempt.checkCode(typed)) break;
            if (attempt.triesLeft() == 0) {
                attempt.cancel();
                System.out.println("Wrong code three times. Pairing cancelled, please start again.");
                return;
            }
            System.out.println("That is not the code. " + attempt.triesLeft() + (attempt.triesLeft() == 1 ? " try left." : " tries left."));
        }

        try {
            PairResult result = attempt.complete();
            System.out.println(switch (result) {
                case PAIRED -> "Paired with " + attempt.remote().name() + ".";
                case NO_SESSION -> "The other device no longer has this request (rejected or expired). Please start again.";
                case BAD_PROOF -> "The other device did not accept the pairing. Please start again.";
                case LOCKED -> "The other device cancelled the request after too many wrong attempts.";
            });
        } catch (IOException e) {
            System.out.println("Pairing failed: " + e.getMessage());
        }
    }

    private void reject() {
        System.out.println(pairing.rejectPending() ? "Rejected." : "There is no pairing request waiting.");
    }

    private void listPeers() throws SQLException {
        List<Peer> all = peers.all();
        if (all.isEmpty()) {
            System.out.println("No paired devices yet. Use scan, then pair.");
            return;
        }
        for (int i = 0; i < all.size(); i++) {
            Peer peer = all.get(i);
            System.out.println("  " + (i + 1) + ". " + peer.name() + " (" + peer.os() + ") " + peer.lastIp()
                    + "  id=" + peer.deviceId());
        }
    }

    private void unpair(String[] words) throws SQLException {
        if (words.length < 2 || !words[1].matches("\\d{1,3}")) {
            System.out.println("Usage: unpair <number from the peers list>");
            return;
        }
        List<Peer> all = peers.all();
        int number = Integer.parseInt(words[1]);
        if (number < 1 || number > all.size()) {
            System.out.println("No paired device " + number + ".");
            return;
        }
        UnpairHandle handle = messaging.unpair(all.get(number - 1).deviceId()).orElse(null);
        if (handle == null) {
            System.out.println("No such paired device.");
            return;
        }
        String name = handle.peer().name();
        System.out.println("Removed " + name + " here. Telling it ...");
        boolean informed = waitFor(handle.peerInformed(), false);
        System.out.println(informed
                ? name + " removed the pairing too."
                : name + " could not be reached. It still lists this device until you unpair there too.");
    }

    private void send(String[] words) throws SQLException {
        if (words.length < 3) {
            System.out.println("Usage: send <me|all|number> <text>");
            return;
        }
        String room = resolveRoom(words[1]);
        if (room == null) return;
        SendHandle handle;
        try {
            handle = messaging.send(room, words[2]);
        } catch (IllegalArgumentException e) {
            System.out.println("Not sent: " + e.getMessage());
            return;
        }
        printOutcome(room, waitFor(handle.report(), null));
    }

    private void retry() throws SQLException {
        List<StoredMessage> waiting = messages.undelivered(me.deviceId());
        if (waiting.isEmpty()) {
            System.out.println("Nothing to send again.");
            return;
        }
        for (StoredMessage message : waiting) {
            System.out.println("Sending again: " + shorten(message.content()));
            try {
                printOutcome(message.roomId(), waitFor(messaging.retry(message.msgId()).report(), null));
            } catch (IllegalArgumentException e) {
                System.out.println("  not sent: " + e.getMessage());
            }
        }
    }

    private void printOutcome(String room, DeliveryReport report) throws SQLException {
        if (report == null) {
            System.out.println("Still sending (no answer yet). Check the history later.");
            return;
        }
        if (room.equals(Rooms.SELF)) {
            System.out.println("Saved.");
            return;
        }
        Map<String, String> names = nameMap();
        if (report.results().isEmpty()) {
            System.out.println("Not delivered: you have no paired devices yet. Use scan, then pair.");
            return;
        }
        long delivered = report.results().values().stream().filter(r -> r == DeliveryResult.DELIVERED).count();
        if (report.status() == MessageStatus.DELIVERED) {
            System.out.println(report.results().size() == 1
                    ? "Delivered to " + names.get(report.results().keySet().iterator().next()) + "."
                    : "Delivered to all " + report.results().size() + " devices.");
            return;
        }
        System.out.println((delivered == 0 ? "Not delivered." : "Delivered to " + delivered + " of "
                + report.results().size() + " devices.") + " Type retry to try again.");
        for (Map.Entry<String, DeliveryResult> entry : report.results().entrySet()) {
            if (entry.getValue() != DeliveryResult.DELIVERED) {
                System.out.println("  " + names.get(entry.getKey()) + ": " + describe(entry.getValue()));
            }
        }
    }

    private static String describe(DeliveryResult result) {
        return switch (result) {
            case DELIVERED -> "delivered";
            case UNREACHABLE -> "could not be reached (is PeerChat running there?)";
            case NOT_PAIRED -> "no longer recognises this pairing (unpair and pair again)";
            case NEEDS_UPDATE -> "runs an older PeerChat and needs an update";
            case ERROR -> "answered with an error";
        };
    }

    private void history(String[] words) throws SQLException {
        if (words.length < 2) {
            System.out.println("Usage: history <me|all|number> [count]");
            return;
        }
        String room = resolveRoom(words[1]);
        if (room == null) return;
        int count = 20;
        if (words.length >= 3) {
            try {
                count = Math.max(1, Math.min(500, Integer.parseInt(words[2].trim())));
            } catch (NumberFormatException e) {
                System.out.println("Invalid count: " + words[2]);
                return;
            }
        }
        List<StoredMessage> list = messages.history(room, count);
        if (list.isEmpty()) {
            System.out.println("No messages yet.");
            return;
        }
        Map<String, String> names = nameMap();
        for (StoredMessage message : list) {
            String sender = message.senderId().equals(me.deviceId()) ? "me"
                    : names.getOrDefault(message.senderId(), message.senderId().substring(0, 8));
            String mark = switch (message.status()) {
                case PENDING -> "   (sending ...)";
                case PARTIAL -> "   (delivered to some devices)";
                case FAILED -> room.equals(Rooms.SELF) ? "" : "   (NOT delivered)";
                default -> "";
            };
            System.out.println("[" + ConsoleMessageListener.time(message.timestamp()) + "] " + sender + ": "
                    + message.content() + mark);
        }
    }

    /** me, all or a number from the peers list. Prints a message and returns null if it is none of them. */
    private String resolveRoom(String word) throws SQLException {
        String lower = word.toLowerCase();
        if (lower.equals("me") || lower.equals("self")) return Rooms.SELF;
        if (lower.equals("all") || lower.equals("everyone")) return Rooms.EVERYONE;
        if (word.matches("\\d{1,3}")) {
            List<Peer> all = peers.all();
            int number = Integer.parseInt(word);
            if (number >= 1 && number <= all.size()) return all.get(number - 1).deviceId();
            System.out.println("No paired device " + number + ". Type peers.");
            return null;
        }
        System.out.println("Use me, all, or the number of a paired device.");
        return null;
    }

    private Map<String, String> nameMap() throws SQLException {
        Map<String, String> names = new HashMap<>();
        for (Peer peer : peers.all()) {
            names.put(peer.deviceId(), peer.name());
        }
        return names;
    }

    private static <T> T waitFor(java.util.concurrent.CompletableFuture<T> future, T fallback) {
        try {
            return future.get(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String shorten(String text) {
        String oneLine = text.replace('\n', ' ');
        return oneLine.length() > 40 ? oneLine.substring(0, 40) + "..." : oneLine;
    }

    private Integer parsePort(String[] words, int index) {
        if (words.length <= index) return config.port();
        try {
            return Integer.parseInt(words[index]);
        } catch (NumberFormatException e) {
            System.out.println("Invalid port: " + words[index]);
            return null;
        }
    }

    private static String describe(PeerInfo peer) {
        return peer.name() + " (" + peer.os() + ") at " + peer.host() + "  id=" + peer.deviceId()
                + "  protocol v" + peer.protocolVersion();
    }

    private static void waitForever() {
        try {
            new CountDownLatch(1).await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
