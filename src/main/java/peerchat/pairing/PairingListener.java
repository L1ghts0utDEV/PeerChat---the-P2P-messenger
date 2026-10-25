package peerchat.pairing;

/**
 * Lets the user interface react to pairing on the receiving device.
 * Methods are called from background threads: a window must hand the work over to its own thread first.
 */
public interface PairingListener {

    /** Show the code and a Reject button. */
    default void onPairRequest(PairRequest request) {
    }

    /** Close the dialog and tell the user how it ended. */
    default void onPairingEnded(String requesterDeviceId, PairingEnd end) {
    }
}
