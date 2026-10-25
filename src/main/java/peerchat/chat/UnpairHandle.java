package peerchat.chat;

import peerchat.db.Peer;

import java.util.concurrent.CompletableFuture;

/**
 * Returned when a device is unpaired. The pairing is already gone on this device; peerInformed completes with
 * true if the other device confirmed that it removed the pairing too.
 */
public record UnpairHandle(Peer peer, CompletableFuture<Boolean> peerInformed) {
}
