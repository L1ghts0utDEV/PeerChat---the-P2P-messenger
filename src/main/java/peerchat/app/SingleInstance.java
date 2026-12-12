package peerchat.app;

import peerchat.net.Frame;
import peerchat.net.PeerClient;
import peerchat.net.Protocol;

/**
 * Asks a PeerChat that already runs on this computer to do something, so that starting PeerChat a second time (from the
 * menu, say, while it waits in the tray) brings the first one up instead of ending with a "port in use" error.
 */
public final class SingleInstance {
    private SingleInstance() {}

    /**
     * Sends a local command ({@link Protocol#LOCAL_PING} or {@link Protocol#LOCAL_SHOW}) to this computer's own
     * port. Returns true only if a PeerChat answered with LOCAL_OK.
     */
    public static boolean ask(int port, String command) {
        try {
            Frame answer = PeerClient.request("127.0.0.1", port, Frame.of(command), 1000, 2000);
            return answer != null && Protocol.LOCAL_OK.equals(answer.command());
        } catch (Exception e) {
            return false;
        }
    }
}
