package peerchat.chat;

import peerchat.net.PeerInfo;

import java.util.Optional;

/** Finds out where a paired device is now, for when its address has changed. */
@FunctionalInterface
public interface PeerLocator {
    Optional<PeerInfo> locate(String deviceId);

    /** A locator that never finds anything. */
    PeerLocator NONE = deviceId -> Optional.empty();
}
