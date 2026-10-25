package peerchat.pairing;

/** How a pairing request on the receiving device came to an end. */
public enum PairingEnd {
    /** The pairing worked; the other device is now saved. */
    PAIRED,
    /** The user pressed Reject. */
    REJECTED,
    /** Nobody entered the code in time. */
    EXPIRED,
    /** Too many wrong proofs were sent, the request was cancelled for safety. */
    LOCKED,
    /** The requesting device gave up. */
    CANCELLED,
    /** The same device started a new request, which replaces this one. */
    REPLACED,
    /** The pairing was accepted but saving it failed. */
    FAILED
}
