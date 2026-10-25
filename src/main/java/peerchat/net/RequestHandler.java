package peerchat.net;

import java.net.InetAddress;

/** Answers one command. The returned frame is sent back to the caller. */
@FunctionalInterface
public interface RequestHandler {
    /**
     * @param request the received command
     * @param remote  address of the device that sent it
     * @throws ProtocolException if the request is malformed (the caller gets ERROR BAD_REQUEST)
     */
    Frame handle(Frame request, InetAddress remote) throws Exception;
}
