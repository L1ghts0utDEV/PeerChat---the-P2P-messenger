package peerchat.pairing;

import peerchat.net.PeerInfo;

import java.time.Instant;

/**
 * A pairing request that arrived on this device. The user must see the code and type it on the other device.
 *
 * @param requester who wants to pair (the host is the address the request came from)
 * @param code      the 6-digit code to show
 * @param expiresAt when the request stops being valid
 */
public record PairRequest(PeerInfo requester, String code, Instant expiresAt) {
}
