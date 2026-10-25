package peerchat.pairing;

/** What the receiving device answered when the requesting side finished pairing. */
public enum PairResult {
    PAIRED,
    /** The request is gone: rejected, expired, cancelled, or never existed. */
    NO_SESSION,
    /** The receiving device did not accept the proof (a wrong code was somehow used). */
    BAD_PROOF,
    /** Too many wrong attempts; the request was cancelled. */
    LOCKED
}
