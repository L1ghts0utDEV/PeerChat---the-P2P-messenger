package peerchat.cli;

import peerchat.pairing.PairRequest;
import peerchat.pairing.PairingEnd;
import peerchat.pairing.PairingListener;

import java.time.Duration;
import java.time.Instant;

/** Shows incoming pairing requests in the console. The window replaces this in a later step. */
public final class ConsolePairingListener implements PairingListener {

    @Override
    public void onPairRequest(PairRequest request) {
        long seconds = Math.max(0, Duration.between(Instant.now(), request.expiresAt()).toSeconds());
        System.out.println();
        System.out.println("*** Pairing request from " + request.requester().name()
                + " (" + request.requester().os() + ", " + request.requester().host() + ")");
        System.out.println("*** Code: " + request.code() + "   Type this code on that device within " + seconds
                + " seconds, or type 'reject' here to refuse.");
        System.out.print("> ");
        System.out.flush();
    }

    @Override
    public void onPairingEnded(String requesterDeviceId, PairingEnd end) {
        String text = switch (end) {
            case PAIRED -> "Pairing finished. The device is now in your paired devices (type 'peers').";
            case REJECTED -> "Pairing request rejected.";
            case EXPIRED -> "Pairing request expired.";
            case LOCKED -> "Pairing request cancelled: too many wrong attempts.";
            case CANCELLED -> "The other device cancelled the pairing request.";
            case REPLACED -> "Pairing request replaced by a new one from the same device.";
            case FAILED -> "Pairing failed: the device could not be saved.";
        };
        System.out.println();
        System.out.println("*** " + text);
        System.out.print("> ");
        System.out.flush();
    }
}
