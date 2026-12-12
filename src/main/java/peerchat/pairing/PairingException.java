package peerchat.pairing;

import java.io.IOException;

/** The other device understood us but does not want, or cannot, pair right now. The message is readable by users. */
public class PairingException extends IOException {
    private static final long serialVersionUID = 1L;

    public PairingException(String message) {
        super(message);
    }

    /** The other device does not know a pairing command: its PeerChat is too old. */
    public static PairingException needsUpdate() {
        return new PairingException("That device runs an older PeerChat that cannot pair with this one. "
                + "Update PeerChat there and try again.");
    }
}
