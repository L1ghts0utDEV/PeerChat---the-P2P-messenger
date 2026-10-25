package peerchat.presence;

/** Told when a paired device appears online or offline. Called from a background thread. */
@FunctionalInterface
public interface PresenceListener {
    void onPresenceChanged(String deviceId, boolean online);
}
