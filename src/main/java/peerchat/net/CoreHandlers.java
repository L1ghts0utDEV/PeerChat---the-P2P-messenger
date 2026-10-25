package peerchat.net;

import peerchat.core.LocalIdentity;

import java.util.function.BooleanSupplier;

/** Registers the commands every device answers. More command groups are added in later steps. */
public final class CoreHandlers {
    private CoreHandlers() {}

    public static void register(PeerServer server, LocalIdentity me) {
        register(server, me, () -> false);
    }

    /**
     * @param hidden true while Ghost Mode is on: the device then stays silent when somebody asks who it is, so it does
     *               not show up in anybody's network scan. (Paired devices find it with the signed LOCATE instead.)
     */
    public static void register(PeerServer server, LocalIdentity me, BooleanSupplier hidden) {
        server.register(Protocol.WHOAMI, (request, remote) -> hidden.getAsBoolean() ? null : hello(me));
    }

    static Frame hello(LocalIdentity me) {
        return Frame.of(Protocol.HELLO, me.deviceId(), me.deviceName(), me.os().name(),
                String.valueOf(Protocol.VERSION));
    }
}
